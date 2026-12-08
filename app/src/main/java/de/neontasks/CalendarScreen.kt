package de.neontasks

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import de.neontasks.data.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class DeviceCalendarEvent(val id: Long, val title: String, val begin: Long, val end: Long, val location: String)
private data class ScheduleRow(val time: Long, val title: String, val detail: String, val isTask: Boolean)

@Composable
fun CalendarScreen(
    context: Context,
    tasks: List<Task>,
    hasPermission: Boolean,
    canWrite: Boolean,
    onRequestPermission: () -> Unit,
    onRequestWritePermission: () -> Unit
) {
    var events by remember { mutableStateOf<List<DeviceCalendarEvent>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            loading = true
            error = ""
            try { events = withContext(Dispatchers.IO) { readUpcomingEvents(context) } }
            catch (e: Exception) { error = "Kalender konnte nicht gelesen werden: ${e.message}" }
            loading = false
        } else events = emptyList()
    }
    val formatter = remember { SimpleDateFormat("EEE, dd.MM. · HH:mm", Locale.GERMANY) }
    val rows = remember(tasks, events) {
        val taskRows = tasks.mapNotNull { task ->
            if (task.done) null else task.dueDate?.takeIf { it.isNotBlank() }?.let { due ->
                try { ScheduleRow(java.time.LocalDate.parse(due).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), task.title, "Aufgabe · ${task.category}", true) } catch (_: Exception) { null }
            }
        }
        (taskRows + events.map { ScheduleRow(it.begin, it.title, if (it.location.isBlank()) "Kalendertermin" else "Kalender · ${it.location}", false) }).sortedBy { it.time }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("DEIN ZEITFENSTER", color = Color(0xFF48DDF5), fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = 1.6.sp)
        Text("Alles zur richtigen Zeit.", color = Color.White, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        Text("Aufgaben mit Fälligkeit und Termine aus deinem Android-Kalender", color = Color(0xFF91A4BD), fontSize = 12.sp)
        if (!hasPermission) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A)), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Kalender noch nicht verbunden", color = Color.White)
                    Text("Zum Anzeigen deiner Termine benötigt NYXO nur Lesezugriff. Änderungen werden weiterhin erst nach deiner ausdrücklichen Bestätigung übernommen.", color = Color(0xFF91A4BD), fontSize = 12.sp)
                    Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) { Text("Lesezugriff erlauben") }
                }
            }
        } else if (loading) Text("Kalender wird geladen …", color = Color(0xFF91A4BD))
        if (hasPermission && !canWrite) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A)), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Nur Lesezugriff aktiv", color = Color.White, fontSize = 12.sp)
                    Text("Termine werden angezeigt. NYXO kann Kalenderänderungen erst nach zusätzlicher Freigabe übernehmen.", color = Color(0xFF91A4BD), fontSize = 12.sp)
                    TextButton(onClick = onRequestWritePermission) { Text("Änderungszugriff erlauben") }
                }
            }
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF8585), fontSize = 12.sp)
        if (hasPermission && !loading && rows.isEmpty()) Text("In den nächsten 30 Tagen wurden keine Termine oder datierten Aufgaben gefunden.", color = Color(0xFF91A4BD), fontSize = 12.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            items(rows) { row ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A)), shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (row.isTask) "◆" else "◷", color = if (row.isTask) Color(0xFF48DDF5) else Color(0xFFAA83FF))
                        Column(Modifier.weight(1f)) {
                            Text(row.title, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(row.detail, color = Color(0xFF91A4BD), fontSize = 12.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(formatter.format(Date(row.time)), color = Color(0xFF48DDF5), fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

private fun readUpcomingEvents(context: Context): List<DeviceCalendarEvent> {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return emptyList()
    val begin = System.currentTimeMillis()
    val end = begin + 30L * 24L * 60L * 60L * 1000L
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().appendPath(begin.toString()).appendPath(end.toString()).build()
    val projection = arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.EVENT_LOCATION)
    val result = mutableListOf<DeviceCalendarEvent>()
    context.contentResolver.query(uri, projection, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { cursor ->
        val idIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_ID)
        val titleIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
        val beginIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
        val endIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END)
        val locationIndex = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
        while (cursor.moveToNext()) {
            result.add(DeviceCalendarEvent(cursor.getLong(idIndex), cursor.getString(titleIndex).orEmpty(), cursor.getLong(beginIndex), cursor.getLong(endIndex), if (locationIndex >= 0) cursor.getString(locationIndex).orEmpty() else ""))
        }
    }
    return normalizeGermanHolidayEntries(result)
}

/**
 * Vereinheitlicht Feiertagsnamen aus synchronisierten Kalendern.
 * Die Funktion verändert ausschließlich die Darstellung in NYXO. Der
 * Android-Kalender und seine Termine/Erinnerungen bleiben unverändert.
 */
private fun normalizeGermanHolidayEntries(events: List<DeviceCalendarEvent>): List<DeviceCalendarEvent> {
    fun key(value: String): String = value
        .trim()
        .lowercase(Locale.ROOT)
        .replace("’", "'")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

    // Mehrere übliche Schreibweisen aus Google-/Outlook-Feiertagskalendern.
    val englishNames = mapOf(
        "new years day" to "Neujahr", "new year s day" to "Neujahr", "new year day" to "Neujahr", "new year" to "Neujahr",
        "epiphany" to "Heilige Drei Könige", "three kings day" to "Heilige Drei Könige", "three kings" to "Heilige Drei Könige",
        "good friday" to "Karfreitag", "easter friday" to "Karfreitag",
        "easter sunday" to "Ostersonntag", "easter day" to "Ostersonntag",
        "easter monday" to "Ostermontag",
        "labour day" to "Tag der Arbeit", "labor day" to "Tag der Arbeit", "international workers day" to "Tag der Arbeit",
        "ascension day" to "Christi Himmelfahrt", "ascension of jesus" to "Christi Himmelfahrt",
        "whit sunday" to "Pfingstsonntag", "pentecost sunday" to "Pfingstsonntag", "whitsunday" to "Pfingstsonntag",
        "whit monday" to "Pfingstmontag", "pentecost monday" to "Pfingstmontag", "whitmonday" to "Pfingstmontag",
        "corpus christi" to "Fronleichnam", "feast of corpus christi" to "Fronleichnam",
        "assumption day" to "Mariä Himmelfahrt", "assumption of mary" to "Mariä Himmelfahrt", "mary s assumption" to "Mariä Himmelfahrt",
        "german unity day" to "Tag der Deutschen Einheit", "day of german unity" to "Tag der Deutschen Einheit",
        "world children s day" to "Weltkindertag", "world childrens day" to "Weltkindertag",
        "reformation day" to "Reformationstag", "reformation sunday" to "Reformationstag",
        "all saints day" to "Allerheiligen", "all hallows day" to "Allerheiligen",
        "repentance and prayer day" to "Buß- und Bettag", "day of repentance and prayer" to "Buß- und Bettag",
        "christmas eve" to "Heiligabend", "christmas day" to "1. Weihnachtstag",
        "boxing day" to "2. Weihnachtstag", "st stephen s day" to "2. Weihnachtstag", "saint stephen s day" to "2. Weihnachtstag",
        "second christmas day" to "2. Weihnachtstag", "new year s eve" to "Silvester", "new years eve" to "Silvester"
    ).mapKeys { key(it.key) }

    val germanNames = mapOf(
        "neujahr" to "Neujahr", "heilige drei könige" to "Heilige Drei Könige", "karfreitag" to "Karfreitag",
        "ostersonntag" to "Ostersonntag", "ostermontag" to "Ostermontag", "tag der arbeit" to "Tag der Arbeit",
        "christi himmelfahrt" to "Christi Himmelfahrt", "pfingstsonntag" to "Pfingstsonntag", "pfingstmontag" to "Pfingstmontag",
        "fronleichnam" to "Fronleichnam", "mariä himmelfahrt" to "Mariä Himmelfahrt", "mariae himmelfahrt" to "Mariä Himmelfahrt",
        "maria himmelfahrt" to "Mariä Himmelfahrt", "tag der deutschen einheit" to "Tag der Deutschen Einheit",
        "weltkindertag" to "Weltkindertag", "reformationstag" to "Reformationstag", "allerheiligen" to "Allerheiligen",
        "buß und bettag" to "Buß- und Bettag", "buss und bettag" to "Buß- und Bettag", "heiligabend" to "Heiligabend", "1 weihnachtstag" to "1. Weihnachtstag",
        "2 weihnachtstag" to "2. Weihnachtstag", "silvester" to "Silvester"
    ).mapKeys { key(it.key) }

    fun adventNumber(titleKey: String): Int? {
        val ordinal = "(first|1st|1|one|second|2nd|2|two|third|3rd|3|three|fourth|4th|4|four)"
        val number = when (Regex("^(?:the )?$ordinal(?: sunday)?(?: of| in)? advent(?: sunday)?$").matchEntire(titleKey)?.groupValues?.get(1)
            ?: Regex("^advent $ordinal$").matchEntire(titleKey)?.groupValues?.get(1)) {
            "first", "1st", "1", "one" -> 1
            "second", "2nd", "2", "two" -> 2
            "third", "3rd", "3", "three" -> 3
            "fourth", "4th", "4", "four" -> 4
            else -> null
        }
        if (number != null) return number
        return when (titleKey) {
            "erster advent", "erster adventssonntag", "1 advent", "1 adventssonntag" -> 1
            "zweiter advent", "zweiter adventssonntag", "2 advent", "2 adventssonntag" -> 2
            "dritter advent", "dritter adventssonntag", "3 advent", "3 adventssonntag" -> 3
            "vierter advent", "vierter adventssonntag", "4 advent", "4 adventssonntag" -> 4
            else -> null
        }
    }

    data class Normalized(val event: DeviceCalendarEvent, val isHoliday: Boolean)
    val seen = mutableSetOf<String>()
    return events.map { event ->
        val titleKey = key(event.title)
        val advent = adventNumber(titleKey)
        val germanName = germanNames[titleKey]
        val englishName = englishNames[titleKey]
        val normalized = when {
            advent != null -> "${advent}. Advent"
            germanName != null -> germanName
            englishName != null -> englishName
            else -> event.title.trim()
        }
        Normalized(event.copy(title = normalized), advent != null || germanName != null || englishName != null)
    }.filter { item ->
        if (!item.isHoliday) true
        else {
            val day = java.time.Instant.ofEpochMilli(item.event.begin)
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            seen.add("$day|${key(item.event.title)}")
        }
    }.map { it.event }
}

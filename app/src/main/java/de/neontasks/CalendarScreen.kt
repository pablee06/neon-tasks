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

/** Vereinheitlicht bekannte Feiertagsnamen aus synchronisierten Kalendern.
 * Englische Varianten werden in deutsche Bezeichnungen überführt; identische
 * Feiertage am selben Tag erscheinen anschließend nur einmal.
 */
private fun normalizeGermanHolidayEntries(events: List<DeviceCalendarEvent>): List<DeviceCalendarEvent> {
    val holidayNames = mapOf(
        "new year's day" to "Neujahr", "new years day" to "Neujahr", "new year" to "Neujahr",
        "good friday" to "Karfreitag", "easter sunday" to "Ostersonntag",
        "easter monday" to "Ostermontag", "labour day" to "Tag der Arbeit",
        "labor day" to "Tag der Arbeit", "ascension day" to "Christi Himmelfahrt",
        "whit sunday" to "Pfingstsonntag", "pentecost sunday" to "Pfingstsonntag",
        "whit monday" to "Pfingstmontag", "pentecost monday" to "Pfingstmontag",
        "corpus christi" to "Fronleichnam", "german unity day" to "Tag der Deutschen Einheit",
        "all saints' day" to "Allerheiligen", "all saints day" to "Allerheiligen",
        "christmas eve" to "Heiligabend", "christmas day" to "1. Weihnachtstag",
        "boxing day" to "2. Weihnachtstag", "second christmas day" to "2. Weihnachtstag",
        "new year's eve" to "Silvester", "new years eve" to "Silvester",
        "first advent" to "1. Advent", "first sunday of advent" to "1. Advent",
        "second advent" to "2. Advent", "second sunday of advent" to "2. Advent",
        "third advent" to "3. Advent", "third sunday of advent" to "3. Advent",
        "fourth advent" to "4. Advent", "fourth sunday of advent" to "4. Advent"
    )
    val germanHolidayNames = setOf(
        "neujahr", "karfreitag", "ostersonntag", "ostermontag", "tag der arbeit",
        "christi himmelfahrt", "pfingstsonntag", "pfingstmontag", "fronleichnam",
        "tag der deutschen einheit", "allerheiligen", "heiligabend", "1. weihnachtstag",
        "2. weihnachtstag", "silvester"
    )
    fun canonical(title: String): Pair<String, Boolean> {
        val clean = title.trim().replace(Regex("\\s+"), " ")
        val key = clean.lowercase(Locale.ROOT).replace(Regex("[.!]$"), "")
        holidayNames[key]?.let { return it to true }
        val advent = when (key) {
            "erster advent", "1 advent", "1. advent" -> "1. Advent"
            "zweiter advent", "2 advent", "2. advent" -> "2. Advent"
            "dritter advent", "3 advent", "3. advent" -> "3. Advent"
            "vierter advent", "4 advent", "4. advent" -> "4. Advent"
            else -> null
        }
        if (advent != null) return advent to true
        if (key in germanHolidayNames) return clean to true
        return clean to false
    }
    val seenHolidays = mutableSetOf<String>()
    return events.map { event ->
        val (title, isHoliday) = canonical(event.title)
        event.copy(title = title) to isHoliday
    }.filter { (event, isHoliday) ->
        if (!isHoliday) true else {
            val day = java.time.Instant.ofEpochMilli(event.begin).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            seenHolidays.add("$day|${event.title.lowercase(Locale.ROOT)}")
        }
    }.map { it.first }
}

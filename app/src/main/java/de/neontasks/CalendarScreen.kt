package de.neontasks

import android.Manifest
import android.content.ContentValues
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
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private data class DeviceCalendarEvent(val id: Long, val calendarId: Long, val title: String, val begin: Long, val end: Long, val location: String)
private data class ScheduleRow(val time: Long, val title: String, val detail: String, val isTask: Boolean, val event: DeviceCalendarEvent? = null)

@Composable
fun CalendarScreen(context: Context, tasks: List<Task>, hasPermission: Boolean, onRequestPermission: () -> Unit) {
    var events by remember { mutableStateOf<List<DeviceCalendarEvent>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<DeviceCalendarEvent?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(hasPermission, refreshKey) {
        if (hasPermission) {
            loading = true
            error = ""
            try { events = withContext(Dispatchers.IO) { readUpcomingEvents(context) } }
            catch (e: Exception) { error = "Kalender konnte nicht geladen werden: ${e.message}" }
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
        (taskRows + events.map { ScheduleRow(it.begin, it.title, if (it.location.isBlank()) "Android-Kalendertermin" else "Termin · ${it.location}", false, it) }).sortedBy { it.time }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("KALENDER & PLANUNG", color = Color(0xFF35E5FF), fontSize = 12.sp)
        Text("Aufgaben und Termine gemeinsam planen", color = Color(0xFF9AA5B8), fontSize = 11.sp)
        if (!hasPermission) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF141824)), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Android-Kalender verbinden", color = Color.White)
                    Text("Mit deiner Freigabe kann NYXO Termine anzeigen, erstellen, bearbeiten und löschen. Die Einträge werden im ausgewählten Android-Kalender gespeichert und können mit Google Kalender synchronisiert werden.", color = Color(0xFF9AA5B8), fontSize = 11.sp)
                    Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) { Text("Kalender verbinden") }
                }
            }
        } else {
            Button(onClick = { editing = null; showEditor = true }, modifier = Modifier.fillMaxWidth()) { Text("＋ Termin erstellen") }
        }
        if (loading) Text("Kalender wird geladen …", color = Color(0xFF9AA5B8))
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF8585), fontSize = 11.sp)
        if (hasPermission && !loading && rows.isEmpty()) Text("Keine Termine oder datierten Aufgaben in den nächsten 30 Tagen.", color = Color(0xFF9AA5B8), fontSize = 12.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            items(rows) { row ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { row.event?.let { editing = it; showEditor = true } },
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141824)), shape = RoundedCornerShape(12.dp)
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (row.isTask) "◆" else "◷", color = if (row.isTask) Color(0xFF35E5FF) else Color(0xFFB45CFF))
                        Column(Modifier.weight(1f)) {
                            Text(row.title, color = Color.White, fontSize = 13.sp)
                            Text(row.detail, color = Color(0xFF9AA5B8), fontSize = 10.sp)
                            Text(formatter.format(Date(row.time)), color = Color(0xFF35E5FF), fontSize = 10.sp)
                        }
                        if (row.event != null) Text("BEARBEITEN", color = Color(0xFF35E5FF), fontSize = 9.sp)
                    }
                }
            }
        }
    }

    if (showEditor) {
        CalendarEventEditor(
            initial = editing,
            onDismiss = { showEditor = false },
            onSave = { title, date, start, end, location ->
                try {
                    withContext(Dispatchers.IO) {
                        if (editing == null) createCalendarEvent(context, title, date, start, end, location)
                        else updateCalendarEvent(context, editing!!, title, date, start, end, location)
                    }
                    showEditor = false
                    refreshKey++
                    error = ""
                } catch (e: Exception) { error = "Termin konnte nicht gespeichert werden: ${e.message}" }
            },
            onDelete = {
                val target = editing
                if (target != null) {
                    try {
                        withContext(Dispatchers.IO) { context.contentResolver.delete(CalendarContract.Events.CONTENT_URI, "${CalendarContract.Events._ID}=?", arrayOf(target.id.toString())) }
                        showEditor = false
                        refreshKey++
                        error = ""
                    } catch (e: Exception) { error = "Termin konnte nicht gelöscht werden: ${e.message}" }
                }
            }
        )
    }
}

@Composable
private fun CalendarEventEditor(
    initial: DeviceCalendarEvent?, onDismiss: () -> Unit,
    onSave: suspend (String, String, String, String, String) -> Unit,
    onDelete: suspend () -> Unit
) {
    val zone = TimeZone.getDefault()
    fun dateOf(ms: Long, pattern: String) = SimpleDateFormat(pattern, Locale.GERMANY).apply { timeZone = zone }.format(Date(ms))
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var date by remember(initial) { mutableStateOf(initial?.let { dateOf(it.begin, "yyyy-MM-dd") } ?: dateOf(System.currentTimeMillis(), "yyyy-MM-dd")) }
    var start by remember(initial) { mutableStateOf(initial?.let { dateOf(it.begin, "HH:mm") } ?: "09:00") }
    var end by remember(initial) { mutableStateOf(initial?.let { dateOf(it.end, "HH:mm") } ?: "10:00") }
    var location by remember(initial) { mutableStateOf(initial?.location.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var validation by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Neuer Termin" else "Termin bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Titel") }, singleLine = true)
                OutlinedTextField(date, { date = it }, label = { Text("Datum (JJJJ-MM-TT)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(start, { start = it }, modifier = Modifier.weight(1f), label = { Text("Von (HH:MM)") }, singleLine = true)
                    OutlinedTextField(end, { end = it }, modifier = Modifier.weight(1f), label = { Text("Bis (HH:MM)") }, singleLine = true)
                }
                OutlinedTextField(location, { location = it }, label = { Text("Ort (optional)") }, singleLine = true)
                if (validation.isNotBlank()) Text(validation, color = Color(0xFFFF8585), fontSize = 11.sp)
            }
        },
        confirmButton = { TextButton(enabled = !saving, onClick = {
            val valid = try {
                val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply { isLenient = false }
                val a = sdf.parse("$date $start")?.time ?: 0L
                val b = sdf.parse("$date $end")?.time ?: 0L
                title.isNotBlank() && date.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) && a > 0 && b > a
            } catch (_: Exception) { false }
            if (!valid) validation = "Bitte Titel, gültiges Datum und eine Endzeit nach der Startzeit eingeben."
            else { saving = true; scope.launch { try { onSave(title.trim(), date, start, end, location.trim()) } finally { saving = false } } }
        }) { Text("Speichern") } },
        dismissButton = {
            Row {
                if (initial != null) TextButton(enabled = !saving, onClick = { saving = true; scope.launch { try { onDelete() } finally { saving = false } } }) { Text("Löschen", color = Color(0xFFFF7777)) }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        }
    )
}

private fun parseEventTime(date: String, time: String): Long {
    val parsed = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply { isLenient = false }.parse("$date $time")
        ?: throw IllegalArgumentException("Ungültiges Datum oder Uhrzeit")
    return parsed.time
}

private fun writableCalendarId(context: Context): Long {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) throw SecurityException("Kalender-Leseberechtigung fehlt")
    val projection = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.VISIBLE)
    context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, "${CalendarContract.Calendars.VISIBLE}=1", null, "${CalendarContract.Calendars._ID} ASC")?.use { cursor ->
        val id = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
        val access = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
        while (cursor.moveToNext()) if (cursor.getInt(access) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) return cursor.getLong(id)
    }
    throw IllegalStateException("Kein beschreibbarer Kalender gefunden. Prüfe, ob dein Kalender Schreibzugriff erlaubt.")
}

private fun eventValues(calendarId: Long, title: String, begin: Long, end: Long, location: String) = ContentValues().apply {
    put(CalendarContract.Events.CALENDAR_ID, calendarId)
    put(CalendarContract.Events.TITLE, title)
    put(CalendarContract.Events.DTSTART, begin)
    put(CalendarContract.Events.DTEND, end)
    put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
    put(CalendarContract.Events.EVENT_LOCATION, location)
}

private fun createCalendarEvent(context: Context, title: String, date: String, start: String, end: String, location: String) {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) throw SecurityException("Kalender-Schreibberechtigung fehlt")
    val begin = parseEventTime(date, start); val finish = parseEventTime(date, end)
    val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, eventValues(writableCalendarId(context), title, begin, finish, location))
        ?: throw IllegalStateException("Android hat den Termin nicht angelegt")
}

private fun updateCalendarEvent(context: Context, event: DeviceCalendarEvent, title: String, date: String, start: String, end: String, location: String) {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) throw SecurityException("Kalender-Schreibberechtigung fehlt")
    val count = context.contentResolver.update(CalendarContract.Events.CONTENT_URI, eventValues(event.calendarId, title, parseEventTime(date, start), parseEventTime(date, end), location), "${CalendarContract.Events._ID}=?", arrayOf(event.id.toString()))
    if (count == 0) throw IllegalStateException("Termin wurde nicht gefunden oder konnte nicht geändert werden")
}

private fun readUpcomingEvents(context: Context): List<DeviceCalendarEvent> {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return emptyList()
    val begin = System.currentTimeMillis(); val end = begin + 30L * 24L * 60L * 60L * 1000L
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().appendPath(begin.toString()).appendPath(end.toString()).build()
    val projection = arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.CALENDAR_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.EVENT_LOCATION)
    val result = mutableListOf<DeviceCalendarEvent>()
    context.contentResolver.query(uri, projection, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { cursor ->
        val id = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_ID); val calendar = cursor.getColumnIndexOrThrow(CalendarContract.Instances.CALENDAR_ID)
        val title = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE); val start = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
        val finish = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END); val loc = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
        while (cursor.moveToNext()) result.add(DeviceCalendarEvent(cursor.getLong(id), cursor.getLong(calendar), cursor.getString(title).orEmpty(), cursor.getLong(start), cursor.getLong(finish), if (loc >= 0) cursor.getString(loc).orEmpty() else ""))
    }
    return result
}

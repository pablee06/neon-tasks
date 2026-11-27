package de.neontasks.ai

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone

/** Owns calendar events created from message suggestions and their conversation links. */
object CalendarEventManager {
    private const val PREFS = "nyxo_calendar_links"
    private const val KEY = "linked_events"

    data class LinkedEvent(
        val eventId: Long,
        val title: String,
        val date: String,
        val startTime: String,
        val endTime: String,
        val location: String,
        val source: String,
        val sender: String
    )

    fun eventsForConversation(context: Context, source: String, sender: String): List<LinkedEvent> =
        readAll(context).filter { it.source == source && (it.sender == sender || it.sender.isBlank()) }

    fun createFromCandidate(context: Context, candidate: JSONObject, source: String, sender: String): Long {
        requireCalendarWrite(context)
        val title = candidate.optString("title").trim().take(180)
        val dateText = candidate.optString("date").ifBlank { candidate.optString("due_date") }
        require(title.isNotBlank()) { "Termin ohne Titel" }
        val date = LocalDate.parse(dateText)
        val startText = candidate.optString("start_time").takeIf { it.isNotBlank() && it != "null" }
        val endText = candidate.optString("end_time").takeIf { it.isNotBlank() && it != "null" }
        val zone = ZoneId.systemDefault()
        val allDay = startText == null
        val begin: Long
        val end: Long
        if (allDay) {
            begin = date.atStartOfDay(zone).toInstant().toEpochMilli()
            end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        } else {
            val start = LocalDateTime.of(date, LocalTime.parse(startText))
            val finish = if (endText != null) LocalDateTime.of(date, LocalTime.parse(endText)) else start.plusHours(1)
            begin = start.atZone(zone).toInstant().toEpochMilli()
            end = (if (finish.isAfter(start)) finish else finish.plusDays(1)).atZone(zone).toInstant().toEpochMilli()
        }
        val calendarId = writableCalendarId(context)
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DTSTART, begin)
            put(CalendarContract.Events.DTEND, end)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.EVENT_LOCATION, candidate.optString("location").take(250))
            put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
        }
        val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            ?: throw IllegalStateException("Android-Kalender hat den Termin nicht gespeichert")
        val id = uri.lastPathSegment?.toLongOrNull() ?: throw IllegalStateException("Kalender-ID fehlt")
        val link = LinkedEvent(id, title, date.toString(), startText.orEmpty(), endText.orEmpty(), candidate.optString("location"), source, sender)
        save(context, readAll(context).filterNot { it.eventId == id } + link)
        DebugLog.write(context, "CALENDAR_EVENT_CREATED", "eventId=$id | title=$title | date=$dateText | time=${startText ?: "ganztägig"} | source=$source")
        return id
    }

    fun updateLinkedEvent(context: Context, eventId: Long, action: JSONObject): Boolean {
        requireCalendarWrite(context)
        val existing = readAll(context).firstOrNull { it.eventId == eventId } ?: return false
        val title = action.optString("title", existing.title).ifBlank { existing.title }.take(180)
        val dateText = action.optString("date", existing.date).ifBlank { existing.date }
        val startText = action.optString("start_time", existing.startTime).takeIf { it.isNotBlank() && it != "null" }
        val endText = action.optString("end_time", existing.endTime).takeIf { it.isNotBlank() && it != "null" }
        val location = action.optString("location", existing.location).take(250)
        val date = LocalDate.parse(dateText)
        val zone = ZoneId.systemDefault()
        val allDay = startText == null
        val begin: Long
        val end: Long
        if (allDay) {
            begin = date.atStartOfDay(zone).toInstant().toEpochMilli()
            end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        } else {
            val start = LocalDateTime.of(date, LocalTime.parse(startText))
            val finish = if (endText != null) LocalDateTime.of(date, LocalTime.parse(endText)) else start.plusHours(1)
            begin = start.atZone(zone).toInstant().toEpochMilli()
            end = (if (finish.isAfter(start)) finish else finish.plusDays(1)).atZone(zone).toInstant().toEpochMilli()
        }
        val values = ContentValues().apply {
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DTSTART, begin)
            put(CalendarContract.Events.DTEND, end)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.EVENT_LOCATION, location)
            put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
        }
        val changed = context.contentResolver.update(CalendarContract.Events.CONTENT_URI, values, "${CalendarContract.Events._ID}=?", arrayOf(eventId.toString())) > 0
        if (changed) {
            save(context, readAll(context).map { if (it.eventId == eventId) it.copy(title = title, date = dateText, startTime = startText.orEmpty(), endTime = endText.orEmpty(), location = location) else it })
            DebugLog.write(context, "CALENDAR_EVENT_UPDATED", "eventId=$eventId | title=$title | date=$dateText | time=${startText ?: "ganztägig"}")
        }
        return changed
    }

    fun deleteLinkedEvent(context: Context, eventId: Long): Boolean {
        requireCalendarWrite(context)
        val deleted = context.contentResolver.delete(CalendarContract.Events.CONTENT_URI, "${CalendarContract.Events._ID}=?", arrayOf(eventId.toString())) > 0
        save(context, readAll(context).filterNot { it.eventId == eventId })
        if (deleted) DebugLog.write(context, "CALENDAR_EVENT_DELETED", "eventId=$eventId")
        return deleted
    }

    fun contextJson(events: List<LinkedEvent>): String = JSONArray().apply {
        events.forEach { event -> put(JSONObject()
            .put("event_id", event.eventId).put("title", event.title).put("date", event.date)
            .put("start_time", event.startTime).put("end_time", event.endTime)
            .put("location", event.location)) }
    }.toString()

    private fun requireCalendarWrite(context: Context) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Kalenderberechtigung fehlt")
        }
    }

    private fun writableCalendarId(context: Context): Long {
        val projection = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.VISIBLE)
        context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, "${CalendarContract.Calendars.VISIBLE}=1", null, "${CalendarContract.Calendars._ID} ASC")?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
            val access = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
            while (cursor.moveToNext()) if (cursor.getInt(access) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) return cursor.getLong(id)
        }
        throw IllegalStateException("Kein beschreibbarer Android-Kalender gefunden")
    }

    private fun readAll(context: Context): List<LinkedEvent> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                LinkedEvent(o.optLong("event_id"), o.optString("title"), o.optString("date"), o.optString("start_time"), o.optString("end_time"), o.optString("location"), o.optString("source"), o.optString("sender"))
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun save(context: Context, events: List<LinkedEvent>) {
        val array = JSONArray()
        events.forEach { e -> array.put(JSONObject().put("event_id", e.eventId).put("title", e.title).put("date", e.date).put("start_time", e.startTime).put("end_time", e.endTime).put("location", e.location).put("source", e.source).put("sender", e.sender)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }
}

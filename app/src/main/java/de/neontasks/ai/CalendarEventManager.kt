package de.neontasks.ai

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import de.neontasks.BadenWuerttembergHolidayCalendar
import de.neontasks.HolidayCalendarSourceFilter
import java.time.Instant
import java.time.ZoneId
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

object CalendarEventManager {
    data class Event(val id: Long, val title: String, val begin: Long, val end: Long, val location: String, val description: String = "")

    fun readUpcoming(context: Context, days: Int = 180): List<Event> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val begin = System.currentTimeMillis()
        val end = begin + days.toLong() * 24L * 60L * 60L * 1000L
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().appendPath(begin.toString()).appendPath(end.toString()).build()
        val projection = arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.CALENDAR_ID, CalendarContract.Events.DESCRIPTION)
        val holidayCalendarIds = HolidayCalendarSourceFilter.holidayCalendarIds(context)
        val result = mutableListOf<Event>()
        context.contentResolver.query(uri, projection, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_ID)
            val title = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
            val start = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
            val finish = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END)
            val place = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
            val calendarId = cursor.getColumnIndexOrThrow(CalendarContract.Instances.CALENDAR_ID)
            val description = cursor.getColumnIndex(CalendarContract.Events.DESCRIPTION)
            while (cursor.moveToNext()) {
                val eventTitle = cursor.getString(title).orEmpty()
                if (cursor.getLong(calendarId) in holidayCalendarIds || BadenWuerttembergHolidayCalendar.isHolidayTitle(eventTitle)) continue
                result.add(Event(cursor.getLong(id), eventTitle, cursor.getLong(start), cursor.getLong(finish), if (place >= 0) cursor.getString(place).orEmpty() else "", if (description >= 0) cursor.getString(description).orEmpty() else ""))
            }
        }
        val zone = ZoneId.systemDefault()
        val startDate = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()
        val endDate = Instant.ofEpochMilli(end).atZone(zone).toLocalDate().plusDays(1)
        val ordinaryEvents = result
        val localHolidays = BadenWuerttembergHolidayCalendar.between(startDate, endDate).mapIndexed { index, holiday ->
            val startMillis = holiday.date.atStartOfDay(zone).toInstant().toEpochMilli()
            Event(
                id = Long.MIN_VALUE + index,
                title = holiday.title,
                begin = startMillis,
                end = holiday.date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
                location = ""
            )
        }
        return (ordinaryEvents + localHolidays).sortedBy { it.begin }
    }

    private fun calendarCanEdit(context: Context, calendarId: Long): Boolean {
        val projection: Array<String> = arrayOf(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
        context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, "${CalendarContract.Calendars._ID}=?", arrayOf(calendarId.toString()), null)?.use { c ->
            if (!c.moveToFirst()) return false
            return c.getInt(0) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
        }
        return false
    }

    private fun isSingleEditableEvent(context: Context, eventId: Long): Boolean {
        val projection = arrayOf(CalendarContract.Events.RRULE, CalendarContract.Events.RDATE, CalendarContract.Events.ORIGINAL_ID, CalendarContract.Events.CALENDAR_ID)
        context.contentResolver.query(CalendarContract.Events.CONTENT_URI, projection, "${CalendarContract.Events._ID}=?", arrayOf(eventId.toString()), null)?.use { c ->
            if (!c.moveToFirst()) return false
            val isSingle = c.getString(0).isNullOrBlank() && c.getString(1).isNullOrBlank() && c.isNull(2)
            return isSingle && calendarCanEdit(context, c.getLong(3))
        }
        return false
    }

    fun contextJson(context: Context): JSONArray = JSONArray().apply {
        readUpcoming(context).distinctBy { it.id }.filter { isSingleEditableEvent(context, it.id) }.take(100).forEach { event ->
            put(JSONObject().put("event_id", event.id).put("title", event.title).put("start_epoch_ms", event.begin).put("end_epoch_ms", event.end).put("location", event.location).put("description", event.description))
        }
    }

    /**
     * Bestätigt einen von NYXO vorgeschlagenen Kalenderänderungs-Kandidaten.
     * Es werden ausschließlich bereits vorhandene, zuvor analysierte Einzeltermine geändert.
     */
    fun createFromCandidate(context: Context, candidate: JSONObject, source: String, sender: String): Boolean {
        val eventId = candidate.optLong("event_id", -1L)
        if (eventId <= 0L) {
            DebugLog.write(context, "CALENDAR_CANDIDATE_REJECTED", "Ungültige event_id | source=$source")
            return false
        }
        val changed = if (candidate.optString("action").equals("CANCEL", true)) cancelEvent(context, eventId, candidate) else update(context, eventId, candidate)
        DebugLog.write(
            context,
            if (changed) "CALENDAR_CANDIDATE_CONFIRMED" else "CALENDAR_CANDIDATE_NOT_APPLIED",
            "eventId=$eventId | source=$source | sender=${sender.take(120)}"
        )
        return changed
    }

    /** Erstellt einen einzelnen neuen Termin im ersten sichtbaren, beschreibbaren Kalender. */
    fun createEvent(context: Context, title: String, start: Long, end: Long, location: String = "", description: String = ""): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            DebugLog.write(context, "CALENDAR_CREATE_BLOCKED", "READ_CALENDAR- oder WRITE_CALENDAR-Berechtigung fehlt")
            return false
        }
        if (title.isBlank() || start <= System.currentTimeMillis() || end <= start) return false
        val projection = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.VISIBLE)
        var calendarId = -1L
        context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, CalendarContract.Calendars.IS_PRIMARY + " DESC")?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getInt(2) == 1 && cursor.getInt(1) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) {
                    calendarId = cursor.getLong(0)
                    break
                }
            }
        }
        if (calendarId < 0L) {
            DebugLog.write(context, "CALENDAR_CREATE_BLOCKED", "Kein beschreibbarer Kalender gefunden")
            return false
        }
        val duplicateProjection = arrayOf(CalendarContract.Events._ID)
        context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            duplicateProjection,
            "${CalendarContract.Events.CALENDAR_ID}=? AND ${CalendarContract.Events.TITLE}=? AND ${CalendarContract.Events.DTSTART}=? AND ${CalendarContract.Events.DTEND}=?",
            arrayOf(calendarId.toString(), title.take(200), start.toString(), end.toString()),
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                DebugLog.write(context, "CALENDAR_EVENT_DUPLICATE", "title=${title.take(100)} | start=$start | calendarId=$calendarId")
                return true
            }
        }
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, title.take(200))
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.DTEND, end)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.EVENT_LOCATION, location.take(300))
            put(CalendarContract.Events.DESCRIPTION, description.take(2000))
            put(CalendarContract.Events.HAS_ALARM, 0)
        }
        val created = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) != null
        DebugLog.write(context, if (created) "CALENDAR_EVENT_CREATED" else "CALENDAR_EVENT_CREATE_FAILED", "title=${title.take(100)} | start=$start | calendarId=$calendarId")
        return created
    }

    /** Löscht ausschließlich einen einzelnen, beschreibbaren Termin nach ausdrücklicher Bestätigung. */
    fun cancelEvent(context: Context, eventId: Long, candidate: JSONObject): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) return false
        if (!isSingleEditableEvent(context, eventId)) {
            DebugLog.write(context, "CALENDAR_CANCEL_BLOCKED", "eventId=$eventId | kein einzelner beschreibbarer Termin")
            return false
        }
        val projection = arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND, CalendarContract.Events.CALENDAR_ID)
        var title = ""
        var start = 0L
        var end = 0L
        var calendarId = -1L
        context.contentResolver.query(CalendarContract.Events.CONTENT_URI, projection, "${CalendarContract.Events._ID}=?", arrayOf(eventId.toString()), null)?.use { cursor ->
            if (!cursor.moveToFirst()) return false
            title = cursor.getString(0).orEmpty()
            start = cursor.getLong(1)
            end = cursor.getLong(2)
            calendarId = cursor.getLong(3)
        } ?: return false
        if (candidate.optString("current_title", title) != title || candidate.optLong("current_start_epoch_ms", start) != start || candidate.optLong("current_end_epoch_ms", end) != end) {
            DebugLog.write(context, "CALENDAR_CANCEL_STALE", "eventId=$eventId | Termin wurde seit der Analyse verändert")
            return false
        }
        val deleted = context.contentResolver.delete(CalendarContract.Events.CONTENT_URI, "${CalendarContract.Events._ID}=? AND ${CalendarContract.Events.CALENDAR_ID}=?", arrayOf(eventId.toString(), calendarId.toString())) > 0
        DebugLog.write(context, if (deleted) "CALENDAR_EVENT_CANCELLED" else "CALENDAR_EVENT_CANCEL_FAILED", "eventId=$eventId | title=${title.take(100)}")
        return deleted
    }

    fun update(context: Context, eventId: Long, candidate: JSONObject): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) throw SecurityException("READ_CALENDAR-Berechtigung fehlt")
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) throw SecurityException("WRITE_CALENDAR-Berechtigung fehlt")
        val uri = CalendarContract.Events.CONTENT_URI
        val projection = arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND, CalendarContract.Events.CALENDAR_ID, CalendarContract.Events.RRULE, CalendarContract.Events.RDATE, CalendarContract.Events.ORIGINAL_ID, CalendarContract.Events.DESCRIPTION)
        var oldTitle = ""
        var oldStart = 0L
        var oldEnd = 0L
        var calendarId = -1L
        var recurrenceRule = ""
        var recurrenceDates = ""
        var originalId = 0L
        var oldDescription = ""
        context.contentResolver.query(uri, projection, "${CalendarContract.Events._ID}=?", arrayOf(eventId.toString()), null)?.use { c ->
            if (!c.moveToFirst()) return false
            oldTitle = c.getString(0).orEmpty(); oldStart = c.getLong(1); oldEnd = c.getLong(2); calendarId = c.getLong(3)
            recurrenceRule = c.getString(4).orEmpty(); recurrenceDates = c.getString(5).orEmpty(); originalId = if (c.isNull(6)) 0L else c.getLong(6); oldDescription = c.getString(7).orEmpty()
        } ?: return false
        // Never rewrite an entire recurring series or an event in a calendar without edit access.
        if (calendarId < 0 || oldStart <= 0 || oldEnd <= oldStart || recurrenceRule.isNotBlank() || recurrenceDates.isNotBlank() || originalId > 0L || !calendarCanEdit(context, calendarId)) return false
        val expectedEnd = candidate.optLong("current_end_epoch_ms", oldEnd)
        if (candidate.optLong("current_start_epoch_ms", oldStart) != oldStart || expectedEnd != oldEnd || candidate.optString("current_title", oldTitle) != oldTitle || (candidate.has("current_description") && candidate.optString("current_description") != oldDescription)) {
            DebugLog.write(context, "CALENDAR_UPDATE_STALE", "eventId=$eventId | Termin wurde seit der Analyse verändert")
            return false
        }
        val newStart = candidate.optLong("new_start_epoch_ms", oldStart)
        val newEnd = candidate.optLong("new_end_epoch_ms", if (newStart != oldStart) newStart + (oldEnd-oldStart) else oldEnd)
        if (newStart <= 0 || newEnd <= newStart) return false
        val values = ContentValues().apply {
            put(CalendarContract.Events.DTSTART, newStart)
            put(CalendarContract.Events.DTEND, newEnd)
            if (candidate.has("new_title") && candidate.optString("new_title").isNotBlank()) put(CalendarContract.Events.TITLE, candidate.optString("new_title").take(200))
            if (candidate.has("new_location")) put(CalendarContract.Events.EVENT_LOCATION, candidate.optString("new_location").take(300))
            if (candidate.has("new_description")) {
                val incomingDescription = candidate.optString("new_description").trim()
                val mergedDescription = when {
                    incomingDescription.isBlank() -> oldDescription
                    oldDescription.isBlank() || incomingDescription.contains(oldDescription, ignoreCase = true) -> incomingDescription
                    oldDescription.contains(incomingDescription, ignoreCase = true) -> oldDescription
                    else -> "$oldDescription\n\n$incomingDescription"
                }
                put(CalendarContract.Events.DESCRIPTION, mergedDescription.take(2000))
            }
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }
        val changed = context.contentResolver.update(CalendarContract.Events.CONTENT_URI, values, "${CalendarContract.Events._ID}=?", arrayOf(eventId.toString())) > 0
        DebugLog.write(context, if (changed) "CALENDAR_EVENT_UPDATED" else "CALENDAR_EVENT_UPDATE_FAILED", "eventId=$eventId | title=$oldTitle | oldStart=$oldStart | newStart=$newStart")
        return changed
    }
}

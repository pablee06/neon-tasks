package de.neontasks

import android.content.Context
import android.provider.CalendarContract

/** Detects external holiday calendars by their calendar metadata, regardless of event language. */
object HolidayCalendarSourceFilter {
    fun holidayCalendarIds(context: Context): Set<Long> {
        val ids = mutableSetOf<Long>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME
        )
        context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
            val nameIndex = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
            val accountIndex = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_NAME)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameIndex).orEmpty().lowercase()
                val account = if (accountIndex >= 0) cursor.getString(accountIndex).orEmpty().lowercase() else ""
                val metadata = "$name $account"
                if (listOf("holiday", "holidays", "feiertag", "feiertage", "public holiday", "public holidays").any { it in metadata }) {
                    ids += cursor.getLong(idIndex)
                }
            }
        }
        return ids
    }
}

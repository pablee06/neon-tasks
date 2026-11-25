package de.neontasks.ai

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small, local-only diagnostic log. API keys are never passed to this logger. */
object DebugLog {
    private const val PREFS = "neon_debug_logs"
    private const val LOG_KEY = "entries"
    private const val MAX_ENTRIES = 180
    private const val MAX_ENTRY_CHARS = 12000

    fun verboseEnabled(context: Context): Boolean =
        context.getSharedPreferences("neon_ai_settings", Context.MODE_PRIVATE)
            .getBoolean("debug_verbose_payloads", false)

    fun write(context: Context, tag: String, message: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.GERMANY).format(Date())
        val safeMessage = message.take(MAX_ENTRY_CHARS)
        val line = "$timestamp [$tag] $safeMessage"
        synchronized(this) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val old = try { JSONArray(prefs.getString(LOG_KEY, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
            val next = JSONArray()
            val start = (old.length() - MAX_ENTRIES + 1).coerceAtLeast(0)
            for (i in start until old.length()) next.put(old.optString(i))
            next.put(line)
            prefs.edit().putString(LOG_KEY, next.toString()).apply()
        }
        Log.d("NEON_TASKS", line)
    }

    fun read(context: Context): List<String> {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(LOG_KEY, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { array.optString(it) }
        } catch (_: Exception) { emptyList() }
    }

    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(LOG_KEY).apply()
        write(context, "LOG", "Debugprotokoll geleert")
    }
}

package de.neontasks.ai

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Local message-centric diagnostics. API keys are never passed to this logger. */
data class MessageLogEntry(
    val traceId: String,
    val source: String,
    val sender: String,
    val message: String,
    val timestamp: Long,
    val status: String,
    val details: List<String>
)

object DebugLog {
    private const val PREFS = "neon_debug_logs"
    private const val LOG_KEY = "message_entries"
    private const val MAX_ENTRIES = 120
    private val tracePattern = Regex("TRACE_ID=([a-fA-F0-9]+)")

    fun verboseEnabled(context: Context): Boolean =
        context.getSharedPreferences("neon_ai_settings", Context.MODE_PRIVATE)
            .getBoolean("debug_verbose_payloads", false)

    fun startMessage(context: Context, traceId: String, source: String, sender: String, message: String) {
        // Debug logs are exportable and therefore must not become a second copy of
        // the user's private inbox. Keep useful context, but pseudonymize the sender
        // and message before either SharedPreferences or Logcat receives them.
        val logPrivacy = LocalPseudonymizer(
            enabled = true,
            knownPrivateValues = listOf(sender to "ABSENDER")
        )
        val safeSender = logPrivacy.anonymize(sender).take(160)
        val safeMessage = logPrivacy.anonymize(message).take(6000)
        synchronized(this) {
            val prefs = prefs(context)
            val array = readArray(prefs.getString(LOG_KEY, "[]"))
            val existing = findEntry(array, traceId)
            if (existing == null) {
                val entry = JSONObject()
                    .put("traceId", traceId)
                    .put("source", source)
                    .put("sender", safeSender)
                    .put("message", safeMessage)
                    .put("timestamp", System.currentTimeMillis())
                    .put("status", "Wird verarbeitet")
                    .put("details", JSONArray())
                array.put(entry)
                trim(array)
                prefs.edit().putString(LOG_KEY, array.toString()).apply()
            }
        }
        write(context, "MESSAGE_RECEIVED", "TRACE_ID=$traceId | $source | Absender=${safeSender.ifBlank { "unbekannt" }}")
    }

    fun write(context: Context, tag: String, message: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.GERMANY).format(Date())
        // Call sites may pass task titles, message excerpts, exception text, calendar
        // subjects or automation phrases. None of that belongs in a diagnostic log.
        // Retain only the correlation ID and the fixed event tag.
        val traceId = tracePattern.find(message)?.groupValues?.getOrNull(1)
        val safeMessage = buildString {
            if (traceId != null) append("TRACE_ID=$traceId | ")
            append("Details aus Datenschutzgründen ausgeblendet")
        }
        val line = "$timestamp [$tag] $safeMessage"
        synchronized(this) {
            val prefs = prefs(context)
            val array = readArray(prefs.getString(LOG_KEY, "[]"))
            val entry = traceId?.let { findEntry(array, it) }
            if (entry != null) {
                val details = entry.optJSONArray("details") ?: JSONArray().also { entry.put("details", it) }
                details.put(line)
                if (tag == "GEMINI_RETRY_SCHEDULED" || tag == "GEMINI_RETRY_STARTED") entry.put("status", "Wird erneut versucht")
                if (tag == "GEMINI_FINAL_FAILURE" || tag == "GEMINI_RETRY_EXHAUSTED" || tag == "DATABASE_ERROR") entry.put("status", "Fehlgeschlagen")
                if (tag == "MESSAGE_PROCESSED" || tag == "GEMINI_RETRY_SUCCESS") entry.put("status", "Erfolgreich")
                trim(array)
                prefs.edit().putString(LOG_KEY, array.toString()).apply()
            } else {
                // Keep non-message diagnostics visible as their own expandable system entry.
                val general = JSONObject()
                    .put("traceId", "system-${System.currentTimeMillis()}-${array.length()}")
                    .put("source", "System")
                    .put("sender", tag)
                    .put("message", "Details aus Datenschutzgründen ausgeblendet")
                    .put("timestamp", System.currentTimeMillis())
                    .put("status", if (tag.contains("ERROR") || tag.contains("FAILURE")) "Fehler" else "Info")
                    .put("details", JSONArray().put(line))
                array.put(general)
                trim(array)
                prefs.edit().putString(LOG_KEY, array.toString()).apply()
            }
        }
        // Logcat receives the same content-free diagnostic line as the in-app log.
        Log.d("NEON_TASKS", line)
    }

    fun finishMessage(context: Context, traceId: String, status: String, detail: String? = null) {
        synchronized(this) {
            val prefs = prefs(context)
            val array = readArray(prefs.getString(LOG_KEY, "[]"))
            findEntry(array, traceId)?.let { entry ->
                entry.put("status", status)
                if (!detail.isNullOrBlank()) {
                    // Result details can contain model output or original message text.
                    // Keep the fact that a result was recorded, never its free-form value.
                    val details = entry.optJSONArray("details") ?: JSONArray().also { entry.put("details", it) }
                    val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.GERMANY).format(Date())
                    details.put("$timestamp [RESULT] Ergebnisdetails aus Datenschutzgründen ausgeblendet")
                }
                prefs.edit().putString(LOG_KEY, array.toString()).apply()
            }
        }
    }

    fun readMessages(context: Context): List<MessageLogEntry> {
        val array = readArray(prefs(context).getString(LOG_KEY, "[]"))
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val details = item.optJSONArray("details") ?: JSONArray()
            MessageLogEntry(
                traceId = item.optString("traceId"),
                source = item.optString("source", "Unbekannt"),
                sender = item.optString("sender", ""),
                message = item.optString("message", ""),
                timestamp = item.optLong("timestamp", 0L),
                status = item.optString("status", "Unbekannt"),
                details = (0 until details.length()).map { details.optString(it) }
            )
        }.sortedByDescending { it.timestamp }
    }

    fun export(context: Context): String = readMessages(context).joinToString("\n\n") { entry ->
        buildString {
            append("${entry.source} | ${SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.GERMANY).format(Date(entry.timestamp))} | ${entry.status}\n")
            append("Absender: ${entry.sender}\nNachricht: ${entry.message}\n")
            append(entry.details.joinToString("\n"))
        }
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(LOG_KEY).apply()
    }

    // Legacy reader retained for compatibility with any older screen code.
    fun read(context: Context): List<String> = readMessages(context).flatMap { it.details }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun readArray(raw: String?): JSONArray = try { JSONArray(raw ?: "[]") } catch (_: Exception) { JSONArray() }
    private fun findEntry(array: JSONArray, traceId: String): JSONObject? =
        (0 until array.length()).mapNotNull { array.optJSONObject(it) }.firstOrNull { it.optString("traceId") == traceId }
    private fun trim(array: JSONArray) {
        while (array.length() > MAX_ENTRIES) array.remove(0)
    }
}

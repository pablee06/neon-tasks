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

    /** Full request/response bodies are stored only when the user explicitly enables verbose logs. */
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

    /** Stores the exact Gemini payload sent/received. API keys are never included in payload objects. */
    fun writePayload(context: Context, traceId: String, direction: String, payload: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.GERMANY).format(Date())
        val safeDirection = direction.uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9_ -]"), "").take(40)
        // Bound storage so a large attachment cannot exhaust SharedPreferences.
        val boundedPayload = payload.take(30000)
        val line = "$timestamp [GEMINI_${safeDirection}_PAYLOAD]\n$boundedPayload${if (payload.length > boundedPayload.length) "\n… Payload gekürzt (${payload.length} Zeichen insgesamt)" else ""}"
        synchronized(this) {
            val prefs = prefs(context)
            val array = readArray(prefs.getString(LOG_KEY, "[]"))
            val entry = findEntry(array, traceId)
            if (entry != null) {
                val details = entry.optJSONArray("details") ?: JSONArray().also { entry.put("details", it) }
                details.put(line)
                trim(array)
                prefs.edit().putString(LOG_KEY, array.toString()).apply()
            }
        }
        // Deliberately do not send payload contents to Android Logcat.
    }

    fun write(context: Context, tag: String, message: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.GERMANY).format(Date())
        // Call sites may pass task titles, message excerpts, exception text, calendar
        // subjects or automation phrases. None of that belongs in a diagnostic log.
        // Retain only the correlation ID and the fixed event tag.
        val traceId = tracePattern.find(message)?.groupValues?.getOrNull(1)
        val safeMessage = buildString {
            if (traceId != null) append("TRACE_ID=$traceId | ")
            append(diagnosticSummary(tag, message))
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


    /** Human-readable, privacy-safe explanations. Never persist free-form message/model text. */
    private fun diagnosticSummary(tag: String, message: String): String {
        fun intValue(key: String): String? = Regex("(?:^|\\s)$key=(\\d+)").find(message)?.groupValues?.getOrNull(1)
        val classification = Regex("\\b(TASK|IGNORE|REVIEW|MANAGE)\\b").find(message)?.value
        val safeReasonCategory = when {
            message.contains("werbung", true) || message.contains("newsletter", true) || message.contains("spam", true) -> "Werbung/Spam"
            message.contains("phishing", true) || message.contains("betrug", true) -> "möglicher Betrugsinhalt"
            message.contains("nicht persönlich", true) || message.contains("nicht an dich", true) -> "nicht persönlich an dich gerichtet"
            message.contains("mehrdeutig", true) || message.contains("unklar", true) -> "mehrdeutiger Inhalt"
            message.contains("keine konkrete", true) || message.contains("keine aufgabe", true) -> "keine konkrete persönliche Aufgabe"
            else -> "kein aufgabenrelevanter Inhalt erkannt"
        }
        return when (tag) {
            "AI_CLASSIFICATION" -> "Gemini-Einstufung: ${classification ?: "unbekannt"}; Sicherheit: ${intValue("confidence") ?: "unbekannt"}%."
            "AI_EMPTY_MESSAGE" -> "Keine Aufgabe erstellt: Die Benachrichtigung enthielt keinen auswertbaren Text."
            "AI_API_KEY_MISSING" -> "Keine KI-Analyse möglich: Gemini-API-Key fehlt."
            "AI_REJECTION" -> "Keine Aufgabe erstellt: $safeReasonCategory."
            "AI_AMBIGUOUS" -> "Keine automatische Aufgabe: Inhalt ist mehrdeutig; Bestätigung erforderlich."
            "AI_NO_TASKS" -> "Gemini erkannte Aufgabenbezug, lieferte aber keine verwertbaren Aufgabenobjekte."
            "AI_TASK_SKIPPED" -> "Aufgabenvorschlag übersprungen: erforderlicher Titel fehlte oder war ungültig."
            "DUPLICATE" -> "Keine neue Aufgabe: Eine passende Aufgabe existiert bereits oder wurde parallel angelegt."
            "AUTOMATION_RULE_IGNORED" -> "Keine Aufgabe erstellt: Eine aktive Automatisierungsregel hat diese Nachricht auf Ignorieren gesetzt."
            "AUTOMATION_RULE_REVIEW" -> "Aufgabe nicht automatisch erstellt: Eine Regel verlangt eine manuelle Prüfung."
            "TASK_CONFIRMATION_REQUESTED" -> "Aufgabenvorschlag wartet auf deine Bestätigung."
            "TASK_CONTEXT_REVIEW" -> "Änderung nicht automatisch ausgeführt: Die KI-Sicherheit lag unter dem eingestellten Grenzwert."
            "TASK_CONTEXT_BLOCKED" -> "Änderung blockiert: Die referenzierte Aufgabe gehört nicht zum freigegebenen Aufgaben-Kontext."
            "TASK_CONTEXT_DELETE_BLOCKED" -> "Löschen blockiert: Eine ausdrückliche Stornierung mit sehr hoher Sicherheit fehlt."
            "TASK_CANCELLATION_REVIEW" -> "Aufgabenabsage erkannt; Bestätigung im System-Center erforderlich."
            "TASK_CANCELLATION_CONFIRMED" -> "Aufgabe wurde nach Bestätigung als abgesagt markiert; der Verlauf bleibt erhalten."
            "TASK_CANCELLATION_REVERSED" -> "Eine zuvor abgesagte Aufgabe wurde aufgrund einer neuen Nachricht wieder geöffnet."
            "TASK_REOPEN_BLOCKED" -> "Wiederaufnahme blockiert: Die Aufgabe ist nicht als abgesagt markiert."
            "TASK_UPDATE_BLOCKED" -> "Aufgabenänderung blockiert: Eine abgesagte Aufgabe muss zuerst ausdrücklich wieder aufgenommen werden."
            "CALENDAR_EVENT_CANCELLED" -> "Kalendertermin wurde nach ausdrücklicher Bestätigung abgesagt."
            "CALENDAR_CANCEL_BLOCKED" -> "Kalenderabsage blockiert: Termin ist nicht einzeln und beschreibbar."
            "CALENDAR_CANCEL_STALE" -> "Kalenderabsage blockiert: Der Termin wurde seit der Analyse verändert."
            "TASKS_BATCH_COMPLETE" -> "Aufgabenprüfung abgeschlossen: ${intValue("erstellt") ?: "0"} erstellt; ${intValue("Duplikate") ?: "0"} Duplikate; ${intValue("erkannt") ?: "unbekannt"} Vorschläge erkannt."
            "TASK_CREATED" -> "Aufgabe erfolgreich gespeichert."
            "GEMINI_HTTP" -> "Gemini-Server antwortete mit HTTP ${intValue("HTTP") ?: "unbekannt"}."
            "GEMINI_MODEL_UNAVAILABLE" -> "Ausgewähltes Gemini-Modell ist für diesen API-Key nicht verfügbar (HTTP 404)."
            "GEMINI_EXCEPTION" -> when {
                message.contains("TIMEOUT") -> "Gemini-Anfrage abgebrochen: Zeitüberschreitung."
                message.contains("CONNECTION_ERROR") -> "Gemini-Anfrage fehlgeschlagen: Netzwerk- oder Verbindungsfehler."
                message.contains("INVALID_RESPONSE_JSON") -> "Gemini lieferte keine gültige JSON-Antwort."
                message.contains("INVALID_RESPONSE") -> "Gemini-Antwort hatte ein unerwartetes Format."
                else -> "Technischer Fehler bei der Gemini-Anfrage."
            }
            "GEMINI_RETRY_SCHEDULED" -> {
                val seconds = intValue("in") ?: Regex("\\bin\\s+(\\d+)s").find(message)?.groupValues?.getOrNull(1)
                "Vorübergehender Fehler: erneuter Versuch nach ${seconds ?: "geplanter Wartezeit"} Sekunden."
            }
            "GEMINI_RETRY_STARTED" -> "Erneuter Verarbeitungsversuch gestartet."
            "GEMINI_RETRY_EXHAUSTED", "GEMINI_FINAL_FAILURE" -> when {
                message.contains("Gemini-API-Key fehlt", true) || message.contains("API_KEY_MISSING", true) -> "Verarbeitung fehlgeschlagen: Gemini-API-Key fehlt."
                message.contains("HTTP 404", true) || message.contains("HTTP_404", true) -> "Verarbeitung fehlgeschlagen: Gemini-Modell oder API-Endpunkt nicht gefunden (HTTP 404)."
                message.contains("HTTP 401", true) || message.contains("HTTP 403", true) -> "Verarbeitung fehlgeschlagen: API-Key ungültig oder Zugriff nicht erlaubt."
                else -> "Verarbeitung endgültig fehlgeschlagen; weitere automatische Versuche sind beendet."
            }
            "PRIVACY_FILTER" -> "Datenschutzprüfung abgeschlossen; Pseudonymisierung ${if (message.contains("Pseudonymisierung=aktiv")) "aktiv" else "deaktiviert"}."
            "NOTIFICATION_SKIP" -> "Nachricht übersprungen: Quelle deaktiviert oder kein auswertbarer Benachrichtigungstext vorhanden."
            "TASK_CONFIRMATION_ERROR" -> "Aufgabenvorschlag konnte nicht zur Bestätigung gespeichert werden."
            "TASK_NOTIFICATION_ERROR" -> "Aufgabe wurde erstellt, aber die Benachrichtigung konnte nicht angezeigt werden."
            "GEMINI_REQUEST" -> "Anfrage an Gemini gesendet."
            "GEMINI_RESPONSE_BODY" -> "Antwort vom Gemini-Server empfangen; Antwortinhalt aus Datenschutzgründen nicht gespeichert."
            "GEMINI_CHAT_NO_ACTION" -> "Gemini hat keine Aufgabe oder andere ausführbare Aktion zurückgegeben. Möglicherweise war es eine Rückfrage oder reine Information."
            "GEMINI_CHAT_ACTIONS_RECEIVED" -> "Gemini hat eine strukturierte Chat-Antwort mit Aktionsvorschlägen geliefert; die App prüft deren Ausführung."
            "GEMINI_CHAT_QUEUED" -> "Chat-Nachricht lokal gespeichert und zur Gemini-Verarbeitung eingereiht."
            "GEMINI_CHAT_STARTED" -> "Manuelle Chat-Anfrage wird verarbeitet."
            "GEMINI_CHAT_ACTIONS" -> "Chat-Aktionen: ${intValue("Aufgaben") ?: "0"} Aufgaben; ${intValue("Erinnerungen") ?: "0"} Erinnerungen; ${intValue("Termine") ?: "0"} Termine; ${intValue("fehlgeschlagen") ?: "0"} fehlgeschlagen."
            else -> when {
                tag.contains("ERROR") || tag.contains("FAILURE") -> "Fehler bei Verarbeitungsschritt: $tag."
                else -> "Verarbeitungsschritt: $tag."
            }
        }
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

package de.neontasks.ai

import android.content.Context
import de.neontasks.data.AppDatabase
import de.neontasks.data.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object GeminiTaskAnalyzer {
    private const val MODEL = "gemini-3.1-flash-lite"

    suspend fun analyzeAndSave(context: Context, source: String, sender: String, message: String) {
        DebugLog.write(context, "ANALYSE", "Starte Analyse | Quelle=$source | Absender=${sender.ifBlank { "unbekannt" }} | Zeichen=${message.length}")
        if (message.isBlank()) {
            DebugLog.write(context, "SKIP", "Leere Nachricht")
            return
        }
        val apiKey = SecureKeyStore.read(context)
        if (apiKey.isNullOrBlank()) {
            DebugLog.write(context, "ERROR", "Kein Gemini API-Key gespeichert. Nachricht wurde nicht an Gemini gesendet.")
            return
        }

        val result = requestGemini(context, apiKey, sender, source, message)
        if (result == null) {
            DebugLog.write(context, "ERROR", "Gemini lieferte kein auswertbares Ergebnis. Details stehen im Request-Log.")
            return
        }
        val isTask = result.optBoolean("is_task", false)
        DebugLog.write(context, "KI_RESULT", "is_task=$isTask | priority=${result.optString("priority")} | due_date=${result.optString("due_date")} | title=${result.optString("title")}")
        if (!isTask) {
            DebugLog.write(context, "SKIP", "Gemini hat keine konkrete Aufgabe erkannt")
            return
        }
        val title = result.optString("title").trim().take(180)
        if (title.isBlank() || title.equals("null", true)) {
            DebugLog.write(context, "ERROR", "Gemini meldet Aufgabe, aber der Titel ist leer")
            return
        }
        val priority = when (result.optString("priority").lowercase()) {
            "kritisch", "critical", "urgent" -> 3
            "hoch", "high" -> 2
            else -> 1
        }
        val dueDate = result.optString("due_date").takeIf { it.isNotBlank() && it != "null" }
        try {
            val dao = AppDatabase.get(context).taskDao()
            dao.insert(Task(title = title, priority = priority, source = source, dueDate = dueDate))
            DebugLog.write(context, "DATABASE", "Aufgabe gespeichert | Titel=$title | Priorität=$priority | Frist=${dueDate ?: "keine"}")
            de.neontasks.widget.TasksWidgetProvider.refresh(context)
        } catch (e: Exception) {
            DebugLog.write(context, "DATABASE_ERROR", "Speichern fehlgeschlagen: ${e.javaClass.simpleName}: ${e.message}\n${e.stackTraceToString()}")
        }
    }

    private suspend fun requestGemini(
        context: Context,
        apiKey: String,
        sender: String,
        source: String,
        message: String
    ): JSONObject? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent")
            val prompt = """Du bist der Aufgabenfilter von NEON TASKS. Analysiere die folgende Benachrichtigung.
Erstelle NUR dann eine Aufgabe, wenn der Inhalt eine konkrete Handlung verlangt, die der Empfänger erledigen muss.
Keine Aufgabe bei Werbung, Paketstatus ohne erforderliche Handlung, Einmalcodes, Chats ohne konkrete Bitte, News oder bloßen Informationen.
Antworte ausschließlich als JSON mit diesen Feldern:
{"is_task":true/false,"title":"kurzer Imperativ auf Deutsch","priority":"normal|hoch|kritisch","due_date":"YYYY-MM-DD oder leer"}
Erfinde keine Frist. Wenn keine eindeutige Frist genannt wird, due_date leer lassen.
Absender/App: $source / $sender
Nachricht: $message"""
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 0.1))
            val requestBody = body.toString()
            DebugLog.write(context, "GEMINI_REQUEST", "POST $endpoint | Modell=$MODEL | Requestgröße=${requestBody.length} Zeichen")
            if (DebugLog.verboseEnabled(context)) {
                DebugLog.write(context, "GEMINI_REQUEST_BODY", requestBody)
            } else {
                DebugLog.write(context, "GEMINI_REQUEST_BODY", "Inhalt ausgeblendet. In Einstellungen 'Ausführliche Nachrichteninhalte protokollieren' aktivieren, um Prompt und Payload lokal zu sehen.")
            }

            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 25000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            connection.outputStream.use { it.write(requestBody.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            DebugLog.write(context, "GEMINI_HTTP", "HTTP $code | Antwortgröße=${response.length} Zeichen")
            if (DebugLog.verboseEnabled(context)) {
                DebugLog.write(context, "GEMINI_RESPONSE_BODY", response.ifBlank { "<leere Antwort>" })
            } else {
                DebugLog.write(context, "GEMINI_RESPONSE_BODY", "Antwortinhalt ausgeblendet. Ausführliche Protokollierung kann in Einstellungen aktiviert werden.")
            }
            if (code !in 200..299) {
                DebugLog.write(context, "GEMINI_ERROR", "HTTP $code: ${response.take(4000)}")
                return@withContext null
            }
            val rawText = JSONObject(response).getJSONArray("candidates")
                .getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                .getJSONObject(0).getString("text")
            val cleanText = rawText.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            if (DebugLog.verboseEnabled(context)) DebugLog.write(context, "GEMINI_PARSED_TEXT", cleanText)
            JSONObject(cleanText)
        } catch (e: Exception) {
            DebugLog.write(context, "GEMINI_EXCEPTION", "${e.javaClass.simpleName}: ${e.message}\n${e.stackTraceToString()}")
            null
        } finally {
            connection?.disconnect()
        }
    }
}

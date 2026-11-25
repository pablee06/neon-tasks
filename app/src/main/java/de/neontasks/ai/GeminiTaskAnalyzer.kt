package de.neontasks.ai

import android.content.Context
import de.neontasks.data.AppDatabase
import de.neontasks.data.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object GeminiTaskAnalyzer {
    private const val MODEL = "gemini-3.1-flash-lite"

    suspend fun analyzeAndSave(context: Context, source: String, sender: String, message: String) {
        val apiKey = SecureKeyStore.read(context) ?: return
        if (message.isBlank()) return
        val result = requestGemini(apiKey, sender, message) ?: return
        if (!result.optBoolean("is_task", false)) return
        val title = result.optString("title").trim().take(180)
        if (title.isBlank() || title.equals("null", true)) return
        val priority = when (result.optString("priority").lowercase()) {
            "kritisch", "critical", "urgent" -> 3
            "hoch", "high" -> 2
            else -> 1
        }
        val dueDate = result.optString("due_date").takeIf { it.isNotBlank() && it != "null" }
        val dao = AppDatabase.get(context).taskDao()
        dao.insert(Task(title = title, priority = priority, source = source, dueDate = dueDate))
        de.neontasks.widget.TasksWidgetProvider.refresh(context)
    }

    private suspend fun requestGemini(apiKey: String, sender: String, message: String): JSONObject? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent")
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 25000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            val prompt = """Du bist der Aufgabenfilter von NEON TASKS. Analysiere die folgende Benachrichtigung.
Erstelle NUR dann eine Aufgabe, wenn der Inhalt eine konkrete Handlung verlangt, die der Empfänger erledigen muss.
Keine Aufgabe bei Werbung, Paketstatus ohne erforderliche Handlung, Einmalcodes, Chats ohne konkrete Bitte, News oder bloßen Informationen.
Antworte ausschließlich als JSON mit diesen Feldern:
{"is_task":true/false,"title":"kurzer Imperativ auf Deutsch","priority":"normal|hoch|kritisch","due_date":"YYYY-MM-DD oder leer"}
Erfinde keine Frist. Wenn keine eindeutige Frist genannt wird, due_date leer lassen.
Absender/App: $sender
Nachricht: $message"""
            val body = JSONObject().put("contents", org.json.JSONArray().put(
                JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", prompt)))
            )).put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 0.1))
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() } ?: return@withContext null
            if (code !in 200..299) return@withContext null
            val text = JSONObject(response).getJSONArray("candidates")
                .getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                .getJSONObject(0).getString("text")
            JSONObject(text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}

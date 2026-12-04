package de.neontasks.ai

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.neontasks.data.AppDatabase
import de.neontasks.data.ChatMessage
import java.util.UUID

/** Durable Gemini chat request. WorkManager persists retries across app/process restarts. */
class GeminiChatWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val messageId = inputData.getString(KEY_MESSAGE_ID) ?: return Result.failure()
        val totalAttempts = runAttemptCount + 1
        return try {
            GeminiChatService.updateStatus(applicationContext, messageId, "Gemini verarbeitet · Versuch $totalAttempts von $MAX_ATTEMPTS")
            DebugLog.write(applicationContext, if (totalAttempts == 1) "GEMINI_CHAT_STARTED" else "GEMINI_RETRY_STARTED", "TRACE_ID=$messageId | Versuch=$totalAttempts")
            GeminiChatService.process(applicationContext, messageId)
            Result.success()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val retryable = GeminiChatService.isRetryable(error)
            if (retryable && runAttemptCount < MAX_ATTEMPTS - 1) {
                val nextAttempt = runAttemptCount + 2
                val waitSeconds = 60L * (1L shl runAttemptCount.coerceAtMost(3))
                val reason = error.message ?: error.javaClass.simpleName
                val userReason = when {
                    error is GeminiChatService.GeminiHttpException && error.statusCode == 429 -> "Gemini meldet ein Rate-Limit (HTTP 429)."
                    error is java.net.SocketTimeoutException -> "Gemini antwortet zu langsam (Zeitüberschreitung)."
                    else -> "Gemini ist vorübergehend nicht erreichbar."
                }
                GeminiChatService.updateStatus(applicationContext, messageId,
                    "$userReason $reason Neuer Versuch $nextAttempt von $MAX_ATTEMPTS in ca. $waitSeconds Sekunden.")
                DebugLog.write(applicationContext, "GEMINI_RETRY_SCHEDULED", "TRACE_ID=$messageId | nächster Versuch in ${waitSeconds}s | Versuch=$nextAttempt")
                Result.retry()
            } else {
                val reason = error.message ?: error.javaClass.simpleName
                val finalText = if (retryable) "Keine Gemini-Antwort erhalten: Nach $MAX_ATTEMPTS Versuchen ist der Zugriff weiterhin fehlgeschlagen. Ursache: $reason. Prüfe das Kontingent (AI Studio), das ausgewählte Modell und die Internetverbindung."
                    else "Anfrage fehlgeschlagen: $reason"
                val db = AppDatabase.get(applicationContext)
                db.chatMessageDao().insert(ChatMessage("status-$messageId", "status", finalText, "", System.currentTimeMillis()))
                db.chatMessageDao().insert(ChatMessage(UUID.randomUUID().toString(), "assistant", finalText))
                DebugLog.write(applicationContext, "GEMINI_FINAL_FAILURE", "TRACE_ID=$messageId | ${error.javaClass.simpleName}: ${error.message.orEmpty()}")
                DebugLog.finishMessage(applicationContext, messageId, "Fehlgeschlagen", reason)
                Result.failure()
            }
        }
    }

    companion object {
        const val KEY_MESSAGE_ID = "chat_message_id"
        private const val MAX_ATTEMPTS = 5
    }
}

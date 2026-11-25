package de.neontasks.ai

import android.content.Context
import androidx.work.*
import de.neontasks.data.AppDatabase
import java.util.concurrent.TimeUnit

class MessageProcessingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_TRACE) ?: return Result.failure()
        val db = AppDatabase.get(applicationContext)
        val pending = db.pendingMessageDao().get(id) ?: return Result.success()
        if (pending.attempts >= 5) {
            DebugLog.write(applicationContext, "GEMINI_RETRY_EXHAUSTED", "TRACE_ID=$id | 5 Versuche ausgeschöpft")
            db.pendingMessageDao().delete(id)
            DebugLog.finishMessage(applicationContext, id, "Fehlgeschlagen", "Maximale Anzahl an Wiederholungen erreicht")
            TaskNotifications.showFailure(applicationContext, pending.source, pending.sender)
            return Result.failure()
        }
        db.pendingMessageDao().incrementAttempts(id)
        val attempt = pending.attempts + 1
        DebugLog.write(applicationContext, if (attempt == 1) "WORK_START" else "GEMINI_RETRY_STARTED", "TRACE_ID=$id | Versuch $attempt/5")
        return when (val result = GeminiTaskAnalyzer.analyzeAndSave(applicationContext, pending.source, pending.sender, pending.message, id)) {
            AnalysisOutcome.Processed -> {
                db.pendingMessageDao().delete(id)
                DebugLog.write(applicationContext, if (attempt == 1) "MESSAGE_PROCESSED" else "GEMINI_RETRY_SUCCESS", "TRACE_ID=$id | Verarbeitung abgeschlossen")
                DebugLog.finishMessage(applicationContext, id, "Erfolgreich", "Nachricht vollständig verarbeitet")
                Result.success()
            }
            is AnalysisOutcome.Failed -> {
                db.pendingMessageDao().delete(id)
                DebugLog.write(applicationContext, "GEMINI_FINAL_FAILURE", "TRACE_ID=$id | ${result.reason}")
                DebugLog.finishMessage(applicationContext, id, "Fehlgeschlagen", result.reason)
                TaskNotifications.showFailure(applicationContext, pending.source, pending.sender)
                Result.failure()
            }
            is AnalysisOutcome.Retry -> {
                if (attempt >= 5) {
                    db.pendingMessageDao().delete(id)
                    DebugLog.write(applicationContext, "GEMINI_RETRY_EXHAUSTED", "TRACE_ID=$id | ${result.reason}")
                    DebugLog.finishMessage(applicationContext, id, "Fehlgeschlagen", result.reason)
                    TaskNotifications.showFailure(applicationContext, pending.source, pending.sender)
                    Result.failure()
                } else {
                    DebugLog.write(applicationContext, "GEMINI_RETRY_SCHEDULED", "TRACE_ID=$id | nächster Versuch in ${result.delaySeconds}s | ${result.reason}")
                    DebugLog.finishMessage(applicationContext, id, "Wird erneut versucht", "Nächster Versuch in ${result.delaySeconds}s: ${result.reason}")
                    MessageQueue.enqueue(applicationContext, id, result.delaySeconds)
                    Result.success()
                }
            }
        }
    }
    companion object { const val KEY_TRACE = "trace_id" }
}

object MessageQueue {
    fun enqueue(context: Context, traceId: String, delaySeconds: Long = 0) {
        val request = OneTimeWorkRequestBuilder<MessageProcessingWorker>()
            .setInputData(workDataOf(MessageProcessingWorker.KEY_TRACE to traceId))
            .setInitialDelay(delaySeconds.coerceAtLeast(0), TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("neon-message-$traceId", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}

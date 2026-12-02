package de.neontasks.ai

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.ListenableWorker.Result
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import de.neontasks.data.AppDatabase
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class MessageProcessingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_TRACE) ?: return Result.failure()
        val db = AppDatabase.get(applicationContext)
        val dao = db.pendingMessageDao()
        val pending = dao.get(id) ?: return Result.success()

        if (pending.status == "FAILED") return Result.failure()
        if (pending.attempts >= MAX_ATTEMPTS) {
            val reason = pending.lastError.ifBlank { "Maximale Anzahl an Wiederholungen erreicht" }
            dao.updateState(id, "FAILED", reason)
            DebugLog.write(applicationContext, "GEMINI_RETRY_EXHAUSTED", "TRACE_ID=$id | $reason")
            DebugLog.finishMessage(applicationContext, id, "Fehlgeschlagen", reason)
            TaskNotifications.showFailure(applicationContext, pending.source, pending.sender)
            return Result.failure()
        }

        dao.incrementAttempts(id)
        dao.updateState(id, "PROCESSING")
        val attempt = pending.attempts + 1
        DebugLog.write(applicationContext, if (attempt == 1) "WORK_START" else "GEMINI_RETRY_STARTED", "TRACE_ID=$id | Versuch $attempt/$MAX_ATTEMPTS")

        val outcome = try {
            GeminiTaskAnalyzer.analyzeAndSave(applicationContext, pending.source, pending.sender, pending.message, id)
        } catch (cancelled: CancellationException) {
            // WorkManager must be allowed to handle cancellation and rescheduling itself.
            throw cancelled
        } catch (error: Exception) {
            DebugLog.write(applicationContext, "WORKER_EXCEPTION", "TRACE_ID=$id | ${error.javaClass.simpleName}: ${error.message}")
            AnalysisOutcome.Retry(60, "WORKER_EXCEPTION: ${error.javaClass.simpleName}")
        }

        return when (outcome) {
            AnalysisOutcome.Processed -> {
                dao.delete(id)
                DebugLog.write(applicationContext, if (attempt == 1) "MESSAGE_PROCESSED" else "GEMINI_RETRY_SUCCESS", "TRACE_ID=$id | Verarbeitung abgeschlossen")
                DebugLog.finishMessage(applicationContext, id, "Erfolgreich", "Nachricht vollständig verarbeitet")
                Result.success()
            }
            is AnalysisOutcome.Failed -> {
                dao.updateState(id, "FAILED", outcome.reason.take(500))
                DebugLog.write(applicationContext, "GEMINI_FINAL_FAILURE", "TRACE_ID=$id | ${outcome.reason}")
                DebugLog.finishMessage(applicationContext, id, "Fehlgeschlagen", outcome.reason)
                TaskNotifications.showFailure(applicationContext, pending.source, pending.sender)
                Result.failure()
            }
            is AnalysisOutcome.Retry -> {
                if (attempt >= MAX_ATTEMPTS) {
                    dao.updateState(id, "FAILED", outcome.reason.take(500))
                    DebugLog.write(applicationContext, "GEMINI_RETRY_EXHAUSTED", "TRACE_ID=$id | ${outcome.reason}")
                    DebugLog.finishMessage(applicationContext, id, "Fehlgeschlagen", "Nach $MAX_ATTEMPTS Versuchen: ${outcome.reason}")
                    TaskNotifications.showFailure(applicationContext, pending.source, pending.sender)
                    Result.failure()
                } else {
                    dao.updateState(id, "RETRY_WAIT", outcome.reason.take(500))
                    DebugLog.write(applicationContext, "GEMINI_RETRY_SCHEDULED", "TRACE_ID=$id | nächster Versuch in ${outcome.delaySeconds}s | ${outcome.reason}")
                    DebugLog.finishMessage(applicationContext, id, "Wird erneut versucht", "Nächster Versuch in ${outcome.delaySeconds}s: ${outcome.reason}")
                    MessageQueue.enqueue(applicationContext, id, outcome.delaySeconds)
                    Result.success()
                }
            }
        }
    }

    companion object {
        const val KEY_TRACE = "trace_id"
        private const val MAX_ATTEMPTS = 5
    }
}

object MessageQueue {
    private fun constraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun enqueue(context: Context, traceId: String, delaySeconds: Long = 0) {
        val request = OneTimeWorkRequestBuilder<MessageProcessingWorker>()
            .setInputData(workDataOf(MessageProcessingWorker.KEY_TRACE to traceId))
            .setConstraints(constraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInitialDelay(delaySeconds.coerceAtLeast(0), TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("neon-message-$traceId", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** Re-queues durable rows that were saved before a process/device interruption. */
    fun recover(context: Context, traceIds: List<String>) {
        val manager = WorkManager.getInstance(context)
        traceIds.forEach { traceId ->
            val request = OneTimeWorkRequestBuilder<MessageProcessingWorker>()
                .setInputData(workDataOf(MessageProcessingWorker.KEY_TRACE to traceId))
                .setConstraints(constraints())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            manager.enqueueUniqueWork("neon-message-$traceId", ExistingWorkPolicy.KEEP, request)
        }
    }
}

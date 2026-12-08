package de.neontasks.ai

import android.content.Context
import de.neontasks.data.AiActionLog
import de.neontasks.data.AppDatabase
import java.util.UUID

/** Records and controls proposed AI actions. Execution remains with the owning feature. */
class ActionManager(context: Context) {
    private val dao = AppDatabase.get(context.applicationContext).aiActionLogDao()

    suspend fun propose(
        actionType: String,
        payloadJson: String,
        source: String,
        idempotencyKey: String
    ): AiActionLog {
        require(actionType.isNotBlank()) { "Aktionstyp fehlt" }
        require(payloadJson.isNotBlank()) { "Aktionsdaten fehlen" }
        require(idempotencyKey.isNotBlank()) { "Idempotenzschlüssel fehlt" }
        dao.findByIdempotencyKey(idempotencyKey)?.let { return it }
        val now = System.currentTimeMillis()
        val action = AiActionLog(
            id = UUID.randomUUID().toString(),
            actionType = actionType,
            payloadJson = payloadJson,
            status = STATUS_PROPOSED,
            source = source,
            idempotencyKey = idempotencyKey,
            createdAt = now,
            updatedAt = now
        )
        dao.insertIfAbsent(action)
        return dao.findByIdempotencyKey(idempotencyKey) ?: action
    }

    suspend fun approve(id: String): Boolean = transition(id, STATUS_PROPOSED, STATUS_APPROVED)
    suspend fun markExecuted(id: String, result: String = ""): Boolean = transition(id, STATUS_APPROVED, STATUS_EXECUTED, result)
    suspend fun markFailed(id: String, reason: String): Boolean {
        val current = dao.getById(id) ?: return false
        if (current.status != STATUS_APPROVED && current.status != STATUS_PROPOSED) return false
        return dao.transition(id, current.status, STATUS_FAILED, reason.take(1000)) > 0
    }
    suspend fun cancel(id: String): Boolean {
        val current = dao.getById(id) ?: return false
        if (current.status == STATUS_EXECUTED || current.status == STATUS_CANCELLED) return false
        return dao.transition(id, current.status, STATUS_CANCELLED, "") > 0
    }
    suspend fun recent(limit: Int = 100): List<AiActionLog> = dao.recent(limit.coerceIn(1, 500))

    private suspend fun transition(id: String, expected: String, next: String, result: String = ""): Boolean =
        dao.transition(id, expected, next, result.take(1000)) > 0

    companion object {
        const val STATUS_PROPOSED = "PROPOSED"
        const val STATUS_APPROVED = "APPROVED"
        const val STATUS_EXECUTED = "EXECUTED"
        const val STATUS_FAILED = "FAILED"
        const val STATUS_CANCELLED = "CANCELLED"
    }
}

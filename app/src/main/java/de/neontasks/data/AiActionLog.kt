package de.neontasks.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Audit trail for AI-proposed actions. Payloads must not contain secrets. */
@Entity(
    tableName = "ai_action_log",
    indices = [Index(value = ["idempotencyKey"], unique = true), Index(value = ["createdAt"])]
)
data class AiActionLog(
    @PrimaryKey val id: String,
    val actionType: String,
    val payloadJson: String,
    val status: String,
    val source: String,
    val idempotencyKey: String,
    val createdAt: Long,
    val updatedAt: Long,
    val result: String = ""
)

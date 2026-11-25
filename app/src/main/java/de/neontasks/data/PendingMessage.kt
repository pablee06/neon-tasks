package de.neontasks.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_messages")
data class PendingMessage(
    @PrimaryKey val traceId: String,
    val source: String,
    val sender: String,
    val message: String,
    val createdAt: Long = System.currentTimeMillis(),
    val attempts: Int = 0
)

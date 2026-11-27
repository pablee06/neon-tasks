package de.neontasks.data

import androidx.room.Entity

@Entity(tableName = "conversation_memory", primaryKeys = ["source", "sender"])
data class ConversationMemory(
    val source: String,
    val sender: String,
    val recentMessages: String,
    val updatedAt: Long = System.currentTimeMillis()
)

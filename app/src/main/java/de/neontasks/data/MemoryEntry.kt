package de.neontasks.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Durable, user-controlled facts used to personalize future NYXO conversations. */
@Entity(
    tableName = "memory_entries",
    indices = [Index(value = ["category", "active"]), Index(value = ["updatedAt"])]
)
data class MemoryEntry(
    @PrimaryKey val id: String,
    val category: String,
    val content: String,
    val source: String,
    val confidence: Double,
    val createdAt: Long,
    val updatedAt: Long,
    val active: Boolean = true,
    val expiresAt: Long? = null
)

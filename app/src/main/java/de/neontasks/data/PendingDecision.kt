package de.neontasks.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_decisions")
data class PendingDecision(
    @PrimaryKey val id: String,
    val source: String,
    val sender: String,
    val message: String,
    val candidateJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val status: String = "OPEN"
)

package de.neontasks.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index

@Entity(tableName = "tasks", indices = [Index(value = ["sourceHash"], unique = true)])
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val done: Boolean = false,
    val priority: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val source: String = "",
    val dueDate: String? = null,
    val sourceHash: String? = null,
    val category: String = "Sonstiges",
    val estimatedDurationMinutes: Int? = null,
    val effort: String = "unbekannt",
    val location: String = "unbekannt",
    val doableFromHome: Boolean? = null,
    val energyLevel: String = "unbekannt",
    val analysisReason: String = "",
    val sender: String = ""
)

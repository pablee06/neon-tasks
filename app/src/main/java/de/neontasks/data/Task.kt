package de.neontasks.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo
import androidx.room.Index

@Entity(tableName = "tasks", indices = [Index(value = ["sourceHash"], unique = true)])
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val done: Boolean = false,
    @Deprecated("Legacy database column retained for update compatibility; task priorities are not used by NYXO.")
    val priority: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "''") val source: String = "",
    val dueDate: String? = null,
    val sourceHash: String? = null,
    @ColumnInfo(defaultValue = "'Sonstiges'") val category: String = "Sonstiges",
    val estimatedDurationMinutes: Int? = null,
    @ColumnInfo(defaultValue = "'unbekannt'") val effort: String = "unbekannt",
    @ColumnInfo(defaultValue = "'unbekannt'") val location: String = "unbekannt",
    val doableFromHome: Boolean? = null,
    @ColumnInfo(defaultValue = "'unbekannt'") val energyLevel: String = "unbekannt",
    @ColumnInfo(defaultValue = "''") val analysisReason: String = "",
    @ColumnInfo(defaultValue = "''") val sender: String = "",
    @ColumnInfo(defaultValue = "''") val dependsOnTaskIds: String = "",
    @ColumnInfo(defaultValue = "0") val lastReminderAt: Long = 0L,
    @ColumnInfo(defaultValue = "1") val remindersEnabled: Boolean = true
)

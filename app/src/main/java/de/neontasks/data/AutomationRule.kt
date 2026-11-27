package de.neontasks.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "automation_rules")
data class AutomationRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val phrase: String,
    // IGNORE prevents processing; REVIEW always requires manual confirmation.
    val action: String,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

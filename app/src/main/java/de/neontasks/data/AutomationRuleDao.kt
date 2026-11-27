package de.neontasks.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface AutomationRuleDao {
    @Query("SELECT * FROM automation_rules ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<AutomationRule>>
    @Query("SELECT * FROM automation_rules WHERE enabled = 1")
    suspend fun enabledRules(): List<AutomationRule>
    @Insert
    suspend fun insert(rule: AutomationRule): Long
    @Delete
    suspend fun delete(rule: AutomationRule)
    @Update
    suspend fun update(rule: AutomationRule)
}

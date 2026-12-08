package de.neontasks.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AiActionLogDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(action: AiActionLog): Long

    @Query("SELECT * FROM ai_action_log WHERE idempotencyKey = :key LIMIT 1")
    suspend fun findByIdempotencyKey(key: String): AiActionLog?

    @Query("SELECT * FROM ai_action_log WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AiActionLog?

    @Query("SELECT * FROM ai_action_log ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<AiActionLog>

    @Query("UPDATE ai_action_log SET status = :status, result = :result, updatedAt = :updatedAt WHERE id = :id AND status = :expectedStatus")
    suspend fun transition(id: String, expectedStatus: String, status: String, result: String, updatedAt: Long = System.currentTimeMillis()): Int
}

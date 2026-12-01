package de.neontasks.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingDecisionDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(decision: PendingDecision): Long

    @Query("SELECT * FROM pending_decisions ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<PendingDecision>>

    @Query("SELECT * FROM pending_decisions WHERE id = :id LIMIT 1")
    suspend fun get(id: String): PendingDecision?

    @Query("UPDATE pending_decisions SET status = :status WHERE id = :id AND status = 'OPEN'")
    suspend fun setStatus(id: String, status: String): Int
}

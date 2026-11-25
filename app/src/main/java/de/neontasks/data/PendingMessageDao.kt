package de.neontasks.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface PendingMessageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: PendingMessage): Long
    @Query("SELECT * FROM pending_messages WHERE traceId = :id LIMIT 1")
    suspend fun get(id: String): PendingMessage?
    @Query("UPDATE pending_messages SET attempts = attempts + 1 WHERE traceId = :id")
    suspend fun incrementAttempts(id: String)
    @Query("DELETE FROM pending_messages WHERE traceId = :id")
    suspend fun delete(id: String)
}

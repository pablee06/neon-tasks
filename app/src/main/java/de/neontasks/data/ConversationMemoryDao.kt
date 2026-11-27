package de.neontasks.data

import androidx.room.*

@Dao
interface ConversationMemoryDao {
    @Query("SELECT * FROM conversation_memory WHERE source = :source AND sender = :sender LIMIT 1")
    suspend fun get(source: String, sender: String): ConversationMemory?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(memory: ConversationMemory)
    @Query("DELETE FROM conversation_memory")
    suspend fun clearAll()
}

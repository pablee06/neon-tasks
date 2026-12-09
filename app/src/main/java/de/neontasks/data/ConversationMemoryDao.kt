package de.neontasks.data

import androidx.room.*

@Dao
interface ConversationMemoryDao {
    @Query("SELECT * FROM conversation_memory WHERE source = :source AND sender = :sender LIMIT 1")
    suspend fun get(source: String, sender: String): ConversationMemory?
    @Query("SELECT * FROM conversation_memory WHERE sender = :sender ORDER BY updatedAt DESC LIMIT 8")
    suspend fun getBySenderAcrossSources(sender: String): List<ConversationMemory>
    @Query("SELECT * FROM conversation_memory ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun getRecentAcrossAllConversations(limit: Int): List<ConversationMemory>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(memory: ConversationMemory)
    @Query("DELETE FROM conversation_memory")
    suspend fun clearAll()
}

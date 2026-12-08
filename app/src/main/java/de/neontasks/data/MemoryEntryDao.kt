package de.neontasks.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface MemoryEntryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: MemoryEntry)

    @Query("SELECT * FROM memory_entries WHERE active = 1 AND (expiresAt IS NULL OR expiresAt > :now) ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun getActive(now: Long, limit: Int): List<MemoryEntry>

    @Query("SELECT * FROM memory_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MemoryEntry?

    @Query("SELECT * FROM memory_entries WHERE category = :category AND content = :content ORDER BY updatedAt DESC LIMIT 1")
    suspend fun findExact(category: String, content: String): MemoryEntry?

    @Query("UPDATE memory_entries SET active = 0, updatedAt = :updatedAt WHERE id = :id")
    suspend fun deactivate(id: String, updatedAt: Long): Int

    @Query("DELETE FROM memory_entries WHERE id = :id")
    suspend fun delete(id: String): Int

    @Query("DELETE FROM memory_entries")
    suspend fun deleteAll()

    @Query("DELETE FROM memory_entries WHERE expiresAt IS NOT NULL AND expiresAt <= :now")
    suspend fun removeExpired(now: Long): Int
}

package de.neontasks.ai

import android.content.Context
import de.neontasks.data.AppDatabase
import de.neontasks.data.MemoryEntry
import java.util.Locale
import java.util.UUID

/** Local-first storage and retrieval for durable user-approved memory. */
class MemoryManager(context: Context) {
    private val dao = AppDatabase.get(context.applicationContext).memoryEntryDao()

    suspend fun save(
        category: String,
        content: String,
        source: String,
        confidence: Double = 1.0,
        expiresAt: Long? = null
    ): MemoryEntry {
        require(category.isNotBlank()) { "Kategorie fehlt" }
        require(content.isNotBlank()) { "Gedächtnisinhalt ist leer" }
        val now = System.currentTimeMillis()
        val normalizedCategory = category.trim().lowercase(Locale.ROOT)
        val normalizedContent = content.trim()
        val existing = dao.findExact(normalizedCategory, normalizedContent)
        val entry = MemoryEntry(
            id = existing?.id ?: UUID.randomUUID().toString(),
            category = normalizedCategory,
            content = normalizedContent,
            source = source.take(120),
            confidence = confidence.coerceIn(0.0, 1.0),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            active = true,
            expiresAt = expiresAt
        )
        dao.upsert(entry)
        return entry
    }

    suspend fun relevantTo(query: String, limit: Int = 12): List<MemoryEntry> {
        if (query.isBlank()) return emptyList()
        val words = tokens(query)
        if (words.isEmpty()) return emptyList()
        return dao.getActive(System.currentTimeMillis(), 200)
            .map { entry -> entry to tokens(entry.content + " " + entry.category).intersect(words).size }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<MemoryEntry, Int>> { it.second }.thenByDescending { it.first.updatedAt })
            .take(limit)
            .map { it.first }
    }

    suspend fun allActive(): List<MemoryEntry> = dao.getActive(System.currentTimeMillis(), 200)
    suspend fun deactivate(id: String): Boolean = dao.deactivate(id, System.currentTimeMillis()) > 0
    suspend fun delete(id: String): Boolean = dao.delete(id) > 0
    suspend fun clear(): Unit = dao.deleteAll()

    private fun tokens(value: String): Set<String> = value.lowercase(Locale.ROOT)
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.length >= 3 }
        .toSet()
}

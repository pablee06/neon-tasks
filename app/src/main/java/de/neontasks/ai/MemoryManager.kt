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

    /** Merge near-duplicate facts instead of accumulating several stale copies. */
    suspend fun learnOrUpdate(category: String, content: String, source: String, confidence: Double = 1.0): MemoryEntry {
        require(content.isNotBlank()) { "Gedächtnisinhalt ist leer" }
        val normalizedCategory = category.trim().lowercase(Locale.ROOT)
        val incomingTokens = tokens(content)
        val similar = dao.getActive(System.currentTimeMillis(), 200)
            .filter { it.category == normalizedCategory }
            .map { it to similarity(incomingTokens, tokens(it.content)) }
            .filter { it.second >= 0.72 }
            .maxByOrNull { it.second }?.first
        val mergedContent = if (similar == null || similar.content.equals(content.trim(), true)) content.trim() else content.trim()
        val now = System.currentTimeMillis()
        val entry = MemoryEntry(
            id = similar?.id ?: UUID.randomUUID().toString(), category = normalizedCategory,
            content = mergedContent, source = source.take(120), confidence = confidence.coerceIn(0.0, 1.0),
            createdAt = similar?.createdAt ?: now, updatedAt = now, active = true, expiresAt = null
        )
        dao.upsert(entry)
        return entry
    }

    /** Explicit forget requests deactivate matching entries; unrelated memories remain untouched. */
    suspend fun forgetMatching(text: String): Int {
        val queryTokens = tokens(text)
        if (queryTokens.isEmpty()) return 0
        val matches = dao.getActive(System.currentTimeMillis(), 200).filter { entry ->
            val entryTokens = tokens(entry.content)
            entryTokens.intersect(queryTokens).size.toDouble() / queryTokens.size.coerceAtLeast(1) >= 0.5
        }
        matches.forEach { dao.deactivate(it.id, System.currentTimeMillis()) }
        return matches.size
    }

    suspend fun removeExpired() = dao.removeExpired(System.currentTimeMillis())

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

    private fun similarity(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return a.intersect(b).size.toDouble() / a.union(b).size.toDouble()
    }

    private fun tokens(value: String): Set<String> = value.lowercase(Locale.ROOT)
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.length >= 3 }
        .toSet()
}

package de.neontasks.ai

import android.content.Context
import de.neontasks.data.MemoryEntry

/** Shared context assembly used by NYXO's AI features. */
class NyxoIntelligenceCore(context: Context) {
    private val memoryManager = MemoryManager(context.applicationContext)

    suspend fun buildMemoryContext(userInput: String, maxEntries: Int = 8): String {
        val memories: List<MemoryEntry> = memoryManager.relevantTo(userInput, maxEntries.coerceIn(1, 20))
        if (memories.isEmpty()) return "Keine passenden Langzeitgedächtnis-Einträge vorhanden."
        return memories.joinToString(separator = "\n") { entry ->
            "- [${entry.category}; Sicherheit ${(entry.confidence * 100).toInt()}%] ${entry.content}"
        }
    }

    fun memoryManager(): MemoryManager = memoryManager
}

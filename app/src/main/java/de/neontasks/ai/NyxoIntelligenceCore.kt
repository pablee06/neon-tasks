package de.neontasks.ai

import android.content.Context
import de.neontasks.data.AppDatabase
import de.neontasks.data.MemoryEntry
import de.neontasks.data.Task

/** Central entry point for memory context and dependency-aware task planning. */
class NyxoIntelligenceCore(context: Context) {
    private val appContext = context.applicationContext
    private val database = AppDatabase.get(appContext)
    private val memoryManager = MemoryManager(appContext)
    private val taskChains = TaskChainManager(database)

    suspend fun buildMemoryContext(userInput: String, maxEntries: Int = 8): String {
        memoryManager.removeExpired()
        val memories: List<MemoryEntry> = memoryManager.relevantTo(userInput, maxEntries.coerceIn(1, 20))
        if (memories.isEmpty()) return "Keine passenden Langzeitgedächtnis-Einträge vorhanden."
        return memories.joinToString(separator = "\n") { entry ->
            "- [${entry.category}; Sicherheit ${(entry.confidence * 100).toInt()}%] ${entry.content}"
        }
    }

    suspend fun taskChainStatus() = taskChains.status(database.taskDao().openTasksForContext())
    suspend fun taskChainStatus(tasks: List<Task>) = taskChains.status(tasks)
    suspend fun validateDependencies(taskId: Long, dependencies: List<Long>) = taskChains.validateDependencies(taskId, dependencies)
    suspend fun rememberExplicitly(category: String, content: String, source: String = "explicit-user-request"): MemoryEntry =
        memoryManager.learnOrUpdate(category, content, source, 1.0)
    suspend fun forgetMatching(text: String): Int = memoryManager.forgetMatching(text)
    fun memoryManager(): MemoryManager = memoryManager
}

package de.neontasks.ai

import de.neontasks.data.AppDatabase
import de.neontasks.data.Task

/** Validates and explains task dependencies. IDs are always resolved against Room data. */
class TaskChainManager(private val database: AppDatabase) {
    data class ChainStatus(val ready: List<Task>, val blocked: Map<Long, List<Long>>, val completed: Int, val total: Int)

    suspend fun status(): ChainStatus = status(database.taskDao().allTasksSnapshot())

    suspend fun status(tasks: List<Task>): ChainStatus {
        val byId = tasks.associateBy { it.id }
        val blocked = linkedMapOf<Long, List<Long>>()
        val ready = mutableListOf<Task>()
        tasks.filterNot { it.done }.forEach { task ->
            val dependencies = parseIds(task.dependsOnTaskIds)
            val unresolved = dependencies.filter { id ->
                val dependency = byId[id] ?: return@filter true
                !dependency.done
            }
            if (unresolved.isEmpty()) ready += task else blocked[task.id] = unresolved
        }
        return ChainStatus(ready, blocked, tasks.count { it.done }, tasks.size)
    }

    /** Prevents self-links, missing references and circular task chains. */
    suspend fun validateDependencies(taskId: Long, dependencies: List<Long>): List<Long> {
        val dao = database.taskDao()
        val all = dao.allTasksSnapshot().associateBy { it.id }
        val accepted = dependencies.distinct().filter { it != taskId && it in all }
        return accepted.filter { candidate -> !reaches(candidate, taskId, all, mutableSetOf()) }
    }

    private fun reaches(current: Long, target: Long, tasks: Map<Long, Task>, visited: MutableSet<Long>): Boolean {
        if (current == target) return true
        if (!visited.add(current)) return false
        return parseIds(tasks[current]?.dependsOnTaskIds.orEmpty()).any { reaches(it, target, tasks, visited) }
    }

    private fun parseIds(value: String): List<Long> = value.split(',').mapNotNull { it.trim().toLongOrNull() }.distinct()
}

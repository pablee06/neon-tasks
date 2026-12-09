package de.neontasks.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY done ASC, createdAt DESC")
    fun observeAll(): Flow<List<Task>>

    // The home-screen widget only displays tasks that are still open.
    @Query("SELECT * FROM tasks WHERE done = 0 ORDER BY createdAt DESC LIMIT 8")
    suspend fun widgetTasks(): List<Task>

    @Query("SELECT * FROM tasks WHERE done = 0 AND source = :source AND (sender = :sender OR sender = '') ORDER BY createdAt DESC LIMIT 30")
    suspend fun openTasksForConversation(source: String, sender: String): List<Task>

    // Kontextübergreifender Abgleich: Nachrichten aus anderen Apps können dieselbe Aufgabe betreffen.
    @Query("SELECT * FROM tasks WHERE done = 0 ORDER BY createdAt DESC LIMIT 50")
    suspend fun openTasksForContext(): List<Task>

    // Abgesagte Aufgaben bleiben als Verlauf erhalten, damit eine spätere Rücknahme erkannt werden kann.
    @Query("SELECT * FROM tasks WHERE done = 1 AND analysisReason LIKE 'Abgesagt:%' ORDER BY createdAt DESC LIMIT 20")
    suspend fun cancelledTasksForContext(): List<Task>

    @Query("SELECT * FROM tasks ORDER BY createdAt DESC LIMIT 500")
    suspend fun allTasksSnapshot(): List<Task>

    @Query("SELECT EXISTS(SELECT 1 FROM tasks WHERE done = 0 AND lower(trim(title)) = lower(trim(:title)) AND COALESCE(dueDate, '') = COALESCE(:dueDate, '') AND category = :category)")
    suspend fun existsOpenTaskByTitleAndDate(title: String, dueDate: String?, category: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(task: Task): Long

    @Query("SELECT EXISTS(SELECT 1 FROM tasks WHERE sourceHash = :hash)")
    suspend fun existsBySourceHash(hash: String): Boolean

    @Update
    suspend fun update(task: Task)

    @Query("UPDATE tasks SET done = :done WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean): Int

    // Atomarer Wechsel verhindert verlorene Updates bei schnellen Widget-Taps.
    @Query("UPDATE tasks SET done = CASE WHEN done = 0 THEN 1 ELSE 0 END WHERE id = :id")
    suspend fun toggleDone(id: Long): Int

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): Task?

    @Query("SELECT * FROM tasks WHERE done = 0 AND remindersEnabled = 1 AND lastReminderAt < :before")
    suspend fun tasksForReminder(before: Long): List<Task>

    @Query("UPDATE tasks SET lastReminderAt = :at WHERE id = :id")
    suspend fun markReminded(id: Long, at: Long)
}

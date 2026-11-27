package de.neontasks.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.neontasks.MainActivity
import de.neontasks.R
import de.neontasks.data.AppDatabase
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("neon_ai_settings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("smart_reminders_enabled", true)) return Result.success()
        val now = System.currentTimeMillis()
        val dao = AppDatabase.get(applicationContext).taskDao()
        val candidates = dao.tasksForReminder(now - TimeUnit.HOURS.toMillis(20))
        val today = LocalDate.now()
        var sent = 0
        for (task in candidates) {
            val due = try { task.dueDate?.let { LocalDate.parse(it) } } catch (_: Exception) { null }
            val overdue = due != null && !due.isAfter(today)
            val stale = task.createdAt <= now - TimeUnit.DAYS.toMillis(3) && (due == null || !due.isAfter(today))
            if (!overdue && !stale) continue
            try {
                val manager = applicationContext.getSystemService(NotificationManager::class.java)
                if (Build.VERSION.SDK_INT >= 26) {
                    manager.createNotificationChannel(NotificationChannel(CHANNEL, "NYXO Erinnerungen", NotificationManager.IMPORTANCE_DEFAULT))
                }
                val intent = Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                val pending = android.app.PendingIntent.getActivity(applicationContext, task.id.toInt(), intent, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
                val detail = if (overdue) "Fällig: ${task.dueDate}" else "Seit mindestens 3 Tagen offen"
                val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification_check)
                    .setContentTitle("NYXO · Aufgabe wartet noch")
                    .setContentText(task.title)
                    .setStyle(NotificationCompat.BigTextStyle().bigText("${task.title}\n$detail"))
                    .setContentIntent(pending)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build()
                NotificationManagerCompat.from(applicationContext).notify((task.id % Int.MAX_VALUE).toInt(), notification)
                dao.markReminded(task.id, now)
                sent++
            } catch (e: SecurityException) {
                DebugLog.write(applicationContext, "REMINDER_PERMISSION", "Benachrichtigungsberechtigung fehlt: ${e.message}")
                return Result.success()
            } catch (e: Exception) {
                DebugLog.write(applicationContext, "REMINDER_ERROR", "task=${task.id}: ${e.message}")
            }
        }
        if (sent > 0) DebugLog.write(applicationContext, "SMART_REMINDERS_SENT", "$sent Erinnerungen gesendet")
        return Result.success()
    }

    companion object {
        private const val CHANNEL = "nyxo_smart_reminders"
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ReminderWorker>(12, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("nyxo-smart-reminders", ExistingPeriodicWorkPolicy.UPDATE, request)
        }
        fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork("nyxo-smart-reminders") }
    }
}

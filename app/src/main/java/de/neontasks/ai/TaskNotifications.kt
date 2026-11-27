package de.neontasks.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONObject
import android.os.Build
import androidx.core.app.NotificationCompat
import de.neontasks.MainActivity

object TaskNotifications {
    private const val CHANNEL = "neon_new_tasks"
    fun show(context: Context, taskId: Long, title: String, source: String, sender: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(CHANNEL, "Neue Aufgaben", NotificationManager.IMPORTANCE_DEFAULT))
        val intent = Intent(context, MainActivity::class.java).putExtra("task_id", taskId).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(context, taskId.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Neue Aufgabe hinzugefügt").setContentText(title).setStyle(NotificationCompat.BigTextStyle().bigText("$title\nQuelle: $source${if (sender.isNotBlank()) " · Absender: $sender" else ""}")).setContentIntent(pending).setAutoCancel(true).build()
        manager.notify((taskId % Int.MAX_VALUE).toInt(), notification)
        DebugLog.write(context, "TASK_NOTIFICATION_SENT", "taskId=$taskId | source=$source")
    }

    fun showConfirmation(context: Context, candidate: JSONObject, source: String, sender: String, originalMessage: String, traceId: String, index: Int) {
        val title = candidate.optString("title").trim().take(180)
        if (title.isBlank()) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Neue Aufgaben", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val notificationId = ("$traceId-$index".hashCode() and 0x7fffffff).coerceAtLeast(1)
        fun actionIntent(action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, TaskConfirmationReceiver::class.java).apply {
                this.action = action
                putExtra(TaskConfirmationReceiver.EXTRA_TITLE, title)
                putExtra(TaskConfirmationReceiver.EXTRA_CANDIDATE, candidate.toString())
                putExtra(TaskConfirmationReceiver.EXTRA_SOURCE, source)
                putExtra(TaskConfirmationReceiver.EXTRA_SENDER, sender)
                putExtra(TaskConfirmationReceiver.EXTRA_MESSAGE, originalMessage)
                putExtra(TaskConfirmationReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            return PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val confirm = actionIntent(TaskConfirmationReceiver.ACTION_CONFIRM, notificationId * 2)
        val dismiss = actionIntent(TaskConfirmationReceiver.ACTION_DISMISS, notificationId * 2 + 1)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Mögliche Aufgabe erkannt")
            .setContentText(title)
            .setStyle(NotificationCompat.BigTextStyle().bigText("Ist das wirklich eine Aufgabe für dich?\n$title\n\nQuelle: $source${if (sender.isNotBlank()) " · Absender: $sender" else ""}"))
            .addAction(android.R.drawable.checkbox_on_background, "Als Aufgabe speichern", confirm)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Keine Aufgabe", dismiss)
            .setAutoCancel(true)
            .build()
        manager.notify(notificationId, notification)
        DebugLog.write(context, "TASK_CONFIRMATION_NOTIFICATION", "TRACE_ID=$traceId | title=$title")
    }

    fun showFailure(context: Context, source: String, sender: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(CHANNEL, "Neue Aufgaben", NotificationManager.IMPORTANCE_DEFAULT))
        val n = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_alert).setContentTitle("Nachricht konnte nicht verarbeitet werden").setContentText("$source${if (sender.isNotBlank()) " · $sender" else ""}: Gemini-Verarbeitung fehlgeschlagen. Debugprotokoll prüfen.").setAutoCancel(true).build()
        try { manager.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), n) }
        catch (e: SecurityException) { DebugLog.write(context, "TASK_NOTIFICATION_ERROR", "Berechtigung fehlt: ${e.message}") }
    }
}

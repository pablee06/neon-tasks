package de.neontasks.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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
    fun showFailure(context: Context, source: String, sender: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(CHANNEL, "Neue Aufgaben", NotificationManager.IMPORTANCE_DEFAULT))
        val n = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_alert).setContentTitle("Nachricht konnte nicht verarbeitet werden").setContentText("$source${if (sender.isNotBlank()) " · $sender" else ""}: Gemini-Verarbeitung fehlgeschlagen. Debugprotokoll prüfen.").setAutoCancel(true).build()
        try { manager.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), n) }
        catch (e: SecurityException) { DebugLog.write(context, "TASK_NOTIFICATION_ERROR", "Berechtigung fehlt: ${e.message}") }
    }
}

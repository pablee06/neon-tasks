package de.neontasks.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import de.neontasks.MainActivity
import de.neontasks.R
import org.json.JSONObject

/** Central styling for all notifications created by NYXO. */
object TaskNotifications {
    // A new channel ID is intentional: Android keeps the settings of an existing channel,
    // including its old importance and sound settings, even after an app update.
    private const val CHANNEL = "nyxo_notifications_v2"
    private const val CHANNEL_NAME = "NYXO Benachrichtigungen"
    private const val NYXO_CYAN = 0xFF12CFFF.toInt()

    private fun ensureChannel(context: Context): NotificationManager {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Neue Aufgaben, Rückfragen und Hinweise von NYXO"
                enableLights(true)
                lightColor = NYXO_CYAN
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
        return manager
    }

    private fun baseBuilder(context: Context): NotificationCompat.Builder {
        val logo = BitmapFactory.decodeResource(context.resources, R.drawable.ic_launcher_foreground)
        return NotificationCompat.Builder(context, CHANNEL)
            // The transparent NYXO logo is used as the status-bar icon. Android renders
            // its alpha mask in the system notification color, as required for small icons.
            .setSmallIcon(R.drawable.ic_notification_check)
            .setLargeIcon(logo)
            .setColor(NYXO_CYAN)
            .setColorized(false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
    }

    private fun sourceLine(source: String, sender: String): String {
        val cleanSource = source.ifBlank { "Nachricht" }
        return if (sender.isNotBlank()) "$cleanSource  ·  $sender" else cleanSource
    }

    fun show(context: Context, taskId: Long, title: String, source: String, sender: String) {
        val manager = ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java)
            .putExtra("task_id", taskId)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context,
            taskId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val details = sourceLine(source, sender)
        val notification = baseBuilder(context)
            .setContentTitle("NYXO  ·  Aufgabe hinzugefügt")
            .setContentText(title)
            .setSubText(details)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle("Aufgabe erfolgreich hinzugefügt")
                    .bigText("$title\n\n$details")
                    .setSummaryText("NYXO · Deine Aufgaben im Blick")
            )
            .setContentIntent(pending)
            .build()

        manager.notify((taskId % Int.MAX_VALUE).toInt(), notification)
        DebugLog.write(context, "TASK_NOTIFICATION_SENT", "taskId=$taskId | source=$source")
    }

    fun showConfirmation(
        context: Context,
        candidate: JSONObject,
        source: String,
        sender: String,
        originalMessage: String,
        traceId: String,
        index: Int,
        decisionId: String
    ) {
        val title = candidate.optString("title").trim().take(180)
        if (title.isBlank()) return

        val manager = ensureChannel(context)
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
                putExtra(TaskConfirmationReceiver.EXTRA_DECISION_ID, decisionId)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val confirm = actionIntent(TaskConfirmationReceiver.ACTION_CONFIRM, notificationId * 2)
        val dismiss = actionIntent(TaskConfirmationReceiver.ACTION_DISMISS, notificationId * 2 + 1)
        val details = sourceLine(source, sender)

        val openIntent = Intent(context, MainActivity::class.java)
            .putExtra("open_decisions", true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val openPending = PendingIntent.getActivity(
            context, notificationId, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = baseBuilder(context)
            .setContentIntent(openPending)
            .setContentTitle("NYXO  ·  Aufgabe erkannt?")
            .setContentText(title)
            .setSubText(details)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle("Ist das eine Aufgabe für dich?")
                    .bigText("$title\n\nNYXO hat in einer Nachricht möglicherweise eine Aufgabe erkannt.\n$details")
                    .setSummaryText("Bitte kurz bestätigen")
            )
            .addAction(R.drawable.ic_notification_check, "Aufgabe speichern", confirm)
            .addAction(R.drawable.ic_notification_close, "Ignorieren", dismiss)
            .setAutoCancel(false)
            .build()

        manager.notify(notificationId, notification)
        DebugLog.write(context, "TASK_CONFIRMATION_NOTIFICATION", "TRACE_ID=$traceId | title=$title")
    }


    fun showCalendarUpdateConfirmation(context: Context, candidate: JSONObject, source: String, sender: String, traceId: String, index: Int) {
        val eventId = candidate.optLong("event_id", -1L)
        if (eventId <= 0L) return
        val notificationId = ("calendar-$traceId-$index".hashCode() and 0x7fffffff).coerceAtLeast(1)
        fun actionIntent(action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, TaskConfirmationReceiver::class.java).apply {
                this.action = action
                putExtra(TaskConfirmationReceiver.EXTRA_CANDIDATE, candidate.toString())
                putExtra(TaskConfirmationReceiver.EXTRA_SOURCE, source)
                putExtra(TaskConfirmationReceiver.EXTRA_SENDER, sender)
                putExtra(TaskConfirmationReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            return PendingIntent.getBroadcast(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val confirm = actionIntent(TaskConfirmationReceiver.ACTION_CONFIRM_CALENDAR, notificationId * 2)
        val dismiss = actionIntent(TaskConfirmationReceiver.ACTION_DISMISS, notificationId * 2 + 1)
        val oldTitle = candidate.optString("current_title", "Kalendertermin")
        val newTitle = candidate.optString("new_title").ifBlank { oldTitle }
        val oldStart = candidate.optLong("current_start_epoch_ms", 0L)
        val start = candidate.optLong("new_start_epoch_ms", 0L)
        val formatter = java.text.SimpleDateFormat("EEE, dd.MM. · HH:mm", java.util.Locale.GERMANY)
        val oldTimeText = if (oldStart > 0L) formatter.format(java.util.Date(oldStart)) else "bisheriger Zeitpunkt unbekannt"
        val newTimeText = if (start > 0L) formatter.format(java.util.Date(start)) else "Zeitpunkt bleibt unverändert"
        val isCancellation = candidate.optString("action").equals("CANCEL", true)
        val newDescription = candidate.optString("new_description")
        val notification = baseBuilder(context)
            .setContentTitle(if (isCancellation) "NYXO · Terminabsage erkannt" else "NYXO · Terminänderung erkannt")
            .setContentText(if (isCancellation) oldTitle else newTitle)
            .setSubText(sourceLine(source, sender))
            .setStyle(NotificationCompat.BigTextStyle().setBigContentTitle(if (isCancellation) "Soll NYXO diesen Termin absagen?" else "Soll NYXO diesen Termin ändern?").bigText(if (isCancellation) "$oldTitle\nBisher: $oldTimeText\n\n${candidate.optString("reason", "Absage in einer Nachricht erkannt")}" else "$oldTitle → $newTitle\nBisher: $oldTimeText\nNeu: $newTimeText${if (newDescription.isNotBlank()) "\nZusatzinfo: ${newDescription.take(240)}" else ""}\n\n${candidate.optString("reason", "Änderung in einer Nachricht erkannt")}").setSummaryText(if (isCancellation) "Terminabsage bestätigen" else "Kalenderänderung bestätigen"))
            .addAction(R.drawable.ic_notification_check, if (isCancellation) "Termin absagen" else "Termin ändern", confirm)
            .addAction(R.drawable.ic_notification_close, "Ignorieren", dismiss)
            .setAutoCancel(false)
            .build()
        ensureChannel(context).notify(notificationId, notification)
        DebugLog.write(context, "CALENDAR_CONFIRMATION_REQUESTED", "TRACE_ID=$traceId | eventId=$eventId | action=${candidate.optString("action")} | title=$newTitle")
    }


    fun showReviewQuestion(context: Context, question: String, source: String, sender: String, traceId: String) {
        val manager = ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).putExtra("open_decisions", true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(context, ("review-$traceId".hashCode() and 0x7fffffff), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val details = sourceLine(source, sender)
        val notification = baseBuilder(context)
            .setContentTitle("NYXO · Rückfrage")
            .setContentText(question.take(180))
            .setSubText(details)
            .setStyle(NotificationCompat.BigTextStyle().setBigContentTitle("NYXO ist sich nicht sicher").bigText("$question\n\nNYXO hat nichts automatisch geändert. Öffne die App und prüfe den Vorgang.\n$details").setSummaryText("Keine Änderung ohne deine Bestätigung"))
            .setContentIntent(pending)
            .build()
        manager.notify(("review-$traceId".hashCode() and 0x7fffffff), notification)
        DebugLog.write(context, "REVIEW_QUESTION_SENT", "TRACE_ID=$traceId | $question")
    }

    fun showFailure(context: Context, source: String, sender: String) {
        val manager = ensureChannel(context)
        val details = sourceLine(source, sender)
        val notification = baseBuilder(context)
            .setContentTitle("NYXO  ·  Verarbeitung fehlgeschlagen")
            .setContentText("Eine Nachricht konnte nicht analysiert werden.")
            .setSubText(details)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle("Nachricht konnte nicht verarbeitet werden")
                    .bigText("Die Analyse ist fehlgeschlagen. Deine Nachricht wurde nicht als Aufgabe gespeichert.\n\n$details\n\nÖffne NYXO und prüfe das Debugprotokoll für weitere Informationen.")
                    .setSummaryText("NYXO · Fehlerdetails im Debugprotokoll")
            )
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .build()

        try {
            manager.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
        } catch (e: SecurityException) {
            DebugLog.write(context, "TASK_NOTIFICATION_ERROR", "Berechtigung fehlt: ${e.message}")
        }
    }
}

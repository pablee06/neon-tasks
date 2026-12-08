package de.neontasks.ai

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import java.security.MessageDigest

class MessageNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        DebugLog.write(this, "LISTENER", "Benachrichtigungszugriff verbunden")
        scope.launch {
            try {
                val pending = de.neontasks.data.AppDatabase.get(applicationContext).pendingMessageDao().getRecoverable()
                if (pending.isNotEmpty()) {
                    MessageQueue.recover(applicationContext, pending.map { it.traceId })
                    DebugLog.write(applicationContext, "QUEUE_RECOVERY", "${pending.size} gespeicherte Nachricht(en) zur Verarbeitung vorgemerkt")
                }
            } catch (e: Exception) {
                DebugLog.write(applicationContext, "QUEUE_RECOVERY_ERROR", "${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    override fun onListenerDisconnected() {
        DebugLog.write(this, "LISTENER", "Benachrichtigungszugriff getrennt")
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName ?: return
        val source = when (packageName) {
            "com.google.android.gm" -> "Gmail"
            "com.whatsapp", "com.whatsapp.w4b" -> "WhatsApp"
            "com.google.android.apps.messaging", "com.samsung.android.messaging",
            "com.android.mms", "com.samsung.android.app.messaging" -> "SMS"
            "com.instagram.android" -> "Instagram"
            "com.ebay.mobile", "com.ebay.mobile.de" -> "eBay"
            else -> return
        }
        val prefs = getSharedPreferences("neon_ai_settings", MODE_PRIVATE)
        val preferenceKey = if (source == "eBay") "enabled_eBay" else "enabled_$source"
        val defaultEnabled = source !in setOf("Instagram", "eBay")
        if (!prefs.getBoolean(preferenceKey, defaultEnabled)) {
            DebugLog.write(this, "NOTIFICATION_SKIP", "$source ist in den Einstellungen deaktiviert")
            return
        }
        val extras = sbn.notification.extras ?: return
        val sender = extras.getCharSequence("android.title")?.toString()?.trim().orEmpty()
        val text = buildString {
            extras.getCharSequence("android.bigText")?.toString()?.let { append(it) }
            if (isBlank()) extras.getCharSequence("android.text")?.toString()?.let { append(it) }
            if (isBlank()) {
                val lines = extras.getCharSequenceArray("android.textLines")
                lines?.forEach { line -> if (isNotBlank()) append(" "); append(line) }
            }
        }.trim()
        if (text.isBlank() || text.length < 4) {
            DebugLog.write(this, "NOTIFICATION_SKIP", "$source: Benachrichtigung enthält keinen auswertbaren Text")
            return
        }
        val content = "$source|$sender|$text"
        val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray()).joinToString("") { "%02x".format(it) }
        val traceId = digest.take(24)
        scope.launch {
            try {
                val dao = de.neontasks.data.AppDatabase.get(applicationContext).pendingMessageDao()
                val inserted = dao.insert(de.neontasks.data.PendingMessage(traceId, source, sender, text))
                if (inserted == -1L) {
                    val reset = dao.resetFailed(traceId)
                    if (reset > 0) {
                        DebugLog.write(applicationContext, "QUEUE_REACTIVATED", "TRACE_ID=$traceId | zuvor fehlgeschlagene Nachricht erneut eingereiht")
                        MessageQueue.enqueue(applicationContext, traceId)
                    } else {
                        DebugLog.write(applicationContext, "DUPLICATE", "TRACE_ID=$traceId | Nachricht bereits in Warteschlange")
                    }
                } else {
                    DebugLog.startMessage(applicationContext, traceId, source, sender, text)
                    MessageQueue.enqueue(applicationContext, traceId)
                }
            } catch (e: Exception) {
                DebugLog.write(applicationContext, "DATABASE_ERROR", "TRACE_ID=$traceId | Queue konnte nicht gespeichert werden: ${e.message}\n${e.stackTraceToString()}")
            }
        }
    }
}

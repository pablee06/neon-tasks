package de.neontasks.ai

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.security.MessageDigest

class MessageNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName ?: return
        val source = when (packageName) {
            "com.google.android.gm" -> "Gmail"
            "com.whatsapp", "com.whatsapp.w4b" -> "WhatsApp"
            "com.google.android.apps.messaging", "com.samsung.android.messaging",
            "com.android.mms", "com.samsung.android.app.messaging" -> "SMS"
            else -> return
        }
        val prefs = getSharedPreferences("neon_ai_settings", MODE_PRIVATE)
        if (!prefs.getBoolean("enabled_$source", true)) return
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
        if (text.isBlank() || text.length < 4) return
        val content = "$source|$sender|$text"
        val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray()).joinToString("") { "%02x".format(it) }
        val seen = getSharedPreferences("neon_ai_seen", MODE_PRIVATE)
        if (seen.getBoolean(digest, false)) return
        seen.edit().putBoolean(digest, true).apply()
        // Keep the deduplication store bounded.
        if (seen.all.size > 500) seen.edit().clear().apply()
        scope.launch { GeminiTaskAnalyzer.analyzeAndSave(applicationContext, source, sender, text) }
    }
}

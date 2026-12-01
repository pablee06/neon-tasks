package de.neontasks.ai

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import de.neontasks.data.AppDatabase
import de.neontasks.data.PendingMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Reads only clearly-labelled outgoing message bubbles while a WhatsApp chat is visible.
 * It does not attempt to access WhatsApp's private database or hidden/background chats.
 */
class WhatsAppOutgoingAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val knownBubbleLabels = ConcurrentHashMap.newKeySet<String>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        DebugLog.write(this, "WHATSAPP_OUTGOING_LISTENER", "Bedienungshilfen-Dienst verbunden")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val packageName = event.packageName?.toString() ?: return
        if (packageName !in WHATSAPP_PACKAGES) return

        val prefs = getSharedPreferences("neon_ai_settings", MODE_PRIVATE)
        if (!prefs.getBoolean("whatsapp_outgoing_accessibility_enabled", false) ||
            !prefs.getBoolean("enabled_WhatsApp", true)) return

        val root = rootInActiveWindow ?: return
        val candidates = mutableListOf<String>()
        collectOutgoingMessages(root, candidates, 0)
        val labels = candidates.distinct()

        // Establish a baseline when opening a chat or scrolling. This prevents NYXO from
        // treating old messages already on screen as newly sent messages.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            knownBubbleLabels.addAll(labels)
            return
        }

        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) return

        labels.forEach { label ->
            if (knownBubbleLabels.add(label)) enqueueOutgoingMessage(label)
        }
    }

    private fun collectOutgoingMessages(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > MAX_DEPTH || out.size >= MAX_MESSAGES_PER_EVENT) return

        // WhatsApp exposes outgoing bubbles with localized accessibility descriptions on
        // supported versions. We deliberately require an explicit outgoing marker so incoming
        // messages, chat titles and the text composer are not mistaken for sent messages.
        val description = node.contentDescription?.toString()?.trim().orEmpty()
        extractOutgoingText(description)?.let { if (it.length >= 2) out.add("$it\u0000$description") }

        for (i in 0 until node.childCount) {
            if (out.size >= MAX_MESSAGES_PER_EVENT) break
            collectOutgoingMessages(node.getChild(i), out, depth + 1)
        }
    }

    private fun extractOutgoingText(description: String): String? {
        if (description.isBlank()) return null
        val normalized = description.trim()
        val prefixes = listOf("Du:", "You:", "Du hast gesendet:", "You sent:", "Du hast gesendet ", "You sent ")
        val prefix = prefixes.firstOrNull { normalized.startsWith(it, ignoreCase = true) } ?: return null
        val message = normalized.substring(prefix.length).trim()
        val withoutTime = message.replace(Regex(",\\s*\\d{1,2}:\\d{2}(?:\\s*(?:AM|PM|Uhr))?(?:,.*)?$", RegexOption.IGNORE_CASE), "").trim()
        return withoutTime.takeIf { it.isNotBlank() && !it.equals("Nachricht", ignoreCase = true) }
    }

    private fun enqueueOutgoingMessage(candidate: String) {
        val parts = candidate.split('\u0000', limit = 2)
        val message = parts.firstOrNull().orEmpty()
        val accessibilityLabel = parts.getOrNull(1).orEmpty()
        if (message.isBlank()) return
        val sender = "Eigene Nachricht"
        // Include WhatsApp's full accessibility label (often including the sent time) so that
        // a later, separate message with identical wording is not mistaken for the same bubble.
        val content = "WhatsApp|$sender|$accessibilityLabel"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(content.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val traceId = digest.take(24)

        scope.launch {
            try {
                val dao = AppDatabase.get(applicationContext).pendingMessageDao()
                val inserted = dao.insert(PendingMessage(traceId, "WhatsApp (gesendet)", sender, message))
                if (inserted == -1L) {
                    DebugLog.write(applicationContext, "WHATSAPP_OUTGOING_DUPLICATE", "TRACE_ID=$traceId | Gesendete Nachricht bereits erfasst")
                } else {
                    DebugLog.startMessage(applicationContext, traceId, "WhatsApp (gesendet)", sender, message)
                    DebugLog.write(applicationContext, "WHATSAPP_OUTGOING_CAPTURED", "TRACE_ID=$traceId | Eigene WhatsApp-Nachricht erkannt")
                    MessageQueue.enqueue(applicationContext, traceId)
                }
            } catch (e: Exception) {
                DebugLog.write(applicationContext, "WHATSAPP_OUTGOING_ERROR", "TRACE_ID=$traceId | ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        super.onDestroy()
    }

    companion object {
        private val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
        private const val MAX_DEPTH = 35
        private const val MAX_MESSAGES_PER_EVENT = 20
    }
}

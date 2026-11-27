package de.neontasks.ai

import android.content.BroadcastReceiver
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject

class CalendarEventConfirmationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                if (notificationId != -1) context.getSystemService(NotificationManager::class.java).cancel(notificationId)
                if (intent.action == ACTION_CONFIRM) {
                    val candidate = JSONObject(intent.getStringExtra(EXTRA_CANDIDATE).orEmpty())
                    CalendarEventManager.createFromCandidate(context, candidate, intent.getStringExtra(EXTRA_SOURCE).orEmpty(), intent.getStringExtra(EXTRA_SENDER).orEmpty())
                } else {
                    DebugLog.write(context, "CALENDAR_EVENT_DISMISSED", intent.getStringExtra(EXTRA_CANDIDATE).orEmpty().take(300))
                }
            } catch (e: Exception) {
                DebugLog.write(context, "CALENDAR_EVENT_CONFIRMATION_ERROR", "${e.javaClass.simpleName}: ${e.message}")
            } finally { pending.finish() }
        }
    }

    companion object {
        const val ACTION_CONFIRM = "de.neontasks.action.CONFIRM_CALENDAR_EVENT"
        const val ACTION_DISMISS = "de.neontasks.action.DISMISS_CALENDAR_EVENT"
        const val EXTRA_CANDIDATE = "calendar_candidate_json"
        const val EXTRA_SOURCE = "calendar_candidate_source"
        const val EXTRA_SENDER = "calendar_candidate_sender"
        const val EXTRA_NOTIFICATION_ID = "calendar_notification_id"
    }
}

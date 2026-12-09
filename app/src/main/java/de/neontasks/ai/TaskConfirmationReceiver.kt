package de.neontasks.ai

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.app.NotificationManager
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import de.neontasks.data.AppDatabase
import de.neontasks.data.Task
import org.json.JSONObject
import java.security.MessageDigest

class TaskConfirmationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Entfernt genau die Abstimmungs-Benachrichtigung, sobald eine Auswahl getroffen wurde.
                val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                if (notificationId != -1) {
                    context.getSystemService(NotificationManager::class.java).cancel(notificationId)
                }
                val action = intent.action
                val decisionId = intent.getStringExtra(EXTRA_DECISION_ID)
                val database = AppDatabase.get(context)
                if (decisionId != null && action == ACTION_DISMISS) {
                    database.pendingDecisionDao().setStatus(decisionId, "IGNORED")
                }
                if (action == ACTION_CONFIRM_CALENDAR) {
                    val candidate = JSONObject(intent.getStringExtra(EXTRA_CANDIDATE).orEmpty())
                    val eventId = candidate.optLong("event_id", -1L)
                    if (eventId > 0L) {
                        val changed = CalendarEventManager.createFromCandidate(context, candidate, intent.getStringExtra(EXTRA_SOURCE).orEmpty(), intent.getStringExtra(EXTRA_SENDER).orEmpty())
                        DebugLog.write(context, if (changed) "CALENDAR_ACTION_CONFIRMED" else "CALENDAR_ACTION_NOT_APPLIED", "eventId=$eventId | action=${candidate.optString("action")}")
                    }
                    return@launch
                }
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                if (title.isBlank()) return@launch
                if (action == ACTION_CONFIRM) {
                    val candidate = JSONObject(intent.getStringExtra(EXTRA_CANDIDATE).orEmpty())
                    val source = intent.getStringExtra(EXTRA_SOURCE).orEmpty()
                    val sender = intent.getStringExtra(EXTRA_SENDER).orEmpty()
                    val originalMessage = intent.getStringExtra(EXTRA_MESSAGE).orEmpty()
                    val dueDate = candidate.optString("due_date").takeIf { it.isNotBlank() && it != "null" }
                    val identity = title.lowercase().replace(Regex("\\s+"), " ").trim() + "|" + (dueDate ?: "")
                    val hash = MessageDigest.getInstance("SHA-256")
                        .digest("$source|$sender|$originalMessage|$identity".toByteArray())
                        .joinToString("") { "%02x".format(it) }
                    val dao = database.taskDao()
                    val category = candidate.optString("category", "Sonstiges").takeIf {
                        it in setOf("Arbeit", "Privat", "Schule", "IT", "Einkauf", "Haushalt", "Gesundheit", "Finanzen", "Termine", "Sonstiges")
                    } ?: "Sonstiges"
                    val duration = candidate.optInt("estimated_duration_minutes", -1).takeIf { it in 1..10080 }
                    val effort = candidate.optString("effort", "unbekannt").lowercase().takeIf { it in setOf("niedrig", "mittel", "hoch", "unbekannt") } ?: "unbekannt"
                    val location = candidate.optString("location", "unbekannt").lowercase().takeIf { it in setOf("zuhause", "unterwegs", "arbeitsplatz", "online", "unbekannt") } ?: "unbekannt"
                    val doableFromHome = if (candidate.has("doable_from_home") && !candidate.isNull("doable_from_home")) candidate.optBoolean("doable_from_home") else null
                    val energy = candidate.optString("energy_level", "unbekannt").lowercase().takeIf { it in setOf("niedrig", "mittel", "hoch", "unbekannt") } ?: "unbekannt"
                    val result = database.withTransaction {
                        if (decisionId != null && database.pendingDecisionDao().get(decisionId)?.status != "OPEN") {
                            -1L
                        } else if (dao.existsOpenTaskByTitleAndDate(title, dueDate, category)) {
                            if (decisionId != null) database.pendingDecisionDao().setStatus(decisionId, "ACCEPTED")
                            -2L
                        } else {
                            val insertedId = dao.insert(Task(
                                title = title.take(180), source = source, dueDate = dueDate,
                                sourceHash = hash, category = category, estimatedDurationMinutes = duration,
                                effort = effort, location = location, doableFromHome = doableFromHome,
                                energyLevel = energy, analysisReason = candidate.optString("analysis_reason", "Manuell bestätigt").take(300), sender = sender
                            ))
                            val persisted = insertedId != -1L || dao.existsBySourceHash(hash)
                            if (persisted && decisionId != null) database.pendingDecisionDao().setStatus(decisionId, "ACCEPTED")
                            if (insertedId != -1L) insertedId else if (persisted) -2L else -1L
                        }
                    }
                    when {
                        result > 0L -> {
                            DebugLog.write(context, "TASK_CONFIRMED", "taskId=$result | title=$title | source=$source")
                            TaskNotifications.show(context, result, title, source, sender)
                            de.neontasks.widget.TasksWidgetProvider.refresh(context)
                        }
                        result == -2L -> DebugLog.write(context, "TASK_CONFIRM_DUPLICATE", "title=$title | source=$source")
                        else -> DebugLog.write(context, "TASK_CONFIRMATION_STALE", "decisionId=$decisionId | Entscheidung bereits bearbeitet oder nicht gespeichert")
                    }
                } else if (action == ACTION_DISMISS) {
                    DebugLog.write(context, "TASK_SUGGESTION_DISMISSED", "title=$title")
                }
            } catch (e: Exception) {
                DebugLog.write(context, "TASK_CONFIRMATION_ERROR", "${e.javaClass.simpleName}: ${e.message}")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_CONFIRM = "de.neontasks.action.CONFIRM_TASK"
        const val ACTION_DISMISS = "de.neontasks.action.DISMISS_TASK"
        const val ACTION_CONFIRM_CALENDAR = "de.neontasks.action.CONFIRM_CALENDAR_UPDATE"
        const val EXTRA_TITLE = "candidate_title"
        const val EXTRA_CANDIDATE = "candidate_json"
        const val EXTRA_SOURCE = "candidate_source"
        const val EXTRA_SENDER = "candidate_sender"
        const val EXTRA_MESSAGE = "candidate_message"
        const val EXTRA_NOTIFICATION_ID = "confirmation_notification_id"
        const val EXTRA_DECISION_ID = "decision_id"
    }
}

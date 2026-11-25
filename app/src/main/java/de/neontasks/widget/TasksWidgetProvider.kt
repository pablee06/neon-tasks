package de.neontasks.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import de.neontasks.MainActivity
import de.neontasks.R
import de.neontasks.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TasksWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refresh(context)
    }

    companion object {
        private const val MAX_WIDGET_TASKS = 3
        private val TASK_VIEW_IDS = intArrayOf(
            R.id.widget_task_1,
            R.id.widget_task_2,
            R.id.widget_task_3
        )

        fun refresh(context: Context) {
            val appContext = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                val tasks = AppDatabase.get(appContext).taskDao().widgetTasks()
                val manager = AppWidgetManager.getInstance(appContext)
                val component = ComponentName(appContext, TasksWidgetProvider::class.java)
                val widgetIds = manager.getAppWidgetIds(component)

                widgetIds.forEach { widgetId ->
                    val views = RemoteViews(appContext.packageName, R.layout.widget_tasks)

                    // Tapping anywhere on the widget opens the app.
                    val openAppIntent = Intent(appContext, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val openAppPendingIntent = PendingIntent.getActivity(
                        appContext,
                        0,
                        openAppIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)

                    val visibleTasks = tasks.take(MAX_WIDGET_TASKS)
                    TASK_VIEW_IDS.forEachIndexed { index, viewId ->
                        if (index < visibleTasks.size) {
                            val task = visibleTasks[index]
                            val priority = when (task.priority) {
                                3 -> "KRITISCH"
                                2 -> "HOCH"
                                else -> "NORMAL"
                            }
                            views.setTextViewText(viewId, "• ${task.title}  [$priority]")
                            views.setViewVisibility(viewId, View.VISIBLE)
                        } else {
                            views.setTextViewText(viewId, "")
                            views.setViewVisibility(viewId, View.GONE)
                        }
                    }

                    views.setViewVisibility(
                        R.id.widget_empty,
                        if (visibleTasks.isEmpty()) View.VISIBLE else View.GONE
                    )
                    views.setTextViewText(
                        R.id.widget_count,
                        if (visibleTasks.isEmpty()) "" else "DEINE OFFENEN AUFGABEN"
                    )

                    manager.updateAppWidget(widgetId, views)
                }
            }
        }
    }
}

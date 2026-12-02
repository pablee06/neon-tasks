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

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        refresh(context)
    }

    companion object {
        private val TASK_VIEW_IDS = intArrayOf(
            R.id.widget_task_1, R.id.widget_task_2,
            R.id.widget_task_3, R.id.widget_task_4,
            R.id.widget_task_5, R.id.widget_task_6,
            R.id.widget_task_7, R.id.widget_task_8
        )

        // The launcher reports the available widget size in dp.
        // More vertical space means more tasks can be shown.
        private fun taskLimitForHeight(heightDp: Int): Int = when {
            heightDp <= 110 -> 2
            heightDp <= 150 -> 4
            heightDp <= 210 -> 6
            else -> 8
        }

        fun refresh(context: Context) {
            val appContext = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                val tasks = AppDatabase.get(appContext).taskDao().widgetTasks()
                val manager = AppWidgetManager.getInstance(appContext)
                val component = ComponentName(appContext, TasksWidgetProvider::class.java)
                val widgetIds = manager.getAppWidgetIds(component)

                widgetIds.forEach { widgetId ->
                    val options = manager.getAppWidgetOptions(widgetId)
                    val heightDp = options.getInt(
                        AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 150
                    )
                    val limit = taskLimitForHeight(heightDp)
                    val visibleTasks = tasks.take(limit)
                    val views = RemoteViews(appContext.packageName, R.layout.widget_tasks)

                    val openAppIntent = Intent(appContext, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val openAppPendingIntent = PendingIntent.getActivity(
                        appContext, 0, openAppIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)

                    TASK_VIEW_IDS.forEachIndexed { index, viewId ->
                        if (index < visibleTasks.size) {
                            val task = visibleTasks[index]
                            views.setTextViewText(viewId, "□  ${task.title}")
                            views.setViewVisibility(viewId, View.VISIBLE)
                            val toggleIntent = Intent(appContext, WidgetActionReceiver::class.java).apply {
                                putExtra(WidgetActionReceiver.EXTRA_TASK_ID, task.id)
                            }
                            val togglePendingIntent = PendingIntent.getBroadcast(
                                appContext,
                                task.id.hashCode(),
                                toggleIntent,
                                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                            )
                            views.setOnClickPendingIntent(viewId, togglePendingIntent)
                        } else {
                            views.setTextViewText(viewId, "")
                            views.setOnClickPendingIntent(viewId, null)
                            views.setViewVisibility(viewId, View.GONE)
                        }
                    }

                    views.setViewVisibility(
                        R.id.widget_empty,
                        if (visibleTasks.isEmpty()) View.VISIBLE else View.GONE
                    )
                    val header = if (tasks.isEmpty()) {
                        ""
                    } else {
                        "OPEN TASKS  •  ${visibleTasks.size}/${tasks.size}"
                    }
                    views.setTextViewText(R.id.widget_count, header)
                    manager.updateAppWidget(widgetId, views)
                }
            }
        }
    }
}

package de.neontasks.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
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
        fun refresh(context: Context) {
            CoroutineScope(Dispatchers.IO).launch {
                val tasks = AppDatabase.get(context).taskDao().widgetTasks()
                val manager = AppWidgetManager.getInstance(context)
                val component = ComponentName(context, TasksWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                ids.forEach { id ->
                    val views = RemoteViews(context.packageName, R.layout.widget_tasks)
                    views.removeAllViews(R.id.task_rows)
                    views.setViewVisibility(
                        R.id.widget_empty,
                        if (tasks.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
                    )
                    tasks.forEach { task ->
                        val row = RemoteViews(context.packageName, R.layout.widget_task_row)
                        row.setTextViewText(R.id.task_text, task.title)
                        row.setBoolean(R.id.task_check, "setChecked", task.done)
                        if (task.done) row.setTextColor(R.id.task_text, 0xFF788395.toInt())
                        val intent = Intent(context, WidgetActionReceiver::class.java)
                            .putExtra(WidgetActionReceiver.EXTRA_TASK_ID, task.id)
                        val pending = PendingIntent.getBroadcast(
                            context, task.id.toInt(), intent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        row.setOnClickPendingIntent(R.id.task_check, pending)
                        views.addView(R.id.task_rows, row)
                    }
                    manager.updateAppWidget(id, views)
                }
            }
        }
    }
}

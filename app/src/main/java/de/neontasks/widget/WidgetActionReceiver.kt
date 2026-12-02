package de.neontasks.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import de.neontasks.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        if (id < 0) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDatabase.get(context).taskDao()
                dao.toggleDone(id)
                TasksWidgetProvider.refresh(context)
            } catch (error: Exception) {
                android.util.Log.e("NYXO_WIDGET", "Aufgabenstatus konnte nicht geändert werden", error)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_TASK_ID = "task_id"
    }
}

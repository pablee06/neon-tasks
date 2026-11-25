package de.neontasks

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.neontasks.data.AppDatabase
import de.neontasks.data.Task
import de.neontasks.widget.TasksWidgetProvider
import kotlinx.coroutines.launch

private val Background = Color(0xFF090B12)
private val Panel = Color(0xFF141824)
private val Cyan = Color(0xFF35E5FF)
private val Purple = Color(0xFFB45CFF)
private val Muted = Color(0xFF9AA5B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = AppDatabase.get(this).taskDao()
        setContent {
            val tasks by dao.observeAll().collectAsState(initial = emptyList())
            var input by remember { mutableStateOf("") }
            var priority by remember { mutableIntStateOf(1) }
            val scope = rememberCoroutineScope()

            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, secondary = Purple, background = Background,
                surface = Panel, onBackground = Color.White, onSurface = Color.White
            )) {
                Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                    Column(Modifier.fillMaxSize().padding(20.dp)) {
                        Text("NEON TASKS", color = Cyan, fontSize = 25.sp, fontWeight = FontWeight.Black)
                        Text("// PERSONAL TASK SYSTEM", color = Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(22.dp))

                        val done = tasks.count { it.done }
                        val progress = if (tasks.isEmpty()) 0f else done.toFloat() / tasks.size
                        Card(colors = CardDefaults.cardColors(containerColor = Panel),
                            shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("TAGESFORTSCHRITT", color = Muted, fontSize = 11.sp,
                                        modifier = Modifier.weight(1f))
                                    Text("$done / ${tasks.size}", color = Cyan, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.height(10.dp))
                                LinearProgressIndicator(progress = { progress },
                                    modifier = Modifier.fillMaxWidth().height(7.dp),
                                    color = Cyan, trackColor = Color(0xFF303849))
                            }
                        }

                        Spacer(Modifier.height(18.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = Panel),
                            shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.padding(14.dp)) {
                                Text("NEUE AUFGABE", color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BasicTextField(
                                        value = input, onValueChange = { input = it },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                                        decorationBox = { inner ->
                                            Box {
                                                if (input.isBlank()) Text("Was steht an?", color = Muted)
                                                inner()
                                            }
                                        }
                                    )
                                    IconButton(onClick = {
                                        val title = input.trim()
                                        if (title.isNotEmpty()) {
                                            scope.launch {
                                                dao.insert(Task(title = title, priority = priority))
                                                TasksWidgetProvider.refresh(this@MainActivity)
                                            }
                                            input = ""
                                        }
                                    }) {
                                        Icon(Icons.Default.Add, contentDescription = "Aufgabe hinzufügen", tint = Cyan)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("NORMAL" to 1, "HOCH" to 2, "KRITISCH" to 3).forEach { (label, value) ->
                                        FilterChip(selected = priority == value,
                                            onClick = { priority = value }, label = { Text(label, fontSize = 10.sp) })
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(18.dp))
                        Text("DEINE AUFGABEN", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        if (tasks.isEmpty()) {
                            Text("Noch keine Aufgaben. Das lässt sich ändern.", color = Muted,
                                modifier = Modifier.padding(top = 18.dp))
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(tasks, key = { it.id }) { task ->
                                    Card(colors = CardDefaults.cardColors(containerColor = Panel),
                                        shape = RoundedCornerShape(14.dp)) {
                                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = task.done, onCheckedChange = { checked ->
                                                scope.launch {
                                                    dao.update(task.copy(done = checked))
                                                    TasksWidgetProvider.refresh(this@MainActivity)
                                                }
                                            }, colors = CheckboxDefaults.colors(checkedColor = Cyan,
                                                uncheckedColor = Muted))
                                            Column(Modifier.weight(1f)) {
                                                Text(task.title,
                                                    color = if (task.done) Muted else Color.White,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium)
                                                Text(when (task.priority) {
                                                    3 -> "KRITISCH"
                                                    2 -> "HOHE PRIORITÄT"
                                                    else -> "NORMAL"
                                                }, color = if (task.priority == 3) Purple else Muted, fontSize = 9.sp)
                                            }
                                            IconButton(onClick = {
                                                scope.launch {
                                                    dao.delete(task.id)
                                                    TasksWidgetProvider.refresh(this@MainActivity)
                                                }
                                            }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Löschen", tint = Muted)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

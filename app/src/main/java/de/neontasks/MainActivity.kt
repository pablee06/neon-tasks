package de.neontasks

import android.os.Bundle
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import de.neontasks.ai.SecureKeyStore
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
            var geminiKey by remember { mutableStateOf(SecureKeyStore.read(this@MainActivity).orEmpty()) }
            var keySaved by remember { mutableStateOf(false) }
            var gmailEnabled by remember { mutableStateOf(getSharedPreferences("neon_ai_settings", MODE_PRIVATE).getBoolean("enabled_Gmail", true)) }
            var whatsappEnabled by remember { mutableStateOf(getSharedPreferences("neon_ai_settings", MODE_PRIVATE).getBoolean("enabled_WhatsApp", true)) }
            var smsEnabled by remember { mutableStateOf(getSharedPreferences("neon_ai_settings", MODE_PRIVATE).getBoolean("enabled_SMS", true)) }
            val scope = rememberCoroutineScope()

            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, secondary = Purple, background = Background,
                surface = Panel, onBackground = Color.White, onSurface = Color.White
            )) {
                Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                    Column(Modifier.fillMaxSize().padding(20.dp)) {
                        Text("NEON TASKS", color = Cyan, fontSize = 25.sp, fontWeight = FontWeight.Black)
                        Text("// PERSONAL TASK SYSTEM", color = Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(16.dp))

                        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("NEON AI  //  NACHRICHTEN-ASSISTENT", color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text("Gemini API-Key", color = Muted, fontSize = 11.sp)
                                OutlinedTextField(
                                    value = geminiKey,
                                    onValueChange = { geminiKey = it; keySaved = false },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    placeholder = { Text("Gemini API-Key einfügen") },
                                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = Cyan, unfocusedBorderColor = Muted,
                                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                                        cursorColor = Cyan
                                    )
                                )
                                Button(onClick = {
                                    SecureKeyStore.save(this@MainActivity, geminiKey.trim())
                                    keySaved = true
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (keySaved) "API-Key gespeichert" else "API-Key verschlüsselt speichern")
                                }
                                Text("Nachrichtenquellen", color = Muted, fontSize = 11.sp)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = gmailEnabled, onCheckedChange = { gmailEnabled = it; getSharedPreferences("neon_ai_settings", MODE_PRIVATE).edit().putBoolean("enabled_Gmail", it).apply() })
                                    Text("Gmail", color = Color.White, modifier = Modifier.weight(1f))
                                    Checkbox(checked = whatsappEnabled, onCheckedChange = { whatsappEnabled = it; getSharedPreferences("neon_ai_settings", MODE_PRIVATE).edit().putBoolean("enabled_WhatsApp", it).apply() })
                                    Text("WhatsApp", color = Color.White)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = smsEnabled, onCheckedChange = { smsEnabled = it; getSharedPreferences("neon_ai_settings", MODE_PRIVATE).edit().putBoolean("enabled_SMS", it).apply() })
                                    Text("SMS", color = Color.White)
                                }
                                OutlinedButton(onClick = {
                                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Android-Benachrichtigungszugriff aktivieren")
                                }
                                Text("Die KI sendet den Inhalt passender Benachrichtigungen an Google Gemini. Nur aktivieren, wenn du damit einverstanden bist.", color = Muted, fontSize = 10.sp)
                            }
                        }

                        Spacer(Modifier.height(18.dp))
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
                                                if (task.source.isNotBlank() || !task.dueDate.isNullOrBlank()) {
                                                    Text(listOfNotNull(task.source.takeIf { it.isNotBlank() }, task.dueDate?.let { "Fällig: $it" }).joinToString(" · "), color = Muted, fontSize = 9.sp)
                                                }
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

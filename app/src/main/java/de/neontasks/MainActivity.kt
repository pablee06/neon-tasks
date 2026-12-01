package de.neontasks

import android.content.Intent
import android.Manifest
import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.neontasks.ai.DebugLog
import de.neontasks.ai.MessageLogEntry
import de.neontasks.ai.GeminiTaskAnalyzer
import de.neontasks.ai.SecureKeyStore
import de.neontasks.data.AppDatabase
import de.neontasks.data.Task
import de.neontasks.data.AutomationRule
import de.neontasks.ai.ReminderWorker
import androidx.core.content.ContextCompat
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
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 4101)
        }
        val reminderPrefs = getSharedPreferences("neon_ai_settings", MODE_PRIVATE)
        if (reminderPrefs.getBoolean("smart_reminders_enabled", true)) ReminderWorker.schedule(this) else ReminderWorker.cancel(this)
        val database = AppDatabase.get(this)
        val dao = database.taskDao()
        setContent {
            val tasks by dao.observeAll().collectAsState(initial = emptyList())
            val rules by database.automationRuleDao().observeAll().collectAsState(initial = emptyList())
            var calendarPermission by remember { mutableStateOf(
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
            ) }
            val calendarPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
                calendarPermission = grants[Manifest.permission.READ_CALENDAR] == true && grants[Manifest.permission.WRITE_CALENDAR] == true
            }
            var selectedTab by remember { mutableIntStateOf(0) }
            var input by remember { mutableStateOf("") }
            var geminiKey by remember { mutableStateOf(SecureKeyStore.read(this@MainActivity).orEmpty()) }
            var keySaved by remember { mutableStateOf(false) }
            val prefs = remember { getSharedPreferences("neon_ai_settings", MODE_PRIVATE) }
            var gmailEnabled by remember { mutableStateOf(prefs.getBoolean("enabled_Gmail", true)) }
            var whatsappEnabled by remember { mutableStateOf(prefs.getBoolean("enabled_WhatsApp", true)) }
            // The outgoing WhatsApp accessibility experiment was removed in NYXO 1.14.
            // Clear the legacy preference so no stale setting remains enabled.
            LaunchedEffect(Unit) { prefs.edit().remove("whatsapp_outgoing_accessibility_enabled").apply() }
            var smsEnabled by remember { mutableStateOf(prefs.getBoolean("enabled_SMS", true)) }
            var remindersEnabled by remember { mutableStateOf(prefs.getBoolean("smart_reminders_enabled", true)) }
            var privacyPseudonymsEnabled by remember { mutableStateOf(prefs.getBoolean("privacy_pseudonyms_enabled", true)) }
            var verboseLogs by remember { mutableStateOf(prefs.getBoolean("debug_verbose_payloads", false)) }
            var logs by remember { mutableStateOf(DebugLog.readMessages(this@MainActivity)) }
            val scope = rememberCoroutineScope()

            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, secondary = Purple, background = Background,
                surface = Panel, onBackground = Color.White, onSurface = Color.White
            )) {
                Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text("NYXO", color = Cyan, fontSize = 29.sp, fontWeight = FontWeight.Black,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                            letterSpacing = 3.sp)
                        Text("// PERSONAL TASK SYSTEM", color = Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(12.dp))
                        TabRow(selectedTabIndex = selectedTab, containerColor = Panel, contentColor = Cyan) {
                            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Aufgaben") })
                            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Plan") })
                            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Kalender") })
                            Tab(selected = selectedTab == 3, onClick = {
                                selectedTab = 3
                                logs = DebugLog.readMessages(this@MainActivity)
                            }, text = { Text("Einstellungen") })
                        }
                        Spacer(Modifier.height(12.dp))

                        if (selectedTab == 0) {
                            TasksScreen(
                                tasks = tasks,
                                input = input,
                                onInputChange = { input = it },
                                onAdd = {
                                    val title = input.trim()
                                    if (title.isNotEmpty()) {
                                        scope.launch {
                                            try {
                                                dao.insert(Task(title = title))
                                                DebugLog.write(this@MainActivity, "TASK", "Manuelle Aufgabe erstellt: $title")
                                                TasksWidgetProvider.refresh(this@MainActivity)
                                            } catch (e: Exception) {
                                                DebugLog.write(this@MainActivity, "DATABASE_ERROR", "Aufgabe konnte nicht erstellt werden: ${e.message}")
                                            }
                                        }
                                        input = ""
                                    }
                                },
                                onToggle = { task, checked ->
                                    scope.launch {
                                        try {
                                            val changed = dao.setDone(task.id, checked)
                                            DebugLog.write(this@MainActivity, "TASK_STATUS", "Aufgabe ${task.id} '${task.title}' -> done=$checked | DB-Zeilen=$changed")
                                            TasksWidgetProvider.refresh(this@MainActivity)
                                        } catch (e: Exception) {
                                            DebugLog.write(this@MainActivity, "DATABASE_ERROR", "Statusänderung für Aufgabe ${task.id} fehlgeschlagen: ${e.message}\n${e.stackTraceToString()}")
                                        }
                                    }
                                },
                                onDelete = { task ->
                                    scope.launch {
                                        try {
                                            dao.delete(task.id)
                                            DebugLog.write(this@MainActivity, "TASK", "Aufgabe gelöscht: ${task.id} ${task.title}")
                                            TasksWidgetProvider.refresh(this@MainActivity)
                                        } catch (e: Exception) {
                                            DebugLog.write(this@MainActivity, "DATABASE_ERROR", "Löschen fehlgeschlagen: ${e.message}")
                                        }
                                    }
                                }
                            )
                        } else if (selectedTab == 1) {
                            PlanScreen(tasks = tasks)
                        } else if (selectedTab == 2) {
                            CalendarScreen(
                                context = this@MainActivity,
                                tasks = tasks,
                                hasPermission = calendarPermission,
                                onRequestPermission = { calendarPermissionLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) }
                            )
                        } else {
                            SettingsScreen(
                                context = this@MainActivity,
                                rules = rules,
                                onAddRule = { phrase, action -> scope.launch { database.automationRuleDao().insert(AutomationRule(phrase = phrase, action = action)); DebugLog.write(this@MainActivity, "AUTOMATION_RULE_ADDED", "Phrase=$phrase | Aktion=$action") } },
                                onDeleteRule = { rule -> scope.launch { database.automationRuleDao().delete(rule); DebugLog.write(this@MainActivity, "AUTOMATION_RULE_DELETED", "Regel=${rule.id}") } },
                                remindersEnabled = remindersEnabled,
                                onRemindersChange = { enabled -> remindersEnabled = enabled; prefs.edit().putBoolean("smart_reminders_enabled", enabled).apply(); if (enabled) ReminderWorker.schedule(this@MainActivity) else ReminderWorker.cancel(this@MainActivity) },
                                privacyPseudonymsEnabled = privacyPseudonymsEnabled,
                                onPrivacyPseudonymsChange = { enabled -> privacyPseudonymsEnabled = enabled; prefs.edit().putBoolean("privacy_pseudonyms_enabled", enabled).apply(); DebugLog.write(this@MainActivity, "PRIVACY_SETTINGS", "Pseudonymisierung=${if (enabled) "aktiviert" else "deaktiviert"}") },
                                onClearMemory = { scope.launch { database.conversationMemoryDao().clearAll(); DebugLog.write(this@MainActivity, "CONVERSATION_MEMORY_CLEARED", "Gesprächsgedächtnis manuell gelöscht") } },
                                geminiKey = geminiKey,
                                onKeyChange = { geminiKey = it; keySaved = false },
                                keySaved = keySaved,
                                onSaveKey = {
                                    try {
                                        SecureKeyStore.save(this@MainActivity, geminiKey.trim())
                                        keySaved = true
                                        DebugLog.write(this@MainActivity, "SETTINGS", if (geminiKey.isBlank()) "Gemini API-Key entfernt" else "Gemini API-Key verschlüsselt gespeichert (Wert wird nie protokolliert)")
                                    } catch (e: Exception) {
                                        keySaved = false
                                        DebugLog.write(this@MainActivity, "KEY_ERROR", "API-Key konnte nicht gespeichert werden: ${e.javaClass.simpleName}: ${e.message}")
                                    }
                                },
                                gmailEnabled = gmailEnabled,
                                onGmailChange = { gmailEnabled = it; prefs.edit().putBoolean("enabled_Gmail", it).apply(); DebugLog.write(this@MainActivity, "SETTINGS", "Gmail aktiviert=$it") },
                                whatsappEnabled = whatsappEnabled,
                                onWhatsappChange = { whatsappEnabled = it; prefs.edit().putBoolean("enabled_WhatsApp", it).apply(); DebugLog.write(this@MainActivity, "SETTINGS", "WhatsApp aktiviert=$it") },
                                smsEnabled = smsEnabled,
                                onSmsChange = { smsEnabled = it; prefs.edit().putBoolean("enabled_SMS", it).apply(); DebugLog.write(this@MainActivity, "SETTINGS", "SMS aktiviert=$it") },
                                verboseLogs = verboseLogs,
                                onVerboseLogsChange = {
                                    verboseLogs = it
                                    prefs.edit().putBoolean("debug_verbose_payloads", it).apply()
                                    DebugLog.write(this@MainActivity, "SETTINGS", "Ausführliche Payload-Protokollierung=$it")
                                },
                                logs = logs,
                                onRefreshLogs = { logs = DebugLog.readMessages(this@MainActivity) },
                                onClearLogs = { DebugLog.clear(this@MainActivity); logs = DebugLog.readMessages(this@MainActivity) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TasksScreen(
    tasks: List<Task>,
    input: String,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit,
    onToggle: (Task, Boolean) -> Unit,
    onDelete: (Task) -> Unit
) {
    val done = tasks.count { it.done }
    val taskById = tasks.associateBy { it.id }
    val progress = if (tasks.isEmpty()) 0f else done.toFloat() / tasks.size
    Column(Modifier.fillMaxSize()) {
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("FORTSCHRITT", color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text("$done / ${tasks.size}", color = Cyan, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(7.dp), color = Cyan, trackColor = Color(0xFF303849))
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text("NEUE AUFGABE", color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = onInputChange,
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("Was steht an?") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Cyan, unfocusedBorderColor = Muted,
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            cursorColor = Cyan
                        )
                    )
                    IconButton(onClick = onAdd, enabled = input.isNotBlank()) {
                        Icon(Icons.Default.Add, contentDescription = "Aufgabe hinzufügen", tint = Cyan)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("DEINE AUFGABEN", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${tasks.count { !it.done }} offen · $done erledigt", color = Muted, fontSize = 10.sp)
        }
        Spacer(Modifier.height(8.dp))
        if (tasks.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Noch keine Aufgaben. Das lässt sich ändern.", color = Muted)
            }
        } else {
            // A bounded, weighted LazyColumn is important: the previous layout placed
            // it in an unbounded Column, which could break scrolling/touch interaction.
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tasks, key = { it.id }) { task ->
                    val dependencies = task.dependsOnTaskIds.split(",").mapNotNull { it.toLongOrNull() }.mapNotNull { taskById[it] }
                    val blocked = !task.done && dependencies.any { !it.done }
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = task.done,
                                onCheckedChange = { checked -> onToggle(task, checked) },
                                enabled = !blocked,
                                colors = CheckboxDefaults.colors(checkedColor = Cyan, uncheckedColor = Muted, disabledUncheckedColor = Muted.copy(alpha = 0.4f))
                            )
                            Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
                                Text(
                                    task.title,
                                    color = if (task.done) Muted else Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None
                                )
                                val details = buildList {
                                    add(task.category)
                                    task.estimatedDurationMinutes?.let { add(if (it >= 60) "${it / 60} h${if (it % 60 != 0) " ${it % 60} min" else ""}" else "$it min") }
                                    if (task.effort != "unbekannt") add("Aufwand: ${task.effort}")
                                    if (task.energyLevel != "unbekannt") add("Energie: ${task.energyLevel}")
                                    when (task.location) {
                                        "zuhause" -> add("Zuhause")
                                        "unterwegs" -> add("Unterwegs")
                                        "arbeitsplatz" -> add("Arbeitsplatz")
                                        "online" -> add("Online")
                                    }
                                    task.doableFromHome?.let { add(if (it) "Von zuhause möglich" else "Nicht von zuhause") }
                                    if (task.source.isNotBlank()) add(task.source)
                                    task.dueDate?.let { add("Fällig: $it") }
                                }
                                Text(details.joinToString(" · "), color = Muted, fontSize = 9.sp, lineHeight = 13.sp)
                                if (dependencies.isNotEmpty()) {
                                    Text("Wartet auf: ${dependencies.joinToString { it.title }}", color = if (blocked) Color(0xFFFFC66D) else Muted, fontSize = 9.sp)
                                }
                                if (task.analysisReason.isNotBlank()) {
                                    Text(task.analysisReason, color = Muted, fontSize = 9.sp, lineHeight = 12.sp)
                                }
                            }
                            IconButton(onClick = { onDelete(task) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Löschen", tint = Muted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanScreen(tasks: List<Task>) {
    val openTasks = tasks.filter { !it.done }
    val knownMinutes = openTasks.mapNotNull { it.estimatedDurationMinutes }.sum()
    val unknownCount = openTasks.count { it.estimatedDurationMinutes == null }
    val homeTasks = openTasks.filter { it.doableFromHome == true }
    val quickTasks = openTasks.filter { (it.estimatedDurationMinutes ?: Int.MAX_VALUE) <= 30 }
    val today = java.time.LocalDate.now().toString()
    val inTwoDays = java.time.LocalDate.now().plusDays(2).toString()
    val ordered = openTasks.sortedWith(compareBy<Task>(
        { task -> when {
            task.dueDate == null -> 2
            task.dueDate <= today -> 0
            task.dueDate <= inTwoDays -> 1
            else -> 2
        } },
        { it.dueDate ?: "9999-12-31" },
        { it.estimatedDurationMinutes ?: Int.MAX_VALUE },
        { it.createdAt }
    ))
    Column(Modifier.fillMaxSize()) {
        Text("DAILY PLANNER", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text("Ein realistischer Vorschlag aus deinen offenen Aufgaben. NYXO erfindet keine freien Kalenderzeiten.", color = Muted, fontSize = 10.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlanMetric("OFFEN", openTasks.size.toString(), Modifier.weight(1f))
            PlanMetric("GESCHÄTZT", if (unknownCount == openTasks.size && openTasks.isNotEmpty()) "n. a." else if (knownMinutes >= 60) "${knownMinutes / 60} h ${knownMinutes % 60} m" else "$knownMinutes min", Modifier.weight(1f))
            PlanMetric("ZUHAUSE", homeTasks.size.toString(), Modifier.weight(1f))
        }
        if (unknownCount > 0) {
            Spacer(Modifier.height(8.dp))
            Text("Bei $unknownCount ${if (unknownCount == 1) "Aufgabe fehlt" else "Aufgaben fehlen"} noch Zeitschätzungen. Diese werden nicht künstlich ergänzt.", color = Color(0xFFFFC66D), fontSize = 10.sp)
        }
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("GUT FÜR ZWISCHENDURCH", color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (quickTasks.isEmpty()) Text("Keine offenen Aufgaben mit höchstens 30 Minuten Schätzung.", color = Muted, fontSize = 11.sp)
                else quickTasks.take(4).forEach { Text("• ${it.title} · ${it.estimatedDurationMinutes} min", color = Color.White, fontSize = 11.sp) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("VON ZUHAUSE MACHBAR", color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (homeTasks.isEmpty()) Text("Keine Aufgaben sind als zuhause machbar markiert.", color = Muted, fontSize = 11.sp)
                else homeTasks.take(4).forEach { Text("• ${it.title}", color = Color.White, fontSize = 11.sp) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("EMPFOHLENE REIHENFOLGE", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text("Fristen zuerst, danach kurze Aufgaben. Unbekannte Angaben bleiben unbekannt.", color = Muted, fontSize = 10.sp)
        Spacer(Modifier.height(6.dp))
        if (ordered.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Alles erledigt. Ungewöhnlich effizient.", color = Muted) }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(ordered, key = { it.id }) { task ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(task.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            val meta = buildList {
                                add(task.category)
                                task.estimatedDurationMinutes?.let { add("${it} min") }
                                if (task.effort != "unbekannt") add("Aufwand ${task.effort}")
                                task.dueDate?.let { add("Frist $it") }
                                if (task.doableFromHome == true) add("Zuhause")
                            }
                            Text(meta.joinToString(" · "), color = Muted, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(13.dp)) {
        Column(Modifier.padding(10.dp)) {
            Text(label, color = Muted, fontSize = 9.sp)
            Text(value, color = Cyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SettingsScreen(
    context: ComponentActivity,
    rules: List<AutomationRule>,
    onAddRule: (String, String) -> Unit,
    onDeleteRule: (AutomationRule) -> Unit,
    remindersEnabled: Boolean,
    onRemindersChange: (Boolean) -> Unit,
    privacyPseudonymsEnabled: Boolean,
    onPrivacyPseudonymsChange: (Boolean) -> Unit,
    onClearMemory: () -> Unit,
    geminiKey: String,
    onKeyChange: (String) -> Unit,
    keySaved: Boolean,
    onSaveKey: () -> Unit,
    gmailEnabled: Boolean,
    onGmailChange: (Boolean) -> Unit,
    whatsappEnabled: Boolean,
    onWhatsappChange: (Boolean) -> Unit,
    smsEnabled: Boolean,
    onSmsChange: (Boolean) -> Unit,
    verboseLogs: Boolean,
    onVerboseLogsChange: (Boolean) -> Unit,
    logs: List<MessageLogEntry>,
    onRefreshLogs: () -> Unit,
    onClearLogs: () -> Unit
) {
    val settingsScope = rememberCoroutineScope()
    var availableModels by remember { mutableStateOf(GeminiTaskAnalyzer.cachedModels(context)) }
    var selectedModel by remember { mutableStateOf(GeminiTaskAnalyzer.selectedModel(context)) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var modelLoading by remember { mutableStateOf(false) }
    var modelStatus by remember { mutableStateOf("Ausgewähltes Modell wird zuerst verwendet. Bei temporären Fehlern probiert NEON TASKS automatisch die anderen Modelle.") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("NEON AI  //  GEMINI", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Gemini API-Key", color = Muted, fontSize = 11.sp)
                OutlinedTextField(
                    value = geminiKey,
                    onValueChange = onKeyChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Gemini API-Key einfügen") },
                    visualTransformation = PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Cyan, unfocusedBorderColor = Muted, focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Cyan)
                )
                Button(onClick = onSaveKey, modifier = Modifier.fillMaxWidth()) {
                    Text(if (keySaved) "API-Key gespeichert" else "API-Key verschlüsselt speichern")
                }
                Text("Der API-Key wird nicht in Debuglogs geschrieben. Für eine veröffentlichte App sollte die Gemini-Anfrage über ein eigenes Backend laufen.", color = Muted, fontSize = 10.sp)
                HorizontalDivider(color = Muted.copy(alpha = 0.25f))
                Text("GEMINI-MODELL", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Box {
                    OutlinedButton(onClick = { modelMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(selectedModel, modifier = Modifier.weight(1f))
                        Text("⌄")
                    }
                    DropdownMenu(expanded = modelMenuExpanded, onDismissRequest = { modelMenuExpanded = false }) {
                        availableModels.forEach { model ->
                            DropdownMenuItem(
                                text = { Text(model) },
                                onClick = {
                                    selectedModel = model
                                    GeminiTaskAnalyzer.saveSelectedModel(context, model)
                                    modelMenuExpanded = false
                                    modelStatus = "Standardmodell gespeichert: $model"
                                    DebugLog.write(context, "GEMINI_MODEL_SELECTED", "Standardmodell=$model")
                                }
                            )
                        }
                    }
                }
                Button(
                    onClick = {
                        if (geminiKey.isBlank()) {
                            modelStatus = "Bitte zuerst den Gemini API-Key speichern."
                        } else {
                            settingsScope.launch {
                                modelLoading = true
                                modelStatus = "Kostenlose Gemini-Modelle werden bei Google geprüft …"
                                try {
                                    availableModels = GeminiTaskAnalyzer.refreshAvailableModels(context, geminiKey.trim())
                                    if (selectedModel !in availableModels) {
                                        selectedModel = availableModels.first()
                                        GeminiTaskAnalyzer.saveSelectedModel(context, selectedModel)
                                    }
                                    modelStatus = "${availableModels.size} kostenlose Modelle für diesen API-Key gefunden."
                                    DebugLog.write(context, "GEMINI_MODELS_REFRESHED", "Verfügbare kostenlose Modelle=${availableModels.joinToString(",")}")
                                } catch (e: Exception) {
                                    modelStatus = "Modellliste konnte nicht aktualisiert werden: ${e.message}"
                                    DebugLog.write(context, "GEMINI_MODELS_ERROR", modelStatus)
                                } finally { modelLoading = false }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !modelLoading
                ) { Text(if (modelLoading) "Modelle werden geladen …" else "Kostenlose Modelle aktualisieren") }
                Text(modelStatus, color = Muted, fontSize = 10.sp)
                Text("Es werden nur bekannte Gemini-Textmodelle aus der kostenlosen Tarifliste angeboten. Verfügbarkeit und Kontingente hängen von deinem Google-API-Key ab.", color = Muted, fontSize = 10.sp)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("PERSÖNLICHE ERKENNUNG", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                var ownName by remember { mutableStateOf(context.getSharedPreferences("neon_ai_settings", 0).getString("own_name", "").orEmpty()) }
                var ownEmail by remember { mutableStateOf(context.getSharedPreferences("neon_ai_settings", 0).getString("own_email", "").orEmpty()) }
                OutlinedTextField(value = ownName, onValueChange = { ownName = it; context.getSharedPreferences("neon_ai_settings", 0).edit().putString("own_name", it).apply() }, label = { Text("Eigener Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = ownEmail, onValueChange = { ownEmail = it; context.getSharedPreferences("neon_ai_settings", 0).edit().putString("own_email", it).apply() }, label = { Text("Eigene E-Mail-Adresse") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                var threshold by remember { mutableFloatStateOf(context.getSharedPreferences("neon_ai_settings", 0).getInt("confidence_threshold", 85).toFloat()) }
                Text("Automatische Übernahme ab ${threshold.toInt()} % KI-Konfidenz", color = Color.White, fontSize = 12.sp)
                Slider(value = threshold, onValueChange = { threshold = it }, onValueChangeFinished = { context.getSharedPreferences("neon_ai_settings", 0).edit().putInt("confidence_threshold", threshold.toInt()).apply() }, valueRange = 60f..100f, steps = 39)
                Text("Unterhalb der Schwelle wird nichts automatisch gespeichert. Unklare Gruppenfragen werden zur Sicherheit nicht übernommen. Gmail-Header, CC und BCC sind aus Benachrichtigungen nicht zuverlässig verfügbar.", color = Muted, fontSize = 10.sp)
                Text("NACHRICHTENQUELLEN", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                SettingSwitch("Gmail", gmailEnabled, onGmailChange)
                SettingSwitch("WhatsApp", whatsappEnabled, onWhatsappChange)
                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Android-Benachrichtigungszugriff öffnen")
                }
                Text("Nachrichteninhalte werden zur Analyse an Google Gemini gesendet. Die lokale Pseudonymisierung bleibt aktiv, sofern du sie nicht ausschaltest.", color = Muted, fontSize = 10.sp)
                HorizontalDivider(color = Muted.copy(alpha = 0.25f))
                Text("DATENSCHUTZ VOR DEM KI-VERSAND", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                SettingSwitch("Private Daten vor Gemini pseudonymisieren", privacyPseudonymsEnabled, onPrivacyPseudonymsChange)
                Text("Standardmäßig aktiv: NYXO ersetzt erkannte Namen, Absender, E-Mail-Adressen, Telefonnummern, IBANs, Adressen und lange Nummern lokal durch Platzhalter. Gemini sieht z. B. [PERSON1] oder [EMAIL1]. Die Zuordnung bleibt nur während der Anfrage im Arbeitsspeicher. Antworten werden lokal zurückübersetzt. Die Erkennung kann nicht jede Person oder sensible Angabe sicher finden. Die lokale Debug-Historie enthält weiterhin Originalnachrichten. Für maximalen Schutz aktiviert lassen.", color = Color(0xFFFFC66D), fontSize = 10.sp)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("DEBUG-PROTOKOLL", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Jede Nachricht erscheint als kompakte Zeile mit Quelle, Uhrzeit und Ergebnis. Tippe sie an, um Nachrichtentext, Gemini-Anfrage, Serverantwort, HTTP-Status, erkannte Aufgaben und Fehlerdetails zu sehen.", color = Muted, fontSize = 10.sp)
                SettingSwitch("Ausführliche Nachrichteninhalte protokollieren", verboseLogs, onVerboseLogsChange)
                Text("Der Nachrichtentext wird in der aufklappbaren Historie lokal auf diesem Gerät gespeichert. Wenn ausführliche Logs aktiviert sind, werden zusätzlich der vollständige Anfrage-Prompt und die geparste Gemini-Antwort protokolliert. Die rohe Serverantwort und HTTP-Fehlerdetails werden zur Fehlersuche ebenfalls gespeichert. Der API-Key wird niemals protokolliert. Teile einen Debug-Export nur, wenn du die enthaltenen Nachrichteninhalte weitergeben möchtest.", color = Color(0xFFFFC66D), fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRefreshLogs, modifier = Modifier.weight(1f)) { Text("Aktualisieren") }
                    OutlinedButton(onClick = { onRefreshLogs(); val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "NEON TASKS Debug-Export").putExtra(Intent.EXTRA_TEXT, DebugLog.export(context)); context.startActivity(Intent.createChooser(share, "Debugprotokoll teilen")) }, modifier = Modifier.weight(1f)) { Text("Export") }
                    OutlinedButton(onClick = onClearLogs, modifier = Modifier.weight(1f)) { Text("Logs löschen") }
                }
                Text("${logs.size} Nachrichten / Vorgänge · neueste zuerst · zum Aufklappen antippen", color = Muted, fontSize = 10.sp)
                var expandedLogs by remember { mutableStateOf(setOf<String>()) }
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF080A0F)), shape = RoundedCornerShape(10.dp)) {
                    Column(Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 430.dp).verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (logs.isEmpty()) {
                            Text("Noch keine Nachrichten protokolliert. Sende eine Testnachricht und tippe auf Aktualisieren.", color = Muted, fontSize = 11.sp)
                        } else {
                            logs.take(100).forEach { entry ->
                                val expanded = entry.traceId in expandedLogs
                                val statusColor = when (entry.status) {
                                    "Erfolgreich" -> Color(0xFF65D69A)
                                    "Fehlgeschlagen", "Fehler" -> Color(0xFFFF7777)
                                    "Wird erneut versucht", "Wird verarbeitet" -> Color(0xFFFFC66D)
                                    else -> Muted
                                }
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = Panel),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        expandedLogs = if (expanded) expandedLogs - entry.traceId else expandedLogs + entry.traceId
                                    }
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(entry.source.uppercase(), color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            Spacer(Modifier.width(8.dp))
                                            Text(java.text.SimpleDateFormat("dd.MM. HH:mm:ss", java.util.Locale.GERMANY).format(java.util.Date(entry.timestamp)), color = Muted, fontSize = 10.sp)
                                            Spacer(Modifier.weight(1f))
                                            Text(entry.status, color = statusColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Text(entry.sender.ifBlank { entry.message.take(90).ifBlank { "Systemvorgang" } }, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        if (expanded) {
                                            HorizontalDivider(color = Muted.copy(alpha = 0.25f))
                                            Text("NACHRICHT", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                            Text(entry.message.ifBlank { "Kein Nachrichtentext vorhanden." }, color = Color.White, fontSize = 11.sp)
                                            Text("VERARBEITUNG / SERVER / FEHLER", color = Purple, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                            if (entry.details.isEmpty()) Text("Noch keine Detailinformationen vorhanden.", color = Muted, fontSize = 10.sp)
                                            entry.details.forEach { detail ->
                                                Text(detail, color = if (detail.contains("ERROR") || detail.contains("EXCEPTION") || detail.contains("HTTP=4") || detail.contains("HTTP=5")) Color(0xFFFF8585) else Color(0xFFB9C7D8), fontSize = 9.sp, lineHeight = 13.sp)
                                            }
                                            Text("TRACE: ${entry.traceId}", color = Muted, fontSize = 8.sp)
                                        } else {
                                            Text(if (entry.message.isNotBlank()) entry.message.take(110) else "Tippen für technische Details", color = Muted, fontSize = 10.sp, maxLines = 2)
                                        }
                                        Text(if (expanded) "▲ Zuklappen" else "▼ Details anzeigen", color = Cyan, fontSize = 9.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("INTELLIGENTE ERINNERUNGEN", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                SettingSwitch("Überfällige und lange offene Aufgaben erinnern", remindersEnabled, onRemindersChange)
                Text("NYXO prüft etwa alle 12 Stunden. Erinnerungen kommen bei Fälligkeit oder wenn eine Aufgabe mindestens 3 Tage offen ist. Dieselbe Aufgabe wird frühestens nach 20 Stunden erneut gemeldet.", color = Muted, fontSize = 10.sp)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            var phrase by remember { mutableStateOf("") }
            var action by remember { mutableStateOf("REVIEW") }
            var actionMenu by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("AUTOMATISCHE REGELN", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Wenn eine Nachricht die Phrase enthält, wird sie ignoriert oder immer zur Bestätigung vorgelegt.", color = Muted, fontSize = 10.sp)
                OutlinedTextField(value = phrase, onValueChange = { phrase = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nachricht enthält …") })
                Box {
                    OutlinedButton(onClick = { actionMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(if (action == "IGNORE") "Ignorieren" else "Nur mit Bestätigung", modifier = Modifier.weight(1f)); Text("⌄") }
                    DropdownMenu(expanded = actionMenu, onDismissRequest = { actionMenu = false }) {
                        DropdownMenuItem(text = { Text("Ignorieren") }, onClick = { action = "IGNORE"; actionMenu = false })
                        DropdownMenuItem(text = { Text("Nur mit Bestätigung") }, onClick = { action = "REVIEW"; actionMenu = false })
                    }
                }
                Button(onClick = { onAddRule(phrase.trim(), action); phrase = "" }, enabled = phrase.trim().length >= 2, modifier = Modifier.fillMaxWidth()) { Text("Regel hinzufügen") }
                if (rules.isEmpty()) Text("Noch keine Regeln angelegt.", color = Muted, fontSize = 10.sp)
                rules.forEach { rule ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Wenn Nachricht enthält: ${rule.phrase}", color = Color.White, fontSize = 11.sp)
                            Text(if (rule.action == "IGNORE") "Aktion: Ignorieren" else "Aktion: Bestätigung erforderlich", color = Muted, fontSize = 10.sp)
                        }
                        IconButton(onClick = { onDeleteRule(rule) }) { Icon(Icons.Default.Delete, contentDescription = "Regel löschen", tint = Muted) }
                    }
                    HorizontalDivider(color = Muted.copy(alpha = 0.2f))
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("KI-GEDÄCHTNIS", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("NYXO speichert die letzten Nachrichten je Absender und Quelle lokal, damit Folge-Nachrichten besser verstanden werden. Der Gesprächskontext wird zusammen mit der aktuellen Nachricht an Gemini gesendet.", color = Muted, fontSize = 10.sp)
                OutlinedButton(onClick = onClearMemory, modifier = Modifier.fillMaxWidth()) { Text("Gespeicherten Gesprächskontext löschen") }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("APP-INFORMATIONEN", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("NYXO Version ${BuildConfig.VERSION_NAME}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text("Build ${BuildConfig.VERSION_CODE} · Paket de.neontasks", color = Muted, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

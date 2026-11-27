package de.neontasks

import android.content.Intent
import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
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
        val dao = AppDatabase.get(this).taskDao()
        setContent {
            val tasks by dao.observeAll().collectAsState(initial = emptyList())
            var selectedTab by remember { mutableIntStateOf(0) }
            var input by remember { mutableStateOf("") }
            var priority by remember { mutableIntStateOf(1) }
            var geminiKey by remember { mutableStateOf(SecureKeyStore.read(this@MainActivity).orEmpty()) }
            var keySaved by remember { mutableStateOf(false) }
            val prefs = remember { getSharedPreferences("neon_ai_settings", MODE_PRIVATE) }
            var gmailEnabled by remember { mutableStateOf(prefs.getBoolean("enabled_Gmail", true)) }
            var whatsappEnabled by remember { mutableStateOf(prefs.getBoolean("enabled_WhatsApp", true)) }
            var smsEnabled by remember { mutableStateOf(prefs.getBoolean("enabled_SMS", true)) }
            var verboseLogs by remember { mutableStateOf(prefs.getBoolean("debug_verbose_payloads", false)) }
            var logs by remember { mutableStateOf(DebugLog.readMessages(this@MainActivity)) }
            val scope = rememberCoroutineScope()

            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, secondary = Purple, background = Background,
                surface = Panel, onBackground = Color.White, onSurface = Color.White
            )) {
                Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                    Column(
                        Modifier.fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0xFF101729), Background, Color(0xFF080A10))))
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(42.dp).background(
                                    Brush.linearGradient(listOf(Cyan.copy(alpha = 0.22f), Purple.copy(alpha = 0.22f))),
                                    RoundedCornerShape(14.dp)
                                ), contentAlignment = Alignment.Center
                            ) {
                                Text("✓", color = Cyan, fontSize = 27.sp, fontWeight = FontWeight.Black)
                            }
                            Spacer(Modifier.width(11.dp))
                            Column {
                                Text("NEON TASKS", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, letterSpacing = 1.4.sp)
                                Text("PERSONAL TASK SYSTEM", color = Cyan.copy(alpha = 0.78f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                            }
                        }
                        Spacer(Modifier.height(17.dp))
                        TabRow(selectedTabIndex = selectedTab, containerColor = Color(0xCC151D2D), contentColor = Cyan) {
                            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Aufgaben") })
                            Tab(selected = selectedTab == 1, onClick = {
                                selectedTab = 1
                                logs = DebugLog.readMessages(this@MainActivity)
                            }, text = { Text("Einstellungen") })
                        }
                        Spacer(Modifier.height(12.dp))

                        if (selectedTab == 0) {
                            TasksScreen(
                                tasks = tasks,
                                input = input,
                                onInputChange = { input = it },
                                priority = priority,
                                onPriorityChange = { priority = it },
                                onAdd = {
                                    val title = input.trim()
                                    if (title.isNotEmpty()) {
                                        scope.launch {
                                            try {
                                                dao.insert(Task(title = title, priority = priority))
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
                        } else {
                            SettingsScreen(
                                context = this@MainActivity,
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
    priority: Int,
    onPriorityChange: (Int) -> Unit,
    onAdd: () -> Unit,
    onToggle: (Task, Boolean) -> Unit,
    onDelete: (Task) -> Unit
) {
    val done = tasks.count { it.done }
    val progress = if (tasks.isEmpty()) 0f else done.toFloat() / tasks.size
    Column(Modifier.fillMaxSize()) {
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xE8172031)), shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Cyan.copy(alpha = 0.16f))) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("FORTSCHRITT", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                    Text("$done / ${tasks.size}", color = Cyan, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(7.dp), color = Cyan, trackColor = Color(0xFF303849))
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xE8172031)), shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Purple.copy(alpha = 0.18f))) {
            Column(Modifier.padding(12.dp)) {
                Text("NEUE AUFGABE", color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, fontFamily = FontFamily.Monospace)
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
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("NORMAL" to 1, "HOCH" to 2, "KRITISCH" to 3).forEach { (label, value) ->
                        FilterChip(selected = priority == value, onClick = { onPriorityChange(value) }, label = { Text(label, fontSize = 10.sp) })
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("DEINE AUFGABEN", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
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
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xE8172031)), shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.055f))) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = task.done,
                                onCheckedChange = { checked -> onToggle(task, checked) },
                                colors = CheckboxDefaults.colors(checkedColor = Cyan, uncheckedColor = Muted)
                            )
                            Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
                                Text(
                                    task.title,
                                    color = if (task.done) Muted else Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None
                                )
                                Text(when (task.priority) { 3 -> "KRITISCH"; 2 -> "HOHE PRIORITÄT"; else -> "NORMAL" }, color = if (task.priority == 3) Purple else Muted, fontSize = 9.sp)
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
private fun SettingsScreen(
    context: ComponentActivity,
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
                Text("NEON AI  //  GEMINI", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, fontFamily = FontFamily.Monospace)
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
                Text("GEMINI-MODELL", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, fontFamily = FontFamily.Monospace)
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
                Text("PERSÖNLICHE ERKENNUNG", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, fontFamily = FontFamily.Monospace)
                var ownName by remember { mutableStateOf(context.getSharedPreferences("neon_ai_settings", 0).getString("own_name", "").orEmpty()) }
                var ownEmail by remember { mutableStateOf(context.getSharedPreferences("neon_ai_settings", 0).getString("own_email", "").orEmpty()) }
                OutlinedTextField(value = ownName, onValueChange = { ownName = it; context.getSharedPreferences("neon_ai_settings", 0).edit().putString("own_name", it).apply() }, label = { Text("Eigener Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = ownEmail, onValueChange = { ownEmail = it; context.getSharedPreferences("neon_ai_settings", 0).edit().putString("own_email", it).apply() }, label = { Text("Eigene E-Mail-Adresse") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                var threshold by remember { mutableFloatStateOf(context.getSharedPreferences("neon_ai_settings", 0).getInt("confidence_threshold", 85).toFloat()) }
                Text("Automatische Übernahme ab ${threshold.toInt()} % KI-Konfidenz", color = Color.White, fontSize = 12.sp)
                Slider(value = threshold, onValueChange = { threshold = it }, onValueChangeFinished = { context.getSharedPreferences("neon_ai_settings", 0).edit().putInt("confidence_threshold", threshold.toInt()).apply() }, valueRange = 60f..100f, steps = 39)
                Text("Unterhalb der Schwelle wird nichts automatisch gespeichert. Unklare Gruppenfragen werden zur Sicherheit nicht übernommen. Gmail-Header, CC und BCC sind aus Benachrichtigungen nicht zuverlässig verfügbar.", color = Muted, fontSize = 10.sp)
                Text("NACHRICHTENQUELLEN", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, fontFamily = FontFamily.Monospace)
                SettingSwitch("Gmail", gmailEnabled, onGmailChange)
                SettingSwitch("WhatsApp", whatsappEnabled, onWhatsappChange)
                SettingSwitch("SMS", smsEnabled, onSmsChange)
                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Android-Benachrichtigungszugriff öffnen")
                }
                Text("Es werden nur Inhalte verarbeitet, die in der jeweiligen Android-Benachrichtigung enthalten sind. Diese Inhalte werden zur Analyse an Google Gemini gesendet.", color = Muted, fontSize = 10.sp)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("DEBUG-PROTOKOLL", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, fontFamily = FontFamily.Monospace)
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

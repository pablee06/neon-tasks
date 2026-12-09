package de.neontasks

import android.content.Intent
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import de.neontasks.ai.DebugLog
import de.neontasks.ai.MessageLogEntry
import de.neontasks.ai.GeminiTaskAnalyzer
import de.neontasks.ai.SecureKeyStore
import de.neontasks.ai.TaskNotifications
import de.neontasks.data.AppDatabase
import de.neontasks.data.Task
import de.neontasks.data.AutomationRule
import de.neontasks.data.PendingDecision
import de.neontasks.data.ChatMessage
import org.json.JSONObject
import java.security.MessageDigest
import de.neontasks.ai.ReminderWorker
import de.neontasks.ai.AutomaticBackupManager
import de.neontasks.ai.MessageQueue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import androidx.room.withTransaction
import de.neontasks.widget.TasksWidgetProvider
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import de.neontasks.update.NyxoUpdateManager
import de.neontasks.update.NyxoReleaseInfo
import java.util.zip.ZipInputStream
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper

private fun readManualDocument(context: Context, uri: Uri): Pair<String, String> {
    val resolver = context.contentResolver
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: "Angehängte Datei"
    val lower = name.lowercase()
    val raw = resolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IllegalStateException("Datei ist nicht lesbar")
    if (raw.size > 15 * 1024 * 1024) throw IllegalArgumentException("Datei ist größer als 15 MB")
    val text = when {
        lower.endsWith(".pdf") -> {
            PDFBoxResourceLoader.init(context)
            PDDocument.load(raw.inputStream()).use { document -> PDFTextStripper().getText(document) }
        }
        lower.endsWith(".docx") -> {
            val xml = ZipInputStream(raw.inputStream()).use { zip ->
                var result = ""
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == "word/document.xml") {
                        result = zip.readBytes().toString(Charsets.UTF_8)
                        break
                    }
                }
                result
            }
            if (xml.isBlank()) throw IllegalArgumentException("DOCX-Datei enthält keinen lesbaren Text")
            xml.replace(Regex("</w:p>"), "\n").replace(Regex("<w:tab[^>]*/>"), "\t")
                .replace(Regex("<[^>]+>"), " ")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'")
        }
        lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".csv") || lower.endsWith(".json") || lower.endsWith(".xml") || lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".log") -> raw.toString(Charsets.UTF_8)
        else -> throw IllegalArgumentException("Unterstützt werden PDF, DOCX, TXT, MD, CSV, JSON, XML und HTML")
    }.trim()
    if (text.isBlank()) throw IllegalArgumentException("Die Datei enthält keinen lesbaren Text")
    if (text.length > 30000) throw IllegalArgumentException("Datei ist zu groß. Bitte auf maximal 30.000 Zeichen kürzen")
    return name to text
}

private val Background = Color(0xFF070B14)
private val Panel = Color(0xFF101A2A)
private val PanelRaised = Color(0xFF152338)
private val Cyan = Color(0xFF48DDF5)
private val Purple = Color(0xFFAA83FF)
private val Muted = Color(0xFF91A4BD)
private val Line = Color(0xFF26384F)
private val Success = Color(0xFF64E0B0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(7, 11, 20)
        window.navigationBarColor = android.graphics.Color.rgb(7, 11, 20)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 4101)
        }
        val reminderPrefs = getSharedPreferences("neon_ai_settings", MODE_PRIVATE)
        if (reminderPrefs.getBoolean("smart_reminders_enabled", true)) ReminderWorker.schedule(this) else ReminderWorker.cancel(this)
        try {
            AutomaticBackupManager.restoreIfDatabaseMissing(this)
        } catch (error: Exception) {
            DebugLog.write(this, "BACKUP_RESTORE_FAILED", "${error.javaClass.simpleName}: ${error.message}")
        }
        AutomaticBackupManager.schedule(this, AutomaticBackupManager.isEnabled(this))
        val database = AppDatabase.get(this)
        val dao = database.taskDao()
        // Recover durable messages when the user opens NYXO, even if the notification
        // listener has not reconnected yet. WorkManager's unique-work KEEP policy
        // prevents this from creating duplicate active workers.
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val pending = database.pendingMessageDao().getRecoverable()
                if (pending.isNotEmpty()) {
                    MessageQueue.recover(applicationContext, pending.map { it.traceId })
                    DebugLog.write(applicationContext, "APP_QUEUE_RECOVERY", "${pending.size} gespeicherte Nachricht(en) erneut zur Verarbeitung vorgemerkt")
                }
            } catch (error: Exception) {
                DebugLog.write(applicationContext, "APP_QUEUE_RECOVERY_ERROR", error.javaClass.simpleName)
            }
        }
        setContent {
            val tasks by dao.observeAll().collectAsState(initial = emptyList())
            val rules by database.automationRuleDao().observeAll().collectAsState(initial = emptyList())
            val decisions by database.pendingDecisionDao().observeAll().collectAsState(initial = emptyList())
            val chatMessages by database.chatMessageDao().observeAll().collectAsState(initial = emptyList())
            var calendarReadPermission by remember { mutableStateOf(
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
            ) }
            var calendarWritePermission by remember { mutableStateOf(
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
            ) }
            val calendarReadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                calendarReadPermission = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
                calendarWritePermission = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
            }
            val calendarWriteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                calendarReadPermission = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
                calendarWritePermission = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
            }
            var selectedTab by remember { mutableIntStateOf(if (intent.getBooleanExtra("open_decisions", false)) 5 else 0) }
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
            var instagramEnabled by remember { mutableStateOf(prefs.getBoolean("enabled_Instagram", false)) }
            var ebayEnabled by remember { mutableStateOf(prefs.getBoolean("enabled_eBay", false)) }
            var remindersEnabled by remember { mutableStateOf(prefs.getBoolean("smart_reminders_enabled", true)) }
            var privacyPseudonymsEnabled by remember { mutableStateOf(prefs.getBoolean("privacy_pseudonyms_enabled", true)) }
            var verboseLogs by remember { mutableStateOf(prefs.getBoolean("debug_verbose_payloads", false)) }
            var logs by remember { mutableStateOf(DebugLog.readMessages(this@MainActivity)) }
            val scope = rememberCoroutineScope()
            var dailyPlan by remember {
                mutableStateOf(de.neontasks.ai.DailyPlanService.DailyPlan.fromJson(prefs.getString("daily_plan_json", null))
                    ?.takeIf { it.date == java.time.LocalDate.now().toString() })
            }
            var dailyPlanBusy by remember { mutableStateOf(false) }
            var dailyPlanStatus by remember { mutableStateOf("") }
            var manualAttachmentName by remember { mutableStateOf("") }
            var manualAttachmentText by remember { mutableStateOf("") }
            var manualChatBusy by remember { mutableStateOf(false) }
            var manualChatStatus by remember { mutableStateOf("") }
            val manualDocumentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                if (uri != null) {
                    scope.launch {
                        manualChatStatus = "Datei wird gelesen …"
                        try {
                            val (name, content) = withContext(Dispatchers.IO) { readManualDocument(this@MainActivity, uri) }
                            manualAttachmentName = name
                            manualAttachmentText = content
                            manualChatStatus = "Datei geladen (${content.length} Zeichen)."
                        } catch (error: Exception) {
                            manualAttachmentName = ""
                            manualAttachmentText = ""
                            manualChatStatus = "Datei konnte nicht gelesen werden: ${error.message ?: error.javaClass.simpleName}"
                        }
                    }
                }
            }


            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, secondary = Purple, background = Background,
                surface = Panel, onBackground = Color.White, onSurface = Color.White
            )) {
                Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                    Column(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(listOf(Color(0xFF0B1423), Background, Color(0xFF080C15)))
                        ).padding(horizontal = 18.dp)
                    ) {
                        // Compact system header. The main navigation stays at the bottom
                        // so the content area remains focused and thumb-friendly.
                        Row(
                            Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(42.dp).background(
                                    Brush.linearGradient(listOf(Color(0xFF1D5870), Color(0xFF39265F))),
                                    RoundedCornerShape(14.dp)
                                ), contentAlignment = Alignment.Center
                            ) {
                                Text("N", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("NYXO", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                                Text("PERSONAL INTELLIGENCE", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
                            }
                            Row(
                                Modifier.border(1.dp, Success.copy(alpha = 0.28f), RoundedCornerShape(50)).background(
                                    Success.copy(alpha = 0.08f), RoundedCornerShape(50)
                                ).padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(Modifier.size(6.dp).background(Success, RoundedCornerShape(50)))
                                Text("v${BuildConfig.VERSION_NAME}", color = Success, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                            }
                        }

                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when (selectedTab) {
                                0 -> TasksScreen(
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
                                                val wasCancelled = task.analysisReason.startsWith("Abgesagt:")
                                                val restoredReason = if (!checked && wasCancelled) task.analysisReason.substringAfter(" | Vorher: ", "") else task.analysisReason
                                                dao.update(task.copy(done = checked, analysisReason = restoredReason))
                                                DebugLog.write(this@MainActivity, "TASK_STATUS", "Aufgabe ${task.id} '${task.title}' -> done=$checked | manuell geändert=${wasCancelled && !checked}")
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
                                1 -> PlanScreen(
                                    tasks = tasks,
                                    plan = dailyPlan,
                                    isGenerating = dailyPlanBusy,
                                    status = dailyPlanStatus,
                                    hasApiKey = geminiKey.isNotBlank(),
                                    calendarPermissionGranted = calendarReadPermission,
                                    onGenerate = {
                                        if (!dailyPlanBusy) {
                                            dailyPlanBusy = true
                                            dailyPlanStatus = "NYXO analysiert deine offenen Aufgaben …"
                                            scope.launch {
                                                try {
                                                    val result = withContext(Dispatchers.IO) {
                                                        de.neontasks.ai.DailyPlanService.generate(this@MainActivity, tasks)
                                                    }
                                                    dailyPlan = result
                                                    prefs.edit().putString("daily_plan_json", result.toJson()).apply()
                                                    dailyPlanStatus = "Tagesplan für heute gespeichert."
                                                } catch (error: Exception) {
                                                    dailyPlanStatus = error.message ?: "Tagesplan konnte nicht erstellt werden."
                                                    DebugLog.write(this@MainActivity, "DAILY_PLAN_ERROR", "${error.javaClass.simpleName}: ${error.message}")
                                                } finally {
                                                    dailyPlanBusy = false
                                                }
                                            }
                                        }
                                    },
                                    onToggle = { task, checked ->
                                        scope.launch {
                                            try {
                                                dao.setDone(task.id, checked)
                                                TasksWidgetProvider.refresh(this@MainActivity)
                                            } catch (error: Exception) {
                                                DebugLog.write(this@MainActivity, "DAILY_PLAN_TASK_ERROR", "${task.id} | ${error.message}")
                                            }
                                        }
                                    }
                                )
                                2 -> CalendarScreen(
                                    context = this@MainActivity,
                                    tasks = tasks,
                                    hasPermission = calendarReadPermission,
                                    canWrite = calendarWritePermission,
                                    onRequestPermission = { calendarReadLauncher.launch(Manifest.permission.READ_CALENDAR) },
                                    onRequestWritePermission = { calendarWriteLauncher.launch(Manifest.permission.WRITE_CALENDAR) }
                                )
                                3 -> KIZentraleScreen(
                                    tasks = tasks,
                                    logs = logs,
                                    hasApiKey = geminiKey.isNotBlank(),
                                    selectedModel = GeminiTaskAnalyzer.selectedModel(this@MainActivity),
                                    gmailEnabled = gmailEnabled,
                                    whatsappEnabled = whatsappEnabled,
                                    smsEnabled = smsEnabled,
                                    instagramEnabled = instagramEnabled,
                                    ebayEnabled = ebayEnabled,
                                    onToggleSource = { source, enabled ->
                                        when (source) {
                                            "WhatsApp" -> whatsappEnabled = enabled
                                            "Gmail" -> gmailEnabled = enabled
                                            "SMS" -> smsEnabled = enabled
                                            "Instagram" -> instagramEnabled = enabled
                                            "eBay" -> ebayEnabled = enabled
                                        }
                                        val key = when (source) { "eBay" -> "enabled_eBay"; else -> "enabled_$source" }
                                        prefs.edit().putBoolean(key, enabled).apply()
                                        DebugLog.write(this@MainActivity, "SETTINGS", "$source aktiviert=$enabled")
                                    },
                                    pseudonymizationEnabled = privacyPseudonymsEnabled,
                                    onTogglePseudonymization = { enabled ->
                                        privacyPseudonymsEnabled = enabled
                                        prefs.edit().putBoolean("privacy_pseudonyms_enabled", enabled).apply()
                                        DebugLog.write(this@MainActivity, "PRIVACY_SETTINGS", "Pseudonymisierung=${if (enabled) "aktiviert" else "deaktiviert"}")
                                    },
                                    onRefresh = { logs = DebugLog.readMessages(this@MainActivity) },
                                    onOpenSystem = { selectedTab = 4; logs = DebugLog.readMessages(this@MainActivity) },
                                    attachmentName = manualAttachmentName,
                                    attachmentText = manualAttachmentText,
                                    manualBusy = manualChatBusy,
                                    manualStatus = manualChatStatus,
                                    chatMessages = chatMessages,
                                    onPickFile = { manualDocumentPicker.launch(arrayOf("text/*", "application/json", "application/xml", "application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")) },
                                    onRemoveAttachment = { manualAttachmentName = ""; manualAttachmentText = ""; manualChatStatus = "Datei entfernt." },
                                    onSendChat = { userText, fileName, fileText ->
                                        if (!manualChatBusy && (userText.isNotBlank() || fileText.isNotBlank())) {
                                            manualChatBusy = true
                                            manualChatStatus = "Gemini antwortet …"
                                            scope.launch {
                                                try {
                                                    val content = buildString {
                                                        if (userText.isNotBlank()) append(userText.trim())
                                                        if (fileText.isNotBlank()) {
                                                            if (isNotEmpty()) append("\n\n")
                                                            append("Inhalt der angehängten Datei (").append(fileName).append("):\n").append(fileText)
                                                        }
                                                    }
                                                    de.neontasks.ai.GeminiChatService.enqueue(this@MainActivity, content, fileName)
                                                    manualChatStatus = "Anfrage gespeichert. NYXO versucht es bei vorübergehenden Fehlern automatisch erneut."
                                                    manualAttachmentName = ""
                                                    manualAttachmentText = ""
                                                } catch (error: Exception) {
                                                    manualChatStatus = "Anfrage konnte nicht gespeichert werden: ${error.message ?: error.javaClass.simpleName}"
                                                    DebugLog.write(this@MainActivity, "GEMINI_CHAT_QUEUE_ERROR", error.javaClass.simpleName)
                                                    logs = DebugLog.readMessages(this@MainActivity)
                                                } finally {
                                                    manualChatBusy = false
                                                }
                                            }
                                        }
                                    }
                                )
                                5 -> BenachrichtigungszentraleScreen(
                                    decisions = decisions,
                                    onAccept = { decision ->
                                        scope.launch {
                                            try {
                                                val candidate = JSONObject(decision.candidateJson)
                                                if (candidate.optString("decision_type") == "TASK_CANCEL") {
                                                    val taskId = candidate.optLong("task_id", -1L)
                                                    val cancelled = database.withTransaction {
                                                        val current = dao.byId(taskId)
                                                        if (database.pendingDecisionDao().get(decision.id)?.status != "OPEN" || current == null || current.done) {
                                                            false
                                                        } else {
                                                            val reason = candidate.optString("reason", "Absage bestätigt").take(180)
                                                            dao.update(current.copy(done = true, analysisReason = "Abgesagt: $reason | Vorher: ${current.analysisReason}".take(500)))
                                                            database.pendingDecisionDao().setStatus(decision.id, "ACCEPTED")
                                                            true
                                                        }
                                                    }
                                                    if (cancelled) {
                                                        TasksWidgetProvider.refresh(this@MainActivity)
                                                        DebugLog.write(this@MainActivity, "TASK_CANCELLATION_CONFIRMED", "decision=${decision.id} | taskId=$taskId | als abgesagt markiert, Verlauf bleibt erhalten")
                                                    } else {
                                                        DebugLog.write(this@MainActivity, "TASK_CANCELLATION_STALE", "decision=${decision.id} | taskId=$taskId | Aufgabe nicht mehr offen")
                                                    }
                                                    return@launch
                                                }
                                                val title = candidate.optString("title").trim().take(180)
                                                if (title.isNotBlank()) {
                                                    val dueDate = candidate.optString("due_date").takeIf { it.isNotBlank() && it != "null" }
                                                    val identity = title.lowercase().replace(Regex("\\s+"), " ").trim() + "|" + (dueDate ?: "")
                                                    val hash = MessageDigest.getInstance("SHA-256").digest("${decision.source}|${decision.sender}|${decision.message}|$identity".toByteArray()).joinToString("") { "%02x".format(it) }
                                                    val category = candidate.optString("category", "Sonstiges").takeIf { it in setOf("Arbeit", "Privat", "Schule", "IT", "Einkauf", "Haushalt", "Gesundheit", "Finanzen", "Termine", "Sonstiges") } ?: "Sonstiges"
                                                    val duration = candidate.optInt("estimated_duration_minutes", -1).takeIf { it in 1..10080 }
                                                    val effort = candidate.optString("effort", "unbekannt").lowercase().takeIf { it in setOf("niedrig", "mittel", "hoch", "unbekannt") } ?: "unbekannt"
                                                    val location = candidate.optString("location", "unbekannt").lowercase().takeIf { it in setOf("zuhause", "unterwegs", "arbeitsplatz", "online", "unbekannt") } ?: "unbekannt"
                                                    val home = if (candidate.has("doable_from_home") && !candidate.isNull("doable_from_home")) candidate.optBoolean("doable_from_home") else null
                                                    val energy = candidate.optString("energy_level", "unbekannt").lowercase().takeIf { it in setOf("niedrig", "mittel", "hoch", "unbekannt") } ?: "unbekannt"
                                                    val result = database.withTransaction {
                                                        // The transaction prevents a stale/double tap from accepting an already ignored item.
                                                        if (database.pendingDecisionDao().get(decision.id)?.status != "OPEN") {
                                                            -1L
                                                        } else if (dao.existsOpenTaskByTitleAndDate(title, dueDate, category)) {
                                                            // The task already exists under a different source/message hash.
                                                            // Close the decision instead of creating a second copy.
                                                            database.pendingDecisionDao().setStatus(decision.id, "ACCEPTED")
                                                            -2L
                                                        } else {
                                                            val insertedId = dao.insert(Task(title = title, source = decision.source, dueDate = dueDate, sourceHash = hash, category = category, estimatedDurationMinutes = duration, effort = effort, location = location, doableFromHome = home, energyLevel = energy, analysisReason = candidate.optString("analysis_reason", "Manuell bestätigt").take(300), sender = decision.sender))
                                                            val persisted = insertedId != -1L || dao.existsBySourceHash(hash)
                                                            if (persisted) {
                                                                database.pendingDecisionDao().setStatus(decision.id, "ACCEPTED")
                                                                if (insertedId != -1L) insertedId else -2L
                                                            } else -1L
                                                        }
                                                    }
                                                    if (result != -1L) {
                                                        if (result > 0L) TaskNotifications.show(this@MainActivity, result, title, decision.source, decision.sender)
                                                        TasksWidgetProvider.refresh(this@MainActivity)
                                                        DebugLog.write(this@MainActivity, "DECISION_ACCEPTED", "${decision.id} | $title")
                                                    } else {
                                                        DebugLog.write(this@MainActivity, "DECISION_NOT_ACCEPTED", "${decision.id} | bereits bearbeitet oder Speicherung fehlgeschlagen")
                                                    }
                                                }
                                            } catch (e: Exception) {
                                                DebugLog.write(this@MainActivity, "DECISION_ERROR", "${decision.id} | ${e.message}")
                                            }
                                        }
                                    },
                                    onIgnore = { decision -> scope.launch { database.pendingDecisionDao().setStatus(decision.id, "IGNORED"); DebugLog.write(this@MainActivity, "DECISION_IGNORED", decision.id) } }
                                )
                                else -> SettingsScreen(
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
                                    instagramEnabled = instagramEnabled,
                                    onInstagramChange = { instagramEnabled = it; prefs.edit().putBoolean("enabled_Instagram", it).apply(); DebugLog.write(this@MainActivity, "SETTINGS", "Instagram aktiviert=$it") },
                                    ebayEnabled = ebayEnabled,
                                    onEbayChange = { ebayEnabled = it; prefs.edit().putBoolean("enabled_eBay", it).apply(); DebugLog.write(this@MainActivity, "SETTINGS", "eBay aktiviert=$it") },
                                    verboseLogs = verboseLogs,
                                    onVerboseLogsChange = { enabled -> verboseLogs = enabled; prefs.edit().putBoolean("debug_verbose_payloads", enabled).apply(); DebugLog.write(this@MainActivity, "SETTINGS", "Ausführliche Payload-Protokollierung=$enabled") },
                                    logs = logs,
                                    onRefreshLogs = { logs = DebugLog.readMessages(this@MainActivity) },
                                    onClearLogs = { DebugLog.clear(this@MainActivity); logs = DebugLog.readMessages(this@MainActivity) }
                                )
                            }
                        }

                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp)
                                .background(Color(0xFF101A2A).copy(alpha = 0.96f), RoundedCornerShape(22.dp))
                                .border(1.dp, Line.copy(alpha = 0.8f), RoundedCornerShape(22.dp))
                                .padding(horizontal = 5.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val navItems = listOf("Aufgaben", "Plan", "Kalender", "KI", "System", "Inbox")
                            val navIcons = listOf(
                                Icons.Filled.Home, Icons.Filled.EventNote, Icons.Filled.CalendarMonth,
                                Icons.Filled.AutoAwesome, Icons.Filled.Settings, Icons.Filled.Notifications
                            )
                            navItems.forEachIndexed { index, label ->
                                val active = selectedTab == index
                                Column(
                                    Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
                                        .background(if (active) Color(0xFF1A3549) else Color.Transparent)
                                        .clickable {
                                            selectedTab = index
                                            if (index == 3 || index == 4) logs = DebugLog.readMessages(this@MainActivity)
                                        }.padding(horizontal = 1.dp, vertical = 7.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Box(contentAlignment = Alignment.TopEnd) {
                                        Icon(
                                            imageVector = navIcons[index],
                                            contentDescription = label,
                                            tint = if (active) Cyan else Muted,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        if (index == 5 && decisions.count { it.status == "OPEN" } > 0) {
                                            Box(
                                                Modifier.offset(x = 7.dp, y = (-4).dp)
                                                    .defaultMinSize(minWidth = 15.dp, minHeight = 15.dp)
                                                    .background(Color(0xFFFF7B75), RoundedCornerShape(50))
                                                    .padding(horizontal = 4.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(decisions.count { it.status == "OPEN" }.coerceAtMost(99).toString(), color = Color(0xFF160B12), fontSize = 9.sp, fontWeight = FontWeight.Black)
                                            }
                                        }
                                    }
                                    Text(label, color = if (active) Color.White else Muted, fontSize = 9.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDueDate(raw: String): String = runCatching {
    java.time.LocalDate.parse(raw).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy", java.util.Locale.GERMANY))
}.getOrDefault(raw)

@Composable
private fun TasksScreen(
    tasks: List<Task>,
    input: String,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit,
    onToggle: (Task, Boolean) -> Unit,
    onDelete: (Task) -> Unit
) {
    val cancelled = tasks.count { it.done && it.analysisReason.startsWith("Abgesagt:") }
    val done = tasks.count { it.done && !it.analysisReason.startsWith("Abgesagt:") }
    val open = tasks.size - done - cancelled
    val activeTotal = tasks.size - cancelled
    val taskById = tasks.associateBy { it.id }
    val progress = if (activeTotal <= 0) 0f else done.toFloat() / activeTotal
    var taskPendingDelete by remember { mutableStateOf<Task?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("DEIN ÜBERBLICK", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
            Text("Alles im Griff.", color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
            Text("Dein Alltag, sortiert an einem Ort.", color = Muted, fontSize = 12.sp)
        }

        // Hero progress panel with a restrained cyan-violet glow.
        Box(
            Modifier.fillMaxWidth().background(
                Brush.linearGradient(listOf(Color(0xFF17384A), Color(0xFF202343), Color(0xFF171B2C))),
                RoundedCornerShape(24.dp)
            ).border(1.dp, Cyan.copy(alpha = 0.18f), RoundedCornerShape(24.dp)).padding(17.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("TAGESFORTSCHRITT", color = Color(0xFFB4C9DA), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                        Text(if (tasks.isEmpty()) "Starte mit deiner ersten Aufgabe" else if (open == 0 && cancelled == tasks.size) "Keine offenen Aufgaben." else if (open == 0) "Alles erledigt. Stark." else "$open Aufgaben warten auf dich" , color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        Modifier.size(68.dp).border(2.dp, Cyan.copy(alpha = 0.75f), RoundedCornerShape(22.dp))
                            .background(Color(0xFF0D1D2D).copy(alpha = 0.65f), RoundedCornerShape(22.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            Text("${(progress * 100).toInt()}%", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black)
                            Text("FERTIG", color = Cyan, fontSize = 7.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        }
                    }
                }
                LinearProgressIndicator(
                    progress = { progress }, modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(50)),
                    color = Cyan, trackColor = Color.White.copy(alpha = 0.13f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(7.dp).background(Cyan, RoundedCornerShape(50)))
                        Text("$open offen", color = Color(0xFFDCE8F3), fontSize = 11.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(7.dp).background(Success, RoundedCornerShape(50)))
                        Text("$done erledigt", color = Color(0xFFDCE8F3), fontSize = 11.sp)
                    }
                    if (cancelled > 0) Text("$cancelled abgesagt", color = Color(0xFFFFB49F), fontSize = 11.sp)
                    Text("${tasks.size} gesamt", color = Color(0xFF9FB5C9), fontSize = 11.sp)
                }
            }
        }

        Spacer(Modifier.height(13.dp))
        Row(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(start = 14.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text("SCHNELL ERFASSEN", color = Purple, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                androidx.compose.material3.OutlinedTextField(
                    value = input, onValueChange = onInputChange, modifier = Modifier.fillMaxWidth(),
                    singleLine = true, placeholder = { Text("Was steht an?", color = Muted) },
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        cursorColor = Cyan, focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent
                    )
                )
            }
            androidx.compose.material3.FilledIconButton(
                onClick = onAdd, enabled = input.isNotBlank(),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Cyan, contentColor = Color(0xFF06111B), disabledContainerColor = Line, disabledContentColor = Muted),
                modifier = Modifier.size(46.dp)
            ) { Icon(Icons.Default.Add, contentDescription = "Aufgabe hinzufügen") }
        }

        Spacer(Modifier.height(17.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("DEINE AUFGABEN", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Fälligkeiten und Details auf einen Blick", color = Muted, fontSize = 11.sp)
            }
            Box(Modifier.background(Color(0xFF1B3043), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text("$open OFFEN", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            }
        }
        Spacer(Modifier.height(9.dp))
        if (tasks.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(62.dp).background(PanelRaised, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
                        Text("✦", color = Cyan, fontSize = 28.sp)
                    }
                    Text("Noch ist alles ruhig.", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Erfasse oben deine erste Aufgabe.", color = Muted, fontSize = 12.sp)
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tasks.forEach { task ->
                    val dependencies = task.dependsOnTaskIds.split(",").mapNotNull { it.toLongOrNull() }.mapNotNull { taskById[it] }
                    val blocked = !task.done && dependencies.any { !it.done }
                    Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp)).border(1.dp, if (task.done) Line.copy(alpha = 0.45f) else Line, RoundedCornerShape(17.dp)).padding(horizontal = 9.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = task.done, onCheckedChange = { checked -> onToggle(task, checked) }, enabled = !blocked,
                            colors = CheckboxDefaults.colors(checkedColor = Success, uncheckedColor = Color(0xFF7790AA), disabledUncheckedColor = Muted.copy(alpha = 0.35f))
                        )
                        Column(Modifier.weight(1f).padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(task.title, color = if (task.done) Muted else Color.White, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None)
                            val details = buildList {
                                add(task.category)
                                if (task.done && task.analysisReason.startsWith("Abgesagt:")) add("Abgesagt")
                                task.estimatedDurationMinutes?.let { add(if (it >= 60) "${it / 60} h${if (it % 60 != 0) " ${it % 60} min" else ""}" else "$it min") }
                                if (task.effort != "unbekannt") add("Aufwand: ${task.effort}")
                                if (task.energyLevel != "unbekannt") add("Energie: ${task.energyLevel}")
                                when (task.location) { "zuhause" -> add("Zuhause"); "unterwegs" -> add("Unterwegs"); "arbeitsplatz" -> add("Arbeitsplatz"); "online" -> add("Online") }
                                task.doableFromHome?.let { add(if (it) "Von zuhause möglich" else "Nicht von zuhause") }
                                if (task.source.isNotBlank()) add(task.source)
                                task.dueDate?.let { add("Fällig: ${formatDueDate(it)}") }
                            }
                            Text(details.joinToString("  ·  "), color = Muted, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (dependencies.isNotEmpty()) Text("Wartet auf: ${dependencies.joinToString { it.title }}", color = if (blocked) Color(0xFFFFC66D) else Muted, fontSize = 11.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (task.analysisReason.isNotBlank()) Text(task.analysisReason, color = Muted.copy(alpha = 0.88f), fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { taskPendingDelete = task }) { Icon(Icons.Default.Delete, contentDescription = "Löschen", tint = Muted.copy(alpha = 0.75f)) }
                    }
                }
            }
        }
    }
    taskPendingDelete?.let { task ->
        AlertDialog(
            onDismissRequest = { taskPendingDelete = null },
            title = { Text("Aufgabe löschen?") },
            text = { Text("„${task.title}“ wird dauerhaft aus NYXO entfernt.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(task)
                    taskPendingDelete = null
                }) { Text("Löschen", color = Color(0xFFFF7B86)) }
            },
            dismissButton = {
                TextButton(onClick = { taskPendingDelete = null }) { Text("Abbrechen") }
            },
            containerColor = PanelRaised,
            titleContentColor = Color.White,
            textContentColor = Muted
        )
    }
}

@Composable
private fun PlanScreen(
    tasks: List<Task>,
    plan: de.neontasks.ai.DailyPlanService.DailyPlan?,
    isGenerating: Boolean,
    status: String,
    hasApiKey: Boolean,
    calendarPermissionGranted: Boolean,
    onGenerate: () -> Unit,
    onToggle: (Task, Boolean) -> Unit
) {
    val openTasks = tasks.filterNot { it.done }
    val taskById = tasks.associateBy { it.id }
    val plannedIds = plan?.items?.map { it.taskId }?.toSet().orEmpty()
    val plannedTasks = plan?.items?.mapNotNull { item -> taskById[item.taskId]?.let { item to it } }.orEmpty()
    val unplanned = openTasks.filter { it.id !in plannedIds }
    val knownMinutes = openTasks.mapNotNull { it.estimatedDurationMinutes }.sum()
    val unknownCount = openTasks.count { it.estimatedDurationMinutes == null }
    val todayLabel = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE, dd. MMMM", java.util.Locale.GERMAN))

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Text("DAILY INTELLIGENCE", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
        Text("Dein Tag. Durchdacht.", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Text(todayLabel.replaceFirstChar { it.uppercase() }, color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("KI-TAGESPLANER", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                        Text(if (plan == null) "Mach aus offenen Aufgaben einen Plan." else "Dein Plan für heute", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(Modifier.size(42.dp).background(Color(0xFF1A3549), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Text("✦", color = Cyan, fontSize = 23.sp)
                    }
                }
                Text("Gemini ordnet deine vorhandenen Aufgaben nach Fristen, Aufwand, Energie und Abhängigkeiten. Es werden keine freien Kalenderzeiten erfunden.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                Button(onClick = onGenerate, enabled = !isGenerating && hasApiKey && openTasks.isNotEmpty(), modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1B5265), contentColor = Color.White), shape = RoundedCornerShape(13.dp)) {
                    if (isGenerating) {
                        CircularProgressIndicator(modifier = Modifier.size(17.dp), color = Cyan, strokeWidth = 2.dp)
                        Spacer(Modifier.width(9.dp))
                    }
                    Text(if (isGenerating) "Tagesplan wird erstellt …" else if (plan == null) "Tagesplan mit KI erstellen" else "Tagesplan aktualisieren", fontWeight = FontWeight.Bold)
                }
                if (!hasApiKey) Text("Hinterlege zuerst deinen Gemini-API-Key in den Einstellungen.", color = Color(0xFFFFC66D), fontSize = 11.sp)
                if (!calendarPermissionGranted) Text("Kalenderzugriff fehlt. NYXO kann deshalb keine festen Termine berücksichtigen. Du kannst den Kalender-Tab öffnen und Lesezugriff erlauben.", color = Color(0xFFFFC66D), fontSize = 11.sp, lineHeight = 15.sp)
                if (openTasks.isEmpty()) Text("Keine offenen Aufgaben vorhanden. Dein Tag ist aufgabenfrei.", color = Success, fontSize = 12.sp)
                if (status.isNotBlank()) Text(status, color = if (status.contains("konnte nicht") || status.contains("fehlt")) Color(0xFFFFC66D) else Muted, fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(11.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlanMetric("OFFEN", openTasks.size.toString(), Modifier.weight(1f))
            PlanMetric("ZEIT BEKANNT", if (knownMinutes >= 60) "${knownMinutes / 60} h ${knownMinutes % 60} m" else "$knownMinutes min", Modifier.weight(1f))
            PlanMetric("OHNE DAUER", unknownCount.toString(), Modifier.weight(1f))
        }

        if (plan != null) {
            if (plan.calendarEvents.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Card(colors = CardDefaults.cardColors(containerColor = PanelRaised), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("FESTE KALENDERTERMINE", color = Purple, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        plan.calendarEvents.forEach { event ->
                            val formatter = java.text.SimpleDateFormat("HH:mm", java.util.Locale.GERMANY)
                            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                Text("${formatter.format(java.util.Date(event.begin))}–${formatter.format(java.util.Date(event.end))}", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Column(Modifier.weight(1f)) {
                                    Text(event.title, color = Color.White, fontSize = 12.sp)
                                    if (event.location.isNotBlank()) Text(event.location, color = Muted, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17283A)), shape = RoundedCornerShape(17.dp)) {
                Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("TAGESÜBERBLICK", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(plan.summary.ifBlank { "Dein Plan ist bereit." }, color = Color.White, fontSize = 14.sp, lineHeight = 20.sp)
                    if (plan.focus.isNotBlank()) Text("Fokus: ${plan.focus}", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (plan.note.isNotBlank()) Text(plan.note, color = Color(0xFFFFC66D), fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("DEINE EMPFOHLENE REIHENFOLGE", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(7.dp))
            plannedTasks.forEachIndexed { index, pair ->
                val (item, task) = pair
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(29.dp).background(Color(0xFF1A3549), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                            Text("${index + 1}", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            val blockLabel = when (item.block) {
                                "VOR_KALENDER" -> "VOR EINEM KALENDERTERMIN"
                                "NACH_KALENDER" -> "NACH EINEM KALENDERTERMIN"
                                "ZWISCHEN_TERMINE" -> "ZWISCHEN TERMINE"
                                "ZUERST" -> "ZUERST"
                                "DANACH" -> "DANACH"
                                "ZWISCHENDURCH" -> "ZWISCHENDURCH"
                                "SPAETER" -> "SPÄTER"
                                else -> "FLEXIBEL"
                            }
                            Text(blockLabel, color = Purple, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                            Text(task.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(item.reason, color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
                            val details = buildList {
                                task.dueDate?.let { add("Fällig ${formatDueDate(it)}") }
                                task.estimatedDurationMinutes?.let { add("$it min") }
                                if (task.effort != "unbekannt") add("${task.effort} Aufwand")
                            }
                            if (details.isNotEmpty()) Text(details.joinToString(" · "), color = Muted.copy(alpha = 0.8f), fontSize = 10.sp)
                        }
                        Checkbox(checked = task.done, onCheckedChange = { onToggle(task, it) }, colors = CheckboxDefaults.colors(checkedColor = Success, uncheckedColor = Muted))
                    }
                }
                Spacer(Modifier.height(7.dp))
            }
            if (unplanned.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                Text("NICHT EINGEPLANT", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text("Diese Aufgaben bleiben offen und werden nicht stillschweigend verworfen.", color = Muted, fontSize = 11.sp)
                unplanned.forEach { task ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = task.done, onCheckedChange = { onToggle(task, it) }, colors = CheckboxDefaults.colors(checkedColor = Success, uncheckedColor = Muted))
                        Text(task.title, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            Spacer(Modifier.height(13.dp))
            Text("VORSCHAU", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("Sobald du den KI-Plan erstellst, erscheinen hier die priorisierten Aufgaben mit Begründung.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            openTasks.sortedWith(compareBy<Task>({ it.dueDate ?: "9999-12-31" }, { it.estimatedDurationMinutes ?: Int.MAX_VALUE }))
                .take(5).forEachIndexed { index, task ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}.", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text(task.title, color = Color.White, fontSize = 12.sp)
                            Text(task.dueDate?.let { "Fällig ${formatDueDate(it)}" } ?: "Keine Frist hinterlegt", color = Muted, fontSize = 10.sp)
                        }
                    }
                }
        }
    }
}

@Composable
private fun PlanMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = PanelRaised), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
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
    instagramEnabled: Boolean,
    onInstagramChange: (Boolean) -> Unit,
    ebayEnabled: Boolean,
    onEbayChange: (Boolean) -> Unit,
    verboseLogs: Boolean,
    onVerboseLogsChange: (Boolean) -> Unit,
    logs: List<MessageLogEntry>,
    onRefreshLogs: () -> Unit,
    onClearLogs: () -> Unit
) {
    val settingsScope = rememberCoroutineScope()
    var showHelpGuide by remember { mutableStateOf(false) }
    var availableModels by remember { mutableStateOf(GeminiTaskAnalyzer.cachedModels(context)) }
    var selectedModel by remember { mutableStateOf(GeminiTaskAnalyzer.selectedModel(context)) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var modelLoading by remember { mutableStateOf(false) }
    var modelStatus by remember { mutableStateOf("Ausgewähltes Modell wird zuerst verwendet. Bei temporären Fehlern probiert NYXO automatisch die anderen Modelle.") }
    var updateInfo by remember { mutableStateOf<NyxoReleaseInfo?>(null) }
    var updateChecking by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf("Suche nach verfügbaren NYXO-Updates …") }
    var downloadedUpdateVersion by remember { mutableStateOf(NyxoUpdateManager.savedDownloadVersion(context)) }
    var automaticBackupEnabled by remember { mutableStateOf(AutomaticBackupManager.isEnabled(context)) }
    var backupStatus by remember { mutableStateOf("Letzte Sicherung: " + AutomaticBackupManager.lastSuccess(context).takeIf { it > 0L }?.let { java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.GERMANY).format(java.util.Date(it)) } .orEmpty().ifBlank { "noch keine" }) }
    var backupBusy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        updateChecking = true
        try {
            updateInfo = withContext(Dispatchers.IO) { NyxoUpdateManager.checkForUpdate() }
            updateStatus = if (updateInfo != null) {
                "Neue Version ${updateInfo!!.versionName} verfügbar."
            } else {
                "NYXO ist auf dem neuesten Stand."
            }
        } catch (e: Exception) {
            updateStatus = "Update-Prüfung fehlgeschlagen: ${e.message ?: "Verbindung nicht möglich"}"
        } finally {
            updateChecking = false
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("NEU BEI NYXO?", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("Einrichtung und Funktionen erklärt", color = Color.White, fontSize = 13.sp)
                }
                Button(onClick = { showHelpGuide = true }) { Text("Anleitung öffnen") }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("NYXO INTELLIGENCE  //  GEMINI", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Gemini API-Key", color = Muted, fontSize = 12.sp)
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
                Text("Der API-Key wird nicht in Debuglogs geschrieben. Für eine veröffentlichte App sollte die Gemini-Anfrage über ein eigenes Backend laufen.", color = Muted, fontSize = 11.sp)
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
                Text(modelStatus, color = Muted, fontSize = 11.sp)
                Text("Es werden nur bekannte Gemini-Textmodelle aus der kostenlosen Tarifliste angeboten. Verfügbarkeit und Kontingente hängen von deinem Google-API-Key ab.", color = Muted, fontSize = 11.sp)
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
                Text("Unterhalb der Schwelle wird nichts automatisch gespeichert. Unklare Gruppenfragen werden zur Sicherheit nicht übernommen. Gmail-Header, CC und BCC sind aus Benachrichtigungen nicht zuverlässig verfügbar.", color = Muted, fontSize = 11.sp)
                Text("NACHRICHTENQUELLEN", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                SettingSwitch("Gmail", gmailEnabled, onGmailChange)
                SettingSwitch("WhatsApp", whatsappEnabled, onWhatsappChange)
                SettingSwitch("SMS", smsEnabled, onSmsChange)
                SettingSwitch("Instagram", instagramEnabled, onInstagramChange)
                SettingSwitch("eBay", ebayEnabled, onEbayChange)
                Text("Instagram und eBay werden über sichtbare Android-Benachrichtigungen erkannt. NYXO erhält dadurch keinen direkten Zugriff auf vollständige App-Chats.", color = Muted, fontSize = 10.sp)
                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Android-Benachrichtigungszugriff öffnen")
                }
                Text("Nachrichteninhalte werden zur Analyse an Google Gemini gesendet. Die Pseudonymisierung kannst du darunter ein- und ausschalten.", color = Muted, fontSize = 11.sp)
                HorizontalDivider(color = Muted.copy(alpha = 0.25f))
                Text("DATENSCHUTZ VOR DEM KI-VERSAND", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                SettingSwitch("Private Daten vor Gemini pseudonymisieren", privacyPseudonymsEnabled, onPrivacyPseudonymsChange)
                Text("Standardmäßig aktiv: NYXO ersetzt erkannte Namen, Absender, E-Mail-Adressen, Telefonnummern, IBANs, Adressen und lange Nummern lokal durch Platzhalter. Gemini erhält dadurch möglichst wenige direkt identifizierende Daten. Die Zuordnung bleibt nur während der Anfrage im Arbeitsspeicher. Antworten werden lokal zurückübersetzt. Die Erkennung ist nicht vollständig und kann nicht jede sensible Angabe finden. Aktiviert lassen, wenn du private Daten möglichst wenig weitergeben willst.", color = Color(0xFFFFC66D), fontSize = 11.sp)
                HorizontalDivider(color = Muted.copy(alpha = 0.25f))
                Text("DETAILLIERTE KI-PROTOKOLLIERUNG", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                SettingSwitch("Vollständige Gemini-Anfragen und Antworten speichern", verboseLogs, onVerboseLogsChange)
                Text(if (verboseLogs) "Aktiv: NYXO speichert den tatsächlich gesendeten Request sowie die rohe Serverantwort und geparste Antwort lokal im Debugprotokoll. Bei aktivierter Pseudonymisierung enthält der Request pseudonymisierte Daten; Antworten können trotzdem private Inhalte enthalten. Logs und Exporte vertraulich behandeln." else "Deaktiviert: NYXO speichert nur technische Zusammenfassungen, Status und Fehlerkategorien. Nachrichten-Payloads und Antworttexte werden nicht vollständig im Debugprotokoll abgelegt.", color = Color(0xFFFFC66D), fontSize = 11.sp)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("DEBUG-PROTOKOLL", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Jede Nachricht erscheint als kompakte Zeile mit Quelle, Uhrzeit und Ergebnis. In den Details werden technische Schritte und Fehler angezeigt. Vollständige Requests und Antworten werden nur gespeichert, wenn du die ausführliche Protokollierung oben aktiviert hast. Payloads werden nicht in Android Logcat geschrieben. Der API-Key wird niemals protokolliert.", color = Muted, fontSize = 11.sp)
                Text(if (verboseLogs) "Ausführliche Logs können private Inhalte enthalten. Bei aktivierter Pseudonymisierung werden erkannte private Angaben vor dem Versand ersetzt; die Gemini-Antwort kann dennoch persönliche Inhalte enthalten. Exportiere oder teile Logs nur mit Bedacht." else "Die ausführliche Protokollierung ist ausgeschaltet. Es werden keine vollständigen Nachrichten-Payloads oder Gemini-Antworttexte gespeichert.", color = Color(0xFFFFC66D), fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRefreshLogs, modifier = Modifier.weight(1f)) { Text("Aktualisieren") }
                    OutlinedButton(onClick = { onRefreshLogs(); val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "NEON TASKS Debug-Export").putExtra(Intent.EXTRA_TEXT, DebugLog.export(context)); context.startActivity(Intent.createChooser(share, "Debugprotokoll teilen")) }, modifier = Modifier.weight(1f)) { Text("Export") }
                    OutlinedButton(onClick = onClearLogs, modifier = Modifier.weight(1f)) { Text("Logs löschen") }
                }
                Text("${logs.size} Nachrichten / Vorgänge · neueste zuerst · zum Aufklappen antippen", color = Muted, fontSize = 11.sp)
                var expandedLogs by remember { mutableStateOf(setOf<String>()) }
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF080A0F)), shape = RoundedCornerShape(10.dp)) {
                    Column(Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 430.dp).verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (logs.isEmpty()) {
                            Text("Noch keine Nachrichten protokolliert. Sende eine Testnachricht und tippe auf Aktualisieren.", color = Muted, fontSize = 12.sp)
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
                                            Text(entry.source.uppercase(), color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            Spacer(Modifier.width(8.dp))
                                            Text(java.text.SimpleDateFormat("dd.MM. HH:mm:ss", java.util.Locale.GERMANY).format(java.util.Date(entry.timestamp)), color = Muted, fontSize = 11.sp)
                                            Spacer(Modifier.weight(1f))
                                            Text(entry.status, color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Text(entry.sender.ifBlank { entry.message.take(90).ifBlank { "Systemvorgang" } }, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        if (expanded) {
                                            HorizontalDivider(color = Muted.copy(alpha = 0.25f))
                                            Text("NACHRICHT", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            Text(entry.message.ifBlank { "Kein Nachrichtentext vorhanden." }, color = Color.White, fontSize = 12.sp)
                                            Text("VERARBEITUNG / SERVER / FEHLER", color = Purple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            if (entry.details.isEmpty()) Text("Noch keine Detailinformationen vorhanden.", color = Muted, fontSize = 11.sp)
                                            entry.details.forEach { detail ->
                                                Text(detail, color = if (detail.contains("ERROR") || detail.contains("EXCEPTION") || detail.contains("HTTP=4") || detail.contains("HTTP=5")) Color(0xFFFF8585) else Color(0xFFB9C7D8), fontSize = 10.sp, lineHeight = 13.sp)
                                            }
                                            Text("TRACE: ${entry.traceId}", color = Muted, fontSize = 9.sp)
                                        } else {
                                            Text(if (entry.message.isNotBlank()) entry.message.take(110) else "Tippen für technische Details", color = Muted, fontSize = 11.sp, maxLines = 2)
                                        }
                                        Text(if (expanded) "▲ Zuklappen" else "▼ Details anzeigen", color = Cyan, fontSize = 10.sp)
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
                Text("NYXO prüft etwa alle 12 Stunden. Erinnerungen kommen bei Fälligkeit oder wenn eine Aufgabe mindestens 3 Tage offen ist. Dieselbe Aufgabe wird frühestens nach 20 Stunden erneut gemeldet.", color = Muted, fontSize = 11.sp)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            var phrase by remember { mutableStateOf("") }
            var action by remember { mutableStateOf("REVIEW") }
            var actionMenu by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("AUTOMATISCHE REGELN", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Wenn eine Nachricht die Phrase enthält, wird sie ignoriert oder immer zur Bestätigung vorgelegt.", color = Muted, fontSize = 11.sp)
                OutlinedTextField(value = phrase, onValueChange = { phrase = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nachricht enthält …") })
                Box {
                    OutlinedButton(onClick = { actionMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(if (action == "IGNORE") "Ignorieren" else "Nur mit Bestätigung", modifier = Modifier.weight(1f)); Text("⌄") }
                    DropdownMenu(expanded = actionMenu, onDismissRequest = { actionMenu = false }) {
                        DropdownMenuItem(text = { Text("Ignorieren") }, onClick = { action = "IGNORE"; actionMenu = false })
                        DropdownMenuItem(text = { Text("Nur mit Bestätigung") }, onClick = { action = "REVIEW"; actionMenu = false })
                    }
                }
                Button(onClick = { onAddRule(phrase.trim(), action); phrase = "" }, enabled = phrase.trim().length >= 2, modifier = Modifier.fillMaxWidth()) { Text("Regel hinzufügen") }
                if (rules.isEmpty()) Text("Noch keine Regeln angelegt.", color = Muted, fontSize = 11.sp)
                rules.forEach { rule ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Wenn Nachricht enthält: ${rule.phrase}", color = Color.White, fontSize = 12.sp)
                            Text(if (rule.action == "IGNORE") "Aktion: Ignorieren" else "Aktion: Bestätigung erforderlich", color = Muted, fontSize = 11.sp)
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
                Text("NYXO speichert die letzten Nachrichten je Absender und Quelle lokal, damit Folge-Nachrichten besser verstanden werden. Der Gesprächskontext wird zusammen mit der aktuellen Nachricht an Gemini gesendet.", color = Muted, fontSize = 11.sp)
                OutlinedButton(onClick = onClearMemory, modifier = Modifier.fillMaxWidth()) { Text("Gespeicherten Gesprächskontext löschen") }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("VERSCHLÜSSELTE DATENSICHERUNG", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                SettingSwitch("Automatische lokale Sicherung (alle 24 Stunden)", automaticBackupEnabled) { enabled ->
                    automaticBackupEnabled = enabled
                    AutomaticBackupManager.setEnabled(context, enabled)
                    backupStatus = if (enabled) "Automatische Sicherung aktiviert." else "Automatische Sicherung deaktiviert."
                }
                Text("NYXO erstellt verschlüsselte Sicherungen im privaten App-Speicher und behält die letzten drei. Sie werden bei fehlender Datenbank automatisch wiederhergestellt. Der Schlüssel bleibt im Android-Keystore dieser Installation.", color = Muted, fontSize = 11.sp)
                Text(backupStatus, color = Muted, fontSize = 11.sp)
                Button(onClick = {
                    settingsScope.launch {
                        backupBusy = true
                        try {
                            val file = withContext(Dispatchers.IO) { AutomaticBackupManager.create(context) }
                            backupStatus = "Sicherung erstellt: ${file.name}"
                        } catch (error: Exception) {
                            backupStatus = "Sicherung fehlgeschlagen: ${error.message ?: error.javaClass.simpleName}"
                            DebugLog.write(context, "BACKUP_MANUAL_FAILED", backupStatus)
                        } finally { backupBusy = false }
                    }
                }, enabled = !backupBusy, modifier = Modifier.fillMaxWidth()) { Text(if (backupBusy) "Sichere Daten …" else "Jetzt Sicherung erstellen") }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("NYXO UPDATES", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Installierte Version: ${BuildConfig.VERSION_NAME}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(updateStatus, color = if (updateInfo != null) Cyan else Muted, fontSize = 11.sp)
                if (updateInfo != null) {
                    Text("Version ${updateInfo!!.versionName} ist verfügbar.", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    if (updateInfo!!.releaseNotes.isNotBlank()) {
                        Text(updateInfo!!.releaseNotes.take(500), color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
                    }
                    Button(
                        onClick = {
                            try {
                                val release = updateInfo!!
                                val id = NyxoUpdateManager.downloadUpdate(context, release)
                                downloadedUpdateVersion = release.versionName
                                updateStatus = "Download von NYXO ${release.versionName} gestartet. Nach Abschluss kannst du die Installation hier öffnen."
                                DebugLog.write(context, "APP_UPDATE", "Download gestartet: Version ${release.versionName}, Download-ID=$id")
                            } catch (e: Exception) {
                                updateStatus = "Download konnte nicht gestartet werden: ${e.message ?: "Unbekannter Fehler"}"
                                DebugLog.write(context, "APP_UPDATE", "Downloadstart fehlgeschlagen: ${e.message}")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Update herunterladen") }
                }
                if (downloadedUpdateVersion != null) {
                    OutlinedButton(
                        onClick = {
                            updateStatus = NyxoUpdateManager.installDownloadedUpdate(context)
                                ?: "Android-Installationsdialog geöffnet. Bestätige dort das Update."
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Heruntergeladenes Update installieren (${downloadedUpdateVersion})") }
                }
                OutlinedButton(
                    onClick = {
                        settingsScope.launch {
                            updateChecking = true
                            updateStatus = "Suche nach Updates …"
                            try {
                                updateInfo = withContext(Dispatchers.IO) { NyxoUpdateManager.checkForUpdate() }
                                updateStatus = if (updateInfo != null) {
                                    "Neue Version ${updateInfo!!.versionName} verfügbar."
                                } else {
                                    "NYXO ist auf dem neuesten Stand."
                                }
                            } catch (e: Exception) {
                                updateStatus = "Update-Prüfung fehlgeschlagen: ${e.message ?: "Verbindung nicht möglich"}"
                            } finally {
                                updateChecking = false
                            }
                        }
                    },
                    enabled = !updateChecking,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (updateChecking) "Prüfe …" else "Nach Updates suchen") }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("APP-INFORMATIONEN", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("NYXO Version ${BuildConfig.VERSION_NAME}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text("Build ${BuildConfig.VERSION_CODE} · Paket de.neontasks", color = Muted, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showHelpGuide) {
        Dialog(onDismissRequest = { showHelpGuide = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("NYXO / HANDBUCH", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                            Text("Anleitung & Hilfe", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = { showHelpGuide = false }) { Text("Schließen", color = Cyan) }
                    }
                    HorizontalDivider(color = Line)
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HelpGuideCard("01 · ERSTE EINRICHTUNG", "Öffne die Einstellungen und füge deinen Gemini-API-Key ein. Speichere ihn verschlüsselt. Wähle anschließend ein verfügbares Gemini-Modell. Ohne API-Key funktionieren die normalen Aufgabenfunktionen weiterhin; die KI-Analyse benötigt ihn.")
                        HelpGuideCard("02 · NACHRICHTEN ERKENNEN", "Aktiviere die gewünschten Quellen Gmail und WhatsApp in den Einstellungen. Tippe danach auf „Android-Benachrichtigungszugriff öffnen“ und erlaube NYXO den Zugriff. Android zeigt nur Benachrichtigungen an, die auf deinem Gerät eingehen.")
                        HelpGuideCard("03 · VORSCHLÄGE UND ENTSCHEIDUNGEN", "NYXO analysiert passende Benachrichtigungen und legt unsichere oder bestätigungspflichtige Ergebnisse in der Benachrichtigungszentrale ab. Prüfe den Vorschlag und übernimm ihn als Aufgabe oder ignoriere ihn. Kontrolliere Titel und Fälligkeit, bevor du etwas übernimmst.")
                        HelpGuideCard("04 · KALENDER", "Beim ersten Zugriff fragt Android nach Kalenderberechtigungen. Erlaube den Lesezugriff, damit NYXO Termine anzeigen kann. Schreibzugriff wird benötigt, wenn NYXO einen Termin in deinen Android-Kalender eintragen soll. Du kannst Berechtigungen jederzeit in den Android-App-Einstellungen ändern.")
                        HelpGuideCard("05 · DATENSCHUTZ UND GEMINI", "Die lokale Pseudonymisierung ist standardmäßig aktiviert. NYXO ersetzt erkannte persönliche Angaben vor dem Versand durch Platzhalter. Die Zuordnung wird nur für die Verarbeitung im Arbeitsspeicher gehalten. Die Erkennung ist nicht vollständig: Prüfe daher, welche Inhalte du an Gemini übermitteln lässt. Die KI-Anfrage benötigt eine Internetverbindung und wird an Google Gemini gesendet.")
                        HelpGuideCard("06 · DEBUG-PROTOKOLL", "Im Bereich DEBUG-PROTOKOLL findest du erkannte Nachrichten und Verarbeitungsschritte. Tippe einen Eintrag an, um Details und Fehler zu sehen. Ausführliche Protokollierung kann zusätzliche Nachrichteninhalte und KI-Daten lokal speichern. Teile einen Export nur nach Prüfung der enthaltenen privaten Inhalte. Der API-Key wird nicht protokolliert.")
                        HelpGuideCard("07 · AUFGABEN UND ERINNERUNGEN", "Aufgaben kannst du direkt auf der Startseite hinzufügen, abhaken oder löschen. Das Widget zeigt deine Aufgaben auch auf dem Android-Startbildschirm. Intelligente Erinnerungen lassen sich in den Einstellungen ein- und ausschalten.")
                        HelpGuideCard("08 · MANUELLER KI-CHAT", "Öffne die KI-Zentrale. Füge eine Nachricht ein oder hänge eine PDF-, DOCX-, TXT-, MD-, CSV-, JSON-, XML- oder HTML-Datei an. Tippe auf Aufgaben erkennen. Gemini prüft den Inhalt über dieselbe Aufgabenlogik wie eingehende Benachrichtigungen. Unklare Vorschläge musst du weiterhin in der Benachrichtigungszentrale bestätigen. Der ausgewählte Inhalt wird zur Analyse an Google Gemini übertragen.")
                        HelpGuideCard("09 · UPDATES INSTALLIEREN", "Öffne Einstellungen → NYXO Updates und tippe auf „Nach Updates suchen“. Wenn eine neue Version verfügbar ist, kannst du sie direkt herunterladen. Nach Abschluss des Downloads tippst du auf „Heruntergeladenes Update installieren“ und bestätigst den Android-Installationsdialog. Verwende dieselbe App-Signatur wie bei der installierten Version. Deinstalliere die alte App nicht vorher: Dabei können lokale Aufgaben und Einstellungen verloren gehen.")
                        Text("Hinweis: NYXO speichert Aufgaben und Einstellungen lokal auf dem Gerät. Eine automatische Synchronisierung zwischen Geräten ist nicht eingerichtet.", color = Color(0xFFFFC66D), fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { showHelpGuide = false }, modifier = Modifier.fillMaxWidth()) { Text("Zurück zu den Einstellungen") }
                }
            }
        }
    }
}

@Composable
private fun HelpGuideCard(title: String, body: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
            Text(body, color = Color(0xFFD4DFEC), fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

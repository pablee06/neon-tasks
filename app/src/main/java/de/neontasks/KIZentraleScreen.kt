package de.neontasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.neontasks.ai.MessageLogEntry
import de.neontasks.data.Task
import de.neontasks.data.ChatMessage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val AiPanel = Color(0xFF111D2D)
private val AiLine = Color(0xFF263B53)
private val AiCyan = Color(0xFF55DDF4)
private val AiPurple = Color(0xFFB18AFF)
private val AiMuted = Color(0xFF91A5BC)
private val AiGreen = Color(0xFF69E0AE)
private val AiRed = Color(0xFFFF8585)
private val AiAmber = Color(0xFFFFC66D)

@Composable
fun KIZentraleScreen(
    tasks: List<Task>,
    logs: List<MessageLogEntry>,
    hasApiKey: Boolean,
    selectedModel: String,
    gmailEnabled: Boolean,
    whatsappEnabled: Boolean,
    smsEnabled: Boolean,
    instagramEnabled: Boolean,
    ebayEnabled: Boolean,
    onToggleSource: (String, Boolean) -> Unit,
    pseudonymizationEnabled: Boolean,
    onTogglePseudonymization: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onOpenSystem: () -> Unit,
    attachmentName: String,
    attachmentText: String,
    manualBusy: Boolean,
    manualStatus: String,
    chatMessages: List<ChatMessage>,
    onPickFile: () -> Unit,
    onRemoveAttachment: () -> Unit,
    onSendChat: (String, String, String) -> Unit
) {
    val openTasks = tasks.count { !it.done }
    val doneTasks = tasks.count { it.done }
    val successful = logs.count { it.status == "Erfolgreich" }
    val failed = logs.count { it.status == "Fehlgeschlagen" || it.status == "Fehler" }
    val running = logs.count { it.status == "Wird verarbeitet" || it.status == "Wird erneut versucht" }
    val aiReady = hasApiKey
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var manualInput by remember { mutableStateOf("") }
    val chatScrollState = rememberScrollState()
    LaunchedEffect(chatMessages.size, chatMessages.lastOrNull()?.createdAt) {
        if (chatMessages.isNotEmpty()) chatScrollState.animateScrollTo(chatScrollState.maxValue)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("KI-ZENTRALE", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black, letterSpacing = 1.4.sp)
            Text("Dein Überblick über NYXOs intelligente Verarbeitung", color = AiMuted, fontSize = 12.sp)
        }

        // Main status panel
        Card(
            colors = CardDefaults.cardColors(containerColor = AiPanel),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth().border(1.dp, AiCyan.copy(alpha = 0.22f), RoundedCornerShape(22.dp))
        ) {
            Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF17384A), Color(0xFF17223A), AiPanel)))) {
                Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(AiCyan.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
                            Text("✦", color = AiCyan, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("NYXO INTELLIGENCE", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.sp)
                            Text(if (aiReady) "KI-Schnittstelle konfiguriert" else if (!hasApiKey) "API-Key fehlt" else "Keine Nachrichtenquelle aktiviert", color = AiMuted, fontSize = 11.sp)
                        }
                        Row(
                            Modifier.clip(CircleShape).background((if (aiReady) AiGreen else AiAmber).copy(alpha = 0.13f)).padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(Modifier.size(6.dp).background(if (aiReady) AiGreen else AiAmber, CircleShape))
                            Text(if (aiReady) "BEREIT" else "PRÜFEN", color = if (aiReady) AiGreen else AiAmber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                    Text("AKTIVES MODELL", color = AiCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    Text(selectedModel, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (hasApiKey) "API-Key lokal verschlüsselt hinterlegt" else "Hinterlege deinen Gemini-Key in den Systemeinstellungen", color = if (hasApiKey) AiGreen else AiAmber, fontSize = 11.sp)
                    OutlinedButton(onClick = onOpenSystem, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = AiCyan)) {
                        Text("KI konfigurieren  →")
                    }
                }
            }
        }

        // Persistenter Gemini-Chat mit Gesprächsverlauf und Datei-Anhängen.
        Card(
            colors = CardDefaults.cardColors(containerColor = AiPanel),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth().border(1.dp, AiPurple.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
        ) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(AiPurple.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                        Text("✦", color = AiPurple, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("GEMINI-CHAT", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("Gespräch bleibt auch nach Neustarts erhalten", color = AiMuted, fontSize = 11.sp)
                    }
                    Text("LIVE", color = AiGreen, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                if (chatMessages.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
                        Text("Schreib Gemini wie einem persönlichen Assistenten. Zum Beispiel: ‚Trag meinen Arzttermin morgen um 10 Uhr in den Kalender ein.‘ Gemini fragt nach, wenn Angaben fehlen.", color = AiMuted, fontSize = 11.sp, lineHeight = 16.sp)
                    }
                } else {
                    // Eigenes, begrenztes Chatfenster: Die restliche KI-Zentrale bleibt
                    // normal scrollbar, während der Verlauf unabhängig darin scrollt.
                    Column(
                        Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(13.dp))
                            .background(Color(0xFF0B1421)).verticalScroll(chatScrollState).padding(9.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        chatMessages.takeLast(80).forEach { message ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = when (message.role) { "user" -> Arrangement.End; "status" -> Arrangement.Center; else -> Arrangement.Start }) {
                                Column(
                                    Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(14.dp))
                                        .background(when (message.role) { "user" -> Color(0xFF173B52); "status" -> Color(0xFF202B38); else -> Color(0xFF1A2638) })
                                        .padding(11.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(when (message.role) { "user" -> "DU"; "status" -> "NYXO · STATUS"; else -> "GEMINI" }, color = when (message.role) { "user" -> AiCyan; "status" -> AiMuted; else -> AiPurple }, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    Text(message.content.take(3000) + if (message.content.length > 3000) " … (gekürzt)" else "", color = Color.White, fontSize = 12.sp, lineHeight = 17.sp)
                                    if (message.attachmentName.isNotBlank()) Text("📎 ${message.attachmentName}", color = AiMuted, fontSize = 10.sp)
                                    Text(SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY).format(Date(message.createdAt)), color = AiMuted, fontSize = 9.sp)
                                }
                            }
                        }
                    }
                    Text("Letzte 80 Nachrichten · im Chatfenster scrollen", color = AiMuted, fontSize = 9.sp)
                }
                OutlinedTextField(
                    value = manualInput,
                    onValueChange = { manualInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                    placeholder = { Text("Nachricht an Gemini …", color = AiMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        focusedBorderColor = AiCyan, unfocusedBorderColor = AiLine,
                        cursorColor = AiCyan, focusedContainerColor = Color(0xFF0B1421),
                        unfocusedContainerColor = Color(0xFF0B1421)
                    )
                )
                if (attachmentName.isNotBlank()) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AiPurple.copy(alpha = 0.10f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("📎", fontSize = 15.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(attachmentName, color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1)
                        TextButton(onClick = onRemoveAttachment) { Text("Entfernen", color = AiRed, fontSize = 10.sp) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onPickFile, enabled = !manualBusy, modifier = Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(contentColor = AiPurple)) {
                        Text("Datei anhängen", fontSize = 11.sp)
                    }
                    Button(
                        onClick = {
                            onSendChat(manualInput.trim(), attachmentName, attachmentText)
                            manualInput = ""
                        },
                        enabled = hasApiKey && !manualBusy && (manualInput.isNotBlank() || attachmentText.isNotBlank()),
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = AiCyan, contentColor = Color(0xFF07111D))
                    ) {
                        if (manualBusy) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF07111D))
                        else Text("Senden  ➤", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (manualStatus.isNotBlank()) Text(manualStatus, color = AiMuted, fontSize = 11.sp)
                Text(if (hasApiKey) "Gemini kann Aufgaben und Erinnerungen in NYXO sowie Termine im Android-Kalender anlegen. Für Kalenderaktionen vorher die Berechtigung im Kalender-Tab freigeben. Der Chatverlauf bleibt lokal gespeichert." else "Zum Chatten zuerst einen Gemini-API-Key in den Systemeinstellungen hinterlegen.", color = if (hasApiKey) AiMuted else AiAmber, fontSize = 10.sp, lineHeight = 14.sp)
            }
        }

        Text("LIVE-ÜBERSICHT", color = AiMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            MetricTile("ERFOLGREICH", successful.toString(), AiGreen, Modifier.weight(1f))
            MetricTile("FEHLER", failed.toString(), AiRed, Modifier.weight(1f))
            MetricTile("IN ARBEIT", running.toString(), AiAmber, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            MetricTile("OFFENE AUFGABEN", openTasks.toString(), AiCyan, Modifier.weight(1f))
            MetricTile("ERLEDIGT", doneTasks.toString(), AiPurple, Modifier.weight(1f))
        }

        // Input source health
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("NACHRICHTENQUELLEN", color = AiMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Card(colors = CardDefaults.cardColors(containerColor = AiPanel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp)) {
                    SourceRow("WhatsApp", "Eingehende Benachrichtigungen", whatsappEnabled) { onToggleSource("WhatsApp", it) }
                    HorizontalDivider(color = AiLine.copy(alpha = 0.6f))
                    SourceRow("Gmail", "E-Mail-Benachrichtigungen", gmailEnabled) { onToggleSource("Gmail", it) }
                    HorizontalDivider(color = AiLine.copy(alpha = 0.6f))
                    SourceRow("SMS", "SMS-Benachrichtigungen", smsEnabled) { onToggleSource("SMS", it) }
                    HorizontalDivider(color = AiLine.copy(alpha = 0.6f))
                    SourceRow("Instagram", "Direktnachrichten-Benachrichtigungen", instagramEnabled) { onToggleSource("Instagram", it) }
                    HorizontalDivider(color = AiLine.copy(alpha = 0.6f))
                    SourceRow("eBay", "Käufe, Verkäufe und Nachrichten-Benachrichtigungen", ebayEnabled) { onToggleSource("eBay", it) }
                }
            }
        }

        // Privacy indicator
        Card(colors = CardDefaults.cardColors(containerColor = AiPanel), shape = RoundedCornerShape(18.dp)) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(if (pseudonymizationEnabled) AiGreen.copy(alpha = 0.12f) else AiAmber.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Text("◈", color = if (pseudonymizationEnabled) AiGreen else AiAmber, fontSize = 20.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("DATENSCHUTZ VOR DEM KI-VERSAND", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(if (pseudonymizationEnabled) "Lokale Pseudonymisierung ist aktiviert" else "Pseudonymisierung ist deaktiviert", color = if (pseudonymizationEnabled) AiGreen else AiAmber, fontSize = 11.sp)
                }
                Switch(checked = pseudonymizationEnabled, onCheckedChange = onTogglePseudonymization)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("LETZTE KI-AKTIVITÄTEN", color = AiMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                Text("${logs.size} gespeicherte Vorgänge · neueste zuerst", color = AiMuted, fontSize = 10.sp)
            }
            TextButton(onClick = onRefresh) { Text("Aktualisieren", color = AiCyan, fontSize = 12.sp) }
        }
        if (logs.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = AiPanel), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Noch keine Aktivität", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("Sobald NYXO eine Nachricht verarbeitet, erscheint sie hier mit Ergebnis und Details.", color = AiMuted, fontSize = 11.sp)
                }
            }
        } else {
            logs.take(12).forEach { entry ->
                val isOpen = entry.traceId in expanded
                val stateColor = when (entry.status) {
                    "Erfolgreich" -> AiGreen
                    "Fehler", "Fehlgeschlagen" -> AiRed
                    "Wird verarbeitet", "Wird erneut versucht" -> AiAmber
                    else -> AiMuted
                }
                Card(colors = CardDefaults.cardColors(containerColor = AiPanel), shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth().clickable {
                    expanded = if (isOpen) expanded - entry.traceId else expanded + entry.traceId
                }) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(entry.source.uppercase(), color = AiCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(8.dp))
                            Text(SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY).format(Date(entry.timestamp)), color = AiMuted, fontSize = 10.sp)
                            Spacer(Modifier.weight(1f))
                            Text(entry.status.uppercase(), color = stateColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(entry.sender.ifBlank { entry.message.take(72).ifBlank { "Systemvorgang" } }, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        if (entry.message.isNotBlank()) Text(entry.message.take(if (isOpen) 1200 else 90), color = AiMuted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = if (isOpen) 12 else 2)
                        if (isOpen) {
                            HorizontalDivider(color = AiLine)
                            Text("VERARBEITUNGSDETAILS", color = AiPurple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            if (entry.details.isEmpty()) Text("Keine technischen Details gespeichert.", color = AiMuted, fontSize = 10.sp)
                            entry.details.takeLast(100).forEach { detail ->
                                Text(detail, color = if (detail.contains("ERROR") || detail.contains("HTTP=4") || detail.contains("HTTP=5")) AiRed else Color(0xFFB9C9D9), fontSize = 10.sp, lineHeight = 14.sp)
                            }
                            Text("TRACE ${entry.traceId}", color = AiMuted, fontSize = 10.sp)
                        }
                        Text(if (isOpen) "▲ Details schließen" else "▼ Details öffnen", color = AiCyan, fontSize = 10.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Card(colors = CardDefaults.cardColors(containerColor = AiPanel), shape = RoundedCornerShape(15.dp), modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, color = accent, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Text(label, color = AiMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp, maxLines = 1)
        }
    }
}

@Composable
private fun SourceRow(name: String, description: String, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(if (enabled) AiGreen else AiMuted.copy(alpha = 0.55f), CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = AiMuted, fontSize = 10.sp)
        }
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}

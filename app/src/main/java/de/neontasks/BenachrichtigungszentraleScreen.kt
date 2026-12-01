package de.neontasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.neontasks.data.PendingDecision
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BenachrichtigungszentraleScreen(
    decisions: List<PendingDecision>,
    onAccept: (PendingDecision) -> Unit,
    onIgnore: (PendingDecision) -> Unit
) {
    var filter by remember { mutableStateOf("OPEN") }
    val openCount = decisions.count { it.status == "OPEN" }
    val shown = decisions.filter { it.status == filter }
    Column(Modifier.fillMaxSize()) {
        Text("SYSTEM-CENTER", color = Color(0xFF48DDF5), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
        Text("Benachrichtigungszentrale", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("Entscheidungen bleiben hier erhalten, auch wenn du Android-Benachrichtigungen wegwischst.", color = Color(0xFF91A4BD), fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("OPEN" to "Offen ($openCount)", "ACCEPTED" to "Übernommen", "IGNORED" to "Ignoriert").forEach { (key, label) ->
                val selected = filter == key
                TextButton(onClick = { filter = key }, modifier = Modifier.weight(1f), colors = ButtonDefaults.textButtonColors(contentColor = if (selected) Color(0xFF48DDF5) else Color(0xFF91A4BD))) {
                    Text(label, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (filter == "OPEN") "Keine offenen Entscheidungen" else "Noch keine Einträge", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(if (filter == "OPEN") "Neue Vorschläge aus Nachrichten erscheinen hier." else "Dein Entscheidungsverlauf wird hier gespeichert.", color = Color(0xFF91A4BD), fontSize = 12.sp)
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                items(shown, key = { it.id }) { decision ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A)), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().border(1.dp, Color(0xFF26384F), RoundedCornerShape(18.dp))) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(decision.source.uppercase(), color = Color(0xFF48DDF5), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text("  ·  ${decision.sender.ifBlank { "Unbekannter Absender" }}", color = Color(0xFF91A4BD), fontSize = 10.sp, modifier = Modifier.weight(1f))
                                Text(SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY).format(Date(decision.createdAt)), color = Color(0xFF91A4BD), fontSize = 9.sp)
                            }
                            val title = try { org.json.JSONObject(decision.candidateJson).optString("title", "Aufgabenvorschlag") } catch (_: Exception) { "Aufgabenvorschlag" }
                            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("„${decision.message.take(420)}${if (decision.message.length > 420) "…" else ""}“", color = Color(0xFFB6C5D8), fontSize = 12.sp)
                            when (decision.status) {
                                "OPEN" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onAccept(decision) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF164D50))) { Text("Als Aufgabe hinzufügen", fontSize = 11.sp) }
                                    OutlinedButton(onClick = { onIgnore(decision) }, modifier = Modifier.weight(0.55f), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFB6C5D8))) { Text("Ignorieren", fontSize = 11.sp) }
                                }
                                "ACCEPTED" -> Text("✓ Als Aufgabe übernommen", color = Color(0xFF64E0B0), fontSize = 11.sp)
                                else -> Text("Ignoriert · Keine Aufgabe erstellt", color = Color(0xFF91A4BD), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

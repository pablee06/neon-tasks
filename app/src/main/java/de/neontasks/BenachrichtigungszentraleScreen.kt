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
import androidx.compose.ui.text.style.TextOverflow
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
    val acceptedCount = decisions.count { it.status == "ACCEPTED" }
    val ignoredCount = decisions.count { it.status == "IGNORED" }
    val shown = decisions.filter { it.status == filter }
    Column(Modifier.fillMaxSize()) {
        Text("SYSTEM-CENTER", color = Color(0xFF48DDF5), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
        Text("Benachrichtigungszentrale", color = Color.White, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
        Text("Hier bleiben erkannte Vorschläge erhalten, auch wenn du die Android-Benachrichtigung wegwischst.", color = Color(0xFF91A4BD), fontSize = 12.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF12263A)), shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("WARTEN AUF DICH", color = Color(0xFF91A4BD), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(if (openCount == 0) "Alles geklärt" else "$openCount offene ${if (openCount == 1) "Entscheidung" else "Entscheidungen"}", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.size(42.dp).background(Color(0xFF48DDF5).copy(alpha = 0.12f), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                    Text(openCount.toString(), color = Color(0xFF48DDF5), fontSize = 20.sp, fontWeight = FontWeight.Black)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().background(Color(0xFF0D1725), RoundedCornerShape(14.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf(
                Triple("OPEN", "Offen", openCount),
                Triple("ACCEPTED", "Übernommen", acceptedCount),
                Triple("IGNORED", "Ignoriert", ignoredCount)
            ).forEach { (key, label, count) ->
                val selected = filter == key
                TextButton(onClick = { filter = key }, modifier = Modifier.weight(1f).background(if (selected) Color(0xFF1A3549) else Color.Transparent, RoundedCornerShape(10.dp)), contentPadding = PaddingValues(horizontal = 3.dp, vertical = 8.dp), colors = ButtonDefaults.textButtonColors(contentColor = if (selected) Color(0xFF48DDF5) else Color(0xFF91A4BD))) {
                    Text("$label  $count", fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(decision.source.uppercase(), color = Color(0xFF48DDF5), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text("  ·  ${decision.sender.ifBlank { "Unbekannter Absender" }}", color = Color(0xFF91A4BD), fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY).format(Date(decision.createdAt)), color = Color(0xFF91A4BD), fontSize = 10.sp)
                            }
                            val candidate = remember(decision.id, decision.candidateJson) {
                                runCatching { org.json.JSONObject(decision.candidateJson) }.getOrNull()
                            }
                            val reviewOnly = candidate?.optBoolean("review_only", false) == true
                            val cancellation = candidate?.optString("decision_type") == "TASK_CANCEL"
                            if (cancellation) Text("AUFGABENABSAGE · BESTÄTIGUNG ERFORDERLICH", color = Color(0xFFFF8B72), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                            else if (reviewOnly) Text("GEMINI BENÖTIGT DEINE PRÜFUNG", color = Color(0xFFFFC66D), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                            val title = (if (cancellation) candidate?.optString("task_title")?.takeIf { it.isNotBlank() } else candidate?.optString("title")?.takeIf { it.isNotBlank() })
                                ?: "Aufgabenvorschlag"
                            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val details = buildList {
                                candidate?.optString("category")?.takeIf { it.isNotBlank() && it != "null" }?.let { add(it) }
                                candidate?.optString("due_date")?.takeIf { it.isNotBlank() && it != "null" }?.let { add("Fällig: $it") }
                                candidate?.optInt("estimated_duration_minutes", 0)?.takeIf { it > 0 }?.let { add(if (it >= 60) "${it / 60} h${if (it % 60 > 0) " ${it % 60} min" else ""}" else "$it min") }
                            }
                            if (details.isNotEmpty() && !cancellation) Text(details.joinToString("  ·  "), color = Color(0xFF48DDF5), fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (cancellation) Text(candidate?.optString("reason").orEmpty(), color = Color(0xFFFFB49F), fontSize = 11.sp, lineHeight = 16.sp)
                            Text("„${decision.message.take(420)}${if (decision.message.length > 420) "…" else ""}“", color = Color(0xFFB6C5D8), fontSize = 12.sp, lineHeight = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            when (decision.status) {
                                "OPEN" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onAccept(decision) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF164D50))) {
                                        Text(when { cancellation -> "Absage bestätigen"; reviewOnly -> "Als Prüfaufgabe speichern"; else -> "Als Aufgabe hinzufügen" }, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                    }
                                    OutlinedButton(onClick = { onIgnore(decision) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFB6C5D8))) {
                                        Text("Ignorieren", fontSize = 11.sp, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                    }
                                }
                                "ACCEPTED" -> Text(when { cancellation -> "✓ Absage bestätigt · Aufgabe als abgesagt markiert"; reviewOnly -> "✓ Als Prüfaufgabe gespeichert"; else -> "✓ Als Aufgabe übernommen" }, color = Color(0xFF64E0B0), fontSize = 12.sp)
                                else -> Text(if (cancellation) "Absage verworfen · Aufgabe bleibt bestehen" else "Ignoriert · Keine Aufgabe erstellt", color = Color(0xFF91A4BD), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

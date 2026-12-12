package app.pbdrecorder.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pbdrecorder.data.HistoryGroup
import kotlinx.coroutines.launch

/** Each time the class filled a learning standard: date, how many scored, TP spread and the class note. */
@Composable
fun SessionsTab(classId: Long, onRecord: (String, String) -> Unit) {
    val groups by rememberQuery(classId) { app.repo.history(classId) }
    val students by rememberQuery(classId) { app.repo.students(classId) }
    val scores by rememberQuery(classId) { app.repo.scores(classId) }
    val scope = rememberCoroutineScope()
    var editNote by remember { mutableStateOf<HistoryGroup?>(null) }
    var expanded by remember { mutableStateOf<Pair<String, String>?>(null) }

    val list = groups
    if (list != null && list.isEmpty()) {
        EmptyState("🗓️", "No sessions yet", "Every time you fill a learning standard, it shows here grouped by date, with a class note.")
        return
    }
    val byDate = list.orEmpty().groupBy { it.date }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        byDate.forEach { (date, gs) ->
            item(key = "d$date") {
                Text(prettyDate(date), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
            }
            items(gs, key = { "${it.date}|${it.standard}" }) { g ->
                val key = g.date to g.standard
                val open = expanded == key
                Card(
                    onClick = { expanded = if (open) null else key },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.animateContentSize(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("SP ${g.standard}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    if (g.count > 0) "${g.count} of ${students.orEmpty().size} scored · average TP ${"%.1f".format(g.average)}"
                                    else "No scores on this day",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null)
                        }
                        if (g.count > 0) TpBar(g.perTp)
                        Row(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                .clickable { editNote = g }.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(if (g.classNote.isBlank()) "Add class note" else "Class note: ${g.classNote}",
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Icon(Icons.Filled.Edit, null, Modifier.size(16.dp))
                        }
                        if (open) {
                            val names = students.orEmpty().withIndex().associate { it.value.id to "${it.index + 1}. ${it.value.name}" }
                            val rows = scores.orEmpty().filter { it.standard == g.standard && it.date == g.date && it.tp > 0 }
                                .sortedBy { s -> students.orEmpty().indexOfFirst { it.id == s.studentId } }
                            rows.forEach { s ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(26.dp).clip(CircleShape).background(tpColor(s.tp)), contentAlignment = Alignment.Center) {
                                        Text("${s.tp}", color = tpOnColor(s.tp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(names[s.studentId] ?: "?", style = MaterialTheme.typography.bodyMedium)
                                        if (s.note.isNotBlank()) Text("📝 ${s.note}", style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            TextButton(onClick = { onRecord(g.standard, g.date) }) { Text("Continue recording this session") }
                        }
                    }
                }
            }
        }
    }

    editNote?.let { g ->
        NoteDialog("Class note · SP ${g.standard}", "For the whole class, session ${prettyDate(g.date)}", g.classNote,
            onDismiss = { editNote = null }) { text ->
            editNote = null
            scope.launch { app.repo.setClassNote(classId, g.standard, g.date, text) }
        }
    }
}

/** Horizontal stacked bar showing how many students got each TP. */
@Composable
fun TpBar(perTp: IntArray) {
    val total = (1..6).sumOf { perTp[it] }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape)) {
            for (tp in 1..6) if (perTp[tp] > 0) {
                Box(Modifier.weight(perTp[tp].toFloat() / total).height(10.dp).background(tpColor(tp)))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (tp in 1..6) if (perTp[tp] > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(tpColor(tp)))
                    Spacer(Modifier.width(3.dp))
                    Text("TP$tp: ${perTp[tp]}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

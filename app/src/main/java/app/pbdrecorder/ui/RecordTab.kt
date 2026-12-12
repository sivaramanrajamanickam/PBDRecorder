package app.pbdrecorder.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pbdrecorder.data.Score
import app.pbdrecorder.data.Standards
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private val utcIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

/** Material date picker works in UTC midnight millis. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDateDialog(iso: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = runCatching { utcIso.parse(iso)?.time }.getOrNull())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { onPick(utcIso.format(java.util.Date(it))) } ?: onDismiss() }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}

/** Ask for a learning standard number, with quick picks from this class and recent use. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StandardDialog(
    title: String,
    initial: String,
    suggestions: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    fun submit(v: String) {
        val clean = Standards.clean(v)
        if (!Standards.isValid(clean)) error = "Use numbers with dots, e.g. 1.1.2" else onConfirm(clean)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = null },
                    label = { Text("Learning standard (SP)") },
                    placeholder = { Text("e.g. 1.1.2") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = { Text(error ?: "Numbers and dots only") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (suggestions.isNotEmpty()) {
                    Text("Quick pick", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        suggestions.forEach { s -> SuggestionChip(onClick = { submit(s) }, label = { Text(s) }) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { submit(text) }) { Text("Use") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun NoteDialog(title: String, subtitle: String?, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = text, onValueChange = { text = it }, minLines = 3, maxLines = 8,
                    placeholder = { Text("Type a note…") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Save") } },
        dismissButton = {
            Row {
                if (initial.isNotBlank()) TextButton(onClick = { onSave("") }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Six round buttons TP1..TP6. Tap the selected one again to clear it. */
@Composable
fun TpButtons(selected: Int, onPick: (Int) -> Unit, size: Int = 38) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (tp in 1..6) {
            val on = tp == selected
            val c = tpColor(tp)
            Box(
                Modifier
                    .size(size.dp)
                    .clip(CircleShape)
                    .background(if (on) c else c.copy(alpha = 0.10f))
                    .border(BorderStroke(if (on) 0.dp else 1.5.dp, c.copy(alpha = if (on) 0f else 0.55f)), CircleShape)
                    .clickable { onPick(tp) },
                contentAlignment = Alignment.Center,
            ) {
                Text("$tp", fontWeight = FontWeight.Bold,
                    color = if (on) tpOnColor(tp) else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

private data class NoteTarget(val studentId: Long, val name: String, val standard: String, val note: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordTab(classId: Long, sel: RecordSelection, goToStudents: () -> Unit) {
    val students by rememberQuery(classId) { app.repo.students(classId) }
    val scores by rememberQuery(classId) { app.repo.scores(classId) }
    val classStandards by rememberQuery(classId) { app.repo.standards(classId) }
    val classNotes by rememberQuery(classId) { app.repo.classNotes(classId) }
    val showDate by app.prefs.showDate.collectAsState()
    val showNotes by app.prefs.showNotes.collectAsState()
    val scope = rememberCoroutineScope()

    var pickDate by remember { mutableStateOf(false) }
    var addStd by remember { mutableStateOf(false) }
    var noteFor by remember { mutableStateOf<NoteTarget?>(null) }
    var classNoteFor by remember { mutableStateOf<String?>(null) }
    var fillFor by remember { mutableStateOf<String?>(null) }

    val byKey = remember(scores) { scores.orEmpty().associateBy { it.studentId to it.standard } }
    val stds = sel.standards.toList()

    Column(Modifier.fillMaxSize()) {
        // ---- Controls ----
        Card(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            shape = MaterialTheme.shapes.large,
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AssistChip(
                        onClick = { pickDate = true },
                        label = { Text(if (sel.date == todayIso()) "Today · ${prettyDate(sel.date)}" else prettyDate(sel.date)) },
                        leadingIcon = { Icon(Icons.Filled.DateRange, null, Modifier.size(18.dp)) },
                    )
                    Spacer(Modifier.weight(1f))
                    Text("Session date", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    stds.forEach { s ->
                        InputChip(
                            selected = true,
                            onClick = { sel.standards.remove(s) },
                            label = { Text("SP $s", fontWeight = FontWeight.SemiBold) },
                            trailingIcon = { Icon(Icons.Filled.Close, "Remove", Modifier.size(16.dp)) },
                        )
                    }
                    if (stds.size < 2) {
                        AssistChip(
                            onClick = { addStd = true },
                            label = { Text(if (stds.isEmpty()) "Choose learning standard" else "Add a 2nd standard") },
                            leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)) },
                        )
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = showDate, onClick = { app.prefs.setShowDate(!showDate) }, label = { Text("Show dates") })
                    FilterChip(selected = showNotes, onClick = { app.prefs.setShowNotes(!showNotes) }, label = { Text("Show notes") })
                }
                // Progress + class note per standard
                stds.forEach { s ->
                    val done = students.orEmpty().count { (byKey[it.id to s]?.tp ?: 0) > 0 }
                    val total = students.orEmpty().size
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("SP $s", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(8.dp))
                            Text("$done / $total scored", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.weight(1f))
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.MoreVert, "More") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Class note for this session") }, onClick = { menu = false; classNoteFor = s })
                                    DropdownMenuItem(text = { Text("Give all unscored students a TP…") }, onClick = { menu = false; fillFor = s })
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { if (total == 0) 0f else done / total.toFloat() },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        )
                        val cn = classNotes.orEmpty()[s to sel.date]
                        if (showNotes || !cn.isNullOrBlank()) {
                            Row(
                                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                                    .clickable { classNoteFor = s }.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Class note: ", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text(if (cn.isNullOrBlank()) "tap to add" else cn, style = MaterialTheme.typography.bodySmall,
                                    fontStyle = if (cn.isNullOrBlank()) FontStyle.Italic else FontStyle.Normal,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Icon(Icons.Filled.Edit, null, Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // ---- Students ----
        val list = students
        when {
            list == null -> {}
            list.isEmpty() -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState("🧑‍🎓", "No students in this class", "Add names or import a CSV / Excel file first.")
                FilledTonalButton(onClick = goToStudents) { Text("Go to Students") }
            }
            stds.isEmpty() -> Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState("🎯", "Pick a learning standard", "Choose one or two learning standards (e.g. 1.1.2), then tap TP 1–6 for each student.")
                val quick = (classStandards.orEmpty() + app.prefs.recentStandards()).distinct().take(10)
                if (quick.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        quick.forEach { s -> SuggestionChip(onClick = { sel.standards.add(s) }, label = { Text(s) }) }
                    }
                }
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(list, key = { _, s -> s.id }) { i, st ->
                    StudentScoreCard(
                        number = i + 1,
                        name = st.name,
                        standards = stds,
                        scoreOf = { std -> byKey[st.id to std] },
                        showDate = showDate,
                        showNotes = showNotes,
                        onPick = { std, tp ->
                            val current = byKey[st.id to std]?.tp ?: 0
                            scope.launch {
                                app.repo.setScore(st.id, classId, std, if (tp == current) null else tp, sel.date)
                            }
                        },
                        onNote = { std -> noteFor = NoteTarget(st.id, st.name, std, byKey[st.id to std]?.note.orEmpty()) },
                    )
                }
            }
        }
    }

    if (pickDate) PickDateDialog(sel.date, onDismiss = { pickDate = false }) { sel.date = it; pickDate = false }
    if (addStd) StandardDialog(
        title = "Learning standard",
        initial = "",
        suggestions = (classStandards.orEmpty() + app.prefs.recentStandards()).distinct().filter { it !in stds }.take(12),
        onDismiss = { addStd = false },
        onConfirm = { s -> addStd = false; if (s !in sel.standards && sel.standards.size < 2) sel.standards.add(s); app.prefs.pushRecentStandard(s) },
    )
    noteFor?.let { t ->
        NoteDialog("Note for ${t.name}", "SP ${t.standard} · only for this student", t.note, onDismiss = { noteFor = null }) { text ->
            noteFor = null
            scope.launch { app.repo.setNote(t.studentId, classId, t.standard, text, sel.date) }
        }
    }
    classNoteFor?.let { s ->
        NoteDialog("Class note · SP $s", "For the whole class, session ${prettyDate(sel.date)}",
            classNotes.orEmpty()[s to sel.date].orEmpty(), onDismiss = { classNoteFor = null }) { text ->
            classNoteFor = null
            scope.launch { app.repo.setClassNote(classId, s, sel.date, text) }
        }
    }
    fillFor?.let { s ->
        AlertDialog(
            onDismissRequest = { fillFor = null },
            title = { Text("Fill unscored students") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Give every student without a score for SP $s this TP. Students already scored are not changed.")
                    TpButtons(0, onPick = { tp ->
                        fillFor = null
                        scope.launch { app.repo.fillEmpty(classId, s, tp, sel.date) }
                    }, size = 36)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { fillFor = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun StudentScoreCard(
    number: Int,
    name: String,
    standards: List<String>,
    scoreOf: (String) -> Score?,
    showDate: Boolean,
    showNotes: Boolean,
    onPick: (String, Int) -> Unit,
    onNote: (String) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) { Text("$number", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer) }
                Spacer(Modifier.width(10.dp))
                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            standards.forEach { std ->
                val sc = scoreOf(std)
                Column {
                    if (standards.size > 1) {
                        Text("SP $std", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TpButtons(sc?.tp ?: 0, onPick = { onPick(std, it) })
                        Spacer(Modifier.weight(1f))
                        if (showNotes) {
                            IconButton(onClick = { onNote(std) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Filled.Edit, "Note", tint = if (sc?.note.isNullOrBlank()) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    val info = buildList {
                        if (showDate && sc != null && sc.tp > 0) add("📅 ${prettyDate(sc.date, withDay = false)}")
                    }
                    if (info.isNotEmpty()) {
                        Text(info.joinToString("  ·  "), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    }
                    if (showNotes && !sc?.note.isNullOrBlank()) {
                        Text("📝 ${sc!!.note}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

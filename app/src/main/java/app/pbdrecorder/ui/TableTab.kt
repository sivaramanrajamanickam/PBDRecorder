package app.pbdrecorder.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbdrecorder.data.Student
import kotlinx.coroutines.launch

private val NameW = 132.dp
private val TpW = 64.dp
private val NoteW = 150.dp

/** Spreadsheet-like overview: students x learning standards. Date and note rows/columns appear only when switched on. */
@Composable
fun TableTab(classId: Long, onRecord: (String) -> Unit) {
    val students by rememberQuery(classId) { app.repo.students(classId) }
    val scores by rememberQuery(classId) { app.repo.scores(classId) }
    val standards by rememberQuery(classId) { app.repo.standards(classId) }
    val classNotes by rememberQuery(classId) { app.repo.classNotes(classId) }
    val showDate by app.prefs.showDate.collectAsState()
    val showNotes by app.prefs.showNotes.collectAsState()
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val byKey = remember(scores) { scores.orEmpty().associateBy { it.studentId to it.standard } }

    var headerMenu by remember { mutableStateOf<String?>(null) }
    var renameStd by remember { mutableStateOf<String?>(null) }
    var deleteStd by remember { mutableStateOf<String?>(null) }
    var editCell by remember { mutableStateOf<Pair<Student, String>?>(null) }

    val stds = standards.orEmpty()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = showDate, onClick = { app.prefs.setShowDate(!showDate) }, label = { Text("Show dates") })
            FilterChip(selected = showNotes, onClick = { app.prefs.setShowNotes(!showNotes) }, label = { Text("Show notes") })
        }
        if (stds.isEmpty() || students.isNullOrEmpty()) {
            EmptyState("📋", "Nothing to show yet", "Scores you record appear here as a table, like the Google Sheet.")
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            // Header row: learning standards (tap for options)
            item {
                TableRow(scroll, head = { HeadCell("Name") }) {
                    stds.forEach { s ->
                        Box {
                            Cell(TpW, MaterialTheme.colorScheme.primary, Modifier.clickable { headerMenu = s }) {
                                Text(s, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            DropdownMenu(expanded = headerMenu == s, onDismissRequest = { headerMenu = null }) {
                                DropdownMenuItem(text = { Text("Record SP $s") }, onClick = { headerMenu = null; onRecord(s) })
                                DropdownMenuItem(text = { Text("Rename standard") }, onClick = { headerMenu = null; renameStd = s })
                                DropdownMenuItem(text = { Text("Delete standard", color = MaterialTheme.colorScheme.error) },
                                    onClick = { headerMenu = null; deleteStd = s })
                            }
                        }
                        if (showNotes) Cell(NoteW, MaterialTheme.colorScheme.primary) {
                            Text("Note $s", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            if (showDate) item {
                TableRow(scroll, head = { HeadCell("Date filled", italic = true) }) {
                    stds.forEach { s ->
                        val dates = scores.orEmpty().filter { it.standard == s && it.tp > 0 }.map { it.date }.distinct().sorted()
                        Cell(TpW, MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)) {
                            Text(dates.joinToString("\n") { prettyDate(it, withDay = false) }, style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center)
                        }
                        if (showNotes) Cell(NoteW, MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)) {}
                    }
                }
            }
            if (showNotes) item {
                TableRow(scroll, head = { HeadCell("Class note", italic = true) }) {
                    stds.forEach { s ->
                        val notes = classNotes.orEmpty().filterKeys { it.first == s }.values
                        Cell(TpW, MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)) {}
                        Cell(NoteW, MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)) {
                            Text(notes.joinToString(" | "), style = MaterialTheme.typography.labelSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            itemsIndexed(students.orEmpty(), key = { _, s -> s.id }) { i, st ->
                TableRow(scroll, head = {
                    Cell(NameW, if (i % 2 == 0) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.surfaceContainer,
                        align = Alignment.CenterStart) {
                        Text("${i + 1}. ${st.name}", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }) {
                    stds.forEach { s ->
                        val sc = byKey[st.id to s]
                        val tp = sc?.tp ?: 0
                        Cell(TpW, if (tp > 0) tpColor(tp) else MaterialTheme.colorScheme.surfaceContainerLowest,
                            Modifier.clickable { editCell = st to s }) {
                            if (tp > 0) Text("$tp", color = tpOnColor(tp), fontWeight = FontWeight.Bold)
                            else Text("–", color = MaterialTheme.colorScheme.outline)
                        }
                        if (showNotes) Cell(NoteW, MaterialTheme.colorScheme.surfaceContainerLowest, align = Alignment.CenterStart) {
                            Text(sc?.note.orEmpty(), style = MaterialTheme.typography.labelSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }

    editCell?.let { (st, s) ->
        val current = byKey[st.id to s]
        AlertDialog(
            onDismissRequest = { editCell = null },
            title = { Text(st.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SP $s" + (current?.takeIf { it.tp > 0 }?.let { " · filled ${prettyDate(it.date)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall)
                    TpButtons(current?.tp ?: 0, onPick = { tp ->
                        editCell = null
                        scope.launch {
                            app.repo.setScore(st.id, classId, s, if (tp == current?.tp) null else tp, current?.takeIf { it.tp > 0 }?.date ?: todayIso())
                        }
                    }, size = 36)
                }
            },
            confirmButton = { TextButton(onClick = { editCell = null }) { Text("Close") } },
        )
    }
    renameStd?.let { s ->
        StandardDialog("Rename SP $s", s, emptyList(), onDismiss = { renameStd = null }) { to ->
            renameStd = null
            if (to != s) scope.launch { app.repo.renameStandard(classId, s, to) }
        }
    }
    deleteStd?.let { s ->
        ConfirmDialog("Delete SP $s?", "All scores and notes for this learning standard in this class will be deleted.", "Delete",
            onDismiss = { deleteStd = null }) {
            deleteStd = null
            scope.launch { app.repo.deleteStandard(classId, s) }
        }
    }
}

@Composable
private fun TableRow(scroll: ScrollState, head: @Composable () -> Unit, cells: @Composable () -> Unit) {
    Column {
        Row(Modifier.height(IntrinsicSize.Min)) {
            head()
            Row(Modifier.horizontalScroll(scroll)) { cells() }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

@Composable
private fun HeadCell(text: String, italic: Boolean = false) {
    Cell(NameW, if (italic) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.primary,
        align = Alignment.CenterStart) {
        Text(text, fontWeight = FontWeight.Bold, fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            color = if (italic) MaterialTheme.colorScheme.onPrimaryContainer else Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Cell(width: Dp, bg: Color, modifier: Modifier = Modifier, align: Alignment = Alignment.Center, content: @Composable () -> Unit) {
    Box(
        modifier.width(width).fillMaxHeight().heightIn(min = 44.dp).background(bg).padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = align,
    ) { content() }
}

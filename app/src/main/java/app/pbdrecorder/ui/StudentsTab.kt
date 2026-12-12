package app.pbdrecorder.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pbdrecorder.data.NameImporter
import app.pbdrecorder.data.Student
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun StudentsTab(classId: Long, snackbar: SnackbarHostState) {
    val students by rememberQuery(classId) { app.repo.students(classId) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var addDialog by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<List<String>?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<Student?>(null) }
    var deleteAll by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val names = withContext(Dispatchers.IO) {
                    val cr = context.contentResolver
                    val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    } ?: uri.lastPathSegment.orEmpty()
                    cr.openInputStream(uri)?.use { NameImporter.read(name, cr.getType(uri), it) }
                        ?: throw NameImporter.ImportException("Couldn't open the file.")
                }
                if (names.isEmpty()) importError = "No names were found in that file." else preview = names
            } catch (e: NameImporter.ImportException) {
                importError = e.message
            } catch (e: Exception) {
                importError = "Couldn't read that file: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(onClick = { addDialog = true }) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add names")
            }
            OutlinedButton(onClick = {
                picker.launch(arrayOf(
                    "text/csv", "text/comma-separated-values", "text/plain", "text/*",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/vnd.ms-excel", "application/octet-stream",
                ))
            }) {
                Icon(Icons.Filled.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Import")
            }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Sort A–Z") }, onClick = { menu = false; scope.launch { app.repo.sortStudentsAZ(classId) } })
                    DropdownMenuItem(text = { Text("Delete all students", color = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; deleteAll = true })
                }
            }
        }
        val list = students
        if (list != null && list.isEmpty()) {
            EmptyState("🧑‍🎓", "No students yet", "Tap “Add names” to type or paste names (one per line), or “Import” a CSV or Excel (.xlsx) file with a Name column.")
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(list.orEmpty(), key = { _, s -> s.id }) { i, st ->
                var rowMenu by remember { mutableStateOf(false) }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center) {
                            Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(st.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Box {
                            IconButton(onClick = { rowMenu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                            DropdownMenu(expanded = rowMenu, onDismissRequest = { rowMenu = false }) {
                                DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                    onClick = { rowMenu = false; renaming = st })
                                DropdownMenuItem(
                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        rowMenu = false
                                        scope.launch {
                                            val snap = app.repo.deleteStudent(st)
                                            val r = snackbar.showSnackbar("Deleted ${st.name}", actionLabel = "Undo", withDismissAction = true)
                                            if (r == SnackbarResult.ActionPerformed) app.repo.restoreStudent(snap)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (addDialog) NamesDialog(
        title = "Add students",
        initial = "",
        existing = list.orEmpty().map { it.name },
        onDismiss = { addDialog = false },
    ) { names ->
        addDialog = false
        scope.launch {
            val n = app.repo.addStudents(classId, names)
            snackbar.showSnackbar("Added $n ${if (n == 1) "student" else "students"}")
        }
    }
    preview?.let { names ->
        NamesDialog(
            title = "Import ${names.size} names",
            initial = names.joinToString("\n"),
            existing = list.orEmpty().map { it.name },
            onDismiss = { preview = null },
        ) { final ->
            preview = null
            scope.launch {
                val n = app.repo.addStudents(classId, final)
                snackbar.showSnackbar("Imported $n ${if (n == 1) "student" else "students"}")
            }
        }
    }
    importError?.let { msg ->
        AlertDialog(
            onDismissRequest = { importError = null },
            title = { Text("Import problem") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { importError = null }) { Text("OK") } },
        )
    }
    renaming?.let { st ->
        TextInputDialog("Rename student", "Name", st.name, onDismiss = { renaming = null }) { name ->
            renaming = null
            scope.launch { app.repo.renameStudent(st, name) }
        }
    }
    if (deleteAll) ConfirmDialog(
        "Delete all students?",
        "All ${list.orEmpty().size} students in this class and their scores will be deleted.",
        "Delete all",
        onDismiss = { deleteAll = false },
    ) {
        deleteAll = false
        scope.launch { app.repo.deleteAllStudents(classId) }
    }
}

/** Edit a list of names, one per line. Used for typing/pasting and for checking an import. */
@Composable
private fun NamesDialog(
    title: String,
    initial: String,
    existing: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    var skipDupes by remember { mutableStateOf(true) }
    val existingLower = remember(existing) { existing.map { it.trim().lowercase() }.toSet() }
    val names = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val dupes = names.count { it.lowercase() in existingLower }
    val final = if (skipDupes) names.filter { it.lowercase() !in existingLower }.distinctBy { it.lowercase() } else names
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("One name per line. You can edit before saving.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    minLines = 5, maxLines = 12,
                    placeholder = { Text("Ahmad bin Ali\nSiti Nur Aisyah\n…") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (dupes > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = skipDupes, onCheckedChange = { skipDupes = it })
                    Text("Skip $dupes already in this class", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(final) }, enabled = final.isNotEmpty()) {
                Text("Add ${final.size}", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

package app.pbdrecorder.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pbdrecorder.Nav
import app.pbdrecorder.Screen
import app.pbdrecorder.sync.SyncState
import kotlinx.coroutines.launch

private val cardGradients = listOf(
    listOf(Color(0xFF3D5AFE), Color(0xFF7C4DFF)),
    listOf(Color(0xFF00897B), Color(0xFF26C6DA)),
    listOf(Color(0xFFFF7043), Color(0xFFFFA726)),
    listOf(Color(0xFF8E24AA), Color(0xFFEC407A)),
    listOf(Color(0xFF43A047), Color(0xFF9CCC65)),
    listOf(Color(0xFF1E88E5), Color(0xFF4FC3F7)),
)

/** Small status pill: synced / pending / syncing / error. Tap to sync now. */
@Composable
fun SyncBadge(onClick: () -> Unit) {
    val state by app.sync.state.collectAsState()
    val (text, color) = when (val s = state) {
        SyncState.NotSignedIn -> "Not connected" to MaterialTheme.colorScheme.onSurfaceVariant
        SyncState.Running -> "Syncing…" to MaterialTheme.colorScheme.primary
        is SyncState.Failed -> "Sync problem" to MaterialTheme.colorScheme.error
        is SyncState.Idle -> (if (s.pending) "Waiting to sync" else "Synced") to
            (if (s.pending) MaterialTheme.colorScheme.secondary else Color(0xFF2E7D32))
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (state) {
            SyncState.Running -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = color)
            is SyncState.Failed -> Icon(Icons.Filled.Warning, null, Modifier.size(16.dp), tint = color)
            is SyncState.Idle -> Icon(if ((state as SyncState.Idle).pending) Icons.Filled.Refresh else Icons.Filled.CheckCircle, null, Modifier.size(16.dp), tint = color)
            else -> Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        }
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold)
    }
}

/** Tapping the badge: sync if connected, otherwise open Settings. */
fun onBadgeClick(nav: Nav) {
    when (app.sync.state.value) {
        SyncState.NotSignedIn -> nav.push(Screen.Settings)
        is SyncState.Failed -> nav.push(Screen.Settings)
        else -> app.sync.syncInBackground(full = false)
    }
}

/** A colourful card for a year or a class, with a ⋮ menu for rename / delete. */
@Composable
fun GroupCard(
    title: String,
    subtitle: String,
    index: Int,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = cardGradients[index % cardGradients.size]
    var menu by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(colors))
                .padding(start = 20.dp, top = 18.dp, bottom = 18.dp, end = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, color = Color.White,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.size(4.dp))
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Color.White) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                            onClick = { menu = false; onRename() })
                        DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; onDelete() })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(nav: Nav) {
    val years by rememberQuery { app.repo.years() }
    val state by app.sync.state.collectAsState()
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<app.pbdrecorder.data.Year?>(null) }
    var deleting by remember { mutableStateOf<app.pbdrecorder.data.Year?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("PBD Recorder", fontWeight = FontWeight.Bold)
                        Text("Pentaksiran Bilik Darjah", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    SyncBadge { onBadgeClick(nav) }
                    IconButton(onClick = { nav.push(Screen.Settings) }) { Icon(Icons.Filled.Settings, "Settings") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add year") },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state == SyncState.NotSignedIn) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Connect Google Sheets", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("Sign in with Google so every score is copied to your spreadsheet. Everything is saved on this phone first, so you can start right away.",
                                style = MaterialTheme.typography.bodyMedium)
                            FilledTonalButton(onClick = { nav.push(Screen.Settings) }) { Text("Set up") }
                        }
                    }
                }
            }
            val list = years
            if (list != null && list.isEmpty()) {
                item {
                    EmptyState("📚", "No years yet", "Tap “Add year” to start, e.g. 2026. Then add classes and students inside it.")
                }
            }
            items(list.orEmpty(), key = { it.id }) { y ->
                GroupCard(
                    title = y.name,
                    subtitle = "${y.classCount} ${if (y.classCount == 1) "class" else "classes"} · ${y.studentCount} students",
                    index = list!!.indexOf(y),
                    onClick = { nav.push(Screen.Year(y.id)) },
                    onRename = { renaming = y },
                    onDelete = { deleting = y },
                )
            }
        }
    }

    if (adding) TextInputDialog(
        title = "Add year", label = "Year (e.g. 2026)", confirm = "Add",
        onDismiss = { adding = false },
        onConfirm = { name -> adding = false; scope.launch { app.repo.addYear(name) } },
    )
    renaming?.let { y ->
        TextInputDialog(
            title = "Rename year", label = "Year", initial = y.name,
            onDismiss = { renaming = null },
            onConfirm = { name -> renaming = null; scope.launch { app.repo.renameYear(y.id, name) } },
        )
    }
    deleting?.let { y ->
        ConfirmDialog(
            title = "Delete ${y.name}?",
            message = "This deletes ${y.classCount} classes, ${y.studentCount} students and all their PBD scores in this year. Their tabs in Google Sheets are removed on the next sync. This can't be undone.",
            confirm = "Delete year",
            onDismiss = { deleting = null },
            onConfirm = { deleting = null; scope.launch { app.repo.deleteYear(y.id) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YearScreen(yearId: Long, nav: Nav) {
    val year by rememberQuery(yearId) { app.repo.getYear(yearId) }
    val classes by rememberQuery(yearId) { app.repo.classes(yearId) }
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<app.pbdrecorder.data.SchoolClass?>(null) }
    var deleting by remember { mutableStateOf<app.pbdrecorder.data.SchoolClass?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(year?.name ?: "", fontWeight = FontWeight.Bold)
                        Text("Classes", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = { IconButton(onClick = nav.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { SyncBadge { onBadgeClick(nav) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add class") })
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val list = classes
            if (list != null && list.isEmpty()) {
                item { EmptyState("🏫", "No classes yet", "Tap “Add class”, e.g. 4 Bestari. Each class gets its own tab in Google Sheets.") }
            }
            items(list.orEmpty(), key = { it.id }) { c ->
                GroupCard(
                    title = c.name,
                    subtitle = "${c.studentCount} students",
                    index = list!!.indexOf(c) + 1,
                    onClick = { nav.push(Screen.Class(c.id)) },
                    onRename = { renaming = c },
                    onDelete = { deleting = c },
                )
            }
        }
    }

    if (adding) TextInputDialog(
        title = "Add class", label = "Class name (e.g. 4 Bestari)", confirm = "Add",
        onDismiss = { adding = false },
        onConfirm = { name -> adding = false; scope.launch { app.repo.addClass(yearId, name) } },
    )
    renaming?.let { c ->
        TextInputDialog(
            title = "Rename class", label = "Class name", initial = c.name,
            onDismiss = { renaming = null },
            onConfirm = { name -> renaming = null; scope.launch { app.repo.renameClass(c.id, name) } },
        )
    }
    deleting?.let { c ->
        ConfirmDialog(
            title = "Delete ${c.name}?",
            message = "This deletes ${c.studentCount} students and all their PBD scores in this class, and removes its tab in Google Sheets on the next sync. This can't be undone.",
            confirm = "Delete class",
            onDismiss = { deleting = null },
            onConfirm = { deleting = null; scope.launch { app.repo.deleteClass(c.id) } },
        )
    }
}

package app.pbdrecorder.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pbdrecorder.BuildConfig
import app.pbdrecorder.CrashReporter
import app.pbdrecorder.Nav
import app.pbdrecorder.Screen
import app.pbdrecorder.sync.GoogleAuth
import app.pbdrecorder.sync.SyncState
import kotlinx.coroutines.launch

const val SIGNING_SHA1 = "E5:E3:18:C6:54:C5:4C:74:C6:00:C3:E0:F3:1D:A2:17:1A:42:3A:85"

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(nav: Nav) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by app.sync.state.collectAsState()
    val account by app.prefs.account.collectAsState()
    val sheetId by app.prefs.spreadsheetId.collectAsState()
    val autoSync by app.prefs.autoSync.collectAsState()
    val hideCols by app.prefs.hideSheetCols.collectAsState()
    val showDate by app.prefs.showDate.collectAsState()
    val showNotes by app.prefs.showNotes.collectAsState()
    var signingIn by remember { mutableStateOf(false) }
    var signInError by remember { mutableStateOf<String?>(null) }
    var newSheetConfirm by remember { mutableStateOf(false) }
    var testCrash by remember { mutableStateOf(false) }
    val crashCount by remember { mutableIntStateOf(CrashReporter.list(context).size) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        signingIn = false
        if (res.resultCode == Activity.RESULT_OK) {
            try {
                val r = GoogleAuth.resultFromIntent(context, res.data)
                app.sync.onSignedIn(GoogleAuth.emailOf(r))
            } catch (e: Exception) {
                CrashReporter.write(context, Thread.currentThread(), e, fatal = false)
                signInError = "Sign-in failed: ${e.message}"
            }
        } else {
            signInError = "Sign-in was cancelled."
        }
    }

    fun signIn() {
        signingIn = true
        scope.launch {
            try {
                val r = GoogleAuth.authorize(context, null)
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) {
                    launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                } else {
                    signingIn = false
                    app.sync.onSignedIn(GoogleAuth.emailOf(r))
                }
            } catch (e: Exception) {
                signingIn = false
                CrashReporter.write(context, Thread.currentThread(), e, fatal = false)
                signInError = "Google sign-in failed: ${e.message}\n\nIf it says DEVELOPER_ERROR or 10, the Google Cloud OAuth client is missing or has the wrong package name / SHA-1. See the setup steps below."
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = nav.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Section("Google Sheets") {
                    if (state == SyncState.NotSignedIn) {
                        Text("Sign in with your Google account. The app creates one spreadsheet called “PBD Recorder” in your Drive and can only see that file.",
                            style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { signIn() }, enabled = !signingIn) {
                            if (signingIn) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Filled.AccountCircle, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Sign in with Google")
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AccountCircle, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(account ?: "Signed in", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        }
                        val status = when (val s = state) {
                            SyncState.Running -> "Syncing now…"
                            is SyncState.Failed -> s.message
                            is SyncState.Idle -> (if (s.lastAt > 0) "Last synced ${prettyTime(s.lastAt)}" else "Not synced yet") +
                                (if (s.pending) " · changes waiting" else "")
                            else -> ""
                        }
                        Text(status, style = MaterialTheme.typography.bodySmall,
                            color = if (state is SyncState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { app.sync.syncInBackground(full = true) }, enabled = state != SyncState.Running) { Text("Sync now") }
                            if (sheetId != null) OutlinedButton(onClick = {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://docs.google.com/spreadsheets/d/$sheetId/edit")))
                            }) { Text("Open sheet") }
                        }
                        if ((state as? SyncState.Failed)?.needsSignIn == true) {
                            OutlinedButton(onClick = { signIn() }) { Text("Sign in again") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { newSheetConfirm = true }) { Text("Start a new spreadsheet") }
                            TextButton(onClick = { app.sync.signOut() }) { Text("Disconnect", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                    ToggleRow("Auto-sync", "Upload a few seconds after each change", autoSync) { app.prefs.setAutoSync(it) }
                    ToggleRow("Hide dates & notes in the sheet", "Date-filled and class-note rows and student-note columns stay hidden in Google Sheets until you unhide them", hideCols) {
                        app.prefs.setHideSheetCols(it)
                        scope.launch { app.repo.markAllDirty(); app.sync.syncInBackground(full = true) }
                    }
                }
            }
            item {
                Section("In the app") {
                    ToggleRow("Show dates", "Show the date each score was filled", showDate) { app.prefs.setShowDate(it) }
                    ToggleRow("Show notes", "Show student notes and class notes", showNotes) { app.prefs.setShowNotes(it) }
                }
            }
            item {
                Section("Crash reports") {
                    Text(if (crashCount == 0) "No crashes recorded. 🎉" else "$crashCount reports saved on this phone.",
                        style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { nav.push(Screen.Crashes) }) { Text("View reports") }
                        TextButton(onClick = { testCrash = true }) { Text("Test crash") }
                    }
                }
            }
            item {
                Section("Google Cloud setup (one time)") {
                    Text("Google only lets this app sign in after you register it in Google Cloud Console → APIs & Services → Credentials → Create OAuth client ID → Android:",
                        style = MaterialTheme.typography.bodySmall)
                    CopyRow("Package name", "app.pbdrecorder")
                    CopyRow("SHA-1", SIGNING_SHA1)
                    Text("Also enable the “Google Sheets API” and add your Gmail as a test user on the OAuth consent screen.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                Text("PBD Recorder ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline, modifier = Modifier.fillMaxWidth().padding(8.dp))
            }
        }
    }

    signInError?.let { msg ->
        AlertDialog(
            onDismissRequest = { signInError = null },
            title = { Text("Google sign-in") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { signInError = null }) { Text("OK") } },
        )
    }
    if (newSheetConfirm) ConfirmDialog(
        "Start a new spreadsheet?",
        "A fresh “PBD Recorder” spreadsheet is created and everything is uploaded to it. The old spreadsheet stays in your Drive untouched.",
        "Create new", destructive = false,
        onDismiss = { newSheetConfirm = false },
    ) { newSheetConfirm = false; app.sync.startNewSpreadsheet() }
    if (testCrash) ConfirmDialog(
        "Test the crash reporter?",
        "The app will close on purpose. Open it again and you'll see the crash report.",
        "Crash now",
        onDismiss = { testCrash = false },
    ) { throw RuntimeException("Test crash from Settings (this is on purpose)") }
}

@Composable
private fun CopyRow(label: String, value: String) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
        TextButton(onClick = { copyText(context, label, value) }) { Text("Copy") }
    }
}

@Composable
fun CrashDialog(report: CrashReporter.Report, onOpenAll: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("The app closed unexpectedly") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sorry about that. A crash report was saved. Share it so the problem can be fixed.")
                Text(report.title, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = { shareText(context, "PBD Recorder crash report", report.text()); onDismiss() }) { Text("Share report") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onOpenAll) { Text("View") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrashesScreen(nav: Nav) {
    val context = LocalContext.current
    var reports by remember { mutableStateOf(CrashReporter.list(context)) }
    var open by remember { mutableStateOf<java.io.File?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Crash reports", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = nav.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (reports.isNotEmpty()) {
                        IconButton(onClick = {
                            shareText(context, "PBD Recorder crash reports", reports.joinToString("\n\n==========\n\n") { it.text() })
                        }) { Icon(Icons.Filled.Share, "Share all") }
                        IconButton(onClick = { CrashReporter.clear(context); reports = emptyList() }) { Icon(Icons.Filled.Delete, "Delete all") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (reports.isEmpty()) item { EmptyState("✅", "No reports", "Crashes and sync errors are saved here so they can be shared for fixing.") }
            items(reports, key = { it.file.name }) { r ->
                Card(
                    onClick = { open = if (open == r.file) null else r.file },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (r.file.name.startsWith("crash")) "💥 Crash" else "⚠️ Error",
                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(prettyTime(r.time), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(r.title, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        if (open == r.file) {
                            Text(r.text(), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        }
                        Row {
                            TextButton(onClick = { copyText(context, "Crash report", r.text()) }) { Text("Copy") }
                            TextButton(onClick = { shareText(context, "PBD Recorder crash report", r.text()) }) { Text("Share") }
                        }
                    }
                }
            }
        }
    }
}

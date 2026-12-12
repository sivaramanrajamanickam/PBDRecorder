package app.pbdrecorder.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.pbdrecorder.CrashReporter
import app.pbdrecorder.data.Prefs
import app.pbdrecorder.data.Repo
import app.pbdrecorder.data.SchoolClass
import app.pbdrecorder.data.Score
import app.pbdrecorder.data.Standards
import app.pbdrecorder.data.Student
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

sealed interface SyncState {
    data object NotSignedIn : SyncState
    data class Idle(val lastAt: Long, val pending: Boolean) : SyncState
    data object Running : SyncState
    data class Failed(val message: String, val needsSignIn: Boolean = false) : SyncState
}

/**
 * Mirrors the phone's data into one Google Spreadsheet:
 *  - one tab per class ("Year - Class"): No | Name | then for each learning
 *    standard three columns: TP, Date, Note. Date and Note columns are hidden
 *    in the sheet (Settings can show them).
 *  - a "History" tab listing every score by the day it was filled.
 * The whole mirror is written in ONE batchUpdate call, so it's fast and atomic.
 */
class SyncManager(
    private val context: Context,
    private val repo: Repo,
    private val prefs: Prefs,
) {
    companion object {
        const val HISTORY_TITLE = "History"
        const val SESSIONS_TITLE = "Sessions"
        private const val HISTORY_GID = 1000
        private const val SESSIONS_GID = 1001
        private const val HEADER_ROWS = 3
        private const val SPREADSHEET_TITLE = "PBD Recorder"
        private const val AUTO_DELAY_MS = 4_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mutex = Mutex()
    private var autoJob: Job? = null

    private val _state = MutableStateFlow<SyncState>(
        if (prefs.signedIn) SyncState.Idle(prefs.lastSyncAt, true) else SyncState.NotSignedIn
    )
    val state: StateFlow<SyncState> = _state

    init {
        repo.onClassChanged = { requestAuto() }
        scope.launch { refreshIdle() }
    }

    private suspend fun refreshIdle() {
        if (_state.value is SyncState.Running) return
        _state.value = if (!prefs.signedIn) SyncState.NotSignedIn
        else if (_state.value is SyncState.Failed) _state.value
        else SyncState.Idle(prefs.lastSyncAt, repo.hasPendingChanges())
    }

    /** Debounced sync after edits, so tapping many TP buttons makes one upload. */
    fun requestAuto() {
        scope.launch { refreshIdle() }
        if (!prefs.signedIn || !prefs.autoSync.value) return
        autoJob?.cancel()
        autoJob = scope.launch {
            delay(AUTO_DELAY_MS)
            if (isOnline()) syncNow(full = false)
        }
    }

    fun onSignedIn(email: String?) {
        prefs.signedIn = true
        if (email != null) prefs.setAccount(email)
        scope.launch { syncNow(full = true) }
    }

    fun signOut() {
        prefs.signedIn = false
        prefs.setAccount(null)
        _state.value = SyncState.NotSignedIn
    }

    /** Start a brand-new spreadsheet (the old one is left untouched in Drive). */
    fun startNewSpreadsheet() {
        scope.launch {
            prefs.setSpreadsheetId(null)
            repo.resetSheetLinks()
            syncNow(full = true)
        }
    }

    fun syncInBackground(full: Boolean) {
        scope.launch { syncNow(full) }
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun syncNow(full: Boolean): Boolean = mutex.withLock {
        if (!prefs.signedIn) { _state.value = SyncState.NotSignedIn; return false }
        if (!isOnline()) {
            _state.value = SyncState.Failed("No internet. Your scores are saved on the phone and will upload later.")
            return false
        }
        _state.value = SyncState.Running
        try {
            val auth = GoogleAuth.authorize(context, prefs.account.value)
            val token = auth.accessToken
            if (auth.hasResolution() || token == null) {
                _state.value = SyncState.Failed("Google needs you to sign in again.", needsSignIn = true)
                return false
            }
            try {
                runSync(SheetsApi(token), full)
            } catch (e: ApiException) {
                if (e.code == 401) {
                    GoogleAuth.clearToken(context, token)
                    val again = GoogleAuth.authorize(context, prefs.account.value).accessToken
                        ?: throw e
                    runSync(SheetsApi(again), full)
                } else throw e
            }
            prefs.lastSyncAt = System.currentTimeMillis()
            _state.value = SyncState.Idle(prefs.lastSyncAt, repo.hasPendingChanges())
            return true
        } catch (e: Exception) {
            withContext(Dispatchers.IO) { runCatching { CrashReporter.write(context, Thread.currentThread(), e, fatal = false) } }
            val msg = when {
                e is ApiException && e.code == 403 -> "Google refused access (403). Check that the Google Sheets API is enabled in your Google Cloud project. ${e.message}"
                e is ApiException -> e.message ?: "Google Sheets error"
                e.javaClass.simpleName.contains("ApiException") -> "Google sign-in failed: ${e.message}. Check the Google Cloud setup (package name + SHA-1)."
                else -> "Sync failed: ${e.message ?: e.javaClass.simpleName}"
            }
            _state.value = SyncState.Failed(msg)
            return false
        }
    }

    private suspend fun runSync(api: SheetsApi, fullIn: Boolean) = withContext(Dispatchers.IO) {
        var full = fullIn
        var freshSpreadsheet = false
        var sheetId = prefs.spreadsheetId.value
        if (sheetId != null) {
            // Spreadsheet deleted or not reachable with this account -> make a new one.
            val exists = try { api.sheets(sheetId); true } catch (e: ApiException) {
                if (e.code == 404 || e.code == 403) false else throw e
            }
            if (!exists) {
                sheetId = null
            }
        }
        if (sheetId == null) {
            sheetId = api.create(SPREADSHEET_TITLE, HISTORY_GID)
            prefs.setSpreadsheetId(sheetId)
            repo.resetSheetLinks()
            full = true
            freshSpreadsheet = true
        }
        if (prefs.account.value == null) api.email()?.let { prefs.setAccount(it) }

        val existing = api.sheets(sheetId).associateBy { it.gid }
        // resetSheetLinks() may have just cleared the tab ids, so read classes now.
        val classes = repo.allClasses()
        val requests = JSONArray()

        // 1) Remove tabs of deleted classes.
        val deleted = repo.deletedTabs()
        for (gid in deleted) if (gid in existing && gid != HISTORY_GID && gid != SESSIONS_GID) {
            requests.put(JSONObject().put("deleteSheet", JSONObject().put("sheetId", gid)))
        }

        // 2) Work out tab names (unique, valid) and tab ids.
        val ourGids = classes.mapNotNull { it.sheetGid }.toSet() + HISTORY_GID + SESSIONS_GID
        val reserved = existing.values.filter { it.gid !in ourGids && it.gid !in deleted }.map { it.title.lowercase() }.toMutableSet()
        reserved.add(HISTORY_TITLE.lowercase())
        reserved.add(SESSIONS_TITLE.lowercase())
        val usedGids = (existing.keys + ourGids).toMutableSet()
        val titles = HashMap<Long, String>()
        val gids = HashMap<Long, Int>()
        val created = HashSet<Long>()
        for (c in classes) {
            var title = tabTitle(c)
            var n = 2
            while (title.lowercase() in reserved) title = tabTitle(c) + " ($n)".also { n++ }
            reserved.add(title.lowercase())
            titles[c.id] = title
            val gid = c.sheetGid?.takeIf { it in existing }
            if (gid != null) gids[c.id] = gid else {
                var g = (c.id * 7919 % 1_000_000_000).toInt() + 2000
                while (g in usedGids) g++
                usedGids.add(g)
                gids[c.id] = g
                created.add(c.id)
            }
        }

        // 3) Rename in two steps so swapped names never collide.
        val renamed = classes.filter { it.id !in created && existing[gids[it.id]]?.title != titles[it.id] }
        for (c in renamed) requests.put(rename(gids[c.id]!!, "tmp-${gids[c.id]}"))
        for (c in renamed) requests.put(rename(gids[c.id]!!, titles[c.id]!!))
        for (c in classes.filter { it.id in created }) {
            requests.put(JSONObject().put("addSheet", JSONObject().put("properties",
                JSONObject().put("sheetId", gids[c.id]).put("title", titles[c.id]))))
        }
        if (HISTORY_GID !in existing) {
            requests.put(JSONObject().put("addSheet", JSONObject().put("properties",
                JSONObject().put("sheetId", HISTORY_GID).put("title", HISTORY_TITLE).put("index", 0))))
        }
        if (SESSIONS_GID !in existing) {
            requests.put(JSONObject().put("addSheet", JSONObject().put("properties",
                JSONObject().put("sheetId", SESSIONS_GID).put("title", SESSIONS_TITLE).put("index", 0))))
        }

        // 4) Rewrite the content of every class tab that changed.
        val hide = prefs.hideSheetCols.value
        val toWrite = classes.filter { full || it.dirty || it.id in created }
        val allScores = HashMap<Long, List<Score>>()
        val allStudents = HashMap<Long, List<Student>>()
        val allNotes = HashMap<Long, Map<Pair<String, String>, String>>()
        for (c in classes) {
            allScores[c.id] = repo.scores(c.id)
            allStudents[c.id] = repo.students(c.id)
            allNotes[c.id] = repo.classNotes(c.id)
        }
        for (c in toWrite) {
            writeClassTab(requests, gids[c.id]!!, allStudents[c.id]!!, allScores[c.id]!!, allNotes[c.id]!!, hide, c.id in created)
        }

        // Sessions tab: one line per class + learning standard + day, with the class note.
        val sessions = ArrayList<List<JSONObject>>()
        for (c in classes) for (h in repo.history(c.id)) {
            sessions += listOf(str(h.date), str(c.yearName), str(c.name), str(h.standard), num(h.count),
                if (h.count > 0) num(Math.round(h.average * 10) / 10.0) else JSONObject()) +
                (1..6).map { num(h.perTp[it]) } + listOf(if (h.classNote.isBlank()) JSONObject() else str(h.classNote))
        }
        sessions.sortWith(compareByDescending<List<JSONObject>> { cellText(it[0]) }
            .thenBy { cellText(it[1]).lowercase() }.thenBy { cellText(it[2]).lowercase() }
            .thenBy(Standards.comparator) { cellText(it[3]) })
        writeSimpleTab(requests, SESSIONS_GID,
            listOf("Date", "Year", "Class", "Learning standard", "Students scored", "Average TP",
                "TP1", "TP2", "TP3", "TP4", "TP5", "TP6", "Class note"),
            sessions, freshSpreadsheet || SESSIONS_GID !in existing)

        // 5) History tab: every score by day, class and learning standard.
        writeHistory(requests, classes, allStudents, allScores, freshSpreadsheet || HISTORY_GID !in existing)

        api.batchUpdate(sheetId, requests)

        for (gid in deleted) repo.clearDeletedTab(gid)
        for (c in classes) {
            if (c.sheetGid != gids[c.id]) repo.setSheetGid(c.id, gids[c.id])
        }
        for (c in toWrite) repo.markClean(c.id)
    }

    private fun cellText(cell: JSONObject): String =
        cell.optJSONObject("userEnteredValue")?.optString("stringValue").orEmpty()

    private fun writeSimpleTab(requests: JSONArray, gid: Int, headers: List<String>, lines: List<List<JSONObject>>, isNew: Boolean) {
        requests.put(JSONObject().put("updateSheetProperties", JSONObject()
            .put("properties", JSONObject().put("sheetId", gid).put("gridProperties", JSONObject()
                .put("rowCount", maxOf(lines.size + 5, 20)).put("columnCount", headers.size).put("frozenRowCount", 1)))
            .put("fields", "gridProperties(rowCount,columnCount,frozenRowCount)")))
        requests.put(JSONObject().put("updateCells", JSONObject()
            .put("range", JSONObject().put("sheetId", gid))
            .put("fields", "userEnteredValue")))
        val rows = JSONArray()
        rows.put(row(headers.map { str(it) }))
        for (l in lines) rows.put(row(l))
        requests.put(JSONObject().put("updateCells", JSONObject()
            .put("start", JSONObject().put("sheetId", gid).put("rowIndex", 0).put("columnIndex", 0))
            .put("rows", rows)
            .put("fields", "userEnteredValue")))
        if (isNew) {
            requests.put(JSONObject().put("repeatCell", JSONObject()
                .put("range", JSONObject().put("sheetId", gid).put("startRowIndex", 0).put("endRowIndex", 1))
                .put("cell", JSONObject().put("userEnteredFormat", JSONObject()
                    .put("backgroundColor", color(0x3D5AFE))
                    .put("textFormat", JSONObject().put("bold", true).put("foregroundColor", color(0xFFFFFF)))))
                .put("fields", "userEnteredFormat(backgroundColor,textFormat)")))
        }
    }

    private fun tabTitle(c: SchoolClass): String {
        val raw = "${c.yearName} - ${c.name}"
        return raw.replace(Regex("[\\[\\]*?/\\\\:']"), " ").replace(Regex("\\s+"), " ").trim().take(90)
            .ifBlank { "Class ${c.id}" }
    }

    private fun rename(gid: Int, title: String) = JSONObject().put("updateSheetProperties", JSONObject()
        .put("properties", JSONObject().put("sheetId", gid).put("title", title))
        .put("fields", "title"))

    private fun str(s: String) = JSONObject().put("userEnteredValue", JSONObject().put("stringValue", s))
    private fun num(n: Number) = JSONObject().put("userEnteredValue", JSONObject().put("numberValue", n))
    private fun row(cells: List<JSONObject>) = JSONObject().put("values", JSONArray(cells))
    private fun color(hex: Long) = JSONObject()
        .put("red", ((hex shr 16) and 0xFF) / 255.0)
        .put("green", ((hex shr 8) and 0xFF) / 255.0)
        .put("blue", (hex and 0xFF) / 255.0)

    private val tpColors = listOf(0xFFCDD2L, 0xFFE0B2L, 0xFFF59DL, 0xDCEDC8L, 0xA5D6A7L, 0x80CBC4L)

    /**
     * Class tab layout:
     *   row 1: No | Name | <std> | Note <std> | <std> | Note <std> ...
     *   row 2: "Date filled" — the day the class filled each standard (hidden)
     *   row 3: "Class note" — whole-class note per standard (hidden)
     *   row 4+: students, TP scores and each student's own note (note columns hidden)
     */
    private fun writeClassTab(
        requests: JSONArray, gid: Int, students: List<Student>, scores: List<Score>,
        classNotes: Map<Pair<String, String>, String>, hide: Boolean, isNew: Boolean,
    ) {
        val standards = (scores.map { it.standard } + classNotes.keys.map { it.first })
            .distinct().sortedWith(Standards.comparator)
        val byKey = scores.associateBy { it.studentId to it.standard }
        val cols = 2 + standards.size * 2
        val rowsCount = students.size + HEADER_ROWS

        requests.put(JSONObject().put("updateSheetProperties", JSONObject()
            .put("properties", JSONObject().put("sheetId", gid).put("gridProperties", JSONObject()
                .put("rowCount", maxOf(rowsCount + 5, 20))
                .put("columnCount", maxOf(cols, 6))
                .put("frozenRowCount", HEADER_ROWS)
                .put("frozenColumnCount", 2)))
            .put("fields", "gridProperties(rowCount,columnCount,frozenRowCount,frozenColumnCount)")))

        // Clear old values, then write the fresh table.
        requests.put(JSONObject().put("updateCells", JSONObject()
            .put("range", JSONObject().put("sheetId", gid))
            .put("fields", "userEnteredValue")))

        val rows = JSONArray()
        val header = mutableListOf(str("No"), str("Name"))
        val dateRow = mutableListOf(JSONObject(), str("Date filled"))
        val noteRow = mutableListOf(JSONObject(), str("Class note"))
        for (std in standards) {
            header += listOf(str(std), str("Note $std"))
            val dates = scores.filter { it.standard == std && it.tp > 0 }.map { it.date }.distinct().sorted()
            dateRow += listOf(if (dates.isEmpty()) JSONObject() else str(dates.joinToString(", ")), JSONObject())
            val notes = classNotes.filterKeys { it.first == std }.toSortedMap(compareBy { it.second })
                .map { (k, v) -> if (classNotes.keys.count { it.first == std } > 1) "${k.second}: $v" else v }
            noteRow += listOf(if (notes.isEmpty()) JSONObject() else str(notes.joinToString("\n")), JSONObject())
        }
        rows.put(row(header)); rows.put(row(dateRow)); rows.put(row(noteRow))
        students.forEachIndexed { i, s ->
            val cells = mutableListOf(num(i + 1), str(s.name))
            for (std in standards) {
                val sc = byKey[s.id to std]
                cells += if (sc != null && sc.tp > 0) num(sc.tp) else JSONObject()
                cells += if (sc != null && sc.note.isNotBlank()) str(sc.note) else JSONObject()
            }
            rows.put(row(cells))
        }
        requests.put(JSONObject().put("updateCells", JSONObject()
            .put("start", JSONObject().put("sheetId", gid).put("rowIndex", 0).put("columnIndex", 0))
            .put("rows", rows)
            .put("fields", "userEnteredValue")))

        // Show everything, then hide the date / class-note rows and student-note columns if wanted.
        requests.put(dimension(gid, "COLUMNS", 0, maxOf(cols, 6), hidden = false))
        requests.put(dimension(gid, "ROWS", 1, HEADER_ROWS, hidden = hide))
        if (hide) for (k in standards.indices) requests.put(dimension(gid, "COLUMNS", 2 + k * 2 + 1, 2 + k * 2 + 2, hidden = true))

        if (isNew) formatNewTab(requests, gid)
    }

    private fun dimension(gid: Int, dim: String, start: Int, end: Int, hidden: Boolean) =
        JSONObject().put("updateDimensionProperties", JSONObject()
            .put("range", JSONObject().put("sheetId", gid).put("dimension", dim).put("startIndex", start).put("endIndex", end))
            .put("properties", JSONObject().put("hiddenByUser", hidden))
            .put("fields", "hiddenByUser"))

    /** One-time look for a new class tab: bold header, wide Name column, TP colours. */
    private fun formatNewTab(requests: JSONArray, gid: Int) {
        requests.put(JSONObject().put("repeatCell", JSONObject()
            .put("range", JSONObject().put("sheetId", gid).put("startRowIndex", 0).put("endRowIndex", 1))
            .put("cell", JSONObject().put("userEnteredFormat", JSONObject()
                .put("backgroundColor", color(0x3D5AFE))
                .put("horizontalAlignment", "CENTER")
                .put("textFormat", JSONObject().put("bold", true).put("foregroundColor", color(0xFFFFFF)))))
            .put("fields", "userEnteredFormat(backgroundColor,horizontalAlignment,textFormat)")))
        requests.put(JSONObject().put("repeatCell", JSONObject()
            .put("range", JSONObject().put("sheetId", gid).put("startRowIndex", 1).put("endRowIndex", HEADER_ROWS))
            .put("cell", JSONObject().put("userEnteredFormat", JSONObject()
                .put("backgroundColor", color(0xE8EAFF))
                .put("wrapStrategy", "WRAP")
                .put("textFormat", JSONObject().put("italic", true))))
            .put("fields", "userEnteredFormat(backgroundColor,wrapStrategy,textFormat)")))
        requests.put(JSONObject().put("repeatCell", JSONObject()
            .put("range", JSONObject().put("sheetId", gid).put("startRowIndex", HEADER_ROWS).put("startColumnIndex", 2))
            .put("cell", JSONObject().put("userEnteredFormat", JSONObject().put("horizontalAlignment", "CENTER")))
            .put("fields", "userEnteredFormat.horizontalAlignment")))
        requests.put(JSONObject().put("updateDimensionProperties", JSONObject()
            .put("range", JSONObject().put("sheetId", gid).put("dimension", "COLUMNS").put("startIndex", 1).put("endIndex", 2))
            .put("properties", JSONObject().put("pixelSize", 220))
            .put("fields", "pixelSize")))
        tpColors.forEachIndexed { i, c ->
            requests.put(JSONObject().put("addConditionalFormatRule", JSONObject()
                .put("index", i)
                .put("rule", JSONObject()
                    .put("ranges", JSONArray().put(JSONObject().put("sheetId", gid).put("startRowIndex", HEADER_ROWS).put("startColumnIndex", 2)))
                    .put("booleanRule", JSONObject()
                        .put("condition", JSONObject().put("type", "NUMBER_EQ")
                            .put("values", JSONArray().put(JSONObject().put("userEnteredValue", "${i + 1}"))))
                        .put("format", JSONObject().put("backgroundColor", color(c)))))))
        }
    }

    private fun writeHistory(
        requests: JSONArray, classes: List<SchoolClass>,
        students: Map<Long, List<Student>>, scores: Map<Long, List<Score>>, isNew: Boolean,
    ) {
        data class Line(val date: String, val year: String, val cls: String, val std: String, val no: Int, val name: String, val tp: Int, val note: String)
        val lines = ArrayList<Line>()
        for (c in classes) {
            val list = students[c.id].orEmpty()
            val pos = list.withIndex().associate { it.value.id to (it.index + 1) }
            val names = list.associate { it.id to it.name }
            for (s in scores[c.id].orEmpty()) {
                if (s.tp <= 0) continue
                lines += Line(s.date, c.yearName, c.name, s.standard, pos[s.studentId] ?: 0, names[s.studentId] ?: "?", s.tp, s.note)
            }
        }
        lines.sortWith(
            compareByDescending<Line> { it.date }.thenBy { it.year.lowercase() }.thenBy { it.cls.lowercase() }
                .thenBy(Standards.comparator) { it.std }.thenBy { it.no }
        )
        writeSimpleTab(requests, HISTORY_GID,
            listOf("Date", "Year", "Class", "Learning standard", "No", "Name", "TP", "Student note"),
            lines.map { l -> listOf(str(l.date), str(l.year), str(l.cls), str(l.std), num(l.no), str(l.name), num(l.tp),
                if (l.note.isBlank()) JSONObject() else str(l.note)) },
            isNew)
    }
}

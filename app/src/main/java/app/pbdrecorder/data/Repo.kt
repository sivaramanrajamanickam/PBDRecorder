package app.pbdrecorder.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

private class Db(context: Context) : SQLiteOpenHelper(context, "pbd.db", null, 1) {
    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE years(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                created INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE classes(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                year_id INTEGER NOT NULL REFERENCES years(id) ON DELETE CASCADE,
                name TEXT NOT NULL,
                sheet_gid INTEGER,
                dirty INTEGER NOT NULL DEFAULT 1,
                created INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE students(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                class_id INTEGER NOT NULL REFERENCES classes(id) ON DELETE CASCADE,
                name TEXT NOT NULL,
                position INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE scores(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                student_id INTEGER NOT NULL REFERENCES students(id) ON DELETE CASCADE,
                class_id INTEGER NOT NULL REFERENCES classes(id) ON DELETE CASCADE,
                standard TEXT NOT NULL,
                tp INTEGER NOT NULL,
                date TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                updated INTEGER NOT NULL,
                UNIQUE(student_id, standard))"""
        )
        db.execSQL("CREATE INDEX scores_class ON scores(class_id)")
        db.execSQL("CREATE INDEX students_class ON students(class_id)")
        db.execSQL("CREATE INDEX classes_year ON classes(year_id)")
        // Whole-class note for one learning standard filled on one day (a "session").
        db.execSQL(
            """CREATE TABLE class_notes(
                class_id INTEGER NOT NULL REFERENCES classes(id) ON DELETE CASCADE,
                standard TEXT NOT NULL,
                date TEXT NOT NULL,
                note TEXT NOT NULL,
                PRIMARY KEY(class_id, standard, date))"""
        )
        // Sheet tabs of deleted classes, removed from Google Sheets on the next sync.
        db.execSQL("CREATE TABLE deleted_tabs(gid INTEGER PRIMARY KEY)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
}

/**
 * All app data lives here, on the phone. Google Sheets is a mirror that
 * SyncManager rewrites from this data, so the app works fully offline.
 */
class Repo(context: Context) {
    private val db = Db(context).writableDatabase

    private val _version = MutableStateFlow(0)
    /** Bumps on every change; screens re-query when it changes. */
    val version: StateFlow<Int> = _version

    /** Called after any change to a class's data (used to trigger auto sync). */
    var onClassChanged: (() -> Unit)? = null

    private fun changed(syncNeeded: Boolean = true) {
        _version.value++
        if (syncNeeded) onClassChanged?.invoke()
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private inline fun <T> Cursor.mapAll(fn: (Cursor) -> T): List<T> = use {
        val out = ArrayList<T>(count)
        while (moveToNext()) out.add(fn(this))
        out
    }

    private fun markDirty(classId: Long) {
        db.execSQL("UPDATE classes SET dirty=1 WHERE id=?", arrayOf(classId))
    }

    // ---------- Years ----------

    suspend fun years(): List<Year> = io {
        db.rawQuery(
            """SELECT y.id, y.name,
                (SELECT COUNT(*) FROM classes c WHERE c.year_id=y.id),
                (SELECT COUNT(*) FROM students s JOIN classes c ON s.class_id=c.id WHERE c.year_id=y.id)
               FROM years y ORDER BY y.name COLLATE NOCASE""", null
        ).mapAll { Year(it.getLong(0), it.getString(1), it.getInt(2), it.getInt(3)) }
    }

    suspend fun addYear(name: String): Long = io {
        db.insert("years", null, ContentValues().apply {
            put("name", name.trim()); put("created", System.currentTimeMillis())
        })
    }.also { changed(false) }

    suspend fun renameYear(id: Long, name: String) {
        io {
            db.execSQL("UPDATE years SET name=? WHERE id=?", arrayOf(name.trim(), id))
            db.execSQL("UPDATE classes SET dirty=1 WHERE year_id=?", arrayOf(id))
        }
        changed()
    }

    suspend fun deleteYear(id: Long) {
        io {
            db.beginTransaction()
            try {
                db.execSQL("INSERT OR IGNORE INTO deleted_tabs(gid) SELECT sheet_gid FROM classes WHERE year_id=? AND sheet_gid IS NOT NULL", arrayOf(id))
                db.execSQL("DELETE FROM years WHERE id=?", arrayOf(id))
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
        changed()
    }

    // ---------- Classes ----------

    private val classSelect = """SELECT c.id, c.year_id, y.name, c.name,
            (SELECT COUNT(*) FROM students s WHERE s.class_id=c.id), c.sheet_gid, c.dirty
           FROM classes c JOIN years y ON c.year_id=y.id"""

    private fun Cursor.toClass() = SchoolClass(
        getLong(0), getLong(1), getString(2), getString(3), getInt(4),
        if (isNull(5)) null else getInt(5), getInt(6) != 0,
    )

    suspend fun classes(yearId: Long): List<SchoolClass> = io {
        db.rawQuery("$classSelect WHERE c.year_id=? ORDER BY c.name COLLATE NOCASE", arrayOf(yearId.toString()))
            .mapAll { it.toClass() }
    }

    suspend fun allClasses(): List<SchoolClass> = io {
        db.rawQuery("$classSelect ORDER BY y.name COLLATE NOCASE, c.name COLLATE NOCASE", null).mapAll { it.toClass() }
    }

    suspend fun getClass(id: Long): SchoolClass? = io {
        db.rawQuery("$classSelect WHERE c.id=?", arrayOf(id.toString())).mapAll { it.toClass() }.firstOrNull()
    }

    suspend fun getYear(id: Long): Year? = years().firstOrNull { it.id == id }

    suspend fun addClass(yearId: Long, name: String): Long = io {
        db.insert("classes", null, ContentValues().apply {
            put("year_id", yearId); put("name", name.trim()); put("created", System.currentTimeMillis())
        })
    }.also { changed() }

    suspend fun renameClass(id: Long, name: String) {
        io { db.execSQL("UPDATE classes SET name=?, dirty=1 WHERE id=?", arrayOf(name.trim(), id)) }
        changed()
    }

    suspend fun deleteClass(id: Long) {
        io {
            db.beginTransaction()
            try {
                db.execSQL("INSERT OR IGNORE INTO deleted_tabs(gid) SELECT sheet_gid FROM classes WHERE id=? AND sheet_gid IS NOT NULL", arrayOf(id))
                db.execSQL("DELETE FROM classes WHERE id=?", arrayOf(id))
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
        changed()
    }

    // ---------- Students ----------

    suspend fun students(classId: Long): List<Student> = io {
        db.rawQuery(
            "SELECT id, class_id, name, position FROM students WHERE class_id=? ORDER BY position, id",
            arrayOf(classId.toString())
        ).mapAll { Student(it.getLong(0), it.getLong(1), it.getString(2), it.getInt(3)) }
    }

    /** Adds names to the end of the list. Returns how many were added. */
    suspend fun addStudents(classId: Long, names: List<String>): Int {
        val clean = names.map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return 0
        io {
            db.beginTransaction()
            try {
                var pos = db.rawQuery("SELECT COALESCE(MAX(position),0) FROM students WHERE class_id=?", arrayOf(classId.toString()))
                    .use { it.moveToFirst(); it.getInt(0) }
                for (n in clean) {
                    db.insert("students", null, ContentValues().apply {
                        put("class_id", classId); put("name", n); put("position", ++pos)
                    })
                }
                markDirty(classId)
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
        changed()
        return clean.size
    }

    suspend fun renameStudent(student: Student, name: String) {
        io {
            db.execSQL("UPDATE students SET name=? WHERE id=?", arrayOf(name.trim(), student.id))
            markDirty(student.classId)
        }
        changed()
    }

    /** Snapshot that lets a deleted student (and their scores) be restored with Undo. */
    data class DeletedStudent(val student: Student, val scores: List<Score>)

    suspend fun deleteStudent(student: Student): DeletedStudent {
        val snap = DeletedStudent(student, scores(student.classId).filter { it.studentId == student.id })
        io {
            db.execSQL("DELETE FROM students WHERE id=?", arrayOf(student.id))
            markDirty(student.classId)
        }
        changed()
        return snap
    }

    suspend fun restoreStudent(d: DeletedStudent) {
        io {
            db.beginTransaction()
            try {
                db.insert("students", null, ContentValues().apply {
                    put("id", d.student.id); put("class_id", d.student.classId)
                    put("name", d.student.name); put("position", d.student.position)
                })
                for (s in d.scores) db.insert("scores", null, s.toValues())
                markDirty(d.student.classId)
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
        changed()
    }

    suspend fun deleteAllStudents(classId: Long) {
        io {
            db.execSQL("DELETE FROM students WHERE class_id=?", arrayOf(classId))
            markDirty(classId)
        }
        changed()
    }

    suspend fun sortStudentsAZ(classId: Long) {
        val list = students(classId).sortedBy { it.name.lowercase() }
        io {
            db.beginTransaction()
            try {
                list.forEachIndexed { i, s -> db.execSQL("UPDATE students SET position=? WHERE id=?", arrayOf(i + 1, s.id)) }
                markDirty(classId)
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
        changed()
    }

    // ---------- Scores ----------

    private fun Score.toValues() = ContentValues().apply {
        put("id", id); put("student_id", studentId); put("class_id", classId); put("standard", standard)
        put("tp", tp); put("date", date); put("note", note); put("updated", updatedAt)
    }

    suspend fun scores(classId: Long): List<Score> = io {
        db.rawQuery(
            "SELECT id, student_id, class_id, standard, tp, date, note, updated FROM scores WHERE class_id=?",
            arrayOf(classId.toString())
        ).mapAll {
            Score(it.getLong(0), it.getLong(1), it.getLong(2), it.getString(3), it.getInt(4), it.getString(5), it.getString(6), it.getLong(7))
        }
    }

    suspend fun standards(classId: Long): List<String> = io {
        db.rawQuery("SELECT DISTINCT standard FROM scores WHERE class_id=?", arrayOf(classId.toString()))
            .mapAll { it.getString(0) }
    }.sortedWith(Standards.comparator)

    /** Sets (or clears, when tp is null) a student's TP for a standard. The date is when it was filled. */
    suspend fun setScore(studentId: Long, classId: Long, standard: String, tp: Int?, date: String) {
        io {
            if (tp == null) {
                // Keep the row if it still holds a note; otherwise remove it.
                db.execSQL("UPDATE scores SET tp=0, updated=? WHERE student_id=? AND standard=?", arrayOf(System.currentTimeMillis(), studentId, standard))
                db.execSQL("DELETE FROM scores WHERE student_id=? AND standard=? AND tp=0 AND note=''", arrayOf(studentId, standard))
            } else {
                val now = System.currentTimeMillis()
                val updated = db.compileStatement("UPDATE scores SET tp=?, date=?, updated=? WHERE student_id=? AND standard=?").run {
                    bindLong(1, tp.toLong()); bindString(2, date); bindLong(3, now); bindLong(4, studentId); bindString(5, standard)
                    executeUpdateDelete()
                }
                if (updated == 0) {
                    db.insert("scores", null, ContentValues().apply {
                        put("student_id", studentId); put("class_id", classId); put("standard", standard)
                        put("tp", tp); put("date", date); put("note", ""); put("updated", now)
                    })
                }
            }
            markDirty(classId)
        }
        changed()
    }

    suspend fun setNote(studentId: Long, classId: Long, standard: String, note: String, date: String) {
        io {
            val now = System.currentTimeMillis()
            val updated = db.compileStatement("UPDATE scores SET note=?, updated=? WHERE student_id=? AND standard=?").run {
                bindString(1, note.trim()); bindLong(2, now); bindLong(3, studentId); bindString(4, standard)
                executeUpdateDelete()
            }
            if (updated == 0 && note.isNotBlank()) {
                db.insert("scores", null, ContentValues().apply {
                    put("student_id", studentId); put("class_id", classId); put("standard", standard)
                    put("tp", 0); put("date", date); put("note", note.trim()); put("updated", now)
                })
            }
            db.execSQL("DELETE FROM scores WHERE student_id=? AND standard=? AND tp=0 AND note=''", arrayOf(studentId, standard))
            markDirty(classId)
        }
        changed()
    }

    /** Fills the same TP for every student who has no score yet for this standard. */
    suspend fun fillEmpty(classId: Long, standard: String, tp: Int, date: String): Int {
        val have = scores(classId).filter { it.standard == standard && it.tp > 0 }.map { it.studentId }.toSet()
        val todo = students(classId).filter { it.id !in have }
        for (s in todo) setScoreNoNotify(s.id, classId, standard, tp, date)
        changed()
        return todo.size
    }

    private suspend fun setScoreNoNotify(studentId: Long, classId: Long, standard: String, tp: Int, date: String) = io {
        val now = System.currentTimeMillis()
        val updated = db.compileStatement("UPDATE scores SET tp=?, date=?, updated=? WHERE student_id=? AND standard=?").run {
            bindLong(1, tp.toLong()); bindString(2, date); bindLong(3, now); bindLong(4, studentId); bindString(5, standard)
            executeUpdateDelete()
        }
        if (updated == 0) {
            db.insert("scores", null, ContentValues().apply {
                put("student_id", studentId); put("class_id", classId); put("standard", standard)
                put("tp", tp); put("date", date); put("note", ""); put("updated", now)
            })
        }
        markDirty(classId)
    }

    suspend fun renameStandard(classId: Long, from: String, to: String) {
        io {
            db.beginTransaction()
            try {
                // If a student already has the target standard, keep the newer one.
                db.execSQL(
                    """DELETE FROM scores WHERE class_id=? AND standard=? AND student_id IN
                       (SELECT student_id FROM scores WHERE class_id=? AND standard=?)""",
                    arrayOf(classId, to, classId, from)
                )
                db.execSQL("UPDATE scores SET standard=? WHERE class_id=? AND standard=?", arrayOf(to, classId, from))
                db.execSQL("UPDATE OR REPLACE class_notes SET standard=? WHERE class_id=? AND standard=?", arrayOf(to, classId, from))
                markDirty(classId)
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
        changed()
    }

    suspend fun deleteStandard(classId: Long, standard: String) {
        io {
            db.execSQL("DELETE FROM scores WHERE class_id=? AND standard=?", arrayOf(classId, standard))
            db.execSQL("DELETE FROM class_notes WHERE class_id=? AND standard=?", arrayOf(classId, standard))
            markDirty(classId)
        }
        changed()
    }

    // ---------- Class notes (one per class + standard + date) ----------

    /** Map of (standard, date) -> note for a class. */
    suspend fun classNotes(classId: Long): Map<Pair<String, String>, String> = io {
        db.rawQuery("SELECT standard, date, note FROM class_notes WHERE class_id=?", arrayOf(classId.toString()))
            .mapAll { (it.getString(0) to it.getString(1)) to it.getString(2) }.toMap()
    }

    suspend fun setClassNote(classId: Long, standard: String, date: String, note: String) {
        io {
            if (note.isBlank()) {
                db.execSQL("DELETE FROM class_notes WHERE class_id=? AND standard=? AND date=?", arrayOf(classId, standard, date))
            } else {
                db.execSQL("INSERT OR REPLACE INTO class_notes(class_id, standard, date, note) VALUES(?,?,?,?)",
                    arrayOf(classId, standard, date, note.trim()))
            }
            markDirty(classId)
        }
        changed()
    }

    /** Sessions: a class's scores grouped by the day they were filled and the learning standard. */
    suspend fun history(classId: Long): List<HistoryGroup> {
        val list = scores(classId).filter { it.tp > 0 }
        val notes = classNotes(classId)
        val keys = list.map { it.date to it.standard }.toSet() + notes.keys.map { it.second to it.first }
        val grouped = list.groupBy { it.date to it.standard }
        return keys.map { key ->
            val rows = grouped[key].orEmpty()
            val per = IntArray(7)
            rows.forEach { per[it.tp.coerceIn(1, 6)]++ }
            HistoryGroup(key.first, key.second, rows.size, if (rows.isEmpty()) 0.0 else rows.map { it.tp }.average(), per,
                notes[key.second to key.first].orEmpty())
        }.sortedWith(compareByDescending<HistoryGroup> { it.date }.thenBy(Standards.comparator) { it.standard })
    }

    // ---------- Sync bookkeeping ----------

    suspend fun setSheetGid(classId: Long, gid: Int?) = io {
        db.execSQL("UPDATE classes SET sheet_gid=? WHERE id=?", arrayOf(gid, classId))
    }

    suspend fun markClean(classId: Long) {
        io { db.execSQL("UPDATE classes SET dirty=0 WHERE id=?", arrayOf(classId)) }
        changed(false)
    }

    suspend fun markAllDirty() {
        io { db.execSQL("UPDATE classes SET dirty=1") }
        changed(false)
    }

    /** Forget every sheet tab id (used when a new spreadsheet is created). */
    suspend fun resetSheetLinks() {
        io {
            db.execSQL("UPDATE classes SET sheet_gid=NULL, dirty=1")
            db.execSQL("DELETE FROM deleted_tabs")
        }
        changed(false)
    }

    suspend fun deletedTabs(): List<Int> = io {
        db.rawQuery("SELECT gid FROM deleted_tabs", null).mapAll { it.getInt(0) }
    }

    suspend fun clearDeletedTab(gid: Int) = io {
        db.execSQL("DELETE FROM deleted_tabs WHERE gid=?", arrayOf(gid))
    }

    suspend fun hasPendingChanges(): Boolean = io {
        db.rawQuery("SELECT (SELECT COUNT(*) FROM classes WHERE dirty=1) + (SELECT COUNT(*) FROM deleted_tabs)", null)
            .use { it.moveToFirst(); it.getInt(0) > 0 }
    }
}

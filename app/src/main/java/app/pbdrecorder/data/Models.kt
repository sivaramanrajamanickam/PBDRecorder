package app.pbdrecorder.data

data class Year(val id: Long, val name: String, val classCount: Int, val studentCount: Int)

data class SchoolClass(
    val id: Long,
    val yearId: Long,
    val yearName: String,
    val name: String,
    val studentCount: Int,
    val sheetGid: Int?,
    val dirty: Boolean,
)

data class Student(val id: Long, val classId: Long, val name: String, val position: Int)

/**
 * One TP score of one student for one learning standard. tp = 0 means "no score yet" (note only).
 * date = the day the class filled this standard (the session date chosen on the Record screen).
 * note = this student's own note.
 */
data class Score(
    val id: Long,
    val studentId: Long,
    val classId: Long,
    val standard: String,
    val tp: Int,
    val date: String, // yyyy-MM-dd
    val note: String,
    val updatedAt: Long,
)

/** One "session": the day you filled a learning standard for a class. */
data class HistoryGroup(
    val date: String,
    val standard: String,
    val count: Int,
    val average: Double,
    val perTp: IntArray, // index 1..6
    val classNote: String,
)

object Standards {
    private val valid = Regex("^\\d+(\\.\\d+)*[a-zA-Z]?$")

    /** Cleans what the user typed: "1 .1. 2" -> "1.1.2", commas become dots. */
    fun clean(input: String): String =
        input.trim().replace(',', '.').replace(" ", "").trim('.')

    fun isValid(s: String) = valid.matches(s)

    /** Natural order: 1.2 < 1.10 < 2.1 */
    val comparator = Comparator<String> { a, b ->
        val pa = a.split('.')
        val pb = b.split('.')
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrNull(i) ?: return@Comparator -1
            val y = pb.getOrNull(i) ?: return@Comparator 1
            val nx = x.takeWhile { it.isDigit() }.toIntOrNull()
            val ny = y.takeWhile { it.isDigit() }.toIntOrNull()
            val c = if (nx != null && ny != null && nx != ny) nx.compareTo(ny) else x.compareTo(y)
            if (c != 0) return@Comparator c
        }
        0
    }
}

package app.pbdrecorder

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves every uncaught crash to a text file (with device info) so it can be
 * read, copied or shared from the app on the next launch.
 */
object CrashReporter {
    private const val DIR = "crashes"
    private const val PENDING = "crash_pending"
    private const val MAX_FILES = 20

    data class Report(val file: File, val time: Long, val title: String) {
        fun text(): String = runCatching { file.readText() }.getOrDefault("(unreadable)")
    }

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Also used to log non-fatal errors (e.g. sync failures) when useful. */
    fun write(context: Context, thread: Thread?, error: Throwable, fatal: Boolean = true): File {
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val now = Date()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(now)
        val sw = StringWriter()
        error.printStackTrace(PrintWriter(sw))
        val text = buildString {
            appendLine(if (fatal) "PBD Recorder crash report" else "PBD Recorder error report")
            appendLine("Time: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(now))
            appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Thread: ${thread?.name ?: "-"}")
            val rt = Runtime.getRuntime()
            appendLine("Memory: used ${(rt.totalMemory() - rt.freeMemory()) / 1048576} MB of max ${rt.maxMemory() / 1048576} MB")
            appendLine()
            append(sw.toString())
        }
        val file = File(dir, "${if (fatal) "crash" else "error"}-$stamp.txt")
        file.writeText(text)
        if (fatal) {
            context.getSharedPreferences(PENDING, Context.MODE_PRIVATE).edit()
                .putString("file", file.name).commit()
        }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MAX_FILES)?.forEach { it.delete() }
        return file
    }

    fun list(context: Context): List<Report> {
        val dir = File(context.filesDir, DIR)
        return dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.map { f ->
            // The 8 header lines are followed by the exception's first line.
            val firstError = runCatching {
                f.useLines { lines -> lines.drop(8).firstOrNull { it.isNotBlank() } }
            }.getOrNull()
            Report(f, f.lastModified(), firstError?.take(120) ?: f.name)
        }
    }

    /** The crash from the last session that the user hasn't seen yet. */
    fun takePending(context: Context): Report? {
        val prefs = context.getSharedPreferences(PENDING, Context.MODE_PRIVATE)
        val name = prefs.getString("file", null) ?: return null
        prefs.edit().remove("file").apply()
        val f = File(File(context.filesDir, DIR), name)
        return if (f.exists()) list(context).firstOrNull { it.file == f } else null
    }

    fun clear(context: Context) {
        File(context.filesDir, DIR).listFiles()?.forEach { it.delete() }
    }
}

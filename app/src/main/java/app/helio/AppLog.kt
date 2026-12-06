package app.helio

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.*

/** Pure helpers, unit tested. */
object LogFormat {
    fun line(ts: Long, tag: String, msg: String, t: Throwable? = null): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ts))
        val sb = StringBuilder("$time [$tag] $msg")
        if (t != null) { val w = StringWriter(); t.printStackTrace(PrintWriter(w)); sb.append('\n').append(w.toString().trimEnd()) }
        return sb.toString()
    }
    /** Appends and keeps only the newest [max] characters, cutting at a line boundary. */
    fun append(existing: String, line: String, max: Int): String {
        val all = if (existing.isEmpty()) line + "\n" else existing + line + "\n"
        if (all.length <= max) return all
        val cut = all.substring(all.length - max)
        val nl = cut.indexOf('\n')
        return if (nl >= 0) cut.substring(nl + 1) else cut
    }
}

/**
 * Local error log only: a file in app storage. Nothing is uploaded; the user can view, share (by choice) or clear it.
 */
object AppLog {
    private const val MAX = 200_000
    private var file: File? = null
    private val lock = Any()

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "aeon.log")
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, e ->
            write("crash", "Uncaught exception on ${th.name}", e)
            prev?.uncaughtException(th, e)
        }
        write("app", "Started")
    }

    fun e(tag: String, msg: String, t: Throwable? = null) = write(tag, msg, t)
    fun i(tag: String, msg: String) = write(tag, msg, null)

    private fun write(tag: String, msg: String, t: Throwable?) {
        val f = file ?: return
        synchronized(lock) {
            runCatching {
                val old = if (f.exists()) f.readText() else ""
                f.writeText(LogFormat.append(old, LogFormat.line(System.currentTimeMillis(), tag, msg, t), MAX))
            }
        }
    }

    fun read(): String = synchronized(lock) { file?.takeIf { it.exists() }?.readText().orEmpty() }
    fun clear() = synchronized(lock) { file?.writeText("") }
}

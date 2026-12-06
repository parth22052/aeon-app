package app.helio

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/** Pure helpers, unit tested. */
object LogFormat {
    fun line(ts: Long, tag: String, msg: String, t: Throwable? = null): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ts))
        val sb = StringBuilder("$time [$tag] ${scrub(msg)}")
        var cur = t; var depth = 0
        while (cur != null && depth < 4) {
            sb.append('\n').append(if (depth == 0) "" else "Caused by: ").append(cur.javaClass.name)
            cur.message?.let { sb.append(": ").append(scrub(it)) }
            cur.stackTrace.take(25).forEach { sb.append("\n\tat ").append(it) }
            cur = cur.cause; depth++
        }
        return sb.toString()
    }
    /** Removes anything that could be a health value or an identifier: emails, long tokens, and every digit run. */
    fun scrub(s: String): String = s
        .replace(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+"), "<email>")
        .replace(Regex("[A-Za-z0-9_\\-]{24,}"), "<token>")
        .replace(Regex("[0-9]+(\\.[0-9]+)?"), "#")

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
        write("app", "Started", null)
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

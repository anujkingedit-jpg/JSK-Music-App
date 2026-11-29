package app.jskmusic.data

import android.content.Context
import android.os.Build
import android.util.Log
import app.jskmusic.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records uncaught exceptions to a file in app storage.
 *
 * Rationale: if the app ever dies on a device we cannot see, the user needs a way
 * to hand us the actual stack trace instead of "it crashed". Settings shows this
 * log and offers one-tap copy/share. Nothing ever leaves the device on its own —
 * no analytics, no network calls.
 */
object CrashLog {

    private const val TAG = "CrashLog"
    private const val FILE_NAME = "crash_log.txt"
    private const val MAX_CHARS = 60_000

    private lateinit var appContext: Context
    private var installed = false

    fun install(context: Context) {
        appContext = context.applicationContext
        if (installed) return
        installed = true

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { record(throwable, thread) }
                .onFailure { Log.w(TAG, "Could not record crash", it) }
            // Let the platform do its normal thing (system dialog, process death).
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun file(): File = File(appContext.filesDir, FILE_NAME)

    private fun record(throwable: Throwable, thread: Thread) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val body = StringWriter().apply {
            PrintWriter(this).use { writer ->
                writer.println("=== $stamp · ${thread.name} ===")
                writer.println("App ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
                throwable.printStackTrace(writer)
            }
        }.toString()

        // A crash inside a frame callback repeats on every frame; writing each
        // copy buries the useful information. Collapse identical traces into one
        // entry with a repeat counter.
        val signature = throwableSignature(throwable)
        val existing = read()

        val marker = "#sig:$signature hits="
        if (existing.contains("\n$marker")) {
            val hits = existing.substringAfter("\n$marker")
                .substringBefore("\n")
                .toIntOrNull() ?: 1
            val updated = existing.replaceFirst("$marker$hits", "$marker${hits + 1}")
            runCatching { file().writeText(updated) }
            return
        }

        val entry = body + "\n$marker" + "1\n"
        val merged = (entry + existing).take(MAX_CHARS)
        runCatching { file().writeText(merged) }
    }

    /** Stable identity for a failure: type + the first few stack frames. */
    private fun throwableSignature(throwable: Throwable): String =
        buildString {
            append(throwable::class.java.name)
            throwable.stackTrace.take(4).forEach { frame ->
                append('|').append(frame.className).append('.').append(frame.methodName)
            }
            append('|').append(throwable.message ?: "")
        }.hashCode().toUInt().toString(16)

    /** Most recent crash first, or an empty string when there has never been one. */
    fun read(): String = runCatching {
        if (file().exists()) file().readText() else ""
    }.getOrDefault("")

    fun hasCrash(): Boolean = runCatching { file().exists() && file().length() > 0 }.getOrDefault(false)

    fun clear() {
        runCatching { file().delete() }
    }

    /** Device + build summary, useful in a bug report even with no crash captured. */
    fun diagnostics(context: Context): String = buildString {
        appendLine("JSK Music ${BuildConfig.VERSION_NAME}")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
        appendLine("API base: ${BuildConfig.API_BASE}")
        val cache = File(context.filesDir, "audio_cache")
        val files = cache.listFiles().orEmpty()
        appendLine("Cached tracks: ${files.size} (${files.sumOf { it.length() } / 1024 / 1024} MB)")
    }
}

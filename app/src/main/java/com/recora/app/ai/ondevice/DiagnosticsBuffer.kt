package com.recora.app.ai.ondevice

import android.content.Context
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistent in-app error log. Release builds strip android.util.Log calls,
 * so logcat is empty exactly when the user most needs a stack trace; this
 * buffer survives into every build and feeds the Support diagnostic report.
 *
 * Writes are appends to files/diagnostics.log, trimmed to the most recent
 * [MAX_BYTES] so the file cannot grow unbounded.
 */
@Singleton
class DiagnosticsBuffer @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "DiagnosticsBuffer"
        private const val FILE_NAME = "diagnostics.log"
        private const val MAX_BYTES = 256 * 1024
        private const val KEEP_AFTER_TRIM = 128 * 1024
        private const val MAX_STACK_LINES = 20

        /** Absolute paths such as /data/user/0/com.recora.app/files/... */
        private val PATH_PATTERN = Regex("""(/[A-Za-z0-9._@%+\-]+){2,}""")

        /** File names with a known extension, for example IMG_2026.jpg */
        private val FILE_PATTERN = Regex(
            """\S+\.(?:jpe?g|png|webp|gif|heic|heif|pdf|mp3|m4a|wav|amr|ogg|mp4|mov|litertlm|task|zip|json|db|sqlite)\b""",
            RegexOption.IGNORE_CASE
        )

        /**
         * Removes file paths and file names from diagnostic text. A support
         * report may carry the device and the error, never the user's files.
         */
        fun sanitize(text: String): String = text
            .replace(PATH_PATTERN, "[path]")
            .replace(FILE_PATTERN, "[file]")
    }

    private val file: File get() = File(context.filesDir, FILE_NAME)
    private val lock = Any()
    private val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    fun log(tag: String, message: String, throwable: Throwable? = null) {
        val stamp = format.format(Date())
        val sb = StringBuilder()
        sb.append(stamp).append(" E/").append(tag).append(": ").append(sanitize(message).replace('\n', ' '))
        sb.append('\n')
        throwable?.let { t ->
            sb.append(stamp).append(" E/").append(tag).append(": cause ")
                .append(t.javaClass.simpleName).append(": ")
                .append(sanitize(t.message ?: "").replace('\n', ' ')).append('\n')
            t.stackTrace.take(MAX_STACK_LINES).forEach { frame ->
                sb.append("    at ").append(sanitize(frame.toString())).append('\n')
            }
        }
        synchronized(lock) {
            try {
                file.appendText(sb.toString())
                if (file.length() > MAX_BYTES) trim()
            } catch (e: Exception) {
                // Diagnostics must never crash the app it is diagnosing.
                Log.w(TAG, "diagnostics write failed: ${e.message}")
            }
        }
    }

    private fun trim() {
        try {
            val text = file.readText()
            val cut = (text.length - KEEP_AFTER_TRIM).coerceAtLeast(0)
            val start = text.indexOf('\n', cut).let { if (it < 0) cut else it + 1 }
            file.writeText(text.substring(start))
        } catch (e: Exception) {
            Log.w(TAG, "diagnostics trim failed: ${e.message}")
        }
    }

    fun snapshot(): String = try {
        if (file.exists()) sanitize(file.readText()) else "No diagnostics recorded yet."
    } catch (e: Exception) {
        "Diagnostics unreadable: ${e.message}"
    }

    fun deviceSection(appVersion: String): String = buildString {
        appendLine("== Device ==")
        append("app: Recora ").appendLine(appVersion)
        append("device: ").append(Build.MANUFACTURER).append(' ').appendLine(Build.MODEL)
        append("android: ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).appendLine(")")
        append("abi: ").appendLine(Build.SUPPORTED_ABIS.joinToString(","))
        append("debuggable: ").appendLine((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
    }
}

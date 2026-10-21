package com.recora.app.ai.ondevice

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * On-phone crash capture. An uncaught exception kills the app before any
 * in-process code can run, so the handler writes the full crash report to
 * app storage as the process dies; on the next launch (or whenever the
 * user opens it) the Support button bundles these files into the shared
 * diagnostic report. No network, no external dependency: reports stay on
 * the phone until the user chooses to share them.
 */
@Singleton
class CrashReporter @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val DIR_NAME = "crash-reports"
        private const val MAX_REPORTS = 10
    }

    private val dir: File get() = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { write(thread, throwable) }
            // Chain to the system handler so Android still shows the
            // crash dialog and the process dies cleanly.
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun write(thread: Thread, throwable: Throwable) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(dir, "crash-$stamp.txt")
        val sb = StringBuilder()
        sb.appendLine("Recora crash report $stamp")
        sb.appendLine("thread: ${thread.name}")
        sb.appendLine("version: ${com.recora.app.BuildConfig.VERSION_NAME} (${com.recora.app.BuildConfig.VERSION_CODE})")
        sb.appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine()
        // The full causal chain, not just the top exception.
        var t: Throwable? = throwable
        while (t != null) {
            sb.appendLine("${t.javaClass.name}: ${t.message}")
            t.stackTrace.forEach { sb.appendLine("    at $it") }
            t = t.cause
            if (t != null) sb.appendLine("caused by:")
        }
        file.writeText(sb.toString())
        trimOldReports()
    }

    private fun trimOldReports() {
        dir.listFiles()?.sortedByDescending { it.name }?.drop(MAX_REPORTS)?.forEach { it.delete() }
    }

    /** All stored crash reports, newest first, for the diagnostic bundle. */
    fun reports(): List<File> = dir.listFiles()?.sortedByDescending { it.name } ?: emptyList()
}

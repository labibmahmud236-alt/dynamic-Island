package com.island.dynamic.core.logging

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CrashLogger @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val logFile: File by lazy { File(context.filesDir, "island_diagnostics.log") }
    private val lock = Any()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun installUncaughtHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            logError("FATAL[${thread.name}]", throwable.stackTraceToString())
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun logInfo(tag: String, message: String) {
        appendLine("INFO", tag, message)
    }

    fun logError(tag: String, message: String, throwable: Throwable? = null) {
        val full = if (throwable != null) {
            "$message\n${throwable.stackTraceToString()}"
        } else {
            message
        }
        appendLine("ERROR", tag, full)
    }

    fun readLogs(): String = synchronized(lock) {
        if (!logFile.exists()) return "No local logs recorded yet."
        logFile.readText()
    }

    fun clearLogs() = synchronized(lock) {
        if (logFile.exists()) {
            logFile.writeText("")
        }
    }

    private fun appendLine(level: String, tag: String, message: String) {
        synchronized(lock) {
            try {
                // Keep log bounded below ~200 KB to avoid storage bloat
                if (logFile.exists() && logFile.length() > 200_000L) {
                    val lines = logFile.readLines().takeLast(300)
                    logFile.writeText(lines.joinToString("\n") + "\n")
                }
                val ts = synchronized(dateFormat) { dateFormat.format(Date()) }
                logFile.appendText("[$ts] [$level] [$tag] $message\n")
            } catch (_: Throwable) {
                // Never crash while logging
            }
        }
    }
}

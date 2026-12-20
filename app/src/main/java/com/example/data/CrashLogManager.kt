package com.example.data

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CrashLogManager(context: Context) {
    private val crashFile = File(context.applicationContext.filesDir, CRASH_FILE_NAME)
    private val attemptsFile = File(context.applicationContext.filesDir, ATTEMPTS_FILE_NAME)

    fun installUncaughtExceptionHandler() {
        synchronized(LOCK) {
            if (handlerInstalled) return
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    writeCrashReport(thread.name, throwable, nonFatal = false)
                }
                previous?.uncaughtException(thread, throwable)
            }
            handlerInstalled = true
        }
    }

    fun recordNonFatal(tag: String, throwable: Throwable) {
        Log.e(tag, "Captured non-fatal error", throwable)
        runCatching {
            writeCrashReport("non-fatal/$tag", throwable, nonFatal = true)
        }
    }

    fun recordDiagnosticLine(entry: String) {
        recordModelAttempt(entry)
    }

    fun recordModelAttempt(entry: String) {
        val clean = entry.trim()
        if (clean.isEmpty()) return
        Log.i("IstraqModelLog", clean)
        runCatching {
            synchronized(LOCK) {
                val timestamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                val line = "[$timestamp] $clean"
                val existingLines = if (attemptsFile.exists()) {
                    attemptsFile.readLines(Charsets.UTF_8)
                } else {
                    emptyList()
                }
                val updated = (existingLines + line).takeLast(MAX_ATTEMPT_LINES)
                attemptsFile.writeText(updated.joinToString("\n").takeLast(MAX_ATTEMPTS_CHARS), Charsets.UTF_8)
            }
        }
    }

    fun readCrashLog(): String {
        return runCatching {
            val crash = if (crashFile.exists()) crashFile.readText(Charsets.UTF_8).trim() else ""
            val attempts = if (attemptsFile.exists()) attemptsFile.readText(Charsets.UTF_8).trim() else ""
            buildString {
                if (crash.isNotEmpty()) append(crash)
                if (attempts.isNotEmpty()) {
                    if (isNotEmpty()) append("\n\n")
                    append("─── سجل محاولات النماذج ───\n")
                    append(attempts)
                }
            }.trim()
        }.getOrDefault("")
    }

    fun clearCrashLog() {
        runCatching {
            synchronized(LOCK) {
                if (crashFile.exists()) crashFile.delete()
                if (attemptsFile.exists()) attemptsFile.delete()
            }
        }
    }

    private fun writeCrashReport(source: String, throwable: Throwable, nonFatal: Boolean) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val kind = if (nonFatal) "خطأ مُلتقط ($source)" else "انهيار غير مُلتقط ($source)"
        val trace = throwable.stackTraceToString().take(MAX_CRASH_CHARS)
        val report = buildString {
            appendLine("[$timestamp] $kind")
            appendLine("${throwable::class.java.name}: ${throwable.message.orEmpty()}")
            appendLine("---")
            append(trace)
        }
        crashFile.writeText(report, Charsets.UTF_8)
    }

    companion object {
        private const val CRASH_FILE_NAME = "last_crash.txt"
        private const val ATTEMPTS_FILE_NAME = "model_attempts.txt"
        private const val MAX_CRASH_CHARS = 12_000
        private const val MAX_ATTEMPTS_CHARS = 4_000
        private const val MAX_ATTEMPT_LINES = 30
        private val LOCK = Any()

        @Volatile
        private var handlerInstalled = false
    }
}


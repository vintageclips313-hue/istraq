package com.example.data

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CrashLogManager(context: Context) {
    private val crashFile = File(context.applicationContext.filesDir, CRASH_FILE_NAME)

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

    fun readCrashLog(): String {
        return runCatching {
            if (crashFile.exists()) crashFile.readText(Charsets.UTF_8).trim() else ""
        }.getOrDefault("")
    }

    fun clearCrashLog() {
        runCatching {
            if (crashFile.exists()) crashFile.delete()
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
        private const val MAX_CRASH_CHARS = 12_000
        private val LOCK = Any()

        @Volatile
        private var handlerInstalled = false
    }
}

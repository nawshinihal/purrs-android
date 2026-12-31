package com.purrs.app.data

import android.content.Context
import com.purrs.app.BuildConfig
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Zero-dependency uncaught exception recorder backed by app-private SharedPreferences.
 * Persists the crash message + top stack frames synchronously before process termination
 * so the next app launch can display a flat minimal Crash Screen with Copy & Dismiss.
 */
object CrashRecorder {
    private const val PREFS_NAME = "purrs_crash_prefs"
    private const val KEY_LAST_CRASH_TRACE = "last_crash_trace"
    private const val MAX_STACK_LINES = 28
    private const val MAX_TRACE_CHARS = 4000

    private val installed = AtomicBoolean(false)

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        try {
            val appContext = context.applicationContext ?: context
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    val header = "${throwable.javaClass.name}: ${throwable.message ?: "(no message)"}"
                    val topLines = try {
                        throwable.stackTraceToString()
                            .lineSequence()
                            .take(MAX_STACK_LINES)
                            .joinToString("\n")
                    } catch (_: Throwable) {
                        header
                    }
                    val formatted = buildString {
                        append("v")
                        append(BuildConfig.VERSION_NAME)
                        append(" (")
                        append(BuildConfig.VERSION_CODE)
                        append(") · Thread: ")
                        append(thread.name)
                        append('\n')
                        append(header)
                        append("\n\n")
                        append(topLines)
                    }.take(MAX_TRACE_CHARS)

                    appContext
                        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_LAST_CRASH_TRACE, formatted)
                        .commit()
                } catch (_: Throwable) {
                    // Never interfere with crash propagation
                } finally {
                    previousHandler?.uncaughtException(thread, throwable)
                }
            }
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun readLastCrashTrace(context: Context): String? = try {
        val appContext = context.applicationContext ?: context
        appContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CRASH_TRACE, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    } catch (_: Throwable) {
        null
    }

    fun clearLastCrashTrace(context: Context) {
        try {
            val appContext = context.applicationContext ?: context
            appContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LAST_CRASH_TRACE)
                .apply()
        } catch (_: Throwable) {
            // Safe guard
        }
    }
}

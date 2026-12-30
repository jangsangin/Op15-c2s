package dev.glass.soundbar

import android.content.Context
import android.util.Log
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

internal object AppCrashDiagnostics {
    val revision: String get() = "ColorGlass-${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE})"
    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US) }
    private val installed = AtomicBoolean(false)
    @Volatile private var lastStage = "app.start"
    @Volatile private var store: AppDiagnosticStore? = null

    private fun now(): String =
        timeFormat.get()?.format(Date(System.currentTimeMillis())) ?: System.currentTimeMillis().toString()

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        store = AppDiagnosticStore(context.filesDir)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Write synchronously before Android terminates the process. Never swallow fatal errors.
            runCatching {
                val stack = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                store?.fatal("$revision\nBuild: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
                    "Time: ${now()}\nThread: ${thread.name}\nLast stage: $lastStage\n" +
                    "Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}; ${android.os.Build.DISPLAY}\n$stack")
            }
            if (previous != null) previous.uncaughtException(thread, error) else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
        record("app.start")
    }

    fun record(stage: String, error: Throwable? = null) {
        lastStage = stage
        runCatching {
            val entry = "${now()} [$revision] $stage" +
                (error?.let { "\n${it.stackTraceToString()}" } ?: "")
            if (error == null) Log.i("ColorGlassApp", entry) else Log.e("ColorGlassApp", entry)
            store?.event(entry)
        }
    }
}

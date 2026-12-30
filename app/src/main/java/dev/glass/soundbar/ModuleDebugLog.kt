package dev.glass.soundbar

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Mirrors useful system hook events into the app's private, shareable log. */
internal object ModuleDebugLog {
    private val worker by lazy { HandlerThread("ColorGlassDiagnostics").apply { start() }.let { Handler(it.looper) } }
    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US) }
    @Volatile private var appContext: Context? = null
    @Volatile private var minimumPriority = Log.INFO
    @Volatile private var processLabel = "unknown"
    private var preferences: SharedPreferences? = null
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { source, key ->
        if (key == null || key == "hook_log_level") setLevel(source.getInt("hook_log_level", Log.INFO))
    }

    private fun resolveProcessLabel(packageName: String?): String = when (packageName) {
        "com.android.systemui" -> "systemui"
        "com.android.launcher" -> "launcher"
        "com.oplus.games" -> "games"
        "android" -> "system"
        null, "" -> "unknown"
        else -> packageName
    }

    private fun moduleTag(): String =
        "[v${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) proc=$processLabel pid=${android.os.Process.myPid()}]"

    internal fun formatEntry(
        timestampMs: Long,
        moduleTag: String,
        priority: Int,
        tag: String,
        message: String,
        error: Throwable? = null,
    ): String = buildString {
        append(timeFormat.get()?.format(Date(timestampMs)) ?: timestampMs.toString())
        append(' ')
        append(moduleTag)
        append(' ')
        append(when (priority) {
            Log.ERROR -> "ERROR"
            Log.WARN -> "WARN"
            Log.DEBUG -> "DEBUG"
            Log.VERBOSE -> "VERBOSE"
            else -> "INFO"
        })
        append(' ')
        append(tag)
        append(": ")
        append(message)
        if (error != null) {
            append('\n')
            append(StringWriter().also { error.printStackTrace(PrintWriter(it)) })
        }
        append('\n')
    }

    @Synchronized
    fun initialize(context: Context) {
        val first = appContext == null
        appContext = context.applicationContext ?: context
        processLabel = resolveProcessLabel(context.packageName)
        if (first && preferences == null) setLevel(PanelSettings.read(context).hookLogLevel)
        if (first) i("ColorGlass", "Module logging started: process=${context.packageName}; ${DeviceProfile.detectionSummary}")
    }

    fun bind(source: SharedPreferences) {
        preferences?.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        preferences = source
        setLevel(source.getInt("hook_log_level", Log.INFO))
        source.registerOnSharedPreferenceChangeListener(preferenceListener)
    }

    fun setLevel(priority: Int) { minimumPriority = HookLogLevel.fromPriority(priority).priority }
    fun accepts(priority: Int): Boolean = priority >= minimumPriority

    fun v(tag: String, message: String) = write(Log.VERBOSE, tag, message, null)
    fun d(tag: String, message: String) = write(Log.DEBUG, tag, message, null)
    fun i(tag: String, message: String) = write(Log.INFO, tag, message, null)
    fun w(tag: String, message: String, error: Throwable? = null) = write(Log.WARN, tag, message, error)
    fun e(tag: String, message: String, error: Throwable? = null) = write(Log.ERROR, tag, message, error)

    private fun write(priority: Int, tag: String, message: String, error: Throwable?) {
        if (!accepts(priority)) return
        val tagWithRuntime = moduleTag()
        Log.println(priority, tag, "$tagWithRuntime $message" + (error?.let { "\n${it.stackTraceToString()}" } ?: ""))
        val context = appContext ?: return
        val entry = formatEntry(System.currentTimeMillis(), tagWithRuntime, priority, tag, message, error)
        worker.post {
            if (!accepts(priority)) return@post
            if (waiting.size >= MAX_WAITING) waiting.removeFirst()
            waiting.addLast(entry)
            flush(context)
        }
    }

    // The module app may be asleep, and the system then refuses the call. Keep the entries and try again.
    private const val MAX_WAITING = 200
    private val waiting = ArrayDeque<String>()
    private var retries = 0

    private fun flush(context: Context) {
        while (waiting.isNotEmpty()) {
            val sent = runCatching {
                context.contentResolver.call(PanelSettings.uri, "append_debug_log", null, Bundle().apply {
                    putString("entry", waiting.first())
                })
            }.isSuccess
            if (!sent) {
                if (retries++ < 40) worker.postDelayed({ flush(context) }, 15_000L)
                return
            }
            retries = 0
            waiting.removeFirst()
        }
    }
}

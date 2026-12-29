package dev.leseraphim.mochiglass

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Log of the hooked process, mirrored into the app so it can be exported without LSPosed. ColorOS may refuse
 * to start the app for a log entry, so entries wait here and go out again once the app is open.
 */
internal object ModuleLog {
    private const val TAG = "MochiGlass"
    private const val MAX_PENDING = 200
    private val uri = Uri.parse("content://${BuildConfig.APPLICATION_ID}.log")
    private val worker by lazy { HandlerThread("MochiGlassLog").apply { start() }.let { Handler(it.looper) } }
    private val pending = ArrayDeque<String>()
    @Volatile private var context: Context? = null

    /** Also writes to the LSPosed log. Set by the module. */
    var framework: ((Int, String, Throwable?) -> Unit)? = null

    fun attach(source: Context) {
        if (context != null) return
        context = source.applicationContext ?: source
        flush()
    }

    fun i(message: String) = write(Log.INFO, message, null)
    fun w(message: String, error: Throwable? = null) = write(Log.WARN, message, error)
    fun e(message: String, error: Throwable? = null) = write(Log.ERROR, message, error)

    private fun write(priority: Int, message: String, error: Throwable?) {
        val details = error?.let { "\n" + it.stackTraceToString() }.orEmpty()
        framework?.let { runCatching { it(priority, message, error) } } ?: Log.println(priority, TAG, message + details)
        val level = when (priority) { Log.ERROR -> "E"; Log.WARN -> "W"; else -> "I" }
        val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        synchronized(pending) {
            if (pending.size >= MAX_PENDING) pending.removeFirst()
            pending.addLast("$time v${BuildConfig.VERSION_NAME} pid=${Process.myPid()} $level $message$details\n")
        }
        flush()
    }

    /** Sends everything that has not arrived yet, with the current state for the app's status line. */
    fun flush() {
        val target = context ?: return
        worker.post {
            val batch = synchronized(pending) { pending.toList() }
            runCatching {
                target.contentResolver.call(uri, "append", null, Bundle().apply {
                    putString("entry", batch.joinToString(""))
                    putString("version", BuildConfig.VERSION_NAME)
                    putInt("drawn", Tiles.drawnCount)
                    putBoolean("failed", GlassEngine.failed)
                })
            }.onSuccess {
                synchronized(pending) { repeat(batch.size) { if (pending.isNotEmpty()) pending.removeFirst() } }
            }.onFailure { Log.w(TAG, "Log not delivered yet", it) }
        }
    }
}

/** What SystemUI reported last. */
internal data class Report(val version: String, val drawn: Int, val failed: Boolean)

/** Accepts entries from SystemUI only. */
class LogProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val uid = Binder.getCallingUid()
        val allowed = uid == Process.myUid() ||
            context!!.packageManager.getPackagesForUid(uid)?.contains("com.android.systemui") == true
        if (!allowed) throw SecurityException("Only SystemUI can write the log")
        if (method == "append" && extras != null) {
            extras.getString("entry")?.takeIf { it.isNotEmpty() }?.let { append(context!!, it.takeLast(65_536)) }
            report = Report(extras.getString("version").orEmpty(), extras.getInt("drawn"), extras.getBoolean("failed"))
            MochiApp.notifyChanged()
        }
        return null
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        /** Null until SystemUI has answered since this app process started. */
        @Volatile internal var report: Report? = null
            private set

        private const val MAX_BYTES = 256 * 1024L
        private val lock = Any()

        private fun file(context: Context) = File(context.filesDir, "mochi-glass.log")

        private fun append(context: Context, entry: String) = synchronized(lock) {
            val log = file(context)
            if (log.length() > MAX_BYTES) log.writeText(log.readText().takeLast((MAX_BYTES / 2).toInt()).substringAfter('\n'))
            log.appendText(entry)
        }

        fun read(context: Context): String = synchronized(lock) {
            file(context).takeIf { it.exists() }?.readText().orEmpty()
        }

        fun clear(context: Context) {
            synchronized(lock) { file(context).delete() }
        }
    }
}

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

/** Log of the hooked process, mirrored into the app so it can be exported without LSPosed. */
internal object ModuleLog {
    private const val TAG = "MochiGlass"
    private const val MAX_PENDING = 60
    private val uri = Uri.parse("content://${BuildConfig.APPLICATION_ID}.log")
    private val worker by lazy { HandlerThread("MochiGlassLog").apply { start() }.let { Handler(it.looper) } }
    private val pending = ArrayList<String>()
    private var context: Context? = null

    /** Entries wait in memory until SystemUI has a context to send them with. */
    fun attach(source: Context) {
        val waiting = synchronized(pending) {
            if (context != null) return
            context = source.applicationContext ?: source
            pending.toList().also { pending.clear() }
        }
        waiting.forEach(::send)
    }

    fun i(message: String) = write(Log.INFO, message, null)
    fun w(message: String, error: Throwable? = null) = write(Log.WARN, message, error)
    fun e(message: String, error: Throwable? = null) = write(Log.ERROR, message, error)

    private fun write(priority: Int, message: String, error: Throwable?) {
        val details = error?.let { "\n" + it.stackTraceToString() }.orEmpty()
        Log.println(priority, TAG, message + details)
        val level = when (priority) { Log.ERROR -> "E"; Log.WARN -> "W"; else -> "I" }
        val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val entry = "$time v${BuildConfig.VERSION_NAME} pid=${Process.myPid()} $level $message$details\n"
        val ready = synchronized(pending) {
            if (context == null && pending.size < MAX_PENDING) pending.add(entry)
            context != null
        }
        if (ready) send(entry)
    }

    private fun send(entry: String) {
        val target = context ?: return
        worker.post {
            runCatching {
                target.contentResolver.call(uri, "append", null, Bundle().apply { putString("entry", entry) })
            }.onFailure { Log.w(TAG, "Log entry not delivered", it) }
        }
    }
}

/** Accepts entries from SystemUI only. */
class LogProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val uid = Binder.getCallingUid()
        val allowed = uid == Process.myUid() ||
            context!!.packageManager.getPackagesForUid(uid)?.contains("com.android.systemui") == true
        if (!allowed) throw SecurityException("Only SystemUI can write the log")
        if (method == "append") extras?.getString("entry")?.let { append(context!!, it.takeLast(16_384)) }
        return null
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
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

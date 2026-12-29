package dev.leseraphim.mochiglass

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

/** Keeps the connection to LSPosed, which carries the settings into SystemUI. */
class MochiApp : Application(), XposedServiceHelper.OnServiceListener {
    override fun onCreate() {
        super.onCreate()
        instance = this
        XposedServiceHelper.registerListener(this)
    }

    override fun onServiceBind(service: XposedService) {
        Companion.service = service
        publish(Settings.local(this))
        ping()
        notifyChanged()
    }

    override fun onServiceDied(service: XposedService) {
        if (Companion.service === service) Companion.service = null
        notifyChanged()
    }

    internal enum class Status { READY, NO_ANSWER, FAILED, NO_SCOPE, OFF }

    internal companion object {
        private var instance: MochiApp? = null
        @Volatile private var service: XposedService? = null
        var onChanged: (() -> Unit)? = null

        fun status(): Status {
            val connection = service ?: return Status.OFF
            val scope = runCatching { connection.scope }.getOrElse { return Status.OFF }
            if ("com.android.systemui" !in scope) return Status.NO_SCOPE
            val report = LogProvider.report ?: return Status.NO_ANSWER
            // After an update the old code keeps running until SystemUI restarts.
            if (report.version != BuildConfig.VERSION_NAME) return Status.NO_ANSWER
            return if (report.failed) Status.FAILED else Status.READY
        }

        fun notifyChanged() {
            Handler(Looper.getMainLooper()).post { onChanged?.invoke() }
        }

        /** SystemUI answers this through [LogProvider]. */
        fun ping() {
            val connection = service ?: return
            runCatching {
                connection.getRemotePreferences(Settings.GROUP).edit()
                    .putLong(LiveSettings.PING, System.currentTimeMillis()).apply()
            }.onFailure { Log.w("MochiGlass", "Ping not delivered", it) }
        }

        fun save(context: Context, settings: Settings) {
            settings.write(context.getSharedPreferences(Settings.GROUP, MODE_PRIVATE))
            publish(settings)
        }

        private fun publish(settings: Settings) {
            val connection = service ?: return
            runCatching { settings.write(connection.getRemotePreferences(Settings.GROUP)) }
                .onFailure { Log.w("MochiGlass", "Settings not delivered", it) }
        }
    }
}

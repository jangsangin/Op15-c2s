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
        notifyChanged()
    }

    override fun onServiceDied(service: XposedService) {
        if (Companion.service === service) Companion.service = null
        notifyChanged()
    }

    private fun notifyChanged() {
        Handler(Looper.getMainLooper()).post { onChanged?.invoke() }
    }

    internal enum class Status { READY, NO_SCOPE, OFF }

    internal companion object {
        private var instance: MochiApp? = null
        @Volatile private var service: XposedService? = null
        var onChanged: (() -> Unit)? = null

        fun status(): Status {
            val connection = service ?: return Status.OFF
            val scope = runCatching { connection.scope }.getOrElse { return Status.OFF }
            return if ("com.android.systemui" in scope) Status.READY else Status.NO_SCOPE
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

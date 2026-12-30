package dev.glass.soundbar

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.annotation.StringRes

internal object LauncherIcon {
    private fun component(context: Context) = ComponentName(context, "${context.packageName}.Launcher")

    fun isVisible(context: Context): Boolean =
        context.packageManager.getComponentEnabledSetting(component(context)) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    fun setVisible(context: Context, visible: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            component(context),
            if (visible) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
}

enum class LiquidGlassConfigTarget(
    val key: String,
    val feature: LiquidGlassFeature? = null,
) {
    HOOK("hook", null),
    APP("app", null),
    VOLUME_PANEL("volume", LiquidGlassFeature.VOLUME_PANEL),
    NOTIFICATION("notification", LiquidGlassFeature.NOTIFICATION),
    HEADS_UP("heads_up", LiquidGlassFeature.HEADS_UP),
    FLUID_CLOUD("fluid_cloud", LiquidGlassFeature.FLUID_CLOUD),
    CONTROL_CENTER("control_center", LiquidGlassFeature.CONTROL_CENTER),
    LOCKSCREEN("lockscreen", LiquidGlassFeature.LOCKSCREEN),
    LAUNCHER("launcher", LiquidGlassFeature.LAUNCHER),
    RECENTS("recents", LiquidGlassFeature.RECENTS);

    companion object {
        fun fromKey(key: String?): LiquidGlassConfigTarget =
            entries.firstOrNull { it.key == key } ?: HOOK

        fun fromFeature(feature: LiquidGlassFeature): LiquidGlassConfigTarget =
            entries.firstOrNull { it.feature == feature } ?: HOOK
    }
}

internal object AppAppearance {
    private const val PREF_NAME = "appearance"
    private const val GLASS_PREF_NAME = "app_liquid_glass"
    private const val KEY_LIQUID_GLASS = "liquid_glass"
    private const val KEY_APP_MATERIAL = "app_material"
    private val glassListeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    fun addGlassListener(listener: () -> Unit) {
        glassListeners.addIfAbsent(listener)
    }

    fun removeGlassListener(listener: () -> Unit) {
        glassListeners.remove(listener)
    }

    fun material(context: Context): MaterialStyle {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_APP_MATERIAL, null)
        if (saved != null) return MaterialStyle.fromKey(saved)
        return if (prefs.getBoolean(KEY_LIQUID_GLASS, true)) {
            MaterialStyle.IOS_27
        } else {
            MaterialStyle.COLOR_OS_17
        }
    }

    fun glassStyle(context: Context): LiquidGlassStyle = LiquidGlassStyle.IOS27

    fun setMaterial(context: Context, style: MaterialStyle) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_APP_MATERIAL, style.key)
            .putBoolean(KEY_LIQUID_GLASS, style != MaterialStyle.COLOR_OS_17)
            .apply()
        glassListeners.forEach { runCatching { it() } }
    }

    fun liquidGlass(context: Context): Boolean = material(context) != MaterialStyle.COLOR_OS_17

    fun setLiquidGlass(context: Context, enabled: Boolean) {
        setMaterial(
            context,
            if (enabled) MaterialStyle.IOS_27 else MaterialStyle.COLOR_OS_17,
        )
    }

    fun glassSettings(context: Context): PanelSettings {
        val all = context.getSharedPreferences(GLASS_PREF_NAME, Context.MODE_PRIVATE).all
        val base = if (all["configured"] == true) PanelSettings.fromValues(all) else PanelSettings()
        return base.copy(glassStyle = glassStyle(context))
    }

    fun saveGlassSettings(context: Context, settings: PanelSettings) {
        PanelSettings.write(
            context.getSharedPreferences(GLASS_PREF_NAME, Context.MODE_PRIVATE),
            settings.copy(glassStyle = glassStyle(context)),
        )
        glassListeners.forEach { runCatching { it() } }
    }

    fun readLiquidGlassTarget(context: Context, target: LiquidGlassConfigTarget): PanelSettings =
        when {
            target == LiquidGlassConfigTarget.APP -> glassSettings(context)
            target.feature != null -> PanelSettings.local(context).forFeature(target.feature)
            else -> PanelSettings.local(context)
        }

    fun saveLiquidGlassTarget(context: Context, target: LiquidGlassConfigTarget, settings: PanelSettings) {
        when {
            target == LiquidGlassConfigTarget.APP -> saveGlassSettings(context, settings)
            target.feature != null -> {
                val updated = PanelSettings.local(context).withFeatureConfig(target.feature, settings)
                PanelSettings.save(context, updated)
            }
            else -> PanelSettings.save(context, settings)
        }
    }

    fun hasFeatureOverride(context: Context, target: LiquidGlassConfigTarget): Boolean {
        val feature = target.feature ?: return false
        return PanelSettings.local(context).hasFeatureOverride(feature)
    }

    fun resetFeatureOverride(context: Context, target: LiquidGlassConfigTarget): PanelSettings {
        val feature = target.feature ?: return PanelSettings.local(context)
        val updated = PanelSettings.local(context).withoutFeatureConfig(feature)
        PanelSettings.save(context, updated)
        return updated
    }
}

internal enum class HookLogLevel(@param:StringRes val titleRes: Int, val priority: Int) {
    OFF(R.string.log_level_off, Int.MAX_VALUE),
    INFO(R.string.log_level_info, Log.INFO),
    DEBUG(R.string.log_level_debug, Log.DEBUG),
    VERBOSE(R.string.log_level_verbose, Log.VERBOSE);

    companion object {
        fun fromPriority(priority: Int) = entries.firstOrNull { it.priority == priority } ?: INFO
    }
}

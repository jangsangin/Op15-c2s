package dev.leseraphim.mochiglass

import android.content.Context
import android.content.SharedPreferences

internal enum class Tone(val key: String) { AUTO("auto"), DARK("dark"), LIGHT("light") }

/** Shared by the app and the hook. The app writes it, the hook only reads it. */
internal data class Settings(
    val glass: Boolean = true,
    val tone: Tone = Tone.AUTO,
    /** 0 is regular mochi glass, 100 the thick one. */
    val thickness: Int = 0,
    /** 0 is plain mochi glass. More makes edges and refraction stand out on the blurred shade. */
    val strength: Int = 70,
    /** Corner radius in dp. 0 keeps the default. */
    val radius: Int = 0,
    val glow: Boolean = true,
    val press: Boolean = false,
) {
    fun write(preferences: SharedPreferences) {
        preferences.edit()
            .putBoolean("glass", glass)
            .putString("tone", tone.key)
            .putInt("thickness", thickness)
            .putInt("strength", strength)
            .putInt("radius", radius)
            .putBoolean("glow", glow)
            .putBoolean("press", press)
            .apply()
    }

    companion object {
        const val GROUP = "settings"
        const val MAX_RADIUS = 48

        fun from(values: Map<String, *>): Settings {
            val d = Settings()
            return Settings(
                glass = values["glass"] as? Boolean ?: d.glass,
                tone = Tone.entries.firstOrNull { it.key == values["tone"] } ?: d.tone,
                thickness = (values["thickness"] as? Int ?: d.thickness).coerceIn(0, 100),
                strength = (values["strength"] as? Int ?: d.strength).coerceIn(0, 100),
                radius = (values["radius"] as? Int ?: d.radius).coerceIn(0, MAX_RADIUS),
                glow = values["glow"] as? Boolean ?: d.glow,
                press = values["press"] as? Boolean ?: d.press,
            )
        }

        fun local(context: Context): Settings =
            from(context.getSharedPreferences(GROUP, Context.MODE_PRIVATE).all)
    }
}

/** The settings inside SystemUI. */
internal object LiveSettings {
    const val PING = "ping"
    @Volatile var current = Settings()
        private set
    private var source: SharedPreferences? = null
    // Preferences keep listeners weakly, so this one needs a field.
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { preferences, key ->
        load(preferences)
        // The app is open and asks for a sign of life.
        if (key == null || key == PING) ModuleLog.flush()
    }

    fun connect(preferences: SharedPreferences) {
        source = preferences
        preferences.registerOnSharedPreferenceChangeListener(listener)
        load(preferences)
    }

    private fun load(preferences: SharedPreferences) {
        val next = Settings.from(preferences.all)
        if (next == current) return
        current = next
        ModuleLog.i("Settings: $next")
        Tiles.invalidateAll()
    }
}

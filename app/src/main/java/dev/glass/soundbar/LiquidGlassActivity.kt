package dev.glass.soundbar

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import dev.liquidglass.ios27.LocalIos27ListTypography

/**
 * Secondary host Activity for the Liquid Glass appearance page so ColorOS 17 WMShell
 * provides native Activity transitions and Predictive Back follow-hand gestures.
 */
class LiquidGlassActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.isForceDarkAllowed = false
        val target = LiquidGlassConfigTarget.fromKey(intent.getStringExtra(EXTRA_TARGET))
        setContent {
            val dark = isSystemInDarkTheme()
            SettingsAppearanceHost(this) {
                CompositionLocalProvider(LocalIos27ListTypography provides SettingsListTypography) {
                    SettingsPageTheme(dark) {
                        ConfigureSoundbarSystemBars(this, dark)
                        LiquidGlassPage(dark = dark, target = target, onBack = { finish() })
                    }
                }
            }
        }
    }

    companion object {
        private const val EXTRA_TARGET = "liquid_glass_target"

        fun createIntent(
            context: Context,
            target: LiquidGlassConfigTarget = LiquidGlassConfigTarget.HOOK,
        ): Intent = Intent(context, LiquidGlassActivity::class.java)
            .putExtra(EXTRA_TARGET, target.key)
    }
}

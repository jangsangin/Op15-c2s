package dev.glass.soundbar

import android.graphics.drawable.Drawable
import android.view.View

// No state, reflection, or logging in the release launcher drawing path.
internal object LauncherGlassDiagnostics {
    @Suppress("UNUSED_PARAMETER")
    fun observe(event: String, host: View, drawable: Drawable) = Unit
}

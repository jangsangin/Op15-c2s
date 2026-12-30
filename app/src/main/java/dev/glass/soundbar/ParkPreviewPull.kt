package dev.glass.soundbar

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.tanh

internal const val MOOF = "Moof!"
internal const val MOOF_PULL_DP = 168

// Leave one full step between the exclamation mark and the photo.
internal fun moofPrefix(progress: Float): String =
    MOOF.take((progress.coerceIn(0f, 1f) * (MOOF.length + 1)).toInt().coerceAtMost(MOOF.length))

internal fun parkStretch(pull: Float, viewport: Int): Float {
    if (viewport <= 0) return 0f
    return pull * 0.68f / (1f + 1.24f * abs(pull) / viewport)
}

// Use card heights, not screen height, to bound a flick inside the small preview.
internal class ParkFling(velocity: Float, viewport: Int) {
    private val limit = 7.0f * viewport.coerceAtLeast(1)
    private val speed = limit * tanh(velocity / limit)
    private val drag = 1.65f
    private val stopSpeed = 0.015f * viewport.coerceAtLeast(1)
    val duration = ln((abs(speed) / stopSpeed).coerceAtLeast(1f)) / drag

    fun distance(seconds: Float): Float = speed * (1f - exp(-drag * seconds)) / drag
}

internal class ParkPreviewPull(
    private val scroll: ScrollState,
    private val scope: CoroutineScope,
    private val threshold: Float,
    private val feedback: (Int) -> Unit = {},
) : NestedScrollConnection, FlingBehavior {
    private var pull by mutableFloatStateOf(0f)
    private var rebound: Job? = null
    private var revealing = false
    private var photoAcknowledged = false
    var revealStart by mutableStateOf<Int?>(null)
        private set
    val offset get() = parkStretch(pull, scroll.viewportSize) *
        if (revealStart != null && pull < 0f && !scroll.canScrollForward) 1.15f else 1f
    val label by derivedStateOf { if (revealStart != null) MOOF else moofPrefix(-pull / threshold) }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
        if (revealing) return Offset(0f, available.y)
        rebound?.cancel()
        // Unwind the existing stretch before moving the article in the opposite direction.
        if (pull * available.y >= 0f) return Offset.Zero
        val consumed = available.y.coerceIn(minOf(-pull, 0f), maxOf(-pull, 0f))
        pull += consumed
        return Offset(0f, consumed)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y == 0f) return Offset.Zero
        // Keep the enclosing settings page still. Inertia alone must never unlock the picture.
        if (source == NestedScrollSource.UserInput) {
            val previous = label.length
            pull += available.y
            if (revealStart == null && pull <= -threshold) {
                revealing = true
                revealStart = scroll.maxValue
            }
            for (i in previous until label.length) feedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        return Offset(0f, available.y)
    }

    fun onPhotoReady() {
        if (revealStart == null || photoAcknowledged) return
        photoAcknowledged = true
        feedback(HapticFeedbackConstants.CONFIRM)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (revealing) return Velocity(0f, available.y)
        if (pull == 0f) return Velocity.Zero
        rebound?.cancel()
        rebound = scope.launch {
            animate(pull, 0f, animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 310f)) {
                value, _ -> pull = value
            }
        }
        return Velocity(0f, available.y)
    }

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val fling = ParkFling(initialVelocity, scroll.viewportSize)
        val millis = (fling.duration * 1000).toInt()
        if (millis <= 0 || revealing) return 0f
        var last = 0f
        AnimationState(0f).animateTo(fling.duration, tween(millis, easing = LinearEasing)) {
            val next = fling.distance(value)
            val delta = next - last
            last = next
            val consumed = scrollBy(delta)
            if (abs(consumed - delta) > 0.5f ||
                (initialVelocity > 0f && !scroll.canScrollForward) ||
                (initialVelocity < 0f && !scroll.canScrollBackward)
            ) cancelAnimation()
        }
        return 0f
    }

    suspend fun settlePhoto(start: Int) {
        try {
            // Take over the active drag as soon as the new image has a measured slot.
            snapshotFlow { scroll.maxValue }.first { it > start }
            rebound?.cancel()
            scroll.scroll(MutatePriority.PreventUserInput) {
                scrollBy(-offset)
                pull = 0f
                val distance = (scroll.maxValue - scroll.value).toFloat()
                var previous = 0f
                animate(0f, distance, animationSpec = spring(dampingRatio = 1f, stiffness = 185f)) { value, _ ->
                    scrollBy(value - previous)
                    previous = value
                }
            }
        } finally {
            revealing = false
        }
    }
}

@Composable
internal fun rememberParkPreviewPull(scroll: ScrollState): ParkPreviewPull {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val threshold = with(LocalDensity.current) { MOOF_PULL_DP.dp.toPx() }
    // A fast drag can cross several letters in one input event. Space their ticks apart.
    val ticks = remember { Channel<Int>(MOOF.length + 1, onBufferOverflow = BufferOverflow.DROP_OLDEST) }
    LaunchedEffect(view, ticks) {
        for (tick in ticks) {
            view.performHapticFeedback(tick)
            delay(55)
        }
    }
    val pull = remember(scroll, scope, threshold) {
        ParkPreviewPull(scroll, scope, threshold) { ticks.trySend(it) }
    }
    val start = pull.revealStart
    if (start != null) {
        LaunchedEffect(pull, start) { pull.settlePhoto(start) }
    }
    return pull
}

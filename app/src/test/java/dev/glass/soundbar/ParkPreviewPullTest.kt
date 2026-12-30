package dev.glass.soundbar

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParkPreviewPullTest {
    @Test fun releaseKeepsMomentumWithProgressivelyShorterSteps() {
        val fling = ParkFling(1000f, 1000)
        val steps = (0..5).map { fling.distance(it * 0.1f) }.zipWithNext { a, b -> b - a }
        assertTrue(steps.first() in 75f..100f)
        assertTrue(steps.zipWithNext().all { (a, b) -> a > b && b > 0f })
        assertTrue(fling.duration > 1f)
        assertEquals(0f, ParkFling(0f, 1000).duration, 0f)
    }

    @Test fun fastFlicksStayBoundedInEitherDirection() {
        for (height in listOf(600, 1160, 1800)) {
            val forward = ParkFling(100000f, height)
            val backward = ParkFling(-100000f, height)
            val distance = forward.distance(forward.duration)
            assertTrue(distance > height * 3.5f && distance < height * 4.5f)
            assertEquals(-distance, backward.distance(backward.duration), 0.01f)
        }
    }

    @Test fun photoReadyTriggersConfirmHapticOnceAfterUnlock() = runBlocking {
        val haptics = mutableListOf<Int>()
        val edge = ParkPreviewPull(ScrollState(0), this, MOOF_PULL_DP.toFloat()) { haptics += it }
        edge.onPhotoReady()
        assertTrue(haptics.isEmpty())
        edge.onPostScroll(Offset.Zero, Offset(0f, -MOOF_PULL_DP.toFloat()), NestedScrollSource.UserInput)
        assertEquals(List(MOOF.length) { HapticFeedbackConstants.CLOCK_TICK }, haptics)
        edge.onPhotoReady()
        edge.onPhotoReady()
        assertEquals(
            List(MOOF.length) { HapticFeedbackConstants.CLOCK_TICK } + HapticFeedbackConstants.CONFIRM,
            haptics,
        )
    }

    @Test fun fastPullTicksOncePerLetterAndKeepsPhotoOnReturnToTop() = runBlocking {
        var ticks = 0
        val edge = ParkPreviewPull(ScrollState(0), this, MOOF_PULL_DP.toFloat()) { ticks++ }
        fun drag(dy: Float) = edge.onPostScroll(Offset.Zero, Offset(0f, dy), NestedScrollSource.UserInput)
        drag(-86f)
        assertEquals("Moo", edge.label)
        assertEquals(3, ticks)
        drag(-46f)
        assertNull(edge.revealStart)
        drag(-36f)
        assertEquals("Moof!", edge.label)
        assertEquals(5, ticks)
        val start = edge.revealStart
        assertTrue(start != null)
        edge.onPreScroll(Offset(0f, 500f), NestedScrollSource.UserInput)
        drag(500f)
        assertEquals(start, edge.revealStart)
        assertEquals("Moof!", edge.label)
        assertEquals(5, ticks)
        assertEquals("", ParkPreviewPull(ScrollState(0), this, MOOF_PULL_DP.toFloat()).label)
    }

    @Test fun lettersFollowPullDistanceAndReverseBeforeUnlock() = runBlocking {
        val edge = ParkPreviewPull(ScrollState(0), this, 132f)
        fun drag(y: Float) = edge.onPostScroll(Offset.Zero, Offset(0f, y), NestedScrollSource.UserInput)
        listOf("M", "Mo", "Moo", "Moof", "Moof!").forEach { expected ->
            drag(-22f)
            assertEquals(expected, edge.label)
            assertNull(edge.revealStart)
        }
        val reverse = edge.onPreScroll(Offset(0f, 44f), NestedScrollSource.UserInput)
        assertEquals(44f, reverse.y, 0f)
        assertEquals("Moo", edge.label)
        assertEquals(66f, edge.onPreScroll(Offset(0f, 80f), NestedScrollSource.UserInput).y, 0f)
        assertEquals("", edge.label)
        drag(-132f)
        assertTrue(edge.revealStart != null)
        assertEquals("Moof!", edge.label)
    }

    @Test fun inertiaAndTopPullCannotUnlockPhoto() = runBlocking {
        val edge = ParkPreviewPull(ScrollState(0), this, 132f)
        edge.onPostScroll(Offset.Zero, Offset(0f, -900f), NestedScrollSource.SideEffect)
        edge.onPostScroll(Offset.Zero, Offset(0f, 400f), NestedScrollSource.UserInput)
        assertNull(edge.revealStart)
        assertEquals("", edge.label)
    }

    @Test fun resistanceIsSymmetricAndBounded() {
        assertEquals(0f, parkStretch(100f, 0), 0f)
        val first = parkStretch(100f, 1000)
        val second = parkStretch(200f, 1000)
        assertTrue(second > first && second < 2f * first)
        assertEquals(-second, parkStretch(-200f, 1000), 0f)
        assertTrue(parkStretch(100000f, 1000) < 550f)
    }
}

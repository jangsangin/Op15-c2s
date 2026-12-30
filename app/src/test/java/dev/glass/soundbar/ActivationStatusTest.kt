package dev.glass.soundbar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivationStatusTest {
    @Test fun disconnectedAndConnectingSnapshotsAreNotReady() {
        val connecting = ActivationStatus.disconnectedSnapshot(connecting = true)
        assertFalse(connecting.connected)
        assertTrue(connecting.connecting)
        assertFalse(connecting.isReady)

        val disconnected = ActivationStatus.disconnectedSnapshot(connecting = false)
        assertFalse(disconnected.connected)
        assertFalse(disconnected.connecting)
        assertFalse(disconnected.isReady)
    }

    @Test fun snapshotRequiresSystemUiAndSystemScopesForReadyState() {
        val onlySystemUi = ActivationStatus.snapshotFromScopes(listOf("com.android.systemui"))
        assertTrue(onlySystemUi.connected)
        assertFalse(onlySystemUi.connecting)
        assertTrue(onlySystemUi.systemUi)
        assertFalse(onlySystemUi.systemFramework)
        assertFalse(onlySystemUi.isReady)

        val ready = ActivationStatus.snapshotFromScopes(listOf("com.android.systemui", "system", "com.android.launcher"))
        assertTrue(ready.connected)
        assertFalse(ready.connecting)
        assertTrue(ready.systemUi)
        assertTrue(ready.systemFramework)
        assertTrue(ready.launcher)
        assertFalse(ready.gameSpace)
        assertTrue(ready.isReady)
    }
}

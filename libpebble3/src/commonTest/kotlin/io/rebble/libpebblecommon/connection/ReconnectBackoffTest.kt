package io.rebble.libpebblecommon.connection

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class ReconnectBackoffTest {
    @Test
    fun firstFailuresUseBaseDelay() {
        assertEquals(2.5.seconds, WatchManager.reconnectDelay(0))
        assertEquals(2.5.seconds, WatchManager.reconnectDelay(1))
    }

    @Test
    fun delayDoublesWithEachConsecutiveFailure() {
        assertEquals(5.seconds, WatchManager.reconnectDelay(2))
        assertEquals(10.seconds, WatchManager.reconnectDelay(3))
        assertEquals(20.seconds, WatchManager.reconnectDelay(4))
    }

    @Test
    fun delayIsCapped() {
        assertEquals(80.seconds, WatchManager.reconnectDelay(6))
        assertEquals(80.seconds, WatchManager.reconnectDelay(100))
    }
}

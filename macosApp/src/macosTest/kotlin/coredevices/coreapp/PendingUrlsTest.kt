package coredevices.coreapp

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PendingUrlsTest {
    @Test fun drainsInOrderAndClears() {
        val pending = PendingUrls()
        pending.add("pebble://a")
        pending.add("pebble://b")
        assertEquals(listOf("pebble://a", "pebble://b"), pending.drain())
        assertTrue(pending.isEmpty())
    }

    @Test fun drainOnEmptyIsEmpty() {
        assertTrue(PendingUrls().drain().isEmpty())
    }
}

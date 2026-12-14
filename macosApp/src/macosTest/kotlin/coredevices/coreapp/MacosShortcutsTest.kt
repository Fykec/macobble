package coredevices.coreapp

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MacosShortcutsTest {
    @Test
    fun `standard macOS key codes map to the right shortcut`() {
        assertEquals(MacosShortcut.Hide, MacosShortcut.from(4u))
        assertEquals(MacosShortcut.Quit, MacosShortcut.from(12u))
        assertEquals(MacosShortcut.CloseWindow, MacosShortcut.from(13u))
        assertEquals(MacosShortcut.Settings, MacosShortcut.from(43u))
        assertEquals(MacosShortcut.Minimize, MacosShortcut.from(46u))
    }

    @Test
    fun `shortcut key codes are unique`() {
        assertEquals(
            MacosShortcut.entries.size,
            MacosShortcut.entries.map { it.keyCode }.toSet().size,
        )
    }

    @Test
    fun `unmapped keys are ignored`() {
        assertNull(MacosShortcut.from(0u))
        assertNull(MacosShortcut.from(65535u))
    }
}

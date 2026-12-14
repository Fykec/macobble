package coredevices.coreapp

import kotlin.test.Test
import kotlin.test.assertEquals

class MacosShortcutsTest {
    @Test
    fun `shortcuts use the standard command key equivalents`() {
        assertEquals("q", MacosShortcut.Quit.keyEquivalent)
        assertEquals("w", MacosShortcut.CloseWindow.keyEquivalent)
        assertEquals("m", MacosShortcut.Minimize.keyEquivalent)
        assertEquals("h", MacosShortcut.Hide.keyEquivalent)
        assertEquals(",", MacosShortcut.Settings.keyEquivalent)
    }

    @Test
    fun `key equivalents and selectors are unique`() {
        assertEquals(
            MacosShortcut.entries.size,
            MacosShortcut.entries.map { it.keyEquivalent }.toSet().size,
        )
        assertEquals(
            MacosShortcut.entries.size,
            MacosShortcut.entries.map { it.selector }.toSet().size,
        )
    }

    @Test
    fun `labels show the command key equivalent`() {
        assertEquals("Cmd+Q", MacosShortcut.Quit.label)
        assertEquals("Cmd+,", MacosShortcut.Settings.label)
    }
}

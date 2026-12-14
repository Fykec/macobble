@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package coredevices.coreapp

import platform.AppKit.NSApplication
import platform.AppKit.NSEvent
import platform.AppKit.NSEventMaskKeyDown
import platform.AppKit.NSEventModifierFlagCommand

/** macOS virtual key codes for the application-level shortcuts. */
internal enum class MacosShortcut(val keyCode: UShort, val label: String) {
    Hide(4u, "Cmd+H"),
    Quit(12u, "Cmd+Q"),
    CloseWindow(13u, "Cmd+W"),
    Settings(43u, "Cmd+,"),
    Minimize(46u, "Cmd+M"),
    ;

    companion object {
        fun from(keyCode: UShort): MacosShortcut? = entries.firstOrNull { it.keyCode == keyCode }
    }
}

/**
 * Handles the standard app shortcuts that Compose does not own. A local event monitor runs before
 * the window and the menu system, so returning null consumes the event instead of letting a text
 * field see a command keystroke.
 */
internal fun installMacosShortcuts(app: NSApplication, onSettings: () -> Unit) {
    NSEvent.addLocalMonitorForEventsMatchingMask(NSEventMaskKeyDown) monitor@{ event ->
        val keyEvent = event ?: return@monitor null
        val isCommand = keyEvent.modifierFlags and NSEventModifierFlagCommand != 0uL
        val shortcut = if (isCommand) MacosShortcut.from(keyEvent.keyCode) else null
        if (shortcut == null) {
            keyEvent
        } else {
            DebugLogs.add("[Shortcut] ${shortcut.label}")
            when (shortcut) {
                MacosShortcut.Hide -> app.hide(null)
                MacosShortcut.Quit -> app.terminate(null)
                MacosShortcut.CloseWindow -> app.keyWindow?.close()
                MacosShortcut.Settings -> onSettings()
                MacosShortcut.Minimize -> app.keyWindow?.miniaturize(null)
            }
            null
        }
    }
}

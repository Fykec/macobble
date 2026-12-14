@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.cinterop.BetaInteropApi::class,
)

package coredevices.coreapp

import kotlinx.cinterop.ExportObjCClass
import kotlinx.cinterop.ObjCAction
import platform.AppKit.NSApplication
import platform.AppKit.NSMenuItem
import platform.AppKit.NSMenu
import platform.AppKit.NSEventModifierFlagCommand
import platform.darwin.NSObject
import platform.objc.sel_registerName

/** Application-level shortcuts shown in the native macOS menu bar. */
internal enum class MacosShortcut(
    val title: String,
    val keyEquivalent: String,
    val selector: String,
) {
    Settings("Settings…", ",", "openSettings:"),
    Hide("Hide Pebble", "h", "hideApp:"),
    Quit("Quit Pebble", "q", "quitApp:"),
    CloseWindow("Close Window", "w", "closeWindow:"),
    Minimize("Minimize", "m", "minimizeWindow:"),
    ;

    val label: String get() = "Cmd+${keyEquivalent.uppercase()}"
}

/**
 * Target for the menu items. AppKit does not retain an item's target, so the caller must keep this
 * instance alive for as long as the menu is installed.
 */
@ExportObjCClass
class MacosMenuActions(
    private val app: NSApplication,
    private val onSettings: () -> Unit,
) : NSObject() {
    @ObjCAction
    @Suppress("unused")
    fun openSettings(sender: NSMenuItem) {
        DebugLogs.add("[Shortcut] ${MacosShortcut.Settings.label}")
        onSettings()
    }

    @ObjCAction
    @Suppress("unused")
    fun hideApp(sender: NSMenuItem) {
        DebugLogs.add("[Shortcut] ${MacosShortcut.Hide.label}")
        app.hide(null)
    }

    @ObjCAction
    @Suppress("unused")
    fun quitApp(sender: NSMenuItem) {
        DebugLogs.add("[Shortcut] ${MacosShortcut.Quit.label}")
        app.terminate(null)
    }

    @ObjCAction
    @Suppress("unused")
    fun closeWindow(sender: NSMenuItem) {
        DebugLogs.add("[Shortcut] ${MacosShortcut.CloseWindow.label}")
        app.keyWindow?.close()
    }

    @ObjCAction
    @Suppress("unused")
    fun minimizeWindow(sender: NSMenuItem) {
        DebugLogs.add("[Shortcut] ${MacosShortcut.Minimize.label}")
        app.keyWindow?.miniaturize(null)
    }
}

// AppKit does not retain menu targets; keep the one instance alive for the app's lifetime.
private var installedMenuActions: MacosMenuActions? = null

/** Installs a standard application menu with visible key equivalents. */
internal fun installMacosMainMenu(app: NSApplication, onSettings: () -> Unit) {
    val actions = MacosMenuActions(app, onSettings).also { installedMenuActions = it }

    val appMenu = NSMenu().apply {
        addItem(NSMenuItem("About Pebble", sel_registerName("orderFrontStandardAboutPanel:"), "").apply { target = app })
        addItem(NSMenuItem.separatorItem())
        addItem(menuItem(MacosShortcut.Settings, actions))
        addItem(NSMenuItem.separatorItem())
        addItem(menuItem(MacosShortcut.Hide, actions))
        addItem(NSMenuItem.separatorItem())
        addItem(menuItem(MacosShortcut.Quit, actions))
    }
    val windowMenu = NSMenu().apply {
        addItem(menuItem(MacosShortcut.CloseWindow, actions))
        addItem(menuItem(MacosShortcut.Minimize, actions))
        addItem(NSMenuItem("Zoom", sel_registerName("zoom:"), "").apply { target = app.keyWindow })
    }

    NSMenu().apply {
        addItem(NSMenuItem().apply {
            title = "Pebble"
            submenu = appMenu
        })
        addItem(NSMenuItem("Window", null, "").apply { submenu = windowMenu })
        app.mainMenu = this
    }
}

private fun menuItem(shortcut: MacosShortcut, target: MacosMenuActions): NSMenuItem =
    NSMenuItem(shortcut.title, sel_registerName(shortcut.selector), shortcut.keyEquivalent).apply {
        this.target = target
        keyEquivalentModifierMask = NSEventModifierFlagCommand
    }

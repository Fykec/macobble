@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package coredevices.coreapp

import platform.AppKit.NSApplication
import platform.AppKit.NSApplicationDelegateProtocol
import platform.darwin.NSObject

class PebbleAppDelegate : NSObject(), NSApplicationDelegateProtocol {
    override fun applicationShouldTerminateAfterLastWindowClosed(sender: NSApplication): Boolean = true
}

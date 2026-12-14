@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package coredevices.coreapp

import coredevices.pebble.PebbleAppDelegate as BusinessAppDelegate
import org.koin.mp.KoinPlatform
import platform.AppKit.NSApplication
import platform.AppKit.NSApplicationDelegateProtocol
import platform.Foundation.NSNotification
import platform.darwin.NSObject

class PebbleAppDelegate : NSObject(), NSApplicationDelegateProtocol {
    override fun applicationShouldTerminateAfterLastWindowClosed(sender: NSApplication): Boolean = true

    override fun applicationDidBecomeActive(notification: NSNotification) {
        DebugLogs.setAppActive(true)
        DebugLogs.add("[Lifecycle] active")
        val koin = KoinPlatform.getKoinOrNull() ?: return
        runCatching { koin.get<BusinessAppDelegate>() }.getOrNull()?.onAppResumed()
    }

    override fun applicationDidResignActive(notification: NSNotification) {
        DebugLogs.setAppActive(false)
        DebugLogs.add("[Lifecycle] resigned")
    }

    override fun applicationDidHide(notification: NSNotification) {
        DebugLogs.setAppActive(false)
        DebugLogs.add("[Lifecycle] hidden")
    }

    override fun applicationWillTerminate(notification: NSNotification) {
        DebugLogs.setAppActive(false)
        DebugLogs.add("[Lifecycle] terminate")
    }
}

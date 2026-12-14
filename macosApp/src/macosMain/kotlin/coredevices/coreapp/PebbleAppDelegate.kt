@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package coredevices.coreapp

import com.eygraber.uri.Uri
import coredevices.pebble.PebbleAppDelegate as BusinessAppDelegate
import coredevices.pebble.PebbleDeepLinkHandler
import org.koin.mp.KoinPlatform
import platform.AppKit.NSApplication
import platform.AppKit.NSApplicationDelegateProtocol
import platform.Foundation.NSNotification
import platform.Foundation.NSURL
import platform.darwin.NSObject

class PebbleAppDelegate : NSObject(), NSApplicationDelegateProtocol {
    private val pendingUrls = PendingUrls()

    override fun applicationShouldTerminateAfterLastWindowClosed(sender: NSApplication): Boolean = true

    override fun applicationDidBecomeActive(notification: NSNotification) {
        DebugLogs.setAppActive(true)
        DebugLogs.add("[Lifecycle] active")
        val koin = KoinPlatform.getKoinOrNull() ?: return
        runCatching { koin.get<BusinessAppDelegate>() }.getOrNull()?.onAppResumed()
        flushPendingUrls()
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

    override fun application(application: NSApplication, openURLs: List<*>) {
        openURLs.forEach { url ->
            (url as? NSURL)?.absoluteString?.let { pendingUrls.add(it) }
        }
        flushPendingUrls()
    }

    private fun flushPendingUrls() {
        if (pendingUrls.isEmpty()) return
        val koin = KoinPlatform.getKoinOrNull() ?: return
        val handler = runCatching { koin.get<PebbleDeepLinkHandler>() }.getOrNull() ?: return
        pendingUrls.drain().forEach { url ->
            Uri.parseOrNull(url)?.let { handler.handle(it) }
        }
    }
}

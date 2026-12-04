package coredevices.util

import PlatformUiContext
import io.rebble.libpebblecommon.connection.PebbleIdentifier

// macOS has no CompanionDeviceManager; registration is a no-op.
class NoopCompanionDevice : CompanionDevice {
    override suspend fun registerDevice(identifier: PebbleIdentifier, uiContext: PlatformUiContext) = Unit

    override fun hasApprovedDevice(identifier: PebbleIdentifier): Boolean = false

    override fun cdmPreviouslyCrashed(): Boolean = false
}

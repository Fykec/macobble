package coredevices.pebble.services

import io.rebble.libpebblecommon.services.WatchInfo

private fun WatchInfo.partialMacAddress(): String = btAddress
    .split(":")
    // Backwards compatibility to before we fixed the mac address value
    .reversed()
    .joinToString("").take(8)

/** The serial the firmware backends know this watch by. */
internal fun WatchInfo.serialForMemfault(): String = when (serial) {
    // Prototype watches all share one serial: use the BT MAC to tell them apart.
    "XXXXXXXXXXXX" -> "XXXX${partialMacAddress()}"
    else -> serial
}

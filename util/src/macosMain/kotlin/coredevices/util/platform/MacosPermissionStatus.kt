package coredevices.util.platform

import coredevices.util.Permission
import coredevices.util.PermissionResult

internal enum class MacosPermissionStatus {
    Granted,
    NotDetermined,
    Denied,
    Restricted,
    Unsupported,
}

internal fun MacosPermissionStatus.asResult(): PermissionResult = when (this) {
    MacosPermissionStatus.Granted -> PermissionResult.Granted
    MacosPermissionStatus.NotDetermined -> PermissionResult.Rejected
    MacosPermissionStatus.Denied -> PermissionResult.RejectedForever
    MacosPermissionStatus.Restricted -> PermissionResult.RejectedForever
    MacosPermissionStatus.Unsupported -> PermissionResult.Rejected
}

internal fun Permission.supportedOnMacos(): Boolean = when (this) {
    Permission.Bluetooth,
    Permission.Calendar,
    Permission.Contacts,
    Permission.Location,
    Permission.BackgroundLocation,
    Permission.PostNotifications,
    -> true
    else -> false
}

internal fun Permission.settingsPane(): String? = when (this) {
    Permission.Bluetooth -> "Privacy_Bluetooth"
    Permission.Calendar -> "Privacy_Calendars"
    Permission.Contacts -> "Privacy_Contacts"
    Permission.Location,
    Permission.BackgroundLocation,
    -> "Privacy_LocationServices"
    Permission.PostNotifications -> "Privacy_Notifications"
    else -> null
}

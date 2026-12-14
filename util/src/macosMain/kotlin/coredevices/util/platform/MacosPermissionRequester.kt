package coredevices.util.platform

import PlatformUiContext
import coredevices.util.AppResumed
import coredevices.util.Permission
import coredevices.util.PermissionRequester
import coredevices.util.PermissionResult
import coredevices.util.RequiredPermissions
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import platform.AppKit.NSWorkspace
import platform.Contacts.CNAuthorizationStatusAuthorized
import platform.Contacts.CNAuthorizationStatusDenied
import platform.Contacts.CNAuthorizationStatusNotDetermined
import platform.Contacts.CNAuthorizationStatusRestricted
import platform.Contacts.CNContactStore
import platform.Contacts.CNEntityType
import platform.CoreBluetooth.CBManager
import platform.CoreBluetooth.CBManagerAuthorizationAllowedAlways
import platform.CoreBluetooth.CBManagerAuthorizationDenied
import platform.CoreBluetooth.CBManagerAuthorizationNotDetermined
import platform.CoreBluetooth.CBManagerAuthorizationRestricted
import platform.CoreBluetooth.CBCentralManager
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLAuthorizationStatusRestricted
import platform.EventKit.EKAuthorizationStatusAuthorized
import platform.EventKit.EKAuthorizationStatusDenied
import platform.EventKit.EKAuthorizationStatusNotDetermined
import platform.EventKit.EKAuthorizationStatusRestricted
import platform.EventKit.EKEventStore
import platform.EventKit.EKEntityType
import platform.Foundation.NSURL
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusDenied
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.NSObject

class MacosPermissionRequester(
    requiredPermissions: RequiredPermissions,
    appResumed: AppResumed,
) : PermissionRequester(requiredPermissions, appResumed) {

    override suspend fun hasPermission(permission: Permission): Boolean =
        statusOf(permission) == MacosPermissionStatus.Granted

    private var lastRequestedPermission: Permission? = null

    override suspend fun requestPlatformPermission(
        permission: Permission,
        uiContext: PlatformUiContext,
    ): PermissionResult {
        lastRequestedPermission = permission
        return when (permission) {
            Permission.Bluetooth -> requestBluetooth()
            Permission.Calendar -> requestCalendar()
            Permission.Contacts -> requestContacts()
            Permission.Location -> requestLocation(always = false)
            Permission.BackgroundLocation -> requestLocation(always = true)
            Permission.PostNotifications -> requestNotifications()
            else -> PermissionResult.Rejected
        }
    }

    override fun openPermissionsScreen(uiContext: PlatformUiContext) {
        val pane = lastRequestedPermission?.settingsPane()
        val urls = if (pane != null) {
            listOf(
                "x-apple.systempreferences:com.apple.settings.PrivacySecurity.extension?$pane",
                "x-apple.systempreferences:com.apple.preference.security?$pane",
            )
        } else {
            listOf(
                "x-apple.systempreferences:com.apple.settings.PrivacySecurity.extension",
                "x-apple.systempreferences:com.apple.preference.security",
            )
        }
        for (url in urls) {
            val nsUrl = NSURL.URLWithString(url) ?: continue
            if (NSWorkspace.sharedWorkspace.openURL(nsUrl)) return
        }
    }

    private fun statusOf(permission: Permission): MacosPermissionStatus = when (permission) {
        Permission.Bluetooth -> when (CBManager.authorization) {
            CBManagerAuthorizationAllowedAlways -> MacosPermissionStatus.Granted
            CBManagerAuthorizationNotDetermined -> MacosPermissionStatus.NotDetermined
            CBManagerAuthorizationDenied -> MacosPermissionStatus.Denied
            CBManagerAuthorizationRestricted -> MacosPermissionStatus.Restricted
            else -> MacosPermissionStatus.Unsupported
        }

        Permission.Calendar -> when (EKEventStore.authorizationStatusForEntityType(EKEntityType.EKEntityTypeEvent)) {
            EKAuthorizationStatusAuthorized -> MacosPermissionStatus.Granted
            EKAuthorizationStatusNotDetermined -> MacosPermissionStatus.NotDetermined
            EKAuthorizationStatusDenied -> MacosPermissionStatus.Denied
            EKAuthorizationStatusRestricted -> MacosPermissionStatus.Restricted
            else -> MacosPermissionStatus.Unsupported
        }

        Permission.Contacts -> when (CNContactStore.authorizationStatusForEntityType(CNEntityType.CNEntityTypeContacts)) {
            CNAuthorizationStatusAuthorized -> MacosPermissionStatus.Granted
            CNAuthorizationStatusNotDetermined -> MacosPermissionStatus.NotDetermined
            CNAuthorizationStatusDenied -> MacosPermissionStatus.Denied
            CNAuthorizationStatusRestricted -> MacosPermissionStatus.Restricted
            else -> MacosPermissionStatus.Unsupported
        }

        Permission.Location,
        Permission.BackgroundLocation,
        -> when (CLLocationManager.authorizationStatus()) {
            kCLAuthorizationStatusAuthorizedAlways,
            kCLAuthorizationStatusAuthorizedWhenInUse,
            -> MacosPermissionStatus.Granted
            kCLAuthorizationStatusNotDetermined -> MacosPermissionStatus.NotDetermined
            kCLAuthorizationStatusDenied -> MacosPermissionStatus.Denied
            kCLAuthorizationStatusRestricted -> MacosPermissionStatus.Restricted
            else -> MacosPermissionStatus.Unsupported
        }

        // macOS has no notification authorization prompt; posting is allowed by default.
        Permission.PostNotifications -> MacosPermissionStatus.Granted

        else -> MacosPermissionStatus.Unsupported
    }

    private suspend fun requestBluetooth(): PermissionResult {
        CBCentralManager(delegate = null, queue = null)
        return statusOf(Permission.Bluetooth).asResult()
    }

    private suspend fun requestCalendar(): PermissionResult = suspendCoroutine { cont ->
        EKEventStore().requestAccessToEntityType(EKEntityType.EKEntityTypeEvent) { granted, _ ->
            cont.resume(if (granted) PermissionResult.Granted else PermissionResult.RejectedForever)
        }
    }

    private suspend fun requestContacts(): PermissionResult = suspendCoroutine { cont ->
        CNContactStore().requestAccessForEntityType(CNEntityType.CNEntityTypeContacts) { granted, _ ->
            cont.resume(if (granted) PermissionResult.Granted else PermissionResult.RejectedForever)
        }
    }

    private suspend fun requestLocation(always: Boolean): PermissionResult = suspendCoroutine { cont ->
        val manager = CLLocationManager()
        val delegate = LocationDelegate { status -> cont.resume(status.asResult()) }
        manager.delegate = delegate
        if (always) manager.requestAlwaysAuthorization() else manager.requestWhenInUseAuthorization()
    }

    private suspend fun requestNotifications(): PermissionResult = suspendCoroutine { cont ->
        UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(
            UNAuthorizationOptionAlert or UNAuthorizationOptionBadge or UNAuthorizationOptionSound,
        ) { granted, _ ->
            cont.resume(if (granted) PermissionResult.Granted else PermissionResult.RejectedForever)
        }
    }
}

private class LocationDelegate(
    private val onResult: (MacosPermissionStatus) -> Unit,
) : NSObject(), CLLocationManagerDelegateProtocol {
    override fun locationManager(manager: CLLocationManager, didChangeAuthorizationStatus: Int) {
        val status = when (didChangeAuthorizationStatus) {
            kCLAuthorizationStatusAuthorizedAlways,
            kCLAuthorizationStatusAuthorizedWhenInUse,
            -> MacosPermissionStatus.Granted
            kCLAuthorizationStatusNotDetermined -> MacosPermissionStatus.NotDetermined
            kCLAuthorizationStatusDenied -> MacosPermissionStatus.Denied
            kCLAuthorizationStatusRestricted -> MacosPermissionStatus.Restricted
            else -> MacosPermissionStatus.Unsupported
        }
        onResult(status)
    }
}

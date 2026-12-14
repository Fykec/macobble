package coredevices.util.platform

import coredevices.util.Permission
import coredevices.util.PermissionResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MacosPermissionStatusTest {
    @Test fun grantedMapsToGranted() {
        assertEquals(PermissionResult.Granted, MacosPermissionStatus.Granted.asResult())
    }

    @Test fun notDeterminedMapsToRejected() {
        assertEquals(PermissionResult.Rejected, MacosPermissionStatus.NotDetermined.asResult())
    }

    @Test fun deniedAndRestrictedMapToRejectedForever() {
        assertEquals(PermissionResult.RejectedForever, MacosPermissionStatus.Denied.asResult())
        assertEquals(PermissionResult.RejectedForever, MacosPermissionStatus.Restricted.asResult())
    }

    @Test fun unsupportedMapsToRejected() {
        assertEquals(PermissionResult.Rejected, MacosPermissionStatus.Unsupported.asResult())
    }

    @Test fun onlyMacosRelevantPermissionsAreSupported() {
        assertTrue(Permission.Bluetooth.supportedOnMacos())
        assertTrue(Permission.Calendar.supportedOnMacos())
        assertTrue(Permission.Contacts.supportedOnMacos())
        assertTrue(Permission.Location.supportedOnMacos())
        assertTrue(Permission.BackgroundLocation.supportedOnMacos())
        assertTrue(Permission.PostNotifications.supportedOnMacos())
        assertFalse(Permission.ReadNotifications.supportedOnMacos())
        assertFalse(Permission.RecordAudio.supportedOnMacos())
        assertFalse(Permission.AlarmKit.supportedOnMacos())
    }

    @Test fun settingsPaneCoversSupportedPermissions() {
        Permission.entries.filter { it.supportedOnMacos() }.forEach {
            assertTrue(it.settingsPane() != null, "$it")
        }
        assertNull(Permission.ReadNotifications.settingsPane())
        assertNull(Permission.AlarmKit.settingsPane())
    }
}

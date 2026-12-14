package coredevices.pebble.ui

import coredevices.pebble.ui.PebbleNavBarRoutes.AppstoreSettingsRoute
import coredevices.pebble.ui.PebbleNavBarRoutes.BatterySettingsRoute
import coredevices.pebble.ui.PebbleNavBarRoutes.HealthRoute
import coredevices.pebble.ui.PebbleNavBarRoutes.LockerAppRoute
import coredevices.pebble.ui.PebbleNavBarRoutes.NotificationsRoute
import coredevices.pebble.ui.PebbleNavBarRoutes.WatchSettingsRoute
import coredevices.pebble.ui.PebbleNavBarRoutes.WatchfacesRoute
import coredevices.pebble.ui.PebbleNavBarRoutes.WatchesRoute
import coredevices.pebble.ui.WatchHomeNavTab.Health
import coredevices.pebble.ui.WatchHomeNavTab.Notifications
import coredevices.pebble.ui.WatchHomeNavTab.Settings
import coredevices.pebble.ui.WatchHomeNavTab.WatchFaces
import coredevices.pebble.ui.WatchHomeNavTab.Watches
import coredevices.util.CoreConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WatchHomeNavTabTest {
    private val migrated = listOf("WatchFaces", "Watches", "Health", "Notifications", "Settings")

    private fun bar(config: CoreConfig, healthEnabled: Boolean) =
        WatchHomeNavTab.barTabs(config, WatchHomeNavTab.availableTabs(config, healthEnabled))

    @Test
    fun migratedBarMatchesLegacyBarWhenEverythingFits() {
        for (health in listOf(false, true)) {
            val legacy = buildList {
                add(WatchFaces)
                add(Watches)
                if (health) add(Health)
                add(Notifications)
                add(Settings)
            }
            assertEquals(legacy, bar(CoreConfig(navBarTabs = migrated), health), "health=$health")
        }
    }

    @Test
    fun everyTabFitsInTheBar() {
        // WatchFaces, Watches, Health, Notifications, Settings - fewer than the bar's slots.
        val config = CoreConfig(navBarTabs = migrated)
        assertEquals(
            listOf(WatchFaces, Watches, Health, Notifications, Settings),
            bar(config, healthEnabled = true),
        )
    }

    @Test
    fun slotsAreCappedToBarCapacity() {
        assertEquals(WatchHomeNavTab.MAX_BAR_SLOTS, WatchHomeNavTab.barSlots(CoreConfig(navBarSlots = 12)))
        assertEquals(2, WatchHomeNavTab.barSlots(CoreConfig(navBarSlots = 0)))
    }

    @Test
    fun fewerSlotsMovesTabsUnderMore() {
        val config = CoreConfig(navBarTabs = migrated, navBarSlots = 3)
        assertEquals(listOf(WatchFaces, Watches), bar(config, healthEnabled = false))
    }

    @Test
    fun orderSkipsUnknownNamesAndAppendsMissingTabs() {
        val config = CoreConfig(navBarTabs = listOf("Settings", "Gone", "Watches"))
        assertEquals(
            listOf(Settings, Watches, WatchFaces, Health, Notifications),
            WatchHomeNavTab.availableTabs(config, healthEnabled = true),
        )
    }

    @Test
    fun orderedTabsKeepsUnavailableTabsInPlace() {
        val config = CoreConfig(navBarTabs = listOf("Settings", "Watches"))
        assertEquals(listOf(Settings, Watches, WatchFaces, Health, Notifications), WatchHomeNavTab.orderedTabs(config))
    }

    @Test
    fun everyTabsRootRouteResolvesToThatTab() {
        assertEquals(WatchFaces, WatchHomeNavTab.forDeepLinkRoute(WatchfacesRoute))
        assertEquals(Watches, WatchHomeNavTab.forDeepLinkRoute(WatchesRoute))
        assertEquals(Health, WatchHomeNavTab.forDeepLinkRoute(HealthRoute))
        assertEquals(Notifications, WatchHomeNavTab.forDeepLinkRoute(NotificationsRoute))
        assertEquals(Settings, WatchHomeNavTab.forDeepLinkRoute(WatchSettingsRoute))
    }

    @Test
    fun nestedDeepLinkRoutesResolveToTheirTab() {
        assertEquals(WatchFaces, WatchHomeNavTab.forDeepLinkRoute(LockerAppRoute(null, null, null)))
        assertEquals(WatchFaces, WatchHomeNavTab.forDeepLinkRoute(AppstoreSettingsRoute()))
    }

    @Test
    fun unmappedRoutesAreIgnored() {
        assertNull(WatchHomeNavTab.forDeepLinkRoute(BatterySettingsRoute))
    }
}

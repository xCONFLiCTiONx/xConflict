package com.xconflict.game

import com.xconflict.game.engine.CloudSyncClient
import com.xconflict.game.engine.GameEngine
import com.xconflict.game.engine.SaveManager
import com.xconflict.game.engine.SaveStorage
import com.xconflict.game.engine.formatCr
import com.xconflict.game.model.FlightMode
import com.xconflict.game.model.GalaxyMap
import com.xconflict.game.model.GameCatalog
import com.xconflict.game.model.GameSettings
import com.xconflict.game.model.GameState
import com.xconflict.game.model.ModuleCategory
import com.xconflict.game.model.OreType
import com.xconflict.game.model.SkillType
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

private class InMemorySaveStorage : SaveStorage {
    var saved: GameState? = null
    override fun save(state: GameState) { saved = state }
    override fun load(): GameState? = saved
}

class GalaxyAndEconomyTest {

    @Test
    fun galaxyIsFullyConnectedFromHeliosPrime() {
        val start = "helios_prime"
        for (sys in GalaxyMap.systems) {
            if (sys.id == start) continue
            val route = GalaxyMap.findRoute(start, sys.id)
            assertTrue("Expected route from $start to ${sys.id}", route.isNotEmpty())
            assertEquals(sys.id, route.last())
        }
    }

    @Test
    fun everySystemHasASafeCitadelSanctuary() {
        assertEquals(23, GalaxyMap.systems.size)
        for (sys in GalaxyMap.systems) {
            assertTrue("Expected Citadel in ${sys.name}", sys.hasStation)
            assertFalse("Expected Citadel name in ${sys.name}", sys.stationName.isNullOrBlank())
        }
    }

    @Test
    fun highSecAndNullSecHaveDistinctOres() {
        val high = GalaxyMap.systemById["helios_prime"]!!
        val deepNull = GalaxyMap.systemById["apex_throne"]!!
        assertTrue(OreType.FELDSPAR in high.availableOres())
        assertFalse(OreType.MERCOXIT in high.availableOres())
        assertTrue(OreType.MERCOXIT in deepNull.availableOres())
        assertTrue(deepNull.isConquerable)
        assertFalse(high.isConquerable)
    }

    @Test
    fun shipDefaultModulesAndAlignTimesAreValid() {
        for (ship in GameCatalog.ships) {
            assertTrue("Expected alignTimeSec > 0 for ${ship.name}", ship.alignTimeSec > 0f)
            for (modId in ship.defaultModules) {
                assertNotNull("Missing module $modId for ${ship.name}", GameCatalog.moduleById[modId])
            }
        }
        assertNotNull(GameCatalog.moduleById["mwd_mk1"])
        assertNotNull(GameCatalog.moduleById["wcs_mk1"])
        assertNotNull(GameCatalog.moduleById["wcs_mk2"])
    }

    @Test
    fun jumpToSystemDoesNotTeleportInstantly() {
        val engine = GameEngine(InMemorySaveStorage())
        try {
            val initial = engine.state.value
            assertEquals("helios_prime", initial.currentSystemId)
            assertTrue("Expected player to start inside Citadel Safe Tether", initial.isInCitadelTether)

            engine.jumpToSystem("solaris_gate")
            val afterRequest = engine.state.value
            assertEquals("helios_prime", afterRequest.currentSystemId)
            assertEquals(FlightMode.ALIGNING, afterRequest.flightMode)
            assertEquals(listOf("solaris_gate"), afterRequest.autopilotRoute)
        } finally {
            engine.shutdown()
        }
    }

    @Test
    fun starterShipStartsWithActiveShieldAndDeployedDrones() {
        val engine = GameEngine(InMemorySaveStorage())
        try {
            val s = engine.state.value
            assertTrue("Expected starter ship to have >= 2 drones", s.activeShip.droneBandwidth >= 2)
            assertTrue("Expected drones deployed by default", s.dronesDeployed)
            val shieldActive = s.modules.any { m ->
                m.active && GameCatalog.moduleById[m.moduleId]?.category == ModuleCategory.SHIELD_BOOSTER
            }
            assertTrue("Expected Shield Booster active by default", shieldActive)
        } finally {
            engine.shutdown()
        }
    }

    @Test
    fun creditFormattingIsReadable() {
        assertEquals("5,000 CR", formatCr(5_000L))
        assertEquals("1.50M CR", formatCr(1_500_000L))
        assertEquals("2.25B CR", formatCr(2_250_000_000L))
    }

    @Test
    fun saveSerializationPreservesProgressAndLoadsLegacySavesSafely() {
        // Legacy phone save JSON without any new sync fields
        val legacyJson = JSONObject(
            """
            {
              "credits": 425000,
              "currentSystemId": "cinder_entry",
              "homeCitadelSystemId": "helios_prime",
              "activeShipId": "mining_prospector",
              "ownedShipIds": ["corvette_drifter", "mining_prospector"],
              "skillLevels": { "MINING": 4, "REPROCESSING": 3 },
              "settings": { "hudScale": 1.15, "targetFps": 45 }
            }
            """.trimIndent()
        )
        val loadedLegacy = SaveManager.deserializeFromJson(legacyJson)
        assertNotNull("Legacy save should deserialize cleanly", loadedLegacy)
        assertEquals(425_000L, loadedLegacy!!.credits)
        assertEquals("cinder_entry", loadedLegacy.currentSystemId)
        assertEquals("mining_prospector", loadedLegacy.activeShipId)
        assertTrue(loadedLegacy.ownedShipIds.contains("mining_prospector"))
        assertEquals(4, loadedLegacy.skillLevels[SkillType.MINING])
        assertEquals("", loadedLegacy.settings.syncServerUrl)
        assertEquals("default", loadedLegacy.settings.syncProfileId)
        assertTrue(SaveManager.hasMeaningfulProgress(loadedLegacy))

        // Full round-trip including sync settings
        val withSync = loadedLegacy.copy(
            saveUpdatedAtMs = 1796357800000L,
            syncRevision = 7,
            settings = GameSettings(
                hudScale = 1.2f,
                syncServerUrl = "xconflict.local",
                syncProfileId = "main_pilot",
                syncKey = "secret-key",
                autoSyncEnabled = true,
                deviceId = "dev_abc123"
            )
        )
        val serialized = SaveManager.serializeToJson(withSync)
        val roundTrip = SaveManager.deserializeFromJson(serialized)
        assertNotNull(roundTrip)
        assertEquals(425_000L, roundTrip!!.credits)
        assertEquals(7, roundTrip.syncRevision)
        assertEquals(1796357800000L, roundTrip.saveUpdatedAtMs)
        assertEquals("xconflict.local", roundTrip.settings.syncServerUrl)
        assertEquals("main_pilot", roundTrip.settings.syncProfileId)
        assertEquals("secret-key", roundTrip.settings.syncKey)
        assertEquals("dev_abc123", roundTrip.settings.deviceId)
    }

    @Test
    fun syncUrlNormalizationSupportsHostnamesAndLanIps() {
        assertEquals("https://xconflict.local", CloudSyncClient.normalizeServerUrl("xconflict.local/"))
        assertEquals("http://192.168.1.50:8795", CloudSyncClient.normalizeServerUrl("192.168.1.50:8795"))
        assertEquals("http://192.168.1.50:8795", CloudSyncClient.normalizeServerUrl("http://192.168.1.50:8795/"))
        assertEquals("https://custom.local:8443", CloudSyncClient.normalizeServerUrl("https://custom.local:8443"))
        assertEquals("default", CloudSyncClient.sanitizeProfileId("   "))
        assertEquals("pilot_1-main", CloudSyncClient.sanitizeProfileId("pilot_1-main"))
    }
}

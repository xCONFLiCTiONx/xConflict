package com.xconflict.game

import com.xconflict.game.engine.formatCr
import com.xconflict.game.model.GalaxyMap
import com.xconflict.game.model.GameCatalog
import com.xconflict.game.model.OreType
import org.junit.Assert.*
import org.junit.Test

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
    fun shipDefaultModulesAllExistInCatalog() {
        for (ship in GameCatalog.ships) {
            for (modId in ship.defaultModules) {
                assertNotNull("Missing module $modId for ${ship.name}", GameCatalog.moduleById[modId])
            }
        }
    }

    @Test
    fun creditFormattingIsReadable() {
        assertEquals("5,000 CR", formatCr(5_000L))
        assertEquals("1.50M CR", formatCr(1_500_000L))
        assertEquals("2.25B CR", formatCr(2_250_000_000L))
    }
}

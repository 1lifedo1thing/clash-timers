package com.kuswa.clashtimer.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RankedZonesTest {
    private val electro33 = RankedZones.TIER_BASE + 33

    @Test fun `Electro 33 promotes the top 15 and demotes the bottom 15 of 100`() {
        assertEquals(15 to 15, RankedZones.counts(electro33, 100))
        assertEquals(RankedZone.PROMOTE, RankedZones.zone(electro33, 1, 100))
        assertEquals(RankedZone.PROMOTE, RankedZones.zone(electro33, 15, 100))
        assertEquals(RankedZone.STAY, RankedZones.zone(electro33, 16, 100))
        assertEquals(RankedZone.STAY, RankedZones.zone(electro33, 85, 100))
        assertEquals(RankedZone.DEMOTE, RankedZones.zone(electro33, 86, 100))
        assertEquals(RankedZone.DEMOTE, RankedZones.zone(electro33, 100, 100))
    }

    @Test fun `other leagues from Supercell's table`() {
        assertEquals(50 to 0, RankedZones.percents(RankedZones.TIER_BASE + 1))
        assertEquals(40 to 5, RankedZones.percents(RankedZones.TIER_BASE + 8))
        assertEquals(40 to 10, RankedZones.percents(RankedZones.TIER_BASE + 9))
        assertEquals(5 to 15, RankedZones.percents(RankedZones.TIER_BASE + 34))
        assertEquals(25 to 20, RankedZones.percents(RankedZones.TIER_BASE + 25))
        assertEquals(20 to 20, RankedZones.percents(RankedZones.TIER_BASE + 31))
        assertEquals(3 to 15, RankedZones.percents(RankedZones.TIER_BASE + 35))
        // Skeleton 1 demotes nobody.
        assertEquals(RankedZone.STAY, RankedZones.zone(RankedZones.TIER_BASE + 1, 100, 100))
        // A smaller group: shares of its size.
        assertEquals(RankedZone.PROMOTE, RankedZones.zone(electro33, 6, 40))
        assertEquals(RankedZone.STAY, RankedZones.zone(electro33, 7, 40))
        assertEquals(RankedZone.DEMOTE, RankedZones.zone(electro33, 35, 40))
    }

    @Test fun `no demotion at the Town Hall's league floor`() {
        val titan26 = RankedZones.TIER_BASE + 26
        assertEquals(RankedZone.STAY, RankedZones.zone(titan26, 100, 100, townHall = 18))
        assertEquals(RankedZone.DEMOTE, RankedZones.zone(titan26, 100, 100, townHall = 17))
        assertEquals(RankedZone.STAY, RankedZones.zone(titan26, 100, 100, townHall = 19))
        assertEquals(RankedZone.DEMOTE, RankedZones.zone(electro33, 100, 100, townHall = 19))
        // Legend II: the top 3 go up.
        assertEquals(RankedZone.PROMOTE, RankedZones.zone(RankedZones.TIER_BASE + 35, 3, 100, townHall = 19))
        assertEquals(RankedZone.STAY, RankedZones.zone(RankedZones.TIER_BASE + 35, 4, 100, townHall = 19))
    }

    @Test fun `no zone for Unranked, Legend I and unknown tiers`() {
        assertNull(RankedZones.zone(RankedZones.TIER_BASE, 1, 100))
        assertNull(RankedZones.zone(RankedZones.TIER_BASE + 36, 1, 100))
        assertNull(RankedZones.zone(RankedZones.TIER_BASE + 99, 1, 100))
        assertNull(RankedZones.zone(electro33, 1, 0))
    }
}

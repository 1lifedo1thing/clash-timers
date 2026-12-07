package com.kuswa.clashtimer.online

import kotlin.math.roundToInt

/** Where the player's group rank puts them at the end of the Ranked week. */
enum class RankedZone { PROMOTE, STAY, DEMOTE }

/**
 * Promotion and demotion zones per league, as a share of the group (top x % go up, bottom y % go down).
 * Source: the Clash of Clans Wiki "Ranked Battles" page (read 6 Dec 2026, the owner's pick); Supercell's
 * "Ranked Leagues" article agrees except Archer 8 (it groups 8–9 at 10 % demoted). The owner confirmed
 * Electro 33 = 15 / 15. The API has no zones, so this table must follow Supercell's changes by hand.
 * Nobody is demoted below their Town Hall's league floor ([FLOOR]).
 */
object RankedZones {
    /** `leagueTier.id` = 105000000 + league number (1 = Skeleton 1 … 33 = Electro 33, 34–36 = Legend III–I). */
    const val TIER_BASE = 105_000_000

    /** League number → (promotion %, demotion %). Legend I (36) promotes nobody and demotes by global rank. */
    private val PERCENT: Map<Int, Pair<Int, Int>> = buildMap {
        put(1, 50 to 0)
        for (l in 2..7) put(l, 50 to 5)
        put(8, 40 to 5)
        put(9, 40 to 10)
        put(10, 35 to 10)
        put(11, 40 to 15)
        put(12, 35 to 15)
        put(13, 30 to 15)
        put(14, 40 to 15)
        put(15, 35 to 15)
        put(16, 30 to 15)
        put(17, 40 to 15)
        put(18, 35 to 15)
        put(19, 30 to 15)
        put(20, 35 to 20)
        put(21, 30 to 20)
        put(22, 30 to 20)
        put(23, 35 to 20)
        put(24, 30 to 20)
        put(25, 25 to 20)
        put(26, 35 to 20)
        put(27, 30 to 20)
        put(28, 25 to 20)
        for (l in 29..32) put(l, 20 to 20)
        put(33, 15 to 15)
        put(34, 5 to 15)
        put(35, 3 to 15)
    }

    /**
     * Town Hall → its league floor (the lowest league it can be in; no demotion from there). TH19+ isn't in
     * the wiki yet: its floor is at least TH18's, so Titan 26 is still a safe "can't go lower".
     */
    private val FLOOR = mapOf(7 to 1, 8 to 2, 9 to 3, 10 to 4, 11 to 6, 12 to 8, 13 to 11, 14 to 14, 15 to 17, 16 to 20, 17 to 23, 18 to 26)

    /** The league floor for [townHall], 0 when unknown. */
    fun floor(townHall: Int): Int = when {
        townHall <= 0 -> 0
        townHall < 7 -> 0
        townHall > 18 -> FLOOR.getValue(18)
        else -> FLOOR.getValue(townHall)
    }

    /** (promotion %, demotion %) for a tier, or null (Unranked, Legend I, a league added later). */
    fun percents(tierId: Int): Pair<Int, Int>? = PERCENT[tierId - TIER_BASE]

    /** How many players of a group of [groupSize] go up and down. */
    fun counts(tierId: Int, groupSize: Int): Pair<Int, Int>? {
        val (up, down) = percents(tierId) ?: return null
        if (groupSize <= 0) return null
        return (groupSize * up / 100.0).roundToInt() to (groupSize * down / 100.0).roundToInt()
    }

    /**
     * Null when the zones are unknown for this tier. Rank 1 = top of the group. [townHall] 0 = unknown
     * (no floor check).
     */
    fun zone(tierId: Int, rank: Int, groupSize: Int, townHall: Int = 0): RankedZone? {
        val (up, down) = counts(tierId, groupSize) ?: return null
        val atFloor = tierId - TIER_BASE <= floor(townHall)
        return when {
            rank <= up -> RankedZone.PROMOTE
            down > 0 && rank > groupSize - down && !atFloor -> RankedZone.DEMOTE
            else -> RankedZone.STAY
        }
    }
}

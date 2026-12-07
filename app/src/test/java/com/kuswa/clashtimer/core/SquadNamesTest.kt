package com.kuswa.clashtimer.core

import com.kuswa.clashtimer.core.SquadNames.ApiTroop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.2: unnamed TH19 squad IDs from the export get their names from the online API's troop list. */
class SquadNamesTest {

    private val names = NameMap(mapOf(4000000 to "Barbarian", 4000001 to "Archer"), mapOf(4000195 to "Barch Squad"))

    private val troops = listOf(
        ApiTroop("Barbarian", 12, 12), ApiTroop("Archer", 13, 13),
        ApiTroop("Barch Squad", 3, 3), ApiTroop("Giant & Wizard Squad", 2, 3),
        ApiTroop("Wall Breaker Squad", 1, 3), ApiTroop("Minion Squad", 2, 3), ApiTroop("Balloon Squad", 2, 3),
        ApiTroop("Raged Barbarian", 18, 18, village = "builderBase"),
    )

    private val levels = mapOf(
        4000000 to 12, 4000001 to 13, 4000195 to 3,
        4000196 to 2, 4000197 to 1, 4000198 to 2, 4000199 to 2,
    )

    @Test fun `unnamed squads are named in unlock order when every level agrees`() {
        val learned = SquadNames.learn(levels, troops, names)
        assertEquals(
            listOf(4000196 to "Giant & Wizard Squad", 4000197 to "Wall Breaker Squad", 4000198 to "Minion Squad", 4000199 to "Balloon Squad"),
            learned.map { it.id to it.name },
        )
        assertEquals("squad_balloon", learned.last().icon)
        assertEquals("squad_giant_wizard", learned.first().icon)
    }

    @Test fun `the API may be one level ahead (an upgrade finished after the export)`() {
        val ahead = levels + (4000199 to 1) // export still says 1, API says 2
        assertEquals(4, SquadNames.learn(ahead, troops, names).size)
    }

    @Test fun `any doubt learns nothing`() {
        // A level that doesn't fit: the order can't be trusted.
        assertTrue(SquadNames.learn(levels + (4000198 to 3), troops, names).isEmpty())
        // One squad more in the export than the API has.
        assertTrue(SquadNames.learn(levels + (4000200 to 1), troops, names).isEmpty())
        // Nothing unnamed.
        assertTrue(SquadNames.learn(mapOf(4000000 to 12), troops, names).isEmpty())
    }

    @Test fun `names already known (bundled or learned) are not matched again`() {
        val withLearned = names.withUser(mapOf(4000196 to "Giant & Wizard Squad"))
        val learned = SquadNames.learn(levels, troops, withLearned)
        assertEquals(listOf(4000197, 4000198, 4000199), learned.map { it.id })
        assertEquals("Wall Breaker Squad", learned.first().name)
    }

    @Test fun `icons match by troops, not spelling`() {
        assertEquals("squad_giant_wizard", SquadNames.iconFor("Giant Wizard Squad"))
        assertEquals("squad_baby_dragon", SquadNames.iconFor("Baby Dragon Squad"))
        assertEquals("squad_dragon", SquadNames.iconFor("Dragons Squad"))
        assertEquals("squad_pekka_etitan", SquadNames.iconFor("P.E.K.K.A & Electro Titan Squad"))
        assertEquals("squad_golem_witch", SquadNames.iconFor("Golem Witch Squad"))
        assertEquals(null, SquadNames.iconFor("Mystery Squad"))
    }

    @Test fun `the export keeps lab troop levels`() {
        val export = (ExportParser.parse(SampleExports.text("export_5.json")) as ParseResult.Success).export
        assertEquals(1, export.troopLevels[4000195])
        assertEquals(13, export.troopLevels[4000001])
        assertTrue(export.troopLevels.keys.none { it >= 26_000_000 })
    }

    @Test fun `learned names rank below the player's own`() {
        val u = UserItems(names = mapOf(4000199 to "Balloons!"), learned = mapOf(4000199 to "Balloon Squad", 4000198 to "Minion Squad"))
        assertEquals(mapOf(4000199 to "Balloons!", 4000198 to "Minion Squad"), u.allNames)
        assertEquals(u, UserItems.decode(u.encode()))
    }
}

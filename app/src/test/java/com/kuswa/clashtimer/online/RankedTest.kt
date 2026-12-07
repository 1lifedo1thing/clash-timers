package com.kuswa.clashtimer.online

import com.kuswa.clashtimer.core.SampleExports
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.2 part 4 against the captured API responses (`fixtures/api`, anonymized except the owner's account):
 * the owner is #8 of 100 with 759 trophies = 685 from 18 attacks + 74 from 9 defenses (6 Dec 2026).
 */
class RankedTest {
    private val tag = "#TEST007"
    private val playerJson = fixture("player.json")
    private val groupJson = fixture("ranked_group.json")
    private val player = ApiJson.decodeFromString(RankedPlayer.serializer(), playerJson)
    private val group = ApiJson.decodeFromString(LeagueGroup.serializer(), groupJson)
    private val groupPath = CocPaths.rankedGroup(player.currentLeagueGroupTag!!, player.currentLeagueSeasonId!!, tag)
    private val now = 1_796_500_000L

    private fun fixture(name: String) =
        SampleExports.file("src/test/resources/fixtures/api/$name", "app/src/test/resources/fixtures/api/$name").readText()

    private fun refresh(previous: OnlineCache = OnlineCache(), group: String = groupJson, player: String = playerJson, at: Long = now) = runBlocking {
        val api = FakeApi(mapOf(CocPaths.player(tag) to ApiResponse.Ok(player), groupPath to ApiResponse.Ok(group)))
        OnlineSync.refresh(api, tag, previous, at, listOf(RankedStep))
    }

    private fun encode(g: LeagueGroup) = ApiJson.encodeToString(LeagueGroup.serializer(), g)

    @Test fun `the group call carries the player tag`() {
        assertEquals("/leaguegroup/%23G0001/1796014800?playerTag=%23TEST007", groupPath)
    }

    @Test fun `totals, rank and stars from the real group`() {
        val r = refresh()
        assertNull(r.error)
        val v = RankedView.build("Kuswa", r.cache, hasKey = true, now = now + 300)
        val s = v.stats!!
        assertNull(v.message)
        assertEquals("Electro League 33", s.tierName)
        assertEquals(105000033, s.tierId)
        assertTrue(s.tierIconUrl!!.startsWith("https://api-assets.clashofclans.com/"))
        assertEquals("#8 of 100", s.rankOfText)
        // Electro 33 promotes the top 15: #8 is going up.
        assertEquals(RankedZone.PROMOTE, s.zone)
        // The season id is the week's start (Mon 30 Nov 05:00 UTC); the week ends 7 days later.
        assertEquals(1_796_014_800L + 7 * 86_400, s.endsAt)
        assertEquals("1d 9h left", s.weekLeftText)
        assertEquals("ends in 1d 9h", s.weekEndsText)
        // Over a day out the text changes on the hour; under a day, every minute.
        assertEquals(now + 300 + (s.endsAt - now - 300) % 3600 + 1, s.nextEdge(now + 300))
        assertEquals(s.endsAt - 3599 + 60, s.nextEdge(s.endsAt - 3599)) // 3599 % 60 = 59, so the next minute is 60 s away
        assertEquals("Week over", RankedView.build("Kuswa", r.cache, true, s.endsAt + 5).stats!!.weekLeftText)
        assertEquals(759, s.trophies)
        assertEquals("685", s.attackText)
        assertEquals("+74", s.defenseText)
        assertEquals(s.trophies, s.attackTrophies + s.defenseTrophies)
        assertEquals(18, s.attacks)
        assertEquals(9, s.defenses)
        assertEquals(listOf(0, 2, 2, 5), s.defenseStars)
        // A clock time (the phone's zone), never "5m ago": that only stays true while the widget is redrawn.
        assertTrue(v.footer, Regex("""updated (\w{3} )?\d\d:\d\d""").matches(v.footer))
    }

    @Test fun `a tie shows as a range and the zone uses its lower end`() {
        // Two others level with the owner (759): the game breaks ties by destruction, which the API lacks.
        val others = group.members.filter { it.playerTag != tag }.sortedBy { it.leagueTrophies }
        val tied = group.copy(members = group.members.map { m ->
            if (m.playerTag == others[0].playerTag || m.playerTag == others[1].playerTag) m.copy(leagueTrophies = 759) else m
        })
        val s = RankedView.build("Kuswa", refresh(group = encode(tied)).cache, true, now).stats!!
        assertEquals(8, s.rank)
        assertEquals(2, s.tiedWith)
        assertEquals(10, s.worstRank)
        assertEquals("#8–10", s.rankText)
        assertEquals("#8–10 of 100", s.rankOfText)
        // Electro 33 promotes 15: #8–10 is still surely up.
        assertEquals(RankedZone.PROMOTE, s.zone)

        // Tied across the promotion line (#15–16): not promoted for sure, so no green arrow.
        val atLine = group.members.sortedByDescending { it.leagueTrophies }
        val me = atLine.first { it.playerTag == tag }
        val line = group.copy(members = atLine.mapIndexed { i, m ->
            when {
                m.playerTag == tag -> m.copy(leagueTrophies = 500)
                i < 15 && m.playerTag != me.playerTag -> m.copy(leagueTrophies = 900 - i)
                i == 15 -> m.copy(leagueTrophies = 500)
                else -> m.copy(leagueTrophies = 400 - i)
            }
        })
        val l = RankedView.build("Kuswa", refresh(group = encode(line)).cache, true, now).stats!!
        assertEquals("#15–16", l.rankText)
        assertEquals(RankedZone.STAY, l.zone)
    }

    /** The group as [who] sees it: their logs, [n] attacks at [destruction]%. */
    private fun asSeenBy(g: LeagueGroup, who: String, destruction: Int, n: Int) = g.copy(
        attackLogs = List(n) { i -> RankedBattle("#OPP$i", "Opp", 3, destruction, 30, "2026-12-0${1 + i % 5}T10:00:${10 + i}Z") },
        defenseLogs = emptyList(),
    ).also { require(it.members.any { m -> m.playerTag == who }) }

    @Test fun `ties are broken like the game from the tied players' own logs`() {
        // Two others level with the owner on 759: the game puts higher average attack destruction first.
        val others = group.members.filter { it.playerTag != tag && it.attacks >= 3 }.sortedBy { it.leagueTrophies }.take(2)
        val tied = group.copy(members = group.members.map { m -> if (m in others) m.copy(leagueTrophies = 759) else m })
        val me = tied.members.first { it.playerTag == tag }
        val (better, worse) = tied.members.filter { it.playerTag == others[0].playerTag || it.playerTag == others[1].playerTag }
        val mine = asSeenBy(tied, tag, 90, me.attacks)
        val path = { t: String -> CocPaths.rankedGroup(player.currentLeagueGroupTag!!, player.currentLeagueSeasonId!!, t) }
        fun run(betterLogs: Int) = runBlocking {
            val api = FakeApi(mapOf(
                CocPaths.player(tag) to ApiResponse.Ok(playerJson),
                path(tag) to ApiResponse.Ok(encode(mine)),
                path(better.playerTag) to ApiResponse.Ok(encode(asSeenBy(tied, better.playerTag, 99, betterLogs))),
                path(worse.playerTag) to ApiResponse.Ok(encode(asSeenBy(tied, worse.playerTag, 60, worse.attacks))),
            ))
            val r = OnlineSync.refresh(api, tag, OnlineCache(), now, listOf(RankedStep))
            assertTrue(r.notes.toString(), r.notes.any { "tie with 2 looked up" in it })
            RankedView.build("Kuswa", r.cache, true, now).stats!!
        }
        val s = run(better.attacks)
        assertEquals(9, s.rank)
        assertEquals(0, s.tiedWith)
        assertEquals("#9 of 100", s.rankOfText)

        // The better player's log misses a battle: their average can't be trusted, so that tie stays a range.
        val partial = run(better.attacks - 1)
        assertEquals(8, partial.rank)
        assertEquals(1, partial.tiedWith)
        assertEquals("#8–9", partial.rankText)
    }

    @Test fun `tie break order`() {
        val me = TieBreak("#ME", 700, attackAvg = 98.78, defenseAvg = 95.5, attacksComplete = true, defensesComplete = false)
        // The owner's real tie (6 Dec 2026): 99.94% beats 98.78%, so the game put them above (#14, not #13).
        assertEquals(true, TieBreak("#X", 700, 99.94, 98.08, true, false).above(me))
        assertEquals(false, TieBreak("#X", 700, 97.0, 10.0, true, true).above(me))
        // Level on attacks: lower defense destruction wins, but only from complete logs.
        assertEquals(null, TieBreak("#X", 700, 98.78, 90.0, true, true).above(me))
        assertEquals(true, TieBreak("#X", 700, 98.78, 90.0, true, true).above(me.copy(defensesComplete = true)))
        assertEquals(null, TieBreak("#X", 700, 98.78, 95.5, true, true).above(me.copy(defensesComplete = true)))
    }

    @Test fun `everyone level is not shown as a tie`() {
        val level = group.copy(members = group.members.map { it.copy(leagueTrophies = 500) })
        val s = RankedView.build("Kuswa", refresh(group = encode(level)).cache, true, now).stats!!
        assertEquals(0, s.tiedWith)
        assertEquals("#1", s.rankText)
    }

    @Test fun `last five battles, newest first`() {
        val s = RankedView.build("Kuswa", refresh().cache, true, now).stats!!
        assertEquals(5, s.last.size)
        // 2026-12-05T18:39:46Z: a defense where the attacker got 2 stars, worth +10.
        assertEquals(RankedLine(false, "Player 42", 2, 10, 1_796_495_986L), s.last[0])
        assertEquals(listOf(false, false, false, true, true), s.last.map { it.attack })
        assertEquals(s.last.sortedByDescending { it.at }, s.last)
    }

    @Test fun `battles that fall off the API's log stay counted`() {
        val first = refresh().cache
        // The next response only lists the 3 newest attacks and 2 newest defenses.
        val cut = group.copy(attackLogs = group.attackLogs.sortedByDescending { it.at }.take(3), defenseLogs = group.defenseLogs.sortedByDescending { it.at }.take(2))
        val second = refresh(first, encode(cut), at = now + 1800).cache
        val s = RankedView.build("Kuswa", second, true, now + 1800).stats!!
        assertEquals("685", s.attackText)
        assertEquals("+74", s.defenseText)
        assertFalse(s.attacksPartial || s.defensesPartial)
    }

    @Test fun `fewer battles saved than played are marked with a tilde`() {
        val cut = group.copy(attackLogs = group.attackLogs.drop(8), defenseLogs = group.defenseLogs.drop(1))
        val s = RankedView.build("Kuswa", refresh(group = encode(cut)).cache, true, now).stats!!
        assertTrue(s.attacksPartial && s.defensesPartial)
        assertTrue(s.attackText.startsWith("~"))
        assertTrue(s.defenseText.startsWith("~+"))
        assertTrue(s.starsText(3).startsWith("~"))
        assertEquals(18, s.attacks) // the group's own count, not the 10 saved battles
    }

    @Test fun `a new season starts an empty log`() {
        val old = RankedLog(1, "#OLD", attacks = mapOf("x" to RankedBattle("#X", "X", 3, 100, 40, "2026-11-01T00:00:00Z")))
        val merged = old.merge(player.currentLeagueSeasonId!!, player.currentLeagueGroupTag!!, group)
        assertEquals(18, merged.attacks.size)
        assertFalse("x" in merged.attacks)
        assertEquals(merged, RankedLog.decode(merged.encode()))
        // Merging the same group twice adds nothing: battles are keyed by opponent + time.
        assertEquals(merged, merged.merge(player.currentLeagueSeasonId!!, player.currentLeagueGroupTag!!, group))
    }

    @Test fun `not in a group, no key, not loaded`() {
        val unranked = playerJson.replace("\"currentLeagueGroupTag\": \"#G0001\",", "")
        val withGroup = refresh().cache
        val r = refresh(withGroup, player = unranked)
        assertNull(r.cache.doc(OnlineCache.RANKED_GROUP))
        assertEquals(RankedView.NOT_RANKED, RankedView.build("Kuswa", r.cache, true, now).message)
        assertEquals(RankedView.NO_KEY, RankedView.build("Kuswa", withGroup, false, now).message)
        assertEquals(RankedView.LOADING, RankedView.build("Kuswa", OnlineCache(), true, now).message)
    }

    @Test fun `a failed group call keeps the last group`() = runBlocking {
        val first = refresh().cache
        val api = FakeApi(mapOf(CocPaths.player(tag) to ApiResponse.Ok(playerJson), groupPath to ApiResponse.Error(ApiError.OFFLINE)))
        val r = OnlineSync.refresh(api, tag, first, now + 900, listOf(RankedStep))
        assertEquals(ApiError.OFFLINE, r.error)
        assertEquals("#8 of 100", RankedView.build("Kuswa", r.cache, true, now + 900).stats!!.rankOfText)
    }

    @Test fun `signed numbers`() {
        assertEquals("+74", RankedView.signed(74))
        assertEquals("−5", RankedView.signed(-5))
        assertEquals("0", RankedView.signed(0))
    }
}

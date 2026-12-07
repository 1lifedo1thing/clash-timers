package com.kuswa.clashtimer.online

import com.kuswa.clashtimer.core.SampleExports
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.2 part 5 against the captured API responses (`fixtures/api`, 6 Dec 2026): the clan (#C0001) is in CWL,
 * day 4 in war (39 : 38, the owner hasn't attacked yet), day 5 in preparation, days 1–3 over with a
 * 3-star attack each by the owner. `currentwar` says notInWar, as it does during CWL.
 */
class WarTest {
    private val tag = "#TEST007"
    private val clan = "#C0001"
    private fun fixture(name: String) =
        SampleExports.file("src/test/resources/fixtures/api/$name", "app/src/test/resources/fixtures/api/$name").readText()

    private val playerJson = fixture("player.json")
    private val day = (1..5).associateWith { fixture("cwl_war_day$it.json") }
    private val day4End = parseApiTime("20261206T205956.000Z")!!
    private val now = day4End - 5 * 3600

    /** Round r (0-based) has wars #W(4r+1)…#W(4r+4); ours is the third. */
    private fun cwlResponses(): Map<String, ApiResponse> {
        val other = """{"state":"inWar","clan":{"tag":"#X1"},"opponent":{"tag":"#X2"}}"""
        val m = HashMap<String, ApiResponse>()
        for (r in 0 until 5) for (i in 1..4) {
            val warTag = "#W" + (4 * r + i).toString().padStart(4, '0')
            m[CocPaths.cwlWar(warTag)] = ApiResponse.Ok(if (i == 3) day.getValue(r + 1) else other)
        }
        return m
    }

    private fun api(currentWar: ApiResponse = ApiResponse.Ok(fixture("currentwar.json")), group: ApiResponse = ApiResponse.Ok(fixture("cwl_leaguegroup.json")), player: String = playerJson) =
        FakeApi(mapOf(CocPaths.player(tag) to ApiResponse.Ok(player), CocPaths.currentWar(clan) to currentWar, CocPaths.leagueGroup(clan) to group) + cwlResponses())

    private fun refresh(api: FakeApi, previous: OnlineCache = OnlineCache(), at: Long = now) =
        runBlocking { OnlineSync.refresh(api, tag, previous, at, listOf(WarStep)) }

    @Test fun `CWL day 4 from the real wars`() {
        val r = refresh(api())
        assertNull(r.error)
        val s = WarView.build("Kuswa", r.cache, true, now).stats!!
        assertTrue(s.cwl)
        assertEquals("CWL · Day 4/7", s.titleText)
        assertEquals(WarView.Phase.IN_WAR, s.phase)
        assertEquals("In war · 5h left", s.stateText(now))
        // Our clan is the war's "opponent" side on day 4: the view puts it first.
        assertEquals("Clan 1", s.us.name)
        assertEquals("39 : 38", s.scoreText)
        assertEquals("45.7%", s.us.destructionText)
        assertEquals("44.0%", s.them.destructionText)
        assertTrue(s.leading)
        assertTrue(s.inLineup)
        assertEquals(0, s.myAttacks.size)
        assertEquals("Attacks 0/1", s.myAttacksText)
        assertEquals(30 - 14, s.clanAttacksLeft)
        assertEquals("Clan attacks 14/30", s.clanAttacksText)
        assertEquals("Clan defenses ${s.them.attacksUsed}/30", s.clanDefensesText)
        assertEquals(9, s.seasonStars) // 3 + 3 + 3 on days 1–3
        // Days 1–4 have started and I'm in each line-up: today's attack is still possible.
        assertEquals(12, s.seasonMax)
        assertEquals("Season 9/12", s.seasonText)
        assertEquals(28, s.attacks.size)
        assertEquals(s.attacks.sortedByDescending { it.order }, s.attacks)
    }

    @Test fun `each round is looked up once and finished wars are not fetched again`() {
        val first = api()
        val c1 = refresh(first).cache
        // player, currentwar, leaguegroup, then 3 wars per round (ours is the third) for 5 rounds.
        assertEquals(3 + 15, first.calls.size)
        val second = api()
        refresh(second, c1, now + 1800)
        // Days 1–3 have ended: only days 4 and 5 are fetched again.
        assertEquals(listOf(CocPaths.cwlWar("#W0015"), CocPaths.cwlWar("#W0019")), second.calls.drop(3))
    }

    @Test fun `phases move on locally between refreshes`() {
        val c = refresh(api()).cache
        // Day 4 over, day 5 not started: day 5 in preparation.
        val after = day4End + 60
        val s = WarView.build("K", c, true, after).stats!!
        assertEquals(5, s.day)
        assertEquals(WarView.Phase.PREPARATION, s.phase)
        assertEquals("Preparation · 2m", s.stateText(after)) // 85 s, rounded up
        // Day 5 started: in war.
        val start5 = parseApiTime("20261206T210221.000Z")!!
        assertEquals(WarView.Phase.IN_WAR, WarView.build("K", c, true, start5 + 10).stats!!.phase)
    }

    @Test fun `regular war, both attacks, result`() {
        val regular = day.getValue(1).replace("\"state\": \"warEnded\"", "\"state\": \"inWar\"").replaceFirst("\"teamSize\": 30,", "\"teamSize\": 30, \"attacksPerMember\": 2,")
        val c = refresh(api(currentWar = ApiResponse.Ok(regular))).cache
        assertNull(c.doc(OnlineCache.LEAGUE_GROUP))
        val at = parseApiTime("20261203T205932.000Z")!! - 3600
        val s = WarView.build("K", c, true, at).stats!!
        assertFalse(s.cwl)
        assertEquals("War", s.titleText)
        assertEquals("77 : 78", s.scoreText)
        assertEquals("Attacks 1/2", s.myAttacksText)
        assertEquals("Clan attacks 28/60", s.clanAttacksText)
        assertEquals(listOf(3), s.myAttacks.map { it.stars })
        assertEquals(60 - 28, s.clanAttacksLeft)
        assertNull(s.seasonStars)
        assertNull(s.seasonMax)
        // After the end time: lost on stars.
        val ended = WarView.build("K", c, true, at + 7200).stats!!
        assertEquals(WarView.Outcome.LOSE, ended.outcome)
        assertEquals("Ended · Defeat", ended.stateText(at + 7200))
        assertEquals(0, ended.myAttacksLeft)
    }

    @Test fun `private war log, not in a clan, not in war`() {
        val private = refresh(api(currentWar = ApiResponse.Error(ApiError.PRIVATE, 403)))
        assertNull(private.error) // a state to show, not a failed refresh
        assertEquals(WarView.PRIVATE, WarView.build("K", private.cache, true, now).message)

        val noClan = api(player = playerJson.replace("\"clan\":", "\"oldClan\":"))
        val r = refresh(noClan)
        assertEquals(1, noClan.calls.size)
        assertEquals(WarView.NOT_IN_CLAN, WarView.build("K", r.cache, true, now).message)

        val noCwl = refresh(api(group = ApiResponse.Error(ApiError.NOT_FOUND, 404))).cache
        assertEquals(WarView.NOT_IN_WAR, WarView.build("K", noCwl, true, now).message)
        assertEquals(WarView.NO_KEY, WarView.build("K", noCwl, false, now).message)
        assertEquals(WarView.LOADING, WarView.build("K", OnlineCache(), true, now).message)
    }

    @Test fun `a failed ranked lookup no longer hides the war or shows Loading forever`() {
        // The fake API has no ranked group (404). That error used to be hidden, and it also hid what came after.
        val r = runBlocking { OnlineSync.refresh(api(), tag, OnlineCache(), now, listOf(RankedStep, WarStep)) }
        assertEquals(ApiError.NOT_FOUND, r.error)
        assertEquals("not found", r.cache.error)
        assertTrue(r.notes.first(), r.notes.first().startsWith("ranked group not found (404)"))
        assertTrue(r.notes[1], r.notes[1].startsWith("war CWL 5 of 5 rounds found"))
        assertEquals("CWL · Day 4/7", WarView.build("K", r.cache, true, now).stats!!.titleText)
        assertEquals("not found", RankedView.build("K", r.cache, true, now).message)
        // Refreshed without an error, yet nothing to show: say so instead of "Loading…".
        val quiet = r.cache.copy(error = null, docs = r.cache.docs - OnlineCache.WAR - OnlineCache.LEAGUE_GROUP)
        assertEquals(WarView.NO_DATA, WarView.build("K", quiet, true, now).message)
        assertEquals(RankedView.NO_DATA, RankedView.build("K", quiet, true, now).message)
    }

    @Test fun `a new CWL season forgets the old rounds`() {
        val c = refresh(api()).cache
        val nextSeason = fixture("cwl_leaguegroup.json").replace("\"2026-12-01\"", "\"2027-01-01\"")
        val calls = api(group = ApiResponse.Ok(nextSeason))
        val r = refresh(calls, c, now + 600)
        assertEquals("2027-01-01", CwlIndex.decode(r.cache.doc(OnlineCache.CWL_INDEX))!!.season)
        assertEquals(3 + 15, calls.calls.size)
    }

    @Test fun `reminder two hours before the end, once`() {
        val from = day4End - WarNotices.WARN_SEC
        val c = refresh(api(), at = from - 60).cache
        val store = OnlineStore(mapOf(tag to c))
        val names = mapOf(tag to "Kuswa")
        assertEquals(from, WarNotices.alarmAt(store, names.keys, from - 60))
        assertTrue(WarNotices.check(store, names, from - 60).notices.isEmpty())

        val r = WarNotices.check(store, names, from + 30)
        assertEquals(listOf("War ends in 1h 59m, 1 attack left"), r.notices.map { it.title })
        assertEquals("Clan 1 vs Clan 202 · CWL day 4/7", r.notices.single().text)
        assertTrue(WarNotices.check(r.store, names, from + 90).notices.isEmpty())
        assertNull(WarNotices.alarmAt(r.store, names.keys, from + 90))
    }

    @Test fun `stale data asks for a refresh before warning`() {
        val from = day4End - WarNotices.WARN_SEC
        val c = refresh(api(), at = from - 3600).cache
        val store = OnlineStore(mapOf(tag to c))
        val names = mapOf(tag to "Kuswa")
        val waiting = WarNotices.check(store, names, from + 60)
        assertTrue(waiting.refresh)
        assertTrue(waiting.notices.isEmpty())
        assertEquals(from + WarNotices.WAIT_SEC, WarNotices.alarmAt(store, names.keys, from + 60))
        // No fresh data came: warn anyway.
        assertEquals(1, WarNotices.check(store, names, from + WarNotices.WAIT_SEC).notices.size)
    }

    @Test fun `time left`() {
        assertEquals("1d 3h", WarView.left(86_400 + 3 * 3600 + 59))
        assertEquals("1d", WarView.left(86_400))
        assertEquals("5h 12m", WarView.left(5 * 3600 + 12 * 60 + 30))
        assertEquals("2h", WarView.left(7200))
        assertEquals("42m", WarView.left(41 * 60 + 1))
        assertEquals("1m", WarView.left(0))
    }
}

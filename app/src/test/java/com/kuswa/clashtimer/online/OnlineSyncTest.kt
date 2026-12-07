package com.kuswa.clashtimer.online

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

/** Fake API: path → response. Unknown paths are 404. */
class FakeApi(private val responses: Map<String, ApiResponse>) : CocApi {
    val calls = mutableListOf<String>()
    override suspend fun get(path: String): ApiResponse {
        calls += path
        return responses[path] ?: ApiResponse.Error(ApiError.NOT_FOUND, 404)
    }
}

class OnlineSyncTest {
    private val tag = "#TEST007"
    private val playerJson = """{"tag":"#TEST007","name":"Kuswa","townHallLevel":18,"clan":{"tag":"#2ABC","name":"Clan","clanLevel":12},"newField":1}"""

    @Test fun `player is cached, name and clan parsed`() = runBlocking {
        val api = FakeApi(mapOf(CocPaths.player(tag) to ApiResponse.Ok(playerJson)))
        val r = OnlineSync.refresh(api, tag, OnlineCache(), 1000, emptyList())
        assertNull(r.error)
        assertEquals("Kuswa", r.player!!.name)
        assertEquals("#2ABC", r.cache.player!!.clan!!.tag)
        assertEquals(1000, r.cache.lastSuccessAt)
        assertEquals("updated 00:16", OnlineStatus.text(r.cache, 1300, ZoneOffset.UTC))
    }

    @Test fun `a failed refresh keeps the last good data and says why`() = runBlocking {
        val good = OnlineSync.refresh(FakeApi(mapOf(CocPaths.player(tag) to ApiResponse.Ok(playerJson))), tag, OnlineCache(), 1000, emptyList()).cache
        val r = OnlineSync.refresh(FakeApi(mapOf(CocPaths.player(tag) to ApiResponse.Error(ApiError.OFFLINE))), tag, good, 8200, emptyList())
        assertEquals(ApiError.OFFLINE, r.error)
        assertEquals(good.docs, r.cache.docs)
        assertEquals(8200, r.cache.lastAttemptAt)
        assertEquals("updated 00:16 · no internet", OnlineStatus.text(r.cache, 8200, ZoneOffset.UTC))
        assertEquals("no API key", OnlineStatus.text(OnlineCache(error = ApiError.NO_KEY.short), 0))
    }

    @Test fun `steps run after the player, private war log is not a refresh error`() = runBlocking {
        val api = FakeApi(mapOf(CocPaths.player(tag) to ApiResponse.Ok(playerJson)))
        val step = OnlineSync.OnlineStep { _, _, p, cache, now -> OnlineSync.StepResult(cache.with("x", p.clan!!.tag, now), ApiError.PRIVATE) }
        val r = OnlineSync.refresh(api, tag, OnlineCache(), 50, listOf(step))
        assertEquals("#2ABC", r.cache.doc("x"))
        assertNull(r.error)
    }

    @Test fun `staleness and footer edges`() {
        val c = OnlineCache(lastAttemptAt = 1000, lastSuccessAt = 1000)
        assertEquals(false, c.isStale(1000 + 600))
        assertEquals(true, c.isStale(1000 + 601))
        // The footer is a clock time: it only changes at midnight (today's time gets a day name).
        assertEquals(86_400L, OnlineStatus.nextEdge(c, 1010, ZoneOffset.UTC))
        assertEquals(2 * 86_400L, OnlineStatus.nextEdge(c, 86_400 + 5, ZoneOffset.UTC))
        assertNull(OnlineStatus.nextEdge(OnlineCache(), 1010, ZoneOffset.UTC))
    }

    @Test fun `footer clock time for today, this week and older`() {
        val pkt = ZoneId.of("Asia/Karachi")
        val at = 1_796_569_920L // Sun 6 Dec 2026 15:12 UTC = 20:12 PKT
        val c = OnlineCache(lastAttemptAt = at, lastSuccessAt = at)
        assertEquals("updated 20:12", OnlineStatus.text(c, at + 55 * 60, pkt))
        assertEquals("updated Sun 20:12", OnlineStatus.text(c, at + 86_400, pkt))
        assertEquals("updated 6 Dec", OnlineStatus.text(c, at + 8 * 86_400, pkt))
    }

    @Test fun `refresh is due one interval after the last attempt, never under 15 min`() {
        val c = OnlineCache(lastAttemptAt = 1000, lastSuccessAt = 900)
        assertEquals(1000 + 30 * 60L, OnlineRefresher.dueAt(c, 30))
        assertEquals(1000 + 15 * 60L, OnlineRefresher.dueAt(c, 5))
        assertEquals(30 * 60L, OnlineRefresher.dueAt(OnlineCache(), 30))
    }
}

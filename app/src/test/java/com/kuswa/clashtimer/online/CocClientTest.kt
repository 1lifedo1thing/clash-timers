package com.kuswa.clashtimer.online

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 1.2 part 3: the API client against a local mock server (no network). */
class CocClientTest {
    private lateinit var server: MockWebServer
    private val pauses = mutableListOf<Long>()
    private fun client(key: String? = "secret-key") =
        CocClient(key = { key }, baseUrl = server.url("/v1").toString(), pause = { pauses += it })

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() = server.shutdown()

    @Test fun `tags are normalized and url-encoded, key goes in the header`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"tag":"#TEST007"}"""))
        val r = client().get(CocPaths.player("test007"))
        assertEquals(ApiResponse.Ok("""{"tag":"#TEST007"}"""), r)
        val req = server.takeRequest()
        assertEquals("/v1/players/%23TEST007", req.path)
        assertEquals("#G0Y", CocClient.normalizeTag(" gOy"))
        assertEquals("Bearer secret-key", req.getHeader("Authorization"))
    }

    @Test fun `no key means no request`() = runBlocking {
        assertEquals(ApiResponse.Error(ApiError.NO_KEY), client(key = " ").get("/players/x"))
        assertEquals(0, server.requestCount)
    }

    @Test fun `429 and 5xx back off and retry`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "3"))
        server.enqueue(MockResponse().setResponseCode(502))
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setBody("{}"))
        assertEquals(ApiResponse.Ok("{}"), client().get("/clans/x"))
        assertEquals(listOf(3_000L, 2_000L, 4_000L), pauses) // Retry-After wins, then 1 s << attempt
        assertEquals(4, server.requestCount)
    }

    @Test fun `gives up after three retries`() = runBlocking {
        repeat(5) { server.enqueue(MockResponse().setResponseCode(503)) }
        assertEquals(ApiResponse.Error(ApiError.MAINTENANCE, 503), client().get("/clans/x"))
        assertEquals(4, server.requestCount)
    }

    @Test fun `403 and 404 are not retried, and errors never contain the key`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"reason":"accessDenied.invalidIp","message":"Invalid authorization: API key does not allow access from IP 1.2.3.4"}"""))
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"reason":"accessDenied","message":"privateWarLog"}"""))
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"reason":"notFound"}"""))
        val a = client().get("/a"); val b = client().get("/b"); val c = client().get("/c")
        assertEquals(ApiResponse.Error(ApiError.KEY_REJECTED, 403), a)
        assertEquals(ApiResponse.Error(ApiError.PRIVATE, 403), b)
        assertEquals(ApiResponse.Error(ApiError.NOT_FOUND, 404), c)
        assertTrue(pauses.isEmpty())
        assertFalse(listOf(a, b, c).any { it.toString().contains("secret-key") })
    }

    @Test fun `network failure is offline after retries`() = runBlocking {
        server.shutdown()
        val r = CocClient(key = { "k" }, baseUrl = "http://127.0.0.1:1/v1", pause = { pauses += it }).get("/x")
        assertEquals(ApiResponse.Error(ApiError.OFFLINE), r)
        assertEquals(3, pauses.size)
    }
}

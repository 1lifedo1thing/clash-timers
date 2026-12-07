package com.kuswa.clashtimer.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * The official Clash of Clans API, through the RoyaleAPI proxy (the key is created for the proxy's IP).
 * Only GETs. The key travels in the Authorization header and is never logged, cached or put in an error.
 */
interface CocApi {
    /** GET [path] (e.g. `/players/%23ABC`); never throws. */
    suspend fun get(path: String): ApiResponse
}

sealed interface ApiResponse {
    data class Ok(val json: String) : ApiResponse
    data class Error(val reason: ApiError, val httpCode: Int? = null) : ApiResponse
}

/** Why a call failed, as a short footer text. */
enum class ApiError(val short: String) {
    NO_KEY("no API key"),
    KEY_REJECTED("API key rejected"),
    NOT_FOUND("not found"),
    PRIVATE("war log is private"),
    RATE_LIMITED("rate limited"),
    MAINTENANCE("maintenance"),
    SERVER("server error"),
    OFFLINE("no internet"),
    BAD_DATA("bad response"),
}

class CocClient(
    private val key: () -> String?,
    private val baseUrl: String = BASE_URL,
    private val http: OkHttpClient = defaultHttp,
    /** Waits between retries; replaced in tests. */
    private val pause: suspend (Long) -> Unit = { delay(it) },
) : CocApi {

    override suspend fun get(path: String): ApiResponse {
        val k = key()?.trim()?.takeIf { it.isNotEmpty() } ?: return ApiResponse.Error(ApiError.NO_KEY)
        var attempt = 0
        while (true) {
            val result = once(path, k)
            val retryable = result is Attempt.Retry && attempt < MAX_RETRIES
            if (!retryable) return result.response
            // Backoff on 429 / 5xx / network errors: 1 s, 2 s, 4 s, or the server's Retry-After (max 30 s).
            pause(((result as Attempt.Retry).retryAfterMs ?: (1_000L shl attempt)).coerceAtMost(30_000L))
            attempt++
        }
    }

    private sealed interface Attempt {
        val response: ApiResponse
        data class Done(override val response: ApiResponse) : Attempt
        data class Retry(override val response: ApiResponse, val retryAfterMs: Long?) : Attempt
    }

    private suspend fun once(path: String, key: String): Attempt = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + path)
            .header("Authorization", "Bearer $key")
            .header("Accept", "application/json")
            .build()
        try {
            http.newCall(request).execute().use { r ->
                val body = r.body?.string().orEmpty()
                val retryAfter = r.header("Retry-After")?.toLongOrNull()?.times(1000)
                when {
                    r.isSuccessful -> Attempt.Done(ApiResponse.Ok(body))
                    r.code == 403 && body.contains("accessDenied.invalidIp") -> Attempt.Done(ApiResponse.Error(ApiError.KEY_REJECTED, 403))
                    r.code == 403 && body.contains("privateWarLog") -> Attempt.Done(ApiResponse.Error(ApiError.PRIVATE, 403))
                    r.code == 401 || r.code == 403 -> Attempt.Done(ApiResponse.Error(ApiError.KEY_REJECTED, r.code))
                    r.code == 404 -> Attempt.Done(ApiResponse.Error(ApiError.NOT_FOUND, 404))
                    r.code == 429 -> Attempt.Retry(ApiResponse.Error(ApiError.RATE_LIMITED, 429), retryAfter)
                    r.code == 503 -> Attempt.Retry(ApiResponse.Error(ApiError.MAINTENANCE, 503), retryAfter)
                    r.code >= 500 -> Attempt.Retry(ApiResponse.Error(ApiError.SERVER, r.code), retryAfter)
                    else -> Attempt.Done(ApiResponse.Error(ApiError.SERVER, r.code))
                }
            }
        } catch (e: IOException) {
            Attempt.Retry(ApiResponse.Error(ApiError.OFFLINE), null)
        }
    }

    companion object {
        const val BASE_URL = "https://cocproxy.royaleapi.dev/v1"
        const val MAX_RETRIES = 3

        /** Shared with the league icon download ([TierIcons]). */
        internal val defaultHttp: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .callTimeout(40, TimeUnit.SECONDS)
                .build()
        }

        /** `#test007` / `TEST007` / `#TESTO07` → `#TEST007` (tags never contain the letter O). */
        fun normalizeTag(tag: String): String = "#" + tag.trim().trimStart('#').uppercase().replace('O', '0')

        /** `#TEST007` → `%23TEST007`, for a path segment. */
        fun encodeTag(tag: String): String = URLEncoder.encode(normalizeTag(tag), "UTF-8")
    }
}

/** API paths used by the app (see api_notes.md). */
object CocPaths {
    fun player(tag: String) = "/players/${CocClient.encodeTag(tag)}"
    fun clan(tag: String) = "/clans/${CocClient.encodeTag(tag)}"
    fun currentWar(clanTag: String) = "/clans/${CocClient.encodeTag(clanTag)}/currentwar"
    fun leagueGroup(clanTag: String) = "/clans/${CocClient.encodeTag(clanTag)}/currentwar/leaguegroup"
    fun cwlWar(warTag: String) = "/clanwarleagues/wars/${CocClient.encodeTag(warTag)}"

    /** This week's Ranked group; HTTP 400 without the playerTag parameter. */
    fun rankedGroup(groupTag: String, seasonId: Long, playerTag: String) =
        "/leaguegroup/${CocClient.encodeTag(groupTag)}/$seasonId?playerTag=${CocClient.encodeTag(playerTag)}"
}

package com.kuswa.clashtimer.online

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Lenient JSON for API responses: unknown fields are ignored, so new API fields never break parsing. */
internal val ApiJson = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

/** One cached API response (raw JSON, re-parsed on render so parser fixes apply to cached data). */
@Serializable
data class CachedDoc(val json: String, val at: Long)

/**
 * The last good online data of one account, plus the last error. A failed refresh keeps the previous
 * documents, so the widgets keep showing them ("updated 2h ago · no internet").
 */
@Serializable
data class OnlineCache(
    /** Raw responses by key: [PLAYER], [WAR], [LEAGUE_GROUP], `cwl:<warTag>`, … */
    val docs: Map<String, CachedDoc> = emptyMap(),
    val lastAttemptAt: Long = 0,
    val lastSuccessAt: Long = 0,
    /** Short reason of the last failed refresh ([ApiError.short]); null after a good one. */
    val error: String? = null,
    /** Wars already warned about ("War ends in 2h"), newest last ([WarNotices]). */
    val warNotified: List<String> = emptyList(),
) {
    fun doc(key: String): String? = docs[key]?.json

    val player: PlayerSummary? get() = doc(PLAYER)?.let { runCatching { ApiJson.decodeFromString(PlayerSummary.serializer(), it) }.getOrNull() }

    fun with(key: String, json: String, now: Long) = copy(docs = docs + (key to CachedDoc(json, now)))

    /** Older than [maxAgeSec] since the last attempt (good or not): time for a refresh on unlock / app open. */
    fun isStale(now: Long, maxAgeSec: Long = STALE_SEC): Boolean = now - lastAttemptAt > maxAgeSec

    companion object {
        const val PLAYER = "player"
        const val WAR = "war"
        const val LEAGUE_GROUP = "leaguegroup"
        /** This week's Ranked group (raw API JSON). */
        const val RANKED_GROUP = "ranked_group"
        /** The app's own season log of Ranked battles ([RankedLog]), not an API response. */
        const val RANKED_LOG = "ranked_log"
        /** Tie-breaks for the players level with the owner on trophies ([RankedTies]), not an API response. */
        const val RANKED_TIES = "ranked_ties"
        /** Present (any value) while the clan's war log is private. */
        const val WAR_PRIVATE = "war_private"
        /** The app's [CwlIndex] for this CWL season, not an API response. */
        const val CWL_INDEX = "cwl_index"
        const val CWL_WAR_PREFIX = "cwl:"
        fun cwlWar(warTag: String) = CWL_WAR_PREFIX + warTag
        const val STALE_SEC = 10 * 60L
    }
}

/** Online data of every account, keyed by village tag (DataStore `online_json`). */
@Serializable
data class OnlineStore(val byTag: Map<String, OnlineCache> = emptyMap()) {
    fun of(tag: String?): OnlineCache = tag?.let(byTag::get) ?: OnlineCache()

    fun encode(): String = ApiJson.encodeToString(serializer(), this)

    companion object {
        fun decode(text: String?): OnlineStore =
            text?.let { runCatching { ApiJson.decodeFromString(serializer(), it) }.getOrNull() } ?: OnlineStore()
    }
}

/** The parts of `/players/{tag}` the app needs everywhere (parts 4 and 5 read more from the raw doc). */
@Serializable
data class PlayerSummary(
    val tag: String = "",
    val name: String = "",
    val townHallLevel: Int? = null,
    val clan: ClanRef? = null,
    /** Home and builder base troops, squads included, in the order the API lists them (1.2, [com.kuswa.clashtimer.core.SquadNames]). */
    val troops: List<com.kuswa.clashtimer.core.SquadNames.ApiTroop> = emptyList(),
)

@Serializable
data class ClanRef(val tag: String = "", val name: String = "", @SerialName("clanLevel") val level: Int? = null)

/**
 * Footer text for online widgets: `updated 20:12`, `updated Sat 20:12 · no internet`, or just the error.
 * A clock time, not "5m ago": relative text is only true while the widget keeps being redrawn, and a phone
 * that held back the app's alarms left "updated just now" on screen for an hour (owner's phone, 6 Dec 2026).
 */
object OnlineStatus {
    private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    /** English day and month names: the widget font only has Latin letters. */
    private val DAY_CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH)
    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    fun text(cache: OnlineCache, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (cache.lastSuccessAt == 0L) return cache.error ?: "not loaded yet"
        val at = "updated " + at(cache.lastSuccessAt, now, zone)
        return cache.error?.let { "$at · $it" } ?: at
    }

    /** `20:12` today, `Sat 20:12` within the last week, `28 Nov` before that. */
    fun at(sec: Long, now: Long, zone: ZoneId): String {
        val t = Instant.ofEpochSecond(sec).atZone(zone)
        val days = ChronoUnit.DAYS.between(t.toLocalDate(), Instant.ofEpochSecond(now).atZone(zone).toLocalDate())
        return when {
            days <= 0 -> CLOCK
            days < 7 -> DAY_CLOCK
            else -> DATE
        }.format(t)
    }

    /** Next time (epoch s) the footer's text changes: the next local midnight (the time gets a day name). */
    fun nextEdge(cache: OnlineCache, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (cache.lastSuccessAt == 0L) return null
        return Instant.ofEpochSecond(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toEpochSecond()
    }
}

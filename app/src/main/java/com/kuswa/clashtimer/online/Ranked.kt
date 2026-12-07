package com.kuswa.clashtimer.online

import kotlinx.serialization.Serializable
import java.time.Instant

/*
 * Ranked (1.2 part 4). Confirmed with the real API (api_notes.md):
 * - `/players/{tag}` → `leagueTier {id, name, iconUrls}`, `currentLeagueGroupTag`, `currentLeagueSeasonId`.
 * - `/leaguegroup/{groupTag}/{seasonId}?playerTag={tag}` → `members[]` (100 players: `leagueTrophies` and
 *   win/lose counts, no rank field) and the asked player's `attackLogs[]` / `defenseLogs[]` (opponent, stars,
 *   destruction, `trophies`, `creationTime`). Without `playerTag` the call fails with HTTP 400.
 * - The group's totals: attack log trophies + defense log trophies = the player's `leagueTrophies`
 *   (export of 6 Dec 2026: 685 + 74 = 759). Defense trophies are positive: what defending earned.
 */

@Serializable
data class IconUrls(val tiny: String? = null, val small: String? = null, val medium: String? = null, val large: String? = null) {
    /** The biggest the API gives (the widget scales it down). */
    val best: String? get() = large ?: medium ?: small ?: tiny
}

@Serializable
data class LeagueTier(val id: Int = 0, val name: String = "", val iconUrls: IconUrls? = null)

/** The Ranked parts of `/players/{tag}`. */
@Serializable
data class RankedPlayer(
    val tag: String = "",
    val name: String = "",
    val townHallLevel: Int = 0,
    val leagueTier: LeagueTier? = null,
    val currentLeagueGroupTag: String? = null,
    val currentLeagueSeasonId: Long? = null,
)

@Serializable
data class GroupMember(
    val playerTag: String = "",
    val playerName: String = "",
    val leagueTrophies: Int = 0,
    val attackWinCount: Int = 0,
    val attackLoseCount: Int = 0,
    val defenseWinCount: Int = 0,
    val defenseLoseCount: Int = 0,
) {
    val attacks: Int get() = attackWinCount + attackLoseCount
    val defenses: Int get() = defenseWinCount + defenseLoseCount
}

@Serializable
data class RankedBattle(
    val opponentPlayerTag: String = "",
    val opponentName: String = "",
    val stars: Int = 0,
    val destructionPercentage: Int = 0,
    val trophies: Int = 0,
    /** `2026-12-03T11:41:46Z`. */
    val creationTime: String = "",
) {
    /** Stable across refreshes: the same battle always has the same opponent and time. */
    val id: String get() = "$opponentPlayerTag@$creationTime"
    val at: Long get() = runCatching { Instant.parse(creationTime).epochSecond }.getOrDefault(0L)
}

@Serializable
data class LeagueGroup(
    val members: List<GroupMember> = emptyList(),
    val attackLogs: List<RankedBattle> = emptyList(),
    val defenseLogs: List<RankedBattle> = emptyList(),
)

/**
 * Every battle seen this season, kept by [RankedBattle.id], so the totals stay whole if the API's logs
 * ever get cut short. A new season (or group) starts an empty log.
 */
@Serializable
data class RankedLog(
    val seasonId: Long = 0,
    val groupTag: String = "",
    val attacks: Map<String, RankedBattle> = emptyMap(),
    val defenses: Map<String, RankedBattle> = emptyMap(),
) {
    fun merge(seasonId: Long, groupTag: String, group: LeagueGroup): RankedLog {
        val base = if (seasonId == this.seasonId && groupTag == this.groupTag) this else RankedLog(seasonId, groupTag)
        return base.copy(
            attacks = base.attacks + group.attackLogs.associateBy { it.id },
            defenses = base.defenses + group.defenseLogs.associateBy { it.id },
        )
    }

    fun encode(): String = ApiJson.encodeToString(serializer(), this)

    companion object {
        fun decode(json: String?): RankedLog? = json?.let { runCatching { ApiJson.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

/**
 * One player's tie-break numbers. Players level on trophies are ordered by the game by (1) higher average
 * destruction per attack, (2) lower average destruction per defense, (3) shorter average attack time. The API
 * has (1) and (2) in each player's own logs (asked with `playerTag` = that player); (3) isn't in it.
 * An average counts only when the logs hold every battle the group counts ([attacksComplete]).
 */
@Serializable
data class TieBreak(
    val tag: String = "",
    val trophies: Int = 0,
    val attackAvg: Double? = null,
    val defenseAvg: Double? = null,
    val attacksComplete: Boolean = false,
    val defensesComplete: Boolean = false,
) {
    /** True if this player ranks above [other], false if below, null when the API can't tell. */
    fun above(other: TieBreak): Boolean? {
        val attack = compare(attackAvg, other.attackAvg, attacksComplete && other.attacksComplete) ?: return null
        if (attack != 0) return attack > 0
        // Lower defense destruction is better: compared the other way round.
        val defense = compare(other.defenseAvg, defenseAvg, defensesComplete && other.defensesComplete) ?: return null
        if (defense != 0) return defense > 0
        return null // level on both: the game goes on to attack time, which the API doesn't give
    }

    companion object {
        private const val EPS = 1e-9

        /** 1 if [x] is higher, -1 if lower, 0 if equal (or neither has battles), null when unknown. */
        private fun compare(x: Double?, y: Double?, complete: Boolean): Int? = when {
            x == null && y == null -> 0
            x == null || y == null || !complete -> null
            kotlin.math.abs(x - y) < EPS -> 0
            x > y -> 1
            else -> -1
        }

        fun of(member: GroupMember, group: LeagueGroup): TieBreak = TieBreak(
            tag = member.playerTag,
            trophies = member.leagueTrophies,
            attackAvg = group.attackLogs.takeIf { it.isNotEmpty() }?.map { it.destructionPercentage }?.average(),
            defenseAvg = group.defenseLogs.takeIf { it.isNotEmpty() }?.map { it.destructionPercentage }?.average(),
            attacksComplete = group.attackLogs.size >= member.attacks,
            defensesComplete = group.defenseLogs.size >= member.defenses,
        )
    }
}

/** The owner's and the tied players' [TieBreak]s from one refresh ([RankedStep]). */
@Serializable
data class RankedTies(val seasonId: Long = 0, val groupTag: String = "", val players: List<TieBreak> = emptyList()) {
    fun encode(): String = ApiJson.encodeToString(serializer(), this)

    companion object {
        /** More tied players than this are left as a range: each one costs an API call. */
        const val MAX_LOOKUPS = 5

        fun decode(json: String?): RankedTies? = json?.let { runCatching { ApiJson.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

/** One line of the "last battles" list. */
data class RankedLine(val attack: Boolean, val opponent: String, val stars: Int, val trophies: Int, val at: Long)

/** What the Ranked widget shows for one account. */
data class RankedView(
    val name: String,
    /** Null = there is nothing to show; [message] says why. */
    val stats: Stats?,
    val message: String?,
    /** `updated 5m ago`, `updated 2h ago · no internet`. */
    val footer: String,
    val hasKey: Boolean,
) {
    data class Stats(
        val tierId: Int,
        val tierName: String,
        val tierIconUrl: String?,
        /** 1 = top of the group, ties broken like the game ([TieBreak]); the best place when still tied ([tiedWith]). */
        val rank: Int,
        val groupSize: Int,
        val trophies: Int,
        val attackTrophies: Int,
        val defenseTrophies: Int,
        val attacks: Int,
        val defenses: Int,
        /** Fewer battles saved than the group says were played: the totals are a lower bound ("~"). */
        val attacksPartial: Boolean,
        val defensesPartial: Boolean,
        /** Defenses by stars the attacker got: index 0..3. */
        val defenseStars: List<Int>,
        /** Newest first, at most [LAST_BATTLES]. */
        val last: List<RankedLine>,
        /** Promote / stay / demote at this rank ([RankedZones]); null = unknown league or no battles yet. */
        val zone: RankedZone? = null,
        /** When this Ranked week ends (epoch s), 0 = unknown. See [weekEnd]. */
        val endsAt: Long = 0,
        /** Seconds left in the week when the view was built. */
        val secondsLeft: Long = 0,
        /**
         * Players level on trophies whose order the API can't settle ([TieBreak]: a failed lookup, logs missing
         * battles, or level on both averages). Shown as a range: `#13–14`. Usually 0.
         */
        val tiedWith: Int = 0,
    ) {
        /** The lowest place a tie can give. */
        val worstRank: Int get() = rank + tiedWith
        /** `15h 20m left`, `1d 4h left`, `Week over`; empty when unknown. */
        val weekLeftText: String get() = when {
            endsAt <= 0 -> ""
            secondsLeft <= 0 -> "Week over"
            else -> "${WarView.left(secondsLeft)} left"
        }

        /** For the footer: `ends in 15h 20m`, `week over`; empty when unknown. */
        val weekEndsText: String get() = when {
            endsAt <= 0 -> ""
            secondsLeft <= 0 -> "week over"
            else -> "ends in ${WarView.left(secondsLeft)}"
        }

        /** Next time (epoch s) [weekLeftText] changes: the minute (or the hour, a day or more out). */
        fun nextEdge(now: Long): Long? {
            if (endsAt <= 0 || now >= endsAt) return null
            val left = endsAt - now
            val step = if (left >= 86_400) 3600 else 60
            return now + (left % step) + 1
        }

        val rankText: String get() = if (tiedWith > 0) "#$rank–$worstRank" else "#$rank"
        val rankOfText: String get() = "$rankText of $groupSize"
        val attackText: String get() = (if (attacksPartial) "~" else "") + attackTrophies
        /** Signed, as the API gives it: `+74`. */
        val defenseText: String get() = (if (defensesPartial) "~" else "") + signed(defenseTrophies)
        fun starsText(stars: Int): String = (if (defensesPartial) "~" else "") + defenseStars[stars]
    }

    companion object {
        const val LAST_BATTLES = 5
        const val NO_KEY = "Add your API key in the app (Online tab)"
        const val LOADING = "Loading ranked data…"
        /** Refreshed, yet no group to show: the reason is in the app's sync log. */
        const val NO_DATA = "No ranked data yet (see the sync log in the app)"
        const val NOT_RANKED = "Not in a Ranked group this week"
        const val WEEK_SEC = 7 * 86_400L

        /**
         * The week's end. The API has no end time, but `currentLeagueSeasonId` is the week's start in epoch
         * seconds (Monday 05:00 UTC: 1796014800 = 30 Nov 2026), and the battles of the previous week stop just
         * before the next Monday 05:00 (last one 23 Nov 04:26 UTC). So a week ends 7 days after its id.
         */
        fun weekEnd(seasonId: Long?): Long = if (seasonId != null && seasonId > 1_000_000_000L) seasonId + WEEK_SEC else 0

        fun signed(n: Int): String = if (n > 0) "+$n" else if (n < 0) "−${-n}" else "0"

        /** Builds the view from the account's cached documents. Pure: unit tested with the captured fixtures. */
        fun build(name: String, cache: OnlineCache, hasKey: Boolean, now: Long): RankedView {
            val footer = OnlineStatus.text(cache, now)
            if (!hasKey) return RankedView(name, null, NO_KEY, footer, false)
            val player = cache.doc(OnlineCache.PLAYER)?.let { runCatching { ApiJson.decodeFromString(RankedPlayer.serializer(), it) }.getOrNull() }
                ?: return RankedView(name, null, cache.error ?: if (cache.lastSuccessAt == 0L) LOADING else NO_DATA, footer, true)
            val group = cache.doc(OnlineCache.RANKED_GROUP)?.let { runCatching { ApiJson.decodeFromString(LeagueGroup.serializer(), it) }.getOrNull() }
            val me = group?.members?.firstOrNull { CocClient.normalizeTag(it.playerTag) == CocClient.normalizeTag(player.tag) }
            if (player.currentLeagueGroupTag == null || group == null || me == null) {
                val why = if (player.currentLeagueGroupTag == null) NOT_RANKED else cache.error ?: if (cache.lastSuccessAt == 0L) LOADING else NO_DATA
                return RankedView(name, null, why, footer, true)
            }
            val log = RankedLog.decode(cache.doc(OnlineCache.RANKED_LOG))
                ?.takeIf { it.seasonId == player.currentLeagueSeasonId && it.groupTag == player.currentLeagueGroupTag }
                ?: RankedLog().merge(player.currentLeagueSeasonId ?: 0, player.currentLeagueGroupTag, group)
            val attacks = log.attacks.values
            val defenses = log.defenses.values
            val stars = MutableList(4) { 0 }
            defenses.forEach { stars[it.stars.coerceIn(0, 3)]++ }
            val tier = player.leagueTier
            val last = (attacks.map { RankedLine(true, it.opponentName, it.stars, it.trophies, it.at) } +
                defenses.map { RankedLine(false, it.opponentName, it.stars, it.trophies, it.at) })
                .sortedByDescending { it.at }
                .take(LAST_BATTLES)
            val tierId = tier?.id ?: 0
            // Everyone level (nobody has played yet) is no tie worth showing.
            val level = group.members.filter { it.leagueTrophies == me.leagueTrophies && it.playerTag != me.playerTag }
                .takeIf { it.size < group.members.size - 1 }.orEmpty()
            // Ties broken like the game where the tied players' logs tell; the rest stay a range.
            val ties = RankedTies.decode(cache.doc(OnlineCache.RANKED_TIES))
                ?.takeIf { it.seasonId == player.currentLeagueSeasonId && it.groupTag == player.currentLeagueGroupTag }
                ?.players?.filter { it.trophies == me.leagueTrophies }?.associateBy { CocClient.normalizeTag(it.tag) }.orEmpty()
            val mine = ties[CocClient.normalizeTag(me.playerTag)]
            val verdicts = level.map { o -> mine?.let { m -> ties[CocClient.normalizeTag(o.playerTag)]?.above(m) } }
            val rank = 1 + group.members.count { it.leagueTrophies > me.leagueTrophies } + verdicts.count { it == true }
            val tiedWith = verdicts.count { it == null }
            // Before anyone has played, everyone ties for #1: no zone yet.
            val played = me.attacks + me.defenses > 0 || attacks.isNotEmpty() || defenses.isNotEmpty()
            val stats = Stats(
                tierId = tierId,
                tierName = tier?.name.orEmpty(),
                tierIconUrl = tier?.iconUrls?.best,
                rank = rank,
                groupSize = group.members.size,
                trophies = me.leagueTrophies,
                attackTrophies = attacks.sumOf { it.trophies },
                defenseTrophies = defenses.sumOf { it.trophies },
                attacks = maxOf(me.attacks, attacks.size),
                defenses = maxOf(me.defenses, defenses.size),
                attacksPartial = attacks.size < me.attacks,
                defensesPartial = defenses.size < me.defenses,
                defenseStars = stars,
                last = last,
                // From the lowest place a tie can give: "promote" only when the tie-break can't take it away.
                zone = if (played) RankedZones.zone(tierId, rank + tiedWith, group.members.size, player.townHallLevel) else null,
                endsAt = weekEnd(player.currentLeagueSeasonId),
                secondsLeft = (weekEnd(player.currentLeagueSeasonId) - now).coerceAtLeast(0),
                tiedWith = tiedWith,
            )
            return RankedView(name, stats, null, footer, true)
        }
    }
}

/** Fetches this week's Ranked group after `/players` and adds its battles to the season log. */
object RankedStep : OnlineSync.OnlineStep {
    override suspend fun run(api: CocApi, tag: String, player: PlayerSummary, cache: OnlineCache, now: Long): OnlineSync.StepResult {
        val ranked = cache.doc(OnlineCache.PLAYER)?.let { runCatching { ApiJson.decodeFromString(RankedPlayer.serializer(), it) }.getOrNull() }
        val groupTag = ranked?.currentLeagueGroupTag
        val season = ranked?.currentLeagueSeasonId
        // Not in a Ranked group (e.g. unranked): nothing to fetch, and an old group must not show.
        if (groupTag == null || season == null) {
            val why = if (ranked == null) "player data unreadable" else "not in a ranked group"
            return OnlineSync.StepResult(cache.copy(docs = cache.docs - OnlineCache.RANKED_GROUP), note = why)
        }
        return when (val r = api.get(CocPaths.rankedGroup(groupTag, season, tag))) {
            is ApiResponse.Error -> OnlineSync.StepResult(cache, r.reason, "group ${r.reason.short}${r.httpCode?.let { " ($it)" } ?: ""}")
            is ApiResponse.Ok -> {
                val group = runCatching { ApiJson.decodeFromString(LeagueGroup.serializer(), r.json) }.getOrNull()
                    ?: return OnlineSync.StepResult(cache, ApiError.BAD_DATA, "group unreadable")
                val log = (RankedLog.decode(cache.doc(OnlineCache.RANKED_LOG)) ?: RankedLog()).merge(season, groupTag, group)
                var next = cache.with(OnlineCache.RANKED_GROUP, r.json, now).with(OnlineCache.RANKED_LOG, log.encode(), now)
                val ties = ties(api, groupTag, season, tag, group)
                next = if (ties == null) next.copy(docs = next.docs - OnlineCache.RANKED_TIES)
                    else next.with(OnlineCache.RANKED_TIES, ties.encode(), now)
                val tieNote = ties?.let { ", tie with ${it.players.size - 1} looked up" }.orEmpty()
                OnlineSync.StepResult(next, note = "${group.members.size} players$tieNote")
            }
        }
    }

    /**
     * The tie-breaks of the players level with [tag] on trophies: one group call per tied player (with their
     * tag, the API returns their logs). Null when there's no tie, everyone is level, or too many are tied.
     * Only the averages are kept, not the other players' battles. A failed lookup leaves that player out
     * (the widget shows that tie as a range).
     */
    private suspend fun ties(api: CocApi, groupTag: String, season: Long, tag: String, group: LeagueGroup): RankedTies? {
        val me = group.members.firstOrNull { CocClient.normalizeTag(it.playerTag) == CocClient.normalizeTag(tag) } ?: return null
        val level = group.members.filter { it.leagueTrophies == me.leagueTrophies && it !== me }
        if (level.isEmpty() || level.size >= group.members.size - 1 || level.size > RankedTies.MAX_LOOKUPS) return null
        val players = mutableListOf(TieBreak.of(me, group))
        for (other in level) {
            val r = api.get(CocPaths.rankedGroup(groupTag, season, other.playerTag)) as? ApiResponse.Ok ?: continue
            val theirs = runCatching { ApiJson.decodeFromString(LeagueGroup.serializer(), r.json) }.getOrNull() ?: continue
            val now = theirs.members.firstOrNull { it.playerTag == other.playerTag } ?: continue
            players += TieBreak.of(now, theirs)
        }
        return RankedTies(season, groupTag, players)
    }
}

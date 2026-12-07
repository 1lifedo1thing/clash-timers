package com.kuswa.clashtimer.online

import com.kuswa.clashtimer.core.FinishNotice
import kotlinx.serialization.Serializable
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * War (1.2 part 5). Confirmed with the real API (api_notes.md):
 * - `/clans/{clan}/currentwar` → `state` (notInWar / preparation / inWar / warEnded), times, `clan` and
 *   `opponent` with stars, destruction, attacks and `members[].attacks[]`. 403 `privateWarLog` = private.
 * - During CWL `currentwar` says notInWar; `/clans/{clan}/currentwar/leaguegroup` lists `rounds[].warTags[]`
 *   (`#0` = not drawn yet) and `/clanwarleagues/wars/{warTag}` is one war, our clan on either side.
 *   CWL wars have no `attacksPerMember`: one attack each.
 */

@Serializable
data class WarAttack(
    val attackerTag: String = "",
    val defenderTag: String = "",
    val stars: Int = 0,
    val destructionPercentage: Double = 0.0,
    val order: Int = 0,
)

@Serializable
data class WarMember(val tag: String = "", val name: String = "", val mapPosition: Int = 0, val attacks: List<WarAttack> = emptyList())

@Serializable
data class WarClan(
    val tag: String = "",
    val name: String = "",
    val stars: Int = 0,
    val destructionPercentage: Double = 0.0,
    val attacks: Int = 0,
    val members: List<WarMember> = emptyList(),
)

@Serializable
data class War(
    val state: String = "",
    val teamSize: Int = 0,
    val attacksPerMember: Int? = null,
    val preparationStartTime: String? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val clan: WarClan = WarClan(),
    val opponent: WarClan = WarClan(),
) {
    val active: Boolean get() = state == PREPARATION || state == IN_WAR || state == ENDED

    fun has(clanTag: String): Boolean = same(clan.tag, clanTag) || same(opponent.tag, clanTag)

    companion object {
        const val NOT_IN_WAR = "notInWar"
        const val PREPARATION = "preparation"
        const val IN_WAR = "inWar"
        const val ENDED = "warEnded"

        fun decode(json: String?): War? = json?.let { runCatching { ApiJson.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

@Serializable
data class CwlRound(val warTags: List<String> = emptyList())

@Serializable
data class CwlGroup(val state: String = "", val season: String = "", val rounds: List<CwlRound> = emptyList()) {
    companion object {
        fun decode(json: String?): CwlGroup? = json?.let { runCatching { ApiJson.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

/**
 * The app's own CWL notes (not an API response): which war of each round is ours, and the war tags already
 * checked that aren't, so each round's wars are looked up once per season.
 */
@Serializable
data class CwlIndex(val season: String = "", val ours: Map<Int, String> = emptyMap(), val others: List<String> = emptyList()) {
    fun encode(): String = ApiJson.encodeToString(serializer(), this)

    companion object {
        fun decode(json: String?): CwlIndex? = json?.let { runCatching { ApiJson.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

private fun same(a: String, b: String) = a.isNotEmpty() && b.isNotEmpty() && CocClient.normalizeTag(a) == CocClient.normalizeTag(b)

/** API times: `20261206T205956.000Z`. */
private val API_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss.SSSX", Locale.ROOT)

fun parseApiTime(s: String?): Long? = s?.let { runCatching { OffsetDateTime.parse(it, API_TIME).toEpochSecond() }.getOrNull() }

/** What the War widget shows for one account. */
data class WarView(
    val name: String,
    /** Null = nothing to show; [message] says why. */
    val stats: Stats?,
    val message: String?,
    val footer: String,
    val hasKey: Boolean,
) {
    enum class Phase { PREPARATION, IN_WAR, ENDED }

    enum class Outcome(val text: String) { WIN("Victory"), LOSE("Defeat"), TIE("Draw") }

    data class Side(val name: String, val stars: Int, val destruction: Double, val attacksUsed: Int) {
        val destructionText: String get() = pct(destruction)
    }

    /** One attack in this war: [ours] = by our clan. */
    data class AttackLine(val ours: Boolean, val attacker: String, val defender: String, val stars: Int, val destruction: Double, val order: Int) {
        val destructionText: String get() = "${destruction.toInt()}%"
    }

    data class Stats(
        /** Stable per war (CWL war tag, or clans + preparation start): the reminder is sent once per id. */
        val warId: String,
        val cwl: Boolean,
        /** CWL day (1-based) and the number of rounds; 0 for a regular war. */
        val day: Int,
        val days: Int,
        val phase: Phase,
        val startAt: Long,
        val endAt: Long,
        val outcome: Outcome?,
        val us: Side,
        val them: Side,
        val teamSize: Int,
        val attacksPerMember: Int,
        /** False when the player isn't in this war's line-up. */
        val inLineup: Boolean,
        val myAttacks: List<AttackLine>,
        /** CWL: stars from my attacks in every war of this season. */
        val seasonStars: Int?,
        /** CWL: the most I could have this season: 3 per war I'm in the line-up of that has started. */
        val seasonMax: Int? = null,
        /** Every attack of the war, newest first. */
        val attacks: List<AttackLine>,
    ) {
        val myAttacksLeft: Int get() = if (inLineup && phase != Phase.ENDED) (attacksPerMember - myAttacks.size).coerceAtLeast(0) else 0
        val clanAttacksLeft: Int get() = if (phase == Phase.ENDED) 0 else (teamSize * attacksPerMember - us.attacksUsed).coerceAtLeast(0)
        val scoreText: String get() = "${us.stars} : ${them.stars}"
        val leading: Boolean get() = us.stars > them.stars || (us.stars == them.stars && us.destruction > them.destruction)
        val titleText: String get() = if (cwl) "CWL · Day $day/$days" else "War"

        /** Attacks the whole clan has: line-up × attacks each. */
        val clanAttacksTotal: Int get() = teamSize * attacksPerMember

        /** `Attacks 1/2` (mine, used / available), `Not in war`. */
        val myAttacksText: String get() = if (inLineup) "Attacks ${myAttacks.size}/$attacksPerMember" else "Not in war"

        /** `Clan attacks 21/30`: our clan's attacks used. */
        val clanAttacksText: String get() = "Clan attacks ${us.attacksUsed}/$clanAttacksTotal"

        /** `Clan 21/30`, for a narrow chip. */
        val clanAttacksShortText: String get() = "Clan ${us.attacksUsed}/$clanAttacksTotal"

        /** `Clan defenses 19/30`: the other clan's attacks on us. */
        val clanDefensesText: String get() = "Clan defenses ${them.attacksUsed}/$clanAttacksTotal"

        /** CWL: `Season 12/12` (my stars / the most possible so far). */
        val seasonText: String get() = "Season ${seasonStars ?: 0}/${seasonMax ?: 0}"

        /** Seconds to the next phase change (0 when ended). */
        fun secondsLeft(now: Long): Long = when (phase) {
            Phase.PREPARATION -> startAt - now
            Phase.IN_WAR -> endAt - now
            Phase.ENDED -> 0
        }.coerceAtLeast(0)

        /** `Preparation · 5h 12m`, `In war · 5h 12m left`, `Ended · Victory`. */
        fun stateText(now: Long): String = when (phase) {
            Phase.PREPARATION -> "Preparation · ${left(secondsLeft(now))}"
            Phase.IN_WAR -> "In war · ${left(secondsLeft(now))} left"
            Phase.ENDED -> "Ended · ${outcome?.text.orEmpty()}"
        }

        /** Short form for chips and the 1×1: `Prep 5h 12m`, `5h 12m left`, `Victory`. */
        fun shortState(now: Long): String = when (phase) {
            Phase.PREPARATION -> "Prep ${left(secondsLeft(now))}"
            Phase.IN_WAR -> "${left(secondsLeft(now))} left"
            Phase.ENDED -> outcome?.text.orEmpty()
        }

        /** Next time (epoch s) any text changes: a minute of the countdown, or the phase itself. */
        fun nextEdge(now: Long): Long? {
            if (phase == Phase.ENDED) return null
            val r = secondsLeft(now)
            return now + (r % 60) + 1
        }
    }

    companion object {
        const val NO_KEY = "Add your API key in the app (Online tab)"
        const val LOADING = "Loading war data…"
        /** Refreshed, yet no war to show: the reason is in the app's sync log. */
        const val NO_DATA = "No war data yet (see the sync log in the app)"
        const val NOT_IN_CLAN = "Not in a clan"
        const val PRIVATE = "War log is private"
        const val NOT_IN_WAR = "Not in war"

        /** `1d 3h`, `5h 12m`, `2h`, `42m` (under an hour, minutes are rounded up). */
        fun left(sec: Long): String {
            val s = sec.coerceAtLeast(0)
            return when {
                s >= 86_400 -> "${s / 86_400}d" + ((s % 86_400) / 3600).let { if (it > 0) " ${it}h" else "" }
                s >= 3600 -> "${s / 3600}h" + ((s % 3600) / 60).let { if (it > 0) " ${it}m" else "" }
                else -> "${maxOf(1, (s + 59) / 60)}m"
            }
        }

        fun pct(d: Double): String = String.format(Locale.ROOT, "%.1f%%", d)

        /** Builds the view from the account's cached documents. Pure: unit tested with the captured fixtures. */
        fun build(name: String, cache: OnlineCache, hasKey: Boolean, now: Long): WarView {
            val footer = OnlineStatus.text(cache, now)
            if (!hasKey) return WarView(name, null, NO_KEY, footer, false)
            val player = cache.player ?: return WarView(name, null, cache.error ?: if (cache.lastSuccessAt == 0L) LOADING else NO_DATA, footer, true)
            val clanTag = player.clan?.tag ?: return WarView(name, null, NOT_IN_CLAN, footer, true)
            if (cache.doc(OnlineCache.WAR_PRIVATE) != null) return WarView(name, null, PRIVATE, footer, true)
            val regular = War.decode(cache.doc(OnlineCache.WAR))
            if (regular != null && regular.active && regular.has(clanTag)) {
                val id = listOf(regular.clan.tag, regular.opponent.tag, regular.preparationStartTime.orEmpty()).joinToString("|")
                return WarView(name, stats(regular, id, clanTag, player.tag, false, 0, 0, null, now), null, footer, true)
            }
            cwl(cache, clanTag, player.tag, now)?.let { return WarView(name, it, null, footer, true) }
            val why = if (regular == null) cache.error ?: if (cache.lastSuccessAt == 0L) LOADING else NO_DATA else NOT_IN_WAR
            return WarView(name, null, why, footer, true)
        }

        /** This CWL season's war to show: the one in war now, else the one in preparation, else the last one. */
        private fun cwl(cache: OnlineCache, clanTag: String, me: String, now: Long): Stats? {
            val group = CwlGroup.decode(cache.doc(OnlineCache.LEAGUE_GROUP)) ?: return null
            val index = CwlIndex.decode(cache.doc(OnlineCache.CWL_INDEX))?.takeIf { it.season == group.season } ?: return null
            val wars = index.ours.toSortedMap().mapNotNull { (round, tag) ->
                War.decode(cache.doc(OnlineCache.cwlWar(tag)))?.takeIf { it.has(clanTag) }?.let { Triple(round, tag, it) }
            }
            if (wars.isEmpty()) return null
            val seasonStars = wars.sumOf { (_, _, w) -> ourSide(w, clanTag).members.firstOrNull { same(it.tag, me) }?.attacks?.sumOf { it.stars } ?: 0 }
            val phases = wars.map { phase(it.third, now) }
            // 3 stars for every started war I'm in: an attack not made yet still counts as possible.
            val seasonMax = wars.withIndex().sumOf { (i, w) ->
                val inIt = ourSide(w.third, clanTag).members.any { same(it.tag, me) }
                if (inIt && phases[i] != Phase.PREPARATION) 3 * (w.third.attacksPerMember ?: 1) else 0
            }
            val pick = phases.indexOf(Phase.IN_WAR).takeIf { it >= 0 }
                ?: phases.indexOf(Phase.PREPARATION).takeIf { it >= 0 }
                ?: wars.lastIndex
            val (round, tag, war) = wars[pick]
            return stats(war, tag, clanTag, me, true, round + 1, group.rounds.size, seasonStars, now).copy(seasonMax = seasonMax)
        }

        private fun ourSide(w: War, clanTag: String) = if (same(w.clan.tag, clanTag)) w.clan else w.opponent

        /** The phase now, moved on locally when a start or end time passes before the next refresh. */
        private fun phase(w: War, now: Long): Phase {
            val start = parseApiTime(w.startTime)
            val end = parseApiTime(w.endTime)
            return when {
                w.state == War.ENDED -> Phase.ENDED
                end != null && now >= end -> Phase.ENDED
                w.state == War.IN_WAR -> Phase.IN_WAR
                start != null && now >= start -> Phase.IN_WAR
                else -> Phase.PREPARATION
            }
        }

        private fun stats(
            w: War, id: String, clanTag: String, me: String, cwl: Boolean, day: Int, days: Int, seasonStars: Int?, now: Long,
        ): Stats {
            val us = ourSide(w, clanTag)
            val them = if (us === w.clan) w.opponent else w.clan
            val names = (us.members + them.members).associate { CocClient.normalizeTag(it.tag) to it.name }
            fun nameOf(tag: String) = names[CocClient.normalizeTag(tag)] ?: tag
            fun lines(side: WarClan, ours: Boolean) = side.members.flatMap { m ->
                m.attacks.map { AttackLine(ours, nameOf(it.attackerTag), nameOf(it.defenderTag), it.stars, it.destructionPercentage, it.order) }
            }
            val attacks = (lines(us, true) + lines(them, false)).sortedByDescending { it.order }
            val mine = us.members.firstOrNull { same(it.tag, me) }
            val phase = phase(w, now)
            val outcome = if (phase != Phase.ENDED) null else when {
                us.stars != them.stars -> if (us.stars > them.stars) Outcome.WIN else Outcome.LOSE
                us.destructionPercentage != them.destructionPercentage ->
                    if (us.destructionPercentage > them.destructionPercentage) Outcome.WIN else Outcome.LOSE
                else -> Outcome.TIE
            }
            return Stats(
                warId = id,
                cwl = cwl,
                day = day,
                days = days,
                phase = phase,
                startAt = parseApiTime(w.startTime) ?: 0,
                endAt = parseApiTime(w.endTime) ?: 0,
                outcome = outcome,
                us = Side(us.name, us.stars, us.destructionPercentage, us.attacks),
                them = Side(them.name, them.stars, them.destructionPercentage, them.attacks),
                teamSize = w.teamSize,
                attacksPerMember = w.attacksPerMember ?: 1,
                inLineup = mine != null,
                myAttacks = mine?.attacks.orEmpty().sortedBy { it.order }
                    .map { AttackLine(true, mine!!.name, nameOf(it.defenderTag), it.stars, it.destructionPercentage, it.order) },
                seasonStars = seasonStars,
                attacks = attacks,
            )
        }
    }
}

/**
 * Fetches the clan's war after `/players`: the regular war, or during CWL this season's wars with our clan.
 * Each CWL round's wars are looked up once (which one is ours, [CwlIndex]); finished wars are never fetched again.
 */
object WarStep : OnlineSync.OnlineStep {
    override suspend fun run(api: CocApi, tag: String, player: PlayerSummary, cache: OnlineCache, now: Long): OnlineSync.StepResult {
        val clanTag = player.clan?.tag ?: return OnlineSync.StepResult(withoutWar(cache, keepRegular = false))
        val war = when (val r = api.get(CocPaths.currentWar(clanTag))) {
            is ApiResponse.Error -> {
                if (r.reason != ApiError.PRIVATE) return OnlineSync.StepResult(cache, r.reason, "currentwar ${r.reason.short}${r.httpCode?.let { " ($it)" } ?: ""}")
                return OnlineSync.StepResult(withoutWar(cache, keepRegular = false).with(OnlineCache.WAR_PRIVATE, "true", now), r.reason, "war log private")
            }
            is ApiResponse.Ok -> {
                val w = War.decode(r.json) ?: return OnlineSync.StepResult(cache, ApiError.BAD_DATA, "currentwar unreadable")
                Pair(w, r.json)
            }
        }
        var c = cache.copy(docs = cache.docs - OnlineCache.WAR_PRIVATE).with(OnlineCache.WAR, war.second, now)
        if (war.first.state != War.NOT_IN_WAR) return OnlineSync.StepResult(withoutWar(c, keepRegular = true), note = war.first.state)

        val group = when (val r = api.get(CocPaths.leagueGroup(clanTag))) {
            is ApiResponse.Error ->
                // 404 = not in CWL this month: nothing to show but "Not in war".
                return if (r.reason == ApiError.NOT_FOUND) OnlineSync.StepResult(withoutWar(c, keepRegular = true), note = "not in war, no CWL")
                else OnlineSync.StepResult(c, r.reason, "CWL group ${r.reason.short}${r.httpCode?.let { " ($it)" } ?: ""}")
            is ApiResponse.Ok -> CwlGroup.decode(r.json)?.let { it to r.json } ?: return OnlineSync.StepResult(c, ApiError.BAD_DATA, "CWL group unreadable")
        }
        val saved = CwlIndex.decode(c.doc(OnlineCache.CWL_INDEX))?.takeIf { it.season == group.first.season }
        // A new season: the old rounds' wars go.
        if (saved == null) c = withoutWar(c, keepRegular = true)
        var index: CwlIndex = saved ?: CwlIndex(group.first.season)
        c = c.with(OnlineCache.LEAGUE_GROUP, group.second, now)
        var error: ApiError? = null
        rounds@ for ((round, r) in group.first.rounds.withIndex()) {
            val tags = r.warTags.filter { it != "#0" && it.isNotBlank() }
            if (tags.isEmpty()) continue
            val known = index.ours[round]
            if (known != null) {
                // Ours already found: refetch unless it has ended (an ended war never changes).
                if (War.decode(c.doc(OnlineCache.cwlWar(known)))?.state == War.ENDED) continue
                when (val w = api.get(CocPaths.cwlWar(known))) {
                    is ApiResponse.Ok -> c = c.with(OnlineCache.cwlWar(known), w.json, now)
                    is ApiResponse.Error -> { error = error ?: w.reason; break@rounds }
                }
                continue
            }
            for (t in tags) {
                if (t in index.others) continue
                when (val w = api.get(CocPaths.cwlWar(t))) {
                    is ApiResponse.Error -> { error = error ?: w.reason; break@rounds }
                    is ApiResponse.Ok -> {
                        val parsed = War.decode(w.json)
                        if (parsed != null && parsed.has(clanTag)) {
                            index = index.copy(ours = index.ours + (round to t))
                            c = c.with(OnlineCache.cwlWar(t), w.json, now)
                            break
                        }
                        index = index.copy(others = index.others + t)
                    }
                }
            }
        }
        c = c.with(OnlineCache.CWL_INDEX, index.encode(), now)
        return OnlineSync.StepResult(c, error, "CWL ${index.ours.size} of ${group.first.rounds.count { r -> r.warTags.any { it != "#0" && it.isNotBlank() } }} rounds found" + (error?.let { ", ${it.short}" } ?: ""))
    }

    /** Drops the CWL documents (and the regular war unless [keepRegular]). */
    private fun withoutWar(cache: OnlineCache, keepRegular: Boolean): OnlineCache = cache.copy(
        docs = cache.docs.filterKeys {
            !(it == OnlineCache.LEAGUE_GROUP || it == OnlineCache.CWL_INDEX || it.startsWith(OnlineCache.CWL_WAR_PREFIX) ||
                (!keepRegular && (it == OnlineCache.WAR || it == OnlineCache.WAR_PRIVATE)))
        },
    )
}

/**
 * "War ends in 2h, 1 attack left": once per war, two hours before the end, while the player still has
 * attacks. The cached data can be up to a refresh interval old, so at the two-hour mark a stale cache asks
 * for a refresh first and waits up to [WAIT_SEC] for it before warning with what it has.
 */
object WarNotices {
    const val WARN_SEC = 2 * 3600L
    const val FRESH_SEC = 15 * 60L
    const val WAIT_SEC = 20 * 60L
    /** Remembered war ids per account. */
    private const val KEEP = 20

    data class Result(val notices: List<FinishNotice>, val store: OnlineStore, val refresh: Boolean)

    /** [names] = display name per account tag (only these accounts are checked); [several] adds it to the text. */
    fun check(store: OnlineStore, names: Map<String, String>, now: Long): Result {
        var out = store
        val notices = mutableListOf<FinishNotice>()
        var refresh = false
        for ((tag, name) in names) {
            val cache = store.of(tag)
            val s = WarView.build(name, cache, true, now).stats ?: continue
            if (s.phase != WarView.Phase.IN_WAR || s.myAttacksLeft == 0 || s.warId in cache.warNotified) continue
            val from = s.endAt - WARN_SEC
            if (now < from || now >= s.endAt) continue
            if (now - cache.lastSuccessAt > FRESH_SEC && now - from < WAIT_SEC) { refresh = true; continue }
            val n = s.myAttacksLeft
            val text = "${s.us.name} vs ${s.them.name}" + (if (s.cwl) " · CWL day ${s.day}/${s.days}" else "") +
                (if (names.size > 1) " · $name" else "")
            notices += FinishNotice("war:$tag:${s.warId}", "War ends in ${WarView.left(s.endAt - now)}, $n attack${if (n == 1) "" else "s"} left", text)
            out = out.copy(byTag = out.byTag + (tag to cache.copy(warNotified = (cache.warNotified + s.warId).takeLast(KEEP))))
        }
        return Result(notices, out, refresh)
    }

    /** When to wake up next for a reminder (epoch s), or null. */
    fun alarmAt(store: OnlineStore, tags: Collection<String>, now: Long): Long? = tags.mapNotNull { tag ->
        val cache = store.of(tag)
        val s = WarView.build("", cache, true, now).stats ?: return@mapNotNull null
        if (s.phase == WarView.Phase.ENDED || !s.inLineup || s.myAttacksLeft == 0 || s.warId in cache.warNotified) return@mapNotNull null
        val from = s.endAt - WARN_SEC
        when {
            now < from -> from
            now < from + WAIT_SEC -> from + WAIT_SEC
            else -> null
        }
    }.minOrNull()
}

package com.kuswa.clashtimer.online

/**
 * One account's online refresh: `/players/{tag}` first (name, clan), then every [OnlineStep]
 * (war in part 5, ranked in part 4). Pure apart from [CocApi], so it is unit tested with fixture files.
 */
object OnlineSync {

    /** Something fetched after the player; returns the updated cache, or an error to report. */
    fun interface OnlineStep {
        suspend fun run(api: CocApi, tag: String, player: PlayerSummary, cache: OnlineCache, now: Long): StepResult
    }

    /** [note]: what the step did, for the sync log (no key, no personal data beyond tags). */
    data class StepResult(val cache: OnlineCache, val error: ApiError? = null, val note: String? = null)

    /** [notes]: one per step, for the sync log. */
    data class Result(val cache: OnlineCache, val player: PlayerSummary?, val error: ApiError?, val notes: List<String> = emptyList())

    suspend fun refresh(api: CocApi, tag: String, previous: OnlineCache, now: Long, steps: List<OnlineStep>): Result {
        val attempted = previous.copy(lastAttemptAt = now)
        val player = when (val r = api.get(CocPaths.player(tag))) {
            is ApiResponse.Error -> return Result(attempted.copy(error = r.reason.short), previous.player, r.reason)
            is ApiResponse.Ok -> r
        }
        val summary = runCatching { ApiJson.decodeFromString(PlayerSummary.serializer(), player.json) }.getOrNull()
            ?: return Result(attempted.copy(error = ApiError.BAD_DATA.short), previous.player, ApiError.BAD_DATA)
        var cache = attempted.with(OnlineCache.PLAYER, player.json, now)
        var reported: ApiError? = null
        val notes = mutableListOf<String>()
        for (step in steps) {
            val name = step.javaClass.simpleName.removeSuffix("Step").lowercase()
            val r = try {
                step.run(api, tag, summary, cache, now)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                StepResult(cache, ApiError.BAD_DATA, "failed: ${t.javaClass.simpleName}: ${t.message?.take(120)}")
            }
            cache = r.cache
            // "War log is private" is a state the widget shows, not a refresh failure. Any other error is
            // reported, even after a step that only had a private log (it used to be hidden behind it).
            if (reported == null && r.error != null && r.error != ApiError.PRIVATE) reported = r.error
            notes += "$name " + (r.note ?: r.error?.short ?: "ok")
        }
        return Result(cache.copy(lastSuccessAt = now, error = reported?.short), summary, reported, notes)
    }
}

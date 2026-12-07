package com.kuswa.clashtimer.screenshots

import android.content.Context
import android.os.SystemClock
import android.widget.RemoteViews
import com.kuswa.clashtimer.core.AppSettings
import com.kuswa.clashtimer.core.AppState
import com.kuswa.clashtimer.core.SampleExports
import com.kuswa.clashtimer.core.SyncLogic
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetLook
import com.kuswa.clashtimer.core.WidgetModel
import com.kuswa.clashtimer.core.WidgetModelBuilder
import com.kuswa.clashtimer.online.ApiResponse
import com.kuswa.clashtimer.online.CocPaths
import com.kuswa.clashtimer.online.FakeApi
import com.kuswa.clashtimer.online.OnlineCache
import com.kuswa.clashtimer.online.OnlineSync
import com.kuswa.clashtimer.online.RankedView
import com.kuswa.clashtimer.online.WarStep
import com.kuswa.clashtimer.online.WarView
import com.kuswa.clashtimer.online.parseApiTime
import com.kuswa.clashtimer.widget.CombinedRenderer
import com.kuswa.clashtimer.widget.RankedRenderer
import com.kuswa.clashtimer.widget.WarRenderer
import com.kuswa.clashtimer.widget.WidgetRenderer
import kotlinx.coroutines.runBlocking
import java.time.ZoneId

/**
 * The demo data every widget test draws (see [WidgetScreenshotTest]): export_5.json ten minutes after its
 * export, named "Chief", Pakistan time; the captured Ranked group; the captured CWL day 4, five hours left.
 */
object WidgetFixtures {
    private fun api(name: String) = SampleExports.file("src/test/resources/fixtures/api/$name", "app/src/test/resources/fixtures/api/$name").readText()

    val state: AppState by lazy {
        (SyncLogic.apply(AppState(), SampleExports.text("export_5.json")) as SyncLogic.Outcome.Synced).state
    }
    val now: Long get() = state.export!!.timestamp + 600
    val nowMs: Long get() = now * 1000
    val model: WidgetModel by lazy {
        WidgetModelBuilder.build(
            state, AppSettings(), SampleExports.names, SampleExports.times, now,
            zone = ZoneId.of("Asia/Karachi"), playerName = "Chief",
        )
    }

    val ranked: RankedView by lazy {
        val at = 1_796_500_000L
        val cache = OnlineCache(lastAttemptAt = at, lastSuccessAt = at)
            .with(OnlineCache.PLAYER, api("player.json"), at)
            .with(OnlineCache.RANKED_GROUP, api("ranked_group.json"), at)
        RankedView.build("Chief", cache, hasKey = true, now = at + 600)
    }

    /** Day 4 ends at 20:59:56 UTC on 6 Dec 2026; the widget is drawn five hours before. */
    val warNow: Long = parseApiTime("20261206T205956.000Z")!! - 5 * 3600

    val war: WarView by lazy {
        val tag = "#TEST007"
        val clan = "#C0001"
        val responses = HashMap<String, ApiResponse>()
        responses[CocPaths.player(tag)] = ApiResponse.Ok(api("player.json"))
        responses[CocPaths.currentWar(clan)] = ApiResponse.Ok(api("currentwar.json"))
        responses[CocPaths.leagueGroup(clan)] = ApiResponse.Ok(api("cwl_leaguegroup.json"))
        // Round r's wars are #W(4r+1)…#W(4r+4); the first one checked is ours.
        for (r in 0 until 5) responses[CocPaths.cwlWar("#W" + (4 * r + 1).toString().padStart(4, '0'))] = ApiResponse.Ok(api("cwl_war_day${r + 1}.json"))
        val cache = runBlocking { OnlineSync.refresh(FakeApi(responses), tag, OnlineCache(), warNow - 600, listOf(WarStep)).cache }
        WarView.build("Chief", cache, hasKey = true, now = warNow)
    }

    /** The real renderer's RemoteViews for [kind] at [wDp] × [hDp]. */
    fun render(ctx: Context, kind: WidgetKind, look: WidgetLook, wDp: Float, hDp: Float): RemoteViews = when (kind) {
        WidgetKind.RANKED -> RankedRenderer(ctx).renderSized(ranked, look, wDp, hDp, widgetId = 1)
        WidgetKind.WAR -> WarRenderer(ctx).renderSized(war, look, wDp, hDp, widgetId = 1, now = warNow)
        WidgetKind.COMBINED -> CombinedRenderer(ctx).renderSized(
            model, war, ranked, WidgetRenderer.Look(live = true, look = look), wDp, hDp,
            widgetId = 1, nowMs = nowMs, elapsed = SystemClock.elapsedRealtime(), warNow = warNow,
        )
        else -> WidgetRenderer(ctx).renderSized(
            model, kind, WidgetRenderer.Look(live = true, look = look), wDp, hDp,
            widgetId = 1, nowMs = nowMs, elapsed = SystemClock.elapsedRealtime(),
        )
    }
}

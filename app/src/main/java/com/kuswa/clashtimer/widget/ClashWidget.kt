package com.kuswa.clashtimer.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import com.kuswa.clashtimer.core.AccountNotices
import com.kuswa.clashtimer.core.Accounts
import com.kuswa.clashtimer.core.AppSettings
import com.kuswa.clashtimer.core.Debouncer
import com.kuswa.clashtimer.core.NameMap
import com.kuswa.clashtimer.core.WidgetBinding
import com.kuswa.clashtimer.core.WidgetBindings
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetModel
import com.kuswa.clashtimer.core.WidgetActions
import com.kuswa.clashtimer.core.WidgetModelBuilder
import com.kuswa.clashtimer.core.WidgetSchedule
import com.kuswa.clashtimer.data.Names
import com.kuswa.clashtimer.data.StateRepository
import com.kuswa.clashtimer.data.Times
import com.kuswa.clashtimer.notify.Notifier
import com.kuswa.clashtimer.online.OnlineRefresher
import com.kuswa.clashtimer.online.OnlineStatus
import com.kuswa.clashtimer.online.OnlineStore
import com.kuswa.clashtimer.online.RankedView
import com.kuswa.clashtimer.online.WarNotices
import com.kuswa.clashtimer.online.WarView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The home-screen widget, drawn with plain RemoteViews (not Glance) so it can use the Lilita One
 * font, Chronometer countdowns, progress bars and the design's drawables.
 * The class name is unchanged from the Glance version so a placed widget keeps working.
 *
 * Also the app's single broadcast entry point: widget button taps (step 5), the redraw and
 * finish alarms, and boot / app update / clock change, which all end in [WidgetUpdater.updateAll].
 */
open class ClashWidgetReceiver : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context, "widget", online = true)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        refresh(context, "widget")

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TICK -> refresh(context, "widget", online = true)
            ACTION_FINISH -> refresh(context, "alarm", online = true)
            ACTION_TAP -> tap(context, intent)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, ACTION_QUICKBOOT,
            -> refresh(context, "system")
            else -> super.onReceive(context, intent)
        }
    }

    /** The last widget of one picker entry went: the others may still need the redraw alarm. */
    override fun onDisabled(context: Context) = refresh(context, "widget")

    /** A removed widget's account binding goes with it. */
    override fun onDeleted(context: Context, appWidgetIds: IntArray) = runAsync(context) {
        StateRepository(context.applicationContext).updateBindings { it.remove(appWidgetIds) }
    }

    /** [online]: also refresh the online data if it is due ([OnlineRefresher.refreshIfDue]), after the redraw. */
    private fun refresh(context: Context, source: String, online: Boolean = false) = runAsync(context) {
        WidgetUpdater.updateAll(context, source)
        if (online) try {
            OnlineRefresher.refreshIfDue(context.applicationContext, "widget redraw")
        } catch (t: Throwable) {
            StateRepository(context.applicationContext).log("online", false, "Online refresh failed: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /**
     * A widget button: `clashtimer://tap/<action>/<arg>/<widgetId>`. Saved, logged, then redrawn at once.
     * Every action works on the tapped widget's account (1.2); a tap from a 1.1 intent (no widget id)
     * works on the last synced account, as before.
     */
    private fun tap(context: Context, intent: Intent) {
        val segments = intent.data?.pathSegments.orEmpty()
        val action = segments.getOrNull(0) ?: return
        val arg = segments.getOrNull(1) ?: return
        val widgetId = segments.getOrNull(2)?.toIntOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (action == WidgetActions.ACCOUNT) return cycleAccount(context, widgetId)
        if (action == WidgetActions.ONLINE_REFRESH) return runAsync(context) {
            val app = context.applicationContext
            OnlineRefresher.refreshNow(app, "widget ⟳")
            StateRepository(app).log("tap", null, "Online refresh asked from widget #$widgetId")
        }
        runAsync(context) {
            val app = context.applicationContext
            val repo = StateRepository(app)
            try {
                val settings = repo.currentSettings()
                val names = Names.load(app)
                val now = System.currentTimeMillis() / 1000
                val tag = repo.currentAccounts().tagFor(repo.currentBindings().of(widgetId))
                val line = repo.updateAccount(tag) { before ->
                    val after = WidgetActions.apply(before, action, arg, now, settings.boosts)
                    after to WidgetActions.describe(before, after, action, arg, names)
                }
                repo.log("tap", null, line)
            } catch (t: Throwable) {
                repo.log("tap", false, "Tap failed: ${t.javaClass.simpleName}: ${t.message}")
            }
            WidgetUpdater.updateAll(app, "tap")
        }
    }

    /**
     * Header name tap: this widget shows the next saved account, then "auto" (the last synced one).
     * Taps closer than 400 ms are dropped (a double tap must not skip an account); only this widget is redrawn.
     */
    private fun cycleAccount(context: Context, widgetId: Int) {
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        if (!headerTaps.accept(widgetId.toString(), SystemClock.elapsedRealtime())) return
        runAsync(context) {
            val app = context.applicationContext
            val repo = StateRepository(app)
            val accounts = repo.currentAccounts()
            val b = repo.updateBindings { it.cycle(widgetId, accounts.tags) }.of(widgetId)
            repo.log("tap", null, "Widget #$widgetId shows " + when (b) {
                WidgetBinding.Follow -> "the last synced account (auto)"
                is WidgetBinding.Pinned -> accounts.displayName(b.tag)
            })
            WidgetUpdater.updateOne(app, widgetId)
        }
    }

    /**
     * Runs [block] off the main thread while holding the broadcast, but never longer than
     * [RECEIVER_BUDGET_MS] (Android kills or force-finishes broadcasts after ~10 s, issue #7). If the work
     * is slower, the broadcast is finished anyway and the work carries on in the app's scope; the
     * [OnceFinisher] makes sure the second finish() (or one after Android's own) can't throw.
     */
    private fun runAsync(context: Context, block: suspend () -> Unit) {
        val pending = goAsync()
        val finisher = OnceFinisher { pending.finish() }
        val app = context.applicationContext
        val work = scope.launch {
            try {
                block()
            } finally {
                finisher.finish()
            }
        }
        val watchdog = scope.launch {
            delay(RECEIVER_BUDGET_MS)
            if (finisher.finish()) {
                StateRepository(app).log("widget", null, "Slow refresh: released the broadcast after ${RECEIVER_BUDGET_MS / 1000} s, finishing in the background")
            }
        }
        work.invokeOnCompletion { watchdog.cancel() }
    }

    companion object {
        const val ACTION_TICK = "com.kuswa.clashtimer.WIDGET_TICK"
        const val ACTION_FINISH = "com.kuswa.clashtimer.JOB_FINISH"
        const val ACTION_TAP = "com.kuswa.clashtimer.WIDGET_TAP"
        /** Some ROMs send this instead of BOOT_COMPLETED after a fast reboot. */
        const val ACTION_QUICKBOOT = "android.intent.action.QUICKBOOT_POWERON"
        /** Well under Android's ~10 s broadcast limit. */
        const val RECEIVER_BUDGET_MS = 6_000L
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val headerTaps = Debouncer(400)
    }
}

/** 1.2 picker entries. Each is the same receiver with its own appwidget-provider XML; taps and alarms go to [ClashWidgetReceiver]. */
class BuildersWidgetReceiver : ClashWidgetReceiver()
class LabPetsWidgetReceiver : ClashWidgetReceiver()
class NextBuilderWidgetReceiver : ClashWidgetReceiver()
class RankedWidgetReceiver : ClashWidgetReceiver()
class WarWidgetReceiver : ClashWidgetReceiver()
class CombinedWidgetReceiver : ClashWidgetReceiver()

object WidgetUpdater {

    /** Every picker entry and what it shows. */
    val PROVIDERS: List<Pair<Class<out ClashWidgetReceiver>, WidgetKind>> = listOf(
        ClashWidgetReceiver::class.java to WidgetKind.TIMER,
        BuildersWidgetReceiver::class.java to WidgetKind.BUILDERS,
        LabPetsWidgetReceiver::class.java to WidgetKind.LAB_PETS,
        NextBuilderWidgetReceiver::class.java to WidgetKind.NEXT_BUILDER,
        RankedWidgetReceiver::class.java to WidgetKind.RANKED,
        WarWidgetReceiver::class.java to WidgetKind.WAR,
        CombinedWidgetReceiver::class.java to WidgetKind.COMBINED,
    )

    /** Every placed widget of every picker entry, with its kind. */
    fun placed(context: Context): List<Pair<Int, WidgetKind>> {
        val manager = AppWidgetManager.getInstance(context)
        return PROVIDERS.flatMap { (cls, kind) -> manager.getAppWidgetIds(ComponentName(context, cls)).map { it to kind } }
    }

    fun widgetIds(context: Context): IntArray = placed(context).map { it.first }.toIntArray()

    fun kindOf(context: Context, widgetId: Int): WidgetKind =
        placed(context).firstOrNull { it.first == widgetId }?.second ?: WidgetKind.TIMER

    /** One refresh at a time: taps, alarms and syncs arriving together queue up instead of racing. */
    private val lock = Mutex()

    /** Data still not refreshed at its due time (no network, a refresh held back): look again this much later. */
    private const val DUE_RETRY_SEC = 5 * 60L

    /**
     * Everything that follows a change or an alarm: re-renders every placed widget (first, so a tap
     * shows at once), posts "… free" / "… is ready" notifications, and schedules the redraw alarm and
     * the finish alarm. Returns the number of widgets, or -1 on failure (logged to the on-screen sync
     * log; never throws).
     */
    suspend fun updateAll(context: Context, source: String): Int = lock.withLock { doUpdate(context, source) }

    /** Redraws one widget only (its account changed); alarms and notifications stay as they are. */
    suspend fun updateOne(context: Context, widgetId: Int) = lock.withLock {
        val app = context.applicationContext
        val repo = StateRepository(app)
        try {
            val settings = repo.currentSettings()
            val manager = AppWidgetManager.getInstance(app)
            val kind = kindOf(app, widgetId)
            val now = System.currentTimeMillis() / 1000
            val hasKey = repo.effectiveApiKey() != null
            val views = if (kind == WidgetKind.RANKED) {
                RankedRenderer(app).render(
                    rankedFor(widgetId, repo.currentAccounts(), repo.currentBindings(), repo.currentOnline(), hasKey, now),
                    settings.look, manager.getAppWidgetOptions(widgetId), widgetId,
                )
            } else if (kind == WidgetKind.WAR) {
                WarRenderer(app).render(
                    warFor(widgetId, repo.currentAccounts(), repo.currentBindings(), repo.currentOnline(), hasKey, now),
                    settings.look, manager.getAppWidgetOptions(widgetId), widgetId, now,
                )
            } else if (kind == WidgetKind.COMBINED) {
                val accounts = repo.currentAccounts()
                val bindings = repo.currentBindings()
                val online = repo.currentOnline()
                val model = modelFor(app, widgetId, accounts, bindings, settings, Names.load(app), now, HashMap())
                CombinedRenderer(app).render(
                    model, warFor(widgetId, accounts, bindings, online, hasKey, now), rankedFor(widgetId, accounts, bindings, online, hasKey, now),
                    WidgetRenderer.Look.of(settings), manager.getAppWidgetOptions(widgetId), widgetId,
                )
            } else {
                val model = modelFor(app, widgetId, repo.currentAccounts(), repo.currentBindings(), settings, Names.load(app), now, HashMap())
                WidgetRenderer(app).render(model, kind, WidgetRenderer.Look.of(settings), manager.getAppWidgetOptions(widgetId), widgetId)
            }
            manager.updateAppWidget(widgetId, views)
        } catch (t: Throwable) {
            repo.log("tap", false, "Widget refresh failed: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /** The timer model for widget [id]: its bound account (or the last synced one), named per account. */
    fun modelFor(
        context: Context, id: Int, accounts: Accounts, bindings: WidgetBindings, settings: AppSettings,
        names: NameMap, now: Long, cache: MutableMap<Pair<String?, Boolean>, WidgetModel>,
    ): WidgetModel {
        val binding = bindings.of(id)
        val tag = accounts.tagFor(binding)
        val following = binding == WidgetBinding.Follow || tag != (binding as? WidgetBinding.Pinned)?.tag
        return cache.getOrPut(tag to following) {
            WidgetModelBuilder.build(
                accounts.stateFor(binding), settings, names, Times.get(context), now,
                playerName = accounts.displayName(tag), following = following,
            )
        }
    }

    /** The Ranked view for widget [id]: its bound account's cached online data. */
    fun rankedFor(id: Int, accounts: Accounts, bindings: WidgetBindings, online: OnlineStore, hasKey: Boolean, now: Long): RankedView {
        val (tag, name) = onlineAccount(id, accounts, bindings)
        return RankedView.build(name, online.of(tag), hasKey, now)
    }

    /** The War view for widget [id]: its bound account's cached online data. */
    fun warFor(id: Int, accounts: Accounts, bindings: WidgetBindings, online: OnlineStore, hasKey: Boolean, now: Long): WarView {
        val (tag, name) = onlineAccount(id, accounts, bindings)
        return WarView.build(name, online.of(tag), hasKey, now)
    }

    /** Widget [id]'s account tag and its header name (" · auto" when following and there are several). */
    private fun onlineAccount(id: Int, accounts: Accounts, bindings: WidgetBindings): Pair<String?, String> {
        val binding = bindings.of(id)
        val tag = accounts.tagFor(binding)
        val following = binding == WidgetBinding.Follow || tag != (binding as? WidgetBinding.Pinned)?.tag
        return tag to accounts.displayName(tag) + if (following && accounts.tags.size > 1) " · auto" else ""
    }

    private suspend fun doUpdate(context: Context, source: String): Int {
        val app = context.applicationContext
        val repo = StateRepository(app)
        return try {
            val settings = repo.currentSettings()
            val names = Names.load(app)
            val nowMs = System.currentTimeMillis()
            val now = nowMs / 1000

            val manager = AppWidgetManager.getInstance(app)
            val placed = placed(app)
            if (placed.isEmpty()) {
                WidgetAlarm.cancelRedraw(app)
            } else {
                // Safety net first: if this redraw dies half-way (an error, the process killed), the alarm that
                // started it is spent and nothing would ever redraw again. Replaced below by the real edge.
                WidgetAlarm.scheduleRedraw(app, nowMs + WidgetAlarm.FALLBACK_MS)
                val accounts = repo.currentAccounts()
                val bindings = repo.currentBindings()
                val renderer = WidgetRenderer(app)
                // One model per (account, follow) pair: several widgets on the same account share it.
                val models = HashMap<Pair<String?, Boolean>, WidgetModel>()
                // Models drawn somewhere with minute text (chips, a 1×1's day count): their minute edges too.
                val minuteText = HashSet<WidgetModel>()
                val look = WidgetRenderer.Look.of(settings)
                val online = repo.currentOnline()
                val hasKey = repo.effectiveApiKey() != null
                val ranked = RankedRenderer(app)
                val war = WarRenderer(app)
                // Online widgets: footer and countdown text changes, and when their data is due a refresh
                // (non-wakeup, so it arrives at the next screen-on; the tick then refreshes, see refreshIfDue).
                val onlineEdges = ArrayList<Long>()
                val refreshMinutes = settings.onlineRefreshMinutes
                fun dueEdge(id: Int) {
                    if (!hasKey) return
                    val due = OnlineRefresher.dueAt(online.of(accounts.tagFor(bindings.of(id))), refreshMinutes)
                    onlineEdges += maxOf(due, now + DUE_RETRY_SEC) * 1000
                }
                val failed = ArrayList<String>()
                for ((id, kind) in placed) try {
                    if (kind == WidgetKind.RANKED) {
                        val rv = rankedFor(id, accounts, bindings, online, hasKey, now)
                        manager.updateAppWidget(id, ranked.render(rv, settings.look, manager.getAppWidgetOptions(id), id))
                        OnlineStatus.nextEdge(online.of(accounts.tagFor(bindings.of(id))), now)?.let { onlineEdges += it * 1000 }
                        rv.stats?.nextEdge(now)?.let { onlineEdges += it * 1000 }
                        dueEdge(id)
                        continue
                    }
                    if (kind == WidgetKind.WAR) {
                        val view = warFor(id, accounts, bindings, online, hasKey, now)
                        manager.updateAppWidget(id, war.render(view, settings.look, manager.getAppWidgetOptions(id), id, now))
                        OnlineStatus.nextEdge(online.of(accounts.tagFor(bindings.of(id))), now)?.let { onlineEdges += it * 1000 }
                        view.stats?.nextEdge(now)?.let { onlineEdges += it * 1000 }
                        dueEdge(id)
                        continue
                    }
                    if (kind == WidgetKind.COMBINED) {
                        val model = modelFor(app, id, accounts, bindings, settings, names, now, models)
                        val view = warFor(id, accounts, bindings, online, hasKey, now)
                        val combined = CombinedRenderer(app)
                        val rankedView = rankedFor(id, accounts, bindings, online, hasKey, now)
                        manager.updateAppWidget(id, combined.render(model, view, rankedView, look, manager.getAppWidgetOptions(id), id, nowMs))
                        if (combined.usedStaticText) minuteText += model
                        if (hasKey) {
                            OnlineStatus.nextEdge(online.of(accounts.tagFor(bindings.of(id))), now)?.let { onlineEdges += it * 1000 }
                            view.stats?.nextEdge(now)?.let { onlineEdges += it * 1000 }
                            rankedView.stats?.nextEdge(now)?.let { onlineEdges += it * 1000 }
                            dueEdge(id)
                        }
                        continue
                    }
                    val model = modelFor(app, id, accounts, bindings, settings, names, now, models)
                    manager.updateAppWidget(id, renderer.render(model, kind, look, manager.getAppWidgetOptions(id), id, nowMs))
                    if (renderer.usedStaticText) minuteText += model
                } catch (t: Throwable) {
                    // One widget failing must not stop the others or the next redraw alarm.
                    failed += "#$id ${t.javaClass.simpleName}: ${t.message}"
                }
                if (failed.isNotEmpty()) repo.log(source, false, "Widget draw failed: " + failed.joinToString("; "))
                val next = (models.values.mapNotNull { WidgetSchedule.nextUpdateMs(it, nowMs, settings.liveCountdown, settings.countdownStyle) } +
                    minuteText.mapNotNull { WidgetSchedule.nextUpdateMs(it, nowMs, liveCountdown = false) } + onlineEdges).minOrNull()
                WidgetAlarm.scheduleRedraw(app, next)
            }

            // Notifications for every saved account (timers keep running for the one not shown), marked as
            // sent in the same atomic update so two alarms can't double-post.
            // Own try: a notification failure must never skip the finish alarm below.
            try {
                val notices = repo.updateAccounts { accounts -> AccountNotices.check(accounts, settings, names, now) }
                if (notices.isNotEmpty()) {
                    if (settings.notificationsEnabled) {
                        val posted = Notifier.post(app, notices)
                        repo.log(source, null, if (posted) "Notified: " + notices.joinToString("; ") { it.title }
                            else "Not notified (notifications are blocked for the app): " + notices.joinToString("; ") { it.title })
                    } else {
                        repo.log(source, null, "Finished (notifications off): " + notices.joinToString("; ") { it.title })
                    }
                }
            } catch (t: Throwable) {
                repo.log(source, false, "Notification failed: ${t.javaClass.simpleName}: ${t.message}")
            }

            // "War ends in 2h, 1 attack left" (part 5), once per war, marked in the same atomic update.
            // Own try, like the timer notices. Only with a key: without one there is no war data.
            val hasKey = repo.effectiveApiKey() != null
            if (hasKey) try {
                val accounts = repo.currentAccounts()
                val names = accounts.tags.associateWith { accounts.displayName(it) }
                var result: WarNotices.Result? = null
                repo.updateOnline { store -> WarNotices.check(store, names, now).also { result = it }.store }
                val r = result
                if (r != null) {
                    if (r.refresh) OnlineRefresher.refreshNow(app, "war reminder")
                    if (r.notices.isNotEmpty()) {
                        val posted = settings.notificationsEnabled && Notifier.post(app, r.notices, Notifier.WAR_CHANNEL_ID)
                        repo.log(source, null, (if (posted) "Notified: " else "Not notified: ") + r.notices.joinToString("; ") { it.title })
                    }
                }
            } catch (t: Throwable) {
                repo.log(source, false, "War reminder failed: ${t.javaClass.simpleName}: ${t.message}")
            }

            // Finish + GRACE_SEC, so the redraw it triggers sees the job as done. Earliest over all accounts,
            // and the next war reminder.
            val warAt = if (hasKey) WarNotices.alarmAt(repo.currentOnline(), repo.currentAccounts().tags, now) else null
            WidgetAlarm.scheduleFinish(app, listOfNotNull(AccountNotices.alarmAt(repo.currentAccounts(), settings, now), warAt).minOrNull()?.times(1000))
            placed.size
        } catch (t: Throwable) {
            repo.log(source, false, "Widget refresh failed: ${t.javaClass.simpleName}: ${t.message}")
            -1
        }
    }
}

/**
 * Two pending alarms:
 * - **redraw** (non-wakeup `RTC`): countdown edges, boost edges, footer text. If the phone is asleep
 *   it is delivered when the screen comes back on, which is when the widget is visible anyway.
 * - **finish** (wakeup, allowed while idle): the next time any job finishes, so the notification
 *   arrives on time even with the screen off.
 */
object WidgetAlarm {
    /** Fire slightly after an edge so the re-render lands in the next countdown segment. */
    private const val SLACK_MS = 250L
    private const val MIN_DELAY_MS = 1_000L
    /** A redraw safety net, set at the start of every redraw and replaced by the real edge at its end. */
    const val FALLBACK_MS = 15 * 60_000L

    private fun intent(context: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        context, code,
        Intent(context, ClashWidgetReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun canScheduleExact(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    fun scheduleRedraw(context: Context, atMs: Long?) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = intent(context, ClashWidgetReceiver.ACTION_TICK, 1)
        if (atMs == null) return am.cancel(pi)
        val at = maxOf(atMs + SLACK_MS, System.currentTimeMillis() + MIN_DELAY_MS)
        try {
            if (canScheduleExact(context)) am.setExact(AlarmManager.RTC, at, pi)
            else am.setWindow(AlarmManager.RTC, at, 60_000L, pi)
        } catch (e: SecurityException) {
            am.setWindow(AlarmManager.RTC, at, 60_000L, pi)
        }
    }

    fun scheduleFinish(context: Context, atMs: Long?) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = intent(context, ClashWidgetReceiver.ACTION_FINISH, 2)
        if (atMs == null) return am.cancel(pi)
        val at = maxOf(atMs + SLACK_MS, System.currentTimeMillis() + MIN_DELAY_MS)
        try {
            if (canScheduleExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancelRedraw(context: Context) = scheduleRedraw(context, null)
}

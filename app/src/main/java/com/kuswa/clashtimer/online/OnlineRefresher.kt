package com.kuswa.clashtimer.online

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import android.graphics.BitmapFactory
import com.kuswa.clashtimer.core.SquadNames
import com.kuswa.clashtimer.data.Names
import com.kuswa.clashtimer.data.StateRepository
import com.kuswa.clashtimer.widget.WidgetIcons
import com.kuswa.clashtimer.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/**
 * Online refresh (1.2 part 3): every saved account's player, war and ranked data.
 * - WorkManager, every 15/30/60 min (setting) with a network connection;
 * - now, on a widget's ⟳ tap and when the app opens;
 * - on unlock, if the data is more than 10 minutes old;
 * - on a widget redraw (alarm or the launcher's 30-min update), in that process, once the data is older than
 *   the refresh interval ([refreshIfDue]). This is the backstop when the phone holds back WorkManager or
 *   kills the process that listens for unlocks (HiOS): the widget's refresh-due alarm is non-wakeup, so
 *   it arrives when the screen comes on, which is when a refresh is worth something.
 *
 * Opt-in: all of it only while an API key is saved. Without one nothing is scheduled and the app makes no
 * network request at all (the timer widgets never need the network).
 */
object OnlineRefresher {
    private const val PERIODIC = "online-refresh"
    private const val NOW = "online-refresh-now"
    private val lock = Mutex()

    /** Extra steps after `/players` (war, ranked), registered by parts 4 and 5. */
    val steps: List<OnlineSync.OnlineStep> get() = OnlineSteps.all

    fun schedule(context: Context, minutes: Int) {
        val request = PeriodicWorkRequestBuilder<OnlineRefreshWorker>(minutes.coerceAtLeast(15).toLong(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(OnlineRefreshWorker.REASON to "periodic"))
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** Schedules the periodic refresh if an API key is saved, else cancels every queued refresh. */
    suspend fun applyKeyState(context: Context) {
        val repo = StateRepository(context.applicationContext)
        if (repo.effectiveApiKey() != null) {
            schedule(context, repo.currentSettings().onlineRefreshMinutes)
        } else {
            WorkManager.getInstance(context).run { cancelUniqueWork(PERIODIC); cancelUniqueWork(NOW) }
        }
    }

    /** One refresh as soon as there is a network; a second request while one is queued is merged into it. */
    fun refreshNow(context: Context, reason: String) {
        val request = OneTimeWorkRequestBuilder<OnlineRefreshWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(OnlineRefreshWorker.REASON to reason))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
    }

    /** Unlock / app open: refresh only when the last attempt is more than 10 minutes old. */
    suspend fun refreshIfStale(context: Context, reason: String) {
        val repo = StateRepository(context.applicationContext)
        if (repo.effectiveApiKey() == null) return
        val now = System.currentTimeMillis() / 1000
        val online = repo.currentOnline()
        if (repo.currentAccounts().tags.any { online.of(it).isStale(now) }) refreshNow(context, reason)
    }

    /** The refresh interval in seconds (the setting, at least 15 min). */
    fun intervalSec(minutes: Int): Long = minutes.coerceAtLeast(15) * 60L

    /** When an account's data is due a refresh (epoch s): its last attempt + the interval. */
    fun dueAt(cache: OnlineCache, minutes: Int): Long = cache.lastAttemptAt + intervalSec(minutes)

    /**
     * Widget redraw: refresh now, here (not through WorkManager), if any account's last attempt is older than
     * the refresh interval. Returns true if it refreshed.
     */
    suspend fun refreshIfDue(context: Context, reason: String): Boolean {
        val repo = StateRepository(context.applicationContext)
        if (repo.effectiveApiKey() == null) return false
        val now = System.currentTimeMillis() / 1000
        val minutes = repo.currentSettings().onlineRefreshMinutes
        val online = repo.currentOnline()
        if (repo.currentAccounts().tags.none { now >= dueAt(online.of(it), minutes) }) return false
        run(context, reason)
        return true
    }

    /** The refresh itself (worker thread). Returns true if every account refreshed without error. */
    suspend fun run(context: Context, reason: String): Boolean = lock.withLock {
        val app = context.applicationContext
        val repo = StateRepository(app)
        val tags = repo.currentAccounts().tags
        if (tags.isEmpty() || repo.effectiveApiKey() == null) return true
        val client = CocClient(key = { repo.apiKeyBlocking() })
        var ok = true
        val lines = mutableListOf<String>()
        for (tag in tags) {
            val now = System.currentTimeMillis() / 1000
            val r = OnlineSync.refresh(client, tag, repo.currentOnline().of(tag), now, steps)
            // Keep reminders marked while this refresh ran (WarNotices writes them in between).
            repo.updateOnline {
                val notified = (it.of(tag).warNotified + r.cache.warNotified).distinct().takeLast(20)
                it.copy(byTag = it.byTag + (tag to r.cache.copy(warNotified = notified)))
            }
            r.player?.name?.takeIf { it.isNotBlank() }?.let { name ->
                repo.updateAccounts { a -> a.update(tag) { it.copy(apiName = name) } to Unit }
            }
            if (r.error != null) ok = false
            lines += "$tag: " + (r.error?.short ?: "ok") + r.notes.joinToString(", ", " (", ")").takeIf { r.notes.isNotEmpty() }.orEmpty()
            // League icon for the Ranked widget, once per tier (own try: an icon must never break the refresh).
            try {
                RankedView.build("", r.cache, true, now).stats?.let { TierIcons.ensure(app, it.tierId, it.tierIconUrl) }
            } catch (_: Throwable) {}
            // Own try: naming squads must never break the refresh.
            r.player?.troops?.takeIf { it.isNotEmpty() }?.let { troops ->
                try {
                    learnSquads(app, repo, tag, troops)?.let { lines += "$tag: $it" }
                } catch (t: Throwable) {
                    lines += "$tag: squad names failed (${t.javaClass.simpleName})"
                }
            }
        }
        repo.log("online", ok, "Online refresh ($reason): " + lines.joinToString("; "))
        WidgetUpdater.updateAll(app, "online")
        ok
    }

    /**
     * Names the export's unnamed squads from the API's troop list ([SquadNames]) and gives each its bundled
     * squad icon (saved like a player-picked icon, which the player can still replace). Returns a log line.
     */
    private suspend fun learnSquads(app: Context, repo: StateRepository, tag: String, troops: List<SquadNames.ApiTroop>): String? {
        val export = repo.currentAccounts().byTag[tag]?.export ?: return null
        val learned = SquadNames.learn(export.troopLevels, troops, Names.load(app))
        if (learned.isEmpty()) return null
        val icons = WidgetIcons.get(app)
        val iconIds = learned.filter { l ->
            val file = l.icon ?: return@filter false
            if (icons.hasBundled(l.id.toString()) || icons.userIcon(l.id.toString()) != null) return@filter false
            val bmp = runCatching { app.assets.open("icons/$file.webp").use { BitmapFactory.decodeStream(it) } }.getOrNull()
            bmp != null && icons.saveUserIcon(l.id, bmp)
        }.map { it.id }
        repo.updateUserItems { u -> u.copy(learned = u.learned + learned.associate { it.id to it.name }, icons = u.icons + iconIds) }
        return "learned " + learned.joinToString { "${it.id} = ${it.name}" }
    }

    /**
     * Unlock: `USER_PRESENT` can't be declared in the manifest (Android 8+), so it is registered while the
     * process lives (the widget's alarms usually keep it alive). Called from [com.kuswa.clashtimer.ClashApp].
     */
    fun registerUnlock(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val pending = goAsync()
                scope.launch {
                    try { refreshIfStale(c, "unlock") } catch (_: Throwable) {} finally { pending.finish() }
                }
            }
        }
        // A system broadcast: RECEIVER_EXPORTED is required to receive it, and it carries no data.
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_EXPORTED)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}

class OnlineRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        OnlineRefresher.run(applicationContext, inputData.getString(REASON) ?: "worker")
        // Errors are shown on the widget and retried at the next run; WorkManager retries add nothing.
        return Result.success()
    }

    companion object {
        const val REASON = "reason"
    }
}

/** Steps after `/players`, in order. Parts 4 (ranked) and 5 (war) add theirs here. */
object OnlineSteps {
    val all: List<OnlineSync.OnlineStep> = listOf(RankedStep, WarStep)
}

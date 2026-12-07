package com.kuswa.clashtimer.core

import kotlinx.serialization.Serializable

/**
 * Per-account storage (plan 1.1 §5.4): one [AppState] per village `tag`, so syncing a second account
 * never overwrites the first one's export, helper links, potions or notification marks. Settings stay global.
 *
 * 1.2: each widget shows the account it is bound to ([WidgetBindings]); [current] (the last synced
 * account) is what a widget set to "Follow" shows. [order] is the player's order on the Accounts screen,
 * also the order a header tap cycles through.
 */
@Serializable
data class Accounts(
    val byTag: Map<String, AppState> = emptyMap(),
    /** Tag of the most recently synced account; null before the first good sync. */
    val current: String? = null,
    /** State before any account exists (only "sync failed" can be in it). */
    val unsynced: AppState = AppState(),
    /** Account order chosen on the Accounts screen; tags missing here follow in first-synced order. */
    val order: List<String> = emptyList(),
) {
    /** What a "Follow" widget shows. */
    val currentState: AppState get() = current?.let(byTag::get) ?: unsynced

    /** Every stored account's tag in the player's order. */
    val tags: List<String> get() = order.filter { it in byTag } + byTag.keys.filter { it !in order }

    /** Every stored account in the player's order. */
    val all: List<Pair<String, AppState>> get() = tags.map { it to byTag.getValue(it) }

    /** The account a widget with [binding] shows: its pinned tag if that account still exists, else [current]. */
    fun tagFor(binding: WidgetBinding): String? = when (binding) {
        is WidgetBinding.Pinned -> binding.tag.takeIf { it in byTag } ?: current
        WidgetBinding.Follow -> current
    }

    fun stateFor(binding: WidgetBinding): AppState = tagFor(binding)?.let(byTag::get) ?: unsynced

    /** Header name of [tag]: the player's name for it, else the online name, else the tag. */
    fun displayName(tag: String?): String {
        val s = tag?.let(byTag::get) ?: return AppSettings.DEFAULT_PLAYER_NAME
        return s.playerName?.trim()?.takeIf { it.isNotEmpty() } ?: s.apiName?.takeIf { it.isNotBlank() } ?: tag
    }

    /** Applies [f] to the most recently synced account (sync failures). */
    fun updateCurrent(f: (AppState) -> AppState): Accounts {
        val tag = current
        return if (tag != null && tag in byTag) copy(byTag = byTag + (tag to f(byTag.getValue(tag))))
        else copy(unsynced = f(unsynced))
    }

    /** Applies [f] to [tag]'s state, or to [unsynced] when [tag] is null or unknown (no account yet). */
    fun updateTag(tag: String?, f: (AppState) -> AppState): Accounts =
        if (tag != null && tag in byTag) copy(byTag = byTag + (tag to f(byTag.getValue(tag)))) else copy(unsynced = f(unsynced))

    fun update(tag: String, f: (AppState) -> AppState): Accounts =
        byTag[tag]?.let { copy(byTag = byTag + (tag to f(it))) } ?: this

    /** Rename; blank = automatic (online name, else tag). */
    fun rename(tag: String, name: String): Accounts =
        update(tag) { it.copy(playerName = AppSettings.cleanName(name).takeIf(String::isNotEmpty)) }

    /** Moves [tag] [delta] places in the order (−1 = up), clamped to the list. */
    fun move(tag: String, delta: Int): Accounts {
        val list = tags.toMutableList()
        val i = list.indexOf(tag).takeIf { it >= 0 } ?: return this
        val j = (i + delta).coerceIn(0, list.lastIndex)
        if (i == j) return this
        list.add(j, list.removeAt(i))
        return copy(order = list)
    }

    /**
     * Removes [tag]. Returns the new accounts and what [restore] needs to undo it. When the removed
     * account was [current], the first remaining account becomes current.
     */
    fun remove(tag: String): Pair<Accounts, Removed?> {
        val state = byTag[tag] ?: return this to null
        val index = tags.indexOf(tag)
        val rest = byTag - tag
        val next = copy(
            byTag = rest,
            order = tags - tag,
            current = if (current == tag) (tags - tag).firstOrNull() else current,
        )
        return next to Removed(tag, state, index, wasCurrent = current == tag)
    }

    /** Undo of [remove] (the snackbar's "Undo"). A newer sync of the same tag in between wins. */
    fun restore(r: Removed): Accounts {
        if (r.tag in byTag) return this
        val list = tags.toMutableList().apply { add(r.index.coerceIn(0, size), r.tag) }
        return copy(
            byTag = byTag + (r.tag to r.state),
            order = list,
            current = if (r.wasCurrent || current == null) r.tag else current,
        )
    }

    /** 1.2 migration: every account without a name of its own gets the old global header name. */
    fun withLegacyName(name: String?): Accounts {
        val clean = name?.let(AppSettings::cleanName)?.takeIf(String::isNotEmpty) ?: return this
        return copy(byTag = byTag.mapValues { (_, s) -> if (s.playerName == null) s.copy(playerName = clean) else s })
    }

    fun encode(): String = AppState.JSON.encodeToString(serializer(), this)

    /** What a removed account needs to come back (kept by the Accounts screen for its undo snackbar). */
    data class Removed(val tag: String, val state: AppState, val index: Int, val wasCurrent: Boolean)

    companion object {
        fun decode(text: String?): Accounts? =
            text?.let { runCatching { AppState.JSON.decodeFromString(serializer(), it) }.getOrNull() }

        /**
         * Stored accounts, or — first start after updating from 1.0.x — the old single state moved into the
         * account of its export's tag. Without an export the old state (e.g. "sync failed") stays unsynced.
         */
        fun load(accountsJson: String?, legacyStateJson: String?): Accounts {
            decode(accountsJson)?.let { return it }
            val old = AppState.decode(legacyStateJson)
            val tag = old.export?.tag ?: return Accounts(unsynced = old)
            return Accounts(byTag = mapOf(tag to old), current = tag)
        }
    }
}

/** Which account a placed widget shows (1.2). */
sealed interface WidgetBinding {
    /** Default: the most recently synced account. */
    data object Follow : WidgetBinding
    data class Pinned(val tag: String) : WidgetBinding
}

/**
 * Every placed widget's [WidgetBinding], keyed by appWidgetId (unique across the timer, war and ranked
 * widgets, so one map serves all of them). Absent = [WidgetBinding.Follow].
 */
@Serializable
data class WidgetBindings(val pinned: Map<Int, String> = emptyMap()) {
    fun of(widgetId: Int): WidgetBinding = pinned[widgetId]?.let(WidgetBinding::Pinned) ?: WidgetBinding.Follow

    fun set(widgetId: Int, binding: WidgetBinding): WidgetBindings = when (binding) {
        WidgetBinding.Follow -> WidgetBindings(pinned - widgetId)
        is WidgetBinding.Pinned -> WidgetBindings(pinned + (widgetId to binding.tag))
    }

    /** Header tap: each saved account in [tags] order, then Follow, then the first account again. */
    fun cycle(widgetId: Int, tags: List<String>): WidgetBindings {
        if (tags.isEmpty()) return set(widgetId, WidgetBinding.Follow)
        val next = when (val b = of(widgetId)) {
            WidgetBinding.Follow -> WidgetBinding.Pinned(tags.first())
            is WidgetBinding.Pinned -> {
                val i = tags.indexOf(b.tag)
                if (i < 0 || i == tags.lastIndex) WidgetBinding.Follow else WidgetBinding.Pinned(tags[i + 1])
            }
        }
        return set(widgetId, next)
    }

    /** Drops removed widgets (onDeleted). */
    fun remove(widgetIds: IntArray): WidgetBindings = WidgetBindings(pinned - widgetIds.toSet())

    fun encode(): String = AppState.JSON.encodeToString(serializer(), this)

    companion object {
        fun decode(text: String?): WidgetBindings =
            text?.let { runCatching { AppState.JSON.decodeFromString(serializer(), it) }.getOrNull() } ?: WidgetBindings()
    }
}

/** Drops taps that come within [windowMs] of the previous one for the same key (header cycling). */
class Debouncer(private val windowMs: Long = 400) {
    private val last = HashMap<String, Long>()

    @Synchronized
    fun accept(key: String, nowMs: Long): Boolean {
        val prev = last[key]
        if (prev != null && nowMs - prev < windowMs) return false
        last[key] = nowMs
        return true
    }
}

/** Finish / helper-ready notifications for every saved account. */
object AccountNotices {
    /**
     * New notices over all accounts, and [accounts] with each account's `notified` marks updated.
     * With more than one account each title says which village (`· Kuswa`, the account's name), and the
     * notification keys carry the tag so two accounts' identical upgrades don't replace each other's notification.
     */
    fun check(accounts: Accounts, settings: AppSettings, names: NameMap, now: Long): Pair<Accounts, List<FinishNotice>> {
        var next = accounts
        val notices = mutableListOf<FinishNotice>()
        val several = accounts.byTag.size > 1
        for ((tag, state) in accounts.all) {
            val r = FinishNotices.check(state, settings, names, now)
            val fresh = r.notices.filter { it.jobKey !in state.notified }
            next = next.update(tag) { it.copy(notified = r.notified) }
            val who = " · " + accounts.displayName(tag)
            notices += fresh.map { n ->
                n.copy(jobKey = "$tag/${n.jobKey}", title = if (several) n.title + who else n.title)
            }
        }
        return next to notices
    }

    /** Earliest wake-up over all accounts (finish or helper ready, + [Finish.GRACE_SEC]). */
    fun alarmAt(accounts: Accounts, settings: AppSettings, now: Long): Long? =
        accounts.byTag.values.mapNotNull { FinishNotices.alarmAt(it, settings, now) }.minOrNull()
}

/** Sync for several accounts: the export's tag picks the account it goes into. */
object AccountSync {
    fun apply(accounts: Accounts, clipboard: String?): Pair<Accounts, SyncLogic.Outcome> {
        val tag = (clipboard?.let(ExportParser::parse) as? ParseResult.Success)?.export?.tag
        if (tag == null) {
            // Not village data: nothing to file it under, so the shown account reports the failure.
            val o = SyncLogic.apply(accounts.currentState, clipboard)
            return accounts.updateCurrent { o.state } to o
        }
        // The stale-export check compares with this tag's own last export only.
        val previous = accounts.byTag[tag]
        val o = SyncLogic.apply(previous ?: AppState(), clipboard)
        return when (o) {
            is SyncLogic.Outcome.Synced -> {
                // A sync replaces the state, so carry the account's own fields over. A new account takes the
                // export's name if it has one; otherwise its name stays automatic (online name, else tag).
                val state = o.state.copy(
                    playerName = previous?.playerName ?: o.export.playerName,
                    apiName = previous?.apiName,
                )
                accounts.copy(byTag = accounts.byTag + (tag to state), current = tag, unsynced = AppState()) to o
            }
            // Older than this account's last sync: its data stays; the shown account says "Sync failed".
            is SyncLogic.Outcome.Failed -> accounts.updateCurrent { it.copy(syncFailed = true) } to o
        }
    }
}

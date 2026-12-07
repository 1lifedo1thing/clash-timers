package com.kuswa.clashtimer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kuswa.clashtimer.core.Accounts
import com.kuswa.clashtimer.core.AppSettings
import com.kuswa.clashtimer.core.AppState
import com.kuswa.clashtimer.core.NameMap
import com.kuswa.clashtimer.core.SyncLog
import com.kuswa.clashtimer.core.SyncLogEntry
import com.kuswa.clashtimer.core.UpgradeTimes
import com.kuswa.clashtimer.core.UserItems
import com.kuswa.clashtimer.core.WidgetBindings
import com.kuswa.clashtimer.BuildConfig
import com.kuswa.clashtimer.online.OnlineStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "clash_timers")

/**
 * All persisted state lives in one Preferences DataStore, each part a JSON string under its own key:
 * [Accounts] (one [AppState] per village tag, since 1.1), [AppSettings], the sync log and [UserItems].
 * 1.0.x kept a single [AppState] under `state_json`; it is moved into its account on first use.
 */
class StateRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    val accounts: Flow<Accounts> = store.data.map(::accountsOf).distinctUntilChanged()
    /** The account the widget shows (the most recently synced one). */
    val state: Flow<AppState> = accounts.map { it.currentState }.distinctUntilChanged()
    val settings: Flow<AppSettings> = store.data.map { AppSettings.decode(it[SETTINGS]) }.distinctUntilChanged()
    val syncLog: Flow<SyncLog> = store.data.map { SyncLog.decode(it[SYNC_LOG]) }.distinctUntilChanged()

    suspend fun currentAccounts(): Accounts = accounts.first()
    suspend fun currentState(): AppState = state.first()
    suspend fun currentSettings(): AppSettings = settings.first()

    /** Atomically read-modify-write all accounts; returns the value [transform] produced. */
    suspend fun <R> updateAccounts(transform: (Accounts) -> Pair<Accounts, R>): R {
        var result: R? = null
        store.edit { prefs ->
            val (next, r) = transform(accountsOf(prefs))
            prefs[ACCOUNTS] = next.encode()
            prefs.remove(STATE) // migrated (1.0.x single state)
            prefs[NAMES_MIGRATED] = "1" // the old global name is now stored in each account (1.2)
            result = r
        }
        @Suppress("UNCHECKED_CAST")
        return result as R
    }

    /**
     * Atomically read-modify-write one account's state ([tag]; null or unknown = the unsynced state);
     * returns the value [transform] produced. Widget taps use the tapped widget's account.
     */
    suspend fun <R> updateAccount(tag: String?, transform: (AppState) -> Pair<AppState, R>): R = updateAccounts { accounts ->
        var r: R? = null
        val next = accounts.updateTag(tag) { state -> transform(state).also { r = it.second }.first }
        @Suppress("UNCHECKED_CAST")
        next to (r as R)
    }

    /**
     * Stored accounts. Until the first write under 1.2, every account without a name of its own shows the
     * old global name (1.0–1.1 had one name for the whole app); the first write stores it per account.
     */
    private fun accountsOf(prefs: Preferences): Accounts {
        val accounts = Accounts.load(prefs[ACCOUNTS], prefs[STATE])
        return if (prefs[NAMES_MIGRATED] == "1") accounts
        else accounts.withLegacyName(AppSettings.decode(prefs[SETTINGS]).playerName)
    }

    /** Online data per account (1.2 part 3). */
    val online: Flow<OnlineStore> = store.data.map { OnlineStore.decode(it[ONLINE]) }.distinctUntilChanged()

    suspend fun currentOnline(): OnlineStore = online.first()

    suspend fun updateOnline(transform: (OnlineStore) -> OnlineStore) {
        store.edit { prefs -> prefs[ONLINE] = transform(OnlineStore.decode(prefs[ONLINE])).encode() }
    }

    /**
     * The Clash of Clans API key: the one saved on the settings screen, else (debug builds only) the
     * `COC_API_KEY` from local.properties. Kept apart from the settings JSON so it never shows up in a log.
     */
    val apiKey: Flow<String?> = store.data.map { it[API_KEY]?.takeIf(String::isNotBlank) }.distinctUntilChanged()

    suspend fun savedApiKey(): String? = apiKey.first()

    suspend fun setApiKey(key: String?) {
        store.edit { prefs -> if (key.isNullOrBlank()) prefs.remove(API_KEY) else prefs[API_KEY] = key.trim() }
    }

    /** The key the client uses (saved, else the debug build's). */
    suspend fun effectiveApiKey(): String? = savedApiKey() ?: BuildConfig.DEV_COC_API_KEY.takeIf { it.isNotBlank() }

    /** For the HTTP client's key provider (called on an IO thread). */
    fun apiKeyBlocking(): String? = kotlinx.coroutines.runBlocking { effectiveApiKey() }

    /** Which account each placed widget shows (1.2). */
    val bindings: Flow<WidgetBindings> = store.data.map { WidgetBindings.decode(it[BINDINGS]) }.distinctUntilChanged()

    suspend fun currentBindings(): WidgetBindings = bindings.first()

    suspend fun updateBindings(transform: (WidgetBindings) -> WidgetBindings): WidgetBindings {
        var out = WidgetBindings()
        store.edit { prefs -> out = transform(WidgetBindings.decode(prefs[BINDINGS])); prefs[BINDINGS] = out.encode() }
        return out
    }

    /** Appends to the on-screen sync log; never throws (it is diagnostics only). */
    suspend fun log(source: String, ok: Boolean?, message: String) {
        runCatching {
            store.edit { prefs ->
                val entry = SyncLogEntry(System.currentTimeMillis() / 1000, source, ok, message)
                prefs[SYNC_LOG] = SyncLog.decode(prefs[SYNC_LOG]).add(entry).encode()
            }
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs -> prefs[SETTINGS] = transform(AppSettings.decode(prefs[SETTINGS])).encode() }
    }

    /** Names and icons the player added on the "Unknown items" screen (all accounts share them). */
    val userItems: Flow<UserItems> = store.data.map { UserItems.decode(it[USER_ITEMS]) }.distinctUntilChanged()

    suspend fun currentUserItems(): UserItems = userItems.first()

    suspend fun updateUserItems(transform: (UserItems) -> UserItems) {
        store.edit { prefs -> prefs[USER_ITEMS] = transform(UserItems.decode(prefs[USER_ITEMS])).encode() }
    }

    private companion object {
        /** 1.0.x single state; read once for the migration, then removed. */
        val STATE = stringPreferencesKey("state_json")
        val ACCOUNTS = stringPreferencesKey("accounts_json")
        val SETTINGS = stringPreferencesKey("settings_json")
        val SYNC_LOG = stringPreferencesKey("sync_log_json")
        val USER_ITEMS = stringPreferencesKey("user_items_json")
        val BINDINGS = stringPreferencesKey("widget_bindings_json")
        val NAMES_MIGRATED = stringPreferencesKey("names_migrated")
        val ONLINE = stringPreferencesKey("online_json")
        val API_KEY = stringPreferencesKey("coc_api_key")
    }
}

/** Bundled `assets/names.json` + `assets/names_overrides.json`, loaded once per process. */
object Names {
    @Volatile private var cached: NameMap? = null

    /** Bundled names only (the "Unknown items" screen compares against these). */
    fun get(context: Context): NameMap = cached ?: synchronized(this) {
        cached ?: run {
            val assets = context.applicationContext.assets
            val generated = assets.open("names.json").bufferedReader().use { it.readText() }
            // A broken overrides file must never take the generated names down with it.
            val overrides = runCatching { assets.open("names_overrides.json").bufferedReader().use { it.readText() } }.getOrNull()
            runCatching { NameMap.fromJson(generated, overrides) }.getOrElse { NameMap.fromJson(generated) }
        }.also { cached = it }
    }

    /** What the widget shows: bundled names with the player's own names on top. */
    suspend fun load(context: Context): NameMap =
        get(context).withUser(StateRepository(context).currentUserItems().allNames)
}

/** Bundled `assets/upgrade_times.json` (full upgrade durations for the progress bars), loaded once. */
object Times {
    @Volatile private var cached: UpgradeTimes? = null

    fun get(context: Context): UpgradeTimes = cached ?: synchronized(this) {
        cached ?: runCatching {
            context.applicationContext.assets.open("upgrade_times.json").bufferedReader().use {
                UpgradeTimes.fromJson(it.readText())
            }
        }.getOrDefault(UpgradeTimes.EMPTY).also { cached = it }
    }
}

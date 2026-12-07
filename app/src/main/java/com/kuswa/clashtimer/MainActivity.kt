package com.kuswa.clashtimer

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.WindowInsets
import com.kuswa.clashtimer.core.Accounts
import com.kuswa.clashtimer.core.AppSettings
import com.kuswa.clashtimer.core.SyncLog
import com.kuswa.clashtimer.core.UserItems
import com.kuswa.clashtimer.core.WidgetBindings
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetModelBuilder
import com.kuswa.clashtimer.data.Names
import com.kuswa.clashtimer.data.StateRepository
import com.kuswa.clashtimer.data.Times
import com.kuswa.clashtimer.online.OnlineRefresher
import com.kuswa.clashtimer.online.OnlineStore
import com.kuswa.clashtimer.online.RankedView
import com.kuswa.clashtimer.online.WarView
import com.kuswa.clashtimer.sync.SyncRunner
import com.kuswa.clashtimer.ui.AppBar
import com.kuswa.clashtimer.ui.ChipTone
import com.kuswa.clashtimer.ui.HelpDialog
import com.kuswa.clashtimer.ui.IconSquare
import com.kuswa.clashtimer.ui.MoreTab
import com.kuswa.clashtimer.ui.OnlineTab
import com.kuswa.clashtimer.ui.SettingsTab
import com.kuswa.clashtimer.ui.Tab
import com.kuswa.clashtimer.ui.VillagesTab
import com.kuswa.clashtimer.ui.WidgetsTab
import com.kuswa.clashtimer.ui.WoodChip
import com.kuswa.clashtimer.ui.WoodNavBar
import com.kuswa.clashtimer.ui.hasApiKey
import com.kuswa.clashtimer.ui.theme.ClashTimerTheme
import com.kuswa.clashtimer.ui.theme.Wood
import com.kuswa.clashtimer.ui.woodBackground
import com.kuswa.clashtimer.widget.WidgetUpdater
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The app (1.2 redesign): five tabs in the widget's wood-and-gold look. Villages (sync and one card per
 * account), Widgets (live preview, look, add a widget), Online (opt-in API key), Settings and More
 * (unknown items, diagnostics, crash report, about). Players usually have no adb/logcat, so More is
 * the diagnostics channel.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dark wood everywhere: light status/navigation bar icons on every phone.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent { ClashTimerTheme { ClashApp(clock = WallClock) } }
    }
}

/** The real clock in ms, one instance for the whole app (see [ClashApp]'s clock). */
val WallClock: () -> Long = { System.currentTimeMillis() }

@Composable
fun ClashApp(
    initialTab: Tab = Tab.VILLAGES,
    /**
     * Milliseconds now: [WallClock] in the app, a fixed clock in the screenshot test. No default value on
     * purpose: with `clock` left to a default (a lambda, a function reference or [WallClock] alike) the
     * app never drew a frame, a white screen in 1.2.0 (reproduced in Android10Test). Passed explicitly it
     * draws.
     */
    clock: () -> Long,
) {
    val context = LocalContext.current
    val repo = remember { StateRepository(context) }
    val times = remember { Times.get(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val userItems by repo.userItems.collectAsState(UserItems())
    // Bundled names with the player's own names on top, like the widget.
    val names = remember(userItems) { Names.get(context).withUser(userItems.allNames) }
    val accounts by repo.accounts.collectAsState(Accounts())
    val settings by repo.settings.collectAsState(AppSettings())
    val log by repo.syncLog.collectAsState(SyncLog())
    val bindings by repo.bindings.collectAsState(WidgetBindings())
    val online by repo.online.collectAsState(OnlineStore())
    val hasKey = hasApiKey()

    var tab by rememberSaveable { mutableStateOf(initialTab) }
    var busy by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(clock() / 1000) }
    var placed by remember { mutableStateOf(emptyList<Pair<Int, WidgetKind>>()) }

    // Online data (1.2): refresh when the app opens if it is more than 10 minutes old (only with a key).
    LaunchedEffect(Unit) { runCatching { OnlineRefresher.refreshIfStale(context, "app open") } }
    // Redraw every widget when the app opens: after an update the launcher may still hold the old
    // version's drawing, whose resource ids no longer match ("Problem loading widget").
    LaunchedEffect(Unit) { runCatching { WidgetUpdater.updateAll(context, "app open") } }
    LaunchedEffect(Unit) {
        while (true) {
            now = clock() / 1000
            placed = runCatching { WidgetUpdater.placed(context) }.getOrDefault(emptyList())
            delay(1_000)
        }
    }

    val models = remember(accounts, settings, names, now) {
        accounts.all.associate { (tag, state) ->
            tag to WidgetModelBuilder.build(state, settings, names, times, now, playerName = accounts.displayName(tag))
        }
    }
    val currentModel = remember(accounts, settings, names, now) {
        WidgetModelBuilder.build(accounts.currentState, settings, names, times, now, playerName = accounts.displayName(accounts.current))
    }
    val rankedView = remember(accounts, online, hasKey, now / 60) {
        RankedView.build(accounts.displayName(accounts.current), online.of(accounts.current), hasKey, now)
    }
    val warView = remember(accounts, online, hasKey, now / 60) {
        WarView.build(accounts.displayName(accounts.current), online.of(accounts.current), hasKey, now)
    }
    val widgetsShowing = remember(placed, bindings, accounts) {
        placed.mapNotNull { (id, _) -> accounts.tagFor(bindings.of(id)) }.groupingBy { it }.eachCount()
    }

    fun message(text: String) { scope.launch { snackbar.showSnackbar(text) } }
    fun changeSettings(change: (AppSettings) -> AppSettings) {
        scope.launch {
            repo.updateSettings(change)
            SyncRunner.refreshWidgets(context, "app")
        }
    }
    val sync = {
        busy = true
        val text = SyncRunner.readClipboard(context) // read now, while this screen has focus
        scope.launch {
            SyncRunner.sync(context, text, "app")
            now = clock() / 1000
            busy = false
        }
        Unit
    }

    Box(Modifier.fillMaxSize().woodBackground()) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = { WoodNavBar(tab, { tab = it }) },
        ) { padding ->
            Column(Modifier.padding(padding).statusBarsPadding()) {
                when (tab) {
                    Tab.VILLAGES -> AppBar("Clash Timers") {
                        IconSquare("Help", onClick = { help = true }) { Text("?", color = Wood.Sub, fontSize = 16.sp) }
                    }
                    Tab.WIDGETS -> AppBar("Widgets") {
                        IconSquare("Refresh widgets", onClick = {
                            scope.launch { SyncRunner.refreshWidgets(context, "app"); message("Widgets redrawn") }
                        }) { Icon(painterResource(R.drawable.ic_sync), contentDescription = null, tint = Wood.Sub, modifier = Modifier.size(18.dp)) }
                    }
                    Tab.ONLINE -> AppBar("Online") { if (hasKey) WoodChip("On", ChipTone.ON) else WoodChip("Off") }
                    Tab.SETTINGS -> AppBar("Settings")
                    Tab.MORE -> AppBar("More")
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (tab) {
                        Tab.VILLAGES -> VillagesTab(
                            accounts, models, log, settings.countdownStyle, widgetsShowing, now, busy, sync, snackbar,
                        )
                        Tab.WIDGETS -> WidgetsTab(currentModel, rankedView, warView, settings, placed, now / 60, now * 1000, ::changeSettings, ::message)
                        Tab.ONLINE -> OnlineTab(accounts, settings, now, ::message)
                        Tab.SETTINGS -> SettingsTab(settings, accounts.currentState.export, now, ::changeSettings)
                        Tab.MORE -> MoreTab(
                            accounts, userItems, currentModel, settings.countdownStyle, log, placed,
                            onRefreshWidgets = {
                                scope.launch { val n = SyncRunner.refreshWidgets(context, "app"); message("Redrew $n widget(s)") }
                            },
                            onMessage = ::message,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
    if (help) HelpDialog { help = false }
}

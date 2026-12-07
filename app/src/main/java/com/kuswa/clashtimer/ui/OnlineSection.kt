package com.kuswa.clashtimer.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kuswa.clashtimer.BuildConfig
import com.kuswa.clashtimer.core.Accounts
import com.kuswa.clashtimer.core.AppSettings
import com.kuswa.clashtimer.data.StateRepository
import com.kuswa.clashtimer.online.OnlineRefresher
import com.kuswa.clashtimer.online.OnlineStatus
import com.kuswa.clashtimer.online.OnlineStore
import com.kuswa.clashtimer.ui.theme.Wood
import kotlinx.coroutines.launch

/** The proxy's fixed IP, which the player's key must allow. */
const val PROXY_IP = "45.79.218.79"

/** True when an API key is saved (or, in a debug build, set in local.properties). */
@Composable
fun hasApiKey(): Boolean {
    val context = LocalContext.current
    val repo = remember { StateRepository(context) }
    val saved by repo.apiKey.collectAsState(null)
    return saved != null || BuildConfig.DEV_COC_API_KEY.isNotBlank()
}

/**
 * Online (1.2 part 3): the player's own Clash of Clans API key (stored in DataStore, shown masked, never
 * logged), what is sent where, the refresh interval and each account's last refresh. Off until a key is saved.
 */
@Composable
fun OnlineTab(accounts: Accounts, settings: AppSettings, now: Long, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val repo = remember { StateRepository(context) }
    val scope = rememberCoroutineScope()
    val saved by repo.apiKey.collectAsState(null)
    val online by repo.online.collectAsState(OnlineStore())
    var draft by remember { mutableStateOf("") }
    val hasKey = saved != null || BuildConfig.DEV_COC_API_KEY.isNotBlank()

    WoodCard(title = "War & ranked data") {
        CardText(
            "Optional. The timer widgets never need the internet. With your own free Clash of Clans API key, " +
                "the app can also fetch war and ranked data, and names for new troops.",
        )
        if (!hasKey) {
            Text("How to get a key", style = lilita(14f))
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                KEY_STEPS.forEachIndexed { i, step -> Step(i + 1, step) }
            }
            ButtonRow {
                SlotButton("Copy IP $PROXY_IP", onClick = {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("IP", PROXY_IP))
                    onMessage("Copied $PROXY_IP")
                }, tone = Tone.GOLD)
            }
        } else {
            Note(if (saved != null) "API key: saved on this phone." else "API key: from this debug build (local.properties).", color = Wood.Ok)
        }
        WoodTextField(
            value = draft,
            onValueChange = { draft = it.trim() },
            placeholder = if (saved != null) "Paste a new key to replace it" else "Paste your API key",
            visualTransformation = PasswordVisualTransformation(),
        )
        GoldButton("Save key", enabled = draft.isNotBlank(), onClick = {
            val key = draft
            draft = ""
            scope.launch {
                repo.setApiKey(key)
                OnlineRefresher.applyKeyState(context)
                OnlineRefresher.refreshNow(context, "key saved")
                onMessage("Key saved. Refreshing...")
            }
        })
        if (saved != null) {
            SlotButton("Remove key", tone = Tone.RED, onClick = {
                scope.launch {
                    repo.setApiKey(null)
                    OnlineRefresher.applyKeyState(context)
                    onMessage("Key removed. The app no longer uses the internet.")
                }
            })
        }
    }

    WoodCard(title = "What is sent where") {
        CardText(
            "Your key and your village tags go to the RoyaleAPI proxy (cocproxy.royaleapi.dev), which passes " +
                "the requests on to Supercell's official API. Your league's icon is downloaded once from " +
                "Supercell's image server (api-assets.clashofclans.com). Nothing else leaves the phone: no village data, " +
                "no account, no ads, no tracking. Without a key the app makes no network request at all.",
        )
    }

    WoodCard(title = "Refresh", modifier = Modifier.alpha(if (hasKey) 1f else 0.5f)) {
        if (!hasKey) {
            Note("Works once a key is saved.")
            return@WoodCard
        }
        SettingLine("Refresh every", divider = false)
        Segmented(listOf(15 to "15 min", 30 to "30 min", 60 to "60 min"), settings.onlineRefreshMinutes, { m ->
            scope.launch {
                repo.updateSettings { it.copy(onlineRefreshMinutes = m) }
                OnlineRefresher.applyKeyState(context)
            }
        })
        for (tag in accounts.tags) {
            KeyValue(accounts.displayName(tag), OnlineStatus.text(online.of(tag), now))
        }
        SlotButton("Refresh now", onClick = {
            OnlineRefresher.refreshNow(context, "app button")
            onMessage("Refreshing when the phone is online...")
        })
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Wood.GoldHi, Wood.GoldLo)))
                .border(1.dp, Wood.GoldEdge, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text("$n", style = lilita(12f, Wood.GoldInk, null)) }
        CardText(text, Modifier.weight(1f))
    }
}

/** Creating a key for the RoyaleAPI proxy (its fixed IP is what the key must allow). */
private val KEY_STEPS = listOf(
    "Create a free account at developer.clashofclans.com (separate from your game account) and sign in.",
    "My Account > Create New Key. Any name and description.",
    "Allowed IP addresses: $PROXY_IP (the RoyaleAPI proxy the app uses).",
    "Open the key, copy the long token and paste it below.",
)

package com.kuswa.clashtimer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuswa.clashtimer.R
import com.kuswa.clashtimer.core.Accounts
import com.kuswa.clashtimer.core.AppState
import com.kuswa.clashtimer.core.CountdownStyle
import com.kuswa.clashtimer.core.FooterTone
import com.kuswa.clashtimer.core.RowKind
import com.kuswa.clashtimer.core.SyncLog
import com.kuswa.clashtimer.core.WidgetModel
import com.kuswa.clashtimer.core.WidgetModelBuilder
import com.kuswa.clashtimer.data.StateRepository
import com.kuswa.clashtimer.sync.SyncRunner
import com.kuswa.clashtimer.ui.theme.Lilita
import com.kuswa.clashtimer.ui.theme.Wood
import kotlinx.coroutines.launch

/**
 * Villages (home): the Sync card, then one card per saved account with its next finishes. The ⋮ menu
 * renames, moves (the order a widget's name tap cycles through) or deletes an account (with Undo).
 */
@Composable
fun VillagesTab(
    accounts: Accounts,
    models: Map<String, WidgetModel>,
    log: SyncLog,
    style: CountdownStyle,
    widgetsShowing: Map<String, Int>,
    now: Long,
    busy: Boolean,
    onSync: () -> Unit,
    snackbar: SnackbarHostState,
) {
    val context = LocalContext.current
    val repo = remember { StateRepository(context) }
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }

    fun change(f: (Accounts) -> Accounts) = scope.launch {
        repo.updateAccounts { f(it) to Unit }
        SyncRunner.refreshWidgets(context, "app")
    }

    WoodCard(title = "Sync your village") {
        CardText(
            "In Clash: Settings > Data Export > Copy, then tap Sync. The widget's Sync button and the " +
                "\"Clash Sync\" quick settings tile do the same.",
        )
        GoldButton(if (busy) "Syncing..." else "Sync from clipboard", onSync, enabled = !busy, icon = R.drawable.ic_sync)
        val last = log.lastResult
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            when {
                last == null -> Note("No sync yet.", Modifier.weight(1f))
                last.ok == false -> Note(
                    "Sync failed · ${WidgetModelBuilder.formatAgo(now - last.at)}: ${SyncRunner.plainText(last.message)}",
                    Modifier.weight(1f),
                    color = Wood.Error,
                )
                else -> Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(13.dp))
                    Note(
                        " Synced ${accounts.displayName(accounts.current)} · ${WidgetModelBuilder.formatAgo(now - last.at)}",
                        color = Wood.Ok,
                    )
                }
            }
            accounts.currentState.export?.let { e ->
                val jobs = e.builderJobs.size + e.labJobs.size + e.petJobs.size
                Note("$jobs jobs")
            }
        }
    }

    if (accounts.byTag.isEmpty()) {
        WoodCard(title = "No village yet") {
            CardText(
                "Copy your village data in Clash of Clans and tap Sync. Each account you sync gets its own " +
                    "card here, and every widget can show any of them.",
            )
        }
        return
    }

    val tags = accounts.tags
    for ((i, tag) in tags.withIndex()) {
        val state = accounts.byTag.getValue(tag)
        val model = models[tag] ?: continue
        val open = (expanded ?: accounts.current) == tag
        VillageCard(
            tag = tag,
            name = accounts.displayName(tag),
            state = state,
            model = model,
            style = style,
            open = open,
            current = tag == accounts.current,
            widgets = widgetsShowing[tag] ?: 0,
            now = now,
            onToggle = { expanded = if (open) "" else tag },
            menu = VillageMenu(
                onRename = { renaming = tag },
                onUp = if (i > 0) ({ change { it.move(tag, -1) } }) else null,
                onDown = if (i < tags.lastIndex) ({ change { it.move(tag, 1) } }) else null,
                onDelete = {
                    scope.launch {
                        val removed = repo.updateAccounts { it.remove(tag) }
                        SyncRunner.refreshWidgets(context, "app")
                        if (removed != null) {
                            val r = snackbar.showSnackbar(
                                "Deleted ${accounts.displayName(tag)}", actionLabel = "Undo", duration = SnackbarDuration.Long,
                            )
                            if (r == SnackbarResult.ActionPerformed) {
                                repo.updateAccounts { it.restore(removed) to Unit }
                                SyncRunner.refreshWidgets(context, "app")
                            }
                        }
                    }
                },
            ),
        )
    }
    Note(
        "Another account? Copy its export and Sync: it gets its own card. Tap a widget's name to switch the village it shows.",
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        align = TextAlign.Center,
    )

    renaming?.let { tag ->
        val s = accounts.byTag[tag]
        PlayerNameDialog(
            current = s?.playerName,
            automatic = s?.apiName?.takeIf { it.isNotBlank() } ?: tag,
            onDone = { name -> change { it.rename(tag, name) }; renaming = null },
            onDismiss = { renaming = null },
        )
    }
}

class VillageMenu(
    val onRename: () -> Unit,
    val onUp: (() -> Unit)?,
    val onDown: (() -> Unit)?,
    val onDelete: () -> Unit,
)

@Composable
private fun VillageCard(
    tag: String,
    name: String,
    state: AppState,
    model: WidgetModel,
    style: CountdownStyle,
    open: Boolean,
    current: Boolean,
    widgets: Int,
    now: Long,
    onToggle: () -> Unit,
    menu: VillageMenu,
) {
    var allBuilders by rememberSaveable(tag) { mutableStateOf(false) }
    val export = state.export
    WoodCard(Modifier.clickable(onClickLabel = if (open) "Collapse" else "Expand", onClick = onToggle), padding = if (open) 12.dp else 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TownHallBadge()
            Column(Modifier.weight(1f)) {
                Text(
                    buildAnnotatedString {
                        append(name)
                        export?.townHallLevel?.let {
                            withStyle(SpanStyle(fontSize = 12.sp, color = Wood.Gold)) { append("  TH$it") }
                        }
                    },
                    style = lilita(19f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val parts = buildList {
                    if (open) add(tag)
                    export?.let { add("synced " + WidgetModelBuilder.formatAgo(now - it.timestamp)) }
                    if (open && widgets > 0) add("on $widgets widget" + if (widgets == 1) "" else "s")
                    if (!open) freeSummary(model)?.let(::add)
                    if (state.syncFailed) add("last sync failed")
                }
                Note(parts.joinToString(" · "), color = if (state.syncFailed) Wood.Error else Wood.Dim)
            }
            if (!open) {
                freeChip(model)?.let { WoodChip(it, ChipTone.ON) }
            }
            MenuButton(menu, current)
        }
        if (!open || !model.hasData) return@WoodCard

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WoodChip(model.buildersLabel.lowercase().replaceFirstChar(Char::uppercase), ChipTone.GOLD)
            if (model.goblinWorking) WoodChip("+ Goblin", ChipTone.ON)
            for (part in model.footerLeft) {
                val tone = when {
                    part.check -> ChipTone.ON
                    part.tone == FooterTone.IDLE -> ChipTone.IDLE
                    part.tone == FooterTone.ERROR -> ChipTone.ERROR
                    else -> ChipTone.PLAIN
                }
                WoodChip(SyncRunner.plainText(part.text), tone, check = part.check)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val builders = if (allBuilders) model.builderRows else model.builderRows.take(1)
            builders.forEach { TimerRow(it, style) }
            model.labRows.forEach { TimerRow(it, style) }
            TimerRow(model.petRow, style)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val next = model.builderRows.firstOrNull { it.kind == RowKind.RUNNING && !it.goblin }
            Text(
                buildAnnotatedString {
                    when {
                        model.buildersBusy < model.buildersTotal -> withStyle(SpanStyle(color = Wood.Ok)) { append("A builder is free") }
                        next != null -> {
                            append("Next builder free in ")
                            withStyle(SpanStyle(fontFamily = Lilita, color = Wood.Gold, fontSize = 12.sp)) {
                                append(WidgetModelBuilder.formatRemaining(next.remaining))
                            }
                        }
                    }
                },
                fontSize = 11.sp,
                color = Wood.Dim,
                modifier = Modifier.weight(1f),
            )
            val more = model.builderRows.size - 1
            if (more > 0) {
                Text(
                    if (allBuilders) "Show fewer" else "+$more more builder" + if (more == 1) "" else "s",
                    fontSize = 11.sp,
                    color = Wood.Gold,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { allBuilders = !allBuilders }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** `lab free`, `2 builders free`, for a collapsed card. */
private fun freeSummary(m: WidgetModel): String? {
    if (!m.hasData) return null
    val free = buildList {
        val b = m.buildersTotal - m.buildersBusy
        if (b > 0) add(if (b == 1) "builder free" else "$b builders free")
        if (m.labRow.kind != RowKind.RUNNING) add("lab free")
        if (m.petRow.kind != RowKind.RUNNING) add("pet house free")
    }
    return free.joinToString(", ").ifEmpty { null }
}

private fun freeChip(m: WidgetModel): String? = when {
    !m.hasData -> null
    m.buildersBusy < m.buildersTotal -> "Builder free"
    m.labRow.kind != RowKind.RUNNING -> "Lab free"
    m.petRow.kind != RowKind.RUNNING -> "Pets free"
    else -> null
}

@Composable
private fun TownHallBadge() {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(42.dp)
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.3f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
        contentAlignment = Alignment.Center,
    ) {
        val icon = gameIcon(listOf("1000001"), 34.dp)
        if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(34.dp))
        else Icon(painterResource(R.drawable.ic_cat_building), contentDescription = null, tint = Wood.Sub)
    }
}

@Composable
private fun MenuButton(menu: VillageMenu, current: Boolean) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconSquare("Village menu", onClick = { open = true }) {
            Text("⋮", color = Wood.Sub, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (current) {
                DropdownMenuItem(text = { Text("Last synced village", color = Wood.Dim) }, onClick = {}, enabled = false)
            }
            DropdownMenuItem(text = { Text("Rename") }, onClick = { open = false; menu.onRename() })
            menu.onUp?.let { up -> DropdownMenuItem(text = { Text("Move up") }, onClick = { open = false; up() }) }
            menu.onDown?.let { down -> DropdownMenuItem(text = { Text("Move down") }, onClick = { open = false; down() }) }
            DropdownMenuItem(text = { Text("Delete", color = Wood.Error) }, onClick = { open = false; menu.onDelete() })
        }
    }
}

/** The "?" on the Villages bar. */
@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("How it works", style = lilita(20f, Wood.Gold)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (line in HELP) CardText(line)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

private val HELP = listOf(
    "1. In Clash of Clans: Settings > Data Export > Copy.",
    "2. Tap Sync here, on the widget or on the \"Clash Sync\" tile. The app reads the copied data once; nothing leaves the phone.",
    "3. Put a widget on the home screen (Widgets tab). On the widget, + links a helper to a job and the potion buttons add an hour of boost.",
    "Sync again after you start new upgrades, so the widget knows about them.",
)

package com.kuswa.clashtimer.ui

import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.kuswa.clashtimer.core.Accounts
import com.kuswa.clashtimer.core.CountdownStyle
import com.kuswa.clashtimer.core.Countdown
import com.kuswa.clashtimer.core.LayoutMode
import com.kuswa.clashtimer.core.RowButton
import com.kuswa.clashtimer.core.RowKind
import com.kuswa.clashtimer.core.SizeClass
import com.kuswa.clashtimer.core.SyncLog
import com.kuswa.clashtimer.core.SyncLogEntry
import com.kuswa.clashtimer.core.UserItems
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetModel
import com.kuswa.clashtimer.core.WidgetModelBuilder
import com.kuswa.clashtimer.core.WidgetRow
import com.kuswa.clashtimer.data.Times
import com.kuswa.clashtimer.sync.SyncRunner
import com.kuswa.clashtimer.ui.theme.Wood
import com.kuswa.clashtimer.widget.WidgetAlarm
import com.kuswa.clashtimer.widget.WidgetIcons
import com.kuswa.clashtimer.widget.WidgetRenderer
import com.kuswa.clashtimer.widget.WidgetUpdater
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM HH:mm:ss")
private fun fmt(epochSec: Long): String = TIME.format(Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()))

/**
 * More: Unknown items, diagnostics (players usually have no adb/logcat, so this is the diagnostics
 * channel), the last crash and About.
 */
@Composable
fun MoreTab(
    accounts: Accounts,
    userItems: UserItems,
    model: WidgetModel,
    style: CountdownStyle,
    log: SyncLog,
    placed: List<Pair<Int, WidgetKind>>,
    onRefreshWidgets: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var showPreview by remember { mutableStateOf(false) }

    UnknownItemsCard(accounts.all.mapNotNull { it.second.export }, userItems)

    WoodCard(title = "Diagnostics") {
        val last = log.lastResult
        KeyValue(
            "Last sync",
            if (last == null) "none" else "${if (last.ok == true) "OK" else "FAILED"} · ${fmt(last.at)} · ${last.source}",
            if (last?.ok == false) Wood.Error else Wood.Ok,
        )
        if (last != null) Note(SyncRunner.plainText(last.message), color = if (last.ok == false) Wood.Error else Wood.Dim)
        accounts.currentState.export?.let { KeyValue("Export copied", "${fmt(it.timestamp)} · ${it.tag}") }
        KeyValue("Widgets placed", placed.size.toString())
        val report = remember(placed, model.allRows.size) { runCatching { widgetSizeReport(context, model, placed) }.getOrDefault("") }
        if (report.isNotEmpty()) Note(report)
        KeyValue("Icons bundled", WidgetIcons.get(context).available.size.toString())
        KeyValue("Upgrade times known", Times.get(context).size.toString())
        val exact = WidgetAlarm.canScheduleExact(context)
        KeyValue("Exact alarms", if (exact) "allowed" else "not allowed (1-min window)", if (exact) Wood.Ok else Wood.Idle)
        ButtonRow {
            if (!exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SlotButton("Allow exact alarms", tone = Tone.GOLD, onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).setData(Uri.parse("package:${context.packageName}")),
                        )
                    }
                })
            }
            SlotButton("Refresh widgets", onClick = onRefreshWidgets)
            SlotButton(if (showPreview) "Hide widget text" else "Widget as text", onClick = { showPreview = !showPreview })
        }
        if (showPreview) {
            Note("What the widget should show, so a drawing problem can be told apart from a data problem:")
            MonoBox(widgetPreview(model, style))
        }
        Groove()
        SettingLine("Recent activity", divider = false) {
            SlotButton("Copy log", onClick = {
                val text = SyncRunner.plainText(log.entries.joinToString("\n") { it.line() })
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Clash Timers log", text))
                onMessage("Log copied")
            })
        }
        if (log.entries.isEmpty()) Note("Nothing yet.")
        else MonoBox(SyncRunner.plainText(log.entries.take(40).joinToString("\n") { it.line() }))
    }

    CrashCard()
    AboutCard()
}

private fun SyncLogEntry.line(): String {
    val mark = when (ok) { true -> "OK"; false -> "FAIL"; null -> "·" }
    return "${fmt(at)}  [$source] $mark  $message"
}

/** Each placed widget's size as the launcher reports it, and which layout it gets. */
private fun widgetSizeReport(context: Context, model: WidgetModel, placed: List<Pair<Int, WidgetKind>>): String {
    val manager = AppWidgetManager.getInstance(context)
    val rows = model.allRows.size
    return placed.joinToString("\n") { (id, kind) ->
        val o = manager.getAppWidgetOptions(id)
        val w = WidgetRenderer.reportedWidthDp(o)
        val h = WidgetRenderer.reportedHeightDp(o)
        val size = if (w != null && h != null) "${w}×${h} dp" else "size not reported"
        val sizeClass = WidgetRenderer.sizeClass(kind, o)
        val rowSize = if (sizeClass !in FULL_LAYOUT_CLASSES) "" else " · " + when (WidgetRenderer.layoutMode(o, rows)) {
            LayoutMode.NORMAL -> "30 dp rows"
            LayoutMode.COMPACT -> "compact 25 dp rows"
            LayoutMode.DENSE -> "dense 22 dp rows"
            LayoutMode.SUMMARY -> "one line per section"
        }
        val sizes = WidgetRenderer.reportedSizes(o).joinToString(", ") { "${it.width.toInt()}×${it.height.toInt()}" }
        "#$id ${kind.name.lowercase()}: $size · $sizeClass$rowSize" +
            (if (sizes.isNotEmpty()) " · launcher sizes $sizes dp" else "")
    }
}

/** The widget model as text, so a rendering problem can be told apart from a data problem. */
fun widgetPreview(m: WidgetModel, style: CountdownStyle): String = SyncRunner.plainText(buildString {
    appendLine("${m.title}   [Sync]")
    if (!m.hasData) {
        append(if (m.syncFailed) WidgetModelBuilder.SYNC_FAILED else WidgetModelBuilder.NO_DATA)
        return@buildString
    }
    fun line(r: WidgetRow) {
        val time = if (r.kind == RowKind.RUNNING && style == CountdownStyle.TIME_LEFT) Countdown.text(r.remaining)
        else r.statusText(style)
        val button = when (r.button) {
            RowButton.NONE -> ""
            RowButton.LINK -> " [+]"
            RowButton.APPRENTICE -> " [Apprentice]"
            RowButton.LAB_ASSISTANT -> " [Assistant]"
        }
        val goblin = if (r.goblin) "GOBLIN " else ""
        val label = if (r.kind == RowKind.RUNNING) r.label else r.name // finished rows: name only
        val id = r.unknownId?.let { " ($it)" } ?: "" // raw ID only here, never on the widget
        appendLine("  $goblin$label$id | $time | ${(r.progress * 100).toInt()}%$button")
    }
    appendLine("${m.buildersLabel}${if (m.goblinWorking) " + Goblin" else ""}   [${m.bite.text}] [${m.builderPotion.text}]")
    m.builderRows.forEach(::line)
    appendLine("LAB   [${m.studySoup.text}] [${m.researchPotion.text}]")
    m.labRows.forEach(::line)
    appendLine("PETS   [${m.petPotion.text}]")
    line(m.petRow)
    // The phone's system font may not draw ✓ either, so the preview spells it out.
    append(m.footerLeft.joinToString("\n") { it.text + if (it.check) " [ready]" else "" }).append("   ").append(m.footerRight)
})

private val FULL_LAYOUT_CLASSES = setOf(SizeClass.MEDIUM, SizeClass.FULL, SizeClass.LARGE)

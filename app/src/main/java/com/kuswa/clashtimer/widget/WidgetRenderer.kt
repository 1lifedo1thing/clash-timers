package com.kuswa.clashtimer.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.util.LruCache
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import com.kuswa.clashtimer.R
import com.kuswa.clashtimer.core.AppSettings
import com.kuswa.clashtimer.core.BoostPill
import com.kuswa.clashtimer.core.Countdown
import com.kuswa.clashtimer.core.CountdownStyle
import com.kuswa.clashtimer.core.FallbackIcon
import com.kuswa.clashtimer.core.Finish
import com.kuswa.clashtimer.core.FooterPart
import com.kuswa.clashtimer.core.FooterTone
import com.kuswa.clashtimer.core.GameIds
import com.kuswa.clashtimer.core.LayoutMode
import com.kuswa.clashtimer.core.RowButton
import com.kuswa.clashtimer.core.RowKind
import com.kuswa.clashtimer.core.SizeClass
import com.kuswa.clashtimer.core.WidgetActions
import com.kuswa.clashtimer.core.WidgetContent
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetLayout
import com.kuswa.clashtimer.core.WidgetLook
import com.kuswa.clashtimer.core.WidgetModel
import com.kuswa.clashtimer.core.WidgetModelBuilder
import com.kuswa.clashtimer.core.WidgetRow
import com.kuswa.clashtimer.sync.SyncActivity
import com.kuswa.clashtimer.widget.WidgetTokens.Layout
import com.kuswa.clashtimer.widget.WidgetTokens.Painter
import com.kuswa.clashtimer.widget.WidgetTokens.Role
import com.kuswa.clashtimer.widget.WidgetTokens.Size
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Maps a [WidgetModel] onto the widget layouts (1.2 part 6): one renderer for every picker entry
 * ([WidgetKind]), every size class ([SizeClass]) and the shared look settings ([WidgetLook]).
 *
 * - TINY: `widget_tiny.xml`, the next free builder (or lab/pet) and its countdown.
 * - SMALL / TALL: `widget_list.xml` with one-line rows (`widget_row_narrow.xml`).
 * - WIDE: `widget_list.xml` with chips (`widget_chip.xml`) in one or two rows.
 * - MEDIUM / FULL / LARGE: `widget_root.xml` + `widget_row*.xml`, the full design.
 *
 * On Android 12+ one RemoteViews per size the launcher may show (portrait, landscape) is sent, so the
 * launcher switches between them without asking the app.
 */
class WidgetRenderer(private val context: Context) {

    private val pkg = context.packageName
    private val icons = WidgetIcons.get(context)
    private val density = context.resources.displayMetrics.density
    private var widgetId = 0

    /**
     * True when the last [render] drew minute text that changes on its own (chips, a TINY day count, rows
     * without the live countdown): the updater then also schedules the minute edges.
     */
    var usedStaticText = false
        private set

    /** The settings a render depends on. */
    data class Look(
        val live: Boolean = true,
        val style: CountdownStyle = CountdownStyle.TIME_LEFT,
        val look: WidgetLook = WidgetLook(),
    ) {
        companion object {
            fun of(s: AppSettings) = Look(s.liveCountdown, s.countdownStyle, s.look)
        }
    }

    fun render(
        model: WidgetModel,
        kind: WidgetKind,
        look: Look,
        options: Bundle?,
        /** The widget drawn: its buttons act on its own account, and its name cycles the account. */
        widgetId: Int = 0,
        nowMs: Long = System.currentTimeMillis(),
        elapsed: Long = SystemClock.elapsedRealtime(),
    ): RemoteViews {
        usedStaticText = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sizes = reportedSizes(options)
            if (sizes.size > 1) {
                return RemoteViews(sizes.associateWith { renderSized(model, kind, look, it.width, it.height, widgetId, nowMs, elapsed) })
            }
        }
        val w = reportedWidthDp(options)?.toFloat() ?: kind.defaultWidthDp
        val h = reportedHeightDp(options)?.toFloat() ?: kind.defaultHeightDp
        return renderSized(model, kind, look, w, h, widgetId, nowMs, elapsed)
    }

    /** One size: picks the size class and draws its layout. Used directly by the screenshot tests. */
    fun renderSized(
        model: WidgetModel,
        kind: WidgetKind,
        look: Look,
        widthDp: Float,
        heightDp: Float,
        widgetId: Int = 0,
        nowMs: Long = System.currentTimeMillis(),
        elapsed: Long = SystemClock.elapsedRealtime(),
    ): RemoteViews {
        this.widgetId = widgetId
        val size = kind.sizeClass(widthDp, heightDp)
        val p = Painter(WidgetTokens.paint(look.look.theme, context.resources.configuration), look.look.scale(size))
        val t = Ctx(model, kind, look, p, widthDp, heightDp, nowMs, elapsed)
        return when (size) {
            SizeClass.TINY -> tiny(t)
            SizeClass.SMALL, SizeClass.TALL -> list(t, size)
            SizeClass.WIDE -> chips(t)
            SizeClass.MEDIUM, SizeClass.FULL, SizeClass.LARGE -> full(t, size)
        }
    }

    private class Ctx(
        val model: WidgetModel, val kind: WidgetKind, val look: Look, val p: Painter,
        val w: Float, val h: Float, val nowMs: Long, val elapsed: Long,
    )

    private fun panel(rv: RemoteViews, look: WidgetLook) {
        rv.setInt(R.id.panel_bg, "setImageAlpha", look.alpha)
    }

    /** A row whose finish is within [Finish.GRACE_SEC] of now is drawn as finished (never a chronometer at 0). */
    private fun settled(row: WidgetRow, nowMs: Long): WidgetRow =
        if (row.kind == RowKind.RUNNING && row.finishAt != null && Finish.isDone(row.finishAt, nowMs / 1000)) {
            row.copy(kind = RowKind.COMPLETED, button = RowButton.NONE, remaining = 0, progress = 1f)
        } else row

    // ---------------------------------------------------------------- TINY

    private fun tiny(t: Ctx): RemoteViews {
        val rv = RemoteViews(pkg, t.p.layout(Layout.TINY))
        panel(rv, t.look.look)
        rv.setOnClickPendingIntent(R.id.panel, syncIntent())
        val iconPx = (22 * density).roundToInt()
        val narrow = t.w < 100
        val timeDp = if (narrow) Size.TINY_TIME_NARROW else Size.TINY_TIME
        t.p.size(rv, R.id.tiny_chrono, timeDp, always = true)
        t.p.size(rv, R.id.tiny_text, timeDp, always = true)
        t.p.size(rv, R.id.tiny_label, Size.TINY_LABEL)
        fun text(s: String) {
            rv.setViewVisibility(R.id.tiny_chrono, View.GONE)
            rv.setViewVisibility(R.id.tiny_text, View.VISIBLE)
            rv.setTextViewText(R.id.tiny_text, s)
        }
        fun label(s: String) {
            if (t.w >= 110) {
                rv.setViewVisibility(R.id.tiny_label, View.VISIBLE)
                rv.setTextViewText(R.id.tiny_label, s)
            }
        }

        if (!t.model.hasData) {
            rv.setImageViewResource(R.id.tiny_icon, R.drawable.ic_sync)
            text("Sync")
            return rv
        }
        val row = WidgetContent.tinyRow(t.model, t.kind)?.let { settled(it, t.nowMs) }
        if (t.kind.builders && (row == null || row.kind != RowKind.RUNNING)) {
            // Every regular builder is free: say how many instead of a countdown.
            setIcon(rv, R.id.tiny_icon, listOf(GameIds.BUILDERS_HUT), FallbackIcon.BUILDING, iconPx)
            text("${WidgetContent.freeBuilders(t.model)} free")
            label("Builders")
            return rv
        }
        row ?: return rv
        setIcon(rv, R.id.tiny_icon, row.iconIds, row.fallbackIcon, iconPx)
        label(row.name)
        when (row.kind) {
            RowKind.RUNNING -> {
                val finishAt = row.finishAt
                // A 1×1 has no room for `1d 00:02:31`: whole days and hours until the last 10 hours.
                val short = narrow && row.remaining >= SHORT_TIME_SEC
                val segment = if (t.look.live && t.look.style == CountdownStyle.TIME_LEFT && !short) {
                    finishAt?.let { Countdown.segment(it, t.nowMs) }
                } else null
                if (segment != null) {
                    rv.setChronometer(R.id.tiny_chrono, t.elapsed + segment.chronometerMs, segment.format, true)
                    rv.setChronometerCountDown(R.id.tiny_chrono, true)
                } else {
                    val static = if (t.look.style == CountdownStyle.FINISH_TIME) row.finishClock else null
                    if (static == null) usedStaticText = true
                    text(static ?: finishAt?.let { WidgetModelBuilder.formatRemaining(maxOf(0, it - t.nowMs / 1000)) } ?: row.staticStatus)
                }
            }
            RowKind.COMPLETED -> text("Done")
            RowKind.IDLE -> text(WidgetModelBuilder.IDLE)
        }
        return rv
    }

    // ---------------------------------------------------------------- SMALL / TALL

    private fun list(t: Ctx, size: SizeClass): RemoteViews {
        val rv = listShell(t, showName = true)
        if (!t.model.hasData) return rv
        val fit = WidgetContent.narrowFit(t.h, t.p.scale)
        val rows = when (size) {
            SizeClass.SMALL -> WidgetContent.smallRows(t.model, t.kind).take(fit)
            else -> WidgetContent.tallRows(t.model, t.kind, fit)
        }
        rv.removeAllViews(R.id.list_rows)
        rows.forEach { rv.addView(R.id.list_rows, narrowRow(settled(it, t.nowMs), t)) }
        return rv
    }

    /** The name line, the panel, the tap targets and the no-data text of `widget_list.xml`. */
    private fun listShell(t: Ctx, showName: Boolean): RemoteViews {
        val rv = RemoteViews(pkg, t.p.layout(Layout.LIST))
        panel(rv, t.look.look)
        rv.setOnClickPendingIntent(R.id.panel, syncIntent())
        if (showName) {
            rv.setTextViewText(R.id.who, title(t.model, t.p, Size.TITLE_SMALL))
            t.p.size(rv, R.id.who, Size.TITLE_SMALL)
            rv.setOnClickPendingIntent(R.id.who, tapIntent(WidgetActions.ACCOUNT, "next"))
        } else {
            rv.setViewVisibility(R.id.who, View.GONE)
        }
        if (!t.model.hasData) {
            rv.setViewVisibility(R.id.list_rows, View.GONE)
            rv.setViewVisibility(R.id.list_empty, View.VISIBLE)
            rv.setTextViewText(R.id.list_empty, if (t.model.syncFailed) WidgetModelBuilder.SYNC_FAILED else WidgetModelBuilder.NO_DATA)
            t.p.size(rv, R.id.list_empty, Size.FOOTER)
        }
        return rv
    }

    private fun narrowRow(row: WidgetRow, t: Ctx): RemoteViews {
        val v = RemoteViews(pkg, t.p.layout(Layout.ROW_NARROW))
        setIcon(v, R.id.row_icon, row.iconIds, row.fallbackIcon, (18 * density).roundToInt())
        v.setTextViewText(R.id.row_name, row.name)
        t.p.size(v, R.id.row_name, Size.NARROW_NAME)
        if (row.goblin) t.p.color(v, R.id.row_name, Role.GOBLIN)
        t.p.size(v, R.id.row_chrono, Size.NARROW_TIME)
        t.p.size(v, R.id.row_text, Size.NARROW_TIME)
        when (row.kind) {
            RowKind.RUNNING -> {
                v.setProgressBar(R.id.row_fill, 1000, (row.progress * 1000).roundToInt(), false)
                runningTime(v, row, t, narrow = true)
            }
            RowKind.COMPLETED, RowKind.IDLE -> {
                v.setViewVisibility(R.id.row_fill, View.GONE)
                v.setInt(R.id.row, "setBackgroundResource", t.p.drawable(WidgetTokens.Drawable.ROW_DONE))
                v.setViewVisibility(R.id.row_chrono, View.GONE)
                v.setViewVisibility(R.id.row_text, View.VISIBLE)
                v.setTextViewText(R.id.row_text, if (row.kind == RowKind.COMPLETED) "Done" else WidgetModelBuilder.IDLE)
                if (row.kind == RowKind.COMPLETED) v.setViewVisibility(R.id.row_check, View.VISIBLE)
            }
        }
        return v
    }

    /** A running row's time: a ticking chronometer, or static text (`1d 20h`, `Thu 18:36`). */
    private fun runningTime(v: RemoteViews, row: WidgetRow, t: Ctx, narrow: Boolean) {
        // Narrow rows keep room for the name: `3d 9h` until the last 10 hours, then the ticking countdown.
        val ticking = t.look.live && t.look.style == CountdownStyle.TIME_LEFT && !(narrow && row.remaining >= SHORT_TIME_SEC)
        val segment = if (ticking) row.finishAt?.let { Countdown.segment(it, t.nowMs) } else null
        if (segment != null) {
            v.setChronometer(R.id.row_chrono, t.elapsed + segment.chronometerMs, segment.format, true)
            v.setChronometerCountDown(R.id.row_chrono, true)
            return
        }
        v.setViewVisibility(R.id.row_chrono, View.GONE)
        v.setViewVisibility(R.id.row_text, View.VISIBLE)
        // Narrow rows have no room for `1d 4h · Thu 18:36`: the time left only.
        val style = if (narrow && t.look.style == CountdownStyle.BOTH) CountdownStyle.TIME_LEFT else t.look.style
        if (style != CountdownStyle.FINISH_TIME) usedStaticText = true
        v.setTextViewText(R.id.row_text, row.statusText(style))
    }

    // ---------------------------------------------------------------- WIDE

    private fun chips(t: Ctx): RemoteViews {
        val rv = listShell(t, showName = WidgetContent.wideShowsName(t.h))
        if (!t.model.hasData) return rv
        rv.setViewVisibility(R.id.list_rows, View.GONE)
        val perRow = WidgetContent.chipsPerRow(t.w, t.p.scale)
        val rowsAllowed = WidgetContent.chipRows(t.h)
        val tail = buildList { if (t.kind.lab) addAll(t.model.labRows); if (t.kind.pets) add(t.model.petRow) }
        val builders = if (t.kind.builders) t.model.builderRows else emptyList()
        val items = builders.take((perRow * rowsAllowed - tail.size).coerceAtLeast(0)) + tail
        val first = if (items.size <= perRow || rowsAllowed == 1) items.take(perRow) else items.take(ceil(items.size / 2.0).toInt())
        val second = if (rowsAllowed == 1) emptyList() else items.drop(first.size)
        usedStaticText = true
        fun fill(@IdRes container: Int, chips: List<WidgetRow>) {
            rv.removeAllViews(container)
            rv.setViewVisibility(container, if (chips.isEmpty()) View.GONE else View.VISIBLE)
            chips.forEach { rv.addView(container, chip(settled(it, t.nowMs), t)) }
        }
        fill(R.id.chips_row1, first)
        fill(R.id.chips_row2, second)
        return rv
    }

    private fun chip(row: WidgetRow, t: Ctx): RemoteViews {
        val v = RemoteViews(pkg, t.p.layout(Layout.CHIP))
        setIcon(v, R.id.chip_icon, row.iconIds, row.fallbackIcon, (18 * density).roundToInt())
        v.setTextViewText(R.id.chip_text, WidgetContent.chipText(row, t.nowMs / 1000))
        t.p.size(v, R.id.chip_text, Size.CHIP)
        if (row.goblin) t.p.color(v, R.id.chip_text, Role.GOBLIN)
        if (row.kind != RowKind.RUNNING) v.setInt(R.id.chip, "setBackgroundResource", t.p.drawable(WidgetTokens.Drawable.ROW_DONE))
        return v
    }

    // ---------------------------------------------------------------- MEDIUM / FULL / LARGE

    private fun full(t: Ctx, size: SizeClass): RemoteViews {
        val model = t.model
        val p = t.p
        val rv = RemoteViews(pkg, p.layout(Layout.ROOT))
        panel(rv, t.look.look)
        val sync = syncIntent()
        // 1.2: the name cycles this widget's account (each account, then "auto"); Sync is its own button.
        rv.setOnClickPendingIntent(R.id.who, tapIntent(WidgetActions.ACCOUNT, "next"))
        rv.setOnClickPendingIntent(R.id.sync_button, sync)
        rv.setTextViewText(R.id.who, title(model, p, Size.TITLE))
        p.size(rv, R.id.who, Size.TITLE)

        if (!model.hasData) {
            rv.setViewVisibility(R.id.content, View.GONE)
            rv.setViewVisibility(R.id.empty, View.VISIBLE)
            rv.setOnClickPendingIntent(R.id.empty, sync)
            rv.setTextViewText(R.id.empty_text, if (model.syncFailed) WidgetModelBuilder.SYNC_FAILED else WidgetModelBuilder.NO_DATA)
            p.size(rv, R.id.empty_text, Size.EMPTY)
            return rv
        }
        rv.setViewVisibility(R.id.empty, View.GONE)
        rv.setViewVisibility(R.id.content, View.VISIBLE)

        val f = WidgetContent.full(model, t.kind, size, t.h, p.scale)
        val summary = f.mode == LayoutMode.SUMMARY
        val lines = f.lines && !summary
        // No section lines: the title counts the builders instead ("Kuswa TH19 · 6/6 builders").
        if (!lines && f.builders) rv.setTextViewText(R.id.who, title(model, p, Size.TITLE, builders = true))
        fun show(@IdRes id: Int, on: Boolean) = rv.setViewVisibility(id, if (on) View.VISIBLE else View.GONE)
        show(R.id.line_builders, f.builders && lines)
        show(R.id.rows_builders, f.builders)
        show(R.id.line_lab, f.lab && lines)
        show(R.id.rows_lab, f.lab)
        show(R.id.line_pets, f.pets && lines)
        show(R.id.rows_pet, f.pets)
        show(R.id.footer, f.footer)

        rv.setTextViewText(R.id.builders_label, buildersLabel(model, p))
        for (id in intArrayOf(R.id.builders_label, R.id.lab_label, R.id.pets_label)) p.size(rv, id, Size.SECTION)
        val pills = listOf(
            Triple(PillIds(R.id.pill_bite, R.id.pill_bite_add, R.id.pill_bite_undo, R.id.pill_bite_icon, R.id.pill_bite_text), model.bite, "builder_bite" to R.drawable.ic_builder_bite),
            Triple(PillIds(R.id.pill_bpot, R.id.pill_bpot_add, R.id.pill_bpot_undo, R.id.pill_bpot_icon, R.id.pill_bpot_text), model.builderPotion, "builder_potion" to R.drawable.ic_builder_potion),
            Triple(PillIds(R.id.pill_rpot, R.id.pill_rpot_add, R.id.pill_rpot_undo, R.id.pill_rpot_icon, R.id.pill_rpot_text), model.researchPotion, "research_potion" to R.drawable.ic_research_potion),
            Triple(PillIds(R.id.pill_ppot, R.id.pill_ppot_add, R.id.pill_ppot_undo, R.id.pill_ppot_icon, R.id.pill_ppot_text), model.petPotion, "pet_potion" to R.drawable.ic_pet_potion),
            // One Study Soup button, next to the research potion; its window speeds up the lab and the pets.
            Triple(PillIds(R.id.pill_lsoup, R.id.pill_lsoup_add, R.id.pill_lsoup_undo, R.id.pill_lsoup_icon, R.id.pill_lsoup_text), model.studySoup, "study_soup" to R.drawable.ic_study_soup),
        )
        for ((ids, pill, icon) in pills) {
            show(ids.box, f.pills)
            if (f.pills) pill(rv, ids, pill, icon.first, icon.second, p)
        }

        val rowSize = when (f.mode) {
            LayoutMode.NORMAL -> RowSize.NORMAL
            LayoutMode.DENSE -> RowSize.DENSE
            else -> RowSize.COMPACT
        }
        fun fill(@IdRes container: Int, rows: List<WidgetRow>) {
            rv.removeAllViews(container)
            rows.take(MAX_BUILDER_ROWS).forEach { rv.addView(container, row(settled(it, t.nowMs), rowSize, t)) }
        }
        // Very small widget (issue #1): one line per section, the next finish only; no section lines,
        // no footer, nothing to scroll.
        if (summary) {
            val (b, l, pet) = model.summaryRows
            if (f.builders) fill(R.id.rows_builders, listOf(b))
            if (f.lab) fill(R.id.rows_lab, listOf(l))
            if (f.pets) fill(R.id.rows_pet, listOf(pet))
        } else {
            if (f.builders) fill(R.id.rows_builders, model.builderRows.take(f.builderLimit))
            if (f.lab) fill(R.id.rows_lab, model.labRows)
            if (f.pets) fill(R.id.rows_pet, listOf(model.petRow))
        }

        footer(rv, model.footerLeft, p)
        rv.setTextViewText(R.id.foot_right, model.footerRight)
        p.size(rv, R.id.foot_right, Size.FOOTER)
        return rv
    }

    /** Up to two footer lines (one per helper), each with an optional drawn ✓. */
    private fun footer(rv: RemoteViews, lines: List<FooterPart>, p: Painter) {
        fun line(@IdRes text: Int, @IdRes check: Int, part: FooterPart?) {
            rv.setTextViewText(text, part?.text ?: "")
            p.color(rv, text, when (part?.tone) {
                FooterTone.IDLE -> Role.IDLE
                FooterTone.ERROR -> Role.ERROR
                else -> Role.SUB
            })
            p.size(rv, text, Size.FOOTER)
            rv.setViewVisibility(check, if (part?.check == true) View.VISIBLE else View.GONE)
        }
        line(R.id.foot_line1, R.id.foot_check1, lines.getOrNull(0))
        line(R.id.foot_line2, R.id.foot_check2, lines.getOrNull(1))
        rv.setViewVisibility(R.id.foot_row2, if (lines.size > 1) View.VISIBLE else View.GONE)
    }

    private enum class RowSize { NORMAL, COMPACT, DENSE }

    private fun row(row: WidgetRow, size: RowSize, t: Ctx): RemoteViews {
        val p = t.p
        val compact = size != RowSize.NORMAL
        val v = RemoteViews(pkg, p.layout(when (size) {
            RowSize.NORMAL -> Layout.ROW
            RowSize.COMPACT -> Layout.ROW_COMPACT
            RowSize.DENSE -> Layout.ROW_DENSE
        }))
        setIcon(v, R.id.row_icon, row.iconIds, row.fallbackIcon, ((when (size) { RowSize.NORMAL -> 24; RowSize.COMPACT -> 20; RowSize.DENSE -> 18 }) * density).roundToInt())
        v.setViewVisibility(R.id.row_icon, View.VISIBLE)
        v.setViewVisibility(R.id.row_initials, View.GONE)

        if (row.goblin) {
            v.setViewVisibility(R.id.row_goblin, View.VISIBLE)
            icons.bitmap("goblin", (11 * density).roundToInt())?.let {
                v.setImageViewBitmap(R.id.row_goblin_icon, it)
                v.setViewVisibility(R.id.row_goblin_icon, View.VISIBLE)
            }
        }
        v.setTextViewText(R.id.row_name, row.name)
        p.size(v, R.id.row_name, if (compact) Size.NAME_COMPACT else Size.NAME)
        p.size(v, R.id.row_level, if (compact) Size.LEVEL_COMPACT else Size.LEVEL)
        p.size(v, R.id.row_chrono, if (compact) Size.TIME_COMPACT else Size.TIME)
        p.size(v, R.id.row_text, if (compact) Size.TIME_COMPACT else Size.TIME)
        // Finished rows show just the name (e.g. "Inferno Tower   Completed ✓").
        val level = row.levelText?.takeIf { row.kind == RowKind.RUNNING }
        v.setViewVisibility(R.id.row_arrow, if (level != null && row.showArrow) View.VISIBLE else View.GONE)
        if (level != null) v.setTextViewText(R.id.row_level, level)
        else v.setViewVisibility(R.id.row_level, View.GONE)

        when (row.kind) {
            RowKind.RUNNING -> {
                v.setProgressBar(R.id.row_fill, 1000, (row.progress * 1000).roundToInt(), false)
                icons.bitmap("clock", (12 * density).roundToInt())?.let { v.setImageViewBitmap(R.id.row_clock, it) }
                runningTime(v, row, t, narrow = false)
            }
            RowKind.COMPLETED, RowKind.IDLE -> {
                v.setViewVisibility(R.id.row_fill, View.GONE)
                v.setInt(R.id.row, "setBackgroundResource", p.drawable(WidgetTokens.Drawable.ROW_DONE))
                v.setViewVisibility(R.id.row_clock, View.GONE)
                v.setViewVisibility(R.id.row_chrono, View.GONE)
                v.setViewVisibility(R.id.row_text, View.VISIBLE)
                v.setTextViewText(R.id.row_text, row.staticStatus)
                if (row.kind == RowKind.COMPLETED) v.setViewVisibility(R.id.row_check, View.VISIBLE)
            }
        }

        if (row.button != RowButton.NONE && row.jobKey != null) {
            v.setOnClickPendingIntent(R.id.row_btn, tapIntent(WidgetActions.HELPER, row.jobKey))
        }
        when (row.button) {
            RowButton.NONE -> v.setViewVisibility(R.id.row_btn, View.INVISIBLE)
            RowButton.LINK -> Unit // green + is the layout default
            RowButton.APPRENTICE, RowButton.LAB_ASSISTANT -> {
                v.setInt(R.id.row_btn, "setBackgroundResource", R.drawable.btn_helper)
                val name = if (row.button == RowButton.APPRENTICE) "apprentice" else "lab_assistant"
                val badge = icons.bitmap(name, ((when (size) { RowSize.NORMAL -> 22; RowSize.COMPACT -> 19; RowSize.DENSE -> 17 }) * density).roundToInt())
                if (badge != null) {
                    v.setImageViewBitmap(R.id.row_btn_icon, badge)
                    v.setViewVisibility(R.id.row_btn_icon, View.VISIBLE)
                    v.setViewVisibility(R.id.row_btn_text, View.GONE)
                } else {
                    v.setTextViewText(R.id.row_btn_text, "H")
                    v.setTextColor(R.id.row_btn_text, COLOR_SYNC_TEXT)
                    v.setTextViewTextSize(R.id.row_btn_text, android.util.TypedValue.COMPLEX_UNIT_DIP, 10f)
                }
            }
        }
        return v
    }

    /** The item's icon file, or a generic category icon when there is none (plan 1.1 §4). */
    private fun setIcon(v: RemoteViews, @IdRes id: Int, iconIds: List<Int>, fallback: FallbackIcon, px: Int) {
        val icon = iconIds.firstNotNullOfOrNull { icons.bitmap(it.toString(), px) }
        if (icon != null) v.setImageViewBitmap(id, icon) else v.setImageViewResource(id, fallbackDrawable(fallback))
    }

    @DrawableRes
    private fun fallbackDrawable(icon: FallbackIcon): Int = when (icon) {
        FallbackIcon.BUILDING -> R.drawable.ic_cat_building
        FallbackIcon.TROOP -> R.drawable.ic_cat_troop
        FallbackIcon.SQUAD -> R.drawable.ic_cat_squad
        FallbackIcon.SPELL -> R.drawable.ic_cat_spell
        FallbackIcon.PET -> R.drawable.ic_cat_pet
    }

    private class PillIds(
        @param:IdRes val box: Int, @param:IdRes val add: Int, @param:IdRes val undo: Int,
        @param:IdRes val icon: Int, @param:IdRes val text: Int,
    )

    private fun pill(rv: RemoteViews, ids: PillIds, pill: BoostPill, asset: String, @DrawableRes fallback: Int, p: Painter) {
        val bmp = icons.bitmap(asset, (14 * density).roundToInt())
        if (bmp != null) rv.setImageViewBitmap(ids.icon, bmp) else rv.setImageViewResource(ids.icon, fallback)
        rv.setTextViewText(ids.text, pill.text)
        p.color(rv, ids.text, if (pill.active) Role.GOLD else Role.TEXT)
        p.size(rv, ids.text, Size.PILL)
        rv.setInt(ids.box, "setBackgroundResource",
            p.drawable(if (pill.active || pill.canUndo) WidgetTokens.Drawable.PILL_ON else WidgetTokens.Drawable.PILL_OFF))
        rv.setOnClickPendingIntent(ids.add, tapIntent(WidgetActions.ADD_BOOST, pill.type.name))
        rv.setViewVisibility(ids.undo, if (pill.canUndo) View.VISIBLE else View.GONE)
        if (pill.canUndo) rv.setOnClickPendingIntent(ids.undo, tapIntent(WidgetActions.UNDO_BOOST, pill.type.name))
    }

    /**
     * Broadcast to [ClashWidgetReceiver] for a button tap, handled in the background (no activity, no popup).
     * Every button gets its own PendingIntent: a distinct URI (action + argument + widget) and a distinct
     * request code, so no two buttons or rows can ever share or overwrite each other's intent (plan 1.1 §3.4).
     */
    private fun tapIntent(action: String, arg: String): PendingIntent {
        val uri = Uri.Builder().scheme("clashtimer").authority("tap").appendPath(action).appendPath(arg)
            .appendPath(widgetId.toString()).build()
        val intent = Intent(context, ClashWidgetReceiver::class.java)
            .setAction(ClashWidgetReceiver.ACTION_TAP)
            .setData(uri)
        return PendingIntent.getBroadcast(
            context, TapCodes.requestCode(action, arg, widgetId), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Player name + small gold `TH18`, and a small `· auto` while the widget follows the last synced account. */
    private fun title(model: WidgetModel, p: Painter, baseDp: Float, builders: Boolean = false): CharSequence {
        val sb = SpannableStringBuilder(model.playerName)
        val ratio = baseDp / Size.TITLE
        model.townHall?.let { th ->
            val start = sb.length
            sb.append(" TH$th")
            sb.setSpan(AbsoluteSizeSpan((Size.TH * ratio * p.scale).roundToInt(), true), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(ForegroundColorSpan(p.spanColor(Role.GOLD)), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (model.following) {
            val start = sb.length
            sb.append(" · auto")
            sb.setSpan(AbsoluteSizeSpan((Size.AUTO * ratio * p.scale).roundToInt(), true), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(ForegroundColorSpan(p.spanColor(Role.SUB)), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (builders) {
            val start = sb.length
            sb.append(" · ${model.buildersBusy}/${model.buildersTotal} builders")
            sb.setSpan(AbsoluteSizeSpan((Size.TH * ratio * p.scale).roundToInt(), true), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(ForegroundColorSpan(p.spanColor(Role.SUB)), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (model.goblinWorking) {
                val g = sb.length
                sb.append(" + Goblin")
                sb.setSpan(AbsoluteSizeSpan((Size.TH * ratio * p.scale).roundToInt(), true), g, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(ForegroundColorSpan(p.spanColor(Role.GOBLIN)), g, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return sb
    }

    /** `BUILDERS 6/6` + green ` + Goblin`. */
    private fun buildersLabel(model: WidgetModel, p: Painter): CharSequence {
        val sb = SpannableStringBuilder(model.buildersLabel)
        if (model.goblinWorking) {
            val start = sb.length
            sb.append(" + Goblin")
            sb.setSpan(ForegroundColorSpan(p.spanColor(Role.GOBLIN)), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    private fun syncIntent(): PendingIntent {
        val intent = SyncActivity.intent(context, SyncActivity.SOURCE_WIDGET)
        return PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val MAX_BUILDER_ROWS = 8

        /** Narrow rows and 1×1 widgets show `1d 4h` instead of a ticking `1d 04:12:09` above this. */
        const val SHORT_TIME_SEC = 10 * 3600L

        private const val COLOR_SYNC_TEXT = 0xFF5A3500.toInt()

        /**
         * Estimated panel height in dp with 30 dp rows (see widget_root.xml / widget_row.xml): padding 20,
         * header 26, three section lines with 40 dp buttons, two footer lines 34.
         */
        fun normalHeightDp(rows: Int): Int = WidgetLayout.normalHeightDp(rows)

        /** Widget height in dp as reported by the launcher (portrait), or null if unknown. */
        fun reportedHeightDp(options: Bundle?): Int? =
            options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)?.takeIf { it > 0 }

        fun reportedWidthDp(options: Bundle?): Int? =
            options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)?.takeIf { it > 0 }

        /** Android 12+: every size the launcher may draw the widget at (portrait, landscape), at most 16. */
        fun reportedSizes(options: Bundle?): List<SizeF> {
            if (options == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptyList()
            @Suppress("DEPRECATION")
            val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES) ?: return emptyList()
            return sizes.filter { it.width > 0 && it.height > 0 }.distinct().take(16)
        }

        /** The size class a widget of [kind] is drawn in (portrait). */
        fun sizeClass(kind: WidgetKind, options: Bundle?): SizeClass = kind.sizeClass(
            reportedWidthDp(options)?.toFloat() ?: kind.defaultWidthDp,
            reportedHeightDp(options)?.toFloat() ?: kind.defaultHeightDp,
        )

        /** Row size for a widget of the reported height (normal when the launcher doesn't say). */
        fun layoutMode(options: Bundle?, rows: Int): LayoutMode = WidgetLayout.mode(reportedHeightDp(options), rows)

        /** 25 dp rows (or the one-line layout) when the launcher says 30 dp rows won't fit. */
        fun useCompactRows(options: Bundle?, rows: Int): Boolean = layoutMode(options, rows) != LayoutMode.NORMAL
    }
}

/**
 * Icons from `assets/icons/` (64×64 WebP made by tools/gen_icons.cjs; see tools/icon_checklist.txt),
 * scaled to their on-screen size and cached. A hand-added `<name>.png` works too.
 */
class WidgetIcons private constructor(private val context: Context) {

    /** File names present in `assets/icons/`. */
    val available: Set<String> by lazy {
        runCatching { context.assets.list("icons")?.toSet() }.getOrNull() ?: emptySet()
    }

    private val cache = LruCache<String, Bitmap>(64)

    /** Icons the player picked on the "Unknown items" screen: `files/user_icons/<id>.webp`. */
    private val userDir: File get() = File(context.filesDir, USER_DIR)

    fun hasBundled(name: String): Boolean = EXTENSIONS.any { "$name.$it" in available }

    fun userIcon(name: String): File? = File(userDir, "$name.webp").takeIf { it.isFile }

    /**
     * The player's icon for [name] if there is one (it beats the bundled one), else
     * `assets/icons/<name>.webp` (or `.png`), scaled to [sizePx]; null if there is neither.
     */
    fun bitmap(name: String, sizePx: Int): Bitmap? {
        val user = userIcon(name)
        val file = if (user != null) null else EXTENSIONS.map { "$name.$it" }.firstOrNull { it in available }
        if (user == null && file == null) return null
        val key = "${user?.path ?: file}@$sizePx"
        cache.get(key)?.let { return it }
        val decoded = runCatching {
            if (user != null) BitmapFactory.decodeFile(user.path)
            else context.assets.open("icons/$file").use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return null
        val scaled = if (decoded.width == sizePx && decoded.height == sizePx) decoded else {
            val scale = sizePx.toFloat() / maxOf(decoded.width, decoded.height)
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).roundToInt().coerceAtLeast(1),
                (decoded.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        }
        cache.put(key, scaled)
        return scaled
    }

    /**
     * Saves [source] as the player's icon for [id]: centre-cropped to a square, scaled to 64×64 and
     * stored as WebP in app storage (no storage permission, nothing leaves the phone).
     */
    fun saveUserIcon(id: Int, source: Bitmap): Boolean {
        val side = minOf(source.width, source.height)
        if (side <= 0) return false
        val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val icon = Bitmap.createScaledBitmap(square, USER_ICON_PX, USER_ICON_PX, true)
        userDir.mkdirs()
        val tmp = File(userDir, "$id.webp.tmp")
        val ok = runCatching {
            tmp.outputStream().use { out ->
                @Suppress("DEPRECATION")
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSLESS
                else Bitmap.CompressFormat.WEBP
                icon.compress(format, 100, out)
            }
        }.getOrDefault(false) && tmp.renameTo(File(userDir, "$id.webp"))
        if (!ok) tmp.delete()
        cache.evictAll()
        return ok
    }

    fun deleteUserIcon(id: Int) {
        File(userDir, "$id.webp").delete()
        cache.evictAll()
    }

    companion object {
        private val EXTENSIONS = listOf("webp", "png")
        private const val USER_DIR = "user_icons"
        const val USER_ICON_PX = 64

        @Volatile private var instance: WidgetIcons? = null

        fun get(context: Context): WidgetIcons = instance ?: synchronized(this) {
            instance ?: WidgetIcons(context.applicationContext).also { instance = it }
        }
    }
}

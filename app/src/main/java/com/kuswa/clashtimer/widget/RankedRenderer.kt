package com.kuswa.clashtimer.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import com.kuswa.clashtimer.MainActivity
import com.kuswa.clashtimer.R
import com.kuswa.clashtimer.core.SizeClass
import com.kuswa.clashtimer.core.WidgetActions
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetLook
import com.kuswa.clashtimer.online.RankedView
import com.kuswa.clashtimer.online.RankedZone
import com.kuswa.clashtimer.online.TierIcons
import com.kuswa.clashtimer.widget.WidgetTokens.Layout
import com.kuswa.clashtimer.widget.WidgetTokens.Painter
import com.kuswa.clashtimer.widget.WidgetTokens.Role
import com.kuswa.clashtimer.widget.WidgetTokens.Size
import kotlin.math.roundToInt

/**
 * The Ranked widget (1.2 part 4), in the same wood look and size classes as the timer widgets:
 * - TINY: tier icon + rank.
 * Every size marks the rank with the week's outcome: green up chevron (promotion zone), grey "=" (stays),
 * red down chevron (demotion zone), from [com.kuswa.clashtimer.online.RankedZones].
 * - SMALL: rank, attack and defense trophies. TALL adds defenses by stars and the last battles that fit.
 * - WIDE: everything on two lines.
 * - MEDIUM / FULL / LARGE: everything plus the last 5 battles (as many as fit on a MEDIUM).
 * Name tap: next account (like the timers). ⟳ / panel tap: refresh now; without an API key: open the app.
 */
class RankedRenderer(private val context: Context) {
    private val pkg = context.packageName
    private val density = context.resources.displayMetrics.density
    private var widgetId = 0

    fun render(view: RankedView, look: WidgetLook, options: Bundle?, widgetId: Int = 0): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sizes = WidgetRenderer.reportedSizes(options)
            if (sizes.size > 1) return RemoteViews(sizes.associateWith { renderSized(view, look, it.width, it.height, widgetId) })
        }
        val w = WidgetRenderer.reportedWidthDp(options)?.toFloat() ?: WidgetKind.RANKED.defaultWidthDp
        val h = WidgetRenderer.reportedHeightDp(options)?.toFloat() ?: WidgetKind.RANKED.defaultHeightDp
        return renderSized(view, look, w, h, widgetId)
    }

    fun renderSized(view: RankedView, look: WidgetLook, widthDp: Float, heightDp: Float, widgetId: Int = 0): RemoteViews {
        this.widgetId = widgetId
        val size = SizeClass.of(widthDp, heightDp)
        val p = Painter(WidgetTokens.paint(look.theme, context.resources.configuration), look.scale(size))
        val t = Ctx(view, look, p, widthDp, heightDp, size)
        return when (size) {
            SizeClass.TINY -> tiny(t)
            // A wide widget just under MEDIUM (2 rows on many phones) still gets the full view, without the
            // name line (the name moves to the footer) and with the battles that fit.
            SizeClass.WIDE -> if (heightDp >= TIGHT_MIN_DP * p.scale) full(t, tight = true) else list(t)
            SizeClass.SMALL, SizeClass.TALL -> list(t)
            SizeClass.MEDIUM, SizeClass.FULL, SizeClass.LARGE -> full(t)
        }
    }

    private class Ctx(val view: RankedView, val look: WidgetLook, val p: Painter, val w: Float, val h: Float, val size: SizeClass)

    // ---------------------------------------------------------------- TINY

    private fun tiny(t: Ctx): RemoteViews {
        val rv = RemoteViews(pkg, t.p.layout(Layout.TINY))
        panel(rv, t)
        val narrow = t.w < 100
        val s = t.view.stats
        rv.setViewVisibility(R.id.tiny_chrono, View.GONE)
        rv.setViewVisibility(R.id.tiny_text, View.VISIBLE)
        t.p.size(rv, R.id.tiny_text, if (narrow) Size.TINY_TIME_NARROW else Size.TINY_TIME, always = true)
        t.p.size(rv, R.id.tiny_label, Size.TINY_LABEL)
        tierIcon(rv, R.id.tiny_icon, s?.tierId, 22)
        // "#8/100" under a "Ranked" label; just "#8" when the label doesn't fit, or a tie's "#13–14".
        val roomy = t.w >= 110
        rv.setTextViewText(R.id.tiny_text, if (s == null) "Ranked" else if (roomy && s.tiedWith == 0) "${s.rankText}/${s.groupSize}" else s.rankText)
        if (s != null) t.p.color(rv, R.id.tiny_text, Role.GOLD)
        zoneIcon(rv, R.id.tiny_zone, s?.zone)
        if (roomy) {
            rv.setViewVisibility(R.id.tiny_label, View.VISIBLE)
            rv.setTextViewText(R.id.tiny_label, if (s != null) "Ranked" else shortMessage(t.view))
        }
        return rv
    }

    // ---------------------------------------------------------------- SMALL / TALL / WIDE

    private fun list(t: Ctx): RemoteViews {
        val rv = RemoteViews(pkg, t.p.layout(Layout.LIST))
        panel(rv, t)
        val showName = t.size != SizeClass.WIDE || t.h >= 100
        if (showName) {
            rv.setTextViewText(R.id.who, t.view.name)
            t.p.size(rv, R.id.who, Size.TITLE_SMALL)
            rv.setOnClickPendingIntent(R.id.who, tapIntent(WidgetActions.ACCOUNT, "next"))
        } else {
            rv.setViewVisibility(R.id.who, View.GONE)
        }
        val s = t.view.stats
        if (s == null) {
            rv.setViewVisibility(R.id.list_rows, View.GONE)
            rv.setViewVisibility(R.id.list_empty, View.VISIBLE)
            rv.setTextViewText(R.id.list_empty, t.view.message)
            t.p.size(rv, R.id.list_empty, Size.FOOTER)
            return rv
        }
        rv.removeAllViews(R.id.list_rows)
        fun line(vararg chips: RemoteViews) {
            val l = RemoteViews(pkg, R.layout.widget_ranked_line)
            chips.forEach { l.addView(R.id.line, it) }
            rv.addView(R.id.list_rows, l)
        }
        val tier = chip(t, s.rankOfText, bitmap = tierBitmap(s.tierId, 18), fallback = R.drawable.ic_trophy, gold = true, zone = s.zone)
        val attack = chip(t, s.attackText, icon = R.drawable.ic_sword)
        val defense = chip(t, s.defenseText, icon = R.drawable.ic_shield)
        val stars = (1..3).map { starChip(t, it, s.starsText(it)) }
        val week = s.weekLeftText.takeIf { it.isNotEmpty() }?.let { chip(t, it, icon = R.drawable.ic_clock) }
        when (t.size) {
            SizeClass.WIDE -> {
                // Four chips share the width: "#8 of 100" only fits from about 360 dp.
                val roomy = t.w >= 360
                val rank = chip(t, if (roomy) s.rankOfText else "${s.rankText}/${s.groupSize}", bitmap = tierBitmap(s.tierId, 18), fallback = R.drawable.ic_trophy, gold = true, zone = s.zone)
                if (roomy) line(rank, chip(t, "${s.trophies}", icon = R.drawable.ic_trophy), attack, defense) else line(rank, attack, defense)
                if (t.h >= 72) line(*(stars + listOfNotNull(week)).toTypedArray())
            }
            else -> {
                line(tier)
                line(attack, defense)
                if (week != null) line(week)
                if (t.size == SizeClass.TALL) {
                    line(*stars.toTypedArray())
                    // What is left below the name and four chip lines: last battles, newest first.
                    val fit = battlesFit(t.h - 125 - (if (week != null) 29 else 0) * t.p.scale, t.p.scale)
                    s.last.take(fit).forEach { rv.addView(R.id.list_rows, battle(t, it)) }
                }
            }
        }
        return rv
    }

    // ---------------------------------------------------------------- MEDIUM / FULL / LARGE

    /** [tight]: no name line (the name leads the footer and still switches the account; the panel refreshes). */
    private fun full(t: Ctx, tight: Boolean = false): RemoteViews {
        val rv = RemoteViews(pkg, t.p.layout(Layout.RANKED))
        panel(rv, t)
        rv.setTextViewText(R.id.who, t.view.name)
        t.p.size(rv, R.id.who, Size.TITLE_SMALL + 2)
        rv.setOnClickPendingIntent(R.id.who, tapIntent(WidgetActions.ACCOUNT, "next"))
        rv.setOnClickPendingIntent(R.id.ranked_refresh, panelIntent(t.view))
        if (tight) {
            rv.setViewVisibility(R.id.ranked_header, View.GONE)
            rv.setOnClickPendingIntent(R.id.ranked_footer, tapIntent(WidgetActions.ACCOUNT, "next"))
        }
        // The footer: [name ·] the week's time left · updated. (On the league line it was cut off at 310 dp.)
        val ends = t.view.stats?.weekEndsText.orEmpty()
        rv.setTextViewText(R.id.ranked_footer, listOf(if (tight) t.view.name else "", ends, t.view.footer).filter { it.isNotEmpty() }.joinToString(" · "))
        t.p.size(rv, R.id.ranked_footer, Size.FOOTER)
        val s = t.view.stats
        if (s == null) {
            rv.setViewVisibility(R.id.ranked_body, View.GONE)
            rv.setViewVisibility(R.id.list_empty, View.VISIBLE)
            rv.setTextViewText(R.id.list_empty, t.view.message)
            t.p.size(rv, R.id.list_empty, Size.EMPTY)
            return rv
        }
        tierIcon(rv, R.id.ranked_tier, s.tierId, 40)
        rv.setTextViewText(R.id.ranked_tier_name, s.tierName)
        // A tie's range drops "of 100": the chevron after it must keep its room.
        rv.setTextViewText(R.id.ranked_rank, if (s.tiedWith > 0) s.rankText else s.rankOfText)
        t.p.color(rv, R.id.ranked_rank, Role.GOLD)
        zoneIcon(rv, R.id.ranked_zone, s.zone)
        rv.setTextViewText(R.id.ranked_trophies, s.trophies.toString())
        rv.setTextViewText(R.id.ranked_count, "${s.attacks} attacks · ${s.defenses} defenses")
        t.p.size(rv, R.id.ranked_tier_name, 11f)
        t.p.size(rv, R.id.ranked_rank, 20f)
        t.p.size(rv, R.id.ranked_trophies, 19f)
        t.p.size(rv, R.id.ranked_count, 10.5f)

        val attack = chip(t, s.attackText, icon = R.drawable.ic_sword)
        val defense = chip(t, s.defenseText, icon = R.drawable.ic_shield)
        val stars = (1..3).map { starChip(t, it, s.starsText(it)) }
        rv.removeAllViews(R.id.chips_row1)
        rv.removeAllViews(R.id.chips_row2)
        // One row when it fits (saves a line for battles on a MEDIUM), else attack/defense over the stars.
        val oneRow = t.w / t.p.scale >= 280
        val header = if (tight) HEADER_DP else 0f
        // Captions only when they don't cost the battles their row: with battles to show, a row of two must
        // still fit next to them (else the battles win); without, everything else must fit.
        val battleRoom = if (s.last.isEmpty()) -LABEL_DP else GRID_ROW_DP - LABEL_DP
        val captions = t.h >= (fixedFullDp(oneRow, captions = true) + battleRoom - header) * t.p.scale
        rv.addView(R.id.chips_row1, attack)
        rv.addView(R.id.chips_row1, defense)
        stars.forEach { rv.addView(if (oneRow) R.id.chips_row1 else R.id.chips_row2, it) }
        if (oneRow) rv.setViewVisibility(R.id.chips_row2, View.GONE)
        // Captions: what the chips count.
        listOf(R.id.cap_left, R.id.cap_right, R.id.cap_row2).forEach { t.p.size(rv, it, CAPTION_SP) }
        rv.setTextViewText(R.id.cap_left, CAP_TROPHIES)
        if (!captions) {
            rv.setViewVisibility(R.id.ranked_captions, View.GONE)
        } else if (oneRow) {
            rv.setTextViewText(R.id.cap_right, CAP_DEFENSES)
        } else {
            rv.setViewVisibility(R.id.cap_right, View.GONE)
            rv.setViewVisibility(R.id.cap_row2, View.VISIBLE)
            rv.setTextViewText(R.id.cap_row2, CAP_DEFENSES)
        }

        rv.removeAllViews(R.id.ranked_battles)
        t.p.size(rv, R.id.ranked_last_label, Size.SECTION)
        val room = t.h - (fixedFullDp(oneRow, captions) - header) * t.p.scale
        val rows = battlesFit(room, t.p.scale)
        val grid = gridBattlesFit(room, t.p.scale)
        if (rows < s.last.size && grid > rows) {
            // Two per row, without names or the label (a MEDIUM shows all five this way).
            rv.setViewVisibility(R.id.ranked_last_label, View.GONE)
            s.last.take(grid).chunked(2).forEachIndexed { i, pair ->
                val line = RemoteViews(pkg, R.layout.widget_ranked_line)
                // "LAST" before the first row; the same, invisible, keeps later rows lined up.
                val caption = RemoteViews(pkg, t.p.layout(Layout.RANKED_CAPTION))
                caption.setTextViewText(R.id.caption, CAP_LAST)
                t.p.size(caption, R.id.caption, CAPTION_SP)
                if (i > 0) caption.setViewVisibility(R.id.caption, View.INVISIBLE)
                line.addView(R.id.line, caption)
                pair.forEach { line.addView(R.id.line, cell(t, it)) }
                if (pair.size == 1) line.addView(R.id.line, cell(t, b = null))
                rv.addView(R.id.ranked_battles, line)
            }
        } else {
            val shown = s.last.take(rows)
            if (shown.isEmpty()) rv.setViewVisibility(R.id.ranked_last_label, View.GONE)
            shown.forEach { rv.addView(R.id.ranked_battles, battle(t, it)) }
        }
        return rv
    }

    // ---------------------------------------------------------------- parts

    private fun panel(rv: RemoteViews, t: Ctx) {
        rv.setInt(R.id.panel_bg, "setImageAlpha", t.look.alpha)
        rv.setOnClickPendingIntent(R.id.panel, panelIntent(t.view))
    }

    private fun chip(
        t: Ctx, text: String, @DrawableRes icon: Int? = null, bitmap: Bitmap? = null,
        @DrawableRes fallback: Int? = null, gold: Boolean = false, zone: RankedZone? = null,
    ): RemoteViews {
        val v = RemoteViews(pkg, t.p.layout(Layout.CHIP))
        when {
            bitmap != null -> v.setImageViewBitmap(R.id.chip_icon, bitmap)
            icon != null -> v.setImageViewResource(R.id.chip_icon, icon)
            fallback != null -> v.setImageViewResource(R.id.chip_icon, fallback)
        }
        v.setTextViewText(R.id.chip_text, text)
        t.p.size(v, R.id.chip_text, Size.CHIP)
        if (gold) t.p.color(v, R.id.chip_text, Role.GOLD)
        zoneIcon(v, R.id.chip_zone, zone)
        return v
    }

    /** Green up chevron, grey "=" or red down chevron; hidden when the zone is unknown. */
    private fun zoneIcon(rv: RemoteViews, @IdRes id: Int, zone: RankedZone?) {
        val icon = zoneDrawable(zone) ?: return
        rv.setImageViewResource(id, icon)
        rv.setViewVisibility(id, View.VISIBLE)
    }

    private fun starChip(t: Ctx, stars: Int, text: String): RemoteViews {
        val v = RemoteViews(pkg, t.p.layout(Layout.RANKED_STARS))
        v.setImageViewResource(R.id.chip_icon, starsDrawable(stars))
        v.setTextViewText(R.id.chip_text, text)
        t.p.size(v, R.id.chip_text, Size.CHIP)
        return v
    }

    private fun battle(t: Ctx, b: com.kuswa.clashtimer.online.RankedLine): RemoteViews {
        val v = RemoteViews(pkg, t.p.layout(Layout.RANKED_BATTLE))
        v.setImageViewResource(R.id.battle_icon, if (b.attack) R.drawable.ic_sword else R.drawable.ic_shield)
        v.setTextViewText(R.id.battle_name, b.opponent)
        v.setImageViewResource(R.id.battle_stars, starsDrawable(b.stars))
        v.setTextViewText(R.id.battle_trophies, RankedView.signed(b.trophies))
        t.p.size(v, R.id.battle_name, 11.5f)
        t.p.size(v, R.id.battle_trophies, 11.5f)
        if (b.trophies > 0) t.p.color(v, R.id.battle_trophies, Role.GOLD)
        return v
    }

    /** Half a row: sword/shield, stars, trophies. [b] null = an invisible partner for an odd last battle. */
    private fun cell(t: Ctx, b: com.kuswa.clashtimer.online.RankedLine?): RemoteViews {
        val v = RemoteViews(pkg, t.p.layout(Layout.RANKED_CELL))
        if (b == null) {
            v.setViewVisibility(R.id.battle_cell, View.INVISIBLE)
            return v
        }
        v.setImageViewResource(R.id.battle_icon, if (b.attack) R.drawable.ic_sword else R.drawable.ic_shield)
        v.setImageViewResource(R.id.battle_stars, starsDrawable(b.stars))
        v.setTextViewText(R.id.battle_trophies, RankedView.signed(b.trophies))
        t.p.size(v, R.id.battle_trophies, 11.5f)
        if (b.trophies > 0) t.p.color(v, R.id.battle_trophies, Role.GOLD)
        return v
    }

    private fun tierIcon(rv: RemoteViews, @IdRes id: Int, tierId: Int?, dp: Int) {
        val bmp = tierId?.let { tierBitmap(it, dp) }
        if (bmp != null) rv.setImageViewBitmap(id, bmp) else rv.setImageViewResource(id, R.drawable.ic_trophy)
    }

    private fun tierBitmap(tierId: Int, dp: Int): Bitmap? {
        val src = TierIcons.bitmap(context, tierId) ?: return null
        val px = (dp * density).roundToInt().coerceAtLeast(1)
        val scale = px.toFloat() / maxOf(src.width, src.height)
        return if (scale >= 1f) src else Bitmap.createScaledBitmap(
            src, (src.width * scale).roundToInt().coerceAtLeast(1), (src.height * scale).roundToInt().coerceAtLeast(1), true,
        )
    }

    /** Without a key the widget can only send the player to the app; with one, a tap refreshes. */
    private fun panelIntent(view: RankedView): PendingIntent =
        if (view.hasKey) tapIntent(WidgetActions.ONLINE_REFRESH, "ranked")
        else PendingIntent.getActivity(
            context, OPEN_APP_CODE,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun tapIntent(action: String, arg: String): PendingIntent {
        val uri = Uri.Builder().scheme("clashtimer").authority("tap").appendPath(action).appendPath(arg)
            .appendPath(widgetId.toString()).build()
        val intent = Intent(context, ClashWidgetReceiver::class.java).setAction(ClashWidgetReceiver.ACTION_TAP).setData(uri)
        return PendingIntent.getBroadcast(
            context, TapCodes.requestCode(action, arg, widgetId), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        private const val OPEN_APP_CODE = 3
        /** The tight full layout (no name line, one row of battles) needs this much height. */
        const val TIGHT_MIN_DP = 140f
        /** The name line with the refresh button. */
        private const val HEADER_DP = 26f
        /** A battle row: 22 dp + 2 dp gap. */
        private const val BATTLE_DP = 24f
        /** widget_ranked_line (3 dp top margin) holding two 22 dp cells. */
        private const val GRID_ROW_DP = 25f
        /** The "LAST BATTLES" label with its margins. */
        private const val LABEL_DP = 22f

        /** A caption line over chips: 4 dp margin + the 9.5 dp text and its line spacing (chips_row1 sits 1 dp under it). */
        private const val CAPTION_DP = 17f
        private const val CAPTION_SP = 9.5f
        const val CAP_TROPHIES = "ATK / DEF TROPHIES"
        const val CAP_DEFENSES = "DEFENSES BY STARS LOST"
        const val CAP_LAST = "LAST"

        /** Everything on the full layout except the battles: padding, header, tier block, captions, chips, label, footer. */
        fun fixedFullDp(oneChipRow: Boolean, captions: Boolean): Float =
            15f + 26f + 48f + (if (oneChipRow) 27f else 56f) + (if (!captions) 4f else if (oneChipRow) CAPTION_DP else 2 * CAPTION_DP) + 22f + 19f

        /** How many battle rows fit in [heightDp]. */
        fun battlesFit(heightDp: Float, scale: Float): Int = (heightDp / (BATTLE_DP * scale)).toInt().coerceIn(0, RankedView.LAST_BATTLES)

        /** How many battles fit two per row in [heightDp] plus the label's room (the grid has no label). */
        fun gridBattlesFit(heightDp: Float, scale: Float): Int =
            (((heightDp + LABEL_DP * scale) / (GRID_ROW_DP * scale)).toInt() * 2).coerceIn(0, RankedView.LAST_BATTLES)

        @DrawableRes
        fun zoneDrawable(zone: RankedZone?): Int? = when (zone) {
            RankedZone.PROMOTE -> R.drawable.ic_zone_up
            RankedZone.STAY -> R.drawable.ic_zone_stay
            RankedZone.DEMOTE -> R.drawable.ic_zone_down
            null -> null
        }

        @DrawableRes
        fun starsDrawable(stars: Int): Int = when (stars.coerceIn(0, 3)) {
            0 -> R.drawable.ic_stars_0
            1 -> R.drawable.ic_stars_1
            2 -> R.drawable.ic_stars_2
            else -> R.drawable.ic_stars_3
        }

        /** The 1×1's label when there is nothing to show. */
        fun shortMessage(view: RankedView): String = when (view.message) {
            RankedView.NO_KEY -> "Add API key"
            RankedView.NOT_RANKED -> "Not ranked"
            RankedView.LOADING -> "Loading"
            RankedView.NO_DATA -> "No data"
            else -> view.message ?: ""
        }
    }
}

package com.kuswa.clashtimer.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import com.kuswa.clashtimer.MainActivity
import com.kuswa.clashtimer.R
import com.kuswa.clashtimer.core.SizeClass
import com.kuswa.clashtimer.core.WidgetActions
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetLook
import com.kuswa.clashtimer.online.WarNotices
import com.kuswa.clashtimer.online.WarView
import com.kuswa.clashtimer.widget.WidgetTokens.Layout
import com.kuswa.clashtimer.widget.WidgetTokens.Painter
import com.kuswa.clashtimer.widget.WidgetTokens.Role
import com.kuswa.clashtimer.widget.WidgetTokens.Size

/**
 * The War widget (1.2 part 5) at every size class:
 * - TINY: our stars vs theirs, with the state as label (`5h left`, `Victory`).
 * - SMALL: score, time left, my attacks left, one chip line each.
 * - WIDE: score and time on one line, my attacks (stars per attack) on the next.
 * - TALL: SMALL plus clan attacks left, CWL day and season stars, then attacks as they fit.
 * - MEDIUM: CWL day and state, both clans with stars and destruction, my attacks, clan attacks left and
 *   season stars. FULL and LARGE add the war's attacks, newest first.
 * Text times are redrawn at each minute ([WarView.Stats.nextEdge]).
 */
class WarRenderer(private val context: Context) {
    private val pkg = context.packageName
    private var widgetId = 0

    fun render(view: WarView, look: WidgetLook, options: Bundle?, widgetId: Int, now: Long): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sizes = WidgetRenderer.reportedSizes(options)
            if (sizes.size > 1) return RemoteViews(sizes.associateWith { renderSized(view, look, it.width, it.height, widgetId, now) })
        }
        val w = WidgetRenderer.reportedWidthDp(options)?.toFloat() ?: WidgetKind.WAR.defaultWidthDp
        val h = WidgetRenderer.reportedHeightDp(options)?.toFloat() ?: WidgetKind.WAR.defaultHeightDp
        return renderSized(view, look, w, h, widgetId, now)
    }

    fun renderSized(view: WarView, look: WidgetLook, widthDp: Float, heightDp: Float, widgetId: Int, now: Long): RemoteViews {
        this.widgetId = widgetId
        val size = SizeClass.of(widthDp, heightDp)
        val t = Ctx(view, look, Painter(WidgetTokens.paint(look.theme, context.resources.configuration), look.scale(size)), widthDp, heightDp, size, now)
        return when (size) {
            SizeClass.TINY -> tiny(t)
            // A wide widget just under MEDIUM (2 rows on many phones) still gets the whole war, without the
            // name line: the name moves to the footer.
            SizeClass.WIDE -> if (heightDp >= TIGHT_MIN_DP * t.p.scale) full(t, tight = true) else list(t)
            SizeClass.SMALL, SizeClass.TALL -> list(t)
            SizeClass.MEDIUM, SizeClass.FULL, SizeClass.LARGE -> full(t)
        }
    }

    private class Ctx(val view: WarView, val look: WidgetLook, val p: Painter, val w: Float, val h: Float, val size: SizeClass, val now: Long)

    // ---------------------------------------------------------------- TINY

    private fun tiny(t: Ctx): RemoteViews {
        val rv = RemoteViews(pkg, t.p.layout(Layout.TINY))
        panel(rv, t)
        val s = t.view.stats
        rv.setViewVisibility(R.id.tiny_chrono, View.GONE)
        rv.setViewVisibility(R.id.tiny_text, View.VISIBLE)
        t.p.size(rv, R.id.tiny_text, if (t.w < 100) Size.TINY_TIME_NARROW else Size.TINY_TIME, always = true)
        t.p.size(rv, R.id.tiny_label, Size.TINY_LABEL)
        rv.setImageViewResource(R.id.tiny_icon, R.drawable.ic_sword)
        rv.setTextViewText(R.id.tiny_text, s?.scoreText ?: "War")
        if (s != null && s.leading) t.p.color(rv, R.id.tiny_text, Role.GOLD)
        if (t.w >= 110) {
            rv.setViewVisibility(R.id.tiny_label, View.VISIBLE)
            rv.setTextViewText(R.id.tiny_label, s?.shortState(t.now) ?: shortMessage(t.view))
            if (s != null) stateColor(t, rv, R.id.tiny_label, s)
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
        fun line(chips: List<RemoteViews>) {
            if (chips.isEmpty()) return
            val l = RemoteViews(pkg, R.layout.widget_ranked_line)
            chips.forEach { l.addView(R.id.line, it) }
            rv.addView(R.id.list_rows, l)
        }
        val score = chip(t, s.scoreText, R.drawable.ic_star, if (s.leading) Role.GOLD else null)
        val time = chip(t, s.shortState(t.now), R.drawable.ic_clock, stateRole(s))
        val me = meChip(t, s)
        val myStars = s.myAttacks.map { starChip(t, it.stars, it.destructionText) }
        when (t.size) {
            SizeClass.WIDE -> {
                val roomy = t.w >= 360
                if (t.h >= 72) {
                    line(listOfNotNull(score, if (roomy) chip(t, "${s.us.destructionText} : ${s.them.destructionText}") else null, time))
                    val mine = listOf(me) + myStars + listOfNotNull(if (s.cwl) seasonChip(t, s) else null)
                    // A free third slot: the clan's attacks, short ("Clan 21/30") to fit a third of the width.
                    line(mine + if (mine.size < 3) listOf(chip(t, s.clanAttacksShortText, R.drawable.ic_sword)) else emptyList())
                } else {
                    line(listOf(score, time, me))
                }
            }
            SizeClass.TALL -> {
                line(listOf(score))
                line(listOf(time))
                line(listOf(me))
                line(myStars)
                line(listOf(chip(t, s.clanAttacksText, R.drawable.ic_sword)))
                line(listOf(chip(t, s.clanDefensesText, R.drawable.ic_shield)))
                if (s.cwl) line(listOf(chip(t, "Day ${s.day}/${s.days}"), seasonChip(t, s)))
                val lines = 6 + (if (myStars.isEmpty()) 0 else 1) + (if (s.cwl) 1 else 0)
                val fit = ((t.h - 22 - lines * 29 * t.p.scale) / (ATTACK_DP * t.p.scale)).toInt().coerceAtLeast(0)
                s.attacks.take(fit).forEach { rv.addView(R.id.list_rows, attackRow(t, it)) }
            }
            else -> {
                line(listOf(score))
                line(listOf(time))
                line(listOf(me))
            }
        }
        return rv
    }

    // ---------------------------------------------------------------- MEDIUM / FULL / LARGE

    /** [tight]: no name line (the name leads the footer and still switches the account; the panel refreshes). */
    private fun full(t: Ctx, tight: Boolean = false): RemoteViews {
        val rv = RemoteViews(pkg, t.p.layout(Layout.WAR))
        panel(rv, t)
        rv.setTextViewText(R.id.who, t.view.name)
        t.p.size(rv, R.id.who, Size.TITLE_SMALL + 2)
        rv.setOnClickPendingIntent(R.id.who, tapIntent(WidgetActions.ACCOUNT, "next"))
        rv.setOnClickPendingIntent(R.id.war_refresh, panelIntent(t.view))
        if (tight) {
            rv.setViewVisibility(R.id.war_header, View.GONE)
            rv.setOnClickPendingIntent(R.id.war_footer, tapIntent(WidgetActions.ACCOUNT, "next"))
        }
        rv.setTextViewText(R.id.war_footer, if (tight) "${t.view.name} · ${t.view.footer}" else t.view.footer)
        t.p.size(rv, R.id.war_footer, Size.FOOTER)
        val s = t.view.stats
        if (s == null) {
            rv.setViewVisibility(R.id.war_body, View.GONE)
            rv.setViewVisibility(R.id.list_empty, View.VISIBLE)
            rv.setTextViewText(R.id.list_empty, t.view.message)
            t.p.size(rv, R.id.list_empty, Size.EMPTY)
            return rv
        }
        rv.setTextViewText(R.id.war_title, s.titleText.uppercase())
        t.p.size(rv, R.id.war_title, Size.SECTION)
        rv.setTextViewText(R.id.war_state, s.stateText(t.now))
        t.p.size(rv, R.id.war_state, 11f)
        stateColor(t, rv, R.id.war_state, s)

        rv.setTextViewText(R.id.war_us_name, s.us.name)
        rv.setTextViewText(R.id.war_them_name, s.them.name)
        rv.setTextViewText(R.id.war_us_pct, s.us.destructionText)
        rv.setTextViewText(R.id.war_them_pct, s.them.destructionText)
        rv.setTextViewText(R.id.war_us_stars, s.us.stars.toString())
        rv.setTextViewText(R.id.war_them_stars, s.them.stars.toString())
        listOf(R.id.war_us_name, R.id.war_them_name).forEach { t.p.size(rv, it, 12.5f) }
        listOf(R.id.war_us_pct, R.id.war_them_pct).forEach { t.p.size(rv, it, 10.5f) }
        listOf(R.id.war_us_stars, R.id.war_them_stars).forEach { t.p.size(rv, it, 22f) }
        t.p.color(rv, if (s.leading) R.id.war_us_stars else R.id.war_them_stars, Role.GOLD)

        rv.removeAllViews(R.id.chips_row1)
        rv.removeAllViews(R.id.chips_row2)
        // Row 1, mine: "Attacks 1/2", then each attack made (stars and destruction), then in CWL my season stars.
        rv.addView(R.id.chips_row1, meChip(t, s))
        s.myAttacks.forEach { rv.addView(R.id.chips_row1, starChip(t, it.stars, it.destructionText)) }
        if (s.cwl) rv.addView(R.id.chips_row1, seasonChip(t, s))
        // Row 2, the clans: our attacks used and the other clan's attacks on us.
        rv.addView(R.id.chips_row2, chip(t, s.clanAttacksText, R.drawable.ic_sword))
        rv.addView(R.id.chips_row2, chip(t, s.clanDefensesText, R.drawable.ic_shield))

        rv.removeAllViews(R.id.war_attacks)
        t.p.size(rv, R.id.war_attacks_label, Size.SECTION)
        val fit = if (t.size == SizeClass.MEDIUM) 0
        else ((t.h - FIXED_FULL_DP * t.p.scale) / (ATTACK_DP * t.p.scale)).toInt().coerceAtLeast(0)
        val shown = s.attacks.take(fit)
        if (shown.isEmpty()) rv.setViewVisibility(R.id.war_attacks_label, View.GONE)
        shown.forEach { rv.addView(R.id.war_attacks, attackRow(t, it)) }
        return rv
    }

    // ---------------------------------------------------------------- parts

    private fun panel(rv: RemoteViews, t: Ctx) {
        rv.setInt(R.id.panel_bg, "setImageAlpha", t.look.alpha)
        rv.setOnClickPendingIntent(R.id.panel, panelIntent(t.view))
    }

    private fun chip(t: Ctx, text: String, @DrawableRes icon: Int? = null, role: Role? = null): RemoteViews {
        val v = RemoteViews(pkg, t.p.layout(Layout.CHIP))
        if (icon != null) v.setImageViewResource(R.id.chip_icon, icon) else v.setViewVisibility(R.id.chip_icon, View.GONE)
        v.setTextViewText(R.id.chip_text, text)
        t.p.size(v, R.id.chip_text, Size.CHIP)
        if (role != null) t.p.color(v, R.id.chip_text, role)
        return v
    }

    /** My attacks: orange while attacks are left in the last two hours of the war. */
    private fun meChip(t: Ctx, s: WarView.Stats): RemoteViews {
        val urgent = s.phase == WarView.Phase.IN_WAR && s.myAttacksLeft > 0 && s.secondsLeft(t.now) <= WarNotices.WARN_SEC
        return chip(t, s.myAttacksText, R.drawable.ic_sword, if (urgent) Role.IDLE else null)
    }

    /** CWL: my stars this season out of the most possible so far, `Season 12/12`. */
    private fun seasonChip(t: Ctx, s: WarView.Stats): RemoteViews = chip(t, s.seasonText, R.drawable.ic_star, Role.GOLD.takeIf { s.seasonStars == s.seasonMax && (s.seasonMax ?: 0) > 0 })

    private fun starChip(t: Ctx, stars: Int, text: String): RemoteViews {
        val v = RemoteViews(pkg, t.p.layout(Layout.RANKED_STARS))
        v.setImageViewResource(R.id.chip_icon, RankedRenderer.starsDrawable(stars))
        v.setTextViewText(R.id.chip_text, text)
        t.p.size(v, R.id.chip_text, Size.CHIP)
        return v
    }

    /** One attack of the war: sword = ours, shield = theirs on us. */
    private fun attackRow(t: Ctx, a: WarView.AttackLine): RemoteViews {
        val v = RemoteViews(pkg, t.p.layout(Layout.RANKED_BATTLE))
        v.setImageViewResource(R.id.battle_icon, if (a.ours) R.drawable.ic_sword else R.drawable.ic_shield)
        v.setTextViewText(R.id.battle_name, "${a.attacker} vs ${a.defender}")
        v.setImageViewResource(R.id.battle_stars, RankedRenderer.starsDrawable(a.stars))
        v.setTextViewText(R.id.battle_trophies, a.destructionText)
        t.p.size(v, R.id.battle_name, 11.5f)
        t.p.size(v, R.id.battle_trophies, 11.5f)
        if (a.ours && a.stars == 3) t.p.color(v, R.id.battle_trophies, Role.GOLD)
        return v
    }

    private fun stateRole(s: WarView.Stats): Role? = when (s.outcome) {
        WarView.Outcome.WIN -> Role.GOLD
        WarView.Outcome.LOSE -> Role.ERROR
        else -> null
    }

    private fun stateColor(t: Ctx, rv: RemoteViews, id: Int, s: WarView.Stats) {
        stateRole(s)?.let { t.p.color(rv, id, it) }
    }

    private fun panelIntent(view: WarView): PendingIntent =
        if (view.hasKey) tapIntent(WidgetActions.ONLINE_REFRESH, "war")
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
        /** The tight full layout (no name line) needs this much height; below it the chip lines are used. */
        const val TIGHT_MIN_DP = 150f
        /** An attack row: 22 dp + 2 dp gap. */
        private const val ATTACK_DP = 24f
        /** Everything on the full layout except the attacks: padding, header, title, score, two chip rows, label, footer. */
        private const val FIXED_FULL_DP = 15f + 26f + 18f + 46f + 60f + 22f + 19f

        /** The 1×1's label when there is nothing to show. */
        fun shortMessage(view: WarView): String = when (view.message) {
            WarView.NO_KEY -> "Add API key"
            WarView.NOT_IN_CLAN -> "No clan"
            WarView.PRIVATE -> "Private log"
            WarView.NOT_IN_WAR -> "No war"
            WarView.LOADING -> "Loading"
            WarView.NO_DATA -> "No data"
            else -> view.message ?: ""
        }
    }
}

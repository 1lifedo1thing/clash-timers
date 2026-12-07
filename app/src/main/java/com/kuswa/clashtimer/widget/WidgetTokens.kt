package com.kuswa.clashtimer.widget

import android.content.res.Configuration
import android.os.Build
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.LayoutRes
import com.kuswa.clashtimer.R
import com.kuswa.clashtimer.core.WidgetThemeMode

/**
 * The one style/token file for every widget (1.2 part 6): colours per theme, text sizes, and the themed
 * layout / drawable variants. The XML side (layouts, drawables, text styles) is generated from the dark
 * originals by tools/gen_widget_themes.cjs with the same colours.
 */
object WidgetTokens {

    /** Text colours the renderer sets at runtime: dark theme, light theme. */
    enum class Role(val dark: Int, val light: Int) {
        TEXT(0xFFFFFFFF.toInt(), 0xFF2B1E12.toInt()),
        SUB(0xFFE9DCC8.toInt(), 0xFF6B5338.toInt()),
        GOLD(0xFFFFD24A.toInt(), 0xFF9A6400.toInt()),
        GOBLIN(0xFF6FD36A.toInt(), 0xFF2E7D1F.toInt()),
        IDLE(0xFFFFB35C.toInt(), 0xFFB35C00.toInt()),
        ERROR(0xFFFF7A7A.toInt(), 0xFFC62828.toInt()),
        /** Inside spans (one colour for both modes of a "System" widget): readable on wood and on parchment. */
        SPAN_GOLD(0xFFFFD24A.toInt(), 0xFFB07800.toInt()),
        SPAN_SUB(0xFFE9DCC8.toInt(), 0xFF7A6248.toInt()),
    }

    /** Base text sizes in dp at text size M (multiplied by [com.kuswa.clashtimer.core.WidgetLook.scale]). */
    object Size {
        const val TITLE = 17f
        const val TITLE_SMALL = 13f
        const val TH = 12f
        const val AUTO = 11f
        const val SECTION = 12.5f
        const val NAME = 13.5f
        const val NAME_COMPACT = 12f
        const val LEVEL = 11f
        const val LEVEL_COMPACT = 10f
        const val EMPTY = 15f
        const val TIME = 13f
        const val TIME_COMPACT = 12f
        const val PILL = 11f
        const val FOOTER = 11f
        const val NARROW_NAME = 11f
        const val NARROW_TIME = 12f
        const val CHIP = 11f
        const val TINY_TIME = 16f
        const val TINY_TIME_NARROW = 13f
        const val TINY_LABEL = 11f
    }

    /** A theme as the renderer draws it: SYS = "System" on Android 12+, switched by the launcher itself. */
    enum class Paint { DARK, LIGHT, SYS }

    fun paint(mode: WidgetThemeMode, configuration: Configuration): Paint = when (mode) {
        WidgetThemeMode.DARK -> Paint.DARK
        WidgetThemeMode.LIGHT -> Paint.LIGHT
        WidgetThemeMode.SYSTEM -> when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> Paint.SYS
            // Older launchers can't switch per mode: drawn for the current one, redrawn by the next update.
            configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES -> Paint.DARK
            else -> Paint.LIGHT
        }
    }

    /** A layout or drawable with its three theme variants. */
    class Themed(private val dark: Int, private val light: Int, private val sys: Int) {
        fun of(p: Paint): Int = when (p) { Paint.DARK -> dark; Paint.LIGHT -> light; Paint.SYS -> sys }
    }

    object Layout {
        val ROOT = Themed(R.layout.widget_root, R.layout.widget_root_light, R.layout.widget_root_sys)
        val ROW = Themed(R.layout.widget_row, R.layout.widget_row_light, R.layout.widget_row_sys)
        val ROW_COMPACT = Themed(R.layout.widget_row_compact, R.layout.widget_row_compact_light, R.layout.widget_row_compact_sys)
        val ROW_DENSE = Themed(R.layout.widget_row_dense, R.layout.widget_row_dense_light, R.layout.widget_row_dense_sys)
        val ROW_NARROW = Themed(R.layout.widget_row_narrow, R.layout.widget_row_narrow_light, R.layout.widget_row_narrow_sys)
        val CHIP = Themed(R.layout.widget_chip, R.layout.widget_chip_light, R.layout.widget_chip_sys)
        val TINY = Themed(R.layout.widget_tiny, R.layout.widget_tiny_light, R.layout.widget_tiny_sys)
        val LIST = Themed(R.layout.widget_list, R.layout.widget_list_light, R.layout.widget_list_sys)
        val RANKED = Themed(R.layout.widget_ranked, R.layout.widget_ranked_light, R.layout.widget_ranked_sys)
        val RANKED_BATTLE = Themed(R.layout.widget_ranked_battle, R.layout.widget_ranked_battle_light, R.layout.widget_ranked_battle_sys)
        val RANKED_CELL = Themed(R.layout.widget_ranked_cell, R.layout.widget_ranked_cell_light, R.layout.widget_ranked_cell_sys)
        val RANKED_CAPTION = Themed(R.layout.widget_ranked_caption, R.layout.widget_ranked_caption_light, R.layout.widget_ranked_caption_sys)
        val RANKED_STARS = Themed(R.layout.widget_ranked_stars, R.layout.widget_ranked_stars_light, R.layout.widget_ranked_stars_sys)
        val WAR = Themed(R.layout.widget_war, R.layout.widget_war_light, R.layout.widget_war_sys)
    }

    object Drawable {
        val PILL_ON = Themed(R.drawable.pill_on, R.drawable.pill_on_light, R.drawable.pill_on_sys)
        val PILL_OFF = Themed(R.drawable.pill_off, R.drawable.pill_off_light, R.drawable.pill_off_sys)
        val ROW_DONE = Themed(R.drawable.row_done, R.drawable.row_done_light, R.drawable.row_done_sys)
        val ROW_SLOT = Themed(R.drawable.row_slot, R.drawable.row_slot_light, R.drawable.row_slot_sys)
    }

    /** Applies colours and sizes for one rendered view tree. */
    class Painter(val paint: Paint, val scale: Float) {
        fun color(rv: RemoteViews, @IdRes id: Int, role: Role, method: String = "setTextColor") {
            when (paint) {
                Paint.DARK -> rv.setInt(id, method, role.dark)
                Paint.LIGHT -> rv.setInt(id, method, role.light)
                Paint.SYS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) rv.setColorInt(id, method, role.light, role.dark)
                else rv.setInt(id, method, role.dark)
            }
        }

        /** Span colours can't follow the mode on their own: one colour readable on both panels for SYS. */
        fun spanColor(role: Role): Int = when (paint) {
            Paint.DARK -> role.dark
            Paint.LIGHT -> role.light
            Paint.SYS -> when (role) { Role.GOLD -> Role.SPAN_GOLD.light; Role.SUB -> Role.SPAN_SUB.light; else -> role.light }
        }

        /** Text size [dp] × the look scale; skipped at scale 1 (the layout already has it) unless [always]. */
        fun size(rv: RemoteViews, @IdRes id: Int, dp: Float, always: Boolean = false) {
            if (always || scale != 1f) rv.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, dp * scale)
        }

        @LayoutRes fun layout(t: Themed): Int = t.of(paint)
        @DrawableRes fun drawable(t: Themed): Int = t.of(paint)
    }
}

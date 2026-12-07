package com.kuswa.clashtimer.core

import kotlinx.serialization.Serializable

/**
 * Size classes (1.2 part 6). Chosen from the size the launcher reports (dp), by what fits rather than by
 * cell count, since a "2×2" is 150 dp wide on one launcher and 190 dp on another:
 *
 * | class  | cells         | width       | height      |
 * |--------|---------------|-------------|-------------|
 * | TINY   | 1×1–2×1       | < 220       | < 100       |
 * | SMALL  | 2×2 (1×2)     | < 220       | 100–179     |
 * | TALL   | 2×3–2×5       | < 220       | ≥ 180       |
 * | WIDE   | 3×1–5×2       | ≥ 220       | < 180       |
 * | MEDIUM | 3×3–4×3       | ≥ 220       | 180–269     |
 * | FULL   | 4×4+          | ≥ 220       | ≥ 270       |
 * | LARGE  | 5×5+, tablets | ≥ 400       | ≥ 460       |
 */
enum class SizeClass(val minWidthDp: Float, val minHeightDp: Float) {
    TINY(40f, 40f),
    SMALL(40f, 100f),
    WIDE(220f, 40f),
    TALL(40f, 180f),
    MEDIUM(220f, 180f),
    FULL(220f, 270f),
    LARGE(400f, 460f);

    companion object {
        fun of(widthDp: Float, heightDp: Float): SizeClass = when {
            widthDp >= LARGE.minWidthDp && heightDp >= LARGE.minHeightDp -> LARGE
            widthDp < WIDE.minWidthDp -> when {
                heightDp < SMALL.minHeightDp -> TINY
                heightDp < TALL.minHeightDp -> SMALL
                else -> TALL
            }
            heightDp < MEDIUM.minHeightDp -> WIDE
            heightDp < FULL.minHeightDp -> MEDIUM
            else -> FULL
        }
    }
}

/** The widget picker entries. One renderer draws all of them; each shows only its own sections. */
enum class WidgetKind(
    val builders: Boolean,
    val lab: Boolean,
    val pets: Boolean,
    /** Size used when the launcher reports none: the picker entry's target size. */
    val defaultWidthDp: Float,
    val defaultHeightDp: Float,
) {
    /** "Clash Timers": builders, lab and pets. 4×5. */
    TIMER(true, true, true, 300f, 420f),
    /** "Builders only". 4×4. */
    BUILDERS(true, false, false, 300f, 330f),
    /** "Lab & Pets". 4×2. */
    LAB_PETS(false, true, true, 300f, 130f),
    /** 1×1 "Next free builder": always the TINY layout. */
    NEXT_BUILDER(true, false, false, 80f, 80f),
    /** "Ranked" (1.2 part 4): this week's Ranked group from the online API, drawn by RankedRenderer. 4×4. */
    RANKED(false, false, false, 300f, 330f),
    /** "War" (1.2 part 5): the clan's war or CWL day from the online API, drawn by WarRenderer. 4×3. */
    WAR(false, false, false, 300f, 250f),
    /** "Everything" (1.2): the timer, the war and the ranked group stacked in one tall widget (4×7), drawn by CombinedRenderer. */
    COMBINED(true, true, true, 310f, 590f);

    /** Online widgets draw from the API cache, not from the village export. */
    val online: Boolean get() = this == RANKED || this == WAR

    fun sizeClass(widthDp: Float, heightDp: Float): SizeClass =
        if (this == NEXT_BUILDER) SizeClass.TINY else SizeClass.of(widthDp, heightDp)
}

enum class WidgetThemeMode { DARK, LIGHT, SYSTEM }

enum class TextSize(val factor: Float) { S(0.88f), M(1f), L(1.15f) }

/** Look settings shared by every widget (1.2 part 6). */
@Serializable
data class WidgetLook(
    /** Panel opacity, 0–100 %. Rows and buttons stay opaque. */
    val opacity: Int = 100,
    val theme: WidgetThemeMode = WidgetThemeMode.DARK,
    val textSize: TextSize = TextSize.M,
) {
    /** 0–255 for ImageView.setImageAlpha. */
    val alpha: Int get() = (opacity.coerceIn(0, 100) * 255 + 50) / 100

    /** Text scale for a size class: LARGE is FULL with larger type. */
    fun scale(size: SizeClass): Float = textSize.factor * if (size == SizeClass.LARGE) 1.25f else 1f
}

/**
 * "Everything" (1.2, Kuswa: a 4×7 is the biggest his launcher allows): the timer on top, then the war and
 * the ranked group in their 2-row layouts, 4 dp apart. The timer gets what is left; the ranked group gets
 * more battle rows only while that costs the timer nothing.
 */
object CombinedLayout {
    const val GAP_DP = 4f
    /** War without its name line (WarRenderer.TIGHT_MIN_DP). */
    const val WAR_DP = 150f
    /**
     * Ranked without its name line, one row of two battles (RankedRenderer.TIGHT_MIN_DP). Its chip captions
     * (17 dp) only come with an extra row below; at this height the renderer drops them for the battles.
     */
    const val RANKED_DP = 140f
    /** One more row of two battles. */
    const val BATTLE_ROW_DP = 25f
    /** Two more rows show all five battles. */
    const val MAX_EXTRA_BATTLE_ROWS = 2
    /** Below this the timer would lose its rows: the widget shows the timer alone. */
    const val MIN_TIMER_DP = 190f

    data class Split(val timer: Float, val war: Float, val ranked: Float)

    /** Heights for the three panels, or null when they don't fit together (the timer alone is drawn). */
    fun split(m: WidgetModel, widthDp: Float, heightDp: Float, textScale: Float): Split? {
        if (widthDp < SizeClass.WIDE.minWidthDp) return null
        val war = WAR_DP * textScale
        var ranked = RANKED_DP * textScale
        var timer = heightDp - war - ranked - 2 * GAP_DP
        if (timer < MIN_TIMER_DP) return null
        fun shape(h: Float) = WidgetContent.full(m, WidgetKind.TIMER, SizeClass.of(widthDp, h), h, textScale)
            .let { listOf(it.mode, it.lines, it.footer, it.pills, it.builderLimit) }
        repeat(MAX_EXTRA_BATTLE_ROWS) {
            val row = BATTLE_ROW_DP * textScale
            if (timer - row < MIN_TIMER_DP || shape(timer - row) != shape(timer)) return Split(timer, war, ranked)
            timer -= row
            ranked += row
        }
        return Split(timer, war, ranked)
    }
}

/** What each size class shows for each widget kind; pure, so the choices are unit tested. */
object WidgetContent {

    /** Next regular builder to become free (the Goblin isn't one of the player's builders). */
    fun nextBuilder(m: WidgetModel): WidgetRow? =
        m.builderRows.filter { it.kind == RowKind.RUNNING && !it.goblin }.minByOrNull { it.finishAt ?: Long.MAX_VALUE }

    /** Builders free right now (the TINY widget says so instead of a countdown). */
    fun freeBuilders(m: WidgetModel): Int = (m.buildersTotal - m.buildersBusy).coerceAtLeast(0)

    /** The rows a kind shows, in order: builders by finish, then lab (own, Goblin), then pet. */
    fun rows(m: WidgetModel, kind: WidgetKind): List<WidgetRow> = buildList {
        if (kind.builders) addAll(m.builderRows)
        if (kind.lab) addAll(m.labRows)
        if (kind.pets) add(m.petRow)
    }

    /** TINY: the next builder; Lab & Pets shows whichever of lab / pet finishes first. */
    fun tinyRow(m: WidgetModel, kind: WidgetKind): WidgetRow? = when {
        kind.builders -> nextBuilder(m)
        else -> rows(m, kind).filter { it.kind == RowKind.RUNNING }.minByOrNull { it.finishAt ?: Long.MAX_VALUE }
            ?: m.labRow
    }

    /**
     * SMALL: one line each for the next builder, the lab and the pet house (Builders only: the next three
     * builders; Lab & Pets: lab, Goblin lab, pet).
     */
    fun smallRows(m: WidgetModel, kind: WidgetKind): List<WidgetRow> = when (kind) {
        WidgetKind.TIMER -> listOf(
            nextBuilder(m) ?: m.builderRows.firstOrNull() ?: WidgetModelBuilder.idleRow("Builders", GameIds.BUILDERS_HUT),
            m.labRow, m.petRow,
        )
        else -> rows(m, kind).sortedBy { if (it.kind == RowKind.RUNNING) it.finishAt ?: Long.MAX_VALUE else Long.MAX_VALUE }.take(3)
    }

    /** TALL: as many narrow lines as fit; builders first, lab and pet always kept. */
    fun tallRows(m: WidgetModel, kind: WidgetKind, fit: Int): List<WidgetRow> {
        val tail = buildList { if (kind.lab) addAll(m.labRows); if (kind.pets) add(m.petRow) }
        val builders = if (kind.builders) m.builderRows else emptyList()
        val room = (fit - tail.size).coerceAtLeast(if (kind.builders) 1 else 0)
        return builders.take(room) + tail
    }

    /** Height of one narrow line (24 dp + 2 dp gap) and of the list layout's name line, in dp at scale 1. */
    const val NARROW_ROW_DP = 26
    const val LIST_CHROME_DP = 12 + 19

    /** How many narrow lines fit in [heightDp]. */
    fun narrowFit(heightDp: Float, scale: Float): Int =
        ((heightDp - LIST_CHROME_DP * scale) / (NARROW_ROW_DP * maxOf(1f, scale * 0.95f))).toInt().coerceAtLeast(1)

    /** WIDE: chips per row by width (≥ 66 dp each), and one or two rows by height. */
    fun chipsPerRow(widthDp: Float, scale: Float): Int = ((widthDp - 14) / (66 * scale)).toInt().coerceIn(2, 8)

    fun chipRows(heightDp: Float): Int = if (heightDp >= 100) 2 else 1

    /** WIDE keeps the name line only with two chip rows of room. */
    fun wideShowsName(heightDp: Float): Boolean = heightDp >= 100

    /**
     * MEDIUM/FULL/LARGE use the full layout. Which sections, whether the boost buttons show and the
     * footer, and the row size by what fits in [heightDp]. Every job is kept as long as possible (1.2,
     * Kuswa): first smaller rows, then no section lines, then no footer, and only then fewer builder rows.
     */
    data class Full(
        val pills: Boolean,
        val builders: Boolean,
        val lab: Boolean,
        val pets: Boolean,
        val footer: Boolean,
        val mode: LayoutMode,
        /** The BUILDERS / LAB / PETS lines (with the boost buttons). Without them the title counts the builders. */
        val lines: Boolean = true,
        /** Builder rows drawn (soonest first) when not all of them fit; the header still counts them all. */
        val builderLimit: Int = Int.MAX_VALUE,
    )

    /** Fewer builder rows than this and the one-line-per-section layout is used instead. */
    const val MIN_BUILDER_ROWS = 2

    fun full(m: WidgetModel, kind: WidgetKind, size: SizeClass, heightDp: Float?, scale: Float): Full {
        // MEDIUM: no boost buttons (their 40 dp lines don't fit).
        val pills = size != SizeClass.MEDIUM
        val sections = listOf(kind.builders, kind.lab, kind.pets).count { it }
        val builders = if (kind.builders) m.builderRows.size else 0
        val others = (if (kind.lab) m.labRows.size else 0) + (if (kind.pets) 1 else 0)
        val lineDp = if (pills) 40 else 20
        fun height(rowDp: Int, footer: Boolean, lines: Boolean, builderRows: Int = builders) =
            // Rows and the 40 dp buttons have fixed heights; only the text lines grow with the text size.
            24 + 26 * scale + (if (lines) sections * lineDp else 0) + (builderRows + others) * rowDp + (if (footer) 34 * scale else 0f)
        fun full(mode: LayoutMode, footer: Boolean, lines: Boolean, limit: Int = Int.MAX_VALUE) =
            Full(pills && lines, kind.builders, kind.lab, kind.pets, footer, mode, lines, limit)
        if (heightDp == null || heightDp >= height(NORMAL_ROW_DP, true, true)) return full(LayoutMode.NORMAL, true, true)
        val steps = listOf(
            Triple(LayoutMode.COMPACT, true, true),
            Triple(LayoutMode.COMPACT, true, false),
            Triple(LayoutMode.DENSE, true, false),
            Triple(LayoutMode.COMPACT, false, false),
            Triple(LayoutMode.DENSE, false, false),
        )
        for ((mode, footer, lines) in steps) {
            if (heightDp >= height(rowDp(mode), footer, lines)) return full(mode, footer, lines)
        }
        // Not every builder fits even so: the soonest ones in dense rows; lab and pet kept.
        if (builders > MIN_BUILDER_ROWS) {
            val fit = (builders - 1 downTo MIN_BUILDER_ROWS).firstOrNull { heightDp >= height(DENSE_ROW_DP, false, false, it) }
            if (fit != null) return full(LayoutMode.DENSE, false, false, fit)
        }
        return full(LayoutMode.SUMMARY, footer = false, lines = false)
    }

    /** Row heights with their 2–3 dp gap. */
    const val NORMAL_ROW_DP = 33
    const val COMPACT_ROW_DP = 27
    const val DENSE_ROW_DP = 24

    fun rowDp(mode: LayoutMode): Int = when (mode) {
        LayoutMode.NORMAL -> NORMAL_ROW_DP
        LayoutMode.DENSE -> DENSE_ROW_DP
        else -> COMPACT_ROW_DP
    }

    /** Short static time for chips: `42m`, `5h 10m`, `1d 4h`, or `Done`. */
    fun chipText(row: WidgetRow, now: Long): String = when (row.kind) {
        RowKind.RUNNING -> row.finishAt?.let { WidgetModelBuilder.formatRemaining(maxOf(0, it - now)) } ?: ""
        RowKind.COMPLETED -> "Done"
        RowKind.IDLE -> "Idle"
    }
}

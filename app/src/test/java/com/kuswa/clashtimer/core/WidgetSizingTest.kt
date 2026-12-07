package com.kuswa.clashtimer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.2 part 6: size classes and what each one shows. */
class WidgetSizingTest {

    @Test fun `size classes by reported dp`() {
        // Typical phone cells are ~70-90 dp wide and ~90-110 dp tall.
        assertEquals(SizeClass.TINY, SizeClass.of(70f, 80f))      // 1×1
        assertEquals(SizeClass.TINY, SizeClass.of(150f, 80f))     // 2×1
        assertEquals(SizeClass.SMALL, SizeClass.of(150f, 160f))   // 2×2
        assertEquals(SizeClass.TALL, SizeClass.of(150f, 250f))    // 2×3
        assertEquals(SizeClass.TALL, SizeClass.of(150f, 450f))    // 2×5
        assertEquals(SizeClass.WIDE, SizeClass.of(240f, 80f))     // 3×1
        assertEquals(SizeClass.WIDE, SizeClass.of(380f, 170f))    // 5×2
        assertEquals(SizeClass.MEDIUM, SizeClass.of(240f, 250f))  // 3×3
        assertEquals(SizeClass.MEDIUM, SizeClass.of(320f, 260f))  // 4×3
        assertEquals(SizeClass.FULL, SizeClass.of(320f, 350f))    // 4×4
        assertEquals(SizeClass.FULL, SizeClass.of(320f, 450f))    // 4×5
        assertEquals(SizeClass.LARGE, SizeClass.of(400f, 460f))   // 5×5
        assertEquals(SizeClass.FULL, SizeClass.of(399f, 600f))
    }

    @Test fun `next free builder is always tiny`() {
        assertEquals(SizeClass.TINY, WidgetKind.NEXT_BUILDER.sizeClass(300f, 300f))
        assertEquals(SizeClass.FULL, WidgetKind.TIMER.sizeClass(WidgetKind.TIMER.defaultWidthDp, WidgetKind.TIMER.defaultHeightDp))
        assertEquals(SizeClass.WIDE, WidgetKind.LAB_PETS.sizeClass(WidgetKind.LAB_PETS.defaultWidthDp, WidgetKind.LAB_PETS.defaultHeightDp))
    }

    @Test fun `look values`() {
        assertEquals(255, WidgetLook(opacity = 100).alpha)
        assertEquals(0, WidgetLook(opacity = 0).alpha)
        assertEquals(128, WidgetLook(opacity = 50).alpha)
        assertEquals(255, WidgetLook(opacity = 140).alpha)
        assertEquals(1.15f * 1.25f, WidgetLook(textSize = TextSize.L).scale(SizeClass.LARGE), 1e-4f)
        assertEquals(0.88f, WidgetLook(textSize = TextSize.S).scale(SizeClass.FULL), 1e-4f)
    }

    @Test fun `the look survives a settings round trip, and old settings get the default`() {
        val s = AppSettings(look = WidgetLook(opacity = 40, theme = WidgetThemeMode.SYSTEM, textSize = TextSize.L))
        assertEquals(s.look, AppSettings.decode(s.encode()).look)
        assertEquals(WidgetLook(), AppSettings.decode("""{"liveCountdown":true}""").look)
    }

    private val model: WidgetModel by lazy {
        val state = (SyncLogic.apply(AppState(), SampleExports.text("export_5.json")) as SyncLogic.Outcome.Synced).state
        WidgetModelBuilder.build(state, AppSettings(), SampleExports.names, SampleExports.times, state.export!!.timestamp + 600)
    }

    @Test fun `tiny shows the next regular builder to finish`() {
        val next = WidgetContent.tinyRow(model, WidgetKind.NEXT_BUILDER)!!
        val running = model.builderRows.filter { it.kind == RowKind.RUNNING && !it.goblin }
        assertEquals(running.minOf { it.finishAt!! }, next.finishAt)
        assertFalse(next.goblin)
        // Lab & Pets: whichever of lab / pet finishes first.
        val lp = WidgetContent.tinyRow(model, WidgetKind.LAB_PETS)!!
        assertTrue(lp in model.labRows + model.petRow)
    }

    @Test fun `small shows next builder, lab and pet`() {
        val rows = WidgetContent.smallRows(model, WidgetKind.TIMER)
        assertEquals(3, rows.size)
        assertEquals(WidgetContent.nextBuilder(model), rows[0])
        assertEquals(model.labRow, rows[1])
        assertEquals(model.petRow, rows[2])
        assertEquals(3, WidgetContent.smallRows(model, WidgetKind.BUILDERS).size)
    }

    @Test fun `tall keeps lab and pet and fills the rest with builders`() {
        val rows = WidgetContent.tallRows(model, WidgetKind.TIMER, fit = 4)
        assertEquals(4, rows.size)
        assertEquals(model.petRow, rows.last())
        assertTrue(model.labRow in rows)
        // Even when nothing fits, one builder line stays.
        assertEquals(1 + model.labRows.size + 1, WidgetContent.tallRows(model, WidgetKind.TIMER, fit = 1).size)
        assertTrue(WidgetContent.tallRows(model, WidgetKind.LAB_PETS, fit = 9).none { it in model.builderRows })
    }

    @Test fun `narrow fit and chip counts`() {
        assertEquals(10, WidgetContent.narrowFit(300f, 1f))
        assertEquals(1, WidgetContent.narrowFit(20f, 1f))
        assertEquals(4, WidgetContent.chipsPerRow(300f, 1f))
        assertEquals(2, WidgetContent.chipsPerRow(100f, 1f))
        assertEquals(8, WidgetContent.chipsPerRow(900f, 1f))
        assertEquals(1, WidgetContent.chipRows(80f))
        assertEquals(2, WidgetContent.chipRows(120f))
    }

    @Test fun `medium drops the boost buttons, then section lines, before any job`() {
        val jobs = model.builderRows.size + model.labRows.size + 1
        val medium = WidgetContent.full(model, WidgetKind.TIMER, SizeClass.MEDIUM, 250f, 1f)
        assertFalse(medium.pills)
        assertTrue(medium.builders && medium.lab && medium.pets)
        assertEquals(Int.MAX_VALUE, medium.builderLimit)
        val full = WidgetContent.full(model, WidgetKind.TIMER, SizeClass.FULL, null, 1f)
        assertTrue(full.pills && full.pets && full.footer && full.lines)
        assertEquals(LayoutMode.NORMAL, full.mode)
        val labPets = WidgetContent.full(model, WidgetKind.LAB_PETS, SizeClass.MEDIUM, 250f, 1f)
        assertTrue(labPets.lab && labPets.pets && !labPets.builders)
        // 3 cell rows on the owner's phone (about 246 dp): every job in dense rows, no section lines.
        val phone = WidgetContent.full(model, WidgetKind.TIMER, SizeClass.MEDIUM, 246f, 1f)
        assertFalse(phone.lines)
        assertEquals(Int.MAX_VALUE, phone.builderLimit)
        assertTrue(24 + 26 + jobs * WidgetContent.rowDp(phone.mode) + (if (phone.footer) 34 else 0) <= 246)
        // Lines go before rows: a widget with room for every row keeps them, even without its section lines.
        val roomy = WidgetContent.full(model, WidgetKind.TIMER, SizeClass.FULL, 24f + 26 + 3 * 40 + jobs * 27 + 34, 1f)
        assertTrue(roomy.lines && roomy.mode == LayoutMode.COMPACT)
        // Very short: the soonest builders in dense rows, lab and pet kept; then one line per section.
        val capped = WidgetContent.full(model, WidgetKind.TIMER, SizeClass.MEDIUM, 190f, 1f)
        assertEquals(LayoutMode.DENSE, capped.mode)
        assertTrue(capped.builderLimit in WidgetContent.MIN_BUILDER_ROWS until model.builderRows.size)
        assertEquals(LayoutMode.SUMMARY, WidgetContent.full(model, WidgetKind.TIMER, SizeClass.FULL, 120f, 1f).mode)
    }

    @Test fun `chip text is minutes, Done or Idle`() {
        val row = model.builderRows.first { it.kind == RowKind.RUNNING }
        assertEquals(WidgetModelBuilder.formatRemaining(row.finishAt!! - 1000), WidgetContent.chipText(row, 1000))
        assertEquals("Done", WidgetContent.chipText(row.copy(kind = RowKind.COMPLETED), 0))
        assertEquals("Idle", WidgetContent.chipText(row.copy(kind = RowKind.IDLE), 0))
    }
}

package com.kuswa.clashtimer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.2 part 2: per-widget account binding, header cycling, actions on the widget's account, reorder/delete. */
class BindingsTest {
    private val textA = SampleExports.text("export_5.json")      // #TEST005
    private val textB = SampleExports.text("alt_export_1.json")  // #TEST006, synced last → current
    private val ab = AccountSync.apply(AccountSync.apply(Accounts(), textA).first, textB).first
    private val tags = ab.tags

    @Test fun cycleGoesThroughEveryAccountThenFollow() {
        assertEquals(listOf("#TEST005", "#TEST006"), tags)
        var b = WidgetBindings()
        assertEquals(WidgetBinding.Follow, b.of(7))
        val seen = (1..4).map { b = b.cycle(7, tags); b.of(7) }
        assertEquals(
            listOf(WidgetBinding.Pinned("#TEST005"), WidgetBinding.Pinned("#TEST006"), WidgetBinding.Follow, WidgetBinding.Pinned("#TEST005")),
            seen,
        )
        // Other widgets are untouched.
        assertEquals(WidgetBinding.Follow, b.of(8))
    }

    @Test fun pinnedToARemovedAccountFallsBackToCurrent() {
        val b = WidgetBindings().set(3, WidgetBinding.Pinned("#GONE"))
        assertEquals("#TEST006", ab.tagFor(b.of(3)))
        // ... and the next tap starts the cycle again.
        assertEquals(WidgetBinding.Follow, b.cycle(3, tags).of(3))
    }

    @Test fun bindingsSurviveJsonAndOnDeleted() {
        val b = WidgetBindings().set(1, WidgetBinding.Pinned("#TEST005")).set(2, WidgetBinding.Pinned("#TEST006"))
        assertEquals(b, WidgetBindings.decode(b.encode()))
        assertEquals(WidgetBindings(mapOf(2 to "#TEST006")), b.remove(intArrayOf(1, 99)))
        assertEquals(WidgetBindings(), WidgetBindings.decode("garbage"))
    }

    @Test fun actionsGoToTheWidgetsAccountNotCurrent() {
        val pinned = WidgetBinding.Pinned("#TEST005")
        val tag = ab.tagFor(pinned)
        val after = ab.updateTag(tag) {
            WidgetActions.apply(it, WidgetActions.ADD_BOOST, BoostType.BUILDER_BITE.name, SampleExports.export5.timestamp + 10, AppSettings().boosts)
        }
        assertEquals(ab.byTag.getValue("#TEST006"), after.byTag.getValue("#TEST006"))
        assertTrue(after.byTag.getValue("#TEST005").boosts.size > ab.byTag.getValue("#TEST005").boosts.size)
        assertEquals("#TEST006", after.current)
    }

    @Test fun reorderChangesCycleOrder() {
        val moved = ab.move("#TEST006", -1)
        assertEquals(listOf("#TEST006", "#TEST005"), moved.tags)
        assertEquals(moved, moved.move("#TEST006", -5)) // already first
        assertEquals(WidgetBinding.Pinned("#TEST006"), WidgetBindings().cycle(1, moved.tags).of(1))
        assertEquals(moved, Accounts.decode(moved.encode()))
    }

    @Test fun deleteAndUndo() {
        val (gone, removed) = ab.remove("#TEST006")
        assertFalse("#TEST006" in gone.byTag)
        assertEquals("#TEST005", gone.current) // the current account was removed → the next one shows
        val back = gone.restore(removed!!)
        assertEquals(ab.byTag, back.byTag)
        assertEquals(ab.tags, back.tags)
        assertEquals("#TEST006", back.current)
        assertNull(ab.remove("#NOPE").second)
        // Removing the last account leaves no current account.
        val (empty, _) = gone.remove("#TEST005")
        assertNull(empty.current)
        assertEquals(AppState(), empty.currentState)
    }

    @Test fun headerTapsAreDebounced() {
        val d = Debouncer(400)
        assertTrue(d.accept("w1", 1_000))
        assertFalse(d.accept("w1", 1_399))
        assertTrue(d.accept("w2", 1_100)) // per widget
        assertTrue(d.accept("w1", 1_400))
    }

    @Test fun notificationsNameTheAccountWhenThereAreSeveral() {
        val named = ab.rename("#TEST005", "Kuswa")
        val s5 = named.byTag.getValue("#TEST005")
        val t = FinishNotices.nextFinish(s5, AppSettings(), s5.export!!.timestamp)!! + 10
        val mine = AccountNotices.check(named, AppSettings(), SampleExports.names, t).second.filter { it.jobKey.startsWith("#TEST005/") }
        assertTrue(mine.isNotEmpty())
        assertTrue(mine.all { it.title.endsWith(" · Kuswa") })
        val single = Accounts(byTag = mapOf("#TEST005" to s5), current = "#TEST005")
        assertTrue(AccountNotices.check(single, AppSettings(), SampleExports.names, t).second.none { it.title.contains(" · ") })
    }
}

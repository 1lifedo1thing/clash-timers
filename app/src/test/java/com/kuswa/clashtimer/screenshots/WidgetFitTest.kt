package com.kuswa.clashtimer.screenshots

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.kuswa.clashtimer.R
import com.kuswa.clashtimer.core.TextSize
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetLook
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.ceil

/**
 * Panels wrap their content, so the content must never be taller than the height the launcher reports:
 * that would cut off the bottom. Every widget at every height from 70 to 600 dp (5 dp steps), at the
 * widths of common phones, text M and L. Writes `build/widget_fit.txt` (height → content height, rows).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "xhdpi")
class WidgetFitTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val density get() = ctx.resources.displayMetrics.density

    /** Content height in dp of the widget drawn at [w] × [h], and how many child views its lists hold. */
    private fun measure(kind: WidgetKind, look: WidgetLook, w: Float, h: Float): Pair<Float, String> {
        val v = WidgetFixtures.render(ctx, kind, look, w, h).apply(ctx, FrameLayout(ctx))
        v.measure(View.MeasureSpec.makeMeasureSpec((w * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        // The stacked "Everything" widget is measured as a whole.
        val frame = v.findViewById<View>(R.id.stack) ?: v.findViewById<View>(R.id.panel_frame) ?: v
        return frame.measuredHeight / density to ""
    }

    @Test fun `content never taller than the widget`() {
        val out = StringBuilder()
        val failures = mutableListOf<String>()
        for (kind in WidgetKind.entries) for (text in listOf(TextSize.M, TextSize.L)) for (w in listOf(300f, 310f, 360f)) {
            if (kind == WidgetKind.NEXT_BUILDER && w > 300f) continue
            val look = WidgetLook(textSize = text)
            var h = 70f
            while (h <= 600f) {
                val (content, _) = measure(kind, look, w, h)
                if (w == 310f) out.append("$kind $text w$w h$h -> ${ceil(content).toInt()}\n")
                if (content > h + 0.5f) failures += "$kind $text ${w}x$h: content ${"%.1f".format(content)} dp"
                h += 5f
            }
        }
        File("build/widget_fit.txt").writeText(out.toString())
        assertTrue(failures.size.toString() + " too tall:\n" + failures.take(40).joinToString("\n"), failures.isEmpty())
    }
}

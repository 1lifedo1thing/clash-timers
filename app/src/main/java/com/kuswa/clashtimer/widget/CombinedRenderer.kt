package com.kuswa.clashtimer.widget

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.RemoteViews
import com.kuswa.clashtimer.R
import com.kuswa.clashtimer.core.CombinedLayout
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetModel
import com.kuswa.clashtimer.online.RankedView
import com.kuswa.clashtimer.online.WarView

/**
 * "Everything" (1.2): the timer widget with the war and the ranked group under it, in one widget
 * ([CombinedLayout] shares the height). Each panel is drawn by its own renderer, so taps work as on the
 * single widgets. Without an API key, or when the three don't fit, it is the timer widget alone.
 */
class CombinedRenderer(private val context: Context) {
    private val pkg = context.packageName

    /** Some panel used minute text: the caller adds the model's minute edges to the redraw alarm. */
    var usedStaticText = false
        private set

    fun render(
        model: WidgetModel, war: WarView, ranked: RankedView, look: WidgetRenderer.Look, options: Bundle?,
        widgetId: Int, nowMs: Long = System.currentTimeMillis(), elapsed: Long = SystemClock.elapsedRealtime(),
    ): RemoteViews {
        usedStaticText = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sizes = WidgetRenderer.reportedSizes(options)
            if (sizes.size > 1) {
                return RemoteViews(sizes.associateWith { renderSized(model, war, ranked, look, it.width, it.height, widgetId, nowMs, elapsed) })
            }
        }
        val w = WidgetRenderer.reportedWidthDp(options)?.toFloat() ?: WidgetKind.COMBINED.defaultWidthDp
        val h = WidgetRenderer.reportedHeightDp(options)?.toFloat() ?: WidgetKind.COMBINED.defaultHeightDp
        return renderSized(model, war, ranked, look, w, h, widgetId, nowMs, elapsed)
    }

    fun renderSized(
        model: WidgetModel, war: WarView, ranked: RankedView, look: WidgetRenderer.Look, widthDp: Float, heightDp: Float,
        widgetId: Int = 0, nowMs: Long = System.currentTimeMillis(), elapsed: Long = SystemClock.elapsedRealtime(),
        /** The war's clock in s: [nowMs] in the app; tests draw demo timers and a demo war from different days. */
        warNow: Long = nowMs / 1000,
    ): RemoteViews {
        val timer = WidgetRenderer(context)
        val split = if (war.hasKey) CombinedLayout.split(model, widthDp, heightDp, look.look.textSize.factor) else null
        if (split == null) {
            return timer.renderSized(model, WidgetKind.TIMER, look, widthDp, heightDp, widgetId, nowMs, elapsed)
                .also { usedStaticText = usedStaticText || timer.usedStaticText }
        }
        val rv = RemoteViews(pkg, R.layout.widget_stack)
        rv.removeAllViews(R.id.stack)
        rv.addView(R.id.stack, timer.renderSized(model, WidgetKind.TIMER, look, widthDp, split.timer, widgetId, nowMs, elapsed))
        usedStaticText = usedStaticText || timer.usedStaticText
        rv.addView(R.id.stack, RemoteViews(pkg, R.layout.widget_gap))
        rv.addView(R.id.stack, WarRenderer(context).renderSized(war, look.look, widthDp, split.war, widgetId, warNow))
        rv.addView(R.id.stack, RemoteViews(pkg, R.layout.widget_gap))
        rv.addView(R.id.stack, RankedRenderer(context).renderSized(ranked, look.look, widthDp, split.ranked, widgetId))
        return rv
    }
}

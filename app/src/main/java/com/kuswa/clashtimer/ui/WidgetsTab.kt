package com.kuswa.clashtimer.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kuswa.clashtimer.R
import com.kuswa.clashtimer.core.AppSettings
import com.kuswa.clashtimer.core.CountdownStyle
import com.kuswa.clashtimer.core.TextSize
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetModel
import com.kuswa.clashtimer.core.WidgetThemeMode
import com.kuswa.clashtimer.ui.theme.Wood
import com.kuswa.clashtimer.online.RankedView
import com.kuswa.clashtimer.online.WarView
import com.kuswa.clashtimer.widget.CombinedRenderer
import com.kuswa.clashtimer.widget.RankedRenderer
import com.kuswa.clashtimer.widget.WarRenderer
import com.kuswa.clashtimer.widget.WidgetRenderer
import com.kuswa.clashtimer.widget.WidgetUpdater
import kotlin.math.roundToInt

/** What each picker entry is called, its default size and its preview image. */
private class KindInfo(val kind: WidgetKind, val title: String, val size: String, val preview: Int, val short: String)

private val KINDS = listOf(
    KindInfo(WidgetKind.TIMER, "Clash Timers", "Builders, lab, pets · 4×5", R.drawable.widget_preview_timer, "All"),
    KindInfo(WidgetKind.BUILDERS, "Builders only", "4×4", R.drawable.widget_preview_builders, "Builders"),
    KindInfo(WidgetKind.LAB_PETS, "Lab & Pets", "4×2", R.drawable.widget_preview_labpets, "Lab"),
    KindInfo(WidgetKind.NEXT_BUILDER, "Next free builder", "1×1", R.drawable.widget_preview_next, "Next"),
    KindInfo(WidgetKind.RANKED, "Ranked", "Rank, trophies, battles · 4×4 · API key", R.drawable.widget_preview_ranked, "Ranked"),
    KindInfo(WidgetKind.WAR, "War", "Score, time left, attacks · 4×3 · API key", R.drawable.widget_preview_war, "War"),
    KindInfo(WidgetKind.COMBINED, "Everything", "Timers, war and ranked · 4×7 · API key", R.drawable.widget_preview_combined, "4×7"),
)

private val WallBrush = Brush.linearGradient(listOf(Color(0xFF6F8FB0), Color(0xFF3E5672), Color(0xFF2B3D52)))

/**
 * Widgets: a live preview of the real widget (the same RemoteViews the home screen gets), the look
 * settings every widget shares, and the four widget types with "add to home screen".
 */
@Composable
fun WidgetsTab(
    model: WidgetModel,
    ranked: RankedView,
    war: WarView,
    settings: AppSettings,
    placed: List<Pair<Int, WidgetKind>>,
    /** Minute clock: the preview is redrawn once a minute (its countdowns tick by themselves). */
    minute: Long,
    /** The screen clock in ms (the screenshot test fixes it). */
    nowMs: Long,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var previewKind by rememberSaveable { mutableStateOf(WidgetKind.LAB_PETS) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Segmented(KINDS.map { it.kind to it.short }, previewKind, { previewKind = it })
        WidgetPreview(model, ranked, war, settings, previewKind, minute, nowMs)
    }

    WoodCard(title = "Look", trailing = { Note("all widgets") }) {
        val look = settings.look
        fun setLook(f: (com.kuswa.clashtimer.core.WidgetLook) -> com.kuswa.clashtimer.core.WidgetLook) =
            onChange { it.copy(look = f(it.look)) }

        // The slider moves freely; the setting (and a widget redraw) is saved when the finger lifts.
        var opacity by remember(look.opacity) { mutableFloatStateOf(look.opacity.toFloat()) }
        SettingLine("Background", divider = false) { Text("${opacity.roundToInt()}%", style = lilita(14f, Wood.Gold, null)) }
        Slider(
            value = opacity,
            onValueChange = { opacity = it },
            onValueChangeFinished = { val v = opacity.roundToInt(); setLook { it.copy(opacity = v) } },
            valueRange = 0f..100f,
            steps = 19,
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFFFFF3D2),
                activeTrackColor = Wood.GoldLo,
                inactiveTrackColor = Wood.Well,
                activeTickColor = Wood.GoldHi,
                inactiveTickColor = Wood.Dim.copy(alpha = 0.4f),
            ),
        )
        SettingLine("Theme", hint = themeHint())
        Segmented(
            listOf(WidgetThemeMode.DARK to "Wood", WidgetThemeMode.LIGHT to "Parchment", WidgetThemeMode.SYSTEM to "System"),
            look.theme,
            { v -> setLook { it.copy(theme = v) } },
        )
        SettingLine("Text size")
        Segmented(listOf(TextSize.S to "S", TextSize.M to "M", TextSize.L to "L"), look.textSize, { v -> setLook { it.copy(textSize = v) } })
        SettingLine("Times show", hint = "Time left 10:57:12 · Finish Thu 18:36 · Both 1d 4h · Thu 18:36")
        Segmented(
            listOf(CountdownStyle.TIME_LEFT to "Time left", CountdownStyle.FINISH_TIME to "Finish", CountdownStyle.BOTH to "Both"),
            settings.countdownStyle,
            { v -> onChange { it.copy(countdownStyle = v) } },
        )
        SwitchLine(
            "Live seconds",
            settings.liveCountdown,
            hint = "Turn off if the countdowns don't show on your launcher",
        ) { on -> onChange { it.copy(liveCountdown = on) } }
    }

    WoodCard(title = "Add a widget") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (pair in KINDS.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (k in pair) {
                        WidgetTile(k, Modifier.weight(1f)) { onMessage(pin(context, k.kind)) }
                    }
                }
            }
        }
        Note(
            if (placed.isEmpty()) "No widget on your home screen yet. Tap a type above, or long-press the home screen > Widgets > Clash Timers."
            else "On your home screen: " + KINDS.mapNotNull { k ->
                placed.count { it.second == k.kind }.takeIf { it > 0 }?.let { n -> if (n == 1) k.title else "${k.title} ×$n" }
            }.joinToString(" · ") + ". Tap a widget's name to switch village.",
        )
    }
}

@Composable
private fun themeHint(): String? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "System follows dark mode" else "System switches at the next widget update"

@Composable
private fun WidgetTile(k: KindInfo, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.25f))
            .border(1.dp, Color.White.copy(alpha = 0.1f), shape)
            .clickable(onClickLabel = "Add to home screen", onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(74.dp).clip(RoundedCornerShape(8.dp)).background(WallBrush),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(k.preview), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.padding(5.dp))
        }
        Text(k.title, style = lilita(13f))
        Note(k.size)
    }
}

/** Asks the launcher to place a widget of [kind] (Android 8+, if the launcher supports it). */
private fun pin(context: Context, kind: WidgetKind): String {
    val manager = AppWidgetManager.getInstance(context)
    val cls = WidgetUpdater.PROVIDERS.firstOrNull { it.second == kind }?.first ?: return "Unknown widget."
    val ok = runCatching {
        manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(ComponentName(context, cls), null, null)
    }.getOrDefault(false)
    return if (ok) "Confirm on the home screen to add it."
    else "Your launcher can't add widgets from apps. Long-press the home screen > Widgets > Clash Timers."
}

/**
 * The real widget for [kind] at its default size, drawn from the same RemoteViews the launcher gets
 * (falls back to the picker image if that fails). Touches go to the screen, not the widget's buttons.
 */
@Composable
private fun WidgetPreview(model: WidgetModel, ranked: RankedView, war: WarView, settings: AppSettings, kind: WidgetKind, minute: Long, nowMs: Long) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(14.dp)
    val w = kind.defaultWidthDp.coerceAtMost(300f)
    val h = kind.defaultHeightDp
    val views: RemoteViews? = remember(kind, settings, minute, model.hasData, model.title, model.allRows.size, ranked, war) {
        runCatching {
            if (kind == WidgetKind.RANKED) RankedRenderer(context).renderSized(ranked, settings.look, w, h)
            else if (kind == WidgetKind.WAR) WarRenderer(context).renderSized(war, settings.look, w, h, 0, nowMs / 1000)
            else if (kind == WidgetKind.COMBINED) CombinedRenderer(context).renderSized(model, war, ranked, WidgetRenderer.Look.of(settings), w, h, nowMs = nowMs)
            else WidgetRenderer(context).renderSized(model, kind, WidgetRenderer.Look.of(settings), w, h, nowMs = nowMs)
        }.getOrNull()
    }
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(WallBrush)
            .border(1.5.dp, Wood.WellEdge, shape)
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (views == null) {
            Image(painterResource(KINDS.first { it.kind == kind }.preview), contentDescription = "Widget preview")
        } else {
            AndroidView(
                factory = { ctx -> NoTouchFrame(ctx) },
                update = { frame ->
                    if (frame.tag !== views) {
                        frame.tag = views
                        frame.removeAllViews()
                        runCatching { frame.addView(views.apply(context, frame)) }
                    }
                },
                modifier = Modifier.size(w.dp, h.dp),
            )
        }
    }
}

/** Holds the preview: swallows taps so the widget's buttons don't act from inside the app. */
private class NoTouchFrame(context: Context) : FrameLayout(context) {
    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?): Boolean = false
}

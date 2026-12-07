package com.kuswa.clashtimer.screenshots

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import com.kuswa.clashtimer.MainActivity
import com.kuswa.clashtimer.core.AppSettings
import com.kuswa.clashtimer.core.AppState
import com.kuswa.clashtimer.core.SampleExports
import com.kuswa.clashtimer.core.SizeClass
import com.kuswa.clashtimer.core.SyncLogic
import com.kuswa.clashtimer.core.TextSize
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetLook
import com.kuswa.clashtimer.core.WidgetModelBuilder
import com.kuswa.clashtimer.core.WidgetThemeMode
import com.kuswa.clashtimer.online.OnlineCache
import com.kuswa.clashtimer.online.RankedView
import com.kuswa.clashtimer.online.WarView
import com.kuswa.clashtimer.widget.RankedRenderer
import com.kuswa.clashtimer.widget.WarRenderer
import com.kuswa.clashtimer.widget.WidgetRenderer
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.ZoneId

/**
 * The owner's phone runs Android 10 (API 29), where 1.2.0 showed "Problem loading widget" and a white app
 * screen. Everything else is tested on API 35, so this applies every widget at every size the way a
 * launcher does on API 29, and starts the real app there.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "xhdpi")
class Android10Test {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun apply(rv: RemoteViews, w: Float, h: Float) {
        val v = rv.apply(ctx, FrameLayout(ctx))
        val d = ctx.resources.displayMetrics.density
        v.measure(View.MeasureSpec.makeMeasureSpec((w * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((h * d).toInt(), View.MeasureSpec.EXACTLY))
        v.layout(0, 0, (w * d).toInt(), (h * d).toInt())
        v.draw(Canvas(Bitmap.createBitmap((w * d).toInt(), (h * d).toInt(), Bitmap.Config.ARGB_8888)))
    }

    @Test fun `every widget applies on API 29`() {
        val state = (SyncLogic.apply(AppState(), SampleExports.text("export_5.json")) as SyncLogic.Outcome.Synced).state
        val now = state.export!!.timestamp + 600
        val models = listOf(
            WidgetModelBuilder.build(AppState(), AppSettings(), SampleExports.names, SampleExports.times, now, zone = ZoneId.of("Asia/Karachi")),
            WidgetModelBuilder.build(state, AppSettings(), SampleExports.names, SampleExports.times, now, zone = ZoneId.of("Asia/Karachi"), playerName = "Chief"),
        )
        val failures = mutableListOf<String>()
        for (theme in WidgetThemeMode.entries) for (text in TextSize.entries) {
            val look = WidgetLook(theme = theme, textSize = text)
            for ((size, wh) in WidgetScreenshotTest.SIZES) {
                val (w, h) = wh
                for (kind in WidgetKind.entries) {
                    val label = "$kind $size $theme $text"
                    try {
                        when (kind) {
                            WidgetKind.RANKED -> apply(RankedRenderer(ctx).renderSized(RankedView.build("Chief", OnlineCache(), false, now), look, w, h, 1), w, h)
                            WidgetKind.WAR -> apply(WarRenderer(ctx).renderSized(WarView.build("Chief", OnlineCache(), false, now), look, w, h, 1, now), w, h)
                            // With the demo war and ranked data (key or not, the stack must apply).
                            WidgetKind.COMBINED -> for (m in models) apply(WidgetFixtures.render(ctx, kind, look, w, h), w, h)
                            else -> for (m in models) apply(
                                WidgetRenderer(ctx).renderSized(m, kind, WidgetRenderer.Look(live = true, look = look), w, h, widgetId = 1, nowMs = now * 1000, elapsed = SystemClock.elapsedRealtime()),
                                w, h,
                            )
                        }
                    } catch (t: Throwable) {
                        failures += "$label: ${t.javaClass.simpleName}: ${t.message?.take(300)} / cause ${t.cause?.javaClass?.simpleName}: ${t.cause?.message?.take(300)}"
                    }
                }
            }
        }
        File("build/android10_failures.txt").writeText(failures.joinToString("\n"))
        assertTrue(failures.take(10).joinToString("\n"), failures.isEmpty())
    }

    @Test fun `the app starts and draws on API 29`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        val view = controller.get().window.decorView
        val bitmap = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/app-screens").mkdirs()
        File("build/app-screens/android10_start.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val colours = HashSet<Int>()
        for (y in 0 until bitmap.height step 16) for (x in 0 until bitmap.width step 16) colours += bitmap.getPixel(x, y)
        assertTrue("the app looks empty (${colours.size} colours)", colours.size > 20)
    }
}

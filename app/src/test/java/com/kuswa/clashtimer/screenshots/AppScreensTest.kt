package com.kuswa.clashtimer.screenshots

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.core.app.ApplicationProvider
import com.kuswa.clashtimer.ClashApp
import com.kuswa.clashtimer.core.ExportParser
import com.kuswa.clashtimer.core.ParseResult
import com.kuswa.clashtimer.core.SampleExports
import com.kuswa.clashtimer.sync.SyncRunner
import com.kuswa.clashtimer.ui.Tab
import com.kuswa.clashtimer.ui.theme.ClashTimerTheme
import kotlinx.coroutines.runBlocking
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

/**
 * 1.2 redesign: every tab of the app composes and draws with a synced village (export_5 at T0 + 10 min).
 * The pictures go to `app/build/app-screens/<tab>.png` for a look; they are not compared (the app's
 * text has times in it), the test only checks that each tab draws something.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h1700dp-xhdpi")
class AppScreensTest {

    @Test fun `every tab draws`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val text = SampleExports.text("export_5.json")
        val t0 = (ExportParser.parse(text) as ParseResult.Success).export.timestamp
        runBlocking { SyncRunner.sync(context, text, "test") }
        val out = File("build/app-screens").apply { mkdirs() }

        for (tab in Tab.entries) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val activity = controller.get()
            activity.setContent { ClashTimerTheme { ClashApp(initialTab = tab, clock = { (t0 + 600) * 1000 }) } }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))

            val view = activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(out, "${tab.name.lowercase()}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

            val colours = HashSet<Int>()
            for (y in 0 until bitmap.height step 16) for (x in 0 until bitmap.width step 16) colours += bitmap.getPixel(x, y)
            assertTrue("$tab looks empty (${colours.size} colours)", colours.size > 50)
            controller.pause().stop().destroy()
        }
    }
}

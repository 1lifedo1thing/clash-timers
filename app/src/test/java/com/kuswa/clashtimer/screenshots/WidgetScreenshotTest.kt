package com.kuswa.clashtimer.screenshots

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.kuswa.clashtimer.core.SizeClass
import com.kuswa.clashtimer.core.TextSize
import com.kuswa.clashtimer.core.WidgetKind
import com.kuswa.clashtimer.core.WidgetLook
import com.kuswa.clashtimer.core.WidgetThemeMode
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * 1.2 part 6: every widget × every size class × text M and L × dark and light, drawn by the real
 * renderer (RemoteViews applied to real views) and compared with the goldens in
 * `app/src/test/screenshots/<kind>/<class>_<text>_<theme>.png`.
 *
 *   ./gradlew :app:testDebugUnitTest --tests '*WidgetScreenshotTest*' -Precord=true   (re-records the goldens
 *                                                                                     and the picker previews)
 *
 * Demo data: export_5.json (anonymized) ten minutes after its export, named "Chief", Pakistan time.
 * Ranked: the captured group (`fixtures/api`, other players anonymized) ten minutes after the refresh. No
 * tier icon is downloaded in tests, so the trophy drawable stands in for it.
 * War: the captured CWL (day 4 in war, five hours left, the owner's attack not used yet), refreshed ten minutes earlier.
 * The panel is drawn over a grey "wallpaper" so opacity and the transparent root show.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "xhdpi")
class WidgetScreenshotTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val dir = File(System.getProperty("screenshots.dir") ?: "src/test/screenshots")
    private val record = System.getProperty("screenshots.record") == "true"

    @Test fun timer() = check(WidgetKind.TIMER, SizeClass.entries)
    @Test fun builders() = check(WidgetKind.BUILDERS, SizeClass.entries)
    @Test fun labPets() = check(WidgetKind.LAB_PETS, SizeClass.entries)
    @Test fun nextBuilder() = check(WidgetKind.NEXT_BUILDER, listOf(SizeClass.TINY))
    @Test fun ranked() = check(WidgetKind.RANKED, SizeClass.entries)
    @Test fun war() = check(WidgetKind.WAR, SizeClass.entries)

    /**
     * The owner's phone (Tecno, 7 rows of about 87 dp, widgets 310 dp wide): War and Ranked in 2 rows
     * (about 160 dp) and the timer in 3 rows (about 246 dp) fit one screen together, each showing everything.
     */
    @Test fun ownerPhone() = checkSizes("phone", listOf(
        Triple(WidgetKind.WAR, 310f, 160f), Triple(WidgetKind.RANKED, 310f, 160f), Triple(WidgetKind.TIMER, 310f, 246f),
        // The whole screen: 4×7.
        Triple(WidgetKind.COMBINED, 310f, 590f), Triple(WidgetKind.TIMER, 310f, 590f),
    ))

    private fun checkSizes(folder: String, sizes: List<Triple<WidgetKind, Float, Float>>) {
        val failures = mutableListOf<String>()
        for ((kind, w, h) in sizes) for (text in listOf(TextSize.M, TextSize.L)) {
            val bmp = draw(kind, WidgetLook(textSize = text), w, h, wallpaper = true)
            val file = File(dir, "$folder/${kind.name.lowercase()}_${w.toInt()}x${h.toInt()}_$text.png")
            if (record) {
                file.parentFile!!.mkdirs()
                file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                continue
            }
            if (!file.isFile) { failures += "${file.name}: no golden (run with -Precord=true)"; continue }
            val diff = difference(bmp, BitmapFactory.decodeFile(file.path))
            if (diff > MAX_DIFF) failures += "${file.name}: ${"%.2f".format(diff * 100)} % of pixels differ"
        }
        assertTrue(failures.joinToString("; "), failures.isEmpty())
    }

    /** Picker previews (`res/drawable-nodpi/widget_preview_*.png`): dark, text M, at each entry's target size. */
    @Test fun pickerPreviews() {
        if (!record) return
        val res = File(dir, "../../main/res/drawable-nodpi").canonicalFile
        for ((kind, name) in listOf(
            WidgetKind.TIMER to "timer", WidgetKind.BUILDERS to "builders",
            WidgetKind.LAB_PETS to "labpets", WidgetKind.NEXT_BUILDER to "next", WidgetKind.RANKED to "ranked",
            WidgetKind.WAR to "war", WidgetKind.COMBINED to "combined",
        )) {
            val bmp = draw(kind, WidgetLook(), kind.defaultWidthDp, kind.defaultHeightDp, wallpaper = false)
            File(res, "widget_preview_$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun check(kind: WidgetKind, classes: List<SizeClass>) {
        val failures = mutableListOf<String>()
        for (size in classes) for (text in listOf(TextSize.M, TextSize.L)) for (theme in listOf(WidgetThemeMode.DARK, WidgetThemeMode.LIGHT)) {
            val (w, h) = if (kind == WidgetKind.NEXT_BUILDER) 80f to 80f else SIZES.getValue(size)
            val bmp = draw(kind, WidgetLook(theme = theme, textSize = text), w, h, wallpaper = true)
            val file = File(dir, "${kind.name.lowercase()}/${size.name.lowercase()}_${text}_${theme.name.lowercase()}.png")
            if (record) {
                file.parentFile!!.mkdirs()
                file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                continue
            }
            if (!file.isFile) { failures += "${file.name}: no golden (run with -Precord=true)"; continue }
            val golden = BitmapFactory.decodeFile(file.path)
            val diff = difference(bmp, golden)
            if (diff > MAX_DIFF) {
                val actual = File(dir, "../../../build/screenshots-actual/${file.parentFile!!.name}/${file.name}").canonicalFile
                actual.parentFile!!.mkdirs()
                actual.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                failures += "${kind.name} ${file.name}: ${"%.2f".format(diff * 100)} % of pixels differ (actual: $actual)"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun draw(kind: WidgetKind, look: WidgetLook, wDp: Float, hDp: Float, wallpaper: Boolean): Bitmap {
        val rv = WidgetFixtures.render(ctx, kind, look, wDp, hDp)
        val parent = FrameLayout(ctx)
        val v = rv.apply(ctx, parent)
        val d = ctx.resources.displayMetrics.density
        val w = (wDp * d).toInt()
        val h = (hDp * d).toInt()
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (wallpaper) canvas.drawColor(WALLPAPER)
        v.draw(canvas)
        return bmp
    }

    /** Share of pixels whose colour differs noticeably (anti-aliasing noise is ignored). */
    private fun difference(a: Bitmap, b: Bitmap): Double {
        if (a.width != b.width || a.height != b.height) return 1.0
        val pa = IntArray(a.width * a.height).also { a.getPixels(it, 0, a.width, 0, 0, a.width, a.height) }
        val pb = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        var bad = 0
        for (i in pa.indices) {
            val x = pa[i]; val y = pb[i]
            if (x == y) continue
            val dc = maxOf(
                abs((x ushr 24) - (y ushr 24)), abs((x shr 16 and 0xFF) - (y shr 16 and 0xFF)),
                abs((x shr 8 and 0xFF) - (y shr 8 and 0xFF)), abs((x and 0xFF) - (y and 0xFF)),
            )
            if (dc > CHANNEL_TOLERANCE) bad++
        }
        return bad.toDouble() / pa.size
    }

    companion object {
        /** A size in dp inside each class (portrait cells on a typical phone launcher). */
        val SIZES = mapOf(
            SizeClass.TINY to (150f to 70f),
            SizeClass.SMALL to (160f to 160f),
            SizeClass.WIDE to (300f to 120f),
            SizeClass.TALL to (160f to 300f),
            SizeClass.MEDIUM to (300f to 230f),
            SizeClass.FULL to (300f to 420f),
            SizeClass.LARGE to (420f to 560f),
        )
        private const val WALLPAPER = 0xFF56606E.toInt()
        private const val CHANNEL_TOLERANCE = 24
        private const val MAX_DIFF = 0.005
    }
}

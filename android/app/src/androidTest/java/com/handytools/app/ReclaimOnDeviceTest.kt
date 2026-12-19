package com.handytools.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.reclaim.Reclaim
import com.handytools.app.tools.reclaim.ReclaimScreen
import com.handytools.app.tools.shrink.ShrinkEngine
import com.handytools.app.ui.HandyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Part A bulk "Free up space" (ReclaimScreen), proven on a real emulator — not just that it opens, but that its OUTPUT
 * is right: the screen composes and shows its entry, and the real shrink-quality + reclaim accounting pipeline the
 * screen drives produces the correct "looks the same" verdict and GB-reclaimed total on-device. Made-up image only
 * (a drawn gradient), never anyone's own photo.
 */
@RunWith(AndroidJUnit4::class)
class ReclaimOnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("RECLAIM", "RECLAIM| $s")

    @Test fun reclaimScreenComposesAndShowsItsEntryOnDevice() {
        rule.setContent { HandyTheme { ReclaimScreen() } }
        rule.waitForIdle()
        // The one thing the person taps first must be there (proves the screen composed, no crash).
        rule.onNodeWithTag("reclaim-find").assertExists().assertIsDisplayed()
        log("screen composed; find button shown")
    }

    @Test fun reclaimPipelineProducesCorrectOutputOnDevice() {
        // A drawn picture with real content so JPEG at q85 genuinely compresses and PSNR is high but finite.
        val w = 900; val h = 1200
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            val g = Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), -0x10000, -0xffff01, Shader.TileMode.CLAMP) }
            drawRect(0f, 0f, w.toFloat(), h.toFloat(), g)
            val p = Paint().apply { color = -0x1000000; textSize = 48f }
            for (i in 0 until 18) drawText("Tenzy reclaim test line $i", 24f, 80f + i * 60f, p)
        }
        val dir = File(ctx.cacheDir, "reclaimtest").also { it.mkdirs() }
        val before = File(dir, "orig.jpg").also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 100, it) } }
        val after = File(dir, "small.jpg").also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
        val beforeBytes = before.length(); val afterBytes = after.length()
        val decoded = BitmapFactory.decodeFile(after.absolutePath)
        val db = ShrinkEngine.psnr(ShrinkEngine.gray(bmp, 640), ShrinkEngine.gray(decoded, 640))
        log("before=$beforeBytes after=$afterBytes psnr=${"%.1f".format(db)}")

        // Real device result: the smaller copy is smaller and clears the 38 dB "same picture" bar.
        assertTrue("q85 copy should be smaller than q100 original", afterBytes in 1 until beforeBytes)
        assertTrue("q85 copy should look the same (>= ${ShrinkEngine.SAME_PICTURE_DB} dB), got $db", db >= ShrinkEngine.SAME_PICTURE_DB)

        // The reclaim accounting the screen shows, over a good result + one that lost quality (must be dropped).
        val good = Reclaim.Outcome("orig", beforeBytes, afterBytes, db)
        val bad = Reclaim.Outcome("blurry", 10_000_000, 4_000_000, 22.0)
        val kept = Reclaim.kept(listOf(good, bad))
        assertEquals("only the sharp copy is kept", listOf("orig"), kept.map { it.id })
        assertFalse("a 22 dB copy is never counted as reclaimed space", bad.worthKeeping)
        val summary = Reclaim.summary(listOf(good, bad))
        assertEquals(1, summary.count)
        assertEquals("reclaimed equals the real byte delta", beforeBytes - afterBytes, summary.reclaimed)
        log("reclaimed=${Reclaim.human(summary.reclaimed)} kept=${summary.count}")

        // Biggest-N picks the true largest across photos+videos.
        val picked = Reclaim.biggest(
            listOf(Reclaim.Pick("p", 2_000_000, false)),
            listOf(Reclaim.Pick("v", 120_000_000, true)), 1
        )
        assertEquals(listOf("v"), picked.map { it.id })

        bmp.recycle(); decoded?.recycle()
        before.delete(); after.delete()
    }
}

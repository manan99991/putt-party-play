package com.handytools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.animate.AnimatePlan
import com.handytools.app.tools.animate.AnimateRender
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.sqrt

/**
 * Animate on a real Android device (6 Dec): every style draws real frames (not one flat colour) on the GPU, and the
 * 3D styles make whole videos. The videos and a few stills are kept in files/animate so a person can look at them —
 * made from drawn, numbered pictures, never real photos.
 */
@RunWith(AndroidJUnit4::class)
class AnimateOnDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val keep get() = File(ctx.filesDir, "animate").also { it.mkdirs() }

    private fun photos(n: Int): List<Bitmap> {
        val skies = listOf(Color.rgb(48, 176, 199) to Color.rgb(0, 122, 255), Color.rgb(255, 149, 0) to Color.rgb(255, 45, 85),
            Color.rgb(255, 204, 0) to Color.rgb(255, 59, 48), Color.rgb(0, 199, 190) to Color.rgb(52, 199, 89),
            Color.rgb(175, 82, 222) to Color.rgb(88, 86, 214), Color.rgb(50, 173, 230) to Color.rgb(48, 176, 199))
        return (0 until n).map { i ->
            val w = 900; val h = 1200
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
            val (a, z) = skies[i % skies.size]
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), a, z, Shader.TileMode.CLAMP) })
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = Color.argb(230, 255, 255, 255); c.drawCircle(w * 0.6f + 80, h * 0.12f + 80, 80f, p)
            p.color = Color.rgb(26, 89, 51); c.drawOval(-200f, h * 0.62f, w + 200f, h * 1.62f, p)
            p.color = Color.WHITE; p.textSize = 360f; p.typeface = Typeface.DEFAULT_BOLD
            c.drawText("${i + 1}", w * 0.12f, h * 0.3f + 300f, p)
            b
        }
    }

    private fun spread(b: Bitmap): Double {
        val s = Bitmap.createScaledBitmap(b, 32, 32, true)
        val v = IntArray(1024).also { s.getPixels(it, 0, 32, 0, 0, 32, 32) }.map { (Color.red(it) * 0.3 + Color.green(it) * 0.59 + Color.blue(it) * 0.11) }
        val m = v.average(); return sqrt(v.sumOf { (it - m) * (it - m) } / v.size)
    }

    private fun check(style: AnimatePlan.Style, count: Int, video: Boolean) {
        val s = AnimatePlan.Settings(style = style, format = AnimatePlan.format("portrait"), fadeIn = false)   // the opening fade from black is on purpose
        val imgs = photos(count)
        // A resting moment, then the middle of the first three changes — where the style actually shows.
        val tl = AnimatePlan.timeline(AnimatePlan.sequence(count, s).size, s)
        val mid = { k: Int -> ((k + 1) * tl.hold + (k + 0.5) * tl.trans) / tl.seconds }
        val fractions = (if (video) listOf(0.03, mid(0), mid(1), mid(2)) else listOf(0.03, mid(0))).map { it.coerceIn(0.0, 0.99) }
        for ((i, f) in fractions.withIndex()) {
            val still = AnimateRender.still(imgs, s, f, scale = 0.3f)
            assertNotNull("${style.id} drew no frame at $f", still)
            val sp = spread(still!!)
            assertTrue("${style.id} frame at $f is nearly one flat colour ($sp)", sp > 12)
            File(keep, "${style.id}-$i.jpg").outputStream().use { still.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        }
        if (!video) return
        val started = System.currentTimeMillis()
        val out = AnimateRender.render(imgs, s, File(ctx.cacheDir, "animate-test"), scale = 0.3f)
        assertNotNull("${style.id} made no video", out)
        val secs = MediaMetadataRetriever().run { setDataSource(out!!.absolutePath); val d = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong(); release(); d / 1000.0 }
        assertTrue("${style.id} video is too short ($secs s)", secs > 2)
        Log.i("ANIMATE", "ANIMATE|${style.id}|%.1f s of video in %.1f s".format(secs, (System.currentTimeMillis() - started) / 1000.0))
        out!!.copyTo(File(keep, "${style.id}.mp4"), overwrite = true)
    }

    @Test fun theCubeIsARealTurning3DBlock() = check(AnimatePlan.Style.CUBE, 6, true)
    @Test fun theFlipbookIsARealStackOfPagesTurning() = check(AnimatePlan.Style.FLIPBOOK, 8, true)
    @Test fun theCardFlipIsARealCardTurningOver() = check(AnimatePlan.Style.CARD_FLIP, 4, true)
    @Test fun theDoorsReallySwingOpen() = check(AnimatePlan.Style.DOORS, 4, true)
    @Test fun theCarouselIsARealRingOfPhotos() = check(AnimatePlan.Style.CAROUSEL, 6, true)
    @Test fun thePolaroidsDropOntoARealTable() = check(AnimatePlan.Style.POLAROID, 5, true)
    @Test fun thePageTurnIsARealAlbum() = check(AnimatePlan.Style.PAGE_TURN, 5, true)
    @Test fun theShatterBreaksIntoRealShards() = check(AnimatePlan.Style.SHATTER, 4, true)
    @Test fun theFilmStripIsARealCurvedStrip() = check(AnimatePlan.Style.FILM_STRIP, 5, true)
    @Test fun theFoldIsARealAccordion() = check(AnimatePlan.Style.FOLD, 4, true)
    @Test fun pixelateIsAWallOfTurningTiles() = check(AnimatePlan.Style.PIXELATE, 4, true)
    @Test fun theBlindsAreRealSlats() = check(AnimatePlan.Style.BLINDS, 4, true)
    @Test fun kenBurnsIsA3DPhoto() = check(AnimatePlan.Style.KEN_BURNS, 4, true)
    @Test fun crossfadeDissolvesThroughDepth() = check(AnimatePlan.Style.CROSSFADE, 4, true)
    @Test fun whooshFliesDownATunnel() = check(AnimatePlan.Style.WHOOSH, 4, true)
    @Test fun beatZoomPunchesThrough() = check(AnimatePlan.Style.ZOOM_PULSE, 4, true)
    @Test fun slidePushesCardsAcrossAStage() = check(AnimatePlan.Style.SLIDE, 4, true)
    @Test fun lightLeakBurnsAcross() = check(AnimatePlan.Style.LIGHT_LEAK, 4, true)
    @Test fun rippleIsRealWater() = check(AnimatePlan.Style.RIPPLE, 4, true)
    @Test fun swirlIsAVortex() = check(AnimatePlan.Style.SWIRL, 4, true)
    @Test fun irisOpensWithAGlowingRim() = check(AnimatePlan.Style.IRIS, 4, true)
    @Test fun heartOpensWithAGlowingRim() = check(AnimatePlan.Style.HEART, 4, true)
    @Test fun dustCrumblesIntoSpecks() = check(AnimatePlan.Style.DUST, 4, true)
    @Test fun glitchTearsIntoSlices() = check(AnimatePlan.Style.GLITCH, 4, true)
    @Test fun scannerIsARealFlatbed() = check(AnimatePlan.Style.COPY_MACHINE, 4, true)
    @Test fun everyOtherStyleDrawsRealFrames() {
        for (s in AnimatePlan.Style.entries.filter { !it.is3D }) check(s, 4, video = true)
    }
}

package com.handytools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.studio.Reels
import com.handytools.app.tools.studio.TimeMachine
import com.handytools.app.tools.studio.VideoEffects
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Time Machine made for real on an Android emulator (the iPhone's TimeMachineTests): each era is saved from a
 * 5-second clip and its frames are checked — the silent film is black and white, faster and opens on a title card,
 * the Wild West ends on its WANTED poster, the home movie has its rounded gate, the tape its date stamp, the news
 * its red banner and LIVE sign, the documentary its bars and the name on screen.
 */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TimeMachineOnDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** Sky on top, a muted red block and a green block in the middle, grass below — as a 5-second tall clip. */
    private fun clip(): Uri = runBlocking {
        val b = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint()
        c.drawColor(Color.rgb(90, 153, 230))
        p.color = Color.rgb(178, 77, 64); c.drawRect(40f, 440f, 340f, 840f, p)
        p.color = Color.rgb(77, 166, 77); c.drawRect(380f, 440f, 680f, 840f, p)
        p.color = Color.rgb(64, 128, 51); c.drawRect(0f, 880f, 720f, 1280f, p)
        val png = File(ctx.cacheDir, "tm-${System.nanoTime()}.png"); png.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val item = MediaItem.Builder().setUri(Uri.fromFile(png)).setImageDurationMs(5000).build()
        val edited = EditedMediaItem.Builder(item).setFrameRate(30)
            .setEffects(Effects(emptyList(), listOf(Presentation.createForWidthAndHeight(720, 1280, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)))).build()
        val out = File(ctx.cacheDir, "tm-clip-${System.nanoTime()}.mp4")
        val ok = Reels.export(ctx, Composition.Builder(listOf(EditedMediaItemSequence(listOf(edited)))).build(), out) { }
        assertTrue("the test clip wasn't made", ok && out.length() > 0)
        Uri.fromFile(out)
    }

    private fun make(src: Uri, era: String, text: String = ""): File =
        runBlocking { VideoEffects.make(ctx, src, VideoEffects.Recipe(era = era, eraText = text)) } ?: throw AssertionError("$era wasn't made")

    private fun seconds(f: File): Double = MediaMetadataRetriever().run {
        setDataSource(f.absolutePath); val d = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() / 1000.0; release(); d
    }

    private fun frame(f: File, t: Double): Bitmap = MediaMetadataRetriever().run {
        setDataSource(f.absolutePath)
        val b = getFrameAtTime((t * 1e6).toLong(), MediaMetadataRetriever.OPTION_CLOSEST)!!
        release(); b
    }

    /** Mean colour (0…255) in a box given as fractions, y down. */
    private fun mean(b: Bitmap, x0: Float, y0: Float, x1: Float, y1: Float): Triple<Double, Double, Double> {
        var r = 0.0; var g = 0.0; var bl = 0.0; var n = 0
        for (y in (y0 * b.height).toInt() until max((y0 * b.height).toInt() + 1, (y1 * b.height).toInt()) step 2)
            for (x in (x0 * b.width).toInt() until max((x0 * b.width).toInt() + 1, (x1 * b.width).toInt()) step 2) {
                val c = b.getPixel(x, y); r += Color.red(c); g += Color.green(c); bl += Color.blue(c); n++
            }
        return Triple(r / n, g / n, bl / n)
    }

    private fun count(b: Bitmap, x0: Float, y0: Float, x1: Float, y1: Float, keep: (Int) -> Boolean): Int {
        var n = 0
        for (y in (y0 * b.height).toInt() until (y1 * b.height).toInt()) for (x in (x0 * b.width).toInt() until (x1 * b.width).toInt()) if (keep(b.getPixel(x, y))) n++
        return n
    }
    private fun white(c: Int) = Color.red(c) > 210 && Color.green(c) > 210 && Color.blue(c) > 210

    @Test fun theSilentFilmIsBlackAndWhiteFasterAndOpensOnItsTitleCard() {
        val out = make(clip(), "silent", "The Great Escape")
        assertEquals("the silent film should play 1.35x as fast", 5 / 1.35, seconds(out), 0.35)
        val f = frame(out, 2.4)
        val red = mean(f, 0.1f, 0.4f, 0.4f, 0.6f)
        assertTrue("the red block isn't black and white: $red", kotlin.math.abs(red.first - red.third) < 30)
        val card = frame(out, 0.4)
        val corner = mean(card, 0f, 0f, 0.05f, 0.05f)
        assertTrue("no black title card at the start: $corner", corner.first + corner.second + corner.third < 120)
        assertTrue("no words on the title card", count(card, 0.1f, 0.35f, 0.9f, 0.65f, ::white) > 300)
    }

    @Test fun theWildWestEndsOnItsWantedPoster() {
        val out = make(clip(), "western", "Billy")
        assertEquals(5.0, seconds(out), 0.35)
        val f = frame(out, 1.5)
        val sky = mean(f, 0.3f, 0.1f, 0.7f, 0.3f)
        assertTrue("the sky isn't sepia: $sky", sky.first > sky.third + 30)
        val end = frame(out, 4.7)
        val paper = mean(end, 0.02f, 0.02f, 0.15f, 0.06f)
        assertTrue("it doesn't end on the poster's paper: $paper", paper.first > 90 && paper.first > paper.third + 40)
        assertTrue("no WANTED in dark ink across the top", count(end, 0.1f, 0.08f, 0.9f, 0.2f) { Color.red(it) < 90 } > 1500)
    }

    @Test fun homeMovieTapeNewsAndDocumentary() {
        val src = clip()
        val home = frame(make(src, "homemovie"), 2.5)
        val corner = mean(home, 0f, 0f, 0.02f, 0.012f)
        assertTrue("no rounded gate in the corner: $corner", corner.first + corner.second + corner.third < 40)

        val tape = make(src, "vhs")
        assertTrue("no PLAY at the start", count(frame(tape, 1.0), 0.04f, 0.05f, 0.6f, 0.15f, ::white) > 150)
        assertTrue("no date stamp bottom right", count(frame(tape, 4.5), 0.3f, 0.88f, 0.97f, 0.97f, ::white) > 150)

        val news = frame(make(src, "news", "Dad wins the bake-off"), 2.5)
        val strip = TimeMachine.tickerRect(news.width, news.height)
        val bannerY = (news.height - strip.bottom - min(news.width, news.height) * 0.05f) / news.height
        val banner = mean(news, 0.75f, bannerY - 0.005f, 0.9f, bannerY + 0.005f)
        assertTrue("no red banner: $banner", banner.first > 150 && banner.second < 70)
        val live = mean(news, 0.055f, 0.04f, 0.065f, 0.05f)
        assertTrue("no LIVE sign: $live", live.first > 150 && live.second < 80)
        val tickerY = (news.height - strip.centerY()) / news.height
        assertTrue("no words on the ticker", count(news, 0f, tickerY - 0.012f, 1f, tickerY + 0.012f, ::white) > 80)

        val doc = frame(make(src, "doc", "Manan, age 7"), 2.5)
        val top = mean(doc, 0f, 0f, 1f, 0.05f)
        assertTrue("no wide-screen bar on top: $top", top.first + top.second + top.third < 30)
        assertTrue("no name on screen", count(doc, 0.08f, 0.7f, 0.95f, 0.88f, ::white) > 200)
    }
}

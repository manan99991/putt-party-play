package com.handytools.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.handytools.app.tools.KeptPages
import com.handytools.app.tools.builder.OwnReminders
import com.handytools.app.tools.builder.RunHistory
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.tools.power.VideoMake
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** What the iPhone had and Android didn't, tapped through; every file that comes out is opened. */
@RunWith(AndroidJUnit4::class)
class GapsOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private lateinit var h: Hands
    @Before fun up() { h = Hands(); InstrumentationRegistry.getInstrumentation().runOnMainSync { for (r in listOf("video", "beatreel", "post", "fitit")) KeptPages.drop(KeptPages.of(h.ctx, r)) }; RunHistory.clear(h.ctx) }
    @After fun down() { h.close() }
    private fun ms(f: File) = MediaEngine.videoDurationMs(h.ctx, Uri.fromFile(f))
    private fun size(f: File) = MediaMetadataRetriever().run { setDataSource(f.path); val b = getFrameAtTime(500_000)!!; release(); b }
    private fun clip(secs: Int): File = runBlocking {
        val b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888); Canvas(b).apply { drawColor(Color.rgb(30, 80, 170)); drawCircle(640f, 360f, 250f, Paint().apply { color = Color.rgb(250, 200, 40) }) }
        val pic = File(h.room, "p.jpg").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) } }
        val item = androidx.media3.common.MediaItem.Builder().setUri(Uri.fromFile(pic)).setImageDurationMs(secs * 1000L).build()
        val e = androidx.media3.transformer.EditedMediaItem.Builder(item).setFrameRate(30).build()
        File(h.room, "wide.mp4").also { out -> assertTrue(com.handytools.app.tools.studio.Reels.export(h.ctx, androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(listOf(e)))).build(), out) { }) }
    }

    @Test fun aVideoTwiceAsFastByHand() {
        val f = clip(6); h.offer = listOf(f); h.open("video"); h.tap("Choose a video"); Thread.sleep(3000); h.tap("Speed"); h.tap("2×"); h.shot("video-speed"); h.tap("Change the speed")
        assertTrue(h.until(120, "Use this as the source")); h.shot("video-faster"); h.ui.pressBack(); Thread.sleep(2500)
        val out = RunHistory.files(h.ctx, RunHistory.all(h.ctx).first()).single(); assertTrue("${ms(out)} of ${ms(f)}", abs(ms(out) - ms(f) / 2) < 400)
    }
    /** The whole of a wide clip in a square and a tall shape: the library's own blur failed on some phones here. */
    @Test fun theWholeOfAWideClipInEveryShape() = runBlocking<Unit> {
        val f = clip(2); var told = 0f
        for ((w, t) in listOf(1 to 1, 4 to 5, 9 to 16)) {
            val out = VideoMake.reframe(h.ctx, Uri.fromFile(f), w, t, true) { told = it }!!; val b = size(out); assertEquals("$w:$t", VideoMake.size(w, t), b.width to b.height)
            assertTrue("the circle is whole in the middle", Color.red(b.getPixel(b.width / 2, b.height / 2)) > 200); val top = b.getPixel(b.width / 2, 12); assertTrue("no black bars", Color.blue(top) + Color.red(top) > 60)
        }
    }
    @Test fun aLimitOfYourOwnAndAGifFromTheMiddle() = runBlocking<Unit> {
        val f = clip(6); val out = VideoMake.shrink(h.ctx, Uri.fromFile(f), 150_000L) { }!!.file; assertTrue("${out.length()}", out.length() < f.length() && abs(ms(out) - ms(f)) < 400)
        val gif = MediaEngine.videoToGif(h.ctx, Uri.fromFile(f), 320, maxSpanMs = 2000, speed = 2.0, fromMs = 3000)!!; assertTrue(gif.first.length() > 1000)
    }
    @Test fun theVideoPageStops() {
        h.offer = listOf(clip(100)); h.open("video"); h.tap("Choose a video"); Thread.sleep(3000); h.tap("Speed"); h.tap("2×"); h.tap("Change the speed"); assertTrue(h.until(10, "Stop")); h.tap("Stop")      // every frame is made again; an MP4 to an MP4 was done before a finger got there
        assertTrue("ready for the next", h.until(10, "Change the speed")); Thread.sleep(3000); assertFalse(h.says("Use this as the source"))
    }
    @Test fun aReminderForEachPlannerItem() {
        for (r in OwnReminders.load(h.ctx)) OwnReminders.remove(h.ctx, r.id)
        h.offer = listOf(File(h.room, "board.jpg").also { f -> InstrumentationRegistry.getInstrumentation().context.assets.open("tools-a/board.jpg").use { i -> f.outputStream().use { i.copyTo(it) } } })
        h.open("planner"); h.tap("Read a photo||Another photo"); assertTrue(h.until(60, "Pick up Leo")); h.tap("Add to my planner"); Thread.sleep(1500)
        h.tap("This week"); h.tap("Remind me of each one"); h.ui.wait(Until.findObject(By.text("Allow")), 3000)?.click(); Thread.sleep(1000); h.shot("planner-reminders")
        val n = OwnReminders.load(h.ctx).size; assertTrue("some were set: $n", n > 0); assertTrue(OwnReminders.load(h.ctx).all { it.once && it.onceAtMs!! > System.currentTimeMillis() && it.route == "planner" })
        h.tap("Remind me of each one"); Thread.sleep(800); assertEquals("not twice", n, OwnReminders.load(h.ctx).size)
    }
    @Test fun theMorningNoteCanBeTestedBeforeItIsOn() { h.open("brief"); assertTrue(h.until(10, "Every morning at")); assertTrue(h.find("Test run") != null); h.shot("brief-off") }
    @Test fun oneToolMakesCodes() { h.open("share"); assertFalse(h.says("Make QR")); h.tap("Wi-Fi"); Thread.sleep(1500); h.tap("Share this Wi-Fi as QR"); assertTrue("on QR & Wi-Fi, ready", h.until(10, "Network name")); h.shot("wifi-code") }
    @Test fun aVideoComesFirstOnSocialVideo() { h.open("post"); assertTrue(h.until(15, "Choose a video")); h.shot("post-start"); val pick = h.ui.findObject(By.text("Choose a video")); assertTrue("in sight at once", pick != null && pick.visibleBounds.bottom < h.ui.displayHeight * 0.9) }
    @Test fun theBillsAnswerComesFirst() {
        h.offer = listOf(File(h.room, "bill.jpg").also { f -> InstrumentationRegistry.getInstrumentation().context.assets.open("tools-a/bill.jpg").use { i -> f.outputStream().use { i.copyTo(it) } } })
        h.open("sorted"); h.tap("Photo"); assertTrue(h.until(60, "Check it and fix anything")); h.shot("sorted-answer"); assertTrue("the words are folded away", h.says("Text that was read")); assertTrue(h.says("142.67"))
    }
}

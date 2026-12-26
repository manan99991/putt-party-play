package com.handytools.app

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.handytools.app.tools.postit.PostIt
import com.handytools.app.tools.postit.TallVideo
import com.handytools.app.tools.studio.Reels
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Social Video with a clip picked from the gallery (an address, not a file), tall and wide: what comes out plays and is the right shape. */
@RunWith(AndroidJUnit4::class)
class SocialVideoOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private lateinit var h: Hands
    @Before fun up() { h = Hands(); h.ctx.getSharedPreferences("post", 0).edit().clear().apply() }
    @After fun down() { h.close() }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun clip(w: Int, hh: Int): File = runBlocking {
        val b = android.graphics.Bitmap.createBitmap(w, hh, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); c.drawColor(0xFF2255AA.toInt())
        c.drawCircle(w / 2f, hh / 2f, minOf(w, hh) / 3f, android.graphics.Paint().apply { color = 0xFFFFCC00.toInt() })
        val pic = File(h.room, "p.jpg").also { f -> f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) } }
        val item = androidx.media3.common.MediaItem.Builder().setUri(Uri.fromFile(pic)).setImageDurationMs(2000).build()
        val edited = androidx.media3.transformer.EditedMediaItem.Builder(item).setFrameRate(30).setEffects(androidx.media3.transformer.Effects(emptyList(), listOf(
            androidx.media3.effect.Presentation.createForWidthAndHeight(w, hh, androidx.media3.effect.Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)))).build()
        File(h.room, "clip-$w.mp4").also { out -> assertTrue("a test clip", Reels.export(h.ctx, androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(listOf(edited)))).build(), out) { }) }
    }
    private fun picked(f: File) = FileProvider.getUriForFile(h.ctx, h.ctx.packageName + ".fileprovider", f)
    private fun playable(f: File): Pair<Int, Int> {
        val x = PostIt.facts(h.ctx, Uri.fromFile(f)); assertTrue("it can be opened", x != null && x.seconds > 0.5)
        MediaMetadataRetriever().run { setDataSource(f.path); assertTrue("it has a picture", getFrameAtTime(400_000) != null) }
        return x!!.width to x.height
    }

    @Test fun aTallClipThatNeedsNothingIsARealFile() = runBlocking<Unit> {
        val parts = PostIt.prepare(h.ctx, picked(clip(720, 1280)), PostIt.platform("tiktok")!!)
        val (w, t) = playable(parts.single()); assertTrue("tall: $w x $t", t > w)
    }
    @Test fun aWideClipBecomesFullSizeAndTall() = runBlocking<Unit> {
        val from = clip(1280, 720); val (w0, h0) = playable(from); assertTrue("the test's clip is wide: $w0 x $h0", w0 > h0)
        assertEquals(TallVideo.W to TallVideo.H, playable(PostIt.prepare(h.ctx, picked(from), PostIt.platform("tiktok")!!).single()))
    }
    /** The ready-made jobs and the Video tool's shapes, on a wide clip: the whole picture kept over a blurred copy of itself. */
    @Test fun aWideClipTakesEveryShape() = runBlocking<Unit> {
        val wide = Uri.fromFile(clip(1920, 1080)); val v = com.handytools.app.tools.builder.VideoSteps; val wrong = ArrayList<String>()
        for ((w, t) in listOf(9 to 16, 4 to 5, 1 to 1, 16 to 9)) for (whole in listOf(true, false)) {
            val f = v.reframe(h.ctx, wide, w, t, fit = whole); val got = f?.let { playable(it) }
            if (got == null || kotlin.math.abs(got.first.toFloat() / got.second - w.toFloat() / t) > 0.02f) wrong += "$w:$t whole=$whole gave $got"
        }
        for (blurred in listOf(true, false)) { val got = v.vertical(h.ctx, wide, blurred)?.let { playable(it) }; if (got == null || got.first >= got.second) wrong += "vertical blurred=$blurred gave $got" }
        val story = com.handytools.app.tools.builder.ChainTemplates.all.first { it.id == "video-story" }
        val r = com.handytools.app.tools.builder.ChainRunner.run(story, com.handytools.app.tools.builder.Payload.Clip(wide))
        val got = ((r as? com.handytools.app.tools.builder.Outcome.Done)?.value as? com.handytools.app.tools.builder.Payload.Clip)?.let { playable(File(it.uri.path!!)) }
        if (got == null || got.first >= got.second) wrong += "the ready-made story job gave $got ($r)"
        android.util.Log.i("NEWWORK", "NEWWORK|wide clip wrong: $wrong"); assertEquals(emptyList<String>(), wrong)
    }
    @Test fun theWholeWayByHand() {
        h.offer = listOf(clip(720, 1280)); h.open("post"); h.tap("Choose a video"); assertTrue("ready", h.until(120, "Ready for")); Thread.sleep(2500)
        assertTrue("it plays", !h.says("Can't play")); h.shot("post-ready")
        h.tap("Share another way"); Thread.sleep(2500); playable(h.got.single())
    }
}

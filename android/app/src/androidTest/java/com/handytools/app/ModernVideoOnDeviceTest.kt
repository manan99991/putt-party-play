package com.handytools.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaPlayer
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.handytools.app.tools.power.LegacyVideo
import com.handytools.app.tools.studio.Reels
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 19 Dec: a standard, system-decodable video (mp4/mov/webm) must PLAY IN-APP in the File Viewer — on a SurfaceView, the
 * platform player prepared off the main thread — never a still-frame-plus-"open in another app" hand-off, and never a
 * freeze (the owner hit exactly that: Open offered another app and the app froze on a plain MP4). The modern player's
 * surface carries a spoken state label ("Playing video" / "Video paused"), since a bare SurfaceView isn't in the a11y
 * tree; the test reads that label to prove it reached Playing. Made-up clip only (a gradient still turned into a 3 s
 * H.264 MP4 by the app's own encoder), never anyone's own video.
 */
@RunWith(AndroidJUnit4::class)
class ModernVideoOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val device: UiDevice = UiDevice.getInstance(inst)

    @After fun home() { device.pressHome() }

    private fun log(s: String) = android.util.Log.i("MODERNVID", "MODERNVID| $s")

    private fun content(f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)

    private fun launch(i: Intent) {
        i.setPackage(ctx.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(i)
    }

    private fun find(text: String, ms: Long = 20_000) = device.wait(Until.findObject(By.text(text)), ms)

    private fun clickStable(text: String, tries: Int = 4) {
        for (i in 0 until tries) {
            val o = device.wait(Until.findObject(By.text(text)), 20_000) ?: continue
            try { o.click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { device.waitForIdle(500) }
        }
        throw AssertionError("couldn't tap \"$text\" (stale every try)")
    }

    /** A gradient still, which the app's own encoder turns into an ordinary 3 s H.264 MP4 the phone can decode. */
    private fun makeStandardMp4(): File {
        val b = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 720f, 1280f, intArrayOf(0xFF1E3A8A.toInt(), 0xFFF59E0B.toInt(), 0xFF10B981.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 720f, 1280f, p)
        val png = File(ctx.cacheDir, "modernvid-still-${System.nanoTime()}.png")
        png.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val mp4 = runBlocking { Reels.photoClip(ctx, Uri.fromFile(png)) } ?: throw AssertionError("couldn't encode a test MP4")
        // Standard, decodable MP4 that lasts a few seconds (so the modern path applies, not the legacy converter).
        val mp = MediaPlayer(); mp.setDataSource(mp4.path); mp.prepare()
        val dur = mp.duration; mp.release()
        assertTrue("the test MP4 isn't a normal, decodable video (duration $dur ms)", dur > 1_000)
        assertTrue("a standard MP4 shouldn't need the legacy converter", !LegacyVideo.needsConvert(ctx, Uri.fromFile(mp4), mp4.name))
        return mp4
    }

    @Test fun aStandardMp4PlaysInAppAndReachesPlayingWithoutOpeningAnotherApp() {
        val mp4 = makeStandardMp4()
        launch(Intent(Intent.ACTION_VIEW).setDataAndType(content(mp4), "video/mp4"))
        val open = find("Open", 30_000)
        assertNotNull("no file page (no Open row) for a standard MP4", open)
        clickStable("Open")
        // The in-app player comes up and reaches Playing — on a SurfaceView, prepared off the main thread, NOT handed to
        // another app and NOT a frozen still. (The surface carries a spoken "Playing video" label for the a11y tree.)
        val playing = device.wait(Until.findObject(By.descContains("Playing video")), 25_000)
        assertNotNull("a standard MP4 didn't play in-app (the player never reached Playing)", playing)
        // Never the old dead-ends: no "can't play" card, and the default action was NOT an external-app hand-off.
        assertNull("a 'can't play' card showed for a standard MP4", device.findObject(By.textContains("can't play this kind of video yet")))
        assertNull("the File Viewer offered an external 'Play video' as the default for a standard MP4",
            device.findObject(By.text("Play video")))
        log("standard MP4: played in-app (reached Playing), no external hand-off, no can't-play card")
    }
}

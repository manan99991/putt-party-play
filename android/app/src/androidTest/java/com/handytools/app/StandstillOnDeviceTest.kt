package com.handytools.app

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * A film or recording that can't be got through is given up, on every page that works through one: it's named, the original is as it was, and the
 * page can be used again. A job that is slow but moves is never cut off. The three minutes are thirty seconds here, so that all pages fit in one run.
 */
@RunWith(AndroidJUnit4::class)
class StandstillOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands; private val added = ArrayList<Uri>()
    @Before fun up() { h = Hands(); com.handytools.app.tools.pdf.PdfCore.init(h.ctx); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() } }
    @After fun down() { com.handytools.app.tools.StillMoving.LIMIT = 180_000L; sh("settings put system font_scale 1.0"); added.forEach { runCatching { h.ctx.contentResolver.delete(it, null, null) } }; h.close() }
    private fun sh(c: String) { android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).use { it.readBytes() } }
    private fun asset(n: String, to: String = n) = File(h.room, to).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    /** A photo whose file stops soon after its start, as a broken download leaves it. */
    private fun damaged() = File(h.room, "broken.jpg").also { f -> val b = asset("person.jpg").readBytes(); f.writeBytes(b.copyOf(minOf(3000, b.size / 20))) }
    private fun ocr(): String { Thread.sleep(900); val b = inst.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); return runBlocking { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(b, 0)).await().text } }
    private fun fresh(route: String) { inst.runOnMainSync { com.handytools.app.tools.KeptPages.drop(com.handytools.app.tools.KeptPages.of(h.ctx, route)) } }
    /** Seen without moving the page, and above the bottom edge. */
    private fun inSight(t: String): Boolean = h.ui.findObjects(By.textContains(t)).any { it.visibleBounds.height() > 8 && it.visibleBounds.bottom < h.ui.displayHeight * 0.94 }
    private fun log(s: String) { android.util.Log.i("NEWWORK", "NEWWORK| $s") }

    /** Its beginning and end are whole, and most of its middle is nothing. */
    private fun holes(from: String, to: String) = File(h.room, to).also { f -> val b = asset(from).readBytes(); for (i in b.size / 6 until b.size * 5 / 6) b[i] = 0; f.writeBytes(b) }
    private fun sum(f: File) = java.security.MessageDigest.getInstance("SHA-256").digest(f.readBytes()).toList()
    @Test fun everyPageGivesUpAndNamesTheFile() {
        com.handytools.app.tools.StillMoving.LIMIT = 30_000L; val out = ArrayList<String>(); val seen = ArrayList<String>()
        fun page(name: String, go: () -> Unit) {
            val bad = holes("located.mp4", "holes.mp4"); val was = sum(bad); com.handytools.app.tools.Trouble.over(); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() }; h.offer = listOf(bad); fresh(name)
            try { go(); val began = System.currentTimeMillis(); val end = began + 240_000; var said = ""
                while (System.currentTimeMillis() < end) { said = h.ui.findObjects(By.textContains("damaged")).firstOrNull()?.let { runCatching { it.text }.getOrNull() }.orEmpty(); if (said.isNotEmpty() || h.ui.findObjects(By.textContains("Saved")).isNotEmpty()) break; if (System.currentTimeMillis() - began > 45_000 && h.ui.findObjects(By.text("Stop")).isEmpty() && h.find("damaged") != null) continue; Thread.sleep(700) }
                h.shot("still-$name"); val took = (System.currentTimeMillis() - began) / 1000; seen += "$name: ${took}s '$said'"
                if (said.isEmpty()) out += "$name: nothing said in $took s" else if (!said.contains("holes.mp4") || !said.contains("hasn't been changed")) out += "$name: '$said'"
                if (sum(bad) != was) out += "$name: the original changed"
                if (h.ui.findObjects(By.text("Stop")).isNotEmpty()) out += "$name: still at work"
            } catch (e: Throwable) { h.shot("still-broke-$name"); out += "$name: ${e.message}" }
        }
        page("post") { h.ctx.getSharedPreferences("post", 0).edit().clear().commit(); h.open("post"); h.tap("Choose a video") }
        page("video") { h.open("video"); h.tap("Choose a video"); Thread.sleep(4000); h.tap("Speed"); h.tap("2×"); h.tap("Change the speed") }
        page("scrubber") { h.open("scrubber"); h.tap("Video"); Thread.sleep(3000); h.tap("Scrub video") }
        page("fitit") { h.open("fitit"); h.tap("From Photos"); Thread.sleep(4000); h.tap("KB"); h.type(0, "60"); h.shot("still-fit-limit"); h.tap("Fit under 60 KB||Fit under") }
        page("converter") { h.open("converter"); h.tap("Choose several photos or videos"); Thread.sleep(4000); h.tap("Convert") }
        page("videofx") { h.open("videofx"); h.tap("Choose a video or photo"); Thread.sleep(5000); h.shot("still-fx"); h.tap("Golden hour||Golden||Neon"); h.tap("Save the video||Make the video||Save") }
        page("funny") { h.open("funny"); h.tap("Choose a video"); Thread.sleep(8000); h.tap("Make it") }
        page("beatreel") { h.offer = listOf(File(h.room, "holes.mp4")); h.open("beatreel"); h.tap("Choose"); Thread.sleep(7000); h.tap("15 s"); h.tap("Make my reel") }
        seen.forEach(::log); assertEquals(emptyList<String>(), out)
    }
    /** The engines behind the ready-made jobs, Shrink Videos, Free up space and the autoruns. */
    @Test fun everyEngineGivesUp() = runBlocking<Unit> {
        com.handytools.app.tools.StillMoving.LIMIT = 20_000L; val bad = holes("located.mp4", "holes.mp4"); val u = Uri.fromFile(bad); val was = sum(bad); val out = ArrayList<String>()
        suspend fun one(name: String, go: suspend () -> Any?) { com.handytools.app.tools.Trouble.over(); val t = System.currentTimeMillis(); val made = kotlinx.coroutines.withTimeoutOrNull(300_000) { runCatching { go() }.getOrNull() ?: "nothing" }; val s = (System.currentTimeMillis() - t) / 1000
            log("$name: ${s}s ${if (made == null) "NEVER ENDED" else made} ${com.handytools.app.tools.Trouble.take()}"); if (made == null) out += "$name never ended" }
        one("mp4") { com.handytools.app.tools.builder.VideoSteps.toMp4(h.ctx, u) }; one("mute") { com.handytools.app.tools.builder.VideoSteps.mute(h.ctx, u) }; one("shrink") { com.handytools.app.tools.builder.VideoSteps.shrink(h.ctx, u, 60_000L) }
        assertTrue("the hollow one is told from the good one", com.handytools.app.tools.Trouble.broken(h.ctx, u) && !com.handytools.app.tools.Trouble.broken(h.ctx, Uri.fromFile(asset("located.mp4", "good2.mp4"))) && !com.handytools.app.tools.Trouble.broken(h.ctx, Uri.fromFile(asset("long.mp4"))))
        one("join") { com.handytools.app.tools.builder.VideoSteps.join(h.ctx, listOf(u, Uri.fromFile(asset("located.mp4", "good.mp4")))) }; one("heavy") { com.handytools.app.tools.autoruns.HeavyVideos.encode(h.ctx, u, 200_000, "video/avc") }
        one("tall") { com.handytools.app.tools.postit.TallVideo.make(h.ctx, u) }; one("gif") { com.handytools.app.tools.Trouble.watch(h.ctx, listOf(u)) { com.handytools.app.tools.power.MediaEngine.videoToGif(h.ctx, u, 320, step = it) } }
        // A recording with nothing in its middle.
        val tone = File(h.room, "tone.wav").also { f -> val n = 44100 * 6; val b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(44100).putInt(88200).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2); for (i in 0 until n) b.putShort((8000 * Math.sin(i * 0.06)).toInt().toShort()); f.writeBytes(b.array()) }
        val m4a = File(h.room, "tone.m4a"); val e = androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(tone))).build()
        assertTrue(com.handytools.app.tools.studio.Reels.export(h.ctx, androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(listOf(e)))).build(), m4a) { })
        val hurt = File(h.room, "hurt.m4a").also { f -> val b = m4a.readBytes(); for (i in b.size / 6 until b.size * 5 / 6) b[i] = 0; f.writeBytes(b) }; val had = sum(hurt)
        one("sound") { com.handytools.app.tools.audio.AudioCore.monoAt(h.ctx, com.handytools.app.tools.audio.AudioCore.Piece(Uri.fromFile(hurt)), 16000, 60.0)?.size }; one("beat") { com.handytools.app.tools.animate.BeatSync.decodeMonoPcm(h.ctx, Uri.fromFile(hurt), 16000, 60)?.first?.size }
        assertEquals("the recording is as it was", had, sum(hurt)); assertEquals("the film is as it was", was, sum(bad)); assertEquals(emptyList<String>(), out)
    }
    /** Ninety seconds of film take far longer than the limit set here, and go on to the end. */
    @Test fun aLongSlowJobIsNeverCutOff() = runBlocking<Unit> {
        com.handytools.app.tools.StillMoving.LIMIT = 12_000L; val f = asset("long.mp4"); val t = System.currentTimeMillis(); var last = 0f
        val out = com.handytools.app.tools.power.VideoMake.speed(h.ctx, Uri.fromFile(f), 0.5) { last = it }; val took = System.currentTimeMillis() - t; log("a long job took ${took / 1000} s with a limit of 12 s")
        assertTrue("finished ($last)", out != null && out.length() > 100_000); assertTrue("it was a long one: $took", took > 36_000)
    }
}

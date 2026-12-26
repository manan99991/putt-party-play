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
        page("video") { h.open("video"); h.tap("Choose a video"); Thread.sleep(4000); h.tap("Speed"); h.tap("10×"); h.tap("Change speed") }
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
        com.handytools.app.tools.StillMoving.LIMIT = 30_000L; val f = asset("film10.mp4"); val t = System.currentTimeMillis(); var last = 0f
        val out = com.handytools.app.tools.power.VideoMake.reframe(h.ctx, Uri.fromFile(f), 1, 1, true) { last = it }; val took = System.currentTimeMillis() - t; log("a long job took ${took / 1000} s with a limit of 30 s")
        assertTrue("finished ($last)", out != null && out.length() > 100_000); assertTrue("it was a long one: $took", took > 60_000)
    }
    /** How long each sign of life stands still, for films of several lengths: the number shown, the file's size, and the pictures written. */
    @Test fun howLongTheEndingStandsStill() = runBlocking<Unit> {
        val b = androidx.media3.transformer.ProgressHolder()
        for ((name, rate) in listOf("long.mp4" to 0.5f, "film30.mp4" to 1f)) {
            val f = asset(name); val out = File(h.room, "end.mp4"); out.delete(); val done = java.util.concurrent.CountDownLatch(1); var bad: String? = null; var t: androidx.media3.transformer.Transformer? = null; val began = System.currentTimeMillis(); val w0 = com.handytools.app.tools.power.VideoJob.written.get()
            inst.runOnMainSync { t = com.handytools.app.tools.power.VideoJob.builder(h.ctx).setVideoMimeType("video/avc").addListener(object : androidx.media3.transformer.Transformer.Listener {
                override fun onCompleted(c: androidx.media3.transformer.Composition, r: androidx.media3.transformer.ExportResult) { done.countDown() }
                override fun onError(c: androidx.media3.transformer.Composition, r: androidx.media3.transformer.ExportResult, e: androidx.media3.transformer.ExportException) { bad = e.message; done.countDown() } }).build()
                val fx: List<androidx.media3.common.Effect> = if (rate == 1f) listOf(androidx.media3.effect.Presentation.createForHeight(178)) else listOf(androidx.media3.effect.SpeedChangeEffect(rate))
                t!!.start(androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(f))).setRemoveAudio(rate != 1f).setEffects(androidx.media3.transformer.Effects(emptyList(), fx)).build(), out.path) }
            val last = arrayOf<Any?>(null, null, null); val at = LongArray(3) { began }; val worst = LongArray(3); var to99 = 0L; var lastWrite = began
            while (!done.await(250, java.util.concurrent.TimeUnit.MILLISECONDS)) { val now = System.currentTimeMillis(); if (now - began > 1_500_000) { bad = "over 25 minutes"; inst.runOnMainSync { t!!.cancel() }; break }
                var p = 0; inst.runOnMainSync { t!!.getProgress(b); p = b.progress }; val marks = arrayOf<Any?>(p, out.length(), com.handytools.app.tools.power.VideoJob.written.get()); if (p >= 99 && to99 == 0L) to99 = now
                for (i in 0..2) { if (marks[i] != last[i]) { last[i] = marks[i]; at[i] = now; if (i == 2) lastWrite = now } else worst[i] = maxOf(worst[i], now - at[i]) } }
            val end = System.currentTimeMillis(); log("ENDING $name x$rate: whole ${(end - began) / 1000}s, at 99 for ${if (to99 == 0L) 0 else (end - to99) / 1000}s; longest standstill: number ${worst[0] / 1000}s, size ${worst[1] / 1000}s, pictures ${worst[2] / 1000}s; after the last picture ${(end - lastWrite) / 1000}s; ${com.handytools.app.tools.power.VideoJob.written.get() - w0} written, ${out.length()} bytes ${bad ?: "ok"}")
        }
    }
    /** Damaged at its start, in its middle or near its end: every one of them ends, and a good film of the same length comes out whole. */
    @Test fun damagedAnywhereItEnds() = runBlocking<Unit> {
        com.handytools.app.tools.StillMoving.LIMIT = 40_000L; val wrong = ArrayList<String>(); val b = asset("long.mp4").readBytes(); val from = 26_300; val all = b.size - from
        for ((where, part) in listOf("start" to (0.0 to 0.15), "middle" to (0.45 to 0.65), "end" to (0.85 to 0.99), "none" to (0.0 to 0.0))) {
            val f = File(h.room, "film-$where.mp4"); val x = b.copyOf(); for (i in from + (all * part.first).toInt() until from + (all * part.second).toInt()) x[i] = 0; f.writeBytes(x); val was = sum(f); com.handytools.app.tools.Trouble.over(); var last = 0f; val t = System.currentTimeMillis(); var ended = false
            val out = kotlinx.coroutines.withTimeoutOrNull(900_000) { com.handytools.app.tools.power.VideoMake.mp4(h.ctx, Uri.fromFile(f)) { last = it }.also { ended = true } }; val said = com.handytools.app.tools.Trouble.take()
            log("damaged at $where: ${(System.currentTimeMillis() - t) / 1000}s, got to ${(last * 100).toInt()}%, ${if (!ended) "NEVER ENDED" else if (out != null) "made ${out.length()} bytes" else "given up"}: $said")
            if (!ended) wrong += "$where never ended"; if (where == "none" && (out == null || said != null)) wrong += "the good film was cut off"; if (ended && out == null && said?.contains("film-$where.mp4") != true) wrong += "$where: not named ($said)"; if (sum(f) != was) wrong += "$where: the original changed"
        }
        assertEquals(emptyList<String>(), wrong)
    }
    /** While it stands still, with the real ten minutes ahead, Stop is there and the page can be used again at once. */
    @Test fun stopWorksWhileItStandsStill() {
        val out = ArrayList<String>(); val ok = ArrayList<String>()
        fun page(name: String, ready: String, go: () -> Unit) { inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() }; h.offer = listOf(holes("located.mp4", "holes.mp4")); fresh(name)
            try { go(); Thread.sleep(9000); if (h.find("Stop") == null) { h.shot("nostop-$name"); out += "$name: no Stop"; return }; h.tap("Stop"); Thread.sleep(3000); h.shot("stopped-$name"); if (h.ui.findObjects(By.text("Stop")).isNotEmpty()) out += "$name: still at work"; if (ready.split("||").none { h.find(it) != null }) out += "$name: '$ready' isn't back" else ok += name } catch (e: Throwable) { h.shot("stop-broke-$name"); out += "$name: ${e.message}" } }
        page("post", "Choose a video") { h.ctx.getSharedPreferences("post", 0).edit().clear().commit(); h.open("post"); h.tap("Choose a video") }
        // A damaged film is told at once on this page now, so there is nothing to stop: a good one that takes minutes is stopped instead.
        page("video", "Change speed") { h.offer = listOf(asset("film10.mp4")); h.open("video"); h.tap("Choose a video"); Thread.sleep(4000); h.tap("Speed"); h.tap("10×"); h.tap("Change speed") }
        page("scrubber", "Scrub video") { h.open("scrubber"); h.tap("Video"); Thread.sleep(3000); h.tap("Scrub video") }
        page("fitit", "Fit under") { h.open("fitit"); h.tap("From Photos"); Thread.sleep(4000); h.tap("KB"); h.type(0, "60"); h.tap("Fit under 60 KB||Fit under") }
        page("converter", "Convert") { h.open("converter"); h.tap("Choose several photos or videos"); Thread.sleep(4000); h.tap("Convert") }
        page("media", "Shrink") { h.open("media"); h.tap("Video"); Thread.sleep(4000); h.tap("Convert"); h.tap("MOV → MP4"); Thread.sleep(700); h.ui.findObjects(By.text("Convert")).maxBy { it.visibleBounds.top }.click() }
        page("videofx", "Save the video") { h.open("videofx"); h.tap("Choose a video or photo"); Thread.sleep(5000); h.tap("Golden hour"); h.tap("Save the video") }
        page("funny", "Make it") { h.open("funny"); h.tap("Choose a video"); Thread.sleep(8000); h.tap("Make it") }
        page("beatreel", "Make my reel") { h.open("beatreel"); h.tap("Choose"); Thread.sleep(7000); h.tap("15 s"); h.tap("Make my reel") }
        page("trailer", "Make my trailer") { h.open("trailer"); h.tap("Choose"); Thread.sleep(7000); h.tap("Make my trailer") }
        log("Stop works on: $ok"); assertEquals(emptyList<String>(), out)
    }
}

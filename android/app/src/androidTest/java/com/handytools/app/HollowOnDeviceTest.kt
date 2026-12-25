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

/** A recording or a GIF made past a damaged stretch says so, with what is missing; one made from a whole file says nothing (24 Dec). */
@RunWith(AndroidJUnit4::class)
class HollowOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    private fun sh(c: String) { android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).use { it.readBytes() } }
    private fun asset(n: String, to: String = n) = File(h.room, to).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun fresh(route: String) { inst.runOnMainSync { com.handytools.app.tools.KeptPages.drop(com.handytools.app.tools.KeptPages.of(h.ctx, route)) } }
    private fun log(s: String) { android.util.Log.i("NEWWORK", "NEWWORK| $s") }
    private fun open(route: String, tap: String, vararg f: File) { fresh(route); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() }; h.offer = f.toList(); h.open(route); h.tap(tap) }
    private fun sound(): File = File(h.room, "tone.wav").also { f -> val n = 44100 * 2; val b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(44100).putInt(88200).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2); for (i in 0 until n) b.putShort((8000 * Math.sin(i * 0.06)).toInt().toShort()); f.writeBytes(b.array()) }
    private fun m4a(): File = kotlinx.coroutines.runBlocking { File(h.room, "tone.m4a").also { o -> val e = androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(sound()))).build(); assertTrue(com.handytools.app.tools.studio.Reels.export(h.ctx, androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(listOf(e)))).build(), o) { }) } }
    @Before fun up() { androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 500; h = Hands(); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() } }
    @After fun down() { h.close() }
    /** Its beginning and end are whole, and most of its middle is nothing. */
    private fun hurt(f: File, to: String) = File(h.room, to).also { o -> val b = f.readBytes(); for (i in b.size / 6 until b.size * 5 / 6) b[i] = 0; o.writeBytes(b) }
    /** Six seconds of tone as an M4A, and a copy with nothing in its middle. */
    private fun tone(): File { val a = m4a(); val b = File(h.room, "tone6.m4a"); kotlinx.coroutines.runBlocking { com.handytools.app.tools.audio.AudioCore.render(h.ctx, List(3) { com.handytools.app.tools.audio.AudioCore.Piece(Uri.fromFile(a)) }, b, com.handytools.app.tools.audio.AudioMath.Format.M4A) }; return b }
    /** Five seconds of an MP3 with silence in it: whole frames, whose insides are zeros. */
    private fun mp3(hole: Boolean) = File(h.room, if (hole) "hurt.mp3" else "quiet.mp3").also { f -> val one = ByteArray(417); one[0] = -1; one[1] = 0xFB.toByte(); one[2] = 0x90.toByte(); val all = ByteArray(417 * 200) { one[it % 417] }; if (hole) for (i in 417 * 80 until 417 * 140) all[i] = 0; f.writeBytes(all) }
    private fun gaps(f: File, sound: Boolean, from: Long = 0, to: Long = 0) = com.handytools.app.tools.Hollow.missing(h.ctx, Uri.fromFile(f), sound, from, to)
    private val say = "Part of this file was damaged. Missing: "

    @Test fun theStretchIsFoundAndWholeFilesAreNot() {
        val whole = listOf(tone() to true, sound() to true, asset("located.mp4") to false, asset("located.mp4") to true, asset("long.mp4") to false, asset("long.mp4") to true, asset("film10.mp4") to false, mp3(false) to true)
        for ((f, s) in whole) { val t = System.currentTimeMillis(); val g = gaps(f, s); log("whole ${f.name} ${if (s) "sound" else "film"}: $g in ${System.currentTimeMillis() - t} ms"); assertEquals("${f.name} is whole", emptyList<Pair<Long, Long>>(), g) }
        val a = gaps(hurt(tone(), "hurt.m4a"), true); log("hurt recording: $a"); assertEquals(1, a.size); assertTrue("$a", a[0].first in 500..1_600 && a[0].second in 4_300..5_600)
        val v = gaps(hurt(asset("located.mp4"), "holes.mp4"), false); log("hurt film: $v"); assertTrue("$v", v.isNotEmpty() && v.first().first < 2_500 && v.last().second > 3_500)
        val s = gaps(File(h.room, "holes.mp4"), true); log("its sound: $s"); assertTrue("$s", s.isNotEmpty() && s.first().first < 500 && s.last().second in 4_000..5_600)
        assertEquals("the part before it is whole", emptyList<Pair<Long, Long>>(), gaps(File(h.room, "hurt.m4a"), true, 0, a[0].first - 50))
        val m = gaps(mp3(true), true); log("hurt mp3: $m"); assertEquals(1, m.size); assertTrue("$m", m[0].first in 1_800..2_400 && m[0].second in 3_300..3_900)
        val cut = File(h.room, "cut.mp4").also { o -> val b = asset("long.mp4").readBytes(); o.writeBytes(b.copyOf(b.size / 2)) }; log("cut short: ${gaps(cut, false)}")
        val two = com.handytools.app.tools.Hollow.say(h.ctx, listOf(File(h.room, "hurt.m4a"), File(h.room, "tone6.m4a")).map { com.handytools.app.tools.Hollow.Used(Uri.fromFile(it)) }, true); log("$two")
        assertTrue("$two", two.orEmpty().startsWith("Part of “hurt.m4a” was damaged. Missing: 0:0") && "tone6" !in two.orEmpty())
    }
    @Test fun everyRecordingToolSaysWhatIsMissing() {
        val good = tone(); val bad = hurt(good, "hurt.m4a"); val out = ArrayList<String>()
        fun page(route: String, go: () -> Unit) { for ((f, hole) in listOf(bad to true, good to false)) try {
            inst.runOnMainSync { com.handytools.app.tools.audio.AudioJobs.state(route).clear() }; open(route, "Pick a file||Pick files", f); Thread.sleep(3000); go()
            val done = h.until(120, "Save||Add to my ringtones||Couldn't||Choose a different"); val said = h.find("Part of this file was damaged") != null; h.shot("hollow-$route-$hole"); if (!done) out += "$route: never done"; if (said != hole) out += "$route: ${if (hole) "says nothing" else "calls a whole file damaged"}" } catch (e: Throwable) { h.shot("hollow-broke-$route"); out += "$route: ${e.message}" } }
        page("audioconvert") { h.tap("WAV"); h.tap("Convert") }
        page("audiocompress") { h.tap("Compress") }
        page("audioclean") { Thread.sleep(5000); h.tap("Clean it up") }
        page("ringtone") { Thread.sleep(3000); h.tap("Make ringtone") }
        page("audioedit") { Thread.sleep(5000); h.tap("Make the clip") }
        page("soundboard") { h.tap("Robot") }
        assertEquals(emptyList<String>(), out)
    }
    @Test fun everyGifSaysWhatIsMissing() {
        val good = asset("located.mp4"); val bad = hurt(good, "holes.mp4"); val out = ArrayList<String>()
        fun page(name: String, ready: String, words: String = say, go: () -> Unit) { for ((f, hole) in listOf(bad to true, good to false)) try {
            fresh(name.substringBefore(" ")); com.handytools.app.tools.Trouble.over(); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() }; h.offer = listOf(f); go()
            val end = System.currentTimeMillis() + 240_000; while (System.currentTimeMillis() < end && !h.says(ready) && h.find(ready) == null) Thread.sleep(500); if (h.find(ready) == null) out += "$name: never ready"; val said = h.find(words) != null; h.shot("hollow-${name.filter { it.isLetter() }}-$hole"); if (said != hole) out += "$name: ${if (hole) "says nothing" else "calls a whole film damaged"}" } catch (e: Throwable) { h.shot("hollow-broke-${name.filter { it.isLetter() }}"); out += "$name: ${e.message}" } }
        page("gifmaker", "GIF ready") { h.open("gifmaker"); h.tap("Choose a video") }
        page("video gif", "Share") { h.open("video"); h.tap("Choose a video"); Thread.sleep(4000); h.tap("GIF"); h.tap("Make a GIF") }
        page("video sound", "Share") { h.open("video"); h.tap("Choose a video"); Thread.sleep(4000); h.tap("Audio only"); h.tap("Save the audio") }
        page("media gif", "GIF ready") { h.open("media"); h.tap("Video"); Thread.sleep(4000); h.tap("Convert"); h.tap("Video → GIF||GIF"); Thread.sleep(700); h.ui.findObjects(By.text("Convert")).maxBy { it.visibleBounds.top }.click() }
        assertEquals(emptyList<String>(), out)
    }
    @Test fun aToolSomeoneBuiltSaysItToo() = runBlocking<Unit> {
        val bad = hurt(asset("located.mp4"), "holes.mp4"); val B = com.handytools.app.tools.builder.ChainRunner; val clip = com.handytools.app.tools.builder.Payload.Clip(Uri.fromFile(bad)); val rec = com.handytools.app.tools.builder.Payload.Doc(hurt(tone(), "hurt.m4a").readBytes(), "m4a")
        for ((b, p) in listOf(com.handytools.app.tools.builder.Block.VIDEO_GIF to clip, com.handytools.app.tools.builder.Block.VIDEO_AUDIO to clip, com.handytools.app.tools.builder.Block.VOICE_CHANGE to rec)) {
            val r = B.report(com.handytools.app.tools.builder.Chain("x", "x", listOf(com.handytools.app.tools.builder.Step(b))), p); log("$b: ${r.completed} ${r.caution}"); assertTrue("$b: ${r.why}", r.completed); assertTrue("$b: ${r.caution}", r.caution.orEmpty().startsWith(say)) }
        val fine = B.report(com.handytools.app.tools.builder.Chain("x", "x", listOf(com.handytools.app.tools.builder.Step(com.handytools.app.tools.builder.Block.VIDEO_GIF))), com.handytools.app.tools.builder.Payload.Clip(Uri.fromFile(asset("located.mp4", "good.mp4")))); assertEquals(null, fine.caution)
    }
}

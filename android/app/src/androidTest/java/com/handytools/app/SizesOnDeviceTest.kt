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

/** The two sizes a tester found cut short on 24 December: 30,000 letters read aloud and a 40-minute recording in another voice, as the tool and as a step. */
@RunWith(AndroidJUnit4::class)
class SizesOnDeviceTest {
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
    private fun seconds(f: File) = com.handytools.app.tools.power.VoiceAudio.durationMs(f) / 1000.0
    /** Quiet, but for a loud last ten seconds. */
    private fun long(minutes: Double): File = File(h.room, "long.wav").also { f -> val rate = 8000; val n = (minutes * 60 * rate).toInt(); f.outputStream().buffered().use { o -> o.write(com.handytools.app.tools.builder.TextTidy.wavHeader(rate, 1, n * 2)); for (i in 0 until n) { val v = ((if (i > n - 10 * rate) 12_000 else 900) * Math.sin(i * 0.25)).toInt(); o.write(v and 255); o.write(v shr 8 and 255) } } }
    private val letters = StringBuilder().apply { var i = 1; while (length < 30_000) append("Sentence number ${i++} is read aloud here. ") }.substring(0, 29_990) + " The end."
    private val heard = java.util.Collections.synchronizedList(ArrayList<String>())
    /** The emulator has no voice of its own: a stand-in is given exactly what the phone's voice would be, no more than it takes, and speaks a second for every fifteen letters. */
    private fun voice() { heard.clear(); com.handytools.app.tools.LongSpeech.stand = { p, f -> if (p.length > android.speech.tts.TextToSpeech.getMaxSpeechInputLength()) false else { heard += p; val n = p.length * 8_000 / 15
        f.outputStream().buffered().use { o -> o.write(com.handytools.app.tools.builder.TextTidy.wavHeader(8_000, 1, n * 2)); for (i in 0 until n) { val v = (3000 * Math.sin(i * 0.3)).toInt(); o.write(v and 255); o.write(v shr 8 and 255) } }; true } } }
    private fun same(what: String, f: File) { log("$what: ${letters.length} letters in ${heard.size} parts, ${seconds(f)} s of ${f.extension}"); assertEquals("$what: every letter", letters.filter { !it.isWhitespace() }, heard.joinToString("").filter { !it.isWhitespace() }); assertEquals(what, letters.length / 15.0, seconds(f), 15.0) }

    @Test fun thirtyThousandLettersAreReadAloudByTheTool() { try { voice(); open("lens", "PDF"); h.type(0, letters); Thread.sleep(2000); h.tap("Save as audio"); assertTrue("the sound is shown first", h.until(300, "Have a look first")); h.shot("lens-30000"); h.tap("Share"); Thread.sleep(4000); same("the tool", h.got.last()) } finally { com.handytools.app.tools.LongSpeech.stand = null } }
    @Test fun thirtyThousandLettersAreReadAloudByAStep() = runBlocking<Unit> { try { voice(); val r = com.handytools.app.tools.builder.ChainRunner.run(com.handytools.app.tools.builder.Chain("a", "a", listOf(com.handytools.app.tools.builder.Step(com.handytools.app.tools.builder.Block.READ_ALOUD))), com.handytools.app.tools.builder.Payload.Words(letters))
        val d = (r as com.handytools.app.tools.builder.Outcome.Done).value as com.handytools.app.tools.builder.Payload.Doc; same("the step", File(h.room, "said.${d.ext}").also { it.writeBytes(d.bytes) }) } finally { com.handytools.app.tools.LongSpeech.stand = null } }

    private fun whole(what: String, f: File) { fun loud(from: Double) = com.handytools.app.tools.audio.AudioCore.monoAt(h.ctx, com.handytools.app.tools.audio.AudioCore.Piece(Uri.fromFile(f), from, from + 3), 8000, 3.0)!!.let { x -> kotlin.math.sqrt(x.sumOf { (it * it).toDouble() } / x.size) }
        val before = loud(2386.0); val end = loud(2393.0); log("$what: ${seconds(f)} s of ${f.extension}, ${f.length()} bytes, loudness before the end $before, at the end $end"); assertEquals(what, 2400.0, seconds(f), 5.0); assertTrue("$what: its own end is there", end > before * 2) }
    @Test fun fortyMinutesGetAnotherVoiceInTheTool() {
        val s = com.handytools.app.tools.audio.AudioJobs.state("soundboard"); inst.runOnMainSync { s.clear() }; val t = System.currentTimeMillis(); open("soundboard", "Pick a file", long(40.0)); Thread.sleep(5000); h.tap("Robot"); assertTrue(h.until(1500, "Your new voice is ready")); log("the tool took ${(System.currentTimeMillis() - t) / 1000} s"); h.shot("voice-40"); whole("the tool", s.result!!.files.single())
    }
    @Test fun fortyMinutesGetAnotherVoiceInAStep() = runBlocking<Unit> {
        val r = com.handytools.app.tools.builder.ChainRunner.run(com.handytools.app.tools.builder.Chain("v", "v", listOf(com.handytools.app.tools.builder.Step(com.handytools.app.tools.builder.Block.VOICE_CHANGE, mapOf("voice" to "robot")))), com.handytools.app.tools.builder.Payload.Doc(long(40.0).readBytes(), "wav"))
        val d = (r as? com.handytools.app.tools.builder.Outcome.Done)?.value as? com.handytools.app.tools.builder.Payload.Doc ?: throw AssertionError((r as com.handytools.app.tools.builder.Outcome.Stopped).why); whole("the step", File(h.room, "step.${d.ext}").also { it.writeBytes(d.bytes) })
    }
}

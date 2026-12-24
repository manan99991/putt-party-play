package com.handytools.app

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import com.handytools.app.tools.Hollow
import com.handytools.app.tools.KeptPages
import com.handytools.app.tools.PickLine
import com.handytools.app.tools.StillMoving
import com.handytools.app.tools.Trouble
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunner
import com.handytools.app.tools.builder.Outcome
import com.handytools.app.tools.builder.Payload
import com.handytools.app.tools.builder.Step
import com.handytools.app.tools.builder.TextTidy
import com.handytools.app.tools.power.Pace
import com.handytools.app.tools.power.VideoMake
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * A damaged film at another speed never ends as a finished video (24 Dec: at 10x it was given up, then copied and shown as good): it's named within seconds,
 * with the ordinary ten minutes of patience, and the original is as it was. A good film still comes out whole at every one of the same speeds.
 */
@RunWith(AndroidJUnit4::class)
class SpeedDamageOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private val rates = listOf(10.0, 2.0, 0.5, 0.1); private fun words(r: Double) = TextTidy.speedWords(r)
    private fun log(s: String) = android.util.Log.i("NEWWORK", "NEWWORK|damage|$s")
    private fun sum(f: File) = java.security.MessageDigest.getInstance("SHA-256").digest(f.readBytes()).toList()
    private val room get() = File(ctx.filesDir, "damage-test").also { it.mkdirs() }
    private fun asset(n: String, to: String = n) = File(room, to).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    @After fun down() { Pace.cannot = false; room.deleteRecursively() }

    /** The film's pieces from [a] to [b] of its length written over by [with]. */
    private fun hurt(to: String, a: Double, b: Double, with: (Int, Byte) -> Byte) = asset("located.mp4", to).also { f -> val x = f.readBytes(); val from = 6_100; val all = x.size - from; for (i in from + (all * a).toInt() until from + (all * b).toInt()) x[i] = with(i, x[i]); f.writeBytes(x) }
    /** Every way of being damaged that a file on a phone comes in. */
    private fun films(): List<File> { val r = java.util.Random(7); return listOf(hurt("hole.mp4", 0.2, 0.8) { _, _ -> 0 }, hurt("hole-start.mp4", 0.0, 0.1) { _, _ -> 0 }, hurt("hole-end.mp4", 0.9, 0.99) { _, _ -> 0 }, hurt("noise.mp4", 0.3, 0.6) { _, _ -> r.nextInt().toByte() },
        asset("located.mp4", "cut.mp4").also { f -> f.writeBytes(f.readBytes().let { it.copyOf(it.size * 6 / 10) }) }) }
    private fun step(f: File, r: Double) = runBlocking { ChainRunner.run(Chain("t", "t", listOf(Step(Block.VIDEO_SPEED, mapOf("speed" to TextTidy.speedSetting(r)!!)))), Payload.Clip(Uri.fromFile(f))) }

    @Test fun damagedNeverComesOutFinished() { val wrong = ArrayList<String>(); assertEquals("the patience people have", 600_000L, StillMoving.LIMIT)
        for (f in films()) { val was = sum(f)
            for (r in rates) for (plan in listOf(false, true)) { val name = "${f.name} ${words(r)}${if (plan) " in a plan" else ""}"; Trouble.over(); val t = System.currentTimeMillis()
                val (made, said) = if (plan) step(f, r).let { o -> (o is Outcome.Done) to (o as? Outcome.Stopped)?.why.orEmpty() } else (runBlocking { VideoMake.speed(ctx, Uri.fromFile(f), r) {} } != null) to Trouble.take().orEmpty()
                val took = System.currentTimeMillis() - t; log("$name: ${if (made) "MADE" else "nothing made"} in $took ms; ${Pace.story.replace('\n', ' ')}; $said")
                if (made) wrong += "$name: made"; if (f.name !in said || "damaged" !in said) wrong += "$name: said '$said'"; if (took > 20_000) wrong += "$name: took $took ms" }
            if (sum(f) != was) wrong += "${f.name} was changed" }
        assertEquals(emptyList<String>(), wrong) }

    @Test fun aGoodOneStillComesOutWhole() { val wrong = ArrayList<String>(); val f = asset("located.mp4"); val was = sum(f)
        for (r in rates) for (plan in listOf(false, true)) for (cannot in listOf(false, true)) { val name = "good ${words(r)}${if (plan) " in a plan" else ""}${if (cannot) ", on a phone that can't make pictures" else ""}"; Trouble.over(); Pace.cannot = cannot; val t = System.currentTimeMillis()
            val out = if (plan) ((step(f, r) as? Outcome.Done)?.value as? Payload.Clip)?.uri else runBlocking { VideoMake.speed(ctx, Uri.fromFile(f), r) {} }?.let { Uri.fromFile(it) }
            val s = out?.let { Pace.look(ctx, it).seconds }; val n = out?.let { runBlocking { Pace.through(ctx, it) } }?.all; log("$name: $s s, $n pictures, in ${System.currentTimeMillis() - t} ms; ${Pace.story.replace('\n', ' ')}")
            if (s == null || abs(s - 6 / r) > 0.15) wrong += "$name: $s s"; if (n !in if (r == 10.0 && !cannot) 36..37 else 144..144) wrong += "$name: $n pictures"
            if (cannot && r == 10.0 && "can't make the pictures again" !in Pace.story) wrong += "$name: the reason isn't kept: ${Pace.story}" }
        Pace.cannot = false; if (sum(f) != was) wrong += "the original was changed"; assertEquals(emptyList<String>(), wrong) }

    /** On a phone that can't make pictures, a damaged one isn't copied either. */
    @Test fun damagedIsNotCopiedInstead() { Pace.cannot = true; val wrong = films().filter { f -> Trouble.over(); runBlocking { VideoMake.speed(ctx, Uri.fromFile(f), 10.0) {} } != null }.map { it.name }; assertEquals(emptyList<String>(), wrong) }

    /** Every piece there and of the right length, with a third of them nonsense inside: no list of pieces shows that. What happens is written down; a finished video has to be whole. */
    @Test fun nonsenseInsidePieces() { val src = asset("located.mp4"); val f = File(room, "nonsense.mp4"); val r = java.util.Random(3); val k = intArrayOf(0)
        again(src, f, 1) { b -> val i = k[0]++; if (i in 48..95) for (p in 12 until b.size) b[p] = (r.nextInt(254) + 1).toByte(); b }; val was = sum(f)
        for (rate in rates) { Trouble.over(); val t = System.currentTimeMillis(); val out = runBlocking { VideoMake.speed(ctx, Uri.fromFile(f), rate) {} }; log("nonsense ${words(rate)}: ${if (out == null) "nothing made" else "MADE, ${Pace.look(ctx, Uri.fromFile(out)).seconds} s"} in ${System.currentTimeMillis() - t} ms; ${Pace.story.replace('\n', ' ')}; ${Trouble.take()}") }
        assertEquals("the original is as it was", was, sum(f)) }

    /** [src] [times] times over with its pictures (not its sound) changed by [each]. */
    private fun again(src: File, out: File, times: Int, each: (ByteArray) -> ByteArray) { val m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); val x = MediaExtractor(); x.setDataSource(src.path)
        val film = BooleanArray(x.trackCount); for (i in 0 until x.trackCount) { val g = x.getTrackFormat(i); film[i] = g.getString(MediaFormat.KEY_MIME)!!.startsWith("video/"); g.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1 shl 20); m.addTrack(g); x.selectTrack(i) }; m.start(); val room = ByteBuffer.allocate(1 shl 20); val info = MediaCodec.BufferInfo()
        for (n in 0 until times) { x.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC); while (x.sampleTrackIndex >= 0) { room.clear(); val len = x.readSampleData(room, 0); if (len < 0) break; val i = x.sampleTrackIndex; var b = ByteArray(len).also { room.position(0); room.get(it) }; if (film[i]) b = each(b)
            info.set(0, b.size, n * 6_040_000L + x.sampleTime.coerceAtLeast(0), if (x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0); m.writeSampleData(i, ByteBuffer.wrap(b), info); if (!x.advance()) break } }
        m.stop(); m.release(); x.release() }

    /** Ten minutes of film as heavy as a phone's camera makes it (17 megabits a second): what looking through it costs, before and after. */
    @Test fun whatLookingCosts() { val f = File(room, "ten-minutes.mp4"); val each = 88_000
        // Filled up with the padding H.264 has for that, so that the film is as heavy as a real one and still plays.
        again(asset("located.mp4"), f, 100) { b -> if (b.size >= each) b else b.copyOf(each).also { x -> x[b.size] = 0; x[b.size + 1] = 0; x[b.size + 2] = 0; x[b.size + 3] = 1; x[b.size + 4] = 12; for (i in b.size + 5 until each - 1) x[i] = -1; x[each - 1] = -128 } }
        val u = Uri.fromFile(f); fun ms(go: () -> Unit): Long { val t = System.currentTimeMillis(); go(); return System.currentTimeMillis() - t }; val seconds = Pace.look(ctx, u).seconds
        var r: Pace.Read? = null; val film = ms { r = runBlocking { Pace.through(ctx, u) } }; val sound = ms { assertEquals(0, Hollow.missing(ctx, u, sound = true).size) }; log("a film of $seconds s, ${f.length() / 1_000_000} MB: its pictures looked through in $film ms, its sound in $sound ms (${r!!.all} pictures, ${r!!.why})")
        assertEquals(null, r!!.why); assertTrue("ten minutes", seconds > 590)
        java.io.RandomAccessFile(f, "rw").use { x -> x.seek(f.length() * 9 / 10); val z = ByteArray(1 shl 20); repeat(8) { x.write(z) } }; Trouble.over(); var out: File? = null; val told = ms { out = runBlocking { VideoMake.speed(ctx, u, 10.0) {} } }; log("the same with a hole near its end: told in $told ms: ${Pace.story} ${Trouble.take()}"); assertEquals(null, out); assertTrue("told in $told ms", told < 60_000) }

    @Test fun thePageSaysItOrShowsTheFilm() { val h = Hands(); val wrong = ArrayList<String>(); try {
        for (good in listOf(false, true)) for (r in rates) { val f = if (good) asset("located.mp4", "whole.mp4") else films()[0]; val was = sum(f); val name = "${f.name} ${words(r)}"; Trouble.over()
            inst.runOnMainSync { PickLine.clear(); KeptPages.drop(KeptPages.of(h.ctx, "video")) }; h.offer = listOf(f); h.open("video"); h.tap("Choose a video"); Thread.sleep(3500); h.tap("Speed"); Thread.sleep(700)
            h.ui.findObjects(By.desc(words(r))).firstOrNull()?.click() ?: run { wrong += "$name: no such button"; null }; Thread.sleep(500); h.tap("Change speed"); val t = System.currentTimeMillis(); var said = ""; var made = false
            while (System.currentTimeMillis() - t < 90_000 && said.isEmpty() && !made) { said = h.ui.findObjects(By.textContains("damaged")).firstOrNull()?.let { runCatching { it.text }.getOrNull() }.orEmpty(); made = h.says("Use this as the source"); Thread.sleep(400) }
            val took = System.currentTimeMillis() - t; h.shot("speed-${if (good) "good" else "damaged"}-${r.toString().replace('.', '_')}"); log("page, $name: made $made, said '$said' in $took ms")
            if (made != good) wrong += "$name: made $made"; if (!good && (f.name !in said || "hasn't been changed" !in said || took > 20_000)) wrong += "$name: '$said' in $took ms"; if (good && said.isNotEmpty()) wrong += "$name: '$said'"; if (sum(f) != was) wrong += "$name: the original changed" }
        assertEquals(emptyList<String>(), wrong) } finally { h.close() } }
}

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

    private fun good(n: String) = File(room, n).also { f -> inst.context.assets.open("good/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    /** Every ordinary kind of film there is: a changing frame rate, a screen that stands still, a chat's, a trimmed one, sound that starts late or ends early, silent, slow motion, HDR… Not one is refused, or called damaged. */
    @Test fun noGoodFilmIsRefused() { val wrong = ArrayList<String>()
        val films = inst.context.assets.list("good")!!.map { good(it) } + listOf("pace-30.mp4", "pace-30-quiet.mp4", "pace-60-up.mp4", "pace-hdr.mp4", "pace-slow-240.mp4", "located.mp4", "dated.mp4").map { asset(it) } + listOf("clip.mov", "clip.mkv", "standard.mp4").map { n -> File(room, n).also { f -> inst.context.assets.open("files/$n").use { i -> f.outputStream().use { i.copyTo(it) } } } } + File(room, "selfie.mp4").also { f -> inst.context.assets.open("store/selfie.mp4").use { i -> f.outputStream().use { i.copyTo(it) } } }
        assertTrue("all of them", films.size > 30)
        for (f in films) { val u = Uri.fromFile(f); val v = Pace.look(ctx, u); val r = runBlocking { Pace.through(ctx, u) }; val none = Hollow.say(ctx, listOf(Hollow.Used(u)), sound = true); val same = runBlocking { com.handytools.app.tools.shrink.Keepsake.matches(ctx, u, f) }; log("good ${f.name}: ${v.seconds} s, ${r.all} pictures (${r.times.size} shown), ${v.mime}, plain ${v.plain}: ${r.why ?: "whole"}; sound: ${none ?: "whole"}; matches itself $same")
            if (r.why != null) wrong += "${f.name}: ${r.why}"; if (none != null) wrong += "${f.name}: $none"; val hides = com.handytools.app.tools.power.Hidden.of(ctx, u) != null; if (hides != f.name.startsWith("trimmed")) wrong += "${f.name}: ${if (hides) "taken for one that hides something" else "what it hides isn't seen"}"; if (!same && !hides && !(v.hdr && com.handytools.app.tools.shrink.Keepsake.unlike.contains("couldn't open"))) wrong += "${f.name}: doesn't match itself: ${com.handytools.app.tools.shrink.Keepsake.unlike}"; mapOf("trimmed.mp4" to 4.05, "trimmed-hidden-red.mp4" to 4.0)[f.name]?.let { if (abs(v.seconds - it) > 0.12) wrong += "${f.name}: reads as ${v.seconds} s, what the trim hid counted in" }
            for (rate in rates) { Trouble.over(); val t = System.currentTimeMillis(); val out = runBlocking { VideoMake.speed(ctx, u, rate) {} }; val s = out?.let { Pace.look(ctx, Uri.fromFile(it)).seconds }; log("good ${f.name} ${words(rate)}: $s s in ${System.currentTimeMillis() - t} ms; ${Pace.story.replace('\n', ' ')} ${Trouble.take().orEmpty()}")
                if (out != null && com.handytools.app.tools.power.Hidden.of(ctx, Uri.fromFile(out)) != null) wrong += "${f.name} ${words(rate)}: the result is taken for one that hides something"
                if (s == null) wrong += "${f.name} ${words(rate)}: refused: ${Pace.story}" else if (Pace.unseen && (!v.hdr || Pace.silent(ctx, u, rate) == null)) wrong += "${f.name} ${words(rate)}: not looked at, and not said" else if (abs(s - v.seconds / rate) > 0.35 + 0.02 * v.seconds / rate) wrong += "${f.name} ${words(rate)}: $s s, not ${v.seconds / rate}"; out?.delete() } }
        assertEquals(emptyList<String>(), wrong) }
    /** What was trimmed away (red) never comes back at another speed, and pictures that start late still start late, at the new speed. */
    @Test fun whatATrimHidStaysHidden() { val wrong = ArrayList<String>(); val f = good("trimmed-hidden-red.mp4")
        for (r in rates) { val out = runBlocking { VideoMake.speed(ctx, Uri.fromFile(f), r) {} }; if (out == null) { wrong += "${words(r)}: refused: ${Pace.story}"; continue }; val s = Pace.look(ctx, Uri.fromFile(out)).seconds; val m = android.media.MediaMetadataRetriever(); m.setDataSource(out.path)
            val seen = (0..5).map { k -> val b = m.getFrameAtTime((s * 1e6 * k / 5.2).toLong(), android.media.MediaMetadataRetriever.OPTION_CLOSEST); if (b == null) "none" else b.getPixel(b.width / 2, b.height / 2).let { p -> if (android.graphics.Color.red(p) > 150) "RED" else if (android.graphics.Color.green(p) > 60) "green" else "?" } }; m.release(); log("trimmed ${words(r)}: $s s of ${4 / r}, $seen; ${Pace.story.replace('\n', ' ')}"); if (abs(s - 4 / r) > 0.12 + 0.04 / r || seen.any { it != "green" }) wrong += "${words(r)}: $s s, $seen" }
        val late = good("pictures-late.mp4"); for (r in rates) { val out = runBlocking { VideoMake.speed(ctx, Uri.fromFile(late), r) {} }; val at = out?.let { runBlocking { Pace.through(ctx, Uri.fromFile(it)) } }?.times; val was = runBlocking { Pace.through(ctx, Uri.fromFile(late)) }.times; log("late ${words(r)}: first at ${at?.first()} of ${was.first() / r}, last at ${at?.last()} of ${was.last() / r}, ${at?.size} pictures"); if (at == null || abs(at.first() - was.first() / r) > 60_000 || abs(at.last() - was.last() / r) > 60_000) wrong += "late ${words(r)}: ${at?.first()} to ${at?.last()}" }
        assertEquals(emptyList<String>(), wrong) }
    /** The long ones: read through, and made once each way. */
    @Test fun noLongGoodFilmIsRefused() { val wrong = ArrayList<String>(); for (n in listOf("long.mp4", "film10.mp4", "film30.mp4")) { val f = asset(n); val u = Uri.fromFile(f); val v = Pace.look(ctx, u); for (rate in if (n == "film30.mp4") listOf(2.0) else listOf(10.0, 2.0)) { val t = System.currentTimeMillis(); val out = runBlocking { VideoMake.speed(ctx, u, rate) {} }; val s = out?.let { Pace.look(ctx, Uri.fromFile(it)).seconds }; log("long $n ${words(rate)}: $s s of ${v.seconds / rate} in ${System.currentTimeMillis() - t} ms; ${Pace.story.replace('\n', ' ')}"); if (s == null || abs(s - v.seconds / rate) > 0.5) wrong += "$n ${words(rate)}: $s s; ${Pace.story}"; out?.delete() } }
        assertEquals(emptyList<String>(), wrong) }

    /** Its sound has a stretch with nothing in it, or without any piece at all; its pictures are fine. The video is made, silent there, and what comes after is where it belongs (it gets loud at 2 seconds). */
    @Test fun aGapInTheSoundStaysInItsPlace() { val src = asset("pace-30.mp4"); val wrong = ArrayList<String>()
        for (empty in listOf(true, false)) { val f = File(room, if (empty) "empty-stretch.mp4" else "missing-stretch.mp4"); val m = MediaMuxer(f.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); val x = MediaExtractor(); x.setDataSource(src.path); val film = BooleanArray(x.trackCount); for (i in 0 until x.trackCount) { val g = x.getTrackFormat(i); film[i] = g.getString(MediaFormat.KEY_MIME)!!.startsWith("video/"); m.addTrack(g); x.selectTrack(i) }; m.start(); val b = ByteBuffer.allocateDirect(1 shl 20); val info = MediaCodec.BufferInfo()
            while (x.sampleTrackIndex >= 0) { b.clear(); val n = x.readSampleData(b, 0); val i = x.sampleTrackIndex; val gap = !film[i] && x.sampleTime in 500_000..1_500_000; if (gap) for (p in 0 until n) b.put(p, 0); info.set(0, n, x.sampleTime, if (x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0); if (!gap || empty) m.writeSampleData(i, b, info); if (!x.advance()) break }; m.stop(); m.release(); x.release()
            for (r in rates) { Trouble.over(); val out = runBlocking { VideoMake.speed(ctx, Uri.fromFile(f), r) {} }; val name = "${f.name} ${words(r)}"; if (out == null) { wrong += "$name: refused: ${Pace.story}"; continue }
                val all = ArrayList<Float>(); var hz = 44_100; com.handytools.app.tools.audio.AudioCore.decode(ctx, com.handytools.app.tools.audio.AudioCore.Piece(Uri.fromFile(out)), onFormat = { h, _ -> hz = h }) { y, n, _ -> for (i in 0 until n) all += y[i]; true }
                val w = hz / 100; val loud = (0 until all.size / w).map { k -> (k * w until (k + 1) * w).maxOf { abs(all[it]) } }; val at = loud.indexOfFirst { it > loud.max() * 0.6 } / 100.0; /* The speed changer answers a few hundredths late, and everything is that much later: at 10x that is half of this gap. */ val lag = (at - 2 / r).coerceIn(0.0, 0.06); val from = ((0.7 / r + lag) * 100).toInt(); val to = maxOf(from + 1, ((1.3 / r + lag) * 100).toInt()); val quiet = loud.subList(from, to).max(); val note = Pace.silent(ctx, Uri.fromFile(f), r)
                log("$name: loud at $at s of ${2 / r}, $quiet in the gap, ${loud.max()} at most; said: $note"); if (abs(at - 2 / r) > 0.12 + 0.03 / r) wrong += "$name: loud at $at, not ${2 / r}"; if (quiet > loud.max() * 0.1) wrong += "$name: not silent in the gap: $quiet"; if (empty != (note != null)) wrong += "$name: said '$note'" } }
        assertEquals(emptyList<String>(), wrong) }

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

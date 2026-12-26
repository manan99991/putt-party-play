package com.handytools.app

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.builder.VideoSteps
import com.handytools.app.tools.power.ConverterEngine
import com.handytools.app.tools.power.Hidden
import com.handytools.app.tools.power.Pace
import com.handytools.app.tools.power.ScrubberEngine
import com.handytools.app.tools.power.VideoJob
import com.handytools.app.tools.power.VideoMake
import com.handytools.app.tools.power.VoiceAudio
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * What was cut out of a clip is gone from every file Tenzy makes, not only out of sight (24 Dec). The film is red with a deep tone for 2 seconds, green with a
 * middle one for 4, and blue with a high one for 2. The finished file itself is looked at: every picture and every piece of sound in it, shown or not.
 */
@RunWith(AndroidJUnit4::class)
class HiddenPartOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private val room get() = File(ctx.filesDir, "hidden-test").also { it.mkdirs() }
    private fun log(s: String) = android.util.Log.i("NEWWORK", "NEWWORK|hidden|$s")
    private fun film(n: String) = File(room, n).also { f -> inst.context.assets.open("hidden/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    @After fun down() { VideoJob.asBefore = false; room.deleteRecursively() }

    /** What is really in a file: pictures by color, tenths of a second of sound by tone, how many pictures its list has, and how long it plays. */
    private class Inside(val red: Int, val green: Int, val blue: Int, val deep: Int, val middle: Int, val high: Int, val listed: Int, val seconds: Double) {
        override fun toString() = "pictures red $red, green $green, blue $blue of $listed listed; sound deep $deep, middle $middle, high $high tenths; plays $seconds s" }
    /** The list of what to show, taken away: "edts" becomes "free", as on the iPhone, so whatever was hidden shows up. */
    private fun bare(f: File) = File(room, "bare-${System.nanoTime()}.mp4").also { o -> val b = f.readBytes(); val w = "edts".toByteArray(); for (i in 0..b.size - 4) if (b[i] == w[0] && b[i + 1] == w[1] && b[i + 2] == w[2] && b[i + 3] == w[3]) "free".toByteArray().copyInto(b, i); o.writeBytes(b) }
    private fun inside(f0: File): Inside { val f = bare(f0); var red = 0; var green = 0; var blue = 0; val tones = IntArray(3)
        for (kind in listOf("video/", "audio/")) { val x = MediaExtractor(); x.setDataSource(f.path); val t = (0 until x.trackCount).firstOrNull { x.getTrackFormat(it).getString("mime")!!.startsWith(kind) }; if (t == null) { x.release(); continue }
            x.selectTrack(t); val g = x.getTrackFormat(t); g.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible).takeIf { kind == "video/" }
            val c = MediaCodec.createDecoderByType(g.getString("mime")!!); c.configure(g, null, null, 0); c.start(); val info = MediaCodec.BufferInfo(); var n = 0; var fed = false; val pcm = ArrayList<Float>(); var hz = 44_100; var ch = 1; val stop = System.currentTimeMillis() + 120_000
            while (System.currentTimeMillis() < stop) {
                // Given times of its own, one after another, so that nothing before zero is left out by the reader.
                if (!fed) { val i = c.dequeueInputBuffer(5_000); if (i >= 0) { val size = if (x.sampleTrackIndex < 0) -1 else x.readSampleData(c.getInputBuffer(i)!!, 0); if (size < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { c.queueInputBuffer(i, 0, size, 1_000_000L + n++ * 33_333L, 0); x.advance() } } }
                val o = c.dequeueOutputBuffer(info, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { val q = c.outputFormat; if (kind == "audio/") { hz = q.getInteger("sample-rate"); ch = q.getInteger("channel-count") } }
                if (o >= 0) { if (kind == "video/" && (info.size > 0 || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM == 0)) c.getOutputImage(o)?.let { p -> fun at(k: Int): Int { val l = p.planes[k]; val w = if (k == 0) p.width / 2 else p.width / 4; val h = if (k == 0) p.height / 2 else p.height / 4; return l.buffer.get(h * l.rowStride + w * l.pixelStride).toInt() and 255 }
                        val u = at(1); val v = at(2); if (v > 170) red++ else if (u > 170) blue++ else green++; p.close() }
                    else if (kind == "audio/" && info.size > 0) { val s = c.getOutputBuffer(o)!!.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer(); for (i in 0 until info.size / 2 step ch) pcm += s.get(i) / 32768f }
                    c.releaseOutputBuffer(o, false); if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break } }
            c.release(); x.release()
            if (kind == "audio/") { val w = hz / 20; for (k in 0 until pcm.size / w) { val part = pcm.subList(k * w, (k + 1) * w); fun power(freq: Double): Double { val a = 2 * cos(2 * Math.PI * freq / hz); var p = 0.0; var q = 0.0; for (s in part) { val r = s + a * p - q; q = p; p = r }; return sqrt(abs(p * p + q * q - a * p * q)) / w }
                val z = listOf(power(400.0), power(1000.0), power(2500.0)); val top = z.max(); if (top > 0.01) tones[z.indexOf(top)]++ } } }
        f.delete(); val m = MediaMetadataRetriever(); m.setDataSource(f0.path); val listed = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull() ?: 0; val s = (m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toDoubleOrNull() ?: 0.0) / 1000; m.release()
        return Inside(red, green, blue, (tones[0] + 1) / 2, (tones[1] + 1) / 2, (tones[2] + 1) / 2, listed, s) }

    @Test fun theCheckItselfSeesTheHiddenPart() { val w = inside(film("three-parts.mp4")); val h = inside(film("hidden-both-ends.mp4")); log("the whole film: $w"); log("both ends hidden: $h"); assertEquals(60, w.red); assertEquals(120, w.green); assertEquals(60, w.blue); assertEquals(null, Hidden.of(ctx, Uri.fromFile(film("three-parts.mp4"))))
        assertEquals("still in the file", 240, h.listed); assertEquals("the check has to see the red", 60, h.red); assertEquals("and the blue", 60, h.blue); org.junit.Assert.assertTrue("and hear both tones: $h", h.deep >= 15 && h.high >= 15); assertEquals(4.0, Hidden.of(ctx, Uri.fromFile(film("hidden-both-ends.mp4")))!!.us / 1e6, 0.05) }

    private fun jobs(u: Uri): List<Triple<String, Double, suspend () -> File?>> { fun out(n: String) = File(room, "$n-${System.nanoTime()}.mp4")
        return listOf(
            Triple("To MP4, page", 4.0) { VideoMake.mp4(ctx, u) {} }, Triple("Mute, page", 4.0) { VideoMake.mute(ctx, u) {} }, Triple("Trim to all of it, page", 4.0) { VideoMake.trim(ctx, u, 0, 4_000) {} }, Triple("Trim to the first 2 s, page", 2.0) { VideoMake.trim(ctx, u, 0, 2_000) {} }, Triple("Trim 1 to 3 s, page", 2.0) { VideoMake.trim(ctx, u, 1_000, 3_000) {} },
            Triple("For social, page", 4.0) { VideoMake.reframe(ctx, u, 1, 1, false) {} }, Triple("Shrink, page", 4.0) { VideoMake.shrink(ctx, u, 40_000) {}?.file?.takeIf { it.length() < 60_000 } },
            Triple("To MP4, step", 4.0) { VideoSteps.toMp4(ctx, u) }, Triple("Mute, step", 4.0) { VideoSteps.mute(ctx, u) }, Triple("Turn, step", 4.0) { VideoSteps.rotate(ctx, u, 90) }, Triple("Trim, step", 2.0) { VideoSteps.trim(ctx, u, 0, 2_000) }, Triple("Join with itself", 8.0) { VideoSteps.join(ctx, listOf(u, u)) },
            Triple("Convert, no new size", 4.0) { out("convert").let { o -> if (VideoJob.run(ctx, listOf(u), o, {}) { l -> ConverterEngine.startVideoExport(ctx, u, null, o, l) } == null) o else null } },
            Triple("Convert without sound", 4.0) { out("muted").let { o -> if (VideoJob.run(ctx, listOf(u), o, {}) { l -> ConverterEngine.startVideoExport(ctx, u, null, o, l, removeAudio = true) } == null) o else null } },
            Triple("Convert to sound", 4.0) { out("sound").let { o -> if (VideoJob.run(ctx, listOf(u), o, {}) { l -> ConverterEngine.startAudioExport(ctx, u, o, l) } == null) o else null } },
            Triple("Hide what's private, nothing found", 4.0) { out("scrub").let { o -> if (ScrubberEngine.scrubVideo(ctx, u, o, false, false).let { o.length() > 0 }) o else null } },
            Triple("Autorun, smaller", 4.0) { com.handytools.app.tools.autoruns.HeavyVideos.encode(ctx, u, 200_000, "video/avc") }, Triple("Tall", 4.0) { com.handytools.app.tools.postit.TallVideo.make(ctx, u) },
            Triple("Only the sound", 4.0) { VideoSteps.audio(ctx, u)?.let { b -> File(room, "only.m4a").also { it.writeBytes(b) } } },
            Triple("10x faster", 0.4) { VideoMake.speed(ctx, u, 10.0) {} }, Triple("2x faster", 2.0) { VideoMake.speed(ctx, u, 2.0) {} }, Triple("2x slower", 8.0) { VideoMake.speed(ctx, u, 0.5) {} }, Triple("10x slower", 40.0) { VideoMake.speed(ctx, u, 0.1) {} }) }

    /** Another app hid both ends: no job of ours brings them back or carries them along. */
    @Test fun whatAnotherAppHidIsGone() { val wrong = ArrayList<String>(); val src = film("hidden-both-ends.mp4"); val was = src.readBytes()
        for ((name, secs, make) in jobs(Uri.fromFile(src))) { val o = runBlocking { runCatching { make() }.getOrNull() }; if (o == null) { wrong += "$name: nothing made"; log("$name: nothing made"); continue }; val i = inside(o); log("$name: $i"); val turned = "speed" in name || "faster" in name || "slower" in name
            // Not one picture: a single one can show a face or a number.
            if (i.red > 0 || i.blue > 0 || !turned && (i.deep > 1 || i.high > 1)) wrong += "$name: $i"; if (abs(i.seconds - secs) > 0.2 + secs * 0.02) wrong += "$name: plays ${i.seconds} s, not $secs" }
        assertEquals(emptyList<String>(), wrong); assertEquals("the original is as it was", true, was.contentEquals(src.readBytes())) }

    /** The person cuts something out with our own Trim: it's gone from the file. */
    @Test fun whatOurTrimCutsIsGone() { val wrong = ArrayList<String>(); val u = Uri.fromFile(film("three-parts.mp4"))
        for ((name, from, to) in listOf(Triple("the middle", 2_100L, 5_900L), Triple("from the start", 0L, 1_900L), Triple("the end", 6_100L, 8_000L), Triple("a part of the middle", 2_350L, 4_600L))) for ((where, make) in listOf<Pair<String, suspend () -> File?>>("page" to { VideoMake.trim(ctx, u, from, to) {} }, "step" to { VideoSteps.trim(ctx, u, from, to) })) {
            val o = runBlocking { make() }; if (o == null) { wrong += "$name, $where: nothing made"; continue }; val i = inside(o); log("our trim, $name, $where: $i"); val mid = "middle" in name
            val stray = if (mid) maxOf(i.red, i.blue) else if (from == 0L) i.green + i.blue else i.red + i.green; val heard = if (mid) maxOf(i.deep, i.high) else if (from == 0L) i.middle + i.high else i.deep + i.middle; if (stray > 0 || heard > 1 || i.listed > (to - from) * 30 / 1000 + 4) wrong += "$name, $where: $i"; if (abs(i.seconds - (to - from) / 1000.0) > 0.2) wrong += "$name, $where: ${i.seconds} s" }
        val o = File(room, "voice.m4a"); VoiceAudio.trim(ctx, u, 2_100, 5_900, o); val i = inside(o); log("our trim of a recording: $i"); if (i.deep > 1 || i.high > 1 || i.middle < 30) wrong += "a recording: $i"
        assertEquals(emptyList<String>(), wrong) }

    /** Every job, with a size each film can be made to, a real change of format, and faces really looked for. */
    private fun placed(u: Uri): List<Triple<String, Double, suspend () -> File?>> { val size = File(u.path!!).length(); fun out(n: String) = File(room, "$n-${System.nanoTime()}.mp4")
        return jobs(u).filter { "10x slower" !in it.first && "Shrink" !in it.first } + listOfNotNull<Triple<String, Double, suspend () -> File?>>(
            if (size < 1_000_000) null else Triple("Shrink, page", 0.0) { VideoMake.shrink(ctx, u, size * 6 / 10) {}?.file },
            Triple("Change format, 480p", 0.0) { out("c480").let { o -> if (VideoJob.run(ctx, listOf(u), o, {}) { l -> ConverterEngine.startVideoExport(ctx, u, 480, o, l) } == null) o else null } },
            Triple("Hide faces and words", 0.0) { out("faces").let { o -> val r = ScrubberEngine.scrubVideo(ctx, u, o, true, true); log("hide, ${u.lastPathSegment}: $r"); o.takeIf { it.length() > 0 } } }) }

    /** Where it was filmed is in none of the files that are made to be shared. Only a smaller copy that takes the original's place in the gallery gets it, elsewhere. */
    @Test fun whereItWasFilmedStaysOut() { val wrong = ArrayList<String>(); fun place(x: File) = MediaMetadataRetriever().run { try { setDataSource(x.path); extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION) } finally { release() } }
        for (n in listOf("tools-a/located.mp4", "hidden/located-plain.mov", "hidden/located-mdta.mov", "hidden/located-ordinary.mov", "hidden/located-face.mp4", "hidden/located-face.mov")) { val f = File(room, n.substringAfterLast('/')).also { o -> inst.context.assets.open(n).use { i -> o.outputStream().use { i.copyTo(it) } } }; log("place, ${f.name} itself: ${place(f)}")
            for ((name, _, make) in placed(Uri.fromFile(f))) { val o = runBlocking { runCatching { make() }.getOrNull() }; val p = o?.let(::place); val raw = o?.readBytes()?.let { String(it, Charsets.ISO_8859_1) }.orEmpty(); val left = listOf("\u00A9xyz", "+41.78", "+52.50", "ISO6709", "Tenzy test").filter { it in raw }; log("place, ${f.name}, $name: ${p ?: "none"} $left"); if (o == null) wrong += "${f.name}, $name: nothing made" else if (p != null || left.isNotEmpty()) wrong += "${f.name}, $name carries $p $left" } }
        assertEquals(emptyList<String>(), wrong) }

    /** Written down only: the same jobs as they were made up to 1.0.24. */
    @Test fun asItWasUntilNow() { VideoJob.asBefore = true; val u = Uri.fromFile(film("hidden-both-ends.mp4")); for ((name, _, make) in jobs(u).filter { "faster" !in it.first && "slower" !in it.first }) { val o = runBlocking { runCatching { make() }.getOrNull() }; log("before, $name: ${o?.let { inside(it) } ?: "nothing made"}") }; assertNotNull(u) }
}

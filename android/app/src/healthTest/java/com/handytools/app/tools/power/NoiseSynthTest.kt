package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Sleep sounds (the iPhone's RestSoundsTests, ported): every sound is real stereo, levelled, never clips, and sounds
 * like what it says — a heart beats once a second, waves swell, a train clicks over the joints, crickets chirp from the
 * first second. Plus the mix rules, the night recorder's detector and the night summary.
 */
class NoiseSynthTest {
    private val fs = 22050.0
    private fun rms(x: FloatArray, from: Int = 0, to: Int = x.size): Float {
        var s = 0.0; for (i in from until to) s += x[i].toDouble() * x[i]; return sqrt(s / max(1, to - from)).toFloat()
    }
    private fun envelope(x: FloatArray, hop: Double): FloatArray {
        val n = (fs * hop).toInt(); val out = ArrayList<Float>()
        var i = 0; while (i < x.size - n) { out += rms(x, i, i + n); i += n }
        return out.toFloatArray()
    }
    private fun period(e: FloatArray, lo: Int, hi: Int): Pair<Int, Float> {
        val m = e.average().toFloat(); val c = e.map { it - m }
        val zero = c.sumOf { (it * it).toDouble() }.toFloat()
        var best = lo to Float.NEGATIVE_INFINITY
        for (lag in lo..hi) {
            var s = 0f; for (i in 0 until c.size - lag) s += c[i] * c[i + lag]
            if (s / zero > best.second) best = lag to s / zero
        }
        return best
    }
    private fun correlation(a: FloatArray, b: FloatArray): Float {
        var ab = 0.0; var aa = 0.0; var bb = 0.0
        for (i in a.indices) { ab += a[i] * b[i]; aa += a[i] * a[i]; bb += b[i] * b[i] }
        return (ab / max(1e-9, sqrt(aa * bb))).toFloat()
    }
    private fun brightness(x: FloatArray): Float {
        var w = 0.0; for (i in 1 until x.size) w += abs(x[i] - x[i - 1])
        return (w / x.size).toFloat() / max(1e-6f, rms(x))
    }

    @Test fun everySoundIsStereoLevelledAndNeverClips() {
        for (k in NoiseSynth.Kind.entries) {
            val (l, r) = NoiseSynth.renderStereo(k, (fs * 3).toInt(), fs, 7)
            assertFalse("${k.title} made NaN/Inf", l.any { !it.isFinite() } || r.any { !it.isFinite() })
            assertTrue("${k.title} clips", max(l.maxOf { abs(it) }, r.maxOf { abs(it) }) <= 1f)
            val level = (rms(l) + rms(r)) / 2
            assertTrue("${k.title} is too quiet ($level)", level > 0.03f)
            assertTrue("${k.title} is too loud ($level)", level < 0.35f)
            assertTrue("${k.title} is silent when you tap it", rms(l, 0, fs.toInt()) + rms(r, 0, fs.toInt()) > 0.03f)
        }
    }

    @Test fun aHeartBeatsOnceASecond() {
        val (l, _) = NoiseSynth.renderStereo(NoiseSynth.Kind.HEARTBEAT, (fs * 12).toInt(), fs, 3)
        val p = period(envelope(l, 0.02), 20, 150)
        assertEquals("heartbeat repeats every ${p.first * 0.02} s", 1.0, p.first * 0.02, 0.04)
        assertTrue(p.second > 0.6f)
    }

    @Test fun wavesSwellAndDrawBack() {
        val (l, _) = NoiseSynth.renderStereo(NoiseSynth.Kind.OCEAN, (fs * 30).toInt(), fs, 5)
        val e = envelope(l, 1.0)
        assertTrue("the sea should rise and fall, not hiss evenly", e.max() / max(0.001f, e.min()) > 2.5f)
    }

    @Test fun theTrainClicksOverTheJoints() {
        val (l, _) = NoiseSynth.renderStereo(NoiseSynth.Kind.TRAIN, (fs * 14).toInt(), fs, 11)
        val hp = FloatArray(l.size - 1) { l[it + 1] - l[it] }
        val p = period(envelope(hp, 0.01), 50, 250)
        assertEquals("carriage rhythm ${p.first * 0.01} s", 0.86, p.first * 0.01, 0.05)
    }

    @Test fun cricketsChirpHighFromTheFirstSecond() {
        val (c, _) = NoiseSynth.renderStereo(NoiseSynth.Kind.CRICKETS, fs.toInt(), fs, 2)
        val (b, _) = NoiseSynth.renderStereo(NoiseSynth.Kind.BROWN, fs.toInt(), fs, 2)
        assertTrue("crickets should be bright chirps, not a rumble", brightness(c) > brightness(b) * 1.5f)
    }

    @Test fun natureIsWideStereoAndTheHeartSitsInTheMiddle() {
        val rain = NoiseSynth.renderStereo(NoiseSynth.Kind.RAIN, (fs * 2).toInt(), fs, 1)
        assertTrue("rain should come from all around", abs(correlation(rain.first, rain.second)) < 0.2f)
        val heart = NoiseSynth.renderStereo(NoiseSynth.Kind.HEARTBEAT, (fs * 2).toInt(), fs, 1)
        assertTrue("a heartbeat sits in the middle", correlation(heart.first, heart.second) > 0.6f)
    }

    @Test fun tonesAreTonesAndNoiseIsNoise() {
        val white = brightness(NoiseSynth.renderStereo(NoiseSynth.Kind.WHITE, (fs * 2).toInt(), fs, 4).first)
        for (k in listOf(NoiseSynth.Kind.BOWL, NoiseSynth.Kind.PAD, NoiseSynth.Kind.MUSIC_BOX, NoiseSynth.Kind.HEARTBEAT)) {
            assertTrue("${k.title} should be smooth tones", brightness(NoiseSynth.renderStereo(k, (fs * 2).toInt(), fs, 4).first) < white * 0.35f)
        }
    }

    @Test fun shelvesAreWholeRowsAndMixesAreSmall() {
        val shelved = NoiseSynth.Group.entries.flatMap { it.kinds }
        assertEquals("every sound is on a shelf", NoiseSynth.Kind.entries.toSet(), shelved.toSet())
        assertEquals("no sound is on two shelves", NoiseSynth.Kind.entries.size, shelved.size)
        for (g in NoiseSynth.Group.entries) { assertEquals(0, g.kinds.size % 3); g.kinds.forEach { assertEquals(g, it.group) } }
        assertEquals(0, NoiseSynth.mixes.size % 3)
        assertEquals(NoiseSynth.mixes.size, NoiseSynth.mixes.map { it.id }.toSet().size)
        for (m in NoiseSynth.mixes) {
            assertTrue(m.title, m.layers.size in 2..NoiseSynth.MAX_LAYERS)
            assertEquals(m.title, m.layers.size, m.layers.map { it.first }.toSet().size)
            m.layers.forEach { assertTrue(m.title, it.second > 0 && it.second <= 1) }
        }
        // The iPhone's numbers, so a mix code means the same sounds on both phones.
        assertEquals((0..5).toList(), listOf(NoiseSynth.Kind.WHITE, NoiseSynth.Kind.PINK, NoiseSynth.Kind.BROWN, NoiseSynth.Kind.FAN, NoiseSynth.Kind.RAIN, NoiseSynth.Kind.OCEAN).map { it.ordinal })
        assertEquals(20, NoiseSynth.Kind.ROOF_RAIN.ordinal)
        assertEquals(21, NoiseSynth.Kind.entries.size)
    }

    @Test fun aFullMixStaysUnderControl() {
        val a = NoiseSynth.State(1); val b = NoiseSynth.State(2); val c = NoiseSynth.State(3)
        val x = FloatArray(2); val y = FloatArray(2); val z = FloatArray(2)
        var peak = 0.0
        repeat((fs * 2).toInt()) {
            a.frame(NoiseSynth.Kind.THUNDER, fs, x); b.frame(NoiseSynth.Kind.CAMPFIRE, fs, y); c.frame(NoiseSynth.Kind.TRAIN, fs, z)
            peak = maxOf(peak, abs(tanh((x[0] + y[0] + z[0]).toDouble())), abs(tanh((x[1] + y[1] + z[1]).toDouble())))
        }
        assertTrue(peak < 1)
        // The player's own mix-down: every ready-made mix is heard, never clips.
        for (m in NoiseSynth.mixes) {
            val (l, r) = NoiseSynth.mixDown(m.layers.map { NoiseSynth.Layer(it.first, it.second) }, (fs * 2).toInt(), fs)
            assertTrue(m.title, rms(l) + rms(r) > 0.03f)
            assertTrue(m.title, l.maxOf { abs(it) } <= 1f && r.maxOf { abs(it) } <= 1f)
        }
    }

    @Test fun theLastMixIsRemembered() {
        val mix = listOf(NoiseSynth.Layer(NoiseSynth.Kind.ROOF_RAIN, 0.8), NoiseSynth.Layer(NoiseSynth.Kind.CAMPFIRE, 0.55))
        assertEquals(mix, NoiseSynth.decode(NoiseSynth.encode(mix)))
        assertEquals("20:0.80,11:0.55", NoiseSynth.encode(mix))
        assertEquals(listOf(NoiseSynth.Kind.RAIN, NoiseSynth.Kind.CAMPFIRE, NoiseSynth.Kind.TRAIN),
            NoiseSynth.decode("x,99:0.5,4:2.0,4:0.3,11:0.5,13:0.5,1:0.5").map { it.kind })
        assertEquals(1.0, NoiseSynth.decode("4:2.0").first().level, 0.0)
        assertTrue(NoiseSynth.decode("").isEmpty())
    }

    @Test fun aFourthSoundMakesWayForTheNewOne() {
        var l = emptyList<NoiseSynth.Layer>()
        l = NoiseSynth.toggle(l, NoiseSynth.Kind.RAIN).first
        assertEquals(0.8, l.single().level, 0.0)
        l = NoiseSynth.toggle(l, NoiseSynth.Kind.CAMPFIRE).first
        l = NoiseSynth.toggle(l, NoiseSynth.Kind.WIND).first
        assertEquals(0.55, l.last().level, 0.0)
        val (four, gone) = NoiseSynth.toggle(l, NoiseSynth.Kind.OCEAN)
        assertEquals(NoiseSynth.Kind.RAIN, gone)
        assertEquals(listOf(NoiseSynth.Kind.CAMPFIRE, NoiseSynth.Kind.WIND, NoiseSynth.Kind.OCEAN), four.map { it.kind })
        val (off, none) = NoiseSynth.toggle(four, NoiseSynth.Kind.WIND)
        assertNull(none); assertEquals(2, off.size)
        assertTrue(NoiseSynth.isMix(NoiseSynth.mixes[0].layers.map { NoiseSynth.Layer(it.first, 0.3) }, NoiseSynth.mixes[0]))
    }

    @Test fun soundEventDetectorArmsHoldsAndStops() {
        val d = SoundEventDetector(35.0, 12.0, 0.4, 8.0, 60.0)
        var t = 0.0
        val changes = mutableListOf<SoundEventDetector.Change>()
        fun feed(db: Double, seconds: Double) { var s = 0.0; while (s < seconds) { changes += d.feed(db, t); t += 0.1; s += 0.1 } }
        feed(36.0, 5.0)
        feed(60.0, 0.2)
        feed(36.0, 2.0)
        assertFalse("a 0.2 s click should not start a clip", SoundEventDetector.Change.START in changes)
        feed(60.0, 3.0)
        assertEquals(1, changes.count { it == SoundEventDetector.Change.START })
        assertTrue(d.recording)
        feed(36.0, 5.0)
        assertTrue(d.recording)
        feed(36.0, 4.0)
        assertFalse(d.recording)
        assertEquals(1, d.events.size)
        assertEquals(60.0, d.events[0].peakDB, 0.0)
    }

    @Test fun restNightSummaryByHour() {
        val z = java.time.ZoneId.of("UTC")
        fun at(d: Int, h: Int, m: Int = 0) = java.time.LocalDateTime.of(2026, 11, d, h, m).atZone(z).toInstant().toEpochMilli()
        val clips = listOf(
            RestNight.Clip(at(18, 23, 10), 20.0, 55.0), RestNight.Clip(at(19, 2, 5), 60.0, 62.0), RestNight.Clip(at(19, 2, 40), 45.0, 70.0),
            RestNight.Clip(at(19, 4), 10.0, 50.0), RestNight.Clip(at(17, 3), 999.0, 99.0),
        )
        val sm = RestNight.summary(clips, java.time.LocalDateTime.of(2026, 11, 19, 7, 0), z)!!
        assertEquals(4, sm.count); assertEquals(135.0, sm.seconds, 0.0); assertEquals(70.0, sm.loudestDB, 0.0)
        assertEquals("the 2 am hour had the most noise", 2, sm.busiestHour)
        assertEquals("hours in the order the night runs", listOf(23, 2, 4), sm.byHour.map { it.first })
        assertNull(RestNight.summary(emptyList(), java.time.LocalDateTime.of(2026, 11, 19, 7, 0), z))
    }

    @Test fun bedtimeIsTheNextOneAhead() {
        val now = java.time.LocalDateTime.of(2026, 12, 14, 21, 30)
        assertEquals(java.time.LocalDateTime.of(2026, 12, 14, 22, 0), RestNight.nextBedtime(22, 0, now))
        assertEquals(java.time.LocalDateTime.of(2026, 12, 15, 21, 0), RestNight.nextBedtime(21, 0, now))
    }

    @Test fun aClipIsAPlainWav() {
        val h = Wav.header(22050, 44100)
        assertEquals("RIFF", String(h, 0, 4)); assertEquals("WAVE", String(h, 8, 4)); assertEquals("data", String(h, 36, 4))
        assertEquals(44, h.size)
        val le = Wav.le(shortArrayOf(1, -2))
        assertEquals(listOf<Byte>(1, 0, -2, -1), le.toList())
    }
}

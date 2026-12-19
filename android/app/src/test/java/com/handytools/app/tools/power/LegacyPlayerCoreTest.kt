package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 18 Dec: the phone-free core of the direct old-video player. The colour maths (one I420 picture → screen pixels) and the
 * clock that keeps picture with sound — both proven off the phone, so the player that makes Open instant is covered by a
 * test that runs in plain CI, not only on a device.
 */
class LegacyPlayerCoreTest {

    private fun frame(w: Int, h: Int, y: Int, u: Int, v: Int): ByteBuffer {
        val cw = w / 2; val ch = h / 2
        val buf = ByteBuffer.allocateDirect(w * h + 2 * cw * ch).order(ByteOrder.nativeOrder())
        repeat(w * h) { buf.put(y.toByte()) }
        repeat(cw * ch) { buf.put(u.toByte()) }
        repeat(cw * ch) { buf.put(v.toByte()) }
        buf.position(0)
        return buf
    }

    private fun r(p: Int) = (p shr 16) and 0xFF
    private fun g(p: Int) = (p shr 8) and 0xFF
    private fun b(p: Int) = p and 0xFF
    private fun a(p: Int) = (p shr 24) and 0xFF

    @Test fun blackWhiteAndGrayDecodeToTheRightPixels() {
        val out = IntArray(4)
        // Limited-range black: Y=16, U=V=128.
        Yuv420.i420ToArgb(frame(2, 2, 16, 128, 128), 2, 2, out)
        out.forEach { assertEquals(0xFF, a(it)); assertTrue(r(it) <= 2 && g(it) <= 2 && b(it) <= 2) }
        // Limited-range white: Y=235.
        Yuv420.i420ToArgb(frame(2, 2, 235, 128, 128), 2, 2, out)
        out.forEach { assertEquals(255, r(it)); assertEquals(255, g(it)); assertEquals(255, b(it)) }
        // A neutral gray stays gray (R≈G≈B), not tinted.
        Yuv420.i420ToArgb(frame(2, 2, 126, 128, 128), 2, 2, out)
        out.forEach { assertTrue("r=${r(it)} g=${g(it)} b=${b(it)}", kotlin.math.abs(r(it) - g(it)) <= 2 && kotlin.math.abs(g(it) - b(it)) <= 2) }
    }

    @Test fun colourChannelsLandOnTheRightPixel() {
        // A red-ish chroma (V high) lifts red above blue; a blue-ish chroma (U high) does the opposite.
        val out = IntArray(4)
        Yuv420.i420ToArgb(frame(2, 2, 128, 128, 240), 2, 2, out)
        assertTrue("red not dominant: ${r(out[0])} vs ${b(out[0])}", r(out[0]) > b(out[0]) + 80)
        Yuv420.i420ToArgb(frame(2, 2, 128, 240, 128), 2, 2, out)
        assertTrue("blue not dominant: ${b(out[0])} vs ${r(out[0])}", b(out[0]) > r(out[0]) + 80)
    }

    @Test fun theSoundClockCountsFromFramesPlayed() {
        val c = PlaybackClock()
        assertEquals(0L, c.audioClockUs(0, 48_000))
        assertEquals(1_000_000L, c.audioClockUs(48_000, 48_000))   // 1 s played
        assertEquals(500_000L, c.audioClockUs(24_000, 48_000))
        assertEquals(0L, c.audioClockUs(1000, 0))                   // no rate → no clock, never divide by zero
    }

    @Test fun pictureAheadWaitsExactlyThatLong() {
        val c = PlaybackClock(leadUs = 10_000, lateUs = 120_000)
        val (action, waitUs) = c.decide(frameUs = 1_000_000, clockUs = 500_000)
        assertEquals(PlaybackClock.Action.WAIT, action)
        assertEquals(500_000L, waitUs)
    }

    @Test fun pictureThatIsDueShowsNow() {
        val c = PlaybackClock(leadUs = 10_000, lateUs = 120_000)
        assertEquals(PlaybackClock.Action.SHOW, c.decide(1_000_000, 995_000).first)   // 5 ms early → show
        assertEquals(PlaybackClock.Action.SHOW, c.decide(1_000_000, 1_050_000).first) // 50 ms late, within budget → show
    }

    @Test fun aPictureFarBehindIsDroppedSoSoundKeepsUp() {
        val c = PlaybackClock(leadUs = 10_000, lateUs = 120_000)
        assertEquals(PlaybackClock.Action.DROP, c.decide(1_000_000, 1_200_000).first)
    }
}

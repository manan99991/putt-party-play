package com.handytools.app.tools.findphone

import com.handytools.app.ui.ALL_TOOLS
import com.handytools.app.ui.HomeShelves
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.TimeZone

/**
 * Phone safety (14 Dec, twin of the iPhone's PhoneFinderRecordedTests / VolumeBoostTests / FindNudgeTests /
 * PhoneSafetyCatalogTests). The recorded clips are the iPhone test bundle's own WAVs (made off-device, no real person's
 * audio), read from the repo so both phones are held to exactly the same sounds.
 */
class PhoneSafetyTest {
    private fun clipsDir(): File {
        val candidates = listOf("../../ios/HandyToolsTests/FindPhoneAudio", "../ios/HandyToolsTests/FindPhoneAudio", "ios/HandyToolsTests/FindPhoneAudio")
        return candidates.map { File(it) }.firstOrNull { it.isDirectory } ?: File(candidates[0])
    }

    private fun wav(f: File): Pair<Double, FloatArray> {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val rate = b.getInt(24).toDouble()
        var i = 12
        while (i + 8 <= b.limit()) {
            val id = String(ByteArray(4) { b.get(i + it) }, Charsets.US_ASCII)
            val size = b.getInt(i + 4)
            if (id == "data") {
                val n = minOf(size, b.limit() - i - 8) / 2
                return rate to FloatArray(n) { k -> b.getShort(i + 8 + 2 * k) / 32767f }
            }
            i += 8 + size
        }
        error("no data in ${f.name}")
    }

    @Test fun recordedClapsRingAndHouseholdSoundsDoNot() {
        val clips = clipsDir().listFiles { f -> f.name.startsWith("fp_") && f.name.endsWith(".wav") }?.sortedBy { it.name } ?: emptyList()
        assertTrue("the recorded clips are missing (${clipsDir().absolutePath})", clips.size >= 7)
        for (f in clips) {
            val (rate, x) = wav(f)
            val d = PhoneFinder.Claps(rate)
            var heard = false
            var i = 0
            while (i < x.size) { if (d.feed(x.copyOfRange(i, minOf(x.size, i + 4800)))) heard = true; i += 4800 }
            assertEquals(f.name + if (heard) " rang" else " stayed quiet", f.name.startsWith("fp_ring_"), heard)
        }
    }

    @Test fun p90IsLinearLikeTheBench() {
        assertEquals(9.1, PhoneFinder.p90((1..10).map { it.toDouble() }), 1e-9)
        assertEquals(0.0, PhoneFinder.p90(emptyList()), 0.0)
    }

    @Test fun ringsAtFullFromZeroThenPutsItBack() {
        val b = VolumeBoost()
        assertEquals(7, b.begin(0, 7))
        assertEquals(0, b.end(7))
    }
    @Test fun ringingAgainKeepsTheFirstLevelAndTheirOwnChangeWins() {
        val b = VolumeBoost()
        b.begin(2, 7); b.begin(7, 7)
        assertEquals(2, b.end(7))
        b.begin(3, 7)
        assertNull("they turned it down while it rang", b.end(4))
        assertNull("it never rang", b.end(7))
        b.begin(7, 7)
        assertNull("already at full", b.end(7))
    }

    @Test fun eveningReminderIsAlwaysTheNext8pm() {
        val tz = TimeZone.getTimeZone("America/Chicago")
        val c = java.util.Calendar.getInstance(tz)
        c.clear(); c.set(2026, 11, 14, 9, 0)
        val morning = c.timeInMillis
        c.set(2026, 11, 14, 20, 0)
        val eight = c.timeInMillis
        c.set(2026, 11, 15, 20, 0)
        val tomorrow = c.timeInMillis
        assertEquals(eight, FindNudge.next(morning, tz))
        assertEquals(tomorrow, FindNudge.next(eight, tz))
        assertEquals(tomorrow, FindNudge.next(eight + 3_600_000L, tz))
    }

    @Test fun phoneSafetyIsOffHomeAndStillFoundByItsWords() {
        val t = ALL_TOOLS.firstOrNull { it.route == "findphone" }
        assertNotNull("the tool is gone", t)
        assertEquals("Phone safety", t!!.name)
        for (w in listOf("clap", "whistle", "find phone", "find my phone", "lost phone", "phone safety")) assertTrue("search word $w", w in t.keywords)
        assertFalse("still in Most loved", HomeShelves.mostLoved.any { it.route == "findphone" })
        assertFalse("still in Try something new", HomeShelves.tryNext.any { it.route == "findphone" })
        assertFalse("Most loved still says clap", HomeShelves.mostLoved.any { it.title.contains("clap", ignoreCase = true) })
        assertEquals("Phone safety", HomeShelves.jobName("findphone"))
        assertTrue("not in All helpers", HomeShelves.all.any { "findphone" in it.tools })
    }
}

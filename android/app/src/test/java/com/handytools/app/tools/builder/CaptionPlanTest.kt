package com.handytools.app.tools.builder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionPlanTest {
    /** Made-up speech: 1.2 s of tone, 0.3 s of silence, repeated. */
    private fun speech(seconds: Double, rate: Int = 16000): ShortArray = ShortArray((seconds * rate).toInt()) { i ->
        val t = i.toDouble() / rate
        if (t % 1.5 < 1.2) (Math.sin(2 * Math.PI * 180 * t) * 9000).toInt().toShort() else 0
    }

    @Test fun theSoundIsCutAtQuietMomentsIntoShortStretches() {
        val w = CaptionPlan.windows(speech(12.0), 16000)
        assertTrue(w.toString(), w.size in 3..5)
        for ((a, b) in w) assertTrue("$a–$b", b - a in 2.4..5.05)
        // Each cut lands in a pause (1.2–1.5 s into each 1.5 s beat), never mid-sound.
        for ((_, b) in w.dropLast(1)) assertTrue("cut at $b", b % 1.5 >= 1.15)
        // Silence makes no caption.
        assertEquals(emptyList<Pair<Double, Double>>(), CaptionPlan.windows(ShortArray(16000 * 4), 16000))
    }

    @Test fun wordsShowTwoShortLinesAtATimeForTheirStretch() {
        assertEquals(listOf("Welcome back to the channel,", "today we bake bread"), CaptionPlan.lines("Welcome back to the channel, today we bake bread"))
        val cues = CaptionPlan.cues(listOf(0.0 to 4.0, 4.0 to 8.0), listOf("one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen", null))
        assertEquals(2, cues.size)
        assertEquals(0.0, cues[0].start, 1e-9); assertEquals(2.0, cues[0].end, 1e-9); assertEquals(4.0, cues[1].end, 1e-9)
        assertTrue(cues.all { it.text.lines().size <= 2 && it.text.lines().all { l -> l.length <= 32 } })
    }
}

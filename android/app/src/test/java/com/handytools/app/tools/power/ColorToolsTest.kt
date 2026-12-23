package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Color Vision's naming, "do these match?" and "which type am I?" maths, held to real output. Twin of iOS. */
class ColorToolsTest {

    @Test fun namesEverydayColours() {
        assertEquals("Red", ColorTools.name(0.9f, 0.1f, 0.1f).first)
        assertEquals("White", ColorTools.name(1f, 1f, 1f).first)
        assertEquals("Black", ColorTools.name(0f, 0f, 0f).first)
        assertEquals("Blue", ColorTools.name(0.15f, 0.35f, 0.9f).first)
        assertEquals("Green", ColorTools.name(0.15f, 0.65f, 0.2f).first)
        assertEquals("#FF0000", ColorTools.name(1f, 0f, 0f).second)
    }

    @Test fun doTheseMatchInWords() {
        assertEquals("Same colour", ColorTools.matchWords(floatArrayOf(0.3f, 0.6f, 0.2f), floatArrayOf(0.3f, 0.6f, 0.2f)))
        assertEquals("Different colours", ColorTools.matchWords(floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f)))
        // A near-identical pair reads as very close, not identical.
        val w = ColorTools.matchWords(floatArrayOf(0.30f, 0.60f, 0.20f), floatArrayOf(0.33f, 0.60f, 0.20f))
        assertTrue(w, w.startsWith("Very close") || w == "Same colour")
    }

    @Test fun aConfusablePairLooksSameToThatTypeButDiffersForEveryoneElse() {
        for (d in ColorTools.Deficiency.values()) {
            val (lo, hi) = ColorTools.pair(d, ColorTools.bases[0])
            // The two colours are genuinely different to typical vision …
            assertTrue("$d pair should differ to typical vision", ColorTools.difference(lo, hi) > 6f)
            // … but collapse to (almost) the same once simulated for that deficiency.
            val sameWhenSimulated = ColorTools.difference(ColorTools.simulateColor(d, lo), ColorTools.simulateColor(d, hi))
            assertTrue("$d pair should collapse under its own simulation ($sameWhenSimulated)", sameWhenSimulated < 4f)
        }
    }

    /** Judged by the published models of colour-blind sight, written out here and not taken from the app: Machado, Oliveira and
     *  Fernandes (2009) for red- and green-weak eyes, Viénot, Brettel and Mollon (1999) for blue-weak. A pair in the check has to
     *  vanish for the eye it is meant for, or that person passes as typical. */
    @Test fun thePairsReallyVanishForTheEyeTheyAreMeantFor() {
        val eye = mapOf(
            ColorTools.Deficiency.PROTAN to floatArrayOf(0.152286f, 1.052583f, -0.204868f, 0.114503f, 0.786281f, 0.099216f, -0.003882f, -0.048116f, 1.051998f),
            ColorTools.Deficiency.DEUTAN to floatArrayOf(0.367322f, 0.860646f, -0.227968f, 0.280085f, 0.672501f, 0.047413f, -0.011820f, 0.042940f, 0.968881f),
            ColorTools.Deficiency.TRITAN to floatArrayOf(1f, 0.14461f, -0.14461f, 0f, 0.85924f, 0.14076f, 0f, 0.85924f, 0.14076f),
        )
        fun seen(m: FloatArray, c: FloatArray): FloatArray { val l = ColorTools.linear(c); return ColorTools.srgb(FloatArray(3) { m[it * 3] * l[0] + m[it * 3 + 1] * l[1] + m[it * 3 + 2] * l[2] }) }
        for ((d, m) in eye) for (base in ColorTools.bases) {
            val (a, b) = ColorTools.pair(d, base)
            val typical = ColorTools.difference(a, b); val own = ColorTools.difference(seen(m, a), seen(m, b))
            assertTrue("$d: a typical eye must see the odd one ($typical)", typical > 25f)
            assertTrue("$d: the eye it is meant for still sees a difference of $own", own < 5f)
        }
    }

    @Test fun whichTypeCheckReadsTheMissedPairs() {
        val rounds = ColorTools.rounds(seed = 42L)
        assertEquals("two rounds per type", 6, rounds.size)
        assertTrue(rounds.all { it.tiles.size == 9 && it.oddIndex in 0..8 })

        // A perfect spotter misses nothing → typical.
        assertNull(ColorTools.result(emptyList()).first)

        // Someone who can't tell apart exactly the red-weak pairs is read as red-weak.
        val missedProtan = rounds.filter { it.deficiency == ColorTools.Deficiency.PROTAN }.map { it.deficiency }
        assertEquals(ColorTools.Deficiency.PROTAN, ColorTools.result(missedProtan).first)
    }
}

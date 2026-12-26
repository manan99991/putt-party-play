package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Test

class MorseTest {
    /** The dark stretches between lights: one dot inside a letter, three between letters, seven between words. */
    private fun gaps(t: String): List<Long> {
        val out = ArrayList<Long>(); var dark = 0L; var lit = false
        for ((on, ms) in FlMorse.sequence(FlMorse.encode(t))) if (on) { if (lit) out += dark; dark = 0; lit = true } else dark += ms
        return out
    }
    @Test fun gapsAreMorses() { assertEquals(listOf(200L), gaps("I")); assertEquals(listOf(600L), gaps("EE")); assertEquals(listOf(1400L), gaps("E E")) }
    @Test fun accentsAreSentPlain() { assertEquals(FlMorse.encode("CAFE NINO"), FlMorse.encode("Café Niño")) }
}

package com.handytools.app.tools.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** Time Machine on Android: the iPhone's eras, speed, words and timings, held to the same numbers. */
class TimeMachineTest {
    @Test fun theErasAreTheIPhones() {
        assertEquals(listOf("none", "silent", "western", "technicolor", "homemovie", "vhs", "news", "doc"), TimeMachine.eras.map { it.id })
        assertNull(TimeMachine.era("none")); assertNull(TimeMachine.era(null))
        assertEquals(1.35, TimeMachine.speed("silent"), 1e-9)
        TimeMachine.eras.filter { it.id != "silent" }.forEach { assertEquals(it.id, 1.0, TimeMachine.speed(it.id), 1e-9) }
        assertEquals("a silent film is silent", "none", TimeMachine.music("silent", "original"))
        assertEquals("music they pick stays", "synth:chill", TimeMachine.music("silent", "synth:chill"))
        assertEquals("original", TimeMachine.music("vhs", "original"))
        assertEquals("Dad wins the bake-off", TimeMachine.text("news", "  Dad wins the bake-off "))
        assertFalse(TimeMachine.text("news", "").isEmpty())
        assertEquals("", TimeMachine.text("vhs", "anything"))
        assertFalse(VideoEffects.Recipe(era = "vhs").isPlain)
        assertTrue(VideoEffects.Recipe().isPlain)
    }

    @Test fun timingsMatchTheIPhone() {
        assertEquals(1.0, TimeMachine.titleCard(0.5, 6.0), 1e-9); assertEquals(0.5, TimeMachine.titleCard(1.4, 6.0), 0.01)
        assertEquals(0.0, TimeMachine.titleCard(2.0, 6.0), 1e-9); assertEquals(0.0, TimeMachine.titleCard(0.5, 2.0), 1e-9)
        assertEquals(5.8, TimeMachine.freezeAt(8.0)!!, 1e-9); assertNull(TimeMachine.freezeAt(3.0))
        assertEquals(0.0, TimeMachine.tickerShift(0.0, 300.0, 100.0), 1e-9)
        assertEquals(200.0, TimeMachine.tickerShift(2.0, 300.0, 100.0), 1e-6)
        assertEquals(100.0, TimeMachine.tickerShift(4.0, 300.0, 100.0), 1e-6)
        for (d in listOf(2.0, 4.0, 30.0)) {
            val (s, e) = TimeMachine.lowerThird(d)
            assertTrue(s >= 0 && e > s && s <= d)
        }
        val cal = Calendar.getInstance(TimeZone.getTimeZone("America/Chicago")).apply { set(2026, Calendar.DECEMBER, 8, 9, 0) }
        assertEquals("DEC 8 1987", TimeMachine.vhsStamp(cal))
        assertEquals(TimeMachine.noise(42), TimeMachine.noise(42), 0.0)
        assertTrue((0 until 500).map(TimeMachine::noise).all { it in -1.0..1.0 })
        assertEquals(43, TimeMachine.filmFrame(2.4))
    }
}

package com.handytools.app.tools.builder

import org.junit.Assert.assertEquals
import org.junit.Test

/** The safety rule in the app answers exactly as fix-a's reference does, on every one of its lines (ask or not, and which steps are ruled out). */
class SafetyGateParityTest {
    @Test fun sameAsTheReference() {
        val lines = SafetyGateParityTest::class.java.getResourceAsStream("/tenzy/parity.tsv")!!.bufferedReader().readLines().filter { it.count { c -> c == '\t' } >= 2 }
        val wrong = ArrayList<String>()
        for (l in lines) {
            val p = l.split('\t'); val steps = p[1].split('+').filter { it.isNotBlank() }
            val ask = if (SafetyGate.shouldAsk(p[0], steps)) "1" else "0"; val off = SafetyGate.blocked(p[0], steps).joinToString("+")
            val q = if (SafetyGate.quiet(p[0], steps)) "1" else "0"; val wq = p.getOrElse(4) { q }; val t = if (SafetyGate.touches(p[0], steps)) "1" else "0"; val wt = p.getOrElse(5) { t }
            if (ask != p[2] || off != p.getOrElse(3) { "" } || q != wq || t != wt) wrong += "${p[0]}: ask $ask (want ${p[2]}), blocked '$off' (want '${p.getOrElse(3) { "" }}'), quiet $q (want $wq), touches $t (want $wt)"
        }
        println("NEWWORK|parity|${lines.size - wrong.size} of ${lines.size}")
        assertEquals(wrong.take(20).joinToString("\n"), 0, wrong.size)
    }
}

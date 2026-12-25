package com.handytools.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.builder.Describe
import com.handytools.app.tools.builder.SafetyGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The safety rule on the phone answers exactly like the reference, on every line (it once crashed there on a pattern flag Android doesn't have). */
@RunWith(AndroidJUnit4::class)
class SafetyGateOnDeviceTest {
    @Test fun sameAsTheReferenceOnThePhone() {
        val lines = InstrumentationRegistry.getInstrumentation().context.assets.open("parity.tsv").bufferedReader().readLines().filter { it.count { c -> c == '\t' } >= 2 }
        val wrong = ArrayList<String>()
        for (l in lines) {
            val p = l.split('\t'); val steps = p[1].split('+').filter { it.isNotBlank() }
            val ask = if (SafetyGate.shouldAsk(p[0], steps)) "1" else "0"; val off = SafetyGate.blocked(p[0], steps).joinToString("+")
            val q = if (SafetyGate.quiet(p[0], steps)) "1" else "0"; val wq = p.getOrElse(4) { q }; val t = if (SafetyGate.touches(p[0], steps)) "1" else "0"; val wt = p.getOrElse(5) { t }
            if (ask != p[2] || off != p.getOrElse(3) { "" } || q != wq || t != wt) wrong += "${p[0]}: ask $ask (want ${p[2]}), blocked '$off' (want '${p.getOrElse(3) { "" }}'), quiet $q (want $wq), touches $t (want $wt)"
        }
        Log.i("NEWWORK", "NEWWORK|parity on the phone|${lines.size - wrong.size} of ${lines.size}"); wrong.take(15).forEach { Log.i("NEWWORK", "NEWWORK|parity wrong|$it") }
        assertEquals(0, wrong.size)
        assertTrue(Describe.read("make my photo smaller and keep the location") != null)
    }
}

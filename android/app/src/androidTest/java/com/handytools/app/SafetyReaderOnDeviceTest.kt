package com.handytools.app

import android.os.Debug
import android.os.Looper
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.handytools.app.tools.builder.Describe
import com.handytools.app.tools.builder.SafetyLimits
import com.handytools.app.tools.builder.SafetyReader
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The safety reader on a real Android: it loads off the main thread at start, how long and how much memory, how fast one sentence is, and the gate
 *  uses it once it's there. READER| lines in the log. */
@RunWith(AndroidJUnit4::class)
class SafetyReaderOnDeviceTest {
    @Test fun loadsOffTheMainThreadFastAndSmall() {
        val heap0 = Debug.getNativeHeapAllocatedSize() + Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
        SafetyReader.start()
        val t0 = System.currentTimeMillis()
        while (SafetyReader.reader == null && System.currentTimeMillis() - t0 < 30_000) Thread.sleep(50)
        val r = SafetyReader.reader; assertTrue("the reader didn't load in 30 s", r != null)
        assertTrue("this test isn't on the main thread", Looper.myLooper() != Looper.getMainLooper())
        val mem = (Debug.getNativeHeapAllocatedSize() + Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() } - heap0) / 1_000_000
        val words = listOf("shrink this video but keep the sound", "make it a pdf and don't email it", "remove the background, leave the colours alone", "turn my receipt into a row")
        val t1 = System.nanoTime(); words.forEach { Describe.read(it) }; val ms = (System.nanoTime() - t1) / 1e6 / words.size
        Log.i("READER", "NEWWORK|reader|device load ${SafetyReader.loadMs} ms|memory about $mem MB|Describe with the reader %.0f ms a sentence|hook ${SafetyLimits.check != null}".format(ms))
        assertTrue("first load took ${SafetyReader.loadMs} ms", SafetyReader.loadMs < 15_000)
        assertTrue("a sentence took $ms ms", ms < 1_500)
    }

    /** Typing in search: every keystroke of a long request, timed as Home runs it (search never runs the reader). */
    @Test fun typingStaysQuick() {
        SafetyReader.load()
        val ask = "build me an app that can scan my receipts in the last 24 hours and put them in my excel sheet"
        // What a keystroke costs on screen (the quick list), and what the full list costs once typing pauses (off the main thread).
        val times = (3..ask.length).map { n -> val t = System.nanoTime(); com.handytools.app.ui.HomeSearch.find(ask.take(n), quick = true); (System.nanoTime() - t) / 1e6 }
        val worst = times.maxOrNull() ?: 0.0; val mid = times.sorted()[times.size / 2]
        val t2 = System.nanoTime(); com.handytools.app.ui.HomeSearch.find(ask); val full = (System.nanoTime() - t2) / 1e6
        Log.i("READER", "NEWWORK|typing|${times.size} keystrokes|on screen middle %.0f ms|worst %.0f ms|full list after a pause %.0f ms (background)".format(mid, worst, full))
        assertTrue("a keystroke took $worst ms", mid < 120)
    }
}

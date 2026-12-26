package com.handytools.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The 90 seconds that weren't ready for Social Video after ten minutes (24 Dec): slow, or stuck? It's watched until it's done, and may never stand still. */
@RunWith(AndroidJUnit4::class)
class LongVideoOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    @Before fun up() { h = Hands() }
    @After fun down() { h.close() }
    @Test fun ninetySecondsKeepMovingAndFinish() {
        val f = File(h.room, "long.mp4").also { o -> inst.context.assets.open("tools-a/long.mp4").use { i -> o.outputStream().use { i.copyTo(it) } } }
        h.offer = listOf(f); h.open("post"); h.tap("Choose a video")
        val start = System.currentTimeMillis(); var last = ""; var since = start; val told = StringBuilder(); var done = false
        while (!done && System.currentTimeMillis() - start < 70 * 60_000L) {
            Thread.sleep(5_000); done = h.says("Ready for TikTok")   // the words over the finished video ("ready for every app" is on the page from the start)
            // What's on the page, and how much has been written: either moving counts.
            val page = h.ui.findObjects(androidx.test.uiautomator.By.text(java.util.regex.Pattern.compile("(?s).*(\\d+ ?%|left|so far).*"))).firstOrNull()?.text.orEmpty()
            val now = page + "/" + h.ctx.cacheDir.walkTopDown().filter { it.extension == "mp4" }.sumOf { it.length() }
            if (now != last) { last = now; since = System.currentTimeMillis() }
            val at = (System.currentTimeMillis() - start) / 1000
            if (at / 60 != (at - 5) / 60) { told.append("${at / 60} min $now; "); android.util.Log.i("NEWWORK", "NEWWORK|ninety seconds|${at / 60} min: $now") }
            assertTrue("stood still for four minutes at $last: $told", System.currentTimeMillis() - since < 4 * 60_000L)
        }
        android.util.Log.i("NEWWORK", "NEWWORK|ninety seconds|done=$done after ${(System.currentTimeMillis() - start) / 1000} s; $told"); Thread.sleep(2500); h.shot("ninety-done"); assertTrue("finished: $told", done)
        // Finished is plain to see, and so is what comes next, without moving the page.
        val low = h.ui.displayHeight - 130; for (w in listOf("Ready for TikTok", "Caption (copied")) assertTrue("'$w' is on the screen", h.says(w) && (h.ui.findObject(androidx.test.uiautomator.By.textContains(w))?.visibleBounds?.bottom ?: 9999) <= low)
        assertTrue("the way to post it is on the screen", listOf("Post on", "Get TikTok", "isn't on this phone").any(h::says))
    }
}

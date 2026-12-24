package com.handytools.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.sticker.StickerSession
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 24 Dec: once, under Compose's test tool, a sticker was cut out and its page stood still at "Cutting out your stickers… 0:01". The same job ten times with a finger only. */
@RunWith(AndroidJUnit4::class)
class StickerManyOnDeviceTest {
    private lateinit var h: Hands; private val inst = InstrumentationRegistry.getInstrumentation()
    @Before fun up() { h = Hands() }
    @After fun down() { h.close() }
    private fun asset(n: String) = File(h.room, n).also { o -> inst.context.assets.open("tools-b/$n").use { i -> o.outputStream().use { i.copyTo(it) } } }
    @Test fun tenTimesWithoutTheTestTool() {
        for (go in 1..10) {
            val end = System.currentTimeMillis() + 60_000; while (StickerSession.cutting && System.currentTimeMillis() < end) Thread.sleep(200)
            inst.runOnMainSync { StickerSession.reset() }; h.offer = listOf(asset(if (go % 2 == 0) "person.jpg" else "cat.jpg")); h.open("sticker"); h.tap("Choose photos||Choose a photo||Choose photo")
            val from = System.currentTimeMillis(); while (StickerSession.subjects.isEmpty() && StickerSession.error == null && System.currentTimeMillis() - from < 240_000) Thread.sleep(100)
            assertTrue("cut out, time $go: ${StickerSession.error}", StickerSession.subjects.isNotEmpty()); val cut = System.currentTimeMillis()
            if (!h.until(20, "Share sticker||Add to WhatsApp")) { Shots.save("sticker-stood-still"); throw AssertionError("time $go: cut out, and after 20 seconds the page doesn't show it") }
            android.util.Log.i("NEWWORK", "NEWWORK|sticker with a finger|$go of 10: cut in ${cut - from} ms, shown ${System.currentTimeMillis() - cut} ms later")
        }
    }
}

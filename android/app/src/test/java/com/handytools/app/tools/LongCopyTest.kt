package com.handytools.app.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** 25 Dec: Copy did nothing on a long result. A text that fits goes as text; a longer one as a text file, and the file holds every character. */
class LongCopyTest {
    private val hourOfTalk = (1..9000).joinToString(" ") { "word$it, and then — “quoted” émoji 🙂 नमस्ते 日本語" }

    @Test fun aShortTextIsCopiedAsText() {
        assertEquals(LongCopy.Way.TEXT, LongCopy.way("Keep only the first 10 seconds"))
        assertEquals(LongCopy.Way.TEXT, LongCopy.way("x".repeat(LongCopy.FITS)))
    }

    @Test fun aLongTextIsCopiedWholeAsAFile() {
        assertTrue(hourOfTalk.length > LongCopy.FITS)
        assertEquals(LongCopy.Way.FILE, LongCopy.way(hourOfTalk))
        val dir = Files.createTempDirectory("copy").toFile()
        val f = LongCopy.write(dir, hourOfTalk)
        assertEquals("every character is there, in order", hourOfTalk, f.readText(Charsets.UTF_8))
        // The next copy replaces it, so the paste is always the latest.
        assertEquals("second", LongCopy.write(dir, "second").readText()); assertEquals(1, dir.listFiles()!!.size)
    }

    /** What fits in one clipboard message: two bytes a character, well under Android's 1 MB. */
    @Test fun whatGoesAsTextAlwaysFits() = assertTrue(LongCopy.FITS * 2 < 1_000_000 / 2)
}

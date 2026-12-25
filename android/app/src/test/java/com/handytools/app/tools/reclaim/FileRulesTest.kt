package com.handytools.app.tools.reclaim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Free up space › Files: what counts as big or old, and when a copy is worth keeping (the iPhone's FileRulesTests, on Android). */
class FileRulesTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L
    @Test fun whatCountsAndWhen() {
        assertEquals(FileRules.Kind.VIDEO, FileRules.kind("MOV", 30_000_000, now, now)); assertNull(FileRules.kind("mov", 10_000_000, now, now))
        assertEquals(FileRules.Kind.PDF, FileRules.kind("pdf", 2_000_000, null, now)); assertNull(FileRules.kind("pdf", 1_999_999, null, now))
        assertEquals(FileRules.Kind.AUDIO, FileRules.kind("m4a", 5_000_000, null, now))
        assertEquals(FileRules.Kind.OLD, FileRules.kind("zip", 2_000_000, now - 91 * day, now))
        assertNull(FileRules.kind("zip", 2_000_000, now - 30 * day, now)); assertNull(FileRules.kind("zip", 2_000_000, null, now))
    }
    @Test fun worthIt() {
        assertTrue(FileRules.worthIt(10_000_000, 7_000_000)); assertFalse(FileRules.worthIt(10_000_000, 9_000_000)); assertFalse(FileRules.worthIt(1_000_000, 750_000)); assertFalse(FileRules.worthIt(1_000, 0))
    }
    @Test fun speech() {
        assertTrue(FileRules.isSpeech(1, 44_100, "a.m4a")); assertTrue(FileRules.isSpeech(2, 44_100, "Meeting notes.m4a")); assertFalse(FileRules.isSpeech(2, 44_100, "Song.m4a"))
    }
}

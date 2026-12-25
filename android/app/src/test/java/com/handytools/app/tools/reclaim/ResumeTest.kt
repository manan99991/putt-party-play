package com.handytools.app.tools.reclaim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 25 Dec: Free up space started afresh after a permission was changed in Settings. Where they were comes back: the step, the tab, the list and every tick. */
class ResumeTest {
    private val now = 1_800_000_000_000L
    private val was = Resume.Was("picking", tab = 2, open = "similar", ticked = listOf("content://media/1", "content://media/7", "content://media/9"), at = now - 5 * 60_000L)

    @Test fun whatWasThereComesBack() = assertEquals(was, Resume.read(Resume.write(was), now))

    @Test fun onlyForAnHour() {
        assertNull(Resume.read(Resume.write(was.copy(at = now - Resume.KEEP_MS - 1)), now))
        assertNull("a clock set back", Resume.read(Resume.write(was.copy(at = now + 60_000L)), now))
        assertNull(Resume.read(null, now)); assertNull(Resume.read("not json", now)); assertNull(Resume.read(Resume.write(was.copy(stage = "")), now))
    }

    @Test fun ticksStayOnWhatIsStillThere() {
        val found = listOf("content://media/9", "content://media/3", "content://media/1")
        assertEquals("in the new scan's order; 7 was deleted since", listOf("content://media/9", "content://media/1"), Resume.ticks(was.ticked, found))
        assertEquals(emptyList<String>(), Resume.ticks(emptyList(), found))
    }
}

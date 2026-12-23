package com.handytools.app

import com.handytools.app.tools.builder.OwnReminders.Reminder
import com.handytools.app.tools.builder.Schedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetsTest {
    @Test fun theSoonestReminderIsNextAndPastOnesAreNot() {
        val now = 1_798_000_000_000
        val late = Reminder("a", "Later", true, now + 9_000_000, Schedule()); val soon = Reminder("b", "Soon", true, now + 60_000, Schedule()); val gone = Reminder("c", "Gone", true, now - 60_000, Schedule())
        assertEquals("Soon", Widgets.next(listOf(late, gone, soon), now, false)?.title)
        assertNull(Widgets.next(listOf(gone), now, false)); assertNull(Widgets.next(emptyList(), now, false))
    }
}

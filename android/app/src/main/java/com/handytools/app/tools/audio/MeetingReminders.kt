package com.handytools.app.tools.audio

import com.handytools.app.tools.builder.OwnReminders
import com.handytools.app.tools.builder.Schedule
import com.handytools.app.tools.planner.BoardReader
import java.time.LocalDateTime
import java.time.ZoneId

/** A meeting's to-dos as reminders, with who and when where it was said (the iPhone puts them in Reminders). */
internal object MeetingReminders {
    /** At its own time, else 9 in the morning of its day. One with no day, or a day that has gone, is for tomorrow morning: Tenzy's reminders all have a time. */
    fun at(due: String?, now: LocalDateTime): LocalDateTime {
        val (day, timed) = due?.let { BoardReader.whenIn("by $it", now) } ?: (null to false)
        val t = day?.let { if (timed) it else it.toLocalDate().atTime(9, 0) }
        return t?.takeIf { it.isAfter(now) } ?: now.toLocalDate().plusDays(1).atTime(9, 0)
    }

    fun of(actions: List<MeetingDigest.Action>, now: LocalDateTime = LocalDateTime.now(), zone: ZoneId = ZoneId.systemDefault()): List<OwnReminders.Reminder> = actions.map { a ->
        val t = at(a.due, now); val who = a.owner?.takeIf { it != "Me" && it != "Us" }
        // The same to-do twice is one reminder.
        OwnReminders.Reminder("meeting-" + (a.task + who).hashCode(), if (who == null) a.task else "$who: ${a.task}", true, t.atZone(zone).toInstant().toEpochMilli(), Schedule(t.hour, t.minute))
    }.distinctBy { it.id }
}

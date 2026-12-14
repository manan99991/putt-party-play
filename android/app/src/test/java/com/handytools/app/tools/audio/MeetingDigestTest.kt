package com.handytools.app.tools.audio

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Meeting Notes' writing, proven on a real-sounding transcript (the same rules the iPhone's MeetingDigestTests pin). */
class MeetingDigestTest {
    private val meeting = """
        Okay. Hi everyone. So um the main thing today is the kitchen installation for the Harris project.
        The cabinets arrived on Tuesday but two of the doors are scratched, so the supplier needs to replace them.
        Sam will call the supplier about the scratched doors by Friday.
        We agreed to push the countertop install to next week because the templates are not ready.
        Priya, can you send the updated schedule to the client?
        I'll update the budget sheet with the new countertop price tomorrow.
        The electrician confirmed the wiring inspection passed yesterday, which is good news for the installation timeline.
        Maybe I'll look at other suppliers at some point.
        Thanks everyone, bye.
    """.trimIndent()

    @Test fun fillerAndRepeatsComeOut() {
        assertEquals("The plan is ready.", MeetingDigest.clean("um the the plan is ready."))
        assertEquals("So, we ship Friday.", MeetingDigest.clean("so, you know, we we ship Friday."))
        assertTrue(MeetingDigest.isNoise("Okay thanks everyone."))
        assertTrue(MeetingDigest.isNoise("Yeah."))
        assertFalse(MeetingDigest.isNoise("The cabinets arrived on Tuesday but two doors are scratched."))
    }

    @Test fun realCommitmentsBecomeToDosWithWhoAndWhen() {
        val r = MeetingDigest.builtIn(meeting)
        val lines = r.actions.map { it.line }
        assertTrue(lines.toString(), r.actions.any { it.owner == "Sam" && it.task.startsWith("Call the supplier") && it.due == "Friday" })
        assertTrue(lines.toString(), r.actions.any { it.task.startsWith("Send the updated schedule") })
        assertTrue(lines.toString(), r.actions.any { it.owner == "Me" && it.task.startsWith("Update the budget sheet") && it.due == "Tomorrow" })
        assertFalse("a hedged 'maybe I'll' is not a to-do: $lines", r.actions.any { it.task.contains("other suppliers") })
    }

    @Test fun decisionsPointsAndHeadline() {
        val r = MeetingDigest.builtIn(meeting)
        assertEquals(1, r.decisions.size)
        assertTrue(r.decisions[0].contains("countertop"))
        assertTrue(r.points.size in 2..4)
        assertFalse("small talk is never a point", r.points.any { it.startsWith("Thanks") || it.startsWith("Okay") })
        assertTrue(r.headline, r.headline.startsWith("About: "))
        assertTrue(r.headline, r.headline.contains("supplier") || r.headline.contains("installation") || r.headline.contains("countertop"))
    }

    @Test fun emailGreetsTheNamedPeopleAndListsNextSteps() {
        val r = MeetingDigest.builtIn(meeting)
        val (subject, body) = MeetingDigest.email(r, MeetingDigest.people(r), "our meeting")
        assertTrue(subject, subject.startsWith("Recap: "))
        assertTrue(body, body.startsWith("Hi Sam"))
        assertTrue(body, body.contains("Next steps:"))
        assertTrue(body, body.contains("Sam: Call the supplier"))
        assertTrue(body, body.contains("I'll update the budget sheet"))
        assertTrue(body.endsWith("Best,"))
        val none = MeetingDigest.email(MeetingDigest.Result("Meeting notes", listOf("A point."), emptyList(), emptyList(), MeetingDigest.Engine.BUILT_IN), emptyList(), "our meeting")
        assertEquals("Recap: our meeting", none.first)
        assertTrue(none.second.startsWith("Hi all,"))
        assertTrue(none.second.contains("No action items came up"))
    }

    @Test fun modelNotesAreReadAndMerged() {
        val n = MeetingDigest.parse("HEADLINE: Kitchen install\nPOINT: doors scratched\nDECISION: NONE\nACTION: Call the supplier | Sam | Friday\nACTION: Send schedule | - | -\nnonsense line")
        assertEquals("Kitchen install", n.headline)
        assertEquals(listOf("Doors scratched."), n.points)
        assertTrue(n.decisions.isEmpty())
        assertEquals(MeetingDigest.Action("Call the supplier", "Sam", "Friday"), n.actions[0])
        assertNull(n.actions[1].owner)
        assertNull(MeetingDigest.action("Go | - | -"))
        val d = MeetingDigest.dedupeActions(listOf(MeetingDigest.Action("Call the supplier about doors"), MeetingDigest.Action("Call the supplier about the doors", "Sam", "Friday")))
        assertEquals(1, d.size); assertEquals("Sam", d[0].owner); assertEquals("Friday", d[0].due)
    }

    @Test fun onDevicePathMapsThenMerges() = runBlocking {
        var calls = 0
        val r = MeetingDigest.onDevice(meeting, { instructions, _ ->
            calls++
            if (instructions == MeetingDigest.MAP) "POINT: Doors arrived scratched\nACTION: Call the supplier | Sam | Friday"
            else "HEADLINE: Harris kitchen install\nPOINT: Doors arrived scratched\nACTION: Call the supplier | Sam | Friday"
        }) { _, _ -> }
        assertEquals(MeetingDigest.Engine.ON_DEVICE, r!!.engine)
        assertEquals("Harris kitchen install", r.headline)
        assertEquals(2, calls)
        assertNull("no model → null, so the built-in engine is used", MeetingDigest.onDevice(meeting, { _, _ -> null }) { _, _ -> })
    }

    @Test fun longRunOnTranscriptStillSplits() {
        val run = (1..120).joinToString(" ") { "word$it" }
        assertTrue(MeetingDigest.sentences(run).size >= 4)
        assertTrue(MeetingDigest.chunks(meeting, 40).size >= 2)
    }
}

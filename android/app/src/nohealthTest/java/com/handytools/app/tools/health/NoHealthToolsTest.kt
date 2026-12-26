package com.handytools.app.tools.health

import com.handytools.app.BuildConfig
import com.handytools.app.tools.builder.ChainTemplates
import com.handytools.app.tools.notice.OldMedicines
import com.handytools.app.tools.thinking.ThinkBrain
import com.handytools.app.tools.untangle.DayPlan
import com.handytools.app.ui.ALL_TOOLS
import com.handytools.app.ui.HomeSearch
import com.handytools.app.ui.HomeShelves
import com.handytools.app.ui.SEARCHABLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** The build everyone gets has no health tool, says so when asked for one, and still does the ordinary job next to it. */
class NoHealthToolsTest {
    private val ids = setOf("medreminder", "daydiary", "daydiary-month", "rest")

    @Test fun theFlagIsOff() { assertFalse(HealthTools.ON); assertFalse(BuildConfig.HEALTH_TOOLS) }

    @Test fun noListHasOne() {
        val everywhere = ALL_TOOLS.map { it.route } + SEARCHABLE.map { it.route } + HomeShelves.all.flatMap { it.tools } + HomeShelves.jobNames.keys +
            HomeShelves.tryNext.map { it.route } + HomeShelves.mostLoved.map { it.route }
        assertEquals(emptySet<String>(), everywhere.toSet() intersect ids)
        assertEquals("an old link to one goes Home", ids, HealthTools.gone)
        val words = Regex("\\b(medicines?|medication|pills?|doses?|sleep|snor|mood|diary|bedtime|doctor|calories|allergen)", RegexOption.IGNORE_CASE)
        val said = SEARCHABLE.map { "${it.route}: ${it.name} ${it.blurb} ${it.about} ${it.keywords}" } + HomeShelves.all.map { it.line } + HomeShelves.jobNames.values +
            HomeShelves.tryNext.map { it.title + it.why } + ChainTemplates.all.map { c -> c.name + c.steps.joinToString { it.block.title + it.block.blurb } }
        assertEquals(emptyList<String>(), said.filter { words.containsMatchIn(it) })
        for (q in listOf("medicine", "pill reminder", "mood diary", "sleep sounds", "white noise", "snoring"))
            assertTrue(q, HomeSearch.find(q).none { it is HomeSearch.Hit.Tool && it.tool.route in ids })
    }

    @Test fun askingForOneGetsAPlainNotYet() {
        for (q in listOf("remind me to take my pills at 8am", "Remind me every day at 9 to take my blood pressure medicine", "medicine reminder", "pills", "track my medication",
            "give mum her tablets at 6pm", "did I take my vitamins", "scan my pill bottle and remind me to take my dose", "medication tracker", "tell me when to refill my prescription pills"))
            assertEquals(q, NotYet.MEDICINES, NotYet.of(q))
        for (q in listOf("mood diary", "track my mood", "keep a diary", "log how I feel every evening", "mood tracker", "private journal")) assertEquals(q, NotYet.MOOD, NotYet.of(q))
        for (q in listOf("sleep sounds", "play rain sounds", "white noise", "record my snoring", "help me fall asleep", "record me sleeping", "sleep timer", "music to sleep"))
            assertEquals(q, NotYet.SLEEP, NotYet.of(q))
    }

    @Test fun ordinaryRequestsStillWork() {
        for (q in listOf("take a photo of my pills and share it", "remind me to pick up my prescription at 5", "remind me to buy medicine tomorrow", "shrink a photo under 1 MB", "take a photo, read the words, translate to Spanish",
            "remove the snoring from this recording", "add ocean sounds to my video", "remind me to call the doctor at 3", "turn this tablet screenshot into a PDF", "remind me to put the bins out before bed",
            "translate this medicine label", "take the first page and send it", "find a pharmacy", "organize expenses into Excel", "remind me every Monday to put the bins out"))
            assertNull(q, NotYet.of(q))
        assertNull("with the tools in, nothing is 'not yet'", NotYet.of("sleep sounds", on = true))
    }

    @Test fun planMyDayGivesNoHealthAdvice() {
        val p = DayPlan.make("Shower, groceries, buy medicine, office work, not feeling well", DayPlan.Detail.DETAILED, start = LocalDateTime.of(2026, 12, 23, 9, 0))
        assertEquals("a lighter day", DayPlan.Energy.LOW, p.energy); assertNull(p.careNote)
        val all = (p.steps.flatMap { listOf(it.title, it.why, it.feel) + it.substeps + it.items } + p.encouragement).joinToString("\n") + DayPlan.text(p)
        assertFalse(all, Regex("unwell|pharmac|symptom|doctor|breath|feel better|your body", RegexOption.IGNORE_CASE).containsMatchIn(all))
        assertTrue("what they wrote is still a step", p.steps.any { it.title == "Buy medicine" })
        assertFalse(ThinkBrain.themes.any { it.name.contains("Health") })
    }

    @Test fun aSavedListReadsInPlainWords() {
        val json = """{"meds":[
            {"id":"a","name":"Metformin","dose":"1 tablet","note":"with food","pattern":"daily","times":[{"hour":20,"minute":0},{"hour":8,"minute":0}],"supply":12},
            {"id":"b","name":"Vitamin D","dose":"","note":"","pattern":"weekdays","times":[{"hour":9,"minute":30}],"weekdays":[1,2,6]},
            {"id":"c","name":"Drops","dose":"2 drops","pattern":"everyHours","everyHours":6,"firstHour":8,"lastHour":20,"paused":true},
            {"id":"d","name":"  "}],"log":[]}"""
        val l = OldMedicines.parse(json, false)
        assertEquals(listOf("Metformin", "Vitamin D", "Drops"), l.map { it.name })
        assertEquals(listOf("1 tablet", "Every day, 8:00 AM, 8:00 PM", "with food", "12 left when last counted"), l[0].lines)
        assertEquals(listOf("Mon, Fri, Sun 9:30 AM"), l[1].lines)
        assertEquals(listOf("2 drops", "Every 6 h, 8:00 AM – 8:00 PM", "Paused"), l[2].lines)
        val t = OldMedicines.text(l)
        for (w in listOf("Metformin", "8:00 AM, 8:00 PM", "with food", "Vitamin D", "no longer sends reminders")) assertTrue(w, t.contains(w))
    }
}

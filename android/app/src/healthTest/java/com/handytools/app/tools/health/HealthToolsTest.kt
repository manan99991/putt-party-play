package com.handytools.app.tools.health

import com.handytools.app.BuildConfig
import com.handytools.app.ui.ALL_TOOLS
import com.handytools.app.ui.HomeSearch
import com.handytools.app.ui.HomeShelves
import com.handytools.app.ui.SEARCHABLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Medicine Reminders, Mood Diary and Sleep Sounds are in this build, in every list a person finds a tool by. (NoHealthToolsTest is the other way round.) */
class HealthToolsTest {
    private val ids = listOf("medreminder", "daydiary", "rest")

    @Test fun theFlagIsOn() { assertTrue(HealthTools.ON); assertTrue(BuildConfig.HEALTH_TOOLS); assertEquals(emptySet<String>(), HealthTools.gone) }

    @Test fun everyListHasAllThree() {
        for (id in ids) {
            assertEquals("$id in the tools", 1, ALL_TOOLS.count { it.route == id }); assertEquals("$id in search", 1, SEARCHABLE.count { it.route == id })
            assertEquals("$id on one shelf", 1, HomeShelves.all.count { id in it.tools }); assertTrue("$id has a name on Home", HomeShelves.jobNames[id].orEmpty().isNotBlank())
        }
        assertTrue(HomeShelves.tryNext.any { it.route == "rest" })
        for ((q, id) in listOf("medicine" to "medreminder", "pills" to "medreminder", "medication" to "medreminder", "mood diary" to "daydiary", "journal" to "daydiary", "sleep sounds" to "rest", "white noise" to "rest"))
            assertTrue(q, HomeSearch.find(q).any { it is HomeSearch.Hit.Tool && it.tool.route == id })
        assertTrue("found by its old words", HomeSearch.find("hearing").any { it is HomeSearch.Hit.Tool && it.tool.route == "hearing" })
    }

    @Test fun nothingSaysNotYet() {
        for (q in listOf("remind me to take my pills at 8am", "medicine reminder", "mood diary", "track my mood", "sleep sounds", "white noise")) assertNull(q, NotYet.of(q))
    }

    @Test fun otherToolsMentionThemAndTheNoteIsThere() {
        assertTrue(ALL_TOOLS.single { it.route == "brief" }.about.contains("your medicines")); assertTrue(HealthTools.summaryFrom.contains("Medicine Reminders"))
        assertTrue(HealthTools.privacyNote!!.second.contains("not a medical device")); assertTrue(HealthTools.privacyMic.contains("night recorder"))
        assertTrue(HealthTools.amplifierNote.contains("not a hearing aid"))
    }

    @Test fun theirWordsAreInEveryLanguage() {
        val t = org.json.JSONObject(File("src/health/assets/translations-health.json").readText())
        val main = org.json.JSONObject(File("src/main/assets/translations.json").readText())
        val said = HealthTools.jobNames.values + (HealthTools.tools + HealthTools.moreTools).flatMap { listOf(it.name, it.blurb, it.about) } + HealthTools.tryNext.flatMap { listOf(it.title, it.why) } +
            listOf(HealthTools.summaryFrom, HealthTools.amplifierNote, HealthTools.dailyLife, HealthTools.welcome, HealthTools.privacyKept, HealthTools.privacyMic) + HealthTools.privacyNote!!.toList() +
            ALL_TOOLS.single { it.route == "brief" }.let { listOf(it.blurb, it.about) } + HomeShelves.all.filter { s -> s.tools.any { it in ids } }.map { it.line }
        val missing = said.distinct().flatMap { s -> listOf("de", "es", "fr", "hi", "it", "ja", "pt", "zh").filter { l -> (t.optJSONObject(s) ?: main.optJSONObject(s))?.optString(l).isNullOrBlank() }.map { "$it: $s" } }
        assertEquals(emptyList<String>(), missing)
    }
}

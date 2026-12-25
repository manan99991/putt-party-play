package com.handytools.app.tools.autoruns

import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.OwnRun
import com.handytools.app.tools.builder.Schedule
import com.handytools.app.tools.builder.Step
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 25 Dec, as the iPhone's CustomRunsTests: the same items twice add nothing, two new add exactly two, nothing is marked before it's saved,
 *  a failure never counts and is left alone after two tries, and the runner's own saved result is never picked up as new. */
class CustomRunsTest {
    private fun mem() = object : CustomRuns.Store { val m = HashMap<String, String>(); override fun get(key: String) = m[key]; override fun put(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value } }
    private val dir: File = Files.createTempDirectory("customruns").toFile()
    /** Each item's "result": a real file with the item's own bytes in it, so what was saved can be read back. */
    private fun items(vararg ids: String) = ids.map { id -> CustomRuns.Item(id) { d -> File(d, "$id-out.txt").also { it.writeText("made from $id") } } }
    private fun saver(into: File): (File) -> Pair<String, String?>? = { f -> into.mkdirs(); f.copyTo(File(into, f.name), overwrite = true); "Downloads › Tenzy" to "saved-" + f.name }

    @Test fun autoSameItemsTwiceAddNothingAndTwoNewAddExactlyTwo() = runBlocking {
        val ledger = CustomRuns.Ledger(mem()); val kept = File(dir, "kept")
        val first = CustomRuns.run("t", items("a", "b", "c"), ledger, emptySet(), auto = true, dir = File(dir, "work"), now = 1L, save = saver(kept))
        assertEquals(3, first.made.size); assertEquals(3, first.saved); assertEquals("Downloads › Tenzy", first.where)
        assertEquals(setOf("made from a", "made from b", "made from c"), kept.listFiles()!!.map { it.readText() }.toSet())
        assertEquals(0, CustomRuns.run("t", items("a", "b", "c"), ledger, emptySet(), true, File(dir, "work"), 2L, saver(kept)).made.size)
        val more = CustomRuns.run("t", items("a", "b", "c", "d", "e"), ledger, emptySet(), true, File(dir, "work"), 3L, saver(kept))
        assertEquals(listOf("d", "e"), more.made.map { it.source }); assertEquals(5, kept.listFiles()!!.size)
        assertTrue("what it saved itself is never picked up as new", ledger.handled("t").any { it.startsWith("saved-") })
    }

    @Test fun reviewMarksNothingUntilSavedAndNeverMakesTheSameTwice() = runBlocking {
        val ledger = CustomRuns.Ledger(mem())
        val first = CustomRuns.run("t", items("p1", "p2"), ledger, emptySet(), auto = false, dir = dir, now = 1L, save = saver(dir))
        assertEquals(2, first.made.size); assertEquals(0, first.saved); assertTrue(ledger.handled("t").isEmpty())
        first.made.forEach { assertTrue(File(it.file).readText().startsWith("made from")) }
        val waiting = first.made.map { it.source }.toSet()
        assertEquals(0, CustomRuns.run("t", items("p1", "p2"), ledger, waiting, false, dir, 2L, saver(dir)).made.size)
        assertEquals(listOf("p3", "p4"), CustomRuns.run("t", items("p1", "p2", "p3", "p4"), ledger, waiting, false, dir, 3L, saver(dir)).made.map { it.source })
    }

    @Test fun aFailureNeverCountsAndIsLeftAloneAfterTwoTries() = runBlocking {
        val ledger = CustomRuns.Ledger(mem())
        val broken = listOf(CustomRuns.Item("x") { null })
        repeat(3) { CustomRuns.run("t", broken, ledger, emptySet(), true, dir, it.toLong(), saver(dir)) }
        assertFalse(ledger.handled("t").contains("x")); assertEquals(2, ledger.failed("t")["x"])
        // A save that fails: it waits, never lost and never marked.
        val out = CustomRuns.run("t", items("y"), ledger, emptySet(), true, dir, 9L) { null }
        assertEquals(1, out.made.size); assertFalse(out.made[0].saved); assertFalse(ledger.handled("t").contains("y"))
    }

    @Test fun onlyPhotoAndVideoToolsRunOnTheirOwnAndTheRunnerTravelsWithTheTool() {
        val shrink = Chain("s", "Small copies", listOf(Step(Block.STRIP_LOCATION), Step(Block.SHRINK, mapOf("mb" to "1"))), schedule = Schedule(20, 0), ownRun = OwnRun(auto = true))
        assertTrue(CustomRuns.canRun(shrink)); assertTrue(CustomRuns.isOn(shrink))
        assertFalse(CustomRuns.isOn(shrink.copy(ownRun = null))); assertFalse(CustomRuns.isOn(shrink.copy(schedule = null)))
        val back = Chain.fromJson(shrink.toJson())!!
        assertEquals(OwnRun(auto = true), back.ownRun)
        assertNull("a shared tool never carries the runner", Chain.fromJson(shrink.toJson(forSharing = true))!!.ownRun)
        // The iPhone's JSON for the same thing reads the same here.
        assertEquals(OwnRun(false), Chain.fromJson(JSONObject("""{"id":"i","name":"Mine","steps":[{"block":"shrinkImage","settings":{}}],"schedule":{"hour":9,"minute":0,"days":[]},"ownRun":{"auto":false}}"""))!!.ownRun)
    }

    @Test fun windowAndLines() {
        val day = 86_400_000L; val now = 100 * day
        assertEquals(now - day, CustomRuns.window(null, now).first)
        assertEquals(now - 7 * day, CustomRuns.window(now - 30 * day, now).first)
        assertEquals("Small copies: 2 saved to your photos", CustomRuns.line("Small copies", 2, 2, "your photos"))
        assertEquals("Small copies: 3 ready to look at", CustomRuns.line("Small copies", 3, 0, null))
        assertEquals("Small copies: 1 ready to look at", CustomRuns.line("Small copies", 1, 0, null))
    }
}

package com.handytools.app.tools.builder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Describe it": what is built does the job, or it says it can't. 373 requests. */
class PlannerAnswersTest {
    private fun wrong(ask: String, need: String): String? {
        val a = ChainPlanner.answer(ask); val b = a.chain?.steps?.map { it.block.name }.orEmpty(); val said = "$ask -> ${a.tool?.route ?: b} cannot=${a.cannot}, wanted $need"
        if (need == "CANNOT") return if (a.chain == null || a.cannot.isNotEmpty()) null else said
        if (need.startsWith("@")) return if (a.tool?.route == need.drop(1)) null else said
        val parts = need.removeSuffix("!").removeSuffix("?").split("|"); val end = parts.getOrNull(1)
        val fits = parts[0].split(",").all { x -> x.split("/").any { it in b } } && (end == null || a.chain?.finish?.kind == end) && (!need.endsWith("!") || a.cannot.isNotEmpty()) && (!need.endsWith("?") || a.unlocks && a.cannot.isEmpty())
        return if (fits) null else said
    }
    @Test fun theTestersJobs() { assertEquals(emptyList<String>(), PlannerCases.tester.mapNotNull { (a, n) -> wrong(a, n) }) }
    /** "Take the password off a pdf and shrink it" was built as shrink and LOCK: a job is never taken for its opposite, and what isn't done is named. */
    @Test fun aJobIsNeverTakenForItsOpposite() {
        assertEquals(emptyList<String>(), PlannerCases.opposites.mapNotNull { (ask, need, never) ->
            val a = ChainPlanner.answer(ask); val has = a.chain?.steps?.map { it.block.name }.orEmpty()
            wrong(ask, need) ?: never.split(",").filter { it in has }.takeIf { it.isNotEmpty() }?.let { "$ask -> $has" } ?: if (never == "!" && a.cannot.isNotEmpty()) "$ask -> cannot=${a.cannot}" else null
        })
    }
    /** What is covered follows what was said. */
    @Test fun whatIsHiddenIsWhatWasSaid() {
        fun what(ask: String) = ChainPlanner.answer(ask).chain!!.steps.first { it.block == Block.HIDE_SENSITIVE }.let { it.covers to it.plain }
        assertEquals("faces" to "Hide faces", what("blur the faces in my photo")); assertEquals("all" to "Hide faces and writing", what("hide the number plate on my car photo"))
        assertEquals("numbers" to "Hide faces and numbers", what("black out the account numbers on my bank statement and email it")); assertEquals("all", what("hide my name and address on this letter").first)
    }
    @Test fun oneSentenceIsOne() { assertEquals("1", ChainPlanner.answer("shorten this text to one sentence").chain!!.steps.first { it.block == Block.SUMMARIZE }.settings["sentences"]) }
    /** The pages said are the pages kept: they were left empty, which keeps them all. */
    @Test fun thePagesSaidAreKept() {
        fun pages(ask: String) = ChainPlanner.answer(ask).chain!!.steps.first { it.block == Block.PDF_PAGES }.settings["pages"]
        assertEquals("3-5", pages("keep pages 3-5 of my pdf")); assertEquals("3-5", pages("split pdf pages 3-5")); assertEquals("2-9", pages("take pages 2 to 9 of this pdf and email them")); assertEquals("1, 4, 6", pages("keep pages 1, 4 and 6 of my pdf")); assertEquals("1", pages("keep only the first page of my pdf"))
        assertEquals("", pages("join my pdfs into one"))
    }
    @Test fun fasterIsNotSlower() {
        fun speed(ask: String) = ChainPlanner.answer(ask).chain!!.steps.first { it.block == Block.VIDEO_SPEED }.settings["speed"]
        assertTrue(speed("speed up my slow motion video")!!.startsWith("fast")); assertEquals("slow", speed("slow down my fast video"))
    }
    /** A real word is never taken for a slip of another; a slip still is. */
    @Test fun realWordsStayAsTheyAre() {
        for (w in listOf("contract", "silences", "films", "block", "sharp", "college", "planet", "quite", "project", "training", "sheep")) assertEquals(w, PlannerWords.fix(w).let { if (w == "silences" && it == "silent") "changed" else it })
        assertEquals("receipt", PlannerWords.fix("reciept")); assertEquals("watermark", PlannerWords.fix("watermrk"))
        assertEquals(listOf("“make it louder”"), ChainPlanner.answer("trim my recording and make it louder").cannot)       // the other tool's part is named
    }
    @Test fun theIPhonesSentences() { assertEquals(emptyList<String>(), PlannerCases.iphone.mapNotNull { (a, n) -> wrong(a, n) }) }
    @Test fun everydayRequests() {
        // A request one of Tenzy's own tools does better goes there.
        val bad = PlannerCases.everyday.filter { ChainPlanner.answer(it.first).tool == null }.mapNotNull { (a, n) -> wrong(a, n) }
        assertTrue(bad.size.toString() + " wrong: " + bad, bad.size <= 1)
    }
    /** A tool is only called what was asked when it does all of it. */
    @Test fun aPartOfTheJobIsNeverNamedAsTheWhole() {
        val a = ChainPlanner.answer("video into an mp3"); assertTrue(a.cannot.isNotEmpty()); assertTrue(a.chain!!.name != "Video into an mp3")
        assertEquals("Sold", ChainPlanner.answer("watermark my photo saying Sold").chain!!.steps.first { it.block == Block.WATERMARK }.settings["text"])
        assertEquals("10", ChainPlanner.answer("trim my video to 10 seconds and add captions").chain!!.steps[0].settings["secs"]); assertTrue(ChainPlanner.answer("put my receipts into one PDF").chain!!.combine)
        assertEquals(null, ChainPlanner.answer("rewrite my email more formal").chain!!.finish)
    }
    /** Every tool it points to exists. */
    @Test fun theToolsAreReal() { val routes = com.handytools.app.ui.ALL_TOOLS.map { it.route }.toSet(); PlannerCases.tester.map { it.second }.filter { it.startsWith("@") }.forEach { assertTrue(it, it.drop(1) in routes) }
        PlanCheck.routes.forEach { assertTrue("$it is a tool", it in routes || it == "ask" || !com.handytools.app.tools.health.HealthTools.ON) } }
}

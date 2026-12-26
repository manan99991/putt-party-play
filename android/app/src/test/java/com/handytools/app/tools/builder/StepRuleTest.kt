package com.handytools.app.tools.builder

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Only if…", "unless…", "on every page" and "line by line": what's described is what's built (the iPhone's StepRuleTests). */
class StepRuleTest {
    private fun tool(vararg s: Step) = Chain("t", "T", s.toList())
    private fun told(c: Chain?): String = c?.let { it.steps.joinToString(" ") { s -> s.block.id + (if (s.each) "*" else "") + (s.only?.let { r -> "[" + (if (r.not) "not " else "") + r.test.id + (if (r.value.isEmpty()) "" else " " + r.value) + "]" } ?: "") } + (it.finish?.let { f -> " " + f.kind } ?: "") } ?: "nothing"

    @Test fun describedConditions() {
        val wrong = ArrayList<String>()
        for ((ask, want) in listOf(
            "shrink my photo if it's over 2 MB" to "shrinkImage[overMB 2]",
            "Remove the location from my photo, and if it's bigger than 5 mb shrink it" to "stripLocation shrinkImage[overMB 5]",
            "if the photo is over 1 MB, make it smaller" to "shrinkImage[overMB 1]",
            "make my photo smaller unless it's under 500 kb" to "shrinkImage[overMB 0.5]",
            "compress this pdf only if it is larger than 10 MB" to "pdfShrink[overMB 10]",
            "shrink the video when it's more than 25 mb" to "videoShrink[overMB 25]",
            "summarise this text if it's over 200 words" to "summarize[overWords 200]",
            "tidy up my text and summarise it only if it's longer than 100 words" to "cleanText summarize[overWords 100]",
            "trim the video if it's longer than 1 minute" to "videoTrim[overSeconds 60]",
            "blur the faces on every page of this pdf" to "hideSensitive*",
            "watermark each page of my pdf" to "watermark*",
            "translate this text to spanish line by line" to "translate*",
            "translate my text to french unless it says bonjour" to "translate[not says bonjour]",
            "rewrite this message politely if it mentions the word invoice" to "rewrite[says invoice]",
            "shrink my photo if it's over 2 MB and email it" to "shrinkImage[overMB 2] mail",
            "add a watermark to my photo if it's tall" to "watermark[tall]",
            "if the pdf is over 10 MB, shrink it" to "pdfShrink[overMB 10]",
        )) told(ChainPlanner.guess(ask)?.first).let { if (it != want) wrong += "$ask: $it, wanted $want" }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
        assertEquals("the size said in the condition is the size it's brought to", "1", ChainPlanner.plan("if the photo is over 1 MB, make it smaller")!!.steps[0].settings["mb"])
        assertNull("a question isn't a condition", RuleReader.condition("check if this message is a scam"))
        assertTrue(ChainPlanner.plan("shrink a photo under 3 mb and remove its location")!!.steps.all { it.only == null && !it.each })
    }
    @Test fun saysMeansTheWholeWordHoweverItIsWritten() {
        assertTrue(StepRule.says("Your INVOICE is attached", "invoice")); assertFalse(StepRule.says("Take a taxi", "tax")); assertTrue(StepRule.says("Meet at the Café.", "cafe"))
        assertTrue("marks in the word are taken as they are", StepRule.says("total a+b (net)", "a+b")); assertTrue(StepRule.says("我想请假一天", "请假")); assertFalse(StepRule.says("anything", " "))
    }
    @Test fun aToolThatCouldGetStuckIsRefused() {
        assertEquals("Step 1 only runs sometimes. When it doesn't, step 2, Summarize, gets a photo but needs text.", tool(Step(Block.READ_TEXT, only = StepRule(StepRule.Test.TALL)), Step(Block.SUMMARIZE)).problem(Kind.IMAGE))
        assertNull(tool(Step(Block.ENHANCE, only = StepRule(StepRule.Test.TALL)), Step(Block.SHRINK, mapOf("mb" to "1"))).problem(Kind.IMAGE))
        val pages = tool(Step(Block.WATERMARK, each = true), Step(Block.PDF_SHRINK)); assertEquals(Kind.PDF, pages.start); assertEquals(Kind.PDF, pages.end); assertNull(pages.problem())
    }
    @Test fun oldAndNewToolsBothOpenAlsoOnesFromAnIPhone() {
        val old = Chain.fromJson(JSONObject("""{"id":"a","name":"Old","steps":[{"block":"shrinkImage","settings":{"mb":"2"}}]}"""))!!; assertEquals(listOf(Step(Block.SHRINK, mapOf("mb" to "2"))), old.steps)
        val new = tool(Step(Block.SHRINK, mapOf("mb" to "2"), StepRule(StepRule.Test.OVER_MB, "2")), Step(Block.STRIP_LOCATION)); assertEquals(new.steps, Chain.fromJson(new.toJson())!!.steps)
        assertEquals("kept in a shared tool", new.steps, Chain.imported(new.shareText)!!.steps)
        val iphone = Chain.fromJson(JSONObject("""{"id":"b","name":"iPhone","steps":[{"block":"watermark","settings":{"text":"x"},"each":true,"only":{"test":"overPages","value":"3","not":true}}]}"""))!!
        assertEquals(Step(Block.WATERMARK, mapOf("text" to "x"), StepRule(StepRule.Test.OVER_PAGES, "3", true), true), iphone.steps[0])
        assertNull("a question this phone can't judge isn't ignored", Chain.fromJson(JSONObject("""{"id":"c","name":"Later","steps":[{"block":"watermark","only":{"test":"madeOnMonday"}}]}""")))
    }
    @Test fun labelsAndNamesSayWhen() {
        assertEquals("only if it's over 2 MB", StepRule(StepRule.Test.OVER_MB, "2").label); assertEquals("unless it says “paid”", StepRule(StepRule.Test.SAYS, "paid", true).label)
        assertEquals("Hide faces and numbers on every page", ChainPlanner.autoName(tool(Step(Block.HIDE_SENSITIVE, each = true)))); assertEquals(0.5, StepRule(StepRule.Test.OVER_MB, "0,5").number, 0.0)
        val texts = JSONObject(java.io.File("src/main/assets/translations.json").readText())
        for (k in Kind.values()) for (t in StepRule.tests(k)) for (no in listOf(false, true)) { val e = StepRule(t, "7", no).label.replace("7", "%@"); assertEquals(e, 8, texts.optJSONObject(e)?.length() ?: 0) }
    }
}

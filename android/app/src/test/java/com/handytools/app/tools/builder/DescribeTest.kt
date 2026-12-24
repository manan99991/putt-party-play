package com.handytools.app.tools.builder

import org.junit.Assert.*
import org.junit.Test

/** From a sentence to what is shown: the question, the numbered plan, what isn't included and the nearest tools (23 Dec). */
class DescribeTest {
    private fun plan(s: String) = Describe.read(s) as? Describe.Said.Plan ?: throw AssertionError("no plan for: $s, but ${Describe.read(s)::class.simpleName}")
    private fun said(s: String) = Describe.lines(plan(s).chain).map { it.text }

    @Test fun aPlanSaysWhichWayAndHowMuch() {
        assertEquals(listOf("Take the sound out of the video", "Make the video smaller than 8 MB"), said("mute this video and get it under 8 MB for discord"))
        assertEquals("what it becomes, not what it is", "Save it as JPG", said("turn a png into a jpg and email it")[0])
        assertEquals("Keep only the first 10 seconds", said("cut my video to the first 10 seconds")[0])
        assertEquals("Send on WhatsApp", said("make this message sound polite and send it on whatsapp").last())
        assertEquals(listOf("Join them into one PDF, in this order", "Lock it: the PDF asks for a password"), said("join my pdfs and lock it"))
    }

    @Test fun oneSizeIsOneShrink() = assertEquals(listOf("Cover the faces and leave the writing", "Make a PDF", "Make the PDF smaller than 2 MB"), said("hide the faces in my photo, make it smaller than 2 MB and turn it into a pdf"))

    @Test fun wordsNobodySaidAreAskedFor() {
        val c = plan("add a watermark to my photo").chain; assertTrue(c.steps.any { Describe.waits(it) }); assertEquals("Write your words and today's date across it", Describe.say(c.steps[0]))
        assertFalse("said, so not asked", plan("add a watermark saying SOLD to my photo").chain.steps.any { Describe.waits(it) })
        assertTrue("a password is asked for", plan("lock my pdf with a password").chain.steps.any { Describe.waits(it) })
        assertTrue("no watermark on a card nobody asked one for", plan("put the two sides of my driving licence on one page").chain.steps.none { it.block == Block.WATERMARK })
    }

    @Test fun whatIsntIncludedIsNamed() {
        assertTrue(plan("straighten my photo and brighten it").not.any { "straighten" in it })
        assertEquals("it always makes a copy", emptyList<String>(), plan("shrink all my photos but keep the originals").not)
    }

    @Test fun unclearWordsGetOneQuestionAndBothAnswersAreRight() {
        fun ask(s: String) = Describe.read(s) as? Describe.Said.Ask ?: throw AssertionError("not asked: $s")
        ask("split pdf pages 3-5").let { assertEquals(listOf("Keep only these pages: 3-5"), said(it.first.second)); assertEquals("pdfpages", (Describe.read(it.second.second) as Describe.Said.Own).route) }
        ask("video sound").let { assertEquals(listOf("Take the sound out of the video"), said(it.first.second)); assertEquals(listOf("Keep only the sound, without the picture"), said(it.second.second)) }
        ask("cut the first 10 seconds of my video").let { assertEquals(listOf("Keep only the first 10 seconds"), said(it.first.second)); assertEquals("video", (Describe.read(it.second.second) as Describe.Said.Own).route) }
        ask("pdf password").let { assertEquals(Block.PDF_LOCK, plan(it.first.second).chain.steps.single().block); assertEquals("pdfprotect", (Describe.read(it.second.second) as Describe.Said.Own).route) }
        // An answer is never asked about again.
        for (s in listOf("split pdf pages 3-5", "video sound", "first 20 seconds of my video", "pdf password", "faces in my photo", "photo location", "background of my photo")) ask(s).let { q -> listOf(q.first, q.second).forEach { assertNull("asked twice: " + it.second, Describe.question(it.second)) } }
    }

    @Test fun clearWordsAreNeverAskedAbout() {
        assertEquals(emptyList<String>(), PlannerCases.opposites.map { it.first }.filter { Describe.question(it) != null })
    }

    @Test fun aRefusalNamesTheToolThatDoesIt() {
        val wrong = listOf("make a loop of my dog jumping" to "gifmaker", "put my videos one after another with the oldest first" to "trailer", "make my recording an mp3" to "audioconvert", "crop this pdf" to "pdfpages", "add rain sounds to my video" to "videofx",
            "put my logo on every page of this contract" to "pdfprotect", "turn this price tag photo into euros" to "pricecheck", "write happy birthday nana on my photo" to "meme", "haz una lista de lo que hay que comprar de esta foto" to "planner")
            .filter { (s, r) -> when (val a = Describe.read(s)) { is Describe.Said.None -> r !in a.near; is Describe.Said.Own -> r != a.route && r !in a.near; is Describe.Said.Plan -> r !in a.near; else -> true } }
        assertEquals(emptyList<Pair<String, String>>(), wrong)
        assertEquals("every tool named is a tool", NearTools.said.keys.toList(), here(NearTools.said.keys.toList()))
    }

    @Test fun nothingCloseOffersNothing() {
        for (q in listOf("order me a pizza", "what is the capital of france", "tell me a joke", "book a flight to london", "is it going to rain tomorrow", "who won the game last night")) (Describe.read(q) as? Describe.Said.None ?: throw AssertionError("not for Tenzy: $q")).let { assertEquals(q, emptyList<String>(), it.near) }
        assertEquals("a photo goes to the tool for photos", "scenes", (Describe.read("remove the background and put me on a beach") as Describe.Said.Own).route)
    }

    /** Words that say the reverse, in ways no rule knew (my own sentences, 23 Dec). */
    @Test fun aStepThatLosesSomethingIsNeverTheReverseOfWhatWasSaid() {
        assertTrue(Describe.read("make the pdf openable without the password") is Describe.Said.Ask); assertTrue(Describe.read("show me where this photo was taken") is Describe.Said.Ask)
        assertEquals("audioedit", (Describe.read("clip 30 seconds out of the middle of my song") as Describe.Said.Own).route); assertEquals("pdfconvert", (Describe.read("i only want page 1 of this pdf as an image") as Describe.Said.Own).route)
        assertTrue("never written on", Describe.read("take the text off this meme") is Describe.Said.None); assertTrue("still removed when that's said", plan("hide where this photo was taken").chain.steps.any { it.block == Block.STRIP_LOCATION })
    }

    @Test fun aLineCanBeTakenOutOrSwapped() {
        val c = plan("join my pdfs and lock it").chain; val l = Describe.lines(c)
        assertFalse(Describe.without(c, l[0]).combine); assertEquals(listOf("Join them into one PDF, in this order"), Describe.lines(Describe.without(c, l[1])).map { it.text })
        val v = plan("mute this video and get it under 8 MB for discord").chain; assertTrue(Block.VIDEO_CAPTIONS in Describe.instead(v, 0)); assertFalse("it wouldn't fit", Block.VIDEO_AUDIO in Describe.instead(v, 0))
    }

    @Test fun thePhonesModelOnlyChoosesStepsThatWereAskedFor() {
        assertEquals(listOf(Block.READ_TEXT, Block.TRANSLATE), PlanModel.parse("1. readText\n2. translate", "what does this label say in french, photo")!!.steps.map { it.block })
        assertNull("unknown step", PlanModel.parse("readText\nprintIt", "read this photo")); assertNull("they don't fit", PlanModel.parse("videoMute\nreadText", "read this photo"))
        assertNull("a lock nobody asked for", PlanModel.parse("pdfShrink\npdfLock", "make my pdf smaller")); assertNull("the other way round", PlanModel.parse("pdfLock", "take the password off my pdf")); assertNull(PlanModel.parse("NONE", "order a pizza"))
    }
}

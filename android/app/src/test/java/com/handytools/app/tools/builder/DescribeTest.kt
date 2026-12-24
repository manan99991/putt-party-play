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
        val c = plan("add a watermark to my photo").chain; assertTrue(c.steps.any { Describe.waits(it) }); assertEquals("no date unless it was asked for", "Write your words across it", Describe.say(c.steps[0]))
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

    /** The settings that were said are the step's, in any language and for any rule that made the step. */
    @Test fun whatWasSaidAboutAStepIsOnTheStep() {
        assertEquals("Make the PDF smaller than 500 KB", said("shrink this pdf to 500 kb").last()); assertEquals("Make the photo smaller than 200 KB", said("make my photo black and white and shrink it to 200 KB").last())
        val cut = Chain("x", "", listOf(Step(Block.VIDEO_TRIM, mapOf("side" to "first", "secs" to "30"))))
        for (q in listOf("最初の5秒だけ残して", "die ersten 5 Sekunden behalten", "solo los primeros 5 segundos", "पहले 5 सेकंड")) assertEquals(q, "5", PlanFill.settings(q, cut).steps[0].settings["secs"])
        assertEquals(listOf("Cover all writing and leave the faces"), said("hide the text but leave the faces alone")); assertEquals(listOf("Cover the faces and leave the writing"), said("blur the faces but keep the names readable"))
        assertEquals("Write “DRAFT” across it", said("write DRAFT across my photo")[0]); assertEquals("it", PlanFill.tongue("traduci in italiano")); assertEquals("en", PlanFill.tongue("la foto in inglese")); assertEquals("ja", PlanFill.tongue("turn it into Japanese")); assertNull(PlanFill.tongue("a menu in italian"))
        assertEquals("Add it to your list in My sheets", said("add what this photo says to my running list").last())
    }

    /** A part that was left out and a step does is one tap away, and lands where it fits. */
    @Test fun aPartLeftOutCanBeAdded() {
        val p = plan("take where and when out of my photo and turn it into a pdf"); assertEquals(listOf(Block.STRIP_LOCATION), p.more.map { it.step.block }); assertEquals(listOf(Block.STRIP_LOCATION, Block.PHOTO_PDF), p.more[0].chain.steps.map { it.block })
        val q = plan("transforme ce texte en pdf et protège-le avec un mot de passe"); assertTrue(q.chain.steps.any { it.block == Block.PDF_LOCK } || q.more.any { it.step.block == Block.PDF_LOCK && it.chain.steps.last().block == Block.PDF_LOCK })
        assertTrue("nothing no step does is offered as one", plan("put page numbers on my pdf and shrink it").more.none { it.step.block == Block.PDF_PAGES })
        assertEquals("what comes closest is there to look at", "Put today's date on it", (Describe.read("put the date on my photo") as Describe.Said.None).maybe!!.let { Describe.say(it.chain.steps.single()) })
    }

    @Test fun toolsAreToldApartByName() {
        fun name(b: Block, vararg s: Pair<String, String>) = ChainPlanner.named(Chain("x", "", listOf(Step(b, s.toMap()))))
        assertEquals("Shrink to 200 KB", name(Block.SHRINK, "mb" to "0.2")); assertEquals("Shrink to 300 KB", name(Block.SHRINK, "mb" to "0.3")); assertTrue(name(Block.HIDE_SENSITIVE, "what" to "faces").let { "writing" !in it }); assertEquals("Translate into Japanese", name(Block.TRANSLATE, "to" to "ja"))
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

    /** "With the location" means it stays; "rename my recordings" is a tool of its own (the same rules as the iPhone's). */
    @Test fun theLocationStaysWhenItIsAskedFor() {
        fun strips(q: String) = (Describe.read(q) as? Describe.Said.Plan)?.chain?.steps?.any { it.block == Block.STRIP_LOCATION } == true
        for (q in listOf("send my photo with the location", "email this picture with its location", "shrink my photo with the location")) assertFalse(q, strips(q))
        for (q in listOf("send my photo with the location taken out", "remove the location from my photo", "send my photo without the location")) assertTrue(q, strips(q))
        for (q in listOf("rename my recordings", "rename my voice memos")) assertEquals(q, "audiotags", (Describe.read(q) as Describe.Said.Own).route)
    }
}

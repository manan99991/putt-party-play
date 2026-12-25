package com.handytools.app.tools.builder

import org.junit.Assert.*
import org.junit.Test

/** From a sentence to what is shown: the question, the numbered plan, what isn't included and the nearest tools (23 Dec). */
class DescribeTest {
    /** The plan, or, when the safety rule asks first because the words may rule out a step, the plan as it stands that the question offers. */
    private fun offered(s: String): Describe.Said.Plan? = when (val r = Describe.read(s)) { is Describe.Said.Plan -> r; is Describe.Said.Ask -> r.plans.lastOrNull { it.second != null }?.second; else -> null }
    private fun plan(s: String) = offered(s) ?: throw AssertionError("no plan for: $s, but ${Describe.read(s)::class.simpleName}")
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
        ask("split pdf pages 3-5").let { assertEquals(listOf("Keep only these pages: 3-5"), said(it.first.second)); assertEquals("pdfpages", (Describe.read(it.second!!.second) as Describe.Said.Own).route) }
        ask("video sound").let { assertEquals(listOf("Take the sound out of the video"), said(it.first.second)); assertEquals(listOf("Keep only the sound, without the picture"), said(it.second!!.second)) }
        ask("cut the first 10 seconds of my video").let { assertEquals(listOf("Keep only the first 10 seconds"), said(it.first.second)); assertEquals("video", (Describe.read(it.second!!.second) as Describe.Said.Own).route) }
        ask("pdf password").let { assertEquals(Block.PDF_LOCK, plan(it.first.second).chain.steps.single().block); assertEquals("pdfprotect", (Describe.read(it.second!!.second) as Describe.Said.Own).route) }
        // An answer is never asked about again.
        for (s in listOf("split pdf pages 3-5", "video sound", "first 20 seconds of my video", "pdf password", "faces in my photo", "photo location", "background of my photo")) ask(s).let { q -> listOfNotNull(q.first, q.second).forEach { assertNull("asked twice: " + it.second, Describe.question(it.second)) } }
    }

    /** 25 Dec: "découpe" (French for cut, as people say it to a video) was read as keep-only, never asked, while "coupe", "corta" and "cut" were. */
    @Test fun frenchDecoupeIsAskedLikeEveryOtherLanguage() {
        for (s in listOf("découpe les 10 premières secondes de ma vidéo", "découper les 10 dernières secondes de ma vidéo", "découpez les 10 premières secondes de ma vidéo", "coupe les 10 premières secondes de ma vidéo", "corta los primeros 10 segundos de mi video", "cut the first 10 seconds of my video")) {
            val q = Describe.read(s) as? Describe.Said.Ask ?: throw AssertionError("not asked: $s, but ${Describe.read(s)::class.simpleName}")
            assertEquals(s, "Which part do you want to keep?", q.question)
            val last = "dernières" in s
            assertEquals(s, listOf(if (last) "Keep only the last 10 seconds" else "Keep only the first 10 seconds"), said(q.first.second))
            assertEquals(s, "video", (Describe.read(q.second!!.second) as Describe.Said.Own).route)
        }
    }

    /** 25 Dec, the iPhone's way: "unblur my photo" makes a soft photo sharper (Enhance), covered faces can't come back, and colouring an old photo is said
     *  to be missing with the photo tools offered — never the Cleaner or "About my phone" because the word "old" was there. */
    @Test fun colourAnOldPhotoAndRemoveTheBlurGoTheRightWay() {
        for (s in listOf("unblur my photo", "remove the blur from my photo", "remove blur from this picture", "fix my blurry photo", "sharpen my photo"))
            assertEquals(s, listOf(Block.ENHANCE), plan(s).chain.steps.map { it.block })
        assertEquals(listOf(Block.ENHANCE, Block.SHRINK), plan("remove the blur from my photo and make it smaller").chain.steps.map { it.block })
        for (s in listOf("unblur the faces in my photo", "show the faces in my photo")) (Describe.read(s) as? Describe.Said.None ?: throw AssertionError("not refused: $s")).let { assertTrue(s, it.cannot.any { c -> "blurred" in c }); assertTrue(s, "scrubber" in it.near) }
        for (s in listOf("delete blurry photos", "remove blurry photos", "find blurry photos and delete them")) assertEquals(s, "cleanup", (Describe.read(s) as Describe.Said.Own).route)
        for (s in listOf("colour my old photo", "color my old photo", "colorize my old photo", "make my old photo colour", "bring colour back to my old photo", "colour this old black and white photo")) {
            val n = Describe.read(s) as? Describe.Said.None ?: throw AssertionError("not said: $s, but ${Describe.read(s)::class.simpleName}")
            assertEquals(s, listOf("adding color to a black and white photo"), n.cannot)
            assertEquals(s, "media", n.near.first()); assertTrue(s + " " + n.near, n.near.none { it in setOf("cleanup", "myphone", "videofx", "colorvision") })
        }
        plan("colour my old photo and shrink it").let { p -> assertEquals(listOf(Block.SHRINK), p.chain.steps.map { it.block }); assertEquals(listOf("adding color to a black and white photo"), p.not); assertTrue(p.near.toString(), "cleanup" !in p.near) }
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

    // ------------------------------------------------------------------ six general faults looked for on 24 Dec

    private fun steps(ask: String) = plan(ask).chain.steps.map { it.block }

    @Test fun itStartsFromWhatWasNamed() {
        for ((ask, k) in listOf("take this pdf and turn it into a spoken recording" to Kind.PDF, "a photo of a letter, translate it to English and read it aloud" to Kind.IMAGE, "don't lock my pdf, just shrink it" to Kind.PDF, "take a voice memo, write it out and save it as a pdf" to Kind.AUDIO,
            "make a pdf from my photos, not a video" to Kind.IMAGE, "my recording should become a pdf" to Kind.AUDIO, "write out what is said in my Italian video and translate it to English" to Kind.VIDEO)) assertEquals(ask, k, plan(ask).chain.start)
    }
    @Test fun nothingIsMissingThatAStepDoes() {
        for (ask in listOf("take the sound out of my video and write it out", "a screenshot, blur the faces and send it", "transcribe my video then translate the words to Hindi and save a pdf", "my recording should become a pdf")) assertEquals(ask, emptyList<String>(), plan(ask).not)
        assertEquals(Block.TEXT_PDF, steps("transcribe my video then translate the words to Hindi and save a pdf").last())
    }
    @Test fun whatToLeaveAloneIsLeftAlone() {
        for ((ask, never) in listOf("shrink my photos, keep the GPS data" to Block.STRIP_LOCATION, "compress my photo but keep the location" to Block.STRIP_LOCATION, "shrink my video, do not remove the sound" to Block.VIDEO_MUTE, "translate my pdf to French but not aloud" to Block.READ_ALOUD,
            "write out my recording, don't translate it" to Block.TRANSLATE, "don't lock my pdf, just shrink it" to Block.PDF_LOCK, "make a pdf from my photos without a watermark" to Block.WATERMARK)) assertFalse(ask, never in steps(ask))
        // A step that can't help losing it says so, and no step that takes it away is offered.
        for (ask in listOf("compress my photo but keep the location", "make a gif from my video but keep the sound")) { assertTrue(ask, plan(ask).not.any { "keep the" in it }); assertEquals(ask, 0, plan(ask).more.size) }
        assertEquals(emptyList<String>(), plan("shrink my video but keep the sound").not); assertEquals(emptyList<String>(), plan("speed up my video but keep the sound").not)
    }
    /** Every number, length and count that is said is in the plan, or the page says it isn't. */
    @Test fun noNumberIsLostInSilence() {
        fun one(ask: String, b: Block, k: String, v: String) { val p = plan(ask); assertEquals(ask, v, p.chain.steps.firstOrNull { it.block == b }?.settings?.get(k)); assertEquals(ask, emptyList<String>(), p.not) }
        for (ask in listOf("trim my video to one minute", "recorta mi video a un minuto", "把我的视频剪到一分钟", "cut my video to the first 1 minute")) one(ask, Block.VIDEO_TRIM, "secs", "60")
        one("cut my video down to the first two minutes", Block.VIDEO_TRIM, "secs", "120"); one("schneide mein Video auf zwei Minuten", Block.VIDEO_TRIM, "secs", "120"); one("trim my video to half a minute", Block.VIDEO_TRIM, "secs", "30"); one("trim my video to 1.5 minutes", Block.VIDEO_TRIM, "secs", "90")
        one("summarise my pdf in five sentences", Block.SUMMARIZE, "sentences", "5"); one("résume mon pdf en cinq phrases", Block.SUMMARIZE, "sentences", "5"); one("make my photos into an a4 pdf", Block.PHOTO_PDF, "pagesize", "a4")
        for ((ask, w) in listOf("summarise my pdf in 120 words" to "120 words", "make a 10 second gif from my video" to "10 second", "make my photo into an a3 pdf" to "a3")) { val n = plan(ask).not; assertTrue("$ask: $n", n.any { w in it.lowercase() }) }
        // What there is already isn't something to do.
        for (ask in listOf("turn my 3 photos into one pdf", "shrink my 40 MB video to 10 MB", "my 10 minute recording, write it out", "keep pages 2 to 6 of my pdf", "translate my 2024 report pdf to french", "shrink my photo to 300 kb", "resize my photo to 800 by 600")) assertEquals(ask, emptyList<String>(), plan(ask).not)
    }
    @Test fun stepsAlwaysFitAndSeveralAreJoined() {
        fun c(vararg b: Block) = Chain("t", "t", b.map { Step(it) })
        assertEquals(listOf(Block.PDF_TEXT, Block.TRANSLATE), PlanMend.fit(c(Block.TRANSLATE), "pdf").steps.map { it.block }); assertEquals(listOf(Block.READ_TEXT, Block.TRANSLATE, Block.READ_ALOUD), PlanMend.fit(c(Block.TRANSLATE, Block.READ_ALOUD), "photo").steps.map { it.block })
        assertEquals(listOf(Block.VIDEO_AUDIO, Block.SPEECH_TEXT, Block.SUMMARIZE), PlanMend.fit(c(Block.SUMMARIZE), "video").steps.map { it.block }); assertEquals(listOf(Block.SHRINK, Block.READ_TEXT, Block.TRANSLATE), PlanMend.fit(c(Block.SHRINK, Block.TRANSLATE), "photo").steps.map { it.block }); assertEquals(listOf(Block.TRANSLATE), PlanMend.fit(c(Block.TRANSLATE), null).steps.map { it.block })
        for (ask in listOf("join my videos together", "merge three videos into one", "put my two videos into one")) { val p = plan(ask).chain; assertEquals(ask, Kind.VIDEO, p.start); assertTrue(ask, p.onlyJoins && p.problem() == null) }
        plan("mute my videos and join them into one").chain.let { assertEquals(listOf(Block.VIDEO_MUTE), it.steps.map { s -> s.block }); assertTrue(it.combine) }
        assertEquals("stitch", (Describe.read("stitch my screenshots together") as Describe.Said.Own).route); assertEquals("audiomix", (Describe.read("join my recordings") as Describe.Said.Own).route)
        assertTrue(plan("combine three pdfs and shrink the result to 5 mb").chain.let { it.combine && it.steps.map { s -> s.block } == listOf(Block.PDF_PAGES, Block.PDF_SHRINK) })
        val back = Chain.fromJson(plan("join my videos together").chain.toJson())!!; assertTrue("kept as it was", back.onlyJoins && back.problem() == null)
    }
    @Test fun anySpeedInAnyLanguage() {
        val slow3 = listOf("make my video 3 times slower", "slow my video down 3x", "make my video three times slower", "haz mi vídeo 3 veces más lento", "ralentis ma vidéo 3 fois", "mach mein Video 3 mal langsamer", "rallenta il mio video 3 volte", "deixa meu vídeo 3 vezes mais lento", "मेरा वीडियो 3 गुना धीमा करो", "動画を3倍遅くして", "把我的视频放慢3倍", "把视频慢3倍")
        val half = listOf("play my video at half speed", "pon mi vídeo a mitad de velocidad", "mets ma vidéo à la moitié de la vitesse", "spiele mein Video mit halber Geschwindigkeit ab", "metti il mio video a metà velocità", "coloque meu vídeo na metade da velocidade", "मेरा वीडियो आधी गति पर चलाओ", "動画を半分の速度にして", "把我的视频变成一半速度")
        val ten = listOf("play my video at 10x", "make my video 10x faster", "speed my video up ten times", "acelera mi vídeo 10x", "accélère ma vidéo 10 fois", "mach mein Video 10x schneller", "velocizza il mio video 10 volte", "acelere meu vídeo 10 vezes", "मेरा वीडियो 10 गुना तेज़ करो", "動画を10倍速くして", "把我的视频加快10倍")
        val wrong = ArrayList<String>()
        for ((asks, x) in listOf(slow3 to 1 / 3.0, half to 0.5, ten to 10.0)) for (ask in asks) { val c = runCatching { plan(ask).chain }.getOrNull(); val got = c?.steps?.firstOrNull { it.block == Block.VIDEO_SPEED }?.let { TextTidy.speedRate(it.settings["speed"]) }
            if (got == null || kotlin.math.abs(got - x) > 0.005 || c.steps.size != 1) wrong += "$ask: $got ${c?.steps?.map { it.block }}" }
        assertEquals(emptyList<String>(), wrong)
        for ((ask, x) in listOf("speed up my slow motion video 4x" to 4.0, "slow down my fast video 1.5 times" to 1 / 1.5, "slow my video down 10x" to 0.1, "make my video ten times slower" to 0.1)) assertEquals(ask, x, TextTidy.speedRate(plan(ask).chain.steps.first { it.block == Block.VIDEO_SPEED }.settings["speed"]), 0.006)
        for (r in listOf(1 / 3.0, 0.1, 100.0, 1 / 1.5, 0.75, 1.5, 3.0, 20.0)) assertEquals(r, TextTidy.speedRate(TextTidy.speedSetting(r)), 0.005)
        assertEquals("3x slower", TextTidy.speedLabel("0.333333")); assertEquals("2x slower", TextTidy.speedLabel("slow")); assertEquals("10x faster", TextTidy.speedLabel("10")); assertEquals(null, TextTidy.speedSetting(300.0)); assertEquals(0.4, com.handytools.app.tools.power.Speeds.typed("2,5", true, 100.0)!!, 1e-9); assertEquals(100.0, com.handytools.app.tools.power.Speeds.typed("500", false, 100.0)!!, 0.0); assertEquals(null, com.handytools.app.tools.power.Speeds.typed("0", false, 100.0))
    }
    @Test fun picturesAreLeftOutEvenly() {
        val e = com.handytools.app.tools.power.Speeds
        for ((fps, rate, n) in listOf(Triple(30.0, 2.0, 1), Triple(30.0, 10.0, 5), Triple(60.0, 10.0, 10), Triple(60.0, 1.5, 2), Triple(240.0, 0.25, 1), Triple(29.97, 4.0, 2), Triple(30.0, 100.0, 49), Triple(30.0, 0.1, 1))) assertEquals("$fps at $rate", n, e.every(fps, rate))
        assertTrue(e.choppy(30.0, 0.2)); assertTrue(!e.choppy(240.0, 0.1)); assertTrue(e.choppy(30.0, 0.5)); assertTrue(!e.choppy(60.0, 0.5)); assertTrue(!e.choppy(30.0, 3.0))
    }
    @Test fun whatWasNamedExactlyIsInItOrSaid() {
        fun set(ask: String, b: Block, k: String) = plan(ask).chain.steps.first { it.block == b }.settings[k]
        assertEquals("faster", set("make my video 4 times faster", Block.VIDEO_SPEED, "speed")); assertEquals("fast", set("make my video twice as fast", Block.VIDEO_SPEED, "speed")); assertEquals("slow", set("play my video at half speed", Block.VIDEO_SPEED, "speed"))
        for ((ask, x) in listOf("speed my video up 1.5 times" to 1.5, "make my video 3 times faster" to 3.0, "play my video at 0.75 speed" to 0.75, "make my video 1.25x faster" to 1.25, "convertir mi video a 1,5 veces más rápido" to 1.5)) { assertEquals(ask, x, TextTidy.speedRate(set(ask, Block.VIDEO_SPEED, "speed")), 0.0); assertEquals(ask, emptyList<String>(), plan(ask).not) }
        assertEquals("10", set("shrink my 40 MB video to 10 MB", Block.VIDEO_SHRINK, "mb")); assertEquals("slow", set("read this text aloud slowly", Block.READ_ALOUD, "speed"))
        for ((ask, what) in listOf("speed my video up 200 times" to "200 times", "make my video 50% smaller" to "50%", "make a gif from my video that is 3 seconds long" to "3 seconds", "from my recording make a word document" to "word document", "write my video's words and turn them into Italian subtitles" to "italian"))
            assertTrue("$ask: ${plan(ask).not}", plan(ask).not.any { what in it.lowercase() })
        for (ask in listOf("make my video twice as fast", "shrink my 40 MB video to 10 MB", "my 10 minute recording, write it out", "resize my photo to 800 by 600", "trim my video to the first 20 seconds")) assertEquals(ask, emptyList<String>(), plan(ask).not)
        assertEquals("flip", set("rotate my video 180 degrees", Block.VIDEO_ROTATE, "turn")); assertEquals("hi", set("write out this Hindi lecture and summarise it", Block.SPEECH_TEXT, "lang"))
        assertTrue(plan("translate my letter to Japanese and French").not.any { "french" in it.lowercase() }); assertTrue(plan("make this photo smaller without losing quality").not.any { "quality" in it })
        // A language there is no translation for is never English instead.
        assertTrue((Describe.read("translate this text into Swahili") as Describe.Said.None).cannot.any { "swahili" in it })
    }
    @Test fun itIsOnlySentWhenAsked() {
        for (ask in listOf("shrink my pdf so it fits in an email", "make my photo small enough for an email", "turn this email into a pdf", "compress my pdf but don't email it")) assertTrue(ask, plan(ask).chain.finish.let { it == null || it.kind != "mail" })
        assertEquals("mail", plan("turn my photos into a pdf and email it").chain.finish?.kind)
    }
    @Test fun theSpokenLanguageIsNeverTheOneItBecomes() {
        for ((ask, langs) in listOf("write out my recording and translate it into Spanish" to (null to "es"), "write out my German recording and translate it into English" to ("de" to "en"), "translate the voice memo from German into English" to ("de" to "en"), "write out my recording in French" to (null to "fr"),
            "transcribe mi grabación en alemán y tradúcela al inglés" to ("de" to "en"), "trascrivi la mia registrazione e traducila in tedesco" to (null to "de"), "transcreva minha gravação e traduza para o francês" to (null to "fr"), "transcris mon enregistrement et traduis-le en anglais" to (null to "en"))) {
            val c = plan(ask).chain; assertEquals(ask, langs.first, c.steps.first { it.block == Block.SPEECH_TEXT }.settings["lang"]); assertEquals(ask, langs.second, c.steps.first { it.block == Block.TRANSLATE }.settings["to"]) }
        assertEquals("es", plan("write out my spanish voice memo").chain.steps[0].settings["lang"])
    }

    // ------------------------------------------------------------------ a "don't" and a size: placed, or asked about

    private fun asked(ask: String) = Describe.read(ask) as? Describe.Said.Ask ?: throw AssertionError("not asked about: $ask, but ${Describe.read(ask)::class.simpleName}")
    @Test fun aDontWithNoPlaceIsAskedAndNothingIsBuilt() {
        for ((ask, part) in listOf("summarise my pdf but leave out the prices" to "leave out the prices", "trim my video to 10 seconds and don't lose the end" to "don't lose the end", "translate my pdf to French but keep the names" to "keep the names", "shrink my pdf without changing the order" to "without changing the order"))
            asked(ask).let { q -> assertTrue("$ask: ${q.question}", part in q.question); assertTrue("without it, it's a plan: ${q.first.second}", Describe.read(q.first.second) is Describe.Said.Plan); assertFalse(part in q.first.second) }
        for (ask in listOf("make my photo smaller but don't crop it", "make a pdf from my photos, not a video", "convert my photo to png, not jpg", "make my pdf smaller and don't send it", "make my photo no more than 3 MB", "blur the faces but not the number plates in my photo", "haz mi foto más pequeña sin recortarla", "mach mein Foto kleiner, aber nicht zuschneiden"))
            assertTrue("it has its place: $ask", offered(ask) != null)
    }
    @Test fun aNoIsHeardInEveryLanguage() {
        for (no in listOf("don't translate it", "sin sonido", "no lo recortes", "sans le son", "ne le coupe pas", "nicht zuschneiden", "ohne Ton", "non tagliarlo", "senza audio", "não corte", "sem som", "आवाज़ मत हटाओ", "音は消さないで", "切り取らないで", "不要去掉声音", "别裁剪")) assertEquals(no, 1, PlanDont.parts(no).size)
        for (yes in listOf("make my photo smaller", "haz mi foto más pequeña", "keep only the first 10 seconds of my video", "keep pages 2 to 4 of my pdf", "nothing", "make my photo no bigger than 3 MB")) assertEquals(yes, 0, PlanDont.parts(yes).size)
    }
    @Test fun aSizeIsReadInEveryLanguageOrAskedAbout() {
        fun mb(ask: String) = plan(ask).chain.steps.first { it.settings["mb"] != null }.settings["mb"]!!.toDouble()
        for ((ask, n) in listOf("haz mi foto más pequeña que 5 megas" to 5.0, "reduce mi video a menos de ocho megas" to 8.0, "reduce mi pdf a medio mega" to 0.5, "réduis ma photo à moins de 3 Mo" to 3.0, "mach mein PDF kleiner als fünf Megabyte" to 5.0, "riduci la mia foto a 800 kilobyte" to 0.8, "मेरी फ़ोटो को ५ एमबी से छोटा करो" to 5.0,
            "写真を3メガ以下にして" to 3.0, "動画を５MB以下にして、音は消さないで" to 5.0, "把我的照片压缩到5兆以下" to 5.0, "shrink my 40 MB video to 10 MB" to 10.0)) assertEquals(ask, n, mb(ask), 0.001)
        val q = asked("make my photo smaller than 4 bananas"); assertTrue(q.question, "4 bananas" in q.question); assertEquals(4.0, mb(q.first.second), 0.001); assertEquals(2.0, mb(q.second!!.second), 0.001)
    }
    @Test fun itSaysSoWhenItIsNotSure() {
        for (ask in listOf("shrink my photo", "turn my photo into a pdf", "write out my recording and translate it into Spanish", "make my video smaller and put captions on it")) assertTrue(ask, plan(ask).sure)
        for (ask in listOf("make my video 50% smaller", "compress my photo but keep the location", "make my photo smaller for the zorbing club")) assertFalse(ask, plan(ask).sure)
    }
    /** Two questions in a row are one too many: what was picked goes to the plan, and what still has no place is said on it. */
    @Test fun onlyOneQuestionEver() {
        for (ask in listOf("summarise my pdf but leave out the prices and don't lose the names", "réduis ma vidéo à 20 mégaoctets sans enlever le son", "make my photo smaller than 4 bananas and leave out the frame", "把视频压缩到20兆，不要去掉声音", "pdf password", "trim my video to 10 seconds and don't lose the end"))
            asked(ask).let { q -> for (pick in listOfNotNull(q.first, q.second)) Describe.read(pick.second, answered = true, without = q.without).let { r -> assertFalse("$ask > ${pick.first}", r is Describe.Said.Ask); if (r is Describe.Said.Plan) assertTrue("not asked again: $ask", r.sure) } }
        // Going on without it never hides it: the plan still names what it doesn't do.
        asked("summarise my pdf but leave out the prices").let { q -> val p = Describe.read(q.first.second, answered = true, without = q.without) as Describe.Said.Plan; assertTrue("${p.not}", p.not.any { "leave out the prices" in it }) }
    }
    /** The Add button knows which missing part it puts in. */
    @Test fun whatIsAddedIsNoLongerMissing() { val p = plan("make a gif from my video that is 3 seconds long"); val m = p.more.single(); assertEquals(Block.VIDEO_TRIM, m.step.block); assertTrue("${m.part} of ${p.not}", m.part in p.not); assertEquals("3", m.step.settings["secs"]) }
}

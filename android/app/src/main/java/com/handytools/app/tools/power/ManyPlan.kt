package com.handytools.app.tools.power

import com.handytools.app.I18n
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainTemplates
import com.handytools.app.tools.builder.Kind
import com.handytools.app.tools.builder.Step
import com.handytools.app.ui.ALL_TOOLS
import com.handytools.app.ui.HTool
import com.handytools.app.ui.HomeShelves
import com.handytools.app.ui.several

/** What the pictures in a pile are, once read. */
enum class PileKind { RECEIPT, CARD, PRIVATE, TABLE, PAGE, OTHER, /** The reader didn't answer: never called "not a receipt". */ UNREAD }

/**
 * What the page for several files offers, and in what order: the job for what the files ARE first, then every tool that
 * takes several of that kind. The tools come from the catalogue's own "takes several" facts ([HTool.several]), so a new
 * tool shows up here by itself.
 */
object ManyPlan {
    /** One job: a ready-made tool run on all of them, or a tool's own page with all of them in it. */
    class Job(val id: String, val title: String, val line: String, val chain: Chain? = null, val route: String? = null, val inTurn: Boolean = false)

    private val PRIVATE = Regex("\\b(passport|passeport|pasaporte|reisepass|passaporto|driver'?s? licen[cs]e|driving licen[cs]e|identity card|identification card|national id|personalausweis|carte d'identit|social security|date of birth|card number|valid thru|expires end|aadhaar|account number|routing number)\\b", RegexOption.IGNORE_CASE)
    private val CARD_NUMBER = Regex("(?<!\\d)(\\d{4}[ -]?){3}\\d{4}(?!\\d)")

    /** What one picture is, from its words. [receipt] and [card] come from the readers that know them. */
    fun kindOf(text: String, receipt: Boolean, card: Boolean, table: Boolean = false): PileKind = when {
        receipt -> PileKind.RECEIPT
        card -> PileKind.CARD
        PRIVATE.containsMatchIn(text) || CARD_NUMBER.containsMatchIn(text) -> PileKind.PRIVATE
        table -> PileKind.TABLE
        text.split(Regex("\\s+")).count { w -> w.count { it.isLetter() } > 1 } >= 40 -> PileKind.PAGE
        else -> PileKind.OTHER
    }
    /** What to lead with: what at least half of them are. Null when it isn't clear, and then nothing is guessed. */
    fun lead(seen: Collection<PileKind>, of: Int): PileKind? =
        seen.groupBy { it }.mapValues { it.value.size }.filterKeys { it != PileKind.OTHER && it != PileKind.UNREAD }.maxByOrNull { it.value }?.takeIf { it.value * 2 >= of }?.key

    private fun ready(id: String) = ChainTemplates.all.first { it.id == id }
    val ONE_PDF = Chain("many-one-pdf", "Make one PDF", listOf(Step(Block.PHOTO_PDF)), combine = true)
    val READ = Chain("many-read", "Read the text", listOf(Step(Block.READ_TEXT)))
    val JOIN_VIDEOS = Chain("many-join-videos", "Join into one video", emptyList(), combine = true)
    private fun translate(to: String) = Chain("many-translate", "Words into another language", listOf(Step(Block.READ_TEXT), Step(Block.TRANSLATE, mapOf("to" to to))))

    /** Jobs that aren't a tool of their own, by kind. */
    fun jobs(kind: Kind?, language: String = I18n.lang): List<Job> = when (kind) {
        Kind.IMAGE -> listOf(
            Job("receipts", "Receipts to Excel", "One row for each receipt, all in one sheet"),
            Job("onepdf", "Make one PDF", "Every photo a page, in this order", ONE_PDF),
            Job("smaller", "Make them smaller", "Each one under 1 MB, easy to send", Chain("many-smaller", "Make them smaller", listOf(Step(Block.SHRINK, mapOf("mb" to "1"))))),
            Job("location", "Remove the location", "Copies that don't say where or when", Chain("many-location", "Remove the location", listOf(Step(Block.STRIP_LOCATION)))),
            Job("read", "Read the text", "The words in all of them, together", READ),
            Job("translate", "Words into another language", "Read, then translated for you", translate(language)))
        Kind.VIDEO -> listOf(
            Job("joinvideos", "Join into one video", "One after another, with their own sound", JOIN_VIDEOS),
            Job("smallervideos", "Make them smaller", "Each one under 25 MB, easy to send", Chain("many-smaller-videos", "Make them smaller", listOf(Step(Block.VIDEO_SHRINK, mapOf("mb" to "25"))))),
            Job("soundonly", "Keep only the sound", "A sound file from each video", Chain("many-sound", "Keep only the sound", listOf(Step(Block.VIDEO_AUDIO)))))
        Kind.AUDIO -> listOf(Job("speech", "Turn into text", "What is said in all of them, together", Chain("many-speech", "Turn into text", listOf(Step(Block.SPEECH_TEXT)))))
        Kind.PDF -> listOf(
            Job("joinpdfs", "Join into one PDF", "In this order", Chain("many-join-pdfs", "Join into one PDF", ready("pdf-join").steps, combine = true)),
            Job("smallerpdfs", "Make them smaller", "Each one under 5 MB, easy to send", Chain("many-smaller-pdfs", "Make them smaller", listOf(Step(Block.PDF_SHRINK, mapOf("mb" to "5"))))),
            Job("readpdfs", "Read the text", "The words in all of them, together", Chain("many-read-pdfs", "Read the text", listOf(Step(Block.PDF_TEXT)))))
        else -> emptyList()
    }

    /** What a combined result is called, from what went in ({day} is today). */
    fun resultName(c: Chain, what: PileKind?, names: List<String>, kind: Kind?): String {
        if (!c.combine) return ""
        val clean = names.map { it.substringBeforeLast('.').trim().take(40) }.filter { it.isNotBlank() }
        val told = clean.filter { n -> n.count { it.isLetter() } >= 3 && !Regex("(?i)^(img|image|photo|pxl|dsc|vid|video|screenshot|signal|whatsapp|document|scan)[ _-]?.*\\d{3,}.*").matches(n) }
        return when (kind) {
            Kind.IMAGE -> I18n.t(when (what) { PileKind.RECEIPT -> "Receipts"; PileKind.PAGE -> "Pages"; PileKind.CARD -> "Cards"; else -> "Photos" }) + " {day}"
            else -> when { clean.size == 2 && told.size == 2 -> told[0] + " " + I18n.t("and") + " " + told[1]
                told.isNotEmpty() && clean.size > 2 -> told[0] + " + " + (clean.size - 1)
                else -> I18n.t(if (kind == Kind.PDF) "Joined PDF" else "Joined video") + " {day}" }
        }
    }

    private fun job(t: HTool, inTurn: Boolean, kind: Kind) = worded(t.route, kind).let { w -> Job(t.route, w?.first ?: HomeShelves.jobName(t.route) ?: t.name, w?.second ?: t.blurb, route = t.route, inTurn = inTurn) }
    /** The tools that take several of [kind]: first the ones that use them all together, then the ones that take them in turn. */
    fun tools(kind: Kind, catalogue: List<HTool> = ALL_TOOLS): List<Job> {
        val all = catalogue.distinctBy { it.route }
        val together = all.filter { it.several?.together?.contains(kind) == true }
        return together.map { job(it, false, kind) } + all.filter { it !in together && it.several?.inTurn?.contains(kind) == true }.map { job(it, true, kind) }
    }
    /** The order the iPhone's page for one file uses (its ToolHandoff.tools); every other tool that takes the kind follows. */
    private val FIRST = mapOf(
        Kind.PDF to listOf("pdfsign", "pdfform", "pdfannotate", "pdfredact", "pdfpages", "pdfconvert", "pdfsearchable", "pdfprotect", "fitit", "lens", "zipmaker"),
        Kind.IMAGE to listOf("scrubber", "fitit", "converter", "media", "sticker", "animate", "collage", "faceemoji", "comicstrip", "scenes", "meme", "docs", "scancsv", "receipts", "billsplit", "menu", "cards", "translate", "identify", "planner", "sorted"),
        Kind.AUDIO to listOf("meetingnotes", "audioclean", "audioedit", "audiocompress", "audiomix", "audiotags", "audioconvert", "soundboard", "ringtone", "voice", "zipmaker"),
        Kind.VIDEO to listOf("video", "videofx", "post", "beatreel", "trailer", "funny", "fitit", "gifmaker", "converter", "audiomix", "audioconvert", "ringtone", "audioclean", "audioedit", "audiocompress", "meetingnotes"))
    /** Every tool that can use one file of [kind], handed over with the file already in it. */
    fun forOne(kind: Kind, catalogue: List<HTool> = ALL_TOOLS): List<Job> {
        val order = FIRST[kind].orEmpty(); val all = tools(kind, catalogue).map { Job(it.id, it.title, it.line, route = it.route) }
        return all.sortedBy { j -> order.indexOf(j.route).let { if (it < 0) order.size else it } }
    }

    /** What each one gives you for a photo, in plain words. (The catalogue's own lines are written for the tool, not for a photo in hand.) */
    private val ON_A_PHOTO = mapOf(
        "scrubber" to ("Hide faces and location" to "A copy that's safe to post"), "fitit" to ("Fit under a size limit" to "Small enough for any upload"),
        "converter" to ("Change its format" to "JPG, PNG, WebP or PDF"), "media" to ("Cut out or retouch it" to "New background, passport photo, better light"),
        "scancsv" to ("Copy a table" to "A printed table as Excel"), "receipts" to ("Keep it as a receipt" to "With its warranty and return date"),
        "translate" to ("Translate the words" to "Read a sign or menu in your language"), "identify" to ("What is this?" to "Names a plant, an animal or a thing"),
        "sorted" to ("Track a bill" to "The due date in your calendar"), "lens" to ("Read it aloud" to "Hear the words, or get the gist"),
        "pricecheck" to ("Compare prices" to "Which pack costs less for what you get"), "codes" to ("Read its QR code" to "See where it leads before you open it"),
        "safety" to ("Is this a scam?" to "Checks a message or a code in the photo"), "colorvision" to ("Tell colors apart" to "Shifts the ones that look the same to you"),
        "stitch" to ("Join screenshots" to "One tall picture, nothing repeated"), "share" to ("Send it nearby" to "To another phone on your Wi-Fi"),
        "zipmaker" to ("Zip it" to "One zip to attach"))
    /** Words that fit what was brought: "Hide private photos" isn't said of a PDF. */
    private fun worded(route: String, kind: Kind): Pair<String, String>? = when {
        route == "vault" && kind == Kind.PDF -> "Lock it away" to "In the Vault, opened only with your screen lock"
        route == "vault" && kind == Kind.VIDEO -> "Hide private videos" to "In the Vault, opened only with your screen lock"
        route == "media" && kind == Kind.VIDEO -> "Shrink a video" to "Smaller, ready to send"
        route == "lens" && kind == Kind.PDF -> "Read it aloud" to "Listen to it, or get the gist"
        route == "docs" -> "Scan it as a document" to "Straight, clean and searchable"
        kind == Kind.IMAGE && route in ON_A_PHOTO -> ON_A_PHOTO[route]
        kind == Kind.VIDEO && route == "video" -> "Trim or shrink it" to "Cut it, mute it, or make it small enough to send"
        else -> null
    }

    /** The person's own saved tools that start with this kind. */
    fun own(kind: Kind, mine: List<Chain>): List<Job> = mine.filter { it.steps.isNotEmpty() && it.start == kind && it.problem(kind) == null }
        .map { Job("own-" + it.id, it.name, it.line, it) }
}

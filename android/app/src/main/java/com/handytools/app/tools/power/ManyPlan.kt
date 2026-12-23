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
enum class PileKind { RECEIPT, CARD, PRIVATE, PAGE, OTHER, /** The reader didn't answer: never called "not a receipt". */ UNREAD }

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
    fun kindOf(text: String, receipt: Boolean, card: Boolean): PileKind = when {
        receipt -> PileKind.RECEIPT
        card -> PileKind.CARD
        PRIVATE.containsMatchIn(text) || CARD_NUMBER.containsMatchIn(text) -> PileKind.PRIVATE
        text.split(Regex("\\s+")).count { w -> w.count { it.isLetter() } > 1 } >= 40 -> PileKind.PAGE
        else -> PileKind.OTHER
    }
    /** What to lead with: what at least half of them are. Null when it isn't clear, and then nothing is guessed. */
    fun lead(seen: Collection<PileKind>, of: Int): PileKind? =
        seen.groupingBy { it }.eachCount().filterKeys { it != PileKind.OTHER && it != PileKind.UNREAD }.maxByOrNull { it.value }?.takeIf { it.value * 2 >= of }?.key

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

    private fun job(t: HTool, inTurn: Boolean) = Job(t.route, HomeShelves.jobName(t.route) ?: t.name, t.blurb, route = t.route, inTurn = inTurn)
    /** The tools that take several of [kind]: first the ones that use them all together, then the ones that take them in turn. */
    fun tools(kind: Kind, catalogue: List<HTool> = ALL_TOOLS): List<Job> {
        val all = catalogue.distinctBy { it.route }
        val together = all.filter { it.several?.together?.contains(kind) == true }
        return together.map { job(it, false) } + all.filter { it !in together && it.several?.inTurn?.contains(kind) == true }.map { job(it, true) }
    }
    /** The person's own saved tools that start with this kind. */
    fun own(kind: Kind, mine: List<Chain>): List<Job> = mine.filter { it.steps.isNotEmpty() && it.start == kind && it.problem(kind) == null }
        .map { Job("own-" + it.id, it.name, it.steps.joinToString("  ›  ") { s -> s.title }, it) }
}

package com.handytools.app.tools.builder

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Show it once" (the iPhone's ShowOnce): the person hands over one thing as it was and the same thing as they want it, and Tenzy works
 * out the steps. What can be measured is measured (kind, size, format, pages, length, sound, language, words); what can't is said, never
 * guessed in silence. The steps are then really run on the "before", so the person sees Tenzy's own version before keeping anything.
 */
object ShowOnce {
    /** What is known about one side of the example. */
    data class Facts(val kind: Kind, val ext: String = "", val bytes: Long = 0, val width: Int = 0, val height: Int = 0, val hasPlace: Boolean = false, val seeThrough: Boolean = false,
                     val faces: Int = 0, /** The words on each page of a PDF. */ val pages: List<String> = emptyList(), val locked: Boolean = false, val seconds: Double = 0.0, val sound: Boolean = false,
                     /** The words in it: typed, printed in the picture, or in the PDF. */ val text: String = "", val lang: String? = null)
    data class Reading(val steps: List<Step>, val unsure: String? = null)

    private val photo = setOf(Kind.IMAGE, Kind.PHOTO_FILE)
    private class Finding { val steps = ArrayList<Step>(); var unsure: String? = null; fun add(b: Block, vararg s: Pair<String, String>) { steps += Step(b, mapOf(*s)) }; fun has(vararg b: Block) = steps.any { it.block in b } }

    /** The steps that turn [a] into [b]; no steps when nothing in the app does that. */
    fun read(a: Facts, b: Facts): Reading {
        val r = Finding(); val x = a.kind; val y = b.kind; val sheet = b.ext.lowercase() in listOf("csv", "tsv", "xlsx")
        when {
            x in photo && y in photo -> picture(a, b, r)
            x in photo && y == Kind.TEXT -> { r.add(Block.READ_TEXT); words(a, b, r) }
            x in photo && y == Kind.PDF -> r.add(Block.PHOTO_PDF)
            x in photo && y == Kind.FILE && sheet -> { r.add(Block.READ_TEXT); r.add(Block.MAKE_TABLE) }
            x == Kind.TEXT && y == Kind.TEXT -> words(a, b, r)
            x == Kind.TEXT && y == Kind.PDF -> r.add(Block.TEXT_PDF)
            x == Kind.TEXT && y == Kind.AUDIO -> r.add(Block.READ_ALOUD)
            x == Kind.TEXT && y in photo -> r.add(Block.MAKE_QR)
            x == Kind.TEXT && y == Kind.FILE && sheet -> r.add(Block.MAKE_TABLE)
            x == Kind.PDF && y == Kind.PDF -> document(a, b, r)
            x == Kind.PDF && y == Kind.TEXT -> { r.add(Block.PDF_TEXT); words(a, b, r) }
            x == Kind.VIDEO && y == Kind.VIDEO -> film(a, b, r)
            x == Kind.VIDEO && y == Kind.AUDIO -> r.add(Block.VIDEO_AUDIO)
            x == Kind.VIDEO && y in photo -> r.add(Block.VIDEO_STILL)
            x == Kind.VIDEO && y == Kind.FILE && b.ext.lowercase() == "gif" -> r.add(Block.VIDEO_GIF)
            x == Kind.VIDEO && y == Kind.TEXT -> { r.add(Block.VIDEO_AUDIO); spoken(a, b, r) }
            x == Kind.AUDIO && y == Kind.TEXT -> spoken(a, b, r)
            x == Kind.AUDIO && y == Kind.AUDIO && (a.ext.lowercase() == b.ext.lowercase() || abs(a.seconds - b.seconds) > 1) -> {
                r.add(Block.VOICE_CHANGE, "voice" to "chipmunk"); r.unsure = "The sound changed, but not how. Pick the voice in the step."
            }
        }
        if (r.steps.isEmpty() && r.unsure == null) r.unsure = if (a == b) "These two are the same. Choose the finished one as the second." else NONE
        return Reading(r.steps, r.unsure)
    }
    const val NONE = "None of Tenzy's steps turns the first into the second."
    private fun format(e: String) = e.lowercase().let { if (it == "jpeg") "jpg" else it }

    private fun picture(a: Facts, b: Facts, r: Finding) {
        // The same shape of picture, whatever its size.
        val near = a.width > 0 && a.height > 0 && b.width > 0 && b.height > 0 && abs(a.width.toDouble() / a.height - b.width.toDouble() / b.height) < 0.02
        if (b.seeThrough && !a.seeThrough) r.add(Block.CUTOUT)
        if (a.faces > 0 && b.faces == 0 && !b.seeThrough && near) r.add(Block.HIDE_SENSITIVE)
        val resized = a.width > 0 && b.width > 0 && (a.width != b.width || a.height != b.height)
        val known = "${b.width}x${b.height}" in listOf("413x531", "600x600", "1080x1080", "1080x1350", "1920x1080")
        val turned = a.width == b.height && a.height == b.width && a.width != a.height
        if (resized && !turned && (known || (!near && !b.seeThrough))) r.add(Block.RESIZE_PHOTO, "size" to "${b.width}x${b.height}")
        val changed = a.ext.isNotEmpty() && b.ext.isNotEmpty() && format(a.ext) != format(b.ext)
        // A cut-out is always a PNG, and shrinking makes a JPG: neither is a change of format anyone asked for.
        val smaller = a.bytes > 0 && b.bytes > 0 && b.bytes < a.bytes * 0.7 && !b.seeThrough && !known
        val converts = changed && !b.seeThrough && !(smaller && format(b.ext) == "jpg") && format(b.ext) in listOf("jpg", "png")
        if (a.hasPlace && !b.hasPlace && !r.has(Block.CUTOUT, Block.HIDE_SENSITIVE, Block.RESIZE_PHOTO)) r.add(Block.STRIP_LOCATION)
        if (converts) r.add(Block.CONVERT, "format" to format(b.ext).uppercase()) else if (smaller) r.add(Block.SHRINK, "mb" to limit(b.bytes, TextTidy.LIMITS))
        if (turned) r.unsure = "The picture was turned. Tenzy has no step for turning a photo yet."
        else if (r.steps.isEmpty()) r.unsure = "The two pictures are the same size and kind, so what changed can't be measured. Add the step yourself in a new tool."
    }
    /** The smallest usual limit it fits under, as the step's own list has it. */
    private fun limit(bytes: Long, list: List<Double>): String { val mb = bytes / 1_000_000.0; return StepRule.short(list.firstOrNull { mb <= it } ?: list.last()) }

    /** What happened to the words, after any step that got them out of a picture or a PDF. */
    private fun words(a: Facts, b: Facts, r: Finding) {
        val old = count(a.text); val new = count(b.text)
        if (old == 0 || new == 0) return
        val from = a.lang; val to = b.lang
        if (from != null && to != null && base(from) != base(to)) {
            // Languages take different numbers of words for the same thing, so only a clear cut counts as one.
            if (new < old * 0.45 && old >= 40) r.steps += Step(Block.SUMMARIZE, sentences(b.text))
            r.add(Block.TRANSLATE, "to" to base(to)); return
        }
        val lines = b.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (new < old && lines.isNotEmpty() && lines.all { detail.matches(it) && plain(it) in plain(a.text) }) { r.add(Block.PULL_DETAILS); return }
        if ("?" in a.text && "://" in a.text && a.text != b.text && stripped(a.text) == stripped(b.text)) { r.add(Block.CLEAN_LINKS); return }
        if (plain(a.text) == plain(b.text)) { if (a.text != b.text && r.steps.isEmpty()) r.add(Block.CLEAN_TEXT); return }       // read off a picture, the same words are just what was read
        val before = tokens(a.text).toSet(); val after = tokens(b.text); val kept = if (after.isEmpty()) 0.0 else after.count { it in before }.toDouble() / after.size
        if (new < old * 0.6) { r.steps += Step(Block.SUMMARIZE, sentences(b.text)); return }
        if (kept > 0.97 && r.steps.isEmpty()) { r.add(Block.CLEAN_TEXT); return }
        if (kept > 0.85 && r.steps.isNotEmpty()) return      // reading a picture is never letter for letter
        r.add(Block.REWRITE, "style" to TextTidy.rewriteStyle(null)); r.unsure = "The words were changed. Pick how in the rewrite step."
    }
    /** Speech written out. What was said isn't known here, only for how long: far fewer words than that is a summary. */
    private fun spoken(a: Facts, b: Facts, r: Finding) { r.add(Block.SPEECH_TEXT); if (a.seconds > 40 && count(b.text) < a.seconds * 0.7) r.steps += Step(Block.SUMMARIZE, sentences(b.text)) }
    private fun base(l: String) = l.takeWhile { it != '-' && it != '_' }.lowercase()
    private fun tokens(t: String) = t.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    /** Written without spaces: about two letters a word. */
    private fun count(t: String) = max(tokens(t).size, t.count { it.code in 0x3040..0x30FF || it.code in 0x4E00..0x9FFF } / 2)
    private fun plain(t: String) = t.lowercase().filter { it.isLetterOrDigit() }
    private fun stripped(t: String) = t.replace(Regex("[?#][^\\s]*"), "")
    private val detail = Regex("""^(?:[A-Za-z ]{1,12}: ?)?(?:https?://\S+|www\.\S+|\S+@\S+\.\S+|\+?[\d ().-]{7,})$""")
    private fun sentences(t: String): Map<String, String> {
        val lines = t.lines().map { it.trim() }.filter { it.isNotEmpty() }; val marks = lines.count { it.first() in "•-*–" }
        if (marks >= 2 && marks * 2 >= lines.size) return mapOf("sentences" to min(8, marks).toString(), "format" to "bullets")
        return mapOf("sentences" to Regex("""[.!?]+["”’)]*(?=\s|$)|[。！？।]+""").findAll(t).count().coerceIn(1, 8).toString())
    }

    private fun document(a: Facts, b: Facts, r: Finding) {
        // Nothing else can be read in a locked one.
        if (b.locked && !a.locked) { r.add(Block.PDF_LOCK, "password" to ""); r.unsure = "Type the password you want in the step. It's asked for, never copied from your example."; return }
        if (b.pages.isNotEmpty() && b.pages.size < a.pages.size) r.add(Block.PDF_PAGES, "pages" to kept(a.pages, b.pages))
        val share = if (a.pages.isEmpty()) 1.0 else max(1, b.pages.size).toDouble() / a.pages.size
        if (a.bytes > 0 && b.bytes > 0 && b.bytes < a.bytes * share * 0.7) r.add(Block.PDF_SHRINK, "mb" to limit(b.bytes, TextTidy.PDF_LIMITS.map { it.toDouble() }))
        if (r.steps.isEmpty()) r.unsure = "The two PDFs have the same pages and size, so what changed can't be measured. Add the step yourself in a new tool."
    }
    /** "1-3, 5": which pages stayed, matched by their words, in order. */
    private fun kept(a: List<String>, b: List<String>): String {
        var at = 0; val runs = ArrayList<IntArray>()
        for (p in b) {
            val i = (at until a.size).firstOrNull { plain(a[it]) == plain(p) && plain(p).isNotEmpty() } ?: return "1-${b.size}"
            at = i + 1; val l = runs.lastOrNull(); if (l != null && l[1] == i) l[1] = i + 1 else runs += intArrayOf(i + 1, i + 1)
        }
        return runs.joinToString(", ") { if (it[0] == it[1]) "${it[0]}" else "${it[0]}-${it[1]}" }
    }

    private fun film(a: Facts, b: Facts, r: Finding) {
        if (b.seconds > 0 && a.seconds - b.seconds > max(0.6, a.seconds * 0.03)) {
            r.add(Block.VIDEO_TRIM, "side" to "first", "secs" to max(1, b.seconds.roundToInt()).toString())
            r.unsure = "It got shorter. This keeps the start; change it in the step if you kept another part or sped it up."
        } else if (a.seconds > 0 && b.seconds > a.seconds * 1.2) r.add(Block.VIDEO_SPEED, "speed" to "slow")
        val wide = a.width > a.height; val tall = b.height > b.width; val stories = abs(b.width.toDouble() / max(1, b.height) - 0.5625) < 0.02
        if (a.width > 0 && b.width > 0) {
            if (wide == tall && a.width != a.height && a.width == b.height && a.height == b.width) {
                r.add(Block.VIDEO_ROTATE, "turn" to "right")
                if (wide && stories) r.unsure = "It went from wide to tall. This turns it; swap in “Crop to tall” if the picture was cropped instead."
            } else if (wide && tall && stories) r.add(Block.VIDEO_VERTICAL)
        }
        if (a.sound && !b.sound) r.add(Block.VIDEO_MUTE)
        val share = if (a.seconds > 0 && b.seconds > 0) min(1.0, b.seconds / a.seconds) else 1.0
        if (a.bytes > 0 && b.bytes > 0 && b.bytes < a.bytes * share * 0.6) r.add(Block.VIDEO_SHRINK, "mb" to limit(b.bytes, TextTidy.VIDEO_LIMITS.map { it.toDouble() }))
        if (r.steps.isEmpty()) r.unsure = "The two videos are the same length, shape and size, so what changed can't be measured. Add the step yourself in a new tool."
    }

    /** Whether what the steps made is like the example: the same kind of thing, and nothing measured is left undone. */
    fun agrees(made: Facts, want: Facts, from: Facts): Boolean {
        if (made.kind != want.kind && !(made.kind in photo && want.kind in photo)) return false
        val steps = read(from, want).steps; val left = read(made, want).steps.map { it.block }.toMutableSet()
        // "Under 0.5 MB" is done once it is under 0.5 MB, however small the example happened to be.
        for (s in steps) if (s.block in listOf(Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK)) s.settings["mb"]?.toDoubleOrNull()?.let { if (made.bytes in 1..(it * 1_000_000).toLong()) left -= s.block }
        // A rewrite or a summary is never word for word the same; the rest should be done.
        return left.intersect(steps.map { it.block }.toSet()).minus(setOf(Block.REWRITE, Block.SUMMARIZE, Block.READ_TEXT, Block.CLEAN_TEXT)).isEmpty()
    }
}

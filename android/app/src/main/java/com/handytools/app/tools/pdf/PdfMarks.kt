package com.handytools.app.tools.pdf

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The pure maths and reading rules behind Sign, Fill a Form, Redact, Mark up and Make Searchable on Android — the same
 * rules as the iPhone's SignSpots, RedactFinder, MyDetails and PDFOverlay. No Android classes, so JVM tests hold them.
 * Every position is a fraction of the page as it is shown (0…1, top-left origin).
 */
data class NRect(val l: Float, val t: Float, val r: Float, val b: Float) {
    val width get() = r - l
    val height get() = b - t
    val cx get() = (l + r) / 2
    val cy get() = (t + b) / 2
    fun area() = max(0f, width) * max(0f, height)
    fun inset(dx: Float, dy: Float) = NRect(l + dx, t + dy, r - dx, b - dy)
    fun clamp() = NRect(l.coerceIn(0f, 1f), t.coerceIn(0f, 1f), r.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
    fun contains(x: Float, y: Float) = x in l..r && y in t..b

    companion object {
        /** The box between two finger positions, whichever way the drag went. */
        fun between(x1: Float, y1: Float, x2: Float, y2: Float) =
            NRect(min(x1, x2), min(y1, y2), max(x1, x2), max(y1, y2)).clamp()
    }
}

/** One line of words read from a page, with where it sits. */
data class OcrLine(val text: String, val box: NRect, /** Each word and where it stands, when the reader said. */ val words: List<Pair<String, NRect>> = emptyList())

object PageMath {
    /** The page's size as shown: a quarter turn swaps width and height. */
    fun shownSize(w: Float, h: Float, rotation: Int): Pair<Float, Float> =
        if (((rotation % 360) + 360) % 180 == 90) h to w else w to h

    /**
     * The PDF matrix (a b c d e f) that maps "shown page, origin bottom-left, in points" to the page's own space, for a
     * crop box (llx, lly)–(urx, ury) and the page's /Rotate. Drawing through it puts a mark where the person saw it.
     */
    fun shownToUser(llx: Float, lly: Float, urx: Float, ury: Float, rotation: Int): FloatArray = when (((rotation % 360) + 360) % 360) {
        90 -> floatArrayOf(0f, 1f, -1f, 0f, urx, lly)
        180 -> floatArrayOf(-1f, 0f, 0f, -1f, urx, ury)
        270 -> floatArrayOf(0f, -1f, 1f, 0f, llx, ury)
        else -> floatArrayOf(1f, 0f, 0f, 1f, llx, lly)
    }

    /** Apply a matrix to a point. */
    fun apply(m: FloatArray, x: Float, y: Float): Pair<Float, Float> = (m[0] * x + m[2] * y + m[4]) to (m[1] * x + m[3] * y + m[5])

    /** A fraction-of-page box (top-left origin) in shown points, origin bottom-left: x, y, width, height. */
    fun toShownPoints(r: NRect, shownW: Float, shownH: Float): FloatArray =
        floatArrayOf(r.l * shownW, (1 - r.b) * shownH, r.width * shownW, r.height * shownH)

    /** Where a picture of [aspect] (height / width) lands when centred at (cx, cy) and [w] of the page wide. */
    fun pictureBox(cx: Float, cy: Float, w: Float, aspect: Float, pageAspect: Float): NRect {
        // pageAspect = shown height / shown width; the picture's height as a fraction of page height.
        val h = w * aspect / pageAspect
        return NRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    }
}

/** Where a page asks to be signed or dated (the iPhone's SignSpots). */
object SignSpots {
    enum class Kind { SIGNATURE, DATE }
    data class Spot(val kind: Kind, val cx: Float, val cy: Float, val width: Float)

    private val signWords = Regex("""\b(signature|sign here|signed|sign)\b""")
    private val dateAlone = Regex("""^(date|dated|date signed)\b[:\s_.]*$""")
    private val dateColon = Regex("""\bdate\s*[:_]{1,}""")

    /** Initials sit in the bottom-right corner of a page. */
    const val INITIALS_X = 0.9f
    const val INITIALS_Y = 0.96f

    fun find(lines: List<OcrLine>): List<Spot> {
        val out = mutableListOf<Spot>()
        for (l in lines) {
            val t = l.text.lowercase().trim()
            val kind = when {
                signWords.containsMatchIn(t) && t.length < 60 && !t.contains("date") -> Kind.SIGNATURE
                dateAlone.containsMatchIn(t) || dateColon.containsMatchIn(t) -> Kind.DATE
                else -> null
            } ?: continue
            // Room after the label on the same line: write there. A label with nothing after it: write just above it.
            val room = 1 - l.box.r
            val width = if (kind == Kind.SIGNATURE) 0.28f else 0.18f
            val (cx, cy) = if (room > width + 0.04f) {
                min(0.95f - width / 2, l.box.r + 0.02f + width / 2) to (l.box.cy - l.box.height * 0.15f)
            } else {
                (l.box.l + width / 2) to max(0.03f, l.box.t - l.box.height * 1.1f)
            }
            if (out.none { it.kind == kind && abs(it.cy - cy) < 0.02f && abs(it.cx - cx) < 0.1f }) out += Spot(kind, cx, cy, width)
        }
        return out
    }
}

/** Redact's helpers: find personal details for you, and prove afterwards that what was hidden is gone. */
object RedactFinder {
    private val email = Regex("""[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}""", RegexOption.IGNORE_CASE)
    private val labelled = Regex("""\b(account|acct|sort code|routing|iban|swift|ssn|social security|passport|licen[cs]e|member|policy)\b.{0,12}[A-Z0-9-]{4,}""", RegexOption.IGNORE_CASE)
    private val street = Regex("""\b\d{1,5}\s+([A-Z][a-z]+\s){1,3}(street|st|road|rd|avenue|ave|lane|ln|drive|dr|close|way|court|ct|boulevard|blvd|place|pl)\b""", RegexOption.IGNORE_CASE)

    /** A line that holds a phone, card, account or ID number, an email, or a licence-plate-like code. */
    fun looksPersonal(raw: String): Boolean {
        val s = raw.trim()
        if (s.length < 3) return false
        if (s.contains("@") && s.contains(".")) return true
        val digits = s.count { it.isDigit() }
        val letters = s.count { it.isLetter() }
        if (digits >= 7) return true
        val compact = s.filter { it.isLetterOrDigit() }
        // A plate or ID code is capitals and digits ("AB12 CDE"); "Page 2" or "Room 101" is an ordinary word with a number.
        if (compact.length in 5..8 && digits >= 1 && letters >= 1 && compact.length.toDouble() / s.length > 0.7 && !Regex("[a-z]{3}").containsMatchIn(s)) return true
        return false
    }

    private val number = Regex("""[+(]{0,2}\d(?:[\d ().\-]*\d)?""")
    private val day = Regex("""\d{4}-\d{2}-\d{2}|\d{1,2}[.-]\d{1,2}[.-]\d{4}""")
    private val price = Regex("""\d{1,3}(?:,\d{3})*\.\d{2}|\d+\.\d{2}""")
    private val code = Regex("""\b(?:account|acct|sort code|routing|iban|swift|ssn|social security|passport|licen[cs]e|member|policy)\b(?:\s*(?:number|no\.?|#|id))?\s*[:#]?\s*((?=[A-Z0-9-]*\d)[A-Z0-9-]{4,}(?: (?:(?=[A-Z0-9-]*\d)[A-Z0-9-]{2,}|(?-i:[A-Z]{4})))*)""", RegexOption.IGNORE_CASE)
    private const val NAME = "((?:[A-Z][\\p{L}'’-]+)(?: [A-Z]\\.)?(?: [A-Z][\\p{L}'’-]+){1,2})"
    private val named = listOf(Regex("(?i:\\bdear)\\s+(?:(?:Mr|Mrs|Ms|Miss|Dr)\\.?\\s+)?$NAME"), Regex("\\b(?:Mr|Mrs|Ms|Miss)\\.?\\s+((?:[A-Z][\\p{L}'’-]+)(?: [A-Z][\\p{L}'’-]+)?)"), Regex("(?i:\\b(?:full name|name|tenant|patient|customer|employee|client|holder|insured|applicant))\\s*:\\s*$NAME"),
        Regex(NAME + "\\s*\\((?i:the )?(?i:tenant|landlord|buyer|seller|employee|employer|client|patient|borrower|lender|customer|contractor|insured)\\)"))
    private val firm = Regex("""\b(LLC|Inc|Ltd|GmbH|Corp|Company|Bank|Clinic|Homes|Services|Group)\b""")

    /** The people a page names, where it says so itself: "Dear Sam Taylor", "Name: …", "Sam Taylor (tenant)". Not every capitalised pair of words. */
    fun names(lines: List<OcrLine>): Set<String> = lines.flatMap { l -> named.flatMap { r -> r.findAll(l.text).map { it.groupValues[1].trim() }.toList() } }.filter { !firm.containsMatchIn(it) }.toSet()

    private fun ranges(text: String, names: Collection<String>): List<IntRange> {
        val out = ArrayList<IntRange>()
        email.findAll(text).forEach { out += it.range }; street.findAll(text).forEach { out += it.range }
        code.findAll(text).forEach { m -> m.groups[1]?.let { out += it.range } }
        number.findAll(text).forEach { m -> if (m.value.count { it.isDigit() } >= 7 && !day.matches(m.value) && !m.value.trim().split(' ').all { price.matches(it) }) out += m.range }
        for (n in names) { var i = text.indexOf(n, ignoreCase = true); while (i >= 0) { out += i until i + n.length; i = text.indexOf(n, i + n.length, ignoreCase = true) } }
        return out
    }

    /** Boxes over the personal details on a page, a touch bigger than the words so nothing peeks out: the number, the address or the name itself, not
     *  the whole sentence round it (23 Dec: the rent clause was blacked out and the tenant's name stayed). [names]: people named on any page. */
    fun find(lines: List<OcrLine>, names: Set<String> = names(lines)): List<NRect> = lines.flatMap { l ->
        val hits = ranges(l.text, names)
        // Without the words' places the whole line goes; with them, only a line that is a code in itself ("AB12 CDE").
        val whole = if (l.words.isEmpty()) hits.isNotEmpty() || looksPersonal(l.text) || labelled.containsMatchIn(l.text) else hits.isEmpty() && l.text.count { it.isDigit() } < 7 && looksPersonal(l.text)
        if (whole) return@flatMap listOf(l.box)
        // Where each word stands in the line's own text.
        var at = 0; val spots = l.words.map { (w, b) -> val i = l.text.indexOf(w, at).let { if (it < 0) at else it }; at = i + w.length; (i until i + w.length) to b }
        hits.mapNotNull { h -> spots.filter { (r, _) -> r.first <= h.last && h.first <= r.last }.map { it.second }.takeIf { it.isNotEmpty() }?.let { bs -> NRect(bs.minOf { it.l }, bs.minOf { it.t }, bs.maxOf { it.r }, bs.maxOf { it.b }) } }
    }.map { it.inset(-0.004f, -0.003f).clamp() }.distinct()

    /** How much of [a] lies inside [b] (0…1). */
    fun covered(a: NRect, b: NRect): Float {
        val l = max(a.l, b.l); val t = max(a.t, b.t); val r = min(a.r, b.r); val bt = min(a.b, b.b)
        if (r <= l || bt <= t || a.area() <= 0f) return 0f
        return ((r - l) * (bt - t)) / a.area()
    }

    fun norm(s: String): String = s.lowercase().filter { it.isLetterOrDigit() || it == ' ' }

    /** How much of [a] lies under the boxes together: two boxes that each cover half of it cover all of it. */
    fun under(a: NRect, boxes: List<NRect>): Float = minOf(1f, boxes.sumOf { covered(a, it).toDouble() }.toFloat())

    /** A word a fifth or more of which is under black counts as hidden, whole: half a name gives the name away. */
    const val HIDDEN_SHARE = 0.2f

    /** The words under the boxes (what the person meant to hide), 2 letters or more, once each. */
    fun hiddenWords(lines: List<OcrLine>, boxes: List<NRect>): List<String> =
        lines.flatMap { l -> if (l.words.isEmpty()) (if (under(l.box, boxes) >= HIDDEN_SHARE) l.text.split(Regex("\\s+")) else emptyList()) else l.words.filter { (_, b) -> under(b, boxes) >= HIDDEN_SHARE }.map { it.first } }
            .map(::norm).map { it.trim() }.filter { it.length >= 2 }.distinct().sorted()

    /** Whether a hidden word stands in [text]: four letters or more anywhere; two or three ("Ann", "Li", "950") as a word of its own, or "Annual" would count. */
    fun stands(hidden: String, text: String): Boolean {
        val t = norm(text); val h = norm(hidden).trim()
        if (h.isEmpty()) return false
        if (h.length >= 4) return t.replace(" ", "").contains(h.replace(" ", ""))
        return Regex("(^|\\s)" + Regex.escape(h) + "(\\s|$)").containsMatchIn(t)
    }

    /** Which hidden words can still be found in the finished file's text. */
    fun stillFound(hidden: List<String>, fileText: String): List<String> = hidden.filter { stands(it, fileText) }

    /**
     * What of a word read from the finished, blacked-out picture may be written back as invisible text, so the page can still be searched:
     * not a word that comes within half its height of black, nor one that is (or holds) a hidden word the reader made up from what sticks out beside it.
     */
    fun mayWriteBack(word: String, box: NRect, boxes: List<NRect>, hidden: Collection<String>): Boolean {
        val pad = box.height * 0.5f
        val near = NRect(box.l - pad, box.t - pad, box.r + pad, box.b + pad)
        if (boxes.any { covered(near, it) > 0f }) return false
        return hidden.none { stands(it, word) }
    }
}

/** The details forms keep asking for, typed once (the iPhone's MyDetails). Only empty fields are filled. */
data class MyDetails(
    val first: String = "", val last: String = "", val email: String = "", val phone: String = "", val street: String = "",
    val city: String = "", val region: String = "", val postcode: String = "", val country: String = "", val birth: String = "",
) {
    val isEmpty get() = this == MyDetails()

    /** The value for a form field, from its label. Order matters: "first name" before "name", "date of birth" before "date". */
    fun value(label: String, today: String): String? {
        val l = label.lowercase().replace(Regex("[_\\-.:]+"), " ")
        fun has(p: String) = Regex(p).containsMatchIn(l)
        val full = listOf(first, last).filter { it.isNotEmpty() }.joinToString(" ")
        val pick = when {
            has("""\b(first|given|fore)\s?name\b""") -> first
            has("""\b(last|family|sur)\s?name\b|\bsurname\b""") -> last
            has("""\be\s?mail\b""") -> email
            has("""\b(phone|mobile|cell|tel|telephone)\b""") -> phone
            has("""\b(birth|dob|born)\b""") -> birth
            has("""\b(post\s?code|zip|postal)\b""") -> postcode
            has("""\b(city|town)\b""") -> city
            has("""\b(state|county|province|region)\b""") -> region
            has("""\bcountry\b""") -> country
            has("""\b(address|street)\b""") -> street
            has("""\b(full\s?name|your\s?name|name of applicant|applicant|^name$|^name\b)""") -> full
            has("""\b(date|today)\b""") && !has("""\b(expir\w*|issue\w*|valid\w*|start|end|from|to|until)\b""") -> today
            else -> null
        }
        return pick?.takeIf { it.isNotEmpty() }
    }
}

/** Mark up: the words under each highlight, page by page, in reading order — the summary of what was marked. */
object Highlights {
    fun lines(pageLines: List<List<OcrLine>>, rects: List<List<NRect>>): List<Pair<Int, String>> {
        val out = mutableListOf<Pair<Int, String>>()
        pageLines.forEachIndexed { i, lines ->
            val rs = rects.getOrNull(i).orEmpty()
            if (rs.isEmpty()) return@forEachIndexed
            lines.sortedBy { it.box.t }.forEach { l ->
                if (rs.any { RedactFinder.covered(l.box, it.inset(-0.01f, -0.01f)) > 0.4f }) out += (i + 1) to l.text
            }
        }
        return out
    }
}

/** A form's field as a simple row to fill (the iPhone's PDFForm.Field). */
data class FormField(
    val id: String, val page: Int, val name: String, val kind: Kind, val value: String,
    val options: List<String> = emptyList(), val multiline: Boolean = false,
    /** Where it sits, for reading order: top of the page first (PDF y grows upward), then left to right. */
    val top: Float = 0f, val left: Float = 0f,
) {
    enum class Kind { TEXT, CHECKBOX, CHOICE }

    companion object {
        /** Reading order: page, then top to bottom, then left to right. */
        fun ordered(fields: List<FormField>): List<FormField> = fields.sortedWith(Comparator { a, b ->
            when {
                a.page != b.page -> a.page - b.page
                abs(a.top - b.top) > 4 -> if (a.top > b.top) -1 else 1
                else -> a.left.compareTo(b.left)
            }
        })

        /** A friendly name for a field with no label of its own. */
        fun fallbackName(kind: Kind, n: Int) = (if (kind == Kind.CHECKBOX) "Checkbox" else "Field") + " $n"
    }
}

/** Make Searchable: does the PDF already carry real words (so reading it again adds little)? */
object Searchable {
    fun hasText(text: String) = text.trim().length >= 20
    fun words(text: String) = text.split(Regex("\\s+")).count { it.isNotBlank() }
    fun letters(text: String) = text.count { it.isLetterOrDigit() }
    /** Letters and numbers only, lower case: how a line is looked for in what a page already holds. */
    fun key(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
}

/** Annotate's marks sit on the line (the iPhone's 24 Dec Annotate): a sweep across words becomes one box per line, round just the
 *  words it touched, top to bottom of the letters. With no words under it (a scan, a picture) the sweep stays as drawn. Pure. */
object LineSnap {
    fun snap(sweep: NRect, words: List<NRect>): List<NRect> {
        val hit = words.filter { w -> val cy = (w.t + w.b) / 2; val half = (w.b - w.t) / 2
            cy >= sweep.t - half && cy <= sweep.b + half && w.r > sweep.l && w.l < sweep.r }
        if (hit.isEmpty()) return listOf(sweep)
        // Words whose middles stand within half a letter of each other are one line.
        val lines = ArrayList<MutableList<NRect>>()
        for (w in hit.sortedBy { (it.t + it.b) / 2 }) {
            val last = lines.lastOrNull()
            if (last != null && kotlin.math.abs((w.t + w.b) / 2 - last.map { (it.t + it.b) / 2 }.average().toFloat()) < (w.b - w.t) * 0.5f) last += w else lines += mutableListOf(w)
        }
        return lines.map { l -> NRect(l.minOf { it.l }, l.minOf { it.t }, l.maxOf { it.r }, l.maxOf { it.b }) }
    }
}

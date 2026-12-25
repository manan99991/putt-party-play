package com.handytools.app.tools.accident

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Car Accident Kit (twin of iOS AccidentKit): the other driver's details from the licence barcode (AAMVA PDF417),
 * the insurance card's text and the number plate, and one PDF report for the insurer. Everything stays on the phone.
 */
object AccidentKit {

    data class Driver(
        val name: String = "", val licence: String = "", val state: String = "", val address: String = "",
        val birth: String = "", val phone: String = "", val insurer: String = "", val policy: String = "",
        val plate: String = "", val car: String = "",
    ) {
        val isEmpty: Boolean get() = listOf(name, licence, insurer, policy, plate, phone).all { it.isEmpty() }
    }

    /** The fields from a licence's PDF417 barcode text, or null when it isn't a licence. */
    fun licence(fromBarcode: String): Driver? {
        val raw = fromBarcode
        if (!(raw.contains("ANSI") || raw.contains("AAMVA") || raw.contains("DAQ"))) return null
        val f = HashMap<String, String>()
        for (l in raw.split('\n', '\r', '\u001E', '\u001D')) {
            var line = l
            val at = line.indexOf("DLDAQ")
            if (at >= 0) line = line.substring(at + 2)
            if (line.length <= 3) continue
            val code = line.take(3)
            val value = line.drop(3).trim()
            if (code.all { it.isUpperCase() || it.isDigit() } && code !in f) f[code] = value
        }
        val first = f["DAC"] ?: f["DCT"] ?: ""
        val last = f["DCS"] ?: f["DAB"] ?: ""
        var name = listOf(first, f["DAD"] ?: "", last).filter { it.isNotEmpty() && it != "NONE" }.joinToString(" ") { cap(it) }
        if (name.isEmpty()) f["DAA"]?.let { name = it.replace(",", " ").split(" ").filter { w -> w.isNotEmpty() }.joinToString(" ") { w -> cap(w) } }
        val parts = mutableListOf<String>()
        f["DAG"]?.takeIf { it.isNotEmpty() }?.let { parts += titleCase(it) }
        f["DAI"]?.takeIf { it.isNotEmpty() }?.let { parts += titleCase(it) }
        f["DAJ"]?.takeIf { it.isNotEmpty() }?.let { parts += it }
        f["DAK"]?.takeIf { it.isNotEmpty() }?.let { parts += it.take(5) }
        val b = f["DBB"]
        val birth = if (b != null && b.length == 8) "${b.take(2)}/${b.substring(2, 4)}/${b.takeLast(4)}" else ""
        val d = Driver(name = name, licence = f["DAQ"] ?: "", state = f["DAJ"] ?: "", address = parts.joinToString(", "), birth = birth)
        return if (d.licence.isEmpty() && d.name.isEmpty()) null else d
    }

    private fun cap(w: String) = w.lowercase().replaceFirstChar { it.uppercase() }

    /** "2570 24TH STREET" -> "2570 24th Street". */
    fun titleCase(text: String): String = text.split(" ").filter { it.isNotEmpty() }.joinToString(" ") { w ->
        val lower = w.lowercase()
        if (lower.first().isLetter()) lower.replaceFirstChar { it.uppercase() } else lower
    }

    val insurers = listOf("State Farm", "GEICO", "Progressive", "Allstate", "USAA", "Liberty Mutual", "Farmers", "Nationwide",
        "American Family", "Travelers", "Erie", "Auto-Owners", "The Hartford", "Mercury", "Safeco", "Esurance",
        "Root", "Kemper", "MetLife", "Country Financial", "Shelter", "Infinity", "Direct Auto", "The General", "Dairyland")

    /** The insurer (whole words only: "Erie" is not in "series") and the policy number from a card's text. */
    fun insurance(fromText: String): Pair<String, String> {
        val low = fromText.lowercase()
        val insurer = insurers.firstOrNull { Regex("\\b" + Regex.escape(it.lowercase()) + "\\b").containsMatchIn(low) } ?: ""
        var policy = ""
        Regex("(?i)\\bpolicy\\s*(?:no\\.?|number|num|#)?\\s*[:#]?\\s*([A-Z0-9][A-Z0-9\\- ]{4,22}[A-Z0-9])").find(fromText)?.let { m ->
            val v = m.groupValues[1].lines().first()
            if (v.any { it.isDigit() }) policy = v.trim()
        }
        return insurer to policy
    }

    /** A plate: the first line of 5–8 letters and numbers once spaces are gone, with both letters and numbers. */
    fun plate(fromText: String): String {
        for (line in fromText.uppercase().lines()) {
            val joined = line.filter { it.isLetterOrDigit() }
            if (line.split(" ").filter { it.isNotEmpty() }.size > 3 || joined.length !in 5..8) continue
            if (joined.any { it.isDigit() } && joined.any { it.isLetter() }) return joined
        }
        return ""
    }

    data class Report(
        val whenMillis: Long = System.currentTimeMillis(), val place: String = "",
        val mine: Driver = Driver(), val other: Driver = Driver(), val witness: String = "", val notes: String = "",
        val injuries: Boolean = false, val police: String = "", val photos: List<Bitmap> = emptyList(),
    ) {
        /** Nothing in it that the person put there (the place fills itself in). */
        val isEmpty: Boolean get() = other == Driver() && mine == Driver() && photos.isEmpty() && !injuries && listOf(witness, notes, police).all { it.isBlank() }
    }

    private fun whenWhere(r: Report) = DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT).format(Date(r.whenMillis)) + (if (r.place.isEmpty()) "" else " · " + r.place)

    /** The facts, as "label: value", in the order an insurer asks for them. The PDF and the text say the same. */
    fun facts(r: Report, tr: (String) -> String): List<Pair<String?, List<String>>> {
        fun driver(title: String, d: Driver) = tr(title) to listOf("Name" to d.name, "Phone" to d.phone, "License" to listOf(d.licence, d.state).filter { it.isNotEmpty() }.joinToString(" · "),
            "Address" to d.address, "Insurer" to d.insurer, "Policy" to d.policy, "Plate" to d.plate, "Car" to d.car).filter { it.second.isNotEmpty() }.map { (k, v) -> tr(k) + ": " + v }
        return buildList {
            if (r.other != Driver()) add(driver("Other driver", r.other))
            if (r.mine != Driver()) add(driver("Me", r.mine))
            add(null to listOfNotNull(tr("Injuries") + ": " + tr(if (r.injuries) "Yes" else "None reported"), r.police.takeIf { it.isNotEmpty() }?.let { tr("Police report number") + ": " + it }, r.witness.takeIf { it.isNotEmpty() }?.let { tr("Witness") + ": " + it }))
            if (r.notes.isNotEmpty()) add(tr("What happened") to listOf(r.notes))
        }
    }
    fun text(r: Report, tr: (String) -> String): String =
        (listOf(tr("Accident report"), whenWhere(r)) + facts(r, tr).map { (h, l) -> (listOfNotNull(h) + l).joinToString("\n") }).joinToString("\n\n")

    data class Made(val file: File, val withoutPhotos: Boolean)
    /** Writes the PDF. On a phone that is nearly full the photos go in smaller, then not at all: the facts always get out. Null when not even those fit. */
    fun write(r: Report, out: File, tr: (String) -> String, writer: (Report, File) -> Unit = { x, f -> pdf(x, f, tr) }): Made? {
        for (side in listOf(2000, 1200, 700, 0)) {
            if (side == 0 && r.photos.isEmpty()) break
            val small = if (side == 0) emptyList() else r.photos.map { p -> val k = side.toFloat() / maxOf(p.width, p.height); if (k >= 1f) p else Bitmap.createScaledBitmap(p, (p.width * k).toInt().coerceAtLeast(1), (p.height * k).toInt().coerceAtLeast(1), true) }
            val ok = try { out.delete(); writer(r.copy(photos = small), out); out.length() > 0 } catch (_: Exception) { false } catch (_: OutOfMemoryError) { false }
            if (ok) return Made(out, withoutPhotos = side == 0)
        }
        out.delete(); return null
    }

    /** The insurer's report: the facts first, on as many pages as they need, the photos after, two to a page. `tr` translates fixed words. */
    fun pdf(r: Report, out: File, tr: (String) -> String) {
        val doc = PdfDocument()
        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(612, 792, pageNo++).create())
        var y = 48f
        val end = 744f
        fun text(s: String, size: Float, bold: Boolean = false, grey: Boolean = false) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size; color = if (grey) Color.DKGRAY else Color.BLACK
                typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
            val l = StaticLayout.Builder.obtain(s, 0, s.length, p, 516).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
            // Line by line onto the next page when this one is full (22 Dec: a long account ran off page one and was lost).
            var from = 0
            while (from < l.lineCount) {
                var to = from
                while (to < l.lineCount && y + l.getLineBottom(to) - l.getLineTop(from) <= end) to++
                if (to == from) {
                    if (y > 48f) { doc.finishPage(page); page = doc.startPage(PdfDocument.PageInfo.Builder(612, 792, pageNo++).create()); y = 48f; continue }
                    to = from + 1
                }
                val top = l.getLineTop(from).toFloat(); val bottom = l.getLineBottom(to - 1).toFloat()
                val c = page.canvas
                c.save(); c.translate(48f, y - top); c.clipRect(-4f, top, 520f, bottom); l.draw(c); c.restore()
                y += bottom - top; from = to
            }
            y += 6f
        }
        text(tr("Accident report"), 24f, bold = true)
        text(whenWhere(r), 11f, grey = true)
        y += 8f
        for ((heading, lines) in facts(r, tr)) {
            heading?.let { text(it, 14f, bold = true) }
            lines.forEach { text(it, 11f) }
            y += 6f
        }
        doc.finishPage(page)
        r.photos.chunked(2).forEach { pair ->
            page = doc.startPage(PdfDocument.PageInfo.Builder(612, 792, pageNo++).create())
            pair.forEachIndexed { k, img ->
                val box = RectF(48f, 48f + k * 352f, 564f, 48f + k * 352f + 336f)
                val s = minOf(box.width() / img.width, box.height() / img.height)
                val w = img.width * s; val h = img.height * s
                page.canvas.drawBitmap(img, null, RectF(box.centerX() - w / 2, box.centerY() - h / 2, box.centerX() + w / 2, box.centerY() + h / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            doc.finishPage(page)
        }
        out.outputStream().use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(out)
        doc.close()
    }
}

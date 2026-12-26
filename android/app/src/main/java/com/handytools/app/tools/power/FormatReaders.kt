package com.handytools.app.tools.power

/**
 * 26 Dec (formats-100): small readers for the kinds that had only a name or raw text on the page —
 * Photoshop pictures, fonts, ISO discs, calendars, contacts, mail, subtitles and map tracks.
 * Pure Kotlin (no Android types), so every reader is unit-tested on the computer (FormatReadersTest).
 * Every reader returns null instead of throwing: a bad file gets the plain "can't show" page, never a crash.
 */
object FormatReaders {

    // ---------------------------------------------------------------- what a file is, by its bytes
    /** Kinds FileSniff doesn't name: returns an ending ("psd", "ttf", "iso"...) or null. */
    fun extOf(h: ByteArray): String? {
        fun b(i: Int) = h.getOrNull(i)?.toInt()?.and(0xFF) ?: -1
        fun at(i: Int, s: String) = h.size >= i + s.length && s.indices.all { b(i + it) == s[it].code }
        return when {
            at(0, "8BPS") && b(4) == 0 && (b(5) == 1 || b(5) == 2) -> "psd"
            b(0) == 0 && b(1) == 1 && b(2) == 0 && b(3) == 0 && b(4) == 0 -> "ttf"
            at(0, "true") || at(0, "typ1") -> "ttf"
            at(0, "OTTO") -> "otf"
            at(0, "wOFF") -> "woff"
            at(0, "wOF2") -> "woff2"
            at(0, "ttcf") -> "ttc"
            b(0) == 0 && b(1) == 0 && b(2) == 1 && b(3) == 0 && b(4) in 1..64 && b(5) == 0 -> "ico"
            b(0) == 0xFF && b(1) == 0x0A -> "jxl"
            at(4, "JXL ") -> "jxl"
            at(0, "MThd") -> "mid"
            at(0, "Rar!") -> "rar"
            at(60, "BOOKMOBI") -> "mobi"
            at(0, "BEGIN:VCALENDAR") -> "ics"
            at(0, "BEGIN:VCARD") -> "vcf"
            at(0, "WEBVTT") -> "vtt"
            else -> null
        }
    }

    /** An ISO 9660 disc: the "CD001" mark at byte 32769 (sector 16). */
    fun isIso(head: ByteArray): Boolean = head.size >= 32774 && String(head, 32769, 5, Charsets.ISO_8859_1) == "CD001"

    // ---------------------------------------------------------------- Photoshop
    class Picture(val width: Int, val height: Int, val argb: IntArray)

    /** The flattened picture every PSD carries (raw or RLE, 8-bit RGB / grey / CMYK shown as RGB). */
    fun psd(d: ByteArray): Picture? = runCatching {
        fun u16(i: Int) = ((d[i].toInt() and 0xFF) shl 8) or (d[i + 1].toInt() and 0xFF)
        fun u32(i: Int) = ((d[i].toLong() and 0xFF) shl 24) or ((d[i + 1].toLong() and 0xFF) shl 16) or ((d[i + 2].toLong() and 0xFF) shl 8) or (d[i + 3].toLong() and 0xFF)
        if (String(d, 0, 4, Charsets.ISO_8859_1) != "8BPS") return null
        val big = u16(4) == 2
        val chans = u16(12); val h = u32(14).toInt(); val w = u32(18).toInt(); val depth = u16(22); val mode = u16(24)
        if (depth != 8 || w <= 0 || h <= 0 || w.toLong() * h > 40_000_000L || chans < 1) return null
        var p = 26
        p += 4 + u32(p).toInt()                       // colour mode data
        p += 4 + u32(p).toInt()                       // image resources
        p += if (big) 8 + ((u32(p) shl 32) or u32(p + 4)).toInt() else 4 + u32(p).toInt() // layers (skipped: the flat picture follows)
        val comp = u16(p); p += 2
        val n = w * h
        val planes = minOf(chans, if (mode == 4) 4 else if (mode == 1 || mode == 8) 1 else 3)
        val px = Array(planes) { ByteArray(n) }
        when (comp) {
            0 -> for (c in 0 until planes) { System.arraycopy(d, p + c * n, px[c], 0, n) }
            1 -> {
                val counts = IntArray(chans * h) { if (big) u32(p + it * 4).toInt() else u16(p + it * 2) }
                var q = p + chans * h * (if (big) 4 else 2)
                for (c in 0 until chans) for (y in 0 until h) {
                    val end = q + counts[c * h + y]; var x = 0
                    while (q < end && x < w) {
                        val k = d[q++].toInt()
                        if (k >= 0) { repeat(k + 1) { if (c < planes && x < w) px[c][y * w + x] = d[q]; x++; q++ } }
                        else if (k != -128) { val v = d[q++]; repeat(1 - k) { if (c < planes && x < w) px[c][y * w + x] = v; x++ } }
                    }
                    q = end
                }
            }
            else -> return null
        }
        fun v(c: Int, i: Int) = px[c][i].toInt() and 0xFF
        val out = IntArray(n) { i ->
            when (planes) {
                1 -> { val g = v(0, i); (0xFF shl 24) or (g shl 16) or (g shl 8) or g }
                4 -> { val k = 255 - v(3, i); val r = (255 - v(0, i)) * k / 255; val g = (255 - v(1, i)) * k / 255; val bb = (255 - v(2, i)) * k / 255
                       // Photoshop stores CMYK inverted (0 = full ink)
                       (0xFF shl 24) or ((255 - r) shl 16) or ((255 - g) shl 8) or (255 - bb) }
                else -> (0xFF shl 24) or (v(0, i) shl 16) or (v(1, i) shl 8) or v(2, i)
            }
        }
        Picture(w, h, out)
    }.getOrNull()


    // ---------------------------------------------------------------- fonts
    /** A WOFF (1.0) web font turned back into the TrueType/OpenType font inside it, so the phone can draw it. */
    fun woffToSfnt(d: ByteArray): ByteArray? = runCatching {
        fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
        fun u32(b: ByteArray, i: Int) = ((b[i].toLong() and 0xFF) shl 24) or ((b[i + 1].toLong() and 0xFF) shl 16) or ((b[i + 2].toLong() and 0xFF) shl 8) or (b[i + 3].toLong() and 0xFF)
        if (String(d, 0, 4, Charsets.ISO_8859_1) != "wOFF") return null
        val flavor = u32(d, 4); val n = u16(d, 12)
        if (n !in 1..200) return null
        data class T(val tag: Long, val off: Int, val comp: Int, val orig: Int, val sum: Long)
        val ts = (0 until n).map { i -> val p = 44 + i * 20; T(u32(d, p), u32(d, p + 4).toInt(), u32(d, p + 8).toInt(), u32(d, p + 12).toInt(), u32(d, p + 16)) }
        val o = java.io.ByteArrayOutputStream()
        fun w16(v: Int) { o.write(v shr 8 and 0xFF); o.write(v and 0xFF) }
        fun w32(v: Long) { w16((v shr 16).toInt() and 0xFFFF); w16(v.toInt() and 0xFFFF) }
        var es = 0; while ((1 shl (es + 1)) <= n) es++
        w32(flavor); w16(n); w16((1 shl es) * 16); w16(es); w16(n * 16 - (1 shl es) * 16)
        var at = 12L + n * 16
        val bodies = ts.map { t ->
            val raw = d.copyOfRange(t.off, t.off + t.comp)
            if (t.comp < t.orig) java.util.zip.Inflater().run { setInput(raw); val out = ByteArray(t.orig); var k = 0; while (k < t.orig && !finished()) { val r = inflate(out, k, t.orig - k); if (r == 0 && (needsInput() || needsDictionary())) break; k += r }; end(); out } else raw
        }
        ts.forEachIndexed { i, t -> w32(t.tag); w32(t.sum); w32(at); w32(t.orig.toLong()); at += (bodies[i].size + 3) / 4 * 4 }
        bodies.forEach { b -> o.write(b); repeat((4 - b.size % 4) % 4) { o.write(0) } }
        o.toByteArray()
    }.getOrNull()


    // ---------------------------------------------------------------- Apple iWork (Pages, Numbers, Keynote)
    /** Snappy (raw block) as iWork stores it. */
    fun snappy(src: ByteArray, from: Int = 0, to: Int = src.size): ByteArray? = runCatching {
        var p = from
        var len = 0L; var shift = 0
        while (true) { val c = src[p++].toInt() and 0xFF; len = len or ((c and 0x7F).toLong() shl shift); if (c < 0x80) break; shift += 7; if (shift > 35) return null }
        if (len > 200_000_000) return null
        val out = ByteArray(len.toInt()); var o = 0
        while (p < to && o < out.size) {
            val tag = src[p++].toInt() and 0xFF
            when (tag and 3) {
                0 -> {
                    var n = tag ushr 2
                    if (n >= 60) { val k = n - 59; n = 0; for (i in 0 until k) n = n or ((src[p++].toInt() and 0xFF) shl (8 * i)) }
                    n += 1; System.arraycopy(src, p, out, o, n); p += n; o += n
                }
                else -> {
                    val (n, off) = when (tag and 3) {
                        1 -> (((tag ushr 2) and 7) + 4) to (((tag ushr 5) shl 8) or (src[p++].toInt() and 0xFF))
                        2 -> { val v = (src[p].toInt() and 0xFF) or ((src[p + 1].toInt() and 0xFF) shl 8); p += 2; ((tag ushr 2) + 1) to v }
                        else -> { var v = 0; for (i in 0 until 4) v = v or ((src[p + i].toInt() and 0xFF) shl (8 * i)); p += 4; ((tag ushr 2) + 1) to v }
                    }
                    if (off <= 0 || off > o) return null
                    for (i in 0 until n) { out[o] = out[o - off]; o++ }
                }
            }
        }
        out
    }.getOrNull()

    /** An .iwa file's chunks (type 0, 3-byte length, Snappy) joined. */
    fun iwa(d: ByteArray): ByteArray? = runCatching {
        val all = java.io.ByteArrayOutputStream(); var p = 0
        while (p + 4 <= d.size) {
            if (d[p].toInt() != 0) return null
            val n = (d[p + 1].toInt() and 0xFF) or ((d[p + 2].toInt() and 0xFF) shl 8) or ((d[p + 3].toInt() and 0xFF) shl 16)
            all.write(snappy(d, p + 4, minOf(d.size, p + 4 + n)) ?: return null); p += 4 + n
        }
        all.toByteArray()
    }.getOrNull()

    /** The words in iWork protobuf messages: every length-delimited field that is clean text, in file order.
     *  (TSWP storage keeps a document's text as such strings; style and object names are short and filtered.) */
    fun iworkText(pb: ByteArray): String {
        val out = ArrayList<String>()
        fun scan(a: Int, b: Int, depth: Int) {
            var p = a
            while (p < b) {
                var key = 0L; var sh = 0
                while (p < b) { val c = pb[p++].toInt() and 0xFF; key = key or ((c and 0x7F).toLong() shl sh); if (c < 0x80) break; sh += 7; if (sh > 63) return }
                val field = key ushr 3
                if (field == 0L) return
                when ((key and 7).toInt()) {
                    0 -> { while (p < b && (pb[p].toInt() and 0x80) != 0) p++; p++ }
                    1 -> p += 8
                    5 -> p += 4
                    2 -> {
                        var n = 0L; sh = 0
                        while (p < b) { val c = pb[p++].toInt() and 0xFF; n = n or ((c and 0x7F).toLong() shl sh); if (c < 0x80) break; sh += 7; if (sh > 35) return }
                        if (n < 0 || p + n > b) return
                        val e = (p + n).toInt()
                        val txt = runCatching { java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(pb, p, e - p)).toString() }.getOrNull()
                        val letters = txt?.count { it.isLetter() } ?: 0
                        if (txt != null && txt.length >= 2 && letters * 2 >= txt.length && txt.none { it.code < 9 || it.code in 14..31 }
                            && (txt.contains(' ') || txt.length >= 12) && !Regex("^[A-Za-z]+(\\.[A-Za-z]+)+$|^[a-z]+-[a-z-]+$").matches(txt)) out += txt
                        else if (depth < 12) scan(p, e, depth + 1)
                        p = e
                    }
                    else -> return
                }
            }
        }
        scan(0, pb.size, 0)
        return out.distinct().joinToString("\n") { it.replace('\u2028', '\n').replace('\u2029', '\n').trim() }.trim()
    }

    // ---------------------------------------------------------------- ISO 9660 discs
    data class DiscFile(val path: String, val size: Long, val offset: Long = 0)

    /** The files on an ISO 9660 disc (names only, up to [most]); null when it isn't one. */
    fun isoFiles(read: (offset: Long, len: Int) -> ByteArray?, most: Int = 500): List<DiscFile>? = runCatching {
        val S = 2048L
        val pvd = read(16 * S, 2048) ?: return null
        if (String(pvd, 1, 5, Charsets.ISO_8859_1) != "CD001") return null
        fun le32(b: ByteArray, i: Int) = (b[i].toLong() and 0xFF) or ((b[i + 1].toLong() and 0xFF) shl 8) or ((b[i + 2].toLong() and 0xFF) shl 16) or ((b[i + 3].toLong() and 0xFF) shl 24)
        val out = mutableListOf<DiscFile>()
        val seen = HashSet<Long>()
        fun walk(lba: Long, size: Long, prefix: String, depth: Int) {
            if (depth > 8 || !seen.add(lba) || size > 4_000_000) return
            val dir = read(lba * S, size.toInt()) ?: return
            var i = 0
            while (i < dir.size && out.size < most) {
                val len = dir[i].toInt() and 0xFF
                if (len == 0) { i = ((i / 2048) + 1) * 2048; continue }
                if (i + 33 > dir.size) break
                val at = le32(dir, i + 2); val sz = le32(dir, i + 10); val flags = dir[i + 25].toInt()
                val nl = dir[i + 32].toInt() and 0xFF
                if (i + 33 + nl > dir.size) break
                val raw = String(dir, i + 33, nl, Charsets.ISO_8859_1)
                if (nl == 1 && (raw[0].code == 0 || raw[0].code == 1)) { i += len; continue }
                val name = raw.substringBefore(';').trimEnd('.')
                if (flags and 2 != 0) walk(at, sz, "$prefix$name/", depth + 1) else out += DiscFile(prefix + name, sz, at * S)
                i += len
            }
        }
        walk(le32(pvd, 156 + 2), le32(pvd, 156 + 10), "", 0)
        out
    }.getOrNull()

    // ---------------------------------------------------------------- calendars, contacts, mail, subtitles, maps
    /** One thing a person reads: a title line and its details. */
    data class Card(val title: String, val lines: List<String>)
    /** What the readable view of a text file is: its cards and the one action that lands it where it belongs. */
    data class Readable(val heading: String, val cards: List<Card>, val action: String?)

    /** A readable view for a text file Tenzy knows the shape of, or null to show it as plain text. */
    fun readable(name: String, text: String): Readable? = runCatching {
        val ext = name.substringAfterLast('.', "").lowercase()
        val t = text.trimStart('\uFEFF', ' ', '\r', '\n')
        when {
            ext == "ics" || t.startsWith("BEGIN:VCALENDAR") -> calendar(t)
            ext == "vcf" || t.startsWith("BEGIN:VCARD") -> contacts(t)
            ext == "eml" || ext == "mht" || looksLikeMail(t) -> mail(t)
            ext == "srt" || ext == "vtt" || t.startsWith("WEBVTT") -> subtitles(t)
            ext == "gpx" || (t.startsWith("<?xml") && t.contains("<gpx")) -> gpx(t)
            ext == "kml" || (t.startsWith("<?xml") && t.contains("<kml")) -> kml(t)
            else -> null
        }
    }.getOrNull()

    private fun unfold(t: String) = t.replace(Regex("\r?\n[ \t]"), "").lines()
    private fun prop(line: String): Pair<String, String>? {
        val c = line.indexOf(':'); if (c <= 0) return null
        return line.substring(0, c).substringBefore(';').uppercase() to line.substring(c + 1)
            .replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").trim()
    }

    /** "20261228T150000Z" -> "28 Dec 2026, 15:00 UTC"; "20261231" -> "31 Dec 2026". */
    fun icsDate(v: String): String {
        val m = Regex("""^(\d{4})(\d{2})(\d{2})(?:T(\d{2})(\d{2})\d{0,2}(Z?))?""").find(v.trim()) ?: return v
        val mon = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val (y, mo, d, hh, mm, z) = m.destructured
        val day = "${d.toInt()} ${mon.getOrElse(mo.toInt() - 1) { mo }} $y"
        return if (hh.isEmpty()) day else "$day, $hh:$mm" + if (z == "Z") " UTC" else ""
    }

    private fun calendar(t: String): Readable? {
        val cards = mutableListOf<Card>(); var cur: MutableMap<String, String>? = null
        for (l in unfold(t)) {
            when {
                l.startsWith("BEGIN:VEVENT") || l.startsWith("BEGIN:VTODO") -> cur = mutableMapOf()
                l.startsWith("END:VEVENT") || l.startsWith("END:VTODO") -> cur?.let { e ->
                    cards += Card(e["SUMMARY"]?.ifBlank { null } ?: "Event", listOfNotNull(
                        e["DTSTART"]?.let { "When: " + icsDate(it) + (e["DTEND"]?.let { end -> " – " + icsDate(end) } ?: "") },
                        e["LOCATION"]?.takeIf { it.isNotBlank() }?.let { "Where: $it" },
                        e["DESCRIPTION"]?.takeIf { it.isNotBlank() }?.take(300)))
                    cur = null
                }
                else -> cur?.let { e -> prop(l)?.let { (k, v) -> if (k !in e) e[k] = v } }
            }
        }
        return if (cards.isEmpty()) null else Readable(if (cards.size == 1) "1 event" else "${cards.size} events", cards, "calendar")
    }

    private fun contacts(t: String): Readable? {
        val cards = mutableListOf<Card>(); var cur: MutableList<Pair<String, String>>? = null
        for (l in unfold(t)) {
            when {
                l.startsWith("BEGIN:VCARD") -> cur = mutableListOf()
                l.startsWith("END:VCARD") -> cur?.let { c ->
                    val fn = c.firstOrNull { it.first == "FN" }?.second ?: c.firstOrNull { it.first == "N" }?.second?.split(';')?.filter { it.isNotBlank() }?.reversed()?.joinToString(" ")
                    cards += Card(fn?.ifBlank { null } ?: "Contact", c.mapNotNull { (k, v) ->
                        when (k) { "TEL" -> "Phone: $v"; "EMAIL" -> "Email: $v"; "ORG" -> "Work: " + v.replace(';', ' ').trim(); "ADR" -> "Address: " + v.split(';').filter { it.isNotBlank() }.joinToString(", "); else -> null }
                    })
                    cur = null
                }
                else -> cur?.let { c -> prop(l)?.let { c += it } }
            }
        }
        return if (cards.isEmpty()) null else Readable(if (cards.size == 1) "1 contact" else "${cards.size} contacts", cards, "contacts")
    }

    private fun looksLikeMail(t: String): Boolean {
        val head = t.substringBefore("\n\n").substringBefore("\r\n\r\n").lines().take(40)
        return head.count { Regex("^(From|To|Subject|Date|Received|Message-ID|MIME-Version):", RegexOption.IGNORE_CASE).containsMatchIn(it) } >= 2
    }

    /** "=?UTF-8?B?...?=" and "=?utf-8?Q?...?=" words, as people read them. */
    fun decodeWords(s: String): String = Regex("""=\?([^?]+)\?([BbQq])\?([^?]*)\?=""").replace(s) { m ->
        val cs = runCatching { charset(m.groupValues[1]) }.getOrDefault(Charsets.UTF_8)
        runCatching {
            if (m.groupValues[2].uppercase() == "B") String(java.util.Base64.getMimeDecoder().decode(m.groupValues[3]), cs)
            else String(qp(m.groupValues[3].replace('_', ' ')), cs)
        }.getOrDefault(m.value)
    }

    private fun qp(s: String): ByteArray {
        val o = java.io.ByteArrayOutputStream(); var i = 0
        val src = s.replace(Regex("=\r?\n"), "")
        while (i < src.length) {
            val c = src[i]
            if (c == '=' && i + 2 < src.length && src.substring(i + 1, i + 3).matches(Regex("[0-9A-Fa-f]{2}"))) { o.write(src.substring(i + 1, i + 3).toInt(16)); i += 3 }
            else { o.write(c.code and 0xFF); i++ }
        }
        return o.toByteArray()
    }

    private fun mail(t: String): Readable? {
        val sep = Regex("\r?\n\r?\n").find(t) ?: return null
        val headers = unfold(t.substring(0, sep.range.first)).mapNotNull { prop(it) }
        fun h(k: String) = headers.firstOrNull { it.first == k.uppercase() }?.second?.let { decodeWords(it).trim() }
        val body = mailBody(headers.firstOrNull { it.first == "CONTENT-TYPE" }?.second ?: "text/plain",
            headers.firstOrNull { it.first == "CONTENT-TRANSFER-ENCODING" }?.second ?: "", t.substring(sep.range.last + 1))
        val lines = listOfNotNull(h("From")?.let { "From: $it" }, h("To")?.let { "To: $it" }, h("Date")?.let { "Date: $it" }) + listOf(body.trim().take(4000))
        return Readable("Mail", listOf(Card(h("Subject")?.ifBlank { null } ?: "(no subject)", lines)), null)
    }

    private fun mailBody(type: String, enc: String, raw: String, depth: Int = 0): String {
        val boundary = Regex("""boundary="?([^";]+)"?""", RegexOption.IGNORE_CASE).find(type)?.groupValues?.get(1)
        if (boundary != null && depth < 4) {
            val parts = raw.split("--$boundary").drop(1).filter { !it.startsWith("--") }
            val read = parts.mapNotNull { p ->
                val s = Regex("\r?\n\r?\n").find(p) ?: return@mapNotNull null
                val hs = unfold(p.substring(0, s.range.first)).mapNotNull { prop(it) }
                Triple(hs.firstOrNull { it.first == "CONTENT-TYPE" }?.second ?: "text/plain", hs.firstOrNull { it.first == "CONTENT-TRANSFER-ENCODING" }?.second ?: "", p.substring(s.range.last + 1))
            }
            val pick = read.firstOrNull { it.first.lowercase().startsWith("text/plain") } ?: read.firstOrNull { it.first.lowercase().startsWith("text/html") }
                ?: read.firstOrNull { it.first.lowercase().startsWith("multipart/") }
            return pick?.let { mailBody(it.first, it.second, it.third, depth + 1) } ?: ""
        }
        val cs = Regex("""charset="?([^";\s]+)"?""", RegexOption.IGNORE_CASE).find(type)?.groupValues?.get(1)?.let { runCatching { charset(it) }.getOrNull() } ?: Charsets.UTF_8
        val text = when (enc.trim().lowercase()) {
            "base64" -> runCatching { String(java.util.Base64.getMimeDecoder().decode(raw.trim()), cs) }.getOrDefault(raw)
            "quoted-printable" -> String(qp(raw), cs)
            else -> raw
        }
        return if (type.lowercase().startsWith("text/html")) text.replace(Regex("(?i)<br\\s*/?>|</p>"), "\n").replace(Regex("(?s)<[^>]+>"), "")
            .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">") else text
    }

    private fun subtitles(t: String): Readable? {
        val cues = mutableListOf<Card>()
        for (block in t.replace("\r", "").split(Regex("\n{2,}"))) {
            val ls = block.lines().filter { it.isNotBlank() }
            val ti = ls.indexOfFirst { "-->" in it }; if (ti < 0) continue
            val (a, b) = ls[ti].split("-->").map { it.trim().substringBefore(' ').replace(',', '.') }.let { it[0] to it.getOrElse(1) { "" } }
            val words = ls.drop(ti + 1).joinToString(" ").replace(Regex("<[^>]+>"), "").trim()
            if (words.isNotEmpty()) cues += Card("${a.take(8).removePrefix("00:")} – ${b.take(8).removePrefix("00:")}", listOf(words))
        }
        return if (cues.isEmpty()) null else Readable(if (cues.size == 1) "1 line" else "${cues.size} lines", cues, null)
    }

    private fun attr(tag: String, a: String) = Regex("""\b$a\s*=\s*"([^"]*)"""").find(tag)?.groupValues?.get(1)

    private fun gpx(t: String): Readable? {
        val cards = mutableListOf<Card>()
        Regex("""(?s)<trk\b.*?</trk>""").findAll(t).forEach { m ->
            val pts = Regex("""<trkpt\b[^>]*>""").findAll(m.value).mapNotNull { p -> attr(p.value, "lat")?.toDoubleOrNull()?.let { la -> attr(p.value, "lon")?.toDoubleOrNull()?.let { la to it } } }.toList()
            val km = pts.zipWithNext().sumOf { (p, q) -> metres(p, q) } / 1000.0
            cards += Card(Regex("<name>([^<]*)</name>").find(m.value)?.groupValues?.get(1) ?: "Track",
                listOf("${pts.size} points · " + String.format(java.util.Locale.US, "%.2f km", km)))
        }
        Regex("""(?s)<wpt\b([^>]*)>(.*?)</wpt>""").findAll(t).forEach { m ->
            cards += Card(Regex("<name>([^<]*)</name>").find(m.groupValues[2])?.groupValues?.get(1) ?: "Place", listOf("${attr(m.value, "lat")}, ${attr(m.value, "lon")}"))
        }
        return if (cards.isEmpty()) null else Readable("Map track", cards, "map")
    }

    private fun kml(t: String): Readable? {
        val cards = Regex("""(?s)<Placemark\b.*?</Placemark>""").findAll(t).map { m ->
            val c = Regex("""<coordinates>\s*([-\d.]+),([-\d.]+)""").find(m.value)
            Card(Regex("<name>([^<]*)</name>").find(m.value)?.groupValues?.get(1) ?: "Place", listOfNotNull(c?.let { "${it.groupValues[2]}, ${it.groupValues[1]}" }))
        }.toList()
        return if (cards.isEmpty()) null else Readable(if (cards.size == 1) "1 place" else "${cards.size} places", cards, "map")
    }

    private fun metres(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
        val r = 6371000.0; val dLa = Math.toRadians(b.first - a.first); val dLo = Math.toRadians(b.second - a.second)
        val h = Math.sin(dLa / 2).let { it * it } + Math.cos(Math.toRadians(a.first)) * Math.cos(Math.toRadians(b.first)) * Math.sin(dLo / 2).let { it * it }
        return 2 * r * Math.asin(Math.sqrt(h))
    }
}

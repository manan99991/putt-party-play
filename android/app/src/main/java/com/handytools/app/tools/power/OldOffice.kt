package com.handytools.app.tools.power

/**
 * Word 97–2003 (.doc) and Excel 97–2003 (.xls) files read by Tenzy itself (bug hunt, 26 Dec: both showed as raw data).
 * Both are "compound files" (first bytes D0 CF 11 E0): a small file system of streams. Word's text is found through
 * its piece table; Excel's first sheet through its cell records and shared strings. Pure Kotlin, tested on the computer.
 */
object OldOffice {
    val MAGIC = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
    fun isCompound(h: ByteArray) = h.size >= 8 && MAGIC.indices.all { h[it] == MAGIC[it] }

    /** What kind of old Office file it is, by the streams inside: "doc", "xls", "ppt", or null. */
    fun kind(b: ByteArray): String? = runCatching { val names = Cfb(b).names(); when { "WordDocument" in names -> "doc"; "Workbook" in names || "Book" in names -> "xls"; "PowerPoint Document" in names -> "ppt"; names.any { it.startsWith("__substg1.0_") } -> "msg"; else -> null } }.getOrNull()

    /** 26 Dec (formats-100): an Outlook message (.msg / .oft) as people read it: subject, from, to, date and the words. */
    fun msg(b: ByteArray): FormatReaders.Readable? = runCatching {
        val f = Cfb(b)
        fun prop(id: String): String? = f.stream("__substg1.0_${id}001F")?.let { String(it, Charsets.UTF_16LE) }
            ?: f.stream("__substg1.0_${id}001E")?.let { String(it, Charsets.ISO_8859_1) }
        fun clean(x: String?) = x?.trimEnd('\u0000')?.trim()?.ifEmpty { null }
        val subject = clean(prop("0037")); val from = clean(prop("0C1A")) ?: clean(prop("0065")); val to = clean(prop("0E04"))
        val email = clean(prop("0C1F")) ?: clean(prop("5D01"))
        var body = clean(prop("1000"))
        if (body == null) body = f.stream("__substg1.0_10130102")?.let { String(it, Charsets.UTF_8) }?.replace(Regex("(?i)<br\\s*/?>|</p>"), "\n")?.replace(Regex("(?s)<[^>]+>"), "")?.trim()
        if (subject == null && body == null && from == null) return null
        val lines = listOfNotNull(from?.let { "From: " + it + (email?.let { e -> " <$e>" } ?: "") }, to?.let { "To: $it" }, (body ?: "").take(6000))
        FormatReaders.Readable("Mail", listOf(FormatReaders.Card(subject ?: "(no subject)", lines)), null)
    }.getOrNull()

    /** The text of a .doc, in reading order (paragraphs on their own lines). Null when it can't be read. */
    fun docText(b: ByteArray): String? = runCatching {
        val f = Cfb(b); val wd = f.stream("WordDocument") ?: return null
        fun u16(i: Int) = (wd[i].toInt() and 0xFF) or ((wd[i + 1].toInt() and 0xFF) shl 8)
        fun u32(a: ByteArray, i: Int) = (a[i].toLong() and 0xFF) or ((a[i + 1].toLong() and 0xFF) shl 8) or ((a[i + 2].toLong() and 0xFF) shl 16) or ((a[i + 3].toLong() and 0xFF) shl 24)
        if (u16(0) != 0xA5EC) return null
        val table = f.stream(if (u16(0x0A) and 0x0200 != 0) "1Table" else "0Table") ?: return null
        // FibRgFcLcb97 starts after the fixed parts: fcClx/lcbClx are pair 33.
        val csw = u16(32); val rglw = 34 + csw * 2; val cslw = u16(rglw); val fc = rglw + 2 + cslw * 4 + 2
        val fcClx = u32(wd, fc + 33 * 8).toInt(); val lcbClx = u32(wd, fc + 33 * 8 + 4).toInt()
        val sb = StringBuilder()
        var i = fcClx; val end = fcClx + lcbClx
        while (i < end && table[i].toInt() == 1) { val cb = (table[i + 1].toInt() and 0xFF) or ((table[i + 2].toInt() and 0xFF) shl 8); i += 3 + cb }
        if (i < end && table[i].toInt() == 2) {
            val lcb = u32(table, i + 1).toInt(); val p = i + 5; val n = (lcb - 4) / 12
            for (k in 0 until n) {
                val cp0 = u32(table, p + 4 * k).toInt(); val cp1 = u32(table, p + 4 * (k + 1)).toInt()
                val fcRaw = u32(table, p + 4 * (n + 1) + 8 * k + 2); val compressed = fcRaw and 0x40000000L != 0L
                val count = cp1 - cp0; if (count <= 0) continue
                if (compressed) { val s = ((fcRaw and 0x3FFFFFFFL) / 2).toInt(); for (j in 0 until count) if (s + j < wd.size) sb.append(cp1252(wd[s + j].toInt() and 0xFF)) }
                else { val s = fcRaw.toInt(); for (j in 0 until count) if (s + 2 * j + 1 < wd.size) sb.append(((wd[s + 2 * j].toInt() and 0xFF) or ((wd[s + 2 * j + 1].toInt() and 0xFF) shl 8)).toChar()) }
            }
        } else {
            // A file without a piece table: the text runs from fcMin to fcMac as 8-bit characters.
            val a = u32(wd, 0x18).toInt(); val z = u32(wd, 0x1C).toInt(); for (j in a until minOf(z, wd.size)) sb.append(cp1252(wd[j].toInt() and 0xFF))
        }
        clean(sb.toString())
    }.getOrNull()

    /** Word's marks turned into what a reader expects: paragraph and cell ends become line breaks, field codes go. */
    internal fun clean(s: String): String {
        val out = StringBuilder(); var depth = 0; var showing = true
        for (c in s) when (c.code) {
            0x13 -> { depth++; showing = false }                     // field start: hide its code
            0x14 -> if (depth > 0) showing = true                     // field separator: its result shows
            0x15 -> { if (depth > 0) depth--; showing = depth == 0 }
            0x0D, 0x0B, 0x0C -> if (showing) out.append('\n')
            0x07 -> if (showing) out.append('\t')                     // a table cell ends
            0x09 -> if (showing) out.append('\t')
            in 0x00..0x1F -> {}
            else -> if (showing) out.append(c)
        }
        return out.toString().replace(Regex("\t\n"), "\n").replace(Regex("[ \t]+\n"), "\n").replace(Regex("\n{3,}"), "\n\n").trim()
    }

    /** The first sheet of an .xls as rows of cells, as a person reads them. Null when it isn't one. */
    fun xlsRows(b: ByteArray, most: Int = 200_000): List<List<String>>? = runCatching {
        val f = Cfb(b); val w = f.stream("Workbook") ?: f.stream("Book") ?: return null
        fun u16(i: Int) = (w[i].toInt() and 0xFF) or ((w[i + 1].toInt() and 0xFF) shl 8)
        fun u32(i: Int) = (w[i].toLong() and 0xFF) or ((w[i + 1].toLong() and 0xFF) shl 8) or ((w[i + 2].toLong() and 0xFF) shl 16) or ((w[i + 3].toLong() and 0xFF) shl 24)
        // Records: type, length, data. SST may run on in CONTINUE records.
        val recs = ArrayList<Rec>(); var p = 0
        while (p + 4 <= w.size) { val t = u16(p); val l = u16(p + 2); if (p + 4 + l > w.size) break; recs += Rec(t, p + 4, l); p += 4 + l }
        val sst = ArrayList<String>()
        val si = recs.indexOfFirst { it.type == 0x00FC }
        if (si >= 0) {
            val parts = ArrayList<Rec>(); parts += recs[si]; var k = si + 1; while (k < recs.size && recs[k].type == 0x003C) parts += recs[k++]
            val r = SstReader(w, parts.map { it.at to it.len }); r.skip(8); val count = u32(recs[si].at + 4).toInt()
            repeat(minOf(count, 2_000_000)) { if (!r.more()) return@repeat; sst += r.string() }
        }
        // The first worksheet: the second BOF record (the first opens the workbook's globals).
        val bofs = recs.withIndex().filter { it.value.type == 0x0809 }.map { it.index }
        val start = bofs.getOrNull(1) ?: return null
        val cells = java.util.TreeMap<Int, java.util.TreeMap<Int, String>>()
        fun put(r: Int, c: Int, v: String) { if (cells.size < most) cells.getOrPut(r) { java.util.TreeMap() }[c] = v }
        fun rk(v: Long): String { val div = v and 1L != 0L; val d = if (v and 2L != 0L) (v.toInt() shr 2).toDouble() else java.lang.Double.longBitsToDouble((v and 0xFFFFFFFCL) shl 32); return num(if (div) d / 100 else d) }
        var k = start + 1
        while (k < recs.size && recs[k].type != 0x000A) {
            val r = recs[k]; val a = r.at
            when (r.type) {
                0x00FD -> put(u16(a), u16(a + 2), sst.getOrElse(u32(a + 6).toInt()) { "" })                 // LABELSST
                0x0203 -> put(u16(a), u16(a + 2), num(java.lang.Double.longBitsToDouble(java.nio.ByteBuffer.wrap(w, a + 6, 8).order(java.nio.ByteOrder.LITTLE_ENDIAN).long)))
                0x027E -> put(u16(a), u16(a + 2), rk(u32(a + 6)))                                            // RK
                0x00BD -> { val row = u16(a); val first = u16(a + 2); val n = (r.len - 6) / 6; for (j in 0 until n) put(row, first + j, rk(u32(a + 4 + 6 * j + 2))) }
                0x0204, 0x00D6 -> { val n = u16(a + 6); val wide = w[a + 8].toInt() and 1 != 0                 // LABEL / RSTRING
                    put(u16(a), u16(a + 2), if (wide) String(w, a + 9, 2 * n, Charsets.UTF_16LE) else String(w, a + 9, n, Charsets.ISO_8859_1)) }
                0x0205 -> put(u16(a), u16(a + 2), if (w[a + 7].toInt() == 1) (if (w[a + 6].toInt() != 0) "TRUE" else "FALSE") else "")
                0x0006 -> if (u16(a + 12) != 0xFFFF) put(u16(a), u16(a + 2), num(java.lang.Double.longBitsToDouble(java.nio.ByteBuffer.wrap(w, a + 6, 8).order(java.nio.ByteOrder.LITTLE_ENDIAN).long)))
            }
            k++
        }
        if (cells.isEmpty()) return null
        val width = cells.values.maxOf { it.lastKey() } + 1
        cells.values.map { row -> List(width) { c -> row[c] ?: "" } }
    }.getOrNull()

    private fun num(d: Double): String = if (d == Math.floor(d) && kotlin.math.abs(d) < 1e15) d.toLong().toString() else java.math.BigDecimal(d).round(java.math.MathContext(12)).stripTrailingZeros().toPlainString()

    /** Reads SST strings across CONTINUE records: a string cut by a record boundary restarts with a new 8/16-bit flag. */
    private class Rec(val type: Int, val at: Int, val len: Int)
    private class SstReader(val w: ByteArray, val spans: List<Pair<Int, Int>>) {
        private var part = 0; private var pos = spans[0].first
        private fun left() = spans[part].first + spans[part].second - pos
        private fun nextPart(): Boolean { if (part + 1 >= spans.size) return false; part++; pos = spans[part].first; return true }
        fun more(): Boolean { while (left() <= 0) if (!nextPart()) return false; return true }
        fun skip(n: Int) { var k = n; while (k > 0) { if (left() <= 0 && !nextPart()) return; val s = minOf(k, left()); pos += s; k -= s } }
        fun byte(): Int { if (left() <= 0) nextPart(); return w[pos++].toInt() and 0xFF }
        fun u16(): Int = byte() or (byte() shl 8)
        fun u32(): Int = u16() or (u16() shl 16)
        fun string(): String {
            val n = u16(); var flags = byte(); val runs = if (flags and 8 != 0) u16() else 0; val ext = if (flags and 4 != 0) u32() else 0
            val sb = StringBuilder(n)
            while (sb.length < n) {
                if (left() <= 0) { if (!nextPart()) break; flags = byte() }
                val wide = flags and 1 != 0
                if (wide) { if (left() < 2) { pos += left(); continue }; sb.append(((w[pos].toInt() and 0xFF) or ((w[pos + 1].toInt() and 0xFF) shl 8)).toChar()); pos += 2 }
                else { sb.append((w[pos].toInt() and 0xFF).toChar()); pos++ }
            }
            skip(runs * 4 + ext)
            return sb.toString()
        }
    }

    private fun cp1252(c: Int): Char = if (c in 0x80..0x9F) "€\u0081‚ƒ„…†‡ˆ‰Š‹Œ\u008DŽ\u008F\u0090‘’“”•–—˜™š›œ\u009DžŸ"[c - 0x80] else c.toChar()

    /** The compound file itself: sectors, the allocation table, the directory and the small-stream store. */
    private class Cfb(val b: ByteArray) {
        private fun u16(i: Int) = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
        private fun i32(i: Int) = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8) or ((b[i + 2].toInt() and 0xFF) shl 16) or ((b[i + 3].toInt() and 0xFF) shl 24)
        private val ss = 1 shl u16(30); private val mini = 1 shl u16(32); private val cutoff = i32(56)
        private fun off(s: Int) = (s + 1) * ss
        private val fat: IntArray
        private val dir: List<Triple<String, Int, Int>>          // name, start, size
        private val miniFat: IntArray; private val miniStore: ByteArray
        init {
            require(isCompound(b))
            val difat = ArrayList<Int>(); for (k in 0 until 109) { val s = i32(76 + 4 * k); if (s >= 0) difat += s }
            var ds = i32(68); var guard = 0
            while (ds >= 0 && guard++ < 10_000 && off(ds) + ss <= b.size) { for (k in 0 until ss / 4 - 1) { val s = i32(off(ds) + 4 * k); if (s >= 0) difat += s }; ds = i32(off(ds) + ss - 4) }
            fat = IntArray(difat.size * ss / 4).also { a -> difat.forEachIndexed { j, s -> for (k in 0 until ss / 4) { val o = off(s) + 4 * k; a[j * ss / 4 + k] = if (o + 4 <= b.size) i32(o) else -2 } } }
            val dirBytes = chain(i32(48), Int.MAX_VALUE)
            dir = (0 until dirBytes.size / 128).map { e -> val o = e * 128; val nl = ((dirBytes[o + 64].toInt() and 0xFF) or ((dirBytes[o + 65].toInt() and 0xFF) shl 8)).coerceIn(0, 64)
                val name = String(dirBytes, o, maxOf(0, nl - 2), Charsets.UTF_16LE)
                fun d32(i: Int) = (dirBytes[o + i].toInt() and 0xFF) or ((dirBytes[o + i + 1].toInt() and 0xFF) shl 8) or ((dirBytes[o + i + 2].toInt() and 0xFF) shl 16) or ((dirBytes[o + i + 3].toInt() and 0xFF) shl 24)
                Triple(name, d32(116), d32(120)) }
            val mf = chain(i32(60), Int.MAX_VALUE); miniFat = IntArray(mf.size / 4) { (mf[4 * it].toInt() and 0xFF) or ((mf[4 * it + 1].toInt() and 0xFF) shl 8) or ((mf[4 * it + 2].toInt() and 0xFF) shl 16) or ((mf[4 * it + 3].toInt() and 0xFF) shl 24) }
            miniStore = dir.firstOrNull()?.let { chain(it.second, it.third) } ?: ByteArray(0)
        }
        private fun chain(start: Int, size: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream(); var s = start; var guard = 0
            while (s >= 0 && s < fat.size && guard++ < 1_000_000 && out.size() < size) { val o = off(s); if (o + ss > b.size) { out.write(b, o, maxOf(0, b.size - o)); break }; out.write(b, o, ss); s = fat[s] }
            val a = out.toByteArray(); return if (a.size > size) a.copyOf(size) else a
        }
        fun names() = dir.map { it.first }.toSet()
        fun stream(name: String): ByteArray? {
            val e = dir.drop(1).firstOrNull { it.first == name } ?: return null
            if (e.third >= cutoff) return chain(e.second, e.third)
            val out = java.io.ByteArrayOutputStream(); var s = e.second; var guard = 0
            while (s >= 0 && s < miniFat.size && guard++ < 1_000_000 && out.size() < e.third) { val o = s * mini; if (o + mini > miniStore.size) break; out.write(miniStore, o, mini); s = miniFat[s] }
            return out.toByteArray().let { if (it.size > e.third) it.copyOf(e.third) else it }
        }
    }
}

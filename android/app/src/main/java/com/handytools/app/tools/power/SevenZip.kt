package com.handytools.app.tools.power

/**
 * 7-Zip archives unpacked by Tenzy itself (26 Dec: a .7z was "can't unpack this kind yet"). Pure Kotlin, tested on the
 * computer: the 7z container (plain or packed headers), with LZMA, LZMA2, Deflate, BCJ (x86) and stored files.
 * A locked (AES) archive says so ([Locked]); a method it doesn't know says so ([Unsupported]); it never crashes.
 */
object SevenZip {
    val MAGIC = byteArrayOf('7'.code.toByte(), 'z'.code.toByte(), 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)
    fun is7z(h: ByteArray) = h.size >= 6 && MAGIC.indices.all { h[it] == MAGIC[it] }

    class Entry(val name: String, val size: Long, val isDir: Boolean, internal val folder: Int, internal val offset: Long)
    class Locked : Exception("locked with a password")
    class Unsupported(m: String) : Exception(m)

    /** Everything inside. */
    fun entries(b: ByteArray): List<Entry> = Archive(b).entries

    /** Visit each entry with its bytes (folders get an empty stream); stops when [visit] returns false. */
    fun walk(b: ByteArray, visit: (String, Long, Boolean, java.io.InputStream) -> Boolean) {
        val a = Archive(b)
        val cache = HashMap<Int, ByteArray>()
        for (e in a.entries) {
            val data = if (e.isDir || e.size == 0L || e.folder < 0) ByteArray(0) else {
                val all = cache.getOrPut(e.folder) { cache.clear(); a.unpackFolder(e.folder) }
                all.copyOfRange(e.offset.toInt(), (e.offset + e.size).toInt())
            }
            if (!visit(e.name, e.size, e.isDir, java.io.ByteArrayInputStream(data))) return
        }
    }

    // ---- the container ----
    private class Coder(val id: ByteArray, val nIn: Int, val nOut: Int, val props: ByteArray)
    private class Folder(val coders: List<Coder>, val bind: List<Pair<Int, Int>>, val packed: List<Int>) { var sizes = LongArray(0); val outs get() = coders.sumOf { it.nOut } }
    private class Streams { var packPos = 0L; var packSizes = LongArray(0); var folders = listOf<Folder>(); var perFolder = IntArray(0); var subSizes = LongArray(0); var folderCrc = BooleanArray(0) }

    private class Reader(val b: ByteArray, var p: Int, val end: Int) {
        fun byte(): Int { if (p >= end) throw Unsupported("the archive ends early"); return b[p++].toInt() and 0xFF }
        fun num(): Long {
            val first = byte(); var mask = 0x80; var v = 0L
            for (i in 0 until 8) {
                if (first and mask == 0) return v or ((first and (mask - 1)).toLong() shl (8 * i))
                v = v or (byte().toLong() shl (8 * i)); mask = mask shr 1
            }
            return v
        }
        fun int(): Int = num().also { if (it < 0 || it > Int.MAX_VALUE) throw Unsupported("a size too big") }.toInt()
        fun bytes(n: Int): ByteArray { if (p + n > end) throw Unsupported("the archive ends early"); return b.copyOfRange(p, p + n).also { p += n } }
        fun bits(n: Int): BooleanArray { val out = BooleanArray(n); var cur = 0; var mask = 0; for (i in 0 until n) { if (mask == 0) { cur = byte(); mask = 0x80 }; out[i] = cur and mask != 0; mask = mask shr 1 }; return out }
        fun allOrBits(n: Int): BooleanArray = if (byte() != 0) BooleanArray(n) { true } else bits(n)
        fun skipDigests(n: Int): BooleanArray { val d = allOrBits(n); p += 4 * d.count { it }; return d }
    }

    private class Archive(val b: ByteArray) {
        val entries = ArrayList<Entry>(); lateinit var s: Streams
        init {
            if (!is7z(b) || b.size < 32) throw Unsupported("not a 7z")
            fun u64(i: Int): Long { var v = 0L; for (k in 7 downTo 0) v = (v shl 8) or (b[i + k].toLong() and 0xFF); return v }
            val off = u64(12); val size = u64(20)
            if (off < 0 || size <= 0 || 32 + off + size > b.size) throw Unsupported("the archive ends early")
            var head = b.copyOfRange((32 + off).toInt(), (32 + off + size).toInt())
            var guard = 0
            while (head.isNotEmpty() && head[0].toInt() == 0x17 && guard++ < 4) {        // a packed header: unpack it first
                val r = Reader(head, 1, head.size); val st = streams(r)
                head = unpack(st, 0)
            }
            val r = Reader(head, 0, head.size)
            if (r.byte() != 0x01) throw Unsupported("no header")
            var id = r.byte()
            if (id == 0x02) { while (r.byte() != 0) r.p += r.int(); id = r.byte() }
            if (id == 0x03) { streams(r); id = r.byte() }
            s = if (id == 0x04) streams(r).also { id = r.byte() } else Streams()
            if (id == 0x05) files(r)
        }

        fun streams(r: Reader): Streams {
            val st = Streams()
            while (true) when (r.byte()) {
                0x00 -> break
                0x06 -> { st.packPos = r.num(); val n = r.int(); while (true) when (r.byte()) { 0x00 -> break; 0x09 -> st.packSizes = LongArray(n) { r.num() }; 0x0A -> r.skipDigests(n); else -> throw Unsupported("pack info") } }
                0x07 -> {
                    if (r.byte() != 0x0B) throw Unsupported("folders"); val n = r.int(); if (r.byte() != 0) throw Unsupported("external folders")
                    st.folders = List(n) { folder(r) }
                    if (r.byte() != 0x0C) throw Unsupported("unpack sizes"); st.folders.forEach { f -> f.sizes = LongArray(f.outs) { r.num() } }
                    while (true) when (r.byte()) { 0x00 -> break; 0x0A -> st.folderCrc = r.skipDigests(n); else -> throw Unsupported("unpack info") }
                }
                0x08 -> {
                    st.perFolder = IntArray(st.folders.size) { 1 }; var id = r.byte()
                    if (id == 0x0D) { for (i in st.perFolder.indices) st.perFolder[i] = r.int(); id = r.byte() }
                    val sizes = ArrayList<Long>()
                    for ((i, f) in st.folders.withIndex()) {
                        val n = st.perFolder[i]; if (n == 0) continue
                        var sum = 0L
                        if (id == 0x09) repeat(n - 1) { val v = r.num(); sizes += v; sum += v }
                        sizes += mainSize(f) - sum
                    }
                    if (id == 0x09) id = r.byte()
                    while (id != 0x00) { if (id == 0x0A) r.skipDigests(st.folders.indices.sumOf { if (st.perFolder[it] == 1 && st.folderCrc.getOrElse(it) { false }) 0 else st.perFolder[it] }) else throw Unsupported("substreams"); id = r.byte() }
                    st.subSizes = sizes.toLongArray()
                }
                else -> throw Unsupported("streams")
            }
            if (st.perFolder.isEmpty()) { st.perFolder = IntArray(st.folders.size) { 1 }; st.subSizes = LongArray(st.folders.size) { mainSize(st.folders[it]) } }
            return st
        }

        fun folder(r: Reader): Folder {
            val n = r.int(); val coders = ArrayList<Coder>()
            repeat(n) {
                val flag = r.byte(); val id = r.bytes(flag and 0x0F)
                val complex = flag and 0x10 != 0; val nIn = if (complex) r.int() else 1; val nOut = if (complex) r.int() else 1
                val props = if (flag and 0x20 != 0) r.bytes(r.int()) else ByteArray(0)
                if (flag and 0x80 != 0) throw Unsupported("alternative coders")
                coders += Coder(id, nIn, nOut, props)
            }
            val outs = coders.sumOf { it.nOut }; val ins = coders.sumOf { it.nIn }
            val bind = List(outs - 1) { r.int() to r.int() }
            val packedN = ins - bind.size
            val packed = if (packedN == 1) listOf((0 until ins).first { i -> bind.none { it.first == i } }) else List(packedN) { r.int() }
            return Folder(coders, bind, packed)
        }

        /** The folder's final output: the out stream no bind pair consumes. */
        fun mainOut(f: Folder) = (0 until f.outs).first { o -> f.bind.none { it.second == o } }
        fun mainSize(f: Folder) = f.sizes.getOrElse(mainOut(f)) { 0L }

        fun files(r: Reader) {
            val n = r.int(); var empty = BooleanArray(n); var emptyFile = BooleanArray(0); var names = List(n) { "file ${it + 1}" }
            while (true) {
                val type = r.byte(); if (type == 0) break
                val size = r.int(); val at = r.p
                when (type) {
                    0x0E -> empty = r.bits(n)
                    0x0F -> emptyFile = r.bits(empty.count { it })
                    0x11 -> { if (r.byte() != 0) throw Unsupported("external names"); val all = String(r.b, r.p, at + size - r.p, Charsets.UTF_16LE); names = all.split('\u0000').take(n) }
                }
                r.p = at + size
            }
            var folder = 0; var inFolder = 0; var offset = 0L; var sub = 0; var ei = 0
            for (i in 0 until n) {
                if (empty[i]) { val isFile = emptyFile.getOrElse(ei++) { false }; entries += Entry(names.getOrElse(i) { "file" }, 0, !isFile, -1, 0); continue }
                while (folder < s.perFolder.size && s.perFolder[folder] == 0) folder++
                val size = s.subSizes.getOrElse(sub++) { 0L }
                entries += Entry(names.getOrElse(i) { "file" }, size, false, folder, offset)
                offset += size; inFolder++
                if (inFolder >= s.perFolder.getOrElse(folder) { 1 }) { folder++; inFolder = 0; offset = 0 }
            }
        }

        fun unpackFolder(i: Int): ByteArray = unpack(s, i)

        fun unpack(st: Streams, fi: Int): ByteArray {
            val f = st.folders[fi]
            var packIndex = 0; for (k in 0 until fi) packIndex += st.folders[k].packed.size
            var pos = 32 + st.packPos; for (k in 0 until packIndex) pos += st.packSizes[k]
            if (f.packed.size != 1) throw Unsupported("several packed streams")
            val len = st.packSizes[packIndex]; if (pos + len > b.size) throw Unsupported("the archive ends early")
            var data = b.copyOfRange(pos.toInt(), (pos + len).toInt())
            // Follow the chain from the coder that takes the packed stream to the one whose output is the folder's.
            var inIndex = f.packed[0]
            while (true) {
                var ci = 0; var acc = 0; while (acc + f.coders[ci].nIn <= inIndex) { acc += f.coders[ci].nIn; ci++ }
                val c = f.coders[ci]; if (c.nIn != 1 || c.nOut != 1) throw Unsupported("a split coder")
                val outIndex = (0 until ci).sumOf { f.coders[it].nOut }
                data = decode(c, data, f.sizes[outIndex])
                val next = f.bind.firstOrNull { it.second == outIndex } ?: break
                inIndex = next.first
            }
            return data
        }

        fun decode(c: Coder, data: ByteArray, size: Long): ByteArray {
            if (size > 512L * 1024 * 1024) throw Unsupported("too big to unpack on the phone")
            val n = size.toInt(); val id = c.id.joinToString("") { "%02x".format(it) }
            return when (id) {
                "00" -> data.copyOf(n)
                "21" -> Lzma.lzma2(data, n)
                "030101" -> Lzma.lzma(data, c.props, n)
                "040108" -> { val z = java.util.zip.Inflater(true); z.setInput(data); val out = ByteArray(n); var got = 0
                    try { while (got < n && !z.finished()) { val k = z.inflate(out, got, n - got); if (k == 0 && z.needsInput()) break; got += k } } finally { z.end() }; out }
                "03030103" -> bcj(data)
                "06f10701" -> throw Locked()
                else -> throw Unsupported("method $id")
            }
        }

        /** The x86 branch filter, undone. */
        fun bcj(d: ByteArray): ByteArray {
            var i = 0; var prevMask = 0; var prevPos = -5
            fun test(b: Int) = b == 0 || b == 0xFF
            while (i <= d.size - 5) {
                val b0 = d[i].toInt() and 0xFF
                if (b0 != 0xE8 && b0 != 0xE9) { i++; continue }
                val gap = i - prevPos; prevPos = i
                prevMask = if (gap > 5) 0 else (prevMask shl (gap - 1)) and 7
                val b4 = d[i + 4].toInt() and 0xFF
                if (test(b4) && (prevMask == 0 || (prevMask != 3 && prevMask != 5 && prevMask != 6 && prevMask != 7))) {
                    var src = (d[i + 1].toInt() and 0xFF) or ((d[i + 2].toInt() and 0xFF) shl 8) or ((d[i + 3].toInt() and 0xFF) shl 16) or (b4 shl 24)
                    var dest: Int
                    while (true) {
                        dest = src - (i + 5)
                        if (prevMask == 0) break
                        val idx = intArrayOf(0, 1, 2, 2, 3, 3, 3, 3)[prevMask] * 8
                        val bb = (dest ushr (24 - idx)) and 0xFF
                        if (!test(bb)) break
                        src = dest xor ((1 shl (32 - idx)) - 1)
                    }
                    dest = dest and 0x01FFFFFF; if (dest and 0x01000000 != 0) dest = dest or 0xFF000000.toInt()
                    d[i + 1] = dest.toByte(); d[i + 2] = (dest shr 8).toByte(); d[i + 3] = (dest shr 16).toByte(); d[i + 4] = (dest shr 24).toByte()
                    i += 5; prevMask = 0
                } else { i++; prevMask = prevMask or 1; if (test(b4)) prevMask = prevMask or 0x10 }
            }
            return d
        }
    }
}

/** LZMA and LZMA2, decoded into memory (the whole output size is known from the archive). */
internal object Lzma {
    private class Range(val b: ByteArray, var p: Int, val end: Int) {
        var range = -1; var code = 0
        init { p++; repeat(4) { code = (code shl 8) or next() } }
        fun next(): Int = if (p < end) b[p++].toInt() and 0xFF else 0
        fun bit(probs: ShortArray, i: Int): Int {
            val pr = probs[i].toInt(); val bound = (range ushr 11) * pr
            val r: Int
            if (Integer.compareUnsigned(code, bound) < 0) { range = bound; probs[i] = (pr + ((2048 - pr) shr 5)).toShort(); r = 0 }
            else { range -= bound; code -= bound; probs[i] = (pr - (pr shr 5)).toShort(); r = 1 }
            if (Integer.compareUnsigned(range, 1 shl 24) < 0) { range = range shl 8; code = (code shl 8) or next() }
            return r
        }
        fun direct(n: Int): Int {
            var res = 0
            repeat(n) {
                range = range ushr 1; var t = 0
                if (Integer.compareUnsigned(code, range) >= 0) { code -= range; t = 1 }
                res = (res shl 1) or t
                if (Integer.compareUnsigned(range, 1 shl 24) < 0) { range = range shl 8; code = (code shl 8) or next() }
            }
            return res
        }
        fun tree(probs: ShortArray, base: Int, n: Int): Int { var m = 1; repeat(n) { m = (m shl 1) + bit(probs, base + m) }; return m - (1 shl n) }
        fun reverse(probs: ShortArray, base: Int, n: Int): Int { var m = 1; var s = 0; for (i in 0 until n) { val b = bit(probs, base + m); m = (m shl 1) + b; s = s or (b shl i) }; return s }
    }

    private class Len { val choice = ShortArray(2); val low = ShortArray(16 shl 3); val mid = ShortArray(16 shl 3); val high = ShortArray(256)
        fun reset() { choice.fill(1024); low.fill(1024); mid.fill(1024); high.fill(1024) }
        fun decode(r: Range, ps: Int): Int = if (r.bit(choice, 0) == 0) r.tree(low, ps shl 3, 3) else if (r.bit(choice, 1) == 0) 8 + r.tree(mid, ps shl 3, 3) else 16 + r.tree(high, 0, 8) }

    /** One decoder that keeps its window (the output) across LZMA2 chunks. */
    private class Dec(val out: ByteArray) {
        var lc = 3; var lp = 0; var pb = 2; var pos = 0; var dictStart = 0
        var state = 0; var rep0 = 0; var rep1 = 0; var rep2 = 0; var rep3 = 0
        var lit = ShortArray(0x300 shl 3); val isMatch = ShortArray(12 shl 4); val isRep = ShortArray(12); val g0 = ShortArray(12); val g1 = ShortArray(12); val g2 = ShortArray(12)
        val rep0Long = ShortArray(12 shl 4); val slot = ShortArray(4 shl 6); val posDec = ShortArray(115); val align = ShortArray(16); val len = Len(); val repLen = Len()
        fun props(lc: Int, lp: Int, pb: Int) { this.lc = lc; this.lp = lp; this.pb = pb; if (lit.size != 0x300 shl (lc + lp)) lit = ShortArray(0x300 shl (lc + lp)) }
        fun reset() { state = 0; rep0 = 0; rep1 = 0; rep2 = 0; rep3 = 0
            for (a in listOf(lit, isMatch, isRep, g0, g1, g2, rep0Long, slot, posDec, align)) a.fill(1024); len.reset(); repLen.reset() }

        fun run(r: Range, until: Int) {
            val pbMask = (1 shl pb) - 1
            while (pos < until) {
                val ps = pos and pbMask
                if (r.bit(isMatch, (state shl 4) + ps) == 0) {
                    val prev = if (pos > dictStart) out[pos - 1].toInt() and 0xFF else 0
                    val base = 0x300 * (((pos and ((1 shl lp) - 1)) shl lc) + (prev ushr (8 - lc)))
                    var sym = 1
                    if (state >= 7) {
                        var mb = out[pos - rep0 - 1].toInt() and 0xFF
                        while (sym < 0x100) { val m = (mb ushr 7) and 1; mb = mb shl 1; val b = r.bit(lit, base + ((1 + m) shl 8) + sym); sym = (sym shl 1) or b; if (m != b) break }
                    }
                    while (sym < 0x100) sym = (sym shl 1) or r.bit(lit, base + sym)
                    out[pos++] = sym.toByte()
                    state = if (state < 4) 0 else if (state < 10) state - 3 else state - 6
                    continue
                }
                var n: Int
                if (r.bit(isRep, state) != 0) {
                    if (pos == dictStart) throw SevenZip.Unsupported("damaged LZMA data")
                    if (r.bit(g0, state) == 0) {
                        if (r.bit(rep0Long, (state shl 4) + ps) == 0) { state = if (state < 7) 9 else 11; out[pos] = out[pos - rep0 - 1]; pos++; continue }
                    } else {
                        val d: Int
                        if (r.bit(g1, state) == 0) d = rep1 else { if (r.bit(g2, state) == 0) d = rep2 else { d = rep3; rep3 = rep2 }; rep2 = rep1 }
                        rep1 = rep0; rep0 = d
                    }
                    n = repLen.decode(r, ps); state = if (state < 7) 8 else 11
                } else {
                    rep3 = rep2; rep2 = rep1; rep1 = rep0
                    n = len.decode(r, ps); state = if (state < 7) 7 else 10
                    rep0 = distance(r, n)
                    if (rep0 == -1) return                                   // the end marker
                }
                n += 2
                if (rep0 >= pos - dictStart || rep0 < 0) throw SevenZip.Unsupported("damaged LZMA data")
                var k = 0; while (k < n && pos < until) { out[pos] = out[pos - rep0 - 1]; pos++; k++ }
            }
        }
        fun distance(r: Range, l: Int): Int {
            val s = r.tree(slot, minOf(l, 3) shl 6, 6)
            if (s < 4) return s
            val direct = (s ushr 1) - 1
            var d = (2 or (s and 1)) shl direct
            if (s < 14) d += r.reverse(posDec, d - s, direct)
            else { d += r.direct(direct - 4) shl 4; d += r.reverse(align, 0, 4) }
            return d
        }
    }

    fun lzma(data: ByteArray, props: ByteArray, size: Int): ByteArray {
        if (props.size < 5) throw SevenZip.Unsupported("LZMA properties")
        var p = props[0].toInt() and 0xFF; if (p >= 9 * 5 * 5) throw SevenZip.Unsupported("LZMA properties")
        val out = ByteArray(size); val d = Dec(out); d.props(p % 9, (p / 9) % 5, p / 45); d.reset()
        d.run(Range(data, 0, data.size), size); return out
    }

    fun lzma2(data: ByteArray, size: Int): ByteArray {
        val out = ByteArray(size); val d = Dec(out); var i = 0
        while (i < data.size && d.pos < size) {
            val c = data[i++].toInt() and 0xFF
            if (c == 0) break
            if (c == 1 || c == 2) {                                         // stored chunk
                val n = (((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)) + 1; i += 2
                if (c == 1) d.dictStart = d.pos
                System.arraycopy(data, i, out, d.pos, minOf(n, size - d.pos)); d.pos += n; i += n; continue
            }
            if (c < 0x80) throw SevenZip.Unsupported("damaged LZMA2 data")
            val unpacked = ((c and 0x1F) shl 16) + (((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)) + 1
            val packed = (((data[i + 2].toInt() and 0xFF) shl 8) or (data[i + 3].toInt() and 0xFF)) + 1; i += 4
            val mode = (c ushr 5) and 3
            if (mode == 3) d.dictStart = d.pos
            if (mode >= 2) { val pp = data[i++].toInt() and 0xFF; d.props(pp % 9, (pp / 9) % 5, pp / 45) }
            if (mode >= 1) d.reset()
            d.run(Range(data, i, i + packed), minOf(size, d.pos + unpacked)); i += packed
        }
        return out
    }
}

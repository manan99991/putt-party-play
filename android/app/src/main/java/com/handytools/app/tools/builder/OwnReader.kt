package com.handytools.app.tools.builder

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Tenzy's own reader: what somebody means, from their words and what the thing in hand is. Trained only on made-up sentences about what Tenzy can do. Runs on
 * the phone, sends nothing, and needs no library: the same three files and the same sums as the iPhone's OwnReader.swift. It proposes; the plan checks decide.
 */
class OwnReader(numbers: InputStream, pieces: InputStream, labels: InputStream) {
    class Table(val rows: Int, val cols: Int, val f: FloatArray?, val b: ByteArray? = null, val scale: FloatArray? = null)
    /** [steps]: the likeliest plans, best first. [scores]: every tool, for search, best first. [values]: kind and place in the sentence. */
    class Heard(val want: String, val wantChance: Float, val start: String, val steps: List<List<String>>, val chance: Double, val mustNot: List<String>, val scores: List<Pair<String, Float>>, val values: List<Triple<String, Int, Int>>, val limits: Double = 0.0, val limited: List<String> = emptyList())

    private val t = HashMap<String, Table>()
    private val piece = HashMap<String, Int>(80_000); private val score: FloatArray; private var longest = 1; private val unknown: Float
    private val names: Map<String, List<String>>; private val twins: List<Triple<Int, Int, Int>>
    private val family: List<Map<String, String>>; internal val takes = HashMap<String, String>(); internal val gives = HashMap<String, String>()
    private val d: Int; private val layers: Int
    private val items get() = names.getValue("item")

    init {
        val b = ByteBuffer.wrap(numbers.readBytes()).order(ByteOrder.LITTLE_ENDIAN); require(b.int == 0x31525A54) { "not the reader's file" }
        repeat(b.int) {
            val n = ByteArray(b.int); b.get(n); val r = b.int; val c = b.int
            if (b.int == 1) { val s = FloatArray(r) { b.float }; val q = ByteArray(r * c); b.get(q); val name = String(n)
                t[name] = if (name.startsWith("E.word")) Table(r, c, null, q, s) else Table(r, c, FloatArray(r * c) { i -> q[i] * s[i / c] }) }
            else t[String(n)] = Table(r, c, FloatArray(r * c) { b.float })
        }
        val sc = ArrayList<Float>(60_000)
        pieces.bufferedReader().forEachLine { l -> val i = l.lastIndexOf('\t'); val p = l.substring(0, i); piece[p] = sc.size; sc += l.substring(i + 1).toFloat(); longest = maxOf(longest, p.length) }
        score = sc.toFloatArray(); unknown = score.min() - 10
        val g = HashMap<String, MutableList<String>>(); labels.bufferedReader().forEachLine { l -> val i = l.indexOf('\t'); g.getOrPut(l.substring(0, i)) { ArrayList() } += l.substring(i + 1) }
        names = g; twins = g["twin"].orEmpty().map { x -> x.split(" ").let { Triple(g.getValue("item").indexOf(it[0]), g.getValue("item").indexOf(it[1]), it[2].toInt()) } }
        family = g["family"].orEmpty().map { x -> x.split(" ").associate { it.substringBefore('=') to it.substringAfter('=') } }; g["hands"].orEmpty().forEach { val p = it.split(" "); takes[p[0]] = p[1]; gives[p[0]] = p[2] }
        d = t.getValue("q").cols; layers = (0..99).first { "L$it.output.dense.weight" !in t }
    }

    /** The best-scoring way to cut the words into pieces, with where each piece stands in the sentence. */
    internal fun cut(s: String, limit: Int): Pair<IntArray, List<IntRange>> {
        val c = StringBuilder(); val at = ArrayList<IntRange>(); var gap = true; var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i); val n = Character.charCount(cp); val here = i until i + n
            for (ch in Normalizer.normalize(String(Character.toChars(cp)), Normalizer.Form.NFKC).lowercase(java.util.Locale.ROOT)) {
                if (ch.isWhitespace()) { gap = true; continue }
                if (gap) { c.append('\u2581'); at += here; gap = false }
                c.append(ch); at += here
            }
            i += n
        }
        val n = c.length; val best = FloatArray(n + 1) { -1e18f }; best[0] = 0f; val from = IntArray(n + 1); val id = IntArray(n + 1) { UNK }
        for (a in 0 until n) { if (best[a] < -1e17f) continue
            for (e in a + 1..minOf(n, a + longest)) { val k = piece[c.substring(a, e)] ?: continue; if (k > UNK && best[a] + score[k] > best[e]) { best[e] = best[a] + score[k]; from[e] = a; id[e] = k } }
            if (best[a] + unknown > best[a + 1]) { best[a + 1] = best[a] + unknown; from[a + 1] = a; id[a + 1] = UNK } }
        val ids = ArrayList<Int>(); val where = ArrayList<IntRange>(); var e = n
        while (e > 0) { val a = from[e]; val first = if (c[a] == '\u2581' && e > a + 1) a + 1 else a; ids += id[e]; where += at[first].first..at[e - 1].last; e = a }
        ids.reverse(); where.reverse(); return ids.take(limit).toIntArray() to where.take(limit)
    }

    private fun v(n: String) = checkNotNull(t.getValue(n).f) { "reader table $n has no numbers" }
    /** x (n rows) through a layer: weights times each row, plus the bias. */
    private fun lin(x: FloatArray, n: Int, name: String): FloatArray {
        val w = t.getValue("$name.weight"); val f = checkNotNull(w.f) { "reader table $name has no numbers" }; val b = v("$name.bias"); val c = w.cols; val o = FloatArray(n * w.rows)
        for (i in 0 until n) for (r in 0 until w.rows) { var s = b[r]; var p = r * c; var q = i * c; repeat(c) { s += f[p++] * x[q++] }; o[i * w.rows + r] = s }
        return o
    }
    private fun norm(x: FloatArray, n: Int, name: String, eps: Float) {
        val w = v("$name.weight"); val b = v("$name.bias"); val c = w.size
        for (i in 0 until n) { var m = 0f; for (j in 0 until c) m += x[i * c + j]; m /= c; var s = 0f; for (j in 0 until c) { val e = x[i * c + j] - m; s += e * e }; val k = 1 / sqrt(s / c + eps); for (j in 0 until c) x[i * c + j] = (x[i * c + j] - m) * k * w[j] + b[j] }
    }
    private fun gelu(x: FloatArray) { for (i in x.indices) { val z = abs(x[i]) * 0.70710678f; val k = 1 / (1 + 0.3275911f * z); val e = 1 - ((((1.0614054f * k - 1.4531520f) * k + 1.4214138f) * k - 0.28449674f) * k + 0.25482959f) * k * exp(-z * z); x[i] *= 0.5f * (1 + if (x[i] < 0) -e else e) } }
    private fun soft(x: FloatArray, o: Int, n: Int) { var m = -1e30f; for (i in 0 until n) m = maxOf(m, x[o + i]); var s = 0f; for (i in 0 until n) { x[o + i] = exp(x[o + i] - m); s += x[o + i] }; for (i in 0 until n) x[o + i] /= s }

    /** [kind], [count], [shows]: what the thing in hand is, in the agreed names; an unknown name counts as "none". Null kind: nothing in hand. */
    fun read(words: String, kind: String? = null, count: String = "1", shows: List<String> = emptyList()): Heard {
        val head = if (kind == null || kind == "none") "no file" else (listOf(kind, count) + shows.map { if (it in names.getValue("mark")) it else "none" }).joinToString(" ")
        val (a, _) = cut(head, 24); val (w, where) = cut(words, 72); val ids = intArrayOf(0) + a + 2 + w + 2; val n = ids.size
        val e = t.getValue("E.word_embeddings.weight"); val p = v("E.position_embeddings.weight"); var h = FloatArray(n * d) { i -> val r = ids[i / d]; checkNotNull(e.b)[r * d + i % d] * checkNotNull(e.scale)[r] + p[i] }
        norm(h, n, "E.LayerNorm", 1e-12f); val hd = d / HEADS; val root = 1 / sqrt(hd.toFloat())
        for (l in 0 until layers) {
            val q = lin(h, n, "L$l.attention.self.query"); val k = lin(h, n, "L$l.attention.self.key"); val u = lin(h, n, "L$l.attention.self.value"); val c = FloatArray(n * d); val s = FloatArray(n)
            for (m in 0 until HEADS) for (i in 0 until n) {
                for (j in 0 until n) { var x = 0f; for (z in m * hd until (m + 1) * hd) x += q[i * d + z] * k[j * d + z]; s[j] = x * root }
                soft(s, 0, n); for (j in 0 until n) { val g = s[j]; for (z in m * hd until (m + 1) * hd) c[i * d + z] += g * u[j * d + z] }
            }
            val o = lin(c, n, "L$l.attention.output.dense"); for (i in o.indices) o[i] += h[i]; norm(o, n, "L$l.attention.output.LayerNorm", 1e-12f)
            val f = lin(o, n, "L$l.intermediate.dense"); gelu(f); h = lin(f, n, "L$l.output.dense"); for (i in h.indices) h[i] += o[i]; norm(h, n, "L$l.output.LayerNorm", 1e-12f)
        }
        val I = items.size; val key = lin(h, n, "key"); val q = v("q"); val look = FloatArray(I * n); val c = FloatArray(I * d); val rd = 1 / sqrt(d.toFloat())
        for (i in 0 until I) { for (j in 0 until n) { var x = 0f; for (z in 0 until d) x += q[i * d + z] * key[j * d + z]; look[i * n + j] = x * rd }; soft(look, i * n, n); for (j in 0 until n) { val g = look[i * n + j]; for (z in 0 until d) c[i * d + z] += g * h[j * d + z] } }
        val mix = lin(c, I, "mix.0"); gelu(mix); norm(mix, I, "mix.2", 1e-5f); val order = lin(mix, I, "pos")
        fun each(w: String, b: String) = FloatArray(I) { i -> var x = v(b)[i]; val f = v(w); for (z in 0 until d) x += mix[i * d + z] * f[i * d + z]; x }
        val on = each("on", "bo"); val off = each("off", "bf")
        val pool = lin(h, n, "pool"); soft(pool, 0, n); val g = FloatArray(d) { z -> var x = h[z]; for (j in 0 until n) x += pool[j] * h[j * d + z]; x }; val top = lin(g, 1, "top.0"); gelu(top)
        val want = lin(top, 1, "want"); soft(want, 0, want.size); val start = lin(top, 1, "start"); val route = lin(top, 1, "route"); val tag = lin(h, n, "tag"); val tags = names.getValue("tag")
        val vals = values(words, where, IntArray(where.size) { i -> val o = (a.size + 2 + i) * tags.size; tags.indices.maxBy { tag[o + it] } }).map { Triple(tags[it[0]], it[1], it[2]) }
        val plans = plans(on, off, order); val wi = want.indices.maxBy { want[it] }; val routes = names.getValue("route")
        return Heard(names.getValue("want")[wi], want[wi], names.getValue("start")[start.indices.maxBy { start[it] }], plans, sure(on, off, plans.firstOrNull().orEmpty()), items.indices.filter { off[it] > 0 }.map { items[it] },
            routes.indices.sortedByDescending { route[it] }.map { routes[it] to route[it] }, vals, limits(g, off), items.indices.filter { off[it] > LIMITED }.map { items[it] })
    }
    /** The learned "this sentence limits or forbids something" check (safety/limits.txt): pooled numbers + the top must-not scores, one logistic sum. */
    /** A step counts as limited when its must-not score is above this (safety/limited.py HOT). */
    val LIMITED = -4f
    private var lim: DoubleArray? = null; private var limB = 0.0; var limitsAt = 1.0; private set
    fun loadLimits(text: String) {
        val l = text.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }.toList()
        limitsAt = l[0][0].toDouble(); limB = l[0][1].toDouble(); lim = l.drop(1).flatMap { r -> listOf(r[0].toDouble(), r[1].toDouble(), r[2].toDouble()) }.toDoubleArray()
    }
    private fun limits(g: FloatArray, off: FloatArray): Double {
        val w = lim ?: return 0.0
        val top = off.sortedDescending(); val x = DoubleArray(g.size + 4) { i -> if (i < g.size) g[i].toDouble() else if (i == g.size) top[0].toDouble() else top[i - g.size - 1].toDouble() }
        var z = limB; for (i in x.indices) z += w[3 * i + 2] * (x[i] - w[3 * i]) / w[3 * i + 1]
        return 1 / (1 + exp(-z))
    }
    /** How likely the whole plan is: every step in it and every step left out. */
    private fun sure(on: FloatArray, off: FloatArray, steps: List<String>): Double { var s = 0.0; for (i in on.indices) { val x = if (off[i] > 0) -9.0 else on[i].toDouble(); s += Math.log(1 / (1 + exp(if (items[i] in steps) -x else x)) + 1e-9) }; return exp(s) }
    /** The likeliest plans, best first: the steps over the line, then the same with the least sure ones turned round. */
    private fun plans(on0: FloatArray, off: FloatArray, order: FloatArray): List<List<String>> {
        val on = FloatArray(on0.size) { if (off[it] > 0) -9f else on0[it] }
        for ((i, j, top) in twins) if (on[i] > 0 && on[j] > 0) { val k = if (on[i] < on[j]) i else j; if (on[k] < top) on[k] = -minOf(on[k], 1f) }
        val near = on.indices.sortedBy { abs(on[it]) }.take(6); val out = ArrayList<Pair<Float, List<String>>>(); val base = on.indices.filter { on[it] > 0 }.toSet()
        fun add(turn: List<Int>) { val b = base.toMutableSet(); for (x in turn) if (!b.remove(x)) b.add(x); if (b.isNotEmpty()) out += turn.map { abs(on[it]) }.sum() to b.sortedBy { order[it] }.map { items[it] } }
        add(emptyList()); for (x in near) add(listOf(x)); for (a in near.indices) for (b in a + 1 until near.size) add(listOf(near[a], near[b]))
        if (base.isEmpty()) on.indices.sortedByDescending { on[it] }.take(3).forEach { out += -on[it] to listOf(items[it]) }
        return out.sortedBy { it.first }.map { repair(it.second) }.distinctBy { same(it) }.take(3)
    }
    /** One saying, several steps: which one depends on what the step before it hands on. Sound that is worked on afterwards wasn't to be thrown away. */
    private fun repair(steps: List<String>): List<String> {
        val out = ArrayList<String>(); var k: String? = null
        steps.forEachIndexed { i, s -> var x = s; if (i > 0) for (f in family) { val y = f[k]; if (y != null && x in f.values && y != x && y !in steps) { x = y; break } }; if (x !in out) out += x; gives[x]?.takeIf { it != "none" }?.let { k = it } }
        val m = out.indexOf("videoMute"); if (m >= 0 && "videoAudio" !in out && out.drop(m + 1).any { takes[it] == "audio" }) out[m] = "videoAudio"
        return out
    }
    /** Places in the sentence from the pieces' marks: whole words, and one piece left out in the middle doesn't break a value in two. */
    private fun values(text: String, where: List<IntRange>, tags: IntArray): List<IntArray> {
        val v = ArrayList<IntArray>(); var last = -9
        for (i in tags.indices) { val k = tags[i]; if (k == 0) continue; if (v.isNotEmpty() && v.last()[0] == k && i - last <= 2) v.last()[2] = where[i].last + 1 else v += intArrayOf(k, where[i].first, where[i].last + 1); last = i }
        fun w(c: Char) = c.isLetterOrDigit() && c.code < 0x2e80 || c.code in 0x900..0x97f
        for (x in v) { while (x[1] > 0 && w(text[x[1] - 1]) && w(text[x[1]])) x[1]--; while (x[2] < text.length && w(text[x[2]]) && w(text[x[2] - 1])) x[2]++ }
        return v
    }
    /** Reading and copying words comes by itself, so a plan is the same with or without it. */
    private fun same(s: List<String>): Set<String> { val core = s.filter { it !in FETCH }; return (core.ifEmpty { s.takeLast(1) }).toSet() }
    private companion object { const val UNK = 3; const val HEADS = 4; val FETCH = setOf("readText", "pdfText", "speechText", "videoAudio", "pageText", "cleanText", "@fileviewer") }
}

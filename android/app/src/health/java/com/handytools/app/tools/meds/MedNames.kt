package com.handytools.app.tools.meds

import android.content.Context
import org.json.JSONObject
import java.text.Normalizer

/** One name from the on-phone list (assets/med-names.json, the same file as the iPhone's). */
data class MedName(val n: String, val brand: Boolean, val other: List<String>, val strengths: List<String>, val forms: List<String>) {
    val detail: String get() = listOfNotNull(other.firstOrNull(), forms.firstOrNull()).joinToString(" · ")
}

/**
 * Medicine name search, all on the phone — the iPhone's MedNames rules exactly (same scores, same order, same tests):
 * the start of the name or of a word in it, then spelling one or two letters off. Nothing typed leaves the phone.
 */
object MedNames {
    @Volatile private var cache: List<MedName>? = null

    fun load(ctx: Context): List<MedName> = cache ?: synchronized(this) {
        cache ?: runCatching { parse(ctx.assets.open("med-names.json").bufferedReader().readText()) }.getOrDefault(emptyList()).also { cache = it }
    }

    fun parse(json: String): List<MedName> {
        val a = JSONObject(json).getJSONArray("names")
        fun list(o: JSONObject, k: String) = o.optJSONArray(k)?.let { x -> (0 until x.length()).map { x.getString(it) } } ?: emptyList()
        return (0 until a.length()).map { i -> a.getJSONObject(i).let { MedName(it.getString("n"), it.optString("k") == "b", list(it, "o"), list(it, "s"), list(it, "f")) } }
    }

    fun fold(s: String): String {
        val f = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
        return f.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    }

    fun distance(a: String, b: String): Int {
        if (a.isEmpty()) return b.length; if (b.isEmpty()) return a.length
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i; for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[a.length][b.length]
    }

    fun slack(n: Int) = if (n < 4) 0 else if (n <= 5) 1 else 2

    fun score(q: String, name: String): Int? {
        val n = fold(name)
        if (n == q) return 0
        if (n.startsWith(q)) return 1
        val words = n.split(' ')
        if (words.drop(1).any { it.startsWith(q) }) return 2
        val k = slack(q.length); if (k == 0) return null
        var best = Int.MAX_VALUE
        for (w in listOf(n) + words.drop(1)) {
            for (len in maxOf(1, q.length - 1)..(q.length + 1)) if (len <= w.length) best = minOf(best, distance(q, w.take(len)))
            if (q.length > w.length) best = minOf(best, distance(q, w))
        }
        return if (best <= k) 3 + best else null
    }

    fun search(typed: String, list: List<MedName>, limit: Int = 6): List<MedName> {
        val q = fold(typed); if (q.length < 2) return emptyList()
        return list.mapNotNull { e -> score(q, e.n)?.let { e to it } }
            .sortedWith(compareBy<Pair<MedName, Int>> { it.second }.thenBy { !it.first.brand }.thenBy { it.first.n.length }.thenBy { it.first.n.lowercase() })
            .take(limit).map { it.first }
    }

    fun entry(name: String, list: List<MedName>): MedName? { val q = fold(name); return if (q.isEmpty()) null else list.firstOrNull { fold(it.n) == q } }

    val units = listOf("tablet", "capsule", "mL", "injection", "puff", "drop", "patch", "spray", "units", "mg", "g", "sachet", "application")
    fun unitForForm(form: String): String {
        val f = form.lowercase()
        fun has(vararg w: String) = w.any { f.contains(it) }
        return when {
            f.contains("insulin pen") -> "units"
            has("inject", "syringe", "pen", "cartridge", "vial", "infusion", "implant", "on-body", "kit") -> "injection"
            has("inhal", "respimat", "aerosol") -> "puff"
            has("drop") -> "drop"; has("patch") -> "patch"; has("spray") -> "spray"
            has("capsule", "softgel") -> "capsule"
            has("tablet", "caplet", "lozenge", "gummy", "film", "gum") -> "tablet"
            has("solution", "suspension", "syrup", "elixir") -> "mL"
            has("powder", "granules") -> "sachet"
            has("cream", "ointment", "gel", "foam", "wash", "shampoo") -> "application"
            else -> "tablet"
        }
    }

    fun splitDose(dose: String): Pair<String, String>? {
        val t = dose.trim()
        val m = Regex("^([0-9]+(?:[.,][0-9]+)?|½|1/2)").find(t) ?: return null
        val amount = m.value; val rest = t.substring(m.range.last + 1).trim().lowercase()
        if (rest.isEmpty()) return amount to ""
        val single = if (rest.endsWith("s") && rest != "units") rest.dropLast(1) else rest
        units.firstOrNull { it.lowercase() == rest || it.lowercase() == single }?.let { return amount to it }
        if (single == "shot" || single == "jab") return amount to "injection"
        return null
    }

    fun dose(amount: String, unit: String, t: (String) -> String = { it }): String {
        val a = amount.trim(); if (a.isEmpty()) return ""; if (unit.isEmpty()) return a
        val one = a == "1" || a == "½" || a == "1/2" || a.startsWith("0.") || a.startsWith("0,")
        val word = if (one || unit in setOf("mL", "mg", "g", "units")) unit else unit + if (unit == "patch") "es" else "s"
        return "$a ${t(word)}"
    }
}

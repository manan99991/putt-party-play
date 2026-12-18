package com.handytools.app.tools.power

import com.handytools.app.tools.builder.PriceDeal
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Price Check's sums (the iPhone's PriceMath, PriceBrain.rank and LabelDecode): the true cost per unit across mixed
 * units (troy ounces for gold and silver), stacked discounts, splitting a bill to the cent, and a plain-language read of
 * a food label. Pure, unit-tested off the phone.
 */
object PriceMath {
    /** Schoolbook rounding to cents (Kotlin's round() goes to even, Swift's .rounded() goes away from zero). */
    private fun cents(v: Double): Double = Math.round(v * 100).toDouble() / 100

    data class Sale(val final: Double, val saved: Double, val realPercent: Double, val tax: Double)

    /** Each discount comes off the price left after the one before ("30% then 20%" = 44% off, not 50%). */
    fun sale(price: Double, discounts: List<Double>, taxPercent: Double = 0.0): Sale {
        if (price <= 0) return Sale(0.0, 0.0, 0.0, 0.0)
        var p = price
        for (d in discounts) if (d > 0) p *= max(0.0, 1 - min(d, 100.0) / 100)
        p = cents(p)
        val tax = cents(p * max(0.0, taxPercent) / 100)
        return Sale(p + tax, price - p, (1 - p / price) * 100, tax)
    }

    fun percent(v: Double): String {
        val r = Math.round(v * 10).toDouble() / 10
        return if (r == Math.round(r).toDouble()) Math.round(r).toString() else String.format(java.util.Locale.US, "%.1f", r)
    }

    data class Split(val tip: Double, val total: Double, val each: Double, val extra: Double)

    /** Tip, tax and people → what each pays, in whole cents. Rounding up never leaves anyone short; what it adds is shown. */
    fun split(subtotal: Double, taxAmount: Double, tipPercent: Double, people: Int, roundUp: Boolean, tipOnPreTax: Boolean = true): Split {
        val n = max(1, people)
        val tipBase = if (tipOnPreTax) subtotal else subtotal + taxAmount
        val tip = cents(tipBase * max(0.0, tipPercent) / 100)
        val c = Math.round((subtotal + taxAmount + tip) * 100).toInt()
        var each = (c + n - 1) / n
        if (roundUp) each = (each + 99) / 100 * 100
        return Split(tip, c / 100.0, each / 100.0, (each * n - c) / 100.0)
    }

    fun splitText(s: Split, people: Int, tip: Double, money: (Double) -> String = { PriceDeal.money(it) }): String =
        "Bill ${money(s.total)} with ${tip.toInt()}% tip, split $people ways: ${money(s.each)} each."

    // Best deal

    data class Entry(val id: Int, val name: String, val price: Double, val sizeText: String)
    data class Ranked(val entry: Entry, val perBase: Double?, val label: String, val bestValue: Boolean, val savingsPct: Double?)

    /**
     * Rank entries by true unit price. Only entries sharing the most common kind of size are compared head to head; the
     * cheapest per unit is flagged best, with the percentage it saves against the priciest.
     */
    fun rank(entries: List<Entry>, troyOunce: Boolean = false): List<Ranked> {
        val parsed = entries.map { it to PriceDeal.parseSize(it.sizeText, troyOunce) }
        val compareBase = parsed.mapNotNull { it.second?.base }.groupBy { it }.mapValues { it.value.size }.maxByOrNull { it.value }?.key
        fun perBase(e: Entry, size: PriceDeal.Size?): Double? {
            if (e.price <= 0 || size == null || size.qty <= 0 || compareBase == null || size.base != compareBase) return null
            return if (size.base == PriceDeal.Base.COUNT) e.price / size.qty else e.price / size.qty * 100
        }
        val with = parsed.map { (e, s) -> e to perBase(e, s) }
        val comparable = with.mapNotNull { it.second }
        val best = comparable.minOrNull(); val worst = comparable.maxOrNull()
        val label = when (compareBase) { PriceDeal.Base.MASS -> "per 100 g"; PriceDeal.Base.VOLUME -> "per 100 ml"; PriceDeal.Base.COUNT -> "each"; null -> "" }
        return with.map { (e, pb) ->
            val isBest = pb != null && pb == best && comparable.size > 1
            val savings = if (isBest && (worst ?: 0.0) > 0 && best != worst) (worst!! - best!!) / worst * 100 else null
            Ranked(e, pb, if (pb != null) label else "add a size to compare", isBest, savings)
        }
    }

    /** Do these names look like precious metals? Then "oz" is a troy ounce (31.1 g), so bullion compares correctly. */
    fun looksPrecious(names: List<String>): Boolean {
        val kws = listOf("gold", "silver", "platinum", "palladium", "bullion")
        return names.any { n -> val l = n.lowercase(); kws.any { l.contains(it) } }
    }

    // Decode a label

    data class Flag(val term: String, val note: String)
    data class Label(val flags: List<Flag>, val servingNote: String?, val rawText: String, val servings: Int = 0, val calories: Int = 0) {
        /** The serving note in the phone's language. */
        fun servingLine(fmt: (String, Array<Any>) -> String): String? =
            if (servingNote == null) null else fmt(SERVING, arrayOf(servings, servings * calories, calories))
    }
    const val SERVING = "Heads up: %d servings per container. If you finish it, that's %d calories, not %d."

    /** A small, plain-language dictionary of things people actually wonder about on a label. */
    private val dictionary: List<Pair<List<String>, String>> = listOf(
        listOf("high fructose corn syrup", "hfcs") to "A cheap liquid sweetener — a form of added sugar.",
        listOf("aspartame") to "Artificial sweetener; avoid if you have PKU.",
        listOf("monosodium glutamate", "msg", "e621") to "Flavour enhancer (umami). Safe for most people.",
        listOf("sodium nitrite", "e250") to "Preserves cured meats and keeps them pink; limit for heart health.",
        listOf("red 40", "allura red", "e129") to "Synthetic food dye; some parents limit it for kids.",
        listOf("partially hydrogenated") to "Source of trans fat — the kind to avoid.",
        listOf("palm oil") to "Saturated fat; also an environmental concern for some shoppers.",
        listOf("carrageenan") to "Thickener from seaweed; a few people find it hard on digestion.",
        listOf("xanthan gum", "guar gum") to "Common thickener; generally well tolerated.",
        listOf("natural flavors", "natural flavours") to "A catch-all — the exact ingredients aren't disclosed.",
        listOf("maltodextrin") to "A starch-based filler/sweetener with a high glycaemic index.",
        listOf("soy", "soya") to "Common allergen.",
        listOf("milk", "whey", "casein", "lactose") to "Contains dairy — an allergen and not vegan.",
        listOf("wheat", "gluten", "barley", "rye") to "Contains gluten.",
        listOf("peanut", "tree nut", "almond", "cashew", "hazelnut") to "Nut allergen.",
        listOf("egg", "albumen") to "Contains egg — an allergen.",
        listOf("shellfish", "crustacean", "shrimp", "crab") to "Shellfish allergen.",
    )

    fun decodeLabel(text: String): Label {
        val low = text.lowercase()
        val flags = dictionary.mapNotNull { (terms, note) -> terms.firstOrNull { low.contains(it) }?.let { Flag(it, note) } }
        val sv = servingNumbers(low)
        return Label(flags, sv?.let { String.format(java.util.Locale.US, SERVING, it.first, it.first * it.second, it.second) }, text, sv?.first ?: 0, sv?.second ?: 0)
    }

    /** "6 servings per container" + "150 calories per serving" → the number people actually eat. */
    private fun servingNumbers(low: String): Pair<Int, Int>? {
        fun num(p: String) = Regex(p).find(low)?.groupValues?.get(1)?.toDoubleOrNull()
        val s = num("""(\d+(?:\.\d+)?)\s*servings?\s*per\s*container""") ?: return null
        val c = num("""(\d+(?:\.\d+)?)\s*(?:cal|calories)""") ?: return null
        if (s <= 1) return null
        return s.toInt() to c.toInt()
    }

    /** Within 1%, the two are "about the same". */
    fun aboutTheSame(savingsPct: Double?) = savingsPct != null && abs(savingsPct) < 1
}

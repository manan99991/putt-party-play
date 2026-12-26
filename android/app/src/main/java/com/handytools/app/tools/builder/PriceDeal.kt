package com.handytools.app.tools.builder

/**
 * "Find the best deal": pulls priced, sized items out of text and ranks them by true unit price. Pure and
 * deterministic, with the same rules as the iPhone version (`PriceBrain`), so both phones agree on the winner.
 */
object PriceDeal {
    enum class Base { MASS, VOLUME, COUNT }
    data class Size(val qty: Double, val base: Base)
    data class Entry(val name: String, val price: Double, val sizeText: String)
    data class Ranked(val entry: Entry, val perBase: Double?, val label: String)

    // Ounces are handled separately (troy vs standard), so they are not in this table.
    private val MASS_TO_G = mapOf("g" to 1.0, "gr" to 1.0, "gm" to 1.0, "gms" to 1.0, "grs" to 1.0, "gram" to 1.0, "grams" to 1.0, "gramme" to 1.0, "grammes" to 1.0,
        "kg" to 1000.0, "kgs" to 1000.0, "kilo" to 1000.0, "kilos" to 1000.0, "kilogram" to 1000.0, "kilograms" to 1000.0, "kilogramme" to 1000.0, "kilogrammes" to 1000.0,
        "lb" to 453.592, "lbs" to 453.592, "pound" to 453.592, "pounds" to 453.592, "mg" to 0.001)
    private const val OUNCE_G = 28.3495
    private const val TROY_OUNCE_G = 31.1035
    private val VOL_TO_ML = mapOf("ml" to 1.0, "mls" to 1.0, "milliliter" to 1.0, "milliliters" to 1.0, "millilitre" to 1.0, "millilitres" to 1.0,
        "l" to 1000.0, "lt" to 1000.0, "ltr" to 1000.0, "ltrs" to 1000.0, "liter" to 1000.0, "liters" to 1000.0, "litre" to 1000.0, "litres" to 1000.0, "cl" to 10.0, "dl" to 100.0,
        "floz" to 29.5735, "pt" to 473.176, "pint" to 473.176, "pints" to 473.176, "qt" to 946.353, "quart" to 946.353, "quarts" to 946.353,
        "gal" to 3785.41, "gallon" to 3785.41, "gallons" to 3785.41, "cup" to 236.588, "cups" to 236.588)
    private val COUNT_WORDS = setOf("ct", "count", "pk", "pack", "packs", "pc", "pcs", "piece", "pieces", "ea", "rolls", "roll", "sheets", "sheet", "bars", "bar",
        "tabs", "tablets", "tablet", "capsules", "caps", "pods", "pod", "eggs", "wipes", "diapers", "nappies", "bags", "teabags", "sachets", "cans", "bottles",
        "units", "loads", "softgels", "gummies", "packets", "pouches", "cartons", "boxes")
    private const val Q = """(\d+(?:\.\d+)?(?:/\d+)?)"""

    private fun number(t: String): Double? {
        val p = t.split("/")
        if (p.size == 2) { val a = p[0].toDoubleOrNull(); val b = p[1].toDoubleOrNull(); return if (a != null && b != null && b > 0) a / b else null }
        return t.toDoubleOrNull()
    }

    /**
     * A pack size the way shelves and packs print it — the iPhone's PriceBrain.parseSize, rule for rule (tools/pricecheck: 80/80, was 47/80).
     * A pack count times one item's size ("2 x 150 g", "12 pk 12 fl oz", "Pack of 3, 100 g each"); "2 lb 4 oz"; "= 48 Regular Rolls"
     * over "12 Mega Rolls"; decimal commas, "gramme", "ltr", "dozen", "half gallon". Null when there is no quantity and unit.
     */
    fun parseSize(raw: String, troyOunce: Boolean = false): Size? {
        var s = " " + raw.lowercase() + " "
        s = s.replace("×", "x")
        s = s.replace(Regex("""fl\.? ?oz\.?|fluid ounces?|fluid oz"""), " floz ")
        s = s.replace(Regex("""(\d),(\d)"""), "$1.$2")
        s = s.replace(Regex("""\b(a |one )?dozen\b"""), " 12 ct ")
        s = s.replace(Regex("""\bhalf (a )?(?=gal|lit|lb|pound|kilo|kg|pint)"""), " 0.5 ")
        s = s.replace(Regex("""(\d)\s+12 ct"""), "$1 x 12 ct")
        s = s.replace(Regex("""(\d)(\s+(mega|double|triple|regular|super|jumbo|giant|huge|large|big|family|xl|club|ultra))+\s+"""), "$1 ")
        val troy = troyOunce || s.contains("troy")
        data class Item(val at: Int, val value: Double, val base: Base, val unit: String)
        val items = ArrayList<Item>()
        for (m in Regex(Q + """\s*-?\s*([a-z]+)\.?(?![a-z])""").findAll(s)) {
            val n = number(m.groupValues[1]) ?: continue
            val unit = m.groupValues[2]; val at = m.range.first
            when {
                unit in listOf("oz", "ozt", "toz", "ounce", "ounces") -> items += Item(at, n * (if (troy || unit == "ozt" || unit == "toz") TROY_OUNCE_G else OUNCE_G), Base.MASS, unit)
                MASS_TO_G[unit] != null -> items += Item(at, n * MASS_TO_G.getValue(unit), Base.MASS, unit)
                VOL_TO_ML[unit] != null -> items += Item(at, n * VOL_TO_ML.getValue(unit), Base.VOLUME, unit)
                unit in COUNT_WORDS -> items += Item(at, n, Base.COUNT, unit)
            }
        }
        Regex(Q + """\s*x\s*""" + Q + """\s*[a-z]""").find(s)?.let { m ->
            val mult = number(m.groupValues[1])
            val from = m.groups[2]!!.range.first
            val one = items.firstOrNull { it.at >= from && it.base != Base.COUNT } ?: items.firstOrNull { it.at >= from }
            if (mult != null && one != null) return Size(one.value * mult, one.base)
        }
        val measures = items.filter { it.base != Base.COUNT }
        val pack = Regex("(?:pack|case|box|set|tray) of $Q").find(s) ?: Regex("""(?:^| )$Q ?-? ?(?:pk|pack|ct|count|cans|bottles|pouches)\b(?! ?=)""").find(s)
        if (pack != null && measures.isNotEmpty()) {
            val packs = number(pack.groupValues[1])
            if (packs != null) { val one = measures.firstOrNull { it.at > pack.range.first } ?: measures[0]; return Size(one.value * packs, one.base) }
        }
        val first = items.firstOrNull() ?: return null
        if (items.size >= 2 && first.unit in listOf("lb", "lbs", "pound", "pounds") && items[1].unit in listOf("oz", "ounce", "ounces") && items[1].at - first.at < 12)
            return Size(first.value + items[1].value, Base.MASS)
        val eq = s.indexOf('=')
        if (eq > 0) items.firstOrNull { it.at > eq && it.base == first.base }?.let { return Size(it.value, it.base) }
        measures.firstOrNull()?.let { return Size(it.value, it.base) }
        val counted = items.firstOrNull { it.unit in listOf("ct", "count", "pk", "pack", "packs") } ?: first
        return Size(counted.value, Base.COUNT)
    }

    private fun sizeNumber(v: Double): String {
        if (kotlin.math.abs(v - Math.rint(v)) < 0.005) return Math.rint(v).toLong().toString()
        return String.format(java.util.Locale.US, if (v >= 100) "%.0f" else "%.2f", v).replace(Regex("""(\.\d*?)0+$"""), "$1").removeSuffix(".")
    }

    /** The size in plain words, exact enough to read back: "1.66 kg", "355 ml", "48 ct". */
    fun sizeLabel(size: Size): String = when (size.base) {
        Base.MASS -> if (size.qty >= 1000) "${sizeNumber(size.qty / 1000)} kg" else "${sizeNumber(size.qty)} g"
        Base.VOLUME -> if (size.qty >= 1000) "${sizeNumber(size.qty / 1000)} L" else "${sizeNumber(size.qty)} ml"
        Base.COUNT -> "${sizeNumber(size.qty)} ct"
    }

    /** What one item costs: "$3.49", "3,49 €", "1.299,00", "99¢", "2 for $5", "3/$10". Null when there's no number. */
    fun price(raw: String): Double? {
        val s = raw.lowercase().replace(" ", "")
        Regex("""(\d+)(?:for|/)[$€£₹]?(\d+(?:[.,]\d{1,2})?)""").find(s)?.let { m ->
            val k = m.groupValues[1].toIntOrNull() ?: 0
            val total = amount(m.groupValues[2])
            if (k > 1 && total != null && (s.contains("for") || s.contains("$") || s.contains("€") || s.contains("£"))) return total / k
        }
        Regex("""(\d+)(?:¢|c\b|cents?)""").find(s)?.let { m -> if (!Regex("""\d[.,]\d""").containsMatchIn(s)) return m.groupValues[1].toDouble() / 100 }
        return Regex("""\d[\d.,]*""").find(s)?.let { amount(it.value) }
    }

    /** "1,299.00" and "1.299,00" are both twelve hundred; "3,49" is three and a half. */
    fun amount(raw: String): Double? {
        var t = raw.trim('.', ',')
        if (t.contains(',') && t.contains('.')) {
            t = if (t.lastIndexOf('.') > t.lastIndexOf(',')) t.replace(",", "") else t.replace(".", "").replace(",", ".")
        } else if (t.contains(',')) {
            val head = t.substringBeforeLast(','); val tail = t.substringAfterLast(',')
            t = if (tail.length <= 2) head.replace(",", "") + "." + tail else t.replace(",", "")
        } else if (t.count { it == '.' } > 1) {
            val head = t.substringBeforeLast('.'); val tail = t.substringAfterLast('.')
            t = head.replace(".", "") + (if (tail.length <= 2) ".$tail" else tail)
        }
        return t.toDoubleOrNull()
    }

    private const val PRICE_TOKEN = """\d+\s?(?:for|/)\s?[$€£₹]\s?\d+(?:[.,]\d{1,2})?|\d+\s?for\s?\d+[.,]\d{2}|[$€£₹]\s?\d[\d.,]*|\d[\d.,]*\s?(?:[€£¢]|cents?\b)|\d+[.,]\d{2}\b(?!\s*[a-z%])"""
    private const val UNIT_AFTER = """^\s*(?:/|per\b|each\b|ea\b)\s*(?:100\s?)?(?:fl\.?\s?oz|oz|ounce|lb|pound|kg|kilo|g\b|gram|ml|l\b|litre|liter|ct|count|each|ea\b|sheet|roll|unit)?"""
    private const val SIZE_WORDS = """(?:(?:pack|case|box) of \d+\s*)?(?:\d+(?:[.,]\d+)?\s*[x×]\s*)?\d+(?:[.,/]\d+)?\s*-?\s*(?:(?:mega|double|family|regular|large)\s+)*(?:fl\.? ?oz|oz|ounces?|lbs?|pounds?|kgs?|kilo(?:gram)?(?:me)?s?|g|gr|gms?|grams?|grammes?|ml|mls|millilit(?:er|re)s?|l|lt|ltrs?|lit(?:er|re)s?|cl|gal(?:lons?)?|qt|quarts?|pints?|ct|count|pk|packs?|pcs?|pieces?|rolls?|sheets?|tabs|tablets|capsules|pods|eggs|wipes|diapers|bags|cans|bottles)\b\.?"""

    /**
     * (name, price, size) rows from a shelf photo or a listing — the iPhone's PriceBrain.extract. Unit prices ("15.6¢ per ounce",
     * "£0.21 per 100g", "2,58 €/kg") are skipped; each item price takes the nearest size above it, else below; "2 for $15" is
     * $7.50 each; "$9.99 /lb" with no size nearby is the price of a pound. The price is plain digits; the size reads back exactly.
     */
    fun extract(text: String): List<Triple<String, String, String>> {
        val lines = text.split('\n').map { it.trim() }
        val priceRe = Regex(PRICE_TOKEN, RegexOption.IGNORE_CASE)
        val sizes = HashMap<Int, Size>()
        val prices = ArrayList<Triple<Int, Double, Size?>>()
        lines.forEachIndexed { i, line ->
            val low = line.lowercase()
            val sz = parseSize(line)
            if (sz != null && !Regex("""^[\s$€£¢\d.,/]*(?:per|/).*$""").matches(low)) sizes[i] = sz
            val m = priceRe.find(line) ?: return@forEachIndexed
            val tail = line.substring(m.range.last + 1)
            val prev = if (i > 0) lines[i - 1].lowercase() else ""
            val next = if (i + 1 < lines.size) lines[i + 1].lowercase() else ""
            val perWeight = Regex("""^\s*(?:/|per)\s*(lb|pound|kg|kilo)\b""", RegexOption.IGNORE_CASE).find(tail)
            val unitish = (Regex(UNIT_AFTER, RegexOption.IGNORE_CASE).find(tail) != null && tail.isNotBlank()) ||
                prev.contains("unit price") || low.contains("unit price") || next.startsWith("per ")
            val p = price(m.value) ?: return@forEachIndexed
            if (p <= 0) return@forEachIndexed
            if (perWeight != null && sizes.keys.none { kotlin.math.abs(it - i) <= 2 }) {
                val lb = perWeight.groupValues[1].lowercase() in listOf("lb", "pound")
                prices += Triple(i, p, Size(if (lb) 453.592 else 1000.0, Base.MASS))
            } else if (!unitish) prices += Triple(i, p, null)
        }
        val used = HashSet<Int>()
        val out = ArrayList<Triple<String, String, String>>()
        for ((i, p, own) in prices) {
            var at = i
            val size: Size
            if (own != null) size = own else {
                val near = sizes.keys.filter { it !in used && kotlin.math.abs(it - i) <= 4 }
                val pick = near.filter { it <= i }.maxOrNull() ?: near.minOrNull() ?: continue
                at = pick; used += pick; size = sizes.getValue(pick)
            }
            var name = lines[at].replace(Regex("""/\s*(lb|kg)\b""", RegexOption.IGNORE_CASE), "").replace(priceRe, "")
            name = name.replace(Regex(SIZE_WORDS, RegexOption.IGNORE_CASE), " ").replace(Regex("""\s+"""), " ").trim(' ', '-', '•', '·', '|', ',', '/', '(', ')', '=', '\t')
            if (name.count { it == '(' } > name.count { it == ')' }) name += ")"
            if (name.lowercase().replace(Regex("""\d+([.,]\d+)?\s*[a-z]+"""), "").count { it.isLetter() } < 3) {
                for (j in (at - 1) downTo maxOf(0, at - 2)) {
                    val l = lines[j]
                    if (l.isNotEmpty() && parseSize(l) == null && !priceRe.containsMatchIn(l) && !l.lowercase().contains("unit price") && !l.lowercase().startsWith("per ")) { name = l; break }
                }
            }
            val ounces = own == null && Regex("""\d\s*(oz|ounces?)\b""").containsMatchIn(lines[at].lowercase().replace(Regex("""fl\.? ?oz"""), "floz"))
            val sizeText = if (ounces && size.base == Base.MASS) "${sizeNumber(size.qty / OUNCE_G)} oz" else sizeLabel(size)
            out += Triple(name, String.format(java.util.Locale.US, "%.2f", p), sizeText)
        }
        return out
    }

    /** Only entries sharing the most common kind of size are compared: per 100 g, per 100 ml, or each. */
    fun rank(entries: List<Entry>): List<Ranked> {
        val parsed = entries.map { it to parseSize(it.sizeText) }
        // Most common base, written without `groupingBy{}.eachCount()`: that emits a synthetic inlined class whose
        // metadata the Kotlin compiler fails to load when the androidTest source set forces a cross-source-set
        // recompile ("Couldn't load KotlinClass … PriceDeal$rank$$inlined$groupingBy$1"), which reddened the
        // device build. A plain count is equivalent and emits no such class.
        val bases = parsed.mapNotNull { it.second?.base }
        val compareBase = bases.toSet().maxByOrNull { b -> bases.count { it == b } }
        val label = when (compareBase) { Base.MASS -> "per 100 g"; Base.VOLUME -> "per 100 ml"; Base.COUNT -> "each"; null -> "" }
        return parsed.map { (e, size) ->
            val pb = if (e.price > 0 && size != null && size.qty > 0 && size.base == compareBase) (if (size.base == Base.COUNT) e.price / size.qty else e.price / size.qty * 100) else null
            Ranked(e, pb, if (pb != null) label else "add a size to compare")
        }
    }

    fun money(v: Double, locale: java.util.Locale = java.util.Locale.getDefault()): String =
        runCatching { java.text.NumberFormat.getCurrencyInstance(locale).format(v) }.getOrDefault(String.format(java.util.Locale.US, "%.2f", v))

    fun perUnit(r: Ranked, locale: java.util.Locale = java.util.Locale.getDefault()): String =
        r.perBase?.let { money(it, locale) + " " + r.label } ?: r.label

    /** The items ranked cheapest first, one per line, the winner marked. Null when fewer than two can be compared. */
    fun bestDeal(text: String, locale: java.util.Locale = java.util.Locale.getDefault()): String? {
        val entries = extract(text).mapNotNull { (name, cost, size) ->
            price(cost)?.takeIf { it > 0 }?.let { Entry(name.ifEmpty { size }, it, size) }
        }
        val ranked = rank(entries).filter { it.perBase != null }.sortedBy { it.perBase }
        if (ranked.size < 2) return null
        return (listOf(com.handytools.app.I18n.f("Best deal: %@, %@", ranked[0].entry.name, perUnit(ranked[0], locale))) + ranked.drop(1).map { "${it.entry.name}, ${perUnit(it, locale)}" }).joinToString("\n")
    }

    // MARK: describing a photo (Android has no on-device describer, so this is built from what the phone can detect)

    /** One or two plain sentences from what was detected: the things in it, how many people, and the first words written in it. Empty when nothing was detected. */
    fun describe(labels: List<String>, faces: Int, words: String): String {
        val things = labels.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().take(4)
        val parts = ArrayList<String>()
        if (things.isNotEmpty()) parts.add(com.handytools.app.I18n.f("This looks like %@.", when (things.size) {
            1 -> things[0]
            else -> things.dropLast(1).joinToString(", ") + " " + com.handytools.app.I18n.t("and") + " " + things.last()
        }))
        if (faces == 1) parts.add(com.handytools.app.I18n.t("There is one person in it.")) else if (faces > 1) parts.add(com.handytools.app.I18n.f("There are %@ people in it.", faces))
        val w = words.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (w.isNotEmpty()) parts.add(com.handytools.app.I18n.f("It has writing that starts: \"%@\"", w.take(12).joinToString(" ") + (if (w.size > 12) "…" else "")))
        return parts.joinToString(" ")
    }

    // MARK: enhancing a photo

    /**
     * Where the darkest and brightest real tones are in a 256-bin brightness histogram, ignoring the extreme [clip]
     * share at each end (stray black or white pixels). Stretching between them fixes flat, grey photos.
     */
    fun levels(hist: IntArray, clip: Double = 0.01): Pair<Int, Int> {
        val total = hist.sum()
        if (total <= 0) return 0 to 255
        val cut = (total * clip).toLong()
        var lo = 0; var acc = 0L
        while (lo < 255 && acc + hist[lo] <= cut) { acc += hist[lo]; lo++ }
        var hi = 255; acc = 0L
        while (hi > 0 && acc + hist[hi] <= cut) { acc += hist[hi]; hi-- }
        return if (hi - lo < 16) 0 to 255 else lo to hi      // already narrow by design (a blank page): leave it alone
    }

    /** Passport and ID photo sizes in pixels, the same list and ids as iOS. */
    val PASSPORT = listOf(Triple("us", "US 2×2 in", 600 to 600), Triple("eu", "EU / Schengen 35×45", 413 to 531), Triple("uk", "UK 35×45 mm", 413 to 531),
        Triple("in", "India 35×45 mm", 413 to 531), Triple("ca", "Canada 50×70 mm", 591 to 827))
    fun passportSize(id: String?): Pair<Int, Int> = (PASSPORT.firstOrNull { it.first == id } ?: PASSPORT[0]).third
}

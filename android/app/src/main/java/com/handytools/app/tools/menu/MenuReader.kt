package com.handytools.app.tools.menu

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Reads a photographed menu into dishes — section, name, description, price — and flags what's in each dish from the
 * words on the menu (meat, pork, fish, shellfish, dairy, egg, nuts, gluten, spicy), in English, Spanish, French,
 * Italian, German, Portuguese, Chinese, Japanese and Korean. Multi-column menus are read column by column, each price
 * joined to the dish on its row. Pure text rules (the iPhone's MenuReader, ported 14 Dec), so a JVM test holds it; it
 * can only know what the menu says, and the screen says so.
 */
object MenuReader {
    enum class Flag(val title: String) {
        MEAT("Meat"), PORK("Pork"), BEEF("Beef"), CHICKEN("Chicken"), FISH("Fish"), SHELLFISH("Shellfish"), DAIRY("Dairy"), EGG("Egg"),
        NUTS("Nuts"), GLUTEN("Gluten"), SPICY("Spicy"), VEGETARIAN("Vegetarian"), VEGAN("Vegan")
    }

    enum class Diet(val id: String, val title: String, val avoids: Set<Flag>) {
        VEGETARIAN("vegetarian", "Vegetarian", setOf(Flag.MEAT, Flag.PORK, Flag.BEEF, Flag.CHICKEN, Flag.FISH, Flag.SHELLFISH)),
        VEGAN("vegan", "Vegan", setOf(Flag.MEAT, Flag.PORK, Flag.BEEF, Flag.CHICKEN, Flag.FISH, Flag.SHELLFISH, Flag.DAIRY, Flag.EGG)),
        NO_PORK("noPork", "No pork", setOf(Flag.PORK)),
        NO_BEEF("noBeef", "No beef", setOf(Flag.BEEF)),
        NO_SHELLFISH("noShellfish", "No shellfish", setOf(Flag.SHELLFISH)),
        NO_NUTS("noNuts", "No nuts", setOf(Flag.NUTS)),
        GLUTEN_FREE("glutenFree", "Gluten-free", setOf(Flag.GLUTEN)),
        DAIRY_FREE("dairyFree", "Dairy-free", setOf(Flag.DAIRY));
        companion object { fun of(id: String): Diet? = values().firstOrNull { it.id == id } }
    }

    data class Item(
        val id: Long,
        var section: String,
        var name: String,
        var detail: String,
        var price: Double?,
        var priceText: String,
        var flags: Set<Flag>,
        /** A line about the section rather than a dish ("rice and soup come with the sets above"). */
        var note: Boolean = false,
        /** When the name alone can't settle it: a dish that's usually cooked with something it doesn't name. */
        var caution: String? = null,
        /** What the menu marks next to the price: "Gluten-free", "Dairy-free", "Vegetarian", "New". */
        var tags: List<String> = emptyList(),
        /** What it's usually made with, from the phone's AI — it can only turn a "fits" into "ask". */
        var usually: Set<Flag> = emptySet(),
    )

    private var nextId = 0L
    private fun item(section: String, name: String, price: Double? = null, priceText: String = "", note: Boolean = false) =
        Item(++nextId, section, name, "", price, priceText, emptySet(), note)

    sealed class Verdict {
        object Fits : Verdict()
        data class Clash(val flags: List<Flag>) : Verdict()
        data class Ask(val why: String) : Verdict()
    }

    fun verdict(item: Item, diets: Set<Diet>): Verdict {
        val c = conflicts(item, diets)
        if (c.isNotEmpty()) return Verdict.Clash(c)
        val avoidAll = diets.flatMap { it.avoids }.toSet()
        val likely = item.usually.intersect(avoidAll)
        if (likely.isNotEmpty()) return Verdict.Ask(com.handytools.app.I18n.f("Usually made with %@ — ask before ordering", likely.map { com.handytools.app.I18n.t(it.title).lowercase() }.sorted().joinToString(", ")))
        val meatFree = diets.contains(Diet.VEGETARIAN) || diets.contains(Diet.VEGAN)
        val why = item.caution
        if (why != null && meatFree) return Verdict.Ask(why)
        if (diets.contains(Diet.VEGAN)) return if (item.flags.contains(Flag.VEGAN)) Verdict.Fits else Verdict.Ask("The name doesn't say it's free of meat, egg and dairy — ask before ordering")
        if (meatFree) return if (item.flags.contains(Flag.VEGETARIAN)) Verdict.Fits else Verdict.Ask("The name doesn't say it's meat-free — ask before ordering")
        if ((item.flags - Flag.SPICY).isEmpty()) return Verdict.Ask("The name doesn't say what's in it — ask before ordering")
        return Verdict.Fits
    }

    fun conflicts(item: Item, diets: Set<Diet>): List<Flag> {
        val avoid = diets.flatMap { it.avoids }.toSet()
        return Flag.values().filter { avoid.contains(it) && item.flags.contains(it) }
    }

    // ------------------------------------------------------------------ prices

    private val priceRE = Regex("""(?:[.\-–—·_~…•]{2,}|…|\s[.\-–—·_~…•]?|^|(?<=[^\x00-\x7F]))((?:[€£$¥￥₹₩₺฿₽₫]|usd|eur|gbp|chf|rmb|cny|rs\.?)\s?)?(\d{1,3}(?:[.,]\d{3})+(?:[.,]\d{1,2})?|\d{1,6}(?:[.,]\d{1,2})?)\s?(€|£|\$|¥|￥|₹|₩|₺|฿|₽|₫|đ|d|元|円|원|块|บาท|руб\.?|р\.?|Р|eur|usd|chf|kr|zł|rmb|yuan|tl|vnd|vnđ)?[!%\'`´]?\s*$""", RegexOption.IGNORE_CASE)
    private val spacedDigits = Regex("""(?<=\d) (?=\d)""")
    private val trailingMarks = Regex("""(?:\s*(?:\b(?:gf|df|v|vg|ve|gf\s*/\s*df|df\s*/\s*gf|new)\b|\[\s*new\s*\]|\(\s*new\s*\)|[*†‡\-–—]))+\s*$""", RegexOption.IGNORE_CASE)
    private val sizeWords = Regex("""(?:\s*[/|]\s*|\s+)(?:full|half|single|family|small|medium|large|regular|reg|sm|lg|glass|bottle|cup|bowl|pint|1\s?scoop|2\s?scoops?)\s*[/|]?\s*$""", RegexOption.IGNORE_CASE)
    private const val CUR_MARKS = "$€£¥￥₹₩₺฿₽₫đ元円원"

    fun marks(raw: String): List<String> {
        val m = trailingMarks.find(raw) ?: return emptyList()
        return m.value.uppercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it in setOf("GF", "DF", "V", "VG", "VE", "NEW") }
    }

    data class Price(val name: String, val shown: String, val value: Double)

    private fun trimChars(s: String, chars: String) = s.trim { it in chars || it.isWhitespace() && ' ' in chars }

    fun splitPrice(raw: String, strict: Boolean = false): Price? {
        var line = if (raw.any { "元円원块".contains(it) || isCJK(it) }) spacedDigits.replace(raw, "") else raw
        line = trailingMarks.replace(line, "")
        line = fixPriceReads(line)
        val shown = ArrayList<String>()
        var value: Double? = null
        var rest = line
        var firstHasCents: Boolean? = null
        for (n in 0 until 3) {
            val m = priceRE.find(rest) ?: break
            val num = m.groupValues[2]
            val hasSymbol = m.groups[1] != null || m.groups[3] != null
            val hasDecimals = num.contains('.') || num.contains(',')
            if (!(hasSymbol || hasDecimals || (!strict && num.length <= 3 && (num.toIntOrNull() ?: 0) > 0))) break
            val f = firstHasCents
            if (f != null && f != hasDecimals) break
            firstHasCents = hasDecimals
            val v = priceValue(num) ?: break
            shown.add(0, trimChars(m.value, " .-–—_~·"))
            value = v
            rest = rest.substring(0, m.range.first)
            val s = sizeWords.find(rest)
            if (s != null) {
                shown[0] = trimChars(s.value, " /|") + " " + shown[0]
                rest = rest.substring(0, s.range.first)
            }
            rest = trimChars(rest, " /|")
            if (priceRE.find(rest) == null) break
            if (rest.none { it.isLetter() }) break
        }
        val v = value ?: return null
        val name = trimChars(rest, " .·-–—_~:|\t")
        return Price(name, shown.joinToString(" / "), v)
    }

    /** "9,000" (원), "55.000" (đ) are thousands; "12,50" is twelve and a half (26 Dec: Korean and Vietnamese prices were lost). */
    fun priceValue(num: String): Double? {
        if (Regex("""^\d{1,3}([.,]\d{3})+$""").matches(num)) return num.filter { it.isDigit() }.toDoubleOrNull()
        val m = Regex("""[.,](\d{1,2})$""").find(num) ?: return num.toDoubleOrNull()
        return (num.substring(0, m.range.first).filter { it.isDigit() } + "." + m.groupValues[1]).toDoubleOrNull()
    }

    fun fixPriceReads(input: String): String {
        var line = input.replace(Regex("""(?<=\s\d)[oO](?=\s|$)"""), "0")
        Regex("""(?<=\S\s)[Ss]$""").find(line)?.let { r ->
            val before = line.substring(0, r.range.first)
            if (before.split(' ').filter { it.isNotEmpty() }.size >= 2 && before.takeLast(6).none { it.isDigit() }) line = before + "5"
        }
        // ₹ read as "र" or "F" on a Hindi menu, ¥ read as "y" on a Chinese one (26 Dec, 9-language menus).
        if (line.any { it.code in 0x0900..0x097F }) line = line.replace(Regex("""(^|\s)[रFT](\d{1,5})$"""), "$1₹$2")
        if (line.any { isCJK(it) }) line = line.replace(Regex("""(^|\s|[^\x00-\x7F])[yY](\d{1,4})$"""), "$1¥$2")
        if (line.any { isCJK(it) }) line = line.replace(Regex("""(?<=\d)J$"""), "元")
        var t = line.replace(Regex("""(?<=\s)[S$5]\s?(\d{1,3}) (\d{2})(?=\s|$)"""), "\\$$1.$2")
        t = t.replace(Regex("""(?<=\s)5 (?=\d{1,3}[.,]\d{2}(\s|$))"""), "\\$")
        t = t.replace(Regex("""(^|\s)S\s?(?=\d{1,4}[.,]\d{2}(\s|$))"""), "$1\\$")
        Regex("""(?<=\S\s)[0-9SsOoIiltA]{2}$""").find(t)?.let { r ->
            val before = t.substring(0, r.range.first)
            val word = r.value
            if (before.split(' ').filter { it.isNotEmpty() }.size >= 2 && before.takeLast(6).none { it.isDigit() } &&
                word.any { it.isDigit() || it == 'S' || it == 'A' }) {
                val map = mapOf('S' to '5', 's' to '5', 'O' to '0', 'o' to '0', 'I' to '1', 'i' to '1', 'l' to '1', 't' to '1', 'A' to '4')
                return before + word.map { map[it] ?: it }.joinToString("")
            }
        }
        val r = Regex("""(?<=\s)[0-9OoIlS]{1,4}([.,][0-9OoIlS]{2})?$""").find(t) ?: return t
        val word = r.value
        if (word.none { it.isDigit() } || word.none { "OoIlS".contains(it) }) return t
        val fixed = word.map { when (it) { 'O', 'o' -> '0'; 'I', 'l' -> '1'; 'S' -> '5'; else -> it } }.joinToString("")
        return t.substring(0, r.range.first) + fixed + t.substring(r.range.last + 1)
    }

    fun strictPrices(lines: List<String>): Boolean {
        val priced = lines.mapNotNull { splitPrice(it) }
        if (priced.size < 8) return false
        val styled = priced.count { p -> p.shown.any { CUR_MARKS.contains(it) } || p.shown.contains("บาท") || Regex("""\d[.,]\d{2}\b""").containsMatchIn(p.shown) }
        return styled >= 0.9 * priced.size
    }

    // ------------------------------------------------------------------ boxes on the page

    /** A rectangle on the page, 0…1, top-left origin. */
    data class R(val x: Double, val y: Double, val w: Double, val h: Double) {
        val minX get() = x; val maxX get() = x + w; val minY get() = y; val maxY get() = y + h
        val midX get() = x + w / 2; val midY get() = y + h / 2
        fun union(o: R): R { val nx = min(minX, o.minX); val ny = min(minY, o.minY); return R(nx, ny, max(maxX, o.maxX) - nx, max(maxY, o.maxY) - ny) }
        fun intersect(o: R): R? {
            val nx = max(minX, o.minX); val ny = max(minY, o.minY); val mx = min(maxX, o.maxX); val my = min(maxY, o.maxY)
            return if (mx <= nx || my <= ny) null else R(nx, ny, mx - nx, my - ny)
        }
    }

    /** One piece of text the camera read, where it sits and how sure it was; [slope] is how its row runs across the page. */
    data class Box(var text: String, var rect: R, val confidence: Float = 1f, val slope: Double = 0.0)

    fun isPriceOnly(t: String): Boolean {
        val p = splitPrice(t) ?: return false
        return p.name.count { it.isLetter() } < 2
    }

    fun lineHeight(b: Box): Double = max(b.rect.h - abs(b.slope) * b.rect.w, b.rect.h * 0.35)

    fun sameRow(a: Box, b: Box, tol: Double = 0.5): Boolean {
        val slope = (a.slope + b.slope) / 2
        val expected = a.rect.midY + slope * (b.rect.midX - a.rect.midX)
        return abs(expected - b.rect.midY) < tol * max(lineHeight(a), lineHeight(b))
    }

    fun splitPriceThenDish(b: Box): List<Box> {
        val t = b.text.trim()
        val m = Regex("""^(?:[€£$¥￥]\s?)?\d{1,4}(?:[.,]\d{1,2})?\s?(?:元|円|원|块)?(?=\s+\S)""").find(t) ?: return listOf(b)
        val rest = t.substring(m.range.last + 1).trim()
        if (!(cjkShare(rest) > 0.5 && rest.length >= 2 && splitPrice(rest) == null)) return listOf(b)
        val price = m.value
        val share = price.length.toDouble() / max(1, price.length + 1 + rest.length)
        val p = b.copy(text = price, rect = R(b.rect.minX, b.rect.minY, b.rect.w * share, b.rect.h))
        val d = b.copy(text = rest, rect = R(b.rect.minX + b.rect.w * (share + 0.03), b.rect.minY, b.rect.w * (1 - share - 0.03), b.rect.h))
        return listOf(p, d)
    }

    /** The menu as lines in reading order: lone prices join their dish along the row, then the page is cut into its
     *  blocks (columns, sections) and each block read row by row. */
    fun lines(boxes: List<Box>): List<String> {
        // Leader dots read as their own piece stopped a dish and its price pairing (26 Dec). No letter or digit, nothing to keep.
        var parts = boxes.filter { b -> b.text.any { it.isLetterOrDigit() } }.flatMap { splitPriceThenDish(it) }.map { it.copy() }.toMutableList()
        // A lone price whose mark was misread ("F240", "र180" on a Hindi page; "y32" on a Chinese one) is put right using
        // the page's own script (26 Dec, emulator).
        val hindi = parts.any { b -> b.text.any { it.code in 0x0900..0x097F } }; val cjkPage = parts.any { b -> b.text.any { isCJK(it) } }
        for (b in parts) {
            val t = b.text.trim()
            if (hindi && Regex("""^[रFT]\d{2,5}$""").matches(t)) b.text = "₹" + t.drop(1)
            if (cjkPage && Regex("""^[yY]\d{1,4}$""").matches(t)) b.text = "¥" + t.drop(1)
        }
        val prices = parts.indices.filter { isPriceOnly(parts[it].text) }.sortedBy { parts[it].rect.minX }
        // Second look, a little looser, only for a price still alone and a dish still without one (26 Dec: one dish in a
        // column of ten missed its price by a hair of the row).
        for (tol in listOf(0.5, 0.9)) for (pi in prices) {
            if (parts[pi].text.isEmpty()) continue
            val price = parts[pi]
            var bestI = -1; var bestKey = Double.MAX_VALUE
            for (ni in parts.indices) {
                if (ni == pi || parts[ni].text.isEmpty() || isPriceOnly(parts[ni].text)) continue
                val name = parts[ni]
                val gap = price.rect.minX - name.rect.maxX
                // A price set flush right (unread dotted leaders) is far from its dish (26 Dec). Nothing may sit between.
                val reach = if (price.rect.maxX > 0.7) 0.85 else 0.3
                if (gap <= -0.02 || gap >= reach || !sameRow(name, price, tol)) continue
                if (splitPrice(name.text) != null && (gap > 0.06 || tol > 0.5)) continue
                val slope = (name.slope + price.slope) / 2
                val off = abs(name.rect.midY + slope * (price.rect.midX - name.rect.midX) - price.rect.midY) / max(lineHeight(name), lineHeight(price))
                val key = off + gap * 2
                if (key < bestKey) { bestKey = key; bestI = ni }
            }
            if (bestI < 0) continue
            val between = parts.indices.any { k ->
                k != pi && k != bestI && parts[k].text.isNotEmpty() &&
                    parts[k].rect.minX > parts[bestI].rect.maxX - 0.002 && parts[k].rect.maxX < price.rect.minX + 0.002 && sameRow(parts[bestI], parts[k])
            }
            if (between) continue
            parts[bestI].text = parts[bestI].text + " " + price.text.trim()
            parts[bestI].rect = parts[bestI].rect.union(price.rect)
            parts[pi].text = ""
        }
        // Two-column menus whose OCR split the names and the prices into separate columns that never shared a row
        // (26 Dec, emulator: a Thai menu read every dish and every price perfectly but as two blocks): pair what's left
        // — the price-only boxes on the right with the name-only boxes on the left — down the page, in order.
        run {
            val leftover = parts.filter { it.text.isNotEmpty() }
            val priceCol = leftover.filter { isPriceOnly(it.text) }.sortedBy { it.rect.minY }
            val nameCol = leftover.filter { !isPriceOnly(it.text) && it.text.count { c -> c.isLetter() } >= 2 && splitPrice(it.text) == null }.sortedBy { it.rect.minY }
            if (priceCol.size >= 3 && nameCol.size >= 3 && kotlin.math.abs(priceCol.size - nameCol.size) <= 2 &&
                (priceCol.map { it.rect.minX }.average() > nameCol.map { it.rect.maxX }.average())) {
                val n = minOf(priceCol.size, nameCol.size)
                for (i in 0 until n) {
                    val price = priceCol[i]
                    // Only when this price lines up best with the i-th name (both columns rise together down the page).
                    val near = nameCol.minByOrNull { kotlin.math.abs(it.rect.midY - price.rect.midY) }
                    if (near === nameCol[i] && kotlin.math.abs(nameCol[i].rect.midY - price.rect.midY) < 0.06) {
                        nameCol[i].text = nameCol[i].text + " " + price.text.trim(); price.text = ""
                    }
                }
            }
        }
        parts = parts.filter { it.text.isNotEmpty() }.toMutableList()
        dishCards(parts)?.let { return it }
        return xyCut(parts).flatMap { rows(it) }
    }

    const val CARD_MARK = "⁣"

    fun dishCards(parts: List<Box>): List<String>? {
        if (parts.size < 6) return null
        val hs = parts.map { lineHeight(it) }.sorted()
        val h = hs[hs.size / 2]
        val parent = IntArray(parts.size) { it }
        fun root(i0: Int): Int { var i = i0; while (parent[i] != i) { parent[i] = parent[parent[i]]; i = parent[i] }; return i }
        for (a in parts.indices) for (b in parts.indices) {
            if (b <= a) continue
            val p = parts[a].rect; val q = parts[b].rect
            val vGap = max(q.minY - p.maxY, p.minY - q.maxY)
            val xOverlap = min(p.maxX, q.maxX) - max(p.minX, q.minX)
            val hGap = max(q.minX - p.maxX, p.minX - q.maxX)
            val stacked = vGap < 0.9 * h && (xOverlap > 0.25 * min(p.w, q.w) || abs(p.minX - q.minX) < 1.5 * h)
            val beside = sameRow(parts[a], parts[b]) && hGap < 1.2 * h
            if (stacked || beside) parent[root(a)] = root(b)
        }
        val groups = LinkedHashMap<Int, MutableList<Box>>()
        for (i in parts.indices) groups.getOrPut(root(i)) { ArrayList() }.add(parts[i])
        val blocks = groups.values.toList()
        fun latin(s: String) = s.count { it.code < 128 && it.isLetter() } >= 3
        val cards = blocks.filter { b ->
            val rc = rows(b).size
            rc in 2..5 && b.any { latin(it.text) && cjkShare(it.text) < 0.3 } && b.any { x -> x.text.any { it.isLetter() && it.code >= 128 } && !latin(x.text) }
        }
        val inCards = cards.sumOf { it.size }
        if (cards.size < 4 || inCards < 0.6 * parts.size) return null
        fun outline(b: List<Box>) = b.drop(1).fold(b[0].rect) { r, x -> r.union(x.rect) }
        val outlines = blocks.map { Box("dish card", outline(it)) }
        val ordered = xyCut(outlines).flatMap { part -> part.mapNotNull { o -> blocks.firstOrNull { outline(it) == o.rect } } }
        val out = ArrayList<String>()
        for (b in ordered) {
            val ls = rows(b)
            var price: String? = null
            val english = ArrayList<String>(); val other = ArrayList<String>()
            for (l in ls) {
                var text = l
                splitPrice(l)?.let { p -> if (price == null) price = p.shown; text = p.name }
                val t = text.trim()
                if (t.isEmpty()) continue
                if (latin(t) && cjkShare(t) < 0.3) english.add(t) else other.add(t)
            }
            val name = (if (english.isEmpty()) other else english).joinToString(" ")
            if (name.isEmpty()) continue
            if (name.contains("%") || (price == null && ls.size == 1 && !name.contains(" "))) continue
            out.add(CARD_MARK + " " + (price?.let { "$name $it" } ?: name))
        }
        return out
    }

    private fun rows(block: List<Box>): List<String> {
        val out = ArrayList<MutableList<Box>>()
        for (b in block.sortedBy { it.rect.midY }) {
            val i = out.indices.lastOrNull { i -> out[i].any { sameRow(it, b) && b.rect.minX - it.rect.maxX < 0.12 && it.rect.minX - b.rect.maxX < 0.12 } }
            if (i != null && out.size - i <= 2) out[i].add(b) else out.add(arrayListOf(b))
        }
        return out.map { r -> r.sortedBy { it.rect.minX }.joinToString(" ") { it.text.trim() } }
    }

    private fun xyCut(bs: List<Box>, depth: Int = 0): List<List<Box>> {
        if (bs.size <= 1 || depth >= 24) return listOf(bs)
        val heights = bs.map { lineHeight(it) }.sorted()
        val h = heights[heights.size / 2]
        fun splitY(cutsIn: List<Double>): List<List<Box>> {
            val cuts = (listOf(Double.NEGATIVE_INFINITY) + cutsIn + listOf(Double.POSITIVE_INFINITY)).sorted()
            return (0 until cuts.size - 1).map { i -> bs.filter { it.rect.midY >= cuts[i] && it.rect.midY < cuts[i + 1] } }.filter { it.isNotEmpty() }
        }
        val big = gaps(bs.map { it.rect.minY to it.rect.maxY }, h * 2.5)
        if (big.isNotEmpty()) { val parts = splitY(big); if (parts.size > 1) return parts.flatMap { xyCut(it, depth + 1) } }
        val extent = (bs.maxOf { it.rect.maxX }) - (bs.minOf { it.rect.minX })
        val widths = bs.map { it.rect.w }.sorted()
        val narrow = bs.filter { it.rect.w <= max(3 * widths[widths.size / 2], 0.2 * extent) }
        val xs = gaps((if (narrow.isEmpty()) bs else narrow).map { it.rect.minX to it.rect.maxX }, max(0.006, h * 0.6))
        if (xs.isNotEmpty()) {
            val parts = ArrayList<MutableList<Box>>()
            val cuts = (listOf(Double.NEGATIVE_INFINITY) + xs + listOf(Double.POSITIVE_INFINITY)).sorted()
            for (i in 0 until cuts.size - 1) {
                val p = bs.filter { it.rect.midX >= cuts[i] && it.rect.midX < cuts[i + 1] }
                if (p.isEmpty()) continue
                if (parts.isNotEmpty() && (mostlyPrices(p) || p.all { x -> x.text.count { it.isLetter() } < 3 && x.text.length < 5 })) parts.last().addAll(p)
                else parts.add(p.toMutableList())
            }
            if (parts.size > 1) return parts.flatMap { xyCut(it, depth + 1) }
        }
        val ys = gaps(bs.map { it.rect.minY to it.rect.maxY }, h * 0.9)
        if (ys.isNotEmpty()) { val parts = splitY(ys); if (parts.size > 1) return parts.flatMap { xyCut(it, depth + 1) } }
        return listOf(bs)
    }

    private fun gaps(spans: List<Pair<Double, Double>>, minGap: Double): List<Double> {
        val out = ArrayList<Double>()
        var reach = Double.NEGATIVE_INFINITY
        for ((lo, hi) in spans.sortedBy { it.first }) {
            if (reach > Double.NEGATIVE_INFINITY && lo - reach >= minGap) out.add((lo + reach) / 2)
            reach = max(reach, hi)
        }
        return out
    }

    private fun mostlyPrices(p: List<Box>) = p.count { isPriceOnly(it.text) } >= 0.6 * p.size

    // ------------------------------------------------------------------ scripts and words

    fun isCJK(c: Char): Boolean { val v = c.code; return v in 0x3040..0x30FF || v in 0x3400..0x9FFF || v in 0xAC00..0xD7AF || v in 0xF900..0xFAFF }
    fun cjkShare(s: String): Double { val letters = s.filter { it.isLetter() }; return if (letters.isEmpty()) 0.0 else letters.count { isCJK(it) }.toDouble() / letters.length }

    /** A plain-English name for a Chinese dish built from the menu words it's made of; null when too few are known. */
    fun gloss(name: String): String? {
        val chars = name.filter { isCJK(it) }
        if (chars.isEmpty() || cjkShare(name) <= 0.5) return null
        val parts = ArrayList<String>(); var known = 0; var i = 0
        while (i < chars.length) {
            var hitLen = 0; var hit: String? = null
            var len = min(4, chars.length - i)
            while (len >= 1) { val e = MenuWords.glossary[chars.substring(i, i + len)]; if (e != null) { hitLen = len; hit = e; break }; len-- }
            if (hit != null) { if (hit.isNotEmpty() && parts.lastOrNull() != hit) parts.add(hit); known += hitLen; i += hitLen } else i++
        }
        if (parts.isEmpty() || known.toDouble() / chars.length < 0.6) return null
        val text = parts.joinToString(" ")
        return text.substring(0, 1).uppercase() + text.substring(1)
    }

    fun needsTranslation(lines: List<String>, reader: String): Boolean {
        val letters = lines.joinToString("").filter { it.isLetter() }
        if (letters.isEmpty()) return false
        val foreign = letters.count { it.code > 0x24F }
        if (foreign.toDouble() / letters.length <= 0.3) return false
        val lang = reader.take(2)
        if (lang in setOf("zh", "ja", "ko")) return cjkShare(lines.joinToString("")) < 0.3
        return true
    }

    fun isMark(c: Char): Boolean { val t = Character.getType(c); return t == Character.NON_SPACING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt() }

    fun isJunk(line: String): Boolean {
        val low = line.lowercase()
        if (low.contains("www.") || low.contains("http") || Regex("""\.(com|net|cn|org)\b""").containsMatchIn(low)) return true
        if (Regex("""^(by|no)\s*[:：]""").containsMatchIn(low) || Regex("""\bno[:：]\s*\d{6,}""").containsMatchIn(low)) return true
        // Vowel signs and tone marks (Hindi, Thai) are part of the word, not noise: Kotlin counts them as non-letters.
        val useful = line.count { it.isLetterOrDigit() || isMark(it) }
        val all = line.count { !it.isWhitespace() }
        return all == 0 || useful.toDouble() / all < 0.5
    }

    private val aboutLine = Regex("""^(includes?|including|all (selections|entrees|entrées|items|dishes)|served with|items marked|consuming|for parties|choice of|comes with|add\b|substitute|please|ask your server|available)""", RegexOption.IGNORE_CASE)
    private val newTag = Regex("""\[\s*new\s*\]|\(\s*new\s*\)""", RegexOption.IGNORE_CASE)

    /** Thai from OCR can split sara-am (ำ) into nikhahit + sara-aa (ํา); menus and the dictionary use the single form. */
    fun thaiNorm(s: String): String = s.replace("\u0E4D\u0E32", "\u0E33")

    fun cleanName(input: String): String {
        val s = thaiNorm(input)
        var t = newTag.replace(s, " ")
        while (t.isNotEmpty() && !(t[0].isLetterOrDigit() || "(（【[$€£¥￥₹₩".contains(t[0]))) t = t.substring(1)
        while (t.isNotEmpty() && ("•·*:|-–—_~.,".contains(t.last()) || t.last().isWhitespace())) t = t.dropLast(1)
        return t.replace(Regex("""\s{2,}"""), " ")
    }

    fun splitDishes(line: String, strict: Boolean): List<String> {
        if (cjkShare(line) > 0.3 && Regex("""\d\s?[元円块]\s+\p{IsHan}""").containsMatchIn(line)) {
            return line.replace(Regex("""(?<=\d)\s?([元円块])\s+(?=\p{IsHan})"""), "$1\n")
                .replace(Regex("""(?m)^(\p{IsHan}{1,4}[篇类])\s+(?=\p{IsHan})"""), "$1\n")
                .split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        }
        val price = if (strict) """(?:[€£$¥₹]\s?\d{1,4}(?:[.,]\d{2})?|\d{1,4}[.,]\d{2})""" else """(?:[€£$¥₹]\s?)?\d{1,4}(?:[.,]\d{2})?"""
        val re = Regex("""(?<=[A-Za-z\)]\s)""" + price + """(?=\s+\p{Lu}\p{Ll})""")
        val out = ArrayList<String>(); var start = 0
        for (m in re.findAll(line)) {
            val end = m.range.last + 1
            if (splitPrice(line.substring(end), strict) == null || splitPrice(line.substring(start, end), strict) == null) continue
            out.add(line.substring(start, end).trim())
            start = end
        }
        out.add(line.substring(start).trim())
        return out.filter { it.isNotEmpty() }
    }

    fun folded(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /**
     * Menu words the camera misread, put right ("Steskhouse Baked Potate" → "Steakhouse Baked Potato", "Masaal" →
     * "Masala"), only toward Tenzy's own menu words and only when exactly one is that close. With [known] (the words
     * the phone's own dictionary says are real, the iPhone's UITextChecker check) it fixes two-letter slips toward
     * every menu word and never touches a real word; without a dictionary, only one-letter slips to the menu vocabulary.
     */
    fun fixWords(s: String, known: Set<String>? = null): String {
        if (cjkShare(s) >= 0.3) return s
        val dictionary = known != null
        val targets = if (dictionary) MenuWords.all else MenuWords.vocabulary.toSet()
        return s.split(" ").joinToString(" ") { w ->
            val core = w.trim { !it.isLetter() }
            val low = core.lowercase()
            if (low.length < 4 || !core.all { it.isLetter() } || targets.contains(low) || MenuWords.all.contains(low)) return@joinToString w
            if (known != null && low in known) return@joinToString w
            val limit = if (dictionary) (if (low.length <= 4) 1 else 2) else 1
            val plain = folded(low)
            var bestD = Int.MAX_VALUE; var bestW: String? = null; var tie = false
            for (k in targets) {
                val kf = folded(k)
                if (abs(kf.length - plain.length) > limit) continue
                val d = editDistance(kf, plain)
                if (d > limit || !(kf.firstOrNull() == plain.firstOrNull() || d == 1)) continue
                val bw = bestW
                if (bw != null) { if (d < bestD) { bestD = d; bestW = k; tie = false } else if (d == bestD && folded(bw) != kf) tie = true }
                else { bestD = d; bestW = k }
            }
            val fix = bestW
            if (fix == null || tie) return@joinToString w
            val cased = if (core.first().isUpperCase()) fix.substring(0, 1).uppercase() + fix.substring(1) else fix
            w.replace(core, cased)
        }
    }

    fun editDistance(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }

    private fun capitalized(s: String) = s.lowercase().split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }

    /** The words in [input] a dictionary should check: four letters or more and not a menu word Tenzy knows. */
    fun checkable(input: List<String>): List<String> = input.flatMap { it.split(Regex("[^\\p{L}]+")) }.map { it.lowercase() }
        .filter { it.length >= 4 && it !in MenuWords.all }.distinct()

    fun parse(input: List<String>, known: Set<String>? = null): List<Item> {
        val items = ArrayList<Item>()
        var section = ""
        var heading: Pair<String, String>? = null
        var headingRun = false
        val strict = strictPrices(input)
        val rawLines = input.flatMap { splitDishes(fixWords(it.trim(), known), strict) }
        for (raw in rawLines) {
            val line = cleanName(raw.trim())
            if (!(line.length >= 2 || (line.length == 1 && isCJK(line[0]))) || isJunk(line)) continue
            if (raw.startsWith(CARD_MARK) && splitPrice(line, strict) == null) {
                items.add(item(section, line)); heading = null; headingRun = false; continue
            }
            val cjk = cjkShare(line) > 0.5
            if (cjk && splitPrice(line, strict) == null) {
                val core = line.trim { it in "()（）[]【】 " }
                if ("(（【[".contains(line[0]) || core.startsWith("以上") || core.length > 9) items.add(item(section, core, note = true))
                else {
                    val previous = section
                    section = if (headingRun && section.isNotEmpty()) "$section · $core" else core
                    heading = core to previous; headingRun = true
                }
                continue
            }
            headingRun = false
            if (aboutLine.containsMatchIn(line) && splitPrice(line, strict) == null) {
                items.add(item(section, line, note = true)); heading = null; continue
            }
            val mp = Regex("""\s+(market price|mp|m\.p\.|seasonal price|ask your server)$""", RegexOption.IGNORE_CASE).find(line)
            if (mp != null && line.substring(0, mp.range.first).count { it.isLetter() } >= 3) {
                items.add(item(section, cleanName(line.substring(0, mp.range.first)), priceText = "Market price")); heading = null; continue
            }
            val p = splitPrice(line, strict)
            if (p != null) {
                val h = heading
                if (p.name.count { it.isLetter() } >= 2) {
                    val dish = item(section, cleanName(p.name), p.value, p.shown)
                    val mk = marks(line)
                    val names = mapOf("GF" to "Gluten-free", "DF" to "Dairy-free", "V" to "Vegetarian", "VG" to "Vegan", "VE" to "Vegan", "NEW" to "New")
                    dish.tags = mk.mapNotNull { names[it] } + (if (newTag.containsMatchIn(raw) && !mk.contains("NEW")) listOf("New") else emptyList())
                    items.add(dish)
                } else if (h != null) {
                    section = h.second
                    items.add(item(section, h.first, p.value, p.shown))
                } else if (items.isNotEmpty() && items.last().price == null) {
                    items.last().price = p.value; items.last().priceText = p.shown
                }
                heading = null
                continue
            }
            val letters = line.count { it.isLetter() }
            if (letters < 2) continue
            val words = line.split(' ').filter { it.isNotEmpty() }.size
            val isCaps = line == line.uppercase() && letters >= 3
            val looksHeading = (isCaps || words <= 3) && !line.endsWith(",") && (line[0].isUpperCase() || (line[0].isLetter() && !line[0].isUpperCase() && !line[0].isLowerCase())) && words <= 4
            val last = items.lastOrNull()
            if (looksHeading) {
                heading = line to section
                section = if (isCaps) capitalized(line) else line
            } else if (last != null && last.price != null && last.detail.length < 160 && (line[0].isLowerCase() || words >= 4 || last.detail.isEmpty())) {
                last.detail = last.detail + (if (last.detail.isEmpty()) "" else " ") + line
                heading = null
            } else {
                items.add(item(section, line)); heading = null
            }
        }
        if (strict) items.removeAll { !it.note && it.price == null && it.detail.isEmpty() && it.priceText.isEmpty() }
        for (i in items) {
            if (i.note) continue
            val words = i.name + " " + i.detail
            var f = flags(words)
            if (i.tags.contains("Gluten-free")) f = f - Flag.GLUTEN
            if (i.tags.contains("Dairy-free")) f = f - Flag.DAIRY
            if (i.tags.contains("Vegan")) f = f + Flag.VEGAN + Flag.VEGETARIAN else if (i.tags.contains("Vegetarian")) f = f + Flag.VEGETARIAN
            i.flags = f
            if (cjkShare(words) > 0.3) i.caution = cjkFlags(words).second
        }
        return items
    }

    fun currency(lines: List<String>): String? {
        val all = lines.joinToString(" ").lowercase()
        val kana = all.any { it.code in 0x3040..0x30FF }
        val han = all.any { it.code in 0x4E00..0x9FFF }
        val hangul = all.any { it.code in 0xAC00..0xD7AF }
        if (all.contains("元") || all.contains("rmb") || all.contains("cny") || all.contains("块")) return "CNY"
        if (all.contains("円")) return "JPY"
        if (all.contains("₩") || all.contains("원")) return "KRW"
        if (all.contains("¥") || all.contains("￥")) return if (kana || !han) "JPY" else "CNY"
        if (hangul && Regex("""\d{4,}""").containsMatchIn(all)) return "KRW"
        if (all.contains("₺") || Regex("""\d\s?tl\b""").containsMatchIn(all)) return "TRY"
        for ((mark, code) in listOf("€" to "EUR", "£" to "GBP", "₹" to "INR", "฿" to "THB", "chf" to "CHF", "zł" to "PLN", " kr" to "SEK", "$" to "USD"))
            if (all.contains(mark)) return code
        return null
    }

    // ------------------------------------------------------------------ what's in it

    fun cjkFlags(text: String): Pair<Set<Flag>, String?> {
        var t = text
        for ((trap, swap) in MenuWords.cjkTraps) t = t.replace(trap, swap)
        val out = HashSet<Flag>()
        for ((flag, list) in MenuWords.cjkWords) if (list.any { t.contains(it) }) out.add(flag)
        var rest = t
        for (m in listOf("牛肉", "羊肉", "鸡肉", "鸭肉", "鱼肉", "兔肉", "蟹肉", "虾肉")) rest = rest.replace(m, "")
        if (rest.contains("肉")) out.add(Flag.PORK)
        if (out.any { it in setOf(Flag.PORK, Flag.BEEF, Flag.CHICKEN) }) out.add(Flag.MEAT)
        val animal = setOf(Flag.MEAT, Flag.PORK, Flag.BEEF, Flag.CHICKEN, Flag.FISH, Flag.SHELLFISH)
        if (out.none { it in animal } && MenuWords.cjkPlants.any { t.contains(it) }) {
            out.add(Flag.VEGETARIAN)
            if (out.none { it == Flag.EGG || it == Flag.DAIRY }) out.add(Flag.VEGAN)
        }
        val caution = if (out.none { it in animal }) MenuWords.cjkCautions.firstOrNull { t.contains(it.first) }?.second else null
        if (caution != null) { out.remove(Flag.VEGETARIAN); out.remove(Flag.VEGAN) }
        return out to caution
    }

    fun flags(text: String): Set<Flag> = if (cjkShare(text) > 0.3) cjkFlags(text).first + latinFlags(text) else latinFlags(text)

    private fun latinFlags(text: String): Set<Flag> {
        val lower = text.lowercase().replace(Regex("""fish[- ](fragrant|flavou?red|flavou?r)"""), "yuxiang")
        val tokens = lower.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }.toSet()
        val out = HashSet<Flag>()
        for ((flag, list) in MenuWords.words) if (list.any { w -> if (w.length <= 4) tokens.contains(w) else (tokens.contains(w) || lower.contains(w)) }) out.add(flag)
        if (out.contains(Flag.PORK) || out.contains(Flag.BEEF) || out.contains(Flag.CHICKEN)) out.add(Flag.MEAT)
        if (Regex("""\((vg|ve|vegan)\)|\bvegan\b|🌱""").containsMatchIn(lower)) { out.add(Flag.VEGAN); out.add(Flag.VEGETARIAN) }
        val animal = setOf(Flag.MEAT, Flag.PORK, Flag.BEEF, Flag.CHICKEN, Flag.FISH, Flag.SHELLFISH)
        if (out.none { it in animal } && MenuWords.plants.any { tokens.contains(it) }) {
            out.add(Flag.VEGETARIAN)
            if (out.none { it == Flag.EGG || it == Flag.DAIRY }) out.add(Flag.VEGAN)
        }
        if (Regex("""\(v\)|\bvegetarian\b|\bvegetariano\b|\bvégétarien\b|\bvegetarisch\b""").containsMatchIn(lower)) out.add(Flag.VEGETARIAN)
        return out
    }

    /** "3: peanuts, egg, fish" lines from the phone's AI → flags per dish number (the iPhone's MenuAI.parse). */
    fun parseUsual(reply: String, count: Int): Map<Int, Set<Flag>> {
        val out = HashMap<Int, Set<Flag>>()
        val words = listOf("pork" to Flag.PORK, "bacon" to Flag.PORK, "ham" to Flag.PORK, "lard" to Flag.PORK, "beef" to Flag.BEEF,
            "chicken" to Flag.CHICKEN, "fish" to Flag.FISH, "anchov" to Flag.FISH, "shrimp" to Flag.SHELLFISH, "prawn" to Flag.SHELLFISH, "crab" to Flag.SHELLFISH,
            "lobster" to Flag.SHELLFISH, "shellfish" to Flag.SHELLFISH, "oyster" to Flag.SHELLFISH, "clam" to Flag.SHELLFISH, "mussel" to Flag.SHELLFISH,
            "milk" to Flag.DAIRY, "cheese" to Flag.DAIRY, "butter" to Flag.DAIRY, "cream" to Flag.DAIRY, "dairy" to Flag.DAIRY, "yogurt" to Flag.DAIRY, "ghee" to Flag.DAIRY,
            "egg" to Flag.EGG, "peanut" to Flag.NUTS, "nut" to Flag.NUTS, "almond" to Flag.NUTS, "cashew" to Flag.NUTS, "walnut" to Flag.NUTS, "pistachio" to Flag.NUTS,
            "wheat" to Flag.GLUTEN, "gluten" to Flag.GLUTEN, "flour" to Flag.GLUTEN, "soy sauce" to Flag.GLUTEN, "bread" to Flag.GLUTEN,
            "lamb" to Flag.MEAT, "meat" to Flag.MEAT, "duck" to Flag.MEAT, "goat" to Flag.MEAT, "chili" to Flag.SPICY, "chilli" to Flag.SPICY, "spicy" to Flag.SPICY)
        for (line in reply.lines()) {
            val parts = line.split(":", limit = 2)
            if (parts.size != 2) continue
            val n = parts[0].filter { it.isDigit() }.toIntOrNull() ?: continue
            if (n < 1 || n > count) continue
            val low = parts[1].lowercase()
            if (low.contains("none") && low.length < 12) continue
            val f = HashSet<Flag>()
            for ((w, flag) in words) if (low.contains(w)) f.add(flag)
            if (f.contains(Flag.CHICKEN) || f.contains(Flag.BEEF) || f.contains(Flag.PORK)) f.add(Flag.MEAT)
            if (f.isNotEmpty()) out[n] = f
        }
        return out
    }

    /** Without the phone's AI: one dish from each of the first sections that fit, as "name — price". */
    fun fallbackPicks(fitting: List<Item>, named: (Item) -> String): List<String> {
        val out = ArrayList<String>(); val seen = HashSet<String>()
        for (it in fitting) if (seen.add(it.section)) out.add(named(it) + " — " + it.priceText)
        return out.take(3)
    }
}

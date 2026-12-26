package com.handytools.app.tools.business


/** A price list as a spreadsheet, out and in, and all prices raised or lowered at once (twin of iOS `PriceSheet.swift`). Pure. */
enum class PriceRound(val title: String) {
    CENTS("To the cent"), HALF("To 0.50"), WHOLE("To whole numbers"), NINETY_NINE("Ending in .99");
    fun apply(v: Double): Double = when (this) {
        CENTS -> Math.round(v * 100) / 100.0
        HALF -> maxOf(0.5, Math.round(v * 2) / 2.0)
        WHOLE -> maxOf(1.0, Math.round(v).toDouble())
        NINETY_NINE -> maxOf(0.99, Math.round((Math.round(v + 0.01) - 0.01) * 100) / 100.0)
    }
}

object PriceSheet {
    fun changed(items: List<PriceList.Item>, percent: Double, round: PriceRound, group: String? = null): List<PriceList.Item> =
        items.map { i -> if (group != null && (i.group ?: "") != group) i else i.copy(price = round.apply(i.price * (1 + percent / 100))) }

    fun csv(items: List<PriceList.Item>): String {
        fun cell(s: String): String {
            // A name that begins like a formula stays text when a spreadsheet opens it.
            val t = if (s.firstOrNull()?.let { it in "=+-@" } == true) "'$s" else s
            return if (t.any { it in ",\"\n\r" }) "\"" + t.replace("\"", "\"\"") + "\"" else t
        }
        return (listOf("Group,Item,Unit,Price") + items.map { listOf(cell(it.group ?: ""), cell(it.name), cell(it.unit), String.format(java.util.Locale.US, "%.2f", it.price)).joinToString(",") })
            .joinToString("\r\n") + "\r\n"
    }

    /** Rows of a spreadsheet file, whatever the separator, with line breaks inside quotes. */
    fun rows(text: String): List<List<String>> {
        val t = text.replace("\uFEFF", "").replace("\r\n", "\n").replace("\r", "\n")
        val head = t.substringBefore('\n')
        val sep = listOf('\t', ';', ',').maxByOrNull { c -> head.count { it == c } }?.takeIf { c -> head.count { it == c } > 0 } ?: ','
        val out = ArrayList<List<String>>(); var row = ArrayList<String>(); val cell = StringBuilder(); var quoted = false; var i = 0
        while (i < t.length) {
            val c = t[i]; val next = t.getOrNull(i + 1); i++
            if (quoted) { if (c == '"') { if (next == '"') { cell.append(c); i++ } else quoted = false } else cell.append(c) }
            else if (c == '"' && cell.isEmpty()) quoted = true
            else if (c == sep) { row.add(cell.toString()); cell.clear() }
            else if (c == '\n') { row.add(cell.toString()); out.add(row); row = ArrayList(); cell.clear() }
            else cell.append(c)
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); out.add(row) }
        return out.map { r -> r.map { it.trim() } }.filter { r -> !r.all { it.isEmpty() } }
    }

    /** "1.025,50 €", "$1,120.50", "12,00" → the number; null when it isn't money. */
    fun money(s: String): Double? {
        if (s.none { it.isDigit() } || s.contains('%')) return null
        val n = s.filter { it.isDigit() || it == '.' || it == ',' || it == '-' }.trim('-')
        if (n.isEmpty()) return null
        val last = n.indexOfLast { it == '.' || it == ',' }
        val v = if (last >= 0 && n.length - last - 1 in 1..2) (n.substring(0, last).filter { it.isDigit() } + "." + n.substring(last + 1)).toDoubleOrNull()
            else n.filter { it.isDigit() }.toDoubleOrNull()
        return v?.takeIf { it > 0 }
    }

    data class Read(val items: List<PriceList.Item>, val left: Int)
    /** The items in a spreadsheet, by its headings or, without any, by what the columns hold. `left`: rows with no price or no name. */
    fun read(text: String, newId: () -> String = { java.util.UUID.randomUUID().toString() }): Read {
        val rs = rows(text).toMutableList(); val first = rs.firstOrNull() ?: return Read(emptyList(), 0)
        fun column(p: String) = first.indexOfFirst { Regex("^($p)", RegexOption.IGNORE_CASE).containsMatchIn(it) }.takeIf { it >= 0 }
        var p = column("price|preis|precio|prix|prezzo|preço|cost|amount|rate|unit price|कीमत|価格|价格")
        var n = column("item|name|product|service|description|artikel|artículo|producto|servicio|article|prodotto|produto|serviço|नाम|品名|名称")
        var u = column("unit$|per$|einheit|unidad|unité|unità|unidade"); var g = column("group|category|section|gruppe|kategorie|categor|catégorie|groupe|gruppo")
        if (p != null || n != null) rs.removeAt(0) else { u = null; g = null }
        val width = rs.maxOfOrNull { it.size } ?: 0
        fun share(k: Int, ok: (String) -> Boolean): Double { val f = rs.mapNotNull { r -> r.getOrNull(k)?.takeIf { it.isNotEmpty() } }; return if (f.isEmpty()) 0.0 else f.count(ok).toDouble() / maxOf(1, rs.size) }
        // The price is the last column that is money all the way down; the name the first that is words.
        if (p == null) p = (0 until width).lastOrNull { k -> k != n && share(k) { money(it) != null && it.count { c -> c.isLetter() } <= 3 } > 0.6 }
        if (n == null) n = (0 until width).firstOrNull { k -> k != p && k != g && k != u && share(k) { it.count { c -> c.isLetter() } > 1 } > 0.6 }
        val pc = p ?: return Read(emptyList(), rs.size); val nc = n ?: return Read(emptyList(), rs.size)
        fun at(r: List<String>, k: Int?) = k?.let { r.getOrNull(it) } ?: ""
        val out = ArrayList<PriceList.Item>()
        for (r in rs) { val name = at(r, nc); val v = money(at(r, pc)); if (v != null && name.isNotEmpty()) out += PriceList.Item(newId(), name.removePrefix("'"), v, at(r, u), at(r, g).ifEmpty { null }) }
        return Read(out, rs.size - out.size)
    }
}

/** In the order the groups first come up; things without one first. */
fun PriceList.grouped(items: List<PriceList.Item>): List<Pair<String, List<PriceList.Item>>> {
    val order = ArrayList<String>()
    for (i in items) { val g = i.group ?: ""; if (g !in order) order += g }
    val k = order.indexOf(""); if (k > 0) { order.removeAt(k); order.add(0, "") }
    return order.map { g -> g to items.filter { (it.group ?: "") == g } }
}

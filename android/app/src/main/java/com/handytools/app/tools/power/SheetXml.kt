package com.handytools.app.tools.power

import java.time.LocalDate

/** The XML inside an .xlsx, as rows of cells. Pure, so it's checked without a phone. */
object SheetXml {
    private val all = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    private fun plain(x: String) = x.replace(Regex("<rPh.*?</rPh>", all), "").let { Regex("<t[^>]*?(?:/>|>(.*?)</t>)", all).findAll(it).joinToString("") { m -> m.groupValues[1] } }.let(::unescape)
    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&#10;", " ").replace("&amp;", "&")
    private fun column(ref: String): Int = ref.takeWhile { it.isLetter() }.uppercase().fold(0) { n, c -> n * 26 + (c - 'A' + 1) } - 1

    fun rows(sheet: String, shared: String?, styles: String?, most: Int = 2000): List<List<String>> {
        val words = shared?.let { Regex("<si[^>]*?(?:/>|>(.*?)</si>)", all).findAll(it).map { m -> plain(m.groupValues[1]) }.toList() }.orEmpty()
        // Which cell styles are dates: Excel keeps a day as a count of days.
        val own = styles?.let { Regex("<numFmt [^>]*?>", all).findAll(it).mapNotNull { m -> val id = Regex("numFmtId=\"(\\d+)\"").find(m.value)?.groupValues?.get(1)?.toInt(); val f = Regex("formatCode=\"([^\"]*)\"").find(m.value)?.groupValues?.get(1)
            if (id != null && f != null && Regex("[dy]", RegexOption.IGNORE_CASE).containsMatchIn(f.replace(Regex("\\[[^]]*]|\\\\.|&quot;.*?&quot;"), ""))) id else null }.toSet() }.orEmpty()
        val dates = styles?.let { Regex("<cellXfs.*?</cellXfs>", all).find(it)?.value }?.let { x -> Regex("<xf [^>]*?numFmtId=\"(\\d+)\"", all).findAll(x).map { m -> m.groupValues[1].toInt().let { it in 14..17 || it == 22 || it in own } }.toList() }.orEmpty()
        val out = ArrayList<List<String>>()
        for (r in Regex("<row[^>]*?(?:/>|>(.*?)</row>)", all).findAll(sheet)) {
            if (out.size >= most) break
            val cells = ArrayList<String>()
            for (c in Regex("<c( [^>]*?)?(?:/>|>(.*?)</c>)", all).findAll(r.groupValues[1])) {
                val attrs = c.groupValues[1]; val body = c.groupValues[2]
                Regex(" r=\"([A-Z]+)\\d+\"").find(attrs)?.let { m -> val at = column(m.groupValues[1]); while (cells.size < at && cells.size < 300) cells += "" }
                val type = Regex(" t=\"(\\w+)\"").find(attrs)?.groupValues?.get(1); val v = Regex("<v[^>]*>(.*?)</v>", all).find(body)?.groupValues?.get(1)?.let(::unescape).orEmpty()
                val style = Regex(" s=\"(\\d+)\"").find(attrs)?.groupValues?.get(1)?.toIntOrNull()
                cells += when (type) { "s" -> words.getOrNull(v.toIntOrNull() ?: -1).orEmpty(); "inlineStr" -> plain(body); "b" -> if (v == "1") "TRUE" else "FALSE"; "str", "e", "d" -> v
                    else -> if (style != null && dates.getOrNull(style) == true) v.toDoubleOrNull()?.let { LocalDate.of(1899, 12, 30).plusDays(it.toLong()).toString() } ?: v else number(v) }
            }
            out += cells
        }
        while (out.isNotEmpty() && out.last().all { it.isBlank() }) out.removeAt(out.lastIndex)
        return out
    }
    /** 0.30000000000000004 is how a computer keeps 0.3. */
    private fun number(v: String): String { val d = v.toDoubleOrNull() ?: return v; if (v.length < 14) return v; return java.math.BigDecimal(d).round(java.math.MathContext(12)).stripTrailingZeros().toPlainString() }
}

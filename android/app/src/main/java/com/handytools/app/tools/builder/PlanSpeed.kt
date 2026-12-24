package com.handytools.app.tools.builder

/**
 * "Describe it": how fast a video should play, said in any of the app's languages (24 Dec): "3 times slower", "at half speed", "10x", "dreimal langsamer",
 * "慢3倍", "3倍遅く". Pure, tested.
 */
internal object PlanSpeed {
    class Said(val rate: Double, val words: String, val at: IntRange)
    private val one = mapOf(
        2 to "two|dos|deux|zwei|due|dois|duas|दो|二|两|兩", 3 to "three|tres|trois|drei|tre|três|तीन|三", 4 to "four|cuatro|quatre|vier|quattro|quatro|चार|四", 5 to "five|cinco|cinq|fünf|fuenf|cinque|पाँच|पांच|五",
        6 to "six|seis|sechs|sei|छह|六", 8 to "eight|ocho|huit|acht|otto|oito|आठ|八", 10 to "ten|diez|dix|zehn|dieci|dez|दस|十")
    private val counted = one.values.joinToString("|")
    // "3x" is a speed by itself; "3 times" only next to a word for fast or slow.
    private val TIMES = Regex("""(?<![\p{L}\p{N}.,])(?:(\d+(?:[.,]\d+)?)|($counted)) ?-?(?:(x|×)(?![\p{L}\p{N}])(?! ?\d)|(?:times|fold|veces|fois|volte|vezes|mal|fach\p{L}*|गुना|गुनी|倍)(?! (?:a|per) )|(?= ?speed\b))""")
    // The same without a space before it, as Chinese and Japanese write.
    private val JOINED = Regex("""(?<![\d.])(?:(\d+(?:\.\d+)?)|([二两兩三四五六八十])) ?(?:倍|x(?![\p{L}\p{N}]))""")
    private val HALF = Regex("""half(?:[- ]| the | of the |-the-)?speed|half as (?:fast|quick)|(?:mitad de (?:la )?|media )velocidad|(?:moiti[eé] (?:de (?:la |sa )?)?|mi-?|demi-?)vitesse|halbe[rnms]? (?:geschwindigkeit|tempo)|halb so schnell|(?:met[aà] |mezza )(?:della |di )?velocit[aà]|metade da velocidade|meia velocidade|आधी (?:गति|रफ़्तार|रफ्तार|स्पीड)|半分の(?:速度|速さ|スピード)|半速|一半的?速度|速度减半""")
    private val DOUBLE = Regex("""(?:double|twice|doubled|doppelt|doppelte[rnm]?|al doble|doble|le double|al doppio|doppi[ao]|o dobro|dobro|दोगुन\p{L}*|दुगन\p{L}*|दुगुन\p{L}*)""")
    private val TRIPLE = Regex("""\b(?:triple|al triplo|triplo)\b""")
    private val SLOW = Regex("""slow|lent[oae]|ralent|langsam|rallent|devagar|धीम|धीर|遅|スロー|慢""")
    private val FAST = Regex("""fast|quick|speed|sped|r[aá]pid|vite|acc?[eé]l|schnell|veloc|तेज|速|早|快""")

    /** The first speed named in [s0], or null. */
    fun find(s0: String): Said? = all(s0).firstOrNull()
    fun all(s0: String): List<Said> {
        // "My slow motion video" says what it is, not which way it goes.
        val s = Regex("""(?<=\b(?:my|this|the|a) )(?:slow[ -]?mo(?:tion)?|slow|fast)(?= (?:videos?|clips?|recordings?|films?)\b)""").replace(s0.lowercase()) { " ".repeat(it.value.length) }
        val found = ArrayList<Said>()
        HALF.findAll(s).forEach { found += Said(0.5, it.value.trim(), it.range) }
        fun add(m: MatchResult, n: Double, alone: Boolean) { if (found.any { it.at.first <= m.range.last && m.range.first <= it.at.last }) return
            val slow = near(s, m.range, SLOW); val fast = near(s, m.range, FAST); if (minOf(slow, fast) > (if (alone) Int.MAX_VALUE - 1 else 28) || n <= 0) return
            val tail = Regex("""^ ?(?:as )?(?:fast\w*|slow\w*|speed|quick\w*)""").find(s.substring(m.range.last + 1))?.value.orEmpty()
            found += Said(if (slow < Int.MAX_VALUE && slow <= fast && n > 1) 1 / n else n, (m.value + tail).trim(), m.range) }
        for (p in listOf(TIMES, JOINED)) p.findAll(s).forEach { m -> val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: one.entries.firstOrNull { m.groupValues[2] in it.value.split('|') }?.key?.toDouble() ?: return@forEach
            if (BIGGER.containsMatchIn(s.substring(m.range.last + 1))) return@forEach
            add(m, n, m.value.endsWith("x") || m.value.endsWith("×")) }
        DOUBLE.findAll(s).forEach { add(it, 2.0, false) }; TRIPLE.findAll(s).forEach { add(it, 3.0, false) }
        return found.sortedBy { it.at.first } }
    /** "Play my video at 10x", with no word for fast or slow: a speed all the same, and said as one. */
    fun plain(ask: String): String { val s = ask.lowercase(); if (FAST.containsMatchIn(s) || SLOW.containsMatchIn(s) || !Regex("""\b(?:videos?|clips?|films?|movies?|footage|vídeos?|vidéos?)\b|वीडियो|動画|ビデオ|视频|影片""").containsMatchIn(s)) return ask
        val m = TIMES.find(s)?.takeIf { it.groupValues[3].isNotEmpty() && !BIGGER.containsMatchIn(s.substring(it.range.last + 1)) && s.length == ask.length } ?: return ask
        return ask.substring(0, m.range.last + 1) + " speed" + ask.substring(m.range.last + 1) }
    private val BIGGER = Regex("""^ (?:as )?(?:big|large|small|zoom|loud|long|short)""")
    /** How far the nearest word like [p] is from [at]. */
    private fun near(s: String, at: IntRange, p: Regex): Int = p.findAll(s).minOfOrNull { m -> if (m.range.first > at.last) m.range.first - at.last - 1 else (at.first - m.range.last - 1).coerceAtLeast(0) } ?: Int.MAX_VALUE
}

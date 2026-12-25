package com.handytools.app.tools.builder

// One safety rule in front of BOTH today's rules and the reader (same as reader/safety/guard.py).
// If the words say don't / not / without / keep / leave / no (nine languages) and the plan would act,
// Tenzy asks one question instead. A negation that is part of a planned step's own request
// ("without sound" for mute) does not count. ownNegations = lines "step<TAB>words" from own-negations.txt.
object SafetyGate {
    private val NEG = Regex("(?U)(?:\\b(?:don'?t|do not|dont|not|never|no|without|keep|leave|stay\\w*|stop|skip|as it is|included|se queda\\w*|nicht|kein\\w*|ohne|lass\\w*|behalt\\w*|bleib\\w*|nichts|sin|nunca|d[eé]ja\\w*|d[eé]j[ae]lo\\w*|se vean|toda la duraci[oó]n|tutta la durata|dura[cç][aã]o toda|poora|rakh\\w*|tout le texte|tutto il testo|si devono vedere|doit voir|aparecer|dikhn\\w*|sichtbar|visible|visibili|entero|entier|intero|inteiro|mant[eé]n\\w*|ne|pas|sans|jamais|laisse\\w*|garde\\w*|non|senza|mai|niente|lascia\\w*|tieni|não|nao|sem|deixa\\w*|mant[eé]m|mat|bina|rehne|nahi|nahin|as is|tel quel)\\b|मत|नहीं|बिना|रहने|रखो|ないで|せず|なし|いらない|残|そのまま|不要|别|不用|保留|留着|无需|没有|全文|見えるように|看到|じゃなくて|रखो)", RegexOption.IGNORE_CASE)
    private val CJ = Regex("[\\u0900-\\u097f\\u3040-\\u30ff\\u4e00-\\u9fff]")
    private val WORD = Regex("[\\p{L}\\p{M}\\p{N}_']+")
    private val STOP = setOf("a","an","as","das","de","den","der","die","ein","eine","el","en","es","esto","il","isso","it","la","le","les","lo","me","my","o","os","que","se","that","the","this","to","un","una","ça")
    private var own: Map<String, Set<String>> = emptyMap()
    @Volatile private var loaded = false
    /** The list ships inside the app (and the plain tests), so it's there without anything being set up first. */
    private fun ready() { if (loaded) return; synchronized(this) { if (!loaded) { runCatching { SafetyGate::class.java.getResourceAsStream("/tenzy/own-negations.txt")?.bufferedReader()?.use { load(it.readText()) } }; loaded = true } } }

    /** The step names it knows, from a plan: what's made, each step, where it goes. */
    fun ids(c: Chain): List<String> = (when { c.collage -> listOf("@collage"); c.gif -> listOf("@gifmaker"); else -> emptyList() }) + c.steps.map { it.block.id } +
        listOfNotNull(when (c.finish?.kind) { "mail" -> ">email"; "message" -> ">message"; "whatsapp" -> ">whatsapp"; else -> null })

    fun load(text: String) {
        loaded = true
        own = text.lineSequence().filter { '\t' in it }.map { it.substringBefore('\t') to it.substringAfter('\t') }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
    }

    internal fun key(t: String, m: MatchResult): String {
        val g = m.value
        if (CJ.matchesAt(g, 0)) return t.substring(maxOf(0, m.range.first - 1), m.range.last + 1)
        val k = mutableListOf(g)
        for (x in WORD.findAll(t.substring(m.range.last + 1)).map { it.value }.take(3)) { k += x; if (x !in STOP) break }
        return k.joinToString(" ")
    }

    /** true = do not act, ask one question instead. */
    fun shouldAsk(text: String, steps: List<String>): Boolean {
        ready()
        val t = text.lowercase().trim().split(Regex("\\s+")).joinToString(" ")
        val st = steps.filter { it.isNotEmpty() && it != "none" }
        if (st.isEmpty()) return false
        val ms = NEG.findAll(t).toList()
        if (ms.isEmpty()) return false
        val mine = st.flatMap { own[it] ?: emptySet() }
        return !ms.all { m -> val k = key(t, m); mine.any { k.startsWith(it) } }
    }
}

package com.handytools.app.tools.builder

// One safety rule in front of BOTH today's rules and the reader (same as reader/safety/guard.py).
// If the words say don't / not / without / keep / leave / no (nine languages) and the plan would act,
// Tenzy asks one question instead. A negation that is part of a planned step's own request
// ("without sound" for mute) does not count. ownNegations = lines "step<TAB>words" from own-negations.txt.
object SafetyGate {
    /** Android's own pattern engine already reads letters and word edges in every script, and refuses Java's (?U) flag outright (the rule
     *  crashed on the phone). On a plain computer (the tests) the flag stays, so both read the same. */
    private val DALVIK = System.getProperty("java.vm.name").orEmpty().contains("Dalvik", ignoreCase = true)
    private fun rx(p: String, vararg o: RegexOption) = Regex(if (DALVIK) p.replace("(?U)", "") else p, o.toSet())

    @Volatile private var loaded = false
    /** The lists ship inside the app (and the plain tests), so they're there without anything being set up first. */
    private fun ready() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            fun res(n: String) = SafetyGate::class.java.getResourceAsStream("/tenzy/$n")?.bufferedReader()?.use { it.readText() }
            runCatching { res("own-negations.txt")?.let(::load); res("same.tsv")?.let(::loadSame); res("step-words.txt")?.let(::loadWords) }
            loaded = true
        }
    }

    /** The step names it knows, from a plan: what's made, each step, where it goes. */
    fun ids(c: Chain): List<String> = (when { c.collage -> listOf("@collage"); c.gif -> listOf("@gifmaker"); else -> emptyList() }) + c.steps.map { it.block.id } +
        listOfNotNull(when (c.finish?.kind) { "mail" -> ">email"; "message" -> ">message"; "whatsapp" -> ">whatsapp"; else -> null })

    private val NEG = rx("(?U)(?:\\b(?:don'?t|do not|dont|not|never|no|without|keep|leave|stay\\w*|stop|skip|as it is|included|se queda\\w*|nicht|kein\\w*|ohne|lass\\w*|evit\\w*|[ée]vit\\w*|ni se te ocurra|ni se le ocurra|guai a|behalt\\w*|bleib\\w*|nichts|sin|nunca|d[eé]ja\\w*|d[eé]j[ae]lo\\w*|se vean|toda la duraci[oó]n|tutta la durata|dura[cç][aã]o toda|poora|rakh\\w*|tout le texte|tutto il testo|si devono vedere|doit voir|aparecer|dikhn\\w*|sichtbar|visible|visibili|entero|entier|intero|inteiro|mant[eé]n\\w*|ne|pas|sans|jamais|laisse\\w*|garde\\w*|non|senza|mai|niente|lascia\\w*|tieni|não|nao|sem|deixa\\w*|mant[eé]m|mat|bina|rehne|nahi|nahin|as is|tel quel)\\b|मत|नहीं|बिना|रहने|रखो|ないで|せず|なし|いらない|なくていい|なくても|なくて大丈夫|ないように|やめて|じゃなく|ではなく|変えず|まま|残|そのまま|不要|别|不用|保留|留着|无需|没有|全文|見えるように|看到|じゃなくて|रखो)", RegexOption.IGNORE_CASE)
    private val CJ = Regex("[\\u0900-\\u097f\\u3040-\\u30ff\\u4e00-\\u9fff]")
    private val WORD = Regex("[\\p{L}\\p{M}\\p{N}_']+")
    private val STOP = setOf("a","an","as","das","de","den","der","die","ein","eine","el","en","es","esto","il","isso","it","la","le","les","lo","me","my","o","os","que","se","that","the","this","to","un","una","ça")
    private var own: Map<String, Set<String>> = emptyMap()
    private var same: Regex? = null
    private var topics: List<Triple<String, Set<String>, Regex>> = emptyList()
    private var extra: List<Pair<String, Regex>> = emptyList()
    private var kinds: List<Triple<String, Set<String>, Regex>> = emptyList()
    private val DEV = Regex("[\\u0900-\\u097f]")
    private val HINGLISH = Regex("mat\\b|nahi|nahin|rehne|rakh|bina|rahe")
    private val CONTRAST = Regex("じゃなく|ではなく")
    private val BINA = Regex("bina|बिना")
    private var ftTypes: Regex? = null; private var ftConvert: Regex? = null; private var ftKeep: Regex? = null; private var ftHold: Regex? = null
    private val FTSTEPS = setOf("convertImage")
    private fun norm(x0: String): String { val x = if (x0.endsWith("s")) x0.dropLast(1) else x0; return if (x == "jpeg" || x == "jpg") "jpg" else if (x == "tiff") "tif" else x }
    /** a file-type change is planned, the words name one type but never ask for a different one */
    fun keepType(t: String, st: List<String>): Boolean {
        val types = ftTypes ?: return false
        if (st.none { it in FTSTEPS }) return false
        val ms = types.findAll(t).toList()
        val ty = ms.map { norm(it.value) }.toSet()
        if (ty.isEmpty() || ty.size >= 2) return false
        for (m in ms) {
            val w = t.substring(maxOf(0, m.range.first - 30), minOf(t.length, m.range.last + 31))
            if (ftKeep?.containsMatchIn(w) == true) return true
            if (ftHold?.containsMatchIn(clause(t, m, true)) == true) return true
        }
        return ftConvert?.containsMatchIn(t) != true
    }
    private val LIKE = rx("(?U)\\b(?:same|mismo|misma|m[eê]me|stesso|stessa|mesmo|mesma|gleich\\w*)\\s+\\w+\\s+(?:as|que|como|come|wie)\\b")

    /** same.tsv: "same<TAB>regex" and "topic<TAB>step|step<TAB>regex" lines. */
    fun loadSame(text: String) {
        val t = mutableListOf<Triple<String, Set<String>, Regex>>(); val e = mutableListOf<Pair<String, Regex>>(); val kk = mutableListOf<Triple<String, Set<String>, Regex>>()
        for (l in text.lines()) {
            if (l.startsWith("#") || l.isBlank()) continue
            val f = l.split('\t')
            if (f[0] == "ftype:types") ftTypes = rx("(?U)" + f[1]) else if (f[0] == "ftype:convert") ftConvert = rx("(?U)" + f[1]) else if (f[0] == "ftype:keep") ftKeep = rx("(?U)" + f[1]) else if (f[0] == "ftype:hold") ftHold = rx("(?U)" + f[1]) else if (f[0] == "same") same = rx("(?U)" + f[1]) else if (f[0].startsWith("kind:")) kk += Triple(f[0].substring(5), f[1].split('|').toSet(), rx("(?U)" + f[2])) else if (f[0].startsWith("same:")) e += f[0].substring(5) to rx("(?U)" + f[1]) else t += Triple(f[0], f[1].split('|').toSet(), rx("(?U)" + f[2]))
        }
        topics = t; extra = e; kinds = kk
    }

    /** a planned step would change something the words say must stay the same */
    fun keepSame(t: String, st: List<String>): String? {
        if (keepType(t, st)) return "format"
        val s = same ?: return null
        for (m in s.findAll(t)) {
            if (LIKE.matchesAt(t, m.range.first)) continue
            val w = t.substring(maxOf(0, m.range.first - 30), minOf(t.length, m.range.last + 31))
            for ((name, steps, rx) in topics) if (st.any { it in steps } && rx.containsMatchIn(w)) return name
        }
        for ((name, ex) in extra) for (m in ex.findAll(t)) {
            if (GONE.containsMatchIn(clause(t, m, true))) continue
            val w = t.substring(maxOf(0, m.range.first - 30), minOf(t.length, m.range.last + 31))
            for ((n, steps, rx) in topics) if (n == name && st.any { it in steps } && rx.containsMatchIn(w)) return name
        }
        return null
    }

    fun load(text: String) {
        loaded = true
        own = text.lineSequence().filter { '\t' in it }.map { it.substringBefore('\t') to it.substringAfter('\t') }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
    }

    internal fun key(t: String, m: MatchResult): String {
        val g = m.value
        if (DEV.matchesAt(g, 0)) { val b = t.substring(0, m.range.first).split(' ').filter { it.isNotEmpty() }; return (if (b.isEmpty()) "" else b.last() + " ") + g }
        if (CJ.matchesAt(g, 0)) return t.substring(maxOf(0, m.range.first - 1), m.range.last + 1)
        val k = mutableListOf(g)
        for (x in WORD.findAll(t.substring(m.range.last + 1)).map { it.value }.take(3)) { k += x; if (x !in STOP) break }
        return k.joinToString(" ")
    }

    private val CUT = rx("(?U)[,，、。;；!?！？:]|\\b(?:then|and then|after that|also|but|and|luego|después|pero|y|depois|mas|e|ensuite|puis|mais|et|dann|danach|aber|und|poi|quindi|ma|phir|aur|lekin|par)\\b|そして|それから|でも|然后|但是|但|再|फिर|और|लेकिन")
    private val BACK = rx("(?U)(?:[\\u0900-\\u097f\\u3040-\\u30ff\\u4e00-\\u9fff]|\\bmat\\b|\\bnahi\\w*|\\brehne\\b|\\bkeep|\\bleave|\\bstay|bleib|lass|behalt|garde|d[eé]j|lascia|deixa|mant[eé]|reste|resta|fica|queda|stays?\\b|remain|sigue|continua|tal cual|tel quel|as it is|as is)")
    private val TW = rx("(?U)[\\u3040-\\u30ff\\u4e00-\\u9fff]+|[\\w\\u0900-\\u097f]+")
    private val CJK = Regex("[\\u3040-\\u30ff\\u4e00-\\u9fff]")
    private var words: Map<String, Set<String>> = emptyMap()

    /** step-words.txt: "step<TAB>word" lines. */
    fun loadWords(text: String) {
        words = text.lineSequence().filter { '\t' in it }.map { it.substringBefore('\t') to it.substringAfter('\t') }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
    }

    private fun isAscii(x: String) = x.all { it.code < 128 }
    internal fun toks(s: String): List<String> {
        val o = mutableListOf<String>()
        for (m in TW.findAll(s)) {
            val t = m.value
            if (CJK.matchesAt(t, 0)) { if (t.length < 2) o += t else for (i in 0 until t.length - 1) o += t.substring(i, i + 2) }
            else if (t.length >= 3) o += if (isAscii(t)) t.take(5) else t
        }
        return o
    }
    private fun hit(a: String, b: String): Boolean {
        if (a == b) return true
        val n = minOf(a.length, b.length)
        return n >= 4 && isAscii(a) && isAscii(b) && a.take(n) == b.take(n)
    }
    private fun clause(t: String, m: MatchResult, back: Boolean): String {
        val cs = CUT.findAll(t).toList()
        val a = (listOf(0) + cs.map { it.range.last + 1 }).filter { it <= m.range.first }.max()
        val z = (cs.map { it.range.first } + t.length).filter { it >= m.range.last + 1 }.min()
        return (if (back) t.substring(a, m.range.first) else "") + " " + t.substring(m.range.last + 1, z)
    }

    private val MORE = rx("(?U)^\\s*(?:\\S+\\s+){0,4}?(?:mais|m[aá]s|plus|pi[uù]|more|mehr|zyada|z[iy]ada)\\b")
    private val LOSS = rx("(?U)\\b(?:without (?:losing|any loss)|sin perder|sans perdre|senza perdere|sem perder|ohne (?:\\w+ )?(?:verlust|zu verlieren)|bina (?:quality )?kharab)")
    private val LEAVEMAKE = Regex("d[eé]ix|d[eé]j|laiss|lasci")
    private val ONLY = rx("(?U)(?:(?<![\\w\\u0900-\\u097f])(?=[\\w\\u0900-\\u097f])|(?<=[\\w\\u0900-\\u097f])(?![\\w\\u0900-\\u097f]))(?:keep|leave|deja|laisse|lascia|deixa|behalte|lass|rakh[\\w\\u0900-\\u097f]*|garde|tieni|mant[eé]n)\\s+(?:[\\w\\u0900-\\u097f]+\\s+)?(?:only|just|solo|s[oó]lo|seulement|uniquement|nur|soltanto|apenas|s[oó]|sirf|bas)(?:(?<![\\w\\u0900-\\u097f])(?=[\\w\\u0900-\\u097f])|(?<=[\\w\\u0900-\\u097f])(?![\\w\\u0900-\\u097f]))|(?:(?<![\\w\\u0900-\\u097f])(?=[\\w\\u0900-\\u097f])|(?<=[\\w\\u0900-\\u097f])(?![\\w\\u0900-\\u097f]))(?:only|just|solo|s[oó]lo|seulement|nur|soltanto|apenas|sirf|bas)(?:(?<![\\w\\u0900-\\u097f])(?=[\\w\\u0900-\\u097f])|(?<=[\\w\\u0900-\\u097f])(?![\\w\\u0900-\\u097f])).{0,60}(?:(?<![\\w\\u0900-\\u097f])(?=[\\w\\u0900-\\u097f])|(?<=[\\w\\u0900-\\u097f])(?![\\w\\u0900-\\u097f]))(?:keep|deja|garde|tieni|behalt[\\w\\u0900-\\u097f]*|mant[eé]n|deixa|rakh[\\w\\u0900-\\u097f]*)(?:(?<![\\w\\u0900-\\u097f])(?=[\\w\\u0900-\\u097f])|(?<=[\\w\\u0900-\\u097f])(?![\\w\\u0900-\\u097f]))")
    private val ORIG = rx("(?U)(?:(?<![\\w\\u0900-\\u097f])(?=[\\w\\u0900-\\u097f])|(?<=[\\w\\u0900-\\u097f])(?![\\w\\u0900-\\u097f]))(?:keep|save|leave|deja|guarda|garde|conserve|tieni|mant[eé]n|behalte|rakh[\\w\\u0900-\\u097f]*)\\s+(?:the\\s+|my\\s+|los\\s+|las\\s+|les\\s+|gli\\s+|os\\s+|as\\s+|die\\s+)?(?:originals?|original files?|copies|copy|backups?|originales|originaux|originali|originais|originale)(?:(?<![\\w\\u0900-\\u097f])(?=[\\w\\u0900-\\u097f])|(?<=[\\w\\u0900-\\u097f])(?![\\w\\u0900-\\u097f]))")
    private val GONE = rx("(?U)(?:(?<![\\w\\u0900-\\u097f])(?=[\\w\\u0900-\\u097f])|(?<=[\\w\\u0900-\\u097f])(?![\\w\\u0900-\\u097f]))(?:taken out|take out|out|off|remov[\\w\\u0900-\\u097f]*|strip[\\w\\u0900-\\u097f]*|delet[\\w\\u0900-\\u097f]*|erase[\\w\\u0900-\\u097f]*|wipe[\\w\\u0900-\\u097f]*|gone|quita[\\w\\u0900-\\u097f]*|quitad[ao]|elimina[\\w\\u0900-\\u097f]*|borra[\\w\\u0900-\\u097f]*|enl[eè]v[\\w\\u0900-\\u097f]*|supprim[\\w\\u0900-\\u097f]*|retir[\\w\\u0900-\\u097f]*|togli[\\w\\u0900-\\u097f]*|rimuov[\\w\\u0900-\\u097f]*|cancella[\\w\\u0900-\\u097f]*|tira[\\w\\u0900-\\u097f]*|remov[\\w\\u0900-\\u097f]*|apag[\\w\\u0900-\\u097f]*|entfern[\\w\\u0900-\\u097f]*|l[oö]sch[\\w\\u0900-\\u097f]*|weg|hata[\\w\\u0900-\\u097f]*|nikal[\\w\\u0900-\\u097f]*)(?:(?<![\\w\\u0900-\\u097f])(?=[\\w\\u0900-\\u097f])|(?<=[\\w\\u0900-\\u097f])(?![\\w\\u0900-\\u097f]))|消|削除|取って|删|去掉|हटा")
    private val OPENW = rx("(?U)(?:(?<![\\w\\u0900-\\u097f])(?=[\\w\\u0900-\\u097f])|(?<=[\\w\\u0900-\\u097f])(?![\\w\\u0900-\\u097f]))(?:open|access|see|read|view|abrir|abra|ouvrir|aprire|abrir|öffnen|khol[\\w\\u0900-\\u097f]*)[\\w\\u0900-\\u097f]*\\s+(?:it\\s+|lo\\s+|la\\s+|le\\s+|es\\s+)?\$")
    private val WITHOUTW = Regex("without|sin|sans|senza|sem|ohne|bina")
    private val KEEPV = Regex("keep|leave|deja|laiss|lasci|deix|behalt|lass|rakh|garde|tieni|mant")
    /** a negation that forbids nothing: "deixa mais lento", "without losing quality", "keep only pages 3-5", "keep the originals" */
    private fun harmless(t: String, m: MatchResult): Boolean {
        if (MORE.find(t.substring(m.range.last + 1)) != null && LEAVEMAKE.matchesAt(m.value, 0)) return true
        if (ONLY.containsMatchIn(t) && KEEPV.matchesAt(m.value, 0)) return true
        if (ORIG.matchesAt(t, m.range.first)) return true
        if (OPENW.containsMatchIn(t.substring(maxOf(0, m.range.first - 40), m.range.first)) && WITHOUTW.matchesAt(m.value, 0)) return true   // 'open it without a password' is the lock request
        return LOSS.matchesAt(t, m.range.first)
    }
    /** how strongly the clause talks about planned steps (p) and about steps not in the plan (u); a word shared by k steps counts 1/k */
    private fun weigh(w: String, st: List<String>): Triple<Double, Double, String?> {
        val near = toks(w).toSet()
        val hits = words.mapValues { (_, W) -> near.filter { a -> W.any { b -> hit(a, b) } } }
        val k = mutableMapOf<String, Int>()
        for (As in hits.values) for (a in As) k[a] = (k[a] ?: 0) + 1
        var p = 0.0; var u = 0.0; var ux: String? = null
        fun topicHits(x: String) = topics.count { (_, ss, r) -> x in ss && r.containsMatchIn(w) }
        for (x in st) if (x !in hits) p = maxOf(p, topicHits(x).toDouble())
        for ((x, As) in hits) {
            val n = As.sumOf { 1.0 / k[it]!! }
            if (x in st) p = maxOf(p, n + topicHits(x)) else if (n > u) { u = n; ux = x }
        }
        return Triple(p, u, ux)
    }
    /** the negation's clause talks more about something the plan does not do. A tie counts as about the plan, so it asks. */
    private fun absent(t: String, m: MatchResult, st: List<String>): Boolean {
        var w = clause(t, m, BACK.containsMatchIn(m.value)); var wk: String? = null
        val fwd = clause(t, m, false)
        if (DEV.matchesAt(m.value, 0) || HINGLISH.matchesAt(m.value, 0)) {
            val a = (listOf(0) + CUT.findAll(t).map { it.range.last + 1 }).filter { it <= m.range.first }.max()
            val before = t.substring(a, m.range.first).split(' ').filter { it.isNotEmpty() }
            w = before.takeLast(3).joinToString(" ") + " " + fwd   // Hindi puts the thing just before the 'not'
            val fw = fwd.split(' ').filter { it.isNotEmpty() }
            wk = if (BINA.matchesAt(m.value, 0)) fw.take(2).joinToString(" ") else before.takeLast(1).joinToString(" ") + " " + fw.take(1).joinToString(" ")
        } else if (isAscii(m.value) && toks(fwd).isNotEmpty()) w = fwd   // 'keep the light': what follows is what it is about
        if (wk == null && CJ.matchesAt(m.value, 0)) wk = t.substring(maxOf(0, m.range.first - 4), m.range.first)   // Japanese and Chinese: the thing is just before the 'not'
        if (wk == null) wk = if (isAscii(m.value)) fwd.split(' ').filter { it.isNotEmpty() }.take(3).joinToString(" ") else w
        if (twoTypes(t) && ftTypes?.containsMatchIn(w) == true) return true
        val (p, u, ux) = weigh(w, st)
        val ks = kinds.filter { it.third.containsMatchIn(wk) }
        if (ks.isNotEmpty() && (p < 0.25 || CONTRAST.matchesAt(m.value, 0)) && ks.all { (_, ss, _) -> st.none { it in ss } } && topics.none { (_, ss, r) -> r.containsMatchIn(w) && st.any { it in ss } }) return true
        if (topics.any { (_, ss, _) -> ux in ss && st.any { it in ss } }) return false
        return u >= 1 && p <= 0.5
    }
    private fun twoTypes(t: String): Boolean = (ftTypes?.findAll(t)?.map { norm(it.value) }?.toSet()?.size ?: 0) >= 2

    /** The planned steps the words forbid. The question page's first choice is the plan without them. */
    fun blocked(text: String, steps: List<String>): List<String> {
        ready()
        val t = text.lowercase().trim().split(Regex("\\s+")).joinToString(" ")
        val st = steps.filter { it.isNotEmpty() && it != "none" }
        val out = mutableListOf<String>()
        if (keepType(t, st)) st.filter { it in FTSTEPS }.forEach { out += it }
        val hits = mutableListOf<Triple<MatchResult, Boolean?, String?>>()
        same?.let { s -> s.findAll(t).filter { !LIKE.matchesAt(t, it.range.first) }.forEach { hits += Triple(it, null, null) } }
        for ((name, ex) in extra) ex.findAll(t).filter { !GONE.containsMatchIn(clause(t, it, true)) }.forEach { hits += Triple(it, null, name) }
        val mine = st.flatMap { own[it] ?: emptySet() }
        NEG.findAll(t).filter { m -> val k = key(t, m); !harmless(t, m) && !absent(t, m, st) && mine.none { k.startsWith(it) } }.forEach { hits += Triple(it, BACK.containsMatchIn(it.value), null) }
        val two = twoTypes(t)
        for ((m, back, only) in hits) {
            val w = clause(t, m, back ?: true)
            for ((n, ss, rx) in topics) if (!(n == "format" && two) && (only == null || n == only) && rx.containsMatchIn(w)) st.filter { it in ss && it !in out }.forEach { out += it }
            if (back == null) continue
            val near = toks(w).toSet()
            for (x in st) if (!(x in FTSTEPS && two) && x !in out && near.any { a -> (words[x] ?: emptySet()).any { b -> hit(a, b) } }) out += x
        }
        return out
    }

    /** true = do not act, ask one question instead. */
    fun shouldAsk(text: String, steps: List<String>): Boolean {
        ready()
        val t = text.lowercase().trim().split(Regex("\\s+")).joinToString(" ")
        val st = steps.filter { it.isNotEmpty() && it != "none" }
        if (st.isEmpty()) return false
        if (keepSame(t, st) != null) return true
        val ms = NEG.findAll(t).filter { !harmless(t, it) && !absent(t, it, st) }.toList()
        if (ms.isEmpty()) return false
        val mine = st.flatMap { own[it] ?: emptySet() }
        return !ms.all { m -> val k = key(t, m); mine.any { k.startsWith(it) } }
    }
}

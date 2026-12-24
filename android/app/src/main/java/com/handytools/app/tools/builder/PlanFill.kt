package com.handytools.app.tools.builder

/**
 * What a plan still owes the sentence it came from (24 Dec). The settings that were said go in, whatever language they were said in; a part that isn't in
 * the plan is offered as one step to add when a step does it; and a request the rules couldn't read gets the step
 * whose own examples come closest. Causes, not sentences: nothing here knows a particular request. Pure, tested.
 */
object PlanFill {
    /** What people say for each step: compared with a request the way [NearTools] does for tools. */
    val said: Map<Block, List<String>> = mapOf(
        Block.READ_TEXT to listOf("get the text out of a photo", "read the words in a picture", "type up a handwritten page", "copy the text from a screenshot"),
        Block.PULL_RECEIPT to listOf("what did I buy on this receipt", "find the total on a receipt"), Block.EXPENSE_ROW to listOf("receipt as one row in a sheet", "log this expense"), Block.ADD_TO_LIST to listOf("add it to my list", "keep a running list"),
        Block.SUMMARIZE to listOf("sum it up", "make bullet points", "give me the main points", "short version of a long text"), Block.ACTION_ITEMS to listOf("to do list from a photo", "shopping list from a photo", "checklist from this text", "who has to do what", "tasks from my notes"),
        Block.SHRINK to listOf("make the photo smaller", "photo under a size limit"), Block.VIDEO_SHRINK to listOf("make the video smaller"), Block.PDF_SHRINK to listOf("make the pdf smaller"),
        Block.STRIP_LOCATION to listOf("take out where and when the photo was taken", "remove the location", "remove the place and date from a photo", "forget where it was taken"), Block.CONVERT to listOf("save the photo as jpg", "change the photo format"),
        Block.HIDE_SENSITIVE to listOf("hide faces", "cover the names and numbers", "blur a number plate", "hide what's private"), Block.EMOJI_FACES to listOf("put an emoji over a face"), Block.CUTOUT to listOf("cut out the person", "remove the background", "see-through background"),
        Block.STICKER to listOf("make a sticker"), Block.ENHANCE to listOf("make the photo brighter", "make a dull photo better", "sharpen a photo"), Block.PASSPORT_PHOTO to listOf("passport photo", "id photo"), Block.RESIZE_PHOTO to listOf("exact size in pixels", "make the photo square"),
        Block.WATERMARK to listOf("write words across a photo", "put a watermark on it", "stamp draft across a photo"), Block.STAMP to listOf("put the date on a photo", "date stamp on a picture", "sign a photo", "add my signature"), Block.MEME to listOf("make a meme", "big words on a photo"),
        Block.ART_FILTER to listOf("turn a photo into a drawing", "black and white photo", "make it look like a cartoon"), Block.PHOTO_PDF to listOf("turn a photo into a pdf"), Block.TEXT_PDF to listOf("save the text as a pdf", "turn text into a pdf"),
        Block.PDF_LOCK to listOf("lock the pdf with a password"), Block.PDF_TEXT to listOf("get the text out of a pdf"), Block.TRANSLATE to listOf("translate it"), Block.READ_ALOUD to listOf("read it out loud", "turn text into audio"),
        Block.REWRITE to listOf("make it sound friendlier", "rewrite it more formal"), Block.SCAM_CHECK to listOf("is this a scam", "is this message safe", "is it fake"), Block.CALENDAR_EVENT to listOf("put it in my calendar"), Block.BUSINESS_CARD to listOf("make a contact from a card"),
        Block.MAKE_TABLE to listOf("turn it into a spreadsheet", "table from a photo"), Block.PULL_DETAILS to listOf("find the phone numbers and emails"), Block.IDENTIFY to listOf("what plant is this", "what is this thing"), Block.READ_CODE to listOf("what does this qr code say"), Block.MAKE_QR to listOf("make a qr code"),
        Block.SPEECH_TEXT to listOf("write out what is said in a recording", "voice memo to text"), Block.VOICE_CHANGE to listOf("make my voice funny", "change a voice"), Block.VIDEO_MUTE to listOf("remove the sound from a video"), Block.VIDEO_AUDIO to listOf("keep only the sound of a video"),
        Block.VIDEO_TRIM to listOf("keep the first seconds of a video"), Block.VIDEO_CAPTIONS to listOf("add subtitles to a video"), Block.VIDEO_GIF to listOf("make a gif from a video"), Block.VIDEO_STILL to listOf("take a photo out of a video"), Block.VIDEO_ROTATE to listOf("turn a sideways video"),
        Block.VIDEO_VERTICAL to listOf("make the video tall"), Block.VIDEO_SPEED to listOf("slow the video down", "make the video faster"), Block.VIDEO_LOOP to listOf("play the video backwards"), Block.PRICE_COMPARE to listOf("which one is cheaper"), Block.CLEAN_LINKS to listOf("take the tracking off a link"),
        Block.CLEAN_TEXT to listOf("tidy up the text"), Block.PAGE_TEXT to listOf("read a web page"), Block.DESCRIBE to listOf("describe the photo"), Block.WIFI_QR to listOf("code for my wifi"), Block.RETURN_BY to listOf("remind me before the return date"))

    private val lines by lazy { said.flatMap { (b, l) -> l.map { b to NearTools.words(it).toSet() } } }
    private val weight: Map<String, Double> by lazy { val m = HashMap<String, HashSet<Block>>(); lines.forEach { (b, w) -> w.forEach { m.getOrPut(it) { HashSet() } += b } }; m.mapValues { 0.35 + Math.log(1.0 + said.size.toDouble() / it.value.size) } }
    /** Steps by how close one of their examples comes to [text]. */
    private val nouns: Set<String> by lazy { NearTools.words("photo picture video clip recording audio voice memo pdf page file text message email letter document note phone").toSet() }
    /** @param acts only by what should happen, not by the thing it happens to: "crop this pdf" isn't close to "read this pdf". */
    fun ranked(text: String, acts: Boolean = false): List<Pair<Block, Double>> {
        val q = NearTools.words(text).toSet().let { if (acts) it - nouns else it }; if (q.isEmpty()) return emptyList()
        fun w(x: String) = weight[x] ?: 1.8
        val own = Math.sqrt(q.sumOf { w(it) * w(it) }); val best = HashMap<Block, Double>()
        for ((b, l0) in lines) { val l = if (acts) l0 - nouns else l0; val hit = l.filter { it in q }; if (hit.isEmpty()) continue; val s = hit.sumOf { w(it) * w(it) } / (own * Math.sqrt(l.sumOf { w(it) * w(it) })); best[b] = maxOf(best[b] ?: 0.0, s) }
        return best.entries.sortedByDescending { it.value }.map { it.key to it.value }
    }

    private const val PLAIN = """take|turn|put|add|make|get|give|from|into|onto|twice|half|double|times?|more|less|no|not|x|up|down|out|that|which|then|than|just|only|so|is|be|should|spoken|fast|faster|save|file|files|e-?mail\w*|send\w*|share\w*|whats ?app|message|friend|mum|mom|dad|boss|work|phone|please|tool|quickly|quick|easy|nice|new|old|big|small\w*|long|mb|kb|gb|seconds?|minutes?|one|two|three|first|last|page|pages|english|spanish|french|german|italian|portuguese|hindi|japanese|chinese|arabic|russian|korean|dutch|polish|turkish"""
    /** Words that say something and that nothing in the plan answers to: with any of them left, it's asked whether this was meant. */
    fun unexplained(plain: String, c: Chain, aside: List<String>): List<String> {
        val own = c.steps.map { it.block }.toSet(); val said = lines.filter { it.first in own }.flatMap { it.second }.toSet(); val apart = aside.joinToString(" ").lowercase()
        return Regex("""\p{L}[\p{L}\p{M}'-]*""").findAll(plain.lowercase()).map { it.value }.distinct().filter { w ->
            val stem = NearTools.words(w); stem.isNotEmpty() && w !in apart && !Regex(PLAIN).matches(w) && stem.none { it in nouns || it in said } && own.none { b -> PlanProof.evidence(b)?.let { Regex(it).containsMatchIn(" $w ") } == true } && PlanProof.given(w) == null }.toList()
    }

    /** How much of what should happen in [text] one example of [b] has: the rest would be a part nobody answered. */
    private fun covered(text: String, b: Block): Double {
        val q = NearTools.words(text).toSet() - nouns; fun w(x: String) = (weight[x] ?: 3.5).let { it * it }
        return if (q.isEmpty()) 0.0 else lines.filter { it.first == b }.maxOf { (_, l) -> q.filter { it in l }.sumOf { w(it) } } / q.sumOf { w(it) }
    }

    // ------------------------------------------------------------------ what was said about a step

    private const val UNIT_S = """(?:seconds?|secs?|sec|s\b|segundos?|secondes?|sekunden?|secondi|秒|सेकंड|सेकेंड)"""
    private const val UNIT_M = """(?:minutes?|mins?|min\b|minutos?|minuten?|minuti|分|मिनट)"""
    /** Figures as 0 to 9 whatever the script ("५", "５"), and the numbers people write out before a size. */
    internal fun digits(raw: String): String {
        val t = raw.map { ch -> if (ch.isDigit() && ch !in '0'..'9') ('0' + Character.digit(ch, 10)) else ch }.joinToString("")
        return written.replace(t) { m -> val w = m.groupValues[1].lowercase(); "${figures[w]} ${m.groupValues[2]}" }
    }
    internal val figures: Map<String, String> by lazy { val m = LinkedHashMap<String, String>()
        fun put(n: String, w: String) = w.split(" ").forEach { m[it] = n }
        put("0.5", "half medio media demi halbes halben halbe mezzo mezza meio meia आधा आधे 半"); put("1", "one un uno una une ein eine einem um uma एक 一"); put("2", "two dos deux zwei due dois duas दो 二 两"); put("3", "three tres trois drei tre três तीन 三"); put("4", "four cuatro quatre vier quattro quatro चार 四")
        put("5", "five cinco cinq fünf fuenf cinque पांच पाँच 五"); put("6", "six seis sechs sei छह छः 六"); put("7", "seven siete sept sieben sette sete सात 七"); put("8", "eight ocho huit acht otto oito आठ 八"); put("9", "nine nueve neuf neun nove नौ 九"); put("10", "ten diez dix zehn dieci dez दस 十")
        put("12", "twelve doce douze zwölf dodici बारह"); put("15", "fifteen quince quinze fünfzehn quindici पंद्रह"); put("20", "twenty veinte vingt zwanzig venti vinte बीस 二十"); put("25", "veinticinco fünfundzwanzig venticinque पच्चीस"); put("30", "thirty treinta trente dreißig trenta trinta तीस"); put("50", "fifty cincuenta cinquante fünfzig cinquanta cinquenta पचास 五十")
        put("100", "hundred cien cent hundert cento cem सौ 百"); put("200", "doscientos zweihundert duecento duzentos"); put("500", "quinientos fünfhundert cinquecento quinhentos"); m }
    private const val KB = """kilobytes?|kilo-?octets?|kilobyte|kilos?|kbs?|kio|ko|केबी|किलोबाइट|キロバイト|キロ|千字节"""
    private const val MB = """megabytes?|m[eé]ga-?octets?|m[eé]gas?|megs?|mbs?|mio|mo|एमबी|एम बी|मेगाबाइट|मेगा|メガバイト|メガ|兆字节|兆"""
    private const val GB = """gigabytes?|giga-?octets?|gigas?|gigs?|gbs?|go|जीबी|गीगाबाइट|ギガバイト|ギガ|吉字节"""
    private val written by lazy { Regex("""(?<![\p{L}\p{M}])(${figures.keys.sortedByDescending { it.length }.joinToString("|")})(?: (?:an?|un|una))? ?($KB|$MB|$GB)(?![\p{L}\p{M}])""", RegexOption.IGNORE_CASE) }
    private val sized = Regex("""(\d+(?:[.,]\d+)?) ?-?(?:($KB)|($MB)|($GB))(?![a-zà-ÿ])""")
    /** The sizes said, in megabytes, in any of the app's nine languages. */
    internal fun sizes(raw: String): List<Double> = sized.findAll(digits(raw).lowercase()).mapNotNull { m -> m.groupValues[1].replace(',', '.').toDoubleOrNull()?.let { if (m.groupValues[2].isNotEmpty()) it / 1000 else if (m.groupValues[4].isNotEmpty()) it * 1000 else it } }.toList()
    private fun lengths(raw: String): List<Int> = Regex("""(\d+)[ -]?(?:(?:first|last|primer[oa]s|[uú]ltim[oa]s|premi[eè]res|derni[eè]res|ersten|letzten|primi|ultimi|primeiros) )?(?:($UNIT_S)|($UNIT_M))""").findAll(raw.lowercase()).map { m -> m.groupValues[1].toInt() * if (m.groupValues[3].isNotEmpty()) 60 else 1 }.toList()

    private const val LEAVE = """(?:leave|keep|not|don't|do not|except|without (?:hiding|covering|touching)|but not|apart from|only show|still (?:see|read))"""
    private const val FACES = """(?:faces?|people|person)"""
    private const val WRITING = """(?:text|words?|writing|names?|numbers?|address(?:es)?|plates?|letters?|signs?)"""

    /** The settings the sentence gives, put on the steps they belong to. One size or one length in the sentence is that step's, whatever rule made the step. */
    fun settings(ask: String, c: Chain): Chain {
        val s = PlannerWords.tidy(PlanReader.english(ask)); val size = sizes(ask).minOrNull()          // "my 40 mb video to 10": what it becomes is the smaller one
        val secs = lengths(ask).distinct().singleOrNull()
        val shrinks = c.steps.count { it.block in SHRINKS }
        fun put(st: Step, vararg kv: Pair<String, String>) = st.copy(settings = st.settings + kv)
        val steps = c.steps.map { st -> when (st.block) {
            in SHRINKS -> if (size != null && shrinks == 1 && size > 0) put(st, "mb" to number(size)) else st
            Block.VIDEO_TRIM -> if (secs != null && secs > 0) put(st, "secs" to "$secs") else st
            // "Traducila in tedesco" came out as English: the language is read in the person's own words too.
            Block.TRANSLATE -> if (PlanReader.language(s) == null || c.steps.any { it.block == Block.SPEECH_TEXT }) tongues(ask).into?.let { put(st, "to" to it) } ?: st else st
            Block.HIDE_SENSITIVE -> {
                val faces = Regex("""\b$LEAVE (?:\w+ ){0,3}?$FACES\b|\b$FACES (?:\w+ ){0,2}?(?:alone|visible|as (?:they are|it is))\b"""); val words = Regex("""\b$LEAVE (?:\w+ ){0,3}?$WRITING\b|\b$WRITING (?:\w+ ){0,2}?(?:alone|visible|readable|as (?:they are|it is))\b""")
                val f = faces.containsMatchIn(s); val w = words.containsMatchIn(s)
                if (f && !w) put(st, "what" to "words") else if (w && !f) put(st, "what" to "faces") else st }
            Block.WATERMARK -> words(ask)?.let { put(st, "text" to it) }.let { x -> (x ?: st).let { y -> if (Regex("""\bdates?\b|\btoday""").containsMatchIn(s)) y else put(y, "date" to "no") } }
            // The date by itself, when nothing is signed.
            Block.STAMP -> if (Regex("""\bdates?\b|\btoday""").containsMatchIn(s) && !Regex("""\b(?:sign\w*|initial\w*|name)\b""").containsMatchIn(s)) put(st, "marks" to StampPlan.text(listOf(StampPlan.home(StampPlan.DATE)))) else st
            else -> st
        } }
        // Rows of expenses are made of receipts; anything else read goes on the list as it is.
        val money = Regex("""\b(?:receipts?|expens\w*|bills?|invoices?|spen[dt]\w*|budget|costs?|paid|purchases?)\b""").containsMatchIn(s)
        val out = c.copy(steps = if (money) steps else steps.filter { it.block != Block.EXPENSE_ROW }.map { if (it.block == Block.ADD_TO_LIST) put(it, "list" to "My list") else it })
        return if (out.problem() == null) out else c.copy(steps = steps)
    }
    private val SOUND = setOf(Block.VIDEO_MUTE, Block.VIDEO_AUDIO)
    private val SHRINKS = setOf(Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK)
    private fun number(d: Double) = if (d == Math.floor(d)) d.toLong().toString() else d.toString()

    /** The words to write on it: after "saying", in quotes, shouted in capitals ("DRAFT"), or between the order and where they go ("write draft across it"). */
    fun words(ask: String): String? = PlanComplete.saying(ask)
        ?: Regex("""(?<![\p{L}\d])(\p{Lu}{3,}(?: \p{Lu}{2,})*)(?![\p{L}\d])""").findAll(ask).map { it.groupValues[1] }.firstOrNull { it !in NAMES && ask != ask.uppercase() }
        ?: Regex("""(?i)\b(?:write|put|stamp|print) (?!(?:a|an|my|the|some|it|this)\b)((?:\S+ ?){1,4}?) ?\b(?:across|over|on|onto)\b""").find(ask)?.groupValues?.get(1)?.trim()?.takeIf { !Regex("(?i)watermark|text|words|name|date|signature").containsMatchIn(it) }?.replaceFirstChar { it.uppercase() }
    private val NAMES = setOf("PDF", "JPG", "JPEG", "PNG", "HEIC", "GIF", "WEBP", "CSV", "MP3", "MP4", "GPS", "USA", "WIFI", "TIKTOK", "KB", "MB")

    // ------------------------------------------------------------------ a part that isn't in the plan

    /** A step the plan could have as well: what it says on its button and the plan with it in. */
    /** [part]: what it was left out as, no longer missing once the step is in. */
    class More(val step: Step, val chain: Chain, val part: String? = null)

    /** For the parts left out ([not]) and the language it should be in: the step that does it, in the first place where it fits. At most two. */
    fun more(ask: String, c: Chain, not: List<String>): List<More> {
        val s = PlannerWords.tidy(PlanReader.english(ask)); val have = c.steps.map { it.block }.toSet(); val out = ArrayList<Step>(); val of = HashMap<Block, String>()
        tongue(ask)?.let { code -> if (Block.TRANSLATE !in have) { out += Step(Block.TRANSLATE, mapOf("to" to code)); val l = TextTidy.languageName(code).lowercase(); not.firstOrNull { l in PlannerWords.tidy(PlanReader.english(it)).lowercase() }?.let { of[Block.TRANSLATE] = it } } }
        // Only for the person's own words quoted back: what is named instead ("an MP3 file") is something no step does.
        for (p in not.filter { it.startsWith("“") }.map { it.trim('“', '”') }) {
            val part = PlannerWords.tidy(PlanReader.english(p)); val near = ranked(part).filter { it.second >= 0.5 }.ifEmpty {
                // A part cut short ("take where") says too little, so the whole request is asked for the steps it doesn't have yet.
                if (part.trim().split(" ").size <= 3) ranked(s).filter { (b, x) -> x >= 0.35 && b !in have }.take(1) else emptyList() }
            near.firstOrNull { (b, _) -> b !in have && out.none { it.block == b } && !(b in SHRINKS && have.any { it in SHRINKS }) && !(b in SOUND && have.any { it in SOUND }) && PlanProof.supports(b, s) }?.let { (b, _) -> out += PlanComplete.filled(s, ask, Step(b)); of[b] = "“$p”" }
        }
        return out.mapNotNull { st -> put(c, st)?.let { More(st, settings(ask, it), of[st.block]) } }.take(2)
    }
    /** [st] in the last place where everything still fits and it starts and ends with something of the same worth. */
    fun put(c: Chain, st: Step): Chain? {
        for (i in c.steps.size downTo 0) { val n = c.copy(steps = c.steps.toMutableList().also { it.add(i, st) }); if (n.start == c.start && n.problem() == null) return n }
        return null
    }

    /** "in inglese", "auf Deutsch", "en français", "英語に": the language named, in any of the app's own. */
    fun tongue(ask: String): String? {
        val t = " " + ask.lowercase() + " "
        for ((code, _) in TextTidy.LANGUAGES) for (l in listOf("en", "es", "fr", "de", "it", "pt", "hi", "ja", "zh")) {
            val name = java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.forLanguageTag(l)).lowercase(); if (name.length < 2 || name == code) continue
            val p = Regex.escape(name)
            if (l in listOf("hi", "ja", "zh")) { if (Regex("""$p ?(?:に|へ|で|में)|(?:成|为|為|到) ?$p""").containsMatchIn(t)) return code }
            else if (Regex("""(?<!\p{L})(?:in|into|to|en|al|ins|auf|nach|em|para|para o|au|vers l'|in lingua) (?:the |el |l'|lo |o )?$p(?!\p{L})""").containsMatchIn(t) && !Regex("""(?:letter|page|menu|sign|book|text|message|article|website) in $p""").containsMatchIn(t)) return code
        }
        return null
    }

    /** The languages named, told apart by the words before each: what it's translated into, and what a recording is in. */
    class Tongues(val into: String?, val spoken: String?)
    fun tongues(ask: String): Tongues {
        val t = " " + ask.lowercase() + " "; val hits = ArrayList<Pair<Int, String>>()
        for ((code, _) in TextTidy.LANGUAGES) for (l in listOf("en", "es", "fr", "de", "it", "pt", "hi", "ja", "zh")) {
            val name = java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.forLanguageTag(l)).lowercase(); if (name.length < 2 || name == code) continue
            val p = Regex.escape(name)
            val rx = if (l == "hi") """$p ?(?:में|मे)""" else if (l == "ja") """$p ?(?:に|へ)""" else if (l == "zh") """(?:成|为|為|到) ?$p""" else """(?<!\p{L})(?:in|into|to|en|al|ins|auf|nach|em|para|au|in lingua) (?:the |el |l'|lo |o )?$p(?:e|en)?(?!\p{L})"""
            Regex(rx).findAll(t).forEach { hits += it.range.first to code }
        }
        if (hits.isEmpty()) return Tongues(null, null)
        val verb = Regex("""tradu|trad[uú]|[uü]berset|translat|अनुवाद|翻訳|翻译|訳"""); val thing = Regex("""grabaci|enregistr|aufnahme|registrazion|grava[cç]|recording|memo|v[ií]deo|[aá]udio|nota de voz|nota vocal|note vocal|sprachna|interview|entrevista|lecture""")
        fun last(r: Regex, to: Int) = r.findAll(t.substring(0, to)).lastOrNull()?.range?.first ?: -1
        val (spoken, into) = hits.sortedBy { it.first }.partition { (at, _) -> last(thing, at) > last(verb, at) && verb.containsMatchIn(t) }
        return Tongues(into.lastOrNull()?.second, spoken.lastOrNull()?.second)
    }

    // ------------------------------------------------------------------ when nothing could be read

    /** The one step whose examples come closest, on what was named. Null when none is close. */
    fun closest(ask: String): Chain? {
        val s = PlannerWords.tidy(PlanReader.english(ask)); val kind = when (PlanProof.given(s)) { "photo" -> Kind.IMAGE; "video" -> Kind.VIDEO; "audio" -> Kind.AUDIO; "pdf" -> Kind.PDF; else -> null }
        val b = (ranked(s, acts = true).filter { (b, x) -> x >= 0.6 && covered(s, b) >= 0.75 } + inTheirWords(ask)).firstOrNull { (b, _) -> kind == null || kind.feeds(b.takes) || b.takes == Kind.TEXT && kind in listOf(Kind.IMAGE, Kind.PDF, Kind.AUDIO) }?.first ?: return null
        if (b in PlanModel.losing && !PlanProof.supports(b, s)) return null
        val c = Chain(java.util.UUID.randomUUID().toString(), "", listOf(PlanComplete.filled(s, ask, Step(b)))).let { c -> if (kind != null) c.fitted(kind) else c }
        return settings(ask, c).takeIf { it.problem() == null }?.let { it.copy(name = ChainPlanner.autoName(it)) }
    }
    /** The same against the steps' names and lines as they stand in the app's own language: no list of words to keep. */
    private fun inTheirWords(ask: String): List<Pair<Block, Double>> {
        val q = pieces(ask); if (q.isEmpty() || com.handytools.app.I18n.lang == "en") return emptyList()
        return Block.values().map { b -> val own = pieces(com.handytools.app.I18n.t(b.title) + " " + com.handytools.app.I18n.t(b.blurb) + " " + Describe.say(Step(b, defaults(b)))); b to q.count { a -> own.any { o -> alike(a, o) } }.toDouble() / q.size }.filter { it.second >= 0.6 }.sortedByDescending { it.second }
    }
    private fun pieces(t: String): List<String> = if (t.any { it in '\u3040'..'\u30FF' || it in '\u4E00'..'\u9FFF' }) t.filter { it.isLetter() }.windowed(2).distinct() else Regex("""[\p{L}\p{M}]{3,}""").findAll(t.lowercase()).map { it.value }.distinct().toList()
    private fun alike(a: String, b: String): Boolean = a == b || a.length >= 5 && b.length >= 5 && (a.startsWith(b.take(5)) || a.contains(b) || b.contains(a))
}

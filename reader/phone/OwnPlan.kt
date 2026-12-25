package com.handytools.app.tools.builder

/**
 * What Tenzy's own reader proposes, made into a plan by the app's own planner, and weighed against the rules. The reader names the steps; each step and its
 * values are built from plain English the planner knows (say.txt), so every check of the planner still has the last word. The same as the iPhone's OwnPlan.swift.
 */
class OwnPlan(private val reader: OwnReader, say: List<String>) {
    private val say = say.filter { !it.startsWith("#") && '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t') }
    /** [sure]: go straight to the plan page. Otherwise [other] is the second choice for one short question. */
    class Settled(val steps: List<String>, val chain: Chain?, val sure: Boolean, val other: List<String>? = null, val otherChain: Chain? = null) {
        /** Part of it Tenzy can't do: the plan says so. */ val partly get() = "none" in steps && steps.size > 1
    }

    private fun told(step: String, v: Map<String, String>) = Regex("""\[([^\]]*)]""").replace(say.getValue(step)) { m ->
        m.groupValues[1].split('|').firstOrNull { alt -> SLOT.findAll(alt).all { it.groupValues[1] in v } }?.let { alt -> SLOT.replace(alt) { v.getValue(it.groupValues[1]) } }.orEmpty() }

    /** The steps as a real chain, or null when the planner has no such steps, or they can't hand each other what they need. */
    fun chain(words: String, steps: List<String>, said: List<Pair<String, String>>): Chain? {
        val left = said.toMutableList(); val out = ArrayList<Step>(); var kind: Kind? = null; var finish: Finish? = null
        val given = ArrayList<Pair<Int, Map<String, String>>>()
        for (s in steps) {
            if (s == "none") continue
            if (s.startsWith(">")) { finish = Finish(if (s == ">email") "mail" else s.drop(1), left.firstOrNull { it.first == "who" && '@' in it.second }?.second.orEmpty().takeIf { s == ">email" }.orEmpty()); continue }
            val block = Block.entries.firstOrNull { it.id == s } ?: return null; val line = say[s] ?: return null
            // The first value of each sort goes to the first step that takes one.
            val v = HashMap<String, String>(); for (m in SLOT.findAll(line)) { val k = m.groupValues[1]; if (k in v) continue; val i = if (k == "lang") into(words, left) else left.indexOfFirst { it.first == k }; if (i >= 0) v[k] = left.removeAt(i).second.trim('"', '“', '”', '「', '」', '«', '»') }
            val first = fetch(kind, block.takes)
            // Sound that was taken out can't be listened to afterwards.
            if (Block.VIDEO_AUDIO in first && out.any { it.block == Block.VIDEO_MUTE }) return null
            for (f in first) { out += Step(f, defaults(f)); kind = f.gives }
            if (kind != null && !kind.feeds(block.takes)) return null
            given += out.size to (settings(block, v, words) ?: return null)
            out += Step(block, defaults(block)); kind = block.gives
        }
        if (out.isEmpty()) return null
        // Ways of doing it (which voice, which drawing, how polite) come from the words as before; values the reader pointed at go on top.
        val filled = PlanFill.settings(PlanSpeed.plain(PlanNumbers.digits(words)), Chain(java.util.UUID.randomUUID().toString(), "", out, finish)); if (filled.steps.size != out.size) return null
        val c = filled.copy(steps = filled.steps.mapIndexed { i, s -> given.firstOrNull { it.first == i }?.let { s.copy(settings = s.settings + it.second) } ?: s }); return if (c.problem() != null) null else c.copy(name = ChainPlanner.named(c))
    }
    /** The language it should become, not the one it's in: the one that stands after "to", "into", "in" or before に. */
    private fun into(words: String, left: List<Pair<String, String>>): Int { val l = left.indices.filter { left[it].first == "lang" }; if (l.size < 2) return l.firstOrNull() ?: -1
        return l.lastOrNull { i -> val at = words.indexOf(left[i].second); at >= 0 && (Regex("(?i)(?:\\b(?:to|into|in|al|en|ins|auf|para|pra|em)(?: an?| the)?|成|用)\\s*$").containsMatchIn(words.substring(0, at)) || Regex("^\\s*(?:に|में|mein)").containsMatchIn(words.substring(at + left[i].second.length))) } ?: l.last() }
    /** The values as the steps keep them. Only what was said: the rest stays as it was. Null when what was said can't be done (a language or a file type there isn't): never something else instead. */
    private fun settings(b: Block, v: Map<String, String>, words: String): Map<String, String>? {
        val o = HashMap<String, String>(); val low = words.lowercase()
        fun number(x: String) = Regex("\\d+(?:[.,]\\d+)?").find(PlanNumbers.digits(x))?.value?.replace(',', '.')?.toDoubleOrNull() ?: PARTS.firstOrNull { it.first.containsMatchIn(x) }?.second ?: ONE.takeIf { it.containsMatchIn(x) }?.let { 1.0 }
        fun plain(d: Double) = if (d == Math.floor(d)) d.toLong().toString() else d.toString()
        v["size"]?.let { x -> number(x)?.let { n -> if (n > 0) o["mb"] = plain(if (Regex("(?i)k(?:b|o|ilo)?\\b|केबी|キロ|千字").containsMatchIn(x)) n / 1000 else n) } }
        v["sec"]?.let { x -> number(x)?.let { n -> val s = n * if (Regex("(?i)min|分|मिनट").containsMatchIn(x)) 60 else 1; if (s >= 1) o["secs"] = s.toLong().toString() } }
        if (b == Block.VIDEO_TRIM) o["side"] = if (Regex("(?i)\\b(?:last|letzten?|[uú]ltim[oa]s?|derni[eè]re?s?|ultimi|aakhri)\\b|आखिर|最後|最后").containsMatchIn(low)) "last" else "first"
        v["lang"]?.let { x -> val y = x.lowercase().replace("\u093c", ""); o["to"] = PlanFill.tongue("to $x") ?: PlanFill.tongues("translate to $x").into ?: TONGUES.firstOrNull { it.first in y }?.second ?: return null }
        v["n"]?.let { x -> number(x)?.let { o[if (b == Block.PDF_PAGES) "pages" else "sentences"] = plain(it) } }
        v["pg"]?.let { x -> val d = PlanNumbers.digits(x); val n = Regex("\\d+").findAll(d).map { it.value }.toList(); if (n.size == 2 && Regex("(?i)\\d\\s*(?:-|–|〜|~|to|through|bis|a|à|al?|até a?|से|se|から|到|至)\\s*(?:la |der )?\\d").containsMatchIn(d)) o["pages"] = n.joinToString("-") else if (n.isNotEmpty()) o["pages"] = n.joinToString(", ") }
        v["dim"]?.let { x -> val n = Regex("\\d+").findAll(x).map { it.value }.toList(); if (n.size == 2 && !Regex("(?i)mm|inch|毫米").containsMatchIn(x)) o["size"] = n.joinToString("x") }
        v["f"]?.let { x -> val l = x.lowercase(); o["format"] = if ("png" in l) "PNG" else if (Regex("jpe?g|जेपीजी").containsMatchIn(l)) "JPG" else return null }
        v["pw"]?.let { o["password"] = it }
        v["w"]?.let { if (b == Block.MEME) o["top"] = it else if (b == Block.WATERMARK) o["text"] = it }
        v["plat"]?.let { x -> val p = x.lowercase(); com.handytools.app.tools.postit.PostIt.platforms.let { l -> l.firstOrNull { it.id == p || it.name.lowercase() == p } ?: l.firstOrNull { q -> PLACES.firstOrNull { it.first.containsMatchIn(p) }?.second == q.id } }?.let { o["platform"] = it.id } }
        v["spd"]?.let { x -> number(x)?.let { n -> if (n > 0) TextTidy.speedSetting(if (n > 1 && SLOW.containsMatchIn(low) && !FAST.containsMatchIn(low)) 1 / n else n)?.let { o["speed"] = it } } }
        // The way of doing it, by the words for it in the nine languages.
        val ways = WAYS[b]; if (ways != null) ways.firstOrNull { it.second.containsMatchIn(low) }?.let { val k = when (b) { Block.VOICE_CHANGE -> "voice"; Block.VIDEO_SPEED -> "speed"; else -> "style" }; if (k !in o) o[k] = it.first }
        return o
    }
    /** What has to be read or listened to first, so that a step gets what it works with. */
    private fun fetch(have: Kind?, need: Kind): List<Block> = when {
        have == null || have.feeds(need) -> emptyList()
        need == Kind.TEXT -> when (have) { Kind.IMAGE, Kind.PHOTO_FILE -> listOf(Block.READ_TEXT); Kind.PDF -> listOf(Block.PDF_TEXT); Kind.AUDIO -> listOf(Block.SPEECH_TEXT); Kind.VIDEO -> listOf(Block.VIDEO_AUDIO, Block.SPEECH_TEXT); else -> emptyList() }
        need == Kind.AUDIO && have == Kind.VIDEO -> listOf(Block.VIDEO_AUDIO)
        else -> emptyList()
    }
    /** What the steps begin from, when the words or the thing in hand say so and the first step works with text. */
    private fun first(start: String, steps: List<String>): List<String> { val b = Block.entries.firstOrNull { it.id == steps.firstOrNull { s -> !s.startsWith(">") } } ?: return steps
        if (b.takes != Kind.TEXT) return if (b.takes == Kind.AUDIO && start == "video") listOf("videoAudio") + steps else steps
        return when (start) { "photo", "photos" -> listOf("readText"); "pdf" -> listOf("pdfText"); "audio" -> listOf("speechText"); "video" -> listOf("videoAudio", "speechText"); "link" -> listOf("pageText"); else -> emptyList() } + steps }

    private fun core(s: List<String>) = s.filter { it !in FETCH }.ifEmpty { s.takeLast(1) }.toSet()
    /** [rules]: what the rules make of it, best first; [rulesSure]: they'd go straight ahead themselves. */
    fun settle(words: String, rules: List<List<String>>, rulesSure: Boolean, kind: String? = null, count: String = "1", shows: List<String> = emptyList()): Settled {
        val h = reader.read(words.lowercase(java.util.Locale.ROOT).takeIf { it.length == words.length } ?: words, kind, count, shows); val no = h.mustNot.toSet(); val a = h.steps.first(); val p = h.chance
        val said = h.values.map { (k, s, e) -> k to words.substring(s, e) }
        val asks = rules.firstOrNull() == listOf("?"); val ru = rules.filter { it != listOf("?") }; val b = ru.firstOrNull()
        val speaks = against(words, a); val ok = fits(a) && !speaks
        fun chain(s: List<String>) = chain(words, first(h.start, s), said)
        /** Straight ahead only with a plan in hand, or a tool of Tenzy's own that does it. */
        fun ahead(): Settled { val c = chain(a); val tool = a.any { it.startsWith("@") } || a == NONE; return Settled(a, c, c != null || tool, if (c == null && !tool) b else null, if (c == null && !tool && b != null) chain(b) else null) }
        if (b != null && core(a) == core(b)) return if (ok || fits(a) && p > .97) ahead() else Settled(a, chain(a), false, h.steps.getOrNull(1), h.steps.getOrNull(1)?.let(::chain))
        val need = if (b != null && rulesSure && !asks && b != NONE && b.none { it in no }) LIMIT_RULES_SURE else LIMIT
        if (ok && p >= need) return ahead()
        val second = if (b != null && b != NONE && (rulesSure || p < LOW) && b.none { it in no }) b else h.steps.drop(1).firstOrNull { fits(it) } ?: b
        return Settled(a, chain(a), false, second, second?.let(::chain))
    }
    /**
     * The reader's narrow role (next update): only when today's rules won't act (no plan, their own question,
     * or the safety rule asks), the reader's plan becomes the highlighted first choice on the question page,
     * unless the safety rule has any doubt about it (then the page stays neutral); null means show the page as before.
     * sure = true only when the words are quiet (SafetyGate.quiet) and the reader is at least ACT sure: then it may go ahead.
     */
    /** The learned check on the sentence alone (no file marks, as it was trained): does it limit or forbid something? */
    fun limits(words: String): Boolean = reader.read(words.lowercase(java.util.Locale.ROOT).takeIf { it.length == words.length } ?: words).limits >= reader.limitsAt
    /** What the learned check says is limited, when it fires and it touches the plan (a limited step or one sharing its topic); else empty. */
    fun limitedIn(words: String, steps: List<String>): List<String> {
        val h = reader.read(words.lowercase(java.util.Locale.ROOT).takeIf { it.length == words.length } ?: words)
        if (h.limits < reader.limitsAt || SafetyGate.mainOnly(words, steps)) return emptyList()
        // the reader can't name what is limited: the topics the sentence mentions name it instead; with none, the whole plan counts as touched
        if (h.limited.isEmpty()) { val tp = SafetyGate.topicSteps(words); return if (tp.isEmpty()) steps else steps.filter { it in tp } }
        val hot = SafetyGate.siblings(h.limited); return steps.filter { it in hot }
    }
    /** The gate for the next update: ask when the word lists fire, or the learned check fires about a step in the plan. */
    fun ask(words: String, steps: List<String>): Boolean = SafetyGate.shouldAsk(words, steps) || limitedIn(words, steps).isNotEmpty()
    /** For the question page: the steps to leave out in the highlighted first choice (word lists and learned check together). */
    fun leaveOut(words: String, steps: List<String>): List<String> = (SafetyGate.blocked(words, steps) + limitedIn(words, steps)).distinct()
    fun firstChoice(words: String, rules: List<List<String>>, kind: String? = null, count: String = "1", shows: List<String> = emptyList()): Settled? {
        val b = rules.firstOrNull()
        if (b != null && b != listOf("?") && b != NONE && !ask(words, b)) return null
        val h = reader.read(words.lowercase(java.util.Locale.ROOT).takeIf { it.length == words.length } ?: words, kind, count, shows)
        val a = h.steps.first().filter { it != "none" }
        if (a.isEmpty() || ask(words, a) || SafetyGate.touches(words, a) || h.limits >= reader.limitsAt) return null   // any doubt (word lists, or the learned check firing at all): the neutral page, nothing highlighted   // any doubt about the reader's plan: the neutral page, nothing highlighted
        val said = h.values.map { (k, s, e) -> k to words.substring(s, e) }
        val c = chain(words, first(h.start, a), said)
        // It may go ahead by itself only when the words give the safety rule nothing to weigh and it is sure; else it is only the highlighted choice.
        return Settled(a, c, c != null && SafetyGate.quiet(words, a) && h.chance >= ACT)
    }
    /** Each step can work with what the one before it hands on. */
    private fun fits(steps: List<String>): Boolean { var k: String? = null
        for (x in steps) { if (x.startsWith(">") || x == "none") continue; val t = reader.takes[x]; val have = k
            if (have != null && t != null && t != have && t != "none" && !(t in TEXTLIKE && have in setOf("text", "photo", "pdf")) && !(t == "text" && have in setOf("audio", "video")) && !(t == "audio" && have == "video")) return false
            reader.gives[x]?.takeIf { it != "none" }?.let { k = it } }
        return true }

    companion object {
        const val ACT = 0.9
        // Chosen on sets 1 to 9 and the apart sentences, before any sealed set.
        const val LIMIT = .7; const val LIMIT_RULES_SURE = .9; const val LOW = .3
        private val SLOT = Regex("""\{(\w+)}"""); private val NONE = listOf("none"); private val TEXTLIKE = setOf("text", "link", "photo")
        private val FETCH = setOf("readText", "pdfText", "speechText", "videoAudio", "pageText", "cleanText", "@fileviewer")
        private val PARTS = listOf(Regex("(?i)(?:one|a) and a half|eineinhalb|anderthalb|1分半") to 1.5, Regex("(?i)\\bhalf|\\bhalb|\\bmedi[oa]\\b|\\bdemi|\\bmezzo|\\bmeio|\\baadha|आधा|半") to .5, Regex("(?i)twice|double|doppel|doble|dobro|doppio|deux fois|do guna|दोगुना|倍速") to 2.0)
        private val ONE = Regex("(?i)^(?:an?|one|eine?|un[ao]?|uma?|une|ek|एक|一|1)\\b|^[一1]")
        private val SLOW = Regex("(?i)\\bslow|langsam|zeitlupe|lent[oa]|ralenti|rallent|devagar|lenta|dheem|धीम|スロー|ゆっくり|遅|慢"); private val FAST = Regex("(?i)\\bfast|\\bspeed (?:it |this )?up|\\bquick|schnell|r[aá]pid|acelera|acc[eé]l|vite|veloc|tez|तेज़|तेज|速く|早|加速|快")
        private val TONGUES = listOf("अंग्रेजी" to "en", "फ्रेंच" to "fr", "स्पेनिश" to "es", "जर्मन" to "de", "जापानी" to "ja", "चीनी" to "zh", "इतालवी" to "it", "पुर्तगाली" to "pt", "हिंदी" to "hi", "mandarin" to "zh", "ingles" to "en", "brazilian" to "pt")
        private val PLACES = listOf("stor|स्टोरी|ストーリー" to "stories", "status|estado|statut|stato|状态" to "whatsapp", "short|ショート" to "shorts", "reel|リール|insta|इंस्टा|インスタ|^ins$" to "reels", "youtube|यूट्यूब" to "youtube", "tiktok|ティックトック|抖音" to "tiktok", "face" to "facebook", "snap" to "snapchat", "^x$|twitter" to "x", "whatsapp|zap" to "whatsapp").map { Regex(it.first) to it.second }
        private val WAYS: Map<Block, List<Pair<String, Regex>>> = mapOf(
            Block.VIDEO_SPEED to listOf("fast" to FAST, "slow" to SLOW),
            Block.ART_FILTER to listOf("noir" to Regex("(?i)black and white|\\bb&w|schwarz ?-?wei|blanco y negro|noir et blanc|bianco e nero|preto e branco|ब्लैक एंड व्हाइट|kaa?la safed|kaali safed|白黒|モノクロ|黑白"), "comic" to Regex("(?i)comic|cartoon|manga|anime|dibujos animados|dessin anim|\\bbd\\b|fumett|quadrinho|कार्टून|漫画|アニメ|イラスト|漫畫"),
                "pop" to Regex("(?i)pop ?art|ポップ"), "watercolor" to Regex("(?i)watercolou?r|aquarell|acuarela|aquarelle|acquerello|aquarela|水彩"), "oil" to Regex("(?i)paint(?:ing)?\\b|gemälde|cuadro|peinture|dipinto|pintura|पेंटिंग|油画|油絵|絵画"), "film" to Regex("(?i)look old|vintage|retro|\\balt aussehen|viejit|vieilli|レトロ|复古"), "sketch" to Regex("(?i)sketch|pencil|drawing|zeichnung|bleistift|dibujo|boceto|dessin|croquis|disegno|schizzo|desenho|esboço|स्केच|鉛筆|スケッチ|素描|铅笔")),
            Block.VOICE_CHANGE to listOf("robot" to Regex("(?i)robot|roboter|robô|रोबोट|ロボット|机器人"), "chipmunk" to Regex("(?i)chipmunk|squirrel|hörnchen|ardilla|écureuil|scoiattolo|esquilo|गिलहरी|リス|花栗鼠"), "monster" to Regex("(?i)monst"), "alien" to Regex("(?i)alien|außerird|extraterr|宇宙人|外星"), "giant" to Regex("(?i)giant|riese|gigante|géant|巨人"), "helium" to Regex("(?i)helium|higher|höher|aguda|aiguë|高く"), "oldman" to Regex("(?i)old man|alter mann|anciano|vieil homme|vecchio|velho|おじ"), "baby" to Regex("(?i)\\bbaby\\b|bebé|bébé"),
                "ghost" to Regex("(?i)ghost|geist|fantasma|fantôme|幽霊|鬼"), "radio" to Regex("(?i)\\bradio\\b"), "whisper" to Regex("(?i)whisper|flüster|susurr|chuchot|sussurr"), "deep" to Regex("(?i)deep|tief|grave|profond|gross[ao]|भारी|bhaari|低|低沉")),
            Block.REWRITE to listOf("formal" to Regex("(?i)polite|formal|professional|höflich|förmlich|professionell|educad|formel|poli\\b|professionnel|gentile|educato|विनम्र|शिष्ट|प्रोफेशनल|丁寧|敬語|ビジネス|礼貌|正式"), "friendly" to Regex("(?i)friendl|nicer|kind|warm|netter|freundlich|amable|simp[aá]tic|gentil|sympa|carin|प्यार|दोस्ताना|pyaar|感じよく|やわらか|やさしく|客气|亲切|温和"), "short" to Regex("(?i)\\bshort|kürzer|más corto|plus court|più corto|mais curto|短|छोटा")))
        // Words that speak against a step that would do the reverse. Such a plan is never started, only offered.
        private const val KEEP = """\b(keep|leave|stay|don'?t|without removing|behalt\w*|lass\w*|bleib\w*|deja|dejar|conserva|garde|gardez|laisse|lascia|tieni|mantieni|deixa|mant[eé]m|fica com|rakho|rehne)\b|रहने|रखो|残|そのまま|保留|留着|不要去|别去"""
        private const val OFF = """\b(remove|take\w*|get rid|off|without|stop asking|not ask|unlock\w*|open\w*|no longer|any ?more|entfern\w*|l[oö]sch\w*|weg|ohne|entsperr\w*|aufheb\w*|kein\w*|sin|quita\w*|elimina\w*|desbloque\w*|enl[eè]ve\w*|retire\w*|supprime\w*|sans|d[eé]verrouill\w*|togli\w*|rimuovi\w*|senza|sblocca\w*|tira\w*|remova|sem|desbloqueia|hata\w*|nikal\w*|unlock)\b|हटा|निकाल|खोल|बिना|外|解除|なし|なく|消|去掉|取消|解锁|删|不要"""
        private const val PASS = """password|passwor|passcode|\bcode\b|passwort|contrase|clave|mot de passe|\bsenha\b|पासवर्ड|パスワード|鍵|ロック|密码|暗証"""
        private const val SOUND = """\b(sound|audio|music|song|voice|ton|musik|sonido|audio|m[uú]sica|son|musique|suono|musica|som|awaa?z)\b|आवाज|音|声|声音"""
        private const val FACE = """\b(faces?|people|gesichter|caras|visages|facce|volti|rostos|chehre)\b|चेहर|顔|脸"""
        private const val PLACE = """\b(location|place|gps|ort|standort|ubicaci[oó]n|lieu|position|posizione|luogo|localiza[cç][aã]o)\b|लोकेशन|位置|場所|地点"""
        private const val GONE = """\b(remove|removing|get rid|delete|mute|silence|kill|entfern\w*|l[oö]sch\w*|quita\w*|elimina\w*|borra\w*|enl[eè]ve\w*|supprime\w*|coupe|togli\w*|rimuovi\w*|elimina|tira|remova|apaga|hata\w*|band karo)\b|हटा|बंद|消|なく|去掉|删|关掉"""
        private const val SIZE = """\b(size|smaller|shrink\w*|compress\w*|quality|megabytes?|mb|kleiner|verkleiner\w*|größe|tamaño|reduc\w*|taille|r[eé]dui\w*|dimensione|ridu\w*|tamanho|diminu\w*)\b|साइज़|छोटा|小さく|サイズ|压缩|变小|大小"""
        private const val NOT = """\b(don'?t|do not|never|without|not|nicht|ohne|no|sin|sans|ne|senza|não|sem|mat)\b|しないで|不要|别"""
        private val onePic = Regex("""\b(separate|own page|each page|one per page|a page each|not (?:one|a single) (?:picture|image)|einzeln|jede seite|por separado|cada p[aá]gina|s[eé]par[eé]|chaque page|separat\w*|ogni pagina)\b|अलग|別々|一枚ずつ|分开|每页""")
        private fun near(a: String, b: String) = Regex("(?:$a).{0,24}(?:$b)|(?:$b).{0,24}(?:$a)")
        private val offPass = near(OFF, PASS); private val keepSound = near(KEEP, SOUND); private val goneSound = near(GONE, SOUND); private val keepFace = near(KEEP, FACE); private val keepPlace = near(KEEP, PLACE); private val notPlace = near(NOT, PLACE); private val keepSize = near(KEEP, SIZE); private val notSize = near(NOT, SIZE)
        fun against(words: String, steps: List<String>): Boolean { val t = words.lowercase()
            return "pdfLock" in steps && offPass.containsMatchIn(t) || "videoMute" in steps && keepSound.containsMatchIn(t) || "videoAudio" in steps && goneSound.containsMatchIn(t) || "hideSensitive" in steps && keepFace.containsMatchIn(t) || "stripLocation" in steps && (keepPlace.containsMatchIn(t) || notPlace.containsMatchIn(t)) || "shrinkImage" in steps && (keepSize.containsMatchIn(t) || notSize.containsMatchIn(t)) || "@collage" in steps && onePic.containsMatchIn(t) }
    }
}

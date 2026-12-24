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
            val v = HashMap<String, String>(); for (m in SLOT.findAll(line)) { val k = m.groupValues[1]; if (k in v) continue; val i = left.indexOfFirst { it.first == k }; if (i >= 0) v[k] = left.removeAt(i).second.trim('"', '“', '”', '「', '」', '«', '»') }
            val made = (Describe.read(told(s, v), answered = true) as? Describe.Said.Plan)?.chain?.steps?.firstOrNull { it.block == block } ?: Step(block, defaults(block))
            for (f in fetch(kind, block.takes)) { out += Step(f, defaults(f)); kind = f.gives }
            if (kind != null && !kind.feeds(block.takes)) return null
            if (v.isNotEmpty()) given += out.size to made.settings
            out += Step(block, defaults(block)); kind = block.gives
        }
        if (out.isEmpty()) return null
        // Ways of doing it (which voice, which drawing, how polite) come from the words as before; values the reader pointed at go on top.
        val filled = PlanFill.settings(PlanSpeed.plain(PlanNumbers.digits(words)), Chain(java.util.UUID.randomUUID().toString(), "", out, finish)); if (filled.steps.size != out.size) return null
        val c = filled.copy(steps = filled.steps.mapIndexed { i, s -> given.firstOrNull { it.first == i }?.let { s.copy(settings = s.settings + it.second) } ?: s }); return if (c.problem() != null) null else c.copy(name = ChainPlanner.named(c))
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
        if (b != null && core(a) == core(b)) return if (ok || fits(a) && p > .97) Settled(a, chain(a), true) else Settled(a, chain(a), false, h.steps.getOrNull(1), h.steps.getOrNull(1)?.let(::chain))
        val need = if (b != null && rulesSure && !asks && b != NONE && b.none { it in no }) LIMIT_RULES_SURE else LIMIT
        if (ok && p >= need) return Settled(a, chain(a), true)
        val second = if (b != null && b != NONE && (rulesSure || p < LOW) && b.none { it in no }) b else h.steps.drop(1).firstOrNull { fits(it) } ?: b
        return Settled(a, chain(a), false, second, second?.let(::chain))
    }
    /** Each step can work with what the one before it hands on. */
    private fun fits(steps: List<String>): Boolean { var k: String? = null
        for (x in steps) { if (x.startsWith(">") || x == "none") continue; val t = reader.takes[x]; val have = k
            if (have != null && t != null && t != have && t != "none" && !(t in TEXTLIKE && have in setOf("text", "photo", "pdf")) && !(t == "text" && have in setOf("audio", "video")) && !(t == "audio" && have == "video")) return false
            reader.gives[x]?.takeIf { it != "none" }?.let { k = it } }
        return true }

    companion object {
        // Chosen on sets 1 to 9 and the apart sentences, before any sealed set.
        const val LIMIT = .6; const val LIMIT_RULES_SURE = .9; const val LOW = .3
        private val SLOT = Regex("""\{(\w+)}"""); private val NONE = listOf("none"); private val TEXTLIKE = setOf("text", "link", "photo")
        private val FETCH = setOf("readText", "pdfText", "speechText", "videoAudio", "pageText", "cleanText", "@fileviewer")
        // Words that speak against a step that would do the reverse. Such a plan is never started, only offered.
        private const val KEEP = """\b(keep|leave|stay|don'?t|without removing|behalt\w*|lass\w*|bleib\w*|deja|dejar|conserva|garde|gardez|laisse|lascia|tieni|mantieni|deixa|mant[eé]m|fica com|rakho|rehne)\b|रहने|रखो|残|そのまま|保留|留着|不要去|别去"""
        private const val OFF = """\b(remove|take\w*|get rid|off|without|unlock\w*|open\w*|no longer|any ?more|entfern\w*|l[oö]sch\w*|weg|ohne|entsperr\w*|aufheb\w*|kein\w*|sin|quita\w*|elimina\w*|desbloque\w*|enl[eè]ve\w*|retire\w*|supprime\w*|sans|d[eé]verrouill\w*|togli\w*|rimuovi\w*|senza|sblocca\w*|tira\w*|remova|sem|desbloqueia|hata\w*|nikal\w*|unlock)\b|हटा|निकाल|खोल|बिना|外|解除|なし|なく|消|去掉|取消|解锁|删|不要"""
        private const val PASS = """password|passwor|passcode|\bcode\b|passwort|contrase|clave|mot de passe|\bsenha\b|पासवर्ड|パスワード|鍵|ロック|密码|暗証"""
        private const val SOUND = """\b(sound|audio|music|song|voice|ton|musik|sonido|audio|m[uú]sica|son|musique|suono|musica|som|awaa?z)\b|आवाज|音|声|声音"""
        private const val FACE = """\b(faces?|people|gesichter|caras|visages|facce|volti|rostos|chehre)\b|चेहर|顔|脸"""
        private const val PLACE = """\b(location|place|gps|ort|standort|ubicaci[oó]n|lieu|position|posizione|luogo|localiza[cç][aã]o)\b|लोकेशन|位置|場所|地点"""
        private const val GONE = """\b(remove|removing|get rid|delete|mute|silence|kill|entfern\w*|l[oö]sch\w*|quita\w*|elimina\w*|borra\w*|enl[eè]ve\w*|supprime\w*|coupe|togli\w*|rimuovi\w*|elimina|tira|remova|apaga|hata\w*|band karo)\b|हटा|बंद|消|なく|去掉|删|关掉"""
        private fun near(a: String, b: String) = Regex("(?:$a).{0,24}(?:$b)|(?:$b).{0,24}(?:$a)")
        private val offPass = near(OFF, PASS); private val keepSound = near(KEEP, SOUND); private val goneSound = near(GONE, SOUND); private val keepFace = near(KEEP, FACE); private val keepPlace = near(KEEP, PLACE)
        fun against(words: String, steps: List<String>): Boolean { val t = words.lowercase()
            return "pdfLock" in steps && offPass.containsMatchIn(t) || "videoMute" in steps && keepSound.containsMatchIn(t) || "videoAudio" in steps && goneSound.containsMatchIn(t) || "hideSensitive" in steps && keepFace.containsMatchIn(t) || "stripLocation" in steps && keepPlace.containsMatchIn(t) }
    }
}

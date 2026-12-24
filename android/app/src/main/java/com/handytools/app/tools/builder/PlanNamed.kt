package com.handytools.app.tools.builder

/**
 * "Describe it": what the person named exactly (24 Dec). A size, a length, a speed, a turn, a language or a kind of file is in the plan, or it is shown as
 * not included; and what they asked to keep is said when a step can't help losing it. It looks at the finished plan, not at how the words were read,
 * so it holds for every step there is. Pure, tested.
 */
object PlanNamed {
    private const val THING = """(?:videos?|clips?|movies?|films?|recordings?|memos?|audio|songs?|podcasts?|photos?|pictures?|images?|pdfs?|files?|lectures?|meetings?|interviews?|talks?|calls?|speech|messages?|voice\w*|footage)"""
    private val LANG = TextTidy.LANGUAGES.joinToString("|") { it.second.lowercase() }
    private fun code(name: String) = TextTidy.LANGUAGES.firstOrNull { it.second.lowercase() == name }?.first

    /** The language spoken in a recording, when it's named: "my German recording", "a voice memo in German", "from German into English". Never the one it should become. */
    fun spoken(s: String): String? =
        Regex("""\b($LANG)(?: \w+)? $THING\b(?<!into (?:$LANG) audio)""").findAll(s).firstOrNull { !Regex("""\b(?:into|to|as|in)(?: an?)? $""").containsMatchIn(s.substring(0, it.range.first)) }?.let { code(it.groupValues[1]) }
            ?: Regex("""\b(?:$THING|spoken|speaking|speaks?|talking|said|is|are|was) (?:(?:that is|that's|which is|spoken) )?in ($LANG)\b""").find(s)?.takeIf { m -> !Regex("""\b(?:turn|make|get|change|put|convert|write|type|want|need|translat\w*|summar\w*)\b""").containsMatchIn(s.substring(0, m.range.first)) || Regex("spoken|speak|talking|\\bi[sn]? in\\b").containsMatchIn(m.value) }?.let { code(it.groupValues[1]) }
            ?: Regex("""\bfrom ($LANG)\b""").find(s)?.let { code(it.groupValues[1]) }

    /** The plan with the spoken language and the reading speed the words give. */
    fun with(s0: String, ask: String, c0: Chain): Chain { val s = " " + s0.trim() + " "; val c = c0.copy(steps = c0.steps.filterNot { against(s, it.block) }); return c.copy(steps = c.steps.map { st -> when (st.block) {
        // Two sizes ("my 40 mb video to 10 mb"): the one that's wanted, not the one it has.
        Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK -> SIZE.findAll(s).toList().takeIf { it.size > 1 }?.lastOrNull { !now(s, it) }?.let { m -> mb(m)?.let { x -> st.copy(settings = st.settings + ("mb" to if (st.block == Block.SHRINK) x.toString() else maxOf(1, x.toInt()).toString())) } } ?: st
        Block.VIDEO_SPEED -> SPEED.findAll(s).firstNotNullOfOrNull { rate(it) }?.let { n -> TextTidy.SPEEDS.firstOrNull { it.third == n } }?.let { st.copy(settings = st.settings + ("speed" to it.first)) } ?: st
        Block.VIDEO_ROTATE -> Regex("""\b(180|270) ?(?:degrees?|°)""").find(s)?.let { st.copy(settings = st.settings + ("turn" to if (it.groupValues[1] == "180") "flip" else "left")) } ?: st
        Block.SPEECH_TEXT -> (spoken(s) ?: PlanFill.tongues(ask).spoken)?.let { st.copy(settings = st.settings + ("lang" to it)) } ?: st
        Block.READ_ALOUD -> Regex("""\bread\b.{0,30}\b(slow|fast|quick)\w*\b|\b(slow|fast|quick)\w* (?:\w+ )?read\w*\b""").find(s)?.let { m -> st.copy(settings = st.settings + ("speed" to if ("slow" in m.value) "slow" else "fast")) } ?: st
        else -> st
    } }).let { n -> // "…and save a pdf": words that come out at the end are laid out as one.
        if (n.end != Kind.TEXT || n.start == Kind.PDF || n.steps.isEmpty() || !Regex(PDF_OUT).containsMatchIn(s)) n else n.copy(steps = n.steps + Step(Block.TEXT_PDF)).takeIf { it.problem() == null } ?: n } }
    /** A step that takes away what they said to keep. */
    private fun against(s: String, b: Block) = b == Block.STRIP_LOCATION && keeps(s, PLACE) != null || b == Block.VIDEO_MUTE && keeps(s, SOUND) != null

    private val SIZE = Regex("""\b(\d+(?:[.,]\d+)?) ?(mb|megabytes?|kb|kilobytes?|gb|gigabytes?)\b""")
    private fun mb(m: MatchResult): Double? = m.groupValues[1].replace(',', '.').toDoubleOrNull()?.let { it * when (m.groupValues[2][0]) { 'k' -> 0.001; 'g' -> 1000.0; else -> 1.0 } }
    // "1.5 times", "1.5x", "at half speed", "twice as fast"; the word for times in the app's languages.
    private val SPEED = Regex("""\b(?:(\d+(?:[.,]\d+)?) ?(?:x|times|veces|fois|volte|vezes|mal|fache?n?|गुना|倍)(?! ?\d)(?! a | per )(?: (?:as )?(?:fast\w*|slow\w*|speed|quick\w*))?|(half|double|twice|triple|three times|four times) (?:as |the )?(?:fast\w*|slow\w*|speed|quick\w*))""")
    private fun rate(m: MatchResult): Double? = (m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: number[m.groupValues[2]])?.let { if ("slow" in m.value && it > 1) 1 / it else it }
    private const val SOUND = "sound|audio|music|voices?"; private const val PLACE = "locations?|gps(?: data| info| tags?)?|metadata|exif|place it was taken"
    private fun keeps(s: String, what: String) = Regex("""\b(?:keep\w*|leave|leaving|with|don'?t (?:\w+ )?(?:remove|lose|touch|mute|take|drop|delete|strip|change)|do not (?:\w+ )?(?:remove|lose|touch|mute|take|drop|delete|strip|change)|without (?:losing|removing|touching|changing|muting)|not lose) (?:out |off )?(?:the |its |my |any |all the |original )*(?:$what)\b(?! (?:\w+ ){0,2}(?:removed|taken|stripped|off|out|gone|deleted|hidden|erased|cleared))""").find(s)
    /** How it is now ("my 40 mb video", "a 10 minute recording") isn't what's wanted. */
    private fun now(s: String, m: MatchResult) = Regex("""^(?: ?-?long| ?-?old| big| large)? (?:\w+ )?$THING\b""").containsMatchIn(s.substring(m.range.last + 1)) && Regex("""\b(?:my|this|the|these|our|a|an|of) $""").containsMatchIn(s.substring(0, m.range.first)) && !Regex("""\b(?:into|to|as|make|want|need|get|give me|create) (?:it )?(?:an? |the )?$""").containsMatchIn(s.substring(0, m.range.first)) ||
        Regex("""(?<!\b(?:that|which|it) )\b(?:is|it's|was|are) (?:about |over |nearly |now )?$""").containsMatchIn(s.substring(0, m.range.first))
    /** A translation into a language there is none for. */
    fun unknown(s: String): String? = if (PlanReader.language(s) != null) null else Regex("""\btranslat\w* (?:\w+ ){0,4}?(?:into|to) (?!(?:the|a|an|my|me|it|pdf|text|speech|audio|another|other|different|english|send|save|make|read|share|understand|see|know)\b)(\p{L}{4,})""").find(s)?.let { "into " + it.groupValues[1] }
    private const val PDF_OUT = """\b(?:to|into|as|in|make|get|save|create|want|need|give me)(?: it| them)?(?: as| into| to)? (?:an? |one )?pdf\b(?! (?:to|into)\b)"""

    /** A length or a language left out may have a step that does it. For a speed, a percentage or something to be kept there is none to offer. */
    fun offers(words: String) = Regex("""\b(?:seconds?|secs?|minutes?|mins?|$LANG)\b""").containsMatchIn(words)

    private class Said(val words: String, val held: Boolean)
    private val number = mapOf("half" to 0.5, "double" to 2.0, "twice" to 2.0, "triple" to 3.0, "three times" to 3.0, "four times" to 4.0)

    /** Everything named that the plan doesn't hold, in the person's words. [s]: the sentence tidied, in English. */
    fun missing(s0: String, c: Chain): List<String> {
        val s = " " + s0.trim() + " "; val b = c.steps.map { it.block }.toSet(); val out = ArrayList<Said>()
        fun set(k: String) = c.steps.mapNotNull { it.settings[k] }
        fun each(p: Regex, held: (MatchResult) -> Boolean) = p.findAll(s).forEach { m -> if (!now(s, m)) out += Said(m.value.trim(), held(m)) }
        val films = c.start == Kind.VIDEO || c.start == Kind.AUDIO

        each(SIZE) { m -> val want = mb(m) ?: return@each true; set("mb").any { v -> v.toDoubleOrNull()?.let { it <= want * 1.03 && it > want - 1.0 } == true } }
        if (films) each(Regex("""\b(\d+(?:[.,]\d+)?) ?-?(seconds?|secs?|s|minutes?|mins?|hours?)\b""")) { m ->
            val want = (m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return@each true) * when (m.groupValues[2][0]) { 'm' -> 60; 'h' -> 3600; else -> 1 }
            set("secs").any { it.toDoubleOrNull() == want } }
        if (films && (Block.VIDEO_SPEED in b || Regex("""\b(?:speed|fast\w*|slow\w*)\b""").containsMatchIn(s))) each(SPEED) { m -> val want = rate(m) ?: return@each true; c.steps.any { it.block == Block.VIDEO_SPEED && TextTidy.speedRate(it.settings["speed"]) == want } }
        each(Regex("""\b(\d+(?:[.,]\d+)?) ?(?:%|percent)""")) { false }
        each(Regex("""\b(\d+) ?(?:degrees?|°)""")) { m -> val t = c.steps.firstOrNull { it.block == Block.VIDEO_ROTATE }?.settings?.get("turn"); when (m.groupValues[1]) { "90" -> t == "right" || t == "left"; "270" -> t == "left"; "180" -> t == "flip"; else -> false } }
        each(Regex("""\b\d+ ?(?:fps|dpi|kbps|frames (?:a|per) second)\b|\b(?:360|480|720|1080|1440|2160)p\b|\b[48]k\b""")) { false }
        // A language it should become.
        Regex("""\b(?:into|to|in) (?:an? )?($LANG)\b|\b($LANG) (?:captions?|sub-?titles?|version|translation)\b""").findAll(s).forEach { m -> val l = code(m.groupValues[1].ifEmpty { m.groupValues[2] })
            val at = c.steps.firstOrNull { it.block == Block.TRANSLATE }?.settings?.get("to")
            if (l != at && l != c.steps.firstOrNull { it.block == Block.SPEECH_TEXT }?.settings?.get("lang")) out += Said(m.value.trim(), !Regex("""\b(?:make|turn|get|put|change|convert|translat\w*|want|need|write|read|with|add|captions?|sub-?titles?|version)\b""").containsMatchIn(s)) }
        // Two of them ("to Japanese and French"): the plan makes one.
        if (Block.TRANSLATE in b) Regex("""\b(?:and|or|plus|also|then)(?: (?:in|into|to))? ($LANG)\b(?! $THING)|, ?($LANG)\b""").findAll(s).forEach { m -> val n = m.groupValues[1].ifEmpty { m.groupValues[2] }; if (c.steps.none { it.settings["to"] == code(n) } && out.none { n in it.words }) out += Said(n, false) }
        // A kind of file none of the steps makes.
        each(Regex("""\b(?:to|into|as|in|make|get|save|create|want|need|give me)(?: it| them)?(?: as| into| to)? (?:an? |my )?(?:editable |microsoft )?(word (?:documents?|files?|docs?)|docx?|power ?points?|pptx?|excel (?:file|sheet)s?|xlsx|epub|webp|tiff?|bmp|svg|avi|mkv|mov|wav|flac|ogg|aac|html)\b""")) { m -> Block.MAKE_TABLE in b && m.groupValues[1].startsWith("excel") || Block.ADD_TO_LIST in b || Block.EXPENSE_ROW in b }
        // Kept, they said: a step here can't.
        val quiet = b.any { it in setOf(Block.VIDEO_SPEED, Block.VIDEO_GIF, Block.VIDEO_LOOP, Block.VIDEO_STILL) }
        if (quiet) keeps(s, SOUND)?.let { out += Said(it.value.trim(), false) }
        if (b.any { it in setOf(Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK) }) keeps(s, "quality|resolution")?.let { out += Said(it.value.trim(), false) }
        val bare = c.steps.any { it.block != Block.STRIP_LOCATION && it.block.takes in setOf(Kind.IMAGE, Kind.PHOTO_FILE, Kind.VIDEO) && (it.block.gives in setOf(Kind.IMAGE, Kind.PHOTO_FILE) || it.block == Block.VIDEO_SHRINK) } && c.end in setOf(Kind.IMAGE, Kind.PHOTO_FILE, Kind.VIDEO)
        if (bare) keeps(s, PLACE)?.let { out += Said(it.value.trim(), false) }
        return out.filter { !it.held }.map { it.words }.distinct()
    }
}

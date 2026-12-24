package com.handytools.app.tools.builder

import com.handytools.app.I18n

/**
 * "Describe it": what should NOT happen (24 Dec). A "don't", "not", "without" or "but keep" either has its place, which can be checked against the
 * finished plan, or it is asked about before anything is built. In all nine languages: a "no" that isn't recognised can't be asked about.
 */
object PlanDont {
    private const val ORDERLY = """\b(?:don'?t|do not|never|without|except|apart from|but not|not|but (?:keep|leave)|(?:and|,) (?:keep|leave)|no(?= \p{L}))\b|^ *(?:keep|leave)\b(?! only)""" +
        """|(?<!\p{L})(?:sin|nunca|salvo|excepto|no|pero (?:deja|conserva|mant[eé]n)\p{L}*|ne|n'|pas(?= de| d')|sans|sauf|jamais|mais (?:garde|laisse|conserve)\p{L}*|non|senza|tranne|ma (?:tieni|lascia|mantieni|conserva)\p{L}*|não|nao|sem|exceto|mas (?:mantenha|deixe|mant[eé]m|guarde|conserve)\p{L}*|ohne|außer|aber (?:behalte?|lass)\p{L}*)(?!\p{L})"""
    /** Here the no-word comes after what it's about, so the whole part of the sentence is meant. */
    private const val AFTER = """(?<!\p{L})(?:nicht|keine?[nmrs]?|nie)(?!\p{L})|मत|नहीं|बिना|(?<!\p{L})ना?(?= कर)|छोड़कर|वैसा ही|वैसे ही|しないで|ないで|なしで|せずに|ずに|以外|そのまま|残して|不要|别|別|不用|不(?=[\p{L}])|除了|保留"""
    private val first = Regex(ORDERLY); private val last = Regex(AFTER)
    /** A no that isn't one: "no more than", "not sure", "why not". */
    private val idle = Regex("""\b(?:not? (?:too|so|more|less|over|under|bigger|larger|longer|smaller|later|sure|working|only|just|yet|enough|one|matter|problem|idea|thanks)|why not|if not|or not|whether or not|don'?t (?:have|know|understand|care|like|think|mind|need more)|never (?:used|tried|done)|no-?one|nobody|not? long)\b|\bno (?:sé|se|puedo|entiendo|tengo|pase|pese|supere|más|mas|mayor)\b|\bne (?:sais|peux|comprends|dépasse)\b|\bnon (?:so|posso|capisco|superi|più|piu)\b|\bnão (?:sei|posso|entendo|tenho|passe|mais)\b|\bnicht (?:mehr|größer|groesser|über|länger|sicher|nur)\b""")
    /** Always so, whatever the steps: nothing is changed but what the plan says, and nothing leaves the phone. */
    private val always = Regex("""\b(?:internet|online|wi-?fi|connection|account|sign(?:ing)? (?:up|in)|log(?:ging)? in|pay(?:ing)?|ads?|cost|original\w*|anything else|everything else|the rest|rest of|same|as (?:it|they) (?:is|are)|cloud|server)\b""")
    private val sending = Regex("""\b(?:send|share|e-?mail|post|upload|publish|message|text it)\w*\b""")
    private val measured = Regex("""\d""")

    /** The parts with a no in them, in the person's words. */
    internal fun parts(ask: String): List<String> = PlanSaid.clauses(ask).mapNotNull { c ->
        val t = c.lowercase().replace('\u2019', '\'')
        if (idle.containsMatchIn(t)) null
        // "Keep the first ten seconds" is a job; only what a step could take away is something to leave alone.
        else if (Regex("""^ *(?:keep|leave)\b""").containsMatchIn(t)) c.trim().takeIf { !measured.containsMatchIn(t) && (kinds.any { it.named(t) } || Regex("""\bleave out\b""").containsMatchIn(t)) }
        else if (last.containsMatchIn(t)) c.trim() else first.find(t)?.let { c.substring(it.range.first.coerceAtMost(c.length)).trim().trimStart(',').trim() } }.filter { it.length > 2 }

    class Settled(/** The first "don't" whose place can't be told: asked about. */ val ask: String?, /** What the plan leaves out, without the parts it keeps to. */ val not: List<String>)
    fun settle(ask: String, c: Chain, not: List<String>): Settled {
        var left = not
        for (p in parts(ask)) { val mine = left.filter { n -> n.trim('“', '”').trim().lowercase().let { it.length > 2 && (it in p.lowercase() || p.lowercase() in it) } }
            when (placed(p, ask, c)) { true -> left = left - mine.toSet(); false -> return Settled(p, left); null -> if (mine.isEmpty()) return Settled(p, left) } }
        return Settled(null, left)
    }

    /** True: the plan keeps to it. False: it doesn't, or nobody can tell. Null: a step can't help it, which the plan has to say. */
    private fun placed(part: String, ask: String, c: Chain): Boolean? {
        // Read in the language of the whole sentence: three words of it are too few to tell.
        val e = PlannerWords.tidy(PlanReader.english("$ask || $part").substringAfterLast("||")).lowercase().trim(); val both = " $e ${part.lowercase()} "
        val say = " " + e.replace(first, " ").replace(last, " ").replace(Regex("""\b(?:keep|leave)\w*\b"""), " ").replace(Regex(" +"), " ").trim() + " "
        val has = c.steps.map { it.block }.toSet()
        // Something out of the contents ("except the prices"): no step can do that, but for faces and writing.
        val out = Regex("""\b(?:except|apart from|leave out|salvo|excepto|sauf|tranne|exceto)\b|außer|以外|除了|छोड़कर""").containsMatchIn(both)
        val hide = c.steps.firstOrNull { it.block == Block.HIDE_SENSITIVE }?.settings?.get("what")
        if (hide != null && hide != "all" && kinds.any { it.id == "who" && it.named(both) }) { val face = Regex("""\b(?:faces?|people|person)\b""").containsMatchIn(both); return if (face) hide == "words" else hide == "faces" }
        if (out) return false
        if (sending.containsMatchIn(e)) return c.finish == null || c.finish.kind == "share"
        if (always.containsMatchIn(e)) return true
        // "Without the sound" wants it gone; "don't remove the sound" wants it kept.
        val gone = Regex("""\b(?:without|sin|sans|ohne|senza|sem|no) (?!\w+ing\b)|बिना|なしで""").containsMatchIn(both) && PlanProof.leads(say) == null && !Regex("""remov|enlev|quit|entfern|togli|tirar|retir|消|去掉|हटा""").containsMatchIn(both)
        for (k in kinds) if (k.named(both)) {
            if (k.added) return k.by.none { it in has }
            if (gone) return k.by.any { it in has }
            val takes = k.by.filter { it in has }; return if (takes.isEmpty()) true else if (takes.any { it in k.itself }) false else null
        }
        // "Not jpg": the kind of picture it's saved as.
        Regex("""\b(jpe?g|png|heic|webp)s?\b""").find(e)?.let { m -> val f = c.steps.lastOrNull { it.block == Block.CONVERT }?.settings?.get("format")?.lowercase(); return f != null && f.take(2) != m.groupValues[1].take(2) }
        // "Not a video": what it shouldn't become.
        Regex("""\b(videos?|gifs?|pdfs?|photos?|pictures?|texts?|recordings?)\b *$""").find(say.trim())?.takeIf { Regex("""^(?:an? |the |my )*\w+$""").matches(say.trim()) }?.let { m ->
            val k = when (m.groupValues[1].take(3)) { "vid" -> setOf(Kind.VIDEO); "pdf" -> setOf(Kind.PDF); "tex" -> setOf(Kind.TEXT); "rec" -> setOf(Kind.AUDIO); "gif" -> setOf(Kind.FILE); else -> setOf(Kind.IMAGE, Kind.PHOTO_FILE) }; return c.end !in k }
        PlanProof.leads(say)?.let { v -> if (v.isNotEmpty()) return v.none { it in has } }
        val thing = when (c.start) { Kind.IMAGE, Kind.PHOTO_FILE -> "photo"; Kind.VIDEO -> "video"; Kind.PDF -> "pdf"; Kind.AUDIO -> "recording"; else -> "text" }
        if (c.steps.any { it.block == Block.PDF_LOCK && (it.settings["nocopy"] == "1" || it.settings["noprint"] == "1") } && Regex("copy|print").containsMatchIn(e)) return true
        val alone = PlanReader.read(thing).jobs.map { it.block }.toSet(); val jobs = PlanReader.read("$say $thing").jobs.map { it.block }.toSet() - alone
        if (jobs.isNotEmpty()) return jobs.none { it in has }
        return measured.containsMatchIn(PlanFill.digits(part)) && PlanFill.sizes(part).isNotEmpty()
    }
    /** What can be asked to stay or to go: its words in the app's languages, the steps that lose it, and those of them whose very job that is. [added]: things a step puts on. */
    private class Of(val id: String, words: String, scripts: String, val by: Set<Block>, val itself: Set<Block> = by, val added: Boolean = false) {
        private val rx = Regex("""(?<!\p{L})(?:$words)(?!\p{L})|$scripts"""); fun named(s: String) = rx.containsMatchIn(s) }
    private val kinds: List<Of> = listOf(
        Of("sound", "sounds?|audio|music|voices?|sonido|musique|música|musica|son|ton|musik|suono|som|áudio", "आवाज़|आवाज|संगीत|音楽|音声|音を|音は|声音|音乐", setOf(Block.VIDEO_MUTE, Block.VIDEO_SPEED, Block.VIDEO_GIF, Block.VIDEO_LOOP, Block.VIDEO_STILL), setOf(Block.VIDEO_MUTE)),
        Of("place", "locations?|gps|metadata|exif|ubicación|localisation|lieu|standort|posizione|localização", "स्थान|位置|場所", setOf(Block.STRIP_LOCATION, Block.SHRINK, Block.CONVERT, Block.VIDEO_SHRINK, Block.WATERMARK, Block.RESIZE_PHOTO, Block.HIDE_SENSITIVE, Block.ENHANCE, Block.ART_FILTER), setOf(Block.STRIP_LOCATION)),
        Of("back", "background|fondo|fond|arrière-plan|hintergrund|sfondo|fundo", "背景|पृष्ठभूमि|बैकग्राउंड", setOf(Block.CUTOUT, Block.STICKER, Block.PASSPORT_PHOTO)), Of("color", "colou?rs?|colores|couleurs?|farben?|colori|cores", "रंग|色|颜色", setOf(Block.ART_FILTER)),
        Of("look", "quality|resolution|sharpness|blurry|blurred|calidad|qualité|qualität|qualità|qualidade", "画質|质量|画质|क्वालिटी", setOf(Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK), emptySet()),
        Of("cap", "captions?|sub-?titles?|subtítulos|sous-titres|untertitel|sottotitoli|legendas", "字幕|सबटाइटल", setOf(Block.VIDEO_CAPTIONS), added = true), Of("mark", "watermarks?|marca de agua|filigrane|wasserzeichen|filigrana|marca d'água", "वॉटरमार्क|透かし|水印", setOf(Block.WATERMARK), added = true),
        Of("pass", "pass ?words?|contraseña|mot de passe|passwort|senha", "पासवर्ड|パスワード|密码", setOf(Block.PDF_LOCK), added = true), Of("dates", "dates?|fecha|datum|data", "तारीख|日付|日期", setOf(Block.STAMP), added = true),
        Of("who", "faces?|people|person|names?|numbers?|plates?|writing|text|words|caras?|nombres?|visages?|noms?|gesichter|namen|volti|nomi|rostos?|nomes?", "चेहरे|चेहरा|नाम|顔|名前|脸|名字|文字", setOf(Block.HIDE_SENSITIVE, Block.EMOJI_FACES, Block.MEME, Block.TRANSLATE, Block.REWRITE, Block.SUMMARIZE)),
        Of("long", "length|whole (?:video|clip|recording)|duración|durée|länge|durata|duração", "長さ|长度|लंबाई", setOf(Block.VIDEO_TRIM, Block.VIDEO_SPEED, Block.VIDEO_GIF, Block.VIDEO_LOOP, Block.VIDEO_STILL)),
        Of("shape", "dimensions|shape|proportions|stretch\\w*|crop\\w*|recort\\w*|recadr\\w*|zuschneiden|ritagli\\w*|cort[aá]\\w*", "切り取|裁剪|क्रॉप", setOf(Block.RESIZE_PHOTO, Block.VIDEO_VERTICAL, Block.PASSPORT_PHOTO)),
        Of("pages", "pages?|páginas?|seiten?|pagine", "ページ|पन्ने|पेज", setOf(Block.PDF_PAGES)))

    /** Asked before anything is built: the same "which way round" page as a password's. */
    fun question(ask: String, part: String): Describe.Said.Ask {
        val at = ask.indexOf(part); val without = (if (at < 0) ask else ask.removeRange(at, at + part.length)).replace(Regex(""" +"""), " ").trim().trimEnd(',', ';', '.', '、', '，').trim().replace(Regex("""(?i)(?:,|\s)+(?:and|but|then|y|pero|et|mais|und|aber|e|ma|mas|और|लेकिन|पर)$"""), "").trim()
        val t = part.lowercase(); val m = first.find(t) ?: last.find(t); val with = if (m == null || at < 0) ask else ask.replaceRange(at + m.range.first, at + m.range.last + 1, "").replace(Regex(" +"), " ").trim()
        return Describe.Said.Ask(I18n.f("What about “%@”?", part.take(60)), I18n.t("Leave that part out") to without.ifEmpty { with }, I18n.t("Do that part too") to with)
    }

    // ------------------------------------------------------------------ a size nobody could read

    /** A number in the words that no setting of [c] holds, when a step that makes things small would go by its own size. The words round it, or null. */
    fun size(ask: String, c: Chain): String? {
        val st = c.steps.firstOrNull { it.block in setOf(Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK) } ?: return null
        if (PlanFill.sizes(ask).isNotEmpty()) return null
        val t = PlanFill.digits(ask); val used = c.steps.filter { it !== st }.flatMap { s -> s.settings.values.flatMap { v -> Regex("""\d+""").findAll(v).map { it.value } } }.toSet()
        return Regex("""(\d+(?:[.,]\d+)?)\s?(\p{L}[\p{L}\p{M}]*)?""").findAll(t).firstOrNull { m -> val u = m.groupValues[2].lowercase()
            m.groupValues[1] !in used && !Regex("""x|times|percent|px|pixels?|p|k|seconds?|secs?|s|min\w*|segund\w*|second\w*|sekund\w*|days?|photos?|fotos?|pictures?|images?|videos?|pages?|files?|pdfs?|people|of|by|st|nd|rd|th""").matches(u) && !Regex("""\d\s?(?:x|×)\s?\d|%""").containsMatchIn(t.substring(m.range.first).take(12)) }?.value?.trim()
    }
    /** Which number was meant is asked; the step's own size is only one of the answers. */
    fun sizeQuestion(ask: String, said: String, c: Chain): Describe.Said.Ask {
        val st = c.steps.first { it.block in setOf(Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK) }; val n = Regex("""\d+(?:[.,]\d+)?""").find(said)!!.value; val t = PlanFill.digits(ask); val own = TextTidy.limitLabel(st.settings["mb"]?.toDoubleOrNull() ?: 2.0)
        return Describe.Said.Ask(I18n.f("How small is “%@”?", said), I18n.f("Smaller than %@", "$n MB") to t.replaceFirst(said, "$n MB"), I18n.f("Smaller than %@", own) to t.replaceFirst(said, own))
    }
}

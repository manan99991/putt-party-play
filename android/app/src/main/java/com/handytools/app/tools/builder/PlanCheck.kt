package com.handytools.app.tools.builder

/**
 * "Describe it", the last check (the iPhone's PlanComplete and PlanCheck): every job the words name ends up in the tool, with the
 * words' own settings, or is said out loud as missing. A request Tenzy has a full tool for is sent to that tool, and one nothing can
 * do gets a plain answer. Never a tool named as asked that does something else.
 */
object PlanComplete {
    class Done(val chain: Chain, val cannot: List<String>)

    /** The order jobs make sense in: change it, protect it, convert it, make it small last. */
    private val order = listOf(Block.VIDEO_TRIM, Block.VIDEO_ROTATE, Block.VIDEO_VERTICAL, Block.VIDEO_SPEED, Block.VIDEO_MUTE, Block.VIDEO_CAPTIONS, Block.VIDEO_CELEBRATE, Block.VIDEO_STILL, Block.VIDEO_GIF, Block.VIDEO_LOOP,
        Block.VIDEO_AUDIO, Block.VIDEO_SHRINK, Block.POST_TO, Block.CUTOUT, Block.ENHANCE, Block.HIDE_SENSITIVE, Block.ART_FILTER, Block.WATERMARK, Block.STAMP, Block.STRIP_LOCATION, Block.RESIZE_PHOTO, Block.CONVERT, Block.SHRINK,
        Block.PHOTO_PDF, Block.PDF_PAGES, Block.PDF_TEXT, Block.READ_TEXT, Block.SPEECH_TEXT, Block.PAGE_TEXT, Block.CLEAN_TEXT, Block.SUMMARIZE, Block.TRANSLATE, Block.REWRITE, Block.ACTION_ITEMS, Block.TEXT_PDF, Block.READ_ALOUD,
        Block.PDF_SHRINK, Block.PDF_LOCK)
    private val WORDS = setOf(Block.READ_TEXT, Block.SPEECH_TEXT, Block.PDF_TEXT, Block.PAGE_TEXT, Block.READ_CODE, Block.DESCRIBE, Block.IDENTIFY)

    fun finish(chain: Chain, ask: String): Done {
        val s = " " + PlannerWords.tidy(ask).replace("\u2019", "'") + " "; val cannot = ArrayList<String>()
        var c = chain
        for (want in wanted(s, chain)) if (c.steps.none { it.block == want.block }) {
            val better = insert(want, c); if (better != null) c = better else cannot += want.block.title.replaceFirstChar { it.lowercase() }
        }
        c = c.copy(steps = c.steps.map { settle(it, ask, s) })
        return Done(c, cannot + beyond(s))
    }

    /** The step where it belongs, or anywhere it fits; null when the tool can't take it. It never changes what the tool starts from. */
    fun insert(step: Step, c: Chain): Chain? {
        val first = c.steps.firstOrNull()?.block?.takes ?: return null
        fun rank(b: Block) = order.indexOf(b).let { if (it < 0) order.size else it }
        val best = c.steps.indexOfFirst { rank(it.block) > rank(step.block) }.let { if (it < 0) c.steps.size else it }
        for (at in listOf(best) + (c.steps.size downTo 0).filter { it != best }) {
            val t = c.copy(steps = c.steps.toMutableList().also { it.add(at, step) })
            if (t.steps[0].block.takes == first && t.steps.size <= 8 && t.problem() == null) return t
        }
        return null
    }

    /** The jobs a sentence names, for a tool that starts from this kind of thing. */
    fun wanted(s: String, c: Chain): List<Step> {
        fun has(vararg w: String) = w.any { it in s }
        fun like(p: String) = Regex(p).containsMatchIn(s)
        val first = c.steps.firstOrNull()?.block ?: return emptyList(); val blocks = c.steps.map { it.block }.toSet()
        val out = ArrayList<Step>(); fun want(b: Block, set: Map<String, String> = emptyMap()) { if (out.none { it.block == b }) out += Step(b, set) }
        val small = has("shrink", "smaller", "compress", "reduce the size", "file size") || like("""\b(?:under|below|less than|max(?:imum)?|up to) ?\d+(?:\.\d+)? ?(?:mb|kb|megabyte|kilobyte)""")
        val kb = ChainPlanner.number(s, "kb", "kilobyte"); val mb = ChainPlanner.number(s, "mb", "megabyte")
        when (first.takes) {
            Kind.VIDEO -> {
                val stays = blocks.none { it in setOf(Block.VIDEO_GIF, Block.VIDEO_LOOP, Block.VIDEO_STILL, Block.VIDEO_AUDIO, Block.POST_TO) }
                if (like("""\b(?:first|last|cut (?:it )?(?:down )?to|trim (?:it )?(?:down )?to|only|just) ?(?:the )?(?:first |last )?\d+ ?(?:-| )?(?:s\b|sec|minute|min\b)""") || has(" trim ")) want(Block.VIDEO_TRIM, trim(s))
                if (has("sideways", "upside down", "rotate")) want(Block.VIDEO_ROTATE, mapOf("turn" to if (has("upside down")) "flip" else if (has(" left")) "left" else "right"))
                if (has("vertical", "9:16", " tall ")) want(Block.VIDEO_VERTICAL)
                if (has("slow motion", "slow mo", "slow-mo", "slow it down")) want(Block.VIDEO_SPEED, mapOf("speed" to "slow"))
                else if (has("speed it up", "speed up", "sped up", "double speed", "fast forward")) want(Block.VIDEO_SPEED, mapOf("speed" to "fast"))
                if (stays) {
                    if (has("mute", "no sound", "without sound", "without the sound", "remove the sound", "take the sound out", "silent")) want(Block.VIDEO_MUTE)
                    if (has("caption", "subtitle")) want(Block.VIDEO_CAPTIONS)
                    if (small || mb != null) want(Block.VIDEO_SHRINK, mapOf("mb" to (mb ?: if (has("whatsapp")) 16 else 25).toString()))
                }
            }
            Kind.IMAGE -> if (blocks.none { it in WORDS } && !c.gif && !c.collage && !c.flipbook && !c.versus) {
                if (has("remove background", "remove the background", "cut out the background", "white background", "transparent background")) want(Block.CUTOUT)
                if (has("sharpen", "enhance", "brighten", "brighter", "look better", "better quality")) want(Block.ENHANCE)
                if (like("""\b(?:blur|hide|cover|black out|redact|censor)\b.{0,24}\b(?:face|number|plate|address|detail|name|card)""")) want(Block.HIDE_SENSITIVE)
                if (has("watermark")) want(Block.WATERMARK, mapOf("text" to "For verification only"))
                if (has("location", " gps", "metadata", "where it was taken", "where i took")) want(Block.STRIP_LOCATION)
                Regex("""\b(?:to|as|into|in) (?:an? )?(?:png|jpe?g)\b""").find(s)?.let { want(Block.CONVERT, mapOf("format" to if ("png" in it.value) "PNG" else "JPG")) }
                if (like("""\b\d{2,4} ?(?:x|×|by) ?\d{2,4}\b""")) want(Block.RESIZE_PHOTO, mapOf("size" to "600x600"))
                if (small || mb != null || kb != null) want(Block.SHRINK, mapOf("mb" to (kb?.let { (it / 1000.0).toString() } ?: (mb ?: 2).toString())))
                if (like("""\b(?:to|as|into|in|make|save as) (?:an? |one |a single )?pdf\b""")) want(Block.PHOTO_PDF)
            }
            Kind.PDF -> if (blocks.none { it in WORDS }) {
                if (like("""\bfirst page\b""")) want(Block.PDF_PAGES, mapOf("pages" to "1"))
                if (has("password", " lock", "encrypt")) want(Block.PDF_LOCK, mapOf("password" to ""))
                if (small || mb != null) want(Block.PDF_SHRINK, mapOf("mb" to (mb ?: 5).toString()))
            }
            else -> {}
        }
        // Words out: what's done with them next.
        if (c.steps.last().block.gives == Kind.TEXT && blocks.none { it in setOf(Block.SCAM_CHECK, Block.PRICE_COMPARE, Block.IDENTIFY, Block.DESCRIBE, Block.PULL_RECEIPT, Block.ADD_TO_LIST, Block.EXPENSE_ROW) }) {
            if (has("summar", "key points", "short version", "gist")) want(Block.SUMMARIZE, mapOf("sentences" to "3"))
            val into = Regex("""\binto (?:the )?(\w+)""").findAll(s).firstNotNullOfOrNull { m -> TextTidy.LANGUAGES.firstOrNull { it.second.lowercase() == m.groupValues[1] }?.first }
            if (has("translat") || into != null) want(Block.TRANSLATE, mapOf("to" to (into ?: PlanReader.language(s) ?: "en")))
            if (has("more formal", "more polite", "friendlier", "rewrite", "reword", "rephrase")) want(Block.REWRITE, mapOf("style" to if (has("formal", "polite", "professional")) "formal" else if (has("friendl")) "friendly" else "clear"))
            if (like("""\b(?:to|as|into|in|make|save as|save it as) (?:an? |one )?pdf\b""")) want(Block.TEXT_PDF)
            if (has("read aloud", "read it aloud", "out loud", "read it to me", "listen to it")) want(Block.READ_ALOUD)
        }
        return out
    }

    private val LONG = Regex("""(\d+) ?-?(?:first |last |primi |premi[eè]res? |primeros |ersten )?(s\b|sec|minute|min\b)""")
    fun trim(s: String): Map<String, String> {
        val m = LONG.find(s); val n = m?.groupValues?.get(1)?.toIntOrNull() ?: 30; val secs = if (m != null && m.groupValues[2].startsWith("m")) n * 60 else n
        return mapOf("side" to if (Regex("""\blast\b|\bthe end\b""").containsMatchIn(s)) "last" else "first", "secs" to maxOf(1, secs).toString())
    }

    /** A step's settings from the person's own words: what the watermark says, the exact size, the length. */
    private fun settle(step: Step, ask: String, s: String): Step = when (step.block) {
        Block.WATERMARK -> saying(ask)?.let { step.copy(settings = step.settings + ("text" to it)) } ?: step
        Block.RESIZE_PHOTO -> Regex("""\b(\d{2,4}) ?(?:x|×|by) ?(\d{2,4})\b""").find(s)?.let { m -> val (w, h) = m.destructured; step.copy(settings = step.settings + ("size" to if (w == "35" && h == "45") "413x531" else "${w}x$h")) } ?: step
        Block.VIDEO_TRIM -> if (LONG.containsMatchIn(s)) step.copy(settings = step.settings + trim(s)) else step
        else -> step
    }

    /** A step with everything the sentence says about it: how small, which pages, which language. */
    fun filled(s: String, ask: String, step: Step): Step {
        val st = step.copy(settings = defaults(step.block) + step.settings); val mb = Regex("""\b(\d+(?:\.\d+)?) ?(mb|megabytes?|kb)\b""").find(s)?.let { (it.groupValues[1].toDoubleOrNull() ?: return@let null) / if (it.groupValues[2] == "kb") 1000.0 else 1.0 }
        return when (step.block) {
            Block.SHRINK -> mb?.let { st.copy(settings = st.settings + ("mb" to it.toString())) } ?: st
            Block.VIDEO_SHRINK, Block.PDF_SHRINK -> mb?.let { st.copy(settings = st.settings + ("mb" to maxOf(1, it.toInt()).toString())) } ?: st
            Block.TRANSLATE -> PlanReader.language(s)?.let { st.copy(settings = st.settings + ("to" to it)) } ?: st
            Block.PDF_PAGES -> PlanReader.pages(s)?.let { st.copy(settings = st.settings + ("pages" to it)) } ?: st
            else -> settle(st, ask, s)
        }
    }

    /** The words after "saying", "that says", "with the words", or in quotes. */
    fun saying(ask: String): String? {
        for (p in listOf("[\"\u201C]([^\"\u201D]{2,60})[\"\u201D]", """(?i)\b(?:saying|that says|which says|says|that reads|with the words?|with the text)\s+(.{2,60}?)(?=\s+(?:and|then|so|before|on|to)\b|[,.;]|$)""", """\b(?:write|put|print)\s+([A-Z][A-Z ]{2,40}?)\s+(?:across|on|over)\b""")) {
            val w = Regex(p).find(ask)?.groupValues?.get(1)?.trim()
            if (!w.isNullOrEmpty()) return w.replaceFirstChar { it.uppercase() }
        }
        return null
    }

    /** Things people ask for that no step can do yet, said as the person would. */
    private val notYet = listOf(
        "adding music" to """\b(?:add|put|with) (?:some |my |a )?(?:background )?(?:music|song)\b""",
        "joining videos" to """\b(?:join|merge|combine|stitch) (?:\w+ ){0,3}(?:videos|clips?)\b""",
        "removing a person or an object" to """\b(?:remove|erase|delete|take out) (?:the |a |that |this )?(?:person|people|man|woman|object|stranger|photobomb\w*|wire|pole)""",
        "swapping or changing a face" to """\b(?:face ?swap|swap (?:the |our |my )?faces?|(?:make |get )?(?:me|him|her|my (?:face|skin|\w+)|(?:his|her|the) face) (?:look )?(?:\w+ )?(?:older|younger|thinner|slimmer|prettier)|add a (?:beard|moustache|mustache|hat))\b""",
        "renaming files" to """\brename\b""", "adding page numbers" to """\bpage numbers?\b.{0,16}\b(?:to|on|in|onto)\b|\bnumber (?:the |my |all |all the |its )?pages\b|\bpage numbers?\b""",
        "an MP3 file (you get an M4A, which plays almost everywhere)" to """\bmp3\b""",
        "printing" to """\bprint (?:out )?(?:it|them|this|the|my|these|\d+)\b(?!.{0,24}\bacross\b)""",
        "making a phone call" to """\b(?:call|phone|ring) (?:my|the|him|her|them)\b""",
        "posting by itself" to """\b(?:automatically|auto) ?-?(?:post|upload|publish)""",
        "saving to a cloud service" to """\b(?:upload|save|send|copy) (?:it |them |this )?(?:in|on|to) (?:my )?(?:dropbox|google drive|onedrive|notion|slack)\b""",
        "copying a person's voice" to """\bclone (?:my|a|the) voice\b""")
    /** Jobs that are the whole request: with them out, nothing useful is left to build. */
    private val whole = listOf("renaming files", "adding page numbers", "making a phone call")
    fun hopeless(s: String) = whole.any { it in beyond(s) }
    /** The sentence without those jobs. */
    fun without(s: String): String = notYet.filter { it.first in whole }.fold(s) { t, (_, p) -> Regex(p).replace(t, " ") }.replace(Regex(" +"), " ")
    fun beyond(s: String): List<String> = notYet.filter { Regex(it.second).containsMatchIn(s) }.map { it.first }
}

/** Whether a request is really a job for one of Tenzy's own tools, and which. */
object PlanCheck {
    class BuiltIn(val route: String)

    private class Full(val route: String, vararg val ideas: String)
    /** Whole ideas, not single words, so something the steps can do ("make a gif from my video") never lands here. First match wins. */
    private val full = listOf(
        Full("pdfsign", """^ (?:please |i (?:need|want) to )?sign\b.*\bpdf\b(?!.*\b(?:photo|picture)\b)""", """\bsign(?:ing|ed)? (?:a |the |my |this |that )?(?:\w+ )?pdf\b""", """\bsign (?:a |the |my |this )?(?:contract|lease|agreement|document)\b(?!.{0,20}photo)""", """\bmy signature on (?:a |the |this )?(?:pdf|document|contract)\b"""),
        Full("pdfredact", """\b(?:black|blank|block) ?out\b.{0,40}\bpdf\b""", """\b(?:redact|hide|cover|remove)\b.{0,40}\b(?:names?|numbers?|details?|address\w*|words?)\b.{0,20}\bpdf\b""", """\bredact (?:a |the |my |this )?(?:pdf|document|contract)\b"""),
        Full("pdfprotect", """\b(?:from|stop|prevent|block|no|against|without)\b.{0,20}\b(?:print(?:ing|ed)?)\b.{0,16}\bpdf\b""", """\bpdf\b.{0,24}\b(?:from|stop|prevent|block|no|against|can'?t|cannot|nobody can)\b.{0,16}\b(?:be )?print(?:ing|ed)?\b"""),
        Full("pdfform", """\bfill (?:in|out)\b.{0,30}\b(?:forms?|application)\b""", """\bfill (?:in |out )?(?:a |the |my |this )?(?:\w+ )?(?:form|application)\b"""),
        Full("pdfannotate", """\b(?:highlight|underline|mark up|annotate|draw on)\b.{0,30}\bpdf\b"""),
        Full("pdfpages", """\b(?:rotate|reorder|re-order|rearrange)\b.{0,24}\b(?:pages?|pdf)\b""", """\b(?:delete|remove|drop|move|turn) (?:a |the |some |blank |two |one |these )*pages?\b"""),
        Full("pdfconvert", """\bpages? \d+ (?:as|into|to) (?:a |an )?(?:photo|picture|image|jpe?g|png)\b""", """\bpdfs? (?:\w+ ){0,2}(?:in)?to (?:a |an |separate |single )?(?:photos?|images?|pictures?|jpe?gs?|pngs?)\b""", """\b(?:take|get|pull|extract|save|rip) (?:all |out )*(?:the |its )?(?:pictures?|photos?|images?) (?:out of|from|in|inside|off) (?:\w+ ){0,2}pdf\b""", """\b(?:pages?|each page|every page) (?:of|from|in) (?:\w+ ){0,2}pdf (?:in|as|to|into|out as) (?:a |an |separate )?(?:photos?|images?|pictures?|jpe?gs?|pngs?)\b""", """\bpdf (?:in)?to (?:a |an )?(?:photos?|images?|pictures?|jpe?gs?|pngs?|word|docx?)\b"""),
        Full("ringtone", """\bringtones?\b""", """\b(?:notification|alarm) sound\b"""),
        Full("audioedit", """\b(?:trim|cut|remove|take out|get rid of)\b.{0,30}\b(?:silen\w+|pauses?|gaps?)\b""", """\b(?:trim|cut|shorten)\b.{0,34}\b(?:recording|voice memo|audio|song|podcast)\b"""),
        Full("audiocompress", """\b(?:shrink|compress|smaller|reduce)\b.{0,20}\b(?:recording|voice memo|audio|podcast)\b""", """\b(?:recording|voice memo|audio)\b.{0,20}\b(?:smaller|too big|under \d+)\b"""),
        Full("audiomix", """\b(?:join|merge|combine)\b.{0,20}\b(?:recordings?|voice memos?|songs?|audio)\b""", """\b(?:speed up|slow down|faster|slower)\b.{0,20}\b(?:recording|lecture|podcast|audio|songs?|music)\b""", """\b(?:recording|lecture|podcast|audio|songs?|music) (?:\w+ )?(?:faster|slower)\b"""),
        Full("audioclean", """\b(?:voices?|speech|words|sound) (?:\w+ )?(?:clearer|clear|easier to hear)\b.{0,20}\b(?:recording|audio|memo)\b""", """\b(?:clearer|clear up)\b.{0,24}\b(?:recording|audio|memo)\b""", """\b(?:louder|turn .{0,12}up|too quiet|even out the volume)\b.{0,24}(?:recording|voice|audio|memo)?""", """\b(?:noise|hiss|hum|background noise)\b.{0,24}\b(?:recording|voice|audio|memo)\b""", """\b(?:wind|background|fan|traffic|street|engine|crowd|static) noises?\b|\b(?:hiss|hum|static)\b""", """\bclean(?: up)? (?:a |my |the |this )?(?:recording|audio|voice memo)\b"""),
        Full("audiotags", """\b(?:rename|label|tag)\b.{0,16}\b(?:recordings?|voice memos?|songs?|audio)\b"""),
        Full("audioconvert", """\b(?:recording|audio|voice memo|song|m4a|wav|ogg)\b.{0,16}\b(?:to|into|as) (?:an? )?(?:m4a|wav|ogg|mp3)\b"""),
        Full("animate", """\b(?:photos?|pictures?|pics)\b.{0,24}\b(?:into|as|to) (?:a |an )?(?:slideshow |short )?(?:video|movie|film)\b""", """\b(?:make|create|build|into|as) (?:me )?(?:a )?slide ?show\b""", """\bslideshow (?:video|with (?:music|a song))\b""", """\bvideo (?:from|of|out of) (?:my |the |these )?(?:\w+ )?(?:photos|pictures)\b"""),
        Full("trailer", """\bmovie trailer\b""", """\btrailer (?:from|of|for) my\b"""),
        Full("beatreel", """\bto the beat\b""", """\bbeat (?:reel|sync)\b"""),
        Full("billsplit", """\bsplit (?:a |the |our |this )?(?:bill|check|cheque|receipt|dinner|cost)\b""", """\bwho owes (?:what|me|who)\b""", """\bdivide (?:a |the )?(?:bill|check|cost)\b"""),
        Full("zipmaker", """\bzip (?:up |file|these|this|my|the|them|a|folder|\w+ (?:and|to))""", """\b(?:make|into|in|as) (?:a |one )?zip\b"""),
        Full("pricecheck", """\bcompare\b.{0,16}\bprices?\b""", """\bwhich (?:one |pack |box )?is (?:cheaper|better value)\b(?!.{0,40}photo)"""),
        Full("cleanup", """\b(?:find|delete|remove)\b.{0,16}\b(?:blurry|duplicate|similar|identical|double)\b.{0,12}\b(?:photos?|pictures?|videos?|screenshots?)\b""", """\bfree up (?:some )?(?:space|storage)\b""", """\bstorage (?:is )?full\b""", """\bphone is full\b""", """\bout of storage\b""", """\bduplicate (?:photos|pictures|videos)\b""", """\bclean up my (?:phone|photos)\b""", """\bdelete duplicates\b"""),
        Full("scrubber", """\b(?:hide|blur|cover|censor|pixelate|mask)\b.{0,30}\b(?:faces?|plates?|people|names?|address)\b.{0,16}\b(?:video|clip|movie|footage)\b""", """\b(?:video|clip|movie|footage)\b.{0,20}\b(?:hide|blur|cover|censor|pixelate)\b.{0,16}\b(?:faces?|plates?|people)\b"""),
        Full("cleanup", """\b(?:delete|clear out|get rid of|bin|trash) (?:all )?(?:my |the )?(?:old|blurry|bad|duplicate|extra|unwanted) (?:photos|pictures|videos|screenshots|files)\b"""),
        Full("stitch", """\bone (?:\w+ )?(?:long|tall|single|big) (?:picture|image|photo|screenshot)\b.{0,30}\bscreenshots?\b""", """\bscreenshots?\b.{0,20}\b(?:in)?to (?:one|a) (?:\w+ )?(?:long|tall|single|big)?\b ?(?:picture|image|photo|screenshot)\b"""),
        Full("pdfpages", """\bwithout (?:the |its )?(?:first|last) (?:\w+ )?pages?\b""", """\b(?:revers\w*|chang\w*|rearrang\w*|flip|swap|mix)\b.{0,16}\b(?:order|pages)\b""", """^(?!.*\b(?:pdfs?|photos?|scans?)\b).*\bpages? \d+(?: ?(?:to|-|through|and|,) ?\d+)?\b"""),
        Full("docs", """\b(?:scan|scanned|crooked|page|paper|letter)\b.{0,40}\bsearchable\b"""),
        Full("docs", """\b(?:photos?|pictures?|scans?|notes)\b.{0,40}\bpdf\b.{0,16}\b(?:real|selectable|copyable) (?:text|words)\b"""),
        Full("pdfsearchable", """\b(?:real|selectable|copyable) (?:text|words)\b""", """\bsearchable\b"""),
        Full("stitch", """\blong screenshot\b""", """\b(?:stitch|join|combine) (?:my |the |these )?screenshots\b"""),
        Full("vault", """\b(?:hide|lock) (?:away |up )?(?:my |some |private |these |those |all |the |our )*(?:photos|pictures|videos)\b(?!.{0,20}\b(?:faces?|pdf|password)\b)""", """\b(?:private|secret) (?:photos|album)\b""", """\block away\b"""),
        Full("contacts", """\b(?:back ?up|backed up|export|copy of|save all|send) (?:all )?(?:my |the )?contacts\b""", """\bcontacts\b.{0,24}\bback(?:ed)? ?up\b""", """\bduplicate contacts\b"""),
        Full("invoice", """\b(?:make|create|send|write|raise) (?:an? |my )?(?:invoice|quote)\b""", """\b(?:invoice|bill) (?:my |a |the )?client\b"""),
        Full("mileage", """\bmileage\b""", """\bmiles i dr[oi]ve\b""", """\b(?:log|track) my (?:drives|miles)\b"""),
        Full("measure", """\bmeasure (?:a |the |my |this )""", """\btape measure\b"""),
        Full("parked", """\bwhere i(?:'ve)? parked\b""", """\bfind my car\b"""),
        Full("gpsdash", """\b(?:send|share|text) (?:my|our) (?:live |current |exact )?location\b""", """\bspeedometer\b""", """\bhow fast am i\b"""),
        Full("inventory", """\bhome inventory\b""", """\blist (?:my belongings|what i own)\b"""),
        Full("accident", """\bcar (?:accident|crash)\b""", """\baccident report\b"""),
        Full("parksign", """\bcan i park\b""", """\bparking sign\b"""),
        Full("terms", """\b(?:anything|something|what'?s) (?:bad|wrong|hidden|risky|fishy|dodgy|unfair|to worry about)\b.{0,24}\b(?:contract|agreement|lease|terms|policy|letter)\b""", """\bterms of (?:service|use)\b""", """\bprivacy policy\b""", """\bwhat am i agreeing\b""", """\bfine print\b"""),
        Full("ask", """\b(?:how much|what) (?:did|have) i (?:spen[dt]|paid|pay)\b""", """\bwhat (?:did|have) i (?:buy|bought)\b"""),
        Full("textstudio", """^(?!.*(?:\b(?:and|then)\b|,)).*\b(?:fix|correct|check) (?:\w+ ){0,2}(?:grammar|spelling|typos?|punctuation)\b""", """\b(?:grammar|spelling|typos?)\b.*\b(?:don'?t|without|not) chang\w*""", """^ (?:please |help me )?(?:answer|reply to|respond to)\b.*\b(?:e-?mail|message|text|letter)\b"""),
        Full("texttools", """\b(?:all |in |to |into )?(?:capitals|capital letters|all caps|upper ?case|lower ?case|title case)\b""", """\b(?:count|how many) (?:the |all the )?(?:words|characters|letters)\b""", """\bword count\b"""),
        Full("video", """\b(?:video|clip|movie)\b.{0,24}\b(?:start|begin|end|stop|finish)s? (?:at|from)\b""", """\b(?:start|begin|end|stop) (?:my |the |this )?(?:video|clip|movie) (?:at|from)\b"""),
        Full("subfinder", """\bsubscriptions?\b""", """\brecurring charges\b"""),
        Full("fixit", """\bwarning light\b""", """\berror code\b""", """\bhow do i fix\b""", """\bremove a stain\b""", """\blaundry symbol\b"""),
        Full("findphone", """\b(?:find|lost) my phone\b""", """\bwhistle\b"""),
        Full("flashlight", """\bflashlight\b""", """\btorch\b"""),
        Full("receipts", """\bwarrant(?:y|ies)\b"""),
        Full("pricewatch", """\bprice drops?\b""", """\bwhen the price\b""", """\b(?:track|watch) (?:the|a) price\b""", """\bgoes on sale\b"""),
        Full("audiolab", """\btune my\b""", """\bguitar tuner\b""", """\btest my speakers\b"""),
        Full("brief", """\bmorning (?:summary|briefing)\b"""),
        Full("memory", """\b(?:find|search) (?:a |the |my |that )?photos?\b(?! (?:of|to) (?:me|text))"""),
        Full("thinking", """\bhelp me decide\b""", """\bpros and cons\b""", """\bweigh my options\b"""),
        Full("untangle", """\bplan my day\b""", """\borgani[sz]e my day\b"""),
        Full("shrinkvideos", """\bshrink (?:all )?my (?:big|biggest|largest) videos\b"""),
    )
    val routes: List<String> get() = full.map { it.route }
    /** The tool that does this better than any steps could. Null when a tool of your own is the right answer. */
    fun builtIn(ask: String): BuiltIn? {
        val s = " " + PlannerWords.tidy(PlanReader.english(ask)).replace("\u2019", "'") + " "
        return full.firstOrNull { f -> f.ideas.any { Regex(it).containsMatchIn(s) } }?.let { BuiltIn(it.route) }
    }
}

package com.handytools.app.tools.builder

/**
 * "Describe it", the bar a plan has to clear before it's shown (23 Dec: three fresh sets of 40 sentences each came out about 28 right, because with
 * no real match the nearest tool was built anyway). A plan stands only when what it starts from is what was named, and every step has words in the
 * sentence that ask for it. Otherwise nothing is built and that is said: "can't" is better than the wrong tool. Pure, tested.
 */
object PlanProof {
    private const val PHOTO = """(?:photos?|pictures?|images?|pics?|selfies?|screenshots?|snaps?|scans?|heic|jpe?gs?|pngs?|receipts?|posters?|flyers?|whiteboards?|labels?|signs?|menus?)"""
    private const val VIDEO = """(?:videos?|clips?|movies?|films?|footage)"""
    private const val AUDIO = """(?:recordings?|voice ?mails?|voice (?:memos?|messages?|notes?)|audio(?: files?)?|podcasts?|songs?|lectures?)"""
    private const val PDF = """pdfs?"""
    private const val ZIP = """zips?(?: files?)?"""

    /** What the sentence gives, not what it wants to get: "turn this pdf into photos" gives a PDF. "zip" stands for what no step opens. */
    fun given(s0: String): String? {
        var s = " ${s0.lowercase()} "
        val any = "(?:$PHOTO|$VIDEO|$AUDIO|$PDF|$ZIP)"
        s = s.replace(Regex("""\b(?:in)?to (?:(?:a|an|one|my|single|separate|the) )?(?:\w+ )?$any\b|\bas (?:(?:a|an|one|single|separate) )?(?:\w+ )?$any\b"""), " ")
        s = s.replace(Regex("""\b(?:make|create|build|get|give|want|need|save|send|add)(?: me)? (?:a|an|one|some) (?:\w+ )?$any\b"""), " ")
        s = s.replace(Regex("""\b(?:and|then) (?:zip|pdf) (?:it|them)\b|\bin (?:a|one) (?:$PDF|$ZIP|$VIDEO)\b|\bon (?:my|the|a) $VIDEO call\b"""), " ")
        // The sound of a video, a live photo and "make it a pdf" are about the video, the clip in it, and the photo.
        s = s.replace(Regex("""\b(?:it|them) (?:in)?(?:to )?(?:a |an |one )?$PDF\b|\bas (?:\w+ )?$PDF\b|\b$PDF (?:of|from|with|con|avec|mit|com) (?:my|the|a|an|these|this|\w+)\b"""), " ").replace(Regex("""\blive photos?\b"""), " video ")
        if (Regex("""\b$VIDEO\b""").containsMatchIn(s)) s = s.replace(Regex("""\b(?:audio|lectures?|recordings?|podcasts?|pictures?|photos?|images?|stills?|songs?)\b"""), " ")
        return listOf("photo" to PHOTO, "video" to VIDEO, "audio" to AUDIO, "pdf" to PDF, "zip" to ZIP)
            .mapNotNull { (k, p) -> Regex("""\b$p\b""").find(s)?.let { k to it.range.first } }.minByOrNull { it.second }?.first
    }

    private const val SMALL = """\b(?:shrink\w*|small\w*|compress\w*|reduc\w*|less space|light(?:er)?|too (?:big|large|heavy)|under|below|max\w*|fits? (?:in|on|under|into|for)|(?:to|file|smaller|less) size|size limit|e-?mail\w*|whats ?app|send\w*|\d+ ?(?:mb|kb|megabytes?|kilobytes?))\b"""
    private const val WORDS = """\b(?:text|words?|wording|writing|read\w*|copy|type\w*|says?|said|written|writ\w*|ocr|extract\w*|transcri\w*|notes?|list\w*|translat\w*|summar\w*|gist|points?|tasks?|to-?do\w*|contacts?|calendar|events?|appointments?|expenses?|excel|spread ?sheets?|sheets?|csv|tables?|scam\w*|phishing|legit\w*|safe|fake|links?|e-?mails?|phones?|numbers?|address\w*|details?|prices?|deal|cheap\w*|totals?|return\w*|qr|codes?|wi-?fi|aloud|out loud|listen|hear|speech|audio|rewrit\w*|formal|reply|menus?|letters?|receipts?|signs?|labels?|remind\w*|bills?|paid|spen[dt]\w*|cost\w*|save|log|track\w*|keep|pull|what|who)\b"""
    /** The words that ask for each step. A step that only fetches the words for the next one is asked for by that one. */
    private val asks: Map<Block, String> = mapOf(
        Block.SHRINK to SMALL, Block.PDF_SHRINK to SMALL, Block.VIDEO_SHRINK to SMALL,
        Block.READ_TEXT to WORDS, Block.PDF_TEXT to WORDS, Block.SPEECH_TEXT to """\b(?:text|words?|wording|writ\w*|typed?|typing|said|says?|say|transcri\w*|notes?|read\w*|minutes|captions?|subtitles?|what|who|spell\w*|dictat\w*|(?:in)?to (?:a |an )?(?:\w+ )?(?:letter|document|essay|e-?mail))\b""", Block.PAGE_TEXT to WORDS,
        Block.PHOTO_PDF to """\bpdfs?\b""", Block.TEXT_PDF to """\bpdfs?\b""",
        Block.STRIP_LOCATION to """\b(?:locations?|gps|metadata|exif|geo ?-?tags?|where|private\w*|privacy|safe\w*|post\w*|share|sharing|online|instagram|facebook|social|gifs?)\b""",
        Block.HIDE_SENSITIVE to """\b(?:hid\w*|blur\w*|cover\w*|black(?:ed)? out|blank out|redact\w*|censor\w*|pixel\w*|mask\w*|obscur\w*|private|anonym\w*|personal|sensitive|identity|safe\w*|remov\w*|protect\w*|paint out)\b""",
        Block.EMOJI_FACES to """\b(?:emojis?|smile?ys?|faces?)\b""",
        Block.CONVERT to """\b(?:convert\w*|jpe?gs?|pngs?|webp|heic|format|windows|pc|open)\b""",
        Block.WATERMARK to """\b(?:watermark\w*|copyright|name|across|stamp\w*|saying|write|sold|draft|sample|paid|verification|words|text|initials|handle|both sides|two sides)\b""",
        Block.STAMP to """\b(?:sign\w*|stamp\w*|initial\w*)\b""",
        Block.RESIZE_PHOTO to """\b(?:pixels?|px|resiz\w*|square|crop\w*|dimensions?|size|\d{2,4} ?(?:x|×|by) ?\d{2,4}|sell\w*|product|portal|upload|form|passport|visa|wide|tall|smaller|bigger|instagram)\b""",
        Block.ENHANCE to """\b(?:enhanc\w*|bright\w*|sharp\w*|clear\w*|better|improv\w*|dull|dark|flat|quality|fix\w*|light|crisp\w*|blurry|vivid|colou?rs?|sell\w*|professional|pro|cool|amazing|stunning|nice\w*|good|great|old|faded|restore|beautiful\w*|touch ?-?up)\b""",
        Block.CUTOUT to """\b(?:cut\w*|background|isolat\w*|transparent|stickers?|sell\w*|product)\b""",
        Block.STICKER to """\bstickers?\b""", Block.PASSPORT_PHOTO to """\b(?:passport|visa|id|licen[cs]e|headshot)\b""",
        Block.MEME to """\b(?:memes?|captions?|funny|top|bottom|text)\b""", Block.EMOJI_MOSAIC to """\bemojis?\b""",
        Block.ART_FILTER to """\b(?:sketch\w*|comic\w*|cartoon\w*|paint\w*|draw\w*|pencil|pop ?art|black[- ]?and[- ]?white|gr[ae]y ?scale|mono\w*|noir|art\w*|anime|water ?colou?r|b&w|bw|filter|vintage|retro|old|old-fashioned|aged)\b""",
        Block.DESCRIBE to """\b(?:describ\w*|explain\w*|what|tell me|who|see|shows?)\b""", Block.IDENTIFY to """\b(?:identif\w*|what|which|name|kind|type|breed|species|tell me|recogni[sz]e|plant|poison\w*|edible|safe)\b""",
        Block.READ_CODE to """\b(?:qr|bar ?codes?|codes?)\b""", Block.MAKE_QR to """\b(?:qr|codes?)\b""", Block.WIFI_QR to """\b(?:wi-?fi|network|router|guests?)\b""", Block.CONTACT_QR to """\b(?:qr|codes?|contact|card)\b""",
        Block.VIDEO_STILL to """\b(?:stills?|frames?|thumbnails?|photos?|pictures?|images?|screenshot|cover)\b""",
        Block.VIDEO_MUTE to """\b(?:mut\w*|silen\w*|sound|audio|noise|quiet|music|voice)\b""", Block.VIDEO_AUDIO to """\b(?:sound|audio|music|mp3|m4a|song|voice|speech|said|says?|text|words|transcri\w*|summar\w*|notes?|listen|ringtone|translat\w*|minutes|captions?|what|write|written)\b""",
        Block.VIDEO_TRIM to """\b(?:trim\w*|cut\w*|short\w*|first|last|start|end|seconds?|secs?|minutes?|mins?|chop\w*|clip\w*|stor(?:y|ies)|reels?|status|length|keep)\b""",
        Block.VIDEO_GIF to """\bgifs?\b""", Block.VIDEO_LOOP to """\b(?:boomerang|loop\w*|revers\w*|backwards?|rewind|back and forth|forwards? and back)\b""",
        Block.VIDEO_ROTATE to """\b(?:rotat\w*|turn\w*|sideways|upside|flip\w*|right way|wrong way|straight\w*|tilt\w*)\b""",
        Block.VIDEO_VERTICAL to """\b(?:vertical\w*|portrait|tall|9:16|stor(?:y|ies)|reels?|tiktok|shorts?|status|phone|upright|crop\w*)\b""",
        Block.VIDEO_CAPTIONS to """\b(?:caption\w*|sub-?titles?|subbed|words|text|what .{0,20}sa(?:id|y\w*))\b""",
        Block.VIDEO_SPEED to """\b(?:slow\w*|speed\w*|sped|fast\w*|quick\w*|time ?-?lapse|half|double|\d+(?:[.,]\d+)? ?x)\b""",
        Block.VIDEO_CELEBRATE to """\b(?:celebrat\w*|birthday|christmas|new year|diwali|eid|holi|wedding|anniversary|easter|halloween|valentine\w*|snow|fireworks|confetti|greeting|hanukkah|thanksgiving|party|decorat\w*|congrat\w*|graduat\w*|festival|merry|happy)\b""",
        Block.POST_TO to """\b(?:post\w*|upload\w*|publish\w*|share\w*|tiktok|reels?|instagram|insta|youtube|shorts|facebook|snapchat|twitter|status|stor(?:y|ies)|social|ready)\b""",
        Block.VOICE_CHANGE to """\b(?:voice|sound\w*|chipmunk|robot|deep\w*|giant|squeaky|funny|scary|monster|alien|radio|high|low)\b""",
        Block.PDF_LOCK to """\b(?:lock\w*|passwords?|protect\w*|encrypt\w*|secur\w*|private|copy\w*|confidential|only|nobody)\b""",
        Block.PDF_PAGES to """\b(?:pages?|join\w*|merg\w*|combin\w*|together|into one|one pdf|single|put|add\w*|stitch\w*|attach\w*)\b""",
        Block.TRANSLATE to """\b(?:translat\w*|english|spanish|french|german|italian|portuguese|hindi|japanese|chinese|arabic|russian|korean|dutch|polish|turkish|greek|ukrainian|indonesian|vietnamese|thai|swedish|language|foreign|understand)\b""",
        Block.SUMMARIZE to """\b(?:summar\w*|short\w*|gist|points?|tl;?dr|brief\w*|sum|boil|sentences?|minutes|main|quick\w*|long|explain\w*|condens\w*)\b""",
        Block.REWRITE to """\b(?:rewrit\w*|re-?word\w*|rephras\w*|formal\w*|polite\w*|friendl\w*|professional\w*|short\w*|clear\w*|better|nice\w*|improv\w*|spelling|grammar|typos?|fix\w*|tone|sound\w*|reply|answer|kind\w*|warm\w*|firm\w*|casual)\b""",
        Block.CLEAN_TEXT to """\b(?:tid\w*|clean\w*|spac\w*|blank|lines?|duplicat\w*|repeat\w*|dedupe|neat\w*|format\w*|mess\w*)\b""",
        Block.CLEAN_LINKS to """\b(?:links?|url|track\w*)\b""",
        Block.READ_ALOUD to """\b(?:aloud|out loud|loud|listen\w*|hear\w*|read|audio|speech|speak\w*|say\w*|voice|mp3|podcast|spoken|audio ?books?|recording)\b""",
        Block.SCAM_CHECK to """\b(?:scam\w*|phish\w*|legit\w*|safe|fake|fraud\w*|suspicious|real|trust\w*|genuine|spam|really|believe|check)\b""",
        Block.CALENDAR_EVENT to """\b(?:calendar|events?|appointments?|dates?|schedule|flyer|invit\w*|remind\w*|concert)\b""",
        Block.BUSINESS_CARD to """\b(?:contacts?|cards?|vcard|phone ?book|address book|signature)\b""", Block.ACTION_ITEMS to """\b(?:tasks?|to-?dos?|to do|action\w*|who|jobs|check ?lists?|homework|need to do)\b""",
        Block.PULL_DETAILS to """\b(?:links?|e-?mails?|phones?|numbers?|address\w*|contact|details?|websites?)\b""", Block.MAKE_TABLE to """\b(?:tables?|spread ?sheets?|excel|csv|sheets?|columns?|rows?|google sheets)\b""",
        Block.EXPENSE_ROW to """\b(?:expens\w*|receipts?|spread ?sheets?|excel|sheets?|csv|log|track\w*|ledger|rows?|book ?keep\w*|spen[dt]\w*|budget)\b""", Block.ADD_TO_LIST to """\b(?:expens\w*|list\w*|add\w*|log|track\w*|sheets?|spread ?sheets?|excel|csv|running|month\w*|ledger|rows?|book ?keep\w*|keep|save|receipts?)\b""",
        Block.PULL_RECEIPT to """\b(?:receipts?|totals?|items?|bought|bill|invoice|spen[dt]\w*|paid)\b""", Block.RETURN_BY to """\b(?:return\w*|refund|take (?:it )?back|send (?:it )?back)\b""",
        Block.PRICE_COMPARE to """\b(?:compar\w*|prices?|deals?|value|cheap\w*|unit|worth)\b(?! .{0,8}print)""", Block.CHAT_LINK to """\b(?:whats ?app|chat|number)\b""")

    /** Words that can only mean one job. Said, and no such step in the plan: that part is named. */
    private val only: List<Pair<String, Set<Block>>> = listOf(
        """\btranslat\w*""" to setOf(Block.TRANSLATE), """\bsummar\w*""" to setOf(Block.SUMMARIZE), """\bpasswords?\b|\bencrypt\w*""" to setOf(Block.PDF_LOCK, Block.WIFI_QR),
        """\bwatermark\w*""" to setOf(Block.WATERMARK), """\bstickers?\b""" to setOf(Block.STICKER), """\bgifs?\b""" to setOf(Block.VIDEO_GIF, Block.VIDEO_LOOP, Block.STRIP_LOCATION), """\b(?:captions?|subtitles?)\b""" to setOf(Block.VIDEO_CAPTIONS, Block.MEME),
        """\b(?:sharp|sharper|sharpen|crisper|brighter|brighten|less blurry)\b""" to setOf(Block.ENHANCE), """\b(?:louder|quieter|bigger|larger|longer|darker|older|younger|thinner|heavier|taller|wider|cheaper)\b(?! than)""" to setOf(Block.PRICE_COMPARE, Block.VIDEO_VERTICAL), """\bsame size\b""" to setOf(Block.RESIZE_PHOTO),
        """\bmut(?:e|ed|ing)\b""" to setOf(Block.VIDEO_MUTE), """\bqr\b""" to setOf(Block.READ_CODE, Block.MAKE_QR, Block.WIFI_QR, Block.CONTACT_QR), """\b(?:out loud|aloud)\b""" to setOf(Block.READ_ALOUD),
        """\b(?:blur|hide|redact|censor|pixelate)\b""" to setOf(Block.HIDE_SENSITIVE, Block.EMOJI_FACES, Block.STRIP_LOCATION), """\b(?:rotate|flip)\b""" to setOf(Block.VIDEO_ROTATE), """\b(?:compress|shrink)\b""" to setOf(Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK, Block.RESIZE_PHOTO, Block.POST_TO),
        """\b(?:gps|location)\b""" to setOf(Block.STRIP_LOCATION, Block.VIDEO_SHRINK, Block.SHRINK), """\bblack[- ]?and[- ]?white\b""" to setOf(Block.ART_FILTER), """\bscam\b""" to setOf(Block.SCAM_CHECK), """\bcalendar\b""" to setOf(Block.CALENDAR_EVENT, Block.RETURN_BY, Block.ACTION_ITEMS, Block.READ_TEXT))
    private val texts = setOf(Block.READ_TEXT, Block.PDF_TEXT, Block.SPEECH_TEXT, Block.PAGE_TEXT, Block.DESCRIBE, Block.READ_CODE)
    private val small = setOf(Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK, Block.RESIZE_PHOTO, Block.POST_TO, Block.VIDEO_TRIM, Block.SUMMARIZE)
    /** What an order's first word can lead to (23 Dec: "sort my photos by size" was a shrink, because of the word size). A word not here is an order nothing answers to. */
    private val verbs: Map<String, Set<Block>> = listOf<Pair<String, Set<Block>>>(
        "shrink compress reduce minimize squash downsize lighten" to small, "resize scale" to small, "mute silence" to setOf(Block.VIDEO_MUTE), "hide blur cover redact censor pixelate mask black obscure anonymize" to setOf(Block.HIDE_SENSITIVE, Block.EMOJI_FACES, Block.STRIP_LOCATION),
        "translate" to setOf(Block.TRANSLATE), "summarize summarise condense sum" to setOf(Block.SUMMARIZE), "shorten" to setOf(Block.SUMMARIZE, Block.REWRITE, Block.VIDEO_TRIM), "rewrite reword rephrase polish proofread" to setOf(Block.REWRITE), "reply respond answer" to setOf(Block.REWRITE),
        "transcribe" to texts, "read" to texts + setOf(Block.READ_ALOUD), "write type" to texts + setOf(Block.WATERMARK, Block.MEME, Block.VIDEO_CAPTIONS, Block.REWRITE), "copy" to texts + setOf(Block.CLEAN_TEXT, Block.STRIP_LOCATION), "listen hear speak" to setOf(Block.READ_ALOUD),
        "lock protect encrypt secure" to setOf(Block.PDF_LOCK), "sign initial" to setOf(Block.STAMP), "stamp mark label" to setOf(Block.STAMP, Block.WATERMARK, Block.PDF_LOCK), "watermark" to setOf(Block.WATERMARK), "rotate flip" to setOf(Block.VIDEO_ROTATE),
        "crop" to setOf(Block.RESIZE_PHOTO, Block.VIDEO_VERTICAL, Block.CUTOUT, Block.PASSPORT_PHOTO), "trim chop" to setOf(Block.VIDEO_TRIM), "cut" to setOf(Block.VIDEO_TRIM, Block.CUTOUT, Block.STICKER), "isolate" to setOf(Block.CUTOUT), "enhance sharpen brighten improve restore" to setOf(Block.ENHANCE, Block.REWRITE),
        "fix" to setOf(Block.ENHANCE, Block.REWRITE, Block.VIDEO_ROTATE, Block.CLEAN_TEXT), "clean tidy" to setOf(Block.CLEAN_TEXT, Block.CLEAN_LINKS, Block.ENHANCE, Block.CUTOUT), "slow speed" to setOf(Block.VIDEO_SPEED), "caption subtitle" to setOf(Block.VIDEO_CAPTIONS, Block.MEME), "reverse loop" to setOf(Block.VIDEO_LOOP),
        "describe explain" to setOf(Block.DESCRIBE, Block.IDENTIFY, Block.SUMMARIZE, Block.SCAM_CHECK), "identify recognize recognise" to setOf(Block.IDENTIFY), "scan" to texts + setOf(Block.PHOTO_PDF), "check" to setOf(Block.SCAM_CHECK, Block.PRICE_COMPARE), "compare" to setOf(Block.PRICE_COMPARE),
        "join merge combine" to setOf(Block.PDF_PAGES, Block.PHOTO_PDF, Block.STRIP_LOCATION, Block.WATERMARK), "split" to setOf(Block.PDF_PAGES), "extract grab pull rip" to texts + setOf(Block.VIDEO_AUDIO, Block.VIDEO_STILL, Block.PULL_DETAILS, Block.MAKE_TABLE, Block.PDF_PAGES, Block.PULL_RECEIPT, Block.BUSINESS_CARD),
        "list find" to texts + setOf(Block.PULL_DETAILS, Block.ACTION_ITEMS, Block.PULL_RECEIPT, Block.IDENTIFY), "log track record file" to setOf(Block.EXPENSE_ROW, Block.ADD_TO_LIST, Block.CLEAN_LINKS), "decorate celebrate" to setOf(Block.VIDEO_CELEBRATE),
        "draw sketch paint" to setOf(Block.ART_FILTER), "convert" to setOf(Block.CONVERT, Block.PHOTO_PDF, Block.TEXT_PDF, Block.VIDEO_GIF, Block.VIDEO_AUDIO, Block.VIDEO_LOOP, Block.MAKE_TABLE, Block.PDF_TEXT, Block.READ_TEXT, Block.SPEECH_TEXT, Block.READ_ALOUD, Block.ART_FILTER),
        "delete erase" to setOf(Block.STRIP_LOCATION, Block.CUTOUT, Block.VIDEO_MUTE, Block.CLEAN_TEXT, Block.CLEAN_LINKS, Block.HIDE_SENSITIVE),
        "sort order arrange group organize organise rename count measure calculate add_up fill play print call book buy pay open_app animate colorize dance sing repair" to emptySet()
    ).flatMap { (w, b) -> w.split(" ").map { it to b } }.toMap()
    private val lead = Regex("""^(?:please |can you |could you |would you |i (?:want|need|would like|'d like) (?:you )?(?:to )?|help me |let me |just |also |then |now |to |and )*(\w+)(?= (?:my|the|this|these|that|those|a|an|it|them|all|every|each|our|his|her|their|some|out|up|down|one|\w+s)\b)""")
    /** The steps a part's own verb can mean ("crop it"): empty when it's an order no step carries out, null when it isn't one we know. */
    fun leads(part: String): Set<Block>? = Regex("""\p{L}+""").findAll(part.lowercase()).firstNotNullOfOrNull { m -> verbs[m.value] ?: verbs[m.value.removeSuffix("ing")] ?: verbs[m.value.removeSuffix("ing") + "e"] }
    /** The order this part of a sentence gives is one that no step of [c] carries out. */
    fun undone(part: String, c: Chain): Boolean {
        val v = lead.find(part.trim())?.groupValues?.get(1) ?: return false
        val can = verbs[v] ?: return false
        return c.steps.none { it.block in can }
    }
    /** Steps in [c] that no word of the sentence asks for. */
    fun unasked(s: String, c: Chain): List<Block> { val t = " ${s.lowercase()} ".replace(Regex("""\bvoice (?:notes?|messages?|memos?)\b"""), " recording "); return c.steps.map { it.block }.filter { b -> asks[b]?.let { !Regex(it).containsMatchIn(t) } ?: false } }
    /** Is this one part of a sentence asking for a step of [c]? */
    /** The words that ask for [b], as a pattern; and whether [s] has any. */
    fun evidence(b: Block): String? = asks[b]
    fun supports(b: Block, s: String): Boolean = asks[b]?.let { Regex(it).containsMatchIn(" ${s.lowercase()} ") } ?: true
    fun covers(part: String, c: Chain): Boolean = c.steps.any { st -> asks[st.block]?.let { Regex(it).containsMatchIn(" ${part.lowercase()} ") } ?: false }

    /** It starts from something else than what was named. */
    fun otherThing(s: String, c: Chain): Boolean = when (given(s)) {
        "pdf" -> c.start != Kind.PDF; "video" -> c.start != Kind.VIDEO; "audio" -> c.start != Kind.AUDIO; "zip" -> true
        "photo" -> c.start == Kind.PDF || c.start == Kind.VIDEO || c.start == Kind.AUDIO
        else -> false
    }
    private val fetching = setOf(Block.READ_TEXT, Block.PDF_TEXT, Block.SPEECH_TEXT, Block.PAGE_TEXT, Block.VIDEO_AUDIO, Block.PHOTO_PDF)
    /** The plan with only the steps that were asked for; null when that leaves nothing, or it starts from something else: then it was only the nearest tool. */
    fun settle(s: String, c: Chain): Chain? {
        if (otherThing(s, c)) return null
        // A collage or a GIF of photos carries its own clean-up step: the setting is what was asked for.
        if (c.collage || c.gif || c.versus || c.flipbook) return c
        val no = unasked(s, c).toSet()
        val steps = c.steps.filterIndexed { i, st -> st.block !in no || st.block in fetching && c.steps.drop(i + 1).any { it.block !in no } }
        if (steps.isEmpty() && c.steps.isNotEmpty()) return null
        val kept = if (steps.size == c.steps.size) c else c.copy(steps = steps).takeIf { it.problem() == null && it.start == c.start } ?: return null
        return kept.takeIf { k -> k.steps.none { it.block == Block.PDF_PAGES && it.settings["pages"].isNullOrBlank() && !k.combine } }
    }
    /** "In one sentence" is one sentence. */
    fun counted(s: String, c: Chain): Chain {
        val words = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
        val m = Regex("""\b(\d{1,2}|${words.joinToString("|")}|a single) (?:\w+ )?(?:sentences?|lines?|points?|bullets?)\b""").find(" ${s.lowercase()} ") ?: return c
        val n = m.groupValues[1].toIntOrNull() ?: (words.indexOf(m.groupValues[1]) + 1).takeIf { it > 0 } ?: 1
        return c.copy(steps = c.steps.map { if (it.block == Block.SUMMARIZE) it.copy(settings = it.settings + ("sentences" to n.toString())) else it })
    }
    /** "Blur the faces" covers the faces and leaves the writing; "the account numbers" leaves the rest of the page to read. */
    fun covering(s: String, c: Chain): Chain {
        val i = c.steps.indexOfFirst { it.block == Block.HIDE_SENSITIVE }; if (i < 0 || c.steps[i].settings["what"] != null) return c
        val t = " ${s.lowercase()} "; fun said(p: String) = Regex("""\b(?:$p)\b""").containsMatchIn(t)
        val writing = said("plates?|names?|address\\w*|text|words?|writing|details?|personal|private|sensitive|everything|identity|info\\w*|anonym\\w*|safe\\w*|confidential")
        val numbers = said("(?:account|card|phone|id|bank|serial|reference|social security)? ?numbers?") && !said("number plates?")
        val what = if (writing) "all" else if (numbers || c.steps.drop(i + 1).any { it.block == Block.READ_TEXT }) "numbers" else if (said("faces?|people|kids?|eyes")) "faces" else return c
        return c.copy(steps = c.steps.mapIndexed { k, st -> if (k == i) st.copy(settings = st.settings + ("what" to what)) else st })
    }

    /** A word that can only mean one job, and that job isn't in the plan. */
    fun missed(s: String, c: Chain): Boolean { val t = " ${s.lowercase()} "; val has = c.steps.map { it.block }.toSet(); return only.any { (p, b) -> b.none { it in has } && Regex(p).containsMatchIn(t) } }
    private const val TONGUES = """(?:english|spanish|french|german|italian|portuguese|hindi|japanese|chinese|arabic|russian|korean|dutch|polish|turkish|greek|ukrainian|indonesian|vietnamese|thai|swedish)"""
    /** Conditions and extras a step can't carry, in the person's words: "in spanish", "except the total", "how to water it". */
    fun extras(s: String, c: Chain): List<String> {
        val t = " ${s.lowercase()} "; val has = c.steps.map { it.block }.toSet(); val out = ArrayList<String>()
        if (Block.TRANSLATE !in has) Regex("""\b(?:in|into|to)(?: an?)? $TONGUES\b""").find(t)?.let { m -> if (m.value.trim().startsWith("into") || !Regex("""\b(?:it'?s|is|are|was|written|letter|text|menu|sign) $""").containsMatchIn(t.substring(0, m.range.first))) out += m.value }
        // The order they should come in: they are taken as they were picked.
        Regex("""\b(?:newest|oldest|latest|earliest|largest|smallest|biggest|longest|shortest)(?: ones?)? (?:first|last)\b|\bin (?:alphabetical|date|reverse|chronological) order\b|\b(?:sorted|ordered|grouped) by \w+""").find(t)?.let { out += it.value }
        Regex("""\b(?:except|apart from|other than|all but|everything but)\b(?: \w+){1,5}""").find(t)?.let { out += it.value }
        Regex("""\bhow (?:to|much|many|long|often|do i|can i)\b(?: \w+){1,6}""").find(t)?.let { if (Block.PULL_RECEIPT !in has && Block.PRICE_COMPARE !in has) out += it.value }
        // The loop step makes a short GIF: the whole film backwards is something else.
        if (Block.VIDEO_LOOP in has && Regex("""\b(?:backwards?|revers\w*|rewind)\b""").containsMatchIn(t) && !Regex("""\b(?:gif|boomerang|loop\w*)\b""").containsMatchIn(t)) return listOf("the whole video backwards (you get a short GIF of the start)")
        for ((p, b) in only) if (b.none { it in has }) Regex("(?:\\w+ ){0,3}(?:$p)(?: \\w+){0,2}").find(t)?.let { m -> if (out.none { it.trim() in m.value || m.value.trim() in it }) out += m.value }
        return out.map { "“" + it.trim() + "”" }
    }
}

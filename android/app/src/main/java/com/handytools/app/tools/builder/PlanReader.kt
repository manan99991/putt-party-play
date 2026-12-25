package com.handytools.app.tools.builder

// The second reading of a "Describe it" request (22 Dec). The rules in ChainPlanner stop at the first word they know, so
// "read the text in this screenshot, summarise it and text it to my brother" was built from one word of it. This works out
// what the person starts from, every job they name, and puts the jobs in an order that works, joining kinds of things
// with the step that turns one into the other (a photo's words are read before they're translated). Pure, on the phone,
// for all nine languages. ChainPlanner uses it whenever the first plan misses a job it finds.
object PlanReader {
    enum class Source { photo, video, audio, pdf, web, text }
    class Reading(val source: Source, val said: Boolean, val jobs: List<Step>)

    // MARK: What they start from

    // Requests that can only be about a picture, whether or not they say so.
    private val aboutAPicture = """\bwhere (?:it|this|they|i|we) (?:was|were|is) taken\b|\b(?:what|which) (?:kind|type|sort|breed|species|plant|flower|bug|bird|tree|mushroom|dog|cat|insect|animal|fish)\b|\b(?:name|identify) (?:this|that)\b|\bis (?:this|that|it) (?:an? )?(?:poison\w*|edible|toxic)\b|\b(?:blur|hide|cover|pixel\w*) (?:the |my |all |every\w* )?.{0,12}\b(?:faces?|plates?)\b|\b\d{3,4} ?(?:x|×|by) ?\d{3,4}\b|\b(?:my|a|the) signature\b(?! .{0,12}contact)|\bbackground (?:gone|removed|off)\b|\b(?:remove|erase) (?:the |its )?background\b|\b(?:strip|remove|delete|take out|take off|without) (?:the |my )?(?:location|gps)\b"""

    fun read(clean: String): Reading {
        val s = " " + clean.lowercase() + " "
        fun like(p: String): Boolean = Regex(p).containsMatchIn(s)
        val pdfOut = like("""\b(?:to|into|as|in|make|makes|get|give me|send me|want|need|one|a clean|save) (?:a |an |one |it a )?(?:single )?pdfs?\b(?! (?:to|into|smaller|small))|\bpdf (?:out )?of\b|\bpdf (?:with|from|con|avec|mit|com|de|aus|dalle|das) (?:\w+ ){0,2}(?:photos?|pictures?|images?|receipts?|scans?|screenshots?)\b|\bpdf document\b""")
        val pdfIn = like("""\bpdfs?\b""") && (!pdfOut || like("""\b(?:(?:this|these|the|my) \w+|this|these|the|my|two|from a|of a|listen to a|read a|split|merge|join|compress|encrypt|lock) pdfs?\b(?! (?:of|from))|\bpdf (?:to|into) """))
        var source = Source.text; var said = true
        val video = like("""\b(?:videos?|clips?|movies?|footage|film|live photos?)\b""")
        val audio = like("""\b(?:recordings?|voice ?mails?|voice (?:memos?|messages?|notes?)|audio (?:file|recording|note)s?|podcasts?|lecture audio|(?:my|this|the) audio|interview)\b|\btranscri|\bspeech to text\b|\b(?:write|type) (?:out|up) (?:my|the|this|a) (?:lecture|meeting|talk|speech|interview|class)\b""") && !like("""\binto an? audio\b""")
        val web = like("""\b(?:web ?pages?|web ?sites?|articles?|blog ?posts?|pages? at)\b""")
        val photo = like("""\b(?:photos?|pictures?|images?|screenshots?|selfies?|snaps?|photograph|scans?|scanned|camera|receipts?|posters?|flyers?|whiteboards?|notice ?board|labels?|menus?|hand ?writ\w*|hand ?writing|letters?|leaflets?|drawings?|logos?|chat screenshots?|(?:business|visiting|name|id) cards?|(?:my|this|the) (?:sign|id|card|licen[cs]e|document|contract|lease|form|shelf|recipe)|sign says|licen[cs]es?|shelf|barcode|bar code|heic|jpe?gs?|pngs?|ocr|invite|invitation|newsletter|invoices?|pic|pics|passport|visa)\b""")
        if (pdfIn && !video) { source = Source.pdf }
        else if (video) { source = Source.video }
        else if (audio) { source = Source.audio }
        else if (photo) { source = Source.photo }
        else if (web) { source = Source.web }
        else if (like(aboutAPicture)) { source = Source.photo }   // "which mushroom is this", "blur the faces", "300 by 300": nobody says "photo"
        else { source = Source.text; said = like("""\b(?:text|message|notes?|words|paragraph|essay|emails?|links?|urls?|list|typed|pasted?)\b""") }
        // A web page's or an article's picture is still a page; a photo OF an article is a photo.
        if (source == Source.photo && web && !like("""\b(?:photo|picture|image|screenshot|scan)\w*\b""")) { source = Source.web }

        val jobs = ArrayList<Step>()
        fun add(b: Block, set: Map<String, String> = emptyMap()) { if (jobs.none { it.block == b }) jobs += Step(b, set) }
        val mb = ChainPlanner.number(s, "mb", "megabyte"); val kb = ChainPlanner.number(s, "kb", "kilobyte")
        val small = like("""\b(?:shrink|smaller|small|compress\w*|reduc\w*|too (?:big|large|heavy)|huge|less than \d|(?:under|below|down to|within) \d+)\b""")

        // Codes come first: "qr" is never about the photo it's on.
        val qr = like("""\bqr\b"""); val bar = like("""\bbar ?codes?\b""")
        val wifi = like("""\bwi-?fi\b""")
        val scam = like("""\b(?:scams?|phish\w*|fraud\w*|dodgy|suspicious|legit|fake|spam|trust(?:ed|worthy)?)\b|\bis (?:this|that|it) .{0,24}\b(?:safe|real|genuine)\b|\breally (?:from|send|sent)\b""")
        if (wifi && (qr || like("""\bcode\b"""))) { add(Block.WIFI_QR) }
        else if (qr || bar) {
            if ((bar || like("""\b(?:scan|read|check|open|decode|what does)\b""") || (scam && qr)) && !like("""\b(?:make|create|into a|as a|to a|generate|turn|for my|for our|people can)\b""")) { add(Block.READ_CODE); if (scam) { add(Block.SCAM_CHECK) }; source = Source.photo }
            else if (like("""\bmy (?:number|contact|details|name|phone)\b|\b(?:phone number|name and number|contact)\b""")) { add(Block.CONTACT_QR) }
            else { if (like("""\btracking\b|\butm\b""")) { add(Block.CLEAN_LINKS) }; add(Block.MAKE_QR) }
        }

        when (source) {
        Source.video -> {
            val speech = like("""\btranscri|\b(?:write|type) .{0,12}what .{0,12}sa(?:id|y)|\b(?:write|type) (?:it|this|that|them|everything|all) (?:out|down|up)\b|\bwhat(?:'?s| is| was) said\b|\b(?:in)?to (?:text|words|notes)\b|\bsummar""")
            val soundOnly = like("""\bmp3\b|\b(?:just|only|keep) .{0,14}(?:sound|audio|music)\b|\b(?:extract|get|pull|save|grab|rip) .{0,10}(?:sound|audio|music)\b|\b(?:sound|audio|music) (?:only|from)\b""")
            val quiet = like("""\bmute|\bsilent\b|\b(?:no|without|remove|kill|take|strip|drop|lose|delete) .{0,14}(?:sound|audio|noise)\b""") && !like("""\bmp3\b|\b(?:just|only)\b""")
            if (speech) { add(Block.VIDEO_AUDIO); add(Block.SPEECH_TEXT) } else if (quiet) { add(Block.VIDEO_MUTE) } else if (soundOnly) { add(Block.VIDEO_AUDIO) }
            if (like("""\bstill\b|\bframe\b|\bthumbnail\b|\b(?:in)?to (?:a |one |single )*(?:photo|picture|image)\b|\b(?:photo|picture|image)s? (?:out of|from|of) (?:a|my|this|the) (?:video|clip|movie)""")) { add(Block.VIDEO_STILL) }
            if (like("""\btrim|\b(?:first|last) (?:\w+ )?(?:seconds?|secs?|minutes?|mins?|part)\b|\bchop\b|\bcut .{0,12}(?:the|to|down)\b|\b(?:shorter)\b""")) { add(Block.VIDEO_TRIM, PlanComplete.trim(s)) }
            if (like("""\bgifs?\b""")) { add(Block.VIDEO_GIF) }
            if (like("""\bsideways|\bupside ?down|\brotate|\bwrong way (?:up|round)|\bflip\b|\bright way up""")) { add(Block.VIDEO_ROTATE, mapOf("turn" to if (like("""upside|flip|wrong way up""")) "flip" else if (like("""\bleft\b""")) "left" else "right")) }
            if (like("""\bcaptions?|\bsubtitles?""")) { add(Block.VIDEO_CAPTIONS) }
            if (like("""\bslow|\bhalf (?:the )?speed|\bhalf as fast""")) { add(Block.VIDEO_SPEED, mapOf("speed" to "slow")) }
            else if (like("""\bfast(?:er)?\b|\bspeed (?:it |this |the \w+ |my \w+ )?up|\bsped up|\btime ?-?lapse|\bdouble speed|\b\d+(?:[.,]\d+)? ?x(?![\w ]*\d)\b(?! (?:big|large|small|zoom|loud|long))|\b\d+(?:[.,]\d+)? ?x? speed\b""")) { add(Block.VIDEO_SPEED, mapOf("speed" to if (like("""4x|lapse""")) "faster" else "fast")) }
            if (like("""\breverse|\bbackwards?\b""")) { add(Block.VIDEO_LOOP, mapOf("style" to "reverse")) } else if (like("""\bboomerang""")) { add(Block.VIDEO_LOOP, mapOf("style" to "snap")) }
            if (like("""\bvertical|\b9:16\b|\btall\b|\bportrait\b""")) { add(Block.VIDEO_VERTICAL) }
            if (small || mb != null) { add(Block.VIDEO_SHRINK, mapOf("mb" to (mb ?: (if (like("""whats ?app|chat""")) 16 else 25)).toString())) }
            return Reading(source, said, jobs)

}
        Source.pdf -> {
            if (like("""\b(?:merge|join|combine)\b|\btogether\b|\binto one\b""")) { add(Block.PDF_PAGES, mapOf("pages" to "")) }
            else if (like("""\b(?:first|last|some|certain|which|but) (?:the )?(?:first )?pages?\b|\bpages? \d|\bsplit\b|\bfirst page\b""")) { add(Block.PDF_PAGES, mapOf("pages" to if (like("""\bfirst page\b""")) "1" else pages(s))) }
            if (like("""\bpassword|\bencrypt|\block\b|\bprotect|\b(?:stop|block|no|prevent|don'?t let|do not let|nobody|no ?one|can'?t|cannot|never) .{0,22}(?:copy|print)\w*|\bconfidential|\bdraft\b""")) {
                val set = hashMapOf("password" to "")
                if (like("""confidential|draft""")) { set["mark"] = if (like("draft")) "DRAFT" else "CONFIDENTIAL" }
                if (like("""copy""")) { set["nocopy"] = "1" }; if (like("""print""")) { set["noprint"] = "1" }
                if (!like("""password|encrypt|\block\b""")) { set["open"] = "0" }
                add(Block.PDF_LOCK, set)
            }
            if (small || mb != null) { add(Block.PDF_SHRINK, mapOf("mb" to (mb ?: 5).toString())) }
            if (like("""\bpdf (?:in)?to text\b|\b(?:words|text) (?:from|out of|in|of|off)\b|\b(?:copy|extract|get|read) (?:the |all the )?(?:words|text)\b""")) { add(Block.PDF_TEXT) }
        }
        Source.photo -> {
            if (like("""\bbackground\b""") && like("""\b(?:remov\w*|eras\w*|delet\w*|lose|drop|gone|white|transparent|without|rid of|cut|take|clear|no|clean|see[- ]through)\b""") && (!like("""\b(?:man|woman|person|people|guy|stranger)\b""") || like("""\bisolate\b"""))) { add(Block.CUTOUT) }
            if (like("""\bcut ?out\b|\b(?:make|turn) (?:\w+ ){1,4}transparent\b|\bcut (?:me|him|her|us|them|it|myself|my \w+|the (?!pages?)\w+) out\b|\bisolate\b|\bout of the background\b""")) { add(Block.CUTOUT) }
            if (like("""\bfix (?:up )?(?:my|this|the|a|these|our) (?:\w+ )?(?:photos?|pictures?|selfies?|images?)\b|\blook (?:cool|amazing|stunning|professional|pro)\b|\bsharper\b|\bsharpen|\benhance|\bbright(?:en|er|ens)\b|\bsharp(?:en|er)\b|\bblurry\b|\b(?:really|too|very|came out) dark\b|\bdull\b|\b(?:look|looks|looking) (?:better|nicer|great|good)\b|\bcolou?rs? .{0,10}(?:nicer|better|pop)\b|\b(?:fix|improve|better) .{0,10}(?:colou?rs?|light\w*|quality)\b""")) { add(Block.ENHANCE) }
            if (like("""\b(?:blur|hide|cover|black out|blank out|redact|censor|pixel\w*|mask)\b.{0,40}\b(?:faces?|plates?|numbers?|address\w*|details?|names?|cards?|account)\b""")) { if (like("""\b(?:emojis?|smile?ys?|smileys?)\b""")) { add(Block.EMOJI_FACES, mapOf("emoji" to TextTidy.FACE_EMOJIS[0])) } else { add(Block.HIDE_SENSITIVE) } }
            if (like("""\b(?:location|gps|geo ?-?tags?|exif|metadata)\b|\bwhere .{0,18}\b(?:taken|took|was|were)\b""") && !like("""\bmap\b""")) { add(Block.STRIP_LOCATION) }
            if (like("""\b(?:passport|visa) .{0,10}\b(?:photos?|pictures?|size|image)\b|\b(?:photos?|pictures?|image) for .{0,14}\b(?:passport|visa)\b(?! (?:upload|application|form|site|portal))|\b(?:2 ?x ?2|2 by 2) ?in(?:ch)?""")) { add(Block.PASSPORT_PHOTO, mapOf("country" to "us")) }
            if (like("""\bwatermark|\bcopyright\b|\b(?:put|add|write) (?:my|our|the|a) (?:name|handle|initials|company name|user ?name)\b|\b(?:write|put|print) .{2,40}\bacross\b""")) { add(Block.WATERMARK, mapOf("text" to "Sample")) }
            if (like("""\b\d{3,4} ?(?:x|×|by) ?\d{3,4}\b""")) { add(Block.RESIZE_PHOTO) }
            if (like("""\bsquare\b""") && !like("""\bsquare (?:feet|foot|meters?|metres?)\b""")) { add(Block.RESIZE_PHOTO, mapOf("size" to "1080x1080")) }
            if (like("""\bstickers?\b""")) { add(Block.STICKER) }
            if (like("""\bsketch|\bpencil\b|\bcartoon|\bcomic\b|\bpop art\b|\bblack and white\b|\b(?:look|looks) (?:\w+ )?(?:old|vintage|retro|old[- ]fashioned|like (?:an )?old)\b|\b(?:vintage|retro) (?:look|film|style|filter)\b|\blike a painting\b|\boil paint|\bwatercolou?r""")) { add(Block.ART_FILTER, mapOf("style" to if (like("""\b(?:old|vintage|retro|old-fashioned)\b""")) "film" else if (like("watercolo")) "watercolor" else if (like("painting|oil paint")) "oil" else if (like("cartoon|comic")) "comic" else if (like("pop art")) "pop" else if (like("black and white")) "noir" else "sketch")) }
            if (like("""\bheics?\b|\bjpe?gs?\b|\bpngs?\b""") && !pdfOut) { add(Block.CONVERT, mapOf("format" to if (like("""(?:to|into|as|too|a|want|need|save|get) (?:a )?pngs?\b""")) "PNG" else "JPG")) }
            if (like("""\bsign (?:this|the|my|a|it)\b|\bsignature\b|\bstamp\b""") && !like("""\bcontact\b""")) { add(Block.STAMP, mapOf("marks" to StampPlan.STANDARD)) }
            if (like("""\b(?:what|which) (?:kind|type|sort|breed|species|plant|flower|bug|bird|tree|mushroom|dog|cat|car|insect|animal|fish)\b|\b(?:name|identify) (?:this|the|that)\b|\bwhat(?:'?s| is) (?:this|that) (?!.{0,12}\bsay)|\bis (?:this|that|it) (?:an? )?(?:poison\w*|edible|toxic)\b""")) { add(Block.IDENTIFY) }
            if (like("""\bdescribe\b|\bwhat(?:'?s| is) in (?:this|the|my)\b|\bexplain .{0,10}(?:picture|photo|image)\b""")) { add(Block.DESCRIBE) }
            if (like("""\block\b|\bpassword\b|\bencrypt""") && !wifi) { add(Block.PHOTO_PDF); add(Block.PDF_LOCK, mapOf("password" to "")) }
            if ((small || mb != null || kb != null) && !pdfOut) {
                add(Block.SHRINK, mapOf("mb" to (kb?.let { String.format(java.util.Locale.US, "%.2f", maxOf(0.01, it / 1000.0)) } ?: mb?.toString() ?: "2")))
            }
        }
        else -> {}
        }

        // Jobs on what's been bought: a receipt is read, never tidied.
        val receipt = like("""\breceipts?\b|\b(?:lunch|fuel|petrol|gas|taxi) (?:receipt|bill)s?\b""")
        if ((receipt || like("""\bpurchase\b""")) && like("""\breturn(?:s|ed)? (?:window|deadline|date|by|this|it|period)\b|\b(?:take|bring|send) (?:this|it|them) back\b|\blast day\b|\breturn deadline\b""")) { add(Block.RETURN_BY, mapOf("days" to "30")) }
        else if (receipt && !pdfOut) {
            if (like("""\bexpenses\b|\bexpense (?:sheet|log|list|report)|\b(?:spread ?)?sheets?\b|\bexcel\b|\bcsv\b|\blog\b|\bledger\b|\brows\b|\ba row in\b|\btrack\b|\bbook ?keep\w*""")) { add(Block.EXPENSE_ROW); add(Block.ADD_TO_LIST, mapOf("list" to TextTidy.DEFAULT_LIST)) }
            else if (like("""\btotals?\b|\bhow much\b|\bspen[dt]\b|\btax\b|\bamounts?\b|\bitems\b|\bstore\b|\bshop name\b|\bexpense\b""")) { add(Block.PULL_RECEIPT) }
        }
        if (like("""\bcheap(?:er|est)\b|\b(?:best|better) (?:value|deal|buy|price)\b|\bper (?:kilo|kg|100 ?g|unit|litre|ounce)\b|\bcompare .{0,12}prices?\b""") && !like("""\bflights?\b|\bhotels?\b""")) { add(Block.PRICE_COMPARE); if (!said || source == Source.text) { source = Source.photo } }
        if (like("""\b(?:business|visiting|name) cards?\b|\b(?:signature|card) .{0,30}contacts?\b|\bcontact .{0,14}(?:from|out of)\b|\b(?:add|save) the person\b|\bcard to my (?:phone|contacts)\b""") && !qr) { add(Block.BUSINESS_CARD) }
        if (like("""\bcalendars?\b|\bcalendar event\b|\bappointments?\b""")) { add(Block.CALENDAR_EVENT); if (source == Source.text && like("""\binvit\w*""")) { source = Source.photo } }
        if (like("""\bto ?-?dos?\b|\btasks?\b|\baction items?\b|\bcheck ?lists?\b|\bthings to do\b|\bneed to do\b""")) { add(Block.ACTION_ITEMS) }
        if (!receipt && like("""\bspread ?sheets?\b|\bcsv\b|\bexcel\b|\bprinted table\b|\btable (?:photo|into|to|from)\b|\bcolumns\b""")) { add(Block.MAKE_TABLE) }
        if ((scam || like("""\b(?:check|is) (?:this|that|the|a) (?:link|website|url|page)\b(?!.{0,20}\b(?:price|cheap))""")) && !qr) { add(Block.SCAM_CHECK) }
        if (!qr && like("""\btracking\b.{0,20}(?:link|url|from)|\b(?:link|url).{0,20}tracking\b|\butm\b|\bclean (?:up )?(?:this |the |my |that )?(?:\w+ )?(?:link|url)\b""")) { add(Block.CLEAN_LINKS) }
        if (like("""\b(?:get|pull|find|list|extract|grab|collect) .{0,34}(?:links|urls|phone numbers?|emails?(?: address\w*)?|numbers and)\b""") && !jobs.any { it.block == Block.BUSINESS_CARD || it.block == Block.CHAT_LINK }) { add(Block.PULL_DETAILS) }
        if (like("""\bwhats ?app\b.{0,40}\b(?:number|contacts|chat)\b|\bmessage (?:this|a) number\b|\bchat with (?:this|a) number\b""")) { add(Block.CHAT_LINK); source = Source.text; jobs.removeAll { it.block != Block.CHAT_LINK } }
        if (like("""\b(?:tidy|clean) (?:up |the |this |my )?.{0,16}\b(?:text|notes|list|paste\w*|breaks|spaces)\b|\bduplicate lines\b|\bextra spaces\b|\bline breaks\b|\bblank lines\b""")) { add(Block.CLEAN_TEXT) }
        val reword = like("""\bre-?(?:write|word|phrase)|\bpolite|\bprofessional\b|\bfriendl\w*|\bformal\b|\bgrammar\b|\bsimpler?\b words|\bin simple\b""")
        if (like("""\bsummar\w*|\btl;?dr\b|\bgist\b|\b(?:key|main|bullet) points?\b|\bshort(?:er)? version\b|\bshorten\b|\b(?:make|get) (?:it|this|the|my|a)? ?(?:\w+ )?shorter\b(?! (?:video|clip|recording))|\bsum (?:it |this |them |that )?up\b|\bboil .{0,14}down\b|\b(?:one|two|three|four|five|\d+)[ -](?:sentences?|lines?)\b|\bminutes of\b|\bin brief\b""") && (!reword || like("summar"))) {
            add(Block.SUMMARIZE, mapOf("sentences" to sentences(s)))
        }
        val to = language(s)
        if (to != null || like("""\btranslat""")) { add(Block.TRANSLATE, mapOf("to" to (to ?: "en"))) }
        if (reword) { add(Block.REWRITE, mapOf("style" to if (like("""polite|formal|professional""")) "formal" else if (like("friendl")) "friendly" else if (like("""\bshort""")) "short" else "clear")) }
        if (source != Source.video && like("""\baloud\b|\bout loud\b|\baudio ?books?\b|\bread (?:it|this|them|that|me|my \w+)\b.{0,24}\b(?:to me|back|for me)\b|\bread me\b|\bread .{0,24}to me\b|\blisten to\b(?! (?:my|the|this) (?:voice|recording|audio))|\baudio (?:version|file of)\b|\bto audio\b|\bsays? it\b|\bhear\b|\binto (?:a |an )?(?:\w+ )?(?:speech|audio|voice (?:note|memo|message)|recording)\b|\bmake (?:me )?(?:a |an )?(?:voice (?:note|memo|message)|recording|audio(?: file)?) (?:out of|from|of)\b""") && (source != Source.audio || to != null)) { add(Block.READ_ALOUD) }
        if (source == Source.audio && (jobs.isEmpty || like("""\btranscri|\bwrite\b|\bspeech to text\b|\bwhat .{0,20}(?:said|say\w*)\b|\bwritten\b|\b(?:in)?to (?:a |an )?(?:\w+ )?(?:letter|text|note|notes|e-?mail|document|essay|article|words|message)\b""")) && !like("""\bvoice (?:changer|effect)\b|\bsound(?:s)? like\b|\bmake (?:me|my voice)\b|\b(?:deep|robot|funny|radio|scary|monster|chipmunk)\b""")) { add(Block.SPEECH_TEXT) }
        val onlyWords = jobs.all { !listOf(Block.READ_TEXT).contains(it.block) }
        if (source == Source.photo && onlyWords && !(jobs.any { it.block == Block.HIDE_SENSITIVE || it.block == Block.ENHANCE } && !like("""\b(?:read|copy|extract|type|get)\b""")) && like("""\b(?:in)?to (?:plain |editable |typed )?(?:text|words)\b|\bas (?:plain |typed )?text\b|\btyped up\b|\bocr\b|\btype out\b|\btyped text\b|\b(?:text|words|wording|writing|serial number|number(?! plates?)) .{0,20}(?:from|in|off|on|out of)\b.{0,16}\b(?:photos?|pictures?|images?|screenshots?|sign|label|letter|page|menu|this|the|noticeboard|it)\b|\b(?:copy|get|extract|read|pull|give me|want) .{0,14}(?:text|words|wording)\b|\bwhat (?:does|do) .{0,24}(?:say|says)\b|\bwhat .{0,20} says\b""")) { add(Block.READ_TEXT) }
        if (pdfOut) {
            if (source == Source.photo) { add(Block.PHOTO_PDF); if (small || mb != null || kb != null) { add(Block.PDF_SHRINK, mapOf("mb" to maxOf(1, mb ?: 1).toString())) } }
            else if (source != Source.pdf) { add(Block.TEXT_PDF) }
        }
        return Reading(source, said, jobs)
    }

    // MARK: Into steps that work

    private val textJobs: List<Block> = listOf(Block.PULL_RECEIPT, Block.EXPENSE_ROW, Block.ADD_TO_LIST, Block.RETURN_BY, Block.PRICE_COMPARE, Block.BUSINESS_CARD, Block.CALENDAR_EVENT, Block.MAKE_TABLE, Block.CLEAN_LINKS, Block.CLEAN_TEXT, Block.PULL_DETAILS,
                                            Block.SCAM_CHECK, Block.CHAT_LINK, Block.WIFI_QR, Block.CONTACT_QR, Block.SUMMARIZE, Block.TRANSLATE, Block.REWRITE, Block.ACTION_ITEMS, Block.MAKE_QR, Block.TEXT_PDF, Block.READ_ALOUD)
    private val photoJobs: List<Block> = listOf(Block.CUTOUT, Block.ENHANCE, Block.HIDE_SENSITIVE, Block.EMOJI_FACES, Block.ART_FILTER, Block.STAMP, Block.WATERMARK, Block.STRIP_LOCATION, Block.PASSPORT_PHOTO, Block.RESIZE_PHOTO, Block.CONVERT, Block.SHRINK, Block.STICKER)
    private val videoJobs: List<Block> = listOf(Block.VIDEO_TRIM, Block.VIDEO_ROTATE, Block.VIDEO_SPEED, Block.VIDEO_VERTICAL, Block.VIDEO_MUTE, Block.VIDEO_CAPTIONS, Block.VIDEO_LOOP, Block.VIDEO_GIF, Block.VIDEO_STILL, Block.VIDEO_SHRINK)

    // The steps for a reading, or null when they can't be put together.
    fun steps(r: Reading): List<Step>? {
        if (r.jobs.isEmpty()) return null
        fun pick(order: List<Block>): List<Step> = order.mapNotNull { b -> r.jobs.firstOrNull { it.block == b } }
        fun has(b: Block) = r.jobs.any { it.block == b }
        fun one(vararg b: Block) = pick(b.toList())
        val words = pick(textJobs)
        var out: List<Step> = emptyList()
        when (r.source) {
            Source.video -> if (has(Block.SPEECH_TEXT) || words.isNotEmpty()) out = listOf(Step(Block.VIDEO_AUDIO), Step(Block.SPEECH_TEXT)) + words
                else if (has(Block.VIDEO_AUDIO)) out = one(Block.VIDEO_TRIM) + Step(Block.VIDEO_AUDIO)
                else {
                    out = pick(videoJobs)
                    // A GIF, a loop or a still is the end of the video's own steps.
                    val k = out.indexOfFirst { it.block == Block.VIDEO_LOOP || it.block == Block.VIDEO_GIF || it.block == Block.VIDEO_STILL }
                    if (k >= 0) out = out.take(k + 1)
                }
            Source.audio -> { if (words.isEmpty() && !has(Block.SPEECH_TEXT)) return null; out = listOf(Step(Block.SPEECH_TEXT)) + words }
            Source.pdf -> out = if (words.isNotEmpty() || has(Block.PDF_TEXT)) one(Block.PDF_PAGES) + Step(Block.PDF_TEXT) + words else one(Block.PDF_PAGES, Block.PDF_SHRINK, Block.PDF_LOCK)
            // A code for a website opens it: the page itself isn't read.
            Source.web -> out = if (has(Block.MAKE_QR) && words.all { it.block == Block.MAKE_QR || it.block == Block.CLEAN_LINKS }) words else listOf(Step(Block.PAGE_TEXT)) + words
            Source.photo -> out = when {
                has(Block.READ_CODE) -> one(Block.READ_CODE, Block.SCAM_CHECK)
                has(Block.IDENTIFY) && words.isEmpty() -> one(Block.IDENTIFY)
                has(Block.DESCRIBE) && words.isEmpty() -> one(Block.DESCRIBE)
                // The words are wanted, so changes to the picture itself only matter when it's kept: they come first.
                words.isNotEmpty() || has(Block.READ_TEXT) -> one(Block.HIDE_SENSITIVE) + Step(Block.READ_TEXT) + words
                else -> pick(photoJobs) + one(Block.PHOTO_PDF, Block.PDF_SHRINK, Block.PDF_LOCK)
            }
            Source.text -> out = words
        }
        // An address book card, an event, a sheet or a code is an ending: nothing can follow it.
        val k = out.indexOfFirst { it.block in listOf(Block.BUSINESS_CARD, Block.CALENDAR_EVENT, Block.MAKE_TABLE, Block.ADD_TO_LIST, Block.RETURN_BY, Block.MAKE_QR, Block.WIFI_QR, Block.CONTACT_QR) }
        if (k >= 0) out = out.take(k + 1)
        return out.ifEmpty {  null }
    }

    // MARK: How it leaves

    // By email or as a message, when the words say so. "This email", "my email" is what they start from, not an ending.
    fun ending(clean: String): Finish? {
        // "So it fits in an email" says how small, and "not by email" the reverse: neither asks for it to be sent.
        val s = (" " + clean.lowercase() + " ").replace(Regex("""\b(?:fits?|fitting|small|light|short|enough|right|ready|suitable|okay|ok|good|too (?:big|large|heavy|long)|limit|size)\b(?: \w+){0,2}? (?:(?:in|into|for|on|over|by|via|through) (?:an? |my |the )?|to (?:an? |my |the ))e-?mails?\b(?! it\b)"""), " ")
            .replace(Regex("""\b(?:don'?t|do not|never|not|without|no need to) (?:\w+ )?(?:(?:by|via|in|an?|to) )*e-?mail\w*(?: (?:it|them|this))?\b"""), " ")
        fun like(p: String): Boolean = Regex(p).containsMatchIn(s)
        if (like("""\b(?:and|then|or|to|can|i|just|will|please|to be|and then) e?-?mails? (?:it|them|me|this|that|to|my|the|a|him|her|everyone|when)?\b|\be-?mail (?:it|them|me|to|a copy|everyone|him|her|my|this|these|those)\b|\b(?:by|via|on|over|through|in an?|as an?|to my|enough to|i can) e-?mail\b|\binto an? .{0,16}e-?mail\b|\band e-?mail\b|\b(?:send|sends|sent) .{0,40}\be-?mail\b""") &&
           (!like("""\bemail address(?:es)?\b""") || like("""\bsend\b|\bemail it\b"""))) { return Finish("mail", "") }
        if (like("""\b(?:by|via|as a) (?:text|sms|message)\b|\b(?:and|then) text (?:it|them|to)?\b|\btext (?:it|them|this) to\b|\b(?:send|share|sends) .{0,26}(?:on|over|via|by|through|to|in) .{0,10}(?:whats ?app|imessage|messenger|telegram|text)\b|\bsend a (?:text|message)\b""")) { return Finish(if (like("""\bwhats ?app\b""")) "whatsapp" else "message", "") }
        return null
    }

    // MARK: Settings in the words

    /** "Pages 3 to 5", "pages 1, 4 and 6", as the step lists them; empty when no number was said. */
    internal fun pages(s: String): String {
        val m = Regex("""\bpages? (\d+(?: ?(?:-|–|to|until|through|till|and|&|,) ?(?:and )?\d+)*)""").find(s) ?: return ""
        return m.groupValues[1].replace(Regex(""" ?(?:–|\bto\b|\buntil\b|\bthrough\b|\btill\b) ?"""), "-").replace(Regex(""" ?(?:,? ?\band\b|&|,) ?"""), ", ")
    }
    private fun sentences(s: String): String {
        val w = Regex("""\b(one|two|three|four|five|\d+)[ -](?:sentence|line)""").find(s)?.groupValues?.get(1) ?: return "3"
        return mapOf("one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5")[w] ?: w
    }
    // The language they want it in: the last one after in / into / to, never the one it's coming from.
    fun language(s: String): String? {
        val hit = TextTidy.LANGUAGES.mapNotNull { (code, name) -> Regex("\\b(?:into|to|in) (?:the )?${name.lowercase()}\\b").findAll(s).lastOrNull()?.let { it.range.first to code } }.maxByOrNull { it.first } ?: return null
        // "a menu in japanese" says what it is, not what it should become, when nothing else asks for a translation.
        if (Regex("""\b(?:menu|page|webpage|website|letter|article|text|message|book|sign)$""").containsMatchIn(s.substring(0, hit.first).trimEnd()) && "translat" !in s && !Regex("""\b(?:turn|make|get|change|put|convert)\b""").containsMatchIn(s)) return null
        return hit.second
    }

    // MARK: Things Tenzy's steps don't do

    // A request about something else altogether (a taxi, the lights, the news). Whole subjects, so a new way of asking for
    // one is caught too. Only used when no job above was found with something to do it on.
    fun outside(clean: String): Boolean {
        val s = " " + clean.lowercase() + " "
        val p = """\b(?:book|order|buy|reserve|rent|hire) (?:me |us )?(?:a |an |some |my |the )|\b(?:pay|transfer|invest|deposit|withdraw|donate) |\b(?:taxi|uber|flights?|hotels?|train tickets?|restaurants?|pizza|groceries|parcel|package|delivery|weather|forecast|news|traffic|directions|lottery|bitcoin|stocks?|shares)\b|\b(?:turn|switch) (?:on|off) |\b(?:play|sing) (?:some |a |me |my |the )?(?:music|song|playlist|game|radio)|\b(?:call|phone|ring|facetime) (?:my|the|a|him|her|them|\w+ now)\b|\bwrite (?:me |us )?(?:a|an) (?:novel|story|poem|song|book|essay|speech|cv|resume)|\bset (?:an |my |the )?(?:alarm|thermostat)|\bwho (?:is|won|was)\b|\b(?:3d|three d) (?:model|print)|\bunlock my (?:car|door)"""
        return Regex(p).containsMatchIn(s)
    }

    // MARK: Other languages

    // The words that carry a request, in the app's other eight languages, as the English the rules read. Only used when the
    // request is in that language, so "die", "note" or "per" in an English sentence are left alone.
    fun english(ask: String): String {
        val t = " " + ask.lowercase().replace("\u2019", "'") + " "
        // Scripts written without spaces, and Hindi, are recognised by their letters.
        val han = t.any { it in '\u4E00'..'\u9FFF' }; val kana = t.any { it in '\u3040'..'\u30FF' }; val deva = t.any { it in '\u0900'..'\u097F' }
        if (kana || han || deva) {
            var out = t
            for ((from, to) in (if (deva) hi else if (kana) ja else zh).sortedByDescending { it.first.length }) out = out.replace(from, " $to ")
            return out.split(" ").filter { it.isNotEmpty() }.joinToString(" ")
        }
        val words = t.split(Regex("[^\\p{L}']+")).filter { it.isNotEmpty() }.toSet()
        // "La" is in four of them: the language whose job words are there too is the one it's in.
        fun jobs(l: Tongue) = l.rules.count { (rx, from, to) -> from != to && rx.containsMatchIn(t) }
        val best = latin.maxByOrNull { l -> words.intersect(l.marks).size * 2 + jobs(l) } ?: return ask
        val marks = words.intersect(best.marks).size + (if (t.any { it.code in 0xC0..0x24F } && jobs(best) >= 1 || jobs(best) >= 2 && words.none { it in setOf("the", "my", "this", "and", "from", "of", "for", "with", "remove", "as", "into", "it", "by", "make") }) 1 else 0); if (marks < 1) return ask
        val plain = setOf("the", "my", "this", "and", "it", "to", "a", "of", "for", "with", "please", "make", "from")
        if ((words.intersect(plain) - best.marks).size >= maxOf(2, marks + 1)) return ask
        var out = t
        for ((rx, _, to) in best.rules) out = rx.replace(out, to)
        out = out.replace(Regex("""\bsign this (?:este|esta|mi|el|la|ce|cet|cette|mon|ma|le|dieses|diesen|diese|mein|das|den|questo|questa|il|mio|mia|meu|minha|o|a) """), "sign this ")
        // "Remove el background": the rules read "the".
        if (marks >= 2) out = out.replace(Regex("(?<= )(?:el|la|los|las|le|les|il|lo|gli|die|der|das|den|dem|os|as)(?= )"), "the")
        return out.split(" ").filter { it.isNotEmpty() }.joinToString(" ")
    }

    private class Tongue(val marks: Set<String>, val words: List<Pair<String, String>>) {
        /** Longest first, and made once: a sentence is read while it's typed. */
        val rules by lazy { words.sortedByDescending { it.first.length }.map { (from, to) -> Triple(Regex("(?<![\\p{L}'])(?:$from)(?![\\p{L}])"), from, to) } }
    }
    private val latin: List<Tongue> = listOf(
        Tongue(setOf("cuando", "cada", "pesa", "más", "menos", "si", "salvo", "página", "línea", "el", "la", "los", "las", "mis", "mi", "esta", "este", "estas", "una", "un", "haz", "pon", "quita", "quiero", "por", "hacer", "convierte", "traduce", "resume", "envía", "envíalo", "y", "más"),
            listOf("pegatinas?|calcoman[ií]as?" to "sticker", "dibujos? animados?|caricatura" to "cartoon", "boceto|dibujo a l[aá]piz" to "sketch", "rec[oó]rta\\w*" to "crop", "g[ií]ra\\w*|r[oó]ta\\w*" to "rotate", "ralent[ií]\\w*|m[aá]s lent[oa]|c[aá]mara lenta|(?:la )?mitad de (?:la )?velocidad" to "slow down", "aceler\\w*|m[aá]s r[aá]pido" to "speed up", "al rev[eé]s|hacia atr[aá]s|marcha atr[aá]s" to "backwards", "firma\\w*" to "sign this", "l[eé]e(?:lo|la|me|melo)?|leer" to "read out loud", "en voz alta" to "out loud", "escribe (?:lo que|qu[eé])" to "write out", "se dice" to "what is said", "tabla" to "table", "subt[ií]tul\\w*" to "captions", "vertical" to "vertical", "m[aá]s (?:clara|claro|brillante|luminos[oa])|aclara\\w*" to "brighter", "m[aá]s n[ií]tid[oa]|enfoca\\w*" to "sharper", "foto de (?:pasaporte|carnet)" to "passport photo", "c[oó]digo qr" to "qr code", "agenda" to "calendar", "contacto" to "contact", "ac[oó]rta\\w*" to "shorten", "sin (?:el )?(?:sonido|audio)" to "without sound", "en (?:fotos?|im[aá]genes)" to "into photos", "en (?:una )?(?:pegatina|sticker)" to "into a sticker", "en (?:una )?tabla" to "into a table", "esc[oó]nde\\w*" to "hide", "direcci[oó]n" to "address", "nombre" to "name", "matr[ií]cula" to "number plate", "escrib\\w*" to "write", "en escala de grises" to "grayscale",
                       "fotos?" to "photo", "im[aá]genes|imagen" to "image", "v[ií]deos?" to "video", "capturas? de pantalla|captura" to "screenshot", "recibos?|tickets?" to "receipt", "grabaci[oó]n(?:es)?" to "recording",
                       "nota de voz|mensaje de voz|notas de voz" to "voice memo", "fondo" to "background", "ubicaci[oó]n" to "location", "contraseña" to "password", "men[uú]" to "menu", "p[aá]gina web" to "web page", "art[ií]culo" to "article",
                       "texto" to "text", "mensaje" to "message", "tarjeta de visita" to "business card", "cartel" to "poster", "calendario" to "calendar", "gastos" to "expenses", "hoja de c[aá]lculo" to "spreadsheet", "tareas" to "tasks",
                       "m[aá]s pequeñ[oa]s?|red[uú]c\\w+|compr[ií]m\\w+|ach[ií]ca\\w*" to "smaller", "qu[ií]ta\\w*|elim[ií]na\\w*|b[oó]rra\\w*" to "remove", "trad[uú]c\\w+" to "translate", "transcr[ií]\\w+" to "transcribe", "res[uú]m\\w+" to "summarize",
                       "conv[ie]+rt\\w+|transforma\\w*|pasa\\w*" to "turn", "env[ií]\\w+|manda\\w*" to "send it", "por correo(?: electr[oó]nico)?|por e-?mail" to "by email", "por (?:mensaje|sms)" to "by text", "haz|hacer|hazme|crea\\w*" to "make", "m[aá]nda(?:lo|la|los|las)" to "send it", "primer[oa]s?" to "first", "[uú]ltim[oa]s?" to "last", "segundos" to "seconds", "c[oó]rta(?:le)?|recorta" to "cut", "al ingl[eé]s|en ingl[eé]s" to "to english", "al español" to "to spanish", "al franc[eé]s" to "to french",
                       "en voz alta" to "out loud", "caras?|rostros?" to "faces", "difum[ií]na\\w*|oc[uú]lta\\w*|t[aá]pa\\w*" to "blur", "sin sonido|silencia\\w*|quita\\w* el (?:sonido|audio)" to "mute", "subt[ií]tulos" to "captions", "en pdf|a pdf" to "into a pdf", "en gif" to "into a gif", "tres frases" to "three sentences", "estafa" to "scam", "firma\\w*" to "sign this", "y|e" to "and", "por whats ?app" to "on whatsapp", "resumen" to "summary", "documento" to "document", "luego|despu[eé]s" to "then", "junt[oa]s" to "together", "blanco y negro" to "black and white", "lugar" to "location", "(?:este|mi|un) audio|(?:estos|mis) audios" to "this recording", "(?:el |del )audio" to "the sound", "solo (?:el )?(?:sonido|audio)" to "only the sound", "(?:en|a) texto" to "into text", "junta\\w*|une|unir|combina\\w*" to "join", "divide\\w*|separa\\w*" to "split", "comprime\\w*" to "compress", "tradu\\w+" to "translate", "sonido" to "sound", "pon(?:le|er)?|a[nñ]ad\\w*|agreg\\w*" to "add", "m[aá]s grandes?|agranda\\w*|ampl[ií]a\\w*" to "bigger", "marca de agua" to "watermark")),
        Tongue(setOf("quand", "lorsque", "chaque", "plus", "moins", "si", "elle", "sauf", "ligne", "le", "la", "les", "mes", "mon", "ma", "ce", "cette", "ces", "une", "un", "du", "des", "sur", "en", "réduis", "supprime", "traduis", "transcris", "mets", "et", "l'arrière", "veux"),
            listOf("autocollants?|stickers?" to "sticker", "dessin anim[eé]|bande dessin[eé]e|caricature" to "cartoon", "croquis|dessin au crayon" to "sketch", "recadre\\w*|rogne\\w*" to "crop", "tourne\\w*|pivote\\w*|fais pivoter" to "rotate", "ralentis\\w*|plus lente?(?:ment)?|au ralenti|(?:la )?moiti[eé] de (?:la |sa )?vitesse" to "slow down", "acc[eé]l[eè]re\\w*|plus rapide" to "speed up", "[aà] l'envers" to "backwards", "signe\\w*" to "sign this", "lis(?:-l[ea]|-moi)?" to "read out loud", "[aà] voix haute|[aà] haute voix" to "out loud", "[eé]cris ce qui" to "write out", "est dit" to "what is said", "tableau" to "table", "sous-titr\\w*" to "captions", "vertical\\w*" to "vertical", "plus (?:clair|claire|lumineu\\w*)|[eé]claircis\\w*" to "brighter", "plus nette?" to "sharper", "photo (?:de passeport|d'identit[eé])" to "passport photo", "code qr" to "qr code", "calendrier" to "calendar", "contact" to "contact", "raccourcis\\w*" to "shorten", "sans (?:le )?son" to "without sound", "en (?:photos?|images?)" to "into photos", "en (?:un )?(?:autocollant|sticker)" to "into a sticker", "en (?:un )?tableau" to "into a table", "dissimule\\w*" to "hide", "adresse" to "address", "nom" to "name", "plaque d'immatriculation" to "number plate", "[eé]cris\\w*" to "write", "en niveaux de gris" to "grayscale",
                       "photos?" to "photo", "images?" to "image", "vid[eé]os?" to "video", "captures? d'[eé]cran" to "screenshot", "tickets?(?: de caisse)?|re[cç]us?" to "receipt", "enregistrements?" to "recording", "message vocal|messages vocaux|note vocale|m[eé]mo vocal" to "voice memo",
                       "(?:l')?arri[eè]re-plan|(?:le )?fond" to "background", "localisation|position" to "location", "mot de passe" to "password", "page web" to "web page", "(?:l')?article" to "article", "texte" to "text", "carte de visite" to "business card", "affiche" to "poster", "calendrier|agenda" to "calendar",
                       "d[eé]penses" to "expenses", "tableur|feuille de calcul" to "spreadsheet", "t[aâ]ches" to "tasks", "r[eé]duis?\\w*|r[eé]duire|compresse\\w*|plus petite?s?" to "smaller", "supprime\\w*|enl[eè]ve\\w*|retire\\w*|efface\\w*" to "remove", "tradui\\w+" to "translate", "transcri\\w+" to "transcribe",
                       "r[eé]sume\\w*" to "summarize", "transforme\\w*|convertis\\w*|convertir" to "turn", "envoie\\w*|envoyer" to "send it", "par (?:e-?mail|courriel|mail)" to "by email", "par (?:message|sms|texto)" to "by text", "premi[eè]re?s" to "first", "derni[eè]re?s" to "last", "secondes" to "seconds", "coupe\\w*" to "cut", "en anglais" to "to english", "en français" to "to french", "en espagnol" to "to spanish",
                       "[aà] voix haute" to "out loud", "visages?" to "faces", "floute\\w*|cache\\w*|masque\\w*" to "blur", "sans (?:le )?son|(?:coupe|enl[eè]ve|supprime|retire)r? le son" to "mute", "sous-titres" to "captions", "en pdf" to "into a pdf", "en gif" to "into a gif", "trois phrases" to "three sentences", "arnaque" to "scam", "signe\\w*" to "sign this", "et" to "and", "par whats ?app|sur whats ?app" to "on whatsapp", "r[eé]sum[eé]" to "summary", "puis|ensuite" to "then", "ensemble" to "together", "noir et blanc" to "black and white", "lieu|endroit" to "location", "(?:cet|mon|un) audio" to "this recording", "(?:l'audio|la bande son)" to "the sound", "(?:juste|seulement|que) le son" to "only the sound", "en texte" to "into text", "fusionne\\w*|r[eé]unis\\w*|assemble\\w*|joins|joindre" to "join", "s[eé]pare\\w*|divise\\w*" to "split", "le son" to "the sound", "ajoute\\w*|remets|remettre" to "add", "plus grande?s?|agrandi\\w*" to "bigger", "filigrane" to "watermark", "document" to "letter")),
        Tongue(setOf("wenn", "falls", "jeder", "jede", "es", "sie", "mehr", "ist", "zeile", "seite", "das", "der", "die", "den", "dem", "diese", "diesen", "dieses", "dieser", "mein", "meine", "ein", "eine", "mach", "und", "aus", "ins", "zusammen", "umwandeln", "verkleinern", "übersetze", "bitte", "per", "transkribiere", "entfernen"),
            listOf("aufkleber|sticker" to "sticker", "cartoon|comic|zeichentrick" to "cartoon", "skizze|bleistiftzeichnung" to "sketch", "zuschneide\\w*|beschneide\\w*" to "crop", "drehe?\\w*" to "rotate", "verlangsam\\w*|langsamer|zeitlupe|halbe[rnm]? geschwindigkeit|halb so schnell" to "slow down", "beschleunig\\w*|schneller" to "speed up", "r[uü]ckw[aä]rts" to "backwards", "unterschreib\\w*" to "sign this", "lies|vorles\\w*" to "read out loud", "laut vor|laut" to "out loud", "schreib(?:e)? auf" to "write out", "gesagt wird" to "what is said", "tabelle" to "table", "untertitel\\w*" to "captions", "hochformat|hochkant" to "vertical", "heller|aufhell\\w*" to "brighter", "sch[aä]rfer|sch[aä]rfe\\w*" to "sharper", "passfoto|passbild" to "passport photo", "qr-?code" to "qr code", "kalender" to "calendar", "kontakt" to "contact", "k[uü]rze\\w*" to "shorten", "drei" to "three", "ohne ton" to "without sound", "in (?:fotos?|bilder|ein bild|ein foto)" to "into photos", "in (?:einen )?(?:aufkleber|sticker)" to "into a sticker", "in (?:eine )?tabelle" to "into a table", "versteck\\w*" to "hide", "adresse|anschrift" to "address", "namen?" to "name", "nummernschild|kennzeichen" to "number plate", "schreib\\w*" to "write", "graustufen" to "grayscale",
                       "fotos?|bild(?:er)?" to "photo", "videos?" to "video", "bildschirmfotos?" to "screenshot", "belege?|quittung(?:en)?|kassenbons?" to "receipt", "aufnahmen?" to "recording", "sprachnachricht(?:en)?|sprachnotiz(?:en)?|sprachmemo" to "voice memo", "hintergrund" to "background",
                       "standort" to "location", "passwort" to "password", "webseite" to "web page", "artikel" to "article", "text" to "text", "nachricht" to "message", "visitenkarte" to "business card", "plakat" to "poster", "kalender" to "calendar", "ausgaben" to "expenses", "tabelle" to "spreadsheet", "aufgaben" to "tasks",
                       "verkleiner\\w*|kleiner|komprimier\\w*" to "smaller", "entfern\\w*|l[oö]sch\\w*|weg" to "remove", "[uü]bersetz\\w*" to "translate", "transkribier\\w*|abtippen|tippe .{0,12}ab" to "transcribe", "fasse|zusammenfass\\w*|zusammen" to "summarize", "umwandeln|verwandel\\w*|wandle" to "turn",
                       "senden|schick\\w*|sende" to "send it", "per e-?mail" to "by email", "per (?:nachricht|sms)|als nachricht" to "by text", "ersten" to "first", "letzten" to "last", "sekunden" to "seconds", "schneide\\w*" to "cut", "ins englische|auf englisch" to "to english", "ins deutsche" to "to german", "ins spanische" to "to spanish", "laut vor\\w*|vorlesen" to "out loud", "gesichter|gesicht" to "faces", "verpixel\\w*|verdeck\\w*|unkenntlich" to "blur",
                       "stumm\\w*|ohne ton|entfern\\w* den ton" to "mute", "untertitel" to "captions", "in (?:ein )?pdf|als pdf" to "into a pdf", "in (?:ein )?gif|als gif" to "into a gif", "drei s[aä]tze\\w*" to "three sentences", "betrug" to "scam", "unterschreib\\w*" to "sign this", "brief" to "letter", "nimm" to "remove", "aus dem" to "from the", "und" to "and", "(?:per|[uü]ber|via) whats ?app" to "on whatsapp", "zusammenfassung" to "summary", "dokument" to "document", "dann|danach" to "then", "schwarz-?(?:wei(?:ß|ss)|und wei(?:ß|ss))|schwarz wei(?:ß|ss)" to "black and white", "aufnahmeort|den ort|ort" to "location", "(?:diese |die |meine )?audiodatei|audio" to "this recording", "nur (?:eine |die |den )?(?:tondatei|tonspur|audiodatei|ton)" to "only the sound", "per mail" to "by email", "in(?: einen)? text" to "into text", "verbinde\\w*|zusammenf[uü]g\\w*" to "join", "teile|trenne\\w*" to "split", "(?:den |der )?ton" to "sound", "hinzuf[uü]g\\w*|f[uü]ge" to "add", "gr[oö](?:ß|ss)er|vergr[oö](?:ß|ss)er\\w*" to "bigger", "wasserzeichen" to "watermark")),
        Tongue(setOf("quando", "ogni", "se", "più", "meno", "supera", "pagina", "riga", "il", "lo", "la", "questa", "questo", "queste", "questi", "mia", "mio", "dalla", "dal", "una", "un", "togli", "traduci", "riassumi", "trascrivi", "comprimi", "rimpicciolisci", "e", "metti"),
            listOf("adesiv[oi]" to "sticker", "cartone animato|fumetto" to "cartoon", "schizzo|disegno a matita" to "sketch", "ritaglia\\w*" to "crop", "ruota\\w*|gira\\w*" to "rotate", "rallenta\\w*|pi[uù] lent[oa]|met[aà] (?:della )?velocit[aà]" to "slow down", "accelera\\w*|velocizza\\w*|pi[uù] veloce" to "speed up", "al contrario|all'indietro" to "backwards", "firma\\w*" to "sign this", "leggi(?:lo|la|melo)?" to "read out loud", "ad alta voce|a voce alta" to "out loud", "scrivi (?:quello che|cosa)" to "write out", "viene detto" to "what is said", "tabella" to "table", "sottotitol\\w*" to "captions", "verticale" to "vertical", "pi[uù] (?:chiar|luminos)[oa]|schiarisci\\w*" to "brighter", "pi[uù] nitid[oa]" to "sharper", "fototessera|foto (?:per il )?passaporto" to "passport photo", "codice qr" to "qr code", "calendario|agenda" to "calendar", "contatto" to "contact", "accorcia\\w*" to "shorten", "senza (?:audio|suono)" to "without sound", "in (?:foto|immagin[ei])" to "into photos", "in (?:un )?adesivo" to "into a sticker", "in (?:una )?tabella" to "into a table", "nascondi\\w*" to "hide", "indirizzo" to "address", "nome" to "name", "targa" to "number plate", "scrivi\\w*" to "write", "in scala di grigi" to "grayscale",
                       "foto" to "photo", "immagin[ei]" to "image", "video" to "video", "scontrin[oi]|ricevut[ae]" to "receipt", "registrazion[ei]" to "recording", "nota vocale|messaggio vocale|note vocali" to "voice memo", "sfondo" to "background", "posizione" to "location", "password" to "password",
                       "pagina web" to "web page", "articolo" to "article", "testo" to "text", "messaggio" to "message", "biglietto da visita" to "business card", "locandina|manifesto" to "poster", "calendario" to "calendar", "spese" to "expenses", "foglio di calcolo" to "spreadsheet", "attivit[aà]" to "tasks",
                       "rimpicciolisc\\w*|comprim\\w*|riduci\\w*|pi[uù] piccol[oaie]" to "smaller", "togli\\w*|rimuov\\w*|elimina\\w*|cancella\\w*" to "remove", "traduc\\w*|traduci" to "translate", "trascriv\\w*" to "transcribe", "riassum\\w*" to "summarize", "trasforma\\w*|converti\\w*" to "turn",
                       "invia\\w*|manda\\w*" to "send it", "per e-?mail|via e-?mail" to "by email", "per messaggio|via sms|via messaggio" to "by text", "prim[ie]" to "first", "ultim[ie]" to "last", "secondi" to "seconds", "taglia\\w*" to "cut", "in inglese" to "to english", "in italiano" to "to italian", "ad alta voce" to "out loud", "volt[oi]|facc[ei]a?" to "faces", "sfoca\\w*|nascondi\\w*" to "blur", "senza audio|muto|togli\\w* (?:l'audio|il suono)" to "mute", "sottotitoli" to "captions", "in pdf" to "into a pdf", "in gif" to "into a gif", "tre frasi" to "three sentences", "truffa" to "scam", "e|ed" to "and", "(?:su|per|via) whats ?app" to "on whatsapp", "riassunto" to "summary", "documento" to "document", "poi" to "then", "insieme" to "together", "bianco e nero" to "black and white", "luogo" to "location", "questo audio|un audio" to "this recording", "solo (?:l'audio|il suono)" to "only the sound", "in testo" to "into text", "unisci\\w*|unire" to "join", "dividi\\w*|separa\\w*" to "split", "suono|l'audio" to "sound", "aggiungi\\w*" to "add", "pi[uù] grand[ei]|ingrandisc\\w*" to "bigger", "filigrana" to "watermark")),
        Tongue(setOf("senha", "do", "da", "tire", "reduza", "adicione", "som", "quando", "cada", "se", "mais", "menos", "maior", "página", "linha", "o", "os", "as", "esta", "este", "desta", "deste", "nesta", "neste", "meu", "minha", "uma", "um", "coloque", "remova", "traduza", "transcreva", "transforme", "diminua", "e", "para", "áudio"),
            listOf("figurinhas?|adesivos?" to "sticker", "desenho animado|quadrinhos" to "cartoon", "esbo[cç]o|desenho a l[aá]pis" to "sketch", "recort\\w*" to "crop", "gir[ea]\\w*|rotacion\\w*" to "rotate", "desaceler\\w*|mais lent[oa]|c[aâ]mera lenta|metade da velocidade" to "slow down", "aceler\\w*|mais r[aá]pido" to "speed up", "de tr[aá]s para (?:a )?frente|ao contr[aá]rio" to "backwards", "assin\\w*" to "sign this", "leia\\w*|l[eê] (?:pra|para) mim" to "read out loud", "em voz alta" to "out loud", "escreva o que" to "write out", "[eé] dito|foi dito" to "what is said", "tabela" to "table", "legend\\w*" to "captions", "vertical" to "vertical", "mais (?:clar|brilhante|iluminad)\\w*|clarei\\w*" to "brighter", "mais n[ií]tid[oa]" to "sharper", "foto (?:de|para) passaporte|foto 3x4" to "passport photo", "c[oó]digo qr" to "qr code", "agenda" to "calendar", "contato" to "contact", "encurt\\w*" to "shorten", "sem (?:som|[aá]udio)" to "without sound", "em (?:fotos?|imagens|imagem)" to "into photos", "em (?:uma )?(?:figurinha|adesivo)" to "into a sticker", "em (?:uma )?tabela" to "into a table", "escond\\w*" to "hide", "endere[cç]o" to "address", "nome" to "name", "placa do carro" to "number plate", "escrev\\w*" to "write", "em escala de cinza" to "grayscale",
                       "fotos?" to "photo", "imagem|imagens" to "image", "v[ií]deos?" to "video", "captura de tela" to "screenshot", "recibos?|notas? fisca(?:l|is)" to "receipt", "grava[cç][aã]o|grava[cç][oõ]es|[aá]udio" to "recording", "mensagem de voz|nota de voz" to "voice memo", "fundo" to "background",
                       "localiza[cç][aã]o" to "location", "senha" to "password", "p[aá]gina da web|site" to "web page", "artigo" to "article", "texto" to "text", "mensagem" to "message", "cart[aã]o de visita" to "business card", "cartaz" to "poster", "calend[aá]rio|agenda" to "calendar", "despesas" to "expenses", "planilha" to "spreadsheet", "tarefas" to "tasks",
                       "diminu\\w*|reduz\\w*|comprim\\w*|menor" to "smaller", "remov\\w*|tir[ea]\\w*|apag\\w*" to "remove", "traduz\\w*" to "translate", "transcrev\\w*" to "transcribe", "resum\\w*" to "summarize", "transform\\w*|convert\\w*" to "turn", "envi\\w*|mand\\w*" to "send it", "por e-?mail" to "by email", "por (?:mensagem|sms)" to "by text", "primeir[oa]s?" to "first", "[uú]ltim[oa]s?" to "last", "segundos" to "seconds", "cort[ea]\\w*" to "cut",
                       "para (?:o )?ingl[eê]s|em ingl[eê]s" to "to english", "para (?:o )?portugu[eê]s" to "to portuguese", "em voz alta" to "out loud", "rostos?" to "faces", "desfo[cq]\\w*|escond\\w*" to "blur", "sem som|mudo|(?:tir[ea]|remov[ae])\\w* o (?:som|[aá]udio)" to "mute", "legendas" to "captions", "em pdf" to "into a pdf", "em gif" to "into a gif", "tr[eê]s frases" to "three sentences", "golpe" to "scam", "e" to "and", "(?:por|pelo|no) whats ?app" to "on whatsapp", "resumo" to "summary", "documento" to "document", "depois" to "then", "junt[oa]s" to "together", "preto e branco" to "black and white", "lugar|local" to "location", "em texto|para texto" to "into text", "(?:do |o )[aá]udio" to "the sound", "(?:s[oó]|apenas) o (?:som|[aá]udio)" to "only the sound", "junt[ae]\\w*|una|unir|combin\\w*" to "join", "divid\\w*|separ\\w*" to "split", "som" to "sound", "adicion\\w*|coloqu\\w*|coloca\\w*" to "add", "aument\\w*|maior" to "bigger", "marca d['e] ?[aá]gua" to "watermark")),
    )
    private val hi: List<Pair<String, String>> = listOf(
        "स्टिकर" to "sticker", "कार्टून" to "cartoon", "घुमाओ" to "rotate", "घुमा दो" to "rotate", "आधी गति" to "slow down", "आधी रफ़्तार" to "slow down", "आधी स्पीड" to "slow down", "धीमा" to "slow down", "धीमी" to "slow down", "तेज़ करो" to "speed up", "उल्टा चलाओ" to "backwards", "काटो" to "trim", "ज़ोर से पढ़" to "read out loud", "पढ़कर सुनाओ" to "read out loud", "तालिका" to "table", "टेबल" to "table", "सबटाइटल" to "captions", "कैप्शन" to "captions", "साइन करो" to "sign this", "नाम" to "name", "पता" to "address", "क्यूआर कोड" to "qr code", "फोटो में बदलो" to "into photos", "फ़ोटो में बदलो" to "into photos", "जीआईएफ" to "gif", "संपर्क" to "contact", "आवाज़ के बिना" to "without sound",
        "फोटो से पीडीएफ" to "photo into a pdf", "फ़ोटो" to "photo", "फोटो" to "photo", "तस्वीर" to "picture", "वीडियो" to "video", "स्क्रीनशॉट" to "screenshot", "रसीद" to "receipt", "रिकॉर्डिंग" to "recording", "वॉइस मैसेज" to "voice memo", "बैकग्राउंड" to "background", "लोकेशन" to "location",
        "पासवर्ड" to "password", "पीडीएफ" to "pdf", "में बदलो" to "into a", "टेक्स्ट" to "text", "लेख" to "article", "संदेश" to "message", "कैलेंडर" to "calendar", "खर्च" to "expenses", "छोटा" to "smaller", "छोटी" to "smaller", "हटाओ" to "remove", "हटाएँ" to "remove", "हटा दो" to "remove", "अनुवाद" to "translate this text",
        "अंग्रेज़ी में" to "to english", "अंग्रेजी में" to "to english", "हिंदी में" to "to hindi", "सारांश" to "summarize", "लिखो" to "write out", "ज़ोर से पढ़ो" to "read out loud", "चेहरे" to "faces", "छिपाओ" to "hide", "ईमेल करो" to "and email it", "आवाज़ हटाओ" to "mute", "ब्लैक एंड व्हाइट" to "black and white", "और" to "and", "फिर" to "then", "जोड़ दो" to "join", "जगह" to "location", "बड़ा" to "bigger", "बड़ी" to "bigger", "वॉटरमार्क" to "watermark", "आवाज़ जोड़ो" to "add sound", "धोखा" to "scam", "कार्यों" to "tasks")
    private val ja: List<Pair<String, String>> = listOf(
        "ステッカー" to "sticker", "シール" to "sticker", "スタンプ" to "sticker", "漫画" to "cartoon", "アニメ風" to "cartoon", "スケッチ" to "sketch", "回転" to "rotate", "切り抜" to "cut out", "トリミング" to "crop", "短く" to "trim", "スロー" to "slow down", "半分の速度" to "slow down", "半分の速さ" to "slow down", "半分のスピード" to "slow down", "遅く" to "slow down", "速く" to "speed up", "早送り" to "speed up", "逆再生" to "backwards", "音声" to "recording", "文字にして" to "into text", "文字に" to "into text", "音だけ" to "only the sound", "署名" to "sign this", "サイン" to "sign this", "声に出して読" to "read out loud", "表にして" to "into a table", "縦長" to "vertical", "明るく" to "brighter", "証明写真" to "passport photo", "qrコード" to "qr code", "連絡先" to "contact", "住所" to "address", "名前" to "name", "ナンバープレート" to "number plate", "写真に変換" to "into photos", "画像に変換" to "into photos", "ビデオをgif" to "video into a gif", "音なし" to "without sound", "パスワードをかけ" to "lock with a password", "ロック" to "lock",
        "写真" to "photo", "画像" to "image", "動画" to "video", "ビデオ" to "video", "スクリーンショット" to "screenshot", "レシート" to "receipt", "領収書" to "receipt", "録音" to "recording", "ボイスメモ" to "voice memo", "背景" to "background", "位置情報" to "location", "パスワード" to "password", "をpdfに" to "into a pdf", "pdfにして" to "into a pdf",
        "文章" to "text", "テキスト" to "text", "記事" to "article", "メッセージ" to "message", "名刺" to "business card", "カレンダー" to "calendar", "経費" to "expenses", "小さく" to "smaller", "圧縮" to "compress", "消して" to "remove", "削除" to "remove", "取って" to "remove", "翻訳" to "translate", "英語に" to "to english", "日本語に" to "to japanese",
        "文字起こし" to "transcribe", "要約" to "summarize", "まとめて" to "summarize", "読み上げ" to "read out loud", "顔" to "faces", "隠して" to "hide", "ぼかして" to "blur", "メールで送" to "and email it", "音を消して" to "mute", "音を消す" to "mute", "音を消" to "mute", "字幕" to "captions", "gifに" to "into a gif", "白黒" to "black and white", "して、" to " and ", "してから" to " and then ", "結合" to "join", "つなげ" to "join", "一つに" to "into one", "場所" to "location", "外して" to "remove", "解除" to "remove", "大きく" to "bigger", "透かし" to "watermark", "音を付け" to "add sound", "音をつけ" to "add sound", "詐欺" to "scam", "メニュー" to "menu")
    private val zh: List<Pair<String, String>> = listOf(
        "贴纸" to "sticker", "卡通" to "cartoon", "漫画" to "cartoon", "素描" to "sketch", "旋转" to "rotate", "裁剪" to "crop", "剪短" to "trim", "一半的速度" to "slow down", "一半速度" to "slow down", "半速" to "slow down", "放慢" to "slow down", "慢1.5" to "slow down", "慢2" to "slow down", "慢3" to "slow down", "慢4" to "slow down", "慢5" to "slow down", "慢6" to "slow down", "慢8" to "slow down", "慢10" to "slow down", "慢两倍" to "slow down", "慢三倍" to "slow down", "慢四倍" to "slow down", "慢五倍" to "slow down", "慢十倍" to "slow down", "慢动作" to "slow down", "加快" to "speed up", "加速" to "speed up", "倒放" to "backwards", "变成文字" to "into text", "声音" to "sound", "只要声音" to "only the sound", "只保留声音" to "only the sound", "签名" to "sign this", "签字" to "sign this", "读出来" to "read out loud", "念出来" to "read out loud", "变成表格" to "into a table", "做成表格" to "into a table", "表格" to "table", "竖屏" to "vertical", "变亮" to "brighter", "证件照" to "passport photo", "二维码" to "qr code", "联系人" to "contact", "地址" to "address", "名字" to "name", "姓名" to "name", "车牌" to "number plate", "转成图片" to "into photos", "变成图片" to "into photos", "无声" to "without sound", "加密" to "lock with a password", "隐藏" to "hide", "遮住" to "hide",
        "照片" to "photo", "图片" to "image", "视频" to "video", "截图" to "screenshot", "收据" to "receipt", "小票" to "receipt", "录音" to "recording", "语音" to "voice memo", "背景" to "background", "位置" to "location", "密码" to "password", "转成pdf" to "into a pdf", "做成pdf" to "into a pdf", "变成pdf" to "into a pdf",
        "文章" to "article text", "文字" to "text", "网页" to "web page", "消息" to "message", "短信" to "message", "名片" to "business card", "日历" to "calendar", "报销" to "expenses", "变小" to "smaller", "缩小" to "smaller", "压缩" to "compress", "去掉" to "remove", "删除" to "remove", "去除" to "remove", "翻译" to "translate", "成英文" to "to english", "成英语" to "to english", "成中文" to "to chinese",
        "转成文字" to "transcribe", "总结" to "summarize", "摘要" to "summarize", "朗读" to "read out loud", "人脸" to "faces", "打码" to "blur faces", "发邮件" to "and email it", "用邮件" to "by email", "静音" to "mute", "字幕" to "captions", "转成gif" to "into a gif", "黑白" to "black and white", "然后" to " and then ", "并且" to " and ", "合并" to "join", "地点" to "location", "变大" to "bigger", "放大" to "bigger", "水印" to "watermark", "加上声音" to "add sound", "加声音" to "add sound", "诈骗" to "scam", "菜单" to "menu")
}


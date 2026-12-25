package com.handytools.app.tools.builder

/**
 * "Describe it", what was really asked (23 Dec: "take the password off a pdf and shrink it" was built as shrink and LOCK). A word like
 * password, sound or location says nothing about which way round the job goes, so that is settled here, before any rule sees the word:
 * the opposite of what a step does is taken out of the sentence and either sent to the tool that does it or said to be missing. And
 * when the plan is made, every part of the sentence has to be in it or be named. Pure, and unit-tested both ways round.
 */
object PlanSaid {
    /** What's left to plan ([rest]), what no step does ([missing]), and the tool of Tenzy's own that does the first of those ([route]). */
    class Heard(val rest: String, val missing: List<String>, val route: String?, /** What it's about, when the words left don't say: "shrink it". */ val thing: String = "")

    private const val THE = """(?:(?:the|a|an|my|its|it's|any|all|this|that|these|those|some|every|whole|old|new|pdf|file|video|photo|picture|clip|document|of|from|on|in|la|el|los|las|le|les|il|lo|gli|das|die|den|der|dem|o|os|as|um|uma|un|una|une|ein|eine|du|de|del|do|da|dal|dalla|vom|von|mein|meine|meinem|meiner|meinen|mi|ma|mon|mia|mio|meu|minha|pdfの|pdf的|的|の)(?:'s)? ){0,5}"""
    /** Taken away: "remove the N", "take the N off", "take off the N", "get rid of the N". */
    private fun off(n: String) = """\b(?:remove|delete|drop|strip|clear|disable|erase|kill|ditch|crack|bypass|break|undo|lose|get rid of|rid of|take off|take out|turn off|switch off|strip out|peel off|take away|cancel|no longer (?:need|want)s?) $THE(?:$n)\b|""" +
        """\b(?:take|get|pull|rip|turn|switch|put|strip|peel) $THE(?:$n)(?: \w+)? (?:off|out|away|down)\b|""" +
        // The verb last, as German, Hindi and Japanese have it: "Passwort vom PDF entfernen".
        """\b(?:$n) (?:(?:vom|von|aus|dem|der|den|einem|einer|meinem|pdf|file|video|photo|from|to|the|my|it|を|は|も) ){0,3}(?:remove|delete)\b"""
    /** Put there: "add N", "put the N back", "turn the N on". */
    private fun on(n: String) = """\b(?:add|insert|include|restore|turn on|switch on|bring back|put back|put in|put on|enable|attach|give (?:it|me|this)) $THE(?:$n)\b|\b(?:put|turn|switch|bring|get) $THE(?:$n)(?: (?!off|out|away|down|in|on|of|from)\w+)? (?:back|on|up)\b"""

    private class Way(val what: String, val route: String?, val pattern: String, val only: String? = null, /** The words the rules should read in its place. */ val instead: String = " ", val thing: String = "photo", /** Never when these are said. */ val unless: String? = null)
    private const val PDFISH = """\b(?:pdfs?|files?|documents?|docs?|statement|contract|it|this)\b"""
    private const val NOT_PLACES = """(?!(?:an? |the |my |one |his |her |their |our )*(?:single |new |running )?(?:pdf|file|folder|spread ?sheet|sheet|excel|table|list|calendar|contacts?|order|e-?mail|message|whats ?app|zip|qr|code|album|vault|expenses?|notes?|text|words?|english|spanish|french|german|italian|hindi|japanese|chinese|portuguese|row|column|log|collage|grid|frame|square|gif|video|slideshow|checklist|to-?do|planner|tasks?|one\b|row\b|phone|gallery|drive|cloud|black and white|colou?r|top|bottom|corner|middle|end|start|front|back\b|side))"""

    private val ways = listOf(
        Way("a zip's password", null, """\b(?:unlock|open|crack|lock|protect) $THE?zips?\b.*|\bpassword\b.{0,30}\bzips?\b|\bzips?\b.{0,20}\bpassword\b""", only = """\bzips?\b.*(?:password|lock)|(?:unlock|crack|lock|protect|password).*\bzips?\b"""),
        Way("taking details out of a text", null, """\b(?:remove|delete|take out|strip|erase|get rid of) $THE(?:\w+ )?(?:e-?mail ?address(?:es)?|e-?mails|links?|phone ?numbers?|web ?addresses|urls?|names?|numbers?)\b(?: (?:from|in|out of))?""", only = """\b(?:text|message|e-?mail|list|notes?|paragraph|article)\b""", thing = "text"),
        Way("blurring the background", "media", """\bblur\w* $THE?background\b|\bbackground (?:\w+ )?blur\w*\b"""),
        Way("telling if a photo is real", null, """\b(?:is|if|whether) (?:this|that|the|my) (?:photo|picture|image|video|clip) (?:is )?(?:\w+ )?(?:fake|real|genuine|ai|edited|photoshopped)\b"""),
        Way("cutting out the middle", null, """\b(?:cut|take|remove|delete|chop|snip) (?:out )?(?:the |a )?(?:middle|centre|center)(?: (?:part|bit|section))?(?: out)?\b""", thing = "video"),
        Way("hiding all but one part", null, """\b(?:hide|cover|blur|black out) (?:everything|all of it|it all|all)(?: \w+){0,2} (?:except|but|apart from)\b(?: \w+){0,8}"""),
        Way("taking a password off a PDF", "pdfprotect", off("(?:pass ?words?|pass ?codes?|locks?|protection|encryption|security|restrictions?)") + """|\b(?:unlock|un-lock|decrypt|unprotect|unencrypt)\w*\b|\b(?:open|opens|work|works) without (?:a |the |needing a |needing the |any )?password\b|\bstop\w* asking (?:me )?for (?:a |the )?password\b""", thing = "pdf"),
        Way("putting sound back into a video", null, """\bun-?mute\w*\b|""" + on("(?:sound|audio|volume)"), thing = "video"),
        Way("taking captions off a video", null, off("(?:captions?|sub-?titles?)"), thing = "video"),
        Way("taking a watermark off", null, off("(?:water ?marks?|logos?|date ?stamps?|time ?stamps?|dates?)")),
        Way("taking something off a photo", null, off("(?:stickers?|emojis?|frames?|borders?|filters?|memes?|arrows?|drawings?|doodles?|overlays?)")),
        Way("putting a sticker on a photo", null, """\b(?:put|add|stick|place) (?:a |some |the |an )?(?:\w+ )?(?:stickers?|emojis?) (?:on|onto|in|to) (?:my |the |this |a )?(?:photos?|pictures?|images?|videos?|clips?)\b"""),
        Way("taking a signature off", null, off("signatures?")),
        Way("adding a location to a photo", null, on("(?:locations?|gps(?: \\w+)?|geo ?-?tags?|place it was taken)")),
        // "Unblur my photo", "remove the blur from this picture": a soft photo made sharper, as the iPhone does. Faces, plates or words that were covered are another thing (below).
        Way("", null, """\b(?:un-?blur|de-?blur)\w*\b|\b(?:remove|take off|take out|get rid of|undo|fix|clear|lose|reduce) (?:the |any |all |that |this )?(?:blur|blurriness|blurring|blurry(?: bits?| parts?)?)\b(?! (?:effect|filter))""", only = """\b(?:photos?|pictures?|images?|selfies?|shots?|pics?)\b""", unless = """\b(?:faces?|plates?|numbers?|names?|address|details|text|words|hidden|covered|censor\w*|pixel\w*|mosaic|emojis?|black bars?|blurry (?:photos|pictures|images|shots|pics)|all (?:my |the )?(?:photos|pictures)|gallery|phone)\b""", instead = " sharpen "),
        Way("showing what was hidden or blurred", null, """\b(?:un-?blur|un-?hide|uncover|reveal|un-?redact|uncensor|de-?pixel\w*|un-?mask)\w*\b(?: (?:the |my |their |all |any |his |her |those )*(?:\w+ )?(?:faces?|plates?|numbers?|names?|address|details|text|words))?|\bshow (?:me )?(?:the |their |my |his |her |those )?(?:hidden |blurred |covered )?(?:faces?|(?:number )?plates?|names?|numbers?)\b(?! (?:in|as) (?:a|an|one) )|""" + off("(?:blur|mosaic|pixel(?:s|ation|ization)|censor(?:ing|ship)?|black bars?|emojis?)")),
        Way("making a PDF black and white", null, """\b(?:make |turn |print )?(?:this |my |the |a )?(?:\w+ )?pdf (?:in)?(?:to )?(?:black and white|gr[ae]y ?scale)(?: so (?:that )?it (?:prints|is|costs) \w+(?: to print)?)?""", thing = "pdf"),
        Way("taking the writing off a photo", null, """\b(?:take|get|clean|wipe) $THE(?:writing|lettering|text|words|caption) off\b(?! (?:the|this|my|a) (?:pdf|page|letter|screenshot|receipt|label|sign|menu))|\b(?:take off|remove|erase|delete|get rid of|clear|wipe off|rub out) $THE(?:writing|lettering|text|words|caption)\b""", only = """\b(?:photos?|pictures?|images?|selfies?|memes?)\b"""),
        Way("adding them up", null, """\b(?:add|sum|tot|total) up $THE(?:totals?|amounts?|numbers?|receipts?|prices?|bills?|costs?)\b|\b(?:add|total|tot) (?:them|these|those|all of them) up\b""", instead = " read ", thing = "receipt"),
        Way("correcting the spelling", null, """\b(?:fix|correct|check|mend) $THE(?:spelling|typos?|grammar|mistakes|punctuation)(?: (?:in|of|on))?\b""", only = """\b(?:and|then)\b|,""", thing = "text"),
        Way("reading a Word file", null, """\bword (?:document|doc|file)s?\b|\bdocx?\b""", only = """\b(?:in)?to (?:a |an )?pdf\b""", instead = " text ", thing = "text"),
        Way("making it bigger", "media", """\b(?:enlarge|upscale|up-?size|magnify|blow up|scale up)\w*\b|\bblow (?:it|this|my \w+|the \w+) up\b|\b(?:make|get|want|need) (?:it|this|them|these|my \w+|the \w+|a \w+) (?:\w+ )?(?:bigger|larger|higher res\w*)\b|\bincrease (?:the |its |my )?(?:\w+ )?(?:size|resolution|dimensions|pixels)\b|\bbigger\b(?! than)|\bto a (?:bigger|larger|higher) (?:size|resolution)\b"""),
        Way("making text longer", "textstudio", """\b(?:longer|expanded|more detailed) (?:version|text|message|email|answer|letter)\b|\bmake $THE?(?:text|message|email|note|letter|paragraph|essay) (?:\w+ )?longer\b|\bexpand (?:on )?$THE?(?:text|message|email|note|notes|letter|paragraph|it|this)\b""", thing = "text"),
        Way("making a video or recording longer", null, """\b(?:make|get) (?:it|this|my (?:video|clip|recording)|the (?:video|clip|recording)) (?:\w+ )?longer\b|\bextend (?:it|this|my \w+|the \w+)\b""", thing = "video"),
        Way("adding pages to a PDF", null, """\b(?:add|insert|put in) (?:a |an |another |more |some |one |two |extra |new |blank |empty |the )*pages?\b(?! numbers?)(?: \d+)?""", thing = "pdf"),
        Way("making it darker", null, """\bless bright\b|\b(?:make|get|want) (?:it|this|my \w+|the \w+) (?:\w+ )?(?:darker|dimmer)\b|\b(?:darker|darken\w*|dimmer|less colou?rful|less saturated)\b"""),
        Way("splitting it into separate files", "docs", """\b(?:split|separate|break|divide|cut|burst) (?:up )?$THE?(?:pdfs?|pages|document)\b(?: (?:up |apart )?(?:in|into|to) (?:\w+ ){0,2}(?:pages|files|pdfs|documents|ones|parts|pieces))?(?! (?:from|with|between)|(?: pages?)? ?\d)|\binto separate (?:files|pdfs|pages|documents|ones)\b|\beach page (?:as|into|in|to) (?:its own|a separate|a new|one)\b|\bone (?:file|pdf) (?:per|for each|for every) page\b|\bun-?merge\w*\b""", only = """\bpdfs?\b|\bdocument\b|\bpages?\b""", thing = "pdf"),
        Way("a wide video", null, """\b(?:turn |make |change |convert |flip |from |my |a |the |this )*(?:vertical|tall|portrait)? ?(?:video|clip)? ?\b(?:in)?to (?:a )?(?:landscape|horizontal|wide\w*|16:9)\b|\b(?:make|crop|get|want|need|turn) (?:it|this|my (?:\w+ )?(?:video|clip)|the (?:\w+ )?(?:video|clip)|a (?:\w+ )?(?:video|clip)) (?:landscape|horizontal|wide\w*|16:9)\b""", only = """\b(?:videos?|clips?|vertical)\b""", thing = "video"),
        Way("taking the start or the end off a video", "video", """\b(?:(?:remove|delete|drop|lose|skip|get rid of|cut off|take off|cut out|chop off|trim off) (?:the |my )?(?:first|last|opening|final) (?:\w+ )?(?:seconds?|secs?|minutes?|mins?|part|bit)(?: (?:off|from|of|out of|away))?|(?:cut|chop|trim|take|snip) (?:the |my |los |las |les |die |i |gli |le |os |as )?(?:first|last|opening|final) (?:\w+ )?(?:seconds?|secs?|minutes?|mins?|part|bit) (?:off|from|out of|away|del|de|du|dal|do|da|(?:\w+ ){1,3}(?:remove|off|away)))\b""", only = """\b(?:videos?|clips?|movies?|recordings?|footage)\b""", thing = "video"),
        Way("taking pages out of a PDF", "pdfpages", """\b(?:remove|delete|drop|take out|get rid of|cut|lose|skip) (?:the |my |all )?(?:(?:first|last|blank|empty|second|third) (?:\w+ )?)?pages?\b(?: \d+(?: ?(?:-|to|and|,) ?\d+)*)?(?: (?:from|of|off|out of|in))?|\b(?:remove|delete|drop|cut|lose|skip|get rid of) (?:\w+ ){0,4}pages? \d+(?: ?(?:-|to|and|,) ?\d+)*""", only = """\bpdfs?\b""", thing = "pdf"),
        Way("", null, """\b(?:drop|remove|lose|delete|without|ditch|no) (?:the )?(?:picture|images?|video part|visuals) (?:from|of|in|off)\b""", only = """\b(?:videos?|clips?|movies?)\b""", instead = " keep only the sound from ", thing = "video"),
        Way("stopping a GIF from looping", null, """\bstop\w* .{0,16}\bloop\w*\b|\b(?:not|no|without|from) loop\w*\b|\bplay(?:s)? (?:only )?once\b"""),
        Way("a chart", null, """(?:\b(?:turn|make|convert|change) (?:this|my|the|a) \w+ )?\b(?:in|to|into|as|make|draw|create|build|give me|show me) (?:me )?(?:it )?(?:a |an )?(?:\w+ )?(?:charts?|graphs?|diagrams?)\b""", thing = "text"),
        Way("a Word file", null, """\b(?:make|turn|change|convert|get|save|put) (?:\w+ ){1,8}?(?:in|to|into|as) (?:a |an )?(?:editable )?(?:microsoft )?word(?: file| doc\w*)?\b""", only = """\bpdfs?\b""", instead = " turn my pdf into text ", thing = "pdf"),
        Way("splitting a video into parts", null, """\b(?:split|divide|break|cut) (?:up )?$THE?(?:video|clip|movie|recording)s? (?:up |in |into )""", thing = "video"),
        Way("opening a zip", "fileviewer", """\bun-?zip\w*\b|\bextract $THE?(?:\w+ )?zip\b|\bopen $THE?zip\b"""),
        Way("adding color to a black and white photo", null, """\bmake (?:it|this|my (?:old )?(?:photo|picture|pic)|the (?:old )?(?:photo|picture)|this (?:old )?(?:photo|picture)) (?:in )?colou?r(?:ed)?\b|\bcolou?ri[sz]e\w*\b(?: (?:my|this|the|a|an|these|old)){0,2}(?: black[- ]?and[- ]?white)?|\bcolou?r (?:in )?(?:this|my|the|an?|it|these|old)\b(?! (?:text|words|in\b))(?: (?:old )?black and white)?|\b(?:(?:my |this |the |a )?black and white (?:photo |picture )?)?(?:back )?(?:in)?to (?:full )?colou?r\b(?! \w*(?:photo|picture))|""" + "(?:" + on("colou?rs?") + """)(?: (?:to|in|into) (?:my |this |the |a |an |these )*(?:old )?black[- ]?and[- ]?white)?"""),
        Way("", null, """(?!\b(?:get|pull|rip) )(?:""" + off("(?:sound|audio|volume)") + ")", only = """\b(?:videos?|clips?|movies?|footage|film|reel|captions?|sub-?titles?)\b""", instead = " mute "),
        Way("", null, off("colou?rs?"), instead = " black and white "),
        Way("", null, """\b(?:less|not so|not too|not) formal\b|\binformal\b|\b(?:more )?casual\b""", instead = " friendlier "),
        Way("a different background", "media", """\b(?:add|change|swap|replace|put in|put|insert|give (?:it|me|this)|use) $THE(?!(?:plain |solid |pure )?(?:white|transparent|plain|clear))(?:different |nicer |better |\w+ )?background\b(?: behind (?:me|us|him|her|them|it))?(?! (?:music|song|noise|sound|to (?:plain |pure )?(?:white|transparent)))"""),
    )

    /** Things kept, or said not to be done: "keep the sound", "don't lock it", "without losing the color". Nothing is made of them. */
    private const val DOING = """(?:remov|lock|shrink|compress|blur|hid|hide|crop|mut|trim|translat|convert|resiz|watermark|send|e-?mail|delet|chang|touch|cut|los|reduc|summari[sz]|add|us|need|ask|affect|ruin|stretch|encrypt|protect|sign|rotat|tak)\w*"""
    private val leave = Regex("""\b(?:don'?t|do not|never|but not|no need to|instead of|rather than|not) (?:\w+ )?$DOING(?: (?!and\b|then\b|but\b)\w+){0,5}|\bwithout $DOING(?: (?!and\b|then\b|but\b)\w+){0,5}|\b(?:keep|leave|but with|still with|with its) (?:the |its |my |all the |all )?(?:sound|audio|location|background|colou?rs?|captions?|quality|faces?|password|names?|numbers?|metadata|original \w+)(?: (?:on|in|as it is|alone|there|untouched))?\b|\bwith (?:the|its|my) (?:location|metadata|original \w+)\b(?! (?:\w+ ){0,2}(?:removed|taken|stripped|off|out|gone|deleted|hidden|cleared|erased|wiped)\b)|\b(?:no|without) (?:a |an |any )?(?:pass ?word|water ?mark|captions?|sub-?titles?)\b""")
    private val place = Regex("""\b(?:put|place|drop|move|stick|paste|send|transport) (?:me|us|him|her|them|it|myself|my (?!name|logo|signature|initials|handle|address|company|details|receipts?|photos?|files?)\w+(?! (?:into|in|to) (?:a|one|the) pdf)|the (?:person|dog|cat|car|baby|man|woman|kids?|product|subject)) (?:right )?(?:on|in|at|onto|into|in front of|next to|under|inside|by) $NOT_PLACES(?:an? |the |my )?(?!(?:it|them|this|that)\b)([\w' ]{3,40}?)(?= (?:and|then|but|with|so)\b|[,.;]|\s*$)""")
    private const val SCENES = """\b(?:beach|spaces?|moon|jail|prison|paris|eiffel tower|island|castle|snow|jungle|mountains?|desert|forest)\b"""
    private val scenes = Regex("""\b(?:beach|space|moon|jail|prison|paris|eiffel|island|shark|dinosaur|red carpet|stage|castle|snow|jungle|city|mountains?)\b""")

    /** The sentence, tidied and in English, with everything asked the other way round taken out of it. */
    fun hear(s0: String, raw: String = s0): Heard {
        var s = " " + s0.trim() + " "; val missing = ArrayList<String>(); var route: String? = null; var thing = ""
        // "Take the sound from a video and save it" keeps the sound; "take the sound out of it" loses it.
        s = s.replace(Regex("""\b(?:take|get|grab|pull|rip) (?:just )?(?:the |its )?(?:sound|audio|music|song) (?:from|out of|off) (?=.*\b(?:save|as (?:a|an|my)|into|ringtone|mp3|listen|make|use it|transcri\w*|(?:write|type) (?:it|this|that|everything|what))\b)"""), "keep only the sound from ")
        // The captions as a text are what was said, written down.
        s = s.replace(Regex("""\b(?:save|get|export|extract|pull|copy|download) (?:the |my )?(?:captions?|subtitles?) (?:from|of|out of|in|on) (?=.*\b(?:text|words|file|note|document|txt)\b)"""), "write out what is said in ")
        // A voice note made of a letter is the letter read aloud; a letter made of a voice note is what was said.
        s = s.replace(Regex("""\bmake (?:me )?(?:a |an )?(?:voice (?:note|memo|message)|recording|audio(?: file)?) (?:out of|from|of) ((?:my |this |the |a |an )?\w+(?: \w+)?)"""), "read $1 out loud")
            .replace(Regex("""\b(voice (?:note|memo|message)|voice ?mail|recording) (?:in)?to (?:a |an )?(?:\w+ )?(letter|document|essay|e-?mail|article)\b""")) { m -> m.groupValues[1] + " into text" + if ("mail" in m.groupValues[2]) " and email it" else "" }
        // "Stamp paid on it": those words, not the signature.
        s = s.replace(Regex("""\bstamp (?!(?:my|the|a|an|it|this|today\w*|date\w*|signature|name|and|on)\b)(?:it )?(\w+) (?:on|across|over|in) (?:my |this |the |an? )?"""), "watermark saying $1 on my ")
        // "Into a spanish audio": the language and the kind of thing are two jobs.
        s = s.replace(Regex("""\b(?:in)?to an? (english|spanish|french|german|italian|portuguese|hindi|japanese|chinese|arabic|russian|korean|dutch|polish|turkish|greek) (audio|speech|recording|pdf|text)\b"""), "to $1 and into $2")
        // "Speed up my slow motion video": how it is now, not what's wanted.
        if (Regex("""\bspeed\w* (?:\w+ ){0,3}?up\b|\bfaster\b|\bspeed up\b""").containsMatchIn(s)) s = s.replace(Regex("""\bslow(?:ed)?(?:[- ]?mo(?:tion)?)? (?=video|clip|footage|movie)"""), "")
        if (Regex("""\bslow\w* (?:\w+ ){0,3}?down\b|\bslower\b""").containsMatchIn(s)) s = s.replace(Regex("""\b(?:fast|sped[- ]up) (?=video|clip|footage|movie)"""), "")
        // "Don't let anyone copy it" is a job, not something to leave alone.
        if (!Regex("""\b(?:don'?t|do not) (?:let|allow|want)\b""").containsMatchIn(s)) s = leave.replace(s) { if (Regex("""\bnot? (?:e-?mail|text|formal)""").containsMatchIn(it.value)) it.value else " " }
        // "…, not a video", "but not aloud": what it shouldn't be is never what it starts from or a job.
        s = s.replace(Regex("""(?:,| but| and) ?(?:just |please )?not (?!(?:too|so|more|less|only|just|all|any\w*|formal|under|over|bigger|smaller|sure|working|yet)\b)(?:(?:a|an|the|my|as|in|into|by|via|to|out) )*\p{L}+(?= *(?:$|,|;|\.| and\b| but\b| then\b))"""), " ")
        // "Don't lock my pdf, just shrink it": the PDF goes with those words, and is still what it's about.
        if (named(s) == null) named(s0)?.let { thing = it }
        // "Play my video at half speed" is a change to it, not a wish to watch it.
        s = s.replace(Regex("""\bplay (?=(?:my|the|this|it|a|these)\b.*\b(?:speed|faster|slower|slow(?:ly| motion)|backwards?|in reverse)\b)"""), "make ")
        // "This Hindi lecture" is a lecture; which language is spoken in it is read from the whole sentence.
        s = s.replace(Regex("""\b(this|my|the|an?|our|that) (?:${TextTidy.LANGUAGES.joinToString("|") { it.second.lowercase() }}) (?=(?:recording|lecture|meeting|interview|talk|podcast|voice|audio|speech|video|clip|film|call)\b)"""), "$1 ")
        // "It should become a PDF"
        s = s.replace(Regex("""\b(?:should|must|needs? to|has to|ought to) (?:become|be|turn into) (an?|one) """), "into $1 ")
        // "Darker, not brighter"
        s = s.replace(Regex("""(?:,|\bbut| and)? ?\bnot (?:too )?\w+er\b"""), " ")
        for (w in ways) {
            val rx = Regex(w.pattern)
            if (w.only != null && !Regex(w.only).containsMatchIn(s)) continue
            if (w.unless != null && Regex(w.unless).containsMatchIn(s)) continue
            val hit = rx.find(s) ?: continue
            // "…so I can see the background" isn't an order; "too big" is about small.
            s = rx.replace(s, w.instead)
            if (w.what.isNotEmpty()) { if (missing.isEmpty()) { route = w.route.takeUnless { it == "media" && named(s0)?.let { t -> Regex("pdf|video|clip|recording|audio|voice|text|message|article").containsMatchIn(t) } == true }; thing = named(s0) ?: w.thing }; missing += w.what }
        }
        place.find(s)?.let { m -> s = s.replaceRange(m.range, " "); if (missing.isEmpty()) { thing = "photo"; route = if (scenes.containsMatchIn(m.value)) (if (Regex("""\bbeach|stage|snow|castle|jungle|city|mountain""").containsMatchIn(m.value) && Regex("""\b(?:videos?|clips?|movies?|film|footage)\b""").containsMatchIn(s0)) "videofx" else "scenes") else null }; missing += quoted((place.find(" " + raw.lowercase() + " ") ?: m).value) }
        // "A sticker of my dog on a beach": where it should be, unless that's where the photo was taken.
        if (missing.none { it.startsWith("“") }) Regex("""\b(?:on|in|at) (?:a |the |an )?(?:\w+ )?$SCENES""").find(s)?.takeIf { m -> !Regex("""\b(?:photos?|pictures?|selfies?|videos?|clips?|taken|me|us)(?: \w+){0,2} $""").containsMatchIn(s.substring(0, m.range.first)) }?.let { m -> s = s.replaceRange(m.range, " "); missing += quoted(m.value.replace("spaces", "space")) }
        // "Turn off the sound and turn on captions": only a video has both.
        if (thing.isEmpty() && !Regex(THINGS).containsMatchIn(s) && Regex("""\b(?:captions?|sub-?titles?|mute)\b|\bturn off the sound\b""").containsMatchIn(s)) thing = "video"
        val rest = s.replace(Regex(" +"), " ").trim().trim(',', ';', '.').trim().replace(Regex("""^(?:and|then|but|also)\b|\b(?:and|then|but|also)$"""), "").trim()
            // "My pdf and turn it into text" (the unlocking taken out) reads "turn my pdf into text".
            .let { r -> Regex("""^((?:(?:my|the|a|an|this|these|that) )?(?:\w+ )?$THINGS)(?:,| and| then| and then)+ (.*?)\bit\b(.*)$""").find(r)?.let { m -> (m.groupValues[2] + m.groupValues[1] + m.groupValues[3]).trim() } ?: r }
        return Heard(if (thing.isNotEmpty() && named(rest) == null) (if (Regex("""\bit\b""").containsMatchIn(rest)) rest.replaceFirst(Regex("""\bit\b"""), "my $thing") else "$rest $thing").trim() else rest, missing, route, thing)
    }
    private const val THINGS = """\b(?:pdfs?|photos?|pictures?|images?|videos?|clips?|recordings?|audio|text|email|message|screenshots?|receipts?|page|article|link|voice|notes?|letter|menu|document)\b"""
    /** The thing the sentence starts from: "unlock my pdf and turn it into text" is about the PDF. */
    private fun named(s: String): String? = Regex("""(?<!\b(?:into|to|as)(?: (?:a|an|one|my|the))? )$THINGS""").find(" $s ")?.value
    private fun quoted(s: String) = "“" + s.trim().take(60).replace("blackandwhite", "black and white") + "”"

    /** A plan the rules made from words that ask for something, not only from the thing named: "this pdf" alone is no job. */
    fun asks(rest: String): Boolean {
        if (PlanReader.read(rest).jobs.isNotEmpty()) return true
        val bare = rest.replace(Regex(THINGS), " ").replace(Regex("""\b(?:the|a|an|my|this|that|these|those|it|them|its|of|from|to|in|on|for|me|i|want|please|can|you|and|then|with|file|files|pieces|parts|email|send|share)\b"""), " ")
        return bare.any { it.isLetter() } && ChainPlanner.rules(rest) != null
    }

    // MARK: What nobody picked up

    private val split = Regex("""\s*(?:,(?!\d)|，|;|、|。|\.(?= |$)|\band then\b|\bthen\b|\band also\b|\balso\b|\band\b|\bplus\b|&|\bbut\b|\bafter that\b|\bfinally\b)\s*""")
    private const val VERB = """(?:put|add|make|turn|change|give|swap|replace|insert|draw|paint|move|place|colou?r|remove|delete|erase|take|get|find|play|show|print|post|upload|order|book|call|count|measure|calculate|fill|sign|rotate|crop|flip|merge|split|join|group|sort|name|rename|label|tag|round|animate|sing|dance|zoom|blend|mix|record|number|mark|highlight|underline|circle|frame|decorate|write|tell|check|compare|schedule|share|sharpen|smooth|whiten|lighten|darken|straighten|mirror|bend|melt|age|dress|spin|bounce|build|create|generate|invent|design|bake|cook|pay|buy|open|close|connect|sync|track|scan|read|copy|send|email|text|blur|hide|cover|shrink|compress|translate|summari[sz]e)"""
    private const val POLITE = """^(?:please |can you |could you |i want (?:it )?to |i need (?:it )?to |to |just |help me |let me |it should |should |must |will )*"""
    // A verb we know, or any word that does something to "it", "the…", "my…": "burn it to a dvd".
    private val order = Regex("""$POLITE$VERB\b|$POLITE(?!(?:in|on|with|for|to|from|of|the|a|an|my|it|is|are|was|so|at|by|as|all|each|one|two|three|this|that|these|those|if|when|because|i|we|you|he|she|they|only|not|no|or|into|under|over|between|after|before|called|named|saying|like|same|first|last|every|than|its|some|any|both|here|there|now|today|above|below|about|up|down|off|out|use|using|include|including)\b)[a-z]+ (?:it|them|me|us|a|an|the|my|this|that|some)\b""")
    /** Orders that only say where it starts or that the thing be built: nothing to do for them. */
    private val idle = Regex("""^(?:please |can you |could you |i want to |i need to |to |just |help me |let me )*(?:(?:take|get|open|choose|pick|grab|snap|use|import|load|scan|read|copy|find|check) (?:it|this|that|them|these|those|me|a|an|the|my|some|one|each|every|all|from)?\b(?: \w+){0,4}|(?:make|build|create|give|get|show|tell|send|do) (?:me |it |this |that |us )?(?:a |an |the |my |one )?(?:tool|it|this|that|back|work|ready|quick\w*|easy|nice|good|for me|to me|result|answer|copy|same)?(?: (?:for|to|with|when|from) \w+(?: \w+)?)?|(?:save|share|send|post|upload|print|name|put|call|share) (?:it|them|this|that|me)?(?: (?:to|in|on|with|as|for|back|here|there)(?: \w+){0,4})?)$""")

    /** The parts of [rest] that are orders and that the finished tool does nothing about, in the person's own words. */
    fun leftOver(rest: String, c: Chain, raw: String = rest): List<String> {
        val thing = when (c.start) { Kind.IMAGE -> "photo"; Kind.VIDEO -> "video"; Kind.PDF -> "pdf"; Kind.AUDIO -> "recording"; else -> "text" }
        val whole = { x: String -> x.replace("black and white", "blackandwhite") }
        val parts = split.split(" ${whole(rest)} ").map { it.trim() }.filter { it.isNotEmpty() }
        // In another language the verb may be one we don't know: there, a part nothing was made of is named whatever its words are.
        val foreign = PlanReader.english(raw) != raw
        if (parts.size < 2) return if (guessed(rest, c)) listOf(quoted(raw)) else emptyList()
        // Said back in the person's own words, also when they were read in another language.
        val own = (if (foreign) spoken else split).split(" ${whole(raw.lowercase())} ").map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it.size == parts.size } ?: parts
        return parts.indices.filter { n -> val p = parts[n]
            // "A screenshot, blur the faces and send it" was put as "send a screenshot": what's made can always be sent.
            if (Regex("""(?:send|share) (?:it|them|this|that|the (?:result|file)|(?:a|an|my|the|this) (?:\w+ )?$THINGS)""").matches(p)) return@filter false
            (order.containsMatchIn(p) && !idle.matches(p) || foreign && !Regex("""(?:por favor|s'?il (?:te|vous) pla[iî]t|bitte|per favore|send it|please|gracias|merci|danke|grazie|obrigad[oa])(?: by \w+)?""").matches(p) && p.replace(Regex(THINGS), " ").count { it.isLetter() } >= 5) && !(Regex("""\btell me (?:if|whether|what)\b""").containsMatchIn(p) && c.steps.any { it.block == Block.SCAM_CHECK || it.block == Block.READ_CODE || it.block == Block.DESCRIBE }) && PlanComplete.beyond(" $p ").isEmpty() && ChainPlanner.ending(p) == null && ChainPlanner.timing(p) == null &&
                PlanComplete.wanted(" $p ", c).isEmpty() && !done(p, thing, c) || PlanProof.undone(p, c)
        }.map { quoted(own[it]) }.distinct()
    }

    /** The parts of a sentence [tool] does, and the rest of it when the rest asks for something steps can do. */
    fun apart(text: String, tool: PlanCheck.BuiltIn): Pair<List<String>, String> {
        val parts = split.split(" ${PlannerWords.tidy(PlanReader.english(text))} ").map { it.trim() }.filter { it.isNotEmpty() }; if (parts.size < 2) return emptyList<String>() to ""
        val own = parts.filter { PlanCheck.builtIn(it)?.route == tool.route }; val rest = parts - own.toSet()
        // "Make a slideshow and shrink it": the second job is for what the tool makes, not for the photos.
        if (tool.route in makers && parts.first() in own) return emptyList<String>() to ""
        val thing = own.firstOrNull()?.let { Regex(THINGS).findAll(it).lastOrNull()?.value }.orEmpty()
        if (own.isEmpty() || rest.none { p -> PlanReader.read("$p $thing").jobs.isNotEmpty() }) return emptyList<String>() to ""
        val said = rest.joinToString(" and ")
        return own to if (Regex(THINGS).containsMatchIn(said) && !Regex("""\bit\b""").containsMatchIn(said)) said else "$said $thing".trim()
    }

    /** Where one part ends and the next begins, in any of the nine languages. */
    private val spoken by lazy { Regex(split.pattern + """|\s+(?:y|e|et|und|puis|luego|dann|poi|depois|और|फिर)\s+|然后|并且|して、|してから""") }
    /** The parts of a sentence as they were written. */
    internal fun clauses(ask: String): List<String> = spoken.split(ask).filter { it.isNotBlank() }
    /** Tools that hand back something new, which "it" then means. */
    private val makers = setOf("animate", "trailer", "beatreel", "collage", "comicstrip", "stitch", "zipmaker", "scenes", "pdfconvert", "gifmaker", "ringtone")
    /** Only one thing was asked for: a plan that misses a word of it is another plan. */
    fun single(s: String): Boolean = split.split(" $s ").count { it.isNotBlank() } < 2
    /** Two jobs for two tools ("join my voice memos and cut the silences"): the part [tool] doesn't do, and the one that does. */
    fun second(text: String, tool: PlanCheck.BuiltIn): Pair<List<String>, PlanCheck.BuiltIn?> {
        val read = PlannerWords.tidy(PlanReader.english(text)); val parts = split.split(" $read ").map { it.trim() }.filter { it.isNotEmpty() }; if (parts.size < 2) return emptyList<String>() to null
        // Named in the person's own words, also when they were read in another language.
        val own = spoken.split(" ${text.lowercase()} ").map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it.size == parts.size } ?: parts
        val thing = Regex(THINGS).find(read)?.value.orEmpty()
        val other = parts.map { it to (PlanCheck.builtIn(it) ?: PlanCheck.builtIn("$it $thing")) }.filter { it.second != null && it.second!!.route != tool.route }
        val after = parts.filter { p -> other.none { it.first == p } && PlanCheck.builtIn(p)?.route != tool.route && ChainPlanner.ending(p) == null && (PlanReader.read("$p $thing").jobs.isNotEmpty() || order.containsMatchIn(p) && !idle.matches(p)) }
        return (other.map { it.first } + after).map { "“" + (parts.indexOf(it).takeIf { i -> i >= 0 }?.let { i -> own[i] } ?: it) + "”" } to other.firstOrNull()?.second
    }

    /** One part of a sentence is seen to: a job read in it is in the plan, or a step answers to its words. */
    private fun done(p: String, thing: String, c: Chain): Boolean {
        if (c.collage && Regex("""\b(?:collage|grid|side by side|front|back)\b""").containsMatchIn(p) || c.gif && "gif" in p || c.flipbook && "flip" in p) return true
        val t = p.replace("blackandwhite", "black and white"); val jobs = PlanReader.read(t).jobs.ifEmpty { PlanReader.read("$t $thing").jobs }.map { it.block }
        return if (jobs.isNotEmpty()) jobs.any { b -> has(b, c) } else PlanProof.covers(t, c)
    }
    private fun has(b: Block, c: Chain): Boolean = c.steps.map { it.block }.toSet().let { h -> b in h || when (b) {
        Block.CUTOUT -> Block.STICKER in h || Block.PASSPORT_PHOTO in h
        Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK, Block.RESIZE_PHOTO -> h.any { it in setOf(Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK, Block.POST_TO, Block.RESIZE_PHOTO) }
        Block.HIDE_SENSITIVE, Block.EMOJI_FACES -> Block.HIDE_SENSITIVE in h || Block.EMOJI_FACES in h
        else -> PlanProof.covers(b.title.lowercase(), c)          // two names for the same wish ("a table", "a sheet")
    } }

    /** Is it an order at all ("remove the red eye from my photo"), and not only a kind of thing ("a photo tool")? */
    fun orders(rest: String): Boolean = order.containsMatchIn(rest.trim()) && !idle.matches(rest.trim())

    /** "Make this recording louder": only the recording was recognised, and writing it out is a guess. */
    private fun guessed(rest: String, c: Chain): Boolean = c.steps.size == 1 && (order.containsMatchIn(rest) || c.steps[0].block == Block.VIDEO_SHRINK && rest.replace(Regex(THINGS), " ").replace(Regex("""\b(?:a|an|the|my|this|these|for|tool|to|in|on|of|and|it|me|file|files|some)\b"""), " ").any { it.isLetter() }) && when (c.steps[0].block) {
        Block.SPEECH_TEXT -> !Regex("""\b(?:transcri\w*|writ\w*|words?|text|type\w*|said|say\w*|notes?|read\w*|captions?|minutes|subtitles?|speech|spell\w*|put .{0,12}down)\b""").containsMatchIn(rest)
        // The same for a video: shrinking it is only the guess when nothing else was understood.
        Block.VIDEO_SHRINK -> !Regex("""\b(?:shrink\w*|small\w*|compress\w*|reduc\w*|size|mb|megabytes?|light\w*|less space|send\w*|e-?mail\w*|whats ?app|share\w*|fit\w*|big|heavy|large)\b|\d ?mb\b""").containsMatchIn(rest)
        else -> false
    }

    /** Jobs that were read in the words and are not in the tool. */
    fun dropped(rest: String, c: Chain): List<String> {
        val has = c.steps.map { it.block }.toSet()
        fun done(b: Block) = b in has || when (b) {
            Block.CUTOUT -> Block.STICKER in has || Block.PASSPORT_PHOTO in has
            Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK -> has.any { it == Block.SHRINK || it == Block.PDF_SHRINK || it == Block.VIDEO_SHRINK || it == Block.POST_TO }
            Block.STICKER, Block.EMOJI_FACES, Block.HIDE_SENSITIVE -> has.any { it == Block.STICKER || it == Block.EMOJI_FACES || it == Block.HIDE_SENSITIVE || it == Block.MEME }
            Block.PDF_LOCK, Block.TRANSLATE, Block.READ_ALOUD, Block.VIDEO_MUTE, Block.VIDEO_CAPTIONS, Block.VIDEO_TRIM, Block.STRIP_LOCATION, Block.WATERMARK, Block.SUMMARIZE, Block.VIDEO_ROTATE, Block.ART_FILTER, Block.STAMP, Block.VIDEO_SPEED, Block.VIDEO_VERTICAL, Block.PHOTO_PDF -> false
            else -> true          // two names for the same wish ("a table", "a sheet"): the plan chose one
        }
        if (Block.VIDEO_GIF in has || Block.VIDEO_LOOP in has || Block.VIDEO_STILL in has || Block.VIDEO_AUDIO in has) return emptyList()
        val both = Block.VIDEO_SPEED in has && Regex("""\bslow""").containsMatchIn(rest) && Regex("""\bspeed (?:\w+ ){0,2}up|\bfaster\b|\bspe?e?d up|\bfast forward""").containsMatchIn(rest)
        return PlanReader.read(rest).jobs.map { it.block }.filter { !done(it) }.map { it.title }.distinct() + if (both) listOf("two speeds in one video") else emptyList()
    }
}

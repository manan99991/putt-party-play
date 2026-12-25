import Foundation

/// "Describe it", what was really asked. The same rules as Android's PlanSaid.kt (24 Dec), so both apps read a sentence the same way: change them
/// together. A word like password, sound or location says nothing about which way round the job goes, so that is settled here, before any rule sees
/// the word: the opposite of what a step does is taken out of the sentence and either sent to the tool that does it or said to be missing. And when
/// the plan is made, every part of the sentence has to be in it or be named. Pure, tested both ways round.
enum PlanSaid {
    /// What's left to plan (`rest`), what no step does (`missing`), and the tool of Tenzy's own that does the first of those (`route`, by Android's
    /// name for it: `ToolRoutes` has ours). `thing`: what it's about, when the words left don't say ("shrink it").
    struct Heard { let rest: String; let missing: [String]; let route: String?; let thing: String }

    private static let THE = #"(?:(?:the|a|an|my|its|it's|any|all|this|that|these|those|some|every|whole|old|new|pdf|file|video|photo|picture|clip|document|of|from|on|in|la|el|los|las|le|les|il|lo|gli|das|die|den|der|dem|o|os|as|um|uma|un|una|une|ein|eine|du|de|del|do|da|dal|dalla|vom|von|mein|meine|meinem|meiner|meinen|mi|ma|mon|mia|mio|meu|minha|pdfの|pdf的|的|の)(?:'s)? ){0,5}"#
    /// Taken away: "remove the N", "take the N off", "take off the N", "get rid of the N".
    private static func off(_ n: String) -> String { #"\b(?:remove|delete|drop|strip|clear|disable|erase|kill|ditch|crack|bypass|break|undo|lose|get rid of|rid of|take off|take out|turn off|switch off|strip out|peel off|take away|cancel|no longer (?:need|want)s?) \#(THE)(?:\#(n))\b|"# +
        #"\b(?:take|get|pull|rip|turn|switch|put|strip|peel) \#(THE)(?:\#(n))(?: \w+)? (?:off|out|away|down)\b|"# +
        // The verb last, as German, Hindi and Japanese have it: "Passwort vom PDF entfernen".
        #"\b(?:\#(n)) (?:(?:vom|von|aus|dem|der|den|einem|einer|meinem|pdf|file|video|photo|from|to|the|my|it|を|は|も) ){0,3}(?:remove|delete)\b"# }
    /// Put there: "add N", "put the N back", "turn the N on".
    private static func on(_ n: String) -> String { #"\b(?:add|insert|include|restore|turn on|switch on|bring back|put back|put in|put on|enable|attach|give (?:it|me|this)) \#(THE)(?:\#(n))\b|\b(?:put|turn|switch|bring|get) \#(THE)(?:\#(n))(?: (?!off|out|away|down|in|on|of|from)\w+)? (?:back|on|up)\b"# }

    private struct Way {
        let what: String, route: String?, pattern: String, only: String?
        /// The words the rules should read in its place.
        let instead: String, thing: String
        /// Never when these are said.
        let unless: String?
        init(_ what: String, _ route: String?, _ pattern: String, only: String? = nil, unless: String? = nil, instead: String = " ", thing: String = "photo") { self.what = what; self.route = route; self.pattern = pattern; self.only = only; self.instead = instead; self.thing = thing; self.unless = unless }
    }
    private static let NOT_PLACES = #"(?!(?:an? |the |my |one |his |her |their |our )*(?:single |new |running )?(?:pdf|file|folder|spread ?sheet|sheet|excel|table|list|calendar|contacts?|order|e-?mail|message|whats ?app|zip|qr|code|album|vault|expenses?|notes?|text|words?|english|spanish|french|german|italian|hindi|japanese|chinese|portuguese|row|column|log|collage|grid|frame|square|gif|video|slideshow|checklist|to-?do|planner|tasks?|one\b|row\b|phone|gallery|drive|cloud|black and white|colou?r|top|bottom|corner|middle|end|start|front|back\b|side))"#


    private static let ways: [Way] = [
        Way("a zip's password", nil, #"\b(?:unlock|open|crack|lock|protect) \#(THE)?zips?\b.*|\bpassword\b.{0,30}\bzips?\b|\bzips?\b.{0,20}\bpassword\b"#, only: #"\bzips?\b.*(?:password|lock)|(?:unlock|crack|lock|protect|password).*\bzips?\b"#),
        Way("taking details out of a text", nil, #"\b(?:remove|delete|take out|strip|erase|get rid of) \#(THE)(?:\w+ )?(?:e-?mail ?address(?:es)?|e-?mails|links?|phone ?numbers?|web ?addresses|urls?|names?|numbers?)\b(?: (?:from|in|out of))?"#, only: #"\b(?:text|message|e-?mail|list|notes?|paragraph|article)\b"#, thing: "text"),
        Way("blurring the background", "media", #"\bblur\w* \#(THE)?background\b|\bbackground (?:\w+ )?blur\w*\b"#),
        Way("telling if a photo is real", nil, #"\b(?:is|if|whether) (?:this|that|the|my) (?:photo|picture|image|video|clip) (?:is )?(?:\w+ )?(?:fake|real|genuine|ai|edited|photoshopped)\b"#),
        Way("cutting out the middle", nil, #"\b(?:cut|take|remove|delete|chop|snip) (?:out )?(?:the |a )?(?:middle|centre|center)(?: (?:part|bit|section))?(?: out)?\b"#, thing: "video"),
        Way("hiding all but one part", nil, #"\b(?:hide|cover|blur|black out) (?:everything|all of it|it all|all)(?: \w+){0,2} (?:except|but|apart from)\b(?: \w+){0,8}"#),
        Way("taking a password off a PDF", "pdfprotect", off("(?:pass ?words?|pass ?codes?|locks?|protection|encryption|security|restrictions?)") + #"|\b(?:unlock|un-lock|decrypt|unprotect|unencrypt)\w*\b|\b(?:open|opens|work|works) without (?:a |the |needing a |needing the |any )?password\b|\bstop\w* asking (?:me )?for (?:a |the )?password\b"#, thing: "pdf"),
        Way("putting sound back into a video", nil, #"\bun-?mute\w*\b|"# + on("(?:sound|audio|volume)"), thing: "video"),
        Way("taking captions off a video", nil, off("(?:captions?|sub-?titles?)"), thing: "video"),
        Way("taking a watermark off", nil, off("(?:water ?marks?|logos?|date ?stamps?|time ?stamps?|dates?)")),
        Way("taking something off a photo", nil, off("(?:stickers?|emojis?|frames?|borders?|filters?|memes?|arrows?|drawings?|doodles?|overlays?)")),
        Way("putting a sticker on a photo", nil, #"\b(?:put|add|stick|place) (?:a |some |the |an )?(?:\w+ )?(?:stickers?|emojis?) (?:on|onto|in|to) (?:my |the |this |a )?(?:photos?|pictures?|images?|videos?|clips?)\b"#),
        Way("taking a signature off", nil, off("signatures?")),
        Way("adding a location to a photo", nil, on("(?:locations?|gps(?: \\w+)?|geo ?-?tags?|place it was taken)")),
        // "Unblur my photo", "remove the blur from this picture": a soft photo made sharper (Enhance), as on Android. Faces, plates or words that were covered are another thing (below).
        Way("", nil, #"\b(?:un-?blur|de-?blur)\w*\b|\b(?:remove|take off|take out|get rid of|undo|fix|clear|lose|reduce) (?:the |any |all |that |this )?(?:blur|blurriness|blurring|blurry(?: bits?| parts?)?)\b(?! (?:effect|filter))"#, only: #"\b(?:photos?|pictures?|images?|selfies?|shots?|pics?)\b"#, unless: #"\b(?:faces?|plates?|numbers?|names?|address|details|text|words|hidden|covered|censor\w*|pixel\w*|mosaic|emojis?|black bars?|blurry (?:photos|pictures|images|shots|pics)|all (?:my |the )?(?:photos|pictures)|gallery|phone)\b"#, instead: " sharpen "),
        Way("showing what was hidden or blurred", nil, #"\b(?:un-?blur|un-?hide|uncover|reveal|un-?redact|uncensor|de-?pixel\w*|un-?mask)\w*\b(?: (?:the |my |their |all |any |his |her |those )*(?:\w+ )?(?:faces?|plates?|numbers?|names?|address|details|text|words))?|\bshow (?:me )?(?:the |their |my |his |her |those )?(?:hidden |blurred |covered )?(?:faces?|(?:number )?plates?|names?|numbers?)\b(?! (?:in|as) (?:a|an|one) )|"# + off("(?:blur|mosaic|pixel(?:s|ation|ization)|censor(?:ing|ship)?|black bars?|emojis?)")),
        Way("making a PDF black and white", nil, #"\b(?:make |turn |print )?(?:this |my |the |a )?(?:\w+ )?pdf (?:in)?(?:to )?(?:black and white|gr[ae]y ?scale)(?: so (?:that )?it (?:prints|is|costs) \w+(?: to print)?)?"#, thing: "pdf"),
        Way("taking the writing off a photo", nil, #"\b(?:take|get|clean|wipe) \#(THE)(?:writing|lettering|text|words|caption) off\b(?! (?:the|this|my|a) (?:pdf|page|letter|screenshot|receipt|label|sign|menu))|\b(?:take off|remove|erase|delete|get rid of|clear|wipe off|rub out) \#(THE)(?:writing|lettering|text|words|caption)\b"#, only: #"\b(?:photos?|pictures?|images?|selfies?|memes?)\b"#),
        Way("adding them up", nil, #"\b(?:add|sum|tot|total) up \#(THE)(?:totals?|amounts?|numbers?|receipts?|prices?|bills?|costs?)\b|\b(?:add|total|tot) (?:them|these|those|all of them) up\b"#, instead: " read ", thing: "receipt"),
        Way("correcting the spelling", nil, #"\b(?:fix|correct|check|mend) \#(THE)(?:spelling|typos?|grammar|mistakes|punctuation)(?: (?:in|of|on))?\b"#, only: #"\b(?:and|then)\b|,"#, thing: "text"),
        Way("reading a Word file", nil, #"\bword (?:document|doc|file)s?\b|\bdocx?\b"#, only: #"\b(?:in)?to (?:a |an )?pdf\b"#, instead: " text ", thing: "text"),
        Way("making it bigger", "media", #"\b(?:enlarge|upscale|up-?size|magnify|blow up|scale up)\w*\b|\bblow (?:it|this|my \w+|the \w+) up\b|\b(?:make|get|want|need) (?:it|this|them|these|my \w+|the \w+|a \w+) (?:\w+ )?(?:bigger|larger|higher res\w*)\b|\bincrease (?:the |its |my )?(?:\w+ )?(?:size|resolution|dimensions|pixels)\b|\bbigger\b(?! than)|\bto a (?:bigger|larger|higher) (?:size|resolution)\b"#),
        Way("making text longer", "textstudio", #"\b(?:longer|expanded|more detailed) (?:version|text|message|email|answer|letter)\b|\bmake \#(THE)?(?:text|message|email|note|letter|paragraph|essay) (?:\w+ )?longer\b|\bexpand (?:on )?\#(THE)?(?:text|message|email|note|notes|letter|paragraph|it|this)\b"#, thing: "text"),
        Way("making a video or recording longer", nil, #"\b(?:make|get) (?:it|this|my (?:video|clip|recording)|the (?:video|clip|recording)) (?:\w+ )?longer\b|\bextend (?:it|this|my \w+|the \w+)\b"#, thing: "video"),
        Way("adding pages to a PDF", nil, #"\b(?:add|insert|put in) (?:a |an |another |more |some |one |two |extra |new |blank |empty |the )*pages?\b(?! numbers?)(?: \d+)?"#, thing: "pdf"),
        Way("making it darker", nil, #"\bless bright\b|\b(?:make|get|want) (?:it|this|my \w+|the \w+) (?:\w+ )?(?:darker|dimmer)\b|\b(?:darker|darken\w*|dimmer|less colou?rful|less saturated)\b"#),
        Way("splitting it into separate files", "docs", #"\b(?:split|separate|break|divide|cut|burst) (?:up )?\#(THE)?(?:pdfs?|pages|document)\b(?: (?:up |apart )?(?:in|into|to) (?:\w+ ){0,2}(?:pages|files|pdfs|documents|ones|parts|pieces))?(?! (?:from|with|between)|(?: pages?)? ?\d)|\binto separate (?:files|pdfs|pages|documents|ones)\b|\beach page (?:as|into|in|to) (?:its own|a separate|a new|one)\b|\bone (?:file|pdf) (?:per|for each|for every) page\b|\bun-?merge\w*\b"#, only: #"\bpdfs?\b|\bdocument\b|\bpages?\b"#, thing: "pdf"),
        Way("a wide video", nil, #"\b(?:turn |make |change |convert |flip |from |my |a |the |this )*(?:vertical|tall|portrait)? ?(?:video|clip)? ?\b(?:in)?to (?:a )?(?:landscape|horizontal|wide\w*|16:9)\b|\b(?:make|crop|get|want|need|turn) (?:it|this|my (?:\w+ )?(?:video|clip)|the (?:\w+ )?(?:video|clip)|a (?:\w+ )?(?:video|clip)) (?:landscape|horizontal|wide\w*|16:9)\b"#, only: #"\b(?:videos?|clips?|vertical)\b"#, thing: "video"),
        Way("taking the start or the end off a video", "video", #"\b(?:(?:remove|delete|drop|lose|skip|get rid of|cut off|take off|cut out|chop off|trim off) (?:the |my )?(?:first|last|opening|final) (?:\w+ )?(?:seconds?|secs?|minutes?|mins?|part|bit)(?: (?:off|from|of|out of|away))?|(?:cut|chop|trim|take|snip) (?:the |my |los |las |les |die |i |gli |le |os |as )?(?:first|last|opening|final) (?:\w+ )?(?:seconds?|secs?|minutes?|mins?|part|bit) (?:off|from|out of|away|del|de|du|dal|do|da|(?:\w+ ){1,3}(?:remove|off|away)))\b"#, only: #"\b(?:videos?|clips?|movies?|recordings?|footage)\b"#, thing: "video"),
        Way("taking pages out of a PDF", "pdfpages", #"\b(?:remove|delete|drop|take out|get rid of|cut|lose|skip) (?:the |my |all )?(?:(?:first|last|blank|empty|second|third) (?:\w+ )?)?pages?\b(?: \d+(?: ?(?:-|to|and|,) ?\d+)*)?(?: (?:from|of|off|out of|in))?|\b(?:remove|delete|drop|cut|lose|skip|get rid of) (?:\w+ ){0,4}pages? \d+(?: ?(?:-|to|and|,) ?\d+)*"#, only: #"\bpdfs?\b"#, thing: "pdf"),
        Way("", nil, #"\b(?:drop|remove|lose|delete|without|ditch|no) (?:the )?(?:picture|images?|video part|visuals) (?:from|of|in|off)\b"#, only: #"\b(?:videos?|clips?|movies?)\b"#, instead: " keep only the sound from ", thing: "video"),
        Way("stopping a GIF from looping", nil, #"\bstop\w* .{0,16}\bloop\w*\b|\b(?:not|no|without|from) loop\w*\b|\bplay(?:s)? (?:only )?once\b"#),
        Way("a chart", nil, #"(?:\b(?:turn|make|convert|change) (?:this|my|the|a) \w+ )?\b(?:in|to|into|as|make|draw|create|build|give me|show me) (?:me )?(?:it )?(?:a |an )?(?:\w+ )?(?:charts?|graphs?|diagrams?)\b"#, thing: "text"),
        Way("a Word file", nil, #"\b(?:make|turn|change|convert|get|save|put) (?:\w+ ){1,8}?(?:in|to|into|as) (?:a |an )?(?:editable )?(?:microsoft )?word(?: file| doc\w*)?\b"#, only: #"\bpdfs?\b"#, instead: " turn my pdf into text ", thing: "pdf"),
        Way("splitting a video into parts", nil, #"\b(?:split|divide|break|cut) (?:up )?\#(THE)?(?:video|clip|movie|recording)s? (?:up |in |into )"#, thing: "video"),
        Way("opening a zip", "fileviewer", #"\bun-?zip\w*\b|\bextract \#(THE)?(?:\w+ )?zip\b|\bopen \#(THE)?zip\b"#),
        Way("adding color to a black and white photo", nil, #"\bmake (?:it|this|my (?:old )?(?:photo|picture|pic)|the (?:old )?(?:photo|picture)|this (?:old )?(?:photo|picture)) (?:in )?colou?r(?:ed)?\b|\bcolou?ri[sz]e\w*\b(?: (?:my|this|the|a|an|these|old)){0,2}(?: black[- ]?and[- ]?white)?|\bcolou?r (?:in )?(?:this|my|the|an?|it|these|old)\b(?! (?:text|words|in\b))(?: (?:old )?black and white)?|\b(?:(?:my |this |the |a )?black and white (?:photo |picture )?)?(?:back )?(?:in)?to (?:full )?colou?r\b(?! \w*(?:photo|picture))|"# + "(?:" + on("colou?rs?") + #")(?: (?:to|in|into) (?:my |this |the |a |an |these )*(?:old )?black[- ]?and[- ]?white)?"#),
        Way("", nil, #"(?!\b(?:get|pull|rip) )(?:"# + off("(?:sound|audio|volume)") + ")", only: #"\b(?:videos?|clips?|movies?|footage|film|reel|captions?|sub-?titles?)\b"#, instead: " mute "),
        Way("", nil, off("colou?rs?"), instead: " black and white "),
        Way("", nil, #"\b(?:less|not so|not too|not) formal\b|\binformal\b|\b(?:more )?casual\b"#, instead: " friendlier "),
        Way("a different background", "media", #"\b(?:add|change|swap|replace|put in|put|insert|give (?:it|me|this)|use) \#(THE)(?!(?:plain |solid |pure )?(?:white|transparent|plain|clear))(?:different |nicer |better |\w+ )?background\b(?: behind (?:me|us|him|her|them|it))?(?! (?:music|song|noise|sound|to (?:plain |pure )?(?:white|transparent)))"#),
    ]

    /// Things kept, or said not to be done: "keep the sound", "don't lock it", "without losing the color". Nothing is made of them.
    private static let DOING = #"(?:remov|lock|shrink|compress|blur|hid|hide|crop|mut|trim|translat|convert|resiz|watermark|send|e-?mail|delet|chang|touch|cut|los|reduc|summari[sz]|add|us|need|ask|affect|ruin|stretch|encrypt|protect|sign|rotat|tak)\w*"#
    private static let leave = Rx.of(#"\b(?:don'?t|do not|never|but not|no need to|instead of|rather than|not) (?:\w+ )?\#(DOING)(?: (?!and\b|then\b|but\b)\w+){0,5}|\bwithout \#(DOING)(?: (?!and\b|then\b|but\b)\w+){0,5}|\b(?:keep|leave|but with|still with|with its) (?:the |its |my |all the |all )?(?:sound|audio|location|background|colou?rs?|captions?|quality|faces?|password|names?|numbers?|metadata|original \w+)(?: (?:on|in|as it is|alone|there|untouched))?\b|\bwith (?:the|its|my) (?:location|metadata|original \w+)\b|\b(?:no|without) (?:a |an |any )?(?:pass ?word|water ?mark|captions?|sub-?titles?)\b"#)
    private static let place = Rx.of(#"\b(?:put|place|drop|move|stick|paste|send|transport) (?:me|us|him|her|them|it|myself|my (?!name|logo|signature|initials|handle|address|company|details|receipts?|photos?|files?)\w+(?! (?:into|in|to) (?:a|one|the) pdf)|the (?:person|dog|cat|car|baby|man|woman|kids?|product|subject)) (?:right )?(?:on|in|at|onto|into|in front of|next to|under|inside|by) \#(NOT_PLACES)(?:an? |the |my )?(?!(?:it|them|this|that)\b)([\w' ]{3,40}?)(?= (?:and|then|but|with|so)\b|[,.;]|\s*$)"#)
    private static let SCENES = #"\b(?:beach|spaces?|moon|jail|prison|paris|eiffel tower|island|castle|snow|jungle|mountains?|desert|forest)\b"#
    private static let scenes = Rx.of(#"\b(?:beach|space|moon|jail|prison|paris|eiffel|island|shark|dinosaur|red carpet|stage|castle|snow|jungle|city|mountains?)\b"#)

    /// The sentence, tidied and in English, with everything asked the other way round taken out of it.
    static func hear(_ s0: String, raw: String? = nil) -> Heard {
        var s = " " + s0.trimmingCharacters(in: .whitespaces) + " ", missing: [String] = [], route: String?, thing = ""
        // "Take the sound from a video and save it" keeps the sound; "take the sound out of it" loses it.
        s = Rx.of(#"\b(?:take|get|grab|pull|rip) (?:just )?(?:the |its )?(?:sound|audio|music|song) (?:from|out of|off) (?=.*\b(?:save|as (?:a|an|my)|into|ringtone|mp3|listen|make|use it)\b)"#).replace(s, "keep only the sound from ")
        // The captions as a text are what was said, written down.
        s = Rx.of(#"\b(?:save|get|export|extract|pull|copy|download) (?:the |my )?(?:captions?|subtitles?) (?:from|of|out of|in|on) (?=.*\b(?:text|words|file|note|document|txt)\b)"#).replace(s, "write out what is said in ")
        // A voice note made of a letter is the letter read aloud; a letter made of a voice note is what was said.
        s = Rx.of(#"\bmake (?:me )?(?:a |an )?(?:voice (?:note|memo|message)|recording|audio(?: file)?) (?:out of|from|of) ((?:my |this |the |a |an )?\w+(?: \w+)?)"#).replace(s, "read $1 out loud")
        s = Rx.of(#"\b(voice (?:note|memo|message)|voice ?mail|recording) (?:in)?to (?:a |an )?(?:\w+ )?(letter|document|essay|e-?mail|article)\b"#).replace(s) { m in m[1] + " into text" + (m[2].contains("mail") ? " and email it" : "") }
        // "Stamp paid on it": those words, not the signature.
        s = Rx.of(#"\bstamp (?!(?:my|the|a|an|it|this|today\w*|date\w*|signature|name|and|on)\b)(?:it )?(\w+) (?:on|across|over|in) (?:my |this |the |an? )?"#).replace(s, "watermark saying $1 on my ")
        // "Into a spanish audio": the language and the kind of thing are two jobs.
        s = Rx.of(#"\b(?:in)?to an? (english|spanish|french|german|italian|portuguese|hindi|japanese|chinese|arabic|russian|korean|dutch|polish|turkish|greek) (audio|speech|recording|pdf|text)\b"#).replace(s, "to $1 and into $2")
        // "Speed up my slow motion video": how it is now, not what's wanted.
        if Rx.of(#"\bspeed\w* (?:\w+ ){0,3}?up\b|\bfaster\b|\bspeed up\b"#).hit(s) { s = Rx.of(#"\bslow(?:ed)?(?:[- ]?mo(?:tion)?)? (?=video|clip|footage|movie)"#).replace(s, "") }
        if Rx.of(#"\bslow\w* (?:\w+ ){0,3}?down\b|\bslower\b"#).hit(s) { s = Rx.of(#"\b(?:fast|sped[- ]up) (?=video|clip|footage|movie)"#).replace(s, "") }
        // "Don't let anyone copy it" is a job, not something to leave alone.
        s = leave.replace(s) { m in Rx.of(#"\bnot? (?:text|formal)|\b(?:don'?t|do not) (?:let|allow|want)\b"#).hit(m.value) ? m.value : " " }
        // "Darker, not brighter"
        s = Rx.of(#"(?:,|\bbut| and)? ?\bnot (?:too )?\w+er\b"#).replace(s, " ")
        for w in ways {
            let rx = Rx.of(w.pattern)
            if let only = w.only, !Rx.of(only).hit(s) { continue }
            if let unless = w.unless, Rx.of(unless).hit(s) { continue }
            guard rx.hit(s) else { continue }
            s = rx.replace(s, w.instead)
            if !w.what.isEmpty {
                if missing.isEmpty { let n = named(s0); route = w.route == "media" && n.map { Rx.of("pdf|video|clip|recording|audio|voice|text|message|article").hit($0) } == true ? nil : w.route; thing = n ?? w.thing }
                missing.append(w.what)
            }
        }
        if let m = place.find(s) {
            let was = m.value; s.replaceSubrange(m.range, with: " ")
            if missing.isEmpty { thing = "photo"; route = scenes.hit(was) ? (Rx.of(#"\bbeach|stage|snow|castle|jungle|city|mountain"#).hit(was) && Rx.of(#"\b(?:videos?|clips?|movies?|film|footage)\b"#).hit(s0) ? "videofx" : "scenes") : nil }
            missing.append(quoted(place.find(" " + (raw ?? s0).lowercased() + " ")?.value ?? was))
        }
        // "A sticker of my dog on a beach": where it should be, unless that's where the photo was taken.
        if !missing.contains(where: { $0.hasPrefix("\u{201C}") }), let m = Rx.of(#"\b(?:on|in|at) (?:a |the |an )?(?:\w+ )?\#(SCENES)"#).find(s), !Rx.of(#"\b(?:photos?|pictures?|selfies?|videos?|clips?|taken|me|us)(?: \w+){0,2} $"#).hit(String(s[..<m.range.lowerBound])) {
            let was = m.value; s.replaceSubrange(m.range, with: " "); missing.append(quoted(was.replacingOccurrences(of: "spaces", with: "space")))
        }
        // "Turn off the sound and turn on captions": only a video has both.
        if thing.isEmpty, !Rx.of(THINGS).hit(s), Rx.of(#"\b(?:captions?|sub-?titles?|mute)\b|\bturn off the sound\b"#).hit(s) { thing = "video" }
        let edge = CharacterSet(charactersIn: ",;. ")
        var rest = Rx.of(" +").replace(s, " ").trimmingCharacters(in: edge)
        rest = Rx.of(#"^(?:and|then|but|also)\b|\b(?:and|then|but|also)$"#).replace(rest, "").trimmingCharacters(in: .whitespaces)
        // "My pdf and turn it into text" (the unlocking taken out) reads "turn my pdf into text".
        if let m = Rx.of(#"^((?:(?:my|the|a|an|this|these|that) )?(?:\w+ )?\#(THINGS))(?:,| and| then| and then)+ (.*?)\bit\b(.*)$"#).find(rest) { let n = Rx.of(#"^((?:(?:my|the|a|an|this|these|that) )?(?:\w+ )?\#(THINGS))(?:,| and| then| and then)+ (.*?)\bit\b(.*)$"#).groups; rest = (m[n - 1] + m[1] + m[n]).trimmingCharacters(in: .whitespaces) }
        if !thing.isEmpty, named(rest) == nil { rest = (Rx.of(#"\bit\b"#).find(rest).map { rest.replacingCharacters(in: $0.range, with: "my " + thing) } ?? rest + " " + thing).trimmingCharacters(in: .whitespaces) }
        return Heard(rest: rest, missing: missing, route: route, thing: thing)
    }
    private static let THINGS = #"\b(?:pdfs?|photos?|pictures?|images?|videos?|clips?|recordings?|audio|text|email|message|screenshots?|receipts?|page|article|link|voice|notes?|letter|menu|document)\b"#
    /// The thing the sentence starts from: "unlock my pdf and turn it into text" is about the PDF.
    private static func named(_ s: String) -> String? { Rx.of(#"(?<!\b(?:into|to|as)(?: (?:a|an|one|my|the))? )\#(THINGS)"#).find(" " + s + " ")?.value }
    static func quoted(_ s: String) -> String { "\u{201C}" + s.trimmingCharacters(in: .whitespaces).prefix(60).replacingOccurrences(of: "blackandwhite", with: "black and white") + "\u{201D}" }

    /// A plan the rules made from words that ask for something, not only from the thing named: "this pdf" alone is no job.
    static func asks(_ rest: String) -> Bool {
        if !PlanReader.read(rest).jobs.isEmpty { return true }
        let bare = Rx.of(#"\b(?:the|a|an|my|this|that|these|those|it|them|its|of|from|to|in|on|for|me|i|want|please|can|you|and|then|with|file|files|pieces|parts|email|send|share)\b"#).replace(Rx.of(THINGS).replace(rest, " "), " ")
        return bare.contains(where: \.isLetter) && ChainPlanner.rules(rest) != nil
    }

    // MARK: What nobody picked up

    private static let split = Rx.of(#"\s*(?:,|;|、|。|\.(?= |$)|\band then\b|\bthen\b|\band also\b|\balso\b|\band\b|\bplus\b|&|\bbut\b|\bafter that\b|\bfinally\b)\s*"#)
    private static let VERB = #"(?:put|add|make|turn|change|give|swap|replace|insert|draw|paint|move|place|colou?r|remove|delete|erase|take|get|find|play|show|print|post|upload|order|book|call|count|measure|calculate|fill|sign|rotate|crop|flip|merge|split|join|group|sort|name|rename|label|tag|round|animate|sing|dance|zoom|blend|mix|record|number|mark|highlight|underline|circle|frame|decorate|write|tell|check|compare|schedule|share|sharpen|smooth|whiten|lighten|darken|straighten|mirror|bend|melt|age|dress|spin|bounce|build|create|generate|invent|design|bake|cook|pay|buy|open|close|connect|sync|track|scan|read|copy|send|email|text|blur|hide|cover|shrink|compress|translate|summari[sz]e)"#
    private static let POLITE = #"^(?:please |can you |could you |i want (?:it )?to |i need (?:it )?to |to |just |help me |let me |it should |should |must |will )*"#
    // A verb we know, or any word that does something to "it", "the…", "my…": "burn it to a dvd".
    private static let order = Rx.of(#"\#(POLITE)\#(VERB)\b|\#(POLITE)(?!(?:in|on|with|for|to|from|of|the|a|an|my|it|is|are|was|so|at|by|as|all|each|one|two|three|this|that|these|those|if|when|because|i|we|you|he|she|they|only|not|no|or|into|under|over|between|after|before|called|named|saying|like|same|first|last|every|than|its|some|any|both|here|there|now|today|above|below|about|up|down|off|out|use|using|include|including)\b)[a-z]+ (?:it|them|me|us|a|an|the|my|this|that|some)\b"#)
    /// Orders that only say where it starts or that the thing be built: nothing to do for them.
    private static let idle = Rx.of(#"^(?:please |can you |could you |i want to |i need to |to |just |help me |let me )*(?:(?:take|get|open|choose|pick|grab|snap|use|import|load|scan|read|copy|find|check) (?:it|this|that|them|these|those|me|a|an|the|my|some|one|each|every|all|from)?\b(?: \w+){0,4}|(?:make|build|create|give|get|show|tell|send|do) (?:me |it |this |that |us )?(?:a |an |the |my |one )?(?:tool|it|this|that|back|work|ready|quick\w*|easy|nice|good|for me|to me|result|answer|copy|same)?(?: (?:for|to|with|when|from) \w+(?: \w+)?)?|(?:save|share|send|post|upload|print|name|put|call|share) (?:it|them|this|that|me)?(?: (?:to|in|on|with|as|for|back|here|there)(?: \w+){0,4})?)$"#)
    private static func parts(_ s: String, _ at: Rx) -> [String] { at.split(" " + s + " ").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty } }

    /// The parts of `rest` that are orders and that the finished tool does nothing about, in the person's own words.
    static func leftOver(_ rest: String, _ c: Chain, raw given: String? = nil) -> [String] {
        let raw = given ?? rest, thing = c.startsWith == .image ? "photo" : c.startsWith == .video ? "video" : c.startsWith == .pdf ? "pdf" : c.startsWith == .audio ? "recording" : "text"
        func whole(_ x: String) -> String { x.replacingOccurrences(of: "black and white", with: "blackandwhite") }
        let ps = parts(whole(rest), split)
        // In another language the verb may be one we don't know: there, a part nothing was made of is named whatever its words are.
        let foreign = PlanReader.english(raw) != raw
        if ps.count < 2 { return guessed(rest, c) ? [quoted(raw)] : [] }
        // Said back in the person's own words, also when they were read in another language.
        let mine = parts(whole(raw.lowercased()), foreign ? spoken : split), own = mine.count == ps.count ? mine : ps
        var out: [String] = []
        for (n, p) in ps.enumerated() {
            let asked = order.hit(p) && !idle.whole(p) || foreign && !Rx.of(#"(?:por favor|s'?il (?:te|vous) pla[iî]t|bitte|per favore|send it|please|gracias|merci|danke|grazie|obrigad[oa])(?: by \w+)?"#).whole(p) && Rx.of(THINGS).replace(p, " ").filter(\.isLetter).count >= 5
            let seen = Rx.of(#"\btell me (?:if|whether|what)\b"#).hit(p) && c.steps.contains { $0.block == .scamCheck || $0.block == .readCode || $0.block == .describe }
            let left = asked && !seen && PlanComplete.beyond(" " + p + " ").isEmpty && ChainPlanner.ending(p) == nil && ChainPlanner.timing(p) == nil && PlanComplete.wanted(" " + p + " ", for: c).isEmpty && !done(p, thing, c)
            if left || PlanProof.undone(p, c) { let q = quoted(own[n]); if !out.contains(q) { out.append(q) } }
        }
        return out
    }

    /// The parts of a sentence `tool` does, and the rest of it when the rest asks for something steps can do.
    static func apart(_ text: String, _ tool: PlanCheck.BuiltIn) -> (own: [String], rest: String) {
        let ps = parts(PlannerWords.tidy(PlanReader.english(text)), split); if ps.count < 2 { return ([], "") }
        let own = ps.filter { PlanCheck.builtIn($0)?.id == tool.id }, rest = ps.filter { !own.contains($0) }
        // "Make a slideshow and shrink it": the second job is for what the tool makes, not for the photos.
        if makers.contains(tool.id), let f = ps.first, own.contains(f) { return ([], "") }
        let thing = own.first.flatMap { Rx.of(THINGS).all($0).last?.value } ?? ""
        if own.isEmpty || !rest.contains(where: { !PlanReader.read($0 + " " + thing).jobs.isEmpty }) { return ([], "") }
        let said = rest.joined(separator: " and ")
        return (own, Rx.of(THINGS).hit(said) && !Rx.of(#"\bit\b"#).hit(said) ? said : (said + " " + thing).trimmingCharacters(in: .whitespaces))
    }

    /// Where one part ends and the next begins, in any of the nine languages.
    private static let spoken = Rx.of(split.pattern + #"|\s+(?:y|e|et|und|puis|luego|dann|poi|depois|और|फिर)\s+|然后|并且|して、|してから"#)
    /// Tools that hand back something new, which "it" then means (by our own ids).
    private static let makers: Set<String> = ["animate", "trailer", "beatreel", "collage", "comicstrip", "stitch", "zipmaker", "scenes", "pdfconvert", "ringtone"]
    /// Only one thing was asked for: a plan that misses a word of it is another plan.
    static func single(_ s: String) -> Bool { parts(s, split).count < 2 }
    /// Two jobs for two tools ("join my voice memos and cut the silences"): the part `tool` doesn't do, and the one that does.
    static func second(_ text: String, _ tool: PlanCheck.BuiltIn) -> (left: [String], other: PlanCheck.BuiltIn?) {
        let read = PlannerWords.tidy(PlanReader.english(text)), ps = parts(read, split); if ps.count < 2 { return ([], nil) }
        // Named in the person's own words, also when they were read in another language.
        let mine = parts(text.lowercased(), spoken), own = mine.count == ps.count ? mine : ps, thing = Rx.of(THINGS).find(read)?.value ?? ""
        let other = ps.compactMap { p in (PlanCheck.builtIn(p) ?? PlanCheck.builtIn(p + " " + thing)).flatMap { $0.id == tool.id ? nil : (p, $0) } }
        let after = ps.filter { p in !other.contains { $0.0 == p } && PlanCheck.builtIn(p)?.id != tool.id && ChainPlanner.ending(p) == nil && (!PlanReader.read(p + " " + thing).jobs.isEmpty || order.hit(p) && !idle.whole(p)) }
        return ((other.map(\.0) + after).map { p in "\u{201C}" + (ps.firstIndex(of: p).map { own[$0] } ?? p) + "\u{201D}" }, other.first?.1)
    }

    /// One part of a sentence is seen to: a job read in it is in the plan, or a step answers to its words.
    private static func done(_ p: String, _ thing: String, _ c: Chain) -> Bool {
        if c.collage == true && Rx.of(#"\b(?:collage|grid|side by side|front|back)\b"#).hit(p) || c.gif == true && p.contains("gif") || c.flipbook == true && p.contains("flip") { return true }
        let t = p.replacingOccurrences(of: "blackandwhite", with: "black and white"); var jobs = PlanReader.read(t).jobs; if jobs.isEmpty { jobs = PlanReader.read(t + " " + thing).jobs }
        return jobs.isEmpty ? PlanProof.covers(t, c) : jobs.contains { has($0.block, c) }
    }
    private static let smaller: Set<Block> = [.shrinkImage, .pdfShrink, .videoShrink, .postTo, .resizePhoto]
    private static func has(_ b: Block, _ c: Chain) -> Bool {
        let h = Set(c.steps.map(\.block)); if h.contains(b) { return true }
        switch b {
        case .cutout: return h.contains(.sticker) || h.contains(.passportPhoto)
        case .shrinkImage, .pdfShrink, .videoShrink, .resizePhoto: return !h.isDisjoint(with: smaller)
        case .hideSensitive, .emojiFaces: return h.contains(.hideSensitive) || h.contains(.emojiFaces)
        default: return PlanProof.covers(b.title.lowercased(), c)          // two names for the same wish ("a table", "a sheet")
        }
    }

    /// Is it an order at all ("remove the red eye from my photo"), and not only a kind of thing ("a photo tool")?
    static func orders(_ rest: String) -> Bool { let r = rest.trimmingCharacters(in: .whitespaces); return order.hit(r) && !idle.whole(r) }

    /// "Make this recording louder": only the recording was recognised, and writing it out is a guess.
    private static func guessed(_ rest: String, _ c: Chain) -> Bool {
        guard c.steps.count == 1, let b = c.steps.first?.block, b == .speechText || b == .videoShrink else { return false }
        let more = b == .videoShrink && Rx.of(#"\b(?:a|an|the|my|this|these|for|tool|to|in|on|of|and|it|me|file|files|some)\b"#).replace(Rx.of(THINGS).replace(rest, " "), " ").contains(where: \.isLetter)
        guard order.hit(rest) || more else { return false }
        // The same for a video: shrinking it is only the guess when nothing else was understood.
        return b == .speechText ? !Rx.of(#"\b(?:transcri\w*|writ\w*|words?|text|type\w*|said|say\w*|notes?|read\w*|captions?|minutes|subtitles?|speech|spell\w*|put .{0,12}down)\b"#).hit(rest) : !Rx.of(#"\b(?:shrink\w*|small\w*|compress\w*|reduc\w*|size|mb|megabytes?|light\w*|less space|send\w*|e-?mail\w*|whats ?app|share\w*|fit\w*|big|heavy|large)\b|\d ?mb\b"#).hit(rest)
    }

    /// Jobs that were read in the words and are not in the tool.
    static func dropped(_ rest: String, _ c: Chain) -> [String] {
        let has = Set(c.steps.map(\.block))
        if !has.isDisjoint(with: [.videoGif, .videoLoop, .videoStill, .videoAudio]) { return [] }
        func done(_ b: Block) -> Bool {
            if has.contains(b) { return true }
            switch b {
            case .cutout: return has.contains(.sticker) || has.contains(.passportPhoto)
            case .shrinkImage, .pdfShrink, .videoShrink: return !has.isDisjoint(with: [.shrinkImage, .pdfShrink, .videoShrink, .postTo])
            case .sticker, .emojiFaces, .hideSensitive: return !has.isDisjoint(with: [.sticker, .emojiFaces, .hideSensitive, .meme])
            case .pdfLock, .translate, .readAloud, .videoMute, .videoCaptions, .videoTrim, .stripLocation, .watermark, .summarize, .videoRotate, .artFilter, .stamp, .videoSpeed, .videoVertical, .photoPdf: return false
            default: return true          // two names for the same wish ("a table", "a sheet"): the plan chose one
            }
        }
        var out: [String] = []
        for j in PlanReader.read(rest).jobs where !done(j.block) && !out.contains(j.block.title) { out.append(j.block.title) }
        if has.contains(.videoSpeed), Rx.of(#"\bslow"#).hit(rest), Rx.of(#"\bspeed (?:\w+ ){0,2}up|\bfaster\b|\bspe?e?d up|\bfast forward"#).hit(rest) { out.append("two speeds in one video") }
        return out
    }

    /// Every pattern here can be read (for the tests).
    static var patterns: [String] { ways.flatMap { [$0.pattern, $0.only].compactMap { $0 } } + [THINGS, VERB, POLITE] }
}

import Foundation

// The second reading of a "Describe it" request (22 Dec; 24 Dec the same rules as Android's PlanReader.kt, carried over word for word so both apps
// read a sentence the same way: change them together). The rules in ChainPlanner stop at the first word they know; this works out what the person
// starts from, every job they name, and puts the jobs in an order that works, joining kinds of things with the step that turns one into the other
// (a photo's words are read before they're translated). Pure, on the phone, for all nine languages.
enum PlanReader {
    /// "Take where and when out of my photo": the place and the time, said without the word location.
    static let placeOut = #"\b(?:take|remove|strip|delete|wipe|clear|hide|erase|scrub|get rid of|lose)\b.{0,14}\b(?:where|when|the place|place and (?:time|date)|date and place|time and place|coordinates)\b(?!.{0,24}\b(?:calendar|event|reminder)\b)"#
    enum Source { case photo, video, audio, pdf, web, text }
    struct Reading { var source: Source; var said: Bool; var jobs: [ChainStep] }

    // MARK: What they start from

    // Requests that can only be about a picture, whether or not they say so.
    private static let aboutAPicture = #"\bwhere (?:it|this|they|i|we) (?:was|were|is) taken\b|\b(?:what|which) (?:kind|type|sort|breed|species|plant|flower|bug|bird|tree|mushroom|dog|cat|insect|animal|fish)\b|\b(?:name|identify) (?:this|that)\b|\bis (?:this|that|it) (?:an? )?(?:poison\w*|edible|toxic)\b|\b(?:blur|hide|cover|pixel\w*) (?:the |my |all |every\w* )?.{0,12}\b(?:faces?|plates?)\b|\b\d{3,4} ?(?:x|×|by) ?\d{3,4}\b|\b(?:my|a|the) signature\b(?! .{0,12}contact)|\bbackground (?:gone|removed|off)\b|\b(?:remove|erase) (?:the |its )?background\b|\b(?:strip|remove|delete|take out|take off|without) (?:the |my )?(?:location|gps)\b"#

    static func read(_ clean: String) -> Reading {
        let s = " " + clean.lowercased() + " "
        func like(_ p: String) -> Bool { Rx.of(p).hit(s) }
        let pdfOut = like(#"\b(?:to|into|as|in|make|makes|get|give me|send me|want|need|one|a clean|save) (?:a |an |one |it a )?(?:single )?pdfs?\b(?! (?:to|into|smaller|small))|\bpdf (?:out )?of\b|\bpdf (?:with|from|con|avec|mit|com|de|aus|dalle|das) (?:\w+ ){0,2}(?:photos?|pictures?|images?|receipts?|scans?|screenshots?)\b|\bpdf document\b"#)
        let pdfIn = like(#"\bpdfs?\b"#) && (!pdfOut || like(#"\b(?:(?:this|these|the|my) \w+|this|these|the|my|two|from a|of a|listen to a|read a|split|merge|join|compress|encrypt|lock) pdfs?\b(?! (?:of|from))|\bpdf (?:to|into) "#))
        var source = Source.text, said = true
        let video = like(#"\b(?:videos?|clips?|movies?|footage|film|live photos?)\b"#)
        let audio = like(#"\b(?:recordings?|voice ?mails?|voice (?:memos?|messages?|notes?)|audio (?:file|recording|note)s?|podcasts?|lecture audio|(?:my|this|the) audio|interview)\b|\btranscri|\bspeech to text\b|\b(?:write|type) (?:out|up) (?:my|the|this|a) (?:lecture|meeting|talk|speech|interview|class)\b"#) && !like(#"\binto an? audio\b"#)
        let web = like(#"\b(?:web ?pages?|web ?sites?|articles?|blog ?posts?|pages? at)\b"#)
        let photo = like(#"\b(?:photos?|pictures?|images?|screenshots?|selfies?|snaps?|photograph|scans?|scanned|camera|receipts?|posters?|flyers?|whiteboards?|notice ?board|labels?|menus?|hand ?writ\w*|hand ?writing|letters?|leaflets?|drawings?|logos?|chat screenshots?|(?:business|visiting|name|id) cards?|(?:my|this|the) (?:sign|id|card|licen[cs]e|document|contract|lease|form|shelf|recipe)|sign says|licen[cs]es?|shelf|barcode|bar code|heic|jpe?gs?|pngs?|ocr|invite|invitation|newsletter|invoices?|pic|pics|passport|visa)\b"#)
        if (pdfIn && !video) { source = Source.pdf }
        else if (video) { source = Source.video }
        else if (audio) { source = Source.audio }
        else if (photo) { source = Source.photo }
        else if (web) { source = Source.web }
        else if (like(Self.aboutAPicture)) { source = Source.photo }   // "which mushroom is this", "blur the faces", "300 by 300": nobody says "photo"
        else { source = Source.text; said = like(#"\b(?:text|message|notes?|words|paragraph|essay|emails?|links?|urls?|list|typed|pasted?)\b"#) }
        // A web page's or an article's picture is still a page; a photo OF an article is a photo.
        if (source == Source.photo && web && !like(#"\b(?:photo|picture|image|screenshot|scan)\w*\b"#)) { source = Source.web }

        var jobs: [ChainStep] = []
        func add(_ b: Block, _ set: [String: String] = [:]) { if !jobs.contains(where: { $0.block == b }) { jobs.append(ChainStep(block: b, settings: set)) } }
        let mb = ChainPlanner.size(in: s)      // in megabytes, whatever unit was said
        let small = like(#"\b(?:shrink|smaller|small|compress\w*|reduc\w*|too (?:big|large|heavy)|huge|less than \d|(?:under|below|down to|within) \d+)\b"#)

        // Codes come first: "qr" is never about the photo it's on.
        let qr = like(#"\bqr\b"#); let bar = like(#"\bbar ?codes?\b"#)
        let wifi = like(#"\bwi-?fi\b"#)
        let scam = like(#"\b(?:scams?|phish\w*|fraud\w*|dodgy|suspicious|legit|fake|spam|trust(?:ed|worthy)?)\b|\bis (?:this|that|it) .{0,24}\b(?:safe|real|genuine)\b|\breally (?:from|send|sent)\b"#)
        if (wifi && (qr || like(#"\bcode\b"#))) { add(Block.wifiQr) }
        else if (qr || bar) {
            if ((bar || like(#"\b(?:scan|read|check|open|decode|what does)\b"#) || (scam && qr)) && !like(#"\b(?:make|create|into a|as a|to a|generate|turn|for my|for our|people can)\b"#)) { add(Block.readCode); if (scam) { add(Block.scamCheck) }; source = Source.photo }
            else if (like(#"\bmy (?:number|contact|details|name|phone)\b|\b(?:phone number|name and number|contact)\b"#)) { add(Block.contactQr) }
            else { if (like(#"\btracking\b|\butm\b"#)) { add(Block.cleanLinks) }; add(Block.makeQr) }
        }

        switch source {
        case .video:
            let speech = like(#"\btranscri|\b(?:write|type) .{0,12}what .{0,12}sa(?:id|y)|\b(?:write|type) (?:it|this|that|them|everything|all) (?:out|down|up)\b|\bwhat(?:'?s| is| was) said\b|\b(?:in)?to (?:text|words|notes)\b|\bsummar"#)
            let soundOnly = like(#"\bmp3\b|\b(?:just|only|keep) .{0,14}(?:sound|audio|music)\b|\b(?:extract|get|pull|save|grab|rip) .{0,10}(?:sound|audio|music)\b|\b(?:sound|audio|music) (?:only|from)\b"#)
            let quiet = like(#"\bmute|\bsilent\b|\b(?:no|without|remove|kill|take|strip|drop|lose|delete) .{0,14}(?:sound|audio|noise)\b"#) && !like(#"\bmp3\b|\b(?:just|only)\b"#)
            if (speech) { add(Block.videoAudio); add(Block.speechText) } else if (quiet) { add(Block.videoMute) } else if (soundOnly) { add(Block.videoAudio) }
            if (like(#"\bstill\b|\bframe\b|\bthumbnail\b|\b(?:in)?to (?:a |one |single )*(?:photo|picture|image)\b|\b(?:photo|picture|image)s? (?:out of|from|of) (?:a|my|this|the) (?:video|clip|movie)"#)) { add(Block.videoStill) }
            if (like(#"\btrim|\b(?:first|last) (?:\w+ )?(?:seconds?|secs?|minutes?|mins?|part)\b|\bchop\b|\bcut .{0,12}(?:the|to|down)\b|\b(?:shorter)\b"#)) { add(Block.videoTrim, PlanComplete.trim(s)) }
            if (like(#"\bgifs?\b"#)) { add(Block.videoGif) }
            if (like(#"\bsideways|\bupside ?down|\brotate|\bwrong way (?:up|round)|\bflip\b|\bright way up"#)) { add(Block.videoRotate, ["turn": (like(#"upside|flip|wrong way up"#) ? "flip" : (like(#"\bleft\b"#) ? "left" : "right"))]) }
            if (like(#"\bcaptions?|\bsubtitles?"#)) { add(Block.videoCaptions) }
            if (like(#"\bslow|\bhalf speed"#)) { add(Block.videoSpeed, ["speed": "slow"]) }
            else if (like(#"\bfast(?:er)?\b|\bspeed (?:it |this |the \w+ |my \w+ )?up|\bsped up|\btime ?-?lapse|\bdouble speed|\b[24]x\b"#)) { add(Block.videoSpeed, ["speed": (like(#"4x|lapse"#) ? "faster" : "fast")]) }
            else if let r = PlanKeep.rate(s), r != 1 { add(Block.videoSpeed, ["speed": ChainPlanner.text(r)]) }
            if (like(#"\breverse|\bbackwards?\b"#)) { add(Block.videoLoop, ["style": "reverse"]) } else if (like(#"\bboomerang"#)) { add(Block.videoLoop, ["style": "snap"]) }
            if (like(#"\bvertical|\b9:16\b|\btall\b|\bportrait\b"#)) { add(Block.videoVertical) }
            if (small || mb != nil) { add(Block.videoShrink, ["mb": ChainPlanner.text(mb ?? ((like(#"whats ?app|chat"#) ? 16 : 25)))]) }
            return Reading(source: source, said: said, jobs: jobs)
        case .pdf:
            if (like(#"\b(?:merge|join|combine)\b|\btogether\b|\binto one\b"#)) { add(Block.pdfPages, ["pages": ""]) }
            else if (like(#"\b(?:first|last|some|certain|which|but) (?:the )?(?:first )?pages?\b|\bpages? \d|\bsplit\b|\bfirst page\b"#)) { add(Block.pdfPages, ["pages": (like(#"\bfirst page\b"#) ? "1" : pages(s))]) }
            if (like(#"\bpassword|\bencrypt|\block\b|\bprotect|\b(?:stop|block|no|prevent|don'?t let|do not let|nobody|no ?one|can'?t|cannot|never) .{0,22}(?:copy|print)\w*|\bconfidential|\bdraft\b"#)) {
                var set = ["password": ""]
                if (like(#"confidential|draft"#)) { set["mark"] = (like("draft") ? "DRAFT" : "CONFIDENTIAL" )}
                if (like(#"copy"#)) { set["nocopy"] = "1" }; if (like(#"print"#)) { set["noprint"] = "1" }
                if (!like(#"password|encrypt|\block\b"#)) { set["open"] = "0" }
                add(Block.pdfLock, set)
            }
            if (small || mb != nil) { add(Block.pdfShrink, ["mb": ChainPlanner.text(mb ?? 5)]) }
            if (like(#"\bpdf (?:in)?to text\b|\b(?:words|text) (?:from|out of|in|of|off)\b|\b(?:copy|extract|get|read) (?:the |all the )?(?:words|text)\b"#)) { add(Block.pdfText) }
        case .photo:
            if (like(#"\bbackground\b"#) && like(#"\b(?:remov\w*|eras\w*|delet\w*|lose|drop|gone|white|transparent|without|rid of|cut|take|clear|no|clean|see[- ]through)\b"#) && (!like(#"\b(?:man|woman|person|people|guy|stranger)\b"#) || like(#"\bisolate\b"#))) { add(Block.cutout) }
            if (like(#"\bcut ?out\b|\b(?:make|turn) (?:\w+ ){1,4}transparent\b|\bcut (?:me|him|her|us|them|it|myself|my \w+|the (?!pages?)\w+) out\b|\bisolate\b|\bout of the background\b"#)) { add(Block.cutout) }
            if (like(#"\bfix (?:up )?(?:my|this|the|a|these|our) (?:\w+ )?(?:photos?|pictures?|selfies?|images?)\b|\blook (?:cool|amazing|stunning|professional|pro)\b|\bsharper\b|\bsharpen|\benhance|\bbright(?:en|er|ens)\b|\bsharp(?:en|er)\b|\bblurry\b|\b(?:really|too|very|came out) dark\b|\bdull\b|\b(?:look|looks|looking) (?:better|nicer|great|good)\b|\bcolou?rs? .{0,10}(?:nicer|better|pop)\b|\b(?:fix|improve|better) .{0,10}(?:colou?rs?|light\w*|quality)\b"#)) { add(Block.enhance) }
            if (like(#"\b(?:blur|hide|cover|black out|blank out|redact|censor|pixel\w*|mask)\b.{0,40}\b(?:faces?|plates?|numbers?|address\w*|details?|names?|cards?|account)\b"#)) { if (like(#"\b(?:emojis?|smile?ys?|smileys?)\b"#)) { add(Block.emojiFaces, ["emoji": ChainText.faceEmojis[0]]) } else { add(Block.hideSensitive) } }
            if ((like(#"\b(?:location|gps|geo ?-?tags?|exif|metadata)\b|\bwhere .{0,18}\b(?:taken|took|was|were)\b"#) || like(placeOut)) && !like(#"\bmap\b"#)) { add(Block.stripLocation) }
            if (like(#"\b(?:passport|visa) .{0,10}\b(?:photos?|pictures?|size|image)\b|\b(?:photos?|pictures?|image) for .{0,14}\b(?:passport|visa)\b(?! (?:upload|application|form|site|portal))|\b(?:2 ?x ?2|2 by 2) ?in(?:ch)?"#)) { add(Block.passportPhoto, ["country": "us"]) }
            if (like(#"\bwatermark|\bcopyright\b|\b(?:put|add|write) (?:my|our|the|a) (?:name|handle|initials|company name|user ?name)\b|\b(?:write|put|print) .{2,40}\bacross\b"#)) { add(Block.watermark, ["text": "Sample"]) }
            if (like(#"\b\d{3,4} ?(?:x|×|by) ?\d{3,4}\b"#)) { add(Block.resizePhoto) }
            if (like(#"\bsquare\b"#) && !like(#"\bsquare (?:feet|foot|meters?|metres?)\b"#)) { add(Block.resizePhoto, ["size": "1080x1080"]) }
            if (like(#"\bstickers?\b"#)) { add(Block.sticker) }
            if (like(#"\bsketch|\bpencil\b|\bcartoon|\bcomic\b|\bpop art\b|\bblack and white\b|\b(?:look|looks) (?:\w+ )?(?:old|vintage|retro|old[- ]fashioned|like (?:an )?old)\b|\b(?:vintage|retro) (?:look|film|style|filter)\b|\blike a painting\b|\boil paint|\bwatercolou?r"#)) { add(Block.artFilter, ["style": (like(#"\b(?:old|vintage|retro|old-fashioned)\b"#) ? "film" : (like("watercolo") ? "watercolor" : (like("painting|oil paint") ? "oil" : (like("cartoon|comic") ? "comic" : (like("pop art") ? "pop" : (like("black and white") ? "noir" : "sketch"))))))]) }
            if (like(#"\bheics?\b|\bjpe?gs?\b|\bpngs?\b"#) && !pdfOut) { add(Block.convertImage, ["format": (like(#"(?:to|into|as|too|a|want|need|save|get) (?:a )?pngs?\b"#) ? "PNG" : "JPG")]) }
            if (like(#"\bsign (?:this|the|my|a|it)\b|\bsignature\b|\bstamp\b"#) && !like(#"\bcontact\b"#)) { add(Block.stamp, ["marks": StampPlan.standard.text]) }
            if (like(#"\b(?:what|which) (?:kind|type|sort|breed|species|plant|flower|bug|bird|tree|mushroom|dog|cat|car|insect|animal|fish)\b|\b(?:name|identify) (?:this|the|that)\b|\bwhat(?:'?s| is) (?:this|that) (?!.{0,12}\bsay)|\bis (?:this|that|it) (?:an? )?(?:poison\w*|edible|toxic)\b"#)) { add(Block.identify) }
            if (like(#"\bdescribe\b|\bwhat(?:'?s| is) in (?:this|the|my)\b|\bexplain .{0,10}(?:picture|photo|image)\b"#)) { add(Block.describe) }
            if (like(#"\block\b|\bpassword\b|\bencrypt"#) && !wifi) { add(Block.photoPdf); add(Block.pdfLock, ["password": ""]) }
            if ((small || mb != nil) && !pdfOut) {
                add(Block.shrinkImage, ["mb": ChainPlanner.text(mb ?? 2)])
            }
        default: break
        }

        // Jobs on what's been bought: a receipt is read, never tidied.
        let receipt = like(#"\breceipts?\b|\b(?:lunch|fuel|petrol|gas|taxi) (?:receipt|bill)s?\b"#)
        if ((receipt || like(#"\bpurchase\b"#)) && like(#"\breturn(?:s|ed)? (?:window|deadline|date|by|this|it|period)\b|\b(?:take|bring|send) (?:this|it|them) back\b|\blast day\b|\breturn deadline\b"#)) { add(Block.returnBy, ["days": "30"]) }
        else if (receipt && !pdfOut) {
            if (like(#"\bexpenses\b|\bexpense (?:sheet|log|list|report)|\b(?:spread ?)?sheets?\b|\bexcel\b|\bcsv\b|\blog\b|\bledger\b|\brows\b|\ba row in\b|\btrack\b|\bbook ?keep\w*"#)) { add(Block.expenseRow); add(Block.addToList, ["list": RunningList.defaultName]) }
            else if (like(#"\btotals?\b|\bhow much\b|\bspen[dt]\b|\btax\b|\bamounts?\b|\bitems\b|\bstore\b|\bshop name\b|\bexpense\b"#)) { add(Block.pullReceipt) }
        }
        if (like(#"\bcheap(?:er|est)\b|\b(?:best|better) (?:value|deal|buy|price)\b|\bper (?:kilo|kg|100 ?g|unit|litre|ounce)\b|\bcompare .{0,12}prices?\b"#) && !like(#"\bflights?\b|\bhotels?\b"#)) { add(Block.priceCompare); if (!said || source == Source.text) { source = Source.photo } }
        if (like(#"\b(?:business|visiting|name) cards?\b|\b(?:signature|card) .{0,30}contacts?\b|\bcontact .{0,14}(?:from|out of)\b|\b(?:add|save) the person\b|\bcard to my (?:phone|contacts)\b"#) && !qr) { add(Block.businessCard) }
        if (like(#"\bcalendars?\b|\bcalendar event\b|\bappointments?\b"#)) { add(Block.calendarEvent); if (source == Source.text && like(#"\binvit\w*"#)) { source = Source.photo } }
        if (like(#"\bto ?-?dos?\b|\btasks?\b|\baction items?\b|\bcheck ?lists?\b|\bthings to do\b|\bneed to do\b"#)) { add(Block.actionItems) }
        if (!receipt && like(#"\bspread ?sheets?\b|\bcsv\b|\bexcel\b|\bprinted table\b|\btable (?:photo|into|to|from)\b|\bcolumns\b"#)) { add(Block.makeTable) }
        if ((scam || like(#"\b(?:check|is) (?:this|that|the|a) (?:link|website|url|page)\b(?!.{0,20}\b(?:price|cheap))"#)) && !qr) { add(Block.scamCheck) }
        if (!qr && like(#"\btracking\b.{0,20}(?:link|url|from)|\b(?:link|url).{0,20}tracking\b|\butm\b|\bclean (?:up )?(?:this |the |my |that )?(?:\w+ )?(?:link|url)\b"#)) { add(Block.cleanLinks) }
        if (like(#"\b(?:get|pull|find|list|extract|grab|collect) .{0,34}(?:links|urls|phone numbers?|emails?(?: address\w*)?|numbers and)\b"#) && !jobs.contains { $0.block == Block.businessCard || $0.block == Block.chatLink }) { add(Block.pullDetails) }
        if (like(#"\bwhats ?app\b.{0,40}\b(?:number|contacts|chat)\b|\bmessage (?:this|a) number\b|\bchat with (?:this|a) number\b"#)) { add(Block.chatLink); source = Source.text; jobs.removeAll { $0.block != Block.chatLink } }
        if (like(#"\b(?:tidy|clean) (?:up |the |this |my )?.{0,16}\b(?:text|notes|list|paste\w*|breaks|spaces)\b|\bduplicate lines\b|\bextra spaces\b|\bline breaks\b|\bblank lines\b"#)) { add(Block.cleanText) }
        let reword = like(#"\bre-?(?:write|word|phrase)|\bpolite|\bprofessional\b|\bfriendl\w*|\bformal\b|\bgrammar\b|\bsimpler?\b words|\bin simple\b"#)
        if (like(#"\bsummar\w*|\btl;?dr\b|\bgist\b|\b(?:key|main|bullet) points?\b|\bshort(?:er)? version\b|\bshorten\b|\b(?:make|get) (?:it|this|the|my|a)? ?(?:\w+ )?shorter\b(?! (?:video|clip|recording))|\bsum (?:it |this |them |that )?up\b|\bboil .{0,14}down\b|\b(?:one|two|three|four|five|\d+)[ -](?:sentences?|lines?)\b|\bminutes of\b|\bin brief\b"#) && (!reword || like("summar"))) {
            add(Block.summarize, ["sentences": sentences(s)])
        }
        let to = language(s)
        if (to != nil || like(#"\btranslat"#)) { add(Block.translate, ["to": (to ?? "en")]) }
        if (reword) { add(Block.rewrite, ["style": (like(#"polite|formal|professional"#) ? "formal" : (like("friendl") ? "friendly" : (like(#"\bshort"#) ? "short" : "clear")))]) }
        if (source != Source.video && like(#"\baloud\b|\bout loud\b|\baudio ?books?\b|\bread (?:it|this|them|that|me|my \w+)\b.{0,24}\b(?:to me|back|for me)\b|\bread me\b|\bread .{0,24}to me\b|\blisten to\b(?! (?:my|the|this) (?:voice|recording|audio))|\baudio (?:version|file of)\b|\bto audio\b|\bsays? it\b|\bhear\b|\binto (?:a |an )?(?:\w+ )?(?:speech|audio|voice (?:note|memo|message)|recording)\b|\bmake (?:me )?(?:a |an )?(?:voice (?:note|memo|message)|recording|audio(?: file)?) (?:out of|from|of)\b"#) && (source != Source.audio || to != nil)) { add(Block.readAloud) }
        if (source == Source.audio && (jobs.isEmpty || like(#"\btranscri|\bwrite\b|\bspeech to text\b|\bwhat .{0,20}(?:said|say\w*)\b|\bwritten\b|\b(?:in)?to (?:a |an )?(?:\w+ )?(?:letter|text|note|notes|e-?mail|document|essay|article|words|message)\b"#)) && !like(#"\bvoice (?:changer|effect)\b|\bsound(?:s)? like\b|\bmake (?:me|my voice)\b|\b(?:deep|robot|funny|radio|scary|monster|chipmunk)\b"#)) { add(Block.speechText) }
        let onlyWords = jobs.allSatisfy { $0.block != Block.readText }
        if (source == Source.photo && onlyWords && !(jobs.contains { $0.block == Block.hideSensitive || $0.block == Block.enhance } && !like(#"\b(?:read|copy|extract|type|get)\b"#)) && like(#"\b(?:in)?to (?:plain |editable |typed )?(?:text|words)\b|\bas (?:plain |typed )?text\b|\btyped up\b|\bocr\b|\btype out\b|\btyped text\b|\b(?:text|words|wording|writing|serial number|number(?! plates?)) .{0,20}(?:from|in|off|on|out of)\b.{0,16}\b(?:photos?|pictures?|images?|screenshots?|sign|label|letter|page|menu|this|the|noticeboard|it)\b|\b(?:copy|get|extract|read|pull|give me|want) .{0,14}(?:text|words|wording)\b|\bwhat (?:does|do) .{0,24}(?:say|says)\b|\bwhat .{0,20} says\b"#)) { add(Block.readText) }
        if (pdfOut) {
            if (source == Source.photo) { add(Block.photoPdf); if (small || mb != nil) { add(Block.pdfShrink, ["mb": ChainPlanner.text(mb ?? 1)]) } }
            else if (source != Source.pdf) { add(Block.textPdf) }
        }
        return Reading(source: source, said: said, jobs: jobs)
    }

    // MARK: Into steps that work

    private static let textJobs: [Block] = [Block.pullReceipt, Block.expenseRow, Block.addToList, Block.returnBy, Block.priceCompare, Block.businessCard, Block.calendarEvent, Block.makeTable, Block.cleanLinks, Block.cleanText, Block.pullDetails,
                                            Block.scamCheck, Block.chatLink, Block.wifiQr, Block.contactQr, Block.summarize, Block.translate, Block.rewrite, Block.actionItems, Block.makeQr, Block.textPdf, Block.readAloud]
    private static let photoJobs: [Block] = [Block.cutout, Block.enhance, Block.hideSensitive, Block.emojiFaces, Block.artFilter, Block.stamp, Block.watermark, Block.stripLocation, Block.passportPhoto, Block.resizePhoto, Block.convertImage, Block.shrinkImage, Block.sticker]
    private static let videoJobs: [Block] = [Block.videoTrim, Block.videoRotate, Block.videoSpeed, Block.videoVertical, Block.videoMute, Block.videoCaptions, Block.videoLoop, Block.videoGif, Block.videoStill, Block.videoShrink]


    /// The steps for a reading, or nil when they can't be put together.
    static func steps(_ r: Reading) -> [ChainStep]? {
        if r.jobs.isEmpty { return nil }
        func pick(_ order: [Block]) -> [ChainStep] { order.compactMap { b in r.jobs.first { $0.block == b } } }
        func has(_ b: Block) -> Bool { r.jobs.contains { $0.block == b } }
        func new(_ b: Block) -> [ChainStep] { [ChainStep(block: b)] }
        let words = pick(textJobs); var out: [ChainStep] = []
        switch r.source {
        case .video:
            if has(.speechText) || !words.isEmpty { out = new(.videoAudio) + new(.speechText) + words }
            else if has(.videoAudio) { out = pick([.videoTrim]) + new(.videoAudio) }
            else {
                out = pick(videoJobs)
                // A GIF, a loop or a still is the end of the video's own steps.
                if let k = out.firstIndex(where: { $0.block == .videoLoop || $0.block == .videoGif || $0.block == .videoStill }) { out = Array(out.prefix(k + 1)) }
            }
        case .audio: if words.isEmpty, !has(.speechText) { return nil }; out = new(.speechText) + words
        case .pdf: out = !words.isEmpty || has(.pdfText) ? pick([.pdfPages]) + new(.pdfText) + words : pick([.pdfPages, .pdfShrink, .pdfLock])
        // A code for a website opens it: the page itself isn't read.
        case .web: out = has(.makeQr) && words.allSatisfy { $0.block == .makeQr || $0.block == .cleanLinks } ? words : new(.pageText) + words
        case .photo:
            if has(.readCode) { out = pick([.readCode, .scamCheck]) }
            else if has(.identify), words.isEmpty { out = pick([.identify]) }
            else if has(.describe), words.isEmpty { out = pick([.describe]) }
            // The words are wanted, so changes to the picture itself only matter when it's kept: they come first.
            else if !words.isEmpty || has(.readText) { out = pick([.hideSensitive]) + new(.readText) + words }
            else { out = pick(photoJobs) + pick([.photoPdf, .pdfShrink, .pdfLock]) }
        case .text: out = words
        }
        // An address book card, an event, a sheet or a code is an ending: nothing can follow it.
        if let k = out.firstIndex(where: { [.businessCard, .calendarEvent, .makeTable, .addToList, .returnBy, .makeQr, .wifiQr, .contactQr].contains($0.block) }) { out = Array(out.prefix(k + 1)) }
        return out.isEmpty ? nil : out
    }

    // MARK: How it leaves

    /// By email or as a message, when the words say so. "This email", "my email" is what they start from, not an ending.
    static func ending(_ clean: String) -> ChainFinish? {
        let s = " " + clean.lowercased() + " "
        func like(_ p: String) -> Bool { Rx.of(p).hit(s) }
        if (like(#"\b(?:and|then|or|to|can|i|just|will|please|to be|and then) e?-?mails? (?:it|them|me|this|that|to|my|the|a|him|her|everyone|when)?\b|\be-?mail (?:it|them|me|to|a copy|everyone|him|her|my|this|these|those)\b|\b(?:by|via|on|over|through|in an?|as an?|to my|enough to|i can) e-?mail\b|\binto an? .{0,16}e-?mail\b|\band e-?mail\b|\b(?:send|sends|sent) .{0,40}\be-?mail\b"#) &&
           (!like(#"\bemail address(?:es)?\b"#) || like(#"\bsend\b|\bemail it\b"#))) { return ChainFinish(kind: .mail, to: "") }
        if (like(#"\b(?:by|via|as a) (?:text|sms|message)\b|\b(?:and|then) text (?:it|them|to)?\b|\btext (?:it|them|this) to\b|\b(?:send|share|sends) .{0,26}(?:on|over|via|by|through|to|in) .{0,10}(?:whats ?app|imessage|messenger|telegram|text)\b|\bsend a (?:text|message)\b"#)) { return ChainFinish(kind: .message, to: "") }
        return nil
    }

    // MARK: Settings in the words

    /// "Pages 3 to 5", "pages 1, 4 and 6", as the step lists them; empty when no number was said.
    static func pages(_ s: String) -> String {
        if let m = Rx.of(#"\bfirst (\d+) pages\b"#).find(s), let n = Int(m[1]), n > 1 { return "1-\(n)" }
        guard let m = Rx.of(#"\bpages? (\d+(?: ?(?:-|–|to|until|through|till|and|&|,) ?(?:and )?\d+)*)"#).find(s) else { return "" }
        return Rx.of(#" ?(?:,? ?\band\b|&|,) ?"#).replace(Rx.of(#" ?(?:–|\bto\b|\buntil\b|\bthrough\b|\btill\b) ?"#).replace(m[1], "-"), ", ")
    }
    private static func sentences(_ s: String) -> String {
        guard let w = Rx.of(#"\b(one|two|three|four|five|\d+)[ -](?:sentence|line)"#).find(s)?[1] else { return "3" }
        return ["one": "1", "two": "2", "three": "3", "four": "4", "five": "5"][w] ?? w
    }
    /// The language they want it in: the last one after in / into / to, never the one it's coming from.
    static func language(_ s: String) -> String? {
        let all = ChainText.languages.compactMap { l in Rx.of("\\b(?:into|to|in) (?:the )?\(l.name.lowercased())\\b").all(s).last.map { ($0.range.lowerBound, l.code) } }
        guard let hit = all.max(by: { $0.0 < $1.0 }) else { return nil }
        // "a menu in japanese" says what it is, not what it should become, when nothing else asks for a translation.
        let before = String(s[..<hit.0]).replacingOccurrences(of: #"\s+$"#, with: "", options: .regularExpression)
        if Rx.of(#"\b(?:menu|page|webpage|website|letter|article|text|message|book|sign)$"#).hit(before), !s.contains("translat"), !Rx.of(#"\b(?:turn|make|get|change|put|convert)\b"#).hit(s) { return nil }
        return hit.1
    }

    // MARK: Things Tenzy's steps don't do

    /// A request about something else altogether (a taxi, the lights, the news). Whole subjects, so a new way of asking for
    /// one is caught too. Only used when no job above was found with something to do it on.
    static func outside(_ clean: String) -> Bool {
        let s = " " + clean.lowercased() + " "
        let p = #"\b(?:book|order|buy|reserve|rent|hire) (?:me |us )?(?:a |an |some |my |the )|\b(?:pay|transfer|invest|deposit|withdraw|donate) |\b(?:taxi|uber|flights?|hotels?|train tickets?|restaurants?|pizza|groceries|parcel|package|delivery|weather|forecast|news|traffic|directions|lottery|bitcoin|stocks?|shares)\b|\b(?:turn|switch) (?:on|off) |\b(?:play|sing) (?:some |a |me |my |the )?(?:music|song|playlist|game|radio)|\b(?:call|phone|ring|facetime) (?:my|the|a|him|her|them|\w+ now)\b|\bwrite (?:me |us )?(?:a|an) (?:novel|story|poem|song|book|essay|speech|cv|resume)|\bset (?:an |my |the )?(?:alarm|thermostat)|\bwho (?:is|won|was)\b|\b(?:3d|three d) (?:model|print)|\bunlock my (?:car|door)"#
        return Rx.of(p).hit(s)
    }

    // MARK: Other languages

    /// The words that carry a request, in the app's other eight languages, as the English the rules read. Only used when the
    /// request is in that language, so "die", "note" or "per" in an English sentence are left alone.
    static func english(_ ask: String) -> String {
        if let known = kept.object(forKey: ask as NSString) { return known as String }
        let out = inEnglish(SpeedWords.english(ask)); kept.setObject(out as NSString, forKey: ask as NSString); return out
    }
    nonisolated(unsafe) private static let kept: NSCache<NSString, NSString> = { let c = NSCache<NSString, NSString>(); c.countLimit = 200; return c }()       // a sentence is read several times while it's planned
    private static func inEnglish(_ ask: String) -> String {
        let t = " " + ask.lowercased().replacingOccurrences(of: "\u{2019}", with: "'") + " "
        func any(_ r: ClosedRange<UInt32>) -> Bool { t.unicodeScalars.contains { r.contains($0.value) } }
        // Scripts written without spaces, and Hindi, are recognised by their letters.
        let han = any(0x4E00...0x9FFF), kana = any(0x3040...0x30FF), deva = any(0x0900...0x097F)
        if kana || han || deva {
            let code = deva ? "hi" : kana ? "ja" : "zh", table = (deva ? hi : kana ? ja : zh).sorted(by: { $0.0.count > $1.0.count })
            func swap(_ s: String) -> String { table.reduce(s) { $0.replacingOccurrences(of: $1.0, with: " \($1.1) ") } }
            return swap(RuleWords.english(t, code, words: swap)).split(separator: " ").joined(separator: " ")
        }
        let words = Set(t.split { !$0.isLetter && $0 != "'" }.map(String.init))
        // "La" is in four of them: the language whose job words are there too is the one it's in.
        func jobs(_ l: Tongue) -> Int { l.words.filter { $0.0 != $0.1 && Rx.of(Tongue.word($0.0)).hit(t) }.count }
        let scored = latin.map { ($0, words.intersection($0.marks).count * 2 + jobs($0)) }
        guard let top = scored.map(\.1).max(), let best = scored.first(where: { $0.1 == top })?.0 else { return ask }
        let foreign = t.unicodeScalars.contains { (0xC0...0x24F).contains($0.value) }, english: Set<String> = ["the", "my", "this", "and", "from", "of", "for", "with", "remove", "as", "into", "it", "by", "make"]
        let marks = words.intersection(best.marks).count + (foreign && jobs(best) >= 1 || jobs(best) >= 2 && words.isDisjoint(with: english) ? 1 : 0)
        if marks < 1 { return ask }
        let plain: Set<String> = ["the", "my", "this", "and", "it", "to", "a", "of", "for", "with", "please", "make", "from"]
        if words.intersection(plain).subtracting(best.marks).count >= max(2, marks + 1) { return ask }
        let table = best.words.sorted(by: { $0.0.count > $1.0.count })
        func swap(_ s: String) -> String { table.reduce(s) { Rx.of(Tongue.word($1.0)).replace($0, $1.1) } }
        var out = swap(RuleWords.english(t, best.lang, words: swap))
        out = Rx.of(#"\bsign this (?:este|esta|mi|el|la|ce|cet|cette|mon|ma|le|dieses|diesen|diese|mein|das|den|questo|questa|il|mio|mia|meu|minha|o|a) "#).replace(out, "sign this ")
        // "Remove el background": the rules read "the".
        if marks >= 2 { out = Rx.of("(?<= )(?:el|la|los|las|le|les|il|lo|gli|die|der|das|den|dem|os|as)(?= )").replace(out, "the") }
        return out.split(separator: " ").joined(separator: " ")
    }

    private struct Tongue {
        let lang: String; let marks: Set<String>; let words: [(String, String)]
        static func word(_ w: String) -> String { "(?<![\\p{L}'])(?:\(w))(?![\\p{L}])" }
    }
    private static let latin: [Tongue] = [
        Tongue(lang: "es", marks: ["estos", "unos", "uno", "cuando", "cada", "pesa", "más", "menos", "si", "salvo", "página", "línea", "el", "la", "los", "las", "mis", "mi", "esta", "este", "estas", "una", "un", "haz", "pon", "quita", "quiero", "por", "hacer", "convierte", "traduce", "resume", "envía", "envíalo", "y", "más"],
               words: [("pegatinas?|calcoman[ií]as?", "sticker"), ("dibujos? animados?|caricatura", "cartoon"), ("boceto|dibujo a l[aá]piz", "sketch"), ("rec[oó]rta\\w*", "crop"), ("g[ií]ra\\w*|r[oó]ta\\w*", "rotate"), ("ralent[ií]\\w*|m[aá]s lento|c[aá]mara lenta", "slow down"), ("aceler\\w*|m[aá]s r[aá]pido", "speed up"), ("al rev[eé]s|hacia atr[aá]s|marcha atr[aá]s", "backwards"), ("firma\\w*", "sign this"), ("l[eé]e(?:lo|la|me|melo)?|leer", "read out loud"), ("en voz alta", "out loud"), ("escribe (?:lo que|qu[eé])", "write out"), ("se dice", "what is said"), ("tabla", "table"), ("subt[ií]tul\\w*", "captions"), ("vertical", "vertical"), ("m[aá]s (?:clara|claro|brillante|luminos[oa])|aclara\\w*", "brighter"), ("m[aá]s n[ií]tid[oa]|enfoca\\w*", "sharper"), ("foto de (?:pasaporte|carnet)", "passport photo"), ("c[oó]digo qr", "qr code"), ("agenda", "calendar"), ("contacto", "contact"), ("ac[oó]rta\\w*", "shorten"), ("sin (?:el )?(?:sonido|audio)", "without sound"), ("en (?:fotos?|im[aá]genes)", "into photos"), ("en (?:una )?(?:pegatina|sticker)", "into a sticker"), ("en (?:una )?tabla", "into a table"), ("esc[oó]nde\\w*", "hide"), ("direcci[oó]n", "address"), ("nombre", "name"), ("matr[ií]cula", "number plate"), ("escrib\\w*", "write"), ("en escala de grises", "grayscale"),
                       ("fotos?", "photo"), ("im[aá]genes|imagen", "image"), ("v[ií]deos?", "video"), ("capturas? de pantalla|captura", "screenshot"), ("recibos?|tickets?", "receipt"), ("grabaci[oó]n(?:es)?", "recording"),
                       ("nota de voz|mensaje de voz|notas de voz", "voice memo"), ("fondo", "background"), ("ubicaci[oó]n", "location"), ("contraseña", "password"), ("men[uú]", "menu"), ("p[aá]gina web", "web page"), ("art[ií]culo", "article"),
                       ("texto", "text"), ("mensaje", "message"), ("tarjeta de visita", "business card"), ("cartel", "poster"), ("calendario", "calendar"), ("gastos", "expenses"), ("hoja de c[aá]lculo", "spreadsheet"), ("tareas", "tasks"),
                       ("m[aá]s pequeñ[oa]s?|red[uú]c\\w+|compr[ií]m\\w+|ach[ií]ca\\w*", "smaller"), ("qu[ií]ta\\w*|elim[ií]na\\w*|b[oó]rra\\w*", "remove"), ("trad[uú]c\\w+", "translate"), ("transcr[ií]\\w+", "transcribe"), ("res[uú]m\\w+", "summarize"),
                       ("conv[ie]+rt\\w+|transforma\\w*|pasa\\w*", "turn"), ("env[ií]\\w+|manda\\w*", "send it"), ("por correo(?: electr[oó]nico)?|por e-?mail", "by email"), ("por (?:mensaje|sms)", "by text"), ("haz|hacer|hazme|crea\\w*", "make"), ("m[aá]nda(?:lo|la|los|las)", "send it"), ("primer[oa]s?", "first"), ("[uú]ltim[oa]s?", "last"), ("segundos", "seconds"), ("c[oó]rta(?:le)?|recorta", "cut"), ("al ingl[eé]s|en ingl[eé]s", "to english"), ("al español", "to spanish"), ("al franc[eé]s", "to french"),
                       ("en voz alta", "out loud"), ("caras?|rostros?", "faces"), ("difum[ií]na\\w*|oc[uú]lta\\w*|t[aá]pa\\w*", "blur"), ("sin sonido|silencia\\w*|quita\\w* el (?:sonido|audio)", "mute"), ("subt[ií]tulos", "captions"), ("en pdf|a pdf", "into a pdf"), ("en gif", "into a gif"), ("tres frases", "three sentences"), ("estafa", "scam"), ("firma\\w*", "sign this"), ("y|e", "and"), ("por whats ?app", "on whatsapp"), ("resumen", "summary"), ("documento", "document"), ("luego|despu[eé]s", "then"), ("junt[oa]s", "together"), ("blanco y negro", "black and white"), ("lugar", "location"), ("(?:este|mi|un) audio|(?:estos|mis) audios", "this recording"), ("(?:el |del )audio", "the sound"), ("solo (?:el )?(?:sonido|audio)", "only the sound"), ("(?:en|a) texto", "into text"), ("en (?:un )?(?:solo|uno)(?: solo)?", "into one"), ("junta\\w*|une|unir|combina\\w*", "join"), ("divide\\w*|separa\\w*", "split"), ("comprime\\w*", "compress"), ("tradu\\w+", "translate"), ("sonido", "sound"), ("pon(?:le|er)?|a[nñ]ad\\w*|agreg\\w*", "add"), ("m[aá]s grandes?|agranda\\w*|ampl[ií]a\\w*", "bigger"), ("marca de agua", "watermark")]),
        Tongue(lang: "fr", marks: ["quand", "lorsque", "chaque", "plus", "moins", "si", "elle", "sauf", "ligne", "le", "la", "les", "mes", "mon", "ma", "ce", "cette", "ces", "une", "un", "du", "des", "sur", "en", "réduis", "supprime", "traduis", "transcris", "mets", "et", "l'arrière", "veux"],
               words: [("autocollants?|stickers?", "sticker"), ("dessin anim[eé]|bande dessin[eé]e|caricature", "cartoon"), ("croquis|dessin au crayon", "sketch"), ("recadre\\w*|rogne\\w*", "crop"), ("tourne\\w*|pivote\\w*|fais pivoter", "rotate"), ("ralentis\\w*|plus lente?|au ralenti", "slow down"), ("acc[eé]l[eè]re\\w*|plus rapide", "speed up"), ("[aà] l'envers", "backwards"), ("signe\\w*", "sign this"), ("lis(?:-l[ea]|-moi)?", "read out loud"), ("[aà] voix haute|[aà] haute voix", "out loud"), ("[eé]cris ce qui", "write out"), ("est dit", "what is said"), ("tableau", "table"), ("sous-titr\\w*", "captions"), ("vertical\\w*", "vertical"), ("plus (?:clair|claire|lumineu\\w*)|[eé]claircis\\w*", "brighter"), ("plus nette?", "sharper"), ("photo (?:de passeport|d'identit[eé])", "passport photo"), ("code qr", "qr code"), ("calendrier", "calendar"), ("contact", "contact"), ("raccourcis\\w*", "shorten"), ("sans (?:le )?son", "without sound"), ("en (?:photos?|images?)", "into photos"), ("en (?:un )?(?:autocollant|sticker)", "into a sticker"), ("en (?:un )?tableau", "into a table"), ("dissimule\\w*", "hide"), ("adresse", "address"), ("nom", "name"), ("plaque d'immatriculation", "number plate"), ("[eé]cris\\w*", "write"), ("en niveaux de gris", "grayscale"),
                       ("photos?", "photo"), ("images?", "image"), ("vid[eé]os?", "video"), ("captures? d'[eé]cran", "screenshot"), ("tickets?(?: de caisse)?|re[cç]us?", "receipt"), ("enregistrements?", "recording"), ("message vocal|messages vocaux|note vocale|m[eé]mo vocal", "voice memo"),
                       ("(?:l')?arri[eè]re-plan|(?:le )?fond", "background"), ("localisation|position", "location"), ("mot de passe", "password"), ("page web", "web page"), ("(?:l')?article", "article"), ("texte", "text"), ("carte de visite", "business card"), ("affiche", "poster"), ("calendrier|agenda", "calendar"),
                       ("d[eé]penses", "expenses"), ("tableur|feuille de calcul", "spreadsheet"), ("t[aâ]ches", "tasks"), ("r[eé]duis?\\w*|r[eé]duire|compresse\\w*|plus petite?s?", "smaller"), ("supprime\\w*|enl[eè]ve\\w*|retire\\w*|efface\\w*", "remove"), ("tradui\\w+", "translate"), ("transcri\\w+", "transcribe"),
                       ("r[eé]sume\\w*", "summarize"), ("transforme\\w*|convertis\\w*|convertir", "turn"), ("envoie\\w*|envoyer", "send it"), ("par (?:e-?mail|courriel|mail)", "by email"), ("par (?:message|sms|texto)", "by text"), ("premi[eè]re?s?", "first"), ("derni[eè]re?s?", "last"), ("secondes", "seconds"), ("coupe\\w*", "cut"), ("en anglais", "to english"), ("en français", "to french"), ("en espagnol", "to spanish"),
                       ("[aà] voix haute", "out loud"), ("visages?", "faces"), ("floute\\w*|cache\\w*|masque\\w*", "blur"), ("sans (?:le )?son|(?:coupe|enl[eè]ve|supprime|retire)r? le son", "mute"), ("sous-titres", "captions"), ("en pdf", "into a pdf"), ("en gif", "into a gif"), ("trois phrases", "three sentences"), ("arnaque", "scam"), ("signe\\w*", "sign this"), ("et", "and"), ("par whats ?app|sur whats ?app", "on whatsapp"), ("r[eé]sum[eé]", "summary"), ("puis|ensuite", "then"), ("ensemble", "together"), ("noir et blanc", "black and white"), ("lieu|endroit", "location"), ("(?:cet|mon|un) audio", "this recording"), ("(?:l'audio|la bande son)", "the sound"), ("(?:juste|seulement|que) le son", "only the sound"), ("en texte", "into text"), ("fusionne\\w*|r[eé]unis\\w*|assemble\\w*|joins|joindre", "join"), ("s[eé]pare\\w*|divise\\w*", "split"), ("le son", "the sound"), ("ajoute\\w*|remets|remettre", "add"), ("plus grande?s?|agrandi\\w*", "bigger"), ("filigrane", "watermark"), ("document", "letter")]),
        Tongue(lang: "de", marks: ["wenn", "falls", "jeder", "jede", "es", "sie", "mehr", "ist", "zeile", "seite", "das", "der", "die", "den", "dem", "diese", "diesen", "dieses", "dieser", "mein", "meine", "ein", "eine", "mach", "und", "aus", "ins", "zusammen", "umwandeln", "verkleinern", "übersetze", "bitte", "per", "transkribiere", "entfernen"],
               words: [("aufkleber|sticker", "sticker"), ("cartoon|comic|zeichentrick", "cartoon"), ("skizze|bleistiftzeichnung", "sketch"), ("zuschneide\\w*|beschneide\\w*", "crop"), ("drehe?\\w*", "rotate"), ("verlangsam\\w*|langsamer|zeitlupe", "slow down"), ("beschleunig\\w*|schneller", "speed up"), ("r[uü]ckw[aä]rts", "backwards"), ("unterschreib\\w*", "sign this"), ("lies|vorles\\w*", "read out loud"), ("laut vor|laut", "out loud"), ("schreib(?:e)? auf", "write out"), ("gesagt wird", "what is said"), ("tabelle", "table"), ("untertitel\\w*", "captions"), ("hochformat|hochkant", "vertical"), ("heller|aufhell\\w*", "brighter"), ("sch[aä]rfer|sch[aä]rfe\\w*", "sharper"), ("passfoto|passbild", "passport photo"), ("qr-?code", "qr code"), ("kalender", "calendar"), ("kontakt", "contact"), ("k[uü]rze\\w*", "shorten"), ("drei", "three"), ("ohne ton", "without sound"), ("in (?:fotos?|bilder|ein bild|ein foto)", "into photos"), ("in (?:einen )?(?:aufkleber|sticker)", "into a sticker"), ("in (?:eine )?tabelle", "into a table"), ("versteck\\w*", "hide"), ("adresse|anschrift", "address"), ("namen?", "name"), ("nummernschild|kennzeichen", "number plate"), ("schreib\\w*", "write"), ("graustufen", "grayscale"),
                       ("fotos?|bild(?:er)?", "photo"), ("videos?", "video"), ("bildschirmfotos?", "screenshot"), ("belege?|quittung(?:en)?|kassenbons?", "receipt"), ("aufnahmen?", "recording"), ("sprachnachricht(?:en)?|sprachnotiz(?:en)?|sprachmemo", "voice memo"), ("hintergrund", "background"),
                       ("standort", "location"), ("passwort", "password"), ("webseite", "web page"), ("artikel", "article"), ("text", "text"), ("nachricht", "message"), ("visitenkarte", "business card"), ("plakat", "poster"), ("kalender", "calendar"), ("ausgaben", "expenses"), ("tabelle", "spreadsheet"), ("aufgaben", "tasks"),
                       ("verkleiner\\w*|kleiner|komprimier\\w*", "smaller"), ("entfern\\w*|l[oö]sch\\w*|weg", "remove"), ("[uü]bersetz\\w*", "translate"), ("transkribier\\w*|abtippen|tippe .{0,12}ab", "transcribe"), ("fasse|zusammenfass\\w*|zusammen", "summarize"), ("umwandeln|verwandel\\w*|wandle", "turn"),
                       ("senden|schick\\w*|sende", "send it"), ("per e-?mail", "by email"), ("per (?:nachricht|sms)|als nachricht", "by text"), ("erste[nrs]?", "first"), ("letzte[nrs]?", "last"), ("sekunden", "seconds"), ("schneide\\w*", "cut"), ("ins englische|auf englisch", "to english"), ("ins deutsche", "to german"), ("ins spanische", "to spanish"), ("laut vor\\w*|vorlesen", "out loud"), ("gesichter|gesicht", "faces"), ("verpixel\\w*|verdeck\\w*|unkenntlich", "blur"),
                       ("stumm\\w*|ohne ton|entfern\\w* den ton", "mute"), ("untertitel", "captions"), ("in (?:ein )?pdf|als pdf", "into a pdf"), ("in (?:ein )?gif|als gif", "into a gif"), ("drei s[aä]tze\\w*", "three sentences"), ("betrug", "scam"), ("unterschreib\\w*", "sign this"), ("brief", "letter"), ("nimm", "remove"), ("aus dem", "from the"), ("und", "and"), ("(?:per|[uü]ber|via) whats ?app", "on whatsapp"), ("zusammenfassung", "summary"), ("dokument", "document"), ("dann|danach", "then"), ("schwarz-?(?:wei(?:ß|ss)|und wei(?:ß|ss))|schwarz wei(?:ß|ss)", "black and white"), ("aufnahmeort|den ort|ort", "location"), ("(?:diese |die |meine )?audiodatei|audio", "this recording"), ("nur (?:eine |die |den )?(?:tondatei|tonspur|audiodatei|ton)", "only the sound"), ("per mail", "by email"), ("in(?: einen)? text", "into text"), ("verbinde\\w*|zusammenf[uü]g\\w*", "join"), ("teile|trenne\\w*", "split"), ("(?:den |der )?ton", "sound"), ("hinzuf[uü]g\\w*|f[uü]ge", "add"), ("gr[oö](?:ß|ss)er|vergr[oö](?:ß|ss)er\\w*", "bigger"), ("wasserzeichen", "watermark")]),
        Tongue(lang: "it", marks: ["quando", "ogni", "se", "più", "meno", "supera", "pagina", "riga", "il", "lo", "la", "questa", "questo", "queste", "questi", "mia", "mio", "dalla", "dal", "una", "un", "togli", "traduci", "riassumi", "trascrivi", "comprimi", "rimpicciolisci", "e", "metti"],
               words: [("adesiv[oi]", "sticker"), ("cartone animato|fumetto", "cartoon"), ("schizzo|disegno a matita", "sketch"), ("ritaglia\\w*", "crop"), ("ruota\\w*|gira\\w*", "rotate"), ("rallenta\\w*|pi[uù] lent[oa]", "slow down"), ("accelera\\w*|velocizza\\w*|pi[uù] veloce", "speed up"), ("al contrario|all'indietro", "backwards"), ("firma\\w*", "sign this"), ("leggi(?:lo|la|melo)?", "read out loud"), ("ad alta voce|a voce alta", "out loud"), ("scrivi (?:quello che|cosa)", "write out"), ("viene detto", "what is said"), ("tabella", "table"), ("sottotitol\\w*", "captions"), ("verticale", "vertical"), ("pi[uù] (?:chiar|luminos)[oa]|schiarisci\\w*", "brighter"), ("pi[uù] nitid[oa]", "sharper"), ("fototessera|foto (?:per il )?passaporto", "passport photo"), ("codice qr", "qr code"), ("calendario|agenda", "calendar"), ("contatto", "contact"), ("accorcia\\w*", "shorten"), ("senza (?:audio|suono)", "without sound"), ("in (?:foto|immagin[ei])", "into photos"), ("in (?:un )?adesivo", "into a sticker"), ("in (?:una )?tabella", "into a table"), ("nascondi\\w*", "hide"), ("indirizzo", "address"), ("nome", "name"), ("targa", "number plate"), ("scrivi\\w*", "write"), ("in scala di grigi", "grayscale"),
                       ("foto", "photo"), ("immagin[ei]", "image"), ("video", "video"), ("scontrin[oi]|ricevut[ae]", "receipt"), ("registrazion[ei]", "recording"), ("nota vocale|messaggio vocale|note vocali", "voice memo"), ("sfondo", "background"), ("posizione", "location"), ("password", "password"),
                       ("pagina web", "web page"), ("articolo", "article"), ("testo", "text"), ("messaggio", "message"), ("biglietto da visita", "business card"), ("locandina|manifesto", "poster"), ("calendario", "calendar"), ("spese", "expenses"), ("foglio di calcolo", "spreadsheet"), ("attivit[aà]", "tasks"),
                       ("rimpicciolisc\\w*|comprim\\w*|riduci\\w*|pi[uù] piccol[oaie]", "smaller"), ("togli\\w*|rimuov\\w*|elimina\\w*|cancella\\w*", "remove"), ("traduc\\w*|traduci", "translate"), ("trascriv\\w*", "transcribe"), ("riassum\\w*", "summarize"), ("trasforma\\w*|converti\\w*", "turn"),
                       ("invia\\w*|manda\\w*", "send it"), ("per e-?mail|via e-?mail", "by email"), ("per messaggio|via sms|via messaggio", "by text"), ("prim[oaie]", "first"), ("ultim[oaie]", "last"), ("secondi", "seconds"), ("taglia\\w*", "cut"), ("in inglese", "to english"), ("in italiano", "to italian"), ("ad alta voce", "out loud"), ("volt[oi]|facc[ei]a?", "faces"), ("sfoca\\w*|nascondi\\w*", "blur"), ("senza audio|muto|togli\\w* (?:l'audio|il suono)", "mute"), ("sottotitoli", "captions"), ("in pdf", "into a pdf"), ("in gif", "into a gif"), ("tre frasi", "three sentences"), ("truffa", "scam"), ("e|ed", "and"), ("(?:su|per|via) whats ?app", "on whatsapp"), ("riassunto", "summary"), ("documento", "document"), ("poi", "then"), ("insieme", "together"), ("bianco e nero", "black and white"), ("luogo", "location"), ("questo audio|un audio", "this recording"), ("solo (?:l'audio|il suono)", "only the sound"), ("in testo", "into text"), ("unisci\\w*|unire", "join"), ("dividi\\w*|separa\\w*", "split"), ("suono|l'audio", "sound"), ("aggiungi\\w*", "add"), ("pi[uù] grand[ei]|ingrandisc\\w*", "bigger"), ("filigrana", "watermark")]),
        Tongue(lang: "pt", marks: ["senha", "do", "da", "tire", "reduza", "adicione", "som", "quando", "cada", "se", "mais", "menos", "maior", "página", "linha", "o", "os", "as", "esta", "este", "desta", "deste", "nesta", "neste", "meu", "minha", "uma", "um", "coloque", "remova", "traduza", "transcreva", "transforme", "diminua", "e", "para", "áudio"],
               words: [("figurinhas?|adesivos?", "sticker"), ("desenho animado|quadrinhos", "cartoon"), ("esbo[cç]o|desenho a l[aá]pis", "sketch"), ("recort\\w*", "crop"), ("gir[ea]\\w*|rotacion\\w*", "rotate"), ("desaceler\\w*|mais lento|c[aâ]mera lenta", "slow down"), ("aceler\\w*|mais r[aá]pido", "speed up"), ("de tr[aá]s para (?:a )?frente|ao contr[aá]rio", "backwards"), ("assin\\w*", "sign this"), ("leia\\w*|l[eê] (?:pra|para) mim", "read out loud"), ("em voz alta", "out loud"), ("escreva o que", "write out"), ("[eé] dito|foi dito", "what is said"), ("tabela", "table"), ("legend\\w*", "captions"), ("vertical", "vertical"), ("mais (?:clar|brilhante|iluminad)\\w*|clarei\\w*", "brighter"), ("mais n[ií]tid[oa]", "sharper"), ("foto (?:de|para) passaporte|foto 3x4", "passport photo"), ("c[oó]digo qr", "qr code"), ("agenda", "calendar"), ("contato", "contact"), ("encurt\\w*", "shorten"), ("sem (?:som|[aá]udio)", "without sound"), ("em (?:fotos?|imagens|imagem)", "into photos"), ("em (?:uma )?(?:figurinha|adesivo)", "into a sticker"), ("em (?:uma )?tabela", "into a table"), ("escond\\w*", "hide"), ("endere[cç]o", "address"), ("nome", "name"), ("placa do carro", "number plate"), ("escrev\\w*", "write"), ("em escala de cinza", "grayscale"),
                       ("fotos?", "photo"), ("imagem|imagens", "image"), ("v[ií]deos?", "video"), ("captura de tela", "screenshot"), ("recibos?|notas? fisca(?:l|is)", "receipt"), ("grava[cç][aã]o|grava[cç][oõ]es|[aá]udio", "recording"), ("mensagem de voz|nota de voz", "voice memo"), ("fundo", "background"),
                       ("localiza[cç][aã]o", "location"), ("senha", "password"), ("p[aá]gina da web|site", "web page"), ("artigo", "article"), ("texto", "text"), ("mensagem", "message"), ("cart[aã]o de visita", "business card"), ("cartaz", "poster"), ("calend[aá]rio|agenda", "calendar"), ("despesas", "expenses"), ("planilha", "spreadsheet"), ("tarefas", "tasks"),
                       ("diminu\\w*|reduz\\w*|comprim\\w*|menor", "smaller"), ("remov\\w*|tir[ea]\\w*|apag\\w*", "remove"), ("traduz\\w*", "translate"), ("transcrev\\w*", "transcribe"), ("resum\\w*", "summarize"), ("transform\\w*|convert\\w*", "turn"), ("envi\\w*|mand\\w*", "send it"), ("por e-?mail", "by email"), ("por (?:mensagem|sms)", "by text"), ("primeir[oa]s?", "first"), ("[uú]ltim[oa]s?", "last"), ("segundos", "seconds"), ("cort[ea]\\w*", "cut"),
                       ("para (?:o )?ingl[eê]s|em ingl[eê]s", "to english"), ("para (?:o )?portugu[eê]s", "to portuguese"), ("em voz alta", "out loud"), ("rostos?", "faces"), ("desfo[cq]\\w*|escond\\w*", "blur"), ("sem som|mudo|(?:tir[ea]|remov[ae])\\w* o (?:som|[aá]udio)", "mute"), ("legendas", "captions"), ("em pdf", "into a pdf"), ("em gif", "into a gif"), ("tr[eê]s frases", "three sentences"), ("golpe", "scam"), ("e", "and"), ("(?:por|pelo|no) whats ?app", "on whatsapp"), ("resumo", "summary"), ("documento", "document"), ("depois", "then"), ("junt[oa]s", "together"), ("preto e branco", "black and white"), ("lugar|local", "location"), ("em texto|para texto", "into text"), ("(?:do |o )[aá]udio", "the sound"), ("(?:s[oó]|apenas) o (?:som|[aá]udio)", "only the sound"), ("junt[ae]\\w*|una|unir|combin\\w*", "join"), ("divid\\w*|separ\\w*", "split"), ("som", "sound"), ("adicion\\w*|coloqu\\w*|coloca\\w*", "add"), ("aument\\w*|maior", "bigger"), ("marca d['e] ?[aá]gua", "watermark")]),
    ]
    private static let hi: [(String, String)] = [
        ("स्टिकर", "sticker"), ("कार्टून", "cartoon"), ("घुमाओ", "rotate"), ("घुमा दो", "rotate"), ("धीमा", "slow down"), ("तेज़ करो", "speed up"), ("उल्टा चलाओ", "backwards"), ("काटो", "trim"), ("ज़ोर से पढ़", "read out loud"), ("पढ़कर सुनाओ", "read out loud"), ("तालिका", "table"), ("टेबल", "table"), ("सबटाइटल", "captions"), ("कैप्शन", "captions"), ("साइन करो", "sign this"), ("नाम", "name"), ("पता", "address"), ("क्यूआर कोड", "qr code"), ("फोटो में बदलो", "into photos"), ("फ़ोटो में बदलो", "into photos"), ("जीआईएफ", "gif"), ("संपर्क", "contact"), ("आवाज़ के बिना", "without sound"),
        ("फोटो से पीडीएफ", "photo into a pdf"), ("फ़ोटो", "photo"), ("फोटो", "photo"), ("तस्वीर", "picture"), ("वीडियो", "video"), ("स्क्रीनशॉट", "screenshot"), ("रसीद", "receipt"), ("रिकॉर्डिंग", "recording"), ("वॉइस मैसेज", "voice memo"), ("बैकग्राउंड", "background"), ("लोकेशन", "location"),
        ("पासवर्ड", "password"), ("पीडीएफ", "pdf"), ("में बदलो", "into a"), ("टेक्स्ट", "text"), ("लेख", "article"), ("संदेश", "message"), ("कैलेंडर", "calendar"), ("खर्च", "expenses"), ("छोटा", "smaller"), ("छोटी", "smaller"), ("हटाओ", "remove"), ("हटाएँ", "remove"), ("हटा दो", "remove"), ("अनुवाद", "translate this text"),
        ("अंग्रेज़ी में", "to english"), ("अंग्रेजी में", "to english"), ("हिंदी में", "to hindi"), ("सारांश", "summarize"), ("लिखो", "write out"), ("ज़ोर से पढ़ो", "read out loud"), ("चेहरे", "faces"), ("छिपाओ", "hide"), ("ईमेल करो", "and email it"), ("आवाज़ हटाओ", "mute"), ("ब्लैक एंड व्हाइट", "black and white"), ("और", "and"), ("फिर", "then"), ("जोड़ दो", "join"), ("जगह", "location"), ("बड़ा", "bigger"), ("बड़ी", "bigger"), ("वॉटरमार्क", "watermark"), ("आवाज़ जोड़ो", "add sound"), ("धोखा", "scam"), ("कार्यों", "tasks")]
    private static let ja: [(String, String)] = [
        ("ステッカー", "sticker"), ("シール", "sticker"), ("スタンプ", "sticker"), ("漫画", "cartoon"), ("アニメ風", "cartoon"), ("スケッチ", "sketch"), ("回転", "rotate"), ("切り抜", "cut out"), ("トリミング", "crop"), ("短く", "trim"), ("スロー", "slow down"), ("遅く", "slow down"), ("速く", "speed up"), ("早送り", "speed up"), ("逆再生", "backwards"), ("音声", "recording"), ("文字にして", "into text"), ("文字に", "into text"), ("音だけ", "only the sound"), ("署名", "sign this"), ("サイン", "sign this"), ("声に出して読", "read out loud"), ("表にして", "into a table"), ("縦長", "vertical"), ("明るく", "brighter"), ("証明写真", "passport photo"), ("qrコード", "qr code"), ("連絡先", "contact"), ("住所", "address"), ("名前", "name"), ("ナンバープレート", "number plate"), ("写真に変換", "into photos"), ("画像に変換", "into photos"), ("ビデオをgif", "video into a gif"), ("音なし", "without sound"), ("パスワードをかけ", "lock with a password"), ("ロック", "lock"),
        ("写真", "photo"), ("画像", "image"), ("動画", "video"), ("ビデオ", "video"), ("スクリーンショット", "screenshot"), ("レシート", "receipt"), ("領収書", "receipt"), ("録音", "recording"), ("ボイスメモ", "voice memo"), ("背景", "background"), ("位置情報", "location"), ("パスワード", "password"), ("をpdfに", "into a pdf"), ("pdfにして", "into a pdf"),
        ("文章", "text"), ("テキスト", "text"), ("記事", "article"), ("メッセージ", "message"), ("名刺", "business card"), ("カレンダー", "calendar"), ("経費", "expenses"), ("小さく", "smaller"), ("圧縮", "compress"), ("消して", "remove"), ("削除", "remove"), ("取って", "remove"), ("翻訳", "translate"), ("英語に", "to english"), ("日本語に", "to japanese"),
        ("文字起こし", "transcribe"), ("要約", "summarize"), ("まとめて", "summarize"), ("読み上げ", "read out loud"), ("顔", "faces"), ("隠して", "hide"), ("ぼかして", "blur"), ("メールで送", "and email it"), ("音を消して", "mute"), ("音を消す", "mute"), ("音を消", "mute"), ("字幕", "captions"), ("gifに", "into a gif"), ("白黒", "black and white"), ("して、", " and "), ("してから", " and then "), ("結合", "join"), ("つなげ", "join"), ("一つに", "into one"), ("場所", "location"), ("外して", "remove"), ("解除", "remove"), ("大きく", "bigger"), ("透かし", "watermark"), ("音を付け", "add sound"), ("音をつけ", "add sound"), ("詐欺", "scam"), ("メニュー", "menu")]
    private static let zh: [(String, String)] = [
        ("贴纸", "sticker"), ("卡通", "cartoon"), ("漫画", "cartoon"), ("素描", "sketch"), ("旋转", "rotate"), ("裁剪", "crop"), ("剪短", "trim"), ("放慢", "slow down"), ("慢动作", "slow down"), ("加快", "speed up"), ("加速", "speed up"), ("倒放", "backwards"), ("变成文字", "into text"), ("声音", "sound"), ("只要声音", "only the sound"), ("只保留声音", "only the sound"), ("签名", "sign this"), ("签字", "sign this"), ("读出来", "read out loud"), ("念出来", "read out loud"), ("变成表格", "into a table"), ("做成表格", "into a table"), ("表格", "table"), ("竖屏", "vertical"), ("变亮", "brighter"), ("证件照", "passport photo"), ("二维码", "qr code"), ("联系人", "contact"), ("地址", "address"), ("名字", "name"), ("姓名", "name"), ("车牌", "number plate"), ("转成图片", "into photos"), ("变成图片", "into photos"), ("无声", "without sound"), ("加密", "lock with a password"), ("隐藏", "hide"), ("遮住", "hide"),
        ("照片", "photo"), ("图片", "image"), ("视频", "video"), ("截图", "screenshot"), ("收据", "receipt"), ("小票", "receipt"), ("录音", "recording"), ("语音", "voice memo"), ("背景", "background"), ("位置", "location"), ("密码", "password"), ("转成pdf", "into a pdf"), ("做成pdf", "into a pdf"), ("变成pdf", "into a pdf"),
        ("文章", "article text"), ("文字", "text"), ("网页", "web page"), ("消息", "message"), ("短信", "message"), ("名片", "business card"), ("日历", "calendar"), ("报销", "expenses"), ("变小", "smaller"), ("缩小", "smaller"), ("压缩", "compress"), ("去掉", "remove"), ("删除", "remove"), ("去除", "remove"), ("翻译", "translate"), ("成英文", "to english"), ("成英语", "to english"), ("成中文", "to chinese"),
        ("转成文字", "transcribe"), ("总结", "summarize"), ("摘要", "summarize"), ("朗读", "read out loud"), ("人脸", "faces"), ("打码", "blur faces"), ("发邮件", "and email it"), ("用邮件", "by email"), ("静音", "mute"), ("字幕", "captions"), ("转成gif", "into a gif"), ("黑白", "black and white"), ("然后", " and then "), ("并且", " and "), ("合并", "join"), ("地点", "location"), ("变大", "bigger"), ("放大", "bigger"), ("水印", "watermark"), ("加上声音", "add sound"), ("加声音", "add sound"), ("诈骗", "scam"), ("菜单", "menu")]
}


/// "Only if", "unless" and "on every page" in a described tool (22 Dec). The condition is taken out of the sentence, the rest
/// is planned as before, and the condition goes on the steps its own part of the sentence asked for.
enum RuleReader {
    struct Said { let rest: String; let without: String; let rule: StepRule }

    private static let numbers = ["one": 1.0, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "ten": 10]
    private static let more = #"over|above|bigger than|larger than|more than|longer than|exceeds?|at least"#
    private static let less = #"under|below|smaller than|less than|fewer than|shorter than"#

    /// The first condition Tenzy can judge, or nil. "Check if this is a scam" asks a question; it isn't a condition.
    static func condition(_ clean: String) -> Said? {
        let s = clean
        let lead = #"(?<!check )(?<!see )(?<!tell me )(?<!know )(?<!ask )(?<!out )(?:\bbut )?(?:\bonly )?\b(if|when|whenever|unless) (?:(?:it|they|this|that|there|(?:the|my|a|an|any) \w+)(?:'s| is| are| has| have)? ?)?"#
        let n = #"(\d+(?:\.\d+)?|one|two|three|four|five|six|ten)"#
        let bare = #"(?:is |are |has |have |isn't |is not |not |already )*"#
        func groups(_ p: String) -> (Range<String.Index>, [String])? {
            guard let re = try? NSRegularExpression(pattern: p, options: .caseInsensitive), let m = re.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)), let r = Range(m.range, in: s) else { return nil }
            return (r, (1..<m.numberOfRanges).map { Range(m.range(at: $0), in: s).map { String(s[$0]) } ?? "" })
        }
        func value(_ w: String) -> Double { Double(w) ?? numbers[w.lowercased()] ?? 0 }
        func text(_ v: Double) -> String { String(format: "%g", v) }
        func flip(_ word: String, _ r: Range<String.Index>, _ base: Bool) -> Bool? {
            let no = s[r].range(of: #"\b(?:isn't|is not|not|doesn't|does not|don't|do not)\b"#, options: [.regularExpression, .caseInsensitive]) != nil
            return ((word.lowercased() == "unless") != no) != base ? true : nil
        }
        var hit: (Range<String.Index>, StepRule)?
        if let (r, g) = groups(lead + bare + "(\(more)|\(less)) " + n + #" ?(mb|megabytes?|megs?|kb|kilobytes?|gb)\b"#) {
            let v = value(g[2]) * (g[3].lowercased().hasPrefix("k") ? 0.001 : g[3].lowercased() == "gb" ? 1000 : 1)
            hit = (r, StepRule(test: .overMB, value: text(v), not: flip(g[0], r, isLess(g[1]))))
        } else if let (r, g) = groups(lead + bare + "(\(more)|\(less)) " + n + #" pages?\b"#) {
            hit = (r, StepRule(test: .overPages, value: text(value(g[2])), not: flip(g[0], r, isLess(g[1]))))
        } else if let (r, g) = groups(lead + bare + "(\(more)|\(less)) " + n + #" words?\b"#) {
            hit = (r, StepRule(test: .overWords, value: text(value(g[2])), not: flip(g[0], r, isLess(g[1]))))
        } else if let (r, g) = groups(lead + bare + "(\(more)|\(less)) (?:a |an )?" + n + #"? ?(seconds?|secs?|minutes?|mins?|hours?)\b"#) {
            let k = g[3].hasPrefix("m") ? 60.0 : g[3].hasPrefix("h") ? 3600 : 1
            hit = (r, StepRule(test: .overSeconds, value: text((g[2].isEmpty ? 1 : value(g[2])) * k), not: flip(g[0], r, isLess(g[1]))))
        } else if let (r, g) = groups(lead + bare + #"(tall|portrait|vertical|wide|landscape|horizontal)\b"#) {
            hit = (r, StepRule(test: .tall, not: flip(g[0], r, ["wide", "landscape", "horizontal"].contains(g[1].lowercased()))))
        } else if let (r, g) = groups(lead + #"(?:doesn't |does not |don't |do not )?(?:says?|mentions?|contains?|includes?|has|have|with|got)?(?: ?the)? ?(?:words?|phrase)? ?["\x{201C}\x{2018}']?((?<=["\x{201C}\x{2018}'])[^"\x{201D}\x{2019}']{1,300}|[\p{L}\p{N}]+(?: [\p{L}\p{N}]+)?)["\x{201D}\x{2019}']?(?= ?(?:,|;|$|\band\b|\bthen\b|\bin it\b|\bon it\b|\bsomewhere\b))(?: (?:in|on) it\b)?"#),
                  s[r].range(of: #"\b(?:say|says|mention|mentions|contain|contains|include|includes|word|words|phrase)\b"#, options: [.regularExpression, .caseInsensitive]) != nil {
            let w = g[1].trimmingCharacters(in: .whitespaces)
            guard !w.isEmpty, !["it", "the", "word", "so"].contains(w.lowercased()) else { return nil }
            hit = (r, StepRule(test: .says, value: RuleWords.open(w), not: flip(g[0], r, false)))
        }
        guard let (r, rule) = hit else { return nil }
        // The part of the sentence it belongs to: what follows it when it comes first, otherwise what it was said after.
        let stops = #",|;|\band then\b|\bthen\b|\band\b"#
        let before = s[..<r.lowerBound], after = s[r.upperBound...]
        let from = lastStop(before, stops)
        let mine: Range<String.Index>
        if before[from...].contains(where: \.isLetter) { mine = from..<r.lowerBound }
        // "Shrink it, unless it's small" and "Shrink it, wenn es groß ist, und…": nothing of its own follows, so it's the part before the comma.
        else if after.range(of: #"^[\s,;.]*(?:$|(?:and|und|et|y|e|और)\s)"#, options: [.regularExpression, .caseInsensitive]) != nil,
                let last = before.lastIndex(where: { !$0.isWhitespace && $0 != "," && $0 != ";" }) {
            let clause = before[...last]
            mine = lastStop(clause, stops)..<clause.endIndex
        }
        else {
            let start = after.firstIndex { !$0.isWhitespace && $0 != "," } ?? after.endIndex
            let end = after[start...].range(of: stops, options: [.regularExpression, .caseInsensitive])?.lowerBound ?? after.endIndex
            mine = start..<end
        }
        func join(_ a: Substring, _ b: Substring) -> String {
            (a.trimmingCharacters(in: CharacterSet(charactersIn: " ,;")) + " , " + b.trimmingCharacters(in: CharacterSet(charactersIn: " ,;"))).trimmingCharacters(in: CharacterSet(charactersIn: " ,;"))
        }
        // "If the PDF is over 10 MB, shrink it": what the condition was about is what the job is for.
        var tail = after
        if let t = s[r].range(of: #"\b(?:photo|picture|image|screenshot|video|recording|pdf|text|message|article|receipt)s?\b"#, options: [.regularExpression, .caseInsensitive]), rule.test != .says || t.lowerBound < (s[r].range(of: #"\b(?:say|says|mention|mentions|contain|contains|include|includes)\b"#, options: .regularExpression)?.lowerBound ?? r.upperBound) {
            let noun = String(s[t])
            if (before + " " + after).range(of: "\\b(?:photo|picture|image|screenshot|video|recording|pdf|text|message|article|receipt)s?\\b", options: [.regularExpression, .caseInsensitive]) == nil {
                if let it = after.range(of: #"\b(?:it|them)\b"#, options: .regularExpression) { tail = Substring(after[..<it.lowerBound] + "the " + noun + after[it.upperBound...]) }
                else { tail = Substring(after + " the " + noun) }
            }
        }
        let rest = join(before, tail)
        let without = mine.lowerBound < r.lowerBound ? join(s[..<mine.lowerBound], after) : join(before, s[mine.upperBound...])
        return Said(rest: rest, without: without, rule: rule)
    }
    private static func isLess(_ w: String) -> Bool { w.range(of: "^(?:\(less))$", options: [.regularExpression, .caseInsensitive]) != nil }
    private static func lastStop(_ s: Substring, _ stops: String) -> String.Index {
        var at = s.startIndex, from = s.startIndex
        while let r = s.range(of: stops, options: [.regularExpression, .caseInsensitive], range: from..<s.endIndex) { at = r.upperBound; from = r.upperBound }
        return at
    }

    /// `whole`: the tool for the sentence without its condition; `other`: for the sentence without that part altogether.
    static func put(_ rule: StepRule, on whole: Chain, except other: Chain?, sized: Bool) -> Chain? {
        guard var kind = whole.startsWith else { return nil }
        let keep = Set((other?.steps ?? []).map(\.block))
        var c = whole, did = false
        for i in c.steps.indices {
            let given = kind
            kind = c.steps[i].gives(from: kind) ?? c.steps[i].block.gives
            guard !keep.contains(c.steps[i].block), StepRule.tests(for: given).contains(rule.test) else { continue }
            var t = c
            t.steps[i].only = rule
            // "Shrink it if it's over 2 MB" means down to 2 MB, when no other size was said.
            if rule.test == .overMB, rule.not != true, !sized, [.shrinkImage, .videoShrink, .pdfShrink].contains(t.steps[i].block) { t.steps[i].settings["mb"] = rule.value }
            if t.problem(starting: whole.startsWith ?? given) == nil { c = t; did = true }
        }
        return did ? c : nil
    }

    // MARK: Every page, every line

    static let everyPage = #"\b(?:on|in|of|from|for|to)? ?(?:every|each|all(?: of)?(?: the| its| my)?) (?:single )?pages?\b(?: (?:of|in) (?:the|this|my|a) pdf)?"#
    static let everyLine = #"\b(?:on|in|of|from|for)? ?(?:every|each) (?:single )?(?:line|sentence|item)\b|\bline by line\b"#

    /// Marks a photo's steps to be done on each page of a PDF; nil when some of them can't be.
    static func onPages(_ photo: Chain) -> Chain? {
        var c = photo
        c.steps.removeAll { $0.block == .photoPdf }
        guard !c.steps.isEmpty else { return nil }
        for i in c.steps.indices where c.steps[i].block.takes == .image {
            guard ChainStep.canRepeat(c.steps[i].block) else { return nil }
            c.steps[i].each = true
        }
        return c.steps[0].each == true && c.problem(starting: .pdf) == nil ? c : nil
    }
    static func onLines(_ text: Chain) -> Chain? {
        guard text.startsWith == .text, let i = text.steps.firstIndex(where: { [.translate, .rewrite, .cleanLinks].contains($0.block) }) else { return nil }
        var c = text; c.steps[i].each = true
        return c
    }
}

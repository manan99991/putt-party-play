import Foundation

/// The second reading of a "Describe it" request (22 Dec). The rules in ChainPlanner stop at the first word they know, so
/// "read the text in this screenshot, summarise it and text it to my brother" was built from one word of it. This works out
/// what the person starts from, every job they name, and puts the jobs in an order that works, joining kinds of things
/// with the step that turns one into the other (a photo's words are read before they're translated). Pure, on the phone,
/// for all nine languages. ChainPlanner uses it whenever the first plan misses a job it finds.
enum PlanReader {
    enum Source { case photo, video, audio, pdf, web, text }
    struct Reading { var source: Source; var said: Bool; var jobs: [ChainStep] }

    // MARK: What they start from

    /// Requests that can only be about a picture, whether or not they say so.
    private static let aboutAPicture = #"\b(?:what|which) (?:kind|type|sort|breed|species|plant|flower|bug|bird|tree|mushroom|dog|cat|insect|animal|fish)\b|\b(?:name|identify) (?:this|that)\b|\bis (?:this|that|it) (?:an? )?(?:poison\w*|edible|toxic)\b|\b(?:blur|hide|cover|pixel\w*) (?:the |my |all |every\w* )?.{0,12}\b(?:faces?|plates?)\b|\b\d{3,4} ?(?:x|×|by) ?\d{3,4}\b|\b(?:my|a|the) signature\b(?! .{0,12}contact)|\bbackground (?:gone|removed|off)\b|\b(?:remove|erase) (?:the |its )?background\b|\b(?:strip|remove|delete|take out|take off|without) (?:the |my )?(?:location|gps)\b"#

    static func read(_ clean: String) -> Reading {
        let s = " " + clean.lowercased() + " "
        func like(_ p: String) -> Bool { s.range(of: p, options: .regularExpression) != nil }
        let pdfOut = like(#"\b(?:to|into|as|in|make|makes|get|one|a clean|save) (?:a |an |one |it a )?(?:single )?pdfs?\b(?! (?:to|into|smaller|small))|\bpdf (?:out )?of\b|\bpdf document\b"#)
        let pdfIn = like(#"\bpdfs?\b"#) && (!pdfOut || like(#"\b(?:this|these|the|my|two|from a|of a|split|merge|join|compress|encrypt|lock) pdfs?\b(?! (?:of|from))|\bpdf (?:to|into) "#))
        var source = Source.text, said = true
        let video = like(#"\b(?:videos?|clips?|movies?|footage|film|live photos?)\b"#)
        let audio = like(#"\b(?:recordings?|voice ?mails?|voice (?:memos?|messages?|notes?)|audio (?:file|recording|note)s?|podcasts?|lecture audio|(?:my|this|the) audio|interview)\b|\btranscri|\bspeech to text\b"#) && !like(#"\binto an? audio\b"#)
        let web = like(#"\b(?:web ?pages?|web ?sites?|articles?|blog ?posts?|pages? at)\b"#)
        let photo = like(#"\b(?:photos?|pictures?|images?|screenshots?|selfies?|snaps?|photograph|scans?|scanned|camera|receipts?|posters?|flyers?|whiteboards?|notice ?board|labels?|menus?|hand ?writ\w*|hand ?writing|letters?|leaflets?|drawings?|(?:business|visiting|name|id) cards?|(?:my|this|the) (?:sign|id|card|licen[cs]e|document|contract|lease|form|shelf|recipe)|sign says|licen[cs]es?|shelf|barcode|bar code|heic|jpe?gs?|pngs?|ocr|invite|invitation|newsletter|invoices?|pic|pics|passport|visa)\b"#)
        if pdfIn, !video { source = .pdf }
        else if video { source = .video }
        else if audio { source = .audio }
        else if photo { source = .photo }
        else if web { source = .web }
        else if like(Self.aboutAPicture) { source = .photo }   // "which mushroom is this", "blur the faces", "300 by 300": nobody says "photo"
        else { source = .text; said = like(#"\b(?:text|message|notes?|words|paragraph|essay|emails?|links?|urls?|list|typed|pasted?)\b"#) }
        // A web page's or an article's picture is still a page; a photo OF an article is a photo.
        if source == .photo, web, !like(#"\b(?:photo|picture|image|screenshot|scan)\w*\b"#) { source = .web }

        var jobs: [ChainStep] = []
        func add(_ b: Block, _ set: [String: String] = [:]) { if !jobs.contains(where: { $0.block == b }) { jobs.append(ChainStep(block: b, settings: set)) } }
        let mb = ChainPlanner.size(in: s)
        let small = like(#"\b(?:shrink|smaller|small|compress\w*|reduc\w*|too (?:big|large|heavy)|huge|less than \d|(?:under|below|down to|within) \d+)\b"#)

        // Codes come first: "qr" is never about the photo it's on.
        let qr = like(#"\bqr\b"#), bar = like(#"\bbar ?codes?\b"#)
        let wifi = like(#"\bwi-?fi\b"#)
        let scam = like(#"\b(?:scams?|phish\w*|fraud\w*|dodgy|suspicious|legit|fake|spam|trust(?:ed|worthy)?)\b|\bis (?:this|that|it) .{0,24}\b(?:safe|real|genuine)\b|\breally (?:from|send|sent)\b"#)
        if wifi, qr || like(#"\bcode\b"#) { add(.wifiQr) }
        else if qr || bar {
            if bar || like(#"\b(?:scan|read|check|open|decode|what does)\b"#) || (scam && qr), !like(#"\b(?:make|create|into a|as a|to a|generate|turn|for my|for our|people can)\b"#) { add(.readCode); if scam { add(.scamCheck) }; source = .photo }
            else if like(#"\bmy (?:number|contact|details|name|phone)\b|\b(?:phone number|name and number|contact)\b"#) { add(.contactQr) }
            else { if like(#"\btracking\b|\butm\b"#) { add(.cleanLinks) }; add(.makeQr) }
        }

        switch source {
        case .video:
            let speech = like(#"\btranscri|\b(?:write|type) .{0,12}what .{0,12}sa(?:id|y)|\bwhat(?:'?s| is| was) said\b|\bsummar"#)
            let soundOnly = like(#"\bmp3\b|\b(?:just|only|keep) .{0,14}(?:sound|audio|music)\b|\b(?:extract|get|pull|save|grab|rip) .{0,10}(?:sound|audio|music)\b|\b(?:sound|audio|music) (?:only|from)\b"#)
            let quiet = like(#"\bmute|\bsilent\b|\b(?:no|without|remove|kill|take|strip|drop|lose|delete) .{0,14}(?:sound|audio|noise)\b"#) && !like(#"\bmp3\b|\b(?:just|only)\b"#)
            if speech { add(.videoAudio); add(.speechText) } else if quiet { add(.videoMute) } else if soundOnly { add(.videoAudio) }
            if like(#"\bstill\b|\bframe\b|\bthumbnail\b|\b(?:photo|picture|image)s? (?:out of|from|of) (?:a|my|this|the) (?:video|clip|movie)"#) { add(.videoStill) }
            if like(#"\btrim|\b(?:first|last) (?:\w+ )?(?:seconds?|secs?|minutes?|mins?|part)\b|\bchop\b|\bcut .{0,12}(?:the|to|down)\b|\b(?:shorter)\b"#) { add(.videoTrim, PlanComplete.trim(s)) }
            if like(#"\bgifs?\b"#) { add(.videoGif) }
            if like(#"\bsideways|\bupside ?down|\brotate|\bwrong way (?:up|round)|\bflip\b|\bright way up"#) { add(.videoRotate, ["turn": like(#"upside|flip|wrong way up"#) ? "flip" : like(#"\bleft\b"#) ? "left" : "right"]) }
            if like(#"\bcaptions?|\bsubtitles?"#) { add(.videoCaptions) }
            if like(#"\bslow|\bhalf speed"#) { add(.videoSpeed, ["speed": "slow"]) }
            else if like(#"\bfast(?:er)?\b|\bspeed (?:it |this |the \w+ |my \w+ )?up|\bsped up|\btime ?-?lapse|\bdouble speed|\b[24]x\b"#) { add(.videoSpeed, ["speed": like(#"4x|lapse"#) ? "faster" : "fast"]) }
            if like(#"\breverse|\bbackwards?\b"#) { add(.videoLoop, ["style": "reverse"]) } else if like(#"\bboomerang"#) { add(.videoLoop, ["style": "snap"]) }
            if like(#"\bvertical|\b9:16\b|\btall\b|\bportrait\b"#) { add(.videoVertical) }
            if small || mb != nil { add(.videoShrink, ["mb": ChainPlanner.text(mb ?? (like(#"whats ?app|chat"#) ? 16 : 25))]) }
            return Reading(source: source, said: said, jobs: jobs)

        case .pdf:
            if like(#"\b(?:merge|join|combine)\b|\btogether\b|\binto one\b"#) { add(.pdfPages, ["pages": ""]) }
            else if like(#"\b(?:first|last|some|certain|which|but) (?:the )?(?:first )?pages?\b|\bpages? \d|\bsplit\b|\bfirst page\b"#) { add(.pdfPages, ["pages": like(#"\bfirst page\b"#) ? "1" : pages(s)]) }
            if like(#"\bpassword|\bencrypt|\block\b|\bprotect|\b(?:stop|block|no|prevent) .{0,16}(?:copy|print)\w*|\bconfidential|\bdraft\b"#) {
                var set = ["password": ""]
                if like(#"confidential|draft"#) { set["mark"] = like("draft") ? "DRAFT" : "CONFIDENTIAL" }
                if like(#"copy"#) { set["nocopy"] = "1" }; if like(#"print"#) { set["noprint"] = "1" }
                if !like(#"password|encrypt|\block\b"#) { set["open"] = "0" }
                add(.pdfLock, set)
            }
            if small || mb != nil { add(.pdfShrink, ["mb": ChainPlanner.text(mb ?? 5)]) }
            if like(#"\bpdf (?:in)?to text\b|\b(?:words|text) (?:from|out of|in|of|off)\b|\b(?:copy|extract|get|read) (?:the |all the )?(?:words|text)\b"#) { add(.pdfText) }
        case .photo:
            if like(#"\bbackground\b"#), like(#"\b(?:remov\w*|eras\w*|delet\w*|lose|drop|gone|white|transparent|without|rid of|cut|take|clear|no|clean)\b"#), !like(#"\b(?:man|woman|person|people|guy|stranger)\b"#) || like(#"\bisolate\b"#) { add(.cutout) }
            if like(#"\bcut ?out\b|\bisolate\b|\bout of the background\b"#) { add(.cutout) }
            if like(#"\benhance|\bbright(?:en|er|ens)\b|\bsharp(?:en|er)\b|\bblurry\b|\b(?:really|too|very|came out) dark\b|\bdull\b|\b(?:look|looks|looking) (?:better|nicer|great|good)\b|\bcolou?rs? .{0,10}(?:nicer|better|pop)\b|\b(?:fix|improve|better) .{0,10}(?:colou?rs?|light\w*|quality)\b"#) { add(.enhance) }
            if like(#"\b(?:blur|hide|cover|black out|blank out|redact|censor|pixel\w*|mask)\b.{0,40}\b(?:faces?|plates?|numbers?|address\w*|details?|names?|cards?|account)\b"#) { if like(#"\b(?:emojis?|smile?ys?|smileys?)\b"#) { add(.emojiFaces, ["emoji": ChainText.faceEmojis[0]]) } else { add(.hideSensitive) } }
            if like(#"\b(?:location|gps|geo ?-?tags?|exif|metadata)\b|\bwhere .{0,18}\b(?:taken|took|was|were)\b"#) || like(Self.placeOut), !like(#"\bmap\b"#) { add(.stripLocation) }
            if like(#"\b(?:passport|visa) .{0,10}\b(?:photos?|pictures?|size|image)\b|\b(?:photos?|pictures?|image) for .{0,14}\b(?:passport|visa)\b(?! (?:upload|application|form|site|portal))|\b(?:2 ?x ?2|2 by 2) ?in(?:ch)?"#) { add(.passportPhoto, ["country": "us"]) }
            if like(#"\bwatermark|\bcopyright\b|\b(?:write|put|print) .{2,40}\bacross\b"#) { add(.watermark, ["text": "Sample"]) }
            if like(#"\b\d{3,4} ?(?:x|×|by) ?\d{3,4}\b"#) { add(.resizePhoto) }
            if like(#"\bstickers?\b"#) { add(.sticker) }
            if like(#"\bsketch|\bpencil\b|\bcartoon|\bcomic\b|\bpop art\b|\bblack and white\b"#) { add(.artFilter, ["style": like("cartoon|comic") ? "comic" : like("pop art") ? "pop" : like("black and white") ? "noir" : "sketch"]) }
            if like(#"\bheics?\b|\bjpe?gs?\b|\bpngs?\b"#), !pdfOut { add(.convertImage, ["format": like(#"(?:to|into|as|too|a|want|need|save|get) (?:a )?pngs?\b"#) ? "PNG" : "JPG"]) }
            if like(#"\bsign (?:this|the|my|a|it)\b|\bsignature\b|\bstamp\b"#), !like(#"\bcontact\b"#) { add(.stamp, ["marks": StampPlan.standard.text]) }
            if like(#"\b(?:what|which) (?:kind|type|sort|breed|species|plant|flower|bug|bird|tree|mushroom|dog|cat|car|insect|animal|fish)\b|\b(?:name|identify) (?:this|the|that)\b|\bwhat(?:'?s| is) (?:this|that) (?!.{0,12}\bsay)|\bis (?:this|that|it) (?:an? )?(?:poison\w*|edible|toxic)\b"#) { add(.identify) }
            if like(#"\bdescribe\b|\bwhat(?:'?s| is) in (?:this|the|my)\b|\bexplain .{0,10}(?:picture|photo|image)\b"#) { add(.describe) }
            if like(#"\block\b|\bpassword\b|\bencrypt"#), !wifi { add(.photoPdf); add(.pdfLock, ["password": ""]) }
            if small || mb != nil, !pdfOut {
                add(.shrinkImage, ["mb": ChainPlanner.text(mb ?? 2)])      // was rounded to 10 KB: "275 KB" became 280
            }
        default: break
        }

        // Jobs on what's been bought: a receipt is read, never tidied.
        let receipt = like(#"\breceipts?\b|\b(?:lunch|fuel|petrol|gas|taxi) (?:receipt|bill)s?\b"#)
        if receipt || like(#"\bpurchase\b"#), like(#"\breturn(?:s|ed)? (?:window|deadline|date|by|this|it|period)\b|\b(?:take|bring|send) (?:this|it|them) back\b|\blast day\b|\breturn deadline\b"#) { add(.returnBy, ["days": "30"]) }
        else if receipt, !pdfOut {
            if like(#"\bexpenses\b|\bexpense (?:sheet|log|list|report)|\b(?:spread ?)?sheets?\b|\bexcel\b|\bcsv\b|\blog\b|\bledger\b|\brows\b|\ba row in\b|\btrack\b|\bbook ?keep\w*"#) { add(.expenseRow); add(.addToList, ["list": RunningList.defaultName]) }
            else if like(#"\btotals?\b|\bhow much\b|\bspen[dt]\b|\btax\b|\bamounts?\b|\bitems\b|\bstore\b|\bshop name\b|\bexpense\b"#) { add(.pullReceipt) }
        }
        if like(#"\bcheap(?:er|est)\b|\b(?:best|better) (?:value|deal|buy|price)\b|\bper (?:kilo|kg|100 ?g|unit|litre|ounce)\b|\bcompare .{0,12}prices?\b"#), !like(#"\bflights?\b|\bhotels?\b"#) { add(.priceCompare); if !said || source == .text { source = .photo } }
        if like(#"\b(?:business|visiting|name) cards?\b|\b(?:signature|card) .{0,30}contacts?\b|\bcontact .{0,14}(?:from|out of)\b|\b(?:add|save) the person\b|\bcard to my (?:phone|contacts)\b"#), !qr { add(.businessCard) }
        if like(#"\bcalendars?\b|\bcalendar event\b|\bappointments?\b"#) { add(.calendarEvent); if source == .text, like(#"\binvit\w*"#) { source = .photo } }
        if like(#"\bto ?-?dos?\b|\btasks?\b|\baction items?\b|\bcheck ?lists?\b|\bthings to do\b|\bneed to do\b"#) { add(.actionItems) }
        if !receipt, like(#"\bspread ?sheets?\b|\bcsv\b|\bexcel\b|\bprinted table\b|\btable (?:photo|into|to|from)\b|\bcolumns\b"#) { add(.makeTable) }
        if scam, !qr { add(.scamCheck) }
        if !qr, like(#"\btracking\b.{0,20}(?:link|url|from)|\b(?:link|url).{0,20}tracking\b|\butm\b|\bclean (?:up )?(?:this |the |my |that )?(?:\w+ )?(?:link|url)\b"#) { add(.cleanLinks) }
        if like(#"\b(?:get|pull|find|list|extract|grab|collect) .{0,34}(?:links|urls|phone numbers?|emails?(?: address\w*)?|numbers and)\b"#), !jobs.contains(where: { $0.block == .businessCard || $0.block == .chatLink }) { add(.pullDetails) }
        if like(#"\bwhats ?app\b.{0,40}\b(?:number|contacts|chat)\b|\bmessage (?:this|a) number\b|\bchat with (?:this|a) number\b"#) { add(.chatLink); source = .text; jobs.removeAll { $0.block != .chatLink } }
        if like(#"\b(?:tidy|clean) (?:up |the |this |my )?.{0,16}\b(?:text|notes|list|paste\w*|breaks|spaces)\b|\bduplicate lines\b|\bextra spaces\b|\bline breaks\b|\bblank lines\b"#) { add(.cleanText) }
        let reword = like(#"\bre-?(?:write|word|phrase)|\bpolite|\bprofessional\b|\bfriendl\w*|\bformal\b|\bgrammar\b|\bsimpler?\b words|\bin simple\b"#)
        if like(#"\bsummar\w*|\btl;?dr\b|\bgist\b|\b(?:key|main|bullet) points?\b|\bshort(?:er)? version\b|\bshorten\b|\bsum (?:it |this |them |that )?up\b|\bboil .{0,14}down\b|\b(?:one|two|three|four|five|\d+)[ -](?:sentences?|lines?)\b|\bminutes of\b|\bin brief\b"#), !reword || like("summar") {
            add(.summarize, ["sentences": sentences(s)])
        }
        let to = language(s)
        if to != nil || like(#"\btranslat"#) { add(.translate, ["to": to ?? "en"]) }
        if reword { add(.rewrite, ["style": like(#"polite|formal|professional"#) ? "formal" : like("friendl") ? "friendly" : like(#"\bshort"#) ? "short" : "clear"]) }
        if source != .video, like(#"\baloud\b|\bout loud\b|\bread (?:it|this|them|that|me|my \w+)\b.{0,24}\b(?:to me|back|for me)\b|\bread me\b|\bread .{0,24}to me\b|\blisten to\b(?! (?:my|the|this) (?:voice|recording|audio))|\baudio (?:version|file of)\b|\bto audio\b|\bsays? it\b|\bhear\b|\binto (?:speech|audio|an audio)\b"#), source != .audio || to != nil { add(.readAloud) }
        if source == .audio, jobs.isEmpty || like(#"\btranscri|\bwrite\b|\bspeech to text\b|\bwhat .{0,20}(?:said|say\w*)\b|\bwritten\b"#) , !like(#"\bvoice (?:changer|effect)\b|\bsound(?:s)? like\b|\bmake (?:me|my voice)\b|\b(?:deep|robot|funny|radio|scary|monster|chipmunk)\b"#) { add(.speechText) }
        let onlyWords = jobs.allSatisfy { ![.readText].contains($0.block) }
        if source == .photo, onlyWords, like(#"\bocr\b|\btype out\b|\btyped text\b|\b(?:text|words|wording|writing|serial number|number) .{0,20}(?:from|in|off|on|out of)\b.{0,16}\b(?:photos?|pictures?|images?|screenshots?|sign|label|letter|page|menu|this|the|noticeboard|it)\b|\b(?:copy|get|extract|read|pull|give me|want) .{0,14}(?:text|words|wording)\b|\bwhat (?:does|do) .{0,24}(?:say|says)\b|\bwhat .{0,20} says\b"#) { add(.readText) }
        if pdfOut {
            if source == .photo { add(.photoPdf); if small || mb != nil { add(.pdfShrink, ["mb": ChainPlanner.text(mb ?? 1)]) } }
            else if source != .pdf { add(.textPdf) }
        }
        return Reading(source: source, said: said, jobs: jobs)
    }

    // MARK: Into steps that work

    private static let textJobs: [Block] = [.pullReceipt, .expenseRow, .addToList, .returnBy, .priceCompare, .businessCard, .calendarEvent, .makeTable, .cleanLinks, .cleanText, .pullDetails,
                                            .scamCheck, .chatLink, .wifiQr, .contactQr, .summarize, .translate, .rewrite, .actionItems, .makeQr, .textPdf, .readAloud]
    /// "Take where and when out of my photo": the place and the time, said without the word location.
    static let placeOut = #"\b(?:take|remove|strip|delete|wipe|clear|hide|erase|scrub|get rid of|lose)\b.{0,14}\b(?:where|when|the place|place and (?:time|date)|date and place|time and place|coordinates)\b(?!.{0,24}\b(?:calendar|event|reminder)\b)"#
    private static let photoJobs: [Block] = [.cutout, .enhance, .hideSensitive, .emojiFaces, .artFilter, .stamp, .watermark, .stripLocation, .passportPhoto, .resizePhoto, .convertImage, .shrinkImage, .sticker]
    private static let videoJobs: [Block] = [.videoTrim, .videoRotate, .videoSpeed, .videoVertical, .videoMute, .videoCaptions, .videoLoop, .videoGif, .videoStill, .videoShrink]

    /// The steps for a reading, or nil when they can't be put together.
    static func steps(_ r: Reading) -> [ChainStep]? {
        guard !r.jobs.isEmpty else { return nil }
        func pick(_ order: [Block]) -> [ChainStep] { order.compactMap { b in r.jobs.first { $0.block == b } } }
        let words = pick(textJobs), has = { (b: Block) in r.jobs.contains { $0.block == b } }
        var out: [ChainStep] = []
        switch r.source {
        case .video:
            if has(.speechText) || !words.isEmpty { out = [ChainStep(block: .videoAudio), ChainStep(block: .speechText)] + words }
            else if has(.videoAudio) { out = pick([.videoTrim]) + [ChainStep(block: .videoAudio)] }
            else {
                out = pick(videoJobs)
                // A GIF, a loop or a still is the end of the video's own steps.
                if let k = out.firstIndex(where: { [.videoLoop, .videoGif, .videoStill].contains($0.block) }) { out = Array(out.prefix(k + 1)) }
            }
        case .audio:
            if words.isEmpty && !has(.speechText) { return nil }
            out = [ChainStep(block: .speechText)] + words
        case .pdf:
            if !words.isEmpty || has(.pdfText) { out = pick([.pdfPages]) + [ChainStep(block: .pdfText)] + words } else { out = pick([.pdfPages, .pdfShrink, .pdfLock]) }
        case .web: out = [ChainStep(block: .pageText)] + words
        case .photo:
            if has(.readCode) { out = pick([.readCode, .scamCheck]) }
            else if has(.identify), words.isEmpty { out = pick([.identify]) }
            else if has(.describe), words.isEmpty { out = pick([.describe]) }
            else if !words.isEmpty || has(.readText) {
                // The words are wanted, so changes to the picture itself only matter when it's kept: they come first.
                out = pick([.hideSensitive]) + [ChainStep(block: .readText)] + words
            } else { out = pick(photoJobs) + pick([.photoPdf, .pdfShrink, .pdfLock]) }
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
        func like(_ p: String) -> Bool { s.range(of: p, options: .regularExpression) != nil }
        if like(#"\b(?:and|then|or|to|can|i|just|will|please|to be|and then) e?-?mails? (?:it|them|me|this|that|to|my|the|a|him|her|everyone|when)?\b|\be-?mail (?:it|them|me|to|a copy|everyone|him|her|my)\b|\b(?:by|via|on|over|through|in an?|as an?|to my) e-?mail\b|\binto an? .{0,16}e-?mail\b|\band e-?mail\b|\b(?:send|sends|sent) .{0,40}\be-?mail\b"#),
           !like(#"\bemail address(?:es)?\b"#) || like(#"\bsend\b|\bemail it\b"#) { return ChainFinish(kind: .mail, to: "") }
        if like(#"\b(?:by|via|as a) (?:text|sms|message)\b|\b(?:and|then) text (?:it|them|to)?\b|\btext (?:it|them|this) to\b|\b(?:send|share|sends) .{0,26}(?:on|over|via|by|through|to|in) .{0,10}(?:whats ?app|imessage|messenger|telegram|text)\b|\bsend a (?:text|message)\b"#) { return ChainFinish(kind: .message, to: "") }
        return nil
    }

    // MARK: Settings in the words

    private static func pages(_ s: String) -> String {
        guard let r = s.range(of: #"\bpages? (\d+)(?: ?(?:-|to|until|and) ?(\d+))?"#, options: .regularExpression) else { return "" }
        let n = s[r].split { !$0.isNumber }.map(String.init)
        return n.count == 2 ? "\(n[0])-\(n[1])" : n.first ?? ""
    }
    private static func sentences(_ s: String) -> String {
        let names = ["one": "1", "two": "2", "three": "3", "four": "4", "five": "5"]
        guard let r = s.range(of: #"\b(one|two|three|four|five|\d+)[ -](?:sentence|line)"#, options: .regularExpression) else { return "3" }
        let w = String(s[r].split(whereSeparator: { " -".contains($0) }).first ?? "3")
        return names[w] ?? w
    }
    /// The language they want it in: the last one after in / into / to, never the one it's coming from.
    static func language(_ s: String) -> String? {
        var best: (String.Index, String)?
        for l in ChainText.languages {
            var from = s.startIndex
            while let r = s.range(of: "\\b(?:into|to|in) (?:the )?\(l.name.lowercased())\\b", options: .regularExpression, range: from..<s.endIndex) {
                if best == nil || r.lowerBound > best!.0 { best = (r.lowerBound, l.code) }
                from = r.upperBound
            }
        }
        // "a menu in japanese" says what it is, not what it should become, when nothing else asks for a translation.
        guard let hit = best else { return nil }
        let lead = s[..<hit.0]
        if lead.range(of: #"\b(?:menu|page|webpage|website|letter|article|text|message|book|sign)$"#, options: .regularExpression) != nil, s.range(of: "translat", options: .regularExpression) == nil { return nil }
        return hit.1
    }

    // MARK: Things Tenzy's steps don't do

    /// A request about something else altogether (a taxi, the lights, the news). Whole subjects, so a new way of asking for
    /// one is caught too. Only used when no job above was found with something to do it on.
    static func outside(_ clean: String) -> Bool {
        let s = " " + clean.lowercased() + " "
        let p = #"\b(?:book|order|buy|reserve|rent|hire) (?:me |us )?(?:a |an |some |my |the )|\b(?:pay|transfer|invest|deposit|withdraw|donate) |\b(?:taxi|uber|flights?|hotels?|train tickets?|restaurants?|pizza|groceries|parcel|package|delivery|weather|forecast|news|traffic|directions|lottery|bitcoin|stocks?|shares)\b|\b(?:turn|switch) (?:on|off) |\b(?:play|sing) (?:some |a |me |my |the )?(?:music|song|playlist|game|radio)|\b(?:call|phone|ring|facetime) (?:my|the|a|him|her|them|\w+ now)\b|\bwrite (?:me |us )?(?:a|an) (?:novel|story|poem|song|book|essay|speech|cv|resume)|\bset (?:an |my |the )?(?:alarm|thermostat)|\bwho (?:is|won|was)\b|\b(?:3d|three d) (?:model|print)|\bunlock my (?:car|door)"#
        return s.range(of: p, options: .regularExpression) != nil
    }

    // MARK: Other languages

    /// The words that carry a request, in the app's other eight languages, as the English the rules read. Only used when the
    /// request is in that language, so "die", "note" or "per" in an English sentence are left alone.
    static func english(_ ask: String) -> String {
        let t = " " + ask.lowercased().replacingOccurrences(of: "’", with: "'") + " "
        // Scripts written without spaces, and Hindi, are recognised by their letters.
        let han = t.unicodeScalars.contains { (0x4E00...0x9FFF).contains(Int($0.value)) }, kana = t.unicodeScalars.contains { (0x3040...0x30FF).contains(Int($0.value)) }
        let deva = t.unicodeScalars.contains { (0x0900...0x097F).contains(Int($0.value)) }
        if kana || han || deva {
            let code = deva ? "hi" : kana ? "ja" : "zh", table = (deva ? hi : kana ? ja : zh).sorted(by: { $0.0.count > $1.0.count })
            func swap(_ s: String) -> String { table.reduce(s) { $0.replacingOccurrences(of: $1.0, with: " \($1.1) ") } }
            let out = swap(RuleWords.english(t, code, words: swap))
            return out.split(separator: " ").joined(separator: " ")
        }
        let words = Set(t.split { !$0.isLetter && $0 != "'" }.map(String.init))
        guard let best = latin.max(by: { words.intersection($0.marks).count < words.intersection($1.marks).count }), words.intersection(best.marks).count >= 1 else { return ask }
        let plain: Set<String> = ["the", "my", "this", "and", "it", "to", "a", "of", "for", "with", "please", "make", "from"]
        guard words.intersection(plain).subtracting(best.marks).count < max(2, words.intersection(best.marks).count + 1) else { return ask }
        let table = best.words.sorted(by: { $0.0.count > $1.0.count })
        func swap(_ s: String) -> String { table.reduce(s) { $0.replacingOccurrences(of: "(?<![\\p{L}'])" + "(?:" + $1.0 + ")(?![\\p{L}])", with: $1.1, options: .regularExpression) } }
        return swap(RuleWords.english(t, best.lang, words: swap)).split(separator: " ").joined(separator: " ")
    }

    private struct Tongue { let lang: String; let marks: Set<String>; let words: [(String, String)] }
    private static let latin: [Tongue] = [
        Tongue(lang: "es", marks: ["cuando", "cada", "pesa", "más", "menos", "si", "salvo", "página", "línea", "el", "la", "los", "las", "mis", "mi", "esta", "este", "estas", "una", "un", "haz", "pon", "quita", "quiero", "por", "hacer", "convierte", "traduce", "resume", "envía", "envíalo", "y", "más"],
               words: [("fotos?", "photo"), ("im[aá]genes|imagen", "image"), ("v[ií]deos?", "video"), ("capturas? de pantalla|captura", "screenshot"), ("recibos?|tickets?", "receipt"), ("grabaci[oó]n(?:es)?", "recording"),
                       ("nota de voz|mensaje de voz|notas de voz", "voice memo"), ("fondo", "background"), ("ubicaci[oó]n", "location"), ("contraseña", "password"), ("men[uú]", "menu"), ("p[aá]gina web", "web page"), ("art[ií]culo", "article"),
                       ("texto", "text"), ("mensaje", "message"), ("tarjeta de visita", "business card"), ("cartel", "poster"), ("calendario", "calendar"), ("gastos", "expenses"), ("hoja de c[aá]lculo", "spreadsheet"), ("tareas", "tasks"),
                       ("m[aá]s pequeñ[oa]s?|red[uú]c\\w+|compr[ií]m\\w+|ach[ií]ca\\w*", "smaller"), ("qu[ií]ta\\w*|elim[ií]na\\w*|b[oó]rra\\w*", "remove"), ("trad[uú]c\\w+", "translate"), ("transcr[ií]\\w+", "transcribe"), ("res[uú]m\\w+", "summarize"),
                       ("conv[ie]+rt\\w+|transforma\\w*|pasa\\w*", "turn"), ("env[ií]\\w+|manda\\w*", "send it"), ("por correo(?: electr[oó]nico)?|por e-?mail", "by email"), ("al ingl[eé]s|en ingl[eé]s", "to english"), ("al español", "to spanish"), ("al franc[eé]s", "to french"),
                       ("en voz alta", "out loud"), ("caras?|rostros?", "faces"), ("difum[ií]na\\w*|oc[uú]lta\\w*|t[aá]pa\\w*", "blur"), ("sin sonido|silencia\\w*|quita\\w* el (?:sonido|audio)", "mute"), ("subt[ií]tulos", "captions"), ("en pdf|a pdf", "into a pdf"), ("en gif", "into a gif"), ("tres frases", "three sentences"), ("estafa", "scam"), ("firma\\w*", "sign this")]),
        Tongue(lang: "fr", marks: ["quand", "lorsque", "chaque", "plus", "moins", "si", "elle", "sauf", "ligne", "le", "la", "les", "mes", "mon", "ma", "ce", "cette", "ces", "une", "un", "du", "des", "sur", "en", "réduis", "supprime", "traduis", "transcris", "mets", "et", "l'arrière", "veux"],
               words: [("photos?", "photo"), ("images?", "image"), ("vid[eé]os?", "video"), ("captures? d'[eé]cran", "screenshot"), ("tickets?(?: de caisse)?|re[cç]us?", "receipt"), ("enregistrements?", "recording"), ("message vocal|messages vocaux|note vocale|m[eé]mo vocal", "voice memo"),
                       ("(?:l')?arri[eè]re-plan|(?:le )?fond", "background"), ("localisation|position", "location"), ("mot de passe", "password"), ("page web", "web page"), ("(?:l')?article", "article"), ("texte", "text"), ("carte de visite", "business card"), ("affiche", "poster"), ("calendrier|agenda", "calendar"),
                       ("d[eé]penses", "expenses"), ("tableur|feuille de calcul", "spreadsheet"), ("t[aâ]ches", "tasks"), ("r[eé]duis?\\w*|r[eé]duire|compresse\\w*|plus petite?s?", "smaller"), ("supprime\\w*|enl[eè]ve\\w*|retire\\w*|efface\\w*", "remove"), ("tradui\\w+", "translate"), ("transcri\\w+", "transcribe"),
                       ("r[eé]sume\\w*", "summarize"), ("transforme\\w*|convertis\\w*|convertir", "turn"), ("envoie\\w*|envoyer", "send it"), ("par (?:e-?mail|courriel|mail)", "by email"), ("en anglais", "to english"), ("en français", "to french"), ("en espagnol", "to spanish"),
                       ("[aà] voix haute", "out loud"), ("visages?", "faces"), ("floute\\w*|cache\\w*|masque\\w*", "blur"), ("sans (?:le )?son|(?:coupe|enl[eè]ve|supprime|retire)r? le son", "mute"), ("sous-titres", "captions"), ("en pdf", "into a pdf"), ("en gif", "into a gif"), ("trois phrases", "three sentences"), ("arnaque", "scam"), ("signe\\w*", "sign this"), ("document", "letter")]),
        Tongue(lang: "de", marks: ["wenn", "falls", "jeder", "jede", "es", "sie", "mehr", "ist", "zeile", "seite", "das", "der", "die", "den", "dem", "diese", "diesen", "dieses", "dieser", "mein", "meine", "ein", "eine", "mach", "und", "aus", "ins", "zusammen", "umwandeln", "verkleinern", "übersetze", "bitte", "per", "transkribiere", "entfernen"],
               words: [("fotos?|bild(?:er)?", "photo"), ("videos?", "video"), ("bildschirmfotos?", "screenshot"), ("belege?|quittung(?:en)?|kassenbons?", "receipt"), ("aufnahmen?", "recording"), ("sprachnachricht(?:en)?|sprachnotiz(?:en)?|sprachmemo", "voice memo"), ("hintergrund", "background"),
                       ("standort", "location"), ("passwort", "password"), ("webseite", "web page"), ("artikel", "article"), ("text", "text"), ("nachricht", "message"), ("visitenkarte", "business card"), ("plakat", "poster"), ("kalender", "calendar"), ("ausgaben", "expenses"), ("tabelle", "spreadsheet"), ("aufgaben", "tasks"),
                       ("verkleiner\\w*|kleiner|komprimier\\w*", "smaller"), ("entfern\\w*|l[oö]sch\\w*|weg", "remove"), ("[uü]bersetz\\w*", "translate"), ("transkribier\\w*|abtippen|tippe .{0,12}ab", "transcribe"), ("fasse|zusammenfass\\w*|zusammen", "summarize"), ("umwandeln|verwandel\\w*|wandle", "turn"),
                       ("senden|schick\\w*|sende", "send it"), ("per e-?mail", "by email"), ("ins englische|auf englisch", "to english"), ("ins deutsche", "to german"), ("ins spanische", "to spanish"), ("laut vor\\w*|vorlesen", "out loud"), ("gesichter|gesicht", "faces"), ("verpixel\\w*|verdeck\\w*|unkenntlich", "blur"),
                       ("stumm\\w*|ohne ton|entfern\\w* den ton", "mute"), ("untertitel", "captions"), ("in (?:ein )?pdf|als pdf", "into a pdf"), ("in (?:ein )?gif|als gif", "into a gif"), ("drei s[aä]tze\\w*", "three sentences"), ("betrug", "scam"), ("unterschreib\\w*", "sign this")]),
        Tongue(lang: "it", marks: ["quando", "ogni", "se", "più", "meno", "supera", "pagina", "riga", "il", "lo", "la", "questa", "questo", "queste", "questi", "mia", "mio", "dalla", "dal", "una", "un", "togli", "traduci", "riassumi", "trascrivi", "comprimi", "rimpicciolisci", "e", "metti"],
               words: [("foto", "photo"), ("immagin[ei]", "image"), ("video", "video"), ("scontrin[oi]|ricevut[ae]", "receipt"), ("registrazion[ei]", "recording"), ("nota vocale|messaggio vocale|note vocali", "voice memo"), ("sfondo", "background"), ("posizione", "location"), ("password", "password"),
                       ("pagina web", "web page"), ("articolo", "article"), ("testo", "text"), ("messaggio", "message"), ("biglietto da visita", "business card"), ("locandina|manifesto", "poster"), ("calendario", "calendar"), ("spese", "expenses"), ("foglio di calcolo", "spreadsheet"), ("attivit[aà]", "tasks"),
                       ("rimpicciolisc\\w*|comprim\\w*|riduci\\w*|pi[uù] piccol[oaie]", "smaller"), ("togli\\w*|rimuov\\w*|elimina\\w*|cancella\\w*", "remove"), ("traduc\\w*|traduci", "translate"), ("trascriv\\w*", "transcribe"), ("riassum\\w*", "summarize"), ("trasforma\\w*|converti\\w*", "turn"),
                       ("invia\\w*|manda\\w*", "send it"), ("per e-?mail|via e-?mail", "by email"), ("in inglese", "to english"), ("in italiano", "to italian"), ("ad alta voce", "out loud"), ("volt[oi]|facc[ei]a?", "faces"), ("sfoca\\w*|nascondi\\w*", "blur"), ("senza audio|muto|togli\\w* (?:l'audio|il suono)", "mute"), ("sottotitoli", "captions"), ("in pdf", "into a pdf"), ("in gif", "into a gif"), ("tre frasi", "three sentences"), ("truffa", "scam")]),
        Tongue(lang: "pt", marks: ["quando", "cada", "se", "mais", "menos", "maior", "página", "linha", "o", "os", "as", "esta", "este", "desta", "deste", "nesta", "neste", "meu", "minha", "uma", "um", "coloque", "remova", "traduza", "transcreva", "transforme", "diminua", "e", "para", "áudio"],
               words: [("fotos?", "photo"), ("imagem|imagens", "image"), ("v[ií]deos?", "video"), ("captura de tela", "screenshot"), ("recibos?|notas? fisca(?:l|is)", "receipt"), ("grava[cç][aã]o|grava[cç][oõ]es|[aá]udio", "recording"), ("mensagem de voz|nota de voz", "voice memo"), ("fundo", "background"),
                       ("localiza[cç][aã]o", "location"), ("senha", "password"), ("p[aá]gina da web|site", "web page"), ("artigo", "article"), ("texto", "text"), ("mensagem", "message"), ("cart[aã]o de visita", "business card"), ("cartaz", "poster"), ("calend[aá]rio|agenda", "calendar"), ("despesas", "expenses"), ("planilha", "spreadsheet"), ("tarefas", "tasks"),
                       ("diminu\\w*|reduz\\w*|comprim\\w*|menor", "smaller"), ("remov\\w*|tir[ea]\\w*|apag\\w*", "remove"), ("traduz\\w*", "translate"), ("transcrev\\w*", "transcribe"), ("resum\\w*", "summarize"), ("transform\\w*|convert\\w*", "turn"), ("envi\\w*|mand\\w*", "send it"), ("por e-?mail", "by email"),
                       ("para (?:o )?ingl[eê]s|em ingl[eê]s", "to english"), ("para (?:o )?portugu[eê]s", "to portuguese"), ("em voz alta", "out loud"), ("rostos?", "faces"), ("desfo[cq]\\w*|escond\\w*", "blur"), ("sem som|mudo|(?:tir[ea]|remov[ae])\\w* o (?:som|[aá]udio)", "mute"), ("legendas", "captions"), ("em pdf", "into a pdf"), ("em gif", "into a gif"), ("tr[eê]s frases", "three sentences"), ("golpe", "scam")]),
    ]
    private static let hi: [(String, String)] = [
        ("फोटो से पीडीएफ", "photo into a pdf"), ("फ़ोटो", "photo"), ("फोटो", "photo"), ("तस्वीर", "picture"), ("वीडियो", "video"), ("स्क्रीनशॉट", "screenshot"), ("रसीद", "receipt"), ("रिकॉर्डिंग", "recording"), ("वॉइस मैसेज", "voice memo"), ("बैकग्राउंड", "background"), ("लोकेशन", "location"),
        ("पासवर्ड", "password"), ("पीडीएफ", "pdf"), ("में बदलो", "into a"), ("टेक्स्ट", "text"), ("लेख", "article"), ("संदेश", "message"), ("कैलेंडर", "calendar"), ("खर्च", "expenses"), ("छोटा", "smaller"), ("छोटी", "smaller"), ("हटाओ", "remove"), ("हटाएँ", "remove"), ("हटा दो", "remove"), ("अनुवाद", "translate this text"),
        ("अंग्रेज़ी में", "to english"), ("अंग्रेजी में", "to english"), ("हिंदी में", "to hindi"), ("सारांश", "summarize"), ("लिखो", "write out"), ("ज़ोर से पढ़ो", "read out loud"), ("चेहरे", "faces"), ("छिपाओ", "hide"), ("ईमेल करो", "and email it"), ("आवाज़ हटाओ", "mute"), ("धोखा", "scam"), ("कार्यों", "tasks")]
    private static let ja: [(String, String)] = [
        ("写真", "photo"), ("画像", "image"), ("動画", "video"), ("ビデオ", "video"), ("スクリーンショット", "screenshot"), ("レシート", "receipt"), ("領収書", "receipt"), ("録音", "recording"), ("ボイスメモ", "voice memo"), ("背景", "background"), ("位置情報", "location"), ("パスワード", "password"), ("をpdfに", "into a pdf"), ("pdfにして", "into a pdf"),
        ("文章", "text"), ("テキスト", "text"), ("記事", "article"), ("メッセージ", "message"), ("名刺", "business card"), ("カレンダー", "calendar"), ("経費", "expenses"), ("小さく", "smaller"), ("圧縮", "compress"), ("消して", "remove"), ("削除", "remove"), ("取って", "remove"), ("翻訳", "translate"), ("英語に", "to english"), ("日本語に", "to japanese"),
        ("文字起こし", "transcribe"), ("要約", "summarize"), ("まとめて", "summarize"), ("読み上げ", "read out loud"), ("顔", "faces"), ("隠して", "hide"), ("ぼかして", "blur"), ("メールで送", "and email it"), ("音を消", "mute"), ("字幕", "captions"), ("gifに", "into a gif"), ("詐欺", "scam"), ("メニュー", "menu")]
    private static let zh: [(String, String)] = [
        ("照片", "photo"), ("图片", "image"), ("视频", "video"), ("截图", "screenshot"), ("收据", "receipt"), ("小票", "receipt"), ("录音", "recording"), ("语音", "voice memo"), ("背景", "background"), ("位置", "location"), ("密码", "password"), ("转成pdf", "into a pdf"), ("做成pdf", "into a pdf"), ("变成pdf", "into a pdf"),
        ("文章", "article text"), ("文字", "text"), ("网页", "web page"), ("消息", "message"), ("短信", "message"), ("名片", "business card"), ("日历", "calendar"), ("报销", "expenses"), ("变小", "smaller"), ("缩小", "smaller"), ("压缩", "compress"), ("去掉", "remove"), ("删除", "remove"), ("去除", "remove"), ("翻译", "translate"), ("成英文", "to english"), ("成英语", "to english"), ("成中文", "to chinese"),
        ("转成文字", "transcribe"), ("总结", "summarize"), ("摘要", "summarize"), ("朗读", "read out loud"), ("人脸", "faces"), ("打码", "blur faces"), ("发邮件", "and email it"), ("用邮件", "by email"), ("静音", "mute"), ("字幕", "captions"), ("转成gif", "into a gif"), ("诈骗", "scam"), ("菜单", "menu")]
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

import Foundation

/// "Describe it", the bar a plan has to clear before it's shown. The same rules as Android's PlanProof.kt (24 Dec): change them together. A plan
/// stands only when what it starts from is what was named, and every step has words in the sentence that ask for it. Otherwise nothing is built and
/// that is said: "can't" is better than the wrong tool. Pure, tested.
enum PlanProof {
    private static let PHOTO = #"(?:photos?|pictures?|images?|pics?|selfies?|screenshots?|snaps?|scans?|heic|jpe?gs?|pngs?|receipts?|posters?|flyers?|whiteboards?|labels?|signs?|menus?)"#
    private static let VIDEO = #"(?:videos?|clips?|movies?|films?|footage)"#
    private static let AUDIO = #"(?:recordings?|voice ?mails?|voice (?:memos?|messages?|notes?)|audio(?: files?)?|podcasts?|songs?|lectures?)"#
    private static let PDF = #"pdfs?"#
    private static let ZIP = #"zips?(?: files?)?"#

    /// What the sentence gives, not what it wants to get: "turn this pdf into photos" gives a PDF. "zip" stands for what no step opens.
    static func given(_ s0: String) -> String? {
        var s = " \(s0.lowercased()) "
        let any = "(?:\(PHOTO)|\(VIDEO)|\(AUDIO)|\(PDF)|\(ZIP))"
        // A film of the screen is a video. "Sign this pdf", "my receipt pdf", "the photos in this pdf" are about the PDF, "sign" and "label" being orders.
        s = Rx.of(#"\bscreen ?recordings?\b"#).replace(s, "video")
        s = Rx.of(#"\b(?:sign|label|scan|snap|picture|film)\b(?= (?:this|my|the|these|it|a|an|all|every)\b)|\b(?:receipts?|menus?|posters?|flyers?|scans?|scanned|labels?|signs?|lectures?|photo|picture|image|recordings?|songs?)(?= pdfs?\b)"#).replace(s, " ")
        s = Rx.of(#"\b(?:\#(PHOTO)|\#(AUDIO))(?: \w+)? (?:from|in|inside|out of|version of) (?=(?:this|my|the|these) (?:\w+ )?\#(PDF)\b)"#).replace(s, " ")
        s = Rx.of(#"\b(?:in)?to (?:(?:a|an|one|my|single|separate|the) )?(?:\w+ )?\#(any)\b|\bas (?:(?:a|an|one|single|separate) )?(?:\w+ )?\#(any)\b"#).replace(s, " ")
        s = Rx.of(#"\b(?:make|create|build|get|give|want|need|save|send|add)(?: me)? (?:a|an|one|some) (?:\w+ )?\#(any)\b"#).replace(s, " ")
        s = Rx.of(#"\b(?:and|then) (?:zip|pdf) (?:it|them)\b|\bin (?:a|one) (?:\#(PDF)|\#(ZIP)|\#(VIDEO))\b|\bon (?:my|the|a) \#(VIDEO) call\b"#).replace(s, " ")
        // The sound of a video, a live photo and "make it a pdf" are about the video, the clip in it, and the photo.
        s = Rx.of(#"\blive photos?\b"#).replace(Rx.of(#"\b(?:it|them) (?:in)?(?:to )?(?:a |an |one )?\#(PDF)\b|\bas (?:\w+ )?\#(PDF)\b|\b\#(PDF) (?:of|from|with|con|avec|mit|com) (?:my|the|a|an|these|this|\w+)\b"#).replace(s, " "), " video ")
        if (Rx.of(#"\b\#(VIDEO)\b"#).hit(s)) { s = Rx.of(#"\b(?:audio|lectures?|recordings?|podcasts?|pictures?|photos?|images?|stills?|songs?)\b"#).replace(s, " ") }
        return [("photo", PHOTO), ("video", VIDEO), ("audio", AUDIO), ("pdf", PDF), ("zip", ZIP)].compactMap { k, p in Rx.of("\\b" + p + "\\b").find(s).map { (k, $0.range.lowerBound) } }.min { $0.1 < $1.1 }?.0
    }

    private static let SMALL = #"\b(?:shrink\w*|small\w*|compress\w*|reduc\w*|less space|light(?:er)?|too (?:big|large|heavy)|under|below|max\w*|fits? (?:in|on|under|into|for)|(?:to|file|smaller|less) size|size limit|e-?mail\w*|whats ?app|send\w*|\d+ ?(?:mb|kb|megabytes?|kilobytes?))\b"#
    private static let WORDS = #"\b(?:text|words?|wording|writing|read\w*|copy|type\w*|says?|said|written|writ\w*|ocr|extract\w*|transcri\w*|notes?|list\w*|translat\w*|summar\w*|gist|points?|tasks?|to-?do\w*|contacts?|calendar|events?|appointments?|expenses?|excel|spread ?sheets?|sheets?|csv|tables?|scam\w*|phishing|legit\w*|safe|fake|links?|e-?mails?|phones?|numbers?|address\w*|details?|prices?|deal|cheap\w*|totals?|return\w*|qr|codes?|wi-?fi|aloud|out loud|listen|hear|speech|audio|rewrit\w*|formal|reply|menus?|letters?|receipts?|signs?|labels?|remind\w*|bills?|paid|spen[dt]\w*|cost\w*|save|log|track\w*|keep|pull|what|who)\b"#
    /// The words that ask for each step. A step that only fetches the words for the next one is asked for by that one.
    private static let asks: [Block: String] = [
        Block.shrinkImage: SMALL, Block.pdfShrink: SMALL, Block.videoShrink: SMALL,
        Block.readText: WORDS, Block.pdfText: WORDS, Block.speechText: #"\b(?:text|words?|wording|writ\w*|typed?|typing|said|says?|say|transcri\w*|notes?|read\w*|minutes|captions?|subtitles?|what|who|spell\w*|dictat\w*|(?:in)?to (?:a |an )?(?:\w+ )?(?:letter|document|essay|e-?mail))\b"#, Block.pageText: WORDS,
        Block.photoPdf: #"\bpdfs?\b"#, Block.textPdf: #"\bpdfs?\b"#,
        Block.stripLocation: #"\b(?:locations?|gps|metadata|exif|geo ?-?tags?|where|private\w*|privacy|safe\w*|post\w*|share|sharing|online|instagram|facebook|social|gifs?)\b"#,
        Block.hideSensitive: #"\b(?:hid\w*|blur\w*|cover\w*|black(?:ed)? out|blank out|redact\w*|censor\w*|pixel\w*|mask\w*|obscur\w*|private|anonym\w*|personal|sensitive|identity|safe\w*|remov\w*|protect\w*|paint out)\b"#,
        Block.emojiFaces: #"\b(?:emojis?|smile?ys?|faces?)\b"#,
        Block.convertImage: #"\b(?:convert\w*|jpe?gs?|pngs?|webp|heic|format|windows|pc|open)\b"#,
        Block.watermark: #"\b(?:watermark\w*|copyright|name|across|stamp\w*|saying|write|sold|draft|sample|paid|verification|words|text|initials|handle|both sides|two sides)\b"#,
        Block.stamp: #"\b(?:sign\w*|stamp\w*|initial\w*)\b"#,
        Block.resizePhoto: #"\b(?:pixels?|px|resiz\w*|square|crop\w*|dimensions?|size|\d{2,4} ?(?:x|×|by) ?\d{2,4}|sell\w*|product|portal|upload|form|passport|visa|wide|tall|smaller|bigger|instagram)\b"#,
        Block.enhance: #"\b(?:enhanc\w*|bright\w*|sharp\w*|clear\w*|better|improv\w*|dull|dark|flat|quality|fix\w*|light|crisp\w*|blurry|vivid|colou?rs?|sell\w*|professional|pro|cool|amazing|stunning|nice\w*|good|great|old|faded|restore|beautiful\w*|touch ?-?up)\b"#,
        Block.cutout: #"\b(?:cut\w*|background|isolat\w*|transparent|stickers?|sell\w*|product)\b"#,
        Block.sticker: #"\bstickers?\b"#, Block.passportPhoto: #"\b(?:passport|visa|id|licen[cs]e|headshot)\b"#,
        Block.meme: #"\b(?:memes?|captions?|funny|top|bottom|text)\b"#, Block.emojiMosaic: #"\bemojis?\b"#,
        Block.artFilter: #"\b(?:sketch\w*|comic\w*|cartoon\w*|paint\w*|draw\w*|pencil|pop ?art|black[- ]?and[- ]?white|gr[ae]y ?scale|mono\w*|noir|art\w*|anime|water ?colou?r|b&w|bw|filter|vintage|retro|old|old-fashioned|aged)\b"#,
        Block.describe: #"\b(?:describ\w*|explain\w*|what|tell me|who|see|shows?)\b"#, Block.identify: #"\b(?:identif\w*|what|which|name|kind|type|breed|species|tell me|recogni[sz]e|plant|poison\w*|edible|safe)\b"#,
        Block.readCode: #"\b(?:qr|bar ?codes?|codes?)\b"#, Block.makeQr: #"\b(?:qr|codes?)\b"#, Block.wifiQr: #"\b(?:wi-?fi|network|router|guests?)\b"#, Block.contactQr: #"\b(?:qr|codes?|contact|card)\b"#,
        Block.videoStill: #"\b(?:stills?|frames?|thumbnails?|photos?|pictures?|images?|screenshot|cover)\b"#,
        Block.videoMute: #"\b(?:mut\w*|silen\w*|sound|audio|noise|quiet|music|voice)\b"#, Block.videoAudio: #"\b(?:sound|audio|music|mp3|m4a|song|voice|speech|said|says?|text|words|transcri\w*|summar\w*|notes?|listen|ringtone|translat\w*|minutes|captions?|what|write|written)\b"#,
        Block.videoTrim: #"\b(?:trim\w*|cut\w*|short\w*|first|last|start|end|seconds?|secs?|minutes?|mins?|chop\w*|clip\w*|stor(?:y|ies)|reels?|status|length|keep)\b"#,
        Block.videoGif: #"\bgifs?\b"#, Block.videoLoop: #"\b(?:boomerang|loop\w*|revers\w*|backwards?|rewind|back and forth|forwards? and back)\b"#,
        Block.videoRotate: #"\b(?:rotat\w*|turn\w*|sideways|upside|flip\w*|right way|wrong way|straight\w*|tilt\w*)\b"#,
        Block.videoVertical: #"\b(?:vertical\w*|portrait|tall|9:16|stor(?:y|ies)|reels?|tiktok|shorts?|status|phone|upright|crop\w*)\b"#,
        Block.videoCaptions: #"\b(?:caption\w*|sub-?titles?|subbed|words|text|what .{0,20}sa(?:id|y\w*))\b"#,
        Block.videoSpeed: #"\b(?:slow\w*|speed\w*|sped|fast\w*|quick\w*|time ?-?lapse|half|double|[24]x)\b"#,
        Block.videoCelebrate: #"\b(?:celebrat\w*|birthday|christmas|new year|diwali|eid|holi|wedding|anniversary|easter|halloween|valentine\w*|snow|fireworks|confetti|greeting|hanukkah|thanksgiving|party|decorat\w*|congrat\w*|graduat\w*|festival|merry|happy)\b"#,
        Block.postTo: #"\b(?:post\w*|upload\w*|publish\w*|share\w*|tiktok|reels?|instagram|insta|youtube|shorts|facebook|snapchat|twitter|status|stor(?:y|ies)|social|ready)\b"#,
        Block.voiceChange: #"\b(?:voice|sound\w*|chipmunk|robot|deep\w*|giant|squeaky|funny|scary|monster|alien|radio|high|low)\b"#,
        Block.pdfLock: #"\b(?:lock\w*|passwords?|protect\w*|encrypt\w*|secur\w*|private|copy\w*|print\w*|confidential|draft|only|nobody)\b"#,
        Block.pdfPages: #"\b(?:pages?|join\w*|merg\w*|combin\w*|together|into one|one pdf|single|put|add\w*|stitch\w*|attach\w*)\b"#,
        Block.translate: #"\b(?:translat\w*|english|spanish|french|german|italian|portuguese|hindi|japanese|chinese|arabic|russian|korean|dutch|polish|turkish|greek|ukrainian|indonesian|vietnamese|thai|swedish|language|foreign|understand)\b"#,
        Block.summarize: #"\b(?:summar\w*|short\w*|gist|points?|tl;?dr|brief\w*|sum|boil|sentences?|minutes|main|quick\w*|long|explain\w*|condens\w*)\b"#,
        Block.rewrite: #"\b(?:rewrit\w*|re-?word\w*|rephras\w*|formal\w*|polite\w*|friendl\w*|professional\w*|short\w*|clear\w*|better|nice\w*|improv\w*|spelling|grammar|typos?|fix\w*|tone|sound\w*|reply|answer|kind\w*|warm\w*|firm\w*|casual)\b"#,
        Block.cleanText: #"\b(?:tid\w*|clean\w*|spac\w*|blank|lines?|duplicat\w*|repeat\w*|dedupe|neat\w*|format\w*|mess\w*)\b"#,
        Block.cleanLinks: #"\b(?:links?|url|track\w*)\b"#,
        Block.readAloud: #"\b(?:aloud|out loud|loud|listen\w*|hear\w*|read|audio|speech|speak\w*|say\w*|voice|mp3|podcast|spoken|audio ?books?|recording)\b"#,
        Block.scamCheck: #"\b(?:scam\w*|phish\w*|legit\w*|safe|fake|fraud\w*|suspicious|real|trust\w*|genuine|spam|really|believe|check)\b"#,
        Block.calendarEvent: #"\b(?:calendar|events?|appointments?|dates?|schedule|flyer|invit\w*|remind\w*|concert)\b"#,
        Block.businessCard: #"\b(?:contacts?|cards?|vcard|phone ?book|address book|signature)\b"#, Block.actionItems: #"\b(?:tasks?|to-?dos?|to do|action\w*|who|jobs|check ?lists?|homework|need to do)\b"#,
        Block.pullDetails: #"\b(?:links?|e-?mails?|phones?|numbers?|address\w*|contact|details?|websites?)\b"#, Block.makeTable: #"\b(?:tables?|spread ?sheets?|excel|csv|sheets?|columns?|rows?|google sheets)\b"#,
        Block.expenseRow: #"\b(?:expens\w*|receipts?|spread ?sheets?|excel|sheets?|csv|log|track\w*|ledger|rows?|book ?keep\w*|spen[dt]\w*|budget)\b"#, Block.addToList: #"\b(?:expens\w*|list\w*|add\w*|log|track\w*|sheets?|spread ?sheets?|excel|csv|running|month\w*|ledger|rows?|book ?keep\w*|keep|save|receipts?)\b"#,
        Block.pullReceipt: #"\b(?:receipts?|totals?|items?|bought|bill|invoice|spen[dt]\w*|paid)\b"#, Block.returnBy: #"\b(?:return\w*|refund|take (?:it )?back|send (?:it )?back)\b"#,
        Block.priceCompare: #"\b(?:compar\w*|prices?|deals?|value|cheap\w*|unit|worth)\b(?! .{0,8}print)"#, Block.chatLink: #"\b(?:whats ?app|chat|number)\b"#]

    /// Words that can only mean one job. Said, and no such step in the plan: that part is named.
    private static let only: [(String, Set<Block>)] = [
        (#"\btranslat\w*"#, [Block.translate]), (#"\bsummar\w*"#, [Block.summarize]), (#"\bpasswords?\b|\bencrypt\w*"#, [Block.pdfLock, Block.wifiQr]),
        (#"\bwatermark\w*"#, [Block.watermark]), (#"\bstickers?\b"#, [Block.sticker]), (#"\bgifs?\b"#, [Block.videoGif, Block.videoLoop, Block.stripLocation]), (#"\b(?:captions?|subtitles?)\b"#, [Block.videoCaptions, Block.meme]),
        (#"\b(?:sharp|sharper|sharpen|crisper|brighter|brighten|less blurry)\b"#, [Block.enhance]), (#"\b(?:louder|quieter|bigger|larger|longer|darker|older|younger|thinner|heavier|taller|wider|cheaper)\b(?! than)"#, [Block.priceCompare, Block.videoVertical]), (#"\bsame size\b"#, [Block.resizePhoto]),
        (#"\bmut(?:e|ed|ing)\b"#, [Block.videoMute]), (#"\bqr\b"#, [Block.readCode, Block.makeQr, Block.wifiQr, Block.contactQr]), (#"\b(?:out loud|aloud)\b"#, [Block.readAloud]),
        (#"\b(?:blur|hide|redact|censor|pixelate)\b"#, [Block.hideSensitive, Block.emojiFaces, Block.stripLocation]), (#"\b(?:rotate|flip)\b"#, [Block.videoRotate]), (#"\b(?:compress|shrink)\b"#, [Block.shrinkImage, Block.pdfShrink, Block.videoShrink, Block.resizePhoto, Block.postTo]),
        (#"\b(?:gps|location)\b"#, [Block.stripLocation, Block.videoShrink, Block.shrinkImage]), (#"\bblack[- ]?and[- ]?white\b"#, [Block.artFilter]), (#"\bscam\b"#, [Block.scamCheck]), (#"\bcalendar\b"#, [Block.calendarEvent, Block.returnBy, Block.actionItems, Block.readText])]
    private static let texts: Set<Block> = [Block.readText, Block.pdfText, Block.speechText, Block.pageText, Block.describe, Block.readCode]
    private static let small: Set<Block> = [Block.shrinkImage, Block.pdfShrink, Block.videoShrink, Block.resizePhoto, Block.postTo, Block.videoTrim, Block.summarize]
    /// What an order's first word can lead to. A verb that isn't here says nothing either way.
    private static let verbList: [(String, Set<Block>)] = [
        ("shrink compress reduce minimize squash downsize lighten", small), ("resize scale", small), ("mute silence", [Block.videoMute]), ("hide blur cover redact censor pixelate mask black obscure anonymize", [Block.hideSensitive, Block.emojiFaces, Block.stripLocation]),
        ("translate", [Block.translate]), ("summarize summarise condense sum", [Block.summarize]), ("shorten", [Block.summarize, Block.rewrite, Block.videoTrim]), ("rewrite reword rephrase polish proofread", [Block.rewrite]), ("reply respond answer", [Block.rewrite]),
        ("transcribe", texts), ("read", texts.union([Block.readAloud])), ("write type", texts.union([Block.watermark, Block.meme, Block.videoCaptions, Block.rewrite])), ("copy", texts.union([Block.cleanText, Block.stripLocation])), ("listen hear speak", [Block.readAloud]),
        ("lock protect encrypt secure", [Block.pdfLock]), ("sign initial", [Block.stamp]), ("stamp mark label", [Block.stamp, Block.watermark, Block.pdfLock]), ("watermark", [Block.watermark]), ("rotate flip", [Block.videoRotate]),
        ("crop", [Block.resizePhoto, Block.videoVertical, Block.cutout, Block.passportPhoto]), ("trim chop", [Block.videoTrim]), ("cut", [Block.videoTrim, Block.cutout, Block.sticker]), ("isolate", [Block.cutout]), ("enhance sharpen brighten improve restore", [Block.enhance, Block.rewrite]),
        ("fix", [Block.enhance, Block.rewrite, Block.videoRotate, Block.cleanText]), ("clean tidy", [Block.cleanText, Block.cleanLinks, Block.enhance, Block.cutout]), ("slow speed", [Block.videoSpeed]), ("caption subtitle", [Block.videoCaptions, Block.meme]), ("reverse loop", [Block.videoLoop]),
        ("describe explain", [Block.describe, Block.identify, Block.summarize, Block.scamCheck]), ("identify recognize recognise", [Block.identify]), ("scan", texts.union([Block.photoPdf])), ("check", [Block.scamCheck, Block.priceCompare]), ("compare", [Block.priceCompare]),
        ("join merge combine", [Block.pdfPages, Block.photoPdf, Block.stripLocation, Block.watermark]), ("split", [Block.pdfPages]), ("extract grab pull rip", texts.union([Block.videoAudio, Block.videoStill, Block.pullDetails, Block.makeTable, Block.pdfPages, Block.pullReceipt, Block.businessCard])),
        ("list find", texts.union([Block.pullDetails, Block.actionItems, Block.pullReceipt, Block.identify])), ("log track record file", [Block.expenseRow, Block.addToList, Block.cleanLinks]), ("decorate celebrate", [Block.videoCelebrate]),
        ("draw sketch paint", [Block.artFilter]), ("convert", [Block.convertImage, Block.photoPdf, Block.textPdf, Block.videoGif, Block.videoAudio, Block.videoLoop, Block.makeTable, Block.pdfText, Block.readText, Block.speechText, Block.readAloud, Block.artFilter]),
        ("delete erase", [Block.stripLocation, Block.cutout, Block.videoMute, Block.cleanText, Block.cleanLinks, Block.hideSensitive]),
        ("play", [Block.videoSpeed, Block.videoLoop, Block.readAloud]), ("sort order arrange group organize organise rename count measure calculate add_up fill print call book buy pay open_app animate colorize dance sing repair", [])
]
    private static let verbs: [String: Set<Block>] = { var m: [String: Set<Block>] = [:]; for (w, b) in verbList { for x in w.split(separator: " ") { m[String(x)] = b } }; return m }()

    /// The steps an order's first word can lead to; nil for a word the list hasn't got.
    static func does(_ verb: String) -> Set<Block>? { verbs[verb] }
    /// An order for how things come, or a way out ("newest first", "except the last"): no step does it.
    static func extra(_ s: String) -> Bool { Rx.of(#"\b(?:first|last|order|except|apart from|other than|all but|if|unless|when)\b"#).hit(s) }
    /// The order this part of a sentence gives is one that no step of `c` carries out.
    static func undone(_ part: String, _ c: Chain) -> Bool {
        guard let v = Rx.of(#"^(?:please |can you |could you |would you |i (?:want|need|would like|'d like) (?:you )?(?:to )?|help me |let me |just |also |then |now |to |and )*(\w+)(?= (?:my|the|this|these|that|those|a|an|it|them|all|every|each|our|his|her|their|some|out|up|down|one|\w+s)\b)"#).find(part.trimmingCharacters(in: .whitespaces))?[1], let can = verbs[v] else { return false }
        return !c.steps.contains { can.contains($0.block) }
    }
    /// Steps in `c` that no word of the sentence asks for.
    static func unasked(_ s: String, _ c: Chain) -> [Block] {
        let t = Rx.of(#"\bvoice (?:notes?|messages?|memos?)\b"#).replace(" " + s.lowercased() + " ", " recording ")
        return c.steps.map(\.block).filter { b in asks[b].map { !Rx.of($0).hit(t) } ?? false }
    }
    /// Whether `s` has any of the words that ask for `b`.
    static func supports(_ b: Block, _ s: String) -> Bool { asks[b].map { Rx.of($0).hit(" " + s.lowercased() + " ") } ?? true }
    static func covers(_ part: String, _ c: Chain) -> Bool { c.steps.contains { st in asks[st.block].map { Rx.of($0).hit(" " + part.lowercased() + " ") } ?? false } }

    /// It starts from something else than what was named.
    static func otherThing(_ s: String, _ c: Chain) -> Bool {
        let start = c.startsWith ?? .image
        switch given(s) {
        case "pdf"?: return start != .pdf
        case "video"?: return start != .video
        case "audio"?: return start != .audio
        case "zip"?: return true
        case "photo"?: return start == .pdf || start == .video || start == .audio
        default: return false
        }
    }
    static let fetching: Set<Block> = [.readText, .pdfText, .speechText, .pageText, .videoAudio, .photoPdf]
    /// The plan with only the steps that were asked for; nil when that leaves nothing, or it starts from something else: then it was only the nearest tool.
    static func settle(_ s: String, _ c: Chain) -> Chain? {
        if otherThing(s, c) { return nil }
        // A collage or a GIF of photos carries its own clean-up step: the setting is what was asked for.
        if c.collage == true || c.gif == true || c.versus == true || c.flipbook == true { return c }
        let no = Set(unasked(s, c))
        let steps = c.steps.enumerated().filter { i, st in !no.contains(st.block) || fetching.contains(st.block) && c.steps.dropFirst(i + 1).contains { !no.contains($0.block) } }.map(\.element)
        if steps.isEmpty, !c.steps.isEmpty { return nil }
        var kept = c; kept.steps = steps
        if steps.count != c.steps.count, !kept.works || kept.startsWith != c.startsWith { return nil }
        return kept.combine != true && kept.steps.contains { $0.block == .pdfPages && ($0.settings["pages"] ?? "").trimmingCharacters(in: .whitespaces).isEmpty } ? nil : kept
    }
    /// "In one sentence" is one sentence.
    static func counted(_ s: String, _ c: Chain) -> Chain {
        let words = ["one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"]
        guard let m = Rx.of(#"\b(\d{1,2}|"# + words.joined(separator: "|") + #"|a single) (?:\w+ )?(?:sentences?|lines?|points?|bullets?)\b"#).find(" " + s.lowercased() + " ") else { return c }
        let n = Int(m[1]) ?? words.firstIndex(of: m[1]).map { $0 + 1 } ?? 1
        return c.with(.summarize, ["sentences": String(n)])
    }
    /// "Blur the faces" covers the faces and leaves the writing; "the account numbers" leaves the rest of the page to read.
    static func covering(_ s: String, _ c: Chain) -> Chain {
        guard let i = c.steps.firstIndex(where: { $0.block == .hideSensitive }), c.steps[i].settings["what"] == nil else { return c }
        let t = " " + s.lowercased() + " "; func said(_ p: String) -> Bool { Rx.of("\\b(?:" + p + ")\\b").hit(t) }
        let writing = said("plates?|names?|address\\w*|text|words?|writing|details?|personal|private|sensitive|everything|identity|info\\w*|anonym\\w*|safe\\w*|confidential")
        let numbers = said("(?:account|card|phone|id|bank|serial|reference|social security)? ?numbers?") && !said("number plates?")
        let what = writing ? "all" : numbers || c.steps.dropFirst(i + 1).contains { $0.block == .readText } ? "numbers" : said("faces?|people|kids?|eyes") ? "faces" : nil
        return what.map { c.with(.hideSensitive, ["what": $0]) } ?? c
    }

    /// A word that can only mean one job, and that job isn't in the plan.
    static func missed(_ s: String, _ c: Chain) -> Bool { let t = " " + s.lowercased() + " ", has = Set(c.steps.map(\.block)); return only.contains { $0.1.isDisjoint(with: has) && Rx.of($0.0).hit(t) } }
    private static let TONGUES = #"(?:english|spanish|french|german|italian|portuguese|hindi|japanese|chinese|arabic|russian|korean|dutch|polish|turkish|greek|ukrainian|indonesian|vietnamese|thai|swedish)"#
    /// Conditions and extras a step can't carry, in the person's words: "in spanish", "except the total", "how to water it".
    static func extras(_ s: String, _ c: Chain) -> [String] {
        let t = " " + s.lowercased() + " ", has = Set(c.steps.map(\.block)); var out: [String] = []
        if !has.contains(.translate), let m = Rx.of(#"\b(?:in|into|to)(?: an?)? \#(TONGUES)\b"#).find(t), m.value.trimmingCharacters(in: .whitespaces).hasPrefix("into") || !Rx.of(#"\b(?:it'?s|is|are|was|written|letter|text|menu|sign) $"#).hit(String(t[..<m.range.lowerBound])) { out.append(m.value) }
        // The order they should come in: they are taken as they were picked.
        if let m = Rx.of(#"\b(?:newest|oldest|latest|earliest|largest|smallest|biggest|longest|shortest)(?: ones?)? (?:first|last)\b|\bin (?:alphabetical|date|reverse|chronological) order\b|\b(?:sorted|ordered|grouped) by \w+"#).find(t) { out.append(m.value) }
        if let m = Rx.of(#"\b(?:except|apart from|other than|all but|everything but)\b(?: \w+){1,5}"#).find(t) { out.append(m.value) }
        if let m = Rx.of(#"\bhow (?:to|much|many|long|often|do i|can i)\b(?: \w+){1,6}"#).find(t), has.isDisjoint(with: [.pullReceipt, .priceCompare]) { out.append(m.value) }
        // The loop step makes a short GIF: the whole film backwards is something else.
        if has.contains(.videoLoop), Rx.of(#"\b(?:backwards?|revers\w*|rewind)\b"#).hit(t), !Rx.of(#"\b(?:gif|boomerang|loop\w*)\b"#).hit(t) { return ["the whole video backwards (you get a short GIF of the start)"] }
        for (p, b) in only where b.isDisjoint(with: has) {
            if let m = Rx.of("(?:\\w+ ){0,3}(?:" + p + ")(?: \\w+){0,2}").find(t), !out.contains(where: { m.value.contains($0.trimmingCharacters(in: .whitespaces)) || $0.contains(m.value.trimmingCharacters(in: .whitespaces)) }) { out.append(m.value) }
        }
        return out.map { "\u{201C}" + $0.trimmingCharacters(in: .whitespaces) + "\u{201D}" }
    }
    static var patterns: [String] { Array(asks.values) + only.map(\.0) }
}

extension Chain {
    /// The steps fit together, from what they start with.
    var works: Bool { steps.isEmpty ? false : problem(starting: startsWith ?? .image) == nil }
    /// The same tool with these settings on every step of that kind.
    func with(_ b: Block, _ set: [String: String]) -> Chain { var c = self; for i in c.steps.indices where c.steps[i].block == b { c.steps[i].settings.merge(set) { $1 } }; return c }
}

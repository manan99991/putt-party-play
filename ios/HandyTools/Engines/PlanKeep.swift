import Foundation

/// "Describe it", the last word on a plan, whoever made it: the rules, the phone's own model or Apple's cloud (24 Dec). It starts with the thing that was
/// named, nothing that was refused is in it, every size, length, speed and language that was said is in it or is named as missing, a part a step can do
/// is a step, and nobody's email opens unless they asked. What can be put right is put right; what can't is said. Pure, tested.
enum PlanKeep {
    static func clean(_ ask: String) -> String { " " + PlannerWords.tidy(PlanReader.english(digits(ask))).replacingOccurrences(of: "’", with: "'").trimmingCharacters(in: .whitespacesAndNewlines) + " " }

    // MARK: numbers said as words

    private static let numbers: [String: Double] = ["one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "seven": 7, "eight": 8, "nine": 9, "ten": 10, "twelve": 12, "fifteen": 15, "twenty": 20, "thirty": 30, "forty": 40, "forty-five": 45, "forty five": 45, "fifty": 50, "sixty": 60, "ninety": 90, "a hundred": 100, "one hundred": 100]
    /// "La dernière minute", "les 30 dernières secondes", "最後の1分", "最后30秒": which end and how long, before anything else reads the sentence.
    /// (24 Dec: "the last minute" said in another language kept the first one.)
    static func ends(_ ask: String) -> String {
        let first = #"primer[oa]?s?|primeir[oa]s?|premi[eè]re?s?|erste[nrs]?|prim[oaie]|पहल[ाीे]|最初の?|第|前|开头的?|開頭的?"#
        let last = #"[uú]ltim[oaie]s?|derni[eè]re?s?|letzte[nrs]?|आख़?िरी|आखि?री|अंतिम|最後の?|最后的?|最後的?"#
        let sec = #"segundos?|secondes?|sekunden?|second[oi]|सेकंड|सेकेंड|秒钟?|秒間?"#, min = #"minutos?|minutes?|minuten?|minut[oi]|मिनट|分钟|分鐘|分間?"#
        let count = ["un": 1, "una": 1, "une": 1, "eine": 1, "एक": 1, "一": 1, "dos": 2, "deux": 2, "zwei": 2, "due": 2, "dois": 2, "दो": 2, "两": 2, "二": 2]
        func say(_ m: Rx.Hit, _ e: String, _ n: String, _ u: String) -> String {
            let k = Int(n) ?? count[n.lowercased()] ?? (n.isEmpty ? 1 : 0); guard k > 0 else { return m.value }
            return " \(Rx.of("(?i)^(?:" + last + ")$").hit(e) ? "last" : "first") \(Rx.of("(?i)^(?:" + min + ")$").hit(u) ? k * 60 : k) seconds "
        }
        let N = #"(\d+|un[ae]?|eine|dos|deux|zwei|due|dois|एक|दो|一|两|二)"#
        // The number in front ("les 30 dernières secondes"), then the end in front.
        let a = Rx.of("(?i)(?<![\\p{L}\\d])" + N + " (" + first + "|" + last + ") (" + sec + "|" + min + ")(?![\\p{L}\\p{M}])").replace(ask) { say($0, $0[2], $0[1], $0[3]) }
        let b = Rx.of("(?i)(?<![\\p{Latin}\\p{Devanagari}\\d])(" + first + "|" + last + ") ?(?:" + N + " ?)?(" + sec + "|" + min + ")(?![\\p{Latin}\\p{Devanagari}\\p{M}])").replace(a) { say($0, $0[1], $0[2], $0[3]) }
        return b
    }

    /// "Ten seconds", "half a minute", "a minute and a half": the same as in figures.
    static func digits(_ ask: String) -> String {
        let n = "(" + numbers.keys.sorted { $0.count > $1.count }.joined(separator: "|") + ")"
        var s = Rx.of(#"(?i)\bhalf a minute\b"#).replace(ends(ask), "30 seconds")
        s = Rx.of(#"(?i)\b(?:a|one) minute and a half\b|\b(?:one|1) and a half minutes\b"#).replace(s, "90 seconds")
        s = Rx.of(#"(?i)\b(first|last) minute and a half\b"#).replace(s, "$1 90 seconds")
        s = Rx.of(#"(?i)\b(\d+|one|two|three|four|five) and a half minutes\b"#).replace(s) { m in (Double(m[1]) ?? numbers[m[1].lowercased()]).map { "\(Int($0 * 60 + 30)) seconds" } ?? m.value }
        s = Rx.of(#"(?i)\b(\d+|one|two|three|four|five) minutes?,? (?:and )?(\d+) seconds?\b"#).replace(s) { m in (Double(m[1]) ?? numbers[m[1].lowercased()]).map { "\(Int($0) * 60 + (Int(m[2]) ?? 0)) seconds" } ?? m.value }
        if Rx.of(#"(?i)\b(?:trim|cut|keep|first|last|shorten)\b"#).hit(s) { s = Rx.of(#"(?i)\b(first|last|to|only) (\d{1,2}):([0-5]\d)\b(?! ?[ap]m)"#).replace(s) { m in "\(m[1]) \((Int(m[2]) ?? 0) * 60 + (Int(m[3]) ?? 0)) seconds" } }
        s = Rx.of(#"(?i)\b(first|last) (minute|second)\b(?!s)"#).replace(s, "$1 1 $2")
        s = Rx.of(#"(?i)(?<!\p{L})(primer|[uú]ltimo|premi[eè]re|derni[eè]re|ersten?|letzten?|primo|primeiro|पहला|पहले|आख़िरी|आखिरी) (minuto|minute|मिनट)(?!\p{L})"#).replace(s, "$1 1 $2")
        s = Rx.of(#"(?i)\b(?:a|one) and a half (megabytes?|megs?|mb)\b"#).replace(s, "1.5 $1")
        return Rx.of(#"(?i)(?<=\b(?:first|last|to|under|below|than|only|just|for|by|within|over|exactly|about|the|in|into|at) )\#(n)[ -](seconds?|secs?|minutes?|mins?|mb|megabytes?|megs?|kb|kilobytes?|percent|sentences?|bullet ?points?|bullets?)\b"#).replace(s) { m in
            numbers[m[1].lowercased()].map { "\(ChainPlanner.text($0)) \(m[2])" } ?? m.value
        }
    }

    // MARK: what it starts with

    private static let typed: Set<Block> = [.makeQr, .wifiQr, .contactQr, .chatLink, .pageText, .cleanLinks]
    private static let fetch: Set<Block> = [.readText, .pdfText, .speechText]
    static func named(_ s: String) -> ChainKind? {
        switch PlanProof.given(s) { case "photo"?: return .image; case "video"?: return .video; case "audio"?: return .audio; case "pdf"?: return .pdf; default: return nil }
    }
    /// It starts from something else than what was named.
    static func wrongStart(_ s: String, _ c: Chain) -> Bool {
        guard let k = named(s), let start = c.startsWith else { return PlanProof.otherThing(s, c) }
        if start == .text, k == .image, c.steps.first.map({ typed.contains($0.block) }) == true { return false }
        return !k.feeds(start)
    }
    /// The same jobs for the thing that was named: a PDF is read before it's translated, a video is shrunk by the video's own step.
    static func starting(_ s: String, _ c: Chain) -> Chain {
        guard wrongStart(s, c), let k = named(s), !c.steps.contains(where: { $0.only != nil || $0.each == true }), let first = c.steps.first?.block, !typed.contains(first) else { return c }
        let read: [ChainStep] = (k == .image ? [.readText] : k == .pdf ? [.pdfText] : k == .audio ? [.speechText] : [.videoAudio, .speechText]).map { ChainStep(block: $0) }
        var rest = c.steps, reads = false
        while let b = rest.first?.block, fetch.contains(b) || b == .videoAudio && rest.dropFirst().first?.block == .speechText { rest.removeFirst(); reads = true }
        let words = reads || rest.first?.block.takes == .text
        if !words {
            rest = rest.compactMap { st in
                var n = st
                switch (st.block, k) {
                case (.shrinkImage, .pdf), (.videoShrink, .pdf): n.block = .pdfShrink
                case (.shrinkImage, .video), (.pdfShrink, .video): n.block = .videoShrink
                case (.pdfShrink, .image), (.videoShrink, .image): n.block = .shrinkImage
                case (.photoPdf, .pdf): return nil                    // it is one already
                default: break
                }
                return n
            }
            // A PDF of a recording is a PDF of what is said in it.
            if rest.first?.block == .photoPdf, k == .audio || k == .video { rest[0].block = .textPdf; rest = read + rest }
        } else { rest = read + rest }
        var n = c; n.steps = rest
        return n.works && !wrongStart(s, n) ? n : c
    }

    // MARK: what was refused

    struct Refused { var blocks: Set<Block> = []; var odd: [String] = []; var send = false; var rest: String }
    private static let END = #"(?!and\b|then\b|but\b|so\b|just\b|only\b|also\b|please\b)"#
    private static let never = Rx.of(#"\b(?:but |and |so |please )?(?:don'?t|do not|never|no need to|not to) (?:bother (?:with )?)?(?!(?:let|allow|want|know|have|like|care|understand|think|mind|see|remember|ask|need|worry|forget|use)\b)((?:\#(END)[\w'/%-]+ ?){1,8})"#)
    private static let letting = Rx.of(#"\b(?:don'?t|do not) (?:let|allow) (?!(?:\#(END)[\w'-]+ ){0,5}(?:cop|print|open|see|read|edit|chang|shar|access|get in|look|steal|use|know|forward|download))(?:\#(END)[\w'-]+ ?){2,8}"#)
    private static let without = Rx.of(#"\b(?:without|instead of|rather than|(?:but |and )?not) (?!(?:asking|needing|using|opening|typing|entering|knowing|coming|going|working|playing|loading|moving|having|being|getting|paying|signing up|needed|required|allowed)\b)((?:\w+ly )?\w{3,}(?:ing|ed)\b(?: \#(END)[\w'/%-]+){0,5})"#)
    private static let kept = Rx.of(#"(?:\b(?:but|and|while|still|,) ?|, ?)(?:please |to |still )?(?:keep|keeping|leave|leaving) (?!(?:only|just|it|them|pages?|the (?:first|last))\b)((?:\#(END)[\w'-]+ ?){1,5})"#)
    /// What spoils each thing a person may want left as it is.
    private static let spoils: [(String, Set<Block>)] = [
        (#"\b(?:sound|audio|music|voices?)\b"#, [.videoMute]), (#"\b(?:location|place|gps|metadata|where)\b"#, [.stripLocation]), (#"\bbackground\b"#, [.cutout, .sticker]),
        (#"\bcolou?rs?\b"#, [.artFilter]), (#"\bfaces?\b"#, [.emojiFaces]), (#"\b(?:size|dimensions|resolution|shape|proportions)\b"#, [.resizePhoto, .videoVertical, .shrinkImage, .videoShrink, .pdfShrink]),
        (#"\b(?:pages|all of it|whole)\b"#, [.pdfPages, .videoTrim]), (#"\b(?:length)\b"#, [.videoTrim]), (#"\b(?:format)\b"#, [.convertImage]), (#"\b(?:language|english|spanish|french|german|italian)\b"#, [.translate]),
        (#"\b(?:quality|blurr\w*|pixelated|grainy|fuzzy|worse|ugly|bad|anything else|originals?|as (?:it|they) (?:is|are)|names?|numbers?|text|words|writing|date|links?|password)\b"#, [])]
    private static let sending = Rx.of(#"^(?:e-?mail|send|post|share|text|message|upload)\w*\b"#)
    private static func spoilers(_ x: String) -> Set<Block>? { let hit = spoils.filter { Rx.of($0.0).hit(x) }; return hit.isEmpty ? nil : hit.reduce(into: Set<Block>()) { $0.formUnion($1.1) } }
    /// "Shrinking", "cropped", "hiding" → the word a rule knows.
    private static func root(_ w: String) -> [String] {
        for e in ["ing", "ed"] where w.hasSuffix(e) && w.count > e.count + 2 {
            let r = String(w.dropLast(e.count)); var out = [r, r + "e"]; if let l = r.last, r.dropLast().last == l { out.append(String(r.dropLast())) }; return out
        }
        return [w]
    }
    private static let hides: Set<Block> = [.hideSensitive, .emojiFaces]

    static func refused(_ s: String, thing: String = "") -> Refused {
        var out = Refused(rest: s), found: [(String, Bool, String)] = []
        for (rx, keep) in [(never, false), (without, false), (kept, true)] {
            out.rest = rx.replace(out.rest) { m in found.append((m[1].trimmingCharacters(in: CharacterSet(charactersIn: " ,.;")), keep, m.value)); return " " }
        }
        // "Don't let the ending go weird": about how it turns out, not about who may copy, print or open it.
        out.rest = letting.replace(out.rest) { m in out.odd.append(m.value.trimmingCharacters(in: CharacterSet(charactersIn: " ,.;"))); return " " }
        guard !found.isEmpty else { return out }
        for (x, keep, whole) in found where !x.isEmpty {
            let words = x.split(separator: " ").map(String.init), verb = words.first { !$0.hasSuffix("ly") } ?? words[0]
            if keep { if let b = spoilers(x) { out.blocks.formUnion(b) }; continue }      // "keep the first page" is an order: the rules have it
            if sending.hit(x) { out.send = true; continue }
            let roots = root(verb)
            if roots.contains(where: { ["touch", "change", "lose", "ruin", "affect", "alter", "remove", "delete", "take", "drop", "strip", "get", "erase", "cut", "los"].contains($0) }), let b = spoilers(x) { out.blocks.formUnion(b); continue }
            if roots.contains(where: { ["hide", "blur", "cover", "censor", "pixelate"].contains($0) }) { out.blocks.formUnion(hides); continue }
            // "Without ruining it": every step makes a good copy, and the original is left alone.
            if roots.contains(where: { ["ruin", "damage", "harm", "hurt", "spoil", "mess"].contains($0) }) { continue }
            if roots.contains(where: { ["make", "mak"].contains($0) }), spoilers(x) != nil { continue }
            // A verb no step carries out ("don't print it") is kept to as it is.
            if let b = roots.compactMap({ PlanProof.does($0) }).first { out.blocks.formUnion(b); continue }
            // Only what the verb itself means: "jiggle the frame" isn't about taking a still because it says frame.
            let does = ["make", "mak", "turn", "put", "putt", "give", "giv", "add", "set", "leave", "leav"].contains(where: roots.contains)
            let read = Set(PlanReader.read((does ? x : roots[0] + " it") + " " + thing).jobs.map(\.block))
            if read.isEmpty { out.odd.append(whole) } else { out.blocks.formUnion(read) }
        }
        // Asked for as well as refused ("hide the names but don't hide the faces"): that's about which, not whether.
        out.blocks.subtract(PlanReader.read(out.rest + " " + thing).jobs.map(\.block))
        if out.blocks.contains(.shrinkImage) || out.blocks.contains(.videoShrink) || out.blocks.contains(.pdfShrink), ChainPlanner.size(in: s) != nil { out.blocks.subtract([.shrinkImage, .videoShrink, .pdfShrink]) }
        return out
    }

    private static let shrinks: Set<Block> = [.shrinkImage, .videoShrink, .pdfShrink]
    private static let small = Rx.of(#"\b(?:shrink\w*|small\w*|tiny|compress\w*|reduc\w*|space|light\w*|big|large|huge|heavy|under|below|less|max\w*|limit|fit\w*|size\w*|enough|upload\w*|post\w*|online|share|sharing|\d+(?:\.\d+)? ?(?:mb|kb|megs?|megabytes?|kilobytes?))\b"#)

    // MARK: how it leaves

    static let mails = Rx.of(#"(?:^|[,;.]|\b(?:and|then|to|also|please|can you|just|i can|it can be)) ?(?<!\b(?:reply|answer|respond|response) to )e-?mail\b(?! (?:address\w*|text|message|signature|from|i got|thread|i received)\b)|\b(?:by|via|per|par|on|over|through|for|in an|into an?(?: \w+){0,2}|enough for|to my) (?:e-?)?mail\b(?! (?:address\w*|signature|from)\b)|\b(?:send|sends|sending|attach|be sent) (?:\#(END)\w+ ){0,7}e-?mail\b|\bemail address\b.{0,40}\b(?:receive|send|sent)\b|\b(?:e-?)?mail (?:it|them|me|this to|that to|everyone|him|her|those|these|just|only)\b"#)
    /// The ending that was asked for; anything else is only offered as "Save or share".
    static func leaves(_ c: Chain, _ s: String, _ no: Refused) -> ChainFinish? {
        guard let f = c.finish else { return nil }
        switch f.kind {
        case .mail: return !no.send && mails.hit(no.rest) ? f : nil
        case .message: return !no.send && ChainPlanner.ending(no.rest)?.kind == .message ? f : nil
        default: return f
        }
    }

    // MARK: what was said with a number or a name

    /// The speed that was said, as how many times faster; "2x slower" is half.
    static func rate(_ s: String) -> Double? {
        guard Rx.of(#"\b(?:speed\w*|sped|fast\w*|slow\w*|quick\w*|play\w*|videos?|clips?|recordings?|songs?)\b"#).hit(s) else { return nil }
        // Which way, when the number itself doesn't say: "slow my video down 3x" is three times slower, "speed up my slow motion video 3x" isn't.
        let slows = Rx.of(#"\bslow"#).hit(s) && !Rx.of(#"\bspeed\w* (?:\w+ ){0,3}up\b|\bfaster\b|\bsped\b"#).hit(s)
        if let m = Rx.of(#"(?<![\d.x×])(\d+(?:\.\d+)?) ?(?:x|×|times)(?! ?\d)(?: (?:as |the |more )?(?:speed|fast\w*|quick\w*|slow\w*))?"#).find(s), let v = Double(m[1]), v > 0,
           !m.value.contains("times") || Rx.of("speed|fast|quick|slow").hit(m.value) || Rx.of(#"\bslow (?:\w+ ){0,3}down\b|\bspeed (?:\w+ ){0,3}up\b"#).hit(s) {
            let own = Rx.of("speed|fast|quick").hit(m.value)
            return v > 1 && (m.value.contains("slow") || slows && !own) ? 1 / v : v
        }
        if Rx.of(#"\b(?:half|1/2) (?:the |its |of the |of its )?(?:normal |original )?speed\b|\btwice as slow\b|\bhalf as fast\b"#).hit(s) { return 0.5 }
        if Rx.of(#"\b(?:a |one )?third (?:of )?(?:the |its )?(?:normal |original )?speed\b"#).hit(s) { return 1.0 / 3 }
        if Rx.of(#"\b(?:a |one )?fifth (?:of )?(?:the |its )?(?:normal |original )?speed\b"#).hit(s) { return 0.2 }
        if Rx.of(#"\b(?:a |one )?tenth (?:of )?(?:the |its )?(?:normal |original )?speed\b"#).hit(s) { return 0.1 }
        if Rx.of(#"\bquarter (?:of the |the )?speed\b"#).hit(s) { return 0.25 }
        if Rx.of(#"\b(?:double|twice) (?:the |its )?(?:normal )?(?:speed|as fast)\b|\btwice as fast\b"#).hit(s) { return 2 }
        if Rx.of(#"\btriple (?:the |its )?speed\b"#).hit(s) { return 3 }
        return nil
    }
    private static func speed(_ r: Double) -> String { ChainText.speeds.first { abs($0.rate - r) < 0.001 }?.id ?? ChainPlanner.text(Respeed.limited(r)) }
    private static func turn(_ s: String) -> String? {
        let back = Rx.of(#"\b(?:anti|counter)-? ?clockwise\b"#).hit(s)
        if let m = Rx.of(#"\b(\d{2,3}) ?(?:degrees?|°)"#).find(s) { switch Int(m[1]) { case 90: return back || Rx.of(#"\bleft\b"#).hit(s) ? "left" : "right"; case 180: return "flip"; case 270: return back ? "right" : "left"; default: return nil } }
        return back ? "left" : nil
    }

    private static let NEVER = #"\b(?:no|not|never|stop\w*|block\w*|prevent\w*|without|disable\w*|can'?t|cannot|nobody|no ?one|don'?t (?:let|allow)|do not (?:let|allow)|forbid\w*|ban|turn off|protect\w* (?:\w+ ){0,3}(?:from|against))\b[^.;]{0,40}\b"#
    /// What a locked PDF must not allow, the word across it and its password, when they were said, whichever rule made the step.
    static func guards(_ s: String, _ ask: String) -> [String: String] {
        var set: [String: String] = [:]
        if Rx.of(NEVER + #"(?<!\ba )(?<!\bone )cop(?:y|ies|ied|ying|yable)\b"#).hit(s) { set["nocopy"] = "1" }
        if Rx.of(NEVER + #"print(?:s|ed|ing|able)?\b"#).hit(s) { set["noprint"] = "1" }
        if Rx.of(#"\bconfidential\b"#).hit(s) { set["mark"] = "CONFIDENTIAL" } else if Rx.of(#"\bdraft\b"#).hit(s) { set["mark"] = "DRAFT" } else if let w = PlanFill.words(ask) { set["mark"] = w }
        if let w = secret(ask) { set["password"] = w }
        if !set.isEmpty, !Rx.of(#"\b(?:pass ?words?|pass ?codes?|encrypt\w*|lock\w*)\b"#).hit(s) { set["open"] = "0" }
        return set
    }
    /// The password itself, when it was given: in quotes, or a word with a figure in it. Never sent anywhere: `PlanModel` keeps such a sentence on the phone.
    static func secret(_ ask: String) -> String? {
        guard let m = Rx.of(#"(?i)\b(?:pass ?word|pass ?code)(?: is| of| to|:| =)? (?:["“']([^"”']{1,60})["”']|((?=\S*\d)[^\s,;"“”]{3,60}))"#).find(ask) else { return nil }
        let w = m[1].isEmpty ? m[2].trimmingCharacters(in: CharacterSet(charactersIn: ".!?")) : m[1]
        return w.isEmpty ? nil : w
    }

    private static let TONGUES = "(" + ChainText.languages.map { $0.name.lowercased() }.joined(separator: "|") + ")"
    private static let THING = #"(?:recordings?|voice (?:memos?|notes?|messages?)|voicemails?|audio|lectures?|interviews?|podcasts?|videos?|clips?|letters?|menus?|signs?|text|texts|articles?|pages?|documents?|pdfs?|photos?|books?|labels?|emails?|messages?|speech|songs?)"#
    private static func code(_ name: String) -> String? { ChainText.languages.first { $0.name.lowercased() == name }?.code }
    /// The language it's in now, when that was said: "from German", "spoken in French", "my Spanish voice memo".
    static func from(_ s: String) -> String? { source(s)?.0 }
    /// That language, and the sentence without the words that said it.
    private static func source(_ s: String) -> (String, String)? {
        for p in [#"\b(?:from|speaking|speaks?|spoken(?: in)?|talking(?: in)?|said in|originally(?: in)?|(?:it'?s|is|are|was|were|written|recorded) (?:all )?in) (?:the )?\#(TONGUES)\b"#, #"\b\#(THING)(?: that (?:is|was))? in \#(TONGUES)\b(?=.*\b(?:in|into|to) (?:the )?(?!\1)\#(TONGUES)\b)"#, #"\b(?:my|this|the|these|his|her) (?:\w+ )?\#(TONGUES) \#(THING)\b"#] {
            guard let m = Rx.of(p).find(s) else { continue }
            if !Rx.of(#"\b(?:to|into|as) $"#).hit(String(s[..<m.range.lowerBound])), let c = code(m[1]) { return (c, s.replacingCharacters(in: m.range, with: " ")) }
        }
        return nil
    }
    /// The languages it should end up in, first one first.
    static func into(_ s: String) -> [String] {
        let said = source(s), was = said?.0, s = said?.1 ?? s; var out: [String] = []
        // The one a thing is in ("a menu in Japanese") is the reader's to tell apart.
        if let l = PlanReader.language(s) ?? PlanFill.tongue(s), l != was { out.append(l) }
        for m in Rx.of(#"\b(?:into|to|in) (?:the )?\#(TONGUES)((?:(?: ?, ?| and | and also | or )\#(TONGUES))+)\b"#).all(s) {
            for n in Rx.of(TONGUES).all(m.value) { if let c = code(n.value), c != was, !out.contains(c) { out.append(c) } }
        }
        return out
    }

    private static let UNITS = #"(seconds?|secs?|minutes?|mins?|hours?|%|percent|px|pixels?|cm|mm|centimet(?:er|re)s?|inch(?:es)?|dpi|fps|degrees?|°|sentences?|bullet ?points?|bullets?|points|words|lines|paragraphs?|copies|columns?|stickers|versions|parts|pieces|gifs|memes)"#
    /// Numbers that say what they have, not what they want: "my 40 minute recording".
    private static let having = Rx.of(#"\b(?:my|this|the|these|our) $"#)

    /// What was said with a number or a language and is nowhere in the plan, in the person's own words.
    static func lacking(_ ask: String, _ c: Chain, clean s: String) -> [String] {
        var out: [String] = []; let step = { (b: Block) in c.steps.first { $0.block == b } }
        func say(_ x: String) { let q = PlanSaid.quoted(x); if !out.contains(q) { out.append(q) } }
        // A size: on the step that makes it smaller, or in the condition it belongs to.
        let sizes = ChainText.sizes(in: digits(ask)).filter { $0.limit }
        if let want = sizes.last?.mb, !c.steps.contains(where: { $0.only != nil }), !c.steps.contains(where: { abs((Double($0.settings["mb"] ?? "") ?? -1) - want) < 0.0005 }) { say("under " + ChainImage.limitLabel(want)) }
        // A speed.
        if let r = rate(s), step(.videoSpeed).map({ abs(ChainText.speedRate($0.settings["speed"]) - r) < 0.02 }) != true { say(SpeedRows.words(r)) }
        // The languages.
        let to = into(s), has = step(.translate).map { ChainText.languageCode($0.settings["to"]) }
        for l in to where l != has {
            let n = ChainText.languageName(l)
            if has == nil, l == "en", !Rx.of(#"\btranslat|\binto english\b"#).hit(s), !c.steps.contains(where: { $0.block == .videoCaptions }) { continue }     // most likely what it's in already
            say("in " + n)
        }
        // "The first few seconds": how many isn't said, so the plan says that its own number is a guess.
        if step(.videoTrim) != nil, let m = Rx.of(#"\b(?:first|last) (?:few|couple of|several) (?:seconds?|minutes?)\b"#).find(s) { say(m.value) }
        // Every other number with a unit.
        let shown = Describe.lines(c).map(\.text).joined(separator: " ") + " " + c.steps.flatMap { $0.settings.values }.joined(separator: " ")
        let have = Set(Rx.of(#"\d+(?:\.\d+)?"#).all(shown).map(\.value))
        let id = step(.passportPhoto) != nil
        for m in Rx.of(#"(?<![\d:.])(\d+(?:\.\d+)?)[ -]?\#(UNITS)(?![a-z])"#).all(s) {
            let before = String(s[..<m.range.lowerBound]), unit = m[2]
            if having.hit(before), Rx.of(#"^ ?-?\#(THING)"#).hit(String(s[m.range.upperBound...])) { continue }
            if Rx.of(#"\b(?:every|each|after|within) $"#).hit(before), c.schedule != nil { continue }
            if id, Rx.of("^(?:cm|mm|centi|inch|px|pixel)").hit(unit) { continue }
            var n = m[1]
            if unit.hasPrefix("min"), let v = Double(n) { n = ChainPlanner.text(v * 60) }
            if have.contains(n) || have.contains(m[1]) { continue }
            if unit.hasPrefix("degree") || unit == "°", let t = turn(s), step(.videoRotate)?.settings["turn"] == t { continue }
            say(m.value)
        }
        for m in Rx.of(#"(?<![\d.])(\d{2,5}) ?(?:x|×|by) ?(\d{2,5})(?![\d])"#).all(s) where step(.resizePhoto) == nil && step(.passportPhoto) == nil { say(m.value) }
        return out
    }

    // MARK: put right

    /// The plan with all of that in it, and `not` with only what is really missing.
    static func right(_ ask: String, _ p0: Describe.Plan) -> Describe.Plan {
        let s = clean(ask); var p = p0, c = starting(s, p0.chain); let thing = c.startsWith.map(word) ?? "", no = refused(s, thing: thing)
        // Refused: out it goes, as long as something is left to do.
        let bad = c.steps.filter { no.blocks.contains($0.block) }
        if !bad.isEmpty { var n = c; n.steps.removeAll { no.blocks.contains($0.block) }; if n.works, n.startsWith == c.startsWith || !wrongStart(s, n) { c = n } }
        c.finish = leaves(c, s, no)
        // Emailing it is no reason to make it smaller beside another job: that was added unasked ("turn a png into a jpg and email it").
        if !small.hit(no.rest), c.steps.contains(where: { shrinks.contains($0.block) }) { var n = c; n.steps.removeAll { shrinks.contains($0.block) && $0.only == nil }; if n.works, n.startsWith == c.startsWith { c = n } }
        // The values that were said.
        if let r = rate(no.rest) {
            if c.steps.contains(where: { $0.block == .videoSpeed }) { c = c.with(.videoSpeed, ["speed": speed(r)]) }
            else if c.startsWith == .video, let n = PlanFill.put(c, ChainStep(block: .videoSpeed, settings: ["speed": speed(r)])) { c = n }
        }
        // "A GIF of the first 8 seconds" is 8 seconds long, not 6.
        if let n = c.steps.first(where: { $0.block == .videoTrim })?.settings["secs"].flatMap(Double.init), n > 6, c.steps.contains(where: { $0.block == .videoGif }) { c = c.with(.videoGif, ["secs": ChainPlanner.text(min(20, n))]) }
        if c.steps.contains(where: { $0.block == .pdfLock }) { c = c.with(.pdfLock, guards(s, ask)) }
        if let t = turn(no.rest) { c = c.with(.videoRotate, ["turn": t]) }
        let was = from(s); if let was, c.steps.contains(where: { $0.block == .speechText }) { c = c.with(.speechText, ["lang": was]) }
        if let to = into(no.rest).first {
            if c.steps.contains(where: { $0.block == .translate }) { c = c.with(.translate, ["to": to]) }
            else if !no.blocks.contains(.translate), to != "en" || Rx.of(#"\btranslat|\binto english\b"#).hit(no.rest), c.steps.contains(where: { $0.block.gives == .text }), let n = PlanFill.put(c, ChainStep(block: .translate, settings: ["to": to])) { c = n }
        }
        if let want = ChainText.sizes(in: digits(ask)).last(where: { $0.limit })?.mb, !no.blocks.contains(.shrinkImage), !c.steps.contains(where: { $0.settings["mb"] != nil || $0.only != nil }) {
            for b in [Block.pdfShrink, .shrinkImage, .videoShrink] where c.ends.map({ $0.feeds(b.takes) }) == true { var n = c; n.steps.append(ChainStep(block: b, settings: ["mb": ChainPlanner.text(want)])); if n.works { c = n } }
        }
        // A part that was put aside though a step does it.
        var not: [String] = []
        for q in p.not {
            // A step's own name: it was read and then dropped because it didn't fit where it was tried.
            if let b = Block.allCases.first(where: { $0.title == q }), !no.blocks.contains(b), let n = placing(b, in: c, ask) { c = n; continue }
            guard q.hasPrefix("\u{201C}"), let n = adding(q, to: c, no, thing, ask) else { not.append(q); continue }
            c = n
        }
        // Read again: what is in the plan now isn't missing any more, and what still is, is said.
        let lines = Describe.lines(c).map { $0.text.lowercased() }.joined(separator: " ")
        not.removeAll { q in Rx.of(#"^“(?:in|into|to) (?:the )?\#(TONGUES)”$"#).find(q).map { lines.contains($0[1]) } ?? false }
        for q in lacking(ask, c, clean: no.rest) + no.odd.map(PlanSaid.quoted) {
            let core = q.lowercased().filter { $0.isLetter || $0.isNumber || $0 == "." }
            let nums = Rx.of(#"\d+(?:\.\d+)?"#).all(core).map(\.value), names = Rx.of(TONGUES).all(q.lowercased()).map(\.value)
            if not.contains(where: { o in let t = o.lowercased(); return t == q.lowercased() || !nums.isEmpty && nums.allSatisfy(t.contains) || !names.isEmpty && names.allSatisfy(t.contains) }) { continue }
            not.append(q)
        }
        if c.name.isEmpty || c.steps != p0.chain.steps { c.name = ChainPlanner.called(c) }
        p.chain = c; p.not = not; if c.steps != p0.chain.steps || not != p0.not { p.more = PlanFill.more(ask, c, not) }
        return p
    }
    /// Steps that do the same to another kind of thing.
    private static let alike: [[Block]] = [[.photoPdf, .textPdf], [.shrinkImage, .pdfShrink, .videoShrink], [.readText, .pdfText, .speechText, .pageText]]
    private static func placing(_ b: Block, in c: Chain, _ ask: String) -> Chain? {
        for x in [b] + (alike.first { $0.contains(b) } ?? []).filter({ $0 != b }) where !c.steps.contains(where: { $0.block == x }) { if let n = PlanFill.put(c, PlanComplete.filled(clean(ask), ask, ChainStep(block: x))) { return n } }
        return nil
    }
    static func word(_ k: ChainKind) -> String { switch k { case .image, .photoFile: return "photo"; case .video: return "video"; case .pdf: return "pdf"; case .audio: return "recording"; default: return "text" } }

    /// The plan with the step for that part in it; nil when no step surely does it, or it was refused.
    private static func adding(_ q: String, to c: Chain, _ no: Refused, _ thing: String, _ ask: String) -> Chain? {
        let raw = q.trimmingCharacters(in: CharacterSet(charactersIn: "\u{201C}\u{201D} ")), part = PlannerWords.tidy(PlanReader.english(raw)), heard = PlanSaid.hear(part, raw: raw)
        guard heard.missing.isEmpty, PlanComplete.beyond(" " + part + " ").isEmpty, !PlanProof.extra(part) else { return nil }
        let have = Set(c.steps.map(\.block)), jobs = PlanReader.read(part + " " + thing).jobs.filter { !have.contains($0.block) && !no.blocks.contains($0.block) && PlanProof.supports($0.block, part) }
        // A verb no step carries out means the part is about something else ("rename", "print").
        guard !jobs.isEmpty, jobs.count <= 2 else { return nil }
        var out = c
        for j in jobs { guard let n = PlanFill.put(out, PlanComplete.filled(" " + part + " ", raw, j)) else { return nil }; out = n }
        return PlanProof.undone(part, out) || PlanProof.missed(part, out) ? nil : out
    }

    /// Something was refused that can't be placed against any step ("don't stretch it like last time"): in the person's own words. It's asked about, never
    /// built over.
    static func unclear(_ ask: String) -> String? { let s = clean(ask); return refused(s, thing: named(s).map(word) ?? "").odd.first }
    /// Nothing is left of it but what was refused.
    static func refuses(_ ask: String, _ c: Chain) -> Bool { !refused(clean(ask), thing: c.startsWith.map(word) ?? "").blocks.isDisjoint(with: c.steps.map(\.block)) }

    // MARK: judged

    /// What is wrong with a plan for these words, one line each; empty when it may be built. Nothing it says itself as missing counts.
    static func faults(_ ask: String, _ p: Describe.Plan) -> [String] {
        let s = clean(ask), c = p.chain, no = refused(s, thing: c.startsWith.map(word) ?? ""); var out: [String] = []
        if !c.works { return ["the steps don't fit together"] }
        if let o = no.odd.first { out.append("can't tell about \(o)") }
        if wrongStart(s, c) { out.append("starts from something else") }
        let bad = c.steps.map(\.block).filter(no.blocks.contains); if !bad.isEmpty { out.append("does what was refused: \(bad.map(\.rawValue))") }
        if c.finish != nil, leaves(c, s, no) == nil { out.append("sends it unasked") }
        let said = p.not.joined(separator: " ").lowercased()
        for q in lacking(ask, c, clean: no.rest) {
            let nums = Rx.of(#"\d+(?:\.\d+)?"#).all(q).map(\.value), names = Rx.of(TONGUES).all(q.lowercased()).map(\.value)
            if !(nums + names).allSatisfy(said.contains) { out.append("leaves out \(q)") }
        }
        // What was asked the other way round is out of the sentence here: "the password off" asks for no password.
        let heard = PlanSaid.hear(s, raw: ask), about = " " + heard.rest + " ", asked = Set(PlanProof.unasked(about, c)), order = c.steps.map(\.block)
        // A step that only fetches what the next one works on is asked for by that one.
        let none = order.enumerated().filter { i, b in asked.contains(b) && !(PlanProof.fetching.contains(b) && order.dropFirst(i + 1).contains { !asked.contains($0) }) }.map(\.element)
        if !p.unlocks { for m in heard.missing where !p.not.contains(m) { out.append("drops \(m)") } }
        if !none.isEmpty, !(c.onePage == true || c.collage == true || c.gif == true || c.versus == true || c.flipbook == true) { out.append("adds \(none.map(\.rawValue))") }
        let edge = CharacterSet(charactersIn: "\u{201C}\u{201D} ")
        // In another language the parts are quoted as they were said, which can't be laid beside these.
        for q in PlanReader.english(ask) != ask ? [] : PlanProof.extras(about, c) + PlanSaid.leftOver(heard.rest, c) {
            let core = q.trimmingCharacters(in: edge).lowercased(); if !said.contains(core), !p.not.contains(where: { core.contains($0.trimmingCharacters(in: edge).lowercased()) }) { out.append("drops \(q)") }
        }
        return out
    }
}

import Foundation
#if canImport(FoundationModels)
import FoundationModels
#endif

/// "Describe it": turn a sentence into a chain of built-in blocks. The on-device language model proposes one where
/// the phone has it; a deterministic keyword planner covers every other phone and backs the model up. Whatever comes
/// back is only ever a list of existing block names with settings, and it is validated before anyone sees it, so
/// a description can never run anything that isn't already in the app.
enum ChainPlanner {
    /// `guessed`: the words didn't say enough to be sure, so this is the closest sensible tool rather than an exact match.
    struct Plan { let chain: Chain; let usedModel: Bool; var guessed = false; var cannotDo: [String] = [] }
    /// What the model said it couldn't do on its last plan (shown with the request-it button).
    @MainActor static var modelGaps: [String] = []

    static func sizes(in s: String) -> [(mb: Double, limit: Bool)] { ChainText.sizes(in: s) }
    /// The size asked for: the one said to be the limit, otherwise the last one.
    static func size(in s: String) -> Double? { let all = sizes(in: s); return (all.last { $0.limit } ?? all.last)?.mb }
    static func text(_ mb: Double) -> String { String(format: "%g", mb) }

    /// The plan someone would be shown for a sentence, without its page: what "Describe" reads, and the on-device model when the rules are unsure. The
    /// model only chooses from Tenzy's steps, and what it chooses passes the same checks.
    static func plan(_ ask: String) async -> Plan? {
        switch Describe.read(ask) {
        case .plan(let p): return Plan(chain: p.chain, usedModel: false, guessed: !p.sure, cannotDo: p.not)
        case .own(_, _, _, let p?): return Plan(chain: p.chain, usedModel: false, guessed: true, cannotDo: p.not)
        case .ask, .own: return nil
        case .none: return await byModel(ask).map { Plan(chain: $0.chain, usedModel: true, guessed: false, cannotDo: $0.not) }
        }
    }

    /// What is shown for a sentence. A phone with a language model of its own reads what the rules couldn't; what it says is only a plan, and it
    /// never keeps anyone waiting more than a few seconds.
    static func said(_ ask: String) async -> Describe.Said {
        let first = Describe.read(ask)
        switch first {
        case .none: break
        case .plan(let p) where !p.sure: break
        default: return first
        }
        let model = Task { await byModel(ask) }
        let clock = Task { try? await Task.sleep(nanoseconds: 6_000_000_000); model.cancel() }
        defer { clock.cancel() }
        return await model.value.map { .plan($0) } ?? first
    }

    /// The phone's own language model reading a request the rules couldn't, where there is one. Known steps that fit together, starting from what was
    /// named, and nothing that locks or loses something unless the words ask for it; otherwise nothing.
    static func byModel(_ ask: String) async -> Describe.Plan? {
        #if canImport(FoundationModels)
        let s = PlannerWords.tidy(PlanReader.english(ask))
        // Said the other way round ("take the password off"): the model's word isn't taken for it.
        guard #available(iOS 26.0, *), !ask.isEmpty, PlanSaid.hear(s, raw: ask).missing.isEmpty, !PlanReader.outside(s), var c = await modelPlan(ask), !Task.isCancelled else { return nil }
        c.steps = PlanProof.covering(s, c).steps.map { PlanComplete.filled(s, ask, $0) }
        guard c.works, !PlanProof.otherThing(s, c), !PlanProof.missed(s, c), Set(PlanProof.unasked(s, c)).isDisjoint(with: PlanFill.losing),
              !c.steps.contains(where: { $0.block == .pdfPages && ($0.settings["pages"] ?? "").isEmpty && c.combine != true }) else { return nil }
        c = PlanFill.settings(ask, c); c.name = called(c)
        let gaps = await MainActor.run { modelGaps }
        return Describe.Plan(chain: c, sure: true, not: gaps)
        #else
        return nil
        #endif
    }

    /// What "Describe it" answers: a tool to build (`chain`), what it can't do of what was asked (`cannot`), or the tool of Tenzy's own that does this
    /// (`tool`). `elsewhere`: the tool that does the missing part. `unlocks`: a locked PDF's password is asked for when the tool runs.
    struct Answer { var chain: Chain? = nil; var sure: Bool; var cannot: [String] = []; var tool: PlanCheck.BuiltIn? = nil; var elsewhere: PlanCheck.BuiltIn? = nil; var unlocks = false }
    private static func quote(_ s: String) -> String { "\u{201C}" + s.prefix(80) + "\u{201D}" }

    /// Every job the sentence names is in the tool, or said to be missing. A tool is only called what was asked when it does it. The same as Android's
    /// ChainPlanner.answer (24 Dec): change them together.
    static func answer(_ ask: String) -> Answer {
        let whole = ask.trimmingCharacters(in: .whitespacesAndNewlines); if whole.isEmpty { return Answer(sure: false) }
        let clean0 = PlannerWords.tidy(PlanReader.english(whole)), edge = CharacterSet(charactersIn: ",;. ")
        // Which way round each job goes is settled first: "take the password off" must never reach a rule as "password".
        let heard = PlanSaid.hear(clean0, raw: whole), turned = !heard.missing.isEmpty || heard.rest != clean0.trimmingCharacters(in: edge)
        let text = turned ? heard.rest : whole, own = heard.route.flatMap(ToolRoutes.id).map { PlanCheck.tool($0) }
        if !heard.missing.isEmpty {
            let left = PlanReader.read(heard.rest).jobs.map(\.block)
            // That is all that was asked, or all but the cutting out that the tool does by itself.
            if left.isEmpty && !PlanSaid.asks(heard.rest) || ["videofx", "scenes", "media"].contains(heard.route) && left.allSatisfy({ $0 == .cutout }) {
                return own.map { Answer(sure: true, tool: $0) } ?? Answer(sure: false, cannot: heard.missing)
            }
        }
        if let tool = PlanCheck.builtIn(text) {
            // One tool for one part, steps for the others ("make my recording louder and turn it into text"): the steps are built and the tool is named.
            let (part, rest) = PlanSaid.apart(text, tool)
            if !part.isEmpty, !rest.isEmpty { let a = answer(rest); if var c = a.chain { c.name = called(c); return Answer(chain: c, sure: a.sure, cannot: once(heard.missing + part.map(quote) + a.cannot), elsewhere: tool) } }
            if heard.missing.isEmpty { let o = PlanSaid.second(text, tool); return Answer(sure: true, cannot: o.left, tool: tool, elsewhere: o.other) }
            return own.map { Answer(sure: true, cannot: [quote(text)], tool: $0, elsewhere: tool) } ?? Answer(sure: false, cannot: heard.missing + ["the rest is a job for one tool: ask for it by itself"])
        }
        var plain = text, s = " " + PlannerWords.tidy(PlanReader.english(text)) + " ", extra = heard.missing
        // Something no step does, beside something they do: the rest is built, and this is named.
        if PlanComplete.hopeless(s) {
            let rest = PlanComplete.without(s)
            // "Add page numbers to a pdf" leaves "to a pdf", which isn't a request for one.
            let bare = Rx.of(#"\b(?:add|put|insert|include|give|make|write|do|to|on|in|onto|of|from|for|a|an|the|my|this|these|all|and|please|pdfs?|photos?|pictures?|images?|videos?|files?|documents?|recordings?)\b"#).replace(rest, " ")
            if !PlanSaid.asks(rest) || !bare.contains(where: \.isLetter) { return Answer(sure: false, cannot: extra + PlanComplete.beyond(s)) }
            extra += PlanComplete.beyond(s).filter { !PlanComplete.beyond(rest).contains($0) }; plain = rest.trimmingCharacters(in: .whitespaces); s = rest
        }
        guard let g = guess(plain) else { return Answer(sure: false, cannot: extra + PlanComplete.beyond(s)) }
        let sure = g.sure
        if g.chain.steps.contains(where: { $0.only != nil || $0.each == true }) { return Answer(chain: g.chain, sure: sure, cannot: extra) }
        // Pages, but not which: they're picked by eye on the page made for it. The step would keep them all.
        if g.chain.combine != true, g.chain.steps.contains(where: { $0.block == .pdfPages && ($0.settings["pages"] ?? "").trimmingCharacters(in: .whitespaces).isEmpty }) { return Answer(sure: true, cannot: extra, tool: PlanCheck.tool("pdfpages")) }
        let d = PlanComplete.finish(g.chain, ask: plain)
        // The bar: every step asked for by a word, and the thing named is the thing it starts from.
        guard let stood = PlanProof.settle(s, d.chain) else { return Answer(sure: false, cannot: extra + (d.cannot.isEmpty ? [quote(whole)] : d.cannot)) }
        let done = PlanProof.counted(s, PlanProof.covering(s, stood)), clean = s.trimmingCharacters(in: .whitespaces)
        // Only a kind of thing was recognised ("a photo"), and the rest is beyond any step: nothing is built, and why is said.
        if !sure, !PlanComplete.beyond(s).isEmpty { return Answer(sure: false, cannot: extra + d.cannot) }
        // Every tool that starts from a PDF opens a locked one with its password first, so the password coming off needs no step.
        let unlocks = heard.route == "pdfprotect" && done.startsWith == .pdf; if unlocks { extra.removeAll { $0 == "taking a password off a PDF" } }
        let over = PlanSaid.leftOver(clean, done, raw: whole)
        if over.count == 1, done.steps.count == 1, let b = done.steps.first?.block, b == .speechText || b == .videoShrink, over[0].count >= min(clean.count, 60) { return Answer(sure: false, cannot: [quote(whole)]) }
        let said0 = extra + d.cannot
        // The nearest tool to an order nobody understood is a wrong tool: what was asked is said back instead.
        if !sure, PlanReader.read(clean).jobs.isEmpty, PlanSaid.orders(clean) || whole.unicodeScalars.contains(where: { $0.value > 0x24F && $0.properties.isAlphabetic }) { return Answer(sure: false, cannot: said0.isEmpty ? [quote(whole)] : said0) }
        // One order, and the plan misses the word that carries it ("make the text in my photo sharper" isn't reading it).
        if PlanSaid.single(clean), PlanProof.undone(clean, done) || PlanProof.missed(clean, done) { return Answer(sure: false, cannot: said0.isEmpty ? [quote(whole)] : said0) }
        var out = done
        // Several photos into one PDF is one file, however the plan was reached.
        if done.steps.contains(where: { $0.block == .photoPdf }), Rx.of(#"\b(?:one|single|same|a single) pdf\b|\binto one\b"#).hit(clean) { out.combine = true }
        let left = turned || plain != text ? PlanSaid.leftOver(clean, done) : over
        var cannot = once(said0 + PlanProof.extras(clean, done) + PlanSaid.dropped(clean, done) + left)
        if !sure, cannot.isEmpty { cannot = ["exactly what you described (this is the closest)"] }
        out.name = called(out)
        return Answer(chain: out, sure: sure, cannot: cannot, elsewhere: unlocks ? nil : own, unlocks: unlocks)
    }
    private static func once(_ a: [String]) -> [String] { var seen = Set<String>(); return a.filter { seen.insert($0).inserted } }
    /// Always named for what it does: named with the person's own words, a wrong tool looked like the right one.
    static func called(_ c: Chain) -> String { ChainText.autoName(c) }

    /// The tool for a sentence, and whether the sentence said enough to be sure of it.
    static func guess(_ ask: String) -> (chain: Chain, sure: Bool)? {
        let clean = PlannerWords.tidy(PlanReader.english(ask))
        func named(_ c: Chain) -> Chain { var n = c; n.name = ChainText.toolName(ask: ask, chain: c); return n }
        if let said = RuleReader.condition(clean), let g = guess(said.rest) {
            // Only what the rest surely asks for counts: "email it" alone is guessed into a tool of its own.
            let other = !PlanReader.read(said.without).jobs.isEmpty ? guess(said.without).flatMap { $0.sure ? $0.chain : nil } : nil
            let sized = size(in: said.rest) != nil
            if let c = RuleReader.put(said.rule, on: g.chain, except: other, sized: sized) { return (named(c), g.sure) }
        }
        if let r = clean.range(of: RuleReader.everyPage, options: .regularExpression) {
            let photo = (clean[..<r.lowerBound] + " " + clean[r.upperBound...]).replacingOccurrences(of: #"\bpdfs?\b"#, with: "photo", options: .regularExpression)
            if let g = plainGuess(photo.contains("photo") ? photo : photo + " photo"), g.chain.startsWith == .image, let c = RuleReader.onPages(g.chain) { return (named(c), g.sure) }
        }
        if let r = clean.range(of: RuleReader.everyLine, options: .regularExpression),
           let g = plainGuess(clean[..<r.lowerBound] + " text " + clean[r.upperBound...]), let c = RuleReader.onLines(g.chain) { return (named(c), g.sure) }
        return plainGuess(ask)
    }

    /// The tool for a sentence with no conditions in it.
    private static func plainGuess(_ ask: String) -> (chain: Chain, sure: Bool)? {
        let clean = PlannerWords.tidy(PlanReader.english(ask)), first = firstGuess(ask, clean)
        // Every job the words name, not only the first one a rule knows. The first plan stays when it does them all.
        let read = PlanReader.read(clean), outside = PlanReader.outside(clean)
        guard let steps = PlanReader.steps(read) else { return outside ? nil : first }
        if outside, !read.said { return nil }
        let blocks = Set(steps.map(\.block))
        // A voice, a celebration, a post or a meme named outright: the reader below knows only the everyday jobs.
        // Getting ready to post is a step for videos: a photo is changed first, then shared from its own page.
        let photoFirst = first?.chain.steps.map(\.block) == [.postTo] && steps[0].block.takes == .image && !Rx.of(#"\b(?:videos?|clips?|movies?)\b"#).hit(clean)
        if !photoFirst, let first, first.sure, first.chain.steps.contains(where: { [.voiceChange, .videoCelebrate, .postTo, .meme, .emojiMosaic].contains($0.block) }) { return first }
        if let first {
            let has = Set(first.chain.steps.map(\.block))
            // A starter that was only the nearest one may do more than was said ("read this letter out loud" isn't a translation).
            let fits = first.sure && (!read.said || !has.contains(.translate) || blocks.contains(.translate)) || !read.said || has == blocks
            if first.chain.startsWith == steps[0].block.takes || !read.said, blocks.isSubset(of: has), fits { return (first.chain, first.sure || has == blocks) }
        }
        guard var c = validated(Chain(id: UUID().uuidString, name: "", steps: Array(steps.prefix(8)))) else { return first }
        let many = Rx.of(#"\b(?:photos|pictures|images|receipts|pages|screenshots|scans|these|all|one pdf|single pdf|several|estas|estos|essas|esses|ces|diese|diesen|queste|questi|mis|mes|meine|minhas)\b"#).hit(clean)
        c.finish = PlanReader.ending(clean) ?? ending(clean)
        c.schedule = timing(clean)
        let joins = steps.contains { $0.block == .pdfPages && $0.settings["pages"] == "" } && Rx.of(#"\b(?:merg\w*|join\w*|combin\w*|together|into one|one pdf|single pdf)\b"#).hit(clean)
        if steps.contains(where: { $0.block == .photoPdf || $0.block == .pdfPages }), joins || first?.chain.combine == true || many && steps.contains(where: { $0.block == .photoPdf }) { c.combine = true }
        c.name = ChainText.toolName(ask: ask, chain: c)
        return (c, true)
    }

    /// The rules' own answer: the first job they recognise.
    private static func firstGuess(_ ask: String, _ clean: String) -> (chain: Chain, sure: Bool)? {
        if var c = sendAsIs(clean) {       // "email today's screenshots to myself": sent as they are, under its own name
            c.finish = ending(clean) ?? ChainFinish(kind: .mail, to: "")
            c.schedule = timing(clean)
            return (c, true)
        }
        var found = rules(clean).map { (chain: $0, sure: true) } ?? fallback(clean).map { (chain: $0, sure: false) }
        guard var c = found?.chain else { return nil }
        if c.finish == nil { c.finish = ending(clean) }
        // "every evening", "daily at 6 pm", "on weekdays": the reminder to run it, set to what was said.
        if c.schedule == nil { c.schedule = timing(clean) }
        // A short request is its own best name; a long one gets a name from what the tool does. A starter keeps its name.
        if found?.sure == true || c.name.isEmpty { c.name = ChainText.toolName(ask: ask, chain: c) }
        found?.chain = c
        return found
    }

    /// "Every evening, help me email today's screenshots to myself" — the Home ask box's own example (26 Nov). It used to
    /// fall through to the nearest ready-made tool and built "Shrink a photo to under 2 MB". Pictures someone just wants
    /// sent go as they are: the one step takes the location out (a screenshot has none, so it looks exactly the same),
    /// then the email; the helper is named for what was said, and its picker opens on screenshots when they were named.
    /// A sentence that says what to do to them (shrink, PDF, collage…) is left to the other rules. Pure.
    static func sendAsIs(_ clean: String) -> Chain? {
        let s = " " + clean + " "
        func has(_ words: [String]) -> Bool { words.contains { s.contains($0) } }
        guard has(["email", "e-mail", " mail ", " send "]), has(["screenshot", "photo", "picture", " pics", " pic "]) else { return nil }
        guard !has(["shrink", "smaller", "compress", "under ", " mb", " kb", "pdf", "collage", "gif", "convert", "jpg", "jpeg", "heic",
                    " png", "hide", "blur", "crop", "resize", "watermark", "text from", "read ", "translate", "sticker", "cut out",
                    "video", "clip", "receipt", "card", "whiteboard", "poster", "scan", "sum up", "summar", "caption"]) else { return nil }
        let shots = has(["screenshot"])
        var name = (has(["today"]) ? "Email today's " : "Email my ") + (shots ? "screenshots" : "photos")
        if has(["myself", " to me ", " me them", " me the "]) { name += " to myself" }
        return Chain(id: UUID().uuidString, name: name, steps: [ChainStep(block: .stripLocation)])
    }

    /// "…and email it" / "…then text it": how the tool should end, when the sentence says. nil leaves it at Save or share.
    static func ending(_ clean: String) -> ChainFinish? {
        if let f = PlanReader.ending(clean) { return f }
        let s = " " + clean + " "
        func has(_ words: [String]) -> Bool { words.contains { s.contains($0) } }
        if has(["email"]), !has(["email address", "emails", "email and phone", "find the email"]) { return ChainFinish(kind: .mail, to: "") }
        // "…provide an email address and it will receive my file": an address to send TO, not one to find.
        if has(["email address"]), has(["receive", "send it", "sent to", "send to", "email it", "emailed", "hit send", "mail it"]),
           !has(["find the email", "pull out", "extract"]) { return ChainFinish(kind: .mail, to: "") }
        if has(["text it", "message it", "imessage", " sms", "by text", "as a message", "send a message"]) { return ChainFinish(kind: .message, to: "") }
        return nil
    }

    /// When the sentence says the tool should come round on its own: "every evening" (7 PM), "every morning" (8 AM),
    /// "every night" (9 PM), "every afternoon" (2 PM), "every day"/"daily" (9 AM) — a time said ("at 6 pm", "at 18:30")
    /// wins — and "on weekdays", "at weekends" or named days. nil when no timing was said.
    static func timing(_ clean: String) -> ChainSchedule? {
        let s = " " + clean.lowercased() + " "
        func has(_ words: [String]) -> Bool { words.contains { s.contains($0) } }
        var hour: Int?
        if has(["every evening", "each evening", "evenings", "in the evening", "end of the day", "end of day", "end of each day"]) { hour = 19 }
        else if has(["every night", "each night", "nightly", "at night", "before bed"]) { hour = 21 }
        else if has(["every morning", "each morning", "mornings", "in the morning"]) { hour = 8 }
        else if has(["every afternoon", "each afternoon", "afternoons"]) { hour = 14 }
        else if has(["every day", "each day", " daily ", "everyday", "once a day"]) { hour = 9 }
        // "every 24 hours", "after 24 hours": once a day, at the end of it (5 Dec, Manan's receipts request).
        else if s.range(of: #"(every|after|each) (24|twenty[- ]four) ?hours?"#, options: .regularExpression) != nil { hour = 19 }
        let dayNames = [("sunday", 1), ("monday", 2), ("tuesday", 3), ("wednesday", 4), ("thursday", 5), ("friday", 6), ("saturday", 7)]
        var days: [Int] = []
        if has(["weekday", "workday", "work day"]) { days = [2, 3, 4, 5, 6] }
        else if has(["weekend"]) { days = [1, 7] }
        else { days = dayNames.filter { s.contains("every \($0.0)") || s.contains("on \($0.0)s") || s.contains("\($0.0)s ") }.map(\.1) }
        var minute = 0
        // A clock time only counts when the sentence is about timing ("look at 3 photos" is not 3 o'clock).
        let timed = hour != nil || !days.isEmpty || has(["remind", "every "])
        if timed, let r = s.range(of: #"\bat (\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?"#, options: .regularExpression),
           let re = try? NSRegularExpression(pattern: #"at (\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?"#),
           let m = re.firstMatch(in: String(s[r]), range: NSRange(location: 0, length: s[r].utf16.count)) {
            let str = String(s[r]) as NSString
            var h = Int(str.substring(with: m.range(at: 1))) ?? 9
            if m.range(at: 2).location != NSNotFound { minute = Int(str.substring(with: m.range(at: 2))) ?? 0 }
            let ampm = m.range(at: 3).location != NSNotFound ? str.substring(with: m.range(at: 3)) : ""
            if ampm.hasPrefix("p"), h < 12 { h += 12 } else if ampm.hasPrefix("a"), h == 12 { h = 0 }
            else if ampm.isEmpty, h < 7, hour.map({ $0 >= 12 }) == true { h += 12 }   // "every evening at 6" is 6 PM
            if (0...23).contains(h) { hour = h } else { minute = 0 }
        }
        guard let hr = hour ?? (days.isEmpty ? nil : 9) else { return nil }
        return ChainSchedule(hour: hr, minute: min(max(minute, 0), 59), days: days)
    }

    /// When no rule fits: the starter whose name shares a word with the request, or else the most useful tool for
    /// whatever kind of thing was mentioned. nil only when the request names nothing Tenzy works with.
    static func fallback(_ clean: String) -> Chain? {
        let s = " " + clean + " "
        func has(_ words: [String]) -> Bool { words.contains { s.contains($0) } }
        let words = PlannerWords.words(clean).filter { $0.count >= 4 && !PlannerWords.plain.contains($0) }
        var best: Chain?, bestScore = 0
        for t in ChainTemplates.all {
            let name = PlannerWords.words(t.name.lowercased())
            let score = words.filter { w in name.contains { n in n == w || (n.count >= 5 && w.count >= 5 && PlannerWords.distance(n, w, limit: 1) <= 1) } }.count
            if score > bestScore { best = t; bestScore = score }
        }
        if var c = best { c.id = UUID().uuidString; return validated(c) }
        var steps: [ChainStep] = []
        if has(["photo", "picture", "image", "screenshot", "selfie"]) { steps = [ChainStep(block: .stripLocation), ChainStep(block: .shrinkImage, settings: ["mb": "2"])] }
        else if has(["http", "www.", "link", " url"]) { steps = [ChainStep(block: .cleanLinks)] }
        else if has(["text", "notes", "words", "message", "paragraph", "essay", "letter"]) { steps = [ChainStep(block: .cleanText)] }
        guard !steps.isEmpty else { return nil }
        return validated(Chain(id: UUID().uuidString, name: "", steps: steps))
    }

    // MARK: validation

    /// Accepts only a chain whose steps fit together, trimmed to a sensible length.
    static func validated(_ chain: Chain) -> Chain? {
        var c = chain
        c.steps = Array(c.steps.prefix(8))
        guard let first = c.steps.first, c.problem(starting: first.takes) == nil else { return nil }
        return c
    }

    /// The social platform a sentence names, as a Post it platform id (nil when it names none).
    static func postPlatform(_ text: String) -> String? {
        let s = " " + text.lowercased() + " "
        func has(_ w: [String]) -> Bool { w.contains { s.contains($0) } }
        if has(["whatsapp status"]) { return "whatsapp" }
        if has(["facebook", " fb "]) { return "facebook" }
        if has(["instagram stor", "insta stor", " ig stor"]) { return "stories" }
        if has([" reel"]) { return "reels" }
        if has(["youtube short", " shorts "]) { return "shorts" }
        if has(["youtube", " yt "]) { return "youtube" }
        if has(["tiktok", "tik tok"]) { return "tiktok" }
        if has(["snapchat", " snap story"]) { return "snapchat" }
        if has(["twitter", " on x ", " to x ", " for x "]) { return "x" }
        if has(["instagram", " insta "]) { return "reels" }
        return nil
    }

    // MARK: keyword planner (works everywhere, unit-tested)

    /// The tool a sentence asks for, whatever its spelling. nil when it names nothing Tenzy works with.
    static func keywordPlan(_ ask: String) -> Chain? { guess(ask)?.chain }

    /// What it should become, not what it is ("turn a png into a jpg").
    static func format(_ s: String) -> String {
        let last = Rx.of(#"\b(?:in ?to|to|as|into|in) (?:an? )?(?:\w+ )?(png|jpe?g|heic)s?\b"#).all(s).last?[1]
        if let last { return last == "png" ? "PNG" : last == "heic" ? "HEIC" : "JPG" }
        // "Heic to jpg" names both; one named alone is what's wanted, unless it's what they have.
        return s.contains("jpg") || s.contains("jpeg") ? "JPG" : s.contains("png") ? "PNG" : "JPG"
    }
    /// The rules themselves, read from a sentence whose spelling has already been tidied.
    static func rules(_ ask: String) -> Chain? {
        let s = " " + ask.lowercased() + " "
        func has(_ words: [String]) -> Bool { words.contains { s.contains($0) } }

        // Just for fun. These requests name exactly what they want, so they are read before anything else.
        let film = has(["video", " clip", "movie", "footage", "live photo"])
        func said(_ p: String) -> Bool { Rx.of(p).hit(s) }
        func starter(_ id: String) -> Chain? { ChainTemplates.all.first { $0.id == id }.map { var c = $0; c.id = UUID().uuidString; return c } }
        if said(#"\b(?:both|two|2) sides\b.{0,50}\b(?:one|same|single|a) (?:page|sheet)\b|\b(?:one|same|single) (?:page|sheet)\b.{0,50}\b(?:both|two) sides\b"#), let c = starter("id-both-sides") { return c }
        if has(["boomerang"]) { return build(ask, [ChainStep(block: .videoLoop, settings: ["style": "snap"])]) }
        // "Post on TikTok", "make it a reel", "upload to YouTube Shorts": made ready for that platform, then the app opens.
        if let platform = postPlatform(s), !has([" qr", " link", " code", "thumbnail", " still ", " photo", " pic", "picture", "image", "selfie", "screenshot"]),
           film || has(["post", "upload", "publish", "share", " put ", " for ", " on ", " to ", " make it", "ready"]) {
            return build(ask, [ChainStep(block: .postTo, settings: ["platform": platform])])
        }
        // "Christmas video", "add fireworks to my clip", "Diwali greeting video": decorate it for that celebration.
        if film, has(["celebrat", "festival", "decorat", "greeting", "fireworks", "confetti", "snow", "festive", "holiday"]) || (film && Celebrate.match(ask) != nil) {
            let t = Celebrate.match(ask)
            return build(ask, [ChainStep(block: .videoCelebrate, settings: ["theme": t?.id ?? "", "text": ""])])
        }
        if has(["reverse", "backwards", "backward"]), film || has([" gif"]) { return build(ask, [ChainStep(block: .videoLoop, settings: ["style": "reverse"])]) }
        if has(["slow mo", "slow-mo", "slowmo", "slow motion", "slow it down", "slow down", "half speed"]) { return build(ask, [ChainStep(block: .videoSpeed, settings: ["speed": "slow"])]) }
        if has(["speed up", "speed it up", "sped up", "timelapse", "time lapse", "time-lapse", "fast forward", "double speed", " 2x", " 4x"]) || (film && has(["faster"])) {
            return build(ask, [ChainStep(block: .videoSpeed, settings: ["speed": has([" 4x", "four times", "timelapse", "time lapse", "time-lapse"]) ? "faster" : "fast"])])
        }
        if said(#"\b(?:merg\w*|join\w*|combin\w*)\b.*\binto (?:one|a single|1) (?:file|document)\b"#), !has(["photo", "picture", "video", "clip", "recording", "voice", "song", "scan", "screenshot", "image"]), let c = starter("pdf-join") { return c }
        if said(#"\bfront and back\b.{0,40}\b(?:one|a single|same) (?:picture|photo|image)\b"#) { var c = build(ask, [ChainStep(block: .stripLocation)]); c?.collage = true; return c }
        if has(["photo", "picture", "image"]), said(#"\b(?:ebay|etsy|vinted|marketplace|craigslist|gumtree|to sell|for sale|online shop)\b"#), let c = starter("photo-sell") { return c }
        if has(["collage"]) || said(#"\b(?:in|into|as) (?:a |one )?(?:\w+ )?grid\b|\bside by side\b(?!.*(?:before|after))"#) {
            let faces = said(#"\b(?:blur|hide|cover)\b.{0,20}\bfaces?\b"#) ? [ChainStep(block: .hideSensitive, settings: ["what": "faces"])] : []
            var c = build(ask, faces + [ChainStep(block: .stripLocation)]); c?.collage = true; return c
        }
        if has(["meme"]) { return build(ask, [ChainStep(block: .meme, settings: ["top": "", "bottom": ""])]) }
        if has(["sticker"]) { return build(ask, [ChainStep(block: .sticker)]) }
        if has(["mosaic"]) || (has(["emoji"]) && has(["made of", "out of", "made from", "rebuild", " art "])) { return build(ask, [ChainStep(block: .emojiMosaic)]) }
        if has(["emoji", "smiley"]) { return build(ask, [ChainStep(block: .emojiFaces, settings: ["emoji": ChainText.faceEmojis[0]])]) }
        if has(["before and after", "before/after", "before after", "side by side"]) {
            var c = build(ask, [ChainStep(block: .stripLocation)])
            c?.versus = true
            return c
        }
        // Every voice the app has, by the words people use for it (26 Nov: the newer ones were missing here).
        let voiceWords: [(id: String, words: [String])] = [
            ("autotune", ["auto-tune", "autotune", "auto tune", "sing in tune", "singing voice", "make me sing", "make it sing"]),
            ("announcer", ["announcer", "stadium", "commentator", "ringmaster", "boxing ring"]),
            ("radio", ["old radio", "vintage radio", "1940s", "old-time radio", "wireless set"]),
            ("whisper", ["whisper"]),
            ("robot", ["robot"]), ("alien", ["alien"]), ("monster", ["monster"]), ("giant", ["giant"]),
            ("walkie", ["walkie", "radio voice"]), ("ghost", ["ghost", "spooky"]), ("cave", ["cave", "echo voice"]),
            ("baby", ["baby voice", "like a baby"]), ("oldman", ["old man voice", "like an old man", "grandpa voice"]),
            ("underwater", ["underwater"]), ("megaphone", ["megaphone", "loudspeaker"]), ("villain", ["villain", "evil voice"]),
            ("deep", ["deep voice", "low voice"]), ("helium", ["helium", "high voice", "squeaky"]), ("chipmunk", ["chipmunk"]),
        ]
        if let hit = voiceWords.first(where: { has($0.words) })?.id ?? (has(["voice changer", "funny voice", "change my voice", "change the voice"]) ? "chipmunk" : nil) {
            return build(ask, (film ? [ChainStep(block: .videoAudio)] : []) + [ChainStep(block: .voiceChange, settings: ["voice": hit])])
        }
        if has(["sketch", "pencil", "drawing", "cartoon", "comic", "pop art", "black and white", "noir"]) {
            let style = has(["cartoon", "comic"]) ? "comic" : has(["pop art"]) ? "pop" : has(["black and white", "noir"]) ? "noir" : "sketch"
            return build(ask, [ChainStep(block: .artFilter, settings: ["style": style])])
        }
        if has([" gif", "slideshow", "slide show"]), !has(["video", " clip", "movie", "footage"]) {
            // A Live Photo carries a short video; several photos play one after another.
            if has(["live photo"]) { return build(ask, [ChainStep(block: .videoGif)]) }
            var c = build(ask, [ChainStep(block: .stripLocation)])
            c?.gif = true
            return c
        }

        // A recording: write out what was said, then whatever else was asked for.
        if has(["voice memo", "recording", "transcribe", "transcript", "what was said", "speech to text", "audio to text"]) {
            var a: [ChainStep] = has(["video", " clip", "movie", "footage"]) ? [ChainStep(block: .videoAudio)] : []
            a.append(ChainStep(block: .speechText))
            if has(["task", "to-do", "todo", "action item"]) { a.append(ChainStep(block: .actionItems)) }
            else if has(["summar", "key points", "gist"]) { a.append(ChainStep(block: .summarize, settings: ["sentences": "3"])) }
            return build(ask, a)
        }

        // Video jobs come first: a video takes its own steps, never the photo ones.
        if has(["video", " clip", "movie", "footage"]) {
            if has(["caption", "subtitle"]) { return build(ask, [ChainStep(block: .videoCaptions)]) }
            if has([" gif"]) { return build(ask, [ChainStep(block: .videoGif)]) }
            if has(["still", "frame", "thumbnail"]) { return build(ask, [ChainStep(block: .videoStill)]) }
            if has(["audio only", "just the audio", "only the sound", "just the sound", "extract audio", "extract the audio", "as audio", "mp3"]) { return build(ask, [ChainStep(block: .videoAudio)]) }
            var v: [ChainStep] = []
            if has(["trim", "seconds", " secs", "first part", "last part", "cut the"]) {
                let secs = number(near: ["second", "sec"], in: s, before: true) ?? 30
                v.append(ChainStep(block: .videoTrim, settings: ["side": has(["last ", "the end"]) ? "last" : "first", "secs": String(secs)]))
            }
            if has(["rotate", "sideways", "upside down", "right way up"]) {
                v.append(ChainStep(block: .videoRotate, settings: ["turn": has(["upside down"]) ? "flip" : has([" left"]) ? "left" : "right"]))
            }
            if has(["vertical", "portrait", "9:16", " tall", "story", "stories", "reel", "tiktok"]) { v.append(ChainStep(block: .videoVertical)) }
            if has(["mute", "no sound", "without sound", "without its sound", "remove the sound", "remove sound", "silent"]) { v.append(ChainStep(block: .videoMute)) }
            if v.isEmpty || has(["shrink", "smaller", "compress", "reduce", "under ", " mb", " kb", "email", "whatsapp", "send", "size"]) {
                let mb = size(in: s) ?? (has(["whatsapp", "chat"]) ? 16 : 25)
                v.append(ChainStep(block: .videoShrink, settings: ["mb": text(mb)]))
            }
            return build(ask, v)
        }

        // Jobs that start from a PDF (a photo turned into a PDF is handled further down).
        if has(["pdf"]), !has(["photo", "picture", "image", "scan", "screenshot", "receipt", "web page", "webpage", "article", "link", "text to", "form"]) {
            // 28 Nov: "summarize this pdf" built a summary of typed text, with nothing to read the PDF.
            if has(["summar", "gist", "key points", "tl;dr", "tldr"]) { return build(ask, [ChainStep(block: .pdfText), ChainStep(block: .summarize, settings: ["sentences": "3"])]) }
            if has(["translat"]) {
                let to = ChainText.languages.first { s.contains(" " + $0.name.lowercased()) && !s.contains("from " + $0.name.lowercased()) }?.code ?? "en"
                return build(ask, [ChainStep(block: .pdfText), ChainStep(block: .translate, settings: ["to": to])])
            }
            if has(["read aloud", " aloud", "out loud", "read out", "listen", "read it to me"]) { return build(ask, [ChainStep(block: .pdfText), ChainStep(block: .readAloud)]) }
            if has(["words", "text from", "text out", "copy the text", "read the pdf"]) { return build(ask, [ChainStep(block: .pdfText)]) }
            var p: [ChainStep] = []
            let join = has(["merge", "join", "combine", "into one"])
            if join || has(["page ", "pages", "split", "extract"]) { p.append(ChainStep(block: .pdfPages, settings: ["pages": join ? "" : has(["first page"]) ? "1" : PlanReader.pages(s)])) }
            if has(["shrink", "smaller", "compress", "reduce", "under ", " mb", " kb", "email"]) {
                p.append(ChainStep(block: .pdfShrink, settings: ["mb": text(size(in: s) ?? 5)]))
            }
            let marks = has(["watermark", "confidential", "draft"])
            if has(["password", "lock", "protect", "encrypt", "no print", "can't print", "cannot print", "no copy"]) || marks {
                var set = ["password": ""]
                if marks { set["mark"] = has(["draft"]) ? "DRAFT" : "CONFIDENTIAL" }
                if has(["no print", "can't print", "cannot print", "block print", "stop print"]) { set["noprint"] = "1" }
                if has(["no copy", "can't copy", "cannot copy", "block copy", "stop copy"]) { set["nocopy"] = "1" }
                if !has(["password", "lock", "encrypt"]) { set["open"] = "0" }
                p.append(ChainStep(block: .pdfLock, settings: set))
            }
            if !p.isEmpty {
                var c = build(ask, p)
                if join { c?.combine = true }
                return c
            }
        }

        var steps: [ChainStep] = []
        let wantsPhotoInput = has(["photo", "picture", "image", "scan", "screenshot", "snap", "camera", "receipt", "card", "poster", "flyer", "whiteboard", "sign "])

        // Translating: read the words first when a picture is meant.
        if has(["translat"]) {
            let to = ChainText.languages.first { s.contains(" " + $0.name.lowercased()) && !s.contains("from " + $0.name.lowercased()) }?.code ?? "en"
            return build(ask, (wantsPhotoInput || has(["menu"]) ? [ChainStep(block: .readText)] : []) + [ChainStep(block: .translate, settings: ["to": to])])
        }
        // A web page: keep its words, then make a PDF, a summary or an audio file of them.
        if has(["web page", "webpage", "article", "website"]) {
            var w = [ChainStep(block: .pageText)]
            if has(["pdf"]) { w.append(ChainStep(block: .textPdf)) }
            else if has(["summar", "gist", "key points", "shorten"]) { w.append(ChainStep(block: .summarize, settings: ["sentences": "3"])) }
            else if has(["read aloud", "out loud", " aloud", "read out", "listen", "audio"]) { w.append(ChainStep(block: .readAloud)) }
            return build(ask, w)
        }
        if has(["read aloud", " aloud", "read out", "listen to", "text to speech", "audio file"]) {
            return build(ask, (wantsPhotoInput ? [ChainStep(block: .readText)] : []) + [ChainStep(block: .readAloud)])
        }
        // Reading a code (making one is handled below).
        if has(["qr", "barcode"]), has(["read ", "scan ", "what does", "safe", "decode"]), !has(["wifi", "wi-fi", "make ", "create", "turn ", "into a qr", "to qr", "to a qr"]) {
            return build(ask, [ChainStep(block: .readCode)] + (has(["safe", "scam"]) ? [ChainStep(block: .scamCheck)] : []))
        }
        if has(["rewrite", "reword", "rephrase", "more formal", "friendlier", "more polite"]) {
            let style = has(["formal", "polite", "professional"]) ? "formal" : has(["friendl", "warm"]) ? "friendly" : has(["short", "brief"]) ? "short" : "clear"
            return build(ask, [ChainStep(block: .rewrite, settings: ["style": style])])
        }

        // Text-making jobs: they start from a picture of the thing, or from pasted text, so read it first when a picture is meant.
        // "Tidy up this photo" is about the picture, so tidying only means text when text is what is being talked about.
        let textish = has(["text", "notes", "words", "list", "lines", "pasted", "paste"])
        let wantsClean = has(["tidy", "clean up", "clean the", "dedupe", "de-dupe", "duplicate line", "remove duplicates", "extra spaces", "blank lines"]) && (!wantsPhotoInput || textish)
        let textJob: Block? =
            has(["scam", "phishing", "fraud", "is this real", "suspicious"]) ? .scamCheck :
            has(["best deal", "cheapest", "cheaper", "unit price", "per unit", "better value"]) ? .priceCompare :
            has(["tracking", "clean link", "clean the link", "clean my link", "utm"]) ? .cleanLinks :
            has(["wifi", "wi-fi"]) ? .wifiQr :
            has(["qr"]) ? .makeQr :
            has(["receipt", "expense", "invoice"]) ? .pullReceipt :
            has(["business card", "contact", "vcard"]) ? .businessCard :
            has(["calendar", "event", "poster", "flyer", "invite", "appointment"]) ? .calendarEvent :
            has(["remind", "organize my day", "organise my day", "plan my day", "need to do", "things to do", "my to do", "errands", "chores"]) ? .actionItems :
            has(["spreadsheet", "csv", "excel", "table", "columns"]) ? .makeTable :
            has(["links", "urls", "web address", "email address", "phone number"]) ? .pullDetails :
            has(["task", "to-do", "todo", "whiteboard", "action item", "checklist"]) ? .actionItems :
            has(["summar", "tl;dr", "tldr", "shorten", "gist", "key points"]) ? .summarize : nil

        // A running sheet: each receipt becomes one row added to the same list.
        // 4 Dec (Manan, by voice): "scan my photos from the last 24 hours, find the receipts, each receipt as one row in
        // an Excel file named with today's date, then email it" — receipts into rows is the expense sheet, not a table.
        if has(["expense sheet", "expense log", "ledger", "running list", "running sheet", "monthly sheet"])
            || (has(["receipt"]) && has([" rows", "excel", "spreadsheet", " sheet", "csv"])) {
            if wantsPhotoInput || has(["receipt"]) { steps.append(ChainStep(block: .readText)) }
            steps.append(ChainStep(block: .expenseRow))
            steps.append(ChainStep(block: .addToList, settings: ["list": RunningList.defaultName]))
            return build(ask, steps)
        }
        if textJob != nil || wantsClean {
            // A to-do list from what you type needs no photo; a poster or receipt does.
            let needsPhoto = wantsPhotoInput || textJob == .pullReceipt || textJob == .businessCard || (textJob == .calendarEvent && has(["poster", "flyer", "invite", "screenshot", "photo"]))
            if needsPhoto { steps.append(ChainStep(block: .readText)) }
            // Tidying goes first so the next step sees clean text.
            if wantsClean { steps.append(ChainStep(block: .cleanText)) }
            if let job = textJob {
                var st = ChainStep(block: job)
                if job == .summarize { st.settings["sentences"] = number(near: ["sentence", "line", "point"], in: s).map(String.init) ?? "3" }
                steps.append(st)
            }
            return build(ask, steps)
        }

        // Questions about a picture: the answer is words, so nothing else follows.
        if has(["identify", "what is this", "what's this", "what plant", "what bug", "what breed", "what kind of"]) { return build(ask, [ChainStep(block: .identify)]) }
        if has(["describe", "what's in", "what is in", "what does it show"]) { return build(ask, [ChainStep(block: .describe)]) }

        // Picture jobs, in the order that gives the best result.
        if has(["cut out", "cutout", "remove background", "remove the background", "background", "isolate"]) { steps.append(ChainStep(block: .cutout)) }
        if has(["enhance", "sharpen", "improve", "fix the photo", "better quality", "clearer", "brighten"]) { steps.append(ChainStep(block: .enhance)) }
        if has(["blur", "hide", "redact", "private", "anonym", "censor", "personal", "sensitive", "confidential", "identity"]) || said(#"\b(?:cover\w*|remov\w*|without|no|pixel\w*|mask\w*|block\w*|obscur\w*|protect\w*|black out) .{0,16}\bfaces?\b"#) { steps.append(ChainStep(block: .hideSensitive)) }
        if has(["passport", "id photo", "visa photo", "headshot size"]) { steps.append(ChainStep(block: .passportPhoto, settings: ["country": "us"])) }
        if has(["watermark"]) { steps.append(ChainStep(block: .watermark, settings: ["text": "For verification only"])) }
        // Posting a photo, or taking the personal details out of it, also means leaving behind where it was taken.
        let posting = has([" post", "social", "instagram", "facebook", "online", "publicly"])
        if posting || has(["location", "gps", "exif", "metadata", "safe to share", "safe-to-share", "strip", "personal", "sensitive", "confidential"]) { steps.append(ChainStep(block: .stripLocation)) }
        if has(["35x45", "35 x 45", "pixels", "pixel size", " px"]) { steps.append(ChainStep(block: .resizePhoto, settings: ["size": has(["35x45", "35 x 45"]) ? "413x531" : "600x600"])) }
        if has(["png", "heic", "jpg", "jpeg", "convert", "format"]) {
            let f = format(s)
            steps.append(ChainStep(block: .convertImage, settings: ["format": f]))
        }
        if posting || has(["shrink", "smaller", "compress", "reduce", "under ", " mb", " kb", "email", "upload", "size"]) {
            steps.append(ChainStep(block: .shrinkImage, settings: ["mb": text(size(in: s) ?? 2)]))
        }
        // A PDF comes last: it takes whatever the photo has become.
        if has(["pdf"]) { steps.append(ChainStep(block: .photoPdf)) }
        return build(ask, steps)
    }

    private static func build(_ ask: String, _ steps: [ChainStep]) -> Chain? {
        guard !steps.isEmpty else { return nil }
        // Shrinking is always last: it is the step that fixes the final size.
        var ordered = steps.filter { $0.block != .shrinkImage } + steps.filter { $0.block == .shrinkImage }
        // Keep one conversion at most.
        var seenConvert = false
        ordered = ordered.filter { if $0.block == .convertImage { defer { seenConvert = true }; return !seenConvert }; return true }
        var chain = Chain(id: UUID().uuidString, name: "", steps: ordered)
        chain.name = title(from: ask, chain: chain)
        return validated(chain)
    }

    /// A clean name for a described tool: the request without "I want / can you / please", if that is short;
    /// otherwise what the steps do ("Strip location, convert format and make a PDF"). Never a cut-off sentence.
    static func title(from ask: String, chain: Chain) -> String {
        var t = ask.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "\n", with: " ")
        let fillers = ["i want to ", "i want an ", "i want a ", "i want ", "i need to ", "i need an ", "i need a ", "i need ", "i'd like to ", "i would like to ",
                       "can you ", "could you ", "please ", "help me ", "make me ", "tenzy, ", "how do i ", "how to "]
        var changed = true
        while changed {
            changed = false
            for f in fillers where t.lowercased().hasPrefix(f) { t = String(t.dropFirst(f.count)); changed = true }
        }
        t = t.trimmingCharacters(in: CharacterSet(charactersIn: " .!?"))
        if t.lowercased().hasSuffix(" please") { t = String(t.dropLast(7)) }
        let first = t.prefix(1).uppercased() + t.dropFirst()
        if !first.isEmpty, first.count <= 34 { return first }
        let auto = ChainText.autoName(chain)
        if auto.count <= 48 { return auto }
        // Last resort: whole words only, never a word cut in half.
        var out = ""
        for w in first.split(separator: " ") { if (out + " " + w).count > 32 { break }; out += out.isEmpty ? String(w) : " " + w }
        return out.isEmpty ? auto : out
    }

    /// The number written next to a unit word: "under 3 mb" gives 3, "in 2 sentences" gives 2.
    static func number(near units: [String], in s: String, before: Bool = true) -> Int? {
        for u in units {
            guard let r = s.range(of: u) else { continue }
            let head = s[..<r.lowerBound].reversed().drop { $0 == " " }
            let digits = String(head.prefix { $0.isNumber }.reversed())
            if let n = Int(digits), n > 0 { return n }
        }
        return nil
    }

    // MARK: on-device model

    #if canImport(FoundationModels)
    @available(iOS 26.0, *)
    @Generable struct PlannedStep {
        @Guide(description: "Exactly one block id from the list in the instructions") var block: String
        @Guide(description: "Optional single setting value: megabytes for shrinkImage, sentence count for summarize, format for convertImage") var value: String?
    }
    @available(iOS 26.0, *)
    @Generable struct PlannedChain {
        @Guide(description: "A short name for the tool, under 30 characters") var name: String
        @Guide(description: "The steps in order, at most 6", .count(1...6)) var steps: [PlannedStep]
        @Guide(description: "How the result leaves the phone: share, mail, message, or none") var ending: String
        @Guide(description: "Things the person asked for that no block can do, each in a few plain words; empty when everything is covered") var cannotDo: [String]
    }

    @available(iOS 26.0, *)
    private static func modelPlan(_ ask: String) async -> Chain? {
        guard case .available = SystemLanguageModel.default.availability else { return nil }
        // 4 Dec (Manan: "a brain that knows what we can do"): every block with what it actually does, so the model maps the
        // request to real capabilities, picks how it ends, and names honestly anything no block can do.
        let list = Block.allCases.map { "\($0.rawValue): \($0.does) (takes \($0.takes.label), gives \($0.gives.label))" }.joined(separator: "\n")
        let instructions = """
        You design small tools for a phone app by chaining the app's built-in blocks. People describe what they want in \
        everyday words, sometimes long, rambling or with speech-to-text mistakes: work out what they really mean. \
        Use only these block ids; each step must accept what the previous step gives:
        \(list)
        Cover as much of the request as the blocks allow, in the fewest steps. Never invent a block id. If they want the \
        result emailed or texted, set ending to mail or message. List in cannotDo anything they asked for that these \
        blocks cannot do, in plain words.
        """
        // Cloud model first when switched on (better at long, rambling asks), then the phone's own model.
        var planned: PlannedChain? = nil
        for session in AIEngine.bestSessions(instructions: instructions) {
            if let o = await AIEngine.ask(45, { try? await session.respond(to: ask, generating: PlannedChain.self).content }) { planned = o; break }
        }
        guard let out = planned else { return nil }
        var steps: [ChainStep] = []
        for p in out.steps {
            guard let b = Block(rawValue: p.block) else { return nil }
            var st = ChainStep(block: b, settings: Describe.defaults(b))
            switch b {
            case .shrinkImage: st.settings["mb"] = p.value.flatMap(Double.init).map { String($0) } ?? "2"
            case .summarize: st.settings["sentences"] = p.value.flatMap(Int.init).map(String.init) ?? "3"
            case .convertImage: st.settings["format"] = (p.value ?? "JPG").uppercased()
            case .passportPhoto: st.settings["country"] = "us"
            default: break
            }
            steps.append(st)
        }
        guard var c = validated(Chain(id: UUID().uuidString, name: String(out.name.prefix(34)), steps: steps)) else { return nil }
        switch out.ending.lowercased() {
        case "mail", "email": c.finish = ChainFinish(kind: .mail, to: "")
        case "message", "text", "sms": c.finish = ChainFinish(kind: .message, to: "")
        default: c.finish = ending(ask)
        }
        c.schedule = c.schedule ?? timing(ask)
        let gaps = out.cannotDo.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
        await MainActor.run { modelGaps = gaps }
        return c
    }
    #endif
}

/// Makes sense of what was typed before the rules read it: fixes misspelt words it knows and expands short forms, so
/// "shrnk my foto" reads as "shrink my photo". Everything else (numbers, punctuation, words it doesn't know) is left
/// exactly as written. Pure, and the same lists and rules as Android.
enum PlannerWords {
    static let short: [String: String] = ["pic": "photo", "pics": "photos", "img": "image", "foto": "photo", "fotos": "photos", "vid": "video", "vids": "videos", "msg": "message", "pwd": "password"]

    /// Words the rules look for. A typed word close to exactly one of these is taken to be it.
    static let vocab: Set<String> = Set(("""
    remind reminder reminders organize organise errands chores photo photos picture pictures image images scan screenshot camera receipt receipts card poster flyer whiteboard video videos clip movie footage still frame \
    thumbnail audio sound mute silent shrink smaller compress reduce under email whatsapp send size caption captions subtitle subtitles trim seconds rotate sideways \
    upside vertical portrait story stories reel tiktok merge join combine pages page split extract password lock protect encrypt words translate translation webpage \
    article website link links aloud listen speech barcode read safe decode rewrite reword rephrase formal friendlier polite professional scam phishing fraud \
    suspicious deal cheapest cheaper tracking wifi expense expenses invoice business contact contacts vcard calendar event invite appointment spreadsheet excel \
    table columns urls address number numbers task tasks todo checklist action summarize summarise summary shorten gist points tidy clean clear dedupe duplicate \
    duplicates spaces blank lines identify describe cutout background sticker isolate enhance sharpen improve quality clearer brighten blur hide redact private \
    faces anonymous censor passport visa headshot watermark location metadata strip pixels pixel convert format upload voice memo recording transcribe transcript \
    collage personal sensitive confidential identity details data date information post posting social instagram facebook online share remove delete signature \
    sign stamp text notes message messages list pasted paste sheet ledger running monthly return plant breed menu document documents file files kilobyte megabyte \
    sentence sentences letter paragraph essay record quiet crop tall wide turn first last start keep english spanish french german italian portuguese hindi arabic \
    chinese japanese korean russian turkish dutch polish indonesian vietnamese thai ukrainian boomerang reverse backwards motion slowmo speed faster timelapse meme memes stickers emoji emojis mosaic slideshow funny sketch pencil drawing cartoon comic chipmunk helium comparison black white
    """).split(separator: " ").map(String.init))

    /// Ordinary words that sit one letter away from a word above and must never be "corrected" into it.
    static let real: Set<String> = Set("space carton cosmic spend fasten notion store phone strap plane plate price point their there where which about would could should these those other after before every later thing things something anything everything people person month today tomorrow title state place right light night great small large please thanks really always never maybe while without within between through because again being doing going having making taking getting using wants wanted needs needed friend friends family client clients office house school second flame world paper print write writes wrote written podcast novel story stories songs words works working walking talking looking looks either rather better letter bigger wrong round around found sounds hands under mouse horse plant plants lights early daily badly quite quiet white black green brown grandma wife husband brother sister mother father boss landlord teacher lunch dinner months hundred thousand twice third seven eight ebay amazon silence silences shorter longer bright brighter darker lighter larger louder quieter slower older younger thinner lecture picnic birthday wedding daughter doctor customer garden kitchen beach forest mountain river ocean music dance breakfast recipe grocery shopping market travel flight hotel ticket money dollar euros pound salary apartment window floor chair letters colour color colors colours yellow orange purple square circle corner middle center front behind below inside outside fourth fifth begin finish close opened paint printed border shape crown heart smile happy silly angry crazy pretty dirty broken fixed heavy least extra enough double triple whole entire parts piece pieces stick stuck laminate mirror shirt shirts cover covers".split(separator: " ").map(String.init)).union(others)
    /// Real words that stand one slip from a word above and aren't it: "contract" is no contact, "films" are no files. From the commonest words of six
    /// languages, the same list as Android's.
    private static let others: [String] = """
        acciones actin addio aktion alluded arabia auction auctioned auctions audit audited auditing audits backward backyard berichten blanc bland \
        bleed bleeding bleeds blick blink blinked blinking block blocked blocking blocks brachten bread brewed brightest brightly brightness brighton \
        captains captives cared caution cautioned cautious cheater cheaters chiese chinoise cinese cleaner cleaners cleanser cleansing cleared cleaver collagen \
        collapse collapses colleague colleagues college colleges columbus column columnist combing comin companion companions comparaison compares compassion complessa complessi \
        complesso comprise comprises concert concerted concerti concerto concerts conducts congress connects constant constantes constants contains contamos contatos contents \
        contests contexts contract contracted contracting contracts contrast contrasted contrasting contrasts contrats convent converge converse convicts convient convierte couvert \
        covert crean crear dante dealt decade decades decal decide decides delegate delegates delicate depleted descreve detail detalles ditch \
        ditched ditches ditching dokument doucement drafting dragging draining dreaming drowning durch durchs enfance entrance entrances excess excesses expanse \
        expel expensive expresses facet facets facts fades fakes fanny fares fases fastened fates fatter feces fester fieles fills \
        films fines fires fives fixes flames flies formulated foster fostered fostering fosters fotos foyer foyers freud friendlies funky \
        geist germain germanic germany gorman headphones heide hindu hindus imagines improper improv improvise improvised incite indonesia informaciones informatics \
        informational informative informato informazione informazioni italia japonesa japoneses joint joints koran korea lanes latter leder ledge leisten leiter \
        lester letzter letztere letzteres licks liebsten liens lignes likes linen listed lister litter littered lives locating locke lunes \
        lutter marge massage massages menge mensagens mensajes merle meses monies movin nodes noites nomes noses nummer paces pacte \
        paige paints pares parte parted partes pasaporte pases passaporte passaporto passed passeport passes passiert pasta pastures pattes peinture \
        peintures persona personalised personalized personnel peste photons pints pinturas piste pistes plage plages planes planet planets plank planks \
        planned planning plans platt plotting pointe pointing pointless pointy police polishing ponts portait porter portoghese portrays poser posing \
        poter potter pourrait primate primates prints profesional profesionales profession professions profissionais profissional project projected projecting projecto projectos projects \
        prosecuted prosecuting prospect prospects protectors protest protested protesting protests proto provate proyecto proyectos puncture punishing qualify qualifying quantity \
        quilt quite quitting react reacted reacting reacts ready rebel rebels receitas receives recurring reforming regarding remote repel reporting \
        resorting retourne retraite retraites revel revere reversal reverted reward rewarded rewarding rewards reworked rewritten riduce rounding ruining runnin \
        russia russland russlands sacan saeed scant scare scares seize sensibile sequence sequences shade shades shake shakes shale shame \
        shane shapes shards shark sharks sharp sharper sharpness shave sheen sheep sheer shilling shire shore shores shortest shrine \
        shrines shrunk sidewalk sidewalks sientes signatories silenced silencing sketchy skill skilled skills smallest smart snare snickers soares societal \
        sorten sozial soziales space spacex spades spare spares speedy spices spied spill spilled spilling spills stall stalled stalling \
        stalls stark starling starr starred starring stars startled startling starved starving stell stiles stirling stomp stomping stony stores \
        storey storm stormed storming storms stormy straps stricken stricter strides strikers strikes striking stripe strives striving stuart stump \
        stumps summaries suspicion suspicions swamp swamps sweet sweets tablet tablets tackling talks tally tanks teaching teachings thanking tracing \
        trailing training transaction transactions transition transitioned transitioning transitions translating translational trapping trekking tricking trucking turin unload unloaded unloading \
        unser unseres unter vista wards webseite weite whine whyte widen widened widening wilde woods works worlds worms
        """.split(separator: " ").map(String.init)

    /// Words too general to tell one starter from another.
    static let plain: Set<String> = Set("photo photos picture pictures image images text video videos into from with that this your mine make turn want need have please some them then just only also file files thing something anything notes words page pages link links code list sheet".split(separator: " ").map(String.init))

    /// The sentence in lower case with each misspelt word it recognises put right. Nothing else changes.
    static func tidy(_ ask: String) -> String {
        var out = "", word = ""
        for ch in ask.lowercased() {
            if ch >= "a" && ch <= "z" { word.append(ch) } else { out += fix(word); word = ""; out.append(ch) }
        }
        return out + fix(word)
    }

    /// The words of a sentence: runs of letters, lower case.
    static func words(_ text: String) -> [String] {
        text.lowercased().split(whereSeparator: { !($0 >= "a" && $0 <= "z") }).map(String.init)
    }

    /// One word put right: a short form spelt out, or a word of five letters or more that is one slip (two for long
    /// words) away from exactly one known word starting with the same letter. An "-ing", "-ed" or "-s" ending is
    /// tried without it too. Anything else comes back unchanged.
    static func fix(_ w: String) -> String {
        if let full = short[w] { return full }
        if w.count < 5 || vocab.contains(w) || real.contains(w) { return w }
        if let v = nearest(w) { return v }
        for ending in ["ing", "ed", "es", "s"] where w.hasSuffix(ending) && w.count - ending.count >= 5 {
            let stem = String(w.dropLast(ending.count))
            if vocab.contains(stem) { return w }
            if let v = nearest(stem) { return v }
        }
        return w
    }

    private static func nearest(_ w: String) -> String? {
        let reach = w.count >= 8 ? 2 : 1
        var best: String?, bestD = reach + 1, tie = false
        for v in vocab where v.first == w.first && abs(v.count - w.count) <= reach {
            let d = distance(w, v, limit: reach)
            if d < bestD { best = v; bestD = d; tie = false } else if d == bestD && d <= reach { tie = true }
        }
        return tie ? nil : best
    }

    /// How many slips apart two words are: a wrong, missing or extra letter, or two neighbours swapped, each count one.
    /// Anything over `limit` comes back as `limit + 1`.
    static func distance(_ a: String, _ b: String, limit: Int) -> Int {
        let x = Array(a), y = Array(b)
        if abs(x.count - y.count) > limit { return limit + 1 }
        if x.isEmpty { return min(y.count, limit + 1) }
        if y.isEmpty { return min(x.count, limit + 1) }
        var d = Array(repeating: Array(repeating: 0, count: y.count + 1), count: x.count + 1)
        for i in 0...x.count { d[i][0] = i }
        for j in 0...y.count { d[0][j] = j }
        for i in 1...x.count {
            for j in 1...y.count {
                let cost = x[i - 1] == y[j - 1] ? 0 : 1
                d[i][j] = min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if i > 1, j > 1, x[i - 1] == y[j - 2], x[i - 2] == y[j - 1] { d[i][j] = min(d[i][j], d[i - 2][j - 2] + 1) }
            }
        }
        return min(d[x.count][y.count], limit + 1)
    }
}

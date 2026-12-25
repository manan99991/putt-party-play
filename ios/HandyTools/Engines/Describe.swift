import Foundation

/// "Describe it" from the sentence to what is shown. The same as Android's Describe.kt (24 Dec): change them together. Nothing is built, saved or run
/// on a guess: a plan is a numbered list the person agrees to or changes, a step that loses something is asked about when the words don't say which
/// way, and when nothing fits the nearest tools are named. Pure, so the whole of it is tested without a screen.
enum Describe {
    /// One short question; each answer is what its button says and the request it makes.
    struct Ask { let question: String; let first: (String, String); let second: (String, String); var plans: (Plan, Plan)? = nil
        /// Every planned step is one the words may forbid: "Yes: <plan>" and "Keep it as it is" side by side, neither one
        /// highlighted (main, 25 Dec). Nothing runs until one is tapped; "Keep it as it is" closes with nothing done.
        var neutral = false
        /// The steps to look at when the person says they're fine: only a yes shows them.
        var doubt: Plan? = nil }
    /// Steps to look over. `not`: parts left out. `elsewhere`: the tool that does the first of those. `near`: other tools it may have been. `more`: steps
    /// it could have as well, for what was left out.
    struct Plan { var chain: Chain; var sure: Bool; var not: [String] = []; var elsewhere: String? = nil; var unlocks = false; var near: [String] = []; var more: [PlanFill.More] = [] }
    indirect enum Said {
        case ask(Ask)
        case plan(Plan)
        /// A tool of Tenzy's own does it. `steps`: the same from steps, when that may have been meant.
        case own(String, not: [String], near: [String], steps: Plan?)
        /// Nothing does it: what can't be done, the nearest there is, and the step that comes closest as a plan to look at.
        case none(cannot: [String], near: [String], maybe: Plan?)
    }

    /// "Keep the originals" is always done: a tool makes a copy.
    private static let ORIGINALS = "keep the original"
    private static func clean(_ ask: String) -> String { PlannerWords.tidy(PlanReader.english(ask)) }

    static func read(_ said: String) -> Said {
        let ask = PlanKeep.digits(said)
        if let q = question(ask) ?? cutAway(said) { return q }
        var a = ChainPlanner.answer(ask); a.cannot.removeAll { $0.contains(ORIGINALS) }
        let near = NearTools.nearest(ask, 4)
        // "The closest there is" was a plan nobody asked for ("what is the capital of france" read a photo): the nearest tools are named, or nothing.
        if a.cannot.contains(where: { $0.contains("this is the closest") }) { return none(ask, [], near) }
        // A tool that leaves part of it out, when steps do every part: the steps are the plan, and the tool is one tap away.
        if let t = a.tool, !a.cannot.isEmpty, PlanKeep.unclear(ask) == nil, let g = ChainPlanner.guess(ask), g.sure {
            var p = PlanKeep.right(ask, Plan(chain: PlanFill.settings(ask, yours(g.chain, ask)), sure: true)); p.near = [t.id]
            if p.not.isEmpty, PlanKeep.faults(ask, p).isEmpty { p.chain.name = ChainPlanner.called(p.chain); return gate(said, p) }
        }
        if let t = a.tool { return .own(t.id, not: a.cannot, near: Array(near.filter { $0 != t.id }.prefix(2)), steps: nil) }
        if let c0 = a.chain {
            var c = PlanFill.settings(ask, yours(c0, ask)); c.name = ChainPlanner.called(c)
            if let d = doubt(ask, c) { return d }
            let first = Plan(chain: c, sure: a.sure, not: a.cannot, elsewhere: a.elsewhere?.id, unlocks: a.unlocks, near: Array(near.filter { $0 != a.elsewhere?.id }.prefix(2)), more: PlanFill.more(ask, c, a.cannot))
            let plan = PlanKeep.right(ask, first); c = plan.chain
            if PlanKeep.refuses(ask, c) { return none(ask, plan.not, near) }
            if let o = PlanKeep.unclear(ask) {
                return .ask(Ask(question: f("You said “%@”. I can't tell if these steps keep to that. Do you want to see them?", o), first: ("Show me the steps", ask), second: ("Say it another way", ask), doubt: plan))
            }
            // The meaning search is a second opinion: when it's clear about another tool, that comes first and the steps are one tap away.
            // Steps that do every part of it are what was asked for.
            if !a.sure || !plan.not.isEmpty, let r = NearTools.rather(ask, c) { return .own(r, not: [], near: Array(near.filter { $0 != r }.prefix(2)), steps: plan) }
            return gate(said, plan)
        }
        return none(ask, a.cannot, near)
    }
    /// The safety rule (SafetyGate, the same on Android): words that say don't / keep / leave / without… about a step the plan
    /// would do make Tenzy ask once instead of going on. First the plan without the forbidden steps, then the plan as it is,
    /// then "Say it another way". Every choice opens the plan; nothing runs until it is built.
    static func ids(_ c: Chain) -> [String] {
        var out = c.steps.map(\.block.rawValue)
        switch c.finish?.kind { case .mail?: out.append(">email"); case .message?: out.append(">message"); default: break }
        return out
    }
    static func gate(_ said: String, _ plan: Plan) -> Said {
        guard SafetyRules.on else { return .plan(plan) }
        SafetyRules.ready()
        let steps = ids(plan.chain)
        // The full next-update gate (OwnPlan.ask on tenzy-safety-next): the word lists, or the learned "limits or forbids" check when it's on board.
        let limits = SafetyLimits.fired(said, steps)
        guard SafetyGate.shouldAsk(said, steps) || limits else { return .plan(plan) }
        let bad = SafetyGate.blocked(said, steps)
        let name = L(plan.chain.name.isEmpty ? "these steps" : plan.chain.name)
        let q = L("Check this before Tenzy goes on")
        // A not/keep/without word near a planned step's topic (SafetyGate.touches), or the learned check: nothing is highlighted.
        if bad.isEmpty {
            if limits || SafetyLimits.anyFired(said) || SafetyGate.touches(said, steps) { return .ask(Ask(question: q, first: (LF("Yes: %@", name), said), second: ("Keep it as it is", said), plans: (plan, plan), neutral: true)) }
            return .ask(Ask(question: q, first: (LF("Yes: %@", name), said), second: ("Say it another way", said), doubt: plan))
        }
        let named = bad.compactMap { b in Block(rawValue: b).map { L($0.title) } ?? (b == ">email" ? L("Email it") : b == ">message" ? L("Send it as a message") : nil) }.joined(separator: ", ")
        var without = plan
        without.chain.steps.removeAll { bad.contains($0.block.rawValue) }
        if bad.contains(">email") || bad.contains(">message") { without.chain.finish = nil }
        if without.chain.steps.isEmpty {
            return .ask(Ask(question: q, first: (LF("Yes: %@", name), said), second: ("Keep it as it is", said), plans: (plan, plan), neutral: true))
        }
        without.chain.name = ChainPlanner.called(without.chain)
        return .ask(Ask(question: q, first: (LF("Leave out: %@", named), said), second: (LF("Do it all, also: %@", named), said), plans: (without, plan)))
    }

    /// Nothing was read from the words: the nearest tools, and the step whose own examples come closest. Never steps for something else altogether.
    private static func none(_ ask: String, _ cannot: [String], _ near: [String]) -> Said {
        let s = clean(ask), steps = PlanReader.outside(s) || !PlanSaid.hear(s, raw: ask).missing.isEmpty || PlanKeep.unclear(ask) != nil ? nil : PlanFill.closest(ask)
        return .none(cannot: cannot, near: Array(near.prefix(3)), maybe: steps.map { PlanKeep.right(ask, Plan(chain: $0, sure: false, not: cannot, more: PlanFill.more(ask, $0, cannot))) }.flatMap { PlanKeep.refuses(ask, $0.chain) ? nil : $0 })
    }

    /// Words nobody said aren't written on their picture: the plan asks for them. Both sides of a card go on one page as they are.
    private static func yours(_ c0: Chain, _ ask: String) -> Chain {
        let s = clean(ask); var c = c0
        // The size asked for is the PDF's: the photo in it isn't squeezed first and the PDF again.
        let twice = c.steps.contains { $0.block == .pdfShrink } && c.steps.contains { $0.block == .photoPdf }
        c.steps = c.steps.filter { !(twice && $0.block == .shrinkImage) }.map { st in
            guard st.block == .watermark else { return st }
            let t = (st.settings["text"] ?? "").trimmingCharacters(in: .whitespaces)
            if !t.isEmpty, !GUESSED.contains(t) || s.contains(t.lowercased()) { return st }
            if c0.onePage == true, !Rx.of(#"\b(?:watermark\w*|write|stamp\w*|across|words?|name|verification|copy)\b"#).hit(s) { return ChainStep(block: .stripLocation) }
            var n = st; n.settings["text"] = ""; return n
        }
        return c
    }
    private static let GUESSED: Set<String> = ["For verification only", "Sample"]
    /// What only the person can say: a password, the words to write.
    static func waits(_ st: ChainStep) -> Bool {
        func blank(_ k: String) -> Bool { (st.settings[k] ?? "").trimmingCharacters(in: .whitespaces).isEmpty }
        return st.block == .pdfLock && st.settings["open"] != "0" && blank("password") || st.block == .watermark && blank("text")
    }

    private static let SECS = #"(\d+|one|two|three|five|ten|twenty|thirty|few) ?-?(seconds?|secs?|s|minutes?|mins?|min)\b"#
    private static let PAGES = #"pages? (\d+(?: ?(?:-|–|to|,|and|&) ?\d+)*)"#

    /// A plan with a step that locks, cuts or takes something away, beside words that say the reverse or something the step can't do.
    private static func doubt(_ ask: String, _ c: Chain) -> Said? {
        let s = PlannerWords.tidy(PlanReader.english(ask)); let b = c.steps.map { $0.block }
        func has(_ p: String) -> Bool { Rx.of(#"\b(?:\#(p))\b"#).hit(s) }
        if (c.steps.contains { $0.block == .pdfLock && $0.settings["open"] != "0" } && has("without|no|not|open\\w*|never|stop\\w*|nobody|anyone|everyone") && !has("lock\\w*|protect\\w*|encrypt\\w*|add|put|set")) { return .ask(Ask(question: "Should the PDF ask for a password?", first: ("Put a password on it", "put a password on my pdf"), second: ("Take the password off", "take the password off my pdf"))) }
        if (b.contains(Block.stripLocation) && has("show|see|tell|find|what|which|map|know|look up") && has("where|place|location") && !has("hid\\w*|remov\\w*|tak(?:e|ing) (?:out|off)|delet\\w*|strip\\w*|without|off|private|safe\\w*|clean\\w*|share|post")) { return .ask(Ask(question: "What should happen to the place it was taken?", first: ("Take it out of the photo", "remove the location from my photo"), second: ("Look for photos by place", "find photos by where they were taken"))) }
        if (b.contains(Block.videoTrim) && has("middle|between")) { return .own(has("songs?|recordings?|podcasts?|audio|memos?") ? "audioedit" : "video", not: [], near: [has("songs?|recordings?|podcasts?|audio|memos?") ? "video" : "audioedit"], steps: nil) }
        if (b.contains(Block.pdfPages) && c.ends == .pdf && has("as (?:an? )?(?:images?|photos?|pictures?|jpe?gs?|pngs?)|(?:in)?to (?:an? )?(?:images?|photos?|pictures?|jpe?gs?|pngs?)")) { return .own("pdfconvert", not: [], near: ["pdfpages"], steps: nil) }
        // "Take the text off this meme" must never write on it.
        if (b.contains { $0 == Block.meme || $0 == Block.watermark } && has("(?:take|get|remove|erase|delete|wipe|clean) .{0,24}(?:text|words?|writing|caption|watermark)")) { return .none(cannot: ["taking the writing off a photo"], near: ["studio", "meme"], maybe: nil) }
        return nil
    }

    /// "Coupe la dernière minute", "schneide die letzte Minute": cut can mean keep it or take it off, in the other languages too. Asked, like in English.
    private static func cutAway(_ said: String) -> Said? {
        let e = PlanKeep.ends(said); guard e != said, let m = Rx.of(#"\b(first|last) (\d+) seconds\b"#).find(e) else { return nil }
        guard Rx.of(#"(?i)(?<!\p{L})(?:coupe\w*|d[ée]coup\w*|corta\w*|recorta\w*|schneide\w*|taglia\w*)(?!\p{L})|काट|カット|切っ|切り|剪|裁"#).hit(said), Rx.of(#"(?i)v[ií]d[eé]o|film|clip|वीडियो|動画|ビデオ|视频|視頻|影片"#).hit(said),
              !Rx.of(#"(?i)(?<!\p{L})(?:solo|sólo|solamente|seulement|juste|que|nur|só|somente|apenas|soltanto|garde\w*|behalt\w*|tieni|mantenha|quédate|jusqu\w*|auf|bis|hasta|fino|até|weg|heraus|raus|ab|quita\w*|enlève\w*|supprime\w*|elimina\w*)(?!\p{L})|सिर्फ|केवल|だけ|只|保留|残"#).hit(said) else { return nil }
        let part = "\(m[1]) \(m[2]) seconds", start = m[1] == "first"
        return .ask(Ask(question: "Which part do you want to keep?", first: (start ? "Keep only that start" : "Keep only that end", "keep only the \(part) of my video"), second: (start ? "Cut that start off" : "Cut that end off", "cut the \(part) off my video")))
    }

    /// What has to be asked first: words that name something to take away or lock without saying which way.
    static func question(_ ask: String) -> Said? {
        let s = " " + PlannerWords.tidy(PlanReader.english(ask)).trimmingCharacters(in: .whitespaces) + " "
        func has(_ p: String) -> Bool { Rx.of(#"\b(?:\#(p))\b"#).hit(s) }
        // Another language is read job by job, so its small words aren't here to go by: only a request this short is asked about.
        let plain = PlannerWords.tidy(ask).trimmingCharacters(in: .whitespaces) == s.trimmingCharacters(in: .whitespaces) || s.trimmingCharacters(in: .whitespaces).components(separatedBy: " ").count <= 4
        func with(_ m: Rx.Hit, _ by: String) -> String { Rx.of(" {2,}").replace(s.replacingCharacters(in: m.range, with: " " + by + " "), " ").trimmingCharacters(in: .whitespaces) }
        let pdf = has("pdfs?"); let video = has("videos?|clips?|movies?")
        // A password: on or off.
        if (plain && pdf && has("passwords?") && !has("add|put|set|give|protect\\w*|lock\\w*|encrypt\\w*|secur\\w*|with|needs?|use|make|create|choose|change|remov\\w*|take|taking|off|without|no|unlock\\w*|open\\w*|rid|strip\\w*|delet\\w*|drop|lose|clear|forgot\\w*|know|stop|don't|doesn't|asks?|asking|enter|type|typing|crack|break|hide|send|share|zip|free")), let m = Rx.of(#"\b(?:(?:my|the|this|a|an|on|in|for|of|from) )*(?:pdfs? (?:files? )?(?:'s )?passwords?|passwords? (?:(?:on|in|for|of|from|to) )?(?:(?:my|the|this|a) )?pdfs?|passwords?)\b"#).find(s) {
                return .ask(Ask(question: "Should the PDF ask for a password?", first: ("Put a password on it", with(m, "put a password on my pdf")), second: ("Take the password off", with(m, "take the password off my pdf")))) }
        // Pages with a number: kept or taken out.
        if (plain && pdf && !has("keep\\w*|only|just|extract\\w*|save|remov\\w*|delet\\w*|without|except|drop|get rid|leave|skip|lose|discard|erase|turn|rotate|sign\\w*|translate|read|summar\\w*|photos?|pictures?|images?|jpe?gs?|swap|move|crop|copy|text|words?|send|print|share|each|every|number\\w*|blank|reorder|order|open|add|insert|reverse|join|merge|combine|highlight|black|hide|cover|redact|watermark|draw|write|fill")), let m = Rx.of(#"(?:\b(?:split|cut|take|pull|separate|get|grab|pick|chop|divide)\w*(?: out| off)? )?(?:(?:my|the|this|a|an|of|from) )*(?:pdf )?(?:(?:into|at|by|on|out|off) )?(?:the )?\#(PAGES)(?: (?:out|off))?(?: (?:out )?(?:of|from|in|off) (?:(?:my|the|this|a|an) )?pdf)?"#).find(s) {
                let n = m[1]
                // "Split at page 5" makes two of it: that's the pages tool's.
                if (!Rx.of(#"\b(?:at|after|before) (?:the )?page"#).hit(s)) { return .ask(Ask(question: String(format: L("What should happen to page %@?"), n), first: ("Keep only these pages", with(m, "keep only pages \(n) of my pdf")), second: ("Take these pages out", with(m, "delete pages \(n) from my pdf")))) }
            }
        // The start or the end of a video by its length: kept or cut off.
        if (plain && video && !has("keep\\w*|only|just|remov\\w*|delet\\w*|off|down to|to the (?:first|last)|get rid|skip|drop|lose|without|save|stop at|gif|photos?|pictures?|stills?|mute|silence|blur|sound|slow|speed|fade|post|send|share|e-?mail|need|want|make|turn|loop|text|title|caption\\w*|add|put")), let m = Rx.of(#"(?:\b(?:cut|trim|take|clip|chop|crop|split|shorten)\w*(?: out)? )?(?:(?:my|the|this|a|an) )?(?:video |clip |movie )?(?:(?:by|for|at|of|in|to) )?(?:the )?\b(first|last) \#(SECS)(?: (?:out )?(?:of|from|in) (?:(?:my|the|this|a|an) )?(?:video|clip|movie))?"#).find(s) {
                let part = m[1] + " " + m[2] + " " + m[3]
                return .ask(Ask(question: "Which part do you want to keep?", first: (((m[1] == "first" ? "Keep only that start" : "Keep only that end")), with(m, "keep only the \(part) of my video")), second: (((m[1] == "first" ? "Cut that start off" : "Cut that end off")), with(m, "cut the \(part) off my video"))))
            }
        // The sound of a video: gone, or all that is kept.
        if (plain && video && has("sound|audio") && !has("remov\\w*|delet\\w*|mut\\w*|silen\\w*|no|without|off|out|get rid|strip\\w*|drop|lose|keep\\w*|only|just|extract\\w*|save|mp3|m4a|wav|get|grab|pull|rip|convert\\w*|turn|into|as|text|write|add|put|replace\\w*|swap|change|clean\\w*|louder|quieter|better|fix|boost|volume|noise|noisy|bad|low|improve|background|effects?|music|send|share|sync\\w*|kill|less|separate|download|need|want|isolate")), let m = Rx.of(#"(?:\btake (?:the )?)?(?:(?:my|the|this|a|an) )?(?:(?:video|clip|movie)(?:'s| with)? (?:sound|audio)|(?:sound|audio) (?:in|of|on|from|for) (?:(?:my|the|this|a|an) )?(?:video|clip|movie))"#).find(s) {
                return .ask(Ask(question: "What should happen to the sound?", first: ("Take the sound out", with(m, "remove the sound from my video")), second: ("Keep only the sound", with(m, "extract the audio from my video")))) }
        // Faces or plates, named and nothing more.
        if let m = Rx.of(#"^ ?(?:(?:the|all|people's|my|kids?'?) )*(faces?|(?:number |license |licence |car )?plates?)(?: (?:in|on|of|from) (?:(?:my|the|this|these|a) )*(?:photos?|pictures?|images?|selfies?))? ?$"#).find(s) {
            return m[1].contains("plate") ? nil : .ask(Ask(question: "What should happen to the faces?", first: ("Blur the faces", "blur the faces in my photo"), second: ("Put an emoji on them", "put an emoji over the faces in my photo"))) }
        // The place a photo was taken: out, or left in.
        if Rx.of(#"^ ?(?:(?:the|my) )*(?:gps |photo |picture )*(?:locations?|gps|metadata)(?: (?:data|info))?(?: (?:in|on|of|from) (?:(?:my|the|this|these|a) )*(?:photos?|pictures?|images?))? ?$"#).hit(s) {
            return .ask(Ask(question: "What should happen to the place it was taken?", first: ("Take it out of the photo", "remove the location from my photo"), second: ("Look for photos by place", "find photos by where they were taken"))) }
        // A background with no word of what to do to it.
        if Rx.of(#"^ ?(?:(?:the|my) )*(?:(?:photo|picture|image|selfie) )?background(?: (?:in|on|of|from) (?:(?:my|the|this|a) )*(?:photo|picture|image|selfie))? ?$"#).hit(s) {
            return .ask(Ask(question: "What should happen to the background?", first: ("Take it away", "remove the background from my photo"), second: ("Blur it", "blur the background of my photo"))) }
        return nil
    }

    // MARK: the plan in words

    /// One line of the plan. `step`: its place in the tool's steps; nil when it's about all of them together, or how it ends.
    struct Line: Identifiable { let text: String; let step: Int?; let what: What; var id: String { "\(what)\(step ?? -1)" } }
    enum What { case step, together, end, when }

    private static func f(_ s: String, _ a: CVarArg...) -> String { String(format: L(s), arguments: a) }

    /// What one step will do, with which way and how much: a plan that only says "Shrink" hides a guess.
    static func say(_ st: ChainStep) -> String {
        let v = st.settings, words = (v["text"] ?? "").trimmingCharacters(in: .whitespaces); var base: String
        func limit(_ usual: Double) -> String { ChainImage.limitLabel(Double(v["mb"] ?? "") ?? usual) }
        switch st.block {
        case .shrinkImage: base = f("Make the photo smaller than %@", limit(2))
        case .videoShrink: base = f("Make the video smaller than %@", limit(25))
        case .pdfShrink: base = f("Make the PDF smaller than %@", limit(5))
        case .readText: base = L("Read the words in the photo")
        case .pullReceipt: base = L("Find the shop, the day, the items and the total")
        case .expenseRow: base = L("Make one row for each receipt: day, shop, total, tax")
        case .addToList: base = L(v["list"] == "My list" ? "Add it to your list in My sheets" : "Add the rows to your expense sheet")
        case .stamp:
            let m = StampPlan(v["marks"] ?? StampPlan.standard.text).spots.map(\.mark)
            base = L(m == [.date] ? "Put today's date on it" : m.contains(.date) ? "Put your signature and today's date on it" : "Put your signature on it")
        case .cutout: base = L("Cut it out and take the background away")
        case .stripLocation: base = L("Take out where and when it was taken")
        case .convertImage: base = f("Save it as %@", v["format"] ?? "JPG")
        case .resizePhoto: base = f("Make it exactly %@ pixels", (v["size"] ?? "413x531").replacingOccurrences(of: "x", with: " × "))
        case .watermark:
            base = v["date"] == "no" ? (words.isEmpty ? L("Write your words across it") : f("Write “%@” across it", words)) : words.isEmpty ? L("Write your words and today's date across it") : f("Write “%@” and today's date across it", words)
        case .translate: base = f("Translate it into %@", ChainText.languages.first { $0.code == ChainText.languageCode(v["to"]) }.map { L($0.name) } ?? "English")
        case .summarize:
            let n = Int(v["sentences"] ?? "") ?? 3
            base = v["format"] == "bullets" ? f("Sum it up in %@ bullet points", String(n)) : n == 1 ? L("Sum it up in one sentence") : f("Sum it up in %@ sentences", String(n))
        case .pdfLock:
            var what: [String] = []
            if v["open"] != "0" { what.append(L("Lock it: the PDF asks for a password")) }
            if let m = v["mark"], !m.isEmpty { what.append(f("Write “%@” across every page", m)) }
            if v["noprint"] == "1" { what.append(L("Block printing")) }; if v["nocopy"] == "1" { what.append(L("Block copying")) }
            base = what.isEmpty ? L("Lock it: the PDF asks for a password") : what.joined(separator: ". ")
        case .pdfPages: let p = (v["pages"] ?? "").trimmingCharacters(in: .whitespaces); base = p.isEmpty ? L("Keep all the pages") : f("Keep only these pages: %@", p)
        case .videoTrim: let n = v["secs"].flatMap(Int.init) ?? 30; base = f(v["side"] == "last" ? "Keep only the last %@ seconds" : "Keep only the first %@ seconds", String(n))
        case .videoMute: base = L("Take the sound out of the video")
        case .videoAudio: base = L("Keep only the sound, without the picture")
        case .videoRotate: base = L(v["turn"] == "left" ? "Turn it to the left" : v["turn"] == "flip" ? "Turn it upside down" : "Turn it to the right")
        case .videoSpeed: base = f("Change the speed: %@", SpeedRows.words(ChainText.speedRate(v["speed"])))
        // How much of the video it takes is part of what will happen.
        case .videoGif: base = f("Make a GIF of the first %@ seconds", ChainPlanner.text(ChainText.videoGifSecs(v)))
        case .videoCelebrate: base = L(st.block.title); if let t = Celebrate.themes.first(where: { $0.id == v["theme"] }) { base += ": " + L(t.name) }
        case .speechText: base = L(st.block.title); if let l = v["lang"], l != "auto", !l.isEmpty { base += " (" + ChainText.ownLanguageName(l) + ")" }
        case .videoLoop: base = L(v["style"] == "reverse" ? "Play it backwards, as a GIF" : "Play it forwards and back, as a GIF")
        case .artFilter: base = f("Change the look: %@", L(PixelArt.styles.first { $0.id == PixelArt.style(v["style"]) }?.name ?? ""))
        case .voiceChange: base = f("Change the voice: %@", L((ChainText.voices.first { $0.id == v["voice"] } ?? ChainText.voices[0]).name))
        case .rewrite: base = f("Rewrite it: %@", L(ChainText.rewriteStyles.first { $0.id == ChainText.rewriteStyle(v["style"]) }?.name ?? ""))
        case .hideSensitive:
            switch st.covers {
            case "faces": base = L("Cover the faces and leave the writing")
            case "words": base = L("Cover all writing and leave the faces")
            case "all": base = L("Cover faces and all writing")
            default: base = L("Cover faces and numbers, and leave other writing")
            }
        case .emojiFaces: base = f("Put %@ over every face", ChainText.faceEmoji(v["emoji"]))
        case .meme:
            let w = [v["top"], v["bottom"]].compactMap { $0 }.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
            base = w.isEmpty ? L("Write words on it, asked for each time") : f("Write “%@” on it", w.joined(separator: " / "))
        case .passportPhoto: base = f("Make a passport photo: %@", L(PassportPhoto.spec(v["country"]).name))
        case .postTo: base = f("Get it ready for %@", SocialPost.platform(v["platform"] ?? "")?.name ?? L("posting"))
        default: base = L(st.block.title)
        }
        if st.each == true { base += " " + L(st.takes == .pdf ? "on every page" : "line by line") }
        if let r = st.only, !r.isBlank { base += " (" + r.label + ")" }
        return base
    }

    /// What happens to all of them together, if anything.
    private static func together(_ c: Chain) -> String? {
        c.collage == true ? L("Put them all into one picture") : c.gif == true ? L("Play them all as one GIF") : c.versus == true ? L("Put before and after side by side") : c.flipbook == true ? L("Turn them into a flipbook video")
            : c.onePage == true ? L("Put them all on one page") : c.combine == true ? L("Join them into one PDF, in this order") : nil
    }

    static func lines(_ c: Chain) -> [Line] {
        var out: [Line] = []; let joined = together(c)
        // What is done once they're one PDF is said after the joining.
        let at = joined != nil && c.combine == true ? c.steps.firstIndex { $0.block == .pdfShrink || $0.block == .pdfLock } ?? c.steps.count : c.steps.count
        func step(_ i: Int) {
            let st = c.steps[i]
            if c.combine == true, st.block == .photoPdf || st.block == .pdfPages && (st.settings["pages"] ?? "").trimmingCharacters(in: .whitespaces).isEmpty { return }
            out.append(Line(text: say(st), step: i, what: .step))
        }
        for i in 0..<at { step(i) }
        if let joined { out.append(Line(text: joined, step: nil, what: .together)) }
        for i in at..<c.steps.count { step(i) }
        if let e = c.finish, e.kind != .share { out.append(Line(text: L(e.kind == .mail ? "Email it" : e.kind == .message ? "Message it" : "Open it") + (e.recipients.isEmpty ? "" : ": " + e.recipients.joined(separator: ", ")), step: nil, what: .end)) }
        // A time that was said is part of the tool, so it's part of the plan.
        if let w = c.schedule { out.append(Line(text: f("Remind you to run it: %@", w.label(uses24h: ToolSchedules.uses24h)), step: nil, what: .when)) }
        return out
    }

    /// The tool without that line.
    static func without(_ c: Chain, _ l: Line) -> Chain {
        var n = c
        switch l.what {
        case .step: if let i = l.step, n.steps.indices.contains(i) { n.steps.remove(at: i) }
        case .end: n.finish = nil
        case .when: n.schedule = nil
        case .together: n.collage = nil; n.gif = nil; n.versus = nil; n.flipbook = nil; n.onePage = nil; n.combine = nil
        }
        return n
    }
    /// What could stand in that step's place: takes the same thing and gives what the next step needs.
    static func instead(_ c: Chain, _ i: Int) -> [Block] {
        guard c.steps.indices.contains(i) else { return [] }
        return Block.allCases.filter { b in
            guard b != c.steps[i].block, b.unavailable == nil else { return false }
            var n = c; n.steps[i] = ChainStep(block: b); return n.startsWith == c.startsWith && n.works
        }
    }

    /// What a step starts with when nothing was said about it.
    static func defaults(_ b: Block) -> [String: String] {
        switch b {
        case Block.shrinkImage: return ["mb": "2"]
        case Block.summarize: return ["sentences": "3"]
        case Block.convertImage: return ["format": "JPG"]
        case Block.watermark: return ["text": "For verification only"]
        case Block.stamp: return ["marks": StampPlan.standard.text]
        case Block.returnBy: return ["days": "30"]
        case Block.videoShrink: return ["mb": "25"]
        case Block.resizePhoto: return ["size": "413x531"]
        case Block.addToList: return ["list": RunningList.defaultName]
        case Block.chatLink: return ["cc": ChainText.callingCode(region: Locale.current.region?.identifier)]
        case Block.passportPhoto: return ["country": "us"]
        case Block.videoTrim: return ["side": "first", "secs": "30"]
        case Block.videoRotate: return ["turn": "right"]
        case Block.translate: return ["to": "en"]
        case Block.rewrite: return ["style": "clear"]
        case Block.pdfShrink: return ["mb": "5"]
        case Block.pdfLock: return ["password": ""]
        case Block.pdfPages: return ["pages": ""]
        case Block.emojiFaces: return ["emoji": ChainText.faceEmojis[0]]
        case Block.meme: return ["top": "", "bottom": ""]
        case Block.videoSpeed: return ["speed": "slow"]
        case Block.videoLoop: return ["style": "snap"]
        case Block.artFilter: return ["style": "sketch"]
        case Block.voiceChange: return ["voice": "chipmunk"]
        case Block.postTo: return ["platform": "tiktok"]
        case Block.videoCelebrate: return ["theme": "", "text": ""]
        default: return [:]
        }
    }
}

extension Chain {
    /// What comes out of the last step.
    var ends: ChainKind? { steps.isEmpty ? nil : steps.reduce(startsWith ?? .image) { k, s in s.gives(from: k) ?? s.block.gives } }
}

/// The learned "limits or forbids something" check (OwnPlan.ask = word lists OR this), set by SafetyReader once the reader has loaded. `check`: what it
/// says is limited touches this plan. `any`: it fired at all (then nothing on the question page is highlighted). nil: the word lists alone decide.
enum SafetyLimits {
    nonisolated(unsafe) static var check: ((String, [String]) -> Bool)?
    nonisolated(unsafe) static var any: ((String) -> Bool)?
    /// Search ranks tools and never asks anything: it reads without the reader (it would cost a moment a keystroke).
    @TaskLocal static var off = false
    static func fired(_ words: String, _ steps: [String]) -> Bool { off ? false : check?(words, steps) ?? false }
    static func anyFired(_ words: String) -> Bool { off ? false : any?(words) ?? false }
}

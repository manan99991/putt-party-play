import Foundation

/// What a person wants when they type or say something, with the thing in hand as part of the meaning ("make this a doc", "how much each for 4").
/// One decision for every box where words go in (docs/UNDERSTAND.md, "What they want"). The trained sentence reader plugs in as `Wish.reader`;
/// until it's there, or when it isn't sure, the rules below answer behind the same door.
struct Wish: Sendable {
    enum Want: String, Sendable { case `do`, open, build, find, ask, unclear }
    var want: Want = .unclear
    /// The jobs that were meant, best first ("tool-…", "chain-…", "word"). Empty: none was.
    var jobs: [String] = []
    /// Sure: do it now. Not sure: ask which one.
    var sure = false
    /// What was asked that Tenzy can't do, in the person's own words.
    var cannot: [String] = []
    /// The answer itself, when it was a small question ("what is 18% of 64").
    var answer: String?
    /// Several steps at once ("make it a PDF and lock it").
    var plan: Chain?
}

/// The form agreed with the trained reader. It sees the sentence and what the thing is, never what the thing says.
protocol SentenceReader: Sendable { func read(_ words: String, held: Wish.Held) -> Wish.Heard? }

extension Wish {
    /// What the reader is told about the thing in hand.
    struct Held: Sendable, Equatable { var kind = "none", count = "1"; var shows: [String] = [] }
    /// What the reader answers: what is wanted, how sure of each job (0...1), what must not happen, and the values as places in the sentence.
    struct Heard: Sendable {
        var want: Want; var wantChance = 0.0
        var start: String?
        var jobs: [(id: String, chance: Double, order: Int)] = []
        var mustNot: [String] = []
        /// "none" from the reader: Tenzy has nothing for it.
        var nothing = false
        var values: [(kind: String, range: Range<Int>)] = []
        /// Up to three ways to do it, best first: step names in order (videoMute, pdfLock…), "tool-…" for a whole tool, send-mail, send-message, send-whatsapp.
        var plans: [[String]] = []
        /// How sure it is of the first plan as a whole. wantChance only says how sure it is of the kind of wish: nothing is ever started on that alone.
        var planChance = 0.0
        /// The same plans as real chains, values filled in, in the same order; nil where a step isn't on this phone.
        var chains: [Chain?] = []
        /// Every tool, sorted, for the search box.
        var scores: [(id: String, chance: Double)] = []
    }
    /// The one place where the rules and the trained reader are weighed. The reader never decides by itself. Until its own part is in (tenzy-own-reader),
    /// what the rules say stands.
    /// `asked`: the words are a question about the thing.
    static func settle(_ rules: Wish, _ heard: Heard, offered: [String], asked: Bool) -> Wish { rules }
    /// The trained reader, once it's in the app.
    nonisolated(unsafe) static var reader: (any SentenceReader)?

    static func held(_ a: WhatIsIt.Answer?, count: Int = 1) -> Held {
        guard let a else { return Held() }
        let kind: String
        switch a.type {
        case .photo, .gif: kind = a.marks.contains(.screenshot) ? "screenshot" : "photo"
        case .video: kind = "video"; case .audio: kind = "audio"; case .pdf: kind = "pdf"; case .sheet: kind = "sheet"; case .word: kind = "word"; case .zip: kind = "zip"
        case .link: kind = "link"; case .contact: kind = "contact"; case .text, .web, .email, .event: kind = "text"; case .slides, .book, .other: kind = "other"
        }
        return Held(kind: kind, count: count == 1 ? "1" : count <= 5 ? "2-5" : "more", shows: a.forReader)
    }

    // MARK: with a thing in hand

    /// `offered`: every job this thing can go to, the ones that fit it best first.
    static func read(_ raw: String, file a: WhatIsIt.Answer, kind: ChainKind, offered: [String], count: Int = 1) -> Wish {
        let words = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !words.isEmpty else { return Wish() }
        let rules = byRules(words, kind: kind, offered: offered)
        return reader?.read(words, held: held(a, count: count)).map { settle(rules, $0, offered: offered, asked: question(words)) } ?? rules
    }
    private static func byRules(_ words: String, kind: ChainKind, offered: [String]) -> Wish {
        let said = PlannerWords.tidy(PlanReader.english(words)).lowercased()
        // Only looking: "open it", "view".
        if Rx.of(#"^\W*(?:please |just |can you |let me )*(?:open|view|show|see|look at|play|watch|preview)(?: me)?(?: it| this| that| the \w+| file)*\W*(?:please)?\W*$"#).hit(said) { return Wish(want: .open, sure: true) }
        if standing(said) { return Wish(want: .build) }
        if let q = QuickAnswer.answer(words) { return Wish(want: .ask, sure: true, answer: q.line) }

        let ranked = rank(words, offered)
        // A size, two jobs at once: what the planner builds from it runs on this very thing.
        let answer = ChainPlanner.answer(withNoun(said, kind))
        if !asks(said), let c = answer.chain, answer.sure, answer.cannot.isEmpty, c.problem(starting: kind) == nil, c.unavailable == nil, c.steps.count > 1 || c.steps.first?.settings.isEmpty == false && (ranked.first?.score ?? 0) < sure {
            return Wish(want: .do, jobs: ranked.prefix(2).map(\.id), sure: true, plan: c)
        }
        let beyond = !PlanComplete.beyond(" " + said + " ").isEmpty
        guard let best = ranked.first, best.score >= (beyond ? sure : near) else {
            // Nothing here does it. Said plainly when it was an order; when it was only a word or two, the page asks again.
            // Never empty-handed: the two likeliest jobs, then "Tell me more". "Can't" only when it really is outside.
            let outside = PlanReader.outside(said) || beyond
            var two = ranked.filter { $0.score > 0 }.prefix(2).map(\.id)
            for id in offered where two.count < 2 && !two.contains(id) { two.append(id) }
            return Wish(want: .unclear, jobs: two, cannot: outside ? [words] : [])
        }
        let second = ranked.count > 1 ? ranked[1].score : 0
        return Wish(want: .do, jobs: ranked.prefix(3).filter { $0.score >= best.score * 0.55 }.map(\.id), sure: best.score >= sure && best.score - second >= 0.12 && (answers.contains(best.id) || !asks(said)))
    }

    /// "Every time…", "a tool that…": something to keep, not something to do once.
    static func standing(_ s: String) -> Bool {
        Rx.of(#"^\W*(?:every ?time|whenever|each time|always|from now on)\b|\b(?:make|build|create|want|need) (?:me )?(?:a |an |my own )(?:\w+ )?(?:tool|helper|shortcut|automation)\b|\bbuild me\b"#).hit(s)
    }

    // MARK: with nothing in hand

    /// "Open the translate tool" → "translate": what is looked for among the tools' names.
    static func named(_ raw: String) -> String {
        let s = Rx.of(#"(?i)^\W*(?:please )?(?:open|launch|start|go to|take me to)\b(?: the| my| a)?|\b(?:tool|app|page|helper)\W*$"#).replace(raw, " ").trimmingCharacters(in: .whitespaces)
        return s.isEmpty ? raw : s
    }
    /// Home's box. `tools`: what the search finds for the words, best first, already sorted by meaning.
    static func read(_ raw: String, tools: [String]) -> Wish {
        let words = raw.trimmingCharacters(in: .whitespacesAndNewlines); guard !words.isEmpty else { return Wish() }
        let rules = byRules(words, tools: tools)
        return reader?.read(words, held: Held()).map { settle(rules, $0, offered: [], asked: question(words)) } ?? rules
    }
    private static func byRules(_ words: String, tools: [String]) -> Wish {
        let s = PlannerWords.tidy(PlanReader.english(words)).lowercased()
        if ReminderWords.isReminder(words) || standing(s) { return Wish(want: .build, sure: true) }
        if let q = QuickAnswer.answer(words) { return Wish(want: .ask, sure: true, answer: q.line) }
        // Something of theirs: "where are my …", "find the … of my …", "the … I signed last week", "how much did I spend".
        if Rx.of(#"\b(?:where(?:'s| is| are)|find|show me|look for|which)\b.*\b(?:my|i)\b|\b(?:how much|how many|what|when) did i\b|\bi (?:signed|scanned|saved|made|sent|took|recorded)\b"#).hit(s) {
            // "Find my subscriptions", "find duplicate photos": a tool's own job, said the way that tool is known.
            let made = Rx.of(#"\b(?:i|we) (?:signed|scanned|saved|made|sent|took|recorded|bought|paid)\b"#).hit(s)
            if !made, let t = NearTools.ranked(words).first, t.1 >= 0.75, t.0 != "askstuff", t.0 != "memory" { return Wish(want: .open, jobs: ["tool-" + t.0]) }
            return Wish(want: .find)
        }
        if Rx.of(#"^\W*(?:open|launch|start|go to|take me to)\b"#).hit(s), !tools.isEmpty { return Wish(want: .open, jobs: tools, sure: true) }
        if Rx.of(#"^\W*(?:should|why|who|when|is it|are there|do i|does|what is|what are|how (?:do|does|many|much|long))\b"#).hit(s) { return Wish(want: .ask, jobs: tools) }
        // One or two words name a tool; a whole sentence asks for steps.
        if !tools.isEmpty, s.split(separator: " ").count <= 3 { return Wish(want: .open, jobs: tools) }
        // Never empty-handed: the two nearest tools, and the page asks for more.
        let near = tools.isEmpty ? NearTools.ranked(words).prefix(2).map { "tool-" + $0.0 } : tools
        return Wish(want: tools.isEmpty ? .unclear : .build, jobs: Array(near))
    }

    // MARK: which job

    static let sure = 0.62, near = 0.34

    /// "make this a doc" about a photo is "make this photo a doc" to the planner.
    static func withNoun(_ s: String, _ kind: ChainKind) -> String {
        let noun: String
        switch kind { case .image, .photoFile: noun = "photo"; case .video: noun = "video"; case .audio: noun = "recording"; case .pdf: noun = "pdf"; case .text: noun = "text"; case .file: noun = "file" }
        if Rx.of("\\b" + noun).hit(s) { return s }
        if let r = s.range(of: #"\b(?:it|this|that|this file|the file)\b"#, options: .regularExpression) { return s.replacingCharacters(in: r, with: "this " + noun) }
        return s + " " + noun
    }

    /// What people say for jobs on a thing they're holding, beside each tool's own sentences (NearTools.said). A few examples each: the scorer compares, it doesn't look up. None is a sentence of the test set (.github/what-lab/set/wishes.tsv).
    static let said: [String: [String]] = [
        "tool-meme": ["write the date on the photo", "stamp the date on it", "put today's date in the corner"],
        "word": ["convert to word", "turn it into a word document", "docx", "a doc I can edit", "a word file I can type in", "microsoft word"],
        "tool-audioedit": ["speed up the recording", "make the recording faster", "play it faster", "speed up the audio"], "tool-pdfannotate": ["logo on every page", "put my logo on each page", "stamp every page"],
        "tool-scan": ["save as pdf", "a pdf of it", "pdf please", "a pdf from these photos", "these pictures as one pdf", "a4 pages", "just a pdf, no compressing", "pdf without compressing", "screenshots into a pdf", "turn the screenshots into one pdf", "make it a4", "a4 size", "print size pages"],
        "tool-billsplit": ["divide it by 3 people", "split it evenly", "share the cost between us", "everyone's part", "what each of us pays", "each person's part"],
        "tool-warranty": ["when can I return it", "keep it for the guarantee"],
        "chain-receipt-run": ["log this expense", "add it to my spending"],
        "chain-return-by": ["last day to return", "warn me before the return window closes"],
        "chain-poster-to-event": ["save the date", "make it an event", "into my calendar app"],
        "chain-own-text-event": ["save the date", "make it an event", "into my calendar app"],
        "tool-datagrab": ["rows and columns I can edit", "csv of it"],
        "chain-photo-words": ["copy the words", "get the text", "write out the text", "text out of the picture"],
        "chain-photo-listen": ["read it aloud", "say it out loud", "speak it", "read aloud"], "chain-pdf-listen": ["read it aloud", "listen to it", "speak it", "read aloud"],
        "chain-pdf-summary": ["summary", "the main points", "too long to read", "short version"], "chain-short-summary": ["summary", "the main points", "short version"],
        "chain-pdf-email": ["shrink and email it", "mail it smaller"],
        "tool-menu": ["dishes safe for my allergy"],
        "tool-cards": ["save the number", "keep this contact", "new contact"],
        "tool-pdfform": ["fill it out", "type my answers on it", "complete the form"], "tool-pdfsign": ["sign here", "my signature on it", "add the date", "date it", "put today's date on the page"],
        "tool-terms": ["any catch", "what does the small print mean"], "tool-pdfpages": ["keep the first page", "take out page 3", "drop the last page", "keep just the first page", "pages in reverse order", "flip the page order", "put the last page first", "reverse the pages", "reverse the page order", "last page first", "put the pages in the other order", "flip the order of the pages", "rotate the pages", "turn the page the right way up", "rotate page 2"],
        "tool-pdfprotect": ["lock it", "lock it with a code"], "tool-pdfsearchable": ["find words inside the scan", "search the text of a scan"], "tool-pdfredact": ["cover private parts"],
        "tool-parksign": ["how long can I stay", "am I allowed to stop here"], "tool-medreminder": ["tell me when the next pill is due", "dose times", "remind me when to take my pills"],
        "tool-shield": ["is it fake", "looks fake", "is it safe to answer", "is this email a scam", "scam email", "is this a scam", "phishing"], "tool-vault": ["keep it private", "keep it where nobody sees it"],
        "tool-scrub": ["hide my address", "cover the face", "location off"], "tool-sticker": [],
        "tool-studio": ["cut the background away", "brighter", "nicer", "make the colours pop", "make the colors pop", "more vivid colours", "punchier colours"], "tool-identify": ["tell me the name of it", "what is this bug", "what insect is this", "what kind of bug is it", "what is this"],
        "tool-fitit": ["make it smaller", "less megabytes", "small enough to send", "make the gif smaller", "shrink the gif", "keep the original and send a smaller copy", "a smaller copy to send"],
        "tool-formatfix": ["change the format", "save as jpg", "another format", "jpeg please"],
        "chain-reel-captions": ["add subtitles", "words on the screen as they talk", "subtitles"], "tool-meetingnotes": ["who said what", "type up what they say"],
        "tool-audioconvert": ["the audio only", "only the audio", "wav please"], "tool-video": ["trim it", "slow it down", "shorten the clip", "loop it", "play it faster", "reverse it", "slow motion", "rotate the video", "turn the video sideways", "the video is upside down"],
        "tool-post": ["make it fit instagram", "for my reel", "ready for instagram", "make a reel", "for my story"], "tool-ringtone": ["use it when people call", "make it my ringtone", "ringtone from this", "set as ringtone"], "tool-audioclean": ["make the voice clearer", "you can't hear them well", "hiss in the background"],
        "voices": ["change the voice", "deeper voice", "a deeper voice", "sound like someone else", "sound like a chipmunk", "a funny voice", "change my voice", "make my voice deeper", "robot voice", "change the voice in the recording", "make me sound like a robot"], "chain-memo-to-notes": ["as text"],
        "tool-textstudio": ["fix the spelling", "answer them", "friendlier wording", "a shorter version", "make it more professional", "rewrite it more professional", "sound more professional", "summary in 5 points", "five bullet points", "summarise it in points"], "tool-translate": ["translate it", "in my language", "what language is it"],
        "chain-text-to-qr": ["a code people can scan"], "tool-qrwifi": ["scan the code", "wifi password from the sign", "join the wifi on this sign", "connect to this wifi"], "tool-planner": ["make a list of it", "to do list out of it"], "chain-whiteboard-email": ["send the tasks to my mail"],
        "tool-animate": ["make it move", "make a video of it"], "tool-collage": ["put them together", "side by side", "put them in a grid", "several in one picture", "make a collage", "a collage of these", "collage", "one picture of all of them", "combine the photos into one", "eine collage", "mach eine collage", "fotos zusammen in ein bild", "colagem", "faz uma colagem", "juntar as fotos numa imagem", "fotomontagem"], "tool-zipmaker": ["zip it"]]

    private struct Line { let id: String; let words: Set<String>; let pairs: Set<String> }
    private static func pairs(_ w: [String]) -> Set<String> { Set(zip(w, w.dropFirst()).map { $0 + " " + $1 }) }
    private static let lines: [Line] = {
        var out: [Line] = []
        func add(_ id: String, _ s: String) { let w = Wish.words(s); if !w.isEmpty { out.append(Line(id: id, words: Set(w), pairs: pairs(w))) } }
        for (t, l) in NearTools.said.sorted(by: { $0.key < $1.key }) { for s in l { add("tool-" + t, s) } }
        for (t, l) in said.sorted(by: { $0.key < $1.key }) { for s in l { add(t, s) } }
        for c in ChainTemplates.all { add("chain-" + c.id, c.name) }
        return out
    }()
    private static let weight: [String: Double] = {
        var m: [String: Set<String>] = [:]; for l in lines { for w in l.words { m[w, default: []].insert(l.id) } }
        let all = Double(Set(lines.map(\.id)).count)
        return m.mapValues { 0.35 + log(1 + all / Double($0.count)) }
    }()
    /// Every language Tenzy translates into, by its name in each of the app's nine languages, as the phone itself writes them ("auf Deutsch", "en español", "英語で").
    private static let tongues: Set<String> = Set(["en", "es", "fr", "de", "it", "pt", "hi", "ja", "zh"].flatMap { l in ChainText.languages.compactMap { Locale(identifier: l).localizedString(forLanguageCode: $0.code)?.lowercased() } }.filter { ($0.count >= 5 || $0.unicodeScalars.contains { $0.value > 0x24F }) && !$0.contains("(") })
    private static func names(_ raw: String) -> Bool {
        let s = raw.lowercased(); if s.contains(where: { ($0.unicodeScalars.first?.value ?? 0) > 0x2E80 }) { return tongues.contains { ($0.unicodeScalars.first?.value ?? 0) > 0x2E80 && s.contains($0) } }
        return s.split { !$0.isLetter && !$0.unicodeScalars.contains { $0.properties.generalCategory == .nonspacingMark || $0.properties.generalCategory == .spacingMark } }.contains { tongues.contains(String($0)) }
    }
    private static func length(_ s: String) -> Bool { Rx.of(#"\b\d+ ?(?:s|secs?|seconds?|mins?|minutes?)\b|\b\d+:\d\d\b"#).hit(s) }
    /// Jobs that answer a question about the thing. Any other job is offered, never started, when what was said is a question: "is this ok to sign" must not open the signing page.
    static let answers: Set<String> = ["tool-shield", "tool-terms", "tool-identify", "tool-parksign", "tool-billsplit", "tool-menu", "tool-pricecheck", "tool-fixit", "tool-thinking", "tool-qrwifi", "chain-photo-words", "chain-photo-listen", "chain-pdf-summary", "tool-translate"]
    static func question(_ words: String) -> Bool { asks(PlannerWords.tidy(PlanReader.english(words)).lowercased()) || words.contains("？") }
    private static func asks(_ s: String) -> Bool { s.contains("?") || Rx.of(#"^\W*(?:is|are|am|do|does|did|should|what|who|why|when|where|which|how|will|would)\b"#).hit(s) }
    /// The words that carry it. When every word is a small one ("what is this", "is it real"), they're all kept.
    static func words(_ s: String) -> [String] {
        let w = NearTools.words(s)
        return w.isEmpty ? s.lowercased().split { !$0.isLetter && !$0.isNumber }.map(String.init) : w
    }
    /// The offered jobs scored against the words. A job that fits the thing itself starts a little ahead, so "remind me about this" on a poster is the calendar.
    static func rank(_ raw: String, _ offered: [String]) -> [(id: String, score: Double)] {
        let q = words(PlannerWords.tidy(PlanReader.english(raw))); guard !q.isEmpty else { return [] }
        let set = Set(q), two = pairs(q), can = Set(offered); func w(_ x: String) -> Double { let v = weight[x] ?? 1.8; return v * v }
        let own = set.reduce(0) { $0 + w($1) }.squareRoot(); var best: [String: Double] = [:]
        for l in lines where can.contains(l.id) {
            let hit = l.words.intersection(set); if hit.isEmpty { continue }
            let score = hit.reduce(0) { $0 + w($1) } / (own * l.words.reduce(0) { $0 + w($1) }.squareRoot()) + 0.12 * Double(l.pairs.intersection(two).count)
            best[l.id] = best[l.id].map { max($0, score) + 0.08 * min($0, score) } ?? score
        }
        let place = Dictionary(offered.enumerated().map { ($1, $0) }, uniquingKeysWith: min)
        // A value in the sentence says what it's for: a language, a size, a time, page numbers.
        let said = PlannerWords.tidy(PlanReader.english(raw)).lowercased()
        for (id, there) in [("tool-translate", PlanReader.language(said) != nil || names(raw)), ("tool-fitit", !ChainPlanner.sizes(in: said).isEmpty), ("tool-video", length(said)), ("tool-audioedit", length(said)), ("tool-pdfpages", Rx.of(#"\bpages? \d|\b\d+(?:st|nd|rd|th)? page\b"#).hit(said))] where there && can.contains(id) { best[id, default: 0] += 0.4 }
        return best.map { (id: $0.key, score: $0.value + 0.25 * max(0, 1 - Double(place[$0.key] ?? 9) / 8)) }.sorted { $0.score != $1.score ? $0.score > $1.score : $0.id < $1.id }
    }
}

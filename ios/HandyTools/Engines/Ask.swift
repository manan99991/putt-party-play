import Foundation

/// One way of understanding a request, for Home's search box and for "Describe it / Build your own" alike (25 Dec, Manan: "our prompt should
/// understand all the tools that are available … pick up exactly what the user is asking for, and suggest: based on what you're asking for,
/// this is what we can offer"). Search and Describe used to rank on their own and could disagree; now both take their first answer from here.
///
/// Every tool is weighed, plus every ready-made and saved tool (`flows`):
///  1. Describe.read — the rules engine, with the safety rule (SafetyGate) in front. When it names a tool, that tool leads.
///  2. NearTools — whole sentences people say for each tool (meaning, any wording, polite or terse).
///  3. MeaningSearch — words, families, typos and words close in meaning.
/// The three are fused by rank (a tool near the top of two of them beats one loud word in one). Other languages are read in English first
/// (PlanReader.english), so all nine languages land on the same tool. An on-phone model may reorder the top few (PlanModel); it never adds one.
/// The same as Android's Ask.kt: change them together.
enum Ask {
    struct Pick: Equatable {
        enum Kind: Equatable { case tool, flow, steps }
        let id: String
        let kind: Kind
        let score: Double
    }
    struct Answer {
        /// The best answer: a tool, a saved/ready-made tool, or the steps Describe lined up.
        var best: Pick?
        /// Two or three others worth one tap.
        var others: [Pick]
        /// What Describe read (the plan, the question, the tool or nothing), for the result page.
        var said: Describe.Said
        /// The best tool alone (no steps): what search shows first.
        var topTool: String? { ([best].compactMap { $0 } + others).first { $0.kind == .tool }?.id }
        /// What the Describe page shows: what the rules read, with Ask's first tool in front where Ask put a tool first, so the page and search
        /// name the same tool. Steps the rules lined up stay one tap away.
        var shown: Describe.Said {
            guard let b = best, b.kind == .tool else { return said }
            let rest = others.filter { $0.kind == .tool && $0.id != b.id }.map(\.id)
            switch said {
            case .own(let id, _, _, let steps): return id == b.id ? said : .own(b.id, not: [], near: Array(([id] + rest).prefix(3)), steps: steps)
            case .plan(let p): return .own(b.id, not: [], near: Array(rest.prefix(2)), steps: p)
            case .none(let cannot, _, let maybe): return .none(cannot: cannot, near: Array(([b.id] + rest).prefix(3)), maybe: maybe)
            // A question about steps for something else ("ingrandire la scritta piccola" asked about shrinking a photo): the tool it was.
            case .ask(let q):
                let qs = [q.plans?.0, q.plans?.1, q.doubt].compactMap { $0 }.flatMap { $0.chain.steps }
                return !qs.contains(where: { NearTools.homes($0.block).contains(b.id) }) && b.score >= W_RULES ? .own(b.id, not: [], near: Array(rest.prefix(2)), steps: nil) : said
            }
        }
    }

    /// Rank-fusion weights: the rules engine knows a tool for sure, the sentences know meaning, the words know names.
    private static let W_RULES = 3.0, W_NEAR = 1.6, W_WORDS = 1.0, K = 2.0, SPOT = 0.8, EXACT = 1.2

    /// What Tenzy can do for `request`. `docs`: what search knows of each tool and flow; `related`: the phone's word model.
    /// `offered`: only these tools count (the jobs that suit a file in hand, for "What now?"); nil weighs every tool.
    @MainActor static func understand(_ request0: String, flows: [Chain] = [], offered: Set<String>? = nil, related: (String) -> [(String, Double)] = { _ in [] }) -> Answer {
        let request = english(request0)
        let said = Describe.read(request)
        let tools = Set(TOOLS.map(\.id)).intersection(offered ?? Set(TOOLS.map(\.id)))
        var score: [String: Double] = [:], kind: [String: Pick.Kind] = [:]
        func add(_ id: String, _ k: Pick.Kind, _ rank: Int, _ w: Double) {
            score[id, default: 0] += w / (K + Double(rank)); if kind[id] == nil { kind[id] = k }
        }
        // 1. the rules engine
        var planned = false
        // Almost word for word what people say for one tool ("turn on the torch", "put text on a picture"): that beats a rule's guess about other words.
        let close = Array(NearTools.ranked(request).prefix(3))
        let cw = concepts(request0), named = cw.isEmpty ? [] : Array(NearTools.ranked(cw).prefix(3))
        let spotted = (close + named).filter { $0.1 >= SPOT && tools.contains($0.0) }.max { $0.1 < $1.1 }
        let spot = spotted?.0
        // Word for word with its pairs ("put text on a picture"): strong enough to beat even a sure plan about other words.
        let exact = (spotted?.1 ?? 0) >= EXACT
        switch said {
        case .own(let id, _, let near, _):
            if tools.contains(id) { add(id, .tool, 0, spot != nil && !close.contains { $0.0 == id } ? W_RULES * 0.5 : W_RULES * 2) }
            for (i, n) in near.enumerated() where tools.contains(n) { add(n, .tool, i + 1, W_RULES * 0.5) }
        case .plan(let p):
            planned = !p.chain.steps.isEmpty && (p.sure && !exact || (spot.map { t in p.chain.steps.contains { NearTools.homes($0.block).contains(t) } } ?? true))
            for (i, n) in p.near.enumerated() where tools.contains(n) { add(n, .tool, i + 1, W_RULES * 0.4) }
        case .ask(let q):
            planned = (q.doubt ?? q.plans?.0).map { !$0.chain.steps.isEmpty } ?? false
        case .none(_, let near, _):
            for (i, n) in near.enumerated() where tools.contains(n) { add(n, .tool, i, W_RULES * 0.6) }
        }
        // In another language, the named things alone are matched too.
        let words = concepts(request0)
        if !words.isEmpty {
            for (i, r) in NearTools.ranked(words).prefix(6).enumerated() where tools.contains(r.0) && r.1 >= 0.3 { add(r.0, .tool, i, W_NEAR) }
            for (i, h) in hits(words, flows: flows, related: related).prefix(6).enumerated() where h.kind == .tool && tools.contains(h.id) { add(h.id, .tool, i, W_WORDS) }
        }
        // The near word-for-word match counts like a tool the rules named.
        if let spot { add(spot, .tool, 0, W_RULES * 2) }
        // 2. what people say for each tool
        for (i, r) in NearTools.ranked(request).prefix(6).enumerated() where tools.contains(r.0) && r.1 >= 0.3 { add(r.0, .tool, i, W_NEAR) }
        // 3. words and meaning, over tools and flows
        let found = hits(PlanReader.english(request), flows: flows, related: related)
        // Words that point at one tool far more than at any other (a typo of its name, "rnigtone") count like the rules naming it.
        if let f = found.first, found.count == 1 || f.score >= 2 * found[1].score, f.kind == .tool, tools.contains(f.id), f.score >= 3 { add(f.id, .tool, 0, W_RULES) }
        for (i, h) in found.prefix(6).enumerated() {
            if h.kind == .tool, !tools.contains(h.id) { continue }
            add(h.id, h.kind == .tool ? .tool : .flow, i, W_WORDS)
        }
        var picks = score.map { Pick(id: $0.key, kind: kind[$0.key] ?? .tool, score: $0.value) }
            .sorted { $0.score != $1.score ? $0.score > $1.score : $0.id < $1.id }
        // Steps that do every part of it are what was asked for; a tool the rules named for sure still comes first.
        if planned {
            let s = Pick(id: "steps", kind: .steps, score: (picks.first?.score ?? 0) + 0.01)
            // Steps that do it are what was asked for, sure or not: the tools stay one tap away under them.
            if case .plan(let p) = said, !p.not.isEmpty, !p.sure, let top = picks.first, top.score >= W_NEAR / K { picks.insert(s, at: 1) } else { picks.insert(s, at: 0) }
        }
        // A ready-made or saved tool that is exactly the steps the words line up ("Read a receipt into your expenses"): that one, not a copy of it.
        var planBlocks: [Block]?
        switch said { case .plan(let p): planBlocks = p.chain.steps.map(\.block); case .own(_, _, _, let st): planBlocks = st?.chain.steps.map(\.block); default: planBlocks = nil }
        if let pb = planBlocks, Set(pb).count >= 2, let f = flows.first(where: { Set($0.steps.map(\.block)) == Set(pb) }) {
            picks.removeAll { $0.id == f.id }; picks.insert(Pick(id: f.id, kind: .flow, score: (picks.first?.score ?? 0) + 0.5), at: 0)
        }
        // A saved tool called by its name ("run my receipt to sheet") is what was asked for.
        let low = request0.lowercased()
        if let f = flows.filter({ $0.name.count >= 3 && low.contains($0.name.lowercased()) }).max(by: { $0.name.count < $1.name.count }) {
            picks.removeAll { $0.id == f.id }; picks.insert(Pick(id: f.id, kind: .flow, score: (picks.first?.score ?? 0) + 1), at: 0)
        }
        // Nothing far weaker than the best is a suggestion.
        let top = picks.first?.score ?? 0
        picks = picks.filter { $0.kind == .steps || $0.score >= top * 0.2 }
        return Answer(best: picks.first, others: Array(picks.dropFirst().prefix(3)), said: said)
    }

    // MARK: words in every language

    private struct Word { let lang: String; let rx: NSRegularExpression; let en: String }
    private static let SCRIPTS: Set<String> = ["ja", "zh", "hi", "polite"]
    private static let lexicon: [Word] = {
        guard let u = Bundle.main.url(forResource: "ask-words", withExtension: "tsv") ?? Bundle(for: BundleMark.self).url(forResource: "ask-words", withExtension: "tsv"),
              let t = try? String(contentsOf: u, encoding: .utf8) else { return [] }
        return t.split(separator: "\n").compactMap { l in
            let f = l.split(separator: "\t", omittingEmptySubsequences: false).map(String.init)
            guard f.count >= 3, !f[1].isEmpty else { return nil }
            let p = SCRIPTS.contains(f[0]) ? "(?:\(f[1]))" : "(?<![\\p{L}])(?:\(f[1]))(?![\\p{L}])"
            return (try? NSRegularExpression(pattern: p, options: [.caseInsensitive])).map { Word(lang: f[0], rx: $0, en: f[2]) }
        }
    }()
    private final class BundleMark {}
    private static let ENGLISH = ["the", "my", "this", "to", "and", "of", "is", "it", "for", "from", "with"]
    private static func has(_ w: Word, _ t: String) -> Bool { w.rx.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)) != nil }
    /// The request as the rules read it: "please" and its kind dropped, the other languages read in English (PlanReader), and the words that carry a
    /// job in that language (ask-words.tsv: video, background, shrink… in all nine) added in English, so nothing said is lost. Same as Android.
    private static func polite(_ request: String) -> String {
        var t = " " + request.lowercased().replacingOccurrences(of: "\u{2019}", with: "'") + " "
        for w in lexicon where w.lang == "polite" { t = w.rx.stringByReplacingMatches(in: t, range: NSRange(t.startIndex..., in: t), withTemplate: " ") }
        return t.trimmingCharacters(in: CharacterSet(charactersIn: " ,.!?、，\n\t"))
    }
    @MainActor static func english(_ request: String) -> String {
        let t = polite(request)
        if t.isEmpty { return request }
        // English keeps its own letters (a password or the words to write are exactly as typed): only the fillers go.
        if concepts(request).isEmpty {
            var o = " " + request + " "
            for w in lexicon where w.lang == "polite" { o = w.rx.stringByReplacingMatches(in: o, range: NSRange(o.startIndex..., in: o), withTemplate: " ") }
            let kept = o.trimmingCharacters(in: CharacterSet(charactersIn: " ,.!?、，\n\t"))
            return kept.isEmpty ? request : PlanReader.english(t) == t ? spell(kept) : spell(PlanReader.english(t))
        }
        // Portuguese "no"/"na" are "in the": left untranslated they read as English "no" ("colocar senha no meu pdf"). Same as Android.
        var base = PlanReader.english(t)
        if langOf(t) == "pt" { base = base.split(separator: " ").filter { !["no", "na", "nos", "nas"].contains($0) }.joined(separator: " ") }
        return (base + " " + concepts(request)).trimmingCharacters(in: .whitespaces)
    }
    /// Only the English words for what the request names, in a language other than English (empty in English): the sentences and words are matched
    /// on these too, so a sentence half read into English still finds its tool. Same as Android.
    static func langOf(_ t: String) -> String? {
        let padded = " \(t) ", sc = t.unicodeScalars
        let kana = sc.contains { (0x3040...0x30FF).contains($0.value) }, deva = sc.contains { (0x0900...0x097F).contains($0.value) }, han = sc.contains { (0x4E00...0x9FFF).contains($0.value) }
        var lang: String? = kana ? "ja" : deva ? "hi" : han ? "zh" : nil
        if lang == nil {
            var n: [String: Int] = [:]
            for w in lexicon where !SCRIPTS.contains(w.lang) && has(w, padded) { n[w.lang, default: 0] += 1 }
            // Ties go to the first in this order, as on Android.
            let top = n.values.max() ?? 0
            if top >= 2 || top >= 1 && (PlanReader.english(t) != t || !ENGLISH.contains { padded.contains(" \($0) ") }) { lang = ["es", "fr", "de", "it", "pt"].first { n[$0] == top } }
        }
        return lang
    }
    static func concepts(_ request: String) -> String {
        let t = polite(request), padded = " \(t) "
        guard let lang = langOf(t) else { return "" }
        var seen = Set<String>(), add: [String] = []
        for w in lexicon where w.lang == lang && !w.en.isEmpty && has(w, padded) && seen.insert(w.en).inserted { add.append(w.en) }
        return add.joined(separator: " ")
    }

    /// Every word Tenzy knows a job by: what people say for each tool, and the tools' names.
    @MainActor private static let known: Set<String> = {
        let all = NearTools.said.values.flatMap { $0 } + TOOLS.flatMap { [$0.name] + $0.keywords }
        return Set(all.flatMap { $0.lowercased().split(whereSeparator: { !$0.isLetter && !$0.isNumber }).map(String.init) }.filter { $0.count >= 4 })
    }()
    /// A slip of the fingers in a word Tenzy knows ("troch", "rnigtone", "vidoe") is read as that word, when only one word is that close. Words it
    /// doesn't know stay as they are (names, places, passwords); a word in the person's own casing is kept. Same as Android.
    @MainActor static func spell(_ text: String) -> String {
        return text.split(separator: " ", omittingEmptySubsequences: false).map { sub -> String in
            let w = String(sub), low = w.lowercased()
            if low.count < 4 || known.contains(low) || low.contains(where: { !$0.isLetter }) || w != low { return w }
            let slips = low.count <= 5 ? 1 : 2
            let near = known.filter { abs($0.count - low.count) <= slips }.map { ($0, MeaningSearch.distance($0, low)) }.filter { $0.1 <= slips }
            guard let best = near.map(\.1).min() else { return w }
            let at = near.filter { $0.1 == best }
            return at.count == 1 ? at[0].0 : w
        }.joined(separator: " ")
    }

    /// The tool ids in the order search shows them, best by meaning first.
    @MainActor static func order(_ request: String, related: (String) -> [(String, Double)] = { _ in [] }) -> [String] {
        if let c = kept[request] { return c }
        let a = SafetyLimits.$off.withValue(true) { understand(request, related: related) }
        let out = ([a.best].compactMap { $0 } + a.others).filter { $0.kind == .tool }.map(\.id)
        if kept.count > 100 { kept.removeAll() }
        kept[request] = out; return out
    }
    /// Search is drawn twice a keystroke: a request is understood once.
    @MainActor private static var kept: [String: [String]] = [:]

    @MainActor static func hits(_ q: String, flows: [Chain], related: (String) -> [(String, Double)]) -> [MeaningSearch.Hit] {
        let toolDocs = TOOLS.map { t in
            MeaningSearch.Doc(id: t.id, kind: .tool, title: (HomeShelves.jobName(t.id) ?? t.name) + " " + t.name, body: t.blurb, keywords: t.keywords)
        }
        let flowDocs = flows.map { c in
            MeaningSearch.Doc(id: c.id, kind: .flow, title: c.name, body: c.about + " " + c.steps.map { $0.block.title + " " + $0.block.does }.joined(separator: " "), keywords: [])
        }
        return MeaningSearch.rank(q, docs: toolDocs + flowDocs, synonyms: { SearchSynonyms.expand($0) }, related: related)
    }

    /// "Tell the developer": a ready e-mail with what was asked and what Tenzy can't do yet, so it can be added in an update.
    static func tellDeveloper(_ asked: String, missing: [String], version: String) -> URL? {
        var c = URLComponents(); c.scheme = "mailto"; c.path = SUPPORT_EMAIL
        let body = "I asked Tenzy: \(asked)\n\nWhat it can't do yet: \(missing.isEmpty ? "(the whole request)" : missing.joined(separator: ", "))\n\nTenzy iOS \(version)"
        c.queryItems = [URLQueryItem(name: "subject", value: "Tenzy: please add this"), URLQueryItem(name: "body", value: body)]
        return c.url
    }
}

// MARK: the phone's own model as an extra judge

extension Ask {
    /// On a phone with Apple Intelligence, the model looks at the few tools Tenzy found and says which fits the words best. It only reorders those few
    /// (it never adds a tool, and never overrules a tool the rules are sure of); on any other phone, or when it's slow or unsure, today's order stays.
    /// `standIn` lets tests play the model.
    nonisolated(unsafe) static var standIn: ((String, [String]) async -> Int?)?
    static func judge(_ request: String, _ ids: [String]) async -> [String] {
        guard ids.count >= 2 else { return ids }
        let names = await MainActor.run { ids.map { id in TOOLS.first { $0.id == id }.map { "\(HomeShelves.jobName(id) ?? $0.name): \($0.blurb)" } ?? id } }
        let pick: Int?
        if let s = standIn { pick = await s(request, names) }
        else {
            #if canImport(FoundationModels)
            guard AIEngine.isAvailable else { return ids }
            let list = names.enumerated().map { "\($0.offset + 1). \($0.element)" }.joined(separator: "\n")
            let said: String? = await AIEngine.ask(4) { try? await AIEngine.run(instructions: "You pick the one app tool that best does what a person asked. Answer with the number only.", prompt: "They asked: \(request)\n\nTools:\n\(list)\n\nNumber:", timeout: 4) }
            pick = said.flatMap { s in s.first(where: \.isNumber).flatMap { Int(String($0)) } }.map { $0 - 1 }
            #else
            return ids
            #endif
        }
        guard let p = pick, ids.indices.contains(p), p != 0 else { return ids }
        var out = ids; let t = out.remove(at: p); out.insert(t, at: 0); return out
    }
    /// What Describe shows, with the model's view of the alternatives: the nearest tools are put in its order; a tool the rules named stays first.
    static func judged(_ request: String, _ said: Describe.Said) async -> Describe.Said {
        switch said {
        case .own(let id, let not, let near, let steps) where near.count >= 2:
            return .own(id, not: not, near: await judge(request, near), steps: steps)
        case .none(let cannot, let near, let maybe) where near.count >= 2:
            return .none(cannot: cannot, near: await judge(request, near), maybe: maybe)
        default: return said
        }
    }
}

// MARK: what a search list shows for a request (same as Android's HomeSearch)

extension Ask {
    /// Two words or more, or a script without spaces: a request, read by Ask. One word keeps the tuned word search.
    static func isRequest(_ raw: String) -> Bool {
        let sc = raw.unicodeScalars
        if sc.contains(where: { (0x3040...0x30FF).contains($0.value) || (0x4E00...0x9FFF).contains($0.value) || (0x0900...0x097F).contains($0.value) }) { return true }
        // One word too (26 Dec: "receipts" listed unrelated tools): Ask reads it; the tuned word list answers when Ask finds nothing.
        return !raw.trimmingCharacters(in: .whitespaces).isEmpty
    }
    /// Ask's own understanding as the list (25 Dec bug hunt: 613 of 1228 asks showed an unrelated tool in the top 4): when steps answer it, the tool
    /// people name for it among the tools that do those steps, and ready-made tools that are exactly those steps; when a tool answers it, that tool,
    /// the others at least 60% as strong, and the same ready-made tools. Nothing that only shares a word. nil: not a request, or nothing understood.
    @MainActor static func listed(_ raw: String, flows: [Chain]) -> [MeaningSearch.Hit]? {
        guard isRequest(raw) else { return nil }
        let a = SafetyLimits.$off.withValue(true) { understand(raw, flows: flows) }
        guard let best = a.best else { return nil }
        let toolIds = Set(TOOLS.map(\.id))
        var blocks: [Block] = []
        if case .plan(let p) = a.said { blocks = p.chain.steps.map(\.block) }
        let same = blocks.isEmpty ? [] : flows.filter { $0.steps.count >= 2 && Set($0.steps.map(\.block)) == Set(blocks) }.map { MeaningSearch.Hit(id: $0.id, kind: .flow, score: 1e9) }
        if best.kind == .steps, !blocks.isEmpty {
            let doers = Set(blocks.flatMap { NearTools.homes($0) })
            if let lead = NearTools.ranked(english(raw)).first(where: { doers.contains($0.0) && toolIds.contains($0.0) })?.0 {
                return same + [MeaningSearch.Hit(id: lead, kind: .tool, score: 1e9)]
            }
        }
        let picks = ([best] + a.others).filter { $0.kind != .steps }
        guard let top = picks.first?.score else { return same.isEmpty ? nil : same }
        let bar = top * (best.kind == .steps ? 0.9 : 0.6)
        let firm = picks.enumerated().filter { $0.offset == 0 || $0.element.score >= bar }.map { MeaningSearch.Hit(id: $0.element.id, kind: $0.element.kind == .flow ? .flow : .tool, score: $0.element.score) }
        var seen = Set<String>(); return (same + firm).filter { seen.insert($0.id).inserted }
    }
}

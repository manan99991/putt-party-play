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
    }

    /// Rank-fusion weights: the rules engine knows a tool for sure, the sentences know meaning, the words know names.
    private static let W_RULES = 3.0, W_NEAR = 1.6, W_WORDS = 1.0, K = 2.0

    /// What Tenzy can do for `request`. `docs`: what search knows of each tool and flow; `related`: the phone's word model.
    /// `offered`: only these tools count (the jobs that suit a file in hand, for "What now?"); nil weighs every tool.
    @MainActor static func understand(_ request: String, flows: [Chain] = [], offered: Set<String>? = nil, related: (String) -> [(String, Double)] = { _ in [] }) -> Answer {
        let said = Describe.read(request)
        let tools = Set(TOOLS.map(\.id)).intersection(offered ?? Set(TOOLS.map(\.id)))
        var score: [String: Double] = [:], kind: [String: Pick.Kind] = [:]
        func add(_ id: String, _ k: Pick.Kind, _ rank: Int, _ w: Double) {
            score[id, default: 0] += w / (K + Double(rank)); if kind[id] == nil { kind[id] = k }
        }
        // 1. the rules engine
        var planned = false
        switch said {
        case .own(let id, _, let near, _):
            if tools.contains(id) { add(id, .tool, 0, W_RULES * 2) }
            for (i, n) in near.enumerated() where tools.contains(n) { add(n, .tool, i + 1, W_RULES * 0.5) }
        case .plan(let p):
            planned = !p.chain.steps.isEmpty
            for (i, n) in p.near.enumerated() where tools.contains(n) { add(n, .tool, i + 1, W_RULES * 0.4) }
        case .ask(let q):
            planned = (q.doubt ?? q.plans?.0).map { !$0.chain.steps.isEmpty } ?? false
        case .none(_, let near, _):
            for (i, n) in near.enumerated() where tools.contains(n) { add(n, .tool, i, W_RULES * 0.6) }
        }
        // 2. what people say for each tool
        for (i, r) in NearTools.ranked(request).prefix(6).enumerated() where tools.contains(r.0) && r.1 >= 0.3 { add(r.0, .tool, i, W_NEAR) }
        // 3. words and meaning, over tools and flows
        for (i, h) in hits(PlanReader.english(request), flows: flows, related: related).prefix(6).enumerated() {
            if h.kind == .tool, !tools.contains(h.id) { continue }
            add(h.id, h.kind == .tool ? .tool : .flow, i, W_WORDS)
        }
        var picks = score.map { Pick(id: $0.key, kind: kind[$0.key] ?? .tool, score: $0.value) }
            .sorted { $0.score != $1.score ? $0.score > $1.score : $0.id < $1.id }
        // Steps that do every part of it are what was asked for; a tool the rules named for sure still comes first.
        if planned {
            let s = Pick(id: "steps", kind: .steps, score: (picks.first?.score ?? 0) + 0.01)
            if case .plan(let p) = said, !p.sure, let top = picks.first, top.score >= W_NEAR / K { picks.insert(s, at: 1) } else { picks.insert(s, at: 0) }
        }
        // Nothing far weaker than the best is a suggestion.
        let top = picks.first?.score ?? 0
        picks = picks.filter { $0.kind == .steps || $0.score >= top * 0.2 }
        return Answer(best: picks.first, others: Array(picks.dropFirst().prefix(3)), said: said)
    }

    /// The tool ids in the order search shows them, best by meaning first.
    @MainActor static func order(_ request: String, related: (String) -> [(String, Double)] = { _ in [] }) -> [String] {
        if let c = kept[request] { return c }
        let a = understand(request, related: related)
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

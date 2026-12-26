import Foundation
import NaturalLanguage

/// The search behind Home's box (10 Dec, Manan: "it has to understand the meaning and pick the tool, even with vague
/// words and typos"). Every built-in tool and every ready-made tool is one document. A query word counts when it
/// matches a whole word (never part of one: "aloud" must not find "loud"), a word of the same family (read/reading),
/// a synonym, a near-spelling (typos: "raed alowd"), or a word close in meaning from the phone's own English word
/// model (Apple's NLEmbedding, on the phone, nothing sent anywhere). The exact phrase in a title wins most, then
/// coverage: a result that answers every word beats one that answers one word loudly.
/// The scoring is pure (the meaning model is passed in), so it's unit-tested.
enum MeaningSearch {
    struct Doc {
        enum Kind: Equatable { case tool, flow }
        let id: String
        let kind: Kind
        let title: String
        let body: String
        let keywords: [String]
    }

    struct Prepared { let doc: Doc; let title: Set<String>; let keys: Set<String>; let body: Set<String>; let titleLine: String; let keyLines: [String] }
    nonisolated(unsafe) private static var kept: [String: Prepared] = [:]
    private static let lock = NSLock()

    struct Hit: Equatable { let id: String; let kind: Doc.Kind; let score: Double }

    static let stop: Set<String> = ["a", "an", "the", "to", "of", "and", "or", "for", "with", "into", "in", "on", "my", "me", "i",
                                    "it", "this", "that", "is", "be", "can", "how", "do", "please", "want", "need", "some", "from",
                                    "make", "get", "use", "help", "something", "thing", "app", "tool", "way", "just", "did", "does", "will", "would", "could", "should", "you", "your", "where", "what", "which", "when", "there", "here", "let", "like", "am", "are", "was"]

    /// Whole words, lower-cased, folded to a simple family form (photos→photo, reading→read, cropped→crop).
    static func words(_ s: String) -> [String] {
        s.lowercased().folding(options: .diacriticInsensitive, locale: nil)
            .split(whereSeparator: { !$0.isLetter && !$0.isNumber }).map { stem(String($0)) }
    }

    /// The words that carry meaning: filler ("this", "my", "please") dropped before folding.
    static func core(_ s: String) -> [String] {
        s.lowercased().folding(options: .diacriticInsensitive, locale: nil)
            .split(whereSeparator: { !$0.isLetter && !$0.isNumber }).map(String.init).filter { !stop.contains($0) }.map(stem)
    }

    static func stem(_ w: String) -> String {
        var w = w
        if w.count > 5, w.hasSuffix("ing") { w.removeLast(3); if let l = w.last, w.count > 3, l == w.dropLast().last { w.removeLast() } }
        else if w.count > 4, w.hasSuffix("ies") { w.removeLast(3); w += "y" }
        else if w.count > 4, w.hasSuffix("ed") { w.removeLast(2); if let l = w.last, w.count > 3, l == w.dropLast().last { w.removeLast() } }
        else if w.count > 3, w.hasSuffix("s"), !w.hasSuffix("ss"), !w.hasSuffix("us") { w.removeLast() }
        return w
    }

    /// Edits between two words (insert, delete, change, swap two neighbours).
    static func distance(_ a: String, _ b: String) -> Int {
        let x = Array(a), y = Array(b)
        if x.isEmpty { return y.count }; if y.isEmpty { return x.count }
        var d = [[Int]](repeating: [Int](repeating: 0, count: y.count + 1), count: x.count + 1)
        for i in 0...x.count { d[i][0] = i }; for j in 0...y.count { d[0][j] = j }
        for i in 1...x.count { for j in 1...y.count {
            let c = x[i - 1] == y[j - 1] ? 0 : 1
            d[i][j] = min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + c)
            if i > 1, j > 1, x[i - 1] == y[j - 2], x[i - 2] == y[j - 1] { d[i][j] = min(d[i][j], d[i - 2][j - 2] + 1) }
        } }
        return d[x.count][y.count]
    }

    /// How many spelling slips a word of this length may carry and still count.
    static func slips(_ n: Int) -> Int { n <= 3 ? 0 : n <= 5 ? 1 : 2 }

    /// Ranked results. `related` gives words close in meaning to a word (with a 0…1 closeness); `synonyms` its family.
    static func rank(_ query: String, docs: [Doc], synonyms: (String) -> Set<String>,
                     related: (String) -> [(String, Double)] = { _ in [] }) -> [Hit] {
        // All filler ("what is this"): then every word counts.
        let q = core(query).isEmpty ? words(query) : core(query)
        guard !q.isEmpty else { return [] }
        let phrase = q.joined(separator: " ")

        // Each document is read once and kept (26 Dec: on Android, reading every tool's words again each keystroke took most of a second).
        let prepared = docs.map { d -> Prepared in
            let key = d.id + "\u{1}" + d.title + "\u{1}" + String(d.body.count) + "\u{1}" + d.keywords.joined(separator: ",")
            lock.lock(); if let p = kept[key] { lock.unlock(); return p }; lock.unlock()
            let kw = d.keywords.map { words($0) }
            let p = Prepared(doc: d, title: Set(words(d.title)), keys: Set(kw.flatMap { $0 }), body: Set(words(d.body)),
                            titleLine: core(d.title).joined(separator: " "),
                            keyLines: d.keywords.map { core($0).joined(separator: " ") })
            lock.lock(); if kept.count > 2000 { kept.removeAll() }; kept[key] = p; lock.unlock()
            return p
        }
        let vocab = prepared.reduce(into: Set<String>()) { $0.formUnion($1.title); $0.formUnion($1.keys); $0.formUnion($1.body) }

        // For each query word: the words it can stand for, each with how strongly.
        // Two-word sayings ("read out", "out loud") carry their family to both of their words.
        let raw = query.lowercased().split(whereSeparator: { !$0.isLetter && !$0.isNumber }).map(String.init)
        var pairFamily: [String: Set<String>] = [:]
        if raw.count >= 2 { for i in 0..<(raw.count - 1) {
            let fam = synonyms(raw[i] + " " + raw[i + 1])
            guard !fam.isEmpty else { continue }
            for w in [raw[i], raw[i + 1]] { pairFamily[stem(w), default: []].formUnion(fam) }
        } }
        let forms: [[String: Double]] = q.map { w in
            var f: [String: Double] = [w: 1]
            for s in synonyms(w).union(pairFamily[w] ?? []) { for t in words(s) where f[t] == nil { f[t] = 0.75 } }
            if !vocab.contains(w), w.count >= 4 {
                let near = vocab.filter { abs($0.count - w.count) <= 2 }.map { ($0, distance($0, w)) }.filter { $0.1 <= slips(w.count) }
                if let best = near.map(\.1).min() { for (v, dd) in near where dd == best { f[v] = max(f[v] ?? 0, dd == 1 ? 0.9 : 0.75) } }
                // A typo of a synonym's root ("pictre") also finds the family.
                for (v, _) in near { for s in synonyms(v) { for t in words(s) where f[t] == nil { f[t] = 0.6 } } }
            }
            for (r, c) in related(w) { let t = stem(r); if vocab.contains(t), f[t] == nil { f[t] = 0.55 * c } }
            return f
        }

        // Rare words carry the meaning: "receipt" and "expense" say more than "turn" or "photo", which half the tools
        // mention (10 Dec: "turn my receipt photos into an expense spreadsheet" ranked a table tool first).
        let n = Double(max(1, prepared.count))
        let weight: [Double] = forms.map { f in
            let df = prepared.filter { p in f.keys.contains { p.title.contains($0) || p.keys.contains($0) || p.body.contains($0) } }.count
            return 0.5 + log((n + 1) / Double(df + 1)) / log(n + 1)
        }
        var hits: [Hit] = []
        var whole = Set<String>()   // results that answer every word of the query
        for p in prepared {
            var total = 0.0, matched = 0
            for (fi, f) in forms.enumerated() {
                var best = 0.0
                for (t, strength) in f {
                    if p.title.contains(t) { best = max(best, 3 * strength) }
                    else if p.keys.contains(t) { best = max(best, 2.4 * strength) }
                    else if p.body.contains(t) { best = max(best, 1.2 * strength) }
                }
                if best > 0 { matched += 1; total += best * weight[fi] }
            }
            guard matched > 0 else { continue }
            let coverage = Double(matched) / Double(forms.count)
            // Most words must be answered once the query is longer than one word.
            if forms.count >= 2, coverage < 0.5 { continue }
            var score = total * coverage
            if q.count >= 2 {
                if p.titleLine.contains(phrase) { score += 6 } else if p.keyLines.contains(where: { $0.contains(phrase) }) { score += 4.5 }
            }
            if p.titleLine == phrase { score += 4 }
            if matched == forms.count { whole.insert(p.doc.id) }
            hits.append(Hit(id: p.doc.id, kind: p.doc.kind, score: score))
        }
        // 11 Dec, Manan's iPhone: "reply to a message" also offered an art-filter flow and a beat reel — each answered only
        // "message" (as "post"). A short query that some results answer in full keeps just those.
        if forms.count >= 2, forms.count <= 3, !whole.isEmpty { hits = hits.filter { whole.contains($0.id) } }
        let sorted = hits.sorted { $0.score != $1.score ? $0.score > $1.score : $0.id < $1.id }
        // Only real answers: a result far weaker than the best one is noise, not a suggestion.
        guard let top = sorted.first?.score else { return [] }
        return sorted.filter { $0.score >= max(1.0, top * 0.35) }
    }

    // MARK: on the phone

    /// Words close in meaning, from Apple's on-device English word model (nil on phones without it).
    @MainActor static func related(_ w: String) -> [(String, Double)] {
        if let c = relatedCache[w] { return c }
        var out: [(String, Double)] = []
        if w.count >= 3, let e = embedding {
            out = e.neighbors(for: w, maximumCount: 12).compactMap { n, d in d < 1.0 ? (n, max(0, 1 - d)) : nil }
        }
        relatedCache[w] = out
        return out
    }
    @MainActor private static var relatedCache: [String: [(String, Double)]] = [:]
    @MainActor private static let embedding: NLEmbedding? = NLEmbedding.wordEmbedding(for: .english)
}

import Accelerate
import Foundation

/// Tenzy's own reader: what somebody means, from their words and what the thing in hand is. Trained only on made-up sentences about what Tenzy can do. Runs on
/// the phone, sends nothing, and needs no library: the same three files and the same sums as Android's OwnReader.kt. It proposes; the plan checks decide.
final class OwnReader: @unchecked Sendable {
    private struct Table { let rows: Int, cols: Int; var f: [Float] = []; var b: [Int8] = []; var scale: [Float] = [] }
    /// `steps`: the likeliest plans, best first. `scores`: every tool, for search, best first. `values`: kind and place in the sentence (UTF-16 places).
    struct Heard: Sendable {
        var want = "", wantChance: Float = 0, start = "", steps: [[String]] = [], chance = 0.0, mustNot: [String] = []
        var scores: [(id: String, score: Float)] = [], values: [(kind: String, range: Range<Int>)] = []
        /// Every step over the line in the best plan, with how sure each one is.
        var chances: [String: Double] = [:]
    }
    private static let unk = 3, heads = 4
    private static let fetch: Set<String> = ["readText", "pdfText", "speechText", "videoAudio", "pageText", "cleanText", "@fileviewer"]
    private var t: [String: Table] = [:]
    private var piece: [[UInt32]: Int] = [:], score: [Float] = [], longest = 1, unknown: Float = 0
    private var names: [String: [String]] = [:], twins: [(Int, Int)] = [], d = 0, layers = 0
    private var items: [String] { names["item"] ?? [] }

    init?(numbers: Data, pieces: String, labels: String) {
        var at = 0; let raw = [UInt8](numbers)
        func int() -> Int { defer { at += 4 }; return Int(Int32(bitPattern: UInt32(raw[at]) | UInt32(raw[at + 1]) << 8 | UInt32(raw[at + 2]) << 16 | UInt32(raw[at + 3]) << 24)) }
        func floats(_ n: Int) -> [Float] { defer { at += n * 4 }; return [Float](unsafeUninitializedCapacity: n) { p, c in raw.withUnsafeBytes { memcpy(p.baseAddress!, $0.baseAddress! + at, n * 4) }; c = n } }
        guard raw.count > 8, int() == 0x3152_5A54 else { return nil }
        for _ in 0..<int() {
            let l = int(); let name = String(decoding: raw[at..<at + l], as: UTF8.self); at += l; let r = int(), c = int()
            if int() == 1 {
                let s = floats(r); let q = raw[at..<at + r * c].map { Int8(bitPattern: $0) }; at += r * c
                if name.hasPrefix("E.word") { t[name] = Table(rows: r, cols: c, b: q, scale: s) }
                else { var f = [Float](repeating: 0, count: r * c); for i in 0..<r { for j in 0..<c { f[i * c + j] = Float(q[i * c + j]) * s[i] } }; t[name] = Table(rows: r, cols: c, f: f) }
            } else { t[name] = Table(rows: r, cols: c, f: floats(r * c)) }
        }
        // Compared letter by letter: Swift would take "é" written in two ways for the same piece.
        for l in pieces.unicodeScalars.split(separator: "\n") {
            guard let i = l.lastIndex(of: "\t") else { continue }
            let p = l[..<i].map(\.value); piece[p] = score.count; score.append(Float(String(String.UnicodeScalarView(l[l.index(after: i)...]))) ?? 0); longest = max(longest, p.count)
        }
        unknown = (score.min() ?? 0) - 10
        for l in labels.split(separator: "\n") { let p = l.split(separator: "\t", maxSplits: 1); if p.count == 2 { names[String(p[0]), default: []].append(String(p[1])) } }
        let it = names["item"] ?? []
        twins = (names["twin"] ?? []).compactMap { let p = $0.split(separator: " "); guard p.count == 2, let a = it.firstIndex(of: String(p[0])), let b = it.firstIndex(of: String(p[1])) else { return nil }; return (a, b) }
        guard let q = t["q"], q.rows == it.count else { return nil }
        d = q.cols; while t["L\(layers).output.dense.weight"] != nil { layers += 1 }
    }
    convenience init?(folder: Bundle) {
        guard let n = folder.url(forResource: "reader", withExtension: "bin").flatMap({ try? Data(contentsOf: $0) }), let p = folder.url(forResource: "pieces", withExtension: "tsv").flatMap({ try? String(contentsOf: $0, encoding: .utf8) }),
              let l = folder.url(forResource: "labels", withExtension: "txt").flatMap({ try? String(contentsOf: $0, encoding: .utf8) }) else { return nil }
        self.init(numbers: n, pieces: p, labels: l)
    }

    /// The best-scoring way to cut the words into pieces, with where each piece stands in the sentence.
    private func cut(_ s: String, _ limit: Int) -> ([Int], [Range<Int>]) {
        var c: [UInt32] = [], at: [Range<Int>] = [], gap = true, i = 0
        for u in s.unicodeScalars {
            let here = i..<i + (u.value > 0xFFFF ? 2 : 1); i = here.upperBound
            for ch in String(u).precomposedStringWithCompatibilityMapping.lowercased().unicodeScalars {
                if ch.properties.isWhitespace { gap = true; continue }
                if gap { c.append(0x2581); at.append(here); gap = false }
                c.append(ch.value); at.append(here)
            }
        }
        let n = c.count; var best = [Float](repeating: -1e18, count: n + 1), from = [Int](repeating: 0, count: n + 1), id = [Int](repeating: Self.unk, count: n + 1); best[0] = 0
        for a in 0..<n where best[a] > -1e17 {
            for e in a + 1...min(n, a + longest) { if let k = piece[Array(c[a..<e])], k > Self.unk, best[a] + score[k] > best[e] { best[e] = best[a] + score[k]; from[e] = a; id[e] = k } }
            if best[a] + unknown > best[a + 1] { best[a + 1] = best[a] + unknown; from[a + 1] = a; id[a + 1] = Self.unk }
        }
        var ids: [Int] = [], place: [Range<Int>] = [], e = n
        while e > 0 { let a = from[e]; let first = c[a] == 0x2581 && e > a + 1 ? a + 1 : a; ids.append(id[e]); place.append(at[first].lowerBound..<at[e - 1].upperBound); e = a }
        return (Array(ids.reversed().prefix(limit)), Array(place.reversed().prefix(limit)))
    }

    /// x (n rows) through a layer: weights times each row, plus the bias.
    private func lin(_ x: [Float], _ n: Int, _ name: String) -> [Float] {
        let w = t[name + ".weight"]!, b = t[name + ".bias"]!.f; var turned = [Float](repeating: 0, count: w.f.count), o = [Float](repeating: 0, count: n * w.rows)
        vDSP_mtrans(w.f, 1, &turned, 1, vDSP_Length(w.cols), vDSP_Length(w.rows))
        vDSP_mmul(x, 1, turned, 1, &o, 1, vDSP_Length(n), vDSP_Length(w.rows), vDSP_Length(w.cols))
        for i in 0..<n { for r in 0..<w.rows { o[i * w.rows + r] += b[r] } }
        return o
    }
    private func norm(_ x: inout [Float], _ n: Int, _ name: String, _ eps: Float) {
        let w = t[name + ".weight"]!.f, b = t[name + ".bias"]!.f, c = w.count
        for i in 0..<n {
            var m: Float = 0; for j in 0..<c { m += x[i * c + j] }; m /= Float(c)
            var s: Float = 0; for j in 0..<c { let e = x[i * c + j] - m; s += e * e }
            let k = 1 / (s / Float(c) + eps).squareRoot(); for j in 0..<c { x[i * c + j] = (x[i * c + j] - m) * k * w[j] + b[j] }
        }
    }
    private func gelu(_ x: inout [Float]) { for i in x.indices { x[i] *= 0.5 * (1 + erf(x[i] * 0.70710678)) } }
    private func soft(_ x: inout [Float], _ o: Int, _ n: Int) { var m = -Float.greatestFiniteMagnitude; for i in 0..<n { m = max(m, x[o + i]) }; var s: Float = 0; for i in 0..<n { x[o + i] = exp(x[o + i] - m); s += x[o + i] }; for i in 0..<n { x[o + i] /= s } }

    /// `kind`, `count`, `shows`: what the thing in hand is, in the agreed names; an unknown name counts as "none". No kind: nothing in hand.
    func read(_ words: String, kind: String? = nil, count: String = "1", shows: [String] = []) -> Heard {
        let marks = Set(names["mark"] ?? [])
        let head = kind == nil || kind == "none" ? "no file" : ([kind!, count] + shows.map { marks.contains($0) ? $0 : "none" }).joined(separator: " ")
        let (a, _) = cut(head, 24), (w, place) = cut(words, 72); let ids = [0] + a + [2] + w + [2], n = ids.count
        let e = t["E.word_embeddings.weight"]!, p = t["E.position_embeddings.weight"]!.f; var h = [Float](repeating: 0, count: n * d)
        for i in 0..<n { let r = ids[i], s = e.scale[r]; for z in 0..<d { h[i * d + z] = Float(e.b[r * d + z]) * s + p[i * d + z] } }
        norm(&h, n, "E.LayerNorm", 1e-12); let hd = d / Self.heads, root = 1 / Float(hd).squareRoot()
        for l in 0..<layers {
            let q = lin(h, n, "L\(l).attention.self.query"), k = lin(h, n, "L\(l).attention.self.key"), u = lin(h, n, "L\(l).attention.self.value"); var c = [Float](repeating: 0, count: n * d), s = [Float](repeating: 0, count: n)
            for m in 0..<Self.heads { for i in 0..<n {
                for j in 0..<n { var x: Float = 0; for z in m * hd..<(m + 1) * hd { x += q[i * d + z] * k[j * d + z] }; s[j] = x * root }
                soft(&s, 0, n); for j in 0..<n { let g = s[j]; for z in m * hd..<(m + 1) * hd { c[i * d + z] += g * u[j * d + z] } }
            } }
            var o = lin(c, n, "L\(l).attention.output.dense"); for i in o.indices { o[i] += h[i] }; norm(&o, n, "L\(l).attention.output.LayerNorm", 1e-12)
            var f = lin(o, n, "L\(l).intermediate.dense"); gelu(&f); h = lin(f, n, "L\(l).output.dense"); for i in h.indices { h[i] += o[i] }; norm(&h, n, "L\(l).output.LayerNorm", 1e-12)
        }
        let I = items.count, key = lin(h, n, "key"), q = t["q"]!.f, rd = 1 / Float(d).squareRoot(); var c = [Float](repeating: 0, count: I * d), look = [Float](repeating: 0, count: n)
        for i in 0..<I { for j in 0..<n { var x: Float = 0; for z in 0..<d { x += q[i * d + z] * key[j * d + z] }; look[j] = x * rd }; soft(&look, 0, n); for j in 0..<n { let g = look[j]; for z in 0..<d { c[i * d + z] += g * h[j * d + z] } } }
        var mix = lin(c, I, "mix.0"); gelu(&mix); norm(&mix, I, "mix.2", 1e-5); let order = lin(mix, I, "pos")
        func each(_ w: String, _ b: String) -> [Float] { let f = t[w]!.f, k = t[b]!.f; return (0..<I).map { i in var x = k[i]; for z in 0..<d { x += mix[i * d + z] * f[i * d + z] }; return x } }
        let on = each("on", "bo"), off = each("off", "bf")
        var pool = lin(h, n, "pool"); soft(&pool, 0, n); var g = Array(h[0..<d]); for j in 0..<n { for z in 0..<d { g[z] += pool[j] * h[j * d + z] } }
        var top = lin(g, 1, "top.0"); gelu(&top); var want = lin(top, 1, "want"); soft(&want, 0, want.count)
        let start = lin(top, 1, "start"), route = lin(top, 1, "route"), tag = lin(h, n, "tag"), tags = names["tag"]!, routes = names["route"]!
        func most(_ x: ArraySlice<Float>) -> Int { x.indices.max { x[$0] < x[$1] }! - x.startIndex }
        var out = Heard(); out.want = names["want"]![most(want[...])]; out.wantChance = want.max()!; out.start = names["start"]![most(start[...])]; var last = 0
        for (i, r) in place.enumerated() { let o = (a.count + 2 + i) * tags.count, k = most(tag[o..<o + tags.count]); if k != 0 { if last == k { out.values[out.values.count - 1].range = out.values.last!.range.lowerBound..<r.upperBound } else { out.values.append((tags[k], r)) } }; last = k }
        out.steps = plans(on, off, order); out.chance = sure(on, off, out.steps.first ?? []); out.mustNot = (0..<I).filter { off[$0] > 0 }.map { items[$0] }
        out.scores = routes.indices.sorted { route[$0] > route[$1] }.map { (routes[$0], route[$0]) }
        for s in out.steps.first ?? [] { out.chances[s] = Double(1 / (1 + exp(-on[items.firstIndex(of: s)!]))) }
        return out
    }
    /// How likely the whole plan is: every step in it and every step left out.
    private func sure(_ on: [Float], _ off: [Float], _ steps: [String]) -> Double { var s = 0.0; for i in on.indices { let x = off[i] > 0 ? -9 : Double(on[i]); s += log(1 / (1 + exp(steps.contains(items[i]) ? -x : x)) + 1e-9) }; return exp(s) }
    /// The likeliest plans, best first: the steps over the line, then the same with the least sure ones turned round.
    private func plans(_ on0: [Float], _ off: [Float], _ order: [Float]) -> [[String]] {
        var on = on0; for i in on.indices where off[i] > 0 { on[i] = -9 }
        for (i, j) in twins where on[i] > 0 && on[j] > 0 { let k = on[i] < on[j] ? i : j; if on[k] < 3 { on[k] = -min(on[k], 1) } }
        let near = Array(on.indices.sorted { abs(on[$0]) < abs(on[$1]) }.prefix(6)), base = Set(on.indices.filter { on[$0] > 0 }); var out: [(Float, [String])] = []
        func add(_ turn: [Int]) { let b = base.symmetricDifference(turn); if !b.isEmpty { out.append((turn.reduce(0) { $0 + abs(on[$1]) }, b.sorted { order[$0] < order[$1] }.map { items[$0] })) } }
        add([]); for x in near { add([x]) }; for a in near.indices { for b in near.indices where b > a { add([near[a], near[b]]) } }
        if base.isEmpty { for i in on.indices.sorted(by: { on[$0] > on[$1] }).prefix(3) { out.append((-on[i], [items[i]])) } }
        var seen: Set<Set<String>> = [], res: [[String]] = []
        for (_, s) in out.enumerated().sorted(by: { ($0.element.0, $0.offset) < ($1.element.0, $1.offset) }).map(\.element) where res.count < 3 { let core = s.filter { !Self.fetch.contains($0) }; if seen.insert(Set(core.isEmpty ? Array(s.suffix(1)) : core)).inserted { res.append(s) } }
        return res
    }
}

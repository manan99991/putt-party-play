import Foundation

/// The trailer's shape and timings, as numbers only, so they are tested on any machine.
extension Trailer {
    static let bpm = 96.0
    static var beat: Double { 60 / bpm }
    static var bar: Double { beat * 4 }
    /// How long the last card rings after its final bar.
    static let ringOut = 1.2
    /// One part of the trailer, in order. `cut` is how long each shot lasts (shots only); `line` is which narrator
    /// line goes on a card.
    struct Part: Equatable {
        enum Kind: String { case card, slow, shots, montage, title, end }
        let kind: Kind
        let start: Double
        let length: Double
        var cut: Double = 0
        var line: Int? = nil
        var end: Double { start + length }
        var isCard: Bool { kind == .card || kind == .title || kind == .end }
    }
    /// The shape every trailer follows (12 bars, about half a minute). Pure, so the timings are tested.
    /// `short`: the same story in about 16 seconds, with one line before the title.
    static func parts(short: Bool = false) -> [Part] {
        var out: [Part] = [], at = 0.0
        func add(_ k: Part.Kind, bars: Double, cut: Double = 0, line: Int? = nil, extra: Double = 0) {
            out.append(Part(kind: k, start: at, length: bars * bar + extra, cut: cut, line: line)); at += bars * bar + extra
        }
        if short {
            add(.card, bars: 1, line: 0); add(.slow, bars: 1, cut: bar); add(.shots, bars: 1, cut: beat * 2); add(.montage, bars: 1, cut: beat)
            add(.title, bars: 1); add(.end, bars: 1, extra: ringOut)
            return out
        }
        add(.card, bars: 1, line: 0)
        add(.slow, bars: 2, cut: bar)            // slow motion under the first line
        add(.card, bars: 1, line: 1)
        add(.shots, bars: 2, cut: beat * 2)
        add(.card, bars: 1, line: 2)
        add(.montage, bars: 2, cut: beat)        // a cut on every beat, building to…
        add(.title, bars: 2)                      // …the title, on the big hit
        add(.end, bars: 1, extra: ringOut)        // "Coming soon"
        return out
    }
    /// The moments that hit: every card, every montage cut, the title. The picture flashes and punches in on these.
    static func hits(_ parts: [Part]) -> [Double] {
        var h: [Double] = []
        for p in parts {
            switch p.kind {
            case .card, .title, .end: h.append(p.start)
            case .montage: h += stride(from: p.start, to: p.end - 0.001, by: p.cut).map { $0 }
            default: break
            }
        }
        return h
    }
    /// Which clip and which piece of it fills each moment, in order. Cards get a one-frame placeholder (the picture
    /// is drawn over it); slow parts use half as much clip, stretched to slow motion; each clip's turns are spread
    /// through it so no moment repeats.
    static func cuts(_ parts: [Part], lengths: [Double]) -> [BeatReel.Cut] {
        guard !lengths.isEmpty else { return [] }
        let counts = parts.map { $0.isCard ? 0 : max(1, Int(($0.length / $0.cut).rounded())) }
        var uses = [Int](repeating: 0, count: lengths.count)
        for i in 0..<counts.reduce(0, +) { uses[i % lengths.count] += 1 }
        var seen = [Int](repeating: 0, count: lengths.count)
        var out: [BeatReel.Cut] = [], k = 0
        for (p, n) in zip(parts, counts) {
            if p.isCard { out.append(BeatReel.Cut(clip: 0, from: 0, length: 1.0 / 30, lasts: p.length)); continue }
            let lasts = p.length / Double(n)
            for _ in 0..<n {
                let c = k % lengths.count
                let need = p.kind == .slow ? lasts / 2 : lasts
                let len = min(need, max(0.1, lengths[c]))
                let margin = min(0.4, max(0, (lengths[c] - len) / 4))
                let room = max(0, lengths[c] - len - 2 * margin)
                let from = margin + room * (Double(seen[c]) + 0.5) / Double(max(1, uses[c]))
                seen[c] += 1; k += 1
                out.append(BeatReel.Cut(clip: c, from: from, length: len, lasts: lasts))
            }
        }
        return out
    }
    /// When each spoken line starts: a card's line just after its braam, the title after its hit, "Coming soon" on its card.
    static func cues(_ parts: [Part]) -> [(at: Double, line: Int)] {
        parts.compactMap { p in
            switch p.kind {
            case .card: return p.line.map { (p.start + 0.25, $0) }
            case .title: return (p.start + 0.7, 3)
            case .end: return (p.start + 0.2, 4)
            default: return nil
            }
        }
    }
    enum CardStyle { case line, title, end }
    /// How a card shows `dt` seconds into its `length`: fading in and out, slowly growing. Pure.
    static func cardLook(dt: Double, length: Double, style: CardStyle) -> (alpha: Double, scale: Double) {
        let fadeIn = style == .title ? 0.15 : 0.45, fadeOut = style == .end ? 0.6 : 0.3
        let a = min(1, max(0, dt / fadeIn)) * min(1, max(0, (length - dt) / fadeOut))
        let p = min(1, max(0, dt / max(0.1, length)))
        return (a, 1 + (style == .title ? 0.1 : 0.06) * p)
    }
    /// The flash on a hit, `dt` seconds after it (bigger on the title).
    static func flash(_ t: Double, hits: [Double], title: Double) -> Double {
        var f = 0.0
        for h in hits where t >= h && t - h < 0.2 { f = max(f, (abs(h - title) < 0.01 ? 0.9 : 0.45) * (1 - (t - h) / 0.2)) }
        return f
    }
}

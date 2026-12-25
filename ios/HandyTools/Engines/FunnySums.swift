import Foundation

/// Funny Moments' sums: the jokes, where one lands and how each frame looks. Only numbers, so they are tested on any machine.
extension FunnyMoment {
    struct Kind: Identifiable, Equatable {
        let id: String, name: String, emoji: String, line: String
        /// The sound it plays at the moment.
        let sound: String
        /// How long the picture stops there (0 = it keeps playing).
        let freeze: Double
        /// The words on the frozen frame, if any (the person can change them).
        let words: String
    }
    static let kinds: [Kind] = [
        Kind(id: "scratch", name: "Record scratch", emoji: "💿", line: "Freeze! \"Yep. That's me.\"", sound: "scratch", freeze: 2.6, words: "Yep. That's me."),
        Kind(id: "dramatic", name: "Dramatic zoom", emoji: "😱", line: "Zooms in on a face — dun dun dun", sound: "sting", freeze: 0, words: ""),
        Kind(id: "crickets", name: "Awkward silence", emoji: "🦗", line: "Everything stops. Crickets.", sound: "crickets", freeze: 2.4, words: "…"),
        Kind(id: "horn", name: "Air horns", emoji: "📯", line: "Horns, a flash and a shake", sound: "horn", freeze: 0, words: ""),
        Kind(id: "boing", name: "Boing", emoji: "🪀", line: "The picture bounces like a spring", sound: "boing", freeze: 0, words: ""),
        Kind(id: "rimshot", name: "Ba-dum-tss", emoji: "🥁", line: "The ending freezes on a drum hit", sound: "rimshot", freeze: 1.8, words: ""),
    ]
    static func kind(_ id: String) -> Kind { kinds.first { $0.id == id } ?? kinds[0] }
    /// The moment to use: the loudest stretch between a quarter and 85% of the way through (a laugh, a shout, a crash),
    /// or 60% of the way when there's no sound. Ba-dum-tss always lands on the end. `loudness` is one value per `hop`.
    static func moment(loudness: [Double], hop: Double, duration: Double, kind: String) -> Double {
        if kind == "rimshot" { return max(0, duration - 0.05) }
        let lo = Int(duration * 0.25 / hop), hi = min(loudness.count, Int(duration * 0.85 / hop))
        guard hi > lo + 2 else { return duration * 0.6 }
        // A short running average, so one click doesn't win over a real laugh.
        var best = lo, bestV = -1.0
        for i in lo..<hi {
            let w = loudness[max(0, i - 2)...min(loudness.count - 1, i + 2)]
            let v = w.reduce(0, +) / Double(w.count)
            if v > bestV { bestV = v; best = i }
        }
        return bestV > 0.01 ? Double(best) * hop : duration * 0.6
    }
    /// What happens to the frame `dt` seconds after the moment (negative: before it). Pure, so the timings are tested:
    /// how much it zooms, how far it shakes, how bright the flash, how grey, and whether the words show.
    struct Look: Equatable { var zoom = 1.0; var dx = 0.0; var dy = 0.0; var flash = 0.0; var grey = 0.0; var squash = 1.0; var words = 0.0 }
    static func look(_ kind: String, dt: Double, freeze: Double) -> Look {
        var l = Look()
        guard dt >= 0 else { return l }
        switch kind {
        case "scratch":
            // Needle-skip: a hard snap in with a quick recoil shake, then it holds — drained of colour, the line punched up.
            guard dt <= freeze + 0.05 else { return l }
            let recoil = exp(-dt * 7)
            l.zoom = 1.18 + 0.10 * exp(-dt * 9) * cos(dt * 60)
            l.dx = 0.012 * recoil * sin(dt * 95)
            l.squash = 1 + 0.05 * recoil * sin(dt * 70)
            l.grey = min(1, dt / 0.2) * 0.85
            l.flash = dt < 0.1 ? 0.6 * (1 - dt / 0.1) : 0
            l.words = dt > 0.3 ? min(1, (dt - 0.3) / 0.22) : 0
        case "crickets":
            // Awkward silence: it pulls back to a lonely, swaying wide shot, colour draining away.
            guard dt <= freeze + 0.05 else { return l }
            let p = min(1, dt / max(0.1, freeze))
            l.zoom = 1 - 0.14 * p
            l.dx = 0.010 * sin(dt * 1.6)
            l.dy = 0.006 * sin(dt * 1.1 + 1)
            l.grey = min(1, dt / 0.3) * 0.95
            l.words = dt > 0.4 ? min(1, (dt - 0.4) / 0.25) : 0
        case "rimshot":
            // Ba-dum-tss: two quick drum punches, then a cymbal flash, holding on the end frame.
            guard dt <= freeze + 0.05 else { return l }
            var z = 1.0
            for (at, amt) in [(0.0, 0.14), (0.18, 0.14), (0.42, 0.20)] where dt >= at {
                z = 1 + amt * exp(-(dt - at) * 11)
            }
            l.zoom = z
            l.flash = dt >= 0.42 && dt < 0.55 ? 0.5 * (1 - (dt - 0.42) / 0.13) : 0
            l.grey = 0
        case "dramatic":
            guard dt <= 2.6 else { return l }
            // Snap in three steps with the three notes of the sting, then hold.
            let steps: [(Double, Double)] = [(0, 1.25), (0.5, 1.55), (1.0, 1.95)]
            for (at, z) in steps where dt >= at { l.zoom = z }
            if dt > 2.3 { l.zoom = 1 + (l.zoom - 1) * max(0, (2.6 - dt) / 0.3) }
            l.grey = 0
        case "horn":
            guard dt <= 1.6 else { return l }
            let amp = 0.03 * max(0, 1 - dt / 1.6)
            l.dx = amp * sin(dt * 90); l.dy = amp * cos(dt * 77)
            l.zoom = 1.06
            for at in [0.0, 0.24, 0.48] where dt >= at && dt < at + 0.1 { l.flash = 0.6 * (1 - (dt - at) / 0.1) }
        case "boing":
            guard dt <= 0.8 else { return l }
            l.squash = 1 + 0.22 * sin(dt * 2 * .pi * 5.5) * exp(-dt * 4.5)
        default: break
        }
        return l
    }
    /// One joke in a video: what happens, when, and the words on the frozen picture.
    struct Joke: Equatable { var kind: String; var at: Double; var words: String? = nil }
    static let most = 5
    /// Where another joke would land: the loudest moment at least 1.5 seconds from the others, or the middle of the widest gap when it's quiet.
    /// nil when there's no room left.
    static func another(loudness: [Double], hop: Double, duration: Double, taken: [Double]) -> Double? {
        let from = duration * 0.05, to = duration * 0.95, gap = 1.5
        func free(_ t: Double) -> Bool { taken.allSatisfy { abs($0 - t) >= gap } }
        var best: (t: Double, v: Double)?
        for i in loudness.indices {
            let t = Double(i) * hop; guard t >= from, t <= to, free(t) else { continue }
            let w = loudness[max(0, i - 2)...min(loudness.count - 1, i + 2)], v = w.reduce(0, +) / Double(w.count)
            if v > (best?.v ?? 0.01) { best = (t, v) }
        }
        if let best { return best.t }
        let edges = ([from] + taken.sorted() + [to]), gaps = zip(edges, edges.dropFirst()).map { ($0 + $1) / 2 }
        return zip(gaps, zip(edges, edges.dropFirst()).map { $1 - $0 }).filter { free($0.0) }.max { $0.1 < $1.1 }?.0
    }
    /// When each joke lands in the finished video, and how long that is: every freeze pushes the rest back. Pure. Jokes in time order.
    static func times(_ jokes: [Joke], start: Double, end: Double) -> (at: [Double], total: Double) {
        var out: [Double] = [], more = 0.0
        for j in jokes { out.append(j.at - start + more); more += kind(j.kind).freeze }
        let last = jokes.last.map { $0.kind == "rimshot" ? $0.at : end } ?? end
        return (out, last - start + more)
    }
}

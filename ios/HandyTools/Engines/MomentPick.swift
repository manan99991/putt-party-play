import Foundation

/// "Pick a moment": which instants of a video are worth keeping as a photo (25 Dec, Manan: the still tool didn't pick the most
/// amazing moment). Each sampled frame is described by what the phone saw in it — how crisp it is, whether people in it smile and
/// have their eyes open, how good the face shot is, Apple's own aesthetics score, how much is happening, how loud it is — and
/// this turns those into a score and the best few moments to choose from.
///
/// Pure, so it is unit-tested and run off the phone (tools/moments_ref.py is its line-for-line twin), and the same rule as
/// Android's MomentPick.kt.
enum MomentPick {
    /// What was seen in one sampled frame. nil = not known (that reader isn't on this phone), which counts as middling, never as bad.
    struct Frame: Equatable {
        var t: Double
        /// 0…1: how much fine detail a light blur takes away. A blurred or shaken frame has little left to lose (≈0.1); a crisp one ≈0.4–0.6.
        var crisp: Double
        /// Average brightness 0…255.
        var luma: Double
        var faces: Int = 0
        /// The best face's smile, 0…1.
        var smile: Double? = nil
        /// Eyes open, 0…1 (both eyes of the best face).
        var eyesOpen: Double? = nil
        /// How good a shot of the face it is, 0…1 (Vision's face capture quality).
        var faceQuality: Double? = nil
        /// Apple's aesthetics score, −1…1.
        var aesthetics: Double? = nil
        /// How different this frame is from BOTH its neighbours (the smaller of the two), so it peaks inside the action, not after it.
        var motion: Double = 0
        /// Loudness around this instant (RMS).
        var loud: Double = 0
        /// A tiny grey copy (any fixed size), to tell two moments that look the same apart from two that don't.
        var thumb: [UInt8] = []
    }

    struct Moment: Equatable {
        var t: Double
        var score: Double
        /// Why it was picked, in a few plain words ("Big smile", "Loudest moment").
        var why: String
    }

    static func crispScore(_ c: Double) -> Double { min(1, max(0, (c - 0.15) / 0.25)) }

    private static func quantile(_ v: [Double], _ q: Double) -> Double {
        guard !v.isEmpty else { return 0 }
        let s = v.sorted(); return s[min(s.count - 1, Int(q * Double(s.count - 1) + 0.5))]
    }

    /// One score per frame.
    static func scores(_ f: [Frame]) -> [Double] {
        let mot = f.map(\.motion), mMax = mot.max() ?? 0, mMed = quantile(mot, 0.5)
        let loud = f.map(\.loud), lMax = loud.max() ?? 0, lMed = quantile(loud, 0.5)
        let anyFace = f.contains { $0.faces > 0 }
        return f.map { x in
            let sh = crispScore(x.crisp)
            // Motion and sound only count when there is a real peak, not when the whole clip is busy or loud.
            let mo = mMax > 0 && mMax > 2.5 * mMed + 1e-6 ? x.motion / mMax : 0
            let lo = lMax > 0 && lMax > 3 * lMed + 1e-6 ? max(0, (x.loud - lMed) / (lMax - lMed)) : 0
            var face = 0.0
            if x.faces > 0 { face = 0.35 * (x.smile ?? 0.3) + 0.30 * (x.eyesOpen ?? 0.5) + 0.15 * (x.faceQuality ?? 0.5) }
            let aes = x.aesthetics.map { ($0 + 1) / 2 } ?? 0.5
            var s = 0.30 * sh + face + 0.10 * aes + 0.12 * mo * (sh > 0.5 ? 1 : 0.5) + 0.15 * lo
            if sh < 0.45 { s *= 0.5 }                       // blurred or shaken
            if x.luma < 25 || x.luma > 235 { s *= 0.15 }    // black, a fade, or blown out
            if anyFace && x.faces == 0 { s *= 0.6 }         // a clip of people: a frame without them is rarely the one
            return s
        }
    }

    static func same(_ a: [UInt8], _ b: [UInt8]) -> Double {
        guard !a.isEmpty, a.count == b.count else { return 255 }
        var d = 0; for i in a.indices { d += abs(Int(a[i]) - Int(b[i])) }
        return Double(d) / Double(a.count)
    }

    /// The best moment first, then up to `k − 1` others worth a look: apart in time, at least 55% as good, and not the same picture again.
    static func pick(_ f: [Frame], length: Double, k: Int = 4) -> [Moment] {
        let sc = scores(f), gap = max(0.5, length / 10)
        var chosen: [Int] = []
        for i in sc.indices.sorted(by: { sc[$0] > sc[$1] }) {
            if let top = chosen.first, sc[i] < 0.55 * sc[top] { break }
            if chosen.allSatisfy({ abs(f[i].t - f[$0].t) >= gap && same(f[i].thumb, f[$0].thumb) >= 6 }) { chosen.append(i) }
            if chosen.count == k { break }
        }
        return chosen.map { Moment(t: f[$0].t, score: sc[$0], why: why(f[$0], in: f)) }
    }

    /// The one or two things that make this frame stand out, in plain words.
    static func why(_ x: Frame, in all: [Frame]) -> String {
        var r: [String] = []
        if x.faces > 0, (x.smile ?? 0) >= 0.6 { r.append(x.faces > 1 ? "Smiles" : "Big smile") }
        if x.faces > 0, (x.eyesOpen ?? 0) >= 0.7, r.count < 2 { r.append("Eyes open") }
        let lMax = all.map(\.loud).max() ?? 0, mMax = all.map(\.motion).max() ?? 0
        if r.count < 2, lMax > 0, x.loud >= 0.9 * lMax, lMax > 3 * quantile(all.map(\.loud), 0.5) { r.append("Loudest moment") }
        if r.count < 2, mMax > 0, x.motion >= 0.9 * mMax, mMax > 2.5 * quantile(all.map(\.motion), 0.5) { r.append("Most action") }
        if r.isEmpty { r.append(crispScore(x.crisp) >= 0.8 ? "Sharpest" : "Clear shot") }
        return r.joined(separator: " · ")
    }

    /// When to look: `n` instants from 3% to 97% of the clip (fades and title cards sit at the very ends). 16 to 40 frames.
    static func sampleTimes(length: Double) -> [Double] {
        guard length > 0.2 else { return [max(0, length / 2)] }
        let n = Int(min(40, max(16, length * 4))), lo = length * 0.03, hi = length * 0.97
        return (0..<n).map { lo + (hi - lo) * Double($0) / Double(n - 1) }
    }

    /// Loudness (RMS) of 0.1 s windows → the loudest within ±0.2 s of `t`.
    static func loudness(at t: Double, windows: [Double], step: Double = 0.1) -> Double {
        guard !windows.isEmpty else { return 0 }
        let c = Int(t / step), a = max(0, c - 2), b = min(windows.count - 1, c + 2)
        return a <= b ? windows[a...b].max() ?? 0 : 0
    }

    /// Crispness of a grey picture (row-major, w×h): 1 − (detail left after a 3×3 box blur) / (detail before).
    static func crispness(_ px: [UInt8], w: Int, h: Int) -> Double {
        guard w > 3, h > 3, px.count >= w * h else { return 0 }
        func energy(_ g: [Double]) -> Double {
            var e = 0.0
            for y in 0..<h { for x in 0..<w {
                let i = y * w + x
                if x < w - 1 { let d = g[i + 1] - g[i]; e += d * d }
                if y < h - 1 { let d = g[i + w] - g[i]; e += d * d }
            } }
            return e / Double(w * h)
        }
        let g = px.prefix(w * h).map(Double.init)
        var b = g
        for y in 0..<h { for x in 0..<w {
            var s = 0.0, n = 0.0
            for dy in -1...1 { for dx in -1...1 { let yy = y + dy, xx = x + dx; if yy >= 0, yy < h, xx >= 0, xx < w { s += g[yy * w + xx]; n += 1 } } }
            b[y * w + x] = s / n
        } }
        let e = energy(g); return e < 1e-6 ? 0 : max(0, 1 - energy(b) / e)
    }

    /// Mean absolute difference of two equal-size grey pictures.
    static func difference(_ a: [UInt8], _ b: [UInt8]) -> Double { a.isEmpty || a.count != b.count ? 0 : same(a, b) }

    /// Each frame's motion: the smaller of its differences to the frame before and after.
    static func withMotion(_ f: [Frame]) -> [Frame] {
        var out = f
        // The first and last frame have only one neighbour, so nothing to say they're inside the action: 0.
        for i in f.indices where i > 0 && i < f.count - 1 {
            out[i].motion = min(difference(f[i].thumb, f[i - 1].thumb), difference(f[i].thumb, f[i + 1].thumb))
        }
        return out
    }
}

import Foundation
import UIKit

/// Find My Phone (11 Dec, Manan: "people lose their phones all the time — clap and it rings"). Two listeners that run on
/// the microphone's raw samples, on the phone, nothing recorded or kept:
/// - `Claps`: three to six claps in a steady rhythm, out of quiet, that then stop. Tuned off-device on synthetic claps,
///   speech, music, typing, knocking and room noise (scratchpad prototype v9): no false alarm in 80 twelve-second clips,
///   every clean clap pattern found.
/// - `Whistle`: one clear whistle held for half a second.
enum PhoneFinder {

    /// Phone Guard: has a phone that was lying still been picked up? `baseline` and `now` are gravity readings in g
    /// (the accelerometer at rest). Picked up = tilted more than 20°, or jolted by more than 0.3 g.
    static func moved(baseline b: (x: Double, y: Double, z: Double), now n: (x: Double, y: Double, z: Double)) -> Bool {
        let bl = (b.x * b.x + b.y * b.y + b.z * b.z).squareRoot(), nl = (n.x * n.x + n.y * n.y + n.z * n.z).squareRoot()
        guard bl > 0.1, nl > 0.01 else { return false }
        if abs(nl - 1) > 0.3 { return true }
        let cos = (b.x * n.x + b.y * n.y + b.z * n.z) / (bl * nl)
        return acos(max(-1, min(1, cos))) * 180 / .pi > 20
    }

    /// Claps. Per 10 ms frame it measures how bright the sound is (the energy of the sample-to-sample change: a clap is
    /// a sharp crack, a voice or a thump is not), keeps a slow floor for the room, and marks a "sharp sound" that rises
    /// fast and dies within ~90 ms. A clap pattern is 3–6 of them, similar in loudness, 0.18–0.9 s apart and evenly
    /// spaced, with nothing as sharp in the 0.8 s before; it fires one second after the last clap if nothing as sharp
    /// follows (music and speech keep going; a person stops).
    final class Claps {
        let sampleRate: Double
        /// How many claps make a call (3 by default).
        var needed: Int
        /// 0.5 (needs loud claps) … 2 (hears soft, far claps).
        var sensitivity: Double

        private let frame: Int
        private var pending: [Float] = []
        private var last: Float = 0
        private var floor: Double = 0.002
        private var prev: Double = 0
        private var now: Double = 0
        private var cand: (peak: Double, t: Double, frames: Int, bright: Double)?
        /// Every sharp sound in the last 6 s: when, how loud, how bright.
        private var peaks: [(t: Double, p: Double, b: Double)] = []
        /// A clap pattern that has just ended; it rings if nothing as loud follows within a second.
        private var armed: (t: Double, level: Double)?

        init(sampleRate: Double, needed: Int = 3, sensitivity: Double = 1) {
            self.sampleRate = sampleRate; self.needed = needed; self.sensitivity = sensitivity
            frame = max(64, Int(sampleRate / 100))
        }

        /// Feed samples (any count). Returns true when a clap pattern has just been heard.
        func feed(_ x: [Float]) -> Bool {
            pending.append(contentsOf: x)
            var heard = false
            var start = 0
            while pending.count - start >= frame {
                let f = pending[start..<(start + frame)]; start += frame
                var dd = 0.0, ee = 0.0, l = last
                for v in f { let d = Double(v - l); dd += d * d; ee += Double(v) * Double(v); l = v }
                last = l
                let h = (dd / Double(frame)).squareRoot() + 1e-7
                let r = (ee / Double(frame)).squareRoot() + 1e-7
                now += Double(frame) / sampleRate
                if let c = cand {
                    let peak = max(c.peak, h), bright = max(c.bright, h / r)
                    if h < 0.3 * peak && c.frames >= 1 { cand = nil; sharp(at: c.t, peak: peak, bright: bright) }
                    else if c.frames >= 9 { cand = nil }   // too long to be a clap
                    else { cand = (peak, c.t, c.frames + 1, bright) }
                } else if h > max(floor * 4 / sensitivity, 0.006 / sensitivity), h > prev * 1.8 {
                    cand = (h, now, 0, h / r)
                }
                if cand == nil {
                    floor = h > floor ? floor * 0.995 + h * 0.005 : floor * 0.95 + h * 0.05
                    floor = max(floor, 0.0005)
                }
                prev = h
                if let a = armed, now - a.t >= 1.0 { armed = nil; peaks = []; heard = true }
            }
            pending.removeFirst(start)
            return heard
        }

        private func median(_ v: [Double]) -> Double {
            guard !v.isEmpty else { return 0 }
            let s = v.sorted(); return s.count % 2 == 1 ? s[s.count / 2] : (s[s.count / 2 - 1] + s[s.count / 2]) / 2
        }

        /// 12 Dec: one running streak let early music beats hijack the first clap (a clap landing on a drum hit joined
        /// the beats' streak, leaving two). Now every bright, sharp sound searches back through the last 6 s for the best
        /// evenly spaced run of `needed`…6 similar bangs ending on it, louder than the other sounds around it, with
        /// nothing as loud just before. Tuned off-device (scratchpad clap/v11): every test on 13 sound sets, 0 false
        /// alarms in 160 clips of speech, music, typing and knocking, and more clap runs caught over music.
        private func sharp(at t0: Double, peak: Double, bright: Double) {
            var kept: [(t: Double, p: Double, b: Double)] = []
            for e in peaks where t0 - e.t < 6 { kept.append(e) }
            kept.append((t0, peak, bright))
            peaks = kept

            var bestLength = 0
            var bestLevel = 0.0
            if bright >= 0.5 {
                var sharpOnes: [(t: Double, p: Double)] = []
                for e in peaks where e.b >= 0.5 { sharpOnes.append((e.t, e.p)) }
                var chains: [[(t: Double, p: Double)]] = []
                grow([(t0, peak)], from: sharpOnes, end: peak, into: &chains)
                for chain in chains {
                    guard let level = judge(chain) else { continue }
                    if chain.count > bestLength || (chain.count == bestLength && level > bestLevel) {
                        bestLength = chain.count
                        bestLevel = level
                    }
                }
            }
            if bestLength > 0 {
                armed = (t0, bestLevel)
            } else if let a = armed, peak >= 0.8 * a.level {
                armed = nil   // something else as sharp: not a clean call
            }
        }

        /// Every run that ends with `chain`, extended backwards one bang at a time (gap 0.18–0.9 s, loudness within
        /// half to double the last bang), kept when it has at least `needed` bangs. At most 7 deep.
        private func grow(_ chain: [(t: Double, p: Double)], from events: [(t: Double, p: Double)], end: Double,
                          into out: inout [[(t: Double, p: Double)]]) {
            if chain.count >= needed { out.append(chain) }
            if chain.count >= 7 { return }
            let first = chain[0]
            var i = events.count - 1
            while i >= 0 {
                let e = events[i]
                i -= 1
                let gap = first.t - e.t
                if gap <= 0.18 { continue }
                if gap >= 0.9 { break }
                if e.p >= 0.5 * end && e.p <= 2 * end {
                    var longer: [(t: Double, p: Double)] = [e]
                    longer.append(contentsOf: chain)
                    grow(longer, from: events, end: end, into: &out)
                }
            }
        }

        /// The run's typical loudness when it sounds like someone clapping, nil when it doesn't.
        private func judge(_ chain: [(t: Double, p: Double)]) -> Double? {
            if chain.count > 6 { return nil }                       // claps stop; music doesn't
            var gaps: [Double] = []
            for i in 1..<chain.count { gaps.append(chain[i].t - chain[i - 1].t) }
            guard let longest = gaps.max(), let shortest = gaps.min(), longest < 2 * shortest else { return nil }
            var loud: [Double] = []
            for c in chain { loud.append(c.p) }
            let level = median(loud)
            guard let top = loud.max(), let low = loud.min(), top <= 2.5 * low else { return nil }
            let start = chain[0].t
            let finish = chain[chain.count - 1].t
            var around: [Double] = []
            for e in peaks {
                var inChain = false
                for c in chain where c.t == e.t { inChain = true }
                if inChain { continue }
                if e.t >= start - 0.8 && e.t <= finish { around.append(e.p) }
                if e.t >= start - 0.8 && e.t < start - 0.02 && e.p >= 0.8 * level { return nil }   // a bang just before: not the start
            }
            if around.count >= 2 {
                let room = median(around)
                if level < 1.4 * room || low < 1.15 * room { return nil }   // must stand out from the other sounds
            }
            return level
        }
    }

    /// A whistle: a near-pure tone between 700 Hz and 4.2 kHz (zero crossings give the pitch, and the wave must repeat
    /// itself at that pitch), steady to within 12% from one 20 ms slice to the next, held for half a second.
    final class Whistle {
        let sampleRate: Double
        var sensitivity: Double
        private let frame: Int
        private var pending: [Float] = []
        private var run = 0
        private var pitch = 0.0

        init(sampleRate: Double, sensitivity: Double = 1) {
            self.sampleRate = sampleRate; self.sensitivity = sensitivity
            frame = max(128, Int(sampleRate * 0.02))
        }

        func feed(_ x: [Float]) -> Bool {
            pending.append(contentsOf: x)
            var heard = false, start = 0
            while pending.count - start >= frame {
                let w = Array(pending[start..<(start + frame)]); start += frame
                var ee = 0.0; for v in w { ee += Double(v) * Double(v) }
                let rms = (ee / Double(frame)).squareRoot()
                var ok = false
                if rms > 0.01 / sensitivity {
                    var zc = 0
                    for i in 1..<w.count where (w[i] < 0) != (w[i - 1] < 0) { zc += 1 }
                    let f = Double(zc) * sampleRate / Double(2 * frame)
                    if f >= 700, f <= 4200 {
                        let lag = Int((sampleRate / f).rounded())
                        if lag > 0, lag < w.count / 2 {
                            var ab = 0.0, aa = 0.0, bb = 0.0
                            for i in 0..<(w.count - lag) { let a = Double(w[i]), b = Double(w[i + lag]); ab += a * b; aa += a * a; bb += b * b }
                            let c = ab / ((aa * bb).squareRoot() + 1e-12)
                            if c > 0.85, run == 0 || abs(f - pitch) < 0.12 * pitch { ok = true; pitch = f }
                        }
                    }
                }
                run = ok ? run + 1 : 0
                if Double(run) * Double(frame) / sampleRate >= 0.5 { run = 0; heard = true }
            }
            pending.removeFirst(start)
            return heard
        }
    }
}

/// "If found, please call…" (11 Dec): a Lock Screen picture with a number to call, so whoever finds the phone can
/// reach its owner without unlocking it. iOS doesn't let an app set the wallpaper, so Tenzy makes the picture at
/// the screen's own size, saves it, and shows the three taps to set it. The words sit in the lower middle, below the
/// clock and above the Flashlight and Camera buttons.
enum LostScreen {
    static func render(phone: String, note: String, photo: UIImage?, size: CGSize, scale: CGFloat = 1) -> UIImage {
        let f = UIGraphicsImageRendererFormat(); f.scale = scale; f.opaque = true
        return UIGraphicsImageRenderer(size: size, format: f).image { ctx in
            if let photo, photo.size.width > 0, photo.size.height > 0 {
                let s = max(size.width / photo.size.width, size.height / photo.size.height)
                let w = photo.size.width * s, h = photo.size.height * s
                photo.draw(in: CGRect(x: (size.width - w) / 2, y: (size.height - h) / 2, width: w, height: h))
            } else {
                let colors = [UIColor(red: 0.29, green: 0.20, blue: 0.85, alpha: 1).cgColor, UIColor(red: 0.08, green: 0.06, blue: 0.22, alpha: 1).cgColor] as CFArray
                if let g = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: colors, locations: [0, 1]) {
                    ctx.cgContext.drawLinearGradient(g, start: .zero, end: CGPoint(x: size.width * 0.4, y: size.height), options: [])
                }
            }
            // The card: rounded, dark glass, in the lower middle.
            let w = size.width * 0.84, h = size.height * 0.17
            let card = CGRect(x: (size.width - w) / 2, y: size.height * 0.58, width: w, height: h)
            UIColor.black.withAlphaComponent(0.55).setFill()
            UIBezierPath(roundedRect: card, cornerRadius: size.width * 0.06).fill()
            let center = NSMutableParagraphStyle(); center.alignment = .center
            func draw(_ s: String, _ size: CGFloat, _ weight: UIFont.Weight, _ y: CGFloat) {
                let a: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: size, weight: weight), .foregroundColor: UIColor.white, .paragraphStyle: center]
                (s as NSString).draw(in: CGRect(x: card.minX + 12, y: y, width: card.width - 24, height: size * 1.4), withAttributes: a)
            }
            let u = size.width / 100
            draw(L("If found, please call"), u * 5.2, .semibold, card.minY + h * 0.16)
            draw(phone, u * 8.6, .bold, card.minY + h * 0.38)
            if !note.isEmpty { draw(note, u * 4.4, .regular, card.minY + h * 0.70) }
        }
    }
}

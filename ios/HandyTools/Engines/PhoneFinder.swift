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
    ///
    /// v12 (14 Dec, Manan's phone rang by itself while he wasn't clapping): speech and TV set v11 off. Off-device
    /// (scratchpad clap/bench.py, 12 seeds each) v11 rang on 6/12 talk clips, 3/12 TV, 5/12 TV in a quiet room and
    /// 8/12 talk in a quiet room: a "p", "t" or "k" is a sharp crack too, and three of them in a row look like claps.
    /// Three checks now, all 0/12 there, with every Swift test and every near / 3 m clap run still ringing:
    /// - Each bang waits 120 ms to hear what follows it. A consonant is followed by its vowel (as loud as the burst,
    ///   louder than just before it); a clap dies away. A run may hold at most one such "voiced" bang.
    /// - Between the claps it must be clearly quieter than the claps (90th percentile of the brightness < 35%).
    /// - And quieter again in the second after the last clap: a person stops, a TV keeps talking.
    final class Claps {
        let sampleRate: Double
        /// How many claps make a call (3 by default).
        var needed: Int
        /// 0.5 (needs loud claps) … 2 (hears soft, far claps).
        var sensitivity: Double

        private struct Bang { let t: Double; let p: Double; let voiced: Bool }
        private struct Frame { let t: Double; let h: Double; let r: Double }

        private let frame: Int
        private var pending: [Float] = []
        private var last: Float = 0
        private var floor: Double = 0.002
        private var prev: Double = 0
        private var now: Double = 0
        private var cand: (peak: Double, t: Double, frames: Int, bright: Double)?
        /// Every sharp sound in the last 6 s: when, how loud, how bright, and whether a vowel followed it.
        private var peaks: [(t: Double, p: Double, b: Double, voiced: Bool)] = []
        /// A clap pattern that has just ended; it rings if nothing as loud follows within a second.
        private var armed: (t: Double, level: Double)?
        /// The last 6.5 s of frames (brightness h, loudness r), to hear what is between and after the bangs.
        private var hist: [Frame] = []
        /// Bangs waiting 120 ms to hear what follows them.
        private var waiting: [(t: Double, peak: Double, bright: Double)] = []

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
                if step(h: h, r: r) { heard = true }
            }
            pending.removeFirst(start)
            return heard
        }

        private func step(h: Double, r: Double) -> Bool {
            var heard = false
            now += Double(frame) / sampleRate
            hist.append(Frame(t: now, h: h, r: r))
            var drop = 0
            while drop < hist.count && now - hist[drop].t > 6.5 { drop += 1 }
            if drop > 0 { hist.removeFirst(drop) }
            while let w = waiting.first, now - w.t >= 0.12 {
                waiting.removeFirst()
                sharp(at: w.t, peak: w.peak, bright: w.bright, voiced: voiced(at: w.t))
            }
            if let c = cand {
                let peak = max(c.peak, h), bright = max(c.bright, h / r)
                if h < 0.3 * peak && c.frames >= 1 { cand = nil; waiting.append((c.t, peak, bright)) }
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
            if let a = armed, now - a.t >= 1.0 {
                let ok = stoppedAfter(a.t, level: a.level)
                armed = nil; peaks = []
                if ok { heard = true }
            }
            return heard
        }

        private func median(_ v: [Double]) -> Double {
            guard !v.isEmpty else { return 0 }
            let s = v.sorted(); return s.count % 2 == 1 ? s[s.count / 2] : (s[s.count / 2 - 1] + s[s.count / 2]) / 2
        }

        /// The value 90% of `v` sit below (linear between neighbours, like numpy's percentile).
        static func p90(_ v: [Double]) -> Double {
            guard !v.isEmpty else { return 0 }
            let s = v.sorted()
            let pos = 0.9 * Double(s.count - 1)
            let lo = Int(pos)
            let hi = min(lo + 1, s.count - 1)
            let frac = pos - Double(lo)
            return s[lo] + (s[hi] - s[lo]) * frac
        }

        /// A consonant starts a syllable: 40–110 ms after it the sound is as loud as the burst itself (the vowel) and
        /// louder than just before it. A clap dies away into the room.
        private func voiced(at t0: Double) -> Bool {
            var before: [Double] = []
            var bangPeak = 0.0
            var afterSum = 0.0
            var afterCount = 0
            for f in hist {
                if f.t >= t0 - 0.06 && f.t < t0 - 0.005 { before.append(f.r) }
                if f.t >= t0 - 0.005 && f.t < t0 + 0.035 { bangPeak = max(bangPeak, f.r) }
                if f.t >= t0 + 0.04 && f.t < t0 + 0.11 { afterSum += f.r; afterCount += 1 }
            }
            guard bangPeak > 0, afterCount > 0 else { return false }
            let rb = before.isEmpty ? 0 : median(before)
            let ra = afterSum / Double(afterCount)
            return ra > 0.45 * bangPeak && ra > 1.6 * rb
        }

        /// The second after the last clap must be quiet too: a person stops, a TV keeps going.
        private func stoppedAfter(_ t0: Double, level: Double) -> Bool {
            var after: [Double] = []
            for f in hist where f.t > t0 + 0.15 && f.t <= t0 + 1.0 { after.append(f.h) }
            if after.isEmpty { return true }
            return Self.p90(after) < 0.35 * level
        }

        /// 12 Dec: one running streak let early music beats hijack the first clap (a clap landing on a drum hit joined
        /// the beats' streak, leaving two). Now every bright, sharp sound searches back through the last 6 s for the best
        /// evenly spaced run of `needed`…6 similar bangs ending on it, louder than the other sounds around it, with
        /// nothing as loud just before. Tuned off-device (scratchpad clap/v11): every test on 13 sound sets, 0 false
        /// alarms in 160 clips of speech, music, typing and knocking, and more clap runs caught over music.
        private func sharp(at t0: Double, peak: Double, bright: Double, voiced: Bool) {
            var kept: [(t: Double, p: Double, b: Double, voiced: Bool)] = []
            for e in peaks where t0 - e.t < 6 { kept.append(e) }
            kept.append((t0, peak, bright, voiced))
            peaks = kept

            var bestLength = 0
            var bestLevel = 0.0
            if bright >= 0.5 {
                var sharpOnes: [Bang] = []
                for e in peaks where e.b >= 0.5 { sharpOnes.append(Bang(t: e.t, p: e.p, voiced: e.voiced)) }
                var chains: [[Bang]] = []
                grow([Bang(t: t0, p: peak, voiced: voiced)], from: sharpOnes, end: peak, into: &chains)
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
        private func grow(_ chain: [Bang], from events: [Bang], end: Double, into out: inout [[Bang]]) {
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
                    var longer: [Bang] = [e]
                    longer.append(contentsOf: chain)
                    grow(longer, from: events, end: end, into: &out)
                }
            }
        }

        /// The run's typical loudness when it sounds like someone clapping, nil when it doesn't.
        private func judge(_ chain: [Bang]) -> Double? {
            if chain.count > 6 { return nil }                       // claps stop; music doesn't
            var voicedCount = 0
            for c in chain where c.voiced { voicedCount += 1 }
            if voicedCount > 1 { return nil }                       // syllables, not claps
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
            // Between the claps it must be clearly quieter than the claps (each clap's own 150 ms left out).
            var between: [Double] = []
            for f in hist where f.t > start && f.t < finish {
                var nearClap = false
                for c in chain where f.t >= c.t - 0.02 && f.t <= c.t + 0.15 { nearClap = true }
                if !nearClap { between.append(f.h) }
            }
            if !between.isEmpty && Self.p90(between) > 0.35 * level { return nil }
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

/// Ringing at full volume, then putting the phone's volume back (14 Dec, Manan: his media volume was at zero, so Tenzy
/// heard his claps and rang without a sound). Pure, so the unit tests cover every case; FindPhone moves the real volume.
struct VolumeBoost {
    /// The level before ringing began (0…1), kept until the ringing stops.
    private(set) var saved: Float?
    /// What Tenzy set it to.
    private(set) var setTo: Float?

    /// Ringing starts: remember the level (only the first time, if it rings again before stopping) and ring at full.
    mutating func begin(current: Float) -> Float {
        if saved == nil { saved = current }
        setTo = 1
        return 1
    }

    /// Ringing stops: the level to put back, or nil when there is nothing to put back, or when the person moved the
    /// volume themselves while it rang (their choice wins).
    mutating func end(current: Float) -> Float? {
        let s = saved
        let t = setTo
        saved = nil
        setTo = nil
        guard let s, let t else { return nil }
        if abs(current - t) > 0.07 { return nil }
        if abs(current - s) < 0.001 { return nil }
        return s
    }
}

/// The evening reminder (14 Dec): when Find My Phone is off, one quiet note at 8 PM, the next evening only.
enum FindNudge {
    static let hour = 20
    /// The next `hour`:00 strictly after `now`.
    static func next(after now: Date, hour: Int = FindNudge.hour, calendar: Calendar = .current) -> Date {
        var c = calendar.dateComponents([.year, .month, .day], from: now)
        c.hour = hour; c.minute = 0; c.second = 0
        let today = calendar.date(from: c) ?? now
        if today > now { return today }
        return calendar.date(byAdding: .day, value: 1, to: today) ?? today.addingTimeInterval(86_400)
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

import Foundation
import AVFoundation
import Accelerate

/// Audio editing on-device: trim to a slice, fade the ends, cut long pauses ("dead air") and even out the
/// volume. Entirely on the phone, nothing uploaded. The source may be an audio file or a video (its audio
/// track is used), matching the other audio tools.
///
/// 4 Dec rebuild: no length limit. A quick low-rate pass (`analyze`) builds the loudness envelope that drives
/// the waveform, the pause finder and the volume match; the render then streams the slice through once,
/// chunk by chunk (`AudioStream`), so an hour-long recording never has to fit in memory.
///
/// The sample-level helpers (fades, silence finding, keep segments, `process`) stay as small pure functions
/// so they're unit-tested directly on buffers.
enum AudioEdit {

    /// What to do to the clip. `end <= 0` (or past the clip) means "to the end".
    struct Options {
        var start: Double = 0           // seconds
        var end: Double = 0             // seconds; <= 0 → to the end
        var fadeIn: Double = 0          // seconds
        var fadeOut: Double = 0         // seconds
        var removeSilence: Bool = false
        var silenceThresholdDB: Double? = nil  // nil → fitted to the recording's own noise floor
        var minSilence: Double = 0.5           // only gaps at least this long are cut
        var keepPause: Double = 0              // seconds of each cut gap left in, so speech still breathes
        var normalize: Bool = false            // bring the voice to a steady, clear level
        var cutOut: Bool = false               // take the chosen part OUT and join what's on either side of it
    }

    enum Failure: Error {
        case noAudioTrack, cannotRead, cannotWrite, empty

        var message: String {
            switch self {
            case .noAudioTrack: return "That file has no sound Tenzy can read. Try another file, or a video with sound."
            case .cannotRead:   return "Tenzy couldn't read this file's sound. Try saving it again from the app it came from."
            case .cannotWrite:  return "Your phone ran out of room to save the clip. Free some space and tap Make the clip again."
            case .empty:        return "Those settings leave nothing to keep. Drag the handles further apart."
            }
        }
    }

    // MARK: - Analysis (one fast pass, drives the waveform, pauses and volume)

    /// The loudness of the whole recording in 20 ms steps, read once at a low rate.
    struct Analysis {
        static let window = 0.02
        let duration: Double
        let env: [Float]          // RMS per 20 ms window (linear, mono)
        let peak: Float           // loudest sample seen (mono, analysis rate)

        private func dB(_ x: Float) -> Double { 20 * log10(Double(max(x, 1e-6))) }
        private func idx(_ t: Double) -> Int { max(0, min(env.count, Int(t / Self.window))) }

        /// Where "quiet" starts for this recording: just above its own background, never so high that soft
        /// words count as silence. Falls back to -40 dBFS when the clip has no clear quiet stretches.
        var quietDB: Double {
            guard env.count > 10 else { return -40 }
            let s = env.sorted()
            let lo = dB(s[Int(Double(s.count) * 0.1)]), hi = dB(s[Int(Double(s.count) * 0.8)])
            guard hi - lo >= 15 else { return -40 }
            return min(-28, max(-55, min(lo + 8, hi - 14)))
        }

        /// Long pauses inside `from…to` (seconds), each shortened by `keep` so a natural breath stays.
        func pauses(from: Double, to: Double, minSilence: Double = 0.5, keep: Double = 0.3,
                    thresholdDB: Double? = nil) -> [Range<Double>] {
            let thr = Float(pow(10, (thresholdDB ?? quietDB) / 20))
            let a = idx(from), b = idx(to)
            guard b > a else { return [] }
            var out: [Range<Double>] = []
            var w = a
            while w < b {
                guard env[w] < thr else { w += 1; continue }
                var e = w
                while e < b, env[e] < thr { e += 1 }
                let lo = max(from, Double(w) * Self.window), hi = min(to, Double(e) * Self.window)
                if hi - lo >= minSilence {
                    let half = keep / 2
                    if hi - lo - keep > 0.05 { out.append((lo + half)..<(hi - half)) }
                }
                w = e
            }
            return out
        }

        /// The stretch between the first and last real sound — what's left after skipping quiet ends.
        /// Keeps a 0.15 s lead-in so the first word isn't clipped.
        func soundSpan() -> (start: Double, end: Double) {
            let thr = Float(pow(10, quietDB / 20))
            guard let f = env.firstIndex(where: { $0 >= thr }), let l = env.lastIndex(where: { $0 >= thr }) else {
                return (0, duration)
            }
            let s = max(0, Double(f) * Self.window - 0.15)
            let e = min(duration, Double(l + 1) * Self.window + 0.25)
            return e - s > 1 ? (s, e) : (0, duration)
        }

        /// Gain that brings the spoken / played parts of `from…to` to a clear, steady level (-20 dBFS RMS),
        /// between -6 dB and +15 dB. 1 means "already right".
        func boost(from: Double, to: Double, lowest: Double = -6) -> Float {
            let thr = Float(pow(10, quietDB / 20))
            var sum = 0.0, n = 0
            for w in idx(from)..<max(idx(from), idx(to)) where env[w] >= thr { sum += Double(env[w] * env[w]); n += 1 }
            guard n > 0 else { return 1 }
            let level = 10 * log10(sum / Double(n))
            var g = min(15, max(lowest, -20 - level))
            if abs(g) < 1 { g = 0 }
            return Float(pow(10, g / 20))
        }

        /// `n` bar heights (0…1) for drawing the waveform.
        func bars(_ n: Int) -> [Float] {
            guard n > 0, !env.isEmpty else { return [Float](repeating: 0.04, count: max(0, n)) }
            return (0..<n).map { i in
                let a = i * env.count / n, b = max(a + 1, (i + 1) * env.count / n)
                let m = env[a..<min(env.count, b)].max() ?? 0
                return Float(max(0.04, min(1, (dB(m) + 55) / 55)))
            }
        }
    }

    /// Read the whole track once at 16 kHz mono and build its `Analysis`. Reports 0…1 progress.
    static func analyze(_ src: URL, progress: ((Double) -> Void)? = nil) async -> Analysis? {
        guard let info = await AudioStream.info(src) else { return nil }
        let rate = 16_000.0, win = Int(rate * Analysis.window)
        var env: [Float] = []
        env.reserveCapacity(Int(info.duration / Analysis.window) + 8)
        var acc: Float = 0, n = 0, peak: Float = 0
        var lastTick = 0
        let ok = await AudioStream.read(src, rate: rate, channels: 1) { chunk, first in
            for x in chunk {
                acc += x * x; n += 1
                let a = abs(x); if a > peak { peak = a }
                if n == win { env.append(sqrt(acc / Float(win))); acc = 0; n = 0 }
            }
            let at = first + chunk.count
            if info.duration > 0, at - lastTick > Int(rate) * 20 {
                lastTick = at
                progress?(min(0.99, Double(at) / rate / info.duration))
            }
            return true
        }
        if n > 0 { env.append(sqrt(acc / Float(n))) }
        guard ok, !env.isEmpty else { return nil }
        progress?(1)
        let dur = info.duration > 0 ? info.duration : Double(env.count) * Analysis.window
        return Analysis(duration: dur, env: env, peak: peak)
    }

    // MARK: - Pure sample processing (unit-tested directly)

    /// Linear fade in over the first `fadeIn` seconds and fade out over the last `fadeOut` seconds, in
    /// place. A zero or negative duration is a no-op; durations longer than the clip are clamped.
    static func applyFades(_ x: inout [Float], rate: Double, fadeIn: Double, fadeOut: Double) {
        let n = x.count
        guard n > 0, rate > 0 else { return }
        let fi = min(n, max(0, Int(fadeIn * rate)))
        if fi > 0 { for i in 0..<fi { x[i] *= Float(i) / Float(fi) } }
        let fo = min(n, max(0, Int(fadeOut * rate)))
        if fo > 0 { for i in 0..<fo { x[n - 1 - i] *= Float(i) / Float(fo) } }
    }

    /// The sample ranges of `mono` that are quiet for at least `minSilence` seconds — the "dead air" to
    /// cut. RMS is measured in 20 ms windows; a run of silent windows at least `minSilence` long becomes
    /// one region. Returns an empty list when nothing qualifies.
    static func silentRegions(_ mono: [Float], rate: Double,
                              thresholdDB: Double = -40, minSilence: Double = 0.5) -> [Range<Int>] {
        guard !mono.isEmpty, rate > 0 else { return [] }
        let win = max(1, Int(rate * 0.02))                 // 20 ms windows
        let thr = Float(pow(10.0, thresholdDB / 20.0))     // dBFS → linear amplitude
        var silent: [Bool] = []
        var i = 0
        mono.withUnsafeBufferPointer { p in
            while i < mono.count {
                let end = min(mono.count, i + win)
                var sumsq: Float = 0
                vDSP_svesq(p.baseAddress! + i, 1, &sumsq, vDSP_Length(end - i))
                let rms = sqrt(sumsq / Float(end - i))
                silent.append(rms < thr)
                i += win
            }
        }
        let minWins = max(1, Int((minSilence / 0.02).rounded()))
        var regions: [Range<Int>] = []
        var w = 0
        while w < silent.count {
            if silent[w] {
                var e = w
                while e < silent.count, silent[e] { e += 1 }
                if e - w >= minWins {
                    let lo = w * win
                    let hi = min(mono.count, e * win)
                    regions.append(lo..<hi)
                }
                w = e
            } else {
                w += 1
            }
        }
        return regions
    }

    /// The complement of `cut` within `0..<total`: the segments to keep, in order, with the cut ranges
    /// removed. Overlapping or out-of-order cut ranges are handled safely.
    static func keepSegments(total: Int, cut: [Range<Int>]) -> [Range<Int>] {
        guard total > 0 else { return [] }
        let sorted = cut.sorted { $0.lowerBound < $1.lowerBound }
        var kept: [Range<Int>] = []
        var pos = 0
        for r in sorted {
            let lo = max(0, min(total, r.lowerBound))
            let hi = max(0, min(total, r.upperBound))
            if lo > pos { kept.append(pos..<lo) }
            pos = max(pos, hi)
        }
        if pos < total { kept.append(pos..<total) }
        return kept
    }

    /// Apply `options` to the decoded channels (one `[Float]` per channel, equal length). Trims to the
    /// chosen slice, removes silent gaps across all channels together (so they stay in sync), then fades
    /// the edges. Returns one processed `[Float]` per input channel (possibly empty when nothing remains).
    static func process(channels: [[Float]], rate: Double, options: Options) -> [[Float]] {
        guard let first = channels.first, !first.isEmpty, rate > 0 else {
            return channels.map { _ in [] }
        }
        let n = first.count
        let s0 = max(0, min(n, Int(options.start * rate)))
        let e0: Int
        if options.end <= 0 || options.end * rate >= Double(n) {
            e0 = n
        } else {
            e0 = max(s0, min(n, Int(options.end * rate)))
        }
        guard e0 > s0 else { return channels.map { _ in [] } }

        // Mono reference over the slice drives silence detection so every channel is cut identically.
        let span = e0 - s0
        var cut: [Range<Int>] = []
        if options.removeSilence {
            var mono = [Float](repeating: 0, count: span)
            for c in channels {
                for i in 0..<span { mono[i] += c[s0 + i] }
            }
            let inv = 1 / Float(channels.count)
            for i in 0..<span { mono[i] *= inv }
            cut = silentRegions(mono, rate: rate,
                                thresholdDB: options.silenceThresholdDB ?? -40, minSilence: options.minSilence)
            let half = Int(options.keepPause * rate / 2)
            if half > 0 { cut = cut.compactMap { $0.count > 2 * half ? ($0.lowerBound + half)..<($0.upperBound - half) : nil } }
        }
        let kept = keepSegments(total: span, cut: cut)

        var out = [[Float]](repeating: [], count: channels.count)
        for (ci, c) in channels.enumerated() {
            var acc = [Float]()
            acc.reserveCapacity(span)
            for r in kept {
                acc.append(contentsOf: c[(s0 + r.lowerBound)..<(s0 + r.upperBound)])
            }
            applyFades(&acc, rate: rate, fadeIn: options.fadeIn, fadeOut: options.fadeOut)
            out[ci] = acc
        }
        return out
    }

    // MARK: - File level (streaming, any length)

    /// The source-time stretches to keep, in order: the slice minus any long pauses.
    static func keepPlan(_ o: Options, duration: Double, analysis: Analysis?) -> [Range<Double>] {
        let from = max(0, min(duration, o.start))
        let to = (o.end <= 0 || o.end > duration) ? duration : max(from, o.end)
        guard to > from else { return [] }
        let parts = (o.cutOut ? [0..<from, to..<duration] : [from..<to]).filter { !$0.isEmpty }
        guard o.removeSilence, let a = analysis else { return parts }
        var kept: [Range<Double>] = []
        for part in parts {
            var pos = part.lowerBound
            for p in a.pauses(from: part.lowerBound, to: part.upperBound, minSilence: o.minSilence, keep: o.keepPause,
                              thresholdDB: o.silenceThresholdDB) {
                if p.lowerBound > pos { kept.append(pos..<p.lowerBound) }
                pos = max(pos, p.upperBound)
            }
            if pos < part.upperBound { kept.append(pos..<part.upperBound) }
        }
        return kept
    }

    /// Edit `src` per `options`, writing the result as `format` (M4A by default). Reports 0…1 `progress`.
    /// Pass the `analysis` the screen already made to skip re-reading the file.
    static func edit(_ src: URL, options: Options,
                     format: AudioConvert.Format = .m4a,
                     analysis: Analysis? = nil,
                     progress: ((Double) -> Void)? = nil) async -> Result<URL, Failure> {
        guard let info = await AudioStream.info(src) else { return .failure(.noAudioTrack) }
        var a = analysis
        let needs = options.removeSilence || options.normalize
        let lead = (needs && a == nil) ? 0.3 : 0.0
        if needs, a == nil {
            a = await analyze(src) { p in progress?(p * lead) }
            if a == nil { return .failure(.cannotRead) }
        }
        let duration = info.duration > 0 ? info.duration : (a?.duration ?? 0)
        guard duration > 0 else { return .failure(.noAudioTrack) }

        let rate = info.rate, ch = info.channels
        let plan = keepPlan(options, duration: duration, analysis: a)
        let segs: [Range<Int>] = plan.map { Int($0.lowerBound * rate)..<Int($0.upperBound * rate) }.filter { !$0.isEmpty }
        let total = segs.reduce(0) { $0 + $1.count }
        guard total > 0, let sliceA = segs.first?.lowerBound, let sliceB = segs.last?.upperBound else {
            return .failure(.empty)
        }
        let gain: Float = options.normalize ? (a?.boost(from: plan.first!.lowerBound, to: plan.last!.upperBound) ?? 1) : 1
        let fi = Int(max(0, options.fadeIn) * rate), fo = Int(max(0, options.fadeOut) * rate)
        let ramp = max(1, Int(0.006 * rate))     // 6 ms smoothing at every cut, so no clicks

        let out = VideoEngine.tempURL(format.ext)
        guard let w = AudioStream.Writer(url: out, settings: AudioStream.settings(format, rate: rate, channels: ch),
                                         channels: ch) else { return .failure(.cannotWrite) }
        var si = 0, o = 0
        var frame = [Float](repeating: 0, count: ch)
        let span = Double(max(1, sliceB - sliceA))
        var lastTick = 0
        let ok = await AudioStream.read(src, rate: rate, channels: ch,
                                        from: Double(sliceA) / rate, to: Double(sliceB) / rate + 0.05) { chunk, first in
            let frames = chunk.count / ch
            for k in 0..<frames {
                let f = first + k
                while si < segs.count, f >= segs[si].upperBound { si += 1 }
                if si >= segs.count { return false }
                let s = segs[si]
                guard f >= s.lowerBound else { continue }
                var g = gain
                if fi > 0, o < fi { g *= Float(o) / Float(fi) }
                if fo > 0, total - 1 - o < fo { g *= Float(total - 1 - o) / Float(fo) }
                if si > 0, f - s.lowerBound < ramp { g *= Float(f - s.lowerBound) / Float(ramp) }
                if si < segs.count - 1, s.upperBound - 1 - f < ramp { g *= Float(s.upperBound - 1 - f) / Float(ramp) }
                for c in 0..<ch {
                    let x = chunk[k * ch + c] * g
                    frame[c] = gain > 1 ? AudioStream.soften(x) : x
                }
                frame.withUnsafeBufferPointer { w.push($0.baseAddress!) }
                o += 1
            }
            if first - lastTick > Int(rate) * 15 {
                lastTick = first
                progress?(lead + (1 - lead) * min(0.99, Double(first - sliceA) / span))
            }
            return true
        }
        let written = w.finish()
        guard ok else { try? FileManager.default.removeItem(at: out); return .failure(.cannotRead) }
        guard written else { try? FileManager.default.removeItem(at: out); return .failure(.cannotWrite) }
        guard o > 0 else { try? FileManager.default.removeItem(at: out); return .failure(.empty) }
        progress?(1)
        return .success(out)
    }
}

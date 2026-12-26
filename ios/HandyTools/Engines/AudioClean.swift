import Foundation
import AVFoundation
import Accelerate

/// On-device audio cleanup: remove low rumble / mains-hum foundation with a high-pass filter, take steady
/// noise out from under the voice (NoiseReducer, learnt from the clip's own quiet parts), and even out the
/// volume to a consistent level. Everything runs on the phone; nothing is uploaded.
///
/// The gate below is kept for the in-memory path and its tests. This is honest DSP: it tidies real recordings (a voice memo with a fan in the
/// background, a clip that's too quiet, a hum on the line) without a model. The sample-level work lives in
/// small pure functions so it is unit-tested directly on buffers, without needing a real file. The file
/// plumbing (decode → process → encode) mirrors `AudioEdit` so it stays on proven ground.
enum AudioClean {

    /// What to tidy. All three are on by default — the common "just clean it up" case — and each can be
    /// turned off. `strength` (0…1) scales how hard the noise gate pushes down the quiet background.
    struct Options {
        var highPass = true        // cut rumble / hum foundation below ~90 Hz
        var reduceNoise = true     // push down steady background hiss
        var normalize = true       // bring the level up to a consistent target
        var strength: Double = 0.6 // 0…1 gate aggressiveness
    }

    enum Failure: Error {
        case noAudioTrack, cannotRead, cannotWrite, empty

        var message: String {
            switch self {
            case .noAudioTrack: return "That file has no sound Tenzy can read. Try another file, or a video with sound."
            case .cannotRead:   return "Tenzy couldn't read this file's sound. Try saving it again from the app it came from."
            case .cannotWrite:  return "Your phone ran out of room to save the clip. Free some space and try again."
            case .empty:        return "There's nothing to clean up in that clip."
            }
        }
    }

    // MARK: - Pure sample processing (unit-tested directly)

    /// The high-pass as a running filter, so a long file can be fed through in chunks.
    struct HighPassState {
        let b0, b1, b2, a1, a2: Float
        var x1: Float = 0, x2: Float = 0, y1: Float = 0, y2: Float = 0
        let active: Bool
        init(rate: Double, cutoff: Double = 90) {
            active = rate > 0 && cutoff > 0 && cutoff < rate / 2
            let w0 = 2 * Double.pi * cutoff / max(rate, 1)
            let cosw = cos(w0), alpha = sin(w0) / (2 * 0.707), a0 = 1 + alpha
            b0 = Float((1 + cosw) / 2 / a0); b1 = Float(-(1 + cosw) / a0); b2 = b0
            a1 = Float(-2 * cosw / a0); a2 = Float((1 - alpha) / a0)
        }
        @inline(__always) mutating func run(_ x: Float) -> Float {
            guard active else { return x }
            let y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }
    }

    /// The noise gate as a running filter (same maths as `gate`).
    struct GateState {
        let thr, floorGain, atk, rel, smooth: Float
        var env: Float = 0, gain: Float = 1
        let active: Bool
        init(rate: Double, floor: Float, strength: Double) {
            active = rate > 0 && floor > 0 && strength > 0
            thr = floor * Float(1 + 2 * strength); floorGain = Float(max(0, 1 - strength))
            atk = Float(exp(-1.0 / (0.005 * max(rate, 1)))); rel = Float(exp(-1.0 / (0.08 * max(rate, 1))))
            smooth = Float(exp(-1.0 / (0.02 * max(rate, 1))))
        }
        /// Gain for this moment, driven by the (mono) level `level`.
        @inline(__always) mutating func gain(for level: Float) -> Float {
            guard active else { return 1 }
            let a = abs(level)
            env = a > env ? (atk * env + (1 - atk) * a) : (rel * env + (1 - rel) * a)
            gain = smooth * gain + (1 - smooth) * (env >= thr ? 1 : floorGain)
            return gain
        }
    }

    /// Second-order (RBJ) high-pass biquad run in place. Removes slow rumble and the foundation of mains
    /// hum below `cutoff` Hz while leaving speech and music intact. A constant (DC) input decays to zero.
    static func highPass(_ x: inout [Float], rate: Double, cutoff: Double = 90) {
        guard x.count > 2, rate > 0, cutoff > 0, cutoff < rate / 2 else { return }
        let w0 = 2 * Double.pi * cutoff / rate
        let cosw = cos(w0), sinw = sin(w0)
        let q = 0.707
        let alpha = sinw / (2 * q)
        let a0 = 1 + alpha
        let nb0 = Float((1 + cosw) / 2 / a0)
        let nb1 = Float(-(1 + cosw) / a0)
        let nb2 = Float((1 + cosw) / 2 / a0)
        let na1 = Float(-2 * cosw / a0)
        let na2 = Float((1 - alpha) / a0)
        var x1: Float = 0, x2: Float = 0, y1: Float = 0, y2: Float = 0
        for i in 0..<x.count {
            let xn = x[i]
            let yn = nb0 * xn + nb1 * x1 + nb2 * x2 - na1 * y1 - na2 * y2
            x2 = x1; x1 = xn
            y2 = y1; y1 = yn
            x[i] = yn
        }
    }

    /// Estimate the steady noise floor (linear RMS) from the quietest part of the signal: the RMS of each
    /// 20 ms window, then the 20th-percentile window. The quiet gaps between speech set the floor, not the
    /// loud passages. Returns 0 for empty / silent input.
    static func noiseFloor(_ x: [Float], rate: Double) -> Float {
        guard !x.isEmpty, rate > 0 else { return 0 }
        let win = max(1, Int(rate * 0.02))
        var rmss: [Float] = []
        var i = 0
        x.withUnsafeBufferPointer { p in
            while i < x.count {
                let end = min(x.count, i + win)
                var sumsq: Float = 0
                vDSP_svesq(p.baseAddress! + i, 1, &sumsq, vDSP_Length(end - i))
                rmss.append(sqrt(sumsq / Float(end - i)))
                i += win
            }
        }
        guard !rmss.isEmpty else { return 0 }
        rmss.sort()
        let idx = max(0, min(rmss.count - 1, Int(Double(rmss.count) * 0.2)))
        return rmss[idx]
    }

    /// Downward gate / expander, in place. Follows the signal envelope; where it sits near the measured
    /// noise `floor` the gain is pulled down toward `floorGain = 1 - strength` (so `strength` 1 would
    /// mute pure noise, 0.6 leaves it at 40%), with smoothing so the gain never chatters. Louder passages
    /// pass at full gain. `strength`/`floor` of 0 is a no-op.
    static func gate(_ x: inout [Float], rate: Double, floor: Float, strength: Double) {
        guard !x.isEmpty, rate > 0, floor > 0, strength > 0 else { return }
        let thr = floor * Float(1 + 2 * strength)        // open above a margin over the floor
        let floorGain = Float(max(0, 1 - strength))      // how far down pure noise is pushed
        let atk = Float(exp(-1.0 / (0.005 * rate)))      // 5 ms attack
        let rel = Float(exp(-1.0 / (0.08 * rate)))       // 80 ms release
        let gSmooth = Float(exp(-1.0 / (0.02 * rate)))   // 20 ms gain smoothing
        var env: Float = 0
        var gain: Float = 1
        for i in 0..<x.count {
            let a = abs(x[i])
            env = a > env ? (atk * env + (1 - atk) * a) : (rel * env + (1 - rel) * a)
            let target: Float = env >= thr ? 1 : floorGain
            gain = gSmooth * gain + (1 - gSmooth) * target
            x[i] *= gain
        }
    }

    /// Scale so the loudest peak across all channels hits `targetPeak` (default ≈ -1 dBFS). Uses one
    /// shared gain for every channel so stereo balance is preserved. Never divides by a (near-)silent
    /// peak and never boosts more than ~20 dB, so a nearly empty clip can't blow up.
    static func normalize(_ channels: inout [[Float]], targetPeak: Float = 0.891) {
        var peak: Float = 0
        for c in channels where !c.isEmpty {
            var p: Float = 0
            vDSP_maxmgv(c, 1, &p, vDSP_Length(c.count))
            peak = max(peak, p)
        }
        guard peak > 1e-6 else { return }
        var g = min(Float(10), targetPeak / peak)
        guard g != 1 else { return }
        for ci in 0..<channels.count where !channels[ci].isEmpty {
            channels[ci].withUnsafeMutableBufferPointer { p in
                if let base = p.baseAddress { vDSP_vsmul(base, 1, &g, base, 1, vDSP_Length(p.count)) }
            }
        }
    }

    /// Apply `options` to the decoded channels (one `[Float]` per channel, equal length). High-passes each
    /// channel, gates with a floor measured from a mono mix (so channels gate in sync), then normalizes
    /// with a shared gain. Length is preserved.
    static func clean(channels: [[Float]], rate: Double, options: Options) -> [[Float]] {
        guard let first = channels.first, !first.isEmpty, rate > 0 else { return channels }
        let n = first.count

        var floor: Float = 0
        if options.reduceNoise {
            var mono = [Float](repeating: 0, count: n)
            for c in channels { for i in 0..<min(n, c.count) { mono[i] += c[i] } }
            let inv = 1 / Float(max(1, channels.count))
            for i in 0..<n { mono[i] *= inv }
            if options.highPass { highPass(&mono, rate: rate) }   // measure the floor after rumble is gone
            floor = noiseFloor(mono, rate: rate)
        }

        var out = channels
        for ci in 0..<out.count {
            if options.highPass { highPass(&out[ci], rate: rate) }
            if options.reduceNoise { gate(&out[ci], rate: rate, floor: floor, strength: options.strength) }
        }
        if options.normalize { normalize(&out) }
        return out
    }

    // MARK: - File level (streaming, any length)

    /// Clean up `src` per `options`, writing the result as `format` (M4A by default). Reports 0…1
    /// `progress`. Entirely on-device, any length: one pass measures the background hiss, one filters to a
    /// temporary file while measuring the new peak, and one sets the level while encoding.
    static func clean(_ src: URL, options: Options,
                      format: AudioConvert.Format = .m4a,
                      progress: ((Double) -> Void)? = nil) async -> Result<URL, Failure> {
        guard let info = await AudioStream.info(src) else { return .failure(.noAudioTrack) }
        let rate = info.rate, ch = info.channels
        let dur = max(1, info.duration)
        var tick = 0
        func report(_ base: Double, _ share: Double, _ frame: Int) {
            if frame - tick > Int(rate) * 15 || frame < tick { tick = frame; progress?(base + share * min(0.99, Double(frame) / rate / dur)) }
        }

        // 1 — what the steady noise sounds like, from the recording's own quietest moments (after the rumble is gone).
        var reducer: NoiseReducer?
        if options.reduceNoise, options.strength > 0 {
            guard let meter = NoiseMeter(rate: rate, channels: ch) else { return .failure(.cannotRead) }
            var hp = (0..<ch).map { _ in HighPassState(rate: rate) }
            var one = [Float](repeating: 0, count: ch)
            let ok = await AudioStream.read(src, rate: rate, channels: ch) { chunk, first in
                for k in 0..<(chunk.count / ch) {
                    for c in 0..<ch { let x = chunk[k * ch + c]; one[c] = options.highPass ? hp[c].run(x) : x }
                    one.withUnsafeBufferPointer { meter.push($0.baseAddress!) }
                }
                report(0, 0.25, first)
                return true
            }
            guard ok else { return .failure(.cannotRead) }
            reducer = meter.noise.flatMap { NoiseReducer(rate: rate, channels: ch, noise: $0, strength: options.strength) }
        }

        // 2 — filter into a float scratch file, tracking the peak for the level pass.
        let scratch = FileManager.default.temporaryDirectory.appendingPathComponent("clean-\(UUID().uuidString).caf")
        defer { try? FileManager.default.removeItem(at: scratch) }
        let floatSettings: [String: Any] = [AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: rate,
                                            AVNumberOfChannelsKey: ch, AVLinearPCMBitDepthKey: 32,
                                            AVLinearPCMIsFloatKey: true, AVLinearPCMIsNonInterleaved: false]
        let base = options.reduceNoise ? 0.25 : 0.0
        guard let tmp = AudioStream.Writer(url: scratch, settings: floatSettings, channels: ch) else { return .failure(.cannotWrite) }
        var hps = (0..<ch).map { _ in HighPassState(rate: rate) }
        var peak: Float = 0
        var frame = [Float](repeating: 0, count: ch)
        tick = 0
        func put(_ f: UnsafeMutablePointer<Float>) { for c in 0..<ch { peak = max(peak, abs(f[c])) }; tmp.push(f) }
        let ok2 = await AudioStream.read(src, rate: rate, channels: ch) { chunk, first in
            for k in 0..<(chunk.count / ch) {
                for c in 0..<ch { let x = chunk[k * ch + c]; frame[c] = options.highPass ? hps[c].run(x) : x }
                frame.withUnsafeBufferPointer { f in
                    if let reducer { reducer.push(f.baseAddress!, put) } else { for c in 0..<ch { peak = max(peak, abs(f[c])) }; tmp.push(f.baseAddress!) }
                }
            }
            report(base, 0.6 - base, first)
            return true
        }
        if ok2 { reducer?.finish(put) }
        guard tmp.finish() else { return .failure(.cannotWrite) }
        guard ok2 else { return .failure(.cannotRead) }
        guard tmp.framesWritten > 0 else { return .failure(.empty) }

        // 3 — set the level (one shared gain, ≈ -1 dBFS peak, never more than +20 dB) and encode.
        var gain: Float = 1
        if options.normalize, peak > 1e-6 { gain = min(10, 0.891 / peak) }
        let out = VideoEngine.tempURL(format.ext)
        guard let w = AudioStream.Writer(url: out, settings: AudioStream.settings(format, rate: rate, channels: ch), channels: ch),
              let f = try? Guarded.audioFile(forReading: scratch, commonFormat: .pcmFormatFloat32, interleaved: false),
              let buf = AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: 16_384),
              let data = buf.floatChannelData else {
            return .failure(.cannotWrite)
        }
        let total = Double(max(1, f.length))
        let fch = Int(f.processingFormat.channelCount)
        var done = 0
        while f.framePosition < f.length {
            if Task.isCancelled { try? FileManager.default.removeItem(at: out); return .failure(.cannotRead) }
            do { try f.read(into: buf) } catch { break }
            let n = Int(buf.frameLength)
            if n == 0 { break }
            for k in 0..<n {
                for c in 0..<ch { frame[c] = data[min(c, fch - 1)][k] * gain }
                frame.withUnsafeBufferPointer { w.push($0.baseAddress!) }
            }
            done += n
            if done % (16_384 * 40) < n { progress?(0.6 + 0.4 * min(0.99, Double(done) / total)) }
        }
        guard w.finish() else { try? FileManager.default.removeItem(at: out); return .failure(.cannotWrite) }
        progress?(1)
        return .success(out)
    }
}

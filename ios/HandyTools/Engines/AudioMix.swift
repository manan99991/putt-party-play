import Foundation
import AVFoundation

/// Join several clips into one, and change speed without the chipmunk effect — on device. Joining reads the clips as they
/// come and writes one M4A; speed goes through `Respeed`, which keeps the pitch. Sources may be audio files or
/// videos (their sound is used).
enum AudioMix {
    enum Failure: Error, Equatable {
        case noAudio, tooFew, cannotWrite, timedOut
        var message: String {
            switch self {
            case .noAudio: return "One of those files has no sound Tenzy can read."
            case .tooFew: return "Add at least two clips to join."
            case .cannotWrite: return "This phone couldn't save the audio — try again."
            case .timedOut: return "Your phone stopped making progress on this file. Try again."
            }
        }
    }

    /// Join `sources` one after another, with `gap` seconds of silence between them or, with `blend`, each fading into the next.
    /// `even`: every clip is brought to the same loudness first, so a whispered memo after a loud song doesn't need the volume knob.
    static func merge(_ sources: [URL], gap: Double = 0, blend: Double = 0, even: Bool = true,
                      progress: ((Double) -> Void)? = nil) async -> Result<URL, Failure> {
        guard sources.count >= 2 else { return .failure(.tooFew) }
        var infos: [AudioStream.Info] = [], gains: [Float] = []
        for (i, u) in sources.enumerated() {
            guard let info = await AudioStream.info(u) else { return .failure(.noAudio) }
            infos.append(info)
            var g: Float = 1
            if even, let a = await AudioEdit.analyze(u) { g = a.boost(from: 0, to: a.duration, lowest: -24) }
            if Task.isCancelled { return .failure(.cannotWrite) }
            gains.append(g); progress?((even ? 0.4 : 0.02) * Double(i + 1) / Double(sources.count))
        }
        let rate = min(48_000, infos.map(\.rate).max() ?? 44_100), ch = infos.map(\.channels).max() ?? 2
        let out = VideoEngine.tempURL("m4a")
        guard let w = AudioStream.Writer(url: out, settings: AudioStream.settings(.m4a, rate: rate, channels: ch), channels: ch) else { return .failure(.cannotWrite) }
        let whole = max(1, infos.reduce(0) { $0 + $1.duration }), start = even ? 0.4 : 0.02
        // The end of each clip waits here to be mixed with the start of the next one.
        var tail: [Float] = [], frame = [Float](repeating: 0, count: ch), done = 0.0
        func give(_ x: ArraySlice<Float>) {
            var k = x.startIndex
            while k + ch <= x.endIndex { for c in 0..<ch { frame[c] = x[k + c] }; frame.withUnsafeBufferPointer { w.push($0.baseAddress!) }; k += ch }
        }
        for (i, u) in sources.enumerated() {
            let last = i == sources.count - 1, g = gains[i]
            // Never more than a third of the shorter clip, so a short one is still heard by itself.
            let fade = last ? 0 : Int(min(blend, infos[i].duration / 3, infos[i + 1].duration / 3) * rate) * ch
            let lead = tail.count
            var held: [Float] = [], at = 0, any = false
            let ok = await AudioStream.read(u, rate: rate, channels: ch) { chunk, first in
                for x in chunk {
                    var y = x * g; if g > 1 { y = AudioStream.soften(y) }
                    if at < lead {                                                     // coming in over the end of the clip before
                        let t = Float(at / ch) / Float(max(1, lead / ch))
                        y = AudioStream.soften(y * sin(t * .pi / 2) + tail[at] * cos(t * .pi / 2))
                    }
                    held.append(y); at += 1
                }
                any = any || !chunk.isEmpty
                if held.count > fade + 65_536 { let n = (held.count - fade) / ch * ch; give(held[0..<n]); held.removeFirst(n) }
                progress?(start + (1 - start) * min(0.99, (done + Double(first) / rate) / whole))
                return true
            }
            guard ok, any else { try? FileManager.default.removeItem(at: out); return .failure(Task.isCancelled ? .cannotWrite : .noAudio) }
            if at < lead { held += tail[at...] }                                       // shorter than the blend: the rest of the one before
            let n = max(0, (held.count - fade) / ch * ch)
            give(held[0..<n]); tail = Array(held[n...])
            if !last, gap > 0, fade == 0 { give([Float](repeating: 0, count: Int(gap * rate) * ch)[...]) }
            done += infos[i].duration
        }
        give(tail[...])
        guard w.finish(), w.framesWritten > 0 else { try? FileManager.default.removeItem(at: out); return .failure(.cannotWrite) }
        progress?(1)
        return .success(out)
    }

    /// Play `src` at `rate` (0.5 = half speed, 2 = double; 0.1 to 32) while keeping the voice's pitch natural.
    static func speed(_ src: URL, rate: Double,
                      progress: ((Double) -> Void)? = nil) async -> Result<URL, Failure> {
        guard await AudioStream.info(src) != nil else { return .failure(.noAudio) }
        guard let out = await Respeed.sound(src, rate: rate, progress: progress) else { return .failure(.cannotWrite) }
        return .success(out)
    }
}

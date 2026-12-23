import Foundation
import AVFoundation

/// Join several clips into one, and change speed without the chipmunk effect — on device. Joining reads the clips as they
/// come and writes one M4A; speed goes through AVFoundation's own pitch-keeping export. Sources may be audio files or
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

    static let speeds: [Double] = [0.5, 0.75, 1.25, 1.5, 2.0]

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

    /// Play `src` at `rate` (0.5 = half speed, 2 = double) while keeping the voice's pitch natural.
    static func speed(_ src: URL, rate: Double,
                      progress: ((Double) -> Void)? = nil) async -> Result<URL, Failure> {
        let r = min(4, max(0.25, rate))
        let asset = AVURLAsset(url: src)
        guard let track = try? await asset.loadTracks(withMediaType: .audio).first,
              let range = try? await track.load(.timeRange), range.duration.seconds > 0 else {
            return .failure(.noAudio)
        }
        let comp = AVMutableComposition()
        guard let dst = comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid) else {
            return .failure(.cannotWrite)
        }
        do { try dst.insertTimeRange(range, of: track, at: .zero) } catch { return .failure(.cannotWrite) }
        let newDuration = CMTime(seconds: range.duration.seconds / r, preferredTimescale: 600)
        dst.scaleTimeRange(CMTimeRange(start: .zero, duration: range.duration), toDuration: newDuration)
        return await export(comp, progress: progress)
    }

    /// Export a composition as M4A with pitch-preserving time stretching, reporting progress and never
    /// hanging (a hard timeout cancels it).
    private static func export(_ asset: AVAsset, timeout: Double = 120,
                               progress: ((Double) -> Void)?) async -> Result<URL, Failure> {
        guard let session = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetAppleM4A) else {
            return .failure(.cannotWrite)
        }
        let out = VideoEngine.tempURL("m4a")
        session.outputURL = out
        session.outputFileType = .m4a
        session.audioTimePitchAlgorithm = .spectral
        // Stop ends the export itself, not only the page.
        let outcome: Int = await withTaskCancellationHandler { await withTaskGroup(of: Int.self) { group -> Int in
            group.addTask { await session.export(); return session.status == .completed ? 1 : 0 }
            group.addTask {
                while !Task.isCancelled {
                    progress?(Double(session.progress))
                    try? await Task.sleep(nanoseconds: 250_000_000)
                }
                return -2
            }
            group.addTask {
                // Stops only when progress stalls for `timeout` seconds — never for a file being long.
                var seen: Float = -1, since = Date()
                while !Task.isCancelled {
                    let now = session.progress
                    if now != seen { seen = now; since = Date() }
                    if Date().timeIntervalSince(since) > timeout { session.cancelExport(); return -1 }
                    try? await Task.sleep(nanoseconds: 2_000_000_000)
                }
                return -2
            }
            var result = -2
            while let r = await group.next() {
                if r != -2 { result = r; break }
            }
            group.cancelAll()
            return result
        } } onCancel: { session.cancelExport() }
        if outcome == 1 { progress?(1); return .success(out) }
        try? FileManager.default.removeItem(at: out)
        return .failure(outcome == -1 ? .timedOut : .cannotWrite)
    }
}

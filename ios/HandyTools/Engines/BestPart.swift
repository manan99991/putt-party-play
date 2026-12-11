import AVFoundation
import CoreGraphics

/// "Find the best part" for Trim (10 Dec deep pass: Trim only had two handles to drag). The phone looks at the whole
/// clip — how much the picture moves and how loud it is, every half second — and picks the window of the chosen
/// length where the most happens. Read on the phone, nothing uploaded; the scoring is pure, so it's unit-tested.
enum BestPart {
    /// The start of the best `length`-second window, given activity per `step`-second slice (0…1 each).
    static func bestStart(motion: [Double], loud: [Double], step: Double, length: Double) -> Double {
        let n = max(motion.count, loud.count)
        guard n > 0 else { return 0 }
        let w = max(1, Int((length / step).rounded()))
        guard n > w else { return 0 }
        func at(_ a: [Double], _ i: Int) -> Double { i < a.count ? a[i] : 0 }
        let score = (0..<n).map { 0.6 * at(motion, $0) + 0.4 * at(loud, $0) }
        var sum = score[0..<w].reduce(0, +), best = sum, bestI = 0
        for i in 1...(n - w) {
            sum += score[i + w - 1] - score[i - 1]
            // Ties go to the earlier window: openings usually set the scene.
            if sum > best + 1e-9 { best = sum; bestI = i }
        }
        return Double(bestI) * step
    }

    /// Scale a list to 0…1.
    static func normalised(_ a: [Double]) -> [Double] {
        guard let hi = a.max(), let lo = a.min(), hi - lo > 1e-9 else { return a.map { _ in 0 } }
        return a.map { ($0 - lo) / (hi - lo) }
    }

    /// The best `length` seconds of a video: (start, end). nil when the clip can't be read.
    static func find(_ url: URL, length: Double) async -> (Double, Double)? {
        let asset = AVURLAsset(url: url)
        guard let dur = try? await asset.load(.duration).seconds, dur > 0 else { return nil }
        if dur <= length + 0.5 { return (0, dur) }
        let step = max(0.5, dur / 240)   // at most ~240 looks, however long the clip
        async let m = motion(asset, duration: dur, step: step)
        async let l = loudness(asset, duration: dur, step: step)
        let s = bestStart(motion: normalised(await m), loud: normalised(await l), step: step, length: length)
        return (s, min(dur, s + length))
    }

    /// How much each slice's picture differs from the one before (tiny grey frames).
    private static func motion(_ asset: AVAsset, duration: Double, step: Double) async -> [Double] {
        let gen = AVAssetImageGenerator(asset: asset)
        gen.appliesPreferredTrackTransform = true
        gen.maximumSize = CGSize(width: 48, height: 48)
        gen.requestedTimeToleranceBefore = CMTime(seconds: step / 2, preferredTimescale: 600)
        gen.requestedTimeToleranceAfter = CMTime(seconds: step / 2, preferredTimescale: 600)
        var out: [Double] = []
        var prev: [UInt8]?
        var t = 0.0
        while t < duration {
            if let cg = try? await gen.image(at: CMTime(seconds: t, preferredTimescale: 600)).image, let px = grey(cg) {
                if let p = prev, p.count == px.count {
                    out.append(Double(zip(p, px).reduce(0) { $0 + abs(Int($1.0) - Int($1.1)) }) / Double(px.count))
                } else { out.append(0) }
                prev = px
            } else { out.append(0) }
            t += step
        }
        return out
    }

    private static func grey(_ cg: CGImage) -> [UInt8]? {
        let n = 24
        var px = [UInt8](repeating: 0, count: n * n)
        guard let ctx = CGContext(data: &px, width: n, height: n, bitsPerComponent: 8, bytesPerRow: n,
                                  space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return nil }
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: n, height: n))
        return px
    }

    /// Loudness (RMS) of each slice of the sound track; all zeros when there's no sound.
    private static func loudness(_ asset: AVAsset, duration: Double, step: Double) async -> [Double] {
        let slices = Int((duration / step).rounded(.up))
        guard let track = try? await asset.loadTracks(withMediaType: .audio).first,
              let reader = try? AVAssetReader(asset: asset) else { return Array(repeating: 0, count: slices) }
        let rate = 8000.0
        let out = AVAssetReaderTrackOutput(track: track, outputSettings: [
            AVFormatIDKey: kAudioFormatLinearPCM, AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false,
            AVLinearPCMIsBigEndianKey: false, AVNumberOfChannelsKey: 1, AVSampleRateKey: rate])
        guard reader.canAdd(out) else { return Array(repeating: 0, count: slices) }
        reader.add(out)
        guard reader.startReading() else { return Array(repeating: 0, count: slices) }
        var sums = [Double](repeating: 0, count: slices), counts = [Int](repeating: 0, count: slices)
        var index = 0
        let per = rate * step
        while let buf = out.copyNextSampleBuffer(), let block = CMSampleBufferGetDataBuffer(buf) {
            var len = 0; var ptr: UnsafeMutablePointer<CChar>?
            guard CMBlockBufferGetDataPointer(block, atOffset: 0, lengthAtOffsetOut: nil, totalLengthOut: &len, dataPointerOut: &ptr) == noErr, let p = ptr else { continue }
            p.withMemoryRebound(to: Int16.self, capacity: len / 2) { s in
                for k in 0..<(len / 2) {
                    let slot = min(slices - 1, Int(Double(index) / per))
                    let v = Double(s[k]) / 32768
                    sums[slot] += v * v; counts[slot] += 1; index += 1
                }
            }
        }
        return zip(sums, counts).map { $1 > 0 ? ($0 / Double($1)).squareRoot() : 0 }
    }
}

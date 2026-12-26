import AVFoundation
import CoreImage
import UIKit
import Vision

/// Reads the clips for the reel and the trailer (25 Dec rebuild): a few looks a second at each clip — how sharp, bright
/// and lively it is, where the faces are and whether they smile, how loud its sound is (laughter, cheers) — and what is
/// in it (people, a beach, a dog…) for the trailer's narrator. Everything is read on the phone.
enum ReelAnalyzer {
    /// A clip ready for the edit: what the director needs, and what the renderer needs to cut from it.
    struct Source: @unchecked Sendable {
        let url: URL
        let asset: AVURLAsset
        let video: AVAssetTrack
        let audio: AVAssetTrack?
        let natural: CGSize
        let transform: CGAffineTransform
        let facts: ReelDirector.Clip
        /// What is in it, best first ("baby", "beach"…), for the trailer.
        let things: [String]
        var upright: CGSize { facts.size }
    }

    /// Reads every clip; `progress` runs 0…1. Clips that won't load are left out (and named in `skipped`).
    static func read(_ urls: [URL], wantThings: Bool = false, progress: ((Double) -> Void)? = nil) async -> (sources: [Source], skipped: [String]) {
        var out: [Source] = [], skipped: [String] = []
        for (i, u) in urls.enumerated() {
            if Task.isCancelled { break }
            if let s = await read(u, wantThings: wantThings, progress: { p in progress?((Double(i) + p) / Double(urls.count)) }) { out.append(s) }
            else { skipped.append(u.lastPathComponent) }
            progress?(Double(i + 1) / Double(urls.count))
        }
        return (out, skipped)
    }

    static func read(_ url: URL, wantThings: Bool, progress: ((Double) -> Void)? = nil) async -> Source? {
        let a = AVURLAsset(url: url, options: [AVURLAssetPreferPreciseDurationAndTimingKey: true])
        guard let v = try? await a.loadTracks(withMediaType: .video).first,
              let d = try? await a.load(.duration).seconds, d > 0.15,
              let n = try? await v.load(.naturalSize), let tr = try? await v.load(.preferredTransform) else { return nil }
        let fps = Double((try? await v.load(.nominalFrameRate)) ?? 30)
        let audio = try? await a.loadTracks(withMediaType: .audio).first
        let up = CGRect(origin: .zero, size: n).applying(tr)
        let size = CGSize(width: abs(up.width), height: abs(up.height))
        // A still made into a clip (a photo) has no movement: one look is enough, and it's marked as a photo.
        var photo = url.lastPathComponent.hasPrefix("photo-")
        if !photo, d <= 3.05, audio == nil, fps <= 31 { photo = await isStill(a, d) }
        var looks = await frames(a, length: d, photo: photo, progress: progress)
        if let audio, !photo { mergeLoudness(await loudness(a, audio, length: d), into: &looks) }
        var things: [String] = []
        if wantThings { things = await whatsIn(a, length: d) }
        return Source(url: url, asset: a, video: v, audio: audio, natural: n, transform: tr,
                      facts: ReelDirector.Clip(length: d, size: size, looks: looks, photo: photo, fps: fps), things: things)
    }

    private static func generator(_ a: AVAsset, side: CGFloat) -> AVAssetImageGenerator {
        let g = AVAssetImageGenerator(asset: a)
        g.appliesPreferredTrackTransform = true      // upright, so faces are where they will be shown
        g.maximumSize = CGSize(width: side, height: side)
        g.requestedTimeToleranceBefore = CMTime(seconds: 0.08, preferredTimescale: 600)
        g.requestedTimeToleranceAfter = CMTime(seconds: 0.08, preferredTimescale: 600)
        return g
    }

    private static func isStill(_ a: AVAsset, _ d: Double) async -> Bool {
        let g = generator(a, side: 64)
        guard let x = try? await g.image(at: CMTime(seconds: d * 0.2, preferredTimescale: 600)).image,
              let y = try? await g.image(at: CMTime(seconds: d * 0.8, preferredTimescale: 600)).image else { return false }
        guard let p = gray(x, w: 32), let q = gray(y, w: 32), p.count == q.count else { return false }
        let diff = zip(p, q).reduce(0.0) { $0 + abs($1.0 - $1.1) } / Double(p.count)
        return diff < 0.01
    }

    /// Looks at the clip about 4 times a second (fewer on long clips, at most 120 looks).
    static func frames(_ a: AVAsset, length d: Double, photo: Bool, progress: ((Double) -> Void)?) async -> [ReelDirector.Look] {
        let step = photo ? max(0.1, d) : max(0.25, d / 120)
        let times = photo ? [d / 2] : Array(stride(from: min(0.1, d / 2), to: d, by: step))
        let g = generator(a, side: 360)
        var out: [ReelDirector.Look] = []
        var prev: [Double]?
        var motions: [Double] = []
        for (i, t) in times.enumerated() {
            if Task.isCancelled { break }
            guard let cg = try? await g.image(at: CMTime(seconds: t, preferredTimescale: 600)).image else { continue }
            var l = ReelDirector.Look(t: t)
            if let px = gray(cg, w: 96) {
                let w = 96, h = px.count / 96
                l.bright = px.reduce(0, +) / Double(px.count)
                l.sharp = sharpness(px, w: w, h: h)
                l.interest = interest(px, w: w, h: h)
                if let p = prev, p.count == px.count {
                    l.motion = min(1, zip(p, px).reduce(0.0) { $0 + abs($1.0 - $1.1) } / Double(px.count) * 9)
                }
                prev = px
            }
            let (faces, smile) = facesIn(cg)
            l.faces = faces; l.smile = smile
            motions.append(l.motion)
            // Shaky: lots of change and little sharpness at once.
            l.shake = min(1, max(0, l.motion * 1.4 - l.sharp * 0.8))
            out.append(l)
            if i % 4 == 0 { progress?(Double(i + 1) / Double(times.count)) }
        }
        return out
    }

    /// A small grey copy of the picture, 0…1 per pixel.
    static func gray(_ cg: CGImage, w: Int) -> [Double]? {
        let h = max(1, Int(Double(w) * Double(cg.height) / Double(max(1, cg.width))))
        var buf = [UInt8](repeating: 0, count: w * h)
        guard let ctx = CGContext(data: &buf, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w, space: CGColorSpaceCreateDeviceGray(),
                                  bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return nil }
        ctx.interpolationQuality = .medium
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        return buf.map { Double($0) / 255 }
    }

    /// How crisp the picture is, 0…1 (the spread of its edges, so a blurry or out-of-focus frame scores low).
    static func sharpness(_ px: [Double], w: Int, h: Int) -> Double {
        guard w > 2, h > 2 else { return 0.5 }
        var sum = 0.0, sum2 = 0.0, n = 0.0
        for y in 1..<(h - 1) {
            for x in 1..<(w - 1) {
                let c = px[y * w + x]
                let lap = 4 * c - px[y * w + x - 1] - px[y * w + x + 1] - px[(y - 1) * w + x] - px[(y + 1) * w + x]
                sum += lap; sum2 += lap * lap; n += 1
            }
        }
        let variance = sum2 / n - pow(sum / n, 2)
        // ~0.0004 is soft, ~0.006 is crisp at this size.
        return min(1, max(0, (log10(max(1e-6, variance)) + 3.6) / 1.6))
    }

    /// Where the detail is: the middle of the picture's edges, weighted by how strong they are (0…1, top-left).
    static func interest(_ px: [Double], w: Int, h: Int) -> CGPoint? {
        guard w > 2, h > 2 else { return nil }
        var sx = 0.0, sy = 0.0, sw = 0.0
        for y in 1..<(h - 1) { for x in 1..<(w - 1) {
            let e = abs(4 * px[y * w + x] - px[y * w + x - 1] - px[y * w + x + 1] - px[(y - 1) * w + x] - px[(y + 1) * w + x])
            sx += e * Double(x); sy += e * Double(y); sw += e
        } }
        guard sw > 1e-3 else { return nil }
        return CGPoint(x: sx / sw / Double(w), y: sy / sw / Double(h))
    }

    /// Faces (0…1 of the upright picture, top-left origin) and how much the biggest one smiles.
    static func facesIn(_ cg: CGImage) -> ([CGRect], Double) {
        let req = VNDetectFaceRectanglesRequest()
        try? VNImageRequestHandler(cgImage: cg, options: [:]).look([req])
        let boxes = (req.results ?? []).filter { $0.confidence > 0.5 }.map { r -> CGRect in
            let b = r.boundingBox
            return CGRect(x: b.minX, y: 1 - b.maxY, width: b.width, height: b.height)
        }
        var smile = 0.0
        if !boxes.isEmpty, let d = CIDetector(ofType: CIDetectorTypeFace, context: nil, options: [CIDetectorAccuracy: CIDetectorAccuracyLow]) {
            let fs = d.features(in: CIImage(cgImage: cg), options: [CIDetectorSmile: true]).compactMap { $0 as? CIFaceFeature }
            if fs.contains(where: \.hasSmile) { smile = 1 }
        }
        return (boxes, smile)
    }

    /// How loud the clip's own sound is through it, 0…1 against its own loudest, every quarter second.
    static func loudness(_ a: AVAsset, _ track: AVAssetTrack, length: Double) async -> [(t: Double, v: Double)] {
        guard let r = try? Guarded.reader(asset: a) else { return [] }
        let o = AVAssetReaderTrackOutput(track: track, outputSettings: [AVFormatIDKey: kAudioFormatLinearPCM, AVLinearPCMBitDepthKey: 16,
                                                                       AVLinearPCMIsFloatKey: false, AVLinearPCMIsNonInterleaved: false,
                                                                       AVSampleRateKey: 8000, AVNumberOfChannelsKey: 1])
        guard r.canAdd(o) else { return [] }
        r.add(o)
        guard r.startReading() else { return [] }
        var rms: [Double] = [], acc = 0.0, n = 0
        let win = 2000
        while let sb = o.copyNextSampleBuffer() {
            guard let bb = CMSampleBufferGetDataBuffer(sb) else { continue }
            let len = CMBlockBufferGetDataLength(bb)
            var data = [Int16](repeating: 0, count: len / 2)
            _ = data.withUnsafeMutableBytes { raw -> OSStatus in guard let to = raw.baseAddress else { return kCMBlockBufferBadPointerParameterErr }; return CMBlockBufferCopyDataBytes(bb, atOffset: 0, dataLength: len, destination: to) }
            for s in data {
                let x = Double(s) / 32768; acc += x * x; n += 1
                if n == win { rms.append(sqrt(acc / Double(win))); acc = 0; n = 0 }
            }
            if rms.count > 4 * 600 { break }
        }
        guard let top = rms.max(), top > 0.003 else { return [] }
        let sorted = rms.sorted(), median = sorted[sorted.count / 2]
        // Loud against the clip's usual level (a cheer, a laugh), not just loud.
        return rms.enumerated().map { (Double($0.offset) * 0.25 + 0.125, min(1, max(0, ($0.element - median * 1.3) / max(1e-4, top - median * 1.3)))) }
    }

    static func mergeLoudness(_ l: [(t: Double, v: Double)], into looks: inout [ReelDirector.Look]) {
        guard !l.isEmpty else { return }
        for i in looks.indices { looks[i].loud = l.min { abs($0.t - looks[i].t) < abs($1.t - looks[i].t) }?.v ?? 0 }
    }

    /// What is in the clip, best first, from the phone's own picture classifier (three looks across it).
    static func whatsIn(_ a: AVAsset, length d: Double) async -> [String] {
        let g = generator(a, side: 480)
        var score: [String: Float] = [:]
        for f in [0.2, 0.5, 0.8] {
            guard let cg = try? await g.image(at: CMTime(seconds: d * f, preferredTimescale: 600)).image else { continue }
            let req = VNClassifyImageRequest()
            try? VNImageRequestHandler(cgImage: cg, options: [:]).look([req])
            for o in (req.results ?? []).prefix(12) where o.confidence > 0.15 { score[o.identifier, default: 0] += o.confidence }
        }
        return score.sorted { $0.value > $1.value }.prefix(8).map { $0.key.replacingOccurrences(of: "_", with: " ") }
    }

    // MARK: - The music's beats

    /// The beats for Tenzy's own music in `style` (steady, the drop on the second bar, exactly where Synth puts them).
    static func ownBeats(_ style: ReelStyle, seconds: Double) -> ReelDirector.Beats {
        ReelDirector.Beats.steady(period: 60 / style.bpm, seconds: seconds)
    }

    /// The beats of the person's song from where it starts: the steady grid, which beat starts a bar (the loudest
    /// phase), how loud each beat is, and the drop (the bar where it gets much louder). Pure.
    static func songBeats(energy: [Float], rate: Double, period: Double, start: Double, seconds: Double) -> ReelDirector.Beats {
        guard period > 0.2 else { return .steady(period: 0.5, seconds: seconds) }
        let times = Array(stride(from: 0.0, through: seconds + period * 8, by: period))
        func e(_ t: Double) -> Double {
            let a = Int((start + t) * rate), b = Int((start + t + period) * rate)
            guard a >= 0, b > a, b <= energy.count else { return 0 }
            return Double(energy[a..<b].reduce(0, +)) / Double(b - a)
        }
        var en = times.map(e)
        let top = en.max() ?? 1
        if top > 0 { en = en.map { sqrt($0 / top) } }
        // The bar's first beat: the phase whose beats are loudest on average.
        // Written as a plain loop: the one-line `.max { strided reduce < strided reduce }` blew the Swift
        // type-checker's budget and failed the compile at random ("unable to type-check in reasonable time").
        func phaseEnergy(_ p: Int) -> Double { var sum = 0.0, i = p; while i < en.count { sum += en[i]; i += 4 }; return sum }
        var phase = 0, bestPhase = phaseEnergy(0)
        for p in 1..<4 { let e = phaseEnergy(p); if e > bestPhase { bestPhase = e; phase = p } }
        // The drop: the bar start (after the first bar, before the last two) with the biggest jump over the bar before.
        var drop: Double?, jump = 0.12
        let n = times.firstIndex { $0 >= seconds } ?? times.count
        for b in stride(from: phase + 4, to: max(phase + 4, n - 8), by: 4) where b >= 4 && b + 4 <= en.count {
            let before = en[(b - 4)..<b].reduce(0, +) / 4, after = en[b..<(b + 4)].reduce(0, +) / 4
            if after - before > jump { jump = after - before; drop = times[b] }
        }
        if drop == nil, n > phase + 8 { drop = times[phase + 4] }
        return ReelDirector.Beats(times: times, downbeatPhase: phase, energy: en, drop: drop)
    }
}

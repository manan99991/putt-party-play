import AVFoundation
import CoreImage
import UIKit
import Vision

/// Reads a video on the phone for MomentPick: samples 16–40 frames, and for each one asks Apple Vision how good the face shot is,
/// Core Image whether the person smiles and has their eyes open, Vision's aesthetics score how good a photo it is, and measures how
/// crisp it is, how much is moving and how loud it is there. Nothing leaves the phone. The answer for a clip is kept for the session,
/// so the still and its "other moments" row are worked out once.
enum MomentFinder {
    private final class Memo: @unchecked Sendable {
        private let lock = NSLock(); private var all: [URL: [MomentPick.Moment]] = [:]
        subscript(u: URL) -> [MomentPick.Moment]? { get { lock.lock(); defer { lock.unlock() }; return all[u] }
            set { lock.lock(); all[u] = newValue; lock.unlock() } }
    }
    private static let memo = Memo()

    /// The best moments of the clip, best first (1 to 4). Empty when the clip can't be read at all.
    static func moments(_ url: URL, progress: (@Sendable (Double) -> Void)? = nil) async -> [MomentPick.Moment] {
        if let m = memo[url] { return m }
        let asset = AVURLAsset(url: url)
        let length = (try? await asset.load(.duration).seconds).flatMap { $0.isFinite ? $0 : nil } ?? 0
        guard length > 0 else { return [] }
        let times = MomentPick.sampleTimes(length: length)
        let sound = await loudness(asset)
        let gen = AVAssetImageGenerator(asset: asset)
        gen.appliesPreferredTrackTransform = true
        gen.maximumSize = CGSize(width: 480, height: 480)
        let tol = CMTime(seconds: min(0.05, length / 200), preferredTimescale: 600)
        gen.requestedTimeToleranceBefore = tol; gen.requestedTimeToleranceAfter = tol
        var frames: [MomentPick.Frame] = []
        for (n, t) in times.enumerated() {
            if Task.isCancelled { return [] }
            guard let cg = gen.grab(t) else { continue }
            if var f = await look(cg, at: t) { f.loud = MomentPick.loudness(at: t, windows: sound); frames.append(f) }
            progress?(Double(n + 1) / Double(times.count))
        }
        guard !frames.isEmpty else { return [] }
        let picked = MomentPick.pick(MomentPick.withMotion(frames), length: length)
        if let first = picked.first { print("DIAG| moments \(url.lastPathComponent): best \(String(format: "%.2f", first.t))s \(first.why) of \(picked.count)") }
        memo[url] = picked
        return picked
    }

    /// What's in one frame.
    static func look(_ cg: CGImage, at t: Double) async -> MomentPick.Frame? {
        let w = 192, h = max(4, Int(Double(w) * Double(cg.height) / Double(max(1, cg.width))))
        guard let grey = GrayPixels.read(cg, w: w, h: h, quality: .medium), let thumb = GrayPixels.read(cg, w: 32, h: 32, quality: .medium) else { return nil }
        var f = MomentPick.Frame(t: t, crisp: MomentPick.crispness(grey, w: w, h: h), luma: Double(thumb.reduce(0) { $0 + Int($1) }) / Double(thumb.count))
        f.thumb = thumb
        // Faces and how good a shot each is (Vision); the best one decides the smile and the eyes.
        let quality = await OffPool.run { () -> [VNFaceObservation] in
            let r = VNDetectFaceCaptureQualityRequest()
            try? VNImageRequestHandler(cgImage: cg, options: [:]).look([r])
            return r.results ?? []
        }
        f.faces = quality.count
        if let best = quality.max(by: { $0.boundingBox.width * $0.boundingBox.height < $1.boundingBox.width * $1.boundingBox.height }) {
            f.faceQuality = best.faceCaptureQuality.map(Double.init)
            let (smile, eyes) = await smileAndEyes(cg)
            f.smile = smile; f.eyesOpen = eyes
        }
        f.aesthetics = await aesthetics(cg)
        return f
    }

    private static let faceReader: CIDetector? = CIDetector(ofType: CIDetectorTypeFace, context: CIContext(options: [.useSoftwareRenderer: false]),
                                                            options: [CIDetectorAccuracy: CIDetectorAccuracyHigh])
    /// Core Image's smile and blink reading for the largest face. nil when it found no face where Vision did.
    static func smileAndEyes(_ cg: CGImage) async -> (Double?, Double?) {
        nonisolated(unsafe) let img = CIImage(cgImage: cg)
        let r = await OffPool.run { () -> (Double?, Double?)? in
            Deadline.blocking(for: .vision, 6, kind: "smile") { () -> (Double?, Double?) in
                let found = (faceReader?.features(in: img, options: [CIDetectorSmile: true, CIDetectorEyeBlink: true]) ?? []).compactMap { $0 as? CIFaceFeature }
                guard let face = found.max(by: { $0.bounds.width * $0.bounds.height < $1.bounds.width * $1.bounds.height }) else { return (nil, nil) }
                let open = (face.leftEyeClosed ? 0.0 : 0.5) + (face.rightEyeClosed ? 0.0 : 0.5)
                return (face.hasSmile ? 1 : 0, open)
            }
        }
        return r ?? (nil, nil)
    }

    /// Vision's aesthetics score (−1…1); a "utility" picture (a receipt, a screenshot) is scored low. nil where it can't run (the simulator).
    static func aesthetics(_ cg: CGImage) async -> Double? {
        nonisolated(unsafe) let img = cg
        return await Deadline.run(6) { () -> Double? in
            guard let o = try? await CalculateImageAestheticsScoresRequest().perform(on: img) else { return nil }
            return o.isUtility ? min(Double(o.overallScore), -0.5) : Double(o.overallScore)
        } ?? nil
    }

    /// The clip's loudness in 0.1 s windows (RMS of the mono sound). Empty when it has no sound.
    static func loudness(_ asset: AVAsset) async -> [Double] {
        guard let track = try? await asset.loadTracks(withMediaType: .audio).first else { return [] }
        nonisolated(unsafe) let a = asset, tr = track
        return await Deadline.run(20) { () -> [Double] in
            await OffPool.run { () -> [Double] in
                guard let reader = try? Guarded.reader(asset: a) else { return [] }
                let rate = 8000.0
                let out = AVAssetReaderTrackOutput(track: tr, outputSettings: [AVFormatIDKey: kAudioFormatLinearPCM, AVLinearPCMBitDepthKey: 16,
                    AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false, AVNumberOfChannelsKey: 1, AVSampleRateKey: rate])
                guard reader.canAdd(out) else { return [] }
                reader.add(out); guard reader.startReading() else { return [] }
                let win = Int(rate * 0.1); var windows: [Double] = [], sum = 0.0, n = 0
                while let buf = out.copyNextSampleBuffer() {
                    guard let block = CMSampleBufferGetDataBuffer(buf) else { continue }
                    var len = 0; var ptr: UnsafeMutablePointer<Int8>?
                    guard CMBlockBufferGetDataPointer(block, atOffset: 0, lengthAtOffsetOut: nil, totalLengthOut: &len, dataPointerOut: &ptr) == noErr, let p = ptr else { continue }
                    p.withMemoryRebound(to: Int16.self, capacity: len / 2) { s in
                        for i in 0..<(len / 2) { let v = Double(s[i]) / 32768; sum += v * v; n += 1
                            if n == win { windows.append((sum / Double(n)).squareRoot()); sum = 0; n = 0 } }
                    }
                }
                return windows
            }
        } ?? []
    }
}

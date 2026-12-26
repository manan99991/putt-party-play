import AVFoundation
import CoreImage
import UIKit

/// Photos into a lifelike video (26 Dec rebuild). Each photo is read for depth (PhotoDepth), then the camera really
/// moves through it: the subject floats off the background (parallax), the far plane softens as the camera pushes in
/// (rack focus), sky and water drift, light sweeps and particles sit at their own depth, graded per style and accented
/// on the beat. Drawn frame by frame on the phone's graphics chip and saved once with the hardware encoder — no flat
/// slide-show transitions.
enum PhotoMotion {
    static let fps = 30
    nonisolated(unsafe) static var lastProblem: String?

    /// The writer callback can be called again and again; the frame counter persists and the continuation resumes once.
    final class Held: @unchecked Sendable {
        var frame = 0
        private let lock = NSLock(); private var done = false
        func finish() -> Bool { lock.lock(); defer { lock.unlock() }; if done { return false }; done = true; return true }
    }

    struct Shape: Equatable { let w: Int, h: Int }
    static let tall = Shape(w: 1080, h: 1920), square = Shape(w: 1080, h: 1080), wide = Shape(w: 1920, h: 1080)

    /// One photo's place in the video: when it starts, how long it is held, its camera move, and the depth it was read into.
    struct Clip: @unchecked Sendable {
        let photo: PhotoDepth.Photo
        let start: Double
        let hold: Double
        let move: PhotoMove
        let transition: PhotoTransition
        let overlap: Double
        var end: Double { start + hold }
    }

    struct Plan: @unchecked Sendable {
        let clips: [Clip]
        let total: Double
        let beats: [Double]
        let style: PhotoStyle
        let size: CGSize
    }

    // MARK: planning

    static func plan(_ photos: [PhotoDepth.Photo], style: PhotoStyle, shape: Shape, seconds: Double?) -> Plan? {
        guard !photos.isEmpty else { return nil }
        let size = CGSize(width: shape.w, height: shape.h)
        var clips: [Clip] = []
        var at = 0.0
        let beat = 60 / style.bpm
        // A hold that is whole beats, so a beat-punch style lands its accents on the camera.
        let hold = max(style.transitionSecs + beat, (style.hold / beat).rounded() * beat)
        for (i, p) in photos.enumerated() {
            let move = style.moves[i % style.moves.count]
            clips.append(Clip(photo: p, start: at, hold: hold + (i == photos.count - 1 ? 0 : style.transitionSecs),
                              move: move, transition: style.transition, overlap: i == 0 ? 0 : style.transitionSecs))
            at += hold
        }
        var total = at + style.transitionSecs * 0.5
        // Fit a wanted length by trimming or (rare) looping the holds proportionally.
        if let s = seconds, s > 1, abs(s - total) > beat {
            let k = s / total
            clips = clips.enumerated().map { idx, c in Clip(photo: c.photo, start: c.start * k, hold: c.hold * k, move: c.move, transition: c.transition, overlap: c.overlap * k) }
            total = s
        }
        let beats = Array(stride(from: 0, to: total, by: beat))
        return Plan(clips: clips, total: total, beats: beats, style: style, size: size)
    }

    // MARK: camera

    /// The camera at local time `u` (0…1 over the clip): a zoom and a dolly (parts of the frame), aimed at the focus.
    static func camera(_ move: PhotoMove, u: Double, focus: CGPoint, punch: Double, beats: [Double], start: Double, hold: Double) -> (zoom: Double, dx: Double, dy: Double) {
        let e = u * u * (3 - 2 * u)                    // eased
        var zoom = 1.08, dx = 0.0, dy = 0.0
        // Aim: push toward the focus, pan around it.
        let fx = focus.x - 0.5, fy = focus.y - 0.5
        switch move {
        case .pushIn:   zoom = 1.0 + 0.14 * e;  dx = -fx * 0.10 * e; dy = -fy * 0.10 * e
        case .pullOut:  zoom = 1.16 - 0.14 * e; dx = fx * 0.06 * (1 - e); dy = fy * 0.06 * (1 - e)
        case .orbitLeft:  zoom = 1.08 + 0.04 * e; dx = -0.06 * e; dy = -fy * 0.04 * e
        case .orbitRight: zoom = 1.08 + 0.04 * e; dx = 0.06 * e;  dy = -fy * 0.04 * e
        case .riseUp:   zoom = 1.08 + 0.05 * e; dy = 0.06 * e
        case .craneDown: zoom = 1.08 + 0.05 * e; dy = -0.06 * e
        case .driftLeft:  zoom = 1.1; dx = -0.05 * (e - 0.5) * 2
        case .driftRight: zoom = 1.1; dx = 0.05 * (e - 0.5) * 2
        }
        if punch > 0 {
            let t = start + u * hold
            if let b = beats.last(where: { $0 <= t + 0.0005 }), t - b < 0.3 { zoom += punch * exp(-(t - b) * 9) }
        }
        return (zoom, dx, dy)
    }

    // MARK: making it

    static func make(_ images: [UIImage], styleID: String, shape: Shape = tall, seconds: Double? = nil, progress: @escaping @Sendable (Double) -> Void) async -> URL? {
        lastProblem = nil
        let style = PhotoStyle.style(PhotoStyle.legacy(styleID))
        guard !images.isEmpty else { lastProblem = "Add at least one photo."; return nil }
        let cgs = images.compactMap { $0.resized(maxDimension: 2000).normalizedUp().cgImage }
        guard !cgs.isEmpty else { lastProblem = "These photos couldn't be read — try others."; return nil }
        let photos = await Task.detached(priority: .userInitiated) { cgs.map { PhotoDepth.read($0) } }.value
        progress(0.1)
        guard let plan = plan(photos, style: style, shape: shape, seconds: seconds) else { lastProblem = "The video couldn't be planned."; return nil }
        // The music, exactly as long as the video.
        let samples = await Task.detached(priority: .userInitiated) { Synth.track(style.music, seconds: plan.total, bpm: style.bpm).samples }.value
        let music = Synth.file(samples, name: "photo-\(style.id)")
        guard let video = await render(plan, progress: { p in progress(0.1 + 0.8 * p) }) else { return nil }
        guard let music else { progress(1); return video }
        let out = await mux(video: video, music: music, seconds: plan.total)
        try? FileManager.default.removeItem(at: video)
        progress(1)
        return out ?? video
    }

    /// Lays the music under the finished picture and fades it out.
    static func mux(video: URL, music: URL, seconds: Double) async -> URL? {
        let comp = AVMutableComposition()
        let va = AVURLAsset(url: video), ma = AVURLAsset(url: music)
        guard let vt = try? await va.loadTracks(withMediaType: .video).first,
              let cv = comp.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid),
              let dur = try? await va.load(.duration) else { return nil }
        try? cv.insertTimeRange(CMTimeRange(start: .zero, duration: dur), of: vt, at: .zero)
        let mix = AVMutableAudioMix()
        if let mt = try? await ma.loadTracks(withMediaType: .audio).first,
           let ca = comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid) {
            try? ca.insertTimeRange(CMTimeRange(start: .zero, duration: dur), of: mt, at: .zero)
            let p = AVMutableAudioMixInputParameters(track: ca)
            let fade = min(1.5, seconds * 0.2)
            p.setVolumeRamp(fromStartVolume: 1, toEndVolume: 0, timeRange: CMTimeRange(start: CMTime(seconds: seconds - fade, preferredTimescale: 600), duration: CMTime(seconds: fade, preferredTimescale: 600)))
            mix.inputParameters = [p]
        }
        guard let s = AVAssetExportSession(asset: comp, presetName: AVAssetExportPresetHighestQuality) else { return nil }
        let out = VideoEngine.tempURL("mp4")
        s.outputURL = out; s.outputFileType = .mp4; s.audioMix = mix; s.metadata = []
        return await VideoEngine.run(s, seconds: seconds) ? out : nil
    }

    // MARK: the render

    /// Draws every frame with the hardware encoder, reporting 0…1. Runs to the end whether or not the app is in front.
    static func render(_ plan: Plan, progress: @escaping (Double) -> Void) async -> URL? {
        let size = plan.size
        let out = VideoEngine.tempURL("mp4")
        guard let writer = try? AVAssetWriter(outputURL: out, fileType: .mp4) else { lastProblem = "This phone can't save videos right now."; return nil }
        let settings: [String: Any] = [AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: size.width, AVVideoHeightKey: size.height,
                                       AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: Int(size.width * size.height) * 8, AVVideoMaxKeyFrameIntervalKey: fps]]
        let input = AVAssetWriterInput(mediaType: .video, outputSettings: settings)
        input.expectsMediaDataInRealTime = false
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input, sourcePixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
            kCVPixelBufferWidthKey as String: Int(size.width), kCVPixelBufferHeightKey as String: Int(size.height)])
        guard writer.canAdd(input) else { return nil }
        writer.add(input)
        guard writer.startWriting() else { lastProblem = "Saving couldn't start (\(writer.error?.localizedDescription ?? "no reason")).";  return nil }
        writer.startSession(atSourceTime: .zero)

        let ctx = CIContext(options: [.cacheIntermediates: false, .workingColorSpace: CGColorSpace(name: CGColorSpace.sRGB) as Any])
        let scene = Scene(plan: plan)
        let total = Int(plan.total * Double(fps))
        var pool: CVPixelBufferPool?
        CVPixelBufferPoolCreate(nil, nil, [kCVPixelBufferPixelFormatTypeKey: kCVPixelFormatType_32BGRA, kCVPixelBufferWidthKey: Int(size.width), kCVPixelBufferHeightKey: Int(size.height)] as CFDictionary, &pool)
        let queue = DispatchQueue(label: "tenzy.photomotion")
        // Each drawn frame counts as movement, so the writer is abandoned (never waited on for ever) if the encoder
        // stalls; it keeps going while the app is in the background and reports steady progress.
        let ok: Bool? = await Deadline.moving(for: .export) { beat in
            await withCheckedContinuation { (cont: CheckedContinuation<Bool, Never>) in
                let box = Held()
                input.requestMediaDataWhenReady(on: queue) {
                    while input.isReadyForMoreMediaData {
                        if box.frame >= total { input.markAsFinished(); if box.finish() { cont.resume(returning: true) }; return }
                        let t = Double(box.frame) / Double(fps)
                        let img = scene.frame(t: t)
                        var pb: CVPixelBuffer?
                        if let pool { CVPixelBufferPoolCreatePixelBuffer(nil, pool, &pb) }
                        guard let buffer = pb else { box.frame += 1; continue }
                        ctx.render(img, to: buffer, bounds: CGRect(origin: .zero, size: size), colorSpace: CGColorSpace(name: CGColorSpace.sRGB))
                        if !adaptor.append(buffer, withPresentationTime: CMTime(value: CMTimeValue(box.frame), timescale: CMTimeScale(fps))) {
                            input.markAsFinished(); if box.finish() { cont.resume(returning: false) }; return
                        }
                        box.frame += 1
                        beat.at(Double(box.frame))
                        if box.frame % 6 == 0 { progress(Double(box.frame) / Double(total)) }
                    }
                }
            }
        }
        guard ok == true else { lastProblem = "Saving stopped part-way. Tap Make again — your photos and style are kept."; writer.cancelWriting(); return nil }
        await writer.finishWriting()
        progress(1)
        return writer.status == .completed ? out : nil
    }
}

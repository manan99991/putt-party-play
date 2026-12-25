import AVFoundation
import CoreImage
import UIKit
import Vision

/// Funny moments (26 Nov, Manan: "the chance to make it the most funny movies of all"): one moment of a video gets a
/// classic comedy beat — the record-scratch freeze ("Yep. That's me."), a dramatic zoom with "dun dun dun", awkward
/// crickets, air horns, a boing, or a ba-dum-tss at the end. The moment is found for you (the loudest laugh or shout)
/// and can be moved. Every sound is Tenzy's own (Synth); everything is made on the phone.
enum FunnyMoment {
        Kind(id: "scratch", name: "Record scratch", emoji: "💿", line: "Freeze! \"Yep. That's me.\"", sound: "scratch", freeze: 2.6, words: "Yep. That's me."),
        Kind(id: "dramatic", name: "Dramatic zoom", emoji: "😱", line: "Zooms in on a face — dun dun dun", sound: "sting", freeze: 0, words: ""),
        Kind(id: "crickets", name: "Awkward silence", emoji: "🦗", line: "Everything stops. Crickets.", sound: "crickets", freeze: 2.4, words: "…"),
        Kind(id: "horn", name: "Air horns", emoji: "📯", line: "Horns, a flash and a shake", sound: "horn", freeze: 0, words: ""),
        Kind(id: "boing", name: "Boing", emoji: "🪀", line: "The picture bounces like a spring", sound: "boing", freeze: 0, words: ""),
        Kind(id: "rimshot", name: "Ba-dum-tss", emoji: "🥁", line: "The ending freezes on a drum hit", sound: "rimshot", freeze: 1.8, words: ""),
    ]

    // MARK: where


    static func loudness(_ url: URL, hop: Double = 0.05) async -> [Double] {
        let asset = AVURLAsset(url: url)
        guard let track = try? await asset.loadTracks(withMediaType: .audio).first, let reader = try? AVAssetReader(asset: asset) else { return [] }
        let out = AVAssetReaderTrackOutput(track: track, outputSettings: [AVFormatIDKey: kAudioFormatLinearPCM, AVLinearPCMBitDepthKey: 16,
                                                                         AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false,
                                                                         AVNumberOfChannelsKey: 1, AVSampleRateKey: 16000])
        reader.add(out)
        guard reader.startReading() else { return [] }
        let per = Int(16000 * hop)
        var loud: [Double] = [], acc = 0.0, n = 0
        while let buf = out.next(of: asset), let block = CMSampleBufferGetDataBuffer(buf) {
            var len = 0; var ptr: UnsafeMutablePointer<Int8>?
            guard CMBlockBufferGetDataPointer(block, atOffset: 0, lengthAtOffsetOut: nil, totalLengthOut: &len, dataPointerOut: &ptr) == noErr, let ptr else { continue }
            ptr.withMemoryRebound(to: Int16.self, capacity: len / 2) { s in
                for i in 0..<(len / 2) {
                    let x = Double(s[i]) / 32768; acc += x * x; n += 1
                    if n == per { loud.append(sqrt(acc / Double(n))); acc = 0; n = 0 }
                }
            }
        }
        return loud
    }

    // MARK: the picture



    // MARK: making it


    /// The video with one moment in it. `clip`: only a few seconds around it.
    static func make(_ source: URL, kind kindID: String, at chosen: Double?, words: String?, clip: Bool = false, progress: ((Double) -> Void)? = nil) async -> URL? {
        var at = chosen
        if at == nil {
            let d = await VideoEngine.duration(source)
            at = moment(loudness: await loudness(source), hop: 0.05, duration: d, kind: kindID)
        }
        return await make(source, jokes: [Joke(kind: kindID, at: at ?? 0, words: words)], clip: clip, progress: progress)
    }



    /// The video with every joke in, sound kept and each joke's sound on top, saved once. nil if the phone couldn't make it.
    /// `clip`: only from 5 seconds before the first to 3 after the last, so a joke lands in a short clip and not in a whole recording.
    static func make(_ source: URL, jokes chosen: [Joke], clip: Bool = false, progress: ((Double) -> Void)? = nil) async -> URL? {
        let asset = AVURLAsset(url: source)
        guard !chosen.isEmpty, let vTrack = try? await asset.loadTracks(withMediaType: .video).first else { return nil }
        let aTrack = try? await asset.loadTracks(withMediaType: .audio).first
        let duration = (try? await asset.load(.duration).seconds) ?? 0
        guard duration > 0.5 else { return nil }
        let fps = Double((try? await vTrack.load(.nominalFrameRate)) ?? 30)
        let frame = 1 / max(1, min(60, fps))
        // In time order. Ba-dum-tss is the end, whatever else there is.
        let jokes = chosen.map { j in var j = j; j.at = min(max(0, j.kind == "rimshot" ? duration : j.at), duration - frame); return j }.sorted { ($0.at, $0.kind == "rimshot" ? 1 : 0) < ($1.at, $1.kind == "rimshot" ? 1 : 0) }
        let start = clip ? max(0, jokes[0].at - 5) : 0, end = clip ? min(duration, jokes[jokes.count - 1].at + 3) : duration
        let lands = times(jokes, start: start, end: end).at

        // The edit: everything up to a joke, its stopped frame, and on.
        let comp = AVMutableComposition()
        guard let cv = comp.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid) else { return nil }
        cv.preferredTransform = (try? await vTrack.load(.preferredTransform)) ?? .identity
        let ca = aTrack != nil ? comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid) : nil
        let ts: (Double) -> CMTime = { CMTime(seconds: $0, preferredTimescale: 600) }
        do {
            var from = start, at = 0.0
            func play(to: Double) throws {
                guard to - from > 1.0 / 600 else { return }
                let r = CMTimeRange(start: ts(from), end: ts(to))
                try cv.insertTimeRange(r, of: vTrack, at: ts(at))
                if let aTrack, let ca { try ca.insertTimeRange(r, of: aTrack, at: ts(at)) }
                at += to - from; from = to
            }
            for j in jokes {
                try play(to: j.at)
                let hold = kind(j.kind).freeze
                guard hold > 0 else { continue }
                try cv.insertTimeRange(CMTimeRange(start: ts(j.at), duration: ts(frame)), of: vTrack, at: ts(at))
                cv.scaleTimeRange(CMTimeRange(start: ts(at), duration: ts(frame)), toDuration: ts(hold))
                ca?.insertEmptyTimeRange(CMTimeRange(start: ts(at), duration: ts(hold)))
                at += hold
            }
            if jokes.last?.kind != "rimshot", end - from > frame { try play(to: end) }
        } catch { return nil }
        // Each joke's own sound, on its own track, at its moment.
        // The sound's asset is kept until it's in (a track doesn't hold on to its asset), and a track that couldn't be
        // filled is taken out: an empty sound track stops the whole export (Beat Reel, 26 Nov).
        for (j, t) in zip(jokes, lands) {
            guard let sfxURL = Synth.file(Synth.effect(kind(j.kind).sound), name: "sfx") else { continue }
            let sfx = AVURLAsset(url: sfxURL)
            if let sfxTrack = try? await sfx.loadTracks(withMediaType: .audio).first,
               let cs = comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid) {
                let len = (try? await sfx.load(.duration)) ?? ts(1)
                if (try? cs.insertTimeRange(CMTimeRange(start: .zero, duration: len), of: sfxTrack, at: ts(t))) == nil { comp.removeTrack(cs) }
            }
            withExtendedLifetime(sfx) {}
        }

        // The picture: each frame gets the look of the joke that landed last before it.
        struct Shown: Sendable { let at: Double, kind: String, freeze: Double, focus: CGPoint, words: String }
        var list: [Shown] = []
        for (j, t) in zip(jokes, lands) {
            if Task.isCancelled { return nil }
            let k = kind(j.kind)
            list.append(Shown(at: t, kind: j.kind, freeze: k.freeze, focus: await faceFocus(source, at: j.at), words: k.freeze > 0 ? (j.words ?? k.words).trimmingCharacters(in: .whitespaces) : ""))
        }
        let shown = list
        let orient = orientation((try? await vTrack.load(.preferredTransform)) ?? .identity)
        let cache = WordsCache()
        guard let vc = try? await AVMutableVideoComposition.videoComposition(with: comp, applyingCIFiltersWithHandler: { request in
            let render = request.renderSize, t = request.compositionTime.seconds
            var src = request.sourceImage
            if abs(src.extent.width - render.width) > 2 || abs(src.extent.height - render.height) > 2, orient != .up { src = src.oriented(orient) }
            if src.extent.origin != .zero { src = src.transformed(by: CGAffineTransform(translationX: -src.extent.minX, y: -src.extent.minY)) }
            let j = shown.last { $0.at <= t + 0.0005 } ?? shown[0]
            let l = look(j.kind, dt: t - j.at, freeze: j.freeze)
            var words: CIImage?
            if l.words > 0, !j.words.isEmpty { words = cache.image(j.words, size: render) }
            request.finish(with: apply(l, to: src, size: render, focus: j.focus, words: words), context: nil)
        }) else { return nil }
        vc.inStandardColor()

        guard let s = AVAssetExportSession(asset: comp, presetName: AVAssetExportPresetHighestQuality) else { return nil }
        let out = VideoEngine.tempURL("mp4")
        s.outputURL = out; s.outputFileType = .mp4; s.videoComposition = vc; s.metadata = []
        let total = comp.duration.seconds
        let poll = Task { while !Task.isCancelled { progress?(Double(s.progress)); try? await Task.sleep(nanoseconds: 250_000_000) } }
        defer { poll.cancel() }
        return await VideoEngine.run(s, seconds: total) ? out : nil
    }

    /// The words, drawn once per size (the handler runs on many threads).
    private final class WordsCache: @unchecked Sendable {
        private var made: [String: CIImage] = [:]
        private let lock = NSLock()
        func image(_ text: String, size: CGSize) -> CIImage? {
            let key = "\(text)|\(Int(size.width))x\(Int(size.height))"
            lock.lock(); defer { lock.unlock() }
            if let m = made[key] { return m }
            let c = Celebrate.Caption(text: text, scale: 0.075, center: CGPoint(x: 0.5, y: 0.82))
            guard let ui = Celebrate.captionImage(c, frame: size), let cg = ui.cgImage else { return nil }
            let img = CIImage(cgImage: cg)
            let placed = img.transformed(by: CGAffineTransform(translationX: (size.width - img.extent.width) / 2, y: size.height * 0.12))
            made[key] = placed
            return placed
        }
    }

    /// One frame with `l` on it: zoomed toward the face, shaken, squashed, greyed, flashed, with the words.
    static func apply(_ l: Look, to src: CIImage, size: CGSize, focus: CGPoint, words: CIImage?) -> CIImage {
        let rect = CGRect(origin: .zero, size: size)
        let fx = focus.x * size.width, fy = focus.y * size.height
        var tr = CGAffineTransform(translationX: -fx, y: -fy)
            .concatenating(CGAffineTransform(scaleX: l.zoom * (2 - l.squash), y: l.zoom * l.squash))
            .concatenating(CGAffineTransform(translationX: fx + l.dx * size.width, y: fy + l.dy * size.height))
        if l.zoom < 1 {   // pulling back shows a soft frame around the picture, never black edges
            tr = CGAffineTransform(translationX: -size.width / 2, y: -size.height / 2)
                .concatenating(CGAffineTransform(scaleX: l.zoom, y: l.zoom)).concatenating(CGAffineTransform(translationX: size.width / 2, y: size.height / 2))
        }
        var img = src.clampedToExtent().transformed(by: tr).cropped(to: rect)
        if l.zoom < 1 { img = img.composited(over: src.clampedToExtent().applyingGaussianBlur(sigma: 30).cropped(to: rect)) }
        if l.grey > 0 {
            let g = img.applyingFilter("CIPhotoEffectNoir")
            img = img.applyingFilter("CIDissolveTransition", parameters: [kCIInputTargetImageKey: g, kCIInputTimeKey: l.grey]).cropped(to: rect)
        }
        if l.flash > 0 {
            img = CIImage(color: CIColor(red: 1, green: 1, blue: 1, alpha: l.flash)).cropped(to: rect).composited(over: img)
        }
        if let words, l.words > 0 {
            img = words.applyingFilter("CIColorMatrix", parameters: ["inputAVector": CIVector(x: 0, y: 0, z: 0, w: l.words)]).composited(over: img)
        }
        return img.cropped(to: rect)
    }

    /// Where to zoom: the biggest face at the moment (0…1, origin bottom left), or the middle a little high.
    static func faceFocus(_ url: URL, at t: Double) async -> CGPoint {
        let gen = AVAssetImageGenerator(asset: AVURLAsset(url: url))
        gen.appliesPreferredTrackTransform = true
        gen.requestedTimeToleranceBefore = .zero; gen.requestedTimeToleranceAfter = CMTime(seconds: 0.1, preferredTimescale: 600)
        guard let cg = try? await gen.image(at: CMTime(seconds: t, preferredTimescale: 600)).image else { return CGPoint(x: 0.5, y: 0.58) }
        let req = VNDetectFaceRectanglesRequest()
        try? VNImageRequestHandler(cgImage: cg, options: [:]).look([req])
        guard let f = req.results?.max(by: { $0.boundingBox.width < $1.boundingBox.width }) else { return CGPoint(x: 0.5, y: 0.58) }
        return CGPoint(x: f.boundingBox.midX, y: f.boundingBox.midY)
    }

    static func orientation(_ tr: CGAffineTransform) -> CGImagePropertyOrientation {
        switch (tr.a, tr.b, tr.c, tr.d) {
        case (0, 1, -1, 0): return .right
        case (0, -1, 1, 0): return .left
        case (-1, 0, 0, -1): return .down
        default: return .up
        }
    }
}

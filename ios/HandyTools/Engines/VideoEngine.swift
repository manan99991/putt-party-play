import UIKit
import AVFoundation
import PhotosUI
import SwiftUI
import ImageIO
import UniformTypeIdentifiers
import CoreTransferable

/// The video engine behind Video, Format Fixer and Share-Ready: trim, mute, extract audio, convert
/// to MP4, make a GIF, thumbnail — plus a background-task wrapper so a long export survives the
/// user switching apps (the #1 compressor-app complaint: "lost 20 minutes when I backgrounded it").
enum VideoEngine {

    // MARK: background-safe work

    /// Runs `work` under a UIKit background task so iOS keeps us alive for the few minutes an export needs.
    @MainActor private final class BGToken { var id: UIBackgroundTaskIdentifier = .invalid
        func end() { if id != .invalid { UIApplication.shared.endBackgroundTask(id); id = .invalid } } }

    @MainActor
    static func backgrounded<T>(_ name: String, _ work: () async -> T) async -> T {
        let token = BGToken()
        token.id = UIApplication.shared.beginBackgroundTask(withName: name) { token.end() }
        let result = await work()
        token.end()
        return result
    }

    static func tempURL(_ ext: String) -> URL {
        FileManager.default.temporaryDirectory.appendingPathComponent("Tenzy-\(UUID().uuidString.prefix(6)).\(ext)")
    }

    // MARK: info

    static func duration(_ url: URL) async -> Double { (try? await AVURLAsset(url: url).load(.duration).seconds) ?? 0 }

    static func thumbnail(_ url: URL, at seconds: Double = 0.5, maxDim: CGFloat = 640) async -> UIImage? {
        let gen = AVAssetImageGenerator(asset: AVURLAsset(url: url))
        gen.appliesPreferredTrackTransform = true
        gen.maximumSize = CGSize(width: maxDim, height: maxDim)
        guard let cg = gen.grab(seconds) else { return nil }
        return UIImage(cgImage: cg)
    }

    /// The BEST still from a clip, not a blind midpoint grab. Fallback: samples frames across the middle of the
    /// clip, scores each for sharpness (edge energy) and good exposure, and returns the sharpest,
    /// well-exposed one at full size. Falls back to the midpoint if scoring can't run.
    static func bestFrame(_ url: URL, maxDim: CGFloat = 1920) async -> UIImage? {
        // 25 Dec: the best MOMENT, not just the sharpest frame: smiles, open eyes, a good face shot, Vision's aesthetics, the action
        // and the loudest instant (MomentFinder). The sharpest-frame pick below is only for a clip that can't be read that way.
        if let best = await MomentFinder.moments(url).first, let img = await thumbnail(url, at: best.t, maxDim: maxDim) { return img }
        let asset = AVURLAsset(url: url)
        let dur = (try? await asset.load(.duration).seconds) ?? 0
        guard dur > 0.2 else { return await thumbnail(url, at: max(0, dur / 2), maxDim: maxDim) }
        let gen = AVAssetImageGenerator(asset: asset)
        gen.appliesPreferredTrackTransform = true
        gen.requestedTimeToleranceBefore = .zero
        gen.requestedTimeToleranceAfter = .zero
        gen.maximumSize = CGSize(width: 200, height: 200)   // small copies — scoring stays fast
        // Skip the first/last ~8% where title cards, fades and black frames usually sit.
        let lo = dur * 0.08, hi = dur * 0.92
        let n = 9
        var bestScore = -1.0
        var bestTime = dur * 0.5
        for i in 0..<n {
            let t = n == 1 ? dur * 0.5 : lo + (hi - lo) * Double(i) / Double(n - 1)
            guard let cg = gen.grab(t) else { continue }
            let s = sharpnessScore(cg)
            if s > bestScore { bestScore = s; bestTime = t }
        }
        return await thumbnail(url, at: bestTime, maxDim: maxDim)
    }

    /// A rough "sharp and well-exposed?" score: average squared luminance gradient on a tiny grayscale
    /// copy (high = crisp detail, low = blurry/flat), knocked down hard when the frame is near-black or
    /// blown out — the title/fade frames a midpoint grab so often lands on.
    private static func sharpnessScore(_ cg: CGImage) -> Double {
        let w = 96, h = 96
        guard let px = GrayPixels.read(cg, w: w, h: h) else { return 0 }
        var grad = 0.0, mean = 0.0
        for v in px { mean += Double(v) }
        mean /= Double(px.count)
        for y in 0..<h {
            for x in 0..<(w - 1) {
                let i = y * w + x
                let dx = Double(Int(px[i + 1]) - Int(px[i]))
                grad += dx * dx
                if y < h - 1 { let dy = Double(Int(px[i + w]) - Int(px[i])); grad += dy * dy }
            }
        }
        grad /= Double(px.count)
        let exposure = (mean < 18 || mean > 238) ? 0.1 : 1.0   // mostly black or blown → almost certainly not the shot
        return grad * exposure
    }

    // MARK: operations

    /// Re-wrap/re-encode as H.264/AAC MP4 (plays on Windows, Android, the web). Drops metadata.
    /// Robust by design — handles ANY source the device can decode and never hangs:
    ///   1. already H.264 → a fast passthrough re-wrap to .mp4 (no re-encode);
    ///   2. otherwise a bounded reader/writer transcode that decodes each frame (HEVC, HDR → SDR,
    ///      unusual codecs) and re-encodes H.264 — this is what AVAssetExportSession can't reliably do.
    /// Every path is time-bounded, so a wedged codec fails cleanly instead of freezing the UI.
    static func toMP4(_ src: URL, progress: ((Double) -> Void)? = nil) async -> URL? {
        let asset = AVURLAsset(url: src)
        // A clip that still holds a cut-off part is made again below, never copied.
        if await isH264(asset), await !HiddenPart.inFile(src), let fast = await export(asset, preset: AVAssetExportPresetPassthrough, type: .mp4, ext: "mp4") {
            progress?(1); return fast
        }
        return await transcodeH264(asset, progress: progress)
    }

    /// True when the first video track is already H.264 (so we can re-wrap instead of re-encoding).
    static func isH264(_ asset: AVAsset) async -> Bool {
        guard let t = try? await asset.loadTracks(withMediaType: .video).first,
              let desc = (try? await t.load(.formatDescriptions))?.first else { return false }
        return CMFormatDescriptionGetMediaSubType(desc) == kCMVideoCodecType_H264
    }

    /// Universal video → H.264/AAC MP4 transcode via AVAssetReader/Writer. Decodes to BGRA pixel
    /// buffers (so any playable source works, HDR included — flattened to SDR) and re-encodes H.264.
    /// No time limit (any length, any size); progress is reported and the continuation resumes on every
    /// path. It stops only when its task is cancelled (the person taps Stop). `maxDimension` caps the longest side; `videoBps` sets the
    /// video bitrate (both derive sane defaults from the source when nil). `progress` is 0...1.
    static func transcodeH264(_ asset: AVAsset, maxDimension: CGFloat? = nil, videoBps: Int? = nil,
                              progress: ((Double) -> Void)? = nil) async -> URL? {
        guard let vTrack = try? await asset.loadTracks(withMediaType: .video).first else { return nil }
        let aTrack = try? await asset.loadTracks(withMediaType: .audio).first
        let natural = (try? await vTrack.load(.naturalSize)) ?? CGSize(width: 1280, height: 720)
        let transform = (try? await vTrack.load(.preferredTransform)) ?? .identity
        let durationSec = (try? await asset.load(.duration))?.seconds ?? 0

        let longest = max(natural.width, natural.height, 2)
        let scale = maxDimension.map { min(1, $0 / longest) } ?? 1
        let outW = max(2, Int(natural.width * scale / 2) * 2)
        let outH = max(2, Int(natural.height * scale / 2) * 2)
        // Default bitrate: ~pixels × fps heuristic, capped — good quality without being wasteful.
        let bps = videoBps ?? min(16_000_000, max(1_500_000, outW * outH * 4))

        let out = tempURL("mp4")
        guard let reader = try? Guarded.reader(asset: asset),
              let writer = try? AVAssetWriter(outputURL: out, fileType: .mp4) else { return nil }

        let vOut = AVAssetReaderTrackOutput(track: vTrack, outputSettings: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
            kCVPixelBufferWidthKey as String: outW,
            kCVPixelBufferHeightKey as String: outH,
        ])
        vOut.alwaysCopiesSampleData = false
        guard reader.canAdd(vOut) else { return nil }
        reader.add(vOut)

        let vIn = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.h264,
            AVVideoWidthKey: outW, AVVideoHeightKey: outH,
            AVVideoCompressionPropertiesKey: [
                AVVideoAverageBitRateKey: bps,
                AVVideoProfileLevelKey: AVVideoProfileLevelH264HighAutoLevel,
            ],
        ])
        vIn.expectsMediaDataInRealTime = false
        vIn.transform = transform
        guard writer.canAdd(vIn) else { return nil }
        writer.add(vIn)

        var aOut: AVAssetReaderTrackOutput?
        var aIn: AVAssetWriterInput?
        if let aTrack {
            let o = AVAssetReaderTrackOutput(track: aTrack, outputSettings: [AVFormatIDKey: kAudioFormatLinearPCM])
            o.alwaysCopiesSampleData = false
            let i = AVAssetWriterInput(mediaType: .audio, outputSettings: [
                AVFormatIDKey: kAudioFormatMPEG4AAC, AVNumberOfChannelsKey: 2, AVSampleRateKey: 44_100, AVEncoderBitRateKey: 96_000,
            ])
            i.expectsMediaDataInRealTime = false
            if reader.canAdd(o), writer.canAdd(i) { reader.add(o); writer.add(i); aOut = o; aIn = i }
        }

        guard reader.startReading(), writer.startWriting() else { return nil }
        writer.startSession(atSourceTime: .zero)

        // No time limit: a long or 4K video takes its time, with progress showing. It ends on Stop, or when not one frame has been written
        // for a minute.
        let finished = await Deadline.moving(for: .export) { beat -> Bool in
                await withCheckedContinuation { (cont: CheckedContinuation<Void, Never>) in
                    let dg = DispatchGroup()
                    dg.enter()
                    vIn.requestMediaDataWhenReady(on: DispatchQueue(label: "tenzy.tc.v")) {
                        while vIn.isReadyForMoreMediaData {
                            // Leave on end-of-stream, a failed append, OR a reader/writer error — so the
                            // group always balances and the continuation always resumes (no dangling hang
                            // if an append pushes the writer into a not-ready failed state).
                            if writer.status == .failed || reader.status == .failed || reader.status == .cancelled {
                                vIn.markAsFinished(); dg.leave(); break
                            }
                            guard let s = vOut.copyNextSampleBuffer(), vIn.append(s) else {
                                vIn.markAsFinished(); dg.leave(); break
                            }
                            beat.mark()
                            // Report real progress from how far through the timeline this frame sits, so
                            // the UI can show a moving percentage instead of an endless spinner. (Capped
                            // just under 1 — the final 1.0 is reported once writing actually completes.)
                            if durationSec > 0, let p = progress {
                                p(min(0.99, CMSampleBufferGetPresentationTimeStamp(s).seconds / durationSec))
                            }
                        }
                    }
                    if let aIn, let aOut {
                        dg.enter()
                        aIn.requestMediaDataWhenReady(on: DispatchQueue(label: "tenzy.tc.a")) {
                            while aIn.isReadyForMoreMediaData {
                                if writer.status == .failed || reader.status == .failed || reader.status == .cancelled {
                                    aIn.markAsFinished(); dg.leave(); break
                                }
                                guard let s = aOut.copyNextSampleBuffer(), aIn.append(s) else {
                                    aIn.markAsFinished(); dg.leave(); break
                                }
                            }
                        }
                    }
                    dg.notify(queue: .global(qos: .userInitiated)) { writer.finishWriting { cont.resume() } }
                }
                return writer.status == .completed
        } ?? false
        if !finished, !Task.isCancelled { StuckFile.say(StuckFile.source(asset, part: 0)) } else if finished { StuckFile.clear() }
        if !finished { reader.cancelReading(); if writer.status == .writing { writer.cancelWriting() } }
        if finished { progress?(1); return out }
        try? FileManager.default.removeItem(at: out)
        return nil
    }

    /// Keep only [start, end]. Copied when the cut falls on a key picture; otherwise every picture is made again, so that nothing of what was cut off
    /// stays in the file. `strict` (posts and pieces for others): nil rather than a copy that may still hold it, and no date or place in it.
    static func trim(_ src: URL, start: Double, end: Double, strict: Bool = false, progress: ((Double) -> Void)? = nil) async -> URL? {
        let range = CMTimeRange(start: CMTime(seconds: start, preferredTimescale: 600), end: CMTime(seconds: end, preferredTimescale: 600)), asset = AVURLAsset(url: src)
        let said = strict ? [] : await day(asset)
        // (Only tried where a copy can come out clean: on a ten-minute film a copy that is thrown away again is half a minute lost.)
        if await HiddenPart.canCopy(asset, from: start), let fast = await export(asset, preset: AVAssetExportPresetPassthrough, type: .mp4, ext: "mp4", range: range, metadata: said) { return fast }
        if Task.isCancelled { return nil }
        let src = StuckFile.source(asset, part: 0)
        if StuckFile.stuckLately(src) { return nil }      // it stood still once: named on the page, never tried twice more
        if let made = await afresh(asset, range: range, metadata: said, progress: progress) { return made }
        guard !strict, !Task.isCancelled, !StuckFile.stuckLately(src), let copy = await export(asset, preset: AVAssetExportPresetPassthrough, type: .mp4, ext: "mp4", range: range, metadata: said, anyway: true) else { return nil }
        return copy
    }

    /// The day it was filmed, and nothing else the camera wrote: a trimmed clip is often shared, and the place may not travel along. (24 Dec)
    static func day(_ asset: AVAsset) async -> [AVMetadataItem] {
        var said: String?
        for i in (try? await asset.load(.metadata)) ?? [] where said == nil {
            let k = (i.identifier?.rawValue ?? "").lowercased()
            if i.commonKey == .commonKeyCreationDate || k.hasSuffix("creationdate") || k.hasSuffix("%a9day") { said = try? await i.load(.stringValue) }
        }
        if said == nil, let d = try? await asset.load(.creationDate) { if let t = try? await d.load(.stringValue) { said = t } else if let t = try? await d.load(.dateValue) { said = ISO8601DateFormatter().string(from: t) } }
        guard let said, !said.isEmpty else { return [] }
        // An MP4 has its own place for it: iPhone's own name for the day is left out of one without a word.
        return [AVMetadataIdentifier.quickTimeMetadataCreationDate, .iTunesMetadataReleaseDate].map { k in let m = AVMutableMetadataItem(); m.identifier = k; m.value = said as NSString; m.dataType = kCMMetadataBaseDataType_UTF8 as String; return m }
    }

    /// Every picture made again, in the same kind of video as the original: its own size, its own pictures a second, HDR stays HDR. Nothing of what was cut off comes along.
    private static func afresh(_ asset: AVURLAsset, range: CMTimeRange? = nil, metadata: [AVMetadataItem], progress: ((Double) -> Void)? = nil) async -> URL? {
        #if DEBUG
        if HiddenPart.cannot { return nil }
        #endif
        await MainActor.run { RunProgress.shared.begin() }
        let out = await Respeed.again(asset, range: range, metadata: metadata) { f in progress?(f); Task { @MainActor in RunProgress.shared.set(min(0.99, f)) } }
        await MainActor.run { RunProgress.shared.end() }
        if let out { if await !HiddenPart.inFile(out) { return out }; try? FileManager.default.removeItem(at: out) }
        if Task.isCancelled { return nil }
        // "Highest quality" alone only copies an H.264 film, with what was cut off still in it: it's told to draw every picture. (24 Dec, seen on a test film)
        guard let v = try? await asset.loadTracks(withMediaType: .video).first, let c = try? await AVMutableVideoComposition.videoComposition(withPropertiesOf: asset) else { return nil }
        c.sourceTrackIDForFrameTiming = v.trackID; c.inStandardColor()
        return await export(asset, preset: AVAssetExportPresetHighestQuality, type: .mp4, ext: "mp4", range: range, metadata: metadata, drawn: c)
    }
    /// The clip itself, or made again when something that was cut off is still in its file. nil when that can't be done.
    static func withoutHidden(_ src: URL, progress: ((Double) -> Void)? = nil) async -> URL? {
        guard await HiddenPart.inFile(src) else { return src }
        let asset = AVURLAsset(url: src)
        if let made = await afresh(asset, metadata: (try? await asset.load(.metadata)) ?? [], progress: progress) { return made }
        if !Task.isCancelled { HiddenPart.mark(src) }          // whoever goes on with it as it is shows the words with it
        return nil
    }
    /// For a job that copies: the clean clip, or the clip as it is, and then what it makes is marked as maybe still holding the cut-off part.
    private static func cleaned(_ src: URL) async -> (url: URL, clean: Bool) { if let u = await withoutHidden(src) { return (u, true) }; return (src, false) }

    /// Video only — strip every audio track.
    static func mute(_ src: URL) async -> URL? {
        let (from, clean) = await cleaned(src), asset = AVURLAsset(url: from), said = await day(asset); if Task.isCancelled { return nil }
        guard let vTrack = try? await asset.loadTracks(withMediaType: .video).first else { return nil }
        let comp = AVMutableComposition()
        guard let cv = comp.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid) else { return nil }
        let dur = (try? await asset.load(.duration)) ?? .zero
        try? cv.insertTimeRange(CMTimeRange(start: .zero, duration: dur), of: vTrack, at: .zero)
        cv.preferredTransform = (try? await vTrack.load(.preferredTransform)) ?? .identity
        // Dropping the sound needs no re-encoding: copy the picture as it is (seconds, not minutes), and only
        // re-encode if this phone can't pass the picture straight through.
        if let fast = await export(comp, preset: AVAssetExportPresetPassthrough, type: .mp4, ext: "mp4", metadata: said, anyway: !clean) { return fast }
        if let fast = await export(comp, preset: AVAssetExportPresetPassthrough, type: .mov, ext: "mov", metadata: said, anyway: !clean) { return fast }
        return await export(comp, preset: AVAssetExportPresetHighestQuality, type: .mp4, ext: "mp4", metadata: said, anyway: !clean)
    }

    /// The video with its sound swapped for `audio` (a changed voice, say): the picture is copied as it is, the new
    /// sound laid over it from the start, trimmed to the video's length.
    static func replaceAudio(video src: URL, with audio: URL) async -> URL? {
        let (from, clean) = await cleaned(src), v = AVURLAsset(url: from), a = AVURLAsset(url: audio)
        guard let vTrack = try? await v.loadTracks(withMediaType: .video).first,
              let aTrack = try? await a.loadTracks(withMediaType: .audio).first,
              let vDur = try? await v.load(.duration), let aDur = try? await a.load(.duration) else { return nil }
        let comp = AVMutableComposition()
        guard let cv = comp.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid),
              let ca = comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid) else { return nil }
        guard (try? cv.insertTimeRange(CMTimeRange(start: .zero, duration: vDur), of: vTrack, at: .zero)) != nil,
              (try? ca.insertTimeRange(CMTimeRange(start: .zero, duration: CMTimeMinimum(vDur, aDur)), of: aTrack, at: .zero)) != nil else { return nil }
        cv.preferredTransform = (try? await vTrack.load(.preferredTransform)) ?? .identity
        // The new sound is WAV/PCM, which an MP4 can't carry as-is, so the export re-encodes the sound only where needed.
        if let fast = await export(comp, preset: AVAssetExportPresetHighestQuality, type: .mp4, ext: "mp4", anyway: !clean) { return fast }
        return await export(comp, preset: AVAssetExportPresetHighestQuality, type: .mov, ext: "mov", anyway: !clean)
    }

    /// A soundtrack (AAC) laid under a silent video — picture and sound both copied as they are, so it takes seconds
    /// and the picture loses nothing. Re-encodes only if this phone can't copy them straight across.
    static func layAudio(_ audio: URL, under src: URL) async -> URL? {
        let (from, clean) = await cleaned(src), v = AVURLAsset(url: from), a = AVURLAsset(url: audio)
        guard let vTrack = try? await v.loadTracks(withMediaType: .video).first,
              let aTrack = try? await a.loadTracks(withMediaType: .audio).first,
              let vDur = try? await v.load(.duration), let aDur = try? await a.load(.duration) else { return nil }
        let comp = AVMutableComposition()
        guard let cv = comp.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid),
              let ca = comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid) else { return nil }
        guard (try? cv.insertTimeRange(CMTimeRange(start: .zero, duration: vDur), of: vTrack, at: .zero)) != nil,
              (try? ca.insertTimeRange(CMTimeRange(start: .zero, duration: CMTimeMinimum(vDur, aDur)), of: aTrack, at: .zero)) != nil else { return nil }
        cv.preferredTransform = (try? await vTrack.load(.preferredTransform)) ?? .identity
        if let fast = await export(comp, preset: AVAssetExportPresetPassthrough, type: .mp4, ext: "mp4", anyway: !clean) { return fast }
        return await export(comp, preset: AVAssetExportPresetHighestQuality, type: .mp4, ext: "mp4", anyway: !clean)
    }

    /// Audio only, as M4A (AAC). iOS has no built-in MP3 encoder; M4A plays everywhere.
    static func extractAudio(_ src: URL) async -> URL? {
        let asset = AVURLAsset(url: src)
        guard let tracks = try? await asset.loadTracks(withMediaType: .audio), !tracks.isEmpty else { return nil }
        return await export(asset, preset: AVAssetExportPresetAppleM4A, type: .m4a, ext: "m4a")
    }

    /// Re-container a video into MOV or M4V (H.264/AAC). Tries a fast passthrough when the source codec
    /// already fits the container; otherwise re-encodes at high quality. Metadata is dropped. Returns
    /// nil only if the device can't produce that container for this source (caller skips + reports it).
    static func convertContainer(_ src: URL, type: AVFileType, ext: String) async -> URL? {
        let (from, clean) = await cleaned(src), asset = AVURLAsset(url: from)
        if let fast = await export(asset, preset: AVAssetExportPresetPassthrough, type: type, ext: ext, anyway: !clean) { return fast }
        return await export(asset, preset: AVAssetExportPresetHighestQuality, type: type, ext: ext, anyway: !clean)
    }

    private static func export(_ asset: AVAsset, preset: String, type: AVFileType, ext: String, range: CMTimeRange? = nil, metadata: [AVMetadataItem] = [], drawn: AVVideoComposition? = nil, anyway: Bool = false) async -> URL? {
        guard let session = AVAssetExportSession(asset: asset, presetName: preset) else { return nil }
        let out = tempURL(ext)
        session.outputURL = out
        session.outputFileType = type
        session.shouldOptimizeForNetworkUse = true
        session.metadata = metadata
        if let range { session.timeRange = range }
        if let drawn { session.videoComposition = drawn }
        let whole = (try? await asset.load(.duration))?.seconds ?? 0
        let seconds = range?.duration.seconds ?? whole
        guard await run(session, seconds: seconds) else { return nil }
        // A copy that carries the cut-off part along isn't handed over: the next way makes the pictures afresh. Only when nothing else worked is it, and marked.
        if type != .m4a, await HiddenPart.inFile(out) {
            print("DIAG| \(preset) kept a cut-off part\(anyway ? ", said on the page" : ": made afresh")")
            guard anyway else { try? FileManager.default.removeItem(at: out); return nil }
            HiddenPart.mark(out)
        }
        return out
    }

    /// Runs an export with a live percentage on the run screen and a ceiling that grows with the clip
    /// (a flat 3 minutes failed long or 4K videos that were simply still working). A wedged export is
    /// cancelled so the tool says so instead of freezing.
    static func run(_ session: AVAssetExportSession, seconds: Double) async -> Bool {
        await MainActor.run { RunProgress.shared.begin() }
        let completed = await ExportGuard.run(session) { p in Task { @MainActor in RunProgress.shared.set(min(0.99, p)) } }
        await MainActor.run { RunProgress.shared.end() }
        return completed
    }
}

// MARK: - GIF

/// Extract frames across a trim range and write them as a looping GIF.
/// - Parameter order: the order to play the frames in, given how many there are (a boomerang or a reversed loop). nil plays them as filmed.
func tenzyGIFFromVideo(url: URL, start: Double, duration: Double, fps: Double, speed: Double, maxDim: CGFloat, order: ((Int) -> [Int])? = nil) async -> URL? {
    let asset = AVURLAsset(url: url)
    let gen = AVAssetImageGenerator(asset: asset)
    gen.appliesPreferredTrackTransform = true
    gen.requestedTimeToleranceBefore = .zero
    gen.requestedTimeToleranceAfter = .zero
    gen.maximumSize = CGSize(width: maxDim, height: maxDim)
    let total = max(0.2, duration)
    // As many frames as fit in memory (240 at 480 px). 23 Dec: it stopped at 72 but still showed each for 1/12 s, so a
    // 30-second video played five times too fast. What can't be kept is now spread out, at the video's real speed.
    let most = min(240, max(24, Int(150_000_000 / (maxDim * maxDim * 2.4))))
    let count = min(max(1, Int(total * fps)), most)
    var frames: [CGImage] = []
    for i in 0..<count {
        if Task.isCancelled { return nil }
        let t = start + (Double(i) / Double(count)) * total
        if let cg = gen.grab(t) { frames.append(cg) }
    }
    guard !frames.isEmpty else { return nil }
    if let order {
        let shot = frames
        frames = order(shot.count).compactMap { shot.indices.contains($0) ? shot[$0] : nil }
        guard !frames.isEmpty else { return nil }
    }
    return tenzyWriteGIF(frames: frames, delay: max(1.0 / fps, total / Double(count)) / speed)
}

/// Each photo becomes one frame.
func tenzyGIFFromImageData(_ datas: [Data], delay: Double, maxDim: CGFloat) -> URL? {
    var frames: [CGImage] = []
    for d in datas {
        guard let src = CGImageSourceCreateWithData(d as CFData, nil) else { continue }
        let opts: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true, kCGImageSourceThumbnailMaxPixelSize: maxDim]
        if let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary) { frames.append(cg) }
    }
    guard !frames.isEmpty else { return nil }
    return tenzyWriteGIF(frames: frames, delay: delay)
}

func tenzyWriteGIF(frames fs: [CGImage], delay: Double) -> URL? {
    let frames = fs.count == 1 ? [fs[0], fs[0]] : fs     // a one-frame GIF is refused by WhatsApp: always a real animation
    let url = VideoEngine.tempURL("gif")
    guard let dest = CGImageDestinationCreateWithURL(url as CFURL, UTType.gif.identifier as CFString, frames.count, nil) else { return nil }
    CGImageDestinationSetProperties(dest, [kCGImagePropertyGIFDictionary as String: [kCGImagePropertyGIFLoopCount as String: 0]] as CFDictionary)
    let frameProps = [kCGImagePropertyGIFDictionary as String: [kCGImagePropertyGIFDelayTime as String: max(0.02, (delay * 100).rounded() / 100), kCGImagePropertyGIFUnclampedDelayTime as String: delay]] as CFDictionary
    for f in frames { CGImageDestinationAddImage(dest, f, frameProps) }
    return CGImageDestinationFinalize(dest) ? url : nil
}

/// Imports a picked video into a stable temp file we can read frames from.
struct MovieImport: Transferable {
    let url: URL

    /// Loads a picked video with its real download/copy progress (0…1). Any size; stops only when cancelled.
    @MainActor static func load(_ item: PhotosPickerItem, progress: @escaping (Double) -> Void) async -> MovieImport? {
        await withCheckedContinuation { (cont: CheckedContinuation<MovieImport?, Never>) in  // waits: two minutes without a change, below
            var done = false
            let p = item.loadTransferable(type: MovieImport.self) { r in
                Task { @MainActor in if !done { done = true; cont.resume(returning: try? r.get()) } }
            }
            Task { @MainActor in
                // No time limit: a big iCloud video keeps arriving with the percentage showing. Stop cancels it.
                var last = -1.0, still = 0.0
                while !done {
                    if Task.isCancelled { done = true; p.cancel(); cont.resume(returning: nil); return }
                    let f = p.fractionCompleted
                    if f != last { last = f; progress(f); still = 0 } else { still += 0.3 }
                    // Two minutes without a sign: iCloud isn't sending it.
                    if still > (Deadline.hanging.contains(.icloud) ? 1 : 120) {
                        done = true; p.cancel(); CopyToast.shared.notice(L(PhotosPickerItem.videoFailed), icon: "exclamationmark.icloud"); cont.resume(returning: nil); return
                    }
                    try? await Task.sleep(nanoseconds: 300_000_000)
                }
            }
        }
    }
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { SentTransferredFile($0.url) } importing: { received in
            let copy = VideoEngine.tempURL("mov")
            try? FileManager.default.removeItem(at: copy)
            StuckFile.remember(copy, as: received.file.lastPathComponent)
            try FileManager.default.copyItem(at: received.file, to: copy)
            return MovieImport(url: copy)
        }
    }
}

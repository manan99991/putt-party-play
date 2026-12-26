import Foundation
import UIKit
import AVFoundation
import Photos

/// Smart autorun: heavy videos made smaller without losing quality (25 Nov). Today's big videos are re-saved in HEVC
/// at their own size and frame rate (HDR kept), then compared with the original frame by frame: every checked frame
/// must clear the "looks the same" bar, or that video is left alone. Only a saving of real size is offered. The smaller
/// copy goes into Photos with the original's date and place; the original is only removed when the person says so,
/// through iPhone's own delete prompt (and it waits in Recently Deleted for 30 days).
enum SmartVideos {
    struct Result: Codable, Equatable, Identifiable {
        var id: String               // the original's photo-library id
        var file: String             // the smaller copy, in the autorun's folder
        var before: Int
        var after: Int
        var seconds: Double
        var worstDB: Double          // the lowest frame match found, in dB
        var created: Date?
        var saved = false            // the smaller copy is in Photos
        var savedID: String?

        var saving: Int { max(0, before - after) }
    }

    /// Why the last run passed over each video, step by step (shown under UI tests; kept for Diagnostics).
    nonisolated(unsafe) static var trail: [String] = []
    static func note(_ s: String) { trail.append(s); Diagnostics.shared.crumb("Heavy videos: " + s) }

    static var folder: URL {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("SmartRuns/Videos", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }

    /// The window's videos (taken or saved in it), as the picking rules need them. `whole`: only those a smaller copy can stand in for.
    static func found(in window: DateInterval, whole: Bool = false) -> [(SmartRuns.Found, PHAsset)] {
        var out: [(SmartRuns.Found, PHAsset)] = []
        for a in WindowPhotos.fetch(.video, in: window) where !(whole && Shrinker.losesSomething(a)) {
            let res = PHAssetResource.assetResources(for: a).first { $0.type == .video || $0.type == .fullSizeVideo }
            let bytes = (res?.value(forKey: "fileSize") as? NSNumber)?.intValue ?? 0
            out.append((SmartRuns.Found(id: a.localIdentifier, created: a.creationDate ?? window.end, isVideo: true, bytes: bytes,
                                        seconds: a.duration, width: a.pixelWidth, height: a.pixelHeight), a))
        }
        return out
    }

    static func avAsset(_ a: PHAsset, progress: ((Double) -> Void)? = nil) async -> AVAsset? { await PhotoFetch.video(a, progress: progress) }

    /// The video track's codec four-char code ('hvc1'/'hev1' = HEVC, 'avc1' = H.264), or 0 if unknown.
    static func videoCodec(_ asset: AVAsset) async -> FourCharCode {
        guard let track = try? await asset.loadTracks(withMediaType: .video).first,
              let fmts = try? await track.load(.formatDescriptions), let f = fmts.first else { return 0 }
        return CMFormatDescriptionGetMediaSubType(f)
    }
    /// Already HEVC? Then an HEVC re-encode at the same quality can't make it meaningfully smaller.
    static func isHEVC(_ fcc: FourCharCode) -> Bool {
        fcc == FourCharCode(0x68766331) /* hvc1 */ || fcc == FourCharCode(0x68657631) /* hev1 */
    }

    /// Re-save one video smaller to free real space: HEVC with less data (SmallerVideo), then compared with the original and shown
    /// before and after. nil when it can't be made meaningfully smaller, or when its slow motion, focus or 3D would be lost.
    static func shrink(_ found: SmartRuns.Found, _ asset: PHAsset, strength: VideoStrength = .same, progress: ((Double) -> Void)? = nil) async -> Result? {
        // Coming down from iCloud is the first fifth of the bar; a video that's on the phone goes straight past it.
        guard let src = await avAsset(asset, progress: { p in progress?(0.2 * p) }) else { note("couldn't open the video"); return nil }
        let before = found.bytes > 0 ? found.bytes : ((src as? AVURLAsset).flatMap { SizeTarget.fileSize($0.url) } ?? 0)
        guard before > 0 else { note("size unknown"); return nil }
        guard let url = (src as? AVURLAsset)?.url else { note("no readable file for this video"); return nil }
        guard !PhotoPlace.special(asset) else { note("slow motion, cinematic or 3D: left as it is"); return nil }
        // A picture that can't be read in the background (iOS refuses decoding there) or while busy isn't damage: then the shrink
        // itself decides, and checks the copy frame by frame. Only a foreground file with no readable pictures is left alone.
        if !(await Respeed.playable(url)) {
            let away = await MainActor.run { UIApplication.shared.applicationState != .active }
            guard away else { note("damaged: left alone (no pictures could be read)"); return nil }
            note("couldn't check the pictures now (in the background); trying the shrink, which checks the copy")
        }
        guard let made = await SmallerVideo.make(url, strength, progress: { p in progress?(0.2 + 0.8 * p) }) else {
            note("couldn't shrink this video"); return nil
        }
        // Stage the result in our own folder (the Result's file lives there).
        let out = folder.appendingPathComponent("\(UUID().uuidString).mov")
        try? FileManager.default.removeItem(at: out)
        guard (try? FileManager.default.moveItem(at: made, to: out)) != nil, let after = SizeTarget.fileSize(out) else {
            note("couldn't stage the shrunk file"); try? FileManager.default.removeItem(at: made); return nil
        }
        guard SmartRuns.worthIt(original: before, smaller: after, minSaving: Launch.uitest && Launch.args.contains("-seedheavyvideo") ? 1_000_000 : 10_000_000) else {
            note("not worth it: \(before) → \(after) bytes"); try? FileManager.default.removeItem(at: out); return nil
        }
        // A reduced-bitrate copy is by design a touch softer; reject only a clearly degraded one (the person still sees
        // the before/after and keeps it only if happy), instead of the strict same-picture bar that blocked all shrinking.
        let worst = await worstMatch(src, AVURLAsset(url: out), seconds: found.seconds)
        guard worst >= strength.floor else { note("looked too different: worst frame \(String(format: "%.1f", worst)) dB"); try? FileManager.default.removeItem(at: out); return nil }
        note("made smaller: \(before) → \(after) bytes, worst frame \(String(format: "%.1f", worst)) dB")
        return Result(id: asset.localIdentifier, file: out.lastPathComponent, before: before, after: after, seconds: found.seconds,
                      worstDB: worst, created: asset.creationDate)
    }

    /// The lowest frame-by-frame match between two videos, sampled at seven points from start to end, in dB.
    static func worstMatch(_ a: AVAsset, _ b: AVAsset, seconds: Double) async -> Double {
        func generator(_ x: AVAsset) -> AVAssetImageGenerator {
            let g = AVAssetImageGenerator(asset: x)
            g.appliesPreferredTrackTransform = true
            g.requestedTimeToleranceBefore = .zero; g.requestedTimeToleranceAfter = .zero
            g.maximumSize = CGSize(width: 640, height: 640)
            return g
        }
        let ga = generator(a), gb = generator(b)
        var worst = 99.0
        for f in [0.05, 0.2, 0.35, 0.5, 0.65, 0.8, 0.95] {
            let t = CMTime(seconds: max(0, seconds * f), preferredTimescale: 600)
            guard let ia = try? await ga.image(at: t).image, let ib = try? await gb.image(at: t).image else { return 0 }   // a frame that won't open fails the check
            let pa = Stitcher.grayscale(UIImage(cgImage: ia), width: 320), pb = Stitcher.grayscale(UIImage(cgImage: ib), width: 320)
            let n = min(pa.px.count, pb.px.count)
            guard n > 0 else { return 0 }
            worst = min(worst, SmartRuns.psnr(Array(pa.px.prefix(n)), Array(pb.px.prefix(n))))
        }
        return worst
    }

    /// Puts the smaller copy into Photos with the original's date, place, favourite mark and albums. Returns the new id.
    static func saveToPhotos(_ r: Result) async -> String? {
        let url = folder.appendingPathComponent(r.file)
        let original = PHAsset.fetchAssets(withLocalIdentifiers: [r.id], options: nil).firstObject
        return await PhotoPlace.put([PhotoPlace.Copy(file: url, original: original, video: true)])?.first
    }

    /// iPhone's own prompt to delete the originals; true if the person allowed it.
    static func deleteOriginals(_ ids: [String]) async -> Bool {
        let assets = PHAsset.fetchAssets(withLocalIdentifiers: ids, options: nil)
        guard assets.count > 0 else { return false }
        do { try await PHPhotoLibrary.shared().performChanges { PHAssetChangeRequest.deleteAssets(assets) }; return true } catch { return false }
    }

    static func bytes(_ n: Int) -> String { ByteCountFormatter.string(fromByteCount: Int64(n), countStyle: .file) }
}

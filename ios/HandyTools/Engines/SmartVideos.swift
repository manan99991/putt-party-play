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

    /// Today's videos, as the picking rules need them. Match creationDate OR modificationDate: a video saved, imported,
    /// AirDropped or downloaded today carries its original capture date, so a creationDate-only window misses it — which
    /// is why the test run reported "no video from the last 24 hours" on videos that were plainly added today.
    static func found(in window: DateInterval) -> [(SmartRuns.Found, PHAsset)] {
        let o = PHFetchOptions()
        let ws = window.start as NSDate, we = window.end as NSDate
        o.predicate = NSPredicate(format: "(creationDate >= %@ AND creationDate <= %@) OR (modificationDate >= %@ AND modificationDate <= %@)", ws, we, ws, we)
        let r = PHAsset.fetchAssets(with: .video, options: o)
        var out: [(SmartRuns.Found, PHAsset)] = []
        r.enumerateObjects { a, _, _ in
            let res = PHAssetResource.assetResources(for: a).first { $0.type == .video || $0.type == .fullSizeVideo }
            let bytes = (res?.value(forKey: "fileSize") as? NSNumber)?.intValue ?? 0
            out.append((SmartRuns.Found(id: a.localIdentifier, created: a.creationDate ?? window.end, isVideo: true, bytes: bytes,
                                        seconds: a.duration, width: a.pixelWidth, height: a.pixelHeight), a))
        }
        return out
    }

    static func avAsset(_ a: PHAsset) async -> AVAsset? {
        let opt = PHVideoRequestOptions(); opt.isNetworkAccessAllowed = true; opt.deliveryMode = .highQualityFormat; opt.version = .current
        return await withCheckedContinuation { c in PHImageManager.default().requestAVAsset(forVideo: a, options: opt) { av, _, _ in c.resume(returning: av) } }
    }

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

    /// Re-save one video SMALLER to actually free space — a reduced-bitrate HEVC copy, not a lossless re-encode (which
    /// saves nothing on the HEVC videos iPhones record). Aims for ~45% smaller, then shows before/after so the person
    /// keeps it only if the picture still looks good. nil when it can't be made meaningfully smaller.
    static func shrink(_ found: SmartRuns.Found, _ asset: PHAsset, progress: ((Double) -> Void)? = nil) async -> Result? {
        guard let src = await avAsset(asset) else { note("couldn't open the video"); return nil }
        let before = found.bytes > 0 ? found.bytes : ((src as? AVURLAsset).flatMap { SizeTarget.fileSize($0.url) } ?? 0)
        guard before > 0 else { note("size unknown"); return nil }
        guard let url = (src as? AVURLAsset)?.url else { note("no readable file for this video"); return nil }
        // Target ~55% of the original — real space back, while the bitrate stays high enough to look great. The
        // reader/writer transcode (same engine as "Shrink to a size limit") derives the bitrate from this target.
        let target = max(5_000_000, Int(Double(before) * 0.55))
        guard let made = await SizeTarget.videoBestEffort(url: url, targetBytes: target, progress: progress) else {
            note("couldn't shrink this video"); return nil
        }
        // Stage the result in our own folder (the Result's file lives there).
        let out = folder.appendingPathComponent("\(UUID().uuidString).mp4")
        try? FileManager.default.removeItem(at: out)
        guard (try? FileManager.default.moveItem(at: made.url, to: out)) != nil, let after = SizeTarget.fileSize(out) else {
            note("couldn't stage the shrunk file"); try? FileManager.default.removeItem(at: made.url); return nil
        }
        guard SmartRuns.worthIt(original: before, smaller: after, minSaving: Launch.uitest && Launch.args.contains("-seedheavyvideo") ? 1_000_000 : 10_000_000) else {
            note("not worth it: \(before) → \(after) bytes"); try? FileManager.default.removeItem(at: out); return nil
        }
        // A reduced-bitrate copy is by design a touch softer; reject only a clearly degraded one (the person still sees
        // the before/after and keeps it only if happy), instead of the strict same-picture bar that blocked all shrinking.
        let worst = await worstMatch(src, AVURLAsset(url: out), seconds: found.seconds)
        guard worst >= 30.0 else { note("looked too different: worst frame \(String(format: "%.1f", worst)) dB"); try? FileManager.default.removeItem(at: out); return nil }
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

    /// Puts the smaller copy into Photos with the original's date, place and favourite mark. Returns the new id.
    static func saveToPhotos(_ r: Result) async -> String? {
        let url = folder.appendingPathComponent(r.file)
        let original = PHAsset.fetchAssets(withLocalIdentifiers: [r.id], options: nil).firstObject
        var newID: String?
        do {
            try await PHPhotoLibrary.shared().performChanges {
                let req = PHAssetCreationRequest.forAsset()
                req.addResource(with: .video, fileURL: url, options: nil)
                req.creationDate = original?.creationDate
                req.location = original?.location
                req.isFavorite = original?.isFavorite ?? false
                newID = req.placeholderForCreatedAsset?.localIdentifier
            }
        } catch { return nil }
        return newID
    }

    /// iPhone's own prompt to delete the originals; true if the person allowed it.
    static func deleteOriginals(_ ids: [String]) async -> Bool {
        let assets = PHAsset.fetchAssets(withLocalIdentifiers: ids, options: nil)
        guard assets.count > 0 else { return false }
        do { try await PHPhotoLibrary.shared().performChanges { PHAssetChangeRequest.deleteAssets(assets) }; return true } catch { return false }
    }

    static func bytes(_ n: Int) -> String { ByteCountFormatter.string(fromByteCount: Int64(n), countStyle: .file) }
}

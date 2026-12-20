import Foundation
import UIKit
import Photos
import ImageIO
import UniformTypeIdentifiers

/// Shrink Photos and Shrink Videos (29 Nov, Manan): batch-shrink what's in Photos without losing quality, show every
/// result, let the person keep the new copy or the original one by one, then put the new copies in Photos (same date,
/// place and favourite) and delete the originals through iPhone's own prompt — they wait in Recently Deleted for 30 days.
///
/// "Without losing quality" is checked, not hoped: every new copy is compared with its original (videos at seven
/// frames, photos over the whole picture) and must clear `SmartRuns.samePictureDB`, or it isn't offered.
enum Shrinker {
    enum Media: String { case photos, videos }

    struct Candidate: Identifiable, Equatable {
        var id: String { asset.localIdentifier }
        let asset: PHAsset
        let bytes: Int
        var seconds: Double { asset.duration }
        static func == (a: Candidate, b: Candidate) -> Bool { a.id == b.id }
    }

    struct Made: Identifiable, Equatable {
        let id: String           // the original's photo-library id
        let file: URL            // the smaller copy
        let before: Int
        let after: Int
        let worstDB: Double
        var keepNew = true
        var saving: Int { max(0, before - after) }
    }

    /// A photo is only offered when the new copy saves real space: 20% and 300 KB.
    static func photoWorthIt(original: Int, smaller: Int) -> Bool {
        smaller > 0 && smaller < original && Double(original - smaller) >= max(300_000, Double(original) * 0.2)
    }

    /// The real size of an asset's main file (photo or video), from Photos; 0 when it can't be read.
    static func bytes(_ a: PHAsset) -> Int {
        let res = PHAssetResource.assetResources(for: a)
        let main = res.first { $0.type == .video || $0.type == .fullSizeVideo } ?? res.first { $0.type == .photo || $0.type == .fullSizePhoto }
        return (main?.value(forKey: "fileSize") as? NSNumber)?.intValue ?? 0
    }

    /// The photo's file kind (JPEG, PNG, HEIC…), from Photos.
    static func uti(_ a: PHAsset) -> String {
        PHAssetResource.assetResources(for: a).first { $0.type == .photo || $0.type == .fullSizePhoto }?.uniformTypeIdentifier ?? ""
    }

    /// Videos big enough to be worth a try (25 MB and up), and photos saved as JPEG or PNG of 1 MB and up (HEIC photos
    /// are already as small as they get) — biggest first.
    static func candidates(_ m: Media, max: Int = 200, onProgress: ((Int) -> Void)? = nil) -> [Candidate] {
        let o = PHFetchOptions()
        o.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        var out: [Candidate] = []
        var seen = 0
        func tick() { seen += 1; if seen % 40 == 0 { onProgress?(seen) } }
        switch m {
        case .videos:
            PHAsset.fetchAssets(with: .video, options: o).enumerateObjects { a, _, _ in
                tick()
                let b = bytes(a)
                if b >= 25_000_000 { out.append(Candidate(asset: a, bytes: b)) }
            }
        case .photos:
            PHAsset.fetchAssets(with: .image, options: o).enumerateObjects { a, _, _ in
                tick()
                let t = uti(a)
                guard t == UTType.jpeg.identifier || t == UTType.png.identifier || t == "public.jpeg" || t == "public.png" else { return }
                let b = bytes(a)
                if b >= 1_000_000 { out.append(Candidate(asset: a, bytes: b)) }
            }
        }
        onProgress?(seen)
        return Array(out.sorted { $0.bytes > $1.bytes }.prefix(max))
    }

    /// Videos over 1 GB in Photos, for the reminder.
    static func gigVideos() -> Int {
        var n = 0
        PHAsset.fetchAssets(with: .video, options: nil).enumerateObjects { a, _, _ in if bytes(a) >= 1_000_000_000 { n += 1 } }
        return n
    }

    // MARK: Shrinking

    static var folder: URL {
        let d = FileManager.default.temporaryDirectory.appendingPathComponent("Shrink", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }

    /// One video: Apple's HEVC at the highest quality (same size, frame rate, HDR), checked frame by frame.
    static func video(_ c: Candidate, progress: ((Double) -> Void)? = nil) async -> Made? {
        let found = SmartRuns.Found(id: c.id, created: c.asset.creationDate ?? Date(), isVideo: true, bytes: c.bytes,
                                    seconds: c.seconds, width: c.asset.pixelWidth, height: c.asset.pixelHeight)
        guard let r = await SmartVideos.shrink(found, c.asset, progress: progress) else { return nil }
        return Made(id: c.id, file: SmartVideos.folder.appendingPathComponent(r.file), before: r.before, after: r.after, worstDB: r.worstDB)
    }

    /// One photo: re-saved as HEIC at high quality with every bit of its metadata (date, place, camera), then compared
    /// with the original over the whole picture.
    static func photo(_ c: Candidate) async -> Made? {
        let opt = PHImageRequestOptions()
        opt.isNetworkAccessAllowed = true; opt.version = .current; opt.deliveryMode = .highQualityFormat
        let data: Data? = await withCheckedContinuation { k in
            PHImageManager.default().requestImageDataAndOrientation(for: c.asset, options: opt) { d, _, _, _ in k.resume(returning: d) }
        }
        guard let data, let src = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        let out = folder.appendingPathComponent("\(UUID().uuidString).heic")
        guard let dst = CGImageDestinationCreateWithURL(out as CFURL, UTType.heic.identifier as CFString, 1, nil) else { return nil }
        CGImageDestinationAddImageFromSource(dst, src, 0, [kCGImageDestinationLossyCompressionQuality: 0.85] as CFDictionary)
        guard CGImageDestinationFinalize(dst), let after = SizeTarget.fileSize(out) else { return nil }
        let before = max(c.bytes, data.count)
        guard photoWorthIt(original: before, smaller: after) else { try? FileManager.default.removeItem(at: out); return nil }
        guard let a = UIImage(data: data), let b = UIImage(contentsOfFile: out.path) else { try? FileManager.default.removeItem(at: out); return nil }
        let pa = Stitcher.grayscale(a, width: 640), pb = Stitcher.grayscale(b, width: 640)
        let n = min(pa.px.count, pb.px.count)
        let db = n > 0 ? SmartRuns.psnr(Array(pa.px.prefix(n)), Array(pb.px.prefix(n))) : 0
        guard db >= SmartRuns.samePictureDB else { try? FileManager.default.removeItem(at: out); return nil }
        return Made(id: c.id, file: out, before: before, after: after, worstDB: db)
    }

    // MARK: Keeping

    /// Puts each kept new copy into Photos with its original's date, place and favourite mark, then deletes those
    /// originals in one iPhone prompt. Returns the space freed (0 if the person said no to the delete: then the new
    /// copies are removed again, so nothing is doubled).
    @MainActor static func keep(_ made: [Made], media: Media) async -> (freed: Int, kept: Int, deleted: Bool) {
        let chosen = made.filter(\.keepNew)
        guard !chosen.isEmpty else { return (0, 0, false) }
        let originals = PHAsset.fetchAssets(withLocalIdentifiers: chosen.map(\.id), options: nil)
        var byID: [String: PHAsset] = [:]
        originals.enumerateObjects { a, _, _ in byID[a.localIdentifier] = a }
        do {
            try await PHPhotoLibrary.shared().performChanges {
                for m in chosen {
                    let o = byID[m.id]
                    let req = PHAssetCreationRequest.forAsset()
                    req.addResource(with: media == .videos ? .video : .photo, fileURL: m.file, options: nil)
                    req.creationDate = o?.creationDate
                    req.location = o?.location
                    req.isFavorite = o?.isFavorite ?? false
                }
            }
        } catch { return (0, 0, false) }
        let deleted = await SmartVideos.deleteOriginals(chosen.map(\.id))
        // Said no at iPhone's prompt: both copies stay in Photos (a second delete prompt for the new ones would be one
        // too many); the screen says so, and either can be deleted in Photos.
        if !deleted { return (0, chosen.count, false) }
        for m in made { try? FileManager.default.removeItem(at: m.file) }
        DeletedNote.show(.photos)
        return (chosen.reduce(0) { $0 + $1.saving }, chosen.count, true)
    }

    /// Mixed photos + videos (the bulk Free-up-space flow): same as `keep`, but the resource type for each new copy is
    /// read from its original asset (video vs photo), so one batch of both kinds keeps in a single iPhone delete prompt.
    @MainActor static func keepMixed(_ made: [Made]) async -> (freed: Int, kept: Int, deleted: Bool) {
        let chosen = made.filter(\.keepNew)
        guard !chosen.isEmpty else { return (0, 0, false) }
        let originals = PHAsset.fetchAssets(withLocalIdentifiers: chosen.map(\.id), options: nil)
        var byID: [String: PHAsset] = [:]
        originals.enumerateObjects { a, _, _ in byID[a.localIdentifier] = a }
        do {
            try await PHPhotoLibrary.shared().performChanges {
                for m in chosen {
                    let o = byID[m.id]
                    let req = PHAssetCreationRequest.forAsset()
                    req.addResource(with: o?.mediaType == .video ? .video : .photo, fileURL: m.file, options: nil)
                    req.creationDate = o?.creationDate
                    req.location = o?.location
                    req.isFavorite = o?.isFavorite ?? false
                }
            }
        } catch { return (0, 0, false) }
        let deleted = await SmartVideos.deleteOriginals(chosen.map(\.id))
        if !deleted { return (0, chosen.count, false) }
        for m in made { try? FileManager.default.removeItem(at: m.file) }
        DeletedNote.show(.photos)
        return (chosen.reduce(0) { $0 + $1.saving }, chosen.count, true)
    }

    static func size(_ n: Int) -> String { ByteCountFormatter.string(fromByteCount: Int64(n), countStyle: .file) }
}

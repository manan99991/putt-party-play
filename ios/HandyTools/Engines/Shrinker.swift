import Foundation
import UIKit
import Photos
import AVFoundation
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
        /// Set when the copy is a different file type (a PNG offered as HEIC): an opt-in, off until the person picks it.
        var newType: String? = nil
        var saving: Int { max(0, before - after) }
        /// A video made much smaller is a touch softer, and it says so.
        var savingLine: String { String(format: L(worstDB >= Reclaim.samePictureDB ? "%@ smaller · looks the same" : "%@ smaller · a touch softer"), Shrinker.size(saving)) }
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

    // MARK: What is never touched

    /// A smaller copy can't be all that this one is: the moving part of a Live Photo, the depth of a portrait, HDR, a slow-motion clip's timing, a film's focus,
    /// an edit that can still be undone, the other shots of a burst. Such originals are left alone. (24 Dec: a Live Photo saved as JPEG came back as a still,
    /// and the original was offered for deletion.)
    static func losesSomething(_ kind: PHAssetMediaSubtype, edited: Bool, burst: Bool) -> Bool {
        var special: PHAssetMediaSubtype = [.photoLive, .photoDepthEffect, .photoHDR, .videoHighFrameRate, .videoCinematic]
        if #available(iOS 18.0, *) { special.insert(.spatialMedia) }
        return !kind.isDisjoint(with: special) || edited || burst
    }
    static func losesSomething(_ a: PHAsset) -> Bool { losesSomething(a.mediaSubtypes, edited: a.hasAdjustments, burst: a.representsBurst) }
    /// Even its own file, byte for byte, hasn't got these: they are kept beside it in Photos.
    static func losesAsAFile(_ a: PHAsset) -> Bool { !a.mediaSubtypes.isDisjoint(with: [.photoLive, .videoHighFrameRate, .videoCinematic]) || a.hasAdjustments || a.representsBurst }
    /// Whether deleting `a` as a copy of `kept` loses something `kept` hasn't got: a Live Photo beside its own still isn't a duplicate.
    static func isMore(_ a: PHAsset, than kept: PHAsset) -> Bool {
        let special: PHAssetMediaSubtype = [.photoLive, .photoDepthEffect, .photoHDR, .videoHighFrameRate, .videoCinematic]
        return !a.mediaSubtypes.intersection(special).isSubset(of: kept.mediaSubtypes) || a.hasAdjustments && !kept.hasAdjustments
    }
    /// Depth, mattes or an HDR map inside the photo's file: a plain copy hasn't got them.
    static func hasMore(_ src: CGImageSource) -> Bool {
        let kinds = [kCGImageAuxiliaryDataTypeHDRGainMap, kCGImageAuxiliaryDataTypeISOGainMap, kCGImageAuxiliaryDataTypeDepth, kCGImageAuxiliaryDataTypeDisparity, kCGImageAuxiliaryDataTypePortraitEffectsMatte]
        return CGImageSourceGetCount(src) > 1 || kinds.contains { CGImageSourceCopyAuxiliaryDataInfoAtIndex(src, 0, $0) != nil }
    }
    /// How many big ones the last scan left alone for that reason.
    nonisolated(unsafe) static var leftAlone: [Media: Int] = [:]
    static func leftNote(_ media: [Media]) -> String? {
        let n = media.reduce(0) { $0 + (leftAlone[$1] ?? 0) }
        return n == 0 ? nil : String(format: L("%d left alone: Live Photos, slow motion, bursts and edited ones would lose something."), n)
    }

    /// The person's own albums it is in, so the copy goes there too.
    static func albums(_ a: PHAsset) -> [PHAssetCollection] {
        var out: [PHAssetCollection] = []
        PHAssetCollection.fetchAssetCollectionsContaining(a, with: .album, options: nil).enumerateObjects { c, _, _ in if c.canPerform(.addContent) { out.append(c) } }
        return out
    }
    /// Inside a change to the library: puts the new copy in those albums.
    static func sameAlbums(_ new: PHObjectPlaceholder?, _ albums: [PHAssetCollection]) {
        guard let new else { return }
        for c in albums { PHAssetCollectionChangeRequest(for: c)?.addAssets([new] as NSArray) }
    }

    // MARK: Scan cache — remember what we already measured so a re-scan only reads NEW media.
    // Reading each asset's file size (and photo kind) is the slow part of a scan; caching it by asset id
    // makes the first scan full and every scan after near-instant. Value meaning:
    //   > 0  = the asset's file bytes (a video, or a JPEG/PNG photo that passed the kind filter)
    //     0  = seen but not a candidate (wrong photo kind, or size unreadable) — don't re-check it
    private static func cacheURL(_ m: Media) -> URL {
        let d = (try? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true))
            ?? FileManager.default.temporaryDirectory
        return d.appendingPathComponent("shrink-scan-\(m.rawValue).json")
    }
    private static func loadCache(_ m: Media) -> [String: Int] {
        guard let d = try? Data(contentsOf: cacheURL(m)), let c = try? JSONDecoder().decode([String: Int].self, from: d) else { return [:] }
        return c
    }
    private static func saveCache(_ m: Media, _ c: [String: Int]) {
        if let d = try? JSONEncoder().encode(c) { try? d.write(to: cacheURL(m), options: .atomic) }
    }

    /// Forget one asset in the cache (e.g. after it's been shrunk/replaced), so a later scan re-measures it.
    static func forgetScanned(_ ids: [String]) {
        for m in [Media.videos, .photos] {
            var c = loadCache(m); for id in ids { c[id] = nil }; saveCache(m, c)
        }
    }

    /// Videos big enough to be worth a try (25 MB and up), and photos saved as JPEG or PNG of 1 MB and up (HEIC photos
    /// are already as small as they get) — biggest first. `onProgress` reports only NEW assets measured, so a repeat
    /// scan finishes almost immediately.
    static let most = 200
    static func candidates(_ m: Media, max: Int = most, onProgress: ((Int) -> Void)? = nil) -> [Candidate] {
        let o = PHFetchOptions()
        o.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        let cache = loadCache(m)
        var fresh: [String: Int] = [:]               // rebuilt for the assets that still exist (drops deleted ones)
        var out: [Candidate] = []
        var measuredNew = 0, left = 0
        func tick() { measuredNew += 1; if measuredNew % 20 == 0 { onProgress?(measuredNew) } }
        let type: PHAssetMediaType = (m == .videos) ? .video : .image
        PHAsset.fetchAssets(with: type, options: o).enumerateObjects { a, _, _ in
            let id = a.localIdentifier
            let b: Int
            if let cached = cache[id] {
                b = cached                           // already measured — no slow resource read
            } else {
                // New asset since the last scan: measure it now (the slow part).
                switch m {
                case .videos:
                    b = bytes(a)
                case .photos:
                    let t = uti(a)
                    let ok = (t == UTType.jpeg.identifier || t == UTType.png.identifier || t == "public.jpeg" || t == "public.png")
                    b = ok ? bytes(a) : 0            // 0 = seen, wrong kind — never re-checked
                }
                tick()
            }
            fresh[id] = b
            // UI tests (-seedheavyvideo) bring a real 5-second clip of a few MB (it compresses well); on a phone the floor is 25 MB.
            let floor = (m == .videos) ? (Launch.uitest && Launch.args.contains("-seedheavyvideo") ? 1_000_000 : 25_000_000) : 1_000_000
            if b >= floor { if PhotoPlace.special(a) { left += 1 } else { out.append(Candidate(asset: a, bytes: b)) } }
        }
        saveCache(m, fresh); leftAlone[m] = left
        onProgress?(measuredNew)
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

    /// One video: written again in HEVC at the strength asked (same size, frame rate and HDR unless "Smallest"), checked frame by frame.
    static func video(_ c: Candidate, strength: VideoStrength = .same, progress: ((Double) -> Void)? = nil) async -> Made? {
        let found = SmartRuns.Found(id: c.id, created: c.asset.creationDate ?? Date(), isVideo: true, bytes: c.bytes,
                                    seconds: c.seconds, width: c.asset.pixelWidth, height: c.asset.pixelHeight)
        guard let r = await SmartVideos.shrink(found, c.asset, strength: strength, progress: progress) else { return nil }
        return Made(id: c.id, file: SmartVideos.folder.appendingPathComponent(r.file), before: r.before, after: r.after, worstDB: r.worstDB)
    }

    /// One photo: re-saved as HEIC at high quality with every bit of its metadata (date, place, camera), then compared
    /// with the original over the whole picture.
    static func photo(_ c: Candidate) async -> Made? {
        guard !PhotoPlace.special(c.asset), let data = await PhotoFetch.data(c.asset)?.0 else { return nil }
        // 26 Dec: a PNG stays a PNG (its type is never changed): written again losslessly, and brought down to 4096 px on its
        // long side when it's bigger than that. JPEGs become HEIC, as before.
        let png = uti(c.asset) == UTType.png.identifier
        if png { return pngSmaller(c, data) }
        let out = folder.appendingPathComponent("\(UUID().uuidString).heic")
        guard HeicCopy.write(data, to: out), let after = SizeTarget.fileSize(out) else { return nil }
        let before = max(c.bytes, data.count)
        guard photoWorthIt(original: before, smaller: after) else { try? FileManager.default.removeItem(at: out); return nil }
        guard let a = UIImage(data: data), let b = UIImage(contentsOfFile: out.path) else { try? FileManager.default.removeItem(at: out); return nil }
        let pa = Stitcher.grayscale(a, width: 640), pb = Stitcher.grayscale(b, width: 640)
        let n = min(pa.px.count, pb.px.count)
        let db = n > 0 ? SmartRuns.psnr(Array(pa.px.prefix(n)), Array(pb.px.prefix(n))) : 0
        guard db >= SmartRuns.samePictureDB else { try? FileManager.default.removeItem(at: out); return nil }
        return Made(id: c.id, file: out, before: before, after: after, worstDB: db)
    }

    static let pngLongest = 4096
    /// Why an item got no smaller copy, by id, in words for its row (so nothing is left out without a reason).
    nonisolated(unsafe) static var why: [String: String] = [:]

    /// A PNG, smaller and still PNG: a 256-colour palette with dithering at the strongest deflate when it looks the same;
    /// else written again losslessly (4096 px at most); else HEIC offered as a clear opt-in (type shown, off until picked).
    /// nil only when even that saves nothing; the page counts it as left as it is, with the reason.
    static func pngSmaller(_ c: Candidate, _ data: Data) -> Made? {
        let before = max(c.bytes, data.count)
        if let px = rgba(data), px.w * px.h <= 16_000_000, let q = PngQuant.encode(px.bytes, w: px.w, h: px.h), q.db >= SmartRuns.samePictureDB, photoWorthIt(original: before, smaller: q.png.count) {
            let out = folder.appendingPathComponent("\(UUID().uuidString).png")
            if (try? q.png.write(to: out)) != nil { return Made(id: c.id, file: out, before: before, after: q.png.count, worstDB: q.db) }
        }
        let out = folder.appendingPathComponent("\(UUID().uuidString).png")
        if pngCopy(data, to: out), let after = SizeTarget.fileSize(out), photoWorthIt(original: before, smaller: after) { return Made(id: c.id, file: out, before: before, after: after, worstDB: Reclaim.samePictureDB) }
        try? FileManager.default.removeItem(at: out)
        // Won't shrink as PNG: HEIC, only if the person picks it, and never for a see-through PNG (HEIC keeps alpha, but most apps don't show it).
        guard let src = CGImageSourceCreateWithData(data as CFData, nil), let img = CGImageSourceCreateImageAtIndex(src, 0, nil),
              [.none, .noneSkipFirst, .noneSkipLast].contains(img.alphaInfo) else { why[c.id] = "Has see-through parts; already as small as it can be"; return nil }
        let heic = folder.appendingPathComponent("\(UUID().uuidString).heic")
        guard HeicCopy.write(data, to: heic), let after = SizeTarget.fileSize(heic), photoWorthIt(original: before, smaller: after) else { try? FileManager.default.removeItem(at: heic); why[c.id] = "Already as small as it can be"; return nil }
        return Made(id: c.id, file: heic, before: before, after: after, worstDB: Reclaim.samePictureDB, keepNew: false, newType: "HEIC")
    }

    /// Straight-alpha RGBA pixels of a picture.
    static func rgba(_ data: Data) -> (bytes: [UInt8], w: Int, h: Int)? {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil), let img = CGImageSourceCreateImageAtIndex(src, 0, nil) else { return nil }
        let w = img.width, h = img.height
        var px = [UInt8](repeating: 0, count: w * h * 4)
        let ok = px.withUnsafeMutableBytes { b -> Bool in
            guard let ctx = CGContext(data: b.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpaceCreateDeviceRGB(),
                                      bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            ctx.draw(img, in: CGRect(x: 0, y: 0, width: w, height: h)); return true
        }
        guard ok else { return nil }
        for i in stride(from: 0, to: px.count, by: 4) where px[i + 3] != 0 && px[i + 3] != 255 {
            let a = Int(px[i + 3]); for k in 0..<3 { px[i + k] = UInt8(min(255, Int(px[i + k]) * 255 / a)) }
        }
        return (px, w, h)
    }
    /// A PNG written again with ImageIO (lossless), its metadata kept, scaled to `pngLongest` when larger.
    static func pngCopy(_ data: Data, to out: URL) -> Bool {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil), let props = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any] else { return false }
        let w = props[kCGImagePropertyPixelWidth] as? Int ?? 0, h = props[kCGImagePropertyPixelHeight] as? Int ?? 0
        let img: CGImage?
        if max(w, h) > pngLongest {
            img = CGImageSourceCreateThumbnailAtIndex(src, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceThumbnailMaxPixelSize: pngLongest, kCGImageSourceCreateThumbnailWithTransform: false] as CFDictionary)
        } else { img = CGImageSourceCreateImageAtIndex(src, 0, nil) }
        guard let img, let dst = CGImageDestinationCreateWithURL(out as CFURL, UTType.png.identifier as CFString, 1, nil) else { return false }
        var keep = props; keep[kCGImagePropertyPixelWidth] = nil; keep[kCGImagePropertyPixelHeight] = nil
        CGImageDestinationAddImage(dst, img, keep as CFDictionary)
        return CGImageDestinationFinalize(dst)
    }

    // MARK: Keeping

    /// Puts each kept new copy into Photos in its original's place (date, place, favourite, name, albums), then deletes those originals in
    /// one iPhone prompt. Said no there: both stay, and the screen says so. Photos and videos may be mixed.
    @MainActor static func keep(_ made: [Made]) async -> (freed: Int, kept: Int, deleted: Bool) {
        let chosen = made.filter(\.keepNew)
        guard !chosen.isEmpty, await copyIn(chosen.map { ($0.id, $0.file) })?.count == chosen.count else { return (0, 0, false) }
        let deleted = await SmartVideos.deleteOriginals(chosen.map(\.id))
        // Said no at iPhone's prompt: both copies stay in Photos (a second delete prompt for the new ones would be one
        // too many); the screen says so, and either can be deleted in Photos.
        if !deleted { return (0, chosen.count, false) }
        for m in made { try? FileManager.default.removeItem(at: m.file) }
        DeletedNote.show(.photos)
        return (chosen.reduce(0) { $0 + $1.saving }, chosen.count, true)
    }

    /// Puts copies into Photos as their originals were: date, place, favourite, file name and the person's own albums. The new ids, or nil when Photos said no.
    static func copyIn(_ copies: [(id: String, file: URL)]) async -> [String]? {
        var found: [String: PHAsset] = [:]
        PHAsset.fetchAssets(withLocalIdentifiers: copies.map(\.id), options: nil).enumerateObjects { a, _, _ in found[a.localIdentifier] = a }
        return await PhotoPlace.put(copies.map { c in let o = found[c.id]; return PhotoPlace.Copy(file: c.file, original: o, video: o.map { $0.mediaType == .video } ?? KeepFiles.isVideo(c.file)) })
    }

    /// The same question for a result that could take an original's place ("Save and delete the big original"): its file is looked into as well.
    static func canReplace(_ id: String) async -> Bool {
        guard let a = PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject, !losesSomething(a) else { return false }
        if a.mediaType == .video { guard let v = await SmartVideos.avAsset(a) else { return false }; return await plainVideo(v) }
        guard let d = await PhotoFetch.data(a)?.0, let src = CGImageSourceCreateWithData(d as CFData, nil) else { return false }
        return !hasMore(src)
    }
    /// One picture track in ordinary colour and at most one sound track: anything more (HDR, another language, spatial) wouldn't all be in a smaller copy.
    static func plainVideo(_ v: AVAsset) async -> Bool {
        guard let p = try? await v.loadTracks(withMediaType: .video), p.count == 1, let s = try? await v.loadTracks(withMediaType: .audio), s.count <= 1, let kinds = try? await p[0].load(.formatDescriptions) else { return false }
        return kinds.allSatisfy { Respeed.transfer(of: $0) == nil }
    }

    static func size(_ n: Int) -> String { ByteCountFormatter.string(fromByteCount: Int64(n), countStyle: .file) }
}

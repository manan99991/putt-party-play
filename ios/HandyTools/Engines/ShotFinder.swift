import Foundation
import Photos
import UIKit
import Vision

/// Looks through Photos once for shots of the same thing and for blurry ones, and remembers what it read. Never downloads, never ticks,
/// never deletes: it only shows. What isn't on the phone is counted as not looked at.
enum ShotFinder {
    struct Found { var sets: [Set] = []; var blurry: [PhotoCleaner.Item] = []; var looked = 0; var unread = 0; var papers = 0 }
    struct Set: Identifiable { let items: [PhotoCleaner.Item]; let best: String; let why: String; var id: String { items.first?.id ?? "" } }
    struct Seen: Codable { var m: Double; var s: Double?; var g: Data }

    private static var file: URL { FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("shot-looks.json") }
    static func load() -> [String: Seen] { (try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode([String: Seen].self, from: $0) } ?? [:] }
    static func save(_ c: [String: Seen]) {
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let d = try? JSONEncoder().encode(c) { try? d.write(to: file, options: .atomic) }
    }

    static func look(_ cg: CGImage) -> (sharp: Double?, small: [UInt8])? {
        let k = Double(ShotLook.long) / Double(max(cg.width, cg.height)), w = max(24, Int(Double(cg.width) * k)), h = max(24, Int(Double(cg.height) * k))
        guard let g = GrayPixels.read(cg, w: w, h: h) else { return nil }
        return (ShotLook.sharpness(g, w: w, h: h), ShotLook.small(g, w: w, h: h))
    }

    /// Paper, cards, tickets, a page on a screen: kept out of both lists. Two receipts look alike from afar and are not the same thing.
    static func isPaper(_ cg: CGImage) -> Bool {
        let r = VNRecognizeTextRequest(); r.recognitionLevel = .fast; r.usesLanguageCorrection = false
        let d = VNDetectDocumentSegmentationRequest()
        try? VNImageRequestHandler(cgImage: cg).look([r])
        // Words that fill a real part of the picture: a street full of signs has many short lines and little area (25 Dec, a city
        // street was put with the papers and its second shot was never offered).
        let lines = (r.results ?? []).filter { ($0.topCandidates(1).first?.string.count ?? 0) >= 4 }
        if lines.count >= 4, ShotLook.textShare(lines.map { Double($0.boundingBox.width * $0.boundingBox.height) }) >= 0.12 { return true }
        let codes = VNDetectBarcodesRequest(); try? VNImageRequestHandler(cgImage: cg).look([codes]); if !(codes.results ?? []).isEmpty { return true }
        try? VNImageRequestHandler(cgImage: cg).look([d])
        // A page the camera sees: not the whole frame (on any photo the finder may call the entire picture a "page", 25 Dec: every photo,
        // a blurred beach too, was taken for paper), and with some words on it.
        guard let page = d.results?.first, page.confidence > 0.8 else { return false }
        return ShotLook.isPage(area: Double(page.boundingBox.width * page.boundingBox.height), lines: lines.count)
    }
    static func faces(_ cg: CGImage) -> Double {
        let r = VNDetectFaceCaptureQualityRequest(); try? VNImageRequestHandler(cgImage: cg).look([r])
        let q = (r.results ?? []).compactMap { $0.faceCaptureQuality.map(Double.init) }
        return q.isEmpty ? 0 : q.reduce(0, +) / Double(q.count)
    }

    static func run(_ assets: [PHAsset]? = nil, progress: @escaping (Double) -> Void) async -> Found {
        var all: [PHAsset] = []
        if let assets { all = assets } else {
            let o = PHFetchOptions(); o.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
            PHAsset.fetchAssets(with: .image, options: o).enumerateObjects { a, _, _ in if !a.mediaSubtypes.contains(.photoScreenshot) { all.append(a) } }
        }
        var cache = load(), out = Found(), shots: [ShotLook.Shot] = [], byID: [String: PHAsset] = [:], fresh = 0
        for (i, a) in all.enumerated() {
            if Task.isCancelled { break }
            if i % 10 == 0 { progress(0.9 * Double(i) / Double(max(1, all.count))) }
            let id = a.localIdentifier, m = (a.modificationDate ?? a.creationDate ?? .distantPast).timeIntervalSince1970
            if cache[id]?.m != m {
                guard let cg = await PhotoFetch.picture(a, size: CGSize(width: 640, height: 640), cloud: false)?.cgImage, let l = look(cg) else { out.unread += 1; continue }
                cache[id] = Seen(m: m, s: l.sharp, g: Data(l.small)); fresh += 1
                if fresh % 300 == 0 { save(cache) }
            }
            guard let c = cache[id] else { continue }
            out.looked += 1; byID[id] = a
            shots.append(ShotLook.Shot(id: id, time: (a.creationDate ?? .distantPast).timeIntervalSince1970, small: [UInt8](c.g), wide: Double(a.pixelWidth) / Double(max(1, a.pixelHeight)), sharp: c.s, favourite: a.isFavorite))
        }
        if assets == nil, !Task.isCancelled { let here = Swift.Set(all.map(\.localIdentifier)); cache = cache.filter { here.contains($0.key) } }
        save(cache)
        // Exact copies have their own place in Cleaner: all but one of each stay out of here.
        let extra = Swift.Set(PhotoCleaner.copies.flatMap { $0.dropFirst() })
        let sets = ShotLook.sets(shots, copies: extra), soft = shots.filter { ShotLook.isBlurry($0.sharp) && !$0.favourite }
        let steps = Double(max(1, sets.count + soft.count)); var done = 0.0
        func item(_ id: String) -> PhotoCleaner.Item? { byID[id].map { PhotoCleaner.Item(asset: $0, bytes: PhotoCleaner.estimatedBytes(of: $0)) } }
        func big(_ id: String) async -> CGImage? { guard let a = byID[id] else { return nil }; return await PhotoFetch.picture(a, size: CGSize(width: 1200, height: 1200), cloud: false)?.normalizedUp().cgImage }
        for s in sets {
            if Task.isCancelled { break }
            done += 1; progress(0.9 + 0.1 * done / steps)
            var kept: [ShotLook.Shot] = [], paper = false
            for var x in s { guard let cg = await big(x.id) else { continue }; if isPaper(cg) { paper = true; break }; x.faces = faces(cg); kept.append(x) }
            if paper { out.papers += s.count; continue }
            guard kept.count > 1 else { continue }
            let b = ShotLook.best(kept); out.sets.append(Set(items: kept.compactMap { item($0.id) }, best: b.id, why: b.why))
        }
        for x in soft {
            if Task.isCancelled { break }
            done += 1; progress(0.9 + 0.1 * done / steps)
            guard let cg = await big(x.id) else { continue }
            // Looked at once more in a larger size, and never a page of text: a soft photo of a receipt may be the only one there is.
            if isPaper(cg) { out.papers += 1; continue }
            if ShotLook.isBlurry(look(cg)?.sharp), let i = item(x.id) { out.blurry.append(i) }
        }
        progress(1); return out
    }
}

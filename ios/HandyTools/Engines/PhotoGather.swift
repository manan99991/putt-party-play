import AVFoundation
import Foundation
import Photos
import UniformTypeIdentifiers

/// Several photos and videos from Photos at once: as files under their own names, or in an album. Nothing is copied twice, nothing is changed.
enum PhotoGather {
    static func files(_ ids: [String]) async -> (files: [URL], missing: Int) {
        var by: [String: PHAsset] = [:], out: [URL] = [], missing = 0
        PHAsset.fetchAssets(withLocalIdentifiers: ids, options: nil).enumerateObjects { a, _, _ in by[a.localIdentifier] = a }
        for id in ids {
            guard let a = by[id] else { missing += 1; continue }
            let name = PHAssetResource.assetResources(for: a).first?.originalFilename ?? (a.mediaType == .video ? "Video.mov" : "Photo.jpg")
            if a.mediaType == .video {
                guard let v = await PhotoFetch.video(a) as? AVURLAsset else { missing += 1; continue }
                let u = ResultFile.spot((name as NSString).deletingPathExtension + "." + v.url.pathExtension)
                if (try? FileManager.default.copyItem(at: v.url, to: u)) != nil { out.append(u) } else { missing += 1 }
            } else {
                // The file Photos keeps, byte for byte (the edited one when it was edited). 24 Dec: asking for "the image" gave one with Photos' own tags written in.
                let all = PHAssetResource.assetResources(for: a)
                if let r = all.first(where: { $0.type == .fullSizePhoto }) ?? all.first(where: { $0.type == .photo }) {
                    let ext = UTType(r.uniformTypeIdentifier)?.preferredFilenameExtension ?? (r.originalFilename as NSString).pathExtension
                    let u = ResultFile.spot((name as NSString).deletingPathExtension + "." + ext); try? FileManager.default.removeItem(at: u)
                    if await copy(r, to: u) { out.append(u); continue }
                }
                guard let (d, uti) = await PhotoFetch.data(a) else { missing += 1; continue }
                let ext = uti.flatMap { UTType($0)?.preferredFilenameExtension } ?? (name as NSString).pathExtension
                let u = ResultFile.spot((name as NSString).deletingPathExtension + "." + ext)
                if (try? d.write(to: u)) != nil { out.append(u) } else { missing += 1 }
            }
        }
        return (out, missing)
    }
    /// One stored file written out as it is, from iCloud if need be. A minute at most, so a stalled download can't hold the page.
    private static func copy(_ r: PHAssetResource, to u: URL) async -> Bool {
        let o = PHAssetResourceRequestOptions(); o.isNetworkAccessAllowed = true
        nonisolated(unsafe) let res = r
        return await Deadline.run(60) {
            await withCheckedContinuation { (c: CheckedContinuation<Bool, Never>) in   // waits: 60 seconds, above
                PHAssetResourceManager.default().writeData(for: res, toFile: u, options: o) { e in c.resume(returning: e == nil) }
            }
        } ?? false
    }
    /// Into the album of this name, made if there isn't one.
    static func album(_ name: String, _ ids: [String]) async -> Bool {
        let assets = PHAsset.fetchAssets(withLocalIdentifiers: ids, options: nil); guard assets.count > 0, !name.isEmpty else { return false }
        let o = PHFetchOptions(); o.predicate = NSPredicate(format: "title = %@", name)
        let there = PHAssetCollection.fetchAssetCollections(with: .album, subtype: .albumRegular, options: o).firstObject
        do {
            try await PHPhotoLibrary.shared().performChanges {
                let r = there.flatMap { PHAssetCollectionChangeRequest(for: $0) } ?? PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle: name)
                r.addAssets(assets)
            }
            return true
        } catch { return false }
    }
}

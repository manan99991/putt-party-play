import Photos
import Vision
import UIKit

/// Tells screenshots with people in them from screenshots without (Cleaner's "No people" / "With people" tabs).
/// On-device only: a small copy of each picture is checked for faces and nothing leaves the phone. Answers are
/// remembered for the session, so coming back to the tab is instant and only new screenshots are checked.
actor PeopleScan {
    static let shared = PeopleScan()
    private var known: [String: Bool] = [:]

    func cached(_ id: String) -> Bool? { known[id] }
    func forget(_ ids: Set<String>) { for id in ids { known[id] = nil } }

    /// Checks `assets` (newest first), a few at a time, reporting every answer as it arrives.
    /// `progress(done, total)` is called on the main actor; stops early if the task is cancelled.
    func scan(_ assets: [PHAsset], answer: @escaping @MainActor (String, Bool) -> Void) async {
        let todo = assets.filter { known[$0.localIdentifier] == nil }
        for chunk in stride(from: 0, to: todo.count, by: 4).map({ Array(todo[$0..<min($0 + 4, todo.count)]) }) {
            if Task.isCancelled { return }
            let results = await withTaskGroup(of: (String, Bool).self) { group -> [(String, Bool)] in
                for a in chunk { group.addTask { (a.localIdentifier, await OffPool.run { Self.hasPeople(a) }) } }
                var out: [(String, Bool)] = []
                for await r in group { out.append(r) }
                return out
            }
            for (id, has) in results { known[id] = has; await answer(id, has) }
        }
    }

    /// A face anywhere in a 512-pixel copy of the picture. A screenshot that can't be read counts as "no people"
    /// (it stays reachable under All).
    nonisolated static func hasPeople(_ asset: PHAsset) -> Bool {
        let o = PHImageRequestOptions()
        o.isSynchronous = true; o.deliveryMode = .highQualityFormat; o.resizeMode = .fast; o.isNetworkAccessAllowed = false
        var cg: CGImage?
        PHImageManager.default().requestImage(for: asset, targetSize: CGSize(width: 512, height: 512), contentMode: .aspectFit, options: o) { img, _ in
            cg = img?.cgImage
        }
        guard let cg else { return false }
        let req = VNDetectFaceRectanglesRequest()
        try? VNImageRequestHandler(cgImage: cg, options: [:]).perform([req])
        return !(req.results ?? []).isEmpty
    }
}

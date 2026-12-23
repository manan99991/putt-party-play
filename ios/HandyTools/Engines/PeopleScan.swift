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
    func scan(_ assets: [PHAsset], unread: @escaping @MainActor (String) -> Void = { _ in }, answer: @escaping @MainActor (String, Bool) -> Void) async {
        let todo = assets.filter { known[$0.localIdentifier] == nil }
        for chunk in stride(from: 0, to: todo.count, by: 4).map({ Array(todo[$0..<min($0 + 4, todo.count)]) }) {
            if Task.isCancelled { return }
            let results = await withTaskGroup(of: (String, Bool?).self) { group -> [(String, Bool?)] in
                for a in chunk { group.addTask { (a.localIdentifier, await Self.hasPeople(SweepPhoto(a))) } }
                var out: [(String, Bool?)] = []
                for await r in group { out.append(r) }
                return out
            }
            for (id, has) in results { if let has { known[id] = has; await answer(id, has) } else { await unread(id) } }
        }
    }

    /// A face anywhere in a 512-pixel copy of the picture. nil when it couldn't be opened on this phone or checked: it's then "not
    /// checked", never "no people" (23 Dec: that ticked it, ready to delete).
    nonisolated static func hasPeople(_ p: SweepPhoto) async -> Bool? {
        guard case .image(let img) = await p.load(512, false, 4), let cg = img.cgImage else { return nil }
        return await Deadline.wait(for: .vision) { await OffPool.run { () -> Bool? in
            let req = VNDetectFaceRectanglesRequest()
            guard (try? VNImageRequestHandler(cgImage: cg, options: [:]).look([req])) != nil, let r = req.results else { return nil }
            return !r.isEmpty
        } } ?? nil
    }
}

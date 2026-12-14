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
                for a in chunk { group.addTask { (a.localIdentifier, await Self.hasPeople(a)) } }
                var out: [(String, Bool)] = []
                for await r in group { out.append(r) }
                return out
            }
            for (id, has) in results { known[id] = has; await answer(id, has) }
        }
    }

    /// A face anywhere in a 512-pixel copy of the picture. A screenshot that can't be read counts as "no people"
    /// (it stays reachable under All).
    ///
    /// 14 Dec: this used a synchronous Photos request, four at once on Swift's shared worker threads. Now the picture is
    /// asked for without blocking a thread, and a request that hasn't answered in `timeout` seconds is cancelled and
    /// counted as "no people", so the tab can never wait forever. (The CI time-outs that prompted this turned out to be
    /// the test running off the main actor, so the @MainActor answers were never delivered: CleanerMemoryTests.)
    nonisolated static func hasPeople(_ asset: PHAsset, timeout: Double = 15) async -> Bool {
        guard let cg = await smallPicture(asset, timeout: timeout) else { return false }
        return await facesOffThePool(cg)
    }

    /// Face detection blocks its thread while Vision works. Four of those at once on Swift's shared worker threads is
    /// the one thing the people scan did that the single calls in CleanerMemoryTests didn't (those ran on plain threads
    /// and took 0.8–3.3 s). So Vision runs here on its own queue, one picture at a time, and the worker thread only waits.
    /// Proven in CI run 49361480032 (3-core simulator): four detections inside Swift tasks finished 0 of 4 in 60 s; this
    /// scan answered 30 of 30 in 15 s.
    private static let visionQueue = DispatchQueue(label: "tenzy.peoplescan.vision", qos: .utility)
    nonisolated static func facesOffThePool(_ cg: CGImage) async -> Bool {
        final class Pic: @unchecked Sendable { let cg: CGImage; init(_ cg: CGImage) { self.cg = cg } }
        let pic = Pic(cg)
        return await withCheckedContinuation { (cont: CheckedContinuation<Bool, Never>) in
            visionQueue.async { cont.resume(returning: faces(in: pic.cg)) }
        }
    }

    nonisolated static func faces(in cg: CGImage) -> Bool {
        let req = VNDetectFaceRectanglesRequest()
        try? VNImageRequestHandler(cgImage: cg, options: [:]).perform([req])
        return !(req.results ?? []).isEmpty
    }

    /// One answer per request, whichever comes first: the picture, or the time-out.
    private final class Once: @unchecked Sendable {
        private let lock = NSLock()
        private var done = false
        func first() -> Bool { lock.lock(); defer { lock.unlock() }; if done { return false }; done = true; return true }
    }
    private final class Picture: @unchecked Sendable { let cg: CGImage?; init(_ cg: CGImage?) { self.cg = cg } }

    /// A 512-pixel copy of the picture, asked for without blocking a thread; nil if Photos can't give one in time.
    nonisolated static func smallPicture(_ asset: PHAsset, timeout: Double) async -> CGImage? {
        let o = PHImageRequestOptions()
        o.isSynchronous = false; o.deliveryMode = .highQualityFormat; o.resizeMode = .fast; o.isNetworkAccessAllowed = false
        let once = Once()
        let got: Picture = await withCheckedContinuation { (cont: CheckedContinuation<Picture, Never>) in
            let id = PHImageManager.default().requestImage(for: asset, targetSize: CGSize(width: 512, height: 512), contentMode: .aspectFit, options: o) { img, info in
                if (info?[PHImageResultIsDegradedKey] as? Bool) == true { return }   // a quick blurry copy; the real one follows
                if once.first() { cont.resume(returning: Picture(img?.cgImage)) }
            }
            DispatchQueue.global(qos: .utility).asyncAfter(deadline: .now() + timeout) {
                if once.first() {
                    PHImageManager.default().cancelImageRequest(id)
                    cont.resume(returning: Picture(nil))
                }
            }
        }
        return got.cg
    }
}

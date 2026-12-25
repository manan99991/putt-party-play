import Photos
import UIKit

/// One photo to look at, however it's fetched (a real one, or a made-up one in tests).
struct SweepPhoto: Sendable {
    let id: String
    let modified: Double
    let taken: Date?
    let saved: Date?
    let screenshot: Bool
    /// `cloud: false` must answer without the network.
    let fetch: @Sendable (_ side: CGFloat, _ cloud: Bool, _ wait: Double) async -> PhotoFinder.Loaded
    /// The picture, or an answer that it isn't coming, within `wait` seconds whatever happens.
    func load(_ side: CGFloat, _ cloud: Bool, _ wait: Double) async -> PhotoFinder.Loaded {
        await Deadline.run(wait + 0.5) { await fetch(side, cloud, wait) } ?? (cloud ? .failed : .cloudOnly)
    }
}
extension SweepPhoto {
    init(_ a: PHAsset) {
        nonisolated(unsafe) let asset = a
        self.init(id: a.localIdentifier, modified: a.modificationDate?.timeIntervalSince1970 ?? 0, taken: a.creationDate, saved: a.addedDate,
                  screenshot: a.mediaSubtypes.contains(.photoScreenshot)) { side, cloud, wait in await PhotoFinder.load(asset, side: side, cloud: cloud, wait: wait) }
    }
}

/// Looks through many photos the way a person would want to wait for it: the ones on the phone first, all of them in seconds;
/// each find handed over the moment it's made; the ones only in iCloud last, each for a few seconds and all of them together for
/// no more than twenty. What didn't arrive is named, not waited for.
///
/// 22 Dec, Manan's iPhone: 33 seconds on "Looking at photo 1 of 25" with an empty bar. Four photos were being waited for in iCloud,
/// up to 20 s each and 20 s more for a sharper copy, while the other 21 stood in line behind them.
enum PhotoSweep {
    struct Limits: Sendable { var atOnce = 4; var local = 4.0; var cloud = 6.0; var cloudAll = 20.0 }
    private enum Got: Sendable { case seen(String, PhotoFinder.Seen), cloud(SweepPhoto), missed(String) }

    /// `found` is called for every photo as soon as it's been looked at, and may take its time: other photos go on meanwhile.
    /// `stuck`: the photos iCloud didn't hand over. `unread`: on the phone, but the phone's reader didn't answer.
    static func look(_ photos: [SweepPhoto], cache: [String: PhotoFinder.Seen], limits: Limits = Limits(), forReceipts: Bool = false, bar: LiveBar,
                     found: @escaping @Sendable (SweepPhoto, PhotoFinder.Seen, _ cloud: Bool) async -> Void = { _, _, _ in }) async -> (cache: [String: PhotoFinder.Seen], stuck: [String], unread: [String]) {
        var cache = cache, later: [SweepPhoto] = [], stuck: [String] = [], unread: [String] = [], silent = 0, looked = 0
        let n = photos.count
        bar.say(n == 0 ? L("Looking for photos…") : "\(L("Looking at photo")) 1 \(L("of")) \(n)")
        func pass(_ list: [SweepPhoto], cloud: Bool, until: Date?) async {
            await withTaskGroup(of: Got.self) { group in
                var next = 0, going = 0
                func start() {
                    // After a photo with no answer from the phone's own reader, nothing new starts until another one answers; four running
                    // and the rest aren't put through the same wait.
                    guard next < list.count, !Task.isCancelled, silent < 4, silent == 0 || going == 0 else { return }
                    if let until, Date() >= until { return }
                    let p = list[next]; next += 1; going += 1
                    let known = cache[p.id].flatMap { $0.modified == p.modified ? $0 : nil }
                    bar.begin(p.id, limit: cloud ? limits.cloud + 3 : 5)
                    group.addTask {
                        if let known { await found(p, known, cloud); return .seen(p.id, known) }
                        let wait = cloud ? limits.cloud : limits.local
                        switch await p.load(720, cloud, wait) {
                        case .image(let img):
                            guard let s = await PhotoFinder.look(at: img, modified: p.modified, screenshot: p.screenshot, forReceipts: forReceipts, sharper: { side in
                                if case .image(let big) = await p.load(side, cloud, wait) { return big }; return nil }) else { return .missed(p.id) }
                            await found(p, s, cloud); return .seen(p.id, s)
                        case .cloudOnly, .failed: return cloud ? .missed(p.id) : .cloud(p)
                        }
                    }
                }
                for _ in 0..<max(1, limits.atOnce) { start() }
                while let g = await group.next() {
                    going -= 1
                    switch g {
                    case .seen(let id, let s): cache[id] = s; looked += 1; silent = 0; bar.end(id)
                    case .missed(let id): if cloud { stuck.append(id) } else { unread.append(id); silent += 1 }; looked += 1; bar.end(id)
                    case .cloud(let p): later.append(p); bar.pause(p.id)
                    }
                    if Task.isCancelled { group.cancelAll(); continue }
                    let at = min(n, looked + 1)
                    bar.say(cloud ? String(format: L("Asking iCloud: photo %1$d of %2$d"), min(list.count, next + 1), list.count) : "\(L("Looking at photo")) \(at) \(L("of")) \(n)")
                    for _ in going..<max(going, limits.atOnce) { start() }
                }
                if !cloud, next < list.count, !Task.isCancelled { unread += list[next...].map(\.id) }
                if cloud, next < list.count { for p in list[next...] { stuck.append(p.id); looked += 1; bar.begin(p.id, limit: 1); bar.end(p.id) } }
            }
        }
        await pass(photos, cloud: false, until: nil)
        if !later.isEmpty, !Task.isCancelled {
            let waiting = later; later = []
            bar.say(String(format: L("%d photos are only in iCloud. Asking for them…"), waiting.count))
            await pass(waiting, cloud: true, until: Date().addingTimeInterval(limits.cloudAll))
        }
        return (cache, stuck, unread)
    }
}

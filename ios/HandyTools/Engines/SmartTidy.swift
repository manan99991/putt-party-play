import Foundation
import Photos

/// Smart autorun: tidy up photos (25 Nov). Each run gathers what's taking space for no reason and shows it, grouped,
/// with what's kept and why: screenshots over a week old — but never one that's a receipt, ticket, code, card, menu,
/// document or a favourite; near-duplicate photos — the best copy kept (your favourite, else the biggest, else the
/// first); and the hidden extra frames of bursts — the one you or iPhone picked kept. Nothing is deleted until the
/// person taps Delete, and iPhone itself asks; deleted items wait in Recently Deleted for 30 days.
enum SmartTidy {
    struct Group: Codable, Equatable, Identifiable {
        var id: String               // "screenshots", "duplicates", "bursts", and "unread": never offered
        var ids: [String]            // offered for deleting
        var bytes: Int64
        var kept: Int                // how many were looked at and kept on purpose
        var selected = true
        /// Photos that couldn't be looked at (still in iCloud, or unreadable). Shown, never offered for deleting.
        var unread: [String]?
    }

    /// A screenshot worth keeping: something you'd look for again — or someone (11 Dec, Manan's iPhone: video-call
    /// screenshots of family were in the delete list; a face on a screenshot is a memory, not clutter).
    static func usefulScreenshot(_ s: PhotoFinder.Seen) -> Bool {
        s.faces > 0 || s.codes > 0 || [PhotoFinder.Kind.receipt, .card, .menu, .document, .board, .code].contains { PhotoFinder.score(s, for: $0) >= PhotoFinder.threshold }
    }

    /// Of near-duplicates, the one to keep: a favourite, else the largest (most detail), else the earliest. Pure.
    static func keeper(_ items: [(id: String, fav: Bool, bytes: Int64, created: Date)]) -> String? {
        if let f = items.first(where: \.fav) { return f.id }
        return items.max { a, b in a.bytes != b.bytes ? a.bytes < b.bytes : a.created > b.created }?.id
    }

    /// Which of these may be offered for deleting. 23 Dec: a photo that couldn't be opened, one still in iCloud, say, counted as
    /// "not useful" and was put on the list. Now only a picture that was really looked at, for faces, codes and writing, can be:
    /// `clutter`. Everything else is `useful`, or `unread` and left alone.
    static func sort(_ photos: [SweepPhoto], cache: [String: PhotoFinder.Seen], limits: PhotoSweep.Limits = .init(),
                     progress: ((Double, String) -> Void)? = nil) async -> (clutter: Set<String>, useful: Set<String>, unread: [String], cache: [String: PhotoFinder.Seen]) {
        let bar = LiveBar(total: Double(photos.count)) { f, w in progress?(f, w) }
        let r = await PhotoSweep.look(photos, cache: cache.filter { $0.value.checked == true }, limits: limits, bar: bar); bar.finish()
        var clutter = Set<String>(), useful = Set<String>(), unread: [String] = []
        for p in photos {
            guard let s = r.cache[p.id], s.modified == p.modified, s.checked == true else { unread.append(p.id); continue }
            if usefulScreenshot(s) { useful.insert(p.id) } else { clutter.insert(p.id) }
        }
        return (clutter, useful, unread, cache.merging(r.cache) { _, n in n })
    }
    /// The ones that open on this phone, without iCloud. For burst frames, which are chosen by iPhone's own marks, not by what's in them.
    static func opens(_ photos: [SweepPhoto], seconds: Double = 20) async -> Set<String> {
        let until = Date().addingTimeInterval(seconds)
        return await withTaskGroup(of: String?.self) { g in
            var next = 0, out = Set<String>()
            func start() { guard next < photos.count, !Task.isCancelled, Date() < until else { return }; let p = photos[next]; next += 1
                g.addTask { if case .image = await p.load(120, false, 2) { return p.id }; return nil } }
            for _ in 0..<6 { start() }
            while let r = await g.next() { if let r { out.insert(r) }; start() }
            return out
        }
    }

    static func gather(progress: ((Double, String) -> Void)? = nil) async -> [Group] {
        var out: [Group] = [], unread: [String] = []
        // Screenshots older than a week.
        progress?(0.02, L("Looking at your screenshots…"))
        let old = PhotoCleaner.oldScreenshots(days: 7), all = PhotoFinder.loadCache()
        let shots = await sort(old.map { SweepPhoto($0.asset) }, cache: all) { f, w in progress?(0.02 + 0.5 * f, w) }
        PhotoFinder.saveCache(shots.cache); unread += shots.unread
        let drop = old.filter { shots.clutter.contains($0.id) }
        if !drop.isEmpty { out.append(Group(id: "screenshots", ids: drop.map(\.id), bytes: drop.reduce(0) { $0 + $1.bytes }, kept: shots.useful.count)) }
        if Task.isCancelled { return out }
        // Near-duplicates among the newest photos.
        progress?(0.55, L("Looking for duplicates…"))
        let dup = await PhotoCleaner.duplicates(scanLimit: 600) { p in progress?(0.55 + 0.35 * p, L("Looking for duplicates…")) }
        var extra: [PhotoCleaner.Item] = []
        for g in dup.groups where g.allSatisfy({ $0.asset.mediaType == .image }) {
            let keep = keeper(g.map { (id: $0.id, fav: $0.asset.isFavorite, bytes: $0.bytes, created: $0.asset.creationDate ?? .distantPast) })
            let kept = g.first { $0.id == keep }?.asset
            extra += g.filter { x in x.id != keep && !x.asset.isFavorite && !(kept.map { Shrinker.isMore(x.asset, than: $0) } ?? true) }
        }
        if !extra.isEmpty { out.append(Group(id: "duplicates", ids: extra.map(\.id), bytes: extra.reduce(0) { $0 + $1.bytes }, kept: dup.groups.count)) }
        if Task.isCancelled { return out }
        // Hidden burst frames.
        progress?(0.92, L("Looking at bursts…"))
        let b = PhotoCleaner.bursts(), extras = b.flatMap(\.extras), open = await opens(extras.map { SweepPhoto($0.asset) })
        let frames = extras.filter { open.contains($0.id) }; unread += extras.map(\.id).filter { !open.contains($0) }
        if !frames.isEmpty { out.append(Group(id: "bursts", ids: frames.map(\.id), bytes: frames.reduce(0) { $0 + $1.bytes }, kept: b.count)) }
        if !unread.isEmpty { out.append(Group(id: "unread", ids: [], bytes: 0, kept: 0, selected: false, unread: unread)) }
        progress?(1, L("Done"))
        return out
    }

    static func title(_ g: Group) -> String {
        switch g.id {
        case "screenshots": return "Old screenshots"
        case "duplicates": return "Duplicate photos"
        case "unread": return "Not checked yet"
        default: return "Extra burst frames"
        }
    }
    static func why(_ g: Group) -> String {
        switch g.id {
        case "screenshots": return String(format: L("Over a week old. %d kept: people, receipts, tickets, codes, cards, menus, documents and favourites."), g.kept)
        case "unread": return L("Still in iCloud, or couldn't be opened. Tenzy leaves these alone.")
        case "duplicates": return String(format: L("Copies that look the same. The best of each kept (%d sets): your favourite, else the biggest copy."), g.kept) + " " + L("Among your newest 600 photos. Free up space looks at all of them.")
        default: return String(format: L("The hidden frames behind %d bursts. The one you or iPhone picked is kept."), g.kept)
        }
    }
}

import AVFoundation
import Foundation
import PDFKit

/// Free up space beyond Photos: big videos, PDFs and recordings, and old files, in Tenzy's own files and in folders the person adds.
/// Every copy is made and checked before it's offered; the original goes to Files' own Recently Deleted, or to Tenzy's when the
/// folder has none. An app can only look in folders it was given.
enum FileSpace {
    struct Item: Identifiable, Equatable { var id: String { url.path }; let url: URL; let kind: FileRules.Kind; let bytes: Int; let lastOpened: Date?; let folder: Int }
    struct Made: Identifiable, Equatable { var id: String { item.id }; let item: Item; let copy: URL; let after: Int; let note: String; var keep = true
        var saving: Int { max(0, item.bytes - after) } }

    // MARK: Folders

    private static let key = "filespace.folders"
    /// The folders added, as the system's bookmarks, so each is asked for once.
    static func folders(_ d: UserDefaults = .standard) -> [URL] {
        (d.array(forKey: key) as? [Data] ?? []).compactMap { b in var stale = false; return try? URL(resolvingBookmarkData: b, bookmarkDataIsStale: &stale) }
    }
    @discardableResult static func add(_ u: URL, _ d: UserDefaults = .standard) -> Bool {
        let scoped = u.startAccessingSecurityScopedResource(); defer { if scoped { u.stopAccessingSecurityScopedResource() } }
        guard let b = try? u.bookmarkData() else { return false }
        var all = d.array(forKey: key) as? [Data] ?? []
        if folders(d).contains(where: { $0.standardizedFileURL == u.standardizedFileURL }) { return true }
        all.append(b); d.set(all, forKey: key); return true
    }
    static func remove(_ u: URL, _ d: UserDefaults = .standard) {
        let keep = (d.array(forKey: key) as? [Data] ?? []).filter { b in var s = false; return (try? URL(resolvingBookmarkData: b, bookmarkDataIsStale: &s))?.standardizedFileURL != u.standardizedFileURL }
        d.set(keep, forKey: key)
    }
    /// Tenzy's own files: its Documents folder (kept results, recordings).
    static var own: URL { FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0] }

    // MARK: Finding

    /// Biggest first. `roots[0]` is Tenzy's own files; the rest are added folders. Hidden files and Tenzy's own bin are skipped.
    static func scan(_ roots: [URL], now: Date = Date()) -> [Item] {
        var out: [Item] = []
        for (n, r) in roots.enumerated() {
            let scoped = r.startAccessingSecurityScopedResource(); defer { if scoped { r.stopAccessingSecurityScopedResource() } }
            let keys: [URLResourceKey] = [.fileSizeKey, .contentAccessDateKey, .isRegularFileKey]
            guard let e = FileManager.default.enumerator(at: r, includingPropertiesForKeys: keys, options: [.skipsHiddenFiles, .skipsPackageDescendants]) else { continue }
            for case let u as URL in e {
                if u.path.contains("/AppBin/") || u.path.contains("/RecentFiles/") { continue }
                guard let v = try? u.resourceValues(forKeys: Set(keys)), v.isRegularFile == true, let b = v.fileSize,
                      let k = FileRules.kind(ext: u.pathExtension, bytes: b, lastOpened: v.contentAccessDate, now: now) else { continue }
                out.append(Item(url: u, kind: k, bytes: b, lastOpened: v.contentAccessDate, folder: n))
            }
        }
        return out.sorted { $0.bytes > $1.bytes }
    }

    // MARK: Making smaller, checked

    /// Why the last item got no copy, said on the page.
    nonisolated(unsafe) static var why = ""
    /// The same reason, kept by file, for Free up gigabytes' rows.
    nonisolated(unsafe) static var whyFor: [String: String] = [:]

    /// A checked smaller copy in a folder of its own, or nil (and `why`). Old files are never shrunk, only shown.
    static func shrink(_ it: Item, roots: [URL], progress: ((Double) -> Void)? = nil) async -> Made? {
        why = ""
        let root = roots.indices.contains(it.folder) ? roots[it.folder] : nil
        let scoped = root?.startAccessingSecurityScopedResource() ?? false; defer { if scoped { root?.stopAccessingSecurityScopedResource() } }
        // In Application Support, so a stopped Free up gigabytes run finds its finished copies again after a restart.
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("SmartRuns/Files/\(UUID().uuidString)", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let dest = dir.appendingPathComponent(it.url.deletingPathExtension().lastPathComponent)
        var made: URL?, note = ""
        switch it.kind {
        case .old: why = "Old files are only shown."; return nil
        case .video:
            guard let u = await SmallerVideo.make(it.url, .same, progress: progress) else { why = "That video couldn't be made smaller."; return nil }
            let a = AVURLAsset(url: it.url), b = AVURLAsset(url: u), secs = await VideoEngine.duration(it.url)
            guard abs(await VideoEngine.duration(u) - secs) < 0.3 else { why = "The copy came out a different length."; return nil }
            let match = await SmartVideos.worstMatch(a, b, seconds: secs)
            guard match >= VideoStrength.same.floor else { why = "The copy looked different."; return nil }
            made = dest.appendingPathExtension("mov"); try? FileManager.default.moveItem(at: u, to: made!); note = SmallerVideo.sound == "AAC" ? "Same picture · sound written again" : "Same picture"
        case .pdf:
            guard let d = try? Data(contentsOf: it.url), let pages = PDFDocument(data: d)?.pageCount,
                  let small = await SizeTarget.pdf(d, targetBytes: Int(Double(it.bytes) * 0.6)), PDFDocument(data: small)?.pageCount == pages else { why = "That PDF couldn't be made smaller without losing pages."; return nil }
            made = dest.appendingPathExtension("pdf"); try? small.write(to: made!); note = "\(pages) pages, all there"
        case .audio:
            let t = try? await AVURLAsset(url: it.url).loadTracks(withMediaType: .audio).first, f = try? await t?.load(.formatDescriptions).first
            let asbd = f.flatMap { CMAudioFormatDescriptionGetStreamBasicDescription($0)?.pointee }
            let speech = FileRules.isSpeech(channels: Int(asbd?.mChannelsPerFrame ?? 2), sampleRate: asbd?.mSampleRate ?? 44_100, name: it.url.lastPathComponent)
            switch await AudioConvert.compress(it.url, level: speech ? .smallest : .high, progress: progress) {
            case .failure(let e): why = e.message; return nil
            case .success(let r):
                let was = await VideoEngine.duration(it.url), now = await VideoEngine.duration(r.url)
                guard abs(was - now) < 0.5 else { why = "The copy came out a different length."; return nil }
                made = dest.appendingPathExtension("m4a"); try? FileManager.default.moveItem(at: r.url, to: made!); note = speech ? "Voice · same length" : "Same length"
            }
        }
        guard let m = made, let after = SizeTarget.fileSize(m) else { why = "The copy couldn't be saved."; return nil }
        guard FileRules.worthIt(it.bytes, after) else { why = "It saved too little."; whyFor[it.id] = why; try? FileManager.default.removeItem(at: dir); return nil }
        return Made(item: it, copy: m, after: after, note: note)
    }

    // MARK: Keeping

    /// Each kept copy goes next to its original, and the original to Files' Recently Deleted (or Tenzy's when the folder has none).
    /// A copy that can't be put there leaves its original alone. Returns the space freed and how many went to Tenzy's own bin.
    static func keep(_ made: [Made], roots: [URL]) -> (freed: Int, kept: Int, inTenzyBin: Int, failed: Int) {
        var freed = 0, kept = 0, bin = 0, failed = 0
        for m in made where m.keep {
            let root = roots.indices.contains(m.item.folder) ? roots[m.item.folder] : nil
            let scoped = root?.startAccessingSecurityScopedResource() ?? false; defer { if scoped { root?.stopAccessingSecurityScopedResource() } }
            let near = m.item.url.deletingLastPathComponent().appendingPathComponent(m.item.url.deletingPathExtension().lastPathComponent + " (smaller)." + m.copy.pathExtension)
            guard (try? FileManager.default.copyItem(at: m.copy, to: near)) != nil else { failed += 1; continue }
            var trashed: NSURL?
            if (try? FileManager.default.trashItem(at: m.item.url, resultingItemURL: &trashed)) != nil { freed += m.saving; kept += 1; continue }
            // No Recently Deleted here: Tenzy keeps it for 30 days.
            // (AppBin moves the file in itself.) If the original is still there afterwards, both stay: nothing is lost either way.
            let inBin = AppBin.keep(.result, title: m.item.url.lastPathComponent, item: m.item.url.lastPathComponent, files: [m.item.url]) != nil
            if inBin, !FileManager.default.fileExists(atPath: m.item.url.path) { freed += m.saving; kept += 1; bin += 1 }
            else { if !inBin { try? FileManager.default.removeItem(at: near) }; failed += 1 }
        }
        for m in made { try? FileManager.default.removeItem(at: m.copy.deletingLastPathComponent()) }
        return (freed, kept, bin, failed)
    }
}

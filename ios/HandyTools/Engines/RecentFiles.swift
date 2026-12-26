import Foundation

/// The last files opened in File Opener, kept on this phone so they open again without looking for them. Eight at most, none over 60 MB,
/// 200 MB in all; the oldest go first. A file that had a password is never kept.
enum RecentFiles {
    struct Item: Codable, Equatable, Identifiable { var id = UUID(); var name: String, bytes: Int, date: Date
        var url: URL { RecentFiles.folder.appendingPathComponent(id.uuidString, isDirectory: true).appendingPathComponent(name) } }
    static let most = 8, each = 60_000_000, all = 200_000_000
    nonisolated(unsafe) static var folder: URL = {
        let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("RecentFiles", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true); return u
    }()
    private static var list: URL { folder.appendingPathComponent("list.json") }
    static func load() -> [Item] { ((try? Data(contentsOf: list)).flatMap { try? JSONDecoder().decode([Item].self, from: $0) } ?? []).filter { FileManager.default.fileExists(atPath: $0.url.path) } }
    private static func save(_ l: [Item]) { if let d = try? JSONEncoder().encode(l) { try? d.write(to: list, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) } }

    @discardableResult static func add(_ u: URL, now: Date = Date()) -> [Item] {
        var l = load()
        guard !u.hasDirectoryPath, let n = SizeTarget.fileSize(u), n > 0, n <= each, !u.path.hasPrefix(folder.path) else {
            // Opened from this very list: it goes to the front.
            if let i = l.firstIndex(where: { $0.url.path == u.path }) { var x = l.remove(at: i); x.date = now; l.insert(x, at: 0); save(l) }
            return l
        }
        for old in l where old.name == u.lastPathComponent && old.bytes == n { drop(old); l.removeAll { $0.id == old.id } }
        let x = Item(name: u.lastPathComponent, bytes: n, date: now)
        try? FileManager.default.createDirectory(at: x.url.deletingLastPathComponent(), withIntermediateDirectories: true)
        guard (try? FileManager.default.copyItem(at: u, to: x.url)) != nil else { return l }
        l.insert(x, at: 0)
        while l.count > most || l.reduce(0, { $0 + $1.bytes }) > all { drop(l.removeLast()) }
        save(l); return l
    }
    private static func drop(_ i: Item) { try? FileManager.default.removeItem(at: i.url.deletingLastPathComponent()) }
    static func forget(_ i: Item) -> [Item] { drop(i); let l = load().filter { $0.id != i.id }; save(l); return l }
}

import Foundation

/// 26 Dec owner rule: no saved thing is ever lost on an app update.
/// On the first launch of a new app version, before anything reads its data, every saved store (small data files in
/// Application Support and Documents, the shared app-group folder, and the settings) is copied into
/// Application Support/Backups/<version>/. The copies of the last 2 earlier versions are kept. Then each store's
/// migration chain runs from the version it was written by to today's, one step at a time.
enum DataGuard {
    /// One step per store schema version: `steps[store][n]` turns version n's bytes into version n+1's.
    /// Every store is at version 1 today; a change of shape adds a step here and a test in DataUpgradeTests.
    static let current: [String: Int] = ["*": 1]
    static var steps: [String: [Int: (Data) -> Data?]] = [:]

    static let keepVersions = 2
    static let maxFile = 8_000_000
    static let kinds: Set<String> = ["json", "enc", "day", "plist", "keys", "voice"]

    static var appVersion: String {
        let i = Bundle.main.infoDictionary
        return "\(i?["CFBundleShortVersionString"] as? String ?? "0")-\(i?["CFBundleVersion"] as? String ?? "0")"
    }

    static func roots(_ fm: FileManager = .default) -> [URL] {
        var r = [fm.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0], fm.urls(for: .documentDirectory, in: .userDomainMask)[0]]
        if let g = fm.containerURL(forSecurityApplicationGroupIdentifier: AppGroup.id) { r.append(g) }
        return r
    }

    /// Call once, first thing at launch. Cheap when the version hasn't changed.
    static func onLaunch(defaults: UserDefaults = .standard, version: String = appVersion, roots: [URL]? = nil, backups: URL? = nil) {
        let fm = FileManager.default
        let last = defaults.string(forKey: "dataguard.version")
        guard last != version else { return }
        let base = backups ?? fm.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Backups", isDirectory: true)
        if last != nil { backUp(from: roots ?? Self.roots(), to: base.appendingPathComponent(last!, isDirectory: true), defaults: defaults) }
        migrate(roots: roots ?? Self.roots(), defaults: defaults)
        prune(base)
        defaults.set(version, forKey: "dataguard.version")
    }

    static func backUp(from roots: [URL], to dest: URL, defaults: UserDefaults) {
        let fm = FileManager.default
        if fm.fileExists(atPath: dest.path) { return }
        try? fm.createDirectory(at: dest, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
        for (i, root) in roots.enumerated() {
            guard let e = fm.enumerator(at: root, includingPropertiesForKeys: [.fileSizeKey, .isRegularFileKey]) else { continue }
            for case let u as URL in e {
                if u.path.contains("/Backups/") || u.path.contains("/Caches/") || u.path.contains("/tmp/") { e.skipDescendants(); continue }
                let v = try? u.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey])
                guard v?.isRegularFile == true, (v?.fileSize ?? 0) <= maxFile, kinds.contains(u.pathExtension.lowercased()) || u.lastPathComponent.hasPrefix(".key") else { continue }
                let rel = String(u.path.dropFirst(root.path.count))
                let to = dest.appendingPathComponent("\(i)\(rel)")
                try? fm.createDirectory(at: to.deletingLastPathComponent(), withIntermediateDirectories: true)
                try? fm.copyItem(at: u, to: to)
            }
        }
        for (name, store) in [("settings.plist", defaults), ("group-settings.plist", AppGroup.defaults)] {
            let prefs = store.dictionaryRepresentation().filter { !$0.key.hasPrefix("Apple") && !$0.key.hasPrefix("NS") && !$0.key.hasPrefix("AK") }
            if let d = try? PropertyListSerialization.data(fromPropertyList: prefs, format: .binary, options: 0) {
                try? d.write(to: dest.appendingPathComponent(name), options: .atomic)
            }
        }
    }

    /// Runs each store's chain. A step that fails leaves the store exactly as it was (and its backup is already made).
    static func migrate(roots: [URL], defaults: UserDefaults, current: [String: Int] = DataGuard.current) {
        for (store, chain) in steps {
            let have = defaults.integer(forKey: "dataguard.v.\(store)").nonZero ?? 1
            let want = current[store] ?? current["*"] ?? 1
            guard have < want else { continue }
            var all = true
            for root in roots {
                let u = root.appendingPathComponent(store)
                guard var d = try? Data(contentsOf: u) else { continue }
                var ok = true
                for n in have..<want { if let next = chain[n]?(d) { d = next } else { ok = false; break } }
                if ok, (try? d.write(to: u, options: .atomic)) != nil {} else { all = false }
            }
            // A store that didn't move stays at its version and is tried again next launch (its copy is kept).
            if all { defaults.set(want, forKey: "dataguard.v.\(store)") }
        }
    }

    static func prune(_ base: URL) {
        let fm = FileManager.default
        let all = ((try? fm.contentsOfDirectory(at: base, includingPropertiesForKeys: [.creationDateKey])) ?? [])
            .sorted { ((try? $0.resourceValues(forKeys: [.creationDateKey]).creationDate) ?? .distantPast) > ((try? $1.resourceValues(forKeys: [.creationDateKey]).creationDate) ?? .distantPast) }
        for old in all.dropFirst(keepVersions) { try? fm.removeItem(at: old) }
    }
}

private extension Int { var nonZero: Int? { self == 0 ? nil : self } }

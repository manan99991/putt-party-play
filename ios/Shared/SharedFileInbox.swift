import Foundation
import UserNotifications

/// Files the Share sheet hands to Tenzy (14 Dec, Manan: a video shared to Tenzy hit "open Tenzy and tap Start with what
/// you have"). Apple gives a share extension no supported way to open its app ("There's no supported way for you to
/// launch your app directly from App Extensions, except Today and Widgets" — Apple DTS), and the responder-chain openURL
/// trick is unsupported and an App Review risk. So the extension puts the files here, in the app group, and Tenzy opens
/// them on its file page the moment it comes to the front — straight away when the person taps the "ready in Tenzy" alert.
enum SharedFileInbox {
    /// The inbox folder: the app group's when there is one. A build without the group (UI tests on an unsigned simulator
    /// build) uses the app's own folder, so the same hand-off is still exercised end to end.
    private static let group = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: AppGroup.id)
    static var folder: URL? {
        if let group {
            let f = group.appendingPathComponent("FileInbox", isDirectory: true)
            if (try? FileManager.default.createDirectory(at: f, withIntermediateDirectories: true)) != nil { return f }
        }
        #if targetEnvironment(simulator)
        return FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first?
            .appendingPathComponent("FileInbox", isDirectory: true)
        #else
        return nil
        #endif
    }

    /// Copies these files into one new batch in the inbox, names kept. Returns how many made it.
    @discardableResult
    static func put(_ urls: [URL]) -> Int {
        guard let root = folder, !urls.isEmpty else { return 0 }
        let fm = FileManager.default
        // Batches are named by time so the newest is found without reading dates.
        let stamp = String(format: "%013.0f", Date().timeIntervalSince1970 * 1000)
        let batch = root.appendingPathComponent("\(stamp)-\(UUID().uuidString.prefix(6))", isDirectory: true)
        try? fm.createDirectory(at: batch, withIntermediateDirectories: true)
        var n = 0
        for (i, u) in urls.enumerated() {
            let scoped = u.startAccessingSecurityScopedResource()
            defer { if scoped { u.stopAccessingSecurityScopedResource() } }
            let name = u.lastPathComponent.isEmpty ? "File \(i + 1)" : u.lastPathComponent
            // Two shared files can have the same name; each keeps its own folder.
            let dir = batch.appendingPathComponent(String(format: "%03d", i), isDirectory: true)
            try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
            if (try? fm.copyItem(at: u, to: dir.appendingPathComponent(name))) != nil { n += 1 }
        }
        if n == 0 { try? fm.removeItem(at: batch) }
        return n
    }

    /// The "Ready in Tenzy" alert the Share sheet posts once the files are here (only when alerts are already allowed).
    /// Tapping it opens Tenzy on the file page: `open: fileviewer` is what the app's alert handler follows. One builder
    /// for the share extension and the UI test that taps a real alert, so the test checks the alert people get. The
    /// caller passes the words already translated (L in the share sheet and the app; this file is also in the widget).
    static let readyUserInfo: [String: String] = ["open": "fileviewer"]
    static func readyAlert(title: String, body: String) -> UNMutableNotificationContent {
        let c = UNMutableNotificationContent()
        c.title = title
        c.body = body
        c.userInfo = readyUserInfo
        c.sound = nil
        return c
    }

    /// "Read 4 receipts" was tapped in the Share sheet: Tenzy opens on their list, not on the choices. Good for an hour, and once.
    static func wantReceipts() { AppGroup.defaults.set(Date().timeIntervalSince1970, forKey: "share.receipts") }
    static func takeWantsReceipts(now: Date = Date()) -> Bool {
        let t = AppGroup.defaults.double(forKey: "share.receipts")
        guard t > 0 else { return false }
        AppGroup.defaults.removeObject(forKey: "share.receipts")
        return now.timeIntervalSince1970 - t < 3600
    }

    /// True when a batch is waiting.
    static var hasWaiting: Bool { !batches().isEmpty }

    /// The newest waiting batch, moved into `into` (the app's own temporary folder) so the inbox is left empty. Batches
    /// older than a day are cleared without opening. Empty when nothing is waiting.
    static func takeNewest(into: URL = FileManager.default.temporaryDirectory) -> [URL] {
        let fm = FileManager.default
        var all = batches()
        guard let newest = all.popLast() else { return [] }
        for old in all { try? fm.removeItem(at: old) }
        let dest = into.appendingPathComponent("shared-\(UUID().uuidString.prefix(6))", isDirectory: true)
        try? fm.createDirectory(at: dest, withIntermediateDirectories: true)
        var out: [URL] = []
        let slots = ((try? fm.contentsOfDirectory(at: newest, includingPropertiesForKeys: nil)) ?? []).sorted { $0.lastPathComponent < $1.lastPathComponent }
        for slot in slots {
            guard let file = (try? fm.contentsOfDirectory(at: slot, includingPropertiesForKeys: nil))?.first else { continue }
            let target = dest.appendingPathComponent(slot.lastPathComponent, isDirectory: true)
            try? fm.createDirectory(at: target, withIntermediateDirectories: true)
            let moved = target.appendingPathComponent(file.lastPathComponent)
            if (try? fm.moveItem(at: file, to: moved)) != nil || (try? fm.copyItem(at: file, to: moved)) != nil { out.append(moved) }
        }
        try? fm.removeItem(at: newest)
        return out
    }

    private static func batches() -> [URL] {
        guard let root = folder else { return [] }
        let fm = FileManager.default
        let list = ((try? fm.contentsOfDirectory(at: root, includingPropertiesForKeys: nil)) ?? []).sorted { $0.lastPathComponent < $1.lastPathComponent }
        let dayAgo = Date().addingTimeInterval(-86_400).timeIntervalSince1970 * 1000
        return list.filter { u in
            guard let ms = Double(u.lastPathComponent.split(separator: "-").first ?? "") else { return false }
            if ms < dayAgo { try? fm.removeItem(at: u); return false }
            return true
        }
    }
}

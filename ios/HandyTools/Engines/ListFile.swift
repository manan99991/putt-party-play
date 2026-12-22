import UIKit

/// The file behind a list that stays in memory as long as the app does (medicines, invoices, miles…).
/// Such a file is locked while the phone is. The app is also opened then: by "Taken" on the Lock Screen, by an overnight run.
/// The list looked empty to it, and stayed empty in memory, so the next save after unlocking wrote that over everything
/// (22 Dec). A file that's there but can't be read is now "locked": nothing is saved over it, and it's read as soon as it opens.
final class ListFile {
    let url: URL
    private let protection: Data.WritingOptions
    private(set) var locked = false
    private var token: NSObjectProtocol?

    /// `whileLocked`: for lists that must work from the Lock Screen; open from the first unlock after a restart.
    init(_ url: URL, whileLocked: Bool = false) {
        self.url = url
        protection = whileLocked ? .completeFileProtectionUntilFirstUserAuthentication : .completeFileProtection
    }
    deinit { if let token { NotificationCenter.default.removeObserver(token) } }

    /// The file's contents; nil when there is none yet, or when it's locked (`locked` says which).
    func read() -> Data? {
        guard FileManager.default.fileExists(atPath: url.path) else { locked = false; return nil }
        let d = try? Data(contentsOf: url)
        locked = d == nil
        // One saved by an earlier version opens the new way from now on.
        if d != nil, protection == .completeFileProtectionUntilFirstUserAuthentication {
            try? FileManager.default.setAttributes([.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication], ofItemAtPath: url.path)
        }
        return d
    }

    /// Called once the phone is unlocked, for a store that found its file locked.
    func whenUnlocked(_ act: @escaping @MainActor () -> Void) {
        guard token == nil else { return }
        token = NotificationCenter.default.addObserver(forName: UIApplication.protectedDataDidBecomeAvailableNotification, object: nil, queue: .main) { _ in
            Task { @MainActor in act() }
        }
    }

    /// Never over a file that hasn't been read.
    @discardableResult func write(_ data: Data?) -> Bool {
        guard !locked, let data else { return false }
        return (try? data.write(to: url, options: [.atomic, protection])) != nil
    }

    /// What was on file with what was added while it was locked: the file's own version of an item wins.
    static func joined<T: Identifiable>(_ onFile: [T], _ added: [T]) -> [T] { onFile + added.filter { a in !onFile.contains { $0.id == a.id } } }
}

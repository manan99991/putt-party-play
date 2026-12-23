import SwiftUI
import PDFKit
import UIKit

/// A PDF with a password, brought in any way: the password is asked for right there and the tool gets a copy that opens. 23 Dec: every PDF
/// tool turned one away with "remove the password with Protect first". The original is never changed, and the password isn't kept.
@MainActor enum LockedPDF {
    nonisolated static func isLocked(_ u: URL) -> Bool { u.pathExtension.lowercased() == "pdf" && PDFDocument(url: u)?.isLocked == true }

    /// The same files, each locked PDF as an unlocked copy. One the person gives no password for stays as it is: its page then says it's locked.
    static func opened(_ urls: [URL]) async -> [URL] {
        var out: [URL] = []
        for given in urls {
            let u = await OffPool.run { () -> URL in
                guard given.pathExtension.lowercased() == "pdf" else { return given }
                return FileLanding.stage(given) ?? given        // read under the picker's permission first
            }
            guard await OffPool.run({ isLocked(u) }) else { out.append(u); continue }
            out.append(await ask(u) ?? u)
        }
        return out
    }

    private static func ask(_ u: URL) async -> URL? {
        var wrong = false
        while let typed = await question(u.lastPathComponent, wrong: wrong) {
            if let copy = await OffPool.run({ unlocked(u, typed) }) { return copy }
            wrong = true
        }
        return nil
    }
    nonisolated static func unlocked(_ u: URL, _ password: String) -> URL? {
        guard let d = try? Data(contentsOf: u), let free = PDFSecure.unlock(d, password: password) else { return nil }
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("unlocked-\(UUID().uuidString.prefix(8))", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let copy = dir.appendingPathComponent(u.lastPathComponent)
        return (try? free.write(to: copy, options: .completeFileProtection)) != nil ? copy : nil
    }

    /// The typed password, or nil when they'd rather not.
    private static func question(_ name: String, wrong: Bool) async -> String? {
        guard let (top, _) = await SharePresenter.settled() else { return nil }
        return await withCheckedContinuation { done in      // waits: a person
            let a = UIAlertController(title: L(wrong ? "That password didn't open it" : "This PDF is locked"),
                                      message: String(format: L("Type the password for “%@”. It's used once and not kept."), name), preferredStyle: .alert)
            a.addTextField { f in f.isSecureTextEntry = true; f.textContentType = .oneTimeCode; f.accessibilityIdentifier = "pdf-password"; f.placeholder = L("Password") }
            a.addAction(UIAlertAction(title: L("Not now"), style: .cancel) { _ in done.resume(returning: nil) })
            let open = UIAlertAction(title: L("Open"), style: .default) { [weak a] _ in done.resume(returning: a?.textFields?.first?.text ?? "") }
            a.addAction(open); a.preferredAction = open
            print("DIAG| locked PDF: asking, wrong \(wrong), over \(type(of: top))")
            top.present(a, animated: true)
        }
    }
}

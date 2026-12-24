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
            out.append(await askOnce(u, for: given.standardizedFileURL.path) ?? u)
        }
        return out
    }

    /// One question at a time, and one for one file: the same file handed over twice at once (two doors opening together) shares the answer.
    private static var asking: [String: Task<URL?, Never>] = [:]
    private static var last: Task<URL?, Never>?
    private static func askOnce(_ u: URL, for path: String) async -> URL? {
        if let same = asking[path] { return await same.value }
        let before = last
        let t = Task { @MainActor () -> URL? in _ = await before?.value; return await ask(u) }
        asking[path] = t; last = t
        let got = await t.value; asking[path] = nil; return got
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

    /// The typed password, or nil when they'd rather not. A screen that is just opening or closing can swallow an alert without a word (the second
    /// question, after a wrong password, never came up): it's checked that the question is really there, and asked again if it isn't.
    private static func question(_ name: String, wrong: Bool) async -> String? {
        var attempt = 0, waited = 0
        while attempt < 8 {
            // Not in front yet, no window, or one of iPhone's own questions ("Would Like to Send You Notifications") on top: waited for, and it
            // doesn't count as asked. 24 Dec: behind such a box the question was tried eight times, unseen, and then given up on.
            guard UIApplication.shared.applicationState == .active, let (top, _) = await SharePresenter.settled() else {
                waited += 1; if waited > 1500 { break }      // ten minutes
                try? await Task.sleep(for: .milliseconds(400)); continue
            }
            attempt += 1
            let a = UIAlertController(title: L(wrong ? "That password didn't open it" : "This PDF is locked"),
                                      message: String(format: L("Type the password for “%@”. It's used once and not kept."), name), preferredStyle: .alert)
            let answer = Answer(); crumb("asking, wrong \(wrong), try \(attempt), over \(type(of: top))")
            a.addTextField { f in f.isSecureTextEntry = true; f.textContentType = .oneTimeCode; f.accessibilityIdentifier = "pdf-password"; f.placeholder = L("Password") }
            a.addAction(UIAlertAction(title: L("Not now"), style: .cancel) { _ in answer.given = .some(nil) })
            let open = UIAlertAction(title: L("Open"), style: .default) { [weak a] _ in answer.given = .some(a?.textFields?.first?.text ?? "") }
            a.addAction(open); a.preferredAction = open
            top.present(a, animated: true)
            try? await Task.sleep(for: .milliseconds(700))
            guard answer.given != nil || a.viewIfLoaded?.window != nil else { print("DIAG| locked PDF: the question didn't come up, try \(attempt), over \(type(of: top))"); continue }
            while answer.given == nil, a.viewIfLoaded?.window != nil || a.isBeingPresented { try? await Task.sleep(for: .milliseconds(120)) }      // waits: a person
            if answer.given == nil { try? await Task.sleep(for: .milliseconds(300)) }      // the button's own answer comes just after the alert has gone
            crumb("answered \(answer.given != nil)")
            if let g = answer.given { return g }
            // Taken away by something else (another file opened over it): asked again.
        }
        return nil
    }
    private static func crumb(_ s: String) { print("DIAG| locked PDF: \(s)") }
    private final class Answer { var given: String?? = nil }
}

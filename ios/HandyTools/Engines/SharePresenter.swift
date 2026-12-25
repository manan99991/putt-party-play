import SwiftUI
import UIKit
import LinkPresentation
import AVFoundation
import ImageIO

/// Opens the phone's Share sheet over whatever is on screen, straight from UIKit.
///
/// 27 Nov: a SwiftUI ShareLink inside a tool's sheet took the sheet's Done button with it when the Share sheet closed
/// (and on Manan's phone blanked the whole page). Presenting the Share sheet ourselves from the top-most screen leaves
/// the tool's page, its toolbar and its Done button exactly as they were.
///
/// 22 Dec (Manan: "Send doesn't respond… and I couldn't tap WhatsApp although it was there"): the button gave no sign it had
/// been pressed, so it was tapped again, and every tap opened one more Share sheet on top of the last one; and a tap while a page
/// was still closing was lost. Now one tap is one sheet: while one is being prepared or is open, further taps do nothing, and a
/// tap during a closing animation waits for it to end.
@MainActor enum SharePresenter {
    private static var preparing = false
    private static weak var sheet: UIActivityViewController?
    /// What the sheet on screen was given.
    private(set) static var handed: [Any] = []
    static var isOpen: Bool { preparing || (sheet.map { $0.presentingViewController != nil && !$0.isBeingDismissed } ?? false) }

    static func present(_ items: [Any], from anchor: CGRect? = nil) {
        send(items.compactMap { ($0 as? Shareable)?.shareThing ?? ($0 as? UIImage).map { PictureFile(image: $0).shareThing } }, from: anchor)
    }

    /// `busy` is told when the wait starts to show (after a tenth of a second) and when it's over.
    static func send(_ things: [ShareThing], from anchor: CGRect? = nil, busy: @escaping @MainActor (Bool) -> Void = { _ in }) {
        guard !things.isEmpty, !isOpen else { return }
        preparing = true
        Task { @MainActor in
            let slow = Task { @MainActor in try? await Task.sleep(for: .milliseconds(100)); if !Task.isCancelled { busy(true) } }
            // 4 Dec: every file goes out as Tenzy's own steady copy (see `ShareCopies`), so the app it went to can take as long
            // as it needs to send it. 23 Dec: made and copied off the main thread.
            let ready = await Task.detached(priority: .userInitiated) { () -> [Ready] in
                let files = things.contains { if case .file = $0 { return true }; return false }
                if files { ShareCopies.tidy() }
                return things.compactMap { t in
                    switch t {
                    case .words(let w): return w.isEmpty ? nil : .words(w)
                    case .link(let u): return .link(u)
                    case .file(let make): return make().flatMap { FileManager.default.fileExists(atPath: $0.path) ? .file(ShareCopies.keep($0)) : nil }
                    }
                }
            }.value
            slow.cancel(); busy(false)
            defer { preparing = false }
            guard ready.count == things.count else {
                CopyToast.shared.notice(L("That couldn't be made ready to send. Free some space on your phone and try again."), icon: "exclamationmark.triangle"); return
            }
            // Text or a web link is handed over with its preview already filled in. Left to itself the Share sheet goes online
            // to build a preview for any link before it appears, and on a slow network that held the screen for seconds.
            let items = ready.map { r -> Any in
                switch r {
                case .words(let w): return SharedWords(w, link: nil)
                case .link(let u): return SharedWords(u.absoluteString, link: u)
                case .file(let u): return SharedFile(u)
                }
            }
            await show(items, from: anchor)
        }
    }
    private enum Ready: Sendable { case words(String), link(URL), file(URL) }

    private static func show(_ items: [Any], from anchor: CGRect?) async {
        for attempt in 0..<4 {
            guard let (top, window) = await settled() else { return }
            if top is UIActivityViewController { return }
            let vc = UIActivityViewController(activityItems: items, applicationActivities: nil)
            if let pop = vc.popoverPresentationController {   // iPad: point at the button that was tapped
                pop.sourceView = window
                pop.sourceRect = anchor ?? CGRect(x: window.bounds.midX, y: window.bounds.midY, width: 1, height: 1)
                pop.permittedArrowDirections = anchor == nil ? [] : .any
            }
            vc.completionWithItemsHandler = { kind, done, _, error in
                if done { SavedMark.now() }
                Diagnostics.shared.crumb("share sheet: \(kind?.rawValue ?? "closed") done=\(done)\(error.map { " error \($0.localizedDescription)" } ?? "")")
            }
            // A second tap of an impatient thumb lands on the dimmed page beside the sheet, where a tap means "close": it opened and
            // went again in a blink. For its first second a tap there does nothing; after that it closes as it always does.
            vc.isModalInPresentation = true
            Task { @MainActor [weak vc] in try? await Task.sleep(for: .seconds(1)); vc?.isModalInPresentation = false }
            sheet = vc; handed = items
            top.present(vc, animated: true)
            // UIKit drops a presentation in silence when the screen under it is on its way out: try again on what's there now.
            // 25 Dec: on a busy phone 60 ms was too short to see it arrive, and a second sheet was put on top of the first
            // (the full check's "another one was under it"). Up to a second is waited for it before it counts as dropped.
            for _ in 0..<20 {
                try? await Task.sleep(for: .milliseconds(50))
                if vc.presentingViewController != nil || vc.isBeingPresented { return }
            }
            Diagnostics.shared.crumb("share sheet: not shown, attempt \(attempt + 1)")
            try? await Task.sleep(for: .milliseconds(250))
        }
    }

    /// The screen on top once nothing is opening or closing (a second and a half at most).
    static func settled() async -> (UIViewController, UIWindow)? {
        for step in 0..<31 {
            let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            guard let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first else { return nil }
            // The app's own window: never one floating above it.
            let windows = scene.windows.filter { !$0.isHidden && $0.windowLevel == .normal && $0.rootViewController != nil }
            guard let window = windows.first(where: \.isKeyWindow) ?? windows.last, var top = window.rootViewController else { return nil }
            var moving = false
            while let next = top.presentedViewController { if next.isBeingDismissed || next.isBeingPresented { moving = true; if next.isBeingDismissed { break } }; top = next }
            if !moving || step == 30 { return (top, window) }
            try? await Task.sleep(for: .milliseconds(50))
        }
        return nil
    }
}

/// Words or a link for the Share sheet, with the preview supplied so the sheet never fetches one from the web first.
final class SharedWords: NSObject, UIActivityItemSource {
    private let text: String
    private let link: URL?
    init(_ text: String, link: URL?) { self.text = text; self.link = link }
    func activityViewControllerPlaceholderItem(_ c: UIActivityViewController) -> Any { link ?? text }
    func activityViewController(_ c: UIActivityViewController, itemForActivityType t: UIActivity.ActivityType?) -> Any? { link ?? text }
    func activityViewControllerLinkMetadata(_ c: UIActivityViewController) -> LPLinkMetadata? {
        let m = LPLinkMetadata()
        let first = text.split(whereSeparator: \.isNewline).first.map(String.init) ?? text
        m.title = String(first.prefix(120))
        if let link { m.originalURL = link; m.url = link }
        return m
    }
}

/// A file for the Share sheet with its title and picture handed over up front.
/// 13 Dec: given a bare file the Share sheet reads it and draws a preview before it appears — on a long video or a big
/// PDF that held the screen still while the sheet opened (caught freezing on a result page in the 1.2.69 redesign run).
/// The preview picture is now made off the main thread and passed in as a promise; the file itself goes out unchanged.
final class SharedFile: NSObject, UIActivityItemSource {
    private let url: URL
    init(_ url: URL) { self.url = url }
    func activityViewControllerPlaceholderItem(_ c: UIActivityViewController) -> Any { url }
    func activityViewController(_ c: UIActivityViewController, itemForActivityType t: UIActivity.ActivityType?) -> Any? { url }
    func activityViewController(_ c: UIActivityViewController, dataTypeIdentifierForActivityType t: UIActivity.ActivityType?) -> String {
        (try? url.resourceValues(forKeys: [.contentTypeKey]).contentType?.identifier) ?? "public.data"
    }
    func activityViewControllerLinkMetadata(_ c: UIActivityViewController) -> LPLinkMetadata? {
        let m = LPLinkMetadata()
        m.title = url.lastPathComponent
        m.originalURL = url
        let file = url
        // The picture loads when the sheet asks for it, on a background queue — never while the sheet is opening.
        let provider = NSItemProvider()
        provider.registerObject(ofClass: UIImage.self, visibility: .all) { done in
            DispatchQueue.global(qos: .userInitiated).async {
                done(SharedFile.thumbnail(file), nil)
            }
            return nil
        }
        m.iconProvider = provider
        return m
    }
    private static func thumbnail(_ url: URL) -> UIImage? {
        let ext = url.pathExtension.lowercased()
        if ["mov", "mp4", "m4v"].contains(ext) {
            let g = AVAssetImageGenerator(asset: AVURLAsset(url: url)); g.appliesPreferredTrackTransform = true
            g.maximumSize = CGSize(width: 240, height: 240)
            return (try? g.copyCGImage(at: .zero, actualTime: nil)).map { UIImage(cgImage: $0) }
        }
        if ["jpg", "jpeg", "png", "heic", "webp", "gif"].contains(ext),
           let src = CGImageSourceCreateWithURL(url as CFURL, nil),
           let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true,
                                                               kCGImageSourceThumbnailMaxPixelSize: 240] as CFDictionary) {
            return UIImage(cgImage: cg)
        }
        return nil
    }
}

/// Steady copies of shared files. 1 Dec: a video shared to WhatsApp sat with one grey tick because WhatsApp uploads after
/// the Share sheet closes, reading the file as it goes, and a tool could replace or tidy away its result file in the
/// meantime. Shared files are cloned (instant on the phone's disk, no extra space until one changes) into a folder only
/// this code touches, kept two days, then tidied.
enum ShareCopies {
    private static var root: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Outbox", isDirectory: true)
    }

    /// A copy of `url` that stays put; falls back to `url` itself if a copy can't be made.
    static func keep(_ url: URL) -> URL {
        let fm = FileManager.default
        guard !url.path.hasPrefix(root.path), fm.fileExists(atPath: url.path) else { return url }
        let dir = root.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let dest = dir.appendingPathComponent(url.lastPathComponent)
        do {
            try fm.createDirectory(at: dir, withIntermediateDirectories: true)
            var r = URLResourceValues(); r.isExcludedFromBackup = true
            var d = dir; try? d.setResourceValues(r)
            try fm.copyItem(at: url, to: dest)
            return dest
        } catch { return url }
    }

    /// Drop copies older than two days.
    static func tidy(now: Date = Date()) {
        let fm = FileManager.default
        guard let dirs = try? fm.contentsOfDirectory(at: root, includingPropertiesForKeys: [.creationDateKey]) else { return }
        for d in dirs {
            let made = (try? d.resourceValues(forKeys: [.creationDateKey]).creationDate) ?? .distantPast
            if now.timeIntervalSince(made) > 2 * 86_400 { try? fm.removeItem(at: d) }
        }
    }
}

/// `whatsapp://send?text=` link that opens WhatsApp with the words typed in, ready to send.
enum ShareCheck {
    static func whatsAppTextURL(_ text: String) -> URL? {
        var allowed = CharacterSet.urlQueryAllowed; allowed.remove(charactersIn: "&=+#?")
        guard let q = text.addingPercentEncoding(withAllowedCharacters: allowed), !text.isEmpty else { return nil }
        return URL(string: "whatsapp://send?text=" + q)
    }
}

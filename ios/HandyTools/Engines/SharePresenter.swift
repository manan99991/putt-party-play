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
@MainActor enum SharePresenter {
    static func present(_ items: [Any], from anchor: CGRect? = nil) {
        guard !items.isEmpty,
              let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
                .first(where: { $0.activationState == .foregroundActive }) ?? UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first,
              let window = scene.keyWindow ?? scene.windows.first,
              var top = window.rootViewController else { return }
        while let next = top.presentedViewController, !next.isBeingDismissed { top = next }
        // 4 Dec: every file goes out as Tenzy's own steady copy (see `ShareCopies`), so the app it went to can take as long as
        // it needs to send it. No "did it arrive?" question afterwards — the file simply stays put until it has gone.
        // 12 Dec: text or a web link is handed over with its preview already filled in. Left to itself the Share sheet
        // goes online to build a preview for any link it finds (a wa.me link, a page address) before it appears, and on a
        // slow network that held the screen still for seconds (caught by the result-page check on 1.2.69).
        let items = items.map { item -> Any in
            if let u = item as? URL { return u.isFileURL ? SharedFile(ShareCopies.keep(u)) : SharedWords(u.absoluteString, link: u) }
            if let t = item as? String { return SharedWords(t, link: nil) }
            return item
        }
        let vc = UIActivityViewController(activityItems: items, applicationActivities: nil)
        if let pop = vc.popoverPresentationController {   // iPad: point at the button that was tapped
            pop.sourceView = window
            pop.sourceRect = anchor ?? CGRect(x: window.bounds.midX, y: window.bounds.midY, width: 1, height: 1)
            pop.permittedArrowDirections = anchor == nil ? [] : .any
        }
        top.present(vc, animated: true)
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
        tidy()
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

/// A Share button for files that already exist — drop-in for `ShareLink(item: url) { label }`.
struct ShareFilesButton<Label: View>: View {
    let urls: [URL]
    @ViewBuilder var label: () -> Label
    @State private var frame: CGRect = .zero

    init(_ urls: [URL], @ViewBuilder label: @escaping () -> Label) { self.urls = urls; self.label = label }
    init(_ url: URL, @ViewBuilder label: @escaping () -> Label) { self.init([url], label: label) }

    var body: some View {
        Button { SharePresenter.present(urls, from: frame == .zero ? nil : frame) } label: { label() }
            .disabled(urls.isEmpty)
            .background(GeometryReader { g in Color.clear.onAppear { frame = g.frame(in: .global) }
                .onChange(of: g.frame(in: .global)) { _, f in frame = f } })
    }
}

import SwiftUI
import UIKit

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
        let items = items.map { item -> Any in (item as? URL).flatMap { $0.isFileURL ? ShareCopies.keep($0) : nil } ?? item }
        let vc = UIActivityViewController(activityItems: items, applicationActivities: nil)
        if let pop = vc.popoverPresentationController {   // iPad: point at the button that was tapped
            pop.sourceView = window
            pop.sourceRect = anchor ?? CGRect(x: window.bounds.midX, y: window.bounds.midY, width: 1, height: 1)
            pop.permittedArrowDirections = anchor == nil ? [] : .any
        }
        top.present(vc, animated: true)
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

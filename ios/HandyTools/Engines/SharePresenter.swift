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
        let vc = UIActivityViewController(activityItems: items, applicationActivities: nil)
        if let pop = vc.popoverPresentationController {   // iPad: point at the button that was tapped
            pop.sourceView = window
            pop.sourceRect = anchor ?? CGRect(x: window.bounds.midX, y: window.bounds.midY, width: 1, height: 1)
            pop.permittedArrowDirections = anchor == nil ? [] : .any
        }
        // Which app took it? The Share sheet can say "handed over", never "delivered" — no app can see inside WhatsApp —
        // so when it was WhatsApp, Tenzy asks afterwards and, if it didn't arrive, sends it again the other way.
        vc.completionWithItemsHandler = { type, completed, _, _ in
            guard completed, let t = type?.rawValue.lowercased(), t.contains("whatsapp") else { return }
            Task { @MainActor in ShareCheck.handedToWhatsApp(items) }
        }
        top.present(vc, animated: true)
    }
}

/// After a share to WhatsApp: a check that it really arrived, with the retry that works (1 Dec: shared items sat in WhatsApp
/// with one grey tick and never landed; iOS tells an app only that the Share sheet finished, not that WhatsApp delivered).
@MainActor enum ShareCheck {
    private static var pending: [Any]?
    private static var timer: Timer?
    private static var observer: NSObjectProtocol?

    /// `wa.me`-style link that opens WhatsApp with the words typed in, ready to send (the app itself sends it, in front).
    static func whatsAppTextURL(_ text: String) -> URL? {
        var allowed = CharacterSet.urlQueryAllowed; allowed.remove(charactersIn: "&=+#?")
        guard let q = text.addingPercentEncoding(withAllowedCharacters: allowed), !text.isEmpty else { return nil }
        return URL(string: "whatsapp://send?text=" + q)
    }

    static func handedToWhatsApp(_ items: [Any]) {
        pending = items
        timer?.invalidate()
        if let o = observer { NotificationCenter.default.removeObserver(o) }
        // Ask when they come back from WhatsApp, or after a minute if they stayed here.
        observer = NotificationCenter.default.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main) { _ in
            Task { @MainActor in ask() }
        }
        timer = Timer.scheduledTimer(withTimeInterval: 60, repeats: false) { _ in Task { @MainActor in ask() } }
    }

    private static func ask() {
        guard let items = pending else { return }
        pending = nil; timer?.invalidate()
        if let o = observer { NotificationCenter.default.removeObserver(o); observer = nil }
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first(where: { $0.activationState == .foregroundActive }),
              var top = (scene.keyWindow ?? scene.windows.first)?.rootViewController else { return }
        while let next = top.presentedViewController, !next.isBeingDismissed { top = next }
        let a = UIAlertController(title: L("Did it reach WhatsApp?"),
                                  message: L("WhatsApp shows one grey tick while it hasn't gone through yet. If it didn't arrive, Tenzy can send it again."),
                                  preferredStyle: .alert)
        a.addAction(UIAlertAction(title: L("It arrived"), style: .cancel))
        a.addAction(UIAlertAction(title: L("Send it again"), style: .default) { _ in resend(items) })
        top.present(a, animated: true)
    }

    /// Words go in through WhatsApp's own link (WhatsApp sends them itself, in front); pictures and files go back through the
    /// Share sheet, and the words are also on the clipboard so a paste always works.
    private static func resend(_ items: [Any]) {
        let text = items.compactMap { $0 as? String }.joined(separator: "\n\n")   // (files and images go back through the sheet)
        let rest = items.filter { !($0 is String) }
        if !text.isEmpty { UIPasteboard.general.string = text }
        if rest.isEmpty, let url = whatsAppTextURL(text) {
            UIApplication.shared.open(url) { ok in if !ok { SharePresenter.present(items) } }
        } else {
            SharePresenter.present(items)
        }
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

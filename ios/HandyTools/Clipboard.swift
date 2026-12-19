import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Reading what the person copied, the same way at every Paste button.
enum Clipboard {
    /// What was copied, as text. A link copied from Safari, Photos or a share sheet often arrives as a URL with
    /// no plain-text copy, so `UIPasteboard.string` alone came back empty while the app said "Link copied".
    static var text: String? {
        let pb = UIPasteboard.general
        let s = pb.string ?? pb.url?.absoluteString ?? pb.urls?.first?.absoluteString
        guard let s, !s.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        return s
    }

    /// What was copied, as an image (a screenshot). The pasteboard's own copy, for when the paste control hands
    /// over no image provider (some share sheets put the picture only on `UIPasteboard`).
    static var image: UIImage? { UIPasteboard.general.image }
}

extension Clipboard {
    /// Text (or a link) from what the system paste control handed over. Falls back to the pasteboard's own string/url
    /// when the copied item is rich text or an odd UTType the providers don't expose as a String.
    static func load(_ providers: [NSItemProvider], _ done: @escaping (String) -> Void) {
        func give(_ s: String?) {
            guard let s, !s.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
            DispatchQueue.main.async { done(s) }
        }
        if let p = providers.first(where: { $0.canLoadObject(ofClass: String.self) }) {
            _ = p.loadObject(ofClass: String.self) { o, _ in give(o as? String) }
        } else if let p = providers.first(where: { $0.canLoadObject(ofClass: URL.self) }) {
            _ = p.loadObject(ofClass: URL.self) { o, _ in give((o as? URL)?.absoluteString) }
        } else {
            give(Clipboard.text)   // rich text / an odd UTType: read the pasteboard's own string or url instead
        }
    }

    /// Does the paste carry an image (a screenshot) rather than text?
    static func hasImage(_ providers: [NSItemProvider]) -> Bool {
        providers.contains { $0.canLoadObject(ofClass: UIImage.self) }
    }

    /// The image from what the system paste control handed over, or the pasteboard's own copy.
    static func loadImage(_ providers: [NSItemProvider], _ done: @escaping (UIImage) -> Void) {
        func give(_ img: UIImage?) { guard let img else { return }; DispatchQueue.main.async { done(img) } }
        if let p = providers.first(where: { $0.canLoadObject(ofClass: UIImage.self) }) {
            _ = p.loadObject(ofClass: UIImage.self) { o, _ in if let img = o as? UIImage { give(img) } else { give(Clipboard.image) } }
        } else {
            give(Clipboard.image)
        }
    }
}

/// Paste, the iOS way: the system's own control reads what was copied with no "Allow Paste?" question, and it
/// can't be refused. Every Paste in the app is this button, so pasting never asks for permission anywhere.
///
/// It takes text OR a screenshot. A pasted image is read (OCR) to text so a tool that only wants words still works
/// when someone copies a screenshot of a message — the owner expects paste to behave the same everywhere. A tool
/// that wants the picture itself (Scam Check reads it with its own busy/error handling) passes `onImage`.
struct PasteTextButton: View {
    var wide = false
    /// Given when the tool wants the pasted image itself (its own OCR/handling). When nil, a pasted image is OCR'd
    /// to text here and handed to `onText`, so every text tool accepts a pasted screenshot with no extra wiring.
    /// Declared before `onText` so the common trailing-closure call `PasteTextButton { … }` still binds to `onText`.
    var onImage: ((UIImage) -> Void)? = nil
    let onText: (String) -> Void

    var body: some View {
        PasteButton(supportedContentTypes: [.image, .png, .jpeg, .plainText, .utf8PlainText, .url]) { providers in
            if Clipboard.hasImage(providers) {
                Clipboard.loadImage(providers) { img in
                    if let onImage { onImage(img) } else { ocrToText(img) }
                }
            } else {
                Clipboard.load(providers, onText)
            }
        }
        .labelStyle(.titleAndIcon)
        .buttonBorderShape(.capsule)
        .tint(HandyColor.accent)
        .frame(maxWidth: wide ? .infinity : nil)
    }

    /// Read the words out of a pasted screenshot off the main thread, then hand them to the text tool. Best effort:
    /// an image with no readable text simply pastes nothing rather than dead-ending.
    private func ocrToText(_ img: UIImage) {
        Task.detached(priority: .userInitiated) {
            let s = ChainText.documentText(img)
            await MainActor.run { if !s.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { onText(s) } }
        }
    }
}

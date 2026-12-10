import SwiftUI

/// Opens a ZIP in the app instead of sending you to the Files app. It lists every file inside; opening one
/// either hands it straight to Tenzy's tools (when there's a tool for that kind of file) or lets you save or
/// share it. The archive is read on the phone — nothing leaves it.
struct UnzipTarget: Identifiable { let id = UUID(); let url: URL }

struct UnzipView: View {
    let url: URL
    /// Called when a file inside is opened and Tenzy has a tool for it — the parent continues into the tools.
    let onOpen: (Given) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        // The same reader File Opener uses (9 Dec, Manan): every file inside shown at once with previews, pick several,
        // save or share them together, and any one can go straight into a Tenzy tool.
        NavigationStack {
            ScrollView { FileReaderView(url: url, useInTool: { g in dismiss(); onOpen(g) }).padding(HandySpacing.gutter) }
                .navigationTitle(url.lastPathComponent).navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() } } }
        }
    }

    private func base(_ name: String) -> String { (name as NSString).lastPathComponent }
    private func icon(for name: String) -> String {
        switch (name as NSString).pathExtension.lowercased() {
        case "pdf": return "doc.richtext"
        case "jpg", "jpeg", "png", "heic", "gif", "webp": return "photo"
        case "mp4", "mov", "m4v": return "film"
        case "mp3", "m4a", "wav", "aiff", "aac", "flac": return "waveform"
        case "txt", "md", "rtf", "csv", "json", "html", "xml": return "doc.text"
        case "zip", "zipx": return "doc.zipper"
        default: return "doc"
        }
    }
}


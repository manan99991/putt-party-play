import SwiftUI
import QuickLook
import UniformTypeIdentifiers

/// File Opener — hand it almost anything (PDF, Office/iWork, images, text, code, archives, more) and it
/// opens right here. Permission-safe by design: you pick the file through the system document picker
/// (as a copy we own), so there's no broad Files/Photos access and nothing to grant. QuickLook — Apple's
/// own engine — renders the common types; for the rest we still show the details and let you share it on,
/// so it never dead-ends on "no app can open this".
struct FileViewerView: View {
    @State private var showPicker = false
    /// The file(s) handed over, on their page (GuideView): Open first, then every tool for that kind of file.
    @State private var landed: Given?
    /// What was opened last, kept on this page under the page's sheet so closing it never leaves a blank screen.
    @State private var last: [URL] = []
    @State private var preparing = false
    @State private var recent: [RecentFiles.Item] = []

    var body: some View {
        ToolPage(title: "File Opener", subtitle: "Open almost any file — PDFs, Office & iWork docs, images, text, code, archives and more. You pick it, it opens; nothing leaves your phone.") {
            HowTo("fileviewer", [
                "Tap Choose a file and pick anything — from Files, iCloud or a download. Or, in any app, tap Share → Tenzy.",
                "It opens right here: read it, flip through pages, zoom.",
                "Share or save it on. No permissions to grant — you chose the file.",
            ])
            Button { showPicker = true } label: {
                Label(L(last.isEmpty ? "Choose a file" : "Open a different file"), systemImage: "doc.badge.plus").frame(maxWidth: .infinity)
            }.secondaryButton().accessibilityIdentifier("fileviewer-choose")

            if preparing { ToolProgressBar(label: L("Opening…"), showsTime: false) }

            if !recent.isEmpty, !preparing {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    Text(L("Opened lately")).font(HandyFont.bodyStrong)
                    ForEach(recent) { f in
                        HStack(spacing: HandySpacing.s12) {
                            Button { land([f.url]) } label: {
                                HStack(spacing: HandySpacing.s12) {
                                    Image(systemName: FileKind.of(ext: f.url.pathExtension).icon).font(.nunito(size: 20)).foregroundStyle(HandyColor.accent).frame(width: 30)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(f.name).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).lineLimit(1).truncationMode(.middle)
                                        Text("\(SizeTarget.format(f.bytes)) · \(f.date.formatted(.relative(presentation: .named)))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                                    }
                                    Spacer(minLength: 0)
                                }.frame(minHeight: 44).contentShape(Rectangle())
                            }.buttonStyle(.plain).accessibilityIdentifier("fileviewer-recent")
                            Button { recent = RecentFiles.forget(f) } label: { Image(systemName: "xmark").frame(width: 40, height: 40) }.buttonStyle(.plain).foregroundStyle(HandyColor.textSecondary).accessibilityLabel(L("Take it off the list"))
                        }
                    }
                    Text(L("Tenzy's own copies, on this phone only. Your files stay where they are.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                }.cardStyle(padding: HandySpacing.s12)
            }
            if last.isEmpty && !preparing {
                Text(L("Works offline and on files other apps choke on — if something can't preview, you still get its details and a way to share it, never a dead end."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                openFromAnywhereCard
            } else if !last.isEmpty {
                // The file(s) last opened: one tap brings their page back.
                Button { land(last, stageAgain: false) } label: {
                    HeldFileCard(symbol: FileKind.of(ext: last[0].pathExtension).icon, title: last.count > 1 ? "\(last.count) \(L("files"))" : last[0].lastPathComponent,
                                 meta: L("Open it, or see what Tenzy can do with it"))
                }.buttonStyle(.plain).accessibilityIdentifier("fileviewer-last")
            }
        }
        .sheet(isPresented: $showPicker) {
            DocumentPicker { urls in
                // The picker's sheet goes first; the file page opens once it has gone.
                showPicker = false
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { land(urls) }
            }
        }
        .sheet(item: $landed) { g in GuideView(given: g, mine: ChainStore.load()) }
        .onAppear { takeWaiting() }
        .task { recent = await Task.detached { RecentFiles.load() }.value }
        .handoff("fileviewer") { p in if let u = ToolHandoff.fileURL(p) { land([u]) } }
        .onReceive(NotificationCenter.default.publisher(for: .openTool)) { n in
            if (n.object as? String) == "fileviewer" { takeWaiting() }
        }
    }

    private func takeWaiting() {
        let urls = FileOpenInbox.shared.takeAll()
        if !urls.isEmpty { land(urls) }
    }

    /// The file page for these files, worked out off the main thread (a big video is copied once, never on main).
    private func land(_ urls: [URL], stageAgain: Bool = true) {
        guard !urls.isEmpty else { return }
        preparing = true
        let wasOpen = landed != nil
        landed = nil
        Task {
            let open = await LockedPDF.opened(urls)       // a PDF with a password asks for it here
            let g = await Task.detached(priority: .userInitiated) { FileLanding.given(for: open) }.value
            last = g.files.count > 1 ? g.files : (g.source.map { [$0] } ?? urls)
            preparing = false
            // Only as it came: one that was unlocked with a password stays out of the list.
            if open == urls { recent = await Task.detached(priority: .utility) { var l = RecentFiles.load(); for u in urls.prefix(RecentFiles.most).reversed() { l = RecentFiles.add(u) }; return l }.value }
            // A sheet that was already up closes first; the new one opens once it has gone.
            if wasOpen { try? await Task.sleep(nanoseconds: 450_000_000) }
            landed = g
        }
    }

    /// How to send a file here from anywhere — so "which app opens this?" always has an answer.
    private var openFromAnywhereCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L("Open any file in Tenzy, from anywhere"), systemImage: "square.and.arrow.up.on.square").font(HandyFont.bodyStrong)
            Text(L("In Files, Downloads, Mail, Safari or a chat: tap the file, tap Share, then tap Tenzy. It opens right here. If Tenzy isn't in the row of apps, swipe to the end, tap More and switch it on."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            Text("PDF · Word · Excel · PowerPoint · Pages · Numbers · Keynote · EPUB · Kindle MOBI/AZW3 · FB2 · CBZ comics · EML emails · CSV/TSV · JSON · code · SQLite · ZIP/TAR/GZ/XZ · RAW · PSD · TGA · voice notes · audio · video")
                .font(HandyFont.micro).foregroundStyle(HandyColor.accent).fixedSize(horizontal: false, vertical: true)
        }.cardStyle(padding: HandySpacing.s12)
    }
}

/// Open — the first row on every file page: the file itself, read, played or shown, right here. Several files show one
/// after another. A file inside (a ZIP entry, an email attachment) opens on its own file page, the same way.
struct OpenedFileView: View {
    let urls: [URL]
    @State private var inner: Given?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                ForEach(urls, id: \.self) { u in
                    VStack(alignment: .leading, spacing: HandySpacing.s8) {
                        header(u)
                        FileReaderView(url: u, onInner: { i in open(inner: i) })
                        ShareButton(item: u) { Label(L("Share or save"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }
                            .secondaryButton()
                        // Named like a song, video, picture or document but holding text: say so instead of a blank preview.
                        if let t = textInstead(u) {
                            Text("\(L("This file is named like a")) \(typeLabel(u).lowercased()) \(L("but only holds text — usually a download that didn't finish. It says:")) \(t)")
                                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                        }
                    }
                    .accessibilityElement(children: .contain)
                    .accessibilityIdentifier("opened-\(u.lastPathComponent)")
                }
            }
            .padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(urls.count == 1 ? urls[0].lastPathComponent : L("Open"))
        .navigationBarTitleDisplayMode(.inline)
        .accessibilityIdentifier("file-opened")
        .sheet(item: $inner) { g in GuideView(given: g, mine: ChainStore.load()) }
    }

    private func open(inner u: URL) {
        Task {
            let g = await Task.detached(priority: .userInitiated) { FileLanding.given(for: [u]) }.value
            inner = g
        }
    }

    private func header(_ u: URL) -> some View {
        let size = (try? u.resourceValues(forKeys: [.fileSizeKey]).fileSize).map { ByteCountFormatter.string(fromByteCount: Int64($0), countStyle: .file) } ?? ""
        return HStack(spacing: HandySpacing.s12) {
            Image(systemName: FileKind.of(ext: u.pathExtension).icon).font(.nunito(size: 22)).foregroundStyle(HandyColor.accent).frame(width: 30)
            VStack(alignment: .leading, spacing: 2) {
                Text(u.lastPathComponent).font(HandyFont.bodyStrong).lineLimit(1).truncationMode(.middle)
                Text([typeLabel(u), size].filter { !$0.isEmpty }.joined(separator: " · ")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            Spacer(minLength: 0)
        }.cardStyle(padding: HandySpacing.s12)
    }

    private func typeLabel(_ u: URL) -> String {
        let ext = u.pathExtension
        return (UTType(filenameExtension: ext)?.localizedDescription ?? (ext.isEmpty ? "File" : ext.uppercased())).capitalized
    }

    private func textInstead(_ u: URL) -> String? {
        let k = FileKind.of(ext: u.pathExtension)
        guard k != .code, k != .text else { return nil }
        return AudioIntake.textInstead(u)
    }
}

/// Everyday file categories — drives the icon, the friendly label, and whether we offer a text peek.
enum FileKind: String {
    case document, image, video, audio, archive, code, text, data, other

    static func of(ext raw: String) -> FileKind {
        let e = raw.lowercased()
        if ["pdf", "doc", "docx", "pages", "rtf", "key", "keynote", "ppt", "pptx", "xls", "xlsx", "numbers", "epub", "odt", "mobi", "azw", "azw3", "fb2", "prc", "pdb", "eml", "emlx", "msg", "oft", "dat", "tnef", "xps", "oxps", "cbz", "cbr", "cb7", "chm", "ods", "odp", "docm", "dotx", "xlsm", "xltx", "pptm", "potx", "ppsx"].contains(e) { return .document }
        if ["jpg", "jpeg", "png", "gif", "heic", "heif", "webp", "tiff", "bmp", "svg", "raw", "dng", "cr2", "nef", "arw", "cr3", "orf", "raf", "rw2", "psd", "ico", "avif", "jxl", "tif", "jpe"].contains(e) { return .image }
        if ["mp4", "mov", "m4v", "avi", "mkv", "webm", "hevc", "3gp", "vob", "mpg", "mpeg", "m2v", "mod", "tod", "wmv", "asf", "flv", "f4v", "rm", "rmvb", "divx", "ogv", "mts", "m2ts", "dv", "mxf"].contains(e) { return .video }
        if ["mp3", "m4a", "wav", "aac", "flac", "aiff", "aif", "ogg", "oga", "caf", "mid", "midi", "kar", "mka", "opus", "wma", "amr", "3ga", "m4b", "ac3", "weba"].contains(e) { return .audio }
        if ["zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "iso", "dmg", "zst"].contains(e) { return .archive }
        if ["swift", "js", "ts", "py", "java", "kt", "c", "cpp", "h", "m", "cs", "go", "rb", "php", "rs", "sh", "html", "css", "json", "xml", "yml", "yaml", "sql"].contains(e) { return .code }
        if ["txt", "md", "csv", "log", "tsv", "ics", "vcf", "srt", "vtt", "gpx", "kml"].contains(e) { return .text }
        if ["sqlite", "db", "sqlite3", "plist", "bin", "dat"].contains(e) { return .data }
        return .other
    }

    var icon: String {
        switch self {
        case .document: return "doc.richtext"
        case .image:    return "photo"
        case .video:    return "film"
        case .audio:    return "waveform"
        case .archive:  return "archivebox"
        case .code:     return "chevron.left.forwardslash.chevron.right"
        case .text:     return "doc.plaintext"
        case .data:     return "cylinder.split.1x2"
        case .other:    return "doc"
        }
    }
}

/// QuickLook preview, embedded — Apple's own renderer, so it handles PDFs, Office/iWork, images, text,
/// CSV and many more for free, in the UI the user already knows.
struct QuickLookPreview: UIViewControllerRepresentable {
    let url: URL
    func makeCoordinator() -> Coordinator { Coordinator(url: url) }
    func makeUIViewController(context: Context) -> QLPreviewController {
        let c = QLPreviewController(); c.dataSource = context.coordinator; return c
    }
    func updateUIViewController(_ controller: QLPreviewController, context: Context) {
        context.coordinator.url = url; controller.reloadData()
    }
    final class Coordinator: NSObject, QLPreviewControllerDataSource {
        var url: URL
        init(url: URL) { self.url = url }
        func numberOfPreviewItems(in controller: QLPreviewController) -> Int { 1 }
        func previewController(_ controller: QLPreviewController, previewItemAt index: Int) -> QLPreviewItem { url as NSURL }
    }
}

/// The system document picker in copy mode — the user picks any file and we get an owned copy, so there's
/// no entitlement, no broad access, and nothing to approve beyond choosing the file.
private struct DocumentPicker: UIViewControllerRepresentable {
    let onPick: ([URL]) -> Void
    func makeCoordinator() -> Coordinator { Coordinator(onPick: onPick) }
    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        let p = UIDocumentPickerViewController(forOpeningContentTypes: [.item], asCopy: true)
        p.delegate = context.coordinator; p.allowsMultipleSelection = true
        return p
    }
    func updateUIViewController(_ controller: UIDocumentPickerViewController, context: Context) {}
    final class Coordinator: NSObject, UIDocumentPickerDelegate {
        let onPick: ([URL]) -> Void
        init(onPick: @escaping ([URL]) -> Void) { self.onPick = onPick }
        func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
            if !urls.isEmpty { onPick(urls) }
        }
    }
}

/// Files handed to Tenzy from outside ("Open in Tenzy", the Share sheet's hand-off, a drop, the Shortcuts action),
/// waiting for File Opener to show their page. iOS gives us a URL that may only be readable for a moment, so it is
/// copied into Tenzy's own temporary folder first.
@MainActor final class FileOpenInbox {
    static let shared = FileOpenInbox()
    private var pending: [URL] = []

    func receive(_ url: URL) { receive([url]) }

    func receive(_ urls: [URL]) {
        pending = urls.map { url in
            // 12 Dec (Manan, a .vob from Files): iOS has usually copied the file into Tenzy's own Inbox already. Copying a
            // large video again on the main thread stalled the hand-off, so a file that's already ours is used as it is.
            if url.standardizedFileURL.path.hasPrefix(URL(fileURLWithPath: NSHomeDirectory()).standardizedFileURL.path) { return url }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            let dir = FileManager.default.temporaryDirectory.appendingPathComponent("opened-\(UUID().uuidString.prefix(6))", isDirectory: true)
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let copy = dir.appendingPathComponent(url.lastPathComponent.isEmpty ? "File" : url.lastPathComponent)
            return (try? FileManager.default.copyItem(at: url, to: copy)) != nil ? copy : url
        }
    }

    var hasPending: Bool { !pending.isEmpty }

    /// The first waiting file, used once (the rest are dropped with it).
    func take() -> URL? { takeAll().first }

    /// Every waiting file, used once.
    func takeAll() -> [URL] { defer { pending = [] }; return pending }
}

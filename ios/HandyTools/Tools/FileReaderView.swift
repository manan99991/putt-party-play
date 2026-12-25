import SwiftUI
import WebKit
import QuickLook
import ImageIO
import UIKit
import AVFoundation

/// Shows whatever FileReaders made of a file, in the way that kind of thing is meant to be gone through: a book
/// you page through by chapter with your place kept, a comic page by page, an email with its attachments, a
/// table you can scroll both ways and open in Numbers or Excel, an archive you can open things inside, a database
/// table by table. Anything inside (an attachment, a file in a ZIP) opens the same way, one level deeper.
struct FileReaderView: View {
    let url: URL
    /// When set, a file opened from inside (a ZIP entry, an attachment) that a Tenzy tool can work on gets a
    /// "Use in a tool" button that hands it on.
    var useInTool: ((Given) -> Void)? = nil
    /// 14 Dec: when set, a file inside (a ZIP entry, an email attachment) opens on its own file page through this,
    /// the same page every other file gets, instead of a bare preview.
    var onInner: ((URL) -> Void)? = nil
    @State private var reading: FileReaders.Reading?
    @State private var inner: URL?

    var body: some View {
        Group {
            if let reading { content(reading) } else { ToolProgressBar(label: L("Opening…"), showsTime: false) }
        }
        .task(id: url) {
            let u = url
            reading = await Task.detached(priority: .userInitiated) { FileReaders.read(u) }.value
        }
        .sheet(item: Binding(get: { inner.map(IdentURL.init) }, set: { inner = $0?.url })) { i in
            NavigationStack {
                ScrollView {
                    VStack(spacing: HandySpacing.s12) {
                        FileReaderView(url: i.url, useInTool: useInTool)
                        if let useInTool, let g = Given.from(file: i.url) {
                            Button { inner = nil; useInTool(g) } label: { Label(L("Use in a tool"), systemImage: "wand.and.stars").frame(maxWidth: .infinity) }
                                .secondaryButton().accessibilityIdentifier("inner-use-in-tool")
                        }
                        KeepShare(i.url, tool: "File Opener")
                    }.padding(HandySpacing.gutter)
                }
                    .navigationTitle(i.url.lastPathComponent).navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { inner = nil } }
                               ToolbarItem(placement: .primaryAction) { ShareButton(item: i.url) { Image(systemName: "square.and.arrow.up") } } }
            }
        }
    }

    struct IdentURL: Identifiable { let url: URL; var id: String { url.path } }

    @ViewBuilder private func content(_ r: FileReaders.Reading) -> some View {
        switch r {
        case .quickLook(let u):
            QuickLookPreview(url: u).frame(height: 520).clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
        case .table(let rows, let note):
            TableReader(rows: rows, note: note, name: url.deletingPathExtension().lastPathComponent)
        case .text(let t, let title):
            TextReader(text: t, title: title)
        case .book(let b):
            BookReader(book: b, key: url.lastPathComponent)
        case .comic(let pages):
            ComicReader(pages: pages, key: url.lastPathComponent)
        case .email(let e):
            EmailReader(email: e) { name, data in openInner(temp(name, data)) }
        case .database(let tables):
            DatabaseReader(tables: tables, name: url.deletingPathExtension().lastPathComponent)
        case .archive(let entries, let kind):
            ArchiveReader(entries: entries, kind: kind) { e in if let d = e.data() { openInner(temp((e.name as NSString).lastPathComponent, d)) } }
        case .webVideo(let u):
            WebVideo(url: u).frame(height: 420).clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
        case .image(let img):
            ZoomableImage(image: img)
        case .convertible(let kind):
            // Old video iPhone can't decode: PLAY it on the fly (no blocking transcode); saving an MP4 is on-demand inside.
            LegacyVideoPlayerView(source: url, kind: kind) { NotYetCard(kind: kind, ext: url.pathExtension) }
        case .notYet(let kind):
            NotYetCard(kind: kind, ext: url.pathExtension)
        case .info(let kind, let detail, let hex):
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Label(kind, systemImage: "doc.questionmark").font(HandyFont.bodyStrong)
                Text(detail).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                Text(L("First bytes of the file")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                Text(hex).font(.system(size: 11, design: .monospaced)).textSelection(.enabled)
                Text(L("You can still share it to an app made for this kind of file.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                AskForTypeButton(ext: url.pathExtension, kind: kind)
            }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
        }
    }

    private func openInner(_ u: URL?) {
        guard let u else { return }
        if let onInner { onInner(u) } else { inner = u }
    }

    private func temp(_ name: String, _ data: Data) -> URL? {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("inner-\(UUID().uuidString.prefix(6))", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let u = dir.appendingPathComponent(name.isEmpty ? "file" : name)
        return (try? data.write(to: u)) != nil ? u : nil
    }
}

// MARK: - tables

private struct TableReader: View {
    let rows: [[String]]
    let note: String?
    let name: String
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text("\(max(0, rows.count - 1)) \(L("rows")) · \(rows.map(\.count).max() ?? 0) \(L("columns"))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            if let note { SayText(note).font(HandyFont.micro).foregroundStyle(HandyColor.amber) }
            DataGrid(rows: rows).frame(height: 460)
            if !rows.isEmpty {
                // Built when the Share sheet asks for it — not re-zipped and re-written on every redraw.
                ShareButton(item: XLSXFile(rows: rows, sheetName: "Sheet1", fileName: name)) {
                    Label(L("Open in Numbers or Excel"), systemImage: "tablecells").frame(maxWidth: .infinity)
                }.primaryButton()
            }
        }
    }
}

/// A scroll-both-ways grid, first row as the header.
struct DataGrid: View {
    let rows: [[String]]
    var body: some View {
        ScrollView([.horizontal, .vertical]) {
            LazyVStack(alignment: .leading, spacing: 0) {
                ForEach(Array(rows.enumerated()), id: \.offset) { i, r in
                    HStack(spacing: 0) {
                        ForEach(Array(r.enumerated()), id: \.offset) { _, c in
                            Text(c).font(i == 0 ? HandyFont.caption.weight(.semibold) : HandyFont.caption).lineLimit(2)
                                .frame(width: 130, alignment: .leading).padding(.horizontal, 8).padding(.vertical, 6)
                                .overlay(Rectangle().stroke(HandyColor.border, lineWidth: 0.5))
                        }
                    }
                    .background(i == 0 ? HandyColor.surface : Color.clear)
                }
            }.textSelection(.enabled)
        }
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(HandyColor.border, lineWidth: 1))
    }
}

// MARK: - text

private struct TextReader: View {
    let text: String
    let title: String
    private let blocks: [String]
    init(text: String, title: String) {
        self.text = text; self.title = title
        let lines = text.split(separator: "\n", omittingEmptySubsequences: false)
        blocks = stride(from: 0, to: lines.count, by: 100).map { lines[$0..<min($0 + 100, lines.count)].joined(separator: "\n") }
    }
    @State private var find = ""
    private var hits: Int { find.count < 2 ? 0 : text.lowercased().components(separatedBy: find.lowercased()).count - 1 }
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack {
                Text("\(title) · \(text.split(separator: "\n", omittingEmptySubsequences: false).count) \(L("lines"))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Spacer()
                CopyButton(text: text)
            }
            TextField(L("Find in this file"), text: $find).textFieldStyle(.handy).autocorrectionDisabled().textInputAutocapitalization(.never)
            if find.count >= 2 { Text("\(hits) \(L(hits == 1 ? "match" : "matches"))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
            ScrollView([.vertical, .horizontal]) {
                // A piece at a time, drawn as it's reached: a whole log in one Text took seconds, so it was cut at 400,000 letters (24 Dec).
                LazyVStack(alignment: .leading, spacing: 0) {
                    ForEach(blocks.indices, id: \.self) { i in Text(highlighted(blocks[i])).font(.system(size: 12, design: .monospaced)).textSelection(.enabled) }
                }.frame(maxWidth: .infinity, alignment: .leading).padding(8)
            }
            .frame(height: 460).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 10))
        }
    }
    private func highlighted(_ piece: String) -> AttributedString {
        var a = AttributedString(piece)
        guard find.count >= 2 else { return a }
        var range = a.startIndex..<a.endIndex
        while let r = a[range].range(of: find, options: .caseInsensitive) { a[r].backgroundColor = .yellow.opacity(0.5); range = r.upperBound..<a.endIndex }
        return a
    }
}

// MARK: - books

private struct BookReader: View {
    let book: FileReaders.Book
    let key: String
    @State private var index = 0
    @AppStorage("tenzy.reader.size") private var size = 100.0
    @AppStorage("tenzy.reader.paper") private var paper = 0          // 0 light, 1 sepia, 2 dark
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            VStack(alignment: .leading, spacing: 2) {
                Text(book.title).font(HandyFont.cardTitle).lineLimit(2)
                if !book.author.isEmpty { Text(book.author).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            }
            HStack {
                Menu {
                    ForEach(book.chapters.indices, id: \.self) { i in Button(book.chapters[i].title) { index = i } }
                } label: { Label("\(index + 1) / \(book.chapters.count)", systemImage: "list.bullet").font(HandyFont.caption) }
                Spacer()
                Button { size = max(70, size - 10) } label: { Image(systemName: "textformat.size.smaller") }.accessibilityLabel(L("Smaller text"))
                Button { size = min(200, size + 10) } label: { Image(systemName: "textformat.size.larger") }.accessibilityLabel(L("Bigger text"))
                Button { paper = (paper + 1) % 3 } label: { Image(systemName: paper == 2 ? "moon.fill" : paper == 1 ? "book.closed.fill" : "sun.max") }.accessibilityLabel(L("Page colour"))
            }
            HTMLPage(html: styled(book.chapters[min(index, book.chapters.count - 1)].html), base: book.baseDir)
                .frame(height: 520).clipShape(RoundedRectangle(cornerRadius: 10))
            HStack {
                Button { index = max(0, index - 1) } label: { Label(L("Previous"), systemImage: "chevron.left") }.disabled(index == 0)
                Spacer()
                Button { index = min(book.chapters.count - 1, index + 1) } label: { Label(L("Next"), systemImage: "chevron.right") }.disabled(index >= book.chapters.count - 1)
            }.font(HandyFont.body)
        }
        .onAppear { index = min(UserDefaults.standard.integer(forKey: "tenzy.reader.at.\(key)"), max(0, book.chapters.count - 1)) }
        .onChange(of: index) { _, i in UserDefaults.standard.set(i, forKey: "tenzy.reader.at.\(key)") }
    }
    private func styled(_ html: String) -> String {
        let (bg, fg) = paper == 2 ? ("#111", "#ddd") : paper == 1 ? ("#f4ecd8", "#3b2f1e") : ("#fff", "#111")
        let css = "<style>html,body{background:\(bg)!important;color:\(fg)!important;font-family:-apple-system,Georgia,serif;font-size:\(Int(size))%;line-height:1.55;margin:16px;} img{max-width:100%;height:auto} a{color:#3b6fe0}</style><meta name='viewport' content='width=device-width,initial-scale=1'>"
        if let r = html.range(of: "</head>", options: .caseInsensitive) { var h = html; h.insert(contentsOf: css, at: r.lowerBound); return h }
        return css + html
    }
}

/// A web view for book chapters and email bodies — scripts off, links open outside.
struct HTMLPage: UIViewRepresentable {
    let html: String
    var base: URL? = nil
    func makeUIView(context: Context) -> WKWebView {
        let c = WKWebViewConfiguration()
        c.defaultWebpagePreferences.allowsContentJavaScript = false
        let v = WKWebView(frame: .zero, configuration: c)
        v.navigationDelegate = context.coordinator
        return v
    }
    func updateUIView(_ v: WKWebView, context: Context) {
        guard context.coordinator.shown != html else { return }
        context.coordinator.shown = html
        if let base {
            let f = base.appendingPathComponent("tenzy-page.html")
            try? html.write(to: f, atomically: true, encoding: .utf8)
            v.loadFileURL(f, allowingReadAccessTo: base)
        } else {
            v.loadHTMLString(html, baseURL: nil)
        }
    }
    func makeCoordinator() -> Coord { Coord() }
    final class Coord: NSObject, WKNavigationDelegate {
        var shown = ""
        func webView(_ w: WKWebView, decidePolicyFor a: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            if a.navigationType == .linkActivated, let u = a.request.url, u.scheme?.hasPrefix("http") == true { UIApplication.shared.open(u); decisionHandler(.cancel) } else { decisionHandler(.allow) }
        }
    }
}

/// WebM picture and sound (VP8, VP9, AV1, Opus, Vorbis) played by the system web engine, which decodes them.
struct WebVideo: UIViewRepresentable {
    let url: URL
    func makeUIView(context: Context) -> WKWebView {
        let c = WKWebViewConfiguration()
        c.allowsInlineMediaPlayback = true
        c.defaultWebpagePreferences.allowsContentJavaScript = false
        let v = WKWebView(frame: .zero, configuration: c)
        v.isOpaque = false
        v.backgroundColor = .black
        v.scrollView.isScrollEnabled = false
        let dir = url.deletingLastPathComponent(), page = dir.appendingPathComponent("tenzy-player.html")
        let src = url.lastPathComponent.addingPercentEncoding(withAllowedCharacters: .alphanumerics.union(CharacterSet(charactersIn: ".-_"))) ?? "video.webm"
        let html = "<!doctype html><meta name=viewport content='width=device-width,initial-scale=1'>"
            + "<style>html,body{margin:0;height:100%;background:#000}video{width:100%;height:100%}</style>"
            + "<video src='\(src)' controls playsinline preload=metadata></video>"
        try? html.write(to: page, atomically: true, encoding: .utf8)
        v.loadFileURL(page, allowingReadAccessTo: dir)
        return v
    }
    func updateUIView(_ v: WKWebView, context: Context) {}
}

// MARK: - comics

private struct ComicReader: View {
    let pages: [Data]
    let key: String
    @State private var page = 0
    var body: some View {
        VStack(spacing: HandySpacing.s8) {
            TabView(selection: $page) {
                ForEach(pages.indices, id: \.self) { i in
                    ZoomableImage(image: UIImage(data: pages[i]) ?? UIImage()).tag(i)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never)).frame(height: 560)
            Text("\(L("Page")) \(page + 1) / \(pages.count)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }
        .onAppear { page = min(UserDefaults.standard.integer(forKey: "tenzy.comic.at.\(key)"), max(0, pages.count - 1)) }
        .onChange(of: page) { _, p in UserDefaults.standard.set(p, forKey: "tenzy.comic.at.\(key)") }
    }
}

struct ZoomableImage: View {
    let image: UIImage
    @State private var scale: CGFloat = 1
    @GestureState private var pinch: CGFloat = 1
    var body: some View {
        Image(uiImage: image).resizable().scaledToFit()
            .scaleEffect(scale * pinch)
            .gesture(MagnifyGesture().updating($pinch) { v, s, _ in s = v.magnification }.onEnded { v in scale = min(5, max(1, scale * v.magnification)) })
            .onTapGesture(count: 2) { withAnimation { scale = scale > 1 ? 1 : 2.5 } }
            .frame(maxWidth: .infinity).frame(minHeight: 300)
    }
}

// MARK: - email

private struct EmailReader: View {
    let email: FileReaders.Email
    let openAttachment: (String, Data) -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            VStack(alignment: .leading, spacing: 4) {
                Text(email.subject.isEmpty ? L("(no subject)") : email.subject).font(HandyFont.cardTitle)
                row(L("From"), email.from); row(L("To"), email.to)
                if !email.cc.isEmpty { row("Cc", email.cc) }
                if !email.date.isEmpty { row(L("Date"), email.date) }
            }.cardStyle(padding: HandySpacing.s12)
            if let html = email.html { HTMLPage(html: html).frame(height: 460).clipShape(RoundedRectangle(cornerRadius: 10)) }
            else { ScrollView { Text(email.text).font(HandyFont.body).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading) }.frame(maxHeight: 460) }
            if !email.attachments.isEmpty {
                Text("\(email.attachments.count) \(L(email.attachments.count == 1 ? "attachment" : "attachments"))").font(HandyFont.bodyStrong)
                ForEach(email.attachments.indices, id: \.self) { i in
                    let a = email.attachments[i]
                    Button { openAttachment(a.name, a.data) } label: {
                        HStack { Image(systemName: "paperclip"); Text(a.name).lineLimit(1); Spacer()
                            Text(ByteCountFormatter.string(fromByteCount: Int64(a.data.count), countStyle: .file)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                            Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary) }
                    }.buttonStyle(.plain).cardStyle(padding: HandySpacing.s12)
                }
            }
        }
    }
    private func row(_ k: String, _ v: String) -> some View {
        HStack(alignment: .top) { Text(k).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(width: 44, alignment: .leading); Text(v).font(HandyFont.caption).textSelection(.enabled) }
    }
}

// MARK: - databases & archives

private struct DatabaseReader: View {
    let tables: [(table: String, rows: [[String]])]
    let name: String
    @State private var pick = 0
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Picker(L("Table"), selection: $pick) { ForEach(tables.indices, id: \.self) { Text(tables[$0].table).tag($0) } }.pickerStyle(.menu)
            Text("\(tables.count) \(L("tables")) · \(L("showing up to 200 rows"))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            DataGrid(rows: tables[pick].rows).frame(height: 460)
        }
    }
}

/// What's inside an archive (9 Dec, Manan: "preview all the files inside, select several, save and share them right
/// from Tenzy"). A grid with real thumbnails for pictures, tap to open one, Select (with a finger-sweep to pick a run)
/// or Select all, then Share, Save to Files or Save to Photos for everything picked at once.
private struct ArchiveReader: View {
    let entries: [FileReaders.ArchiveEntry]
    let kind: String
    let open: (FileReaders.ArchiveEntry) -> Void
    @State private var selecting = false
    @State private var selected: Set<String> = []
    @State private var frames: [String: CGRect] = [:]
    @State private var working = false
    @State private var note: String?
    @State private var exportURLs: [URL] = []
    @State private var exporting = false

    private var shown: [FileReaders.ArchiveEntry] { entries.filter { !$0.name.hasSuffix("/") } }
    private var picked: [FileReaders.ArchiveEntry] { shown.filter { selected.contains($0.id.uuidString) } }
    private var pickedMedia: Int { picked.filter { [.image, .video].contains(FileKind.of(ext: ($0.name as NSString).pathExtension)) }.count }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack {
                Text("\(kind) · \(shown.count) \(L(shown.count == 1 ? "file" : "files"))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Spacer()
                if selecting {
                    Button(selected.count == shown.count ? L("Clear") : L("Select all")) {
                        selected = selected.count == shown.count ? [] : Set(shown.map { $0.id.uuidString })
                    }.font(HandyFont.caption.weight(.semibold)).accessibilityIdentifier("archive-select-all")
                }
                Button(selecting ? L("Done") : L("Select")) { selecting.toggle(); if !selecting { selected = [] } }
                    .font(HandyFont.caption.weight(.semibold)).accessibilityIdentifier("archive-select")
            }
            Text(selecting ? L("Tap or sweep a finger across files to pick them.") : L("Tap a file to preview it. Tap Select to save or share several at once."))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            ScrollViewReader { proxy in
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 100), spacing: 8)], spacing: 8) {
                    ForEach(shown) { e in
                        let id = e.id.uuidString
                        ArchiveTile(entry: e, selecting: selecting, on: selected.contains(id))
                            .id(id).paintCell(id)
                            .onTapGesture {
                                if selecting { if selected.contains(id) { selected.remove(id) } else { selected.insert(id) } }
                                else { open(e) }
                            }
                    }
                }
                .onPreferenceChange(PaintCellFrames.self) { frames = $0 }
                .paintSelect(active: selecting, frames: frames, selected: $selected, proxy: proxy)
            }
            if selecting && !selected.isEmpty {
                VStack(spacing: HandySpacing.s8) {
                    Text("\(selected.count) \(L(selected.count == 1 ? "file picked" : "files picked"))").font(HandyFont.caption.weight(.semibold))
                    HStack(spacing: HandySpacing.s8) {
                        Button { Task { await act(.share) } } label: { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }
                            .primaryButton().accessibilityIdentifier("archive-share")
                        Button { Task { await act(.files) } } label: { Label(L("Save to Files"), systemImage: "folder").frame(maxWidth: .infinity) }
                            .secondaryButton().accessibilityIdentifier("archive-files")
                    }
                    if pickedMedia > 0 {
                        Button { Task { await act(.photos) } } label: { Label(String(format: L("Save %d to Photos"), pickedMedia), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity) }
                            .secondaryButton().accessibilityIdentifier("archive-photos")
                    }
                }.disabled(working)
            }
            if working { HStack { BusySpinner(); Text(L("Getting your files ready…")).font(HandyFont.caption) } }
            if let note { Label(L(note), systemImage: "checkmark.circle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.success) }
        }
        .sheet(isPresented: $exporting) { FilesExporter(urls: exportURLs) { ok in exporting = false; if ok { note = L("Saved to Files") } }.ignoresSafeArea() }
    }

    private enum Act { case share, files, photos }

    /// Unpacks the picked files off the main thread, then hands them on. Same-named files in different folders are kept apart.
    private func act(_ a: Act) async {
        working = true; note = nil
        let list = picked
        let urls: [URL] = await Task.detached(priority: .userInitiated) {
            let dir = FileManager.default.temporaryDirectory.appendingPathComponent("picked-\(UUID().uuidString.prefix(6))", isDirectory: true)
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            var used: Set<String> = [], out: [URL] = []
            for e in list {
                guard let d = e.data() else { continue }
                var name = (e.name as NSString).lastPathComponent; if name.isEmpty { name = "file" }
                let base = (name as NSString).deletingPathExtension, ext = (name as NSString).pathExtension
                var n = 2; while used.contains(name.lowercased()) { name = ext.isEmpty ? "\(base) \(n)" : "\(base) \(n).\(ext)"; n += 1 }
                used.insert(name.lowercased())
                let u = dir.appendingPathComponent(name)
                if (try? d.write(to: u)) != nil { out.append(u) }
            }
            return out
        }.value
        working = false
        guard !urls.isEmpty else { note = nil; return }
        switch a {
        case .share: SharePresenter.present(urls)
        case .files: exportURLs = urls; exporting = true
        case .photos:
            var ok = 0
            for u in urls {
                let k = FileKind.of(ext: u.pathExtension)
                if k == .image, let d = try? Data(contentsOf: u), await PhotoSaver.save(d) { ok += 1 }
                else if k == .video, await PhotoSaver.saveVideo(u) { ok += 1 }
            }
            note = ok > 0 ? String(format: L("%d saved to Photos"), ok) : L("Photos access is off. Allow it in Settings to save here.")
        }
    }
}

/// One file in the grid: a real thumbnail for pictures, its kind's icon otherwise, name and size underneath.
private struct ArchiveTile: View {
    let entry: FileReaders.ArchiveEntry
    let selecting: Bool
    let on: Bool
    @State private var thumb: UIImage?
    var body: some View {
        VStack(spacing: 4) {
            ZStack(alignment: .topTrailing) {
                RoundedRectangle(cornerRadius: 10).fill(HandyColor.surface).frame(height: 92)
                    .overlay {
                        if let thumb { Image(uiImage: thumb).resizable().scaledToFill().frame(height: 92).clipped().contentShape(Rectangle()) }
                        else { Image(systemName: icon).font(.nunito(size: 28)).foregroundStyle(HandyColor.accent) }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(on ? HandyColor.accent : .clear, lineWidth: 3))
                if selecting {
                    Image(systemName: on ? "checkmark.circle.fill" : "circle").font(.nunito(size: 20)).foregroundStyle(on ? HandyColor.accent : .white)
                        .shadow(radius: 2).padding(5)
                }
            }
            Text((entry.name as NSString).lastPathComponent).font(HandyFont.micro).lineLimit(1).truncationMode(.middle)
            if entry.size > 0 { Text(ByteCountFormatter.string(fromByteCount: Int64(entry.size), countStyle: .file)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
        }
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(on ? .isSelected : [])
        .task(id: entry.id) {
            guard FileKind.of(ext: (entry.name as NSString).pathExtension) == .image else { return }
            let e = entry
            thumb = await Task.detached(priority: .utility) { () -> UIImage? in
                guard let d = e.data(), d.count < 60_000_000,
                      let src = CGImageSourceCreateWithData(d as CFData, nil),
                      let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true,
                          kCGImageSourceThumbnailMaxPixelSize: 240, kCGImageSourceCreateThumbnailWithTransform: true] as CFDictionary) else { return nil }
                return UIImage(cgImage: cg)
            }.value
        }
    }
    private var icon: String {
        switch FileKind.of(ext: (entry.name as NSString).pathExtension) {
        case .image: return "photo"; case .video: return "film"; case .audio: return "waveform"; case .document: return "doc.richtext"
        case .archive: return "archivebox"; case .code, .text: return "doc.plaintext"; default: return "doc"
        }
    }
}

/// 12 Dec (Manan): a file Tenzy knows but can't show on this phone yet gets a kind, thankful answer and a way forward,
/// never a blank screen or a silent bounce back.
struct NotYetCard: View {
    let kind: String
    let ext: String
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(kind, systemImage: "film.stack").font(HandyFont.bodyStrong)
            Text(L("Thanks for trying this file in Tenzy. iPhone can't play this kind of video yet, so Tenzy can't show it today. We're working on it."))
                .font(HandyFont.body).fixedSize(horizontal: false, vertical: true)
            Text(L("Tell us you need it and we'll move it up the list. You can still save it or send it on with Share or save below."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            AskForTypeButton(ext: ext, kind: kind)
        }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
        .accessibilityIdentifier("file-notyet")
    }
}

/// Opens an email to us, already filled in with the file type, so asking takes one tap.
struct AskForTypeButton: View {
    let ext: String
    let kind: String
    var body: some View {
        Button {
            let e = ext.isEmpty ? kind : "." + ext.lowercased()
            let subject = "Please support \(e) files in Tenzy"
            let body = "Hi Tenzy team,\n\nI tried to open a \(e) file (\(kind)) and would like Tenzy to support it.\n\nThanks!"
            var c = URLComponents(); c.scheme = "mailto"; c.path = SUPPORT_EMAIL
            c.queryItems = [URLQueryItem(name: "subject", value: subject), URLQueryItem(name: "body", value: body)]
            if let u = c.url { UIApplication.shared.open(u) }
        } label: { Label(L("Ask us to support this file type"), systemImage: "envelope").frame(maxWidth: .infinity) }
            .secondaryButton().accessibilityIdentifier("file-ask")
    }
}

/// Old video (DVD VOB, MPEG-2, WMV, Flash, RealVideo, camcorder): turned into an MP4 right here, with live progress and
/// time left, then played like any video, ready to save or share. Converted once; opening it again is instant.
///
/// 18 Dec (Manan, the .vob report: "it took ages … it was converting … wasn't going anywhere … we process the file and
/// provide a best output in no time"): the work now runs on `JobBus`, so it keeps going when you leave the screen instead
/// of being cancelled the moment you navigate away (the old `.onDisappear` killed it, which is why coming back showed
/// nothing). A long video says so up front, the bar shows real progress and real time-left (both survive leaving and
/// returning), and when it finishes while you're elsewhere a notification tells you it's ready.
struct ConvertVideoCard: View {
    /// A tiny thread-safe cancel flag. This card drives its own conversion through JobBus (which survives leaving the
    /// screen), but the other legacy-video converters (GuideView's, LegacySaveButton) still cancel their background
    /// Task through this shared type, so it stays defined here where they reference it as ConvertVideoCard.CancelFlag.
    final class CancelFlag: @unchecked Sendable { var on = false }

    let source: URL
    let kind: String
    @ObservedObject private var jobs = JobBus.shared
    @State private var result: URL?
    @State private var failed = false
    /// How long the finished MP4 plays — shown, and read by the tests (a converted file must really play).
    @State private var seconds: Double?

    private var jobKey: String { "legacyvideo:" + source.path }

    var body: some View {
        let s = jobs.state(jobKey)
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if let result {
                QuickLookPreview(url: result).frame(height: 320).clipShape(RoundedRectangle(cornerRadius: HandyRadius.input))
                if let seconds {
                    Label("\(L("Plays for")) \(VideoFacts.clock(seconds))", systemImage: "checkmark.circle.fill")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.success)
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(Text("\(L("Plays for")) \(VideoFacts.clock(seconds))"))
                        .accessibilityValue(String(format: "%.2f", seconds))
                        .accessibilityIdentifier("file-converted")
                }
                ShareButton(item: result) { Label(L("Save or share the MP4"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.primaryButton()
                Text(L("Made into an MP4 on your phone so it plays everywhere. The original file is unchanged."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            } else if failed {
                NotYetCard(kind: kind, ext: source.pathExtension)
            } else {
                Label(kind, systemImage: "film.stack").font(HandyFont.bodyStrong)
                Text(L("iPhone can't play this kind of video on its own, so Tenzy is turning it into an MP4 on your phone. A long video can take a few minutes — it keeps going if you leave this screen, and you'll get a note when it's ready."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                // 0 progress → an indeterminate bar (never a frozen one), a real percentage once there's enough to measure.
                if s.progress > 0.001 { ProgressView(value: s.progress) } else { ProgressView() }
                Text(timeLeft(s)).font(HandyFont.caption.monospacedDigit()).foregroundStyle(HandyColor.textSecondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
        // A container: its own name, and the "Plays for" line inside keeps its own (an identifier on a plain stack is
        // handed down to every element in it and hid "file-converted").
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("file-convert")
        .task(id: source) { await start() }
        .task(id: result) {
            guard let result else { return }
            let d = (try? await AVURLAsset(url: result).load(.duration))?.seconds ?? 0
            seconds = d.isFinite ? d : 0
        }
        .onChange(of: jobs.state(jobKey).stamp) { _, _ in
            let st = jobs.state(jobKey)
            if let done = st.outputs.first, FileManager.default.fileExists(atPath: done.path) { result = done; failed = false }
            else if st.error != nil { failed = true }
        }
    }

    private func timeLeft(_ s: JobBus.State) -> String {
        guard let began = s.startedAt else { return L("Starting…") }
        let spent = Date().timeIntervalSince(began)
        guard s.progress > 0.03 else { return L("Starting…") }
        let left = max(1, spent / s.progress - spent)
        return Duration.seconds(left).formatted(.units(allowed: [.hours, .minutes, .seconds], width: .abbreviated, maximumUnitCount: 2)) + " " + L("left")
    }

    private func start() async {
        let out = LegacyVideo.cachedOutput(for: source)
        // Already converted (this session or a past one) → show it at once; opening the same file again is instant.
        if FileManager.default.fileExists(atPath: out.path) { result = out; failed = false; return }
        let s = jobs.state(jobKey)
        if let done = s.outputs.first, FileManager.default.fileExists(atPath: done.path) { result = done; failed = false; return }
        if s.error != nil, !s.working { failed = true; return }
        if jobs.isWorking(jobKey) { return }   // a run begun before we left this screen is still going — just observe it

        Completion.prime()   // so a result that lands while the app is backgrounded can reach the user
        let src = source
        jobs.run(jobKey, label: L("Turning it into an MP4…")) { report in
            let ok: Bool = await Task.detached(priority: .userInitiated) {
                do { try LegacyVideo.convert(src, to: out, progress: { p in report(p) }, cancelled: { false }); return true }
                catch { return false }
            }.value
            if ok {
                let away = await MainActor.run { UIApplication.shared.applicationState == .background }
                if away { Completion.notifyDone("File Opener", body: L("Your video is ready to play."), open: "fileviewer") }
                return ([out], "video", nil, nil)
            }
            return ([], "video", nil, L("Couldn't convert this video."))
        }
    }
}

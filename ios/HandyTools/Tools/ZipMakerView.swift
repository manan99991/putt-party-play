import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// Make a Zip — pick files and/or photos, name the archive, and get one .zip to send. Shows each file
/// and the total, live progress while packing, then checks the REAL zip by reading it back (file count
/// and size) before Save or Share. Opens anywhere: Files, Windows, Mac, Gmail. On device.
struct ZipMakerView: View {
    struct Entry: Identifiable, Sendable { let id = UUID(); var name: String; let url: URL; let bytes: Int; var folder = "" }

    @State private var entries: [Entry] = []
    @State private var archiveName = "Files"
    @State private var photoPicks: [PhotosPickerItem] = []
    @State private var loadingPhotos = false
    @State private var progress: Double = 0
    @State private var working = false
    @State private var runTask: Task<Void, Never>?
    @State private var resultURL: URL?
    @State private var resultBytes = 0
    @State private var resultCount = 0
    @State private var errorText: String?
    @State private var showFiles = false
    @State private var shrinkPhotos = false
    @State private var stripPlaces = true

    private var photoCount: Int { entries.filter { ZipPrep.isPhoto($0.name) }.count }

    private var totalBytes: Int { entries.reduce(0) { $0 + $1.bytes } }

    var body: some View {
        ToolPage(title: "Make a Zip",
                 subtitle: "Bundle files and photos into one .zip to send.",
                 working: working) {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                if let url = resultURL { result(url) } else { editor }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .fileImporter(isPresented: $showFiles, allowedContentTypes: [.item, .folder], allowsMultipleSelection: true) { res in
            if case .success(let urls) = res { addFiles(urls) }
        }
        .onChange(of: photoPicks) { _, items in addPhotos(items) }
        .handoffAll("zipmaker") { ps in addFiles(ps.compactMap { ToolHandoff.fileURL($0) }) }
        .onAppear { let many = ToolHandoff.shared.takeFiles("zipmaker"); if !many.isEmpty { addFiles(many) } }
    }

    private var editor: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            if entries.isEmpty {
                Text(L("Add files, whole folders or photos. Tenzy packs them into one .zip that opens on any phone or computer."))
                    .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
            }
            HStack(spacing: HandySpacing.s8) {
                Button { showFiles = true } label: {
                    Label(L("Add files"), systemImage: "folder").frame(maxWidth: .infinity)
                }.secondaryButton()
                PhotosPicker(selection: $photoPicks, maxSelectionCount: 100, matching: .any(of: [.images, .videos])) {
                    Label(L("Add photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
                }.secondaryButton()
            }
            if loadingPhotos { ToolProgressBar(label: "Adding them…", showsTime: false) }
            ForEach($entries) { $e in
                HStack(spacing: HandySpacing.s8) {
                    Image(systemName: icon(for: e.name)).foregroundStyle(HandyColor.accent).frame(width: 22)
                    VStack(alignment: .leading, spacing: 2) {
                        TextField(L("File name"), text: $e.name).font(HandyFont.body).lineLimit(1)
                            .accessibilityHint(L("Tap to rename this file inside the zip"))
                        Text((e.folder.isEmpty ? "" : e.folder + " · ") + AudioCompressView.size(e.bytes)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                    Spacer()
                    Button { entries.removeAll { $0.id == e.id } } label: {
                        Image(systemName: "xmark.circle.fill").foregroundStyle(HandyColor.textSecondary).frame(width: 36, height: 36)
                    }.buttonStyle(.plain).accessibilityLabel(L("Remove"))
                }
                .cardStyle(padding: HandySpacing.s8)
            }
            if !entries.isEmpty {
                Text("\(entries.count) \(entries.count == 1 ? L("file") : L("files")) · \(AudioCompressView.size(totalBytes))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                if photoCount > 0 {
                    VStack(alignment: .leading, spacing: 6) {
                        Toggle(L("Make photos smaller (good for email)"), isOn: $shrinkPhotos).tint(HandyColor.accent)
                        Toggle(L("Remove where photos were taken"), isOn: $stripPlaces).tint(HandyColor.accent)
                        Text(L("Applies to the photos in this zip only. Your originals don't change. Photos are saved as JPEG so they open everywhere."))
                            .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }
                    .font(HandyFont.caption)
                    .cardStyle(padding: HandySpacing.s12)
                }
                if let note = ZipPrep.emailNote(bytes: totalBytes, hasPhotos: photoCount > 0), !shrinkPhotos {
                    Label(L(note), systemImage: "envelope.badge").font(HandyFont.micro).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true)
                }
                Text(L("Zip name")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                TextField(L("Zip name"), text: $archiveName).textFieldStyle(.handy)
                if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
                Button { run() } label: {
                    Label(L("Make zip"), systemImage: "doc.zipper").frame(maxWidth: .infinity)
                }.primaryButton().disabled(working || loadingPhotos)
                if working { ToolProgressBar(value: progress, label: "Packing…"); StopJob { stop() } }
                Button(L("Clear all")) { entries = []; errorText = nil }.textButton().font(HandyFont.caption)
                    .frame(maxWidth: .infinity)
            } else if let e = errorText {
                Text(L(e)).font(HandyFont.caption).foregroundStyle(HandyColor.danger)
            }
        }
    }

    private func result(_ url: URL) -> some View {
        VStack(spacing: HandySpacing.s8) {
            Label("\(url.lastPathComponent) — \(resultCount) \(resultCount == 1 ? L("file") : L("files")), \(AudioCompressView.size(resultBytes))",
                  systemImage: "checkmark.circle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.success)
                .frame(maxWidth: .infinity, alignment: .leading)
            if resultBytes < totalBytes {
                Text("\(L("Packed")) \(AudioCompressView.size(totalBytes)) → \(AudioCompressView.size(resultBytes))")
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                Text(L("Photos and videos are already compressed, so the zip is about the same size — it's one tidy file to send."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            if let note = ZipPrep.emailNote(bytes: resultBytes) {
                Label(L(note), systemImage: "envelope.badge").font(HandyFont.micro).foregroundStyle(HandyColor.amber)
                    .frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true)
            } else {
                Label(L("Small enough to email."), systemImage: "envelope").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            KeepShare(url, lead: .share, tool: "Zip files")
            Button(L("Back to the files")) { resultURL = nil; progress = 0 }.textButton().font(HandyFont.caption)
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    // MARK: - Actions

    private func addFiles(_ urls: [URL]) {
        guard !urls.isEmpty else { return }
        errorText = nil; loadingPhotos = true
        Task {
            let (added, failed) = await offMain { Self.gather(urls) }
            entries += added; loadingPhotos = false
            if failed > 0 { errorText = String(format: L("%d files couldn't be opened."), failed) }
            if archiveName == "Files", urls.count == 1, let f = added.first?.folder.split(separator: "/").first { archiveName = String(f) }
        }
    }

    /// Files as they are, and everything inside a folder with the folder's own order kept.
    nonisolated static func gather(_ urls: [URL]) -> (added: [Entry], failed: Int) {
        var added: [Entry] = [], failed = 0
        func take(_ url: URL, _ folder: String) {
            let local = FileManager.default.temporaryDirectory.appendingPathComponent("zin-\(UUID().uuidString)")
            guard (try? FileManager.default.copyItem(at: url, to: local)) != nil else { failed += 1; return }
            // Clean the shown name: a downloaded file keeps its web-encoded name (Jay%2520Final%2520Song…), and the
            // Audio tool already tidies these same files this way, so the Zip list matches it. (The editable field lets
            // the person change it; the zip stores whatever shows.)
            added.append(Entry(name: folder.isEmpty ? AudioIntake.cleanName(url.lastPathComponent) : url.lastPathComponent, url: local, bytes: (try? local.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0, folder: folder))
        }
        for url in urls {
            let access = url.startAccessingSecurityScopedResource()
            defer { if access { url.stopAccessingSecurityScopedResource() } }
            guard (try? url.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) == true else { take(url, ""); continue }
            let root = url.standardizedFileURL.resolvingSymlinksInPath().pathComponents.dropLast().count
            let all = (FileManager.default.enumerator(at: url, includingPropertiesForKeys: [.isRegularFileKey], options: [.skipsHiddenFiles])?.compactMap { $0 as? URL } ?? []).sorted { $0.path.localizedStandardCompare($1.path) == .orderedAscending }
            for f in all.prefix(5000) where (try? f.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true {
                take(f, f.standardizedFileURL.resolvingSymlinksInPath().pathComponents.dropFirst(root).dropLast().joined(separator: "/"))
            }
        }
        return (added, failed)
    }

    private func addPhotos(_ items: [PhotosPickerItem]) {
        guard !items.isEmpty else { return }
        loadingPhotos = true; errorText = nil
        let start = entries.count
        Task {
            var added: [Entry] = []
            for (i, item) in items.enumerated() {
                guard let data = await item.loadData() else { continue }
                let ext = item.supportedContentTypes.first?.preferredFilenameExtension ?? "jpg"
                let local = FileManager.default.temporaryDirectory.appendingPathComponent("zin-\(UUID().uuidString)")
                guard (try? data.write(to: local)) != nil else { continue }
                added.append(Entry(name: "Photo \(start + i + 1).\(ext)", url: local, bytes: data.count))
            }
            await MainActor.run {
                entries += added
                if added.count < items.count { errorText = "Some photos couldn't be added." }
                photoPicks = []
                loadingPhotos = false
            }
        }
    }

    /// Stop: the page is free at once and what was picked stays; the stopped job's result is nobody's.
    private func stop() { runTask?.cancel(); runTask = nil; working = false; progress = 0; HandyHaptics.light() }

    private func run() {
        guard !entries.isEmpty else { return }
        working = true; errorText = nil; progress = 0
        let list = entries
        let clean = archiveName.components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "-")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let name = clean.isEmpty ? "Files" : String(clean.prefix(60))
        let shrink = shrinkPhotos, strip = stripPlaces
        runTask = Task { @MainActor in
            let out: Result<URL, ZipWriter.Failure> = await offMain {
                var files: [(name: String, url: URL)] = [], made: [URL] = []
                defer { made.forEach { try? FileManager.default.removeItem(at: $0) } }
                for e in list {
                    if Task.isCancelled { return .failure(.cannotWrite) }
                    let fileName = e.name.trimmingCharacters(in: .whitespaces).isEmpty ? "File" : e.name
                    // Photos: smaller and/or without location, when asked. Anything unreadable stays as it was.
                    let smaller: URL? = autoreleasepool {
                        guard shrink || strip, ZipPrep.isPhoto(fileName), let d = try? Data(contentsOf: e.url), let p = ZipPrep.prepared(d, shrink: shrink) else { return nil }
                        let u = FileManager.default.temporaryDirectory.appendingPathComponent("zph-\(UUID().uuidString)")
                        return (try? p.write(to: u)) != nil ? u : nil
                    }
                    let place = e.folder.isEmpty ? "" : e.folder + "/", flat = fileName.replacingOccurrences(of: "/", with: "-")
                    if let smaller { files.append((place + ZipPrep.jpegName(flat), smaller)); made.append(smaller) } else { files.append((place + flat, e.url)) }
                }
                let url = ResultFile.spot("\(name).zip")
                if let f = ZipWriter.write(files, to: url, folders: true, progress: { p in Task { @MainActor in progress = p } }) {
                    try? FileManager.default.removeItem(at: url); return .failure(f)
                }
                return .success(url)
            }
            if Task.isCancelled { if case .success(let u) = out { try? FileManager.default.removeItem(at: u) }; return }
            working = false
            switch out {
            case .failure(let f): errorText = f.message
            case .success(let url):
                // Check the REAL zip by reading it back with the same reader Unzip uses.
                let count = await Task.detached { Given.Zip.names(in: url).count }.value
                guard count == list.count else { errorText = "The zip didn't check out — try again."; return }
                resultCount = count
                resultBytes = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
                resultURL = url
                HandyHaptics.success()
            }
        }
    }

    private func icon(for name: String) -> String {
        guard let t = UTType(filenameExtension: (name as NSString).pathExtension) else { return "doc" }
        if t.conforms(to: .image) { return "photo" }
        if t.conforms(to: .movie) { return "film" }
        if t.conforms(to: .audio) { return "waveform" }
        if t.conforms(to: .pdf) { return "doc.richtext" }
        return "doc"
    }
}

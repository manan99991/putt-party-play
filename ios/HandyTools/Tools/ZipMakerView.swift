import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// Make a Zip — pick files and/or photos, name the archive, and get one .zip to send. Shows each file
/// and the total, live progress while packing, then checks the REAL zip by reading it back (file count
/// and size) before Save or Share. Opens anywhere: Files, Windows, Mac, Gmail. On device.
struct ZipMakerView: View {
    struct Entry: Identifiable, Sendable { let id = UUID(); var name: String; let url: URL; let bytes: Int; var folder: String? }      // folder: added as part of this folder; its name is then the path in it

    @State private var entries: [Entry] = []
    @State private var archiveName = "Files"
    @State private var photoPicks: [PhotosPickerItem] = []
    @State private var loadingPhotos = false
    @State private var progress: Double = 0
    @State private var working = false
    @State private var runTask: Task<Void, Never>?
    @State private var resultURL: URL?
    @State private var results: [URL] = []
    @State private var inParts = false
    @State private var placeNote: String?
    @State private var resultBytes = 0
    @State private var resultCount = 0
    @State private var errorText: String?
    @State private var showFiles = false
    @State private var shrinkPhotos = false
    @State private var stripPlaces = true

    private var photoCount: Int { entries.filter { ZipPrep.isPhoto($0.name) }.count }
    private var placeCount: Int { entries.filter { ZipPrep.isPhoto($0.name) || ZipPrep.isVideo($0.name) }.count }
    private var folders: [String] { var seen = Set<String>(); return entries.compactMap(\.folder).filter { seen.insert($0).inserted } }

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
        .asksBeforeLeaving(!entries.isEmpty, change: entries.count)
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
                Text(L("Add files, folders or photos. Tenzy packs them into one .zip that opens on any phone or computer."))
                    .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
            }
            HStack(spacing: HandySpacing.s8) {
                Button { showFiles = true } label: {
                    Label(L("Files or folders"), systemImage: "folder").lineLimit(1).minimumScaleFactor(0.8).frame(maxWidth: .infinity)
                }.secondaryButton()
                TenzyPhotosPicker(selection: $photoPicks, maxSelectionCount: 100, matching: .any(of: [.images, .videos])) {
                    Label(L("Add photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
                }.secondaryButton().accessibilityIdentifier("zip-photos")
            }
            if loadingPhotos { ToolProgressBar(label: "Adding photos…", showsTime: false) }
            ForEach(folders, id: \.self) { f in folderRow(f) }
            ForEach($entries) { $e in if e.folder == nil {
                HStack(spacing: HandySpacing.s8) {
                    Image(systemName: icon(for: e.name)).foregroundStyle(HandyColor.accent).frame(width: 22)
                    VStack(alignment: .leading, spacing: 2) {
                        TextField(L("File name"), text: $e.name).font(HandyFont.body).lineLimit(1)
                            .accessibilityHint(L("Tap to rename this file inside the zip"))
                        Text(AudioCompressView.size(e.bytes)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                    Spacer()
                    Button { entries.removeAll { $0.id == e.id } } label: {
                        Image(systemName: "xmark.circle.fill").foregroundStyle(HandyColor.textSecondary).frame(width: 36, height: 36)
                    }.buttonStyle(.plain).accessibilityLabel(L("Remove"))
                }
                .cardStyle(padding: HandySpacing.s8)
            } }
            if !entries.isEmpty {
                Text("\(entries.count) \(entries.count == 1 ? L("file") : L("files")) · \(AudioCompressView.size(totalBytes))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                if placeCount > 0 {
                    VStack(alignment: .leading, spacing: 6) {
                        Toggle(L("Remove where photos and videos were taken"), isOn: $stripPlaces).tint(HandyColor.accent)
                        if photoCount > 0 { Toggle(L("Make photos smaller (good for email)"), isOn: $shrinkPhotos).tint(HandyColor.accent) }
                        Text(L(shrinkPhotos ? "The smaller photos are JPEGs. Your originals don't change." : "Only the place is taken out. The pictures stay exactly as they are."))
                            .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }
                    .font(HandyFont.caption)
                    .cardStyle(padding: HandySpacing.s12)
                }
                if totalBytes > ZipPrep.mailPart, entries.count > 1 {
                    VStack(alignment: .leading, spacing: 4) {
                        Toggle(L("Several zips, each small enough to email"), isOn: $inParts).tint(HandyColor.accent).font(HandyFont.caption).accessibilityIdentifier("zip-parts")
                        Text(L("One zip this big won't go by email. As several they do, or send one through iCloud or Drive.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }.cardStyle(padding: HandySpacing.s12)
                } else if let note = ZipPrep.emailNote(bytes: totalBytes, hasPhotos: photoCount > 0), !shrinkPhotos {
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

    private func folderRow(_ f: String) -> some View {
        let mine = entries.filter { $0.folder == f }
        return HStack(spacing: HandySpacing.s8) {
            Image(systemName: "folder.fill").foregroundStyle(HandyColor.accent).frame(width: 22)
            VStack(alignment: .leading, spacing: 2) {
                Text(f).font(HandyFont.body).lineLimit(1)
                Text("\(mine.count) \(L("files")) · \(AudioCompressView.size(mine.reduce(0) { $0 + $1.bytes }))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
            Spacer()
            Button { entries.removeAll { $0.folder == f } } label: {
                Image(systemName: "xmark.circle.fill").foregroundStyle(HandyColor.textSecondary).frame(width: 36, height: 36)
            }.buttonStyle(.plain).accessibilityLabel(L("Remove"))
        }.cardStyle(padding: HandySpacing.s8)
    }

    private func result(_ url: URL) -> some View {
        VStack(spacing: HandySpacing.s8) {
            if results.count > 1 {
                Label(LF("%d zips, each small enough to email. Every file is in one of them.", results.count), systemImage: "checkmark.circle.fill")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.success).frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true)
                ForEach(results, id: \.self) { u in Text("\(u.lastPathComponent) · \(AudioCompressView.size(ZipMakerView.bytes(u)))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading) }
            } else {
            Label("\(url.lastPathComponent) — \(resultCount) \(resultCount == 1 ? L("file") : L("files")), \(AudioCompressView.size(resultBytes))",
                  systemImage: "checkmark.circle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.success)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            if let placeNote { Text(placeNote).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true) }
            if resultBytes < totalBytes {
                Text("\(L("Packed")) \(AudioCompressView.size(totalBytes)) → \(AudioCompressView.size(resultBytes))")
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                Text(L("Photos and videos are already compressed, so the zip is about the same size — it's one tidy file to send."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            if results.count > 1 { EmptyView() } else if let note = ZipPrep.emailNote(bytes: resultBytes) {
                Label(L(note), systemImage: "envelope.badge").font(HandyFont.micro).foregroundStyle(HandyColor.amber)
                    .frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true)
            } else {
                Label(L("Small enough to email."), systemImage: "envelope").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            KeepShare((results.count > 1 ? results : [url]).map(KeepItem.file), lead: .share, tool: "Zip files")
            Button(L("Back to the files")) { resultURL = nil; results = []; progress = 0 }.textButton().font(HandyFont.caption)
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    // MARK: - Actions

    nonisolated static func bytes(_ u: URL) -> Int { ((try? FileManager.default.attributesOfItem(atPath: u.path)[.size]) as? NSNumber)?.intValue ?? 0 }

    /// Files as they are, folders with everything in them. Copied off the main thread: a folder can hold a lot.
    private func addFiles(_ urls: [URL]) {
        guard !urls.isEmpty else { return }
        errorText = nil; loadingPhotos = true
        Task { @MainActor in
            let (new, failed) = await offMain { Self.taken(urls) }
            loadingPhotos = false; entries += new
            if archiveName == "Files", let f = new.compactMap(\.folder).first { archiveName = f }
            if failed > 0 { errorText = LF("%d couldn't be opened, or had nothing in it. The rest is in the list.", failed) }
        }
    }
    nonisolated static func taken(_ urls: [URL]) -> ([Entry], Int) {
        var out: [Entry] = [], failed = 0
        func take(_ u: URL, _ name: String, _ folder: String?) {
            let local = FileManager.default.temporaryDirectory.appendingPathComponent("zin-\(UUID().uuidString)")
            guard (try? FileManager.default.copyItem(at: u, to: local)) != nil else { failed += 1; return }
            out.append(Entry(name: name, url: local, bytes: bytes(local), folder: folder))
        }
        for url in urls {
            let access = url.startAccessingSecurityScopedResource()
            defer { if access { url.stopAccessingSecurityScopedResource() } }
            if (try? url.resourceValues(forKeys: [.isDirectoryKey]))?.isDirectory == true {
                let inside = ZipPrep.files(in: url)
                if inside.isEmpty { failed += 1 }
                for f in inside { take(f.url, f.path, url.lastPathComponent) }
            // Clean the shown name: a downloaded file keeps its web-encoded name (Jay%2520Final%2520Song…), tidied the way the Audio tools do.
            } else { take(url, AudioIntake.cleanName(url.lastPathComponent), nil) }
        }
        return (out, failed)
    }

    private func addPhotos(_ items: [PhotosPickerItem]) {
        guard !items.isEmpty else { return }
        loadingPhotos = true; errorText = nil
        let start = entries.count
        Task {
            var added: [Entry] = []
            for (i, item) in items.enumerated() {
                let type = item.supportedContentTypes.first, ext = type?.preferredFilenameExtension ?? "jpg", film = type?.conforms(to: .movie) == true
                let local = FileManager.default.temporaryDirectory.appendingPathComponent("zin-\(UUID().uuidString)")
                // A video goes over as a file: a long one doesn't fit in memory.
                if film, let v = try? await item.loadTransferable(type: ZipFilm.self) { guard (try? FileManager.default.moveItem(at: v.url, to: local)) != nil else { continue } }
                else { guard let data = await item.loadData(), (try? data.write(to: local)) != nil else { continue } }
                added.append(Entry(name: "\(L(film ? "Video" : "Photo")) \(start + i + 1).\(ext)", url: local, bytes: Self.bytes(local)))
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
        let shrink = shrinkPhotos, strip = stripPlaces, many = inParts && totalBytes > ZipPrep.mailPart && list.count > 1
        placeNote = nil
        let tell: @Sendable (Double) -> Void = { p in Task { @MainActor in progress = p } }
        runTask = Task { @MainActor in
            let out: Result<Packed, ZipWriter.Failure> = await offMain { Self.pack(list, name: name, shrink: shrink, strip: strip, inParts: many, progress: tell) }
            if Task.isCancelled { if case .success(let p) = out { p.urls.forEach { try? FileManager.default.removeItem(at: $0) } }; return }
            working = false
            switch out {
            case .failure(let f): errorText = f.message
            case .success(let p):
                guard p.count == list.count, let first = p.urls.first else { errorText = "The zip didn't check out — try again."; return }
                resultCount = p.count; results = p.urls; resultBytes = p.urls.reduce(0) { $0 + Self.bytes($1) }
                placeNote = p.kept > 0 ? LF("%d still say where they were taken: that kind of file can't be changed without making it again.", p.kept)
                    : p.places > 0 ? LF("The place was taken out of %d. The pictures themselves weren't touched.", p.places) : nil
                resultURL = first
                HandyHaptics.success()
            }
        }
    }

    struct Packed: Sendable { var urls: [URL] = []; var count = 0; var places = 0; var kept = 0 }      // count: files read back from the finished zips

    /// Everything but the screen: photos made ready, shared out when asked, packed, and read back.
    nonisolated static func pack(_ list: [Entry], name: String, shrink: Bool, strip: Bool, inParts: Bool, limit: Int = ZipPrep.mailPart, progress: @escaping @Sendable (Double) -> Void = { _ in }) -> Result<Packed, ZipWriter.Failure> {
        var files: [(name: String, url: URL)] = [], made: [URL] = [], out = Packed()
        defer { made.forEach { try? FileManager.default.removeItem(at: $0) } }
        for e in list {
            if Task.isCancelled { return .failure(.cannotWrite) }
            let fileName = e.name.trimmingCharacters(in: .whitespaces).isEmpty ? "File" : e.name, photo = ZipPrep.isPhoto(fileName), film = ZipPrep.isVideo(fileName)
            let u = FileManager.default.temporaryDirectory.appendingPathComponent("zph-\(UUID().uuidString)")
            // Smaller, when asked: made again as a JPEG, which has no place in it.
            if shrink, photo {
                let ok = autoreleasepool { () -> Bool in guard let d = try? Data(contentsOf: e.url), let p = ZipPrep.prepared(d, shrink: true) else { return false }; return (try? p.write(to: u)) != nil }
                if ok {
                    let dir = (fileName as NSString).deletingLastPathComponent
                    files.append(((dir.isEmpty ? "" : dir + "/") + ZipPrep.jpegName((fileName as NSString).lastPathComponent), u)); made.append(u); continue
                }
            }
            if strip, photo || film, (try? FileManager.default.copyItem(at: e.url, to: u)) != nil {
                made.append(u)
                let did = autoreleasepool { PlaceStrip.strip(u, isVideo: film) }
                if did == .done { out.places += 1; files.append((fileName, u)); continue }
                if did == .failed { out.kept += 1 }
            }
            files.append((fileName, e.url))
        }
        let groups = inParts ? ZipPrep.parts(files.map { bytes($0.url) }, limit: limit) : [Array(files.indices)], inFolders = list.contains { $0.folder != nil }
        for (n, g) in groups.enumerated() {
            let url = ResultFile.spot(groups.count > 1 ? "\(name) \(n + 1) of \(groups.count).zip" : "\(name).zip")
            if let f = ZipWriter.write(g.map { files[$0] }, to: url, folders: inFolders, progress: { p in progress((Double(n) + p) / Double(groups.count)) }) {
                (out.urls + [url]).forEach { try? FileManager.default.removeItem(at: $0) }; return .failure(f)
            }
            // The REAL zip, read back with the same reader Unzip uses.
            out.urls.append(url); out.count += Given.Zip.names(in: url).count
        }
        return .success(out)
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

/// A video from Photos handed over as a file.
private struct ZipFilm: Transferable {
    let url: URL
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { SentTransferredFile($0.url) } importing: { got in
            let to = FileManager.default.temporaryDirectory.appendingPathComponent("zfm-\(UUID().uuidString)")
            try FileManager.default.copyItem(at: got.file, to: to)
            return ZipFilm(url: to)
        }
    }
}

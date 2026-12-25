import SwiftUI
import QuickLook
import AVFoundation

/// One finished run, kept so a result isn't lost when its screen is closed.
struct HistoryItem: Codable, Identifiable, Equatable {
    var id: String
    var tool: String
    var when: Date
    /// File names inside the history folder. Empty for a text result.
    var files: [String] = []
    var text: String?
    /// The result was too big to keep a copy of. Its entry stays, so an alert that leads here never leads to nothing.
    var tooBig: Bool?
}

/// The last results your tools made. Kept on this phone only, in the app's own folder; the oldest drop off after
/// twenty, and Clear removes them all.
enum RunHistory {
    static let limit = 20
    /// A result bigger than this is not kept (a long video would fill the phone); it is still shown and shared as usual.
    static let biggest = 150 * 1_048_576

    private static var folder: URL {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("History", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }
    /// Results are added from the background, and several can finish at once: without this one overwrote the other's entry.
    private static let lock = NSRecursiveLock()
    private static var index: URL { folder.appendingPathComponent("index.json") }

    /// For views: the list can hold long texts, so it's read off the main thread.
    static func load() async -> [HistoryItem] { await Task.detached(priority: .userInitiated) { all() }.value }
    static func all() -> [HistoryItem] {
        guard let d = try? Data(contentsOf: index), let items = try? SafeList.decode([HistoryItem].self, from: d) else { return [] }
        return items
    }
    private static func save(_ items: [HistoryItem]) {
        if let d = try? JSONEncoder().encode(items) { try? d.write(to: index, options: .atomic) }
    }
    static func url(_ item: HistoryItem, _ file: String) -> URL { folder.appendingPathComponent(item.id, isDirectory: true).appendingPathComponent(file) }
    static func urls(_ item: HistoryItem) -> [URL] { item.files.map { url(item, $0) }.filter { FileManager.default.fileExists(atPath: $0.path) } }

    /// The newest first, at most `limit`, and the last one of every tool whatever its age: a finished result waits until it's cleared.
    static func kept(_ items: [HistoryItem], limit: Int = limit) -> [HistoryItem] {
        guard limit > 0 else { return [] }
        var tools = Set<String>()
        return items.sorted { $0.when > $1.when }.enumerated().filter { i, x in tools.insert(x.tool).inserted || i < limit }.map(\.element)
    }

    /// Keeps a copy of what a run made. Never fails the run: anything that can't be copied is simply not kept.
    static func add(_ box: Outbox, tool: String) {
        lock.lock(); defer { lock.unlock() }
        var item = HistoryItem(id: UUID().uuidString, tool: tool.isEmpty ? "Tool" : tool, when: Date())
        let home = folder.appendingPathComponent(item.id, isDirectory: true)
        var total = 0
        for src in box.files {
            let size = (try? src.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0
            guard total + size <= biggest else { item.tooBig = true; continue }
            try? FileManager.default.createDirectory(at: home, withIntermediateDirectories: true)
            // Two results can share a name (the same photo name from two folders); the second is numbered, not dropped.
            var name = src.lastPathComponent, n = 2
            while item.files.contains(name) {
                let base = (src.lastPathComponent as NSString).deletingPathExtension, ext = src.pathExtension
                name = "\(base) \(n)" + (ext.isEmpty ? "" : ".\(ext)"); n += 1
            }
            if (try? FileManager.default.copyItem(at: src, to: home.appendingPathComponent(name))) != nil { item.files.append(name); total += size }
        }
        if let t = box.text?.trimmingCharacters(in: .whitespacesAndNewlines), !t.isEmpty { item.text = String(t.prefix(1_000_000)) }
        guard !item.files.isEmpty || item.text != nil || item.tooBig == true else { return }
        let before = all()
        let now = kept(before + [item])
        for gone in before where !now.contains(where: { $0.id == gone.id }) { try? FileManager.default.removeItem(at: folder.appendingPathComponent(gone.id)) }
        save(now)
    }

    static func remove(_ item: HistoryItem) {
        lock.lock(); defer { lock.unlock() }
        bin(item)
        save(all().filter { $0.id != item.id })
    }
    static func clear() {
        lock.lock(); defer { lock.unlock() }
        for i in all() { bin(i) }
        save([])
    }
    /// Into Recently deleted with its files (a result dropped off the end after twenty is not a delete).
    private static func bin(_ item: HistoryItem) {
        AppBin.keep(.result, title: item.tool, item: item, files: item.files.map { url(item, $0) })
        try? FileManager.default.removeItem(at: folder.appendingPathComponent(item.id))
    }
    /// From Recently deleted (its files are already back in its folder).
    static func restore(_ item: HistoryItem) {
        lock.lock(); defer { lock.unlock() }
        var items = all()
        guard !items.contains(where: { $0.id == item.id }) else { return }
        items.append(item); items.sort { $0.when > $1.when }
        save(items)
    }

    /// "3 files · 2.1 MB", "Photo · 640 KB" or the first words of a text result.
    static func summary(_ item: HistoryItem) -> String {
        let found = urls(item)
        if found.isEmpty, item.text == nil, item.tooBig == true { return L("Too big to keep a copy here. It's where you saved or sent it.") }
        if found.isEmpty { return String((item.text ?? "").replacingOccurrences(of: "\n", with: " ").prefix(80)) }
        let bytes = found.reduce(0) { $0 + ((try? $1.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0) }
        let what = found.count == 1 ? found[0].pathExtension.uppercased() : "\(found.count) files"
        return what + " · " + SizeTarget.format(bytes)
    }
}

/// Recent results: open one again to share or copy it, remove one, or clear them all.
struct HistoryView: View {
    @State private var items: [HistoryItem] = []
    @State private var loaded = false
    @State private var clearing = false
    /// The result opened in Quick Look (tap its picture).
    @State private var preview: URL?
    /// A text result opened to read in full.
    @State private var reading: HistoryItem?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                Text(L("The last \(RunHistory.limit) things your tools made. They stay on this phone until you clear them."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                if items.isEmpty, loaded {
                    Text(L("Nothing yet. Run a tool and its result appears here.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).cardStyle()
                }
                ForEach(items) { item in card(item) }
            }.padding(HandySpacing.gutter)
        }
        .background(Ground())
        .task { items = await RunHistory.load(); loaded = true }
        .quickLookPreview($preview)
        .sheet(item: $reading) { item in
            NavigationStack {
                ScrollView { Text(item.text ?? "").font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading).padding(HandySpacing.gutter) }
                    .background(Ground())
                    .navigationTitle(item.tool).navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { reading = nil } } }
            }
        }
        .navigationTitle(L("Recent results")).navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } }
            ToolbarItem(placement: .cancellationAction) { if !items.isEmpty { Button(L("Clear")) { clearing = true }.accessibilityIdentifier("history-clear") } }
        }
        .confirmationDialog(L("Clear every recent result?"), isPresented: $clearing, titleVisibility: .visible) {
            Button(L("Clear them all"), role: .destructive) { RunHistory.clear(); items = [] }
            Button(L("Keep them"), role: .cancel) {}
        } message: { Text(L("They are removed from this phone. Anything you already saved or sent is not touched.")) }
    }

    private func card(_ item: HistoryItem) -> some View {
        let urls = RunHistory.urls(item)
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack(alignment: .top, spacing: HandySpacing.s12) {
                // 11 Dec, Manan's iPhone: videos, sounds and PDFs had no picture and nothing opened them. Every result has
                // one now, and a tap plays or shows it.
                if let first = urls.first {
                    Button { preview = first } label: {
                        HistoryThumb(url: first).frame(width: 56, height: 56).clipShape(RoundedRectangle(cornerRadius: 10)).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain).accessibilityLabel(L("Open it"))
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(item.tool).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                    Text(item.when.formatted(date: .abbreviated, time: .shortened)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    Text(RunHistory.summary(item)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
                }
                Spacer(minLength: 0)
            }
            HStack(spacing: HandySpacing.s8) {
                if !urls.isEmpty {
                    ShareButton(items: urls) { Label(L("Save or share"), systemImage: "square.and.arrow.up") }.shareTarget().font(HandyFont.caption)
                } else if let t = item.text {
                    Button { reading = item } label: { Label(L("Open it"), systemImage: "doc.text") }.font(HandyFont.caption).accessibilityIdentifier("history-read")
                    ShareButton(item: t) { Label(L("Share"), systemImage: "square.and.arrow.up") }.shareTarget().font(HandyFont.caption)
                    Button { Copier.copy(t) } label: { Label(L("Copy"), systemImage: "doc.on.doc") }.font(HandyFont.caption)
                }
                Spacer()
                Button(role: .destructive) { RunHistory.remove(item); items = RunHistory.all() } label: { Label(L("Remove"), systemImage: "trash") }.font(HandyFont.caption)
            }
        }.cardStyle(padding: HandySpacing.s12)
    }
}

/// A tool as a QR code and a link, to hand to someone else. Shown only once the link page is live (`ToolLink.live`).
struct ToolLinkSheet: View {
    let chain: Chain
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let link = ToolLink.link(for: chain)
        return ScrollView {
            VStack(spacing: HandySpacing.s16) {
                Text(chain.name).font(HandyFont.title)
                if let link, let code = ChainText.qr(link) {
                    Image(uiImage: code).interpolation(.none).resizable().scaledToFit().frame(maxWidth: 260).padding(HandySpacing.s12).background(Color.white, in: RoundedRectangle(cornerRadius: 16))
                        .accessibilityLabel(L("QR code for this tool"))
                    Text(L("Point another phone's camera at this, or send the link. It opens the tool in Tenzy.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
                    ShareButton(item: link) { Label(L("Send the link"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.primaryButton()
                } else {
                    Text(L("This tool is too big to fit in a QR code. Use Copy to share instead.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                    if let link { ShareButton(item: link) { Label(L("Send the link"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.primaryButton() }
                }
                Text(L("The link holds the steps only: no names, addresses, passwords or words you typed.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
                // The one exception, said out loud: the word a step looks for is part of what the step does.
                let looked = chain.steps.compactMap(\.only).filter { $0.test == .says && !$0.isBlank }.map { "\u{201C}\($0.value)\u{201D}" }
                if !looked.isEmpty {
                    Text(String(format: L("It does hold what your “only if” looks for: %@."), ListFormatter.localizedString(byJoining: looked))).font(HandyFont.caption).foregroundStyle(HandyColor.accent).multilineTextAlignment(.center)
                }
            }.padding(HandySpacing.gutter)
        }
        .background(Ground())
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
    }
}


/// 4 Dec ("the app should never freeze"): each history card used to decode its full-size photo on the main thread,
/// every time the list redrew. The thumbnail is now read at 56 pt from the file, in the background, once.
private struct HistoryThumb: View {
    let url: URL
    @State private var img: UIImage?
    private var ext: String { url.pathExtension.lowercased() }
    private var isVideo: Bool { ["mp4", "mov", "m4v"].contains(ext) }
    private var symbol: String {
        ["m4a", "wav", "aif", "aiff", "caf", "mp3", "aac", "m4r"].contains(ext) ? "waveform"
            : ext == "pdf" ? "doc.richtext" : ["zip"].contains(ext) ? "doc.zipper" : "doc"
    }
    var body: some View {
        ZStack {
            HandyColor.surface
            if let img { Image(uiImage: img).resizable().scaledToFill() }
            else if !isVideo, !["jpg", "jpeg", "png", "gif", "heic"].contains(ext) {
                Image(systemName: symbol).font(.nunito(size: 22, weight: .semibold)).foregroundStyle(HandyColor.accent)
            }
            if isVideo { Image(systemName: "play.circle.fill").font(.nunito(size: 20)).foregroundStyle(.white).shadow(radius: 2) }
        }
        .task(id: url) {
            let u = url, video = isVideo
            if video {
                let g = AVAssetImageGenerator(asset: AVURLAsset(url: u))
                g.appliesPreferredTrackTransform = true
                g.maximumSize = CGSize(width: 168, height: 168)
                if let cg = try? await g.image(at: CMTime(seconds: 0.5, preferredTimescale: 600)).image { img = UIImage(cgImage: cg) }
                return
            }
            guard ["jpg", "jpeg", "png", "gif", "heic"].contains(u.pathExtension.lowercased()) else { return }
            img = await Task.detached(priority: .utility) { () -> UIImage? in
                guard let data = try? Data(contentsOf: u) else { return nil }
                return UIImage.downsampled(data, maxDimension: 168)
            }.value
        }
    }
}

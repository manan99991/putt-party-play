import QuickLookThumbnailing
import QuickLook
import SwiftUI
import UIKit
import ImageIO
import UniformTypeIdentifiers
import UserNotifications

/// One shared item's outcome.
struct ShareResult: Identifiable {
    let id = UUID()
    let n: Int
    var url: URL?
    var text: String?
    var note: String?
    /// Something to know about a result that did come out (nothing had to be hidden).
    var caution: String?
    /// "48 MB → 9 MB"
    var detail: String?
}

@MainActor
final class ShareModel: ObservableObject {
    enum Phase: Equatable { case loading, pick, running(String), done, saved, nothing, files, handedOff(alerted: Bool) }

    @Published var phase: Phase = .loading
    @Published var tools: [Chain] = []
    @Published var results: [ShareResult] = []
    @Published var copied = false
    /// The tool that was run, so its own ending (email it, message it) can be offered on the result screen.
    @Published private(set) var ran: Chain?

    /// Shared photos are copied to a private folder and opened one at a time, so a batch never sits in memory together.
    private(set) var photos: [URL] = []
    /// Shared PDFs, copied the same way. A share is photos, or PDFs, or text; never a mix.
    private(set) var pdfs: [URL] = []
    private(set) var text: String?
    /// 14 Dec: any other file (a video, a recording, a document, a ZIP, a kind Tenzy doesn't know) — or a mix. Shown here
    /// (Open previews each one), and handed to Tenzy, which opens straight on its file page with every tool for it.
    private(set) var others: [URL] = []
    var finish: () -> Void = {}
    var shareOn: ([Any]) -> Void = { _ in }

    private let dir: URL = {
        let d = FileManager.default.temporaryDirectory.appendingPathComponent("tenzy-share-\(UUID().uuidString)")
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }()

    var isText: Bool { photos.isEmpty && pdfs.isEmpty && others.isEmpty }
    /// The files this share would hand to Tenzy.
    var handOver: [URL] { !others.isEmpty ? others : (!photos.isEmpty ? photos : pdfs) }
    /// What each result is called in the list.
    var noun: String { !others.isEmpty ? "Video" : pdfs.isEmpty ? "Photo" : "PDF" }
    var summary: String {
        if !photos.isEmpty { return photos.count == 1 ? "1 photo" : "\(photos.count) photos" }
        if !pdfs.isEmpty { return pdfs.count == 1 ? "1 PDF" : "\(pdfs.count) PDFs" }
        return text ?? ""
    }

    func load(_ providers: [NSItemProvider], typedText: String?) async {
        var n = 0
        // A video, a recording, a document, a ZIP or anything else — alone or mixed with photos or PDFs: every file is
        // kept as it is, and the whole share goes to the file page (14 Dec: a shared video used to hit a dead end here).
        let isOther: (NSItemProvider) -> Bool = { p in
            !p.hasItemConformingToTypeIdentifier(UTType.image.identifier) && !p.hasItemConformingToTypeIdentifier(UTType.pdf.identifier)
                && (p.hasItemConformingToTypeIdentifier(UTType.data.identifier) || p.hasItemConformingToTypeIdentifier(UTType.fileURL.identifier))
                && !p.hasItemConformingToTypeIdentifier(UTType.plainText.identifier)
        }
        // Photos and PDFs together go the same way, every one of them (23 Dec: the PDFs were left behind without a word).
        let pictures = providers.contains { $0.hasItemConformingToTypeIdentifier(UTType.image.identifier) }
        let papers = providers.contains { $0.hasItemConformingToTypeIdentifier(UTType.pdf.identifier) && !$0.hasItemConformingToTypeIdentifier(UTType.image.identifier) }
        if providers.contains(where: isOther) || (pictures && papers) {
            for p in providers where p.hasItemConformingToTypeIdentifier(UTType.data.identifier) || p.hasItemConformingToTypeIdentifier(UTType.fileURL.identifier) {
                n += 1
                if let u = await ShareModel.copyAny(p, to: dir, n: n) { others.append(u) }
            }
            phase = others.isEmpty ? .nothing : .files
            return
        }
        for p in providers where p.hasItemConformingToTypeIdentifier(UTType.image.identifier) {
            n += 1
            if let u = await ShareModel.copyImage(p, to: dir, n: n) { photos.append(u) }
        }
        if photos.isEmpty {
            for p in providers where p.hasItemConformingToTypeIdentifier(UTType.pdf.identifier) {
                n += 1
                if let u = await ShareModel.copyFile(p, type: UTType.pdf, to: dir, name: "in-\(n).pdf") { pdfs.append(u) }
            }
            // iPhone gives a share sheet little memory. A long PDF goes to Tenzy itself, whole, instead of being cut off half way.
            if pdfs.contains(where: DocEngine.needsTheApp) { others = pdfs; pdfs = []; phase = .files; return }
        }
        if photos.isEmpty && pdfs.isEmpty {
            for p in providers {
                if p.hasItemConformingToTypeIdentifier(UTType.plainText.identifier),
                   let s = try? await p.loadItem(forTypeIdentifier: UTType.plainText.identifier) as? String { text = s; break }
                if p.hasItemConformingToTypeIdentifier(UTType.url.identifier),
                   let u = try? await p.loadItem(forTypeIdentifier: UTType.url.identifier) as? URL, !u.isFileURL { text = u.absoluteString; break }   // a file's own address is not a link
            }
            if text == nil { text = typedText }
        }
        if isText && (text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { phase = .nothing; return }
        tools = ChainStore.offers(for: isText ? .text : pdfs.isEmpty ? .image : .pdf, mine: ChainStore.load(), last: ChainStore.lastShared)
        phase = .pick
        if photos.count > 1 { lookForReceipts() }
        if n == 1 || isText { lookAtIt() }
    }

    /// "This looks like a receipt", only when it's sure, and the tools that fit it first: the same answer and the same order as Tenzy's own page.
    @Published private(set) var called: String?
    private func lookAtIt() {
        let photo = photos.first, pdf = pdfs.first, words = text
        Task { [weak self] in
            var look: WhatIsIt.Look?
            if let photo {
                let png = photo.pathExtension.lowercased() == "png" ? try? Data(contentsOf: photo, options: .mappedIfSafe) : nil
                look = await WhatIsItEyes.photo(Carried(v: { ShareModel.downsized(photo, maxPixel: 2000) }), png: png)
            } else if let pdf, let d = try? Data(contentsOf: pdf, options: .mappedIfSafe) { look = await WhatIsItEyes.pdf(d) }
            else if let words { var l = WhatIsIt.Look(type: WhatIsIt.link(words) ? .link : .text); l.text = String(words.prefix(20_000)); l.scam = ScamAnalyzer.analyze(String(words.prefix(4000))).verdict == .likelyScam; look = l }
            guard let look else { return }
            let a = await OffPool.run { WhatIsIt.decide(look) }
            guard let self, self.phase == .pick else { return }
            let place = Dictionary(WhatIsItJobs.jobs(a).enumerated().map { ($1, $0) }, uniquingKeysWith: min)
            if a.sure, let s = a.subject { self.called = LF("This looks like %@", L(WhatIsItJobs.called(s))) }
            // The person's own tools stay where they were: what they made for themselves comes first.
            let ready = Set(ChainTemplates.all.map(\.id)), mine = self.tools.filter { !ready.contains($0.id) }, rest = self.tools.filter { ready.contains($0.id) }
            self.tools = mine + rest.enumerated().sorted { x, y in let a = place["chain-" + x.element.id] ?? 99, b = place["chain-" + y.element.id] ?? 99; return a != b ? a < b : x.offset < y.offset }.map(\.element)
        }
    }

    /// Several photos: how many are receipts. Read one at a time, so a share of many stays within what iPhone allows a share sheet.
    @Published private(set) var receipts = 0
    @Published private(set) var looking = false
    private func lookForReceipts() {
        looking = true
        let all = photos
        Task { [weak self] in
            for u in all {
                let yes = await Deadline.wait(for: .vision, 10) { await OffPool.run { () -> Bool in
                    guard let s = CGImageSourceCreateWithURL(u as CFURL, [kCGImageSourceShouldCache: false] as CFDictionary),
                          let cg = CGImageSourceCreateThumbnailAtIndex(s, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true, kCGImageSourceThumbnailMaxPixelSize: 1800] as CFDictionary) else { return false }
                    return DataGrab.looksLikeReceipt(ChainText.documentText(UIImage(cgImage: cg)))
                } } ?? false
                if yes { self?.receipts += 1 }
            }
            self?.looking = false
        }
    }

    /// "Open in Tenzy": the files go into the app group, then Tenzy is brought forward the one way Apple supports from a
    /// share sheet — an alert to tap. Tenzy opens straight on the file page. With alerts off for Tenzy, the file still
    /// waits and opens the moment Tenzy is opened.
    func openInTenzy(receipts: Bool = false) {
        let n = SharedFileInbox.put(handOver)
        if receipts, n > 0 { SharedFileInbox.wantReceipts() }
        guard n > 0 else { phase = .handedOff(alerted: false); return }
        Task {
            let center = UNUserNotificationCenter.current()
            let settings = await center.notificationSettings()
            let canAlert = [.authorized, .provisional, .ephemeral].contains(settings.authorizationStatus)
            if canAlert {
                let c = SharedFileInbox.readyAlert(title: L("Ready in Tenzy"), body: L(n == 1 ? "Tap to open your file." : "Tap to open your files."))
                try? await center.add(UNNotificationRequest(identifier: "shared-file-\(UUID().uuidString.prefix(6))", content: c, trigger: nil))
            }
            phase = .handedOff(alerted: canAlert)
            if canAlert { try? await Task.sleep(for: .milliseconds(1400)); finish() }
        }
    }

    /// Only videos were shared: the quick video jobs finish right here.
    var allVideos: Bool { !others.isEmpty && others.allSatisfy(ShareVideo.isVideo) }

    func run(_ job: ShareVideo.Job) {
        ran = nil; results = []; joined = nil
        let many = others.count
        Task {
            var out: [ShareResult] = []
            for (i, u) in others.enumerated() {
                let lead = many == 1 ? L("Working…") : LF("Working… %1$d of %2$d", i + 1, many)
                phase = .running(lead)
                let made = await ShareVideo.run(job, on: u, in: dir) { f in
                    Task { @MainActor in if case .running = self.phase { self.phase = .running("\(lead) · \(Int(f * 100))%") } }
                }
                switch made {
                case .success(let v):
                    let size: (URL) -> String = { ByteCountFormatter.string(fromByteCount: ShareVideo.bytes($0), countStyle: .file) }
                    out.append(ShareResult(n: i + 1, url: v, detail: job == .smaller ? "\(size(u)) → \(size(v))" : nil))
                case .failure(let why): out.append(ShareResult(n: i + 1, note: L(why.words)))
                }
            }
            results = out
            phase = .done
        }
    }
    /// Back to the file page: another job, or Tenzy itself, is still one tap away.
    func backToFiles() { results = []; phase = .files }

    func saveToClips() {
        guard let text else { return }
        ClipStore.add(text)
        phase = .saved
        Task { try? await Task.sleep(for: .milliseconds(800)); finish() }
    }

    /// Runs the tool on everything that was shared. One item failing never stops the others; it gets its own note.
    func run(_ chain: Chain) {
        ChainStore.lastShared = chain.id
        ran = chain
        results = []; joined = nil
        Task {
            var out: [ShareResult] = []
            if isText {
                phase = .running(L("Working…"))
                out.append(await one(chain, input: .text(text ?? ""), n: 1))
            } else if !pdfs.isEmpty {
                for (i, u) in pdfs.enumerated() {
                    phase = .running(pdfs.count == 1 ? L("Working…") : LF("Working… %1$d of %2$d", i + 1, pdfs.count))
                    guard let d = try? Data(contentsOf: u) else { out.append(ShareResult(n: i + 1, note: L("Couldn't open this PDF."))); continue }
                    out.append(await one(chain, input: .file(d, ext: "pdf"), n: i + 1))
                }
            } else {
                for (i, u) in photos.enumerated() {
                    phase = .running(photos.count == 1 ? L("Working…") : LF("Working… %1$d of %2$d", i + 1, photos.count))
                    guard let img = ShareModel.downsized(u) else { out.append(ShareResult(n: i + 1, note: L("Couldn't open this photo."))); continue }
                    out.append(await one(chain, input: .image(img), n: i + 1))
                }
            }
            results = out
            phase = .done
        }
    }

    private func one(_ chain: Chain, input: ChainPayload, n: Int) async -> ShareResult {
        let r = await ChainRunner.runReport(chain, input: input)
        guard r.completed, let p = r.result else { return ShareResult(n: n, note: ShareModel.words(r.stopper ?? .invalid("Stopped."))) }
        var made = ShareModel.write(p, n: n, dir: dir, named: chain.fileName, tool: chain.name, many: photos.count + pdfs.count > 1)
        if made.note == nil { made.caution = r.caution }
        return made
    }

    /// Several PDFs made at once can go out as one file (the same choice as in the app).
    @Published var joinPDFs = true
    private var joined: URL?   // made once, the first time it's needed (not published: it's read while drawing)
    var canJoin: Bool { PDFMerge.canMerge(results.compactMap(\.url)) }
    var files: [URL] {
        let all = results.compactMap(\.url)
        if joinPDFs, canJoin {
            if joined == nil { joined = PDFMerge.merge(all, name: ran?.name ?? "Combined") }
            if let j = joined { return [j] }
        }
        return all
    }
    var texts: [String] { results.compactMap(\.text) }
    var okCount: Int { results.filter { $0.note == nil }.count }

    func shareResults() {
        if !files.isEmpty { shareOn(files) } else if !texts.isEmpty { shareOn([texts.joined(separator: "\n\n")]) }
    }
    var ending: ChainFinish? { (files.isEmpty && texts.isEmpty) ? nil : ShareEnding.of(ran) }
    var outbox: Outbox { Outbox(text: texts.isEmpty ? nil : texts.joined(separator: "\n\n"), files: files) }

    func copyText() {
        UIPasteboard.general.string = texts.joined(separator: "\n\n")
        copied = true
    }

    // MARK: helpers (static so they are easy to reason about)

    /// - Parameters named/tool/many: the tool's own file name, when it has one, wins over the plain "Tenzy-1".
    static func write(_ p: ChainPayload, n: Int, dir: URL, named: String? = nil, tool: String = "", many: Bool = true) -> ShareResult {
        func file(_ d: Data, _ ext: String) -> ShareResult {
            let name = (named ?? "").trimmingCharacters(in: .whitespaces).isEmpty ? "Tenzy-\(n).\(ext)" : ChainName.file(pattern: named, tool: tool, index: many ? n : nil, ext: ext)
            let u = dir.appendingPathComponent(name)
            return (try? d.write(to: u)) != nil ? ShareResult(n: n, url: u) : ShareResult(n: n, note: L("Couldn't save this result."))
        }
        switch p {
        case .text(let t): return ShareResult(n: n, text: t)
        case .image(let i): return i.jpegData(compressionQuality: 0.92).map { file($0, "jpg") } ?? ShareResult(n: n, note: L("Couldn't save this result."))
        case .file(let d, let ext): return file(d, ext)
        case .video(let u): return ShareResult(n: n, url: u)
        }
    }

    static func words(_ f: ChainRunner.Failure) -> String {
        switch f {
        case .invalid(let why): return L(why)
        case .wrongInput(let b): return LF("%@ can't work with this.", L(b.title))
        case .nothingFound(.businessCard): return L("Make a contact needs a phone number or an email, and didn't find one.")
        case .nothingFound(let b): return LF(b.takes == .text ? "%@ didn't find anything in that text." : "%@ didn't find anything in it.", L(b.title))
        case .failed(let b): return LF("%@ couldn't finish on this one.", L(b.title))
        case .review: return L("This receipt needs a quick look before it goes in your sheet. Tap Open in Tenzy: it opens on the receipt, ready to fix and add.")
        }
    }

    /// Opens a photo at sharing size (longest side up to 3000 px) without ever decoding the full original,
    /// which keeps a 48 MP photo inside the small memory a share sheet is allowed.
    ///
    /// Best-effort, so a valid shared photo never dead-ends with "Couldn't open this photo": first the
    /// memory-light thumbnail off the file URL; if that URL-backed source fails (odd container, a URL the
    /// source won't open), read the bytes and try a data-backed thumbnail; as a last resort decode the
    /// whole image with UIImage(data:) (ImageIO — handles PNG/JPG/WebP/HEIC/GIF) and scale it down. Only a
    /// truly undecodable file returns nil.
    static func downsized(_ url: URL, maxPixel: CGFloat = 3000) -> UIImage? {
        let opts: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixel,
            kCGImageSourceShouldCacheImmediately: true,
        ]
        if let src = CGImageSourceCreateWithURL(url as CFURL, [kCGImageSourceShouldCache: false] as CFDictionary),
           let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary) {
            return UIImage(cgImage: cg)
        }
        guard let data = try? Data(contentsOf: url) else { return nil }
        if let src = CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary),
           let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary) {
            return UIImage(cgImage: cg)
        }
        guard let full = UIImage(data: data) else { return nil }
        let longest = max(full.size.width, full.size.height)
        if longest <= maxPixel || longest == 0 { return full }
        let scale = maxPixel / longest
        let size = CGSize(width: full.size.width * scale, height: full.size.height * scale)
        return UIGraphicsImageRenderer(size: size).image { _ in full.draw(in: CGRect(origin: .zero, size: size)) }
    }

    /// A shared file of one kind (a PDF), copied into the private folder under `name`.
    static func copyFile(_ p: NSItemProvider, type: UTType, to dir: URL, name: String) async -> URL? {
        return await Deadline.moving(for: .icloud, still: 30) { beat in await withCheckedContinuation { (cont: CheckedContinuation<URL?, Never>) in
            let coming = p.loadFileRepresentation(forTypeIdentifier: type.identifier) { url, _ in
                let dst = dir.appendingPathComponent(name)
                if let url, (try? FileManager.default.copyItem(at: url, to: dst)) != nil { cont.resume(returning: dst); return }
                // Some apps hand the file over as data instead.
                _ = p.loadDataRepresentation(forTypeIdentifier: type.identifier) { data, _ in
                    if let data, (try? data.write(to: dst)) != nil { cont.resume(returning: dst) } else { cont.resume(returning: nil) }
                }
            }
            nonisolated(unsafe) let watched = coming      // as long as it needs while it's coming in; half a minute without a sign and it's left out
            Task.detached { while !Task.isCancelled, !watched.isFinished { beat.at(watched.fractionCompleted); try? await Task.sleep(for: .milliseconds(500)) } }
        } } ?? nil
    }

    /// Any shared file, kept with its own name (in its own folder, so two files with one name both survive).
    static func copyAny(_ p: NSItemProvider, to dir: URL, n: Int) async -> URL? {
        let types = p.registeredTypeIdentifiers.compactMap(UTType.init)
        guard let type = types.first(where: { $0.conforms(to: .data) && !$0.conforms(to: .plainText) }) ?? types.first(where: { $0.conforms(to: .data) }) ?? types.first else { return nil }
        let slot = dir.appendingPathComponent(String(format: "%03d", n), isDirectory: true)
        try? FileManager.default.createDirectory(at: slot, withIntermediateDirectories: true)
        return await Deadline.moving(for: .icloud, still: 30) { beat in await withCheckedContinuation { (cont: CheckedContinuation<URL?, Never>) in
            let coming = p.loadFileRepresentation(forTypeIdentifier: type.identifier) { url, _ in
                if let url {
                    let dst = slot.appendingPathComponent(url.lastPathComponent.isEmpty ? (p.suggestedName ?? "File \(n)") : url.lastPathComponent)
                    if (try? FileManager.default.copyItem(at: url, to: dst)) != nil { cont.resume(returning: dst); return }
                }
                _ = p.loadDataRepresentation(forTypeIdentifier: type.identifier) { data, _ in
                    let base = p.suggestedName ?? "File \(n)"
                    let name = (base as NSString).pathExtension.isEmpty ? "\(base).\(type.preferredFilenameExtension ?? "bin")" : base
                    let dst = slot.appendingPathComponent(name)
                    if let data, (try? data.write(to: dst)) != nil { cont.resume(returning: dst) } else { cont.resume(returning: nil) }
                }
            }
            nonisolated(unsafe) let watched = coming      // as long as it needs while it's coming in; half a minute without a sign and it's left out
            Task.detached { while !Task.isCancelled, !watched.isFinished { beat.at(watched.fractionCompleted); try? await Task.sleep(for: .milliseconds(500)) } }
        } } ?? nil
    }

    static func copyImage(_ p: NSItemProvider, to dir: URL, n: Int) async -> URL? {
        return await Deadline.moving(for: .icloud, still: 30) { beat in await withCheckedContinuation { (cont: CheckedContinuation<URL?, Never>) in
            let coming = p.loadFileRepresentation(forTypeIdentifier: UTType.image.identifier) { url, _ in
                if let url {
                    let ext = url.pathExtension.isEmpty ? "jpg" : url.pathExtension
                    let dst = dir.appendingPathComponent("in-\(n).\(ext)")
                    if (try? FileManager.default.copyItem(at: url, to: dst)) != nil { cont.resume(returning: dst); return }
                }
                // Some apps hand over the picture as data instead of a file.
                _ = p.loadDataRepresentation(forTypeIdentifier: UTType.image.identifier) { data, _ in
                    let dst = dir.appendingPathComponent("in-\(n).img")
                    if let data, (try? data.write(to: dst)) != nil { cont.resume(returning: dst) } else { cont.resume(returning: nil) }
                }
            }
            nonisolated(unsafe) let watched = coming      // as long as it needs while it's coming in; half a minute without a sign and it's left out
            Task.detached { while !Task.isCancelled, !watched.isFinished { beat.at(watched.fractionCompleted); try? await Task.sleep(for: .milliseconds(500)) } }
        } } ?? nil
    }
}

struct ShareRunView: View {
    @ObservedObject var model: ShareModel
    @State private var sending = false

    var body: some View {
        NavigationStack {
            content
                .navigationTitle("Tenzy")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button { model.finish() } label: { Image(systemName: "xmark") }.accessibilityLabel(L("Close"))
                    }
                }
        }
    }

    @ViewBuilder private var content: some View {
        switch model.phase {
        case .loading:
            ShareWorking(title: L("Getting it ready…"), label: "", block: nil)
        case .running(let label):
            ShareWorking(title: model.ran.map { L($0.name) } ?? L("Working…"), label: label, block: model.ran?.steps.last?.block)
        case .saved:
            Label(L("Saved to Clips"), systemImage: "checkmark.circle.fill").font(.title3.bold()).frame(maxWidth: .infinity, maxHeight: .infinity)
        case .nothing:
            VStack(spacing: 12) {
                Text(L("Nothing came through from that app. Try sharing it again, or open the file from the Files app.")).multilineTextAlignment(.center)
                Button(L("Close")) { model.finish() }.buttonStyle(.borderedProminent)
            }.padding().frame(maxWidth: .infinity, maxHeight: .infinity)
        case .files: filesPage
        case .handedOff(let alerted): handedOff(alerted)
        case .pick: picker
        case .done: done
        }
    }

    /// Any file, or a mix: Open first (each one previewed right here), then Tenzy with every tool for it.
    @State private var previewing = false
    private var filesPage: some View {
        List {
            Section {
                Button { previewing = true } label: {
                    Label { VStack(alignment: .leading, spacing: 2) {
                        Text(L("Open")).font(.body.weight(.semibold)).foregroundStyle(.primary)
                        Text(L(model.others.count == 1 ? "See it right here" : "See each one right here")).font(.footnote).foregroundStyle(.secondary)
                    } } icon: { Image(systemName: "eye.fill") }
                }
                .accessibilityIdentifier("share-open")
                ForEach(model.others, id: \.self) { u in
                    HStack(spacing: 12) {
                        SharePreviewThumb(url: u, all: model.others).frame(width: 56, height: 56).clipped()
                        VStack(alignment: .leading, spacing: 2) {
                            Text(u.lastPathComponent).lineLimit(1).truncationMode(.middle)
                            Text(ByteCountFormatter.string(fromByteCount: Int64((try? u.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0), countStyle: .file))
                                .font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                }
            } header: { Text(L(model.others.count == 1 ? "Your file" : "Your files")) }
            if model.allVideos {
                Section {
                    ForEach(ShareVideo.Job.allCases) { j in
                        Button { model.run(j) } label: { Label(L(j.title), systemImage: j.icon) }.accessibilityIdentifier("share-video-\(j.rawValue)")
                    }
                } header: { Text(L("Finish right here")) }
            }
            Section { openInTenzyButton } footer: {
                Text(L("Tenzy opens on it, with everything it can do for this kind of file."))
            }
        }
        .fullScreenCover(isPresented: $previewing) {
            NavigationStack {
                QuickLookPages(urls: model.others, start: 0)
                    .ignoresSafeArea(edges: .bottom)
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { previewing = false } } }
            }
        }
    }

    /// The one clear way into Tenzy, in lime, the same on every screen of the share sheet.
    private var openInTenzyButton: some View {
        Button { model.openInTenzy() } label: {
            Label(L("Open in Tenzy"), systemImage: "arrow.up.forward.app.fill")
                .font(.headline).foregroundStyle(.black)
                .frame(maxWidth: .infinity).padding(.vertical, 14)
                .background(Color(red: 0.74, green: 0.93, blue: 0.24), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
        .listRowInsets(EdgeInsets(top: 6, leading: 12, bottom: 6, trailing: 12))
        .accessibilityIdentifier("share-open-in-tenzy")
    }

    private func handedOff(_ alerted: Bool) -> some View {
        VStack(spacing: 14) {
            Image(systemName: "checkmark.circle.fill").font(.system(size: 44)).foregroundStyle(.green)
            Text(L(alerted ? "Tap the Tenzy alert at the top to open it." : "It's waiting in Tenzy. Open Tenzy and it opens straight on your file."))
                .font(.headline).multilineTextAlignment(.center)
            if !alerted { Button(L("Done")) { model.finish() }.buttonStyle(.borderedProminent) }
        }
        .padding(24).frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var picker: some View {
        List {
            Section {
                Text(model.called ?? model.summary).lineLimit(3).foregroundStyle(model.called == nil ? .secondary : .primary).accessibilityIdentifier("share-what")
            } header: { Text(L("You shared")) }
            if model.receipts > 0 {
                Section {
                    Button { model.openInTenzy(receipts: true) } label: {
                        Label { VStack(alignment: .leading, spacing: 2) {
                            Text(model.receipts == 1 ? L("Read 1 receipt") : LF("Read %d receipts", model.receipts)).font(.body.weight(.semibold)).foregroundStyle(.primary)
                            Text(L("Into your expenses or Excel")).font(.footnote).foregroundStyle(.secondary)
                        } } icon: { Image(systemName: "receipt").foregroundStyle(.green) }
                    }.accessibilityIdentifier("share-receipts")
                } footer: {
                    if model.looking { Text(L("Still looking…")) } else if model.receipts < model.photos.count { Text(LF("%1$d of %2$d photos look like receipts", model.receipts, model.photos.count)) }
                }
            } else if model.looking {
                Section { HStack(spacing: 10) { ProgressView(); Text(L("Looking for receipts…")).foregroundStyle(.secondary) } }
            }
            // Photos and PDFs: every tool in Tenzy for them is one tap away too.
            if !model.isText {
                Section { openInTenzyButton } footer: { Text(L("Tenzy opens on it, with everything it can do for this kind of file.")) }
            }
            if model.isText {
                Section {
                    Button { model.saveToClips() } label: { Label(L("Save to Clips"), systemImage: "doc.on.clipboard") }
                }
            }
            Section {
                ForEach(model.tools) { c in
                    Button { model.run(c) } label: {
                        // The same face as in the app: the tool's mark in its colour, its name, the steps it runs.
                        HStack(spacing: 12) {
                            if let b = c.steps.last?.block { BlockBadge(block: b, size: 40) }
                            VStack(alignment: .leading, spacing: 3) {
                                Text(L(c.name)).font(.body.weight(.semibold)).foregroundStyle(.primary)
                                Text(c.steps.map { L($0.block.title) }.joined(separator: " → ")).font(.footnote).foregroundStyle(.secondary)
                            }
                        }
                        .padding(.vertical, 2)
                    }
                    .accessibilityIdentifier("share-tool-\(c.id)")
                }
            } header: { Text(L("Run a tool")) } footer: {
                Text(L(model.isText || !model.pdfs.isEmpty ? "Make more in Tenzy, under Build your own." : "Photos are sized for sharing (up to 3000 px on the long side). Make more tools in Tenzy, under Build your own."))
            }
        }
    }

    private var done: some View {
        List {
            Section {
                if model.results.count > 1 { Text(LF("%1$d of %2$d done", model.okCount, model.results.count)).font(.headline) }
                ForEach(model.results) { r in
                    if let note = r.note {
                        Label(model.results.count > 1 ? "\(model.noun) \(r.n): \(note)" : note, systemImage: "exclamationmark.circle").foregroundStyle(.secondary)
                    } else if let t = r.text {
                        Text(t).textSelection(.enabled)
                    } else if let u = r.url {
                        // See what was made before sharing it: the picture, or the PDF's first page.
                        VStack(alignment: .leading, spacing: 8) {
                            Label(model.results.count > 1 ? LF("%1$@ %2$d is ready", L(model.noun), r.n) : LF("Ready: %@ file", u.pathExtension.uppercased()), systemImage: "checkmark.circle.fill")
                                .foregroundStyle(.green)
                            if let d = r.detail { Text(d).font(.footnote).monospacedDigit().foregroundStyle(.secondary) }
                            if let c = r.caution { Label(c, systemImage: "exclamationmark.shield").font(.footnote).foregroundStyle(.secondary).accessibilityIdentifier("share-caution") }
                            SharePreviewThumb(url: u, all: model.results.compactMap { $0.note == nil ? $0.url : nil })
                        }
                    }
                }
            }
            if model.canJoin {
                Section {
                    Picker("", selection: $model.joinPDFs) {
                        Text(L("One PDF")).tag(true)
                        Text(LF("%d separate PDFs", model.results.compactMap(\.url).count)).tag(false)
                    }
                    .pickerStyle(.segmented).accessibilityIdentifier("share-merge")
                } header: { Text(L("How to save them")) }
            }
            Section {
                // The tool's own ending first: the email or message opens filled in, and the person taps Send.
                if let f = model.ending, SendSheet.canSend(f.kind) {
                    Button { sending = true } label: { Label(f.label, systemImage: f.kind == .mail ? "envelope" : "message") }
                        .accessibilityIdentifier("share-finish")
                }
                if !model.files.isEmpty || !model.texts.isEmpty {
                    Button { model.shareResults() } label: { Label(model.files.count > 1 ? LF("Share all %d", model.files.count) : L("Share"), systemImage: "square.and.arrow.up") }
                        .accessibilityIdentifier("share-on")
                }
                if !model.texts.isEmpty {
                    Button { model.copyText() } label: { Label(L(model.copied ? "Copied" : "Copy"), systemImage: "doc.on.doc") }
                }
                if model.allVideos { Button(L("Do something else with it")) { model.backToFiles() } }
                Button(L("Done")) { model.finish() }
            }
        }
        .sheet(isPresented: $sending) {
            if let f = model.ending { SendSheet(finish: f, subject: model.ran?.name ?? "Tenzy", box: model.outbox).ignoresSafeArea() }
        }
    }
}


/// What the share sheet shows while a tool works: the tool's mark breathing in its colour, what's happening, and a
/// running clock once it passes two seconds — so it never looks frozen.
struct ShareWorking: View {
    let title: String
    let label: String
    let block: Block?
    @State private var started = Date()
    @State private var breathe = false
    var body: some View {
        VStack(spacing: 16) {
            ZStack {
                Circle().fill((block?.tint ?? .accentColor).opacity(0.16)).frame(width: 84, height: 84)
                    .scaleEffect(breathe ? 1.1 : 0.92)
                    .animation(.easeInOut(duration: 1.1).repeatForever(autoreverses: true), value: breathe)
                if let block { BlockBadge(block: block, size: 52) } else { ProgressView() }
            }
            .accessibilityHidden(true)
            Text(title).font(.headline).multilineTextAlignment(.center)
            HStack(spacing: 6) {
                ProgressView()
                TimelineView(.periodic(from: started, by: 1)) { ctx in
                    let s = Int(ctx.date.timeIntervalSince(started))
                    let clock = s >= 2 ? String(format: " · %d:%02d", s / 60, s % 60) : ""
                    Text((label.isEmpty ? L("Working…") : label) + clock).font(.footnote).monospacedDigit().foregroundStyle(.secondary)
                }
            }
        }
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .onAppear { breathe = true }
    }
}

/// A small picture of a finished file (photo or PDF page), made by the system's own thumbnailer.
struct SharePreviewThumb: View {
    let url: URL
    /// Every finished file, so the full-size view steps through the whole batch.
    var all: [URL] = []
    @State private var thumb: UIImage?
    @State private var viewing = false
    var body: some View {
        Group {
            if let thumb {
                // Tap to see it full size — zoom, page through the batch, share — same as in the app.
                Button { viewing = true } label: {
                    Image(uiImage: thumb).resizable().scaledToFit().frame(maxHeight: 220)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(alignment: .bottomTrailing) {
                            Image(systemName: "arrow.up.left.and.arrow.down.right").font(.system(size: 13, weight: .bold))
                                .foregroundStyle(.white).frame(width: 34, height: 34).background(.black.opacity(0.55), in: Circle()).padding(6)
                        }
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text(L("Preview of the result")))
                .accessibilityHint(Text(L("Opens it full size")))
            }
        }
        .fullScreenCover(isPresented: $viewing) {
            let list = all.isEmpty ? [url] : all
            NavigationStack {
                QuickLookPages(urls: list, start: list.firstIndex(of: url) ?? 0)
                    .ignoresSafeArea(edges: .bottom)
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { viewing = false } } }
            }
        }
        .task(id: url) {
            let req = QLThumbnailGenerator.Request(fileAt: url, size: CGSize(width: 600, height: 600), scale: 2, representationTypes: .thumbnail)
            thumb = try? await QLThumbnailGenerator.shared.generateBestRepresentation(for: req).uiImage
        }
    }
}

/// Apple's own full-size viewer for the finished files: pinch to zoom, swipe between them, its share button.
struct QuickLookPages: UIViewControllerRepresentable {
    let urls: [URL]
    let start: Int
    func makeCoordinator() -> Source { Source(urls: urls) }
    func makeUIViewController(context: Context) -> QLPreviewController {
        let q = QLPreviewController()
        q.dataSource = context.coordinator
        q.currentPreviewItemIndex = start
        return q
    }
    func updateUIViewController(_ q: QLPreviewController, context: Context) {}
    final class Source: NSObject, QLPreviewControllerDataSource {
        let urls: [URL]
        init(urls: [URL]) { self.urls = urls }
        func numberOfPreviewItems(in controller: QLPreviewController) -> Int { urls.count }
        func previewController(_ controller: QLPreviewController, previewItemAt index: Int) -> QLPreviewItem { urls[index] as NSURL }
    }
}

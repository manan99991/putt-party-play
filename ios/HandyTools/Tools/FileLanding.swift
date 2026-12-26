import Foundation
import SwiftUI
import UIKit
import UniformTypeIdentifiers
import AVFoundation
import AppIntents
import UserNotifications

/// 14 Dec (Manan, after a .vob picked from Home's File tile said "Tenzy couldn't open that file"): "No matter what the
/// entry point to the app is, we should handle it by offering to open the file first, then all the options they might be
/// interested in with that kind of file that Tenzy offers."
///
/// Every way a file reaches Tenzy ends here: the Home tiles, Open in… / Open With from Files, Mail, Safari or Messages,
/// the Share sheet, drag and drop, paste, the Shortcuts action, a tapped alert, a file inside a ZIP. Each one becomes a
/// `Given` for the one file page (GuideView): Open first, then every tool for that kind of file. A kind Tenzy has no tool
/// for still gets that page (Open, Open with another app, Ask us). Never a line on Home, never a dead end.
enum FileLanding {
    /// Copies a picked or opened file into Tenzy's own folder (it may only be readable for a moment), name kept.
    /// A file already inside Tenzy (iOS's Inbox copy, a staged copy) is used where it is.
    /// One whose name says nothing about it (".img", ".bin", no ending) gets the ending of what it really is (FileSniff).
    nonisolated static func stage(_ url: URL) -> URL? {
        guard let u = brought(url) else { return nil }
        let was = u.pathExtension.lowercased()
        // 25 Dec (Manan: an MP4 named ".webm" opened as the wrong kind): what it is comes from the file itself. A name that
        // says nothing, or a known name that the content contradicts, gets the ending of what it really is.
        guard let real = FileSniff.ext(of: u), FileSniff.vague.contains(was) || FileKind.of(ext: was) == .other && UTType(filenameExtension: was)?.isDeclared != true
                || FileSniff.contradicts(name: was, content: real) else { return u }
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("landed-\(UUID().uuidString.prefix(8))", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let stem = FileSniff.vague.contains(was) || FileSniff.contradicts(name: was, content: real) ? u.deletingPathExtension().lastPathComponent : u.lastPathComponent
        let named = dir.appendingPathComponent((stem.isEmpty ? "File" : stem) + "." + real)
        return (try? FileManager.default.copyItem(at: u, to: named)) != nil ? named : u
    }
    /// A picture as every photo tool takes it: the file itself when it's a JPEG, PNG or HEIC (hidden details kept), anything else opened.
    /// What it is comes from the file, not its name.
    nonisolated static func photo(_ u: URL, of count: Int = 1) -> (small: UIImage, item: ChainPayload)? {
        guard let real = FileSniff.pictureExt(u), let d = try? Data(contentsOf: u, options: .mappedIfSafe), let small = UIImage.downsampled(d, maxDimension: shown(of: count)) else { return nil }
        return (small, ChainPayload.isPhoto(real) ? .file(d, ext: real) : .image(BigPhoto.open(d) ?? small))
    }
    /// How large each opened picture is when so many are held at once: fifty at full size were 630 MB, and the phone closes an app for less. The files themselves
    /// are kept beside them, whole, for every tool that saves one.
    nonisolated static func shown(of count: Int) -> CGFloat { count <= 8 ? 2048 : count <= 20 ? 1400 : 900 }
    nonisolated private static func brought(_ url: URL) -> URL? {
        let fm = FileManager.default
        let home = URL(fileURLWithPath: NSHomeDirectory()).standardizedFileURL.path
        if url.standardizedFileURL.path.hasPrefix(home), fm.isReadableFile(atPath: url.path) { return url }
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let dir = fm.temporaryDirectory.appendingPathComponent("landed-\(UUID().uuidString.prefix(8))", isDirectory: true)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        let copy = dir.appendingPathComponent(url.lastPathComponent.isEmpty ? "File" : url.lastPathComponent)
        if (try? fm.copyItem(at: url, to: copy)) != nil { return copy }
        if let d = try? Data(contentsOf: url, options: .mappedIfSafe), (try? d.write(to: copy)) != nil { return copy }
        return fm.isReadableFile(atPath: url.path) ? url : nil
    }

    /// The file page for these files. One file: its own page. Several: one page that lists them all.
    nonisolated static func given(for urls: [URL]) -> Given {
        let all = urls.compactMap { stage($0) }, bad = all.count > 1 ? all.filter { FileHealth.fault($0) != nil } : []
        // Broken ones among several are named and left out; when all of them are, the page says that.
        guard bad.isEmpty || bad.count == all.count else { var g = page(for: all.filter { !bad.contains($0) }); g.leftOut = bad.map(\.lastPathComponent); return g }
        if !bad.isEmpty { var g = other(bad[0]); g.fault = .damaged; g.leftOut = bad.map(\.lastPathComponent); return g }
        return page(for: all, asked: urls)
    }
    nonisolated private static func page(for staged: [URL], asked urls: [URL] = []) -> Given {
        if staged.count > 1 {
            // Several photos and nothing else: the photo page that already handles many (collage, one PDF, GIF…).
            // 23 Dec: any kind of picture counts (WebP, GIF, TIFF, BMP, AVIF…). One WebP among four receipts used to turn the whole page
            // into a bare list of files.
            if staged.allSatisfy({ FileSniff.pictureExt($0) != nil }), case let photos = staged.compactMap({ u in autoreleasepool { photo(u, of: staged.count) } }), photos.count == staged.count {
                let rest = photos.dropFirst()
                var g = Given(payload: photos[0].item, label: "\(staged.count) photos", more: rest.map { $0.small }, moreFiles: rest.map { $0.item })
                g.files = staged
                return g
            }
            // Several of one kind (videos, PDFs, recordings) that open as they are: that kind's own page, every tool on it.
            let each = staged.map { given(for: $0) }
            if let first = each.first, [.video, .pdf, .audio].contains(first.payload.kind), each.allSatisfy({ $0.payload.kind == first.payload.kind && !$0.needsConvert }) {
                var g = first
                g.files = staged
                g.name = "\(staged.count) " + L(first.payload.kind == .video ? "videos" : first.payload.kind == .pdf ? "PDFs" : "recordings")
                return g
            }
            var g = Given(payload: .file(Data(), ext: ""), label: "Several files")
            g.files = staged
            g.source = staged.first
            g.name = "\(staged.count) " + L("files")
            return g
        }
        guard let url = staged.first else {
            // Nothing readable came through (an iCloud file not downloaded yet): its page still opens, with the way on.
            var g = Given(payload: .file(Data(), ext: urls.first?.pathExtension.lowercased() ?? ""), label: "A file")
            g.name = urls.first?.lastPathComponent
            return g
        }
        return given(for: url)
    }

    /// One file → its page: a video, a PDF, a recording, a photo, a document's words, a link — or any other file.
    nonisolated static func given(for picked: URL) -> Given {
        // 26 Dec: what a file is comes from its bytes on every path (a ZIP called .pdf, a sound-only .mp4, an MP4 called .webm).
        let url = stage(picked) ?? picked
        var g = opened(url)
        if let f = FileHealth.fault(url) { g = other(url); g.fault = f }
        return g
    }
    nonisolated private static func opened(_ url: URL) -> Given {
        let name = url.lastPathComponent
        // The bytes decide what it is, never the name (26 Dec: a 35 MB MP4 named .webm was turned away as broken Matroska).
        let named = url.pathExtension.lowercased(), real = RealType.of(url).ext
        let ext = real.isEmpty || real == "txt" ? named : real
        // Old video (VOB, MPEG-2, WMV, Flash, Real, camcorder): a video page. Open converts it to an MP4 and plays it;
        // every video tool gets that MP4 first.
        if FileReaders.legacyVideoExts.contains(ext) {
            var g = Given(payload: .video(url), label: "A video")
            g.name = name; g.source = url
            // An MPEG file iPhone plays itself needs no converting.
            g.needsConvert = !AVURLAsset(url: url).isPlayable
            return g
        }
        // A ZIP or another box of files: Open shows what's inside, and each file inside opens on its own page.
        if FileKind.of(ext: ext) == .archive || ["zipx", "tgz", "tbz", "tbz2", "txz", "cbz", "cbr", "cb7", "apk", "iso"].contains(ext) { return other(url) }
        // Matroska and WebM: Open plays them (moved into an MP4, or the web engine); the page is the generic one, since
        // the video tools need an MP4 first.
        // The bytes decide, never the name: an MP4 renamed .webm is an MP4 (26 Dec).
        if ["mkv", "mk3d", "webm"].contains(ext), RealType.of(url).ext != "mp4", RealType.of(url).ext != "mov" { return other(url) }
        if var g = Given.from(file: url) {
            g.name = name; g.source = url
            return g
        }
        return other(url)
    }

    /// Any other file: Open (File Opener reads nearly everything), another app, and for an unknown kind, asking us.
    nonisolated static func other(_ url: URL) -> Given {
        // Mapped, not read: a large file costs no memory until a tool really reads it.
        let data = (try? Data(contentsOf: url, options: .mappedIfSafe)) ?? Data()
        var g = Given(payload: .file(data, ext: url.pathExtension.lowercased()), label: "A file")
        g.name = url.lastPathComponent; g.source = url
        return g
    }

    /// True for a kind no reader in Tenzy knows (File Opener still shows its details and first bytes): the page then
    /// offers "Ask us to support this file type".
    nonisolated static func unknownKind(_ url: URL) -> Bool {
        let ext = url.pathExtension.lowercased()
        if FileKind.of(ext: ext) != .other { return false }
        if case .notYet = FileReaders.support(ext) {
            if let t = UTType(filenameExtension: ext), t.isDeclared,
               t.conforms(to: .text) || t.conforms(to: .image) || t.conforms(to: .audiovisualContent) || t.conforms(to: .pdf) { return false }
            return true
        }
        return false
    }

    /// The file(s) Open shows: the original when there is one, otherwise the item written to a file.
    @MainActor static func openURLs(_ g: Given) -> [URL] {
        if g.files.count > 1 { return g.files }
        if let s = g.source { return [s] }
        if g.count > 1 {
            return g.all.enumerated().compactMap { i, p in ToolHandoff.fileURL(p, name: "Photo \(i + 1)") }
        }
        if case .text(let t) = g.payload {
            let u = FileManager.default.temporaryDirectory.appendingPathComponent("\(g.name ?? "Text")-\(UUID().uuidString.prefix(4)).txt")
            return (try? t.write(to: u, atomically: true, encoding: .utf8)) != nil ? [u] : []
        }
        return ToolHandoff.fileURL(g.payload, name: "File").map { [$0] } ?? []
    }

    /// What the Open row says under its title, for this kind of thing.
    static func openLine(_ g: Given) -> String {
        if g.files.count > 1 || g.count > 1 { return "See each one here" }
        switch g.payload.kind {
        case .video, .audio: return "Play it here"
        case .image, .photoFile: return "See it full size"
        case .pdf, .text: return "Read it here"
        case .file:
            let k = FileKind.of(ext: g.source?.pathExtension ?? "")
            if k == .archive { return "See what's inside" }
            if k == .video || k == .audio { return "Play it here" }
            return "Read it here"
        }
    }

    // MARK: - files from outside the app

    /// A file opened in Tenzy from another app (Open in…, Open With, the Share sheet's hand-off, a drop, the Shortcuts
    /// action, a tapped alert): it waits in FileOpenInbox and File Opener shows its page.
    @MainActor static func openedFromOutside(_ urls: [URL]) {
        guard !urls.isEmpty else { return }
        FileOpenInbox.shared.receive(urls)
        // The file is in the inbox now (receive is synchronous); the screen is told on the next tick. Posting on this
        // same call let a File Opener that was already on screen take the file out mid-hand-off — so a shortcut or a
        // second file dropped while File Opener was open could be swallowed before it landed. Deferring the nudge keeps
        // the inbox the single source of truth: whoever reads it next (this post, or Home's onAppear) always finds the file.
        DispatchQueue.main.async { NotificationCenter.default.post(name: .openTool, object: "fileviewer") }
    }

    /// Files the Share sheet left in the app group: opened now, on their page. Called whenever Tenzy comes to the front.
    @MainActor static func checkSharedInbox() {
        // The "Ready in Tenzy" test leaves its file waiting for the relaunch the tapped alert makes, not this launch.
        if Launch.uitest, Launch.args.contains("-sharedready") { return }
        let urls = SharedFileInbox.takeNewest()
        if !urls.isEmpty { openedFromOutside(urls) }
    }

    /// Dropped or pasted items → files on disk, names kept (copied inside the loader's callback, before it's gone).
    static func files(from providers: [NSItemProvider]) async -> [URL] {
        var out: [URL] = []
        for p in providers {
            if let u = await file(from: p) { out.append(u) }
        }
        return out
    }

    /// One item's file. Prefers a real file (its own name), then the item's own data under its best type.
    static func file(from p: NSItemProvider) async -> URL? {
        let types = p.registeredTypeIdentifiers.compactMap(UTType.init)
        // Plain words and web links are not files; the caller handles those.
        guard let type = types.first(where: { $0.conforms(to: .data) && !$0.conforms(to: .plainText) && !$0.conforms(to: .url) })
                ?? types.first(where: { $0.conforms(to: .fileURL) }) else { return nil }
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("given-\(UUID().uuidString.prefix(8))", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        // As long as it needs while it's coming in; half a minute without a sign and it's given up on (the page then says so).
        return await Deadline.moving(for: .icloud, still: 30) { beat in await withCheckedContinuation { (cont: CheckedContinuation<URL?, Never>) in
            let coming = p.loadFileRepresentation(forTypeIdentifier: type.identifier) { url, _ in
                if let url {
                    let name = p.suggestedName.map { n in (n as NSString).pathExtension.isEmpty && !url.pathExtension.isEmpty ? "\(n).\(url.pathExtension)" : n } ?? url.lastPathComponent
                    let dst = dir.appendingPathComponent(name)
                    if (try? FileManager.default.copyItem(at: url, to: dst)) != nil { cont.resume(returning: dst); return }
                }
                _ = p.loadDataRepresentation(forTypeIdentifier: type.identifier) { data, _ in
                    let ext = type.preferredFilenameExtension ?? "bin"
                    let base = p.suggestedName ?? "File"
                    let dst = dir.appendingPathComponent((base as NSString).pathExtension.isEmpty ? "\(base).\(ext)" : base)
                    if let data, (try? data.write(to: dst)) != nil { cont.resume(returning: dst) } else { cont.resume(returning: nil) }
                }
            }
            nonisolated(unsafe) let watched = coming
            Task.detached { while !Task.isCancelled, !watched.isFinished { beat.at(watched.fractionCompleted); try? await Task.sleep(for: .milliseconds(500)) } }
        } } ?? nil
    }

    // MARK: - UI tests

    /// UI tests only: hand a file in exactly the way each door does after the system's own screen (the Files picker, the
    /// Share sheet, a drop) has done its part. `-landfile <path|path…> -via openin|share|drop|intent|alert`.
    /// (The Home tiles and Paste have their own hooks in BuilderView: `-pickfile`, `-pastefile`.)
    @MainActor static func runTestHooks() {
        guard Launch.uitest, let urls = testURLs("-landfile") else { return }
        let via = Launch.args.firstIndex(of: "-via").flatMap { Launch.args.indices.contains($0 + 1) ? Launch.args[$0 + 1] : nil } ?? "openin"
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            if Launch.args.contains("-asknotify") { UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }; try? await Task.sleep(nanoseconds: 1_000_000_000) }
            switch via {
            case "share":
                // What the share extension does (puts the files in the app group), then what Tenzy does when it comes forward.
                SharedFileInbox.put(urls)
                checkSharedInbox()
            case "drop":
                let providers = urls.compactMap { NSItemProvider(contentsOf: $0) }
                let dropped = await files(from: providers)
                openedFromOutside(dropped)
            case "alert":
                // The share extension's hand-off when notifications are on: files in the app group, then the tapped alert.
                SharedFileInbox.put(urls)
                OpenFromAlert.go("fileviewer")
                checkSharedInbox()
            case "intent":
                let items = urls.compactMap { u in (try? Data(contentsOf: u)).map { (data: $0, name: u.lastPathComponent) } }
                OpenFileIntent.open(items)
            default:
                openedFromOutside(urls)   // Open in… / Open With: iOS hands the app the file's URL
            }
        }
    }

    /// The paths a test passed after `flag`, separated by "|".
    static func testURLs(_ flag: String) -> [URL]? {
        guard Launch.uitest, let i = Launch.args.firstIndex(of: flag), Launch.args.indices.contains(i + 1) else { return nil }
        let urls = Launch.args[i + 1].split(separator: "|").map { URL(fileURLWithPath: String($0)) }
        for u in urls { print("DIAG| \(flag) \(u.lastPathComponent) readable=\(FileManager.default.isReadableFile(atPath: u.path))") }
        return urls.isEmpty ? nil : urls
    }
}

/// The "Ask us to support this file type" email, filled in with the type, so asking takes one tap.
enum AskForType {
    @MainActor static func send(ext: String, kind: String) {
        let e = ext.isEmpty ? kind : "." + ext.lowercased()
        var c = URLComponents(); c.scheme = "mailto"; c.path = SUPPORT_EMAIL
        c.queryItems = [URLQueryItem(name: "subject", value: "Please support \(e) files in Tenzy"),
                        URLQueryItem(name: "body", value: "Hi Tenzy team,\n\nI tried to open a \(e) file (\(kind)) and would like Tenzy to support it.\n\nThanks!")]
        if let u = c.url { UIApplication.shared.open(u) }
    }
}

/// "Open a File in Tenzy" for the Shortcuts app (and Siri, the Action button, an automation): the file a shortcut hands
/// over opens on its file page, Open first, like every other way in. Titles never name the device (ITMS-90626).
struct OpenFileIntent: AppIntent {
    static let title: LocalizedStringResource = "Open a File in Tenzy"
    static let description: IntentDescription? = IntentDescription("Opens any file in Tenzy: see it, play it, or pick what to do with it.")
    static let openAppWhenRun: Bool = true

    @Parameter(title: "File", supportedTypeIdentifiers: ["public.item"]) var file: IntentFile

    static var parameterSummary: some ParameterSummary { Summary("Open \(\.$file) in Tenzy") }

    @MainActor
    func perform() async throws -> some IntentResult {
        Self.open([(data: file.data, name: file.filename)])
        return .result()
    }

    /// The shortcut's files, written with their own names, then opened on their page.
    @MainActor static func open(_ items: [(data: Data, name: String)]) {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("shortcut-\(UUID().uuidString.prefix(6))", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let urls = items.enumerated().compactMap { i, item -> URL? in
            let u = dir.appendingPathComponent(item.name.isEmpty ? "File \(i + 1)" : item.name)
            return (try? item.data.write(to: u)) != nil ? u : nil
        }
        FileLanding.openedFromOutside(urls)
    }
}

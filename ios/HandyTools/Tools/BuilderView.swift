import SwiftUI
import UIKit
import PhotosUI
import ImageIO
import VisionKit
import UniformTypeIdentifiers
import WidgetKit
import PDFKit
import AVKit
import Speech
import UserNotifications

/// Audio types the recording pickers accept. `.audio` covers m4a/mp3/wav/caf and friends; the explicit
/// opus/ogg extensions also admit WhatsApp & Telegram voice notes (Ogg-Opus), which iOS does not map to
/// public.audio — so a plain `[.audio]` filter greys them out in the Files browser.
private let audioImportTypes: [UTType] = [.audio] + ["opus", "ogg", "oga"].compactMap { UTType(filenameExtension: $0) }
import AVFoundation
import Compression

extension UIImage {
    /// A display copy no larger than `maxDimension`, decoded straight from the file at that size (upright),
    /// so a 48-megapixel photo never sits in memory at full size just to be shown.
    static func downsampled(_ data: Data, maxDimension: CGFloat) -> UIImage? {
        guard let src = CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary) else { return UIImage(data: data) }
        let opts: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true,
                                     kCGImageSourceShouldCacheImmediately: true, kCGImageSourceThumbnailMaxPixelSize: maxDimension]
        guard let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary) else { return UIImage(data: data) }
        return UIImage(cgImage: cg)
    }
}

/// Something handed over before a tool was chosen: "here is what I have, what can you do with it?"
struct Given: Identifiable {
    let id = UUID()
    let payload: ChainPayload
    /// A few words for the top of the list: "A photo", "A PDF · 2 pages"...
    let label: String
    /// The other photos when several were picked at once (the first one is `payload`).
    var more: [UIImage] = []
    /// The same photos as their original files (hidden details intact), for flows that report what they changed.
    var moreFiles: [ChainPayload] = []
    /// Every item as it came in, first one included.
    var all: [ChainPayload] { [payload] + (moreFiles.count == more.count ? moreFiles : more.map { ChainPayload.image($0) }) }
    /// How many things were handed over.
    var count: Int { 1 + more.count }
    /// The file's own name when it came from Files or another app ("Vacation.jpg"), shown on the file card.
    var name: String? = nil
    /// 14 Dec (FileLanding): the file itself on disk, name kept, so Open shows exactly what was handed over.
    var source: URL? = nil
    /// Several files handed over at once (a share, a drop, Open in… with many): one page lists them all.
    var files: [URL] = []
    /// An old video iPhone can't play (VOB, WMV, Flash…): Open converts it, and every tool gets the MP4 copy.
    var needsConvert = false
    /// It can't be opened: empty, or damaged. Its page says so and offers nothing that can't work.
    var fault: FileHealth.Fault? = nil
    /// Damaged or empty files left out of several, by name.
    var leftOut: [String] = []
    /// Several files of one kind (three videos, five PDFs): the page for that kind, and a tool takes them all or in line.
    var alike: Bool { files.count > 1 && count == 1 && payload.kind != .file }
    /// The other files of an `alike` pick, for the tool that's opened.
    var rest: [ChainPayload] {
        guard alike else { return [] }
        return files.dropFirst().compactMap { FileLanding.given(for: $0).payload }
    }

    /// Markup (HTML/XML) stripped down to its readable words, so a tool — and the chooser preview —
    /// gets the text a person would read, never a wall of tags. Plain text passes straight through.
    static func readable(_ raw: String, ext: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let looksMarkup = ["html", "htm", "xml", "xhtml", "svg"].contains(ext) || trimmed.hasPrefix("<")
        guard looksMarkup else { return raw }
        var s = raw
        for tag in ["script", "style", "head"] {   // drop the non-visible blocks whole
            s = s.replacingOccurrences(of: "(?is)<\(tag)\\b.*?</\(tag)>", with: " ", options: .regularExpression)
        }
        s = s.replacingOccurrences(of: "(?s)<[^>]+>", with: " ", options: .regularExpression)   // then every tag
        let entities = ["&nbsp;": " ", "&amp;": "&", "&lt;": "<", "&gt;": ">", "&quot;": "\"", "&#39;": "'", "&apos;": "'"]
        for (k, v) in entities { s = s.replacingOccurrences(of: k, with: v) }
        s = s.replacingOccurrences(of: "[ \\t]+", with: " ", options: .regularExpression)
        s = s.replacingOccurrences(of: "\\n\\s*\\n\\s*\\n+", with: "\n\n", options: .regularExpression)
        return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// What a file from the Files app is, by its name. nil for a kind of file no tool takes.
    static func from(file picked: URL) -> Given? {
        // Bytes first on every path (26 Dec): a file whose name lies is read as what it is.
        let url = FileLanding.stage(picked) ?? picked
        guard var g = read(file: url) else { return nil }
        g.name = url.lastPathComponent
        return g
    }

    private static func read(file url: URL) -> Given? {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        // The bytes decide, not the name (26 Dec).
        let named = url.pathExtension.lowercased(), real = RealType.of(url).ext
        let ext = real.isEmpty || real == "txt" ? named : real
        let type = UTType(filenameExtension: ext)
        if ext == "pdf" || type?.conforms(to: .pdf) == true {
            return (try? Data(contentsOf: url)).map { Given(payload: .file($0, ext: "pdf"), label: "A PDF") }
        }
        if ChainPayload.isAudio(ext) || type?.conforms(to: .audio) == true {
            return (try? Data(contentsOf: url)).map { Given(payload: .file($0, ext: ChainPayload.isAudio(ext) ? ext : "m4a"), label: "A recording") }
        }
        if type?.conforms(to: .movie) == true {
            // A video stays a file: copy it somewhere it can still be read after the picker closes.
            let copy = FileManager.default.temporaryDirectory.appendingPathComponent("tenzy-given-\(UUID().uuidString).\(ext.isEmpty ? "mov" : ext)")
            return (try? FileManager.default.copyItem(at: url, to: copy)) != nil ? Given(payload: .video(copy), label: "A video") : nil
        }
        if type?.conforms(to: .image) == true {
            return (try? Data(contentsOf: url)).flatMap(UIImage.init).map { Given(payload: .image($0), label: "A photo") }
        }
        // Rich documents (Word, RTF, OpenDocument) read via the system's own document reader, so a .docx
        // or .rtf opens into its real words — ready to summarise, translate, turn into a PDF and share —
        // instead of a dead "no tool for that file". Done before the plain-text branch so RTF/Word markup
        // is never dumped raw. (HTML stays in the text branch, where readable() already strips its tags.)
        if let words = richDocumentText(url, ext: ext), !words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return Given(payload: .text(words), label: url.lastPathComponent)
        }
        if type?.conforms(to: .text) == true, let words = try? String(contentsOf: url, encoding: .utf8) {
            let clean = readable(words, ext: ext)
            guard !clean.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
            // Name it by the file so the chooser reads "report.html", not a vague "Some text".
            return Given(payload: .text(clean), label: url.lastPathComponent)
        }
        // A saved link (.webloc, .url, or a plist/bookmark that just holds a URL) isn't a dead end: pull the
        // link out and hand it to the link tools (open, scam-check, clean tracking, QR), labelled "A link".
        if let link = linkFromFile(url) {
            return Given(payload: .text(link), label: "A link")
        }
        return nil
    }

    /// Extract the URL from a saved-link file: a .webloc/.fileloc plist with a "URL" key, a .url INI shortcut,
    /// or any small file whose bytes contain a single http(s) link (the binary-plist share files the OS makes).
    static func linkFromFile(_ url: URL) -> String? {
        guard let data = try? Data(contentsOf: url), data.count < 200_000 else { return nil }
        if let obj = try? PropertyListSerialization.propertyList(from: data, options: [], format: nil) {
            if let dict = obj as? [String: Any] {
                if let s = dict["URL"] as? String, s.hasPrefix("http") { return s }
                for v in dict.values { if let s = v as? String, s.hasPrefix("http") { return s } }
            }
            if let s = obj as? String, s.hasPrefix("http") { return s }
        }
        if let text = String(data: data, encoding: .utf8),
           let r = text.range(of: #"https?://[^\s"'<>]+"#, options: .regularExpression) {
            return String(text[r])
        }
        return nil
    }

    /// The plain words of a rich-text document, read with Foundation's own document reader — no
    /// third-party dependency. On iOS that reader supports RTF (the Office/OpenDocument document types
    /// are macOS-only), so Word .docx / OpenDocument .odt are handled by unzipping instead (richOfficeText).
    /// Nil for anything it can't read, so the caller falls back to the honest message.
    static func richDocumentText(_ url: URL, ext: String) -> String? {
        let types: [String: NSAttributedString.DocumentType] = ["rtf": .rtf, "rtfd": .rtfd]
        if let dt = types[ext], let data = try? Data(contentsOf: url),
           let att = try? NSAttributedString(data: data, options: [.documentType: dt], documentAttributes: nil) {
            return att.string
        }
        return richOfficeText(url, ext: ext)
    }

    /// Word .docx, OpenDocument .odt and Excel .xlsx are ZIP packages; read the entry that holds the body
    /// with Foundation's own zip reader and turn it into text. Dependency-free. Nil if it isn't one of
    /// those or can't be read.
    static func richOfficeText(_ url: URL, ext: String) -> String? {
        if ext == "xlsx" {
            // The first worksheet's rows, with text cells resolved through the shared-strings table.
            guard let sheet = Zip.entryText(in: url, named: "xl/worksheets/sheet1.xml") else { return nil }
            let out = sheetText(sharedStrings: Zip.entryText(in: url, named: "xl/sharedStrings.xml"), sheet: sheet)
            return out.isEmpty ? nil : out
        }
        if ext == "pptx" {
            // Each slide's text, slide after slide (ppt/slides/slide1.xml, slide2.xml, …).
            var slides: [String] = []; var i = 1
            while i <= 300, let xml = Zip.entryText(in: url, named: "ppt/slides/slide\(i).xml") {
                let text = slideText(xml); if !text.isEmpty { slides.append(text) }
                i += 1
            }
            let out = slides.joined(separator: "\n\n")
            return out.isEmpty ? nil : out
        }
        let entry: String
        switch ext { case "docx": entry = "word/document.xml"; case "odt": entry = "content.xml"; default: return nil }
        guard let xml = Zip.entryText(in: url, named: entry) else { return nil }
        var s = xml
        s = s.replacingOccurrences(of: "<w:tab[^>]*/?>", with: "\t", options: [.regularExpression, .caseInsensitive])
        s = s.replacingOccurrences(of: "</w:p>|<w:br[^>]*/?>|</text:p>|<text:line-break[^>]*/?>", with: "\n", options: [.regularExpression, .caseInsensitive])
        s = s.replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
        for (e, c) in ["&amp;": "&", "&lt;": "<", "&gt;": ">", "&quot;": "\"", "&apos;": "'"] { s = s.replacingOccurrences(of: e, with: c) }
        return s.split(separator: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.joined(separator: "\n")
    }

    /// Turn an .xlsx worksheet's XML (plus the shared-strings table) into tab/newline text — pure and
    /// testable, so the off-device tests cover it without a real workbook. Cells with t="s" reference a
    /// shared string by index; inline and numeric cells are read directly. Reads a sheet's rows, not formulas.
    static func sheetText(sharedStrings sstXml: String?, sheet sheetXml: String) -> String {
        let shared = Self.sharedStrings(sstXml)
        var rows: [String] = []
        for rowXml in Self.allMatches("<row\\b[^>]*>(.*?)</row>", in: sheetXml, group: 1) {
            // Each cell under its own column: an empty one is often left out of the file, or written as "<c …/>", and everything after it used to
            // move one column to the left. (23 Dec)
            var cells: [String] = []
            for c in Self.allMatches("<c\\b[^>]*/>|<c\\b[^>]*>.*?</c>", in: rowXml) {
                if let ref = Self.allMatches("<c\\b[^>]*\\br=\"([A-Z]+)\\d+\"", in: c, group: 1).first?.uppercased() {
                    let at = ref.unicodeScalars.reduce(0) { $0 * 26 + Int($1.value) - 64 } - 1
                    if at < 16_384 { while cells.count < at { cells.append("") } }
                }
                cells.append(c.hasSuffix("/>") ? "" : Self.cellValue(c, shared: shared))
            }
            rows.append(cells.joined(separator: "\t"))
        }
        while rows.last?.trimmingCharacters(in: .whitespaces).isEmpty == true { rows.removeLast() }
        return rows.joined(separator: "\n")
    }

    /// One PowerPoint slide's XML → its readable text: a paragraph (`</a:p>`) becomes a newline, a text run
    /// (`</a:t>`) a space, every tag is dropped and entities decoded. Same rule as the Word Finder's reader.
    static func slideText(_ xml: String) -> String {
        var s = xml.replacingOccurrences(of: "</a:p>", with: "\n").replacingOccurrences(of: "</a:t>", with: " ")
        s = s.replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
        s = decodeEntities(s)
        return s.split(separator: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.joined(separator: "\n")
    }

    private static func sharedStrings(_ xml: String?) -> [String] {
        guard let xml else { return [] }
        return allMatches("<si\\b[^>]*>(.*?)</si>", in: xml, group: 1).map { si in
            decodeEntities(allMatches("<t\\b[^>]*>(.*?)</t>", in: si, group: 1).joined())
        }
    }

    private static func cellValue(_ c: String, shared: [String]) -> String {
        let type = allMatches("<c\\b[^>]*\\bt=\"([a-z]+)\"", in: c, group: 1).first
        if type == "inlineStr" {
            return decodeEntities(allMatches("<t\\b[^>]*>(.*?)</t>", in: c, group: 1).joined())
        }
        guard let v = allMatches("<v\\b[^>]*>(.*?)</v>", in: c, group: 1).first else { return "" }
        if type == "s", let idx = Int(v.trimmingCharacters(in: .whitespaces)), shared.indices.contains(idx) { return shared[idx] }
        return decodeEntities(v)
    }

    private static func decodeEntities(_ s: String) -> String {
        var r = s
        for (e, c) in ["&amp;": "&", "&lt;": "<", "&gt;": ">", "&quot;": "\"", "&apos;": "'"] { r = r.replacingOccurrences(of: e, with: c) }
        return r
    }

    private static func allMatches(_ pattern: String, in s: String, group: Int = 0) -> [String] {
        guard let re = try? NSRegularExpression(pattern: pattern, options: [.dotMatchesLineSeparators, .caseInsensitive]) else { return [] }
        let ns = s as NSString
        return re.matches(in: s, range: NSRange(location: 0, length: ns.length)).compactMap { m in
            let r = m.range(at: group)
            return r.location == NSNotFound ? nil : ns.substring(with: r)
        }
    }

    static func from(text: String) -> Given? {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return nil }
        return Given(payload: .text(t), label: TextTidy.details(t).links.isEmpty ? "Some text" : "A link")
    }

    /// A tiny, dependency-free ZIP reader: pulls one entry's bytes out of a ZIP package (a .docx/.odt is
    /// one) by parsing the central directory and inflating the entry with Foundation's Compression
    /// framework. Enough for reading an Office/OpenDocument body; not a general archive extractor.
    enum Zip {
        /// One file inside the archive, as the central directory describes it.
        struct Entry: Identifiable { let id = UUID(); let name: String; let method: Int; let compSize: Int; let uncompSize: Int; let localOff: Int }

        /// Parse the central directory once: the raw bytes plus every entry. nil if it isn't a readable ZIP.
        private static func catalog(_ url: URL) -> (bytes: Data, entries: [Entry])? {
            // Read where it lies (mapped), so a zip bigger than the memory still opens.
            guard let d = try? Data(contentsOf: url, options: .alwaysMapped), d.count > 22 else { return nil }
            let n = d.count
            func u16(_ o: Int) -> Int { Int(d[o]) | (Int(d[o + 1]) << 8) }
            func u32(_ o: Int) -> Int { Int(d[o]) | (Int(d[o + 1]) << 8) | (Int(d[o + 2]) << 16) | (Int(d[o + 3]) << 24) }
            // End of central directory (0x06054b50), scanned from the end (a trailing comment is allowed).
            var eocd = -1, i = n - 22, minI = max(0, n - 22 - 65_535)
            while i >= minI { if u32(i) == 0x06054b50 { eocd = i; break }; i -= 1 }
            guard eocd >= 0 else { return nil }
            let count = u16(eocd + 10); var p = u32(eocd + 16)
            var entries: [Entry] = []
            for _ in 0..<count {
                guard p + 46 <= n, u32(p) == 0x02014b50 else { break }
                let method = u16(p + 10), compSize = u32(p + 20), uncompSize = u32(p + 24)
                let nameLen = u16(p + 28), extraLen = u16(p + 30), commentLen = u16(p + 32), localOff = u32(p + 42)
                let nameStart = p + 46
                guard nameStart + nameLen <= n else { break }
                let name = String(decoding: d[nameStart..<nameStart + nameLen], as: UTF8.self)
                entries.append(Entry(name: name, method: method, compSize: compSize, uncompSize: uncompSize, localOff: localOff))
                p = nameStart + nameLen + extraLen + commentLen
            }
            return (d, entries)
        }

        /// Every file path inside the archive, skipping directory entries.
        static func names(in url: URL) -> [String] {
            (catalog(url)?.entries ?? []).map(\.name).filter { !$0.hasSuffix("/") }
        }

        /// Extract one entry's raw bytes (any file type). nil if missing or stored with an unsupported method.
        static func entryData(in url: URL, named wanted: String) -> Data? {
            guard let (d, entries) = catalog(url), let e = entries.first(where: { $0.name == wanted }) else { return nil }
            let n = d.count
            func u16(_ o: Int) -> Int { Int(d[o]) | (Int(d[o + 1]) << 8) }
            func u32(_ o: Int) -> Int { Int(d[o]) | (Int(d[o + 1]) << 8) | (Int(d[o + 2]) << 16) | (Int(d[o + 3]) << 24) }
            guard e.localOff + 30 <= n, u32(e.localOff) == 0x04034b50 else { return nil }
            let dataStart = e.localOff + 30 + u16(e.localOff + 26) + u16(e.localOff + 28)
            guard dataStart + e.compSize <= n else { return nil }
            let comp = Data(d[dataStart..<dataStart + e.compSize])
            if e.method == 0 { return comp }
            if e.method == 8 { return inflate(comp, expected: e.uncompSize) }
            return nil
        }

        /// One entry's bytes decoded as UTF-8 text (how the Office/OpenDocument readers use it).
        static func entryText(in url: URL, named wanted: String) -> String? {
            entryData(in: url, named: wanted).flatMap { String(data: $0, encoding: .utf8) }
        }

        /// Raw DEFLATE inflate (ZIP method 8 stores a headerless deflate stream → COMPRESSION_ZLIB).
        private static func inflate(_ src: Data, expected: Int) -> Data? {
            let cap = (expected > 0 ? expected : src.count * 8) + 1024
            var dst = [UInt8](repeating: 0, count: cap)
            let produced = src.withUnsafeBytes { srcRaw -> Int in
                guard let sp = srcRaw.bindMemory(to: UInt8.self).baseAddress else { return 0 }
                return dst.withUnsafeMutableBufferPointer { dp in
                    compression_decode_buffer(dp.baseAddress!, cap, sp, src.count, nil, COMPRESSION_ZLIB)
                }
            }
            guard produced > 0 else { return nil }
            return Data(dst[0..<produced])
        }
    }

    /// Archive endings — a ZIP (or similar) holds other files; Tenzy works on what's inside, not the box.
    private static let archiveExts: Set<String> = ["zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zipx", "iso"]

    /// A ZIP we can open in-app (the reader handles ZIP, not rar/7z/tar). Drives the Unzip screen.
    static func isZip(_ url: URL) -> Bool { ["zip", "zipx"].contains(url.pathExtension.lowercased()) }

    /// Copy a security-scoped ZIP into a temp file the Unzip screen can read after the picker closes. nil if unreadable.
    static func stageZip(_ url: URL) -> URL? {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("tenzy-zip-\(UUID().uuidString).zip")
        return (try? FileManager.default.copyItem(at: url, to: tmp)) != nil ? tmp : nil
    }

}

/// Inline player for a video result — so a sped-up / trimmed / converted clip is watched in the app
/// before Save or share, the same way photos and PDFs already preview. The player is built once.
private struct VideoResultPreview: View {
    let url: URL
    @State private var player: AVPlayer?
    var body: some View {
        Group {
            if let player {
                VideoPlayer(player: player)
                    .frame(maxWidth: .infinity).frame(height: 240)
                    .clipShape(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            } else {
                Color.clear.frame(height: 1)
            }
        }
        .task { if player == nil { let p = await AVPlayer.loaded(url); if player == nil { player = p } } }
        .onDisappear { player?.pause() }
    }
}

/// A full audio player for a result — so a transcribed-to-voice / funny-voice / extracted-audio clip can be
/// heard, scrubbed and skipped before Save or share, instead of a bare "2.8 MB · WAV" or a play-only button.
/// A draggable progress bar, current/total time, and 15-second skip either way. Works on every phone.
final class AudioScrubModel: ObservableObject {
    @Published var current: Double = 0
    @Published var duration: Double = 0
    @Published var playing = false
    @Published var rate: Float = 1
    var dragging = false
    private var player: AVPlayer?
    private var token: Any?

    func start(_ url: URL) {
        guard player == nil else { return }
        let p = AVPlayer(url: url); player = p
        // Periodic observer fires on the main queue, so updating @Published here is safe for SwiftUI.
        token = p.addPeriodicTimeObserver(forInterval: CMTime(seconds: 0.2, preferredTimescale: 600), queue: .main) { [weak self] t in
            guard let self else { return }
            if !self.dragging { self.current = t.seconds }
            if let d = self.player?.currentItem?.duration.seconds, d.isFinite, d > 0 { self.duration = d }
        }
        NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: p.currentItem, queue: .main) { [weak self] _ in
            self?.playing = false; self?.current = 0; self?.player?.seek(to: .zero)
        }
    }
    func toggle() {
        guard let player else { return }
        if playing { player.pause() } else { if duration > 0, current >= duration - 0.1 { seek(0) }; player.playImmediately(atRate: rate) }
        playing.toggle()
    }
    func setRate(_ r: Float) { rate = r; if playing { player?.rate = r } }
    func skip(_ by: Double) { seek(min(max(current + by, 0), max(duration, 0))) }
    func seek(_ to: Double) { current = to; player?.seek(to: CMTime(seconds: to, preferredTimescale: 600)) }
    func stop() { player?.pause(); if let token { player?.removeTimeObserver(token); self.token = nil } }
}

struct AudioResultPreview: View {
    let url: URL
    /// Listening speed chips (for things read aloud).
    var speeds = false
    @StateObject private var m = AudioScrubModel()
    var body: some View {
        VStack(spacing: HandySpacing.s8) {
            HStack(spacing: HandySpacing.s24) {
                Button { m.skip(-15) } label: { Image(systemName: "gobackward.15").font(.nunito(size: 24)) }.buttonStyle(.plain).foregroundStyle(HandyColor.textSecondary)
                Button { m.toggle() } label: { Image(systemName: m.playing ? "pause.circle.fill" : "play.circle.fill").font(.nunito(size: 44)) }.buttonStyle(.plain).foregroundStyle(HandyColor.accent)
                Button { m.skip(15) } label: { Image(systemName: "goforward.15").font(.nunito(size: 24)) }.buttonStyle(.plain).foregroundStyle(HandyColor.textSecondary)
            }
            Slider(value: Binding(get: { m.current }, set: { m.current = $0 }), in: 0...max(m.duration, 0.1)) { editing in
                m.dragging = editing
                if !editing { m.seek(m.current) }
            }.tint(HandyColor.accent)
            HStack {
                Text(clock(m.current)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Spacer()
                Text(clock(m.duration)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            if speeds {
                HStack(spacing: 8) {
                    ForEach([Float(1), 1.25, 1.5, 2], id: \.self) { r in
                        Button { m.setRate(r) } label: {
                            Text(r == 1 ? "1×" : String(format: "%g×", r)).font(HandyFont.caption).padding(.horizontal, 10).padding(.vertical, 6)
                                .background(m.rate == r ? HandyColor.accent : HandyColor.surface, in: Capsule())
                                .foregroundStyle(m.rate == r ? Color.white : HandyColor.textPrimary)
                        }.buttonStyle(.plain).accessibilityIdentifier("listen-speed-\(r)")
                    }
                }
            }
        }
        .cardStyle(padding: HandySpacing.s12)
        .onAppear { m.start(url) }
        .onDisappear { m.stop() }
    }
    private func clock(_ s: Double) -> String {
        guard s.isFinite, s >= 0 else { return "0:00" }
        return String(format: "%d:%02d", Int(s) / 60, Int(s) % 60)
    }
}

/// Runs `work`, but gives up after `seconds` and returns nil instead of hanging forever — so a video
/// that stalls while downloading from iCloud (or a huge import) can never freeze the picker on an endless
/// "Getting it ready…". A generous limit, so a genuinely large local video still finishes and loads.
fileprivate func loadWithinTimeout<T: Sendable>(_ seconds: Double, _ work: @escaping @Sendable () async -> T?) async -> T? {
    // The real limit (Deadline), not a task group: a group waits for the stuck work to end before it returns.
    await Deadline.run(seconds, work) ?? nil
}

/// Tenzy Builder (M2): run a starter or saved tool, or build your own by stacking blocks.
/// Everything here is data over built-in blocks (see ChainRunner), nothing is downloaded or generated as code.
struct BuilderView: View {
    /// Opened from My stuff › My tools: show the saved tools straight away, and go back when they're closed.
    var openMine = false
    /// Opened from My stuff › Ready-made tools: show the ready-made list straight away, and go back when it's closed.
    var openReadyMade = false
    /// Opened from Settings › How Tenzy works › Show me one: a ready-made tool in the editor, steps working on a sample.
    var showDemo = false
    /// Which bottom tab this page is (Manan, 24 Nov: five tabs, each with its own soul). Home is the front door — say
    /// it, or start with what you have; Tools is every tool, by what it works on; Build is making your own.
    enum Face { case home, tools, build, category(String) }
    var face: Face = .home
    /// Shown as a page (Home › See all, My stuff › Build a helper), with its own way back.
    var asPage = false
    @Environment(\.dismiss) private var dismissPage
    @State private var mine: [Chain] = ChainStore.load()
    @State private var editing: Chain?
    @State private var running: Chain?
    @State private var flowSection: String?   // Home › See all: the section whose ready-made flows are showing
    @State private var note: String?
    /// Feedback shown inside the Templates sheet itself (the main `note` sits behind the sheet, unseen).
    @State private var pasteNote: String?
    /// What's on the clipboard right now (Text / Link / Image) for the Paste tile's subtitle, read with
    /// the prompt-free hasStrings/hasImages/hasURLs checks so showing it never triggers the iOS paste prompt.
    @State private var clipKind: String?
    @Environment(\.scenePhase) private var scenePhase
    @State private var ask = ""
    /// Whether the "Say what you need…" search field has the keyboard. While it does, Home holds its size instead of
    /// shrinking everything to fit above the keyboard (Manan: "everything changes and gets smaller when I use search").
    @FocusState private var askFocused: Bool
    /// What the matches are worked out from: the typed words once typing pauses (10 Dec, on Manan's iPhone: ranking
    /// every tool on each key press made a fast typist's letters go missing — "next friday" came out "next frid").
    @State private var askSettled = ""
    @State private var autorunsOn = 0
    /// The ask box's mic: say what you want instead of typing it (on the phone only).
    @StateObject private var askVoice = SpeechStream()
    /// 5 Dec (Home froze in every test group, stack in sayField → canDictate): this made a speech recogniser, a slow
    /// system call, on every redraw of Home. It is now worked out once per language, off the main thread, and kept.
    @State private var canDictate = false
    @State private var planning = false
    /// Filled by loadLists() once Home is up. Read here while the view was being made, they held the whole launch (22 Dec).
    @State private var sheets: [RunningList.Sheet] = []
    @State private var history: [HistoryItem] = []
    private func loadLists() async { sheets = await RunningList.load(); history = await RunHistory.load() }
    @State private var showHistory = false
    /// The tool being handed on as a link and a QR code.
    @State private var linking: Chain?
    @ObservedObject private var inbox = ToolInbox.shared
    /// The how-it-works card, until Got it. Never shown to automated runs, which expect the plain screen.
    @AppStorage("builder.introSeen") private var introSeen = false
    /// "What do you have?": narrows the starters to ones that begin with it. nil shows all.
    @State private var have: ChainKind?
    /// Shown at the top of the editor after Describe it, when the request was only half said.
    @State private var editHint: String?
    /// What Describe it understood, waiting for a yes, and what to do once its page has closed.
    @State private var planned: Planned?
    @State private var afterPlan: (() -> Void)?
    /// A remind-me sentence, already set (26 Nov): shown exactly as it will arrive, with Test and Undo.
    @State private var setReminder: OwnReminder?
    @State private var reminderBlocked = false
    @State private var renaming: Chain?
    /// "Put on Home Screen": the tool whose how-to is showing.
    @State private var homing: Chain?
    /// My tools "Select" mode: tick several, delete them together after a clear warning.
    @State private var selectingTools = false
    @State private var pickedTools: Set<String> = []
    @State private var confirmDelete: [String]?
    @State private var newName = ""
    /// "Start with what you have": the thing picked, waiting for a tool to be chosen for it.
    @State private var given: Given?
    @State private var shooting = false   // the Home camera is open
    @ObservedObject private var storeState = StoreManager.shared
    @State private var unzipping: UnzipTarget?
    @State private var anyPick: PhotosPickerItem?
    @State private var anyVideos: [PhotosPickerItem] = []
    @State private var anyPhotos: [PhotosPickerItem] = []
    @State private var pickingAny = false
    @State private var pickTypes: [UTType] = [.item]
    @State private var gettingReady = false
    // Everything past the two front-door actions lives one tap away, so the start stays one clean page.
    @State private var showMine = false
    /// A row in My tools opened something (Run, Edit, Rename…): My tools closed to make room, so it isn't a
    /// "close this page" and comes back once that thing is done.
    @State private var backToMine = false
    @State private var showTemplates = false
    /// "Show it once": the page, and what it worked out, opened in the editor once the page has closed.
    @State private var showingOnce = false
    @State private var onceSteps: Chain?
    @State private var editExample: ChainPayload?
    /// The Home category tab last picked, remembered between visits.
    @AppStorage("tenzy.homeTab") private var homeTab = "camera"
    @AppStorage(HomeShelves.businessKey) private var businessOn = false
    private var homeTabs: [HomeShelves.Shelf] { HomeShelves.tabs(business: businessOn) }
    private var currentTab: HomeShelves.Shelf { homeTabs.first { $0.id == homeTab } ?? homeTabs[0] }
    /// A short screen (an iPhone SE, a folded phone: under 760 points tall) gets the compact Home so a full tab of
    /// tools still fits without scrolling (23 Nov: on a 678-point screen the third row sat under the tab bar).
    private var shortScreen: Bool { UIScreen.main.bounds.height < 760 }
    /// A Business job: its ready-made chain runs straight away (the same runner as My tools), or its tool opens.
    private func openBusinessJob(_ j: HomeShelves.BusinessJob) {
        if let id = j.chain, let c = ChainTemplates.all.first(where: { $0.id == id }) { running = c }
        else if let t = j.tool { NotificationCenter.default.post(name: .openTool, object: t, userInfo: ["from": "category-business"]) }
    }
    /// "For you now" cards; a short screen shows only the most pressing one so a full tab still fits.
    @State private var forYou: [ForYou.Card] = []
    /// What Today for you is built from: the parked car and today's doses.
    @State private var facts = ForYou.Facts()
    private var shownCards: [ForYou.Card] { Launch.screenshots ? [] : Array(forYou.prefix(shortScreen ? 1 : ForYou.maxCards)) }
    /// Tools tab: the category a tile above was tapped for (the page scrolls to it), and the find-a-tool box.
    @State private var findTool = ""
    /// Ready for you: what Tenzy already noticed in the last two days' photos (a scam screenshot, a receipt, a flyer…).
    @State private var ready: [ReadyForYou.Item] = []
    private func loadReady() async {
        let r = await ReadyForYou.scan()
        withAnimation(.easeOut(duration: HandyMotion.fast)) { ready = r }
    }
    @State private var gathering = false
    private func loadForYou() async {
        guard !gathering else { return }   // the page appearing and the app becoming active both ask, together
        gathering = true; defer { gathering = false }
        await Launch.settled()
        let f = await ForYou.gather()
        let c = ForYou.cards(f, hidden: ForYou.hidden, off: ForYou.off)
        withAnimation(.easeOut(duration: HandyMotion.fast)) { forYou = c; facts = f }
    }
    /// The first-minute demo: until it's tried or dismissed, Home offers to show a real job on a sample.
    @AppStorage("tenzy.firstTry") private var triedFirst = false
    @State private var demoRun: Chain?

    var body: some View {
        // Scrolls when the page is taller than the phone (small phones, big text), so nothing ever sits under the
        // clock or behind another button.
        Group {
        if case .home = face { homeBody } else {
        ScrollViewReader { proxy in
        ScrollView {
        VStack(alignment: .leading, spacing: shortScreen ? 10 : HandySpacing.s16) {
            switch face {
            case .home: homeFace()
            case .tools: toolsFace
            case .build: buildFace
            case .category(let id): categoryFace(id)
            }
        }
        .frame(maxWidth: .infinity, alignment: .top)
        .padding(.horizontal, HandySpacing.gutter)
        .padding(.vertical, HandySpacing.s8)
        .id("page-top")
        }
        // Tapping the tab you're already on goes back to the top, as everywhere on iPhone.
        .onReceive(NotificationCenter.default.publisher(for: .tabReselected)) { _ in
            withAnimation(.spring(response: 0.4, dampingFraction: 0.85)) { proxy.scrollTo("page-top", anchor: .top) }
        }
        }
        .scrollDismissesKeyboard(.interactively)
        }
        }
        // 11 Dec: Settings › How Tenzy works › Show me one opened this page only for the demo; closing the demo left a
        // Home-looking page inside Settings with no tab bar. The page goes away with the demo.
        .sheet(isPresented: $showingOnce, onDismiss: { if let c = onceSteps { onceSteps = nil; editing = c } }) {
            NavigationStack {
                ShowOnceView { c, before, unsure in
                    editHint = unsure.map { L($0) }; editExample = before; onceSteps = c
                }
            }
        }
        .sheet(item: $editing, onDismiss: { editExample = nil; returnToMine(); if showDemo { dismissPage() } }) { c in
            NavigationStack {
                ChainEditor(chain: c, hint: editHint, example: editExample) { saved in
                    if let i = mine.firstIndex(where: { $0.id == saved.id }) { mine[i] = saved; persist(); editing = nil; editHint = nil }
                    else if BuilderLimits.canSave(savedCount: mine.count, isPremium: StoreManager.shared.isPremium) { mine.append(saved); persist(); editing = nil; editHint = nil }
                    else { proForSave() }   // keep the editor open so the built tool isn't lost; Save works again after upgrading
                }
            }
        }
        .sheet(item: $planned, onDismiss: { let go = afterPlan; afterPlan = nil; go?() }) { p in
            NavigationStack {
                PlanPage(p, onBuild: { c in buildPlanned(c) },
                         onChange: { c, hint in closePlan { editHint = hint; editing = c } },
                         onOpen: { b in closePlan { openInstead(b) } })
            }
        }
        .sheet(item: $running, onDismiss: returnToMine) { c in NavigationStack { ChainRunView(chain: c) } }
        .sheet(item: $demoRun, onDismiss: { Completion.holdPrompt(false) }) { c in
            NavigationStack { ChainRunView(chain: c, initial: .image(SampleAssets.person()), demo: true) }
                .onAppear { Completion.holdPrompt(true) }
        }
        .fullScreenCover(isPresented: $shooting) {
            // The Pro camera: a photo or a video, then what Tenzy can do with what was taken.
            if HomeCameraView.available {
                HomeCameraView { take in
                    shooting = false
                    guard let take else { return }
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                        switch take {
                        case .photo(let img): given = Given(payload: .image(img), label: "A photo you just took")
                        case .video(let u): given = Given(payload: .video(u), label: "A video you just took")
                        }
                    }
                }
            } else {
                // No camera (the simulator): the photo library stands in, so the flow still works.
                CameraShot { img in
                    shooting = false
                    guard let img else { return }
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { given = Given(payload: .image(img), label: "A photo you just took") }
                }
                .ignoresSafeArea()
            }
        }
        .sheet(item: $given) { g in
            if GuideView.skip.contains("all") { Text(verbatim: "What would you like to do?") }   // UI tests only: is it the guide or the sheet?
            else { GuideView(given: g, mine: mine) }
        }
        .sheet(item: $unzipping) { t in
            UnzipView(url: t.url) { g in
                // A file opened from inside the archive → close Unzip, then hand it to the tools.
                unzipping = nil
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { given = g }
            }
        }
        .alert(L("Name this tool"), isPresented: Binding(get: { renaming != nil }, set: { if !$0 { renaming = nil } })) {
            TextField(L("Name"), text: $newName)
            Button(L("Save")) {
                let name = newName.trimmingCharacters(in: .whitespacesAndNewlines)
                if let r = renaming, !name.isEmpty, let i = mine.firstIndex(where: { $0.id == r.id }) { mine[i].name = name; persist() }
                renaming = nil
            }
            Button(L("Cancel"), role: .cancel) { renaming = nil }
        }
        // 14 Dec (Manan's .vob, "Tenzy couldn't open that file"): whatever is picked — one file or several, any kind —
        // lands on its file page, Open first. Never a line on Home.
        .fileImporter(isPresented: $pickingAny, allowedContentTypes: pickTypes, allowsMultipleSelection: true) { r in
            guard case .success(let urls) = r, !urls.isEmpty else { return }
            landPicked(urls)
        }
        .task {
            guard case .home = face else { return }
            // UI tests: what the Files picker hands back to the File tile, through the very same path (-pickfile <path|path>).
            if let urls = FileLanding.testURLs("-pickfile") { try? await Task.sleep(nanoseconds: 1_500_000_000); landPicked(urls) }
            // UI tests: a copied file pasted with the Paste button (-pastefile <path>).
            if let urls = FileLanding.testURLs("-pastefile") {
                try? await Task.sleep(nanoseconds: 1_500_000_000)
                pasteHome(urls.compactMap { NSItemProvider(contentsOf: $0) })
            }
        }
        .onChange(of: anyPhotos) { _, items in
            // One photo or many: all of them go to the chooser together, in the order they were picked.
            guard !items.isEmpty else { return }
            anyPhotos = []; gettingReady = true; note = nil
            Diagnostics.shared.crumb("Build your own: picked \(items.count) photo\(items.count == 1 ? "" : "s")")
            Task {
                var picked: [(Data, String)] = []
                for it in items {
                    let ext = it.supportedContentTypes.first?.preferredFilenameExtension ?? "jpg"
                    if let d = await loadWithinTimeout(120, { await it.loadData() }) { picked.append((d, ext)) }
                }
                await takePhotos(picked, asked: items.count)
            }
        }
        .task {
            // UI tests: hand over N full-size phone photos through the very same path a real pick takes.
            guard Launch.uitest, let i = Launch.args.firstIndex(of: "-givephotos"), Launch.args.indices.contains(i + 1),
                  let n = Int(Launch.args[i + 1]), n > 0, given == nil else { return }
            gettingReady = true
            let picked = await Task.detached(priority: .userInitiated) { (0..<n).compactMap { k in BuilderView.testPhoto(k).map { ($0, "jpg") } } }.value
            await takePhotos(picked, asked: n)
        }
        .onChange(of: anyVideos) { _, items in
            // One video, as always; several go to the chooser together, in the order they were picked.
            guard !items.isEmpty else { return }
            anyVideos = []
            if items.count == 1 { anyPick = items[0]; return }
            gettingReady = true; note = nil
            Task {
                var urls: [URL] = []
                for it in items { if let m = await loadWithinTimeout(180, { await it.loadMovie() }) { urls.append(m.url) } }
                gettingReady = false
                if urls.isEmpty { note = "Those videos didn't load. If they're large iCloud videos, open them once in Photos to download them, then pick them again."; return }
                if urls.count < items.count { note = "\(items.count - urls.count) \(L("of those videos didn't load from iCloud. The others are ready."))" }
                landPicked(urls)
            }
        }
        .onChange(of: anyPick) { _, item in
            guard let item else { return }
            anyPick = nil; gettingReady = true; note = nil
            Task {
                var g: Given?
                let isMovie = item.supportedContentTypes.contains(where: { $0.conforms(to: .movie) })
                if isMovie {
                    // Never hang on a large or still-in-iCloud video: give it room, but always resolve.
                    if let movie = await loadWithinTimeout(180) { await item.loadMovie() } {
                        g = Given(payload: .video(movie.url), label: "A video")
                    }
                } else if let img = await loadWithinTimeout(120, { (await item.loadData()).flatMap(UIImage.init) }) {
                    g = Given(payload: .image(img), label: "A photo")
                }
                await MainActor.run {
                    gettingReady = false
                    if let g { given = g }
                    else if isMovie { note = "That video didn't load. If it's a large iCloud video, open it once in Photos to download it to this phone, then pick it again." }
                    else { note = "That photo didn't load. If it's a large iCloud photo, open it once in Photos to download it, then pick it again." }
                }
            }
        }
        .sheet(isPresented: $showHistory, onDismiss: { Task { await loadLists() } }) { NavigationStack { HistoryView() } }
        .sheet(item: $inbox.offered) { c in
            NavigationStack { ToolImportSheet(chain: c, room: BuilderLimits.canSave(savedCount: mine.count, isPremium: storeState.isPremium)) { mine.append(c); persist(); note = "Added \(c.name)." } }
        }
        .sheet(item: $linking, onDismiss: returnToMine) { c in NavigationStack { ToolLinkSheet(chain: c) } }
        .sheet(item: $homing, onDismiss: returnToMine) { c in
            NavigationStack {
                HomeScreenHowTo(chain: c, isFirst: mine.first?.id == c.id) {
                    mine.removeAll { $0.id == c.id }; mine.insert(c, at: 0); persist()
                }
            }
        }
        .sheet(isPresented: $showMine, onDismiss: { if openMine && !backToMine { dismissPage() } }) {
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: HandySpacing.s12) {
                        if let note {
                            Label(L(note), systemImage: "checkmark.circle").font(HandyFont.caption).foregroundStyle(HandyColor.accent)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        // Build my own, first and obvious (Manan, 23 Nov: "My tools page should have a button that says build my own").
                        if !selectingTools {
                            Button { fromMine { editHint = nil; editing = Chain(id: UUID().uuidString, name: "", steps: []) } } label: {
                                HStack(spacing: HandySpacing.s12) {
                                    Group {
                                        if let art = UIImage(named: "art-ui-build") {
                                            Image(uiImage: art).resizable().scaledToFit().padding(3)
                                        } else {
                                            Image(systemName: "wand.and.stars").font(.nunito(size: 22, weight: .bold)).foregroundStyle(.white)
                                        }
                                    }
                                    .frame(width: 48, height: 48)
                                    .background(.white.opacity(0.18), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                                    .accessibilityHidden(true)
                                    VStack(alignment: .leading, spacing: 3) {
                                        Text(L("Build my own helper")).font(HandyFont.bodyStrong).foregroundStyle(.white)
                                        Text(L("Start from a photo, a PDF, a video, a recording, text — or a reminder."))
                                            .font(HandyFont.caption).foregroundStyle(.white.opacity(0.85)).fixedSize(horizontal: false, vertical: true)
                                    }
                                    Spacer(minLength: 0)
                                    Image(systemName: "plus.circle.fill").font(.nunito(size: 22, weight: .semibold)).foregroundStyle(.white)
                                }
                                .padding(HandySpacing.s16)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(PostTileGround(hex: 0x7B5CFF, icon: "wand.and.stars"))
                                .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                            }
                            .buttonStyle(.plain).accessibilityIdentifier("mine-build-own")
                        }
                        // Recently used (Manan, 4 Dec): the tools opened last, newest first, one tap to go back to them.
                        let recent = HomePicks.recent.compactMap { id in TOOLS.first { $0.id == id } }.prefix(5)
                        if !selectingTools && !recent.isEmpty {
                            Text(L("Recently used")).font(.system(size: 19, weight: .bold, design: .serif)).foregroundStyle(HandyColor.textPrimary)
                                .padding(.top, 4).accessibilityAddTraits(.isHeader)
                            ForEach(Array(recent)) { t in
                                Button { fromMine { NotificationCenter.default.post(name: .openTool, object: t.id, userInfo: ["from": "builder"]) } } label: {
                                    ActionRow(icon: t.icon, tint: Color(hex: HomeShelves.shelf(of: t.id)?.hex ?? 0x7B5CFF), art: ToolArt.image(t.id),
                                              title: L(HomeShelves.jobName(t.id) ?? t.name), line: L(t.blurb), tool: t.id)
                                }
                                .buttonStyle(.plain).accessibilityIdentifier("recent-\(t.id)")
                            }
                            Text(L("Helpers you made")).font(.system(size: 19, weight: .bold, design: .serif)).foregroundStyle(HandyColor.textPrimary)
                                .padding(.top, 4).accessibilityAddTraits(.isHeader)
                        }
                        if mine.isEmpty {
                            Text(L("Nothing saved yet — the tools you build land here."))
                                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }
                        VStack(alignment: .leading, spacing: HandySpacing.s12) {
                        ForEach(mine) { c in
                            if selectingTools {
                                Button { if pickedTools.contains(c.id) { pickedTools.remove(c.id) } else { pickedTools.insert(c.id) } } label: {
                                    HStack(spacing: HandySpacing.s12) {
                                        Image(systemName: pickedTools.contains(c.id) ? "checkmark.circle.fill" : "circle")
                                            .font(.nunito(size: 24)).foregroundStyle(pickedTools.contains(c.id) ? HandyColor.accent : HandyColor.textSecondary)
                                        if let f = c.steps.first { BlockBadge(block: f.block) }
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(L(ChainText.displayName(c))).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(2).multilineTextAlignment(.leading)
                                            if let when = c.schedule {
                                                Label(when.label(uses24h: ToolSchedules.uses24h), systemImage: "bell").font(HandyFont.caption).foregroundStyle(HandyColor.accent)
                                            }
                                        }
                                        Spacer(minLength: 0)
                                    }.cardStyle(padding: HandySpacing.s12)
                                }
                                .buttonStyle(.plain)
                                .accessibilityAddTraits(pickedTools.contains(c.id) ? [.isButton, .isSelected] : .isButton)
                                .accessibilityIdentifier("pick-mine-\(c.id)")
                                .swipeCell(c.id, in: "mine-list")
                            } else {
                                row(c, mine: true)
                            }
                        }
                        }
                        .swipeToSelect(selectingTools ? mine.map(\.id) : [], selected: $pickedTools, in: "mine-list")
                        if !sheets.isEmpty {
                            NavigationLink { SheetsView() } label: { subLinkRow("My sheets", sheets.count == 1 ? "1 sheet your tools add to" : "\(sheets.count) sheets your tools add to", "tablecells") }.buttonStyle(.plain)
                        }
                        if !history.isEmpty {
                            NavigationLink { HistoryView() } label: { subLinkRow("Recent results", history.count == 1 ? "The last thing a tool made" : "The last \(history.count) things your tools made", "clock.arrow.circlepath") }.buttonStyle(.plain)
                        }
                    }.padding(HandySpacing.gutter)
                }
                .navigationTitle(L("My helpers")).navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        if !mine.isEmpty {
                            Button(selectingTools ? L("Cancel") : L("Select")) { selectingTools.toggle(); pickedTools = [] }
                                .accessibilityIdentifier("mine-select")
                        }
                    }
                    ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { selectingTools = false; pickedTools = []; showMine = false } }
                }
                .safeAreaInset(edge: .bottom) {
                    if selectingTools {
                        HStack(spacing: HandySpacing.s12) {
                            Button(pickedTools.count == mine.count ? L("Select none") : L("Select all")) {
                                pickedTools = pickedTools.count == mine.count ? [] : Set(mine.map(\.id))
                            }.textButton()
                            Spacer()
                            Button(role: .destructive) { confirmDelete = Array(pickedTools) } label: {
                                Label(pickedTools.isEmpty ? L("Delete") : "\(L("Delete")) \(pickedTools.count)", systemImage: "trash")
                            }
                            .buttonStyle(.borderedProminent).tint(HandyColor.danger).disabled(pickedTools.isEmpty)
                            .accessibilityIdentifier("mine-delete")
                        }
                        .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s8)
                        .background(HandyColor.surface)
                    }
                }
                .confirmationDialog(deleteTitle, isPresented: Binding(get: { confirmDelete != nil }, set: { if !$0 { confirmDelete = nil } }), titleVisibility: .visible) {
                    Button(deleteButton, role: .destructive) { deleteTools(confirmDelete ?? []) }
                    Button(L("Keep them"), role: .cancel) { confirmDelete = nil }
                } message: { Text(deleteMessage) }
            }
        }
        .sheet(isPresented: $showTemplates, onDismiss: { pasteNote = nil; if openReadyMade && editing == nil { dismissPage() } }) {
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: HandySpacing.s12) {
                        HStack {
                            Button { editHint = nil; editing = Chain(id: UUID().uuidString, name: "", steps: []); showTemplates = false } label: { Label(L("Blank"), systemImage: "plus") }.font(HandyFont.caption)
                            Spacer()
                            HStack(spacing: 6) {
                                Text(L("Add a shared tool")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                                PasteTextButton { clip in
                                    if let c = ToolLink.chain(from: clip) {
                                        // Its steps are shown before it's added, once this list has closed.
                                        pasteNote = nil; showTemplates = false
                                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { ToolInbox.shared.offered = c }
                                    } else {
                                        pasteNote = "That's not a Tenzy tool link. Use a tool's “Copy to share” button, then tap Add a shared tool."
                                    }
                                }
                                .accessibilityHint(L("Adds a tool someone sent you. Copy their link first."))
                            }
                        }
                        Text(L("Got a Tenzy tool from a friend? Copy the link they sent, then tap Add a shared tool. To send one of yours, open My tools and choose Copy to share."))
                            .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                        // Checked without reading the clipboard (no paste prompt): if something is copied, say so.
                        if UIPasteboard.general.hasURLs || UIPasteboard.general.hasStrings {
                            Label(L("You have something copied. If it's a Tenzy tool link, tap Add a shared tool."), systemImage: "doc.on.clipboard")
                                .font(HandyFont.micro).foregroundStyle(HandyColor.accent).fixedSize(horizontal: false, vertical: true)
                        }
                        if let pasteNote {
                            Text(pasteNote).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .transition(.opacity)
                        }
                        Segments(L("What do you have?"), selection: $have) {
                            Text(L("All")).tag(ChainKind?.none)
                            Text(L("Photo")).tag(ChainKind?.some(.image))
                            Text(L("Text")).tag(ChainKind?.some(.text))
                            Text(L("Video")).tag(ChainKind?.some(.video))
                            Text(L("Sound")).tag(ChainKind?.some(.audio))
                            Text(L("PDF")).tag(ChainKind?.some(.pdf))
                        }.accessibilityIdentifier("starter-filter")
                        if have == nil {
                            bigJobsSection
                            ForEach(Array(BuilderIntro.sections().enumerated()), id: \.offset) { _, sec in
                                let list = sec.chains.filter { $0.unavailable == nil }
                                if !list.isEmpty {
                                    Text(L(sec.title)).font(HandyFont.cardTitle).padding(.top, HandySpacing.s8)
                                        .frame(maxWidth: .infinity, alignment: .leading).accessibilityAddTraits(.isHeader)
                                    templateGrid(list)
                                }
                            }
                        } else {
                            templateGrid(BuilderIntro.jobsFirst(BuilderIntro.starters(for: have)).filter { $0.unavailable == nil })
                        }
                    }.padding(HandySpacing.gutter)
                }
                .navigationTitle(L("Ready-made tools")).navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { showTemplates = false } } }
            }
        }
        .onChange(of: renaming?.id) { _, now in if now == nil { returnToMine() } }   // Rename from My tools → back to the list
        .onChange(of: running?.id) { _, now in if now == nil { Task { await loadLists() } } }   // a run may have added to a sheet, and to the recent results
        .onChange(of: given?.id) { _, now in if now == nil { Task { await loadLists() } } }
        .onAppear {
            openReminded()
            // Store screenshots: open the Templates or My tools sheet straight away.
            // Screenshots of each Home tab: -route hometab-pdf opens Home on that tab.
            if Launch.screenshots, let r = Launch.route, r.hasPrefix("hometab-") { homeTab = String(r.dropFirst("hometab-".count)) }
            if Launch.screenshots, Launch.route == "templates" { showTemplates = true }
            if Launch.screenshots, Launch.route == "mytools" { showMine = true }
            // Store video: the warm-up run tried the demo already; show the card again for the take.
            if Launch.uitest, Launch.args.contains("-resetfirsttry") { triedFirst = false }
            // UI tests: one saved tool to run from My tools (a fresh simulator has none).
            // (Other UI tests may have saved tools on the same simulator, so add it by id rather than only when empty.)
            if Launch.uitest, Launch.args.contains("-seedtool"), let t = ChainTemplates.all.first(where: { $0.id == "photo-under-2mb" }),
               !mine.contains(where: { $0.id == t.id }) { mine.insert(t, at: 0); persist() }
            if openMine { showMine = true }
            if openReadyMade { showTemplates = true }
            if showDemo, var demo = ChainTemplates.all.first(where: { $0.id == BuilderIntro.demoID }) {
                demo.id = UUID().uuidString; demo.name += " (mine)"; editing = demo
            }
            // Store screenshots: a video handed over, so "What to do with it" shows the video page.
            if Launch.screenshots, Launch.route == "guidevideo" {
                Task { if let u = await SampleAssets.movie() { given = Given(payload: .video(u), label: "A video") } }
            }
            if Launch.screenshots, Launch.route == "describebuilt" {
                ask = "Shrink a photo under 1 MB, remove the location and email it"
                DispatchQueue.main.asyncAfter(deadline: .now() + 1) { buildFromAsk() }
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .buildThis)) { _ in
            // "Every time I …" said on a file's page: the sentence is built here, once that page has closed.
            guard let words = BuildThis.words else { return }
            BuildThis.words = nil; ask = words
            NotificationCenter.default.post(name: .showTab, object: RootTab.home.rawValue)
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { buildFromAsk() }
        }
        .onReceive(NotificationCenter.default.publisher(for: .openTool)) { _ in
            // A tool opened from a link was saved before this arrived, so pick it up.
            let saved = ChainStore.load()
            if saved.count > mine.count, let added = saved.last { mine = saved; note = "Added \(added.name)." }
            openReminded()
        }
    }

    // MARK: deleting tools — always confirmed, because a deleted tool and its reminders can't come back

    private var deleting: [Chain] { mine.filter { (confirmDelete ?? []).contains($0.id) } }
    private var deleteTitle: String {
        deleting.count == 1 ? "\(L("Delete")) \u{201C}\(ChainText.displayName(deleting[0]))\u{201D}?" : "\(L("Delete")) \(deleting.count) \(L("tools?"))"
    }
    private var deleteButton: String { deleting.count == 1 ? L("Delete tool") : "\(L("Delete")) \(deleting.count) \(L("tools"))" }
    private var deleteMessage: String {
        let reminders = deleting.filter { $0.schedule != nil }.count
        var m = L("It goes to Recently deleted for 30 days.")
        if reminders > 0 { m += " " + (reminders == 1 ? L("Its reminder will stop too.") : "\(reminders) \(L("reminders will stop too."))") }
        m += " " + L("They also leave the My Tools widget and Shortcuts.")
        return m
    }
    private func deleteTools(_ ids: [String]) {
        let n = mine.filter { ids.contains($0.id) }.count
        for c in mine where ids.contains(c.id) { AppBin.keep(.tool, title: c.name, item: c) }   // Recently deleted, 30 days
        mine.removeAll { ids.contains($0.id) }
        persist()   // also cancels their reminders and refreshes the widget
        confirmDelete = nil; pickedTools = []; selectingTools = false
        note = n == 1 ? "Deleted 1 tool." : "Deleted \(n) tools."
        HandyHaptics.success()
    }

    /// An action from a row in My tools that opens its own screen: My tools is itself a sheet, and iPhone can't
    /// show a second sheet from behind it — so close My tools first, then open the next one.
    /// Whatever a My tools row opened has closed → back to My tools, where the person was.
    private func returnToMine() {
        guard backToMine else { return }
        backToMine = false
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { showMine = true }
    }

    private func fromMine(_ act: @escaping () -> Void) {
        guard showMine else { act(); return }
        backToMine = true
        showMine = false
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) { act() }
    }

    /// Picked photos → the chooser. Keeps the original files (hidden details and all) but only small copies
    /// on screen: twenty 48-megapixel photos held as full images is gigabytes, and the phone ends the app.
    @MainActor private func takePhotos(_ picked: [(Data, String)], asked: Int) async {
        let made: [(UIImage, ChainPayload)] = await Task.detached(priority: .userInitiated) {
            picked.compactMap { d, ext -> (UIImage, ChainPayload)? in
                guard let small = autoreleasepool(invoking: { UIImage.downsampled(d, maxDimension: FileLanding.shown(of: picked.count)) }) else { return nil }
                return (small, ChainPayload.isPhoto(ext) ? .file(d, ext: ext) : .image(BigPhoto.open(d) ?? small))
            }
        }.value
        gettingReady = false
        guard let firstFile = made.first?.1 else {
            note = asked == 1 ? "That photo didn't load. If it's a large iCloud photo, open it once in Photos to download it, then pick it again."
                              : "Those photos didn't load. If they're large iCloud photos, open them once in Photos to download them, then pick again."
            return
        }
        if made.count < asked { note = "\(asked - made.count) of the photos didn't load, so Tenzy went ahead with \(made.count)." }
        Diagnostics.shared.crumb("Build your own: chooser with \(made.count) photo\(made.count == 1 ? "" : "s")")
        given = Given(payload: firstFile, label: made.count == 1 ? "A photo" : "\(made.count) photos",
                      more: made.dropFirst().map(\.0), moreFiles: made.dropFirst().map(\.1))
    }

    /// A full-size 4032×3024 JPEG, like a phone camera's, with a different picture each time (UI tests only).
    nonisolated static func testPhoto(_ k: Int) -> Data? {
        let size = CGSize(width: 4032, height: 3024)
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        let img = UIGraphicsImageRenderer(size: size, format: f).image { ctx in
            let hues: [CGFloat] = [0.05, 0.33, 0.6, 0.85, 0.15, 0.5]
            UIColor(hue: hues[k % hues.count], saturation: 0.5, brightness: 0.85, alpha: 1).setFill()
            ctx.fill(CGRect(origin: .zero, size: size))
            UIColor.white.setFill()
            ctx.cgContext.fillEllipse(in: CGRect(x: 1200 + CGFloat(k * 60), y: 700, width: 1600, height: 1600))
        }
        return img.jpegData(compressionQuality: 0.85)
    }

    /// Saves the tools and keeps the phone's reminders and the home-screen widget in step with them.
    private func persist() { ChainStore.save(mine); ToolSchedules.sync(mine); WidgetCenter.shared.reloadTimelines(ofKind: "ToolsWidget") }

    /// Free keeps a couple of your own tools; Pro lifts the cap. Shown when a free user tries to save past it.
    private func proForSave() {
        note = "Free keeps \(BuilderLimits.freeSaved) of your own tools. Go Pro to save as many as you like."
        NotificationCenter.default.post(name: .showPaywall, object: nil)
    }

    // MARK: - Home: the front door

    /// Home (Manan, 24 Nov: "this page is our face — wow and a powerful platform"): Tenzy's own hero with the say-it line
    /// inside it, then start with what you have, what today needs, the tools people reach for most, and the way to every
    /// tool. The category grid moved to its own Tools tab, which ends the doubles (Photo and Photos, PDF and Files).
    /// Home never scrolls (Manan, 1 Dec: "the home page has a scroll bar, that should not happen — adjust the display so it
    /// fills the page without scrolling"). It is drawn at the roomiest of five sizes that fits the space the phone gives it,
    /// so a big phone is filled and a smaller one is tightened. Only a phone too small for even the tightest size (or huge
    /// text) scrolls, so nothing is ever cut off.
    private var homeBody: some View {
        let pad = { (v: AnyView) in v.frame(maxWidth: .infinity, alignment: .top).padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s8) }
        // One Home, never several drawn copies (4 Dec: ViewThatFits kept a hidden copy of every size, so a tap or the
        // keyboard could land on a copy that isn't on screen, and the say-it box lost focus when the keyboard switched sizes).
        // Pure scale ladder — no step changes the CONTENT. Earlier the last two steps flipped Most loved from 6 tiles
        // to 3 mid-fit, which Manan saw as the Home "drawing 6 then dropping to 3" flicker on a tab change.
        return FitSteps(steps: [(1.1, false), (1.0, false), (0.94, false), (0.88, false), (0.82, false), (0.76, false), (0.7, false)],
                        minScale: 0.7, resetKey: "\(ask.isEmpty)|\(shownCards.count)|\(ready.count)|\(note ?? "")|\(canDictate)|\(quickAnswer != nil)", fill: true, freeze: askFocused, keepSize: !ask.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty) { k, compact in
            pad(AnyView(homeFace(k, compact: compact)))
        }
        .frame(maxHeight: .infinity, alignment: .top)
        // The keyboard must NOT shrink Home: without this the search keyboard cut the available height and FitSteps
        // re-fit the whole page to a smaller scale, so every font/tile "became small" the moment you tapped search.
        // Ignoring the keyboard's safe area keeps Home at its size; the keyboard just overlays the lower cards.
        .ignoresSafeArea(.keyboard, edges: .bottom)
        .id("page-top")
        // Once for Home, not once per size it is drawn at (switching sizes re-ran the load and could bring a dismissed card back).
        .onAppear { refreshClipKind() }
        .onChange(of: scenePhase) { _, p in if p == .active { refreshClipKind(); Task { await loadForYou(); await loadReady() } } }
        .task { await loadForYou() }
        .task { await loadLists() }
        .task { await loadReady() }
        .task(id: askVoice.locale.identifier) {
            let id = askVoice.locale.identifier
            canDictate = await Task.detached(priority: .utility) { SpeechStream.canDictateOnDevice(id) }.value
        }
        .onReceive(NotificationCenter.default.publisher(for: UIPasteboard.changedNotification)) { _ in refreshClipKind() }
    }

    /// `k` is how roomy Home is drawn (1 = as designed). Home must fit the phone with no scrolling, so it is drawn at the
    /// roomiest size that fits (see `homeBody`); a phone too small even for the tightest falls back to scrolling.
    private func homeFace(_ k: CGFloat = 1, compact: Bool = false) -> some View {
        VStack(alignment: .leading, spacing: (shortScreen ? 12 : 16) * k) {
            brandHero(k)
            if let qa = quickAnswer { quickAnswerCard(qa) }
            readyNow
            if let r = setReminder { reminderCard(r) }
            if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            haveRow(k)
            gettingReadyRow
            // The Figma design (Manan, 12 Dec: "looks perfect"), the same on iPhone and Android: Today for you (the car
            // and the next dose, side by side, or the way to set them up), then Most loved, then one helpful tool this
            // person hasn't opened yet (Manan, 12 Dec: "show a tool they haven't used"). The tiles take whatever room is
            // left, so Home is full to the tab bar whatever cards are up (12 Dec, his iPhone: two cards left a gap).
            TodayForYou(car: Launch.screenshots ? nil : facts.car, dose: Launch.screenshots ? nil : TodayForYou.nextDose(facts), k: k) {
                Task { await loadForYou() }
            }
            // One more card at most: a photo Tenzy got ready, or what else today needs (a bill, a birthday…).
            let extra = shownCards.filter { $0.kind != .car && $0.kind != .dose }
            if let r = ready.first { readyCard(r) }
            else if let c = extra.first { ForYouCards(cards: [c]) { Task { await loadForYou() } } }
            lovedRow(k, rows: 1)   // always 3 tiles, one row (Manan) — no 6↔3 flip, so no flicker
            if let t = TryNew.suggestion(used: Set(ToolDays.all().keys).union(HomePicks.uses.keys), day: ToolDays.day(Date())) {
                TryNewCard(pick: t)
            }
        }
    }

    /// One thing Tenzy prepared: the photo, what it is, one button that does it, and Not now.
    private func readyCard(_ r: ReadyForYou.Item) -> some View {
        let w = ReadyForYou.words(r.kind)
        let scam = r.kind == .scam
        return HStack(spacing: HandySpacing.s12) {
            ReadyThumb(id: r.id).frame(width: 52, height: 52).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Label(L("Ready for you"), systemImage: "sparkles").font(.nunito(size: 11, weight: .semibold))
                    .foregroundStyle(scam ? HandyColor.danger : HandyColor.accent)
                Text(L(w.title)).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1).minimumScaleFactor(0.85)
                Text(L(w.line)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.85)
            }
            Spacer(minLength: 0)
            VStack(spacing: 4) {
                Button { Task { await openReady(r) } } label: { Text(L(w.button)).font(.nunito(size: 13, weight: .semibold)).lineLimit(1) }
                    .compactButton().accessibilityIdentifier("ready-open")
                Button { ReadyForYou.markDone(r.id); withAnimation { ready.removeAll { $0.id == r.id } } } label: {
                    Text(L("Not now")).font(.nunito(size: 12)).foregroundStyle(HandyColor.textSecondary).frame(minHeight: 28)
                }.buttonStyle(.plain).accessibilityIdentifier("ready-dismiss")
            }
        }
        .padding(HandySpacing.s12)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke((scam ? HandyColor.danger : HandyColor.accent).opacity(0.5), lineWidth: 1))
        .accessibilityElement(children: .contain).accessibilityIdentifier("home-ready")
    }

    /// Opens what the card offers with its photo already in: the tool that answers it, or the photo's choices with the
    /// right one suggested first. Handled once — it doesn't come back.
    private func openReady(_ r: ReadyForYou.Item) async {
        guard let a = ReadyForYou.asset(r.id), let img = await PhotoFinder.image(a, side: 2600) else {
            note = "That photo couldn't be opened — it may have been deleted."; ReadyForYou.markDone(r.id); ready.removeAll { $0.id == r.id }; return
        }
        ReadyForYou.markDone(r.id)
        withAnimation { ready.removeAll { $0.id == r.id } }
        if let t = ReadyForYou.tool(r.kind) {
            ToolHandoff.shared.put(.image(img), for: t)
            NotificationCenter.default.post(name: .openTool, object: t, userInfo: ["from": "builder"])
        } else {
            given = Given(payload: .image(img), label: r.kind == .receipt ? "A receipt" : "A photo")
        }
    }

    /// Light header (4 Dec redesign): the Tenzy mark and name, its promise, and the say-it box with its mic.
    private func brandHero(_ k: CGFloat = 1) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12 * k) {
            HStack(spacing: HandySpacing.s12) {
                TenzyMark(size: (shortScreen ? 38 : 44) * min(k, 1))
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: "Tenzy").font(.system(size: shortScreen ? 30 : 34, weight: .bold, design: .serif)).foregroundStyle(HandyColor.textPrimary)
                        .lineLimit(1).accessibilityAddTraits(.isHeader)
                    // The first-visit "See it work" takes the promise's place, so Home still fits one screen (28 Nov).
                    if offerFirstTry { firstTry } else {
                        Text(L("The Everything App")).font(.nunito(size: 14, weight: .medium)).foregroundStyle(HandyColor.textSecondary)
                            .lineLimit(1).minimumScaleFactor(0.8)
                    }
                }
                Spacer(minLength: 0)
            }
            sayField(onBrand: true)
        }
    }

    /// Most loved: three everyday jobs in one row, and the way to every tool ("All helpers"). The tiles grow into
    /// whatever room is left, so nothing sits blank under them. One row only, so Home never flips tile counts mid-fit.
    private func lovedRow(_ k: CGFloat = 1, rows: Int) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8 * k) {
            HStack(alignment: .firstTextBaseline) {
                Text(L("Most loved")).font(.system(size: 21, weight: .bold, design: .serif)).foregroundStyle(HandyColor.textPrimary)
                    .lineLimit(1).minimumScaleFactor(0.8).accessibilityAddTraits(.isHeader)
                Spacer()
                NavigationLink(value: "allhelpers") {
                    HStack(spacing: 3) {
                        Text(L("All helpers")).font(.nunito(size: 14, weight: .semibold))
                        Image(systemName: "chevron.right").font(.nunito(size: 12, weight: .bold))
                    }
                    .foregroundStyle(HandyColor.accent).frame(minHeight: 36).contentShape(Rectangle())
                }
                .buttonStyle(.plain).accessibilityIdentifier("home-browse")
            }
            LovedGrid(picks: Array(HomeLoved.picks.prefix(rows * 3)), rows: rows, base: max(120, 138 * k), gap: 8 * k,
                      locked: { id in !storeState.isPremium && (TOOLS.first { $0.id == id }?.pro ?? false) })
        }
    }

    /// Start with what you have: five pastel tiles — the thing you hold decides the tools offered — and Paste beside the title.
    private func haveRow(_ k: CGFloat = 1) -> some View {
        let h = max(70, (shortScreen ? 80 : 92) * k)
        return VStack(alignment: .leading, spacing: HandySpacing.s8 * k) {
            HStack {
                Text(L("Start with what you have")).font(.system(size: 21, weight: .bold, design: .serif)).foregroundStyle(HandyColor.textPrimary)
                    .lineLimit(1).minimumScaleFactor(0.8).accessibilityAddTraits(.isHeader)
                Spacer(minLength: 6)
                pasteTile
            }
            HStack(spacing: 8) {
                // Our own photo grid: big tiles, tap or swipe a finger across to pick several (Manan, 22 Nov), originals kept.
                SmartPhotoFilesButton(kind: .any, max: 20, picked: { files in
                    guard !files.isEmpty else { return }
                    gettingReady = true; note = nil
                    Task { await takePhotos(files, asked: files.count) }
                }) { HaveTile(kind: "photo", title: "Photo", icon: "photo.on.rectangle.angled", hex: 0xF97316, height: h) }.buttonStyle(.plain).accessibilityIdentifier("have-photo")
                TenzyPhotosPicker(selection: $anyVideos, maxSelectionCount: 20, selectionBehavior: .ordered, matching: .videos) { HaveTile(kind: "video", title: "Video", icon: "play.fill", hex: 0xEC4899, height: h) }
                    .buttonStyle(.plain).accessibilityIdentifier("have-video")
                Button { pickTypes = [.pdf]; pickingAny = true } label: { HaveTile(kind: "pdf", title: "PDF", icon: "doc.richtext.fill", hex: 0x8B5CF6, height: h) }
                    .buttonStyle(.plain).accessibilityIdentifier("have-pdf")
                Button { pickTypes = audioImportTypes; pickingAny = true } label: { HaveTile(kind: "audio", title: "Audio", icon: "waveform", hex: 0x10B981, height: h) }
                    .buttonStyle(.plain).accessibilityIdentifier("have-audio")
                Button { pickTypes = [.item]; pickingAny = true } label: { HaveTile(kind: "file", title: "File", icon: "folder.fill", hex: 0x3B82F6, height: h) }
                    .buttonStyle(.plain).accessibilityIdentifier("have-file")
            }
        }
    }

    @ViewBuilder private var gettingReadyRow: some View {
        if gettingReady {
            HStack(spacing: HandySpacing.s8) {
                BusySpinner()
                Text(L("Got it — getting your file ready. A large or iCloud video can take a moment.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(HandySpacing.s12)
            .background(HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
    }

    /// The twelve jobs on Home (HomePicks): the ones most people reach for first, then the ones this person really uses.
    static var popular: [String] { HomePicks.starters.map(\.id) }
    private func popularRow(_ k: CGFloat = 1) -> some View {
        let picks = HomePicks.current { id in
            TOOLS.first { $0.id == id }.map { t in (L(t.name), t.icon, HomeShelves.shelf(of: t.id)?.hex ?? 0x7B5CFF) }
        }
        return VStack(alignment: .leading, spacing: HandySpacing.s8 * k) {
            HStack(alignment: .firstTextBaseline) {
                SectionLabel(text: "Most loved", icon: "heart.fill")
                Spacer()
                Text(L("Learns what you use")).font(.nunito(size: 11, weight: .medium)).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 4), spacing: 8 * k) {
                ForEach(picks) { p in
                    if p.id == "myreminders" {
                        NavigationLink(value: "myreminders") { HomePickTile(pick: p, locked: false, height: pickHeight(k)) }
                            .buttonStyle(.plain).accessibilityIdentifier("popular-\(p.id)")
                            .simultaneousGesture(TapGesture().onEnded { HomePicks.noteUse(p.id) })
                    } else {
                        Button { NotificationCenter.default.post(name: .openTool, object: p.id, userInfo: ["from": "builder"]) } label: {
                            HomePickTile(pick: p, locked: !storeState.isPremium && (TOOLS.first { $0.id == p.id }?.pro ?? false), height: pickHeight(k))
                        }
                        .buttonStyle(.plain).accessibilityIdentifier("popular-\(p.id)")
                    }
                }
            }
        }
    }
    /// Under the categories (Manan, 30 Nov: "empty space at the bottom — add good options that don't repeat"): eight helpers
    /// that aren't among Most loved and that people often don't know to look for, then the daily autoruns. Nothing shown
    /// here is shown above it.
    private func morePowerRow(_ k: CGFloat = 1, compact: Bool = false) -> some View {
        let above = Set(HomePicks.current { id in TOOLS.first { $0.id == id }.map { t in (L(t.name), t.icon, HomeShelves.shelf(of: t.id)?.hex ?? 0x7B5CFF) } }.map(\.id))
        let more: [HomePicks.Pick] = [
            HomePicks.Pick(id: "identify", title: "What is it?", icon: "viewfinder.circle.fill", hex: 0x10B981),
            HomePicks.Pick(id: "memory", title: "Find a photo", icon: "magnifyingglass", hex: 0x8B5CF6),
            HomePicks.Pick(id: "shield", title: "Scam check", icon: "shield.lefthalf.filled", hex: 0xEF4444),
            HomePicks.Pick(id: "menu", title: "Read a menu", icon: "fork.knife", hex: 0xF59E0B),
            HomePicks.Pick(id: "studio", title: "Fix a photo", icon: "wand.and.stars", hex: 0xEC4899),
            HomePicks.Pick(id: "speechnotes", title: "Voice notes", icon: "waveform.and.mic", hex: 0x06B6D4),
            HomePicks.Pick(id: "celebrate", title: "Video Studio", icon: "sparkles.tv.fill", hex: 0x7B5CFF),
            HomePicks.Pick(id: "fitit", title: "Shrink a file", icon: "square.resize.down", hex: 0x3B82F6),
        ].filter { pick in !above.contains(pick.id) && TOOLS.contains(where: { $0.id == pick.id }) }
        return VStack(alignment: .leading, spacing: HandySpacing.s8 * k) {
            if !compact { SectionLabel(text: "More power", icon: "bolt.fill") }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 4), spacing: 8 * k) {
                ForEach(compact ? [] : more) { p in
                    Button { NotificationCenter.default.post(name: .openTool, object: p.id, userInfo: ["from": "builder"]) } label: {
                        HomePickTile(pick: p, locked: !storeState.isPremium && (TOOLS.first { $0.id == p.id }?.pro ?? false), height: pickHeight(k))
                    }
                    .buttonStyle(.plain).accessibilityIdentifier("more-\(p.id)")
                }
            }
            NavigationLink(value: "smartruns") {
                HStack(spacing: HandySpacing.s12) {
                    Image(systemName: "bolt.badge.clock.fill").font(.nunito(size: 18, weight: .bold)).foregroundStyle(.white)
                        .frame(width: 40, height: 40).background(Color(hex: 0xF97316).gradient, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(L("Set once — Tenzy does it every day")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1).minimumScaleFactor(0.8)
                        Text(L("Receipts, papers, photos, backups and more")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.8)
                    }
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right").font(.nunito(size: 12, weight: .bold)).foregroundStyle(HandyColor.textSecondary)
                }
                .padding(.vertical, HandySpacing.s12 * min(k, 1)).padding(.horizontal, HandySpacing.s12)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            }
            .buttonStyle(.plain).accessibilityIdentifier("home-autoruns")
        }
        .padding(.bottom, HandySpacing.s8 * k)
    }

    /// Twelve tiles and the helpers all fit one screen without scrolling; short phones get shorter tiles.
    private func pickHeight(_ k: CGFloat = 1) -> CGFloat { max(48, (shortScreen ? 56 : 60) * k) }

    /// Every tool, by what it works on: each category as a named button — its icon in its colour over a one-word name —
    /// that opens straight into that category, four across (Manan, 24 Nov: a row of bare coloured icons meant nothing
    /// to anyone). "See all" opens the Tools tab.
    private func browseCard(_ k: CGFloat = 1) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8 * k) {
            HStack {
                SectionLabel(text: "All helpers", icon: "square.grid.2x2.fill")
                Spacer()
                NavigationLink(value: "allhelpers") {
                    HStack(spacing: 3) {
                        Text(L("See all")).font(.nunito(size: 13, weight: .semibold))
                        Image(systemName: "chevron.right").font(.nunito(size: 11, weight: .bold))
                    }
                    .foregroundStyle(HandyColor.accent).frame(minHeight: 32).contentShape(Rectangle())
                }
                .buttonStyle(.plain).accessibilityIdentifier("home-browse")
            }
            // A plain grid (not lazy): all eight are always there, so none goes missing on a small phone.
            Grid(horizontalSpacing: 6, verticalSpacing: 6 * k) {
                ForEach(Array(stride(from: 0, to: homeTabs.count, by: 4)), id: \.self) { start in
                    GridRow {
                        ForEach(Array(homeTabs[start..<min(start + 4, homeTabs.count)])) { sh in categoryButton(sh, k) }
                    }
                }
            }
        }
    }

    private func categoryButton(_ sh: HomeShelves.Shelf, _ k: CGFloat = 1) -> some View {
                    NavigationLink(value: "category-\(sh.id)") {
                        // One line: the category's icon in its colour beside its name — compact, so Home's twelve fit above.
                        HStack(spacing: 5) {
                            Image(systemName: sh.icon).font(.nunito(size: 12, weight: .bold)).foregroundStyle(Color(hex: sh.hex))
                                .accessibilityHidden(true)
                            Text(L(sh.title)).font(.nunito(size: 11.5, weight: .semibold)).foregroundStyle(HandyColor.textPrimary)
                                .lineLimit(1).minimumScaleFactor(0.7)
                        }
                        .padding(.horizontal, 4)
                        .frame(maxWidth: .infinity, minHeight: max(38, (shortScreen ? 38 : 40) * k))
                        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(Color(hex: sh.hex).opacity(0.35), lineWidth: 1))
                        // How many helpers are inside, so nothing feels hidden (25 Nov redesign).
                        .overlay(alignment: .topTrailing) {
                            Text("\(sh.tools.count)").font(.nunito(size: 9, weight: .bold)).monospacedDigit().foregroundStyle(Color(hex: sh.hex))
                                .padding(.horizontal, 4).padding(.vertical, 1)
                                .background(Color(hex: sh.hex).opacity(0.14), in: Capsule()).padding(2)
                                .accessibilityLabel("\(sh.tools.count) \(L("helpers"))")
                        }
                        .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("home-cat-\(sh.id)")
                    .accessibilityHint(L(sh.line))
    }

    // MARK: - Tools: every tool, by what it works on

    /// Tools (Manan, 24 Nov: "a Tools tab… this way we cover all the tools"): one tile per category on top — tap one and
    /// the page glides to it — then every category with every one of its tools, nothing behind a tab, nothing sideways.
    /// A find box filters all of them as you type.
    private var toolsFace: some View {
        let q = findTool.trimmingCharacters(in: .whitespacesAndNewlines)
        return VStack(alignment: .leading, spacing: HandySpacing.s16) {
            // The concepts' head: the round X and the Tenzy mark, the big title with how many helpers, and the search.
            if asPage {
                ZStack {
                    HStack(spacing: 4) {
                        Image(systemName: "sparkle").font(.nunito(size: 15, weight: .bold)).foregroundStyle(HandyColor.accent)
                        Text("Tenzy").font(.nunito(size: 20, weight: .bold)).foregroundStyle(HandyColor.textPrimary)
                    }
                    .accessibilityHidden(true)
                    HStack { PageCloseButton { dismissPage() }; Spacer() }
                }
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(L("All helpers")).font(.nunito(size: 32, weight: .bold)).foregroundStyle(HandyColor.textPrimary).accessibilityAddTraits(.isHeader)
                Text(L("Every tool, by what it works on"))
                    .font(.nunito(size: 15)).foregroundStyle(HandyColor.textSecondary)
            }
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass").font(.nunito(size: 16, weight: .semibold)).foregroundStyle(HandyColor.textSecondary).accessibilityHidden(true)
                TextField(L("Find a helper — e.g. sign, shrink, translate"), text: $findTool)
                    .font(HandyFont.body).autocorrectionDisabled().accessibilityIdentifier("tools-find")
                if !findTool.isEmpty {
                    Button { findTool = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(HandyColor.textSecondary) }
                        .buttonStyle(.plain).accessibilityLabel(L("Clear"))
                }
            }
            .padding(.horizontal, 16).frame(minHeight: 50)
            .glass(radius: 25)
            if q.isEmpty {
                categoryGrid
                readyMadeBySection
                makeYourOwnBox
            } else {
                // 10 Dec, on Manan's iPhone: "safe to share" listed 14 helpers that merely mention sharing, and not the
                // ready-made "Safe to share" at all. Ready-made helpers are searched too, and when one answers the words
                // far better, helpers that only brush one word drop away.
                let flows = ChainSame.unique(mine + ChainTemplates.listed)
                let meant = BuilderView.meaningHits(q, flows: flows)
                let top = meant.first?.score ?? 0
                let madeHits = meant.filter { $0.kind == .flow && $0.score >= max(4, top * 0.6) }.prefix(3)
                let toolScore = Dictionary(meant.filter { $0.kind == .tool }.map { ($0.id, $0.score) }, uniquingKeysWith: max)
                // 10 Dec, Manan's iPhone: "remove background" listed 27 helpers (Lock a PDF, Black out text…). The
                // meaning ranking already keeps only real answers, best first; the plain word search is the fallback.
                let byMeaning = meant.filter { $0.kind == .tool }.compactMap { h in TOOLS.first { $0.id == h.id } }
                let found = (byMeaning.isEmpty ? searchTools(q) : byMeaning).filter { t in madeHits.isEmpty || (toolScore[t.id] ?? 0) >= top * 0.3 }
                if !madeHits.isEmpty {
                    SectionLabel(text: "Ready-made", icon: "bolt.fill")
                    ForEach(Array(madeHits), id: \.id) { h in
                        if let c = flows.first(where: { $0.id == h.id }) {
                            Button { running = c } label: {
                                ActionRow(icon: c.steps.first?.block.icon ?? "wand.and.stars", tint: HandyColor.accent, title: L(c.name), line: L(c.about))
                            }.buttonStyle(.plain).accessibilityIdentifier("found-flow-\(c.id)")
                        }
                    }
                }
                if !found.isEmpty || madeHits.isEmpty {
                    SectionLabel(text: found.count == 1 ? L("1 helper") : String(format: L("%d helpers"), found.count), icon: "magnifyingglass")
                }
                if found.isEmpty, madeHits.isEmpty {
                    Text(L("No helper by that name. Try a word for what you want done — shrink, sign, scan, translate — or make your own below."))
                        .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).cardStyle()
                }
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: HandySpacing.s8), count: 3), spacing: HandySpacing.s8) {
                    ForEach(found) { t in
                        Button { NotificationCenter.default.post(name: .openTool, object: t.id, userInfo: ["from": "builder"]) } label: {
                            HomeToolTile(tool: t, hex: HomeShelves.shelf(of: t.id)?.hex ?? 0x7B5CFF)
                        }
                        .buttonStyle(.plain).accessibilityIdentifier("found-tool-\(t.id)")
                    }
                }
            }
        }
        .onAppear {
            // Store screenshots of one category: -route hometab-pdf opens Tools at Documents.
            if Launch.screenshots, let r = Launch.route, r.hasPrefix("hometab-") {
                let id = String(r.dropFirst("hometab-".count))
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { NotificationCenter.default.post(name: .openTool, object: "category-\(id)") }
            }
        }
    }

    /// A category's own page (Tools › Documents): its colour, its one line, and every one of its tools — no more than
    /// nine, so all of them sit on one screen.
    private func categoryFace(_ id: String) -> some View {
        let sh = (HomeShelves.all + [HomeShelves.business]).first { $0.id == id } ?? HomeShelves.all[0]
        return VStack(alignment: .leading, spacing: HandySpacing.s16) {
            // Always a way back (the page has no bar of its own: Home's bar is hidden).
            PageCloseButton(id: "category-back") { dismissPage() }
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: HandySpacing.s12) {
                    Image(systemName: sh.icon).font(.nunito(size: 22, weight: .bold)).foregroundStyle(.white)
                        .frame(width: 48, height: 48)
                        .background(.white.opacity(0.2), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(L(sh.title)).font(.nunito(size: 26, weight: .heavy)).foregroundStyle(.white).accessibilityAddTraits(.isHeader)
                        Text(L(sh.line)).font(.nunito(size: 13, weight: .medium)).foregroundStyle(.white.opacity(0.9))
                            .lineLimit(2).fixedSize(horizontal: false, vertical: true)
                    }
                    Spacer(minLength: 0)
                }
            }
            .padding(HandySpacing.s16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(PostTileGround(hex: sh.hex, icon: sh.icon))
            toolGrid(sh)
            // 11 Dec, Manan's iPhone: a section showed its 9 tiles over an empty half page. Its ready-made helpers (one tap,
            // done) fill it — what the section is for, ready to run.
            let flows = HomeShelves.flows(sh.id)
            if !flows.isEmpty {
                SectionLabel(text: L("Ready-made, one tap"), icon: "bolt.fill").padding(.top, HandySpacing.s8)
                VStack(spacing: 0) {
                    ForEach(flows) { c in
                        Button { running = c } label: {
                            HStack(spacing: 10) {
                                Image(systemName: c.steps.first?.block.icon ?? "bolt.fill").font(.nunito(size: 14, weight: .bold)).foregroundStyle(Color(hex: sh.hex))
                                    .frame(width: 22).accessibilityHidden(true)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(L(c.name)).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).multilineTextAlignment(.leading)
                                    if !c.about.isEmpty { Text(L(c.about)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).lineLimit(1) }
                                }
                                Spacer(minLength: 0)
                                Image(systemName: "chevron.right").font(.nunito(size: 12, weight: .semibold)).foregroundStyle(HandyColor.textSecondary).accessibilityHidden(true)
                            }
                            .padding(.vertical, 10).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain).accessibilityIdentifier("category-flow-\(c.id)")
                        if c.id != flows.last?.id { Divider() }
                    }
                }
                .cardStyle()
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("category-page-\(sh.id)")
    }

    /// One tile per category, two across: its icon in its own colour, its one-word name, what's in it and how many
    /// tools. Tapping one opens that category's page with every one of its tools (Manan's rule: show the options
    /// first, the items only once one is tapped). All of them fit one screen.
    private var categoryGrid: some View {
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
            ForEach(homeTabs) { sh in
                let n = sh.id == HomeShelves.business.id ? HomeShelves.businessJobs.count : sh.tools.count
                let tint = Color(hex: sh.hex)
                NavigationLink(value: "category-\(sh.id)") {
                    // The concepts' category card: the section's 3D picture, its name, how many helpers, on glass in its colour.
                    VStack(alignment: .leading, spacing: 4) {
                        if let art = ToolArt.image(Self.categoryArt[sh.id] ?? "") {
                            Image(uiImage: art).resizable().scaledToFit().frame(width: 58, height: 58).accessibilityHidden(true)
                        } else {
                            Image(systemName: sh.icon).font(.nunito(size: 24, weight: .bold)).foregroundStyle(.white)
                                .frame(width: 52, height: 52)
                                .background(tint.gradient, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                                .accessibilityHidden(true)
                        }
                        Spacer(minLength: 0)
                        HStack(alignment: .bottom) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(L(sh.title)).font(.nunito(size: 16, weight: .bold)).foregroundStyle(HandyColor.textPrimary)
                                    .lineLimit(1).minimumScaleFactor(0.75)
                                HStack(spacing: 4) {
                                    Circle().fill(HandyColor.accent).frame(width: 6, height: 6)
                                    Text("\(n)").font(.nunito(size: 13, weight: .semibold)).foregroundStyle(HandyColor.textSecondary)
                                }
                                .accessibilityLabel(n == 1 ? L("1 helper") : String(format: L("%d helpers"), n))
                            }
                            Spacer(minLength: 0)
                            Image(systemName: "chevron.right").font(.nunito(size: 13, weight: .semibold)).foregroundStyle(HandyColor.textSecondary).accessibilityHidden(true)
                        }
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, minHeight: 116, maxHeight: 116, alignment: .leading)
                    .glass(radius: 20, tint: tint)
                    .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("tab-\(sh.id)")
                .accessibilityHint(L(sh.line))
            }
        }
    }

    /// The 3D picture each section wears on All helpers: its most familiar helper's art.
    static let categoryArt = ["camera": "procam", "photos": "collage", "video": "video", "pdf": "pdfconvert", "audio": "audiolab",
                              "words": "translate", "day": "medreminder", "phone": "shield", "business": "invoice"]

    /// The ready-made flows, a section at a time: every section with its count on one wrapping row (all in view, nothing
    /// sideways), and tapping one shows its flows — a long list never opens by itself (Manan's standing rule).
    @ViewBuilder private var readyMadeBySection: some View {
        let sections = homeTabs.filter { !HomeShelves.flows($0.id).isEmpty }
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            SectionLabel(text: L("Ready-made helpers"), icon: "square.stack.3d.up.fill")
            Text(L("Done in one tap — pick a section to see them.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HandyFlow {
                ForEach(sections) { sh in
                    let on = flowSection == sh.id
                    Button { withAnimation(.snappy) { flowSection = on ? nil : sh.id } } label: {
                        Text("\(L(sh.title)) · \(HomeShelves.flows(sh.id).count)")
                            .font(.nunito(size: 14, weight: .semibold))
                            .foregroundStyle(on ? .white : HandyColor.textPrimary)
                            .padding(.horizontal, 12).frame(minHeight: 40)
                            .background(on ? AnyShapeStyle(Color(hex: sh.hex).gradient) : AnyShapeStyle(.ultraThinMaterial), in: Capsule())
                            .overlay(Capsule().stroke(Color(hex: sh.hex).opacity(0.45), lineWidth: 1))
                    }
                    .buttonStyle(.plain).accessibilityIdentifier("flows-\(sh.id)").accessibilityAddTraits(on ? .isSelected : [])
                }
            }
            if let id = flowSection, let sh = sections.first(where: { $0.id == id }) {
                VStack(spacing: 0) {
                    ForEach(HomeShelves.flows(id)) { c in
                        Button { running = c } label: {
                            HStack(spacing: 10) {
                                Image(systemName: "bolt.fill").font(.nunito(size: 13, weight: .bold)).foregroundStyle(Color(hex: sh.hex)).accessibilityHidden(true)
                                Text(L(c.name)).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).multilineTextAlignment(.leading)
                                Spacer(minLength: 0)
                                Image(systemName: "chevron.right").font(.nunito(size: 12, weight: .semibold)).foregroundStyle(HandyColor.textSecondary).accessibilityHidden(true)
                            }
                            .padding(.vertical, 10).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain).accessibilityIdentifier("flow-\(c.id)")
                        if c.id != HomeShelves.flows(id).last?.id { Divider() }
                    }
                }
                .cardStyle()
            }
        }
    }

    /// Didn't find it? Say it, and Tenzy puts the steps together (My stuff › Build a helper).
    private var makeYourOwnBox: some View {
        Button { NotificationCenter.default.post(name: .openTool, object: "buildhelper", userInfo: ["from": "allhelpers"]) } label: {
            HStack(spacing: HandySpacing.s12) {
                Image(systemName: "wand.and.stars").font(.nunito(size: 20, weight: .bold)).foregroundStyle(HandyColor.onAccent)
                    .frame(width: 44, height: 44).background(HandyColor.accent.gradient, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(L("Make your own")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                    Text(L("Didn't find it? Say what you need and Tenzy puts the steps together.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        .multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary).accessibilityHidden(true)
            }
            .cardStyle()
        }
        .buttonStyle(.plain).accessibilityIdentifier("make-your-own")
    }

    /// Every one of a category's tools as a tile, three across.
    private func toolGrid(_ sh: HomeShelves.Shelf) -> some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: HandySpacing.s8), count: 3), spacing: HandySpacing.s8) {
            if sh.id == HomeShelves.business.id {
                ForEach(HomeShelves.businessJobs) { j in
                    Button { openBusinessJob(j) } label: { HomeJobTile(title: j.title, icon: j.icon, hex: sh.hex, compact: false, artID: j.art) }
                        .buttonStyle(.plain).accessibilityIdentifier("home-job-\(j.id)")
                }
                // "What else would help your business?" — their answers decide the next business tools.
                Button {
                    if let u = URL(string: "mailto:\(SUPPORT_EMAIL)?subject=Tenzy%20business%20idea&body=What%20would%20help%20your%20business%3F%20") { UIApplication.shared.open(u) }
                } label: { HomeJobTile(title: "What else would help?", icon: "envelope.fill", hex: sh.hex, compact: false, artID: "set-feedback") }
                    .buttonStyle(.plain).accessibilityIdentifier("home-job-ask")
            } else {
                ForEach(sh.tools.compactMap { id in TOOLS.first { $0.id == id } }) { t in
                    Button { NotificationCenter.default.post(name: .openTool, object: t.id, userInfo: ["from": "category-\(sh.id)"]) } label: {
                        HomeToolTile(tool: t, hex: sh.hex)
                    }
                    .buttonStyle(.plain).accessibilityIdentifier("home-tool-\(t.id)")
                }
            }
        }
    }

    // MARK: - Build: make your own

    /// Build (Manan, 24 Nov: "creating a tool means we are doing something right"): the four ways to make something —
    /// a new tool, a new reminder, a ready-made one to start from, the ones you made — then say it and Tenzy builds it,
    /// and how a tool works in three steps.
    private var buildFace: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s16) {
            if asPage {
                Button { dismissPage() } label: {
                    Label(L("Back"), systemImage: "chevron.left").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
                        .frame(minHeight: 44).contentShape(Rectangle())
                }
                .buttonStyle(.plain).accessibilityIdentifier("page-back")
            }
            TabHero(title: "Build", line: "Make your own helper or reminder. Tenzy runs it for you, any time.", symbol: "wand.and.stars")
            LazyVGrid(columns: [GridItem(.flexible(), spacing: HandySpacing.s8), GridItem(.flexible(), spacing: HandySpacing.s8)], spacing: HandySpacing.s8) {
                Button { editHint = nil; editing = Chain(id: UUID().uuidString, name: "", steps: []) } label: {
                    buildTile("New helper", "Start from a photo, PDF, video, sound or text", "plus.square.fill", 0x7B5CFF)
                }.buttonStyle(.plain).accessibilityIdentifier("build-new-tool")
                NavigationLink(value: "myreminders") {
                    buildTile("New reminder", "What and when — it can open a helper", "bell.badge.fill", 0xF97316)
                }.buttonStyle(.plain).accessibilityIdentifier("build-new-reminder")
                Button { showTemplates = true } label: {
                    buildTile("Ready-made", "Start from one and change it", "square.stack.3d.up.fill", 0xEC4899)
                }.buttonStyle(.plain).accessibilityIdentifier("build-readymade")
                Button { showMine = true } label: {
                    buildTile("My helpers", mine.isEmpty ? "The ones you make land here" : "\(mine.count) \(L("saved"))", "tray.full.fill", 0x0EA5E9)
                }.buttonStyle(.plain).accessibilityIdentifier("build-mine")
            }
            Button { showingOnce = true } label: {
                HStack(spacing: HandySpacing.s12) {
                    Image(systemName: "arrow.left.arrow.right.square.fill").font(.nunito(size: 26, weight: .bold)).foregroundStyle(HandyColor.accent).accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(L("Show it once")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                        Text(L("Give a before and an after. Tenzy works out the steps.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                    }
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary).accessibilityHidden(true)
                }.cardStyle(padding: HandySpacing.s12).contentShape(Rectangle())
            }.buttonStyle(.plain).accessibilityIdentifier("build-show-once")
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                SectionLabel(text: "Or just say it", icon: "sparkles")
                hero
                if let qa = quickAnswer { quickAnswerCard(qa) }
                if let r = setReminder { reminderCard(r) }
                if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            }
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                SectionLabel(text: "How a helper works", icon: "lightbulb.fill")
                HStack(alignment: .top, spacing: HandySpacing.s8) {
                    howStep(1, "Start with something", "A photo, a PDF, a video, a recording, text — or a time.", "tray.and.arrow.down.fill")
                    howStep(2, "Add the steps", "Shrink, hide details, translate, sign, send…", "list.number")
                    howStep(3, "Run it any time", "From here, a widget, Siri — or on a schedule.", "play.fill")
                }
            }
        }
    }

    private func buildTile(_ title: String, _ sub: String, _ icon: String, _ hex: UInt32) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Image(systemName: icon).font(.nunito(size: 22, weight: .bold)).foregroundStyle(.white).accessibilityHidden(true)
            Spacer(minLength: 0)
            Text(L(title)).font(.nunito(size: 16, weight: .heavy)).foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.8)
            Text(L(sub)).font(.nunito(size: 11, weight: .semibold)).foregroundStyle(.white.opacity(0.88))
                .lineLimit(2).fixedSize(horizontal: false, vertical: true).multilineTextAlignment(.leading)
        }
        .padding(12)
        .frame(maxWidth: .infinity, minHeight: 118, maxHeight: 118, alignment: .leading)
        .background(PostTileGround(hex: hex, icon: icon))
        .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .accessibilityElement(children: .combine)
    }

    private func howStep(_ n: Int, _ title: String, _ line: String, _ icon: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 5) {
                Text("\(n)").font(.nunito(size: 12, weight: .heavy)).foregroundStyle(HandyColor.onAccent)
                    .frame(width: 20, height: 20).background(HandyColor.accent, in: Circle())
                Image(systemName: icon).font(.nunito(size: 12, weight: .bold)).foregroundStyle(HandyColor.accent)
            }
            .accessibilityHidden(true)
            Text(L(title)).font(.nunito(size: 13, weight: .bold)).foregroundStyle(HandyColor.textPrimary).fixedSize(horizontal: false, vertical: true)
            Text(L(line)).font(.nunito(size: 11)).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .topLeading)
        .frame(maxHeight: .infinity, alignment: .top)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        .accessibilityElement(children: .combine)
    }

    /// Paste, shaped like its neighbours. The system paste control reads the clipboard with no "Allow Paste?" prompt and
    /// can never be refused — a custom button reading UIPasteboard asked every time, and dead-ended on "Don't Allow".
    private var pasteTile: some View {
        // 4 Dec: Paste sits beside "Start with what you have" as a small pill, so the five tiles stay one clean row.
        PasteButton(supportedContentTypes: [.image, .url, .plainText, .fileURL, .pdf, .movie, .audio, .zip, .data]) { providers in pasteHome(providers) }
            .labelStyle(.titleAndIcon)
            .buttonBorderShape(.capsule)
            .controlSize(.small)
            .dynamicTypeSize(.large)        // the system's own button grew over the heading at the largest text
            .tint(Color(hex: 0x14B8A6).mix(with: .black, by: 0.2))
            .fixedSize().layoutPriority(1)
            .accessibilityIdentifier("have-paste")
            .accessibilityHint(L(clipKind.map { "\($0) copied" } ?? "Nothing copied"))
    }
    /// Picked files → their file page (copied off the main thread first, so a big video never stalls Home).
    private func landPicked(_ urls: [URL]) {
        note = nil; gettingReady = true
        Diagnostics.shared.crumb("Home: picked \(urls.count) file\(urls.count == 1 ? "" : "s")")
        Task {
            let open = await LockedPDF.opened(urls)       // a PDF with a password asks for it here
            let g = await Task.detached(priority: .userInitiated) { FileLanding.given(for: open) }.value
            gettingReady = false
            given = g
        }
    }

    /// What the paste control handed over: a picture, a file, a link or text, each starting the matching tools.
    private func pasteHome(_ providers: [NSItemProvider]) {
        func done(_ g: Given?) {
            DispatchQueue.main.async {
                if let g { note = nil; given = g } else { note = "There is nothing copied to paste. Copy some text, a link or a picture first." }
                refreshClipKind()
            }
        }
        // A copied file (a PDF, a video, a document, anything from Files): its file page, like every other way in.
        let isFile: (NSItemProvider) -> Bool = { p in
            let types = p.registeredTypeIdentifiers.compactMap(UTType.init)
            return !types.contains { $0.conforms(to: .image) || $0.conforms(to: .plainText) || $0.conforms(to: .url) && !$0.conforms(to: .fileURL) }
                && types.contains { $0.conforms(to: .data) || $0.conforms(to: .fileURL) }
        }
        if let p = providers.first(where: { $0.canLoadObject(ofClass: UIImage.self) }) {
            _ = p.loadObject(ofClass: UIImage.self) { obj, _ in done((obj as? UIImage).map { Given(payload: .image($0), label: "A photo") }) }
        } else if providers.contains(where: isFile) {
            gettingReady = true
            Task {
                let urls = await FileLanding.files(from: providers.filter(isFile))
                gettingReady = false
                if urls.isEmpty { done(nil) } else { landPicked(urls); refreshClipKind() }
            }
        } else if let p = providers.first(where: { $0.canLoadObject(ofClass: URL.self) }) {
            _ = p.loadObject(ofClass: URL.self) { obj, _ in
                // A file's own address is a file, not a link.
                if let u = obj as? URL, u.isFileURL { DispatchQueue.main.async { landPicked([u]) }; return }
                done((obj as? URL).flatMap { Given.from(text: $0.absoluteString) })
            }
        } else if let p = providers.first(where: { $0.canLoadObject(ofClass: String.self) }) {
            _ = p.loadObject(ofClass: String.self) { obj, _ in done((obj as? String).flatMap { Given.from(text: $0) }) }
        } else { done(nil) }
    }

    /// What's on the clipboard, read prompt-free — hasImages/hasURLs/hasStrings return the type without
    /// exposing the contents, so only the Paste tap (which reads it) ever triggers the iOS paste prompt.
    private func refreshClipKind() {
        let pb = UIPasteboard.general
        clipKind = pb.hasImages ? "Image" : pb.hasURLs ? "Link" : pb.hasStrings ? "Text" : nil
    }
    /// "See it work in 10 seconds": one real job on a sample photo — the phone number hidden, where it was taken
    /// removed, made small enough to send — so a new person sees Tenzy work before doing anything themselves.
    /// First visit only: "See it work in 10 seconds" sits in the line under the greeting (23 Nov: as its own card it
    /// pushed a full tab of tools below the screen on short phones). Tapping it runs a real job on a sample.
    private var offerFirstTry: Bool {
        !triedFirst && !Launch.screenshots && ask.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
    private var firstTry: some View {
        HStack(spacing: 6) {
            Button {
                triedFirst = true
                if let c = ChainTemplates.all.first(where: { $0.id == BuilderIntro.demoID }) { Completion.holdPrompt(true); demoRun = c }
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "play.circle.fill").font(.nunito(size: 14, weight: .semibold)).accessibilityHidden(true)
                    Text(L("See it work in 10 seconds")).font(.nunito(size: 13, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.75)
                }
                .foregroundStyle(HandyColor.accent)
                .padding(.horizontal, 12)
                .frame(minHeight: 28)
                .background(HandyColor.accent.opacity(0.12), in: Capsule())
                .overlay(Capsule().stroke(HandyColor.accent.opacity(0.3), lineWidth: 1))
                .contentShape(Capsule())
            }
            .buttonStyle(.plain).accessibilityIdentifier("first-try")
            .accessibilityHint(L("Hide private details, remove location, shrink — on a sample"))
            Button { withAnimation { triedFirst = true } } label: {
                Image(systemName: "xmark").font(.nunito(size: 10, weight: .bold)).foregroundStyle(HandyColor.textSecondary).frame(width: 32, height: 28)
            }
            .buttonStyle(.plain).accessibilityLabel(L("Not now"))
        }
    }

    /// While the person types: the built-in and ready-made tools that already do it, one tap away, in one list
    /// ranked by meaning (10 Dec, Manan: vague words and typos must still find the right tool; one list, no repeats,
    /// big enough to read).
    @ViewBuilder private var readyNow: some View {
        let q = ask.isEmpty ? "" : askSettled.trimmingCharacters(in: .whitespacesAndNewlines)
        // "Remind me to call mom next Friday at half past 3" is a reminder the arrow sets, not a tool to pick (10 Dec,
        // on Manan's iPhone it offered "Sum up a web page in 3 sentences" for the 3).
        if q.count >= 3, !planning {
            let named = ReadyNow.kinds(in: q)
            let flows = ChainSame.unique(mine + ChainTemplates.listed)
            let reminder = ReminderWords.isReminder(q)
            let medicine = q.range(of: #"(?i)\b(pills?|meds?|medicines?|medication|tablets?|capsules?|dose|insulin|vitamins?)\b"#, options: .regularExpression) != nil
            let hits = BuilderView.meaningHits(q, flows: flows).filter { h in
                // A reminder only ever offers Medicine reminders (for a medicine); anything else is set by the arrow.
                if reminder { return medicine && h.kind == .tool && h.id == "medreminder" }
                return h.kind == .tool ? ReadyNow.fits(tool: h.id, kinds: named)
                    : ReadyNow.fits(start: flows.first { $0.id == h.id }?.steps.first?.takes, kinds: named)
            }.prefix(4)
            let receipts = BuilderView.aboutReceipts(q)
            let shown = receipts ? Array(hits.filter { h in BuilderView.receiptJob(h, flows: flows) }) : Array(hits)
            if !shown.isEmpty || receipts {
                VStack(alignment: .leading, spacing: 8) {
                    SectionLabel(text: "Tools that do this", icon: "bolt.fill")
                    if receipts {
                        // Receipts into the expense sheet by themselves, every day: the autorun first (25 Dec, Manan).
                        Button { Task { @MainActor in SmartRunsView.showKind = .receipts }; NotificationCenter.default.post(name: .openTool, object: "smartruns", userInfo: ["from": "builder"]); ask = "" } label: {
                            ActionRow(icon: "doc.text.viewfinder", tint: Color(hex: 0x2FB57A), title: L("Add new receipts to my expense sheet every day"),
                                      line: L("Finds receipt photos since the last run and adds each one as a row. Only new ones, never twice."))
                        }.buttonStyle(.plain).accessibilityIdentifier("ready-runner-receipts")
                    }
                    ForEach(shown, id: \.id) { h in
                        if h.kind == .tool, let t = TOOLS.first(where: { $0.id == h.id }) {
                            Button { NotificationCenter.default.post(name: .openTool, object: t.id, userInfo: ["from": "builder"]); ask = "" } label: {
                                ActionRow(icon: t.icon, tint: Color(hex: HomeShelves.shelf(of: t.id)?.hex ?? 0x7B5CFF), art: ToolArt.image(t.id),
                                          title: L(HomeShelves.jobName(t.id) ?? t.name), line: L(t.blurb), tool: t.id)
                            }.buttonStyle(.plain).accessibilityIdentifier("ready-tool-\(t.id)")
                        } else if let c = flows.first(where: { $0.id == h.id }) {
                            Button { running = c } label: {
                                ActionRow(icon: c.steps.first?.block.icon ?? "wand.and.stars", tint: HandyColor.accent, title: L(c.name), line: L(c.about))
                            }.buttonStyle(.plain).accessibilityIdentifier("ready-flow-\(c.id)")
                        }
                    }
                }
            }
        }
    }

    /// Receipts or expenses asked about: only receipt and expense jobs are offered (25 Dec: "scan my receipts… into my
    /// Excel sheet" offered Watermark my ID and Hear the words in a photo).
    nonisolated static func aboutReceipts(_ q: String) -> Bool {
        q.range(of: #"(?i)\b(receipts?|expenses?|reimburs\w*|recibos?|gastos?|re[çc]us?|d[ée]penses?|quittungen?|belege?|ausgaben|ricevut\w+|spese|despesas?)\b"#, options: .regularExpression) != nil
            // Hindi joins a vowel sign onto the last letter ("रसीदें"), so these are looked for code unit by code unit.
            || ["रसीद", "खर्च", "レシート", "領収書", "経費", "收据", "发票", "报销", "支出"].contains { (q as NSString).range(of: $0, options: .literal).location != NSNotFound }
    }
    @MainActor static func receiptJob(_ h: MeaningSearch.Hit, flows: [Chain]) -> Bool {
        let words: String
        if h.kind == .tool, let t = TOOLS.first(where: { $0.id == h.id }) { words = t.id + " " + t.name + " " + t.blurb + " " + (HomeShelves.jobName(t.id) ?? "") }
        else if let c = flows.first(where: { $0.id == h.id }) { words = c.name + " " + c.about }
        else { return false }
        return words.range(of: #"(?i)receipt|expense|invoice|spend"#, options: .regularExpression) != nil
    }

    /// Built-in tools and ready-made/saved tools, ranked by what the words mean. One result per job: when a tool and a
    /// ready-made tool share a name, the tool is kept.
    /// A job on the picture itself (emoji art, a sticker, a meme, an art style, a cut-out, a better look): it takes
    /// photos, never a scan or a PDF.
    nonisolated static func pictureOnly(_ c: Chain) -> Bool {
        guard let first = c.steps.first?.block else { return false }
        let picture: Set<Block> = [.emojiMosaic, .sticker, .meme, .artFilter, .cutout, .emojiFaces, .enhance]
        return picture.contains(first) && c.steps.allSatisfy { $0.block != .photoPdf && $0.block != .readText }
    }

    /// Search words for a ready-made flow. Flows were indexed with NO keywords while built-in tools had rich ones, so a
    /// domain ask ("expenses", "Excel", "spreadsheet") couldn't pull up the receipt/table flows and keyword-rich but
    /// unrelated tools (watermark, fine print, insurance, sign form) won on generic words instead (Manan, 21 Dec).
    static func flowKeywords(_ c: Chain) -> [String] {
        var k = Set<String>()
        for s in c.steps {
            switch s.block {
            case .expenseRow, .pullReceipt:
                k.formUnion(["expense", "expenses", "spending", "spend", "budget", "receipt", "receipts", "money", "excel", "spreadsheet", "sheet", "csv", "xls", "cost", "costs", "weekly"])
            case .makeTable:
                k.formUnion(["spreadsheet", "excel", "sheet", "csv", "xls", "table", "rows", "columns", "data"])
            case .addToList:
                k.formUnion(["list", "log", "track", "tally", "running"])
            case .readText, .pullDetails:
                k.formUnion(["read", "scan", "photo", "image", "picture"])
            default: break
            }
        }
        return Array(k)
    }

    @MainActor static func meaningHits(_ q: String, flows: [Chain]) -> [MeaningSearch.Hit] {
        let toolDocs = TOOLS.map { t in
            MeaningSearch.Doc(id: t.id, kind: .tool, title: (HomeShelves.jobName(t.id) ?? t.name) + " " + t.name, body: t.blurb, keywords: t.keywords)
        }
        let flowDocs = flows.map { c in
            MeaningSearch.Doc(id: c.id, kind: .flow, title: c.name, body: c.about + " " + c.steps.map { $0.block.title + " " + $0.block.does }.joined(separator: " "), keywords: flowKeywords(c))
        }
        var hits = MeaningSearch.rank(q, docs: toolDocs + flowDocs, synonyms: { SearchSynonyms.expand($0) }, related: { MeaningSearch.related($0) })
        // A whole sentence (Manan, 25 Dec: a receipts-to-Excel request listed "Watermark my ID" and "Hear the words in a photo"): what Ask understood
        // leads (a ready-made tool that is exactly those steps first), then only matches scoring half the best or more. Same as Android's HomeSearch.
        // A request: what Ask understood is the list (same as Android's HomeSearch); one word keeps the meaning search.
        if let l = Ask.listed(q, flows: flows) { hits = l }
        var seen: Set<String> = [], out: [MeaningSearch.Hit] = []
        for h in hits {
            // 11 Dec, "sticker": "Make a sticker" and the ready-made "Turn a photo into a sticker" both showed. A ready-made
            // tool that a full tool does better is offered once, as the tool (same rule as the photo guide).
            if h.kind == .flow, let t = Guide.coveredBy[h.id], TOOLS.contains(where: { $0.id == t }) { continue }
            let name = (h.kind == .tool ? (TOOLS.first { $0.id == h.id }.map { HomeShelves.jobName($0.id) ?? $0.name } ?? h.id)
                                        : (flows.first { $0.id == h.id }?.name ?? h.id)).lowercased()
            if seen.insert(name).inserted { out.append(h) }
        }
        return out
    }

    private func readyRow<M: View>(_ mark: M, _ title: String, _ sub: String) -> some View {
        HStack(spacing: 10) {
            mark
            VStack(alignment: .leading, spacing: 1) {
                Text(title).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                Text(sub).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
            }
            Spacer(minLength: 0)
            Image(systemName: "chevron.right").font(.nunito(size: 12, weight: .semibold)).foregroundStyle(HandyColor.textSecondary)
        }
        .padding(8)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    /// Ready-made and saved tools whose name or description matches what was typed (synonyms count).
    static func searchChains(_ raw: String, in chains: [Chain]) -> [Chain] {
        let tokens = raw.lowercased().split(whereSeparator: { !$0.isLetter && !$0.isNumber }).map(String.init).filter { $0.count >= 3 }
        guard !tokens.isEmpty else { return [] }
        let stop: Set<String> = ["the", "and", "for", "with", "into", "from", "that", "this", "want", "need", "make", "can", "how", "please", "help"]
        let words = tokens.filter { !stop.contains($0) }
        guard !words.isEmpty else { return [] }
        let scored = ChainSame.unique(chains).map { c -> (Chain, Int) in
            let hay = (c.name + " " + c.about).lowercased()
            let hits = words.filter { w in SearchSynonyms.expand(w).contains { hay.contains($0) } }.count
            return (c, hits * 10 + (c.name.lowercased().contains(words[0]) ? 5 : 0))
        }
        let need = max(1, (words.count + 1) / 2)
        return scored.filter { $0.1 >= need * 10 }.sorted { $0.1 > $1.1 }.map(\.0)
    }
    private func subLinkRow(_ title: String, _ sub: String, _ icon: String) -> some View {
        HStack(spacing: HandySpacing.s12) {
            Image(systemName: icon).font(.nunito(size: 18, weight: .semibold)).foregroundStyle(HandyColor.accent).frame(width: 38, height: 38).background(HandyColor.accent.opacity(0.14), in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                Text(sub).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            Spacer()
            Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary)
        }.cardStyle(padding: HandySpacing.s12)
    }

    /// A tapped reminder lands here: open that tool ready to run.
    private func openReminded() {
        guard let id = ToolSchedules.takePending(), let c = mine.first(where: { $0.id == id }) else { return }
        editing = nil; running = c
    }

    private func buildFromAsk() {
        if askVoice.running { askVoice.stop() }   // submitting is "done talking" — release the mic so the recording dot clears
        note = nil; setReminder = nil; reminderBlocked = false
        if ReminderWords.isUnclear(ask) { note = L("It isn't clear which day is meant. Write the date itself, like “12 December”, and try again."); return }
        // "Remind me to call Mum at 6": set it now — one tap — and show exactly what was set, with Undo.
        if let r = ReminderWords.parse(ask) {
            var all = OwnReminders.load(); all.append(r)
            if let d = try? JSONEncoder().encode(all) { UserDefaults.standard.set(d, forKey: OwnReminders.storeKey) }
            OwnReminders.sync(all) { ok in DispatchQueue.main.async { reminderBlocked = !ok } }
            withAnimation { setReminder = r }
            ask = ""; HandyHaptics.success()
            return
        }
        planning = true; askFocused = false
        let request = ask
        // One decision for what the words want (Wish): something of theirs is looked up, a tool asked for by name opens, a sum is already answered
        // above the box; everything else is planned as steps, as before.
        let w = Wish.read(request, tools: BuilderView.meaningHits(Wish.named(request), flows: []).filter { $0.kind == .tool }.map { "tool-" + $0.id })
        if w.want == .find || (w.want == .open && w.sure) {
            planning = false; ask = ""
            if w.want == .find { AskStuffView.from = request }
            NotificationCenter.default.post(name: .openTool, object: w.want == .find ? "askstuff" : String(w.jobs[0].dropFirst(5)), userInfo: ["from": "builder"])
            return
        }
        if w.want == .ask, w.answer != nil { planning = false; return }
        Task {
            let said = await Ask.judged(request, await PlanModel.said(request))
            await MainActor.run { planning = false; planned = Planned(ask: request, said: said) }
        }
    }

    /// The plan's page goes first; what was chosen on it opens once it's gone.
    private func closePlan(_ then: @escaping () -> Void) { afterPlan = then; planned = nil }
    /// "Build it": kept exactly as the plan showed it, and opened ready to use.
    private func buildPlanned(_ c: Chain) -> Bool {
        let pro = StoreManager.shared.isPremium
        guard pro || !c.needsPro, BuilderLimits.canSave(savedCount: mine.count, isPremium: pro) else { return false }
        var made = c; made.name = ChainText.savedName(c)
        mine.append(made); persist(); HandyHaptics.success(); ask = ""
        closePlan { running = made }
        return true
    }
    /// A tool of Tenzy's own, opened already set up when the sentence said how.
    private func openInstead(_ b: PlanCheck.BuiltIn) {
        if b.id == "contacts", let d = b.days { ContactsBackup.requestSchedule(days: d) }
        if b.id == "smartruns", let k = b.autorun.flatMap(SmartRuns.Kind.init(rawValue:)) { SmartRunsView.switchOn = k }
        NotificationCenter.default.post(name: .openTool, object: b.id, userInfo: ["from": "builder"])
    }

    /// One line to say it in, with the build button beside it — the same power in a third of the height.
    private var hero: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            sayField(onBrand: false)
            readyNow
        }
    }

    /// The say-it line. On the Home hero's gradient the build button is white, so it stands out from the colours behind it.
    private func sayField(onBrand: Bool) -> some View {
        let empty = ask.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        // 28 Nov (Manan): the box takes the row; the mic lives inside it and becomes the blue "Make it" arrow once
        // there are words — so there's never a grey button that can't be tapped. One camera button beside it, for a
        // picture or a video, shown while the box is empty.
        return VStack(alignment: .leading, spacing: 6) { HStack(alignment: .bottom, spacing: HandySpacing.s8) {
                HStack(alignment: .bottom, spacing: 8) {
                    Image(systemName: "sparkles").font(.nunito(size: 15, weight: .semibold)).foregroundStyle(HandyColor.accent)
                        .frame(height: 40).accessibilityHidden(true)
                    TextField(L("Say what you need…"), text: $ask, axis: .vertical)
                        .lineLimit(1...5).font(HandyFont.body).padding(.vertical, 9).accessibilityIdentifier("describe-field")
                        .focused($askFocused)
                    if !empty && !askVoice.running {
                        Button { buildFromAsk() } label: {
                            Group {
                                if planning { ProgressView().tint(.white) }
                                else { Image(systemName: "arrow.up").font(.nunito(size: 17, weight: .bold)) }
                            }
                            .foregroundStyle(HandyColor.onAccent)
                            .frame(width: 40, height: 40)
                            .background(HandyColor.accent, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .disabled(planning)
                        .accessibilityLabel(L("Make it")).accessibilityIdentifier("describe-build")
                    } else if canDictate {
                        // Say it instead of typing it: words appear in the box as they're heard, on the phone only.
                        Button { dictateAsk() } label: {
                            Image(systemName: askVoice.running ? "stop.fill" : "mic.fill").font(.nunito(size: 17, weight: .semibold))
                                .foregroundStyle(askVoice.running ? Color.white : HandyColor.accent)
                                .frame(width: 40, height: 40)
                                .background(askVoice.running ? HandyColor.dangerFill : HandyColor.accentSoft,
                                            in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(L(askVoice.running ? "Stop listening" : "Speak"))   // "Say it" reads as "read aloud" in translation
                        .accessibilityIdentifier("describe-mic")
                    }
                }
                .padding(.leading, 14).padding(.trailing, 6).padding(.vertical, 5)
                .frame(minHeight: 52)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(empty ? (onBrand ? Color.clear : HandyColor.border) : HandyColor.accent, lineWidth: 1))
                if onBrand && empty && !askVoice.running {
                    // Take a picture or a video of anything; Tenzy says what it is and what it can do with it.
                    Button { shoot() } label: {
                        Image(systemName: "camera.fill").font(.nunito(size: 20, weight: .semibold)).foregroundStyle(HandyColor.accent)
                            .frame(width: 52, height: 52)
                            .background(Color.white, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(L("Camera")).accessibilityHint(L("Take a photo or a video; Tenzy shows what it can do with it"))
                    .accessibilityIdentifier("home-camera")
                }
        }
            // The phone's own model may take a few seconds: said in words, so nobody taps twice.
            if planning {
                HStack(spacing: 8) { ProgressView().controlSize(.small); Text(L("Working out the steps…")).font(HandyFont.caption).foregroundStyle(onBrand ? Color.white : HandyColor.textSecondary) }
                    .padding(.leading, 14).accessibilityElement(children: .combine).accessibilityIdentifier("describe-reading")
            }
        }
        .onChange(of: askVoice.live) { _, _ in
            if askVoice.running { ask = (askVoice.committed + [askVoice.live]).filter { !$0.isEmpty }.joined(separator: " ") }
        }
        // When they stop talking: the "um"s, "uh"s and stumbles ("into, into") come out, so the request reads cleanly.
        .onChange(of: askVoice.running) { _, on in if !on { ask = SpeechStream.tidy(ask) } }
        .onDisappear { if askVoice.running { askVoice.stop() } }
        // A note under the line is for the moment it's about (10 Dec, on Manan's iPhone: "Undone — that reminder is gone."
        // was still on Home after he'd been to another page and back). Short confirmations go after 6 s, longer
        // explanations after 15 s.
        .task(id: note) {
            guard let n = note else { return }
            try? await Task.sleep(nanoseconds: (n.count <= 45 ? 6 : 15) * 1_000_000_000)
            if !Task.isCancelled, note == n { withAnimation { note = nil } }
        }
        // The matches under the line follow the words once typing pauses (the field itself is always on screen).
        .task(id: ask) {
            if ask.isEmpty { askSettled = ""; return }
            try? await Task.sleep(nanoseconds: 220_000_000)
            if !Task.isCancelled { askSettled = ask }
        }
    }

    /// The ask box's mic: listening fills the box as you speak; Stop keeps what was said for Build.
    private func dictateAsk() {
        if askVoice.running {
            Task { @MainActor in
                await askVoice.finish()
                let words = SpeechStream.tidy(askVoice.committed.joined(separator: " "))
                if !words.isEmpty { ask = InputText.joined("", words) }
                askVoice.clear()
            }
        } else {
            ask = ""; askVoice.clear(); askVoice.start()
        }
    }

    /// The Home camera: a picture straight to "what is it, and what can I do with it".
    private func shoot() {
        if Launch.uitest, Launch.args.contains("-camerasample") {   // no camera on the simulator: a receipt as if just taken
            given = Given(payload: .image(SampleAssets.receipt()), label: "A photo you just took"); return
        }
        shooting = true
    }

    /// A reminder said in the ask box, set: what, when, and how to check or take it back.
    private func reminderCard(_ r: OwnReminder) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L(reminderBlocked ? "Saved, but notifications are off" : "Reminder set"), systemImage: reminderBlocked ? "bell.slash.fill" : "bell.badge.fill")
                .font(HandyFont.bodyStrong).foregroundStyle(reminderBlocked ? HandyColor.danger : HandyColor.accent)
            Text(r.text).font(HandyFont.cardTitle).lineLimit(2).accessibilityIdentifier("reminder-set-text")
            Text(r.label(uses24h: ToolSchedules.uses24h)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                .lineLimit(1).accessibilityIdentifier("reminder-set-when")
            if reminderBlocked {
                Button { Permission.openSettings() } label: { Label(L("Turn on notifications"), systemImage: "gearshape").frame(maxWidth: .infinity) }
                    .primaryButton().accessibilityIdentifier("reminder-set-settings")
            }
            HStack(spacing: HandySpacing.s8) {
                Button { testReminder(r) } label: { Label(L("Test it"), systemImage: "play.circle").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("reminder-set-test")
                Button {
                    let rest = OwnReminders.load().filter { $0.id != r.id }
                    OwnReminders.save(rest)
                    withAnimation { setReminder = nil }
                    note = "Undone — that reminder is gone."
                } label: { Label(L("Undo"), systemImage: "arrow.uturn.backward").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("reminder-set-undo")
            }
            NavigationLink(value: "myreminders") { Text(L("See all my reminders")).font(HandyFont.caption) }.textButton()
        }
        .cardStyle(padding: HandySpacing.s12)
        .accessibilityElement(children: .contain).accessibilityIdentifier("reminder-set")
    }

    /// The reminder as it will arrive, in 5 seconds.
    private func testReminder(_ r: OwnReminder) {
        let c = OwnReminders.content(r)
        c.title = "\(L("Test")) · \(c.title)"
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { ok, _ in
            DispatchQueue.main.async { reminderBlocked = !ok }
            guard ok else { return }
            UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "own-test-\(UUID().uuidString)", content: c,
                                                                         trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)))
            DispatchQueue.main.async { note = "Sent — check the top of the screen in 5 seconds." }
        }
    }

    /// A sum, a tip or a conversion typed in the ask box, answered right there (10 Dec deep pass: "how many ml in
    /// 3 cups" only listed tools).
    private var quickAnswer: QuickAnswer.Answer? { ask.isEmpty ? nil : QuickAnswer.answer(askSettled) }
    private func quickAnswerCard(_ a: QuickAnswer.Answer) -> some View {
        HStack(alignment: .center, spacing: HandySpacing.s12) {
            Image(systemName: "equal.circle.fill").font(.nunito(size: 26)).foregroundStyle(HandyColor.accent)
            VStack(alignment: .leading, spacing: 2) {
                Text(a.line).font(.nunito(size: 20, weight: .bold)).foregroundStyle(HandyColor.textPrimary).textSelection(.enabled)
                    .lineLimit(2).minimumScaleFactor(0.7)
                if let d = a.detail { Text(d).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            }
            Spacer(minLength: 0)
            Button { Copier.copy(a.line) } label: {
                Image(systemName: "doc.on.doc").frame(width: 44, height: 44)
            }.buttonStyle(.plain).foregroundStyle(HandyColor.accent).accessibilityLabel(L("Copy"))
        }
        .padding(HandySpacing.s12)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(HandyColor.accent.opacity(0.4), lineWidth: 1))
        .accessibilityIdentifier("home-quick-answer")
    }

    private func templateGrid(_ list: [Chain]) -> some View {
        LazyVGrid(columns: [GridItem(.flexible(), spacing: HandySpacing.s12), GridItem(.flexible(), spacing: HandySpacing.s12)], spacing: HandySpacing.s12) {
            ForEach(list) { c in templateCard(c) }
        }
    }

    /// Jobs too big for a few steps: each opens the full Tenzy tool made for it.
    private var bigJobsSection: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Bigger jobs, full tools")).font(HandyFont.cardTitle).accessibilityAddTraits(.isHeader)
            Text(L("These need more than a few steps, so Tenzy has a whole tool for each.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            ForEach(BuilderIntro.bigJobs, id: \.id) { j in
                Button {
                    showTemplates = false
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { NotificationCenter.default.post(name: .openTool, object: j.id, userInfo: ["from": "builder"]) }
                } label: {
                    HStack(spacing: HandySpacing.s12) {
                        Image(systemName: j.icon).font(.nunito(size: 16, weight: .semibold)).foregroundStyle(HandyColor.accent)
                            .frame(width: 34, height: 34).background(HandyColor.accentSoft, in: Circle()).accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(L(j.name)).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).multilineTextAlignment(.leading)
                            Text(L(j.line)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.leading)
                        }
                        Spacer(minLength: 0)
                        Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary).accessibilityHidden(true)
                    }
                    .padding(HandySpacing.s12)
                    .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("bigjob-\(j.id)")
            }
        }
    }

    private func templateCard(_ c: Chain) -> some View {
        // A faint gradient drawn from the tool's own step colours, so each card reads at a glance as
        // "the photo one", "the receipt one" — and the WHOLE card runs the tool, not just a small link.
        let tints = c.steps.map(\.block.tint)
        let g = [(tints.first ?? HandyColor.accent).opacity(0.18), (tints.last ?? tints.first ?? HandyColor.accent).opacity(0.10)]
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if let v = c.steps.first(where: { $0.block == .voiceChange })?.settings["voice"], let look = ChainText.voiceLooks[v] {
                Text(look.emoji).font(.nunito(size: 26)).frame(width: 34, height: 34).accessibilityHidden(true)   // the voice's own picture
            } else {
                HStack(spacing: -8) {
                    ForEach(Array(c.steps.prefix(3).enumerated()), id: \.offset) { _, s in BlockBadge(block: s.block, size: 30) }
                }
            }
            Text(c.name).font(HandyFont.bodyStrong).lineLimit(2).multilineTextAlignment(.leading)
            Text(c.about).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).lineLimit(2).multilineTextAlignment(.leading)
            Spacer(minLength: 0)
            HStack {
                Label(L("Use"), systemImage: "play.circle.fill").font(HandyFont.micro).foregroundStyle(HandyColor.accent)
                Spacer()
                // Stays its own tap target (a Button inside the card), so only the rest of the card runs it.
                Button(L("Edit copy")) { var k = c; k.id = UUID().uuidString; k.name += " (mine)"; editHint = nil; editing = k }
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).buttonStyle(.plain)
            }
        }
        .frame(maxWidth: .infinity, minHeight: 124, alignment: .leading)
        .padding(HandySpacing.s12)
        .background {
            ZStack {
                HandyColor.surface
                LinearGradient(colors: g, startPoint: .topLeading, endPoint: .bottomTrailing)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        .contentShape(Rectangle())
        .onTapGesture { running = c }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityLabel("\(c.name). \(c.about) Opens the tool.")
    }

    private func row(_ c: Chain, mine isMine: Bool) -> some View {
        HStack(spacing: HandySpacing.s12) {
            if let f = c.steps.first { BlockBadge(block: f.block) }
            VStack(alignment: .leading, spacing: 2) {
                Text(L(ChainText.displayName(c))).font(HandyFont.bodyStrong).lineLimit(3).fixedSize(horizontal: false, vertical: true)
                Text(c.about).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(3).fixedSize(horizontal: false, vertical: true)
                if let when = c.schedule {
                    Label(when.label(uses24h: ToolSchedules.uses24h), systemImage: "bell").font(HandyFont.caption).foregroundStyle(HandyColor.accent)
                }
                if c.unavailable != nil {
                    Label(L("Has a step this phone can't run"), systemImage: "exclamationmark.triangle").font(HandyFont.caption).foregroundStyle(HandyColor.amber)
                }
            }
            Spacer(minLength: 0)
            Menu {
                Button(L("Edit")) { fromMine { editHint = nil; editing = c } }
                Button(L("Rename")) { fromMine { newName = c.name; renaming = c } }
                if mine.first?.id != c.id {
                    Button(L("Move to top")) { mine.removeAll { $0.id == c.id }; mine.insert(c, at: 0); persist(); note = "\(c.name) is now first, here and on the My Tools widget." }
                }
                Button(L("Put on Home Screen")) { fromMine { homing = c } }
                Button(L("Duplicate")) {
                    guard BuilderLimits.canSave(savedCount: mine.count, isPremium: StoreManager.shared.isPremium) else { proForSave(); return }
                    var k = c; k.id = UUID().uuidString; k.name += " copy"; k.schedule = nil
                    mine.append(k); persist(); note = "Duplicated as \(k.name)."
                }
                Button(L("Copy to share")) {
                    Copier.copy(c.shareText, note: "Tool copied — paste it in a message")
                    note = "Copied \u{201C}\(ChainText.displayName(c))\u{201D}. Paste it in a message; on their phone they copy it and tap Templates → Add a shared tool. Or use Share as a link or QR code — they just tap it."
                }
                if ToolLink.live { Button(L("Share as a link or QR code")) { fromMine { linking = c } } }
                Button(L("Delete"), role: .destructive) { confirmDelete = [c.id] }
            } label: { Image(systemName: "ellipsis.circle").accessibilityLabel(L("More")).font(.nunito(size: 20)).frame(width: 44, height: 44) }
            // A compact button with room around its word, so it never looks squeezed beside a long name.
            Button { fromMine { running = c } } label: {
                Text(L("Run")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
                    .padding(.horizontal, HandySpacing.s16).frame(minHeight: 44)
                    .background(HandyColor.accentSoft, in: Capsule())
            }.buttonStyle(.plain).fixedSize().accessibilityLabel("Run \(c.name)")
        }.cardStyle(padding: HandySpacing.s12)
    }
}

/// The builder: a vertical flow from what you give, through each step, to what you get. Each step shows what it
/// does to a sample while you build, so you see the tool working before you save it.
private struct ChainEditor: View {
    @State var chain: Chain
    /// A line from Describe it shown above the steps, e.g. that the tool is a best guess.
    var hint: String? = nil
    /// The person's own thing to try the steps on from the start (what "Show it once" was given).
    var example: ChainPayload? = nil
    var onSave: (Chain) -> Void
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var store = StoreManager.shared
    @State private var showPro = false
    @State private var previews: [StepPreview?] = []
    @State private var inputPreview: StepPreview?

    /// The person's own thing the previews run on, instead of the sample.
    @State private var own: ChainPayload?
    @State private var tryingOwn = false
    private var startKind: ChainKind { chain.steps.first?.takes ?? .image }
    private var endKind: ChainKind? { chain.steps.last?.block.gives }
    /// What the person said they start with, before there is a first step to tell us.
    @State private var startChoice: ChainKind?
    @State private var makingReminder = false
    @State private var phoneAlerts = false
    @StateObject private var leaving = LeaveGuard()
    /// The tool as it was when this page opened: only a change is asked about.
    @State private var asIs: Chain?
    private var fitting: [Block] {
        guard let end = endKind else { return startChoice.map(Block.starting(with:)) ?? [] }
        return Block.allCases.filter { end.feeds($0.takes) }
    }
    /// Steps that fit here and that this phone can run, and the ones that fit but it can't.
    private var options: [Block] { fitting.filter { $0.unavailable == nil } }
    private var missing: [Block] { fitting.filter { $0.unavailable != nil } }

    static func icon(for k: ChainKind) -> String {
        switch k {
        case .text: return "text.alignleft"; case .video: return "film"; case .audio: return "waveform"; case .pdf: return "doc.richtext"
        case .image, .photoFile, .file: return "photo"
        }
    }
    /// A name is optional: a tool saved without one is named for what it does.
    private var valid: Bool { chain.problem(starting: startKind) == nil }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                TextField(L("Name your tool"), text: $chain.name).font(HandyFont.title).accessibilityIdentifier("tool-name")
                Text(chain.name.trimmingCharacters(in: .whitespaces).isEmpty && !chain.steps.isEmpty ? "No name yet. It will be saved as \u{201C}\(ChainText.autoName(chain))\u{201D}." : "Tap the name to change it.")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading).padding(.bottom, HandySpacing.s16)
                if let hint {
                    Label(L(hint), systemImage: "sparkles").font(HandyFont.caption).foregroundStyle(HandyColor.accent)
                        .frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12).padding(.bottom, HandySpacing.s12)
                }
                if chain.steps.isEmpty, startChoice == nil {
                    startPicker
                } else {
                    let k = chain.steps.isEmpty ? (startChoice ?? .image) : startKind
                    node(icon: Self.icon(for: k), title: "You give it \(k.label)", sub: chain.steps.isEmpty ? "Now add a first step. You only see steps that work with \(k.label)." : own == nil ? "Preview uses a sample so you can see each step work." : "Each step below shows what it did to yours. Nothing is saved.")
                    if !chain.steps.isEmpty { TryYours(kind: k, own: $own, busy: tryingOwn) { Task { await refreshPreviews() } }.padding(.top, HandySpacing.s8) }
                    if chain.steps.isEmpty {
                        Button(L("Start with something else")) { startChoice = nil }.font(HandyFont.caption).padding(.top, HandySpacing.s8)
                    }
                }
                ForEach(Array(chain.steps.enumerated()), id: \.offset) { i, s in
                    connector
                    stepCard(i, s)
                }
                if !(chain.steps.isEmpty && startChoice == nil) {
                    connector
                    addMenu
                    if !store.isPremium {
                        Text(L("Free tools use the basic steps. The ones marked Pro unlock with Tenzy Pro — tap one to see what you get."))
                            .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).padding(.top, HandySpacing.s8)
                    }
                    if let first = missing.first, let why = first.unavailable {
                        Text(missing.count == 1 ? "\(first.title) is greyed out on this phone. \(why)" : "\(missing.count) steps are greyed out because this phone can't run them. Everything else works.")
                            .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).padding(.top, HandySpacing.s8)
                    }
                }
                if let end = endKind {
                    connector
                    node(icon: "checkmark.circle.fill", title: "You get \(end.label)", sub: "Then copy it, save it or share it.", tint: HandyColor.success)
                }
                if chain.steps.last?.block == .postTo {
                    // Posting ends in Post it's own card — the app opens from there — so there's no "Then" to pick.
                    Label(L("Then: the app opens with the video ready — you add a caption and tap Post."), systemImage: "arrow.up.forward.app.fill")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).padding(.top, HandySpacing.s12)
                } else if endKind != nil { finishCard.padding(.top, HandySpacing.s12) }
                if endKind != nil { ScheduleCard(schedule: $chain.schedule, name: chain.name, toolID: chain.id).padding(.top, HandySpacing.s12) }
                if endKind == .text { WatchCard(watch: $chain.watch).padding(.top, HandySpacing.s12) }
                if let p = chain.problem(starting: startKind), !chain.steps.isEmpty {
                    Text(p).font(HandyFont.caption).foregroundStyle(HandyColor.danger).padding(.top, HandySpacing.s12)
                }
            }.padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(L("Build a helper")).navigationBarTitleDisplayMode(.inline)
        .onAppear { if asIs == nil { asIs = chain } }
        .asksBeforeLeaving(asIs != nil && asIs != chain, change: chain.steps.count, with: leaving)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button(L("Cancel")) { leaving.leave { dismiss() } } }
            ToolbarItem(placement: .confirmationAction) { Button(L("Save")) { if !store.isPremium && chain.needsPro { showPro = true } else { var c = chain; c.name = ChainText.savedName(c); UsualChoices.note(c, before: ChainStore.load().first { $0.id == c.id }); onSave(c) } }.disabled(!valid) }
        }
        .onAppear { if own == nil, let example, let k = chain.startsWith, example.kind.feeds(k) { own = example } }
        .task(id: chain.steps) {
            // Yours was picked for another kind of start: back to the sample.
            if let o = own, let k = chain.startsWith, !o.kind.feeds(k) { own = nil }
            await refreshPreviews()
        }
        .sheet(isPresented: $showPro) { PaywallView().environmentObject(StoreManager.shared) }
        .sheet(isPresented: $makingReminder) {
            NavigationStack {
                ReminderMakerView().toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { makingReminder = false } } }
            }
        }
        .sheet(isPresented: $phoneAlerts) {
            NewAutomationSheet(already: []) { tool in
                phoneAlerts = false
                dismiss()
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { NotificationCenter.default.post(name: .openTool, object: tool) }
            }
        }
    }

    /// "Then": where the result goes. Email and Message open already filled in, so sending is one tap.
    private var finishCard: some View {
        let kind = Binding<ChainFinish.Kind>(
            get: { chain.finish?.kind ?? .share },
            set: { k in var f = chain.finish ?? ChainFinish(); f.kind = k; chain.finish = f })
        let to = Binding<String>(
            get: { chain.finish?.to ?? "" },
            set: { t in var f = chain.finish ?? ChainFinish(); f.to = t; chain.finish = f })
        let onePdf = Binding<Bool>(get: { chain.combine == true }, set: { chain.combine = $0 ? true : nil; if !$0 { chain.onePage = nil } })
        let onePage = Binding<Bool>(get: { chain.onePage == true }, set: { chain.onePage = $0 ? true : nil })
        let collage = Binding<Bool>(get: { chain.collage == true }, set: { chain.collage = $0 ? true : nil; if $0 { chain.combine = nil; chain.onePage = nil; chain.gif = nil; chain.versus = nil } })
        let oneGif = Binding<Bool>(get: { chain.gif == true }, set: { chain.gif = $0 ? true : nil; if $0 { chain.combine = nil; chain.onePage = nil; chain.collage = nil; chain.versus = nil } })
        let versus = Binding<Bool>(get: { chain.versus == true }, set: { chain.versus = $0 ? true : nil; if $0 { chain.combine = nil; chain.onePage = nil; chain.collage = nil; chain.gif = nil } })
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if startKind == .image, endKind != .text {
                Toggle(L("Put all pages or photos into one PDF"), isOn: Binding(get: { onePdf.wrappedValue }, set: { onePdf.wrappedValue = $0; if $0 { chain.collage = nil; chain.gif = nil; chain.versus = nil } })).font(HandyFont.caption).accessibilityIdentifier("finish-one-pdf")
                if chain.combine == true {
                    Toggle(L("All on a single page (both sides of an ID)"), isOn: onePage).font(HandyFont.caption).accessibilityIdentifier("finish-one-page")
                }
                if endKind == .image || endKind == .photoFile {
                    Toggle(L("Put all photos into one picture (a collage)"), isOn: collage).font(HandyFont.caption).accessibilityIdentifier("finish-collage")
                    Toggle(L("Play all photos as one GIF"), isOn: oneGif).font(HandyFont.caption).accessibilityIdentifier("finish-gif")
                    Toggle(L("Before and after: two photos side by side"), isOn: versus).font(HandyFont.caption).accessibilityIdentifier("finish-versus")
                }
            }
            if startKind == .pdf, endKind == .pdf {
                Toggle(L("Join several PDFs into one"), isOn: onePdf).font(HandyFont.caption).accessibilityIdentifier("finish-join-pdf")
            }
            if endKind != .text {
                TextField(L("File name (optional), e.g. Signed form {date}"), text: Binding(get: { chain.fileName ?? "" }, set: { chain.fileName = $0.isEmpty ? nil : $0 }))
                    .font(HandyFont.caption).autocorrectionDisabled()
                    .padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8))
                    .accessibilityIdentifier("finish-file-name")
                Text(L("Write {date} where today's date should go.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            Text(L("Then")).font(HandyFont.bodyStrong)
            Segments(L("Then"), selection: kind) {
                Text(L("Share")).tag(ChainFinish.Kind.share)
                Text(L("Email")).tag(ChainFinish.Kind.mail)
                Text(L("Message")).tag(ChainFinish.Kind.message)
                if endKind == .text { Text(L("Open")).tag(ChainFinish.Kind.open) }
            }.accessibilityIdentifier("finish-kind")
            if kind.wrappedValue == .open {
                Text(L("When the tool finishes, the link it made opens.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            if kind.wrappedValue == .mail || kind.wrappedValue == .message {
                TextField(kind.wrappedValue == .mail ? "Email address (optional)" : "Phone number (optional)", text: to)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                    .keyboardType(kind.wrappedValue == .mail ? .emailAddress : .phonePad)
                    .padding(HandySpacing.s12).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 10))
                    .accessibilityIdentifier("finish-to")
                Text(L(kind.wrappedValue == .mail
                     ? "When the tool finishes, an email opens with the result attached. You tap Send."
                     : "When the tool finishes, a message opens with the result attached. You tap Send."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
        }.cardStyle(padding: HandySpacing.s12)
    }

    private var connector: some View {
        Image(systemName: "arrow.down").font(.nunito(size: 14, weight: .bold)).foregroundStyle(HandyColor.textSecondary).frame(height: 28).accessibilityHidden(true)
    }

    private func node(icon: String, title: String, sub: String, tint: Color = HandyColor.accent) -> some View {
        HStack(spacing: HandySpacing.s12) {
            Image(systemName: icon).font(.nunito(size: 18, weight: .semibold)).foregroundStyle(tint).frame(width: 38, height: 38).background(tint.opacity(0.14), in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(HandyFont.bodyStrong)
                Text(sub).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            Spacer(minLength: 0)
        }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
    }

    private var addMenu: some View {
        Menu {
            // Grouped by what you want to get done, and only steps that fit what the tool has at this point.
            ForEach(Block.grouped(options), id: \.goal) { g in
                Section(g.goal) {
                    ForEach(g.blocks) { b in
                        if b.isProStep, !store.isPremium {
                            Button { showPro = true } label: { Label("\(L(b.title)) — Pro", systemImage: "lock.fill") }
                        } else {
                            Button { chain.steps.append(ChainStep(block: b, settings: UsualChoices.start(b, standard: defaults(b)))) } label: { Label(L(b.title), systemImage: b.icon) }
                        }
                    }
                }
            }
            if !missing.isEmpty {
                Section(L("Not on this phone")) {
                    ForEach(missing) { b in Button {} label: { Label(L(b.title), systemImage: b.icon) }.disabled(true) }
                }
            }
        } label: {
            Label(L(chain.steps.isEmpty ? "Add the first step" : "Add a step"), systemImage: "plus.circle.fill").font(HandyFont.bodyStrong).frame(maxWidth: .infinity, minHeight: 48)
                .background(HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
        }.accessibilityIdentifier("add-step")
    }

    /// First question of a new tool: what do you have? Everything offered after this fits the answer.
    /// The start of a new tool (Manan, 23 Nov: "the page is very bland… missing file types… what if they want a reminder
    /// tool?"). A bright card says what building does; then what you start with, each in its own colour with the files
    /// it takes; then the two ways a tool can come to you — at a time, or when something on the phone builds up; then
    /// every kind of file Tenzy opens, so nothing has to be guessed.
    private var startPicker: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s16) {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                HStack(spacing: 6) {
                    flowDot("photo.fill"); flowArrow; flowDot("wand.and.stars"); flowArrow; flowDot("paperplane.fill")
                }.accessibilityHidden(true)
                Text(L("Your own tool, in three taps")).font(.nunito(size: 22, weight: .bold)).foregroundStyle(.white)
                    .accessibilityAddTraits(.isHeader)
                Text(L("Pick what you start with. You only see steps that fit, and each one shows its result on a sample before you save."))
                    .font(HandyFont.caption).foregroundStyle(.white.opacity(0.88)).fixedSize(horizontal: false, vertical: true)
            }
            .padding(HandySpacing.s16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(PostTileGround(hex: 0x7B5CFF, icon: "wand.and.stars"))

            SectionLabel(text: L("What do you start with?"), icon: "tray.and.arrow.down.fill")
            LazyVGrid(columns: [GridItem(.flexible(), spacing: HandySpacing.s8), GridItem(.flexible(), spacing: HandySpacing.s8)], spacing: HandySpacing.s8) {
                startTile("A photo or scan", "JPG, HEIC, PNG, screenshots", "photo.fill", 0xEC4899, id: "start-photo") { startChoice = .image }
                startTile("A PDF", "Forms, contracts, statements", "doc.richtext.fill", 0xEF4444, id: "start-pdf") { startChoice = .pdf }
                startTile("A video", "MOV and MP4, from Photos or Files", "film.fill", 0x8B5CF6, id: "start-video") { startChoice = .video }
                startTile("A recording", "Voice memos, M4A, MP3, WAV", "waveform", 0xF59E0B, id: "start-audio") { startChoice = .audio }
                startTile("Text or a link", "Typed, pasted, a web page, or a PDF's words", "text.alignleft", 0x22C55E, id: "start-text") { startChoice = .text }
            }
            SectionLabel(text: L("Or have it come to you"), icon: "bell.badge.fill")
            LazyVGrid(columns: [GridItem(.flexible(), spacing: HandySpacing.s8), GridItem(.flexible(), spacing: HandySpacing.s8)], spacing: HandySpacing.s8) {
                startTile("A reminder", "At a time — once, daily or on chosen days", "bell.fill", 0x7B5CFF, id: "start-reminder") { makingReminder = true }
                startTile("When my phone…", "Space runs low, screenshots or big videos pile up", "iphone.gen3", 0x14B8A6, id: "start-phone") { phoneAlerts = true }
            }
            Text(L("A tool you build can remind you too: once it has a step, switch on “Remind me to run this”."))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Label(L("Every kind of file Tenzy opens"), systemImage: "doc.on.doc.fill").font(HandyFont.bodyStrong)
                HandyFlow(spacing: 6) {
                    ForEach(["JPG", "HEIC", "PNG", "GIF", "WebP", "PDF", "MOV", "MP4", "M4A", "MP3", "WAV", "AAC", "Word", "Excel", "RTF",
                             "TXT", "CSV", "HTML", "JSON", "VCF", "ICS", "ZIP"], id: \.self) { t in
                        Text(t).font(.nunito(size: 11, weight: .semibold)).padding(.horizontal, 8).padding(.vertical, 4)
                            .background(HandyColor.accent.opacity(0.12), in: Capsule()).foregroundStyle(HandyColor.accent)
                    }
                }
                Text(L("Open any of them from Home's File button: Word, Excel, CSV, contact cards (.vcf) and calendar files (.ics) are read for their words, and a zip opens so you can pick what's inside."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            .cardStyle(padding: HandySpacing.s12)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
    private func flowDot(_ icon: String) -> some View {
        Image(systemName: icon).font(.nunito(size: 15, weight: .bold)).foregroundStyle(.white)
            .frame(width: 36, height: 36).background(.white.opacity(0.2), in: Circle())
    }
    private var flowArrow: some View {
        Image(systemName: "arrow.right").font(.nunito(size: 11, weight: .heavy)).foregroundStyle(.white.opacity(0.7))
    }
    private func startTile(_ title: String, _ sub: String, _ icon: String, _ hex: UInt32, id: String, _ act: @escaping () -> Void) -> some View {
        Button(action: act) {
            VStack(alignment: .leading, spacing: 6) {
                Image(systemName: icon).font(.nunito(size: 18, weight: .bold)).foregroundStyle(.white)
                    .frame(width: 40, height: 40).background(.white.opacity(0.2), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .accessibilityHidden(true)
                Spacer(minLength: 0)
                Text(L(title)).font(.nunito(size: 16, weight: .bold)).foregroundStyle(.white).lineLimit(2).minimumScaleFactor(0.85)
                Text(L(sub)).font(.nunito(size: 11.5, weight: .medium)).foregroundStyle(.white.opacity(0.85)).lineLimit(2).fixedSize(horizontal: false, vertical: true)
            }
            .padding(HandySpacing.s12)
            .frame(maxWidth: .infinity, minHeight: 124, alignment: .topLeading)
            .background(PostTileGround(hex: hex, icon: icon))
            .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(id)
        .accessibilityElement(children: .combine)
    }

    private func stepCard(_ i: Int, _ s: ChainStep) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(spacing: HandySpacing.s12) {
                BlockBadge(block: s.block)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: HandySpacing.s8) {
                        Text("\(i + 1). \(L(s.block.title))").font(HandyFont.bodyStrong)
                        if s.block.isProStep, !store.isPremium { ProTag() }
                    }
                    Text(s.block.blurb).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
                Spacer(minLength: 0)
                Menu {
                    if i > 0 { Button { chain.steps.swapAt(i, i - 1) } label: { Label(L("Move up"), systemImage: "arrow.up") } }
                    if i < chain.steps.count - 1 { Button { chain.steps.swapAt(i, i + 1) } label: { Label(L("Move down"), systemImage: "arrow.down") } }
                    Button(role: .destructive) { chain.steps.remove(at: i) } label: { Label(L("Remove step"), systemImage: "trash") }
                } label: { Image(systemName: "ellipsis").accessibilityLabel(L("More")).frame(width: 44, height: 44) }
            }
            settings(i)
            if i < chain.steps.count, UsualChoices.isUsual(chain.steps[i], standard: defaults(s.block)) {
                HStack(spacing: HandySpacing.s8) {
                    Text(L("Set to what you usually pick.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    Button(L("Forget it")) { UsualChoices.forget(); if i < chain.steps.count { chain.steps[i].settings = defaults(s.block) } }.font(HandyFont.caption).accessibilityIdentifier("forget-usual")
                }
            }
            // Read by place, checked: a step just removed must not be looked up again while its card goes away.
            StepRuleRow(step: Binding(get: { i < chain.steps.count ? chain.steps[i] : s }, set: { if i < chain.steps.count { chain.steps[i] = $0 } }), given: givenKind(i))
            previewView(i < previews.count ? previews[i] : nil)
        }.cardStyle(padding: HandySpacing.s12)
    }

    /// The kind of thing step `i` is given, for the "only if" choices that make sense there.
    private func givenKind(_ i: Int) -> ChainKind {
        var k = startKind
        for s in chain.steps.prefix(i) { k = s.gives(from: k) ?? s.block.gives }
        return k
    }

    @ViewBuilder private func previewView(_ p: StepPreview?) -> some View {
        Group {
            switch p {
            case .none: HStack { ProgressView().controlSize(.small); Text(L("Trying it on a sample…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            case .text(let t): Text(t).font(.system(.caption, design: .monospaced)).lineLimit(6).frame(maxWidth: .infinity, alignment: .leading)
            case .image(let i): Image(uiImage: i).resizable().scaledToFit().frame(maxHeight: 120).clipShape(RoundedRectangle(cornerRadius: 8))
            case .file(let d): Label(d, systemImage: "doc.fill").font(HandyFont.caption)
            case .failed(let w): Label(w, systemImage: "exclamationmark.triangle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.amber)
            }
        }
        .padding(HandySpacing.s8).frame(maxWidth: .infinity, alignment: .leading)
        .background(HandyColor.bg, in: RoundedRectangle(cornerRadius: HandyRadius.small, style: .continuous))
    }

    /// Runs the chain on a sample one step at a time, keeping every step's result for the strips above.
    /// The sample page as it looks just before step `i`, for placing stamps on.
    private func pageBefore(_ i: Int) -> UIImage? {
        if i == 0 { return SampleAssets.receipt() }
        if i - 1 < previews.count, case .image(let img)? = previews[i - 1] { return img }
        return nil
    }

    /// Every step on the person's own photo, video, file or words, the way a real run does it, and nothing kept.
    private func tryOwn(_ given: ChainPayload, _ steps: [ChainStep]) async {
        try? await Task.sleep(nanoseconds: 300_000_000)
        if Task.isCancelled { return }
        tryingOwn = true; defer { tryingOwn = false }
        var value = given
        for (i, step) in steps.enumerated() {
            guard step.gives(from: value.kind) != nil else { previews[i] = .failed("Needs \(step.block.takes.label) from the step above."); return }
            let now = value
            if let rule = step.only, !rule.isBlank, await !Task.detached(priority: .userInitiated, operation: { await ChainRunner.holds(rule, now) }).value {
                if Task.isCancelled { return }
                previews[i] = .file("\(L("Not needed this time:")) \(rule.label)."); continue
            }
            let r = await Task.detached(priority: .userInitiated) { await ChainRunner.perform(step, on: now, dryRun: true) }.value
            if Task.isCancelled { return }
            switch r {
            case .success(let next): value = next; previews[i] = Self.preview(next)
            case .failure(.nothingFound) where i < steps.count - 1 && (step.block.takes == step.block.gives || step.each == true):
                previews[i] = .file(L("Found nothing here, so it was skipped — the next steps still ran."))
            case .failure(let f):
                previews[i] = .failed(ChainRunView.words(f))
                for j in (i + 1)..<steps.count { previews[j] = .file(steps[j].block.blurb) }
                return
            }
        }
    }

    private func refreshPreviews() async {
        let steps = chain.steps
        previews = Array(repeating: nil, count: steps.count)
        guard let first = steps.first else { return }
        if let own { await tryOwn(own, steps); return }
        if [.video, .audio, .pdf].contains(first.takes) {
            // There is no sample video, recording or PDF to try steps on, so say what each one will do instead of showing a result.
            previews = steps.map { s in s.block.unavailable.map { StepPreview.failed($0) } ?? StepPreview.file(s.block.blurb) }
            return
        }
        try? await Task.sleep(nanoseconds: 250_000_000)   // let a stepper settle before re-running
        if Task.isCancelled { return }
        var value: ChainPayload
        switch first.block {
        case .readText, .stamp, .photoPdf: value = .image(SampleAssets.receipt())   // paperwork steps preview on a document
        case .readCode: value = ChainText.qr("https://example.com/sale?utm_source=poster").map { .image($0) } ?? .image(SampleAssets.photo())
        case .pageText: value = .text("https://example.com/article")
        case _ where first.takes == .text: value = .text(Self.sampleText)
        default: value = .image(SampleAssets.person())
        }
        for (i, step) in steps.enumerated() {
            if Task.isCancelled { return }
            if step.gives(from: value.kind) == nil { previews[i] = .failed("Needs \(step.block.takes.label) from the step above."); continue }
            if let why = step.block.unavailable { previews[i] = .failed("Not available on this phone. " + why); return }
            if ChainExtras.noPreview.contains(step.block), step.block != .pageText {
                // These need a voice, a translator or the writing model, so the sample isn't run through them.
                previews[i] = .file(step.block.blurb)
                if step.block.gives == .text { continue }      // the steps below still preview, on the text as it was
                for j in (i + 1)..<steps.count { previews[j] = .file(steps[j].block.blurb) }
                return
            }
            switch await ChainRunner.perform(step, on: value, dryRun: true) {   // a preview never saves anything
            case .success(let next):
                value = next
                if Task.isCancelled { return }
                previews[i] = Self.preview(next)
            case .failure(let f):
                let isLast = i == steps.count - 1
                if case .nothingFound = f, !isLast, step.block.takes == step.block.gives {
                    // An optional same-type find/extract step found nothing in the sample. At run time it's
                    // skipped, not an error — show that and keep previewing the rest on the text as-is,
                    // instead of stopping and leaving the steps below spinning on "Trying it…" forever.
                    previews[i] = .file("Nothing to pull from the sample — skipped when there's none; the steps below still run.")
                    continue
                }
                previews[i] = .failed(ChainRunView.words(f))
                for j in (i + 1)..<steps.count { previews[j] = .file(steps[j].block.blurb) }   // never leave a perpetual spinner
                return
            }
        }
    }

    static let sampleText = "Team sync Friday at 3pm in Room 4. Please send the budget to Ana by Thursday. Call the vendor about the invoice. Review the launch checklist before noon. Priya Rao, Design Lead, priya@studio.example, 555 010 2030."

    private static func preview(_ p: ChainPayload) -> StepPreview {
        switch p {
        case .text(let t): return .text(t)
        case .image(let i): return .image(i)
        case .file(let d, let ext):
            if ChainPayload.isPhoto(ext), let i = BigPhoto.open(d) { return .image(i) }
            if ["csv", "vcf", "ics"].contains(ext), let t = String(data: d, encoding: .utf8) { return .text(t) }
            return .file("\(ext.uppercased()) file · \(SizeTarget.format(d.count))")
        case .video(let u): return .file("Video · " + (SizeTarget.fileSize(u).map(SizeTarget.format) ?? "ready"))
        }
    }

    private func defaults(_ b: Block) -> [String: String] { Describe.defaults(b) }

    private func settings(_ i: Int) -> some View {
        StepSettings(step: Binding(get: { i < chain.steps.count ? chain.steps[i] : ChainStep(block: .cleanText) }, set: { if i < chain.steps.count { chain.steps[i] = $0 } }), page: { pageBefore(i) })
    }
}

/// The choices one step has, the same in the editor and on the plan "Describe it" shows.
struct StepSettings: View {
    @Binding var step: ChainStep
    /// The page a stamp is placed on, as it looks before this step.
    var page: () -> UIImage? = { nil }

    @ViewBuilder var body: some View {
        switch step.block {
        case .shrinkImage:
            // A short list of limits, down to the 20-50 KB that government and bank upload forms ask for.
            let mb = Double(step.settings["mb"] ?? "2") ?? 2
            Picker(L("Size limit"), selection: Binding(get: { mb }, set: { step.settings["mb"] = String($0) })) {
                ForEach((ChainImage.limits.contains(mb) ? ChainImage.limits : (ChainImage.limits + [mb]).sorted()), id: \.self) { v in Text(L("Under ") + ChainImage.limitLabel(v)).tag(v) }
            }.pickerStyle(.menu).font(HandyFont.caption)
        case .chatLink:
            HStack {
                Text(L("Country code  +")).font(HandyFont.caption)
                TextField(L("1"), text: Binding(get: { step.settings["cc"] ?? "1" }, set: { step.settings["cc"] = $0.filter(\.isNumber) }))
                    .keyboardType(.numberPad).font(HandyFont.caption).frame(width: 60)
                    .padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8))
            }
            Text(L("Used when the number is written without one.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        case .addToList:
            TextField(L("Sheet name"), text: Binding(get: { step.settings["list"] ?? RunningList.defaultName }, set: { step.settings["list"] = $0 }))
                .font(HandyFont.caption).autocorrectionDisabled().padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8))
            Text(L("Write {month} to start a fresh sheet each month. The sample shown here is not saved.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        case .stamp:
            StampEditor(marks: Binding(get: { step.settings["marks"] ?? StampPlan.standard.text }, set: { step.settings["marks"] = $0 }), page: page())
        case .watermark:
            TextField(L("Words to write across it"), text: Binding(get: { step.settings["text"] ?? "" }, set: { step.settings["text"] = $0 }))
                .font(HandyFont.caption).padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8))
            Toggle(L("Add today's date each time it runs"), isOn: Binding(get: { step.settings["date"] != "no" }, set: { step.settings["date"] = $0 ? "yes" : "no" }))
                .font(HandyFont.caption).tint(HandyColor.accent).accessibilityIdentifier("mark-date")
        case .hideSensitive:
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(ChainText.hideWhat, id: \.id) { w in HChip(text: L(w.name), selected: step.covers == w.id) { step.settings["what"] = w.id } }
            }
        case .resizePhoto:
            Picker(L("Size"), selection: Binding(get: { step.settings["size"] ?? "413x531" }, set: { step.settings["size"] = $0 })) {
                ForEach(ChainImage.sizes, id: \.value) { s in Text(s.label).tag(s.value) }
            }.pickerStyle(.menu).font(HandyFont.caption)
        case .cleanText:
            Segments(L("Keep as"), selection: Binding(get: { step.settings["shape"] ?? "lines" }, set: { step.settings["shape"] = $0 })) {
                Text(L("Keep lines")).tag("lines"); Text(L("One paragraph")).tag("paragraph")
            }
        case .summarize:
            let n = Int(step.settings["sentences"] ?? "3") ?? 3
            Stepper("\(n) sentences", value: Binding(get: { n }, set: { step.settings["sentences"] = String($0) }), in: 1...8).font(HandyFont.caption)
            Segments(L("As"), selection: Binding(get: { step.settings["format"] ?? "paragraph" }, set: { step.settings["format"] = $0 })) {
                Text(L("Paragraph")).tag("paragraph"); Text(L("Bullets")).tag("bullets")
            }
        case .videoShrink:
            let limit = ChainText.videoLimit(step.settings["mb"])
            Picker(L("Size limit"), selection: Binding(get: { limit }, set: { step.settings["mb"] = ChainPlanner.text($0) })) {
                ForEach(ChainText.videoLimits.contains(limit) ? ChainText.videoLimits : (ChainText.videoLimits + [limit]).sorted(), id: \.self) { Text(L("Under ") + ChainImage.limitLabel($0)).tag($0) }
            }.pickerStyle(.menu).font(HandyFont.caption)
        case .returnBy:
            Segments(L("Return window"), selection: Binding(get: { ChainText.returnDays(step.settings["days"]) }, set: { step.settings["days"] = String($0) })) {
                ForEach(ChainText.returnWindows, id: \.self) { Text(L("\($0) days")).tag($0) }
            }
        case .videoTrim:
            Segments(L("Which part"), selection: Binding(get: { step.settings["side"] == "last" ? "last" : "first" }, set: { step.settings["side"] = $0 })) {
                Text(L("The start")).tag("first"); Text(L("The end")).tag("last")
            }
            let secs = Int(step.settings["secs"] ?? "") ?? 30
            Segments(L("How long"), selection: Binding(get: { secs }, set: { step.settings["secs"] = String($0) })) {
                ForEach(ChainText.trimLengths.contains(secs) ? ChainText.trimLengths : (ChainText.trimLengths + [secs]).sorted(), id: \.self) { Text(L("\($0) sec")).tag($0) }
            }
        case .videoRotate:
            Segments(L("Turn"), selection: Binding(get: { step.settings["turn"] ?? "right" }, set: { step.settings["turn"] = $0 })) {
                Text(L("Right")).tag("right"); Text(L("Left")).tag("left"); Text(L("Upside down")).tag("flip")
            }
        case .translate:
            Picker(L("Into"), selection: Binding(get: { ChainText.languageCode(step.settings["to"]) }, set: { step.settings["to"] = $0 })) {
                ForEach(ChainText.languages, id: \.code) { Text($0.name).tag($0.code) }
            }.pickerStyle(.menu).font(HandyFont.caption)
            Text(L("The first time you use a language, the phone may ask to download it.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        case .speechText:
            SpokenLanguageMenu(id: Binding(get: { step.settings["lang"] ?? "auto" }, set: { step.settings["lang"] = $0 }))
            Text(L("Set this to the language spoken in the recording. The first time, the phone may ask to download it.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        case .rewrite:
            Picker(L("Make it"), selection: Binding(get: { ChainText.rewriteStyle(step.settings["style"]) }, set: { step.settings["style"] = $0 })) {
                ForEach(ChainText.rewriteStyles, id: \.id) { Text($0.name).tag($0.id) }
            }.pickerStyle(.menu).font(HandyFont.caption)
        case .pdfShrink:
            let limit = ChainText.pdfLimit(step.settings["mb"])
            Picker(L("Size limit"), selection: Binding(get: { limit }, set: { step.settings["mb"] = ChainPlanner.text($0) })) {
                ForEach(ChainText.pdfLimits.contains(limit) ? ChainText.pdfLimits : (ChainText.pdfLimits + [limit]).sorted(), id: \.self) { Text(L("Under ") + ChainImage.limitLabel($0)).tag($0) }
            }.pickerStyle(.menu).font(HandyFont.caption)
        case .pdfLock:
            SecureField(L("Password"), text: Binding(get: { step.settings["password"] ?? "" }, set: { step.settings["password"] = $0 }))
                .textInputAutocapitalization(.never).autocorrectionDisabled()
                .font(HandyFont.caption).padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8))
            Text(L("Kept on this phone with the tool. It is left out when you copy the tool to share.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Toggle(L("Needs a password to open"), isOn: Binding(get: { step.settings["open"] != "0" }, set: { step.settings["open"] = $0 ? "1" : "0" }))
                .font(HandyFont.caption).tint(HandyColor.accent)
            TextField(L("Watermark words (optional)"), text: Binding(get: { step.settings["mark"] ?? "" }, set: { step.settings["mark"] = $0 }))
                .font(HandyFont.caption).padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8))
                .accessibilityIdentifier("lock-mark")
            TextField(L("Who is this copy for? (optional)"), text: Binding(get: { step.settings["for"] ?? "" }, set: { step.settings["for"] = $0 }))
                .font(HandyFont.caption).padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8))
            Segments(L("Watermark"), selection: Binding(get: { step.settings["style"] ?? "diagonal" }, set: { step.settings["style"] = $0 })) {
                ForEach(PDFSecure.Protection.Style.allCases) { Text(L($0.title)).tag($0.rawValue) }
            }
            Toggle(L("Block printing"), isOn: Binding(get: { step.settings["noprint"] == "1" }, set: { step.settings["noprint"] = $0 ? "1" : "0" }))
                .font(HandyFont.caption).tint(HandyColor.accent)
            Toggle(L("Block copying the words"), isOn: Binding(get: { step.settings["nocopy"] == "1" }, set: { step.settings["nocopy"] = $0 ? "1" : "0" }))
                .font(HandyFont.caption).tint(HandyColor.accent)
        case .pdfPages:
            TextField(L("Pages, e.g. 1-3, 5 (empty keeps all)"), text: Binding(get: { step.settings["pages"] ?? "" }, set: { step.settings["pages"] = $0 }))
                .keyboardType(.numbersAndPunctuation).autocorrectionDisabled()
                .font(HandyFont.caption).padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8))
        case .emojiFaces:
            Segments(L("Emoji"), selection: Binding(get: { ChainText.faceEmoji(step.settings["emoji"]) }, set: { step.settings["emoji"] = $0 })) {
                ForEach(ChainText.faceEmojis, id: \.self) { Text($0).tag($0) }
            }
        case .meme:
            TextField(L("Top line"), text: Binding(get: { step.settings["top"] ?? "" }, set: { step.settings["top"] = $0 }))
                .font(HandyFont.caption).padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8)).accessibilityIdentifier("meme-top")
            TextField(L("Bottom line"), text: Binding(get: { step.settings["bottom"] ?? "" }, set: { step.settings["bottom"] = $0 }))
                .font(HandyFont.caption).padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8)).accessibilityIdentifier("meme-bottom")
            Text(L("Leave them empty to type new words every time you run the tool.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        case .videoSpeed:
            SpeedRows(rate: Binding(get: { ChainText.speedRate(step.settings["speed"]) }, set: { step.settings["speed"] = ChainPlanner.text($0) }))
        case .artFilter:
            Picker(L("Style"), selection: Binding(get: { PixelArt.style(step.settings["style"]) }, set: { step.settings["style"] = $0 })) {
                ForEach(PixelArt.styles, id: \.id) { Text($0.name).tag($0.id) }
            }.pickerStyle(.menu).font(HandyFont.caption)
        case .voiceChange:
            let current = ChainText.voices.first { $0.id == step.settings["voice"] }?.id ?? "chipmunk"
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(ChainText.voices, id: \.id) { v in
                    HChip(text: "\(ChainText.voiceLooks[v.id]?.emoji ?? "") \(L(v.name))", selected: current == v.id) { step.settings["voice"] = v.id }
                }
            }
        case .videoCelebrate:
            Picker(L("Celebration"), selection: Binding(get: { step.settings["theme"] ?? "" }, set: { step.settings["theme"] = $0 })) {
                Text(L("The next one coming up")).tag("")
                ForEach(Celebrate.ordered()) { t in Text("\(t.emoji) \(L(t.name))").tag(t.id) }
            }.pickerStyle(.menu).font(HandyFont.caption)
            TextField(L("Words on the video (empty = the greeting)"), text: Binding(get: { step.settings["text"] ?? "" }, set: { step.settings["text"] = $0 }))
                .font(HandyFont.caption).padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8))
                .accessibilityIdentifier("celebrate-block-words")
            Text(L("For looks, light, motion, dragging the words and any typed celebration, open Video effects.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        case .postTo:
            let current = SocialPost.platform(step.settings["platform"] ?? "")?.id ?? "tiktok"
            HandyFlow(spacing: 6) {
                ForEach(SocialPost.platforms) { p in
                    HChip(text: L(p.name), selected: current == p.id) { step.settings["platform"] = p.id }
                }
            }
            if let p = SocialPost.platform(current) {
                Text("\(L("Made for")) \(L(p.name)): \(L(p.shape == .tall ? "tall 9:16" : "keeps its shape"))\(p.maxSeconds.map { ", " + L("up to") + " " + SocialPost.clock($0) } ?? ""). \(L("Then it opens the app with the video ready."))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
        case .videoLoop:
            let current = Boomerang.style(step.settings["style"]).id
            HandyFlow(spacing: 6) {
                    ForEach(Boomerang.styles) { st in
                        HChip(text: "\(st.emoji) \(L(st.name))", selected: current == st.id) { step.settings["style"] = st.id }
                    }
                }
            Text(L(Boomerang.style(current).line)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        case .convertImage:
            Segments(L("Format"), selection: Binding(get: { step.settings["format"] ?? "JPG" }, set: { step.settings["format"] = $0 })) {
                ForEach(ImageStudio.Format.allCases, id: \.rawValue) { Text($0.rawValue).tag($0.rawValue) }
            }
        case .photoPdf:
            Segments(L("Page size"), selection: Binding(get: { step.settings["pagesize"] ?? "auto" }, set: { step.settings["pagesize"] = $0 })) {
                Text(L("Fit the photo")).tag("auto"); Text(L("A4")).tag("a4"); Text(L("US Letter")).tag("letter")
            }
            Toggle(L("Searchable text (find & copy)"), isOn: Binding(get: { step.settings["searchable"] != "false" }, set: { step.settings["searchable"] = $0 ? "true" : "false" })).font(HandyFont.caption)
        case .readAloud:
            Segments(L("Speed"), selection: Binding(get: { step.settings["speed"] ?? "normal" }, set: { step.settings["speed"] = $0 })) {
                Text(L("Slow")).tag("slow"); Text(L("Normal")).tag("normal"); Text(L("Fast")).tag("fast")
            }
        case .makeQr:
            Segments(L("Sturdiness"), selection: Binding(get: { step.settings["sturdiness"] ?? "normal" }, set: { step.settings["sturdiness"] = $0 })) {
                Text(L("Normal")).tag("normal"); Text(L("High")).tag("high")
            }
            Text(L("High survives scuffs and a logo in the middle.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        case .passportPhoto:
            Picker(L("Country"), selection: Binding(get: { step.settings["country"] ?? "us" }, set: { step.settings["country"] = $0 })) {
                ForEach(PassportPhoto.specs) { Text(L($0.name)).tag($0.id) }
            }.font(HandyFont.caption)
        default: EmptyView()
        }
    }
}

/// The original sizes of a batch's photos, filled in as each one loads.
final class BeforeSizes: @unchecked Sendable {
    private var map: [Int: Int] = [:]
    private let lock = NSLock()
    func set(_ i: Int, _ v: Int) { lock.lock(); map[i] = v; lock.unlock() }
    func get(_ i: Int) -> Int? { lock.lock(); defer { lock.unlock() }; return map[i] }
}

/// One photo's outcome in a batch run. Files and pictures are written to a temporary folder straight away,
/// so twenty full-size results never sit in memory together.
struct BatchItem: Identifiable {
    let id = UUID()
    let n: Int
    var url: URL?
    var text: String?
    var summary = ""
    var note: String?
    /// A gentle best-effort note (not an error): the flow still delivered this, but a later step couldn't
    /// finish, so this says what it would take to get the full result. The row still counts as done.
    var hint: String?

    static func make(n: Int, payload: ChainPayload, in dir: URL, named: String? = nil, tool: String = "", hint: String? = nil) -> BatchItem {
        var b = BatchItem(n: n)
        b.hint = hint
        func write(_ d: Data, _ ext: String) {
            let u = dir.appendingPathComponent(ChainName.file(pattern: named, tool: tool, index: n, ext: ext))
            if (try? d.write(to: u)) != nil { b.url = u; b.summary = "\(SizeTarget.format(d.count)) · \(ext.uppercased())" } else { b.note = "Couldn't save this result." }
        }
        switch payload {
        case .text(let t): b.text = t; b.summary = "\(t.count) characters"
        case .image(let i): if let d = i.jpegData(compressionQuality: 0.92) { write(d, "jpg") } else { b.note = "Couldn't save this result." }
        case .file(let d, let ext): write(d, ext)
        case .video(let u): b.url = u; b.summary = (SizeTarget.fileSize(u).map(SizeTarget.format) ?? "") + " · VIDEO"
        }
        return b
    }
}

/// Give it a photo or some text, see the result, copy or share it.
struct ChainRunView: View {   // internal (not private) so the test target can reach ChainRunView.words(_:)
    let chain: Chain
    /// Handed over already ("Start with what you have"): the tool runs on it straight away.
    var initial: ChainPayload? = nil
    /// Several photos picked at once (from "What to do with it"): each one gets the same steps, like a batch picked here.
    var initialMany: [ChainPayload] = []
    /// The other videos, recordings or PDFs picked with `initial`: each waits in line for its own run.
    var initialRest: [ChainPayload] = []
    /// Home's first-minute demo on a sample: shown working for everyone, Pro or not (nothing of theirs is used).
    var demo = false
    @State private var started = false
    @State private var inputVideo: URL?
    /// The photos a flipbook was made from, so its finish can try every other animation on them.
    @State private var animPhotos: [UIImage] = []
    /// A collage's or a photos GIF's photos, so its result can switch looks without picking them again.
    @State private var collagePhotos: [UIImage] = []
    /// The last single run's input and tool, so "Try another look" can run it again with one choice changed.
    @State private var runInput: ChainPayload?
    @State private var runTool: Chain?
    @State private var runNotes: [String] = []        // said while it works: how long it usually takes, a low battery
    @State private var runSerial = 0
    @State private var scamChecked: String?
    /// A receipt held back for a look (26 Dec): shown as the editable card, with "Add to sheet" right there.
    @State private var reviewKey: String?
    /// The run waiting for the first-time sheet choice.
    @State private var sheetFirst: (() -> Void)?
    @State private var pickingSheetFolder = false
    /// A video waiting for you to pick its part (tools that keep a stretch: stories, reels, first minute).
    @State private var choosing: URL?
    @State private var partRange: ClosedRange<Double>?
    /// The speed picked for the video on this screen, before the run.
    @State private var speedPicked: Double?
    @State private var speedRest: [ChainPayload] = []
    @State private var partStart: Double = 0
    @State private var partEnd: Double = 0
    @State private var partLength: Double = 0
    @State private var partFrames: [UIImage] = []
    @State private var lastStepInput: ChainPayload?
    /// The job running now, so Stop can end it (no time limits — a long video takes its time, and you decide).
    @State private var runTask: Task<Void, Never>?
    @State private var picks: [PhotosPickerItem] = []
    @State private var batch: [BatchItem] = []
    /// When a run hands back several PDFs: join them into one (nil = not decided yet, use the tool's default).
    @State private var mergePDFs: Bool?
    @State private var mergedPDF: URL?
    @State private var progress = ""
    @State private var progressValue: Double = 0   // 0 = indeterminate
    @State private var outbox: Outbox?
    @State private var sending = false
    @State private var scanning = false
    @State private var selfie = false
    @State private var signing = false
    /// What was picked before the signature existed: run as soon as it's drawn.
    @State private var afterSigning: (() -> Void)?
    @State private var hasSignature = DocEngine.savedSignature != nil
    @State private var myName = StampBook.name
    /// Decided once when the screen opens, so the field doesn't vanish while the name is being typed.
    @State private var askName = StampBook.name.trimmingCharacters(in: .whitespaces).isEmpty
    @State private var text = ""
    @StateObject private var speech = SpeechStream()
    @State private var pickingContact = false
    @State private var pickingPDF = false
    @State private var videoPick: PhotosPickerItem?
    @State private var livePick: PhotosPickerItem?
    /// A meme's words can be typed fresh for each run.
    @State private var memeTop = ""
    @State private var watermarkWords = ""
    /// The words the shown copy was really marked with (4 Dec: the card said one thing, the picture another).
    @State private var markedWith = ""
    @State private var remark: Task<Void, Never>?
    @State private var memeBottom = ""
    @State private var memeIdeas: [MemeWriter.Lines] = []
    @State private var memeWriting = false
    @State private var memeLoaded = false
    /// The photos picked for a meme are held so the caption can be typed in any order and re-applied
    /// without picking again — pick first or type first, then tap Make meme as many times as you like.
    @State private var memePhotos: [UIImage] = []
    @StateObject private var here = WhereAmI()
    @StateObject private var recorder = QuickRecorder()
    /// What each result of a many-at-once run is called in the list: a photo, or a file.
    @State private var noun = "Photo"
    @State private var busy = false
    @State private var result: ChainPayload?
    /// The photo as it came in (with its hidden details), so the result can say what changed and what was removed.
    @State private var originalPhoto: Data?
    /// The photo this run started from, so a result can show it beside the answer.
    @State private var inputPhoto: UIImage?
    @State private var boardSource: UIImage?         // a whiteboard/list photo shows the board review and planner, not plain text
    @State private var passportSource: UIImage?      // a passport step shows the full passport screen, not a bare file
    @State private var watchLine: String?
    @State private var message: String?
    @State private var report: ChainRunner.RunReport?   // the per-step "what went through" story, for multi-step flows
    @ObservedObject private var store = StoreManager.shared
    @State private var showPro = false
    @Environment(\.dismiss) private var dismiss

    private var start: ChainKind { chain.steps.first?.takes ?? .image }
    private var hasMeme: Bool { chain.steps.contains { $0.block == .meme } }
    /// A QR-making result gets the long-press "what's inside this code" preview; ordinary photos don't.
    private var isQRResult: Bool { chain.steps.contains { [.makeQr, .contactQr, .wifiQr].contains($0.block) } }
    /// A free user can't run a tool that uses a Pro step; they see the lock card instead of the inputs.
    private var locked: Bool { !demo && !store.isPremium && chain.needsPro && !Launch.uitest && !AppEnv.isTestBuild }

    /// The tool as it runs this time: a meme step takes the words typed on this screen.
    private var runChain: Chain {
        guard hasMeme || hasWatermark || partRange != nil || speedPicked != nil else { return chain }
        var c = chain
        if let r = speedPicked, c.steps.first?.block == .videoSpeed { c.steps[0].settings["speed"] = ChainPlanner.text(r) }
        // The part of the video picked on this screen.
        if let r = partRange, let i = c.steps.firstIndex(where: { $0.block == .videoTrim }) {
            c.steps[i].settings["start"] = String(r.lowerBound); c.steps[i].settings["end"] = String(r.upperBound)
        }
        for i in c.steps.indices where c.steps[i].block == .meme {
            c.steps[i].settings["top"] = memeTop; c.steps[i].settings["bottom"] = memeBottom
        }
        // Your own words across the copy, typed right here — not hidden in the tool's edit screen.
        for i in c.steps.indices where c.steps[i].block == .watermark {
            c.steps[i].settings["text"] = watermarkWords.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return c
    }
    private var hasWatermark: Bool { chain.steps.contains { $0.block == .watermark } }

    /// "Your watermark": who the copy is for, typed on the run screen, remembered per tool, with ready-made
    /// choices for the usual cases and a live line showing exactly what will be written (date added).
    @ViewBuilder private var watermarkSetup: some View {
        if hasWatermark {
            WatermarkWordsCard(words: $watermarkWords, storeKey: "tenzy.watermark.\(chain.id)",
                               fallback: chain.steps.first(where: { $0.block == .watermark })?.settings["text"] ?? "For verification only")
                // New words after the copy is made: it is marked again with them (after a short pause while typing).
                .onChange(of: watermarkWords) { _, w in
                    remark?.cancel()
                    guard result != nil, !busy, w != markedWith, let orig = originalPhoto else { return }
                    remark = Task { try? await Task.sleep(nanoseconds: 900_000_000); if !Task.isCancelled { await MainActor.run { go(.file(orig, ext: "jpg")) } } }
                }
        }
    }

    /// Draw the meme onto the photos held from the last pick, using whatever caption is typed right now.
    /// Lets the order be either way round and lets the caption be changed and re-applied with one tap.
    private func suggestMemes() {
        memeWriting = true
        let photo = memePhotos.first ?? inputPhoto
        Task {
            let ideas = await MemeWriter.suggest(for: photo)
            await MainActor.run { memeIdeas = ideas; memeWriting = false }
        }
    }

    private func makeMeme() {
        guard !memePhotos.isEmpty else { return }
        if memePhotos.count == 1 { go(.image(memePhotos[0])) }
        else { let imgs = memePhotos; runBatch(count: imgs.count) { i in imgs[i] } }
    }

    var body: some View {
        if locked { lockCard } else { runBody }
    }

    /// The step that says what this flow is for: its icon and colour lead the page.
    private var heroBlock: Block { chain.steps.isEmpty ? .summarize : Guide.keyBlock(chain, kind: start) }

    private var hero: some View {
        ToolHero(title: chain.name, subtitle: chain.about, tint: heroBlock.tint,
                 steps: chain.steps.map { ($0.block.icon, L($0.block.title)) },
                 hint: chain.wants.map { "Works best with \($0)." }) {
            BlockBadge(block: heroBlock, size: 52)
        }
    }

    /// Shown when a free user opens a tool that uses a Pro step: what it needs, and a one-tap path to Pro.
    private var lockCard: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                hero
                StuckNote()
                VStack(spacing: HandySpacing.s12) {
                    ZStack { Circle().fill(HandyColor.accentSoft).frame(width: 72, height: 72); Image(systemName: "lock.fill").font(.nunito(size: 30)).foregroundStyle(HandyColor.accent) }
                    Text(L("A Pro tool")).font(.nunito(size: 22, weight: .bold))
                    Text(L("This tool uses \(chain.proSteps.count == 1 ? "a Pro step" : "Pro steps") (\(chain.proSteps.map(\.title).joined(separator: ", "))). Go Pro to run it — plus every Pro step, every tool, and no daily limits."))
                        .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
                    Button { showPro = true } label: { Label(store.showsFreeTrial ? String(format: L("Try Pro free for %@"), store.trialLengthWords) : L("See Pro plans"), systemImage: "crown.fill").frame(maxWidth: .infinity) }.primaryButton()
                }.frame(maxWidth: .infinity).padding(.top, HandySpacing.s24)
            }.padding(HandySpacing.gutter)
        }
        .background(Ground())
        .pinnedDone { dismiss() }
        .sheet(isPresented: $showPro) { PaywallView().environmentObject(StoreManager.shared) }
    }

    private var runBody: some View {
        ScrollView {
            ScrollViewReader { reader in
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                // Tell the person what this flow does, the steps it runs and what good input looks like, the moment
                // it opens — on the tool's own card, instead of a bare title over file buttons.
                hero
                StuckNote()
                stampSetup
                watermarkSetup
                if hasMeme {
                    // Funny lines written for this photo — tap one to use it, or type your own.
                    Button { suggestMemes() } label: {
                        Label(L(memeIdeas.isEmpty ? "Write funny lines for me" : "New ideas"), systemImage: "sparkles").frame(maxWidth: .infinity)
                    }.secondaryButton().disabled(memeWriting).accessibilityIdentifier("run-meme-ideas")
                    if memeWriting { ToolProgressBar(label: "Thinking of something funny…", showsTime: false) }
                    ForEach(memeIdeas, id: \.self) { idea in
                        Button { memeTop = idea.top; memeBottom = idea.bottom; if !memePhotos.isEmpty { makeMeme() } } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(idea.top).font(HandyFont.caption.weight(.heavy))
                                Text(idea.bottom).font(HandyFont.caption.weight(.heavy)).foregroundStyle(HandyColor.accent)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading).padding(HandySpacing.s12)
                            .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }.buttonStyle(.plain)
                    }
                    TextField(L("Top line"), text: $memeTop).padding(HandySpacing.s12).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 12)).accessibilityIdentifier("run-meme-top")
                    TextField(L("Bottom line"), text: $memeBottom).padding(HandySpacing.s12).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 12)).accessibilityIdentifier("run-meme-bottom")
                    if !memePhotos.isEmpty {
                        // The photos are already picked and held — one tap draws the current caption onto them,
                        // and tapping again after editing the words re-draws, with no need to pick again.
                        Button { makeMeme() } label: { Label(L("Make meme"), systemImage: "wand.and.stars").frame(maxWidth: .infinity) }
                            .primaryButton().disabled(busy || (memeTop.isEmpty && memeBottom.isEmpty)).accessibilityIdentifier("run-meme-make")
                        Text(L("\(memePhotos.count) photo\(memePhotos.count == 1 ? "" : "s") ready. Change the words above and tap Make meme again any time.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                }
                if let why = chain.unavailable {
                    Label(L(why), systemImage: "exclamationmark.triangle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.amber).cardStyle(padding: HandySpacing.s12)
                }
                // While a job runs, new picks wait: the inputs step aside for one working card, so the result on screen is
                // always the thing you picked (two jobs racing gave a preview of one video and a share of another).
                // (The note used to be an overlay on a Group, which SwiftUI repeats on every child — three inputs drew
                // three stacked banners.)
                if !busy {
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                SectionLabel(text: "Start with", icon: ChainEditor.icon(for: start))
                if start == .audio {
                    audioInputs
                } else if start == .pdf {
                    pdfInputs
                } else if start == .video {
                    Group {
                        LinePhotosPicker(selection: $videoPick, matching: .videos) { Label(L(result == nil ? "Choose a video" : "Choose another video"), systemImage: "film").frame(maxWidth: .infinity) }
                            .primaryButton().accessibilityIdentifier("run-video")
                        CameraButton(video: true, took: { t in
                            guard case .video(let u) = t else { return }
                            busy = true; result = nil; message = nil; batch = []; outbox = nil; progress = "Getting the video ready…"; progressValue = 0
                            runTask = Task { await takeVideo(u) }
                        }) { Label(L("Record a video"), systemImage: "video").frame(maxWidth: .infinity) }
                            .secondaryButton().accessibilityIdentifier("run-record-video")
                        PhotosPicker(selection: $livePick, matching: .livePhotos) { Label(L("Choose a Live Photo"), systemImage: "livephoto").frame(maxWidth: .infinity) }
                            .secondaryButton().accessibilityIdentifier("run-live-photo")
                        Text(L("Long videos can take a few minutes — the bar shows how far along it is. A Live Photo is used as its short video.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                } else if start != .text {
                    SmartPhotoFilesButton(kind: photoKind, max: 20, picked: { takePicked($0) }) { Label(L("Choose photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity) }.primaryButton()
                        .accessibilityIdentifier("run-choose-photos")
                    if chain.steps.first?.block == .passportPhoto {
                        // A passport photo starts from a portrait, never a scan or a PDF.
                        Button { selfie = true } label: { Label(L("Take one now"), systemImage: "camera").frame(maxWidth: .infinity) }
                            .secondaryButton().accessibilityIdentifier("run-selfie")
                        PassportTips()
                    } else if VNDocumentCameraViewController.isSupported, !BuilderView.pictureOnly(chain) {
                        Button { scanning = true } label: { Label(L("Scan a document"), systemImage: "doc.viewfinder").frame(maxWidth: .infinity) }
                            .secondaryButton().accessibilityIdentifier("run-scan")
                    }
                    // 11 Dec, Manan's iPhone: "Turn a photo into emoji art" offered Scan a document and Choose a PDF, and
                    // said its pages "all go into one PDF". A picture job takes photos only.
                    if chain.steps.first?.block != .passportPhoto, !BuilderView.pictureOnly(chain) {
                        Button { pickingPDF = true } label: { Label(L("Choose a PDF"), systemImage: "doc.richtext").frame(maxWidth: .infinity) }
                            .secondaryButton().accessibilityIdentifier("run-pdf")
                    }
                    Text(chain.combine == true && !BuilderView.pictureOnly(chain) ? "Pick or scan as many pages as you need. They all go into one PDF." : chain.collage == true ? "Pick up to 20 photos. They are laid out as one picture." : chain.gif == true ? "Pick up to 20 photos. They play one after another as a GIF." : chain.flipbook == true ? "Pick 2–20 photos. They flip like the pages of a book." : chain.versus == true ? "Pick two photos: the before, then the after." : (chain.steps.last?.block == .photoPdf ? "Pick one, or up to 20 at once. At the end, keep them as separate PDFs or join them into one." : "Pick one, or up to 20 at once. Each one gets the same steps."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                } else {
                    // Ways to get the words in without typing them.
                    // System paste control: one tap, no recurring "Allow Paste" prompt. The old custom
                    // button read UIPasteboard directly, so iOS asked for permission on every single paste.
                    PasteButton(supportedContentTypes: [.plainText, .url, .image]) { providers in pasteInto(providers) }
                        .labelStyle(.titleAndIcon)
                        .buttonBorderShape(.roundedRectangle(radius: 12))
                        .tint(HandyColor.accentSoft)
                        .foregroundStyle(HandyColor.accent)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .accessibilityIdentifier("in-paste")
                    // Only the ways that make sense for this tool (a scam check takes a screenshot or photo of the
                    // message; nobody speaks one in).
                    HStack(spacing: HandySpacing.s8) {
                        ForEach(chain.textInputs, id: \.self) { k in
                            switch k {
                            case .screenshot:
                                SmartPhotoButton(kind: .screenshot, max: 1, picked: { imgs in readWords(imgs) }) { fillLabel("Screenshot", "iphone") }
                                    .buttonStyle(.plain).accessibilityIdentifier("in-screenshot")
                            case .photo:
                                SmartPhotoButton(kind: .any, max: 1, picked: { imgs in readWords(imgs) }) { fillLabel("Photo", "photo") }
                                    .buttonStyle(.plain).accessibilityIdentifier("in-photo")
                            case .pdf: fill("PDF", "doc.richtext", id: "in-pdf") { pickingPDF = true }
                            case .speak: fill(speech.running ? "Stop" : "Speak", speech.running ? "stop.circle.fill" : "mic", id: "in-speak") { toggleSpeech() }
                            case .contact: fill("Contact", "person.crop.circle", id: "in-contact") { pickingContact = true }
                            case .location: fill(here.looking ? "Finding…" : "Where I am", "location", id: "in-location") { addLocation() }
                            }
                        }
                    }
                    if speech.running { Text(speech.live.isEmpty ? "Listening… tap Stop when you're done." : speech.live).font(HandyFont.caption).foregroundStyle(HandyColor.accent) }
                    if let e = speech.errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
                    // Capped so a long paste or a whole file scrolls *inside* this box instead of
                    // stretching down the page — the Run button and everything after it stay reachable.
                    // The system editor paints its own opaque black; hidden here so the box sits on the card's
                    // surface, with a placeholder that names what to put in (Gold Book C2, A2).
                    TextEditor(text: $text)
                        .scrollContentBackground(.hidden)
                        .font(HandyFont.body)
                        .frame(minHeight: 140, maxHeight: 260)
                        .overlay(alignment: .topLeading) {
                            if text.isEmpty {
                                Text(chain.wants.map { "Type or paste \($0) here." } ?? "Type or paste here.")
                                    .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                                    .padding(.horizontal, 5).padding(.vertical, 8)
                                    .allowsHitTesting(false)
                            }
                        }
                        .cardStyle(padding: HandySpacing.s8)
                        .accessibilityIdentifier("in-text")
                    if text.count > 400 {
                        Text(L("\(text.count) characters — scroll inside the box to read it all.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                    // One step: the button says what it does ("Make a QR code"), not a bare "Run" (10 Dec, Manan's iPhone).
                    Button(chain.steps.count == 1 ? L(chain.steps[0].block.title) : L("Run")) { go(.text(text)) }.primaryButton().disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                }
                .cardStyle()
                .transition(.opacity)
                }
                if let v = choosing, !busy, chain.steps.first?.block == .videoSpeed {
                    SpeedStart(url: v, rate: ChainText.speedRate(chain.steps.first?.settings["speed"])) { r in speedPicked = r; choosing = nil; if !speedRest.isEmpty { PickLine.shared.start(speedRest.map { p in { go(p) } }, arriving: true); speedRest = [] }; go(.video(v)) }.id(v)
                } else if let v = choosing, !busy {
                    PartPicker(url: v, frames: partFrames, length: partLength, maxSeconds: Double(chain.steps.first?.settings["secs"] ?? "") ?? partLength,
                               start: $partStart, end: $partEnd) {
                        partRange = partStart...partEnd; choosing = nil; go(.video(v))
                    }
                }
                if busy, start == .video, let v = inputVideo {
                    // While it works: which video, how long and big it is, and what it's being made into.
                    RunningOnVideoCard(url: v, goal: chain.name)
                }
                if busy {
                    // 5 Dec: the live fraction is read inside LiveWorkingCard, not here. Observed by BuilderView itself, every
                    // 0.3 s tick of ANY export (an autorun shrinking a video, too) redrew the whole Build page, and on a slow
                    // phone the main thread stayed busy for 30 s+.
                    LiveWorkingCard(tint: heroBlock.tint, icon: heroBlock.icon, fallback: progressValue > 0 ? progressValue : nil,
                                label: progress.isEmpty ? chain.steps.first.map { "\(L($0.block.title))…" } ?? "" : progress,
                                note: runNotes.isEmpty ? "New picks wait until this is done." : runNotes.joined(separator: " ")) {
                        runTask?.cancel(); runTask = nil
                        busy = false; progress = ""; progressValue = 0; RunProgress.shared.end()
                        message = "Stopped. Nothing was changed — pick it again whenever you like."
                    }
                    .transition(.opacity)
                }
                if !busy, result != nil || !batch.isEmpty || boardSource != nil, passportSource == nil { ResultBanner().accessibilityIdentifier("run-result").id("run-result-anchor") }
                if let report { stepLog(report) }
                // The same words already in "Here's how far it got" aren't shown a second time underneath.
                if let message, boardSource == nil, !(report?.lines.contains { if case .stopped(let f) = $0.mark { return ChainRunView.words(f) == message }; return false } ?? false) {
                    Label(L(message), systemImage: "info.circle").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(HandySpacing.s12).frame(maxWidth: .infinity, alignment: .leading)
                        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                        .accessibilityIdentifier("run-message")
                }
                if let watchLine {
                    Label(watchLine, systemImage: "bell.badge.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
                        .padding(HandySpacing.s12).frame(maxWidth: .infinity, alignment: .leading)
                        .background(HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                        .accessibilityIdentifier("run-watch-line")
                }
                if !busy, let src = boardSource {
                    // Same screen as the Planner: sections, ticks, dates, people — into Planner, Reminders, Calendar.
                    BoardReview(photo: src)
                } else if result != nil, let src = passportSource {
                    // Same screen as Studio → Passport: score, guide lines, fixes, checks, Photos and print sheet.
                    PassportStudio(original: src, specID: chain.steps.last?.settings["country"] ?? "us",
                                   retake: { result = nil; passportSource = nil })
                } else if let result, ResultScreens.screen(for: chain) == "ID copy" {
                    // Same finish on every door that makes an ID copy: the words on it, location gone, size, Photos / PDF.
                    IDCopyResult(result: result, original: originalPhoto, words: markedWith, chain: chain,
                                 fileName: { ChainName.file(pattern: chain.fileName, tool: chain.name, ext: $0) })
                } else if let result {
                    if let orig = originalPhoto, case .file(let d, let e) = result, ChainPayload.isPhoto(e) {
                        PhotoResultInsight(original: orig, result: d, stripped: chain.steps.contains { $0.block == .stripLocation },
                                           hideFaces: chain.steps.contains { $0.block == .hideSensitive } ? nil : { hideInResult(d, e) },
                                           limitBytes: chain.steps.last(where: { $0.block == .shrinkImage })?.settings["mb"].flatMap { Double($0) }.map { Int(max(0.01, $0) * 1_000_000) })
                    }
                    // A new result is a new card: finish cards keep their own state (the look picked, the picture shown),
                    // so without this a second photo showed the first one's result (27 Nov, emoji art).
                    output(result).id(result.identity)
                    if case .text = result { NotRight(tool: chain.name) }      // files have it beside Save and Share
                    otherLooks
                }
                Color.clear.frame(height: 0)
                    .sheet(isPresented: Binding(get: { sheetFirst != nil }, set: { if !$0 { sheetFirst = nil } })) {
                        SheetChooser(pickFolder: {
                            let next = sheetFirst; sheetFirst = nil
                            ExpenseSheet.choose(ExpenseSheet.freshName(taken: Set(RunningList.all().map(\.file))))
                            next?(); DispatchQueue.main.asyncAfter(deadline: .now() + 0.7) { pickingSheetFolder = true }
                        }) { file in let next = sheetFirst; sheetFirst = nil; ExpenseSheet.choose(file); next?() }
                    }
                    .fileImporter(isPresented: $pickingSheetFolder, allowedContentTypes: [.folder]) { res in
                        if case .success(let u) = res { ExpenseSheet.remember(folder: u) }
                    }
                if !busy, let k = reviewKey, let held = DataGrab.recalled(k) {
                    ReceiptResult(receipt: held, photo: inputPhoto ?? initial.flatMap(ToolHandoff.image)).id(k)
                }
                if !batch.isEmpty { batchView }
                sendOn
            }.padding(HandySpacing.gutter)
            .environment(\.notRight, NotRightOffer(retry: canTryAgain ? { tryAnotherWay() } : nil, steps: chain.steps.map(\.block.title).joined(separator: ", ")))
            .animation(.easeOut(duration: HandyMotion.base), value: busy)
            // 10 Dec, Manan's iPhone: the finished video sat below a big "Choose another video" card, off screen.
            // When a result arrives, the page brings it into view.
            .onChange(of: !busy && (result != nil || !batch.isEmpty)) { _, ready in
                if ready { withAnimation(.easeOut(duration: 0.35)) { reader.scrollTo("run-result-anchor", anchor: .top) } }
            }
            }
        }
        .background(Ground())
        // Done is pinned on the page itself: the toolbar's Done scrolled off as soon as the result was scrolled to its
        // Share buttons, and never came back (28 Nov, Manan's recording and the UI test's screenshots).
        .pinnedDone { dismiss() }
        .sheet(isPresented: $sending) {
            if let f = chain.finish, let box = outbox { SendSheet(finish: f, subject: chain.name, box: box).ignoresSafeArea() }
        }
        .onChange(of: picks) { _, items in
            guard !items.isEmpty else { return }
            picks = []
            busy = true; result = nil; message = nil; progress = "Getting your photos ready…"; progressValue = 0
            Task {
                var files: [(Data, String)] = []
                for it in items {
                    let ext = it.supportedContentTypes.first?.preferredFilenameExtension ?? "jpg"
                    if let d = await loadWithinTimeout(120, { await it.loadData() }) { files.append((d, ext)) }
                }
                await MainActor.run { takePicked(files) }
            }
        }
        .sheet(isPresented: $signing, onDismiss: {
            // The form picked before signing goes on once the signature is drawn; closed without one, say why.
            guard let next = afterSigning else { return }
            afterSigning = nil
            if DocEngine.savedSignature != nil { next() }
            else { message = "This tool signs for you, so it needs your signature first. Tap Draw my signature, then pick your form again." }
        }) { SignaturePadSheet { _ in hasSignature = true } }
        .sheet(isPresented: $pickingContact) {
            ContactPickerSheet { picked in
                pickingContact = false
                if let picked { text = InputText.joined(text, picked) }
            }.ignoresSafeArea()
        }
        .fileImporter(isPresented: $pickingPDF, allowedContentTypes: start == .audio ? audioImportTypes : [.pdf], allowsMultipleSelection: start == .pdf || start == .audio) { r in
            guard case .success(let picked) = r, !picked.isEmpty else { return }
            // A PDF with a password asks for it here, and the tool gets a copy that opens.
            Task { @MainActor in
                let urls = start == .audio ? picked : await LockedPDF.opened(picked)
                guard let url = urls.first else { return }
                if start == .audio, urls.count > 1 {
                    runMany(count: urls.count, noun: "Recording") { i in Self.read(urls[i]).map { ChainPayload.file($0, ext: urls[i].pathExtension.isEmpty ? "m4a" : urls[i].pathExtension.lowercased()) } }
                } else if start == .audio {
                    if let d = Self.read(url) { go(.file(d, ext: url.pathExtension.isEmpty ? "m4a" : url.pathExtension.lowercased())) }
                    else { message = "That recording couldn't be opened. Try another." }
                } else if start == .pdf {
                    // One PDF runs straight away; several each get the tool's steps (and are joined if the tool says so).
                    if urls.count == 1 {
                        if let d = Self.read(url) { go(.file(d, ext: "pdf")) } else { message = "That PDF couldn't be opened. Try another." }
                    } else {
                        runMany(count: urls.count, noun: "File") { i in Self.read(urls[i]).map { ChainPayload.file($0, ext: "pdf") } }
                    }
                } else if start == .text {
                    // The words in the PDF become the text the tool works on.
                    message = nil; busy = true; progress = L("Reading the PDF…")
                    let words = await offMain { PDFInput.text(from: url) }
                    busy = false; progress = ""
                    if let words, !words.isEmpty { text = InputText.joined(text, words) }
                    else { message = words == nil ? "That PDF couldn't be opened. Try another." : "Tenzy found no words in that PDF." }
                } else {
                    // Each page becomes a picture and gets the tool's steps, like scanned pages.
                    guard let pages = PDFInput.pages(from: url) else { message = "That PDF couldn't be opened. Try another."; return }
                    if pages.count == 1 { if let one = pages.image(0) { go(.image(one)) } }
                    else { runBatch(count: pages.count) { i in await offMain { pages.image(i) } } }
                }
            }
        }
        .pickLine(busy: busy)
        .onDisappear { if speech.running { speech.stop() }; if recorder.running { _ = recorder.stop() } }
        .onChange(of: recorder.interrupted) { _, cut in
            // A call or another app took the microphone: run the tool on what was recorded before it, and say so.
            guard cut else { return }
            if let url = recorder.stop(), let d = try? Data(contentsOf: url), d.count > 4000 {
                go(.file(d, ext: "m4a")); message = MicCheck.cut
            } else { message = "A call or another app took the microphone before anything was said. Try again when it's free." }
        }
        .onAppear {
            if !memeLoaded, let words = chain.steps.first(where: { $0.block == .meme })?.settings {
                memeLoaded = true
                memeTop = words["top"] ?? ""; memeBottom = words["bottom"] ?? ""
            }
            // Fresh launch = clean slate. If the screen re-appears with no input queued and nothing
            // running, clear any previous run's result so a tool never opens showing an old image. (A
            // child picker/sheet doesn't fire onAppear, so a result you're actively viewing is safe.)
            if initial == nil, initialMany.isEmpty, !started, !busy {
                result = nil; batch = []; outbox = nil; report = nil; message = nil; picks = []; memePhotos = []
            }
            // "Send where I am" does it all: finds where you are, fills in the address and map link (never whatever
            // happens to be on the clipboard), and opens the message ready to send.
            if chain.id == "where-i-am", initial == nil, !started, !busy, !Launch.uitest {
                started = true
                text = ""
                message = "Finding where you are…"
                here.find { found in
                    guard let found else {
                        message = "Tenzy couldn't find where you are. Check that Location is allowed for Tenzy in Settings, then tap Where I am."
                        started = false
                        return
                    }
                    message = nil
                    text = found
                    go(.text(found))
                }
            }
            // UI tests can't draw on the signature pad: a made-up signature stands in, so a signing tool's real
            // signed result is what gets checked.
            if Launch.uitest, Launch.sample, signsForYou, DocEngine.savedSignature == nil {
                let sig = UIGraphicsImageRenderer(size: CGSize(width: 420, height: 140)).image { _ in
                    ("Alex Sample" as NSString).draw(at: CGPoint(x: 10, y: 30), withAttributes: [
                        .font: UIFont(name: "SnellRoundhand-Bold", size: 64) ?? .italicSystemFont(ofSize: 60), .foregroundColor: UIColor.black])
                }
                hasSignature = DocEngine.saveSignature(image: sig) != nil
            }
            // UI tests can't drive the photo picker: with -sample an ID-copy tool runs on a made-up photo, so the
            // finished screen itself is checked, not just the run screen.
            if Launch.uitest, Launch.sample, initial == nil, !started, ResultScreens.screen(for: chain) == "Voice finish", chain.steps.first?.block == .voiceChange {
                started = true
                go(.file(SampleAssets.tone(), ext: "wav"))
            }
            let sampleText: [String: String] = [
                "scam-check": "URGENT: Your account will be suspended within 24 hours. Verify at http://paypal.secure-login.top/verify and pay the fee in Apple gift cards.",
                "text-to-qr": "https://www.apple.com/",
                "whatsapp-no-save": "+1 312 555 0142",
                "short-summary": "The city council met on Tuesday to discuss the new bike lanes on Main Street. After two hours of debate, members voted six to three to build the lanes next spring. Shop owners worried about losing parking spaces, so the council agreed to add a new car park behind the library. Work starts in April and should finish by the end of June. Residents can see the plans at the library and send comments until the end of the month. The mayor said the lanes will make the street safer for children walking to school.",
            ]
            if Launch.uitest, Launch.sample, initial == nil, !started, let t = sampleText[chain.id] {
                started = true
                text = t   // the box shows what went in, as it does when a person types it
                go(.text(t))
            }
            if Launch.uitest, Launch.sample, initial == nil, !started, ResultScreens.screen(for: chain) == "Video finish", start == .video {
                started = true
                Task { if let u = await SampleAssets.movie(withSound: true) { if Launch.args.contains("-picked") { await takeVideo(u) } else { await MainActor.run { go(.video(u)) } } } }
            }
            if Launch.uitest, Launch.sample, initial == nil, !started, chain.id == "table-to-sheet" {
                started = true
                go(.image(SampleAssets.table()))
            }
            if Launch.uitest, Launch.sample, initial == nil, !started, chain.id == "photo-sketch" {
                started = true
                go(.image(SampleAssets.photo()))
            }
            if Launch.uitest, Launch.sample, initial == nil, !started, ["ID copy", "Scan PDF"].contains(ResultScreens.screen(for: chain) ?? "") {
                started = true
                let doc = ResultScreens.screen(for: chain) == "Scan PDF"
                Task { @MainActor in
                    try? await Task.sleep(for: .seconds(1))   // let the watermark card load its words first
                    if chain.combine == true { runBatch(count: 2) { _ in doc ? SampleAssets.receipt() : SampleAssets.photo() } }
                    else if let d = doc ? SampleAssets.receipt().jpegData(compressionQuality: 0.9) : SampleAssets.jpegWithLocation(SampleAssets.photo()) { go(.file(d, ext: "jpg")) }
                }
            }
            // Every other ready-made flow gets a real file of the kind it starts with, through the same path a pick
            // takes — so the real-input test runs all of them, not only the handful above.
            if Launch.uitest, Launch.sample, initial == nil, !started {
                started = true
                Task { @MainActor in
                    try? await Task.sleep(for: .seconds(1))
                    await feedSample()
                }
            }
            if initialMany.count > 1, !started {
                started = true
                let items = initialMany
                if hasMeme {
                    memePhotos = items.compactMap(ToolHandoff.image)
                    if memeTop.isEmpty, memeBottom.isEmpty { message = "Added \(memePhotos.count) photos. Now type a top or bottom line above, then tap Make meme." } else { makeMeme() }
                } else {
                    runMany(count: items.count, noun: "Photo", before: { i in if case .file(let d, _) = items[i] { return d.count }; return nil }) { i in items[i] }
                }
                return
            }
            guard let initial, !started else { return }
            started = true
            if case .text(let t) = initial { text = t }
            // Several PDFs or recordings: the steps run on every one, results together. Videos take turns (each is long work
            // with its own preview).
            if !initialRest.isEmpty, initial.kind != .video {
                let all = [initial] + initialRest
                runMany(count: all.count, noun: initial.kind == .audio ? "Recording" : "File") { i in all[i] }
                return
            }
            // "Change video speed" with nothing said about how much: the speeds and the new length first.
            if chain.id == "video-fast", case .video(let u) = initial { speedRest = initialRest; choosing = u; return }
            PickLine.shared.start(initialRest.map { p in { go(p) } }, arriving: true)
            go(initial)
        }
        .onChange(of: videoPick) { _, item in
            guard let item else { return }
            videoPick = nil
            busy = true; result = nil; message = nil; batch = []; outbox = nil; progress = "Getting the video ready…"; progressValue = 0
            runTask = Task {
                // Shows how much of the video has come in (an iCloud video downloads first) instead of a bare wait.
                let movie = await MovieImport.load(item) { f in Task { @MainActor in progressValue = f; progress = f > 0 ? "Getting the video ready — \(Int(f * 100))%" : "Getting the video ready…" } }
                await takeVideo(movie?.url)
            }
        }
        .onChange(of: livePick) { _, item in
            guard let item else { return }
            livePick = nil
            busy = true; result = nil; message = nil; batch = []; outbox = nil; progress = "Getting the Live Photo ready…"; progressValue = 0
            runTask = Task {
                let movie = await loadWithinTimeout(180) { await LivePhotoVideo.movie(from: item) }
                await MainActor.run {
                    if let movie { go(.video(movie)) } else { busy = false; progress = ""; message = "That Live Photo didn't load. If it's a large iCloud item, open it once in Photos to download it, then try again — or choose a video." }
                }
            }
        }
        .fullScreenCover(isPresented: $selfie) {
            SelfieCamera { img in selfie = false; if let img { go(.image(img.normalizedUp())) } }.ignoresSafeArea()
        }
        .fullScreenCover(isPresented: $scanning) {
            // Apple's document camera: finds the page edges, straightens it, and takes several pages in one go.
            DocCameraSheet { pages in
                scanning = false
                if pages.count == 1 { go(.image(pages[0])) } else if pages.count > 1 { runBatch(count: pages.count) { i in pages[i] } }
            }.ignoresSafeArea()
        }
    }

    /// A tool that starts with a recording: make one here, or pick one.
    @ViewBuilder private var audioInputs: some View {
            Button { toggleRecording() } label: {
                HStack(spacing: 6) {
                    Label(L(recorder.running ? "Stop and run" : "Record"), systemImage: recorder.running ? "stop.circle.fill" : "mic")
                    if recorder.running { RecordingClock(since: recorder.startedAt) }
                }.frame(maxWidth: .infinity)
            }
                .primaryButton().accessibilityIdentifier("run-record")
            if recorder.running, recorder.silent { MicSilence() }
            Button { pickingPDF = true } label: { Label(L("Choose a recording"), systemImage: "waveform").frame(maxWidth: .infinity) }
                .secondaryButton().disabled(recorder.running).accessibilityIdentifier("run-audio")
            Text(L(recorder.running ? "Recording… tap Stop when you're done." : "Record now, or pick a voice memo or any sound file. It never leaves this phone.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
    }

    /// A tool that starts with a PDF.
    @ViewBuilder private var pdfInputs: some View {
            Button { pickingPDF = true } label: { Label(L(chain.combine == true ? "Choose PDFs" : "Choose a PDF"), systemImage: "doc.richtext").frame(maxWidth: .infinity) }
                .primaryButton().accessibilityIdentifier("run-pdf-file")
            Text(L(chain.combine == true ? "Pick them in the order you want. They are joined into one PDF." : "Pick one, or several at once. Each one gets the same steps.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
    }

    private func fill(_ title: String, _ icon: String, id: String, _ act: @escaping () -> Void) -> some View {
        Button(action: act) { fillLabel(title, icon) }.buttonStyle(.plain).accessibilityIdentifier(id)
    }

    private func fillLabel(_ title: String, _ icon: String) -> some View {
        VStack(spacing: 4) { Image(systemName: icon).font(.nunito(size: 18, weight: .semibold)); Text(L(title)).font(HandyFont.micro).lineLimit(1).minimumScaleFactor(0.7) }
            .frame(maxWidth: .infinity, minHeight: 52)
            .foregroundStyle(HandyColor.accent)
            .background(HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    /// A screenshot or photo of the message: its words go in the box, and when that's all there is, the tool runs
    /// straight away — no extra tap.
    private func readWords(_ imgs: [UIImage]) {
        guard let img = imgs.first else { return }
        message = "Reading the words from your picture…"
        let wasEmpty = text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        Task.detached(priority: .userInitiated) {
            let words = ChainText.documentText(DocEngine.recognize(img.normalizedUp()))
            await MainActor.run {
                guard !words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                    message = "That picture has no words Tenzy can read. Try a sharper screenshot, or paste the text."
                    return
                }
                message = nil
                text = InputText.joined(text, words)
                if wasEmpty { go(.text(text)) }
            }
        }
    }

    /// Handle what the system paste control handed over: text first (joined in), otherwise an image, whose
    /// words are read out with OCR so a pasted screenshot isn't a dead end. No clipboard prompt is involved.
    private func pasteInto(_ providers: [NSItemProvider]) {
        // A link copied from a browser (Safari, Brave…) lands on the clipboard as a URL, not plain text — so check URL
        // first. Without this the Paste button found nothing and did nothing on a copied link (Manan, iPhone/Brave).
        if let p = providers.first(where: { $0.canLoadObject(ofClass: URL.self) }) {
            _ = p.loadObject(ofClass: URL.self) { obj, _ in
                guard let u = obj as? URL else { return }
                DispatchQueue.main.async { text = InputText.joined(text, u.absoluteString) }
            }
            return
        }
        if let p = providers.first(where: { $0.canLoadObject(ofClass: String.self) }) {
            _ = p.loadObject(ofClass: String.self) { obj, _ in
                guard let s = obj as? String, !s.isEmpty else { return }
                DispatchQueue.main.async { text = InputText.joined(text, s) }
            }
            return
        }
        if let p = providers.first(where: { $0.canLoadObject(ofClass: UIImage.self) }) {
            DispatchQueue.main.async { message = "Reading the words from your image…" }
            _ = p.loadObject(ofClass: UIImage.self) { obj, _ in
                guard let img = obj as? UIImage else {
                    DispatchQueue.main.async { message = "Couldn't read that paste. Copy some text or a screenshot and try again." }
                    return
                }
                let words = ChainText.documentText(DocEngine.recognize(img.normalizedUp()))
                DispatchQueue.main.async {
                    if words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        message = "That image has no readable text. Copy some text, or use a photo tool to work on the picture itself."
                    } else {
                        text = InputText.joined(text, words); message = nil
                    }
                }
            }
            return
        }
        DispatchQueue.main.async { message = "Nothing's copied yet. Copy some text or a screenshot first, then tap Paste." }
    }

    /// A picked file's bytes. Files chosen from the Files app need their access opened first.
    private static func read(_ url: URL) -> Data? {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        return try? Data(contentsOf: url)
    }

    /// Record: starts a recording, and on Stop runs the tool on it.
    private func toggleRecording() {
        if recorder.running {
            if let url = recorder.stop(), let d = try? Data(contentsOf: url), !d.isEmpty { go(.file(d, ext: "m4a")) }
            else { message = "Nothing was recorded. Try again." }
        } else {
            message = nil; result = nil
            recorder.start { p in message = MicCheck.text(p, denied: "Tenzy needs the microphone to record. Allow it in Settings, or choose a recording instead.", meanwhile: "choose a recording instead") }
        }
    }

    /// Location: adds where the phone is (an address and a map link) to the text box.
    private func addLocation() {
        guard !here.looking else { return }
        message = nil
        here.find { found in
            if let found { text = InputText.joined(text, found) }
            else { message = "Tenzy couldn't find where you are. Check that Location is allowed for Tenzy in Settings, or type the place in." }
        }
    }

    /// Speak: starts listening, and on Stop adds what was said to the text box.
    private func toggleSpeech() {
        if speech.running {
            Task { @MainActor in
                await speech.finish()       // the last words come a moment after Stop
                text = InputText.joined(text, speech.committed.joined(separator: " "))
                speech.clear()
            }
        } else {
            message = nil; speech.clear(); speech.start()
        }
    }

    /// One result per photo. A photo that can't be processed never stops the others; it just gets its own note.
    private func runBatch(count: Int, load: @escaping (Int) async -> UIImage?) {
        runMany(count: count, noun: "Photo") { i in await load(i).map { ChainPayload.image($0) } }
    }

    /// The same for anything a tool can start with: photos, pages, or several PDFs.
    private func runMany(count: Int, noun name: String, before: @escaping (Int) -> Int? = { _ in nil }, load: @escaping (Int) async -> ChainPayload?) {
        if needsSignatureFirst({ runMany(count: count, noun: name, before: before, load: load) }) { return }
        busy = true; result = nil; message = nil; batch = []; outbox = nil; noun = name; progressValue = 0
        runInput = nil; runTool = nil; collagePhotos = []   // a joined result offers its own looks, not a single re-run
        mergedPDF = nil; mergePDFs = nil
        let combine = chain.combine == true
        let collage = chain.collage == true
        let gif = chain.gif == true
        let versus = chain.versus == true
        let flipbook = chain.flipbook == true
        let tool = runChain
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("tenzy-batch-\(UUID().uuidString)")
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let fileName = chain.fileName, toolName = chain.name
        // This Task runs on main (it is started from the view), so every step that writes files, encodes or
        // decodes pictures goes through Task.detached (5 Dec: batch runs and autoruns froze Home in PromiseTests).
        runTask = Task {
            var out: [BatchItem] = []
            var kept: [ChainPayload] = []      // only held when everything is going into one PDF
            for i in 0..<count {
                await MainActor.run { progress = "Working… \(i + 1) of \(count)"; progressValue = Double(i) / Double(count) }
                guard let item = await load(i) else {
                    out.append(BatchItem(n: i + 1, note: "Couldn't open this \(name.lowercased()).")); continue
                }
                let (outcome, caution) = await ChainRunner.runTelling(tool, input: item)
                switch outcome {
                case .done(let p):
                    if combine || collage || gif || versus || flipbook { kept.append(p) }
                    var made = await Task.detached(priority: .userInitiated) { BatchItem.make(n: i + 1, payload: p, in: dir, named: fileName, tool: toolName, hint: caution) }.value
                    // "4.8 MB → 1.9 MB": what it was and what it is now.
                    if let was = before(i), let u = made.url, let now = SizeTarget.fileSize(u) { made.summary = "\(SizeTarget.format(was)) → \(SizeTarget.format(now))" }
                    out.append(made)
                case .partial(let p, let f):
                    // Best-effort: deliver how far it got (e.g. the text it read) and say what the last
                    // step needs, instead of throwing it all away with a dead-end error.
                    if combine || collage || gif || versus || flipbook { kept.append(p) }
                    let hint = ChainRunView.bestEffortNote(f)
                    out.append(await Task.detached(priority: .userInitiated) { BatchItem.make(n: i + 1, payload: p, in: dir, named: fileName, tool: toolName, hint: hint) }.value)
                case .failed(let f): out.append(BatchItem(n: i + 1, note: ChainRunView.words(f)))
                }
            }
            // One PDF for everything, when the tool asks for it and the results can be joined.
            if versus, kept.count < 2 {
                await MainActor.run { busy = false; progress = ""; message = "Before and after needs two photos: pick the before and the after together." }
                return
            }
            // Before & after lands as a share-ready swipe-reveal video — the way people actually post a
            // transformation — with the static side-by-side as a fallback if the phone can't encode it.
            if versus {
                let imgs: [UIImage] = kept.compactMap { p in
                    if case .image(let i) = p { return i }
                    if case .file(let d, let e) = p, ChainPayload.isPhoto(e) { return BigPhoto.open(d) }
                    return nil
                }
                if imgs.count >= 2, let before = imgs.first, let after = imgs.last,
                   let data = await ChainMotion.revealVideo(before: before, after: after) {
                    let kept2 = [before, after]
                    await MainActor.run { collagePhotos = kept2; runSerial += 1 }
                    let url = FileManager.default.temporaryDirectory.appendingPathComponent(ChainName.file(pattern: chain.fileName, tool: chain.name, ext: "mp4"))
                    if (try? data.write(to: url)) != nil {
                        let box = await Outbox.made(.video(url), named: chain.fileName, tool: chain.name)
                        await MainActor.run {
                            busy = false; progress = ""; result = .video(url)
                            finished(box)
                        }
                        return
                    }
                }
                let pair = kept
                if let one = await Task.detached(priority: .userInitiated, operation: { ChainCombine.beforeAfter(pair) }).value {
                    let box = await Outbox.made(one, named: chain.fileName, tool: chain.name)
                    await MainActor.run { busy = false; progress = ""; result = one; finished(box) }
                    return
                }
                await MainActor.run { busy = false; progress = ""; message = "Couldn't build the before and after from those two photos." }
                return
            }
            // A flipbook plays the photos as a page-turning riffle video.
            if flipbook {
                let imgs: [UIImage] = kept.compactMap { p in
                    if case .image(let i) = p { return i }
                    if case .file(let d, let e) = p, ChainPayload.isPhoto(e) { return BigPhoto.open(d) }
                    return nil
                }
                // The same engine and real page curl as the Animate tool, shaped to the photos.
                let small = await Task.detached(priority: .userInitiated) { imgs.map { $0.resized(maxDimension: 1440).normalizedUp() } }.value
                await MainActor.run { RunProgress.shared.begin(); progress = "Turning the pages…" }
                var made: URL?
                if imgs.count >= 2 {
                    made = await Animate.render(small, settings: Animate.settings(for: small, style: .flipbook)) { p in
                        Task { @MainActor in RunProgress.shared.set(p) }
                    }
                }
                await MainActor.run { RunProgress.shared.end() }
                if let made {
                    let url = FileManager.default.temporaryDirectory.appendingPathComponent(ChainName.file(pattern: chain.fileName, tool: chain.name, ext: "mp4"))
                    try? FileManager.default.removeItem(at: url)
                    let final = (try? FileManager.default.moveItem(at: made, to: url)) != nil ? url : made
                    let box = await Outbox.made(.video(final), named: chain.fileName, tool: chain.name)
                    await MainActor.run {
                        busy = false; progress = ""; animPhotos = small; result = .video(final)
                        finished(box)
                    }
                    return
                }
                await MainActor.run { busy = false; progress = ""; message = "A flipbook needs at least two photos." }
                return
            }
            let pdfSize: DocEngine.PageSize = { switch chain.steps.first(where: { $0.block == .photoPdf })?.settings["pagesize"] { case "a4": return .a4; case "letter": return .letter; default: return .auto } }()
            let onePage = chain.onePage == true, keptNow = kept
            let joined: ChainPayload? = await Task.detached(priority: .userInitiated) {
                gif ? ChainCombine.oneGif(keptNow) : collage ? ChainCombine.onePicture(keptNow) : combine ? ChainCombine.onePDF(keptNow, onePage: onePage, pageSize: pdfSize) : nil
            }.value
            if let one = joined {
                let skipped = out.filter { $0.note != nil }.count
                let pics = collage || gif ? (await Task.detached(priority: .userInitiated) { ChainCombine.images(keptNow) ?? [] }.value) : []
                let box = await Outbox.made(one, named: chain.fileName, tool: chain.name)
                await MainActor.run {
                    busy = false; progress = ""; result = one; collagePhotos = pics
                    if skipped > 0 { message = "\(skipped) of \(count) couldn't be used and were left out." }
                    finished(box)
                }
                return
            }
            await MainActor.run {
                batch = out; busy = false; progress = ""
                if combine, kept.count > 1 { message = L("They couldn't be put into one PDF, so each is here on its own.") }
                let ok = out.filter { $0.note == nil }
                finished(ok.isEmpty ? nil : Outbox(text: ok.compactMap(\.text).isEmpty ? nil : ok.compactMap(\.text).joined(separator: "\n\n"), files: ok.compactMap(\.url)))
            }
        }
    }

    /// A tool that signs needs your signature (and one that stamps your name needs the name). Ask for them right
    /// here, once, instead of failing after the scan.
    @ViewBuilder private var stampSetup: some View {
        let plans = chain.steps.filter { $0.block == .stamp }.map { StampPlan($0.settings["marks"] ?? StampPlan.standard.text) }
        if plans.contains(where: { $0.has(.signature) }), !hasSignature {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L("This tool signs for you. Draw your signature once; it stays on this phone.")).font(HandyFont.caption)
                Button { signing = true } label: { Label(L("Draw my signature"), systemImage: "signature").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("run-draw-signature")
            }.cardStyle(padding: HandySpacing.s12)
        }
        if plans.contains(where: { $0.has(.name) }), askName {
            TextField(L("Your name as it should appear"), text: $myName)
                .padding(HandySpacing.s12).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 10))
                .onChange(of: myName) { _, v in StampBook.name = v }
        }
    }

    /// The tool's own ending: "Email it to..." or "Message it to...". If this phone can't do that, say so and leave
    /// Save or share above as the way out, never a dead button.
    @ViewBuilder private var sendOn: some View {
        if let f = chain.finish, f.kind == .open, outbox != nil {
            Button { openLink() } label: { Label(f.label, systemImage: "arrow.up.forward.app").frame(maxWidth: .infinity) }
                .primaryButton().accessibilityIdentifier("open-link")
        } else if let f = chain.finish, f.kind != .share, outbox != nil {
            if let w = sizeWarning {
                Label { Text(L(w)).font(HandyFont.caption).fixedSize(horizontal: false, vertical: true) }
                    icon: { Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(HandyColor.amber) }
            }
            if SendSheet.canSend(f.kind) {
                Button { sending = true } label: { Label(f.label, systemImage: f.kind == .mail ? "envelope" : "message").frame(maxWidth: .infinity) }
                    .primaryButton().accessibilityIdentifier("send-on")
            } else {
                Text(L(f.kind == .mail ? "This phone has no Mail account set up, so use Save or share." : "This device can't send messages, so use Save or share."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
        }
    }

    /// "Open it": follows the link the tool made (a WhatsApp chat, a cleaned link). If the result holds no link, say
    /// so; the result is still on screen to copy.
    private func openLink(_ box: Outbox? = nil) {
        let text = (box ?? outbox)?.text ?? ""
        let found = TextTidy.details(text).links.first ?? text.trimmingCharacters(in: .whitespacesAndNewlines)
        let full = found.lowercased().hasPrefix("http") ? found : "https://" + found
        guard !found.isEmpty, !found.contains(" "), let url = URL(string: full) else { message = "There was no link to open. The result is shown below to copy."; return }
        UIApplication.shared.open(url)
    }

    /// A video for the run, picked or just recorded: a keep-a-part tool shows it first to choose the stretch; others run.
    private func takeVideo(_ url: URL?) async {
        if let url, chain.steps.first?.block == .videoTrim {
            let d = await VideoEngine.duration(url)
            let strip = await VideoEngine.filmstrip(url)
            await MainActor.run {
                busy = false; progress = ""
                let w = ChainText.trimWindow(side: chain.steps.first?.settings["side"], secs: chain.steps.first?.settings["secs"], duration: d)
                partLength = d; partStart = w.start; partEnd = w.end; partFrames = strip; choosing = url
            }
            return
        }
        // A speed tool shows the speeds and the new length first.
        if let url, chain.steps.first?.block == .videoSpeed { await MainActor.run { busy = false; progress = ""; result = nil; choosing = url }; return }
        await MainActor.run {
            if let url { go(.video(url)) }
            else { busy = false; progress = ""; message = "That video didn't load. If it's a large iCloud video, open it once in Photos to download it to this phone, then pick it again." }
        }
    }

    /// Called when a run finishes: get the result ready to send and, if the tool ends in an email or a message, open it.
    /// The result's outbox, made off main (see `Outbox.made`); nil when there is no result.
    private static func outbox(_ p: ChainPayload?, named: String?, tool: String) async -> Outbox? {
        guard let p else { return nil }
        return await Outbox.made(p, named: named, tool: tool)
    }

    private func finished(_ box: Outbox?) {
        outbox = box
        // Kept so the result is still there after this screen is closed. Copied off the main thread: a video can be large.
        if let box { let name = chain.name; Task.detached(priority: .utility) { RunHistory.add(box, tool: name) } }
        if let f = chain.finish, f.kind == .open, box != nil { openLink(box) }
        // Over the size limit the tool promised: stop and say so instead of opening the email with a too-big file.
        else if let f = chain.finish, f.kind == .mail || f.kind == .message, box != nil, SendSheet.canSend(f.kind), sizeWarning == nil { sending = true }
    }

    /// When a "shrink to N MB" step couldn't get under N, the honest line shown above Send.
    private var sizeWarning: String? {
        guard let box = outbox, let file = box.files.first,
              let bytes = (try? FileManager.default.attributesOfItem(atPath: file.path)[.size] as? NSNumber)?.intValue else { return nil }
        let limits = chain.steps.filter { [.pdfShrink, .shrinkImage, .videoShrink].contains($0.block) }.compactMap { Double($0.settings["mb"] ?? "") }
        guard let mb = limits.min(), mb > 0, bytes > ChainText.bytes(mb) else { return nil }       // counted as everywhere else: 1 MB is 1,000,000
        let got = bytes < 1_000_000 ? "\((bytes + 999) / 1000) KB" : String(format: "%.2f MB", Double(bytes) / 1_000_000)
        return ChainRunView.overLimitNote(got: got, limit: mb)
    }

    static func overLimitNote(got: String, limit: Double) -> String {
        return LF("The smallest this file goes without becoming unreadable is %1$@ — over your %2$@. Most email accepts up to 20–25 MB, and Gmail and Outlook send bigger files as a link. Check it above, then send it anyway or save it.", got, ChainImage.limitLabel(limit))
    }

    /// The running sheet this tool adds to, when it is one (receipts into this month's expense sheet).
    private var sheetFile: String? {
        guard let st = chain.steps.last, st.block == .addToList, chain.steps.contains(where: { $0.block == .expenseRow }) else { return nil }
        return RunningList.target(pattern: st.settings["list"])
    }

    /// What the photo grid should show first for this tool: receipts for a receipt flow, faces for a passport photo…
    private var photoKind: PhotoFinder.Kind {
        let b = Set(chain.steps.map(\.block))
        if !b.isDisjoint(with: [.pullReceipt, .expenseRow]) { return .receipt }
        if b.contains(.passportPhoto) { return .face }
        if b.contains(.readCode) { return .code }
        if !b.isDisjoint(with: [.emojiFaces, .hideSensitive]) { return .people }
        if b.contains(.makeTable) { return .table }
        if b.contains(.businessCard) { return .card }
        if b.contains(.calendarEvent) { return .event }     // "Copy a table": photos with rows and columns, not any page of print
        if b.contains(.photoPdf) { return .document }
        if chain.name.lowercased().contains("screenshot") { return .screenshot }   // "Email today's screenshots…": today's first
        if BuilderView.pictureOnly(chain) { return .photo }   // photos you took, screenshots left out
        return .any
    }

    /// Photos picked for this tool (each its own original file), run the same way whichever picker they came from.
    private func takePicked(_ files: [(Data, String)]) {
        busy = false; progress = ""
        guard !files.isEmpty else {
            message = "Those photos didn't load. If they're large iCloud photos, open them once in Photos, then pick again."; return
        }
        // A meme keeps its photos so the caption can be typed before or after picking, then applied
        // (and re-applied) with the Make meme button — picking no longer runs it with empty words.
        if hasMeme {
            let imgs = files.compactMap { BigPhoto.open($0.0) }
            memePhotos = imgs
            if imgs.isEmpty { message = "Those photos didn't load. If they're large iCloud photos, open them once in Photos, then pick again." }
            else if memeTop.isEmpty, memeBottom.isEmpty { message = "Added \(imgs.count) photo\(imgs.count == 1 ? "" : "s"). Now type a top or bottom line above, then tap Make meme." }
            else { makeMeme() }
            return
        }
        result = nil; message = nil
        if files.count == 1, chain.gif != true, chain.versus != true, chain.flipbook != true, case let (data, ext)? = files.first {
            // Keep the photo as its own file, so its hidden details travel with it and can be reported on.
            if let img = BigPhoto.open(data) { go(ChainPayload.isPhoto(ext) ? .file(data, ext: ext) : .image(img)) }
            else { message = "That photo didn't load. If it's a large iCloud photo, open it once in Photos to download it, then pick it again." }
        } else {
            let sizes = BeforeSizes()
            runMany(count: files.count, noun: "Photo", before: { sizes.get($0) }) { i in
                let (d, ext) = files[i]
                guard let img = BigPhoto.open(d) else { return nil }
                sizes.set(i, d.count)
                return ChainPayload.isPhoto(ext) ? .file(d, ext: ext) : .image(img)
            }
        }
    }

    @ViewBuilder private var batchView: some View {
        if let f = sheetFile {
            ExpenseSheetCard(file: f, added: batch.filter { $0.note == nil }.count,
                             skipped: batch.compactMap { b in b.note.map { "\(noun) \(b.n): \($0)" } })
        } else { plainBatchView }
    }

    @ViewBuilder private var plainBatchView: some View {
        let ok = batch.filter { $0.note == nil }
        let urls = ok.compactMap(\.url)
        let texts = ok.compactMap { b in b.text.map { "\(noun) \(b.n)\n\($0)" } }
        Text(L("\(ok.count) of \(batch.count) done")).font(HandyFont.cardTitle)
        // Posters read into events: show every event in full, each with its own Add, and Add all.
        let events = urls.filter { $0.pathExtension.lowercased() == "ics" }.compactMap { (try? String(contentsOf: $0, encoding: .utf8)).map(ICSParse.parse) }
        if !events.isEmpty, events.count == urls.count { EventsBatchResult(events: events) }
        // Thumbnails of every result, so a batch is checked at a glance before saving or sharing.
        else { OutputPreviewStrip(urls: urls) }
        ForEach(batch.filter { !(!events.isEmpty && $0.url?.pathExtension.lowercased() == "ics") }) { b in
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Image(systemName: b.note == nil ? "checkmark.circle.fill" : "exclamationmark.circle").foregroundStyle(b.note == nil ? Color.green : HandyColor.textSecondary)
                    Text("\(noun) \(b.n)").font(HandyFont.bodyStrong)
                    Spacer()
                    // For a text result, the character count isn't the answer — show it below instead.
                    Text(b.note ?? (b.text == nil ? b.summary : "")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.trailing)
                }
                // The actual text each item produced (what "What is this?" found, the words read, …), so a
                // batch shows its answers in-app instead of a row of "49 characters".
                if let t = b.text, !t.trimmingCharacters(in: .whitespaces).isEmpty {
                    Text(t).font(HandyFont.caption).foregroundStyle(HandyColor.textPrimary)
                        .textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
                }
                // Best-effort: this one still delivered (it's in the count and the copy/share), but a later
                // step couldn't finish — say what it would take, without marking the row as failed.
                if let h = b.hint { Text(h).font(HandyFont.micro).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true) }
            }.cardStyle(padding: HandySpacing.s12)
        }
        let mergeable = PDFMerge.canMerge(urls)
        // Photos turned into PDFs usually belong in one file; PDFs that came in separately stay separate. Either way
        // the person decides, right above Share.
        let merging = mergeable && (mergePDFs ?? !chain.steps.contains { $0.takes == .pdf })
        if mergeable {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                SectionLabel(text: "How to save them", icon: "doc.on.doc")
                Segments("", selection: Binding(get: { merging }, set: { mergePDFs = $0 })) {
                    Text(L("One PDF")).tag(true)
                    Text(L("\(urls.count) separate PDFs")).tag(false)
                }.accessibilityIdentifier("batch-merge")
                if merging, let m = mergedPDF {
                    Label(L("\(PDFMerge.pageCount(m)) pages in one PDF · \(SizeTarget.fileSize(m).map(SizeTarget.format) ?? "")"), systemImage: "doc.richtext")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    ResultPreview(kind: .pdfData((try? Data(contentsOf: m)) ?? Data()), maxHeight: 220)
                } else if merging {
                    HStack(spacing: 8) { ProgressView(); Text(L("Joining the pages…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                }
            }
            .cardStyle(padding: HandySpacing.s12)
            .task(id: urls.map(\.path).joined()) {
                let name = ChainName.file(pattern: chain.fileName, tool: chain.name, ext: "pdf").replacingOccurrences(of: ".pdf", with: "")
                let list = urls
                mergedPDF = await Task.detached { PDFMerge.merge(list, name: name) }.value
            }
        }
        if merging, let m = mergedPDF {
            KeepShare(m, lead: chain.keepLead, tool: chain.name, record: false).accessibilityIdentifier("batch-share-merged")
        } else if !urls.isEmpty {
            KeepShare(urls.map(KeepItem.file), lead: chain.keepLead, tool: chain.name, record: false)
        }
        if !texts.isEmpty {
            CopyButton(text: texts.joined(separator: "\n\n"), title: "Copy all text")
        }
    }

    /// Other looks for the result, one tap each (QR style, GIF speed, summary length, backdrop, before/after…).
    @ViewBuilder private var otherLooks: some View {
        if !busy, batch.isEmpty, let ri = runInput, let rt = runTool {
            let said: String? = { if case .text(let t)? = lastStepInput { return t }; return nil }()
            ResultLooksRow(chain: rt, input: ri, text: said) { p, next in
                self.result = p; self.runTool = next
            }.id(runSerial)
        }
        if !busy, chain.versus == true, collagePhotos.count >= 2, case .video? = result {
            RevealLooksRow(before: collagePhotos[0], after: collagePhotos[collagePhotos.count - 1], name: chain.name) { u in
                self.result = .video(u)
            }.id(runSerial)
        }
    }

    @ViewBuilder private func output(_ r: ChainPayload) -> some View {
        switch r {
        case .text(let t):
            if [.pullReceipt, .expenseRow].contains(chain.steps.last?.block), let r = DataGrab.recalled(t) {
                ReceiptResult(receipt: r, photo: initial.flatMap(ToolHandoff.image))
            } else if chain.steps.last?.block == .actionItems {
                RemindersResult(planText: t)
            } else if let b = chain.steps.last?.block, [.summarize, .translate, .rewrite, .cleanText, .speechText, .readText].contains(b) {
                // Same finish for every text result: read it, how much shorter / the original, Copy, Share, hear it, Maps.
                TextFinishCard(text: t, source: { if case .text(let s)? = lastStepInput { return s }; return nil }(), block: b)
            } else if chain.steps.last?.block == .cleanLinks {
                LinkFinishCard(cleaned: t, original: { if case .text(let s)? = lastStepInput { return s }; return nil }())
            } else if chain.steps.last?.block == .priceCompare {
                DealFinishCard(text: t, photo: inputPhoto)
            } else if chain.steps.last?.block == .chatLink, t.hasPrefix("http") {
                ChatLinkFinishCard(link: t.trimmingCharacters(in: .whitespacesAndNewlines))
            } else if chain.steps.last?.block == .scamCheck, let checked = scamChecked {
                // Same verdict as Message Shield: score, each sign explained, links, what to do, report / block / warn.
                ScamVerdictCard(text: checked, report: ScamAnalyzer.analyze(checked)).id(checked)
            } else if chain.steps.last?.block == .identify {
                IdentifyResult(text: t, photo: inputPhoto)
            } else if chain.steps.last?.block == .pullDetails {
                PullDetailsResult(text: t)
            } else {
            // A planned task list carries tappable Maps links as markdown; render those so the links work.
            // Everything else stays plain monospaced so no stray character gets misread as formatting.
            // Capped in a scroll box so a long result scrolls inside it — Copy and the next options stay
            // in reach instead of being pushed a whole screen down.
            ScrollView {
                if (t.contains("maps.apple.com") || t.contains("google.com/maps") || t.contains("mailto:") || t.contains("tel:")),
                   let md = try? AttributedString(markdown: t, options: .init(interpretedSyntax: .inlineOnlyPreservingWhitespace)) {
                    Text(md).font(.body).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
                } else {
                    Text(t).font(.system(.body, design: .monospaced)).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .frame(maxHeight: 300)
            .scrollBounceBehavior(.basedOnSize)
            .cardStyle(padding: HandySpacing.s12)
            CopyButton(text: t)
            }
        case .image(let i) where [.emojiFaces, .meme, .artFilter, .emojiMosaic].contains(chain.steps.last?.block):
            // Same finish for every fun photo: other looks on the same photo, Copy into a chat, Photos, Share, the full tool.
            FunFinishCard(block: chain.steps.last!.block, original: inputPhoto, result: i,
                          look: chain.steps.last?.settings["style"] ?? chain.steps.last?.settings["emoji"]
                            ?? ([.emojiMosaic, .meme].contains(chain.steps.last!.block) ? "classic" : ""),
                          // 4 Dec (Manan's recording): a meme's other looks failed — the words typed on this page weren't
                          // passed on, so every look was asked for with no caption at all.
                          settings: (chain.steps.last?.settings ?? [:]).merging(chain.steps.last?.block == .meme ? ["top": memeTop, "bottom": memeBottom] : [:]) { _, typed in typed })
        case .image(let i) where chain.steps.last?.block == .videoStill:
            // The sharpest frame, any other moment one slide away, then Photos / Copy / Share.
            StillFinishCard(video: inputVideo, image: i)
        case .image(let i) where chain.collage == true || chain.versus == true:
            // A collage or a before/after: the picture, Copy into a chat, Photos, Share.
            FunFinishCard(block: .stripLocation, original: nil, result: i, look: chain.collage == true ? "grid" : "",
                          sources: chain.collage == true ? collagePhotos : [])
        case .image(let i) where [.makeQr, .wifiQr, .contactQr].contains(chain.steps.last?.block):
            // Same finish as QR & Wi‑Fi: tested by reading it back, what it does when scanned, Photos / Share / print card.
            CodeFinishCard(image: i)
        case .image(let i) where chain.steps.last?.block == .cutout:
            // A cut-out is finished here: subject picker, backdrop, shadow, shape, and Photos / chat / sticker / profile.
            CutoutResult(original: inputPhoto, firstCut: i)
        case .image(let i):
            Image(uiImage: i).resizable().scaledToFit().frame(maxHeight: 320).opensFullSize(i, tool: chain.name)
                .modifier(QRPeekIfCode(enabled: isQRResult, image: i))
            if isQRResult {
                Text(L("Press and hold the code to see what's inside it, without opening it."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
            if let d = ImageBytes.jpeg(i) { KeepShare([.data(d, name: chain.name, ext: "jpg")], lead: chain.keepLead, tool: chain.name, record: false) }
        case .file(let d, let ext):
            let lext = ext.lowercased()
            if lext == "csv", let f = sheetFile {
                ExpenseSheetCard(file: f, added: 1)
            } else if lext == "csv", chain.steps.last?.block == .makeTable {
                TableFinishCard(csv: d, name: chain.fileName ?? "Table")
            } else if lext == "gif", chain.steps.last?.block == .videoLoop, let v = inputVideo {
                // Boomerang: every other style one tap away on the same moment.
                BoomerangFinishCard(source: v, data: d, style: Boomerang.style(chain.steps.last?.settings["style"]).id, tool: chain.name)
            } else if lext == "gif", chain.gif == true, collagePhotos.count > 1 {
                // Photos played as a GIF: slow, fast, back and forth or fading, one tap away on the same photos.
                PhotosGIFFinishCard(photos: collagePhotos, data: d, tool: chain.name)
            } else if lext == "gif" {
                GIFFinishCard(data: d, shareURL: tempURL(d, ext), tool: chain.name, record: false)
            } else if chain.steps.last?.block == .sticker, let img = BigPhoto.open(d) {
                FunFinishCard(block: .sticker, original: inputPhoto, result: img, look: "")
            } else if chain.steps.last?.block == .readAloud, ChainPayload.isAudio(ext), let u = tempURL(d, ext) {
                // Ready to listen: player with speed, how long, and the words it reads.
                ListenFinishCard(url: u, text: { if case .text(let t)? = lastStepInput { return t }; return nil }())
            } else if chain.steps.last?.block == .voiceChange, ChainPayload.isAudio(ext) {
                // Same finish as the voice picker: hear it, compare with your original, switch voice right here.
                VoiceFinishCard(original: { if case .file(let o, let e)? = lastStepInput { return (o, e) }; return nil }(),
                                voice: chain.steps.last?.settings["voice"] ?? "chipmunk", result: d, video: inputVideo)
            } else if lext == "ics", let icsText = String(data: d, encoding: .utf8) {
                CalendarEventResult(ics: icsText, shareURL: tempURL(d, ext))
            } else if lext == "vcf" {
                ContactResult(vcf: d, shareURL: tempURL(d, ext))
            } else {
            // Always show the result before Save or share — a photo, or a PDF's first page — so the person
            // can check it (faces covered, the right pages) and never shares something they haven't seen.
            if lext == "gif" {
                AnimatedGIFView(data: d).frame(maxWidth: .infinity).frame(maxHeight: 360).cardStyle(padding: HandySpacing.s8)
            } else if ChainPayload.isPhoto(ext), originalPhoto == nil, let img = BigPhoto.open(d) {
                // (With the original known, the insight above shows it — with press-and-hold to compare.)
                Image(uiImage: img).resizable().scaledToFit().frame(maxWidth: .infinity).frame(maxHeight: 360)
                    .opensFullSize(img, tool: chain.name)
                    .cardStyle(padding: HandySpacing.s8)
            } else if ext.lowercased() == "pdf", Guarded.pdf(data: d)?.page(at: 0) != nil {
                if chain.steps.contains(where: { $0.block == .photoPdf }) {
                    ScanInsight(pdf: d, original: inputPhoto)
                }
                // The real PDF, scrollable page by page — so it reads as a PDF document, not a photo.
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    // Same checks as the PDF tools, read from the file: pages, size against the original and any limit,
                    // searchable words, locked when it should be.
                    PDFFactsRows(data: d,
                                 source: { if case .file(let o, let e)? = lastStepInput, e.lowercased() == "pdf", o != d { return o }; return nil }(),
                                 limitBytes: chain.steps.last(where: { $0.block == .pdfShrink })?.settings["mb"].flatMap { Double($0) }.map(ChainText.bytes),
                                 expectLocked: chain.steps.contains { $0.block == .pdfLock })
                    PDFPreview(data: d).frame(height: 420).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    if chain.finish?.kind == .mail {
                        Text(L("It's attached as a PDF. Mail shows a one-page PDF as a picture in the message — the person you send it to gets the PDF file."))
                            .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }
                }
                .cardStyle(padding: HandySpacing.s8)
            } else if ["csv", "vcf", "ics", "txt", "json", "md", "rtf", "html", "xml"].contains(ext.lowercased()),
                      let s = String(data: d, encoding: .utf8), !s.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                // A CSV / contact / calendar / text file is its text — show it so an expense sheet, a vCard
                // or an .ics is read in the app before saving, not handed over as an opaque "77 bytes".
                ScrollView { Text(s).font(.system(.caption, design: .monospaced)).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading) }
                    .frame(maxHeight: 260).cardStyle(padding: HandySpacing.s12)
            } else if ChainPayload.isAudio(ext), let au = tempURL(d, ext) {
                AudioResultPreview(url: au)   // hear an audio result before saving
            }
            if let u = tempURL(d, ext) {
                Text("\(SizeTarget.format(d.count)) · \(ext.uppercased())").font(HandyFont.caption)
                KeepShare(u, lead: chain.keepLead, tool: chain.name, record: false)
                if ChainPayload.isPhoto(ext), let img = BigPhoto.open(d) { PhotoLandingRow(data: d, image: img) }
            }
            }
        case .video(let u):
            // Same finish as the Video tool: watch it, what changed against your original, each promise checked on the file.
            if chain.flipbook == true, !animPhotos.isEmpty {
                AnimateFinishCard(photos: animPhotos, style: .flipbook, url: u).id(u)
            } else if chain.steps.last?.block == .postTo {
                // Post it's own card: made ready for the platform, then one tap into the app.
                PostReadyCard(source: u, platform: SocialPost.platform(chain.steps.last?.settings["platform"] ?? "") ?? SocialPost.platforms[0]).id(u)
            } else if chain.steps.last?.block == .videoSpeed {
                // Speed: sound kept at natural pitch, and every other speed one tap away on the same clip.
                SpeedFinishCard(source: inputVideo, url: u, rate: ChainText.speedRate((runTool ?? chain).steps.last?.settings["speed"])).id(u)
            } else {
                VideoFinishCard(url: u, source: inputVideo, promise: VideoPromise(chain), lead: chain.keepLead, tool: chain.name, record: false).id(u)   // a new result never shows the old player
            }
        }
    }

    /// "Hide them too": cover the faces and personal text that are still in the picture, keeping everything else.
    private func hideInResult(_ d: Data, _ e: String) {
        busy = true; progress = "Hiding faces and personal text…"
        Task {
            let covered = ChainRunner.Hidden()
            let r = await ChainRunner.$hidden.withValue(covered) { await ChainRunner.apply(ChainStep(block: .hideSensitive), to: .file(d, ext: e)) }
            let made: ChainPayload? = { if case .success(let p) = r { return p }; return nil }()
            let box = await Self.outbox(made, named: chain.fileName, tool: chain.name)
            await MainActor.run {
                busy = false; progress = ""
                if case .success(let p) = r { result = p; if covered.nothing { message = L("No faces or personal text were found, so nothing was covered. Check it before you share it.") }; finished(box) }
                else { message = "Couldn't cover them on this photo. Try the Hide faces tool for more control." }
            }
        }
    }

    /// The result as a file to hand on. Called from the result's body, so it writes only when the result changed —
    /// it used to rewrite the whole file (a video could be hundreds of MB) on every redraw, including the redraws
    /// that opening and closing the Share sheet cause.
    private func tempURL(_ d: Data, _ ext: String) -> URL? {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent(ChainName.file(pattern: chain.fileName, tool: chain.name, ext: ext))
        let mark = ResultFileMark(d)
        if TempResultFiles.marks[u.path] == mark, FileManager.default.fileExists(atPath: u.path) { return u }
        guard (try? d.write(to: u)) != nil else { return nil }
        TempResultFiles.marks[u.path] = mark
        return u
    }

    /// UI tests only: a sample of the kind this flow starts with, handed over the way a real pick is.
    @MainActor private func feedSample() async {
        let reads: Set<Block> = [.readText, .pullReceipt, .summarize, .actionItems, .cleanText, .pullDetails, .makeTable, .expenseRow, .returnBy, .businessCard, .calendarEvent, .photoPdf, .priceCompare, .identify]
        let first = chain.steps.first?.block
        switch start {
        case .text:
            // A contact tool gets an email signature to read; everything else a note with a date, a place, a number and a link.
            let t = chain.steps.contains { $0.block == .businessCard }
                ? "Maya Patel\nProduct Designer · Northwind Studio\n+1 312 555 0199 | maya@northwind.example\nnorthwind.example"
                : "Lunch with Priya on Friday 12 June at 1:30 pm at Cafe Rio, 220 Main Street, Naperville. Call her on +1 312 555 0142 if late. The menu is at https://www.example.com/menu. Bring the signed lease and two printed copies of the budget."
            text = t
            go(.text(t))
        case .video:
            if let u = await SampleAssets.movie(withSound: true) { go(.video(u)) } else { message = "Sample video couldn't be made." }
        case .audio:
            go(.file(SampleAssets.tone(seconds: 3), ext: "wav"))
        case .pdf:
            if chain.combine == true { let one = SampleAssets.pdf(); runMany(count: 2, noun: "PDF") { _ in .file(one, ext: "pdf") } }
            else { go(.file(SampleAssets.pdf(), ext: "pdf")) }
        default:
            // A test can hand the tool one of its own photos ("-samplefile <path>"): the receipt tests use their receipts.
            if let u = FileLanding.testURLs("-samplefile")?.first, let d = try? Data(contentsOf: u) {
                go(.file(d, ext: u.pathExtension.isEmpty ? "jpg" : u.pathExtension.lowercased())); return
            }
            let doc = first.map { reads.contains($0) } ?? false
            // The paper that fits the job: a card for a contact tool, a poster for an event, a shelf for a deal…
            let job = chain.steps.first { [.businessCard, .calendarEvent, .priceCompare, .actionItems, .wifiQr, .returnBy].contains($0.block) }?.block
            // A form to sign for the signing tools, so their finished screen shows the signature on the form's line.
            let signs = chain.steps.contains { $0.block == .stamp }
            let pic = { (i: Int) -> UIImage in signs ? SampleAssets.document() : doc ? SampleAssets.paper(for: job) : SampleAssets.photo(CGSize(width: 1200 + i * 40, height: 1600)) }
            if hasMeme { memePhotos = [pic(0)]; memeTop = memeTop.isEmpty ? "WHEN THE TEST" : memeTop; memeBottom = memeBottom.isEmpty ? "PASSES" : memeBottom; makeMeme() }
            else if chain.versus == true { runBatch(count: 2) { i in pic(i) } }
            else if chain.gif == true || chain.collage == true || chain.flipbook == true || chain.combine == true { runBatch(count: 3) { i in pic(i) } }
            else if let d = doc || signs ? pic(0).jpegData(compressionQuality: 0.9) : SampleAssets.jpegWithLocation(pic(0)) { go(.file(d, ext: "jpg")) }
        }
    }

    /// Does any step of this tool place the person's signature?
    private var signsForYou: Bool {
        chain.steps.contains { $0.block == .stamp && StampPlan($0.settings["marks"] ?? StampPlan.standard.text).has(.signature) }
    }

    /// A tool that signs asks for the signature before it takes the form, never after the run fails (Gold Book B2).
    /// True when the pad was opened instead; `then` runs once the signature is drawn.
    private func needsSignatureFirst(_ then: @escaping () -> Void) -> Bool {
        guard signsForYou, DocEngine.savedSignature == nil else { return false }
        afterSigning = then; signing = true
        return true
    }

    /// `from`: go on where the last run of this tool stopped, keeping what its finished steps made.
    private func go(_ input: ChainPayload, from: ChainRunner.Checkpoint? = nil) {
        if needsSignatureFirst({ go(input, from: from) }) { return }
        // The first receipt into a sheet: pick one or make Expenses.xlsx, then the run goes on by itself.
        if sheetFile != nil, chain.steps.last?.settings["list"].map({ $0 == RunningList.defaultName }) ?? true, !ExpenseSheet.chosen,
           !Launch.uitest || Launch.args.contains("-askSheet") {
            sheetFirst = { go(input, from: from) }; return
        }
        markedWith = watermarkWords
        runTask?.cancel()   // one job at a time: a new one replaces the old, so what's shown is always what was picked
        busy = true; result = nil; message = nil; report = nil; batch = []; outbox = nil; progressValue = 0; watchLine = nil; reviewKey = nil
        // The photo as it came in, for the before/after on the finish. A picture handed over in memory (shared, pasted)
        // is kept as a JPEG of the same pixels.
        // Decoding and re-encoding the photo happens off the main thread at the start of the run (5 Dec: three decodes and
        // a JPEG encode here froze the screen the moment Run was tapped, stack in go → ToolHandoff.image).
        originalPhoto = nil; inputPhoto = nil; passportSource = nil; boardSource = nil
        let wantsPassport = chain.steps.last?.block == .passportPhoto
        let wantsBoard = chain.steps.map(\.block) == [.readText, .actionItems] && chain.finish == nil
        if case .video(let u) = input { inputVideo = u } else { inputVideo = nil }
        // A spoken recording is transcribed on the phone — that takes roughly as long as the clip, so
        // say what's happening rather than showing a bare spinner on a long meeting recording.
        if case let .file(_, ext) = input, ["m4a", "mp3", "wav", "aiff", "aifc", "caf", "aac", "m4b", "flac", "ogg"].contains(ext.lowercased()) {
            progress = "Transcribing on your phone… about as long as the recording. It never leaves your phone."
        } else { progress = "" }
        let tool = runChain
        runInput = input; runTool = tool; runSerial += 1; runNotes = []
        let multiStep = tool.steps.count > 1
        let name = chain.name, mine = runSerial
        runTask = Task {
            let (pic, original) = await Task.detached(priority: .userInitiated) { () -> (UIImage?, Data?) in
                let pic = ToolHandoff.image(input)
                if case .file(let d, let e) = input, ChainPayload.isPhoto(e) { return (pic, d) }
                if case .image(let img) = input { return (pic, img.jpegData(compressionQuality: 0.95)) }
                return (pic, nil)
            }.value
            if Task.isCancelled { return }
            originalPhoto = original; inputPhoto = pic
            passportSource = wantsPassport ? pic : nil
            boardSource = wantsBoard ? pic : nil
            // Room, an empty or locked file, the battery: said before the work, not after it failed.
            let (thing, unusable) = await Task.detached(priority: .userInitiated) { await RunCheck.measure(input) }.value
            let ready = RunCheck.check(tool, thing, phone: RunCheck.phone(), rate: from == nil ? RunCheck.rate(tool) : nil)
            if Task.isCancelled { return }
            if let no = unusable ?? ready.stop { busy = false; boardSource = nil; passportSource = nil; message = no; return }
            runNotes = ready.notes
            let began = Date()
            // Completion keeps the job alive if the user switches away and notifies them when it's done.
            let rep = await Completion.run(name, ok: { $0.completed || $0.result != nil }, body: { ChainRunView.notificationLine($0) }, open: "results", gpu: JobKeeper.needsGPU(tool)) {
                await ChainRunner.runReport(tool, input: input, from: from)
            }
            if Task.isCancelled {
                // Stopped: leave the screen as Stop left it, and offer to go on when some steps were already done.
                if mine == runSerial, !busy, rep.checkpoint != nil { report = rep; message = nil }
                return
            }
            if rep.completed, from == nil { RunCheck.learn(tool, thing, took: Date().timeIntervalSince(began)) }
            let box = await Self.outbox(rep.result, named: chain.fileName, tool: chain.name)
            await MainActor.run {
                busy = false
                // Show the step-by-step story for a multi-step flow, so the person sees exactly what ran,
                // what was skipped and why, and what (if anything) couldn't finish.
                report = multiStep ? rep : nil
                lastStepInput = rep.finalInput
                if case .review(let k)? = rep.stopper {
                    // Not a stop: the receipt to fix and add, in place. No step log, no raw text read from the photo.
                    reviewKey = k; report = nil; result = nil; message = nil   // nothing is sent or kept until it's added
                    return
                }
                if case .text(let t)? = rep.finalInput { scamChecked = t } else { scamChecked = nil }
                if let p = rep.result {
                    result = p
                    message = rep.stopper.map(ChainRunView.bestEffortNote) ?? rep.caution   // best-effort note if a step couldn't finish; or that nothing had to be hidden
                    if case .text(let t) = p { watchLine = ToolWatch.check(chain, text: t, notify: false) }
                    finished(box)
                } else if let f = rep.stopper {
                    message = ChainRunView.words(f)
                }
            }
        }
    }

    /// "This isn't right": the same thing given in another form. Words someone typed have only the one.
    private var canTryAgain: Bool {
        guard !busy, batch.isEmpty, let i = runInput else { return false }
        if case .text = i { return false }
        return true
    }
    private func tryAnotherWay() {
        guard let input = runInput else { return }
        let before = result, tool = runChain
        busy = true; progress = "Trying it another way…"; progressValue = 0
        Task {
            guard let other = await Task.detached(priority: .userInitiated, operation: { await ChainRunner.anotherWay(input, for: tool) }).value else {
                busy = false; result = before
                message = "There's no other way to give this one to the tool. A clearer or closer copy usually helps most."
                return
            }
            go(other)
        }
    }

    /// The end-to-end confirmation: every step with a tick (ran), a dash (nothing to find, skipped) or a
    /// warning (couldn't finish, with what it needs). So the person always knows exactly what went through.
    @ViewBuilder private func stepLog(_ r: ChainRunner.RunReport) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L(r.completed ? "Here's what it did" : "Here's how far it got"), systemImage: "checklist")
                .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
            ForEach(r.lines) { line in
                HStack(alignment: .top, spacing: HandySpacing.s8) {
                    switch line.mark {
                    case .ran: Image(systemName: "checkmark.circle.fill").foregroundStyle(HandyColor.success)
                    case .skipped, .notNeeded, .ranEmpty, .ranUnready: Image(systemName: "minus.circle.fill").foregroundStyle(HandyColor.textSecondary)
                    case .stopped: Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(HandyColor.amber)
                    }
                    VStack(alignment: .leading, spacing: 1) {
                        // "Keep only the sound — keeps only the sound" said the same thing twice: show the line once.
                        Text(L(line.block.title) != line.block.title ? L(line.block.title) : line.block.does.lowercased().split(separator: " ").dropFirst() == line.block.title.lowercased().split(separator: " ").dropFirst() ? line.block.title : "\(line.block.title) — \(line.block.does)")
                            .font(HandyFont.caption).foregroundStyle(HandyColor.textPrimary)
                        switch line.mark {
                        case .ran: EmptyView()
                        case .ranUnready: Text(L("Not ready to hand in yet.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                        case .ranEmpty: Text(L("No faces or personal text found.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                        case .skipped: Text(L("Found nothing here, so it was skipped — the next steps still ran.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                        case .notNeeded(let r): Text("\(L("Not needed this time:")) \(r.label).").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                        case .stopped(let f): Text(ChainRunView.words(f)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                        }
                    }
                    Spacer(minLength: 0)
                }
            }
            if let at = r.checkpoint, !busy, let input = runInput, runTool?.steps == runChain.steps {
                Button { go(input, from: at) } label: { Label(L("Continue from here"), systemImage: "play.fill").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("run-continue")
                Text(L("The finished steps are kept, so only the rest is done.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
        }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
        .accessibilityIdentifier("run-steplog")
    }

    /// What a finished-job notification says: what came out (kind, size, pages, the first words), or why it stopped.
    static func notificationLine(_ rep: ChainRunner.RunReport) -> String {
        guard let p = rep.result else {
            return rep.stopper.map { words($0) + " " + L("Tap to try again.") } ?? L("Tap to see what happened.")
        }
        let tap = L("Tap to see it.")
        switch p {
        case .text(let t):
            let one = t.split(whereSeparator: \.isNewline).first.map(String.init) ?? t
            return "“\(String(one.prefix(90)))\(one.count > 90 ? "…" : "")” — " + tap
        case .image: return L("Your picture is ready.") + " " + tap
        case .video(let u): return L("Your video is ready") + (SizeTarget.fileSize(u).map { " — " + SizeTarget.format($0) } ?? "") + ". " + tap
        case .file(let d, let ext):
            let e = ext.lowercased()
            if e == "pdf", let n = Guarded.pdf(data: d)?.pageCount { return "\(L("Your PDF is ready")) — \(n) \(L(n == 1 ? "page" : "pages")), \(SizeTarget.format(d.count)). " + tap }
            if ChainPayload.isPhoto(e) { return "\(L("Your picture is ready")) — \(SizeTarget.format(d.count)). " + tap }
            if ChainPayload.isAudio(e) { return "\(L("Your recording is ready")) — \(SizeTarget.format(d.count)). " + tap }
            return "\(L("Your file is ready")) — \(e.uppercased()), \(SizeTarget.format(d.count)). " + tap
        }
    }

    static func words(_ f: ChainRunner.Failure) -> String {
        switch f {
        case .invalid(let s): return L(s)
        case .wrongInput(let b): return LF("%1$@ can't use that — it needs %2$@.", L(b.title), L(b.needs))
        case .nothingFound(let b):
            let tail = b.takes == .image ? " " + L("Try a clearer or closer photo.") : ""
            return LF("%1$@ works best with %2$@.", L(b.title), L(b.needs)) + tail
        case .failed(let b): return LF("%@ couldn't finish. Give it another go.", L(b.title))
        case .review(let key): return DataGrab.heldWords(key)
        }
    }

    /// Shown when the flow still delivered a best-effort result (e.g. the text it read) even though a later
    /// step couldn't finish — so the person knows why they got the earlier result and how to get the full one.
    static func bestEffortNote(_ f: ChainRunner.Failure) -> String {
        switch f {
        case .invalid(let s): return L(s)
        case .review(let key): return DataGrab.heldWords(key)
        case .wrongInput, .nothingFound, .failed:
            // The step card above ("Here's how far it got") already explains why the last step
            // stopped — don't repeat that reason here, just introduce the result it still produced.
            return L("Here's what it got so far, so you still have it:")
        }
    }
}

/// A small "PRO" badge for a premium step a free user can see but not use yet.
struct ProTag: View {
    var body: some View {
        Text(L("PRO")).font(.nunito(size: 10, weight: .heavy)).foregroundStyle(HandyColor.onAccent)
            .padding(.horizontal, 6).padding(.vertical, 2)
            .background(HandyColor.accent, in: Capsule())
            .accessibilityLabel(L("Pro step"))
    }
}

/// "Put on Home Screen", for real: two ways, each a few taps, with the parts Tenzy can do done for you.
struct HomeScreenHowTo: View {
    let chain: Chain
    let isFirst: Bool
    let moveToTop: () -> Void
    @State private var moved = false
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                Text("\(L("Put")) \u{201C}\(ChainText.displayName(chain))\u{201D} \(L("on your Home Screen"))").font(HandyFont.title)
                    .fixedSize(horizontal: false, vertical: true)
                way(icon: "square.grid.2x2", title: "As a widget — one tap runs it",
                    steps: ["Touch and hold an empty spot on your Home Screen until the apps jiggle.",
                            "Tap Edit (top left), then Add Widget.",
                            "Search for Tenzy and choose My Tools. Add the size you like.",
                            "Your top tools show on it — tap one and it runs."]) {
                    if isFirst || moved {
                        Label(L("This tool is first, so it's on the widget."), systemImage: "checkmark.circle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.success)
                    } else {
                        Button { moveToTop(); moved = true } label: { Label(L("Put this tool first on the widget"), systemImage: "arrow.up.to.line").frame(maxWidth: .infinity) }
                            .primaryButton().accessibilityIdentifier("home-move-top")
                    }
                }
                way(icon: "app.badge", title: "As its own icon — like an app",
                    steps: ["Tap Open Shortcuts below, then tap + to make a new shortcut.",
                            "Tap Add Action, search for Tenzy, and choose Open a Tool.",
                            "Tap Tool and pick \u{201C}\(ChainText.displayName(chain))\u{201D}.",
                            "Tap the name at the top → Add to Home Screen, then Add."]) {
                    Button { if let u = URL(string: "shortcuts://") { openURL(u) } } label: { Label(L("Open Shortcuts"), systemImage: "arrow.up.forward.app").frame(maxWidth: .infinity) }
                        .secondaryButton()
                }
                Text(L("iPhone only lets you add Home Screen icons yourself — no app can place one for you. Both ways take under a minute."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            .padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(L("Home Screen")).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
    }

    private func way<A: View>(icon: String, title: String, steps: [String], @ViewBuilder action: () -> A) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L(title), systemImage: icon).font(HandyFont.bodyStrong)
            ForEach(Array(steps.enumerated()), id: \.offset) { i, t in
                HStack(alignment: .top, spacing: 8) {
                    Text("\(i + 1)").font(HandyFont.caption.weight(.bold)).foregroundStyle(HandyColor.onAccent)
                        .frame(width: 22, height: 22).background(HandyColor.accent, in: Circle())
                    Text(L(t)).font(HandyFont.caption).fixedSize(horizontal: false, vertical: true)
                }
            }
            action()
        }
        .cardStyle(padding: HandySpacing.s12)
    }
}

/// Which result each temporary file holds, so it isn't written again for the same result.
private struct ResultFileMark: Equatable {
    let count: Int
    let sample: Int
    init(_ d: Data) {
        count = d.count
        var h = Hasher()
        // The start, the middle and the end: enough to tell one result from the next without reading it all.
        for start in [0, max(0, d.count / 2 - 256), max(0, d.count - 512)] {
            h.combine(d.subdata(in: d.startIndex + start ..< d.startIndex + min(d.count, start + 512)))
        }
        sample = h.finalize()
    }
}
private enum TempResultFiles { static var marks: [String: ResultFileMark] = [:] }


/// Draws its content at the width of the space, then scales it down so its height fits too (never below `minScale`;
/// below that it scrolls instead). Home uses it so a small phone shows all of Home without scrolling (1 Dec).
private struct ShrinkHeightKey: PreferenceKey {
    static let defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = max(value, nextValue()) }
}

/// Draws its content once, at the roomiest of `steps` whose height fits the space; below the last step it scales the
/// content down (never under `minScale`, then it scrolls). Unlike ViewThatFits it keeps one copy with one identity, so
/// a field keeps its focus while the keyboard changes the space, and nothing hidden can be tapped.
///
/// 5 Dec (Home froze 30 s+ in PromiseTests, stack in FitSteps.body → homeFace): the scale was worked out from the
/// height measured at the scaled width, and the scaled width came from the scale. Narrower text wraps taller, taller
/// shrinks the scale, a smaller scale draws wider and shorter, and round it went, re-laying out Home forever. Now the
/// scale is worked out once, from a measure taken at scale 1, and held; a new measure only moves it when the space or
/// the content really changes. Growing room (the keyboard going away) restarts sizing once it has stopped moving,
/// not on every frame of the animation.
struct FitSteps<Content: View>: View {
    let steps: [(CGFloat, Bool)]
    let minScale: CGFloat
    /// When this changes (new content above the fold), sizing starts again from the roomiest step.
    var resetKey = ""
    /// When true and the roomiest step still leaves space at the bottom, that space is handed to the content (through
    /// `\.fitSlack`) so nothing sits blank under it (Manan, 11 Dec: "there is some space at the bottom… no blank space").
    var fill = false
    /// While true (the search field has the keyboard), ignore the room shrinking: Home keeps its size and the keyboard
    /// just overlays the lower cards, instead of every font/tile scaling down to fit the squeezed space.
    var freeze = false
    /// While true (words in the say-it box: typed, pasted or dictated), Home stays at full size and scrolls. 25 Dec,
    /// Manan's TestFlight 1798233240: after the microphone filled the box, "Tools that do this" made Home taller and the
    /// fit shrank every font and icon to keep it on one screen (the same as the old "everything gets smaller after search").
    var keepSize = false
    @ViewBuilder var content: (CGFloat, Bool) -> Content
    @State private var step = 0
    @State private var natural: CGFloat = 0
    @State private var room: CGFloat = 0
    /// The last step's scale; nil until a measure at scale 1 has been taken.
    @State private var scale: CGFloat?
    @State private var regrow = 0
    @State private var refits = 0
    @State private var slack: CGFloat = 0
    @State private var slackTries = 0
    var body: some View {
        GeometryReader { g in
            let i = min(step, steps.count - 1)
            let s = scale ?? 1
            ScrollView(.vertical, showsIndicators: false) {
                content(steps[i].0, steps[i].1)
                    .environment(\.fitSlack, slack)
                    .frame(width: g.size.width / s)
                    .fixedSize(horizontal: false, vertical: true)
                    .background(GeometryReader { Color.clear.preference(key: ShrinkHeightKey.self, value: $0.size.height) })
                    .scaleEffect(s, anchor: .topLeading)
                    .frame(width: g.size.width, height: natural * s, alignment: .topLeading)
            }
            .scrollDisabled(!keepSize && natural * s <= g.size.height + 1)
            .scrollDismissesKeyboard(.interactively)
            .overlay(alignment: .topLeading) {
                // UI tests only: how the fit was worked out, so a Home that scrolls says why.
                if Launch.uitest {
                    Text(verbatim: " ").font(.nunito(size: 1)).opacity(0.01).accessibilityIdentifier("fitsteps")
                        .accessibilityValue("step=\(step) scale=\(scale.map { String(format: "%.3f", $0) } ?? "nil") natural=\(Int(natural)) shown=\(Int(natural * s)) room=\(Int(g.size.height)) refits=\(refits)")
                }
            }
            .onPreferenceChange(ShrinkHeightKey.self) { h in
                guard abs(h - natural) > 0.5 else { return }
                natural = h
                // Words in the box: the size stays exactly as it was; what doesn't fit scrolls.
                if keepSize { return }
                // The room from state, not from `g`: this closure can hold an old `g` (5 Dec, from the test's own readout:
                // natural 757 in 725 of room, still on the first step, because the height it saw was stale and settle
                // did nothing), and nothing else came along to make it step down.
                let roomNow = room > 0 ? room : g.size.height
                // The filled space made it too tall (something arrived late): give the space back, then fit as usual.
                if slack > 0, natural > roomNow + 1 { slack = 0; return }
                // Content that grew after the scale was set (a card or the mic arriving late) would leave Home a few
                // points too tall and scrolling: measure again at scale 1, a bounded number of times so it can't cycle.
                if let sc = scale, natural * sc > roomNow + 1, sc > minScale, refits < 6 {
                    // Only ever shrinks: a smaller scale lays out wider, which can only get shorter, so this settles in a
                    // step or two and can't swing back and forth. Set directly (a nil scale waits for a re-measure that
                    // never comes if nothing rewraps).
                    refits += 1; scale = max(minScale, min(sc, roomNow / natural) - 0.005)
                    return
                }
                settle(roomNow)
            }
            .onChange(of: g.size.height, initial: true) { _, r in
                // Search focused: the keyboard squeezed the height. Hold the current fit (keep `room` as it was) so
                // nothing shrinks; the keyboard overlays the lower cards and the inner ScrollView handles any reach.
                if (freeze || keepSize), room > 0, r < room { return }
                // Words in the box: the keyboard going away doesn't re-fit either; the size stays as it was.
                if keepSize, room > 0 { room = r; return }
                let grew = room > 0 && r > room + 1   // the first measure is not "growing"
                room = r
                if grew {
                    regrow += 1
                    let mine = regrow
                    Task { @MainActor in
                        try? await Task.sleep(for: .milliseconds(200))
                        if mine == regrow { restart() }
                    }
                } else if slack > 0 {
                    // Less room (the keyboard came up): give the filled space back first; the new height then fits as usual.
                    slack = 0; slackTries = 0
                } else {
                    // Less room at the last step: work the scale out again now. (5 Dec: it used to drop the scale and wait
                    // for a re-measure that never came when nothing rewrapped, so Home sat 6 pt too tall and scrolled.)
                    scale = nil; settle(r)
                }
            }
            .onChange(of: resetKey) { if !keepSize { restart() } }
            .onChange(of: keepSize) { _, k in if !k { restart() } }
            .onChange(of: freeze) { _, nowFrozen in
                // Keyboard just dismissed: the room grows back, so re-fit Home to the full height from the roomiest step.
                if !nowFrozen, !keepSize { restart() }
            }
            .onChange(of: step) { _, _ in
                // Two steps can lay out to the same height (spacing that bottoms out), and then no new height arrives to
                // move the fit on: 5 Dec, Home sat on step 2 at 731 pt in 725 and scrolled. If the height hasn't changed
                // shortly after a step, look again.
                let seen = natural
                Task { @MainActor in
                    try? await Task.sleep(for: .milliseconds(150))
                    if natural == seen { settle(room > 0 ? room : seen) }
                }
            }
        }
    }
    private func restart() { step = 0; scale = nil; refits = 0; slack = 0; slackTries = 0 }
    private func settle(_ r: CGFloat) {
        guard natural > 0, r > 0 else { return }
        // Fits at the roomiest step with space to spare: fill it (a bounded number of times, so it can't cycle).
        if fill, step == 0, slackTries < 3, natural + 12 < r {
            slackTries += 1; slack += r - natural - 6
            return
        }
        if step < steps.count - 1 {
            if natural > r + 1 { step += 1 }
            return
        }
        // Last step: set the scale only from a scale-1 measure, so the scale never feeds its own measure.
        if scale == nil {
            scale = natural > r + 1 ? max(minScale, r / natural) : 1
        }
    }
}


/// The Build page's working card, watching the engines' live progress by itself so a tick redraws only this card.
private struct LiveWorkingCard: View {
    var tint: Color
    var icon: String
    var fallback: Double?
    var label: String
    var note: String? = nil
    var stop: (() -> Void)? = nil
    @ObservedObject private var runProgress = RunProgress.shared
    var body: some View {
        WorkingCard(tint: tint, icon: icon, value: runProgress.fraction ?? fallback, label: label, note: note, stop: stop)
    }
}


/// The photo on a Ready-for-you card, read small from Photos.
private struct ReadyThumb: View {
    let id: String
    @State private var img: UIImage?
    var body: some View {
        ZStack { HandyColor.surface; if let img { Image(uiImage: img).resizable().scaledToFill() } }
            .task(id: id) { if let a = ReadyForYou.asset(id) { img = await PhotoFinder.image(a, side: 160, wait: 5) } }
            .accessibilityHidden(true)
    }
}

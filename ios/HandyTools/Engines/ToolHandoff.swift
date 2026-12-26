import PDFKit
import UIKit
import SwiftUI

/// Hands something the person already has (a PDF from Files, a photo, a recording, a file shared into
/// Tenzy) straight to a dedicated tool, so it opens already loaded instead of asking them to pick it
/// again. "Start with what you have" lists the right tools for each kind (`tools(for:)`); the tool takes
/// its item once on appear (`take`). One pending item per tool, consumed on read — a tool never reopens
/// showing an old input (fresh slate).
@MainActor
final class ToolHandoff {
    static let shared = ToolHandoff()
    private var pending: [String: ChainPayload] = [:]
    private var more: [String: [UIImage]] = [:]
    private var files: [String: [URL]] = [:]
    private var rest: [String: [ChainPayload]] = [:]

    /// The other videos, PDFs or recordings picked with the one just handed to `tool`.
    func putRest(_ others: [ChainPayload], for tool: String) { rest[tool] = others.isEmpty ? nil : others }
    /// Everything waiting for `tool`, in the order it was picked, removed so it's used once.
    func takeAll(_ tool: String) -> [ChainPayload] {
        let photos = (more.removeValue(forKey: tool) ?? []).map { ChainPayload.image($0) }, others = rest.removeValue(forKey: tool) ?? []
        guard let p = pending.removeValue(forKey: tool) else { return [] }
        return [p] + photos + others
    }

    /// Several files for a tool that takes many (Make a Zip): every file from a share or a drop, used once.
    func putFiles(_ urls: [URL], for tool: String) { KeptWork.shared.fresh(page: tool); files[tool] = urls }
    func takeFiles(_ tool: String) -> [URL] { files.removeValue(forKey: tool) ?? [] }

    /// `others`: the rest of the photos when several were picked at once (the first is `payload`).
    func put(_ payload: ChainPayload, for tool: String, others: [UIImage] = []) {
        KeptWork.shared.fresh(page: tool)
        pending[tool] = payload
        more[tool] = others.isEmpty ? nil : others
        rest[tool] = nil
    }

    /// Every photo waiting for `tool` — the one handed over plus any others picked with it — removed so they're used once.
    func takePhotos(_ tool: String) -> [UIImage] {
        let rest = more.removeValue(forKey: tool) ?? []
        guard let p = pending.removeValue(forKey: tool) else { return rest }
        return (ToolHandoff.image(p).map { [$0] } ?? []) + rest
    }

    /// The waiting item for `tool`, removed so it's used once.
    /// Something is waiting for [tool] (so a tool doesn't put back an old project over it).
    func waiting(_ tool: String) -> Bool { pending[tool] != nil }
    func take(_ tool: String) -> ChainPayload? { more[tool] = nil; return pending.removeValue(forKey: tool) }

    /// Dedicated tools that open this kind of thing, best first. Only tools that accept a hand-off.
    nonisolated static func tools(for kind: ChainKind) -> [String] {
        switch kind {
        case .pdf: return ["pdfsign", "pdfform", "pdfannotate", "pdfredact", "pdfpages", "pdfconvert", "pdfsearchable", "pdfprotect", "fitit", "terms", "translate", "sorted", "datagrab", "subfinder", "shield", "textstudio", "vault", "zipmaker"]
        case .image, .photoFile: return ["scrub", "fitit", "formatfix", "studio", "sticker", "animate", "celebrate", "collage", "faceemoji", "comicstrip", "scenes", "meme", "menu", "cards", "identify", "shield", "scan",
                                          "billsplit", "warranty", "datagrab", "translate", "planner", "sorted", "pricecheck", "parksign", "fixit", "medreminder", "qrwifi", "terms", "textstudio", "thinking", "subfinder", "vault", "stitch", "inventory", "pdfsign", "pdfform", "zipmaker"]
        case .audio: return ["meetingnotes", "audioclean", "audioedit", "ringtone", "audiocompress", "audiomix", "audiotags", "audioconvert", "zipmaker"]
        // Every tool that can work on a video, named as a video job (Guide.videoNames): edit it, make it stunning, send it,
        // join or speed it, take its sound out (MP3/M4A, ringtone, cleaned up, trimmed, small) and get its words. precheck
        // fails if a tool that opens videos is missing here. Soundboard is the one left out: on a video, "Give a video a
        // funny voice" does the same with every voice and puts the new voice back on the video.
        case .video: return ["video", "post", "beatreel", "trailer", "celebrate", "funny", "fitit", "formatfix", "audiomix", "audioconvert", "ringtone", "audioclean", "audioedit", "audiocompress", "meetingnotes"]
        case .file: return ["fileviewer", "vault", "zipmaker"]
        case .text: return ["textstudio", "translate", "shield", "terms", "sorted", "thinking", "untangle"]
        }
    }

    // MARK: what a tool is given (docs/UNDERSTAND.md, "What a tool takes")

    /// Tools made for PDFs: a photo goes to them as a one-page PDF.
    nonisolated static let forPDF: Set<String> = ["pdfsign", "pdfform", "pdfannotate", "pdfredact", "pdfpages", "pdfconvert", "pdfsearchable", "pdfprotect"]
    /// Tools that read words: a PDF goes to them as its words (typed or read), or its first page when there are none.
    nonisolated static let forWords: Set<String> = ["terms", "translate", "sorted", "shield", "textstudio"]
    /// Tools that look at a picture of a paper: a PDF goes to them as pictures of its pages.
    nonisolated static let forPictures: Set<String> = ["datagrab", "subfinder"]

    /// Can this tool work on this thing, as it is or once it's put in the form the tool takes?
    nonisolated static func takes(_ tool: String, _ p: ChainPayload) -> Bool { tools(for: p.kind).contains(tool) }
    /// As it is, with nothing to change first?
    nonisolated static func suits(_ tool: String, _ p: ChainPayload) -> Bool {
        switch p.kind {
        case .image, .photoFile: return !forPDF.contains(tool)
        case .pdf: return !forWords.contains(tool) && !forPictures.contains(tool)
        default: return true
        }
    }
    /// The same thing in the form the tool takes, made on the phone. nil when it can't be: the tool then gets it as it is and says so.
    nonisolated static func suited(_ tool: String, _ p: ChainPayload) async -> [ChainPayload] {
        await OffPool.run {
            if forPDF.contains(tool), let img = image(p) { return DocEngine.pdf(images: [img.resized(maxDimension: 2400)], ocr: [nil], options: DocEngine.PDFOptions()).map { [.file($0, ext: "pdf")] } ?? [] }
            guard case .file(let d, let ext) = p, ext.lowercased() == "pdf", let doc = Guarded.pdf(data: d), !doc.isLocked, doc.pageCount > 0 else { return [] }
            let pages = min(doc.pageCount, forPictures.contains(tool) ? 6 : 40)
            if forWords.contains(tool) {
                let words = (0..<pages).compactMap { doc.page(at: $0)?.string }.joined(separator: "\n\n").trimmingCharacters(in: .whitespacesAndNewlines)
                if words.count > 40 { return [.text(words)] }
                let read = (0..<min(pages, 6)).compactMap { i in autoreleasepool { doc.page(at: i).map { DocEngine.recognize(DocEngine.renderPage($0, maxWidth: 1700)).map(\.text).joined(separator: "\n") } } }.joined(separator: "\n\n")
                if read.count > 20 { return [.text(read)] }
            }
            return (0..<(forPictures.contains(tool) ? pages : 1)).compactMap { i in autoreleasepool { doc.page(at: i).map { .image(DocEngine.renderPage($0, maxWidth: 1700)) } } }
        }
    }

    /// The item as a file on disk (written to a fresh temp file when it's bytes or a picture).
    nonisolated static func fileURL(_ p: ChainPayload, name: String = "Shared") -> URL? {
        let dir = FileManager.default.temporaryDirectory
        switch p {
        case .video(let u): return u
        case .file(let d, let ext):
            let u = dir.appendingPathComponent("\(name)-\(UUID().uuidString.prefix(6)).\(ext.isEmpty ? "bin" : ext)")
            return (try? d.write(to: u)) != nil ? u : nil
        case .image(let img):
            guard let d = img.jpegData(compressionQuality: 0.95) else { return nil }
            let u = dir.appendingPathComponent("\(name)-\(UUID().uuidString.prefix(6)).jpg")
            return (try? d.write(to: u)) != nil ? u : nil
        case .text: return nil
        }
    }

    /// The item as a picture, when it is one.
    nonisolated static func image(_ p: ChainPayload) -> UIImage? {
        switch p {
        case .image(let img): return img
        case .file(let d, let ext) where ChainPayload.isPhoto(ext): return BigPhoto.open(d)
        default: return nil
        }
    }
}

extension View {
    /// When this tool opens with an item handed to it (from "Start with what you have", Files, Unzip or
    /// a share), load it once — the same as if the person had just picked it here.
    /// Several at once: the first opens, the rest wait in line on the tool's page.
    func handoff(_ tool: String, _ use: @escaping (ChainPayload) -> Void) -> some View {
        onAppear { PickLine.open(ToolHandoff.shared.takeAll(tool), arriving: true, use) }
    }

    /// For a tool that puts several together (join, a reel, a trailer): all of them, in order.
    func handoffAll(_ tool: String, _ use: @escaping ([ChainPayload]) -> Void) -> some View {
        onAppear { let all = ToolHandoff.shared.takeAll(tool); if !all.isEmpty { use(all) } }
    }

    /// For a photo tool that works on one photo at a time.
    func handoffEach(_ tool: String, _ use: @escaping (UIImage) -> Void) -> some View {
        onAppear { PickLine.open(ToolHandoff.shared.takePhotos(tool), arriving: true, use) }
    }

    /// The same for a photo tool that takes several at once: every photo picked arrives together.
    func handoffPhotos(_ tool: String, _ use: @escaping ([UIImage]) -> Void) -> some View {
        onAppear { let photos = ToolHandoff.shared.takePhotos(tool); if !photos.isEmpty { use(photos) } }
    }
}

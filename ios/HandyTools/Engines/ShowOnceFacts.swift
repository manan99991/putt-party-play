import UIKit
import AVFoundation
import ImageIO
import PDFKit
import Vision

/// Measuring one side of a "Show it once" example, all on the phone.
extension ShowOnce {
    static func facts(_ p: ChainPayload) async -> Facts {
        switch p {
        case .text(let t): return Facts(kind: .text, text: t, lang: language(t))
        case .image(let i): return await OffPool.run { look(i, Facts(kind: .image, width: Int(i.size.width * i.scale), height: Int(i.size.height * i.scale))) }
        case .video(let u): return await film(u)
        case .file(let d, let ext):
            let k = p.kind
            var f = Facts(kind: k, ext: ext.lowercased(), bytes: d.count)
            switch k {
            case .photoFile: return await OffPool.run { photo(d, f) }
            case .pdf: return await OffPool.run { pdf(d, f) }
            case .audio:
                let u = FileManager.default.temporaryDirectory.appendingPathComponent("tenzy-once-\(UUID().uuidString).\(ext)")
                defer { try? FileManager.default.removeItem(at: u) }
                guard (try? d.write(to: u)) != nil else { return f }
                f.seconds = (try? await AVURLAsset(url: u).load(.duration).seconds) ?? 0; f.sound = true
                return f
            default:
                if let s = String(data: d.prefix(40_000), encoding: .utf8), ["csv", "tsv", "txt"].contains(f.ext) { f.text = s }
                return f
            }
        }
    }

    private static func language(_ t: String) -> String? {
        t.split { !$0.isLetter }.count >= 4 || t.unicodeScalars.contains { $0.value > 0x2E80 } ? NLLanguageGuess.language(of: t) : nil
    }
    private static func photo(_ d: Data, _ start: Facts) -> Facts {
        var f = start
        guard let s = CGImageSourceCreateWithData(d as CFData, nil), let p = CGImageSourceCopyPropertiesAtIndex(s, 0, nil) as? [CFString: Any] else { return f }
        let w = p[kCGImagePropertyPixelWidth] as? Int ?? 0, h = p[kCGImagePropertyPixelHeight] as? Int ?? 0, o = p[kCGImagePropertyOrientation] as? Int ?? 1
        (f.width, f.height) = o >= 5 ? (h, w) : (w, h)      // as it's seen, not as it's stored
        f.hasPlace = p[kCGImagePropertyGPSDictionary] != nil
        guard let small = UIImage.downsampled(d, maxDimension: 1600) else { return f }
        return look(small, f)
    }
    /// Faces, words and see-through parts. Small: enough to tell the two sides apart.
    private static func look(_ i: UIImage, _ start: Facts) -> Facts {
        var f = start
        guard let cg = i.normalizedUp().cgImage else { return f }
        let faces = VNDetectFaceRectanglesRequest()
        try? VNImageRequestHandler(cgImage: cg, orientation: .up).perform([faces])
        f.faces = faces.results?.count ?? 0
        f.seeThrough = clear(cg)
        f.text = DocEngine.text(DocEngine.recognize(i)); f.lang = language(f.text)
        return f
    }
    /// At least a twentieth of the picture can be seen through. Having room for it (every PNG does) isn't enough.
    static func clear(_ cg: CGImage) -> Bool {
        guard ![.none, .noneSkipLast, .noneSkipFirst].contains(cg.alphaInfo) else { return false }
        let n = 48; var px = [UInt8](repeating: 0, count: n * n * 4)
        let drawn: Bool = px.withUnsafeMutableBytes { b in
            guard let c = CGContext(data: b.baseAddress, width: n, height: n, bitsPerComponent: 8, bytesPerRow: n * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            c.draw(cg, in: CGRect(x: 0, y: 0, width: n, height: n)); return true
        }
        guard drawn else { return false }
        return stride(from: 3, to: px.count, by: 4).filter { px[$0] < 128 }.count > n * n / 20
    }
    private static func pdf(_ d: Data, _ start: Facts) -> Facts {
        var f = start
        guard let doc = PDFDocument(data: d) else { return f }
        if doc.isLocked { f.locked = true; return f }
        f.pages = (0..<min(doc.pageCount, 300)).map { doc.page(at: $0)?.string ?? "" }
        f.text = String(f.pages.joined(separator: "\n").prefix(60_000)); f.lang = language(f.text)
        return f
    }
    private static func film(_ u: URL) async -> Facts {
        var f = Facts(kind: .video, ext: u.pathExtension.lowercased(), bytes: SizeTarget.fileSize(u) ?? 0)
        let a = AVURLAsset(url: u)
        f.seconds = (try? await a.load(.duration).seconds) ?? 0
        f.sound = ((try? await a.loadTracks(withMediaType: .audio)) ?? []).isEmpty == false
        if let t = try? await a.loadTracks(withMediaType: .video).first, let (size, turn) = try? await t.load(.naturalSize, .preferredTransform) {
            let r = CGRect(origin: .zero, size: size).applying(turn)
            f.width = Int(abs(r.width).rounded()); f.height = Int(abs(r.height).rounded())
        }
        return f
    }

    /// The whole of it: what changed, the steps, and those steps run on the "before" (nothing kept, nothing sent, no list added to).
    struct Answer { let chain: Chain; let unsure: String?; let made: ChainPayload?; let agrees: Bool }
    enum Outcome { case found(Answer), none(String) }
    static func work(before: ChainPayload, after: ChainPayload) async -> Outcome {
        async let x = facts(before); async let y = facts(after)
        let (a, b) = await (x, y)
        let r = read(a, b)
        guard !r.steps.isEmpty else { return .none(r.unsure ?? "None of Tenzy's steps turns the first into the second.") }
        var c = Chain(id: UUID().uuidString, name: "", steps: r.steps)
        guard c.problem(starting: before.kind) == nil else { return .none("None of Tenzy's steps turns the first into the second.") }
        c.name = ChainText.autoName(c)
        // A password has to be typed first; there is nothing to try yet.
        if r.steps.contains(where: { $0.block == .pdfLock }) { return .found(Answer(chain: c, unsure: r.unsure, made: nil, agrees: false)) }
        let run = await ChainRunner.runReport(c, input: before, dryRun: true)
        guard run.completed, let made = run.result else { return .found(Answer(chain: c, unsure: r.unsure, made: nil, agrees: false)) }
        return .found(Answer(chain: c, unsure: r.unsure, made: made, agrees: agrees(await facts(made), b, from: a)))
    }
}

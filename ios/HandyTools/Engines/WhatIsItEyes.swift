import AVFoundation
import PDFKit
import UIKit
import Vision

/// Looks at a thing for WhatIsIt: its bytes, then what the phone's own readers see in it. All on the phone, nothing kept, nothing sent, no permission
/// asked. The type is there at once; the subject takes about a second. Each reader is asked on its own, so one that fails never blanks the others.
enum WhatIsItEyes {
    // MARK: a picture

    /// A photo at a small size for what's in it, and at a readable size for its words.
    static func photo(_ open: Carried<() -> UIImage?>, png: Data?) async -> WhatIsIt.Look? {
        let screen = await MainActor.run { UIScreen.main.nativeBounds.size }
        return await Deadline.wait(for: .vision, 12) { await OffPool.run { () -> WhatIsIt.Look? in
            guard let img = open.v()?.normalizedUp(), let whole = img.cgImage else { return nil }
            let w = Double(whole.width), h = Double(whole.height)
            var l = WhatIsIt.Look(type: .photo); l.width = w; l.height = h
            l.screenshot = png.map { ScreenShape.isScreenshot(pixels: CGSize(width: w, height: h), file: $0, screen: screen) } ?? false
            let small = img.resized(maxDimension: 1024).cgImage ?? whole, handler = VNImageRequestHandler(cgImage: small, orientation: .up)
            let face = VNDetectFaceRectanglesRequest(), code = VNDetectBarcodesRequest(), pet = VNRecognizeAnimalsRequest(), kinds = VNClassifyImageRequest()
            for r in [face, code, pet] as [VNRequest] { try? handler.look([r]) }
            if ClassifierState.shared.usable { do { try handler.look([kinds]); ClassifierState.shared.worked() } catch { ClassifierState.shared.failed() } }
            l.faces = (face.results ?? []).map { Double($0.boundingBox.width * $0.boundingBox.height) }
            l.animals = (pet.results ?? []).map { Double($0.boundingBox.width * $0.boundingBox.height) }
            l.codes = (code.results ?? []).map { WhatIsIt.Code(kind: $0.symbology.rawValue, says: $0.payloadStringValue ?? "", area: Double($0.boundingBox.width * $0.boundingBox.height)) }
            for o in kinds.results ?? [] where o.confidence > 0.03 { l.labels[o.identifier.lowercased()] = Double(o.confidence) }
            let ocr = words(whole)
            l.pieces = ocr.map { WhatIsItModel.Piece(text: $0.text, x: $0.box.minX, y: $0.box.minY, w: $0.box.width, h: $0.box.height) }
            l.text = ChainRunner.rows(ocr)
            l.scam = ScamAnalyzer.analyze(l.text).verdict == .likelyScam
            l.adds = adds(l.text)
            return l
        } } ?? nil
    }

    /// Two priced lines or more, or a subtotal, that come to the total printed on it.
    static func adds(_ text: String) -> Bool {
        let r = DataGrab.receipt(text); return !r.doubt && !r.added && (r.lines.count >= 2 || r.subtotal != nil && (r.tax ?? 0) + (r.tip ?? 0) > 0) && DataGrab.agrees(r)
    }

    /// One careful read in whatever language it's in, at the size the model was measured with.
    private static func words(_ cg0: CGImage) -> [DocEngine.OCRLine] {
        var cg = cg0; let long = max(cg.width, cg.height)
        if long < 1600 || long > 2400, let s = UIImage(cgImage: cg).scaledTo(long: long < 1600 ? min(1600, long * 3) : 2400) { cg = s }
        let r = VNRecognizeTextRequest(); r.recognitionLevel = .accurate; r.usesLanguageCorrection = true; r.automaticallyDetectsLanguage = true; r.minimumTextHeight = 0.008
        try? VNImageRequestHandler(cgImage: cg, orientation: .up).look([r])
        return (r.results ?? []).compactMap { o in
            guard let t = o.topCandidates(1).first?.string, !t.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
            let b = o.boundingBox; return DocEngine.OCRLine(text: t, box: CGRect(x: b.minX, y: 1 - b.maxY, width: b.width, height: b.height))
        }
    }

    // MARK: a PDF

    /// Its first page with words on it (of the first three). Typed: the words are in the file. Scanned: the page is read like a photo.
    static func pdf(_ d: Data) async -> WhatIsIt.Look? {
        await Deadline.wait(for: .vision, 15) { await OffPool.run { () -> WhatIsIt.Look? in
            guard let doc = Guarded.pdf(data: d) else { return nil }
            var l = WhatIsIt.Look(type: .pdf); l.pages = doc.pageCount
            if doc.isLocked { l.state = .locked; return l }
            for i in 0..<min(3, doc.pageCount) {
                guard let page = doc.page(at: i) else { continue }
                let box = page.bounds(for: .cropBox); l.width = box.width; l.height = box.height
                l.fields = max(l.fields, page.annotations.filter { $0.widgetFieldType == .text || $0.widgetFieldType == .button || $0.widgetFieldType == .choice }.count)
                let whole = page.string ?? ""
                if whole.filter({ $0.isLetter || $0.isNumber }).count >= 20, let all = page.selection(for: box) {
                    l.typed = true
                    l.pieces = all.selectionsByLine().prefix(160).compactMap { s in
                        guard let t = s.string?.trimmingCharacters(in: .whitespacesAndNewlines), !t.isEmpty else { return nil }
                        let b = s.bounds(for: page); return WhatIsItModel.Piece(text: t, x: (b.minX - box.minX) / box.width, y: 1 - (b.maxY - box.minY) / box.height, w: b.width / box.width, h: b.height / box.height)
                    }
                    l.text = whole; break
                }
                let k = 1800 / max(box.width, box.height); let pic = page.thumbnail(of: CGSize(width: box.width * k, height: box.height * k), for: .cropBox)
                guard let cg = pic.cgImage else { continue }
                let ocr = words(cg); guard !ocr.isEmpty else { continue }
                l.pieces = ocr.map { WhatIsItModel.Piece(text: $0.text, x: $0.box.minX, y: $0.box.minY, w: $0.box.width, h: $0.box.height) }; l.text = ChainRunner.rows(ocr)
                break
            }
            // A page of print has no picture reader's names; it is what they'd say of any page.
            l.labels = ["document": 0.6, "printed_page": 0.6]
            l.scam = ScamAnalyzer.analyze(String(l.text.prefix(4000))).verdict == .likelyScam
            l.adds = adds(l.text)
            return l
        } } ?? nil
    }
}

extension UIImage {
    /// The same picture with its long side at `long` points, one pixel a point.
    func scaledTo(long: Int) -> CGImage? {
        guard let cg = cgImage else { return nil }
        let k = CGFloat(long) / CGFloat(max(cg.width, cg.height)), size = CGSize(width: CGFloat(cg.width) * k, height: CGFloat(cg.height) * k)
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: size, format: f).image { _ in draw(in: CGRect(origin: .zero, size: size)) }.cgImage
    }
}

/// Two failed looks in a row and the picture namer rests ten minutes (it fails while the phone is short of memory).
final class ClassifierState: @unchecked Sendable {
    static let shared = ClassifierState()
    private let lock = NSLock(); private var fails = 0, until = Date.distantPast
    var usable: Bool { lock.lock(); defer { lock.unlock() }; return Date() >= until }
    func worked() { lock.lock(); fails = 0; lock.unlock() }
    func failed() { lock.lock(); fails += 1; if fails >= 2 { until = Date().addingTimeInterval(600); fails = 0 }; lock.unlock() }
}

enum ScreenShape {
    /// A screenshot: a PNG exactly the size of this phone's screen, or any PNG shaped like a phone screen (taken on another phone).
    static func isScreenshot(pixels: CGSize, file: Data?, screen: CGSize) -> Bool {
        guard let file, file.count > 8, file.prefix(4) == Data([0x89, 0x50, 0x4E, 0x47]) else { return false }
        let w = min(pixels.width, pixels.height), h = max(pixels.width, pixels.height)
        guard w > 0 else { return false }
        let sw = min(screen.width, screen.height), sh = max(screen.width, screen.height)
        if abs(w - sw) < 2, abs(h - sh) < 2 { return true }
        let ratio = h / w
        return ratio >= 1.6 && ratio <= 2.4 && w >= 600     // 16:9 phones too (25 Dec, second clean set)
    }
}

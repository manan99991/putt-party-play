import UIKit
import PDFKit

/// Make a scanned PDF searchable: read every page that has no words yet with on-device OCR and lay an invisible text layer exactly over
/// what's printed, so Find, select and copy work in Preview, Files, Acrobat, Chrome and mail. 24 Dec: each page used to be redrawn as a new
/// picture 2000 dots wide, typed pages too. The page itself is now carried over untouched; only the words are added.
enum PDFSearchable {
    struct Made { let data: Data; let words: Int; var left = 0 }      // left: pages that had their words already

    /// Does this PDF already carry real text (so OCR would add little)?
    static func hasText(_ data: Data) -> Bool {
        let s = (Guarded.pdf(data: data)?.string ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return s.count >= 20
    }
    static func letters(_ p: PDFPage) -> Int { (p.string ?? "").reduce(0) { $0 + ($1.isLetter || $1.isNumber ? 1 : 0) } }

    /// OCR and add. A page with a good deal of typed text is left alone unless `every` (a patchy scan): then only lines that can't be found yet
    /// are added, so nothing is in the file twice. `progress` reports 0…1 as pages finish. Nil if the PDF can't be read or is locked.
    static func make(_ data: Data, every: Bool = false, progress: ((Double) -> Void)? = nil) async -> Made? {
        await offMain { () -> Made? in
            guard let doc = Guarded.pdf(data: data), doc.pageCount > 0, !doc.isLocked else { return nil }
            var words = 0, left = 0
            let out = PDFOverlay.rewrite(data) { i, size, cg in
                defer { progress?(Double(i + 1) / Double(doc.pageCount)) }
                guard let page = doc.page(at: i) else { return }
                guard every || letters(page) < 200 else { left += 1; return }
                autoreleasepool {
                    let new = missing(page)
                    if new.isEmpty, letters(page) > 0 { left += 1 }
                    words += new.reduce(0) { $0 + $1.text.split(separator: " ").count }
                    DocEngine.drawInvisible(new, in: CGRect(origin: .zero, size: size), on: cg)
                }
            }
            return out.map { Made(data: $0, words: words, left: left) }
        }
    }

    /// What can be seen on the page but not found in its own words yet.
    static func missing(_ page: PDFPage) -> [DocEngine.OCRLine] {
        let had = SizeTarget.lines(page)
        return DocEngine.recognize(render(page, maxWidth: 2400)).filter { l in !had.contains { RedactFinder.covered(l.box, by: $0.box.insetBy(dx: -0.01, dy: -0.004)) > 0.45 } }
    }

    /// One page as a sharp, upright image for OCR.
    static func render(_ page: PDFPage, maxWidth: CGFloat) -> UIImage {
        DocEngine.renderPage(page, maxWidth: maxWidth, maxScale: 4)
    }
}

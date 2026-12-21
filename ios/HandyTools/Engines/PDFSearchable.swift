import UIKit
import PDFKit

/// Make a scanned PDF searchable: read every page with on-device OCR and rebuild the file with an
/// invisible text layer laid exactly over the words — so Find, select and copy work in Preview, Files,
/// Acrobat, Chrome and mail. The pages look the same; they just gain real text.
enum PDFSearchable {
    /// Does this PDF already carry real text (so OCR would add little)?
    static func hasText(_ data: Data) -> Bool {
        let s = (PDFDocument(data: data)?.string ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return s.count >= 20
    }

    /// OCR every page and rebuild. `progress` reports 0…1 as pages finish. Nil if the PDF can't be read
    /// or is password-locked.
    static func make(_ data: Data, maxWidth: CGFloat = 2000,
                     progress: ((Double) -> Void)? = nil) async -> (data: Data, words: Int)? {
        await Task.detached(priority: .userInitiated) { () -> (data: Data, words: Int)? in
            var words = 0
            guard let out = DocEngine.rebuilt(data, maxWidth: maxWidth, searchable: true,
                                              read: { words += $0.reduce(0) { $0 + $1.text.split(separator: " ").count } }, progress: progress) else { return nil }
            return (out, words)
        }.value
    }

    /// One page as a sharp, upright image for OCR.
    static func render(_ page: PDFPage, maxWidth: CGFloat) -> UIImage {
        DocEngine.renderPage(page, maxWidth: maxWidth, maxScale: 4)
    }
}

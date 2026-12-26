import UIKit
import PDFKit
import Vision

/// Redact's helpers: find the personal details on a page for you (account and card numbers, phone numbers,
/// emails, addresses, ID numbers), and prove afterwards that what was hidden really is gone — by searching the
/// finished file's text and a fresh read of every page for each hidden word.
enum RedactFinder {
    /// Boxes (normalised, top-left origin) over the personal details on one page.
    static func find(_ page: UIImage) -> [CGRect] { look(page) ?? [] }
    /// nil: the page has writing on it that the reader gave no answer for, so nothing can be said about what is personal.
    static func look(_ page: UIImage) -> [CGRect]? {
        guard let lines = read(page) else { return nil }
        let address = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.address.rawValue | NSTextCheckingResult.CheckingType.phoneNumber.rawValue)
        let whole = SplitNumbers.parts(lines.map { ($0.text, $0.box) })
        return lines.enumerated().compactMap { i, l in
            let t = l.text
            let personal = Scrubber.looksPersonal(t) || whole.contains(i)
                || t.range(of: #"[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}"#, options: [.regularExpression, .caseInsensitive]) != nil
                || t.range(of: #"\b(account|acct|sort code|routing|iban|swift|ssn|social security|passport|licen[cs]e|member|policy)\b.{0,12}[A-Z0-9-]{4,}"#, options: [.regularExpression, .caseInsensitive]) != nil
                || (address?.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)) != nil)
            return personal ? Scrubber.overTheEdges(l.box, of: page.size) : nil
        }
    }

    /// The words under the boxes on each page (what the person meant to hide).
    static func hiddenWords<P: Sequence>(pages: P, boxes: [[CGRect]]) -> [String] where P.Element == UIImage {
        var out: [String] = []
        for (i, img) in pages.enumerated() where i < boxes.count && !boxes[i].isEmpty {
            for l in read(img) ?? [] where boxes[i].contains(where: { covered(l.box, by: $0) > 0.5 }) {
                out += l.text.split(whereSeparator: { $0.isWhitespace }).map { norm(String($0)) }.filter { $0.count >= 3 }
            }
        }
        return Array(Set(out)).sorted()
    }

    /// `unread`: pages the reader gave no answer for. Then nothing is proved, and the page says so.
    struct Proof: Equatable { let checked: Int; let stillFound: [String]; var unread = 0 }

    /// The words on a page, or nil when there is writing and the reader gave nothing back for it.
    static func read(_ page: UIImage) -> [DocEngine.OCRLine]? {
        let lines = Scrubber.silent?(VNRecognizeTextRequest()) == true ? [] : DocEngine.recognize(page)
        guard lines.isEmpty, let cg = page.normalizedUp().cgImage else { return lines }
        let marks = VNDetectTextRectanglesRequest()
        return VNImageRequestHandler(cgImage: cg, orientation: .up).surely(marks) && (marks.results ?? []).count < 3 ? [] : nil
    }

    /// Every hidden word searched for in the finished file — its own text, and a fresh read of each page.
    static func proof(hidden: [String], result: Data) -> Proof {
        guard let doc = Guarded.pdf(data: result) else { return Proof(checked: hidden.count, stillFound: hidden) }
        var text = norm(doc.string ?? ""), unread = 0
        for i in 0..<doc.pageCount {
            guard let p = doc.page(at: i) else { continue }
            let img = PDFSearchable.render(p, maxWidth: 1600)
            guard let lines = read(img) else { unread += 1; continue }
            text += " " + norm(lines.map(\.text).joined(separator: " "))
        }
        return Proof(checked: hidden.count, stillFound: hidden.filter { text.contains($0) }, unread: unread)
    }

    static func norm(_ s: String) -> String { s.lowercased().filter { $0.isLetter || $0.isNumber || $0 == " " } }

    /// How much of `a` lies inside `b`.
    static func covered(_ a: CGRect, by b: CGRect) -> CGFloat {
        let i = a.intersection(b)
        guard !i.isNull, a.width > 0, a.height > 0 else { return 0 }
        return (i.width * i.height) / (a.width * a.height)
    }
}

import XCTest
import UIKit
@testable import HandyTools

/// The paste paths of Scam Check, proven on real output: a pasted screenshot (an image) is read with OCR and then
/// judged, and pasted text is judged with its links pulled out. Guards the 18 Dec fix where paste did nothing for
/// both text and a screenshot. These exercise the same engine the paste button feeds (Clipboard image → ChainText
/// OCR → ScamAnalyzer; Clipboard text → ScamAnalyzer).
final class ScamPasteTests: XCTestCase {

    /// Paste a SCREENSHOT: the words are read off the image (the on-device OCR the paste button runs for an image),
    /// then the analyzer flags it. Nothing dead-ends — OCR returns text and the verdict is not low-risk.
    @MainActor func testPastedScreenshotIsReadThenFlagged() {
        let scam = "URGENT: your account will be suspended. Verify at http://paypal.secure-login.top and pay the fee in Apple gift cards."
        let shot = Self.render(scam)
        let read = ChainText.documentText(shot)
        XCTAssertFalse(read.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, "OCR read nothing from the pasted screenshot")
        let report = ScamAnalyzer.analyze(read)
        XCTAssertNotEqual(report.verdict, .lowRisk, "a scam screenshot, once read, must not come back low-risk — got \(report.verdict.rawValue) from OCR: \(read)")
    }

    /// Paste TEXT: it goes straight to the analyzer and the link inside it is pulled out and checked.
    func testPastedTextIsAnalyzedWithItsLink() {
        let scam = "You have WON a prize! Claim now at http://amaz0n-rewards.top/win and send a $50 gift card code to confirm."
        let report = ScamAnalyzer.analyze(scam)
        XCTAssertNotEqual(report.verdict, .lowRisk, "obvious scam text must not read as low-risk")
        XCTAssertFalse(report.links.isEmpty, "the pasted link must be extracted and checked")
    }

    /// An everyday message pasted in is not cried wolf over — the real output stays low-risk.
    func testPastedOrdinaryTextStaysCalm() {
        let ordinary = "Hey, running 10 minutes late — see you at the cafe on 5th. Order me a flat white if you get there first!"
        XCTAssertEqual(ScamAnalyzer.analyze(ordinary).verdict, .lowRisk, "an ordinary message must not be flagged")
    }

    /// Draw text into a white image, the way a message screenshot looks, so OCR has something real to read.
    private static func render(_ text: String) -> UIImage {
        let size = CGSize(width: 1100, height: 520)
        let r = UIGraphicsImageRenderer(size: size)
        return r.image { ctx in
            UIColor.white.setFill(); ctx.fill(CGRect(origin: .zero, size: size))
            let style = NSMutableParagraphStyle(); style.lineBreakMode = .byWordWrapping
            let attrs: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 40, weight: .regular),
                                                        .foregroundColor: UIColor.black, .paragraphStyle: style]
            (text as NSString).draw(in: CGRect(x: 30, y: 30, width: 1040, height: 460), withAttributes: attrs)
        }
    }
}

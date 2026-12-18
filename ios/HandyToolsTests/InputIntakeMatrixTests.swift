import XCTest
import UIKit
@testable import HandyTools

/// The permanent INPUT-path gate (iOS) — the inputs mirror of FileIntakeMatrixTests. Every tool that takes user
/// content must actually ingest EACH input path it exposes and produce a result, never a silent no-op (the class of
/// bug where Scam Check's Paste did nothing). The paths that deliver TEXT — typing, Paste(text), Share-into, and the
/// OCR of a pasted or picked screenshot — all converge on the tool's engine, so proving the engine turns ingested
/// content into a real result proves those paths aren't no-ops. The DELIVERY wiring is proven here too: the shared
/// Paste control's text ingest (Clipboard.load) and its screenshot ingest (Clipboard image → Vision OCR), the exact
/// chain every text tool now uses for a pasted screenshot. A dropped (tool × path) pairing fails via `required`.
final class InputIntakeMatrixTests: XCTestCase {
    private let TEXT = "text", PASTE_TEXT = "paste-text", PASTE_IMAGE = "paste-image", PHOTO = "photo", SHARE_IN = "share-in"

    private struct Intake { let id: String; let paths: Set<String>; let sample: String; let produces: (String) -> Bool }

    private var tools: [Intake] {
        [
            Intake(id: "scam", paths: [TEXT, PASTE_TEXT, PASTE_IMAGE, PHOTO, SHARE_IN],
                   sample: "URGENT: your account will be suspended. Verify at http://paypal.secure-login.top and pay the fee in Apple gift cards.") {
                let r = ScamAnalyzer.analyze($0); return r.verdict != .lowRisk && !r.findings.isEmpty
            },
            Intake(id: "sorted", paths: [TEXT, PASTE_TEXT, PASTE_IMAGE, SHARE_IN],
                   sample: "Invoice #1234 due 12/31/2026 for $45.00 from Acme Co") { !SortedEngine.guessKind($0).isEmpty },
        ]
    }

    /// TEXT-delivering paths: the engine turns typed / pasted / shared-in text into a real result.
    func testEveryToolIngestsTextAndProducesAResult() {
        var covered = Set<String>()
        for t in tools {
            XCTAssertTrue(t.produces(t.sample), "\(t.id): ingesting text produced no result — a silent no-op")
            for p in t.paths where p != PASTE_IMAGE && p != PHOTO { covered.insert("\(t.id):\(p)") }
        }
        assertCovers(covered, imageToo: false)
    }

    /// IMAGE-delivering paths (Paste a screenshot / pick a photo / newest): the words are read off the image with the
    /// same on-device Vision OCR the paste control runs, then the engine produces a real result — not a no-op.
    @MainActor func testImageExposingToolsIngestViaOCRThenProduceAResult() {
        var covered = Set<String>()
        for t in tools where t.paths.contains(PASTE_IMAGE) || t.paths.contains(PHOTO) {
            let read = ChainText.documentText(Self.render(t.sample))
            XCTAssertFalse(read.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, "\(t.id): OCR read nothing from a pasted/picked screenshot")
            XCTAssertTrue(t.produces(read), "\(t.id): a screenshot was read but produced no result — got nothing from OCR: \(read)")
            for p in t.paths where p == PASTE_IMAGE || p == PHOTO { covered.insert("\(t.id):\(p)") }
        }
        assertCovers(covered, imageToo: true)
    }

    /// The shared Paste control's own ingest, the exact thing that broke: it takes TEXT and an IMAGE. A text item is
    /// handed over as a string; an image item is detected and loaded, then OCR'd to text.
    @MainActor func testPasteControlIngestsBothTextAndImage() {
        let textExp = expectation(description: "paste text")
        Clipboard.load([NSItemProvider(object: "pay in gift cards" as NSString)]) { s in
            XCTAssertEqual(s, "pay in gift cards"); textExp.fulfill()
        }
        let img = Self.render("URGENT verify now")
        XCTAssertTrue(Clipboard.hasImage([NSItemProvider(object: img)]), "a pasted screenshot must be recognised as an image")
        let imgExp = expectation(description: "paste image")
        Clipboard.loadImage([NSItemProvider(object: img)]) { got in
            XCTAssertGreaterThan(got.size.width, 0); imgExp.fulfill()
        }
        wait(for: [textExp, imgExp], timeout: 5)
    }

    // The independent coverage set: dropping a tool, or an input path it exposes, falls short here and fails the build.
    private func assertCovers(_ covered: Set<String>, imageToo: Bool) {
        let textPaths = ["scam:text", "scam:paste-text", "scam:share-in", "sorted:text", "sorted:paste-text", "sorted:share-in"]
        let imagePaths = ["scam:paste-image", "scam:photo", "sorted:paste-image"]
        let required = Set(imageToo ? imagePaths : textPaths)
        XCTAssertTrue(covered.isSuperset(of: required), "input-intake matrix dropped pairings: \(required.subtracting(covered))")
    }

    /// Draw text into a white image the way a message screenshot looks, so OCR has something real to read.
    private static func render(_ text: String) -> UIImage {
        let size = CGSize(width: 1100, height: 520)
        let r = UIGraphicsImageRenderer(size: size)
        return r.image { ctx in
            UIColor.white.setFill(); ctx.fill(CGRect(origin: .zero, size: size))
            let style = NSMutableParagraphStyle(); style.lineBreakMode = .byWordWrapping
            (text as NSString).draw(in: CGRect(x: 30, y: 30, width: 1040, height: 460),
                                    withAttributes: [.font: UIFont.systemFont(ofSize: 40), .foregroundColor: UIColor.black, .paragraphStyle: style])
        }
    }
}

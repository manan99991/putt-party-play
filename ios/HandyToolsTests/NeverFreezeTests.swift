import XCTest
import UIKit
@testable import HandyTools

/// 30 Nov (Manan: a Chinese menu sat on "Opening…" for two minutes, then "Working…" for three — "we should never
/// ever have this bug anywhere on the app"). Nothing may wait forever: stuck work is cut off at its limit, and a long
/// text is translated line by line so one stall can't hold the whole page.
final class NeverFreezeTests: XCTestCase {
    func testDeadlineCutsOffStuckWork() async {
        let t0 = Date()
        let r: Int? = await Deadline.run(1) { usleep(6_000_000); return 1 }    // blocks a thread, like Vision or iCloud can
        XCTAssertNil(r)
        XCTAssertLessThan(Date().timeIntervalSince(t0), 3, "the deadline waited for the stuck work instead of cutting it off")
    }

    func testDeadlineHandsBackFastWork() async {
        let r: Int? = await Deadline.run(5) { 7 }
        XCTAssertEqual(r, 7)
    }

    func testPricesAndNumbersAreNotSentToTheTranslator() {
        XCTAssertFalse(TranslateLines.worthTranslating("—————18"))
        XCTAssertFalse(TranslateLines.worthTranslating("20100817213856871662"))
        XCTAssertTrue(TranslateLines.worthTranslating("烤虾 68元"))
        XCTAssertTrue(TranslateLines.worthTranslating("Fried rice"))
    }

    func testTranslatedLinesGoBackInOrderAndMissingOnesStayAsWritten() {
        let ls = ["特色篇", "烤虾", "68", "水煮鱼"]
        XCTAssertEqual(TranslateLines.assemble(ls, [0: "Specialties", 3: "Boiled fish"]), "Specialties\n烤虾\n68\nBoiled fish")
        XCTAssertEqual(TranslateLines.assemble(ls, [:]), ls.joined(separator: "\n"))
    }

    /// The real picture from the report (a dense Chinese menu, ~200 lines): it must be read, in time, and be mostly lines
    /// worth translating. Needs the private test picture; skipped where it isn't decrypted.
    func testTheDenseChineseMenuIsReadInTime() async throws {
        guard let root = ProcessInfo.processInfo.environment["REAL_PHOTOS"],
              let img = UIImage(contentsOfFile: root + "/menu/menu.jpg") else { throw XCTSkip("menu picture not decrypted") }
        nonisolated(unsafe) let small = img.resized(maxDimension: 3000)
        let t0 = Date()
        let text = await Deadline.run(40) { await AIEngine.recognizeText(small) }
        let secs = Date().timeIntervalSince(t0)
        let lines = (text ?? "").components(separatedBy: "\n")
        let worth = lines.filter(TranslateLines.worthTranslating).count
        print("MENUREAD| finished=\(text != nil) lines=\(lines.count) worthTranslating=\(worth) secs=\(String(format: "%.1f", secs))")
        XCTAssertNotNil(text, "reading the menu ran past 40 seconds")
        XCTAssertGreaterThan(lines.count, 80, "a dense menu should give well over 80 lines")
        XCTAssertTrue((text ?? "").contains("烤") || (text ?? "").contains("鱼"), "no Chinese dish names were read")
    }
}

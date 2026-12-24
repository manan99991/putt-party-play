import XCTest
import UIKit
@testable import HandyTools

/// Translate: the finished picture is read again, the way round is judged on real sentences, and what's kept is read back from its file.
final class WowPaperTests: XCTestCase {
    private func sign(_ rows: [(String, CGFloat, CGFloat)], back: UIColor, ink: UIColor) -> (UIImage, [DocEngine.OCRLine]) {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; let size = CGSize(width: 1200, height: 900); var lines: [DocEngine.OCRLine] = []
        let img = UIGraphicsImageRenderer(size: size, format: f).image { c in
            back.setFill(); c.fill(CGRect(origin: .zero, size: size))
            for (t, y, s) in rows {
                let a: [NSAttributedString.Key: Any] = [.font: UIFont.boldSystemFont(ofSize: s), .foregroundColor: ink], w = (t as NSString).size(withAttributes: a)
                (t as NSString).draw(at: CGPoint(x: 120, y: y), withAttributes: a)
                lines.append(.init(text: t, box: CGRect(x: 120 / 1200, y: (y + s * 0.2) / 900, width: w.width / 1200, height: s * 0.8 / 900)))
            }
        }
        return (img, lines)
    }

    func testTheTranslationStandsOnThePhotoInPlaceOfTheWords() throws {
        let green = UIColor(red: 0, green: 0.4, blue: 0.2, alpha: 1)
        let (img, lines) = sign([("SALIDA DE EMERGENCIA", 150, 80), ("No bloquear esta puerta", 420, 56), ("durante el horario de visita", 484, 56), ("12,50", 700, 60)], back: green, ink: .white)
        let p = PhotoTranslate.pieces(lines)
        XCTAssertEqual(p.map(\.text), ["SALIDA DE EMERGENCIA", "No bloquear esta puerta durante el horario de visita", "12,50"], "two lines of one sentence belong together")
        let out = PhotoTranslate.draw(img, p, ["EMERGENCY EXIT", "Do not block this door during visiting hours", "12,50"])
        XCTAssertEqual(out.size, img.size)
        let read = DocEngine.text(DocEngine.recognize(out)).uppercased().replacingOccurrences(of: "\n", with: " ")
        XCTAssertTrue(read.contains("EMERGENCY") && read.contains("EXIT") && read.contains("VISITING"), read)
        XCTAssertFalse(read.contains("SALIDA") || read.contains("PUERTA") || read.contains("HORARIO"), "the old words still show: \(read)"); XCTAssertTrue(read.contains("12"), "the price went")
        // Painted in the sign's own green.
        let cg = try XCTUnwrap(out.cgImage), one = try XCTUnwrap(cg.cropping(to: CGRect(x: 118, y: 160, width: 1, height: 1))); var px = [UInt8](repeating: 0, count: 4)
        CGContext(data: &px, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)?.draw(one, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        XCTAssertLessThan(abs(Int(px[1]) - 102), 30, "\(px)"); XCTAssertLessThan(Int(px[0]), 60)
    }

    func testNothingTranslatedLeavesThePhotoAsItWas() throws {
        let (img, lines) = sign([("OPEN", 200, 90)], back: .white, ink: .black), p = PhotoTranslate.pieces(lines)
        XCTAssertEqual(try XCTUnwrap(PhotoTranslate.draw(img, p, [nil]).pngData()), try XCTUnwrap(PhotoTranslate.draw(img, [], []).pngData()))
    }

    func testTheLanguageIsWorkedOutFromTheWords() {
        let all = ["en", "es", "fr", "it", "pt", "de", "ja", "zh", "zh-TW", "hi"]
        func way(_ t: String, _ f: String = "en", _ to: String = "es") -> [String?] { let w = TranslateWay.pick(t, from: f, to: to, offered: all); return [w.from, w.to, w.found] }
        XCTAssertEqual(way("Where is the nearest pharmacy, please?"), ["en", "es", nil])
        XCTAssertEqual(way("¿Dónde está la farmacia más cercana, por favor?"), ["es", "en", "es"], "written in the language they translate into: the other way round")
        XCTAssertEqual(way("Der Zug nach München fährt heute leider nicht"), ["de", "es", "de"])
        XCTAssertEqual(way("駅はどこですか"), ["ja", "es", "ja"])
        XCTAssertEqual(way("OK"), ["en", "es", nil], "too short to tell: as picked"); XCTAssertEqual(way("12.50"), ["en", "es", nil])
        XCTAssertEqual(way("Buongiorno, vorrei un caffè e un cornetto", "it", "en"), ["it", "en", nil])
    }

    @MainActor func testEarlierTranslationsAreKeptAndTheStarredOnesStay() throws {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("kept-\(UUID().uuidString).json"); defer { try? FileManager.default.removeItem(at: u) }
        let h = TranslateHistory(file: u)
        h.add(.init(from: "en", to: "es", text: "Good morning", result: "Buenos días")); h.toggle(h.items[0])
        for i in 0..<(TranslateHistory.most + 5) { h.add(.init(from: "en", to: "es", text: "line \(i)", result: "línea \(i)")) }
        h.add(.init(from: "en", to: "es", text: "Good morning", result: "Buenos días"))
        let back = TranslateHistory(file: u)
        XCTAssertEqual(back.items.count, TranslateHistory.most + 1); XCTAssertEqual(back.items.first?.text, "Good morning"); XCTAssertEqual(back.items.first?.star, true, "its star went")
        XCTAssertEqual(back.found("días").count, 1); XCTAssertEqual(back.found("").first?.star, true)
    }
}

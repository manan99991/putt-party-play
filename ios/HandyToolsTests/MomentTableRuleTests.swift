import XCTest
import Foundation
#if canImport(CoreGraphics)
import CoreGraphics
#endif
@testable import HandyTools

/// The plain rules behind "Pick a moment" (MomentPick) and the table finder (TableShape). No Apple framework needed, so they also run
/// on Linux in the engine lab; the films and pictures read by the phone are in MomentPickTests and TableFinderTests.
final class MomentTableRuleTests: XCTestCase {
    private func frame(_ t: Double, crisp: Double = 0.45, luma: Double = 120, faces: Int = 0, smile: Double? = nil, eyes: Double? = nil, loud: Double = 0.01, thumb: UInt8 = 100) -> MomentPick.Frame {
        var f = MomentPick.Frame(t: t, crisp: crisp, luma: luma, faces: faces, smile: smile, eyesOpen: eyes, loud: loud)
        f.thumb = [UInt8](repeating: thumb, count: 16); return f
    }

    func testASharpSmileWithOpenEyesBeatsClosedEyesABlurAndAFade() {
        let f = [frame(0.2, luma: 10, faces: 1, smile: 1, eyes: 1, thumb: 10),                 // a fade
                 frame(1.0, faces: 1, smile: 0, eyes: 0, thumb: 60),                            // eyes shut
                 frame(2.0, crisp: 0.12, faces: 1, smile: 1, eyes: 1, thumb: 120),              // the smile, blurred
                 frame(3.0, faces: 1, smile: 1, eyes: 1, thumb: 180),                           // the smile, sharp
                 frame(4.0, faces: 1, smile: 0, eyes: 1, thumb: 240)]
        let m = MomentPick.pick(f, length: 5)
        XCTAssertEqual(m.first?.t, 3.0); XCTAssertEqual(m.first?.why, "Big smile · Eyes open")
        XCTAssertFalse(m.contains { $0.t == 0.2 || $0.t == 2.0 }, "a fade or a blur is never offered: \(m)")
    }

    func testWithoutPeopleTheActionAndTheLoudestInstantWin() {
        var f = (0..<20).map { frame(Double($0) * 0.25, thumb: 100) }
        for i in 9...10 { f[i].thumb = [UInt8](repeating: UInt8(100 + 60 * (i - 8)), count: 16); f[i].loud = 0.5 }
        let m = MomentPick.pick(MomentPick.withMotion(f), length: 5)
        XCTAssertTrue([2.25, 2.5].contains(m.first?.t ?? -1), "\(m)")
        XCTAssertTrue(m.first?.why.contains("Loudest moment") == true || m.first?.why.contains("Most action") == true, m.first?.why ?? "")
    }

    func testTheOthersOfferedAreApartDifferentAndWorthALook() {
        // Split up: as one expression the compiler gave up type-checking it on the mini (quick look 51869037792).
        let f = (0..<20).map { (i: Int) in
            let smiling: Bool = i < 4 || (i > 12 && i < 15)
            let thumb: UInt8 = i < 10 ? 50 : 200
            return frame(Double(i) * 0.25, faces: 1, smile: smiling ? 1.0 : 0.0, eyes: 1, thumb: thumb)
        }
        let m = MomentPick.pick(f, length: 5)
        XCTAssertGreaterThanOrEqual(m.count, 2)
        for a in m { for b in m where a != b { XCTAssertGreaterThanOrEqual(abs(a.t - b.t), 0.5) } }
        XCTAssertTrue(m.allSatisfy { $0.score >= 0.55 * m[0].score })
    }

    func testCrispnessTellsABlurFromASharpPictureWhateverItShows() {
        let w = 64, h = 64
        var seed: UInt32 = 7
        let sharp = (0..<(w * h)).map { _ in seed = seed &* 1664525 &+ 1013904223; return UInt8(truncatingIfNeeded: seed >> 24) }
        var blur = sharp
        for _ in 0..<3 { blur = (0..<(w * h)).map { i in let x = i % w, y = i / w; var s = 0, n = 0
            for dy in -2...2 { for dx in -2...2 { let xx = x + dx, yy = y + dy; if xx >= 0, xx < w, yy >= 0, yy < h { s += Int(blur[yy * w + xx]); n += 1 } } }; return UInt8(s / n) } }
        XCTAssertGreaterThan(MomentPick.crispness(sharp, w: w, h: h), 0.6)
        XCTAssertLessThan(MomentPick.crispness(blur, w: w, h: h), 0.3)
        XCTAssertEqual(MomentPick.sampleTimes(length: 10).count, 40); XCTAssertEqual(MomentPick.sampleTimes(length: 2).count, 16)
    }

    private func box(_ x: Double, _ y: Double, _ w: Double = 0.12, _ h: Double = 0.025) -> CGRect { CGRect(x: x, y: y, width: w, height: h) }

    func testRowsAndColumnsAreATableAndALetterOrAReceiptIsNot() {
        // Five rows of four columns.
        let grid = (0..<6).flatMap { r in [0.08, 0.32, 0.55, 0.78].map { box($0, 0.1 + Double(r) * 0.06) } }
        XCTAssertEqual(TableShape.layoutScore(grid), 1, accuracy: 0.01)
        // A letter: one long piece per line.
        let letter = (0..<14).map { box(0.08, 0.1 + Double($0) * 0.05, 0.8) }
        XCTAssertEqual(TableShape.layoutScore(letter), 0)
        // A receipt: a name and a price on each line — two columns is every receipt, never a table on its own.
        let receipt = (0..<8).flatMap { r in [box(0.1, 0.1 + Double(r) * 0.05, 0.3), box(0.7, 0.1 + Double(r) * 0.05, 0.1)] }
        XCTAssertLessThan(TableShape.layoutScore(receipt), 0.6)
        // The same table photographed at an angle (6% lean): still a table.
        let a = atan(0.06)
        let leaning = grid.map { r -> CGRect in let cx = Double(r.midX) - 0.5, cy = Double(r.midY) - 0.5, w = Double(r.width), h = Double(r.height)
            return CGRect(x: cx * cos(a) - cy * sin(a) + 0.5 - w / 2, y: cx * sin(a) + cy * cos(a) + 0.5 - h / 2, width: w, height: h) }
        XCTAssertEqual(TableShape.lean(leaning), 0.06, accuracy: 0.012)
        XCTAssertEqual(TableShape.layoutScore(leaning), 1, accuracy: 0.01)
    }

    func testRuledLinesAreFoundButAnEdgeIsNot() {
        let w = 120, h = 90
        var px = [UInt8](repeating: 240, count: w * h)
        for y in [10, 30, 50, 70] { for x in 5..<115 { px[y * w + x] = 60 } }
        for x in [5, 60, 114] { for y in 10...70 { px[y * w + x] = 60 } }
        XCTAssertEqual(TableShape.ruledLines(px, w: w, h: h), TableShape.Lines(across: 4, down: 3))
        XCTAssertEqual(TableShape.gridScore(TableShape.ruledLines(px, w: w, h: h)), 1)
        // A horizon: light above, dark below. An edge, not a line.
        let sky = (0..<(w * h)).map { i in UInt8(i / w < 45 ? 220 : 70) }
        XCTAssertEqual(TableShape.ruledLines(sky, w: w, h: h), TableShape.Lines(across: 0, down: 0))
        // Lines with no writing on them (tiles) are not a table.
        XCTAssertEqual(TableShape.score(boxes: [], lines: TableShape.Lines(across: 6, down: 6)), 0)
    }

}

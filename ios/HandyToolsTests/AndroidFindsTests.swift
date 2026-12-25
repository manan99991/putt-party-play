import XCTest
@testable import HandyTools

/// Three faults Android's testers found (23 Dec), looked for here.
final class AndroidFindsTests: XCTestCase {
    /// A plucked string as a phone hears it: the low tone itself is weak, its overtones carry it.
    private func string(_ hz: Double, low: Double = 0.15) -> [Float] {
        (0..<4800).map { i in let t = Double(i) / 48_000; return Float(0.2 * (low * sin(2 * .pi * hz * t) + sin(4 * .pi * hz * t + 0.4) + 0.7 * sin(6 * .pi * hz * t + 1.1) + 0.4 * sin(8 * .pi * hz * t + 2))) }
    }
    func testTheTunerHearsABass() throws {
        for (name, hz) in [("five-string B", 30.87), ("dropped D", 36.71), ("bass E", 41.2), ("bass A", 55.0), ("guitar E", 82.41), ("guitar high E", 329.63), ("violin E", 659.26)] {
            for low in [0.1, 1.0] {
                let r = try XCTUnwrap(Pitch.detect(string(hz, low: low), sampleRate: 48_000), "\(name) isn't heard")
                XCTAssertLessThan(abs(1200 * log2(r.hz / hz)), 6, "\(name): heard \(r.hz)")
            }
        }
    }

    /// Nothing of a number shows beside its black box, whatever the size of the print.
    func testNoEdgeOfANumberShowsBesideItsBox() throws {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        for size in [22.0, 34, 60] as [CGFloat] { for number in ["4111 1111 1111 1111", "712-555-0199", "GB29 NWBK 6016 1331 9268 19"] {
            let at = CGPoint(x: 240, y: 300), font = UIFont.systemFont(ofSize: size, weight: .medium), wide = (number as NSString).size(withAttributes: [.font: font])
            let page = UIGraphicsImageRenderer(size: CGSize(width: 1400, height: 700), format: f).image { c in
                UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 1400, height: 700))
                (number as NSString).draw(at: at, withAttributes: [.font: font, .foregroundColor: UIColor.black])
            }
            for (tool, rects) in [("Redact", RedactFinder.find(page)), ("Scrubber", Scrubber.detect(page).text.filter(\.personal).map(\.rect))] {
                XCTAssertFalse(rects.isEmpty, "\(tool): \(number) at \(size) wasn't found")
                // Painted green, so what is left of the ink can be told from the box.
                let left = UIGraphicsImageRenderer(size: page.size, format: f).image { c in page.draw(at: .zero); UIColor.white.setFill(); for r in rects { c.fill(CGRect(x: r.minX * 1400, y: r.minY * 700, width: r.width * 1400, height: r.height * 700)) } }
                let px = try XCTUnwrap(GrayPixels.read(XCTUnwrap(left.cgImage), w: 1400, h: 700)); var ink = 0, first = -1
                for y in Int(at.y)..<Int(at.y + wide.height) { for x in Int(at.x) - 10..<Int(at.x + wide.width) + 10 where px[y * 1400 + x] < 150 { ink += 1; if first < 0 { first = x } } }
                XCTAssertEqual(ink, 0, "\(tool): \(ink) dots of \(number) at \(size) still show, from \(first)")
            }
        } }
    }

    /// A reader that says nothing until the sound has ended, and one that firms up its last words after Stop.
    func testWordsThatComeAfterStopAreKept() {
        var a = HeardWords(); a.stop(); XCTAssertEqual(a.committed, []); a.finished("buy milk and call the bank"); a.closed(); XCTAssertEqual(a.committed, ["buy milk and call the bank"])
        var b = HeardWords(); b.finished("First part."); b.live = "second part is al"; b.stop(); XCTAssertEqual(b.committed, ["First part.", "second part is al"], "kept at once")
        b.finished("Second part is almost done."); b.finished("And a third."); b.closed(); XCTAssertEqual(b.committed, ["First part.", "Second part is almost done.", "And a third."]); XCTAssertEqual(b.live, "")
        var c = HeardWords(); c.live = "the whole long sentence I said"; c.stop(); c.finished("said"); c.closed(); XCTAssertEqual(c.committed, ["the whole long sentence I said"], "a shorter ending takes nothing away")
        // What was still changing at Stop held three sentences; they come back one by one and aren't said twice.
        var e = HeardWords(); e.live = "one thing two things three things"; e.stop(); for s in ["One thing.", "Two things.", "Three things."] { e.finished(s) }; e.closed(); XCTAssertEqual(e.committed, ["One thing.", "Two things.", "Three things."])
        var d = HeardWords(); d.live = "hello there"; d.stop(); d.closed(); d.live = "again"; d.commit(); XCTAssertEqual(d.committed, ["hello there", "again"])
    }
}

import XCTest
@testable import HandyTools

/// A comic is one job with one look: every panel comes back in order, upright, in its photo's colours, and never half
/// Apple's cartoon and half comic ink.
final class ComicPanelsTests: XCTestCase {
    private func photo(_ c: UIColor, _ size: CGSize = CGSize(width: 300, height: 400)) -> UIImage {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        return UIGraphicsImageRenderer(size: size, format: f).image { x in
            c.setFill(); x.fill(CGRect(origin: .zero, size: size)); UIColor.white.setFill(); x.fill(CGRect(x: 0, y: 0, width: size.width, height: size.height / 4))
        }
    }
    private func mean(_ img: UIImage, _ r: CGRect) -> (Int, Int, Int) {
        let cg = img.cgImage!, box = CGRect(x: r.minX * CGFloat(cg.width), y: r.minY * CGFloat(cg.height), width: r.width * CGFloat(cg.width), height: r.height * CGFloat(cg.height))
        var px = [UInt8](repeating: 0, count: 4)
        let c = CGContext(data: &px, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
        c.interpolationQuality = .medium; c.draw(cg.cropping(to: box)!, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        return (Int(px[0]), Int(px[1]), Int(px[2]))
    }

    func testFourPhotosBecomeFourPanelsInOrderUpright() async throws {
        let turned = UIImage(cgImage: photo(.blue).cgImage!, scale: 1, orientation: .down)     // saved upside down with its note
        let photos = [photo(.red), photo(.green), turned, photo(.orange)]
        let lock = NSLock(); var seen: [Double] = []
        let made = await ComicPanels.draw(photos, artist: nil) { p in lock.lock(); seen.append(p); lock.unlock() }
        let strip = try XCTUnwrap(made)
        XCTAssertEqual(strip.panels.count, 4); XCTAssertFalse(strip.cartoon)
        XCTAssertEqual(seen, seen.sorted()); XCTAssertEqual(try XCTUnwrap(seen.last), 1, accuracy: 0.001)
        let low = CGRect(x: 0.2, y: 0.5, width: 0.6, height: 0.3), top = CGRect(x: 0.2, y: 0.05, width: 0.6, height: 0.1)
        let r = mean(strip.panels[0], low), g = mean(strip.panels[1], low), b = mean(strip.panels[2], top)
        XCTAssertGreaterThan(r.0, r.1 + 60); XCTAssertGreaterThan(g.1, g.0 + 60)
        XCTAssertGreaterThan(b.2, b.0 + 60, "the upside-down photo wasn't turned")
        XCTAssertEqual(strip.panels[0].size.width / strip.panels[0].size.height, 0.75, accuracy: 0.02)
    }

    func testAStripIsNeverHalfCartoonHalfInk() async throws {
        let marker = photo(.magenta, CGSize(width: 64, height: 64))
        var asked = 0
        let mixed = await ComicPanels.draw([photo(.red), photo(.green), photo(.blue)], artist: { _, _ in asked += 1; return asked == 1 ? marker : nil })
        XCTAssertEqual(mixed?.cartoon, false); XCTAssertEqual(asked, 2, "kept asking after it couldn't draw one")
        XCTAssertFalse(try XCTUnwrap(mixed).panels.contains { $0 === marker })
        let whole = await ComicPanels.draw([photo(.red), photo(.green)], artist: { _, _ in marker })
        XCTAssertEqual(whole?.cartoon, true); XCTAssertEqual(whole?.panels.count, 2)
    }

    func testTheFourShotsDifferAndHoldTheFace() {
        let size = CGSize(width: 1200, height: 1600), all = CGRect(origin: .zero, size: size)
        for face in [CGRect(x: 500, y: 300, width: 220, height: 260), CGRect(x: 10, y: 20, width: 500, height: 600), CGRect(x: 1080, y: 1450, width: 110, height: 140), nil] {
            let f = ComicPanels.frames(size: size, face: face)
            XCTAssertEqual(f.count, 4); XCTAssertEqual(Set(f.map { "\($0)" }).count, 4)
            for r in f { XCTAssertTrue(all.contains(r), "\(r)"); XCTAssertEqual(r.width / r.height, 0.75, accuracy: 0.03) }
            if let face { XCTAssertTrue(f[2].contains(face), "the close-up cuts the face: \(f[2]) \(face)") }
        }
    }
}

import XCTest
import UIKit
@testable import HandyTools

final class ScrubberStyleTests: XCTestCase {
    /// A bright striped picture, so any style that is not a black bar shows colour inside the box.
    private func photo() -> UIImage {
        UIGraphicsImageRenderer(size: CGSize(width: 200, height: 200)).image { c in
            for i in 0..<20 { (i % 2 == 0 ? UIColor.orange : UIColor.cyan).setFill(); c.fill(CGRect(x: i * 10, y: 0, width: 10, height: 200)) }
        }
    }
    private func pixels(_ img: UIImage, _ r: CGRect) -> [(Int, Int, Int)] {
        let cg = img.cgImage!, w = cg.width, h = cg.height
        var px = [UInt8](repeating: 0, count: w * h * 4)
        let ctx = CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        var out: [(Int, Int, Int)] = []
        for y in Int(r.minY * CGFloat(h))..<Int(r.maxY * CGFloat(h)) { for x in Int(r.minX * CGFloat(w))..<Int(r.maxX * CGFloat(w)) {
            let i = (y * w + x) * 4; out.append((Int(px[i]), Int(px[i + 1]), Int(px[i + 2]))) } }
        return out
    }
    private let face = CGRect(x: 0.3, y: 0.3, width: 0.4, height: 0.4)

    func testBlockIsBlack() {
        let out = Scrubber.redacted(photo(), rects: [face], style: .block, emoji: "😎", maxSide: nil)
        let inner = pixels(out, face.insetBy(dx: 0.05, dy: 0.05))
        XCTAssertTrue(inner.allSatisfy { $0.0 < 8 && $0.1 < 8 && $0.2 < 8 })
    }

    func testPixelateKeepsColourButNotTheDetail() {
        let before = pixels(photo(), face.insetBy(dx: 0.05, dy: 0.05))
        let out = Scrubber.redacted(photo(), rects: [face], style: .pixelate, emoji: "😎", maxSide: nil)
        let inner = pixels(out, face.insetBy(dx: 0.05, dy: 0.05))
        XCTAssertFalse(inner.allSatisfy { $0.0 < 8 && $0.1 < 8 && $0.2 < 8 }, "pixelate is a mosaic, not a black bar")
        XCTAssertNotEqual(inner.map { "\($0)" }, before.map { "\($0)" }, "the detail underneath is changed")
    }

    func testEmojiLandsOnTheFace() {
        let a = Scrubber.redacted(photo(), rects: [face], style: .emoji, emoji: "😎", maxSide: nil)
        let b = Scrubber.redacted(photo(), rects: [face], style: .block, emoji: "😎", maxSide: nil)
        let inner = face.insetBy(dx: 0.08, dy: 0.08)
        let coloured = pixels(a, inner).filter { max($0.0, $0.1, $0.2) > 60 }.count
        XCTAssertGreaterThan(coloured, 200, "an emoji is drawn over the face, not a bare black box")
        XCTAssertNotEqual(pixels(a, inner).map { "\($0)" }, pixels(b, inner).map { "\($0)" })
        // And nothing outside the box changes.
        let outside = CGRect(x: 0.05, y: 0.05, width: 0.15, height: 0.15)
        XCTAssertEqual(pixels(a, outside).map { "\($0)" }, pixels(photo(), outside).map { "\($0)" })
    }

    func testPreviewMatchesTheSavedCopy() throws {
        let saved = try XCTUnwrap(UIImage(data: try XCTUnwrap(Scrubber.render(photo(), rects: [face], style: .emoji, emoji: "🌸"))))
        let shown = Scrubber.redacted(photo(), rects: [face], style: .emoji, emoji: "🌸", maxSide: 100)
        XCTAssertEqual(shown.size.width, 100)
        let src = photo()
        XCTAssertEqual(saved.size.width * saved.scale, src.size.width * src.scale, accuracy: 1, "the saved copy keeps the photo's full size")
    }
}

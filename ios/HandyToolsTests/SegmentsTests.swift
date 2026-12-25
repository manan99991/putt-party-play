import XCTest
import SwiftUI
@testable import HandyTools

/// The picked choice's words can be read, in every theme: judged on the drawn pixels, not on the colours it was asked for.
@MainActor final class SegmentsTests: XCTestCase {
    private func lum(_ r: Double, _ g: Double, _ b: Double) -> Double {
        func c(_ v: Double) -> Double { v <= 0.03928 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4) }
        return 0.2126 * c(r) + 0.7152 * c(g) + 0.0722 * c(b)
    }

    func testThePickedChoiceCanBeReadInEveryTheme() throws {
        let was = ActiveTheme.shared.theme; defer { ActiveTheme.shared.theme = was }
        for theme in TenzyTheme.allCases {
            ActiveTheme.shared.theme = theme
            for picked in 0..<3 {
                let view = Segments("Kind", selection: .constant(picked)) { ForEach(0..<3, id: \.self) { Text("MMMMM").tag($0) } }
                    .frame(width: 330).padding(6).background(HandyColor.bg)
                let r = ImageRenderer(content: view); r.scale = 2
                let cg = try XCTUnwrap(r.cgImage)
                var px = [UInt8](repeating: 0, count: cg.width * cg.height * 4)
                let ctx = CGContext(data: &px, width: cg.width, height: cg.height, bitsPerComponent: 8, bytesPerRow: cg.width * 4,
                                    space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
                ctx.draw(cg, in: CGRect(x: 0, y: 0, width: cg.width, height: cg.height))
                for cell in 0..<3 {
                    // The middle band of each choice: its darkest and lightest pixels are its words and what's behind them.
                    let w = cg.width / 3; var lo = 1.0, hi = 0.0
                    for y in (cg.height * 2 / 5)..<(cg.height * 3 / 5) { for x in (cell * w + w / 4)..<(cell * w + w * 3 / 4) {
                        let o = (y * cg.width + x) * 4
                        let l = lum(Double(px[o]) / 255, Double(px[o + 1]) / 255, Double(px[o + 2]) / 255); lo = min(lo, l); hi = max(hi, l)
                    } }
                    XCTAssertGreaterThan((hi + 0.05) / (lo + 0.05), 3, "\(theme) picked \(picked): choice \(cell) can't be read")
                }
            }
        }
    }
}

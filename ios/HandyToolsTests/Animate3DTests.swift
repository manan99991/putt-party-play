import XCTest
import AVFoundation
@testable import HandyTools

/// Animate's real 3D styles (6 Dec): each renders a real video, frames that aren't blank, and — on the Mac check — the
/// videos and a few stills are kept so a person can look at them before they ship.
final class Animate3DTests: XCTestCase {
    /// Eight different, easy-to-tell-apart pictures: a sky, a sun, hills, and a big number.
    private func photos(_ n: Int, size: CGSize = CGSize(width: 900, height: 1200)) -> [UIImage] {
        let skies: [(UIColor, UIColor)] = [(.systemTeal, .systemBlue), (.systemOrange, .systemPink), (.systemYellow, .systemRed),
                                           (.systemMint, .systemGreen), (.systemPurple, .systemIndigo), (.systemCyan, .systemTeal)]
        return (0..<n).map { i in
            UIGraphicsImageRenderer(size: size).image { c in
                let (a, b) = skies[i % skies.count]
                let g = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: [a.cgColor, b.cgColor] as CFArray, locations: [0, 1])!
                c.cgContext.drawLinearGradient(g, start: .zero, end: CGPoint(x: 0, y: size.height), options: [])
                UIColor(white: 1, alpha: 0.9).setFill()
                c.cgContext.fillEllipse(in: CGRect(x: size.width * 0.6, y: size.height * 0.12, width: 160, height: 160))
                UIColor(red: 0.1, green: 0.35, blue: 0.2, alpha: 1).setFill()
                c.cgContext.fillEllipse(in: CGRect(x: -200, y: size.height * 0.62, width: size.width + 400, height: size.height))
                let t = "\(i + 1)" as NSString
                t.draw(at: CGPoint(x: size.width * 0.12, y: size.height * 0.3),
                       withAttributes: [.font: UIFont.systemFont(ofSize: 360, weight: .black), .foregroundColor: UIColor.white])
            }
        }
    }

    /// Where a person can see the renders: the Mac check publishes this folder (simulator only; elsewhere, nowhere).
    private var keep: URL? {
        guard let home = ProcessInfo.processInfo.environment["SIMULATOR_HOST_HOME"] else { return nil }
        let u = URL(fileURLWithPath: home).appendingPathComponent("tenzy-renders")
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }

    private func check(_ style: Animate.Style, count: Int, format: String) async throws {
        var s = Animate.Settings(); s.style = style; s.format = VideoFormat.preset(format) ?? VideoFormat.presets[0]
        let imgs = photos(count)
        // Stills through the same painter: the scene is really drawn (not one flat colour) at several moments.
        var sheet: [UIImage] = []
        for f in stride(from: 0.05, through: 0.95, by: 0.15) {
            let still = try XCTUnwrap(Animate.still(imgs, settings: s, at: f, scale: 0.5), "\(style) drew no frame at \(f)")
            XCTAssertGreaterThan(spread(still), 12, "\(style) frame at \(f) is nearly one flat colour")
            sheet.append(still)
        }
        let started = Date()
        let made = await Animate.render(imgs, settings: s, scale: 1)
        let url = try XCTUnwrap(made, "\(style) made no video")
        let secs = try await AVURLAsset(url: url).load(.duration).seconds
        XCTAssertGreaterThan(secs, 2, "\(style) video is too short")
        print("RENDER|\(style.rawValue)|\(String(format: "%.1f", secs)) s of video in \(String(format: "%.1f", Date().timeIntervalSince(started))) s")
        if let keep {
            try? FileManager.default.removeItem(at: keep.appendingPathComponent("\(style.rawValue).mp4"))
            try FileManager.default.copyItem(at: url, to: keep.appendingPathComponent("\(style.rawValue).mp4"))
            for (i, im) in sheet.enumerated() { try im.jpegData(compressionQuality: 0.85)?.write(to: keep.appendingPathComponent("\(style.rawValue)-\(i).jpg")) }
        }
    }

    /// How varied a picture is: the spread of its pixel brightness (0 = one flat colour).
    private func spread(_ img: UIImage) -> Double {
        guard let cg = img.cgImage else { return 0 }
        let w = 32, h = 32
        var px = [UInt8](repeating: 0, count: w * h)
        let ctx = CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: 0)!
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        let m = px.reduce(0.0) { $0 + Double($1) } / Double(px.count)
        return sqrt(px.reduce(0.0) { $0 + pow(Double($1) - m, 2) } / Double(px.count))
    }

    func testTheCubeIsARealTurning3DBlock() async throws { try await check(.cube, count: 6, format: "portrait") }
    func testTheFlipbookIsARealStackOfPagesTurning() async throws { try await check(.flipbook, count: 8, format: "portrait") }
    func testTheCardFlipIsARealCardTurningOver() async throws { try await check(.cardFlip, count: 4, format: "portrait") }
    func testTheDoorsReallySwingOpen() async throws { try await check(.doors, count: 4, format: "portrait") }
    func testTheCarouselIsARealRingOfPhotos() async throws { try await check(.carousel, count: 6, format: "portrait") }
    func testThePolaroidsDropOntoARealTable() async throws { try await check(.polaroid, count: 5, format: "portrait") }
    func testThePageTurnIsARealAlbum() async throws { try await check(.pageTurn, count: 5, format: "portrait") }
    func testTheShatterBreaksIntoRealShards() async throws { try await check(.shatter, count: 4, format: "portrait") }
    func testTheFilmStripIsARealCurvedStrip() async throws { try await check(.filmStrip, count: 5, format: "portrait") }
    func testTheFoldIsARealAccordion() async throws { try await check(.fold, count: 4, format: "portrait") }
    func testPixelateIsAWallOfTurningTiles() async throws { try await check(.pixelate, count: 4, format: "portrait") }
    func testTheBlindsAreRealSlats() async throws { try await check(.blinds, count: 4, format: "portrait") }
    func testKenBurnsIsA3DPhoto() async throws { try await check(.kenBurns, count: 4, format: "portrait") }
    func testCrossfadeDissolvesThroughDepth() async throws { try await check(.crossfade, count: 4, format: "portrait") }
    func testLightLeakBurnsAcross() async throws { try await check(.lightLeak, count: 4, format: "portrait") }
    func testWhooshFliesDownATunnel() async throws { try await check(.whoosh, count: 4, format: "portrait") }
    func testBeatZoomPunchesThrough() async throws { try await check(.zoomPulse, count: 4, format: "portrait") }
    func testSlidePushesCardsAcrossAStage() async throws { try await check(.slide, count: 4, format: "portrait") }
    func testRippleIsRealWater() async throws { try await check(.ripple, count: 4, format: "portrait") }
    func testSwirlIsAVortex() async throws { try await check(.swirl, count: 4, format: "portrait") }
    func testIrisOpensWithAGlowingRim() async throws { try await check(.iris, count: 4, format: "portrait") }
    func testHeartOpensWithAGlowingRim() async throws { try await check(.heart, count: 4, format: "portrait") }
    func testDustCrumblesIntoSpecks() async throws { try await check(.dust, count: 4, format: "portrait") }
    func testGlitchTearsIntoSlices() async throws { try await check(.glitch, count: 4, format: "portrait") }
    func testScannerIsARealFlatbed() async throws { try await check(.copyMachine, count: 4, format: "portrait") }
}

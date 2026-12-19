import XCTest
import CoreImage
import UIKit
@testable import HandyTools

/// Put me in a scene/place (Engines/StageFX.swift). Proves every scene really composites the clip onto its panel — the
/// on-device mirror of tools/effects-ref/test_effects.py's stage checks. Each scene is drawn from shapes on the phone,
/// so there is no real media here.
final class StageFXTests: XCTestCase {
    private func render(_ img: CIImage, _ size: CGSize) -> [UInt8] {
        let w = Int(size.width), h = Int(size.height)
        guard let cg = VideoFX.context.createCGImage(img, from: CGRect(origin: .zero, size: size)) else { return [] }
        var data = [UInt8](repeating: 0, count: w * h * 4)
        let ctx = CGContext(data: &data, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
        ctx?.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        return data
    }

    /// The list is sane: billboard first, no repeats, and the choice list offers "None" plus every scene.
    func testSceneListIsConsistent() {
        let ids = StageFX.scenes.map(\.id)
        XCTAssertEqual(ids.first, "billboard")
        XCTAssertEqual(Set(ids).count, ids.count, "a scene is listed twice")
        XCTAssertGreaterThanOrEqual(ids.count, 10, "the full set of scenes should be there")
        XCTAssertEqual(VideoFX.stages.first?.id, "none")
        XCTAssertEqual(VideoFX.stages.count, StageFX.scenes.count + 1)
        for s in StageFX.scenes { XCTAssertFalse(s.name.isEmpty); XCTAssertFalse(s.emoji.isEmpty) }
    }

    /// Every scene, on a portrait AND a landscape clip: the output keeps the clip's size, and a bright clip lands a
    /// genuinely different, sizeable area than a dark one — i.e. the clip is really on the panel, not lost.
    func testEverySceneCompositesTheClip() {
        for size in [CGSize(width: 240, height: 426), CGSize(width: 426, height: 240)] {
            let rect = CGRect(origin: .zero, size: size)
            let white = CIImage(color: CIColor(red: 1, green: 1, blue: 1)).cropped(to: rect)
            let black = CIImage(color: CIColor(red: 0, green: 0, blue: 0)).cropped(to: rect)
            for id in StageFX.scenes.map(\.id) {
                let a = StageFX.wrap(id, white, t: 0.5, size: size)
                let b = StageFX.wrap(id, black, t: 0.5, size: size)
                XCTAssertEqual(a.extent.width, size.width, accuracy: 1.5, "\(id): wrong width")
                XCTAssertEqual(a.extent.height, size.height, accuracy: 1.5, "\(id): wrong height")
                let pa = render(a, size), pb = render(b, size)
                XCTAssertFalse(pa.isEmpty, "\(id): did not render")
                var changed = 0
                for i in stride(from: 0, to: pa.count, by: 4) {
                    let d = abs(Int(pa[i]) - Int(pb[i])) + abs(Int(pa[i + 1]) - Int(pb[i + 1])) + abs(Int(pa[i + 2]) - Int(pb[i + 2]))
                    if d > 40 { changed += 1 }
                }
                let frac = Double(changed) / Double(max(1, pa.count / 4))
                // The panel is a real part of the frame — at least ~8% of pixels follow the clip.
                XCTAssertGreaterThan(frac, 0.08, "\(id) \(Int(size.width))x\(Int(size.height)): clip barely lands (\(Int(frac * 100))%)")
            }
        }
    }

    /// The scene animates: for the hologram its moving scan-lines change the frame over time; the clip playing changes
    /// every scene. Different clip content must give a different panel.
    func testSceneReactsToTheClip() {
        let size = CGSize(width: 240, height: 426), rect = CGRect(origin: .zero, size: size)
        let red = CIImage(color: CIColor(red: 1, green: 0.1, blue: 0.1)).cropped(to: rect)
        let blue = CIImage(color: CIColor(red: 0.1, green: 0.2, blue: 1)).cropped(to: rect)
        for id in StageFX.scenes.map(\.id) {
            let r = render(StageFX.wrap(id, red, t: 0.3, size: size), size)
            let b = render(StageFX.wrap(id, blue, t: 0.3, size: size), size)
            var diff = 0
            for i in stride(from: 0, to: r.count, by: 4) where abs(Int(r[i]) - Int(b[i])) + abs(Int(r[i + 2]) - Int(b[i + 2])) > 50 { diff += 1 }
            XCTAssertGreaterThan(diff, 0, "\(id): panel ignores the clip's content")
        }
    }
}

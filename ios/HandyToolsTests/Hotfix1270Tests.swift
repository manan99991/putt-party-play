import XCTest
import AVFoundation
import CoreImage
import PDFKit
import simd
@testable import HandyTools

/// The four faults 1.2.70 is for: a private number left readable in a "clean" video, long exposures saved white, a colour check that
/// called a colour-blind person typical, and a long accident account cut off at the end of page one.
final class Hotfix1270Tests: XCTestCase {
    private func words(_ img: UIImage) -> String { DocEngine.recognize(img).map(\.text).joined(separator: " ") }
    private func digits(_ s: String) -> String { s.filter(\.isNumber) }
    private func card(_ lines: [String]) -> UIImage {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; let size = CGSize(width: 1280, height: 720)
        return UIGraphicsImageRenderer(size: size, format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: size))
            for (i, l) in lines.enumerated() { (l as NSString).draw(at: CGPoint(x: 80, y: 80 + CGFloat(i) * 100), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 50), .foregroundColor: UIColor.black]) }
        }
    }
    private func frames(_ url: URL, _ times: [Double]) async throws -> [UIImage] {
        let g = AVAssetImageGenerator(asset: AVURLAsset(url: url)); g.appliesPreferredTrackTransform = true
        g.requestedTimeToleranceBefore = .zero; g.requestedTimeToleranceAfter = CMTime(value: 1, timescale: 10)
        var out: [UIImage] = []
        for t in times { out.append(UIImage(cgImage: try await g.image(at: CMTime(seconds: t, preferredTimescale: 600)).image)) }
        return out
    }

    func testAScrubbedVideoHidesTheNumberInEveryPart() async throws {
        let clip = await BeatReel.clip(from: card(["      Garden party on Sunday", "      Call 312 555 0199"])), made = try XCTUnwrap(clip)
        let seconds = try await AVURLAsset(url: made).load(.duration).seconds, times = [0.1] + stride(from: 0.3, to: seconds - 0.1, by: 0.3)
        let before = try await frames(made, times)
        XCTAssertTrue(digits(words(before[0])).contains("3125550199"), "the test's own video has to show the number")
        let scrubbed = await Scrubber.scrubVideo(made), out = try XCTUnwrap(scrubbed), asset = AVURLAsset(url: out)
        let after = try await asset.load(.duration).seconds; XCTAssertEqual(after, seconds, accuracy: 0.2)
        for (i, f) in try await frames(out, times).enumerated() {
            let w = words(f); XCTAssertFalse(digits(w).contains("5550199"), "readable at \(times[i]) s: \(w)")
            if words(before[i]).lowercased().contains("garden") { XCTAssertTrue(w.lowercased().contains("garden"), "\(times[i]) s lost what wasn't private: \(w)") }
        }
    }

    @MainActor func testALongExposureIsNotWhite() throws {
        let cam = ProCameraController(), box = CGRect(x: 0, y: 0, width: 320, height: 160)
        cam.beginLongExposure(frames: 8)
        for i in 0..<8 {
            let back = CIImage(color: CIColor(red: 0.5, green: 0.5, blue: 0.5)).cropped(to: box)
            cam.average(CIImage(color: CIColor(red: 1, green: 1, blue: 1)).cropped(to: CGRect(x: i * 40, y: 60, width: 40, height: 40)).composited(over: back))
        }
        let made = try XCTUnwrap(cam.finishLongExposure()), cg = try XCTUnwrap(made.cgImage), w = cg.width, h = cg.height
        var px = [UInt8](repeating: 0, count: w * h * 4)
        let c = try XCTUnwrap(CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        c.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        func at(_ x: Int, _ y: Int) -> Int { Int(px[(y * w + x) * 4]) }
        let trail = (0..<8).map { at($0 * 20 + 10, 40) }, still = at(80, 8)
        XCTAssertEqual(Double(still), 128, accuracy: 14, "the background is as bright as one frame")
        for t in trail { XCTAssertGreaterThan(t, still + 8, "the light left a trail: \(trail)"); XCTAssertLessThan(t, 220) }
    }

    /// Judged by the published models of colour-blind sight, written out here and not taken from the app.
    @MainActor func testThePairsVanishForTheEyeTheyAreMeantFor() {
        let eyes: [(ColorVision.Deficiency, simd_float3x3)] = [
            (.protan, simd_float3x3(rows: [[0.152286, 1.052583, -0.204868], [0.114503, 0.786281, 0.099216], [-0.003882, -0.048116, 1.051998]])),
            (.deutan, simd_float3x3(rows: [[0.367322, 0.860646, -0.227968], [0.280085, 0.672501, 0.047413], [-0.011820, 0.042940, 0.968881]])),
            (.tritan, simd_float3x3(rows: [[1, 0.14461, -0.14461], [0, 0.85924, 0.14076], [0, 0.85924, 0.14076]])),
        ]
        for (d, eye) in eyes { for base in ColorVisionCheck.bases {
            let (a, b) = ColorVisionCheck.pair(d, base: base)
            func seen(_ c: SIMD3<Float>) -> SIMD3<Float> { ColorVisionCheck.srgb(eye * ColorVisionCheck.linear(c)) }
            XCTAssertGreaterThan(ColorVisionCheck.difference(a, b), 25, "\(d): a typical eye must see the odd one")
            XCTAssertLessThan(ColorVisionCheck.difference(seen(a), seen(b)), 5, "\(d): the eye it is meant for still sees it")
        } }
    }

    func testALongAccountIsWholeInTheReport() throws {
        let long = (1...260).map { "Sentence number \($0) about what happened at the crossing." }.joined(separator: " ") + " THE VERY END"
        var r = AccidentKit.Report(); r.other.name = "John Sample"; r.other.plate = "BK74421"; r.notes = long; r.photos = [SampleAssets.photo(), SampleAssets.photo(), SampleAssets.photo()]
        let doc = try XCTUnwrap(PDFDocument(data: AccidentKit.pdf(r)))
        let text = (0..<doc.pageCount).compactMap { doc.page(at: $0)?.string }.joined(separator: " ").split(whereSeparator: \.isWhitespace).joined(separator: " ")
        for w in ["John Sample", "BK74421", "THE VERY END"] { XCTAssertTrue(text.contains(w), "\(w) isn't in the report") }
        XCTAssertEqual((1...260).filter { !text.contains("number \($0) about") }, [], "sentences lost")
        XCTAssertGreaterThanOrEqual(doc.pageCount - 2, 2, "the facts take more than a page, the three photos two")
    }
}

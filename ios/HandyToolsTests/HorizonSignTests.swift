import XCTest
import CoreImage
@testable import HandyTools

/// 25 Dec: another branch found Vision's horizon angle sign the other way round from what its code assumed, so
/// "levelled" photos leaned more. A photo tilted 5° each way must come out level from the Pro finish (photo and video).
final class HorizonSignTests: XCTestCase {
    let ctx = CIContext()

    /// Bright sky over dark ground, the horizon turned by `deg` (+ = counter-clockwise on screen).
    func tilted(_ deg: Double) -> CIImage {
        let w: CGFloat = 1200, h: CGFloat = 800
        let sky = CIImage(color: CIColor(red: 0.55, green: 0.75, blue: 0.95)).cropped(to: CGRect(x: -2000, y: 0, width: 5200, height: 3000))
        let ground = CIImage(color: CIColor(red: 0.2, green: 0.35, blue: 0.12)).cropped(to: CGRect(x: -2000, y: -3000, width: 5200, height: 3000))
        let scene = sky.composited(over: ground)
        let t = CGAffineTransform(rotationAngle: CGFloat(deg * .pi / 180))
        return scene.transformed(by: t).transformed(by: CGAffineTransform(translationX: w / 2, y: h / 2)).cropped(to: CGRect(x: 0, y: 0, width: w, height: h))
    }

    /// The horizon's lean in the picture, measured from the pixels: the sky/ground edge at the left and right columns.
    func lean(_ img: CIImage) -> Double {
        let e = img.extent.integral
        guard let cg = ctx.createCGImage(img, from: e) else { return .nan }
        let W = cg.width, H = cg.height
        var px = [UInt8](repeating: 0, count: W * H * 4)
        let c = CGContext(data: &px, width: W, height: H, bitsPerComponent: 8, bytesPerRow: W * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        c.draw(cg, in: CGRect(x: 0, y: 0, width: W, height: H))
        func edge(_ x: Int) -> Double {   // rows counted from the top; first row whose blue drops (ground)
            for row in 0..<H { if px[(row * W + x) * 4 + 2] < 128 { return Double(row) } }
            return .nan
        }
        let xl = W / 6, xr = W * 5 / 6
        // Rows grow downward: an edge higher on the right (smaller row) means a counter-clockwise lean (+).
        return atan2(edge(xl) - edge(xr), Double(xr - xl)) * 180 / .pi
    }

    func testFiveDegreesEachWayComesOutLevel() {
        for d in [5.0, -5.0] {
            let img = tilted(d)
            XCTAssertEqual(lean(img), d, accuracy: 0.6, "the test picture itself isn't tilted \(d)°")
            guard let deg = SceneSense.horizon(img) else { XCTFail("Vision found no horizon in a plain \(d)° tilt"); continue }
            print("HORIZON| drawn \(d)° -> Vision \(String(format: "%.2f", deg))°")
            let photo = SceneSense.level(img, degrees: deg)
            let video = VideoPro.finish(img, plan: .init(tilt: deg, params: nil))
            print("HORIZON| \(d)°: photo lean \(String(format: "%.2f", lean(photo)))°, video lean \(String(format: "%.2f", lean(video)))°")
            XCTAssertEqual(lean(photo), 0, accuracy: 1, "photo tilted \(d)° didn't come out level")
            XCTAssertEqual(lean(video), 0, accuracy: 1, "video frame tilted \(d)° didn't come out level")
        }
    }
}

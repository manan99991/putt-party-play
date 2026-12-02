import XCTest
import ImageIO
import UIKit
@testable import HandyTools

final class PhotoGifTests: XCTestCase {
    func testAPhotoGifIsARealLoopingAnimation() throws {
        let img = UIGraphicsImageRenderer(size: CGSize(width: 40, height: 30)).image { c in UIColor.red.setFill(); c.fill(CGRect(x: 0, y: 0, width: 40, height: 30)) }
        let data = try XCTUnwrap(FormatFixView.gifData(try XCTUnwrap(img.cgImage)))
        let src = try XCTUnwrap(CGImageSourceCreateWithData(data as CFData, nil))
        XCTAssertEqual(CGImageSourceGetCount(src), 2, "one frame is a still GIF, which WhatsApp refuses")
        let props = CGImageSourceCopyProperties(src, nil) as? [String: Any]
        let gif = props?[kCGImagePropertyGIFDictionary as String] as? [String: Any]
        XCTAssertEqual(gif?[kCGImagePropertyGIFLoopCount as String] as? Int, 0, "loops forever")
        let f0 = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [String: Any]
        let d = (f0?[kCGImagePropertyGIFDictionary as String] as? [String: Any])?[kCGImagePropertyGIFDelayTime as String] as? Double
        XCTAssertEqual(d ?? 0, 1.0, accuracy: 0.01)
    }
}

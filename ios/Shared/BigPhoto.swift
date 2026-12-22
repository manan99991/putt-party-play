import UIKit
import ImageIO

/// Opens a photo without letting a giant one take the app down. A 168-megapixel photo is 670 MB once it's opened in full,
/// more than an iPhone lets one app hold; it's read at a half, a quarter or an eighth of its size from the start, so the full
/// picture is never in memory. Photos and panoramas an iPhone takes (up to 63 megapixels) open untouched.
enum BigPhoto {
    /// The Share sheet's part of Tenzy is allowed far less memory than the app, so it opens photos at 12 megapixels at most.
    static let one = Bundle.main.bundlePath.hasSuffix(".appex") ? 12_000_000 : 70_000_000
    /// For tools that hold many photos at once: about 4,600 by 3,500 each, more than their pages and panels can show.
    static let many = 16_000_000

    static func open(_ data: Data, limit: Int = one) -> UIImage? {
        guard let src = CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary),
              let p = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any],
              let w = p[kCGImagePropertyPixelWidth] as? Int, let h = p[kCGImagePropertyPixelHeight] as? Int, w > 0, h > 0,
              w * h > limit else { return UIImage(data: data) }
        let cg: CGImage?
        if w * h <= one {
            // Small enough to be read in full for a moment: brought down to exactly the limit.
            let side = Int((Double(max(w, h)) * (Double(limit) / Double(w * h)).squareRoot()).rounded(.down))
            cg = CGImageSourceCreateThumbnailAtIndex(src, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceShouldCacheImmediately: true,
                                                              kCGImageSourceThumbnailMaxPixelSize: max(1, side)] as CFDictionary)
        } else {
            let part = [2, 4, 8].first { w * h / ($0 * $0) <= limit } ?? 8
            cg = CGImageSourceCreateImageAtIndex(src, 0, [kCGImageSourceSubsampleFactor: part, kCGImageSourceShouldCacheImmediately: true] as CFDictionary)
        }
        // The turn a phone stores beside the picture goes on with it, as UIImage(data:) does.
        return cg.map { UIImage(cgImage: $0, scale: 1, orientation: turn((p[kCGImagePropertyOrientation] as? NSNumber)?.intValue ?? 1)) } ?? UIImage(data: data)
    }

    private static func turn(_ stored: Int) -> UIImage.Orientation {
        switch stored {
        case 2: return .upMirrored; case 3: return .down; case 4: return .downMirrored; case 5: return .leftMirrored
        case 6: return .right; case 7: return .rightMirrored; case 8: return .left
        default: return .up
        }
    }
}

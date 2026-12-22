import UIKit
import ImageIO

/// Opens a photo without letting a giant one take the app down. A 200-megapixel photo or a long panorama is 800 MB once it's
/// opened in full, more than an iPhone lets one app hold; it's opened at a size that fits instead. The reading is done small
/// from the start, so the full picture is never in memory. Photos an iPhone takes (up to 48 megapixels) open untouched.
enum BigPhoto {
    /// The Share sheet's part of Tenzy is allowed far less memory than the app, so it opens photos at 12 megapixels at most.
    static let one = Bundle.main.bundlePath.hasSuffix(".appex") ? 12_000_000 : 50_000_000
    /// For tools that hold many photos at once: about 4,600 by 3,500 each, more than their pages and panels can show.
    static let many = 16_000_000

    static func open(_ data: Data, limit: Int = one) -> UIImage? {
        guard let src = CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary),
              let side = longSide(src, limit: limit) else { return UIImage(data: data) }
        let o: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true,
                                  kCGImageSourceShouldCacheImmediately: true, kCGImageSourceThumbnailMaxPixelSize: side]
        return CGImageSourceCreateThumbnailAtIndex(src, 0, o as CFDictionary).map { UIImage(cgImage: $0) } ?? UIImage(data: data)
    }

    /// The longest side to open it at, or nil when the photo is within the limit.
    private static func longSide(_ src: CGImageSource, limit: Int) -> Int? {
        guard let p = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any],
              let w = p[kCGImagePropertyPixelWidth] as? Int, let h = p[kCGImagePropertyPixelHeight] as? Int, w > 0, h > 0,
              w * h > limit else { return nil }
        return max(1, Int((Double(max(w, h)) * (Double(limit) / Double(w * h)).squareRoot()).rounded(.down)))
    }
}

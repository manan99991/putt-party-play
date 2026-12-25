import CoreImage
import ImageIO
import UIKit
import UniformTypeIdentifiers

/// When and where a photo was taken, and with what: carried over to its better copy, so Photos shows it on its own day and not today.
enum PhotoStamp {
    static func read(_ data: Data) -> [CFString: Any] {
        guard let s = CGImageSourceCreateWithData(data as CFData, nil), let p = CGImageSourceCopyPropertiesAtIndex(s, 0, nil) as? [CFString: Any] else { return [:] }
        var out: [CFString: Any] = [:]
        func keep(_ dict: CFString, _ keys: [CFString]) {
            guard let d = p[dict] as? [CFString: Any] else { return }
            let k = d.filter { keys.contains($0.key) }; if !k.isEmpty { out[dict] = k }
        }
        keep(kCGImagePropertyExifDictionary, [kCGImagePropertyExifDateTimeOriginal, kCGImagePropertyExifDateTimeDigitized, kCGImagePropertyExifOffsetTimeOriginal, kCGImagePropertyExifSubsecTimeOriginal, kCGImagePropertyExifLensModel])
        keep(kCGImagePropertyTIFFDictionary, [kCGImagePropertyTIFFDateTime, kCGImagePropertyTIFFMake, kCGImagePropertyTIFFModel])
        if let g = p[kCGImagePropertyGPSDictionary] { out[kCGImagePropertyGPSDictionary] = g }
        return out
    }
    static func write(_ image: UIImage, as f: ImageStudio.Format, quality: Double, stamp: [CFString: Any]) -> Data? {
        guard let cg = image.normalizedUp().cgImage else { return nil }
        let type: UTType = f == .png ? .png : f == .heic ? .heic : .jpeg, out = NSMutableData()
        guard let d = CGImageDestinationCreateWithData(out, type.identifier as CFString, 1, nil) else { return nil }
        var p = stamp; p[kCGImageDestinationLossyCompressionQuality] = quality
        CGImageDestinationAddImage(d, cg, p as CFDictionary)
        return CGImageDestinationFinalize(d) ? out as Data : nil
    }
}

/// Crop, turn, mirror and straighten, as one sum: the preview and the saved file come from the same numbers, and no choice ever leaves an
/// empty corner.
struct StudioCrop: Equatable {
    enum Shape: String, CaseIterable, Identifiable { case asIs, square, portrait, story, photo, wide
        var id: String { rawValue }
        var title: String { ["As it is", "Square", "4:5", "9:16", "3:2", "16:9"][Self.allCases.firstIndex(of: self)!] }
        var ratio: CGFloat? { [nil, 1, 0.8, 9.0 / 16, 1.5, 16.0 / 9][Self.allCases.firstIndex(of: self)!] }
    }
    var shape = Shape.asIs, turns = 0, mirrored = false
    var angle = 0.0            // degrees, clockwise
    var zoom: CGFloat = 1
    var x: CGFloat = 0, y: CGFloat = 0     // where the frame sits, -1…1 of the room there is

    /// For a picture this size: the frame's size, and its middle measured from the picture's middle (both in the turned picture's own pixels).
    func frame(_ size: CGSize) -> (size: CGSize, off: CGPoint) {
        let W = turns % 2 == 0 ? size.width : size.height, H = turns % 2 == 0 ? size.height : size.width
        let a = CGFloat(abs(angle) * .pi / 180), c = cos(a), s = sin(a), r = shape.ratio ?? W / max(1, H)
        let h = min(W / (r * c + s), H / (r * s + c)) / max(1, zoom), w = r * h
        let roomX = max(0, (W - (w * c + h * s)) / 2), roomY = max(0, (H - (w * s + h * c)) / 2)
        return (CGSize(width: w, height: h), CGPoint(x: roomX * max(-1, min(1, x)), y: roomY * max(-1, min(1, y))))
    }
    func render(_ img: UIImage) -> UIImage {
        let up = img.normalizedUp(), size = CGSize(width: up.size.width * up.scale, height: up.size.height * up.scale), f = frame(size)
        let out = CGSize(width: max(1, f.size.width.rounded(.down)), height: max(1, f.size.height.rounded(.down)))
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = false
        return UIGraphicsImageRenderer(size: out, format: fmt).image { c in
            let g = c.cgContext
            g.interpolationQuality = .high
            g.translateBy(x: out.width / 2, y: out.height / 2)
            g.rotate(by: CGFloat(angle * .pi / 180)); g.translateBy(x: -f.off.x, y: -f.off.y)
            if mirrored { g.scaleBy(x: -1, y: 1) }
            g.rotate(by: CGFloat(turns % 4) * .pi / 2)
            up.draw(in: CGRect(x: -size.width / 2, y: -size.height / 2, width: size.width, height: size.height))
        }
    }
    /// A drag across the shown frame (in parts of it) moves the picture with the finger.
    mutating func move(by d: CGSize, from start: StudioCrop, in size: CGSize) {
        let f = start.frame(size), a = CGFloat(-angle * .pi / 180), W = turns % 2 == 0 ? size.width : size.height, H = turns % 2 == 0 ? size.height : size.width
        let px = d.width * f.size.width, py = d.height * f.size.height, dx = px * cos(a) - py * sin(a), dy = px * sin(a) + py * cos(a)
        let t = CGFloat(abs(angle) * .pi / 180), roomX = (W - (f.size.width * cos(t) + f.size.height * sin(t))) / 2, roomY = (H - (f.size.width * sin(t) + f.size.height * cos(t))) / 2
        x = roomX > 1 ? max(-1, min(1, start.x - dx / roomX)) : 0; y = roomY > 1 ? max(-1, min(1, start.y - dy / roomY)) : 0
    }
    /// How far a photo leans, when it leans a little; a big tilt is a choice and stays.
    /// The turn that levels it, in this crop's own sense (clockwise). Apple's horizon reader gives the lean the other way round:
    /// 24 Dec, a lake 4 degrees off came out 8 degrees off until the sign was turned.
    static func lean(_ img: UIImage) -> Double? {
        guard let cg = img.normalizedUp().cgImage, let d = SceneSense.horizon(CIImage(cgImage: cg)), SceneSense.shouldStraighten(degrees: d) else { return nil }
        return -d
    }
}

/// Photo Studio's jobs, one photo in and one finished file out. The page and "the same for more photos" both come here, so they can't differ.
enum StudioJob {
    enum Kind: Int, Codable { case listing, profile, fix, passport, cutout, smaller, crop }
    struct Choices {
        var market = ImageStudio.markets[0], shadow = true
        var profile = ImageStudio.ProfileBackground.keep
        var bigger = false, look = ImageStudio.Look.natural, amount = 1.0
        var colour: UIColor?, behind = 0, backdrop: UIImage?, cutShadow = true
        var under: Int?, side: CGFloat = 2048, format = ImageStudio.Format.jpg
        var crop = StudioCrop(), level = false
    }
    struct Made { let image: UIImage; let data: Data; let ext: String; let changed: [String] }
    struct No: Error { let why: String }

    static func make(_ kind: Kind, _ src: UIImage, bytes: Int = 0, stamp: [CFString: Any] = [:], _ c: Choices) async -> Result<Made, No> {
        switch kind {
        case .listing:
            guard let cut = ImageStudio.cutout(src), let img = ImageStudio.listing(cut, market: c.market, shadow: c.shadow), let d = img.jpegData(compressionQuality: 0.92)
            else { return .failure(No(why: "Couldn't find the product. Try a photo with the item clearly in front.")) }
            return .success(Made(image: img, data: d, ext: "jpg", changed: [L("Background removed and replaced with pure white"), LF("Centred and filling %d%% of a square", Int(c.market.fill * 100)), LF("%d × %d px for %@", Int(c.market.side), Int(c.market.side), c.market.name)]
                                 + (c.shadow ? [L("Soft shadow so it sits on the surface")] : [])))
        case .profile:
            guard let img = ImageStudio.profile(src, background: c.profile), let d = img.jpegData(compressionQuality: 0.92)
            else { return .failure(No(why: "No face found. Try a photo where your face is clear and facing the camera.")) }
            return .success(Made(image: img, data: d, ext: "jpg", changed: [L(ImageStudio.takenTooClose(src) ? "This photo was taken very close, so there's little room around the face. Step back for more." : "Face centred with room above the head"), L("Square 1080 × 1080 — fits Instagram, LinkedIn, WhatsApp and Slack")]
                                 + (c.profile == .blur ? [L("Background softly blurred")] : c.profile == .plain ? [L("Background replaced with a plain colour")] : [])))
        case .fix:
            guard let img = ImageStudio.enhance(src, upscale: c.bigger, look: c.look, amount: c.amount), let d = PhotoStamp.write(img, as: .jpg, quality: 0.95, stamp: stamp)
            else { return .failure(No(why: "Couldn't fix this photo. Try another image.")) }
            let ch = ImageStudio.changes(from: src, to: img)
            return .success(Made(image: img, data: d, ext: "jpg", changed: (ch.isEmpty ? [L("Light clean-up — this photo was already well exposed")] : ch + [L("Shadows opened up, noise smoothed, detail sharpened")])
                                 + (c.look == .natural ? [] : [c.look.title]) + (stamp.isEmpty ? [] : [L("Its date and place are kept")])))
        case .cutout:
            guard let cut = ImageStudio.cutout(src) else { return .failure(No(why: "Couldn't find a clear subject. Try a photo with a distinct foreground.")) }
            if c.behind != 0, let back = c.behind == 2 ? c.backdrop : src {
                let img = ImageStudio.composite(cut, onImage: c.behind == 1 ? ImageStudio.blurred(back.resized(maxDimension: 1600), radius: 28) : back, shadow: c.cutShadow)
                guard let d = img.jpegData(compressionQuality: 0.92) else { break }
                return .success(Made(image: img, data: d, ext: "jpg", changed: [L(c.behind == 1 ? "The scene softly blurred behind the subject" : "Placed on your own photo")] + (c.cutShadow ? [L("Soft shadow so it sits in the scene")] : [])))
            }
            if let colour = c.colour {
                let img = ImageStudio.composite(cut, on: colour); guard let d = img.jpegData(compressionQuality: 0.92) else { break }
                return .success(Made(image: img, data: d, ext: "jpg", changed: [L("Background replaced")]))
            }
            guard let d = cut.pngData() else { break }
            return .success(Made(image: cut, data: d, ext: "png", changed: [L("Background removed — see-through")]))
        case .smaller:
            if let limit = c.under {
                guard let d = await SizeTarget.image(src, targetBytes: limit), let img = BigPhoto.open(d) else { return .failure(No(why: "Couldn't get under that size without ruining it. Try a larger limit.")) }
                return .success(Made(image: img, data: d, ext: "jpg", changed: ["\(SizeTarget.format(bytes)) → \(SizeTarget.format(d.count))"]))
            }
            let img = src.resized(maxDimension: c.side)
            guard let d = ImageStudio.encode(img, as: c.format, quality: 0.9) else { return .failure(No(why: "This phone can't write \(c.format.rawValue).")) }
            return .success(Made(image: img, data: d, ext: c.format.rawValue.lowercased(), changed: [LF("Longest side %d px", Int(max(img.size.width, img.size.height) * img.scale)) + ", \(c.format.rawValue)", "\(SizeTarget.format(bytes)) → \(SizeTarget.format(d.count))"]))
        case .crop:
            var k = c.crop
            if c.level { k.angle = StudioCrop.lean(src) ?? 0; k.x = 0; k.y = 0; k.zoom = 1 }
            let img = k.render(src)
            // See-through stays see-through; everything else keeps being a photo, at the best quality a JPEG has.
            let clear = src.cgImage.map { ![.none, .noneSkipFirst, .noneSkipLast].contains($0.alphaInfo) && ImageStudio.visibleShare(src) < 0.995 } ?? false
            guard let d = PhotoStamp.write(img, as: clear ? .png : .jpg, quality: 0.97, stamp: stamp) else { break }
            var said = ["\(Int(img.size.width)) × \(Int(img.size.height)) px"]
            if abs(k.angle) >= 0.1 { said.append(LF("Straightened by %@°", String(format: "%.1f", abs(k.angle)))) }
            if !stamp.isEmpty { said.append(L("Its date and place are kept")) }
            return .success(Made(image: img, data: d, ext: clear ? "png" : "jpg", changed: said))
        case .passport: break
        }
        return .failure(No(why: "Couldn't make this photo. Try another image."))
    }

    /// The same job on one more photo, straight from its file, written out under its own name. One at a time: thirty big photos never sit in
    /// memory together.
    static func file(_ kind: Kind, _ data: Data, name: String, _ c: Choices) async -> Result<URL, No> {
        guard let img = BigPhoto.open(data)?.normalizedUp() else { return .failure(No(why: "Couldn't open that photo.")) }
        switch await make(kind, img, bytes: data.count, stamp: PhotoStamp.read(data), c) {
        case .failure(let n): return .failure(n)
        case .success(let m):
            let u = ResultFile.spot("\(name).\(m.ext)")
            return (try? m.data.write(to: u)) != nil ? .success(u) : .failure(No(why: "There's no room left on this phone to save it."))
        }
    }
}

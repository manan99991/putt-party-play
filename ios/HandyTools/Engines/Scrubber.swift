import UIKit
import Vision
import ImageIO
import MapKit
import AVFoundation
import CoreImage

/// Privacy Scrubber engine. Two jobs most apps get wrong:
///  1. Strip EXIF/GPS — a fresh encode carries none of the original metadata.
///  2. Redact *irreversibly* — most apps blur or pixelate, and both can be reversed (Unredacter, PETS'16).
///     We paint opaque blocks and re-encode, so the pixels underneath no longer exist in the output.
enum Scrubber {

    struct Metadata {
        var hasGPS = false
        var coordinate: CLLocationCoordinate2D?
        var taken: String?
        var device: String?
    }

    /// What the photo quietly carries.
    static func metadata(in data: Data) -> Metadata {
        var m = Metadata()
        guard let src = CGImageSourceCreateWithData(data as CFData, nil),
              let props = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [String: Any] else { return m }
        let exif = props[kCGImagePropertyExifDictionary as String] as? [String: Any] ?? [:]
        let tiff = props[kCGImagePropertyTIFFDictionary as String] as? [String: Any] ?? [:]
        let gps  = props[kCGImagePropertyGPSDictionary as String] as? [String: Any] ?? [:]
        if let t = exif[kCGImagePropertyExifDateTimeOriginal as String] { m.taken = "\(t)" }
        if let d = tiff[kCGImagePropertyTIFFModel as String] { m.device = "\(d)" }
        if let lat = gps[kCGImagePropertyGPSLatitude as String] as? Double, let lon = gps[kCGImagePropertyGPSLongitude as String] as? Double {
            let ns = (gps[kCGImagePropertyGPSLatitudeRef as String] as? String) == "S" ? -1.0 : 1.0
            let ew = (gps[kCGImagePropertyGPSLongitudeRef as String] as? String) == "W" ? -1.0 : 1.0
            m.hasGPS = true
            m.coordinate = CLLocationCoordinate2D(latitude: lat * ns, longitude: lon * ew)
        }
        return m
    }

    /// A detected text region plus whether it reads like something personal (a plate, phone, email,
    /// card/account/ID number) that should be hidden by default — as opposed to ordinary prose.
    struct TextHit { let rect: CGRect; let personal: Bool }

    /// What couldn't be looked for: the phone's finder gave no answer, three ways. Never the same as "nothing there".
    enum Missed: Hashable { case faces, text }
    static let notChecked = "Tenzy couldn't check this photo for faces and numbers just now, so nothing was hidden and nothing was saved. Try again, or hide them by hand in Privacy Scrubber."
    /// Tests only: a finder that gives no answer.
    nonisolated(unsafe) static var silent: ((VNRequest) -> Bool)?
    private static func ask(_ h: VNImageRequestHandler, _ r: VNRequest) -> Bool { silent?(r) == true ? false : h.surely(r) }

    /// A line's box, wide enough to hide all of its first and last letters: the reader draws it through them, and the edge of a "4" was left
    /// showing beside the black. Half a line's height to each side, a sixth above and below.
    static func overTheEdges(_ b: CGRect, of size: CGSize) -> CGRect {
        guard size.width > 0, size.height > 0 else { return b }
        let h = b.height * size.height
        return b.insetBy(dx: -h * 0.5 / size.width, dy: -b.height * 0.17).intersection(CGRect(x: 0, y: 0, width: 1, height: 1))
    }

    /// Faces and text regions as normalized UIKit rects (origin top-left, 0…1). Text hits are
    /// classified so the view can switch personal ones (plates, numbers) ON automatically.
    static func detect(_ image: UIImage) -> (faces: [CGRect], text: [TextHit], missed: Set<Missed>) {
        guard let cg = image.normalizedUp().cgImage else { return ([], [], [.faces, .text]) }
        var missed = Set<Missed>()
        // Accurate (not fast) + no language correction: we need the real characters to tell a plate /
        // number from prose, and autocorrect would mangle plates like "7XYZ123".
        let tr = VNRecognizeTextRequest(); tr.recognitionLevel = .accurate; tr.usesLanguageCorrection = false
        if !ask(VNImageRequestHandler(cgImage: cg, orientation: .up), tr) { missed.insert(.text) }
        let read = (tr.results as? [VNRecognizedTextObservation] ?? []).map { (text: $0.topCandidates(1).first?.string ?? "", box: flip($0.boundingBox)) }
        let whole = SplitNumbers.parts(read)
        let text: [TextHit] = read.enumerated().map { i, r in TextHit(rect: overTheEdges(r.box, of: image.size), personal: looksPersonal(r.text) || whole.contains(i)) }
        let f = lookForFaces(in: image); if !f.looked { missed.insert(.faces) }
        return (f.rects, text, missed)
    }

    /// Every face we can find, as padded normalized top-left rects — INCLUDING a head box over any person
    /// the face detector missed (a turned, tilted or partly-hidden face). The plain face detector misses
    /// those, which is exactly how a privacy scrub left people showing; the body detector catches the
    /// person and we cover their head. It over-covers rather than under-covers, on purpose.
    static func faces(in image: UIImage) -> [CGRect] { lookForFaces(in: image).rects }
    /// `looked` is false when the face finder gave no answer somewhere: a face may be showing that isn't in `rects`.
    static func lookForFaces(in image: UIImage) -> (rects: [CGRect], looked: Bool) {
        guard let cg = image.normalizedUp().cgImage else { return ([], false) }
        let hr = VNDetectHumanRectanglesRequest(); hr.upperBodyOnly = true
        // Asked until it has really looked: Vision can refuse for a moment, and "no faces" then would leave one showing.
        if !ask(VNImageRequestHandler(cgImage: cg, orientation: .up), hr) { print("DIAG| the body finder gave no answer") }   // a second net under the face finder
        let (seen, looked) = everyFace(cg)
        var rects = seen.map { $0.insetBy(dx: -$0.width * 0.12, dy: -$0.height * 0.14) }
        // Safety net: a face the detector missed is still a person the body detector found — cover the
        // head region (the top of the upper body) so nobody is left showing.
        for h in (hr.results ?? []) {
            let body = flip(h.boundingBox)
            let head = CGRect(x: body.minX, y: body.minY, width: body.width, height: body.height * 0.46)
                .insetBy(dx: -body.width * 0.04, dy: -body.height * 0.02)
            if !rects.contains(where: { $0.intersects(head) }) { rects.append(head) }
        }
        let unit = CGRect(x: 0, y: 0, width: 1, height: 1)
        return (rects.map { $0.intersection(unit) }.filter { !$0.isNull && $0.width > 0.001 && $0.height > 0.001 }, looked)
    }

    /// Faces found three ways and merged (normalized, top-left origin, un-padded): the whole picture; four
    /// overlapping quarter tiles, so small faces at the back of a group photo are seen at a usable size;
    /// and a mirrored pass, which catches profiles the detector misses one way round.
    static func thoroughFaces(_ cg: CGImage) -> [CGRect] { everyFace(cg).rects }
    static func everyFace(_ cg: CGImage) -> (rects: [CGRect], looked: Bool) {
        var looked = true
        func detect(_ img: CGImage, orientation: CGImagePropertyOrientation = .up) -> [CGRect] {
            let r = VNDetectFaceRectanglesRequest(); r.revision = VNDetectFaceRectanglesRequestRevision3
            if !ask(VNImageRequestHandler(cgImage: img, orientation: orientation), r) { looked = false }
            return (r.results ?? []).filter { $0.confidence > 0.5 }.map { flip($0.boundingBox) }
        }
        var found = detect(cg)
        // Mirrored: results come back in the mirrored picture's space — flip them back.
        found += detect(cg, orientation: .upMirrored).map { CGRect(x: 1 - $0.maxX, y: $0.minY, width: $0.width, height: $0.height) }
        // Tiles only help when there's resolution to spare.
        let w = CGFloat(cg.width), h = CGFloat(cg.height)
        if max(w, h) >= 900 {
            let span: CGFloat = 0.6
            for tx in [0, 1 - span] as [CGFloat] {
                for ty in [0, 1 - span] as [CGFloat] {
                    let px = CGRect(x: tx * w, y: ty * h, width: span * w, height: span * h).integral
                    guard let tile = cg.cropping(to: px) else { continue }
                    found += detect(tile).map {
                        CGRect(x: tx + $0.minX * span, y: ty + $0.minY * span, width: $0.width * span, height: $0.height * span)
                    }
                }
            }
        }
        return (mergeFaces(found), looked)
    }

    /// One box per face: overlapping detections (the same face seen by two passes) keep the larger box.
    static func mergeFaces(_ boxes: [CGRect]) -> [CGRect] {
        var out: [CGRect] = []
        for b in boxes.sorted(by: { $0.width * $0.height > $1.width * $1.height }) {
            let dup = out.contains { a in
                let i = a.intersection(b)
                guard !i.isNull else { return false }
                let overlap = (i.width * i.height) / max(0.000001, min(a.width * a.height, b.width * b.height))
                return overlap > 0.45 || a.contains(CGPoint(x: b.midX, y: b.midY))
            }
            if !dup { out.append(b) }
        }
        return out
    }

    /// Heuristic: does this recognised string look like something a person would want hidden —
    /// a licence plate, phone number, email, or a card / account / ID number? Ordinary words do not,
    /// so a photo of a document isn't blacked out wholesale.
    static func looksPersonal(_ raw: String) -> Bool {
        let s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard s.count >= 3 else { return false }
        if s.contains("@"), s.contains(".") { return true }                     // email
        let digits = s.filter(\.isNumber).count
        let letters = s.filter(\.isLetter).count
        if digits >= 7 { return true }                                          // phone / card / account / ID / DOB
        // licence-plate-like: short, almost all alphanumeric, mixing letters and digits.
        let compact = s.filter { $0.isLetter || $0.isNumber }
        if (5...8).contains(compact.count), digits >= 1, letters >= 1,
           Double(compact.count) / Double(max(1, s.count)) > 0.7 { return true }
        return false
    }

    /// How a region is hidden. All three REMOVE the pixels underneath (a fresh encode, no reversible
    /// blur): Block is a solid bar, Pixelate is a coarse mosaic drawn over a filled block, Emoji drops
    /// a sticker over a filled block — fun for faces, still fully private.
    enum RedactStyle: String, CaseIterable { case block = "Block", pixelate = "Pixelate", emoji = "Emoji" }

    /// Hide `rects` (normalized, top-left origin) in the chosen style and return a FRESH JPEG with no
    /// metadata. The output never contains the covered pixels, whatever the style.
    static func render(_ image: UIImage, rects: [CGRect], style: RedactStyle = .block, emoji: String = "😎", quality: CGFloat = 0.92) -> Data? {
        redacted(image, rects: rects, style: style, emoji: emoji, maxSide: nil).jpegData(compressionQuality: quality)
    }

    /// The picture exactly as the clean copy will look — the same drawing as `render`, at a smaller size for the screen.
    /// (The editor showed a black box whatever style was picked, so Pixelate and Emoji looked broken: 1 Dec.)
    static func redacted(_ image: UIImage, rects: [CGRect], style: RedactStyle, emoji: String, maxSide: CGFloat?) -> UIImage {
        var base = image.normalizedUp()
        if let m = maxSide, max(base.size.width, base.size.height) * base.scale > m {
            let k = m / (max(base.size.width, base.size.height) * base.scale)
            let f = UIGraphicsImageRendererFormat.default(); f.scale = 1
            let sz = CGSize(width: (base.size.width * base.scale * k).rounded(), height: (base.size.height * base.scale * k).rounded())
            base = UIGraphicsImageRenderer(size: sz, format: f).image { _ in base.draw(in: CGRect(origin: .zero, size: sz)) }
        }
        let size = CGSize(width: base.size.width * base.scale, height: base.size.height * base.scale)
        let fmt = UIGraphicsImageRendererFormat.default(); fmt.scale = 1
        return UIGraphicsImageRenderer(size: size, format: fmt).image { ctx in
            base.draw(in: CGRect(origin: .zero, size: size))
            for r in rects {
                let px = CGRect(x: r.minX * size.width, y: r.minY * size.height, width: r.width * size.width, height: r.height * size.height)
                    .insetBy(dx: -2, dy: -2).intersection(CGRect(origin: .zero, size: size))
                guard !px.isNull, px.width > 1, px.height > 1 else { continue }
                switch style {
                case .block:
                    UIColor.black.setFill(); ctx.fill(px)
                case .pixelate:
                    if let sub = base.cgImage?.cropping(to: px) {
                        let region = UIImage(cgImage: sub)
                        // Eight blocks across the longer side, counted in real dots. 23 Dec: this small picture was made at the screen's
                        // scale, so on an iPhone 12 blocks were 36 and a face could still be known.
                        let k = 8 / max(px.width, px.height), cols = max(1, Int((px.width * k).rounded())), rows = max(1, Int((px.height * k).rounded()))
                        let dots = UIGraphicsImageRendererFormat(); dots.scale = 1; dots.opaque = true
                        let small = UIGraphicsImageRenderer(size: CGSize(width: cols, height: rows), format: dots).image { _ in
                            region.draw(in: CGRect(x: 0, y: 0, width: cols, height: rows))
                        }
                        ctx.cgContext.interpolationQuality = .none
                        small.draw(in: px)
                        ctx.cgContext.interpolationQuality = .default
                    } else { UIColor.black.setFill(); ctx.fill(px) }
                case .emoji:
                    UIColor.black.setFill(); ctx.fill(px)   // the pixels underneath are gone either way
                    let s = emoji as NSString
                    let attrs: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: min(px.width, px.height) * 1.2)]
                    let sz = s.size(withAttributes: attrs)
                    s.draw(at: CGPoint(x: px.midX - sz.width / 2, y: px.midY - sz.height / 2), withAttributes: attrs)
                }
            }
        }
    }

    /// Face + personal-text rectangles (normalized, top-left origin) for one frame — the video path,
    /// where everything personal is blacked out automatically (no manual boxes).
    /// nil: the face finder or the text reader gave no answer for this frame, so nobody can say what is on it.
    static func detectRects(_ ci: CIImage) -> [CGRect]? {
        let handler = VNImageRequestHandler(ciImage: ci, orientation: .up)
        let fr = VNDetectFaceRectanglesRequest(); fr.revision = VNDetectFaceRectanglesRequestRevision3
        let hr = VNDetectHumanRectanglesRequest(); hr.upperBodyOnly = true
        let tr = VNRecognizeTextRequest(); tr.recognitionLevel = .fast; tr.usesLanguageCorrection = false
        guard ask(handler, fr), ask(handler, tr) else { return nil }
        _ = ask(handler, hr)
        var rects = (fr.results ?? []).map { flip($0.boundingBox).insetBy(dx: -$0.boundingBox.width * 0.12, dy: -$0.boundingBox.height * 0.14) }
        for h in (hr.results ?? []) {   // same body-detection safety net as the photo path
            let body = flip(h.boundingBox)
            let head = CGRect(x: body.minX, y: body.minY, width: body.width, height: body.height * 0.46)
            if !rects.contains(where: { $0.intersects(head) }) { rects.append(head) }
        }
        let read = (tr.results as? [VNRecognizedTextObservation] ?? []).map { (text: $0.topCandidates(1).first?.string ?? "", box: flip($0.boundingBox)) }
        let whole = SplitNumbers.parts(read)
        rects += read.enumerated().compactMap { i, r in looksPersonal(r.text) || whole.contains(i) ? overTheEdges(r.box, of: ci.extent.size) : nil }
        return rects
    }

    /// Best-effort video scrub: black out faces and personal text across the whole clip and re-encode
    /// with no metadata. Detection is throttled (a few times a second, reused in between) so it stays
    /// feasible on a phone; blocks are padded to cover motion between detections. Returns nil if the
    /// device can't process the video (caller surfaces an error — quota is never spent on nil).
    static func scrubVideo(_ url: URL, progress: ((Double) -> Void)? = nil) async -> URL? { await cleaned(url, progress: progress)?.url }
    /// The clean video or nil: not made, or not every moment could be looked at.
    static func cleaned(_ url: URL, progress: ((Double) -> Void)? = nil) async -> (url: URL, found: Bool)? {
        if case .clean(let u, let f) = await clean(url, progress: progress) { return (u, f) }; return nil
    }
    enum Cleaning { case clean(URL, found: Bool), unchecked, failed }

    /// The clean video, and whether anything personal was found to cover.
    /// 22 Dec: it looked and covered in one go, so a number that was missed at one look (the first one, in the test) stood
    /// readable until the next. Now the whole clip is looked at first, and what is seen at any moment is covered a little
    /// before and after it too: one missed look can't show anything.
    static func clean(_ url: URL, progress: ((Double) -> Void)? = nil) async -> Cleaning {
        let asset = AVURLAsset(url: url)
        guard (try? await asset.loadTracks(withMediaType: .video))?.isEmpty == false,
              let seconds = try? await asset.load(.duration).seconds, seconds > 0 else { return .failed }
        guard let seen = await looks(asset, seconds: seconds, progress: { progress?($0 * 0.6) }) else { return .failed }
        guard !seen.missed else { return .unchecked }       // said before anything is made: a face may be showing at that moment
        let live = VideoRedactor()
        let comp = AVMutableVideoComposition(asset: asset) { request in
            let src = request.sourceImage, t = request.compositionTime.seconds
            let ext = src.extent
            var out = src
            // A stretch that couldn't be looked at ahead is looked at now, frame by frame.
            for r in seen.rects(around: t) ?? live.rects(for: src, at: t) {
                let rc = CGRect(x: ext.minX + r.minX * ext.width, y: ext.minY + (1 - r.maxY) * ext.height, width: r.width * ext.width, height: r.height * ext.height)
                    .insetBy(dx: -ext.width * 0.012, dy: -ext.height * 0.012).intersection(ext)
                if !rc.isNull, !rc.isEmpty { out = CIImage(color: .black).cropped(to: rc).composited(over: out) }
            }
            request.finish(with: out, context: nil)
        }
        comp.inStandardColor()
        guard !Task.isCancelled, let session = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetHighestQuality) else { return .failed }
        let outURL = VideoEngine.tempURL("mp4")
        session.outputURL = outURL; session.outputFileType = .mp4; session.videoComposition = comp; session.metadata = []
        guard await ExportGuard.run(session, progress: { p in progress?(0.6 + 0.4 * p) }), !Task.isCancelled else { try? FileManager.default.removeItem(at: outURL); return .failed }
        guard !live.missed else { try? FileManager.default.removeItem(at: outURL); return .unchecked }
        return .clean(outURL, found: seen.looks.contains { !$0.rects.isEmpty } || live.found)
    }

    /// What was personal, and where, at each moment that was looked at.
    struct Seen: Sendable {
        var looks: [(t: Double, rects: [CGRect])]
        var missed = false          // a moment the finders gave no answer for
        /// Everything seen from a third of a second before to a third of a second after. nil: nobody looked around then.
        func rects(around t: Double) -> [CGRect]? {
            let near = looks.filter { abs($0.t - t) <= 0.34 }
            return near.isEmpty ? nil : near.flatMap(\.rects)
        }
    }
    static let every = 0.12

    private static func looks(_ asset: AVAsset, seconds: Double, progress: (Double) -> Void) async -> Seen? {
        let gen = AVAssetImageGenerator(asset: asset)
        gen.appliesPreferredTrackTransform = true
        gen.maximumSize = CGSize(width: 1920, height: 1920)
        gen.requestedTimeToleranceBefore = .zero; gen.requestedTimeToleranceAfter = CMTime(seconds: 0.04, preferredTimescale: 600)
        let times = stride(from: 0, to: seconds, by: every).map { CMTime(seconds: $0, preferredTimescale: 600) }
        var seen = Seen(looks: []), n = 0
        for await r in gen.images(for: times) {
            if Task.isCancelled { gen.cancelAllCGImageGeneration(); return nil }
            if case .success(let want, let image, let real) = r {
                guard let found = autoreleasepool(invoking: { detectRects(CIImage(cgImage: image)) }) else { seen.missed = true; gen.cancelAllCGImageGeneration(); return seen }
                seen.looks.append((min(want.seconds, real.seconds), found))
            }
            n += 1; progress(Double(n) / Double(times.count))
        }
        return seen
    }

    /// Small static map with a pin — the "oh, it knows where I live" moment that makes people strip it.
    static func mapSnapshot(_ c: CLLocationCoordinate2D) async -> UIImage? {
        let opts = MKMapSnapshotter.Options()
        opts.region = MKCoordinateRegion(center: c, latitudinalMeters: 2500, longitudinalMeters: 2500)
        opts.size = CGSize(width: 640, height: 220)
        guard let shot = try? await MKMapSnapshotter(options: opts).start() else { return nil }
        return UIGraphicsImageRenderer(size: opts.size).image { _ in
            shot.image.draw(at: .zero)
            let p = shot.point(for: c), r: CGFloat = 11
            UIColor.systemRed.setFill()
            UIBezierPath(ovalIn: CGRect(x: p.x - r, y: p.y - r, width: 2 * r, height: 2 * r)).fill()
            UIColor.white.setStroke()
            UIBezierPath(ovalIn: CGRect(x: p.x - r, y: p.y - r, width: 2 * r, height: 2 * r)).stroke()
        }
    }

    private static func flip(_ b: CGRect) -> CGRect { CGRect(x: b.minX, y: 1 - b.maxY, width: b.width, height: b.height) }
}

/// Throttled per-frame redaction rects for video — detect a few times a second, reuse in between so a
/// whole clip doesn't run Vision on every single frame.
private final class VideoRedactor {
    private var lastRects: [CGRect] = [], before: [CGRect] = []
    private var lastT = -1.0
    private(set) var found = false
    private(set) var missed = false
    /// 22 Dec: looked every 0.3 s and covered only where the face was then, so someone walking stepped out of the box. Looks
    /// more often now, and keeps the place it was a moment before covered as well: covering too much is the right mistake here.
    private let interval = 0.12
    func rects(for ci: CIImage, at t: Double) -> [CGRect] {
        if lastT < 0 || abs(t - lastT) >= interval {
            before = abs(t - lastT) < 1 ? lastRects : []
            if let now = Scrubber.detectRects(ci) { lastRects = now } else { missed = true }
            if !lastRects.isEmpty { found = true }
            lastT = t
        }
        return lastRects + before
    }
}

// Kept in this file because the share sheet compiles it too.
/// The one place that says what colours Tenzy's videos are written in: standard video colour (BT.709), which every phone,
/// TV and chat app shows the same way. Without the label a player has to guess; and an effect on an iPhone's HDR clip was
/// saved as if it were ordinary colour, which looks grey and washed out.
enum VideoColor {
    static let standard: [String: Any] = [
        AVVideoColorPrimariesKey: AVVideoColorPrimaries_ITU_R_709_2,
        AVVideoTransferFunctionKey: AVVideoTransferFunction_ITU_R_709_2,
        AVVideoYCbCrMatrixKey: AVVideoYCbCrMatrix_ITU_R_709_2,
    ]
}

extension AVMutableVideoComposition {
    /// Work and write in standard colour: iOS then tone-maps an HDR clip properly before an effect touches it.
    @discardableResult func inStandardColor() -> Self {
        colorPrimaries = AVVideoColorPrimaries_ITU_R_709_2
        colorTransferFunction = AVVideoTransferFunction_ITU_R_709_2
        colorYCbCrMatrix = AVVideoYCbCrMatrix_ITU_R_709_2
        return self
    }
}

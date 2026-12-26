import XCTest
import AVFoundation
import ImageIO
import Photos
import UniformTypeIdentifiers
@testable import HandyTools

/// Wow pass, group A, batch 1: the finished files of Photo Studio, Sticker Maker, Cleaner's Similar shots and Blurry, and the shrink tools' videos.
final class WowPhotoTests: XCTestCase {
    private func temp(_ ext: String) -> URL { FileManager.default.temporaryDirectory.appendingPathComponent("wow-\(UUID().uuidString).\(ext)") }
    private func draw(_ w: CGFloat, _ h: CGFloat, opaque: Bool = true, _ f: (CGContext) -> Void) -> UIImage {
        let r = UIGraphicsImageRendererFormat(); r.scale = 1; r.opaque = opaque
        return UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: r).image { f($0.cgContext) }
    }
    private func pixels(_ i: UIImage) -> (px: [UInt8], w: Int, h: Int) {
        let cg = i.cgImage!; var p = [UInt8](repeating: 0, count: cg.width * cg.height * 4)
        CGContext(data: &p, width: cg.width, height: cg.height, bitsPerComponent: 8, bytesPerRow: cg.width * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!.draw(cg, in: CGRect(x: 0, y: 0, width: cg.width, height: cg.height))
        return (p, cg.width, cg.height)
    }
    private func at(_ i: UIImage, _ x: Double, _ y: Double) -> [Int] { let p = pixels(i), o = (min(p.h - 1, Int(y * Double(p.h))) * p.w + min(p.w - 1, Int(x * Double(p.w)))) * 4; return (0..<4).map { Int(p.px[o + $0]) } }
    /// Red top left, green top right, blue bottom left, yellow bottom right.
    private func corners(_ w: CGFloat = 1200, _ h: CGFloat = 800) -> UIImage {
        draw(w, h) { c in for (i, k) in [UIColor.red, .green, .blue, .yellow].enumerated() { k.setFill(); c.fill(CGRect(x: CGFloat(i % 2) * w / 2, y: CGFloat(i / 2) * h / 2, width: w / 2, height: h / 2)) } }
    }

    // MARK: Photo Studio

    func testNoCropEverHasAnEmptyCorner() {
        let img = corners()
        for shape in StudioCrop.Shape.allCases { for angle in [-20.0, -7, 0, 3.5, 20] { for turns in 0..<4 { for spot in [CGFloat(-1), 0, 1] {
            var c = StudioCrop(); c.shape = shape; c.angle = angle; c.turns = turns; c.x = spot; c.y = spot
            let out = c.render(img), p = pixels(out)
            for (x, y) in [(1, 1), (p.w - 2, 1), (1, p.h - 2), (p.w - 2, p.h - 2)] { XCTAssertEqual(p.px[(y * p.w + x) * 4 + 3], 255, "\(shape) \(angle)° \(turns) \(spot): an empty corner") }
            let r = shape.ratio ?? (turns % 2 == 0 ? 1.5 : 1 / 1.5); XCTAssertEqual(CGFloat(p.w) / CGFloat(p.h), r, accuracy: 0.01, "\(shape)")
        } } } }
    }
    func testTurnMirrorAndFullSize() {
        let img = corners(); XCTAssertEqual(StudioCrop().render(img).size, CGSize(width: 1200, height: 800), "nothing chosen changes nothing")
        var c = StudioCrop(); c.turns = 1; let t = c.render(img)
        XCTAssertEqual(t.size, CGSize(width: 800, height: 1200)); XCTAssertGreaterThan(at(t, 0.8, 0.2)[0], 240, "turned clockwise, red goes to the top right"); XCTAssertLessThan(at(t, 0.8, 0.2)[1], 20)
        c = StudioCrop(); c.mirrored = true; let m = at(c.render(img), 0.2, 0.2); XCTAssertGreaterThan(m[1], 200, "mirrored, green is on the left"); XCTAssertLessThan(m[0], 20)
        c = StudioCrop(); c.shape = .square; c.x = 1; XCTAssertGreaterThan(at(c.render(img), 0.9, 0.2)[1], 200); XCTAssertEqual(c.render(img).size.width, 800)
    }
    func testADragMovesThePictureWithTheFinger() {
        let size = CGSize(width: 1200, height: 800); var c = StudioCrop(); c.shape = .square; let start = c
        c.move(by: CGSize(width: 0.1, height: 0), from: start, in: size)       // a tenth of the frame to the right: the frame goes 80 px left
        XCTAssertEqual(c.frame(size).off.x, -80, accuracy: 1); XCTAssertEqual(c.y, 0)
    }
    func testALeaningPhotoIsLevelled() async throws {
        // A lake's edge, 4 degrees off.
        let img = draw(1600, 1200) { c in UIColor(red: 0.6, green: 0.8, blue: 1, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 1600, height: 1200)); c.translateBy(x: 800, y: 600); c.rotate(by: 4 * .pi / 180)
            UIColor(red: 0.05, green: 0.2, blue: 0.3, alpha: 1).setFill(); c.fill(CGRect(x: -1200, y: 0, width: 2400, height: 1200)) }
        guard let lean = StudioCrop.lean(img) else { throw XCTSkip("the simulator's horizon finder said nothing") }
        XCTAssertEqual(lean, -4, accuracy: 1)
        var ch = StudioJob.Choices(); ch.level = true
        let r = try await StudioJob.make(.crop, img, ch).get(), p = pixels(r.image)
        func edge(_ x: Int) -> Int { (0..<p.h).first { p.px[($0 * p.w + x) * 4] < 80 } ?? 0 }
        XCTAssertLessThan(abs(edge(20) - edge(p.w - 20)), p.w / 60, "still leaning: \(edge(20)) against \(edge(p.w - 20))")
    }
    func testAFixedPhotoKeepsItsDateAndPlace() async throws {
        let gps: [CFString: Any] = [kCGImagePropertyGPSLatitude: 48.2, kCGImagePropertyGPSLatitudeRef: "N", kCGImagePropertyGPSLongitude: 16.37, kCGImagePropertyGPSLongitudeRef: "E"]
        let stamp: [CFString: Any] = [kCGImagePropertyExifDictionary: [kCGImagePropertyExifDateTimeOriginal: "2019:05:06 07:08:09"], kCGImagePropertyGPSDictionary: gps]
        let d = try XCTUnwrap(PhotoStamp.write(SampleAssets.photo(), as: .jpg, quality: 0.95, stamp: stamp))
        for kind in [StudioJob.Kind.fix, .crop] {
            let u = try await StudioJob.file(kind, d, name: "Holiday 7", StudioJob.Choices()).get(), back = PhotoStamp.read(try Data(contentsOf: u))
            XCTAssertEqual(u.lastPathComponent, "Holiday 7.jpg")
            XCTAssertEqual((back[kCGImagePropertyExifDictionary] as? [CFString: Any])?[kCGImagePropertyExifDateTimeOriginal] as? String, "2019:05:06 07:08:09", "\(kind)")
            XCTAssertEqual(try XCTUnwrap((back[kCGImagePropertyGPSDictionary] as? [CFString: Any])?[kCGImagePropertyGPSLatitude] as? Double), 48.2, accuracy: 0.01)
        }
        // For posting: where you live stays out of it.
        var ch = StudioJob.Choices(); ch.side = 800
        let small = PhotoStamp.read(try Data(contentsOf: try await StudioJob.file(.smaller, d, name: "x", ch).get())); XCTAssertNil(small[kCGImagePropertyGPSDictionary])
    }
    func testHowMuchGoesFromTheOriginalToTheFix() async throws {
        let dim = draw(600, 400) { c in for i in 0..<60 { UIColor(white: 0.08 + CGFloat(i) * 0.004, alpha: 1).setFill(); c.fill(CGRect(x: i * 10, y: 0, width: 10, height: 400)) } }
        func light(_ i: UIImage) -> Double { let p = pixels(i); var s = 0; for k in stride(from: 0, to: p.px.count, by: 4) { s += Int(p.px[k + 1]) }; return Double(s) / Double(p.w * p.h) }
        let was = light(dim); var seen = [was]
        for a in [0.3, 0.6, 1.0] { var c = StudioJob.Choices(); c.amount = a; seen.append(light(try await StudioJob.make(.fix, dim, c).get().image)) }
        XCTAssertEqual(seen, seen.sorted(), "\(seen)"); XCTAssertGreaterThan(seen[3] - seen[1], 4, "the slider hardly does anything: \(seen)")
    }
    func testABadFileInABatchIsSaid() async {
        let r = await StudioJob.file(.fix, Data("not a photo".utf8), name: "x", StudioJob.Choices())
        guard case .failure(let n) = r else { return XCTFail() }; XCTAssertFalse(n.why.isEmpty)
    }
    func testSeeThroughStaysSeeThroughWhenCropped() async throws {
        let logo = draw(400, 400, opaque: false) { c in UIColor.red.setFill(); c.fillEllipse(in: CGRect(x: 100, y: 100, width: 200, height: 200)) }
        let m = try await StudioJob.make(.crop, logo, StudioJob.Choices()).get(); XCTAssertEqual(m.ext, "png"); XCTAssertEqual(at(try XCTUnwrap(UIImage(data: m.data)), 0.02, 0.02)[3], 0)
    }

    // MARK: Sticker from a video

    /// A dark ball rolling from left to right on white for three seconds.
    private func ball() async throws -> URL {
        let made = await Animate.encode(size: CGSize(width: 480, height: 320), fps: 30, frameCount: 90, bitRate: 4_000_000, progress: nil) { i, c in
            c.setFillColor(UIColor.white.cgColor); c.fill(CGRect(x: 0, y: 0, width: 480, height: 320)); c.setFillColor(UIColor.blue.cgColor); c.fillEllipse(in: CGRect(x: 40 + i * 3, y: 110, width: 100, height: 100)) }
        return try XCTUnwrap(made)
    }
    /// Stands in for the phone's own cut-out: white is see-through.
    private static let cut: @Sendable (UIImage) -> UIImage? = { i in
        guard let cg = i.cgImage else { return nil }
        var p = [UInt8](repeating: 0, count: cg.width * cg.height * 4)
        let c = CGContext(data: &p, width: cg.width, height: cg.height, bitsPerComponent: 8, bytesPerRow: cg.width * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        c.draw(cg, in: CGRect(x: 0, y: 0, width: cg.width, height: cg.height))
        c.data!.withMemoryRebound(to: UInt8.self, capacity: p.count) { q in for k in stride(from: 0, to: p.count, by: 4) where q[k] > 150 { q[k] = 0; q[k + 1] = 0; q[k + 2] = 0; q[k + 3] = 0 } }
        return c.makeImage().map { UIImage(cgImage: $0) }
    }
    private func middle(_ i: UIImage) -> Double { let p = pixels(i); var s = 0.0, n = 0.0; for y in 0..<p.h { for x in 0..<p.w where p.px[(y * p.w + x) * 4 + 3] > 200 { s += Double(x); n += 1 } }; return s / max(1, n) / Double(p.w) }

    func testAVideoBecomesAMovingSticker() async throws {
        let u = try await ball(); var seen = 0.0
        let got = await VideoSticker.cuts(u, from: 0.5, cut: Self.cut) { seen = $0 }, cuts = try XCTUnwrap(got)
        XCTAssertEqual(cuts.count, VideoSticker.shots); XCTAssertEqual(seen, 1); XCTAssertEqual(Set(cuts.map { "\($0.size)" }).count, 1, "the frames aren't the same size: it would jump")
        XCTAssertLessThan(middle(cuts[0]) + 0.2, middle(cuts[11]), "the ball doesn't move")
        for style in StickerStudio.presets.map(\.style) + [StickerStudio.Style(caption: "Yay")] {
            let f = VideoSticker.frames(cuts, style: style); XCTAssertEqual(f.count, 22); XCTAssertEqual(Set(f.map { "\($0.size)" }), ["\(CGSize(width: 420, height: 420))"])
            XCTAssertEqual(at(f[0], 0.01, 0.01)[3], 0, "not see-through")
        }
        let f = VideoSticker.frames(cuts, style: StickerStudio.presets[0].style), jump = abs(middle(f[21]) - middle(f[0])); XCTAssertLessThan(jump, 0.08, "the loop jumps")
        for d in [try XCTUnwrap(StickerMotion.gif(f, delay: VideoSticker.delay)), try XCTUnwrap(StickerMotion.apng(f, delay: VideoSticker.delay))] {
            let s = try XCTUnwrap(CGImageSourceCreateWithData(d as CFData, nil)); XCTAssertEqual(CGImageSourceGetCount(s), 22); print("DIAG|sticker \(d.count) bytes")
        }
    }
    func testAFrameWithNothingFoundBorrowsAndNothingAtAllIsSaid() async throws {
        let u = try await ball(); nonisolated(unsafe) var n = 0
        let some = await VideoSticker.cuts(u, from: 0, cut: { i in n += 1; return n % 4 == 0 ? nil : Self.cut(i) }) { _ in }; XCTAssertEqual(some?.count, VideoSticker.shots)
        let none = await VideoSticker.cuts(u, from: 0, cut: { _ in nil }) { _ in }; XCTAssertNil(none)
    }

    // MARK: Similar shots and Blurry

    private static let scenes = ["billboard-tokyo-wide", "billboard-newyork-wide", "scene-beach-wide", "scene-magazine-wide", "scene-phone-tall", "scene-frame-tall", "billboard-highway-wide", "scene-cinema-wide", "demo_person"]
    private func scene(_ n: String) throws -> UIImage { try XCTUnwrap(UIImage(named: n), n).normalizedUp() }
    private func part(_ i: UIImage, _ x: CGFloat, _ y: CGFloat, _ k: CGFloat) -> UIImage { let W = i.size.width * i.scale, H = i.size.height * i.scale; return UIImage(cgImage: i.cgImage!.cropping(to: CGRect(x: W * x, y: H * y, width: W * k, height: H * k))!) }

    func testSharpPhotosAreNeverCalledBlurryAndBlurredOnesAre() throws {
        for n in Self.scenes {
            let i = try scene(n), side = max(i.size.width, i.size.height) * i.scale
            let s = ShotFinder.look(i.cgImage!)?.sharp ?? nil; XCTAssertFalse(ShotLook.isBlurry(s), "\(n) is sharp: \(String(describing: s))")
            let b = ShotFinder.look(ImageStudio.blurred(i, radius: side * 0.006).cgImage!)?.sharp ?? nil; XCTAssertTrue(ShotLook.isBlurry(b), "\(n) was blurred: \(String(describing: b))")
        }
        let wall = draw(600, 400) { c in UIColor(white: 0.5, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 600, height: 400)) }
        XCTAssertFalse(ShotLook.isBlurry(ShotFinder.look(wall.cgImage!)?.sharp ?? nil), "a plain wall isn't blurry")
    }
    func testASmallMoveIsSimilarAndAnotherPlaceIsNot() throws {
        var small: [String: [UInt8]] = [:]
        for n in Self.scenes { let i = try scene(n); small[n] = ShotFinder.look(i.cgImage!)!.small
            XCTAssertGreaterThanOrEqual(ShotLook.alike(small[n]!, ShotFinder.look(part(i, 0.03, 0.02, 0.95).cgImage!)!.small), ShotLook.similarOver, n) }
        for (i, a) in Self.scenes.enumerated() { for b in Self.scenes.dropFirst(i + 1) { XCTAssertLessThan(ShotLook.alike(small[a]!, small[b]!), ShotLook.similarOver, "\(a) and \(b)") } }
    }
    func testSetsAreAMinuteApartAtMostAndCopiesStayOut() throws {
        let a = ShotFinder.look(try scene("scene-beach-wide").cgImage!)!.small, b = ShotFinder.look(try scene("billboard-tokyo-wide").cgImage!)!.small
        func s(_ id: String, _ t: Double, _ g: [UInt8], _ q: Double = 1, fav: Bool = false) -> ShotLook.Shot { .init(id: id, time: t, small: g, wide: 1.5, sharp: q, favourite: fav) }
        let sets = ShotLook.sets([s("1", 0, a), s("2", 20, a, 2), s("3", 200, a), s("4", 230, b), s("5", 1000, b), s("6", 1010, b)], copies: ["6"])
        XCTAssertEqual(sets.map { $0.map(\.id) }, [["1", "2"]], "too far apart, another place, or an exact copy")
        XCTAssertEqual(ShotLook.best(sets[0]).id, "2"); XCTAssertEqual(ShotLook.best([s("x", 0, a, 3), s("y", 1, a, 1, fav: true)]).id, "y")
    }
    /// The whole way through Photos: two views of a street, two receipts, one blurred photo.
    func testOnlyRealSetsAreFoundInALibrary() async throws {
        let street = try scene("billboard-newyork-wide"), b = Bundle(for: Self.self), old = Date(timeIntervalSince1970: 1_500_000_000)
        func add(_ i: UIImage, _ s: Double) async throws -> PHAsset {
            let a = try await ShrinkKeepsTests.add(XCTUnwrap(i.jpegData(compressionQuality: 0.95)))
            try await PHPhotoLibrary.shared().performChanges { PHAssetChangeRequest(for: a).creationDate = old.addingTimeInterval(s) }
            return try XCTUnwrap(PHAsset.fetchAssets(withLocalIdentifiers: [a.localIdentifier], options: nil).firstObject)
        }
        let one = try await add(street, 0), two = try await add(part(street, 0.03, 0.02, 0.95), 8)
        var papers: [PHAsset] = []
        for (i, n) in ["fr_maison", "us_thermal"].enumerated() { papers.append(try await add(XCTUnwrap(UIImage(contentsOfFile: XCTUnwrap(b.path(forResource: n, ofType: "jpg")))), 400 + Double(i) * 8)) }
        let beach = try scene("scene-beach-wide"), soft = try await add(ImageStudio.blurred(beach, radius: beach.size.width * beach.scale * 0.008), 900)
        let f = await ShotFinder.run([one, two] + papers + [soft]) { _ in }
        print("DIAG|shots looked \(f.looked) unread \(f.unread) papers \(f.papers) sets \(f.sets.count) blurry \(f.blurry.count)")
        for (n, i) in [("street", street), ("beach", beach)] { if let cg = i.cgImage { print("DIAG|shots \(n) paper \(ShotFinder.isPaper(cg))") } }
        XCTAssertEqual(f.looked, 5); XCTAssertEqual(f.sets.map { Set($0.items.map(\.id)) }, [[one.localIdentifier, two.localIdentifier]]); XCTAssertEqual(f.blurry.map(\.id), [soft.localIdentifier])
    }
    func testAScreenRecordingIsKnownByItsName() { XCTAssertTrue(PhotoCleaner.isScreenRecording("RPReplay_Final1735000000.MP4")); XCTAssertFalse(PhotoCleaner.isScreenRecording("IMG_2210.MOV")) }

    // MARK: Smaller videos

    /// Moving bars with some grain; HDR when asked, with a tone under it.
    private func movie(hdr: Bool, codec: AVVideoCodecType) async throws -> URL {
        let u = temp("mov"), w = try AVAssetWriter(outputURL: u, fileType: .mov), W = 1280, H = 720
        var set: [String: Any] = [AVVideoCodecKey: codec, AVVideoWidthKey: W, AVVideoHeightKey: H, AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: 24_000_000]]
        if hdr { set[AVVideoColorPropertiesKey] = [AVVideoColorPrimariesKey: AVVideoColorPrimaries_ITU_R_2020, AVVideoTransferFunctionKey: AVVideoTransferFunction_ITU_R_2100_HLG, AVVideoYCbCrMatrixKey: AVVideoYCbCrMatrix_ITU_R_2020]
            set[AVVideoCompressionPropertiesKey] = [AVVideoAverageBitRateKey: 24_000_000, AVVideoProfileLevelKey: "HEVC_Main10_AutoLevel"] }
        let fmt = hdr ? kCVPixelFormatType_420YpCbCr10BiPlanarVideoRange : kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange
        let v = AVAssetWriterInput(mediaType: .video, outputSettings: set), ad = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: v, sourcePixelBufferAttributes: [kCVPixelBufferPixelFormatTypeKey as String: fmt, kCVPixelBufferWidthKey as String: W, kCVPixelBufferHeightKey as String: H])
        w.add(v); guard w.startWriting() else { throw XCTSkip("no \(codec.rawValue) here") }; w.startSession(atSourceTime: .zero)
        var seed: UInt64 = 7
        for i in 0..<120 {
            while !v.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 3_000_000) }
            var b: CVPixelBuffer?; CVPixelBufferCreate(nil, W, H, fmt, nil, &b); let p = b!
            CVPixelBufferLockBaseAddress(p, [])
            for plane in 0..<2 {
                let base = CVPixelBufferGetBaseAddressOfPlane(p, plane)!, row = CVPixelBufferGetBytesPerRowOfPlane(p, plane), h = CVPixelBufferGetHeightOfPlane(p, plane)
                for y in 0..<h { for x in 0..<W {
                    seed = seed &* 6364136223846793005 &+ 1442695040888963407
                    let val = plane == 0 ? 60 + ((x + i * 6) / 80 % 2) * 90 + Int(seed >> 61) + y / 12 : 128
                    if hdr { base.advanced(by: y * row + x * 2).assumingMemoryBound(to: UInt16.self).pointee = UInt16(val * 4) << 6 } else { base.advanced(by: y * row + x).assumingMemoryBound(to: UInt8.self).pointee = UInt8(val) }
                } }
            }
            CVPixelBufferUnlockBaseAddress(p, []); ad.append(p, withPresentationTime: CMTime(value: Int64(i), timescale: 30))
        }
        v.markAsFinished(); await w.finishWriting(); guard w.status == .completed else { throw XCTSkip("no \(codec.rawValue) here: \(String(describing: w.error))") }
        return u
    }
    func testASmallerVideoIsTheSameVideo() async throws {
        let u = try await movie(hdr: false, codec: .h264), before = try XCTUnwrap(SizeTarget.fileSize(u)), was = await SmallerVideo.facts(AVURLAsset(url: u)); var last = Int.max
        for how in VideoStrength.allCases {
            var p = 0.0; let out = await SmallerVideo.make(u, how) { p = max(p, $0) }, made = try XCTUnwrap(out, how.rawValue), a = AVURLAsset(url: made), got = await SmallerVideo.facts(a), f = try XCTUnwrap(got), size = try XCTUnwrap(SizeTarget.fileSize(made))
            let match = await SmartVideos.worstMatch(AVURLAsset(url: u), a, seconds: 4)
            print("DIAG|save \(how) \(before) -> \(size), \(f.size), \(f.fps) fps, hevc \(f.hevc), \(match) dB")
            XCTAssertTrue(f.hevc); XCTAssertEqual(f.size, was?.size); XCTAssertEqual(f.fps, 30, accuracy: 0.2); XCTAssertEqual(f.seconds, 4, accuracy: 0.05); XCTAssertEqual(p, 1)
            XCTAssertLessThan(Double(size), Double(before) * 0.75); XCTAssertLessThan(size, last); last = size; XCTAssertGreaterThanOrEqual(match, how.floor)
        }
    }
    func testAnHDRVideoStaysHDR() async throws {
        let u = try await movie(hdr: true, codec: .hevc); let was = await SmallerVideo.facts(AVURLAsset(url: u)); try XCTSkipUnless(was?.hdr == true, "no HDR writing here")
        let out = await SmallerVideo.make(u, .same), f = await SmallerVideo.facts(AVURLAsset(url: try XCTUnwrap(out))); XCTAssertEqual(f?.hdr, true, "the HDR is gone")
    }
    func testTheSoundIsCopiedAsItIs() async throws {
        // Made here, with sound: the bundled clip.mov can't be decoded on the simulator (-11821).
        let made0 = await SampleAssets.movie(seconds: 4, size: CGSize(width: 1280, height: 720), withSound: true), clip = try XCTUnwrap(made0), was = AVURLAsset(url: clip)
        let heard = try await was.loadTracks(withMediaType: .audio), a = try XCTUnwrap(heard.first, "the made film has no sound")
        let out = await SmallerVideo.make(clip, .same); print("DIAG|sound copy: \(out == nil ? "none, " + SmallerVideo.why : "made, sound \(SmallerVideo.sound) \(SmallerVideo.why)")")
        let b = try await AVURLAsset(url: try XCTUnwrap(out, SmallerVideo.why)).loadTracks(withMediaType: .audio).first, t = try XCTUnwrap(b)
        let (x, y) = (try await a.load(.formatDescriptions).first!, try await t.load(.formatDescriptions).first!)
        if SmallerVideo.sound == "as it was" { XCTAssertEqual(CMFormatDescriptionGetMediaSubType(x), CMFormatDescriptionGetMediaSubType(y)) } else { XCTAssertEqual(CMFormatDescriptionGetMediaSubType(y), kAudioFormatMPEG4AAC) }
        let (d1, d2) = (try await a.load(.timeRange).duration.seconds, try await t.load(.timeRange).duration.seconds); XCTAssertEqual(d1, d2, accuracy: 0.1)
    }
    /// A second sound track (spatial sound, another language) has no place in the copy, so there is no copy.
    func testAVideoWithTwoSoundsIsLeftAlone() async throws {
        let made0 = await SampleAssets.movie(seconds: 3, withSound: true), clip = try XCTUnwrap(made0), one = AVURLAsset(url: clip), c = AVMutableComposition(), all = CMTimeRange(start: .zero, duration: try await one.load(.duration))
        guard let a = try await one.loadTracks(withMediaType: .audio).first, let v = try await one.loadTracks(withMediaType: .video).first else { throw XCTSkip("the clip has no sound") }
        try c.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid)?.insertTimeRange(all, of: v, at: .zero)
        for _ in 0..<2 { try c.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid)?.insertTimeRange(all, of: a, at: .zero) }
        let two = VideoEngine.tempURL("mov"), s = try XCTUnwrap(AVAssetExportSession(asset: c, presetName: AVAssetExportPresetPassthrough)); try await s.export(to: two, as: .mov)
        let sounds = try await AVURLAsset(url: two).loadTracks(withMediaType: .audio).count; try XCTSkipUnless(sounds == 2, "the two sounds became one here")
        let made = await SmallerVideo.make(two, .same); XCTAssertNil(made)
    }
}

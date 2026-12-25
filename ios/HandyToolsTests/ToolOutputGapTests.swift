import XCTest
import AVFoundation
import CoreImage
import PDFKit
@testable import HandyTools

/// 22 Dec: the finished result of tools that had no test of it: a scrubbed video, every meme look, a video in another container,
/// a photo on a new background, a hidden chat, a page read aloud, the back of a licence.
final class ToolOutputGapTests: XCTestCase {
    private func words(_ img: UIImage) -> String { DocEngine.recognize(img).map(\.text).joined(separator: " ") }
    private func digits(_ s: String) -> String { s.filter(\.isNumber) }
    private func rgb(_ img: UIImage, _ fx: CGFloat, _ fy: CGFloat) throws -> [Int] {
        let cg = try XCTUnwrap(img.normalizedUp().cgImage)
        let one = try XCTUnwrap(cg.cropping(to: CGRect(x: fx * CGFloat(cg.width - 1), y: fy * CGFloat(cg.height - 1), width: 1, height: 1)))
        var px = [UInt8](repeating: 0, count: 4)
        let c = try XCTUnwrap(CGContext(data: &px, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        c.draw(one, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        return px.prefix(3).map(Int.init)
    }
    private func near(_ a: [Int], _ b: [Int], _ why: String, by: Int = 24, line: UInt = #line) { XCTAssertTrue(zip(a, b).allSatisfy { abs($0 - $1) <= by }, "\(why): \(a), not \(b)", line: line) }
    private func card(_ lines: [String], _ size: CGSize = CGSize(width: 1280, height: 720), font: CGFloat = 64) -> UIImage {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1
        return UIGraphicsImageRenderer(size: size, format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: size))
            for (i, l) in lines.enumerated() { (l as NSString).draw(at: CGPoint(x: 80, y: 80 + CGFloat(i) * font * 2), withAttributes: [.font: UIFont.boldSystemFont(ofSize: font), .foregroundColor: UIColor.black]) }
        }
    }
    private func frames(_ url: URL, _ times: [Double]) async throws -> [UIImage] {
        let g = AVAssetImageGenerator(asset: AVURLAsset(url: url)); g.appliesPreferredTrackTransform = true
        g.requestedTimeToleranceBefore = .zero; g.requestedTimeToleranceAfter = CMTime(value: 1, timescale: 10)
        var out: [UIImage] = []
        for t in times { out.append(UIImage(cgImage: try await g.image(at: CMTime(seconds: t, preferredTimescale: 600)).image)) }
        return out
    }

    // MARK: Privacy Scrubber, video

    func testAScrubbedVideoHidesTheNumberInEveryPartAndKeepsTheRest() async throws {
        let clip = await BeatReel.clip(from: card(["      Garden party on Sunday", "      Call 312 555 0199"], font: 50))   // clear of the edges: the clip slowly moves in
        let made = try XCTUnwrap(clip), seconds = try await AVURLAsset(url: made).load(.duration).seconds
        let shown = try await frames(made, [0.1])
        XCTAssertTrue(digits(words(shown[0])).contains("3125550199"), "The test's own video has to show the number")
        let scrubbed = await Scrubber.scrubVideo(made), out = try XCTUnwrap(scrubbed), asset = AVURLAsset(url: out)
        let after = try await asset.load(.duration).seconds; XCTAssertEqual(after, seconds, accuracy: 0.2)
        let times = [0.1, seconds * 0.3, seconds * 0.6, seconds - 0.2], source = try await frames(made, times)
        for (i, f) in try await frames(out, times).enumerated() {
            XCTAssertTrue(words(source[i]).lowercased().contains("garden"), "the test's own frame \(i) has to show it")
            let w = words(f); XCTAssertFalse(digits(w).contains("5550199"), "frame \(i): \(w)"); XCTAssertTrue(w.lowercased().contains("garden"), "frame \(i) lost what wasn't private: \(w)")
        }
        let meta = try await asset.load(.metadata); XCTAssertTrue(meta.isEmpty, "\(meta.compactMap(\.identifier))")
    }

    func testAScrubbedVideoKeepsItsSound() async throws {
        let film = await SampleAssets.movie(seconds: 3, size: CGSize(width: 640, height: 360), withSound: true)
        let scrubbed = await Scrubber.scrubVideo(try XCTUnwrap(film)), asset = AVURLAsset(url: try XCTUnwrap(scrubbed))
        let sounds = try await asset.loadTracks(withMediaType: .audio).count, pictures = try await asset.loadTracks(withMediaType: .video)
        XCTAssertEqual(sounds, 1); let size = try await XCTUnwrap(pictures.first).load(.naturalSize); XCTAssertEqual(size, CGSize(width: 640, height: 360))
    }

    // MARK: Meme Maker

    func testEveryMemeLookShowsBothLinesAndThePhoto() throws {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1
        let photo = UIGraphicsImageRenderer(size: CGSize(width: 1200, height: 900), format: f).image { c in UIColor(red: 0.1, green: 0.55, blue: 0.3, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 1200, height: 900)) }
        for look in MemeLayouts.looks {
            let img = MemeLayouts.render(photo, top: "Monday again", bottom: "send coffee now", look: look.id)
            let said = words(img).lowercased()
            for w in ["monday", "again", "send", "coffee"] { XCTAssertTrue(said.contains(w), "\(look.id): \u{201C}\(w)\u{201D} isn't readable in \(said)") }
            XCTAssertEqual(img.size.width * img.scale, 1080, accuracy: 2, look.id)
            var green = 0
            for y in stride(from: 0.05, to: 1.0, by: 0.05) { for x in [0.2, 0.5, 0.8] { let p = try rgb(img, x, y); if p[1] > p[0] + 40, p[1] > p[2] + 20 { green += 1 } } }
            XCTAssertGreaterThan(green, 18, "\(look.id): the photo is hardly there")
        }
    }

    /// Words long enough to be a sentence, and none at all: nothing runs off the picture and nothing breaks.
    func testMemesWithLongAndEmptyWords() {
        let long = "When you finally sit down after cleaning the whole kitchen and someone opens the fridge"
        for look in MemeLayouts.looks {
            let said = words(MemeLayouts.render(SampleAssets.photo(), top: long, bottom: "", look: look.id)).lowercased()
            for w in ["finally", "fridge"] { XCTAssertTrue(said.contains(w), "\(look.id): \(w) is cut off in \(said)") }
            XCTAssertGreaterThan(MemeLayouts.render(SampleAssets.photo(), top: "", bottom: "", look: look.id).size.height, 100, look.id)
        }
    }

    // MARK: Format Fixer, video

    func testAVideoInAnotherContainerIsTheSameVideo() async throws {
        let film = await SampleAssets.movie(seconds: 3, size: CGSize(width: 640, height: 360), withSound: true), src = try XCTUnwrap(film)
        for (type, ext) in [(AVFileType.mov, "mov"), (.m4v, "m4v"), (.mp4, "mp4")] {
            let made = await VideoEngine.convertContainer(src, type: type, ext: ext), out = try XCTUnwrap(made, ext), a = AVURLAsset(url: out)
            XCTAssertEqual(out.pathExtension, ext)
            let s = try await a.load(.duration).seconds, sound = try await a.loadTracks(withMediaType: .audio).count, plays = try await a.load(.isPlayable)
            XCTAssertEqual(s, 3, accuracy: 0.15, ext); XCTAssertEqual(sound, 1, ext); XCTAssertTrue(plays, ext)
            let head = try FileHandle(forReadingFrom: out).read(upToCount: 12) ?? Data(), brand = String(decoding: head.suffix(4), as: UTF8.self)
            XCTAssertEqual(ext == "mov" ? brand == "qt  " : brand != "qt  ", true, "\(ext) is really \(brand)")
        }
        let sound = await VideoEngine.extractAudio(src), only = AVURLAsset(url: try XCTUnwrap(sound))
        let v = try await only.loadTracks(withMediaType: .video).count, s = try await only.load(.duration).seconds; XCTAssertEqual(v, 0); XCTAssertEqual(s, 3, accuracy: 0.2)
        let mute = await SampleAssets.movie(seconds: 1), none = await VideoEngine.extractAudio(try XCTUnwrap(mute)); XCTAssertNil(none, "No sound to take: say so, never a silent file")
    }

    // MARK: Photo Studio, backgrounds

    func testASubjectOnANewBackgroundKeepsItsOwnColour() throws {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = false
        let subject = UIGraphicsImageRenderer(size: CGSize(width: 600, height: 800), format: f).image { _ in UIColor.red.setFill(); UIBezierPath(ovalIn: CGRect(x: 150, y: 200, width: 300, height: 400)).fill() }
        let plain = ImageStudio.composite(subject, on: .white)
        XCTAssertEqual(plain.size, CGSize(width: 600, height: 800)); near(try rgb(plain, 0.5, 0.5), [255, 0, 0], "the subject"); near(try rgb(plain, 0.02, 0.02), [255, 255, 255], "the background")
        let wide = UIGraphicsImageRenderer(size: CGSize(width: 2000, height: 500), format: f).image { c in UIColor.blue.setFill(); c.fill(CGRect(x: 0, y: 0, width: 2000, height: 500)) }
        let scene = ImageStudio.composite(subject, onImage: wide, shadow: true)
        XCTAssertEqual(scene.size, CGSize(width: 600, height: 800)); near(try rgb(scene, 0.5, 0.5), [255, 0, 0], "the subject")
        for (x, y) in [(0.01, 0.01), (0.99, 0.01), (0.01, 0.99), (0.99, 0.99)] as [(CGFloat, CGFloat)] { near(try rgb(scene, x, y), [0, 0, 255], "a corner the backdrop has to reach") }
    }

    func testABlurredBackgroundHasNoDarkEdge() throws {
        let photo = card(["ACCOUNT 12345678"]), soft = ImageStudio.blurred(photo, radius: 30)
        XCTAssertEqual(soft.size, photo.size); XCTAssertFalse(digits(words(soft)).contains("12345678"), "Still readable")
        for (x, y) in [(0.0, 0.0), (1, 0), (0, 1), (1, 1), (0.5, 1)] as [(CGFloat, CGFloat)] { near(try rgb(soft, x, y), [255, 255, 255], "edge") }
    }

    // MARK: Long Screenshot

    func testHidingAChatCoversWhatIsPrivateAllTheWayDown() throws {
        let tall = card(["Lunch tomorrow?", "Sure, call 312 555 0199", "", "", "", "", "", "", "", "", "Bring the blue folder", "Send it to maya@northwind.com"], CGSize(width: 1170, height: 2600), font: 56)
        let r = try XCTUnwrap(StitchExtras.hidePersonal(tall)), said = words(r.image)
        XCTAssertGreaterThanOrEqual(r.hidden, 2); XCTAssertEqual(r.image.size.height * r.image.scale, 2600, accuracy: 1)
        XCTAssertFalse(digits(said).contains("5550199"), said); XCTAssertFalse(said.lowercased().contains("northwind"), said)
        for w in ["lunch", "blue", "folder"] { XCTAssertTrue(said.lowercased().contains(w), "\(w) wasn't private: \(said)") }
    }

    // MARK: See & Read

    func testAPDFIsReadOutWholeAlsoWhenItIsAScan() throws {
        let page = CGRect(x: 0, y: 0, width: 595, height: 842)
        func file(_ d: Data) throws -> URL { let u = FileManager.default.temporaryDirectory.appendingPathComponent("read-\(UUID().uuidString).pdf"); try d.write(to: u); return u }
        let typed = UIGraphicsPDFRenderer(bounds: page).pdfData { c in
            for w in ["The first page is about the river and its bridges.", "The second page is about the market on Saturday."] { c.beginPage(); (w as NSString).draw(in: page.insetBy(dx: 60, dy: 60), withAttributes: [.font: UIFont.systemFont(ofSize: 20)]) }
        }
        let said = ReadSource.fromPDF(try file(typed)); XCTAssertTrue(said.contains("bridges") && said.contains("market"), said)
        XCTAssertTrue(said.range(of: "bridges")!.lowerBound < said.range(of: "market")!.lowerBound, "In page order")
        let scan = UIGraphicsPDFRenderer(bounds: page).pdfData { c in c.beginPage(); card(["Dear neighbours, the water", "is off on Tuesday morning."], CGSize(width: 1240, height: 1754)).draw(in: page) }
        let read = ReadSource.fromPDF(try file(scan)).lowercased(); XCTAssertTrue(read.contains("water") && read.contains("tuesday"), read)
        XCTAssertEqual(ReadSource.fromPDF(try file(Data("not a pdf".utf8))), "")
    }

    func testAWebPageIsReadWithoutItsMenusAndScripts() {
        let body = (1...4).map { "<p>Paragraph \($0) tells how the old lighthouse was moved inland, one careful metre at a time.</p>" }.joined()
        let said = ReadSource.extract(html: "<html><head><style>p{color:red}</style><script>track('visit')</script></head><body><nav><ul><li>Subscribe to our newsletter today please</li></ul></nav><h1>The lighthouse that walked</h1>\(body)<footer><p>All rights reserved by the publisher of this page.</p></footer></body></html>")
        XCTAssertTrue(said.contains("The lighthouse that walked") && said.contains("Paragraph 4"), said)
        for w in ["Subscribe", "track", "color", "rights reserved", "<"] { XCTAssertFalse(said.contains(w), "\(w) is read out: \(said)") }
    }

    // MARK: Car Accident Kit

    func testTheBackOfALicenceIsRead() async throws {
        let text = "@\n\u{1E}\rANSI 636035080002DL00410263DLDAQS12345678901\nDCSSAMPLE\nDACMAYA\nDBB03141990\n"
        let f = try XCTUnwrap(CIFilter(name: "CIPDF417BarcodeGenerator")); f.setValue(Data(text.utf8), forKey: "inputMessage")
        let code = try XCTUnwrap(f.outputImage).transformed(by: CGAffineTransform(scaleX: 4, y: 4)), cg = try XCTUnwrap(CIContext().createCGImage(code, from: code.extent))
        let fmt = UIGraphicsImageRendererFormat.default(); fmt.scale = 1
        let photo = UIGraphicsImageRenderer(size: CGSize(width: cg.width + 200, height: cg.height + 200), format: fmt).image { c in UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: cg.width + 200, height: cg.height + 200)); UIImage(cgImage: cg).draw(at: CGPoint(x: 100, y: 100)) }
        let got = await AccidentKit.barcode(in: photo); XCTAssertTrue(got?.contains("S12345678901") == true && got?.contains("MAYA") == true, got ?? "nothing read")
        let none = await AccidentKit.barcode(in: SampleAssets.photo()); XCTAssertNil(none)
    }
}

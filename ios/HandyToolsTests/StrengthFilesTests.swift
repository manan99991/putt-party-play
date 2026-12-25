import XCTest
import AVFoundation
import CryptoKit
import ImageIO
import PDFKit
@testable import HandyTools

/// Batch 3: labels, the cart, format changes, GIF speed, long screenshots, many recordings named at once, and the Vault.
final class StrengthFilesTests: XCTestCase {
    // MARK: Price Check

    func testALabelsAllergensAreWholeWordsInNineLanguages() {
        func has(_ t: String) -> Set<String> { Set(LabelDecode.decode(t).allergens) }
        func names(_ n: String...) -> Set<String> { Set(n.map { L($0) }) }
        XCTAssertEqual(has("Eggplant, buckwheat flour, coconut milk, nutmeg, butternut squash, crabapple"), [])
        XCTAssertEqual(has("CONTAINS: SOY\nMILK"), names("Soy", "Milk")); XCTAssertEqual(has("Contains soy, milk"), names("Soy", "Milk"))
        XCTAssertEqual(has("Gluten-free oats, almond milk"), names("Tree nuts"))
        XCTAssertEqual(has("peanut butter, sesame oil, mustard seed, celery salt, sodium metabisulfite"), names("Peanuts", "Sesame", "Mustard", "Celery", "Sulphites"))
        XCTAssertEqual(has("Zutaten: Weizenmehl, Vollmilchpulver, Hühnereiweiß, Sellerie."), names("Gluten", "Milk", "Egg", "Celery"))
        XCTAssertEqual(has("Zutaten: Kokosmilch, Kakaobutter, Milchsäure. Eiweiß 5 g"), [])
        XCTAssertEqual(has("Ingrédients : farine de blé, beurre, œufs, lait de coco"), names("Gluten", "Milk", "Egg"))
        XCTAssertEqual(has("Harina de trigo, leche en polvo, huevo"), names("Gluten", "Milk", "Egg"))
        XCTAssertEqual(has("Farina di frumento, burro di cacao, latte scremato, nocciole"), names("Gluten", "Milk", "Tree nuts"))
        XCTAssertEqual(has("Farinha de trigo, leite em pó"), names("Gluten", "Milk"))
        XCTAssertEqual(has("सामग्री: गेहूं का आटा, दूध, तिल"), names("Gluten", "Milk", "Sesame"))
        XCTAssertEqual(has("原材料名：小麦粉、豆乳、卵、乳化剤"), names("Gluten", "Egg", "Soy"))
        XCTAssertEqual(has("配料：小麦粉、鸡蛋、大豆油、蛋白质"), names("Gluten", "Egg", "Soy"))
    }
    func testMayContainIsNotSaidToBeInIt() {
        let r = LabelDecode.decode("Contains soy, milk. May contain peanuts and tree nuts."); XCTAssertEqual(Set(r.allergens), [L("Soy"), L("Milk")]); XCTAssertEqual(Set(r.traces), [L("Peanuts"), L("Tree nuts")])
        let broken = LabelDecode.decode("MAY CONTAIN TRACES OF\nNUTS CONTAINS MILK"); XCTAssertEqual(broken.allergens, [L("Milk")], "what it does contain was called a maybe"); XCTAssertEqual(broken.traces, [L("Tree nuts")])
        XCTAssertEqual(Set(LabelDecode.decode("Zucker. Kann Spuren von Haselnüssen und Sesam enthalten.").traces), [L("Tree nuts"), L("Sesame")])
    }
    func testTheCartCountsHowManyAndTheTax() throws {
        let lines = [PriceMath.CartLine(name: "Milk", price: "3,49", count: 2), PriceMath.CartLine(name: "Eggs", price: "2 for $5"), PriceMath.CartLine()]
        let t = PriceMath.cart(lines, taxPercent: 10); XCTAssertEqual(t.goods, 9.48, accuracy: 0.001); XCTAssertEqual(t.tax, 0.95, accuracy: 0.001); XCTAssertEqual(t.total, 10.43, accuracy: 0.001)
        XCTAssertEqual(try JSONDecoder().decode([PriceMath.CartLine].self, from: JSONEncoder().encode(lines)), lines, "the kept cart comes back different")
        XCTAssertTrue(PriceMath.cartText(lines, taxPercent: 0).hasPrefix("Milk × 2")); XCTAssertEqual(PriceMath.cartText(lines, taxPercent: 0).components(separatedBy: "\n").count, 3)
    }

    // MARK: Format Fixer

    private func file(_ d: Data, _ name: String) throws -> URL { let u = ResultFile.spot(name); try d.write(to: u); return u }
    private func pixel(_ cg: CGImage, _ x: CGFloat, _ y: CGFloat) -> [Int] {
        var p = [UInt8](repeating: 0, count: 4)
        let c = CGContext(data: &p, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        c.draw(cg, in: CGRect(x: -x * CGFloat(cg.width), y: -(1 - y) * CGFloat(cg.height), width: CGFloat(cg.width), height: CGFloat(cg.height))); return p.map(Int.init)
    }
    private func plain(_ c: UIColor, _ w: CGFloat = 200, _ h: CGFloat = 120) -> UIImage {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1
        return UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: f).image { x in c.setFill(); x.fill(CGRect(x: 0, y: 0, width: w, height: h)) }
    }

    func testPhotosKeepTheirNameAndBecomeTheKindAsked() async throws {
        let e = try XCTUnwrap(FormatFix.entry(file(XCTUnwrap(ImageStudio.encode(SampleAssets.photo(), as: .heic, quality: 0.9)), "IMG_4788.heic")))
        XCTAssertEqual(e.kind, .image)
        for f in FormatFix.ImageOut.allCases {
            let made = await FormatFix.run([e], look: .init(image: f)); let u = try XCTUnwrap(made.first, f.rawValue); XCTAssertEqual(u.lastPathComponent, "IMG_4788.\(f.ext)")
            if f == .pdf { XCTAssertEqual(PDFDocument(url: u)?.pageCount, 1); continue }
            let type = try XCTUnwrap(CGImageSourceCreateWithURL(u as CFURL, nil).flatMap { CGImageSourceGetType($0) as String? })
            XCTAssertEqual(type, ["JPG": "public.jpeg", "PNG": "public.png", "HEIC": "public.heic", "TIFF": "public.tiff", "GIF": "com.compuserve.gif"][f.rawValue])
        }
    }
    func testSeeThroughPartsAreWhiteInAJPG() async throws {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = false
        let logo = UIGraphicsImageRenderer(size: CGSize(width: 100, height: 100), format: f).image { c in UIColor.red.setFill(); c.fill(CGRect(x: 0, y: 0, width: 50, height: 100)) }
        let made = await FormatFix.run([try XCTUnwrap(FormatFix.entry(file(XCTUnwrap(logo.pngData()), "logo.png")))], look: .init(image: .jpg))
        let cg = try XCTUnwrap(UIImage(contentsOfFile: XCTUnwrap(made.first).path)?.cgImage); XCTAssertGreaterThan(pixel(cg, 0.75, 0.5).prefix(3).min()!, 245, "the see-through half went dark")
    }
    func testSeveralPhotosMakeOnePDFInOrder() async throws {
        let batch = try [UIColor.red, .green, .blue].enumerated().map { i, c in try XCTUnwrap(FormatFix.entry(file(XCTUnwrap(plain(c, i == 1 ? 120 : 200, i == 1 ? 200 : 120).pngData()), "page\(i).png"))) }
        let one = await FormatFix.run(batch, look: .init(image: .pdf)); XCTAssertEqual(one.count, 1)
        let doc = try XCTUnwrap(PDFDocument(url: XCTUnwrap(one.first))); XCTAssertEqual(doc.pageCount, 3)
        for (i, strong) in [0, 1, 2].enumerated() {
            let page = try XCTUnwrap(doc.page(at: i)), p = pixel(try XCTUnwrap(DocEngine.renderPage(page, maxWidth: 300).cgImage), 0.5, 0.5); XCTAssertEqual(p.prefix(3).firstIndex(of: p.prefix(3).max()!), strong, "page \(i + 1): \(p)")
        }
        XCTAssertLessThan(doc.page(at: 1)!.bounds(for: .mediaBox).width, doc.page(at: 1)!.bounds(for: .mediaBox).height)
        let apart = await FormatFix.run(batch, look: .init(image: .pdf, onePDF: false)); XCTAssertEqual(apart.count, 3)
    }
    func testAMovingGIFBecomesAVideoAtItsOwnSpeed() async throws {
        let gif = try XCTUnwrap(tenzyWriteGIF(frames: [UIColor.red, .green, .blue, .white].map { plain($0).cgImage! }, delay: 0.5)), e = try XCTUnwrap(FormatFix.entry(gif, name: "wave"))
        XCTAssertEqual(e.kind, .movingGIF)
        let made = await FormatFix.run([e], look: .init(video: .mp4)); let u = try XCTUnwrap(made.first); XCTAssertEqual(u.lastPathComponent, "wave.mp4")
        let secs = await VideoEngine.duration(u); XCTAssertEqual(secs, 4, accuracy: 0.2, "2 seconds, shown twice")
        let gen = AVAssetImageGenerator(asset: AVURLAsset(url: u)); gen.requestedTimeToleranceBefore = .zero; gen.requestedTimeToleranceAfter = .zero
        let p = pixel(try gen.copyCGImage(at: CMTime(seconds: 0.75, preferredTimescale: 600), actualTime: nil), 0.5, 0.5); XCTAssertGreaterThan(p[1], p[0] + 80, "the second picture isn't on at 0.75 s: \(p)")
    }
    func testALongVideoAsAGIFPlaysAtItsRealSpeed() async throws {
        let frames = (0..<30).map { plain(UIColor(white: CGFloat($0) / 29, alpha: 1), 160, 90).cgImage! }
        let made = await ChainMotion.framesToMP4(frames, fps: 1, size: CGSize(width: 160, height: 90)); let film = try XCTUnwrap(made)
        let made2 = await tenzyGIFFromVideo(url: film, start: 0, duration: 30, fps: 12, speed: 1, maxDim: 160)
        let src = try XCTUnwrap(CGImageSourceCreateWithURL(XCTUnwrap(made2) as CFURL, nil)); var total = 0.0
        for i in 0..<CGImageSourceGetCount(src) { let p = CGImageSourceCopyPropertiesAtIndex(src, i, nil) as? [CFString: Any]; total += ((p?[kCGImagePropertyGIFDictionary] as? [CFString: Any])?[kCGImagePropertyGIFDelayTime] as? Double) ?? 0 }
        XCTAssertEqual(total, 30, accuracy: 2, "a 30-second video plays in \(total) s")
    }

    // MARK: Long Screenshot

    /// A page of numbered lines, and what a phone shows of it from `y` on.
    private func page(_ lines: Int = 200) -> UIImage {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: CGSize(width: 390, height: CGFloat(lines) * 40), format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 390, height: CGFloat(lines) * 40))
let words = "rent boiler Tuesday invoice key garden paid lunch train of the seventeen window at market quiet blue reply Leeds soon parcel".components(separatedBy: " "); var seed: UInt64 = 11
            func pick(_ n: Int) -> Int { seed = seed &* 6364136223846793005 &+ 1442695040888963407; return Int(seed >> 33) % n }
            for i in 0..<lines { ("Line \(i) " + (0..<(1 + pick(4))).map { _ in words[pick(words.count)] }.joined(separator: " ") as NSString).draw(at: CGPoint(x: 12, y: CGFloat(i) * 40 + 9), withAttributes: [.font: UIFont.systemFont(ofSize: 19), .foregroundColor: UIColor.black]) }
        }
    }
    private func shot(_ page: UIImage, _ y: CGFloat, _ h: CGFloat = 700) -> UIImage { UIImage(cgImage: page.cgImage!.cropping(to: CGRect(x: 0, y: y, width: 390, height: h))!) }

    func testTwentyShotsJoinIntoTheWholePage() throws {
        let p = page(), shots = (0..<20).map { shot(p, CGFloat($0) * 380) }, r = try XCTUnwrap(Stitcher.stitchWithSeams(shots))
        XCTAssertEqual(r.loose, []); XCTAssertEqual(r.seams.count, 19); XCTAssertEqual(r.image.size.height, 19 * 380 + 700, accuracy: 60)
        let words = DocEngine.recognize(shot(r.image, r.image.size.height - 700)).map(\.text).joined(separator: " "); XCTAssertTrue(words.contains("Line 19"), words)
    }
    func testAMissingPartIsNamedAndTheOrderChosenIsKept() throws {
        let p = page(), gap = try XCTUnwrap(Stitcher.stitchWithSeams([shot(p, 0), shot(p, 400), shot(p, 2400)], keepOrder: true)); XCTAssertEqual(gap.loose, [2])
        let mine = try XCTUnwrap(Stitcher.stitchWithSeams([shot(p, 400), shot(p, 0)], keepOrder: true)); XCTAssertEqual(mine.loose, [1], "their order was changed back")
        XCTAssertEqual(try XCTUnwrap(Stitcher.stitchWithSeams([shot(p, 400), shot(p, 0)])).loose, [], "picked in any order, it still finds the right one")
    }
    /// A phone's chat: a bar with the clock and the name, bubbles that scroll, and at the bottom the box one types in. `typed`, `day`, `arrow`:
    /// what differs from one shot to the next. (23 Dec, from the Android check: such shots "shared nothing" and the messages came twice.)
    private func chat(_ y: CGFloat, dark: Bool, clock: String, typed: String = "", day: String? = nil, arrow: Bool = false) -> UIImage {
        let W: CGFloat = 1170, H: CGFloat = 2532, top: CGFloat = 330, foot: CGFloat = 230, f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = true
        let ink: UIColor = dark ? .white : .black, bar = UIColor(white: dark ? 0.11 : 0.965, alpha: 1)
        func words(_ s: String, _ x: CGFloat, _ y: CGFloat, _ c: UIColor) { (s as NSString).draw(at: CGPoint(x: x, y: y), withAttributes: [.font: UIFont.systemFont(ofSize: 38), .foregroundColor: c]) }
        return UIGraphicsImageRenderer(size: CGSize(width: W, height: H), format: f).image { c in
            (dark ? UIColor.black : .white).setFill(); c.fill(CGRect(x: 0, y: 0, width: W, height: H))
            let said = "hey are you coming later we moved it to seven bring the blue folder and some chairs if you can thanks see you there no problem on my way".components(separatedBy: " ")
            var at = top - y, seed: UInt64 = 5
            func pick(_ n: Int) -> Int { seed = seed &* 6364136223846793005 &+ 1442695040888963407; return Int(seed >> 33) % n }
            for i in 0..<60 {
                let mine = pick(2) == 0, lines = (0..<(1 + pick(3))).map { _ in (0..<(2 + pick(5))).map { _ in said[pick(said.count)] }.joined(separator: " ") }, h = CGFloat(lines.count) * 48 + 44, w: CGFloat = 720
                let x: CGFloat = mine ? W - 40 - w : 40
                if at + h > top - 60, at < H { (mine ? UIColor.systemBlue : UIColor(white: dark ? 0.16 : 0.91, alpha: 1)).setFill(); UIBezierPath(roundedRect: CGRect(x: x, y: at, width: w, height: h), cornerRadius: 36).fill(); for (n, l) in lines.enumerated() { words(n == 0 ? "\(i + 1). \(l)" : l, x + 30, at + 22 + CGFloat(n) * 48, mine ? .white : ink) } }
                at += h + 18
            }
            bar.setFill(); c.fill(CGRect(x: 0, y: 0, width: W, height: top)); c.fill(CGRect(x: 0, y: H - foot, width: W, height: foot))
            words(clock, 90, 60, ink); words("Sam Rivera", 480, 200, ink); words(typed.isEmpty ? "Message" : typed, 160, H - foot + 48, typed.isEmpty ? .gray : ink)
            if !typed.isEmpty { UIColor.systemBlue.setFill(); c.cgContext.fillEllipse(in: CGRect(x: W - 110, y: H - foot + 35, width: 80, height: 80)) }
            if let day { UIColor(white: 0.8, alpha: 1).setFill(); UIBezierPath(roundedRect: CGRect(x: 450, y: top + 20, width: 270, height: 64), cornerRadius: 30).fill(); words(day, 500, top + 28, .darkGray) }
            if arrow { UIColor(white: 0.92, alpha: 1).setFill(); c.cgContext.fillEllipse(in: CGRect(x: W - 140, y: H - foot - 150, width: 100, height: 100)) }
        }
    }
    func testChatScreenshotsJoinWithoutRepeatingAMessage() throws {
        for dark in [false, true] {
            for (name, step, a, b) in [("same bars", 1100, chat(700, dark: dark, clock: "9:41"), chat(1800, dark: dark, clock: "9:41")),
                                       ("something typed", 1600, chat(700, dark: dark, clock: "9:41", arrow: true), chat(2300, dark: dark, clock: "9:43", typed: "ok see you")),
                                       ("the day over the chat", 1500, chat(700, dark: dark, clock: "9:41", day: "Today", arrow: true), chat(2200, dark: dark, clock: "9:42", typed: "on my", day: "Today")),
                                       ("two lines shared", 1800, chat(700, dark: dark, clock: "9:41"), chat(2500, dark: dark, clock: "9:41", typed: "ok"))] {
                let r = try XCTUnwrap(Stitcher.stitchWithSeams([b, a]))
                print("AUDIT| chat \(dark ? "dark" : "light"), \(name): loose \(r.loose), \(r.image.size.height) of \(2532 + step)")
                XCTAssertEqual(r.loose, [], "\(name): said to share nothing"); XCTAssertEqual(r.image.size.height, CGFloat(2532 + step), accuracy: 3, "\(name): a part comes twice or is missing")
                let read = StitchExtras.cuts(try XCTUnwrap(r.image.cgImage), pageHeight: 1600).flatMap { c in DocEngine.recognize(UIImage(cgImage: r.image.cgImage!.cropping(to: CGRect(x: 0, y: c.minY, width: 1170, height: c.height))!)) }
                let numbers = read.compactMap { l in l.text.range(of: #"^\d{1,2}(?=\.)"#, options: .regularExpression).flatMap { Int(l.text[$0]) } }
                XCTAssertGreaterThan(numbers.count, 12, name); XCTAssertEqual(Set(numbers).count, numbers.count, "\(name): a message twice: \(numbers)")
                if let lo = numbers.min(), let hi = numbers.max() { XCTAssertLessThanOrEqual(hi - lo + 1 - numbers.count, 1, "\(name): messages missing: \(numbers)") }
            }
        }
        let far = try XCTUnwrap(Stitcher.stitchWithSeams([chat(0, dark: false, clock: "9:41"), chat(3400, dark: false, clock: "9:41")], keepOrder: true)); XCTAssertEqual(far.loose, [1], "nothing shared, and that's said")
    }
    /// Messages alike but for their number. A clean screenshot says where they join; a squeezed copy may not, and then it's asked, never guessed.
    func testAJoinThatCouldBeInTwoPlacesIsShownToThePerson() throws {
        func alike(_ y: CGFloat) -> UIImage {
            let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = true
            return UIGraphicsImageRenderer(size: CGSize(width: 1170, height: 2532), format: f).image { c in
                UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 1170, height: 2532))
                for i in 0..<60 { let r = CGRect(x: i % 2 == 0 ? 60 : 410, y: 370 + CGFloat(i) * 180 - y, width: 700, height: 130); (i % 2 == 0 ? UIColor(white: 0.9, alpha: 1) : .systemBlue).setFill(); UIBezierPath(roundedRect: r, cornerRadius: 30).fill()
                    ("Message number \(i + 1) - lorem ipsum dolor" as NSString).draw(at: CGPoint(x: r.minX + 30, y: r.minY + 40), withAttributes: [.font: UIFont.systemFont(ofSize: 36), .foregroundColor: i % 2 == 0 ? UIColor.black : .white]) }
                UIColor(white: 0.95, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 1170, height: 330)); c.fill(CGRect(x: 0, y: 2302, width: 1170, height: 230))
            }
        }
        func squeezed(_ i: UIImage) -> UIImage { let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; let s = CGSize(width: 702, height: 1519); return UIImage(data: UIGraphicsImageRenderer(size: s, format: f).image { _ in i.draw(in: CGRect(origin: .zero, size: s)) }.jpegData(compressionQuality: 0.5)!)! }
        for step in [360, 900, 1500, 1750] {
            let a = alike(500), b = alike(500 + CGFloat(step)), clean = try XCTUnwrap(Stitcher.stitchWithSeams([a, b]))
            XCTAssertEqual(clean.doubt, [], "\(step)"); XCTAssertEqual(clean.image.size.height, CGFloat(2532 + step), accuracy: 3, "\(step)")
            let small = try XCTUnwrap(Stitcher.stitchWithSeams([squeezed(a), squeezed(b)])), want = 1519 + CGFloat(step) * 0.6, right = abs(small.image.size.height - want) <= 4
            print("AUDIT| alike \(step): squeezed \(small.image.size.height) of \(want), doubt \(small.doubt), nothing shared \(small.loose), others \(small.others)")
            XCTAssertTrue(right || !small.doubt.isEmpty || !small.loose.isEmpty, "\(step): joined in the wrong place without a word")
            let hand = try XCTUnwrap(Stitcher.stitchWithSeams([squeezed(a), squeezed(b)], keepOrder: true, placed: [1: Int(Double(step) * 0.6)])); XCTAssertEqual(hand.image.size.height, want, accuracy: 3); XCTAssertEqual(hand.loose, [])
        }
        // Two shots with nothing in common can be slid together too, a step at a time.
        let far = [chat(0, dark: false, clock: "9:41"), chat(3400, dark: false, clock: "9:41")], one = try XCTUnwrap(Stitcher.stitchWithSeams(far, keepOrder: true)), s = try XCTUnwrap(one.shifts[1])
        let moved = try XCTUnwrap(Stitcher.stitchWithSeams(far, keepOrder: true, placed: [1: s - 130])); XCTAssertEqual(moved.image.size.height, one.image.size.height - 130, accuracy: 12)
    }
    func testNoLineOfTextIsCutBetweenPages() throws {
        let cg = try XCTUnwrap(page(60).cgImage), cuts = StitchExtras.cuts(cg, pageHeight: 551); XCTAssertGreaterThan(cuts.count, 4)
        XCTAssertEqual(cuts.reduce(0) { $0 + $1.height }, CGFloat(cg.height), accuracy: 0.5); XCTAssertTrue(cuts.allSatisfy { $0.height <= 551.5 })
        for c in cuts.dropLast() { let row = Stitcher.grayscale(UIImage(cgImage: cg.cropping(to: CGRect(x: 0, y: c.maxY - 1, width: 390, height: 2))!), width: 390); XCTAssertGreaterThan(row.px.min() ?? 0, 200, "a line is cut at \(c.maxY)") }
        XCTAssertEqual(PDFDocument(data: try XCTUnwrap(StitchExtras.pdf(UIImage(cgImage: cg))))?.pageCount, StitchExtras.cuts(cg, pageHeight: (390 * 1.414).rounded()).count)
    }

    // MARK: Name My Audio

    func testSeveralRecordingsAreSavedUnderTheirNamesAndNoneReplacesAnother() async throws {
        var out: [URL] = []
        for (i, name) in ["Plumber quote", "Plumber quote", "Mum: Sunday/lunch"].enumerated() {
            let src = try file(SampleAssets.tone(seconds: 2), "Recording \(i).wav")
            switch await AudioNamer.save(src, tags: AudioTags.Tags(title: name, artist: "Ana", album: "Calls", artwork: AudioTags.coverJPEG(from: SampleAssets.photo()))) {
            case .success(let u): out.append(u)
            case .failure(let f): XCTFail(f.message)
            }
        }
        XCTAssertEqual(Set(out).count, 3); XCTAssertEqual(out.first?.lastPathComponent, "Ana - Plumber quote.m4a")
        for (u, name) in zip(out, ["Plumber quote", "Plumber quote", "Mum: Sunday/lunch"]) {
            let t = await AudioTags.read(u); XCTAssertEqual(t.title, name); XCTAssertEqual(t.artist, "Ana"); XCTAssertNotNil(t.artwork)
            let secs = await VideoEngine.duration(u); XCTAssertEqual(secs, 2, accuracy: 0.2)
        }
    }

    // MARK: Vault

    /// The original is deleted from Photos once this says yes: so a write that stops halfway, or damages a byte, or a list that can't be saved, is a no with nothing left behind.
    @MainActor func testTheVaultOnlyCountsWhatOpensAgainWhole() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("vault-\(UUID().uuidString)", isDirectory: true); try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true); defer { try? FileManager.default.removeItem(at: dir) }
        let key = SymmetricKey(size: .bits256), v = VaultStore(folder: dir), right = VaultStore.put; defer { VaultStore.put = right }; await v.open(with: key)
        let photo = Data((0..<200_000).map { UInt8(truncatingIfNeeded: $0 &* 31) }); let first = await v.keepBlob(photo, kind: .photo, title: "One", ext: "jpg"); XCTAssertNotNil(first)
        let faults: [(String, @Sendable (Data, URL) throws -> Void)] = [
            ("stops halfway without a word", { d, u in if u.lastPathComponent == "index.enc" { try right(d, u) } else { try d.prefix(d.count / 2).write(to: u) } }),
            ("stops halfway and says so", { d, u in if u.lastPathComponent == "index.enc" { try right(d, u) } else { try d.prefix(d.count / 2).write(to: u); throw CocoaError(.fileWriteOutOfSpace) } }),
            ("one byte wrong", { d, u in var x = d; if u.lastPathComponent != "index.enc" { x[x.count / 2] ^= 1 }; try right(x, u) }),
            ("the list can't be saved", { d, u in if u.lastPathComponent == "index.enc" { throw CocoaError(.fileWriteOutOfSpace) }; try right(d, u) })]
        for (name, f) in faults {
            VaultStore.put = f; let a = await v.keepBlob(photo, kind: .photo, title: "Two", ext: "jpg"), b = v.addBlob(photo, kind: .photo, title: "Three", ext: "jpg"); XCTAssertNil(a, name); XCTAssertNil(b, name)
            XCTAssertEqual(v.items.map(\.title), ["One"], name); XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: dir.path).count, 2, "\(name): something was left behind")
        }
        VaultStore.put = right; let again = VaultStore(folder: dir); await again.open(with: key); XCTAssertEqual(again.items.map(\.title), ["One"]); XCTAssertEqual(again.data(for: try XCTUnwrap(again.items.first)), photo)
        print("AUDIT| VAULT \(faults.count) broken writes refused, the first photo whole")
    }

    @MainActor func testTheVaultKeepsWhatWasDeletedForThirtyDaysStillLocked() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("vault-\(UUID().uuidString)", isDirectory: true); try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true); defer { try? FileManager.default.removeItem(at: dir) }
        let key = SymmetricKey(size: .bits256), v = VaultStore(folder: dir); await v.open(with: key); XCTAssertTrue(v.unlocked)
        v.addNote(title: "Boiler", text: "Serviced in May"); v.addSecret(title: "Garage", value: "4471#"); let photo = try XCTUnwrap(v.addBlob(Data("picture".utf8), kind: .photo, title: "Passport", ext: "jpg"))
        v.edit(try XCTUnwrap(v.items.first { $0.kind == .note }).id, title: "Boiler", text: "Serviced in June")
        v.delete(try XCTUnwrap(v.items.first { $0.id == photo })); XCTAssertEqual(v.items.count, 2); XCTAssertEqual(v.deleted.map(\.title), ["Passport"])
        for f in try FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil) { let d = try Data(contentsOf: f); XCTAssertNil(d.range(of: Data("picture".utf8))); XCTAssertNil(d.range(of: Data("4471#".utf8))) }
        // Locked, opened again: still there, and it comes back whole.
        v.lock(); XCTAssertTrue(v.deleted.isEmpty); let again = VaultStore(folder: dir); await again.open(with: key); XCTAssertEqual(again.items.first { $0.kind == .note }?.text, "Serviced in June")
        again.restore(try XCTUnwrap(again.deleted.first)); XCTAssertEqual(again.data(for: try XCTUnwrap(again.items.first { $0.id == photo })), Data("picture".utf8))
        // 31 days after a delete it is shredded.
        again.delete(try XCTUnwrap(again.items.first { $0.id == photo })); again.lock(); await again.open(with: key, now: Date().addingTimeInterval(31 * 86_400)); XCTAssertTrue(again.deleted.isEmpty); XCTAssertEqual(again.items.count, 2)
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: dir.path), ["index.enc"])
        let wrong = VaultStore(folder: dir); await wrong.open(with: SymmetricKey(size: .bits256)); XCTAssertFalse(wrong.unlocked); XCTAssertNotNil(wrong.errorText)
    }
    @MainActor func testASearchNeverGivesASecretAway() {
        let items = [VaultStore.Item(kind: .note, title: "Boiler", text: "Serviced in May"), VaultStore.Item(kind: .secret, title: "Garage", text: "4471#")]
        XCTAssertEqual(VaultStore.find("may", in: items).map(\.title), ["Boiler"]); XCTAssertEqual(VaultStore.find("4471", in: items), []); XCTAssertEqual(VaultStore.find("GAR", in: items).map(\.title), ["Garage"]); XCTAssertEqual(VaultStore.find("", in: items).count, 2)
    }
}

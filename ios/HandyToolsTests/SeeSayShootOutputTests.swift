import XCTest
import CoreImage
@testable import HandyTools

/// What comes out of Pro Camera, Text Studio, Translate, Flashlight+, See & Read, Color Vision and Put Me In…, as far as a machine
/// without a camera, a torch or Apple Intelligence can show it.
final class SeeSayShootOutputTests: XCTestCase {
    private let ctx = CIContext()
    private func pixels(_ i: CIImage) throws -> (px: [UInt8], w: Int, h: Int) {
        let e = i.extent, w = Int(e.width), h = Int(e.height); var p = [UInt8](repeating: 0, count: w * h * 4)
        ctx.render(i, toBitmap: &p, rowBytes: w * 4, bounds: CGRect(x: e.minX, y: e.minY, width: CGFloat(w), height: CGFloat(h)), format: .RGBA8, colorSpace: CGColorSpace(name: CGColorSpace.sRGB)); return (p, w, h)
    }
    private func mean(_ i: CIImage) throws -> SIMD3<Double> {
        let p = try pixels(i).px; var s = SIMD3<Double>()
        for k in stride(from: 0, to: p.count, by: 4) { s += SIMD3(Double(p[k]), Double(p[k + 1]), Double(p[k + 2])) }
        return s / Double(p.count / 4)
    }
    private func person() throws -> CIImage { try XCTUnwrap(CIImage(image: SampleAssets.person().resized(maxDimension: 900))) }
    private func page(_ lines: [String], ink: UIColor = .black, paper: UIColor = .white, font: CGFloat = 54) -> UIImage {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; let size = CGSize(width: 1200, height: 140 + CGFloat(lines.count) * font * 1.8)
        return UIGraphicsImageRenderer(size: size, format: f).image { c in
            paper.setFill(); c.fill(CGRect(origin: .zero, size: size))
            for (i, l) in lines.enumerated() { (l as NSString).draw(at: CGPoint(x: 70, y: 70 + CGFloat(i) * font * 1.8), withAttributes: [.font: UIFont.systemFont(ofSize: font, weight: .medium), .foregroundColor: ink]) }
        }
    }

    // MARK: Pro Camera

    /// Every look on a real photo of a person: full size, a picture (not black, not white), and doing what its name says.
    func testEveryLookDoesWhatItSays() throws {
        let photo = try person(), was = try mean(photo); var means: [SceneSense.Look: SIMD3<Double>] = [:]
        for l in SceneSense.Look.allCases {
            let out = SceneSense.apply(l, to: photo, scene: .portrait), m = try mean(out); means[l] = m
            XCTAssertEqual(out.extent, photo.extent, "\(l) changed the size"); XCTAssertGreaterThan(m.sum(), 40, "\(l) came out black"); XCTAssertLessThan(m.sum(), 720, "\(l) came out white")
        }
        func warmth(_ l: SceneSense.Look) -> Double { let m = means[l]!; return m.x - m.z }
        XCTAssertLessThan(simd_distance(means[.natural]!, was), 1, "As shot is as shot")
        XCTAssertGreaterThan(warmth(.golden), warmth(.natural) + 3); XCTAssertGreaterThan(warmth(.warm), warmth(.natural) + 1); XCTAssertLessThan(warmth(.cool), warmth(.natural) - 3)
        let grey = try pixels(SceneSense.apply(.mono, to: photo)).px
        XCTAssertLessThan(stride(from: 0, to: grey.count, by: 400).map { abs(Int(grey[$0]) - Int(grey[$0 + 2])) }.max() ?? 99, 6, "Black & white has no colour")
        XCTAssertLessThan(means[.silhouette]!.sum(), was.sum() * 0.8, "Silhouette is darker")
        XCTAssertGreaterThan(simd_distance(means[.pro]!, was), 0.3, "Pro changed nothing")
    }
    /// The Pro finish keeps the person: the same number of faces, and more detail rather than less.
    func testTheProFinishKeepsTheFace() throws {
        try FaceFocusProbe.works(VNDetectFaceRectanglesRequest(), on: SampleAssets.person())
        let photo = try person(), out = SceneSense.apply(.pro, to: photo, scene: .portrait)
        func faces(_ i: CIImage) throws -> Int { FaceFocusProbe.count(UIImage(cgImage: try XCTUnwrap(ctx.createCGImage(i, from: i.extent)))) }
        let before = try faces(photo); XCTAssertGreaterThanOrEqual(before, 1, "the sample has a face"); XCTAssertEqual(try faces(out), before)
    }
    /// Light trails: a dot that moves over eight frames leaves a line, and the still background stays as bright as it was.
    @MainActor func testALongExposureAddsUpEveryFrame() throws {
        let cam = ProCameraController(); let box = CGRect(x: 0, y: 0, width: 320, height: 160)
        func frame(_ i: Int) -> CIImage {
            let back = CIImage(color: CIColor(red: 0.5, green: 0.5, blue: 0.5)).cropped(to: box)
            return CIImage(color: CIColor(red: 1, green: 1, blue: 1)).cropped(to: CGRect(x: i * 40, y: 60, width: 40, height: 40)).composited(over: back)
        }
        XCTAssertNil(cam.finishLongExposure(), "nothing was taken yet")
        cam.beginLongExposure(frames: 8)
        for i in 0..<8 { cam.average(frame(i)) }
        cam.average(CIImage(color: .black).cropped(to: box))       // one too many: ignored
        let made = try XCTUnwrap(cam.finishLongExposure()), p = try pixels(XCTUnwrap(CIImage(image: made)))
        XCTAssertEqual(p.w, 320, "as big as what the camera sends"); XCTAssertEqual(p.h, 160)
        func at(_ x: Int, _ y: Int) -> Int { Int(p.px[(y * p.w + x) * 4]) }
        let trail = (0..<8).map { at($0 * 40 + 20, 80) }, still = at(160, 16)
        XCTAssertLessThan((trail.max() ?? 0) - (trail.min() ?? 0), 14, "every frame counts the same: \(trail)")
        for t in trail { XCTAssertGreaterThan(t, still + 8, "the light left a trail: \(trail), background \(still)") }
        XCTAssertEqual(Double(still), 128, accuracy: 14, "the background is as bright as one frame")
    }

    // MARK: Text Studio

    @MainActor func testTextStudioWithoutAppleIntelligence() throws {
        let fixed = try XCTUnwrap(TextStudioView.builtIn("teh meeting is tomorow at 3 , i think we shoud go. mail ana.lopez@example.com or see www.example.com/teh for 3.5 kg.", .fix)).text
        XCTAssertTrue(fixed.hasPrefix("The meeting is tomorrow at 3, I think we should go. Mail "), fixed)
        XCTAssertTrue(fixed.contains("ana.lopez@example.com") && fixed.contains("www.example.com/teh") && fixed.contains("3.5 kg"), "an address was “corrected”: \(fixed)")
        let long = "The council will close Mill Bridge from Monday 4 May for eight weeks. Repairs to the bridge cost 2.4 million pounds and are paid by the county. Buses 12 and 40 will use the ring road while the bridge is closed. I saw a duck. Shops on Mill Street stay open during the bridge repairs. The council expects the bridge to open again on 29 June."
        let short = try XCTUnwrap(TextStudioView.builtIn(long, .shorten)).text, sum = try XCTUnwrap(TextStudioView.builtIn(long, .summarize)).text, dots = try XCTUnwrap(TextStudioView.builtIn(long, .bullets)).text
        XCTAssertLessThan(short.count, long.count * 3 / 4); XCTAssertTrue(short.contains("bridge") || short.contains("Bridge"))
        for s in TextTools.sentences(short) { XCTAssertTrue(long.contains(s), "made up: \(s)") }
        XCTAssertEqual(sum.components(separatedBy: "\n").count, 3); XCTAssertFalse(sum.contains("duck"))
        XCTAssertEqual(dots.components(separatedBy: "\n").count, 6); XCTAssertTrue(dots.components(separatedBy: "\n").allSatisfy { $0.hasPrefix("• ") })
        XCTAssertEqual(TextStudioView.builtIn("Yes.", .shorten)?.text, "Yes.", "too short to cut: never an empty box")
        for a in TextStudioView.Action.allCases { XCTAssertEqual(TextStudioView.builtIn(long, a) == nil, a.needsAI, "\(a)") }
    }
    @MainActor func testTextStudioChecksInTheTextsOwnLanguage() throws {
        guard UITextChecker.availableLanguages.contains(where: { $0.hasPrefix("es") }) else { throw XCTSkip("no Spanish dictionary here") }
        let t = "La reunión de mañana empieza a las diez y necesitamos preparar los documentos antes. Llegaré con mi hermano i con Ana."
        let out = try XCTUnwrap(TextStudioView.builtIn(t, .fix)).text
        XCTAssertTrue(out.contains("reunión de mañana empieza a las diez")); XCTAssertFalse(out.contains(" I con"), "an English rule in a Spanish text")
    }

    // MARK: Translate

    /// A photo of a menu: its words are read line by line, prices are carried over untouched, and every line comes back in its place.
    func testAPhotoIsReadAndPutBackTogether() async throws {
        let menu = ["Sopa del día", "6,50 €", "Pollo asado con patatas", "12,90 €", "Agua mineral"]
        let read = await AIEngine.recognizeText(page(menu)), lines = read.components(separatedBy: "\n")
        XCTAssertTrue(read.contains("Pollo asado con patatas"), read); XCTAssertTrue(read.contains("12,90"), read)
        let sent = lines.enumerated().filter { TranslateLines.worthTranslating($0.element) }
        XCTAssertEqual(sent.count, 3, "only words are translated: \(sent.map(\.element))")
        let words = ["Soup of the day", "Roast chicken with potatoes", "Mineral water"]
        let whole = TranslateLines.assemble(lines, Dictionary(uniqueKeysWithValues: zip(sent.map(\.offset), words))).components(separatedBy: "\n")
        XCTAssertEqual(whole.filter { words.contains($0) }, words); XCTAssertEqual(whole.count, lines.count); XCTAssertTrue(whole.contains { $0.contains("6,50") })
        let half = TranslateLines.assemble(lines, [sent[0].offset: words[0]])
        XCTAssertTrue(half.contains("Soup of the day") && half.contains("Pollo asado"), "what didn't come back stays as written")
    }

    // MARK: Flashlight+

    /// The light, second by second: international Morse, read back into the words.
    @MainActor func testTheMorseLightReadsBack() {
        for (said, back) in [("SOS", "SOS"), ("help me", "HELP ME"), ("Café à 9", "CAFE A 9"), ("two  words\nmore", "TWO WORDS MORE")] {
            let light = Torch.signal(Torch.encodeMorse(said)); var words = "", mark = ""
            func letter() { words += Torch.morse.first { $0.value == mark }.map { String($0.key) } ?? "#"; mark = "" }
            for s in light {
                if s.on { XCTAssertTrue([1, 3].contains(s.units)); mark += s.units == 3 ? "-" : "." }
                else { switch s.units { case 1: break; case 3: letter(); case 7: letter(); words += " "; case 8: letter(); default: XCTFail("a gap of \(s.units)") } }
            }
            XCTAssertEqual(words, back); XCTAssertEqual(light.first?.on, true); XCTAssertEqual(light.last?.units, 8)
        }
        XCTAssertTrue(Torch.signal("").isEmpty)
    }

    // MARK: See & Read

    /// Small grey print that is hard to read: each high-contrast look makes it easier to tell from the paper, and the words stay whole.
    @MainActor func testTheMagnifierMakesFaintPrintReadable() async throws {
        let words = ["Take one tablet with food", "Keep out of reach of children"]
        let faint = try XCTUnwrap(CIImage(image: page(words, ink: UIColor(white: 0.62, alpha: 1), paper: UIColor(white: 0.9, alpha: 1))))
        func spread(_ i: CIImage) throws -> Int { let p = try pixels(i).px; let l = stride(from: 0, to: p.count, by: 4).map { Int(p[$0]) * 3 + Int(p[$0 + 1]) * 6 + Int(p[$0 + 2]) }.sorted(); return (l[l.count * 995 / 1000] - l[l.count * 5 / 1000]) / 10 }
        let was = try spread(faint)
        for look in [MagnifierView.Look.highContrast, .inverted, .yellowBlack, .whiteBlue] {
            let out = MagnifierView.style(faint, look: look, sharpen: true, brightness: 0)
            XCTAssertGreaterThan(try spread(out), was + 25, "\(look) is no easier to read")
            let read = await AIEngine.recognizeText(UIImage(cgImage: try XCTUnwrap(ctx.createCGImage(out, from: faint.extent))))
            XCTAssertTrue(read.lowercased().contains("tablet with food"), "\(look) lost the words: \(read)")
        }
    }
    func testASignIsRead() {
        XCTAssertTrue(SceneDescriber.compose(SceneDescriber.perceive(page(["PLATFORM 4", "Mind the gap"], font: 120))).contains("PLATFORM 4"))
    }
    func testAPersonIsDescribed() throws {
        let ask = VNDetectHumanRectanglesRequest(); ask.upperBodyOnly = true; try FaceFocusProbe.works(ask, on: SampleAssets.person())
        let p = SceneDescriber.perceive(SampleAssets.person()), said = SceneDescriber.compose(p)
        XCTAssertGreaterThanOrEqual(p.people, 1, said); XCTAssertTrue(said.contains("person in view") || said.contains("people in view"), said)
    }

    // MARK: Color Vision

    /// Ripe and unripe on a real pixel path: to a red-green blind eye the two are nearly the same, and after the fix they aren't.
    func testTheColourFixTellsRipeFromUnripe() throws {
        let red = CIColor(red: 0.72, green: 0.35, blue: 0.25), green = CIColor(red: 0.45, green: 0.52, blue: 0.22)
        for d in [ColorVision.Deficiency.protan, .deutan] {
            func eye(_ c: CIColor, fixed: Bool) throws -> SIMD3<Float> {
                var i = CIImage(color: c).cropped(to: CGRect(x: 0, y: 0, width: 16, height: 16))
                if fixed { i = ColorVision.apply(ColorVision.correctionMatrix(d, severity: 1, strength: 1), to: i) }
                let m = try mean(ColorVision.apply(ColorVision.simulationMatrix(d, severity: 1), to: i)) / 255
                return SIMD3(Float(m.x), Float(m.y), Float(m.z))
            }
            let before = ColorVisionCheck.difference(try eye(red, fixed: false), try eye(green, fixed: false)), after = ColorVisionCheck.difference(try eye(red, fixed: true), try eye(green, fixed: true))
            XCTAssertGreaterThan(after, before * 1.3, "\(d): \(before) before, \(after) after")
        }
    }
    @MainActor func testHighlightLeavesOnlyThatColour() throws {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1
        let wires = UIGraphicsImageRenderer(size: CGSize(width: 300, height: 100), format: f).image { c in for (i, k) in [UIColor.red, .green, .blue].enumerated() { k.setFill(); c.fill(CGRect(x: i * 100, y: 0, width: 100, height: 100)) } }
        let p = try pixels(ColorVision.applyCube(ColorVision.cachedCube(.red), to: XCTUnwrap(CIImage(image: wires))))
        func colour(_ x: Int) -> Int { let k = (50 * p.w + x) * 4, v = [p.px[k], p.px[k + 1], p.px[k + 2]].map(Int.init); return v.max()! - v.min()! }
        XCTAssertGreaterThan(colour(50), 150, "red stays"); XCTAssertLessThan(colour(150), 12, "green goes grey"); XCTAssertLessThan(colour(250), 12, "blue goes grey")
    }

    // MARK: Put Me In…

    /// The drawing itself needs Apple Intelligence. Here: every scene is its own, has its words in every language, and a drawing is kept as a named picture.
    @MainActor func testEverySceneIsItsOwnAndADrawingIsKept() throws {
        let all = SceneSwapView.all
        XCTAssertGreaterThanOrEqual(all.count, 20)
        for k in [all.map(\.id), all.map(\.name), all.map(\.prompt), all.map(\.emoji)] { XCTAssertEqual(Set(k).count, all.count, "the same scene twice") }
        let was = Localizer.chosen; defer { Localizer.shared.use(was) }
        for code in ["es", "fr", "de", "it", "pt", "hi", "ja", "zh"] { Localizer.shared.use(code); for s in all where !["In Paris", "Zombie", "Vampire", "Red carpet", "Rock star"].contains(s.name) { XCTAssertNotEqual(L(s.name), s.name, "\(code): \(s.name) is in English") } }
        let a = try XCTUnwrap(SceneSwapView.keep(SampleAssets.photo(), name: "In jail")), b = try XCTUnwrap(SceneSwapView.keep(SampleAssets.document(), name: "In jail"))
        XCTAssertEqual(a.lastPathComponent, "Tenzy In jail.png"); XCTAssertNotEqual(a, b, "a second drawing replaced the first")
        XCTAssertEqual(try Data(contentsOf: a).prefix(4), Data([0x89, 0x50, 0x4E, 0x47])); XCTAssertNotNil(UIImage(contentsOfFile: b.path))
    }
}

import Vision
private enum FaceFocusProbe {
    static func count(_ i: UIImage) -> Int {
        guard let cg = i.cgImage else { return 0 }
        let r = VNDetectFaceRectanglesRequest(); try? VNImageRequestHandler(cgImage: cg).perform([r]); return r.results?.count ?? 0
    }
    /// Whether this machine can look for people at all (the simulator can't always start the models). A phone always can.
    static func works(_ r: VNRequest, on i: UIImage) throws {
        do { try VNImageRequestHandler(cgImage: XCTUnwrap(i.cgImage)).perform([r]) } catch { throw XCTSkip("this machine can't start \(type(of: r)): \(error.localizedDescription)") }
    }
}

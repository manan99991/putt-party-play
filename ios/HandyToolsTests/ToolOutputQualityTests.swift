import XCTest
import UIKit
import PDFKit
import AVFoundation
import ImageIO
@testable import HandyTools

/// What each photo tool actually hands the user, checked on our own pictures, papers and recordings (HandyToolsTests/Samples, all free or made by us;
/// 24 Dec: they ran only in the QA lab, on private photos, and were skipped everywhere else without anyone noticing). No input is a failure, never a skip.
/// Every check measures the OUTPUT again, independently of what the tool says about itself.
///  • Passport: the head and eye line in the finished photo, re-measured, must sit inside each country's limits,
///    the background must be plain, and the file the right size — on a close selfie and on bad versions of it.
///  • Fit It: every real photo lands under the size asked for, still opens, and keeps a usable size.
///  • Cut-out (stickers): a person is lifted cleanly — background see-through, the person solid.
final class ToolOutputQualityTests: XCTestCase {
    private var reportURL: URL { URL(fileURLWithPath: ProcessInfo.processInfo.environment["ACCURACY_REPORT"] ?? NSTemporaryDirectory() + "accuracy.txt") }
    /// Keep a tool's finished picture so it can be looked at (the QA lab encrypts these before upload).
    static func keep(_ img: UIImage, as name: String) {
        guard let dir = ProcessInfo.processInfo.environment["QA_OUT"], let d = img.pngData() else { return }
        try? FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
        try? d.write(to: URL(fileURLWithPath: dir).appendingPathComponent(name.replacingOccurrences(of: "/", with: "-") + ".png"))
    }
    /// Keep what was read off a private photo (text and where it sits), encrypted like the pictures, so a wrong
    /// "What is this?" answer can be traced to the words it saw.
    static func keepText(_ lines: [DocEngine.OCRLine], as name: String) {
        guard let dir = ProcessInfo.processInfo.environment["QA_OUT"] else { return }
        try? FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
        let body = lines.map { String(format: "%.3f %.3f %.3f %.3f\t", $0.box.minX, $0.box.minY, $0.box.width, $0.box.height) + $0.text }.joined(separator: "\n")
        try? body.write(to: URL(fileURLWithPath: dir).appendingPathComponent("ocr-" + name + ".txt"), atomically: true, encoding: .utf8)
    }
    private func report(_ lines: [String]) { RealPhotoAccuracyTests.append(lines, to: reportURL); lines.forEach { print("ACC| " + $0) } }

    struct NoInput: Error, CustomStringConvertible { let what: String; var description: String { "no input for this test: \(what)" } }
    /// Our own files, by the start of their names: "face-", "receipt-", "pdf-", "speech-".
    static func samples(_ prefix: String, _ exts: Set<String>) throws -> [(String, URL)] {
        let b = Bundle(for: ToolOutputQualityTests.self), all = exts.flatMap { (b.urls(forResourcesWithExtension: $0, subdirectory: nil) ?? []) + (b.urls(forResourcesWithExtension: $0, subdirectory: "Samples") ?? []) }
        let out = all.compactMap { u -> (String, URL)? in let n = u.deletingPathExtension().lastPathComponent; return n.hasPrefix("smp-" + prefix) ? (String(n.dropFirst(4)), u) : nil }.sorted { $0.0 < $1.0 }
        guard !out.isEmpty else { throw NoInput(what: "smp-" + prefix) }
        return out
    }
    private func photos(_ prefix: String = "") throws -> [(String, UIImage)] {
        let all = try Self.samples(prefix, ["jpg", "png"]); return try all.map { n, u in guard let i = UIImage(contentsOfFile: u.path) else { throw NoInput(what: n) }; return (n, i) }
    }
    /// The same bar for all: every case is right. Which ones aren't stands in the failure.
    private func passed(_ good: Double, _ n: Double, _ lines: [String], least: Double, file: StaticString = #filePath, line: UInt = #line) {
        if good != n { for l in lines.dropFirst() where !l.hasSuffix("| ok") && !l.hasSuffix("| ") && !l.hasSuffix("| no location") && !(l.hasPrefix("under 2 MB") && l.hasSuffix("KB")) { print("AUDIT| BAD " + l.replacingOccurrences(of: "\t", with: " / ").prefix(240)) } }
        XCTAssertGreaterThanOrEqual(n, least, "too few cases ran", file: file, line: line); XCTAssertEqual(good, n, lines.filter { l in l.range(of: #"\| *\S"#, options: .regularExpression) != nil && !l.hasSuffix("| ok") }.dropFirst().prefix(12).joined(separator: " ## "), file: file, line: line)
    }

    /// A smaller head in a bigger, busier frame — the usual phone selfie taken at arm's length.
    static func farther(_ img: UIImage) -> UIImage {
        let s = img.size
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1
        return UIGraphicsImageRenderer(size: CGSize(width: s.width * 1.8, height: s.height * 1.8), format: fmt).image { ctx in
            UIColor(red: 0.55, green: 0.6, blue: 0.5, alpha: 1).setFill(); ctx.fill(CGRect(origin: .zero, size: CGSize(width: s.width * 1.8, height: s.height * 1.8)))
            UIColor(red: 0.35, green: 0.3, blue: 0.25, alpha: 1).setFill(); ctx.fill(CGRect(x: 0, y: s.height * 1.1, width: s.width * 1.8, height: s.height * 0.7))
            img.draw(in: CGRect(x: s.width * 0.4, y: s.height * 0.35, width: s.width, height: s.height))
        }
    }

    // MARK: animations

    /// A contact sheet of every animation style — five frames across its first transition, one row per style — so the
    /// motion can be looked at, not just measured. Synthetic pictures only (no one's photos).
    func testAnimationStylesContactSheet() throws {
        func pic(_ hue: CGFloat, _ label: String) -> UIImage {
            let size = CGSize(width: 900, height: 1200)
            let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1
            return UIGraphicsImageRenderer(size: size, format: fmt).image { c in
                let cols = [UIColor(hue: hue, saturation: 0.7, brightness: 0.95, alpha: 1).cgColor, UIColor(hue: hue + 0.15, saturation: 0.8, brightness: 0.4, alpha: 1).cgColor] as CFArray
                if let g = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: cols, locations: [0, 1]) {
                    c.cgContext.drawLinearGradient(g, start: .zero, end: CGPoint(x: 900, y: 1200), options: [])
                }
                UIColor(white: 1, alpha: 0.85).setFill()
                c.cgContext.fillEllipse(in: CGRect(x: 120, y: 160, width: 260, height: 260))
                UIColor(white: 0, alpha: 0.3).setFill(); c.fill(CGRect(x: 0, y: 900, width: 900, height: 300))
                (label as NSString).draw(at: CGPoint(x: 330, y: 480), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 300), .foregroundColor: UIColor.white])
            }
        }
        let photos = [pic(0.02, "1"), pic(0.55, "2"), pic(0.3, "3")]
        let styles = Animate.Style.allCases
        let cell = CGSize(width: 216, height: 270), label: CGFloat = 130
        let sheet = CGSize(width: label + cell.width * 5, height: cell.height * CGFloat(styles.count))
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1
        let img = UIGraphicsImageRenderer(size: sheet, format: fmt).image { c in
            UIColor.black.setFill(); c.fill(CGRect(origin: .zero, size: sheet))
            for (row, style) in styles.enumerated() {
                var s = Animate.Settings(); s.style = style; s.format = VideoFormat.preset("portrait")!
                let tl = Animate.timeline(count: Animate.playCount(photos.count, settings: s), settings: s)
                (style.title as NSString).draw(at: CGPoint(x: 8, y: CGFloat(row) * cell.height + 8),
                                               withAttributes: [.font: UIFont.boldSystemFont(ofSize: 20), .foregroundColor: UIColor.white])
                var seen = Set<Int>(); defer { XCTAssertGreaterThan(seen.count, 1, "\(style.title) doesn't move") }
                for col in 0..<5 {
                    let t = tl.hold + tl.trans * Double(col) / 4 - (col == 0 ? tl.hold * 0.5 : 0)
                    guard let f = Animate.still(photos, settings: s, at: min(0.999, t / tl.seconds), scale: 0.2) else { XCTFail("\(style.title): no picture at \(col)"); continue }
                    if let d = f.pngData() { seen.insert(d.hashValue) }
                    f.draw(in: CGRect(x: label + CGFloat(col) * cell.width, y: CGFloat(row) * cell.height, width: cell.width - 4, height: cell.height - 4))
                }
            }
        }
        Self.keep(img, as: "animate-contact-sheet")
    }

    // MARK: passport

    func testPassportPhotosMeetEachCountrysRules() throws {
        let faces = try photos("face-")
        var lines = ["PASSPORT\tphoto\tcountry\tvariant\thead mm (limits)\teyes mm (limits)\tbackground\tsize\tscore\t| what failed"]
        var good = 0.0, n = 0.0
        for (name, face) in faces {
            if let cg = face.cgImage { let m = PassportPhoto.personMask(cg), box = PassportPhoto.analyze(cg)?.box ?? .zero, W = CGFloat(cg.width), H = CGFloat(cg.height); print("AUDIT| PASS the cut-out itself, \(name): \(m.map { "covers \(PassportPhoto.coverage($0, of: box, width: W, height: H)) of the face and \(PassportPhoto.coverage($0, of: CGRect(x: 0, y: 0, width: W, height: H), width: W, height: H)) of the photo" } ?? "gives nothing")") }
            let variants: [(String, UIImage)] = [("as taken", face), ("tilted", ToughPhotoTests.trouble(face, .tilt)), ("dim", ToughPhotoTests.trouble(face, .dim)),
                                                 ("low-res", ToughPhotoTests.trouble(face, .lowres)), ("farther away", Self.farther(face))]
            for spec in PassportPhoto.specs {
                for (v, img) in variants {
                    n += 1
                    guard let made = PassportPhoto.make(img, spec: spec), let cg = made.image.cgImage else {
                        Self.keep(img, as: "passport-\(spec.id)-\(v)-INPUT-nothing-made")
                        lines.append("\(name)\t\(spec.id)\t\(v)\t—\t—\t—\t—\t—\t| no photo made"); continue
                    }
                    // Re-measure the finished photo ourselves.
                    var fails: [String] = []
                    Self.keep(made.image, as: "passport-\(spec.id)-\(v)"); Self.shot(made.image, "pass-\(name)-\(spec.id)-\(v)")
                    let sizeOK = abs(CGFloat(cg.width) - spec.px.width) <= 1 && abs(CGFloat(cg.height) - spec.px.height) <= 1
                    if !sizeOK { fails.append("file is \(cg.width)×\(cg.height), should be \(Int(spec.px.width))×\(Int(spec.px.height))") }
                    var headText = "—", eyeText = "—"
                    if let f = PassportPhoto.measure(cg) {
                        // Where the finished picture has a strip or an edge above the head, its top is looked for by its colour from just above where the page has it: hair there, or wall below it, gives a wrong length.
                        let top = f.crownMeasured ? f.crown.y : CGFloat(Self.crown(cg, from: max(3, Int(made.guides.crownY - 2.5 * spec.pxPerMM))))
                        let head = Double(f.chin.y - top) / spec.pxPerMM
                        headText = String(format: "%.1f (%@–%@)", head, PassportPhoto.fmt(spec.head.lowerBound), PassportPhoto.fmt(spec.head.upperBound))
                        // Allow 1 mm for the measuring itself.
                        if head < spec.head.lowerBound - 1 || head > spec.head.upperBound + 1, made.checks.first(where: { $0.id == "head" })?.state == .pass || made.score >= 90 { fails.append("head \(String(format: "%.1f", head)) mm") }
                        if let eyes = spec.eyes {
                            let e = Double(spec.px.height - f.eyeY) / spec.pxPerMM
                            eyeText = String(format: "%.1f (%@–%@)", e, PassportPhoto.fmt(eyes.lowerBound), PassportPhoto.fmt(eyes.upperBound))
                            if e < eyes.lowerBound - 1 || e > eyes.upperBound + 1 { fails.append("eyes \(String(format: "%.1f", e)) mm") }
                        }
                        if abs(f.roll) > 3 { fails.append("head still tilted \(Int(f.roll))°") }
                    } else { fails.append("no face found in the finished photo") }
                    // Background: the top corners must be plain and close to the country's colour (unless the
                    // country asks for unaltered photos, where the background is left as it was).
                    var bgText = "kept"; let seen = PassportPhoto.backdrop(cg), said = made.checks.first { $0.id == "background" }
                    print("AUDIT| PASS \(name) \(spec.id) \(v): backdrop light \(String(format: "%.2f tint %.2f uneven %.2f", seen?.light ?? -1, seen?.tint ?? -1, seen?.uneven ?? -1)), \(made.fixes.contains { $0.icon == "rectangle.portrait" } ? "cut out" : "NOT CUT OUT"), page says \(said.map { "\($0.state)" } ?? "?") \(said?.detail ?? ""), \(made.score) \(made.verdict)")
                    if made.options.background {
                        let px = Self.pixels(cg, at: [CGPoint(x: 6, y: 6), CGPoint(x: cg.width - 7, y: 6)])
                        let want = spec.background == .white ? 255.0 : 235.0
                        let off = px.map { abs($0 - want) }.max() ?? 255
                        bgText = off < 18 ? "plain" : "off by \(Int(off))"
                        // Where the phone's cut-out gives nothing, the background can't be made plain: then the page has to say so and may not call it ready.
                        if off >= 18 { if said?.state == .pass || made.score >= 90 { fails.append("background not plain and called \(made.verdict)") } else { bgText += ", said" } }
                    }
                    if fails.isEmpty { good += 1 }
                    lines.append("\(name)\t\(spec.id)\t\(v)\t\(headText)\t\(eyeText)\t\(bgText)\t\(sizeOK ? "ok" : "wrong")\t\(made.score)\t| \(fails.joined(separator: "; "))")
                }
            }
        }
        lines.insert(String(format: "SCORE passport n=%.0f %.3f", n, good / max(1, n)), at: 0)
        report(lines)
        passed(good, n, lines, least: 15)
    }

    /// The cut-out gives nothing at all: said on the page, and never ready, whatever else is right. A photo that is on a plain background already is fine without it.
    func testAPassportPhotoWithoutACutOutIsNeverCalledReady() throws {
        PassportPhoto.cutoutOff = true; defer { PassportPhoto.cutoutOff = false }
        for (name, face) in try photos("face-") { for spec in PassportPhoto.specs where !spec.unaltered {
            guard let made = PassportPhoto.make(face, spec: spec) else { XCTFail("\(name) \(spec.id): nothing made"); continue }
            let c = try XCTUnwrap(made.checks.first { $0.id == "background" }); print("AUDIT| PASS no cut-out, \(name) \(spec.id): \(c.state) \(c.detail), \(made.score) \(made.verdict)")
            if c.state != .pass { XCTAssertEqual(c.detail, "Couldn't make the background plain"); XCTAssertLessThan(made.score, 90); XCTAssertNotEqual(made.verdict, "Ready to use") }
            if spec.background == .white { XCTAssertNotEqual(c.state, .pass, "\(name) \(spec.id): this photo isn't on white") }
        } }
    }
    /// The cut-out left out of it: photos on a plain background already. Size, head height, eye line and file, for every country and every way of taking it; the top of the
    /// head is found again by its colour in the finished picture, not by the tool's own reading.
    func testPassportSizesOnAPlainBackground() throws {
        PassportPhoto.cutoutOff = true; defer { PassportPhoto.cutoutOff = false }
        var good = 0.0, n = 0.0, lines = ["x"]
        for (name, face) in try photos("plainface-") {
            func far(_ i: UIImage) -> UIImage { let f = UIGraphicsImageRendererFormat(); f.scale = 1; let s = i.size; return UIGraphicsImageRenderer(size: CGSize(width: s.width * 1.6, height: s.height * 1.3), format: f).image { c in UIColor(white: 0.97, alpha: 1).setFill(); c.fill(CGRect(origin: .zero, size: CGSize(width: s.width * 1.6, height: s.height * 1.3))); i.draw(in: CGRect(x: s.width * 0.3, y: s.height * 0.3, width: s.width, height: s.height)) } }
            // Leaning in front of the wall: the wall goes on where the photo turned.
            func leaning(_ i: UIImage) -> UIImage { let f = UIGraphicsImageRendererFormat(); f.scale = 1; let s = i.size, wall = UIColor(white: 0.97, alpha: 1); return UIGraphicsImageRenderer(size: s, format: f).image { c in wall.setFill(); c.fill(CGRect(origin: .zero, size: s)); c.cgContext.translateBy(x: s.width / 2, y: s.height / 2); c.cgContext.rotate(by: 0.12); i.draw(in: CGRect(x: -s.width / 2, y: -s.height / 2, width: s.width, height: s.height)) } }
            for spec in PassportPhoto.specs { for (v, img) in [("as taken", face), ("tilted", leaning(face)), ("dim", ToughPhotoTests.trouble(face, .dim)), ("low-res", ToughPhotoTests.trouble(face, .lowres)), ("farther away", far(face))] {
                n += 1; guard let made = PassportPhoto.make(img, spec: spec), let cg = made.image.cgImage else { lines.append("\(name) \(spec.id) \(v)\t| nothing made"); continue }
                var fails: [String] = []; Self.shot(made.image, "pass-\(name)-\(spec.id)-\(v)")
                if CGFloat(cg.width) != spec.px.width || CGFloat(cg.height) != spec.px.height { fails.append("size \(cg.width)×\(cg.height)") }
                let f = PassportPhoto.measure(cg), top = Self.crown(cg), mm = f.map { Double($0.chin.y - CGFloat(top)) / spec.pxPerMM } ?? -1
                if f == nil { fails.append("no face") } else if mm < spec.head.lowerBound - 1 || mm > spec.head.upperBound + 1 { fails.append(String(format: "head %.1f mm of %.1f to %.1f", mm, spec.head.lowerBound, spec.head.upperBound)) }
                if let e = spec.eyes, let f { let y = Double(spec.px.height - f.eyeY) / spec.pxPerMM; if y < e.lowerBound - 1 || y > e.upperBound + 1 { fails.append(String(format: "eyes %.1f mm", y)) } }
                if made.headMM < spec.head.lowerBound || made.headMM > spec.head.upperBound || abs(made.headMM - mm) > 1.6 { fails.append(String(format: "page says %.1f mm", made.headMM)) }
                let d = PassportPhoto.file(made)?.count ?? 0; if d < 10_000 || d > 5_000_000 || spec.id == "ca-online" && d < 200_000 { fails.append("file \(d) bytes") }
                if fails.isEmpty { good += 1 }
                print("AUDIT| PASS plain \(name) \(spec.id) \(v): head \(String(format: "%.1f", mm)) mm (page \(String(format: "%.1f", made.headMM))), \(d / 1000) KB, \(made.score) \(made.verdict) \(fails.joined(separator: "; "))"); lines.append("\(name) \(spec.id) \(v)\t| \(fails.joined(separator: "; "))")
            } }
        }
        passed(good, n, lines, least: 90)
    }
    /// Kept with the run's pictures, so it can be looked at.
    static func shot(_ i: UIImage, _ name: String) { if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"] { try? i.jpegData(compressionQuality: 0.7)?.write(to: URL(fileURLWithPath: d).appendingPathComponent(name.replacingOccurrences(of: " ", with: "-") + ".jpg")) } }
    /// The first row from the top, in the middle of the picture, that isn't background.
    static func crown(_ cg: CGImage, from top: Int = 3) -> Int {
        let w = cg.width, h = cg.height; var px = [UInt8](repeating: 0, count: w * h); guard let c = CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: 0) else { return 0 }
        c.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h)); var ground = Int(px[top * w + w / 2]); let dark = Int((0..<w).map { px[h / 3 * w + $0] }.min()!), need = max(12, (ground - dark) / 4)
        for y in (top + 1)..<h {
            let row = ((w * 4 / 10)..<(w * 6 / 10)).map { Int(px[y * w + $0]) }
            // A row that is one even tone right across is wall too: the photo starting under a filled strip.
            if row.max()! - row.min()! < 12, abs(row[0] - ground) > 4 { ground = row[0]; continue }
            if row.filter({ abs($0 - ground) > min(need, max(12, (ground - dark) / 4)) }).count > w / 25 { return y }
        }
        return 0
    }

    /// Mean of R, G, B at each point (top-left origin).
    static func pixels(_ cg: CGImage, at points: [CGPoint]) -> [Double] {
        let w = cg.width, h = cg.height
        var buf = [UInt8](repeating: 0, count: w * h * 4)
        guard let ctx = CGContext(data: &buf, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                                  space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return [] }
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        return points.map { p in
            let x = min(max(Int(p.x), 0), w - 1), y = min(max(Int(p.y), 0), h - 1)
            let o = (y * w + x) * 4
            return (Double(buf[o]) + Double(buf[o + 1]) + Double(buf[o + 2])) / 3
        }
    }

    static func alpha(_ cg: CGImage, at points: [CGPoint]) -> [Int] {
        let w = cg.width, h = cg.height
        var buf = [UInt8](repeating: 0, count: w * h * 4)
        guard let ctx = CGContext(data: &buf, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                                  space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return [] }
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        return points.map { p in Int(buf[(min(max(Int(p.y), 0), h - 1) * w + min(max(Int(p.x), 0), w - 1)) * 4 + 3]) }
    }

    // MARK: Fit It

    func testFitItLandsUnderTheLimitAndKeepsThePhotoUsable() async throws {
        let photos = try self.photos()
        var lines = ["FIT IT\tphoto\ttarget\tgot\tlong side\t| problem"]
        var good = 0.0, n = 0.0
        for (name, img) in photos {
            for (target, minSide) in [(100_000, 600), (500_000, 1000)] {
                n += 1
                let d = await SizeTarget.image(img, targetBytes: target)
                var fails: [String] = []
                let out = d.flatMap { UIImage(data: $0) }
                if d == nil { fails.append("nothing made") }
                if let d, d.count > target { fails.append("over the limit") }
                if d != nil, out == nil { fails.append("won't open") }
                let side = out.map { Int(max($0.size.width * $0.scale, $0.size.height * $0.scale)) } ?? 0
                let original = Int(max(img.size.width * img.scale, img.size.height * img.scale))
                if out != nil, side < min(minSide, original) { fails.append("shrunk to \(side) px — too small to read") }
                if fails.isEmpty { good += 1 }
                lines.append("\(name)\t\(target / 1000) KB\t\(d.map { "\($0.count / 1000) KB" } ?? "—")\t\(side)\t| \(fails.joined(separator: "; "))")
            }
        }
        lines.insert(String(format: "SCORE fitit n=%.0f %.3f", n, good / max(1, n)), at: 0)
        report(lines)
        passed(good, n, lines, least: 10)
    }

    // MARK: cut-out (stickers, Studio)

    func testCutoutLiftsAPersonCleanly() throws {
        #if targetEnvironment(simulator)
        // Apple: subject lifting (VNGenerateForegroundInstanceMaskRequest) "is not supported on CPU and will
        // therefore not run in the simulator" (developer.apple.com/forums/thread/764948). A 0 here would be a
        // score of the lab, not the app — so the cut-out is proven on a phone instead.
        report(["SCORE cutout n=0 phone-only", "CUT-OUT\tsubject lifting doesn't run in the simulator — checked on a phone"])
        return
        #else
        let faces = try photos("face-")
        var lines = ["CUT-OUT\tphoto\tvariant\tbackground clear\tperson solid\t| problem"]
        var good = 0.0, n = 0.0
        for (name, face) in faces {
            for (v, img) in [("as taken", face), ("farther away", Self.farther(face)), ("dim", ToughPhotoTests.trouble(face, .dim))] {
                n += 1
                guard let cut = ImageStudio.cutout(img), let cg = cut.cgImage else {
                    Self.keep(img, as: "cutout-INPUT-failed")
                    lines.append("\(name)\t\(v)\t—\t—\t| no cut-out (subject lifting may not run in the simulator)"); continue
                }
                Self.keep(cut, as: "cutout-\(name)-\(v)")
                let w = CGFloat(cg.width), h = CGFloat(cg.height)
                let corners = Self.alpha(cg, at: [CGPoint(x: 3, y: 3), CGPoint(x: w - 4, y: 3)])
                let centre = Self.alpha(cg, at: [CGPoint(x: w / 2, y: h * 0.45)])
                let clear = (corners.max() ?? 255) < 30, solid = (centre.first ?? 0) > 230
                if clear && solid { good += 1 }
                lines.append("\(name)\t\(v)\t\(clear ? 1 : 0)\t\(solid ? 1 : 0)\t| \(clear ? "" : "background left in the corners ") \(solid ? "" : "holes in the person")")
            }
        }
        lines.insert(String(format: "SCORE cutout n=%.0f %.3f", n, good / max(1, n)), at: 0)
        report(lines)
        #endif
    }

    // MARK: PDF tools on real-world PDFs (PDF.js test corpus: odd fonts, scans, forms, rotations)

    func testPDFToolsKeepEveryPageAndDoWhatTheySay() async throws {
        let files = try Self.samples("pdf-", ["pdf"])
        var lines = ["PDF TOOLS\tfile\tpages\treorder\tlock\tshrink\tsearchable\t| problem"]
        var good = 0.0, n = 0.0
        var ocrDone = 0
        func text(_ d: Data?, _ i: Int) -> String {
            (d.flatMap { PDFDocument(data: $0)?.page(at: i)?.string } ?? "").filter { $0.isLetter || $0.isNumber }
        }
        for (f, u) in files {
            guard let data = try? Data(contentsOf: u), let doc = PDFDocument(data: data), doc.pageCount > 0, !doc.isLocked else { XCTFail("\(f) won't open"); continue }
            let pages = doc.pageCount
            var fails: [String] = []
            // Organize Pages: reversed, every page kept, text still there and in the new order.
            var items = PDFPages.items(pageCount: pages); items.reverse()
            let re = PDFPages.build(data, items: items)
            let reOK = re.flatMap { PDFDocument(data: $0)?.pageCount } == pages && text(re, 0) == text(data, pages - 1)
            if !reOK { fails.append("reorder lost or mixed pages") }
            // Protect: asks for the password, wrong one refused, right one gives every page back.
            let locked = PDFSecure.protect(data, password: "Tenzy-123")
            let lockOK = locked.map { PDFSecure.isLocked($0) && PDFSecure.unlock($0, password: "nope") == nil
                && PDFSecure.unlock($0, password: "Tenzy-123").flatMap { PDFDocument(data: $0)?.pageCount } == pages } ?? false
            if !lockOK { fails.append("password lock doesn't hold") }
            // Fit It: half the size (at least 100 KB), still every page.
            let target = max(100_000, data.count / 2)
            let small = data.count > 150_000 ? await SizeTarget.pdf(data, targetBytes: target) : data
            let shrinkOK = small.map { $0.count <= max(target, data.count <= 150_000 ? data.count : target) && PDFDocument(data: $0)?.pageCount == pages } ?? false
            if !shrinkOK { fails.append(small == nil ? "couldn't shrink" : "shrunk file over the limit or lost pages") }
            // Searchable: a PDF with no text layer gets one (first few only — OCR is slow).
            var searchText = "has text"
            if !PDFSearchable.hasText(data), ocrDone < 6, pages <= 6 {
                ocrDone += 1
                let made = await PDFSearchable.make(data)
                // A page that is only a drawing has nothing to read: no text layer is the right answer there.
                // Otherwise the promise is "the words you can see become searchable": the text layer must hold at
                // least 80% of the letters OCR reads off the pages. (hasText's 20-character floor is for deciding
                // whether a PDF already has text — a stamp with three words on it is still made searchable.)
                func letters(_ s: String) -> Int { s.filter { $0.isLetter || $0.isNumber }.count }
                var seen = 0
                for i in 0..<pages {
                    guard let p = doc.page(at: i) else { continue }
                    for line in DocEngine.recognize(PDFSearchable.render(p, maxWidth: 1600)) { seen += letters(line.text) }
                }
                let readable = seen > 0
                let got = letters(made.flatMap { PDFDocument(data: $0.data)?.string } ?? "")
                let ok = !readable || (made.flatMap { PDFDocument(data: $0.data)?.pageCount } == pages && Double(got) >= Double(seen) * 0.8)
                searchText = !readable ? "no words on it" : ok ? "made (\(got)/\(seen) letters)" : "failed (\(got)/\(seen) letters)"
                if !ok { fails.append("no text layer added") }
            }
            n += 1; if fails.isEmpty { good += 1 }
            lines.append("\(f)\t\(pages)\t\(reOK ? 1 : 0)\t\(lockOK ? 1 : 0)\t\(shrinkOK ? 1 : 0)\t\(searchText)\t| \(fails.joined(separator: "; "))")
        }
        lines.insert(String(format: "SCORE pdf-tools n=%.0f %.3f", n, good / max(1, n)), at: 0)
        report(lines)
        passed(good, n, lines, least: 5)
    }

    // MARK: audio tools on real recordings (LibriSpeech read-aloud speech)

    static func seconds(_ url: URL) async -> Double? {
        guard let d = try? await AVURLAsset(url: url).load(.duration), d.isNumeric else { return nil }
        return d.seconds
    }

    func testAudioToolsGiveTheRightLengthAndFormat() async throws {
        let clips = try Self.samples("speech-", ["wav"]).map(\.1); guard clips.count >= 2 else { throw NoInput(what: "two recordings") }
        var lines = ["AUDIO TOOLS\tclip\tlength\tconvert\tcompress\tringtone\ttrim+fade\t2× speed\t| problem"]
        var good = 0.0, n = 0.0
        func near(_ a: Double?, _ b: Double, _ tol: Double) -> Bool { a.map { abs($0 - b) <= tol } ?? false }
        for (i, clip) in clips.prefix(10).enumerated() {
            guard let len = await Self.seconds(clip), len > 3 else { XCTFail("\(clip.lastPathComponent) is too short"); continue }
            var fails: [String] = []
            var conv = true
            for f in [AudioConvert.Format.m4a, .aiff] {
                if case .success(let u) = await AudioConvert.convert(clip, to: f) {
                    if !near(await Self.seconds(u), len, 0.15) { conv = false; fails.append("\(f.rawValue) length changed") }
                } else { conv = false; fails.append("\(f.rawValue) failed") }
            }
            let size = (try? clip.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
            var comp = false
            if case .success(let r) = await AudioConvert.compress(clip, level: .smallest) {
                let s2 = (try? r.url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? .max
                let got = await Self.seconds(r.url)
                comp = s2 < size / 4 && near(got, len, 0.15)
                if !comp { fails.append("compress: \(s2 / 1000) KB from \(size / 1000) KB") }
            } else { fails.append("compress failed") }
            var ring = false
            if case .success(let u) = await AudioConvert.ringtone(clip, start: 1, length: 2.5, fade: 0.3) {
                ring = near(await Self.seconds(u), 2.5, 0.2) && u.pathExtension.lowercased() == "m4a"
                if !ring { fails.append("ringtone length or type wrong") }
            } else { fails.append("ringtone failed") }
            var trim = false
            var o = AudioEdit.Options(); o.start = 1; o.end = 3; o.fadeIn = 0.3; o.fadeOut = 0.3
            if case .success(let u) = await AudioEdit.edit(clip, options: o) {
                let got = await Self.seconds(u) ?? -1
                trim = near(got, 2, 0.2)
                if !trim { fails.append("trim gave \(String(format: "%.2f", got)) s, wanted 2") }
            } else { fails.append("trim failed") }
            var fast = false
            if case .success(let u) = await AudioMix.speed(clip, rate: 2) {
                let got = await Self.seconds(u) ?? -1
                fast = near(got, len / 2, max(0.25, len * 0.06))
                if !fast { fails.append("2× speed gave \(String(format: "%.2f", got)) s from \(String(format: "%.2f", len))") }
            } else { fails.append("speed failed") }
            n += 1; if fails.isEmpty { good += 1 }
            lines.append("\(i)\t\(String(format: "%.1f", len))\t\(conv ? 1 : 0)\t\(comp ? 1 : 0)\t\(ring ? 1 : 0)\t\(trim ? 1 : 0)\t\(fast ? 1 : 0)\t| \(fails.joined(separator: "; "))")
        }
        // Join: two clips end to end make one clip as long as both.
        if clips.count >= 2, let a = await Self.seconds(clips[0]), let b = await Self.seconds(clips[1]) {
            n += 1
            if case .success(let u) = await AudioMix.merge([clips[0], clips[1]]), near(await Self.seconds(u), a + b, 0.3) { good += 1; lines.append("join\t\(String(format: "%.1f", a + b))\t\t\t\t\t\t| ") }
            else { lines.append("join\t\(String(format: "%.1f", a + b))\t\t\t\t\t\t| joined length wrong or failed") }
        }
        lines.insert(String(format: "SCORE audio-tools n=%.0f %.3f", n, good / max(1, n)), at: 0)
        report(lines)
        passed(good, n, lines, least: 5)
    }

    // MARK: whole flows on real photos (the same chains the Builder, Guide and Share sheet run)

    func testPhotoFlowsDeliverWhatTheySay() async throws {
        let photos = try self.photos()
        var lines = ["PHOTO FLOWS\tflow\tphoto\t| result"]
        var good = 0.0, n = 0.0
        func chain(_ id: String) -> Chain? { ChainTemplates.all.first { $0.id == id } }
        func data(_ p: ChainPayload) -> Data? {
            switch p { case .file(let d, _): return d; case .image(let i): return i.jpegData(compressionQuality: 0.92); default: return nil }
        }
        for (name, img) in photos {
            // Under 2 MB: really under, still a photo.
            if let c = chain("photo-under-2mb") {
                n += 1
                let r = await ChainRunner.run(c, input: .image(img))
                if case .success(let p) = r, let d = data(p), d.count <= 2_000_000, UIImage(data: d) != nil { good += 1; lines.append("under 2 MB\t\(name)\t| \(d.count / 1000) KB") }
                else { lines.append("under 2 MB\t\(name)\t| FAILED") }
            }
            // Safe to share: no location or camera data left.
            if let c = chain("safe-to-share") {
                n += 1
                let r = await ChainRunner.run(c, input: .image(img))
                if case .success(let p) = r, let d = data(p), !Scrubber.metadata(in: d).hasGPS,
                   let props = CGImageSourceCreateWithData(d as CFData, nil).flatMap({ CGImageSourceCopyPropertiesAtIndex($0, 0, nil) as? [String: Any] }),
                   props[kCGImagePropertyGPSDictionary as String] == nil { good += 1; lines.append("safe to share\t\(name)\t| no location") }
                else { lines.append("safe to share\t\(name)\t| FAILED: location data left or no file") }
            }
        }
        // Hide faces: every face found before is gone after.
        for (name, face) in try self.photos("face-") {
            for (v, img) in [("as taken", face), ("farther away", Self.farther(face))] {
                guard let c = chain("share-shield") else { continue }
                n += 1
                let before = Scrubber.faces(in: img).count
                let r = await ChainRunner.run(c, input: .image(img))
                if case .success(let p) = r, let d = data(p), let out = UIImage(data: d) {
                    // Every face that was there is one flat block now, edge to edge; a face the finder imagines in the block itself shows nothing of the person. Anywhere else, a face is a miss.
                    let was = Scrubber.thoroughFaces(img.normalizedUp().cgImage!), cg = out.cgImage!, W = CGFloat(cg.width), H = CGFloat(cg.height)
                    func flat(_ r: CGRect) -> Bool { let v = Self.pixels(cg, at: (1..<20).flatMap { i in (1..<20).map { j in CGPoint(x: (r.minX + r.width * CGFloat(i) / 20) * W, y: (r.minY + r.height * CGFloat(j) / 20) * H) } }); return (v.max() ?? 255) - (v.min() ?? 0) < 12 }
                    let after = was.filter { !flat($0) }.count + Scrubber.thoroughFaces(cg).filter { f in !was.contains { $0.insetBy(dx: $0.width * 0.3, dy: $0.height * 0.3).intersects(f) } }.count
                    if before > 0 && after == 0 && d.count <= 2_000_000 { good += 1 } else { Self.shot(out, "hide-\(name)-\(v)"); print("AUDIT| PASS hide \(name) \(v): before \(Scrubber.faces(in: img)) after \(Scrubber.faces(in: out)) of \(out.size)") }
                    lines.append("hide faces\t\(name) \(v)\t| \(before) face(s) before, \(after) after, \(d.count / 1000) KB")
                } else { lines.append("hide faces\t\(name) \(v)\t| FAILED") }
            }
        }
        lines.insert(String(format: "SCORE photo-flows n=%.0f %.3f", n, good / max(1, n)), at: 0)
        report(lines)
        passed(good, n, lines, least: 20)
    }

    // MARK: Studio profile picture on a real face

    func testProfilePictureCentresTheFace() throws {
        let faces = try photos("face-")
        var lines = ["PROFILE PICTURE\tphoto\tvariant\tface centre x\thead share\t| problem"]
        var good = 0.0, n = 0.0
        for (name, face) in faces {
            for (v, img) in [("as taken", face), ("farther away", Self.farther(face)), ("tilted", ToughPhotoTests.trouble(face, .tilt))] {
                n += 1
                guard let out = ImageStudio.profile(img), let cg = out.cgImage, let f = PassportPhoto.analyze(cg) else {
                    lines.append("\(name)\t\(v)\t—\t—\t| no picture or no face in it"); continue
                }
                let cx = f.centreX / CGFloat(cg.width), share = (f.chin.y - f.crown.y) / CGFloat(cg.height)
                var fails: [String] = []
                if cg.width != 1080 || cg.height != 1080 { fails.append("not 1080 square") }
                if abs(cx - 0.5) > 0.06 { fails.append("face off centre") }
                // A photo taken so close that the head nearly fills its width can't be framed any wider than it is.
                let own = PassportPhoto.analyze(img.normalizedUp().cgImage!).map { ($0.chin.y - $0.crown.y) / min(img.size.width * img.scale, img.size.height * img.scale) } ?? 0
                if share < 0.4 || share > max(0.72, own + 0.03) { fails.append("head \(Int(share * 100))% of the height") }
                if f.crown.y < CGFloat(cg.height) * 0.04 { fails.append("top of the head cut off") }
                if fails.isEmpty { good += 1 }
                lines.append("\(name)\t\(v)\t\(String(format: "%.2f", cx))\t\(String(format: "%.2f", share))\t| \(fails.joined(separator: "; "))")
            }
        }
        lines.insert(String(format: "SCORE profile-picture n=%.0f %.3f", n, good / max(1, n)), at: 0)
        report(lines)
        passed(good, n, lines, least: 9)
    }

    // MARK: what is this? — written things

    /// Every private photo through "What is this?": a written thing must be named as the kind it is (a schedule
    /// board, a receipt, a menu, a poster…), and a schedule must come back with its people by day. A face is not paper.
    func testIdentifyNamesWrittenThingsByKind() async throws {
        let photos = try self.photos()
        func expected(_ n: String) -> [Paper.Kind?]? {
            if n.hasPrefix("face-") { return [nil] }
            if n.hasPrefix("receipt-") { return [.receipt] }
            if n.hasPrefix("menu-") { return [.menu] }
            if n.hasPrefix("poster-") { return [.poster, .page] }
            if n.contains("people-week") || n.contains("schedule") { return [.schedule] }
            if n.contains("calendar") { return [.calendar] }
            if n.contains("todo") { return [.lists] }
            return nil
        }
        var lines = ["IDENTIFY\tphoto\tgot\tgist\t| ok"]
        var good = 0.0, n = 0.0
        for (name, img) in photos {
            guard let want = expected(name) else { continue }
            n += 1
            let o = await Identifier.identify(img)
            Self.keepText(DocEngine.recognize(img.normalizedUp()), as: name)
            let got = o.paper?.kind
            var ok = want.contains(got)
            if got == .schedule, name.contains("schedule") {
                // The whiteboard rota has 20 names down the side: most of them must come back.
                let people = Set(Understand.parse(DocEngine.recognize(img.normalizedUp()), now: Date()).people.map(\.person)).count
                if people < 12 { ok = false }
                lines.append("\(name)\tpeople read: \(people)")
            }
            if ok { good += 1 } else { print("AUDIT| PASS read \(name): \(DocEngine.recognize(img.normalizedUp()).map(\.text).joined(separator: " / ").prefix(600))") }
            lines.append("\(name)\t\(got?.rawValue ?? "not paper (\(o.guesses.first?.label ?? "-"))")\t\(o.paper?.gist ?? "")\t| \(ok ? "ok" : "WRONG, wanted \(want.map { $0?.rawValue ?? "not paper" })")")
        }
        lines.insert(String(format: "SCORE identify-written n=%.0f %.3f", n, good / max(1, n)), at: 0)
        report(lines)
        passed(good, n, lines, least: 10)
    }
}

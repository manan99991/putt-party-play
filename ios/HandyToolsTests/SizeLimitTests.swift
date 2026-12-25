import XCTest
import PDFKit
import AVFoundation
@testable import HandyTools

/// A promised size is kept in real bytes, counted as upload sites count: 200 KB is 200,000 and 1 MB is 1,000,000. From the words, through the
/// tool that's made of them, to the finished file. (24 Dec, from the Android check.)
@MainActor final class SizeLimitTests: XCTestCase {
    func testTheSizeIsReadFromTheWords() {
        for (said, mb) in [("under 200 KB", 0.2), ("make it smaller than 1.5 MB", 1.5), ("my 12 MB video under 8 MB", 8.0), ("from 8 mb to 275 kb", 0.275), ("menos de 200 KB", 0.2), ("unter 1,5 MB", 1.5),
                           ("moins de 500 Ko", 0.5), ("max 1,500 KB", 1.5), ("200KB以下", 0.2), ("under 1 GB", 1000), ("a 2MB limit", 2)] {
            XCTAssertEqual(ChainPlanner.size(in: said) ?? 0, mb, accuracy: 0.00001, said)
        }
        XCTAssertNil(ChainPlanner.size(in: "make 3 copies in 10 minutes")); XCTAssertNil(ChainPlanner.size(in: "600 by 600"))
    }

    private func noisy(_ w: CGFloat, _ h: CGFloat, _ seed: UInt64 = 7) -> UIImage {
        var s = seed; func r() -> CGFloat { s = s &* 6364136223846793005 &+ 1442695040888963407; return CGFloat(s >> 40) / CGFloat(1 << 24) }
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: f).image { c in
            for y in stride(from: 0, to: h, by: 8) { for x in stride(from: 0, to: w, by: 8) { UIColor(red: r(), green: r(), blue: r(), alpha: 1).setFill(); c.fill(CGRect(x: x, y: y, width: 8, height: 8)) } }
        }
    }
    private func size(_ p: ChainPayload?) -> Int? {
        switch p { case .file(let d, _)?: return d.count; case .video(let u)?: return SizeTarget.fileSize(u); case .image(let i)?: return i.jpegData(compressionQuality: 0.95)?.count; default: return nil }
    }
    private func made(_ ask: String, _ given: ChainPayload) async throws -> (Chain, Int) {
        let plan = await ChainPlanner.plan(ask), c = try XCTUnwrap(plan?.chain, ask); var now = given
        for s in c.steps {
            switch await ChainRunner.apply(s, to: now) { case .success(let p): now = p; case .failure(let e): XCTFail("\(ask): \(s.block.rawValue) \(e)") }
        }
        return (c, try XCTUnwrap(size(now), ask))
    }

    func testAPhotoIsUnderWhatWasAsked() async throws {
        let photo = ChainPayload.file(try XCTUnwrap(noisy(3000, 2250).jpegData(compressionQuality: 0.95)), ext: "jpg"); XCTAssertGreaterThan(size(photo)!, 1_000_000)
        for (ask, most) in [("shrink my photo under 200 KB", 200_000), ("make this photo smaller than 275 KB", 275_000), ("photo under 50 KB for a form", 50_000), ("get my picture below 1 MB", 1_000_000),
                            ("take out the location and make my photo under 300 KB", 300_000)] {
            let (c, n) = try await made(ask, photo); print("AUDIT| size \(ask) → \(n) bytes, “\(c.name)”"); XCTAssertLessThan(n, most, ask)
        }
    }
    func testAPDFIsUnderWhatWasAsked() async throws {
        let doc = PDFDocument(); for i in 0..<3 { doc.insert(try XCTUnwrap(PDFPage(image: noisy(1400, 1800, UInt64(i + 3)))), at: i) }
        let pdf = ChainPayload.file(try XCTUnwrap(doc.dataRepresentation()), ext: "pdf"); XCTAssertGreaterThan(size(pdf)!, 1_500_000)
        for (ask, most) in [("make this pdf under 500 KB", 500_000), ("shrink a pdf under 1.5 MB", 1_500_000), ("shrink my pdf below 1 MB", 1_000_000)] {
            let (c, n) = try await made(ask, pdf); print("AUDIT| size \(ask) → \(n) bytes, “\(c.name)”"); XCTAssertLessThan(n, most, ask)
            XCTAssertEqual(c.steps.map(\.block), [.pdfShrink], ask)
        }
    }
    func testAVideoIsUnderWhatWasAsked() async throws {
        let film = await SampleAssets.movie(), u = try XCTUnwrap(film), was = try XCTUnwrap(SizeTarget.fileSize(u)); print("AUDIT| size the sample video is \(was) bytes")
        let kb = max(40, was / 2_000)
        let (c, n) = try await made("shrink my video under \(kb) KB", .video(u)); print("AUDIT| size video under \(kb) KB → \(n) bytes, “\(c.name)”"); XCTAssertLessThan(n, kb * 1000)
    }
    func testEveryPresetCountsAsUploadSitesDo() {
        for p in SizeTarget.presets { let v = Double(p.label.split(separator: " ")[0])!; XCTAssertEqual(p.bytes, Int(v * (p.label.hasSuffix("KB") ? 1_000 : 1_000_000)), p.label) }
        XCTAssertEqual(ChainText.bytes(ChainText.pdfLimit("0.2")), 200_000); XCTAssertEqual(ChainText.bytes(ChainText.videoLimit("1.5")), 1_500_000); XCTAssertEqual(ChainText.bytes(0.275), 275_000)
    }
    func testToolsForDifferentSizesHaveDifferentNames() async throws {
        for what in ["photo", "pdf", "video"] {
            var names: [String] = []
            for s in ["200 KB", "500 KB", "2 MB", "5 MB", "25 MB"] {
                let plan = await ChainPlanner.plan("please would you shrink my \(what) to under \(s) for me"), c = try XCTUnwrap(plan?.chain); names.append(c.name)
                XCTAssertTrue(c.name.contains(s), "\(what) \(s): “\(c.name)”")
            }
            XCTAssertEqual(Set(names).count, 5, "\(names)")
        }
        // Changed afterwards: the name follows.
        let c = Chain(id: "x", name: "Shrink the PDF under 5 MB", steps: [ChainStep(block: .pdfShrink, settings: ["mb": "0.2"])])
        XCTAssertEqual(ChainText.savedName(c), "Shrink the PDF under 200 KB")
        XCTAssertEqual(ChainText.savedName(Chain(id: "y", name: "For the school form", steps: c.steps)), "For the school form")
    }
    func testWhereAndWhenComeOutOfAPhoto() async throws {
        for ask in ["take where and when out of my photo", "remove where and when from this picture", "take where and when out of my photo and turn it into a pdf"] {
            let plan = await ChainPlanner.plan(ask), b = try XCTUnwrap(plan?.chain.steps.map(\.block), ask); XCTAssertTrue(b.contains(.stripLocation), "\(ask): \(b)")
        }
    }
}

/// An empty or damaged file is known before any tool is offered, and a good one is never called damaged.
final class FileHealthTests: XCTestCase {
    private func file(_ d: Data, _ name: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("health-\(UUID().uuidString)", isDirectory: true); try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let u = dir.appendingPathComponent(name); try d.write(to: u); return u
    }
    func testBrokenFilesAreKnownAndGoodOnesAreLeftAlone() async throws {
        let photo = SampleAssets.photo(), jpg = try XCTUnwrap(photo.jpegData(compressionQuality: 0.8)), png = try XCTUnwrap(photo.pngData())
        let doc = PDFDocument(); doc.insert(try XCTUnwrap(PDFPage(image: photo)), at: 0); let pdf = try XCTUnwrap(doc.dataRepresentation())
        let locked = try XCTUnwrap(PDFSecure.protect(pdf, password: "plum"))
        let sheet = try XCTUnwrap(XLSXWriter.workbook(rows: [["a", "b"], ["1", "2"]])), movie = await SampleAssets.movie(), junk = Data((0..<4000).map { UInt8(truncatingIfNeeded: $0 &* 31 &+ 7) })
        for (d, n) in [(jpg, "a.jpg"), (png, "a.png"), (pdf, "a.pdf"), (locked, "locked.pdf"), (sheet, "a.xlsx"), (Data("hello".utf8), "a.txt"), (junk, "a.xyz")] { XCTAssertNil(FileHealth.fault(try file(d, n)), n) }
        if let movie { XCTAssertNil(FileHealth.fault(movie), "a good video") }
        for n in ["b.jpg", "b.png", "b.pdf", "b.mp4", "b.mov", "b.m4a", "b.docx", "b.xlsx", "b.zip", "b.heic"] { XCTAssertEqual(FileHealth.fault(try file(junk, n)), .damaged, n); XCTAssertEqual(FileHealth.fault(try file(Data(), n)), .empty, n) }
        XCTAssertEqual(FileHealth.fault(try file(sheet.prefix(sheet.count / 2), "half.xlsx")), .damaged, "half a workbook")
        XCTAssertEqual(FileHealth.fault(try file(Data(), "note.txt")), .empty)
        // One broken among three: named, and the rest go on.
        let g = FileLanding.given(for: [try file(jpg, "one.jpg"), try file(junk, "two.jpg"), try file(png, "three.png")])
        XCTAssertEqual(g.leftOut, ["two.jpg"]); XCTAssertEqual(g.count, 2); XCTAssertNil(g.fault)
        let none = FileLanding.given(for: [try file(junk, "x.pdf"), try file(Data(), "y.pdf")]); XCTAssertNotNil(none.fault); XCTAssertEqual(none.leftOut.count, 2)
        XCTAssertEqual(FileLanding.given(for: [try file(junk, "x.mp4")]).fault, .damaged)
    }
}

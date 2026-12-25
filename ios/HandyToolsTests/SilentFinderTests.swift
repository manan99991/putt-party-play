import XCTest
import Vision
import PDFKit
@testable import HandyTools

/// 23 Dec: Vision can refuse to look ("Could not create inference context"). That is never the same as "nothing there": nothing is called
/// clean, hidden or proved, and nothing is saved as such, whichever tool asked. A stand-in finder that never answers takes its place here.
@MainActor final class SilentFinderTests: XCTestCase {
    override func tearDown() { Scrubber.silent = nil }
    nonisolated private func faces(_ r: VNRequest) -> Bool { NSStringFromClass(type(of: r)).contains("Face") }
    nonisolated private func words(_ r: VNRequest) -> Bool { NSStringFromClass(type(of: r)).contains("RecognizeText") }
    private func person() throws -> UIImage { try XCTUnwrap(UIImage(named: "sample-person") ?? UIImage(named: "demo_person")).normalizedUp() }

    func testAPhotoNobodyLookedAtIsNotAPhotoWithoutFaces() async throws {
        let img = try person()
        let onlyFaces: Set<Scrubber.Missed> = [Scrubber.Missed.faces], onlyText: Set<Scrubber.Missed> = [Scrubber.Missed.text]
        let cases: [(Set<Scrubber.Missed>, (VNRequest) -> Bool)] = [(onlyFaces, self.faces), (onlyText, self.words), (onlyFaces.union(onlyText), { _ in true })]
        for (what, silent) in cases {
            Scrubber.silent = silent
            let d = Scrubber.detect(img); XCTAssertEqual(d.missed, what)
            // The step in every built tool: no file comes out, and why is said.
            let r = await ChainRunner.apply(ChainStep(block: .hideSensitive, settings: [:]), to: .image(img))
            guard case .failure(.invalid(let why)) = r else { return XCTFail("\(what): a photo came out as hidden: \(r)") }
            XCTAssertEqual(why, Scrubber.notChecked)
            XCTAssertNil(StitchExtras.hidePersonal(img), "a long screenshot was called hidden")
        }
        Scrubber.silent = faces
        guard case .failure(.invalid) = await ChainRunner.apply(ChainStep(block: .emojiFaces, settings: [:]), to: .image(img)) else { return XCTFail("emoji over faces nobody looked for") }
        Scrubber.silent = nil
        XCTAssertTrue(Scrubber.detect(img).missed.isEmpty, "with the finder back, the same photo is checked")
    }
    func testAVideoIsNotCleanUntilEveryMomentWasLookedAt() async throws {
        let made = await SampleAssets.movie(), film = try XCTUnwrap(made)
        let folder = FileManager.default.temporaryDirectory
        func mp4s() -> Int { ((try? FileManager.default.contentsOfDirectory(atPath: folder.path)) ?? []).filter { $0.hasSuffix(".mp4") }.count }
        for silent in [self.faces, self.words] as [(VNRequest) -> Bool] {
            Scrubber.silent = silent; let before = mp4s()
            guard case .unchecked = await Scrubber.clean(film) else { return XCTFail("a video came out as clean") }
            let none = await Scrubber.scrubVideo(film); XCTAssertNil(none); XCTAssertEqual(mp4s(), before, "a copy was left behind")
        }
        // One silent moment in the middle is enough.
        nonisolated(unsafe) var n = 0
        Scrubber.silent = { r in guard NSStringFromClass(type(of: r)).contains("Face") else { return false }; n += 1; return n == 4 }
        guard case .unchecked = await Scrubber.clean(film) else { return XCTFail("one moment nobody looked at, and the video was called clean") }
        Scrubber.silent = nil
        guard case .clean = await Scrubber.clean(film) else { return XCTFail("no clean copy with the finder back") }
    }
    func testRedactNeitherFindsNorProvesWithoutAReader() throws {
        let page = SampleAssets.receipt()
        Scrubber.silent = words
        XCTAssertNil(RedactFinder.look(page))
        var o = DocEngine.PDFOptions(); o.searchable = false
        let pdf = try XCTUnwrap(DocEngine.pdf(images: [page], ocr: [nil], options: o))
        XCTAssertGreaterThan(RedactFinder.proof(hidden: ["total"], result: pdf).unread, 0, "proved without reading")
        Scrubber.silent = nil
        XCTAssertNotNil(RedactFinder.look(page)); XCTAssertEqual(RedactFinder.proof(hidden: ["zzz"], result: pdf).unread, 0)
    }

    // MARK: a finished result outlives Tenzy

    func testTheLastResultOfEveryToolWaits() {
        let old = HistoryItem(id: "old", tool: "Convert a PDF", when: Date(timeIntervalSince1970: 1), text: "x")
        let kept = RunHistory.kept([old] + (0..<30).map { HistoryItem(id: "\($0)", tool: "Video", when: Date(timeIntervalSince1970: 10 + Double($0)), text: "x") })
        XCTAssertEqual(kept.count, 21); XCTAssertEqual(kept.last?.id, "old", "thirty videos later, the PDF result is still there")
    }
    func testAJobThatEndsWithItsPageClosedIsInResults() async throws {
        let k = KeptWork.shared, u = FileManager.default.temporaryDirectory.appendingPathComponent("kept-\(UUID().uuidString.prefix(6)).jpg")
        try XCTUnwrap(SampleAssets.photo().jpegData(compressionQuality: 0.8)).write(to: u)
        k.opened("PDFConvertView", page: "pdfconvert", title: "Convert")
        let busy: KeptBox<Bool> = k.box("PDFConvertView.working", first: false), out: KeptBox<[URL]> = k.box("PDFConvertView.imageURLs", first: [])
        busy.set(true); k.left("PDFConvertView", has: true); out.set([u]); busy.set(false)
        JobBus.shared.finish("video-test", outputs: [u.deletingLastPathComponent().appendingPathComponent(u.lastPathComponent)], kind: "video", note: nil, error: nil)
        for _ in 0..<40 { if RunHistory.all().contains(where: { $0.files.contains(u.lastPathComponent) }) { break }; try await Task.sleep(nanoseconds: 100_000_000) }
        let item = try XCTUnwrap(RunHistory.all().first { $0.files.contains(u.lastPathComponent) }, "not in Results")
        try FileManager.default.removeItem(at: u)       // what iOS does with the temporary folder once Tenzy is closed
        XCTAssertEqual(RunHistory.urls(item).count, 1, "the file went with the temporary one"); XCTAssertEqual(item.tool, "Convert a PDF")
        k.back("PDFConvertView"); k.startOver("PDFConvertView"); JobBus.shared.clear("video-test")
    }
    /// A photo being scrubbed when its page is closed: the covered copy waits in Results, and only that. The original is never kept.
    func testAScrubbedPhotoKeepsOnlyTheCoveredCopy() async throws {
        let k = KeptWork.shared, photo = SampleAssets.jpegWithLocation(SampleAssets.photo()), given = try XCTUnwrap(photo), img = try XCTUnwrap(UIImage(data: given))
        for byHand in [false, true] {
            let covered = try XCTUnwrap(Scrubber.render(img, rects: [CGRect(x: 0.2, y: 0.2, width: 0.3, height: byHand ? 0.31 : 0.3)]))
            k.opened("ScrubView", page: "scrub", title: "Privacy Scrubber")
            let before = Set(RunHistory.all().map(\.id)), original: KeptBox<Data?> = k.box("ScrubView.originalData", first: nil), hand: KeptBox<Bool> = k.box("ScrubView.byHand", first: false), out: KeptBox<Data?> = k.box("ScrubView.result", first: nil), busy: KeptBox<Bool> = k.box("ScrubView.working", first: false)
            original.set(given); busy.set(true); k.left("ScrubView", has: true)
            hand.set(byHand); out.set(covered); busy.set(false)
            var new: [HistoryItem] = []
            for _ in 0..<50 { new = RunHistory.all().filter { !before.contains($0.id) }; if !new.isEmpty { break }; try await Task.sleep(nanoseconds: 100_000_000) }
            XCTAssertEqual(new.count, 1); let files = new.first.map(RunHistory.urls) ?? []
            XCTAssertEqual(files.map(\.lastPathComponent), [byHand ? "Covered by hand.jpg" : "Clean copy.jpg"])
            let kept = try Data(contentsOf: XCTUnwrap(files.first)); XCTAssertEqual(kept, covered); XCTAssertFalse(Scrubber.metadata(in: kept).hasGPS); XCTAssertNotEqual(kept, given)
            k.back("ScrubView"); k.startOver("ScrubView")
        }
    }
}

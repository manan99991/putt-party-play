import XCTest
import PDFKit
@testable import HandyTools

/// Stop really stops: the work ends within a page or a piece of a file, instead of running on behind a page that says it stopped.
final class StopJobTests: XCTestCase {
    private func scan(_ pages: Int) -> Data {
        UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 612, height: 792)).pdfData { c in
            for i in 0..<pages { c.beginPage(); ("Page \(i + 1) of the long report about the river" as NSString).draw(in: CGRect(x: 50, y: 60, width: 500, height: 600), withAttributes: [.font: UIFont.systemFont(ofSize: 24)]) }
        }
    }
    private final class Count: @unchecked Sendable { private let l = NSLock(); private var n = 0; func up() { l.lock(); n += 1; l.unlock() }; var now: Int { l.lock(); defer { l.unlock() }; return n } }
    /// Starts `work`, stops it at its first sign of progress, and says how many more it reported and what it gave back.
    private func stopped<T: Sendable>(_ work: @escaping @Sendable (@escaping @Sendable () -> Void) async -> T) async -> (T, Int) {
        let n = Count(), t = Task { await work { n.up() } }
        while n.now == 0 { try? await Task.sleep(for: .milliseconds(5)) }
        t.cancel(); let at = n.now, got = await t.value; return (got, n.now - at)
    }

    func testASearchablePDFStops() async {
        let pdf = scan(40), (made, more) = await stopped { tick in await PDFSearchable.make(pdf) { _ in tick() } }
        XCTAssertNil(made); XCTAssertLessThanOrEqual(more, 2, "it read on after Stop")
    }
    func testPagesToPicturesAndProtectingStop() async {
        let pdf = scan(120)
        let (pics, more) = await stopped { tick in await offMain { DocEngine.pdfToImages(pdf, progress: { _ in tick() }) } }
        XCTAssertTrue(pics.isEmpty); XCTAssertLessThanOrEqual(more, 2)
        var p = PDFSecure.Protection(); p.watermark = "DRAFT"; p.burnIn = true; let plan = p
        let (locked, on) = await stopped { tick in await offMain { PDFSecure.apply(pdf, plan) { _ in tick() } } }
        XCTAssertNil(locked); XCTAssertLessThanOrEqual(on, 2)
    }
    func testAZipStops() async throws {
        let dir = FileManager.default.temporaryDirectory, big = dir.appendingPathComponent("stop-\(UUID().uuidString).txt"), out = dir.appendingPathComponent("stop-\(UUID().uuidString).zip")
        defer { try? FileManager.default.removeItem(at: big); try? FileManager.default.removeItem(at: out) }
        try Data((0..<60_000_000).map { UInt8(truncatingIfNeeded: $0 &* 31 ^ ($0 >> 7)) }).write(to: big)
        let (failed, more) = await stopped { tick in await offMain { ZipWriter.write([("a.txt", big)], to: out) { _ in tick() } } }
        XCTAssertNotNil(failed, "a stopped zip is not a finished one"); XCTAssertLessThanOrEqual(more, 2)
    }
    /// Left alone, the same jobs finish and count up to the end.
    func testLeftAloneTheyFinish() async {
        let pdf = scan(3), n = Count()
        XCTAssertEqual(DocEngine.pdfToImages(pdf, progress: { _ in n.up() }).count, 3); XCTAssertEqual(n.now, 3)
        let made = await PDFSearchable.make(pdf); XCTAssertEqual(PDFDocument(data: made?.data ?? Data())?.pageCount, 3)
    }
}

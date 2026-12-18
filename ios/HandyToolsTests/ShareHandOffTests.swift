import XCTest
import UniformTypeIdentifiers
import UIKit
@testable import HandyTools

/// 14 Dec: the Share sheet's hand-off ("Open in Tenzy" → files in the app group → a "Ready in Tenzy" alert → tapped →
/// the file page with the file), and a tool's own picker sending a file it can't use to the file page instead of an error.
/// Made-up files only.
final class ShareHandOffTests: XCTestCase {
    private var vob: URL { Bundle(for: Self.self).url(forResource: "dvd-sample", withExtension: "vob")! }

    private func temp(_ name: String, _ data: Data) -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("handoff-\(UUID().uuidString.prefix(6))", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let u = dir.appendingPathComponent(name)
        try? data.write(to: u)
        return u
    }

    /// A real one-page PDF, drawn here.
    private let pdfData: Data = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 200, height: 200)).pdfData { ctx in
        ctx.beginPage()
        ("Made-up letter" as NSString).draw(at: CGPoint(x: 20, y: 20), withAttributes: nil)
    }

    // MARK: the "Ready in Tenzy" alert

    @MainActor func testReadyAlertNamesTheFilePage() {
        let one = SharedFileInbox.readyAlert(title: "Ready in Tenzy", body: "Tap to open your file.")
        XCTAssertEqual(one.title, "Ready in Tenzy")
        XCTAssertEqual(one.body, "Tap to open your file.")
        // The app's alert handler follows userInfo["open"]: it must name File Opener, whose page takes the waiting files.
        XCTAssertEqual(one.userInfo["open"] as? String, "fileviewer")
        XCTAssertTrue(TOOLS.contains { $0.id == "fileviewer" }, "the alert names a page that doesn't exist")
        XCTAssertNil(one.sound, "the hand-off alert is silent")
    }

    /// The share sheet carries its own small table of words: the alert's must be in it, in every language.
    func testTheShareSheetCarriesTheAlertsWords() throws {
        let table = try XCTUnwrap(Bundle.main.url(forResource: "translations", withExtension: "json"))
        let all = try JSONSerialization.jsonObject(with: Data(contentsOf: table)) as? [String: [String: String]] ?? [:]
        for k in ["Ready in Tenzy", "Tap to open your file.", "Tap to open your files."] {
            XCTAssertEqual(all[k]?.count, 8, "\(k) isn't translated into all eight languages")
        }
    }

    // MARK: the inbox

    func testTheInboxHandsOverTheNewestBatchWithNamesKept() throws {
        _ = SharedFileInbox.takeNewest()
        let a = temp("letter.pdf", pdfData), b = temp("letter.pdf", Data("second".utf8))
        XCTAssertEqual(SharedFileInbox.put([a, b]), 2, "both files go in, even with the same name")
        XCTAssertTrue(SharedFileInbox.hasWaiting)
        let got = SharedFileInbox.takeNewest()
        XCTAssertEqual(got.map(\.lastPathComponent), ["letter.pdf", "letter.pdf"])
        XCTAssertEqual(try Data(contentsOf: got[0]), pdfData)
        XCTAssertEqual(try String(contentsOf: got[1], encoding: .utf8), "second")
        XCTAssertFalse(SharedFileInbox.hasWaiting, "a batch is opened once")
        XCTAssertTrue(SharedFileInbox.takeNewest().isEmpty)
    }

    /// What a tapped alert (or simply opening Tenzy) does with the waiting files: File Opener gets them, and they become
    /// the file page for that file.
    @MainActor func testWaitingFilesReachTheFilePage() {
        _ = SharedFileInbox.takeNewest(); _ = FileOpenInbox.shared.takeAll()
        SharedFileInbox.put([temp("letter.pdf", pdfData)])
        FileLanding.checkSharedInbox()
        let waiting = FileOpenInbox.shared.takeAll()
        XCTAssertEqual(waiting.map(\.lastPathComponent), ["letter.pdf"], "the shared file didn't reach File Opener")
        let g = FileLanding.given(for: waiting)
        XCTAssertEqual(g.payload.kind, .pdf)
        XCTAssertEqual(g.name, "letter.pdf")
        XCTAssertFalse(SharedFileInbox.hasWaiting)
    }

    // MARK: a tool's own picker

    func testAToolKeepsAFileItCanUse() {
        let pdf = temp("letter.pdf", pdfData)
        XCTAssertTrue(PickedFile.fits(pdf, accepts: [.pdf]), "a PDF tool must keep a good PDF")
    }

    func testTheWrongKindGoesToTheFilePage() throws {
        let pdf = temp("letter.pdf", pdfData)
        XCTAssertFalse(PickedFile.fits(pdf, accepts: [.audio, .movie, .mpeg4Movie]), "an audio tool can't use a PDF")
        let xyz = temp("drawing.xyz", Data("XYZ".utf8))
        XCTAssertFalse(PickedFile.fits(xyz, accepts: [.pdf]))
        XCTAssertFalse(PickedFile.fits(xyz, accepts: []), "no limit given: every file goes to its page")
        // A damaged "PDF" is a PDF by name only: its page offers Open and the ways on instead of an error in the tool.
        XCTAssertFalse(PickedFile.fits(temp("broken.pdf", Data("not a pdf".utf8)), accepts: [.pdf]))
    }

    func testAnOldVideoIsNotGivenToAnAudioOrVideoTool() throws {
        // The picker lets a DVD .vob through as "a movie", but iPhone can't play it: it goes to its page, made into an MP4.
        let copy = temp("VTS_01_1.VOB", try Data(contentsOf: vob))
        XCTAssertFalse(PickedFile.fits(copy, accepts: [.audio, .movie, .mpeg4Movie]))
        XCTAssertFalse(PickedFile.fits(copy, accepts: [.movie]))
    }
}

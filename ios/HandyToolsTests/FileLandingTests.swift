import XCTest
import PDFKit
@testable import HandyTools

/// 14 Dec: every file that reaches Tenzy gets a file page (never "couldn't open"), and the thinking box never pastes the
/// person's sentence into a decision template when the model refuses or isn't there.
final class FileLandingTests: XCTestCase {
    private var vob: URL { Bundle(for: Self.self).url(forResource: "dvd-sample", withExtension: "vob")! }

    private func temp(_ name: String, _ data: Data) -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("landing-\(UUID().uuidString.prefix(6))", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let u = dir.appendingPathComponent(name)
        try? data.write(to: u)
        return u
    }

    func testAVOBIsAVideoPageThatConvertsFirst() throws {
        let copy = temp("VTS_01_1.VOB", try Data(contentsOf: vob))
        let g = FileLanding.given(for: [copy])
        guard case .video = g.payload else { return XCTFail("a VOB should land as a video, got \(g.payload.kind)") }
        XCTAssertTrue(g.needsConvert, "iPhone can't play a VOB itself, so tools must get the MP4")
        XCTAssertEqual(g.name, "VTS_01_1.VOB")
        XCTAssertEqual(g.source?.lastPathComponent, "VTS_01_1.VOB", "Open shows the file itself")
        XCTAssertEqual(FileLanding.openLine(g), "Play it here")
    }

    func testAnUnknownFileStillGetsAPageWithTheWaysOn() {
        let u = temp("drawing.xyz", Data("XYZ made-up".utf8) + Data(repeating: 7, count: 300))
        let g = FileLanding.given(for: [u])
        XCTAssertEqual(g.payload.kind, .file)
        XCTAssertEqual(g.source, u)
        XCTAssertTrue(FileLanding.unknownKind(u), "an unknown kind offers Ask us to support this file type")
        XCTAssertFalse(ToolHandoff.tools(for: .file).filter { $0 != "fileviewer" }.isEmpty, "something to do besides Open")
    }

    func testKnownKindsAreNotCalledUnknown() {
        for name in ["a.pdf", "a.docx", "a.mp4", "a.zip", "a.txt", "a.jpg", "a.mp3", "a.epub"] {
            XCTAssertFalse(FileLanding.unknownKind(URL(fileURLWithPath: "/tmp/\(name)")), "\(name) is a kind Tenzy reads")
        }
    }

    func testAZipIsAFilePageNotAnError() {
        let u = temp("photos.zip", Data([0x50, 0x4B, 0x05, 0x06] + [UInt8](repeating: 0, count: 18)))
        let g = FileLanding.given(for: [u])
        XCTAssertEqual(g.payload.kind, .file)
        XCTAssertEqual(FileLanding.openLine(g), "See what's inside")
    }

    func testAPDFIsAPDFPage() {
        let pdf = Data("%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\ntrailer << /Root 1 0 R >>\n%%EOF\n".utf8)
        let g = FileLanding.given(for: [temp("letter.pdf", pdf)])
        XCTAssertEqual(g.payload.kind, .pdf)
        XCTAssertEqual(g.name, "letter.pdf")
    }

    func testSeveralFilesShareOnePage() {
        // A real PDF: 24 Dec, one that can't be opened is left out and named (FileHealthTests).
        let doc = PDFDocument(); doc.insert(PDFPage(), at: 0)
        let a = temp("letter.pdf", doc.dataRepresentation() ?? Data()), b = temp("notes.xyz", Data("x".utf8))
        let g = FileLanding.given(for: [a, b])
        XCTAssertEqual(g.files.map(\.lastPathComponent), ["letter.pdf", "notes.xyz"])
        XCTAssertEqual(FileLanding.openLine(g), "See each one here")
    }

    @MainActor func testOpenInAndShortcutsLandInTheInbox() {
        _ = FileOpenInbox.shared.takeAll()
        OpenFileIntent.open([(data: Data("hello".utf8), name: "note.xyz")])
        let waiting = FileOpenInbox.shared.takeAll()
        XCTAssertEqual(waiting.map(\.lastPathComponent), ["note.xyz"], "the shortcut's file keeps its name and waits for File Opener")
        XCTAssertEqual(waiting.first.flatMap { try? String(contentsOf: $0, encoding: .utf8) }, "hello")
    }

    func testTheShareSheetInboxHandsOverEveryFileOnce() {
        guard SharedFileInbox.folder != nil else { return }
        _ = SharedFileInbox.takeNewest()
        let a = temp("clip.wmv", Data("a".utf8)), b = temp("clip.wmv", Data("b".utf8))
        XCTAssertEqual(SharedFileInbox.put([a, b]), 2, "two files with the same name both survive")
        XCTAssertTrue(SharedFileInbox.hasWaiting)
        let got = SharedFileInbox.takeNewest()
        XCTAssertEqual(got.count, 2)
        XCTAssertEqual(Set(got.compactMap { try? String(contentsOf: $0, encoding: .utf8) }), ["a", "b"])
        XCTAssertFalse(SharedFileInbox.hasWaiting, "handed over once, then gone")
    }

    // MARK: - the thinking box (14 Dec: an Apple safety error, then "You're deciding whether to My kid is being bullied…")

    func testAHelpRequestIsNeverPastedIntoADecision() {
        let ask = "My kid is being bullied at school, what should I do?"
        XCTAssertNotEqual(ThinkBrain.kind(of: ask), .decision)
        let a = ThinkBrain.builtIn(ask, region: "US")
        XCTAssertFalse(a.understood.contains("deciding whether"), a.understood)
        XCTAssertFalse(a.understood.contains("bullied at school, what"), "their sentence came back pasted: \(a.understood)")
        XCTAssertTrue(a.options.isEmpty, "no made-up choices from a help request")
        XCTAssertFalse(a.recommendation.isEmpty)
        XCTAssertTrue(a.sections.flatMap(\.bullets).joined(separator: " ").lowercased().contains("school"), "bullying advice talks about the school")
        XCTAssertFalse(a.headline.contains("Apple Intelligence"), "a sensible answer, not 'needs Apple Intelligence'")
    }

    func testAnyWhatShouldIDoGetsGeneralHelp() {
        let a = ThinkBrain.builtIn("My landlord won't fix the heating, what should I do?", region: "US")
        XCTAssertEqual(a.kind, .question)
        XCTAssertFalse(a.understood.contains("landlord won't fix"), a.understood)
        XCTAssertFalse(a.steps.isEmpty)
        XCTAssertTrue(a.options.isEmpty)
    }

    func testRealDecisionsStayDecisions() {
        XCTAssertEqual(ThinkBrain.kind(of: "Should I switch to a 4-day work week?"), .decision)
        XCTAssertEqual(ThinkBrain.kind(of: "Should I buy or lease a Civic?"), .decision)
        XCTAssertEqual(ThinkBrain.builtIn("Should I switch to a 4-day work week?").understood, "You're deciding whether to switch to a 4-day work week.")
        XCTAssertEqual(ThinkBrain.kind(of: "what can I cook with eggs, rice and spinach"), .recipe)
        // A long sentence that is a decision gets a plain line, never a broken "whether to …".
        let long = ThinkBrain.builtIn("I've been thinking for weeks, my partner wants to move, should I take the job in Denver or stay here")
        XCTAssertFalse(long.understood.contains("whether to I've"), long.understood)
    }

    func testARefusedAskIsRetriedInGentlerWords() {
        let p = ThinkBrain.gentlePrompt("My kid is being bullied at school, what should I do?")
        XCTAssertTrue(p.contains("My kid is being bullied at school"), "the retry still asks their question")
        XCTAssertTrue(p.lowercased().contains("safe guidance"))
    }
}

import XCTest
import PDFKit
@testable import HandyTools

/// A stopped or failed run goes on from where it was, and every way of running a tool follows the same rules.
final class ContinueRunTests: XCTestCase {
    private let text = "Please send the budget to Ana by Thursday.  Call the vendor about the late order.  The office moves in May and everyone should pack their own desk."

    func testItGoesOnFromTheStepThatFailedWithoutRedoingTheOthers() async throws {
        // The lock has no password yet, so the second step stops the run.
        var c = Chain(id: "t", name: "t", steps: [ChainStep(block: .textPdf), ChainStep(block: .pdfLock, settings: ["password": ""])])
        let first = await ChainRunner.runReport(c, input: .text(text))
        XCTAssertFalse(first.completed)
        let at = try XCTUnwrap(first.checkpoint)
        XCTAssertEqual(at.next, 1); XCTAssertEqual(at.lines.map(\.block), [.textPdf])
        c.steps[1].settings["password"] = "open"
        // Given a different text: if the first step ran again, its words would be in the file.
        let rest = await ChainRunner.runReport(c, input: .text("SOMETHING ELSE ENTIRELY"), from: at)
        XCTAssertTrue(rest.completed); XCTAssertEqual(rest.lines.map(\.block), [.textPdf, .pdfLock])
        guard case .file(let d, "pdf")? = rest.result, let doc = PDFDocument(data: d) else { return XCTFail("no PDF") }
        XCTAssertTrue(doc.isLocked); XCTAssertTrue(doc.unlock(withPassword: "open"))
        XCTAssertTrue(doc.string?.contains("budget") == true); XCTAssertFalse(doc.string?.contains("SOMETHING") == true)
    }

    func testStoppingKeepsWhatIsDone() async {
        let c = Chain(id: "t", name: "t", steps: [ChainStep(block: .cleanText), ChainStep(block: .textPdf), ChainStep(block: .pdfText)])
        let task = Task { () -> ChainRunner.RunReport in
            withUnsafeCurrentTask { $0?.cancel() }
            return await ChainRunner.runReport(c, input: .text(self.text))
        }
        let r = await task.value
        XCTAssertFalse(r.completed); XCTAssertNil(r.stopper, "stopping isn't a failure"); XCTAssertTrue(r.lines.isEmpty)
    }

    func testACheckpointOfAChangedToolIsNotUsed() async {
        let c = Chain(id: "t", name: "t", steps: [ChainStep(block: .cleanText), ChainStep(block: .summarize)])
        let stale = ChainRunner.Checkpoint(next: 1, value: .file(Data([1]), ext: "pdf"), best: nil, lines: [], startBytes: nil)
        let r = await ChainRunner.runReport(c, input: .text(text), from: stale)
        XCTAssertEqual(r.lines.count, 2, "it had to start again"); XCTAssertTrue(r.completed)
    }

    func testAnOptionalStepThatFindsNothingIsSkippedEverywhere() async {
        // No links in it: the app went on to make the PDF, the Share sheet and Siri stopped.
        let c = Chain(id: "t", name: "t", steps: [ChainStep(block: .pullDetails), ChainStep(block: .textPdf)])
        let plain = "The office moves in May and everyone should pack."
        guard case .success(let a) = await ChainRunner.run(c, input: .text(plain)), a.kind == .pdf else { return XCTFail("run stopped") }
        guard case .done(let b) = await ChainRunner.runKeepingBest(c, input: .text(plain)), b.kind == .pdf else { return XCTFail("runKeepingBest stopped") }
        let r = await ChainRunner.runReport(c, input: .text(plain))
        XCTAssertEqual(r.lines.map(\.mark), [.skipped, .ran])
    }
}

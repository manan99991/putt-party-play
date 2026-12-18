import XCTest
@testable import HandyTools

/// The abandoned-tool nudge store (Manan: "if they leave a tool in the middle, remind them it's ready to go
/// forward"). Proves the general logic: a draft is kept while there's input, the exact text comes back, and it's
/// cleared the moment the tool is finished — so a finished tool can never nag.
@MainActor
final class ToolDraftTests: XCTestCase {

    override func tearDown() {
        ToolDraft.shared.clear("thinking")
        ToolDraft.shared.clear("textstudio")
        super.tearDown()
    }

    func testADraftIsKeptAndTheExactTextComesBack() {
        ToolDraft.shared.clear("thinking")
        ToolDraft.shared.note("thinking", summary: "money, deadline", text: "money, deadline Friday, can't sleep")
        XCTAssertNotNil(ToolDraft.shared.draft(for: "thinking"))
        XCTAssertEqual(ToolDraft.shared.text(for: "thinking"), "money, deadline Friday, can't sleep")
        XCTAssertEqual(ToolDraft.shared.latest?.id, "thinking")
        XCTAssertTrue(ToolDraft.shared.hasAny)
    }

    func testFinishingClearsTheDraftSoItNeverNags() {
        ToolDraft.shared.note("textstudio", summary: "a message", text: "teh meeting is tomorow")
        XCTAssertNotNil(ToolDraft.shared.draft(for: "textstudio"))
        ToolDraft.shared.clear("textstudio")          // tool finished / input emptied
        XCTAssertNil(ToolDraft.shared.draft(for: "textstudio"))
        XCTAssertEqual(ToolDraft.shared.text(for: "textstudio"), "")
        ToolDraft.shared.clear("textstudio")          // idempotent: clearing again is safe and a no-op
    }

    func testTheMostRecentDraftIsTheOneOffered() {
        ToolDraft.shared.note("thinking", summary: "first", text: "first")
        ToolDraft.shared.note("textstudio", summary: "second", text: "second")
        XCTAssertEqual(ToolDraft.shared.latest?.id, "textstudio", "the newest unfinished tool is the one Home offers")
    }
}

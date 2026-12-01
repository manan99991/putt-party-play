import XCTest
@testable import HandyTools

final class CelebrateDraftTests: XCTestCase {
    override func tearDown() { CelebrateDraft.clear(); super.tearDown() }

    func testProjectSurvivesLeavingTheApp() throws {
        let src = FileManager.default.temporaryDirectory.appendingPathComponent("pick-\(UUID().uuidString).mp4")
        try Data([1, 2, 3, 4]).write(to: src)
        let name = try XCTUnwrap(CelebrateDraft.keep(src))
        try? FileManager.default.removeItem(at: src)          // the original goes away, as temp files do
        var r = VideoFX.Recipe(); r.sparkle = "fest:holi"; r.look = "golden"; r.amount = 0.8
        CelebrateDraft.save(CelebrateDraft(sourceFile: name, recipe: r, captionText: "Happy Holi", showWords: true, themeID: "holi", exporting: true))
        let back = try XCTUnwrap(CelebrateDraft.load())
        XCTAssertEqual(back.draft.recipe, r)
        XCTAssertEqual(back.draft.captionText, "Happy Holi")
        XCTAssertTrue(back.draft.exporting, "an export that was running is resumed")
        XCTAssertEqual(try Data(contentsOf: back.video), Data([1, 2, 3, 4]), "the video itself is still there")
    }

    func testNothingRestoredWhenTheVideoIsGone() throws {
        let src = FileManager.default.temporaryDirectory.appendingPathComponent("pick-\(UUID().uuidString).mp4")
        try Data([9]).write(to: src)
        let name = try XCTUnwrap(CelebrateDraft.keep(src))
        CelebrateDraft.save(CelebrateDraft(sourceFile: name, recipe: VideoFX.Recipe(), captionText: "", showWords: false, themeID: "x", exporting: false))
        try FileManager.default.removeItem(at: CelebrateDraft.folder.appendingPathComponent(name))
        XCTAssertNil(CelebrateDraft.load())
    }
}

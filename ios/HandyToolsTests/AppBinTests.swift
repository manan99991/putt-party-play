import XCTest
@testable import HandyTools

/// Tenzy's Recently deleted: a delete keeps the item and its files for 30 days, and Put back returns both.
final class AppBinTests: XCTestCase {
    private var saved: URL!

    override func setUp() {
        saved = AppBin.root
        AppBin.root = FileManager.default.temporaryDirectory.appendingPathComponent("bin-\(UUID().uuidString)", isDirectory: true)
    }
    override func tearDown() {
        try? FileManager.default.removeItem(at: AppBin.root)
        AppBin.root = saved
    }

    @MainActor func testADeletedVoiceNoteComesBack() {
        let store = VoiceNoteStore()
        let n = VoiceNote(title: "Bin test \(UUID().uuidString.prefix(6))", text: "hello", summary: [], todos: [])
        store.add(n)
        store.delete(n)
        XCTAssertFalse(VoiceNoteStore().items.contains { $0.id == n.id }, "deleted from the list")
        let e = AppBin.all().first { $0.kind == .voiceNote && $0.title == n.title }
        XCTAssertNotNil(e, "kept in Recently deleted")
        XCTAssertEqual(e?.daysLeft, 30)
        XCTAssertTrue(AppBin.restore(e!))
        XCTAssertTrue(VoiceNoteStore().items.contains { $0.id == n.id }, "back in the list")
        XCTAssertFalse(AppBin.all().contains { $0.id == e!.id }, "gone from Recently deleted once put back")
        VoiceNoteStore().delete(n)   // tidy the phone's real list
    }

    @MainActor func testAFileMovesIntoTheBinAndBack() throws {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        let f = docs.appendingPathComponent("bin-test-\(UUID().uuidString.prefix(6)).txt")
        try "rows".write(to: f, atomically: true, encoding: .utf8)
        let t = Mileage.Trip(date: Date(), from: "Home", to: "Office", why: "test", miles: 3)
        let e = try XCTUnwrap(AppBin.keep(.trip, title: "t", item: t, files: [f]))
        XCTAssertFalse(FileManager.default.fileExists(atPath: f.path), "the file moved into the bin, not deleted")
        XCTAssertTrue(AppBin.restore(e))
        XCTAssertEqual(try String(contentsOf: f, encoding: .utf8), "rows", "the same file is back where it was")
        MileageStore.shared.remove(t.id)
        try? FileManager.default.removeItem(at: f)
    }

    func testAfterThirtyDaysItIsRemovedForGood() {
        let old = Date().addingTimeInterval(-31 * 86_400)
        AppBin.keep(.letter, title: "old", item: "x", now: old)
        AppBin.keep(.letter, title: "new", item: "y")
        XCTAssertEqual(AppBin.all().map(\.title), ["new"])
    }
}

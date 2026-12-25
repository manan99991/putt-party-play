import XCTest
import UIKit
@testable import HandyTools

/// 25 Dec: a tool someone built, set to run on its own, gets the autoruns' treatment. These run the real tool on real
/// photos and check the files it made: the same items twice add nothing; two new ones add exactly two; nothing is
/// marked until it's saved; Auto saves and says where; the sweep's one alert carries it and opens the right page.
final class CustomRunsTests: XCTestCase {
    private var defaults: UserDefaults!
    private var dir: URL!
    private let tool = Chain(id: "own-shrink", name: "Small copies", steps: [ChainStep(block: .stripLocation), ChainStep(block: .shrinkImage, settings: ["mb": "0.3"])],
                             schedule: ChainSchedule(hour: 20, minute: 0), ownRun: ChainOwnRun(auto: false))

    override func setUp() {
        defaults = UserDefaults(suiteName: "customruns-\(UUID().uuidString)")
        dir = FileManager.default.temporaryDirectory.appendingPathComponent("customruns-\(UUID().uuidString)", isDirectory: true)
    }
    override func tearDown() { try? FileManager.default.removeItem(at: dir) }

    private func items(_ ids: [String]) -> [CustomRunCore.Item] {
        ids.map { id in CustomRunCore.Item(id: id) { .image(SampleAssets.receipt()) } }
    }
    /// A real save, into a folder, saying where — the way Files is saved to.
    private func saver(_ into: URL) -> (URL) async -> (place: String, made: String?)? {
        { u in
            try? FileManager.default.createDirectory(at: into, withIntermediateDirectories: true)
            let to = into.appendingPathComponent(UUID().uuidString + "-" + u.lastPathComponent)
            return (try? FileManager.default.copyItem(at: u, to: to)) != nil ? ("Files › Test", "saved-" + u.lastPathComponent) : nil
        }
    }

    func testAutoSameItemsTwiceAddNothingAndTwoNewAddExactlyTwo() async throws {
        let ledger = CustomRunLedger(defaults), kept = dir.appendingPathComponent("kept")
        let first = await CustomRunCore.run(tool, items: items(["a", "b", "c"]), ledger: ledger, waiting: [], auto: true, dir: dir.appendingPathComponent("work"), save: saver(kept))
        XCTAssertEqual(first.made.count, 3); XCTAssertEqual(first.saved, 3); XCTAssertEqual(first.place, "Files › Test")
        // Real output: each is a JPEG no bigger than the size asked for, and it's in the folder it was saved to.
        let files = try FileManager.default.contentsOfDirectory(at: kept, includingPropertiesForKeys: nil)
        XCTAssertEqual(files.count, 3)
        for f in files {
            let d = try Data(contentsOf: f)
            XCTAssertNotNil(UIImage(data: d), f.lastPathComponent); XCTAssertLessThanOrEqual(d.count, 320_000, f.lastPathComponent)
            XCTAssertFalse(Scrubber.metadata(in: d).hasGPS)
        }
        let again = await CustomRunCore.run(tool, items: items(["a", "b", "c"]), ledger: ledger, waiting: [], auto: true, dir: dir.appendingPathComponent("work"), save: saver(kept))
        XCTAssertEqual(again.made.count, 0, "the same items a second time must add nothing")
        let more = await CustomRunCore.run(tool, items: items(["a", "b", "c", "d", "e"]), ledger: ledger, waiting: [], auto: true, dir: dir.appendingPathComponent("work"), save: saver(kept))
        XCTAssertEqual(more.made.count, 2); XCTAssertEqual(Set(more.made.map(\.source)), ["d", "e"])
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(at: kept, includingPropertiesForKeys: nil).count, 5)
        // What it saved itself is never picked up as new.
        XCTAssertTrue(ledger.handled(tool.id).contains { $0.hasPrefix("saved-") })
    }

    func testReviewMarksNothingUntilSavedAndNeverMakesTheSameTwice() async throws {
        let ledger = CustomRunLedger(defaults)
        let first = await CustomRunCore.run(tool, items: items(["p1", "p2"]), ledger: ledger, waiting: [], auto: false, dir: dir.appendingPathComponent(tool.id), save: saver(dir))
        XCTAssertEqual(first.made.count, 2); XCTAssertEqual(first.saved, 0)
        XCTAssertTrue(ledger.handled(tool.id).isEmpty, "nothing is marked before it's saved")
        for r in first.made { XCTAssertNotNil(UIImage(contentsOfFile: dir.appendingPathComponent(tool.id).appendingPathComponent(r.file).path), "each result is a real picture to look at") }
        // Still waiting for a look: a second run makes nothing new from them.
        let again = await CustomRunCore.run(tool, items: items(["p1", "p2"]), ledger: ledger, waiting: Set(first.made.map(\.source)), auto: false, dir: dir.appendingPathComponent(tool.id), save: saver(dir))
        XCTAssertEqual(again.made.count, 0)
        let two = await CustomRunCore.run(tool, items: items(["p1", "p2", "p3", "p4"]), ledger: ledger, waiting: Set(first.made.map(\.source)), auto: false, dir: dir.appendingPathComponent(tool.id), save: saver(dir))
        XCTAssertEqual(two.made.map(\.source), ["p3", "p4"])
    }

    func testAFailedItemIsNeverCountedAndIsSetAsideAfterTwoTries() async {
        let ledger = CustomRunLedger(defaults)
        let broken = [CustomRunCore.Item(id: "x") { nil }]
        for _ in 0..<3 { _ = await CustomRunCore.run(tool, items: broken, ledger: ledger, waiting: [], auto: true, dir: dir, save: saver(dir)) }
        XCTAssertFalse(ledger.handled(tool.id).contains("x"), "a failure never counts as done")
        XCTAssertEqual(ledger.failed(tool.id)["x"], 2, "tried twice, then left alone — not every night")
    }

    func testAnAutoSaveThatFailsWaitsInsteadOfBeingLost() async {
        let ledger = CustomRunLedger(defaults)
        let out = await CustomRunCore.run(tool, items: items(["a"]), ledger: ledger, waiting: [], auto: true, dir: dir, save: { _ in nil })
        XCTAssertEqual(out.made.count, 1); XCTAssertFalse(out.made[0].saved); XCTAssertTrue(ledger.handled(tool.id).isEmpty)
    }

    func testOnlyPhotoAndVideoToolsRunOnTheirOwnAndTheyDropTheReminder() {
        XCTAssertTrue(CustomRuns.canRun(tool)); XCTAssertTrue(CustomRuns.isOn(tool))
        let text = Chain(id: "t", name: "Tidy text", steps: [ChainStep(block: .cleanText)], schedule: ChainSchedule(), ownRun: ChainOwnRun())
        XCTAssertFalse(CustomRuns.canRun(text)); XCTAssertFalse(CustomRuns.isOn(text))
        // The tool that runs on its own books no "time to run this tool" reminder; the text one still does.
        XCTAssertEqual(ToolSchedules.plan(for: [tool, text]).map(\.tool.id), ["t"])
        var off = tool; off.ownRun = nil
        XCTAssertEqual(ToolSchedules.plan(for: [off]).count, 1)
    }

    func testDueTimesAndWindow() {
        var cal = Calendar(identifier: .gregorian); cal.timeZone = TimeZone(identifier: "UTC")!
        let s = ChainSchedule(hour: 20, minute: 0)
        let morning = cal.date(from: DateComponents(year: 2026, month: 12, day: 25, hour: 9))!, night = cal.date(from: DateComponents(year: 2026, month: 12, day: 25, hour: 21))!
        XCTAssertFalse(CustomRuns.isDue(s, lastRun: nil, now: morning, cal: cal))
        XCTAssertTrue(CustomRuns.isDue(s, lastRun: nil, now: night, cal: cal))
        XCTAssertFalse(CustomRuns.isDue(s, lastRun: night.addingTimeInterval(-60), now: night, cal: cal), "ran after 8 already")
        XCTAssertEqual(CustomRuns.window(lastRun: nil, now: night).duration, 24 * 3600, accuracy: 1)
        XCTAssertEqual(CustomRuns.window(lastRun: night.addingTimeInterval(-30 * 86_400), now: night).duration, 7 * 86_400, accuracy: 1)
    }

    func testTheSweepsOneAlertCarriesOwnToolsAndOpensTheRightPage() {
        let one = SmartRunAlerts.digest([], own: [(CustomRuns.page("own-shrink"), "Small copies", CustomRuns.line("Small copies", made: 2, saved: 2, place: "Photos"))])
        XCTAssertEqual(one?.title, "Small copies")
        XCTAssertEqual(one?.body, "Small copies: 2 saved in Photos")
        XCTAssertEqual(one?.userInfo["open"] as? String, "customrun-own-shrink")
        let many = SmartRunAlerts.digest([(.tidyPhotos, 20)], own: [(CustomRuns.page("own-shrink"), "Small copies", CustomRuns.line("Small copies", made: 3, saved: 0, place: nil))])
        XCTAssertEqual(many?.title, L("Today's sweep is done"))
        XCTAssertTrue(many?.body.contains("Small copies: 3 ready to look at") == true, many?.body ?? "")
        XCTAssertEqual(many?.userInfo["open"] as? String, "autorunresults")
        XCTAssertNil(SmartRunAlerts.digest([], own: []))
    }

    func testOwnRunTravelsWithTheToolButNotInACopyForSomeoneElse() throws {
        let d = try JSONEncoder().encode(tool)
        XCTAssertEqual(try JSONDecoder().decode(Chain.self, from: d).ownRun, ChainOwnRun(auto: false))
        XCTAssertNil(tool.withoutOwnWords.ownRun)
        // A tool saved before this existed still loads, with no runner.
        let old = #"{"id":"o","name":"Old","steps":[{"block":"shrinkImage","settings":{}}]}"#
        XCTAssertNil(try JSONDecoder().decode(Chain.self, from: Data(old.utf8)).ownRun)
    }
}

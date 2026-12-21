import XCTest
import AVFoundation
@testable import HandyTools

/// Voice memos: the clock really counts, and the languages offered are the phone's own, once each.
@MainActor final class VoiceMemoTests: XCTestCase {
    func testTheClockCountsAcrossPauses() {
        let t0 = Date(timeIntervalSince1970: 1000)
        XCTAssertEqual(RecordingClock.text(RecordingClock.seconds(since: t0, before: 0, now: t0.addingTimeInterval(7.4))), "0:07")
        XCTAssertEqual(RecordingClock.text(RecordingClock.seconds(since: t0, before: 725, now: t0.addingTimeInterval(25))), "12:30")
        XCTAssertEqual(RecordingClock.text(RecordingClock.seconds(since: nil, before: 3723, now: t0)), "1:02:03")
        XCTAssertEqual(RecordingClock.text(RecordingClock.seconds(since: t0, before: 0, now: t0.addingTimeInterval(-5))), "0:00")
    }

    /// The recorder says when it opened only once it has, and forgets it on Stop. (Skipped where there's no microphone.)
    func testTheRecorderTellsTheClockWhenItOpened() async throws {
        let rec = QuickRecorder(); var why: MicCheck.Problem?
        XCTAssertNil(rec.startedAt)
        rec.start { why = $0 }
        for _ in 0..<40 where rec.startedAt == nil && why == nil { try await Task.sleep(nanoseconds: 100_000_000) }
        try XCTSkipIf(why != nil || rec.startedAt == nil, "no microphone on this machine")
        try await Task.sleep(nanoseconds: 1_600_000_000)
        let shown = RecordingClock.seconds(since: rec.startedAt, before: 0, now: Date())
        let file = try XCTUnwrap(rec.stop()); XCTAssertNil(rec.startedAt)
        let long = try await AVURLAsset(url: file).load(.duration).seconds
        XCTAssertEqual(long, shown, accuracy: 0.5, "the clock and the recording disagree")
    }

    func testEachSpokenLanguageIsOfferedOnceYoursFirst() {
        let c = SpokenLanguages.choices(["en_US", "en-US", "en_GB", "hi_IN", "fr_FR", "de-DE", "hi-IN"], preferred: ["hi-IN", "en-US"], naming: Locale(identifier: "en_US"))
        XCTAssertEqual(c.count, 5); XCTAssertEqual(Set(c.map(\.name)).count, 5)
        XCTAssertEqual(c.first?.name, "Hindi"); XCTAssertEqual(c.suffix(2).map(\.name), ["French", "German"])
        XCTAssertTrue(c[1].id.hasPrefix("en") && c[2].id.hasPrefix("en"), "\(c)")
        XCTAssertTrue(c[1].name.contains("("), "two kinds of English need telling apart: \(c[1].name)")
    }

    func testTranslationNeverOffersTheLanguageItsAlreadyIn() {
        let o = TranslateWords.offered(["en", "es", "hi", "es", "zh-Hans"], from: "es", preferred: ["en-US"], naming: Locale(identifier: "en_US"))
        XCTAssertEqual(o.map(\.id).first, "en"); XCTAssertFalse(o.contains { $0.id == "es" }); XCTAssertEqual(o.count, 3)
    }
}

import Foundation
import XCTest
@testable import Logic

final class FileRulesTests: XCTestCase {
    func testWhatCounts() {
        let now = Date(timeIntervalSince1970: 1_800_000_000)
        XCTAssertEqual(FileRules.kind(ext: "MOV", bytes: 30_000_000, lastOpened: now, now: now), .video); XCTAssertNil(FileRules.kind(ext: "mov", bytes: 10_000_000, lastOpened: now, now: now))
        XCTAssertEqual(FileRules.kind(ext: "pdf", bytes: 2_000_000, lastOpened: nil, now: now), .pdf); XCTAssertNil(FileRules.kind(ext: "pdf", bytes: 1_999_999, lastOpened: nil, now: now))
        XCTAssertEqual(FileRules.kind(ext: "m4a", bytes: 5_000_000, lastOpened: nil, now: now), .audio)
        XCTAssertEqual(FileRules.kind(ext: "zip", bytes: 2_000_000, lastOpened: now.addingTimeInterval(-91 * 86_400), now: now), .old)
        XCTAssertNil(FileRules.kind(ext: "zip", bytes: 2_000_000, lastOpened: now.addingTimeInterval(-30 * 86_400), now: now)); XCTAssertNil(FileRules.kind(ext: "zip", bytes: 2_000_000, lastOpened: nil, now: now))
        XCTAssertTrue(FileRules.worthIt(10_000_000, 7_000_000)); XCTAssertFalse(FileRules.worthIt(10_000_000, 9_000_000)); XCTAssertFalse(FileRules.worthIt(1_000_000, 750_000)); XCTAssertFalse(FileRules.worthIt(1_000, 0))
        XCTAssertTrue(FileRules.isSpeech(channels: 1, sampleRate: 44_100, name: "a.m4a")); XCTAssertTrue(FileRules.isSpeech(channels: 2, sampleRate: 44_100, name: "Meeting notes.m4a")); XCTAssertFalse(FileRules.isSpeech(channels: 2, sampleRate: 44_100, name: "Song.mp3"))
    }
}

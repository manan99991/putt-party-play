import XCTest
import CryptoKit
@testable import HandyTools

/// 26 Dec (owner: "I had multiple days stored here, where did they all go?" on 1.2.72): a day saved by 1.2.69 must come
/// back on every later build, whatever key or shape it was saved with, and nothing is ever deleted on the way.
final class DiaryUpgradeTests: XCTestCase {
    private func folder() throws -> URL {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("diary-up-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: u) }
        return u
    }

    /// Exactly what 1.2.69 wrote (JSONEncoder defaults: dates as seconds since 2001; no level, no did).
    static let day169 = #"{"key":"2026-12-20","mood":"bad","updated":788000000,"notes":[{"id":"6B1C5B0E-2D7A-4F4B-9C55-6F0D2A1B9E11","at":787999000,"mood":"bad","audio":"A1.voice","seconds":12.5,"transcript":"Long day at work"}]}"#
    static let dayOneTap169 = #"{"key":"2026-12-21","mood":"good","updated":788090000,"notes":[]}"#

    func testThe169ShapesRead() throws {
        let a = try JSONDecoder().decode(DayDiary.Day.self, from: Data(Self.day169.utf8))
        XCTAssertEqual(a.mood, .bad); XCTAssertEqual(a.notes.first?.transcript, "Long day at work"); XCTAssertNil(a.level)
        let b = try JSONDecoder().decode(DayDiary.Day.self, from: Data(Self.dayOneTap169.utf8))
        XCTAssertEqual(b.key, "2026-12-21"); XCTAssertEqual(b.mood, .good)
    }

    func testMissingOrOddFieldsNeverDropADay() throws {
        let d = try JSONDecoder().decode(DayDiary.Day.self, from: Data(#"{"mood":"good","notes":[{"at":1},{"broken":true,"mood":7}],"level":"x"}"#.utf8))
        XCTAssertEqual(d.mood, .good); XCTAssertEqual(d.notes.count, 2); XCTAssertNil(d.level)
    }

    /// The 1.2.69 loss: days sealed with one key, then the key replaced. Every key ever used is tried, the day is sealed again
    /// with today's key, and the file as it was is kept in Before.
    func testDaysSealedWithAnEarlierKeyComeBack() throws {
        let dir = try folder()
        let old = SymmetricKey(size: .bits256), oldRaw = old.withUnsafeBytes { Data($0) }
        try oldRaw.write(to: dir.appendingPathComponent(".keys"))
        for (k, json) in [("2026-12-20", Self.day169), ("2026-12-21", Self.dayOneTap169)] {
            try AES.GCM.seal(Data(json.utf8), using: old).combined!.write(to: dir.appendingPathComponent(k + ".day"))
        }
        let store = DiaryStore(folder: dir)
        XCTAssertNotNil(store.log(.good, at: DateComponents(calendar: .current, year: 2026, month: 12, day: 25, hour: 20).date!))
        XCTAssertEqual(store.days(inMonthOf: 2026, 12).keys.sorted(), ["2026-12-20", "2026-12-21", "2026-12-25"])
        XCTAssertEqual(store.recoverOldDays(), 2)
        XCTAssertTrue(FileManager.default.fileExists(atPath: dir.appendingPathComponent("Before/2026-12-20.day").path))
        // And they still open on the next launch.
        try FileManager.default.removeItem(at: dir.appendingPathComponent(".keys"))
        XCTAssertEqual(DiaryStore(folder: dir).day("2026-12-20")?.notes.first?.transcript, "Long day at work")
        XCTAssertTrue(store.lockedDays().isEmpty)
    }

    /// A day no key opens is counted, never deleted or written over.
    func testADayNoKeyOpensIsKept() throws {
        let dir = try folder(), store = DiaryStore(folder: dir)
        _ = store.log(.good)
        let stranger = try AES.GCM.seal(Data(Self.day169.utf8), using: SymmetricKey(size: .bits256)).combined!
        let f = dir.appendingPathComponent("2026-12-20.day"); try stranger.write(to: f)
        XCTAssertEqual(store.lockedDays(), ["2026-12-20"])
        XCTAssertEqual(store.recoverOldDays(), 0)
        XCTAssertEqual(try Data(contentsOf: f), stranger)
    }
}

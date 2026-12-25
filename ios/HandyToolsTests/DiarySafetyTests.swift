import XCTest
@testable import HandyTools

/// The diary never loses a day: a recording is kept before it's written out, a day that can't be opened isn't written over,
/// and its key is never replaced. And moving contacts never takes the only copy of a number.
final class DiarySafetyTests: XCTestCase {
    private func folder() throws -> URL {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("diary-test-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: u) }
        return u
    }

    func testARecordingIsKeptFirstAndItsWordsAddedAfter() throws {
        let store = DiaryStore(folder: try folder())
        let src = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString).m4a")
        let sound = Data((0..<5000).map { UInt8($0 % 251) })
        try sound.write(to: src)
        let name = try XCTUnwrap(store.storeAudio(src, keepOriginal: true))
        XCTAssertTrue(FileManager.default.fileExists(atPath: src.path), "still there to be written out")
        let note = DayDiary.Note(at: Date(), mood: .good, audio: name, seconds: 4)
        let d = try XCTUnwrap(store.log(.good, note: note))
        // The app closed here would still have the recording.
        XCTAssertEqual(try Data(contentsOf: XCTUnwrap(store.playable(name))), sound)
        XCTAssertNil(store.day(d.key)?.notes.last?.transcript)
        XCTAssertNotNil(store.addWords("Lunch by the lake", to: note.id, in: d.key))
        XCTAssertEqual(store.day(d.key)?.notes.count, 1)
        XCTAssertEqual(store.day(d.key)?.notes.last?.transcript, "Lunch by the lake")
        XCTAssertEqual(store.day(d.key)?.notes.last?.audio, name)
    }

    func testADayThatCannotBeOpenedIsNeverWrittenOver() throws {
        let dir = try folder(), store = DiaryStore(folder: dir)
        let d = try XCTUnwrap(store.log(.good, note: DayDiary.Note(at: Date(), mood: .good, audio: nil, seconds: 0)))
        let file = dir.appendingPathComponent(d.key + ".day")
        let locked = Data(repeating: 7, count: 200)              // what a day looks like when its key isn't there
        try locked.write(to: file)
        XCTAssertNil(store.log(.bad), "says it couldn't, rather than starting the day again")
        XCTAssertEqual(try Data(contentsOf: file), locked)
    }

    func testAKeyIsOnlyMadeWhenThereWasNeverOne() {
        let k = Data(repeating: 1, count: 32), other = Data(repeating: 2, count: 32)
        XCTAssertEqual(DiaryStore.decide(keychain: .none, file: nil, fileThere: false), .make)
        XCTAssertEqual(DiaryStore.decide(keychain: .locked, file: nil, fileThere: false), .wait, "locked right now: the key is there")
        XCTAssertEqual(DiaryStore.decide(keychain: .none, file: nil, fileThere: true), .wait, "the key's file can't be read yet")
        XCTAssertEqual(DiaryStore.decide(keychain: .found(k), file: other, fileThere: true), .use(k))
        XCTAssertEqual(DiaryStore.decide(keychain: .none, file: other, fileThere: true), .use(other))
    }

    func testAMoveOnlyRemovesACardThatIsFullyOnTheOtherSide() {
        func c(_ n: [String], _ e: [String]) -> ContactsTransfer.Item { .init(id: UUID().uuidString, name: "Priya Raman", numbers: n, emails: e) }
        let there = c(["+1 312 555 0100"], ["priya@work.com"])
        XCTAssertTrue(ContactsTransfer.covered(c(["(312) 555-0100"], ["PRIYA@work.com"]), by: there))
        XCTAssertFalse(ContactsTransfer.covered(c(["3125550100", "3125550177"], []), by: there), "her second number is only here")
        XCTAssertFalse(ContactsTransfer.covered(c(["3125550100"], ["priya@home.com"]), by: there), "her home email is only here")
    }
}

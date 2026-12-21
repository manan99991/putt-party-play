import XCTest
@testable import HandyTools

/// "Today" means taken today or saved today. An old photo that was only favourited or cropped today is not today's.
final class WindowPhotosTests: XCTestCase {
    private let now = Date(timeIntervalSince1970: 1_797_800_000)
    private var today: DateInterval { DateInterval(start: now.addingTimeInterval(-86_400), end: now) }
    private var inside: Date { now.addingTimeInterval(-3_600) }
    private var longAgo: Date { now.addingTimeInterval(-900 * 86_400) }

    func testTakenTodayCounts() {
        XCTAssertTrue(WindowPhotos.belongs(taken: inside, added: inside, changed: inside, touched: false, in: today))
        XCTAssertTrue(WindowPhotos.belongs(taken: inside, added: inside, changed: inside, touched: true, in: today), "taken today and favourited")
    }

    func testAnOldReceiptSavedTodayCounts() {
        XCTAssertTrue(WindowPhotos.belongs(taken: longAgo, added: inside, changed: inside, touched: false, in: today))
        XCTAssertTrue(WindowPhotos.belongs(taken: longAgo, added: inside, changed: inside, touched: true, in: today), "saved today, then cropped")
        XCTAssertTrue(WindowPhotos.belongs(taken: nil, added: inside, changed: inside, touched: false, in: today), "no date inside the file")
        XCTAssertTrue(WindowPhotos.belongs(taken: longAgo, added: nil, changed: inside, touched: false, in: today), "Photos gave no added date")
    }

    func testAnOldPhotoOnlyEditedOrFavouritedTodayDoesNot() {
        XCTAssertFalse(WindowPhotos.belongs(taken: longAgo, added: longAgo, changed: inside, touched: true, in: today))
        XCTAssertFalse(WindowPhotos.belongs(taken: longAgo, added: longAgo, changed: inside, touched: false, in: today), "moved to an album")
        XCTAssertFalse(WindowPhotos.belongs(taken: longAgo, added: nil, changed: inside, touched: true, in: today))
    }

    func testOutsideTheWindowDoesNot() {
        XCTAssertFalse(WindowPhotos.belongs(taken: longAgo, added: longAgo, changed: longAgo, touched: false, in: today))
        XCTAssertFalse(WindowPhotos.belongs(taken: nil, added: nil, changed: nil, touched: false, in: today))
    }
}

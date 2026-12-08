import XCTest
@testable import HandyTools

/// 7 Dec (Manan): at 6:11 PM the list said "Today's drives" over a 6:06–6:21 PM and a 7:15 PM drive — yesterday's.
final class DriveDayTests: XCTestCase {
    private let cal: Calendar = { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "America/Chicago")!; return c }()
    private func at(_ day: Int, _ h: Int, _ m: Int) -> Date { cal.date(from: DateComponents(year: 2026, month: 12, day: day, hour: h, minute: m))! }
    private func drive(_ s: Date, _ e: Date) -> DriveStore.Drive {
        DriveStore.Drive(start: s, end: e, fromLat: 41.7, fromLng: -88.2, toLat: 41.75, toLng: -88.15, metres: 10_000)
    }

    func testYesterdaysDrivesAreNotCalledToday() {
        let now = at(7, 18, 11)
        let list = [drive(at(6, 18, 6), at(6, 18, 21)), drive(at(6, 19, 15), at(6, 19, 28))]
        XCTAssertEqual(DriveStore.heading(list, now: now, calendar: cal), "Drives to sort")
        XCTAssertEqual(DriveStore.dayLabel(at(6, 18, 6), now: now, calendar: cal), "Yesterday")
        XCTAssertEqual(DriveStore.dayLabel(at(7, 8, 0), now: now, calendar: cal), "Today")
        XCTAssertNotEqual(DriveStore.dayLabel(at(4, 9, 0), now: now, calendar: cal), "Today")
    }

    func testOnlyTodaysDrivesAreCalledToday() {
        let now = at(7, 18, 11)
        XCTAssertEqual(DriveStore.heading([drive(at(7, 8, 0), at(7, 8, 20))], now: now, calendar: cal), "Today's drives")
        XCTAssertEqual(DriveStore.heading([drive(at(7, 8, 0), at(7, 8, 20)), drive(at(6, 19, 15), at(6, 19, 28))], now: now, calendar: cal), "Drives to sort")
    }
}

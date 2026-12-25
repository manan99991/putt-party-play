import XCTest
import UserNotifications
@testable import HandyTools

/// What the widget is handed from the reminders iPhone holds.
final class NextUpFeedTests: XCTestCase {
    private func held(_ id: String, _ title: String, _ t: UNNotificationTrigger?, category: String = "", info: [AnyHashable: Any] = [:]) -> UNNotificationRequest {
        let c = UNMutableNotificationContent(); c.title = title; c.categoryIdentifier = category; c.userInfo = info
        return UNNotificationRequest(identifier: id, content: c, trigger: t)
    }
    func testEachKindGoesWhereItBelongs() {
        let daily = UNCalendarNotificationTrigger(dateMatching: DateComponents(hour: 8, minute: 0), repeats: true), soon = UNTimeIntervalNotificationTrigger(timeInterval: 900, repeats: false)
        let b = NextUpFeed.board([
            held("med-1", "Time for Sertraline", daily, category: MedSchedule.category),
            held("park-meter-end", "Parking time is up", soon),
            held("tool-abc-0", "Receipts to my sheet", daily, info: ["tool": "abc"]),
            held("warranty-1", "TV warranty ends", soon, info: ["open": "warranty"]),
            held("own-test-1", "Test", soon), held("done-1", "Your PDF is ready", nil)])
        let by = Dictionary(uniqueKeysWithValues: b.items.map { ($0.id, $0) })
        XCTAssertEqual(Set(by.keys), ["med-1", "park-meter-end", "tool-abc-0", "warranty-1"])
        XCTAssertEqual(by["med-1"]?.title, L("Medicine"), "the medicine's name never reaches the Home Screen")
        XCTAssertFalse(String(data: (try? JSONEncoder().encode(b)) ?? Data(), encoding: .utf8)?.contains("Sertraline") ?? true)
        XCTAssertEqual(by["med-1"]?.link, "tenzy://tool/medreminder"); XCTAssertEqual(by["med-1"]?.every?.hour, 8)
        XCTAssertEqual(by["tool-abc-0"]?.link, "tenzy://run/abc"); XCTAssertEqual(by["warranty-1"]?.link, "tenzy://tool/warranty")
        XCTAssertEqual(by["park-meter-end"]?.at.map { abs($0.timeIntervalSinceNow - 900) < 5 }, true)
        for i in b.items { XCTAssertNotNil(URL(string: i.link)) }
    }
}

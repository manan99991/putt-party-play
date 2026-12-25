import XCTest
@testable import HandyTools

/// Subscription Finder on statement lines as banks print them.
final class SubFinderTests: XCTestCase {
    private let now: Date = { var c = DateComponents(); c.year = 2026; c.month = 12; c.day = 11; return Calendar.current.date(from: c)! }()

    private let statement = """
    12/03 NETFLIX.COM 866-579-7172 CA $15.49
    12/01 LA FITNESS RECURRING 39.99
    11/28 APPLE.COM/BILL 866-712-7753 CA 2.99
    11/20 SHELL OIL 57442 48.20
    11/18 Spotify USA -11.99
    11/14 TRADER JOES #552 62.18
    11/01 LA FITNESS RECURRING 39.99
    11/03 NETFLIX.COM 866-579-7172 CA $15.49
    10/30 Payment Thank You -1,250.00
    """

    func testAmountsReadTheWayStatementsPrintThem() {
        XCTAssertEqual(SubFinder.amounts(in: "NETFLIX.COM 866-579-7172 CA $15.49"), [15.49], "a phone number isn't money")
        XCTAssertEqual(SubFinder.amounts(in: "Spotify USA -11.99"), [11.99])
        XCTAssertEqual(SubFinder.amounts(in: "Shell 48,20 €"), [48.20])
        XCTAssertEqual(SubFinder.amounts(in: "Payment 1,250.00"), [1250.00])
    }

    func testKnownServicesAndRepeatChargesAreFound() {
        let subs = SubFinder.find(in: statement, now: now)
        let names = Set(subs.map(\.name))
        XCTAssertTrue(names.contains("Netflix"))
        XCTAssertTrue(names.contains("Spotify"))
        XCTAssertTrue(names.contains { $0.hasPrefix("Apple") })
        XCTAssertTrue(names.contains("La Fitness"), "same merchant, same amount, two dates: \(names)")
        XCTAssertFalse(names.contains { $0.contains("Shell") || $0.contains("Trader") }, "one-off shopping isn't a subscription")
        XCTAssertFalse(names.contains { $0.contains("Thank") }, "a card payment isn't a subscription")
    }

    func testNetflixIsCountedOnceWithItsLatestCharge() {
        let n = SubFinder.find(in: statement, now: now).first { $0.name == "Netflix" }
        XCTAssertEqual(n?.times, 2)
        XCTAssertEqual(n?.amount, 15.49)
        XCTAssertEqual(n.map { Calendar.current.component(.month, from: $0.lastCharged ?? .distantPast) }, 12)
        XCTAssertEqual(n?.perYear ?? 0, 185.88, accuracy: 0.01)
    }

    func testAppleSubscriptionsOpenApplesOwnPage() {
        let a = SubFinder.find(in: statement, now: now).first { $0.name.hasPrefix("Apple") }!
        XCTAssertEqual(SubFinder.howToCancel(a).host, "apps.apple.com")
        let s = SubFinder.find(in: statement, now: now).first { $0.name == "Spotify" }!
        XCTAssertTrue(SubFinder.howToCancel(s).absoluteString.contains("cancel"))
    }

    func testAmountOnTheNextLine() {
        let subs = SubFinder.find(in: "Dec 2  SPOTIFY P2A9C\n$11.99\nDec 5 COFFEE 4.50", now: now)
        XCTAssertEqual(subs.first { $0.name == "Spotify" }?.amount, 11.99)
    }

    func testAReminderIsStillSetWhenItRenewsSoon() throws {
        var cal = Calendar(identifier: .gregorian); cal.timeZone = TimeZone(identifier: "America/Chicago")!
        func d(_ day: Int, _ h: Int) -> Date { cal.date(from: DateComponents(year: 2027, month: 3, day: day, hour: h))! }
        let far = try XCTUnwrap(SubFinder.reminder(before: d(20, 12), now: d(1, 10), cal: cal)); XCTAssertEqual(far.at, d(18, 9)); XCTAssertEqual(far.days, 2)
        let near = try XCTUnwrap(SubFinder.reminder(before: d(20, 12), now: d(18, 15), cal: cal)); XCTAssertEqual(near.at, d(19, 9)); XCTAssertEqual(near.days, 1)
        let today = try XCTUnwrap(SubFinder.reminder(before: d(20, 12), now: d(20, 14), cal: cal)); XCTAssertEqual(today.at, d(20, 15)); XCTAssertEqual(today.days, 0)
        XCTAssertNil(SubFinder.reminder(before: d(20, 12), now: d(21, 8), cal: cal), "it has already renewed")
    }
}

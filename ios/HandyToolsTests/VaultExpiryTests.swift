import XCTest
@testable import HandyTools

final class VaultExpiryTests: XCTestCase {
    private let now = Calendar.current.date(from: DateComponents(year: 2026, month: 11, day: 19))!

    func testPassportExpiryIsReadFromTheLabelledLine() {
        let text = "PASSPORT\nUNITED STATES OF AMERICA\nDate of birth 14 Jan 1986\nDate of issue 03 Mar 2021\nDate of expiry\n02 Mar 2031"
        let r = VaultExpiry.read(text, now: now)
        XCTAssertEqual(r.name, "Passport")
        let c = r.expires.map { Calendar.current.dateComponents([.year, .month, .day], from: $0) }
        XCTAssertEqual(c?.year, 2031); XCTAssertEqual(c?.month, 3); XCTAssertEqual(c?.day, 2)
    }

    func testCardMonthYearMeansTheEndOfThatMonth() {
        let d = VaultExpiry.monthYear("EXP 08/29")
        let c = d.map { Calendar(identifier: .gregorian).dateComponents([.year, .month, .day], from: $0) }
        XCTAssertEqual(c?.year, 2029); XCTAssertEqual(c?.month, 8); XCTAssertEqual(c?.day, 31)
    }

    func testRemindersSixMonthsAndOneMonthBeforeOnlyWhileAhead() {
        let exp = Calendar.current.date(from: DateComponents(year: 2027, month: 6, day: 1))!
        XCTAssertEqual(VaultExpiry.reminders(for: exp, now: now).map(\.months), [6, 1])
        let soon = Calendar.current.date(from: DateComponents(year: 2027, month: 2, day: 1))!
        XCTAssertEqual(VaultExpiry.reminders(for: soon, now: now).map(\.months), [1], "the 6-month moment already passed")
    }

    // 10 Dec: the machine-readable lines win (exact, with check digits), and American cards are read month first.
    func testMachineReadableLinesWin() {
        let text = "PASSPORT\nDate of expiry 15 APR 2032\nP<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<\nL898902C36UTO7408122F3204153ZE184226B<<<<<10"
        let r = VaultExpiry.read(text, now: now)
        XCTAssertEqual(r.name, "Passport")
        var g = Calendar(identifier: .gregorian); g.timeZone = TimeZone(identifier: "UTC")!
        let c = r.expires.map { g.dateComponents([.year, .month, .day], from: $0) }
        XCTAssertEqual(c?.year, 2032); XCTAssertEqual(c?.month, 4); XCTAssertEqual(c?.day, 15)
    }

    func testAmericanLicenceIsMonthFirst() {
        let text = "CALIFORNIA USA\nDRIVER LICENSE\nDL I1234568\nEXP 05/06/2028\nISS 05/06/2020"
        let r = VaultExpiry.read(text, now: now)
        let c = r.expires.map { Calendar.current.dateComponents([.year, .month, .day], from: $0) }
        XCTAssertEqual(c?.month, 5, "05/06/2028 on an American card is 6 May"); XCTAssertEqual(c?.day, 6)
        let eu = VaultExpiry.read("IDENTITY CARD\nDate of expiry\n05/06/2028", now: now)
        XCTAssertEqual(eu.expires.map { Calendar.current.component(.month, from: $0) }, 6, "elsewhere it's 5 June")
    }
}

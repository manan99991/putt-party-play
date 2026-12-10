import XCTest
@testable import HandyTools

/// 10 Dec: the on-device AI says what a scanned page is, but only with amounts, dates and senders printed on it.
final class ScanSmartAITests: XCTestCase {
    let bill = """
    ComEd
    An Exelon Company
    Account Number 1234567890
    Statement Date: 11/20/2026
    New charges 112.40
    Please pay by 12/28/2026
    Total amount 112.40
    """

    func testGroundedReadingIsUsed() {
        let rules = ScanSmart.read(bill)
        let r = ScanSmartAI.merge(rules: rules, ai: .init(kind: "bill", from: "ComEd", amount: 112.40, due: "12/28/2026"), text: bill)
        XCTAssertEqual(r.kind, .bill)
        XCTAssertEqual(r.from, "ComEd")
        XCTAssertEqual(r.amount, 112.40)
        XCTAssertTrue(r.name.hasPrefix("ComEd bill"), r.name)
    }

    func testInventedAmountDateAndSenderAreDropped() {
        let rules = ScanSmart.read(bill)
        let r = ScanSmartAI.merge(rules: rules, ai: .init(kind: "bill", from: "Nicor Gas", amount: 99.99, due: "01/05/2027"), text: bill)
        XCTAssertNotEqual(r.from, "Nicor Gas")
        XCTAssertNotEqual(r.amount, 99.99)
        XCTAssertFalse(r.due.map { Calendar.current.component(.year, from: $0) == 2027 } ?? false)
    }
}

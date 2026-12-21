import XCTest
@testable import HandyTools

final class BillSplitTests: XCTestCase {
    func testEachPaysForWhatTheyHadPlusTheirShareOfTaxAndTip() {
        // Ana had the 20 burger, Ben the 10 salad, both shared the 6 fries. Tax 3, tip 6.
        let s = BillSplit.shares(items: [20, 10, 6], who: [[0], [1], [0, 1]], people: 2, tax: 3, tip: 6)
        XCTAssertEqual(s[0], 28.75, accuracy: 0.001)   // 23 of items, plus 23/36 of the 9
        XCTAssertEqual(s[1], 16.25, accuracy: 0.001)
        XCTAssertEqual(s.reduce(0, +), 45.0, accuracy: 0.001)
    }

    func testPenniesAlwaysAddUp() {
        let s = BillSplit.shares(items: [10], who: [[0, 1, 2]], people: 3, tax: 0, tip: 0)
        XCTAssertEqual(s.reduce(0, +), 10.0, accuracy: 0.0001)
        XCTAssertEqual(Set(s.map { ($0 * 100).rounded() }), [333, 334])
    }

    func testAnItemNobodyTookIsShared() {
        let s = BillSplit.shares(items: [12, 8], who: [[0], []], people: 2, tax: 0, tip: 0)
        XCTAssertEqual(s, [16, 4])
    }

    func testNoPeopleNoShares() { XCTAssertTrue(BillSplit.shares(items: [5], who: [[0]], people: 0, tax: 0, tip: 0).isEmpty) }

    func testADiscountIsSharedAndTheSharesMatchTheReceipt() {
        // 20 + 30, 5 off, 4.05 tax: the receipt says 49.05.
        let off = BillSplit.adjustment(items: [20, 30], tax: 4.05, tip: 0, total: 49.05)
        XCTAssertEqual(off, -5, accuracy: 0.001)
        let s = BillSplit.shares(items: [20, 30], who: [[0], [1]], people: 2, tax: 4.05 + off, tip: 0)
        XCTAssertEqual(s.reduce(0, +), 49.05, accuracy: 0.001)
        XCTAssertEqual(s[0], 19.62, accuracy: 0.011); XCTAssertEqual(s[1], 29.43, accuracy: 0.011)
    }
    func testABillThatAddsUpOrIsMisreadIsLeftAlone() {
        XCTAssertEqual(BillSplit.adjustment(items: [20, 30], tax: 4, tip: 0, total: 54), 0)
        XCTAssertEqual(BillSplit.adjustment(items: [20, 30], tax: 4, tip: 9, total: 54), 0, "total printed before the tip")
        XCTAssertEqual(BillSplit.adjustment(items: [20, 30], tax: 4, tip: 0, total: nil), 0)
        XCTAssertEqual(BillSplit.adjustment(items: [20], tax: 4, tip: 0, total: 120), 0, "an item is missing: nothing made up")
        XCTAssertTrue(BillSplit.looksIncomplete(items: [20], tax: 4, tip: 0, total: 120))
        XCTAssertFalse(BillSplit.looksIncomplete(items: [20, 30], tax: 4, tip: 0, total: 54))
    }
}

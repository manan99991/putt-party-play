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
}

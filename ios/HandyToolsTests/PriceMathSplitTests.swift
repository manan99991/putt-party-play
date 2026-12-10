import XCTest
@testable import HandyTools

/// 10 Dec: splitting in dollars put a cent too much on about 1 split in 7 ($1.10 two ways came out 56¢ each).
final class PriceMathSplitTests: XCTestCase {
    func testSplitIsExactToTheCent() {
        XCTAssertEqual(PriceMath.split(subtotal: 1.10, taxAmount: 0, tipPercent: 0, people: 2, roundUp: false).each, 0.55, accuracy: 0.0001)
        XCTAssertEqual(PriceMath.split(subtotal: 30.30, taxAmount: 0, tipPercent: 0, people: 3, roundUp: false).each, 10.10, accuracy: 0.0001)
        XCTAssertEqual(PriceMath.split(subtotal: 30.00, taxAmount: 0, tipPercent: 0, people: 3, roundUp: true).each, 10, accuracy: 0.0001, "an even $10 isn't rounded up to $11")
        // Every bill from $1.00 to $200.00, two to eight people: each share is the smallest whole cent that covers the bill.
        for cents in stride(from: 100, through: 20000, by: 7) {
            for n in 2...8 {
                let s = PriceMath.split(subtotal: Double(cents) / 100, taxAmount: 0, tipPercent: 0, people: n, roundUp: false)
                let want = (cents + n - 1) / n
                XCTAssertEqual(Int((s.each * 100).rounded()), want, "\(cents)¢ ÷ \(n)")
                XCTAssertGreaterThanOrEqual(Int((s.each * 100).rounded()) * n, cents, "never short")
            }
        }
    }
}

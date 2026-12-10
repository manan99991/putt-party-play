import XCTest
@testable import HandyTools

/// 10 Dec: half a cent rounds up on the amount as written (1.005 is stored as 1.00499… and used to come out 1.00).
final class InvoiceRoundingTests: XCTestCase {
    func testHalfACentRoundsUp() {
        XCTAssertEqual(Invoice.round2(1.005), 1.01, accuracy: 0.0001)
        XCTAssertEqual(Invoice.round2(2.675), 2.68, accuracy: 0.0001)
        XCTAssertEqual(Invoice.round2(10.004), 10.00, accuracy: 0.0001)
        XCTAssertEqual(Invoice.round2(-1.005), -1.01, accuracy: 0.0001)
    }
}

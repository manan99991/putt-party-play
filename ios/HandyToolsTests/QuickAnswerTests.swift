import XCTest
@testable import HandyTools

/// The Home ask box answers sums, tips and conversions as you type (10 Dec deep pass).
final class QuickAnswerTests: XCTestCase {
    private func line(_ q: String) -> String? { QuickAnswer.answer(q)?.line }
    func testConversions() {
        XCTAssertEqual(line("how many tbsp in a cup"), "1 cup = 16 tbsp")
        XCTAssertEqual(line("convert 72 f to c"), "72 °F = 22.22 °C")
        XCTAssertEqual(line("100 lbs to kg"), "100 lbs = 45.36 kg")
    }
    func testMoney() {
        XCTAssertEqual(line("20% tip on 64"), "Tip 12.80 · total 76.80")
        XCTAssertEqual(line("30% off 59.99"), "41.99")
        XCTAssertEqual(line("15% of 80"), "12")
    }
    func testSums() {
        XCTAssertEqual(line("what is (18 + 4) x 3"), "66")
        XCTAssertNil(line("1/0"))
        XCTAssertNil(line("12/25"), "a date is not a sum")
        XCTAssertNil(line("call mom at 3"))
        XCTAssertNil(line("remove background"))
    }
}

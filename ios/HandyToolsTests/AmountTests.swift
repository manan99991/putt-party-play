import XCTest
@testable import HandyTools

/// Money typed by a person: read right, and put back in its box with every digit.
final class AmountTests: XCTestCase {
    private let us = Locale(identifier: "en_US"), de = Locale(identifier: "de_DE"), inr = Locale(identifier: "en_IN")

    func testTypedAmounts() {
        for (t, v) in [("1,200", 1200), ("1,234.56", 1234.56), ("1.234,56", 1234.56), ("12.50", 12.5), ("12,50", 12.5), ("$1,200.00", 1200), ("1,234,567", 1_234_567), ("0.125", 0.125), ("1.125", 1.125), (".5", 0.5), ("85", 85), ("1 200", 1200)] as [(String, Double)] {
            XCTAssertEqual(Amount.parse(t, locale: us) ?? -1, v, accuracy: 0.0001, "\(t) in the US")
        }
        for (t, v) in [("1.200", 1200), ("1.234,56", 1234.56), ("4,5", 4.5), ("1,125", 1.125), ("1.234.567", 1_234_567)] as [(String, Double)] {
            XCTAssertEqual(Amount.parse(t, locale: de) ?? -1, v, accuracy: 0.0001, "\(t) in Germany")
        }
        XCTAssertEqual(Amount.parse("1,23,456.50", locale: inr) ?? -1, 123_456.5, accuracy: 0.001); XCTAssertEqual(Amount.parse("१२०", locale: inr), 120)
        for none in ["", "  ", ".", "abc", ","] { XCTAssertNil(Amount.parse(none, locale: us), "\(none)") }
    }

    /// What's shown in the box must read back as the same number, in every region.
    func testAPriceSurvivesTheBox() {
        for l in [us, de, inr, Locale(identifier: "fr_FR"), Locale(identifier: "hi_IN"), Locale(identifier: "ja_JP")] {
            for v in [12_345.67, 1_234_567, 0.99, 1200, 85, 1.125, 4.5] { XCTAssertEqual(Amount.parse(Amount.typed(v, locale: l), locale: l) ?? -1, v, accuracy: 0.00001, "\(v) in \(l.identifier): \(Amount.typed(v, locale: l))") }
        }
    }
}

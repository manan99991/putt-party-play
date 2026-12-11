import XCTest
@testable import HandyTools

/// 10 Dec, on Manan's iPhone: "buy a used Civic for 14000 or lease a new one for 299 a month" came back calling the
/// 14,000 car the lower upfront cost, with no totals and a "ready to send" card repeating the question.
final class ThinkNumbersTests: XCTestCase {
    let civic = "Should I buy a used Honda Civic for 14000 or lease a new one for 299 a month? I drive 15000 miles a year"

    func testWorksOutTheCivicNumbers() throws {
        let lines = try XCTUnwrap(ThinkNumbers.compare(civic))
        XCTAssertTrue(lines[0].contains("47 months"), lines[0])
        XCTAssertTrue(lines[1].contains("10,764") && lines[1].contains("17,940"), lines[1])
        XCTAssertTrue(lines.last!.contains("10,000–12,000 miles"), lines.last!)
    }

    func testMilesAreNotMoney() {
        XCTAssertFalse(ThinkNumbers.amounts(in: civic).contains { $0.value == 15000 })
    }

    func testKeepsCurrencyAndSkipsLoans() {
        XCTAssertEqual(ThinkNumbers.compare("Keep my gym at $45/month or buy a $900 home rower?")?.first,
                       "$45 a month adds up to $900 after about 20 months (about 1.7 years).")
        XCTAssertNil(ThinkNumbers.compare("Rent at £1,200 a month or buy for £250k with 10% down?"))
        XCTAssertNil(ThinkNumbers.compare("Should I go to the party or stay home?"))
    }

    func testCheckedFixesADecision() {
        var a = ThinkBrain.Answer(kind: .decision, understood: "", headline: "Buy or lease")
        a.options = [ThinkBrain.Option(name: "Buy the used Civic for 14000", pros: [.init(text: "Lower upfront cost", weight: 2), .init(text: "No mileage limits", weight: 2)], cons: []),
                     ThinkBrain.Option(name: "Lease new for 299 a month", pros: [.init(text: "Newer car", weight: 2)], cons: [])]
        a.rewrite = "Should I buy a used Honda Civic for 14000 or lease a new one for 299 a month?"
        let c = ThinkBrain.checked(a, asked: civic)
        XCTAssertEqual(c.sections.first?.title, "The numbers")
        XCTAssertEqual(c.options[0].pros.map(\.text), ["No mileage limits"])
        XCTAssertEqual(c.rewrite, "")
    }
}

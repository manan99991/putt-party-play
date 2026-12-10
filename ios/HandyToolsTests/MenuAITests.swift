import XCTest
@testable import HandyTools

/// 10 Dec: what a dish is usually made with can only raise a question, never make a dish safe.
final class MenuAITests: XCTestCase {
    func testParsesTheModelsLines() {
        let f = MenuAI.parse("1: rice noodles, peanuts, egg, fish sauce\n2: none\n3: cheese, wheat", count: 3)
        XCTAssertEqual(f[1], [.nuts, .egg, .fish])   // rice noodles are not wheat
        XCTAssertNil(f[2])
        XCTAssertEqual(f[3], [.dairy, .gluten])
    }

    func testUsuallyTurnsFitsIntoAsk() {
        var padThai = MenuReader.Item(section: "Noodles", name: "Pad Thai", detail: "", price: 14, priceText: "14", flags: [.chicken])
        padThai.usually = [.nuts, .egg]
        if case .ask(let why) = MenuReader.verdict(padThai, diets: [.noNuts]) { XCTAssertTrue(why.contains("nuts")) }
        else { XCTFail("a dish usually made with peanuts must say ask for someone avoiding nuts") }
    }
}

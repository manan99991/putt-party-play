import XCTest
@testable import HandyTools

/// 10 Dec: the on-device AI reads receipts first, but may only use numbers actually printed on the receipt.
final class ReceiptAITests: XCTestCase {
    // Real SROIE layout: labels and amounts read apart, so the rules pick the tax (3.45) instead of the total.
    let scrambled = """
    SYARIKAT PERNIAGAAN GIN KEE
    TOTAL:
    3.45
    TOTAL SALES (EXCLUDING GST) :
    TOTAL GST :
    TOTAL SALES (INCLUSIVE OF GST) :
    CASH :
    57.50
    3.45
    60.95
    60.95
    0.00
    """

    func testGroundedModelTotalWins() {
        let rules = DataGrab.receipt(scrambled)
        var ai = ReceiptAI.Reading(); ai.merchant = "Syarikat Perniagaan Gin Kee"; ai.total = 60.95
        let r = ReceiptAI.merge(rules: rules, ai: ai, text: scrambled)
        XCTAssertEqual(r.total, 60.95)
        XCTAssertEqual(r.merchant, "Syarikat Perniagaan Gin Kee")
    }

    func testInventedAmountIsIgnored() {
        let rules = DataGrab.receipt(scrambled)
        var ai = ReceiptAI.Reading(); ai.total = 61.00; ai.merchant = "Starbucks"
        let r = ReceiptAI.merge(rules: rules, ai: ai, text: scrambled)
        XCTAssertNotEqual(r.total, 61.00, "a total that isn't printed must never be used")
        XCTAssertNotEqual(r.merchant, "Starbucks", "a shop name that isn't on the receipt must never be used")
    }

    func testInventedItemsAreIgnored() {
        let rules = DataGrab.receipt(scrambled)
        var ai = ReceiptAI.Reading(); ai.items = [("Rope clip", 4.77), ("Screwdriver", 99.99)]
        let r = ReceiptAI.merge(rules: rules, ai: ai, text: scrambled)
        XCTAssertFalse(r.items.contains { $0.0 == "Screwdriver" })
    }
}

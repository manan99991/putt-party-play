import XCTest
@testable import HandyTools

/// 10 Dec (Manan's real message): a fake Apple Pay charge with a number to call scored only 45 "Suspicious".
/// A callback scam must read as "Likely a scam"; an ordinary purchase alert must not.
final class CallbackScamTests: XCTestCase {
    static let applePayCallback = """
    Apple Pay - Unrecognized Transaction
    A recent payment made through Apple Pay may be worth checking. Take a look at the transaction details to see if you recognize it.
    Transaction Summary
    Merchant: Online Pay (PORNHUB)
    Payment Amount: USD $129.89
    Transaction Date: December 10, 2026
    Reference ID: QU0947093
    If you recognize and approved this payment, there's nothing else you need to do.
    If you did NOT make this purchase - you must call within 3 hours to stop the charge and protect your tunds. Delays may result in permanent loss and restricted account access.
    Report this transaction immediately:
    +1(888)360-9447
    - Security Team (US)
    +1(888)360-9447
    Apple Pay © 2026 Payment
    """

    func testFakeApplePayChargeIsLikelyAScam() {
        let r = ScamAnalyzer.analyze(Self.applePayCallback)
        XCTAssertEqual(r.verdict, .likelyScam)
        XCTAssertGreaterThanOrEqual(r.score, 85)
        XCTAssertEqual(r.findings.first?.title, "A charge you didn't make, and a number to call")
        XCTAssertTrue(r.findings.contains { $0.title == "Uses embarrassment so you act alone" })
        XCTAssertTrue(ScamAnalyzer.advice(for: r).first?.hasPrefix("Don't call that number") == true)
    }

    func testGeekSquadRenewalCallback() {
        let r = ScamAnalyzer.analyze("Your Geek Squad subscription auto-renewal of $399.99 has been processed. Invoice number GS-88213. If you didn't authorize this, call our billing department at 1-808-555-0142 within 24 hours to cancel.")
        XCTAssertEqual(r.verdict, .likelyScam)
    }

    func testOrdinaryCardAlertStaysCalm() {
        let r = ScamAnalyzer.analyze("Chase: Your card ending 1234 was used for $25.40 at STARBUCKS on Dec 10. Reply STOP to opt out.")
        XCTAssertNotEqual(r.verdict, .likelyScam)
    }

    func testAIVerdictLineIsRead() {
        XCTAssertEqual(ScamVerdictCard.readAIVerdict(from: "VERDICT: scam\nWHY: fake charge.\nDO: ignore."), .likelyScam)
        XCTAssertEqual(ScamVerdictCard.readAIVerdict(from: "VERDICT: ordinary\nWHY: a reminder."), .lowRisk)
        XCTAssertNil(ScamVerdictCard.readAIVerdict(from: "Sorry, I can't help with that."))
        XCTAssertEqual(ScamVerdictCard.aiReadable("VERDICT: scam\nWHY: Fake charge.\nDO: Don't call."), "Fake charge. Don't call.")
    }
}

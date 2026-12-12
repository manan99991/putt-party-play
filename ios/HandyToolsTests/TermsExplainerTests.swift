import XCTest
@testable import HandyTools

/// What Am I Agreeing To? — the rules work on every phone, so they're checked on real wording.
final class TermsExplainerTests: XCTestCase {
    /// The email Manan got on 12 Dec 2026, word for word.
    let xMoney = """
    Annual Review of X Money Terms and Policies
    X Payments LLC
    Date of notice: December 12, 2026
    Hi Manan,
    Please take a moment to review the terms and policies governing your X Money Account, including Terms of Service, Privacy Policy, Cardholder and Account Agreements, and Cashback Rewards Terms.
    We may change these terms from time to time. By continuing to use X Money after changes become effective, you agree to the updated terms.
    Review terms
    Questions? Chat with support 24/7 in the Money tab.
    """

    func testTheXMoneyEmailIsANoticeThatPointsToTheTerms() {
        XCTAssertTrue(TermsExplainer.isJustANotice(xMoney))
        XCTAssertEqual(TermsExplainer.company(in: xMoney), "X Payments LLC")
        let ids = TermsExplainer.flags(in: xMoney).map(\.id)
        XCTAssertEqual(ids, ["continueuse"], "keep using it = agreeing; 'may change' folds into it")
        let e = TermsExplainer.fallback(xMoney, flags: TermsExplainer.flags(in: xMoney), notice: true, company: "X Payments LLC", changed: nil)
        XCTAssertTrue(e.whatItIs.contains("doesn't say what's in them"))
        XCTAssertTrue(e.actions.first?.contains("Open the link") ?? false)
    }

    func testRealTermsWordingIsFound() {
        let terms = """
        PLEASE READ CAREFULLY. Any dispute will be resolved by binding arbitration, and you waive any right to participate in a class action lawsuit. \
        You may opt out of this arbitration agreement within 30 days of accepting these Terms. Your subscription renews automatically each month until you cancel. \
        All payments are non-refundable. We may share your information with our advertising partners. We may use your content to train our machine learning models. \
        We may suspend or terminate your account at any time for any reason. These Terms are governed by the laws of the State of Texas.
        """
        let ids = Set(TermsExplainer.flags(in: terms).map(\.id))
        for want in ["arbitration", "classaction", "optout", "autorenew", "nofund", "share", "aitraining", "terminate", "law"] {
            XCTAssertTrue(ids.contains(want), "missed \(want): \(ids)")
        }
        XCTAssertEqual(TermsExplainer.flags(in: terms).first { $0.id == "optout" }!.deadlineDays, 30)
        XCTAssertFalse(TermsExplainer.isJustANotice(terms))
        XCTAssertTrue(TermsExplainer.flags(in: terms).first!.watch, "the ones worth a second look come first")
    }

    func testNothingScaryInAFriendlyTextSaysNothing() {
        XCTAssertTrue(TermsExplainer.flags(in: "Thanks for being a customer. Have a great day.").isEmpty)
    }

    func testOnlyWhatChangedIsShownNextTime() {
        let old = "You can cancel any time. We do not share your data."
        let new = "You can cancel any time. We may share your information with our partners."
        let d = TermsExplainer.changes(old: old, new: new)
        XCTAssertEqual(d.added, ["We may share your information with our partners."])
        XCTAssertEqual(d.removed, ["We do not share your data."])
    }

    func testLongPoliciesKeepTheImportantSentencesForTheAI() {
        let filler = String(repeating: "This paragraph explains ordinary things about the service in detail. ", count: 400)
        let text = filler + "Any dispute will be resolved by binding arbitration."
        let ex = TermsExplainer.excerpt(text, limit: 2_000)
        XCTAssertLessThanOrEqual(ex.count, 2_000)
        XCTAssertTrue(ex.contains("arbitration"), "the clause at the very end still reaches the AI")
    }
}

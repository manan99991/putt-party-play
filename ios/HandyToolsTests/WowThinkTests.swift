import XCTest
@testable import HandyTools

/// Think it through: what is asked is answered, with the right number. Scored on real questions, and nothing else may be mistaken for one.
final class WowThinkTests: XCTestCase {
    private let cal: Calendar = { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "UTC")!; return c }()
    private var now: Date { cal.date(from: DateComponents(year: 2026, month: 12, day: 24, hour: 10))! }
    private func head(_ q: String) -> String? { ThinkExact.answer(q, now: now, cal: cal)?.headline }

    func testDates() {
        for (q, a) in [("How many days until March 12?", "78 days"), ("how many weeks until January 7", "2 weeks"), ("How long until New Year's Eve?", "7 days"), ("How many days between January 1 and March 1 2027?", nil), ("how many days from 2026-01-01 to 2026-12-31", "364 days"), ("How many days until Christmas?", "1 day"), ("how many days until today", "That's today")] as [(String, String?)] where a != nil { XCTAssertEqual(head(q), a, q) }
        XCTAssertTrue(head("What date is 90 days from today?")?.contains("March 24, 2027") ?? head("What date is 90 days from today?")?.contains("24 March 2027") ?? false, head("What date is 90 days from today?") ?? "nothing")
    }
    func testMoney() {
        XCTAssertEqual(head("What is the payment on a $20,000 loan at 6% for 5 years?"), "$386.66 a month"); XCTAssertEqual(head("monthly payment for a 300k mortgage at 6.5% over 30 years"), "1,896.20 a month")
        XCTAssertEqual(head("How do I save $5,000 in 10 months?"), "$500 a month"); XCTAssertEqual(head("Should I lease for $300 a month or buy it for $15,000 if I keep it 5 years?"), "Buying pays off after 4.2 years")
        XCTAssertEqual(head("what is 15% of 80"), "12")
        let a = ThinkExact.answer("Should I lease for $300 a month or buy it for $15,000 if I keep it 5 years?", now: now, cal: cal); XCTAssertTrue(a?.sections[0].bullets.contains { $0.contains("$18,000") } ?? false, "\(String(describing: a))")
    }
    func testOtherQuestionsAreLeftAlone() {
        for q in ["I'm worried about money and my job", "How do I save my marriage?", "Should I move to Boston?", "What should I cook with 2 eggs and rice", "I have 3 days until my exam and I'm scared", "How do I save battery on my phone?", "Plan a 3 day trip to Boston with two kids", "My landlord wants $300 more a month, what should I do?", "Write a message to my boss, I'm sick today"] { XCTAssertNil(ThinkExact.answer(q, now: now, cal: cal), q) }
    }
    /// On a phone without Apple Intelligence: an answer, not "needs Apple Intelligence".
    func testEverydayQuestionsAreAnsweredOnEveryPhone() {
        for (q, must) in [("Write a message to my boss that I'm sick today", "unwell"), ("Write an email asking for a refund, the shoes arrived broken", "refund"), ("write a text to say no to a party invitation", "can't"), ("Write a note to thank my teacher", "Thank you"), ("Help me write an apology to my sister", "sorry"),
                          ("getting ready for a job interview", "CV"), ("checklist for my surgery", "medicines"), ("packing for a trip to Spain", "Passport"), ("prepare for my doctor's appointment", "questions"),
                          ("How long will it take to paint a room?", "coat"), ("how long does it take to assemble an IKEA wardrobe", "afternoon")] {
            let a = ThinkBrain.builtIn(q, region: "US", now: now), all = ([a.headline, a.rewrite, a.recommendation] + a.sections.flatMap(\.bullets) + a.steps.map(\.text) + a.variants.map(\.text)).joined(separator: " ")
            XCTAssertFalse(a.headline.contains("needs Apple Intelligence"), q); XCTAssertTrue(all.localizedCaseInsensitiveContains(must), "\(q): \(a.kind) \(all.prefix(200))")
        }
        XCTAssertEqual(ThinkBrain.builtIn("Write a message to my boss that I'm sick today").variants.map(\.label), ["Short", "Warm", "Firm"])
    }
    func testDistressStillComesFirst() { XCTAssertNotNil(ThinkBrain.builtIn("I want to kill myself, how many days until Friday").support) }
}

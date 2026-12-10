import XCTest
@testable import HandyTools

/// 10 Dec: brain dumps the way people type them. Sentences, "but", and "and" before a new job each make a step; "I need
/// to" and "so much to do" don't; "milk and eggs" stays one shop; a sentence about how you feel shapes the plan, not a step.
final class PlannerSplitTests: XCTestCase {
    private func titles(_ s: String) -> [String] { ThinkingEngine.split(s) }

    func testSplitsTheWayPeopleType() {
        XCTAssertEqual(titles("so much to do. taxes. renew passport. return the amazon package. fix the leaky tap. text the plumber"),
                       ["taxes", "renew passport", "return the amazon package", "fix the leaky tap", "text the plumber"])
        XCTAssertEqual(titles("I still need to get groceries and reply to Sarah's email and pay the electric bill"),
                       ["get groceries", "reply to Sarah's email", "pay the electric bill"])
        XCTAssertEqual(titles("buy milk and eggs"), ["buy milk and eggs"], "a shopping list joined by 'and' is one job")
        XCTAssertEqual(titles("should shower. should eat something"), ["shower", "eat something"])
        XCTAssertEqual(titles("call Dr. Lee about the 3.5 mg dose"), ["call Dr. Lee about the 3.5 mg dose"], "no split at Dr. or 3.5")
        XCTAssertEqual(titles("finish the deck then send it to Ana"), ["finish the deck", "send it to Ana"])
        XCTAssertEqual(titles("call vendor, buy milk"), ["call vendor", "buy milk"], "commas still split")
    }

    func testHowYouFeelShapesThePlanNotTheSteps() {
        let p = UntanglePlan.make(from: "I have a headache and feel awful but I still need to get groceries and reply to Sarah's email and pay the electric bill",
                                  start: Date(timeIntervalSince1970: 1_800_000_000))
        let jobs = p.steps.filter { !$0.isRest && $0.kind != .care && $0.kind != .getUp }.map(\.title)
        XCTAssertEqual(Set(jobs), ["Get groceries", "Reply to Sarah's email", "Pay the electric bill"])
        XCTAssertTrue(p.situation.unwell)
        let bed = UntanglePlan.make(from: "can't get out of bed. should shower. should eat something. work emails piling up", start: Date(timeIntervalSince1970: 1_800_000_000))
        XCTAssertEqual(bed.steps.first?.kind, .getUp)
        XCTAssertEqual(bed.steps.filter { !$0.isRest && $0.kind != .getUp && $0.kind != .care }.map(\.title), ["Shower", "Eat something", "Work emails piling up"])
    }
}

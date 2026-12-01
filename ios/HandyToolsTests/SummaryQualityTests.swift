import XCTest
@testable import HandyTools

/// 1 Dec: a 2,090-word recording was "summarised" as "Right. Right? Right? Right? Um, you know." These tests use a
/// transcript shaped like that one (real sentences from it, plus the same one-word replies and fillers) and assert the
/// summary is made of full, substantive sentences — never filler.
final class SummaryQualityTests: XCTestCase {
    static let talk: String = {
        let real = [
            "Hey Matthew, sorry, it won't take more than 5 minutes.",
            "So I spoke to Zana and as expected the development team keeps on going back and changing the goal posts.",
            "They keep on adding and moving stuff because they themselves were not clear about what's needed.",
            "I asked whether we will be able to deliver this before December 15th and she said yes, as long as the scope is locked.",
            "Pretty much everybody on the team has been bringing up that we are asked to do one thing and then they change it.",
            "The testing environment is still not ready and that is the biggest risk to the delivery date.",
            "We agreed that the scope will be frozen on Friday and any new request goes into the next release.",
            "Zana will send the final requirements document and the team will confirm the estimate on Monday.",
        ]
        var out: [String] = []
        for (i, s) in real.enumerated() {
            out.append(s)
            for _ in 0..<(3 + i % 3) { out.append("Right?"); out.append("Um, you know."); out.append("Okay."); out.append("Right.") }
        }
        return out.joined(separator: " ")
    }()

    func testFiveSentenceSummaryIsRealSentencesNotFiller() {
        let s = TextTools.summarize(Self.talk, sentences: 5)
        XCTAssertEqual(s.count, 5)
        for line in s {
            XCTAssertGreaterThanOrEqual(line.split(separator: " ").count, 8, "too short to be a point: \(line)")
            XCTAssertFalse(line.lowercased().hasPrefix("right"), line)
        }
        let joined = s.joined(separator: " ").lowercased()
        XCTAssertTrue(joined.contains("scope") || joined.contains("december"), "must carry the actual subject: \(joined)")
    }

    func testOneAndThreeSentenceLengthsAreSubstantial() {
        for n in [1, 3] {
            let s = TextTools.summarize(Self.talk, sentences: n)
            XCTAssertEqual(s.count, n)
            XCTAssertGreaterThanOrEqual(s.joined(separator: " ").split(separator: " ").count, 10 * n - 4)
        }
    }

    func testRepeatedSentencesAreNotPickedTwice() {
        let t = (0..<6).map { _ in "The shipment will arrive on Tuesday at the main warehouse." }.joined(separator: " ")
            + " Invoices must be paid before the end of the month to avoid a late fee. The new supplier offers a ten percent discount on bulk orders."
        let s = TextTools.summarize(t, sentences: 3)
        XCTAssertEqual(Set(s).count, s.count)
    }

    func testFillerNeverLeadsAPickedSentence() {
        XCTAssertEqual(TextTools.tidySpoken("Um, so, okay, the budget is approved for next quarter."), "The budget is approved for next quarter.")
    }
}

final class SummaryEngineTests: XCTestCase {
    func testBuiltInRouteGivesRealSentencesFromARecordingFullOfFiller() async {
        let s = await SummaryEngine.summarize(SummaryQualityTests.talk, sentences: 5)
        XCTAssertEqual(s.count, 5)
        XCTAssertTrue(s.allSatisfy { $0.split(separator: " ").count >= 6 }, "\(s)")
        XCTAssertTrue(s.joined(separator: " ").lowercased().contains("scope"))
    }
    func testModelAnswerIsCutToTheRequestedSentences() {
        let out = "Here you go:\n- The team agreed to freeze the scope on Friday.\n- New requests go into the next release.\n\n3. Zana sends the requirements."
        XCTAssertEqual(SummaryEngine.clean(out, count: 2).count, 2)
    }
}

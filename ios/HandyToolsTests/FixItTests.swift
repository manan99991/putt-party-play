import XCTest
@testable import HandyTools

/// Fix It's written answers (Engines/FixIt.swift): codes read off a display find the right fix, and every answer
/// says what it means and what to do.
final class FixItTests: XCTestCase {
    func testADisplayCodeFindsItsFix() {
        XCTAssertEqual(FixIt.codes(in: "SAMSUNG  4C").matches.first?.answer.id, "sam-4c")
        XCTAssertEqual(FixIt.codes(in: "LG\nOE").matches.first?.answer.id, "lg-oe")
        XCTAssertEqual(FixIt.codes(in: "Bosch Serie 4  E15").matches.first?.answer.id, "bosch-e15")
    }

    func testDisplayMixUpsStillMatch() {
        XCTAssertEqual(FixIt.codes(in: "LG 0E").matches.first?.answer.id, "lg-oe", "a display's O reads as 0")
        XCTAssertEqual(FixIt.codes(in: "Samsung 5UD").matches.map(\.answer.id), ["sam-sud"], "S reads as 5")
    }

    func testTheBrandOnScreenWins() {
        let r = FixIt.codes(in: "LG UE")
        XCTAssertEqual(r.brand, "LG")
        XCTAssertEqual(r.matches.map(\.answer.id), ["lg-ue"], "Samsung's UE isn't offered on an LG")
        XCTAssertEqual(Set(FixIt.codes(in: "UE").matches.map(\.brand)), ["Samsung", "LG"], "no brand: both")
    }

    func testOrdinaryWordsAreNotCodes() {
        XCTAssertTrue(FixIt.codes(in: "Delicates  Quick Wash  Spin 1200  Temp 40").matches.isEmpty)
    }

    func testEveryAnswerSaysWhatToDo() {
        var ids = Set<String>()
        for k in FixIt.Kind.allCases {
            XCTAssertFalse(FixIt.answers(k).isEmpty, "\(k) has answers")
            for a in FixIt.answers(k) {
                XCTAssertTrue(ids.insert(a.id).inserted, "\(a.id) is listed once")
                XCTAssertFalse(a.title.isEmpty); XCTAssertFalse(a.meaning.isEmpty)
                if k != .laundry { XCTAssertFalse(a.steps.isEmpty, "\(a.id) has steps") }
                XCTAssertNotNil(FixIt.answer(id: a.id))
            }
        }
    }

    func testDangerousCarLightsSayStop() {
        for id in ["car-oil", "car-temp", "car-brake", "car-engine-flash"] {
            XCTAssertEqual(FixIt.answer(id: id)?.urgency, .stopNow, id)
        }
    }

    func testTheSearchLinkCarriesTheQuestion() {
        XCTAssertTrue(FixIt.searchURL("Samsung 4C error code").absoluteString.contains("Samsung%204C"))
    }
}

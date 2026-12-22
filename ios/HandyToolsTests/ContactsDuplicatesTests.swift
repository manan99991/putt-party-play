import XCTest
@testable import HandyTools

/// Merging can't be undone in iPhone's Contacts, so two people must never be joined because they share a landline.
final class ContactsDuplicatesTests: XCTestCase {
    private func rec(_ id: String, _ name: String, _ nums: [String] = [], _ mails: [String] = []) -> ContactRec {
        ContactRec(id: id, name: name, numbers: nums, emails: mails)
    }
    private func ids(_ recs: [ContactRec]) -> [Set<String>] { ContactsEngine.groups(recs).map { Set($0.map(\.id)) } }

    func testAHomeNumberDoesNotJoinAFamily() {
        XCTAssertEqual(ids([rec("a", "John Smith", ["(630) 555-0100"]), rec("b", "Jane Smith", ["630-555-0100"]), rec("c", "Priya Patel", ["6305550100"])]), [])
    }

    func testTheSamePersonOnTheSameNumberIsFound() {
        XCTAssertEqual(ids([rec("a", "John Smith", ["+1 630 555 0100"]), rec("b", "J. Smith", ["6305550100"])]), [["a", "b"]])
        XCTAssertEqual(ids([rec("a", "José García", ["6305550100"]), rec("b", "Jose Garcia Lopez", ["6305550100"])]), [["a", "b"]])
        XCTAssertEqual(ids([rec("a", "", ["6305550100"]), rec("b", "John Smith", ["6305550100"])]), [["a", "b"]], "a card with no name is the person on that number")
    }

    func testACardThatFitsTwoPeopleIsLeftAlone() {
        let family = [rec("a", "John Smith", ["6305550100"]), rec("b", "Jane Smith", ["6305550100"])]
        XCTAssertEqual(ids(family + [rec("c", "", ["6305550100"])]), [])
        XCTAssertEqual(ids(family + [rec("c", "Smith", ["6305550100"])]), [])
        XCTAssertEqual(ids(family + [rec("c", "John", ["6305550100"])]), [["a", "c"]])
    }

    func testTheSameNameIsStillFound() {
        XCTAssertEqual(ids([rec("a", "Ana Ruiz", ["6305550100"]), rec("b", "ana ruiz", ["3125550111"])]), [["a", "b"]])
    }

    func testMergeAllOnlyTakesTheCertainOnes() {
        XCTAssertTrue(ContactsEngine.sure([rec("a", "Ana Ruiz", ["6305550100"]), rec("b", "Ana Ruiz", ["3125550111"])]))
        XCTAssertFalse(ContactsEngine.sure([rec("a", "John", ["6305550100"]), rec("b", "John", ["3125550111"])]), "two Johns with different numbers")
        XCTAssertTrue(ContactsEngine.sure([rec("a", "John", ["6305550100"]), rec("b", "John", ["+16305550100"])]))
        XCTAssertTrue(ContactsEngine.sure([rec("a", "John", ["6305550100"]), rec("b", "John")]), "an empty card adds nothing")
    }
}

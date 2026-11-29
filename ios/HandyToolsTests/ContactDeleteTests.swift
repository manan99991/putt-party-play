import XCTest
import Contacts
@testable import HandyTools

/// 29 Nov (Manan: "I deleted a contact twice and it showed up again by itself"): a deleted contact must really be
/// gone — looked up again afterwards, by its email too — and a copy must be in Recently deleted.
final class ContactDeleteTests: XCTestCase {
    func testADeletedContactIsReallyGoneAndKept() throws {
        guard CNContactStore.authorizationStatus(for: .contacts) == .authorized else { throw XCTSkip("no Contacts access on this simulator") }
        let store = CNContactStore()
        let email = "tenzy.delete.\(UUID().uuidString.prefix(6))@example.com"
        let c = CNMutableContact(); c.givenName = "Delete"; c.familyName = "Check"
        c.emailAddresses = [CNLabeledValue(label: CNLabelHome, value: email as NSString)]
        let add = CNSaveRequest(); add.add(c, toContainerWithIdentifier: nil); try store.execute(add)
        let before = ContactsBin.bins().count
        let out = try ContactDelete.delete([c.identifier], store: store)
        XCTAssertEqual(out.deleted, 1); XCTAssertEqual(out.stillThere, [])
        let left = try store.unifiedContacts(matching: CNContact.predicateForContacts(matchingEmailAddress: email), keysToFetch: [CNContactIdentifierKey as CNKeyDescriptor])
        XCTAssertTrue(left.isEmpty, "the contact is still on the phone after Deleted")
        XCTAssertEqual(ContactsBin.bins().count, before + 1, "no copy kept in Recently deleted")
        XCTAssertEqual(ContactDelete.note(out), "Deleted 1 contact.")
    }
}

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

    /// 7 Dec: a deleted contact that its account puts back is noticed (by its email), and the words name the account.
    func testAContactPutBackByItsAccountIsNoticed() throws {
        guard CNContactStore.authorizationStatus(for: .contacts) == .authorized else { throw XCTSkip("no Contacts access on this simulator") }
        let store = CNContactStore()
        let email = "tenzy.back.\(UUID().uuidString.prefix(6))@example.com"
        func make() throws -> CNMutableContact {
            let c = CNMutableContact(); c.givenName = "Back"; c.familyName = "Again"
            c.emailAddresses = [CNLabeledValue(label: CNLabelHome, value: email as NSString)]
            let add = CNSaveRequest(); add.add(c, toContainerWithIdentifier: nil); try store.execute(add); return c
        }
        let first = try make()
        let out = try ContactDelete.delete([first.identifier], store: store)
        XCTAssertEqual(out.gone.count, 1)
        XCTAssertEqual(out.gone.first?.emails, [email])
        XCTAssertTrue(ContactDelete.cameBack(out.gone, store: store).isEmpty, "gone right after the delete")
        let again = try make()      // what a syncing account does a minute later
        let back = ContactDelete.cameBack(out.gone, store: store)
        XCTAssertEqual(back.map(\.name), ["Back Again"])
        let words = ContactDelete.cameBackNote([ContactDelete.Gone(name: "Back Again", emails: [email], phones: [], accounts: ["Gmail"])])
        XCTAssertTrue(words.contains("Back Again") && words.contains("Gmail") && words.contains("contacts.google.com"), words)
        _ = try? ContactDelete.delete([again.identifier], store: store)
    }
}

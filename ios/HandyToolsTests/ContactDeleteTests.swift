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

    /// 7 Dec: a deleted contact that its account puts back is deleted again by Tenzy itself, and only an account that
    /// keeps doing it three times gets a note, naming the account.
    func testAContactPutBackByItsAccountIsDeletedAgain() throws {
        guard CNContactStore.authorizationStatus(for: .contacts) == .authorized else { throw XCTSkip("no Contacts access on this simulator") }
        let store = CNContactStore()
        let email = "tenzy.back.\(UUID().uuidString.prefix(6))@example.com"
        func make() throws {
            let c = CNMutableContact(); c.givenName = "Back"; c.familyName = "Again"
            c.emailAddresses = [CNLabeledValue(label: CNLabelHome, value: email as NSString)]
            let add = CNSaveRequest(); add.add(c, toContainerWithIdentifier: nil); try store.execute(add)
        }
        func onPhone() -> Int { (try? store.unifiedContacts(matching: CNContact.predicateForContacts(matchingEmailAddress: email), keysToFetch: [CNContactIdentifierKey as CNKeyDescriptor]))?.count ?? 0 }
        let saved = ContactDelete.pending; defer { ContactDelete.pending = saved }
        ContactDelete.pending = []
        try make()
        let id = try XCTUnwrap(try store.unifiedContacts(matching: CNContact.predicateForContacts(matchingEmailAddress: email), keysToFetch: [CNContactIdentifierKey as CNKeyDescriptor]).first?.identifier)
        let out = try ContactDelete.delete([id], store: store)
        XCTAssertEqual(out.gone.first?.emails, [email])
        ContactDelete.pending = out.gone
        XCTAssertEqual(onPhone(), 0)
        for round in 1...3 {
            try make()                                   // what a syncing account does a minute later
            XCTAssertEqual(onPhone(), 1)
            let stubborn = ContactDelete.sweep(store: store)
            XCTAssertEqual(onPhone(), 0, "round \(round): put back, but not deleted again")
            XCTAssertEqual(stubborn.isEmpty, round < 3, "only the third time is the person told")
        }
        XCTAssertTrue(ContactDelete.sweep(store: store).isEmpty, "nothing back: nothing to do")
        let words = ContactDelete.cameBackNote([ContactDelete.Gone(name: "Back Again", emails: [email], phones: [], accounts: ["Gmail"])])
        XCTAssertTrue(words.contains("Back Again") && words.contains("Gmail") && words.contains("contacts.google.com"), words)
    }
}

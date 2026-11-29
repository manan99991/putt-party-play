import Contacts
import Foundation

/// The one way Tenzy deletes contacts (29 Nov, Manan: "I deleted a contact twice and it came back by itself").
///
/// iPhone shows one card per person, but that card can be several cards linked together — one in iCloud, one in Gmail,
/// one in Outlook. Deleting the card you see removes only one of them; the next linked card then shows up in its place,
/// and it looks as if the contact came back. So every linked card is found and deleted, a copy is kept in Recently
/// deleted first, and afterwards the contact is looked up again: "Deleted" is only said when it is really gone.
enum ContactDelete {
    struct Outcome: Equatable {
        var deleted: Int          // people really gone
        var stillThere: [String]  // names still on the phone afterwards (an account that didn't allow it)
    }

    private static let keys: [CNKeyDescriptor] = [CNContactIdentifierKey, CNContactGivenNameKey, CNContactFamilyNameKey,
                                                  CNContactEmailAddressesKey, CNContactPhoneNumbersKey, CNContactOrganizationNameKey]
        .map { $0 as CNKeyDescriptor } + [CNContactFormatter.descriptorForRequiredKeys(for: .fullName)]

    /// Every underlying card linked into the person `unifiedID` shows as — the card itself plus any linked ones,
    /// found by the person's emails, numbers and name and kept only if they unify back to this same person.
    static func linkedCards(_ unifiedID: String, store: CNContactStore) -> [CNContact] {
        guard let person = try? store.unifiedContact(withIdentifier: unifiedID, keysToFetch: keys) else { return [] }
        var predicates: [NSPredicate] = [CNContact.predicateForContacts(withIdentifiers: [unifiedID])]
        predicates += person.emailAddresses.map { CNContact.predicateForContacts(matchingEmailAddress: $0.value as String) }
        predicates += person.phoneNumbers.map { CNContact.predicateForContacts(matching: $0.value) }
        if let name = CNContactFormatter.string(from: person, style: .fullName), !name.isEmpty {
            predicates.append(CNContact.predicateForContacts(matchingName: name))
        }
        var found: [String: CNContact] = [:]
        for p in predicates {
            let req = CNContactFetchRequest(keysToFetch: keys)
            req.predicate = p
            req.unifyResults = false
            try? store.enumerateContacts(with: req) { c, _ in
                guard found[c.identifier] == nil else { return }
                // Linked to this person? Its unified card is this person.
                if c.identifier == unifiedID || (try? store.unifiedContact(withIdentifier: c.identifier, keysToFetch: [CNContactIdentifierKey as CNKeyDescriptor]))?.identifier == unifiedID {
                    found[c.identifier] = c
                }
            }
        }
        return Array(found.values)
    }

    /// Keeps a copy (Recently deleted, 30 days), deletes every linked card of each person, then checks they're gone.
    static func delete(_ ids: [String], store: CNContactStore = CNContactStore()) throws -> Outcome {
        try ContactsBin.keep(ids: ids, store: store)   // never for good: a card is kept for 30 days first
        var stillThere: [String] = []
        var gone = 0
        for id in ids {
            let name = (try? store.unifiedContact(withIdentifier: id, keysToFetch: keys)).flatMap { CNContactFormatter.string(from: $0, style: .fullName) } ?? ""
            let cards = linkedCards(id, store: store)
            let req = CNSaveRequest()
            for c in cards { if let m = c.mutableCopy() as? CNMutableContact { req.delete(m) } }
            if !cards.isEmpty { try? store.execute(req) }
            // Look again: anything left (one card per account, deleted one at a time if the batch was refused).
            var left = linkedCards(id, store: store)
            if !left.isEmpty {
                for c in left {
                    let one = CNSaveRequest()
                    if let m = c.mutableCopy() as? CNMutableContact { one.delete(m); try? store.execute(one) }
                }
                left = linkedCards(id, store: store)
            }
            let after = (try? store.unifiedContact(withIdentifier: id, keysToFetch: [CNContactIdentifierKey as CNKeyDescriptor])) != nil
            if after || !left.isEmpty { stillThere.append(name.isEmpty ? "1 contact" : name) } else { gone += 1 }
            print("DIAG| contact delete \(id.prefix(8)): \(cards.count) linked card(s) in \(Set(cards.compactMap { containerName($0, store) })) → still there: \(after || !left.isEmpty)")
        }
        return Outcome(deleted: gone, stillThere: stillThere)
    }

    private static func containerName(_ c: CNContact, _ store: CNContactStore) -> String? {
        (try? store.containers(matching: CNContainer.predicateForContainerOfContact(withIdentifier: c.identifier)))?.first?.name
    }

    /// The words after a delete.
    static func note(_ o: Outcome) -> String {
        if o.stillThere.isEmpty { return o.deleted == 1 ? "Deleted 1 contact." : "Deleted \(o.deleted) contacts." }
        let who = o.stillThere.prefix(3).joined(separator: ", ")
        return (o.deleted > 0 ? "Deleted \(o.deleted). " : "") + "Couldn't delete \(who) — the account it's saved in (like a work or school directory) doesn't allow it. Delete it in that account instead."
    }
}

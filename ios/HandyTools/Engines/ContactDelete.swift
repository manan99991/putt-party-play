import Contacts
import Foundation

extension Notification.Name {
    /// A deleted contact was put back by its account (see ContactDelete.watch): the app-wide banner says so.
    static let contactCameBack = Notification.Name("handytools.contactCameBack")
}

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
        var gone: [Gone] = []     // who was deleted, to notice if their account puts them back
    }

    /// 7 Dec (Manan, recording): a contact was deleted, checked gone ("Deleted 1 contact", the list empty) — and a
    /// minute later it was back. Nothing in Tenzy adds it again: the account it lives in (a Gmail or Outlook account
    /// that syncs) re-sent it. Tenzy can't stop an account from doing that, but it must never look as if the delete
    /// silently failed. So who was deleted is remembered, looked for again over the next two minutes, and if the
    /// account brought them back the person is told which account, and that it has to be deleted there.
    ///
    /// 7 Dec, second pass (Manan: "Why would a user do that … you need to handle this"): telling the person to go and
    /// delete it in Gmail isn't handling it. Now Tenzy deletes it again itself, quietly, each time the account puts it
    /// back — for a week, and also when the app is opened again (the list is kept on the phone). Only an account that
    /// puts the same person back three times over gets a note, because then the account is refusing the delete.
    struct Gone: Equatable, Codable {
        var name: String
        var emails: [String]
        var phones: [String]
        var accounts: [String]
        var at: Date = Date()
        var redeleted = 0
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
                } else if sameOne(c, person) {
                    // 7 Dec: the same person saved again in another account but not linked — it would show up in
                    // their place a moment later. Same name and a shared email or number counts as the same person.
                    found[c.identifier] = c
                }
            }
        }
        return Array(found.values)
    }

    static func sameOne(_ c: CNContact, _ person: CNContact) -> Bool {
        let n1 = CNContactFormatter.string(from: c, style: .fullName)?.lowercased() ?? ""
        let n2 = CNContactFormatter.string(from: person, style: .fullName)?.lowercased() ?? ""
        guard !n1.isEmpty, n1 == n2 else { return false }
        let e1 = Set(c.emailAddresses.map { ($0.value as String).lowercased() }), e2 = Set(person.emailAddresses.map { ($0.value as String).lowercased() })
        let digits = { (s: String) in String(s.filter(\.isNumber).suffix(9)) }
        let p1 = Set(c.phoneNumbers.map { digits($0.value.stringValue) }.filter { $0.count >= 6 })
        let p2 = Set(person.phoneNumbers.map { digits($0.value.stringValue) }.filter { $0.count >= 6 })
        return !e1.isDisjoint(with: e2) || !p1.isDisjoint(with: p2)
    }

    /// Keeps a copy (Recently deleted, 30 days), deletes every linked card of each person, then checks they're gone.
    static func delete(_ ids: [String], store: CNContactStore = CNContactStore(), keepCopy: Bool = true) throws -> Outcome {
        if keepCopy { try ContactsBin.keep(ids: ids, store: store) }   // never for good: a card is kept for 30 days first
        var stillThere: [String] = []
        var gone = 0
        var goneList: [Gone] = []
        for id in ids {
            let person = try? store.unifiedContact(withIdentifier: id, keysToFetch: keys)
            let name = person.flatMap { CNContactFormatter.string(from: $0, style: .fullName) } ?? ""
            let cards = linkedCards(id, store: store)
            let sig = Gone(name: name.isEmpty ? (person?.organizationName ?? "") : name,
                           emails: person?.emailAddresses.map { $0.value as String } ?? [],
                           phones: person?.phoneNumbers.map { $0.value.stringValue } ?? [],
                           accounts: Array(Set(cards.compactMap { containerName($0, store) })).sorted())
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
            if after || !left.isEmpty { stillThere.append(name.isEmpty ? "1 contact" : name) } else { gone += 1; goneList.append(sig) }
            print("DIAG| contact delete \(id.prefix(8)): \(cards.count) linked card(s) in \(Set(cards.compactMap { containerName($0, store) })) → still there: \(after || !left.isEmpty)")
        }
        var o = Outcome(deleted: gone, stillThere: stillThere); o.gone = goneList
        return o
    }

    /// The people on the phone now that match one who was deleted (by email or number; by name only when they had
    /// neither, and then the name must match exactly).
    static func matches(_ g: Gone, store: CNContactStore = CNContactStore()) -> [String] {
        var predicates = g.emails.map { CNContact.predicateForContacts(matchingEmailAddress: $0) }
        predicates += g.phones.map { CNContact.predicateForContacts(matching: CNPhoneNumber(stringValue: $0)) }
        let byName = predicates.isEmpty
        if byName, !g.name.isEmpty { predicates.append(CNContact.predicateForContacts(matchingName: g.name)) }
        let keys = [CNContactIdentifierKey as CNKeyDescriptor, CNContactFormatter.descriptorForRequiredKeys(for: .fullName)]
        var ids: [String] = []
        for p in predicates {
            for c in (try? store.unifiedContacts(matching: p, keysToFetch: keys)) ?? [] where !ids.contains(c.identifier) {
                if byName, (CNContactFormatter.string(from: c, style: .fullName) ?? "") != g.name { continue }
                ids.append(c.identifier)
            }
        }
        return ids
    }

    /// Who of these is on the phone again.
    static func cameBack(_ gone: [Gone], store: CNContactStore = CNContactStore()) -> [Gone] {
        gone.filter { !matches($0, store: store).isEmpty }
    }

    // MARK: Put back by an account → deleted again

    private static let pendingKey = "contacts.deleted.watch"
    static var pending: [Gone] {
        get { (UserDefaults.standard.data(forKey: pendingKey)).flatMap { try? JSONDecoder().decode([Gone].self, from: $0) } ?? [] }
        set { UserDefaults.standard.set(try? JSONEncoder().encode(newValue), forKey: pendingKey) }
    }

    /// Deletes again anyone an account put back. Returns the ones still coming back after three times.
    static func sweep(store: CNContactStore = CNContactStore(), now: Date = Date()) -> [Gone] {
        guard CNContactStore.authorizationStatus(for: .contacts) == .authorized else { return [] }
        var list = pending.filter { now.timeIntervalSince($0.at) < 7 * 86_400 }
        var stubborn: [Gone] = []
        for i in list.indices {
            let ids = matches(list[i], store: store)
            guard !ids.isEmpty else { continue }
            list[i].redeleted += 1
            print("DIAG| contact came back: \(list[i].name) in \(list[i].accounts) — deleting again (\(list[i].redeleted))")
            _ = try? delete(ids, store: store, keepCopy: false)
            if list[i].redeleted == 3 { stubborn.append(list[i]) }
        }
        pending = list
        return stubborn
    }

    /// After a delete: remember who went, and look again over the next quarter of an hour (and whenever the app or the
    /// Contacts screen opens, see `sweep`). Anyone put back is deleted again without a word; only an account that puts
    /// the same person back three times gets a note, because then that account is refusing the delete.
    static func watch(_ gone: [Gone]) {
        guard !gone.isEmpty else { return }
        pending = pending.filter { p in !gone.contains { $0.name == p.name && $0.emails == p.emails && $0.phones == p.phones } } + gone
        Task.detached(priority: .utility) {
            for wait in [15.0, 30.0, 75.0, 180.0, 600.0] {
                try? await Task.sleep(nanoseconds: UInt64(wait * 1_000_000_000))
                let stubborn = sweep()
                guard !stubborn.isEmpty else { continue }
                let text = cameBackNote(stubborn)
                await MainActor.run { NotificationCenter.default.post(name: .contactCameBack, object: text) }
            }
        }
    }

    /// The words when an account put a deleted contact back.
    static func cameBackNote(_ back: [Gone]) -> String {
        let who = back.prefix(2).map { $0.name.isEmpty ? L("A contact") : $0.name }.joined(separator: ", ")
        let accounts = Array(Set(back.flatMap(\.accounts))).sorted()
        let gmail = accounts.contains { $0.localizedCaseInsensitiveContains("gmail") || $0.localizedCaseInsensitiveContains("google") }
        let place = accounts.isEmpty ? L("the account it's saved in") : accounts.joined(separator: ", ")
        return "\(who) " + L("keeps being put back by") + " \(place) — " + L("that account won't let it be deleted from this phone.")
            + (gmail ? " " + L("For Gmail: contacts.google.com") : "")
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

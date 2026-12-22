import Contacts
import Foundation

/// One contact, flattened for duplicate detection and merge.
struct ContactRec: Identifiable {
    let id: String              // CNContact.identifier
    var name: String
    var numbers: [String]
    var emails: [String]

    var hasName: Bool { !name.trimmingCharacters(in: .whitespaces).isEmpty }
    var hasNumber: Bool { !numbers.isEmpty }
    func normName() -> String { name.lowercased().filter { $0.isLetter || $0.isNumber } }
    func normNumbers() -> [String] { numbers.map { String($0.filter(\.isNumber).suffix(10)) }.filter { $0.count >= 7 } }
    var whyIncomplete: String { !hasName && !hasNumber ? "No name or number" : !hasName ? "No name" : "No phone number" }
    var subtitle: String { [numbers.first, emails.first].compactMap { $0 }.joined(separator: " · ") }
}

struct ContactSource: Identifiable { let id = UUID(); let name: String; let count: Int }

struct ContactsReport {
    let total: Int
    let duplicateGroups: [[ContactRec]]
    let incomplete: [ContactRec]
    // Health buckets, each a tidy-up list with simple fixes.
    let noPhone: [ContactRec]       // has a name, but no number
    let emailOnly: [ContactRec]     // no number, only an email
    let noName: [ContactRec]        // a number/email with no name
    let empty: [ContactRec]         // neither name nor number — usually safe to delete
    let sources: [ContactSource]    // where they came from (iCloud / Exchange / On My iPhone…)
    var duplicateCount: Int { duplicateGroups.reduce(0) { $0 + $1.count - 1 } }

    /// Categorise a flat list — pure, so it's unit-testable without the contact store.
    static func categorize(total: Int, recs: [ContactRec], groups: [[ContactRec]], sources: [ContactSource]) -> ContactsReport {
        ContactsReport(total: total,
                       duplicateGroups: groups,
                       incomplete: recs.filter { !$0.hasName || !$0.hasNumber },
                       noPhone: recs.filter { $0.hasName && !$0.hasNumber },
                       emailOnly: recs.filter { !$0.hasNumber && !$0.emails.isEmpty },
                       noName: recs.filter { !$0.hasName && ($0.hasNumber || !$0.emails.isEmpty) },
                       empty: recs.filter { !$0.hasName && !$0.hasNumber && $0.emails.isEmpty },
                       sources: sources)
    }
}

/// Contacts cleanup on iOS: find duplicates + incomplete entries, merge without losing data, and
/// export a .vcf backup. All on-device via the Contacts framework. A merge is permanent (iOS has no
/// contact trash), so the UI backs up first and confirms every merge.
enum ContactsEngine {
    private static var fetchKeys: [CNKeyDescriptor] {
        [CNContactFormatter.descriptorForRequiredKeys(for: .fullName),
         CNContactGivenNameKey as CNKeyDescriptor,
         CNContactFamilyNameKey as CNKeyDescriptor,
         CNContactOrganizationNameKey as CNKeyDescriptor,
         CNContactPhoneNumbersKey as CNKeyDescriptor,
         CNContactEmailAddressesKey as CNKeyDescriptor]
    }

    /// Everything else a merge carries over.
    private static var mergeKeys: [CNKeyDescriptor] {
        let keys: [String] = [CNContactMiddleNameKey, CNContactNamePrefixKey, CNContactNameSuffixKey, CNContactNicknameKey,
                              CNContactJobTitleKey, CNContactDepartmentNameKey, CNContactBirthdayKey, CNContactImageDataKey,
                              CNContactPostalAddressesKey, CNContactUrlAddressesKey, CNContactDatesKey, CNContactRelationsKey,
                              CNContactSocialProfilesKey, CNContactInstantMessageAddressesKey]
        return keys.map { $0 as CNKeyDescriptor }
    }

    static func authorized() -> Bool { CNContactStore.authorizationStatus(for: .contacts) == .authorized }

    static func requestAccess() async -> Bool {
        (try? await CNContactStore().requestAccess(for: .contacts)) ?? false
    }

    static func scan() -> ContactsReport {
        let store = CNContactStore()
        var recs: [ContactRec] = []
        let req = CNContactFetchRequest(keysToFetch: fetchKeys)
        try? store.enumerateContacts(with: req) { c, _ in
            let name = CNContactFormatter.string(from: c, style: .fullName) ?? c.organizationName
            recs.append(ContactRec(id: c.identifier,
                                   name: name ?? "",
                                   numbers: c.phoneNumbers.map { $0.value.stringValue },
                                   emails: c.emailAddresses.map { $0.value as String }))
        }

        return ContactsReport.categorize(total: recs.count, recs: recs, groups: groups(recs), sources: sources(store: store))
    }

    /// Who is the same person twice: cards with the same name, then cards that share a phone number AND whose names agree.
    /// A shared number alone is not enough: a couple, a family or an office share one landline, and joining them would
    /// turn two people into one (21 Dec). Pure, so it's unit-tested.
    static func groups(_ recs: [ContactRec]) -> [[ContactRec]] {
        var out: [[ContactRec]] = []
        var seen = Set<String>()
        var nameOrder: [String] = [], byName: [String: [ContactRec]] = [:]
        for r in recs {
            let n = r.normName()
            if n.isEmpty { continue }
            if byName[n] == nil { nameOrder.append(n) }
            byName[n, default: []].append(r)
        }
        for n in nameOrder {
            guard let g = byName[n], g.count > 1 else { continue }
            out.append(g); g.forEach { seen.insert($0.id) }
        }
        var numOrder: [String] = [], byNum: [String: [ContactRec]] = [:]
        for r in recs where !seen.contains(r.id) {
            for n in Set(r.normNumbers()).sorted() {
                if byNum[n] == nil { numOrder.append(n) }
                byNum[n, default: []].append(r)
            }
        }
        for n in numOrder {
            // Fullest names first, so "John" is weighed against every John and Jane already here.
            let bucket = (byNum[n] ?? []).filter { !seen.contains($0.id) }.sorted { nameWords($0.name).count > nameWords($1.name).count }
            var people: [[ContactRec]] = []
            for r in bucket {
                let fits = people.indices.filter { k in people[k].allSatisfy { namesAgree($0.name, r.name) } }
                // Fits two people on this number ("Smith", or no name at all): nobody can say which, so leave it alone.
                if fits.count == 1 { people[fits[0]].append(r) } else if fits.isEmpty { people.append([r]) }
            }
            for g in people where g.count > 1 { out.append(g); g.forEach { seen.insert($0.id) } }
        }
        return out
    }

    /// The words of a name, plain: "José García-López" → jose, garcia, lopez.
    static func nameWords(_ name: String) -> [String] {
        name.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: nil)
            .components(separatedBy: CharacterSet.alphanumerics.inverted).filter { !$0.isEmpty }
    }

    /// Could these two names be one person? The shorter has to be found whole in the longer, where an initial stands for a
    /// name ("J Smith", "John", "John Smith" agree; "Jane Smith" and "John Smith" don't). No name agrees with any.
    static func namesAgree(_ a: String, _ b: String) -> Bool {
        let x = nameWords(a), y = nameWords(b)
        let short = x.count <= y.count ? x : y
        var left = x.count <= y.count ? y : x
        for w in short {
            guard let k = left.firstIndex(where: { $0 == w || (w.count == 1 && $0.hasPrefix(w)) || ($0.count == 1 && w.hasPrefix($0)) }) else { return false }
            left.remove(at: k)
        }
        return true
    }

    /// Safe to join without looking: every card carries the same full name, or the same short name with a shared number or
    /// email, or the names differ a little and an email is shared. A shared number never settles names that differ: "J Smith"
    /// and "Jane Smith" on one landline may be two people. Those are shown, for the person to join one by one.
    static func sure(_ group: [ContactRec]) -> Bool {
        guard let first = group.first else { return false }
        let name = nameWords(first.name).sorted(), oneName = group.allSatisfy { nameWords($0.name).sorted() == name }
        if oneName, name.count >= 2 { return true }
        let full = group.filter { !$0.numbers.isEmpty || !$0.emails.isEmpty }
        func marks(_ r: ContactRec) -> Set<String> { Set(r.emails.map { $0.lowercased() }).union(oneName ? r.normNumbers() : []) }
        guard let base = full.first else { return oneName }
        let shared = marks(base)
        return full.dropFirst().allSatisfy { !marks($0).isDisjoint(with: shared) }
    }

    /// Where contacts live (iCloud / an account / On My iPhone), as counts for the tidy-up summary.
    private static func sources(store: CNContactStore) -> [ContactSource] {
        guard let containers = try? store.containers(matching: nil) else { return [] }
        var out: [ContactSource] = []
        for c in containers {
            let pred = CNContact.predicateForContactsInContainer(withIdentifier: c.identifier)
            let n = (try? store.unifiedContacts(matching: pred, keysToFetch: [CNContactIdentifierKey as CNKeyDescriptor]).count) ?? 0
            if n > 0 { out.append(ContactSource(name: sourceName(c), count: n)) }
        }
        return out.sorted { $0.count > $1.count }
    }
    private static func sourceName(_ c: CNContainer) -> String {
        if !c.name.isEmpty { return c.name }
        switch c.type {
        case .local:    return "On My iPhone"
        case .exchange: return "Exchange"
        case .cardDAV:  return "iCloud / account"
        default:        return "Other"
        }
    }

    /// Permanently delete contacts by id (used for the "empty" tidy-up bucket). Caller confirms + backs up.
    static func delete(ids: [String]) throws { _ = try ContactDelete.delete(ids) }   // every linked card, checked afterwards

    /// Export a specific set of contacts to a .vcf (a single tidy-up bucket, or a saved-search backup).
    static func exportVCard(ids: [String], label: String) throws -> URL {
        let store = CNContactStore()
        let keys = [CNContactVCardSerialization.descriptorForRequiredKeys()]
        let contacts = ids.compactMap { try? store.unifiedContact(withIdentifier: $0, keysToFetch: keys) }
        let data = try CNContactVCardSerialization.data(with: contacts)
        let safe = label.replacingOccurrences(of: " ", with: "-")
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Contacts-\(safe)-\(Int(Date().timeIntervalSince1970)).vcf")
        try data.write(to: url); return url
    }

    /// Merge a duplicate group: build one contact with the union of names/numbers/emails, then remove
    /// the originals. The originals are kept in ContactsBin for 30 days first.
    static func merge(_ group: [ContactRec]) throws {
        try ContactsBin.keep(ids: group.map(\.id))   // the originals are kept for 30 days before they go
        guard group.count > 1 else { return }
        let store = CNContactStore()
        let members = group.compactMap { try? store.unifiedContact(withIdentifier: $0.id, keysToFetch: fetchKeys + mergeKeys) }
        guard members.count > 1 else { return }

        let merged = CNMutableContact()
        let named = members.first { !$0.givenName.isEmpty || !$0.familyName.isEmpty } ?? members[0]
        merged.givenName = named.givenName
        merged.familyName = named.familyName
        merged.organizationName = members.first { !$0.organizationName.isEmpty }?.organizationName ?? ""

        var nums = Set<String>(); var mails = Set<String>()
        for m in members {
            for p in m.phoneNumbers where nums.insert(p.value.stringValue).inserted { merged.phoneNumbers.append(p) }
            for e in m.emailAddresses where mails.insert(e.value as String).inserted { merged.emailAddresses.append(e) }
        }

        // The rest of the card, from the first duplicate that has it: a merge used to keep only the name, numbers and emails.
        merged.middleName = named.middleName; merged.namePrefix = named.namePrefix; merged.nameSuffix = named.nameSuffix
        merged.nickname = members.first { !$0.nickname.isEmpty }?.nickname ?? ""
        merged.jobTitle = members.first { !$0.jobTitle.isEmpty }?.jobTitle ?? ""
        merged.departmentName = members.first { !$0.departmentName.isEmpty }?.departmentName ?? ""
        merged.birthday = members.compactMap(\.birthday).first
        merged.imageData = members.compactMap(\.imageData).first
        for m in members {
            for p in m.postalAddresses where !merged.postalAddresses.contains(where: { $0.value == p.value }) { merged.postalAddresses.append(p) }
            for u in m.urlAddresses where !merged.urlAddresses.contains(where: { $0.value == u.value }) { merged.urlAddresses.append(u) }
            for d in m.dates where !merged.dates.contains(where: { $0.value == d.value }) { merged.dates.append(d) }
            for r in m.contactRelations where !merged.contactRelations.contains(where: { $0.value == r.value }) { merged.contactRelations.append(r) }
            for q in m.socialProfiles where !merged.socialProfiles.contains(where: { $0.value == q.value }) { merged.socialProfiles.append(q) }
            for q in m.instantMessageAddresses where !merged.instantMessageAddresses.contains(where: { $0.value == q.value }) { merged.instantMessageAddresses.append(q) }
        }

        // Every linked card of each duplicate (iCloud + Gmail + …), found before the merged one exists — deleting only
        // the card you see left a linked one to show up again (29 Nov).
        var cards: [String: CNContact] = [:]
        for m in members { for c in ContactDelete.linkedCards(m.identifier, store: store) { cards[c.identifier] = c } }
        let save = CNSaveRequest()
        save.add(merged, toContainerWithIdentifier: nil)
        for c in (cards.isEmpty ? members : Array(cards.values)) { if let del = c.mutableCopy() as? CNMutableContact { save.delete(del) } }
        try store.execute(save)
    }

    /// Export every contact to a .vcf backup file and return its URL (to share or save).
    static func exportVCard() throws -> URL {
        let store = CNContactStore()
        var all: [CNContact] = []
        let req = CNContactFetchRequest(keysToFetch: [CNContactVCardSerialization.descriptorForRequiredKeys()])
        try store.enumerateContacts(with: req) { c, _ in all.append(c) }
        let data = try CNContactVCardSerialization.data(with: all)
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Contacts-backup-\(Int(Date().timeIntervalSince1970)).vcf")
        try data.write(to: url)
        return url
    }
}

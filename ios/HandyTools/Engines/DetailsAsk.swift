import Foundation
import Contacts

/// Ask for details (12 Dec, Manan: "ask every friend's birthday… they fill in what they're comfortable with… Tenzy
/// captures it, saves it and reminds me"). No server, free forever:
/// 1. Tenzy makes a link to tenzy's web page (manan99991.github.io/tenzy/d.html) with the request after "#".
/// 2. The friend fills in only what they want and sends a reply link back (WhatsApp, text, email). Their details ride
///    after "#", which browsers never send to any website, so nothing is uploaded or stored online.
/// 3. Tapping the reply opens Tenzy (tenzy://details?d=…), which shows exactly what came and saves what you choose:
///    the contact (new or matched), and the birthday reminder.
enum DetailsAsk {
    static let page = "https://manan99991.github.io/tenzy/d.html"

    enum Field: String, CaseIterable, Codable { case birthday, phone, email, address, work
        var label: String {
            switch self { case .birthday: "Birthday"; case .phone: "Phone"; case .email: "Email"; case .address: "Address"; case .work: "Work" }
        }
    }

    struct Ask: Codable, Equatable { var v = 1; var id: String; var from: String; var to: String?; var k: String; var f: [String] }

    struct Reply: Codable, Equatable {
        var v: Int?; var id: String?; var k: String?
        var name: String?; var birthday: String?; var phone: String?; var email: String?; var address: String?
        var company: String?; var title: String?; var note: String?
        var isWork: Bool { k == "work" }
        /// "1990-03-14" or "-03-14" (no year) → components.
        var birthdayComponents: DateComponents? {
            guard let b = birthday, let r = b.range(of: #"^(\d{4})?-(\d{2})-(\d{2})$"#, options: .regularExpression), r == b.startIndex..<b.endIndex else { return nil }
            let parts = b.split(separator: "-", omittingEmptySubsequences: false)
            var c = DateComponents()
            if let y = Int(parts[0]), y > 1800 { c.year = y }
            c.month = Int(parts[1]); c.day = Int(parts[2])
            guard let m = c.month, let d = c.day, (1...12).contains(m), (1...31).contains(d) else { return nil }
            return c
        }
        var isEmpty: Bool { [name, birthday, phone, email, address, company, title].allSatisfy { ($0 ?? "").trimmingCharacters(in: .whitespaces).isEmpty } }
    }

    // MARK: links

    static func b64url(_ d: Data) -> String {
        d.base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
    }
    static func unb64url(_ s: String) -> Data? {
        var b = s.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while b.count % 4 != 0 { b += "=" }
        return Data(base64Encoded: b)
    }

    /// The link to send, and the message around it.
    static func askLink(_ a: Ask) -> URL? {
        guard let d = try? JSONEncoder().encode(a) else { return nil }
        return URL(string: page + "#a=" + b64url(d))
    }

    static func message(_ a: Ask, link: URL) -> String {
        let hi = (a.to?.isEmpty == false) ? "Hi \(a.to!)! " : "Hi! "
        let what = a.f.compactMap { Field(rawValue: $0)?.label.lowercased() }
        let list = what.count > 1 ? what.dropLast().joined(separator: ", ") + " and " + what.last! : (what.first ?? "details")
        return hi + "Could you share your \(list) so I have them right? Fill in only what you're happy to — it takes a minute and nothing is stored online: \(link.absoluteString)"
    }

    /// A reply from any form it can arrive in: tenzy://details?d=…, the web page's …#r=…, or a message containing it.
    static func reply(from text: String) -> Reply? {
        var packed: String?
        if let r = text.range(of: #"tenzy://details\?d=([A-Za-z0-9_-]+)"#, options: .regularExpression) {
            packed = String(text[r]).components(separatedBy: "d=").last
        } else if let r = text.range(of: #"#r=([A-Za-z0-9_-]+)"#, options: .regularExpression) {
            packed = String(text[r].dropFirst(3))
        }
        guard let p = packed, let d = unb64url(p), d.count < 8_000, var r = try? JSONDecoder().decode(Reply.self, from: d), !r.isEmpty else { return nil }
        func clip(_ s: String?, _ n: Int) -> String? {
            guard let t = s?.replacingOccurrences(of: #"[\u0000-\u001F]"#, with: " ", options: .regularExpression).trimmingCharacters(in: .whitespacesAndNewlines), !t.isEmpty else { return nil }
            return String(t.prefix(n))
        }
        r.name = clip(r.name, 80); r.phone = clip(r.phone, 40); r.email = clip(r.email, 120); r.address = clip(r.address, 300)
        r.company = clip(r.company, 80); r.title = clip(r.title, 80); r.note = clip(r.note, 140); r.id = clip(r.id, 24)
        if r.birthdayComponents == nil { r.birthday = nil }
        return r
    }

    // MARK: who you've asked (so a reply can be matched, and you can see who hasn't answered)

    struct Sent: Codable, Identifiable, Equatable { var id: String; var to: String; var at: Date; var answered = false }
    private static let sentKey = "details.sent"
    static func sent() -> [Sent] {
        (UserDefaults.standard.data(forKey: sentKey).flatMap { try? SafeList.decode([Sent].self, from: $0) }) ?? []
    }
    static func noteSent(_ s: Sent) { save(([s] + sent()).prefix(50).map { $0 }) }
    static func markAnswered(_ id: String?) {
        guard let id else { return }
        save(sent().map { var x = $0; if x.id == id { x.answered = true }; return x })
    }
    private static func save(_ list: [Sent]) { if let d = try? JSONEncoder().encode(list) { UserDefaults.standard.set(d, forKey: sentKey) } }

    // MARK: saving

    static func digits(_ s: String) -> String { String(s.filter(\.isNumber).suffix(10)) }

    /// An existing contact that's clearly this person: same phone (last 10 digits) or same email and a name that agrees, else the
    /// same full name. 22 Dec: the phone alone was enough, so a wife's answer with the home number went onto her husband's card.
    static func match(_ r: Reply, in people: [ContactBook.Person]) -> ContactBook.Person? {
        if let p = r.phone, digits(p).count >= 7, let m = people.first(where: { agrees(r, $0) && $0.phones.contains { digits($0.value) == digits(p) } }) { return m }
        if let e = r.email?.lowercased(), let m = people.first(where: { agrees(r, $0) && $0.emails.contains { $0.value.lowercased() == e } }) { return m }
        if let n = r.name?.lowercased(), n.contains(" ") {
            return people.first { ($0.given + " " + $0.family).lowercased().trimmingCharacters(in: .whitespaces) == n }
        }
        return nil
    }

    private static func agrees(_ r: Reply, _ p: ContactBook.Person) -> Bool { ContactsEngine.namesAgree(r.name ?? "", p.given + " " + p.family) }

    /// Writes the reply into Contacts: updates `existing` (adds what's missing, never removes) or makes a new card.
    /// Returns the contact's identifier.
    static func save(_ r: Reply, existing id: String?, store: CNContactStore = CNContactStore()) throws -> String {
        let keys: [CNKeyDescriptor] = [CNContactGivenNameKey, CNContactFamilyNameKey, CNContactPhoneNumbersKey, CNContactEmailAddressesKey,
                                       CNContactPostalAddressesKey, CNContactOrganizationNameKey, CNContactJobTitleKey, CNContactBirthdayKey] as [CNKeyDescriptor]   // never the note (it needs a special Apple entitlement)
        let req = CNSaveRequest()
        let c: CNMutableContact
        if let id, let old = try? store.unifiedContact(withIdentifier: id, keysToFetch: keys), let m = old.mutableCopy() as? CNMutableContact {
            c = m
            req.update(c)
        } else {
            c = CNMutableContact()
            let parts = (r.name ?? "").split(separator: " ", maxSplits: 1).map(String.init)
            c.givenName = parts.first ?? ""
            c.familyName = parts.count > 1 ? parts[1] : ""
            req.add(c, toContainerWithIdentifier: nil)
        }
        if let p = r.phone, !c.phoneNumbers.contains(where: { digits($0.value.stringValue) == digits(p) }) {
            c.phoneNumbers.append(CNLabeledValue(label: r.isWork ? CNLabelWork : CNLabelPhoneNumberMobile, value: CNPhoneNumber(stringValue: p)))
        }
        if let e = r.email, !c.emailAddresses.contains(where: { ($0.value as String).lowercased() == e.lowercased() }) {
            c.emailAddresses.append(CNLabeledValue(label: r.isWork ? CNLabelWork : CNLabelHome, value: e as NSString))
        }
        if let a = r.address, !c.postalAddresses.contains(where: { CNPostalAddressFormatter.string(from: $0.value, style: .mailingAddress).replacingOccurrences(of: "\n", with: " ") == a }) {
            let pa = CNMutablePostalAddress(); pa.street = a
            c.postalAddresses.append(CNLabeledValue(label: r.isWork ? CNLabelWork : CNLabelHome, value: pa))
        }
        if let co = r.company, c.organizationName.isEmpty { c.organizationName = co }
        if let t = r.title, c.jobTitle.isEmpty { c.jobTitle = t }
        if let b = r.birthdayComponents, c.birthday == nil { c.birthday = b }
        try store.execute(req)
        return c.identifier
    }

    /// What was saved, said plainly.
    static func summary(_ r: Reply, birthdayReminder: Bool) -> [String] {
        var out: [String] = []
        if let b = r.birthdayComponents, let m = b.month, let d = b.day {
            let f = DateFormatter(); f.setLocalizedDateFormatFromTemplate("MMMMd")
            let date = Calendar.current.date(from: DateComponents(year: 2000, month: m, day: d)).map(f.string) ?? ""
            out.append(L("Birthday") + ": " + date + (birthdayReminder ? " · " + L("reminder the day before") : ""))
        }
        if let p = r.phone { out.append(L("Phone") + ": " + p) }
        if let e = r.email { out.append(L("Email") + ": " + e) }
        if let a = r.address { out.append(L("Address") + ": " + a) }
        let w = [r.title, r.company].compactMap { $0 }.joined(separator: ", ")
        if !w.isEmpty { out.append(L("Work") + ": " + w) }
        if let n = r.note { out.append(L("Note") + ": " + n) }
        return out
    }
}

/// A reply opened from a message, waiting for the Contacts page.
@MainActor final class DetailsInbox: ObservableObject {
    static let shared = DetailsInbox()
    @Published var reply: DetailsAsk.Reply?
    func receive(_ r: DetailsAsk.Reply) { reply = r }
}

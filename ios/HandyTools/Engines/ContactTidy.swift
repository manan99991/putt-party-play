import Contacts
import Foundation

/// Names in capitals, "Smith, John" in one box, "gmial.com", the same number twice: found all at once, each shown as it is and as it would be, and
/// changed only where ticked (24 Dec: they had to be found and typed one contact at a time). The finding is pure and unit-tested.
enum ContactTidy {
    struct Card: Equatable { var id = "", given = "", family = "", company = "", numbers: [String] = [], emails: [String] = [] }
    enum Kind: String, CaseIterable, Identifiable { case name, email, number, code
        var id: String { rawValue }
        var title: String { ["Names", "Email addresses", "Numbers saved twice", "Add the country code"][Self.allCases.firstIndex(of: self)!] } }
    struct Fix: Identifiable, Equatable { let id: String; let contact: String; let who: String; let kind: Kind; let was: String; let now: String; let card: Card }      // card: the whole card as it will be with this fix alone

    static func fixes(_ c: Card, region: String?) -> [Fix] {
        var out: [Fix] = []
        let who = [c.given, c.family].filter { !$0.isEmpty }.joined(separator: " "), shown = who.isEmpty ? (c.company.isEmpty ? (c.emails.first ?? c.numbers.first ?? "") : c.company) : who
        func add(_ k: Kind, _ n: Int, _ was: String, _ now: String, _ change: (inout Card) -> Void) { var x = c; change(&x); if x != c { out.append(Fix(id: "\(c.id)-\(k.rawValue)-\(n)", contact: c.id, who: shown, kind: k, was: was, now: now, card: x)) } }
        // Names.
        var g = plain(c.given), f = plain(c.family)
        if f.isEmpty, let comma = g.firstIndex(of: ","), g.filter({ $0 == "," }).count == 1 {
            let last = plain(String(g[..<comma])), first = plain(String(g[g.index(after: comma)...]))
            if !last.isEmpty, !first.isEmpty, !["jr", "sr", "phd", "md", "inc", "llc", "ltd", "dds", "esq"].contains(first.lowercased().filter(\.isLetter)) { g = first; f = last }
        }
        if g.isEmpty, f.isEmpty, c.company.isEmpty, let e = c.emails.first, let n = named(e) { (g, f) = n }
        let both = g + f, shout = both.filter(\.isLetter)
        if shout.count >= 4, latin(shout), shout == shout.uppercased() || shout == shout.lowercased() { g = nice(g); f = nice(f, family: !g.isEmpty) }
        if g != c.given || f != c.family { add(.name, 0, who.isEmpty ? shown : who, [g, f].filter { !$0.isEmpty }.joined(separator: " ")) { $0.given = g; $0.family = f } }
        // Addresses that can't be right.
        for (i, e) in c.emails.enumerated() { let n = mail(e); if n != e { add(.email, i, e, n) { $0.emails[i] = n } } }
        // One number written two ways.
        let once = distinct(c.numbers)
        if once.count < c.numbers.count { add(.number, 0, c.numbers.joined(separator: ", "), once.joined(separator: ", ")) { $0.numbers = once } }
        else if let region, let code = codes[region] {
            for (i, n) in c.numbers.enumerated() where local(n, region) { if let w = ContactBook.withCountryCode(n, code: code) { add(.code, i, n, w) { $0.numbers[i] = w } } }
        }
        return out
    }

    static func plain(_ s: String) -> String { s.replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression).trimmingCharacters(in: .whitespacesAndNewlines) }
    private static func latin(_ s: String) -> Bool { s.unicodeScalars.allSatisfy { $0.value < 0x250 } }

    /// "MARY-ANNE O'BRIEN" → "Mary-Anne O'Brien", "JAN VAN DER BERG" → "Jan van der Berg", "RONALD MCDONALD III" → "Ronald McDonald III".
    static func nice(_ s: String, family: Bool = false) -> String {
        let small: Set<String> = ["van", "von", "der", "den", "de", "da", "di", "del", "della", "la", "le", "bin", "ibn", "al", "dos", "das", "do", "y", "e", "zu", "ter", "ten"], keep: Set<String> = ["II", "III", "IV", "MD", "PHD", "DDS", "CPA", "RN"]
        return s.split(separator: " ").enumerated().map { i, w0 -> String in
            let w = String(w0)
            if keep.contains(w.uppercased()) { return w.uppercased() == "PHD" ? "PhD" : w.uppercased() }
            // A family name that begins with one keeps it small, unless it's the whole name ("Do", "Le").
            if i > 0 || (family && s.contains(" ")), small.contains(w.lowercased()) { return w.lowercased() }
            var out = "", up = true
            for ch in w.lowercased() { out += up && ch.isLetter ? ch.uppercased() : String(ch); if ch.isLetter { up = false } else if "-'’.".contains(ch) { up = true } }
            if out.hasPrefix("Mc"), out.count > 3 { out = "Mc" + out.dropFirst(2).prefix(1).uppercased() + out.dropFirst(3) }
            // "D'angelo", "O'brien" got their capital above; "Anne's" keeps its small s.
            if out.hasSuffix("'S") || out.hasSuffix("’S") { out = out.dropLast() + "s" }
            return out
        }.joined(separator: " ")
    }

    /// "john.smith@…" → John, Smith. Only when it plainly holds two names.
    static func named(_ email: String) -> (String, String)? {
        guard let at = email.firstIndex(of: "@") else { return nil }
        let bits = email[..<at].split(whereSeparator: { "._-".contains($0) }).map { String($0).filter(\.isLetter) }.filter { $0.count >= 2 }
        guard bits.count == 2, !bits.contains(where: { ["info", "office", "sales", "contact", "support", "admin", "team", "help", "no", "reply", "noreply", "service", "mail", "hello"].contains($0.lowercased()) }) else { return nil }
        return (nice(bits[0]), nice(bits[1]))
    }

    /// A slip in a well-known address, put right; anything else is left exactly as it is.
    static func mail(_ e: String) -> String {
        let s = e.replacingOccurrences(of: #"\s"#, with: "", options: .regularExpression)
        guard let at = s.lastIndex(of: "@") else { return e }
        let slips = ["gmial.com": "gmail.com", "gmai.com": "gmail.com", "gamil.com": "gmail.com", "gmal.com": "gmail.com", "gnail.com": "gmail.com", "gmail.co": "gmail.com", "gmail.cm": "gmail.com", "gmail.om": "gmail.com",
                     "hotmial.com": "hotmail.com", "hotmal.com": "hotmail.com", "hotmai.com": "hotmail.com", "hotmail.co": "hotmail.com", "yaho.com": "yahoo.com", "yahooo.com": "yahoo.com", "yhoo.com": "yahoo.com", "yahoo.co": "yahoo.com",
                     "outlok.com": "outlook.com", "outloo.com": "outlook.com", "iclod.com": "icloud.com", "icoud.com": "icloud.com", "icloud.co": "icloud.com"]
        var home = String(s[s.index(after: at)...]).lowercased()
        if home.hasSuffix(".con") { home = home.dropLast(3) + "com" }
        home = slips[home] ?? home
        let now = String(s[...at]) + home
        return now.lowercased() == e.lowercased() ? e : now
    }

    /// The same number once: "+1 630 555 0100" and "(630) 555-0100". The fuller writing stays.
    static func distinct(_ numbers: [String]) -> [String] {
        var out: [String] = []
        for n in numbers {
            if let i = out.firstIndex(where: { same($0, n) }) { if digits(n).count > digits(out[i]).count { out[i] = n } } else { out.append(n) }
        }
        return out
    }
    static func digits(_ s: String) -> String { s.filter(\.isNumber) }
    static func same(_ a: String, _ b: String) -> Bool {
        // An extension or a pause code makes it another number.
        guard a.rangeOfCharacter(from: CharacterSet(charactersIn: ",;xX#*")) == nil, b.rangeOfCharacter(from: CharacterSet(charactersIn: ",;xX#*")) == nil else { return a == b }
        func bare(_ s: String) -> String { var d = digits(s); while d.hasPrefix("0") { d.removeFirst() }; return d }
        let x = bare(a), y = bare(b), short = x.count <= y.count ? x : y, long = x.count <= y.count ? y : x
        return !short.isEmpty && (short == long || (short.count >= 8 && long.hasSuffix(short) && long.count - short.count <= 3))
    }

    /// Long enough to be a whole number of this country, without its code. Short codes and numbers of elsewhere stay out.
    private static func local(_ n: String, _ region: String) -> Bool {
        let d = digits(n); guard !n.trimmingCharacters(in: .whitespaces).hasPrefix("+"), !d.hasPrefix("00") else { return false }
        if ["US", "CA"].contains(region) { return d.count == 10 }
        if ["GB", "DE", "FR", "IT", "NL", "BE", "AT", "CH", "SE", "IE", "AU", "NZ", "ZA", "JP", "IN"].contains(region), region != "IT" { return (d.hasPrefix("0") && (9...12).contains(d.count)) || (region == "IN" && d.count == 10) }
        return (9...11).contains(d.count)
    }
    static let codes = ["US": "1", "CA": "1", "GB": "44", "IE": "353", "DE": "49", "AT": "43", "CH": "41", "FR": "33", "BE": "32", "NL": "31", "ES": "34", "PT": "351", "IT": "39", "SE": "46", "NO": "47", "DK": "45", "FI": "358", "PL": "48",
                        "IN": "91", "JP": "81", "CN": "86", "AU": "61", "NZ": "64", "BR": "55", "MX": "52", "AR": "54", "CO": "57", "CL": "56", "ZA": "27", "SG": "65", "HK": "852", "AE": "971"]

    // MARK: the phone's contacts

    private static let keys = [CNContactGivenNameKey, CNContactFamilyNameKey, CNContactOrganizationNameKey, CNContactPhoneNumbersKey, CNContactEmailAddressesKey].map { $0 as CNKeyDescriptor }
    static func card(_ c: CNContact) -> Card { Card(id: c.identifier, given: c.givenName, family: c.familyName, company: c.organizationName, numbers: c.phoneNumbers.map(\.value.stringValue), emails: c.emailAddresses.map { $0.value as String }) }

    static func scan(region: String? = Locale.current.region?.identifier, store: CNContactStore = CNContactStore()) -> [Fix] {
        var out: [Fix] = []
        try? store.enumerateContacts(with: CNContactFetchRequest(keysToFetch: keys)) { c, _ in out += fixes(card(c), region: region) }
        return out.sorted { $0.who.localizedCaseInsensitiveCompare($1.who) == .orderedAscending }
    }

    /// Several fixes of one contact as one card, each on top of the others.
    static func merged(_ fixes: [Fix], onto c: Card) -> Card {
        var out = c
        for f in fixes {
            switch f.kind {
            case .name: out.given = f.card.given; out.family = f.card.family
            case .email: out.emails = out.emails.map { $0 == f.was ? f.now : $0 }
            case .number: out.numbers = f.card.numbers
            case .code: out.numbers = out.numbers.map { $0 == f.was ? f.now : $0 }
            }
        }
        return out
    }

    /// Writes the cards. Labels ("mobile", "work") stay with their numbers. What was there before comes back, to undo with.
    static func write(_ cards: [Card], store: CNContactStore = CNContactStore()) -> (before: [Card], failed: Int) {
        var before: [Card] = [], failed = 0
        for new in cards {
            guard let c = try? store.unifiedContact(withIdentifier: new.id, keysToFetch: keys), let m = c.mutableCopy() as? CNMutableContact else { failed += 1; continue }
            let old = card(c)
            m.givenName = new.given; m.familyName = new.family
            if new.numbers != old.numbers {
                m.phoneNumbers = new.numbers.enumerated().map { i, n in
                    let was = c.phoneNumbers.first { $0.value.stringValue == n } ?? (new.numbers.count == old.numbers.count ? c.phoneNumbers[i] : c.phoneNumbers.first { same($0.value.stringValue, n) })
                    return CNLabeledValue(label: was?.label ?? CNLabelPhoneNumberMobile, value: CNPhoneNumber(stringValue: n))
                }
            }
            if new.emails != old.emails, new.emails.count == old.emails.count { m.emailAddresses = zip(c.emailAddresses, new.emails).map { CNLabeledValue(label: $0.label, value: $1 as NSString) } }
            let r = CNSaveRequest(); r.update(m)
            if (try? store.execute(r)) != nil { before.append(old) } else { failed += 1 }
        }
        return (before, failed)
    }
}

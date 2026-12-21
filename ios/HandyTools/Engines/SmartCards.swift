import Foundation
import UIKit
import Photos
import Contacts

/// Smart autorun: business cards into contacts (25 Nov). Today's photos of business cards are read on the phone the
/// same way the Business Cards tool reads them, each becomes a contact (name, title, company, phones, emails, website,
/// address, and "Met on <day>"), and anyone already in Contacts — by email or phone — is shown, not duplicated.
/// Nothing is saved until the person taps Save; a ready "nice to meet you" email is one tap away for each.
enum SmartCards {
    struct Entry: Codable, Equatable, Identifiable {
        var id: String                // the photo's id
        var taken: Date
        var name = "", title = "", company = ""
        var phones: [String] = [], emails: [String] = []
        var website = "", address = ""
        var already: String?          // the name it's already saved under, if it is

        var card: DataGrab.Card {
            DataGrab.Card(name: name, title: title, company: company, phones: phones, emails: emails, website: website, address: address)
        }
        init(id: String, taken: Date, card c: DataGrab.Card) {
            self.id = id; self.taken = taken
            name = c.name; title = c.title; company = c.company; phones = c.phones; emails = c.emails; website = c.website; address = c.address
        }
    }

    /// The same person twice (both sides photographed, or two shots of one card) counts once. We merge only when the
    /// contact info overlaps AND the names are compatible — otherwise two DIFFERENT people who happen to share a
    /// placeholder phone/email (template cards all use 123-456-7890 / hello@…) would be wrongly combined into one.
    static func deduped(_ entries: [Entry]) -> [Entry] {
        func norm(_ s: String) -> String { s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines) }
        var out: [Entry] = []
        for e in entries {
            let mails = Set(e.emails.map { $0.lowercased() }), phones = Set(e.phones.map(CardKit.digits).filter { $0.count >= 7 })
            let en = norm(e.name)
            if let i = out.firstIndex(where: { o in
                let overlap = !mails.isDisjoint(with: o.emails.map { $0.lowercased() }) || !phones.isDisjoint(with: o.phones.map(CardKit.digits))
                guard overlap else { return false }
                let on = norm(o.name)
                // Same person: one side has no name, the names match, or one contains the other (e.g. "Kim" vs "Kim Lou Wan").
                return en.isEmpty || on.isEmpty || en == on || en.contains(on) || on.contains(en)
            }) {
                out[i] = Entry(id: out[i].id, taken: out[i].taken, card: CardKit.merge(out[i].card, e.card))
            } else { out.append(e) }
        }
        return out
    }

    /// A friendly follow-up, in the person's words to edit.
    static func niceToMeetYou(_ e: Entry, on day: Date) -> (subject: String, body: String) {
        let first = e.name.split(separator: " ").first.map(String.init) ?? ""
        let when = day.formatted(.dateTime.weekday(.wide))
        return ("\(L("Great to meet you"))\(e.company.isEmpty ? "" : " — \(e.company)")",
                (first.isEmpty ? L("Hello,") : String(format: L("Hi %@,"), first)) + "\n\n"
                + String(format: L("It was great to meet you on %@. I'd love to stay in touch."), when) + "\n\n")
    }

    /// Today's business cards, read and checked against Contacts.
    static func gather(in window: DateInterval, progress: ((Double, String) -> Void)? = nil) async -> [Entry] {
        // Match creationDate OR modificationDate: a card you downloaded/saved today carries an old template date, so its
        // creationDate falls outside the window even though it entered Photos today — that's why only some were found.
        let o = PHFetchOptions()
        let ws = window.start as NSDate, we = window.end as NSDate
        o.predicate = NSPredicate(format: "(creationDate >= %@ AND creationDate <= %@) OR (modificationDate >= %@ AND modificationDate <= %@)", ws, we, ws, we)
        o.sortDescriptors = [NSSortDescriptor(key: "modificationDate", ascending: true)]
        let r = PHAsset.fetchAssets(with: .image, options: o)
        var assets: [PHAsset] = []
        r.enumerateObjects { a, _, _ in assets.append(a) }
        var cache = await PhotoFinder.readAll(assets) { f, m in progress?(0.7 * f, m) }
        var out: [Entry] = []
        for (i, a) in assets.enumerated() {
            if Task.isCancelled { break }
            progress?(0.7 + 0.3 * Double(i) / Double(max(1, assets.count)), L("Reading the cards"))
            let seen: PhotoFinder.Seen?
            if let s = cache[a.localIdentifier], s.modified == (a.modificationDate?.timeIntervalSince1970 ?? 0) { seen = s }
            else { seen = await PhotoFinder.read(a); if let seen { cache[a.localIdentifier] = seen } }
            guard let seen, !seen.screenshot, PhotoFinder.score(seen, for: .card) >= PhotoFinder.threshold,
                  let img = await PhotoFinder.image(a, side: 2400) else { continue }
            let text = await Task.detached(priority: .userInitiated) { ChainText.documentText(img) }.value
            guard CardKit.looksLikeCard(text) else { continue }
            let c = DataGrab.card(text)
            guard !c.emails.isEmpty || !c.phones.isEmpty else { continue }
            out.append(Entry(id: a.localIdentifier, taken: a.creationDate ?? window.end, card: c))
        }
        PhotoFinder.saveCache(cache)
        var list = deduped(out)
        if CNContactStore.authorizationStatus(for: .contacts) == .authorized {
            let store = CNContactStore()
            for i in list.indices {
                if let c = CardKit.existing(list[i].card, in: store) { list[i].already = "\(c.givenName) \(c.familyName)".trimmingCharacters(in: .whitespaces) }
            }
        }
        progress?(1, L("Done"))
        return list
    }

    /// Saves the new ones (not already in Contacts) with "Met on <day>". Returns how many were added.
    static func save(_ entries: [Entry]) async -> Int? {
        let store = CNContactStore()
        guard (try? await store.requestAccess(for: .contacts)) == true else { return nil }
        let req = CNSaveRequest(); var n = 0
        for e in entries where e.already == nil && CardKit.existing(e.card, in: store) == nil {
            var k = CardKit.Entry(card: e.card)
            k.note = CardKit.metNote(where: "", on: e.taken)
            req.add(CardKit.contact(k), toContainerWithIdentifier: nil); n += 1
        }
        guard n > 0 else { return 0 }
        do { try store.execute(req); return n } catch { return nil }
    }
}

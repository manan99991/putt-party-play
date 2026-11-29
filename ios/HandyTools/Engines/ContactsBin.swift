import Contacts
import Foundation

/// Tenzy never deletes anything for good (Manan, 28 Nov). Photos and videos go to iPhone's Recently Deleted; contacts
/// have no trash on iPhone, so before any contact is deleted or merged away a card of it is kept here for 30 days and can
/// be put back from Contacts › Recently deleted. If the card can't be written, nothing is deleted.
enum ContactsBin {
    static let days = 30
    struct Bin: Identifiable, Equatable { let url: URL; let date: Date; let count: Int; let names: [String]; var id: URL { url } }

    /// Documents/Recently Deleted Contacts — it also shows in the Files app.
    static var folder: URL {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        let f = docs.appendingPathComponent("Recently Deleted Contacts", isDirectory: true)
        try? FileManager.default.createDirectory(at: f, withIntermediateDirectories: true)
        return f
    }

    /// Keeps a card of these contacts. Throws (and the caller must not delete) if it couldn't be kept.
    static func keep(ids: [String], store: CNContactStore = CNContactStore()) throws {
        guard !ids.isEmpty else { return }
        let keys = [CNContactVCardSerialization.descriptorForRequiredKeys()]
        let cs = (try? store.unifiedContacts(matching: CNContact.predicateForContacts(withIdentifiers: ids), keysToFetch: keys)) ?? []
        guard !cs.isEmpty else { return }   // nothing left to keep (already gone)
        let data = try CNContactVCardSerialization.data(with: cs)
        let url = folder.appendingPathComponent("Deleted-\(Int(Date().timeIntervalSince1970 * 1000)).vcf")
        try data.write(to: url, options: .atomic)
    }

    /// What's in the bin, newest first. Cards older than 30 days are cleared.
    static func bins(now: Date = Date()) -> [Bin] {
        let fm = FileManager.default
        let urls = (try? fm.contentsOfDirectory(at: folder, includingPropertiesForKeys: [.creationDateKey])) ?? []
        var out: [Bin] = []
        for u in urls where u.pathExtension.lowercased() == "vcf" {
            let date = (try? u.resourceValues(forKeys: [.creationDateKey]))?.creationDate ?? now
            if now.timeIntervalSince(date) > Double(days) * 86_400 { try? fm.removeItem(at: u); continue }
            let cards = (try? Data(contentsOf: u)).flatMap { try? CNContactVCardSerialization.contacts(with: $0) } ?? []
            let names = cards.map { CNContactFormatter.string(from: $0, style: .fullName) ?? $0.organizationName }.filter { !$0.isEmpty }
            out.append(Bin(url: u, date: date, count: cards.count, names: names))
        }
        return out.sorted { $0.date > $1.date }
    }

    /// Puts a bin's contacts back into the phone's main account (anyone already there is skipped). The bin is cleared
    /// only when nothing failed.
    static func restore(_ bin: Bin) -> ContactsTransfer.Outcome {
        let store = CNContactStore()
        let out = ContactsTransfer.importVCard(bin.url, to: store.defaultContainerIdentifier())
        if out.failed == 0 { try? FileManager.default.removeItem(at: bin.url) }
        return out
    }

    static let note = "Deleted contacts are kept for 30 days — Contacts › Recently deleted puts them back."
}

/// The one line shown after anything in Photos is deleted: nothing is gone for good.
enum DeletedNote {
    static let photos = "They're in Recently Deleted in Photos for 30 days — you can get them back anytime."
}

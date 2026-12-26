import Foundation
import Photos
import UIKit

/// "Ready for you" (11 Dec, Manan: something so useful the person is pleasantly surprised). Tenzy looks at the photos
/// and screenshots taken in the last two days — on the phone, with the same quick read the photo finder already keeps —
/// and has the answer waiting on Home before anyone asks: a scam text screenshotted ("don't call that number"), a
/// receipt photographed ("add it to your expenses"), a flyer ("add it to your calendar"), a menu, a business card.
/// Nothing is sent anywhere, nothing is saved or changed until the person taps, and only photos Tenzy may already see
/// are looked at (it never asks for Photos access from Home).
enum ReadyForYou {
    enum Kind: String, Codable, Equatable { case scam, receipt, event, menu, card }

    struct Item: Codable, Equatable, Identifiable {
        let id: String      // the photo's id in Photos
        let kind: Kind
        let taken: Date
    }

    // MARK: deciding (pure)

    /// What a photo is ready for, from Tenzy's quick read of it — the same judgement the photo guide makes, so Home and
    /// the guide never disagree. A scam is only called out when it's a clear one.
    static func kind(_ s: PhotoFinder.Seen) -> Kind? {
        var c = Guide.Clues()
        c.text = s.text; c.labels = s.labels; c.faces = s.faces; c.barcode = s.codes > 0; c.screenshot = s.screenshot
        guard let g = Guide.guess(c, kind: .image) else { return nil }
        if g.tool == "shield" { return ScamAnalyzer.analyze(s.text).verdict == .likelyScam ? .scam : nil }
        if g.block == .expenseRow { return .receipt }
        if g.block == .calendarEvent { return .event }
        if g.tool == "menu" { return .menu }
        if g.tool == "cards" { return .card }
        return nil
    }

    /// The card's words for one item.
    static func words(_ k: Kind) -> (title: String, line: String, button: String, icon: String) {
        switch k {
        case .scam: return ("That screenshot has signs of a scam", "Don't call or tap anything in it — see why", "See why", "exclamationmark.shield.fill")
        case .receipt: return ("A receipt you photographed", "Add it to your expenses in one tap", "Add it", "receipt")
        case .event: return ("Is this something to go to?", "Put it in your calendar", "Add it", "calendar.badge.plus")
        case .menu: return ("A menu you photographed", "Read it in your language, with picks", "Read it", "fork.knife")
        case .card: return ("A business card", "Save it to your contacts", "Save it", "person.crop.rectangle")
        }
    }

    /// The tool that answers it straight away, or nil when the photo guide (with its suggestion on top) is the way in.
    static func tool(_ k: Kind) -> String? {
        switch k {
        case .scam: return "shield"
        case .menu: return "menu"
        case .card: return "cards"
        case .receipt, .event: return nil
        }
    }

    /// Newest first, scams before everything, and nothing already handled.
    static func ordered(_ items: [Item], done: Set<String>) -> [Item] {
        items.filter { !done.contains($0.id) }.sorted { a, b in
            (a.kind == .scam) != (b.kind == .scam) ? a.kind == .scam : a.taken > b.taken
        }
    }

    // MARK: remembering

    private static let doneKey = "ready.done"
    static var done: Set<String> { Set(UserDefaults.standard.stringArray(forKey: doneKey) ?? []) }
    static func markDone(_ id: String) {
        var d = Array(done); d.append(id)
        UserDefaults.standard.set(Array(d.suffix(300)), forKey: doneKey)
    }

    // MARK: looking (on the phone)

    /// The items ready now. Looks at up to 30 photos from the last 48 hours and reads at most 10 it hasn't read before,
    /// so opening Home stays light on the battery.
    static func scan(now: Date = Date()) async -> [Item] {
        guard !Launch.uitest, !Launch.screenshots else { return [] }
        let s = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        guard s == .authorized || s == .limited else { return [] }
        let since = now.addingTimeInterval(-48 * 3600)
        let assets = PhotoFinder.recentPhotos(limit: 30).filter { ($0.creationDate ?? .distantPast) >= since }
        guard !assets.isEmpty else { return [] }
        var cache = PhotoFinder.loadCache()
        var fresh = 0
        // Shown on Home, so only what's on the phone: it never waits for iCloud there.
        var out: [Item] = []
        for a in assets {
            let id = a.localIdentifier
            var seen = cache[id]
            if seen == nil || seen?.modified != (a.modificationDate?.timeIntervalSince1970 ?? 0) {
                guard fresh < 10 else { continue }
                fresh += 1
                seen = nil
                if case .image(let img) = await PhotoFinder.load(a, side: 720, cloud: false, wait: 4) {
                    seen = await PhotoFinder.look(at: img, modified: a.modificationDate?.timeIntervalSince1970 ?? 0, screenshot: a.mediaSubtypes.contains(.photoScreenshot)) { side in
                        if case .image(let big) = await PhotoFinder.load(a, side: side, cloud: false, wait: 4) { return big }; return nil }
                }
                if let seen { cache[id] = seen }
            }
            if let seen, let k = kind(seen), await stands(id, k, a) { out.append(Item(id: id, kind: k, taken: a.creationDate ?? now)) }
        }
        if fresh > 0 { PhotoFinder.saveCache(cache) }
        return ordered(out, done: done)
    }

    /// The quick read only picks what may be worth showing; the one engine has to agree, surely, before Home says what a photo is (24 Dec: the quick
    /// read was wrong on 4 photos in 10). Its answer for a photo is kept, so each is looked at once.
    private static func stands(_ id: String, _ k: Kind, _ a: PHAsset) async -> Bool {
        let key = "ready.stands", was = UserDefaults.standard.dictionary(forKey: key) as? [String: String] ?? [:]
        if let w = was[id] { return w == k.rawValue }
        guard case .image(let img) = await PhotoFinder.load(a, side: 2000, cloud: false, wait: 5) else { return false }
        let s = await WhatIsItEyes.see(.image(img), RealType.Found(type: .photo, ext: "jpg")), x = s.answer
        let says: Kind?
        switch x.subject {
        case .scamLike where x.sure: says = .scam
        case .receipt where x.sure, .restaurantBill where x.sure: says = .receipt
        case .menu where x.sure: says = .menu
        case .businessCard where x.sure: says = .card
        // An event is asked, not stated, and only when a day was read.
        case .poster, .ticket: says = DataGrab.event(s.text).start != nil ? .event : nil
        default: says = nil
        }
        var now = was; if now.count > 200 { now = [:] }; now[id] = says?.rawValue ?? "-"; UserDefaults.standard.set(now, forKey: key)
        return says == k
    }

    static func asset(_ id: String) -> PHAsset? { PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject }
}

import Foundation
import WidgetKit

/// Tenzy's own Recently deleted (29 Nov, Manan: "never delete user files permanently"). Anything a person deletes inside
/// Tenzy — a saved tool, a voice note, a receipt, a kept result… — is moved here first with its files, kept for 30 days,
/// and can be put back with one tap from My stuff › Recently deleted. After 30 days it is removed for good.
///
/// The Vault is the one exception: a copy here would sit outside its lock, so it keeps its own Recently deleted inside.
enum AppBin {
    static let days = 30

    enum Kind: String, Codable, CaseIterable {
        case tool, result, voiceNote, receipt, letter, trip, priceItem, invoice, nightClip, gpsTrip, sheet, measure, medicine, clip, plan, belonging, watch, reminder, translation, subscription

        var label: String {
            switch self {
            case .tool: return "Helper"
            case .result: return "Result"
            case .voiceNote: return "Voice note"
            case .receipt: return "Receipt"
            case .letter: return "Letter"
            case .trip: return "Trip"
            case .priceItem: return "Price list item"
            case .invoice: return "Invoice"
            case .nightClip: return "Night sound"
            case .gpsTrip: return "Trip"
            case .sheet: return "Sheet"
            case .measure: return "Measurement"
            case .medicine: return "Medicine"
            case .clip: return "Video clip"
            case .plan: return "Planner item"
            case .belonging: return "Home item"
            case .watch: return "Watched price"
            case .reminder: return "Reminder"
            case .translation: return "Translation"
            case .subscription: return "Subscription"
            }
        }
        var symbol: String {
            switch self {
            case .tool: return "wand.and.stars"
            case .result: return "tray.full.fill"
            case .voiceNote: return "waveform"
            case .receipt: return "doc.text.fill"
            case .letter: return "envelope.fill"
            case .trip: return "car.fill"
            case .priceItem: return "tag.fill"
            case .invoice: return "doc.plaintext.fill"
            case .nightClip: return "moon.zzz.fill"
            case .gpsTrip: return "point.topleft.down.to.point.bottomright.curvepath"
            case .sheet: return "tablecells"
            case .measure: return "ruler.fill"
            case .medicine: return "pills.fill"
            case .clip: return "video.fill"
            case .plan: return "checklist"
            case .belonging: return "house.fill"
            case .watch: return "tag.circle.fill"
            case .reminder: return "bell.fill"
            case .translation: return "character.bubble.fill"
            case .subscription: return "arrow.triangle.2.circlepath"
            }
        }
    }

    struct Entry: Codable, Identifiable, Equatable {
        var id: String
        var kind: Kind
        var title: String
        var date: Date
        /// File name inside the entry's folder → where it lived, relative to the app's home folder.
        var files: [String: String] = [:]
        var daysLeft: Int { max(0, AppBin.days - (Calendar.current.dateComponents([.day], from: date, to: Date()).day ?? 0)) }
    }

    /// Overridable by unit tests.
    static var root: URL = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("RecentlyDeleted", isDirectory: true)
    private static var index: URL { root.appendingPathComponent("index.json") }
    private static func folder(_ e: Entry) -> URL { root.appendingPathComponent(e.id, isDirectory: true) }
    private static let home = URL(fileURLWithPath: NSHomeDirectory())

    // MARK: Keeping

    /// Moves an item (and its files) into Recently deleted. Call it just before the store removes the item.
    /// Never blocks a delete: if a file can't be moved it is copied, and if that fails too the item is still kept.
    @discardableResult
    static func keep<T: Encodable>(_ kind: Kind, title: String, item: T, files: [URL] = [], now: Date = Date()) -> Entry? {
        guard let data = try? JSONEncoder().encode(item) else { return nil }
        var e = Entry(id: UUID().uuidString, kind: kind, title: title.isEmpty ? kind.label : title, date: now)
        let dir = folder(e)
        do { try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true) } catch { return nil }
        try? data.write(to: dir.appendingPathComponent("item.json"), options: [.atomic, .completeFileProtection])
        for (n, src) in files.enumerated() where FileManager.default.fileExists(atPath: src.path) {
            let name = "\(n)-\(src.lastPathComponent)"
            let dst = dir.appendingPathComponent(name)
            if (try? FileManager.default.moveItem(at: src, to: dst)) == nil { try? FileManager.default.copyItem(at: src, to: dst) }
            if FileManager.default.fileExists(atPath: dst.path) { e.files[name] = relative(src) }
        }
        save(all(purging: false) + [e])
        DeletedNote.show(.app)
        NotificationCenter.default.post(name: .appBinChanged, object: nil)
        return e
    }

    // MARK: Listing

    /// Everything kept, newest first. Entries older than 30 days are removed for good on the way.
    static func all(now: Date = Date(), purging: Bool = true) -> [Entry] {
        guard let d = try? Data(contentsOf: index), var items = try? SafeList.decode([Entry].self, from: d) else { return [] }
        if purging {
            let cutoff = now.addingTimeInterval(-Double(days) * 86_400)
            let old = items.filter { $0.date < cutoff }
            if !old.isEmpty {
                for e in old { try? FileManager.default.removeItem(at: folder(e)) }
                items.removeAll { $0.date < cutoff }
                save(items)
            }
        }
        return items.sorted { $0.date > $1.date }
    }

    static func item<T: Decodable>(_ e: Entry, as: T.Type) -> T? {
        guard let d = try? Data(contentsOf: folder(e).appendingPathComponent("item.json")) else { return nil }
        return try? JSONDecoder().decode(T.self, from: d)
    }

    // MARK: Putting back

    /// Puts the item back where it was, files and all. The entry is removed only when that worked.
    @MainActor @discardableResult
    static func restore(_ e: Entry) -> Bool {
        // Files first: the item points at them. (A clip's file goes into Results instead, below.)
        for (name, rel) in e.files where e.kind != .clip {
            let src = folder(e).appendingPathComponent(name)
            let dst = home.appendingPathComponent(rel)
            try? FileManager.default.createDirectory(at: dst.deletingLastPathComponent(), withIntermediateDirectories: true)
            if FileManager.default.fileExists(atPath: dst.path) { continue }
            if (try? FileManager.default.moveItem(at: src, to: dst)) == nil { return false }
        }
        let ok: Bool
        switch e.kind {
        case .tool:
            guard let c = item(e, as: Chain.self) else { return false }
            var mine = ChainStore.load()
            if !mine.contains(where: { $0.id == c.id }) { mine.append(c) }
            ChainStore.save(mine); ToolSchedules.sync(mine); WidgetCenter.shared.reloadTimelines(ofKind: "ToolsWidget")
            ok = true
        case .result:
            guard let r = item(e, as: HistoryItem.self) else { return false }
            RunHistory.restore(r); ok = true
        case .voiceNote:
            guard let n = item(e, as: VoiceNote.self) else { return false }
            VoiceNoteStore.shared.restore(n); ok = true
        case .receipt:
            guard let r = item(e, as: Receipt.self) else { return false }
            ReceiptStore().restore(r); ok = true
        case .letter:
            guard let l = item(e, as: SortedLetters.Item.self) else { return false }
            SortedStore().save(l); ok = true
        case .trip:
            guard let t = item(e, as: Mileage.Trip.self) else { return false }
            MileageStore.shared.restore(t); ok = true
        case .priceItem:
            guard let i = item(e, as: PriceList.Item.self) else { return false }
            PriceListStore.shared.restore(i); ok = true
        case .invoice:
            guard let d = item(e, as: Invoice.Doc.self) else { return false }
            InvoiceStore.shared.restore(d); ok = true
        case .gpsTrip:
            guard let d = item(e, as: SavedDrive.self) else { return false }
            ok = TripLog.save(d)
        case .nightClip:
            guard let c = item(e, as: NightRecorder.Event.self) else { return false }
            NightRecorder.restore(c); ok = true
        case .sheet:
            guard let s = item(e, as: SheetCopy.self) else { return false }
            ok = RunningList.read(s.file).isEmpty ? RunningList.write(s.file, s.text) : RunningList.write(s.file, RunningList.merged(existing: RunningList.read(s.file), incoming: s.text))
        case .measure:
            guard let m = item(e, as: RoomMath.Saved.self) else { return false }
            RoomMath.restore(m); ok = true
        case .medicine:
            guard let m = item(e, as: Med.self) else { return false }
            MedStore.shared.save(m); ok = true
        case .plan:
            guard let p = item(e, as: PlannerStore.Entry.self) else { return false }
            PlannerStore.shared.restore(p); ok = true
        case .belonging:
            guard let i = item(e, as: HomeInventory.Item.self) else { return false }
            var all = HomeInventory.load(); if !all.contains(where: { $0.id == i.id }) { all.append(i) }
            HomeInventory.save(all); ok = true
        case .watch:
            guard let w = item(e, as: PageWatch.self) else { return false }
            var all = PageWatcher.load(); guard all.count < PageWatcher.limit || all.contains(where: { $0.id == w.id }) else { return false }
            if !all.contains(where: { $0.id == w.id }) { all.append(w) }
            PageWatcher.save(all); ok = true
        case .reminder:
            guard let r = item(e, as: OwnReminder.self) else { return false }
            var all = OwnReminders.load(); guard all.count < OwnReminders.limit || all.contains(where: { $0.id == r.id }) else { return false }
            if !all.contains(where: { $0.id == r.id }) { all.append(r) }
            OwnReminders.save(all); ok = true
        case .subscription:
            guard let s = item(e, as: SubFinder.Sub.self) else { return false }
            SubStore.shared.put(s); ok = true
        case .translation:
            guard let t = item(e, as: TranslateHistory.Item.self) else { return false }
            TranslateHistory.shared.restore(t); ok = true
        case .clip:
            // A clip had no list of its own: it comes back as a kept result (My stuff › Results), ready to save or share.
            let files = e.files.keys.sorted().map { folder(e).appendingPathComponent($0) }.filter { FileManager.default.fileExists(atPath: $0.path) }
            guard !files.isEmpty else { return false }
            RunHistory.add(Outbox(files: files), tool: e.title); ok = true
        }
        if ok {
            try? FileManager.default.removeItem(at: folder(e))
            save(all(purging: false).filter { $0.id != e.id })
            NotificationCenter.default.post(name: .appBinChanged, object: nil)
            NotificationCenter.default.post(name: .appBinRestored, object: e.kind.rawValue)
        }
        return ok
    }

    // MARK: Plumbing

    private static func save(_ items: [Entry]) {
        try? FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        if let d = try? JSONEncoder().encode(items) { try? d.write(to: index, options: [.atomic, .completeFileProtection]) }
    }
    private static func relative(_ u: URL) -> String {
        let p = u.standardizedFileURL.resolvingSymlinksInPath().path, h = home.standardizedFileURL.resolvingSymlinksInPath().path
        return p.hasPrefix(h + "/") ? String(p.dropFirst(h.count + 1)) : u.lastPathComponent
    }

    static let note = "Moved to Recently deleted. My stuff › Recently deleted puts it back for 30 days."
}

extension Notification.Name {
    /// Something went into, or came back out of, Tenzy's Recently deleted.
    static let appBinChanged = Notification.Name("handytools.appBinChanged")
    /// An item was put back (object: the AppBin.Kind raw value): screens showing that kind reload.
    static let appBinRestored = Notification.Name("handytools.appBinRestored")
}

// Short names for the Recently deleted list.
extension Mileage.Trip { var binTitle: String { [from, to].filter { !$0.isEmpty }.joined(separator: " → ") + " · \(String(format: "%.1f", miles)) mi" } }
extension PriceList.Item { var binTitle: String { name } }
extension Invoice.Doc { var binTitle: String { "\(kind == .invoice ? "Invoice" : "Quote") \(number)" + (to.isEmpty ? "" : " · \(to)") } }

/// A sheet's rows as they were, kept in Recently deleted (sheets live in the app group, outside the app's own folder).
struct SheetCopy: Codable { var file: String; var text: String }

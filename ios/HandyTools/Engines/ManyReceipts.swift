import SwiftUI
import ImageIO
import Vision

/// Several photos handed over at once: which of them are receipts, each read in full, ready to be looked over and put in the expense
/// sheet or an Excel file. Everything on the phone. Used by the file page wherever the photos came from (Home, Files, Open in, the Share
/// sheet, Build your own).
@MainActor final class ManyReceipts: ObservableObject {
    enum Found: Equatable { case waiting, receipt, twice, other, unread }
    @Published private(set) var found: [Found] = []
    @Published private(set) var entries: [SmartReceipts.Entry] = []
    @Published private(set) var thumbs: [String: UIImage] = [:]
    @Published private(set) var progress = 0.0
    @Published private(set) var words = ""
    @Published private(set) var reading = false
    /// Photos seen to be receipts, counted before each is read in full.
    @Published private(set) var seen = 0
    /// Goes up when a better reading replaces the first one, so its card shows the new values.
    @Published private(set) var better: [String: Int] = [:]
    private(set) var given: [ChainPayload] = []
    private var job: Task<Void, Never>?
    /// What the rules read first, so a better reading that comes later never writes over something the person has typed.
    private var touched = Set<String>()
    /// In the sheet already, and whether the list was looked at: only a list someone opened, with receipts still in no sheet, is asked about.
    @Published var addedIDs = Set<String>()
    @Published var looked = false
    var unsaved: Bool { looked && entries.contains { !addedIDs.contains($0.id) } }

    var count: Int { max(seen, entries.count) }
    var left: Int { found.filter { $0 == .waiting }.count }
    var ready: [SmartReceipts.Entry] { entries.filter(\.ready) }
    var unread: Int { found.filter { $0 == .unread }.count }
    /// Which photos couldn't be read, by their place in what was given, and a small picture of each.
    var unreadPhotos: [Int] { found.indices.filter { found[$0] == .unread || (!reading && found[$0] == .waiting && !later.contains($0)) }.map { $0 + 1 } }
    @Published private(set) var unreadThumbs: [Int: UIImage] = [:]
    func showUnread() async {
        for n in unreadPhotos where unreadThumbs[n] == nil {
            let p = given[n - 1]
            if let t = await OffPool.run({ ToolHandoff.image(p)?.resized(maxDimension: 160) }) { unreadThumbs[n] = t }
        }
    }
    var others: Int { found.filter { $0 == .other }.count }
    var twice: Int { found.filter { $0 == .twice }.count }

    /// Starts once; the page can be left and opened again without reading anything twice.
    func start(_ all: [ChainPayload], single: Bool = false) {
        guard given.isEmpty, all.count > (single ? 0 : 1) else { return }
        given = all; found = all.map { _ in .waiting }
        later = Array(all.indices.dropFirst(Self.most))
        read(Array(all.indices.prefix(Self.most)))
    }
    /// So many are looked at by themselves; the rest of a big pile once its receipts are opened ("30 of 120 looked at").
    static let most = 30
    private(set) var later: [Int] = []
    var lookedAt: Int { found.filter { $0 != .waiting }.count }
    func goOn() {
        guard !reading, !later.isEmpty else { return }
        let which = later; later = []; read(which)
    }
    func tryAgain() {
        let which = found.indices.filter { found[$0] == .unread || found[$0] == .waiting && !later.contains($0) }
        guard !reading, !which.isEmpty else { return }
        for i in which { found[i] = .waiting }
        read(which)
    }
    func stop() { job?.cancel(); job = nil; reading = false }

    private func read(_ which: [Int]) {
        reading = true; progress = 0.01
        let all = given
        job = Task { [weak self] in
            let bar = LiveBar(total: Double(which.count)) { v, w in Task { @MainActor [weak self] in guard let self, self.reading else { return }; self.progress = v; self.words = w } }
            var done = 0
            for i in which {
                if Task.isCancelled { break }
                done += 1
                bar.say(String(format: L("Reading photo %1$d of %2$d"), done, which.count)); bar.begin("\(i)", limit: 6)
                let each = await Self.photo(all[i], i) { [weak self] early, thumb in await MainActor.run { self?.take(early, thumb, i) } }
                if Task.isCancelled { break }
                for r in each {
                    switch r {
                    case .receipt(let e, let t): self?.take(e, t, i)
                    case .other: if self?.found[i] == .waiting { self?.found[i] = .other }
                    case .unread: if self?.found[i] != .receipt { self?.found[i] = .unread }
                    }
                }
                bar.end("\(i)")
            }
            bar.finish()
            guard let self, !Task.isCancelled else { return }
            self.reading = false; self.progress = 1
            print("DIAG| many receipts: \(self.entries.count) of \(all.count), other \(self.others), unread \(self.unread), twice \(self.twice)")
        }
    }

    private func take(_ e: SmartReceipts.Entry, _ thumb: UIImage?, _ i: Int) {
        if let at = entries.firstIndex(where: { $0.id == e.id }) { if !touched.contains(e.id), entries[at] != e { entries[at] = e; better[e.id, default: 0] += 1 } }
        else if entries.contains(where: { SmartReceipts.same($0, e) }) { if found[i] != .receipt { found[i] = .twice }; return }
        else { entries.append(e); seen += 1 }
        found[i] = .receipt
        if let thumb { thumbs[e.id] = thumb }
    }

    func change(_ e: SmartReceipts.Entry) {
        guard let i = entries.firstIndex(where: { $0.id == e.id }) else { return }
        var e = e; e.recheck(); touched.insert(e.id); entries[i] = e
    }
    /// A receipt nobody could read, typed in from its photo: an empty card with the photo, held until there's a shop and a total.
    func typeIn(_ n: Int) {
        guard given.indices.contains(n - 1) else { return }
        var e = Self.blank("given-\(n - 1)", taken: Self.taken(given[n - 1])); e.block = DataGrab.typeIt
        guard !entries.contains(where: { $0.id == e.id }) else { return }
        if let t = unreadThumbs[n] { thumbs[e.id] = t }
        let p = given[n - 1], id = e.id
        Task { if let big = await OffPool.run({ ToolHandoff.image(p)?.resized(maxDimension: 1600) }) { thumbs[id] = big } }     // large enough to read from
        entries.append(e); touched.insert(e.id); seen += 1; found[n - 1] = .receipt
    }
    nonisolated private static func blank(_ id: String, taken known: Date?) -> SmartReceipts.Entry {
        var r = DataGrab.Receipt(); r.date = nil
        var e = SmartReceipts.Entry(id: id, from: "Photo", taken: known ?? Date(), receipt: r); e.dated = known != nil; return e
    }

    @discardableResult func drop(_ id: String) -> (SmartReceipts.Entry, Int)? {
        guard let i = entries.firstIndex(where: { $0.id == id }) else { return nil }
        seen = max(0, seen - 1)
        return (entries.remove(at: i), i)
    }
    func putBack(_ e: SmartReceipts.Entry, at i: Int) { entries.insert(e, at: min(i, entries.count)); seen += 1 }

    /// The rows of the Excel file, the header first: the same columns the expense sheet has.
    nonisolated static func table(_ entries: [SmartReceipts.Entry]) -> [[String]] {
        SmartReceipts.rows(entries, header: nil).components(separatedBy: "\n").map(RunningList.fields)
    }
    nonisolated static func excel(_ entries: [SmartReceipts.Entry]) -> URL? {
        guard !entries.isEmpty else { return nil }
        let name = "Receipts " + Date().formatted(.iso8601.year().month().day())
        return XLSXFile(rows: table(entries), sheetName: "Receipts", fileName: name).shareFile()
    }

    // MARK: one photo

    enum One { case receipt(SmartReceipts.Entry, UIImage?), other, unread }
    /// One photo read in full. `early` gets what the plain rules read, before Apple Intelligence has had its look.
    nonisolated static func one(_ p: ChainPayload, _ i: Int) async -> One { await photo(p, i).first ?? .unread }
    /// Everything on one photo: usually one receipt, two or more when they lie beside each other.
    nonisolated static func photo(_ p: ChainPayload, _ i: Int, early: @escaping @Sendable (SmartReceipts.Entry, UIImage?) async -> Void = { _, _ in }) async -> [One] {
        guard let img = await OffPool.run({ ToolHandoff.image(p) }) else { return [.unread] }
        guard let papers = await Deadline.wait(for: .vision, 25, { await OffPool.run { PaperSplit.read(img, of: .receipt).map { (UncheckedImage($0.picture), $0.text) } } }) else { return [.unread] }
        var out: [One] = []
        for (n, x) in papers.enumerated() { out.append(await paper(x.0.image, x.1, p, n == 0 ? "given-\(i)" : "given-\(i)-\(n + 1)", early: early)) }
        return out.isEmpty ? [.unread] : out
    }
    nonisolated private static func paper(_ img: UIImage, _ text: String, _ p: ChainPayload, _ id: String, early: @escaping @Sendable (SmartReceipts.Entry, UIImage?) async -> Void) async -> One {
        if text.isEmpty {
            // No words at all: a photo without writing, or a reader that didn't answer? Only the first may be called "not a receipt".
            let answered = await OffPool.run { img.cgImage.map { VNImageRequestHandler(cgImage: $0).surely(VNDetectTextRectanglesRequest()) } ?? false }
            return answered ? .other : .unread
        }
        // Its words don't say receipt in a language the rules know: the page's own engine looks too, so the card and this row never disagree about one photo.
        let plainly = DataGrab.looksLikeReceipt(text), surely = plainly ? true : await WhatIsItEyes.isReceipt(img, text)
        guard surely else {
            // Priced lines and a shop's marks, but no word the reader knows: a receipt in a script it can't read. It's kept, with its photo, to type in.
            guard DataGrab.unreadableReceipt(text) else { return .other }
            var e = blank(id, taken: taken(p)); e.block = DataGrab.typeIt; e.currency = DataGrab.receipt(text).currency
            return .receipt(e, await OffPool.run { img.resized(maxDimension: 1600) })
        }
        let small = await OffPool.run { (img.resized(maxDimension: 240), ExpenseCheck.look(of: img)) }
        let known = taken(p), when = known ?? Date()
        func entry(_ r: DataGrab.Receipt) -> SmartReceipts.Entry {
            var e = SmartReceipts.Entry(id: id, from: "Photo", taken: when, receipt: r)
            e.looks = small.1; e.dated = known != nil
            return e
        }
        let plain = ReceiptAI.plain(text)
        if plain.total != nil, AIEngine.isAvailable { await early(entry(plain), small.0) }
        let r = await ReceiptAI.read(text)
        guard r.total != nil || !r.lines.isEmpty else {
            guard !plainly else { return .other }
            // A receipt for certain, and nothing in it could be read: it's kept with its photo, to type in.
            var e = blank(id, taken: known); e.block = DataGrab.typeIt; return .receipt(e, await OffPool.run { img.resized(maxDimension: 1600) })
        }
        return .receipt(entry(r), small.0)
    }

    /// The day the photo was taken, from the photo itself.
    nonisolated static func taken(_ p: ChainPayload) -> Date? {
        guard case .file(let d, _) = p, let s = CGImageSourceCreateWithData(d as CFData, nil), let all = CGImageSourceCopyPropertiesAtIndex(s, 0, nil) as? [CFString: Any],
              let exif = all[kCGImagePropertyExifDictionary] as? [CFString: Any], let t = exif[kCGImagePropertyExifDateTimeOriginal] as? String else { return nil }
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy:MM:dd HH:mm:ss"
        return f.date(from: t)
    }
}

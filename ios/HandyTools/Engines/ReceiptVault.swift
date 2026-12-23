import SwiftUI
import Vision
import UIKit
import ImageIO
import UserNotifications

/// One stored receipt. The image is kept as a file; everything else is extracted once by OCR and
/// stored, so search is instant, works offline, and survives with no account or upload.
struct Receipt: Codable, Identifiable, Equatable {
    var id = UUID()
    var addedAt = Date()
    var imageFile: String               // filename under the receipts image dir
    var store: String                   // best-guess merchant
    var purchaseDate: Date?             // best-guess date on the receipt
    var total: String                   // display text, e.g. "$129.99" (kept as text — we never silently do math)
    var rawText: String                 // full OCR text — powers the forgiving search
    var items: [String] = []            // notable line items
    var warrantyMonths: Int?            // nil = not tracking a warranty
    var note: String = ""
    var returnDays: Int? = nil          // nil = no return window tracked

    /// Last day to return it: purchase date (or the day it was filed) + the store's return window.
    var returnBy: Date? {
        guard let d = returnDays, d > 0 else { return nil }
        return Calendar.current.date(byAdding: .day, value: d, to: Calendar.current.startOfDay(for: purchaseDate ?? addedAt))
    }

    var daysLeftToReturn: Int? {
        guard let end = returnBy else { return nil }
        return Calendar.current.dateComponents([.day], from: Calendar.current.startOfDay(for: Date()), to: end).day
    }

    /// When the warranty lapses, measured from the purchase date (or the day it was filed if unknown).
    var warrantyEnds: Date? {
        guard let m = warrantyMonths, m > 0 else { return nil }
        return Calendar.current.date(byAdding: .month, value: m, to: purchaseDate ?? addedAt)
    }

    var daysLeftOnWarranty: Int? {
        guard let end = warrantyEnds else { return nil }
        return Calendar.current.dateComponents([.day], from: Calendar.current.startOfDay(for: Date()),
                                               to: Calendar.current.startOfDay(for: end)).day
    }
}

/// Pulls the useful fields off a photographed receipt with on-device OCR. Everything is best-effort and
/// fully editable afterwards — the goal is to save the user typing, never to be the final word.
enum ReceiptScan {
    struct Result { let store: String; let date: Date?; let total: String; let items: [String]; let rawText: String }

    static func read(_ image: UIImage) async -> Result {
        guard image.normalizedUp().cgImage != nil else { return Result(store: "Receipt", date: nil, total: "", items: [], rawText: "") }
        // The shared reader (25 Nov): each label stays on one line with its amount ("TOTAL 12.37"), the same as the
        // receipt tool and the receipts autorun — this one used to read them apart.
        let lines = ChainText.documentText(image.normalizedUp()).components(separatedBy: .newlines)
            .map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        return Result(store: guessStore(lines), date: guessDate(lines.joined(separator: " ")),
                      total: guessTotal(lines), items: guessItems(lines), rawText: lines.joined(separator: "\n"))
    }

    /// The merchant is almost always one of the first few lines, set in big type: mostly letters, not an
    /// address or a phone number. Take the first such line.
    static func guessStore(_ lines: [String]) -> String {
        for l in lines.prefix(6) {
            let letters = l.filter(\.isLetter).count
            let digits = l.filter(\.isNumber).count
            if letters >= 3, digits <= 2, l.count <= 32, !l.lowercased().contains("receipt"), !l.lowercased().contains("invoice") {
                return l.capitalizedStore
            }
        }
        return lines.first?.capitalizedStore ?? "Receipt"
    }

    /// The store's return window, read off the receipt's small print: "returns within 30 days",
    /// "30-day return policy", "refund or exchange within 14 days", or an explicit "return by 12/15/2026"
    /// (counted from the purchase date). Nil when the receipt doesn't say.
    /// "2 YEAR MANUFACTURER WARRANTY", "Warranty: 24 months", "limited warranty 90 days" → months. nil when the paper names no length.
    static func guessWarrantyMonths(_ text: String) -> Int? {
        let t = text.lowercased().replacingOccurrences(of: "\n", with: " ")
        let words = ["one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "ten": 10], n = "(\\d{1,3}|one|two|three|four|five|ten)"
        for p in ["\\b\(n)[\\s-]*(year|yr|month|mo|day)s?\\b[a-z\\s,&'-]{0,40}\\b(?:warranty|guarantee)", "\\b(?:warranty|guarantee)\\b[a-z\\s,:&'-]{0,30}?\\b\(n)[\\s-]*(year|yr|month|mo|day)s?\\b"] {
            guard let re = try? NSRegularExpression(pattern: p), let m = re.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)),
                  let a = Range(m.range(at: 1), in: t), let u = Range(m.range(at: 2), in: t), let v = Int(t[a]) ?? words[String(t[a])] else { continue }
            let months = t[u].hasPrefix("y") ? v * 12 : t[u].hasPrefix("m") ? v : Int((Double(v) / 30).rounded())
            if (1...300).contains(months) { return months }
        }
        return nil
    }
    static func guessReturnDays(_ text: String, purchase: Date?) -> Int? {
        let t = text.lowercased().replacingOccurrences(of: "\n", with: " ")
        let patterns = [
            #"(\d{1,3})[\s-]*day[s]?\s+(?:money[\s-]*back\s+)?(?:return|refund|exchange)"#,
            #"(?:return|refund|exchange)[a-z\s,/&]{0,40}?within\s+(\d{1,3})\s+day"#,
            #"(?:return|refund|exchange)[a-z\s,/&]{0,40}?(\d{1,3})\s+day"#,
        ]
        for p in patterns {
            guard let re = try? NSRegularExpression(pattern: p),
                  let m = re.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)),
                  let r = Range(m.range(at: 1), in: t), let n = Int(t[r]), (1...365).contains(n) else { continue }
            return n
        }
        // "return by / returns accepted until / return deadline: <date>"
        if let re = try? NSRegularExpression(pattern: #"(?:return(?:s)?\s+(?:by|before|until|accepted\s+until)|return\s+deadline:?)\s+(.{4,30})"#),
           let m = re.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)),
           let r = Range(m.range(at: 1), in: t),
           let det = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.date.rawValue),
           let when = det.firstMatch(in: String(t[r]), range: NSRange(location: 0, length: (String(t[r]) as NSString).length))?.date {
            let start = Calendar.current.startOfDay(for: purchase ?? Date())
            let days = Calendar.current.dateComponents([.day], from: start, to: Calendar.current.startOfDay(for: when)).day ?? 0
            if (1...365).contains(days) { return days }
        }
        return nil
    }

    static func guessDate(_ text: String) -> Date? {
        guard let d = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.date.rawValue) else { return nil }
        let r = d.matches(in: text, range: NSRange(text.startIndex..., in: text))
        // Prefer the most recent plausible date that isn't in the future.
        return r.compactMap(\.date).filter { $0 <= Date().addingTimeInterval(86_400) }.max()
    }

    /// The total is the amount on (or nearest) a line that says "total" — but not "subtotal". If none is
    /// labelled, fall back to the largest currency amount on the receipt.
    static func guessTotal(_ lines: [String]) -> String {
        func amounts(_ s: String) -> [String] {
            let pat = #"[$€£]?\s?\d{1,3}(?:[,]\d{3})*(?:\.\d{2})"#
            guard let re = try? NSRegularExpression(pattern: pat) else { return [] }
            return re.matches(in: s, range: NSRange(s.startIndex..., in: s)).compactMap { Range($0.range, in: s).map { String(s[$0]).trimmingCharacters(in: .whitespaces) } }
        }
        for l in lines {
            let low = l.lowercased()
            if low.contains("total"), !low.contains("subtotal"), let a = amounts(l).last { return a }
        }
        let all = lines.flatMap(amounts)
        return all.max { numeric($0) < numeric($1) } ?? ""
    }

    static func guessItems(_ lines: [String]) -> [String] {
        lines.filter { l in
            let low = l.lowercased()
            guard l.filter(\.isLetter).count >= 3 else { return false }
            if ["total", "subtotal", "tax", "change", "cash", "visa", "mastercard", "balance", "receipt", "thank"].contains(where: { low.contains($0) }) { return false }
            return true
        }.prefix(8).map { String($0) }
    }

    private static func numeric(_ s: String) -> Double { Double(s.filter { $0.isNumber || $0 == "." }) ?? 0 }
}

/// Forgiving receipt search. Typos and vague phrasing still land the right receipt — "cosco tv" finds
/// the Costco television. Pure and deterministic so it can be unit-tested and trusted.
enum ReceiptSearch {
    static func rank(_ receipts: [Receipt], query: String) -> [Receipt] {
        let q = normalize(query)
        guard !q.isEmpty else { return receipts.sorted { $0.addedAt > $1.addedAt } }
        // Built imperatively with explicit types — a single map→filter→sorted→map chain over tuples
        // blows up Swift's type-checker.
        var scored: [(receipt: Receipt, s: Double)] = []
        for r in receipts {
            let s = score(query: query, store: r.store, items: r.items, rawText: r.rawText)
            if s >= 0.5 { scored.append((r, s)) }
        }
        scored.sort { $0.s != $1.s ? $0.s > $1.s : $0.receipt.addedAt > $1.receipt.addedAt }
        return scored.map(\.receipt)
    }

    /// 0…1 match of `query` against a receipt. Each query word scores its best fuzzy hit among the
    /// receipt's words, weighted up when it matches the store name or an item rather than buried text.
    /// Little words that shouldn't count toward a match ("the drill" is really just "drill").
    private static let stopwords: Set<String> = ["the", "a", "an", "of", "for", "my", "to", "and", "is", "it", "that", "this", "with", "in", "on"]

    static func score(query: String, store: String, items: [String], rawText: String) -> Double {
        let qTokens = tokens(query).filter { !stopwords.contains($0) }
        guard !qTokens.isEmpty else { return 0 }
        let storeT = Set(tokens(store))
        let itemsT = Set(items.flatMap(tokens))
        let rawT = Set(tokens(rawText))
        var sum = 0.0
        for q in qTokens {
            let best = max(bestSim(q, storeT) * 1.0, bestSim(q, itemsT) * 0.92, bestSim(q, rawT) * 0.85)
            sum += best
        }
        return sum / Double(qTokens.count)
    }

    // MARK: internals

    static func normalize(_ s: String) -> String {
        String(s.lowercased().map { $0.isLetter || $0.isNumber ? $0 : " " })
            .split(separator: " ").joined(separator: " ")
    }
    private static func tokens(_ s: String) -> [String] {
        normalize(s).split(separator: " ").map(String.init).filter { $0.count >= 2 }
    }
    private static func bestSim(_ q: String, _ set: Set<String>) -> Double { set.map { sim(q, $0) }.max() ?? 0 }

    /// Similarity of two words, 0…1. Exact or containment scores high; otherwise an edit-distance ratio,
    /// with weak matches zeroed so unrelated words don't leak in.
    static func sim(_ a: String, _ b: String) -> Double {
        if a == b { return 1 }
        if a.count >= 3, b.contains(a) { return 0.95 }
        if b.count >= 3, a.contains(b) { return 0.9 }
        let d = levenshtein(a, b)
        let ratio = 1 - Double(d) / Double(max(a.count, b.count))
        return ratio >= 0.6 ? ratio : 0
    }

    static func levenshtein(_ a: String, _ b: String) -> Int {
        let x = Array(a), y = Array(b)
        if x.isEmpty { return y.count }; if y.isEmpty { return x.count }
        var prev = Array(0...y.count)
        var cur = [Int](repeating: 0, count: y.count + 1)
        for i in 1...x.count {
            cur[0] = i
            for j in 1...y.count {
                cur[j] = x[i - 1] == y[j - 1] ? prev[j - 1] : min(prev[j - 1], prev[j], cur[j - 1]) + 1
            }
            swap(&prev, &cur)
        }
        return prev[y.count]
    }
}

/// The vault: receipts persisted as JSON plus their image files, all in the app's own container.
@MainActor final class ReceiptStore: ObservableObject {
    @Published private(set) var receipts: [Receipt] = ReceiptStore.load()

    nonisolated private static var dir: URL {
        let d = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("receipts", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }
    nonisolated private static var dbURL: URL { dir.appendingPathComponent("index.json") }
    nonisolated private static func load() -> [Receipt] { (try? SafeList.decode([Receipt].self, from: Data(contentsOf: dbURL))) ?? [] }
    /// What's saved, without making a store (Ask your stuff).
    nonisolated static func saved() -> [Receipt] { load() }
    private func persist() { try? JSONEncoder().encode(receipts).write(to: Self.dbURL) }

    private var thumbs: [UUID: UIImage] = [:]

    func imageURL(_ r: Receipt) -> URL { Self.dir.appendingPathComponent(r.imageFile) }
    /// Full-resolution image — for the detail view and sharing.
    func image(_ r: Receipt) -> UIImage? { UIImage(contentsOfFile: imageURL(r).path) }

    /// A small, cached thumbnail for list rows, so a long list doesn't re-decode full JPEGs every
    /// scroll. Downsampled with ImageIO (never loads the full bitmap into memory).
    func thumbnail(_ r: Receipt) -> UIImage? {
        if let t = thumbs[r.id] { return t }
        let url = imageURL(r) as CFURL
        guard let src = CGImageSourceCreateWithURL(url, nil) else { return nil }
        let opts: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: 160,
        ]
        guard let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary) else { return nil }
        let img = UIImage(cgImage: cg)
        thumbs[r.id] = img
        return img
    }

    func add(image: UIImage, scan: ReceiptScan.Result, warrantyMonths: Int?, returnDays: Int? = nil) -> Receipt {
        let name = "\(UUID().uuidString).jpg"
        if let data = image.jpegData(compressionQuality: 0.8) { try? data.write(to: Self.dir.appendingPathComponent(name)) }
        let r = Receipt(imageFile: name, store: scan.store, purchaseDate: scan.date, total: scan.total,
                        rawText: scan.rawText, items: scan.items, warrantyMonths: warrantyMonths, returnDays: returnDays)
        receipts.insert(r, at: 0); persist()
        if r.warrantyEnds != nil { WarrantyReminders.schedule(r) }
        if r.returnBy != nil { ReturnReminders.schedule(r) }
        return r
    }

    func update(_ r: Receipt) {
        guard let i = receipts.firstIndex(where: { $0.id == r.id }) else { return }
        receipts[i] = r; persist()
        WarrantyReminders.cancel(r); if r.warrantyEnds != nil { WarrantyReminders.schedule(r) }
        ReturnReminders.cancel(r); if r.returnBy != nil { ReturnReminders.schedule(r) }
    }

    func delete(_ r: Receipt) {
        AppBin.keep(.receipt, title: [r.store, r.total].filter { !$0.isEmpty }.joined(separator: " · "), item: r, files: [imageURL(r)])   // the picture moves to Recently deleted
        receipts.removeAll { $0.id == r.id }; thumbs[r.id] = nil; persist()
        WarrantyReminders.cancel(r)
        ReturnReminders.cancel(r)
    }

    /// From Recently deleted: the receipt (its picture is already back) and its reminders.
    func restore(_ r: Receipt) {
        guard !receipts.contains(where: { $0.id == r.id }) else { return }
        receipts.append(r); persist()
        if r.warrantyEnds != nil { WarrantyReminders.schedule(r) }
        if r.returnBy != nil { ReturnReminders.schedule(r) }
    }

    /// Receipts whose return window closes within `days` (and hasn't passed), soonest first.
    /// After the alert settings change: clear every receipt alert and set them again the new way.
    func rescheduleAll() {
        for r in receipts {
            WarrantyReminders.cancel(r); ReturnReminders.cancel(r)
            if r.warrantyEnds != nil { WarrantyReminders.schedule(r) }
            if r.returnBy != nil { ReturnReminders.schedule(r) }
        }
    }

    func returnsClosing(within days: Int) -> [Receipt] {
        receipts.filter { if let d = $0.daysLeftToReturn { return d >= 0 && d <= days } else { return false } }
            .sorted { ($0.daysLeftToReturn ?? 0) < ($1.daysLeftToReturn ?? 0) }
    }

    /// Receipts whose warranty lapses within `days`, soonest first — the home screen's "act now" list.
    func expiring(within days: Int) -> [Receipt] {
        receipts.filter { if let d = $0.daysLeftOnWarranty { return d >= 0 && d <= days } else { return false } }
            .sorted { ($0.daysLeftOnWarranty ?? 0) < ($1.daysLeftOnWarranty ?? 0) }
    }
}

/// Local reminders a week before a warranty lapses — no server, scheduled on the phone. Best-effort:
/// if the user hasn't granted notifications, the in-app "expiring soon" list still covers them.
enum WarrantyReminders {
    /// How the person set their receipt alerts (kept in the app's own settings).
    static var on: Bool { UserDefaults.standard.object(forKey: "warranty.remind") as? Bool ?? true }
    static var leadDays: Int { let v = UserDefaults.standard.integer(forKey: "warranty.lead"); return v > 0 ? v : 7 }
    static let leadChoices = [7, 14, 30]

    /// When the warranty nudge fires: `lead` days before it ends, at 10 am. nil when that's already past.
    static func fireDate(end: Date, lead: Int, now: Date = Date(), cal: Calendar = .current) -> Date? {
        guard let day = cal.date(byAdding: .day, value: -lead, to: end),
              let at = cal.date(bySettingHour: 10, minute: 0, second: 0, of: day), at > now else { return nil }
        return at
    }

    static func body(_ store: String, _ end: Date) -> String { LF("%1$@ — warranty ends %2$@. Tap to find the receipt.", store, end.saidDay) }

    static func schedule(_ r: Receipt) {
        guard on, let end = r.warrantyEnds, let fire = fireDate(end: end, lead: leadDays) else { return }
        let center = UNUserNotificationCenter.current()
        center.requestAuthorization(options: [.alert, .sound]) { granted, _ in
            guard granted else { return }
            let c = UNMutableNotificationContent()
            c.title = L("Warranty ending soon")
            c.body = WarrantyReminders.body(r.store, end)
            c.sound = .default
            c.userInfo = ["open": "warranty"]
            let comps = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: fire)
            let trigger = UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)
            center.add(UNNotificationRequest(identifier: "warranty-\(r.id.uuidString)", content: c, trigger: trigger))
        }
    }
    static func cancel(_ r: Receipt) {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ["warranty-\(r.id.uuidString)"])
    }

    /// Test run: the warranty alert as it will look (for your newest receipt with a warranty, if any), in 5 seconds.
    static func testRun(store: String?, ends: Date?) async {
        let end = ends ?? Calendar.current.date(byAdding: .day, value: leadDays, to: Date()) ?? Date()
        let c = UNMutableNotificationContent()
        c.title = AlertWords.test + L("Warranty ending soon")
        c.body = body(store ?? L("Your receipt"), end)
        c.sound = .default
        c.userInfo = ["open": "warranty"]
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "warranty-test-\(UUID().uuidString)", content: c,
                                                                                trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)))
    }
}

/// "Last chance to return" — two days before the window closes and on the last morning.
enum ReturnReminders {
    static func ids(_ r: Receipt) -> [String] { ["return-\(r.id.uuidString)-2d", "return-\(r.id.uuidString)-0d"] }

    static var on: Bool { UserDefaults.standard.object(forKey: "returns.remind") as? Bool ?? true }

    static func message(_ r: Receipt, by end: Date, lastDay: Bool) -> (title: String, body: String) {
        (L(lastDay ? "Last day to return" : "Return window closing"), LF("%1$@ — return by %2$@. Tap for the receipt.", r.store + (r.total.isEmpty ? "" : " · \(r.total)"), end.saidDay))
    }

    static func schedule(_ r: Receipt) {
        guard on, let end = r.returnBy else { return }
        let center = UNUserNotificationCenter.current()
        center.requestAuthorization(options: [.alert, .sound]) { granted, _ in
            guard granted else { return }
            for (id, back, hour) in [(ids(r)[0], -2, 10), (ids(r)[1], 0, 9)] {
                guard let day = Calendar.current.date(byAdding: .day, value: back, to: end),
                      let fire = Calendar.current.date(bySettingHour: hour, minute: 0, second: 0, of: day), fire > Date() else { continue }
                let c = UNMutableNotificationContent()
                let m = message(r, by: end, lastDay: back == 0); c.title = m.title; c.body = m.body
                c.sound = .default
                c.userInfo = ["open": "warranty"]
                let comps = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: fire)
                center.add(UNNotificationRequest(identifier: id, content: c, trigger: UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)))
            }
        }
    }

    static func cancel(_ r: Receipt) {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ids(r))
    }
}

private extension String {
    /// Tidy an all-caps OCR'd store name into something readable ("COSTCO WHOLESALE" → "Costco Wholesale").
    var capitalizedStore: String {
        let t = trimmingCharacters(in: .whitespaces)
        return t == t.uppercased() ? t.capitalized : t
    }
}

/// Everything a shop or maker asks for when something breaks: what, where, when, how much, how long the warranty
/// has left — then the receipt and a photo of the problem. One PDF to email or show at the counter.
enum ClaimPack {
    static func pdf(_ r: Receipt, receiptImage: UIImage?, problem: UIImage?, note: String, now: Date = Date()) -> Data {
        let page = CGRect(x: 0, y: 0, width: 612, height: 792)
        let df = DateFormatter(); df.dateStyle = .long
        return UIGraphicsPDFRenderer(bounds: page).pdfData { ctx in
            ctx.beginPage()
            let h1: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 26, weight: .bold)]
            let k: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 13, weight: .semibold), .foregroundColor: UIColor.darkGray]
            let v: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 13)]
            ("Warranty claim" as NSString).draw(at: CGPoint(x: 48, y: 56), withAttributes: h1)
            var y: CGFloat = 104
            var rows: [(String, String)] = [("Bought from", r.store)]
            if let d = r.purchaseDate { rows.append(("Date of purchase", df.string(from: d))) }
            if !r.total.isEmpty { rows.append(("Paid", r.total)) }
            if !r.items.isEmpty { rows.append(("Items", r.items.prefix(6).joined(separator: ", "))) }
            if let end = r.warrantyEnds {
                let days = Calendar.current.dateComponents([.day], from: Calendar.current.startOfDay(for: now), to: end).day ?? 0
                rows.append(("Warranty", "\(r.warrantyMonths ?? 0) months, until \(df.string(from: end))" + (days >= 0 ? " — \(days) days left" : " — ended")))
            }
            if let by = r.returnBy { rows.append(("Return by", df.string(from: by))) }
            if !note.trimmingCharacters(in: .whitespaces).isEmpty { rows.append(("What's wrong", note)) }
            rows.append(("Prepared", df.string(from: now)))
            for (key, val) in rows {
                (key as NSString).draw(in: CGRect(x: 48, y: y, width: 150, height: 20), withAttributes: k)
                let h = max(20, (val as NSString).boundingRect(with: CGSize(width: 360, height: 400), options: .usesLineFragmentOrigin, attributes: v, context: nil).height)
                (val as NSString).draw(in: CGRect(x: 200, y: y, width: 360, height: h + 4), withAttributes: v)
                y += h + 10
            }
            for (title, img) in [("Receipt", receiptImage), ("The problem", problem)] {
                guard let img else { continue }
                ctx.beginPage()
                (title as NSString).draw(at: CGPoint(x: 48, y: 40), withAttributes: k)
                let box = CGRect(x: 48, y: 68, width: 516, height: 680)
                let s = min(box.width / img.size.width, box.height / img.size.height)
                img.draw(in: CGRect(x: box.minX, y: box.minY, width: img.size.width * s, height: img.size.height * s))
            }
        }
    }
}

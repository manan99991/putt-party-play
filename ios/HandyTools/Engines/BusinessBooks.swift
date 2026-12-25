import Foundation
import UIKit

/// Business miles (Business tab, 24 Nov): log a drive in a few seconds — where, why, how far — and see this month's
/// and this year's miles with a rough deduction at the IRS standard rate. Hand the log to an accountant as a
/// spreadsheet. Money content is general guidance only: the estimate says so, and the rate is the published one.
enum Mileage {
    enum Purpose: String, Codable, CaseIterable, Identifiable {
        case business, medical, charity
        var id: String { rawValue }
        var title: String {
            switch self {
            case .business: return "Business"
            case .medical: return "Medical"
            case .charity: return "Charity"
            }
        }
    }

    struct Trip: Codable, Equatable, Identifiable {
        var id = UUID()
        var date: Date
        var from: String
        var to: String
        var why: String
        var miles: Double
        var roundTrip: Bool = false
        var purpose: Purpose = .business
        var km: Double?                  // typed in kilometres: kept as typed, so 12 km never comes back as 12.1
        /// The distance that counts: there and back when it's a round trip.
        var counted: Double { Mileage.round1(roundTrip ? miles * 2 : miles) }
        func distance(km inKm: Bool) -> Double { inKm ? Mileage.round1((km ?? miles * Mileage.perMile) * (roundTrip ? 2 : 1)) : counted }
    }

    static let perMile = 1.609344

    /// Kilometres or miles, and a rate of the person's own where the IRS one means nothing (23 Dec: only US miles and US
    /// rates before). Without a rate of their own, kilometres show no estimate rather than a wrong one.
    struct Rule: Equatable {
        var km = false; var own: Double?; var currency = "USD"
        func rate(_ t: Trip) -> Double { own ?? (km ? 0 : Mileage.rate(t.purpose, on: t.date)) }
        var unit: String { km ? "km" : "mi" }
        var money: String { own == nil ? "USD" : currency }
        static func usual(_ region: String? = Locale.current.region?.identifier) -> Bool { !["US", "GB", "LR", "MM"].contains(region ?? "US") }
    }

    /// The years with drives in them, newest first; this year always.
    static func years(_ trips: [Trip], now: Date = Date(), cal: Calendar = .current) -> [Int] {
        Array(Set(trips.map { cal.component(.year, from: $0.date) } + [cal.component(.year, from: now)])).sorted(by: >)
    }

    /// IRS standard mileage rates in dollars a mile, from the day each applies (irs.gov): 2025 business 70¢, medical 21¢;
    /// 2026 business 72.5¢, medical 20.5¢ (IR-2025-128), raised from 1 July 2026 to 76¢ and 23.5¢ (mid-year change for fuel
    /// prices, Internal Revenue Bulletin 2026-29). Charity is 14¢ by law. A date after the newest known uses the newest.
    static let periods: [(from: DateComponents, rates: [Purpose: Double])] = [
        (DateComponents(year: 2025, month: 1, day: 1), [.business: 0.70, .medical: 0.21, .charity: 0.14]),
        (DateComponents(year: 2026, month: 1, day: 1), [.business: 0.725, .medical: 0.205, .charity: 0.14]),
        (DateComponents(year: 2026, month: 7, day: 1), [.business: 0.76, .medical: 0.235, .charity: 0.14]),
    ]
    /// The rate for a drive on `date`.
    static func rate(_ p: Purpose, on date: Date, cal: Calendar = Calendar(identifier: .gregorian)) -> Double {
        let ymd = cal.dateComponents([.year, .month, .day], from: date)
        let key = (ymd.year ?? 0) * 10000 + (ymd.month ?? 0) * 100 + (ymd.day ?? 0)
        let period = periods.last { ($0.from.year! * 10000 + $0.from.month! * 100 + $0.from.day!) <= key } ?? periods[0]
        return period.rates[p] ?? 0
    }
    /// The rate in force at the end of `year` (the newest one we know for that year), and the year it's from.
    static func rate(_ p: Purpose, year: Int) -> (rate: Double, year: Int) {
        let known = periods.map { $0.from.year! }
        let y = known.contains(year) ? year : (known.filter { $0 <= year }.max() ?? known.max()!)
        return (periods.last { $0.from.year! == y }?.rates[p] ?? 0, y)
    }
    /// True when the rate changed during `year` (2026: 1 July), so drives before then are counted at the earlier rate.
    static func changedMidYear(_ year: Int) -> Bool { periods.contains { $0.from.year == year && ($0.from.month ?? 1) > 1 } }

    static func round1(_ v: Double) -> Double { (v * 10).rounded() / 10 }
    static func round2(_ v: Double) -> Double { (v * 100).rounded() / 100 }

    struct Totals: Equatable {
        var miles: [Purpose: Double] = [:]
        var estimate: Double = 0
        var trips = 0
        var total: Double { Mileage.round1(miles.values.reduce(0, +)) }
    }

    /// Miles by purpose and the rough deduction for the trips in a period (a month or a year).
    static func totals(_ trips: [Trip], in period: Calendar.Component, of day: Date, cal: Calendar = .current, rule: Rule = Rule()) -> Totals {
        var t = Totals()
        for trip in trips where cal.isDate(trip.date, equalTo: day, toGranularity: period) {
            t.trips += 1
            t.miles[trip.purpose, default: 0] = round1(t.miles[trip.purpose, default: 0] + trip.distance(km: rule.km))
            t.estimate += trip.distance(km: rule.km) * (rule == Rule() ? rate(trip.purpose, on: trip.date, cal: cal) : rule.rate(trip))
        }
        t.estimate = round2(t.estimate)
        return t
    }

    /// The places and reasons used before, most used first — one tap fills them in again.
    static func usual(_ trips: [Trip], limit: Int = 4) -> [Trip] {
        var seen: [String: (Trip, Int)] = [:]
        for t in trips {
            let k = "\(t.from.lowercased())→\(t.to.lowercased())→\(t.why.lowercased())"
            seen[k] = (seen[k]?.0 ?? t, (seen[k]?.1 ?? 0) + 1)
        }
        return seen.values.sorted { $0.1 != $1.1 ? $0.1 > $1.1 : $0.0.date > $1.0.date }.prefix(limit).map(\.0)
    }

    /// A spreadsheet the accountant can open in Numbers or Excel: one row a trip, then the totals.
    static func csv(_ trips: [Trip], locale: Locale = Locale(identifier: "en_US_POSIX"), rule: Rule = Rule()) -> String {
        func cell(_ s: String) -> String { s.contains(where: { ",\"\n".contains($0) }) ? "\"" + s.replacingOccurrences(of: "\"", with: "\"\"") + "\"" : s }
        let df = DateFormatter(); df.locale = locale; df.dateFormat = "yyyy-MM-dd"
        let sign = rule.money == "USD" ? "$" : rule.money
        var rows = ["Date,From,To,Purpose,Why,Round trip,\(rule.km ? "Kilometres" : "Miles"),Rate (\(sign)/\(rule.km ? "km" : "mile")),Estimate (\(sign))"]
        var miles = 0.0, est = 0.0
        for t in trips.sorted(by: { $0.date < $1.date }) {
            let r = rule.rate(t), far = t.distance(km: rule.km)
            let e = round2(far * r)
            miles += far; est += e
            rows.append([df.string(from: t.date), cell(t.from), cell(t.to), t.purpose.title, cell(t.why), t.roundTrip ? "Yes" : "No",
                         String(format: "%.1f", far), String(format: "%.3f", r), String(format: "%.2f", e)].joined(separator: ","))
        }
        rows.append(["Total", "", "", "", "", "", String(format: "%.1f", round1(miles)), "", String(format: "%.2f", round2(est))].joined(separator: ","))
        return rows.joined(separator: "\n") + "\n"
    }

    /// "Mileage 2026.csv"
    static func fileName(year: Int) -> String { "Mileage \(year).csv" }
}

/// The trips logged on this phone.
@MainActor
final class MileageStore: ObservableObject {
    static let shared = MileageStore()
    @Published private(set) var trips: [Mileage.Trip] = []
    private let file: ListFile

    init(folder: URL? = nil) {
        let base = folder ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Business", isDirectory: true)
        try? FileManager.default.createDirectory(at: base, withIntermediateDirectories: true)
        file = ListFile(base.appendingPathComponent("mileage.json"))
        read(); if file.locked { file.whenUnlocked { [weak self] in self?.catchUp() } }
    }
    private func read() {
        guard let d = file.read(), let was = try? SafeList.decode([Mileage.Trip].self, from: d) else { return }
        trips = ListFile.joined(was, trips)
        trips.sort { $0.date > $1.date }
    }
    /// The phone is unlocked: the list as it really is, with anything added meanwhile.
    private func catchUp() { if file.locked { read(); save() } }
    func add(_ t: Mileage.Trip) { trips.insert(t, at: 0); trips.sort { $0.date > $1.date }; save() }
    func remove(_ id: UUID) {
        if let t = trips.first(where: { $0.id == id }) { AppBin.keep(.trip, title: t.binTitle, item: t) }
        trips.removeAll { $0.id == id }; save()
    }
    func update(_ t: Mileage.Trip) { if let i = trips.firstIndex(where: { $0.id == t.id }) { trips[i] = t; trips.sort { $0.date > $1.date }; save() } }
    func restore(_ t: Mileage.Trip) { if !trips.contains(where: { $0.id == t.id }) { add(t) } }
    private func save() {
        if file.locked { read() }
        file.write(try? JSONEncoder().encode(trips))
    }
    /// The year's log as a spreadsheet file, named for sending.
    func file(year: Int, rule: Mileage.Rule = .init()) -> URL? {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("Business", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let u = dir.appendingPathComponent(Mileage.fileName(year: year))
        let rows = trips.filter { Calendar.current.component(.year, from: $0.date) == year }
        do { try Mileage.csv(rows, rule: rule).write(to: u, atomically: true, encoding: .utf8); return u } catch { return nil }
    }
}

/// Your price list (Business tab, 24 Nov): what you sell or charge, with prices, kept in one place. Send it to a
/// customer as a clean PDF, and pick from it when making an invoice so nothing is typed twice.
enum PriceList {
    struct Item: Codable, Equatable, Identifiable {
        var id = UUID()
        var name: String
        var price: Double
        /// "each", "per hour", "per sq ft" — optional.
        var unit: String = ""
        /// "Repairs", "Drinks": the heading it stands under.
        var group: String? = nil
        var label: String {
            unit.trimmingCharacters(in: .whitespaces).isEmpty ? name : "\(name) (\(unit.trimmingCharacters(in: .whitespaces)))"
        }
    }

    static let units = ["each", "per hour", "per day", "per visit", "per item", "per sq ft", "per m²", "per mile"]

    /// A one-colour price list PDF: your name, the date, every item with its price, and a note.
    static func pdf(_ items: [Item], from: String, currency: String, note: String = "", page: CGSize = Invoice.pageSize(), locale: Locale = .current) -> Data {
        let m: CGFloat = 48
        let ink = UIColor(white: 0.08, alpha: 1), grey = UIColor(white: 0.42, alpha: 1), rule = UIColor(white: 0.86, alpha: 1)
        let accent = UIColor(red: 0.05, green: 0.58, blue: 0.53, alpha: 1)
        func font(_ s: CGFloat, _ w: UIFont.Weight = .regular) -> UIFont { .systemFont(ofSize: s, weight: w) }
        let r = UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: page))
        return r.pdfData { ctx in
            var y: CGFloat = m
            func text(_ s: String, _ x: CGFloat, _ f: UIFont, _ c: UIColor, right: Bool = false, width: CGFloat? = nil) -> CGFloat {
                let a: [NSAttributedString.Key: Any] = [.font: f, .foregroundColor: c]
                let ns = s as NSString
                if right { let w = ns.size(withAttributes: a).width; ns.draw(at: CGPoint(x: x - w, y: y), withAttributes: a); return ceil(f.lineHeight) }
                let wd = width ?? (page.width - x - m)
                let box = ns.boundingRect(with: CGSize(width: wd, height: 2000), options: [.usesLineFragmentOrigin], attributes: a, context: nil)
                ns.draw(with: CGRect(x: x, y: y, width: wd, height: ceil(box.height)), options: [.usesLineFragmentOrigin], attributes: a, context: nil)
                return ceil(box.height)
            }
            ctx.beginPage()
            accent.setFill(); UIRectFill(CGRect(x: m, y: y, width: 36, height: 4)); y += 14
            y += text(L("PRICE LIST"), m, font(26, .bold), ink) + 4
            y += text(Date().formatted(Date.FormatStyle(date: .long, time: .omitted).locale(locale)), m, font(11), grey) + 14
            let who = from.trimmingCharacters(in: .whitespacesAndNewlines)
            if !who.isEmpty { y += text(who, m, font(11.5), ink) + 20 }
            let named = items.filter { !$0.name.trimmingCharacters(in: .whitespaces).isEmpty }
            for g in grouped(named) {
            if !g.name.isEmpty {
                // A heading never stands alone at the foot of a page.
                if y + 60 > page.height - m - 30 { ctx.beginPage(); y = m }
                y += 8; y += text(g.name, m, font(14, .bold), accent, width: page.width - 2 * m) + 8
            }
            for item in g.items {
                let nameW = page.width - 2 * m - 130
                let h = ceil((item.label as NSString).boundingRect(with: CGSize(width: nameW, height: 2000), options: [.usesLineFragmentOrigin], attributes: [.font: font(12.5)], context: nil).height)
                if y + h > page.height - m - 30 { ctx.beginPage(); y = m }
                _ = text(item.label, m, font(12.5), ink, width: nameW)
                _ = text(Invoice.money(item.price, currency: currency, locale: locale), page.width - m, font(12.5, .semibold), ink, right: true)
                y += max(h, 16) + 8
                rule.setFill(); UIRectFill(CGRect(x: m, y: y - 4, width: page.width - 2 * m, height: 0.75))
                y += 4
            }
            }
            let n = note.trimmingCharacters(in: .whitespacesAndNewlines)
            if !n.isEmpty { y += 14; if y > page.height - m - 40 { ctx.beginPage(); y = m }; _ = text(n, m, font(11), grey) }
        }
    }
}

@MainActor
final class PriceListStore: ObservableObject {
    static let shared = PriceListStore()
    @Published private(set) var items: [PriceList.Item] = []
    private let file: ListFile

    init(folder: URL? = nil) {
        let base = folder ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Business", isDirectory: true)
        try? FileManager.default.createDirectory(at: base, withIntermediateDirectories: true)
        file = ListFile(base.appendingPathComponent("pricelist.json"))
        read(); if file.locked { file.whenUnlocked { [weak self] in self?.catchUp() } }
    }
    private func read() {
        guard let d = file.read(), let was = try? SafeList.decode([PriceList.Item].self, from: d) else { return }
        items = ListFile.joined(was, items)
    }
    /// The phone is unlocked: the list as it really is, with anything added meanwhile.
    private func catchUp() { if file.locked { read(); save() } }
    func add(_ i: PriceList.Item) { items.append(i); save() }
    /// Something read off a photo: a known item gets the new price, anything else is added.
    func take(_ f: PriceRead.Found) {
        if let id = PriceRead.match(f, in: items).1, var i = items.first(where: { $0.id == id }) {
            i.price = f.price; if i.unit.isEmpty { i.unit = f.unit }
            update(i)
        } else { add(PriceList.Item(name: f.name.trimmingCharacters(in: .whitespaces), price: f.price, unit: f.unit)) }
    }
    func update(_ i: PriceList.Item) { if let k = items.firstIndex(where: { $0.id == i.id }) { items[k] = i; save() } }
    func remove(_ id: UUID) {
        if let i = items.first(where: { $0.id == id }) { AppBin.keep(.priceItem, title: i.binTitle, item: i) }
        items.removeAll { $0.id == id }; save()
    }
    func restore(_ i: PriceList.Item) { if !items.contains(where: { $0.id == i.id }) { add(i) } }
    /// All prices changed, or put back.
    func replace(_ new: [PriceList.Item]) { items = new; save() }
    /// From a spreadsheet: a known name gets the new price, unit and group, the rest is added.
    func join(_ new: [PriceList.Item]) {
        for n in new {
            if let k = items.firstIndex(where: { $0.name.compare(n.name, options: [.caseInsensitive, .diacriticInsensitive]) == .orderedSame && ($0.unit == n.unit || n.unit.isEmpty || $0.unit.isEmpty) }) {
                items[k].price = n.price; if !n.unit.isEmpty { items[k].unit = n.unit }; if n.group != nil { items[k].group = n.group }
            } else { items.append(n) }
        }
        save()
    }
    func move(from: IndexSet, to: Int) { items.move(fromOffsets: from, toOffset: to); save() }
    private func save() {
        if file.locked { read() }
        file.write(try? JSONEncoder().encode(items))
    }
    func file(from: String, currency: String, note: String) -> URL? {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("Business", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let u = dir.appendingPathComponent("Price list.pdf")
        do { try PriceList.pdf(items, from: from, currency: currency, note: note).write(to: u, options: .atomic); return u } catch { return nil }
    }
}

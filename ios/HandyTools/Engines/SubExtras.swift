import Foundation

/// How often something is paid.
enum PayEvery: String, Codable, CaseIterable {
    case weekly, monthly, quarterly, halfYearly, yearly
    var title: String { switch self { case .weekly: return "Every week"; case .monthly: return "Every month"; case .quarterly: return "Every 3 months"; case .halfYearly: return "Every 6 months"; case .yearly: return "Every year" } }
    var perYear: Double { switch self { case .weekly: return 52; case .monthly: return 12; case .quarterly: return 4; case .halfYearly: return 2; case .yearly: return 1 } }
    func after(_ d: Date, cal: Calendar = .current) -> Date? {
        switch self {
        case .weekly: return cal.date(byAdding: .day, value: 7, to: d)
        case .monthly: return cal.date(byAdding: .month, value: 1, to: d)
        case .quarterly: return cal.date(byAdding: .month, value: 3, to: d)
        case .halfYearly: return cal.date(byAdding: .month, value: 6, to: d)
        case .yearly: return cal.date(byAdding: .year, value: 1, to: d)
        }
    }
    static func before(_ next: Date, _ e: PayEvery, cal: Calendar = .current) -> Date? {
        switch e {
        case .weekly: return cal.date(byAdding: .day, value: -7, to: next)
        case .monthly: return cal.date(byAdding: .month, value: -1, to: next)
        case .quarterly: return cal.date(byAdding: .month, value: -3, to: next)
        case .halfYearly: return cal.date(byAdding: .month, value: -6, to: next)
        case .yearly: return cal.date(byAdding: .year, value: -1, to: next)
        }
    }
    /// From the days it was really charged; nil when they show no rhythm. Pure.
    static func rhythm(_ dates: [Date], cal: Calendar = .current) -> PayEvery? {
        let d = Set(dates.map { cal.startOfDay(for: $0) }).sorted(); guard d.count > 1 else { return nil }
        let gaps = zip(d, d.dropFirst()).map { cal.dateComponents([.day], from: $0, to: $1).day ?? 0 }.sorted(), mid = gaps[gaps.count / 2]
        guard gaps.allSatisfy({ abs($0 - mid) <= max(4, mid / 8) }) else { return nil }
        switch mid { case 6...8: return .weekly; case 26...35: return .monthly; case 82...100: return .quarterly; case 170...195: return .halfYearly; case 350...380: return .yearly; default: return nil }
    }
}

extension SubFinder {
    /// "$" on a phone in Canada is Canadian; a sign that names one currency is that currency. nil when nothing is printed.
    static func currency(in line: String, local: String = Locale.current.currency?.identifier ?? "USD") -> String? {
        let up = line.uppercased()
        for c in ["USD", "EUR", "GBP", "INR", "CAD", "AUD", "NZD", "JPY", "CNY", "BRL", "MXN", "CHF", "SGD", "ZAR", "AED", "SEK", "NOK", "DKK", "PLN", "CZK", "HUF", "TRY", "KRW", "HKD"] where up.range(of: "\\b\(c)\\b", options: .regularExpression) != nil { return c }
        for (s, c) in [("R$", "BRL"), ("A$", "AUD"), ("C$", "CAD"), ("US$", "USD"), ("HK$", "HKD"), ("S$", "SGD"), ("€", "EUR"), ("£", "GBP"), ("₹", "INR"), ("₩", "KRW"), ("₺", "TRY"), ("₽", "RUB")] where line.contains(s) { return c }
        if line.contains("¥") { return local == "CNY" ? "CNY" : "JPY" }
        if line.contains("$") { return ["USD", "CAD", "AUD", "NZD", "MXN", "SGD", "HKD"].contains(local) ? local : "USD" }
        return nil
    }
    static func money(_ v: Double, _ code: String?) -> String { code.map { v.formatted(.currency(code: $0)) } ?? money(v) }

    /// What the whole list costs, a line for each currency, the largest first.
    static func totals(_ subs: [Sub]) -> [(currency: String?, year: Double)] {
        let local = Locale.current.currency?.identifier
        return Dictionary(grouping: subs) { $0.currency ?? local }.map { ($0.key, $0.value.reduce(0) { $0 + $1.perYear }) }.sorted { $0.1 > $1.1 }
    }

    /// A new check joined with the list: what was typed in by hand stays, what was corrected stays corrected, new prices are taken over
    /// and a rise is remembered.
    static func joined(_ old: [Sub], with new: [Sub]) -> [Sub] {
        var out = old
        for n in new {
            guard let i = out.firstIndex(where: { $0.name.caseInsensitiveCompare(n.name) == .orderedSame }) else { out.append(n); continue }
            var o = out[i]
            // An older statement checked later changes nothing.
            if let a = o.lastCharged, let b = n.lastCharged, b < a { continue }
            if n.amount != o.amount, n.lastCharged != nil { o.was = o.amount; o.amount = n.amount } else if let w = n.was { o.was = w }
            o.lastCharged = n.lastCharged ?? o.lastCharged; o.currency = n.currency ?? o.currency; o.times = max(o.times, n.times); if o.byHand != true { o.every = n.every ?? o.every; o.yearly = n.yearly }
            out[i] = o
        }
        return out.sorted { $0.perYear > $1.perYear }
    }
    static func text(_ subs: [Sub]) -> String {
        ([L("Subscriptions")] + subs.map { "• \($0.name): \(money($0.amount, $0.currency)) · \(L($0.rate.title))" + ($0.next().map { " · " + $0.formatted(date: .abbreviated, time: .omitted) } ?? "") }
            + totals(subs).map { "\(L("Total")): \(money($0.year, $0.currency)) \(L("a year"))" }).joined(separator: "\n")
    }
}

/// The subscriptions on this phone.
@MainActor final class SubStore: ObservableObject {
    static let shared = SubStore()
    struct Saved: Codable { var subs: [SubFinder.Sub]; var at: Date }
    private static let key = "subfinder.last"
    private let place: UserDefaults
    @Published private(set) var subs: [SubFinder.Sub]?
    @Published private(set) var at: Date?
    init(_ place: UserDefaults = .standard) {
        self.place = place
        if let d = place.data(forKey: Self.key), let s = try? JSONDecoder().decode(Saved.self, from: d) { subs = s.subs; at = s.at }
    }
    private func keep(_ s: [SubFinder.Sub], at when: Date?) {
        subs = s; at = when ?? at
        if let d = try? JSONEncoder().encode(Saved(subs: s, at: at ?? Date())) { place.set(d, forKey: Self.key) }
    }
    func take(_ found: [SubFinder.Sub]) { keep(SubFinder.joined(subs ?? [], with: found), at: found.isEmpty ? nil : Date()) }
    func put(_ s: SubFinder.Sub, for was: String? = nil) {
        var all = subs ?? []
        if let i = all.firstIndex(where: { $0.name == (was ?? s.name) }) { all[i] = s } else { all.append(s) }
        keep(all.sorted { $0.perYear > $1.perYear }, at: nil)
    }
    func remove(_ s: SubFinder.Sub) { AppBin.keep(.subscription, title: s.name, item: s); keep((subs ?? []).filter { $0.name != s.name }, at: nil) }
}

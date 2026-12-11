import Foundation

/// Split the Bill (11 Dec): a receipt's items, who had what, and what each person owes. Shared items split evenly
/// between the people on them; tax and tip are shared in proportion to what each person had (the fair way, and what
/// most people expect); the shares always add up to the bill to the cent.
enum BillSplit {
    /// `who[i]` is the set of people (indexes) on item i. An item nobody is on is shared by everyone.
    static func shares(items: [Double], who: [Set<Int>], people: Int, tax: Double, tip: Double) -> [Double] {
        guard people > 0 else { return [] }
        var sub = [Double](repeating: 0, count: people)
        for (i, amt) in items.enumerated() {
            let on = (i < who.count ? who[i] : []).filter { $0 >= 0 && $0 < people }
            let list = on.isEmpty ? Set(0..<people) : on
            for p in list { sub[p] += amt / Double(list.count) }
        }
        let itemsTotal = sub.reduce(0, +)
        let extra = tax + tip
        var raw = sub.map { s in s + (itemsTotal > 0 ? extra * s / itemsTotal : extra / Double(people)) }
        // Round to cents and hand the leftover pennies to the largest remainders, so it adds up exactly.
        let total = ((items.reduce(0, +) + extra) * 100).rounded()
        var cents = raw.map { ($0 * 100).rounded(.down) }
        var left = Int(total - cents.reduce(0, +))
        let order = raw.indices.sorted { (raw[$0] * 100 - cents[$0]) > (raw[$1] * 100 - cents[$1]) }
        var k = 0
        while left > 0, !order.isEmpty { cents[order[k % order.count]] += 1; left -= 1; k += 1 }
        raw = cents.map { $0 / 100 }
        return raw
    }

    /// The message to send someone: their items and what they owe.
    static func message(name: String, owes: Double, items: [String], place: String) -> String {
        let what = items.isEmpty ? "" : " (" + items.prefix(4).joined(separator: ", ") + (items.count > 4 ? "…" : "") + ")"
        return String(format: L("Hi %@, your share%@ is %@."), name, place.isEmpty ? "" : " " + L("at") + " " + place, SubFinder.money(owes)) + what
    }
}

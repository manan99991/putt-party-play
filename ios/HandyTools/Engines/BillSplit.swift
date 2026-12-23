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

    /// What the receipt charged beyond its items, tax and tip: a discount (below zero) or a service charge. 21 Dec: a
    /// discount line was dropped, so everyone together paid more than the bill. 0 when it adds up, when the receipt shows no
    /// total, or when the gap is so big that an item was probably misread (then `looksIncomplete`).
    static func adjustment(items: [Double], tax: Double, tip: Double, total: Double?) -> Double {
        let g = unlisted(items: items, tax: tax, tip: tip, total: total)
        return abs(g) <= 0.4 * items.reduce(0, +) ? g : 0
    }
    /// True when the items read can't be the whole bill.
    static func looksIncomplete(items: [Double], tax: Double, tip: Double, total: Double?) -> Bool {
        let g = unlisted(items: items, tax: tax, tip: tip, total: total)
        return g != 0 && adjustment(items: items, tax: tax, tip: tip, total: total) == 0
    }
    private static func unlisted(items: [Double], tax: Double, tip: Double, total: Double?) -> Double {
        guard let total, total > 0, !items.isEmpty else { return 0 }
        let g = ((total - items.reduce(0, +) - tax - tip) * 100).rounded() / 100
        // Some receipts print the total before a tip that is written in by hand.
        return abs(g) < 0.02 || (tip > 0 && abs(g + tip) < 0.02) ? 0 : g
    }

    /// The whole split in one message for the group chat.
    static func group(people: [String], shares: [Double], place: String) -> String {
        let head = place.isEmpty ? L("The bill, split:") : String(format: L("The bill at %@, split:"), place)
        return ([head] + zip(people, shares).map { "\($0): \(SubFinder.money($1))" } + ["\(L("Total")): \(SubFinder.money(shares.reduce(0, +)))"]).joined(separator: "\n")
    }

    /// One person taken off the table: their things are shared by who's left on them, and everyone after moves up a place.
    static func without(_ person: Int, _ who: [Set<Int>]) -> [Set<Int>] {
        who.map { Set($0.filter { $0 != person }.map { $0 > person ? $0 - 1 : $0 }) }
    }

    /// The message to send someone: their items and what they owe.
    static func message(name: String, owes: Double, items: [String], place: String) -> String {
        let what = items.isEmpty ? "" : " (" + items.prefix(4).joined(separator: ", ") + (items.count > 4 ? "…" : "") + ")"
        return String(format: L("Hi %@, your share%@ is %@."), name, place.isEmpty ? "" : " " + L("at") + " " + place, SubFinder.money(owes)) + what
    }
}

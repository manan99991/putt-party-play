import Foundation

/// Quick Sort for the Cleaner (11 Dec, from the photo-tidy apps people love): one photo at a time, swipe right to
/// keep, left to put it in the "to delete" pile, Undo any time. Nothing is deleted until the end, and then only
/// through iOS's own "Delete N items?" sheet, into Recently Deleted for 30 days. Pure, so it's unit-tested.
struct QuickSort: Equatable {
    struct Card: Equatable, Identifiable { let id: String; let bytes: Int64 }

    private(set) var cards: [Card]
    private(set) var position = 0
    private(set) var pile: [String] = []          // to delete, in the order chosen
    private var history: [(id: String, deleted: Bool)] = []

    init(_ cards: [Card]) { self.cards = cards }

    var current: Card? { cards.indices.contains(position) ? cards[position] : nil }
    var done: Bool { position >= cards.count }
    var pileBytes: Int64 { cards.filter { pile.contains($0.id) }.reduce(0) { $0 + $1.bytes } }

    mutating func keep() { guard let c = current else { return }; history.append((c.id, false)); position += 1 }
    mutating func delete() { guard let c = current else { return }; history.append((c.id, true)); pile.append(c.id); position += 1 }
    mutating func undo() {
        guard let last = history.popLast() else { return }
        if last.deleted { pile.removeAll { $0 == last.id } }
        position = max(0, position - 1)
    }
    /// Take one back out of the pile from the review screen.
    mutating func restore(_ id: String) { pile.removeAll { $0 == id } }
    mutating func restoreAll() { pile.removeAll() }

    static func == (a: QuickSort, b: QuickSort) -> Bool { a.cards == b.cards && a.position == b.position && a.pile == b.pile }

    /// "Free 1 GB": the biggest items first, just enough of them to reach the goal (or all if there isn't enough).
    static func goal(_ items: [Card], bytes target: Int64) -> [Card] {
        var out: [Card] = [], sum: Int64 = 0
        for c in items.sorted(by: { $0.bytes > $1.bytes }) { if sum >= target { break }; out.append(c); sum += c.bytes }
        return out
    }
}

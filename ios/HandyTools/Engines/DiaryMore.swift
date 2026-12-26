import Foundation

extension DayDiary {
    /// How good, or how hard: asked after the one tap, never instead of it.
    static func shade(_ mood: Mood, strong: Bool) -> Int { mood == .good ? (strong ? 5 : 4) : (strong ? 1 : 2) }
    static func words(_ d: Day) -> String {
        switch d.level { case 5: return "A great day"; case 1: return "A very hard day"; default: return d.mood == .good ? "A good day" : "A hard day" }
    }
    static let doings = ["Family", "Friends", "Work", "Exercise", "Outdoors", "Rest", "Slept well", "Good food", "Music", "Reading", "Travel", "Chores"]

    /// Something that was there on many more good days than usual, or many fewer. Counted, not explained: it says what went together, never why.
    struct Together: Equatable { let what: String; let days: Int; let good: Int; let usual: Int }     // good, usual: percent
    static func together(_ days: [Day], least: Int = 4) -> [Together] {
        guard days.count >= 10 else { return [] }
        func pct(_ d: [Day]) -> Int { d.isEmpty ? 0 : Int((Double(d.filter { $0.mood == .good }.count) / Double(d.count) * 100).rounded()) }
        var out: [Together] = []
        for w in Set(days.flatMap { $0.did ?? [] }) {
            let with = days.filter { $0.did?.contains(w) == true }, without = days.filter { $0.did?.contains(w) != true }
            guard with.count >= least, without.count >= least else { continue }
            let t = Together(what: w, days: with.count, good: pct(with), usual: pct(without))
            if abs(t.good - t.usual) >= 20 { out.append(t) }
        }
        return out.sorted { abs($0.good - $0.usual) != abs($1.good - $1.usual) ? abs($0.good - $0.usual) > abs($1.good - $1.usual) : $0.what < $1.what }
    }

    /// The whole diary as text to keep or print, oldest first.
    static func text(_ days: [Day], cal: Calendar = .current) -> String {
        days.sorted { $0.key < $1.key }.map { d in
            var s = (parseKey(d.key, cal: cal)?.formatted(date: .complete, time: .omitted) ?? d.key) + "\n" + L(words(d))
            if let w = d.did, !w.isEmpty { s += "\n" + w.map { L($0) }.joined(separator: ", ") }
            for n in d.notes { s += "\n" + n.at.formatted(date: .omitted, time: .shortened) + "  " + (n.transcript ?? L("Voice note")) }
            return s
        }.joined(separator: "\n\n") + "\n"
    }
}

extension DiaryStore {
    /// More about a day that's already in: how strong it was, what was done. nil when it can't be opened or written right now.
    @discardableResult func change(_ key: String, _ how: (inout DayDiary.Day) -> Void) -> DayDiary.Day? {
        guard var d = day(key) else { return nil }
        how(&d); d.updated = Date(); update(d)
        return day(key) == d ? d : nil
    }
}

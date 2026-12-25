import Foundation

/// "Tell me when…" for a number: above a value, below it, or whenever it changes. Used by tools you build
/// (the number in a tool's result) and by Price Watch (a number on a web page). Pure and unit-tested; it lives
/// on its own so the share-sheet extension, which also loads saved tools, can read it.
struct NumberWatch: Codable, Equatable {
    enum Condition: String, Codable, CaseIterable, Identifiable {
        case above, below, changes
        var id: String { rawValue }
        var label: String {
            switch self {
            case .above: "goes above"
            case .below: "drops below"
            case .changes: "changes at all"
            }
        }
    }
    var condition: Condition = .below
    var value: Double = 0
    /// Words printed next to the number ("Total", "Price", "Balance") — picks the right one when there are several.
    var near: String = ""

    func sentence(unit: String = "") -> String {
        condition == .changes ? "when the number changes" : "when it \(condition.label) \(unit)\(NumberReader.plain(value))"
    }
}

/// What a watch remembers between checks, so it tells you once per crossing — not every time it looks.
struct WatchMemory: Codable, Equatable {
    var last: Double?
    var armed = true
    var fired: Date?
}

enum NumberReader {
    /// "1,299.99" / "1.299,99" / "$45" / "€ 12,50" / "-3.2" / "₹1,29,999" / "1 299,99 €" → a number. Nil when there's none.
    /// 22 Dec: "4,5" was 45, "€1.299" was 1.30, and digits of other scripts weren't read.
    static func number(_ raw: String) -> Double? {
        var s = String(raw.compactMap { c -> Character? in
            if let n = c.wholeNumberValue, n < 10 { return Character(String(n)) }
            return ".,-".contains(c) ? c : nil
        })
        while let l = s.last, ".,-".contains(l) { s.removeLast() }
        guard s.contains(where: \.isNumber) else { return nil }
        let dots = s.filter { $0 == "." }.count, commas = s.filter { $0 == "," }.count
        func tail(_ mark: Character) -> Int { s.lastIndex(of: mark).map { s.distance(from: $0, to: s.endIndex) - 1 } ?? 0 }
        if dots > 0, commas > 0 {
            // Whichever comes last is the decimal mark.
            if s.lastIndex(of: ",")! > s.lastIndex(of: ".")! { s = s.replacingOccurrences(of: ".", with: "").replacingOccurrences(of: ",", with: ".") }
            else { s = s.replacingOccurrences(of: ",", with: "") }
        } else if commas > 0 {
            // "12,50" and "4,5" are decimals; "1,299" and "1,29,999" are thousands.
            s = commas > 1 || tail(",") == 3 ? s.replacingOccurrences(of: ",", with: "") : s.replacingOccurrences(of: ",", with: ".")
        } else if dots > 1 || (dots == 1 && tail(".") == 3 && (s.count > 5 || raw.contains("€"))) {
            s = s.replacingOccurrences(of: ".", with: "")        // "1.299.000" thousands, and "€1.299": euro prices never have three decimals
        }
        return Double(s)
    }

    private static let pattern = try! NSRegularExpression(
        // (?!\d) stops "$3499.99" being read as "$349" (the grouped form must end where the digits do). Before it: Indian groups
        // ("1,29,999"), and groups parted by a no-break space, an apostrophe, or a plain space when a € follows ("1 299,99 €").
        pattern: #"(?:[$€£₹¥]\s?)?-?\d{1,2}(?:,\d{2})+,\d{3}(?:\.\d{1,2})?(?!\d)(?:\s?[$€£₹¥])?|(?:[$€£₹¥]\s?)?-?\d{1,3}(?:[\u00A0\u202F\u2009'’]\d{3})+(?:[.,]\d{1,2})?(?!\d)(?:\s?[$€£₹¥])?|(?<!\d)(?<!\d )\d{1,3}(?: \d{3})+(?:,\d{1,2})?\s?€|(?:[$€£₹¥]\s?)?-?\d{1,3}(?:[,.]\d{3})*(?:[.,]\d{1,2})?(?!\d)(?:\s?[$€£₹¥])?|(?:[$€£₹¥]\s?)?-?\d+(?:[.,]\d+)?"#)

    struct Found: Equatable { let value: Double; let money: Bool; let offset: Int }

    static func all(in text: String) -> [Found] {
        let ns = text as NSString
        return pattern.matches(in: text, range: NSRange(location: 0, length: ns.length)).compactMap { m in
            let s = ns.substring(with: m.range).trimmingCharacters(in: .whitespaces)
            guard let v = number(s) else { return nil }
            return Found(value: v, money: s.contains { "$€£₹¥".contains($0) }, offset: m.range.location)
        }
    }

    /// The number a person means: the one right after the words they gave ("Total"); otherwise the first amount
    /// of money; otherwise the first number.
    static func pick(in text: String, near hint: String) -> Double? {
        let found = all(in: text)
        guard !found.isEmpty else { return nil }
        let h = hint.trimmingCharacters(in: .whitespaces)
        if !h.isEmpty, let r = wholeWord(h, in: text) {
            let utf16At = NSRange(r, in: text).upperBound
            if let after = found.first(where: { $0.offset >= utf16At && $0.offset - utf16At < 120 }) { return after.value }
            if let before = found.last(where: { $0.offset < utf16At }) { return before.value }
        }
        return (found.first { $0.money } ?? found[0]).value
    }

    /// The hint as a word on its own ("Total", not the end of "Subtotal"); the first loose match if there's none.
    static func wholeWord(_ h: String, in text: String) -> Range<String.Index>? {
        var from = text.startIndex, loose: Range<String.Index>?
        while let r = text.range(of: h, options: [.caseInsensitive, .diacriticInsensitive], range: from..<text.endIndex) {
            if loose == nil { loose = r }
            let before = r.lowerBound == text.startIndex ? nil : text[text.index(before: r.lowerBound)]
            let after = r.upperBound == text.endIndex ? nil : text[r.upperBound]
            if !(before?.isLetter ?? false), !(after?.isLetter ?? false) { return r }
            from = r.upperBound
        }
        return loose
    }

    static func plain(_ v: Double) -> String {
        v == v.rounded() && abs(v) < 1e15 ? String(Int(v)) : String(format: "%.2f", v)   // a 20-digit number on a page is no price, and Int can't hold it
    }

    /// Should the watch speak up for this reading? Once per crossing: it re-arms only after the number goes back.
    static func evaluate(_ w: NumberWatch, value: Double, memory m: inout WatchMemory, now: Date = Date()) -> Bool {
        defer { m.last = value }
        switch w.condition {
        case .changes:
            guard let last = m.last else { return false }          // the first look only learns the number
            if abs(last - value) > 0.0001 { m.fired = now; return true }
            return false
        case .above, .below:
            let hit = w.condition == .above ? value > w.value : value < w.value
            if !hit { m.armed = true; return false }
            guard m.armed else { return false }
            m.armed = false; m.fired = now
            return true
        }
    }

    static func message(_ w: NumberWatch, value: Double, previous: Double?, what: String) -> String {
        let v = plain(value)
        switch w.condition {
        case .above: return String(format: L("%1$@ is %2$@, above your %3$@."), what, v, plain(w.value))
        case .below: return String(format: L("%1$@ is %2$@, below your %3$@."), what, v, plain(w.value))
        case .changes: return previous.map { String(format: L("%1$@ changed from %2$@ to %3$@."), what, plain($0), v) } ?? "\(what): \(v)"
        }
    }
}

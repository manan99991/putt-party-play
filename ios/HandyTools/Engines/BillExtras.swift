import UIKit

/// The money and the rhythm of bills (24 Dec). "1.234,56 €", "R$ 89,90" and "CHF 40" count as what they are, a month's total keeps each currency
/// apart, and a bill that comes back every month puts the next one in the list when this one is paid.
enum BillMoney {
    private static let signs = #"(?:R\$|A\$|C\$|US\$|HK\$|S\$|MX\$|[$£€₹¥₩₽₺₴₫₦₱₪฿]|\b(?:USD|EUR|GBP|INR|CHF|AUD|CAD|NZD|JPY|CNY|RMB|BRL|MXN|ZAR|SEK|NOK|DKK|PLN|CZK|HUF|TRY|AED|SGD|HKD|THB|KRW|Rs\.?|kr|zł|Kč|Ft)(?![A-Za-z]))"#
    private static let number = #"\d{1,3}(?:[.,]\d{2,3}|['’\x{00A0}\x{202F}]\d{3}| \d{3}(?=[ .,]\d))+(?:[.,]\d{2})?(?!\d)|\d+(?:[.,]\d{2})?"#
    static let pattern = "\(signs)\\s?(?:\(number))|(?:\(number))\\s?\(signs)"

    /// The sign or code as printed, and the number.
    static func split(_ text: String) -> (sign: String, value: Double)? {
        let digits = text.replacingOccurrences(of: #"(?<=\d)[ '’\x{00A0}\x{202F}](?=\d{3})"#, with: "", options: .regularExpression)
        guard let n = digits.range(of: #"\d[\d.,]*"#, options: .regularExpression) else { return nil }
        let raw = String(digits[n]).trimmingCharacters(in: CharacterSet(charactersIn: ".,"))
        // Money has two digits after its mark or none: "1.200" is twelve hundred everywhere.
        let v: Double?
        if let last = raw.lastIndex(where: { ".,".contains($0) }) {
            let tail = raw[raw.index(after: last)...]
            v = tail.count == 3 || tail.isEmpty ? Double(raw.filter(\.isNumber)) : Double(raw[..<last].filter(\.isNumber) + "." + tail)
        } else { v = Double(raw) }
        guard let v else { return nil }
        let sign = (String(digits[..<n.lowerBound]) + " " + String(digits[n.upperBound...])).trimmingCharacters(in: .whitespacesAndNewlines)
        return (sign.range(of: signs, options: .regularExpression).map { String(sign[$0]) } ?? "", v)
    }

    /// Every amount printed with a currency, as printed.
    static func all(in text: String) -> [String] {
        guard let re = try? NSRegularExpression(pattern: pattern) else { return [] }
        return re.matches(in: text, range: NSRange(text.startIndex..., in: text)).compactMap { Range($0.range, in: text).map { String(text[$0]).trimmingCharacters(in: .whitespaces) } }
    }

    /// "€1.234,56 + $40.00", the biggest first; nothing is ever added across currencies.
    static func total(_ amounts: [String]) -> String {
        var by: [String: Double] = [:], shown: [String: String] = [:]
        for a in amounts { guard let (s, v) = split(a), v > 0 else { continue }; by[s, default: 0] += v; if shown[s] == nil { shown[s] = a } }
        return by.sorted { $0.value > $1.value }.map { s, v in
            // Written the way the bill writes it: the sign before or after, a comma or a point.
            let like = shown[s] ?? "", comma = like.range(of: #",\d{2}(?!\d)"#, options: .regularExpression) != nil
            let f = NumberFormatter(); f.numberStyle = .decimal; f.minimumFractionDigits = v == v.rounded() && like.range(of: #"[.,]\d{2}(?!\d)"#, options: .regularExpression) == nil ? 0 : 2; f.maximumFractionDigits = 2
            f.decimalSeparator = comma ? "," : "."; f.groupingSeparator = comma ? "." : ","
            let n = f.string(from: NSNumber(value: v)) ?? "\(v)", after = like.first?.isNumber == true
            let gap = s.count > 1 || after ? " " : ""
            return s.isEmpty ? n : after ? n + gap + s : s + gap + n
        }.joined(separator: " + ")
    }
}

extension SortedLetters {
    enum Repeats: String, Codable, CaseIterable {
        case weekly, monthly, quarterly, yearly
        var title: String { ["Every week", "Every month", "Every 3 months", "Every year"][Self.allCases.firstIndex(of: self)!] }
        /// The next date. A bill of the 31st stays at the month's end and goes back to the 31st: `day` is the day it really falls on.
        func next(after d: Date, day: Int, cal: Calendar = .current) -> Date? {
            if self == .weekly { return cal.date(byAdding: .day, value: 7, to: d) }
            let months = [Repeats.monthly: 1, .quarterly: 3, .yearly: 12][self] ?? 1
            guard let first = cal.date(from: cal.dateComponents([.year, .month], from: d)), let month = cal.date(byAdding: .month, value: months, to: first),
                  let n = cal.range(of: .day, in: .month, for: month)?.count else { return nil }
            return cal.date(byAdding: .day, value: min(day, n) - 1, to: month)
        }
    }

    /// The letter says itself that it comes back.
    static func rhythm(in text: String) -> Repeats? {
        func has(_ p: String) -> Bool { text.range(of: p, options: [.regularExpression, .caseInsensitive]) != nil }
        if has(#"\b(quarterly|every (3|three) months|per quarter|trimestral|trimestriel|trimestrale|vierteljährlich)\b"#) { return .quarterly }
        if has(#"\b(annual (fee|bill|premium|membership)|yearly|per year|once a year|every year|jährlich|anual|annuel|annuale)\b"#) { return .yearly }
        if has(#"\b(monthly (bill|statement|payment|instal\w*|rent|premium|fee|charge)|every month|per month|each month|billing period|mensual|mensuel|mensile|mensal|monatlich)\b"#) { return .monthly }
        return nil
    }

    /// The next one of a bill that comes back, when this one is dealt with. Nil when it doesn't, or when the next is there already.
    static func following(_ i: Item, in all: [Item], cal: Calendar = .current) -> Item? {
        guard let r = i.repeats, let due = i.due, let d = r.next(after: due, day: i.day ?? cal.component(.day, from: due), cal: cal),
              !all.contains(where: { $0.series == i.series && $0.id != i.id && ($0.due ?? .distantPast) > due }) else { return nil }
        var n = i; n.id = UUID(); n.due = d; n.done = false; n.added = Date(); n.day = i.day ?? cal.component(.day, from: due); n.page = nil
        return n
    }

    // MARK: the page itself

    static var folder: URL {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Letters", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.complete])
        return d
    }
    /// The pages of a letter as one PDF, kept with it on this phone. Its name, or nil when it couldn't be written.
    static func keepPages(_ pages: [UIImage]) -> String? {
        guard !pages.isEmpty else { return nil }
        var o = DocEngine.PDFOptions(); o.searchable = false; o.maxWidth = 2200
        let name = "\(UUID().uuidString).pdf"
        guard let d = DocEngine.pdf(images: pages, ocr: pages.map { _ in nil }, options: o), (try? d.write(to: folder.appendingPathComponent(name), options: [.atomic, .completeFileProtection])) != nil else { return nil }
        return name
    }
}

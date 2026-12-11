import Foundation

/// The arithmetic in a decision, done exactly from the person's own numbers (10 Dec, on Manan's iPhone: "used Civic for
/// 14000 or lease a new one for 299 a month" came back with the 14,000 car as the "lower upfront cost" and no totals).
/// The on-phone model is never asked to add up; this does, and the answer shows it as "The numbers".
enum ThinkNumbers {
    struct Amount: Equatable { let value: Double; let monthly: Bool }

    /// Every amount written, and whether it's per month. Miles, years, percentages and the like are not money.
    static func amounts(in text: String) -> [Amount] {
        let pattern = #"(?i)(?:[$£€₹]\s?)?(\d{1,3}(?:,\d{3})+|\d+)(?:\.(\d{1,2}))?\s*(k\b)?(\s*(?:dollars|bucks|usd|pounds|euros|rupees))?(\s*(?:(?:a|per|each|/)\s*(?:month|mo)\b|monthly|a month\b))?(\s*(?:miles?|mi\b|km\b|kms?\b|%|percent|years?|yrs?|months?|weeks?|days?|hours?|hrs?|minutes?|mins?|people|kids|times|x\b))?"#
        guard let re = try? NSRegularExpression(pattern: pattern) else { return [] }
        let ns = text as NSString
        var out: [Amount] = []
        for m in re.matches(in: text, range: NSRange(location: 0, length: ns.length)) {
            func part(_ i: Int) -> String? { m.range(at: i).location == NSNotFound ? nil : ns.substring(with: m.range(at: i)) }
            if part(6) != nil { continue }                                   // 15000 miles, 3 years, 20%
            guard var v = Double((part(1) ?? "").replacingOccurrences(of: ",", with: "")) else { continue }
            if let c = part(2), let cents = Double("0." + c) { v += cents }
            if part(3) != nil { v *= 1000 }                                  // 14k
            let monthly = part(5) != nil
            let marked = ns.substring(with: m.range).contains(where: { "$£€₹".contains($0) }) || part(4) != nil
            // A bare small number with nothing saying it's money ("2 options", "1 car") isn't a price.
            if !monthly && !marked && v < 100 { continue }
            out.append(Amount(value: v, monthly: monthly))
        }
        return out
    }

    /// "The numbers": a monthly cost against a one-off price — when they meet, and the totals over 3 and 5 years.
    /// Nil when the words don't hold exactly that comparison.
    static func compare(_ text: String) -> [String]? {
        // A price paid over time (a mortgage, a loan, money down) isn't paid up front: these sums would mislead.
        if text.range(of: #"(?i)\b(mortgage|loan|financ\w*|down ?payment|\d+\s?% down|deposit|interest|apr)\b"#, options: .regularExpression) != nil { return nil }
        let a = amounts(in: text)
        let monthly = a.filter(\.monthly), once = a.filter { !$0.monthly }
        guard monthly.count == 1, let m = monthly.first?.value, m > 0, let price = once.map(\.value).max(), price > m * 2 else { return nil }
        let sym = text.first(where: { "$£€₹".contains($0) }).map(String.init) ?? ""
        func money(_ v: Double) -> String {
            let f = NumberFormatter(); f.numberStyle = .decimal; f.maximumFractionDigits = v.rounded() == v ? 0 : 2; f.minimumFractionDigits = 0
            return sym + (f.string(from: NSNumber(value: v)) ?? String(Int(v)))
        }
        let months = price / m
        let years = months / 12
        let yearsText = years < 1 ? "" : String(format: " (about %.1f years)", years)
        var lines = ["\(money(m)) a month adds up to \(money(price)) after about \(Int(months.rounded())) months\(yearsText)."]
        lines.append("Over 3 years \(money(m)) a month is \(money(m * 36)); over 5 years, \(money(m * 60)).")
        lines.append("\(money(price)) is paid up front; \(money(m)) a month starts smaller and keeps going.")
        if let miles = yearlyMiles(text), miles > 12000, text.range(of: #"(?i)\blease"#, options: .regularExpression) != nil {
            let f = NumberFormatter(); f.numberStyle = .decimal
            lines.append("Many leases allow 10,000–12,000 miles a year; at \(f.string(from: NSNumber(value: miles)) ?? "\(miles)") you'd likely pay for extra miles — ask for the cap before signing.")
        }
        return lines
    }

    /// "15000 miles a year", "15k miles per year", "1,200 miles a month" → miles a year.
    static func yearlyMiles(_ text: String) -> Int? {
        guard let re = try? NSRegularExpression(pattern: #"(?i)(\d{1,3}(?:,\d{3})+|\d+)\s*(k)?\s*(?:miles?|mi)\s*(?:a|per|each|/)\s*(year|yr|month|mo)"#) else { return nil }
        let ns = text as NSString
        guard let m = re.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)),
              var v = Int(ns.substring(with: m.range(at: 1)).replacingOccurrences(of: ",", with: "")) else { return nil }
        if m.range(at: 2).location != NSNotFound { v *= 1000 }
        if ns.substring(with: m.range(at: 3)).lowercased().hasPrefix("mo") { v *= 12 }
        return v
    }

    /// Who pays less up front, by the numbers in each option's name: a pro saying an option costs less up front when
    /// it's the one-off price beside a monthly one is wrong, and is left out.
    static func wrongUpfront(_ point: String, option: String, others: [String]) -> Bool {
        let p = point.lowercased()
        guard p.range(of: #"\b(lower|less|smaller|cheaper)\b.*\b(up ?front|initial|to start|at the start)\b"#, options: .regularExpression) != nil else { return false }
        let mine = amounts(in: option)
        guard let price = mine.first(where: { !$0.monthly })?.value else { return false }
        return others.contains { o in amounts(in: o).contains { $0.monthly && $0.value < price } }
    }
}

import Foundation

/// Instant answers in the Home ask box (10 Dec deep pass: "how many ml in 3 cups" only listed tools). Sums, tips and
/// percentages, and unit conversions, worked out exactly on the phone as you type. Pure, so it's unit-tested.
enum QuickAnswer {
    struct Answer: Equatable { let line: String; let detail: String? }

    static func answer(_ raw: String, locale: Locale = .current) -> Answer? {
        let q = raw.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "?", with: "").replacingOccurrences(of: ",", with: "")
        guard q.count >= 3, q.count <= 80 else { return nil }
        return tip(q) ?? percent(q) ?? convert(q) ?? arithmetic(q)
    }

    // MARK: numbers

    static func fmt(_ v: Double, max digits: Int = 2, min minDigits: Int = 0) -> String {
        let f = NumberFormatter(); f.numberStyle = .decimal; f.minimumFractionDigits = minDigits; f.maximumFractionDigits = max(digits, minDigits)
        let v = (v * pow(10, Double(max(digits, minDigits)))).rounded() / pow(10, Double(max(digits, minDigits)))
        return f.string(from: NSNumber(value: v)) ?? String(v)
    }

    private static func num(_ s: Substring) -> Double? { Double(s.replacingOccurrences(of: "$", with: "")) }

    /// "20% tip on 64", "tip 18% on $52.40", "15 percent tip for 80"
    static func tip(_ q: String) -> Answer? {
        guard q.contains("tip") else { return nil }
        let nums = numbers(q)
        guard let pIdx = nums.firstIndex(where: { $0.isPercent }), let bill = nums.first(where: { !$0.isPercent })?.value else { return nil }
        let p = nums[pIdx].value
        guard p > 0, p < 100, bill > 0 else { return nil }
        let t = bill * p / 100
        return Answer(line: String(format: L("Tip %@ · total %@"), fmt(t, min: 2), fmt(bill + t, min: 2)), detail: String(format: L("%@%% of %@"), fmt(p), fmt(bill, min: 2)))
    }

    /// Every number in the words, and whether a % follows it.
    static func numbers(_ q: String) -> [(value: Double, isPercent: Bool)] {
        guard let re = try? NSRegularExpression(pattern: #"\$?(\d+(?:\.\d+)?)\s*(%|percent)?"#) else { return [] }
        let ns = q as NSString
        return re.matches(in: q, range: NSRange(location: 0, length: ns.length)).compactMap { m in
            Double(ns.substring(with: m.range(at: 1))).map { ($0, m.range(at: 2).location != NSNotFound) }
        }
    }

    /// "15% of 80", "what is 7.5 percent of 1,200", "30% off 59.99"
    static func percent(_ q: String) -> Answer? {
        if let m = q.firstMatch(of: #/(\d+(?:\.\d+)?)\s*(?:%|percent)\s+off\s+\$?(\d+(?:\.\d+)?)/#), let p = num(m.1), let v = num(m.2) {
            return Answer(line: fmt(v * (1 - p / 100), min: 2), detail: String(format: L("%@%% off %@ — you save %@"), fmt(p), fmt(v, min: 2), fmt(v * p / 100, min: 2)))
        }
        if let m = q.firstMatch(of: #/(\d+(?:\.\d+)?)\s*(?:%|percent)\s+of\s+\$?(\d+(?:\.\d+)?)/#), let p = num(m.1), let v = num(m.2) {
            return Answer(line: fmt(v * p / 100), detail: String(format: L("%@%% of %@"), fmt(p), fmt(v)))
        }
        return nil
    }

    /// "12*7+3", "what is 250 / 4", "(18 + 4) x 3"
    static func arithmetic(_ q: String) -> Answer? {
        // "12/25" is a date, not a sum.
        if q.range(of: #"^\d{1,2}/\d{1,2}(/\d{2,4})?$"#, options: .regularExpression) != nil { return nil }
        var e = q
        for w in ["what is ", "whats ", "what's ", "calculate ", "="] { e = e.replacingOccurrences(of: w, with: "") }
        e = e.replacingOccurrences(of: "x", with: "*").replacingOccurrences(of: "×", with: "*").replacingOccurrences(of: "÷", with: "/")
            .replacingOccurrences(of: " ", with: "")
        guard e.contains(where: { "+-*/".contains($0) }), e.allSatisfy({ "0123456789.+-*/()".contains($0) }), e.first != "*", e.first != "/" else { return nil }
        var p = Parser(Array(e))
        guard let v = p.expr(), p.i == p.s.count, v.isFinite else { return nil }
        return Answer(line: fmt(v, max: 6), detail: nil)
    }

    /// A tiny recursive-descent calculator: + - * / and brackets, nothing else.
    private struct Parser {
        let s: [Character]; var i = 0
        init(_ s: [Character]) { self.s = s }
        mutating func expr() -> Double? {
            guard var v = term() else { return nil }
            while i < s.count, s[i] == "+" || s[i] == "-" { let op = s[i]; i += 1; guard let r = term() else { return nil }; v = op == "+" ? v + r : v - r }
            return v
        }
        mutating func term() -> Double? {
            guard var v = factor() else { return nil }
            while i < s.count, s[i] == "*" || s[i] == "/" { let op = s[i]; i += 1; guard let r = factor() else { return nil }; if op == "/" && r == 0 { return nil }; v = op == "*" ? v * r : v / r }
            return v
        }
        mutating func factor() -> Double? {
            if i < s.count, s[i] == "-" { i += 1; return factor().map { -$0 } }
            if i < s.count, s[i] == "(" { i += 1; let v = expr(); guard i < s.count, s[i] == ")" else { return nil }; i += 1; return v }
            var j = i
            while j < s.count, s[j].isNumber || s[j] == "." { j += 1 }
            guard j > i, let v = Double(String(s[i..<j])) else { return nil }
            i = j; return v
        }
    }

    // MARK: units

    private static let units: [(names: [String], unit: Dimension)] = [
        (["mm", "millimeter", "millimeters", "millimetre", "millimetres"], UnitLength.millimeters),
        (["cm", "centimeter", "centimeters", "centimetre", "centimetres"], UnitLength.centimeters),
        (["m", "meter", "meters", "metre", "metres"], UnitLength.meters),
        (["km", "kilometer", "kilometers", "kilometre", "kilometres"], UnitLength.kilometers),
        (["in", "inch", "inches", "\""], UnitLength.inches),
        (["ft", "foot", "feet", "'"], UnitLength.feet),
        (["yd", "yard", "yards"], UnitLength.yards),
        (["mi", "mile", "miles"], UnitLength.miles),
        (["g", "gram", "grams"], UnitMass.grams),
        (["kg", "kilo", "kilos", "kilogram", "kilograms"], UnitMass.kilograms),
        (["oz", "ounce", "ounces"], UnitMass.ounces),
        (["lb", "lbs", "pound", "pounds"], UnitMass.pounds),
        (["st", "stone", "stones"], UnitMass.stones),
        (["ml", "milliliter", "milliliters", "millilitre", "millilitres"], UnitVolume.milliliters),
        (["l", "liter", "liters", "litre", "litres"], UnitVolume.liters),
        // US kitchen measures (Foundation's .cups is the 240 ml metric cup, which made a cup "16.23 tbsp").
        (["cup", "cups"], UnitVolume(symbol: "cup", converter: UnitConverterLinear(coefficient: 0.236_588_2365))),
        (["tbsp", "tablespoon", "tablespoons"], UnitVolume.tablespoons),
        (["tsp", "teaspoon", "teaspoons"], UnitVolume.teaspoons),
        (["fl oz", "fluid ounce", "fluid ounces"], UnitVolume.fluidOunces),
        (["pint", "pints"], UnitVolume.pints),
        (["quart", "quarts"], UnitVolume.quarts),
        (["gallon", "gallons", "gal"], UnitVolume.gallons),
        (["c", "°c", "celsius", "centigrade"], UnitTemperature.celsius),
        (["f", "°f", "fahrenheit"], UnitTemperature.fahrenheit),
        (["mph"], UnitSpeed.milesPerHour),
        (["kmh", "km/h", "kph"], UnitSpeed.kilometersPerHour),
    ]

    /// What kind of quantity a unit measures. Not `type(of:)`: the US cup is built by hand, and an exact-type check
    /// can treat it as a different kind from Apple's own tablespoon ("how many tbsp in a cup" got no answer, 12 Dec).
    private static func family(_ d: Dimension) -> Int {
        if d is UnitLength { return 1 }
        if d is UnitMass { return 2 }
        if d is UnitVolume { return 3 }
        if d is UnitTemperature { return 4 }
        if d is UnitSpeed { return 5 }
        return 0
    }
    private static func unit(_ w: String) -> Dimension? {
        let t = w.trimmingCharacters(in: .whitespaces)
        return units.first { $0.names.contains(t) }?.unit
    }
    private static let unitPattern: String = units.flatMap(\.names).sorted { $0.count > $1.count }
        .map { NSRegularExpression.escapedPattern(for: $0) }.joined(separator: "|")

    /// "3 cups to ml", "how many ml in 3 cups", "convert 72 f to c", "5'": the amount and both units must be said.
    static func convert(_ q: String) -> Answer? {
        let u = "(" + unitPattern + ")"
        let n = #"(-?\d+(?:\.\d+)?)"#
        let forms: [(String, (NSTextCheckingResult, NSString) -> (Double, String, String)?)] = [
            (#"^(?:convert\s+)?"# + n + #"\s*"# + u + #"\s+(?:to|in|into|as)\s+"# + u + #"$"#, { m, s in Double(s.substring(with: m.range(at: 1))).map { ($0, s.substring(with: m.range(at: 2)), s.substring(with: m.range(at: 3))) } }),
            (#"^how\s+many\s+"# + u + #"\s+(?:are\s+)?(?:in|is|make)\s+(?:a\s+)?"# + n + #"?\s*"# + u + #"$"#, { m, s in
                let amount = m.range(at: 2).location == NSNotFound ? 1 : Double(s.substring(with: m.range(at: 2)))
                return amount.map { ($0, s.substring(with: m.range(at: 3)), s.substring(with: m.range(at: 1))) } }),
        ]
        for (p, read) in forms {
            guard let re = try? NSRegularExpression(pattern: p) else { continue }
            let ns = q as NSString
            guard let m = re.firstMatch(in: q, range: NSRange(location: 0, length: ns.length)), let (v, a, b) = read(m, ns),
                  let from = unit(a), let to = unit(b), family(from) == family(to), from.symbol != to.symbol else { continue }
            let out = Measurement(value: v, unit: from).converted(to: to).value
            func shown(_ w: String) -> String { from is UnitTemperature ? (["c", "°c", "celsius", "centigrade"].contains(w) ? "°C" : "°F") : w }
            return Answer(line: "\(fmt(v)) \(shown(a)) = \(fmt(out, max: out.magnitude < 1 ? 4 : 2)) \(shown(b))", detail: nil)
        }
        return nil
    }
}

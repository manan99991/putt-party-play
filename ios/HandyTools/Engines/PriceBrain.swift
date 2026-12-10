import Foundation
import Vision
import UIKit

/// The brain behind Price Check: it answers "which one is actually cheaper?" by normalizing every
/// price to a common unit, even when the sizes are written in different units (oz vs g, ct vs kg,
/// "2 x 200 ml"). Pure and deterministic, so the comparison can be trusted and unit-tested.
enum PriceBrain {

    enum Base: String { case mass, volume, count }

    /// A parsed size reduced to a canonical base quantity: grams for mass, millilitres for volume,
    /// pieces for count. "1.5 L" → 1500 ml; "16 oz" → 453.6 g; "2 x 200 ml" → 400 ml.
    struct Size: Equatable { let qty: Double; let base: Base }

    // Ounces are handled separately (troy vs avoirdupois), so they're deliberately not in this table.
    private static let massToG: [String: Double] = ["g": 1, "gr": 1, "gm": 1, "gms": 1, "grs": 1, "gram": 1, "grams": 1, "gramme": 1, "grammes": 1,
        "kg": 1000, "kgs": 1000, "kilo": 1000, "kilos": 1000, "kilogram": 1000, "kilograms": 1000, "kilogramme": 1000, "kilogrammes": 1000,
        "lb": 453.592, "lbs": 453.592, "pound": 453.592, "pounds": 453.592, "mg": 0.001]
    private static let avoirOunceG = 28.3495   // standard (food, household) ounce
    private static let troyOunceG = 31.1035    // precious-metal ounce (gold, silver, platinum)
    private static let volToMl: [String: Double] = ["ml": 1, "mls": 1, "milliliter": 1, "milliliters": 1, "millilitre": 1, "millilitres": 1,
        "l": 1000, "lt": 1000, "ltr": 1000, "ltrs": 1000, "liter": 1000, "liters": 1000, "litre": 1000, "litres": 1000, "cl": 10, "dl": 100,
        "floz": 29.5735, "pt": 473.176, "pint": 473.176, "pints": 473.176, "qt": 946.353, "quart": 946.353, "quarts": 946.353,
        "gal": 3785.41, "gallon": 3785.41, "gallons": 3785.41, "cup": 236.588, "cups": 236.588]
    private static let countWords: Set<String> = ["ct", "count", "pk", "pack", "packs", "pc", "pcs", "piece", "pieces", "ea", "rolls", "roll",
        "sheets", "sheet", "bars", "bar", "tabs", "tablets", "tablet", "capsules", "caps", "pods", "pod", "eggs", "wipes", "diapers", "nappies",
        "bags", "teabags", "sachets", "cans", "bottles", "units", "loads", "softgels", "gummies", "packets", "pouches", "cartons", "boxes"]

    /// Parse a pack size the way shelves and packs print it (10 Dec: 80/80 on Open Food Facts and shelf formats, was 47/80;
    /// tools/pricecheck). Every quantity+unit is found, then: a pack count times one item's size ("2 x 150 g", "12 pk 12 fl oz",
    /// "Pack of 3, 100 g each"); a weight in two parts ("2 lb 4 oz"); "= 48 Regular Rolls" over "12 Mega Rolls"; otherwise the
    /// first size printed. Decimal commas ("0,33 l"), "gramme", "ltr", "dozen", "half gallon" and "1/2 gal" all read.
    /// For a plain "oz", `troyOunce` picks the precious-metal ounce; "ozt"/"toz" or the word "troy" force it.
    static func parseSize(_ raw: String, troyOunce: Bool = false) -> Size? {
        var s = " " + raw.lowercased() + " "
        s = s.replacingOccurrences(of: "×", with: "x")
        s = sub(#"fl\.? ?oz\.?|fluid ounces?|fluid oz"#, " floz ", s)
        s = sub(#"(\d),(\d)"#, "$1.$2", s)
        s = sub(#"\b(a |one )?dozen\b"#, " 12 ct ", s)
        s = sub(#"\bhalf (a )?(?=gal|lit|lb|pound|kilo|kg|pint)"#, " 0.5 ", s)
        s = sub(#"(\d)\s+12 ct"#, "$1 x 12 ct", s)                         // "2 dozen" is 2 x 12
        s = sub(#"(\d)(\s+(mega|double|triple|regular|super|jumbo|giant|huge|large|big|family|xl|club|ultra))+\s+"#, "$1 ", s)   // 12 mega rolls
        let troy = troyOunce || s.contains("troy")
        let q = #"(\d+(?:\.\d+)?(?:/\d+)?)"#
        struct Item { let at: Int; let value: Double; let base: Base; let unit: String }
        var items: [Item] = []
        for m in all(q + #"\s*-?\s*([a-z]+)\.?(?![a-z])"#, s) {
            guard let n = number(group(m, 1, s)) else { continue }
            let unit = group(m, 2, s), at = m.range.location
            if ["oz", "ozt", "toz", "ounce", "ounces"].contains(unit) {
                items.append(Item(at: at, value: n * (troy || unit == "ozt" || unit == "toz" ? troyOunceG : avoirOunceG), base: .mass, unit: unit))
            } else if let g = massToG[unit] { items.append(Item(at: at, value: n * g, base: .mass, unit: unit)) }
            else if let ml = volToMl[unit] { items.append(Item(at: at, value: n * ml, base: .volume, unit: unit)) }
            else if countWords.contains(unit) { items.append(Item(at: at, value: n, base: .count, unit: unit)) }
        }
        // "2 x 150 g", "24 x 500ml"
        if let m = all(q + #"\s*x\s*"# + q + #"\s*[a-z]"#, s).first, let mult = number(group(m, 1, s)) {
            let from = m.range(at: 2).location
            if let one = items.first(where: { $0.at >= from && $0.base != .count }) ?? items.first(where: { $0.at >= from }) {
                return Size(qty: one.value * mult, base: one.base)
            }
        }
        let measures = items.filter { $0.base != .count }
        // "Pack of 3, 100 g each", "12 pk 12 fl oz", "case of 24 - 12 fl oz cans"
        if !measures.isEmpty, let m = all(#"(?:pack|case|box|set|tray) of "# + q, s).first ?? all(#"(?:^| )"# + q + #" ?-? ?(?:pk|pack|ct|count|cans|bottles|pouches)\b(?! ?=)"#, s).first,
           let packs = number(group(m, 1, s)) {
            let one = measures.first { $0.at > m.range.location } ?? measures[0]
            return Size(qty: one.value * packs, base: one.base)
        }
        guard let first = items.first else { return nil }
        // "2 lb 4 oz"
        if items.count >= 2, ["lb", "lbs", "pound", "pounds"].contains(first.unit), ["oz", "ounce", "ounces"].contains(items[1].unit), items[1].at - first.at < 12 {
            return Size(qty: first.value + items[1].value, base: .mass)
        }
        // "12 Mega Rolls = 48 Regular Rolls"
        let eqAt = (s as NSString).range(of: "=").location
        if eqAt != NSNotFound {
            if let after = items.first(where: { $0.at > eqAt && $0.base == first.base }) { return Size(qty: after.value, base: after.base) }
        }
        if let m = measures.first { return Size(qty: m.value, base: m.base) }
        // "Size 4 diapers 44 ct": the pack's own count word beats a number in the name.
        let counted = items.first { ["ct", "count", "pk", "pack", "packs"].contains($0.unit) } ?? first
        return Size(qty: counted.value, base: .count)
    }

    /// The size in plain words, exact enough to read back: "1.66 kg", "355 ml", "48 ct".
    static func sizeLabel(_ size: Size) -> String {
        let n = sizeNumber
        switch size.base {
        case .mass: return size.qty >= 1000 ? "\(n(size.qty / 1000)) kg" : "\(n(size.qty)) g"
        case .volume: return size.qty >= 1000 ? "\(n(size.qty / 1000)) L" : "\(n(size.qty)) ml"
        case .count: return "\(n(size.qty)) ct"
        }
    }

    private static func sizeNumber(_ v: Double) -> String {
        if abs(v - v.rounded()) < 0.005 { return String(Int(v.rounded())) }
        return String(format: v >= 100 ? "%.0f" : "%.2f", v).replacingOccurrences(of: #"(\.\d*?)0+$"#, with: "$1", options: .regularExpression)
            .replacingOccurrences(of: #"\.$"#, with: "", options: .regularExpression)
    }

    /// What one item costs, from how people type it or tags print it: "$3.49", "3,49 €", "1.299,00", "99¢", "2 for $5", "3/$10".
    /// nil when there's no number.
    static func price(_ raw: String) -> Double? {
        let s = raw.lowercased().replacingOccurrences(of: " ", with: "")
        if let m = all(#"(\d+)(?:for|/)[$€£₹]?(\d+(?:[.,]\d{1,2})?)"#, s).first, let k = Int(group(m, 1, s)), k > 1,
           s.contains("for") || s.contains("$") || s.contains("€") || s.contains("£"), let total = money(group(m, 2, s)) {
            return total / Double(k)
        }
        if let m = all(#"(\d+)(?:¢|c\b|cents?)"#, s).first, all(#"\d[.,]\d"#, s).isEmpty, let c = Double(group(m, 1, s)) { return c / 100 }
        guard let m = all(#"\d[\d.,]*"#, s).first else { return nil }
        return money(group(m, 0, s))
    }

    /// "1,299.00" and "1.299,00" are both twelve hundred; "3,49" is three and a half.
    static func money(_ raw: String) -> Double? {
        var t = raw.trimmingCharacters(in: CharacterSet(charactersIn: ".,"))
        if t.contains(","), t.contains(".") {
            t = (t.range(of: ".", options: .backwards)!.lowerBound > t.range(of: ",", options: .backwards)!.lowerBound)
                ? t.replacingOccurrences(of: ",", with: "") : t.replacingOccurrences(of: ".", with: "").replacingOccurrences(of: ",", with: ".")
        } else if let c = t.range(of: ",", options: .backwards) {
            let tail = String(t[c.upperBound...]), head = String(t[..<c.lowerBound])
            t = tail.count <= 2 ? head.replacingOccurrences(of: ",", with: "") + "." + tail : t.replacingOccurrences(of: ",", with: "")
        } else if t.filter({ $0 == "." }).count > 1, let d = t.range(of: ".", options: .backwards) {
            let tail = String(t[d.upperBound...]), head = String(t[..<d.lowerBound])
            t = head.replacingOccurrences(of: ".", with: "") + (tail.count <= 2 ? "." + tail : tail)
        }
        return Double(t)
    }

    private static func number(_ t: String) -> Double? {
        let parts = t.split(separator: "/")
        if parts.count == 2, let a = Double(parts[0]), let b = Double(parts[1]), b > 0 { return a / b }
        return Double(t)
    }
    private static func sub(_ pattern: String, _ with: String, _ s: String) -> String {
        s.replacingOccurrences(of: pattern, with: with, options: .regularExpression)
    }
    private static func all(_ pattern: String, _ s: String, _ options: NSRegularExpression.Options = []) -> [NSTextCheckingResult] {
        guard let re = try? NSRegularExpression(pattern: pattern, options: options) else { return [] }
        return re.matches(in: s, range: NSRange(s.startIndex..., in: s))
    }
    private static func group(_ m: NSTextCheckingResult, _ i: Int, _ s: String) -> String {
        guard i < m.numberOfRanges, let r = Range(m.range(at: i), in: s) else { return "" }
        return String(s[r])
    }

    struct Entry: Identifiable, Equatable { var id = UUID(); var name: String; var price: Double; var sizeText: String }

    struct Ranked: Identifiable { var id: UUID { entry.id }; let entry: Entry; let perBase: Double?; let label: String; let bestValue: Bool; let savingsPct: Double? }

    /// Rank entries by true unit price. Only entries sharing the most common base are compared head to
    /// head; the cheapest per unit is flagged best, with the percentage it saves against the priciest.
    static func rank(_ entries: [Entry], troyOunce: Bool = false) -> [Ranked] {
        // Compute per-base unit price where the size parses.
        let parsed = entries.map { e -> (Entry, Size?) in (e, parseSize(e.sizeText, troyOunce: troyOunce)) }
        // The base we compare on = the most frequent parseable base.
        let counts = Dictionary(grouping: parsed.compactMap { $0.1?.base }, by: { $0 }).mapValues(\.count)
        let compareBase = counts.max { $0.value < $1.value }?.key

        func perBase(_ e: Entry, _ size: Size?) -> Double? {
            // A price of 0 (not typed yet, or typed as "3,49" where the field wanted a dot) is never "best value".
            guard e.price > 0, let size, size.qty > 0, let compareBase, size.base == compareBase else { return nil }
            switch size.base {
            case .mass, .volume: return e.price / size.qty * 100   // per 100 g / 100 ml
            case .count: return e.price / size.qty                 // each
            }
        }
        let withUnit: [(entry: Entry, perBase: Double?, base: Base?)] = parsed.map { (entry: $0.0, perBase: perBase($0.0, $0.1), base: $0.1?.base) }
        let comparable = withUnit.compactMap(\.perBase)
        let best = comparable.min()
        let worst = comparable.max()

        let unitLabel: (Base?) -> String = { b in
            switch b { case .mass: return "per 100 g"; case .volume: return "per 100 ml"; case .count: return "each"; case .none: return "" }
        }
        return withUnit.map { (e, pb, base) in
            let isBest = pb != nil && pb == best && (comparable.count > 1)
            let savings = (isBest && (worst ?? 0) > 0 && best != worst) ? ((worst! - best!) / worst! * 100) : nil
            return Ranked(entry: e, perBase: pb, label: pb != nil ? unitLabel(compareBase) : "add a size to compare", bestValue: isBest, savingsPct: savings)
        }
    }

    /// Do these item names look like precious metals? If so the "oz" on them is a troy ounce — the
    /// Best-deal screen uses this to default the troy toggle on, so bullion compares correctly.
    static func looksPrecious(_ names: [String]) -> Bool {
        let kws = ["gold", "silver", "platinum", "palladium", "bullion"]
        return names.contains { n in let l = n.lowercased(); return kws.contains { l.contains($0) } }
    }

    /// Pull (name, price, size) rows out of a shelf photo or a listing screenshot, so Best deal fills by snapping.
    /// 10 Dec (tools/pricecheck, 8/8 shelf layouts + 4/4 held back): unit prices ("15.6¢ per ounce", "£0.21 per 100g",
    /// "2,58 €/kg", "($0.33/Count)") are skipped instead of being read as the item's price; each item price takes the nearest
    /// size above it (a listing), else below (a US shelf tag prints the price before the name); "2 for $15" is $7.50 each;
    /// "$9.99 /lb" with no size nearby is the price of a pound. `price` is the number as text; `size` reads back exactly.
    private static let sizeWords = #"(?:(?:pack|case|box) of \d+\s*)?(?:\d+(?:[.,]\d+)?\s*[x×]\s*)?\d+(?:[.,/]\d+)?\s*-?\s*(?:(?:mega|double|family|regular|large)\s+)*(?:fl\.? ?oz|oz|ounces?|lbs?|pounds?|kgs?|kilo(?:gram)?(?:me)?s?|g|gr|gms?|grams?|grammes?|ml|mls|millilit(?:er|re)s?|l|lt|ltrs?|lit(?:er|re)s?|cl|gal(?:lons?)?|qt|quarts?|pints?|ct|count|pk|packs?|pcs?|pieces?|rolls?|sheets?|tabs|tablets|capsules|pods|eggs|wipes|diapers|bags|cans|bottles)\b\.?"#

    static func extract(from text: String) -> [(name: String, price: String, size: String)] {
        let lines = text.components(separatedBy: "\n").map { $0.trimmingCharacters(in: .whitespaces) }
        let priceToken = #"\d+\s?(?:for|/)\s?[$€£₹]\s?\d+(?:[.,]\d{1,2})?|\d+\s?for\s?\d+[.,]\d{2}|[$€£₹]\s?\d[\d.,]*|\d[\d.,]*\s?(?:[€£¢]|cents?\b)|\d+[.,]\d{2}\b(?!\s*[a-z%])"#
        let unitAfter = #"^\s*(?:/|per\b|each\b|ea\b)\s*(?:100\s?)?(?:fl\.?\s?oz|oz|ounce|lb|pound|kg|kilo|g\b|gram|ml|l\b|litre|liter|ct|count|each|ea\b|sheet|roll|unit)?"#
        var sizes: [Int: Size] = [:]
        var prices: [(line: Int, price: Double, own: Size?)] = []
        for (i, line) in lines.enumerated() {
            let low = line.lowercased()
            if let sz = parseSize(line), all(#"^[\s$€£¢\d.,/]*(?:per|/).*$"#, low).isEmpty { sizes[i] = sz }
            guard let m = all(priceToken, line, [.caseInsensitive]).first, let r = Range(m.range, in: line) else { continue }
            let tail = String(line[r.upperBound...])
            let prev = i > 0 ? lines[i - 1].lowercased() : "", next = i + 1 < lines.count ? lines[i + 1].lowercased() : ""
            let perWeight = all(#"^\s*(?:/|per)\s*(lb|pound|kg|kilo)\b"#, tail, [.caseInsensitive]).first
            let unitish = (!all(unitAfter, tail, [.caseInsensitive]).isEmpty && !tail.trimmingCharacters(in: .whitespaces).isEmpty)
                || prev.contains("unit price") || low.contains("unit price") || next.hasPrefix("per ")
            guard let p = price(String(line[r])), p > 0 else { continue }
            if let w = perWeight, !sizes.keys.contains(where: { abs($0 - i) <= 2 }) {
                let lb = ["lb", "pound"].contains(group(w, 1, tail).lowercased())
                prices.append((i, p, Size(qty: lb ? 453.592 : 1000, base: .mass)))
            } else if !unitish {
                prices.append((i, p, nil))
            }
        }
        var used = Set<Int>()
        var out: [(name: String, price: String, size: String)] = []
        let isPriceLine: (String) -> Bool = { !all(priceToken, $0, [.caseInsensitive]).isEmpty }
        for (i, p, own) in prices {
            var at = i
            let size: Size
            if let own { size = own } else {
                let near = sizes.keys.filter { !used.contains($0) && abs($0 - i) <= 4 }
                guard let pick = near.filter({ $0 <= i }).max() ?? near.min(), let sz = sizes[pick] else { continue }
                at = pick; used.insert(pick); size = sz
            }
            var name = sub("(?i)" + priceToken, "", lines[at].replacingOccurrences(of: #"(?i)/\s*(lb|kg)\b"#, with: "", options: .regularExpression))
            name = sub("(?i)" + sizeWords, " ", name)
            name = sub(#"\s+"#, " ", name).trimmingCharacters(in: CharacterSet(charactersIn: " -•·|,/()=\t"))
            if name.filter({ $0 == "(" }).count > name.filter({ $0 == ")" }).count { name += ")" }
            // A size alone on its line ("500 g"): the product's name is the line above it.
            if sub(#"\d+([.,]\d+)?\s*[a-z]+"#, "", name.lowercased()).filter(\.isLetter).count < 3 {
                for j in stride(from: at - 1, through: max(0, at - 2), by: -1) where !lines[j].isEmpty && parseSize(lines[j]) == nil
                    && !isPriceLine(lines[j]) && !lines[j].lowercased().contains("unit price") && !lines[j].lowercased().hasPrefix("per ") {
                    name = lines[j]; break
                }
            }
            // An ounce stays an ounce, so the troy switch (gold, silver) can still decide which ounce it is.
            let ounces = own == nil && !all(#"\d\s*(oz|ounces?)\b"#, sub(#"fl\.? ?oz"#, "floz", lines[at].lowercased())).isEmpty
            out.append((name, String(format: "%.2f", p), ounces && size.base == .mass ? "\(sizeNumber(size.qty / avoirOunceG)) oz" : sizeLabel(size)))
        }
        return out
    }

    static func money(_ v: Double) -> String {
        let f = NumberFormatter(); f.numberStyle = .currency; f.currencyCode = Locale.current.currency?.identifier ?? "USD"
        return f.string(from: NSNumber(value: v)) ?? String(format: "%.2f", v)
    }
    /// A compact per-unit string like "$0.42 per 100 g" or "$1.20 each".
    static func perUnitString(_ r: Ranked) -> String {
        guard let pb = r.perBase else { return r.label }
        if r.label == "each" { return "\(money(pb)) each" }
        return "\(money(pb)) \(r.label)"
    }
}

/// Label decoder — OCR a nutrition or ingredients label and translate the confusing parts into plain
/// language: flag common allergens and additives, and surface the serving math retailers bury.
enum LabelDecode {
    struct Flag: Identifiable { let id = UUID(); let term: String; let note: String }
    struct Result { let flags: [Flag]; let servingNote: String?; let rawText: String }

    // A small, plain-language dictionary of things people actually wonder about on a label.
    private static let dictionary: [(terms: [String], note: String)] = [
        (["high fructose corn syrup", "hfcs"], "A cheap liquid sweetener — a form of added sugar."),
        (["aspartame"], "Artificial sweetener; avoid if you have PKU."),
        (["monosodium glutamate", "msg", "e621"], "Flavour enhancer (umami). Safe for most people."),
        (["sodium nitrite", "e250"], "Preserves cured meats and keeps them pink; limit for heart health."),
        (["red 40", "allura red", "e129"], "Synthetic food dye; some parents limit it for kids."),
        (["partially hydrogenated"], "Source of trans fat — the kind to avoid."),
        (["palm oil"], "Saturated fat; also an environmental concern for some shoppers."),
        (["carrageenan"], "Thickener from seaweed; a few people find it hard on digestion."),
        (["xanthan gum", "guar gum"], "Common thickener; generally well tolerated."),
        (["natural flavors", "natural flavours"], "A catch-all — the exact ingredients aren't disclosed."),
        (["maltodextrin"], "A starch-based filler/sweetener with a high glycaemic index."),
        (["soy", "soya"], "Common allergen."),
        (["milk", "whey", "casein", "lactose"], "Contains dairy — an allergen and not vegan."),
        (["wheat", "gluten", "barley", "rye"], "Contains gluten."),
        (["peanut", "tree nut", "almond", "cashew", "hazelnut"], "Nut allergen."),
        (["egg", "albumen"], "Contains egg — an allergen."),
        (["shellfish", "crustacean", "shrimp", "crab"], "Shellfish allergen."),
    ]

    static func decode(_ text: String) -> Result {
        let low = text.lowercased()
        var flags: [Flag] = []
        for entry in dictionary {
            if let hit = entry.terms.first(where: { low.contains($0) }) {
                flags.append(Flag(term: hit, note: entry.note))
            }
        }
        return Result(flags: flags, servingNote: servingMath(low), rawText: text)
    }

    /// "6 servings per container" + "150 calories per serving" → the number people actually eat.
    private static func servingMath(_ low: String) -> String? {
        func num(_ pattern: String) -> Double? {
            guard let re = try? NSRegularExpression(pattern: pattern),
                  let m = re.firstMatch(in: low, range: NSRange(low.startIndex..., in: low)),
                  let r = Range(m.range(at: 1), in: low) else { return nil }
            return Double(low[r])
        }
        let servings = num(#"(\d+(?:\.\d+)?)\s*servings?\s*per\s*container"#)
        let perServ = num(#"(\d+(?:\.\d+)?)\s*(?:cal|calories)"#)
        guard let s = servings, s > 1, let c = perServ else { return nil }
        return "Heads up: \(Int(s)) servings per container. If you finish it, that's \(Int(s * c)) calories, not \(Int(c))."
    }
}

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
/// language: the allergens it names, the ones it "may contain", common additives, and the serving math.
/// 23 Dec: words were looked for anywhere inside other words, so eggplant was "egg", buckwheat was "wheat", coconut milk
/// was dairy, and sesame, fish, mustard, celery, lupin and sulphites were never looked for. Now whole words, in the
/// app's nine languages, and "may contain" is told apart from an ingredient.
enum LabelDecode {
    enum Kind { case contains, mayContain, additive }
    struct Flag: Identifiable { let id = UUID(); let term: String; let note: String; var kind: Kind = .additive }
    struct Result {
        let flags: [Flag]; let servingNote: String?; let rawText: String
        var allergens: [String] { flags.filter { $0.kind == .contains }.map(\.term) }
        var traces: [String] { flags.filter { $0.kind == .mayContain }.map(\.term) }
    }

    // Things people wonder about on a label, in neutral words.
    private static let additives: [(terms: String, note: String)] = [
        ("high fructose corn syrup|hfcs|glucose-fructose syrup|glucose-fructose", "A liquid sweetener — a form of added sugar."),
        ("aspartame?|e ?951", "Artificial sweetener. It contains phenylalanine."),
        ("monosodium glutamate|msg|e ?621", "Flavour enhancer (umami)."),
        ("sodium nitrite|e ?250", "Preserves cured meats and keeps them pink."),
        ("red 40|allura red|e ?129", "Synthetic food dye."),
        ("partially hydrogenated", "A source of trans fat."),
        ("palm oil|huile de palme|palmol|aceite de palma|olio di palma|oleo de palma", "A saturated fat from the oil palm."),
        ("carrageenan|e ?407", "Thickener made from seaweed."),
        ("xanthan gum|guar gum|e ?415|e ?412", "Common thickener."),
        ("natural flavou?rs?|natural flavou?rings?", "A catch-all — the exact ingredients aren't named."),
        ("maltodextrine?", "A starch-based filler or sweetener."),
    ]

    /// The allergens labels must name. `words` are whole words without accents; `other` is for Hindi, Japanese and Chinese.
    private static let allergens: [(name: String, words: String, other: String)] = [
        ("Gluten", #"gluten|wheat|barley|rye|spelt|kamut|triticale|semolina|malt|ble|froment|orge|seigle|epeautre|weizen\w*|gersten?\w*|roggen\w*|dinkel\w*|trigo|cebada|centeno|espelta|frumento|grano|orzo|segale|farro|cevada|centeio"#, "गेहूं|गेहूँ|जौ|小麦|大麦|ライ麦|黑麦|麸质|グルテン"),
        ("Milk", #"milk|dairy|whey|caseinates?|caseins?|lactose|butter|cream|cheese|yogh?urt|ghee|lait|lactoserum|beurre|creme|fromage|\w*milch\w*|molke\w*|butter\w*fett|sahne\w*|kase\w*|leche|lactosa|mantequilla|nata|queso|latte|lattosio|burro|panna|formaggio|leite|manteiga|natas|queijo|soro de leite"#, "दूध|(?<!豆)乳(?!化|酸)|牛奶|奶粉|黄油|バター|チーズ"),
        ("Egg", #"eggs?|egg ?yolks?|albumen|albumin|(?:oe|œ)ufs?|huevos?|uov[oa]|ovos?|eier|ei|eigelb|vollei\w*|huhnerei\w*"#, "अंडा|अंडे|अण्डा|卵|たまご|鸡蛋|蛋黄|蛋清|蛋粉|全蛋"),
        ("Peanuts", #"peanuts?|groundnuts?|arachides?|cacahuetes?|erdnuss\w*|erdnusse\w*|cacahuates?|mani|arachidi|amendoins?|amendoim"#, "मूंगफली|落花生|ピーナッツ|花生"),
        ("Tree nuts", #"tree nuts?|nuts?|almonds?|cashews?|hazelnuts?|walnuts?|pecans?|pistachios?|macadamias?|brazil nuts?|amandes?|noisettes?|noix|pistaches?|mandel\w*|haselnuss\w*|haselnusse\w*|walnuss\w*|walnusse\w*|schalenfruchte|pistazien?\w*|almendras?|avellanas?|nueces|nuez|anacardos?|pistachos?|mandorle?|nocciol[ea]|noci|anacardi|pistacchi\w*|amendoas?|avelas?|nozes|noz|caju"#, "बादाम|काजू|अखरोट|アーモンド|くるみ|カシュー|ヘーゼルナッツ|杏仁|腰果|核桃|榛子|坚果"),
        ("Soy", #"soy|soya|soybeans?|soja\w*|soia"#, "सोया|大豆|黄豆|豆乳|豆奶"),
        ("Fish", #"fish|anchov(?:y|ies)|salmon|tuna|poissons?|fisch\w*|pescado|pesce|peixes?|merluza|thon|saumon"#, "मछली|魚|さけ|さば|鱼"),
        ("Shellfish", #"shellfish|crustaceans?|shrimps?|prawns?|crabs?|lobsters?|crayfish|crustaces?|crevettes?|krebstiere?\w*|garnelen?\w*|crustaceos?|gambas?|camaron(?:es)?|crostacei|gamber(?:i|etti)|camarao|camaroes|marisco"#, "झींगा|केकड़ा|えび|エビ|かに|カニ|虾|蟹"),
        ("Molluscs", #"mollus[ck]s?|mussels?|oysters?|clams?|scallops?|squid|octopus|mollusques?|moules?|huitres?|weichtiere?\w*|moluscos?|mejillon(?:es)?|calamares|molluschi|cozze|vongole"#, "いか|イカ|あわび|软体动物"),
        ("Sesame", #"sesame|tahini|sesam\w*|sesamo|gergelim"#, "तिल|ごま|ゴマ|芝麻"),
        ("Mustard", #"mustard|moutarde|senf\w*|mostaza|senape|mostarda"#, "सरसों|芥末|マスタード"),
        ("Celery", #"celery|celeriac|celeri|sellerie\w*|apio|sedano|aipo"#, "अजवाइन|セロリ|芹菜"),
        ("Lupin", #"lupins?|lupinen?\w*|altramuz|altramuces|lupini|tremocos?"#, "羽扇豆"),
        ("Sulphites", #"sul(?:ph|f)ites?|sul(?:ph|f)ur dioxide|metabisul(?:ph|f)ites?|e ?22[0-8]|sulfiten?|schwefeldioxid|anhydride sulfureux|sulfitos?|dioxido de azufre|solfiti|anidride solforosa|dioxido de enxofre"#, "亜硫酸|二氧化硫|亚硫酸"),
    ]

    /// Words that hold an allergen's name but aren't it, taken out before looking.
    private static let lookalikes: [(String, String)] = [
        (#"\b(?:coconut|almond|oat|rice|soy|soya|hemp|cashew|hazelnut|plant)[ -]+(?:milk|cream|butter|yogh?urt)\b"#, "plantdrink"),
        (#"\b(?:lait|creme) (?:de|d'|d’) ?(?:coco|amandes?|soja|riz|avoine)\b|\b(?:kokos|mandel|hafer|soja|reis)milch\b|\bleche de (?:coco|almendras?|soja|arroz|avena)\b|\blatte di (?:cocco|mandorla|soia|riso|avena)\b|\bleite de (?:coco|amendoas?|soja|arroz|aveia)\b"#, "plantdrink"),
        (#"\b(?:cocoa|cacao|shea|peanut|nut|apple|body) butter\b|\bbeurre de (?:cacao|karite)\b|\bmanteca de cacao\b|\bburro di cacao\b|\bmanteiga de cacau\b|\bkakaobutter\b"#, "plantfat"),
        (#"\bcream of tartar\b|\bmilk thistle\b|\bmilchsaure\w*\b"#, "additive"),
        (#"\bbuck ?wheat\b|\bble noir\b|\bbuchweizen\w*\b|\btrigo sarraceno\b|\bgrano saraceno\b"#, "buckgrain"),
        (#"\boyster mushrooms?\b|\bwater chestnuts?\b|\bnoix de (?:coco|muscade)\b|\bnoce moscata\b|\bnuez moscada\b|\bnoz[- ]moscada\b"#, "plant"),
    ]
    /// What a plant drink, a nut butter or a nut milk still is: the nut or bean is kept, the "milk" isn't.
    private static let kept = #"\b(almond|soya?|cashew|hazelnut|peanut|amandes?|mandel|soja|almendras?|mandorla|soia|amendoas?|nut)\b|(mandel|soja)milch"#

    /// "Gluten-free", "sans gluten", "ohne Milch": the word right there is a promise it is not in it.
    private static let without = #"\b(\w+)[- ]free\b|\b(?:free from|free of|without|no|sans|ohne|sin|senza|sem) (?:added |lactose et )?(\w+)\b|\b(\w+)frei\b|(?:不含|无)[^,，。;；\s]{1,3}|[^,、。\s]{1,3}(?:不使用|フリー)"#
    private static let mayContain = #"(?:may (?:also )?contain|traces? of|(?:made|produced|packed) (?:in|on) (?:a|an|the same)|peut contenir|traces? (?:de|d'|d’|eventuelles)|kann (?:spuren|auch)|spuren von|puede contener|trazas|puo contenere|tracce|pode conter|vestigios|可能含有|可能含|本品製造工場|同じ工場|含まれる可能性)(?:(?!\b(?:contains|contient|enthalt|contiene|contem|ingredients)\b)[^.。;‖]){0,160}"#

    private static func fold(_ s: String) -> String { s.folding(options: [.diacriticInsensitive, .caseInsensitive, .widthInsensitive], locale: Locale(identifier: "en_US")) }
    private static func first(_ pattern: String, _ s: String) -> String? {
        s.range(of: pattern, options: [.regularExpression, .caseInsensitive]).map { String(s[$0]).trimmingCharacters(in: .whitespacesAndNewlines) }
    }
    private static func pieces(_ pattern: String, _ s: String) -> [String] {
        guard let re = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive) else { return [] }
        return re.matches(in: s, range: NSRange(s.startIndex..., in: s)).compactMap { Range($0.range, in: s).map { String(s[$0]) } }
    }
    private static func cut(_ pattern: String, _ s: String, _ with: String = " ") -> String { s.replacingOccurrences(of: pattern, with: with, options: [.regularExpression, .caseInsensitive]) }

    /// The label's text split into what's in it and what it only may contain, with promises and look-alikes taken out.
    private static func split(_ text: String) -> (main: String, may: String) {
        // A line break is not a space here: "SOY" over "MILK" is two allergens, not soy milk.
        // Hindi keeps its own signs: folding would take vowel marks off it, so those words are read in the text as printed.
        var main = fold(text).replacingOccurrences(of: "\n", with: " ¶ ") + " ‖ " + text.lowercased().filter { !$0.isASCII || $0 == "," || $0 == "." || $0 == " " }
        for (p, with) in lookalikes { main = pieces(p, main).reduce(main) { s, hit in s.replacingOccurrences(of: hit, with: ([with] + pieces(kept, hit)).joined(separator: " ").replacingOccurrences(of: "milch", with: "")) } }
        main = cut(without, main)
        let may = pieces(mayContain, main).joined(separator: " ")
        return (cut(mayContain, main), may)
    }

    static func decode(_ text: String) -> Result {
        let low = text.lowercased(), (main, may) = split(text), flat = fold(text).replacingOccurrences(of: "\n", with: " ")
        var sure: [Flag] = [], maybe: [Flag] = [], other: [Flag] = []
        for a in allergens {
            let pattern = "\\b(?:\(a.words))\\b|\(a.other)"
            if let hit = first(pattern, main) { sure.append(Flag(term: L(a.name), note: String(format: L("The label says “%@”."), hit), kind: .contains)) }
            else if let hit = first(pattern, may) { maybe.append(Flag(term: L(a.name), note: String(format: L("The label says it may contain “%@”."), hit), kind: .mayContain)) }
        }
        for a in additives { if let hit = first("\\b(?:\(a.terms))\\b", flat) { other.append(Flag(term: hit, note: L(a.note))) } }
        return Result(flags: sure + maybe + other, servingNote: servingMath(low), rawText: text)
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
        return String(format: L("Heads up: %1$d servings per container. If you finish it, that's %2$d calories, not %3$d."), Int(s), Int(s * c), Int(c))
    }
}

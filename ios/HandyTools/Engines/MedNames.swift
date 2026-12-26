import Foundation

/// Medicine name search, all on the phone (26 Dec, owner: "the medicines should have a smart drop down search where
/// when they type the medicines are suggested"). The list is med-names.json in the app (brand and generic names with
/// their usual US forms and strengths, public-domain labelling data, built by .github/med-names/build.py). Nothing typed
/// is sent anywhere. Matches by the start of the name or of any word in it, then by spelling that is one or two letters
/// off ("skyrizzi", "metfromin"). Android's MedNames.kt follows the same rules and the same tests.
struct MedName: Decodable, Equatable, Hashable {
    let n: String          // name as written ("Skyrizi", "risankizumab")
    let k: String          // "b" brand, "g" generic
    let o: [String]        // its generic (a brand) or its brands (a generic)
    let s: [String]        // strengths on the pack
    let f: [String]        // forms ("auto-injector", "tablet")
    var name: String { n }
    var isBrand: Bool { k == "b" }
    /// "risankizumab · auto-injector" — the line under a suggestion.
    var detail: String { ([o.first].compactMap { $0 } + [f.first].compactMap { $0 }).joined(separator: " · ") }
}

enum MedNames {
    private struct File: Decodable { let names: [MedName] }
    /// Read once, the first time someone types (about 1,100 names, 110 KB).
    nonisolated(unsafe) private static var cache: [MedName]?
    private static let lock = NSLock()
    static var all: [MedName] {
        lock.lock(); defer { lock.unlock() }
        if let cache { return cache }
        let list = Bundle.main.url(forResource: "med-names", withExtension: "json").flatMap { try? Data(contentsOf: $0) }
            .flatMap { try? JSONDecoder().decode(File.self, from: $0).names } ?? []
        cache = list
        return list
    }

    /// Lower case, no accents, letters and digits only (spaces kept between words).
    static func fold(_ s: String) -> String {
        let f = s.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: Locale(identifier: "en_US")).lowercased()
        return String(f.map { $0.isLetter || $0.isNumber ? $0 : " " }).split(separator: " ").joined(separator: " ")
    }

    /// Letters apart, counting a swap of two neighbours as one (Damerau–Levenshtein, optimal string alignment).
    static func distance(_ a: String, _ b: String) -> Int {
        let a = Array(a), b = Array(b)
        if a.isEmpty { return b.count }; if b.isEmpty { return a.count }
        var d = Array(repeating: Array(repeating: 0, count: b.count + 1), count: a.count + 1)
        for i in 0...a.count { d[i][0] = i }; for j in 0...b.count { d[0][j] = j }
        for i in 1...a.count {
            for j in 1...b.count {
                let cost = a[i - 1] == b[j - 1] ? 0 : 1
                d[i][j] = min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if i > 1, j > 1, a[i - 1] == b[j - 2], a[i - 2] == b[j - 1] { d[i][j] = min(d[i][j], d[i - 2][j - 2] + 1) }
            }
        }
        return d[a.count][b.count]
    }

    /// How many letters may be off for a query this long: none under 4, one up to 5, two from 6.
    static func slack(_ count: Int) -> Int { count < 4 ? 0 : count <= 5 ? 1 : 2 }

    /// The score of one name for a query (lower is better), or nil when it doesn't match.
    /// 0 same name · 1 name starts with it · 2 a word in it starts with it · 3+ spelling off by that many letters.
    static func score(_ q: String, _ name: String) -> Int? {
        let n = fold(name)
        if n == q { return 0 }
        if n.hasPrefix(q) { return 1 }
        let words = n.split(separator: " ").map(String.init)
        if words.dropFirst().contains(where: { $0.hasPrefix(q) }) { return 2 }
        let k = slack(q.count); guard k > 0 else { return nil }
        var best = Int.max
        for w in [n] + words.dropFirst() {
            // The query against the same length of the name, and one letter either side (a missed or doubled letter).
            for len in Swift.max(1, q.count - 1)...(q.count + 1) where len <= w.count {
                best = Swift.min(best, distance(q, String(w.prefix(len))))
            }
            if q.count > w.count { best = Swift.min(best, distance(q, w)) }
        }
        return best <= k ? 3 + best : nil
    }

    /// The best few names for what's typed, best first: closer match, then brands before generics, then shorter.
    static func search(_ typed: String, in list: [MedName]? = nil, limit: Int = 6) -> [MedName] {
        let q = fold(typed)
        guard q.count >= 2 else { return [] }
        let pool = list ?? all
        return pool.compactMap { e in score(q, e.n).map { (e, $0) } }
            .sorted { a, b in
                if a.1 != b.1 { return a.1 < b.1 }
                if a.0.isBrand != b.0.isBrand { return a.0.isBrand }
                if a.0.n.count != b.0.n.count { return a.0.n.count < b.0.n.count }
                return a.0.n.lowercased() < b.0.n.lowercased()
            }
            .prefix(limit).map(\.0)
    }

    /// The exact entry for a name already in the field (any case), so its forms and strengths can be offered.
    static func entry(_ name: String, in list: [MedName]? = nil) -> MedName? {
        let q = fold(name); guard !q.isEmpty else { return nil }
        return (list ?? all).first { fold($0.n) == q }
    }

    /// The dose unit people count for a form: "auto-injector" → injection, "inhaler" → puff, "oral solution" → mL.
    static let units = ["tablet", "capsule", "mL", "injection", "puff", "drop", "patch", "spray", "units", "mg", "g", "sachet", "application"]
    static func unit(forForm form: String) -> String {
        let f = form.lowercased()
        if f.contains("insulin pen") { return "units" }
        if ["inject", "syringe", "pen", "cartridge", "vial", "infusion", "implant", "on-body", "kit"].contains(where: f.contains) { return "injection" }
        if f.contains("inhal") || f.contains("respimat") || f.contains("aerosol") { return "puff" }
        if f.contains("drop") { return "drop" }
        if f.contains("patch") { return "patch" }
        if f.contains("spray") { return "spray" }
        if f.contains("capsule") || f.contains("softgel") { return "capsule" }
        if f.contains("tablet") || f.contains("caplet") || f.contains("lozenge") || f.contains("gummy") || f.contains("film") || f.contains("gum") { return "tablet" }
        if f.contains("solution") || f.contains("suspension") || f.contains("syrup") || f.contains("elixir") { return "mL" }
        if f.contains("powder") || f.contains("granules") { return "sachet" }
        if f.contains("cream") || f.contains("ointment") || f.contains("gel") || f.contains("foam") || f.contains("wash") || f.contains("shampoo") { return "application" }
        return "tablet"
    }

    /// "1 tablet" → ("1", "tablet"); "2 puffs" → ("2", "puff"); "5 ml" → ("5", "mL"); anything else stays as it was typed.
    static func splitDose(_ dose: String) -> (amount: String, unit: String)? {
        let t = dose.trimmingCharacters(in: .whitespaces)
        guard let r = t.range(of: #"^[0-9]+(?:[.,][0-9]+)?|^½|^1/2"#, options: .regularExpression) else { return nil }
        let amount = String(t[r]), rest = t[r.upperBound...].trimmingCharacters(in: .whitespaces).lowercased()
        if rest.isEmpty { return (amount, "") }
        let single = rest.hasSuffix("s") && rest != "units" ? String(rest.dropLast()) : rest
        if let u = units.first(where: { $0.lowercased() == rest || $0.lowercased() == single }) { return (amount, u) }
        if single == "shot" || single == "jab" { return (amount, "injection") }
        return nil
    }

    /// "1" + "injection" → "1 injection"; "2" + "puff" → "2 puffs". The amount is what the person typed; Tenzy never suggests one.
    static func dose(amount: String, unit: String) -> String {
        let a = amount.trimmingCharacters(in: .whitespaces)
        guard !a.isEmpty else { return "" }
        guard !unit.isEmpty else { return a }
        let one = a == "1" || a == "½" || a == "1/2" || a.hasPrefix("0.") || a.hasPrefix("0,")
        let plural = one || ["mL", "mg", "g", "units"].contains(unit) ? unit : unit + (unit == "patch" ? "es" : "s")
        return "\(a) \(L(plural))"
    }
}

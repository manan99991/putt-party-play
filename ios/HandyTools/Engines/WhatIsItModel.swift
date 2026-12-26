import Foundation

/// The small reader that tells kinds of paper apart: a receipt from a restaurant bill, a menu from a price list, a contract from a letter, in the
/// nine languages. It looks at the words, at pieces of words (a misread letter doesn't throw it) and at how the page is laid out, and gives each
/// kind a chance between 0 and 1. It was trained on invented papers only (.github/what-lab/train); half a megabyte, a few thousandths of a second.
/// The steps are those of train/feats.py, one for one; change them together. Pure, so the same tests run on Linux and Android follows line by line.
struct WhatIsItModel: Sendable {
    /// One piece of writing and where it stands on the page: all 0...1, y down.
    struct Piece: Equatable, Sendable { var text: String; var x: Double; var y: Double; var w: Double; var h: Double }
    struct Page: Sendable { var pieces: [Piece]; var aspect = 0.75; var screenshot = false; var qr = false; var bar = false }

    let kinds: [String]
    private let dense: [[Float]], bias: [Float], scale: [Float], weights: [Int8], size: Int

    init?(data: Data) {
        let b = [UInt8](data)
        guard b.count > 16, b[0] == 0x54, b[1] == 0x57, b[2] == 0x49, b[3] == 0x31 else { return nil }
        func int(_ i: Int) -> Int { Int(b[i]) | Int(b[i + 1]) << 8 | Int(b[i + 2]) << 16 | Int(b[i + 3]) << 24 }
        let named = int(4), k = int(8), d = int(12); size = int(16); var at = 20
        guard b.count == at + named + 4 * (k * d + 2 * k) + size * k, d == Self.marks.count else { return nil }
        kinds = String(decoding: b[at..<(at + named)], as: UTF8.self).split(separator: " ").map(String.init); at += named
        func floats(_ n: Int) -> [Float] { defer { at += 4 * n }; return (0..<n).map { Float(bitPattern: UInt32(truncatingIfNeeded: int(at + 4 * $0))) } }
        let all = floats(k * d); dense = (0..<k).map { Array(all[($0 * d)..<(($0 + 1) * d)]) }
        bias = floats(k); scale = floats(k); weights = b[at...].map { Int8(bitPattern: $0) }
        guard kinds.count == k else { return nil }
    }

    static let shared: WhatIsItModel? = file("bin").flatMap(WhatIsItModel.init)
    /// The numbers are kept once, in the app; the Share sheet reads them from the app around it.
    static func file(_ ext: String) -> Data? {
        let b = Bundle.main; if let u = b.url(forResource: "whatisit", withExtension: ext) { return try? Data(contentsOf: u) }
        guard b.bundlePath.hasSuffix(".appex") else { return nil }
        return try? Data(contentsOf: b.bundleURL.deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("whatisit." + ext))
    }

    /// Each kind and its chance, likeliest first.
    func read(_ page: Page) -> [(kind: String, chance: Double)] {
        let (bag, d) = Self.look(page), n = kinds.count
        var z = (0..<n).map { k in Double(bias[k]) + zip(dense[k], d).reduce(0) { $0 + Double($1.0) * $1.1 } }
        for (i, v) in bag { for k in 0..<n { z[k] += Double(weights[i * n + k]) * Double(scale[k]) * v } }
        let top = z.max() ?? 0, e = z.map { exp($0 - top) }, sum = e.reduce(0, +)
        return zip(kinds, e).map { ($0, $1 / sum) }.sorted { $0.1 > $1.1 }
    }

    // MARK: what is looked at

    static let marks = ["bias", "rows", "words", "wordsPerRow", "prose", "moneyRows", "moneyMany", "moneyEnd", "currency", "percent", "dates", "times", "longNumber", "at", "web", "digits", "upper", "blanks", "boxes", "colon", "columns",
                        "bullets", "numbered", "question", "equals", "mrz", "title", "small", "big", "cover", "narrow", "tall", "wide", "twoSided", "days", "screenshot", "qr", "bar", "braces", "cjk", "deva", "short", "oneRow", "priceBig", "even", "leftEdge"]
    private static let days: [Set<String>] = ["mon tue wed thu fri sat sun", "monday tuesday wednesday thursday friday saturday sunday", "lun mar mié jue vie sáb dom", "lunes martes miércoles jueves viernes sábado domingo",
        "lun mar mer jeu ven sam dim", "lundi mardi mercredi jeudi vendredi samedi dimanche", "mo di mi do fr sa so", "montag dienstag mittwoch donnerstag freitag samstag sonntag",
        "lun mar mer gio ven sab dom", "lunedì martedì mercoledì giovedì venerdì sabato domenica", "seg ter qua qui sex sáb dom", "segunda terça quarta quinta sexta sábado domingo",
        "सोमवार मंगलवार बुधवार गुरुवार शुक्रवार शनिवार रविवार", "月 火 水 木 金 土 日", "周一 周二 周三 周四 周五 周六 周日", "星期一 星期二 星期三 星期四 星期五 星期六 星期日"].map { Set($0.split(separator: " ").map { fold(String($0)) }) }
    private static let currency: Set<String> = ["$", "€", "£", "¥", "₹", "₩", "￥", "円", "元"]
    private static let signs: Set<Unicode.Scalar> = Set("$€£¥₹₩￥%@#=?[]{}<>;_+*°§•☐✓".unicodeScalars)

    /// Lower case, without the marks on Latin letters; other scripts are left alone.
    static func fold(_ s: String) -> String {
        var u = String.UnicodeScalarView()
        for c in s.lowercased().decomposedStringWithCanonicalMapping.unicodeScalars where !(0x300...0x36F).contains(c.value) { u.append(c) }
        return String(u)
    }
    private static func cjk(_ c: Unicode.Scalar) -> Bool { (0x3040...0x30FF).contains(c.value) || (0x3400...0x9FFF).contains(c.value) || (0xAC00...0xD7AF).contains(c.value) }
    private static func deva(_ c: Unicode.Scalar) -> Bool { (0x900...0x97F).contains(c.value) }
    private static func digit(_ c: Unicode.Scalar) -> Bool { (48...57).contains(c.value) }
    private static func letter(_ c: Unicode.Scalar) -> Bool {
        switch c.properties.generalCategory { case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter: return true; default: return false }
    }

    /// Words, numbers as their shape ("#00", "#000", "#0+"), amounts as "#money", and every sign that means something.
    static func tokens(_ row: String) -> [String] {
        let s = Array(fold(row).unicodeScalars), n = s.count; var out: [String] = [], i = 0
        func text(_ a: Int, _ b: Int) -> String { var u = String.UnicodeScalarView(); u.append(contentsOf: s[a..<b]); return String(u) }
        while i < n {
            let c = s[i]
            if digit(c) {
                var j = i, digits = 0, seps = 0, last = -1, colon = false, slash = false, dash = false, dot = false
                while j < n, digit(s[j]) || (".,:/-".unicodeScalars.contains(s[j]) && j + 1 < n && digit(s[j + 1])) {
                    if digit(s[j]) { digits += 1 } else { seps += 1; last = j; switch s[j] { case ":": colon = true; case "/": slash = true; case "-": dash = true; case ".": dot = true; default: break } }
                    j += 1
                }
                let tail = last >= 0 ? j - last - 1 : 0, point = last >= 0 && (s[last] == "." || s[last] == ",")
                let k: String
                if colon { k = "#time" } else if seps >= 2, slash || dash || dot, digits <= 8, tail == 2 || tail == 4 { k = "#date" }
                else if seps == 1, slash { k = "#slash" } else if seps == 1, dash { k = "#range" }
                else if seps > 0, tail == 2, point { k = "#money" } else if seps > 0, tail == 3, point { k = "#thousand" } else if seps > 0 { k = "#point" }
                else { k = "#" + (digits < 5 ? String(repeating: "0", count: digits) : digits < 9 ? "0+" : "0++") }
                out.append(k); i = j
            } else if cjk(c) { out.append(text(i, i + 1)); i += 1 }
            else if letter(c) || deva(c) {
                var j = i
                while j < n, letter(s[j]) || deva(s[j]) || (s[j] == "'" && j + 1 < n && letter(s[j + 1])), !cjk(s[j]) { j += 1 }
                out.append(text(i, j)); i = j
            } else { if signs.contains(c) { out.append(text(i, i + 1)) }; i += 1 }
        }
        return out
    }

    /// Pieces that stand side by side become one row, left to right.
    static func rows(_ pieces: [Piece]) -> [[Piece]] {
        let l = pieces.enumerated().sorted { a, b in let p = a.element.y + a.element.h / 2, q = b.element.y + b.element.h / 2; return p != q ? p < q : a.element.x != b.element.x ? a.element.x < b.element.x : a.offset < b.offset }.map(\.element)
        var out: [(mid: Double, h: Double, parts: [Piece])] = []
        for p in l {
            let mid = p.y + p.h / 2; var best: Int?
            for r in max(0, out.count - 6)..<out.count where abs(out[r].mid - mid) < 0.5 * min(out[r].h, p.h) && out[r].parts.allSatisfy({ p.x >= $0.x + $0.w - 0.01 || p.x + p.w <= $0.x + 0.01 }) { best = r }
            if let r = best { out[r].parts.append(p); out[r].mid = out[r].parts.reduce(0) { $0 + $1.y + $1.h / 2 } / Double(out[r].parts.count) } else { out.append((mid, p.h, [p])) }
        }
        return out.map { $0.parts.enumerated().sorted { $0.element.x != $1.element.x ? $0.element.x < $1.element.x : $0.offset < $1.offset }.map(\.element) }
    }

    static func fnv(_ s: String) -> Int { var h: UInt32 = 2_166_136_261; for b in s.utf8 { h = (h ^ UInt32(b)) &* 16_777_619 }; return Int(h) }

    /// The places in the list of words with their weights, and the marks of the layout.
    static func look(_ page: Page, size: Int = 1 << 14) -> (bag: [Int: Double], marks: [Double]) {
        let lines = page.pieces.filter { !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        let r = rows(lines), t = r.map { $0.map { tokens($0.text) } }, flat = t.map { $0.flatMap { $0 } }, all = flat.flatMap { $0 }
        func cap(_ v: Double, _ m: Double) -> Double { min(1, v / m) }
        func sign(_ w: String) -> Bool { w.unicodeScalars.first.map { signs.contains($0) || $0 == "#" } ?? true }
        let n = Double(max(1, r.count)), words = all.filter { !sign($0) }
        let text = r.map { $0.map(\.text).joined(separator: " ") }, raw = text.joined(separator: "\n"), scalars = Array(raw.unicodeScalars)
        var f: [String: Double] = ["bias": 1]
        f["rows"] = cap(log1p(Double(r.count)), 4.2); f["words"] = cap(log1p(Double(words.count)), 6)
        let notWords: Set<Unicode.Scalar> = Set("#$€£¥₹%".unicodeScalars)
        let wl = flat.map { row in row.reduce(0.0) { sum, w in
            guard let c = w.unicodeScalars.first, !notWords.contains(c) else { return sum }
            return sum + (w.unicodeScalars.count == 1 && cjk(c) ? 0.6 : 1) } }
        f["wordsPerRow"] = cap(wl.reduce(0, +) / n, 12); f["prose"] = Double(wl.filter { $0 >= 7 }.count) / n; f["short"] = Double(wl.filter { $0 <= 2.5 }.count) / n
        let mr = flat.map { row in row.contains("#money") || row.contains("#thousand") || zip(row, row.dropFirst()).contains { (currency.contains($0) && $1.hasPrefix("#")) || (currency.contains($1) && $0.hasPrefix("#")) } }
        let priced = Double(mr.filter { $0 }.count)
        f["moneyRows"] = priced / n; f["moneyMany"] = cap(log1p(priced), 3.2)
        f["moneyEnd"] = Double(zip(mr, flat).filter { m, row in m && (row.last.map { $0.hasPrefix("#") || currency.contains($0) } ?? false) }.count) / n
        func count(_ k: Set<String>) -> Double { Double(all.filter { k.contains($0) }.count) }
        f["currency"] = cap(count(currency), 4); f["percent"] = cap(count(["%"]), 4); f["dates"] = cap(count(["#date"]), 5); f["times"] = cap(count(["#time", "#range"]), 8)
        f["longNumber"] = cap(count(["#0++"]), 3); f["at"] = cap(count(["@"]), 2)
        func times(_ needle: String, in s: String) -> Double { Double(s.components(separatedBy: needle).count - 1) }
        let low = raw.lowercased(); f["web"] = cap(times("http", in: low) + times("www", in: low) + times(".com", in: low), 2)
        let chars = scalars.filter { !$0.properties.isWhitespace }, m = Double(max(1, chars.count)), letters = chars.filter(letter)
        f["digits"] = Double(chars.filter(digit).count) / m; f["upper"] = Double(letters.filter { $0.properties.generalCategory == .uppercaseLetter }.count) / Double(max(1, letters.count))
        f["blanks"] = cap(Double(text.filter { $0.contains("___") || $0.contains("....") || $0.contains("-----") }.count), 6)
        f["boxes"] = cap(text.reduce(0) { $0 + times("[ ]", in: $1) + times("☐", in: $1) + times("□", in: $1) }, 4)
        f["colon"] = Double(text.filter { $0.contains(":") || $0.contains("：") }.count) / n; f["columns"] = Double(r.filter { $0.count >= 3 }.count) / n
        let first = text.map { Array($0.trimmingCharacters(in: .whitespacesAndNewlines).unicodeScalars) }, dots = Set("-•*·–☐□○✓".unicodeScalars)
        f["bullets"] = Double(first.filter { $0.count > 1 && dots.contains($0[0]) }.count) / n
        f["numbered"] = Double(first.filter { t in
            let i = t.prefix { digit($0) }.count
            return i > 0 && i <= 2 && i < t.count && (t[i] == "." || t[i] == ")") && (i + 1 == t.count || t[i + 1] == " ") }.count) / n
        f["question"] = cap(times("?", in: raw) + times("？", in: raw) + times("¿", in: raw), 3); f["equals"] = cap(times("=", in: raw), 4)
        f["mrz"] = (raw.contains("<<") || raw.contains("«")) && Double(chars.filter { $0 == "<" }.count + 2 * chars.filter { $0 == "«" }.count) >= 6 ? 1 : 0
        let hs = lines.isEmpty ? [0.02] : lines.map(\.h).sorted(), med = hs[hs.count / 2]
        f["title"] = cap(max(0, (hs.last ?? 0) / max(med, 1e-6) - 1), 4); f["small"] = 1 - cap(med, 0.05); f["big"] = cap(hs.last ?? 0, 0.25)
        f["cover"] = cap(lines.reduce(0) { $0 + $1.w * $1.h }, 0.5)
        let x0 = lines.map(\.x).min() ?? 0, x1 = lines.map { $0.x + $0.w }.max() ?? 1, y0 = lines.map(\.y).min() ?? 0, y1 = lines.map { $0.y + $0.h }.max() ?? 1
        let shape = (x1 - x0) * page.aspect / max(1e-3, y1 - y0); f["narrow"] = shape < 0.55 ? 1 : 0; f["tall"] = cap(1 / max(shape, 0.05), 4); f["wide"] = cap(shape, 3)
        let left = Double(lines.filter { $0.x < x0 + 0.12 * (x1 - x0) }.count), right = Double(lines.filter { $0.x + $0.w > x1 - 0.06 * (x1 - x0) && $0.x > x0 + 0.25 * (x1 - x0) }.count), alone = Double(r.filter { $0.count == 1 }.count), many = Double(max(1, lines.count))
        f["twoSided"] = min(left, right) / many * 2 * alone / n; f["leftEdge"] = left / many
        let ws = Set(all); f["days"] = Double(days.map { $0.intersection(ws).count }.max() ?? 0) / 7
        f["screenshot"] = page.screenshot ? 1 : 0; f["qr"] = page.qr ? 1 : 0; f["bar"] = page.bar ? 1 : 0
        let braces = Set("{};()=".unicodeScalars); f["braces"] = cap(Double(scalars.filter { braces.contains($0) }.count), 12)
        f["cjk"] = Double(chars.filter(cjk).count) / m; f["deva"] = Double(chars.filter(deva).count) / m; f["oneRow"] = r.count <= 2 ? 1 : 0
        var tallest = 0, most = -1.0; for (i, row) in r.enumerated() { let h = row.map(\.h).max() ?? 0; if h > most { most = h; tallest = i } }
        f["priceBig"] = !r.isEmpty && mr[tallest] ? 1 : 0
        let w = lines.map(\.w), mean = w.reduce(0, +) / many; f["even"] = 1 - cap((w.reduce(0) { $0 + ($1 - mean) * ($1 - mean) } / many).squareRoot() / max(mean, 1e-6), 1)
        // Words, pairs, and pieces of longer words.
        var bag: [Int: Double] = [:]
        func add(_ k: String, _ v: Double = 1) { let i = fnv(k) & (size - 1); bag[i] = max(bag[i] ?? 0, v) }
        for row in t {
            for p in row {
                for (i, w) in p.enumerated() {
                    add("w" + w); if i > 0 { add("b" + p[i - 1] + " " + w) }
                    let u = Array(w.unicodeScalars)
                    if u.count >= 5, u[0] != "#" { for j in 0..<(u.count - 3) { var s = String.UnicodeScalarView(); s.append(contentsOf: u[j..<(j + 4)]); add("c" + String(s), 0.5) } }
                }
            }
            if row.count > 1 { add("r" + (row[0].last ?? "") + "|" + (row.last?.last ?? "")) }
        }
        let norm = bag.isEmpty ? 1 : bag.values.reduce(0) { $0 + $1 * $1 }.squareRoot()
        return (bag.mapValues { $0 / norm * 4 }, marks.map { f[$0] ?? 0 })
    }
}

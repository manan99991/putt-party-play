import Foundation

/// A price list as a spreadsheet, out and in, and all prices raised or lowered at once.
extension PriceList {
    enum Round: String, CaseIterable, Identifiable {
        case cents, half, whole, ninetyNine
        var id: String { rawValue }
        var title: String { switch self { case .cents: return "To the cent"; case .half: return "To 0.50"; case .whole: return "To whole numbers"; case .ninetyNine: return "Ending in .99" } }
        func apply(_ v: Double) -> Double {
            switch self {
            case .cents: return (v * 100).rounded() / 100
            case .half: return max(0.5, (v * 2).rounded() / 2)
            case .whole: return max(1, v.rounded())
            case .ninetyNine: return max(0.99, (v + 0.01).rounded() - 0.01)
            }
        }
    }
    static func changed(_ items: [Item], by percent: Double, round: Round, group: String? = nil) -> [Item] {
        items.map { i in guard group == nil || (i.group ?? "") == group else { return i }; var n = i; n.price = round.apply(i.price * (1 + percent / 100)); return n }
    }
    /// In the order the groups first come up; things without one first.
    static func grouped(_ items: [Item]) -> [(name: String, items: [Item])] {
        var order: [String] = []
        for i in items { let g = i.group ?? ""; if !order.contains(g) { order.append(g) } }
        if let k = order.firstIndex(of: ""), k > 0 { order.remove(at: k); order.insert("", at: 0) }
        return order.map { g in (g, items.filter { ($0.group ?? "") == g }) }
    }

    static func csv(_ items: [Item]) -> String {
        func cell(_ s: String) -> String {
            // A name that begins like a formula stays text when a spreadsheet opens it.
            let t = s.first.map { "=+-@".contains($0) } == true ? "'" + s : s
            return t.contains(where: { ",\"\n\r".contains($0) }) ? "\"" + t.replacingOccurrences(of: "\"", with: "\"\"") + "\"" : t
        }
        return (["Group,Item,Unit,Price"] + items.map { [cell($0.group ?? ""), cell($0.name), cell($0.unit), String(format: "%.2f", $0.price)].joined(separator: ",") }).joined(separator: "\r\n") + "\r\n"
    }

    /// Rows of a spreadsheet file, whatever the separator, with line breaks inside quotes. Pure.
    static func rows(_ text: String) -> [[String]] {
        let t = text.replacingOccurrences(of: "\u{FEFF}", with: "").replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n")
        let head = t.prefix { $0 != "\n" }, sep: Character = ["\t", ";", ","].max { a, b in head.filter { $0 == a }.count < head.filter { $0 == b }.count } ?? ","
        var out: [[String]] = [], row: [String] = [], cell = "", quoted = false, it = t.makeIterator(), next = it.next()
        while let c = next {
            next = it.next()
            if quoted { if c == "\"" { if next == "\"" { cell.append(c); next = it.next() } else { quoted = false } } else { cell.append(c) } }
            else if c == "\"", cell.isEmpty { quoted = true }
            else if c == sep { row.append(cell); cell = "" }
            else if c == "\n" { row.append(cell); out.append(row); row = []; cell = "" }
            else { cell.append(c) }
        }
        if !cell.isEmpty || !row.isEmpty { row.append(cell); out.append(row) }
        return out.map { $0.map { $0.trimmingCharacters(in: .whitespaces) } }.filter { !$0.allSatisfy(\.isEmpty) }
    }

    /// The items in a spreadsheet, by its headings or, without any, by what the columns hold. `left`: rows with no price or no name.
    static func read(csv text: String) -> (items: [Item], left: Int) {
        var rs = rows(text); guard let first = rs.first else { return ([], 0) }
        func column(_ p: String) -> Int? { first.firstIndex { $0.range(of: "^(\(p))", options: [.regularExpression, .caseInsensitive]) != nil } }
        func price(_ s: String) -> Double? { s.contains(where: \.isNumber) && !s.contains("%") ? BillMoney.split(s).flatMap { $0.value > 0 ? $0.value : nil } : nil }
        var p = column("price|preis|precio|prix|prezzo|preço|cost|amount|rate|unit price|कीमत|価格|价格"), n = column("item|name|product|service|description|artikel|artículo|producto|servicio|article|prodotto|produto|serviço|नाम|品名|名称"), u = column("unit$|per$|einheit|unidad|unité|unità|unidade"), g = column("group|category|section|gruppe|kategorie|categor|catégorie|groupe|gruppo")
        if p != nil || n != nil { rs.removeFirst() } else { u = nil; g = nil }
        let width = rs.map(\.count).max() ?? 0
        func share(_ k: Int, _ ok: (String) -> Bool) -> Double { let f = rs.compactMap { $0.indices.contains(k) && !$0[k].isEmpty ? $0[k] : nil }; return f.isEmpty ? 0 : Double(f.filter(ok).count) / Double(max(1, rs.count)) }
        // The price is the last column that is money all the way down; the name the first that is words.
        if p == nil { p = (0..<width).last { k in k != n && share(k) { price($0) != nil && $0.filter(\.isLetter).count <= 3 } > 0.6 } }
        if n == nil { n = (0..<width).first { k in k != p && k != g && k != u && share(k) { $0.filter(\.isLetter).count > 1 } > 0.6 } }
        guard let p, let n else { return ([], rs.count) }
        func at(_ r: [String], _ k: Int?) -> String { k.flatMap { r.indices.contains($0) ? r[$0] : nil } ?? "" }
        var out: [Item] = []
        for r in rs { let name = at(r, n); if let v = price(at(r, p)), !name.isEmpty { out.append(Item(name: name.hasPrefix("'") ? String(name.dropFirst()) : name, price: v, unit: at(r, u), group: at(r, g).isEmpty ? nil : at(r, g))) } }
        return (out, rs.count - out.count)
    }
}

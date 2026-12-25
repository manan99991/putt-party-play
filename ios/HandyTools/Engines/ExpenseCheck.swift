import Foundation
import UIKit

/// What may never go into an expense sheet unseen, and when two rows are one receipt.
///
/// 22 Dec, Manan's sheet: the same receipt three times ("Hotel", "Shop Name", "Hotel", each 100.45 with 58.50 tax), two of them with
/// no date, and a total of 301.35.
enum ExpenseCheck {
    private static let placeholders: Set<String> = ["shopname", "storename", "businessname", "companyname", "yourcompany", "yourcompanyname", "yourbusiness", "yourlogo", "merchant",
        "merchantname", "sellername", "vendor", "vendorname", "restaurantname", "hotelname", "name", "address", "yourname", "receipt", "cashreceipt", "salesreceipt", "salereceipt", "invoice", "taxinvoice",
        "bill", "total", "subtotal", "na", "none", "unknown", "store", "shop", "company", "business", "loremipsum", "yourtexthere", "samplereceipt", "customercopy", "merchantcopy",
        "nombredelatienda", "nombredelaempresa", "recibo", "factura", "nomdumagasin", "nomdelentreprise", "recu", "facture", "geschaftsname", "firmenname", "quittung", "rechnung", "kassenbon",
        "nomedelnegozio", "nomeazienda", "ricevuta", "scontrino", "fattura", "nomedaloja", "nomedaempresa", "fatura", "दुकानकानाम", "रसीद", "店名", "会社名", "領収書", "レシート", "商店名称", "公司名称", "收据", "发票"]
    static func plain(_ s: String) -> String { s.folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: Locale(identifier: "en_US")).lowercased().filter { $0.isLetter || $0.isNumber } }
    /// The words of a blank form or a heading, not a shop's name.
    static func isPlaceholder(_ name: String) -> Bool {
        let p = plain(name); return !p.isEmpty && (placeholders.contains(p) || placeholders.contains(name.filter { !$0.isWhitespace }))
    }

    /// No sales tax or VAT anywhere is near 40% of the price before tax (Hungary's 27% is the highest).
    static func taxImpossible(_ tax: Double?, total: Double) -> Bool {
        guard let tax, tax > 0, total > 0 else { return false }
        return tax >= total || tax > 0.4 * (total - tax)
    }

    /// One row of an expense sheet, in plain values.
    struct Row: Equatable { var date: String; var merchant: String; var total: Double?; var tax: Double?; var number: String }
    static func row(_ fields: [String], header: [String]) -> Row {
        let d = Dictionary(zip(header, fields), uniquingKeysWith: { a, _ in a })
        func num(_ k: String) -> Double? { d[k].flatMap { Double($0.filter { $0.isNumber || $0 == "." || $0 == "-" }) } }
        return Row(date: (d["Date"] ?? "").trimmingCharacters(in: .whitespaces), merchant: d["Merchant"] ?? "", total: num("Total"), tax: num("Tax"), number: (d["Receipt #"] ?? "").trimmingCharacters(in: .whitespaces))
    }

    /// Two rows are one receipt when the money agrees to the cent, nothing says they're different days or numbers, and either the
    /// shop is the same (or wasn't read) or the tax agrees to the cent too: a second reading often gets the name wrong, hardly
    /// ever both amounts.
    static func same(_ a: Row, _ b: Row) -> Bool {
        guard let x = a.total, let y = b.total, abs(x - y) < 0.005 else { return false }
        if !a.date.isEmpty, !b.date.isEmpty, a.date != b.date { return false }
        if !a.number.isEmpty, !b.number.isEmpty { return plain(a.number) == plain(b.number) }
        if let t = a.tax, let u = b.tax, abs(t - u) > 0.005 { return false }
        let m = plain(a.merchant), n = plain(b.merchant)
        if m.isEmpty || n.isEmpty || isPlaceholder(a.merchant) || isPlaceholder(b.merchant) || m == n || (min(m.count, n.count) >= 4 && (m.contains(n) || n.contains(m))) { return true }
        if let t = a.tax, let u = b.tax, t > 0, abs(t - u) < 0.005 { return true }
        return false
    }

    /// How complete a row is: the best of a set of duplicates is the one kept.
    static func worth(_ r: Row) -> Int {
        (r.date.isEmpty ? 0 : 4) + (r.merchant.isEmpty || isPlaceholder(r.merchant) ? 0 : 4) + (r.number.isEmpty ? 0 : 1) + (r.tax != nil && !taxImpossible(r.tax, total: r.total ?? 0) ? 1 : 0)
    }

    /// Lines of a sheet that repeat a receipt already in it (0 is the header). The most complete one of each is kept, the earliest
    /// when they're alike.
    static func repeats(in csv: String) -> [Int] {
        let lines = csv.components(separatedBy: .newlines).filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
        guard let head = lines.first, RunningList.isExpenseHeader(head) else { return [] }
        let h = RunningList.fields(head), rows = lines.dropFirst().map { row(RunningList.fields($0), header: h) }
        var groups: [[Int]] = []
        for i in rows.indices {
            if let g = groups.firstIndex(where: { $0.allSatisfy { same(rows[$0], rows[i]) } }) { groups[g].append(i) } else { groups.append([i]) }
        }
        return groups.filter { $0.count > 1 }.flatMap { g -> [Int] in
            let best = g.max { a, b in worth(rows[a]) != worth(rows[b]) ? worth(rows[a]) < worth(rows[b]) : a > b }!
            return g.filter { $0 != best }.map { $0 + 1 }
        }.sorted()
    }
    static func without(_ lines: [Int], in csv: String) -> String {
        csv.components(separatedBy: .newlines).filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.enumerated().filter { !lines.contains($0.offset) }.map(\.element).joined(separator: "\n")
    }

    static func day(_ d: Date) -> String { let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd"; return f.string(from: d) }
    /// Rows about to be added, put right: never a blank date (the day it's added stands in), never a form's own words for a shop.
    static func tidied(_ fields: [String], header: [String], today: Date = Date()) -> [String] {
        var f = fields
        if let i = header.firstIndex(of: "Date"), i < f.count, f[i].trimmingCharacters(in: .whitespaces).isEmpty { f[i] = day(today) }
        if let i = header.firstIndex(of: "Merchant"), i < f.count, isPlaceholder(f[i]) { f[i] = "" }
        return f
    }

    // MARK: the picture itself

    /// What a picture looks like in 64 bits: light against the light next to it, on a 9 by 8 grid. Two photos of one receipt, or
    /// one saved twice, differ in a few bits; different pictures in about half.
    static func look(of img: UIImage) -> UInt64 {
        guard let cg = img.normalizedUp().cgImage else { return 0 }
        var px = [UInt8](repeating: 0, count: 72)
        px.withUnsafeMutableBytes { raw in
            guard let c = CGContext(data: raw.baseAddress, width: 9, height: 8, bitsPerComponent: 8, bytesPerRow: 9, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return }
            c.interpolationQuality = .high; c.draw(cg, in: CGRect(x: 0, y: 0, width: 9, height: 8))
        }
        var out: UInt64 = 0
        for y in 0..<8 { for x in 0..<8 where px[y * 9 + x] > px[y * 9 + x + 1] { out |= 1 << UInt64(y * 8 + x) } }
        return out
    }
    static func alike(_ a: UInt64?, _ b: UInt64?) -> Bool { guard let a, let b, a != 0, b != 0 else { return false }; return (a ^ b).nonzeroBitCount <= 8 }
}

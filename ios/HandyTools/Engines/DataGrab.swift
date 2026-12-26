import Foundation
import CoreGraphics

/// Turns OCR'd text into structured data without a model: receipts → line items + totals,
/// business cards → vCard, events → .ics, anything tabular → CSV. Rule-based, so it's testable and
/// works on every phone; an on-device model can refine it when present.
enum DataGrab {
    enum Kind: String { case receipt = "Receipt", card = "Business card", event = "Event", table = "Table", text = "Text" }

    struct Receipt: Equatable {
        /// One bought line: what it was, how many, the price of one, and the line's amount.
        struct Line: Equatable {
            var name: String; var qty: Double?; var unit: Double?; var amount: Double
            /// Only one price was printed on the line, so it may be the price of one rather than of all of them.
            var single = false
        }
        var merchant = ""; var date: Date?; var items: [(String, Double)] = []; var subtotal: Double?; var tax: Double?; var tip: Double?; var total: Double?; var currency = ""
        var number = ""          // the receipt or invoice number
        var payment = ""         // how it was paid, when the receipt says
        var taxRate: Double?     // e.g. 6.25 for "Sales Tax 6.25%"
        var lines: [Line] = []
        var off = 0.0            // discounts taken off the lines
        var added = false        // no line names a total: this one is the lines added up, and isn't taken for granted
        var doubt = false        // the total may begin with a misread currency sign, and nothing on the receipt settles it
        static func == (a: Receipt, b: Receipt) -> Bool { a.merchant == b.merchant && a.total == b.total && a.items.map(\.0) == b.items.map(\.0) }
    }
    struct Card: Equatable { var name = ""; var title = ""; var company = ""; var phones: [String] = []; var emails: [String] = []; var website = ""; var address = "" }
    struct Event: Equatable { var unsure = false; var title = ""; var start: Date?; var end: Date?; var location = ""; var notes = ""; var url = "" }

    // MARK: detect

    static func detect(_ given: String) -> Kind {
        let text = ReceiptWords.prepared(given)
        let lower = text.lowercased()
        let lines = text.split(whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        let moneyLines = lines.filter { $0.range(of: moneyPattern, options: .regularExpression) != nil }.count
        if headedTable(lines) { return .table }
        if lower.range(of: #"\b(total|subtotal|amount due|balance due|change|cash|visa|mastercard|receipt|thank you for)\b"#, options: .regularExpression) != nil, moneyLines >= 2 { return .receipt }
        let emails = matches(#"[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}"#, in: text, options: .caseInsensitive).count
        let phones = phoneNumbers(in: text).count
        if lines.count <= 14, (emails > 0 || phones > 0), moneyLines == 0, lower.range(of: #"\b(ceo|cto|manager|director|engineer|sales|consultant|founder|partner|agent|realtor|designer|developer|attorney|md|dds|llc|inc|ltd|gmbh|www\.|\.com)\b"#, options: .regularExpression) != nil { return .card }
        if dates(in: text).count >= 1, lower.range(of: #"\b(join us|invite|invitation|rsvp|meeting|webinar|concert|conference|workshop|party|appointment|doors|starts? at|pm|am|tickets?)\b"#, options: .regularExpression) != nil, moneyLines <= 2 { return .event }
        if lines.count >= 3, lines.filter({ columns($0).count >= 2 }).count >= Int(Double(lines.count) * 0.6) { return .table }
        if emails > 0 || phones > 0, lines.count <= 14 { return .card }
        return .text
    }

    /// Straight columns under a heading row ("Item  Qty  Price  Total"), with nothing that only a till prints: a table, not a receipt.
    static func headedTable(_ lines: [String]) -> Bool {
        guard lines.count >= 3, let h = lines.prefix(3).firstIndex(where: { l in
            let c = columns(l).map { $0.lowercased() }
            return c.count >= 3 && c.filter { ["item", "items", "qty", "quantity", "price", "unit price", "amount", "total", "description", "product", "name", "cost", "date", "category", "units", "sku"].contains($0) }.count >= 2 && !l.contains(where: \.isNumber)
        }) else { return false }
        let under = lines[(h + 1)...], wide = columns(lines[h]).count
        guard under.count >= 2, Double(under.filter { abs(columns($0).count - wide) <= 1 }.count) >= 0.6 * Double(under.count) else { return false }
        return lines.joined(separator: "\n").lowercased().range(of: #"\b(subtotal|sales tax|visa|mastercard|amex|debit|cash|change due|receipt|invoice|thank you)\b"#, options: .regularExpression) == nil
    }

    // MARK: receipt

    /// A price: "$12.50", "1,234.56", "1.234,56" — or a whole-number currency grouped in thousands, the way
    /// rupiah, won, yen and dong are printed ("60.000", "Rp 25.000", "1,250,000"). Dates and phone numbers
    /// ("11.02.2019", "555.123.4567") are not prices.
    static let moneyPattern = #"(?:R\$|[$€£₹¥₩]|USD|EUR|GBP|INR|CAD|AUD|IDR|Rp\.?)?\s?-?(?:(?<![\d.,/])\d{1,3}(?:[,.]?\d{3}){0,3}[.,]\d{2}\b(?![.,/]\d)|(?<![\d.,])\d{1,3}(?:[.,]\d{3})+(?![.,]?\d))"#

    /// Words that head a receipt but aren't the shop's name.
    private static let notAShop = #"^(receipt|sales receipt|cash receipt|receipt example|invoice|tax invoice|bill|from|bill to|ship to|sold to|customer( name| address)?|logo|date.*|invoice (number|no\.?)|receipt (number|no\.?|#)|description|qty|thank you.*|welcome.*|copy|duplicate|original)$"#
    private static let shopWord = #"\b(inc|llc|ltd|co|corp|company|store|shop|market|mart|cafe|café|coffee|restaurant|restoran|bar|grill|bakery|pharmacy|repair|services?|supply|hardware|foods?|kitchen|kitchenette|motors|garage|salon|studio|posters|stickers|outlet|sdn|bhd|s/b|enterprise|trading|holdings|furnishing|stationery|books?|petrol|grocer|electrical|supermarket|pvt|gmbh|plc|pty)\b"#
    /// Lines near the top that are never the shop: registration numbers, document titles, screenshot chrome.
    private static let notAShopLine = #"(co\.?\s*-?\s*re?g|company\s*(no|reg)|\bgst\b|\btax\s*invoice|order\s*number|\bcash\s*sale|receipt\s*example|^lot\b|^tel\b|^fax\b|google\.com|^\d{1,2}:\d{2}$|^(share|save|visit|done)$|\|)"#

    /// The camera often reads a printed digit as a look-alike letter inside a date ("0B/11/2022"): in a token shaped
    /// like a date, O→0, B→8, I/l→1, S→5, so the date is still found.
    static func ocrDigits(_ line: String) -> String {
        let ns = line as NSString
        guard let re = try? NSRegularExpression(pattern: #"\b[0-9OoBIlS]{1,4}[/.-][0-9OoBIlS]{1,2}[/.-][0-9OoBIlS]{2,4}\b"#) else { return line }
        var out = line
        for m in re.matches(in: line, range: NSRange(location: 0, length: ns.length)).reversed() {
            let tok = ns.substring(with: m.range)
            guard tok.filter(\.isNumber).count >= 4, tok.contains(where: \.isLetter) else { continue }
            let fixed = String(tok.map { c -> Character in ["O": "0", "o": "0", "B": "8", "I": "1", "l": "1", "S": "5"][c] ?? c })
            out = (out as NSString).replacingCharacters(in: m.range, with: fixed)
        }
        return out
    }

    /// The receipt as read, in whatever language it's printed. On a rupee receipt whose numbers don't agree, a "7" in front of an amount may
    /// be the ₹ sign: the reading in which the lines, the tax and the total agree is the right one, and without one the total is doubted.
    static func receipt(_ given: String) -> Receipt {
        // Camera junk put right first: "$12.0šł" is $12.00, an item code isn't part of the name, a tax flag isn't a word.
        let text = ReceiptFix.clean(ReceiptWords.prepared(given))
        var r = parsed(text)
        // A 7 most of all; and, as Android's reader gave for the same photos, a 1 or another digit. Only when the sums then agree.
        for d in ["7", "1", "2", "4", "3"] {
            let sevens = ReceiptWords.signs(text, digit: d); guard !sevens.isEmpty else { continue }
            if agrees(r), !r.added {
                // It adds up as printed. If it also adds up with the digit taken for the sign, nothing on the paper decides: it's asked.
                // The other amounts show their sign (as ₹, R, F…) and every one without starts with a 7: then the 7 is the sign.
                if d == "7", ReceiptWords.onlySevensLackASign(text), case let other = parsed(ReceiptWords.without(sevens, in: text)), agrees(other), !other.added { r = other; break }
                if d == "7", let t = r.total, String(format: "%.2f", t).hasPrefix("7"), case let other = parsed(ReceiptWords.without(sevens, in: text)), agrees(other), other.total != r.total { r.doubt = true }
                break
            }
            if sevens.count <= (d == "7" ? 7 : 4), let better = (1..<(1 << sevens.count)).sorted(by: { $0.nonzeroBitCount > $1.nonzeroBitCount }).lazy
                .map({ m in parsed(ReceiptWords.without(sevens.indices.filter { m >> $0 & 1 == 1 }.map { sevens[$0] }, in: text)) }).first(where: { agrees($0) && !$0.added }) { r = better; break }
            else if sevens.count > (d == "7" ? 7 : 4), case let all = parsed(ReceiptWords.without(sevens, in: text)), agrees(all), !all.added { r = all; break }
            else if d == "7", let t = r.total, String(format: "%.2f", t).hasPrefix("7") { r.doubt = true }
        }
        // One price per line that is the price of ONE: five at 5.60 is 28.00, when only that reading adds up.
        r = ReceiptFix.unitPricesSettled(r)
        if let c = ReceiptWords.currency(given) { r.currency = c }
        return r
    }
    /// Something on the receipt bears the total out: the lines add up to it, or the subtotal and tax do.
    static func agrees(_ r: Receipt) -> Bool {
        guard let t = r.total, t > 0 else { return false }
        let items = r.lines.map(\.amount).reduce(0, +), extra = (r.tax ?? 0) + (r.tip ?? 0)
        let near = { (a: Double) in abs(a - t) <= 0.02 }
        if !r.lines.isEmpty { return near(items) || near(items + extra) || near(items - r.off) || near(items - r.off + extra) || abs(items + extra - r.off - t) <= 0.5 && isWhole(t) }
        if let s = r.subtotal { return near(s + extra) || near(s + extra - r.off) }
        return false
    }
    private static func isWhole(_ t: Double) -> Bool { abs(t - t.rounded()) < 0.001 }     // rounded to a full rupee, yen or franc at the till

    private static func parsed(_ text: String) -> Receipt {
        var r = Receipt()
        let lines = text.split(whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        let flat = lines.map { ocrDigits(columns($0).joined(separator: " ")) }

        // The shop: right after "From", else the first top line that names a business, else the first plain line.
        // A business name can sit below a logo, a title or (in a screenshot) the browser bar: look a little further
        // for one that says it's a business, but take a plain line only from the very top.
        // A line with a price on it is something bought, never the shop: "COFFEE  $3.25" was once taken for one. (23 Dec)
        let priced = lines.map { $0.range(of: moneyPattern, options: .regularExpression) != nil }
        let topCells = lines.prefix(min(25, priced.firstIndex(of: true) ?? 25)).map { columns($0).first ?? $0 }
        let firstCells = zip(lines, priced).prefix(10).filter { !$0.1 }.map { columns($0.0).first ?? $0.0 }
        func shopLike(_ l: String) -> Bool {
            let low = l.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: " :#"))
            return l.count > 2 && l.range(of: moneyPattern, options: .regularExpression) == nil && l.range(of: #"^\d"#, options: .regularExpression) == nil
                && low.range(of: notAShop, options: .regularExpression) == nil && low.range(of: notAShopLine, options: .regularExpression) == nil
                && !low.contains("@") && !low.contains("www") && l.filter(\.isLetter).count >= 3
        }
        if let i = firstCells.firstIndex(where: { $0.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: " :")) == "from" }), i + 1 < firstCells.count, shopLike(firstCells[i + 1]) {
            r.merchant = firstCells[i + 1]
        } else {
            r.merchant = topCells.first { shopLike($0) && $0.range(of: shopWord, options: [.regularExpression, .caseInsensitive]) != nil }
                ?? firstCells.first(where: shopLike) ?? ""
        }

        // The date: one labelled as the receipt's or sale's date wins; a due date never does.
        let dated = flat.filter { !$0.lowercased().contains("due") }
        // Day or month first? A date on the receipt that can only be one way decides (26/02/2019 → day first);
        // else where the receipt is from (ringgit, GST, VAT, pounds, euros, rupees print day first).
        let order = numericDateOrder(in: text)
        let dayFirst: Bool? = order ?? (text.range(of: #"\bRM\s?\d|SDN\.?\s?BHD|\bGST\b|\bVAT\b|£|€|₹|\bS/B\b"#, options: [.regularExpression, .caseInsensitive]) != nil ? true : ReceiptWords.dayFirst(text))
        func receiptDates(_ l: String) -> [Date] {
            let printed = printedDates(in: l, dayFirst: dayFirst)
            return printed.isEmpty ? calendarDates(in: l) : printed
        }
        r.date = dated.first { $0.lowercased().contains("date") && !receiptDates($0).isEmpty }.flatMap { receiptDates($0).first }
            ?? dated.lazy.compactMap { receiptDates($0).first }.first
        // A receipt isn't from the future: where the date can be read both ways and this way it would be, it's the other way.
        if order == nil, let d = r.date, d > Date().addingTimeInterval(86_400) {
            let other = dated.lazy.compactMap { l in printedDates(in: l, dayFirst: !(dayFirst ?? monthsSecond)).first }.first
            if let other, other <= Date().addingTimeInterval(86_400), abs(other.timeIntervalSince(d)) < 400 * 86_400 { r.date = other }
        }
        if let m = matches(#"(?:receipt|invoice|order|transaction|ticket)\s*(?:#|no\.?|number|num)\s*[:#]?\s*[A-Z0-9][A-Z0-9-]{2,}"#, in: flat.joined(separator: "\n"), options: .caseInsensitive).first,
           let id = matches(#"[A-Z0-9][A-Z0-9-]{2,}$"#, in: m, options: .caseInsensitive).first { r.number = id }
        let low = text.lowercased()
        for (word, name) in [("visa", "Visa"), ("mastercard", "Mastercard"), ("amex", "Amex"), ("american express", "Amex"), ("discover", "Discover"),
                             ("apple pay", "Apple Pay"), ("google pay", "Google Pay"), ("debit", "Debit card"), ("credit", "Credit card"),
                             ("cash", "Cash"), ("cheque", "Check"), ("payment method: check", "Check")] where low.contains(word) { r.payment = name; break }
        if let sym = text.range(of: #"[$€£₹¥₩]|\bRp\b"#, options: .regularExpression) { r.currency = String(text[sym]) }

        var balance: Double?, strongTotal: Double?, roundedTotal: Double?, change: Double?, tendered: Double?
        // Two-column receipts often come out of the camera as all the labels, then all the amounts ("TOTAL / ROUND ADJ /
        // FINAL TOTAL" then "14.90 / 0.00 / 14.90"): each amount goes back beside its label (10 Dec: real receipts
        // 57% → 75% right on the total, held-out set; tools/receiptcheck).
        // Lines that are only punctuation (":" "=") or only a currency ("RM", "$") sit between a label and its amount.
        var rows = pairColumns(lines.filter { $0.range(of: #"^([\W_]+|RM|USD|MYR|[$€£₹¥])$"#, options: [.regularExpression, .caseInsensitive]) == nil })
        // "TOTAL" on one line and its amount alone on the next (columns read apart).
        for i in rows.indices.dropLast() where rows[i].range(of: #"^\s*(grand\s+)?total\b[^\d]*$"#, options: [.regularExpression, .caseInsensitive]) != nil
            && matches(moneyPattern, in: rows[i]).isEmpty {
            let next = rows[i + 1]
            if next.filter(\.isLetter).count <= 3, !matches(moneyPattern, in: next).isEmpty { rows[i] += "  " + next; rows[i + 1] = "" }
        }
        var summary = false
        for raw in rows where !raw.isEmpty {
            // A GST/tax summary table repeats the totals split by rate (excl. tax, tax, incl.): nothing in it is the bill
            // (10 Dec: "TOTAL AMOUNT 235.85" in the summary beat "TOTAL AMOUNT DUE 250.00").
            if raw.range(of: #"\b(gst|tax|vat)\s*(summary|analysis|breakdown)\b"#, options: [.regularExpression, .caseInsensitive]) != nil { summary = true; continue }
            if summary, raw.range(of: #"\b(cash|tendered|change|paid|card|visa)\b"#, options: [.regularExpression, .caseInsensitive]) == nil { continue }
            // A shop's registration number isn't an amount ("CNPJ 12.345.678/0001-90").
            if raw.range(of: #"\b(cnpj|cpf|cif|nif|siret|siren|abn|gstin|fssai|ust-?id(-?nr)?|steuer-?nr|uid|(vat|tax|gst|hst) (no|reg|id))\b|\bCHE-?\s?\d"#, options: [.regularExpression, .caseInsensitive]) != nil { continue }
            // A percentage is a rate, never a price ("Sales Tax 6.25%  9.06").
            let rate = matches(#"\d{1,2}(?:[.,]\d{1,3})?\s?%"#, in: raw).first
            let l = raw.replacingOccurrences(of: #"\d{1,2}(?:[.,]\d{1,3})?\s?%"#, with: " ", options: .regularExpression)
            let amounts = matches(moneyPattern, in: l).compactMap(amount)
            guard let amt = amounts.last else { continue }
            var cells = columns(l).map { $0.replacingOccurrences(of: moneyPattern, with: "", options: .regularExpression).trimmingCharacters(in: CharacterSet(charactersIn: " .:-\t$€£₹")) }.filter { !$0.isEmpty }
            var qty: Double?
            // "2 @ 3.49  6.98", "3 x $1.99", "2.31 lb @ 0.59/lb  1.36": how many and the price of one. A line with no words
            // of its own belongs to the item above it.
            if let at = ReceiptFix.atPrice(l) {
                let line = amounts.count >= 2 && abs(amt - at.unit) > 0.001 ? amt : ((at.qty * at.unit) * 100).rounded() / 100
                let words = ReceiptFix.withoutAt(cells.joined(separator: " ")).replacingOccurrences(of: #"^\d{1,3}\s+"#, with: "", options: .regularExpression)
                let bare = words.replacingOccurrences(of: #"(?i)\b(lb|lbs|kg|g|oz|ea|pcs?|wt)\b"#, with: "", options: .regularExpression)
                if bare.filter(\.isLetter).count < 2 {
                    if let last = r.lines.indices.last { r.lines[last] = Receipt.Line(name: r.lines[last].name, qty: at.qty, unit: at.unit, amount: line); r.items[r.items.count - 1].1 = line }
                    continue
                }
                let low = words.lowercased()
                if low.range(of: #"\b(total|subtotal|tax|vat|gst|change|cash|tendered|balance)\b"#, options: .regularExpression) == nil {
                    r.lines.append(Receipt.Line(name: words, qty: at.qty, unit: at.unit, amount: line)); r.items.append((words, line))
                    continue
                }
            }
            if let first = cells.first, let q = Double(first), q > 0, q < 1000, first.range(of: #"^\d{1,3}$"#, options: .regularExpression) != nil, cells.count > 1 { qty = q; cells.removeFirst() }
            else if cells.count == 1, amounts.count >= 2, let m = matches(#"^\d{1,3}\s+(?=\D)"#, in: cells[0]).first, let q = Double(m.trimmingCharacters(in: .whitespaces)), q > 0,
                    abs(q * amounts[amounts.count - 2] - amt) <= 0.02 {
                qty = q; cells[0] = String(cells[0].dropFirst(m.count))     // "2 New set of pedal arms 15.00 30.00" read as one piece
            }
            // "3 x Pens 1.99  5.97": the x after the quantity isn't part of the name.
            let label = cells.joined(separator: " ").trimmingCharacters(in: .whitespaces)
                .replacingOccurrences(of: qty == nil ? "^$" : #"^[x×@]\s+"#, with: "", options: .regularExpression)
            let lowLabel = label.lowercased()
            // Cash handed over, however it's worded ("ACCEPTED TOTAL 10.00" on a parking ticket is the note, not the bill).
            if lowLabel.range(of: #"\b(accepted|tendered|cash\s*received|amount\s*received|cash\s*paid)\b"#, options: .regularExpression) != nil { tendered = amt; continue }
            else if lowLabel.range(of: #"\b(sub ?total)\b"#, options: .regularExpression) != nil { r.subtotal = amt }
            // "GST 6%" or "Total GST" is tax; "Total Sales (Incl GST)" is the total.
            else if lowLabel.range(of: #"\b(tax|vat|gst|hst)\b"#, options: .regularExpression) != nil,
                    lowLabel.range(of: #"\btotal\b(?!\s*(gst|tax|vat|hst))"#, options: .regularExpression) == nil {
                r.tax = (r.tax ?? 0) + amt
                if let rate { r.taxRate = Double(rate.replacingOccurrences(of: "%", with: "").replacingOccurrences(of: ",", with: ".").trimmingCharacters(in: .whitespaces)) }
            }
            else if lowLabel.range(of: #"^\W*(?:\w+ )?(discounts?|coupons?|savings?|you saved|less)\b"#, options: .regularExpression) != nil { r.off += abs(amt); continue }
            else if lowLabel.range(of: #"^\W*rounding\b"#, options: .regularExpression) != nil { continue }
            else if lowLabel.range(of: #"\b(tip|gratuity)\b"#, options: .regularExpression) != nil { r.tip = amt }
            else if lowLabel.range(of: #"\btotal\b.*\b(due|payable)\b"#, options: .regularExpression) != nil, amt > 0 { strongTotal = max(strongTotal ?? 0, amt) }
            else if lowLabel.range(of: #"\b(balance due|balance|amount due)\b"#, options: .regularExpression) != nil { if amt > 0 { balance = amt } }
            else if lowLabel.range(of: #"\btotal\s*(qty|quantity|items?|discount|savings?|saved|gst|tax|vat|excl|exclusive|before)"#, options: .regularExpression) != nil { continue }
            else if lowLabel.range(of: #"\b(total after rounding|total amt rounded|rounded total|total rounded|total \(?rounded\)?|nett? total)\b"#, options: .regularExpression) != nil, amt > 0 {
                roundedTotal = amt      // the rounded figure is what was actually paid
            }
            else if lowLabel.range(of: #"\b(grand total|net total|final total|total amount|total payable|amount payable|total sales|total \(?incl|total due|nett?)\b"#, options: .regularExpression) != nil, amt > 0 {
                strongTotal = max(strongTotal ?? 0, amt)
            }
            else if lowLabel.range(of: #"\b(total|total paid|amount paid)\b"#, options: .regularExpression) != nil { if amt > 0 { r.total = max(r.total ?? 0, amt) } }
            else if lowLabel.range(of: #"\b(change|baki)\b"#, options: .regularExpression) != nil { change = amt; continue }
            else if lowLabel.range(of: #"\b(cash|tendered|tunai)\b"#, options: .regularExpression) != nil { tendered = amt; continue }
            else if lowLabel.range(of: #"\b(visa|mastercard|amex|card|auth|approval|paid)\b"#, options: .regularExpression) != nil { continue }
            // The whole total again, under it: how it was paid ("EFTPOS  $78.45"), not one more thing bought.
            else if !r.items.isEmpty, amt == strongTotal ?? r.total { continue }
            else if label.filter(\.isLetter).count >= 2, amt > 0, label.split(separator: " ").count <= 9,
                    lowLabel.range(of: #"\b(due date|p\.?o\.?|invoice|receipt (date|number|#))\b"#, options: .regularExpression) == nil {
                // "1  Front and rear brake cables  100.00  100.00": quantity, item, price of one, line amount.
                let unit = amounts.count >= 2 ? amounts[amounts.count - 2] : (qty.map { amt / max($0, 1) })
                r.lines.append(Receipt.Line(name: label, qty: qty, unit: unit, amount: amt, single: qty != nil && amounts.count < 2))
                r.items.append((label, amt))
            }
        }
        if let st = strongTotal { r.total = st }
        if let rt = roundedTotal { r.total = rt }
        // Cash given minus change is what was paid: settles a total misread or missing.
        if let t = tendered, let c = change, t > c {
            let paid = ((t - c) * 100).rounded() / 100
            if r.total == nil || (r.total.map { abs($0 - paid) > 0.01 && ($0 > t || $0 == 0) } ?? false) { r.total = paid }
        }
        if r.total == nil { r.total = balance }
        if r.total == nil, let s = r.subtotal { r.total = s + (r.tax ?? 0) + (r.tip ?? 0); r.added = true }
        if r.total == nil, !r.items.isEmpty { r.total = r.items.map(\.1).reduce(0, +); r.added = true }
        return r
    }

    /// A line that is only an amount ("14.90", "RM 5.10", "$3.30").
    static func moneyOnly(_ l: String) -> Bool {
        let t = l.trimmingCharacters(in: .whitespaces)
        guard let m = t.range(of: moneyPattern, options: .regularExpression) else { return false }
        let rest = t.replacingCharacters(in: m, with: "").replacingOccurrences(of: #"^(RM|USD|EUR|GBP)|[$€£₹¥\s]"#, with: "", options: .regularExpression)
        return rest.count <= 2 && rest.allSatisfy(\.isUppercase)
    }

    /// Labels read as one column and their amounts as the next: put each amount back beside its label, top to bottom.
    static func pairColumns(_ lines: [String]) -> [String] {
        var out = lines
        var i = 0
        while i < out.count {
            var j = i
            while j < out.count, matches(moneyPattern, in: out[j]).isEmpty, out[j].filter(\.isLetter).count >= 2, out[j].count <= 48 { j += 1 }
            let k = j - i
            if k >= 1 {
                var m = j
                while m < out.count, moneyOnly(out[m]) { m += 1 }
                if m - j >= 1, m - j >= k - 2 {
                    // Fewer amounts than labels: a count line at the top of the run ("QTY(S) : 13" before TOTAL / CASH /
                    // CHANGE) has no amount of its own, so the amounts start after it.
                    var off = 0
                    while off < k - (m - j), out[i + off].range(of: #"\b(items?|qty|qtys?|quantity|pcs)\b"#, options: [.regularExpression, .caseInsensitive]) != nil { off += 1 }
                    for n in 0..<min(k, m - j) { out[i + off + n] += "  " + out[j + n].trimmingCharacters(in: .whitespaces); out[j + n] = "" }
                    i = m; continue
                }
            }
            i = max(j, i + 1)
        }
        return out.filter { !$0.isEmpty }
    }

    // The last receipts read by a flow, so the result screen can show the whole receipt (shop, date, lines)
    // rather than just the spreadsheet text the step hands on.
    private static let memoLock = NSLock()
    private static var memo: [String: Receipt] = [:]
    static func remember(_ key: String, _ r: Receipt) {
        memoLock.lock(); defer { memoLock.unlock() }
        if memo.count > 20 { memo.removeAll() }
        memo[key] = r
    }
    private static var layout: [String: [String: CGFloat]] = [:]
    static func rememberHeights(_ text: String, _ h: [String: CGFloat]) {
        memoLock.lock(); defer { memoLock.unlock() }
        if layout.count > 20 { layout.removeAll() }
        layout[text] = h
    }
    static func heights(for text: String) -> [String: CGFloat] {
        memoLock.lock(); defer { memoLock.unlock() }
        return layout[text] ?? [:]
    }
    /// A receipt held back for a look: remembered under a key of its own, which the run page uses to show it.
    static func held(_ r: Receipt) -> String {
        let key = "review:" + UUID().uuidString
        remember(key, r)
        return key
    }
    /// The plain sentence for a held receipt: what to look at, said on the field itself.
    static func heldWords(_ key: String) -> String {
        let why = recalled(key).flatMap(check) ?? "Check the total against the receipt."
        return L(why) + " " + L("Fix it below and tap Add to sheet.")
    }
    static func recalled(_ key: String) -> Receipt? {
        memoLock.lock(); defer { memoLock.unlock() }
        return memo[key]
    }

    /// A plain sentence when the numbers on the receipt don't agree, so a misread is caught before it's filed.
    static func check(_ r: Receipt) -> String? {
        if r.doubt { return "Check this total: the currency sign may have been read as a 7. Compare it with the receipt." }
        if r.added { return "No line on it says which is the total, so this is the lines added up. Check it against the receipt." }
        if agrees(r) { return nil }
        let items = r.lines.map(\.amount).reduce(0, +)
        func money(_ v: Double) -> String { String(format: "%@%.2f", r.currency.isEmpty ? "" : r.currency, v) }
        if !r.lines.isEmpty, let s = r.subtotal, abs(items - s) > 0.02 { return "The items add up to \(money(items)), but the subtotal says \(money(s)). Check the lines below against the photo." }
        if let s = r.subtotal, let t = r.total, abs(s + (r.tax ?? 0) + (r.tip ?? 0) - t) > 0.02 { return "Subtotal plus tax comes to \(money(s + (r.tax ?? 0) + (r.tip ?? 0))), but the total says \(money(t))." }
        if r.subtotal == nil, !r.lines.isEmpty, let t = r.total, abs(items - t) > 0.02 { return "The items add up to \(money(items)), but the total says \(money(t))." }
        return nil
    }

    /// Before a receipt goes into a sheet (25 Nov, "utmost accuracy"): what stops it being added, and which fields
    /// to look at again. A missing or zero total, or numbers that don't add up, block it; a missing shop or date is
    /// only marked. Pure, so it is tested.
    static func entryProblems(_ r: Receipt) -> (block: String?, unsure: Set<String>) {
        var unsure = Set<String>()
        if r.merchant.trimmingCharacters(in: .whitespaces).isEmpty || ExpenseCheck.isPlaceholder(r.merchant) { unsure.insert("shop") }
        if r.date == nil { unsure.insert("date") }
        guard let t = r.total, t > 0 else { unsure.insert("total"); return ("No total was found. Type it in from the receipt before adding.", unsure) }
        if ExpenseCheck.taxImpossible(r.tax, total: t) { unsure.insert("tax"); return ("The tax is too big for this total. One of the two was read wrong: check them against the receipt.", unsure) }
        if let warn = check(r) { unsure.insert("total"); return (warn, unsure) }
        return (nil, unsure)
    }

    static func receiptCSV(_ r: Receipt) -> String {
        if r.lines.contains(where: { $0.qty != nil }) {
            return receiptRows(r).map { $0.map(csv).joined(separator: ",") }.joined(separator: "\n")
        }
        var rows = ["Item,Amount"]
        rows += r.items.map { "\(csv($0.0)),\(String(format: "%.2f", $0.1))" }
        if let s = r.subtotal { rows.append("Subtotal,\(String(format: "%.2f", s))") }
        if let t = r.tax { rows.append("Tax,\(String(format: "%.2f", t))") }
        if let t = r.tip { rows.append("Tip,\(String(format: "%.2f", t))") }
        if let t = r.total { rows.append("Total,\(String(format: "%.2f", t))") }
        return rows.joined(separator: "\n")
    }

    /// One row for an expense sheet.
    /// Reads like a receipt or invoice: at least two money amounts and a total, tax, paid or card line — and not a
    /// weekly board (day names across the top).
    static func looksLikeReceipt(_ given: String) -> Bool {
        let text = ReceiptWords.prepared(given)
        let lines = text.split(whereSeparator: \.isNewline).map(String.init)
        let money = lines.filter { $0.range(of: #"\d[.,]\d{2}\b"#, options: .regularExpression) != nil }.count
        let low = text.lowercased()
        let words = low.range(of: #"\b(total|subtotal|amount|tax|vat|gst|paid|cash|change|visa|mastercard|amex|debit|credit|balance|receipt|invoice)\b"#, options: .regularExpression) != nil
        let days = ["mon", "tue", "wed", "thu", "fri", "sat", "sun"].filter { low.range(of: "\\b\($0)\\b", options: .regularExpression) != nil }.count
        return money >= 2 && words && days < 4 && !statementOrMenu(low, lines)
    }

    static let typeIt = "Tenzy can't read this receipt: its language or its print. Type the shop, the date and the total from the photo."
    /// Three priced lines or more and a sign of a shop (a currency, a tax number), and not one word a receipt is known by.
    static func unreadableReceipt(_ given: String) -> Bool {
        let text = ReceiptWords.prepared(given), lines = text.split(whereSeparator: \.isNewline).map(String.init)
        guard !looksLikeReceipt(given), lines.filter({ $0.range(of: moneyPattern, options: .regularExpression) != nil }).count >= 4 else { return false }
        return ReceiptWords.isRupee(text) && !headedTable(lines)
    }

    /// A bank or card statement (many dated lines, or its own words) or a menu (many prices and nothing totalled): full of amounts, and
    /// never one purchase. (23 Dec, from the Android check: both were offered as receipts, ready to be added.)
    static func statementOrMenu(_ low: String, _ lines: [String]) -> Bool {
        if low.range(of: #"\b(statement (period|date|balance|of account)|account (summary|statement)|(opening|closing|beginning|ending|previous|available) balance|minimum payment)\b"#, options: .regularExpression) != nil { return true }
        let priced = lines.filter { $0.range(of: #"\d[.,]\d{2}\b"#, options: .regularExpression) != nil }
        let dated = priced.filter { $0.range(of: #"^\s*(\d{1,2}[/.-]\d{1,2}([/.-]\d{2,4})?|\d{4}-\d{2}-\d{2}|(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.? \d{1,2}|\d{1,2} (jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec))\b"#, options: [.regularExpression, .caseInsensitive]) != nil }
        if dated.count >= 4, dated.count * 2 >= priced.count { return true }
        let totalled = low.range(of: #"\b(sub-?\s?total|total|amount (due|paid)|balance due|to pay|paid|change( due)?|visa|mastercard|amex|receipt|invoice)\b"#, options: .regularExpression) != nil
        return priced.count >= 6 && !totalled
    }

    static func expenseRow(_ r: Receipt) -> String {
        let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd"
        return "Date,Merchant,Total,Tax,Currency\n\(r.date.map { f.string(from: $0) } ?? ""),\(csv(r.merchant)),\(r.total.map { String(format: "%.2f", $0) } ?? ""),\(r.tax.map { String(format: "%.2f", $0) } ?? ""),\(r.currency)"
    }

    private static func lastAmount(in line: String) -> Double? { matches(moneyPattern, in: line).last.flatMap(amount) }

    /// "$1,234.56" → 1234.56, "1.234,56" → 1234.56.
    private static func amount(_ money: String) -> Double? {
        var s = money.replacingOccurrences(of: #"[^\d.,-]"#, with: "", options: .regularExpression)
        // "1.234,56" → 1234.56 ; "1,234.56" → 1234.56
        if let c = s.lastIndex(of: ","), let d = s.lastIndex(of: "."), c > d { s = s.replacingOccurrences(of: ".", with: "").replacingOccurrences(of: ",", with: ".") }
        else if s.contains(","), !s.contains(".") , s.split(separator: ",").last?.count == 2 { s = s.replacingOccurrences(of: ",", with: ".") }
        else if !s.contains(","), s.range(of: #"^-?\d{1,3}(\.\d{3})+$"#, options: .regularExpression) != nil { s = s.replacingOccurrences(of: ".", with: "") }   // "60.000" → 60000
        else { s = s.replacingOccurrences(of: ",", with: "") }
        return Double(s)
    }

    // MARK: business card

    /// A card's text as cells: two-column cards ("Henrietta Mitchell    + Studio") are read as two pieces, not one
    /// line, and decorations ("+", "|", "•") are dropped. Row and column kept, so stacked lines can be joined.
    static func cardCells(_ text: String) -> [(row: Int, col: Int, text: String)] {
        var out: [(Int, Int, String)] = []
        for (r, raw) in text.split(whereSeparator: \.isNewline).enumerated() {
            let line = String(raw)
            let parts: [String]
            if line.contains("\t") { parts = line.components(separatedBy: "\t") }
            else if line.contains("|") { parts = line.components(separatedBy: "|") }
            else { parts = line.components(separatedBy: "  ") }
            var c = 0
            for p in parts {
                let t = p.trimmingCharacters(in: .whitespaces).trimmingCharacters(in: CharacterSet(charactersIn: "+•·|*~–—-").union(.whitespaces))
                guard !t.isEmpty else { continue }
                out.append((r, c, t)); c += 1
            }
        }
        return out
    }

    /// Words on a card that are nobody's name and no company: a social handle, a label, a template's own filler ("Company
    /// Name", "Your slogan here"), a slogan. 21 Dec, Manan's cards: names came out as Instagram handles, and "TAGLINE GOES
    /// HERE" or a slogan was saved as the company.
    enum CardNoise { case handle, label, filler, slogan }
    static func cardNoise(_ raw: String) -> CardNoise? {
        let t = raw.trimmingCharacters(in: .whitespaces)
        func has(_ p: String) -> Bool { t.range(of: p, options: [.regularExpression, .caseInsensitive]) != nil }
        let net = "(?:instagram|insta|ig|facebook|fb|twitter|tiktok|linkedin|snapchat|youtube|pinterest|behance|dribbble|whatsapp|wechat|telegram|skype|threads|github)"
        if t.contains("@") && !t.contains(" ") || has(#"^@\s*\S+"#) || has("^\(net)\\s*[:/@|-]") || has("^\(net)\\s+\\S+$") || has("^\(net)$") { return .handle }
        // One run-together word with an underscore, a leading slash or trailing numbers: brightpath_co, /sarahdesigns, janedoe88.
        if !t.contains(" "), has(#"^/?[a-z0-9.]*_[a-z0-9._]*$"#) || has(#"^/[a-z0-9._-]{3,}$"#) || t.range(of: #"^[a-z.]{4,}\d{1,4}$"#, options: .regularExpression) != nil { return .handle }
        if has(#"^(?:tel|telephone|phone|mobile|mob|cell|office|direct|fax|e-?mail|web|website|address|addr|p|t|m|f|e|w|a|scan me|scan here|follow us|find us|visit us|call us|contact|contact us|hours|open)\s*[:.]?$"#) { return .label }
        if has(#"\blorem\b|\bipsum\b|\b(?:goes|go) here\b|^(?:insert|enter|add)\s+(?:your|company|name|logo|text)"#)
            || has(#"^(?:your|the|my)?\s*(?:company|business|brand|studio|full|first|last|sur|sample|client|job|position|tag\s*line|slogan|motto|logo|real|website|street|city|state|address)\s*(?:name|title|tagline|slogan|logo|position|address|line\s*\d?|here|text|state|zip)?(?:\s+(?:here|surname|tagline|slogan|text))?$"#)
                && has(#"name|title|slogan|tag\s*line|motto|logo|here|position|address|\btext\b"#)
            || has(#"^(?:your|name)\s+(?:name|surname|here|last\s*name|company|business|logo|slogan|tagline)(?:\s+(?:here|name))?$"#) { return .filler }
        let words = t.lowercased().split { !($0.isLetter || $0 == "'" || $0 == "’") }.map(String.init)
        guard words.count >= 3 else { return has(#"^(?:since|est\.?|established)\s+\d{4}$"#) ? .slogan : nil }
        if has(#"\b(?:inc|llc|llp|ltd|limited|gmbh|corp|plc)\b\.?$"#) { return nil }
        let talk: Set<String> = ["your", "you", "we", "our", "us", "we're", "you're", "that", "is", "are", "every", "always", "where", "when", "because", "makes", "making",
                                 "it", "it's", "just", "never", "more", "than", "since", "with"]
        if words.contains(where: talk.contains) || t.hasSuffix("!") || t.hasSuffix("?") || t.hasSuffix(".") && words.count >= 4 { return .slogan }
        if t.hasPrefix("\"") || t.hasPrefix("“") || t.hasPrefix("'") && t.hasSuffix("'") { return .slogan }
        return nil
    }

    static func card(_ text: String) -> Card {
        var c = Card()
        let cells = cardCells(text)
        c.emails = matches(#"[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}"#, in: text, options: .caseInsensitive)
        c.phones = phoneNumbers(in: text)
        var noEmails = text
        for e in c.emails { noEmails = noEmails.replacingOccurrences(of: e, with: " ") }
        let sites = matches(#"(?:https?://)?(?:www\.)?[a-z0-9-]+(?:\.[a-z0-9-]+)*\.(?:com|net|org|io|co|ai|app|dev|uk|ca|au|de|fr|in|jp|us|biz|info|me)(?:/\S*)?"#, in: noEmails, options: .caseInsensitive)
        // The company's own site before a social profile (linkedin.com/in/…).
        let social = #"(linkedin|facebook|instagram|twitter|x|tiktok|youtube)\.com"#
        let own = sites.filter { $0.range(of: social, options: [.regularExpression, .caseInsensitive]) == nil }
        c.website = own.first { $0.lowercased().hasPrefix("www.") || $0.lowercased().hasPrefix("http") } ?? own.first ?? sites.first ?? ""
        // 10 Dec: more of the titles printed on real cards (a "Senior Account Executive" or "Pediatric Dentist" used to be
        // missed); degrees (PhD, MD, DDS) belong to the name line, not the title.
        let titleWords = #"\b(ceo|cto|cfo|coo|cmo|vp|svp|evp|president|chair|chairman|chairwoman|manager|director|head|lead|engineer|sales|consultant|founder|co-founder|partner|agent|realtor|designer|developer|attorney|lawyer|specialist|analyst|associate|officer|owner|principal|creative|artist|photographer|architect|accountant|broker|advisor|adviser|coach|therapist|editor|writer|producer|executive|account|dentist|doctor|physician|surgeon|nurse|pediatric|paediatric|professor|lecturer|teacher|chef|technician|administrator|assistant|representative|coordinator|supervisor|secretary|treasurer|recruiter|marketing|operations|strategist|scientist|researcher|pharmacist|veterinarian|counselor|counsellor|paralegal|notary|planner|stylist|trainer|instructor|controller|investor|curator|translator|interpreter|journalist|reporter|programmer|nutritionist|dietitian|optometrist|chiropractor|physiotherapist|psychologist|electrician|plumber|contractor|inspector|surveyor|appraiser|underwriter|banker|auditor|cashier|clerk|receptionist|ambassador|evangelist|intern|fellow|manager)\b"#
        let used = Set(c.emails + c.phones + [c.website]).filter { !$0.isEmpty }
        func isContact(_ t: String) -> Bool {
            used.contains { t.contains($0) } || t.range(of: #"^\+?[\d\s().-]{7,}$"#, options: .regularExpression) != nil || t.lowercased().hasPrefix("www.") || t.contains("@")
        }
        let street = #"(?:\d{1,6}|\d{1,3}(?:st|nd|rd|th)) [A-Za-z0-9 .,'-]{2,40}\b(?:Street|St|Avenue|Ave|Road|Rd|Boulevard|Blvd|Lane|Ln|Drive|Dr|Way|Suite|Ste|Floor|Court|Ct|Place|Pl|Square|Sq|Park|Marg|Nagar|Calle|Strasse|Straße|Rue|Via)\b|\b(?:Calle|Rue|Via|Avenida|Av\.) [A-Za-z0-9 .'-]{2,40}\d"#
        // A city line: "San Francisco, CA 94105", "Mumbai 400063", "Salford M3 5JZ", "28001 Madrid".
        let cityLine = #"^[A-Za-z .'-]+,\s*[A-Z]{2}\s+\d{5}(?:-\d{4})?$|^[A-Za-z .'-]{3,30},?\s+\d{6}$|^[A-Za-z .'-]{3,30},?\s+[A-Z]{1,2}\d[A-Z\d]?\s?\d[A-Z]{2}$|^\d{5}\s+[A-Za-z .'-]{3,30}$"#
        // The address: the street cell, plus the city line under it in the same column.
        var addressCells = Set<Int>()
        if let si = cells.firstIndex(where: { $0.text.range(of: street, options: .regularExpression) != nil }) {
            var addr = cells[si].text; addressCells.insert(si)
            if let ci = cells.firstIndex(where: { $0.row == cells[si].row + 1 && $0.col == cells[si].col }),
               cells[ci].text.range(of: #"\d{5}|,\s*[A-Z]{2}\b"#, options: .regularExpression) != nil || cells[ci].text.range(of: cityLine, options: .regularExpression) != nil {
                addr += (addr.hasSuffix(",") ? " " : " ") + cells[ci].text; addressCells.insert(ci)
            }
            c.address = addr
        } else if let ci = cells.firstIndex(where: { $0.text.range(of: cityLine, options: .regularExpression) != nil }) {
            c.address = cells[ci].text; addressCells.insert(ci)
        }
        // A slogan-shaped line is still the company when it spells the company's own web or email address.
        func bare(_ s: String) -> String { s.lowercased().filter { $0.isLetter || $0.isNumber } }
        var hosts: [String] = c.emails.compactMap { $0.split(separator: "@").last.map(String.init) }
        hosts.append(c.website.lowercased().replacingOccurrences(of: #"^(?:https?://)?(?:www\.)?"#, with: "", options: .regularExpression))
        let ownNames: [String] = hosts.compactMap { $0.split(separator: ".").first.map { bare(String($0)) } }.filter { $0.count >= 4 }
        func noise(_ t: String) -> Bool {
            switch cardNoise(t) {
            case nil: return false
            case .slogan: return !ownNames.contains(bare(t))
            default: return true
            }
        }
        let candidates = cells.indices.filter { !addressCells.contains($0) && !isContact(cells[$0].text) && cells[$0].text.filter(\.isLetter).count >= 2 && !noise(cells[$0].text) }
        func cell(_ i: Int) -> String { cells[i].text }
        let companyWord = #"\b(inc|llc|llp|plc|ltd|limited|gmbh|ag|sa|corp|corporation|incorporated|co\.|company|group|studio|studios|labs|partners|agency|solutions|technologies|technology|consulting|robotics|systems|bank|university|college|school|academy|institute|hospital|clinic|dental|medical|health|healthcare|pharmacy|design|media|realty|properties|law|associates|& co|enterprises|holdings|industries|international|global|services|ventures|capital|foods|motors|builders|construction|restaurant|cafe|café|bakery|salon|spa|fitness|foundation|church|hotel|travel|insurance|logistics|electric|plumbing|auto|automotive|software|networks|analytics|digital|marketing|communications|productions|records|publishing|press|architects|engineering|energy|pharma|biotech|bio)\b"#
        let personLike = #"^(?:dr\.?\s+|mr\.?\s+|mrs\.?\s+|ms\.?\s+)?[A-Z][a-zA-Z'’.-]+(?: [A-Z][a-zA-Z'’.-]+){1,3}(?:,?\s+(?i:phd|ph\.d\.|md|m\.d\.|dds|dmd|esq\.?|cpa|mba|rn|jr\.?|sr\.?|ii|iii|pe|pmp|cfa))*$"#
        // The company's name usually matches its email address: sarah@brightpath.co → "BrightPath"; tom@blueoceanrealty.com
        // → "BLUE OCEAN" + "REALTY" printed on two lines.
        let generic: Set<String> = ["gmail", "yahoo", "outlook", "hotmail", "icloud", "aol", "proton", "protonmail", "live", "msn", "me", "mac", "gmx", "mail"]
        var domainCompany: [Int] = []
        if let domain = c.emails.first?.split(separator: "@").last?.split(separator: ".").first.map({ String($0).lowercased().replacingOccurrences(of: "-", with: "") }),
           !generic.contains(domain), domain.count >= 3 {
            let squash: (String) -> String = { $0.lowercased().filter { $0.isLetter || $0.isNumber } }
            search: for start in candidates.indices {
                var joined = ""
                for len in 1...3 where start + len <= candidates.count {
                    let idx = candidates[start + len - 1]
                    if len > 1, cells[idx].row != cells[candidates[start + len - 2]].row + 1 { break }
                    joined += squash(cell(idx))
                    // A person's own name is never the company, even on a personal domain (jane@janedoe.com).
                    let looksLikeAPerson = cell(idx).range(of: personLike, options: .regularExpression) != nil && cell(idx).range(of: companyWord, options: [.regularExpression, .caseInsensitive]) == nil
                    // …unless someone else is named on the card: "Every Little Thing" over "Nina Park" at everylittlething.com.
                    let someoneElse = candidates.contains { $0 != idx && cell($0).range(of: personLike, options: .regularExpression) != nil && cell($0).range(of: titleWords, options: [.regularExpression, .caseInsensitive]) == nil }
                    if looksLikeAPerson && len == 1 && !((joined == domain || domain.count >= 5 && joined.hasPrefix(domain)) && someoneElse) { continue }     // "Brightwave Solar" at brightwave.com, over "Maria Lopez"
                    if joined == domain || (len == 1 && domain.count >= 5 && joined.hasPrefix(domain)) {
                        domainCompany = Array(candidates[start..<(start + len)]); break search
                    }
                }
            }
        }
        let ti = candidates.first { !domainCompany.contains($0) && cell($0).range(of: titleWords, options: [.regularExpression, .caseInsensitive]) != nil
            && cell($0).split(separator: " ").count <= 6
            || (!domainCompany.contains($0) && cell($0).range(of: #"^(?:senior|sr\.?|junior|jr\.?|chief|head of|vice)\b"#, options: [.regularExpression, .caseInsensitive]) != nil) }
        c.title = ti.map(cell) ?? ""
        var ci = domainCompany.first ?? candidates.first { $0 != ti && cell($0).range(of: companyWord, options: [.regularExpression, .caseInsensitive]) != nil }
        if ci == nil { ci = candidates.first { $0 != ti && cell($0) == cell($0).uppercased() && cell($0).count > 3 && cell($0).range(of: personLike, options: .regularExpression) == nil } }
        var companyParts = Set<Int>()
        if domainCompany.count > 1 {
            c.company = domainCompany.map(cell).joined(separator: " "); companyParts = Set(domainCompany)
        } else if let k = ci {
            var name = cell(k); companyParts.insert(k)
            // A company name printed on two lines ("Studio" over "Salford") is one name.
            // But a person's name under the company ("STUDIO SALFORD" over "Henrietta Mitchell") is the person, not more company.
            if let below = candidates.first(where: { cells[$0].row == cells[k].row + 1 && cells[$0].col == cells[k].col && $0 != ti }),
               cell(below).split(separator: " ").count <= 3, cell(below).rangeOfCharacter(from: .decimalDigits) == nil,
               !(cell(below).range(of: personLike, options: .regularExpression) != nil && cell(below).range(of: companyWord, options: [.regularExpression, .caseInsensitive]) == nil
                 && cell(below) != cell(below).uppercased()),
               cell(below).range(of: titleWords, options: [.regularExpression, .caseInsensitive]) == nil {
                name += " " + cell(below); companyParts.insert(below)
            }
            c.company = name
        }
        let rest = candidates.filter { $0 != ti && !companyParts.contains($0) }
        // The person: the line that agrees with their email address (sarah.oconnor@…) before any other name-shaped line.
        let mailbox = (c.emails.first?.split(separator: "@").first).map { $0.lowercased() } ?? ""
        let mailLetters = mailbox.filter(\.isLetter)
        func agrees(_ i: Int) -> Bool {
            let w = cell(i).lowercased().split(separator: " ").map { $0.filter(\.isLetter) }.filter { $0.count >= 3 }
            return mailLetters.count >= 3 && w.contains { mailLetters.contains($0) }
        }
        let people = rest.filter { cell($0).range(of: personLike, options: .regularExpression) != nil }
        let plain = #"^\p{L}[\p{L}'’.-]*(?: \p{L}[\p{L}'’.-]*){1,3}$"#
        func ordinary(_ i: Int) -> Bool { cell(i).range(of: #"\b(?:the|of|and|to|in|for|a|an|on|at|by)\b"#, options: [.regularExpression, .caseInsensitive]) != nil }
        c.name = (people.first(where: agrees) ?? people.first ?? rest.first { cell($0).range(of: plain, options: .regularExpression) != nil && !ordinary($0) }
                  ?? rest.first { cell($0).split(separator: " ").count <= 5 && agrees($0) }).map(cell) ?? ""
        if c.name.isEmpty {
            // No readable name printed: first.last@ spells it, unless it's a shared mailbox.
            let parts = mailbox.split(whereSeparator: { $0 == "." || $0 == "_" })
            let shared: Set<String> = ["info", "hello", "contact", "sales", "support", "office", "admin", "team", "mail", "hi", "help", "billing", "service", "your", "name", "first", "last"]
            if parts.count == 2, parts.allSatisfy({ p in p.count >= 2 && p.allSatisfy(\.isLetter) && !shared.contains(String(p)) }) { c.name = parts.map { $0.capitalized }.joined(separator: " ") }
        }
        return c
    }

    /// A name in its parts: "Dr. Mia Lopez, DDS" is Mia Lopez, a doctor. The letters after a name were filed as the family name (24 Dec).
    static func person(_ name: String) -> (before: String, given: String, middle: String, family: String, after: String) {
        let letters = #"(?i)^(?:jr|sr|ii|iii|iv|esq|dds|dmd|dvm|ph\.?d|cpa|cfa|pmp|rn|psy\.?d|pharm\.?d|mba|b\.?sc|m\.?sc|ll\.?[bm])\.?$|^(?-i:M\.?D|J\.?D|P\.?E|MA|BA|FRCS|OBE)\.?$"#
        var w = name.replacingOccurrences(of: ",", with: " ").split(separator: " ").map(String.init), after: [String] = [], before: [String] = []
        while w.count > 1, let l = w.last, l.range(of: letters, options: .regularExpression) != nil { after.insert(w.removeLast(), at: 0) }
        while w.count > 1, let f = w.first, f.range(of: #"(?i)^(?:dr|mr|mrs|ms|miss|prof|rev)\.?$"#, options: .regularExpression) != nil { before.append(w.removeFirst()) }
        var family = w.count > 1 ? w.removeLast() : ""
        // "Maria de la Cruz", "Jan van den Berg": the small words belong to the family name.
        let small: Set<String> = ["de", "la", "las", "los", "del", "da", "do", "dos", "das", "di", "van", "von", "den", "der", "ter", "bin", "ibn", "al", "el", "le", "du", "st", "st."]
        while !family.isEmpty, w.count > 1, let l = w.last, small.contains(l.lowercased()) { family = w.removeLast() + " " + family }
        // "Jane R. Doe": the letter is a middle name, not part of the first one.
        var middle: [String] = []
        while w.count > 1, let l = w.last, l.range(of: #"^\p{L}\.?$"#, options: .regularExpression) != nil { middle.insert(w.removeLast(), at: 0) }
        return (before.joined(separator: " "), w.joined(separator: " "), middle.joined(separator: " "), family, after.joined(separator: " "))
    }

    static func vcard(_ c: Card) -> String {
        var v = ["BEGIN:VCARD", "VERSION:3.0"]
        let p = person(c.name)
        v.append("N:\(VCardText.safe(p.family));\(VCardText.safe(p.given));\(VCardText.safe(p.middle));\(VCardText.safe(p.before));\(VCardText.safe(p.after))")
        v.append("FN:\(VCardText.safe(c.name))")
        if !c.company.isEmpty { v.append("ORG:\(VCardText.safe(c.company))") }
        if !c.title.isEmpty { v.append("TITLE:\(VCardText.safe(c.title))") }
        for p in c.phones { v.append("TEL;TYPE=WORK,VOICE:\(p)") }
        for e in c.emails { v.append("EMAIL;TYPE=WORK:\(e)") }
        if !c.website.isEmpty { v.append("URL:\(c.website.hasPrefix("http") ? c.website : "https://" + c.website)") }
        if !c.address.isEmpty { v.append("ADR;TYPE=WORK:;;\(VCardText.safe(c.address));;;;") }
        v.append("END:VCARD")
        return v.joined(separator: "\r\n")
    }

    // MARK: event

    /// Stock-photo watermarks and print marks — never part of an event.
    static func isWatermark(_ l: String) -> Bool {
        let low = l.lowercased().split(whereSeparator: \.isWhitespace).joined(separator: " ")
        if ["shutterstock", "istock", "getty", "dreamstime", "adobe stock", "alamy", "123rf", "depositphotos", "vector eps", "image id"].contains(where: { low.contains($0) }) { return true }
        // "©" marks a credit line — unless the line carries a time or a day: posters set "WHEN © 9PM • 12 MARCH" with
        // icons the camera reads as ©, and dropping that line lost the event's date.
        if low.contains("©") {
            let when = low.range(of: #"\b\d{1,2}(:\d{2})?\s?(am|pm)\b|\b\d{1,2}\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)|\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?\s+\d{1,2}\b"#, options: .regularExpression) != nil
            return !when
        }
        return false
    }

    /// Pieces of stock-photo watermarks, however the camera split them.
    static func stripWatermark(_ l: String) -> String {
        l.replacingOccurrences(of: #"(?i)\b\S*(?:utterst|terstoc|dreamstim|istockph|gettyim|depositph|adobestoc|alamy)\S*\b"#, with: " ", options: .regularExpression)
            .replacingOccurrences(of: #"\s{2,}"#, with: "  ", options: .regularExpression)
    }

    /// "12 MARCH", "March 12", "Oct 20", "20th October" with no year → that day (the coming one).
    static func monthDay(in text: String, now: Date) -> Date? {
        let months = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"]
        let low = text.lowercased()
        let pats = [#"\b(\d{1,2})(?:st|nd|rd|th)?\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\b"#,
                    #"\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?\s+(\d{1,2})(?:st|nd|rd|th)?\b"#]
        for (i, p) in pats.enumerated() {
            guard let re = try? NSRegularExpression(pattern: p), let m = re.firstMatch(in: low, range: NSRange(low.startIndex..., in: low)) else { continue }
            let ns = low as NSString
            let a = ns.substring(with: m.range(at: 1)), b = ns.substring(with: m.range(at: 2))
            let dayS = i == 0 ? a : b, monS = i == 0 ? b : a
            guard let d = Int(dayS), (1...31).contains(d), let mi = months.firstIndex(of: String(monS.prefix(3))) else { continue }
            let cal = Calendar.current
            var c = cal.dateComponents([.year], from: now); c.month = mi + 1; c.day = d
            guard var date = cal.date(from: c) else { continue }
            if date < cal.startOfDay(for: now), let next = cal.date(byAdding: .year, value: 1, to: date) { date = next }
            return date
        }
        return nil
    }

    private static let eventWords = #"\b(dinner|party|festival|fest|concert|conference|workshop|meetup|meet-up|gala|fair|night|show|class|webinar|seminar|summit|expo|exhibition|tournament|match|game|race|run|walk|market|sale|launch|celebration|ceremony|service|wedding|birthday|reunion|fundraiser|auction|screening|recital|performance|tour|events?|dating|brunch|lunch|breakfast|open house|camp|retreat|talk|lecture)\b"#
    private static let venueWords = #"\b(hall|ballroom|auditorium|center|centre|park|theat(er|re)|stadium|arena|club|hotel|church|temple|school|library|room|gallery|museum|studio|bar|cafe|café|restaurant|garden|plaza|square|pavilion|venue|campus|field|beach)\b"#
    private static let timeRange = #"(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?\s*(?:-|–|—|to|until|till)\s*(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)"#
    private static let bareTimes = #"(?<![\d:./,$€£-])([01]?\d|2[0-3]):([0-5]\d)(?!:?\d|[%.]\d)(?:\s*(?:-|–|—|to|until|till)\s*([01]?\d|2[0-3]):([0-5]\d)(?!:?\d))?"#
    /// "2:30" for the dentist is the afternoon; "02:30", "9:30" and "19:45" are what they say.
    private static func plainTime(_ h: String, _ m: String) -> (Int, Int)? {
        guard let hh = Int(h), let mm = Int(m) else { return nil }
        return ((1...6).contains(hh) && !h.hasPrefix("0") ? hh + 12 : hh, mm)
    }
    private static let oneTime = #"\b(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)"#

    /// The one weekday a line names, when it gives no date in figures: 1 for Sunday.
    private static func weekday(_ l: String) -> Int? {
        let found = Rx.of(#"(?i)(?<!\p{L})(sun|mon|tue|wed|thu|fri|sat)(?:s|nes|rs|ur)?(?:day)?(?!\p{L})"#).all(l).map { $0[1].lowercased() }
        guard found.count == 1, !Rx.of(#"(?i)(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)\p{L}*\.? ?\d|\d(?:st|nd|rd|th)?(?: of)? ?(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)|\d{1,2}[./-]\d{1,2}"#).hit(l) else { return nil }
        return ["sun", "mon", "tue", "wed", "thu", "fri", "sat"].firstIndex(of: found[0]).map { $0 + 1 }
    }
    private static func squash(_ s: String) -> String { s.lowercased().filter { $0.isLetter || $0.isNumber } }
    /// An event from a poster, flyer or invite. `heights` (each piece of text → its printed height, from the
    /// photo) lets the biggest words become the title, the way a person reads a poster.
    static func event(_ text: String, heights: [String: CGFloat] = [:], now: Date = Date()) -> Event {
        var e = Event()
        // Stock watermarks are read in pieces ("utterstoc", "hutterstock") stuck to real words: cut them out.
        // "14 days from Nov 28" is 12 December. A line whose day isn't certain gives none: never the day it's counted from.
        var guessed: Set<String> = [], counted = false
        let text = text.split(separator: "\n", omittingEmptySubsequences: false).map { l -> String in
            let r = DayCount.read(String(l), now: now); counted = counted || r.counted
            if r.unclear { guessed.insert(squash(r.text)) }
            return r.text
        }.joined(separator: "\n")
        let lines = text.split(whereSeparator: \.isNewline).map { stripWatermark(String($0)).trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty && !isWatermark($0) }
        // Posters set the day and time between bullets and icons ("WHEN× © 9PM • 12 MARCH"): read them as spaces.
        let flat = lines.map { columns($0).joined(separator: " ").replacingOccurrences(of: #"[•·×©®™|◆●▪︎★☆]+"#, with: " ", options: .regularExpression)
            .replacingOccurrences(of: #"\s{2,}"#, with: " ", options: .regularExpression) }
        let cal = Calendar.current
        let hasYear = text.range(of: #"\b(19|20)\d{2}\b"#, options: .regularExpression) != nil

        // When: the day from the line that names it; the time (or time range) from wherever it's printed.
        func hm(_ h: String, _ m: String?, _ ap: String?) -> (Int, Int)? {
            guard var hh = Int(h), hh <= 23 else { return nil }
            let mm = Int(m ?? "") ?? 0
            let a = (ap ?? "").lowercased().replacingOccurrences(of: ".", with: "")
            if a == "pm", hh < 12 { hh += 12 }; if a == "am", hh == 12 { hh = 0 }
            return (hh, mm)
        }
        var startHM: (Int, Int)?, endHM: (Int, Int)?
        let certain = guessed.isEmpty ? flat : flat.filter { !guessed.contains(squash($0)) }; e.unsure = !guessed.isEmpty
        let joined = certain.joined(separator: "\n")
        if let re = try? NSRegularExpression(pattern: timeRange, options: .caseInsensitive),
           let m = re.firstMatch(in: joined, range: NSRange(joined.startIndex..., in: joined)) {
            func g(_ i: Int) -> String? { Range(m.range(at: i), in: joined).map { String(joined[$0]) } }
            endHM = hm(g(4) ?? "", g(5), g(6))
            startHM = hm(g(1) ?? "", g(2), g(3) ?? g(6))   // "6 - 8pm": the start shares the end's am/pm
        } else if let re = try? NSRegularExpression(pattern: oneTime, options: .caseInsensitive),
                  let m = re.firstMatch(in: joined, range: NSRange(joined.startIndex..., in: joined)) {
            func g(_ i: Int) -> String? { Range(m.range(at: i), in: joined).map { String(joined[$0]) } }
            startHM = hm(g(1) ?? "", g(2), g(3))
        } else if let m = Rx.of(bareTimes).find(joined) {
            // "9:30 - 11:00" and "9:30" with no am or pm. (24 Dec: the time was left out and the day came back whole.)
            startHM = plainTime(m[1], m[2])
            if !m[3].isEmpty { endHM = plainTime(m[3], m[4]); if let a = startHM, let b = endHM, a.0 >= 12, b.0 < 12, b.0 + 12 > a.0 { endHM = (b.0 + 12, b.1) } }
        } else if let m = Rx.of(#"(?i)(?<!\p{L})(noon|midday|midnight)(?!\p{L})"#).find(joined) { startHM = m[1].lowercased() == "midnight" ? (0, 0) : (12, 0) }
        var day: Date?
        var dayLine: Int?
        for (i, l) in flat.enumerated() where !l.lowercased().contains("rsvp") && !l.lowercased().contains("deadline") && !guessed.contains(squash(l)) {
            if let d = dateMatches(in: l, daysFirst: true).first?.date { day = d; dayLine = i; break }
        }
        if day == nil, let d = dateMatches(in: joined, daysFirst: true).first?.date { day = d }
        if day == nil, let d = monthDay(in: joined, now: now) { day = d }
        // "Before 5pm Saturday" is a Saturday: a weekday that's named, with no date beside it, is the next one of that name.
        if let i = dayLine, let d = day, let named = weekday(flat[i]), cal.component(.weekday, from: d) != named { day = cal.nextDate(after: cal.startOfDay(for: now).addingTimeInterval(-1), matching: DateComponents(weekday: named), matchingPolicy: .nextTime) ?? d }
        if var d = day {
            // "Saturday Oct 20" with no year is the next one, never one already gone.
            if !hasYear, d < cal.startOfDay(for: now), let next = cal.date(byAdding: .year, value: 1, to: d) { d = next }
            if let t = startHM {
                d = cal.date(bySettingHour: t.0, minute: t.1, second: 0, of: d) ?? d
                e.start = d
                if let et = endHM, var end = cal.date(bySettingHour: et.0, minute: et.1, second: 0, of: d) {
                    if end <= d { end = cal.date(byAdding: .day, value: 1, to: end) ?? end }   // ends after midnight
                    e.end = end
                } else { e.end = d.addingTimeInterval(2 * 3600) }
            } else {
                e.start = d
                let first = dateMatches(in: joined).first
                e.end = d.addingTimeInterval((first?.duration ?? 0) > 0 ? first!.duration : 3600)
            }
        }

        // How to reach them is never where it is: "Call 555-0142 to book a place", "RSVP at 415 555 0199".
        func reach(_ l: String) -> Bool {
            l.range(of: #"^\W*(?:call|phone|tel|text|ring|whatsapp|rsvp|fax|mobile|cell|contact|e-?mail)\b"#, options: [.regularExpression, .caseInsensitive]) != nil
                || l.range(of: #"(?:\+?\d[\s().-]?){9,}|@"#, options: .regularExpression) != nil && l.range(of: #"\b(?:street|st|avenue|ave|road|rd|lane|ln|hall|park|square|drive|way|plaza)\b"#, options: [.regularExpression, .caseInsensitive]) == nil
        }
        // Where: a labelled place, else a line with a street address, else one that names a venue.
        let labelled = flat.first { $0.range(of: #"^(where|location|venue|place|at)\b[:\s]"#, options: [.regularExpression, .caseInsensitive]) != nil && !reach($0) }
        if let l = labelled {
            e.location = l.replacingOccurrences(of: #"^(where|location|venue|place|at)\b[:\s-]*"#, with: "", options: [.regularExpression, .caseInsensitive]).trimmingCharacters(in: .whitespaces)
        } else if let det = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.address.rawValue),
                  let l = flat.first(where: { !reach($0) && det.firstMatch(in: $0, range: NSRange($0.startIndex..., in: $0)) != nil }) {
            e.location = l
        } else if let l = flat.first(where: { v in !reach(v) && v.range(of: venueWords, options: [.regularExpression, .caseInsensitive]) != nil && dateMatches(in: v).isEmpty
                    && flat.contains { $0 != v && !reach($0) && dateMatches(in: $0).isEmpty } }) {      // "Book Club" and nothing else but the day: that's what it is, not where
            e.location = l
        }
        if e.location == e.location.uppercased() { e.location = e.location.capitalized }

        // The title: the biggest words on the poster (joined when a title runs over two lines), else the line that
        // names the kind of event, else the first plain line.
        let dated = Set(flat.indices.filter { !dateMatches(in: flat[$0]).isEmpty || flat[$0].range(of: oneTime, options: [.regularExpression, .caseInsensitive]) != nil })
        func plain(_ i: Int) -> Bool {
            let l = flat[i]
            return !dated.contains(i) && l != e.location && l.filter(\.isLetter).count >= 3 && !l.contains("@") && !l.lowercased().contains("www.") && !l.hasSuffix("?")
                && l.range(of: #"^(where|when|tickets?|price|rsvp|please|contact|call)\b"#, options: [.regularExpression, .caseInsensitive]) == nil
        }
        func height(_ l: String) -> CGFloat { heights.filter { l.contains($0.key) || $0.key.contains(l) }.map(\.value).max() ?? 0 }
        if !heights.isEmpty, let tallest = flat.indices.filter(plain).max(by: { height(flat[$0]) < height(flat[$1]) }), height(flat[tallest]) > 0 {
            let top = height(flat[tallest])
            var parts = [flat[tallest]]
            var j = tallest + 1
            while j < flat.count, plain(j), height(flat[j]) >= top * 0.55, parts.count < 3 { parts.append(flat[j]); j += 1 }
            var k = tallest - 1
            while k >= 0, plain(k), height(flat[k]) >= top * 0.75, parts.count < 3 { parts.insert(flat[k], at: 0); k -= 1 }
            e.title = parts.joined(separator: " ")
        } else {
            e.title = flat.indices.filter(plain).first { flat[$0].range(of: eventWords, options: [.regularExpression, .caseInsensitive]) != nil }.map { flat[$0] }
                ?? flat.indices.first(where: plain).map { flat[$0] } ?? lines.first ?? "Event"
        }
        // A list of things to do isn't one event: it's the line the day came from, never one line's name with another's day.
        let listed = text.split(separator: "\n").filter { $0.range(of: #"^\s*(?:[-–•*☐]|\[ ?\]|\d{1,2}[.)])\s+\S"#, options: .regularExpression) != nil }
        if listed.count >= 2, let i = dayLine, listed.contains(where: { squash(String($0)) == squash(flat[i]) }) {
            var t = flat[i].replacingOccurrences(of: #"^\s*(?:[-–•*☐]|\[ ?\]|\d{1,2}[.)])\s+"#, with: "", options: .regularExpression)
            if counted { t = t.replacingOccurrences(of: #",?\s*on [A-Z][a-z]+ \d{1,2},? \d{4}"#, with: "", options: .regularExpression) }
            e.title = t.prefix(1).uppercased() + t.dropFirst(); if e.location != "", !squash(flat[i]).contains(squash(e.location)) { e.location = "" }
        }
        // Poster capitals read as a normal title ("Speed Dating DINNER" → "Speed Dating Dinner").
        e.title = e.title.split(separator: " ").map { w in w.count > 3 && w == w.uppercased() ? w.capitalized : String(w) }.joined(separator: " ")

        // The rest worth keeping with the event: prices, tickets, contact, the details.
        if let link = matches(#"(?:https?://)?(?:www\.)[a-z0-9-]+\.[a-z.]{2,}(?:/\S*)?"#, in: joined, options: .caseInsensitive).first(where: { !isWatermark($0) }) {
            e.url = link.lowercased().hasPrefix("http") ? link : "https://" + link.lowercased()
        }
        // Prices, tickets and how to reach them first; then what the poster says about it.
        var key: [String] = [], more: [String] = []
        for (i, l) in flat.enumerated() where i != dayLine && !e.title.lowercased().contains(l.lowercased()) && l.lowercased() != e.location.lowercased() && !dated.contains(i) {
            let low = l.lowercased()
            let tidy = l == l.uppercased() ? l.prefix(1) + l.dropFirst().lowercased() : l
            if low.range(of: #"[$€£₹]\s?\d|\bfree\b|price|ticket|admission|entry|rsvp|contact|call|@|www\.|dress|bring|parking|doors"#, options: .regularExpression) != nil { key.append(String(tidy)) }
            else if l.split(separator: " ").count >= 4 { more.append(String(tidy)) }
        }
        e.notes = (key + more).joined(separator: "\n")
        return e
    }

    static func ics(_ e: Event) -> String {
        let f = DateFormatter(); f.dateFormat = "yyyyMMdd'T'HHmmss'Z'"; f.timeZone = TimeZone(identifier: "UTC")
        let start = e.start ?? Date(), end = e.end ?? start.addingTimeInterval(3600)
        func esc(_ s: String) -> String { s.replacingOccurrences(of: "\\", with: "\\\\").replacingOccurrences(of: ",", with: "\\,").replacingOccurrences(of: ";", with: "\\;").replacingOccurrences(of: "\n", with: "\\n") }
        return ["BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Tenzy//Data Grabber//EN", "BEGIN:VEVENT", "UID:\(UUID().uuidString)@tenzy", "DTSTAMP:\(f.string(from: Date()))", "DTSTART:\(f.string(from: start))", "DTEND:\(f.string(from: end))", "SUMMARY:\(esc(e.title))",
                e.location.isEmpty ? nil : "LOCATION:\(esc(e.location))",
                e.notes.isEmpty ? nil : "DESCRIPTION:\(esc(e.notes))",
                e.url.isEmpty ? nil : "URL:\(e.url)",
                "END:VEVENT", "END:VCALENDAR"].compactMap { $0 }.joined(separator: "\r\n")
    }

    // MARK: table

    /// Split a line into columns on 2+ spaces, tabs, pipes, or commas (whichever the line uses).
    static func columns(_ line: String) -> [String] {
        if line.contains("\t") { return line.components(separatedBy: "\t").map { $0.trimmingCharacters(in: .whitespaces) } }
        if line.contains("|") { return line.split(separator: "|").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty } }
        let bySpaces = line.components(separatedBy: "  ").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        if bySpaces.count >= 2 { return bySpaces }
        if line.contains(",") { return line.components(separatedBy: ",").map { $0.trimmingCharacters(in: .whitespaces) } }
        return [line.trimmingCharacters(in: .whitespaces)]
    }

    /// What a table says about itself: columns that are mostly numbers, each one's sum, cells in a number column
    /// that don't read as a number (likely misread), and whether a printed "Total" row matches the rows above it.
    struct TableCheck: Equatable {
        var numberColumns: [Int] = []
        var sums: [Int: Double] = [:]
        var suspect: Set<[Int]> = []                              // [row, column]
        var totals: [(column: Int, printed: Double, added: Double)] = []
        static func == (a: TableCheck, b: TableCheck) -> Bool { a.numberColumns == b.numberColumns && a.sums == b.sums && a.suspect == b.suspect && a.totals.map(\.column) == b.totals.map(\.column) }
        var addsUp: Bool { totals.allSatisfy { abs($0.printed - $0.added) < 0.011 } }
    }

    static func cellNumber(_ s: String) -> Double? {
        let t = s.trimmingCharacters(in: .whitespaces)
        guard !t.isEmpty, t.range(of: #"^[-+]?[$€£₹¥]?\s?-?\d[\d,]*(\.\d+)?%?$"#, options: .regularExpression) != nil else { return nil }
        return Double(t.filter { $0.isNumber || $0 == "." || $0 == "-" })
    }

    static func tableCheck(_ rows: [[String]], header: Bool) -> TableCheck {
        var c = TableCheck()
        let body = Array(rows.dropFirst(header ? 1 : 0).enumerated()).map { (i: $0.offset + (header ? 1 : 0), r: $0.element) }
        let width = rows.map(\.count).max() ?? 0
        func isTotal(_ r: [String]) -> Bool { r.contains { $0.range(of: #"^\s*(grand\s+)?(sub)?total\b"#, options: [.regularExpression, .caseInsensitive]) != nil } }
        for col in 0..<width {
            let cells = body.filter { col < $0.r.count && !$0.r[col].trimmingCharacters(in: .whitespaces).isEmpty }
            guard cells.count >= 2 else { continue }
            let nums = cells.filter { cellNumber($0.r[col]) != nil }
            guard Double(nums.count) >= Double(cells.count) * 0.7 else { continue }
            c.numberColumns.append(col)
            // A cell with a digit in it that still doesn't read as a number is probably a misread ("1O.00", "4S").
            for x in cells where cellNumber(x.r[col]) == nil && x.r[col].contains(where: \.isNumber) && !isTotal(x.r) { c.suspect.insert([x.i, col]) }
            let lines = nums.filter { !isTotal($0.r) }
            let sum = lines.compactMap { cellNumber($0.r[col]) }.reduce(0, +)
            c.sums[col] = sum
            if let t = nums.first(where: { isTotal($0.r) }), let printed = cellNumber(t.r[col]) { c.totals.append((col, printed, sum)) }
        }
        return c
    }

    /// The table as rows of cells, every row padded to the same width — what the grid preview and the
    /// Excel export use. `ragged` counts rows that had fewer cells than the widest row.
    static func tableRows(_ text: String) -> (rows: [[String]], ragged: Int) {
        let rows = tableCells(text)
        let width = rows.map(\.count).max() ?? 0
        let ragged = rows.filter { $0.count < width }.count
        return (rows.map { $0 + Array(repeating: "", count: max(0, width - $0.count)) }, ragged)
    }
    /// The table's own lines. What stands above a table with columns (the phone's clock, a page's title) and below it (a page number) isn't a
    /// row of it: a line there with one cell is left out. A list with one column keeps every line.
    static func tableCells(_ text: String) -> [[String]] {
        let rows = text.split(whereSeparator: \.isNewline).map { columns(String($0)) }.filter { !$0.isEmpty }
        func clock(_ r: [String]) -> Bool { r[0].range(of: #"^\d{1,2}:\d{2}(\s?[AP]M)?$"#, options: [.regularExpression, .caseInsensitive]) != nil && r.dropFirst().allSatisfy { $0.count <= 5 } }
        let wide = rows.filter { $0.count >= 2 && !clock($0) }.count
        guard wide >= 2, wide * 2 > rows.count, let first = rows.firstIndex(where: { $0.count >= 2 && !clock($0) }), let last = rows.lastIndex(where: { $0.count >= 2 }) else { return rows }
        return Array(rows[first...last])
    }

    /// Receipt lines as spreadsheet rows (header first), money as plain numbers.
    static func receiptRows(_ r: Receipt) -> [[String]] {
        func m(_ v: Double) -> String { String(format: "%.2f", v) }
        guard r.lines.contains(where: { $0.qty != nil }) else {
            var rows = [["Item", "Amount"]]
            rows += r.items.map { [$0.0, m($0.1)] }
            if let s = r.subtotal { rows.append(["Subtotal", m(s)]) }
            if let t = r.tax { rows.append([r.taxRate.map { "Tax (\(formatRate($0))%)" } ?? "Tax", m(t)]) }
            if let t = r.tip { rows.append(["Tip", m(t)]) }
            if let t = r.total { rows.append(["Total", m(t)]) }
            return rows
        }
        var rows = [["Item", "Qty", "Unit price", "Amount"]]
        rows += r.lines.map { [$0.name, $0.qty.map { $0 == $0.rounded() ? String(Int($0)) : String($0) } ?? "", $0.unit.map(m) ?? "", m($0.amount)] }
        if let s = r.subtotal { rows.append(["Subtotal", "", "", m(s)]) }
        if let t = r.tax { rows.append([r.taxRate.map { "Tax (\(formatRate($0))%)" } ?? "Tax", "", "", m(t)]) }
        if let t = r.tip { rows.append(["Tip", "", "", m(t)]) }
        if let t = r.total { rows.append(["Total", "", "", m(t)]) }
        return rows
    }
    static func formatRate(_ v: Double) -> String { v == v.rounded() ? String(Int(v)) : String(format: "%g", v) }

    /// The table for pasting into a spreadsheet: one tab between cells. 22 Dec: it was the CSV with every comma turned into a tab, so
    /// "1,200" or "Smith, John" landed in two columns and everything after it moved along.
    static func tableTSV(_ text: String) -> String {
        tableRows(text).rows.map { $0.map { $0.replacingOccurrences(of: #"[\t\r\n]+"#, with: " ", options: .regularExpression) }.joined(separator: "\t") }.joined(separator: "\n")
    }
    static func tableCSV(_ text: String) -> String {
        let rows = tableCells(text)
        let width = rows.map(\.count).max() ?? 0
        return rows.map { r in (r + Array(repeating: "", count: max(0, width - r.count))).map(csv).joined(separator: ",") }.joined(separator: "\n")
    }

    // MARK: helpers

    static func csv(_ s: String) -> String { s.contains(where: { $0 == "," || $0 == "\"" || $0 == "\n" }) ? "\"" + s.replacingOccurrences(of: "\"", with: "\"\"") + "\"" : s }

    static func matches(_ pattern: String, in text: String, options: NSRegularExpression.Options = []) -> [String] {
        guard let re = try? NSRegularExpression(pattern: pattern, options: options) else { return [] }
        return re.matches(in: text, range: NSRange(text.startIndex..., in: text)).compactMap { Range($0.range, in: text).map { String(text[$0]) } }
    }

    static func phoneNumbers(in text: String) -> [String] {
        guard let det = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.phoneNumber.rawValue) else { return [] }
        return det.matches(in: text, range: NSRange(text.startIndex..., in: text)).compactMap(\.phoneNumber)
    }
    static func dates(in text: String) -> [Date] {
        let found = dateMatches(in: text).map(\.date)
        return found.isEmpty ? printedDates(in: text) : found
    }

    /// Dates printed as numbers ("11/02/2019", "25.12.18", "2019-03-08"), read without the system detector, which
    /// misses some. A first number over 12 means day first; a second over 12 means month first; otherwise the
    /// phone's own order decides. Times and dates that can't exist are skipped.
    static func printedDates(in text: String, dayFirst forced: Bool? = nil) -> [Date] {
        var out: [(Int, Date)] = []
        let cal = Calendar(identifier: .gregorian)
        let dayFirst = forced ?? !(DateFormatter.dateFormat(fromTemplate: "MMdd", options: 0, locale: .current) ?? "MM").hasPrefix("M")
        func make(_ y: Int, _ m: Int, _ d: Int) -> Date? {
            let year = y < 100 ? 2000 + y : y
            guard (1...12).contains(m), (1...31).contains(d), (1990...2100).contains(year) else { return nil }
            let c = DateComponents(calendar: cal, year: year, month: m, day: d, hour: 12)
            guard c.isValidDate(in: cal) else { return nil }
            return cal.date(from: c)
        }
        let ns = text as NSString
        if let re = try? NSRegularExpression(pattern: #"(?<![\d/.-])(\d{4})[/.-](\d{1,2})[/.-](\d{1,2})(?![\d/])"#) {
            for m in re.matches(in: text, range: NSRange(location: 0, length: ns.length)) {
                let n = (1...3).map { Int(ns.substring(with: m.range(at: $0))) ?? 0 }
                if let d = make(n[0], n[1], n[2]) { out.append((m.range.location, d)) }
            }
        }
        if let re = try? NSRegularExpression(pattern: #"(?<![\d/.-])(\d{1,2})[/.-](\d{1,2})[/.-](\d{4}|\d{2})(?![\d/])"#) {
            for m in re.matches(in: text, range: NSRange(location: 0, length: ns.length)) {
                let n = (1...3).map { Int(ns.substring(with: m.range(at: $0))) ?? 0 }
                let dm = n[0] > 12 || (n[1] <= 12 && dayFirst)
                if let d = dm ? make(n[2], n[1], n[0]) : make(n[2], n[0], n[1]) { out.append((m.range.location, d)) }
            }
        }
        return out.sorted { $0.0 < $1.0 }.map(\.1)
    }
    /// true when some numeric date on the page can only be day-first (a first number over 12), false when one can
    /// only be month-first, nil when nothing settles it.
    /// The phone's own region writes the day first.
    static var monthsSecond: Bool { !(DateFormatter.dateFormat(fromTemplate: "MMdd", options: 0, locale: .current) ?? "MM").hasPrefix("M") }
    static func numericDateOrder(in text: String) -> Bool? {
        guard let re = try? NSRegularExpression(pattern: #"(?<![\d/.-])(\d{1,2})[/.-](\d{1,2})[/.-](\d{4}|\d{2})(?![\d/])"#) else { return nil }
        let ns = text as NSString
        for m in re.matches(in: text, range: NSRange(location: 0, length: ns.length)) {
            let a = Int(ns.substring(with: m.range(at: 1))) ?? 0, b = Int(ns.substring(with: m.range(at: 2))) ?? 0
            if a > 12, b <= 12 { return true }
            if b > 12, a <= 12 { return false }
        }
        return nil
    }

    /// Dates the system finds that really name a day ("5 Mar 2018", "March 5"): a bare time like the phone's
    /// clock in a screenshot ("9:32") is not a date.
    static func calendarDates(in text: String) -> [Date] {
        guard let det = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.date.rawValue) else { return [] }
        let ns = text as NSString
        return det.matches(in: text, range: NSRange(location: 0, length: ns.length)).compactMap { m in
            let piece = ns.substring(with: m.range).lowercased()
            let names = piece.range(of: #"\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\b|\d{1,4}[/.-]\d{1,2}"#, options: .regularExpression) != nil
            return names ? m.date : nil
        }
    }

    /// `daysFirst`: what names a day comes before a bare time ("before 5pm Saturday" was read as 5 pm today).
    private static func dateMatches(in text: String, daysFirst: Bool = false) -> [(date: Date, duration: TimeInterval)] {
        if daysFirst, let det = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.date.rawValue) {
            let all = det.matches(in: text, range: NSRange(text.startIndex..., in: text)), bare = #"(?i)^\W*(?:at |um |à |alle |a las |às )?\d{1,2}(?:[:.h]\d{0,2})?\s*(?:[ap]\.?m\.?|uhr|h)?\W*$"#
            let days = all.filter { m in Range(m.range, in: text).map { text[$0].range(of: bare, options: .regularExpression) == nil } ?? false }
            if !days.isEmpty { return days.compactMap { m in m.date.map { ($0, m.duration) } } }
        }
        guard let det = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.date.rawValue) else { return [] }
        return det.matches(in: text, range: NSRange(text.startIndex..., in: text)).compactMap { m in m.date.map { ($0, m.duration) } }
    }
}

/// Words inside a contact card: a comma or a semicolon in "Smith, Jones & Co; Ltd" would otherwise end the field there.
enum VCardText {
    static func safe(_ s: String) -> String {
        s.replacingOccurrences(of: "\\", with: "\\\\").replacingOccurrences(of: ",", with: "\\,").replacingOccurrences(of: ";", with: "\\;").replacingOccurrences(of: #"\r?\n"#, with: "\\\\n", options: .regularExpression)
    }
}

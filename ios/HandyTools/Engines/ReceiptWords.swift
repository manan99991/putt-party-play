import Foundation

/// Receipts from other countries, put into the words and numbers the receipt reader knows. 23 Dec, from the Android check: "SUMME" and
/// "MwSt" meant nothing to it, a rupee sign read as "7" or "F" made ₹640.00 into 7640.00, and "1 065,76" lost its first digit.
/// Only a line's label is changed, and only when an amount, a colon or the end of the line follows: "Bar Centrale" stays a bar, and
/// "Bar 20,00" is cash.
enum ReceiptWords {
    /// What each language prints beside an amount: Spanish, French, German, Italian, Portuguese, Hindi, Japanese, Chinese (and Dutch).
    static let labels: [(english: String, words: [String])] = [
        ("Subtotal", ["subtotal", "sub total", "sub-total", "base imponible", "base imp", "importe neto", "sous-total", "sous total", "total ht", "total h.t", "total hors taxe", "montant ht", "zwischensumme", "nettobetrag", "nettosumme", "netto", "netto-warenwert", "summe netto",
                      "subtotale", "sub totale", "imponibile", "totale imponibile", "parziale", "subtotaal", "उप-योग", "उप योग", "उपयोग", "小計", "小计", "税抜合計", "税抜", "税抜計", "不含税金额", "未税"]),
        ("VAT", ["iva", "iva incluido", "iva incluida", "iva incl", "iva inclusa", "iva compresa", "impuestos incluidos", "mwst enthalten", "mwst inkl", "i.v.a", "total iva", "cuota iva", "igic", "impuesto", "impuestos", "tva", "t.v.a", "dont tva", "montant tva", "total tva", "tva incluse", "mwst", "mwst.", "mehrwertsteuer", "ust", "ust.", "umsatzsteuer", "enthaltene mwst", "inkl. mwst", "inkl mwst", "incl. mwst",
                 "davon mwst", "summe mwst", "steuer", "di cui iva", "totale iva", "imposta", "imposte", "icms", "iss", "imposto", "impostos", "total impostos", "btw", "waarvan btw", "जीएसटी", "कर", "消費税", "消費税等", "内消費税", "内消費税等", "うち消費税", "内税", "外税", "税额", "税額", "增值税", "税费", "税金"]),
        ("GST", ["cgst", "sgst", "igst", "utgst", "c.g.s.t", "s.g.s.t", "cgst amt", "sgst amt", "output cgst", "output sgst", "सीजीएसटी", "एसजीएसटी"]),
        ("Change", ["cambio", "su cambio", "vuelto", "monnaie", "rendu", "rendu monnaie", "monnaie rendue", "a rendre", "à rendre", "rückgeld", "rueckgeld", "wechselgeld", "zurück", "zurueck", "resto", "troco", "wisselgeld", "terug", "वापसी", "お釣り", "お釣", "おつり", "釣銭", "釣り", "找零", "找回", "找贖"]),
        ("Tendered", ["entregado", "recibido", "importe recibido", "reçu", "montant reçu", "gegeben", "erhalten", "ricevuto", "importo ricevuto", "valor recebido", "recebido", "お預り", "お預かり", "お預り金", "お預かり金額", "預り", "实收", "收款", "實收"]),
        ("Cash", ["efectivo", "especes", "espèces", "bar", "barzahlung", "bargeld", "contanti", "contante", "pagamento contante", "pagamento contanti", "pagamento in contanti", "dinheiro", "contant", "नकद", "現金", "现金"]),
        ("Card", ["tarjeta", "tarjeta de credito", "tarjeta de crédito", "tarjeta de debito", "tarjeta de débito", "carte", "carte bancaire", "carte bleue", "cb", "karte", "ec-karte", "ec karte", "kartenzahlung", "girocard", "kreditkarte", "carta", "carta di credito", "bancomat",
                  "pagamento elettronico", "cartao", "cartão", "cartao credito", "cartão crédito", "cartão débito", "multibanco", "eftpos", "pix", "pin", "कार्ड", "यूपीआई", "カード", "クレジット", "クレジットカード", "刷卡", "银行卡", "信用卡", "微信支付", "支付宝"]),
        ("Tip", ["propina", "pourboire", "trinkgeld", "mancia", "gorjeta", "taxa de serviço", "fooi", "टिप", "サービス料", "小费", "服务费", "小費", "服務費"]),
        ("Discount", ["descuento", "descuentos", "dto", "ahorro", "remise", "réduction", "reduction", "rabatt", "nachlass", "preisvorteil", "ersparnis", "sconto", "sconti", "desconto", "descontos", "korting", "छूट", "割引", "値引", "値引き", "优惠", "折扣", "優惠"]),
        ("Rounding", ["redondeo", "arrondi", "rundung", "arrotondamento", "arredondamento", "round off", "roundoff", "राउंड ऑफ"]),
        ("Total", ["total a pagar", "importe total", "total importe", "total factura", "total eur", "total euros", "importe", "a pagar", "total ttc", "total t.t.c", "total à payer", "total a payer", "net à payer", "net a payer", "montant total", "montant ttc", "montant dû", "montant du", "montant", "total général", "à payer", "summe", "summe eur",
                   "gesamt", "gesamtsumme", "gesamtbetrag", "endbetrag", "endsumme", "rechnungsbetrag", "zu zahlen", "zahlbetrag", "betrag", "totale", "totale complessivo", "totale euro", "totale eur", "totale documento", "importo", "importo totale", "da pagare", "importo pagato", "valor total",
                   "total geral", "valor a pagar", "valor pago", "totaal", "te betalen", "कुल", "कुल योग", "कुल राशि", "योग", "महायोग", "देय राशि", "合計", "合計金額", "総計", "総合計", "お会計", "ご請求額", "お買上計", "お買上げ計", "お買上合計", "合计", "总计", "总额", "合计金额", "应付", "应付金额", "实付", "实付金额", "應付", "總計", "總額"]),
        ("Receipt", ["recibo", "ticket", "factura", "factura simplificada", "reçu", "recu", "facture", "ticket de caisse", "quittung", "rechnung", "kassenbon", "kassenbeleg", "bon", "beleg", "ricevuta", "ricevuta fiscale", "scontrino", "scontrino fiscale", "documento commerciale", "fattura", "nota fiscal", "cupom fiscal",
                     "fatura", "kassabon", "रसीद", "बिल", "領収書", "領収証", "レシート", "ご利用明細", "收据", "小票", "购物小票", "发票", "收據", "發票"]),
        ("Due", ["vencimiento", "échéance", "echeance", "fällig", "fällig am", "scadenza", "vencimento"]),
        ("Date", ["fecha", "fecha y hora", "datum", "data", "data e hora", "le", "दिनांक", "तारीख", "日付", "日時", "日期", "时间"]),
    ]
    private static let months: [(Int, String)] = [
        (1, "enero|janvier|januar|jänner|gennaio|janeiro|januari|जनवरी"), (2, "febrero|février|fevrier|februar|febbraio|fevereiro|februari|फ़रवरी|फरवरी"), (3, "marzo|mars|märz|maerz|março|marco|maart|मार्च"), (4, "abril|avril|april|aprile|अप्रैल"),
        (5, "mayo|mai|maggio|maio|mei|मई"), (6, "junio|juin|juni|giugno|junho|जून"), (7, "julio|juillet|juli|luglio|julho|जुलाई"), (8, "agosto|août|aout|august|augustus|अगस्त"), (9, "septiembre|septembre|september|settembre|setembro|सितंबर|सितम्बर"),
        (10, "octubre|octobre|oktober|ottobre|outubro|अक्टूबर|अक्तूबर"), (11, "noviembre|novembre|november|novembro|नवंबर|नवम्बर"), (12, "diciembre|décembre|decembre|dezember|dicembre|dezembro|december|दिसंबर|दिसम्बर")]

    private static let rules: [(NSRegularExpression, String)] = labels.flatMap { l in
        // The longest first, so "total tva" is never read as "total".
        l.words.map { (l.english, $0) }
    }.sorted { $0.1.count > $1.1.count }.compactMap { english, word in
        let w = NSRegularExpression.escapedPattern(for: word)
        // After the label: nothing, an amount, a sign, a rate, or a short code for the tax group ("MwSt A 19%").
        guard let re = try? NSRegularExpression(pattern: "^([*#>=\\s-]*(?:(?:\\d{1,2}(?:[.,]\\d{1,2})?\\s?%|(?:inkl|incl|enth|davon|di cui|dont|incluido|inclui)\\b\\.?)\\s*){0,2})\(w)\\.?(?=[\\s:.*=)-]*(?:$|[\\d€$£¥￥₹(%+]|R\\$|(?:EUR|CHF|INR|Rs|RMB|CNY|JPY|USD|MXN|BRL|[A-D])\\b[\\s:.*]*(?:$|[\\d(])))", options: [.caseInsensitive]) else { return nil }
        return (re, english)
    }
    private static let country = try! NSRegularExpression(pattern: #"\b(?:mwst|ust|summe|tva|ttc|iva|nif|cif|siret|partita iva|p\.? ?iva|cnpj|cpf|icms|btw|uid|ust-idnr)\b|€|₹|\bGSTIN\b|\b[CS]GST\b|\bINR\b|\bRs\.?\s?\d|R\$|\+91\b|[\u0900-\u097F]{2}"#, options: [.caseInsensitive])
    private static let rupee = try! NSRegularExpression(pattern: #"₹|\bGSTIN\b|\b[CSI]GST\b|\bINR\b|\bRs\.?\s?\d|\bFSSAI\b|\+91\b|[\u0900-\u097F]{2}"#, options: [.caseInsensitive])
    private static func has(_ re: NSRegularExpression, _ s: String) -> Bool { re.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil }
    private static func swap(_ s: String, _ pattern: String, _ with: String, _ o: NSString.CompareOptions = []) -> String { s.replacingOccurrences(of: pattern, with: with, options: o.union(.regularExpression)) }

    static func isRupee(_ text: String) -> Bool { has(rupee, text) }
    /// The receipt itself says it's from where 05/12 is the 5th of December. nil: it doesn't say, and the phone's own region decides.
    static func dayFirst(_ text: String) -> Bool? { has(country, text) ? true : nil }

    /// The same receipt with the reader's own words for its labels and one way of writing amounts and dates.
    static func prepared(_ text: String) -> String {
        let inRupees = isRupee(text)
        var seen = 0
        return text.components(separatedBy: "\n").map { l in
            if !l.trimmingCharacters(in: .whitespaces).isEmpty { seen += 1 }
            return line(l, inRupees: inRupees, top: seen <= 3)
        }.joined(separator: "\n")
    }
    /// `top`: one of the first lines, where a word alone is the shop's name ("NETTO") and only a heading or a date is one of ours.
    static func line(_ raw: String, inRupees: Bool, top: Bool = false) -> String {
        guard !raw.trimmingCharacters(in: .whitespaces).isEmpty else { return raw }
        // Full-width digits and signs, as Japanese and Chinese tills print them. (Only those: the letters of names stay.)
        var s = String(raw.unicodeScalars.map { u -> Character in
            switch u.value {
            case 0xFF10...0xFF19: return Character(UnicodeScalar(u.value - 0xFF10 + 0x30)!)
            case 0x0966...0x096F: return Character(UnicodeScalar(u.value - 0x0966 + 0x30)!)
            case 0xFFE5: return "¥"
            case 0xFF0C: return ","
            case 0xFF0E: return "."
            case 0xFF1A: return ":"
            case 0x00A0, 0x202F, 0x2009, 0x3000: return " "
            default: return Character(u)
            }
        })
        // The euro sign after a price, read as a letter that looks like it ("16,00も"); the yen sign, as a dot ("·2,670").
        s = swap(s, #"(?<=\d[.,]\d{2})\s?[もモ€]"#, " €")
        if s.range(of: #"[\u3040-\u30FF\u4E00-\u9FFF]"#, options: .regularExpression) != nil { s = swap(s, #"(?<![\d.,])[·・•]\s?(?=\d)"#, "¥") }
        // The rupee sign, read as a letter that looks like it, right against the number.
        if inRupees { s = swap(s, #"(?<![A-Za-z0-9])[FRZTfz?<{*र〒ギ$](?=\s?\d[\d,]*\.\d{2}(?!\d))"#, "₹") }
        for (re, english) in rules where !top || ["Receipt", "Date"].contains(english) || s.contains(where: \.isNumber) {
            let all = NSRange(s.startIndex..., in: s)
            if re.firstMatch(in: s, range: all) != nil { s = re.stringByReplacingMatches(in: s, range: all, withTemplate: "$1\(english) "); break }
        }
        s = swap(s, #"(\d{4})年\s?(\d{1,2})月\s?(\d{1,2})日"#, "$1-$2-$3 ")
        // What the camera pulls apart or runs together: "11.12. 2026", "2026-12-0309:26", "1.065, 76", "12,076 . 00", "849.0O", "€l.065,76".
        s = swap(s, #"\b(\d{1,2}[./]\d{1,2}[./])\s(\d{4})\b"#, "$1$2")
        s = swap(s, #"\b(\d{4}-\d{2}-\d{2})(\d{1,2}:\d{2})"#, "$1 $2")
        s = swap(s, #"(?<=\d[.,]\d)[Oo](?![A-Za-z0-9])"#, "0")
        s = swap(s, #"(?<=[€$£₹¥])\s?[lI](?=[\d.,])"#, "1")
        s = swap(s, #"(?<=\d)\s?([.,])\s(\d{2})(?=\s*(?:€|[A-D])?\s*$)"#, "$1$2")
        for (n, names) in months { s = swap(s, #"\b(\d{1,2})\.?º?(?:\s+de)?\s+(?:"# + names + #")\.?(?:\s+de)?\s+(\d{4})\b"#, String(format: "$2-%02d-$1", n), .caseInsensitive) }
        // One way of writing thousands: "1 065,76", "1'065.76", "1,06,576.00", and a gap the camera put after the comma ("1, 065.76").
        s = swap(s, #"(?<![\d.,])(\d{1,3}),\s(\d{3}[.,]\d{2})(?!\d)"#, "$1$2")
        s = swap(s, #"(?<=[^\d\s]\s|[€$£]|\s\s)(\d{1,3})\s(\d{3}),(\d{2})(?!\d)"#, "$1$2,$3")
        s = swap(s, #"(?<!\d)(\d{1,3})['’](\d{3})(?:['’](\d{3}))?[.,](\d{2})(?!\d)"#, "$1$2$3.$4")
        s = swap(s, #"(?<![\d.,])(\d{1,2}),(\d{2}),(\d{3})(\.\d{2})?(?![\d,])"#, "$1$2$3$4")
        s = swap(s, #"(?<![\d.,])(\d{1,2}),(\d{2}),(\d{2}),(\d{3})(\.\d{2})?(?![\d,])"#, "$1$2$3$4$5")
        // Yen and won have no cents: "¥980" and "980円" are whole prices.
        s = swap(s, #"(?<![\d.,])(\d{1,3}(?:,\d{3})+|\d+)\s?円"#, "¥$1")
        s = swap(s, #"([¥₩])\s?(\d{1,3}(?:,\d{3})+|\d+)(?![\d.,]*\d)"#, "$1$2.00")
        if inRupees {
            s = swap(s, #"\b(?:Rs|INR)\.?\s?(?=\d)"#, "₹", .caseInsensitive)
            s = swap(s, #"(?<![\d.,])(\d+)(/-)"#, "₹$1.00")
        }
        return s
    }

    /// Amounts on a rupee receipt that may begin with a misread ₹: a 7 (or another digit) with no sign before it. "7,240.00" isn't one: a
    /// sign never has a comma right after it.
    static func signs(_ text: String, digit: String = "7") -> [NSRange] {
        guard isRupee(text), let re = try? NSRegularExpression(pattern: #"(?<![\d.,₹])(?<!₹\s)"# + digit + #"(?=\d[\d,]*\.\d{2}(?!\d))"#) else { return [] }
        return re.matches(in: text, range: NSRange(text.startIndex..., in: text)).map(\.range)
    }
    /// Two amounts or more show a sign, and every amount without one starts with a 7.
    static func onlySevensLackASign(_ text: String) -> Bool {
        guard let re = try? NSRegularExpression(pattern: #"(₹\s?)?(?<![\d.,-])(\d)[\d,]*\.\d{2}(?!\d)"#) else { return false }
        var signed = 0, bare = 0, other = 0; let ns = text as NSString
        for m in re.matches(in: text, range: NSRange(location: 0, length: ns.length)) {
            if m.range(at: 1).location != NSNotFound { signed += 1 } else if ns.substring(with: m.range(at: 2)) == "7" { bare += 1 } else { other += 1 }
        }
        return signed >= 2 && bare > 0 && other == 0
    }
    static func without(_ drop: [NSRange], in text: String) -> String {
        drop.sorted { $0.location > $1.location }.reduce(text) { ($0 as NSString).replacingCharacters(in: $1, with: "₹") }
    }
    static func currency(_ text: String) -> String? {
        if text.contains("R$") { return "R$" }
        if isRupee(text) { return "₹" }
        if text.range(of: #"[€£₹₩]"#, options: .regularExpression) != nil { return nil }
        if text.range(of: #"円|¥|￥|元|税込"#, options: .regularExpression) != nil { return "¥" }
        if text.range(of: #"\bCHF\b"#, options: .regularExpression) != nil { return "CHF " }
        return text.range(of: #"\bEUR\b"#, options: .regularExpression) != nil ? "€" : nil
    }
}

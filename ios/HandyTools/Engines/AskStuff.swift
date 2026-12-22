import Foundation

/// "What did the drill cost?", "receipts from last week", "when is the rent due?": finds the answer in what this person already
/// keeps in Tenzy. It never makes anything up: an answer is always one of their own items, shown with where it lives, and when
/// nothing fits it says so. All on the phone. The Vault and the diary are locked for a reason and are never looked at.
enum AskStuff {
    enum Source: String, CaseIterable {
        case receipt, inventory, planner, invoice, trip, price, medicine, result, sheet
        /// The page the item lives on.
        var page: String {
            switch self {
            case .receipt: return "warranty"; case .inventory: return "inventory"; case .planner: return "planner"; case .invoice: return "invoice"
            case .trip: return "mileage"; case .price: return "pricelist"; case .medicine: return "medreminder"; case .result: return "results"; case .sheet: return "sheets"
            }
        }
        var name: String {
            switch self {
            case .receipt: return "Warranty & Receipts"; case .inventory: return "Home Inventory"; case .planner: return "Photo to Checklist"; case .invoice: return "Invoices & Quotes"
            case .trip: return "Business Miles"; case .price: return "Price List"; case .medicine: return "Medicine Reminders"; case .result: return "Results"; case .sheet: return "Sheets"
            }
        }
        var icon: String {
            switch self {
            case .receipt: return "receipt"; case .inventory: return "house.fill"; case .planner: return "checklist"; case .invoice: return "doc.text.fill"
            case .trip: return "car.fill"; case .price: return "tag.fill"; case .medicine: return "pills.fill"; case .result: return "tray.full.fill"; case .sheet: return "tablecells"
            }
        }
        /// Words that say which kind of thing is meant.
        var words: Set<String> {
            switch self {
            case .receipt: return ["receipt", "purchase", "warranty", "bought", "buy", "spent", "spend"]
            case .inventory: return ["own", "inventory", "belonging"]
            case .planner: return ["task", "todo", "planner", "checklist"]
            case .invoice: return ["invoice", "quote", "bill", "owe", "unpaid"]
            case .trip: return ["mile", "mileage", "drive", "drove", "driven", "trip"]
            case .price: return ["charge"]
            case .medicine: return ["medicine", "medication", "pill", "dose", "tablet"]
            case .result: return ["result"]
            case .sheet: return ["sheet"]
            }
        }
    }

    struct Item: Identifiable, Equatable {
        var id: String
        var source: Source
        var title: String
        var detail: String = ""
        var date: Date? = nil
        /// As it is written on the item ("$129.99"), never recalculated.
        var amount: String = ""
        var more: String = ""      // everything else it can be found by
        /// Miles, for a trip.
        var miles: Double? = nil
    }

    struct Answer: Equatable {
        /// One line, only when the items below really say it: their total, or a date.
        var line: String?
        var items: [Item]
    }

    static let limit = 30

    // MARK: asking

    static func answer(_ question: String, in all: [Item], now: Date = Date(), cal: Calendar = .current, language: String = Localizer.shared.language, anyKind: Bool = false) -> Answer {
        let question = inEnglish(question, language)
        var words = Self.words(question)
        let span = Self.span(&words, now: now, cal: cal)
        // "receipts", "miles", "what did I buy": which kind is meant.
        let kinds = Set(Source.allCases.filter { s in words.contains { s.words.contains($0) } })
        var asked = words.filter { w in !kinds.contains { $0.words.contains(w) } && !small.contains(w) }
        if words.contains("unpaid") || words.contains("owe") { asked.append("unpaid") }
        let sums = words.contains { ["total", "spent", "spend", "sum", "altogether"].contains($0) } || question.lowercased().contains("how much") || question.lowercased().contains("how many mile")
        let when = question.lowercased().hasPrefix("when") || words.contains("due")
        asked.removeAll { ["total", "sum", "altogether", "due"].contains($0) }
        guard !asked.isEmpty || !kinds.isEmpty || span != nil else { return Answer(line: nil, items: []) }

        // A rare word says more than a common one: "drill" outweighs "store".
        let bags = all.map { i in Set(Self.words([i.title, i.detail, i.amount, i.more].joined(separator: " "))) }
        var weight: [String: Double] = [:]
        for w in Set(asked) { weight[w] = log(1 + Double(all.count) / Double(1 + bags.filter { has($0, w) }.count)) + 0.2 }
        let full = weight.values.reduce(0, +)
        var found: [(Item, Double)] = []
        for (item, bag) in zip(all, bags) {
            if !kinds.isEmpty, !anyKind, !kinds.contains(item.source) { continue }
            if let span { guard let d = item.date, span.contains(where: { $0.contains(d) && d < $0.end }) else { continue } }
            var score = 0.0, hit = 0
            let title = Set(Self.words(item.title))
            for w in Set(asked) where has(bag, w) { hit += 1; score += (weight[w] ?? 0) * (has(title, w) ? 1.5 : 1) }
            // Half of what was asked for has to be in it. One loose word in common is not an answer.
            if !asked.isEmpty { guard hit * 2 >= Set(asked).count, score >= full * 0.45 else { continue } }
            found.append((item, score))
        }
        found.sort { $0.1 != $1.1 ? $0.1 > $1.1 : ($0.0.date ?? .distantPast) > ($1.0.date ?? .distantPast) }
        // When some items hold every word asked for, the half matches are only noise.
        if let best = found.first?.1, !asked.isEmpty { found.removeAll { $0.1 < best * 0.6 } }
        let items = found.map(\.0)
        guard !items.isEmpty else {
            // "When did I buy the drill": it may be in the home inventory and not among the receipts.
            guard !kinds.isEmpty, !asked.isEmpty, !anyKind else { return Answer(line: nil, items: []) }
            return answer(question, in: all, now: now, cal: cal, language: "en", anyKind: true)
        }
        var line: String?
        if sums || (words.contains("cost") && items.count == 1) { line = total(items) } else if when, let d = items[0].date { line = "\(items[0].title): \(d.formatted(Date.FormatStyle(date: .complete, time: .omitted).locale(Localizer.shared.locale)))" }
        return Answer(line: line, items: Array(items.prefix(limit)))
    }

    /// The items' own amounts added up, said with how many there are. Nothing when any amount can't be read or they are in different money.
    static func total(_ items: [Item]) -> String? {
        if items.allSatisfy({ $0.miles != nil }) {
            let m = items.compactMap(\.miles).reduce(0, +)
            return String(format: L("%@ miles in all, over %d"), Amount.typed((m * 10).rounded() / 10), items.count)
        }
        var sum = 0.0, money: String?
        for i in items {
            guard let v = Amount.parse(i.amount) else { return nil }
            let sign = i.amount.filter { !$0.isNumber && !$0.isWhitespace && !".,'-".contains($0) }
            if let money, money != sign { return nil }
            money = sign; sum += v
        }
        guard items.count > 1 else { return "\(items[0].title): \(items[0].amount)" }
        let n = String(format: "%.2f", sum), first = items[0].amount.trimmingCharacters(in: .whitespaces), sign = money ?? ""
        return String(format: L("%@ in all, over %d"), sign.isEmpty ? n : (first.first?.isNumber == true ? "\(n) \(sign)" : "\(sign)\(n)"), items.count)
    }

    // MARK: the question in the other languages Tenzy speaks

    /// The words that steer an answer (which kind, which days, a sum), put into English; the person's own words stay as they are.
    /// "" drops a word that means nothing by itself.
    static func inEnglish(_ q: String, _ language: String) -> String {
        guard language != "en" else { return q }
        if let table = phrases[language] {   // written without spaces, or with endings that change: whole pieces
            var t = q
            for (k, v) in table.sorted(by: { $0.key.count > $1.key.count }) { t = t.replacingOccurrences(of: k, with: " \(v) ") }
            return t.trimmingCharacters(in: .whitespaces)
        }
        guard let table = steering[language] else { return q }
        return words(q).map { table[$0] ?? $0 }.filter { !$0.isEmpty }.joined(separator: " ")
    }
    private static func table(_ pairs: [String: String], drop: String) -> [String: String] {
        var out: [String: String] = [:]
        for w in words(drop) { out[w] = "" }
        for (english, own) in pairs { for w in words(own) { out[w] = english } }
        return out
    }
    private static let steering: [String: [String: String]] = [
        "es": table(["receipt": "recibo ticket", "invoice": "factura", "task": "tarea", "mile": "milla", "medicine": "medicina medicamento", "unpaid": "pagar pendiente", "today": "hoy", "yesterday": "ayer", "tomorrow": "mañana",
                     "week": "semana", "month": "mes", "year": "año", "last": "pasado pasada", "next": "próximo próxima", "this": "este esta", "how many": "cuántos cuántas", "how much": "cuánto", "when": "cuándo", "cost": "costó cuesta", "spent": "gasté", "drive": "conduje", "buy": "compré"],
                    drop: "el la los las un una de del al en a y o que qué mi mis me sin con por para es fue"),
        "fr": table(["receipt": "reçu ticket", "invoice": "facture", "task": "tâche", "medicine": "médicament", "unpaid": "impayé impayée", "today": "aujourd'hui", "yesterday": "hier", "tomorrow": "demain",
                     "week": "semaine", "month": "mois", "year": "année an", "last": "dernier dernière", "next": "prochain prochaine", "this": "ce cette cet", "how many": "combien", "when": "quand", "cost": "coûté coûte", "spent": "dépensé", "drive": "parcouru parcourus roulé", "buy": "acheté"],
                    drop: "le la les un une des de du d l à en et ou que qu mon ma mes je j ai a t est été pour avec"),
        "de": table(["receipt": "beleg belege quittung", "invoice": "rechnung rechnungen", "task": "aufgabe aufgaben", "mile": "meile meilen", "medicine": "medikament medikamente", "unpaid": "unbezahlt unbezahlte offene", "today": "heute", "yesterday": "gestern", "tomorrow": "morgen",
                     "week": "woche", "month": "monat", "year": "jahr", "last": "letzte letzten letzter letztes", "next": "nächste nächsten nächster nächstes", "this": "diese diesen dieser dieses", "how many": "viele", "how much": "viel", "when": "wann", "cost": "gekostet kostet", "spent": "ausgegeben", "drive": "gefahren", "buy": "gekauft"],
                    drop: "der die das den dem ein eine einen von vom im in am an auf und oder was wie ich mein meine hat habe bin ist war für mit"),
        "it": table(["receipt": "ricevuta ricevute scontrino", "invoice": "fattura fatture", "task": "attività compito", "mile": "miglia miglio", "medicine": "medicina medicine farmaco", "unpaid": "pagate pagata", "today": "oggi", "yesterday": "ieri", "tomorrow": "domani",
                     "week": "settimana", "month": "mese", "year": "anno", "this year": "quest'anno", "last": "scorso scorsa", "next": "prossimo prossima", "this": "questo questa quest", "how many": "quanti quante", "how much": "quanto", "when": "quando", "cost": "costato costa", "spent": "speso", "drive": "guidato", "buy": "comprato"],
                    drop: "il lo la i gli le un una di del della dello dei delle da in a al e o che mio mia miei ho ha è stato non per con"),
        "pt": table(["receipt": "recibo", "invoice": "fatura", "task": "tarefa", "mile": "milha", "medicine": "remédio medicamento", "unpaid": "pagas paga pendente", "today": "hoje", "yesterday": "ontem", "tomorrow": "amanhã",
                     "week": "semana", "month": "mês", "year": "ano", "last": "passado passada", "next": "próximo próxima", "this": "este esta neste nesta", "how many": "quantos quantas", "how much": "quanto", "when": "quando", "cost": "custou custa", "spent": "gastei", "drive": "dirigi", "buy": "comprei"],
                    drop: "o a os as um uma de do da dos das em no na e ou que meu minha eu não por para com é foi"),
    ]
    private static let phrases: [String: [String: String]] = [
        "hi": ["रसीदें": "receipt", "रसीद": "receipt", "इनवॉइस": "invoice", "बकाया": "unpaid", "दवाइयाँ": "medicine", "दवा": "medicine", "काम": "task", "आज": "today", "पिछले महीने": "last month", "इस महीने": "this month", "पिछले हफ़्ते": "last week", "इस हफ़्ते": "this week",
               "पिछले साल": "last year", "इस साल": "this year", "कितने मील": "how many mile", "मील": "mile", "कितना": "how much", "कितने": "how much", "कब": "when", "मैंने": "", "गाड़ी चलाई": "drive", "की ": "", "के ": "", "का ": "", "थी": "", "है": ""],
        "ja": ["レシート": "receipt", "請求書": "invoice", "未払い": "unpaid", "薬": "medicine", "タスク": "task", "今日": "today", "昨日": "yesterday", "明日": "tomorrow", "先月": "last month", "今月": "this month", "来月": "next month", "先週": "last week", "今週": "this week", "来週": "next week",
               "去年": "last year", "今年": "this year", "来年": "next year", "何マイル": "how many mile", "マイル": "mile", "いくら": "how much", "いつ": "when", "運転した": "drive", "だった": "", "の": "", "は": "", "を": "", "が": "", "？": ""],
        "zh": ["收据": "receipt", "发票": "invoice", "未付款": "unpaid", "药": "medicine", "任务": "task", "今天": "today", "昨天": "yesterday", "明天": "tomorrow", "上个月": "last month", "这个月": "this month", "本月": "this month", "下个月": "next month", "上周": "last week", "这周": "this week", "下周": "next week",
               "去年": "last year", "今年": "this year", "明年": "next year", "多少英里": "how many mile", "英里": "mile", "多少钱": "how much", "多少": "how much", "什么时候": "when", "开了": "drive", "我": "", "的": "", "了": "", "？": ""],
    ]

    // MARK: words and dates

    /// Words that carry no meaning of their own in a question.
    private static let small: Set<String> = Set(["what", "when", "where", "which", "who", "how", "much", "many", "did", "does", "do", "is", "are", "was", "were", "the", "a", "an", "my", "me", "i", "we", "our", "of", "for", "from", "to", "in",
        "on", "at", "by", "with", "and", "or", "it", "its", "that", "this", "there", "have", "has", "had", "show", "find", "list", "get", "give", "tell", "all", "any", "about", "cost", "price", "pay", "paid", "thing", "stuff", "need", "be", "will",
        "can", "please", "during", "since", "last", "next", "so", "up", "out", "off", "not", "am", "if"].flatMap { words($0) })

    /// Lower-case words without accents or plural endings, split the way each language writes them.
    static func words(_ text: String) -> [String] {
        let plain = text.replacingOccurrences(of: "to-do", with: "todo", options: .caseInsensitive).folding(options: [.diacriticInsensitive, .caseInsensitive, .widthInsensitive], locale: nil).lowercased()
        var out: [String] = []
        plain.enumerateSubstrings(in: plain.startIndex..., options: [.byWords, .substringNotRequired]) { _, r, _, _ in
            var w = String(plain[r])
            if w.hasSuffix("'s") { w.removeLast(2) }
            if w.count > 4, w.hasSuffix("ies") { w = w.dropLast(3) + "y" } else if w.count > 3, w.hasSuffix("s"), !w.hasSuffix("ss") { w.removeLast() }
            out.append(w)
        }
        return out
    }
    /// "drill" finds "drills" and "screwdriver" finds "screwdrivers"; "car" does not find "carpet".
    private static func has(_ bag: Set<String>, _ w: String) -> Bool {
        if bag.contains(w) { return true }
        guard w.count >= 5 else { return false }
        return bag.contains { $0.count >= 5 && ($0.hasPrefix(w) || w.hasPrefix($0)) }
    }

    /// "yesterday", "last week", "this month", "in March", "2026": the days meant, taken out of the words.
    static func span(_ words: inout [String], now: Date, cal: Calendar) -> [DateInterval]? {
        func take(_ n: Int, at i: Int) { words.removeSubrange(i..<(i + n)) }
        let today = cal.startOfDay(for: now)
        for (w, back) in [("today", 0), ("yesterday", -1), ("tomorrow", 1)] {
            if let i = words.firstIndex(of: w), let d = cal.date(byAdding: .day, value: back, to: today) { take(1, at: i); return cal.dateInterval(of: .day, for: d).map { [$0] } }
        }
        for (w, unit) in [("week", Calendar.Component.weekOfYear), ("month", .month), ("year", .year)] {
            let steps = ["thi": 0, "last": -1, "next": 1]
            // "last month", and "mes pasado" the other way round.
            guard let i = words.firstIndex(of: w), let k = [i - 1, i + 1].first(where: { words.indices.contains($0) && steps[words[$0]] != nil }),
                  let step = steps[words[k]], let d = cal.date(byAdding: unit, value: step, to: now) else { continue }
            take(2, at: min(i, k)); return cal.dateInterval(of: unit, for: d).map { [$0] }
        }
        let year = words.firstIndex { $0.count == 4 && (Int($0).map { (1990...2100).contains($0) } ?? false) }
        var english = Calendar(identifier: .gregorian), own = english
        english.locale = Locale(identifier: "en_US"); own.locale = Localizer.shared.locale
        for symbols in [english.monthSymbols, own.monthSymbols] {
            for (n, name) in symbols.enumerated() {
                let key = Self.words(name).first ?? name.lowercased()
                // "may" is also just a word: it needs "in" before it or a year after it.
                guard let i = words.firstIndex(of: key), key != "may" || (i > 0 && words[i - 1] == "in") || (year == i + 1) else { continue }
                // Without a year: the last one that was and the next one to come ("rent in January", asked in December).
                let y = cal.component(.year, from: now), past = n + 1 > cal.component(.month, from: now) ? y - 1 : y
                let years = year.flatMap { Int(words[$0]) }.map { [$0] } ?? [past, past + 1]
                for k in [i, year].compactMap({ $0 }).sorted(by: >) { take(1, at: k) }
                return years.compactMap { cal.date(from: DateComponents(year: $0, month: n + 1, day: 1)) }.compactMap { cal.dateInterval(of: .month, for: $0) }
            }
        }
        if let year, let y = Int(words[year]), let d = cal.date(from: DateComponents(year: y, month: 6, day: 1)) { take(1, at: year); return cal.dateInterval(of: .year, for: d).map { [$0] } }
        return nil
    }

    // MARK: what there is

    /// Everything kept in Tenzy that isn't locked away. Read fresh each time the page opens.
    @MainActor static func gather() async -> [Item] {
        let loc = Localizer.shared.locale
        var out: [Item] = PlannerStore.shared.entries.map {
            Item(id: "p\($0.id)", source: .planner, title: $0.text, detail: [$0.list, $0.person ?? "", $0.place, $0.done ? L("Done") : ""].filter { !$0.isEmpty }.joined(separator: " · "), date: $0.due)
        }
        out += InvoiceStore.shared.docs.map { d in
            Item(id: "i\(d.id)", source: .invoice, title: "\(d.number) \(d.who)".trimmingCharacters(in: .whitespaces), detail: d.lines.map(\.what).joined(separator: ", "), date: d.date,
                 amount: Invoice.money(d.total, currency: d.currency, locale: loc), more: "\(d.to) \(d.notes) \(d.paid ? "paid" : "unpaid")")
        }
        out += MileageStore.shared.trips.map { Item(id: "t\($0.id)", source: .trip, title: "\($0.from) → \($0.to)", detail: $0.why, date: $0.date, amount: "\(Amount.typed($0.counted)) mi", miles: $0.counted) }
        out += PriceListStore.shared.items.map { Item(id: "l\($0.id)", source: .price, title: $0.name, amount: Amount.typed($0.price)) }
        out += MedStore.shared.meds.map { Item(id: "m\($0.id)", source: .medicine, title: $0.name, detail: [$0.dose, $0.note].filter { !$0.isEmpty }.joined(separator: " · ")) }
        return out + (await Task.detached(priority: .userInitiated) { () -> [Item] in
            var o: [Item] = ReceiptStore.saved().map {
                Item(id: "r\($0.id)", source: .receipt, title: $0.store.isEmpty ? L("Receipt") : $0.store, detail: ($0.items + [$0.note]).filter { !$0.isEmpty }.joined(separator: ", "), date: $0.purchaseDate ?? $0.addedAt, amount: $0.total, more: String($0.rawText.prefix(8_000)))
            }
            o += HomeInventory.load().map { Item(id: "h\($0.id)", source: .inventory, title: $0.name, detail: [L($0.room), $0.serial].filter { !$0.isEmpty }.joined(separator: " · "), date: $0.added, amount: $0.value.map { Amount.typed($0) } ?? "") }
            o += RunHistory.all().map { Item(id: "k\($0.id)", source: .result, title: $0.tool, detail: String(($0.text ?? $0.files.joined(separator: ", ")).prefix(160)), date: $0.when, more: String(($0.text ?? "").prefix(20_000))) }
            for s in RunningList.all() {
                let rows = RunningList.read(s.file).components(separatedBy: .newlines).filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
                for (n, r) in rows.dropFirst().enumerated() {
                    let f = RunningList.fields(r).filter { !$0.isEmpty }
                    o.append(Item(id: "s\(s.file)#\(n)", source: .sheet, title: f.prefix(3).joined(separator: " · "), detail: s.name, more: f.joined(separator: " ")))
                }
            }
            return o
        }.value)
    }
}

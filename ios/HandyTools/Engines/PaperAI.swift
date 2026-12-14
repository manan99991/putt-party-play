import Foundation

/// "What is this?" for writing, read by meaning first (10 Dec). The rules (Paper.classify) named 4 of 13 real photos
/// right — a farm to-do board came back a bill, a rota a menu, receipts bills, posters lists. On a phone with Apple
/// Intelligence the on-device model reads the text and says what kind of thing it is, the way a person would; the
/// rules then build that kind's summary from the text itself (totals, dishes, names by day), so the model only ever
/// chooses the kind and never writes a number. Without the model, the rules' answer stands.
enum PaperAI {
    static func classify(_ lines: [DocEngine.OCRLine], now: Date = Date(), timeout: TimeInterval = 15) async -> Paper.Read? {
        guard let rules = Paper.classify(lines, now: now) else { return nil }
        guard AIEngine.isAvailable else { return rules }
        let text = String(lines.map(\.text).joined(separator: "\n").prefix(2500))
        guard let answer = try? await AIEngine.run(instructions: instructions, prompt: text, timeout: timeout, cloud: false),
              let kind = kind(in: answer) else { return rules }
        return pick(rules: rules, model: kind, lines: lines, now: now)
    }

    /// The model's kind wins, except "page" (it says nothing) — and the rules still write the summary for that kind.
    static func pick(rules: Paper.Read, model: Paper.Kind, lines: [DocEngine.OCRLine], now: Date) -> Paper.Read {
        guard model != rules.kind, model != .page else { return rules }
        return Paper.classify(lines, now: now, as: model) ?? rules
    }

    /// The first kind word in the model's answer ("receipt", "It's a menu."), nil if none.
    static func kind(in answer: String) -> Paper.Kind? {
        let low = answer.lowercased()
        let words: [(String, Paper.Kind)] = [("receipt", .receipt), ("menu", .menu), ("schedule", .schedule), ("rota", .schedule),
                                             ("calendar", .calendar), ("list", .lists), ("poster", .poster), ("flyer", .poster),
                                             ("business card", .card), ("card", .card), ("label", .label), ("bill", .bill),
                                             ("invoice", .bill), ("letter", .bill), ("page", .page)]
        let hits = words.compactMap { w, k -> (String.Index, Paper.Kind)? in low.range(of: "\\b\(w)s?\\b", options: .regularExpression).map { ($0.lowerBound, k) } }
        return hits.min { $0.0 < $1.0 }?.1
    }

    static let instructions = """
    You are shown the text read from a photo by the phone's camera (it may have mistakes and odd line breaks). \
    Say what kind of thing was photographed. Answer with exactly one of these words:
    receipt — a shop, restaurant or till receipt, or a sales receipt, showing what was bought and paid
    bill — an invoice, a bill or statement asking for payment, or a letter
    menu — a restaurant, café or takeaway menu: dishes or drinks with prices
    schedule — a rota or schedule board: people or jobs by day of the week
    calendar — a calendar page with the dates of a month
    lists — a to-do list, checklist, shopping list, or notes written as a list (whiteboards, sticky notes)
    poster — an event poster or flyer: something happening, with a date or time
    card — a business card
    label — a product, food or medicine label or packaging
    page — anything else (a page of a book, an article, a form)
    """
}

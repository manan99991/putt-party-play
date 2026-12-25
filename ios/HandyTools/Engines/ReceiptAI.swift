import Foundation
#if canImport(FoundationModels)
import FoundationModels
#endif

/// Receipts read by meaning first (10 Dec, Manan: "use on-device AI — your logic is not working"). On a phone with Apple
/// Intelligence the on-device model reads the camera's text the way a person would (which number is the total, which is
/// the cash handed over, the shop's name under a logo); the rules (DataGrab.receipt) still run on every phone and fill
/// anything the model leaves out.
///
/// Grounding: the model may only pick a total, subtotal, tax or price that is actually printed on the receipt. A number
/// that isn't in the text is thrown away, so it can never invent an amount — the worst thing an expense tool could do.
enum ReceiptAI {
    /// Rules first (instant, every phone), then the model's reading laid over it where it's grounded.
    static func read(_ text: String, timeout: TimeInterval = 8) async -> DataGrab.Receipt {
        var r = await reading(text, timeout: timeout)
        // A form's own words ("Shop Name") are not a shop.
        if ExpenseCheck.isPlaceholder(r.merchant) { r.merchant = "" }
        return r
    }
    /// What the rules alone read: at once, on any phone.
    static func plain(_ text: String) -> DataGrab.Receipt {
        var r = DataGrab.receipt(text); if ExpenseCheck.isPlaceholder(r.merchant) { r.merchant = "" }; return r
    }
    private static func reading(_ text: String, timeout: TimeInterval) async -> DataGrab.Receipt {
        let rules = DataGrab.receipt(text)
        // The model may only pick what is printed: with the numbers written one way and no currency sign taken for a digit.
        #if canImport(FoundationModels)
        if #available(iOS 26, *), AIEngine.isAvailable || Deadline.hanging.contains(.intelligence), let ai = await model(text, timeout: timeout) {
            return merge(rules: rules, ai: ai, text: text)
        }
        #endif
        return rules
    }

    /// What the model read, in plain values (kept separate from FoundationModels so merging is unit-tested).
    struct Reading: Equatable {
        var merchant = ""; var date = ""; var total: Double?; var subtotal: Double?; var tax: Double?; var tip: Double?
        var items: [(String, Double)] = []
        static func == (a: Reading, b: Reading) -> Bool { a.merchant == b.merchant && a.total == b.total && a.items.map(\.0) == b.items.map(\.0) }
    }

    /// Every amount printed on the receipt (as the rules read money), to check the model against.
    static func printedAmounts(_ text: String) -> [Double] {
        DataGrab.matches(DataGrab.moneyPattern, in: text).compactMap { m -> Double? in
            var s = m.replacingOccurrences(of: #"[^\d.,-]"#, with: "", options: .regularExpression)
            if let c = s.lastIndex(of: ","), let d = s.lastIndex(of: "."), c > d { s = s.replacingOccurrences(of: ".", with: "").replacingOccurrences(of: ",", with: ".") }
            else if s.contains(","), !s.contains("."), s.split(separator: ",").last?.count == 2 { s = s.replacingOccurrences(of: ",", with: ".") }
            else { s = s.replacingOccurrences(of: ",", with: "") }
            return Double(s)
        }
    }
    static func isPrinted(_ v: Double?, in printed: [Double]) -> Bool {
        guard let v else { return false }
        return printed.contains { abs($0 - v) < 0.006 }
    }

    /// The model wins where it's grounded and the rules disagree or found nothing; the rules keep what the model missed.
    static func merge(rules: DataGrab.Receipt, ai: Reading, text: String) -> DataGrab.Receipt {
        var r = rules
        let printed = printedAmounts(ReceiptWords.prepared(text))
        if DataGrab.agrees(rules) { /* the lines bear the rules' total out: the model doesn't change it */ }
        else if isPrinted(ai.total, in: printed), let t = ai.total, t > 0 {
            // Keep the rules' total only when the model's is the cash handed over (rules total + change also printed).
            r.total = t; r.added = false
        }
        if r.subtotal == nil, isPrinted(ai.subtotal, in: printed) { r.subtotal = ai.subtotal }
        if r.tax == nil, isPrinted(ai.tax, in: printed) { r.tax = ai.tax }
        if r.tip == nil, isPrinted(ai.tip, in: printed) { r.tip = ai.tip }
        let shop = ai.merchant.trimmingCharacters(in: .whitespacesAndNewlines)
        // The shop name must be on the receipt too (the model may tidy its case or spacing, not make one up).
        if !shop.isEmpty, text.lowercased().replacingOccurrences(of: " ", with: "").contains(shop.lowercased().replacingOccurrences(of: " ", with: "").prefix(12)) {
            r.merchant = shop
        }
        if r.date == nil, !ai.date.isEmpty { r.date = DataGrab.printedDates(in: ai.date, dayFirst: DataGrab.numericDateOrder(in: text) ?? ReceiptWords.dayFirst(text)).first ?? DataGrab.calendarDates(in: ai.date).first }
        // Items: the model's list when its prices are all printed and it found more lines than the rules did.
        let grounded = ai.items.filter { isPrinted($0.1, in: printed) && !$0.0.trimmingCharacters(in: .whitespaces).isEmpty }
        if grounded.count == ai.items.count, grounded.count > r.items.count {
            r.items = grounded
            r.lines = grounded.map { DataGrab.Receipt.Line(name: $0.0, qty: nil, unit: nil, amount: $0.1) }
        }
        return r
    }

    #if canImport(FoundationModels)
    @available(iOS 26.0, *)
    @Generable struct AIItem {
        @Guide(description: "What was bought, as printed") var name: String
        @Guide(description: "That line's amount, exactly as printed") var amount: Double
    }
    @available(iOS 26.0, *)
    @Generable struct AIReceipt {
        @Guide(description: "The shop or business name, as printed near the top") var merchant: String
        @Guide(description: "The purchase date as printed, or empty") var date: String
        @Guide(description: "The final amount the customer paid, after tax and rounding. Not the cash handed over, not the change") var total: Double?
        @Guide(description: "Subtotal before tax, if printed") var subtotal: Double?
        @Guide(description: "Total tax, if printed") var tax: Double?
        @Guide(description: "Tip, if printed") var tip: Double?
        @Guide(description: "The items bought, at most 40") var items: [AIItem]
    }

    @available(iOS 26.0, *)
    static func model(_ text: String, timeout: TimeInterval) async -> Reading? {
        let trimmed = String(text.prefix(5000))
        guard !trimmed.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        // 23 Dec: raced in a task group before, which waits for the loser too: a model that never answered held the receipt for good.
        // Once it hasn't answered, the next receipts don't each wait for it again: the rules read them, and it's asked again in two minutes.
        guard Rest.shared.awake else { return nil }
        let from = Date()
        let answer = await Deadline.wait(for: .intelligence, timeout) { () -> Reading? in
            let instructions = """
            You read shop receipts from a phone camera. The text may be out of order: labels and their amounts are \
            often on separate lines. Work out which printed number is which. The total is what the customer paid in \
            the end (after tax and any rounding); cash given and change are not the total. Copy numbers exactly as \
            printed. Leave a field empty rather than guess.
            """
            guard let out = await AIEngine.generate(AIReceipt.self, instructions: instructions, prompt: "Receipt text:\n" + trimmed, cloud: false) else { return nil }
            return Reading(merchant: out.merchant, date: out.date, total: out.total, subtotal: out.subtotal, tax: out.tax, tip: out.tip,
                           items: out.items.map { ($0.name, $0.amount) })
        } ?? nil
        if answer == nil, !Task.isCancelled, Date().timeIntervalSince(from) > timeout - 0.2 { Rest.shared.begin() }
        return answer
    }
    #endif

    private final class Rest: @unchecked Sendable {
        static let shared = Rest()
        private let lock = NSLock(); private var until = Date.distantPast
        var awake: Bool { lock.lock(); defer { lock.unlock() }; return Date() >= until }
        func begin() { lock.lock(); until = Date().addingTimeInterval(120); lock.unlock() }
    }
}

import Foundation
#if canImport(FoundationModels)
import FoundationModels
#endif

/// What a scanned page is, read by meaning first (10 Dec audit): on a phone with Apple Intelligence the on-device model
/// says whether it's a bill, receipt, letter, form or ID, who it's from, what's owed and by when. Like receipts, the
/// model is grounded: an amount must be printed on the page, a due date must be a date printed on the page, and the
/// sender must appear in the text — anything else is dropped and the rules' reading stands.
enum ScanSmartAI {
    static func read(_ text: String, now: Date = Date(), timeout: TimeInterval = 15) async -> ScanSmart.Read {
        let rules = ScanSmart.read(text, now: now)
        #if canImport(FoundationModels)
        if #available(iOS 26, *), AIEngine.isAvailable, let ai = await model(text, timeout: timeout) {
            return merge(rules: rules, ai: ai, text: text, now: now)
        }
        #endif
        return rules
    }

    struct Reading: Equatable { var kind = ""; var from = ""; var amount: Double?; var due = "" }

    static func merge(rules: ScanSmart.Read, ai: Reading, text: String, now: Date = Date()) -> ScanSmart.Read {
        var r = rules
        if let k = ScanSmart.Kind(rawValue: ai.kind.lowercased()), k != .other { r.kind = k }
        let from = ai.from.trimmingCharacters(in: .whitespacesAndNewlines)
        let squash: (String) -> String = { $0.lowercased().filter { $0.isLetter || $0.isNumber } }
        if from.count >= 2, squash(text).contains(squash(from)) { r.from = from }
        if ReceiptAI.isPrinted(ai.amount, in: ReceiptAI.printedAmounts(text)) { r.amount = ai.amount }
        if !ai.due.isEmpty, let d = DataGrab.printedDates(in: ai.due).first ?? DataGrab.calendarDates(in: ai.due).first {
            let printed = DataGrab.printedDates(in: text) + DataGrab.calendarDates(in: text)
            let cal = Calendar.current
            if printed.contains(where: { cal.isDate($0, inSameDayAs: d) }) { r.due = d }
        }
        // The file name follows the better reading.
        r.name = ScanSmart.fileName(r, text: text, now: now)
        return r
    }

    #if canImport(FoundationModels)
    @available(iOS 26.0, *)
    @Generable struct AIScan {
        @Guide(description: "One of: bill, receipt, letter, form, id, other") var kind: String
        @Guide(description: "The company, office or person it is from, as printed") var from: String
        @Guide(description: "The amount owed or paid, exactly as printed, if any") var amount: Double?
        @Guide(description: "The date it must be paid or answered by, as printed, or empty") var due: String
    }

    @available(iOS 26.0, *)
    static func model(_ text: String, timeout: TimeInterval) async -> Reading? {
        let t = String(text.prefix(4000))
        guard !t.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        return await withTaskGroup(of: Reading?.self) { group in
            group.addTask {
                let session = LanguageModelSession(instructions: """
                You read a page someone scanned with their phone: a bill, receipt, letter, form or ID. Say what it is, \
                who sent it, the amount owed (for a bill) or paid (for a receipt), and the date it must be paid or \
                answered by. Copy numbers and dates exactly as printed. Leave a field empty rather than guess.
                """)
                guard let o = try? await session.respond(to: "Scanned page:\n" + t, generating: AIScan.self).content else { return nil }
                return Reading(kind: o.kind, from: o.from, amount: o.amount, due: o.due)
            }
            group.addTask { try? await Task.sleep(nanoseconds: UInt64(timeout * 1_000_000_000)); return nil }
            let first = await group.next() ?? nil
            group.cancelAll()
            return first
        }
    }
    #endif
}

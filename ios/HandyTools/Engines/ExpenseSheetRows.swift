import Foundation

/// The app-only half of ExpenseSheet (it needs SmartReceipts): choosing a sheet and adding a receipt to it.
extension ExpenseSheet {
    /// Picks an existing sheet, or makes a new one with the full expense columns.
    static func choose(_ file: String) {
        let f = file.hasSuffix(".csv") ? file : file + ".csv"
        if RunningList.read(f).isEmpty { RunningList.write(f, SmartReceipts.header) }
        RunningList.chosenExpenseSheet = f
    }
    // MARK: adding

    /// The row this receipt becomes, under the sheet's own columns (what the preview shows before Save).
    static func row(_ r: DataGrab.Receipt, category: String, header: String?) -> [String] {
        var e = SmartReceipts.Entry(id: "card-" + UUID().uuidString, from: "Photo", taken: Date(), receipt: r)
        e.category = category
        let text = SmartReceipts.rows([e], header: header)
        return text.components(separatedBy: "\n").dropFirst().first.map(RunningList.fields) ?? []
    }

    /// The outcome of adding one receipt.
    enum Added: Equatable { case row(Int), already, failed }

    /// Adds the receipt to the sheet; `.row(n)` is the spreadsheet row it is on (the header is row 1).
    static func add(_ r: DataGrab.Receipt, category: String, to file: String) -> Added {
        let before = RunningList.read(file)
        let header = before.components(separatedBy: .newlines).first { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
        var e = SmartReceipts.Entry(id: "card-" + UUID().uuidString, from: "Photo", taken: Date(), receipt: r)
        e.category = category
        let incoming = SmartReceipts.rows([e], header: header)
        let merged = RunningList.merged(existing: before, incoming: incoming)
        let was = RunningList.rowCount(before), now = RunningList.rowCount(merged)
        if now == was { return .already }
        guard RunningList.write(file, merged) else { return .failed }
        return .row(now + 1)
    }
}

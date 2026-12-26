import Foundation

/// Where receipts land, said and shown (26 Dec, owner: "how do the expenses get sent to the excel sheet?"). Tenzy keeps every
/// sheet's rows itself (RunningList), and keeps a real Excel copy of the expense sheet in a folder the person picked in Files
/// (iCloud Drive › Tenzy, say), so "Expenses.xlsx" is a file they can see, open in Excel or Numbers, and send. The first time,
/// they pick or make the sheet; after that every receipt helper adds to it. Pure parts are unit-tested (ExpenseSheetTests).
enum ExpenseSheet {
    static let defaultFile = "Expenses.csv"
    private static let folderKey = "expense.sheet.folder"

    /// The sheet receipts go into now (the picked one, else this month's).
    static var file: String { RunningList.target(pattern: RunningList.defaultName) }
    /// True once the person picked or made the sheet; until then the card asks first.
    static var chosen: Bool { RunningList.chosenExpenseSheet != nil }
    /// The sheet's name as a person sees it, with its real ending: "Expenses.xlsx".
    static func shownName(_ file: String) -> String { (file as NSString).deletingPathExtension + ".xlsx" }

    /// Picks an existing sheet, or makes a new one with the full expense columns.
    static func choose(_ file: String) {
        let f = file.hasSuffix(".csv") ? file : file + ".csv"
        if RunningList.read(f).isEmpty { RunningList.write(f, SmartReceipts.header) }
        RunningList.chosenExpenseSheet = f
    }
    /// A new sheet's file name that isn't taken: "Expenses.csv", else "Expenses (2).csv".
    static func freshName(_ base: String = "Expenses", taken: Set<String>) -> String {
        let clean = base.trimmingCharacters(in: .whitespaces).isEmpty ? "Expenses" : base.trimmingCharacters(in: .whitespaces)
        if !taken.contains(clean + ".csv") { return clean + ".csv" }
        return RunningList.nextName(after: clean + ".csv", taken: taken)
    }

    // MARK: the folder in Files

    /// Keeps the folder the person picked (a bookmark, so it opens again after a restart).
    @discardableResult static func remember(folder url: URL) -> Bool {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        guard let d = try? url.bookmarkData(options: [], includingResourceValuesForKeys: nil, relativeTo: nil) else { return false }
        AppGroup.defaults.set(d, forKey: folderKey)
        mirror(file)
        return true
    }
    static func forgetFolder() { AppGroup.defaults.removeObject(forKey: folderKey) }
    static var folder: URL? {
        guard let d = AppGroup.defaults.data(forKey: folderKey) else { return nil }
        var stale = false
        return try? URL(resolvingBookmarkData: d, options: [], relativeTo: nil, bookmarkDataIsStale: &stale)
    }

    /// Where it is, in the words Files uses: "Files › iCloud Drive › Tenzy › Expenses.xlsx", or Tenzy's own My sheets.
    static func whereItIs(_ file: String) -> String { place(folderPath: folder?.path, name: shownName(file)) }
    /// Pure: the path of the picked folder said as Files shows it.
    static func place(folderPath: String?, name: String) -> String {
        guard let p = folderPath, !p.isEmpty else { return "Tenzy › My sheets › " + name }
        var parts = p.split(separator: "/").map(String.init)
        if let i = parts.firstIndex(where: { $0.hasPrefix("com~apple~CloudDocs") }) { parts = ["iCloud Drive"] + parts[(i + 1)...] }
        else if let i = parts.firstIndex(of: "Mobile Documents"), i + 1 < parts.count { parts = ["iCloud Drive"] + parts[(i + 2)...] }
        else if let i = parts.firstIndex(of: "File Provider Storage") { parts = ["On My iPhone"] + parts[(i + 1)...] }
        else { parts = Array(parts.suffix(2)) }
        return (["Files"] + parts + [name]).joined(separator: " › ")
    }

    /// The Excel copy, written again after every change to the expense sheet. Quietly does nothing without a folder.
    @discardableResult static func mirror(_ written: String) -> URL? {
        guard written == file, let dir = folder else { return nil }
        let scoped = dir.startAccessingSecurityScopedResource()
        defer { if scoped { dir.stopAccessingSecurityScopedResource() } }
        let rows = RunningList.table(written)
        guard !rows.isEmpty, let data = XLSXWriter.workbook(rows: rows, sheetName: "Expenses") else { return nil }
        let out = dir.appendingPathComponent(shownName(written))
        var err: NSError?
        var ok = false
        NSFileCoordinator().coordinate(writingItemAt: out, options: .forReplacing, error: &err) { u in ok = (try? data.write(to: u, options: .atomic)) != nil }
        return ok ? out : nil
    }

    /// The Excel file to open in Excel or Numbers: the copy in Files when there is one, else one made now.
    static func excelFile(_ file: String) -> URL? {
        if let dir = folder {
            let u = dir.appendingPathComponent(shownName(file))
            if FileManager.default.fileExists(atPath: u.path) { return u }
        }
        let rows = RunningList.table(file)
        guard !rows.isEmpty, let data = XLSXWriter.workbook(rows: rows, sheetName: "Expenses") else { return nil }
        let u = FileManager.default.temporaryDirectory.appendingPathComponent(shownName(file))
        return (try? data.write(to: u, options: .atomic)) != nil ? u : nil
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

import SwiftUI
import UniformTypeIdentifiers

/// The end of every receipt job — "Read a receipt", "Receipt to one expense row", the ready-made "Receipt into this month's
/// expense sheet", Build your own and a receipt held back by the daily autorun: the receipt as an editable card (shop, date,
/// every line, tax, total, category), a mismatch said on the total itself with both numbers one tap away, the row it will
/// become, the sheet it goes into and where that sheet is, and "Add to sheet" right there. Never a dead end (26 Dec, owner:
/// "how do the expenses get sent to the excel sheet?").
struct ReceiptResult: View {
    let photo: UIImage?
    @State private var r: DataGrab.Receipt
    @State private var kept = false
    @State private var totalText: String
    @State private var taxText: String
    @State private var amountTexts: [String]
    @State private var category: String
    @State private var picked: Double?          // the total the person tapped (lines' or printed)
    @State private var typedTotal = false
    @State private var override = false
    @State private var dateTouched = false
    @State private var added: ExpenseSheet.Added?
    @State private var addedFile = ""
    @State private var askingSheet = false
    @State private var pickingFolder = false
    @State private var excel: URL?

    /// The receipt's text, when the on-device AI should take a second, smarter read (grounded in the printed numbers).
    private let refineText: String?

    static let categories = ["Meals", "Groceries", "Fuel", "Travel", "Lodging", "Parking & tolls", "Office & shipping",
                             "Supplies & hardware", "Phone, internet & software", "Health", "Other"]

    init(receipt: DataGrab.Receipt, photo: UIImage?, refineFrom text: String? = nil) {
        self.photo = photo
        self.refineText = text
        _r = State(initialValue: receipt)
        _totalText = State(initialValue: receipt.total.map { String(format: "%.2f", $0) } ?? "")
        _taxText = State(initialValue: receipt.tax.map { String(format: "%.2f", $0) } ?? "")
        _amountTexts = State(initialValue: receipt.lines.map { String(format: "%.2f", $0.amount) })
        _category = State(initialValue: SmartReceipts.category(receipt))
    }

    private func money(_ v: Double) -> String { String(format: "%@%.2f", r.currency.isEmpty ? "" : r.currency, v) }
    private var meta: String {
        [r.number.isEmpty ? nil : "#\(r.number)", r.payment.isEmpty ? nil : r.payment].compactMap { $0 }.joined(separator: " · ")
    }
    /// The lines and the printed total still disagree and nobody has said which is right.
    private var mismatch: ReceiptFix.Mismatch? { picked == nil && !typedTotal ? ReceiptFix.mismatch(r) : nil }
    private var problems: (block: String?, unsure: Set<String>) { DataGrab.entryProblems(r) }
    /// What still stops "Add to sheet": no total, or a mismatch not yet settled with a tap (or the "as shown" switch).
    private var stopper: String? {
        guard let t = r.total, t > 0 else { return L("Type the total from the receipt first.") }
        if mismatch != nil, !override { return L("Pick one of the two totals above first.") }
        if let b = problems.block, ReceiptFix.mismatch(r) == nil, picked == nil, !typedTotal, !override { return L(b) }
        return nil
    }
    private var sheetFile: String { ExpenseSheet.file }

    var body: some View {
        content.task(id: refineText) {
            guard let t = refineText, AIEngine.isAvailable else { return }
            let smart = await ReceiptAI.read(t)
            // Never overwrite something the person already corrected by hand.
            guard !override, !dateTouched, !kept, picked == nil, !typedTotal, added == nil else { return }
            load(smart)
        }
    }

    private func load(_ x: DataGrab.Receipt) {
        r = x
        totalText = x.total.map { String(format: "%.2f", $0) } ?? totalText
        taxText = x.tax.map { String(format: "%.2f", $0) } ?? ""
        amountTexts = x.lines.map { String(format: "%.2f", $0.amount) }
        category = SmartReceipts.category(x)
    }

    @ViewBuilder private var content: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            card
            if added == nil {
                goesInto
                Button { tappedAdd() } label: {
                    Label(L("Add to sheet"), systemImage: "tablecells.badge.ellipsis").frame(maxWidth: .infinity)
                }.primaryButton().disabled(stopper != nil).accessibilityIdentifier("receipt-add-expenses")
                if let stopper {
                    Text(stopper).font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("receipt-add-why")
                }
                if problems.block != nil, ReceiptFix.mismatch(r) == nil, picked == nil, !typedTotal {
                    // A misread that can't be typed over: the person can say the receipt really reads this way.
                    Toggle(isOn: $override) { Text(L("I've checked it against the receipt, add it as shown")).font(HandyFont.caption) }
                        .tint(HandyColor.amber).accessibilityIdentifier("receipt-override")
                }
            } else {
                addedCard
            }
            if photo != nil {
                Button { keep() } label: {
                    Label(kept ? L("Kept in Receipts") : L("Keep the receipt (for returns and warranty)"), systemImage: kept ? "checkmark.circle.fill" : "tray.and.arrow.down.fill")
                        .frame(maxWidth: .infinity)
                }.secondaryButton().disabled(kept).accessibilityIdentifier("receipt-keep")
                if kept {
                    Text(L("It's in Warranty & Receipts with the photo. Search it later by shop or item, and set a warranty or return date there."))
                        .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }
            }
            CopyButton(text: DataGrab.receiptCSV(r), title: "Copy")
        }
        .sheet(isPresented: $askingSheet) { SheetChooser(pickFolder: { askingSheet = false; DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { pickingFolder = true } }) { file in askingSheet = false; ExpenseSheet.choose(file); add() } }
        .fileImporter(isPresented: $pickingFolder, allowedContentTypes: [.folder]) { res in
            if case .success(let u) = res { ExpenseSheet.remember(folder: u); excel = ExpenseSheet.excelFile(addedFile.isEmpty ? sheetFile : addedFile) }
        }
    }

    // MARK: the receipt

    private var card: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack(alignment: .top, spacing: HandySpacing.s12) {
                Image(systemName: "receipt").font(.nunito(size: 20, weight: .semibold)).foregroundStyle(HandyColor.onAccent)
                    .frame(width: 40, height: 40).background(HandyColor.accent, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                VStack(alignment: .leading, spacing: 2) {
                    TextField(L("Shop"), text: $r.merchant).font(HandyFont.cardTitle).accessibilityIdentifier("receipt-shop")
                        .padding(.horizontal, 4).background(unsure("shop") ? HandyColor.amber.opacity(0.18) : .clear, in: RoundedRectangle(cornerRadius: 6))
                    DateAsk(date: r.date) { r.date = $0; dateTouched = true }       // none on the receipt: empty until it's picked
                    if !meta.isEmpty { Text(meta).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                }
            }
            if !r.lines.isEmpty {
                Divider()
                ForEach(r.lines.indices, id: \.self) { i in lineRow(i) }
            }
            Divider()
            if let s = r.subtotal { sumRow(L("Subtotal"), s) }
            HStack {
                Text(r.taxRate.map { "\(L("Tax")) (\(DataGrab.formatRate($0))%)" } ?? L("Tax")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Spacer()
                TextField("0.00", text: $taxText).keyboardType(.decimalPad).multilineTextAlignment(.trailing).font(HandyFont.caption).monospacedDigit()
                    .frame(maxWidth: 90).padding(.horizontal, 4)
                    .background(unsure("tax") ? HandyColor.amber.opacity(0.18) : .clear, in: RoundedRectangle(cornerRadius: 6))
                    .onChange(of: taxText) { _, v in r.tax = Amount.parse(v) }
                    .accessibilityIdentifier("receipt-tax")
            }
            if let t = r.tip { sumRow(L("Tip"), t) }
            HStack {
                Text(L("Total")).font(HandyFont.cardTitle)
                Spacer()
                Text(r.currency).font(HandyFont.cardTitle)
                TextField("0.00", text: $totalText).keyboardType(.decimalPad).multilineTextAlignment(.trailing)
                    .font(HandyFont.cardTitle).monospacedDigit().frame(maxWidth: 120)
                    .padding(.horizontal, 4).background(mismatch != nil || unsure("total") ? HandyColor.amber.opacity(0.22) : .clear, in: RoundedRectangle(cornerRadius: 6))
                    .onChange(of: totalText) { _, v in
                        let n = Amount.parse(v)
                        if n != r.total, n != picked { typedTotal = true }
                        r.total = n
                    }
                    .accessibilityIdentifier("receipt-total")
            }
            if let m = mismatch { mismatchBox(m) }
            HStack {
                Text(L("Category")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Spacer()
                Menu {
                    ForEach(Self.categories, id: \.self) { c in Button(L(c)) { category = c } }
                } label: {
                    Label(L(category), systemImage: "tag").font(HandyFont.caption)
                }.accessibilityIdentifier("receipt-category")
            }
        }
        .cardStyle(padding: HandySpacing.s16)
    }

    private func lineRow(_ i: Int) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            if let q = r.lines[i].qty { Text("\(q == q.rounded() ? String(Int(q)) : String(q))×").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).monospacedDigit() }
            VStack(alignment: .leading, spacing: 0) {
                TextField(L("Item"), text: Binding(get: { i < r.lines.count ? r.lines[i].name : "" }, set: { if i < r.lines.count { r.lines[i].name = $0 } }))
                    .font(HandyFont.body)
                if let q = r.lines[i].qty, q > 1, let u = r.lines[i].unit { Text("\(money(u)) \(L("each"))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
            }
            Spacer(minLength: 8)
            TextField("0.00", text: Binding(get: { i < amountTexts.count ? amountTexts[i] : "" }, set: { v in
                guard i < amountTexts.count, i < r.lines.count else { return }
                amountTexts[i] = v
                if let a = Amount.parse(v) { r.lines[i].amount = a; r.items = r.lines.map { ($0.name, $0.amount) } }
            }))
            .keyboardType(.decimalPad).multilineTextAlignment(.trailing).font(HandyFont.body).monospacedDigit().frame(maxWidth: 90)
            .accessibilityIdentifier("receipt-line-\(i)")
        }
    }

    /// "Total looks off: the items add to $176.13" — and both numbers, one tap each.
    private func mismatchBox(_ m: ReceiptFix.Mismatch) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(m.subtotalBacksPrinted
                  ? LF("Total looks off: the items add to %@. The subtotal and tax agree with the printed total, so a line was probably misread.", money(m.fromLines))
                  : LF("Total looks off: the items add to %@.", money(m.fromLines)),
                  systemImage: "exclamationmark.triangle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("receipt-mismatch")
            HStack(spacing: HandySpacing.s8) {
                Button { use(m.printed) } label: {
                    VStack(spacing: 0) { Text(money(m.printed)).font(HandyFont.bodyStrong).monospacedDigit(); Text(L("printed total")).font(HandyFont.micro) }.frame(maxWidth: .infinity)
                }.secondaryButton().accessibilityIdentifier("receipt-use-printed")
                Button { use(m.fromLines) } label: {
                    VStack(spacing: 0) { Text(money(m.fromLines)).font(HandyFont.bodyStrong).monospacedDigit(); Text(L("items added up")).font(HandyFont.micro) }.frame(maxWidth: .infinity)
                }.secondaryButton().accessibilityIdentifier("receipt-use-lines")
            }
        }
        .padding(HandySpacing.s8)
        .background(HandyColor.amber.opacity(0.10), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    private func use(_ v: Double) {
        picked = v
        r.total = v
        totalText = String(format: "%.2f", v)
        override = true      // the person looked and chose: the numbers on the card are theirs
    }

    // MARK: where it goes

    /// The sheet, where it lives, and the row as it will be written: seen before anything is saved.
    private var goesInto: some View {
        let file = sheetFile
        let header = RunningList.read(file).components(separatedBy: .newlines).first { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
        let head = RunningList.fields(header ?? SmartReceipts.header)
        let row = ExpenseSheet.row(r, category: category, header: header)
        let shown = ["Date", "Merchant", "Total", "Tax", "Category"].compactMap { k in head.firstIndex(of: k).map { (k, row.indices.contains($0) ? row[$0] : "") } }
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack(spacing: 6) {
                Image(systemName: "tablecells").foregroundStyle(HandyColor.accent)
                Text(ExpenseSheet.chosen ? ExpenseSheet.shownName(file) : L("Your expense sheet")).font(HandyFont.bodyStrong).lineLimit(1)
                Spacer()
                if ExpenseSheet.chosen { Button(L("Change")) { askingSheet = true }.font(HandyFont.caption).accessibilityIdentifier("receipt-change-sheet") }
            }
            Text(ExpenseSheet.chosen ? ExpenseSheet.whereItIs(file) : L("The first time, you pick a sheet or make Expenses.xlsx."))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
                .accessibilityIdentifier("receipt-sheet-place")
            // The new row, as it will look in the sheet.
            VStack(spacing: 0) {
                HStack(spacing: 6) { ForEach(shown.indices, id: \.self) { i in Text(L(shown[i].0 == "Merchant" ? "Shop" : shown[i].0)).frame(maxWidth: .infinity, alignment: .leading) } }
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).padding(6)
                HStack(spacing: 6) { ForEach(shown.indices, id: \.self) { i in Text(shown[i].1.isEmpty ? "—" : shown[i].1).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading) } }
                    .font(HandyFont.caption).monospacedDigit().padding(6).background(HandyColor.accentSoft)
            }
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            .accessibilityElement(children: .combine).accessibilityIdentifier("receipt-row-preview")
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    @ViewBuilder private var addedCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            switch added {
            case .row(let n)?:
                Label(LF("Added to %1$@, row %2$d", ExpenseSheet.shownName(addedFile), n), systemImage: "checkmark.circle.fill")
                    .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success).accessibilityIdentifier("receipt-added")
            case .already?:
                Label(LF("Already in %@: the same shop, day and total.", ExpenseSheet.shownName(addedFile)), systemImage: "checkmark.circle")
                    .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textSecondary).accessibilityIdentifier("receipt-added")
            default:
                Label(L("Couldn't write the sheet just now. Nothing was lost: tap Add to sheet again."), systemImage: "exclamationmark.triangle.fill")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.amber)
            }
            Text(ExpenseSheet.whereItIs(addedFile)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).accessibilityIdentifier("receipt-sheet-place")
            if let excel {
                ShareButton(item: excel) { Label(L("Open in Excel / Numbers"), systemImage: "tablecells").frame(maxWidth: .infinity) }
                    .primaryButton().accessibilityIdentifier("receipt-open-excel")
            }
            if ExpenseSheet.folder == nil {
                Button { pickingFolder = true } label: { Label(L("Keep Expenses.xlsx in Files too"), systemImage: "folder.badge.plus").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("receipt-pick-folder")
            }
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    private func unsure(_ field: String) -> Bool { problems.unsure.contains(field) }

    private func sumRow(_ label: String, _ v: Double) -> some View {
        HStack { Text(label).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary); Spacer(); Text(money(v)).font(HandyFont.caption).monospacedDigit() }
    }

    // MARK: actions

    private func tappedAdd() {
        // UI tests that aren't about the first choice go straight to this month's sheet, as before.
        if ExpenseSheet.chosen || (Launch.uitest && !Launch.args.contains("-askSheet")) { add() } else { askingSheet = true }
    }

    private func add() {
        if r.date == nil { r.date = Date() }   // the date shown in the picker, today unless changed
        if ExpenseCheck.taxImpossible(r.tax, total: r.total ?? 0) { r.tax = nil }
        let file = sheetFile
        addedFile = file
        let out = ExpenseSheet.add(r, category: category, to: file)
        added = out == .failed ? nil : out
        if out == .failed { return }
        excel = ExpenseSheet.excelFile(file)
    }

    private func keep() {
        guard let photo else { return }
        let scan = ReceiptScan.Result(store: r.merchant.isEmpty ? "Receipt" : r.merchant, date: r.date,
                                      total: r.total.map { money($0) } ?? "", items: r.lines.map(\.name),
                                      rawText: DataGrab.receiptCSV(r))
        _ = ReceiptStore().add(image: photo, scan: scan, warrantyMonths: nil)
        kept = true
    }
}

/// The first time a receipt goes into a sheet: make "Expenses.xlsx" or pick a sheet already on the phone, and (if wanted)
/// a folder in Files where the Excel copy is kept.
struct SheetChooser: View {
    var pickFolder: () -> Void
    let chose: (String) -> Void
    @State private var sheets: [RunningList.Sheet] = []
    @State private var name = "Expenses"
    @Environment(\.dismiss) private var dismiss

    init(pickFolder: @escaping () -> Void, chose: @escaping (String) -> Void) { self.pickFolder = pickFolder; self.chose = chose }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack {
                        TextField(L("Sheet name"), text: $name).accessibilityIdentifier("sheet-new-name")
                        Text(".xlsx").foregroundStyle(HandyColor.textSecondary)
                    }
                    Button { chose(ExpenseSheet.freshName(name, taken: Set(sheets.map(\.file)))) } label: {
                        Label(L("Make this sheet"), systemImage: "plus.rectangle.on.rectangle")
                    }.accessibilityIdentifier("sheet-make")
                } header: { Text(L("New sheet")) }
                if !sheets.isEmpty {
                    Section {
                        ForEach(sheets) { s in
                            Button { chose(s.file) } label: {
                                HStack { Label(s.name + ".xlsx", systemImage: "tablecells"); Spacer(); Text("\(s.rows)").foregroundStyle(HandyColor.textSecondary) }
                            }.accessibilityIdentifier("sheet-use-\(s.name)")
                        }
                    } header: { Text(L("Or add to one you have")) }
                }
                Section {
                    Button { pickFolder() } label: { Label(ExpenseSheet.folder == nil ? L("Pick a folder in Files") : ExpenseSheet.place(folderPath: ExpenseSheet.folder?.path, name: ""), systemImage: "folder") }
                        .accessibilityIdentifier("sheet-folder")
                } header: { Text(L("Where the Excel file is kept")) } footer: {
                    Text(L("Tenzy keeps the sheet and writes a real Excel copy into this folder after every receipt, so you can open it in Excel or Numbers any time."))
                }
            }
            .navigationTitle(L("Where should expenses go?")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() }.accessibilityIdentifier("sheet-close") } }
            .task { sheets = await RunningList.load().filter { RunningList.isExpenseHeader(RunningList.read($0.file).components(separatedBy: .newlines).first ?? "") } }
        }
        .presentationDetents([.medium, .large])
    }
}

import SwiftUI

/// The sheets your tools add to (for example "Expenses 2026-11"). See what is in each one, send it as a spreadsheet
/// file, rename it, undo the last entry, or delete it. Sheets stay on this phone.
struct SheetsView: View {
    @State private var sheets: [RunningList.Sheet] = []
    @State private var loaded = false
    @State private var open: RunningList.Sheet?
    @State private var renaming: RunningList.Sheet?
    @State private var newName = ""
    @State private var deleting: RunningList.Sheet?
    @State private var note: String?
    @State private var period = SheetPeriod.current
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                Text(L("Each sheet opens in Numbers, Excel or Google Sheets. They stay on this phone until you send one."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                periodPicker
                if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.accent) }
                if sheets.isEmpty, loaded {
                    Text(L("No sheets yet. Run \"Receipt into this month's expense sheet\" and it appears here."))
                        .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).cardStyle()
                }
                let now = sheets.filter { RunningList.isCurrent($0.name, period: period) }
                let earlier = sheets.filter { !RunningList.isCurrent($0.name, period: period) }
                if !now.isEmpty {
                    SectionLabel(text: "Being filled now")
                    ForEach(now) { s in card(s, current: true) }
                }
                if !earlier.isEmpty {
                    SectionLabel(text: "Earlier sheets")
                    ForEach(earlier) { s in card(s, current: false) }
                }
            }.padding(HandySpacing.gutter)
        }
        .task { Self.seedForTests(); sheets = await RunningList.load(); loaded = true }
        .background(HandyColor.bg)
        .navigationTitle(L("My sheets")).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        .alert(L("Rename sheet"), isPresented: Binding(get: { renaming != nil }, set: { if !$0 { renaming = nil } })) {
            TextField(L("Name"), text: $newName)
            Button(L("Rename")) {
                if let r = renaming {
                    note = RunningList.rename(r.file, to: newName) == nil ? "That name is empty or already used. The sheet kept its name." : "Renamed."
                    reload()
                }
                renaming = nil
            }
            Button(L("Cancel"), role: .cancel) { renaming = nil }
        } message: { Text(L("Tools that add to this sheet by its old name will start a new one.")) }
        .confirmationDialog(L("Delete this sheet?"), isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }), titleVisibility: .visible) {
            Button(L("Delete \(deleting?.name ?? "sheet")"), role: .destructive) {
                if let d = deleting { AppBin.keep(.sheet, title: d.name, item: SheetCopy(file: d.file, text: RunningList.read(d.file))); RunningList.delete(d.file); note = "Deleted \(d.name)."; if open?.file == d.file { open = nil }; reload() }
                deleting = nil
            }
            Button(L("Keep it"), role: .cancel) { deleting = nil }
        } message: { Text(L("It goes to Recently deleted for 30 days.")) }
    }

    /// UI tests (-seedsheet): the sheet from Manan's phone, 22 Dec.
    static func seedForTests() {
        guard Launch.uitest, Launch.args.contains("-seedsheet") else { return }
        let f = RunningList.target(pattern: RunningList.defaultName)
        if ExpenseCheck.repeats(in: RunningList.read(f)).isEmpty { RunningList.write(f, "Date,Merchant,Total,Tax,Currency,Payment,Category,Receipt #,From\n2026-12-20,Hotel,100.45,58.50,$,,Lodging,,Photo\n,Shop Name,100.45,58.50,$,,Other,,Photo\n,Hotel,100.45,58.50,$,,Lodging,,Screenshot") }
    }

    private func reload() { Task { sheets = await RunningList.load() } }

    /// Weekly, every two weeks, monthly (the default), quarterly or yearly: when a fresh sheet starts.
    private var periodPicker: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Start a new sheet")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
            Picker(L("Start a new sheet"), selection: $period) {
                ForEach(SheetPeriod.allCases) { p in Text(L(p.title)).tag(p) }
            }
            .pickerStyle(.menu).tint(HandyColor.accent).accessibilityIdentifier("sheets-period")
            .onChange(of: period) { _, p in SheetPeriod.current = p }
            Text("\(L("Next entries go into")) \u{201C}\((RunningList.target(pattern: RunningList.defaultName) as NSString).deletingPathExtension)\u{201D}.")
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(padding: HandySpacing.s12)
    }

    private func card(_ s: RunningList.Sheet, current: Bool) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Button { open = open?.file == s.file ? nil : s } label: {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text(s.name).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                            if current {
                                Text(L("Now")).font(.nunito(size: 10, weight: .bold)).foregroundStyle(HandyColor.onAccent)
                                    .padding(.horizontal, 6).padding(.vertical, 2).background(HandyColor.accent, in: Capsule())
                                    .accessibilityIdentifier("sheet-now")
                            }
                        }
                        Text(SheetsView.summary(rows: s.rows, changed: s.changed)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                    Spacer()
                    Image(systemName: open?.file == s.file ? "chevron.up" : "chevron.down").foregroundStyle(HandyColor.textSecondary)
                }.frame(minHeight: 44).contentShape(Rectangle())
            }.buttonStyle(.plain).accessibilityIdentifier("sheet-\(s.name)")
            if open?.file == s.file { rows(s) }
            if s.repeats > 0 {
                HStack(spacing: HandySpacing.s8) {
                    Image(systemName: "doc.on.doc").foregroundStyle(HandyColor.amber).accessibilityHidden(true)
                    Text(s.repeats == 1 ? L("1 row looks like a receipt that's already in this sheet.") : String(format: L("%d rows look like receipts that are already in this sheet."), s.repeats))
                        .font(HandyFont.caption).fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 0)
                    Button(L("Remove")) { Task { let n = await offMain { RunningList.removeRepeats(s.file) }; note = n > 0 ? L("Removed. The fullest row of each receipt stayed.") : nil; reload() } }
                        .compactButton().accessibilityIdentifier("sheet-repeats-\(s.name)")
                }
            } else if s.canPutBack {
                Button { Task { if await offMain({ RunningList.putBack(s.file) }) { note = L("The rows are back.") }; reload() } } label: { Label(L("Put the removed rows back"), systemImage: "arrow.uturn.backward") }
                    .textButton().font(HandyFont.caption).accessibilityIdentifier("sheet-putback-\(s.name)")
            }
            // A real spreadsheet, as the page promises; the plain CSV beside it for programs that ask for one.
            HStack(spacing: HandySpacing.s8) {
                ShareButton(item: SheetFile(file: s.file)) { Label(L("Send"), systemImage: "square.and.arrow.up") }.compactButton().accessibilityIdentifier("sheet-send-\(s.name)")
                ShareButton(item: RunningList.url(s.file)) { Text("CSV") }.shareTarget().font(HandyFont.caption).accessibilityLabel(L("Send as CSV")).accessibilityIdentifier("sheet-csv-\(s.name)")
                Spacer(minLength: 0)
            }
            HandyFlow(spacing: HandySpacing.s12) {
                Button { newName = s.name; renaming = s } label: { Label(L("Rename"), systemImage: "pencil").frame(minHeight: 44).contentShape(Rectangle()) }.font(HandyFont.caption)
                if s.rows > 0 {
                    Button { if RunningList.removeLastRow(s.file) { note = "Removed the last entry from \(s.name)."; reload() } } label: { Label(L("Undo last"), systemImage: "arrow.uturn.backward").frame(minHeight: 44).contentShape(Rectangle()) }.font(HandyFont.caption)
                }
                Button(role: .destructive) { deleting = s } label: { Label(L("Delete"), systemImage: "trash").frame(minHeight: 44).contentShape(Rectangle()) }.font(HandyFont.caption)
            }
        }
        .cardStyle(padding: HandySpacing.s12)
        .overlay(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous).stroke(current ? HandyColor.accent : .clear, lineWidth: 1.5))
    }

    /// The entries, newest last, as plain lines. Long sheets show their last 30.
    private func rows(_ s: RunningList.Sheet) -> some View {
        // 11 Dec, Manan's iPhone: an older sheet still held stray app-screen text from before rows were checked. It's shown
        // the way the next write will keep it — only real rows of its columns — with the money added up.
        let raw = RunningList.read(s.file)
        let clean = RunningList.merged(existing: raw, incoming: "")
        let lines = (clean.isEmpty ? raw : clean).components(separatedBy: .newlines).filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
        let shown = lines.count > 31 ? [lines[0]] + lines.suffix(30) : lines
        let total = Self.total(lines)
        return VStack(alignment: .leading, spacing: 4) {
            if let total { Text("\(L("Total")): \(total)").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary) }
            if lines.count > 31 { Text(L("Showing the last 30 of \(lines.count - 1) entries.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            // Each entry as its own block, the column's name beside each value: a wide sheet no longer slides off the side.
            let heads = RunningList.fields(shown.first ?? "")
            ForEach(Array(shown.dropFirst().enumerated()), id: \.offset) { _, line in
                let cells = RunningList.fields(line)
                VStack(alignment: .leading, spacing: 1) {
                    ForEach(Array(cells.enumerated()).filter { !$0.element.trimmingCharacters(in: .whitespaces).isEmpty }, id: \.offset) { k, v in
                        (Text(k < heads.count && !heads[k].isEmpty ? "\(heads[k]): " : "").foregroundStyle(HandyColor.textSecondary) + Text(v).foregroundStyle(HandyColor.textPrimary))
                            .font(HandyFont.caption).fixedSize(horizontal: false, vertical: true)
                    }
                }.frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, 4)
                Divider()
            }
        }.padding(HandySpacing.s8).frame(maxWidth: .infinity, alignment: .leading).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: 8))
    }

    /// The sum of a sheet's Total column ("1,204.37"), nil when it has none. Pure.
    static func total(_ lines: [String]) -> String? {
        guard let header = lines.first else { return nil }
        let cols = RunningList.fields(header).map { $0.lowercased().trimmingCharacters(in: .whitespaces) }
        guard let i = cols.firstIndex(of: "total") else { return nil }
        var sum = 0.0, n = 0
        for line in lines.dropFirst() {
            let f = RunningList.fields(line)
            guard i < f.count, let v = Double(f[i].filter { $0.isNumber || $0 == "." || $0 == "-" }) else { continue }
            sum += v; n += 1
        }
        guard n > 0 else { return nil }
        return sum.formatted(.number.precision(.fractionLength(2)))
    }

    /// "12 entries · changed today". Pure, so it is tested.
    static func summary(rows: Int, changed: Date, now: Date = Date(), calendar: Calendar = .current) -> String {
        let count = rows == 0 ? "No entries yet" : rows == 1 ? "1 entry" : "\(rows) entries"
        let days = calendar.dateComponents([.day], from: calendar.startOfDay(for: changed), to: calendar.startOfDay(for: now)).day ?? 0
        let when = days <= 0 ? "changed today" : days == 1 ? "changed yesterday" : "changed \(days) days ago"
        return count + " · " + when
    }
}

/// A sheet as an Excel file, read and built when it's sent.
struct SheetFile: ShareableFile {
    let file: String
    func shareFile() -> URL? {
        let rows = RunningList.table(file); guard !rows.isEmpty else { return nil }
        let name = (file as NSString).deletingPathExtension
        return XLSXFile(rows: rows, sheetName: String(name.prefix(30)), fileName: name).shareFile()
    }
}

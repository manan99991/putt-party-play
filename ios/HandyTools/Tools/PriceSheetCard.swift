import SwiftUI
import UniformTypeIdentifiers

/// All prices at once, and the list as a spreadsheet, out and in.
struct PriceSheetCard: View {
    @ObservedObject private var list = PriceListStore.shared
    @AppStorage(InvoiceStore.currencyKey) private var currency = Invoice.localCurrency
    @State private var percent = ""
    @State private var round = PriceList.Round.cents
    @State private var group: String?
    @State private var before: [PriceList.Item]?
    @State private var showFiles = false
    @State private var note: String?

    private var by: Double? { Amount.parse(percent.replacingOccurrences(of: "-", with: "").replacingOccurrences(of: "%", with: "")).map { percent.contains("-") ? -$0 : $0 }.flatMap { $0 != 0 && $0 > -100 && $0 <= 1000 ? $0 : nil } }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if !list.items.isEmpty {
                Text(L("Change all prices")).font(HandyFont.cardTitle)
                HStack(spacing: HandySpacing.s8) {
                    TextField(L("+5 or -10"), text: $percent).keyboardType(.numbersAndPunctuation).bizField().frame(width: 120).accessibilityIdentifier("price-percent")
                    Text("%").font(HandyFont.bodyStrong)
                }
                let groups = PriceList.grouped(list.items).map(\.name)
                if groups.count > 1 { HandyFlow(spacing: 6) { HChip(text: "Everything", selected: group == nil) { group = nil }; ForEach(groups, id: \.self) { g in HChip(text: g.isEmpty ? "No group" : g, selected: group == g) { group = g } } } }
                HandyFlow(spacing: 6) { ForEach(PriceList.Round.allCases) { r in HChip(text: r.title, selected: round == r) { round = r } } }
                if let by {
                    let new = PriceList.changed(list.items, by: by, round: round, group: group), moved = zip(list.items, new).filter { $0.price != $1.price }
                    ForEach(moved.prefix(4), id: \.0.id) { a, b in
                        HStack { Text(a.name).lineLimit(1); Spacer(); Text(Invoice.money(a.price, currency: currency)).strikethrough().foregroundStyle(HandyColor.textSecondary); Text(Invoice.money(b.price, currency: currency)).fontWeight(.semibold) }.font(HandyFont.caption).monospacedDigit()
                    }
                    Button { before = list.items; list.replace(new); percent = ""; HandyHaptics.success() } label: { Label(LF("Change %d prices", moved.count), systemImage: "percent").frame(maxWidth: .infinity) }.primaryButton().disabled(moved.isEmpty).accessibilityIdentifier("price-change-all")
                }
                if let b = before { Button { list.replace(b); before = nil } label: { Label(L("Put the old prices back"), systemImage: "arrow.uturn.backward") }.textButton().accessibilityIdentifier("price-undo") }
            }
            Text(L("Spreadsheet")).font(HandyFont.cardTitle)
            HStack(spacing: HandySpacing.s8) {
                Button { showFiles = true } label: { Label(L("Bring one in"), systemImage: "square.and.arrow.down").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("price-import")
                if !list.items.isEmpty, let u = file { ShareButton(item: u) { Label(L("Send as CSV"), systemImage: "tablecells").frame(maxWidth: .infinity) }.secondaryButton() }
            }
            Text(note ?? L("A CSV file from Excel, Numbers or Google Sheets, with names and prices.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        .cardStyle()
        .toolFiles(isPresented: $showFiles, accepts: [.commaSeparatedText, .tabSeparatedText, .plainText]) { take($0) }
    }

    private var file: URL? {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("Price list.csv")
        // The mark at the start makes Excel read accents right.
        return (try? ("\u{FEFF}" + PriceList.csv(list.items)).write(to: u, atomically: true, encoding: .utf8)) == nil ? nil : u
    }
    private func take(_ u: URL) {
        let ok = u.startAccessingSecurityScopedResource(); defer { if ok { u.stopAccessingSecurityScopedResource() } }
        guard let d = try? Data(contentsOf: u), let t = String(data: d, encoding: .utf8) ?? String(data: d, encoding: .utf16) ?? String(data: d, encoding: .windowsCP1252) else { note = L("That file couldn't be opened. Save it as CSV and try again."); return }
        let r = PriceList.read(csv: t)
        guard !r.items.isEmpty else { note = L("No names with prices in that file. It needs a column with names and one with prices."); return }
        before = list.items; list.join(r.items)
        note = LF("%d items brought in.", r.items.count) + (r.left > 0 ? " " + LF("%d rows had no name or no price and were left out.", r.left) : ""); HandyHaptics.success()
    }
}

import SwiftUI
import PhotosUI
import UIKit

/// Price Check — three things a shopper needs in the aisle: which size is actually the better deal
/// (true unit price across mixed units), whether the cart still fits the budget, and what the scary
/// words on a label really mean. All instant and on-device.
struct PriceCheckView: View {
    enum Mode: String, CaseIterable { case compare = "Best deal", cart = "Cart vs budget", sale = "Sale price", split = "Split the bill", label = "Decode label" }
    @State private var mode: Mode = .compare

    var body: some View {
        ToolPage(title: "Price Check", subtitle: "Spot the real bargain, keep the cart under budget, and decode any label — right in the aisle.") {
            HowTo("pricecheck", [
                "Best deal: snap a photo of the shelf/screen or type in a couple of prices and sizes — it shows the true cost per unit.",
                "Cart vs budget: tap items in as you shop and watch what's left.",
                "Sale price: \"30% off, then an extra 20%\" — see what you really pay and the real discount.",
                "Split the bill: total, tip and tax, how many people — what each one pays, rounded the way you like.",
                "Decode label: snap an ingredients or nutrition label for a plain-language read.",
            ])
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(Mode.allCases, id: \.rawValue) { m in HChip(text: m.rawValue, selected: mode == m) { mode = m } }
            }
            switch mode {
            case .compare: ComparePanel()
            case .cart: CartPanel()
            case .sale: SalePanel()
            case .split: SplitPanel()
            case .label: LabelPanel()
            }
        }
    }
}

// MARK: Best deal

private struct CompareRow: Identifiable, Equatable { var id = UUID(); var name = ""; var price = ""; var size = "" }

private struct ComparePanel: View {
    @State private var rows: [CompareRow] = [CompareRow(), CompareRow()]
    @State private var photoItem: PhotosPickerItem?
    @State private var busy = false
    @State private var scanNote: String?
    @State private var troyManual: Bool? = nil

    private var troyAuto: Bool { PriceBrain.looksPrecious(rows.map(\.name)) }
    private var troy: Bool { troyManual ?? troyAuto }
    private var usesOz: Bool { rows.contains { $0.size.lowercased().contains("oz") } }

    private var ranked: [PriceBrain.Ranked] {
        PriceBrain.rank(rows.map { PriceBrain.Entry(id: $0.id, name: $0.name, price: PriceBrain.price($0.price) ?? 0, sizeText: $0.size) }, troyOunce: troy)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(spacing: HandySpacing.s8) {
                CameraButton(took: { t in if case .photo(let img) = t { busy = true; scanNote = nil; Task { await scan(img) } } }) {
                    Label(L("Take a photo"), systemImage: "camera").frame(maxWidth: .infinity)
                }.primaryButton().accessibilityIdentifier("tool-camera")
                LinePhotosPicker(selection: $photoItem, matching: .images) {
                    Label(L("From Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
                }.secondaryButton()
            }
            if busy { HStack(spacing: HandySpacing.s8) { BusySpinner(); Text(L("Reading prices…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }
            if let scanNote { Text(L(scanNote)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }

            ForEach($rows) { $row in
                VStack(spacing: HandySpacing.s8) {
                    TextField(L("Name (optional) — e.g. Store brand"), text: $row.name).priceField()
                    HStack(spacing: HandySpacing.s8) {
                        TextField(L("Price"), text: $row.price).keyboardType(.decimalPad).priceField()
                        TextField(L("Size — 500g, 1.5L, 12 ct"), text: $row.size).autocorrectionDisabled().priceField()
                    }
                    if let r = ranked.first(where: { $0.entry.id == row.id }) {
                        HStack {
                            Text(PriceBrain.perUnitString(r)).font(HandyFont.caption)
                                .foregroundStyle(r.perBase == nil ? HandyColor.textSecondary : HandyColor.textPrimary)
                            Spacer()
                            if r.bestValue {
                                Label(r.savingsPct.map { $0 < 1 ? L("About the same — under 1% apart") : String(format: L("Best — saves %d%%"), Int($0.rounded())) } ?? L("Best value"),
                                      systemImage: (r.savingsPct ?? 1) < 1 ? "equal.circle.fill" : "checkmark.seal.fill")
                                    .font(HandyFont.micro).foregroundStyle(HandyColor.accent)
                            }
                        }
                    }
                }.cardStyle(padding: HandySpacing.s12)
            }
            // 10 Dec, Manan's iPhone: shown above the items it pushed every field down mid-typing ("16 oz"), so the next
            // tap landed in the wrong box. Below the items it appears without moving anything.
            if usesOz {
                Toggle(isOn: Binding(get: { troy }, set: { troyManual = $0 })) {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(L("Precious metal (troy ounce)")).font(HandyFont.body)
                        Text(L(troy ? "“oz” = 31.1 g — gold, silver, platinum" : "“oz” = 28.35 g — food & household")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                }.tint(HandyColor.accent)
            }

            HStack {
                Button { rows.append(CompareRow()) } label: { Label(L("Add item"), systemImage: "plus") }.textButton()
                Spacer()
                if rows.count > 2 { Button(role: .destructive) { rows.removeLast() } label: { Label(L("Remove"), systemImage: "minus") }.textButton() }
            }
            Text(L("Tip: works across units — compare a 16 oz jar against a 500 g one and it still tells you which is cheaper per 100 g."))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        }
        .onChange(of: photoItem) { _, item in
            guard let item else { return }
            busy = true; scanNote = nil
            Task {
                let img = (await item.loadData()).flatMap(UIImage.init)
                photoItem = nil
                guard let img else { await MainActor.run { busy = false }; return }
                await scan(img)
            }
        }
        .handoffEach("pricecheck") { img in busy = true; scanNote = nil; Task { await scan(img) } }
    }

    /// A shelf tag or screenshot, taken or picked: read the prices and sizes into the rows.
    private func scan(_ img: UIImage) async {
        let text = await AIEngine.recognizeText(img)
        let found = PriceBrain.extract(from: text)
        await MainActor.run {
            busy = false
            if found.isEmpty {
                scanNote = "Couldn't read a price and size from that. Try a clearer shot, or type them in below."
            } else {
                rows = found.map { CompareRow(name: $0.name, price: $0.price, size: $0.size) }
                troyManual = nil   // let auto-detect re-run on the new names
                scanNote = "Found \(found.count) item\(found.count == 1 ? "" : "s"). Check the numbers below."
            }
        }
    }
}

// MARK: Cart vs budget

private struct CartPanel: View {
    @AppStorage("pricecheck.budget") private var budget = ""
    @AppStorage("pricecheck.carttax") private var tax = ""
    /// The cart stays until it's cleared: a call, a glance at a message or closing the app no longer empties it in the aisle.
    @AppStorage("pricecheck.cart") private var kept = Data()
    @State private var lines: [PriceMath.CartLine] = [.init()]
    @State private var cleared: [PriceMath.CartLine] = []
    @State private var loaded = false

    private var sums: (goods: Double, tax: Double, total: Double) { PriceMath.cart(lines, taxPercent: PriceBrain.price(tax) ?? 0) }
    private var budgetValue: Double? { PriceBrain.price(budget) }
    private var filled: Bool { lines.contains { !$0.name.isEmpty || !$0.price.isEmpty } }

    var body: some View {
        let s = sums, remaining = budgetValue.map { $0 - s.total }
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(spacing: HandySpacing.s8) {
                TextField(L("Budget (optional)"), text: $budget).keyboardType(.decimalPad).priceField()
                TextField(L("Sales tax % (optional)"), text: $tax).keyboardType(.decimalPad).priceField()
            }
            VStack(spacing: HandySpacing.s8) {
                HStack {
                    Text(L("Running total")).font(HandyFont.bodyStrong)
                    Spacer()
                    Text(PriceBrain.money(s.total)).font(HandyFont.bodyStrong).monospacedDigit().accessibilityIdentifier("cart-total")
                }
                if s.tax > 0 { Text("\(L("Includes tax")) \(PriceBrain.money(s.tax))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading) }
                if let remaining {
                    HStack {
                        Text(L(remaining < 0 ? "Over budget by" : "Left to spend")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        Spacer()
                        Text(PriceBrain.money(abs(remaining))).font(HandyFont.body).foregroundStyle(remaining < 0 ? HandyColor.danger : HandyColor.accent)
                    }
                    ProgressView(value: min(max(s.total / max(0.01, budgetValue ?? 1), 0), 1))
                        .tint(remaining < 0 ? HandyColor.danger : HandyColor.accent)
                }
            }.cardStyle(padding: HandySpacing.s12)

            ForEach($lines) { $line in
                HStack(spacing: HandySpacing.s8) {
                    TextField(L("Item"), text: $line.name).priceField()
                    TextField(L("Price"), text: $line.price).keyboardType(.decimalPad).priceField().frame(width: 80)
                    Menu {
                        ForEach(1...12, id: \.self) { n in Button("× \(n)") { line.count = n } }
                    } label: { Text("× \(line.count)").font(HandyFont.caption).monospacedDigit().frame(minWidth: 34, minHeight: 44) }
                        .accessibilityLabel(L("How many")).accessibilityValue("\(line.count)")
                    Button { let id = line.id; lines.removeAll { $0.id == id }; if lines.isEmpty { lines = [.init()] } } label: { Image(systemName: "xmark.circle.fill").frame(minHeight: 44) }
                        .buttonStyle(.plain).foregroundStyle(HandyColor.textSecondary).accessibilityLabel(L("Remove"))
                }
            }
            HandyFlow(spacing: HandySpacing.s8) {
                Button { lines.append(.init()) } label: { Label(L("Add item"), systemImage: "plus") }.compactButton().accessibilityIdentifier("cart-add")
                if filled {
                    Button { Copier.copy(PriceMath.cartText(lines, taxPercent: PriceBrain.price(tax) ?? 0), note: "Copied") } label: { Label(L("Copy"), systemImage: "doc.on.doc") }.compactButton()
                    Button { cleared = lines; lines = [.init()] } label: { Label(L("Start over"), systemImage: "trash") }.compactButton().accessibilityIdentifier("cart-clear")
                } else if !cleared.isEmpty {
                    Button { lines = cleared; cleared = [] } label: { Label(L("Put it back"), systemImage: "arrow.uturn.backward") }.compactButton()
                }
            }
        }
        .onAppear { if !loaded { loaded = true; if let was = try? JSONDecoder().decode([PriceMath.CartLine].self, from: kept), !was.isEmpty { lines = was } } }
        .onChange(of: lines) { _, now in kept = (try? JSONEncoder().encode(now)) ?? Data() }
    }
}

// MARK: Sale price

/// "30% off, then an extra 20% off" isn't 50% off — this shows what you really pay.
private struct SalePanel: View {
    @State private var price = ""
    @State private var first = "30"
    @State private var extra = ""
    @State private var tax = ""
    private var r: PriceMath.Sale { PriceMath.sale(price: PriceBrain.price(price) ?? 0, discounts: [PriceBrain.price(first) ?? 0, PriceBrain.price(extra) ?? 0], taxPercent: PriceBrain.price(tax) ?? 0) }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            TextField(L("Original price"), text: $price).keyboardType(.decimalPad).priceField()
            HStack(spacing: HandySpacing.s8) {
                TextField(L("% off"), text: $first).keyboardType(.decimalPad).priceField()
                TextField(L("then extra % off"), text: $extra).keyboardType(.decimalPad).priceField()
            }
            HandyFlow(spacing: 6) {
                ForEach(["10", "20", "25", "30", "40", "50", "70"], id: \.self) { p in HChip(text: "\(p)%", selected: first == p) { first = p } }
            }
            TextField(L("Sales tax % (optional)"), text: $tax).keyboardType(.decimalPad).priceField()
            if (PriceBrain.price(price) ?? 0) > 0 {
                VStack(alignment: .leading, spacing: 6) {
                    HStack { Text(L("You pay")).font(HandyFont.bodyStrong); Spacer(); Text(PriceBrain.money(r.final)).font(.system(size: 26, weight: .bold, design: .rounded)) }
                    HStack { Text(L("You save")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary); Spacer(); Text(PriceBrain.money(r.saved)).font(HandyFont.body).foregroundStyle(HandyColor.success) }
                    HStack { Text(L("Real discount")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary); Spacer(); Text(L("\(PriceMath.percent(r.realPercent))% off")).font(HandyFont.bodyStrong) }
                    if (PriceBrain.price(extra) ?? 0) > 0 {
                        Text("\(L("Not")) \(PriceMath.percent((PriceBrain.price(first) ?? 0) + (PriceBrain.price(extra) ?? 0)))% — \(L("the extra discount comes off the already-lower price."))")
                            .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }
                    if r.tax > 0 { Text("\(L("Includes tax")) \(PriceBrain.money(r.tax))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
                }.cardStyle(padding: HandySpacing.s12)
            }
        }
    }
}

// MARK: Split the bill

private struct SplitPanel: View {
    @State private var total = ""
    @State private var tip = 18.0
    @State private var tax = ""
    @State private var people = 2
    @State private var roundUp = true
    @State private var tipOnPreTax = true
    private var r: PriceMath.Split {
        PriceMath.split(subtotal: PriceBrain.price(total) ?? 0, taxAmount: PriceBrain.price(tax) ?? 0, tipPercent: tip, people: people, roundUp: roundUp, tipOnPreTax: tipOnPreTax)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            TextField(L("Bill before tip"), text: $total).keyboardType(.decimalPad).priceField()
            TextField(L("Tax on the bill (optional)"), text: $tax).keyboardType(.decimalPad).priceField()
            Text("\(L("Tip")) \(Int(tip))%").font(HandyFont.bodyStrong)
            HandyFlow(spacing: 6) {
                ForEach([0.0, 10, 15, 18, 20, 22, 25], id: \.self) { p in HChip(text: "\(Int(p))%", selected: tip == p) { tip = p } }
            }
            Stepper("\(people) \(L(people == 1 ? "person" : "people"))", value: $people, in: 1...30)
            Toggle(L("Round each share up to the next whole amount"), isOn: $roundUp).font(HandyFont.caption).tint(HandyColor.accent)
            Toggle(L("Tip on the amount before tax"), isOn: $tipOnPreTax).font(HandyFont.caption).tint(HandyColor.accent)
            if (PriceBrain.price(total) ?? 0) > 0 {
                VStack(alignment: .leading, spacing: 6) {
                    HStack { Text(L("Each person pays")).font(HandyFont.bodyStrong); Spacer(); Text(PriceBrain.money(r.each)).font(.system(size: 26, weight: .bold, design: .rounded)) }
                    HStack { Text(L("Tip")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary); Spacer(); Text(PriceBrain.money(r.tip)) }
                    HStack { Text(L("Total with tip")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary); Spacer(); Text(PriceBrain.money(r.total)) }
                    if r.extra > 0.004 {
                        Text("\(L("Rounding up adds")) \(PriceBrain.money(r.extra)) \(L("— a little extra for the server."))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                    Button { Copier.copy(PriceMath.splitText(r, people: people, tip: tip), note: "Split copied — paste it in the group chat") } label: {
                        Label(L("Copy for the group chat"), systemImage: "doc.on.doc")
                    }.compactButton()
                }.cardStyle(padding: HandySpacing.s12)
            }
        }
    }
}

// MARK: Decode label

private struct LabelPanel: View {
    @State private var photoItem: PhotosPickerItem?
    @State private var result: LabelDecode.Result?
    @State private var busy = false

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(spacing: HandySpacing.s8) {
                CameraButton(took: { t in if case .photo(let img) = t { busy = true; result = nil; Task { await decode(img) } } }) {
                    Label(L("Take a photo"), systemImage: "camera").frame(maxWidth: .infinity)
                }.primaryButton().accessibilityIdentifier("label-camera")
                LinePhotosPicker(selection: $photoItem, matching: .images) {
                    Label(L("From Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
                }.secondaryButton()
            }
            if busy { HStack(spacing: HandySpacing.s8) { BusySpinner(); Text(L("Reading the label…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }

            if let result {
                if let note = result.servingNote {
                    Label(note, systemImage: "exclamationmark.triangle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.textPrimary)
                        .frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
                }
                if result.flags.isEmpty {
                    Text(L(result.rawText.isEmpty ? "Couldn't read that — try a straight, well-lit shot of the ingredients list." : "No allergen or additive Tenzy knows was read. That is not a promise there is none: check the label."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                } else {
                    Text(L("On this label")).font(HandyFont.bodyStrong)
                    ForEach(result.flags) { f in
                        HStack(alignment: .top, spacing: HandySpacing.s8) {
                            Image(systemName: f.kind == .contains ? "exclamationmark.circle.fill" : f.kind == .mayContain ? "questionmark.circle.fill" : "info.circle")
                                .foregroundStyle(f.kind == .contains ? HandyColor.danger : f.kind == .mayContain ? HandyColor.amber : HandyColor.textSecondary).accessibilityHidden(true)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(f.kind == .contains ? "\(L("Contains")): \(f.term)" : f.kind == .mayContain ? "\(L("May contain")): \(f.term)" : f.term.capitalized).font(HandyFont.body)
                                Text(L(f.note)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                            }
                        }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s8)
                    }
                    Text(L("A photo can miss a word. Always read the label itself for allergens."))
                        .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                }
                if !result.rawText.isEmpty {
                    DisclosureGroup("Text we read") { Text(result.rawText).font(HandyFont.caption).textSelection(.enabled).foregroundStyle(HandyColor.textSecondary) }.font(HandyFont.caption)
                }
            } else if !busy {
                Text(L("Confused by an ingredients list? Snap it and get a plain-language read of the additives, allergens and the serving-size math."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
        }
        .onChange(of: photoItem) { _, item in
            guard let item else { return }
            busy = true; result = nil
            Task {
                let img = (await item.loadData()).flatMap(UIImage.init)
                photoItem = nil
                guard let img else { await MainActor.run { busy = false }; return }
                await decode(img)
            }
        }
    }

    /// A food label, taken or picked: read it and decode what it says.
    private func decode(_ img: UIImage) async {
        let text = await AIEngine.recognizeText(img)
        await MainActor.run { result = LabelDecode.decode(text); busy = false }
    }
}

private extension View {
    func priceField() -> some View {
        padding(HandySpacing.s8)
            .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
    }
}

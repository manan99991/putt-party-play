import SwiftUI
import PhotosUI

/// Split the Bill: photograph the receipt, tap who had what, and send each person their share.
struct BillSplitView: View {
    @State private var showCamera = false
    @State private var pickerItem: PhotosPickerItem?
    @State private var busy = false
    @State private var place = ""
    @State private var items: [(name: String, amount: Double)] = []
    @State private var who: [Set<Int>] = []
    @State private var people: [String] = []
    @State private var current = 0
    @State private var tax: Double = 0
    @State private var printedTip: Double = 0
    @State private var other: Double = 0          // a discount (below zero) or a service charge on the receipt
    @State private var tipPercent: Double = 0
    @State private var total: Double?             // as printed, when there's a receipt
    @State private var newName = ""
    @State private var note: String?
    @FocusState private var typing: Bool
    // One line being put right or added: what was read wrong could not be changed until 23 Dec, and there was no way in without a photo.
    @State private var fixing: Int?
    @State private var fixName = ""
    @State private var fixPrice = ""
    @State private var taxText = ""

    private var subtotal: Double { items.reduce(0) { $0 + $1.amount } }
    private var tip: Double { printedTip > 0 ? printedTip : (subtotal * tipPercent / 100 * 100).rounded() / 100 }
    private var shares: [Double] { BillSplit.shares(items: items.map(\.amount), who: who, people: people.count, tax: tax + other, tip: tip) }

    var body: some View {
        ToolPage(title: "Split the Bill", subtitle: "Snap the receipt, tap who had what, send each person their share", working: busy) {
            HowTo("billsplit", [
                "Photograph the receipt.",
                "Add the people, pick one, and tap what they had.",
                "Send each person what they owe, tax and tip included.",
            ])
            HStack(spacing: HandySpacing.s8) {
                Button { showCamera = true } label: { Label(L("Photograph receipt"), systemImage: "camera.fill").frame(maxWidth: .infinity) }
                    .primaryButton().accessibilityIdentifier("billsplit-camera")
                PhotosPicker(selection: $pickerItem, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity) }.secondaryButton()
            }
            if items.isEmpty, !busy {
                Button { start(); add() } label: { Label(L("Type it in"), systemImage: "keyboard").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("billsplit-type")
            }
            if busy { HStack(spacing: HandySpacing.s8) { BusySpinner(); Text(L("Reading the receipt…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }
            if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            if !items.isEmpty || fixing != nil {
                peopleCard
                itemsCard
                totalsCard
            }
        }
        .asksBeforeLeaving(!items.isEmpty, change: who)
        .sheet(isPresented: $showCamera) { CameraShot { img in showCamera = false; if let img { run(img) } }.ignoresSafeArea() }
        .onChange(of: pickerItem) { _, item in
            guard let item else { return }
            busy = true
            Task {
                let img = (await item.loadData()).flatMap(UIImage.init)
                pickerItem = nil
                if let img { run(img) } else { busy = false }
            }
        }
        .handoffEach("billsplit") { run($0) }
    }

    private let palette: [UInt32] = [0x7B5CFF, 0xEC4899, 0x0EA5E9, 0xF59E0B, 0x22C55E, 0xEF4444, 0x14B8A6, 0x8B5CF6]
    private func color(_ i: Int) -> Color { Color(hex: palette[i % palette.count]) }

    private var peopleCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(L("Who's paying? Pick a person, then tap what they had.")).font(HandyFont.bodyStrong)
            HandyFlow {
                ForEach(Array(people.enumerated()), id: \.offset) { i, p in
                    Button { current = i } label: {
                        Text(p).font(HandyFont.caption.weight(.semibold)).padding(.horizontal, 12).padding(.vertical, 8)
                            .background(Capsule().fill(current == i ? color(i) : color(i).opacity(0.15)))
                            .foregroundStyle(current == i ? .white : HandyColor.textPrimary)
                    }.buttonStyle(.plain)
                    .contextMenu { if people.count > 1 { Button(role: .destructive) { drop(i) } label: { Label(L("Remove"), systemImage: "person.badge.minus") } } }
                    .accessibilityAction(named: L("Remove")) { drop(i) }
                }
                if people.count > 2 {
                    Button { drop(current) } label: { Label(people.indices.contains(current) ? String(format: L("Remove %@"), people[current]) : L("Remove"), systemImage: "person.badge.minus") }.textButton().font(HandyFont.micro)
                }
            }
            HStack {
                TextField(L("Add a name"), text: $newName).focused($typing).submitLabel(.done).onSubmit(addPerson)
                    .padding(8).background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
                Button(L("Add"), action: addPerson).compactButton().disabled(newName.trimmingCharacters(in: .whitespaces).isEmpty)
            }
        }.cardStyle()
    }

    private var itemsCard: some View {
        VStack(alignment: .leading, spacing: 6) {
            ForEach(items.indices, id: \.self) { i in
                if fixing == i { fixRow }
                HStack(spacing: 0) {
                Button { toggle(i) } label: {
                    HStack(spacing: 8) {
                        Text(items[i].name).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                        Spacer(minLength: 4)
                        HStack(spacing: -4) {
                            ForEach(who[i].sorted(), id: \.self) { p in
                                Text(String(people[p].prefix(1))).font(.nunito(size: 11, weight: .bold)).foregroundStyle(.white)
                                    .frame(width: 20, height: 20).background(Circle().fill(color(p)))
                            }
                        }
                        Text(SubFinder.money(items[i].amount)).font(HandyFont.body.monospacedDigit()).foregroundStyle(HandyColor.textPrimary)
                    }.padding(.vertical, 6).frame(minHeight: 40).contentShape(Rectangle())
                }.buttonStyle(.plain)
                Button { fixing = i; fixName = items[i].name; fixPrice = Amount.typed(items[i].amount) } label: { Image(systemName: "pencil").frame(width: 44, height: 44) }
                    .buttonStyle(.plain).foregroundStyle(HandyColor.accent).accessibilityLabel("\(L("Change")) \(items[i].name)").accessibilityIdentifier("billsplit-fix-\(i)")
                }
                Divider()
            }
            if fixing == items.count { fixRow }
            else { Button { add() } label: { Label(L("Add an item"), systemImage: "plus") }.compactButton().accessibilityIdentifier("billsplit-add") }
            Text(L("Nobody tapped on an item? It's shared by everyone.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        }.cardStyle()
    }

    private var fixRow: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                TextField(L("Item"), text: $fixName).textFieldStyle(.handy).accessibilityIdentifier("billsplit-name")
                TextField(L("Price"), text: $fixPrice).keyboardType(.decimalPad).textFieldStyle(.handy).frame(width: 90).accessibilityIdentifier("billsplit-price")
            }
            HStack(spacing: 8) {
                Button(L("Done")) { keepFix() }.compactButton().disabled((Amount.parse(fixPrice) ?? 0) <= 0).accessibilityIdentifier("billsplit-keep")
                if let i = fixing, i < items.count {
                    Button(L("Remove"), role: .destructive) { fixing = nil; items.remove(at: i); who.remove(at: i); settle() }.textButton()
                }
                Button(L("Cancel")) { fixing = nil }.textButton()
            }
        }.padding(.vertical, 6)
    }

    private var totalsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(L("Tax")).font(HandyFont.caption); Spacer()
                TextField("0", text: $taxText).keyboardType(.decimalPad).multilineTextAlignment(.trailing).textFieldStyle(.handy).frame(width: 100).accessibilityLabel(L("Tax"))
                    .onChange(of: taxText) { _, t in let v = t.isEmpty ? 0 : Amount.parse(t) ?? tax; if v != tax { tax = v; settle() } }
            }
            if other != 0 {
                HStack { Text(L(other < 0 ? "Discount on the receipt" : "Other charges on the receipt")); Spacer(); Text(SubFinder.money(other)) }.font(HandyFont.caption)
            }
            if printedTip > 0 {
                HStack { Text(L("Tip on the receipt")); Spacer(); Text(SubFinder.money(printedTip)) }.font(HandyFont.caption)
            } else {
                HStack {
                    Text(L("Tip")).font(HandyFont.caption)
                    Spacer()
                    Segments(L("Tip"), selection: $tipPercent) { ForEach([0.0, 15, 18, 20, 25], id: \.self) { Text("\(Int($0))%").tag($0) } }.frame(maxWidth: 240)
                }
            }
            Divider()
            ForEach(Array(people.enumerated()), id: \.offset) { i, p in
                let owes = i < shares.count ? shares[i] : 0
                HStack {
                    Circle().fill(color(i)).frame(width: 10, height: 10)
                    Text(p).font(HandyFont.bodyStrong)
                    Spacer()
                    Text(SubFinder.money(owes)).font(HandyFont.bodyStrong.monospacedDigit())
                    ShareButton(item: BillSplit.message(name: p, owes: owes, items: items.indices.filter { who[$0].contains(i) }.map { items[$0].name }, place: place)) {
                        Image(systemName: "paperplane.fill")
                    }.shareTarget().accessibilityLabel(L("Send") + " " + p)
                }
            }
            HStack { Text(L("Total")).font(HandyFont.bodyStrong); Spacer(); Text(SubFinder.money(shares.reduce(0, +))).font(HandyFont.bodyStrong.monospacedDigit()) }
            ShareButton(item: BillSplit.group(people: people, shares: shares, place: place)) { Label(L("Send everyone's share in one message"), systemImage: "paperplane.fill").frame(maxWidth: .infinity) }
                .secondaryButton().accessibilityIdentifier("billsplit-group")
        }.cardStyle()
    }

    private func addPerson() {
        let n = newName.trimmingCharacters(in: .whitespaces)
        guard !n.isEmpty else { return }
        people.append(n); current = people.count - 1; newName = ""; typing = false
    }

    private func start() {
        if people.isEmpty { people = [L("Me"), L("Friend")] }
        items = []; who = []; place = ""; tax = 0; taxText = ""; printedTip = 0; other = 0; total = nil; note = nil; current = 0
    }
    private func add() { fixing = items.count; fixName = ""; fixPrice = "" }
    private func keepFix() {
        guard let i = fixing, let v = Amount.parse(fixPrice), v > 0 else { return }
        let n = fixName.trimmingCharacters(in: .whitespaces), line = (name: n.isEmpty ? L("Item") : n, amount: v)
        if i < items.count { items[i] = line } else { items.append(line); who.append([]) }
        fixing = nil; settle(); HandyHaptics.light()
    }
    /// After a line or the tax is put right, what's left between the items and the receipt's own total is worked out again.
    private func settle() {
        let amounts = items.map(\.amount)
        other = BillSplit.adjustment(items: amounts, tax: tax, tip: printedTip, total: total)
        note = BillSplit.looksIncomplete(items: amounts, tax: tax, tip: printedTip, total: total) ? "These items don't add up to the total on the receipt. Check that none is missing." : nil
    }
    private func drop(_ p: Int) {
        guard people.count > 1, people.indices.contains(p) else { return }
        people.remove(at: p); who = BillSplit.without(p, who); current = min(current, people.count - 1)
    }

    private func toggle(_ i: Int) {
        guard people.indices.contains(current) else { return }
        if who[i].contains(current) { who[i].remove(current) } else { who[i].insert(current) }
    }

    private func run(_ img: UIImage) {
        busy = true; note = nil
        Task {
            let box = UncheckedImage(img), text = await OffPool.run { ChainText.documentText(box.image.normalizedUp()) }       // the reader every receipt page uses
            let r = await ReceiptAI.read(text)
            items = r.items.map { (name: $0.0, amount: $0.1) }.filter { $0.amount > 0 }
            who = Array(repeating: [], count: items.count)
            if people.isEmpty { people = [L("Me"), L("Friend")] }
            current = 0
            place = r.merchant
            tax = r.tax ?? 0
            taxText = tax > 0 ? Amount.typed(tax) : ""
            printedTip = r.tip ?? 0; total = r.total; fixing = nil
            settle()
            if items.isEmpty { note = "I couldn't find the items on this receipt. Try a flat, well-lit photo of the whole receipt." }
            busy = false
        }
    }
}

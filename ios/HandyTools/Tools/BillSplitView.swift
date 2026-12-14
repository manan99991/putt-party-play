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
    @State private var tipPercent: Double = 0
    @State private var newName = ""
    @State private var note: String?
    @FocusState private var typing: Bool

    private var subtotal: Double { items.reduce(0) { $0 + $1.amount } }
    private var tip: Double { printedTip > 0 ? printedTip : (subtotal * tipPercent / 100 * 100).rounded() / 100 }
    private var shares: [Double] { BillSplit.shares(items: items.map(\.amount), who: who, people: people.count, tax: tax, tip: tip) }

    var body: some View {
        ToolPage(title: "Split the Bill", subtitle: "Snap the receipt, tap who had what, send each person their share", working: busy) {
            HowTo("billsplit", [
                "Photograph the receipt.",
                "Add the people, pick one, and tap what they had.",
                "Send each person what they owe, tax and tip included.",
            ])
            // Ways in (kind A): the camera is the main way (lime); Photos and a file side by side under it.
            Button { showCamera = true } label: { Label(L("Photograph receipt"), systemImage: "camera.fill").lineLimit(1).frame(maxWidth: .infinity) }
                .primaryButton().accessibilityIdentifier("billsplit-camera")
            HStack(spacing: HandySpacing.s8) {
                PhotosPicker(selection: $pickerItem, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").lineLimit(1).frame(maxWidth: .infinity) }.secondaryButton()
                PictureIn(title: "Photograph receipt", id: "billsplit", maxCount: 1, pickToo: false, cameraToo: false) { imgs in
                    if let img = imgs.first { run(img) }
                }
            }
            if items.isEmpty && !busy {
                ExampleCard(id: "billsplit-example") {
                    ForEach([("Sam", 0x7B5CFF, "$24.60"), ("Priya", 0xEC4899, "$31.15"), ("Alex", 0x0EA5E9, "$18.90")], id: \.0) { name, hex, owes in
                        HStack(spacing: 8) {
                            Circle().fill(Color(hex: UInt32(hex))).frame(width: 12, height: 12)
                            Text(name).font(HandyFont.body).lineLimit(1)
                            Spacer()
                            Text(owes).font(HandyFont.bodyStrong).monospacedDigit()
                        }
                    }
                    Text(L("Tax and tip shared fairly")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                }
            }
            if busy { HStack(spacing: HandySpacing.s8) { BusySpinner(); Text(L("Reading the receipt…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }
            if let note { Text(L(note)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            if !items.isEmpty {
                peopleCard
                itemsCard
                totalsCard
            }
        }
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
        .handoffPhotos("billsplit") { imgs in if let img = imgs.first { run(img) } }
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
                Button { toggle(i) } label: {
                    HStack(spacing: 8) {
                        Text(items[i].name).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                        Spacer(minLength: 4)
                        HStack(spacing: -4) {
                            ForEach(who[i].sorted(), id: \.self) { p in
                                Text(String(people[p].prefix(1))).font(.system(size: 11, weight: .bold)).foregroundStyle(.white)
                                    .frame(width: 20, height: 20).background(Circle().fill(color(p)))
                            }
                        }
                        Text(SubFinder.money(items[i].amount)).font(HandyFont.body.monospacedDigit()).foregroundStyle(HandyColor.textPrimary)
                    }.padding(.vertical, 6).frame(minHeight: 40).contentShape(Rectangle())
                }.buttonStyle(.plain)
                Divider()
            }
            Text(L("Nobody tapped on an item? It's shared by everyone.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        }.cardStyle()
    }

    private var totalsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack { Text(L("Tax")); Spacer(); Text(SubFinder.money(tax)) }.font(HandyFont.caption)
            if printedTip > 0 {
                HStack { Text(L("Tip on the receipt")); Spacer(); Text(SubFinder.money(printedTip)) }.font(HandyFont.caption)
            } else {
                HStack {
                    Text(L("Tip")).font(HandyFont.caption)
                    Spacer()
                    Picker(L("Tip"), selection: $tipPercent) { ForEach([0.0, 15, 18, 20, 25], id: \.self) { Text("\(Int($0))%").tag($0) } }
                        .pickerStyle(.segmented).frame(maxWidth: 240)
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
                    ShareLink(item: BillSplit.message(name: p, owes: owes, items: items.indices.filter { who[$0].contains(i) }.map { items[$0].name }, place: place)) {
                        Image(systemName: "paperplane.fill")
                    }.accessibilityLabel(L("Send") + " " + p)
                }
            }
            HStack { Text(L("Total")).font(HandyFont.bodyStrong); Spacer(); Text(SubFinder.money(shares.reduce(0, +))).font(HandyFont.bodyStrong.monospacedDigit()) }
        }.cardStyle()
    }

    private func addPerson() {
        let n = newName.trimmingCharacters(in: .whitespaces)
        guard !n.isEmpty else { return }
        people.append(n); current = people.count - 1; newName = ""; typing = false
    }

    private func toggle(_ i: Int) {
        guard people.indices.contains(current) else { return }
        if who[i].contains(current) { who[i].remove(current) } else { who[i].insert(current) }
    }

    private func run(_ img: UIImage) {
        busy = true; note = nil
        Task {
            let text = await AIEngine.recognizeText(img)
            let r = await ReceiptAI.read(text)
            items = r.items.map { (name: $0.0, amount: $0.1) }.filter { $0.amount > 0 }
            who = Array(repeating: [], count: items.count)
            if people.isEmpty { people = [L("Me"), L("Friend")] }
            current = 0
            place = r.merchant
            tax = r.tax ?? 0
            printedTip = r.tip ?? 0
            if items.isEmpty { note = "I couldn't find the items on this receipt. Try a flat, well-lit photo of the whole receipt." }
            busy = false
        }
    }
}

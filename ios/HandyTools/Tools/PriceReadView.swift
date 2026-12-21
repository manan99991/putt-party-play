import SwiftUI
import PhotosUI

/// "From a photo": the first card of Price List. Reads one or more photos, then shows what it read to check before adding.
struct PriceReadCard: View {
    @State private var picked: [PhotosPickerItem] = []
    @State private var camera = false
    @State private var busy = false
    @State private var note: String?
    @State private var page: ReadPage?

    struct ReadPage: Identifiable { let id = UUID(); var items: [PriceRead.Found]; var symbol: String? }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Have a list already?")).font(HandyFont.cardTitle).foregroundStyle(HandyColor.textPrimary)
            Text(L("Take a photo of it and Tenzy types it in.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HStack(spacing: HandySpacing.s8) {
                Button { camera = true } label: { Label(L("Take a photo"), systemImage: "camera.fill").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("price-camera")
                PhotosPicker(selection: $picked, maxSelectionCount: 10, selectionBehavior: .ordered, matching: .images) {
                    Label(L("Choose photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
                }.secondaryButton().accessibilityIdentifier("price-photos")
            }
            .disabled(busy)
            if busy { ToolProgressBar(label: "Reading the prices…") }
            if let note { Text(L(note)).font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true) }
        }
        .cardStyle()
        .fullScreenCover(isPresented: $camera) {
            CameraShot { img in camera = false; if let img { read([img]) } }.ignoresSafeArea()
        }
        .onChange(of: picked) { _, now in
            guard !now.isEmpty else { return }
            picked = []; busy = true; note = nil
            Task {
                var imgs: [UIImage] = []
                for p in now {
                    if let d = try? await p.loadTransferable(type: Data.self), let i = UIImage(data: d) { imgs.append(i) }
                }
                if imgs.isEmpty { busy = false; note = "Those photos didn't load. Try again." } else { read(imgs) }
            }
        }
        .sheet(item: $page) { PriceReadReview(page: $0) }
    }

    private func read(_ imgs: [UIImage]) {
        busy = true; note = nil
        Task {
            let r = await Task.detached(priority: .userInitiated) { () -> ReadPage in
                let pages = imgs.map { PriceRead.read($0) }
                return ReadPage(items: pages.flatMap(\.items), symbol: pages.compactMap(\.symbol).first)
            }.value
            busy = false
            if r.items.isEmpty { note = "No prices found. Fill the picture with the list, in good light, and try again." } else { page = r }
        }
    }
}

/// What was read, to check: untick what's wrong, fix a name or a price, then add.
struct PriceReadReview: View {
    let page: PriceReadCard.ReadPage
    @ObservedObject private var list = PriceListStore.shared
    @AppStorage(InvoiceStore.currencyKey) private var currency = Invoice.localCurrency
    @Environment(\.dismiss) private var dismiss
    @State private var rows: [Row] = []

    struct Row: Identifiable { let id: UUID; var name: String; var price: String; var unit: String; var on: Bool }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    Text(L("Check these before they go in your list.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                    if let s = page.symbol, !Invoice.money(1, currency: currency).contains(s) {
                        Text(String(format: L("The photo shows prices in %@, but your list is in %@."), s, currency))
                            .font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true)
                    }
                    ForEach($rows) { $r in row($r) }
                }
                .padding(HandySpacing.gutter)
            }
            .scrollDismissesKeyboard(.interactively)
            .safeAreaInset(edge: .bottom) {
                let n = rows.filter { $0.on && value($0) > 0 }.count
                Button(action: add) { Text(String(format: L("Add %d to my list"), n)).frame(maxWidth: .infinity) }
                    .primaryButton().disabled(n == 0).accessibilityIdentifier("price-read-add")
                    .padding(HandySpacing.gutter).background(.regularMaterial)
            }
            .navigationTitle(L("What the photo says")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() } } }
        }
        .onAppear {
            guard rows.isEmpty else { return }
            // What's in the list at the same price already isn't ticked: adding it again would make a copy.
            rows = page.items.map { f in
                Row(id: f.id, name: f.name, price: Self.plain(f.price), unit: f.unit, on: PriceRead.match(f, in: list.items).0 != .same)
            }
        }
    }

    private func row(_ r: Binding<Row>) -> some View {
        let m = PriceRead.match(found(r.wrappedValue), in: list.items).0
        return VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: HandySpacing.s8) {
                Button { r.wrappedValue.on.toggle() } label: {
                    Image(systemName: r.wrappedValue.on ? "checkmark.circle.fill" : "circle").font(.system(size: 22))
                        .foregroundStyle(r.wrappedValue.on ? HandyColor.accent : HandyColor.textSecondary).frame(width: 44, height: 44)
                }
                .accessibilityLabel(r.wrappedValue.name).accessibilityAddTraits(r.wrappedValue.on ? .isSelected : [])
                TextField(L("Name"), text: r.name).bizField()
                TextField(L("Price"), text: r.price).keyboardType(.decimalPad).multilineTextAlignment(.trailing).bizField().frame(width: 92)
            }
            let extra = [r.wrappedValue.unit.isEmpty ? nil : L(r.wrappedValue.unit), word(m)].compactMap { $0 }.joined(separator: " · ")
            if !extra.isEmpty { Text(extra).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).padding(.leading, 52) }
        }
    }

    private func word(_ m: PriceRead.Match) -> String? {
        switch m {
        case .new: return nil
        case .same: return L("Already in your list")
        case .changed(let was): return String(format: L("Was %@"), Invoice.money(was, currency: currency))
        }
    }
    static func plain(_ v: Double) -> String { v == v.rounded() ? String(format: "%.0f", v) : String(format: "%.2f", v) }
    private func value(_ r: Row) -> Double { PriceRead.value(r.price.filter { "0123456789.,".contains($0) }) ?? 0 }
    private func found(_ r: Row) -> PriceRead.Found { PriceRead.Found(id: r.id, name: r.name, price: value(r), unit: r.unit) }

    private func add() {
        for r in rows where r.on && value(r) > 0 { list.take(found(r)) }
        HandyHaptics.success()
        dismiss()
    }
}

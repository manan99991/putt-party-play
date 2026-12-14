import SwiftUI
import PhotosUI

/// Home Inventory: room by room, a photo of each thing you own with what it is and what it's worth, kept as one list
/// with photos for insurance.
struct HomeInventoryView: View {
    @State private var items = HomeInventory.load()
    @State private var room = HomeInventory.rooms[0]
    @State private var showCamera = false
    @State private var picks: [PhotosPickerItem] = []
    @State private var busy = false
    @State private var editing: HomeInventory.Item?
    @State private var pdfURL: URL?

    private var t: (rooms: [(room: String, count: Int, value: Double)], total: Double) { HomeInventory.totals(items) }

    var body: some View {
        ToolPage(title: "Home Inventory", subtitle: "What you own, with photos and values, ready for insurance", working: busy) {
            HowTo("inventory", [
                "Pick a room, then photograph each thing worth listing.",
                "Tenzy names it; add what it's worth and the serial number if you have it.",
                "Export one PDF for your insurer, or keep it for the day you need it.",
            ])
            VStack(spacing: 4) {
                Text(SubFinder.money(t.total)).font(HandyFont.display).foregroundStyle(HandyColor.accent)
                Text("\(items.count) " + L("items") + " · \(t.rooms.count) " + L("rooms")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }.frame(maxWidth: .infinity).cardStyle()
            Text(L("Room")).font(HandyFont.bodyStrong)
            HandyFlow {
                ForEach(HomeInventory.rooms, id: \.self) { r in
                    Button { room = r } label: {
                        Text(L(r)).font(HandyFont.caption.weight(.semibold)).padding(.horizontal, 12).padding(.vertical, 8)
                            .background(Capsule().fill(room == r ? HandyColor.accent : HandyColor.accent.opacity(0.12)))
                            .foregroundStyle(room == r ? HandyColor.onAccent : HandyColor.textPrimary)
                    }.buttonStyle(.plain)
                }
            }
            // Ways in (kind A): the camera is the main way (lime); Photos and a file side by side under it.
            Button { showCamera = true } label: { Label(L("Photograph"), systemImage: "camera.fill").lineLimit(1).frame(maxWidth: .infinity) }
                .mainButton(pdfURL == nil).accessibilityIdentifier("inventory-camera")
            HStack(spacing: HandySpacing.s8) {
                PhotosPicker(selection: $picks, maxSelectionCount: 30, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").lineLimit(1).frame(maxWidth: .infinity) }.secondaryButton()
                PictureIn(title: "Photograph", id: "inventory", camera: .scene, maxCount: 30, allowPDF: false, pickToo: false, cameraToo: false) { add($0) }
            }
            if busy { HStack(spacing: 8) { BusySpinner(); Text(L("Naming what's in your photos…")).font(HandyFont.caption) } }
            let here = items.filter { $0.room == room }
            if here.isEmpty {
                Text(L("Nothing in this room yet.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                if items.isEmpty && !busy {
                    ExampleCard(id: "inventory-example") {
                        ExampleRow(icon: "tv.fill", tint: HandyColor.accent, label: "65-inch TV", value: SubFinder.money(899))
                        ExampleRow(icon: "sofa.fill", tint: HandyColor.accent, label: "Sofa", value: SubFinder.money(1200))
                        ExampleRow(icon: "laptopcomputer", tint: HandyColor.accent, label: "Laptop", value: SubFinder.money(1099))
                    }
                }
            } else {
                ForEach(here) { i in
                    Button { editing = i } label: {
                        HStack(spacing: 10) {
                            Group { if let img = HomeInventory.image(i.photo) { Image(uiImage: img).resizable().scaledToFill() } else { Color.gray.opacity(0.2) } }
                                .frame(width: 52, height: 52).clipShape(RoundedRectangle(cornerRadius: 8)).contentShape(RoundedRectangle(cornerRadius: 8))
                            VStack(alignment: .leading, spacing: 2) {
                                Text(i.name).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                                Text(i.value.map(SubFinder.money) ?? L("Add a value")).font(HandyFont.caption).foregroundStyle(i.value == nil ? HandyColor.accent : HandyColor.textSecondary)
                            }
                            Spacer()
                            Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                        }.cardStyle(padding: HandySpacing.s8)
                    }.buttonStyle(.plain)
                }
            }
            if !items.isEmpty {
                Button { export() } label: { Label(L("Make the insurance PDF"), systemImage: "doc.richtext").frame(maxWidth: .infinity) }.secondaryButton()
                if let pdfURL, let d = try? Data(contentsOf: pdfURL) {
                    PDFPreview(data: d).frame(height: 360).clipShape(RoundedRectangle(cornerRadius: HandyRadius.input))
                    ShareLink(item: pdfURL) { Label(L("Share or save the PDF"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.primaryButton()
                }
            }
            Text(L("Kept on your phone in Tenzy, not in your camera roll. Export a copy now and then and keep it somewhere safe, like iCloud Drive."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        .sheet(isPresented: $showCamera) { CameraShot { img in showCamera = false; if let img { add([img]) } }.ignoresSafeArea() }
        .sheet(item: $editing) { i in ItemEditor(item: i) { saved in
            if let saved { if let k = items.firstIndex(where: { $0.id == saved.id }) { items[k] = saved } }
            else { items.removeAll { $0.id == i.id } }
            HomeInventory.save(items); pdfURL = nil; editing = nil
        } }
        .onChange(of: picks) { _, sel in
            guard !sel.isEmpty else { return }
            Task {
                var imgs: [UIImage] = []
                for p in sel { if let d = await p.loadData(), let img = UIImage(data: d) { imgs.append(img) } }
                picks = []
                add(imgs)
            }
        }
    }

    private func add(_ imgs: [UIImage]) {
        busy = true
        let r = room
        Task {
            for img in imgs {
                let guess = await Identifier.identify(img).guesses.first?.label ?? L("Something")
                if let file = HomeInventory.store(img) { items.append(HomeInventory.Item(room: r, name: guess.capitalized, value: nil, photo: file)) }
            }
            HomeInventory.save(items); pdfURL = nil; busy = false
        }
    }

    private func export() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Home inventory " + Date().formatted(.iso8601.year().month().day()) + ".pdf")
        try? HomeInventory.pdf(items).write(to: url)
        pdfURL = url
    }
}

/// Fix the name, add the value and serial number, move it to another room, or take it off the list.
private struct ItemEditor: View {
    @State private var item: HomeInventory.Item
    private let original: HomeInventory.Item
    let done: (HomeInventory.Item?) -> Void
    init(item: HomeInventory.Item, done: @escaping (HomeInventory.Item?) -> Void) { _item = State(initialValue: item); original = item; self.done = done }
    @State private var valueText = ""

    var body: some View {
        NavigationStack {
            Form {
                if let img = HomeInventory.image(item.photo) { Image(uiImage: img).resizable().scaledToFit().frame(maxHeight: 220).frame(maxWidth: .infinity) }
                TextField(L("What it is"), text: $item.name)
                TextField(L("What it's worth"), text: $valueText).keyboardType(.decimalPad)
                TextField(L("Serial number (optional)"), text: $item.serial)
                Picker(L("Room"), selection: $item.room) { ForEach(HomeInventory.rooms, id: \.self) { Text(L($0)).tag($0) } }
                Button(L("Take it off the list"), role: .destructive) { done(nil) }
            }
            .navigationTitle(L("Item")).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L("Cancel")) { done(original) } }
                ToolbarItem(placement: .confirmationAction) { Button(L("Save")) {
                    item.value = Double(valueText.filter { $0.isNumber || $0 == "." || $0 == "," }.replacingOccurrences(of: ",", with: "."))
                    done(item)
                } }
            }
            .onAppear { valueText = item.value.map { String(format: "%.2f", $0) } ?? "" }
        }
    }
}

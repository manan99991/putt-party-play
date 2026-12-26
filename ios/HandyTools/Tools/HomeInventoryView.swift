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
    @State private var exportFailed = false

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
            HStack(spacing: HandySpacing.s8) {
                Button { showCamera = true } label: { Label(L("Photograph"), systemImage: "camera.fill").frame(maxWidth: .infinity) }
                    .primaryButton().accessibilityIdentifier("inventory-camera")
                TenzyPhotosPicker(selection: $picks, maxSelectionCount: 100, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity) }.secondaryButton()
            }
            if busy { HStack(spacing: 8) { BusySpinner(); Text(L("Naming what's in your photos…")).font(HandyFont.caption) } }
            let here = items.filter { $0.room == room }
            if here.isEmpty {
                Text(L("Nothing in this room yet.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            } else {
                ForEach(here) { i in
                    Button { editing = i } label: {
                        HStack(spacing: 10) {
                            Group { if let img = HomeInventory.thumb(i.photo) { Image(uiImage: img).resizable().scaledToFill() } else { Color.gray.opacity(0.2) } }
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
                if exporting { ToolProgressBar(label: "Making the insurance PDF…") }
                ShareButton(item: XLSXFile(rows: HomeInventory.rows(items), sheetName: "Inventory", fileName: "Home inventory")) {
                    Label(L("Share as a spreadsheet"), systemImage: "tablecells").frame(maxWidth: .infinity)
                }.secondaryButton().accessibilityIdentifier("inventory-sheet")
                if exportFailed { Text(L("The PDF couldn't be saved. The phone may be full.")).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
                if let pdfURL, let d = try? Data(contentsOf: pdfURL) {
                    PDFPreview(data: d).frame(height: 360).clipShape(RoundedRectangle(cornerRadius: HandyRadius.input))
                    ShareButton(item: pdfURL) { Label(L("Share or save the PDF"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.primaryButton()
                }
            }
            Text(L("Kept on your phone in Tenzy, not in your camera roll. Export a copy now and then and keep it somewhere safe, like iCloud Drive."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        .sheet(isPresented: $showCamera) { CameraShot { img in showCamera = false; if let img { add([img]) } }.ignoresSafeArea() }
        .sheet(item: $editing) { i in ItemEditor(item: i) { saved in
            if let saved { if let k = items.firstIndex(where: { $0.id == saved.id }) { items[k] = saved } }
            else { AppBin.keep(.belonging, title: i.name, item: i, files: [HomeInventory.folder.appendingPathComponent(i.photo)]); items.removeAll { $0.id == i.id } }
            HomeInventory.save(items); pdfURL = nil; editing = nil
        } }
        .onReceive(NotificationCenter.default.publisher(for: .appBinRestored)) { n in if n.object as? String == AppBin.Kind.belonging.rawValue { items = HomeInventory.load() } }
        .handoffPhotos("inventory") { add($0) }
        .onChange(of: picks) { _, sel in
            guard !sel.isEmpty else { return }
            Task {
                var imgs: [UIImage] = []
                for p in sel { if let d = await p.loadData(), let img = BigPhoto.open(d, limit: BigPhoto.many) { imgs.append(img) } }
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
                if let file = HomeInventory.store(img) { items.append(HomeInventory.Item(room: r, name: guess.capitalized, value: nil, photo: file)); HomeInventory.save(items) }   // kept one by one: closing the app halfway loses nothing
            }
            pdfURL = nil; busy = false
        }
    }

    @State private var exporting = false

    private func export() {
        guard !exporting else { return }
        exporting = true; let list = items
        Task {
            let made = await offMain { HomeInventory.pdf(list) }
            exporting = false; keep(made)
        }
    }
    private func keep(_ made: Data) {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Home inventory " + Date().formatted(.iso8601.year().month().day()) + ".pdf")
        do { try made.write(to: url); pdfURL = url; exportFailed = false } catch { pdfURL = nil; exportFailed = true }
    }
}

/// Fix the name, add the value and serial number, move it to another room, or take it off the list.
private struct ItemEditor: View {
    @State private var item: HomeInventory.Item
    private let original: HomeInventory.Item
    let done: (HomeInventory.Item?) -> Void
    init(item: HomeInventory.Item, done: @escaping (HomeInventory.Item?) -> Void) { _item = State(initialValue: item); original = item; self.done = done }
    @State private var valueText = ""
    @StateObject private var leaving = LeaveGuard()
    private var changed: Bool { item != original || valueText != (original.value.map { String(format: "%.2f", $0) } ?? "") }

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
                ToolbarItem(placement: .cancellationAction) { Button(L("Cancel")) { leaving.leave { done(original) } } }
                ToolbarItem(placement: .confirmationAction) { Button(L("Save")) {
                    item.value = Amount.parse(valueText)
                    done(item)
                } }
            }
            .onAppear { valueText = item.value.map { String(format: "%.2f", $0) } ?? "" }
        }
        .asksBeforeLeaving(changed, with: leaving) { done(original) }
    }
}

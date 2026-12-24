import SwiftUI
import QuickLookThumbnailing
import UniformTypeIdentifiers

/// The receipts among several photos, each on a card to look over (shop, date, total, tax), then all of them into the expense sheet or
/// an Excel file. The words are the same on Android (docs/RECEIPTS-JOURNEY.md).
struct ManyReceiptsView: View {
    @ObservedObject var model: ManyReceipts
    let openSheets: () -> Void
    @State private var done: String?
    @State private var out: (SmartReceipts.Entry, Int)?
    @State private var problem: String?
    @State private var excel = false

    private var ready: [SmartReceipts.Entry] { model.ready }
    private var toAdd: [SmartReceipts.Entry] { ready.filter { !model.addedIDs.contains($0.id) } }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                Text(L("Check your receipts")).font(HandyFont.title).accessibilityAddTraits(.isHeader)
                Text(L("Tap anything that isn't right and change it.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                if model.reading {
                    ToolProgressBar(value: model.progress, label: model.words).accessibilityIdentifier("receipts-progress")
                    Button(L("Stop")) { model.stop() }.compactButton().accessibilityIdentifier("receipts-stop")
                }
                ForEach(model.entries) { e in
                    ReceiptEntryCard(entry: e, picture: model.thumbs[e.id], change: { model.change($0); model.addedIDs.remove($0.id) }) { out = model.drop(e.id) }.id("\(e.id) \(model.better[e.id] ?? 0)")
                }
                if let out {
                    Button { model.putBack(out.0, at: out.1); self.out = nil } label: { Label("\(L("Put it back")) · \(out.0.merchant.isEmpty ? L("Receipt") : out.0.merchant)", systemImage: "arrow.uturn.backward") }
                        .compactButton().accessibilityIdentifier("receipts-undo")
                }
                notes
                if let done { Label(done, systemImage: "checkmark.seal.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("receipts-done") }
                if let problem { Label(problem, systemImage: "exclamationmark.triangle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true) }
                if done != nil, toAdd.isEmpty {
                    Button(action: openSheets) { Label(L("Open my sheets"), systemImage: "tablecells").frame(maxWidth: .infinity) }.primaryButton().accessibilityIdentifier("receipts-open-sheet")
                } else if !toAdd.isEmpty {
                    Button(action: add) { Text(toAdd.count == 1 ? L("Add 1 to my expense sheet") : String(format: L("Add %d to my expense sheet"), toAdd.count)).frame(maxWidth: .infinity) }
                        .primaryButton().disabled(model.reading).accessibilityIdentifier("receipts-add")
                }
                if !ready.isEmpty {
                    Button { excel = true } label: { Label(ready.count == 1 ? L("Send 1 as Excel") : String(format: L("Send %d as Excel"), ready.count), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }
                        .secondaryButton().disabled(model.reading).accessibilityIdentifier("receipts-excel")
                }
            }
            .padding(HandySpacing.gutter)
        }
        .scrollDismissesKeyboard(.immediately)
        .background(Ground())
        .navigationTitle(L("Receipts")).navigationBarTitleDisplayMode(.inline)
        .navigationDestination(isPresented: $excel) { ReceiptsExcelView(entries: ready) }
        .accessibilityIdentifier("receipts-page")
        .onAppear { model.looked = true }
    }

    /// What isn't in the list, and why. Nothing is left out without a word.
    @ViewBuilder private var notes: some View {
        let held = model.entries.count - ready.count
        if held > 0, !model.reading { note("exclamationmark.triangle", held == 1 ? L("1 needs a look first. Fix it above, or tick that it's right.") : String(format: L("%d need a look first. Fix them above, or tick that they're right."), held)) }
        if model.twice > 0 { note("doc.on.doc", model.twice == 1 ? L("1 photo is the same receipt again. It counts once.") : String(format: L("%d photos are the same receipts again. They count once."), model.twice)) }
        if model.others > 0 { note("photo", model.others == 1 ? L("1 photo isn't a receipt, so it's left out.") : String(format: L("%d photos aren't receipts, so they're left out."), model.others)) }
        let missed = model.unread + (model.reading ? 0 : model.left)
        if missed > 0 {
            HStack(spacing: HandySpacing.s8) {
                note("arrow.clockwise", missed == 1 ? L("1 photo couldn't be read just now.") : String(format: L("%d photos couldn't be read just now."), missed))
                if !model.reading { Button(L("Try again")) { model.tryAgain() }.compactButton().accessibilityIdentifier("receipts-try") }
            }
            if !model.reading {
                HandyFlow(spacing: HandySpacing.s8) {
                    ForEach(model.unreadPhotos, id: \.self) { n in
                        VStack(spacing: 2) {
                            if let t = model.unreadThumbs[n] { Image(uiImage: t).resizable().scaledToFill().frame(width: 52, height: 64).clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous)).accessibilityHidden(true) }
                            Text(String(format: L("Photo %d"), n)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                            Button(L("Type it in")) { model.typeIn(n) }.compactButton().accessibilityIdentifier("receipts-type-\(n)")
                        }.accessibilityElement(children: .contain).accessibilityIdentifier("receipts-unread-\(n)")
                    }
                }
                .task(id: model.unreadPhotos) { await model.showUnread() }
            }
        }
        if model.entries.isEmpty, !model.reading { EmptyState(icon: "receipt", line: "No receipts here", sub: "Go back to see what else you can do with these photos.") }
    }
    private func note(_ icon: String, _ words: String) -> some View {
        Label(words, systemImage: icon).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true).frame(maxWidth: .infinity, alignment: .leading)
    }

    private func add() {
        let these = toAdd, r = SmartReceipts.add(these)
        guard r.added + r.already > 0 else { problem = L("The sheet couldn't be saved. Try again."); return }
        problem = nil; these.forEach { model.addedIDs.insert($0.id) }
        done = SmartReceipts.said(r)
        HandyHaptics.success()
    }
}

/// The Excel file as a table, seen before it's sent: the same rows, whole on the page, nothing to scroll sideways.
struct ReceiptsExcelView: View {
    let entries: [SmartReceipts.Entry]
    private func money(_ v: Double?, _ c: String) -> String { v.map { c + String(format: "%.2f", $0) } ?? "–" }
    private func sum(_ v: [Double?]) -> String {
        let c = Set(entries.map(\.currency)); return c.count > 1 ? "" : (c.first ?? "") + String(format: "%.2f", v.compactMap { $0 }.reduce(0, +))
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                Text(L("Your Excel file")).font(HandyFont.title).accessibilityAddTraits(.isHeader)
                Grid(alignment: .leading, horizontalSpacing: 8, verticalSpacing: 10) {
                    GridRow {
                        Text(L("Date")); Text(L("Shop")); Text(L("Tax")).gridColumnAlignment(.trailing); Text(L("Total")).gridColumnAlignment(.trailing)
                    }.font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary)
                    Divider()
                    ForEach(entries) { e in
                        GridRow {
                            Text(e.date?.formatted(.dateTime.day().month(.abbreviated)) ?? "–").foregroundStyle(HandyColor.textSecondary)
                            Text(e.merchant).fixedSize(horizontal: false, vertical: true)
                            Text(money(e.tax, e.currency)).monospacedDigit().foregroundStyle(HandyColor.textSecondary)
                            Text(money(e.total, e.currency)).monospacedDigit().fontWeight(.semibold)
                        }.font(HandyFont.body).accessibilityElement(children: .combine)
                    }
                    Divider()
                    GridRow {
                        Text(""); Text(L("Total")); Text(sum(entries.map(\.tax))).monospacedDigit(); Text(sum(entries.map(\.total))).monospacedDigit()
                    }.font(HandyFont.bodyStrong)
                }
                .minimumScaleFactor(0.7)
                .cardStyle(padding: HandySpacing.s12).accessibilityElement(children: .contain).accessibilityIdentifier("excel-table")
                Text(L("The file also has the currency, how it was paid, a category and the receipt number.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                ShareButton(item: ReceiptsExcel(entries: entries)) { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.primaryButton().accessibilityIdentifier("excel-share")
            }
            .padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle("Excel").navigationBarTitleDisplayMode(.inline)
    }
}
struct ReceiptsExcel: ShareableFile {
    let entries: [SmartReceipts.Entry]
    func shareFile() -> URL? { ManyReceipts.excel(entries) }
}

/// Files of several kinds brought together: the ones that belong together, and a small picture of each.
enum ManyFiles {
    struct Group { let kind: FileKind; let words: String; let files: [URL] }
    static func groups(_ files: [URL]) -> [Group] {
        func pick(_ k: FileKind, _ words: String, _ test: (URL) -> Bool) -> Group? { let f = files.filter(test); return f.count > 1 && f.count < files.count ? Group(kind: k, words: words, files: f) : nil }
        return [pick(.image, "The %d photos") { FileKind.of(ext: $0.pathExtension) == .image },
                pick(.document, "The %d PDFs") { $0.pathExtension.lowercased() == "pdf" },
                pick(.video, "The %d videos") { FileKind.of(ext: $0.pathExtension) == .video },
                pick(.audio, "The %d recordings") { ChainPayload.isAudio($0.pathExtension) }].compactMap { $0 }
    }
    static func thumb(_ u: URL) async -> UIImage? {
        let r = QLThumbnailGenerator.Request(fileAt: u, size: CGSize(width: 52, height: 52), scale: 3, representationTypes: .thumbnail)
        let made = await Deadline.run(6) { () -> UIImage? in try? await QLThumbnailGenerator.shared.generateBestRepresentation(for: r).uiImage }
        return made ?? nil
    }
}

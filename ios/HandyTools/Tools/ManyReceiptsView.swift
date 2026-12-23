import SwiftUI
import QuickLookThumbnailing
import UniformTypeIdentifiers

/// The receipts among several photos, each on a card to look over (shop, date, total, tax), then all of them into the expense sheet or
/// an Excel file. The words are the same on Android (docs/RECEIPTS-JOURNEY.md).
struct ManyReceiptsView: View {
    @ObservedObject var model: ManyReceipts
    let openSheets: () -> Void
    @State private var done: String?
    @State private var addedIDs = Set<String>()
    @State private var out: (SmartReceipts.Entry, Int)?
    @State private var problem: String?

    private var ready: [SmartReceipts.Entry] { model.ready }
    private var toAdd: [SmartReceipts.Entry] { ready.filter { !addedIDs.contains($0.id) } }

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
                    ReceiptEntryCard(entry: e, picture: model.thumbs[e.id], change: { model.change($0); addedIDs.remove($0.id) }) { out = model.drop(e.id) }.id("\(e.id) \(model.better[e.id] ?? 0)")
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
                    Button(action: send) { Label(ready.count == 1 ? L("Send 1 as Excel") : String(format: L("Send %d as Excel"), ready.count), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }
                        .secondaryButton().disabled(model.reading).accessibilityIdentifier("receipts-excel")
                }
            }
            .padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(L("Receipts")).navigationBarTitleDisplayMode(.inline)
        .accessibilityIdentifier("receipts-page")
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
        }
        if model.entries.isEmpty, !model.reading { EmptyState(icon: "receipt", line: "No receipts here", sub: "Go back to see what else you can do with these photos.") }
    }
    private func note(_ icon: String, _ words: String) -> some View {
        Label(words, systemImage: icon).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true).frame(maxWidth: .infinity, alignment: .leading)
    }

    private func add() {
        let these = toAdd, r = SmartReceipts.add(these)
        guard r.added + r.already > 0 else { problem = L("The sheet couldn't be saved. Try again."); return }
        problem = nil; these.forEach { addedIDs.insert($0.id) }
        done = "\(r.added) \(L(r.added == 1 ? "receipt added to" : "receipts added to")) \u{201C}\(r.sheet)\u{201D}" + (r.already > 0 ? ". \(r.already) \(L("were already in it.")) " : ".")
        HandyHaptics.success()
    }
    private func send() {
        let these = ready
        Task {
            guard let u = await Task.detached(priority: .userInitiated, operation: { ManyReceipts.excel(these) }).value else { problem = L("The Excel file couldn't be made. Try again."); return }
            print("DIAG| receipts excel \(u.path)")
            problem = nil; SharePresenter.present([u])
        }
    }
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

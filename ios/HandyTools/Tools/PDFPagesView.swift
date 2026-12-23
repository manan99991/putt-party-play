import SwiftUI
import PDFKit
import UniformTypeIdentifiers

/// Organize Pages — reorder, rotate and remove a PDF's pages, then save a new PDF. Pages are copied, not
/// re-rendered, so text stays sharp and selectable. The result is rendered back and previewed before you
/// Save or Share. On device.
struct PDFPagesView: View {
    @State private var sourceData: Data?
    @State private var thumbs = PageImages(images: [])        // one per SOURCE page
    @State private var items: [PDFPages.Item] = []
    @State private var fileName = "Document"
    @State private var resultURL: URL?
    @State private var resultPreview: UIImage?
    @State private var resultPages = 0
    @State private var working = false
    @State private var errorText: String?
    @State private var showFiles = false
    @State private var adding = false
    @State private var splitURLs: [URL] = []
    @State private var note: String?
    @State private var before: [PDFPages.Item]?      // the pages as they were before the last removal
    @State private var asking: Ask?
    @State private var typed = ""
    private enum Ask: Equatable { case keep, move(Int) }

    var body: some View {
        ToolPage(title: "Organize Pages",
                 subtitle: "Reorder, rotate or remove pages, add another PDF, drop blank pages or split into single pages — then save a clean new PDF.",
                 working: working) {
            VStack(spacing: HandySpacing.s16) {
                HowTo("pdfpages", [
                    "Choose a PDF. Add another one to combine them into a single file.",
                    "Move pages up or down, turn them, or remove them. One tap drops blank pages or reverses the order.",
                    "Make the new PDF, check the preview, then save or share — or split it into one PDF per page.",
                ])
                if thumbs.isEmpty { pickCard }
                else if let url = resultURL { result(url) }
                else { editor }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .toolFiles(isPresented: $showFiles, accepts: [.pdf]) { url in
            if adding { append(url) } else { load(url) }
            adding = false
        }
        .onAppear { if Launch.sample, thumbs.isEmpty { loadSample() } }
        .handoff("pdfpages") { p in if let u = ToolHandoff.fileURL(p) { load(u) } }
    }

    // MARK: - Pick

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Image(systemName: "rectangle.stack").font(.nunito(size: 44)).foregroundStyle(HandyColor.accent)
            Text(L("Choose a PDF, then move, turn or remove its pages."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            Button { showFiles = true } label: {
                Label(L("Choose a PDF"), systemImage: "folder").frame(maxWidth: .infinity)
            }.primaryButton()
            PickAnyFileButton(accepts: [.pdf]) { load($0) }
            if let e = errorText {
                Text(L(e)).font(HandyFont.caption).foregroundStyle(HandyColor.danger)
            }
        }
        .cardStyle(padding: HandySpacing.s16)
    }

    // MARK: - Editor

    private var editor: some View {
        VStack(spacing: HandySpacing.s12) {
            HStack {
                Text("\(items.count) of \(thumbs.count) \(L("pages"))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Spacer()
                if items != PDFPages.items(pageCount: thumbs.count) {
                    Button(L("Undo all")) { items = PDFPages.items(pageCount: thumbs.count) }
                        .textButton().font(HandyFont.caption)
                }
            }
            quickActions
            if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.success).frame(maxWidth: .infinity, alignment: .leading) }
            if let before {
                Button { items = before; self.before = nil; note = nil } label: { Label(L("Put it back"), systemImage: "arrow.uturn.backward") }.compactButton()
                    .frame(maxWidth: .infinity, alignment: .leading).accessibilityIdentifier("pages-undo")
            }
            VStack(spacing: HandySpacing.s8) {
                ForEach(Array(items.enumerated()), id: \.element.id) { pos, item in row(pos, item) }
            }
            if let e = errorText {
                Text(L(e)).font(HandyFont.caption).foregroundStyle(HandyColor.danger)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            Button { run() } label: {
                Label(L("Make new PDF"), systemImage: "doc.badge.gearshape").frame(maxWidth: .infinity)
            }.primaryButton().disabled(items.isEmpty || working)
            if working { ToolProgressBar(label: "Building your PDF…") }
            if splitURLs.isEmpty {
                Button { split() } label: { Label(L("Split into one PDF per page"), systemImage: "square.split.2x1").frame(maxWidth: .infinity) }
                    .secondaryButton().disabled(items.count < 2 || working).accessibilityIdentifier("pages-split")
            } else {
                KeepShare(splitURLs.map(KeepItem.file), tool: "Organize PDF pages")
            }
            Button(L("Choose a different PDF")) { reset() }.textButton().font(HandyFont.caption)
        }
        .onChange(of: items.map(\.id)) { _, _ in splitURLs = [] }
        .alert(L(asking == .keep ? "Keep only these pages" : "Move to which place?"), isPresented: Binding(get: { asking != nil }, set: { if !$0 { asking = nil } })) {
            TextField(asking == .keep ? "1-3, 8" : "1", text: $typed).keyboardType(asking == .keep ? .numbersAndPunctuation : .numberPad)
            Button(L(asking == .keep ? "Keep" : "Move")) { answer() }
            Button(L("Cancel"), role: .cancel) { asking = nil }
        } message: { Text(asking == .keep ? L("Page numbers as they stand now, like 1-3, 8. They come out in the order you write them.") : "1 – \(items.count)") }
    }

    private var quickActions: some View {
        HandyFlow(spacing: HandySpacing.s8) {
            Button { adding = true; showFiles = true } label: { Label(L("Add another PDF"), systemImage: "plus.rectangle.on.rectangle") }.compactButton()
                .accessibilityIdentifier("pages-add")
            Button {
                let before = items.count
                let was = items
                items.removeAll { PDFPages.looksBlank(thumbs[$0.index]) }
                if items.isEmpty { items = PDFPages.items(pageCount: thumbs.count); note = "Every page looked blank, so nothing was removed." }
                else { if was.count != items.count { self.before = was }; note = before == items.count ? "No blank pages found." : "Removed \(before - items.count) blank page\(before - items.count == 1 ? "" : "s")." }
                splitURLs = []
            } label: { Label(L("Drop blank pages"), systemImage: "doc.badge.ellipsis") }.compactButton()
                .accessibilityIdentifier("pages-blank")
            Button {
                guard let data = sourceData else { return }
                let indexes = items.map(\.index)
                note = "Checking which pages are upside down…"
                Task {
                    let flips = await Task.detached(priority: .userInitiated) { () -> [Int] in
                        guard let doc = PDFDocument(data: data) else { return [] }
                        return indexes.filter { i in doc.page(at: i).map { PDFPages.looksUpsideDown(PDFSearchable.render($0, maxWidth: 1200)) } ?? false }
                    }.value
                    for i in items.indices where flips.contains(items[i].index) { items[i].rotation = PDFPages.normalized(items[i].rotation + 180) }
                    splitURLs = []
                    note = flips.isEmpty ? "No upside-down pages found." : "Turned \(flips.count) upside-down page\(flips.count == 1 ? "" : "s") the right way up."
                }
            } label: { Label(L("Fix upside-down pages"), systemImage: "arrow.uturn.down") }.compactButton()
                .accessibilityIdentifier("pages-upside")
            Button { typed = ""; asking = .keep } label: { Label(L("Keep only…"), systemImage: "checklist") }.compactButton().disabled(items.count < 2)
                .accessibilityIdentifier("pages-keep")
            Button { items.reverse(); splitURLs = []; note = nil } label: { Label(L("Reverse order"), systemImage: "arrow.up.arrow.down") }.compactButton()
            Button { for i in items.indices { items[i].rotation = PDFPages.normalized(items[i].rotation + 90) }; splitURLs = []; note = nil } label: { Label(L("Turn all"), systemImage: "rotate.right") }.compactButton()
        }
    }

    private func append(_ url: URL) {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        guard let base = sourceData, let extra = try? Data(contentsOf: url), PDFDocument(data: extra)?.isLocked == false,
              let merged = PDFPages.merge(base, extra), let all = PageImages(merged, maxWidth: 240, keep: 400) else {
            errorText = PDFDocument(data: (try? Data(contentsOf: url)) ?? Data())?.isLocked == true ? PDFOpen.problem(try? Data(contentsOf: url)) : "Couldn't add that PDF."; return
        }
        let start = thumbs.count, added = all.count - start
        sourceData = merged
        thumbs = all
        items += (start..<thumbs.count).map { PDFPages.Item(index: $0) }
        fileName = fileName.hasSuffix(" + more") ? fileName : fileName + " + more"
        note = "Added \(added) page\(added == 1 ? "" : "s") from \(url.deletingPathExtension().lastPathComponent)."
        splitURLs = []
    }

    private func split() {
        guard let data = sourceData else { return }
        let plan = items, name = fileName.components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "-")
        working = true
        Task { @MainActor in
            let urls = await Task.detached(priority: .userInitiated) { PDFPages.split(data, items: plan, name: name.isEmpty ? "Document" : name) }.value
            working = false; splitURLs = urls
            if urls.isEmpty { errorText = "Couldn't split the PDF — try again." } else { HandyHaptics.success() }
        }
    }

    private func answer() {
        defer { asking = nil }
        switch asking {
        case .keep:
            guard let n = PDFPages.numbers(typed, count: items.count) else { note = String(format: L("Write page numbers from 1 to %d, like 1-3, 8."), items.count); return }
            before = items; items = n.map { PDFPages.Item(index: items[$0 - 1].index, rotation: items[$0 - 1].rotation) }; note = nil
        case .move(let from):
            guard let n = Int(typed.filter(\.isNumber)), (1...items.count).contains(n) else { note = String(format: L("Write a place from 1 to %d."), items.count); return }
            items = PDFPages.moved(items, from: from, to: n - 1); note = nil
        case nil: break
        }
    }

    private func row(_ pos: Int, _ item: PDFPages.Item) -> some View {
        HStack(spacing: HandySpacing.s12) {
            Image(uiImage: thumbs[item.index]).resizable().scaledToFit()
                .rotationEffect(.degrees(Double(item.rotation)))
                .frame(width: 54, height: 70)
                .background(HandyColor.surface)
                .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 6, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            VStack(alignment: .leading, spacing: 2) {
                Button { typed = ""; asking = .move(pos) } label: {
                    HStack(spacing: 4) { Text("\(L("Page")) \(pos + 1)").font(HandyFont.bodyStrong).lineLimit(1).fixedSize(); Image(systemName: "arrow.up.and.down").font(.caption2).foregroundStyle(HandyColor.accent) }
                        .frame(minHeight: 30).contentShape(Rectangle())
                }.buttonStyle(.plain).disabled(items.count < 2).accessibilityHint(L("Move to which place?")).accessibilityIdentifier("pages-move-\(pos + 1)")
                if item.index != pos || item.rotation != 0 {
                    Text(item.rotation == 0 ? "\(L("was page")) \(item.index + 1)"
                                            : "\(L("was page")) \(item.index + 1) · \(item.rotation)°")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
            }
            .layoutPriority(1)
            Spacer(minLength: 0)
            // The four actions sit close together so "Page 12" never breaks onto two lines ("Pag / e 2" on a phone).
            HStack(spacing: 0) {
                iconButton("arrow.up", L("Move up"), disabled: pos == 0) { items.swapAt(pos, pos - 1) }
                iconButton("arrow.down", L("Move down"), disabled: pos == items.count - 1) { items.swapAt(pos, pos + 1) }
                iconButton("rotate.right", L("Rotate")) { items[pos].rotation = PDFPages.normalized(items[pos].rotation + 90) }
                iconButton("trash", L("Remove page"), disabled: items.count == 1, tint: HandyColor.danger) { before = items; items.remove(at: pos) }
            }
        }
        .padding(HandySpacing.s8)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
    }

    private func iconButton(_ symbol: String, _ label: String, disabled: Bool = false,
                            tint: Color = HandyColor.accent, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).font(.nunito(size: 16, weight: .semibold))
                .frame(width: 36, height: 44)
        }
        .buttonStyle(.borderless)
        .foregroundStyle(disabled ? HandyColor.textSecondary.opacity(0.4) : tint)
        .disabled(disabled)
        .accessibilityLabel(label)
    }

    // MARK: - Result

    private func result(_ url: URL) -> some View {
        VStack(spacing: HandySpacing.s12) {
            Label("\(L("New PDF ready")) — \(resultPages) \(resultPages == 1 ? L("page") : L("pages"))",
                  systemImage: "checkmark.circle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.success)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let d = try? Data(contentsOf: url) { PDFFactsRows(data: d, source: sourceData).frame(maxWidth: .infinity, alignment: .leading) }
            if let img = resultPreview {
                Image(uiImage: img).resizable().scaledToFit()
                    .frame(maxWidth: .infinity, maxHeight: 340)
                    .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                    .accessibilityLabel(L("Preview of the first page"))
            }
            KeepShare(url, tool: "Organize PDF pages")
            Button(L("Keep editing")) { resultURL = nil; resultPreview = nil }.textButton().font(HandyFont.caption)
        }
    }

    // MARK: - Actions

    private func load(_ url: URL) {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url), let imgs = PageImages(data, maxWidth: 240, keep: 400) else { errorText = PDFOpen.problem(try? Data(contentsOf: url)); return }
        sourceData = data; thumbs = imgs; items = PDFPages.items(pageCount: imgs.count)
        fileName = url.deletingPathExtension().lastPathComponent
        resultURL = nil; resultPreview = nil; errorText = nil
    }

    private func loadSample() {
        let a = SampleAssets.document()
        var opts = DocEngine.PDFOptions(); opts.searchable = false
        guard let data = DocEngine.pdf(images: [a, a, a], ocr: [nil, nil, nil], options: opts) else { return }
        sourceData = data; thumbs = PageImages(images: [a, a, a]); items = PDFPages.items(pageCount: 3); fileName = "Sample"
    }

    private func reset() {
        sourceData = nil; thumbs = PageImages(images: []); items = []; resultURL = nil; resultPreview = nil; errorText = nil; splitURLs = []; note = nil; before = nil
    }

    private func run() {
        guard let data = sourceData else { return }
        working = true; errorText = nil
        let plan = items
        let name = fileName.components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "-")
        Task { @MainActor in
            let out: URL? = await Task.detached(priority: .userInitiated) {
                guard let built = PDFPages.build(data, items: plan) else { return nil }
                let url = FileManager.default.temporaryDirectory
                    .appendingPathComponent("\(name.isEmpty ? "Document" : String(name.prefix(50))) (organized).pdf")
                try? FileManager.default.removeItem(at: url)
                guard (try? built.write(to: url)) != nil else { return nil }
                return url
            }.value
            working = false
            // Preview the REAL output: reopen the saved file and show its first page as it will look.
            if let url = out, let doc = PDFDocument(url: url), doc.pageCount > 0, let first = doc.page(at: 0) {
                resultURL = url; resultPages = doc.pageCount
                resultPreview = first.thumbnail(of: CGSize(width: 900, height: 1200), for: .mediaBox)
                HandyHaptics.success()
            } else {
                errorText = "Couldn't build the PDF — try again."
            }
        }
    }
}

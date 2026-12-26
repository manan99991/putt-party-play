import SwiftUI
import PhotosUI
import PDFKit
import UniformTypeIdentifiers

/// Organize Pages — reorder, rotate and remove a PDF's pages, then save a new PDF. Pages are copied, not
/// re-rendered, so text stays sharp and selectable. The result is rendered back and previewed before you
/// Save or Share. On device.
struct PDFPagesView: View {
    @Kept("PDFPagesView.sourceData") private var sourceData: Data?
    @Kept("PDFPagesView.thumbs") private var thumbs = PageImages(images: [])        // one per SOURCE page
    @Kept("PDFPagesView.items") private var items: [PDFPages.Item] = []
    @Kept("PDFPagesView.fileName") private var fileName = "Document"
    @Kept("PDFPagesView.resultURL") private var resultURL: URL?
    @Kept("PDFPagesView.resultPreview") private var resultPreview: UIImage?
    @Kept("PDFPagesView.resultPages") private var resultPages = 0
    @Kept("PDFPagesView.working") private var working = false
    @Kept("PDFPagesView.errorText") private var errorText: String?
    @State private var showFiles = false
    @State private var adding = false
    @State private var photoPicks: [PhotosPickerItem] = []
    @State private var dropOn: UUID?
    @Kept("PDFPagesView.chosen") private var chosen: Set<String> = []
    @Kept("PDFPagesView.past") private var past: [[PDFPages.Item]] = []
    @Kept("PDFPagesView.numbers") private var numbers: PDFPages.Numbers = .none
    @Kept("PDFPagesView.every") private var every = 1
    @Kept("PDFPagesView.splitURLs") private var splitURLs: [URL] = []
    @Kept("PDFPagesView.note") private var note: String?

    var body: some View {
        ToolPage(title: "Organize Pages",
                 subtitle: "Tick pages to turn, move, copy, remove or save on their own. Add photos, blank pages or another PDF.",
                 working: working) {
            VStack(spacing: HandySpacing.s16) {
                HowTo("pdfpages", [
                    "Choose a PDF. Add another one to combine them into a single file.",
                    "Tap pages to tick them, or swipe across several. Then turn, move, copy or remove them, or save just those. Hold a page to drag it.",
                    "Make the new PDF, check the preview, then save or share. Or split it into smaller PDFs.",
                ])
                if thumbs.isEmpty { pickCard }
                else if let url = resultURL { result(url) }
                else { editor }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .keepsWork("PDFPagesView", page: "pdfpages", title: "Organize Pages", has: !thumbs.isEmpty)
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

    private var ticked: [Int] { items.indices.filter { chosen.contains(items[$0].id.uuidString) } }
    /// What the buttons work on: the ticked pages, or all of them when none is.
    private var target: [Int] { ticked.isEmpty ? Array(items.indices) : ticked }
    private var original: Bool { items == PDFPages.items(pageCount: thumbs.count) }

    private var editor: some View {
        VStack(spacing: HandySpacing.s12) {
            HStack(spacing: HandySpacing.s8) {
                Text(ticked.isEmpty ? "\(items.count) \(L("pages"))" : "\(ticked.count) \(L("ticked"))").font(HandyFont.bodyStrong)
                Spacer()
                Button(L(ticked.count == items.count ? "Tick none" : "Tick all")) { chosen = ticked.count == items.count ? [] : Set(items.map(\.id.uuidString)) }.textButton().font(HandyFont.caption).accessibilityIdentifier("pages-tick-all")
                Button { if let was = past.popLast() { items = was; note = nil } } label: { Image(systemName: "arrow.uturn.backward").frame(width: 40, height: 40) }.disabled(past.isEmpty).accessibilityLabel(L("Undo")).accessibilityIdentifier("pages-undo")
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: HandySpacing.s8), count: 3), spacing: HandySpacing.s12) {
                ForEach(Array(items.enumerated()), id: \.element.id) { pos, item in tile(pos, item) }
            }
            .swipeToSelect(items.map(\.id.uuidString), selected: $chosen, in: "pages-grid")
            Text(ticked.isEmpty ? L("Tap pages to tick them. Hold one to drag it. With none ticked, the buttons work on every page.") : L("The buttons work on the ticked pages."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading)
            actions
            if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.success).frame(maxWidth: .infinity, alignment: .leading) }
            if let e = errorText {
                SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            VStack(alignment: .leading, spacing: 6) {
                Text(L("Page numbers")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Segments("Page numbers", selection: $numbers) { ForEach(PDFPages.Numbers.allCases, id: \.rawValue) { Text(L($0.title)).tag($0) } }.accessibilityIdentifier("pages-numbers")
            }
            Button { run(items) } label: {
                Label(L("Make new PDF"), systemImage: "doc.badge.gearshape").frame(maxWidth: .infinity)
            }.primaryButton().disabled(items.isEmpty || working).accessibilityIdentifier("pages-make")
            if working { ToolProgressBar(label: "Building your PDF…") }
            if splitURLs.isEmpty {
                if items.count > 1 {
                    HStack(spacing: HandySpacing.s8) {
                        Button { split() } label: { Label(every == 1 ? L("One PDF per page") : LF("Split every %d pages", every), systemImage: "square.split.2x1").lineLimit(1).minimumScaleFactor(0.7).padding(.horizontal, HandySpacing.s8).frame(maxWidth: .infinity) }
                            .secondaryButton().disabled(working).accessibilityIdentifier("pages-split")
                        Stepper("", value: $every, in: 1...max(1, items.count - 1)).labelsHidden().accessibilityLabel(L("Pages in each PDF")).accessibilityValue("\(every)")
                    }
                }
            } else {
                Text("\(splitURLs.count) PDFs").font(HandyFont.caption).foregroundStyle(HandyColor.success)
                KeepShare(splitURLs.map(KeepItem.file), tool: "Organize PDF pages")
            }
            Button(L("Choose a different PDF")) { reset() }.textButton().font(HandyFont.caption)
        }
        .onChange(of: items) { _, _ in splitURLs = [] }
        .onChange(of: every) { _, _ in splitURLs = [] }
        .onChange(of: photoPicks) { _, picks in addPhotos(picks) }
    }

    private func tile(_ pos: Int, _ item: PDFPages.Item) -> some View {
        let key = item.id.uuidString, on = chosen.contains(key)
        return Button { if on { chosen.remove(key) } else { chosen.insert(key) }; HandyHaptics.light() } label: {
            VStack(spacing: 4) {
                ZStack(alignment: .topTrailing) {
                    Image(uiImage: thumbs[item.index]).resizable().scaledToFit().rotationEffect(.degrees(Double(item.rotation)))
                        .scaleEffect(item.rotation % 180 == 0 ? 1 : 0.76)
                        .frame(maxWidth: .infinity).frame(height: 132).background(HandyColor.surface)
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(dropOn == item.id ? HandyColor.success : on ? HandyColor.accent : HandyColor.border, lineWidth: on || dropOn == item.id ? 3 : 1))
                    Image(systemName: on ? "checkmark.circle.fill" : "circle").font(.nunito(size: 20)).foregroundStyle(on ? HandyColor.accent : HandyColor.textSecondary)
                        .background(Circle().fill(HandyColor.surface)).padding(5)
                }
                Text("\(pos + 1)").font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textPrimary)
            }
        }
        .buttonStyle(.plain).swipeCell(key, in: "pages-grid")
        .accessibilityLabel("\(L("Page")) \(pos + 1)").accessibilityAddTraits(on ? .isSelected : []).accessibilityIdentifier("page-\(pos)")
        .draggable(key)
        .dropDestination(for: String.self) { keys, _ in
            dropOn = nil
            guard let from = items.firstIndex(where: { $0.id.uuidString == keys.first }), from != pos else { return false }
            // A ticked page takes the other ticked ones along.
            let list = chosen.contains(items[from].id.uuidString) ? ticked : [from]
            keep(); items = PDFPages.moved(items, list, to: pos + (from < pos ? 1 : 0)); return true
        } isTargeted: { dropOn = $0 ? item.id : (dropOn == item.id ? nil : dropOn) }
    }

    private func keep() { past.append(items); if past.count > 60 { past.removeFirst() }; note = nil; errorText = nil }

    private var actions: some View {
        HandyFlow(spacing: HandySpacing.s8) {
            act("Rotate", "rotate.right", "pages-turn") { keep(); for i in target { items[i].rotation = PDFPages.normalized(items[i].rotation + 90) } }
            if !ticked.isEmpty {
                Menu {
                    Button(L("To the front")) { move(0) }
                    ForEach(items.indices, id: \.self) { i in Button("\(L("After page")) \(i + 1)") { move(i + 1) } }
                } label: { Label(L("Move"), systemImage: "arrow.up.and.down.and.arrow.left.and.right") }.compactButton().accessibilityIdentifier("pages-move")
                act("Copy", "plus.square.on.square", "pages-copy") {
                    keep(); let at = ticked, new = at.map { PDFPages.Item(index: items[$0].index, rotation: items[$0].rotation) }
                    items.insert(contentsOf: new, at: (at.last ?? 0) + 1); chosen = Set(new.map(\.id.uuidString))
                }
                act("Remove", "trash", "pages-remove") {
                    guard ticked.count < items.count else { errorText = "A PDF needs at least one page, so untick one."; return }
                    let n = ticked.count; keep(); items.removeAll { chosen.contains($0.id.uuidString) }; chosen = []; note = LF("%d removed. The arrow above puts them back.", n)
                }
                act("Save just these", "square.and.arrow.down", "pages-extract") { run(ticked.map { items[$0] }) }
            }
            act("Blank page", "doc", "pages-blank-add") {
                let after = ticked.last.map { $0 + 1 } ?? items.count, size = thumbs.first?.size ?? CGSize(width: 612, height: 792), wide = thumbs.isEmpty ? 612 : 612.0
                insert(PDFPages.blank(CGSize(width: wide, height: (wide * size.height / max(1, size.width)).rounded())), after: after, say: L("A blank page is in."))
            }
            TenzyPhotosPicker(selection: $photoPicks, maxSelectionCount: 30, matching: .images) { Label(L("Add photos"), systemImage: "photo.badge.plus") }.compactButton().accessibilityIdentifier("pages-photos")
            Button { adding = true; showFiles = true } label: { Label(L("Add another PDF"), systemImage: "plus.rectangle.on.rectangle") }.compactButton().accessibilityIdentifier("pages-add")
            act("Drop blank pages", "doc.badge.ellipsis", "pages-blank") {
                let rest = items.filter { !PDFPages.looksBlank(thumbs[$0.index]) }, gone = items.count - rest.count
                if rest.isEmpty { note = L("Every page looked blank, so nothing was removed.") }
                else if gone == 0 { note = L("No blank pages found.") }
                else { keep(); items = rest; note = LF("%d blank pages removed. The arrow above puts them back.", gone) }
            }
            act("Fix upside-down pages", "arrow.uturn.down", "pages-upside") { fixUpsideDown() }
            act("Reverse order", "arrow.up.arrow.down", "pages-reverse") { keep(); items.reverse() }
            if !original { act("Undo all", "arrow.counterclockwise", "pages-reset") { keep(); items = PDFPages.items(pageCount: thumbs.count); chosen = [] } }
        }.disabled(working)
    }
    private func act(_ title: String, _ icon: String, _ id: String, _ go: @escaping () -> Void) -> some View {
        Button(action: go) { Label(L(title), systemImage: icon) }.quietCompactButton().accessibilityIdentifier(id)
    }
    private func move(_ to: Int) { keep(); items = PDFPages.moved(items, ticked, to: to) }

    private func fixUpsideDown() {
        guard let data = sourceData else { return }
        let look = Array(Set(target.map { items[$0].index }))
        note = L("Checking which pages are upside down…"); working = true
        Task {
            let flips = await Task.detached(priority: .userInitiated) { () -> [Int] in
                guard let doc = PDFDocument(data: data) else { return [] }
                return look.filter { i in autoreleasepool { doc.page(at: i).map { PDFPages.looksUpsideDown(PDFSearchable.render($0, maxWidth: 1200)) } ?? false } }
            }.value
            working = false
            if !flips.isEmpty { keep() }
            for i in items.indices where flips.contains(items[i].index) { items[i].rotation = PDFPages.normalized(items[i].rotation + 180) }
            note = flips.isEmpty ? L("No upside-down pages found.") : LF("%d upside-down pages are the right way up now.", flips.count)
        }
    }

    /// New pages into the document after a place, shown at once.
    private func insert(_ extra: Data, after: Int, say: String) {
        guard let base = sourceData else { return }
        let plan = items; working = true
        Task { @MainActor in
            let made = await Task.detached(priority: .userInitiated) { () -> (Data, [PDFPages.Item], PageImages)? in
                guard let r = PDFPages.added(extra, to: base, plan: plan, after: after), let t = PageImages(r.data, maxWidth: 240, keep: 400) else { return nil }
                return (r.data, r.plan, t)
            }.value
            working = false
            guard let made else { errorText = "Couldn't add that. Your pages are as they were."; return }
            keep(); sourceData = made.0; thumbs = made.2; items = made.1; chosen = []; note = say
        }
    }
    private func addPhotos(_ picks: [PhotosPickerItem]) {
        guard !picks.isEmpty else { return }
        photoPicks = []; working = true; note = L("Adding photos…")
        let after = ticked.last.map { $0 + 1 } ?? items.count
        Task { @MainActor in
            var imgs: [UIImage] = []
            for p in picks { if let d = await p.loadData(), let i = BigPhoto.open(d, limit: BigPhoto.many) { imgs.append(i.normalizedUp()) } }
            let got = imgs, pdf = await Task.detached(priority: .userInitiated) { PDFPages.photos(got) }.value
            working = false; note = nil
            guard let pdf else { errorText = "Those photos couldn't be opened. If they're in iCloud, give it a moment and try again."; return }
            insert(pdf, after: after, say: got.count == picks.count ? LF("%d photos are in.", got.count) : LF("%1$d of %2$d photos are in. The others couldn't be opened.", got.count, picks.count))
        }
    }

    private func append(_ url: URL) {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        guard let extra = try? Data(contentsOf: url), let more = PDFDocument(data: extra), !more.isLocked, more.pageCount > 0 else { errorText = PDFOpen.problem(try? Data(contentsOf: url)); return }
        if !fileName.hasSuffix(" + more") { fileName += " + more" }
        insert(extra, after: ticked.last.map { $0 + 1 } ?? items.count, say: LF("%1$d pages from %2$@ are in.", more.pageCount, url.deletingPathExtension().lastPathComponent))
    }

    private func split() {
        guard let data = sourceData else { return }
        let plan = items, n = every, name = fileName.components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "-")
        working = true
        Task { @MainActor in
            let urls = await Task.detached(priority: .userInitiated) { PDFPages.split(data, items: plan, name: name.isEmpty ? "Document" : name, every: n) }.value
            working = false; splitURLs = urls
            if urls.isEmpty { errorText = "Couldn't split the PDF — try again." } else { HandyHaptics.success() }
        }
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
        sourceData = data; thumbs = imgs; items = PDFPages.items(pageCount: imgs.count); chosen = []; past = []; note = nil; splitURLs = []; every = 1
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
        sourceData = nil; thumbs = PageImages(images: []); items = []; resultURL = nil; resultPreview = nil; errorText = nil; splitURLs = []; note = nil; chosen = []; past = []
    }

    private func run(_ plan: [PDFPages.Item]) {
        guard let data = sourceData else { return }
        working = true; errorText = nil
        let how = numbers
        let name = fileName.components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "-")
        Task { @MainActor in
            let out: URL? = await Task.detached(priority: .userInitiated) {
                guard let pages = PDFPages.build(data, items: plan), let built = PDFPages.numbered(pages, how), PDFDocument(data: built)?.pageCount == plan.count else { return nil }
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

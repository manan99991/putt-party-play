import SwiftUI
import UniformTypeIdentifiers

/// Convert a PDF — turn it into one image per page (JPEG or PNG), or pull its text out into a plain
/// .txt. The text path reuses the embedded text layer when the PDF has one and falls back to OCR for a
/// scanned PDF, so even a photographed document yields real, selectable text. You preview the page (or
/// the extracted text) before you ever Save or Share, and everything lands in the share sheet. On device.
struct PDFConvertView: View {
    enum Mode: String, CaseIterable, Hashable { case images, text
        var title: String { self == .images ? "Images" : "Text" } }

    @Kept("PDFConvertView.sourceData") private var sourceData: Data?
    @Kept("PDFConvertView.pages") private var pages = PageImages(images: [])
    @Kept("PDFConvertView.fileName") private var fileName = "Document"
    @Kept("PDFConvertView.mode") private var mode: Mode = .images
    @Kept("PDFConvertView.asPNG") private var asPNG = false
    @Kept("PDFConvertView.page") private var page = 0
    @Kept("PDFConvertView.imageURLs") private var imageURLs: [URL] = []
    @Kept("PDFConvertView.textURL") private var textURL: URL?
    @Kept("PDFConvertView.extractedText") private var extractedText = ""
    @Kept("PDFConvertView.working") private var working = false
    @Kept("PDFConvertView.runTask") private var runTask: Task<Void, Never>?
    @Kept("PDFConvertView.progress") private var progress = 0.0
    @Kept("PDFConvertView.errorText") private var errorText: String?
    @State private var showFiles = false
    @Kept("PDFConvertView.allPages") private var allPages = true
    @Kept("PDFConvertView.fromPage") private var fromPage = 1
    @Kept("PDFConvertView.toPage") private var toPage = 1
    @Kept("PDFConvertView.width") private var width: CGFloat = 1600
    @Kept("PDFConvertView.savedNote") private var savedNote: String?
    @Kept("PDFConvertView.tableRows") private var tableRows: [[String]] = []
    @Kept("PDFConvertView.tableNote") private var tableNote: String?

    var body: some View {
        ToolPage(title: "Convert PDF",
                 subtitle: "Turn a PDF into pictures — all pages or just the ones you need, sized for email, sharing or print — or pull its text out. On your phone.",
                 working: working) {
            VStack(spacing: HandySpacing.s16) {
                HowTo("pdfconvert", [
                    "Choose a PDF — from Files, Mail or Downloads.",
                    "Images: pick all pages or a range, and the size (email, sharing or print). Save straight to Photos.",
                    "Text: pulls the words out — even from a scan — to copy or save as a .txt.",
                ])
                if pages.isEmpty {
                    pickCard
                } else {
                    editor
                }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .keepsWork("PDFConvertView", page: "pdfconvert", title: "Convert", has: !pages.isEmpty)
        .toolFiles(isPresented: $showFiles, accepts: [.pdf]) { load($0) }
        .onChange(of: mode) { _, _ in clearResults() }
        .onAppear { if Launch.sample, pages.isEmpty { loadSample() } }
        .handoff("pdfconvert") { p in if let u = ToolHandoff.fileURL(p) { load(u) } }
    }

    // MARK: - Pick

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Image(systemName: "doc.on.doc").font(.nunito(size: 44)).foregroundStyle(HandyColor.accent)
            Text(L("Choose a PDF, then turn it into images or text."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            Button { showFiles = true } label: {
                Label(L("Choose a PDF"), systemImage: "folder").frame(maxWidth: .infinity)
            }.primaryButton()
            PickAnyFileButton(accepts: [.pdf]) { load($0) }
            if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger).multilineTextAlignment(.center) }
        }
        .cardStyle(padding: HandySpacing.s16)
    }

    // MARK: - Editor

    private var editor: some View {
        VStack(spacing: HandySpacing.s12) {
            Segments("", selection: $mode) {
                ForEach(Mode.allCases, id: \.self) { Text(L($0.title)).tag($0) }
            }
            .accessibilityIdentifier("convert-mode")

            if pages.count > 1 { pager }
            preview

            if mode == .images {
                imageOptions
                Toggle(L("PNG (lossless, larger)"), isOn: $asPNG).tint(HandyColor.accent).font(HandyFont.body)
            }

            if let e = errorText {
                Text(L(e)).font(HandyFont.caption).foregroundStyle(HandyColor.danger)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }

            if mode == .images && !imageURLs.isEmpty {
                resultImages.accessibilityElement(children: .contain).accessibilityIdentifier("convert-result")
            } else if mode == .text && !extractedText.isEmpty {
                resultText
            } else {
                Button { run() } label: {
                    Label(mode == .images ? L("Convert to images") : L("Extract text"),
                          systemImage: "arrow.right.doc.on.clipboard").frame(maxWidth: .infinity)
                }.primaryButton().disabled(working).accessibilityIdentifier("convert-run")
            }

            if working { ToolProgressBar(value: progress > 0 ? progress : nil, label: mode == .images ? "Rendering pages…" : "Reading the text…"); StopJob { stop() } }

            Button(L("Choose a different PDF")) { reset() }.textButton().font(HandyFont.caption)
        }
    }

    private var imageOptions: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if pages.count > 1 {
                HandyFlow(spacing: HandySpacing.s8) {
                    HChip(text: L("All pages"), selected: allPages) { allPages = true; imageURLs = [] }
                    HChip(text: L("This page"), selected: !allPages && fromPage == page + 1 && toPage == page + 1) { allPages = false; fromPage = page + 1; toPage = page + 1; imageURLs = [] }
                    HChip(text: L("Choose pages"), selected: !allPages && !(fromPage == page + 1 && toPage == page + 1)) { allPages = false; fromPage = 1; toPage = pages.count; imageURLs = [] }
                }
                if !allPages {
                    Stepper("\(L("From page")) \(fromPage)", value: $fromPage, in: 1...pages.count).font(HandyFont.caption)
                    Stepper("\(L("To page")) \(toPage)", value: $toPage, in: 1...pages.count).font(HandyFont.caption)
                }
            }
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(DocEngine.imageSizes, id: \.width) { sz in
                    HChip(text: L(sz.label), selected: width == sz.width) { width = sz.width; imageURLs = [] }
                }
            }
        }
        .onChange(of: fromPage) { _, _ in imageURLs = [] }
        .onChange(of: toPage) { _, _ in imageURLs = [] }
    }

    private var pager: some View {
        HStack(spacing: HandySpacing.s16) {
            Button { if page > 0 { page -= 1 } } label: { Image(systemName: "chevron.left") }.disabled(page == 0)
            Text("\(L("Page")) \(page + 1) / \(pages.count)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Button { if page < pages.count - 1 { page += 1 } } label: { Image(systemName: "chevron.right") }.disabled(page == pages.count - 1)
        }
    }

    private var preview: some View {
        Image(uiImage: pages[min(page, pages.count - 1)])
            .resizable().scaledToFit()
            .frame(maxWidth: .infinity, maxHeight: 340)
            .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
    }

    // MARK: - Results

    private var resultImages: some View {
        VStack(spacing: HandySpacing.s8) {
            Label(L("\(imageURLs.count) image\(imageURLs.count == 1 ? "" : "s") ready — \(asPNG ? "PNG" : "JPEG")"),
                  systemImage: "checkmark.circle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.success)
                .frame(maxWidth: .infinity, alignment: .leading)
            KeepShare(imageURLs.map(KeepItem.file), tool: "Convert a PDF")
            Button(L("Convert again")) { imageURLs = [] }.textButton().font(HandyFont.caption)
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    private var resultText: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L("Text extracted — preview below, then save or share."), systemImage: "checkmark.circle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.success)
            ScrollView {
                Text(extractedText).font(HandyFont.body).textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(maxHeight: 220)
            .padding(HandySpacing.s12)
            .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            Text("\(extractedText.split { $0.isWhitespace || $0.isNewline }.count) \(L("words"))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Button { Copier.copy(extractedText, note: "Text copied") } label: { Label(L("Copy all the text"), systemImage: "doc.on.doc").frame(maxWidth: .infinity) }
                .secondaryButton()
            if let url = textURL {
                KeepShare(url, tool: "Convert a PDF")
            }
            Button {
                let imgs = pages, picked = DocEngine.pageIndexes(all: allPages, current: page, from: fromPage, to: toPage, count: pages.count)
                tableNote = "Reading the tables…"
                Task {
                    let rows = await Task.detached(priority: .userInitiated) { PDFTables.rows(imgs, pages: picked) }.value
                    tableRows = rows
                    tableNote = rows.count < 2 ? "No table found on these pages." : "\(rows.count) rows × \(rows.map(\.count).max() ?? 0) columns — numbers kept as numbers."
                }
            } label: { Label(L("Tables as a spreadsheet (Excel)"), systemImage: "tablecells").frame(maxWidth: .infinity) }.secondaryButton()
                .accessibilityIdentifier("convert-tables")
            if let tableNote { Text(L(tableNote)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            if tableRows.count >= 2 {
                ShareButton(item: XLSXFile(rows: tableRows, sheetName: "Tables", fileName: fileName, marked: TableGrid.missed(tableRows))) {
                    Label(L("Open in Numbers or Excel"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity)
                }.primaryButton()
            }
            Button(L("Extract again")) { extractedText = ""; textURL = nil }.textButton().font(HandyFont.caption)
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    // MARK: - Actions

    private func load(_ url: URL) {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url), let imgs = PageImages(data) else { errorText = PDFOpen.problem(try? Data(contentsOf: url)); return }
        sourceData = data; pages = imgs; page = 0; allPages = true; fromPage = 1; toPage = imgs.count
        fileName = url.deletingPathExtension().lastPathComponent
        clearResults()
    }

    private func loadSample() {
        let doc = SampleAssets.document()
        var opts = DocEngine.PDFOptions(); opts.searchable = true
        guard let data = DocEngine.pdf(images: [doc], ocr: [DocEngine.recognize(doc)], options: opts) else { return }
        sourceData = data; pages = PageImages(images: [doc]); page = 0; fileName = "Sample"
        clearResults()
    }

    private func reset() {
        sourceData = nil; pages = PageImages(images: []); page = 0; clearResults()
    }

    private func clearResults() {
        imageURLs = []; extractedText = ""; textURL = nil; errorText = nil; savedNote = nil
    }

    /// Stop: the page is free at once and what was picked stays; the stopped job's result is nobody's.
    private func stop() { runTask?.cancel(); runTask = nil; working = false; progress = 0; HandyHaptics.light() }

    private func run() {
        guard let data = sourceData else { return }
        working = true; errorText = nil; progress = 0
        let png = asPNG, name = safeName(fileName), m = mode, w = width
        let picked = DocEngine.pageIndexes(all: allPages, current: page, from: fromPage, to: toPage, count: pages.count)
        let tell: @Sendable (Double) -> Void = { p in Task { @MainActor in progress = p } }
        runTask = Task.detached(priority: .userInitiated) {
            if m == .images {
                let datas = DocEngine.pdfToImages(data, png: png, maxWidth: w, only: picked, progress: tell)
                var urls: [URL] = []
                let home = ResultFile.spot("pages").deletingLastPathComponent()
                for (i, d) in datas.enumerated() {
                    let url = home.appendingPathComponent("\(name)-\((picked.indices.contains(i) ? picked[i] : i) + 1).\(png ? "png" : "jpg")")
                    if (try? d.write(to: url)) != nil { urls.append(url) }
                }
                let out = urls
                await MainActor.run {
                    if Task.isCancelled { return }
                    working = false
                    if out.isEmpty { errorText = "Couldn't render the pages." }
                    else { imageURLs = out; HandyHaptics.success() }
                }
            } else {
                let text = DocEngine.pdfText(data, progress: tell)
                var url: URL?
                if !text.isEmpty {
                    let u = ResultFile.spot("\(name).txt")
                    if (try? Data(text.utf8).write(to: u)) != nil { url = u }
                }
                let outText = text, outURL = url
                await MainActor.run {
                    if Task.isCancelled { return }
                    working = false
                    if outText.isEmpty { errorText = "No readable text found in this PDF." }
                    else { extractedText = outText; textURL = outURL; HandyHaptics.success() }
                }
            }
        }
    }

    /// Keep the shared filename to safe characters so the temp file writes and the share sheet shows a
    /// sensible name.
    private func safeName(_ raw: String) -> String {
        let trimmed = raw.components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "-")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? "Document" : String(trimmed.prefix(60))
    }
}


/// Tables on PDF pages as spreadsheet rows: each page read by position so columns stay columns, then only the rows
/// that have two or more filled cells kept. (Pulled out of the screen so a test can run it on a real table.)
enum PDFTables {
    static func rows<P: RandomAccessCollection>(_ pages: P, pages picked: [Int]) -> [[String]] where P.Element == UIImage, P.Index == Int {
        var all: [[String]] = []
        for i in picked where pages.indices.contains(i) {
            all += DataGrab.tableRows(ChainText.documentText(DocEngine.recognize(pages[i]), on: pages[i])).rows.filter { $0.filter { !$0.isEmpty }.count >= 2 }
        }
        return all
    }
}

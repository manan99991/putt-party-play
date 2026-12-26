import SwiftUI
import PDFKit
import UniformTypeIdentifiers

/// Annotate a PDF: highlight, underline or strike out words, draw, point with an arrow, frame something or type a note, in the colour and
/// thickness you pick. The marks go into the page for good and the page itself stays as sharp as it was, words, links and all. Pinch to come closer.
/// You see the finished file before you Save or Share. On device.
struct PDFAnnotateView: View {
    enum Mode: Int, CaseIterable { case highlight, underline, strike, draw, arrow, box, note
        var title: String { ["Highlight", "Underline", "Strike out", "Draw", "Arrow", "Box", "Words"][rawValue] }
        var tip: String { ["Drag along the words to highlight them.", "Drag along the words to underline them.", "Drag along the words to strike them out.", "Draw with your finger.",
                           "Drag to where the arrow should point.", "Drag a frame around something.", "Tap the page where your words should start."][rawValue] }
        var onWords: Bool { self == .highlight || self == .underline || self == .strike }
    }

    @Kept("PDFAnnotateView.sourceData") private var sourceData: Data?
    @Kept("PDFAnnotateView.pages") private var pages = PageImages(images: [])
    @Kept("PDFAnnotateView.errorText") private var errorText: String?
    @Kept("PDFAnnotateView.fileName") private var fileName = "Document"
    @Kept("PDFAnnotateView.marksByPage") private var marksByPage: [Int: [DocEngine.Annotation]] = [:]
    /// Marks taken back on each page, newest last, so Redo can put them on again.
    @Kept("PDFAnnotateView.undone") private var undone: [Int: [[DocEngine.Annotation]]] = [:]
    @Kept("PDFAnnotateView.before") private var before: [Int: [[DocEngine.Annotation]]] = [:]
    @Kept("PDFAnnotateView.page") private var page = 0
    @Kept("PDFAnnotateView.mode") private var mode: Mode = .highlight
    @Kept("PDFAnnotateView.color") private var color: Color = .yellow
    @Kept("PDFAnnotateView.size") private var size = 1           // 0 thin, 1 middle, 2 thick
    @Kept("PDFAnnotateView.lines") private var lines: [Int: [DocEngine.OCRLine]] = [:]
    @State private var from: CGPoint?
    @State private var to: CGPoint?
    @State private var drawingPts: [CGPoint] = []
    @State private var noteAt: CGPoint?
    @State private var noteText = ""
    @Kept("PDFAnnotateView.result") private var result: Data?
    @Kept("PDFAnnotateView.resultPages") private var resultPages = PageImages(images: [])
    @Kept("PDFAnnotateView.working") private var working = false
    @Kept("PDFAnnotateView.runTask") private var runTask: Task<Void, Never>?
    @Kept("PDFAnnotateView.progress") private var progress = 0.0
    @State private var showFiles = false
    @Kept("PDFAnnotateView.highlights") private var highlights: [(page: Int, text: String)] = []

    private let palette: [(String, Color)] = [
        ("Yellow", .yellow), ("Green", .green), ("Pink", .pink), ("Blue", .blue), ("Red", .red), ("Black", .black)
    ]

    private var markCount: Int { marksByPage.values.reduce(0) { $0 + $1.count } }
    private var thisPageMarks: [DocEngine.Annotation] { marksByPage[page] ?? [] }
    private var pen: CGFloat { [0.003, 0.0065, 0.013][size] }
    private var letters: CGFloat { [0.018, 0.026, 0.04][size] }

    var body: some View {
        ToolPage(title: "Annotate PDF",
                 subtitle: "Mark words, draw, point or write on the page. It stays as sharp as it was.",
                 footer: pages.isEmpty || result != nil ? nil : AnyView(finish), working: working) {
            VStack(spacing: HandySpacing.s16) {
                if pages.isEmpty {
                    pickCard
                } else if let out = result {
                    resultView(out)
                } else {
                    editor
                }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .keepsWork("PDFAnnotateView", page: "pdfannotate", title: "Annotate", has: !pages.isEmpty)
        .toolFiles(isPresented: $showFiles, accepts: [.pdf]) { load($0) }
        .onAppear { if Launch.sample, pages.isEmpty { loadSample() } }
        .handoff("pdfannotate") { p in if let u = ToolHandoff.fileURL(p) { load(u) } }
        .alert(L("Your words"), isPresented: Binding(get: { noteAt != nil }, set: { if !$0 { noteAt = nil } })) {
            TextField(L("Type here"), text: $noteText).accessibilityIdentifier("annotate-note")
            Button(L("Cancel"), role: .cancel) { noteText = "" }
            Button(L("Add")) {
                let t = noteText.trimmingCharacters(in: .whitespacesAndNewlines)
                if let at = noteAt, !t.isEmpty { add([.init(kind: .note(t, at: at, size: letters), color: UIColor(ink))]) }
                noteText = ""
            }
        }
    }

    /// Always in reach: a finger on the page draws, so the page can't be scrolled by it to get to a button below.
    private var finish: some View {
        VStack(spacing: HandySpacing.s8) {
            if working { ToolProgressBar(value: progress > 0 ? progress : nil, label: "Putting your marks in…"); StopJob { stop() } }
            else {
                Button { runAnnotate() } label: {
                    Label(L("Apply & preview"), systemImage: "eye.fill").frame(maxWidth: .infinity)
                }.primaryButton().disabled(markCount == 0).accessibilityIdentifier("annotate-run")
            }
        }.padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s8).background(.ultraThinMaterial)
    }

    // MARK: - Pick

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Image(systemName: "highlighter").font(.nunito(size: 44)).foregroundStyle(HandyColor.accent)
            Text(L("Choose a PDF, then mark words, draw or write on the page."))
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
        VStack(spacing: HandySpacing.s8) {
            HandyFlow(spacing: 6) { ForEach(Mode.allCases, id: \.rawValue) { m in HChip(text: m.title, selected: mode == m) { mode = m }.accessibilityIdentifier("annotate-\(m)") } }
            colorRow
            if pages.count > 1 { pager }
            canvas
            Text(L(mode.tip) + " " + L("Pinch with two fingers to come closer."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            HStack(spacing: HandySpacing.s12) {
                Button { undo() } label: { Image(systemName: "arrow.uturn.backward").frame(width: 40, height: 40) }.disabled((before[page] ?? []).isEmpty).accessibilityLabel(L("Undo")).accessibilityIdentifier("annotate-undo")
                Button { redo() } label: { Image(systemName: "arrow.uturn.forward").frame(width: 40, height: 40) }.disabled((undone[page] ?? []).isEmpty).accessibilityLabel(L("Redo"))
                if !thisPageMarks.isEmpty { Button(L("Clear this page")) { change([]) }.textButton().font(HandyFont.caption) }
                Spacer()
                Text(markCount == 1 ? L("1 mark") : "\(markCount) " + L("marks"))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger).frame(maxWidth: .infinity, alignment: .leading) }
        }
        .task(id: page) { await readLines() }
    }

    /// Yellow words can't be read: a note or a line in yellow is written in a darker one.
    private var ink: Color { mode == .note && color == .yellow ? Color(red: 0.72, green: 0.5, blue: 0) : color }

    private var colorRow: some View {
        HStack(spacing: HandySpacing.s12) {
            ForEach(palette, id: \.0) { name, c in
                Button { color = c } label: {
                    Circle().fill(c).frame(width: 26, height: 26)
                        .overlay(Circle().stroke(color == c ? HandyColor.accent : HandyColor.border, lineWidth: color == c ? 3 : 1).padding(-3))
                        .frame(width: 32, height: 40)
                }.buttonStyle(.plain).accessibilityLabel(L(name)).accessibilityAddTraits(color == c ? .isSelected : [])
            }
            Spacer(minLength: 0)
            if !mode.onWords {
                ForEach(0..<3, id: \.self) { n in
                    Button { size = n } label: {
                        Circle().fill(size == n ? HandyColor.accent : HandyColor.textSecondary).frame(width: 6 + CGFloat(n) * 5, height: 6 + CGFloat(n) * 5).frame(width: 26, height: 40)
                    }.buttonStyle(.plain).accessibilityLabel(L(["Thin", "Middle", "Thick"][n])).accessibilityAddTraits(size == n ? .isSelected : [])
                }
            }
        }
    }

    private var pager: some View {
        HStack(spacing: HandySpacing.s16) {
            Button { if page > 0 { page -= 1 } } label: { Image(systemName: "chevron.left").frame(width: 44, height: 40) }.disabled(page == 0).accessibilityLabel(L("Previous page"))
            Text("\(L("Page")) \(page + 1) / \(pages.count)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Button { if page < pages.count - 1 { page += 1 } } label: { Image(systemName: "chevron.right").frame(width: 44, height: 40) }.disabled(page == pages.count - 1).accessibilityLabel(L("Next page"))
        }
    }

    private var canvas: some View {
        let img = pages[page]
        return ZoomPage(page: page) {
            GeometryReader { geo in
                let fit = fitRect(image: img.size, in: geo.size)
                ZStack(alignment: .topLeading) {
                    Image(uiImage: img).resizable().scaledToFit().frame(width: geo.size.width, height: geo.size.height)
                    MarksView(marks: DocEngine.with(live, on: thisPageMarks)).frame(width: fit.width, height: fit.height).offset(x: fit.minX, y: fit.minY).allowsHitTesting(false)
                }
                .contentShape(Rectangle())
                .onTapGesture { p in tapped(norm(p, fit)) }
                .gesture(DragGesture(minimumDistance: 3)
                    .onChanged { v in
                        if mode == .draw { drawingPts.append(norm(v.location, fit)) } else if mode != .note { from = norm(v.startLocation, fit); to = norm(v.location, fit) }
                    }
                    .onEnded { v in
                        if mode == .note { return }
                        if mode != .draw { from = norm(v.startLocation, fit); to = norm(v.location, fit) }
                        add(live); from = nil; to = nil; drawingPts = []
                    })
            }
        }
        .frame(height: PageRoom.height(img))
        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        .accessibilityElement(children: .contain).accessibilityIdentifier("annotate-page")
    }

    /// What the finger is making right now, exactly as it will be kept.
    private var live: [DocEngine.Annotation] {
        let c = UIColor(color)
        if mode == .draw { return drawingPts.count > 1 ? [.init(kind: .stroke(points: drawingPts, width: pen), color: c)] : [] }
        guard let a = from, let b = to else { return [] }
        let r = CGRect(x: min(a.x, b.x), y: min(a.y, b.y), width: abs(a.x - b.x), height: abs(a.y - b.y))
        switch mode {
        case .highlight: return DocEngine.onLines(from: a, to: b, lines: lines[page] ?? []).map { .init(kind: .highlight($0), color: c) }
        case .underline: return DocEngine.onLines(from: a, to: b, lines: lines[page] ?? []).map { .init(kind: .underline($0), color: c) }
        case .strike: return DocEngine.onLines(from: a, to: b, lines: lines[page] ?? []).map { .init(kind: .strike($0), color: c) }
        case .arrow: return hypot(r.width, r.height) > 0.02 ? [.init(kind: .arrow(from: a, to: b, width: pen), color: c)] : []
        case .box: return r.width > 0.01 && r.height > 0.008 ? [.init(kind: .box(r, width: pen), color: c)] : []
        case .draw, .note: return []
        }
    }

    private func tapped(_ p: CGPoint) {
        // On a mark: take it off. (Undo puts it back.)
        if let i = thisPageMarks.lastIndex(where: { $0.near(p) }) { var m = thisPageMarks; m.remove(at: i); change(m); HandyHaptics.light() }
        else if mode == .note { noteText = ""; noteAt = p }
    }

    // MARK: - Result

    private func resultView(_ out: Data) -> some View {
        VStack(spacing: HandySpacing.s12) {
            Label(L("Your marks are in the page. It is as sharp as before, and its words can still be found and copied."), systemImage: "checkmark.circle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.success).fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
            if pages.count > 1 { pager }
            // The finished file's own page, not a drawing of it.
            let shown = resultPages.indices.contains(page) ? resultPages[page] : pages[page]
            ZoomPage(page: page) { Image(uiImage: shown).resizable().scaledToFit().frame(maxWidth: .infinity, maxHeight: .infinity) }
                .frame(height: PageRoom.height(shown))
                .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            KeepShare([.data(out, name: "\(fileName) (\(L("marked")))", ext: "pdf")], tool: "Annotate a PDF")
            if !highlights.isEmpty {
                let summary = highlights.map { "p.\($0.page) — \($0.text)" }.joined(separator: "\n")
                VStack(alignment: .leading, spacing: 6) {
                    Label("\(L("What you highlighted")) (\(highlights.count))", systemImage: "highlighter").font(HandyFont.bodyStrong)
                    ForEach(Array(highlights.enumerated()), id: \.offset) { _, h in
                        HStack(alignment: .top, spacing: 6) {
                            Text("p.\(h.page)").font(HandyFont.micro.weight(.semibold)).foregroundStyle(HandyColor.textSecondary).frame(width: 30, alignment: .leading)
                            Text(h.text).font(HandyFont.caption).fixedSize(horizontal: false, vertical: true)
                        }
                    }
                    HStack {
                        ShareButton(item: "\(L("Highlights from")) \(fileName)\n\n" + summary) { Label(L("Send to Notes or share"), systemImage: "note.text") }.compactButton()
                        Button { Copier.copy(summary) } label: { Label(L("Copy"), systemImage: "doc.on.doc") }.compactButton()
                    }
                }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
            }
            Button(L("Edit the marks")) { result = nil }.textButton()
        }
    }

    // MARK: - Actions

    private func load(_ url: URL) {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url), let imgs = PageImages(data, maxWidth: 2000) else { errorText = PDFOpen.problem(try? Data(contentsOf: url)); return }
        start(data, imgs, url.deletingPathExtension().lastPathComponent)
    }
    private func start(_ data: Data, _ imgs: PageImages, _ name: String) {
        errorText = nil; sourceData = data; pages = imgs; marksByPage = [:]; before = [:]; undone = [:]; lines = [:]; page = 0; result = nil; highlights = []; fileName = name
    }

    private func loadSample() {
        let doc = SampleAssets.document()
        var opts = DocEngine.PDFOptions(); opts.searchable = false
        guard let data = DocEngine.pdf(images: [doc], ocr: [nil], options: opts) else { return }
        start(data, PageImages(images: [doc]), "Sample")
    }

    /// Where the lines of writing are on the page in front, so a highlight sits right on them.
    private func readLines() async {
        let i = page
        guard lines[i] == nil, let data = sourceData else { return }
        let img = pages[i]
        let found = await Task.detached(priority: .userInitiated) { () -> [DocEngine.OCRLine] in
            if let p = Guarded.pdf(data: data)?.page(at: i), PDFSearchable.letters(p) >= 20 { return SizeTarget.lines(p) }
            return DocEngine.recognize(img)
        }.value
        if sourceData == data { lines[i] = found }
    }

    private func add(_ new: [DocEngine.Annotation]) { if !new.isEmpty { change(DocEngine.with(new, on: thisPageMarks)) } }
    private func change(_ marks: [DocEngine.Annotation]) { before[page, default: []].append(thisPageMarks); undone[page] = []; marksByPage[page] = marks }
    private func undo() { guard let last = before[page]?.popLast() else { return }; undone[page, default: []].append(thisPageMarks); marksByPage[page] = last }
    private func redo() { guard let next = undone[page]?.popLast() else { return }; before[page, default: []].append(thisPageMarks); marksByPage[page] = next }

    /// Stop: the page is free at once and the marks stay; the stopped job's result is nobody's.
    private func stop() { runTask?.cancel(); runTask = nil; working = false; progress = 0; HandyHaptics.light() }

    private func runAnnotate() {
        guard let data = sourceData, markCount > 0, !working else { return }
        let marks = (0..<pages.count).map { marksByPage[$0] ?? [] }, imgs = pages, known = lines
        working = true; progress = 0; errorText = nil
        let tell: @Sendable (Double) -> Void = { p in Task { @MainActor in progress = p } }
        runTask = Task { @MainActor in
            let out: Data? = await offMain { DocEngine.annotate(data, marks: marks, progress: tell) }
            if Task.isCancelled { return }
            working = false
            guard let out, let made = PageImages(out, maxWidth: 2000), made.count == imgs.count else { errorText = "Couldn't put the marks in. Your marks are still here, so try again."; return }
            resultPages = made; result = out; HandyHaptics.success()
            highlights = await offMain { Self.highlightedLines(pages: imgs, marks: marks, known: known) }
        }
    }

    /// The words under each highlight, page by page, in reading order — the summary of what you marked.
    nonisolated static func highlightedLines(pages: PageImages, marks: [[DocEngine.Annotation]], known: [Int: [DocEngine.OCRLine]] = [:]) -> [(page: Int, text: String)] {
        var out: [(Int, String)] = []
        for i in pages.indices where i < marks.count {
            let rects = marks[i].compactMap { m -> CGRect? in if case .highlight(let r) = m.kind { return r } else { return nil } }
            guard !rects.isEmpty else { continue }
            let lines = (known[i] ?? DocEngine.recognize(pages[i])).sorted { $0.box.minY < $1.box.minY }
            for l in lines {
                // Part of a line highlighted: those words only, as near as the letters' places allow.
                guard let r = rects.first(where: { $0.intersects(l.box) && $0.intersection(l.box).height > l.box.height * 0.5 && $0.intersection(l.box).width > l.box.width * 0.04 }) else { continue }
                out.append((i + 1, piece(l, r)))
            }
        }
        return out
    }
    nonisolated static func piece(_ l: DocEngine.OCRLine, _ r: CGRect) -> String {
        let a = (r.minX - l.box.minX) / max(l.box.width, 0.0001), b = (r.maxX - l.box.minX) / max(l.box.width, 0.0001)
        if a <= 0.03, b >= 0.97 { return l.text }
        let n = Double(max(1, l.text.count)); var at = 0.0, out: [String] = []
        for w in l.text.split(separator: " ", omittingEmptySubsequences: false) {
            let mid = (at + Double(w.count) / 2) / n
            if mid >= a, mid <= b, !w.isEmpty { out.append(String(w)) }
            at += Double(w.count + 1)
        }
        return out.isEmpty ? l.text : out.joined(separator: " ")
    }

    private func fitRect(image: CGSize, in c: CGSize) -> CGRect {
        let s = min(c.width / max(1, image.width), c.height / max(1, image.height)), w = image.width * s, h = image.height * s
        return CGRect(x: (c.width - w) / 2, y: (c.height - h) / 2, width: w, height: h)
    }
    private func norm(_ p: CGPoint, _ fit: CGRect) -> CGPoint {
        CGPoint(x: min(max((p.x - fit.minX) / max(1, fit.width), 0), 1), y: min(max((p.y - fit.minY) / max(1, fit.height), 0), 1))
    }
}

/// Marks as the file will have them: the very same drawing.
struct MarksView: View {
    let marks: [DocEngine.Annotation]
    var body: some View {
        Canvas { c, size in c.withCGContext { cg in for m in marks { DocEngine.paint(m, in: size, context: cg) } } }.blendMode(.multiply)
    }
}

extension DocEngine.Annotation {
    /// Close enough to a finger's tap to mean this mark.
    func near(_ p: CGPoint) -> Bool {
        func seg(_ a: CGPoint, _ b: CGPoint) -> Bool {
            let d = CGPoint(x: b.x - a.x, y: b.y - a.y), l = d.x * d.x + d.y * d.y
            let t = l == 0 ? 0 : min(1, max(0, ((p.x - a.x) * d.x + (p.y - a.y) * d.y) / l))
            return hypot(p.x - a.x - d.x * t, p.y - a.y - d.y * t) < 0.02
        }
        switch kind {
        case .highlight(let r), .underline(let r), .strike(let r): return r.insetBy(dx: -0.01, dy: -0.006).contains(p)
        case .stroke(let pts, _): return zip(pts, pts.dropFirst()).contains { seg($0, $1) }
        case .arrow(let a, let b, _): return seg(a, b)
        case .box(let r, _):
            let c = [CGPoint(x: r.minX, y: r.minY), CGPoint(x: r.maxX, y: r.minY), CGPoint(x: r.maxX, y: r.maxY), CGPoint(x: r.minX, y: r.maxY)]
            return (0..<4).contains { seg(c[$0], c[($0 + 1) % 4]) }
        case .note(let t, let at, let s): return CGRect(x: at.x - 0.01, y: at.y - 0.01, width: max(0.06, CGFloat(t.count) * s * 0.55), height: s * 1.6).contains(p)
        }
    }
}

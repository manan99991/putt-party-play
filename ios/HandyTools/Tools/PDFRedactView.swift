import SwiftUI
import UniformTypeIdentifiers

/// Redact a PDF — drag a box over anything to hide (names, numbers, a signature) and Tenzy bakes an
/// opaque block into the page and rebuilds the file, so the hidden text and images are genuinely gone:
/// no selectable layer under a black box, which is how "redacted" PDFs leak. You preview the flattened
/// result — the same solid blocks that go into the file — before you ever Save or Share. On device.
struct PDFRedactView: View {
    @Kept("PDFRedactView.sourceData") private var sourceData: Data?
    @Kept("PDFRedactView.pages") private var pages = PageImages(images: [])
    @Kept("PDFRedactView.errorText") private var errorText: String?
    @Kept("PDFRedactView.fileName") private var fileName = "Document"
    @Kept("PDFRedactView.boxesByPage") private var boxesByPage: [Int: [CGRect]] = [:]   // normalized top-left rects, per page index
    @Kept("PDFRedactView.page") private var page = 0
    @State private var drawing: CGRect?
    @Kept("PDFRedactView.result") private var result: Data?
    @Kept("PDFRedactView.working") private var working = false
    @State private var showFiles = false
    @Kept("PDFRedactView.finding") private var finding = false
    @Kept("PDFRedactView.foundNote") private var foundNote: String?
    @Kept("PDFRedactView.verdict") private var verdict: PDFRedactor.Verdict?
    @Kept("PDFRedactView.resultPages") private var resultPages = PageImages(images: [])
    @Kept("PDFRedactView.runTask") private var runTask: Task<Void, Never>?
    @Kept("PDFRedactView.progress") private var progress = 0.0
    @Kept("PDFRedactView.before") private var before: [[Int: [CGRect]]] = []
    /// Words typed to be hidden everywhere: looked for once more in the finished file.
    @Kept("PDFRedactView.typed") private var typed: [String] = []
    /// The file's name can give away what was hidden in it.
    @Kept("PDFRedactView.outName") private var outName = ""
    @State private var word = ""
    @FocusState private var typing: Bool

    private var boxCount: Int { boxesByPage.values.reduce(0) { $0 + $1.count } }
    private var thisPageBoxes: [CGRect] { boxesByPage[page] ?? [] }

    var body: some View {
        ToolPage(title: "Redact PDF",
                 subtitle: "Type a name or drag a box. It is taken out of the file, not just covered.",
                 footer: pages.isEmpty || result != nil ? nil : AnyView(finish),
                 working: working) {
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
        .keepsWork("PDFRedactView", page: "pdfredact", title: "Redact", has: !pages.isEmpty)
        .toolFiles(isPresented: $showFiles, accepts: [.pdf]) { load($0) }
        .onAppear { if Launch.sample, pages.isEmpty { loadSample() } }
        .handoff("pdfredact") { p in if let u = ToolHandoff.fileURL(p) { load(u) } }
    }

    // MARK: - Pick

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Image(systemName: "doc.text.magnifyingglass").font(.nunito(size: 44)).foregroundStyle(HandyColor.accent)
            Text(L("Choose a PDF, then type a name or drag a box over what must go."))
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
            HStack(spacing: HandySpacing.s8) {
                TextField(L("A name or number to hide"), text: $word).textFieldStyle(.handy).focused($typing).autocorrectionDisabled().submitLabel(.search)
                    .onSubmit { hideEverywhere() }.accessibilityIdentifier("redact-word")
                Button { hideEverywhere() } label: { Text(L("Hide it all")).lineLimit(1).fixedSize() }.compactButton()
                    .disabled(finding || word.trimmingCharacters(in: .whitespacesAndNewlines).count < 2).accessibilityIdentifier("redact-everywhere")
            }
            Button { findForMe() } label: {
                Label(L("Find personal details for me"), systemImage: "sparkle.magnifyingglass").frame(maxWidth: .infinity)
            }.secondaryButton().disabled(finding).accessibilityIdentifier("redact-find")
            if finding { ToolProgressBar(value: progress > 0 ? progress : nil, label: "Looking through every page…"); StopJob { runTask?.cancel(); finding = false; progress = 0 } }
            if let foundNote { Text(foundNote).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true).frame(maxWidth: .infinity, alignment: .leading).accessibilityIdentifier("redact-note") }
            if pages.count > 1 { pager }
            canvas(pages[page]).accessibilityElement(children: .contain).accessibilityIdentifier("redact-page")
            Text(L("Or drag on the page. Tap a box to remove it.") + " " + L("Pinch with two fingers to come closer."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            HStack {
                Button { if let last = before.popLast() { boxesByPage = last } } label: { Image(systemName: "arrow.uturn.backward").frame(width: 40, height: 40) }.disabled(before.isEmpty).accessibilityLabel(L("Undo"))
                if !thisPageBoxes.isEmpty {
                    Button(L("Clear this page")) { keep(); boxesByPage[page] = [] }.textButton().font(HandyFont.caption)
                }
                Spacer()
                Text(boxCount == 1 ? L("1 region") : "\(boxCount) " + L("regions"))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
        }
    }
    private func keep() { before.append(boxesByPage); if before.count > 40 { before.removeFirst() } }

    /// Always in reach: a finger on the page draws, so the page can't be scrolled by it to get to a button below.
    private var finish: some View {
        VStack(spacing: HandySpacing.s8) {
            if working { ToolProgressBar(value: progress > 0 ? progress : nil, label: "Removing it for good…"); StopJob { stop() } }
            else {
                Button { runRedact() } label: {
                    Label(L("Redact & preview"), systemImage: "eye.slash.fill").frame(maxWidth: .infinity)
                }.primaryButton().disabled(boxCount == 0 || finding).accessibilityIdentifier("redact-run")
            }
        }
            .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s8).background(.ultraThinMaterial)
    }

    private var pager: some View {
        HStack(spacing: HandySpacing.s16) {
            Button { if page > 0 { page -= 1 } } label: { Image(systemName: "chevron.left") }.disabled(page == 0)
            Text("\(L("Page")) \(page + 1) / \(pages.count)" + (thisPageBoxes.isEmpty ? "" : " · \(thisPageBoxes.count) ■")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Button { if page < pages.count - 1 { page += 1 } } label: { Image(systemName: "chevron.right") }.disabled(page == pages.count - 1)
        }
    }

    private func canvas(_ img: UIImage) -> some View {
        ZoomPage(page: page) { GeometryReader { geo in
            let fit = fitRect(image: img.size, in: geo.size)
            ZStack(alignment: .topLeading) {
                Image(uiImage: img).resizable().scaledToFit().frame(width: geo.size.width, height: geo.size.height)
                ForEach(Array(thisPageBoxes.enumerated()), id: \.offset) { idx, b in
                    let r = denorm(b, fit)
                    Rectangle().fill(Color.black)
                        .overlay(Rectangle().stroke(HandyColor.accent, lineWidth: 1.5))
                        .frame(width: r.width, height: r.height).offset(x: r.minX, y: r.minY)
                        .onTapGesture { removeBox(idx) }
                }
                if let d = drawing {
                    let r = denorm(d, fit)
                    Rectangle().fill(Color.black.opacity(0.5)).overlay(Rectangle().stroke(HandyColor.accent, lineWidth: 1.5))
                        .frame(width: r.width, height: r.height).offset(x: r.minX, y: r.minY)
                }
            }
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 6)
                .onChanged { v in drawing = normRect(from: v.startLocation, to: v.location, fit) }
                .onEnded { v in
                    let r = normRect(from: v.startLocation, to: v.location, fit)
                    if r.width > 0.006 && r.height > 0.005 { keep(); boxesByPage[page, default: []].append(r) }
                    drawing = nil
                })
        } }
        .frame(height: PageRoom.height(img))
        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
    }

    // MARK: - Result

    private func resultView(_ out: Data) -> some View {
        VStack(spacing: HandySpacing.s12) {
            Label(L("What was under the boxes is gone, not just covered. The author, dates and notes inside the file are gone too."),
                  systemImage: "checkmark.shield.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.success)
                .frame(maxWidth: .infinity, alignment: .leading)
            if pages.count > 1 { pager }
            // The finished file's own page.
            let shown = resultPages.indices.contains(page) ? resultPages[page] : pages[page]
            ZoomPage(page: page) { Image(uiImage: shown).resizable().scaledToFit().frame(maxWidth: .infinity, maxHeight: .infinity) }
                .frame(height: PageRoom.height(shown))
                .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            if let v = verdict {
                if !v.clean {
                    line("exclamationmark.triangle.fill", HandyColor.danger, LF("Still readable in the file: %@. Don't send it yet: make those boxes bigger and redact again.", (v.under + v.inside).prefix(5).joined(separator: ", ")))
                } else if v.unread > 0 {
                    line("exclamationmark.triangle.fill", HandyColor.amber, L("The boxes are burned in, but Tenzy couldn't read the finished file just now to prove it. Look it over before you send it."))
                    Button(L("Try again")) { prove(out) }.compactButton()
                } else {
                    line("checkmark.seal.fill", HandyColor.success, v.checked == 0 ? L("Checked: nothing readable was under the boxes.") : LF("Checked in the finished file: none of the %d hidden words is left under the boxes or tucked away inside it.", v.checked))
                }
                ForEach(v.elsewhere, id: \.term) { e in
                    HStack(spacing: HandySpacing.s8) {
                        line("eye.fill", HandyColor.amber, LF("“%1$@” can still be read on page %2$@.", e.term, e.pages.prefix(6).map { "\($0 + 1)" }.joined(separator: ", ")))
                        Button(L("Hide it too")) { cover([e]) }.compactButton().accessibilityIdentifier("redact-also")
                    }
                }
                if v.elsewhere.count > 1 { Button(L("Hide all of these too")) { cover(v.elsewhere) }.secondaryButton() }
            } else {
                HStack(spacing: 6) { BusySpinner(); Text(L("Checking the hidden words are really gone…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            }
            KeepShare([.data(out, name: outName, ext: "pdf")], lead: .share, tool: "Redact a PDF")
            Button(L("Edit the redactions")) { result = nil }.textButton()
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
        errorText = nil; foundNote = nil; verdict = nil; before = []; typed = []; word = ""
        sourceData = data; pages = imgs; boxesByPage = [:]; page = 0; result = nil; fileName = name
    }
    private func line(_ icon: String, _ tint: Color, _ text: String) -> some View {
        Label(text, systemImage: icon).font(HandyFont.caption).foregroundStyle(tint).fixedSize(horizontal: false, vertical: true).frame(maxWidth: .infinity, alignment: .leading)
    }

    private func loadSample() {
        let doc = SampleAssets.document()
        var opts = DocEngine.PDFOptions(); opts.searchable = false
        guard let data = DocEngine.pdf(images: [doc], ocr: [nil], options: opts) else { return }
        start(data, PageImages(images: [doc]), "Sample")
    }

    private func removeBox(_ idx: Int) {
        guard var list = boxesByPage[page], idx < list.count else { return }
        keep()
        list.remove(at: idx); boxesByPage[page] = list
    }

    /// Stop: the page is free at once and the boxes stay; the stopped job's result is nobody's.
    private func stop() { runTask?.cancel(); runTask = nil; working = false; progress = 0; HandyHaptics.light() }

    private func runRedact() {
        guard let data = sourceData, boxCount > 0, !working else { return }
        let boxes = (0..<pages.count).map { boxesByPage[$0] ?? [] }, imgs = pages, words = typed
        working = true; verdict = nil; progress = 0; foundNote = nil
        let tell: @Sendable (Double) -> Void = { p in Task { @MainActor in progress = p } }
        runTask = Task { @MainActor in
            let was = fileName
            let (out, plain): (Data?, Bool) = await offMain {
                let gone = RedactFinder.hiddenWords(pages: imgs, boxes: boxes) + words, name = RedactFinder.norm(was)
                return (DocEngine.redact(data, boxes: boxes, hidden: gone, progress: tell), gone.map(RedactFinder.norm).contains { $0.count >= 3 && name.contains($0) })
            }
            if Task.isCancelled { return }
            working = false
            guard let out, let made = PageImages(out, maxWidth: 2000), made.count == imgs.count else { foundNote = L("Couldn't make the redacted copy. Your boxes are still here, so try again."); return }
            outName = plain ? L("Redacted PDF") : "\(was) (\(L("redacted")))"
            resultPages = made; result = out; HandyHaptics.success()
            prove(out)
        }
    }

    /// The finished file, read again: nothing under the boxes, nothing tucked away inside, and the hidden names looked for on every other page.
    private func prove(_ out: Data) {
        let boxes = (0..<pages.count).map { boxesByPage[$0] ?? [] }, imgs = pages, words = typed
        verdict = nil
        runTask = Task { @MainActor in
            let v = await offMain { PDFRedactor.verify(out, source: imgs, boxes: boxes, typed: words) }
            if result == out { verdict = v }
        }
    }

    /// The same name on other pages: covered there as well, and the copy made again.
    private func cover(_ all: [PDFRedactor.Verdict.Also]) {
        keep()
        for e in all { for (i, b) in e.boxes { put(b, on: i) }; if !typed.contains(e.term) { typed.append(e.term) } }
        result = nil; runRedact()
    }
    @discardableResult private func put(_ list: [CGRect], on i: Int) -> Int {
        var cur = boxesByPage[i] ?? [], n = 0
        for b in list where !cur.contains(where: { RedactFinder.covered(b, by: $0) > 0.9 }) { cur.append(b); n += 1 }
        boxesByPage[i] = cur
        return n
    }

    /// A typed word or name, boxed wherever it stands, on every page.
    private func hideEverywhere() {
        let t = word.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let data = sourceData, t.count >= 2, !finding else { return }
        typing = false; finding = true; foundNote = nil; progress = 0
        let tell: @Sendable (Double) -> Void = { p in Task { @MainActor in progress = p } }
        runTask = Task { @MainActor in
            let found = await offMain { PDFRedactor.places(of: t, in: data, progress: tell) }
            if Task.isCancelled { return }
            finding = false; progress = 0; keep()
            var n = 0, on = 0; let blind = found.filter { $0 == nil }.count
            for (i, b) in found.enumerated() { if let b, !b.isEmpty { n += put(b, on: i); on += 1 } }
            if n > 0 { if !typed.contains(t) { typed.append(t) }; word = ""; if let first = found.firstIndex(where: { $0?.isEmpty == false }) { page = first } }
            foundNote = (n > 0 ? LF("“%1$@”: %2$d covered, on %3$d of %4$d pages.", t, n, on, pages.count) : on > 0 ? LF("“%@” is covered already.", t) : LF("“%@” isn't in this PDF. Check the spelling, or drag a box over it.", t))
                + (blind > 0 ? " " + LF("%d pages couldn't be read just now, so look at those yourself.", blind) : "")
        }
    }

    private func findForMe() {
        let imgs = pages
        finding = true; foundNote = nil; progress = 0
        let tell: @Sendable (Double) -> Void = { p in Task { @MainActor in progress = p } }
        runTask = Task { @MainActor in
            let found = await offMain { () -> [[CGRect]?] in
                var out: [[CGRect]?] = []
                for i in imgs.indices { if Task.isCancelled { return [] }; out.append(autoreleasepool { RedactFinder.look(imgs[i]) }); tell(Double(i + 1) / Double(imgs.count)) }
                return out
            }
            if Task.isCancelled { return }
            keep()
            var added = 0
            let blind = found.filter { $0 == nil }.count
            for (i, list) in found.enumerated() { added += put(list ?? [], on: i) }
            finding = false; progress = 0
            foundNote = blind > 0 ? L("Tenzy couldn't read every page just now, so personal details may still be showing. Tap the button again, or drag boxes over them yourself.")
                : added == 0 ? L("Nothing personal found — drag boxes over anything else you want gone.")
                : LF("%d personal details covered: account and card numbers, phones, emails, addresses, IDs. Check each page, and tap a box to remove it.", added)
        }
    }

    // MARK: - Coordinate math (shared convention with the Privacy Scrubber)

    private func fitRect(image: CGSize, in c: CGSize) -> CGRect {
        let s = min(c.width / image.width, c.height / image.height)
        let w = image.width * s, h = image.height * s
        return CGRect(x: (c.width - w) / 2, y: (c.height - h) / 2, width: w, height: h)
    }
    private func denorm(_ r: CGRect, _ fit: CGRect) -> CGRect {
        CGRect(x: fit.minX + r.minX * fit.width, y: fit.minY + r.minY * fit.height, width: r.width * fit.width, height: r.height * fit.height)
    }
    private func normRect(from a: CGPoint, to b: CGPoint, _ fit: CGRect) -> CGRect {
        func n(_ p: CGPoint) -> CGPoint { CGPoint(x: min(max((p.x - fit.minX) / fit.width, 0), 1), y: min(max((p.y - fit.minY) / fit.height, 0), 1)) }
        let p = n(a), q = n(b)
        return CGRect(x: min(p.x, q.x), y: min(p.y, q.y), width: abs(p.x - q.x), height: abs(p.y - q.y))
    }
}

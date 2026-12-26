import SwiftUI
import PhotosUI
import AVFoundation
import UniformTypeIdentifiers

/// Lens — one place for "I have some words, help me deal with them." Bring text in from the camera,
/// a photo, a PDF, a pasted block or a web link, then act on it: listen to it read aloud, get it in
/// plain English, or boil it down to the gist. Merges what used to be Capture, Read Aloud and the
/// Plain-English Explainer into a single tool, so there's one obvious door instead of three thin ones.
struct LensView: View {
    @EnvironmentObject var store: StoreManager
    @StateObject private var reader = Reader()

    private enum Action: String, CaseIterable { case listen, simplify, gist
        var title: String { L(["Listen", "Plain English", "Gist"][index]) }
        var icon: String { ["speaker.wave.2", "text.book.closed", "list.bullet.rectangle"][index] }
        private var index: Int { Action.allCases.firstIndex(of: self)! }
    }

    @State private var text = ""
    @State private var action: Action = .listen
    @State private var pages: [PhotosPickerItem] = []
    @State private var pageAt = 0.0
    @State private var place = ReadingPlace.load()
    static let mostPages = 20
    @State private var showFiles = false
    @State private var urlText = ""
    @State private var busy = false
    @State private var working = false
    @State private var errorText: String?
    // simplify output
    @State private var explanation = ""
    @State private var terms: [Glossary.Term] = []
    @State private var flags: [(String, String)] = []
    // gist output
    @State private var gist = ""
    @State private var exported: URL?
    @AppStorage("lens.rate") private var rate = Double(AVSpeechUtteranceDefaultSpeechRate)

    private var overQuota: Bool { !Usage.hasRoom("ai", limit: Limits.freeAiPerDay) }
    private var hasText: Bool { text.trimmingCharacters(in: .whitespacesAndNewlines).count >= 2 }

    var embedded = false
    var body: some View {
        content
        .onAppear { reader.rate = Float(rate); if Launch.sample, text.isEmpty { text = "Tenant shall indemnify and hold harmless the Landlord. This Agreement shall automatically renew for successive twelve-month terms unless either party gives 60 days' notice. All disputes are subject to binding arbitration. Late fee of $75 applies after a 5-day grace period." } }
        .onDisappear { reader.pause() }
        .fileImporter(isPresented: $showFiles, allowedContentTypes: [.pdf]) { res in
            if case .success(let url) = res { busy = true; Task.detached { let t = ReadSource.fromPDF(url); await MainActor.run { busy = false; setText(t) } } }
        }
        .onChange(of: pages) { _, items in guard !items.isEmpty else { return }; pages = []; read(items) }
        .onChange(of: reader.index) { _, i in keepPlace(i) }
        .onChange(of: reader.playing) { _, on in if !on { keepPlace(reader.index) } }
    }
    private func keepPlace(_ i: Int) {
        guard !reader.sentences.isEmpty else { return }
        let p = ReadingPlace(text: text, sentence: i, of: reader.sentences.count, date: Date())
        Task.detached(priority: .utility) { ReadingPlace.save(p) }
    }
    /// Several photos are the pages of one text, in the order they were picked; a page taken now goes at the end.
    private func read(_ items: [PhotosPickerItem]) {
        busy = true; pageAt = 0; errorText = nil
        Task {
            var all: [String] = [], none = 0
            for (i, item) in items.enumerated() {
                var t = ""
                if let d = await item.loadData(), let img = BigPhoto.open(d) { t = await AIEngine.recognizeText(img).trimmingCharacters(in: .whitespacesAndNewlines) }
                if t.isEmpty { none += 1 } else { all.append(t) }
                pageAt = Double(i + 1) / Double(items.count)
            }
            busy = false; setText(all.joined(separator: "\n\n"))
            if none > 0, !all.isEmpty { errorText = LF("%d of the pages had no words Tenzy could read.", none) }
        }
    }
    private func took(_ t: CameraTake) {
        guard case .photo(let img) = t else { return }
        busy = true; pageAt = 0
        Task {
            let t = await AIEngine.recognizeText(img).trimmingCharacters(in: .whitespacesAndNewlines); busy = false
            guard !t.isEmpty else { errorText = "Couldn't find any text there."; return }
            setText(hasText ? text + "\n\n" + t : t)
        }
    }
    @ViewBuilder private var content: some View {
        if embedded { VStack(alignment: .leading, spacing: HandySpacing.s12) { panel } }
        else { ToolPage(title: "Lens", subtitle: "Grab text from the camera, a photo, a PDF or a link — then listen to it, simplify it, or get the gist.", working: busy) { panel } }
    }
    @ViewBuilder private var panel: some View {
            HowTo("lens", [
                "Bring text in: paste it, snap a photo, open a PDF, or drop in a link.",
                "Pick what to do — Listen reads it aloud, Plain English rewrites it simply, Gist boils it down.",
                "Copy or share the result.",
            ])

            if let p = place, !hasText {
                HStack(spacing: HandySpacing.s12) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(L("Go on where you stopped")).font(HandyFont.bodyStrong)
                        Text("\(p.opening)… · \(p.share)%").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                    }
                    Spacer(minLength: 0)
                    Button { text = p.text; action = .listen; reader.load(p.text); reader.play(from: p.sentence); place = nil } label: { Label(L("Listen"), systemImage: "play.fill") }.compactButton().accessibilityIdentifier("lens-go-on")
                    Button { ReadingPlace.forget(); place = nil } label: { Image(systemName: "xmark").frame(width: 32, height: 32) }.compactButton().accessibilityLabel(L("Forget it"))
                }.cardStyle(padding: HandySpacing.s12)
            }
            inputCard
            if busy, pageAt > 0 { ToolProgressBar(value: pageAt, label: "Reading the text…") }
            else if busy { HStack { BusySpinner(); Text(L("Reading the text…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }

            if hasText, LabelFirst.isLabel(text) {
                let parts = LabelFirst.parts(text)
                if !parts.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Label(L("The important part, as printed"), systemImage: "exclamationmark.bubble.fill").font(HandyFont.bodyStrong)
                        ForEach(parts, id: \.title) { p in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(L(p.title)).font(HandyFont.caption.weight(.semibold)).foregroundStyle(p.title == "Warnings" ? HandyColor.danger : HandyColor.accent)
                                ForEach(p.lines, id: \.self) { Text($0).font(.nunito(size: 19, weight: .medium)).fixedSize(horizontal: false, vertical: true) }
                            }
                        }
                        Button { reader.load(LabelFirst.spoken(parts)); reader.play(); action = .listen } label: {
                            Label(L("Read these aloud"), systemImage: "speaker.wave.2.fill").frame(maxWidth: .infinity)
                        }.primaryButton()
                        Text(L("The label's own words. If anything is unclear, ask a pharmacist.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
                }
            }
            if hasText {
                HandyFlow(spacing: HandySpacing.s8) {
                    ForEach(Action.allCases, id: \.rawValue) { a in
                        HChip(text: a.title, selected: action == a) { action = a }
                    }
                }
                switch action {
                case .listen:   listenPanel
                case .simplify: simplifyPanel
                case .gist:     gistPanel
                }
            }
            if let errorText { SayText(errorText).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
    }

    // MARK: input

    private var inputCard: some View {
        VStack(spacing: HandySpacing.s8) {
            TextEditor(text: $text).frame(minHeight: 130, maxHeight: 260).padding(HandySpacing.s8).scrollContentBackground(.hidden)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                .overlay(alignment: .topLeading) { if text.isEmpty { Text(L("Paste text, or bring it in below…")).foregroundStyle(HandyColor.textSecondary).padding(HandySpacing.s12).allowsHitTesting(false) } }
            HandyFlow(spacing: HandySpacing.s8) {
                PasteTextButton { setText($0) }
                CameraButton(took: took) { Label(L(hasText ? "Add a page" : "Take a photo"), systemImage: "camera") }.compactButton().accessibilityIdentifier("tool-camera")
                TenzyPhotosPicker(selection: $pages, maxSelectionCount: Self.mostPages, selectionBehavior: .ordered, matching: .images) { Label(L("Photos"), systemImage: "photo.on.rectangle") }.compactButton().accessibilityIdentifier("lens-pages")
                Button { showFiles = true } label: { Label(L("PDF"), systemImage: "doc.fill") }.compactButton()
                if hasText { Button(L("Clear")) { clearAll() }.textButton() }
            }
            HStack(spacing: HandySpacing.s8) {
                TextField(L("https://… article link"), text: $urlText).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    .padding(HandySpacing.s12).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                    .onSubmit { loadWeb() }
                Button { loadWeb() } label: { Image(systemName: "arrow.down.doc").accessibilityLabel(L("Load page")).frame(width: 36, height: 36) }.compactButton().disabled(URL(string: urlText)?.host == nil)
            }
        }
    }

    // MARK: Listen

    /// The sentence being read, large, with the word being said marked.
    private var saying: AttributedString {
        guard reader.sentences.indices.contains(reader.index) else { return "" }
        let t = reader.sentences[reader.index]; var a = AttributedString(t)
        if let w = reader.word, let r = Range(w, in: t), let lo = AttributedString.Index(r.lowerBound, within: a), let hi = AttributedString.Index(r.upperBound, within: a) {
            a[lo..<hi].backgroundColor = HandyColor.accent; a[lo..<hi].foregroundColor = HandyColor.onAccent
        }
        return a
    }

    private var listenPanel: some View {
        VStack(spacing: HandySpacing.s12) {
            if reader.sentences.isEmpty {
                Button { reader.load(text); reader.play() } label: { Label(L("Read it aloud"), systemImage: "play.fill").frame(maxWidth: .infinity) }.primaryButton()
            } else {
                Text(saying).font(.nunito(size: 24, weight: .semibold)).frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true).cardStyle(padding: HandySpacing.s12).accessibilityIdentifier("lens-saying")
                ProgressView(value: reader.progress).tint(HandyColor.accent)
                HStack { Text("\(reader.index + 1) / \(reader.sentences.count)").font(HandyFont.caption).monospacedDigit(); Spacer(); Text(L("~\(reader.remainingMinutes) min left")).font(HandyFont.caption) }.foregroundStyle(HandyColor.textSecondary)
                HStack(spacing: HandySpacing.s16) {
                    Button { reader.previous() } label: { Image(systemName: "backward.fill").font(.nunito(size: 22)) }.buttonStyle(.plain).accessibilityLabel(L("Previous sentence"))
                    Button { reader.playing ? reader.pause() : reader.play() } label: {
                        Image(systemName: reader.playing ? "pause.circle.fill" : "play.circle.fill").font(.nunito(size: 60)).foregroundStyle(HandyColor.accent)
                    }.buttonStyle(.plain).accessibilityLabel(reader.playing ? "Pause" : "Play")
                    Button { reader.next() } label: { Image(systemName: "forward.fill").font(.nunito(size: 22)) }.buttonStyle(.plain).accessibilityLabel(L("Next sentence"))
                }.foregroundStyle(HandyColor.textPrimary).frame(maxWidth: .infinity)
                HStack { Image(systemName: "tortoise"); Slider(value: $rate, in: 0.3...0.7).tint(HandyColor.accent).onChange(of: rate) { _, r in reader.rate = Float(r) }; Image(systemName: "hare"); Text(String(format: "%.1f×", rate / Double(AVSpeechUtteranceDefaultSpeechRate))).font(HandyFont.caption).monospacedDigit().frame(width: 40) }.foregroundStyle(HandyColor.textSecondary)
                HStack(spacing: HandySpacing.s8) {
                    Button { export() } label: { HStack { if reader.exporting { BusySpinner() }; Label(L("Save as audio"), systemImage: "waveform.badge.plus") } }.compactButton().disabled(reader.exporting)
                    if let exported { ShareButton(item: exported) { Label(L("Share audio"), systemImage: "square.and.arrow.up") }.compactButton() }
                    Spacer()
                    Button { reader.stop(); reader.sentences = []; exported = nil } label: { Image(systemName: "xmark").accessibilityLabel(L("Close")).frame(width: 36, height: 36) }.compactButton()
                }
            }
            Text(L("Keeps reading with the screen locked. For a more natural voice, add an Enhanced voice in Settings › Accessibility › Spoken Content.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }
    }

    // MARK: Plain English

    private var simplifyPanel: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            if !store.isPremium && AIEngine.isAvailable { QuotaChip(name: "ai", limit: Limits.freeAiPerDay).environmentObject(store) }
            Button { simplify() } label: { HStack { if working { BusySpinner().tint(.white) }; Label(L(working ? "Thinking…" : "Put it in plain English"), systemImage: "text.book.closed") }.frame(maxWidth: .infinity) }
                .primaryButton().disabled(working)
            if !AIEngine.isAvailable {
                LimitNote("Full plain-English rewriting needs Apple Intelligence (iPhone 15 Pro or newer). The glossary and red-flag checks below still run on every phone.")
            }
            if !explanation.isEmpty {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    ForEach(Array(sections(explanation).enumerated()), id: \.offset) { _, sec in
                        if !sec.0.isEmpty { Text(sec.0).font(HandyFont.bodyStrong).padding(.top, 4) }
                        Text(sec.1).font(HandyFont.body).textSelection(.enabled)
                    }
                }.cardStyle()
            }
            if !flags.isEmpty {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    Text(L("Worth a second look")).font(HandyFont.bodyStrong)
                    ForEach(Array(flags.enumerated()), id: \.offset) { _, f in
                        HStack(alignment: .top, spacing: HandySpacing.s8) {
                            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(HandyColor.accent).frame(width: 20)
                            VStack(alignment: .leading, spacing: 2) { Text(f.0).font(HandyFont.bodyStrong); Text(f.1).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                        }
                    }
                }.cardStyle()
            }
            if !terms.isEmpty {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    Text(L("Terms in this text")).font(HandyFont.bodyStrong)
                    ForEach(terms) { t in
                        VStack(alignment: .leading, spacing: 2) {
                            HStack { Text(t.term.capitalized).font(HandyFont.bodyStrong); Text(t.domain).font(HandyFont.micro).foregroundStyle(HandyColor.accent).padding(.horizontal, 6).padding(.vertical, 2).background(HandyColor.accentSoft, in: Capsule()) }
                            Text(L(t.meaning)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }
                    }
                }.cardStyle()
            }
            if !explanation.isEmpty || !flags.isEmpty || !terms.isEmpty {
                HStack { ShareButton(item: simplifyShare) { Label(L("Share"), systemImage: "square.and.arrow.up") }.textButton(); Spacer() }
                Text(L("General information to help you read the document — not legal, medical or financial advice.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
        }
    }

    // MARK: Gist

    private var gistPanel: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Button { makeGist() } label: { Label(L("Boil it down"), systemImage: "list.bullet.rectangle").frame(maxWidth: .infinity) }.primaryButton().disabled(working)
            if !gist.isEmpty {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    Text(gist).font(HandyFont.body).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
                    HStack(spacing: HandySpacing.s8) {
                        Button { Copier.copy(gist); ClipStore.add(gist) } label: { Label(L("Copy"), systemImage: "doc.on.doc").frame(maxWidth: .infinity) }.primaryButton()
                        ShareButton(item: gist) { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
                    }
                }.cardStyle()
            }
        }
    }

    // MARK: actions

    private func setText(_ t: String) {
        let clean = t.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { errorText = "Couldn't find any text there."; return }
        errorText = nil; text = clean
        reader.stop(); reader.sentences = []; explanation = ""; terms = []; flags = []; gist = ""; exported = nil
    }

    private func clearAll() { text = ""; reader.stop(); reader.sentences = []; explanation = ""; terms = []; flags = []; gist = ""; exported = nil; errorText = nil }

    private func loadWeb() {
        var s = urlText.trimmingCharacters(in: .whitespaces)
        if !s.lowercased().hasPrefix("http") { s = "https://" + s }
        guard let u = URL(string: s), u.host?.contains(".") == true else { errorText = "That isn't a web address. Copy it from the top of your browser."; return }
        busy = true; errorText = nil
        Task { let t = await ReadSource.fromWeb(u); await MainActor.run { busy = false; if t.count < 80 { errorText = "That page didn't give up readable text. Try pasting the article instead." } else { setText(t); urlText = "" } } }
    }

    private func export() {
        if reader.sentences.isEmpty { reader.load(text) }
        Task { @MainActor in
            if let url = await reader.exportAudio() { exported = url; HandyHaptics.success() } else { errorText = "Couldn't render the audio." }
        }
    }

    private func simplify() {
        working = true; errorText = nil; explanation = ""
        let t = text
        terms = Glossary.found(in: t); flags = Glossary.redFlags(in: t)
        Task { @MainActor in
            defer { working = false }
            guard AIEngine.isAvailable else { HandyHaptics.success(); return }
            guard Usage.hasRoom("ai", limit: Limits.freeAiPerDay) else { errorText = "Out of free AI actions today — the glossary and red-flag checks still ran."; return }
            do {
                explanation = try await AIEngine.run(instructions: "You translate legal, medical, insurance and financial documents into plain English for an ordinary adult. Use exactly these four headings on their own lines: 'WHAT IT SAYS:', 'WHAT IT MEANS FOR YOU:', 'WATCH OUT FOR:', 'QUESTIONS TO ASK:'. Short sentences, concrete, no jargon without explaining it, under 220 words total. Never give a diagnosis, legal conclusion or tell them what to decide; point out what to check and who to ask.", prompt: t, cloud: false)
                _ = Usage.use("ai", limit: Limits.freeAiPerDay)
                HandyHaptics.success()
            } catch { errorText = error.localizedDescription }
        }
    }

    private func makeGist() {
        let t = text
        let n = max(3, TextTools.sentences(t).count / 4)
        gist = TextTools.summarize(t, sentences: n).map { "• " + $0 }.joined(separator: "\n")
        HandyHaptics.success()
    }

    private var simplifyShare: String {
        var s = explanation
        if !flags.isEmpty { s += "\n\nWorth a second look:\n" + flags.map { "• \($0.0): \($0.1)" }.joined(separator: "\n") }
        if !terms.isEmpty { s += "\n\nTerms:\n" + terms.map { "• \($0.term.capitalized): \($0.meaning)" }.joined(separator: "\n") }
        return s.trimmingCharacters(in: .whitespacesAndNewlines) + "\n\n(Information, not advice — Tenzy)"
    }

    private func sections(_ s: String) -> [(String, String)] {
        var out: [(String, String)] = [], head = "", body: [String] = []
        for line in s.components(separatedBy: .newlines) {
            let t = line.trimmingCharacters(in: .whitespaces)
            if t.hasSuffix(":"), t.count < 48, t == t.uppercased() {
                if !body.isEmpty || !head.isEmpty { out.append((head, body.joined(separator: "\n"))) }
                head = String(t.dropLast()).capitalized; body = []
            } else if !t.isEmpty { body.append(t) }
        }
        if !body.isEmpty { out.append((head, body.joined(separator: "\n"))) }
        return out
    }
}

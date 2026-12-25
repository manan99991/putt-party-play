import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// "Show it once" (Build): one thing as it was, the same thing as you want it, and Tenzy works out the steps and shows its own go at it.
struct ShowOnceView: View {
    /// The steps, the example to try them on in the editor, and what couldn't be measured.
    let use: (Chain, ChainPayload, String?) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var before: ChainPayload?
    @State private var after: ChainPayload?
    @State private var working = false
    @State private var answer: ShowOnce.Answer?
    @State private var none: String?
    @State private var turn = 0

    var body: some View {
        ScrollViewReader { scroll in
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s16) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(L("Show it once")).font(HandyFont.title)
                        Text(L("Give Tenzy one thing before and after. It works out the steps, so the next one takes a tap.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }
                    ExampleSlot(id: "before", title: "Before", hint: "The photo, video, file or words you start with", given: $before)
                    ExampleSlot(id: "after", title: "After", hint: "The same one, the way you want it", given: $after)
                    if working { ToolProgressBar(label: L("Working out what changed…")) }
                    if let none { SayText(none).font(HandyFont.caption).foregroundStyle(HandyColor.danger).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("once-none") }
                    if let answer { found(answer).id("answer") }
                }.padding(HandySpacing.gutter)
            }
            .onChange(of: answer?.chain.id) { _, id in if id != nil { withAnimation { scroll.scrollTo("answer", anchor: .bottom) } } }
        }
        .background(Ground())
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() }.accessibilityIdentifier("once-close") } }
        .onChange(of: before?.identity) { _, _ in look() }
        .onChange(of: after?.identity) { _, _ in look() }
        .onDisappear { turn += 1 }
        .accessibilityIdentifier("show-once")
    }

    private func look() {
        turn += 1; let mine = turn
        answer = nil; none = nil; working = false
        guard let before, let after else { return }
        working = true
        Task { @MainActor in
            let r = await Task.detached(priority: .userInitiated) { await ShowOnce.work(before: before, after: after) }.value
            guard mine == turn else { return }      // another example was picked meanwhile
            working = false
            switch r {
            case .found(let a): answer = a; HandyHaptics.success()
            case .none(let why): none = L(why)
            }
        }
    }

    private func found(_ a: ShowOnce.Answer) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Text(L("The steps")).font(HandyFont.bodyStrong)
            ForEach(Array(a.chain.steps.enumerated()), id: \.offset) { i, s in
                HStack(spacing: HandySpacing.s12) {
                    BlockBadge(block: s.block)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(i + 1). \(L(s.block.title))").font(HandyFont.bodyStrong)
                        if let d = detail(s) { Text(d).font(HandyFont.caption).foregroundStyle(HandyColor.accent) }
                    }
                    Spacer(minLength: 0)
                }
            }
            if let u = a.unsure { SayText(L(u)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
            if let made = a.made {
                Text(L("What Tenzy made from your example")).font(HandyFont.bodyStrong)
                PayloadGlance(payload: made)
                Label(L(a.agrees ? "It matches your example." : "It's close, but not the same. Change a step before you save."), systemImage: a.agrees ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                    .font(HandyFont.caption).foregroundStyle(a.agrees ? HandyColor.accent : HandyColor.amber).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier(a.agrees ? "once-agrees" : "once-differs")
            }
            Button { if let before { use(a.chain, before, a.unsure) }; dismiss() } label: { Text(L("Use these steps")).frame(maxWidth: .infinity) }
                .primaryButton().accessibilityIdentifier("once-use")
        }.cardStyle(padding: HandySpacing.s12)
    }
    /// The choice inside a step, as the editor has it: "2 MB", "Spanish", "1-3".
    private func detail(_ s: ChainStep) -> String? {
        if let mb = s.settings["mb"], let v = Double(mb) { return L("Under ") + ChainImage.limitLabel(v) }
        if s.block == .translate, let l = ChainText.languages.first(where: { $0.code == ChainText.languageCode(s.settings["to"]) }) { return L(l.name) }
        if let p = s.settings["pages"], !p.isEmpty { return L("Pages") + " " + p }
        if let n = s.settings["secs"] { return "\(n) \(L("seconds"))" }
        return s.settings["size"] ?? s.settings["format"].flatMap { $0 == "bullets" ? nil : $0 }
    }
}

/// One side of the example, and the three ways to hand it over.
private struct ExampleSlot: View {
    let id: String, title: String, hint: String
    @Binding var given: ChainPayload?
    @State private var pick: PhotosPickerItem?
    @State private var files = false
    @State private var loading: Double?
    @State private var problem: String?
    @State private var turn = 0

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(L(title)).font(HandyFont.bodyStrong)
                    if given == nil { Text(L(hint)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
                }
                Spacer(minLength: 0)
                if given != nil { Button(L("Clear")) { turn += 1; given = nil; loading = nil }.textButton().accessibilityIdentifier("once-\(id)-clear") }
            }
            if let given { PayloadGlance(payload: given) }
            if let loading { ToolProgressBar(value: loading > 0 ? loading : nil, label: L("Getting it ready…")) }
            else if given == nil {
                HStack(spacing: HandySpacing.s12) {
                    PhotosPicker(selection: $pick, matching: .any(of: [.images, .videos]), photoLibrary: .shared()) { Label(L("Photos"), systemImage: "photo") }.textButton().accessibilityIdentifier("once-\(id)-photo")
                    Button { files = true } label: { Label(L("Files"), systemImage: "folder") }.textButton().accessibilityIdentifier("once-\(id)-file")
                    PasteTextButton(onImage: { put(.image($0)) }) { t in
                        if t.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { problem = "There are no words to paste." } else { put(.text(t)) }
                    }
                    Spacer(minLength: 0)
                }.font(HandyFont.caption.weight(.semibold))
            }
            if let problem { SayText(L(problem)).font(HandyFont.caption).foregroundStyle(HandyColor.danger).fixedSize(horizontal: false, vertical: true) }
        }
        .cardStyle(padding: HandySpacing.s12)
        .onChange(of: pick) { _, item in if let item { pick = nil; load(item) } }
        .fileImporter(isPresented: $files, allowedContentTypes: [.item]) { r in
            guard case .success(let u) = r else { return }
            turn += 1; let mine = turn; loading = 0; problem = nil
            Task { @MainActor in
                let g = await Task.detached(priority: .userInitiated) { Given.from(file: u) }.value
                guard mine == turn else { return }
                loading = nil
                if let g { given = g.payload } else { problem = "Tenzy can't read that kind of file." }
            }
        }
        // UI tests: what the pickers would hand over (-oncebefore <path>, -onceafter <path>).
        .task { if let u = FileLanding.testURLs("-once\(id)")?.first, let g = Given.from(file: u) { put(g.payload) } }
    }
    private func put(_ p: ChainPayload) { turn += 1; loading = nil; problem = nil; given = p }
    private func load(_ item: PhotosPickerItem) {
        turn += 1; let mine = turn
        problem = nil; loading = 0
        Task { @MainActor in
            if item.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }) {
                let m = await MovieImport.load(item, progress: { f in Task { @MainActor in if mine == turn, loading != nil { loading = f } } })
                guard mine == turn else { return }
                if let m { put(.video(m.url)) } else { loading = nil; problem = PhotosPickerItem.videoFailed }
            } else {
                let d = await item.loadData()
                guard mine == turn else { return }
                if let d { put(.file(d, ext: item.supportedContentTypes.first?.preferredFilenameExtension ?? "jpg")) } else { loading = nil; problem = PhotosPickerItem.photoFailed }
            }
        }
    }
}

/// A look at anything a tool takes or makes.
private struct PayloadGlance: View {
    let payload: ChainPayload
    var body: some View {
        Group {
            switch payload {
            case .text(let t): Text(t).font(HandyFont.caption).lineLimit(6).frame(maxWidth: .infinity, alignment: .leading).padding(HandySpacing.s8).background(HandyColor.bg, in: RoundedRectangle(cornerRadius: HandyRadius.small))
            case .image(let i): ResultPreview(kind: .image(i), maxHeight: 150)
            case .video(let u): ResultPreview(kind: .videoURL(u), maxHeight: 150)
            case .file(let d, let ext):
                if payload.kind == .photoFile { ResultPreview(kind: .imageData(d), maxHeight: 150); size(d.count) }
                else if payload.kind == .pdf { ResultPreview(kind: .pdfData(d), maxHeight: 150); size(d.count) }
                else { Label("\(ext.uppercased()), \(SizeTarget.format(d.count))", systemImage: payload.kind == .audio ? "waveform" : "doc.fill").font(HandyFont.caption) }
            }
        }.id(payload.identity)
    }
    private func size(_ n: Int) -> some View { Text(SizeTarget.format(n)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
}

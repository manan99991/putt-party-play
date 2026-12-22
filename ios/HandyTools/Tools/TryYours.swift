import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// In the editor: run every step on something of your own before saving the tool. Nothing is kept from a try.
struct TryYours: View {
    let kind: ChainKind
    @Binding var own: ChainPayload?
    let busy: Bool
    let again: () -> Void
    @State private var pick: PhotosPickerItem?
    @State private var files = false
    @State private var problem: String?
    @State private var turn = 0
    @State private var loading: Double?

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack(spacing: HandySpacing.s8) {
                chooser.font(HandyFont.caption.weight(.semibold))
                if own != nil { Button(L("Back to the sample")) { turn += 1; own = nil; again() }.font(HandyFont.caption).textButton().accessibilityIdentifier("try-sample") }
                Spacer(minLength: 0)
            }
            if let loading { ToolProgressBar(value: loading > 0 ? loading : nil, label: "Getting it ready…") }
            else if busy { ToolProgressBar(label: "Trying each step on yours…", showsTime: true) }
            if let problem { Text(L(problem)).font(HandyFont.caption).foregroundStyle(HandyColor.danger).fixedSize(horizontal: false, vertical: true) }
        }
        .onChange(of: pick) { _, item in if let item { pick = nil; load(item) } }
        .fileImporter(isPresented: $files, allowedContentTypes: kind == .pdf ? [.pdf] : [.audio]) { r in
            guard case .success(let u) = r else { return }
            let scoped = u.startAccessingSecurityScopedResource(); defer { if scoped { u.stopAccessingSecurityScopedResource() } }
            guard let d = try? Data(contentsOf: u) else { problem = "Couldn't open that file."; return }
            use(.file(d, ext: u.pathExtension.isEmpty ? (kind == .pdf ? "pdf" : "m4a") : u.pathExtension.lowercased()))
        }
    }

    @ViewBuilder private var chooser: some View {
        switch kind {
        case .video:
            PhotosPicker(selection: $pick, matching: .videos, photoLibrary: .shared()) { Label(L("Try it on your own video"), systemImage: "film") }.textButton().accessibilityIdentifier("try-own")
        case .pdf, .audio, .file:
            Button { files = true } label: { Label(L("Try it on your own file"), systemImage: "doc") }.textButton().accessibilityIdentifier("try-own")
        case .text:
            HStack(spacing: 6) {
                Text(L("Try it on words you copied")).foregroundStyle(HandyColor.textSecondary)
                PasteTextButton { t in use(.text(t)) }
            }
        default:
            PhotosPicker(selection: $pick, matching: .images, photoLibrary: .shared()) { Label(L("Try it on your own photo"), systemImage: "photo") }.textButton().accessibilityIdentifier("try-own")
        }
    }

    private func load(_ item: PhotosPickerItem) {
        turn += 1; let mine = turn
        problem = nil; loading = 0
        Task { @MainActor in
            defer { if mine == turn { loading = nil } }
            if kind == .video {
                guard let m = await MovieImport.load(item, progress: { f in Task { @MainActor in if mine == turn { loading = f } } }) else {
                    if mine == turn { problem = "That video didn't load. If it's a large iCloud video, open it once in Photos to download it, then pick it again." }; return
                }
                if mine == turn { use(.video(m.url)) }
            } else {
                guard let d = await item.loadData() else { if mine == turn { problem = "Couldn't open that photo." }; return }
                if mine == turn { use(.file(d, ext: item.supportedContentTypes.first?.preferredFilenameExtension ?? "jpg")) }
            }
        }
    }
    private func use(_ p: ChainPayload) { problem = nil; own = p; again() }
}

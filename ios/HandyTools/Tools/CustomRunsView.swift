import SwiftUI
import QuickLook

/// What one of the person's own tools made on its own: each result shown before it's kept (Save, or Skip so that item
/// never comes back), or — for a tool set to Auto — where each was saved. Where its alert opens.
struct CustomRunReview: View {
    let toolID: String
    @ObservedObject private var store = CustomRunStore.shared
    @Environment(\.dismiss) private var dismiss
    @State private var busy: String?
    @State private var note: String?
    @State private var looking: URL?

    private var tool: Chain? { ChainStore.load().first { $0.id == toolID } }

    var body: some View {
        let waiting = store.waiting(toolID), saved = store.recent(toolID).filter(\.saved).prefix(12)
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                HStack {
                    Button { dismiss() } label: { Label(L("Back"), systemImage: "chevron.left").font(HandyFont.bodyStrong) }.accessibilityIdentifier("page-back")
                    Spacer()
                }
                Text(tool?.name ?? L("My tool")).font(HandyFont.display).lineLimit(1).minimumScaleFactor(0.7).accessibilityAddTraits(.isHeader)
                if let t = tool, let s = t.schedule {
                    Text((t.ownRun?.auto == true ? L("Runs on its own and saves each result") : L("Runs on its own; you look first")) + " · " + s.label(uses24h: ToolSchedules.uses24h))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
                if !waiting.isEmpty {
                    Button {
                        Task { busy = "all"; var n = 0, place: String?; for r in waiting { if let p = await store.save(r.id) { n += 1; place = p } }; busy = nil
                            note = n == 0 ? L("Couldn't save these. Check Tenzy may add to Photos in Settings › Apps › Tenzy.") : LF("%1$d saved in %2$@ ✓", n, place ?? "") }
                    } label: { Label(waiting.count == 1 ? L("Save it") : LF("Save all %d", waiting.count), systemImage: "square.and.arrow.down").frame(maxWidth: .infinity) }
                        .primaryButton().disabled(busy != nil).accessibilityIdentifier("customrun-saveall")
                }
                if let note { Text(note).font(HandyFont.caption).foregroundStyle(HandyColor.success).accessibilityIdentifier("customrun-note") }
                ForEach(waiting) { r in row(r) }
                if waiting.isEmpty {
                    Text(saved.isEmpty ? L("Nothing new yet. When it runs and finds something new, it's here.") : L("You've looked at everything this tool made."))
                        .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                }
                if !saved.isEmpty {
                    SectionLabel(text: L("Saved"), icon: "checkmark.circle")
                    ForEach(Array(saved)) { r in row(r) }
                }
            }.padding(HandySpacing.s16)
        }
        .quickLookPreview($looking)
        .accessibilityIdentifier("customrun-page")
        .toolbar(.hidden, for: .navigationBar)
    }

    @ViewBuilder private func row(_ r: CustomRunResult) -> some View {
        let u = store.url(r)
        HStack(spacing: HandySpacing.s12) {
            Button { looking = u } label: { thumb(r, u).frame(width: 72, height: 72).clipShape(RoundedRectangle(cornerRadius: 10)) }
                .buttonStyle(.plain).accessibilityLabel(L("Look at it"))
            VStack(alignment: .leading, spacing: 4) {
                Text(r.made.formatted(date: .abbreviated, time: .shortened)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                if r.saved { Label(LF("Saved in %@", r.savedTo ?? L("Photos")), systemImage: "checkmark.circle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.success).lineLimit(2) }
                else {
                    HStack {
                        Button { Task { busy = r.id; if let p = await store.save(r.id) { note = LF("Saved in %@ ✓", p) } else { note = L("Couldn't save it. Check Tenzy may add to Photos in Settings › Apps › Tenzy.") }; busy = nil } }
                            label: { Text(L("Save")).lineLimit(1) }.secondaryButton().disabled(busy != nil).accessibilityIdentifier("customrun-save")
                        Button { store.skip(r.id) } label: { Text(L("Skip")).lineLimit(1) }.secondaryButton().accessibilityIdentifier("customrun-skip")
                    }
                }
            }
            Spacer(minLength: 0)
        }
        .padding(HandySpacing.s12).background(RoundedRectangle(cornerRadius: 14).fill(HandyColor.surface))
    }

    @ViewBuilder private func thumb(_ r: CustomRunResult, _ u: URL) -> some View {
        if KeepFiles.isVideo(u) { CustomRunVideoThumb(url: u) }
        else if let i = UIImage(contentsOfFile: u.path) { Image(uiImage: i).resizable().scaledToFill() }
        else { ZStack { HandyColor.bg; Image(systemName: r.text != nil ? "text.alignleft" : "doc").font(.title2).foregroundStyle(HandyColor.accent) } }
    }
}

private struct CustomRunVideoThumb: View {
    let url: URL
    @State private var img: UIImage?
    var body: some View {
        ZStack { HandyColor.surface; if let img { Image(uiImage: img).resizable().scaledToFill() }; Image(systemName: "play.circle.fill").foregroundStyle(.white) }
            .task(id: url) { img = await VideoEngine.thumbnail(url, at: 0.5, maxDim: 300) }
    }
}

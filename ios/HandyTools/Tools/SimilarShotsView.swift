import SwiftUI
import Photos

/// Cleaner › Similar shots and Blurry (24 Dec). Not Duplicates: these are different photos. Nothing is ticked, each is shown large, the one
/// Tenzy would keep is only marked, and everything goes to Recently Deleted.
struct SimilarShotsView: View {
    enum Kind: Hashable { case similar, blurry }
    @Environment(\.dismiss) private var dismiss
    @State private var kind = Kind.similar
    @State private var found: ShotFinder.Found?
    @State private var at = 0
    @State private var ticked = Set<String>()
    @State private var progress = 0.0
    @State private var job: Task<Void, Never>?
    @State private var busy = false
    @State private var note: String?
    @State private var stopped = false

    private var sets: [ShotFinder.Set] { found?.sets ?? [] }
    private var items: [PhotoCleaner.Item] { kind == .similar ? sets.flatMap(\.items) : found?.blurry ?? [] }
    private var chosen: [PhotoCleaner.Item] { items.filter { ticked.contains($0.id) } }

    var body: some View {
        ToolPage(title: "Similar & blurry", subtitle: "You look, you choose. Nothing is ticked for you.", footer: chosen.isEmpty ? nil : AnyView(bar), working: busy) {
            Segments(L("Show"), selection: $kind) {
                Text("\(L("Similar shots"))\(found == nil ? "" : " \(sets.count)")").tag(Kind.similar)
                Text("\(L("Blurry"))\(found == nil ? "" : " \(found!.blurry.count)")").tag(Kind.blurry)
            }.accessibilityIdentifier("shots-kind").onChange(of: kind) { _, _ in at = 0 }
            if found == nil {
                ToolProgressBar(value: progress, label: "Looking at your photos, one by one…")
                Button(L("Stop")) { stopped = true; job?.cancel() }.compactButton()
            } else if kind == .similar { similar } else { blurry }
            if let found { checked(found) }
            if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.accent) }
        }
        .task { guard found == nil, job == nil else { return }; start() }
        .onDisappear { job?.cancel() }
    }

    private func start() {
        job = Task {
            let r = await offMain { await ShotFinder.run { p in Task { @MainActor in progress = max(progress, p) } } }
            found = r
        }
    }

    @ViewBuilder private var similar: some View {
        if sets.isEmpty { Label(L("No similar shots found."), systemImage: "checkmark.seal.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success) }
        else {
            let s = sets[min(at, sets.count - 1)]
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                HStack {
                    Text("\(L("Set")) \(min(at, sets.count - 1) + 1) \(L("of")) \(sets.count)").font(HandyFont.bodyStrong).monospacedDigit()
                    Spacer()
                    Button { at = max(0, at - 1) } label: { Image(systemName: "chevron.left").frame(width: 36, height: 36) }.compactButton().disabled(at == 0).accessibilityLabel(L("Back"))
                    Button { at = min(sets.count - 1, at + 1) } label: { Image(systemName: "chevron.right").frame(width: 36, height: 36) }.compactButton().disabled(at >= sets.count - 1).accessibilityLabel(L("Next")).accessibilityIdentifier("shots-next")
                }
                Text(L("Different photos of the same thing. Tap the ones you don't want.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                pairs(s.items, best: s.best, why: s.why)
            }.cardStyle()
        }
    }
    @ViewBuilder private var blurry: some View {
        if items.isEmpty { Label(L("No blurry photos found."), systemImage: "checkmark.seal.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success) }
        else {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L("Nothing in these is sharp. Tap the ones you don't want.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                pairs(items, best: nil, why: "")
            }.cardStyle()
        }
    }
    /// Two across, whole pictures, not cut to squares.
    private func pairs(_ list: [PhotoCleaner.Item], best: String?, why: String) -> some View {
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible())], spacing: 12) {
            ForEach(list) { i in
                BigShot(asset: i.asset, ticked: ticked.contains(i.id), mark: i.id == best ? "\(L("Best")): \(L(why))" : nil) {
                    if ticked.contains(i.id) { ticked.remove(i.id) } else { ticked.insert(i.id) }
                }.swipeCell(i.id, in: "shots").accessibilityIdentifier("shots-photo")
            }
        }.swipeToSelect(list.map(\.id), selected: $ticked, in: "shots")
    }
    private func checked(_ f: ShotFinder.Found) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(String(format: L(stopped ? "Stopped. %d photos were looked at." : "%d photos were looked at."), f.looked))
            if f.unread > 0 { Text(String(format: L("%d are only in iCloud and weren't looked at."), f.unread)) }
            if f.papers > 0 { Text(L("Papers, cards and tickets are left out.")) }
            Text(L("Exact copies are under Duplicates."))
        }.font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
    }
    private var bar: some View {
        VStack(spacing: HandySpacing.s8) {
            Button { delete() } label: {
                Text("\(L("Delete")) \(chosen.count) · \(L("about")) \(PhotoCleaner.format(chosen.reduce(0) { $0 + $1.bytes }))").frame(maxWidth: .infinity)
            }.primaryButton().disabled(busy).accessibilityIdentifier("shots-delete")
            Text(L("iPhone asks first. They stay in Recently Deleted for 30 days.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        }.padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s8).background(HandyColor.surface).overlay(alignment: .top) { Divider() }
    }
    private func delete() {
        let gone = chosen, ids = Swift.Set(gone.map(\.id)); busy = true
        Task {
            let ok = await PhotoCleaner.delete(gone.map(\.asset)); busy = false
            guard ok else { note = "Nothing was deleted."; return }
            found?.blurry.removeAll { ids.contains($0.id) }
            found?.sets = sets.compactMap { s in let left = s.items.filter { !ids.contains($0.id) }; return left.count > 1 ? ShotFinder.Set(items: left, best: s.best, why: s.why) : nil }
            at = min(at, max(0, sets.count - 1)); ticked = []; note = nil
            CleanerIndex.shared.remove(ids: ids); DeletedNote.show(.photos); HandyHaptics.success()
        }
    }
}

private struct BigShot: View {
    let asset: PHAsset, ticked: Bool, mark: String?
    let tap: () -> Void
    @State private var img: UIImage?
    var body: some View {
        Button(action: tap) {
            VStack(alignment: .leading, spacing: 4) {
                ZStack(alignment: .topTrailing) {
                    Group { if let img { Image(uiImage: img).resizable().scaledToFit() } else { HandyColor.surface.aspectRatio(CGFloat(asset.pixelWidth) / CGFloat(max(1, asset.pixelHeight)), contentMode: .fit) } }
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(ticked ? HandyColor.danger : .clear, lineWidth: 4))
                    Image(systemName: ticked ? "trash.circle.fill" : "circle").font(.title2).foregroundStyle(ticked ? HandyColor.danger : .white).shadow(radius: 2).padding(6)
                }
                if let mark { Label(mark, systemImage: "star.fill").font(HandyFont.micro).foregroundStyle(HandyColor.accent).lineLimit(1).minimumScaleFactor(0.8) }
            }.contentShape(Rectangle())
        }
        .buttonStyle(.plain).accessibilityValue(ticked ? L("Ticked to delete") : mark ?? "")
        .task { img = await PhotoFetch.picture(asset, size: CGSize(width: 900, height: 900), cloud: false) }
    }
}

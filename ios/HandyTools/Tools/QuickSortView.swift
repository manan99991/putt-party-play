import SwiftUI
import Photos

/// Quick Sort: tidy your photos one at a time. Swipe right to keep, left to put in the "to delete" pile, Undo any
/// time; at the end, check the pile and delete it in one go (iOS asks, and it all goes to Recently Deleted).
struct QuickSortView: View {
    enum Source: String, CaseIterable, Identifiable {
        case recent, month, free1, free5, screenshots, videos
        var id: String { rawValue }
        var title: String {
            switch self {
            case .recent: return "Quick 20"
            case .month: return "This month"
            case .free1: return "Free 1 GB"
            case .free5: return "Free 5 GB"
            case .screenshots: return "Screenshots"
            case .videos: return "Videos"
            }
        }
        var line: String {
            switch self {
            case .recent: return "Your 20 newest, about five minutes"
            case .month: return "Everything from this month"
            case .free1: return "Biggest first, until 1 GB"
            case .free5: return "Biggest first, until 5 GB"
            case .screenshots: return "Newest screenshots first"
            case .videos: return "Biggest videos first"
            }
        }
        var icon: String {
            switch self {
            case .recent: return "timer"; case .month: return "calendar"; case .free1: return "externaldrive.badge.minus"
            case .free5: return "externaldrive.fill.badge.minus"; case .screenshots: return "camera.viewfinder"; case .videos: return "video.fill"
            }
        }
    }

    @Environment(\.dismiss) private var dismiss
    @State private var source: Source?
    @State private var assets: [String: PHAsset] = [:]
    @State private var sort = QuickSort([])
    @State private var image: UIImage?
    @State private var missing = false      // the picture didn't come: it can be kept or tried again, not deleted unseen
    @State private var drag: CGSize = .zero
    @State private var loading = false
    @State private var reviewing = false
    @State private var thumbs: [String: UIImage] = [:]
    @State private var freed: Int64?

    private let cols = [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)]

    var body: some View {
        NavigationStack {
            VStack(spacing: HandySpacing.s12) {
                if source == nil { pickSource }
                else if loading { Spacer(); BusySpinner(); Text(L("Finding your photos…")).font(HandyFont.caption); Spacer() }
                else if sort.done || reviewing { review }
                else { swipeCard }
            }
            .padding(HandySpacing.gutter)
            .navigationTitle(L("Quick Sort")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() } } }
        }
    }

    private var pickSource: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Text(L("Swipe right to keep, left to delete. Nothing is deleted until you check the pile at the end."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            LazyVGrid(columns: cols, spacing: 8) {
                ForEach(Source.allCases) { s in
                    Button { start(s) } label: {
                        VStack(alignment: .leading, spacing: 6) {
                            Image(systemName: s.icon).font(.nunito(size: 22, weight: .semibold)).foregroundStyle(HandyColor.accent)
                            Text(L(s.title)).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                            Text(L(s.line)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).lineLimit(2).multilineTextAlignment(.leading)
                        }.frame(maxWidth: .infinity, minHeight: 96, alignment: .topLeading).cardStyle(padding: HandySpacing.s12)
                    }.buttonStyle(.plain).accessibilityIdentifier("quicksort-\(s.rawValue)")
                }
            }
            Spacer()
        }
    }

    private var swipeCard: some View {
        VStack(spacing: HandySpacing.s12) {
            HStack {
                Text("\(sort.position + 1) / \(sort.cards.count)").font(HandyFont.caption.monospacedDigit())
                Spacer()
                Button { reviewing = true } label: {
                    Label("\(sort.pile.count) · \(PhotoCleaner.format(sort.pileBytes))", systemImage: "trash")
                }.font(HandyFont.caption).disabled(sort.pile.isEmpty)
            }
            ZStack {
                RoundedRectangle(cornerRadius: 20).fill(HandyColor.accent.opacity(0.06))
                if let image { Image(uiImage: image).resizable().scaledToFit().clipShape(RoundedRectangle(cornerRadius: 20)) }
                else if missing {
                    VStack(spacing: HandySpacing.s8) {
                        Image(systemName: "icloud.slash").font(.nunito(size: 34)).foregroundStyle(HandyColor.textSecondary)
                        Text(L("This one is still in iCloud. Keep it, or try again.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
                        Button(L("Try again")) { load() }.compactButton()
                    }.padding()
                }
                else { BusySpinner() }
                if drag.width > 40 { stamp(L("Keep"), HandyColor.success, .topLeading) }
                if drag.width < -40, image != nil { stamp(L("Delete"), HandyColor.danger, .topTrailing) }
            }
            .frame(maxHeight: .infinity)
            .offset(x: drag.width, y: drag.height * 0.2).rotationEffect(.degrees(Double(drag.width / 25)))
            .gesture(DragGesture().onChanged { drag = $0.translation }.onEnded { v in
                if v.translation.width > 110 { decide(keep: true) } else if v.translation.width < -110, image != nil { decide(keep: false) }
                withAnimation(.spring) { drag = .zero }
            })
            if let c = sort.current { Text(PhotoCleaner.format(c.bytes)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            HStack(spacing: 16) {
                Button { decide(keep: false) } label: { Image(systemName: "trash.fill").font(.title2).frame(width: 64, height: 64) }
                    .buttonStyle(.plain).foregroundStyle(.white).background(Circle().fill(HandyColor.dangerFill)).accessibilityLabel(L("Delete")).disabled(image == nil).opacity(image == nil ? 0.35 : 1)
                Button { withAnimation { sort.undo() }; load() } label: { Image(systemName: "arrow.uturn.backward").font(.title3).frame(width: 52, height: 52) }
                    .buttonStyle(.plain).background(Circle().fill(HandyColor.accent.opacity(0.12))).accessibilityLabel(L("Undo"))
                Button { decide(keep: true) } label: { Image(systemName: "heart.fill").font(.title2).frame(width: 64, height: 64) }
                    .buttonStyle(.plain).foregroundStyle(.white).background(Circle().fill(HandyColor.successFill)).accessibilityLabel(L("Keep"))
            }
        }
    }

    private func stamp(_ s: String, _ c: Color, _ a: Alignment) -> some View {
        Text(s).font(.nunito(size: 30, weight: .heavy)).foregroundStyle(c).padding(10)
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(c, lineWidth: 4)).rotationEffect(.degrees(a == .topLeading ? -12 : 12))
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: a).padding(24)
    }

    private var review: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            if let freed {
                Label(L("Done. You freed about") + " " + PhotoCleaner.format(freed), systemImage: "checkmark.seal.fill").font(HandyFont.title).foregroundStyle(HandyColor.success)
                Button(L("Sort more")) { source = nil; self.freed = nil; reviewing = false }.primaryButton()
                Spacer()
            } else if sort.pile.isEmpty {
                Text(L("Nothing to delete. Everything kept.")).font(HandyFont.title)
                Button(L("Sort more")) { source = nil; reviewing = false }.primaryButton()
                Spacer()
            } else {
                Text(L("Your delete pile") + " · \(sort.pile.count) · " + PhotoCleaner.format(sort.pileBytes)).font(HandyFont.title)
                Text(L("Tap one to keep it after all.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                ScrollView {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 92), spacing: 6)], spacing: 6) {
                        ForEach(sort.pile, id: \.self) { id in
                            Button { withAnimation { sort.restore(id) } } label: {
                                ZStack { Color.gray.opacity(0.15); if let t = thumbs[id] { Image(uiImage: t).resizable().scaledToFill() } }
                                    .frame(height: 92).clipped().clipShape(RoundedRectangle(cornerRadius: 10)).contentShape(RoundedRectangle(cornerRadius: 10))
                            }.buttonStyle(.plain).task { await thumb(id) }
                        }
                    }
                }
                HStack(spacing: 8) {
                    Button(L("Keep all")) { withAnimation { sort.restoreAll() } }.secondaryButton()
                    Button { deletePile() } label: { Label(L("Delete") + " \(sort.pile.count)", systemImage: "trash").frame(maxWidth: .infinity) }.primaryButton()
                }
                if !sort.done { Button(L("Keep sorting")) { reviewing = false }.textButton().frame(maxWidth: .infinity) }
                Text(L("iPhone asks you to confirm. Everything goes to Recently Deleted for 30 days, so nothing is lost by mistake."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func start(_ s: Source) {
        source = s; loading = true; image = nil
        Task {
            let found = Self.fetch(s)
            assets = Dictionary(found.map { ($0.localIdentifier, $0) }, uniquingKeysWith: { a, _ in a })
            var cards = found.map { QuickSort.Card(id: $0.localIdentifier, bytes: PhotoCleaner.estimatedBytes(of: $0)) }
            if s == .free1 { cards = QuickSort.goal(cards, bytes: 1_000_000_000) }
            if s == .free5 { cards = QuickSort.goal(cards, bytes: 5_000_000_000) }
            if s == .videos { cards.sort { $0.bytes > $1.bytes } }
            sort = QuickSort(cards)
            loading = false
            load()
        }
    }

    static func fetch(_ s: Source) -> [PHAsset] {
        let o = PHFetchOptions()
        o.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        var type: PHAssetMediaType? = .image
        switch s {
        case .recent: o.fetchLimit = 20
        case .month:
            let start = Calendar.current.date(from: Calendar.current.dateComponents([.year, .month], from: Date()))!
            o.predicate = NSPredicate(format: "creationDate >= %@", start as NSDate); type = nil
        case .free1, .free5: o.fetchLimit = 4000; type = nil
        case .screenshots: o.predicate = NSPredicate(format: "(mediaSubtypes & %d) != 0", PHAssetMediaSubtype.photoScreenshot.rawValue); o.fetchLimit = 500
        case .videos: type = .video; o.fetchLimit = 1000
        }
        let r = type.map { PHAsset.fetchAssets(with: $0, options: o) } ?? PHAsset.fetchAssets(with: o)
        var out: [PHAsset] = []
        r.enumerateObjects { a, _, _ in out.append(a) }
        return out
    }

    private func decide(keep: Bool) {
        withAnimation(.easeOut(duration: 0.2)) { if keep { sort.keep() } else { sort.delete() } }
        load()
    }

    private func load() {
        image = nil; missing = false
        guard let c = sort.current, let a = assets[c.id] else { return }
        let id = c.id
        Task { let img = await PhotoFinder.image(a, side: 1400); if sort.current?.id == id { image = img; missing = img == nil } }
    }

    private func thumb(_ id: String) async {
        guard thumbs[id] == nil, let a = assets[id] else { return }
        thumbs[id] = await PhotoFinder.image(a, side: 240)
    }

    private func deletePile() {
        let list = sort.pile.compactMap { assets[$0] }
        let bytes = sort.pileBytes
        Task {
            if await PhotoCleaner.delete(list) {
                freed = bytes
                sort.restoreAll()
                DeletedNote.show(.photos)
            }
        }
    }
}

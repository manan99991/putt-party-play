import SwiftUI
import Photos
import PhotosUI
import UIKit

/// Tenzy's own grid for picking SEVERAL photos or videos (26 Dec, Manan, on Apple's "Select up to 20 videos" sheet: "When I slide my
/// fingers on here, why are multiple files not selected? I have to tap each one individually"). Start on a thumbnail and slide a finger
/// across: every item from there to the finger is ticked (slide back to untick); near the top or bottom edge the grid scrolls on by
/// itself. Suggestions for the tool on top, filters (Photos, Videos, Screenshots, Largest), a count and the limit. With limited access the
/// allowed items show with "Add more photos"; Apple's picker is used only when access is refused.
///
/// `TenzyPhotosPicker` takes the same arguments as SwiftUI's `PhotosPicker` and hands back the same `PhotosPickerItem`s (made from the
/// library items' identifiers), so every tool's loading code stays as it is.
struct TenzyPhotosPicker<Label: View>: View {
    @Binding var selection: [PhotosPickerItem]
    var maxSelectionCount: Int? = nil
    var selectionBehavior: PhotosPickerSelectionBehavior = .default
    var matching: PHPickerFilter? = nil
    var photoLibrary: PHPhotoLibrary = .shared()
    /// What the tool is looking for, for the "Suggested for this tool" row. nil: no suggestions.
    var kind: PhotoFinder.Kind? = nil
    @ViewBuilder var label: () -> Label
    @State private var open = false
    @State private var system = false

    init(selection: Binding<[PhotosPickerItem]>, maxSelectionCount: Int? = nil, selectionBehavior: PhotosPickerSelectionBehavior = .default,
         matching: PHPickerFilter? = nil, photoLibrary: PHPhotoLibrary = .shared(), kind: PhotoFinder.Kind? = nil, @ViewBuilder label: @escaping () -> Label) {
        _selection = selection; self.maxSelectionCount = maxSelectionCount; self.selectionBehavior = selectionBehavior
        self.matching = matching; self.photoLibrary = photoLibrary; self.kind = kind; self.label = label
    }

    private var limit: Int { (maxSelectionCount ?? 1) <= 0 ? 999 : (maxSelectionCount ?? 1) }

    var body: some View {
        Button {
            Task { @MainActor in
                var a = PHPhotoLibrary.authorizationStatus(for: .readWrite)
                if a == .notDetermined { a = await PHPhotoLibrary.requestAuthorization(for: .readWrite) }
                if a == .authorized || a == .limited { open = true } else { system = true }
            }
        } label: { label() }
        .sheet(isPresented: $open) {
            TenzyMediaGrid(maxCount: limit, media: MediaKinds(matching), kind: kind) { ids in
                selection = ids.map { PhotosPickerItem(itemIdentifier: $0) }
            }
        }
        // Access refused: Apple's own picker still lets them choose (it needs no access).
        .photosPicker(isPresented: $system, selection: $selection, maxSelectionCount: maxSelectionCount, selectionBehavior: selectionBehavior,
                      matching: matching, photoLibrary: photoLibrary)
    }
}

/// Which kinds of item a picker shows.
struct MediaKinds: Equatable {
    var photos = true, videos = true, screenshotsOnly = false
    init(photos: Bool = true, videos: Bool = true, screenshotsOnly: Bool = false) { self.photos = photos; self.videos = videos; self.screenshotsOnly = screenshotsOnly }
    init(_ f: PHPickerFilter?) {
        guard let f else { return }
        if f == .videos { photos = false } else if f == .images || f == .livePhotos { videos = false }
        else if f == .screenshots { videos = false; screenshotsOnly = true }
    }
}

enum MediaFilter: String, CaseIterable, Identifiable {
    case all = "All", photos = "Photos", videos = "Videos", screenshots = "Screenshots", largest = "Largest"
    var id: String { rawValue }
}

final class LibraryWatch: NSObject, PHPhotoLibraryChangeObserver, ObservableObject {
    @Published var tick = 0
    override init() { super.init(); PHPhotoLibrary.shared().register(self) }
    deinit { PHPhotoLibrary.shared().unregisterChangeObserver(self) }
    func photoLibraryDidChange(_ changeInstance: PHChange) { DispatchQueue.main.async { self.tick += 1 } }
}

struct TenzyMediaGrid: View {
    let maxCount: Int
    let media: MediaKinds
    var kind: PhotoFinder.Kind? = nil
    let done: ([String]) -> Void
    @Environment(\.dismiss) private var dismiss
    @StateObject private var watch = LibraryWatch()
    @StateObject private var finder = PhotoFinderModel()
    @State private var assets: [PHAsset] = []
    @State private var sizes: [String: Int64] = [:]
    @State private var filter = MediaFilter.all
    @State private var picked: [String] = []
    @State private var frames: [String: CGRect] = [:]
    @State private var swipeFrom: Int?
    @State private var swipeBase: [String] = []
    @State private var swipeAdds = true
    @State private var finger: CGPoint?
    @State private var scroll = ScrollPosition(edge: .top)
    @State private var offset: CGFloat = 0
    @State private var viewport: CGFloat = 0
    @State private var gridTop: CGFloat = 0
    @State private var edgeRun: Task<Void, Never>?
    @State private var access = PHPhotoLibrary.authorizationStatus(for: .readWrite)
    @State private var trace = ""

    private let cols = Array(repeating: GridItem(.flexible(), spacing: 4), count: 4)
    private var filters: [MediaFilter] {
        if media.screenshotsOnly { return [.all, .largest] }
        var f: [MediaFilter] = [.all]
        if media.photos && media.videos { f += [.photos, .videos] }
        if media.photos { f.append(.screenshots) }
        return f + [.largest]
    }
    private var shown: [PHAsset] {
        switch filter {
        case .all: return assets
        case .photos: return assets.filter { $0.mediaType == .image && !$0.mediaSubtypes.contains(.photoScreenshot) }
        case .videos: return assets.filter { $0.mediaType == .video }
        case .screenshots: return assets.filter { $0.mediaSubtypes.contains(.photoScreenshot) }
        case .largest: return assets.sorted { (sizes[$0.localIdentifier] ?? 0) > (sizes[$1.localIdentifier] ?? 0) }
        }
    }
    private var noun: String { media.photos && media.videos ? "items" : (media.videos ? "videos" : "photos") }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                    Text(maxCount > 1 ? L("Tap, or slide a finger across to pick several at once. Slide back to unpick.") : L("Tap one to use it."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    if access == .limited { limitedCard }
                    if let kind, kind != .any, kind != .photo, !suggested.isEmpty { suggestions(kind) }
                    // The filters laid out on the page (never a sideways scroller).
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 96), spacing: 6)], spacing: 6) {
                        ForEach(filters) { f in HChip(text: L(f.rawValue), selected: filter == f) { filter = f; if f == .largest { measure() } } }
                    }
                    grid
                }
                .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s12)
                .coordinateSpace(name: "media-scroll")
            }
            .scrollPosition($scroll)
            .onScrollGeometryChange(for: CGSize.self) { CGSize(width: $0.contentOffset.y, height: $0.containerSize.height) } action: { _, g in offset = g.width; viewport = g.height }
            .background(HandyColor.bg)
            .safeAreaInset(edge: .bottom) { bottomBar }
            .navigationTitle(L(media.videos && !media.photos ? "Choose videos" : "Choose photos")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Cancel")) { dismiss() } } }
            .task(id: watch.tick) {
                // UI tests: twelve photos in the library, so a swipe across six has room.
                if Launch.uitest, Launch.args.contains("-seedmany") { await Self.seedMany() }
                load()
            }
            .task { if let kind, kind != .any, kind != .photo { finder.start(kind, limit: 200) } }
            .onDisappear { finder.stop(); edgeRun?.cancel() }
        }
    }

    /// Twelve plain coloured squares, saved once (UI tests only).
    static func seedMany() async {
        let key = "uitest.seededMany"
        guard !UserDefaults.standard.bool(forKey: key) else { return }
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        let shots = (0..<12).map { k in UIGraphicsImageRenderer(size: CGSize(width: 600, height: 600), format: f).image { ctx in
            UIColor(hue: CGFloat(k) / 12, saturation: 0.7, brightness: 0.85, alpha: 1).setFill(); ctx.fill(CGRect(x: 0, y: 0, width: 600, height: 600))
            ("\(k + 1)" as NSString).draw(at: CGPoint(x: 220, y: 200), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 160), .foregroundColor: UIColor.white]) } }
        do { try await PHPhotoLibrary.shared().performChanges { for i in shots { PHAssetChangeRequest.creationRequestForAsset(from: i) } }; UserDefaults.standard.set(true, forKey: key) } catch {}
    }

    private var suggested: [PHAsset] { Array(finder.matches.prefix(8)) }

    private func suggestions(_ kind: PhotoFinder.Kind) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(L("Suggested for this tool")).font(HandyFont.bodyStrong)
            Text(L(kind.title)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            LazyVGrid(columns: cols, spacing: 4) { ForEach(suggested, id: \.localIdentifier) { a in cell(a, tag: "media-suggested") } }
        }
    }

    private var limitedCard: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(L("Tenzy can only see the photos you've shared with it.")).font(HandyFont.caption).fixedSize(horizontal: false, vertical: true)
            Button {
                guard let top = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow?.rootViewController }).first else { return }
                var vc = top; while let p = vc.presentedViewController { vc = p }
                PHPhotoLibrary.shared().presentLimitedLibraryPicker(from: vc)
            } label: { Label(L("Add more photos"), systemImage: "plus.circle").frame(maxWidth: .infinity) }
            .secondaryButton().accessibilityIdentifier("media-add-more")
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    private var grid: some View {
        let items = shown
        return LazyVGrid(columns: cols, spacing: 4) {
            ForEach(items, id: \.localIdentifier) { a in
                cell(a, tag: "media-cell").background(GeometryReader { g in
                    Color.clear.preference(key: CellFrames.self, value: [a.localIdentifier: g.frame(in: .named("media-grid"))])
                })
            }
        }
        .background(GeometryReader { g in Color.clear.onAppear { gridTop = g.frame(in: .named("media-scroll")).minY } })
        .coordinateSpace(name: "media-grid")
        .onPreferenceChange(CellFrames.self) { frames = $0 }
        .gesture(SwipeSelect(enabled: maxCount > 1, space: "media-grid", began: { swipe(at: $0, first: true) }, moved: { swipe(at: $0, first: false) },
                             ended: { swipeFrom = nil; finger = nil; edgeRun?.cancel(); edgeRun = nil }))
    }

    private func cell(_ a: PHAsset, tag: String) -> some View {
        let on = picked.contains(a.localIdentifier)
        return Button {
            if maxCount == 1 { finish([a.localIdentifier]); return }
            if on { picked.removeAll { $0 == a.localIdentifier } } else if picked.count < maxCount { picked.append(a.localIdentifier) }
            else { CopyToast.shared.notice(String(format: L("You can pick up to %d at a time."), maxCount), icon: "info.circle") }
        } label: {
            PhotoThumb(asset: a)
                .overlay(alignment: .bottomLeading) {
                    if a.mediaType == .video {
                        Text(VideoFacts.clock(a.duration)).font(HandyFont.micro.monospacedDigit()).foregroundStyle(.white).padding(4).shadow(radius: 2)
                    }
                }
                .overlay(alignment: .topTrailing) {
                    if maxCount > 1 {
                        Image(systemName: on ? "checkmark.circle.fill" : "circle").font(.nunito(size: 20))
                            .foregroundStyle(on ? HandyColor.accent : .white).shadow(radius: 2).padding(4)
                    }
                }
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(on ? HandyColor.accent : .clear, lineWidth: 3))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(L(a.mediaType == .video ? "Video" : "Photo"))
        .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
        .accessibilityIdentifier(tag)
    }

    private var bottomBar: some View {
        VStack(spacing: HandySpacing.s8) {
            Text("\(picked.count) \(L("of")) \(maxCount >= 999 ? L("any number") : String(maxCount)) \(L(noun)) \(L("picked"))")
                .font(HandyFont.caption.monospacedDigit()).foregroundStyle(HandyColor.textSecondary)
                .accessibilityIdentifier("media-count").accessibilityValue("\(picked.count)")
            if maxCount > 1 {
                Button { finish(picked) } label: { Text("\(L("Use")) \(picked.count)").frame(maxWidth: .infinity) }
                    .primaryButton().disabled(picked.isEmpty).accessibilityIdentifier("media-use").accessibilityValue(Launch.uitest ? trace : "")
            }
        }
        .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s8)
        .background(.ultraThinMaterial)
    }

    private func load() {
        access = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        let o = PHFetchOptions()
        o.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        o.fetchLimit = 4000
        var types: [Int] = []
        if media.photos { types.append(PHAssetMediaType.image.rawValue) }
        if media.videos { types.append(PHAssetMediaType.video.rawValue) }
        o.predicate = media.screenshotsOnly
            ? NSPredicate(format: "(mediaSubtypes & %d) != 0", PHAssetMediaSubtype.photoScreenshot.rawValue)
            : NSPredicate(format: "mediaType IN %@", types)
        var out: [PHAsset] = []
        PHAsset.fetchAssets(with: o).enumerateObjects { a, _, _ in out.append(a) }
        assets = out
        picked = picked.filter { id in out.contains { $0.localIdentifier == id } }
    }

    /// The file sizes, for Largest (the first 1,500 items; reading a size is quick but not free).
    private func measure() {
        let todo = assets.prefix(1500).filter { sizes[$0.localIdentifier] == nil }
        guard !todo.isEmpty else { return }
        Task.detached(priority: .userInitiated) {
            var got: [String: Int64] = [:]
            for a in todo { got[a.localIdentifier] = PHAssetResource.assetResources(for: a).compactMap { $0.value(forKey: "fileSize") as? Int64 }.reduce(0, +) }
            let g = got
            await MainActor.run { sizes.merge(g) { $1 } }
        }
    }

    /// The swipe: every item from where it started to where the finger is gets the start's new state.
    private func swipe(at p: CGPoint, first: Bool) {
        finger = p
        let ids = shown.map(\.localIdentifier)
        guard let here = nearest(p, ids, within: first ? .infinity : 60) else { autoScroll(p); return }
        if first || swipeFrom == nil { swipeFrom = here; swipeBase = picked; swipeAdds = !picked.contains(ids[here]) }
        guard let from = swipeFrom else { return }
        let span = ids[min(from, here)...max(from, here)]
        let before = picked.count
        if swipeAdds { var next = swipeBase; for id in span where !next.contains(id) && next.count < maxCount { next.append(id) }; picked = next }
        else { picked = swipeBase.filter { !span.contains($0) } }
        if picked.count != before { HandyHaptics.light() }
        if Launch.uitest { trace = "from \(from) to \(here) picked \(picked.count)" }
        autoScroll(p)
    }

    /// Near the top or bottom edge, the grid scrolls on by itself while the finger stays there, and the swipe keeps picking.
    private func autoScroll(_ p: CGPoint) {
        let y = p.y + gridTop - offset            // where the finger is on screen, within the scrolling area
        let step: CGFloat = y > viewport - 80 ? 14 : (y < 80 ? -14 : 0)
        guard step != 0 else { edgeRun?.cancel(); edgeRun = nil; return }
        guard edgeRun == nil else { return }
        edgeRun = Task { @MainActor in
            while !Task.isCancelled, swipeFrom != nil, let f = finger {
                let target = max(0, offset + step)
                scroll.scrollTo(y: target)
                let moved = target - offset
                try? await Task.sleep(for: .milliseconds(30))
                // The content moved under a still finger: the finger is now over the items further on.
                let next = CGPoint(x: f.x, y: f.y + moved)
                finger = next
                let ids = shown.map(\.localIdentifier)
                if let here = nearest(next, ids, within: 60), let from = swipeFrom {
                    let span = ids[min(from, here)...max(from, here)]
                    if swipeAdds { var n = swipeBase; for id in span where !n.contains(id) && n.count < maxCount { n.append(id) }; picked = n }
                    else { picked = swipeBase.filter { !span.contains($0) } }
                }
                if moved == 0 { break }
            }
            edgeRun = nil
        }
    }

    private func nearest(_ p: CGPoint, _ ids: [String], within limit: CGFloat) -> Int? {
        var best: (i: Int, d: CGFloat)?
        for (i, id) in ids.enumerated() {
            guard let f = frames[id] else { continue }
            let dx = max(f.minX - p.x, 0, p.x - f.maxX), dy = max(f.minY - p.y, 0, p.y - f.maxY)
            let d = dx * dx + dy * dy
            if d == 0 { return i }
            if d < (best?.d ?? .infinity) { best = (i, d) }
        }
        guard let best, best.d < limit * limit else { return nil }
        return best.i
    }

    private func finish(_ ids: [String]) {
        guard !ids.isEmpty else { return }
        dismiss()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { done(ids) }
    }
}

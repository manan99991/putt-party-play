import SwiftUI
import Photos

/// Cleaner — find screenshots, large videos and near-duplicate photos & videos, and remove the ones
/// you pick. Scanning is on-device; deletion always goes through iOS's own "Delete N items?" sheet.
/// Duplicates are pre-scanned in the background (see CleanerIndex) so the tab is ready on open.
struct CleanerView: View {
    private enum Cat: Int, CaseIterable { case screenshots, videos, duplicates
        var title: String { L(["Screenshots", "Large videos", "Duplicates"][rawValue]) } }

    @ObservedObject private var index = CleanerIndex.shared

    @State private var cat: Cat = .screenshots
    @State private var quickSort = false
    @State private var shots = false
    @State private var authorized = PhotoCleaner.authorized
    @State private var items: [PhotoCleaner.Item] = []     // screenshots / large videos (cheap, on-demand)
    @State private var selected: Set<String> = []
    // Drag-to-select: turn on "Select", then sweep a finger across thumbnails, like Photos.
    @State private var selecting = false
    @State private var cellFrames: [String: CGRect] = [:]
    @State private var localScanning = false
    @State private var sortBySize = true                   // largest first — what you want when freeing space
    @State private var videoKind = PhotoCleaner.VideoKind.large
    @State private var busy = false
    @State private var note: String?
    @State private var extraRows: [PhotoCleaner.PlanRow] = []     // bursts, old screenshots, videos sent to you
    @State private var planOff: Set<String> = ["sent"]        // someone sent these to you: only you can say they can go
    @State private var shotsLooking = false
    @State private var shotsUnread = 0   // old screenshots not looked at yet: never in the plan
    @State private var notChecked: Set<String> = []
    @State private var planTask: Task<Void, Never>?
    @State private var freeBefore: Int64?
    @State private var cleanedBytes: Int64 = 0
    // "Keep only my newest N screenshots" — starts at the number the screenshot alert watches for.
    @State private var keepN = Int(AlertStore.rule(.screenshots)?.limit ?? 100)
    @State private var keepCustom = ""
    @State private var keepFavourites = true
    // Screenshots can be looked at three ways; "No people" / "With people" come from an on-device face check.
    private enum ShotView: Int, CaseIterable { case all, noPeople, withPeople }
    @State private var shotView: ShotView = .all
    @State private var hasPeople: [String: Bool] = [:]
    @State private var peopleTask: Task<Void, Never>?
    @State private var peopleChecking = false

    // MARK: derived

    private var groups: [[PhotoCleaner.Item]] { index.duplicates ?? [] }
    private var isScanning: Bool { cat == .duplicates ? (index.scanning && groups.isEmpty) : localScanning }

    /// What the screenshots tab shows: everything, or only the ones without / with people (once checked).
    private var shownItems: [PhotoCleaner.Item] {
        guard cat == .screenshots else { return items }
        switch shotView {
        case .all: return items
        case .noPeople: return items.filter { hasPeople[$0.id] == false }
        case .withPeople: return items.filter { hasPeople[$0.id] == true }
        }
    }
    private func shotCount(_ v: ShotView) -> Int {
        switch v {
        case .all: return items.count
        case .noPeople: return items.filter { hasPeople[$0.id] == false }.count
        case .withPeople: return items.filter { hasPeople[$0.id] == true }.count
        }
    }
    private var sortedItems: [PhotoCleaner.Item] {
        sortBySize ? shownItems.sorted { $0.bytes > $1.bytes } : shownItems     // items arrive newest-first
    }
    private func groupBytes(_ g: [PhotoCleaner.Item]) -> Int64 { g.reduce(Int64(0)) { $0 + $1.bytes } }
    private var sortedGroups: [[PhotoCleaner.Item]] {
        sortBySize ? groups.sorted { groupBytes($0) > groupBytes($1) } : groups
    }

    private var all: [PhotoCleaner.Item] { cat == .duplicates ? groups.flatMap { $0 } : shownItems }
    /// What a delete removes: exactly what's ticked. Tenzy suggests the extra copies; ticking every copy of a picture
    /// deletes every copy (Manan, 26 Nov: "they can delete every copy if they decide to choose all the copies").
    /// Copies that will stay although they're ticked, because every copy of that photo is.
    private var staying: Int { cat == .duplicates ? groups.filter { g in g.allSatisfy { selected.contains($0.id) } }.count : 0 }
    private var selectedItems: [PhotoCleaner.Item] { all.filter { selected.contains($0.id) } }
    private var reclaim: Int64 { selectedItems.reduce(Int64(0)) { $0 + $1.bytes } }
    private var totalBytes: Int64 { all.reduce(Int64(0)) { $0 + $1.bytes } }
    /// What "Select all" ticks: in Duplicates every copy but the one that stays.
    private var tickable: [PhotoCleaner.Item] { cat == .duplicates ? groups.flatMap { $0.dropFirst() } : all.filter { !notChecked.contains($0.id) } }
    private var allSelected: Bool { let can = tickable; return !can.isEmpty && can.allSatisfy { selected.contains($0.id) } }

    // MARK: body

    var body: some View {
        let footer: AnyView? = (authorized && !all.isEmpty && !isScanning) ? AnyView(actionBar) : nil
        return ToolPage(title: "Cleaner",
                        subtitle: "How much space you can free, biggest wins first — one tap clears it, keeping the best of every set. iPhone confirms every delete.",
                        footer: footer, working: busy) {
            HowTo("cleaner", [
                "Open it and it finds the safe wins for you — duplicate copies you can clear in one tap.",
                "Below that, review screenshots and big videos; tap to pick, or Select + drag across a run.",
                "Delete when ready — iOS always asks you to confirm, and items go to Recently Deleted for 30 days.",
            ])
            ReclaimDoor()
            if !authorized {
                authGate
            } else {
                cleanupHero
                Button { quickSort = true } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "hand.draw.fill").font(.nunito(size: 24, weight: .semibold)).foregroundStyle(HandyColor.onAccent)
                            .frame(width: 44, height: 44).background(RoundedRectangle(cornerRadius: 12).fill(HandyColor.accent))
                        VStack(alignment: .leading, spacing: 2) {
                            Text(L("Quick Sort: swipe to tidy")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                            Text(L("Keep or delete one photo at a time, or free 1 GB biggest first")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
                        }
                        Spacer(minLength: 0)
                        Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                    }.cardStyle(padding: HandySpacing.s12)
                }.buttonStyle(.plain).accessibilityIdentifier("cleaner-quicksort")
                .fullScreenCover(isPresented: $quickSort) { QuickSortView() }
                Button { shots = true } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "square.on.square.dashed").font(.nunito(size: 24, weight: .semibold)).foregroundStyle(HandyColor.onAccent)
                            .frame(width: 44, height: 44).background(RoundedRectangle(cornerRadius: 12).fill(HandyColor.accent))
                        VStack(alignment: .leading, spacing: 2) {
                            Text(L("Similar shots and blurry photos")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                            Text(L("See them large, side by side. You choose.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
                        }
                        Spacer(minLength: 0)
                        Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                    }.cardStyle(padding: HandySpacing.s12)
                }.buttonStyle(.plain).accessibilityIdentifier("cleaner-shots")
                .fullScreenCover(isPresented: $shots) { NavigationStack { SimilarShotsView() } }
                DisclosureGroup {
                    VStack(spacing: HandySpacing.s8) {
                        SmartAlertCard(kind: .screenshots)
                        SmartAlertCard(kind: .lowSpace)
                        SmartAlertCard(kind: .bigVideos)
                    }.padding(.top, HandySpacing.s8)
                } label: { Label(L("Notify me when it's time to clean up"), systemImage: "bell.badge").font(HandyFont.bodyStrong) }
                .tint(HandyColor.accent)
                Segments(L(""), selection: $cat) { ForEach(Cat.allCases, id: \.rawValue) { Text($0.title).tag($0) } }
                    .onChange(of: cat) { _, _ in refreshForCat() }

                if cat == .videos {
                    Segments(L("Source"), selection: $videoKind) {
                        Text(L("Large")).tag(PhotoCleaner.VideoKind.large)
                        Text(L("Received")).tag(PhotoCleaner.VideoKind.received)
                        Text(L("Screen recordings")).tag(PhotoCleaner.VideoKind.screen)
                    }
                    .onChange(of: videoKind) { _, _ in selected = []; scanLocal() }
                    Text(L("Received = saved, downloaded or forwarded to you — not recorded on this phone."))
                        .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                }

                if isScanning {
                    scanningView
                } else {
                    if cat == .screenshots && !items.isEmpty { shotViewPicker }
                    if cat == .screenshots && shotView == .all && !items.isEmpty { keepNewestCard }
                    content
                }
                if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.accent) }
            }
        }
        .onAppear {
            // UI tests and the promo film (-seeddupes): three photos saved twice each, so Duplicates has copies to show.
            if Launch.uitest, Launch.args.contains("-seeddupes") {
                Task { await Self.seedDupes(); CleanerIndex.shared.rescan(); refreshForCat(); loadPlan() }
                return
            }
            if authorized { CleanerIndex.shared.prewarm(); refreshForCat(); loadPlan() }
        }
        .onChange(of: index.duplicates) { _, _ in if cat == .duplicates { preselectDuplicateExtras() } }
        .onDisappear { peopleTask?.cancel(); planTask?.cancel() }
    }

    // MARK: hero — the safe win, done for you

    /// Duplicate copies that are safe to clear automatically: every copy except the one we keep.
    private var safeDupExtras: [PhotoCleaner.Item] { (index.duplicates ?? []).flatMap { $0.dropFirst() } }
    private var safeReclaim: Int64 { safeDupExtras.reduce(Int64(0)) { $0 + $1.bytes } }

    /// Everything worth clearing, biggest first: duplicate copies (one of each kept), burst frames (the best kept),
    /// screenshots older than a month, videos other people sent. Favourites are never in it.
    private var planRows: [PhotoCleaner.PlanRow] {
        PhotoCleaner.plan([PhotoCleaner.PlanRow(id: "dups", title: "Duplicate copies", why: "The best copy of each is kept", items: safeDupExtras.filter { !$0.asset.isFavorite })] + extraRows)
    }
    private var planIncluded: [PhotoCleaner.Item] { planRows.filter { !planOff.contains($0.id) }.flatMap(\.items) }
    private var planBytes: Int64 { planIncluded.reduce(0) { $0 + $1.bytes } }

    private func loadPlan() {
        guard authorized else { return }
        // 26 Dec: asking iOS for free space can take seconds (log: 2 s freeze opening Free up space) — off the main thread.
        Task { @MainActor in freeBefore = await OffPool.run { PhotoCleaner.freeBytes() } }
        planTask?.cancel()
        planTask = Task(priority: .utility) {
            let (b, old, sent) = await offMain { (PhotoCleaner.bursts(), PhotoCleaner.oldScreenshots(), PhotoCleaner.videos(receivedOnly: true)) }
            let extras = b.flatMap(\.extras), open = await SmartTidy.opens(extras.map { SweepPhoto($0.asset) })
            func rows(_ shots: [PhotoCleaner.Item]) -> [PhotoCleaner.PlanRow] { [
                PhotoCleaner.PlanRow(id: "bursts", title: "Extra burst shots", why: b.isEmpty ? "" : "Keeping one of each burst — \(b.first!.why)", items: extras.filter { open.contains($0.id) }),
                PhotoCleaner.PlanRow(id: "oldshots", title: "Screenshots older than a month", why: "People, receipts, tickets and favourites left alone", items: shots),
                PhotoCleaner.PlanRow(id: "sent", title: "Videos sent to you", why: "Look at them first, then switch this on", items: sent),
            ] }
            extraRows = rows([])
            // The same rule as the Tidy up autorun: looked at, one by one, before it may go. Two hundred at a time, so the total grows as you watch.
            guard !old.isEmpty else { return }
            shotsLooking = true; shotsUnread = old.count
            var cache = await offMain { PhotoFinder.loadCache() }, clutter: [PhotoCleaner.Item] = [], unread = 0
            for from in stride(from: 0, to: old.count, by: 200) {
                let part = Array(old[from..<min(from + 200, old.count)])
                var gentle = PhotoSweep.Limits(); gentle.atOnce = 2; gentle.cloudAll = 0
                let r = await SmartTidy.sort(part.map { SweepPhoto($0.asset) }, cache: cache, limits: gentle)
                cache = r.cache; let keep = cache; await offMain { PhotoFinder.saveCache(keep) }
                if Task.isCancelled { return }
                clutter += part.filter { r.clutter.contains($0.id) }; unread += r.unread.count
                extraRows = rows(clutter); shotsUnread = unread + (old.count - from - part.count)
            }
            shotsLooking = false
        }
    }

    @ViewBuilder private var cleanupHero: some View {
        let rows = planRows
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if let freeBefore {
                Text("\(L("Free on your phone now:")) \(PhotoCleaner.format(freeBefore))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            if index.scanning && rows.isEmpty {
                ToolProgressBar(label: "Finding space you can free…")
            } else if rows.isEmpty {
                Label(L("Nothing safe to clear — your library's already tidy."), systemImage: "checkmark.seal.fill")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.success)
            } else {
                Text("\(L("Free about")) \(PhotoCleaner.format(planBytes))").font(.system(size: 28, weight: .bold, design: .rounded))
                    .accessibilityIdentifier("cleaner-plan-total")
                Text(L("Biggest wins first. Switch off anything you want to keep.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                ForEach(rows) { r in
                    Toggle(isOn: Binding(get: { !planOff.contains(r.id) }, set: { on in if on { planOff.remove(r.id) } else { planOff.insert(r.id) } })) {
                        VStack(alignment: .leading, spacing: 1) {
                            Text("\(L(r.title)) · \(r.items.count)").font(HandyFont.body.weight(.semibold))
                            Text("\(PhotoCleaner.format(r.bytes))\(r.why.isEmpty ? "" : " · " + L(r.why))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }.tint(HandyColor.accent)
                }
                if shotsUnread > 0 {
                    Text(shotsLooking ? String(format: L("Looking at %d older screenshots…"), shotsUnread) : String(format: L("%d screenshots not checked yet: still in iCloud. They stay."), shotsUnread))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("cleaner-unread")
                }
                Button { cleanPlan() } label: {
                    HStack { if busy { BusySpinner().tint(.white) }
                        Label("\(L("Clean")) \(planIncluded.count) \(L(planIncluded.count == 1 ? "item" : "items"))", systemImage: "sparkles") }.frame(maxWidth: .infinity)
                }.primaryButton().disabled(busy || planIncluded.isEmpty).accessibilityIdentifier("cleaner-plan-clean")
                Text(L("iPhone asks you to confirm. Everything goes to Recently Deleted for 30 days, so nothing is lost by mistake."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            if cleanedBytes > 0 {
                VStack(alignment: .leading, spacing: 4) {
                    Label("\(L("Cleared about")) \(PhotoCleaner.format(cleanedBytes))", systemImage: "checkmark.circle.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success)
                    if let freeBefore { Text("\(L("Free space")): \(PhotoCleaner.format(freeBefore)) → \(L("about")) \(PhotoCleaner.format(freeBefore + cleanedBytes)) \(L("once Recently Deleted is emptied"))").font(HandyFont.caption) }
                    Text(L("To get the space back now: Photos → Albums → Recently Deleted → Select → Delete All.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    Button(L("Open Photos")) { if let u = URL(string: "photos-redirect://") { UIApplication.shared.open(u) } }.textButton()
                }.padding(.top, 4)
            }
        }.cardStyle()
    }

    private func cleanPlan() {
        let items = planIncluded
        guard !items.isEmpty else { return }
        let ids = Set(items.map(\.id))
        let freed = items.reduce(Int64(0)) { $0 + $1.bytes }
        busy = true
        Task {
            let ok = await PhotoCleaner.delete(items.map(\.asset))
            await MainActor.run {
                busy = false
                guard ok else { note = "Nothing was deleted."; return }
                CleanerIndex.shared.remove(ids: ids)
                selected.subtract(ids)
                extraRows = extraRows.map { PhotoCleaner.PlanRow(id: $0.id, title: $0.title, why: $0.why, items: $0.items.filter { !ids.contains($0.id) }) }
                cleanedBytes += freed
                DeletedNote.show(.photos)
                HandyHaptics.success()
            }
        }
    }

    // MARK: screenshots: all / no people / with people

    private var shotViewPicker: some View {
        VStack(alignment: .leading, spacing: 6) {
            Segments(L("Show"), selection: $shotView) {
                Text("\(L("All")) \(shotCount(.all))").tag(ShotView.all)
                Text("\(L("No people")) \(peopleChecking ? "…" : "\(shotCount(.noPeople))")").tag(ShotView.noPeople)
                Text("\(L("People")) \(peopleChecking ? "…" : "\(shotCount(.withPeople))")").tag(ShotView.withPeople)
            }
            .onChange(of: shotView) { _, _ in autoSelect() }
            .accessibilityIdentifier("shot-view")
            if peopleChecking {
                let done = items.filter { hasPeople[$0.id] != nil || notChecked.contains($0.id) }.count
                HStack(spacing: 6) {
                    ProgressView(value: Double(done), total: Double(max(1, items.count)))
                    Text("\(L("Checking for people")) \(done)/\(items.count)").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                }
            } else if shotView != .all {
                Text(L(shotView == .noPeople ? "Screenshots with no faces — all ticked, ready to delete." : "Screenshots with people in them — all ticked, ready to delete."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
            let left = items.filter { notChecked.contains($0.id) }.count
            if left > 0 {
                Label(String(format: L("%d screenshots not checked yet: still in iCloud. They stay."), left), systemImage: "icloud")
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    /// Ticks what the current tab suggests clearing, so deleting is one tap: All → the screenshots older than your newest N;
    /// No people / People → everything in that tab. Favourites stay unticked when "Never touch favourites" is on.
    private func autoSelect() {
        guard cat == .screenshots else { return }
        let protect: (PhotoCleaner.Item) -> Bool = { keepFavourites && $0.asset.isFavorite }
        switch shotView {
        case .all: selected = Set(PhotoCleaner.beyondNewest(items, keep: keepN, protect: protect).map(\.id)).subtracting(notChecked)
        case .noPeople, .withPeople: selected = Set(shownItems.filter { !protect($0) }.map(\.id))
        }
    }

    /// Checks the screenshots for faces in the background, newest first, filling the tabs as answers arrive.
    private func startPeopleScan() {
        peopleTask?.cancel()
        let assets = items.map(\.asset)
        guard !assets.isEmpty else { peopleChecking = false; return }
        peopleChecking = true
        peopleTask = Task {
            for a in assets { if let c = await PeopleScan.shared.cached(a.localIdentifier) { hasPeople[a.localIdentifier] = c } }
            notChecked = []
            await PeopleScan.shared.scan(assets, unread: { id in notChecked.insert(id); selected.remove(id) }) { id, has in hasPeople[id] = has }
            if Task.isCancelled { return }
            peopleChecking = false
            if shotView != .all { autoSelect() }
        }
    }

    // MARK: keep only the newest screenshots

    /// The older screenshots past the newest `keepN` (items arrive newest first), favourites left alone if asked.
    private var olderScreenshots: [PhotoCleaner.Item] {
        PhotoCleaner.beyondNewest(items, keep: keepN, protect: { keepFavourites && $0.asset.isFavorite })
    }

    private var keepNewestCard: some View {
        let older = olderScreenshots
        let bytes = older.reduce(Int64(0)) { $0 + $1.bytes }
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L("Keep only my newest screenshots"), systemImage: "rectangle.stack.badge.minus").font(HandyFont.bodyStrong)
            HStack(spacing: 6) {
                Text(L("Keep my newest")).font(HandyFont.body)
                Text("\(keepN)").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
            }
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach([50, 100, 200, 500], id: \.self) { n in
                    HChip(text: "\(n)", selected: keepN == n && keepCustom.isEmpty) { keepN = n; keepCustom = ""; autoSelect() }
                }
                TextField(L("Other"), text: $keepCustom).keyboardType(.numberPad).frame(width: 80).textFieldStyle(.handy)
                    .onChange(of: keepCustom) { _, t in if let v = Int(t.filter(\.isNumber)), v >= 0 { keepN = v; autoSelect() } }
                    .accessibilityLabel(L("Another number to keep"))
            }
            Toggle(L("Never touch favourites"), isOn: $keepFavourites).font(HandyFont.caption).tint(HandyColor.accent)
                .onChange(of: keepFavourites) { _, _ in autoSelect() }
            if older.isEmpty {
                Label("\(L("You have")) \(items.count) \(L("screenshots — nothing older to clear."))", systemImage: "checkmark.seal.fill")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.success).fixedSize(horizontal: false, vertical: true)
            } else {
                Text("\(L("You have")) \(items.count) \(L("screenshots.")) \(older.count) \(L("older ones would go — about")) \(PhotoCleaner.format(bytes)).")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                Button {
                    selected = Set(older.map(\.id)).subtracting(notChecked); sortBySize = false
                    note = "Selected \(selected.count) older screenshot\(selected.count == 1 ? "" : "s"). Scroll to check them, then tap Delete — iPhone asks you to confirm, and they stay in Recently Deleted for 30 days."
                } label: {
                    Label("\(L("Select the")) \(older.count) \(L("older screenshots"))", systemImage: "checkmark.circle").frame(maxWidth: .infinity)
                }.primaryButton().disabled(busy).accessibilityIdentifier("keep-newest-select")
            }
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    private var authGate: some View {
        VStack(spacing: HandySpacing.s12) {
            Image(systemName: "photo.on.rectangle.angled").font(.nunito(size: 40)).foregroundStyle(HandyColor.accent).padding(.top, HandySpacing.s24)
            Text(L("Allow photo access to scan for space you can free. Nothing leaves your phone, and deleting always asks you first."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            Button {
                if Permission.photosDenied { Permission.openSettings(); return }
                Task {
                    let s = await PhotoCleaner.authorize()
                    authorized = (s == .authorized || s == .limited)
                    if authorized { CleanerIndex.shared.prewarm(); refreshForCat(); loadPlan() }
                }
            } label: { Label(L(Permission.photosDenied ? "Open Settings to allow photos" : "Allow photo access"),
                             systemImage: Permission.photosDenied ? "gearshape" : "checkmark.shield").frame(maxWidth: .infinity) }.primaryButton()
        }.frame(maxWidth: .infinity)
    }

    /// What the duplicate check looked at, in plain words — it never says "tidy" without saying what it checked.
    private var checkedLine: String {
        var line = index.photosChecked + index.videosChecked > 0
            ? String(format: L("Checked all %@ photos and %@ videos for copies."), index.photosChecked.formatted(), index.videosChecked.formatted())
            : L("No duplicate copies found.")
        if index.skippedInCloud > 0 {
            line += " " + String(format: L("%@ in iCloud only couldn't be checked — download them in Photos to include them."), index.skippedInCloud.formatted())
        }
        return line
    }

    private var scanningView: some View {
        VStack(spacing: 6) {
            if cat == .duplicates { ProgressView(value: index.progress) } else { BusySpinner() }
            Text(cat == .duplicates ? "\(L("Checking your whole library for copies…")) \(Int(index.progress * 100))%" : L("Scanning…"))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            if cat == .duplicates {
                Text(index.timeLeft ?? L("The first check reads every photo once; after that only new ones."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            }
        }.frame(maxWidth: .infinity).padding(.vertical, HandySpacing.s24)
    }

    @ViewBuilder private var content: some View {
        if all.isEmpty {
            EmptyState(icon: "sparkles",
                       line: "Nothing to clean here",
                       sub: cat == .duplicates ? checkedLine : cat == .videos ? (videoKind == .received ? "No received or downloaded videos found." : videoKind == .screen ? "No screen recordings found." : "No large videos found.") : "No screenshots found.")
        } else {
            HStack {
                Text(L("\(all.count) item\(all.count == 1 ? "" : "s") · about \(PhotoCleaner.format(totalBytes))"))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Spacer()
            }
            Segments(L("Sort"), selection: $sortBySize) {
                Text(L("Largest first")).tag(true)
                Text(L("Most recent")).tag(false)
            }
            ScrollViewReader { proxy in
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                if cat == .duplicates {
                    Text(checkedLine).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading)
                    ForEach(Array(sortedGroups.enumerated()), id: \.offset) { _, g in
                        Text(String(format: L("%d copies · keep one"), g.count)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading)
                        grid(g)
                    }
                } else {
                    grid(sortedItems)
                }
            }
            .onPreferenceChange(PaintCellFrames.self) { cellFrames = $0 }
            .paintSelect(active: selecting, frames: cellFrames, selected: $selected, proxy: proxy)
            // Out of Select mode, a sideways swipe still picks a run of photos, like in Photos.
            .swipeToSelect(selecting ? [] : (cat == .duplicates ? sortedGroups.flatMap { $0 } : sortedItems).map(\.id), selected: $selected, in: "cleaner-grid")
            }
            Text(L("Deleting asks iOS to remove the items — you'll get the system confirmation, and they go to Recently Deleted for 30 days."))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        }
    }

    /// Pinned at the bottom (above the ad) so the delete action and the running total are always in
    /// view, however far down the grid you've scrolled.
    private var actionBar: some View {
        VStack(spacing: HandySpacing.s8) {
            HStack(spacing: HandySpacing.s16) {
                Button(L(selecting ? "Done" : "Select")) { selecting.toggle() }.textButton()
                Button(L(allSelected ? "Deselect all" : "Select all")) {
                    selected = allSelected ? [] : Set(tickable.map(\.id))
                }.textButton()
                Spacer()
                Text("\(selectedItems.count) \(L("selected"))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            if selecting {
                Text(L("Drag across photos to select or deselect a whole run."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.accent).frame(maxWidth: .infinity, alignment: .leading)
            }
            if staying > 0 { Text(L("One copy of each photo always stays.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading).accessibilityIdentifier("cleaner-stays") }
            Button { deleteSelected() } label: {
                HStack {
                    if busy { BusySpinner().tint(.white) }
                    Text(selected.isEmpty ? "Select items to free space" : "Delete \(selectedItems.count) · free about \(PhotoCleaner.format(reclaim))")
                }.frame(maxWidth: .infinity)
            }.primaryButton().disabled(selected.isEmpty || busy)
        }
        .padding(.horizontal, HandySpacing.gutter)
        .padding(.vertical, HandySpacing.s8)
        .background(HandyColor.surface)
        .overlay(alignment: .top) { Divider() }
    }

    private func grid(_ list: [PhotoCleaner.Item]) -> some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 96), spacing: 6)], spacing: 6) {
            ForEach(list) { item in
                AssetThumb(asset: item.asset, selected: selected.contains(item.id), label: PhotoCleaner.format(item.bytes)) {
                    if selected.contains(item.id) { selected.remove(item.id) } else { selected.insert(item.id) }
                }
                .paintCell(item.id)
                .swipeCell(item.id, in: "cleaner-grid")
                .id(item.id)
            }
        }
    }

    /// Three holiday-style pictures, each saved twice (true copies), once per install (UI tests and the promo film only).
    static func seedDupes() async {
        let key = "uitest.seededDupes"
        guard !UserDefaults.standard.bool(forKey: key) else { return }
        _ = await PHPhotoLibrary.requestAuthorization(for: .readWrite)
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        let pics = [(0.08, "Beach day"), (0.58, "City lights"), (0.33, "Garden")].map { hue, word in
            UIGraphicsImageRenderer(size: CGSize(width: 1600, height: 1200), format: f).image { ctx in
                UIColor(hue: hue, saturation: 0.55, brightness: 0.9, alpha: 1).setFill(); ctx.fill(CGRect(x: 0, y: 0, width: 1600, height: 1200))
                UIColor(hue: hue, saturation: 0.7, brightness: 0.55, alpha: 1).setFill()
                ctx.cgContext.fillEllipse(in: CGRect(x: 500, y: 300, width: 600, height: 600))
                (word as NSString).draw(at: CGPoint(x: 80, y: 1020), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 110), .foregroundColor: UIColor.white])
            }
        }
        do {
            try await PHPhotoLibrary.shared().performChanges {
                for img in pics { PHAssetChangeRequest.creationRequestForAsset(from: img); PHAssetChangeRequest.creationRequestForAsset(from: img) }
            }
            UserDefaults.standard.set(true, forKey: key)
        } catch {}
    }

    // MARK: scan flow

    /// Called on appear and whenever the category changes: resets the selection and loads the right
    /// data — the cheap fetches run on demand; duplicates reuse the background scan if it's ready.
    private func refreshForCat() {
        selected = []
        if cat != .screenshots { peopleTask?.cancel(); peopleChecking = false }
        note = nil
        switch cat {
        case .duplicates:
            CleanerIndex.shared.prewarm()
            if !groups.isEmpty { preselectDuplicateExtras() }
        case .screenshots, .videos:
            scanLocal()
        }
    }

    private func scanLocal() {
        localScanning = true; items = []
        let c = cat
        Task {
            let kind = videoKind
            let found = await Task.detached(priority: .userInitiated) { () -> [PhotoCleaner.Item] in
                c == .videos ? PhotoCleaner.videos(kind) : PhotoCleaner.screenshots()
            }.value
            await MainActor.run {
                guard cat == c else { return }
                items = found; localScanning = false
                if c == .screenshots { autoSelect(); startPeopleScan() }
            }
        }
    }

    /// Keep the first (most recent) of each duplicate group, pre-select the rest to delete.
    private func preselectDuplicateExtras() {
        var s = Set<String>()
        for group in groups { for item in group.dropFirst() { s.insert(item.id) } }
        selected = s
    }

    private func deleteSelected() {
        let assets = selectedItems.map { $0.asset }
        let ids = Set(assets.map { $0.localIdentifier })
        busy = true
        Task {
            let ok = await PhotoCleaner.delete(assets)
            await MainActor.run {
                busy = false
                guard ok else { note = "Nothing was deleted."; return }
                items.removeAll { ids.contains($0.id) }
                for id in ids { hasPeople[id] = nil }
                Task { await PeopleScan.shared.forget(ids) }
                CleanerIndex.shared.remove(ids: ids)
                selected = []
                if cat == .screenshots { autoSelect() }      // every tab shows what is left, with the next batch ticked
                note = PhotoCleaner.spared > 0 ? "Done. One copy of each photo was kept." : "Done — removed from your library."; DeletedNote.show(.photos)
                HandyHaptics.success()
            }
        }
    }
}

/// A photo-library thumbnail with a selection check and a size label.
///
/// The cell is a true square that fills its grid column (`Color.clear` + `aspectRatio`), the image is
/// an overlay clipped to that square, and `contentShape(Rectangle())` pins the tap area to exactly the
/// square — so a tap can never register on a neighbouring tile, whatever the photo's aspect ratio.
private struct AssetThumb: View {
    let asset: PHAsset
    let selected: Bool
    let label: String
    let tap: () -> Void
    @State private var img: UIImage?
    @State private var unavailable = false   // iCloud-only or unreadable: say so instead of a blank tile

    var body: some View {
        Button(action: tap) {
            Color.clear
                .aspectRatio(1, contentMode: .fit)
                .overlay {
                    if let img { Image(uiImage: img).resizable().scaledToFill() }
                    else if unavailable {
                        Rectangle().fill(HandyColor.surface).overlay(VStack(spacing: 4) {
                            Image(systemName: "icloud.and.arrow.down").font(.nunito(size: 18))
                            Text(L("In iCloud")).font(HandyFont.micro)
                        }.foregroundStyle(HandyColor.textSecondary))
                    }
                    else { Rectangle().fill(HandyColor.surface) }
                }
                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous)).contentShape(Rectangle())
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(selected ? HandyColor.accent : Color.clear, lineWidth: 3))
                .overlay(alignment: .bottomLeading) {
                    HStack(spacing: 3) {
                        if asset.mediaType == .video { Image(systemName: "play.fill").font(.nunito(size: 8)) }
                        Text(label).font(.nunito(size: 10, weight: .medium))
                    }
                    .foregroundStyle(.white)
                    .padding(.horizontal, 5).padding(.vertical, 2).background(.black.opacity(0.55), in: Capsule()).padding(4)
                }
                .overlay(alignment: .topTrailing) {
                    Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                        .font(.nunito(size: 20)).foregroundStyle(selected ? HandyColor.accent : .white)
                        .padding(5).shadow(color: .black.opacity(0.4), radius: 1)
                }
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .task { load() }
    }

    private func load() {
        let o = PHImageRequestOptions(); o.deliveryMode = .opportunistic; o.resizeMode = .fast; o.isNetworkAccessAllowed = false
        // waits: nothing does; the tile fills in when the picture comes
        PHImageManager.default().requestImage(for: asset, targetSize: CGSize(width: 300, height: 300), contentMode: .aspectFill, options: o) { im, info in
            if let im { img = im; unavailable = false }
            else if (info?[PHImageErrorKey] != nil) || (info?[PHImageCancelledKey] as? Bool == true) || (info?[PHImageResultIsInCloudKey] as? Bool == true) {
                // Network is off on purpose (grid stays fast), so an iCloud-only photo lands here.
                unavailable = true
            }
        }
    }
}

import Foundation
import UIKit
import SwiftUI
import BackgroundTasks
import UserNotifications
import Photos

/// The smart autoruns on this phone: what's switched on, when each last ran, what's waiting for a look, and the work
/// itself — in the background when iPhone allows (overnight on the charger), or when Tenzy is opened, or on Test run.
@MainActor final class SmartRunStore: ObservableObject {
    static let shared = SmartRunStore()
    /// `.drives` is out since 24 Dec: without GPS during a drive its miles would be guessed. It comes back with ios/Parked.
    /// The autoruns built so far. An autorun is only offered once it truly works end to end.
    static let built: [SmartRuns.Kind] = [.receipts, .paperPDFs, .overdueInvoices, .heavyVideos, .tidyPhotos, .readyToPost, .dayCollage, .weekFilm, .businessCards, .voiceNotes, .contactsBackup]

    @Published private(set) var plans: [SmartRuns.Kind: SmartRuns.Plan] = [:]
    @Published private(set) var receipts: [SmartReceipts.Entry] = []      // found, waiting for a look
    /// Added or skipped: never offered again.
    private(set) var dealt = SmartReceipts.Dealt()
    /// Photos iCloud didn't hand over in time: "Try them" asks again.
    @Published private(set) var inCloud: [String] = []
    /// On the phone, but its text reader didn't answer: said, with Try again.
    @Published private(set) var unread: [String] = []
    /// How each waiting receipt was first read, to know whether the person has touched it since.
    private var early: [String: SmartReceipts.Entry] = [:]
    private var job: Task<Void, Never>?
    private var dealtURL: URL { folder.appendingPathComponent("receipts-dealt.json") }
    @Published private(set) var videos: [SmartVideos.Result] = []          // smaller copies made, waiting for a look
    @Published private(set) var posts: [SmartPosts.Result] = []            // clips made ready to post, waiting for a look
    @Published private(set) var collages: [SmartCollage.Result] = []       // the day's collages, waiting for a look
    @Published private(set) var cards: [SmartCards.Entry] = []             // business cards read, waiting for a look
    @Published private(set) var papers: [SmartPapers.Entry] = []           // paper made into PDFs, waiting for a look
    @Published private(set) var films: [SmartWeek.Result] = []             // the week's films, newest first
    @Published private(set) var contacts: SmartContacts.Report?            // the latest contacts copy, and who's gone since the one before
    @Published private(set) var memos: [SmartVoice.Entry] = []             // voice memos written up, newest first
    @Published var tidy: [SmartTidy.Group] = []                             // what could go, waiting for a look
    @Published var working: SmartRuns.Kind?
    /// 6 Dec (CI: the heavy-videos run left the page too busy to answer for 30 s, three runs in a row): progress lived
    /// on this store, so every tick re-drew the whole autoruns page with all twelve autoruns. It lives in its own small
    /// meter now; only the working card watches it, and it only changes when the percent or the words do.
    var progress: (share: Double, what: String) {
        get { (RunMeter.shared.share, RunMeter.shared.what) }
        set { RunMeter.shared.show(newValue.share, newValue.what) }
    }

    /// 30 Nov (full test run: the autoruns page stopped answering while a run worked): the engines report progress
    /// for every frame or photo, and each report re-drew this whole page on the main thread. Reports now pass at most
    /// five times a second — plus the last one — so the page stays smooth and the bar still moves.
    nonisolated func reporter() -> (Double, String) -> Void {
        let gate = ProgressGate()
        return { [weak self] share, what in
            guard gate.pass(share) else { return }
            Task { @MainActor in self?.progress = (share, what) }
        }
    }
    @Published var started: Date?

    private let plansKey = "smartruns.plans"
    private func lastKey(_ k: SmartRuns.Kind) -> String { "smartruns.last.\(k.rawValue)" }
    private var folder: URL {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("SmartRuns", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }
    private var receiptsURL: URL { folder.appendingPathComponent("receipts.json") }
    private var videosURL: URL { folder.appendingPathComponent("videos.json") }
    private var postsURL: URL { folder.appendingPathComponent("posts.json") }
    private var collagesURL: URL { folder.appendingPathComponent("collages.json") }
    private var cardsURL: URL { folder.appendingPathComponent("cards.json") }
    private var papersURL: URL { folder.appendingPathComponent("papers.json") }
    private var filmsURL: URL { folder.appendingPathComponent("films.json") }
    private var contactsURL: URL { folder.appendingPathComponent("contacts.json") }
    private var memosURL: URL { folder.appendingPathComponent("memos.json") }
    private var tidyURL: URL { folder.appendingPathComponent("tidy-v2.json") }

    init() {
        if let d = AppGroup.defaults.data(forKey: plansKey), let p = try? JSONDecoder().decode([String: SmartRuns.Plan].self, from: d) {
            plans = Dictionary(uniqueKeysWithValues: p.compactMap { k, v in SmartRuns.Kind(rawValue: k).map { ($0, v) } })
        }
        if Launch.uitest, Launch.args.contains("-forgetreceipts") { try? FileManager.default.removeItem(at: dealtURL); try? FileManager.default.removeItem(at: receiptsURL) }
        if let d = try? Data(contentsOf: dealtURL), let r = try? JSONDecoder().decode(SmartReceipts.Dealt.self, from: d) { dealt = r }
        if let d = try? Data(contentsOf: receiptsURL), let r = try? SafeList.decode([SmartReceipts.Entry].self, from: d) { receipts = r }
        if let d = try? Data(contentsOf: videosURL), let r = try? SafeList.decode([SmartVideos.Result].self, from: d) {
            videos = r.filter { FileManager.default.fileExists(atPath: SmartVideos.folder.appendingPathComponent($0.file).path) }
        }
        if let d = try? Data(contentsOf: tidyURL), let r = try? SafeList.decode([SmartTidy.Group].self, from: d) { tidy = r }
        if let d = try? Data(contentsOf: cardsURL), let r = try? SafeList.decode([SmartCards.Entry].self, from: d) { cards = r }
        if let d = try? Data(contentsOf: filmsURL), let r = try? SafeList.decode([SmartWeek.Result].self, from: d) { films = r }
        if let d = try? Data(contentsOf: contactsURL), let r = try? JSONDecoder().decode(SmartContacts.Report.self, from: d) { contacts = r }
        if let d = try? Data(contentsOf: memosURL), let r = try? SafeList.decode([SmartVoice.Entry].self, from: d) { memos = r }
        if let d = try? Data(contentsOf: papersURL), let r = try? SafeList.decode([SmartPapers.Entry].self, from: d) {
            // Saved or left out two weeks ago: forgotten, and Tenzy's own copy of the PDF goes.
            let old = Date().addingTimeInterval(-14 * 86_400)
            for e in r where e.saved && e.taken < old && !e.file.isEmpty { try? FileManager.default.removeItem(at: SmartPapers.folder.appendingPathComponent(e.file)) }
            papers = r.filter { !($0.saved && $0.taken < old) }
        }
        if let d = try? Data(contentsOf: collagesURL), let r = try? SafeList.decode([SmartCollage.Result].self, from: d) {
            collages = r.filter { FileManager.default.fileExists(atPath: SmartCollage.folder.appendingPathComponent($0.file).path) }
        }
        if let d = try? Data(contentsOf: postsURL), let r = try? SafeList.decode([SmartPosts.Result].self, from: d) {
            posts = r.filter { FileManager.default.fileExists(atPath: SmartPosts.folder.appendingPathComponent($0.file).path) }
        }
    }

    func plan(_ k: SmartRuns.Kind) -> SmartRuns.Plan { plans[k] ?? SmartRuns.Plan.start(k) }
    func lastRun(_ k: SmartRuns.Kind) -> Date? {
        let t = AppGroup.defaults.double(forKey: lastKey(k)); return t > 0 ? Date(timeIntervalSince1970: t) : nil
    }

    func set(_ k: SmartRuns.Kind, _ p: SmartRuns.Plan) {
        plans[k] = p
        let raw = Dictionary(uniqueKeysWithValues: plans.map { ($0.key.rawValue, $0.value) })
        if let d = try? JSONEncoder().encode(raw) { AppGroup.defaults.set(d, forKey: plansKey) }
        Task { await SmartRunAlerts.schedule(k, p, waiting: waitingCount(k)) }
        SmartRunWorker.scheduleBackground()
    }

    func waitingCount(_ k: SmartRuns.Kind) -> Int {
        switch k {
        case .receipts: return receipts.count
        case .drives: return drives.count
        case .overdueInvoices: return overdue.count
        case .heavyVideos: return videos.count
        case .readyToPost: return posts.filter { !$0.saved }.count
        case .dayCollage: return collages.filter { !$0.saved }.count
        case .businessCards: return cards.count
        case .paperPDFs: return papers.filter { !$0.saved }.count
        case .weekFilm: return films.filter { !$0.saved }.count
        case .contactsBackup: return contacts?.waiting.count ?? 0
        case .voiceNotes: return memos.filter { !$0.done }.count
        case .tidyPhotos: return tidy.reduce(0) { $0 + $1.ids.count }
        default: return 0
        }
    }

    /// Unpaid invoices past their pay-by day, latest first.
    var overdue: [Invoice.Doc] { InvoiceStore.shared.docs.filter { $0.overdue() }.sorted { ($0.due ?? .distantPast) < ($1.due ?? .distantPast) } }

    /// Drives from the last week not yet looked at (a missed evening doesn't lose them).
    var drives: [DriveStore.Drive] {
        DriveStore.waiting(DriveStore.all(), in: DateInterval(start: Date().addingTimeInterval(-7 * 86_400), end: Date()))
    }

    /// Logs the drives marked for work (or medical, charity) into the mileage log; every drive shown counts as looked at.
    func logDrives(_ picks: [UUID: (purpose: Mileage.Purpose?, miles: Double, why: String)], places: [UUID: (String, String)]) -> Int {
        var n = 0
        for d in drives {
            guard let p = picks[d.id], let purpose = p.purpose, p.miles > 0 else { continue }
            let pl = places[d.id] ?? ("", "")
            MileageStore.shared.add(Mileage.Trip(date: d.start, from: pl.0, to: pl.1, why: p.why, miles: p.miles, purpose: purpose))
            n += 1
        }
        DriveStore.markReviewed(Set(drives.map(\.id)))
        objectWillChange.send()
        Task { await SmartRunAlerts.ready(.drives, count: 0) }
        return n
    }

    // MARK: running

    /// Runs one autorun now on everything new since its last run (or, for a Test run, the last 24 hours, and the last
    /// run is left alone so tonight's still happens). Findings join what's already waiting.
    /// `days`: how far a weekly job looks back (a Test run of the week film with too little in seven days tries 30).
    func run(_ k: SmartRuns.Kind, test: Bool = false, days: Int = 7) async {
        guard working == nil else { return }
        // Held, so Stop can end it.
        turn += 1; let mine = turn
        let t = Task { await work(k, test: test, days: days) }
        job = t
        await withTaskCancellationHandler { await t.value } onCancel: { t.cancel() }
        if turn == mine { working = nil; started = nil; job = nil }
    }
    private var turn = 0
    /// Ends the run that's going. What it already found stays.
    func stop() { turn += 1; job?.cancel(); job = nil; working = nil; started = nil; HandyHaptics.light() }

    /// The photos iCloud didn't hand over last time, asked for again.
    func tryInCloud() async {
        guard working == nil, !(inCloud + unread).isEmpty else { return }
        let ids = inCloud + unread
        turn += 1; let mine = turn
        working = .receipts; started = Date(); progress = (0.01, inCloud.isEmpty ? L("Looking for photos…") : L("Asking iCloud…"))
        let t = Task {
            let r = await SmartReceipts.again(ids, found: adding(), progress: reporter())
            r.entries.forEach(offer); if !Task.isCancelled { inCloud = r.inCloud; unread = r.unread }; saveReceipts()
        }
        job = t; await t.value
        if turn == mine { working = nil; started = nil; job = nil }
        await SmartRunAlerts.ready(.receipts, count: waitingCount(.receipts))
    }
    nonisolated private func adding() -> @Sendable (SmartReceipts.Entry) -> Void { { [weak self] e in Task { @MainActor in self?.offer(e) } } }
    /// One receipt joins the ones waiting, unless it was dealt with before or is already there under another reading.
    private func offer(_ e: SmartReceipts.Entry) {
        guard !dealt.knows(e) else { return }
        if let i = receipts.firstIndex(where: { $0.id == e.id }) {      // a better reading of one that's here, unless it's been corrected by hand
            if receipts[i] == early[e.id], receipts[i] != e { receipts[i] = e; early[e.id] = e; saveReceipts() }
            return
        }
        guard !receipts.contains(where: { SmartReceipts.same($0, e) }) else { return }
        early[e.id] = e; receipts.append(e); saveReceipts()
    }

    private func work(_ k: SmartRuns.Kind, test: Bool, days: Int) async {
        working = k; started = Date(); progress = (0, "Starting…")
        let now = Date()
        let window = k.weekly ? DateInterval(start: Calendar.current.startOfDay(for: now.addingTimeInterval(-Double(max(1, days) - 1) * 86_400)), end: now)
                   : test ? DateInterval(start: now.addingTimeInterval(-24 * 3600), end: now) : SmartRuns.window(lastRun: lastRun(k), now: now)
        switch k {
        case .receipts:
            // Each one shows up as it's read; what's already waiting (perhaps edited) stays as it is.
            let r = await SmartReceipts.gather(in: SmartRuns.receiptWindow(lastRun: lastRun(k), now: now), skip: Set(dealt.ids + receipts.map(\.id)), found: adding(), progress: reporter())
            r.entries.forEach(offer); if !Task.isCancelled { inCloud = r.inCloud; unread = r.unread }; saveReceipts()
        case .drives, .overdueInvoices:
            progress = (1, "Done")   // drives and invoices are Tenzy's own records; the run only gathers them for a look
        case .heavyVideos:
            let have = Set(videos.map(\.id))
            SmartVideos.trail = []
            let picks = await Task.detached(priority: .userInitiated) { SmartVideos.found(in: window, whole: true) }.value.filter { !have.contains($0.0.id) }
            let heavy = SmartRuns.heavy(picks.map(\.0)).compactMap { f in picks.first { $0.0.id == f.id } }
            SmartVideos.note("\(picks.count) videos in the window (\(picks.map { "\($0.0.bytes / 1_000_000) MB/\(Int($0.0.seconds)) s" }.joined(separator: ", "))), \(heavy.count) heavy")
            for (i, (f, a)) in heavy.enumerated() {
                if Task.isCancelled { break }
                let label = "\(L("Making video")) \(i + 1)/\(heavy.count)"
                progress = (Double(i) / Double(max(1, heavy.count)), label)
                let report = reporter()
                // 6 Dec: making a video smaller is background work. Run at a low priority so the encoder never crowds out the
                // screen (cloud test phones have few cores and no hardware encoder; the page stopped answering for 30 s while
                // it ran at the caller's priority). Same result, the page just stays smooth.
                let n = Double(max(1, heavy.count))
                let made = await Task.detached(priority: .utility) {
                    await SmartVideos.shrink(f, a, progress: { p in report((Double(i) + p) / n, label) })
                }.value
                if let r = made {
                    videos.append(r); saveVideos()
                }
            }
            progress = (1, "Done")
        case .tidyPhotos:
            tidy = await SmartTidy.gather(progress: reporter())
            persistTidy()
        case .businessCards:
            let found = await SmartCards.gather(in: window, progress: reporter())
            let have = Set(cards.map(\.id))
            cards = SmartCards.deduped(cards + found.filter { !have.contains($0.id) }); persistCards()
        case .voiceNotes:
            let found = await SmartVoice.gather(in: window, done: Set(memos.map(\.id)), progress: reporter())
            memos = found.reversed() + memos; persistMemos()
        case .contactsBackup:
            progress = (0.3, "Backing up your contacts…")
            if let r = await SmartContacts.backup() { contacts = r; persistContacts() }
            progress = (1, "Done")
        case .weekFilm:
            if let r = await SmartWeek.make(in: window, progress: reporter()) {
                for old in films where old.id == r.id { try? FileManager.default.removeItem(at: SmartWeek.folder.appendingPathComponent(old.file)) }
                films.removeAll { $0.id == r.id }; films.insert(r, at: 0); persistFilms()
            }
            progress = (1, "Done")
        case .paperPDFs:
            // Pages already made into a PDF (waiting or saved) are never made twice.
            let made = Set(papers.flatMap(\.pages))
            let found = await SmartPapers.gather(in: window, skip: made, progress: reporter())
            papers = found + papers; persistPapers()
        case .dayCollage:
            let used = Set(collages.flatMap(\.ids)).union(AppGroup.defaults.stringArray(forKey: "smartcollage.used") ?? [])
            if let r = await SmartCollage.make(in: window, skip: used, progress: reporter()) {
                collages.removeAll { $0.id == r.id }; collages.insert(r, at: 0); saveCollages()
                AppGroup.defaults.set(Array(used.union(r.ids)).suffix(5000), forKey: "smartcollage.used")
            }
            progress = (1, "Done")
        case .readyToPost:
            progress = (0.02, "Picking the best new clips…")
            let have = Set(posts.map(\.id))
            let best = await SmartPosts.best(in: window).filter { !have.contains($0.0.id) }
            let look = plan(.readyToPost).look ?? "vivid"
            for (i, (f, a)) in best.enumerated() {
                if Task.isCancelled { break }
                let base = Double(i) / Double(max(1, best.count))
                progress = (base + 0.05, "\(L("Clip")) \(i + 1)/\(best.count)")
                let report = reporter(), clip = "\(L("Clip")) \(i + 1)/\(best.count)", share = base + 0.5 / Double(max(1, best.count))
                if let r = await SmartPosts.make(f, a, look: look, progress: { what in report(share, "\(clip) · \(what)") }) {
                    posts.append(r); savePosts()
                }
            }
            progress = (1, "Done")
        default: break
        }
        // "Do it for me": finish the job, then say where it went. Only what this run made is touched.
        if !test, !Task.isCancelled, plan(k).auto == true, k.canAuto { await finish(k) }
        // Stopped halfway: the next run looks at the same stretch again. The mark moves only once the result is saved.
        if !test, !Task.isCancelled { AppGroup.defaults.set(now.timeIntervalSince1970, forKey: lastKey(k)) }
        await SmartRunAlerts.ready(k, count: waitingCount(k))
    }

    /// What "Do it for me" finished on its last run, said in the one alert ("11 expenses added to your sheet").
    @Published private(set) var finished: [SmartRuns.Kind: Int] = [:]
    func finish(_ k: SmartRuns.Kind) async {
        switch k {
        case .receipts:
            let ready = receipts.filter(\.ready).count
            if ready > 0 { let r = addReady(); finished[k] = r.added }
        case .dayCollage:
            var n = 0
            for c in collages where !c.saved { if await saveCollage(c.id) { n += 1 } }
            if n > 0 { finished[k] = n }
        case .weekFilm:
            var n = 0
            for f in films where !f.saved { if await saveFilm(f.id) { n += 1 } }
            if n > 0 { finished[k] = n }
        case .readyToPost:
            var n = 0
            for p in posts where !p.saved { if await savePost(p.id) != nil { n += 1 } }
            if n > 0 { finished[k] = n }
        default: break
        }
    }
    func takeFinished() -> [SmartRuns.Kind: Int] { let f = finished; finished = [:]; return f }

    /// Runs whichever autoruns are due — on opening Tenzy and from the background task.
    func runDue() async {
        // One alert for everything that finished together, sent once at the end (not one per autorun).
        SmartRunAlerts.batching = true
        for k in Self.built where SmartRuns.isDue(plan(k), lastRun: lastRun(k), now: Date()) {
            await run(k)
        }
        // The person's own tools set to run on their own, in the same sweep and the same one alert.
        await CustomRunStore.shared.runDue()
        SmartRunAlerts.batching = false
        await SmartRunAlerts.tell()
    }

    // MARK: receipts waiting for a look

    func update(_ e: SmartReceipts.Entry) {
        guard let i = receipts.firstIndex(where: { $0.id == e.id }) else { return }
        var e = e; e.recheck(); receipts[i] = e; saveReceipts()
    }
    /// Left out: it never comes back. Returns it, so a slip can be undone.
    @discardableResult func drop(_ id: String) -> SmartReceipts.Entry? {
        guard let e = receipts.first(where: { $0.id == id }) else { return nil }
        dealt.add(e); receipts.removeAll { $0.id == id }; saveReceipts()
        Task { await SmartRunAlerts.ready(.receipts, count: receipts.count) }
        return e
    }
    func putBack(_ e: SmartReceipts.Entry) {
        dealt.ids.removeAll { $0 == e.id }; dealt.looks.removeAll { $0.looks == e.looks }
        if !receipts.contains(where: { $0.id == e.id }) { receipts.append(e) }; saveReceipts()
        Task { await SmartRunAlerts.ready(.receipts, count: receipts.count) }
    }

    /// Adds the ready ones to the expense sheet and keeps any that still need a fix.
    func addReady() -> (sheet: String, added: Int, already: Int) {
        let r = SmartReceipts.add(receipts)
        let kept = receipts.filter { $0.ready && $0.keep == true }
        if !kept.isEmpty { Task { _ = await SmartReceipts.file(kept) } }   // and into Warranty, with their photos
        receipts.filter(\.ready).forEach { dealt.add($0) }
        receipts.removeAll(where: \.ready); saveReceipts()
        Task { await SmartRunAlerts.ready(.receipts, count: receipts.count) }
        return r
    }

    /// The smaller copies, into Photos (with the originals' dates and places). Returns how many were saved.
    func saveVideos(_ ids: Set<String>) async -> Int {
        var n = 0
        for i in videos.indices where ids.contains(videos[i].id) && !videos[i].saved {
            if let id = await SmartVideos.saveToPhotos(videos[i]) { videos[i].saved = true; videos[i].savedID = id; n += 1 }
        }
        saveVideos()
        return n
    }

    /// The ones whose smaller copy is in Photos at this moment: only their originals may go. A copy that never got there, or was deleted since, keeps its original.
    func replaceable() -> [SmartVideos.Result] {
        let done = videos.filter { $0.saved && $0.savedID != nil }; var there = Set<String>()
        PHAsset.fetchAssets(withLocalIdentifiers: done.compactMap(\.savedID), options: nil).enumerateObjects { a, _, _ in there.insert(a.localIdentifier) }
        return done.filter { there.contains($0.savedID ?? "") }
    }
    /// Tests only.
    func seed(_ v: [SmartVideos.Result]) { videos = v }

    /// iPhone's own prompt to delete the originals of the saved copies; the list then clears.
    func deleteOriginals() async -> Bool {
        let done = replaceable()
        guard !done.isEmpty, await SmartVideos.deleteOriginals(done.map(\.id)) else { return false }
        for r in done { try? FileManager.default.removeItem(at: SmartVideos.folder.appendingPathComponent(r.file)) }
        videos.removeAll { v in done.contains { $0.id == v.id } }; saveVideos()
        Task { await SmartRunAlerts.ready(.heavyVideos, count: videos.count) }
        return true
    }

    /// Keeps the originals: the copies already saved stay in Photos, the list clears.
    func keepOriginals() {
        for r in videos where !r.saved { try? FileManager.default.removeItem(at: SmartVideos.folder.appendingPathComponent(r.file)) }
        videos.removeAll(); saveVideos()
    }

    /// One ready clip into Photos (for posting from Instagram, TikTok or YouTube). Returns the new id.
    func savePost(_ id: String) async -> String? {
        guard let i = posts.firstIndex(where: { $0.id == id }) else { return nil }
        let r = await SocialPost.saveToPhotos(SmartPosts.folder.appendingPathComponent(posts[i].file))
        guard r.ok else { return nil }
        posts[i].saved = true; posts[i].savedID = r.id; savePosts()
        Task { await SmartRunAlerts.ready(.readyToPost, count: waitingCount(.readyToPost)) }
        return r.id ?? ""
    }
    func dropPost(_ id: String) {
        if let r = posts.first(where: { $0.id == id }) { try? FileManager.default.removeItem(at: SmartPosts.folder.appendingPathComponent(r.file)) }
        posts.removeAll { $0.id == id }; savePosts()
    }
    /// Another layout for a day's collage (Grid, Hero, Mosaic…), made again from that day's photos.
    func remakeCollage(_ id: String, layout: CollageLayout) async {
        guard let old = collages.first(where: { $0.id == id }) else { return }
        let end = (DateFormatter.posixDay.date(from: id) ?? Date()).addingTimeInterval(86_399)
        guard let r = await SmartCollage.make(in: DateInterval(start: end.addingTimeInterval(-86_399), end: min(end, Date())), layout: layout) else { return }
        try? FileManager.default.removeItem(at: SmartCollage.folder.appendingPathComponent(old.file))
        if let i = collages.firstIndex(where: { $0.id == id }) { collages[i] = r }; saveCollages()
    }
    func saveCollage(_ id: String) async -> Bool {
        guard let i = collages.firstIndex(where: { $0.id == id }), await SmartCollage.save(collages[i]) else { return false }
        collages[i].saved = true; saveCollages()
        Task { await SmartRunAlerts.ready(.dayCollage, count: waitingCount(.dayCollage)) }
        return true
    }
    func updateCard(_ e: SmartCards.Entry) {
        if let i = cards.firstIndex(where: { $0.id == e.id }) { cards[i] = e; persistCards() }
    }
    func dropCard(_ id: String) { cards.removeAll { $0.id == id }; persistCards() }
    /// Saves the new contacts; the list clears. nil when Contacts access was refused.
    func saveCards() async -> Int? {
        guard let n = await SmartCards.save(cards) else { return nil }
        cards.removeAll(); persistCards()
        Task { await SmartRunAlerts.ready(.businessCards, count: 0) }
        return n
    }
    /// Deletes the chosen groups (iPhone asks first). Returns the space freed, or nil if the person said no.
    func deleteTidy() async -> Int64? {
        let chosen = tidy.filter(\.selected)
        let ids = chosen.flatMap(\.ids)
        let assets = PHAsset.fetchAssets(withLocalIdentifiers: ids, options: nil)
        // Marked as a favourite since the run: it stays.
        var list: [PHAsset] = []; assets.enumerateObjects { a, _, _ in if !a.isFavorite { list.append(a) } }
        guard !list.isEmpty, await PhotoCleaner.delete(list) else { return nil }
        let freed = chosen.reduce(0) { $0 + $1.bytes }
        tidy.removeAll(where: \.selected); persistTidy()
        Task { await SmartRunAlerts.ready(.tidyPhotos, count: waitingCount(.tidyPhotos)) }
        return freed
    }
    func persistTidy() {
        if let d = try? JSONEncoder().encode(tidy) { try? d.write(to: tidyURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    func renamePaper(_ id: String, _ title: String) {
        if let i = papers.firstIndex(where: { $0.id == id }) { papers[i].title = title; persistPapers() }
    }
    func markPaperSaved(_ id: String) {
        if let i = papers.firstIndex(where: { $0.id == id }) { papers[i].saved = true; persistPapers() }
        Task { await SmartRunAlerts.ready(.paperPDFs, count: waitingCount(.paperPDFs)) }
    }
    /// Leaves it out: the PDF goes; its photos stay in Photos and aren't made again.
    func dropPaper(_ id: String) {
        guard let i = papers.firstIndex(where: { $0.id == id }) else { return }
        try? FileManager.default.removeItem(at: SmartPapers.folder.appendingPathComponent(papers[i].file))
        papers[i].saved = true; papers[i].file = ""; persistPapers()
        Task { await SmartRunAlerts.ready(.paperPDFs, count: waitingCount(.paperPDFs)) }
    }
    /// Two documents that are really one (pages photographed a while apart): the next one's pages join this one.
    func joinPaper(_ id: String, with next: String) async -> Bool {
        guard let a = papers.first(where: { $0.id == id }), let b = papers.first(where: { $0.id == next }),
              let e = await SmartPapers.remake(a.pages + b.pages, title: a.title) else { return false }
        for f in [a.file, b.file] where !f.isEmpty { try? FileManager.default.removeItem(at: SmartPapers.folder.appendingPathComponent(f)) }
        papers.removeAll { $0.id == next }
        if let i = papers.firstIndex(where: { $0.id == id }) { papers[i] = e }
        persistPapers(); return true
    }
    /// One document that is really several: every page becomes its own PDF, each named from what it says.
    func splitPaper(_ id: String) async -> Bool {
        guard let i = papers.firstIndex(where: { $0.id == id }), papers[i].pages.count > 1 else { return false }
        let old = papers[i]
        var made: [SmartPapers.Entry] = []
        for p in old.pages { if let e = await SmartPapers.remake([p], title: nil) { made.append(e) } }
        guard made.count == old.pages.count else {
            for e in made { try? FileManager.default.removeItem(at: SmartPapers.folder.appendingPathComponent(e.file)) }
            return false
        }
        try? FileManager.default.removeItem(at: SmartPapers.folder.appendingPathComponent(old.file))
        if let j = papers.firstIndex(where: { $0.id == id }) { papers.replaceSubrange(j...j, with: made) }
        persistPapers(); return true
    }
    /// Lays one of the person's songs under the film; the version without music is replaced.
    func addMusic(_ id: String, song: MusicTrack.Song) async -> Bool {
        guard let i = films.firstIndex(where: { $0.id == id }), let file = await SmartWeek.addMusic(films[i], song: song) else { return false }
        try? FileManager.default.removeItem(at: SmartWeek.folder.appendingPathComponent(films[i].file))
        films[i].file = file; films[i].song = song.title; films[i].saved = false; persistFilms(); return true
    }
    func saveFilm(_ id: String) async -> Bool {
        guard let i = films.firstIndex(where: { $0.id == id }), await SmartWeek.save(films[i]) else { return false }
        films[i].saved = true; persistFilms()
        Task { await SmartRunAlerts.ready(.weekFilm, count: waitingCount(.weekFilm)) }
        return true
    }
    /// Brings back contacts that are gone since the copy before. Returns how many came back.
    func restoreContacts(_ people: [SmartContacts.Person]) -> Int {
        guard var r = contacts else { return 0 }
        var n = 0
        for p in people where SmartContacts.restore(p) { r.restored.append(p.name); n += 1 }
        contacts = r; persistContacts()
        Task { await SmartRunAlerts.ready(.contactsBackup, count: waitingCount(.contactsBackup)) }
        return n
    }
    /// They were meant to go: nothing to bring back.
    func keepContactsGone() {
        guard var r = contacts else { return }
        r.restored += r.waiting.map(\.name); contacts = r; persistContacts()
        Task { await SmartRunAlerts.ready(.contactsBackup, count: 0) }
    }
    func memoDone(_ id: String) {
        if let i = memos.firstIndex(where: { $0.id == id }) { memos[i].done = true; persistMemos() }
        Task { await SmartRunAlerts.ready(.voiceNotes, count: waitingCount(.voiceNotes)) }
    }
    private func persistMemos() {
        // A month of notes is kept; the memo itself stays in its folder.
        let old = Date().addingTimeInterval(-31 * 86_400)
        memos.removeAll { $0.done && $0.recorded < old }
        if let d = try? JSONEncoder().encode(memos) { try? d.write(to: memosURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    private func persistContacts() {
        if let d = try? JSONEncoder().encode(contacts) { try? d.write(to: contactsURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    private func persistFilms() {
        // Kept a month; older films' files go (once saved, they're in Photos).
        let old = Date().addingTimeInterval(-31 * 86_400)
        for f in films where (DateFormatter.posixDay.date(from: f.id) ?? Date()) < old { try? FileManager.default.removeItem(at: SmartWeek.folder.appendingPathComponent(f.file)) }
        films.removeAll { (DateFormatter.posixDay.date(from: $0.id) ?? Date()) < old }
        if let d = try? JSONEncoder().encode(films) { try? d.write(to: filmsURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    private func persistPapers() {
        if let d = try? JSONEncoder().encode(papers) { try? d.write(to: papersURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    private func persistCards() {
        if let d = try? JSONEncoder().encode(cards) { try? d.write(to: cardsURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    private func saveCollages() {
        if let d = try? JSONEncoder().encode(collages) { try? d.write(to: collagesURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    private func savePosts() {
        if let d = try? JSONEncoder().encode(posts) { try? d.write(to: postsURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    private func saveVideos() {
        if let d = try? JSONEncoder().encode(videos) { try? d.write(to: videosURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    private func saveReceipts() {
        if let d = try? JSONEncoder().encode(dealt) { try? d.write(to: dealtURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
        if let d = try? JSONEncoder().encode(receipts) { try? d.write(to: receiptsURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }
}

/// The background run: iPhone starts it when it judges best (usually overnight on the charger).
enum SmartRunWorker {
    static let taskID = "com.tenzy.toolkit.smartruns"

    static func registerBackground() {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: taskID, using: nil) { task in
            scheduleBackground()
            let work = Task { @MainActor in await SmartRunStore.shared.runDue(); task.setTaskCompleted(success: true) }
            task.expirationHandler = { work.cancel() }
        }
    }

    @MainActor static func scheduleBackground() {
        let store = SmartRunStore.shared
        let next = (SmartRunStore.built.compactMap { SmartRuns.nextDue(store.plan($0), after: Date()) } + [CustomRunStore.nextDue()].compactMap { $0 }).min()
        guard let next else { BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: taskID); return }
        let r = BGProcessingTaskRequest(identifier: taskID)
        r.requiresExternalPower = false
        r.requiresNetworkConnectivity = false
        // A little before the chosen time, so the work is usually done when the notification comes.
        r.earliestBeginDate = max(Date().addingTimeInterval(15 * 60), next.addingTimeInterval(-90 * 60))
        try? BGTaskScheduler.shared.submit(r)
    }
}

/// 25 Dec (Manan's Lock Screen: six separate autorun alerts at 8 PM, most "Tap and Tenzy finds…", and taps that
/// didn't open what he pressed): an autorun now alerts only once its result exists, all the autoruns that finished
/// together in ONE alert ("2 videos can be smaller · 20 photos to tidy"), and a tap opens that result — or, for
/// several, the list of them with one tap to each. Nothing is booked ahead, so autoruns take none of iPhone's 64
/// places (those are kept for medicines, the diary, bedtime and the person's own reminders). If iPhone gives the
/// background work no time, nothing is said; the results show when Tenzy opens.
enum SmartRunAlerts {
    static let digestID = "autoruns-digest"
    @MainActor static var batching = false
    static func id(_ k: SmartRuns.Kind, _ n: Int) -> String { "smartrun.\(k.rawValue).\(n)" }
    /// The page that shows what this autorun made.
    static func page(_ k: SmartRuns.Kind) -> String {
        switch k {
        case .receipts: return "smartreceipts"
        case .drives: return "smartdrives"
        case .overdueInvoices: return "smartinvoices"
        case .heavyVideos: return "smartvideos"
        case .tidyPhotos: return "smarttidy"
        case .readyToPost: return "smartposts"
        case .dayCollage: return "smartcollage"
        case .businessCards: return "smartcards"
        case .paperPDFs: return "smartpapers"
        case .weekFilm: return "smartweek"
        case .contactsBackup: return "smartcontacts"
        case .voiceNotes: return "smartmemos"
        }
    }

    /// One short line for what an autorun made.
    static func line(_ k: SmartRuns.Kind, _ n: Int) -> String {
        func c(_ one: String, _ many: String) -> String { "\(n) \(L(n == 1 ? one : many))" }
        switch k {
        case .receipts: return c("receipt for your expense sheet", "receipts for your expense sheet")
        case .drives: return c("drive to sort", "drives to sort")
        case .overdueInvoices: return c("invoice overdue", "invoices overdue")
        case .heavyVideos: return c("video can be smaller", "videos can be smaller")
        case .tidyPhotos: return c("photo to tidy", "photos to tidy")
        case .readyToPost: return c("clip ready to post", "clips ready to post")
        case .dayCollage: return L("your collage is ready")
        case .businessCards: return c("business card read", "business cards read")
        case .paperPDFs: return c("document made into a PDF", "documents made into PDFs")
        case .weekFilm: return L("your week's film is ready")
        case .contactsBackup: return c("contact gone since the last backup", "contacts gone since the last backup")
        case .voiceNotes: return c("voice memo written up", "voice memos written up")
        }
    }

    /// Nothing is booked ahead any more: this only clears what older versions booked.
    static func requests(_ k: SmartRuns.Kind, _ p: SmartRuns.Plan, waiting: Int, tidyBytes: Int64 = 0) -> [UNNotificationRequest] { [] }

    @MainActor static func schedule(_ k: SmartRuns.Kind, _ p: SmartRuns.Plan, waiting: Int) async {
        let ids = (0..<2).map { id(k, $0) }
        Task.detached(priority: .utility) { UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ids) }
    }

    /// The one alert for what's ready, or nil when nothing is. Pure, so it's tested.
    /// What "Do it for me" finished, and where it is now.
    static func doneLine(_ k: SmartRuns.Kind, _ n: Int) -> String {
        func c(_ one: String, _ many: String) -> String { "\(n) \(L(n == 1 ? one : many))" }
        switch k {
        case .receipts: return c("expense added to your sheet", "expenses added to your sheet")
        case .dayCollage: return L("your collage is saved in Photos")
        case .weekFilm: return L("your week's film is saved in Photos")
        case .readyToPost: return c("clip saved in Photos", "clips saved in Photos")
        default: return line(k, n)
        }
    }

    /// `own`: what the person's own tools made in this sweep — the page it opens, the tool's name and its line.
    static func digest(_ ready: [(SmartRuns.Kind, Int)], done: [SmartRuns.Kind: Int] = [:], own: [(page: String, title: String, line: String)] = []) -> UNMutableNotificationContent? {
        let r = ready.filter { $0.1 > 0 }
        let d = SmartRunStore.built.compactMap { k in done[k].flatMap { $0 > 0 ? (k, $0) : nil } }
        guard !r.isEmpty || !d.isEmpty || !own.isEmpty else { return nil }
        let c = UNMutableNotificationContent()
        let count = r.count + d.count + own.count
        c.title = count == 1 ? (own.first.map(\.title) ?? L((r.first ?? d.first!).0.title)) : L("Today's sweep is done")
        c.body = (d.map { doneLine($0.0, $0.1) } + own.map(\.line) + r.map { line($0.0, $0.1) }).joined(separator: " · ")
        c.sound = .default
        c.threadIdentifier = "autoruns"
        let all = d.map { page($0.0) } + own.map(\.page) + r.map { page($0.0) }
        c.userInfo = ["open": all.count == 1 ? all[0] : "autorunresults"]
        return c
    }

    /// After a run: says what's ready, in one alert — only when the person isn't in Tenzy.
    @MainActor static func ready(_ k: SmartRuns.Kind, count: Int) async {
        await schedule(k, SmartRunStore.shared.plan(k), waiting: count)
        if !batching { await tell() }
    }

    @MainActor static func tell() async {
        let store = SmartRunStore.shared
        let ready = SmartRunStore.built.filter { store.plan($0).on }.map { ($0, store.waitingCount($0)) }
        let away = UIApplication.shared.applicationState != .active
        guard away else { return }
        let done = store.takeFinished()
        let ownDone = CustomRunStore.shared.takeFinished()
        let own = CustomRunStore.shared.lines(done: ownDone)
        guard let c = digest(ready, done: done, own: own) else { return }
        let fresh = ready.map { "\($0.0.rawValue)=\($0.1)" }.joined(separator: ",") + "|" + done.map { "\($0.key.rawValue)=\($0.value)" }.sorted().joined(separator: ",")
            + "|" + own.map { $0.page + "=" + $0.line }.sorted().joined(separator: ",") + (own.isEmpty ? "" : "@\(Int(Date().timeIntervalSince1970))")
        let d = UserDefaults.standard
        guard d.string(forKey: "autoruns.told") != fresh else { return }   // the same results are never told twice
        d.set(fresh, forKey: "autoruns.told")
        let center = UNUserNotificationCenter.current()
        center.removeDeliveredNotifications(withIdentifiers: [digestID])
        try? await center.add(UNNotificationRequest(identifier: digestID, content: c, trigger: nil))
    }
}

/// Several autoruns finished together: each result, one tap away.
struct AutorunResultsView: View {
    @ObservedObject private var store = SmartRunStore.shared
    @ObservedObject private var own = CustomRunStore.shared
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        let mine = ChainStore.load().filter { CustomRuns.isOn($0) && !own.recent($0.id).isEmpty }
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                HStack {
                    Button { dismiss() } label: { Label(L("Back"), systemImage: "chevron.left").font(HandyFont.bodyStrong) }.accessibilityIdentifier("page-back")
                    Spacer()
                }
                Text(L("Ready for you")).font(HandyFont.display).accessibilityAddTraits(.isHeader)
                let ready = SmartRunStore.built.map { ($0, store.waitingCount($0)) }.filter { $0.1 > 0 }
                ForEach(mine) { c in
                    NavigationLink(value: CustomRuns.page(c.id)) {
                        HStack {
                            Image(systemName: "square.stack.3d.up.fill").foregroundStyle(HandyColor.accent).frame(width: 28)
                            let n = own.waitingCount(c.id)
                            Text(n > 0 ? CustomRuns.line(c.name, made: n, saved: 0, place: nil) : LF("%@: saved", c.name)).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                            Spacer()
                            Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary)
                        }.padding(HandySpacing.s12).background(RoundedRectangle(cornerRadius: 14).fill(HandyColor.surface))
                    }.accessibilityIdentifier("autorunresult-own-\(c.id)")
                }
                if ready.isEmpty && mine.isEmpty { Text(L("You've looked at everything your autoruns made.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary) }
                ForEach(ready, id: \.0) { k, n in
                    NavigationLink(value: SmartRunAlerts.page(k)) {
                        HStack {
                            Image(systemName: k.icon).foregroundStyle(Color(hex: k.hex)).frame(width: 28)
                            Text(SmartRunAlerts.line(k, n).prefix(1).capitalized + SmartRunAlerts.line(k, n).dropFirst()).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                            Spacer()
                            Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary)
                        }.padding(HandySpacing.s12).background(RoundedRectangle(cornerRadius: 14).fill(HandyColor.surface))
                    }.accessibilityIdentifier("autorunresult-\(k.rawValue)")
                }
            }.padding(HandySpacing.s16)
        }
        .accessibilityIdentifier("autorunresults")
        .toolbar(.hidden, for: .navigationBar)
    }
}


extension DateFormatter {
    /// "2026-11-25", the same everywhere.
    static let posixDay: DateFormatter = { let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd"; return f }()
}


/// The working card's bar and words, apart from the store so a tick never re-draws the whole autoruns page.
@MainActor final class RunMeter: ObservableObject {
    static let shared = RunMeter()
    @Published private(set) var share: Double = 0
    @Published private(set) var what: String = ""
    func show(_ s: Double, _ w: String) {
        let s = min(1, max(0, s))
        if w != what { what = w }
        // Whole percents only: a bar can't show less, and each change is a redraw.
        if (s * 100).rounded() != (share * 100).rounded() || (s == 0) != (share == 0) { share = s }
    }
}

/// Lets a progress report through at most every 0.2 s, and always the finishing one.
final class ProgressGate: @unchecked Sendable {
    private let lock = NSLock()
    private var last = Date.distantPast
    func pass(_ share: Double) -> Bool {
        lock.lock(); defer { lock.unlock() }
        let now = Date()
        guard share >= 1 || now.timeIntervalSince(last) >= 0.2 else { return false }
        last = now; return true
    }
}

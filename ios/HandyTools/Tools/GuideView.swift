import SwiftUI
import AVFoundation

/// "What to do with it", as a guided walk instead of a long list:
///   1. What you want — Tenzy looks at the photo and suggests the likeliest job, then up to six big choices.
///   2. How — the two or three best ways to do that job, each with a small preview made from the person's own photo.
///   3. Your result — the tool runs and ends on its preview, ready to save or share.
/// Back always goes one step back; nothing is ever more than three taps away.
struct GuideView: View {
    let given: Given
    let mine: [Chain]
    @Environment(\.dismiss) private var dismiss
    @State private var path: [Stop] = []
    @State private var clues: Guide.Clues?
    @StateObject private var previews = GuidePreviews()
    /// The lists below are worked out once per Guide, not on every redraw (5 Dec: GuideView.body was caught busy on
    /// main in PromiseTests; it re-sorted every flow and tool each time anything on the page changed).
    @StateObject private var memo = GuideMemo()
    /// Several photos: which are receipts, and what each says. Started as the page opens, so the first row can say how many there are.
    @StateObject private var receipts = ManyReceipts()
    private var isPhotos: Bool { isPhoto && given.count > 1 }

    enum Stop: Hashable { case goal(String), tool(String), chain(String), voices, open, converted(String), receipts, sheets, everything, word }
    /// What it is: the type at once, the subject about a second later, and what the person says it is.
    @StateObject private var eyes = GivenEyes()
    @State private var choosing = false
    /// The box "Something else? Tell me", and what it answered.
    @State private var wish = ""
    @State private var wishing = false
    @State private var wakeBox = 0
    @State private var answered: Wish?
    /// Steps put together from what was said ("make it a PDF and lock it"), run on this file.
    @State private var planned: Chain?
    private var what: WhatIsIt.Answer { eyes.answer(given) }

    /// Several different files handed over at once (a share, a drop): one page for all of them.
    private var isMany: Bool { given.files.count > 1 && given.count == 1 && !given.alike }
    /// The file page for one of several, opened on its own.
    @State private var each: Given?
    @State private var fileThumbs: [URL: UIImage] = [:]

    private var kind: ChainKind { given.payload.kind == .photoFile ? .image : given.payload.kind }
    private var isPhoto: Bool { kind == .image }

    /// Ready-made flows and the person's own that take this kind of thing (same rules the old list used).
    private var chains: [Chain] { memo.chains ?? memo.keep(chains: workOutChains()) }
    private func workOutChains() -> [Chain] {
        let text: String? = { if case .text(let t) = given.payload { return t } else { return nil } }()
        let offers = ChainStore.offers(for: kind, mine: mine, last: nil, text: text)
        if given.label == "A link" {
            let linkStart: Set<Block> = [.pageText, .cleanLinks, .makeQr, .scamCheck]
            let picked = offers.filter { linkStart.contains($0.steps.first?.block ?? .readText) }
            return picked.isEmpty ? offers : picked
        }
        if kind == .audio { return offers.filter { $0.steps.first?.block != .voiceChange } }
        return offers
    }
    /// Every tool for this kind, from the catalog (a new tool that takes this kind shows up by itself). File Opener is the
    /// Open row at the top, so it is never listed again below it.
    private var tools: [String] { ToolHandoff.tools(for: given.payload.kind).filter { id in id != "fileviewer" && TOOLS.contains { $0.id == id } } }

    /// Goals with what's in them — never more than six on the screen (the rest fold into "Something else").
    private var goals: [(goal: String, options: [Guide.Option])] { memo.goals ?? memo.keep(goals: workOutGoals()) }
    private func workOutGoals() -> [(goal: String, options: [Guide.Option])] {
        let all = Guide.sort(kind: kind, count: given.count, tools: tools, chains: chains, voices: kind == .audio)
        // Several photos: every job stands on the page, none behind "Something else".
        guard all.count > 6, given.count == 1 else { return all }
        let keep = Array(all.prefix(5))
        let rest = all.dropFirst(5).flatMap(\.options)
        return keep + [(goal: "more", options: Array(rest))]
    }
    private func options(_ goal: String) -> [Guide.Option] {
        let all = kind == .video ? (videoJobs.first { $0.goal == goal }?.options ?? []) : (goals.first { $0.goal == goal }?.options ?? [])
        // Never the same job twice (4 Dec recording: "Turn a photo into emoji art" listed twice): the first, best one stays.
        var seen = Set<String>()
        let unique = all.filter { seen.insert(Guide.title($0, count: given.count, kind: kind).lowercased()).inserted }
        // 10 Dec deep pass: a food photo was offered Face Emoji and Put Me In… near the top. What the photo can't use
        // (face jobs with no face, several-photo jobs for one) goes to the end, so the fitting ones lead.
        guard let c = clues else { return unique }
        return unique.enumerated().sorted { a, b in
            let fa = Guide.fits(a.element, clues: c), fb = Guide.fits(b.element, clues: c)
            return fa != fb ? fa : a.offset < b.offset
        }.map(\.element)
    }
    /// A video's ways, sorted into the jobs people think in (Guide.videoJobs) — the whole choice on one screen.
    private var videoJobs: [(goal: String, options: [Guide.Option])] { memo.videoJobs ?? memo.keep(videoJobs: workOutVideoJobs()) }
    private func workOutVideoJobs() -> [(goal: String, options: [Guide.Option])] {
        Guide.videoJobs(Guide.sort(kind: .video, count: 1, tools: tools, chains: chains, voices: false).flatMap(\.options))
    }

    /// UI tests only: leave parts of this screen out to find which part breaks ("-guideskip header,grid").
    static let skip: Set<String> = {
        guard Launch.uitest, let i = Launch.args.firstIndex(of: "-guideskip"), Launch.args.indices.contains(i + 1) else { return [] }
        return Set(Launch.args[i + 1].split(separator: ",").map(String.init))
    }()


    var body: some View {
        NavigationStack(path: $path) {
            Group { if given.fault != nil { broken } else if isMany { start } else { thePage } }
                .navigationDestination(for: Stop.self) { stop in destination(stop) }
                .navigationDestination(for: String.self) { id in ToolDestination(id: id) }
        }
        .asksBeforeLeaving(receipts.unsaved, change: receipts.entries.count, with: leaving)
        .interactiveDismissDisabled(!path.isEmpty || receipts.unsaved)
        .task { if given.fault == nil, !isMany, !Self.skip.contains("task") { await eyes.look(given) } }
        .sheet(isPresented: $choosing) { KindPicker(now: what.sure ? what.subject : nil) { eyes.told = $0 } }
        .task {
            Diagnostics.shared.crumb("Guide: \(given.label)")
            guard !Self.skip.contains("task") else { return }
            if kind == .audio, let u = given.source ?? given.files.first, !(await AudioStream.plays(u)) { mute = AudioStream.whyNot(u) }
            guard isPhoto else { return }
            if isPhotos {
                receipts.start(given.all)
                if SharedFileInbox.takeWantsReceipts() { path = [.receipts] }       // "Read 4 receipts" was tapped in the Share sheet
            }
            // The photo is decoded and shrunk off main; only the small copies come back.
            let payload = given.payload, more = given.more
            let all = await Task.detached(priority: .userInitiated) { (ToolHandoff.image(payload).map { [$0] } ?? []) + more }.value
            guard let first = all.first else { return }
            await previews.prepare(photos: all)
            let file: Data? = { if case .file(let d, _) = given.payload { return d } else { return nil } }()
            let c = await Guide.clues(first, count: given.count, file: file)
            clues = c
            // One photo with two receipts on it: offered as two, like two photos would be.
            if !isPhotos, DataGrab.unreadableReceipt(c.text) { receipts.start([given.payload], single: true) }       // it can't be read: its page keeps the photo and takes what's typed
            else if !isPhotos, c.text.lowercased().components(separatedBy: "total").count > 2, DataGrab.looksLikeReceipt(c.text) { receipts.start([given.payload], single: true) }
        }
    }

    // MARK: the page — what it is, Open, the jobs that fit, anything else, all tools

    /// The jobs for exactly this thing, best first. Worked out when what it is changes, not on every redraw.
    private var jobs: [(id: String, title: String)] {
        let a = what; if let k = memo.jobs, k.0 == a { return k.1 }
        return memo.keep(jobs: PageJobs.list(a, given.payload, mine: mine), for: a)
    }
    private func option(_ id: String) -> Guide.Option? { PageJobs.option(id, given.payload, mine: mine) }
    private func start(_ id: String) {
        Diagnostics.shared.crumb("Page: chose \(id)")
        if id == "word" { path.append(.word) } else if let o = option(id) { open(o) }
    }
    /// A recording this phone can't play: why, and what to do (from tenzy-upgrades-21dec).
    @State private var mute: String?

    private var thePage: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                WhatItIsCard(thumb: kind == .video ? poster : previews.thumbs.first, symbol: HeldFacts.symbol(given.payload).0, tint: HeldFacts.symbol(given.payload).1, answer: what, looking: eyes.seen == nil && isPhoto && !isPhotos,
                             together: togetherLine, name: ownName, line: cardLine.text, strong: cardLine.strong, extra: given.files.count > 1 ? given.files.count - 1 : given.count - 1, plays: kind == .video,
                             onOpen: { path.append(.open) }, pick: { eyes.told = $0 }, other: { choosing = true })
                    .accessibilityIdentifier(kind == .video ? "video-header" : "guide-file")
                leftOutLine
                if isPhotos { if receipts.unread > 0, receipts.count == 0, !receipts.reading { receiptsRow } else { leadRow } } else if receipts.count > 1 || receipts.entries.contains(where: { $0.block == DataGrab.typeIt }) { receiptsRow }     // the job that fits what was brought stands first, above Open
                if let mute { Label(L(mute), systemImage: "exclamationmark.triangle.fill").font(HandyFont.body).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("file-mute") }
                compactOpen
                if let f = found { FoundRow(found: f, text: eyes.seen?.text ?? "") }
                jobGrid
                TellMeBox(words: $wish, busy: wishing, wake: wakeBox) { askForIt() }
                if let w = answered { wishAnswer(w) }
                Button { path.append(.everything) } label: {
                    HStack { Image(systemName: "square.grid.2x2.fill").foregroundStyle(HandyColor.accent).accessibilityHidden(true); Text(L(allTitle)).font(PageFont.strong).foregroundStyle(HandyColor.textPrimary); Spacer(); Image(systemName: "chevron.right").font(.nunito(size: 13, weight: .semibold)).foregroundStyle(HandyColor.textSecondary).accessibilityHidden(true) }
                        .padding(.horizontal, 14).frame(minHeight: 50).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous)).overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(HandyColor.border, lineWidth: 1)).contentShape(Rectangle())
                }.buttonStyle(.plain).accessibilityIdentifier("all-tools")
            }
            .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s8)
        }
        .scrollBounceBehavior(.basedOnSize)
        .background(Ground())
        .navigationTitle(L("What now?")).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { leaving.leave { dismiss() } } } }
        .task { await videoLook() }
    }
    private var compactOpen: some View {
        Button { Diagnostics.shared.crumb("Guide: Open"); path.append(.open) } label: {
            HStack(spacing: 10) {
                Image(systemName: kind == .video || kind == .audio ? "play.fill" : "eye.fill").font(.nunito(size: 17, weight: .bold)).foregroundStyle(Color(hex: 0x2563EB)).frame(width: 36, height: 36).background(Color(hex: 0x2563EB).opacity(0.14), in: RoundedRectangle(cornerRadius: 11, style: .continuous)).accessibilityHidden(true)
                Text(L("Open")).font(PageFont.strong).foregroundStyle(HandyColor.textPrimary)
                if !textSize.isAccessibilitySize { Text(L(FileLanding.openLine(given))).font(PageFont.small).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.nunito(size: 13, weight: .semibold)).foregroundStyle(HandyColor.textSecondary).accessibilityHidden(true)
            }
            .padding(.horizontal, 10).frame(minHeight: 54).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous)).overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(HandyColor.border, lineWidth: 1)).contentShape(Rectangle())
        }.buttonStyle(.plain).accessibilityIdentifier("file-open")
    }
    @Environment(\.dynamicTypeSize) private var textSize
    @State private var gridWidth = 0.0
    private var jobGrid: some View {
        // What the first row for several photos already does isn't offered again below it.
        let list = jobs.filter { !isPhotos || $0.id != (allReceipts ? "chain-receipt-run" : "tool-collage") }, names = list.map { jobTitle($0) }
        let half = zip(list, names).map { j, n in PageFont.half(n, pro: j.id.hasPrefix("tool-") && ProMark.shows(String(j.id.dropFirst(5))), width: gridWidth == 0 ? 360 : gridWidth, size: textSize) }
        return VStack(spacing: 8) {
            ForEach(PageFont.rows(half), id: \.self) { row in
                HStack(spacing: 8) {
                    ForEach(row, id: \.self) { i in tile(list[i], names[i], first: i == 0) }
                    // One that fits half but has no partner keeps its half.
                    if row.count == 1, half[row[0]] { Color.clear.frame(maxWidth: .infinity, maxHeight: 1) }
                }
                .fixedSize(horizontal: false, vertical: true)
            }
        }
        .background(GeometryReader { g in Color.clear.onAppear { gridWidth = g.size.width }.onChange(of: g.size.width) { _, w in gridWidth = w } })
        .animation(.easeOut(duration: 0.2), value: list.map(\.id))
    }
    /// Exactly one job is lit, and only when it's sure what this is (or the person said so). With several photos that is the row above.
    private func tile(_ j: (id: String, title: String), _ name: String, first: Bool) -> some View {
        let o = option(j.id), look = o.map { OptionLook.of($0, kind: kind) } ?? ("doc.richtext.fill", Color(hex: 0x2563EB))
        return Button { start(j.id) } label: { JobTile(title: name, icon: look.0, tint: look.1, tool: j.id.hasPrefix("tool-") ? String(j.id.dropFirst(5)) : nil, first: first && what.sure && !isPhotos) }
            .buttonStyle(.plain).accessibilityIdentifier("job-\(j.id)")
    }
    /// "Make it smaller: 15 MB": the size it has now, where that's what the job is about.
    private func jobTitle(_ j: (id: String, title: String)) -> String {
        if j.id == "tool-fitit", let b = facts?.bytes, b > 5_000_000 { return LF("Make it smaller: %@", SizeTarget.format(b).replacingOccurrences(of: " ", with: "\u{00A0}")) }
        return L(j.title)
    }
    /// A day, a place or a number in a message, to act on at once. Nothing from a message with scam signs.
    private var found: FoundInWords? {
        guard let s = eyes.seen, s.answer.subject != .scamLike, given.payload.kind == .text || what.sure && [.chat, .email].contains(what.subject) else { return nil }
        if memo.found == nil { memo.found = FoundInWords.of(s.text) }
        return memo.found == FoundInWords() ? nil : memo.found
    }

    // MARK: what the card says

    private var allReceipts: Bool { receipts.count > 0 || receipts.reading && eyes.seen.map { $0.answer.sure && [.receipt, .restaurantBill].contains($0.answer.subject) } == true }
    private var togetherLine: String? {
        let n = given.files.count > 1 ? given.files.count : given.count; guard n > 1 else { return nil }
        guard isPhotos else { return LF(kind == .video ? "%d videos" : kind == .pdf ? "%d PDFs" : kind == .audio ? "%d recordings" : "%d files", n) }
        return PageJobs.together(n, receipts: receipts.count, reading: receipts.reading, looked: receipts.lookedAt, twice: receipts.twice, answer: eyes.seen?.answer, settled: eyes.settled)
    }
    /// Something a person uses: the total and the day, how long and how big, how many pages. Never dots per inch, never a camera's file number.
    private var cardLine: (text: String, strong: Bool) {
        if let f = eyes.seen?.facts, !f.isEmpty, !isPhotos { return (f.joined(separator: " · "), true) }
        if kind == .video { return (videoMeta, false) }
        func size(_ u: URL) -> Int { (try? u.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0 }
        var bytes = 0
        if given.files.count > 1 { for u in given.files { bytes += size(u) } } else if let u = given.source { bytes = size(u) } else if case .file(let d, _) = given.payload { bytes = d.count }
        var out: [String] = []
        if case .text(let t) = given.payload { let n = t.split(whereSeparator: { $0.isWhitespace }).count; return (LF(n == 1 ? "%d word" : "%d words", n), false) }
        if let n = eyes.seen?.pages, n > 0 { out.append(LF(n == 1 ? "%d page" : "%d pages", n)) }
        if kind == .audio, let s = eyes.seen?.seconds, s > 0 { out.append(LengthWords.of(s)) }
        if bytes > 0 { out.append(SizeTarget.format(bytes)) }
        return (out.joined(separator: " · "), false)
    }
    /// A name a person gave ("Lease.pdf"), short enough to stand whole. Not a photo's or a video's: those are the camera's.
    private var ownName: String? {
        guard ![.image, .photoFile, .video].contains(kind), given.count == 1, given.files.count < 2, let n = given.name, n.count <= 30, n.range(of: #"\d{5}|[0-9A-Fa-f]{8}|^(?:sample|IMG|DSC|temp)"#, options: .regularExpression) == nil else { return nil }
        return n
    }

    /// Several photos: one row that never jumps. It looks, counting up; then it reads the receipts, or puts the photos together when there are none.
    private var leadRow: some View {
        let n = given.count, looked = receipts.lookedAt, any = allReceipts
        let busy = receipts.reading || eyes.seen == nil && receipts.count == 0
        return Button {
            Diagnostics.shared.crumb(any ? "Guide: receipts" : "Guide: together")
            if any { path.append(.receipts) } else if let o = option("tool-collage") { open(o) }
        } label: {
            LeadRow(icon: any ? "receipt" : busy ? "sparkle.magnifyingglass" : "square.grid.2x2.fill", tint: Color(hex: 0x10B981),
                    title: any ? busy ? L("Read the receipts") : receipts.count == 1 ? L("Read 1 receipt") : LF("Read %d receipts", receipts.count) : busy ? LF("Looking at %d photos", n) : L("Make a collage"),
                    line: busy || any && looked < n ? LF("Looked at %1$d of %2$d", looked, n) : any ? L("Into your expenses or Excel") : LF("All %d in one picture", n),
                    lit: any, progress: busy ? receipts.progress : nil)
        }.buttonStyle(.plain).allowsHitTesting(any || !busy).accessibilityIdentifier(any ? "receipts-read" : busy ? "receipts-looking" : "lead-together")
    }

    private var allTitle: String {
        switch kind { case .image, .photoFile: return "All tools for photos"; case .video: return "All tools for videos"; case .audio: return "All tools for recordings"; case .pdf: return "All tools for PDFs"; case .text: return "All tools for words"; case .file: return "All tools for files" }
    }
    private var videoMeta: String {
        facts.map { f in [LengthWords.of(f.seconds), SizeTarget.format(f.bytes)].joined(separator: " · ") } ?? (given.needsConvert ? FileReaders.legacyVideoName(videoURL?.pathExtension.lowercased() ?? "") : "")
    }

    // MARK: "Something else? Tell me"

    private func askForIt() {
        let q = wish.trimmingCharacters(in: .whitespacesAndNewlines); guard !q.isEmpty, !wishing else { return }
        wishing = true; answered = nil
        let a = what, can = PageJobs.all(a, given.payload, mine: mine)
        Task {
            let w = await OffPool.run { Wish.read(q, file: a, kind: given.payload.kind, offered: can) }
            wishing = false
            Diagnostics.shared.crumb("Page: asked, \(w.want.rawValue)")
            switch w.want {
            case .do where w.plan != nil && w.cannot.isEmpty: planned = w.plan; if let p = w.plan { path.append(.chain(p.id)) }
            case .open where w.jobs.isEmpty: path.append(.open)
            case .do where w.sure && w.cannot.isEmpty && w.jobs.count == 1: start(w.jobs[0])
            default: withAnimation { answered = w }
            }
        }
    }
    /// Never a dead end: what can't be done is said plainly, then the closest jobs, one tap each.
    private func wishAnswer(_ w: Wish) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(w.answer ?? L(!w.cannot.isEmpty ? "Tenzy can't do that. The closest it can do:" : w.want == .build ? "To keep a helper for this, build it. Or do it now:" : w.want == .unclear || w.jobs.isEmpty ? "Not sure what you mean. Maybe one of these, or tell me more." : "Which one do you mean?"))
                .font(w.answer == nil ? PageFont.small : PageFont.title).foregroundStyle(w.answer == nil ? HandyColor.textSecondary : HandyColor.textPrimary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("tell-me-answer")
            ForEach(w.jobs.prefix(w.want == .unclear ? 2 : 3), id: \.self) { id in
                let o = option(id), look = o.map { OptionLook.of($0, kind: kind) } ?? ("doc.richtext.fill", Color(hex: 0x2563EB)), t = id == "word" ? "Turn into Word" : WhatIsItJobs.title(id, what)
                Button { start(id) } label: { JobTile(title: t.isEmpty ? (o.map { Guide.title($0, count: given.count, kind: kind) } ?? "") : L(t), icon: look.0, tint: look.1, tool: id.hasPrefix("tool-") ? String(id.dropFirst(5)) : nil) }
                    .buttonStyle(.plain).accessibilityIdentifier("wish-\(id)")
            }
            if w.want == .unclear { Button { withAnimation { answered = nil }; wakeBox += 1 } label: { Label(L("Tell me more"), systemImage: "text.bubble").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("wish-more") }
            if w.want == .build { Button { BuildThis.words = wish; dismiss(); NotificationCenter.default.post(name: .buildThis, object: nil) } label: { Label(L("Build a helper that does this"), systemImage: "wand.and.stars").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("wish-build") }
        }
        .transition(.opacity)
    }

    // MARK: all tools for this type

    /// Everything that takes this type, sorted by what it's for: nothing missing, nothing twice.
    private var everything: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                if kind == .video {
                    ForEach(videoJobs, id: \.goal) { j in
                        let goal = Guide.videoGoal(j.goal)
                        Button { pick(j.goal, j.options) } label: { ActionRow(icon: goal.icon, tint: j.goal == "stunning" ? Color(hex: 0xDB2777) : VideoTint.of(j.goal), title: L(goal.title), line: L(goal.line)) }.buttonStyle(.plain).accessibilityIdentifier("goal-\(j.goal)")
                    }
                } else {
                    ForEach(memo.whole ?? memo.keep(whole: Guide.sort(kind: kind, count: given.count, tools: tools, chains: chains, voices: kind == .audio)), id: \.goal) { g in
                        let goal = Guide.goal(g.goal, count: given.count)
                        Button { Diagnostics.shared.crumb("Guide: chose \(g.goal)"); path.append(.goal(g.goal)) } label: { ActionRow(icon: goal.icon, tint: Guide.tint(g.goal), title: L(goal.title), line: L(goal.line)) }.buttonStyle(.plain).accessibilityIdentifier("goal-\(g.goal)")
                    }
                }
                otherAppRows
            }.padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(L(allTitle)).navigationBarTitleDisplayMode(.inline)
    }

    // MARK: several different files

    @StateObject private var leaving = LeaveGuard()

    private var start: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                fileCard
                leftOutLine
                Text(L("What would you like to do?")).font(HandyFont.title).padding(.top, 4)
                openRow
                manyRows
            }
            .padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(L("File options")).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { leaving.leave { dismiss() } } } }
    }

    /// A file nothing can open: what's wrong with it and what to do, and no tools, since every one of them would fail.
    private var broken: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                HeldFileCard(thumb: nil, symbol: "exclamationmark.triangle.fill", tint: Color(hex: 0xF59E0B), title: given.leftOut.count > 1 ? "\(given.leftOut.count) " + L("files") : given.name ?? L("A file"), meta: given.leftOut.count > 1 ? given.leftOut.joined(separator: ", ") : fileMeta, extra: 0, onOpen: nil)
                Label(L(given.leftOut.count > 1 ? "These files are damaged, empty or only partly downloaded, so nothing can open them. Ask for them to be sent again, or pick other copies."
                        : given.fault == .empty ? "This file is empty: there is nothing in it. Ask for it to be sent again, or pick another copy."
                        : "This file is damaged or only partly downloaded, so nothing can open it. Ask for it to be sent again, or pick another copy."), systemImage: "exclamationmark.triangle.fill")
                    .font(HandyFont.body).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier(given.fault == .empty ? "file-empty" : "file-damaged")
            }.padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(L("File options")).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() } } }
    }
    @ViewBuilder private var leftOutLine: some View {
        if !given.leftOut.isEmpty {
            Label("\(L("Damaged or empty, so left out:")) \(given.leftOut.joined(separator: ", "))", systemImage: "exclamationmark.triangle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("files-left-out")
        }
    }

    // MARK: step 1 for a video — the same clean list, every job in plain words

    @State private var facts: VideoFacts?
    @State private var poster: UIImage?
    private var videoURL: URL? { if case .video(let u) = given.payload { return u }; return nil }
    private var hint: (goal: String, why: String)? { facts.map { Guide.videoHint(bytes: $0.bytes, seconds: $0.seconds, tall: $0.isTall) } }

    private func videoLook() async {
        guard let u = videoURL, !given.needsConvert, facts == nil else { return }
        facts = await VideoFacts.read(u)
        let gen = AVAssetImageGenerator(asset: AVURLAsset(url: u)); gen.appliesPreferredTrackTransform = true; gen.maximumSize = CGSize(width: 240, height: 240)
        if let cg = try? await gen.image(at: CMTime(seconds: min(1, max(0, (facts?.seconds ?? 0) / 3)), preferredTimescale: 600)).image { poster = UIImage(cgImage: cg) }
    }

    /// One job with a single way goes straight there; several show the ways (step 2).
    private func pick(_ goal: String, _ options: [Guide.Option]) {
        Diagnostics.shared.crumb("Guide: chose video \(goal)")
        if options.count == 1, let o = options.first { open(o) } else { path.append(.goal(goal)) }
    }

    /// The thing that was handed over: its picture, its name, its size and type. Tap it to read, play or scroll the
    /// whole thing in File Opener — even when no other app on the phone opens it.
    private var fileCard: some View {
        let look = HeldFacts.symbol(given.payload)
        let canOpen = !isPhoto && given.payload.kind != .text
        return HeldFileCard(thumb: isPhoto ? previews.thumbs.first : nil, symbol: look.0, tint: look.1,
                            title: given.name ?? (isPhoto ? clues.flatMap { Guide.caption($0) }.map { L($0) } : nil) ?? L(given.label), meta: fileMeta,
                            extra: given.files.count > 1 ? given.files.count - 1 : given.count - 1,
                            onOpen: canOpen ? { path.append(.open) } : nil)
        .accessibilityIdentifier(canOpen ? "guide-just-open" : "guide-file")
    }

    // MARK: step 2 — how?

    @ViewBuilder private func destination(_ stop: Stop) -> some View {
        switch stop {
        case .goal(let g): GoalScreen(goal: kind == .video ? Guide.videoGoal(g) : Guide.goal(g, count: given.count), options: options(g), kind: kind, count: given.count, previews: previews, open: open)
        case .tool(let id): ToolDestination(id: id)
        case .chain(let id):
            if let c = ([planned].compactMap { $0 } + chains + OwnFlows.all + ChainTemplates.all).first(where: { $0.id == id }) {
                if given.count > 1, isPhoto { ChainRunView(chain: c, initialMany: given.all) } else { ChainRunView(chain: c, initial: given.payload, initialRest: given.rest) }
            }
        case .voices: VoicePickerView(payload: given.payload)
        case .receipts: ManyReceiptsView(model: receipts) { path.append(.sheets) }.onAppear { receipts.goOn() }
        case .sheets: SheetsView()
        case .everything: everything
        case .word: MakeWordView(payload: given.payload, name: given.name)
        case .open: OpenedFileView(urls: FileLanding.openURLs(given))
        case .converted(let id):
            // An old video: the tool works on the MP4 copy, made first (progress and time left), then the tool opens.
            if let src = videoURL {
                ConvertThenOpen(source: src, kind: FileReaders.legacyVideoName(src.pathExtension.lowercased()), prepare: { mp4 in
                    if id.hasPrefix("tool-") { ToolHandoff.shared.put(.video(mp4), for: String(id.dropFirst(5))) }
                }) { mp4 in convertedDestination(id, mp4) }
            }
        }
    }

    @ViewBuilder private func convertedDestination(_ id: String, _ mp4: URL) -> some View {
        if id == "voices" { VoicePickerView(payload: .video(mp4)) }
        else if id.hasPrefix("chain-"), let c = chains.first(where: { "chain-" + $0.id == id }) { ChainRunView(chain: c, initial: .video(mp4)) }
        else if id.hasPrefix("tool-") { ToolDestination(id: String(id.dropFirst(5))) }
    }

    // MARK: step 3 — your result

    /// Open a choice inside this same walk, so Back comes straight back here (never to Home).
    private func open(_ o: Guide.Option) {
        Diagnostics.shared.crumb("Guide: opened \(o.id) with \(given.count)")
        if given.needsConvert {
            if case .tool(let id) = o, id == "video", path.last == .goal("cut") { VideoView.startMode = 1 }
            path.append(.converted(o.id)); return
        }
        switch o {
        case .tool(let id):
            if id == "video", path.last == .goal("cut") { VideoView.startMode = 1 }
            if ToolHandoff.suits(id, given.payload) {
                ToolHandoff.shared.put(given.payload, for: id, others: given.more)
                ToolHandoff.shared.putRest(given.rest, for: id)
                path.append(.tool(id))
            } else {
                // A tool made for PDFs gets a photo as a one-page PDF; a tool that reads pictures gets a PDF's first page.
                wishing = true
                Task { 
                    let all = await ToolHandoff.suited(id, given.payload)
                    wishing = false
                    ToolHandoff.shared.put(all.first ?? given.payload, for: id, others: all.dropFirst().compactMap { ToolHandoff.image($0) })
                    path.append(.tool(id))
                }
            }
        case .chain(let c): path.append(.chain(c.id))
        case .voices: path.append(.voices)
        }
    }

    // MARK: the Open row and the ways out — on every file page

    /// "2.4 MB · PDF" under the name; for several files, how many and how big together.
    private var fileMeta: String {
        guard isMany else {
            if case .file(let d, let ext) = given.payload, d.isEmpty || given.source != nil, let u = given.source {
                let size = (try? u.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? d.count
                return "\(SizeTarget.format(size)) · \(ext.isEmpty ? L("File") : ext.uppercased())"
            }
            return HeldFacts.meta(given.payload, count: given.count)
        }
        let total = given.files.reduce(0) { $0 + ((try? $1.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) }
        return "\(given.files.count) \(L("files")) · \(SizeTarget.format(total))"
    }

    /// Open: first on every file page (Manan, 14 Dec). Read, play or show the thing itself, right here.
    private var openRow: some View {
        Button { Diagnostics.shared.crumb("Guide: Open"); path.append(.open) } label: {
            ActionRow(icon: kind == .video || kind == .audio ? "play.fill" : "eye.fill", tint: Color(hex: 0x2563EB),
                      title: L("Open"), line: L(FileLanding.openLine(given)))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("file-open")
    }

    /// "Read 4 receipts", first on the page the moment one is seen; until then it says it's looking.
    @ViewBuilder private var receiptsRow: some View {
        if receipts.count > 0 {
            let n = receipts.count, some = n < given.count && !receipts.reading
            Button { Diagnostics.shared.crumb("Guide: receipts"); path.append(.receipts) } label: {
                ActionRow(icon: "receipt", tint: Color(hex: 0x10B981), preview: receipts.entries.first.flatMap { receipts.thumbs[$0.id] },
                          title: n == 1 ? L("Read 1 receipt") : String(format: L("Read %d receipts"), n),
                          line: L("Into your expenses or Excel"),
                          best: receipts.reading ? L("Still looking…") : some ? String(format: L("%1$d of %2$d photos look like receipts"), n, given.count) : L("These look like receipts"))
            }.buttonStyle(.plain).accessibilityIdentifier("receipts-read")
        } else if receipts.reading {
            ToolProgressBar(value: receipts.progress, label: L("Looking for receipts…"), showsTime: false).accessibilityIdentifier("receipts-looking")
        } else if receipts.unread > 0 {
            Button { receipts.tryAgain() } label: {
                ActionRow(icon: "arrow.clockwise", tint: HandyColor.amber, title: L("Try reading them again"), line: receipts.unread == 1 ? L("1 photo couldn't be read just now.") : String(format: L("%d photos couldn't be read just now."), receipts.unread))
            }.buttonStyle(.plain).accessibilityIdentifier("receipts-again")
        }
    }

    /// Several different files: what fits them all (send them all, zip them), then each one with its own page.
    @ViewBuilder private var manyRows: some View {
        VStack(spacing: HandySpacing.s12) {
            Button { SharePresenter.present(given.files) } label: {
                ActionRow(icon: "square.and.arrow.up", tint: Color(hex: 0x10B981), title: L("Share or save them all"), line: L("Send them on together"))
            }.buttonStyle(.plain).accessibilityIdentifier("file-share-all")
            if TOOLS.contains(where: { $0.id == "zipmaker" }) {
                Button {
                    ToolHandoff.shared.putFiles(given.files, for: "zipmaker")
                    path.append(.tool("zipmaker"))
                } label: {
                    ActionRow(icon: "doc.zipper", tint: Color(hex: 0x64748B), title: L("Zip them together"), line: L("One small file to send"))
                }.buttonStyle(.plain).accessibilityIdentifier("file-zip-all")
            }
            // Two or more of one kind among them: that kind's full page, holding all of them.
            ForEach(ManyFiles.groups(given.files), id: \.kind) { group in
                Button {
                    Task { each = await Task.detached(priority: .userInitiated) { FileLanding.given(for: group.files) }.value }
                } label: {
                    ActionRow(icon: group.kind.icon, tint: HandyColor.accent, preview: group.files.first.flatMap { fileThumbs[$0] }, title: String(format: L(group.words), group.files.count), line: L("Everything Tenzy can do with them together"))
                }.buttonStyle(.plain).accessibilityIdentifier("file-group-\(group.kind.rawValue)")
            }
            Text(L("Each file")).font(HandyFont.bodyStrong).frame(maxWidth: .infinity, alignment: .leading).padding(.top, 4)
            ForEach(Array(given.files.enumerated()), id: \.offset) { i, u in
                Button {
                    Task {
                        let g = await Task.detached(priority: .userInitiated) { FileLanding.given(for: [u]) }.value
                        each = g
                    }
                } label: {
                    ActionRow(icon: FileKind.of(ext: u.pathExtension).icon, tint: Color(hex: 0x6366F1), preview: fileThumbs[u], title: u.lastPathComponent, line: L("Open it and everything for it"))
                }.buttonStyle(.plain).accessibilityIdentifier("file-each-\(i)")
            }
        }
        .task {
            // A small picture of each, so they're known by sight and not by name.
            for u in given.files where fileThumbs[u] == nil { if let t = await ManyFiles.thumb(u) { fileThumbs[u] = t } }
        }
        .sheet(item: $each) { g in GuideView(given: g, mine: mine) }
    }

    /// Open with another app, and — for a kind Tenzy has no reader for — ask us to add it. Never a dead end.
    @ViewBuilder private var otherAppRows: some View {
        let urls = kind == .text ? [] : (given.source.map { [$0] } ?? [])
        if let u = urls.first {
            VStack(spacing: HandySpacing.s12) {
                Button { SharePresenter.present([u]) } label: {
                    ActionRow(icon: "arrow.up.forward.app", tint: Color(hex: 0x64748B), title: L("Open with another app"), line: L("Send it to an app made for it"))
                }.buttonStyle(.plain).accessibilityIdentifier("file-open-with")
                if FileLanding.unknownKind(u) {
                    Button { AskForType.send(ext: u.pathExtension, kind: L("File")) } label: {
                        ActionRow(icon: "envelope", tint: Color(hex: 0xF59E0B), title: L("Ask us to support this file type"), line: L("One tap writes the email for you"))
                    }.buttonStyle(.plain).accessibilityIdentifier("file-ask")
                }
            }
        }
    }
}

/// An old video, made into an MP4 on the phone before a tool works on it: progress and time left, then the tool opens
/// already holding the MP4. Converted once — the same file opened again is instant.
struct ConvertThenOpen<Content: View>: View {
    let source: URL
    let kind: String
    /// Runs with the MP4 just before the tool appears (a tool takes its hand-off when it appears).
    let prepare: (URL) -> Void
    let content: (URL) -> Content
    init(source: URL, kind: String, prepare: @escaping (URL) -> Void = { _ in }, @ViewBuilder content: @escaping (URL) -> Content) {
        self.source = source; self.kind = kind; self.prepare = prepare; self.content = content
    }
    @State private var mp4: URL?
    @State private var progress = 0.0
    @State private var started = Date()
    @State private var failed = false
    @State private var cancel = ConvertVideoCard.CancelFlag()

    var body: some View {
        Group {
            if let mp4 { content(mp4) }
            else if failed {
                ScrollView { NotYetCard(kind: kind, ext: source.pathExtension).padding(HandySpacing.gutter) }
            } else {
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                    Label(kind, systemImage: "film.stack").font(HandyFont.bodyStrong)
                    Text(L("Getting your video ready for this tool — it's made into an MP4 on your phone first."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    ProgressView(value: progress)
                    TimelineView(.periodic(from: started, by: 1)) { ctx in
                        Text(left(ctx.date)).font(HandyFont.caption.monospacedDigit()).foregroundStyle(HandyColor.textSecondary)
                    }
                }
                .cardStyle(padding: HandySpacing.s12)
                .padding(HandySpacing.gutter)
                .frame(maxHeight: .infinity, alignment: .top)
                .accessibilityIdentifier("file-converting")
            }
        }
        .background(Ground())
        .task(id: source) { await run() }
        .onDisappear { if mp4 == nil { cancel.on = true } }
    }

    private func left(_ now: Date) -> String {
        let spent = now.timeIntervalSince(started)
        guard progress > 0.03 else { return L("Starting…") }
        let rest = max(1, spent / progress - spent)
        return Duration.seconds(rest).formatted(.units(allowed: [.hours, .minutes, .seconds], width: .abbreviated, maximumUnitCount: 2)) + " " + L("left")
    }

    private func run() async {
        let out = LegacyVideo.cachedOutput(for: source)
        if FileManager.default.fileExists(atPath: out.path) { prepare(out); mp4 = out; return }
        started = Date()
        let flag = cancel, src = source
        let ok: Bool = await Task.detached(priority: .userInitiated) {
            do { try LegacyVideo.convert(src, to: out, progress: { p in Task { @MainActor in progress = p } }, cancelled: { flag.on }); return true }
            catch { return false }
        }.value
        if ok { prepare(out); mp4 = out } else if !flag.on { failed = true }
    }
}

/// "1 What · 2 How · 3 Result" — where the person is in the walk.
struct GuideSteps: View {
    let step: Int
    var body: some View {
        HStack(spacing: 6) {
            ForEach(Array(["What you want", "How", "Your result"].enumerated()), id: \.offset) { i, s in
                HStack(spacing: 4) {
                    Text("\(i + 1)").font(.nunito(size: 11, weight: .bold))
                        .frame(width: 18, height: 18)
                        .foregroundStyle(i + 1 <= step ? HandyColor.onAccent : HandyColor.textSecondary)
                        .background(i + 1 <= step ? HandyColor.accent : HandyColor.surface, in: Circle())
                    Text(L(s)).font(HandyFont.micro).foregroundStyle(i + 1 == step ? HandyColor.textPrimary : HandyColor.textSecondary)
                }
                if i < 2 { Rectangle().fill(HandyColor.border).frame(height: 1).frame(maxWidth: 24) }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(L("Step")) \(step) / 3")
    }
}

/// The colour of each video job's icon.
enum VideoTint {
    static func of(_ id: String) -> Color {
        switch id {
        case "post": return Color(hex: 0xE1306C)
        case "cut": return Color(hex: 0x0EA5E9)
        case "send": return Color(hex: 0x10B981)
        case "fun": return Color(hex: 0xEAB308)
        case "speed": return Color(hex: 0xF97316)
        case "sound": return Color(hex: 0x8B5CF6)
        case "words": return Color(hex: 0x3B82F6)
        case "photo": return Color(hex: 0x14B8A6)
        default: return Color(hex: 0x64748B)
        }
    }
}

/// Step 2: the few ways to do the chosen job, best first, each with a preview from the person's own photo.
private struct GoalScreen: View {
    let goal: Guide.Goal
    let options: [Guide.Option]
    let kind: ChainKind
    let count: Int
    @ObservedObject var previews: GuidePreviews
    let open: (Guide.Option) -> Void
    @State private var showAll = false

    private var visible: [Guide.Option] { showAll ? options : Array(options.prefix(3)) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                Text(L(goal.title)).font(HandyFont.title)
                Text(L(options.count == 1 ? "Here's the way to do it. Tap it to start." : "Pick one. Each shows what you'll get.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                ForEach(visible) { o in
                    Button { open(o) } label: {
                        OptionRow(option: o, kind: kind, count: count, preview: previews.image(o), snippet: previews.snippet(o))
                            .padding(.horizontal, HandySpacing.s16).padding(.vertical, HandySpacing.s12)
                            .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                            .shadow(color: .black.opacity(0.06), radius: 10, y: 3)
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("guide-\(o.id)")
                }
                if options.count > 3, !showAll {
                    MoreOptionsButton(title: "More ways", id: "guide-more", count: options.count - 3) { showAll = true; previews.make(options, kind: kind) }
                }
            }
            .padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(L(goal.title)).navigationBarTitleDisplayMode(.inline)
        .onAppear { previews.make(visible, kind: kind) }
    }
}

/// One way to do the job: a picture of the result (or its icon), a plain name, and what you get. Never cut off.
struct OptionRow: View {
    let option: Guide.Option
    let kind: ChainKind
    let count: Int
    var preview: UIImage? = nil
    var snippet: String? = nil
    var big = false

    private var side: CGFloat { big ? 72 : 60 }

    var body: some View {
        HStack(alignment: .top, spacing: HandySpacing.s12) {
            ZStack {
                if let preview {
                    // No badge laid over the picture: a badge overlaid on this preview made iOS's screen reading
                    // (VoiceOver, Voice Control, tests) recurse until the app ran out of stack — your 20 Nov crash
                    // after picking several photos. Proven on the test machine: with the overlay it closes, without it it doesn't.
                    Image(uiImage: preview).resizable().scaledToFill().frame(width: side, height: side).clipped().contentShape(Rectangle()).accessibilityHidden(true)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                } else {
                    badge(side)
                }
            }
            .frame(width: side, height: side)
            VStack(alignment: .leading, spacing: 3) {
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(Guide.title(option, count: count, kind: kind)).font(big ? HandyFont.cardTitle : HandyFont.bodyStrong)
                        .foregroundStyle(HandyColor.textPrimary).multilineTextAlignment(.leading)
                        .fixedSize(horizontal: false, vertical: true)
                    if case .tool(let id) = option, ProMark.shows(id) { ProMark() }
                }
                Text(L(Guide.gets(option, kind: kind))).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    .multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                if let snippet, !snippet.isEmpty {
                    Text("\u{201C}\(snippet)\u{201D}").font(HandyFont.micro).foregroundStyle(HandyColor.accent).lineLimit(2)
                }
                if case .chain(let c) = option, c.steps.count > 1 {
                    Text(c.steps.map { L($0.block.title) }.joined(separator: " → ")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                        .multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                }
            }
            Spacer(minLength: 0)
            Image(systemName: "chevron.right").font(.nunito(size: 13, weight: .semibold)).foregroundStyle(HandyColor.textSecondary).padding(.top, 4)
        }
        .contentShape(Rectangle())
        // One plain label, read out as a single button. Combining this row's children (a photo preview with a
        // badge laid over it) made iOS's screen reading recurse until the app ran out of stack — your 20 Nov
        // crash after picking several photos, whenever anything read the screen (VoiceOver, Voice Control, tests).
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(accessibilityText))
    }

    private var accessibilityText: String {
        var parts = [Guide.title(option, count: count, kind: kind), L(Guide.gets(option, kind: kind))]
        if case .tool(let id) = option, ProMark.shows(id) { parts.append("Pro") }
        if let snippet, !snippet.isEmpty { parts.append(snippet) }
        return parts.joined(separator: ". ")
    }

    @ViewBuilder private func badge(_ size: CGFloat) -> some View {
        switch option {
        case .chain(let c): BlockBadge(block: Guide.keyBlock(c, kind: kind), size: size)
        case .tool(let id):
            let t = TOOLS.first { $0.id == id }
            Image(systemName: t?.icon ?? "wrench.and.screwdriver.fill")
                .font(.nunito(size: size * 0.42, weight: .semibold)).foregroundStyle(HandyColor.accent)
                .frame(width: size, height: size)
                .background(HandyColor.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: size * 0.3, style: .continuous))
                .accessibilityHidden(true)
        case .voices:
            Text("🐿️").font(.nunito(size: size * 0.5)).frame(width: size, height: size)
                .background(HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: size * 0.3, style: .continuous))
        }
    }
}

/// Small previews of each choice, made from the person's own photo on a small copy, one at a time (light on battery).
@MainActor final class GuidePreviews: ObservableObject {
    @Published private(set) var thumbs: [UIImage] = []
    @Published private var images: [String: UIImage] = [:]
    @Published private var texts: [String: String] = [:]
    private var asked = Set<String>()
    private var queue: [Guide.Option] = []
    private var running = false
    private var small: UIImage?

    func image(_ o: Guide.Option) -> UIImage? { images[o.id] }
    func snippet(_ o: Guide.Option) -> String? { texts[o.id] }

    func prepare(photos: [UIImage]) async {
        guard thumbs.isEmpty, !photos.isEmpty else { return }
        let (t, sm) = await Task.detached(priority: .userInitiated) {
            (photos.prefix(4).map { $0.resized(maxDimension: 240) }, photos.first?.resized(maxDimension: 480))
        }.value
        thumbs = t; small = sm
    }

    func make(_ options: [Guide.Option], kind: ChainKind) {
        guard kind == .image, small != nil else { return }
        for o in options where !asked.contains(o.id) { asked.insert(o.id); queue.append(o) }
        guard !running else { return }
        running = true
        Task { await drain() }
    }

    private func drain() async {
        while !queue.isEmpty {
            let o = queue.removeFirst()
            guard let img = small else { break }
            switch o {
            case .tool(let id): if let p = await toolPreview(id, img) { images[o.id] = p }
            case .chain(let c) where Guide.previewable(c):
                if case .success(let out) = await ChainRunner.run(c, input: .image(img), dryRun: true) {
                    switch out {
                    case .text(let t):
                        let line = t.split(separator: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.first { !$0.isEmpty } ?? ""
                        texts[o.id] = String(line.prefix(70))
                    default: if let p = ToolHandoff.image(out) { images[o.id] = p }
                    }
                }
            default: break
            }
        }
        running = false
    }

    private func toolPreview(_ id: String, _ img: UIImage) async -> UIImage? {
        switch id {
        case "comicstrip": return await Task.detached(priority: .utility) { ChainFun.art(img, style: "comic", long: 480) }.value
        case "sticker", "faceemoji":
            let c = Chain(id: "preview-\(id)", name: "", steps: [ChainStep(block: id == "sticker" ? .sticker : .emojiFaces)])
            if case .success(let out) = await ChainRunner.run(c, input: .image(img), dryRun: true) { return ToolHandoff.image(out) }
            return nil
        case "collage", "animate":
            guard thumbs.count > 1 else { return nil }
            return Guide.mosaic(thumbs)
        default: return nil
        }
    }
}

/// Holds GuideView's worked-out lists for the life of one Guide. Not @Published: filling it must not redraw.
final class GuideMemo: ObservableObject {
    var chains: [Chain]?
    var goals: [(goal: String, options: [Guide.Option])]?
    var videoJobs: [(goal: String, options: [Guide.Option])]?
    var whole: [(goal: String, options: [Guide.Option])]?
    var jobs: (WhatIsIt.Answer, [(id: String, title: String)])?
    var found: FoundInWords?
    func keep(jobs j: [(id: String, title: String)], for a: WhatIsIt.Answer) -> [(id: String, title: String)] { jobs = (a, j); return j }
    func keep(whole w: [(goal: String, options: [Guide.Option])]) -> [(goal: String, options: [Guide.Option])] { whole = w; return w }
    func keep(chains c: [Chain]) -> [Chain] { chains = c; return c }
    func keep(goals g: [(goal: String, options: [Guide.Option])]) -> [(goal: String, options: [Guide.Option])] { goals = g; return g }
    func keep(videoJobs v: [(goal: String, options: [Guide.Option])]) -> [(goal: String, options: [Guide.Option])] { videoJobs = v; return v }
}

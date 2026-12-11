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

    enum Stop: Hashable { case goal(String), tool(String), chain(String), voices }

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
    private var tools: [String] { ToolHandoff.tools(for: given.payload.kind).filter { id in TOOLS.contains { $0.id == id } } }

    /// Goals with what's in them — never more than six on the screen (the rest fold into "Something else").
    private var goals: [(goal: String, options: [Guide.Option])] { memo.goals ?? memo.keep(goals: workOutGoals()) }
    private func workOutGoals() -> [(goal: String, options: [Guide.Option])] {
        let all = Guide.sort(kind: kind, count: given.count, tools: tools, chains: chains, voices: kind == .audio)
        guard all.count > 6 else { return all }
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

    private var guess: Guide.Guess? { clues.flatMap { Guide.guess($0, kind: kind) } }
    private var suggested: Guide.Option? {
        guard let g = guess else { return nil }
        return Guide.pick(g, from: options(g.goal))
    }

    var body: some View {
        NavigationStack(path: $path) {
            Group { if kind == .video { videoStart } else { start } }
                .navigationDestination(for: Stop.self) { stop in destination(stop) }
                .navigationDestination(for: String.self) { id in ToolDestination(id: id) }
        }
        .interactiveDismissDisabled(!path.isEmpty)
        .task {
            Diagnostics.shared.crumb("Guide: \(given.label)")
            guard !Self.skip.contains("task") else { return }
            guard isPhoto else { return }
            // The photo is decoded and shrunk off main; only the small copies come back.
            let payload = given.payload, more = given.more
            let all = await Task.detached(priority: .userInitiated) { (ToolHandoff.image(payload).map { [$0] } ?? []) + more }.value
            guard let first = all.first else { return }
            await previews.prepare(photos: all)
            let file: Data? = { if case .file(let d, _) = given.payload { return d } else { return nil } }()
            let c = await Guide.clues(first, count: given.count, file: file)
            clues = c
            if let s = suggested { previews.make([s], kind: kind) }
        }
    }

    // MARK: step 1 — what would you like to do?

    /// The first five jobs show; the rest sit behind "More options" so the page stays one clean screen.
    @State private var showAllGoals = false
    private static let firstRows = 5

    private var start: some View {
        // Tenzy's guess goes to the top of the list, so the likely job is the first row.
        let ordered = goals.sorted { a, b in a.goal == guess?.goal && b.goal != guess?.goal }
        let shown = showAllGoals || Self.skip.contains("allgoals") ? ordered : Array(ordered.prefix(Self.firstRows))
        return ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                if !Self.skip.contains("header") { fileCard }
                Text(L("What would you like to do?")).font(HandyFont.title).padding(.top, 4)
                if Self.skip.contains("suggest") { EmptyView() }
                else if let s = suggested, let g = guess { suggestion(s, why: g.why, goal: g.goal) }
                else if isPhoto && clues == nil { ToolProgressBar(label: "Looking at your photo…", showsTime: false) }
                if !Self.skip.contains("grid") {
                    VStack(spacing: HandySpacing.s12) {
                        ForEach(shown, id: \.goal) { g in
                            let goal = Guide.goal(g.goal, count: given.count)
                            Button { Diagnostics.shared.crumb("Guide: chose \(g.goal)"); path.append(.goal(g.goal)) } label: {
                                ActionRow(icon: goal.icon, tint: Guide.tint(g.goal), title: L(goal.title), line: L(goal.line))
                            }
                            .buttonStyle(.plain).accessibilityIdentifier("goal-\(g.goal)")
                        }
                    }
                    if shown.count < ordered.count {
                        MoreOptionsButton(count: ordered.count - shown.count) { withAnimation(.easeOut(duration: 0.2)) { showAllGoals = true } }
                    }
                }
                if goals.isEmpty {
                    Text("No tool takes \(given.payload.kind.label) yet. Close this, tap Blank, and build one that starts with it.")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
            }
            .padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(L("File options")).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() } } }
    }

    // MARK: step 1 for a video — the same clean list, every job in plain words

    @State private var facts: VideoFacts?
    @State private var poster: UIImage?
    @State private var showAllVideoJobs = false
    private var videoURL: URL? { if case .video(let u) = given.payload { return u }; return nil }
    private var hint: (goal: String, why: String)? { facts.map { Guide.videoHint(bytes: $0.bytes, seconds: $0.seconds, tall: $0.isTall) } }

    private var videoStart: some View {
        // The wow job first, then the job Tenzy thinks fits this clip, then the rest.
        let jobs = videoJobs.sorted { a, b in
            func rank(_ g: String) -> Int { g == "stunning" ? 0 : g == hint?.goal ? 1 : 2 }
            return rank(a.goal) < rank(b.goal)
        }
        let shown = showAllVideoJobs ? jobs : Array(jobs.prefix(Self.firstRows))
        return ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                videoCard
                Text(L("What would you like to do?")).font(HandyFont.title).padding(.top, 4)
                VStack(spacing: HandySpacing.s12) {
                    ForEach(shown, id: \.goal) { j in
                        let goal = Guide.videoGoal(j.goal)
                        Button { pick(j.goal, j.options) } label: {
                            ActionRow(icon: goal.icon, tint: j.goal == "stunning" ? Color(hex: 0xDB2777) : VideoTint.of(j.goal),
                                      title: L(goal.title), line: L(goal.line), best: hint?.goal == j.goal ? L(hint?.why ?? "") : nil)
                        }
                        .buttonStyle(.plain).accessibilityIdentifier("goal-\(j.goal)")
                    }
                }
                if shown.count < jobs.count {
                    MoreOptionsButton(count: jobs.count - shown.count) { withAnimation(.easeOut(duration: 0.2)) { showAllVideoJobs = true } }
                }
            }
            .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s12)
        }
        .background(Ground())
        .navigationTitle(L("Your video")).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() } } }
        .task {
            guard let u = videoURL else { return }
            facts = await VideoFacts.read(u)
            let gen = AVAssetImageGenerator(asset: AVURLAsset(url: u)); gen.appliesPreferredTrackTransform = true; gen.maximumSize = CGSize(width: 240, height: 240)
            if let cg = try? await gen.image(at: CMTime(seconds: min(1, max(0, (facts?.seconds ?? 0) / 3)), preferredTimescale: 600)).image { poster = UIImage(cgImage: cg) }
        }
    }

    /// One job with a single way goes straight there; several show the ways (step 2).
    private func pick(_ goal: String, _ options: [Guide.Option]) {
        Diagnostics.shared.crumb("Guide: chose video \(goal)")
        if options.count == 1, let o = options.first { open(o) } else { path.append(.goal(goal)) }
    }

    /// The video itself: a frame to tap and watch, its name, how long and big it is.
    private var videoCard: some View {
        let meta = facts.map { f in
            [VideoFacts.clock(f.seconds), SizeTarget.format(f.bytes), L(f.isTall ? "Tall" : f.size.width > f.size.height ? "Sideways" : "Square"), f.hasSound ? nil : L("No sound")]
                .compactMap { $0 }.joined(separator: " · ")
        } ?? L("Tap the picture to watch it")
        return HeldFileCard(thumb: poster, symbol: "film.fill", tint: Color(hex: 0x0EA5E9), title: given.name ?? L("Your video"), meta: meta, plays: true) {
            if let u = ToolHandoff.fileURL(given.payload, name: "Video") { FileOpenInbox.shared.receive(u); path.append(.tool("fileviewer")) }
        }
        .accessibilityIdentifier("video-header")
    }

    /// The thing that was handed over: its picture, its name, its size and type. Tap it to read, play or scroll the
    /// whole thing in File Opener — even when no other app on the phone opens it.
    private var fileCard: some View {
        let look = HeldFacts.symbol(given.payload)
        let canOpen = !isPhoto && given.payload.kind != .text
        return HeldFileCard(thumb: isPhoto ? previews.thumbs.first : nil, symbol: look.0, tint: look.1,
                            title: given.name ?? (isPhoto ? clues.flatMap { Guide.caption($0) }.map { L($0) } : nil) ?? L(given.label), meta: HeldFacts.meta(given.payload, count: given.count),
                            extra: given.count - 1,
                            onOpen: canOpen ? {
                                if let url = ToolHandoff.fileURL(given.payload, name: "File") { FileOpenInbox.shared.receive(url); path.append(.tool("fileviewer")) }
                            } : nil)
        .accessibilityIdentifier(canOpen ? "guide-just-open" : "guide-file")
    }

    /// Tenzy's best guess, one tap from the result: a row like the rest, with why it fits and a preview when there is one.
    private func suggestion(_ o: Guide.Option, why: String, goal: String) -> some View {
        let g = Guide.goal(goal, count: given.count)
        return Button { open(o) } label: {
            ActionRow(icon: g.icon, tint: Guide.tint(goal), preview: Self.skip.contains("preview") ? nil : previews.image(o),
                      title: Guide.title(o, count: given.count, kind: kind), line: previews.snippet(o).map { "\u{201C}\($0)\u{201D}" } ?? L(Guide.gets(o, kind: kind)),
                      best: L(why))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("guide-suggested")
        .accessibilityHint(L("Opens it straight away"))
    }

    // MARK: step 2 — how?

    @ViewBuilder private func destination(_ stop: Stop) -> some View {
        switch stop {
        case .goal(let g): GoalScreen(goal: kind == .video ? Guide.videoGoal(g) : Guide.goal(g, count: given.count), options: options(g), kind: kind, count: given.count, previews: previews, open: open)
        case .tool(let id): ToolDestination(id: id)
        case .chain(let id):
            if let c = chains.first(where: { $0.id == id }) {
                if given.count > 1, isPhoto { ChainRunView(chain: c, initialMany: given.all) } else { ChainRunView(chain: c, initial: given.payload) }
            }
        case .voices: VoicePickerView(payload: given.payload)
        }
    }

    // MARK: step 3 — your result

    /// Open a choice inside this same walk, so Back comes straight back here (never to Home).
    private func open(_ o: Guide.Option) {
        Diagnostics.shared.crumb("Guide: opened \(o.id) with \(given.count)")
        switch o {
        case .tool(let id):
            if id == "video", path.last == .goal("cut") { VideoView.startMode = 1 }
            ToolHandoff.shared.put(given.payload, for: id, others: given.more)
            path.append(.tool(id))
        case .chain(let c): path.append(.chain(c.id))
        case .voices: path.append(.voices)
        }
    }
}

/// "1 What · 2 How · 3 Result" — where the person is in the walk.
struct GuideSteps: View {
    let step: Int
    var body: some View {
        HStack(spacing: 6) {
            ForEach(Array(["What you want", "How", "Your result"].enumerated()), id: \.offset) { i, s in
                HStack(spacing: 4) {
                    Text("\(i + 1)").font(.system(size: 11, weight: .bold))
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
                Text(Guide.title(option, count: count, kind: kind)).font(big ? HandyFont.cardTitle : HandyFont.bodyStrong)
                    .foregroundStyle(HandyColor.textPrimary).multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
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
            Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundStyle(HandyColor.textSecondary).padding(.top, 4)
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
        if let snippet, !snippet.isEmpty { parts.append(snippet) }
        return parts.joined(separator: ". ")
    }

    @ViewBuilder private func badge(_ size: CGFloat) -> some View {
        switch option {
        case .chain(let c): BlockBadge(block: Guide.keyBlock(c, kind: kind), size: size)
        case .tool(let id):
            let t = TOOLS.first { $0.id == id }
            Image(systemName: t?.icon ?? "wrench.and.screwdriver.fill")
                .font(.system(size: size * 0.42, weight: .semibold)).foregroundStyle(HandyColor.accent)
                .frame(width: size, height: size)
                .background(HandyColor.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: size * 0.3, style: .continuous))
                .accessibilityHidden(true)
        case .voices:
            Text("🐿️").font(.system(size: size * 0.5)).frame(width: size, height: size)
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
    func keep(chains c: [Chain]) -> [Chain] { chains = c; return c }
    func keep(goals g: [(goal: String, options: [Guide.Option])]) -> [(goal: String, options: [Guide.Option])] { goals = g; return g }
    func keep(videoJobs v: [(goal: String, options: [Guide.Option])]) -> [(goal: String, options: [Guide.Option])] { videoJobs = v; return v }
}

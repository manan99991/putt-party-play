import SwiftUI
import PhotosUI
@preconcurrency import Translation
import AVFoundation

/// Translate — type it, say it, or photograph it, in any pair of Apple's on-device languages. Talk
/// mode runs a two-way conversation: tap your side, speak, the other person reads and hears theirs.
/// Works offline once the languages are downloaded; nothing is sent to us.
struct TranslateView: View {
    @EnvironmentObject var store: StoreManager
    private enum Mode: Int, CaseIterable { case text, talk, photo, travel; var title: String { L(["Text", "Talk", "Photo", "Travel"][rawValue]) } }
    /// Shown full screen in big type for the other person, the right way up for them.
    @State private var big: BigText?
    struct BigText: Identifiable { let id = UUID(); let text: String }
    @State private var mode: Mode = .text
    @AppStorage("translate.from") private var fromCode = "en"
    @AppStorage("translate.to") private var toCode = "es"
    @State private var input = ""
    @State private var output = ""
    @State private var config: TranslationSession.Configuration?
    @State private var pending: (text: String, from: String, to: String, speak: Bool)?
    @State private var errorText: String?
    @State private var busy = false
    /// One running job at a time; every step checks it still owns the screen, so a stale result can never land.
    @State private var jobID = 0
    @State private var jobDone = 0
    @State private var jobTotal = 0
    @State private var stage = ""
    @State private var partial: [Int: String] = [:]
    @State private var canRetry = false
    @StateObject private var speech = SpeechStream()
    @StateObject private var speaker = Speaker()
    @State private var talkingSide: Int? = nil      // 0 = "from" speaks, 1 = "to" speaks
    @State private var exchanges: [(side: Int, heard: String, said: String)] = []
    @State private var photoItem: PhotosPickerItem?
    @State private var photoText = ""
    private enum PickerSide: Int, Identifiable { case from, to; var id: Int { rawValue } }
    @State private var showPicker: PickerSide? = nil
    @State private var travelCat = 0
    /// The phrase last tapped (highlighted, and its translation shown above the list).
    @State private var shownPhrase: String?
    /// The phrasebook in the person's own language, keyed by the English original.
    @State private var yours: [String: String] = [:]
    @State private var listConfig: TranslationSession.Configuration?
    @State private var listBusy = false
    /// Face to face: the phone flat between two people, each half facing its reader, big type, one mic each.
    @State private var faceToFace = false
    @AppStorage("translate.favs") private var favsRaw = ""
    private var favs: Set<String> { Set(favsRaw.split(separator: "\n").map(String.init)) }

    private var overQuota: Bool { !Usage.hasRoom("translate", limit: Limits.freeTranslatePerDay) }
    // Translating a language into itself is a no-op — block it (and never spend a free turn on it).
    private var sameLang: Bool { fromCode == toCode }
    /// Every language this phone can translate, asked of the phone. The short list only stands in until it answers (or where it can't).
    @State private var offered: [String] = TranslateView.languages.map(\.code)
    @ObservedObject private var kept = TranslateHistory.shared
    @State private var showKept = false
    @State private var foundLang: String?
    @State private var photo: UIImage?
    @State private var photoPieces: [PhotoTranslate.Piece] = []
    @State private var photoMade: UIImage?
    @State private var showOriginal = false
    static let languages: [(code: String, name: String)] = ["en", "es", "fr", "de", "it", "pt", "zh", "ja", "ko", "ar", "hi", "ru", "nl", "pl", "tr", "th", "vi", "id", "uk", "sv"].map { ($0, Locale.current.localizedString(forLanguageCode: $0) ?? $0) }

    var body: some View {
        ToolPage(title: "Translate", subtitle: "Type, talk, or photograph — on-device translation that works offline and stays private.", working: busy) {
            // How to use, for the mode you're in (Manan, 23 Nov: "I didn't get any understanding on how the tool worked").
            HowTo("translate-\(mode.rawValue)", howSteps).id("howto-\(mode.rawValue)")
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(Mode.allCases, id: \.rawValue) { m in HChip(text: m.title, selected: mode == m) { mode = m; errorText = nil } }
            }
            languageBar
            if let foundLang, mode == .text || mode == .photo {
                Label(LF("This is in %@, so that's what Tenzy translated from.", name(foundLang)), systemImage: "sparkles").font(HandyFont.caption).foregroundStyle(HandyColor.accent)
                    .frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("translate-found")
            }
            switch mode {
            case .text: textPanel
            case .talk: talkPanel
            case .photo: photoPanel
            case .travel: travelPanel
            }
            if busy, mode != .travel { workStatus }
            if let errorText { SayText(errorText).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
            if canRetry, !busy { Button { retry() } label: { Label(L("Try again"), systemImage: "arrow.clockwise").frame(maxWidth: .infinity) }.secondaryButton() }
            if !store.isPremium { QuotaChip(name: "translate", limit: Limits.freeTranslatePerDay).environmentObject(store) }
            if overQuota { LimitReachedBanner(message: "You've used today's \(Limits.freeTranslatePerDay) free translations.") }
            Text(L("First use of a language pair downloads it (Settings › Translate › Downloaded Languages). After that it's fully offline.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }
        .asksBeforeLeaving(!exchanges.isEmpty, change: exchanges.count)
        .translationTask(config) { session in
            guard let p = pending else { await MainActor.run { busy = false }; return }
            let id = jobID
            if Launch.stallTranslate { try? await Task.sleep(nanoseconds: 3_600_000_000_000); return }   // UI test: a translator that never answers
            // Line by line, in a batch: a menu is a few hundred short lines, and one giant block is what used to stall.
            let ls = p.text.components(separatedBy: "\n")
            let idx = ls.indices.filter { TranslateLines.worthTranslating(ls[$0]) }
            guard !idx.isEmpty else { await MainActor.run { if id == jobID { finish(ls, [:], p, complete: true) } }; return }
            let reqs = idx.map { TranslationSession.Request(sourceText: ls[$0], clientIdentifier: String($0)) }
            do {
                var got: [Int: String] = [:]
                for try await r in session.translate(batch: reqs) {
                    if let k = r.clientIdentifier, let i = Int(k) { got[i] = r.targetText }
                    let snapshot = got
                    await MainActor.run { if id == jobID { jobDone = snapshot.count; partial = snapshot } }
                }
                await MainActor.run { if id == jobID { finish(ls, got, p, complete: true) } }
            } catch {
                await MainActor.run {
                    guard id == jobID else { return }
                    if partial.isEmpty { busy = false; canRetry = true; errorText = L("Couldn't translate — if this is the first time, iOS is downloading the language. Try again in a moment.") }
                    else { stalled(id) }
                }
            }
        }
        .onChange(of: speech.running) { was, now in if was, !now, let side = talkingSide { Task { @MainActor in await speech.finish(); heard(side) } } }
        .fullScreenCover(item: $big) { b in BigTextView(text: b.text) }
        .fullScreenCover(isPresented: $faceToFace) {
            FaceToFaceView(meCode: fromCode, themCode: toCode,
                           forMe: exchanges.last(where: { $0.side == 1 })?.said, forThem: exchanges.last(where: { $0.side == 0 })?.said,
                           live: speech.running ? speech.live : "", activeSide: speech.running ? talkingSide : nil, busy: busy,
                           talk: { startTalk($0) }, close: { speech.stop(); faceToFace = false })
        }
        .onChange(of: photoItem) { _, item in
            guard let item else { return }
            let id = beginJob("Opening the photo…")
            Task {
                let d = await item.loadData()
                // Forget the pick, so choosing the very same photo again works instead of doing nothing.
                await MainActor.run { photoItem = nil }
                guard let d, let img = BigPhoto.open(d) else {
                    await MainActor.run { if id == jobID { busy = false; errorText = L("Couldn't open that photo. If it's in iCloud, give it a moment and pick it again.") } }
                    return
                }
                await readPhoto(img, id)
            }
        }
        .handoff("translate") { p in
            if case .text(let t) = p { input = t; translate(t, from: fromCode, to: toCode, speak: false) }
            else if let img = ToolHandoff.image(p) { let id = beginJob("Reading the photo…"); Task { await readPhoto(img, id) } }
        }
        .task {
            let ids = await LanguageAvailability().supportedLanguages.map(\.minimalIdentifier)
            var seen = Set<String>(); let all = (ids + [fromCode, toCode]).filter { seen.insert($0).inserted }
            if ids.count > 1 { offered = all }
        }
        .sheet(isPresented: $showKept) { TranslateKept(name: name) { i in input = i.text; output = i.result; fromCode = i.from; toCode = i.to; mode = .text; foundLang = nil; showKept = false } }
        .onAppear { if Launch.sample, input.isEmpty { input = "Where is the nearest pharmacy? My son has a fever." } }
        .onDisappear { speech.stop(); speaker.stop() }
        .sheet(item: $showPicker) { which in
            LangList(codes: offered, other: which == .from ? toCode : fromCode, selected: which == .from ? $fromCode : $toCode)
        }
    }

    private var howSteps: [String] {
        switch mode {
        case .text: return ["Pick the language you want on the right. Tenzy works out what yours is.",
                            "Type or paste, then tap Translate.",
                            "Copy it, hear it, or tap Show to hold it up big for someone."]
        case .talk: return ["Left: your language. Right: theirs.",
                            "Tap your button and speak; tap again when you're done. They hear it in their language.",
                            "They tap their button to answer. Face to face splits the screen so you each read your half."]
        case .photo: return ["Left: the language on the sign or menu. Right: yours.",
                             "Take or choose a photo. The translation is put right on it, to save or send."]
        case .travel: return ["Right: the language of the place you're visiting.",
                              "Pick a topic, then tap any phrase. Tenzy says it out loud in that language.",
                              "Tap Show to hold it up big for the person you're talking to. Star the ones you'll need."]
        }
    }

    private var languageBar: some View {
        VStack(spacing: HandySpacing.s8) {
            HStack(spacing: HandySpacing.s8) {
                Button { showPicker = .from } label: { Text(name(fromCode)).frame(maxWidth: .infinity) }.secondaryButton()
                Button { swap() } label: { Image(systemName: "arrow.left.arrow.right").frame(width: 36, height: 36) }.compactButton().accessibilityLabel(L("Swap languages"))
                Button { showPicker = .to } label: { Text(name(toCode)).frame(maxWidth: .infinity) }.secondaryButton()
            }
            if sameLang {
                Text(L("Pick two different languages to translate.")).font(HandyFont.caption).foregroundStyle(HandyColor.accent).frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    // MARK: text

    private var textPanel: some View {
        VStack(spacing: HandySpacing.s8) {
            TextEditor(text: $input).frame(minHeight: 110, maxHeight: 260).padding(HandySpacing.s8).scrollContentBackground(.hidden)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                .overlay(alignment: .topLeading) { if input.isEmpty { Text(L("Type or paste…")).foregroundStyle(HandyColor.textSecondary).padding(HandySpacing.s12).allowsHitTesting(false) } }
            HStack(spacing: HandySpacing.s8) {
                PasteTextButton { input = $0 }
                Button { translate(input, from: fromCode, to: toCode, speak: false) } label: { HStack { if busy { BusySpinner().tint(.white) }; Label(L("Translate"), systemImage: "character.bubble") }.frame(maxWidth: .infinity) }
                    .primaryButton().disabled(input.trimmingCharacters(in: .whitespaces).isEmpty || busy || overQuota || sameLang)
            }
            if !output.isEmpty { resultCard(output) }
            if !kept.items.isEmpty { earlier }
        }
    }

    /// The last three, and the way to all of them.
    private var earlier: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(L("Earlier")).font(HandyFont.bodyStrong)
                Spacer()
                Button(L("See all")) { showKept = true }.textButton().font(HandyFont.caption).accessibilityIdentifier("translate-kept")
            }
            ForEach(kept.items.prefix(3)) { i in
                Button { input = i.text; output = i.result; fromCode = i.from; toCode = i.to; foundLang = nil } label: {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(i.text).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                        Text(i.result).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                    }.frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
                }.buttonStyle(.plain)
            }
        }.cardStyle(padding: HandySpacing.s12)
    }

    private func resultCard(_ s: String) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(s).font(.nunito(size: 20)).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
            // Four even buttons, icon over word: a row of four labelled pills was wider than the phone and pushed the
            // whole page off the left edge (Manan, 23 Nov).
            HStack(spacing: HandySpacing.s8) {
                resultAction("Copy", "doc.on.doc") { Copier.copy(s); ClipStore.add(s); HandyHaptics.success() }
                resultAction("Speak", "speaker.wave.2.fill") { say(s, lang: toCode) }
                resultAction("Show", "arrow.up.left.and.arrow.down.right") { big = BigText(text: s) }
                    .accessibilityHint(L("Shows it big for the other person to read"))
                ShareButton(item: s) { actionLabel("Share", "square.and.arrow.up") }.shareTarget(tinted: false)
            }
        }.cardStyle(padding: HandySpacing.s12)
    }

    private func actionLabel(_ title: String, _ icon: String) -> some View {
        VStack(spacing: 3) {
            Image(systemName: icon).font(.nunito(size: 17, weight: .semibold))
            Text(L(title)).font(.nunito(size: 12, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.7)
        }
        .foregroundStyle(HandyColor.onAccent)
        .frame(maxWidth: .infinity, minHeight: 52)
        .background(HandyColor.accent, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
    private func resultAction(_ title: String, _ icon: String, _ act: @escaping () -> Void) -> some View {
        Button(action: act) { actionLabel(title, icon) }.buttonStyle(.plain)
    }

    // MARK: talk

    private var talkPanel: some View {
        VStack(spacing: HandySpacing.s12) {
            ScrollView {
                VStack(spacing: HandySpacing.s8) {
                    if exchanges.isEmpty { Text(L("Hold the phone between you. Tap the button for whoever is speaking, talk, then let go of the conversation — the other side appears translated and is spoken aloud.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center).padding() }
                    ForEach(Array(exchanges.enumerated()), id: \.offset) { _, e in
                        VStack(alignment: e.side == 0 ? .leading : .trailing, spacing: 2) {
                            Text(e.heard).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                            Text(e.said).font(.nunito(size: 20, weight: .medium))
                            Button { big = BigText(text: e.said) } label: { Label(L("Show"), systemImage: "arrow.up.left.and.arrow.down.right").font(HandyFont.micro) }.buttonStyle(.plain).foregroundStyle(HandyColor.accent)
                        }
                        .padding(HandySpacing.s12).frame(maxWidth: .infinity, alignment: e.side == 0 ? .leading : .trailing)
                        .background(e.side == 0 ? HandyColor.surface : HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    if speech.running, !speech.live.isEmpty { Text(speech.live).font(HandyFont.body).foregroundStyle(HandyColor.accent).frame(maxWidth: .infinity, alignment: talkingSide == 0 ? .leading : .trailing) }
                }
            }.frame(height: 260)
            HStack(spacing: HandySpacing.s8) {
                talkButton(side: 0, label: name(fromCode))
                talkButton(side: 1, label: name(toCode))
            }
            Button { faceToFace = true } label: { Label(L("Face to face"), systemImage: "rectangle.split.1x2") .frame(maxWidth: .infinity) }
                .secondaryButton().disabled(sameLang).accessibilityIdentifier("translate-face")
            Text(L("Lay the phone flat between you: each side reads its own half, in big type, and taps its own mic."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading)
            if !exchanges.isEmpty { HStack { Button(role: .destructive) { exchanges = [] } label: { Label(L("Clear"), systemImage: "trash") }.textButton(); Spacer(); ShareButton(item: exchanges.map { "\($0.heard)\n→ \($0.said)" }.joined(separator: "\n\n")) { Label(L("Share transcript"), systemImage: "square.and.arrow.up") }.textButton() } }
        }
    }

    private func talkButton(side: Int, label: String) -> some View {
        let active = talkingSide == side && speech.running
        return Button { startTalk(side) } label: {
            VStack(spacing: 4) { Image(systemName: active ? "stop.fill" : "mic.fill").font(.nunito(size: 22)); Text(active ? "Tap when done" : "\(label) speaks").font(HandyFont.caption) }
                .frame(maxWidth: .infinity, minHeight: 72)
                .foregroundStyle(active ? .white : HandyColor.textPrimary)
                .background(active ? HandyColor.dangerFill : HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(active ? Color.clear : HandyColor.border, lineWidth: 1))
        }.buttonStyle(.plain).disabled((overQuota || sameLang) && !active)
    }

    /// One side starts (or, if it's already listening, stops) talking. Shared by the Talk buttons and Face to face.
    private func startTalk(_ side: Int) {
        if talkingSide == side && speech.running { speech.stop(); return }
        guard !sameLang, Usage.hasRoom("translate", limit: Limits.freeTranslatePerDay) else { return }
        speaker.stop(); speech.stop(); talkingSide = side
        speech.locale = SpeechStream.bestLocale(forLanguage: side == 0 ? fromCode : toCode); speech.clear(); speech.start()
    }

    private func heard(_ side: Int) {
        let t = speech.transcript.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return }
        translate(t, from: side == 0 ? fromCode : toCode, to: side == 0 ? toCode : fromCode, speak: true)
    }

    // MARK: photo

    private var photoPanel: some View {
        VStack(spacing: HandySpacing.s8) {
            Text(L("A sign, a menu or a page")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading)
            HStack(spacing: HandySpacing.s8) {
                CameraButton(took: { t in if case .photo(let img) = t { let id = beginJob("Reading the photo…"); Task { await readPhoto(img, id) } } }) {
                    Label(L("Take a photo"), systemImage: "camera").frame(maxWidth: .infinity)
                }.primaryButton().disabled(overQuota).accessibilityIdentifier("tool-camera")
                PhotosPicker(selection: $photoItem, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity) }.secondaryButton().disabled(overQuota)
            }
            PictureIn(title: "From Photos", id: "translate", maxCount: 1, pickToo: false, cameraToo: false) { imgs in
                if let img = imgs.first { let id = beginJob("Reading the photo…"); Task { await readPhoto(img, id) } }
            }.disabled(overQuota)
            if !photoText.isEmpty { DisclosureGroup("Original text") { Text(photoText).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).textSelection(.enabled) }.font(HandyFont.caption) }
            if let made = photoMade, let photo {
                VStack(spacing: HandySpacing.s8) {
                    Segments("", selection: $showOriginal) { Text(L("Translated")).tag(false); Text(L("Original")).tag(true) }
                    Image(uiImage: showOriginal ? photo : made).resizable().scaledToFit().frame(maxWidth: .infinity, maxHeight: 460)
                        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                        .accessibilityLabel(L(showOriginal ? "Original" : "Translated")).accessibilityIdentifier("translate-photo")
                    if let jpg = madeFile { KeepShare(jpg, lead: .share, tool: "Translate") }
                }.cardStyle(padding: HandySpacing.s12)
            }
            if !output.isEmpty && mode == .photo { resultCard(output) }
            Text(L("For live camera translation, use Capture — tap a line there and choose Translate.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }
    }

    @State private var madeFile: URL?

    /// A photo of a sign, menu or page, taken or picked: read its words, then translate them. Reading is limited to
    /// 40 seconds; if the careful read runs long, a quick read is tried before giving up — never an endless wait.
    private func readPhoto(_ img: UIImage, _ id: Int) async {
        await MainActor.run { if id == jobID { stage = "Reading the photo…" } }
        nonisolated(unsafe) let small = img.resized(maxDimension: 3000)
        await MainActor.run { if id == jobID { photo = small; photoPieces = []; photoMade = nil; madeFile = nil; output = ""; photoText = ""; foundLang = nil } }
        var timedOut = false
        var t = ""
        var parts: [PhotoTranslate.Piece] = []
        // With places first, so the translation can go where the words stand; the quick reading without them if that takes too long.
        if let first = await Deadline.run(40, { await OffPool.run { PhotoTranslate.pieces(DocEngine.recognize(small)) } }) { parts = first; t = first.map(\.text).joined(separator: "\n") }
        else {
            timedOut = true
            if let quick = await Deadline.run(20, { await AIEngine.recognizeText(small, fast: true) }) { t = quick; timedOut = quick.isEmpty }
        }
        await MainActor.run {
            guard id == jobID else { return }
            photoText = t; busy = false; photoPieces = parts
            if t.isEmpty { errorText = timedOut ? L("Couldn't read that photo in time. Try a closer, brighter photo.") : L("No text found in that photo.") }
            else { translate(t, from: fromCode, to: toCode, speak: false) }
        }
    }

    // MARK: plumbing

    private func translate(_ text: String, from: String, to: String, speak: Bool) {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines); guard !t.isEmpty else { return }
        // Typed, pasted and photographed words say themselves what language they're in; a phrase or a turn in a talk is known already.
        var (from, to) = (from, to)
        if mode == .text || mode == .photo {
            let way = TranslateWay.pick(t, from: from, to: to, offered: offered)
            (from, to, foundLang) = (way.from, way.to, way.found)
        }
        guard TranslateWay.code(from) != TranslateWay.code(to) || from != to else { errorText = "Pick two different languages — the From and To are the same."; return }
        if mode != .talk { guard Usage.hasRoom("translate", limit: Limits.freeTranslatePerDay) else { return } }
        let id = beginJob("Translating…")
        jobTotal = t.components(separatedBy: "\n").filter { TranslateLines.worthTranslating($0) }.count
        pending = (t, from, to, speak)
        watch(id)
        let newConfig = TranslationSession.Configuration(source: Locale.Language(identifier: from), target: Locale.Language(identifier: to))
        if config?.source == newConfig.source, config?.target == newConfig.target { config?.invalidate() } else { config = newConfig }
    }

    private func deliver(_ result: String, for p: (text: String, from: String, to: String, speak: Bool), charge: Bool = true) {
        busy = false; pending = nil
        if mode == .talk, let side = talkingSide { exchanges.append((side, p.text, result)); talkingSide = nil; if charge { _ = Usage.use("translate", limit: Limits.freeTranslatePerDay) } } else { output = result; if charge { _ = Usage.use("translate", limit: Limits.freeTranslatePerDay) } }
        if p.speak { say(result, lang: p.to) }
        HandyHaptics.success()
        if charge, mode == .text || mode == .photo { kept.add(.init(from: p.from, to: p.to, text: p.text, result: result)) }
        if mode == .photo, let photo, !photoPieces.isEmpty, p.text == photoPieces.map(\.text).joined(separator: "\n") {
            let words = result.components(separatedBy: "\n"), pieces = photoPieces, id = jobID
            guard words.count == pieces.count else { return }
            Task { @MainActor in
                nonisolated(unsafe) let pic = photo
                let made = await Task.detached(priority: .userInitiated) { () -> (UIImage, URL?) in
                    let m = PhotoTranslate.draw(pic, pieces, words), u = ResultFile.spot("Translated photo.jpg")
                    return (m, (try? m.jpegData(compressionQuality: 0.92)?.write(to: u)) != nil ? u : nil)
                }.value
                if id == jobID { photoMade = made.0; madeFile = made.1; showOriginal = false }
            }
        }
    }

    /// Lines made only of numbers and marks (a price column, a page number) are carried over as they are.

    private func beginJob(_ stage: String) -> Int {
        jobID += 1; busy = true; errorText = nil; canRetry = false; jobDone = 0; jobTotal = 0; partial = [:]; self.stage = stage
        return jobID
    }

    /// Put the translated lines back in their original order; a line that didn't make it stays as written.
    private func finish(_ ls: [String], _ got: [Int: String], _ p: (text: String, from: String, to: String, speak: Bool), complete: Bool) {
        let out = TranslateLines.assemble(ls, got)
        deliver(out, for: p, charge: complete)
        if !complete { errorText = L("Showing what was translated so far — the rest is left as written."); canRetry = true }
    }

    /// Stops a job that has gone quiet — 75 seconds with nothing back, or 30 seconds since the last line. What is
    /// done is shown; if nothing is, the person gets a clear message and a Try again button, with their text kept.
    private func stalled(_ id: Int) {
        guard id == jobID else { return }
        let p = pending, got = partial
        jobID += 1; config = nil; busy = false
        if let p, !got.isEmpty { finish(p.text.components(separatedBy: "\n"), got, p, complete: false) }
        else { pending = nil; canRetry = true; errorText = L("Translating is taking too long. Your text is kept — tap Try again.") }
    }

    private func watch(_ id: Int) {
        Task { @MainActor in
            var last = -1; var changed = Date()
            while id == jobID, busy {
                try? await Task.sleep(nanoseconds: 2_000_000_000)
                guard id == jobID, busy else { return }
                if jobDone != last { last = jobDone; changed = Date() }
                if Date().timeIntervalSince(changed) > (jobDone == 0 ? TranslateLines.firstWait : TranslateLines.nextWait) { stalled(id); return }
            }
        }
    }

    private func cancelJob() { jobID += 1; busy = false; pending = nil; config = nil; stage = ""; errorText = nil; if talkingSide != nil { talkingSide = nil } }

    private func retry() {
        let t = mode == .photo && !photoText.isEmpty ? photoText : input
        translate(t, from: fromCode, to: toCode, speak: false)
    }

    private var workStatus: some View {
        VStack(spacing: HandySpacing.s8) {
            ToolProgressBar(value: jobTotal > 1 && stage == "Translating…" ? Double(jobDone) / Double(jobTotal) : nil,
                            label: jobTotal > 1 && stage == "Translating…" ? "\(L("Translating")) \(jobDone) \(L("of")) \(jobTotal) \(L("lines"))…" : stage)
            Button { cancelJob() } label: { Label(L("Cancel"), systemImage: "xmark").frame(maxWidth: .infinity) }.secondaryButton()
                .accessibilityIdentifier("translate-cancel")
        }
    }

    private func say(_ s: String, lang: String) {
        try? AVAudioSession.sharedInstance().setCategory(.playback, options: [.duckOthers]); try? AVAudioSession.sharedInstance().setActive(true)
        let u = AVSpeechUtterance(string: s); u.voice = Reader.quickVoice(forLanguage: lang); u.rate = speaker.rate
        speaker.speak(u)
    }
    private func swap() { let f = fromCode; fromCode = toCode; toCode = f; if !output.isEmpty { input = output; output = "" } }
    private func name(_ code: String) -> String { TranslateView.named(code) }
    static func named(_ code: String) -> String { (code.contains("-") ? Locale.current.localizedString(forIdentifier: code) : nil) ?? Locale.current.localizedString(forLanguageCode: code) ?? code }

    // MARK: travel phrasebook

    private var currentPhrases: [String] {
        travelCat == -1 ? Phrasebook.categories.flatMap(\.phrases).filter { favs.contains($0) } : Phrasebook.categories[travelCat].phrases
    }
    private func toggleFav(_ p: String) {
        var s = favs; if s.contains(p) { s.remove(p) } else { s.insert(p) }
        favsRaw = s.sorted().joined(separator: "\n"); HandyHaptics.light()
    }

    private var travelPanel: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(toCode == fromCode ? L("Pick the language of the place you're visiting on the right.")
                                    : "\(L("Tap a phrase — Tenzy says it out loud in")) \(name(toCode)).")
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HandyFlow(spacing: HandySpacing.s8) {
                HChip(text: "★ " + L("Saved"), selected: travelCat == -1) { travelCat = -1; shownPhrase = nil }
                ForEach(Array(Phrasebook.categories.enumerated()), id: \.offset) { i, c in
                    HChip(text: L(c.name), selected: travelCat == i) { travelCat = i; shownPhrase = nil; output = "" }
                }
            }
            if shownPhrase != nil, !output.isEmpty { resultCard(output) }
            if currentPhrases.isEmpty {
                Text(travelCat == -1 ? L("No saved phrases yet — tap the star on the ones you want to keep handy.") : "")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            VStack(spacing: 0) {
                ForEach(currentPhrases, id: \.self) { phrase in
                    let on = shownPhrase == phrase
                    HStack(spacing: HandySpacing.s8) {
                        // The whole row is the button: tap the phrase, hear it in their language (it used to be only the
                        // small icon, so tapping a phrase did nothing and the last translation stayed up).
                        Button { sayPhrase(phrase) } label: {
                            HStack(spacing: HandySpacing.s8) {
                                Image(systemName: on && busy ? "ellipsis" : "speaker.wave.2.fill")
                                    .font(.nunito(size: 14, weight: .semibold)).foregroundStyle(HandyColor.accent).frame(width: 22)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(yours[phrase] ?? phrase).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary)
                                        .fixedSize(horizontal: false, vertical: true)
                                    if fromCode != "en", yours[phrase] == nil, listBusy {
                                        Text(L("Putting it in your language…")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                                    }
                                }
                                Spacer(minLength: 0)
                            }.contentShape(Rectangle())
                        }
                        .buttonStyle(.plain).disabled(toCode == fromCode || overQuota)
                        .accessibilityIdentifier("phrase-\(phrase)")
                        Button { toggleFav(phrase) } label: { Image(systemName: favs.contains(phrase) ? "star.fill" : "star").frame(width: 36, height: 36) }
                            .buttonStyle(.plain).foregroundStyle(HandyColor.accent).accessibilityLabel(favs.contains(phrase) ? L("Unstar") : L("Star"))
                    }
                    .padding(.vertical, 6).padding(.horizontal, 6)
                    .background(on ? HandyColor.accentSoft : Color.clear, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    if phrase != currentPhrases.last { Divider() }
                }
            }
        }
        .onAppear { localisePhrases() }
        .onChange(of: fromCode) { _, _ in yours = [:]; localisePhrases() }
        .onChange(of: toCode) { _, _ in shownPhrase = nil; output = "" }
        .translationTask(listConfig) { session in
            let all = Phrasebook.categories.flatMap(\.phrases)
            let requests = all.map { TranslationSession.Request(sourceText: $0, clientIdentifier: $0) }
            do {
                let done = try await session.translations(from: requests)
                var map: [String: String] = [:]
                for r in done { if let k = r.clientIdentifier { map[k] = r.targetText } }
                await MainActor.run { yours = map; listBusy = false }
            } catch {
                await MainActor.run { listBusy = false }
            }
        }
    }

    /// The phrasebook is written in English; it's shown in the language on the left so the person reads their own words.
    private func localisePhrases() {
        guard fromCode != "en" else { yours = [:]; return }
        listBusy = true
        Task { @MainActor in try? await Task.sleep(nanoseconds: 60_000_000_000); listBusy = false }
        let c = TranslationSession.Configuration(source: Locale.Language(identifier: "en"), target: Locale.Language(identifier: fromCode))
        if listConfig?.target == c.target { listConfig?.invalidate() } else { listConfig = c }
    }

    /// Say one phrase in the other person's language (from the English original, which translates most reliably).
    private func sayPhrase(_ phrase: String) {
        shownPhrase = phrase
        if toCode == "en" { output = phrase; say(phrase, lang: "en"); return }
        translate(phrase, from: "en", to: toCode, speak: true)
    }
}

/// A compact, travel-tested phrasebook (source phrases in English; translated on tap into the chosen
/// language). The point of a travel translator over a generic one: the thing you need is already here.
private struct Phrasebook {
    static let categories: [(name: String, icon: String, phrases: [String])] = [
        ("Essentials", "hand.wave", ["Hello", "Thank you", "Yes", "No", "Please", "Excuse me", "Do you speak English?", "I don't understand", "Can you help me?"]),
        ("Directions", "map", ["Where is the bathroom?", "How do I get to the train station?", "Is it far?", "Can you show me on the map?", "Go left", "Go right", "Straight ahead"]),
        ("Dining", "fork.knife", ["A table for two, please", "The menu, please", "I'm allergic to nuts", "Water, please", "The check, please", "Is this vegetarian?", "It was delicious"]),
        ("Shopping", "bag", ["How much is this?", "That's too expensive", "Do you take cards?", "I'm just looking", "Can I have a receipt?", "Do you have a smaller size?"]),
        ("Emergency", "cross.case", ["Help!", "Call the police", "I need a doctor", "Where is the hospital?", "I lost my passport", "It's an emergency", "I don't feel well"]),
        ("Getting around", "tram", ["One ticket, please", "What time does it leave?", "Does this go to the airport?", "Please take me to this address", "Stop here, please", "How much is the fare?"]),
    ]
}

private struct LangList: View {
    let codes: [String]
    let other: String
    @Binding var selected: String
    @State private var onPhone: Set<String> = []
    @State private var look = ""
    @Environment(\.dismiss) private var dismiss
    private var rows: [(id: String, name: String)] {
        let mine = Locale.preferredLanguages.map(TranslateWay.code)
        func rank(_ c: String) -> Int { mine.firstIndex(of: TranslateWay.code(c)) ?? Int.max }
        return codes.map { (id: $0, name: TranslateView.named($0)) }
            .filter { look.isEmpty || $0.name.localizedStandardContains(look) }
            .sorted { rank($0.id) != rank($1.id) ? rank($0.id) < rank($1.id) : $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
    }
    var body: some View {
        NavigationStack {
            List(rows, id: \.id) { l in
                Button { selected = l.id; dismiss() } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 1) {
                            Text(l.name)
                            if onPhone.contains(l.id) { Text(L("On this phone, works offline")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
                        }
                        Spacer(); if l.id == selected { Image(systemName: "checkmark").foregroundStyle(HandyColor.accent) }
                    }
                }.foregroundStyle(HandyColor.textPrimary)
            }
            .searchable(text: $look, prompt: Text(L("Language")))
            .navigationTitle(L("Language")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
            .task {
                let a = LanguageAvailability()
                for c in codes where c != other {
                    if await a.status(from: Locale.Language(identifier: c), to: Locale.Language(identifier: other)) == .installed { onPhone.insert(c) }
                }
            }
        }
    }
}

/// Earlier translations: look one up, star it, use it again, copy it. Kept on this phone.
private struct TranslateKept: View {
    let name: (String) -> String
    let use: (TranslateHistory.Item) -> Void
    @ObservedObject private var kept = TranslateHistory.shared
    @State private var look = ""
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            List {
                ForEach(kept.found(look)) { i in
                    HStack(alignment: .top, spacing: 8) {
                        Button { use(i) } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("\(name(i.from)) → \(name(i.to))").font(HandyFont.micro).foregroundStyle(HandyColor.accent)
                                Text(i.text).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
                                Text(i.result).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).lineLimit(3)
                            }.frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
                        }.buttonStyle(.plain)
                        VStack(spacing: 2) {
                            icon(i.star ? "star.fill" : "star", i.star ? "Unstar" : "Star") { kept.toggle(i) }
                            icon("doc.on.doc", "Copy") { Copier.copy(i.result) }
                            icon("trash", "Delete") { kept.delete(i) }
                        }
                    }
                }
            }
            .overlay { if kept.found(look).isEmpty { Text(L("Nothing found.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary) } }
            .searchable(text: $look, prompt: Text(L("Look up a translation")))
            .navigationTitle(L("Earlier translations")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        }
    }
    private func icon(_ n: String, _ label: String, _ go: @escaping () -> Void) -> some View {
        Button(action: go) { Image(systemName: n).frame(width: 40, height: 36) }.buttonStyle(.plain).foregroundStyle(HandyColor.accent).accessibilityLabel(L(label))
    }
}


/// A translation shown full screen in big type, for the person across the table; one tap turns it upside down so it
/// faces them without passing the phone over.
struct BigTextView: View {
    let text: String
    @State private var flipped = true
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        ZStack {
            Color.white.ignoresSafeArea()
            Text(text)
                .font(.nunito(size: 64, weight: .bold)).minimumScaleFactor(0.2).foregroundStyle(.black)
                .multilineTextAlignment(.center).padding(24)
                .rotationEffect(.degrees(flipped ? 180 : 0))
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .accessibilityIdentifier("translate-big")
            VStack {
                Spacer()
                HStack(spacing: 12) {
                    Button { withAnimation { flipped.toggle() } } label: { Label(L(flipped ? "Face me" : "Face them"), systemImage: "arrow.triangle.2.circlepath") }
                        .buttonStyle(.borderedProminent).tint(.black)
                    Button(L("Done")) { dismiss() }.buttonStyle(.bordered).tint(.black)
                }.padding(.bottom, 24)
            }
        }
        .onAppear { UIApplication.shared.isIdleTimerDisabled = true }
        .onDisappear { UIApplication.shared.isIdleTimerDisabled = false }
    }
}


/// Face to face: the phone lies flat between two people. The top half is turned to face the other person and shows
/// what you said, in their language, in big type; the bottom half shows their reply in yours. Each half has its own
/// mic, labelled in its own language, so neither of you has to read upside down or pass the phone across.
struct FaceToFaceView: View {
    let meCode: String
    let themCode: String
    let forMe: String?
    let forThem: String?
    let live: String
    let activeSide: Int?          // 0 = me speaking, 1 = them
    let busy: Bool
    let talk: (Int) -> Void
    let close: () -> Void

    private func native(_ code: String) -> String {
        Locale(identifier: code).localizedString(forLanguageCode: code)?.capitalized(with: Locale(identifier: code)) ?? code
    }

    var body: some View {
        VStack(spacing: 0) {
            half(side: 1, text: forThem, lang: themCode)
                .rotationEffect(.degrees(180))
                .background(HandyColor.accentSoft)
            Rectangle().fill(HandyColor.border).frame(height: 1)
            half(side: 0, text: forMe, lang: meCode)
                .background(HandyColor.bg)
        }
        .ignoresSafeArea(edges: .bottom)
        .overlay(alignment: .topLeading) {
            Button(L("Done")) { close() }.buttonStyle(.bordered).padding(.leading, 16).padding(.top, 4)
                .accessibilityIdentifier("face-done")
        }
        .onAppear { UIApplication.shared.isIdleTimerDisabled = true }
        .onDisappear { UIApplication.shared.isIdleTimerDisabled = false }
    }

    /// One person's half: the latest line for them (or what they're saying right now), and their mic.
    private func half(side: Int, text: String?, lang: String) -> some View {
        let speaking = activeSide == side
        let shown = speaking && !live.isEmpty ? live : (text ?? "")
        return VStack(spacing: 14) {
            Spacer(minLength: 8)
            Text(shown.isEmpty ? "…" : shown)
                .font(.nunito(size: 34, weight: .bold)).minimumScaleFactor(0.3)
                .foregroundStyle(speaking ? HandyColor.accent : HandyColor.textPrimary)
                .multilineTextAlignment(.center).frame(maxWidth: .infinity, maxHeight: .infinity).padding(.horizontal, 20)
            Button { talk(side) } label: {
                Label(speaking ? "■" : native(lang), systemImage: speaking ? "stop.fill" : "mic.fill")
                    .font(.nunito(size: 20, weight: .semibold)).frame(maxWidth: .infinity, minHeight: 56)
                    .foregroundStyle(speaking ? .white : HandyColor.onAccent)
                    .background(speaking ? HandyColor.dangerFill : HandyColor.accent, in: Capsule())
            }
            .buttonStyle(.plain).padding(.horizontal, 24).padding(.bottom, 18)
            .disabled(busy && !speaking)
            .accessibilityLabel(speaking ? L("Stop") : "\(L("Speak")) \(native(lang))")
            .accessibilityIdentifier("face-mic-\(side)")
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

/// The pure parts of translating a long text line by line — so they can be tested without Apple's translator.
enum TranslateLines {
    /// Lines made only of numbers and marks (a price column, a page number) are carried over as they are.
    static func worthTranslating(_ line: String) -> Bool { line.contains { $0.isLetter } }
    /// Put the translated lines back in their original order; a line that didn't make it stays as written.
    static func assemble(_ ls: [String], _ got: [Int: String]) -> String {
        ls.enumerated().map { got[$0.offset] ?? $0.element }.joined(separator: "\n")
    }
    /// How long a job may sit silent before it is stopped: 75 s with nothing back, 30 s since the last line.
    static var firstWait: Double { Launch.stallTranslate ? 6 : 75 }
    static var nextWait: Double { Launch.stallTranslate ? 6 : 30 }
}

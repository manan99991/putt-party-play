import SwiftUI
import PhotosUI
@preconcurrency import Translation

/// Menu Assistant — photograph a menu abroad and get it back as a clean list: each dish with its price
/// (converted to your money at a rate you set once), what's in it (meat, pork, fish, shellfish, dairy,
/// egg, nuts, gluten, spicy — read from the menu's own words in six languages), whether it fits your
/// diet, the dish names translated offline, and a few picks. On device; it can only know what the menu says.
struct MenuView: View {
    @State private var pick: PhotosPickerItem?
    @State private var items: [MenuReader.Item] = []
    @State private var menuCurrency: String?
    @State private var reading = false
    @State private var errorText: String?
    @AppStorage("menu.diets") private var dietsRaw = ""
    @State private var onlyFits = false
    @State private var rateText = ""
    @State private var translated: [UUID: String] = [:]
    @State private var translateConfig: TranslationSession.Configuration?
    @State private var translating = false
    @State private var translateRun = 0
    @State private var picks: [String] = []
    @State private var picking = false
    @State private var sectionNames: [String: String] = [:]
    /// How many of each dish.
    @State private var order: [UUID: Int] = [:]
    @State private var showCard = false

    private var diets: Set<MenuReader.Diet> { Set(dietsRaw.split(separator: ",").compactMap { MenuReader.Diet(rawValue: String($0)) }) }
    private var homeCurrency: String { Locale.current.currency?.identifier ?? "USD" }
    private var rate: Double? { Amount.parse(rateText).flatMap { $0 > 0 ? $0 : nil } }

    var body: some View {
        ToolPage(title: "Menu Assistant", subtitle: "Snap a menu — dishes, prices in your money, what's in each, what fits your diet.",
                 working: reading || translating || picking) {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                dietChips
                if items.isEmpty { pickCard } else { results }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .asksBeforeLeaving(!items.isEmpty, change: picks)
        .onChange(of: pick) { _, item in load(item) }
        .handoffPhotos("menu") { imgs in if !imgs.isEmpty { read(pages: imgs) } }   // several pages of one menu are read as one
        .translationTask(translateConfig) { session in
            let secs = items.map(\.section).reduce(into: [String]()) { if !$1.isEmpty, !$0.contains($1) { $0.append($1) } }
            let reqs = items.map { TranslationSession.Request(sourceText: $0.detail.isEmpty ? $0.name : "\($0.name) — \($0.detail)",
                                                               clientIdentifier: $0.id.uuidString) }
                + secs.enumerated().map { TranslationSession.Request(sourceText: $1, clientIdentifier: "sec-\($0)") }
            do {
                let res = try await session.translations(from: reqs)
                var map: [UUID: String] = [:]
                var names: [String: String] = [:]
                for r in res {
                    if let id = r.clientIdentifier.flatMap(UUID.init(uuidString:)) { map[id] = r.targetText }
                    else if let c = r.clientIdentifier, c.hasPrefix("sec-"), let i = Int(c.dropFirst(4)), i < secs.count { names[secs[i]] = r.targetText }
                }
                await MainActor.run {
                    translated = map; sectionNames = names
                    // The translation names what's in a dish too ("…with shredded pork") — add what it says.
                    for i in items.indices where !items[i].note { if let t = map[items[i].id] { items[i].flags.formUnion(MenuReader.flags(t)) } }
                }
                await finishWithModel()
            } catch {
                // Apple's translation isn't ready (the language isn't downloaded, or the download was turned down):
                // the phone's own model translates instead, so no dish is left in a script the person can't read.
                await finishWithModel()
                await MainActor.run {
                    if translated.isEmpty { errorText = "Showing quick English names. For full translations, iOS downloads the language the first time — tap Translate dishes again." }
                }
            }
        }
    }

    private var dietChips: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s4) {
            Text(L("Your diet")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(MenuReader.Diet.allCases) { d in
                    HChip(text: d.title, selected: diets.contains(d)) {
                        var set = diets
                        if set.contains(d) { set.remove(d) } else { set.insert(d) }
                        dietsRaw = set.map(\.rawValue).sorted().joined(separator: ",")
                        picks = []
                    }
                }
            }
        }
    }

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Image(systemName: "menucard").font(.nunito(size: 44)).foregroundStyle(HandyColor.accent)
            Text(L("Take or choose a photo of the menu. Hold it flat and fill the frame."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            // "Take or choose": both, right here (10 Dec — only Choose was offered).
            CameraButton(took: { if case .photo(let img) = $0 { read(img) } }) {
                Label(L("Take a photo"), systemImage: "camera").frame(maxWidth: .infinity)
            }.primaryButton().accessibilityIdentifier("tool-camera")
            SmartPhotoButton(kind: .menu, max: 6, picked: { if !$0.isEmpty { read(pages: $0) } }) {   // every page of a long menu at once
                Label(L("Choose menu photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
            }.secondaryButton()
            // A restaurant's PDF menu from its website (13 Dec).
            PictureIn(title: "Choose menu photos", id: "menu", maxCount: 6, pickToo: false, cameraToo: false) { if !$0.isEmpty { read(pages: $0) } }
            if reading { ToolProgressBar(label: "Reading every line of the menu — small print takes a few seconds…", showsTime: false) }
            if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
        }
        .cardStyle(padding: HandySpacing.s16)
        .frame(maxWidth: .infinity)
    }

    private var shown: [MenuReader.Item] {
        onlyFits && !diets.isEmpty ? items.filter { $0.note || MenuReader.verdict($0, diets: diets) == .fits } : items
    }
    private var dishCount: Int { items.filter { !$0.note }.count }

    private var results: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            if let cur = menuCurrency, cur != homeCurrency {
                HStack(spacing: HandySpacing.s8) {
                    Text("1 \(cur) =").font(HandyFont.caption)
                    TextField("0.00", text: $rateText).keyboardType(.decimalPad).textFieldStyle(.handy).frame(width: 90)
                    Text(homeCurrency).font(HandyFont.caption)
                    Spacer()
                }
                Text(L("Type today's rate once (from your bank or a search) — prices then show in your money too."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
            HStack(spacing: HandySpacing.s8) {
                Button { startTranslation() } label: { Label(translated.isEmpty ? L("Translate dishes") : L("Translate again"), systemImage: "character.bubble") }
                    .compactButton().disabled(translating)
                Button { suggest() } label: { Label(L("What should I order?"), systemImage: "sparkles") }
                    .compactButton().disabled(picking)
                Spacer()
            }
            if !picks.isEmpty {
                VStack(alignment: .leading, spacing: 4) {
                    Label(L("Picks for you"), systemImage: "star.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
                    ForEach(picks, id: \.self) { Text("• \($0)").font(HandyFont.body) }
                }.cardStyle(padding: HandySpacing.s12)
            }
            orderCard
            if !diets.isEmpty { Toggle(L("Only show what fits my diet"), isOn: $onlyFits).font(HandyFont.caption).tint(HandyColor.accent) }
            if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }

            Text("\(dishCount) \(L(dishCount == 1 ? "dish" : "dishes"))\(menuCurrency.map { " · \(L("prices in")) \($0)" } ?? "")")
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            let sections = shown.reduce(into: [String]()) { if !$0.contains($1.section) { $0.append($1.section) } }
            ForEach(sections, id: \.self) { sec in
                if !sec.isEmpty {
                    VStack(alignment: .leading, spacing: 0) {
                        Text(sectionTitle(sec)).font(HandyFont.bodyStrong)
                        if sectionTitle(sec) != sec { Text(sec).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                    }.padding(.top, 4)
                }
                ForEach(shown.filter { $0.section == sec && $0.note }) { n in
                    Label(translated[n.id] ?? MenuReader.gloss(n.name.replacingOccurrences(of: "、", with: " ")).map { "\($0) — \(n.name)" } ?? n.name, systemImage: "info.circle").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
                ForEach(shown.filter { $0.section == sec && !$0.note }) { item in row(item) }
            }
            Text(L("Read from the menu's own words — dishes can hide ingredients. With an allergy, always ask the staff."))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            SmartPhotoButton(kind: .menu, picked: { if let i = $0.first { read(i) } }) { Label(L("Another menu"), systemImage: "photo") }
                .textButton().font(HandyFont.caption).frame(maxWidth: .infinity)
        }
        .onChange(of: rateText) { _, v in
            if let c = menuCurrency { UserDefaults.standard.set(v, forKey: "menu.rate.\(c).\(homeCurrency)") }
        }
    }

    /// What you picked, what it comes to, and the card for the waiter.
    private var orderCard: some View {
        let mine = items.filter { (order[$0.id] ?? 0) > 0 }, sum = mine.reduce(0.0) { $0 + ($1.price ?? 0) * Double(order[$1.id] ?? 0) }
        return VStack(alignment: .leading, spacing: 6) {
            if !mine.isEmpty {
                Text(L("Your order")).font(HandyFont.bodyStrong)
                ForEach(mine) { i in
                    HStack { Text("\(order[i.id] ?? 0) × " + ((translated[i.id].map { $0.components(separatedBy: " — ").first ?? $0 }) ?? i.name)).font(HandyFont.body); Spacer(); if let p = i.price { Text((p * Double(order[i.id] ?? 0)).formatted(.number.precision(.fractionLength(0...2)))).font(HandyFont.body).monospacedDigit() } }
                }
                HStack { Text(L("Total")).font(HandyFont.bodyStrong); Spacer(); Text(menuCurrency.map { sum.formatted(.currency(code: $0)) } ?? sum.formatted(.number.precision(.fractionLength(0...2)))).font(HandyFont.bodyStrong).monospacedDigit() }
                if let r = rate, menuCurrency != homeCurrency { Text((sum * r).formatted(.currency(code: homeCurrency))).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .trailing) }
                if mine.contains(where: { $0.price == nil }) { Text(L("Without the dishes that show no price.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
            }
            if mine.isEmpty, diets.isEmpty { Text(L("Tap + on a dish to put it on a card for the waiter, in their language.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } else {
                Button { showCard = true } label: { Label(L("Card for the waiter"), systemImage: "person.wave.2").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("menu-waiter")
            }
        }.cardStyle(padding: HandySpacing.s12)
        .sheet(isPresented: $showCard) { WaiterCardPage(order: mine.map { ($0.name, order[$0.id] ?? 1) }, diets: diets, names: items.map(\.name)) }
    }

    /// A section heading in the reader's language when the menu's was translated.
    private func sectionTitle(_ sec: String) -> String {
        sectionNames[sec] ?? (MenuReader.needsTranslation([sec]) ? sec.components(separatedBy: " · ").map { MenuReader.gloss($0) ?? $0 }.joined(separator: " · ") : sec)
    }

    private func row(_ item: MenuReader.Item) -> some View {
        let clash = MenuReader.conflicts(item, diets: diets)
        let verdict = MenuReader.verdict(item, diets: diets)
        // Apple's translation when it's done; until then (or offline, or with the language not downloaded) a plain
        // English name built from the menu words, so the person always knows what they're looking at.
        let english = translated[item.id] ?? (MenuReader.needsTranslation([item.name]) ? MenuReader.gloss(item.name) : nil)
        // 5 Dec (Manan): dishes still in Chinese while the rest were English. A dish in a script the person can't
        // read never leads with that script: "Translating…" while it's being done, then how it's said (pinyin).
        let foreign = MenuReader.needsTranslation([item.name])
        // 11 Dec, Manan's iPhone: one dish said "Translating…" long after the rest were in English (Apple skipped it while
        // the AI was still adding ingredients). Once the translations are in, a missing one shows how it's said instead.
        let title = english ?? (translating && translated.isEmpty ? L("Translating…") : (item.name.applyingTransform(.toLatin, reverse: false) ?? item.name))
        return VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 2) {
                    // A menu in a script the person can't read leads with the translation; the original stays below to point at.
                    Text(foreign ? title : item.name).font(HandyFont.bodyStrong).foregroundStyle(foreign && english == nil && translating ? HandyColor.textSecondary : HandyColor.textPrimary)
                    if foreign { Text(item.name).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 0) {
                    if !item.priceText.isEmpty { Text(L(item.priceText)).font(HandyFont.body).monospacedDigit() }
                    if let p = item.price, let r = rate {
                        Text((p * r).formatted(.currency(code: homeCurrency))).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                }
            }
            if !foreign, let t = translated[item.id] { Text(t).font(HandyFont.caption).foregroundStyle(HandyColor.accent) }
            if !item.detail.isEmpty { Text(item.detail).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            HStack(spacing: 6) {
                if !diets.isEmpty {
                    switch verdict {
                    case .fits:
                        Label(L("Fits you"), systemImage: "checkmark.circle.fill").font(HandyFont.micro).foregroundStyle(HandyColor.success)
                    case .clash(let c):
                        Label("\(L("Has")) \(c.map { L($0.title).lowercased() }.joined(separator: ", "))", systemImage: "xmark.circle.fill")
                            .font(HandyFont.micro).foregroundStyle(HandyColor.danger)
                    case .ask:
                        Label(L("Ask first"), systemImage: "questionmark.circle.fill").font(HandyFont.micro).foregroundStyle(HandyColor.amber)
                    }
                }
                ForEach(item.tags, id: \.self) { t in
                    Text(L(t)).font(HandyFont.micro).foregroundStyle(HandyColor.success)
                        .padding(.horizontal, 6).padding(.vertical, 2)
                        .background(HandyColor.success.opacity(0.12), in: Capsule())
                }
                ForEach(MenuReader.Flag.allCases.filter { item.flags.contains($0) && !clash.contains($0) }, id: \.self) { f in
                    Text(L(f.title)).font(HandyFont.micro)
                        .padding(.horizontal, 6).padding(.vertical, 2)
                        .background(HandyColor.surface, in: Capsule())
                }
            }
            if !diets.isEmpty, case .ask(let why) = verdict {
                Text(L(why)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            } else if let why = item.caution {
                Text(L(why)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
        }
        .cardStyle(padding: HandySpacing.s12)
        .overlay(alignment: .bottomTrailing) {
            HStack(spacing: 2) {
                if let n = order[item.id], n > 0 {
                    Button { order[item.id] = n == 1 ? nil : n - 1 } label: { Image(systemName: "minus.circle.fill").frame(width: 40, height: 40).contentShape(Rectangle()) }.accessibilityLabel(L("One less"))
                    Text("\(n)").font(HandyFont.bodyStrong).monospacedDigit()
                }
                Button { order[item.id, default: 0] += 1; HandyHaptics.light() } label: { Image(systemName: "plus.circle.fill").frame(width: 40, height: 40).contentShape(Rectangle()) }.accessibilityLabel(L("Add to my order")).accessibilityIdentifier("menu-add")
            }.buttonStyle(.plain).foregroundStyle(HandyColor.accent).font(.system(size: 22)).padding(4)
        }
    }

    private func load(_ item: PhotosPickerItem?) {
        guard let item else { return }
        reading = true; errorText = nil; items = []; translated = [:]; picks = []
        Task {
            // 26 Dec: decoding a big photo took the screen for seconds (log: 6 s freezes in Menu Assistant) — off the main thread.
            guard let d = await item.loadData(), let img = await OffPool.run({ BigPhoto.open(d) }) else {
                await MainActor.run { reading = false; errorText = "Couldn't open that photo." }; return
            }
            await MainActor.run { read(img) }
        }
    }

    /// Read a menu photo (shared by picking here and a hand-off).
    private func read(_ img: UIImage) { read(pages: [img]) }

    /// Every page in order, read as one menu (11 Dec: three photos of one menu only read the first).
    private func read(pages: [UIImage]) {
        reading = true; errorText = nil; items = []; translated = [:]; sectionNames = [:]; picks = []; order = [:]
        Task {
            // A big menu gets a minute a page to read; after that the person is told, never left waiting.
            nonisolated(unsafe) let photos = Array(pages)
            let read: [String]? = await Deadline.run(60 * Double(max(1, photos.count))) { photos.flatMap { MenuReader.lines(from: MenuReader.read($0)) } }
            guard let lines = read else {
                await MainActor.run { reading = false; errorText = L("Reading this menu is taking too long. Try one page or column at a time, in good light.") }
                return
            }
            let parsed = await OffPool.run { MenuReader.parse(lines) }
            await MainActor.run {
                reading = false
                // A dish has a price, a description, or a real name — never a stray scrap of OCR.
                let kept = parsed.filter { $0.note || $0.price != nil || !$0.detail.isEmpty || $0.name.filter(\.isLetter).count > 3 }
                // A read with almost no priced dishes is a bad read, not a menu: say so plainly instead of showing junk.
                guard kept.filter({ !$0.note && $0.price != nil }).count >= 2 else {
                    errorText = "Tenzy couldn't read this menu clearly. Take the photo straight on, close enough to fill the screen, in good light — one page or column at a time works best."
                    return
                }
                items = kept
                menuCurrency = MenuReader.currency(in: lines)
                if let c = menuCurrency { rateText = UserDefaults.standard.string(forKey: "menu.rate.\(c).\(homeCurrency)") ?? "" }
                // A menu in a script the person can't read is translated straight away.
                if MenuReader.needsTranslation(lines) { startTranslation() }
                // What each dish is usually made with (on-device AI), so a diet check can say "ask" about what the menu
                // doesn't name. Lands quietly a moment later; never makes a dish "safe".
                let dishes = items.filter { !$0.note }
                Task {
                    let usual = await MenuAI.usual(dishes.map { $0.detail.isEmpty ? $0.name : "\($0.name) — \($0.detail)" })
                    guard !usual.isEmpty else { return }
                    await MainActor.run {
                        for (i, f) in usual where i < dishes.count {
                            if let k = items.firstIndex(where: { $0.id == dishes[i].id }) { items[k].usually = f }
                        }
                    }
                }
            }
        }
    }

    /// Every dish still without a translation goes to Apple's on-device model, 30 at a time (23 Nov: some dishes
    /// stayed in Chinese). Without the model, the built-in menu glossary's names stand.
    private func finishWithModel() async {
        let missing = await MainActor.run { items.filter { !$0.note && translated[$0.id] == nil && MenuReader.needsTranslation([$0.name]) } }
        guard !missing.isEmpty, AIEngine.isAvailable else { await MainActor.run { translating = false }; return }
        let lang = Locale(identifier: "en").localizedString(forLanguageCode: String(Localizer.shared.language.prefix(2))) ?? "English"
        var got: [UUID: String] = [:]
        for start in stride(from: 0, to: missing.count, by: 30) {
            let part = Array(missing[start..<min(start + 30, missing.count)])
            let list = part.enumerated().map { "\($0.offset + 1). \($0.element.name)" }.joined(separator: "\n")
            guard let reply = try? await AIEngine.run(
                instructions: "You translate restaurant dish names into \(lang), the way a good waiter would say them: short and plain, naming what the dish is and its main ingredients. Keep each number. One line per dish. No notes, no prices.",
                prompt: list, timeout: 45) else { continue }
            for line in reply.split(whereSeparator: \.isNewline) {
                let t = line.trimmingCharacters(in: .whitespaces)
                guard let dot = t.firstIndex(where: { $0 == "." || $0 == ")" || $0 == "、" }), let n = Int(t[..<dot].trimmingCharacters(in: .whitespaces)),
                      n >= 1, n <= part.count else { continue }
                let name = t[t.index(after: dot)...].trimmingCharacters(in: .whitespaces)
                if !name.isEmpty, !MenuReader.needsTranslation([name]) { got[part[n - 1].id] = name }
            }
        }
        // Anything the batch missed gets its own short ask, so no dish is left untranslated.
        for it in missing.filter({ got[$0.id] == nil }) {
            guard await MainActor.run(body: { translating }) else { break }      // stopped after 2½ minutes, which is said
            if let one = try? await AIEngine.run(
                instructions: "Translate this restaurant dish name into \(lang): short and plain, what the dish is and its main ingredients. Reply with the name only.",
                prompt: it.name, timeout: 20) {
                let t = one.split(whereSeparator: \.isNewline).first.map { $0.trimmingCharacters(in: CharacterSet(charactersIn: " .\"'")) } ?? ""
                if !t.isEmpty, t.count < 80, !MenuReader.needsTranslation([t]) { got[it.id] = t }
            }
        }
        await MainActor.run {
            for (k, v) in got where translated[k] == nil { translated[k] = v }
            for i in items.indices where !items[i].note { if let t = got[items[i].id] { items[i].flags.formUnion(MenuReader.flags(t)) } }
            translating = false
        }
    }

    private func startTranslation() {
        translating = true; errorText = nil
        // However the translation ends, it ends: after 2½ minutes the quick English names stand and the person can retry.
        translateRun += 1; let run = translateRun
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 150_000_000_000)
            guard run == translateRun, translating else { return }
            translating = false; translateConfig = nil
            if translated.isEmpty { errorText = L("Translating is taking too long. Showing quick English names — tap Translate dishes to try again.") }
        }
        let target = Locale.Language(identifier: Localizer.shared.language)
        let source = MenuReader.language(of: items.map(\.name))
        if translateConfig == nil || translateConfig?.source != source { translateConfig = TranslationSession.Configuration(source: source, target: target) } else { translateConfig?.invalidate() }
    }

    private func suggest() {
        if let c = menuCurrency { UserDefaults.standard.set(rateText, forKey: "menu.rate.\(c).\(homeCurrency)") }
        let fitting = items.filter { !$0.note && $0.price != nil && (diets.isEmpty || MenuReader.verdict($0, diets: diets) == .fits) }
        guard !fitting.isEmpty else { picks = [L("Nothing on this menu clearly fits — ask the staff what they can adapt.")]; return }
        if AIEngine.isAvailable {
            picking = true
            // As many dishes as the model can read at once; a longer menu says how many.
            let read = Array(fitting.prefix(80))
            let list = read.map { "\(translated[$0.id].map { "\($0) / " } ?? "")\($0.name)\($0.detail.isEmpty ? "" : " (\($0.detail))") \($0.priceText)" }.joined(separator: "\n")
            let dietText = diets.isEmpty ? "no restrictions" : diets.map(\.title).joined(separator: ", ")
            Task {
                let out = try? await AIEngine.run(instructions: "You help a traveller choose from a restaurant menu. Reply with exactly 3 lines, each 'Dish — one short reason'. Name each dish by the words before the slash when there is one (the traveller's language). Only use dishes from the list. No preamble.",
                                                  prompt: "Diet: \(dietText)\nMenu:\n\(list)")
                await MainActor.run {
                    picking = false
                    let lines = (out ?? "").split(separator: "\n").map { $0.trimmingCharacters(in: CharacterSet(charactersIn: "-•* ")) }.filter { !$0.isEmpty }
                    // 11 Dec, Manan's iPhone: the picks came back as "外婆菜炒鸡蛋 — classic comfort." Each dish is named in the
                    // person's language, with the original after it to point at.
                    picks = lines.isEmpty ? fallbackPicks(fitting) : Array(lines.prefix(3)).map { named($0, in: fitting) }
                    if !lines.isEmpty, read.count < fitting.count { errorText = String(format: L("Picked from the first %d of %d dishes."), read.count, fitting.count) }
                }
            }
        } else {
            picks = fallbackPicks(fitting)
        }
    }

    /// A pick line with the dish in the person's language: "外婆菜炒鸡蛋 — classic comfort." → "Stir-fried eggs with
    /// pickled greens (外婆菜炒鸡蛋) — classic comfort."
    private func named(_ line: String, in dishes: [MenuReader.Item]) -> String {
        for it in dishes.sorted(by: { $0.name.count > $1.name.count }) where !it.name.isEmpty && line.contains(it.name) {
            guard let t = translated[it.id], !line.contains(t) else { return line }
            let english = t.components(separatedBy: " — ").first ?? t
            return line.replacingOccurrences(of: it.name, with: "\(english) (\(it.name))")
        }
        return line
    }

    /// Without Apple Intelligence: one dish from each of the first sections that fit, mid-priced.
    private func fallbackPicks(_ fitting: [MenuReader.Item]) -> [String] {
        var out: [String] = [], seen = Set<String>()
        for it in fitting where !seen.contains(it.section) { seen.insert(it.section); out.append("\(translated[it.id].map { ($0.components(separatedBy: " — ").first ?? $0) + " (\(it.name))" } ?? it.name) — \(it.priceText)") }
        return Array(out.prefix(3))
    }
}

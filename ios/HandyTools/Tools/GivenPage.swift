import SwiftUI

/// Tenzy's letters at a size that follows the phone's own text size, for this page. The rest of the app is still fixed.
enum PageFont {
    static let title = Font.nunitoRelative(size: 17, weight: .semibold, relativeTo: .body), strong = Font.nunitoRelative(size: 16, weight: .semibold, relativeTo: .body)
    static let body = Font.nunitoRelative(size: 16, relativeTo: .body), small = Font.nunitoRelative(size: 13, relativeTo: .body), smallStrong = Font.nunitoRelative(size: 13, weight: .semibold, relativeTo: .body)
    static let tile = Font.nunitoRelative(size: 15, weight: .bold, relativeTo: .body)

    /// Which names fit half the page at the one letter size, on two lines at most, with no word broken and none cut. The others get a row of their own.
    static func half(_ name: String, pro: Bool, width: CGFloat, size: DynamicTypeSize) -> Bool {
        guard width > 0, !size.isAccessibilitySize else { return false }
        let f = UIFontMetrics(forTextStyle: .body).scaledFont(for: UIFont.nunito(size: 15, weight: .bold), compatibleWith: UITraitCollection(preferredContentSizeCategory: UIContentSizeCategory(size)))
        let w = (width - 8) / 2 - 20 - 46 - (pro ? 40 : 0) - 2, a: [NSAttributedString.Key: Any] = [.font: f]
        func wide(_ x: String) -> CGFloat { (x as NSString).size(withAttributes: a).width }
        // Counted in widths, not in height: the letters of another script stand taller in the same size.
        if wide(name) <= w { return true }
        if name.unicodeScalars.contains(where: { $0.value > 0x2E80 }) { return wide(name) <= w * 1.85 }      // Japanese and Chinese break between any two letters
        var lines = 1, at: CGFloat = 0; let space = wide(" ")
        for x in name.split(separator: " ").map({ wide(String($0)) }) {
            guard x <= w else { return false }
            if at > 0, at + space + x > w { lines += 1; at = x } else { at += (at > 0 ? space : 0) + x }
        }
        return lines <= 2
    }
    /// The rows: pairs of those that fit half, long ones alone, in their order but for a pair being filled first, so no half row stands open in the middle.
    static func rows(_ fits: [Bool]) -> [[Int]] {
        var out: [[Int]] = [], open: Int?, waiting: [Int] = []
        for (i, half) in fits.enumerated() {
            if !half { if open == nil { out.append([i]) } else { waiting.append(i) }; continue }
            if let o = open { out.append([o, i]); open = nil; out += waiting.map { [$0] }; waiting = [] } else { open = i }
        }
        if let o = open { out.append([o]) }
        return out + waiting.map { [$0] }
    }
}

/// Tests only: the page as it stands after a tap, for a picture of it.
@MainActor enum PagePose { static var told: WhatIsIt.Subject?; static var asksTime = false }

/// The page after anything is given, the same everywhere: what it is, Open, the jobs that fit exactly this thing, a box to say anything else, and
/// one row to every tool for that type (docs/UNDERSTAND.md). It is usable from the first moment: the type is known at once, the subject arrives
/// about a second later and only re-orders the jobs until one is touched.
@MainActor final class GivenEyes: ObservableObject {
    @Published private(set) var seen: WhatIsItEyes.Seen?
    @Published private(set) var type: RealType.Found?
    /// What the person said it is; it wins over what was seen.
    @Published var told: WhatIsIt.Subject? { didSet { if let told { WhatIsItMemory.learned(told, was: seen?.answer.subject) } } }
    /// Several photos: enough of them were looked at to say what they are.
    @Published private(set) var settled = false
    private var started = false

    func look(_ g: Given) async {
        guard !started else { return }
        started = true
        type = await OffPool.run { WhatIsItEyes.type(of: g) }
        let s = await WhatIsItEyes.see(g)
        seen = s
        settled = g.count <= 3
        if let t = PagePose.told { told = t }
        // The receipts row reads every photo itself; any other kind said of a pile needs all of them looked at first.
        if !settled, s.answer.sure, ![.receipt, .restaurantBill].contains(s.answer.subject) { let all = await WhatIsItEyes.every(g.all); if !Task.isCancelled { seen = all; settled = true } }
        print("DIAG| what is it: \(s.answer.type.rawValue) \(s.answer.subject?.rawValue ?? "-") sure \(s.answer.sure) \(Int(s.answer.chance * 100))")
    }
    /// The answer now: at first only the type, then what was seen, then what the person said.
    func answer(_ g: Given) -> WhatIsIt.Answer {
        var a = seen?.answer ?? WhatIsIt.Answer(type: type?.type ?? Self.first(g), state: type?.state ?? .fine)
        if let told { a.maybe = [a.subject].compactMap { $0 }.filter { $0 != told }; a.subject = told; a.sure = true; a.chance = 1 }
        return a
    }
    private static func first(_ g: Given) -> RealType {
        switch g.payload.kind { case .image, .photoFile: return .photo; case .video: return .video; case .audio: return .audio; case .pdf: return .pdf; case .text: return .text; case .file: return .other }
    }
}

/// Which kinds were put right by hand, counted on this phone only: never what was in them, never sent.
enum WhatIsItMemory {
    static func learned(_ now: WhatIsIt.Subject, was: WhatIsIt.Subject?) { WhatIsItHints.learned(now, was: was) }
}

/// The card at the top: a picture, "This looks like a restaurant bill", its facts, and a way to put it right.
struct WhatItIsCard: View {
    let thumb: UIImage?
    let symbol: String
    let tint: Color
    let answer: WhatIsIt.Answer
    let looking: Bool
    /// Several together: said by the page, which knows how many of them are receipts.
    var together: String?
    /// The file's own name, only when a person gave it one.
    let name: String?
    /// "3 min · 15 MB", "2 pages", "Total $48.20 · 3 Dec".
    let line: String
    var strong = false
    var extra = 0
    var plays = false
    let onOpen: (() -> Void)?
    let pick: (WhatIsIt.Subject) -> Void
    let other: () -> Void
    @Environment(\.dynamicTypeSize) private var type

    /// Sure: it's said. Not sure: the plain type, which is always true.
    static func headline(_ a: WhatIsIt.Answer) -> String {
        if a.state == .locked, a.type != .pdf { return L("Locked with a password") }
        if a.sure, let s = a.subject, ![.plainPhoto, .object, .writing].contains(s) { return LF("This looks like %@", L(WhatIsItJobs.called(s))) }
        return L(WhatIsItJobs.plain(a))
    }
    private var guesses: [WhatIsIt.Subject] {
        guard !answer.sure, extra == 0 else { return [] }
        // Unsure: one quick question with the two likeliest, never a guess stated (26 Dec).
        var two: [WhatIsIt.Subject] = []
        for s in answer.maybe + answer.likely where ![.writing, .plainPhoto, .object].contains(s) && !two.contains(s) && WhatIsItJobs.choices.contains(s) { two.append(s) }
        return Array(two.prefix(2))
    }
    private var correctable: Bool { [.photo, .pdf].contains(answer.type) && answer.state == .fine && extra == 0 }

    var body: some View {
        let big = type.isAccessibilitySize
        VStack(alignment: .leading, spacing: 10) {
            (big ? AnyLayout(VStackLayout(alignment: .leading, spacing: 10)) : AnyLayout(HStackLayout(spacing: HandySpacing.s12))) {
                picture
                VStack(alignment: .leading, spacing: 3) {
                    Text(together ?? Self.headline(answer)).font(PageFont.title).foregroundStyle(HandyColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("what-it-is")
                    if !line.isEmpty { Text(line).font(strong ? PageFont.strong : PageFont.small).foregroundStyle(strong ? HandyColor.accent : HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("what-facts") }
                    if let name { Text(name).font(PageFont.small).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
                }
                if !big { Spacer(minLength: 0) }
            }
            .contentShape(Rectangle()).onTapGesture { onOpen?() }
            if looking {
                HStack(spacing: 8) { ProgressView().controlSize(.small); Text(L("Looking at it…")).font(PageFont.small).foregroundStyle(HandyColor.textSecondary) }
                    .frame(minHeight: 34).accessibilityElement(children: .combine).accessibilityIdentifier("what-looking")
            } else if correctable {
                // The question has its own line when the letters are large: beside the answers it ran out of the card.
                if big, !guesses.isEmpty { question }
                HandyFlow(spacing: 8) {
                    if !big, !guesses.isEmpty { question }
                    if guesses.count == 2 { ForEach(guesses, id: \.self) { s in chip(L(WhatIsItJobs.short(s)), "what-guess-\(s.rawValue)") { pick(s) } } }
                    else if let one = guesses.first { chip(L("Yes"), "what-guess-\(one.rawValue)") { pick(one) } }
                    chip(L(guesses.isEmpty ? answer.sure ? "Not right?" : "Say what it is" : "Other"), "what-other", quiet: true, other)
                }
            }
        }
        .padding(HandySpacing.s12).frame(maxWidth: .infinity, alignment: .leading)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        .accessibilityElement(children: .contain)
    }
    private var picture: some View {
        ZStack {
            if let thumb { Image(uiImage: thumb).resizable().scaledToFill().frame(width: 76, height: 76).clipped().accessibilityHidden(true) }
            else { tint.opacity(0.14); Image(systemName: symbol).font(.nunito(size: 32, weight: .semibold)).foregroundStyle(tint).accessibilityHidden(true) }
            if plays { Image(systemName: "play.fill").font(.nunito(size: 14, weight: .bold)).foregroundStyle(.white).frame(width: 30, height: 30).background(.black.opacity(0.45), in: Circle()).accessibilityHidden(true) }
            if extra > 0 {
                Text("+\(extra)").font(HandyFont.micro.weight(.bold)).foregroundStyle(.white).padding(.horizontal, 6).padding(.vertical, 3).background(.black.opacity(0.6), in: Capsule())
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing).padding(5).accessibilityHidden(true)
            }
        }
        .frame(width: 76, height: 76).clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
    private var question: some View { Text(guesses.count == 1 ? LF("Is it %@?", L(WhatIsItJobs.called(guesses[0]))) : L("Is it one of these?")).fixedSize(horizontal: false, vertical: true).font(PageFont.small).foregroundStyle(HandyColor.textSecondary).frame(minHeight: 34) }
    private func chip(_ t: String, _ id: String, quiet: Bool = false, _ act: @escaping () -> Void) -> some View {
        Button(action: act) {
            Text(t).font(PageFont.smallStrong).foregroundStyle(quiet ? HandyColor.textSecondary : HandyColor.accent).padding(.horizontal, 12).frame(minHeight: 34)
                .background(quiet ? Color.clear : HandyColor.accentSoft, in: Capsule()).overlay(Capsule().stroke(quiet ? HandyColor.border : .clear, lineWidth: 1)).contentShape(Capsule())
        }.buttonStyle(.plain).accessibilityIdentifier(id)
    }
}

/// One job on the page: its picture and two or three words, all at one letter size.
struct JobTile: View {
    let title: String
    let icon: String
    let tint: Color
    var tool: String?
    var first = false

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: icon).font(.nunito(size: 17, weight: .bold)).foregroundStyle(first ? HandyColor.onAccent : tint)
                .frame(width: 36, height: 36).background(first ? Color.black.opacity(0.14) : tint.opacity(0.14), in: RoundedRectangle(cornerRadius: 11, style: .continuous)).accessibilityHidden(true)
            Text(title).font(PageFont.tile).foregroundStyle(first ? HandyColor.onAccent : HandyColor.textPrimary).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
            if let tool, ProMark.shows(tool) { ProMark() }
        }
        .padding(.horizontal, 10).padding(.vertical, 8).frame(maxWidth: .infinity, minHeight: 58, maxHeight: .infinity, alignment: .leading)
        .background(first ? HandyColor.accent : HandyColor.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(first ? .clear : HandyColor.border, lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

/// The first row for several photos. It is there from the first moment at its full height, and only its words change: looking, then what to do with them all.
struct LeadRow: View {
    let icon: String
    let tint: Color
    let title: String
    let line: String
    let lit: Bool
    /// How far the looking is, 0...1; nil when it's done.
    var progress: Double?
    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: icon).font(.nunito(size: 20, weight: .bold)).foregroundStyle(lit ? HandyColor.onAccent : tint)
                .frame(width: 44, height: 44).background(lit ? Color.black.opacity(0.14) : tint.opacity(0.14), in: RoundedRectangle(cornerRadius: 13, style: .continuous)).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(PageFont.title).foregroundStyle(lit ? HandyColor.onAccent : HandyColor.textPrimary).fixedSize(horizontal: false, vertical: true)
                Text(line).font(PageFont.small).foregroundStyle(lit ? HandyColor.onAccent.opacity(0.8) : HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            if let progress { ProgressView(value: max(0.02, progress)).progressViewStyle(.circular).tint(lit ? HandyColor.onAccent : HandyColor.accent) }
        }
        .padding(12).frame(maxWidth: .infinity, minHeight: 72, alignment: .leading)
        .background(lit ? HandyColor.accent : HandyColor.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(lit ? .clear : HandyColor.border, lineWidth: 1))
        .contentShape(Rectangle()).accessibilityElement(children: .combine)
    }
}

/// What a message has in it that can be done at once: remind, go there, call.
struct FoundRow: View {
    let found: FoundInWords
    let text: String
    @State private var asking = PagePose.asksTime
    @State private var set: OwnReminder?
    @State private var blocked = false
    private static func day(_ d: Date) -> String { d.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).locale(Localizer.shared.locale)) }
    private static func whole(_ d: Date) -> String { d.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).hour().minute().locale(Localizer.shared.locale)) }
    private static func hour(_ d: Date) -> String { d.formatted(.dateTime.hour().minute().locale(Localizer.shared.locale)) }
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let d = found.day { reminder(d) }
            if let a = found.address, let u = URL(string: "http://maps.apple.com/?q=" + (a.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "")) {
                Link(destination: u) { JobTile(title: LF("Directions to %@", a), icon: "arrow.triangle.turn.up.right.diamond.fill", tint: Color(hex: 0x3B82F6)) }.accessibilityIdentifier("found-directions")
            }
            if let p = found.phone, let u = URL(string: "tel:" + p.filter { $0.isNumber || $0 == "+" }) {
                Link(destination: u) { JobTile(title: LF("Call %@", p), icon: "phone.fill", tint: Color(hex: 0x10B981)) }.accessibilityIdentifier("found-call")
            }
        }
    }
    /// The day is offered as it was read. The time is taken only when the words decide it; otherwise the person says it, on the next tap.
    @ViewBuilder private func reminder(_ d: Date) -> some View {
        if let set, let at = set.onceAt {
            HStack {
                JobTile(title: blocked ? L("Not set: Tenzy may not send notifications") : LF("Reminder set for %@", Self.whole(at)), icon: blocked ? "bell.slash.fill" : "checkmark", tint: HandyColor.accent)
                Button(L("Undo")) { OwnReminders.save(OwnReminders.load().filter { $0.id != set.id }); self.set = nil; blocked = false; asking = false }.font(PageFont.smallStrong).frame(minWidth: 44, minHeight: 44).accessibilityIdentifier("found-undo")
            }
        } else if case .sure(let h, let m) = found.clock, let at = found.at(h, m) {
            Button { remind(at) } label: { JobTile(title: LF("Remind me %@", Self.whole(at)), icon: "bell.fill", tint: Color(hex: 0xF59E0B)) }.buttonStyle(.plain).accessibilityIdentifier("found-remind")
        } else if !asking {
            Button { withAnimation(.easeOut(duration: 0.2)) { asking = true } } label: { JobTile(title: LF("Remind me %@", Self.day(d)), icon: "bell.fill", tint: Color(hex: 0xF59E0B)) }.buttonStyle(.plain).accessibilityIdentifier("found-remind")
        } else {
            VStack(alignment: .leading, spacing: 8) {
                Text(question).font(PageFont.strong).foregroundStyle(HandyColor.textPrimary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("found-when")
                HandyFlow(spacing: 8) {
                    ForEach(choices.filter { $0 > Date() }, id: \.self) { at in
                        Button { remind(at) } label: { Text(Self.hour(at)).font(PageFont.strong).foregroundStyle(HandyColor.accent).padding(.horizontal, 16).frame(minHeight: 44).background(HandyColor.accentSoft, in: Capsule()).contentShape(Capsule()) }
                            .buttonStyle(.plain).accessibilityIdentifier("found-at-\(Calendar.current.component(.hour, from: at))")
                    }
                }
            }
            .padding(12).frame(maxWidth: .infinity, alignment: .leading).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous)).overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        }
    }
    private var question: String {
        if case .either(let h, let m) = found.clock { return LF("%@ in the morning or evening?", String(format: "%d:%02d", h, m)) }
        return L("At what time?")
    }
    private var choices: [Date] {
        if case .either(let h, let m) = found.clock { return [found.at(h % 12, m), found.at(h % 12 + 12, m)].compactMap { $0 } }
        return [9, 12, 15, 18, 20].compactMap { found.at($0, 0) }
    }
    private func remind(_ d: Date) {
        var r = OwnReminder(text: String(text.split(whereSeparator: \.isNewline).joined(separator: " ").prefix(120))); r.once = true; r.onceAt = d
        var all = OwnReminders.load(); all.append(r)
        if let data = try? JSONEncoder().encode(all) { UserDefaults.standard.set(data, forKey: OwnReminders.storeKey) }
        OwnReminders.sync(all) { ok in DispatchQueue.main.async { blocked = !ok } }
        withAnimation { set = r }; HandyHaptics.success()
    }
}

/// "Something else? Tell me": typed or spoken, about this very thing.
struct TellMeBox: View {
    @Binding var words: String
    let busy: Bool
    var wake = 0
    let go: () -> Void
    @FocusState private var typing: Bool
    @Environment(\.dynamicTypeSize) private var type
    @StateObject private var voice = SpeechStream()
    @State private var canTalk = false

    var body: some View {
        let empty = words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        HStack(spacing: 8) {
            Image(systemName: "sparkles").font(.nunito(size: 15, weight: .semibold)).foregroundStyle(HandyColor.accent).accessibilityHidden(true)
            TextField(L(type.isAccessibilitySize ? "Tell me" : "Something else? Tell me"), text: $words, axis: .vertical).lineLimit(1...3).font(PageFont.body).focused($typing).submitLabel(.go).onChange(of: wake) { _, _ in typing = true }
                .onChange(of: words) { _, t in if t.contains("\n") { words = t.replacingOccurrences(of: "\n", with: ""); typing = false; go() } }
                .accessibilityIdentifier("tell-me")
            if !empty, !voice.running {
                Button { typing = false; go() } label: {
                    Group { if busy { ProgressView().tint(.white) } else { Image(systemName: "arrow.up").font(.nunito(size: 16, weight: .bold)) } }
                        .foregroundStyle(HandyColor.onAccent).frame(width: 38, height: 38).background(HandyColor.accent, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }.buttonStyle(.plain).disabled(busy).accessibilityLabel(L("Do it")).accessibilityIdentifier("tell-me-go")
            } else if canTalk {
                Button { talk() } label: {
                    Image(systemName: voice.running ? "stop.fill" : "mic.fill").font(.nunito(size: 16, weight: .semibold)).foregroundStyle(voice.running ? .white : HandyColor.accent)
                        .frame(width: 38, height: 38).background(voice.running ? HandyColor.dangerFill : HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }.buttonStyle(.plain).accessibilityLabel(L(voice.running ? "Stop listening" : "Speak")).accessibilityIdentifier("tell-me-mic")
            }
        }
        .padding(.leading, 14).padding(.trailing, 7).frame(minHeight: 52)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(empty ? HandyColor.border : HandyColor.accent, lineWidth: 1))
        .task { let id = Locale.current.identifier; canTalk = await OffPool.run { SpeechStream.canDictateOnDevice(id) } }
        .onChange(of: voice.live) { _, _ in if voice.running { words = (voice.committed + [voice.live]).filter { !$0.isEmpty }.joined(separator: " ") } }
        .onDisappear { if voice.running { voice.stop() } }
    }
    private func talk() {
        guard voice.running else { words = ""; voice.clear(); voice.start(); return }
        Task { @MainActor in await voice.finish(); let t = SpeechStream.tidy(voice.committed.joined(separator: " ")); if !t.isEmpty { words = t }; voice.clear() }
    }
}

/// "Not right?": every kind, laid out on one page; one tap puts it right.
struct KindPicker: View {
    let now: WhatIsIt.Subject?
    let pick: (WhatIsIt.Subject) -> Void
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            ScrollView {
                HandyFlow(spacing: 10) {
                    ForEach(WhatIsItJobs.choices, id: \.self) { s in
                        Button { pick(s); dismiss() } label: {
                            Text(L(WhatIsItJobs.short(s))).font(PageFont.strong).foregroundStyle(s == now ? HandyColor.onAccent : HandyColor.textPrimary).padding(.horizontal, 14).frame(minHeight: 44)
                                .background(s == now ? HandyColor.accent : HandyColor.surface, in: Capsule()).overlay(Capsule().stroke(HandyColor.border, lineWidth: s == now ? 0 : 1)).contentShape(Capsule())
                        }.buttonStyle(.plain).accessibilityIdentifier("kind-\(s.rawValue)")
                    }
                }.padding(HandySpacing.gutter)
            }
            .background(Ground())
            .navigationTitle(L("What is it?")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() } } }
        }
        .presentationDetents([.large])
    }
}

/// Makes the Word file, shows how far it is, then shows it, ready to share or save.
struct MakeWordView: View {
    let payload: ChainPayload
    let name: String?
    @State private var made: URL?
    @State private var failed = false
    @State private var done = 0.0
    var body: some View {
        Group {
            if let made { OpenedFileView(urls: [made]) }
            else {
                VStack(spacing: HandySpacing.s16) {
                    if failed { Text(L("There are no words in it to put in a Word file.")).font(PageFont.body).multilineTextAlignment(.center).accessibilityIdentifier("word-none") }
                    else { ToolProgressBar(value: payload.kind == .pdf ? done : nil, label: "Making your Word file…") }
                }.padding(HandySpacing.gutter).frame(maxWidth: .infinity, maxHeight: .infinity).background(Ground())
            }
        }
        .navigationTitle(L("Word file")).navigationBarTitleDisplayMode(.inline)
        .task {
            guard made == nil, !failed else { return }
            let u = await WordFromAnything.make(payload, name: name) { f in Task { @MainActor in done = f } }
            if !Task.isCancelled { if let u { made = u; HandyHaptics.success() } else { failed = true } }
        }
    }
}

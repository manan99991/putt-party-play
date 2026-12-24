import SwiftUI

/// The page after anything is given, the same everywhere: what it is, Open, the jobs that fit exactly this thing, a box to say anything else, and
/// one row to every tool for that type (docs/UNDERSTAND.md). It is usable from the first moment: the type is known at once, the subject arrives
/// about a second later and only re-orders the jobs until one is touched.
@MainActor final class GivenEyes: ObservableObject {
    @Published private(set) var seen: WhatIsItEyes.Seen?
    @Published private(set) var type: RealType.Found?
    /// What the person said it is; it wins over what was seen.
    @Published var told: WhatIsIt.Subject? { didSet { if let told { WhatIsItMemory.learned(told, was: seen?.answer.subject) } } }
    private var started = false

    func look(_ g: Given) async {
        guard !started else { return }
        started = true
        type = await OffPool.run { WhatIsItEyes.type(of: g) }
        let s = await WhatIsItEyes.see(g)
        seen = s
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
    static func learned(_ now: WhatIsIt.Subject, was: WhatIsIt.Subject?) {
        guard now != was else { return }
        var d = UserDefaults.standard.dictionary(forKey: "whatisit.corrected") as? [String: Int] ?? [:]; d["\(was?.rawValue ?? "none")>\(now.rawValue)", default: 0] += 1
        UserDefaults.standard.set(d, forKey: "whatisit.corrected")
    }
}

/// The card at the top: a picture, "This looks like a restaurant bill", its facts, and a way to put it right.
struct WhatItIsCard: View {
    let thumb: UIImage?
    let symbol: String
    let tint: Color
    let answer: WhatIsIt.Answer
    let looking: Bool
    let name: String?
    let meta: String
    let facts: [String]
    var extra = 0
    var plays = false
    let onOpen: (() -> Void)?
    let pick: (WhatIsIt.Subject) -> Void
    let other: () -> Void
    @Environment(\.dynamicTypeSize) private var type

    /// Sure: it's said. Not sure: the plain type, which is always true.
    static func headline(_ a: WhatIsIt.Answer, extra: Int) -> String {
        if a.state == .locked, a.type != .pdf { return L("Locked with a password") }
        if a.sure, let s = a.subject, ![.plainPhoto, .object, .writing].contains(s) {
            if extra > 0 { return L(a.marks.contains(.samePaper) ? "These look like pages of one paper" : s == .receipt || s == .restaurantBill ? "These look like receipts" : s == .menu ? "These look like pages of a menu" : s == .businessCard ? "These look like business cards" : "They belong together") }
            return LF("This looks like %@", L(WhatIsItJobs.called(s)))
        }
        return extra > 0 ? LF("%d together", extra + 1) : L(WhatIsItJobs.plain(a))
    }
    /// The likeliest two, offered when it isn't sure.
    private var guesses: [WhatIsIt.Subject] { answer.sure || extra > 0 ? [] : Array(answer.maybe.prefix(2)) }
    private var correctable: Bool { [.photo, .pdf].contains(answer.type) && answer.state == .fine && extra == 0 }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: HandySpacing.s12) {
                ZStack {
                    if let thumb { Image(uiImage: thumb).resizable().scaledToFill().frame(width: 76, height: 76).clipped().accessibilityHidden(true) }
                    else { tint.opacity(0.14); Image(systemName: symbol).font(.nunito(size: 32, weight: .semibold)).foregroundStyle(tint).accessibilityHidden(true) }
                    if plays { Image(systemName: "play.fill").font(.nunito(size: 14, weight: .bold)).foregroundStyle(.white).frame(width: 30, height: 30).background(.black.opacity(0.45), in: Circle()).accessibilityHidden(true) }
                    if extra > 0 {
                        Text("+\(extra)").font(HandyFont.micro.weight(.bold)).foregroundStyle(.white).padding(.horizontal, 6).padding(.vertical, 3).background(.black.opacity(0.6), in: Capsule())
                            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing).padding(5)
                    }
                }
                .frame(width: 76, height: 76).clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                VStack(alignment: .leading, spacing: 3) {
                    Text(Self.headline(answer, extra: extra)).font(HandyFont.cardTitle).foregroundStyle(HandyColor.textPrimary)
                        .lineLimit(type.isAccessibilitySize ? 4 : 2).minimumScaleFactor(0.85).fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("what-it-is")
                    if !facts.isEmpty { Text(facts.joined(separator: " · ")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent).lineLimit(1).minimumScaleFactor(0.75).accessibilityIdentifier("what-facts") }
                    Text([name, meta].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).lineLimit(1).truncationMode(.middle)
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle()).onTapGesture { onOpen?() }
            if looking {
                HStack(spacing: 8) { ProgressView().controlSize(.small); Text(L("Looking at it…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                    .frame(minHeight: 32).accessibilityElement(children: .combine).accessibilityIdentifier("what-looking")
            } else if correctable {
                HandyFlow(spacing: 8) {
                    if !guesses.isEmpty { Text(L("Is it one of these?")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(minHeight: 32) }
                    ForEach(guesses, id: \.self) { s in chip(L(WhatIsItJobs.short(s)), "what-guess-\(s.rawValue)") { pick(s) } }
                    chip(L(guesses.isEmpty ? "Not right?" : "Other"), "what-other", quiet: true, other)
                }
            }
        }
        .padding(HandySpacing.s12)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        .accessibilityElement(children: .contain)
    }
    private func chip(_ t: String, _ id: String, quiet: Bool = false, _ act: @escaping () -> Void) -> some View {
        Button(action: act) {
            Text(t).font(HandyFont.caption.weight(.semibold)).foregroundStyle(quiet ? HandyColor.textSecondary : HandyColor.accent).padding(.horizontal, 12).frame(minHeight: 32)
                .background(quiet ? Color.clear : HandyColor.accentSoft, in: Capsule()).overlay(Capsule().stroke(quiet ? HandyColor.border : .clear, lineWidth: 1)).contentShape(Capsule())
        }.buttonStyle(.plain).accessibilityIdentifier(id)
    }
}

/// One job on the page: its picture and two or three words. Two side by side, so six fit without scrolling.
struct JobTile: View {
    let title: String
    let icon: String
    let tint: Color
    var tool: String?
    var first = false
    @Environment(\.dynamicTypeSize) private var type

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: icon).font(.nunito(size: 17, weight: .bold)).foregroundStyle(first ? HandyColor.onAccent : tint)
                .frame(width: 36, height: 36).background(first ? Color.black.opacity(0.14) : tint.opacity(0.14), in: RoundedRectangle(cornerRadius: 11, style: .continuous)).accessibilityHidden(true)
            Text(title).font(.nunito(size: 15, weight: .bold)).foregroundStyle(first ? HandyColor.onAccent : HandyColor.textPrimary)
                .lineLimit(type.isAccessibilitySize ? 3 : 2).minimumScaleFactor(0.8).multilineTextAlignment(.leading)
            Spacer(minLength: 0)
            if let tool, ProMark.shows(tool) { ProMark() }
        }
        .padding(.horizontal, 10).padding(.vertical, 8).frame(maxWidth: .infinity, minHeight: 58, alignment: .leading)
        .background(first ? HandyColor.accent : HandyColor.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(first ? .clear : HandyColor.border, lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

/// "Something else? Tell me": typed or spoken, about this very thing.
struct TellMeBox: View {
    @Binding var words: String
    let busy: Bool
    let go: () -> Void
    @FocusState private var typing: Bool
    @StateObject private var voice = SpeechStream()
    @State private var canTalk = false

    var body: some View {
        let empty = words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        HStack(spacing: 8) {
            Image(systemName: "sparkles").font(.nunito(size: 15, weight: .semibold)).foregroundStyle(HandyColor.accent).accessibilityHidden(true)
            TextField(L("Something else? Tell me"), text: $words, axis: .vertical).lineLimit(1...3).font(HandyFont.body).focused($typing).submitLabel(.go)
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
                            Text(L(WhatIsItJobs.short(s))).font(HandyFont.bodyStrong).foregroundStyle(s == now ? HandyColor.onAccent : HandyColor.textPrimary).padding(.horizontal, 14).frame(minHeight: 44)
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
                    if failed { Text(L("There are no words in it to put in a Word file.")).font(HandyFont.body).multilineTextAlignment(.center).accessibilityIdentifier("word-none") }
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

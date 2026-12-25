import SwiftUI
@preconcurrency import Translation
import NaturalLanguage

/// How long a recording has been running, the same everywhere Tenzy records. It counts from the moment the microphone
/// really opened (21 Dec, Manan: "the timer never worked" — three of the five record buttons had none, and the others
/// started counting while the permission question was still up).
struct RecordingClock: View {
    /// When this stretch began; nil while stopped.
    let since: Date?
    /// Time already recorded before a pause.
    var before: TimeInterval = 0

    static func seconds(since: Date?, before: TimeInterval, now: Date) -> TimeInterval { before + max(0, since.map { now.timeIntervalSince($0) } ?? 0) }
    /// 0:07, 12:30, 1:02:03.
    static func text(_ s: TimeInterval) -> String {
        let n = Int(max(0, s)), h = n / 3600, m = n / 60 % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, n % 60) : String(format: "%d:%02d", m, n % 60)
    }

    var body: some View {
        if let since {
            // A tick a second from the start itself, so the digits change exactly on the second.
            TimelineView(.periodic(from: since, by: 1)) { c in digits(max(c.date, since)) }
        } else { digits(.now) }
    }
    private func digits(_ now: Date) -> some View {
        let t = Self.text(Self.seconds(since: since, before: before, now: now))
        return Text(t).monospacedDigit().accessibilityLabel("\(L("Recorded")) \(t)").accessibilityIdentifier("recording-clock")
    }
}

/// "In another language": the words translated on the phone, beside the original. One tap; the phone's own language when
/// the words are in another one.
struct TranslateWords: View {
    let text: String
    @State private var to = ""
    @State private var choices: [(id: String, name: String)] = []
    @State private var busy = false
    @State private var made: String?
    @State private var problem: String?

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack(spacing: HandySpacing.s8) {
                Menu {
                    ForEach(choices, id: \.id) { c in Button(c.name) { to = c.id; run() } }
                } label: { Label(made == nil ? L("Translate it") : name(to), systemImage: "globe").frame(maxWidth: .infinity) }
                    .secondaryButton().disabled(busy || choices.isEmpty).accessibilityIdentifier("translate-words")
            }
            if busy { ToolProgressBar(label: "Translating on your phone…", showsTime: false) }
            if let made {
                Text(made).font(HandyFont.body).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
                    .accessibilityIdentifier("translated-words")
                HStack(spacing: HandySpacing.s8) {
                    CopyButton(text: made)
                    ShareButton(item: made) { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
                }
            }
            if let problem { SayText(problem).font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true) }
        }
        .task(id: text) {
            made = nil; problem = nil
            let from = NLLanguageGuess.language(of: text)
            choices = Self.offered(await LanguageAvailability().supportedLanguages.map(\.minimalIdentifier), from: from)
        }
    }

    private func name(_ id: String) -> String { choices.first { $0.id == id }?.name ?? id }

    /// What the phone can translate into, the person's own languages first, never the language it's already in. Pure.
    static func offered(_ ids: [String], from: String?, preferred: [String] = Locale.preferredLanguages, naming: Locale = .current) -> [(id: String, name: String)] {
        func code(_ s: String) -> String { Locale(identifier: s).language.languageCode?.identifier ?? s }
        let mine = preferred.map(code), source = from.map(code)
        var seen = Set<String>()
        return ids.filter { seen.insert($0).inserted && code($0) != source }
            .map { (id: $0, name: naming.localizedString(forIdentifier: $0) ?? $0) }
            .sorted { a, b in
                let x = mine.firstIndex(of: code(a.id)) ?? Int.max, y = mine.firstIndex(of: code(b.id)) ?? Int.max
                return x != y ? x < y : a.name.localizedCaseInsensitiveCompare(b.name) == .orderedAscending
            }
    }

    private func run() {
        busy = true; problem = nil; made = nil
        let words = text, target = to
        Task {
            let out = await TranslateBridge.run(words, from: NLLanguageGuess.language(of: words), to: target)
            busy = false
            if let out, !out.isEmpty { made = out; HandyHaptics.success() }
            else { problem = "The phone couldn't translate that yet. If it asks to download the language, allow it once, then try again." }
        }
    }
}

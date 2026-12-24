import SwiftUI

/// After the day is saved: how strong it was, what you did, a few typed words. Each is kept the moment it's tapped.
struct DiaryMoreCard: View {
    @Binding var day: DayDiary.Day?
    @State private var words = ""
    @State private var failed = false

    var body: some View {
        if let d = day {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                HandyFlow(spacing: 6) {
                    ForEach([false, true], id: \.self) { strong in
                        let n = DayDiary.shade(d.mood, strong: strong)
                        HChip(text: d.mood == .good ? (strong ? "Great" : "Good") : (strong ? "Very hard" : "Hard"), selected: d.level == n) { change { $0.level = d.level == n ? nil : n } }
                    }
                }
                Text(L("What was in it?")).font(HandyFont.bodyStrong)
                HandyFlow(spacing: 6) {
                    ForEach(DayDiary.doings, id: \.self) { w in
                        let on = d.did?.contains(w) == true
                        HChip(text: w, selected: on) { change { x in var a = x.did ?? []; if on { a.removeAll { $0 == w } } else { a.append(w) }; x.did = a.isEmpty ? nil : a } }
                    }
                }
                HStack(spacing: HandySpacing.s8) {
                    TextField(L("A few words, if you like"), text: $words, axis: .vertical).lineLimit(1...5).padding(HandySpacing.s12)
                        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous)).accessibilityIdentifier("diary-words")
                    Button { write() } label: { Image(systemName: "checkmark").accessibilityLabel(L("Keep")) }.compactButton().disabled(words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty).accessibilityIdentifier("diary-words-keep")
                }
                if failed { Text(L("That couldn't be saved just now. Try again.")).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
            }
            .frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
            .onDisappear { write() }
        }
    }
    private func change(_ how: (inout DayDiary.Day) -> Void) {
        guard let k = day?.key else { return }
        if let n = DiaryStore.shared.change(k, how) { day = n; failed = false; HandyHaptics.light() } else { failed = true }
    }
    private func write() {
        let t = words.trimmingCharacters(in: .whitespacesAndNewlines); guard !t.isEmpty, let m = day?.mood else { return }
        change { $0.notes.append(.init(at: Date(), mood: m, transcript: t)) }
        if !failed { words = "" }
    }
}

import SwiftUI

/// Voice → Notes — talk, get a transcript as you go, and when you stop: a summary and the to-dos
/// pulled out. Notes are kept on the phone, searchable, shareable. No account, no upload.
struct VoiceNotesView: View {
    @EnvironmentObject var store: StoreManager
    @StateObject private var speech = SpeechStream()
    @StateObject private var notes = VoiceNoteStore()
    @State private var summary: [String] = []
    @State private var todos: [String] = []
    @State private var working = false
    @State private var query = ""
    @State private var showLanguages = false
    @State private var note: String?
    /// The note these words are kept in, from the first sentence on.
    @State private var keptID: UUID?

    private var overQuota: Bool { !Usage.hasRoom("audio", limit: Limits.freeAudioPerDay) }

    var body: some View {
        ToolPage(title: "Voice → Notes", subtitle: "Talk it out. Get the transcript, a summary and the to-dos — kept on your phone.", working: working) {
            HowTo("voicenotes", [
                "Tap record and talk; your words are transcribed live on your phone.",
                "Pausing does not lose anything — it keeps going when you resume.",
                "Stop to save the note; edit or share the text after.",
            ])
            VStack(spacing: HandySpacing.s8) {
                ScrollView {
                    Text(speech.transcript.isEmpty ? (speech.running ? "Listening…" : "Tap record and start talking. Meetings, lectures, ideas on a walk.") : speech.transcript)
                        .font(HandyFont.body).foregroundStyle(speech.transcript.isEmpty ? HandyColor.textSecondary : HandyColor.textPrimary)
                        .frame(maxWidth: .infinity, alignment: .leading).textSelection(.enabled)
                }
                .frame(height: 200).padding(HandySpacing.s12)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(speech.running ? HandyColor.danger : HandyColor.border, lineWidth: speech.running ? 2 : 1))
                if speech.running || speech.recorded > 0 {
                    HStack(spacing: 6) {
                        Circle().fill(speech.running ? HandyColor.danger : HandyColor.textSecondary).frame(width: 9, height: 9)
                        RecordingClock(since: speech.startedAt, before: speech.recorded).font(HandyFont.bodyStrong)
                    }
                }
                HStack(spacing: HandySpacing.s8) {
                    Button { toggle() } label: { Label(speech.running ? "Stop" : (speech.transcript.isEmpty ? "Record" : "Continue"), systemImage: speech.running ? "stop.fill" : "mic.fill").frame(maxWidth: .infinity) }
                        .primaryButton().disabled(overQuota && !speech.running)
                    Button { showLanguages = true } label: { Image(systemName: "globe").accessibilityLabel(L("Language")).frame(width: 36, height: 36) }.compactButton()
                    if !speech.transcript.isEmpty && !speech.running { Button(role: .destructive) { throwAway(); speech.clear(); summary = []; todos = [] } label: { Image(systemName: "trash").accessibilityLabel(L("Clear transcript")).frame(width: 36, height: 36) }.compactButton() }
                }
                if !store.isPremium { QuotaChip(name: "audio", limit: Limits.freeAudioPerDay).environmentObject(store) }
                if overQuota && !speech.running { LimitReachedBanner(message: "You've used today's \(Limits.freeAudioPerDay) free recordings.") }
                if let e = speech.errorText { LimitNote(e) }
            }

            if !speech.transcript.isEmpty && !speech.running {
                if summary.isEmpty && todos.isEmpty {
                    Button { digest() } label: { HStack { if working { BusySpinner().tint(.white) }; Label(L(working ? "Reading…" : "Summary + to-dos"), systemImage: "list.bullet.clipboard") }.frame(maxWidth: .infinity) }.secondaryButton().disabled(working)
                } else {
                    VStack(alignment: .leading, spacing: HandySpacing.s8) {
                        if !summary.isEmpty { Text(L("Summary")).font(HandyFont.bodyStrong); ForEach(summary, id: \.self) { Text("• \($0)").font(HandyFont.body) } }
                        if !todos.isEmpty { Text(L("To-dos")).font(HandyFont.bodyStrong).padding(.top, 4); ForEach(todos, id: \.self) { Label($0, systemImage: "circle").font(HandyFont.body) } }
                        if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                        SummaryActions(title: L("Voice note summary"), text: digestText)
                    }.cardStyle(padding: HandySpacing.s12)
                }
                TranslateWords(text: speech.transcript)
                TranscriptOrganizerView(text: speech.transcript)
                HStack(spacing: HandySpacing.s8) {
                    Button { save() } label: { Label(L("Save note"), systemImage: "tray.and.arrow.down").frame(maxWidth: .infinity) }.primaryButton()
                    ShareButton(item: exportText) { Label(L("Share"), systemImage: "square.and.arrow.up") }.compactButton()
                    Button { Copier.copy(exportText) } label: { Image(systemName: "doc.on.doc").accessibilityLabel(L("Copy")).frame(width: 36, height: 36) }.compactButton()
                }
            }

            if !notes.items.isEmpty {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    HStack { Text(L("Saved notes")).font(HandyFont.bodyStrong); Spacer(); Text("\(notes.items.count)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                    TextField(L("Search notes"), text: $query).padding(HandySpacing.s8).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    ForEach(notes.items.filter { query.isEmpty || $0.text.localizedCaseInsensitiveContains(query) || $0.title.localizedCaseInsensitiveContains(query) }) { n in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack { Text(n.title).font(HandyFont.bodyStrong).lineLimit(1); Spacer(); Text(n.date.formatted(date: .abbreviated, time: .shortened)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
                            Text(n.summary.isEmpty ? n.text : n.summary.joined(separator: " · ")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(3)
                            HStack(spacing: HandySpacing.s8) {
                                ShareButton(item: n.export) { Label(L("Share"), systemImage: "square.and.arrow.up") }.textButton()
                                Button(role: .destructive) { notes.delete(n) } label: { Label(L("Delete"), systemImage: "trash") }.textButton()
                                Spacer()
                            }
                        }.cardStyle(padding: HandySpacing.s12)
                    }
                }
            }
            Text(L(speech.onDevice ? "Transcribed on your phone; the recording is never uploaded." : "This phone can't write out that language by itself. Pick another one.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }
        .keepsWords(speech, in: notes, id: $keptID)
        .sheet(isPresented: $showLanguages) { LanguagePicker(selected: $speech.locale) }
    }

    private var digestText: String {
        var parts: [String] = []
        if !summary.isEmpty { parts.append("Summary:\n" + summary.map { "• " + $0 }.joined(separator: "\n")) }
        if !todos.isEmpty { parts.append("To-dos:\n" + todos.map { "☐ " + $0 }.joined(separator: "\n")) }
        return parts.joined(separator: "\n\n")
    }

    private var exportText: String {
        var s = speech.transcript
        if !summary.isEmpty { s += "\n\nSummary:\n" + summary.map { "• " + $0 }.joined(separator: "\n") }
        if !todos.isEmpty { s += "\n\nTo-dos:\n" + todos.map { "☐ " + $0 }.joined(separator: "\n") }
        return s
    }

    private func toggle() {
        if speech.running {
            speech.stop()
            // Consume a unit only for a recording that actually captured something — a failed or
            // silent start never costs the user a quota unit.
            if !speech.transcript.isEmpty { _ = Usage.use("audio", limit: Limits.freeAudioPerDay) }
            summary = []; todos = []
        } else {
            guard Usage.hasRoom("audio", limit: Limits.freeAudioPerDay) else { return }
            speech.start()
        }
    }

    private func digest() {
        working = true; note = nil
        let t = speech.transcript
        Task { @MainActor in
            defer { working = false }
            // Same engine as Meeting Notes (one job, one way of doing it): Apple Intelligence reads the whole note part
            // by part; otherwise the strict built-in engine — no filler as a summary, only real commitments as to-dos.
            var r: MeetingDigest.Result?
            if AIEngine.isAvailable, Usage.hasRoom("ai", limit: Limits.freeAiPerDay) {
                r = await MeetingDigest.onDevice(t) { _, _ in }
                if r != nil { _ = Usage.use("ai", limit: Limits.freeAiPerDay) }
            }
            if let r { summary = r.points; todos = r.actions.map(\.line); note = nil } else { fallback(t) }
            HandyHaptics.success()
        }
    }
    private func fallback(_ t: String) {
        let r = MeetingDigest.builtIn(t)
        summary = r.points; todos = r.actions.map(\.line)
        note = AIEngine.isAvailable ? nil : "Written by Tenzy's built-in engine. On iPhone 15 Pro or newer with Apple Intelligence on, Tenzy writes fuller notes."
    }
    private static func bullets(_ s: String) -> [String] {
        s.components(separatedBy: .newlines).map { $0.trimmingCharacters(in: CharacterSet(charactersIn: " •-*☐0123456789.)")) }.filter { $0.count > 2 }
    }

    /// The bin beside Record: into Recently deleted, like any note.
    private func throwAway() { if let n = notes.items.first(where: { $0.id == keptID }) { notes.delete(n) }; keptID = nil }

    private func save() {
        let title = (summary.first ?? TextTools.sentences(speech.transcript).first ?? "Voice note").prefix(60)
        var n = notes.items.first { $0.id == keptID } ?? VoiceNote(title: "", text: "", summary: [], todos: [])
        n.title = String(title); n.text = speech.transcript; n.summary = summary; n.todos = todos
        notes.put(n); keptID = n.id
        HandyHaptics.success()
    }
}

/// Words spoken into a live page are in the saved notes from the first sentence, not only after "Save note": Back, a call, another app or
/// Tenzy being closed loses nothing (23 Dec).
private struct KeepWords: ViewModifier {
    @ObservedObject var speech: SpeechStream
    let notes: VoiceNoteStore
    @Binding var id: UUID?
    var title: String?
    private func keep() { let words = speech.transcript; if words.isEmpty { id = nil } else { id = notes.keep(words, id: id, title: title) } }
    func body(content: Content) -> some View {
        content
            .onChange(of: speech.committed.count) { _, _ in keep() }
            .onChange(of: speech.running) { _, on in if !on { keep() } }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.didEnterBackgroundNotification)) { _ in keep() }
            .onDisappear {
                speech.stop(); keep()
                // The last words can arrive a moment after the stop.
                let s = speech, n = notes, was = id, name = title
                Task { @MainActor in try? await Task.sleep(for: .seconds(2)); if !s.transcript.isEmpty { _ = n.keep(s.transcript, id: was, title: name) } }
            }
    }
}
extension View {
    func keepsWords(_ speech: SpeechStream, in notes: VoiceNoteStore, id: Binding<UUID?>, title: String? = nil) -> some View { modifier(KeepWords(speech: speech, notes: notes, id: id, title: title)) }
}

struct VoiceNote: Identifiable, Codable {
    var id = UUID(); var date = Date(); var title: String; var text: String; var summary: [String]; var todos: [String]
    var export: String { "\(title)\n\(date.formatted())\n\n\(text)" + (summary.isEmpty ? "" : "\n\nSummary:\n" + summary.map { "• " + $0 }.joined(separator: "\n")) + (todos.isEmpty ? "" : "\n\nTo-dos:\n" + todos.map { "☐ " + $0 }.joined(separator: "\n")) }
}

@MainActor final class VoiceNoteStore: ObservableObject {
    @Published var items: [VoiceNote] = VoiceNoteStore.load()
    nonisolated private static var url: URL { FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("voice-notes.json") }
    nonisolated private static func load() -> [VoiceNote] { (try? SafeList.decode([VoiceNote].self, from: Data(contentsOf: url))) ?? [] }
    private func persist() { try? JSONEncoder().encode(items).write(to: Self.url) }
    func add(_ n: VoiceNote) { items.insert(n, at: 0); persist() }
    /// The note in its place, or as a new one.
    func put(_ n: VoiceNote) { if let i = items.firstIndex(where: { $0.id == n.id }) { items[i] = n; persist() } else { add(n) } }
    /// Words as they're spoken. The first call makes the note, the next ones add to it. Returns its id.
    func keep(_ words: String, id: UUID?, title: String? = nil) -> UUID? {
        let t = words.trimmingCharacters(in: .whitespacesAndNewlines); guard t.count > 2 else { return id }
        var n = items.first { $0.id == id } ?? VoiceNote(title: "", text: "", summary: [], todos: [])
        guard n.text != t else { return n.id }
        n.text = t; if n.summary.isEmpty { n.title = title ?? String((TextTools.sentences(t).first ?? L("Voice note")).prefix(60)) }
        put(n); return n.id
    }
    func delete(_ n: VoiceNote) { AppBin.keep(.voiceNote, title: n.title, item: n); items.removeAll { $0.id == n.id }; persist() }
    /// From Recently deleted.
    func restore(_ n: VoiceNote) { if !items.contains(where: { $0.id == n.id }) { items.append(n); items.sort { $0.date > $1.date }; persist() } }
}

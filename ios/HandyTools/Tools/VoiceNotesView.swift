import SwiftUI

/// Voice → Notes — talk, get a transcript as you go, and when you stop: a summary and the to-dos
/// pulled out. Notes are kept on the phone, searchable, shareable. No account, no upload.
struct VoiceNotesView: View {
    @EnvironmentObject var store: StoreManager
    @StateObject private var speech = SpeechStream()
    @ObservedObject private var notes = VoiceNoteStore.shared
    @State private var summary: [String] = []
    @State private var todos: [String] = []
    @State private var working = false
    @State private var showLanguages = false
    @State private var note: String?
    /// The note these words are kept in, from the first sentence on.
    @State private var keptID: UUID?
    @AppStorage("tenzy.voicenotes.sound") private var withSound = true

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
                Toggle(L("Keep the sound with the words"), isOn: $withSound).font(HandyFont.body).tint(HandyColor.accent).disabled(speech.running)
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

            SavedNotesList(kind: .voice)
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
            speech.keepsSound = withSound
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
        n.title = String(title); n.text = speech.transcript; n.lines = speech.lines; n.sound = speech.soundName; n.summary = summary; n.todos = todos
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
    private func keep() {
        // Nothing understood, but there is sound: the recording is kept all the same.
        if speech.transcript.isEmpty, !speech.running, !speech.closing, let s = speech.soundName, speech.recorded >= 3 {
            id = notes.keep(L("No words were heard. The sound is here."), id: id, title: L("Recording"), sound: s); return
        }
        let words = speech.transcript; if words.isEmpty { id = nil } else { id = notes.keep(words, id: id, title: title, lines: speech.lines, sound: speech.soundName) } }
    func body(content: Content) -> some View {
        content
            .onChange(of: speech.committed) { _, _ in keep() }
            .onChange(of: speech.running) { _, on in if !on { keep() } }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.didEnterBackgroundNotification)) { _ in keep() }
            .onDisappear {
                speech.stop(); keep()
                // The last words can arrive a moment after the stop.
                let s = speech, n = notes, was = id, name = title
                Task { @MainActor in try? await Task.sleep(for: .seconds(2)); if !s.transcript.isEmpty { _ = n.keep(s.transcript, id: was, title: name, lines: s.lines, sound: s.soundName) } }
            }
    }
}
extension View {
    func keepsWords(_ speech: SpeechStream, in notes: VoiceNoteStore, id: Binding<UUID?>, title: String? = nil) -> some View { modifier(KeepWords(speech: speech, notes: notes, id: id, title: title)) }
}

struct VoiceNote: Identifiable, Codable {
    enum Kind: String, Codable { case voice, meeting }
    var id = UUID(); var date = Date(); var title: String; var text: String; var summary: [String]; var todos: [String]
    /// With the moment each was said; nil in notes made before 24 Dec.
    var lines: [NoteLine]?
    /// The recording's file name in SoundKeeper.folder.
    var sound: String?
    var kind: Kind?
    var export: String {
        let words = lines.map { l in l.contains { $0.who != nil } || kind == .meeting ? NoteLine.script(l) : NoteLine.text(l) } ?? text
        return "\(title)\n\(date.formatted())\n\n\(words)" + (summary.isEmpty ? "" : "\n\n" + L("Summary") + ":\n" + summary.map { "• " + $0 }.joined(separator: "\n")) + (todos.isEmpty ? "" : "\n\n" + L("To-dos") + ":\n" + todos.map { "☐ " + $0 }.joined(separator: "\n"))
    }
    /// Every line, for a note from before the moments were kept too.
    var allLines: [NoteLine] { lines ?? text.components(separatedBy: "\n").filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.map { NoteLine(text: $0) } }
}

@MainActor final class VoiceNoteStore: ObservableObject {
    /// One list for every page: two copies would write over each other.
    static let shared = VoiceNoteStore()
    @Published var items: [VoiceNote] = VoiceNoteStore.load()
    nonisolated private static var url: URL { FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("voice-notes.json") }
    nonisolated private static func load() -> [VoiceNote] { (try? SafeList.decode([VoiceNote].self, from: Data(contentsOf: url))) ?? [] }
    private func persist() { try? JSONEncoder().encode(items).write(to: Self.url) }
    func add(_ n: VoiceNote) { items.insert(n, at: 0); persist() }
    /// The note in its place, or as a new one.
    func put(_ n: VoiceNote) { if let i = items.firstIndex(where: { $0.id == n.id }) { items[i] = n; persist() } else { add(n) } }
    /// Words as they're spoken. The first call makes the note, the next ones add to it. Returns its id.
    func keep(_ words: String, id: UUID?, title: String? = nil, lines: [NoteLine]? = nil, sound: String? = nil) -> UUID? {
        let t = words.trimmingCharacters(in: .whitespacesAndNewlines); guard t.count > 2 else { return id }
        var n = items.first { $0.id == id } ?? VoiceNote(title: "", text: "", summary: [], todos: [])
        guard n.text != t || n.sound != sound else { return n.id }
        n.text = t; n.lines = lines; n.sound = sound
        if n.summary.isEmpty { n.title = title ?? String((TextTools.sentences(t).first ?? L("Voice note")).prefix(60)) }
        put(n); return n.id
    }
    func delete(_ n: VoiceNote) { AppBin.keep(.voiceNote, title: n.title, item: n, files: n.sound.map { [SoundKeeper.url($0)] } ?? []); items.removeAll { $0.id == n.id }; persist() }
    /// How much room the kept sound takes.
    var soundBytes: Int64 { items.compactMap(\.sound).reduce(0) { $0 + (((try? FileManager.default.attributesOfItem(atPath: SoundKeeper.url($1).path))?[.size] as? Int64) ?? 0) } }
    /// All the sound goes to Recently deleted; every word stays.
    func clearSound() {
        for i in items.indices { if let s = items[i].sound { AppBin.keep(.voiceNote, title: items[i].title, item: items[i], files: [SoundKeeper.url(s)]); items[i].sound = nil } }
        persist()
    }
    /// From Recently deleted.
    func restore(_ n: VoiceNote) {
        let onDisk = Self.load(); if onDisk.count != items.count { items = onDisk }
        // Only its sound had been cleared: it goes back to its note.
        if let i = items.firstIndex(where: { $0.id == n.id }), items[i].sound == nil, n.sound != nil { items[i].sound = n.sound; persist(); return }
        if !items.contains(where: { $0.id == n.id }) { items.append(n); items.sort { $0.date > $1.date }; persist() }
    }
}

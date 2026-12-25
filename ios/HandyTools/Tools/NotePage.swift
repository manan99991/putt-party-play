import AVFoundation
import SwiftUI

/// Notes and meetings that were kept, newest first: search, open, delete.
struct SavedNotesList: View {
    /// nil: both kinds.
    var kind: VoiceNote.Kind?
    var most = Int.max
    @ObservedObject private var store = VoiceNoteStore.shared
    @State private var find = ""
    @State private var open: VoiceNote?
    @State private var all = false
    @State private var room: Int64 = 0

    private var mine: [VoiceNote] { store.items.filter { kind == nil || ($0.kind ?? .voice) == kind } }
    private var shown: [VoiceNote] {
        let f = find.trimmingCharacters(in: .whitespaces)
        let hits = mine.filter { n in f.isEmpty || n.text.localizedStandardContains(f) || n.title.localizedStandardContains(f) || n.summary.contains { $0.localizedStandardContains(f) } }
        return Array(hits.prefix(all || !f.isEmpty ? .max : min(most, 10)))
    }

    var body: some View {
        if !mine.isEmpty {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                HStack { Text(L(kind == .meeting ? "Past meetings" : kind == .voice ? "Saved notes" : "Latest notes")).font(HandyFont.bodyStrong); Spacer(); Text("\(mine.count)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                if mine.count > 2 { TextField(L("Search notes"), text: $find).padding(HandySpacing.s8).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 8, style: .continuous)).accessibilityIdentifier("notes-search") }
                ForEach(shown) { n in
                    HStack(spacing: HandySpacing.s8) {
                        Button { open = n } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                HStack(spacing: 6) {
                                    Image(systemName: n.kind == .meeting ? "person.2.wave.2.fill" : n.sound == nil ? "text.alignleft" : "waveform").foregroundStyle(HandyColor.accent)
                                    Text(n.title).font(HandyFont.bodyStrong).lineLimit(1)
                                }
                                Text(n.summary.isEmpty ? n.text : n.summary.joined(separator: " · ")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
                                Text(n.date.formatted(date: .abbreviated, time: .shortened)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                            }
                            .multilineTextAlignment(.leading).frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
                        }.buttonStyle(.plain).accessibilityIdentifier("note-open")
                        Button(role: .destructive) { store.delete(n) } label: { Image(systemName: "trash").frame(width: 36, height: 44).contentShape(Rectangle()) }
                            .buttonStyle(.plain).foregroundStyle(HandyColor.textSecondary).accessibilityLabel(L("Delete"))
                    }.cardStyle(padding: HandySpacing.s12)
                }
                if !all, find.isEmpty, mine.count > shown.count { Button(L("Show all")) { all = true }.textButton() }
                if room > 0 {
                    HStack(alignment: .firstTextBaseline) {
                        Text(LF("The sound stays on this phone and takes %@.", ByteCountFormatter.string(fromByteCount: room, countStyle: .file))).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                        Spacer(minLength: 4)
                        Button(L("Clear the sound")) { store.clearSound(); CopyToast.shared.notice(L("The words stay. The sound is in Recently deleted; its room is free after 30 days.")) }.textButton().accessibilityIdentifier("notes-clear-sound")
                    }
                }
                if !find.isEmpty, shown.isEmpty { Text(L("Not found in your notes.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            }
            .sheet(item: $open) { NotePage(note: $0) }
            .task(id: store.items.map(\.sound)) { room = store.soundBytes }
        }
    }
}

/// One kept note or meeting: hear it, find a word, tap a line to hear that moment, say who spoke, change the words, ask about it, send it.
struct NotePage: View {
    @State var note: VoiceNote
    @Environment(\.dismiss) private var dismiss
    @State private var editing = false
    @State private var draft = ""

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                    TextField(L("Title"), text: $note.title).font(HandyFont.cardTitle).accessibilityIdentifier("note-title")
                    Text(note.date.formatted(date: .complete, time: .shortened)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    if !note.summary.isEmpty { block("Summary", note.summary.map { "• " + $0 }) }
                    if !note.todos.isEmpty { block("To-dos", note.todos.map { "☐ " + $0 }) }
                    if editing {
                        TextEditor(text: $draft).font(HandyFont.body).frame(minHeight: 320).padding(HandySpacing.s8).scrollContentBackground(.hidden)
                            .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous)).accessibilityIdentifier("note-editor")
                        Button { let l = NoteLine.rejoined(note.allLines, draft); note.lines = l; note.text = NoteLine.text(l); editing = false } label: { Label(L("Keep these words"), systemImage: "checkmark").frame(maxWidth: .infinity) }.primaryButton()
                        Button(L("Leave it as it was")) { editing = false }.textButton()
                    } else {
                        NoteLinesView(lines: Binding(get: { note.allLines }, set: { note.lines = $0 }), sound: note.sound.map(SoundKeeper.url), names: note.kind == .meeting ? MeetingNotes.people(in: note.text) : [])
                        Button { draft = note.text; editing = true } label: { Label(L("Change the words"), systemImage: "pencil").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("note-edit")
                        AskTextCard(lines: note.allLines.map(\.text), hint: note.kind == .meeting ? "What was decided about the budget?" : "What did I say about Friday?")
                        ShareButton(item: note.export) { Label(L("Share the words"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.primaryButton()
                        if let s = note.sound { ShareSound(url: SoundKeeper.url(s), name: note.title) }
                    }
                }
                .padding(HandySpacing.gutter)
            }
            .scrollDismissesKeyboard(.interactively).background(Ground())
            .navigationTitle(L(note.kind == .meeting ? "Meeting" : "Voice note")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        }
        // Kept as it's changed: closing the page never loses a name or a word.
        .onChange(of: note.title) { _, _ in keep() }
        .onChange(of: note.lines) { _, _ in keep() }
        .onDisappear { if editing { let l = NoteLine.rejoined(note.allLines, draft); note.lines = l; note.text = NoteLine.text(l); keep() } }
    }
    private func keep() { if VoiceNoteStore.shared.items.contains(where: { $0.id == note.id }) { VoiceNoteStore.shared.put(note) } }
    private func block(_ title: String, _ lines: [String]) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(L(title)).font(HandyFont.bodyStrong)
            ForEach(lines, id: \.self) { Text($0).font(HandyFont.body).fixedSize(horizontal: false, vertical: true).textSelection(.enabled) }
        }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
    }
}

/// The recording as an ordinary file to send, made ready when the page opens.
struct ShareSound: View {
    let url: URL, name: String
    @State private var file: URL?
    var body: some View {
        Group {
            if let file { ShareButton(item: file) { Label(L("Share the sound") + (SoundKeeper.size(url.lastPathComponent).map { " · " + $0 } ?? ""), systemImage: "waveform").frame(maxWidth: .infinity) }.secondaryButton() }
        }
        .task(id: name) { file = await SoundKeeper.sendable(url, name: name) }
    }
}

/// Plays a note's recording and knows which line is being said.
@MainActor final class LinePlayer: ObservableObject {
    @Published private(set) var playing = false
    @Published private(set) var now = 0.0
    @Published private(set) var length = 0.0
    @Published var speed: Float = 1 { didSet { if playing { player?.rate = speed } } }
    private var player: AVPlayer?, watch: Any?, end: NSObjectProtocol?

    func load(_ url: URL) async {
        guard player == nil else { return }
        let asset = AVURLAsset(url: url, options: [AVURLAssetPreferPreciseDurationAndTimingKey: true])
        guard let d = try? await asset.load(.duration), d.seconds.isFinite, d.seconds > 0 else { return }
        length = d.seconds
        let item = AVPlayerItem(asset: asset); item.audioTimePitchAlgorithm = .timeDomain
        let p = AVPlayer(playerItem: item); player = p
        watch = p.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 4), queue: .main) { [weak self] t in MainActor.assumeIsolated { self?.now = t.seconds } }
        end = NotificationCenter.default.addObserver(forName: AVPlayerItem.didPlayToEndTimeNotification, object: item, queue: .main) { [weak self] _ in MainActor.assumeIsolated { self?.playing = false; self?.player?.seek(to: .zero) } }
    }
    func toggle() { playing ? pause() : play() }
    func pause() { player?.pause(); playing = false }
    func play(from t: Double? = nil) {
        guard let player else { return }
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio); try? AVAudioSession.sharedInstance().setActive(true)
        if let t { now = t; player.seek(to: CMTime(seconds: max(0, t), preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero) }
        player.rate = speed; playing = true
    }
    func jump(_ s: Double) { let t = min(max(0, now + s), max(0, length - 0.2)); now = t; player?.seek(to: CMTime(seconds: t, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero) }
    func close() { pause(); if let watch { player?.removeTimeObserver(watch) }; watch = nil; if let end { NotificationCenter.default.removeObserver(end) }; end = nil; player = nil }
}

/// The lines of a note or a meeting with their moments: tap one to hear it, find a word, put a name to who spoke.
struct NoteLinesView: View {
    @Binding var lines: [NoteLine]
    let sound: URL?
    /// Names heard in it, offered for "Who?".
    var names: [String] = []
    @StateObject private var player = LinePlayer()
    @State private var find = ""
    @State private var naming: Int?
    @State private var typed = ""

    private var people: [String] { var out: [String] = []; for n in lines.compactMap(\.who) + names where !out.contains(n) { out.append(n) }; return Array(out.prefix(8)) }

    var body: some View {
        let hits = NoteLine.matching(lines, find), current = player.length > 0 && player.now > 0 ? NoteLine.playing(lines, at: player.now) : nil
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if player.length > 0 { bar }
            if lines.count > 3 {
                HStack {
                    TextField(L("Find a word"), text: $find).accessibilityIdentifier("note-find")
                    if !find.isEmpty { Text("\(hits.count)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary); Button { find = "" } label: { Image(systemName: "xmark.circle.fill") }.buttonStyle(.plain).accessibilityLabel(L("Clear")) }
                }.padding(HandySpacing.s8).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            }
            if !find.isEmpty, hits.isEmpty { Text(L("That word isn't in it.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            LazyVStack(alignment: .leading, spacing: HandySpacing.s8) {
                ForEach(hits, id: \.self) { i in row(i, now: i == current) }
            }
        }
        .task(id: sound) { if let sound { await player.load(sound) } }
        .onDisappear { player.close() }
        .alert(L("Who said this?"), isPresented: Binding(get: { naming != nil }, set: { if !$0 { naming = nil } })) {
            TextField(L("Name"), text: $typed)
            Button(L("Keep")) { if let i = naming { name(i, typed) } }
            Button(L("Cancel"), role: .cancel) {}
        }
    }

    private func name(_ i: Int, _ who: String?) {
        guard lines.indices.contains(i) else { return }
        let w = who?.trimmingCharacters(in: .whitespaces); lines[i].who = w?.isEmpty == false ? w : nil; HandyHaptics.light()
    }

    private func row(_ i: Int, now: Bool) -> some View {
        let l = lines[i]
        return VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 8) {
                if let at = l.at, player.length > 0 {
                    Button { player.play(from: at) } label: { Label(RecordingClock.text(at), systemImage: now && player.playing ? "speaker.wave.2.fill" : "play.fill").font(HandyFont.micro).monospacedDigit().frame(minHeight: 32).contentShape(Rectangle()) }
                        .buttonStyle(.plain).foregroundStyle(HandyColor.accent).accessibilityIdentifier("line-play-\(i)")
                } else if let at = l.at { Text(RecordingClock.text(at)).font(HandyFont.micro).monospacedDigit().foregroundStyle(HandyColor.textSecondary) }
                Menu {
                    ForEach(people, id: \.self) { p in Button(p) { name(i, p) } }
                    Button { typed = l.who ?? ""; naming = i } label: { Label(L("Type a name"), systemImage: "pencil") }
                    if l.who != nil { Button(L("No name")) { name(i, nil) } }
                } label: { Text(l.who ?? L("Who?")).font(HandyFont.micro.weight(l.who == nil ? .regular : .bold)).foregroundStyle(l.who == nil ? HandyColor.textSecondary : HandyColor.textPrimary).frame(minHeight: 32).contentShape(Rectangle()) }
                    .accessibilityIdentifier("line-who-\(i)")
                Spacer(minLength: 0)
            }
            Text(l.text).font(HandyFont.body).frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true).textSelection(.enabled)
        }
        .padding(8).background(now ? HandyColor.accentSoft : .clear, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    private var bar: some View {
        VStack(spacing: 6) {
            HStack(spacing: HandySpacing.s16) {
                Button { player.jump(-10) } label: { Image(systemName: "gobackward.10") }.accessibilityLabel(L("Back 10 seconds"))
                Button { player.toggle() } label: { Image(systemName: player.playing ? "pause.circle.fill" : "play.circle.fill").font(.system(size: 38)) }.accessibilityLabel(L(player.playing ? "Pause" : "Play")).accessibilityIdentifier("note-play")
                Button { player.jump(10) } label: { Image(systemName: "goforward.10") }.accessibilityLabel(L("Forward 10 seconds"))
                Spacer()
                Text(RecordingClock.text(player.now) + " / " + RecordingClock.text(player.length)).font(HandyFont.caption).monospacedDigit().foregroundStyle(HandyColor.textSecondary)
            }.buttonStyle(.plain).foregroundStyle(HandyColor.accent).font(.system(size: 22))
            HandyFlow(spacing: 6) { ForEach([Float(1), 1.5, 2], id: \.self) { s in HChip(text: s == 1 ? "1×" : s == 2 ? "2×" : "1.5×", selected: player.speed == s) { player.speed = s } } }
        }.cardStyle(padding: HandySpacing.s12)
    }
}

/// "Ask about it": the answer always comes with the lines it was read from.
struct AskTextCard: View {
    let lines: [String]
    let hint: String
    @State private var question = ""
    @State private var answer: AskText.Answer?
    @State private var busy = false
    @State private var job: Task<Void, Never>?

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Ask about it")).font(HandyFont.bodyStrong)
            HStack(spacing: HandySpacing.s8) {
                TextField(L(hint), text: $question).submitLabel(.search).onSubmit(ask).padding(HandySpacing.s8)
                    .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 8, style: .continuous)).accessibilityIdentifier("ask-field")
                Button(action: ask) { if busy { BusySpinner() } else { Image(systemName: "arrow.up").accessibilityLabel(L("Ask")) } }.compactButton()
                    .disabled(question.trimmingCharacters(in: .whitespaces).isEmpty || busy).accessibilityIdentifier("ask-go")
            }
            if let a = answer {
                if a.lines.isEmpty { Text(L("I didn't find that in here.")).font(HandyFont.body).accessibilityIdentifier("ask-none") } else {
                    if let w = a.words { Text(w).font(HandyFont.bodyStrong).fixedSize(horizontal: false, vertical: true).textSelection(.enabled) }
                    Text(L("It says:")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    ForEach(a.lines, id: \.self) { i in if lines.indices.contains(i) { Text("“\(lines[i])”").font(HandyFont.body).fixedSize(horizontal: false, vertical: true).textSelection(.enabled) } }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
        .onDisappear { job?.cancel() }
    }
    private func ask() {
        let q = question.trimmingCharacters(in: .whitespaces); guard !q.isEmpty else { return }
        busy = true; job?.cancel()
        job = Task { let a = await AskText.answer(q, in: lines); guard !Task.isCancelled else { return }; answer = a; busy = false }
    }
}

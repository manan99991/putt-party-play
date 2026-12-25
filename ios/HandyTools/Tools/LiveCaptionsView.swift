import SwiftUI

/// Live Captions — real-time captions of the room, in big text, for as long as you need, in any of
/// the languages the phone can recognise on-device. Type a reply and the phone speaks it. Save the
/// transcript. Built for deaf and hard-of-hearing conversations, lectures and noisy calls.
struct LiveCaptionsView: View {
    @StateObject private var speech = SpeechStream()
    @StateObject private var speaker = Speaker()
    @ObservedObject private var notes = VoiceNoteStore.shared
    @State private var keptID: UUID?
    @AppStorage("captions.size") private var fontSize = 28.0
    @State private var reply = ""
    @State private var showLanguages = false

    var body: some View {
        ToolPage(title: "Live Captions", subtitle: "Real-time captions of what's being said — private, on-device, as long as you need.") {
            HowTo("livecaptions", [
                "Pick the language, then tap Start — captions appear as people speak.",
                "Everything is transcribed on your phone; nothing is uploaded.",
                "Tap Stop to end; changing the language starts a fresh session.",
            ])
            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: HandySpacing.s8) {
                        ForEach(Array(speech.committed.enumerated()), id: \.offset) { _, line in
                            Text(line).font(.nunito(size: fontSize, weight: .medium)).foregroundStyle(HandyColor.textPrimary).frame(maxWidth: .infinity, alignment: .leading)
                        }
                        if !speech.live.isEmpty { Text(speech.live).font(.nunito(size: fontSize, weight: .medium)).foregroundStyle(HandyColor.accent).frame(maxWidth: .infinity, alignment: .leading) }
                        if speech.committed.isEmpty && speech.live.isEmpty {
                            Text(L(speech.running ? "Listening…" : "Tap Start and captions appear here.")).font(.nunito(size: fontSize * 0.8)).foregroundStyle(HandyColor.textSecondary)
                        }
                        Color.clear.frame(height: 1).id("end")
                    }.padding(HandySpacing.s12)
                }
                .frame(height: 330)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(speech.running ? HandyColor.accent : HandyColor.border, lineWidth: speech.running ? 2 : 1))
                .onChange(of: speech.live) { _, _ in withAnimation { proxy.scrollTo("end") } }
                .onChange(of: speech.committed.count) { _, _ in withAnimation { proxy.scrollTo("end") } }
            }

            HStack(spacing: HandySpacing.s8) {
                Button { speech.running ? speech.stop() : speech.start() } label: {
                    Label(L(speech.running ? "Stop" : "Start captions"), systemImage: speech.running ? "stop.fill" : "captions.bubble.fill").frame(maxWidth: .infinity)
                }.primaryButton()
                Button { showLanguages = true } label: { Text(speech.locale.localizedString(forLanguageCode: speech.locale.language.languageCode?.identifier ?? "en") ?? "Language").lineLimit(1) }.compactButton()
                Menu {
                    Button { fontSize = 22 } label: { Text(L("Normal")) }; Button { fontSize = 28 } label: { Text(L("Large")) }; Button { fontSize = 38 } label: { Text(L("Huge")) }
                } label: { Image(systemName: "textformat.size").frame(width: 36, height: 36) }.compactButton().accessibilityLabel(L("Text size"))
            }

            HStack(spacing: HandySpacing.s8) {
                TextField(L("Type a reply — the phone will say it"), text: $reply)
                    .padding(HandySpacing.s12)
                    .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                    .submitLabel(.send).onSubmit { say() }
                Button { say() } label: { Image(systemName: "speaker.wave.2.fill").frame(width: 36, height: 36) }.compactButton().disabled(reply.trimmingCharacters(in: .whitespaces).isEmpty).accessibilityLabel(L("Speak reply"))
            }

            HStack(spacing: HandySpacing.s8) {
                Button { Copier.copy(speech.transcript) } label: { Label(L("Copy"), systemImage: "doc.on.doc") }.compactButton().disabled(speech.transcript.isEmpty)
                ShareButton(item: speech.transcript) { Label(L("Save transcript"), systemImage: "square.and.arrow.up") }.compactButton().disabled(speech.transcript.isEmpty)
                Button(role: .destructive) { speech.clear() } label: { Label(L("Clear"), systemImage: "trash") }.compactButton().disabled(speech.transcript.isEmpty)
                Spacer()
            }
            if let e = speech.errorText { LimitNote(e) }
            Text(L(speech.onDevice ? "Recognised on your phone — nothing is uploaded. Works offline." : "This phone can't write out that language by itself. Pick another one."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }
        .keepsWords(speech, in: notes, id: $keptID, title: L("Live Captions") + ", " + Date().formatted(date: .abbreviated, time: .shortened))
        .onDisappear { speaker.stop() }
        .sheet(isPresented: $showLanguages) { LanguagePicker(selected: $speech.locale) }
    }

    private func say() {
        let t = reply.trimmingCharacters(in: .whitespaces); guard !t.isEmpty else { return }
        speaker.say(t); reply = ""
    }
}

/// Picks a recognition language from what the phone supports.
struct LanguagePicker: View {
    @Binding var selected: Locale
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @State private var choices: [SpokenLanguages.Choice]?
    var body: some View {
        NavigationStack {
            List {
                if let choices {
                    if choices.isEmpty { Text(L("This phone can't write out speech by itself, and Tenzy never sends a recording away.")).foregroundStyle(HandyColor.textSecondary) }
                    ForEach(choices.filter { query.isEmpty || $0.name.localizedCaseInsensitiveContains(query) }) { c in
                        Button { selected = Locale(identifier: c.id); dismiss() } label: {
                            HStack { Text(c.name); Spacer(); if c.id == SpokenLanguages.plain(selected.identifier) { Image(systemName: "checkmark").foregroundStyle(HandyColor.accent) } }
                        }.foregroundStyle(HandyColor.textPrimary)
                    }
                } else { BusySpinner() }
            }
            .task { choices = await SpokenLanguages.all() }
            .searchable(text: $query)
            .navigationTitle(L("Language")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        }
    }
}

/// The spoken language for a recording: "Work it out" (tries the person's own languages), or any the phone can write out.
struct SpokenLanguageMenu: View {
    @Binding var id: String
    @State private var choices: [SpokenLanguages.Choice] = []
    var body: some View {
        Picker(L("Spoken language"), selection: $id) {
            Text(L("Work it out for me")).tag("auto")
            ForEach(choices) { Text($0.name).tag($0.id) }
            // A tool saved with a language this phone doesn't have still shows its choice.
            if id != "auto", !choices.contains(where: { $0.id == id }) { Text(SpokenLanguages.name(Locale(identifier: id))).tag(id) }
        }
        .pickerStyle(.menu).font(HandyFont.caption).accessibilityIdentifier("spoken-language")
        .task { choices = await SpokenLanguages.all() }
    }
}

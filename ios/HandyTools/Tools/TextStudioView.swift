import SwiftUI

/// Text Studio — one box for everything you do to words before sending them: fix, rewrite in a
/// tone, shorten, expand, bullet, summarize, or draft a reply. Results chain back into the box.
/// On-device Apple Intelligence when the phone has it; real spelling/summary engines when it doesn't.
struct TextStudioView: View {
    @EnvironmentObject var store: StoreManager
    enum Action: Int, CaseIterable { case fix, rewrite, shorten, expand, bullets, summarize, reply, subject
        var title: String { L(["Fix", "Rewrite", "Shorten", "Expand", "Bullets", "Summarize", "Reply", "Subject line"][rawValue]) }
        var icon: String { ["checkmark", "arrow.triangle.2.circlepath", "arrow.down.right.and.arrow.up.left", "arrow.up.left.and.arrow.down.right", "list.bullet", "text.alignleft", "arrowshape.turn.up.left", "envelope"][rawValue] }
        var needsAI: Bool { [.rewrite, .expand, .reply, .subject].contains(self) } }
    private let tones = ["Clearer", "Friendlier", "More formal", "More casual", "Confident", "Apologetic", "Neutral"]

    @State private var text = ""
    @State private var output = ""
    @State private var note = ""
    @State private var action: Action = .fix
    @State private var tone = "Clearer"
    /// What the reply says (11 Dec, Manan's iPhone: "can you send the report by Friday?" always came back "yes"). Empty: the
    /// reply decides from the message.
    @State private var answer = ""
    private let answers = ["Yes", "Yes, but later", "No, sorry", "Ask for details", "Thank them"]
    @State private var working = false
    @State private var errorText: String?
    @FocusState private var focused: Bool
    /// The finished text, still here after Back while the app is open: it was gone, and the words that made it too.
    private static var last: (text: String, output: String, note: String)?

    private var overQuota: Bool { !Usage.hasRoom("ai", limit: Limits.freeAiPerDay) }
    private var stats: TextTools.Stats { TextTools.stats(text) }
    // Kept out of the view body so the type-checker has nothing heavy to do there.
    private var draftTrimmed: String { text.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var draftActive: Bool { !draftTrimmed.isEmpty && output.isEmpty }
    private var draftSummary: String { String(draftTrimmed.prefix(80)) }

    private let sampleText = "teh meeting is tomorow at 3 , i think we shoud prepare the slides before then. also remember to send the invoice by friday."
    var body: some View {
        ToolPage(title: "Text Studio", subtitle: "Fix, rewrite, shorten, bullet, summarize, or draft a reply — then send it on.", working: working) {
            HowTo("textstudio", [
                "Paste your text and pick an action — Fix, Shorten, Bullets, Summarize or Rewrite.",
                "Fix, Shorten, Bullets and Summarize work on every phone; Rewrite and Reply use Apple Intelligence.",
                "Run it, then copy or share the result.",
            ])
            VStack(spacing: HandySpacing.s8) {
                TextEditor(text: $text).focused($focused)
                    .frame(minHeight: 150, maxHeight: 260).padding(HandySpacing.s8).scrollContentBackground(.hidden)
                    .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(focused ? HandyColor.accent : HandyColor.border, lineWidth: 1))
                    .overlay(alignment: .topLeading) { if text.isEmpty { Text(L("Type or paste your text, email, or the message you're replying to…")).foregroundStyle(HandyColor.textSecondary).padding(HandySpacing.s12).allowsHitTesting(false) } }
                HStack {
                    PasteTextButton { text = $0 }
                    if !text.isEmpty { Button(L("Clear")) { text = ""; output = "" }.textButton() }
                    Spacer()
                    if !text.isEmpty { Text(L("\(stats.words) words · \(stats.readingSeconds)s read · grade \(String(format: "%.0f", stats.grade))")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
                }
            }

            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(Action.allCases, id: \.rawValue) { a in HChip(text: a.title, selected: action == a) { action = a } }
            }
            if action == .reply {
                Text(L("Your answer")).font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary)
                HandyFlow(spacing: HandySpacing.s8) {
                    ForEach(answers, id: \.self) { a in HChip(text: a, selected: answer == a) { answer = answer == a ? "" : a } }
                }
                Text(L("Tone")).font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary)
            }
            if action == .rewrite || action == .reply {
                HandyFlow(spacing: HandySpacing.s8) {
                    ForEach(tones, id: \.self) { t in HChip(text: t, selected: tone == t) { tone = t } }
                }
            }
            if action.needsAI && !AIEngine.isAvailable {
                LimitNote("\(action.title) needs Apple Intelligence (iPhone 15 Pro or newer). Fix, Shorten, Bullets and Summarize work on every phone.")
            } else {
                if !store.isPremium && (action.needsAI || AIEngine.isAvailable) { QuotaChip(name: "ai", limit: Limits.freeAiPerDay).environmentObject(store) }
                if overQuota && action.needsAI { LimitReachedBanner(message: "You've used today's \(Limits.freeAiPerDay) free AI actions.") }
                Button { run() } label: { HStack { if working { BusySpinner().tint(.white) }; Label(working ? "Working…" : label, systemImage: action.icon) }.frame(maxWidth: .infinity) }
                    .primaryButton().disabled(working || text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || (overQuota && action.needsAI))
            }
            if let errorText { SayText(errorText).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }

            if !output.isEmpty {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    Text(output).font(HandyFont.body).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
                    if !note.isEmpty { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                    HStack(spacing: HandySpacing.s8) {
                        Button { Copier.copy(output); ClipStore.add(output) } label: { Label(L("Copy"), systemImage: "doc.on.doc").frame(maxWidth: .infinity) }.primaryButton()
                        ShareButton(item: output) { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
                    }
                    SummaryActions(title: L("Text Studio"), text: output)
                    Button { text = output; output = ""; note = "" } label: { Label(L("Keep working on this version"), systemImage: "arrow.uturn.down") }.textButton()
                }.cardStyle()
            }
        }
        .onAppear {
            if Launch.sample, text.isEmpty { text = sampleText }
            else if text.isEmpty, output.isEmpty, let l = Self.last { text = l.text; output = l.output; note = l.note }
            else if text.isEmpty, output.isEmpty { text = ToolDraft.shared.text(for: "textstudio") }   // pick up where you left off
        }
        .handoff("textstudio") { p in
            if case .text(let t) = p { text = t; output = ""; note = "" }
            else if let img = ToolHandoff.image(p) { output = ""; note = ""; Task { text = await AIEngine.recognizeText(img) } }
        }
        .onDisappear { Self.last = output.isEmpty ? nil : (text, output, note) }
        // Abandoned-tool nudge: a draft while there's text with no result yet; cleared once there's a result or it's emptied.
        .toolDraft(id: "textstudio", active: draftActive, summary: draftSummary, text: text)
    }

    private var label: String {
        switch action {
        case .fix: return "Fix spelling & grammar"
        case .rewrite: return "Rewrite — \(tone.lowercased())"
        case .shorten: return "Make it shorter"
        case .expand: return "Expand it"
        case .bullets: return "Turn into bullet points"
        case .summarize: return "Summarize this"
        case .reply: return "Draft a \(tone.lowercased()) reply"
        case .subject: return "Suggest subject lines"
        }
    }

    private func run() {
        focused = false; working = true; errorText = nil; output = ""; note = ""
        let input = text, a = action, t = tone
        Task { @MainActor in
            defer { working = false }
            if AIEngine.isAvailable {
                guard Usage.hasRoom("ai", limit: Limits.freeAiPerDay) else { if a.needsAI { errorText = "Out of free AI actions for today." ; return }; fallback(input, a); return }
                do { output = try await AIEngine.run(instructions: instructions(a, t), prompt: input, cloud: true).trimmingCharacters(in: .whitespacesAndNewlines); _ = Usage.use("ai", limit: Limits.freeAiPerDay); HandyHaptics.success(); return }
                catch {
                    // Only Apple Intelligence can do these; the phone has it, so "needs Apple Intelligence" would be wrong.
                    if a.needsAI { errorText = "Apple Intelligence couldn't do that just now. Your text is kept, so try again, or try a shorter piece."; return }
                    fallback(input, a, busy: true); return
                }
            }
            fallback(input, a)
        }
    }

    private func fallback(_ input: String, _ a: Action, busy: Bool = false) {
        let made = Self.builtIn(input, a)
        output = made?.text ?? ""
        if let made { note = [busy ? L("Apple Intelligence was busy, so Tenzy did this one itself.") : "", made.note].filter { !$0.isEmpty }.joined(separator: " ") } else { errorText = String(format: L("%@ needs Apple Intelligence on this phone."), a.title) }
        if !output.isEmpty { HandyHaptics.success() }
    }
    /// What every phone can do by itself; nil for the ones only Apple Intelligence can.
    static func builtIn(_ input: String, _ a: Action) -> (text: String, note: String)? {
        switch a {
        case .fix:
            let r = TextTools.fixSpelling(input, language: NLLanguageGuess.documentLanguage(input))
            return (r.text, r.fixes == 0 ? L("No misspellings found; tidied spacing and capitals.") : String(format: L(r.fixes == 1 ? "Fixed %d misspelling and tidied spacing and capitals." : "Fixed %d misspellings and tidied spacing and capitals."), r.fixes))
        case .shorten:
            let kept = TextTools.shorten(input)
            // Too short to choose from: kept as it is, never an empty box.
            return kept.isEmpty || kept.count == TextTools.sentences(input).count ? (input, L("It's already short.")) : (kept.joined(separator: " "), String(format: L(kept.count == 1 ? "Kept the %d most informative sentence." : "Kept the %d most informative sentences."), kept.count))
        case .bullets: return (TextTools.bullets(input), "")
        case .summarize:
            let kept = TextTools.summarize(input, sentences: 3)
            return kept.isEmpty ? (input, L("It's already short.")) : (kept.map { "• " + $0 }.joined(separator: "\n"), L("Key sentences, picked by what the text talks about most."))
        case .rewrite, .expand, .reply, .subject: return nil
        }
    }

    private func instructions(_ a: Action, _ t: String) -> String {
        switch a {
        case .fix: return "Correct spelling, grammar and punctuation. Keep the author's words, tone and formatting. Return only the corrected text."
        case .rewrite: return "Rewrite the text to be \(t.lowercased()) while keeping its meaning and the author's voice. Return only the rewritten text."
        case .shorten: return "Cut the text to about half its length without losing any fact, name, number or request. Return only the shorter text."
        case .expand: return "Expand the text into a fuller, well-structured version with natural transitions — no filler, no invented facts. Return only the text."
        case .bullets: return "Turn the text into concise bullet points, one idea each, in the original order. Return only the bullets."
        case .summarize: return "Summarize in 3–5 tight bullet points: key facts, decisions, dates and action items. No preamble."
        case .reply:
            let say: String = [
                "Yes": " The answer is yes: agree to what was asked.",
                "Yes, but later": " The answer is yes, but it will take longer than asked: agree, say it needs a little more time and offer a realistic new time without inventing a specific date.",
                "No, sorry": " The answer is a polite no: decline kindly, briefly say it isn't possible, and offer an alternative only in general terms.",
                "Ask for details": " Don't commit yet: ask the one or two questions needed to answer well.",
                "Thank them": " Simply thank them warmly for the message.",
            ][answer] ?? ""
            return "The user pastes a message they received. Draft a \(t.lowercased()) reply they could send as-is: matches the sender's formality, answers every question asked, under 120 words unless the message demands more.\(say) Return only the reply."
        case .subject: return "Suggest 5 subject lines for this email, each under 8 words, from most to least formal. One per line, no numbering."
        }
    }
}

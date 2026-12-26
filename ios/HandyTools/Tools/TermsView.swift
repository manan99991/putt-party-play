import SwiftUI
import PhotosUI

/// What Am I Agreeing To?: paste, share, screenshot or link a terms page, privacy policy or "we've updated our terms"
/// email, and get three plain cards — what it is, what you're agreeing to, what it means for you — plus what changed
/// since you last checked that company. Never legal advice.
struct TermsView: View {
    @State private var text = ""
    @State private var link = ""
    @State private var picks: [PhotosPickerItem] = []
    @State private var busy = false
    @State private var stage = ""
    /// The words as they were read off a picture or a PDF.
    @State private var fromPaper = ""
    @State private var result: TermsExplainer.Explanation?
    @State private var note: String?
    /// Everything that was read, the linked page too.
    @State private var read = ""
    @FocusState private var typing: Bool

    var body: some View {
        ToolPage(title: "What Am I Agreeing To?", subtitle: "Terms, privacy policies and update emails, in plain words", working: busy) {
            HowTo("terms", [
                "Share the email or page to Tenzy, paste it, pick a screenshot, or give the link.",
                "See what it is, what you're agreeing to, and what it means for you.",
                "Check again when the next update comes: Tenzy shows only what changed.",
            ])
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                TextField(L("Paste the email or terms here"), text: $text, axis: .vertical).lineLimit(4...10).focused($typing)
                    .padding(10).background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
                    .accessibilityIdentifier("terms-text")
                HStack(spacing: HandySpacing.s8) {
                    TextField(L("…or the link to the terms"), text: $link).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                        .padding(10).background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
                    if UIPasteboard.general.hasStrings || UIPasteboard.general.hasURLs {
                        Button(L("Paste")) { paste() }.compactButton()
                    }
                }
                HStack(spacing: HandySpacing.s8) {
                    Button { explain() } label: { Label(L("Explain it"), systemImage: "text.magnifyingglass").frame(maxWidth: .infinity) }
                        .primaryButton().disabled(busy || (text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && link.isEmpty))
                        .accessibilityIdentifier("terms-explain")
                    TenzyPhotosPicker(selection: $picks, maxSelectionCount: 10, matching: .images) {
                        Label(L("Screenshots"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
                    }.secondaryButton().disabled(busy)
                }
                // A paper letter or a PDF of the terms works too (13 Dec: every reading tool takes the camera and Files).
                PictureIn(title: "Screenshots", id: "terms", maxCount: 10, pickToo: false) { readImages($0) }.disabled(busy)
                PickUpTo(10)
            }
            if busy { HStack(spacing: 8) { BusySpinner(); Text(L(stage)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }
            if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.danger).fixedSize(horizontal: false, vertical: true) }
            if let r = result, !busy { cards(r) }
            Text(L("This explains the text in everyday words. It isn't legal advice. For questions about your rights, ask a lawyer or the company."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        .asksBeforeLeaving(result != nil)
        .onChange(of: text) { _, t in if t.isEmpty { fromPaper = "" } }
        .onChange(of: picks) { _, items in if !items.isEmpty { readShots(items) } }
        .handoff("terms") { p in
            if case .text(let t) = p {
                if t.trimmingCharacters(in: .whitespacesAndNewlines).hasPrefix("http"), !t.contains(" ") { link = t } else { text = t }
                explain()
            } else if let img = ToolHandoff.image(p) {
                Task { busy = true; stage = "Reading the screenshot…"; text = await AIEngine.recognizeText(img); fromPaper = text; explain() }
            }
        }
    }

    // MARK: the three cards

    @ViewBuilder private func cards(_ r: TermsExplainer.Explanation) -> some View {
        if let c = r.changedSinceLast {
            Label(c.added + c.removed == 0 ? L("Nothing changed since you last checked.")
                  : "\(c.added) " + L("new or changed parts since you last checked") + (c.removed > 0 ? ", \(c.removed) " + L("removed") : ""),
                  systemImage: "clock.arrow.circlepath").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
        }
        card(L("In plain words"), icon: "text.bubble", color: HandyColor.accent) {
            Text(r.whatItIs).font(HandyFont.body).fixedSize(horizontal: false, vertical: true)
        }
        if !r.agreeing.isEmpty {
            card(L(r.noticeOnly ? "What this email says" : "What you're agreeing to"), icon: "checklist", color: Color(hex: 0xF59E0B)) {
                ForEach(Array(r.agreeing.enumerated()), id: \.offset) { _, a in bullet(L(a)) }
            }
        }
        if !r.forYou.isEmpty || !r.actions.isEmpty {
            card(L("What it means for you"), icon: "person.fill.questionmark", color: Color(hex: 0x0EA5E9)) {
                ForEach(Array(r.forYou.enumerated()), id: \.offset) { _, a in bullet(L(a)) }
                if !r.actions.isEmpty {
                    Text(L("What you can do")).font(HandyFont.bodyStrong).padding(.top, 4)
                    ForEach(Array(r.actions.enumerated()), id: \.offset) { _, a in bullet("→ " + L(a)) }
                }
            }
        }
        if !r.flags.isEmpty {
            DisclosureGroup(L("Where it says so")) {
                VStack(alignment: .leading, spacing: 8) {
                    ForEach(r.flags) { f in
                        VStack(alignment: .leading, spacing: 2) {
                            Text((f.watch ? "⚠️ " : "ℹ️ ") + L(f.title)).font(HandyFont.caption.weight(.semibold))
                            Text("“" + f.quote + "”").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).italic()
                        }
                    }
                }.padding(.top, 6)
            }.font(HandyFont.bodyStrong).cardStyle(padding: HandySpacing.s12)
        }
        if !r.noticeOnly { AskTextCard(lines: TermsExplainer.sentences(read), hint: "Can I cancel at any time?"); TermsLetterCard(result: r, terms: read) }
        if r.noticeOnly {
            Text(L("Tip: in the email, tap the link to the terms, then Share › Tenzy. That page has what you're actually agreeing to."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        ShareButton(item: summary(r)) { Label(L("Share this summary"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
        Text(L(r.byAI ? (AIEngine.cloudOn ? "Written by Apple Intelligence from the text you gave." : "Written by the AI on your phone from the text you gave.") : "Found by Tenzy's checks on your phone."))
            .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        if r.byAI, r.partly {
            Text(L("This is a long one: the summary is written from its opening and the clauses Tenzy flagged. The checks read all of it."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("terms-partly")
        }
    }

    private func card(_ title: String, icon: String, color: Color, @ViewBuilder _ content: () -> some View) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(title, systemImage: icon).font(HandyFont.bodyStrong).foregroundStyle(color)
            content()
        }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
    }

    private func bullet(_ s: String) -> some View {
        HStack(alignment: .top, spacing: 6) { Text("•"); Text(s).fixedSize(horizontal: false, vertical: true) }.font(HandyFont.body)
    }

    private func summary(_ r: TermsExplainer.Explanation) -> String {
        var s = (r.company.map { $0 + " — " } ?? "") + L("What Am I Agreeing To?") + "\n\n" + r.whatItIs + "\n"
        if !r.agreeing.isEmpty { s += "\n" + r.agreeing.map { "• " + $0 }.joined(separator: "\n") + "\n" }
        if !r.forYou.isEmpty { s += "\n" + r.forYou.map { "• " + $0 }.joined(separator: "\n") + "\n" }
        return s + "\n" + L("Not legal advice. Explained by Tenzy.")
    }

    // MARK: getting the text

    private func paste() {
        if let u = UIPasteboard.general.url { link = u.absoluteString; return }
        if let s = UIPasteboard.general.string {
            if s.hasPrefix("http"), !s.contains(" ") { link = s } else { text = s }
        }
    }

    private func readShots(_ items: [PhotosPickerItem]) {
        Task {
            var imgs: [UIImage] = []
            for it in items { if let d = await it.loadData(), let img = BigPhoto.open(d, limit: BigPhoto.many) { imgs.append(img) } }
            picks = []
            readImages(imgs)
        }
    }

    private func readImages(_ imgs: [UIImage]) {
        busy = true; stage = "Reading the screenshots…"
        Task {
            var all = ""
            for img in imgs { all += await AIEngine.recognizeText(img) + "\n" }
            text = all.trimmingCharacters(in: .whitespacesAndNewlines); fromPaper = text
            if text.isEmpty { busy = false; note = "No words found in those screenshots. Try a sharper one." } else { explain() }
        }
    }

    private func explain() {
        typing = false; note = nil; busy = true
        let given = text, rawLink = link
        Task {
            var body = given
            // A link (typed, or the only one inside a short notice email): read that page too, since that's where the terms are.
            let fromText = TermsExplainer.isJustANotice(given) ? ChainText.pageLink(in: given) : nil
            if let l = (rawLink.isEmpty ? fromText : ChainText.pageLink(in: rawLink)), let url = URL(string: l.replacingOccurrences(of: "http://", with: "https://")) {
                stage = "Opening the terms page…"
                if let html = await ChainExtras.fetch(url) {
                    let words = ChainText.article(html: html)
                    if !words.isEmpty { body = given.isEmpty ? words : given + "\n\n" + words }
                } else if given.isEmpty { busy = false; note = "Couldn't open that link. Check the connection, or open the page and share it to Tenzy."; return }
            }
            guard !body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                busy = false; note = "That page has no words Tenzy can read. Copy the terms and paste them here."; return
            }
            stage = "Reading it for you…"
            let who = TermsExplainer.company(in: body)
            let previous = who.flatMap { TermsExplainer.saved($0)?.text }
            // Read off a photo, a scan or a PDF: it stays on the phone, like every paper.
            let r = await TermsExplainer.explain(body, previous: previous, cloud: fromPaper.isEmpty)
            if let who { TermsExplainer.save(body, company: who) }
            read = body; result = r
            busy = false
        }
    }
}

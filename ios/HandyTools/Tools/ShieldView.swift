import SwiftUI
import PhotosUI
import Photos

/// Message Shield — paste a text, email or DM (or a screenshot of one) and see, line by line, why it
/// is or isn't a scam: the pressure tactics, the payment rail, the look-alike link. Teaches the
/// pattern so the next one gets caught without the app. Nothing is uploaded.
struct ShieldView: View {
    @State private var text = ""
    @State private var report: ScamAnalyzer.Report?
    @State private var picks: [PhotosPickerItem] = []
    @State private var busy = false
    @State private var errorText: String?
    @State private var checked = ""   // the text the shown verdict is about

    var body: some View {
        ToolPage(title: "Scam Check", subtitle: "Paste a message or drop in a screenshot. See exactly why it's a scam — or why it's fine.", working: busy) {
            HowTo("shield", [
                "Paste a suspicious text, email or DM, or pick all the screenshots of the talk.",
                "It flags scam signs — pressure, odd links, money asks — and explains them.",
                "When in doubt, do not tap links; verify with the company directly.",
            ])
            VStack(spacing: HandySpacing.s8) {
                TextEditor(text: $text)
                    .frame(minHeight: 140, maxHeight: 220).padding(HandySpacing.s8).scrollContentBackground(.hidden)   // 11 Dec: a long screenshot pushed the verdict four screens down
                    .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                    .overlay(alignment: .topLeading) { if text.isEmpty { Text(L("Paste the text, email or DM here…")).foregroundStyle(HandyColor.textSecondary).padding(HandySpacing.s12).allowsHitTesting(false) } }
                // Every way in, in a grid, so the page never runs wider than the screen (13 Dec screenshot: one long
                // row pushed the whole page off the right edge). One lime button on the page: Check it.
                HStack(spacing: 10) {
                    // 11 Dec deep pass: the usual case is "I just screenshotted a weird text" — one tap checks it.
                    Button { Task { await newest() } } label: { Label(L("Newest screenshot"), systemImage: "camera.viewfinder").lineLimit(1).minimumScaleFactor(0.7).padding(.horizontal, HandySpacing.s8).frame(maxWidth: .infinity) }
                        .secondaryButton().accessibilityIdentifier("shield-newest")
                    TenzyPhotosPicker(selection: $picks, maxSelectionCount: 10, selectionBehavior: .ordered, matching: .images) { Label(L("Choose"), systemImage: "photo").lineLimit(1).frame(maxWidth: .infinity) }.secondaryButton()
                }
                // A scam letter on paper, or a PDF that came by email, can be checked too (13 Dec).
                PictureIn(title: "Choose", id: "shield", maxCount: 10, pickToo: false) { imgs in
                    busy = true; Task { await read(imgs) }
                }
                HStack(spacing: HandySpacing.s8) {
                    // Paste a copied message (text) or a copied screenshot (image): text runs the check; an image is
                    // read (OCR) and then checked, the same as Choose / Newest screenshot — pasting never dead-ends.
                    PasteTextButton(onImage: { img in busy = true; Task { await read(img) } }, onText: { text = $0; analyze() })
                    if !text.isEmpty { Button(L("Clear")) { text = ""; report = nil }.textButton() }
                    Spacer()
                }
            }
            Button { analyze() } label: { HStack { if busy { BusySpinner().tint(.white) }; Label(L("Check it"), systemImage: "shield.lefthalf.filled") }.frame(maxWidth: .infinity) }
                .primaryButton().disabled(text.trimmingCharacters(in: .whitespaces).isEmpty || busy)
            if let errorText { SayText(errorText).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
            if let r = report { ScamVerdictCard(text: checked, report: r).id(checked) }
            Text(L("Runs entirely on your phone; the message is never sent anywhere. A clean result isn't a guarantee — when money or codes are involved, verify through an official channel."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }
        .onAppear { if Launch.sample, text.isEmpty { text = "URGENT: Your account will be suspended within 24 hours. Verify your identity at http://paypal.secure-login.top/verify and pay the fee in Apple gift cards. Do not tell anyone."; analyze() } }
        .onChange(of: picks) { _, items in
            guard !items.isEmpty else { return }
            picks = []; busy = true
            Task {
                var imgs: [UIImage] = []
                for i in items { if let d = await i.loadData(), let img = BigPhoto.open(d, limit: BigPhoto.many) { imgs.append(img) } }
                if imgs.isEmpty { busy = false; errorText = "Those pictures couldn't be opened. Try again, or paste the text." } else { await read(imgs) }
            }
        }
        // A screenshot handed over from Home ("Check it before you reply") is read and checked straight away.
        // Text from "What now?" is checked as words; photos (one or several) are read together (merged 26 Dec).
        .handoffAll("shield") { all in
            if case .text(let t)? = all.first { text = t; analyze() }
            else { let imgs = all.compactMap(ToolHandoff.image); if !imgs.isEmpty { busy = true; Task { await read(imgs) } } }
        }
    }

    /// The newest screenshot in Photos, read and checked.
    private func newest() async {
        let s = await PHPhotoLibrary.requestAuthorization(for: .readWrite)
        guard s == .authorized || s == .limited else { errorText = "Tenzy needs Photos access to find your newest screenshot — or tap Choose."; return }
        busy = true; errorText = nil
        if let img = await StitchExtras.latestRun(limit: 1).last { await read(img) }
        else { busy = false; errorText = "No screenshots yet. Take one of the message, then tap again." }
    }

    /// The words in a screenshot (the phone's status bar left out), then the check.
    private func read(_ img: UIImage) async { await read([img]) }
    /// Several screenshots of one talk are read as one, in the order they were picked.
    private func read(_ imgs: [UIImage]) async {
        let s = await Task.detached(priority: .userInitiated) { ScamAnalyzer.joined(imgs.map { ChainText.readDocument($0).map(\.text) }) }.value
        await MainActor.run { text = s; busy = false; if s.isEmpty { errorText = "Couldn't read text in that screenshot." } else { analyze() } }
    }

    private func analyze() {
        errorText = nil; checked = text
        report = ScamAnalyzer.analyze(text)
        HandyHaptics.light()
    }

    /// Messages, already addressed to 7726 with the scam text, ready for you to press Send.
    static func forwardURL(_ text: String) -> URL? {
        let body = String(text.prefix(600)).addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
        return URL(string: "sms:7726&body=\(body)")
    }

    static func officialReport(_ region: String) -> (name: String, url: URL)? {
        switch region {
        case "US": return ("the FTC", URL(string: "https://reportfraud.ftc.gov/")!)
        case "GB": return ("Action Fraud", URL(string: "https://www.actionfraud.police.uk/")!)
        case "CA": return ("the Canadian Anti-Fraud Centre", URL(string: "https://antifraudcentre-centreantifraude.ca/")!)
        case "AU": return ("Scamwatch", URL(string: "https://www.scamwatch.gov.au/report-a-scam")!)
        case "IN": return ("the cybercrime portal", URL(string: "https://cybercrime.gov.in/")!)
        default: return nil
        }
    }

    static func warning(_ text: String, findings: [String]) -> String {
        let quote = text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(160)
        return "Heads up — this scam is going round. If you get it, don't tap the link or reply:\n\n“\(quote)\(text.count > 160 ? "…" : "")”\n\n"
            + "How to spot it: " + findings.prefix(3).joined(separator: "; ") + ".\n\nIf it says it's from your bank or a delivery company, open their app or type their website yourself."
    }
}

/// The verdict for a message: the score, each warning sign explained, every link checked, what to do, an optional
/// on-device AI second opinion, and Report / Block / Warn my family. One card for every door — Message Shield, the
/// ready-made scam checks (message, chat screenshot, QR code) and any tool built to check for scams.
struct ScamVerdictCard: View {
    let text: String
    let report: ScamAnalyzer.Report
    @State private var aiOpinion = ""
    @State private var aiVerdict: ScamAnalyzer.Verdict?
    @State private var aiBusy = false
    /// The AI couldn't weigh in (declined, timed out): the rules' verdict stands and nothing red is shown.
    @State private var aiQuiet = false
    @State private var happened: Set<ScamAnalyzer.Already> = []

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            reportView(report)
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("scam-verdict")
        // 10 Dec (Manan): the on-device AI reads every message by itself, alongside the rules — no button to find,
        // no daily limit (it never leaves the phone), and it can only make the verdict stricter, never softer.
        .task(id: text) { aiOpinion = ""; aiVerdict = nil; aiQuiet = false; await secondOpinion() }
    }

    // The headline must never contradict the AI second opinion. When the on-device AI judges the
    // message more harshly than the rules did, the gauge, label and advice follow the AI — so a real
    // scam the rules missed can't still read as a green "low-risk".
    private func sev(_ v: ScamAnalyzer.Verdict) -> Int { v == .likelyScam ? 2 : v == .suspicious ? 1 : 0 }
    private func combinedVerdict(_ r: ScamAnalyzer.Report) -> ScamAnalyzer.Verdict {
        guard let ai = aiVerdict else { return r.verdict }
        return sev(ai) > sev(r.verdict) ? ai : r.verdict
    }
    private func combinedScore(_ r: ScamAnalyzer.Report) -> Int {
        let floor = combinedVerdict(r) == .likelyScam ? 75 : combinedVerdict(r) == .suspicious ? 45 : 0
        return max(r.score, floor)
    }
    private func aiUpgraded(_ r: ScamAnalyzer.Report) -> Bool {
        if let ai = aiVerdict { return sev(ai) > sev(r.verdict) }
        return false
    }
    private func subtitleText(_ r: ScamAnalyzer.Report) -> String {
        if aiUpgraded(r) { return "On-device AI flagged this — see the note below" }
        return r.findings.isEmpty ? "No scam patterns found" : "\(r.findings.count) warning sign\(r.findings.count == 1 ? "" : "s")"
    }
    private func adviceList(_ r: ScamAnalyzer.Report) -> [String] {
        if aiUpgraded(r) {
            return ["The on-device AI thinks this is \(combinedVerdict(r).rawValue.lowercased()). Treat it with caution — don't reply, don't tap any links, and never send money or codes. Verify through an official channel first.",
                    "Reply nothing. Block and report the sender."]
        }
        return ScamAnalyzer.advice(for: r)
    }
    @ViewBuilder private func reportView(_ r: ScamAnalyzer.Report) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(spacing: HandySpacing.s12) {
                ZStack {
                    Circle().stroke(HandyColor.border, lineWidth: 8).frame(width: 72, height: 72)
                    Circle().trim(from: 0, to: CGFloat(combinedScore(r)) / 100).stroke(color(combinedVerdict(r)), style: StrokeStyle(lineWidth: 8, lineCap: .round)).frame(width: 72, height: 72).rotationEffect(.degrees(-90))
                    Text("\(combinedScore(r))").font(.system(size: 22, weight: .bold, design: .rounded)).monospacedDigit()
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(L(combinedVerdict(r).rawValue)).font(.nunito(size: 22, weight: .bold)).foregroundStyle(color(combinedVerdict(r)))
                    Text(subtitleText(r)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
                Spacer()
            }
            ForEach(r.findings) { f in
                HStack(alignment: .top, spacing: HandySpacing.s8) {
                    Image(systemName: f.weight >= 3 ? "exclamationmark.triangle.fill" : "exclamationmark.circle").foregroundStyle(f.weight >= 3 ? HandyColor.danger : HandyColor.accent).frame(width: 20)
                    VStack(alignment: .leading, spacing: 2) { Text(L(f.title)).font(HandyFont.bodyStrong); Text(L(f.detail)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                }
            }
            if !r.links.isEmpty {
                Text(L("Links")).font(HandyFont.bodyStrong)
                ForEach(r.links) { l in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(l.host).font(.system(.body, design: .monospaced)).foregroundStyle(l.issues.isEmpty ? HandyColor.textPrimary : HandyColor.danger)
                        Text(l.issues.isEmpty ? "No obvious tricks in the address." : l.issues.joined(separator: " ")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                }
            }
            if !r.senders.isEmpty {
                Text(L("Who it's from")).font(HandyFont.bodyStrong)
                ForEach(r.senders) { s in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(s.value).font(.system(.body, design: .monospaced)).foregroundStyle(s.bad ? HandyColor.danger : HandyColor.textPrimary)
                        Text(s.note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
            Divider()
            Text(L("What to do")).font(HandyFont.bodyStrong)
            ForEach(adviceList(r), id: \.self) { a in HStack(alignment: .top, spacing: 6) { Text(L("•")); Text(a) }.font(HandyFont.body) }
            if AIEngine.isAvailable && !aiQuiet {
                if aiOpinion.isEmpty {
                    HStack(spacing: HandySpacing.s8) { BusySpinner(); Text(L("On-device AI is reading it too…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                } else {
                    VStack(alignment: .leading, spacing: 4) {
                        Label(L("On-device AI"), systemImage: "sparkles").font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.accent)
                        Text(aiOpinion).font(HandyFont.body).fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(HandySpacing.s12).frame(maxWidth: .infinity, alignment: .leading)
                    .background(HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .accessibilityIdentifier("scam-ai-opinion")
                }
            }
            ShareButton(item: shareText(r)) { Label(L("Share this check with someone"), systemImage: "square.and.arrow.up") }.textButton()
        }.cardStyle()
        if combinedVerdict(r) != .lowRisk { alreadyCard; reportCard(r) }
    }

    /// It already happened: the first things to do, in order.
    private var alreadyCard: some View {
        let steps = ScamAnalyzer.after(Array(happened))
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Did something happen already?")).font(HandyFont.bodyStrong)
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(ScamAnalyzer.Already.allCases) { a in HChip(text: a.title, selected: happened.contains(a)) { if happened.contains(a) { happened.remove(a) } else { happened.insert(a) } }.accessibilityIdentifier("already-\(a.rawValue)") }
            }
            ForEach(Array(steps.enumerated()), id: \.offset) { i, s in HStack(alignment: .top, spacing: 6) { Text("\(i + 1).").monospacedDigit(); Text(L(s)).fixedSize(horizontal: false, vertical: true) }.font(HandyFont.body) }
            if !steps.isEmpty {
                ShareButton(item: steps.enumerated().map { "\($0 + 1). \(L($1))" }.joined(separator: "\n")) { Label(L("Share these steps"), systemImage: "square.and.arrow.up") }.textButton()
                Text(L("General steps, not legal advice.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
        }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
    }

    /// Report it where it counts, block it, and warn the people it'll go to next. Nothing is sent without you.
    @ViewBuilder private func reportCard(_ r: ScamAnalyzer.Report) -> some View {
        let region = Locale.current.region?.identifier ?? ""
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L("Report and block it"), systemImage: "hand.raised.fill").font(HandyFont.bodyStrong)
            if ["US", "GB", "CA", "IE"].contains(region), let u = ShieldView.forwardURL(text) {
                Button { UIApplication.shared.open(u) } label: {
                    Label(L("Forward it to 7726 (free)"), systemImage: "arrowshape.turn.up.right.fill").frame(maxWidth: .infinity)
                }.secondaryButton().accessibilityIdentifier("shield-7726")
                Text(L("Your carrier then blocks the sender.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            if let site = ShieldView.officialReport(region) {
                Link(destination: site.url) { Label("\(L("Report it to")) \(site.name)", systemImage: "building.columns").frame(maxWidth: .infinity) }.secondaryButton()
            }
            Text(L("To block it: open the message, tap the sender's name at the top, then Block Caller. Then delete the message."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            ShareButton(item: ShieldView.warning(text, findings: r.findings.map(\.title))) {
                Label(L("Warn my family"), systemImage: "person.2.wave.2.fill").frame(maxWidth: .infinity)
            }.primaryButton()
            Text(L("They may get the same one.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }.cardStyle(padding: HandySpacing.s12)
    }

    private func color(_ v: ScamAnalyzer.Verdict) -> Color { v == .likelyScam ? HandyColor.danger : v == .suspicious ? HandyColor.accent : HandyColor.success }

    private func shareText(_ r: ScamAnalyzer.Report) -> String {
        "Message Shield: \(combinedVerdict(r).rawValue) (\(combinedScore(r))/100)\n" + r.findings.map { "• \($0.title)" }.joined(separator: "\n") + "\n\nChecked with Tenzy."
    }

    /// The on-device model's own read: a verdict line it must start with, then the reason and what to do. The message
    /// is the thing being judged, so Apple's permissive mode lets the model read a scam that names an adult site
    /// (with the default mode that stops with "safety guardrails were triggered").
    nonisolated static let aiInstructions = """
    You judge whether a message someone received is a scam. Reply in exactly this form:
    VERDICT: scam | suspicious | ordinary
    WHY: one or two plain sentences naming the trick.
    DO: one plain sentence on what to do.
    Most everyday messages (appointment reminders, a delivery update, a code sent to the person, a note from someone they know) are ordinary — say so. Call it a scam when it pushes a charge or problem the person didn't cause and gives a number or link to "fix" it (callback scams: fake Apple Pay, PayPal, Geek Squad, bank or antivirus charges), demands money, gift cards or crypto, asks for a code or password, threatens arrest or account loss with a deadline, or dangles an unrealistic job or prize. Real companies never ask you to call a number inside a purchase alert. Never ask for more details. Never promise it is definitely safe.
    """

    /// Reads the "VERDICT:" line; falls back to the words in the reply.
    nonisolated static func readAIVerdict(from s: String) -> ScamAnalyzer.Verdict? {
        let l = s.lowercased()
        if let r = l.range(of: "verdict:") {
            let line = l[r.upperBound...].prefix(while: { $0 != "\n" })
            if line.contains("scam") && !line.contains("not") { return .likelyScam }
            if line.contains("suspicious") { return .suspicious }
            if line.contains("ordinary") { return .lowRisk }
        }
        if l.contains("sorry") || l.contains("can't help") || l.contains("cannot help") || l.contains("i can't assist") { return nil }
        let negated = l.contains("not a scam") || l.contains("isn't a scam") || l.contains("not suspicious") || l.contains("ordinary")
        if !negated && (l.contains("likely scam") || l.contains("likely a scam") || l.contains("is a scam")) { return .likelyScam }
        if !negated && l.contains("suspicious") { return .suspicious }
        return negated ? .lowRisk : nil
    }

    /// The reply without the form's labels, for showing.
    nonisolated static func aiReadable(_ s: String) -> String {
        s.split(separator: "\n").map { line -> String in
            var t = line.trimmingCharacters(in: .whitespaces)
            for k in ["VERDICT:", "WHY:", "DO:"] where t.uppercased().hasPrefix(k) { t = String(t.dropFirst(k.count)).trimmingCharacters(in: .whitespaces) }
            // Each part reads as its own sentence (10 Dec, on Manan's iPhone: "Likely a scam. it claims… ignore the message").
            if let f = t.first, f.isLowercase { t = f.uppercased() + t.dropFirst() }
            if let l = t.last, !".!?".contains(l) { t += "." }
            return t
        }.filter { !$0.isEmpty && !["scam", "suspicious", "ordinary", "scam.", "suspicious.", "ordinary."].contains($0.lowercased()) }.joined(separator: " ")
    }

    @MainActor private func secondOpinion() async {
        guard AIEngine.isAvailable, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        aiBusy = true
        defer { aiBusy = false }
        // All of it, however long: the same reading as the "Check for a scam" step.
        let said = await ChainMedia.scamOpinion(text)
        guard !Task.isCancelled else { return }
        guard let said else { aiQuiet = true; return }
        let v = said.verdict, shown = said.words
        aiVerdict = v
        aiOpinion = shown.isEmpty ? L(v.rawValue) : TextTools.capitalizeSentences("\(L(v.rawValue)). \(shown)")
    }
}

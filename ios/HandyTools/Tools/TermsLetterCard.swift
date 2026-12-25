import SwiftUI

/// "Write it for me": the letter that fits these terms, with your name in it, to mail or share.
struct TermsLetterCard: View {
    let result: TermsExplainer.Explanation
    let terms: String
    @State private var kind: TermsLetter?
    @AppStorage("terms.letter.name") private var name = ""
    @State private var account = ""
    @State private var noted = false

    private func clause(_ k: TermsLetter) -> String? { let ids = k == .optOut ? ["optout"] : k == .cancel ? ["cancel", "autorenew"] : []; return result.flags.first { ids.contains($0.id) }?.quote }
    private var deadline: (flag: TermsExplainer.Flag, days: Int)? { result.flags.first { $0.deadlineDays != nil }.map { ($0, $0.deadlineDays!) } }

    var body: some View {
        let kinds = TermsLetter.fitting(result.flags)
        if !kinds.isEmpty {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L("Write it for me")).font(HandyFont.bodyStrong)
                HandyFlow(spacing: HandySpacing.s8) { ForEach(kinds) { k in HChip(text: k.title, selected: kind == k) { kind = kind == k ? nil : k } } }
                if let k = kind {
                    TextField(L("Your name"), text: $name).textFieldStyle(.handy).accessibilityIdentifier("letter-name")
                    TextField(L("Your account's email or number"), text: $account).textFieldStyle(.handy)
                    let words = k.text(company: result.company, name: name, account: account, clause: clause(k)), to = k.address(in: terms)
                    Text(words).font(HandyFont.body).textSelection(.enabled).fixedSize(horizontal: false, vertical: true).padding(HandySpacing.s12)
                        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous)).accessibilityIdentifier("letter-text")
                    if let to { Text(LF("The terms give this address: %@", to)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                    else { Text(L("The terms give no email address. Look for where to send it on their site.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                    HStack(spacing: HandySpacing.s8) {
                        if let u = k.mail(words, to: to) { Button { UIApplication.shared.open(u) } label: { Label(L("Open in Mail"), systemImage: "envelope").frame(maxWidth: .infinity) }.primaryButton() }
                        ShareButton(item: words) { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
                    }
                }
            }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
        }
        if let d = deadline, d.days > 1 {
            Button {
                let cal = Calendar.current, due = cal.date(bySettingHour: 9, minute: 0, second: 0, of: cal.date(byAdding: .day, value: max(1, d.days - 3), to: Date()) ?? Date())
                PlannerStore.shared.add([.init(text: (result.company.map { $0 + ": " } ?? "") + L(d.flag.title), list: L("Deadlines"), due: due, hasTime: true, source: "Terms", reminds: true)])
                noted = true; Task { if await NotifyPermission.ensure() { PlannerStore.rescheduleAlerts(PlannerStore.shared.entries) } }
            } label: { Label(noted ? L("Noted in Photo to Checklist") : LF("Remind me before the %d days are up", d.days), systemImage: noted ? "checkmark" : "bell").frame(maxWidth: .infinity) }
                .secondaryButton().disabled(noted).accessibilityIdentifier("terms-remind")
            Text(L("Counted from today. If the terms count from another day, change it there.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        }
    }
}

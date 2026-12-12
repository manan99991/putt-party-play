import SwiftUI
import Contacts

/// The Contacts page's "Ask for details" card: who's been asked, who's answered, and the button to ask someone.
struct AskDetailsCard: View {
    @State private var showAsk = false
    @State private var sent = DetailsAsk.sent()

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Button { showAsk = true } label: {
                HStack {
                    Image(systemName: "gift.fill").font(.system(size: 26)).foregroundStyle(Color(hex: 0xEC4899))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(L("Ask for birthdays and details")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                        Text(L("They fill in what they like; Tenzy saves it and reminds you.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                    Spacer(); Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary)
                }
            }.buttonStyle(.plain).accessibilityIdentifier("details-ask")
            let waiting = sent.filter { !$0.answered }
            if !waiting.isEmpty {
                Text(L("Waiting to hear back:") + " " + waiting.prefix(4).map(\.to).joined(separator: ", ") + (waiting.count > 4 ? "…" : ""))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
        }
        .cardStyle(padding: HandySpacing.s12)
        .sheet(isPresented: $showAsk, onDismiss: { sent = DetailsAsk.sent() }) { AskDetailsSheet() }
    }
}

/// Pick what to ask for, see the message, send it any way you like.
struct AskDetailsSheet: View {
    @Environment(\.dismiss) private var dismiss
    @AppStorage("details.myName") private var myName = ""
    @State private var to = ""
    @State private var work = false
    @State private var fields: Set<DetailsAsk.Field> = [.birthday, .phone, .email]
    @State private var id = String(UUID().uuidString.prefix(8))
    @FocusState private var typing: Bool

    private var ask: DetailsAsk.Ask {
        DetailsAsk.Ask(id: id, from: myName.trimmingCharacters(in: .whitespaces).isEmpty ? L("A friend") : myName.trimmingCharacters(in: .whitespaces),
                       to: to.trimmingCharacters(in: .whitespaces), k: work ? "work" : "personal",
                       f: DetailsAsk.Field.allCases.filter { fields.contains($0) }.map(\.rawValue))
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                    Text(L("Send a link. They fill in only what they're happy to share and send it back. Tap their reply and Tenzy saves the contact and the birthday reminder."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    field(L("Your name (so they know who's asking)"), $myName).accessibilityIdentifier("details-myname")
                    field(L("Their name (optional)"), $to)
                    Picker("", selection: $work) { Text(L("Personal")).tag(false); Text(L("Work")).tag(true) }.pickerStyle(.segmented)
                    Text(L("Ask for")).font(HandyFont.bodyStrong)
                    HandyFlow {
                        ForEach(DetailsAsk.Field.allCases, id: \.self) { f in
                            Button { if fields.contains(f) { fields.remove(f) } else { fields.insert(f) } } label: {
                                Label(L(f.label), systemImage: fields.contains(f) ? "checkmark.circle.fill" : "circle")
                                    .font(HandyFont.caption.weight(.semibold)).padding(.horizontal, 12).padding(.vertical, 8)
                                    .background(Capsule().fill(fields.contains(f) ? HandyColor.accent : HandyColor.accent.opacity(0.12)))
                                    .foregroundStyle(fields.contains(f) ? HandyColor.onAccent : HandyColor.textPrimary)
                            }.buttonStyle(.plain)
                        }
                    }
                    if let link = DetailsAsk.askLink(ask) {
                        let msg = DetailsAsk.message(ask, link: link)
                        Text(L("Message preview")).font(HandyFont.bodyStrong)
                        Text(msg).font(HandyFont.caption).padding(10).frame(maxWidth: .infinity, alignment: .leading)
                            .background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
                        ShareLink(item: msg) { Label(L("Send it"), systemImage: "paperplane.fill").frame(maxWidth: .infinity) }
                            .primaryButton().disabled(fields.isEmpty)
                            .simultaneousGesture(TapGesture().onEnded {
                                DetailsAsk.noteSent(.init(id: id, to: to.isEmpty ? L("Someone") : to, at: Date()))
                            })
                            .accessibilityIdentifier("details-send")
                    }
                    Text(L("Their details travel only inside the link they send you. Nothing is uploaded or kept online."))
                        .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }.padding(HandySpacing.gutter)
            }
            .navigationTitle(L("Ask for details")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() } } }
        }
    }

    private func field(_ title: String, _ text: Binding<String>) -> some View {
        TextField(title, text: text).focused($typing).padding(10)
            .background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
    }
}

/// A reply that just arrived: shows exactly what came, then saves the contact and the birthday reminder in one tap.
struct ReceivedDetailsCard: View {
    let reply: DetailsAsk.Reply
    let onDone: () -> Void
    @State private var existing: ContactBook.Person?
    @State private var saved: [String]?
    @State private var failed = false
    @State private var remind = true

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label((reply.name ?? L("Someone")) + " " + L("shared their details"), systemImage: "person.crop.circle.badge.checkmark")
                .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
            if let saved {
                Text(L("Saved to Contacts")).font(HandyFont.title).foregroundStyle(HandyColor.success)
                ForEach(saved, id: \.self) { Text("• " + $0).font(HandyFont.body).fixedSize(horizontal: false, vertical: true) }
                ShareLink(item: L("Got your details, thank you! 🙏")) { Label(L("Say thanks"), systemImage: "heart.fill").frame(maxWidth: .infinity) }.secondaryButton()
                Button(L("Done")) { onDone() }.textButton().frame(maxWidth: .infinity)
            } else {
                ForEach(DetailsAsk.summary(reply, birthdayReminder: false), id: \.self) { Text("• " + $0).font(HandyFont.body).fixedSize(horizontal: false, vertical: true) }
                if let e = existing {
                    Text(L("Adds to your contact") + " " + [e.given, e.family].joined(separator: " ").trimmingCharacters(in: .whitespaces) + ". " + L("Nothing already there is changed."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
                if reply.birthdayComponents != nil { Toggle(L("Remind me the day before their birthday"), isOn: $remind).font(HandyFont.body) }
                Button { save() } label: { Label(L(existing == nil ? "Save as a new contact" : "Save to their contact"), systemImage: "person.badge.plus").frame(maxWidth: .infinity) }
                    .primaryButton().accessibilityIdentifier("details-save")
                if failed { Text(L("Tenzy needs access to Contacts to save this. Allow it in Settings › Tenzy › Contacts.")).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
                Button(L("Not now")) { onDone() }.textButton().frame(maxWidth: .infinity)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading).cardStyle()
        .accessibilityIdentifier("details-received")
        .task { if ContactsEngine.authorized() { existing = DetailsAsk.match(reply, in: ContactBook.load().people) } }
    }

    private func save() {
        Task {
            if !ContactsEngine.authorized() { guard await ContactsEngine.requestAccess() else { failed = true; return } }
            do {
                _ = try DetailsAsk.save(reply, existing: existing?.id)
                DetailsAsk.markAnswered(reply.id)
                var reminded = false
                if remind, reply.birthdayComponents != nil {
                    if await NotifyPermission.ensure() {
                        UserDefaults.standard.set(true, forKey: "birthdays.on")
                        BirthdayReminders.refresh(ContactBook.load().people)
                        reminded = true
                    }
                }
                saved = DetailsAsk.summary(reply, birthdayReminder: reminded)
            } catch { failed = true }
        }
    }
}

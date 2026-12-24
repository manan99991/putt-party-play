import SwiftUI
import Contacts
import ContactsUI
import MessageUI

/// Contacts cleanup — back up to a .vcf, find duplicates, and merge them without losing a number.
/// Everything runs on-device. A merge is permanent (iOS has no contacts trash), so backup comes first.
struct ContactsView: View {
    @State private var authorized = false   // read in .task: a @State default is re-run on every redraw (5 Dec CI freeze)
    @State private var report: ContactsReport?
    @State private var scanning = false
    @State private var busy = false
    @State private var error: String?
    @State private var backupURL: URL?
    @State private var pendingMerge: MergeGroup?
    @State private var tidyNames = false
    struct MergeGroup: Identifiable { let id = UUID(); let recs: [ContactRec] }
    @State private var pendingMergeAll: [[ContactRec]]?
    @State private var mergeProgress: String?
    @State private var tidy: TidyGroup?
    @StateObject private var autoBackup = ContactsBackup()
    @State private var backupNote: String?
    @State private var showMail = false
    @State private var savingToCloud = false
    @State private var showTransfer = false
    @State private var notifOff = false
    /// Set from "Describe it" ("back up my contacts every 120 days and email me a copy"): shown at the top as what was set.
    @State private var requestedDays: Int?
    @ObservedObject private var inbox = DetailsInbox.shared

    struct TidyGroup: Identifiable { let id = UUID(); let title: String; let icon: String; let recs: [ContactRec]; let deletable: Bool }

    var body: some View {
        ToolPage(title: "Contacts", subtitle: "Find anyone by what they have or what's missing, then send, save, back up or fix them together. Duplicates merged, backups on a schedule. All on your phone.", working: busy) {
            HowTo("contacts", [
                "Find contacts that…: tap any box — No email, Has a company, No birthday… — to see just those people.",
                "They open all ticked: send them to someone, save a spreadsheet, back up, mark, group, fix or delete them together.",
                "Clean up merges duplicates without losing a number. Back up keeps a copy on the schedule you pick.",
            ])

            if let d = requestedDays { requestedCard(d) }
            // A friend's reply to "Ask for details", opened from a message: shown first, saved in one tap.
            if let r = inbox.reply { ReceivedDetailsCard(reply: r) { inbox.reply = nil } }
            AskDetailsCard()
            if !authorized {
                permissionCard
            } else {
                ContactsBookView()
                Text(L("Clean up")).font(HandyFont.title).padding(.top, HandySpacing.s8)
                if scanning { HStack { BusySpinner(); Text(L("Reading your contacts…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }
                if let r = report { reportBody(r) }
                Button { tidyNames = true } label: {
                    HStack {
                        Image(systemName: "textformat").font(.nunito(size: 22)).foregroundStyle(HandyColor.accent).frame(width: 30)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(L("Tidy names and numbers")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                            Text(L("Names in capitals, mistyped emails, numbers saved twice.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }
                        Spacer(); Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary)
                    }.cardStyle(padding: HandySpacing.s12)
                }.buttonStyle(.plain).accessibilityIdentifier("tidy-names")
                Button { showTransfer = true } label: {
                    HStack {
                        Image(systemName: "arrow.left.arrow.right.circle.fill").font(.nunito(size: 26)).foregroundStyle(HandyColor.accent)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(L("Move contacts between accounts")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                            Text(L("Gmail, iCloud, your phone: copy or move in three taps.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }
                        Spacer(); Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary)
                    }.cardStyle(padding: HandySpacing.s12)
                }.buttonStyle(.plain).accessibilityIdentifier("move-contacts")
                if let error { SayText(error).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
                Text(L("Back up")).font(HandyFont.title).padding(.top, HandySpacing.s8)
                autoBackupCard
                RecentlyDeletedContacts()
            }
            Text(L("Everything runs on your phone; nothing is uploaded. Nothing is deleted for good: merged or deleted contacts are kept for 30 days."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }
        .task {
            authorized = ContactsEngine.authorized()
            if let d = ContactsBackup.takeRequestedSchedule() {
                if !(await NotifyPermission.ensure()) { notifOff = true }
                autoBackup.setEvery(days: d)
                requestedDays = d
                if authorized { runBackupNow() }
            }
            // One backup schedule: an older "remind me" choice becomes the automatic backup (which reminds too).
            if ContactBackupReminder.every > 0, autoBackup.frequency == .off {
                autoBackup.frequency = ContactBackupReminder.every >= 30 ? .monthly : .weekly
                await ContactBackupReminder.set(every: 0)
            }
            if authorized && report == nil { scan() }
            await autoBackupIfDue()
        }
        .sheet(isPresented: $showMail) {
            if let url = autoBackup.lastBackupURL {
                MailComposer(subject: "My contacts backup", body: "Attached is a backup of my contacts (.vcf). Keep it somewhere safe.", attachment: url)
            }
        }
        .sheet(item: $pendingMerge) { g in MergePreview(group: g.recs) { name in doMerge(g.recs, name: name) } }
        .sheet(isPresented: $tidyNames) {
            ContactsTidyNames(backup: { do { _ = try await autoBackup.runBackup(); return true } catch { return false } }, changed: { scan() })
        }
        .confirmationDialog(L("Merge all duplicate groups?"),
                            isPresented: Binding(get: { pendingMergeAll != nil }, set: { if !$0 { pendingMergeAll = nil } }),
                            titleVisibility: .visible) {
            Button(L("Merge all \(pendingMergeAll?.count ?? 0) groups"), role: .destructive) { if let gs = pendingMergeAll { doMergeAll(gs) }; pendingMergeAll = nil }
            Button(L("Cancel"), role: .cancel) { pendingMergeAll = nil }
        } message: {
            Text(L("Each group collapses to one contact, keeping every number and email. A copy of each is kept in Recently deleted for 30 days."))
        }
        .sheet(isPresented: $showTransfer) { NavigationStack { ContactsTransferView(onChanged: { scan() }) } }
        .sheet(item: $tidy) { g in
            NavigationStack {
                ContactsTidySheet(group: g, onChanged: { scan() })
                    .navigationTitle(g.title).navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { tidy = nil } } }
            }
        }
    }

    private var permissionCard: some View {
        VStack(spacing: HandySpacing.s16) {
            EmptyState(icon: "person.2.fill", line: "Contacts needs access",
                       sub: "To find duplicates and back up, it needs to read your contacts. Nothing is uploaded — it all stays on your phone.")
            Button {
                if Permission.contactsDenied { Permission.openSettings() }
                else { Task { authorized = await ContactsEngine.requestAccess(); if authorized { scan(); if requestedDays != nil { runBackupNow() } } } }
            } label: {
                Label(L(Permission.contactsDenied ? "Open Settings to allow contacts" : "Allow contacts access"),
                      systemImage: Permission.contactsDenied ? "gearshape" : "lock.open").frame(maxWidth: .infinity)
            }.primaryButton()
        }
    }

    @ViewBuilder private func reportBody(_ r: ContactsReport) -> some View {
        HStack {
            Text(L("\(r.total) contacts · \(r.duplicateCount) duplicate\(r.duplicateCount == 1 ? "" : "s")"))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Spacer()
            Button { scan() } label: { Label(L("Rescan"), systemImage: "arrow.clockwise") }.textButton().disabled(scanning || busy)
        }

        if r.duplicateGroups.isEmpty {
            Text(L("No duplicates found.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
        }

        // Merge every duplicate group in one go — each group collapses to a single contact.
        // Only the ones that are certainly one person; the rest are listed below to merge one by one.
        let sure = r.duplicateGroups.filter(ContactsEngine.sure)
        if sure.count > 1 {
            Button { pendingMergeAll = sure } label: {
                HStack {
                    if busy { BusySpinner().tint(.white) }
                    Label(mergeProgress ?? "Merge all \(sure.count) duplicate groups", systemImage: "arrow.triangle.merge")
                }.frame(maxWidth: .infinity)
            }.primaryButton().disabled(busy)
        }

        ForEach(Array(r.duplicateGroups.enumerated()), id: \.offset) { _, g in
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                ForEach(g) { rec in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(rec.hasName ? rec.name : "(no name)").font(HandyFont.bodyStrong)
                        if !rec.subtitle.isEmpty { Text(rec.subtitle).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                    }.frame(maxWidth: .infinity, alignment: .leading)
                }
                Button { pendingMerge = MergeGroup(recs: g) } label: {
                    Label(L("See the merged card"), systemImage: "arrow.triangle.merge").frame(maxWidth: .infinity)
                }.secondaryButton().disabled(busy)
            }.cardStyle()
        }

        // Tidy up — health buckets, each opening a list with one-tap fixes.
        let buckets: [TidyGroup] = [
            TidyGroup(title: "No name at all", icon: "person.fill.questionmark", recs: r.noName, deletable: false),
            TidyGroup(title: "Empty — nothing saved", icon: "person.crop.circle.badge.xmark", recs: r.empty, deletable: true),
        ].filter { !$0.recs.isEmpty }
        if !buckets.isEmpty {
            Text(L("Tidy up")).font(HandyFont.bodyStrong)
            ForEach(buckets) { b in
                Button { tidy = b } label: {
                    HStack(spacing: HandySpacing.s12) {
                        Image(systemName: b.icon).foregroundStyle(HandyColor.accent).frame(width: 24)
                        Text(b.title).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary)
                        Spacer()
                        Text("\(b.recs.count)").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textSecondary)
                        Image(systemName: "chevron.right").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }.padding(HandySpacing.s12)
                    .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                }.buttonStyle(.plain)
            }
        } else {
            Text(L("No empty or nameless contacts. ✓")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }

    }

    // MARK: actions

    private func scan() {
        scanning = true; error = nil
        Task {
            let r = await Task.detached { ContactsEngine.scan() }.value
            await MainActor.run { report = r; scanning = false }
        }
    }

    // MARK: automatic backup

    private var autoBackupCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack {
                Label(L("Back up automatically"), systemImage: "clock.arrow.circlepath").font(HandyFont.bodyStrong)
                Spacer()
                Text(autoBackup.lastBackup.map { "Last: " + $0.formatted(date: .abbreviated, time: .omitted) } ?? "Never")
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
            Text(L("Saves a dated copy to the Files app (and iCloud Drive if it's on) on the schedule you pick, so a lost phone never means lost contacts."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HandyFlow(spacing: HandySpacing.s8) {
                if autoBackup.frequency == .custom, let d = autoBackup.customDays {
                    HChip(text: String(format: L("Every %@ days"), String(d)), selected: true) {}
                }
                ForEach(BackupFrequency.choices, id: \.rawValue) { f in
                    HChip(text: L(f.title), selected: autoBackup.frequency == f) {
                        Task {
                            if f != .off, !(await NotifyPermission.ensure()) { notifOff = true }
                            autoBackup.frequency = f
                            if f != .off { runBackupNow() }
                        }
                    }
                }
            }
            NotificationsOffCard(isOff: $notifOff)
            if autoBackup.frequency != .off {
                Button { Task { await ContactBackupReminder.testRun(); backupNote = L("Test sent — it arrives in 5 seconds."); backupNote = await NotifyCheck.report() } } label: {
                    Label(L("Test run"), systemImage: "checkmark.seal")
                }.compactButton().accessibilityIdentifier("backup-test")
            }
            if let backupNote { Text(backupNote).font(HandyFont.micro).foregroundStyle(HandyColor.accent) }
            Button { runBackupNow() } label: {
                HStack { if busy { BusySpinner() }; Label("\(L("Back up all")) \(report?.total ?? 0) \(L("contacts now"))", systemImage: "arrow.down.doc.fill") }.frame(maxWidth: .infinity)
            }.primaryButton().disabled(busy).accessibilityIdentifier("backup-now")
            if autoBackup.lastBackupURL != nil {
                // A cloud drive of your choice — Google Drive, Dropbox, OneDrive, iCloud Drive: Apple's own Save to
                // Files lists every drive app on the phone; no sign-in or permission inside Tenzy.
                Button { savingToCloud = true } label: {
                    Label(L("Save to a cloud drive"), systemImage: "icloud.and.arrow.up").frame(maxWidth: .infinity)
                }.secondaryButton().accessibilityIdentifier("backup-cloud")
                Text(L("Google Drive, Dropbox, OneDrive or iCloud Drive — any drive app on your phone shows up. Pick a folder once; the file is copied there."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                HStack(spacing: HandySpacing.s8) {
                    if MailComposer.canSend { Button { showMail = true } label: { Label(L("Email a copy"), systemImage: "envelope") }.compactButton() }
                    if let u = autoBackup.lastBackupURL { ShareButton(item: u) { Label(L("Share the backup"), systemImage: "square.and.arrow.up") }.compactButton() }
                }
            }
        }.cardStyle(padding: HandySpacing.s12)
        .sheet(isPresented: $savingToCloud) {
            if let u = autoBackup.lastBackupURL {
                FilesExporter(urls: [u]) { ok in
                    savingToCloud = false
                    if ok { backupNote = L("Saved to your drive."); HandyHaptics.success() }
                }
            }
        }
    }

    /// What "Describe it" set up, said back plainly, with the email one tap away (iOS never lets an app send mail
    /// on its own, so the copy is attached and ready and the person taps Send).
    private func requestedCard(_ days: Int) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L("Set up as you asked"), systemImage: "checkmark.seal.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
            Text(String(format: L("All your contacts are backed up every %@ days, to Files (and iCloud Drive if it's on). Each time, Tenzy reminds you so you can email yourself the copy in one tap."), String(days)))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            if !authorized {
                Text(L("Allow access to your contacts below to make the first copy.")).font(HandyFont.caption).foregroundStyle(HandyColor.amber)
            } else if busy {
                HStack { BusySpinner(); Text(L("Making the first copy…")).font(HandyFont.caption) }
            } else if autoBackup.lastBackupURL != nil {
                if MailComposer.canSend {
                    Button { showMail = true } label: { Label(L("Email me the copy now"), systemImage: "envelope.fill").frame(maxWidth: .infinity) }
                        .primaryButton().accessibilityIdentifier("backup-request-email")
                } else if let u = autoBackup.lastBackupURL {
                    ShareButton(item: u) { Label(L("Send me the copy"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }
                        .primaryButton().accessibilityIdentifier("backup-request-share")
                }
            }
        }
        .cardStyle(padding: HandySpacing.s16)
        .overlay(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous).stroke(HandyColor.accent, lineWidth: 1.5))
        .accessibilityIdentifier("backup-requested")
    }

    private func runBackupNow() {
        busy = true; error = nil
        Task {
            do { let url = try await autoBackup.runBackup(); backupNote = "Backed up \(url.lastPathComponent) to Files"; HandyHaptics.success() }
            catch { self.error = "Couldn't back up your contacts. Try again." }
            busy = false
        }
    }

    private func autoBackupIfDue() async {
        guard authorized, autoBackup.isDue() else { return }
        do { let url = try await autoBackup.runBackup(); backupNote = "Auto-backed up \(url.lastPathComponent) to Files" }
        catch { /* silent — the manual button and reminder still cover the user */ }
    }

    private func doMerge(_ g: [ContactRec], name: String? = nil) {
        busy = true; error = nil
        Task {
            do {
                try await Task.detached { try ContactsEngine.merge(g, name: name) }.value
                await MainActor.run { busy = false; HandyHaptics.success(); NotificationCenter.default.post(name: .contactsBinChanged, object: nil); DeletedNote.show(.contacts); scan() }
            } catch {
                await MainActor.run { self.error = "Couldn't merge those contacts."; busy = false }
            }
        }
    }

    /// Merge every duplicate group in turn. One failing group doesn't stop the rest; the count of any
    /// that couldn't merge is surfaced at the end, and a rescan refreshes what's left.
    private func doMergeAll(_ groups: [[ContactRec]]) {
        busy = true; error = nil
        Task {
            var failed = 0
            for (i, g) in groups.enumerated() {
                await MainActor.run { mergeProgress = "Merging \(i + 1) of \(groups.count)…" }
                do { try await Task.detached { try ContactsEngine.merge(g) }.value }
                catch { failed += 1 }
            }
            await MainActor.run {
                busy = false; mergeProgress = nil
                NotificationCenter.default.post(name: .contactsBinChanged, object: nil); DeletedNote.show(.contacts)
                if failed > 0 { self.error = "\(failed) group\(failed == 1 ? "" : "s") couldn't be merged. The rest were." }
                else { HandyHaptics.success() }
                scan()
            }
        }
    }
}

/// A tidy-up bucket: list the contacts, fix one by tapping it open in the system editor, export the
/// set as a .vcf, or — for the "empty" bucket — delete them in one go after a confirm.
private struct ContactsTidySheet: View {
    let group: ContactsView.TidyGroup
    let onChanged: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var editing: EditTarget?
    @State private var shareURL: URL?
    @State private var confirmDelete = false
    @State private var busy = false
    @State private var failNote: String?

    private struct EditTarget: Identifiable { let id: String }

    var body: some View {
        List {
            Section {
                ForEach(group.recs) { rec in
                    Button { editing = EditTarget(id: rec.id) } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(rec.hasName ? rec.name : "(no name)").font(HandyFont.body).foregroundStyle(HandyColor.textPrimary)
                                if !rec.subtitle.isEmpty { Text(rec.subtitle).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                            }
                            Spacer()
                            Image(systemName: "pencil").foregroundStyle(HandyColor.accent)
                        }
                    }
                }
            } footer: {
                if let failNote { Text(failNote).foregroundStyle(HandyColor.amber) }
                Text(L(group.deletable ? "These have no name and no number — usually safe to delete. Back up first."
                                     : "Tap one to add what's missing in the contact editor."))
            }
        }
        .safeAreaInset(edge: .bottom) {
            HStack(spacing: HandySpacing.s8) {
                if let url = shareURL {
                    ShareButton(item: url) { Label(L("Share .vcf"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
                } else {
                    Button { exportGroup() } label: {
                        HStack { if busy { BusySpinner() }; Label(L("Export (.vcf)"), systemImage: "square.and.arrow.up") }.frame(maxWidth: .infinity)
                    }.secondaryButton().disabled(busy)
                }
                if group.deletable {
                    Button(role: .destructive) { confirmDelete = true } label: { Label(L("Delete \(group.recs.count)"), systemImage: "trash").frame(maxWidth: .infinity) }.primaryButton().disabled(busy)
                }
            }.padding(HandySpacing.s12).background(.ultraThinMaterial)
        }
        .sheet(item: $editing) { t in
            AppleContactCard(close: { editing = nil; onChanged() }) { ContactEditor(id: t.id) { editing = nil; onChanged() } }
        }
        .confirmationDialog("Delete \(group.recs.count) empty contacts?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button(L("Delete \(group.recs.count)"), role: .destructive) { deleteAll() }
            Button(L("Cancel"), role: .cancel) {}
        } message: { Text(L("They have no name and no number. They're kept in Recently deleted for 30 days.")) }
    }

    private func exportGroup() {
        busy = true
        let ids = group.recs.map(\.id); let label = group.title
        Task {
            let url = try? await Task.detached { try ContactsEngine.exportVCard(ids: ids, label: label) }.value
            await MainActor.run { busy = false; shareURL = url }
        }
    }
    private func deleteAll() {
        busy = true
        let ids = group.recs.map(\.id)
        Task {
            let out = try? await Task.detached { try ContactDelete.delete(ids) }.value
            await MainActor.run {
                busy = false; NotificationCenter.default.post(name: .contactsBinChanged, object: nil)
                if let out { ContactDelete.watch(out.gone) }   // 7 Dec: say so if an account puts them back
                // Only gone when it's really gone (29 Nov: a "deleted" contact came back).
                if let out, out.stillThere.isEmpty { HandyHaptics.success(); DeletedNote.show(.contacts); onChanged(); dismiss() }
                else { failNote = out.map(ContactDelete.note) ?? "Couldn't delete these. Nothing was changed."; onChanged() }
            }
        }
    }
}

/// Wraps the system contact editor so a missing name/number can be fixed in one tap, in the familiar UI.
private struct ContactEditor: UIViewControllerRepresentable {
    let id: String
    let onDone: () -> Void
    func makeCoordinator() -> Coordinator { Coordinator(onDone: onDone) }
    func makeUIViewController(context: Context) -> UINavigationController {
        let store = CNContactStore()
        let keys = [CNContactViewController.descriptorForRequiredKeys()]
        let vc: CNContactViewController
        if let c = try? store.unifiedContact(withIdentifier: id, keysToFetch: keys) { vc = CNContactViewController(for: c) }
        else { vc = CNContactViewController(forNewContact: nil) }
        vc.allowsEditing = true
        vc.allowsActions = true
        vc.delegate = context.coordinator
        return UINavigationController(rootViewController: vc)
    }
    func updateUIViewController(_ uiViewController: UINavigationController, context: Context) {}
    final class Coordinator: NSObject, CNContactViewControllerDelegate {
        let onDone: () -> Void
        init(onDone: @escaping () -> Void) { self.onDone = onDone }
        func contactViewController(_ viewController: CNContactViewController, didCompleteWith contact: CNContact?) { onDone() }
    }
}

/// One-tap "email me a copy" of the autoBackup. iOS can't send mail silently, so this opens the system
/// composer with the .vcf already attached; the user hits send. `canSend` is false on a device with no
/// Mail account, so the button is hidden rather than dead.
struct MailComposer: UIViewControllerRepresentable {
    static var canSend: Bool { MFMailComposeViewController.canSendMail() }
    let subject: String
    let body: String
    let attachment: URL
    @Environment(\.dismiss) private var dismiss

    func makeCoordinator() -> Coordinator { Coordinator(dismiss: { dismiss() }) }
    func makeUIViewController(context: Context) -> MFMailComposeViewController {
        let vc = MFMailComposeViewController()
        vc.mailComposeDelegate = context.coordinator
        vc.setSubject(subject)
        vc.setMessageBody(body, isHTML: false)
        if let data = try? Data(contentsOf: attachment) {
            vc.addAttachmentData(data, mimeType: "text/vcard", fileName: attachment.lastPathComponent)
        }
        return vc
    }
    func updateUIViewController(_ vc: MFMailComposeViewController, context: Context) {}
    final class Coordinator: NSObject, MFMailComposeViewControllerDelegate {
        let dismiss: () -> Void
        init(dismiss: @escaping () -> Void) { self.dismiss = dismiss }
        func mailComposeController(_ controller: MFMailComposeViewController, didFinishWith result: MFMailComposeResult, error: Error?) { dismiss() }
    }
}

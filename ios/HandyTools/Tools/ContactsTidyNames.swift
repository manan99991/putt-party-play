import SwiftUI
import Contacts

/// "Tidy names and numbers": every slip found, as it is and as it would be, ticked and changed together, with a way back.
struct ContactsTidyNames: View {
    let backup: () async -> Bool
    let changed: () -> Void
    @State private var fixes: [ContactTidy.Fix]?
    @State private var chosen: Set<String> = []
    @State private var before: [ContactTidy.Card] = []
    @State private var note: String?
    @State private var busy = false
    @State private var open: ContactTidy.Kind?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                    if let fixes {
                        if fixes.isEmpty { Label(L("Every name, number and address looks right."), systemImage: "checkmark.circle.fill").font(HandyFont.body).foregroundStyle(HandyColor.success) }
                        ForEach(ContactTidy.Kind.allCases) { k in let mine = fixes.filter { $0.kind == k }; if !mine.isEmpty { section(k, mine) } }
                    } else { ToolProgressBar(label: "Reading your contacts…") }
                    if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                    if !before.isEmpty { Button { undo() } label: { Label(L("Put them back as they were"), systemImage: "arrow.uturn.backward").frame(maxWidth: .infinity) }.secondaryButton().disabled(busy) }
                }.padding(HandySpacing.gutter)
            }
            .background(Ground())
            .safeAreaInset(edge: .bottom) {
                if let fixes, !fixes.isEmpty {
                    Button { apply() } label: { HStack { if busy { BusySpinner().tint(.white) }; Text(LF("Change %d", chosen.count)) }.frame(maxWidth: .infinity) }
                        .primaryButton().disabled(busy || chosen.isEmpty).padding(HandySpacing.s12).background(.ultraThinMaterial).accessibilityIdentifier("tidy-apply")
                }
            }
            .navigationTitle(L("Tidy names and numbers")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        }
        .task { await look() }
    }

    private func section(_ k: ContactTidy.Kind, _ mine: [ContactTidy.Fix]) -> some View {
        let on = mine.filter { chosen.contains($0.id) }.count
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack {
                Button { open = open == k ? nil : k } label: {
                    HStack { Text(L(k.title)).font(HandyFont.bodyStrong); Text("\(on)/\(mine.count)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary); Image(systemName: open == k ? "chevron.up" : "chevron.down").font(.nunito(size: 12)) }.frame(minHeight: 40).contentShape(Rectangle())
                }.buttonStyle(.plain)
                Spacer()
                Button(L(on == mine.count ? "Tick none" : "Tick all")) { if on == mine.count { chosen.subtract(mine.map(\.id)) } else { chosen.formUnion(mine.map(\.id)) } }.textButton().font(HandyFont.caption)
            }
            if k == .code { Text(L("So they also work from abroad and in WhatsApp. Tick them only if these people are in your country.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
            ForEach(open == k ? mine : Array(mine.prefix(3))) { f in
                Button { if chosen.contains(f.id) { chosen.remove(f.id) } else { chosen.insert(f.id) } } label: {
                    HStack(alignment: .top, spacing: HandySpacing.s8) {
                        Image(systemName: chosen.contains(f.id) ? "checkmark.circle.fill" : "circle").foregroundStyle(chosen.contains(f.id) ? HandyColor.accent : HandyColor.textSecondary).font(.nunito(size: 20))
                        VStack(alignment: .leading, spacing: 1) {
                            if k != .name { Text(f.who).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                            Text(f.was).font(HandyFont.caption).strikethrough().foregroundStyle(HandyColor.textSecondary)
                            Text(f.now).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary)
                        }
                        Spacer(minLength: 0)
                    }.contentShape(Rectangle())
                }.buttonStyle(.plain).accessibilityAddTraits(chosen.contains(f.id) ? .isSelected : [])
            }
            if open != k, mine.count > 3 { Button(LF("Show all %d", mine.count)) { open = k }.textButton().font(HandyFont.caption) }
        }.cardStyle(padding: HandySpacing.s12)
    }

    private func look() async {
        let f = await Task.detached(priority: .userInitiated) { ContactTidy.scan() }.value
        fixes = f; chosen = Set(f.filter { $0.kind != .code }.map(\.id))
    }
    private func apply() {
        guard let fixes else { return }
        let pick = Dictionary(grouping: fixes.filter { chosen.contains($0.id) }, by: \.contact)
        busy = true; note = nil
        Task { @MainActor in
            // A copy of everyone first. No copy, no change.
            guard await backup() else { busy = false; note = "Nothing was changed: the safety copy of your contacts couldn't be made. Free some space and try again."; return }
            let r = await Task.detached(priority: .userInitiated) { () -> (before: [ContactTidy.Card], failed: Int) in
                let store = CNContactStore(), keys = [CNContactGivenNameKey, CNContactFamilyNameKey, CNContactOrganizationNameKey, CNContactPhoneNumbersKey, CNContactEmailAddressesKey].map { $0 as CNKeyDescriptor }
                let cards = pick.compactMap { id, f in (try? store.unifiedContact(withIdentifier: id, keysToFetch: keys)).map { ContactTidy.merged(f, onto: ContactTidy.card($0)) } }
                return ContactTidy.write(cards)
            }.value
            before = r.before; busy = false; HandyHaptics.success()
            note = r.failed > 0 ? LF("%1$d contacts changed. %2$d couldn't be: some work accounts don't allow it.", r.before.count, r.failed) : LF("%d contacts changed.", r.before.count)
            changed(); await look()
        }
    }
    private func undo() {
        let old = before; busy = true
        Task { @MainActor in
            let r = await Task.detached(priority: .userInitiated) { ContactTidy.write(old) }.value
            before = []; busy = false; note = LF("%d contacts are as they were.", r.before.count); changed(); await look()
        }
    }
}

/// The card two or more become, seen before anything happens: which name, every number and address, and the picture.
struct MergePreview: View {
    let group: [ContactRec]
    let merge: (String?) -> Void
    @State private var made: ContactsEngine.Joined?
    @State private var name: String?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                    if let made {
                        VStack(spacing: HandySpacing.s8) {
                            if let d = made.photo, let img = UIImage(data: d) { Image(uiImage: img).resizable().scaledToFill().frame(width: 84, height: 84).clipShape(Circle()) }
                            Text(name ?? made.names.first ?? L("(no name)")).font(HandyFont.title).multilineTextAlignment(.center).accessibilityIdentifier("merge-name")
                            if !made.company.isEmpty { Text(made.company).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                        }.frame(maxWidth: .infinity)
                        if made.names.count > 1 {
                            Text(L("Which name?")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                            HandyFlow(spacing: HandySpacing.s8) { ForEach(made.names, id: \.self) { n in HChip(text: n, selected: (name ?? made.names.first) == n) { name = n } } }
                        }
                        ForEach(made.lines, id: \.self) { l in Text(l).font(HandyFont.body).frame(maxWidth: .infinity, alignment: .leading) }
                        Divider()
                        Text(LF("%d cards become this one. The old ones stay in Recently deleted for 30 days.", group.count)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    } else { ToolProgressBar(label: "Putting them together…") }
                }.padding(HandySpacing.gutter)
            }
            .background(Ground())
            .safeAreaInset(edge: .bottom) {
                Button { merge(name); dismiss() } label: { Text(LF("Merge %d into one", group.count)).frame(maxWidth: .infinity) }.primaryButton().disabled(made == nil).padding(HandySpacing.s12).background(.ultraThinMaterial).accessibilityIdentifier("merge-go")
            }
            .navigationTitle(L("After merging")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Cancel")) { dismiss() } } }
        }
        .task { let g = group; made = await Task.detached(priority: .userInitiated) { ContactsEngine.preview(g) }.value; if made == nil { dismiss() } }
    }
}

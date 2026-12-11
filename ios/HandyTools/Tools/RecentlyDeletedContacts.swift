import SwiftUI

/// Contacts › Recently deleted: every contact Tenzy deleted or merged away in the last 30 days, one tap to put back.
struct RecentlyDeletedContacts: View {
    /// "Recently deleted" in Contacts; "Contacts" inside My stuff › Recently deleted.
    var title = "Recently deleted"
    @State private var bins: [ContactsBin.Bin] = []
    @State private var note: String?

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L(title)).font(HandyFont.title).padding(.top, HandySpacing.s8)
            Text(L(ContactsBin.note)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            if bins.isEmpty {
                Text(L("Nothing deleted in the last 30 days.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            ForEach(bins) { b in
                HStack(spacing: HandySpacing.s12) {
                    Image(systemName: "trash.circle.fill").font(.system(size: 26)).foregroundStyle(HandyColor.accent)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(b.count) \(L(b.count == 1 ? "contact" : "contacts")) · \(b.date.formatted(.dateTime.month(.abbreviated).day().hour().minute()))")
                            .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                        Text(b.names.prefix(3).joined(separator: ", ") + (b.names.count > 3 ? "…" : ""))
                            .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                    }
                    Spacer(minLength: 0)
                    Button(L("Put back")) {
                        let out = ContactsBin.restore(b)
                        note = out.failed == 0
                            ? "\(out.copied) \(L(out.copied == 1 ? "contact put back" : "contacts put back"))" + (out.alreadyThere > 0 ? " · \(out.alreadyThere) \(L("already there"))" : "") + "."
                            : L("Some couldn't be put back. The card is still here — try again.")
                        HandyHaptics.success()
                        bins = ContactsBin.bins()
                    }.font(HandyFont.bodyStrong).accessibilityIdentifier("contacts-restore")
                }.cardStyle(padding: HandySpacing.s12)
            }
            if let note { Label(L(note), systemImage: "checkmark.seal.fill").font(HandyFont.caption).foregroundStyle(HandyColor.success) }
        }
        .onAppear { bins = ContactsBin.bins() }
        .onReceive(NotificationCenter.default.publisher(for: .contactsBinChanged)) { _ in bins = ContactsBin.bins() }
    }
}

extension Notification.Name {
    /// Something was deleted or merged in Contacts: the Recently deleted list refreshes.
    static let contactsBinChanged = Notification.Name("handytools.contactsBinChanged")
}

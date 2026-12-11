import SwiftUI

/// My stuff › Recently deleted: everything deleted inside Tenzy in the last 30 days — helpers, results, notes,
/// receipts, sheets… — and the contacts Tenzy merged or deleted, each one tap from coming back.
struct RecentlyDeletedView: View {
    @State private var entries: [AppBin.Entry] = []
    @State private var note: String?
    @State private var failed: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                Text(L("Recently deleted")).font(HandyFont.title)
                Text(L("Deleted things stay here for 30 days. Put one back with a tap; after 30 days it's removed for good."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                if let note { Label(L(note), systemImage: "checkmark.seal.fill").font(HandyFont.caption).foregroundStyle(HandyColor.success) }
                if let failed { Label(failed, systemImage: "exclamationmark.triangle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.amber) }
                // 11 Dec, Manan's iPhone: "Nothing deleted in the last 30 days" sat above a list of deleted contacts. It is
                // about results and files only; contacts have their own list below.
                if entries.isEmpty {
                    Text(L("No results or files deleted in the last 30 days.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                        .frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s16)
                }
                ForEach(entries) { e in row(e) }
                RecentlyDeletedContacts(title: "Contacts")
            }
            .padding(HandySpacing.gutter)
        }
        .background(Ground())
        .accessibilityIdentifier("recently-deleted")
        .onAppear { entries = AppBin.all() }
        .onReceive(NotificationCenter.default.publisher(for: .appBinChanged)) { _ in entries = AppBin.all() }
    }

    private func row(_ e: AppBin.Entry) -> some View {
        HStack(spacing: HandySpacing.s12) {
            Image(systemName: e.kind.symbol).font(.system(size: 20)).foregroundStyle(HandyColor.accent)
                .frame(width: 40, height: 40).background(HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: 10))
            VStack(alignment: .leading, spacing: 2) {
                Text(e.title).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                Text("\(L(e.kind.label)) · \(e.daysLeft == 1 ? L("1 day left") : String(format: L("%d days left"), e.daysLeft))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
            }
            Spacer(minLength: 0)
            Button(L("Put back")) {
                if AppBin.restore(e) {
                    note = String(format: L("%@ is back."), e.title); failed = nil; HandyHaptics.success()
                } else {
                    failed = L("That one couldn't be put back. It's still here — try again."); note = nil
                }
                entries = AppBin.all()
            }
            .font(HandyFont.bodyStrong).frame(minHeight: 44)
            .accessibilityIdentifier("bin-restore")
            .accessibilityLabel("\(L("Put back")) \(e.title)")
        }
        .cardStyle(padding: HandySpacing.s12)
    }
}

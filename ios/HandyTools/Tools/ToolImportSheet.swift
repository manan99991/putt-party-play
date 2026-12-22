import SwiftUI

/// A tool someone sent (a link, a QR code, copied text), waiting to be looked at.
@MainActor final class ToolInbox: ObservableObject {
    static let shared = ToolInbox()
    @Published var offered: Chain?
}

/// What a sent tool does, before it's added. 22 Dec: tapping a link used to add the tool at once, unseen.
struct ToolImportSheet: View {
    let chain: Chain
    let room: Bool                       // the free plan still has a place for it
    let add: () -> Void
    @ObservedObject private var store = StoreManager.shared
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(L("Someone sent you a tool")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    Text(chain.name).font(HandyFont.title).fixedSize(horizontal: false, vertical: true)
                }
                Text(L("What it does, step by step")).font(HandyFont.bodyStrong)
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                    ForEach(Array(chain.steps.enumerated()), id: \.offset) { i, s in
                        HStack(spacing: HandySpacing.s12) {
                            BlockBadge(block: s.block)
                            VStack(alignment: .leading, spacing: 2) {
                                HStack(spacing: HandySpacing.s8) {
                                    Text("\(i + 1). \(L(s.block.title))").font(HandyFont.bodyStrong)
                                    if s.block.isProStep, !store.isPremium { ProTag() }
                                }
                                Text(L(s.block.blurb)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                                if s.each == true { Text(L(s.takes == .pdf ? "On every page" : "Line by line")).font(HandyFont.caption).foregroundStyle(HandyColor.accent) }
                                if let r = s.only { Text(r.label.prefix(1).uppercased() + r.label.dropFirst()).font(HandyFont.caption).foregroundStyle(HandyColor.accent) }
                            }
                            Spacer(minLength: 0)
                        }
                    }
                    if let f = chain.finish { Label(f.label, systemImage: "checkmark.circle").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                }.cardStyle(padding: HandySpacing.s12)
                if let first = chain.steps.first {
                    Text(String(format: L("It starts with %@. Everything runs on your phone, and nothing happens until you use it."), L(first.takes.label)))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }
                if !room {
                    Text(L("You've saved the tools the free plan keeps. Delete one, or go Pro to keep more.")).font(HandyFont.caption).foregroundStyle(HandyColor.danger).fixedSize(horizontal: false, vertical: true)
                }
                Button { add(); HandyHaptics.success(); dismiss() } label: { Text(L("Add to My tools")).frame(maxWidth: .infinity) }
                    .primaryButton().disabled(!room).accessibilityIdentifier("import-add")
                Button(L("Not now")) { dismiss() }.textButton().frame(maxWidth: .infinity)
            }.padding(HandySpacing.gutter)
        }
        .background(Ground())
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        .accessibilityIdentifier("tool-import")
    }
}

import SwiftUI

/// The app-wide note after a delete: where it went and that it can come back, with "Don't show this for a month".
struct DeletedBanner: View {
    @State private var message: String?
    @State private var dontShow = false
    /// A warning (a contact's account put it back), not a "where it went" note: no snooze box, never snoozed.
    @State private var warning = false

    var body: some View {
        Group {
            if let message {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    Label(L(message), systemImage: warning ? "exclamationmark.arrow.triangle.2.circlepath" : "arrow.uturn.backward.circle.fill")
                        .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                    HStack {
                        if !warning {
                        Button { dontShow.toggle() } label: {
                            Label(L("Don't show this for a month"), systemImage: dontShow ? "checkmark.square.fill" : "square")
                                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                        }
                        .buttonStyle(.plain).frame(minHeight: 44)
                        .accessibilityIdentifier("deleted-dont-show")
                        .accessibilityValue(dontShow ? "on" : "off")
                        }
                        Spacer(minLength: 8)
                        Button(L("OK")) {
                            if dontShow { DeletedNote.snoozeForAMonth() }
                            withAnimation { self.message = nil }
                        }
                        .font(HandyFont.bodyStrong).frame(minWidth: 44, minHeight: 44)
                        .accessibilityIdentifier("deleted-ok")
                    }
                }
                .padding(HandySpacing.s12)
                .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
                .padding(.horizontal, HandySpacing.gutter).padding(.bottom, 90)
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .accessibilityIdentifier("deleted-banner")
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .filesDeleted)) { n in
            guard let text = n.object as? String else { return }
            dontShow = false; warning = false
            withAnimation { message = text }
        }
        .onReceive(NotificationCenter.default.publisher(for: .recordingKept)) { n in
            guard let text = n.object as? String else { return }
            dontShow = false; warning = true
            withAnimation { message = text }
        }
        .onReceive(NotificationCenter.default.publisher(for: .contactCameBack)) { n in
            guard let text = n.object as? String else { return }
            dontShow = false; warning = true
            withAnimation { message = text }
        }
    }
}

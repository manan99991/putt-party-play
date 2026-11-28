import SwiftUI

/// A page's Done, pinned above the content so it never scrolls away.
///
/// 28 Nov (Manan's recording, then the UI test's own screenshots): the toolbar's Done went off screen as soon as the
/// page was scrolled down to CSV / Open in Numbers — before the Share sheet even opened — and nothing brought it back.
/// Done here is part of the page, not the navigation bar, so it is always on screen and always tappable.
struct PinnedDone: ViewModifier {
    var title: String = "Done"
    let action: () -> Void

    func body(content: Content) -> some View {
        content
            .toolbar(.hidden, for: .navigationBar)
            .safeAreaInset(edge: .top, spacing: 0) {
                HStack {
                    Button(action: action) {
                        Text(L(title)).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
                            .padding(.horizontal, 18).frame(minHeight: 44)
                            .background(.ultraThinMaterial, in: Capsule())
                            .contentShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(L(title))
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, HandySpacing.gutter).padding(.vertical, 6)
            }
    }
}

extension View {
    /// Done that stays at the top of the page however far it scrolls (see PinnedDone).
    func pinnedDone(_ title: String = "Done", action: @escaping () -> Void) -> some View {
        modifier(PinnedDone(title: title, action: action))
    }
}

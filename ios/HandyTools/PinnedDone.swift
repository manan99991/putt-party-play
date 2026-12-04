import SwiftUI

/// A page's Done, pinned above the content so it never scrolls away.
///
/// 28 Nov (Manan's recording, then the UI test's own screenshots): the toolbar's Done went off screen as soon as the
/// page was scrolled down to CSV / Open in Numbers — before the Share sheet even opened — and nothing brought it back.
/// Done here is part of the page, not the navigation bar, so it is always on screen and always tappable.
struct PinnedDone: ViewModifier {
    var title: String = "Done"
    let action: () -> Void
    /// Taps that reached Done, shown to UI tests as the button's value (28 Nov: a tap on Done didn't close the
    /// table result, and the test couldn't tell a missed tap from a close that did nothing).
    @State private var taps = 0
    /// Raw touches that landed on Done's row, whether or not the Button fired (UI-test builds only): a touch with no
    /// tap means the Button swallowed it; no touch at all means something above the page caught it.
    @State private var touches = 0
    @State private var onScreen = false

    func body(content: Content) -> some View {
        // 29 Nov: as a safeAreaInset the page scrolled UNDER Done, and once scrolled a finger tap on Done never arrived
        // (the UI test's tap left "taps 0 touches 0"). Done now sits above the page in its own row, so nothing is ever
        // underneath it.
        VStack(spacing: 0) {
                HStack {
                    Button {
                        taps += 1
                        action()
                        // If dismiss() left the page up, the navigation stack closes the top page itself.
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) {
                            if onScreen { NotificationCenter.default.post(name: .closeTopPage, object: nil) }
                        }
                    } label: {
                        // 4 Dec (Manan: "one shows Done and the other a back arrow — be consistent"): the same round back
                        // arrow as every tool page, top left. Still reads "Done" to VoiceOver and the UI tests.
                        Image(systemName: "chevron.left").font(.system(size: 20, weight: .semibold)).foregroundStyle(HandyColor.textPrimary)
                            .frame(width: 52, height: 52)
                            .background(.regularMaterial, in: Circle())
                            .overlay(Circle().stroke(HandyColor.border, lineWidth: 0.5))
                            .shadow(color: .black.opacity(0.08), radius: 6, y: 2)
                            .contentShape(Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(L(title))
                    .accessibilityValue(Launch.uitest ? "taps \(taps) touches \(touches)" : "")
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, HandySpacing.gutter).padding(.vertical, 6)
                .simultaneousGesture(DragGesture(minimumDistance: 0).onEnded { _ in if Launch.uitest { touches += 1 } })
                .zIndex(1)
            content.frame(maxHeight: .infinity)
        }
            .background(Ground())
            .toolbar(.hidden, for: .navigationBar)
            .onAppear { onScreen = true }
            .onDisappear { onScreen = false }
    }
}

extension View {
    /// Done that stays at the top of the page however far it scrolls (see PinnedDone).
    func pinnedDone(_ title: String = "Done", action: @escaping () -> Void) -> some View {
        modifier(PinnedDone(title: title, action: action))
    }
}

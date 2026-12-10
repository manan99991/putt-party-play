import UIKit

/// App-wide "tap anywhere outside a text field to put the keyboard away" (Manan, 10 Dec: on every screen).
/// One tap recognizer per window, which never cancels touches and recognizes alongside SwiftUI's own gestures,
/// so buttons, lists and scrolling work exactly as before. Taps on a text field or text view are left alone so
/// placing the cursor still works.
///
/// 10 Dec fix: the first version installed once at launch and gave up if the window wasn't ready yet, so on some
/// launches it never worked. Now it installs on every window as each scene becomes active, and again on each
/// keyboard show, so it can't be missed.
@MainActor
final class KeyboardDismiss: NSObject, UIGestureRecognizerDelegate {
    static let shared = KeyboardDismiss()
    private var started = false
    private let marker = "tenzy.keyboard.dismiss"

    @objc private func dismiss() {
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }

    func install() {
        attachAll()
        guard !started else { return }
        started = true
        let nc = NotificationCenter.default
        for name in [UIScene.didActivateNotification, UIWindow.didBecomeKeyNotification, UIResponder.keyboardWillShowNotification] {
            nc.addObserver(forName: name, object: nil, queue: .main) { _ in MainActor.assumeIsolated { KeyboardDismiss.shared.attachAll() } }
        }
    }

    private func attachAll() {
        for scene in UIApplication.shared.connectedScenes {
            guard let ws = scene as? UIWindowScene else { continue }
            for window in ws.windows where !(window.gestureRecognizers ?? []).contains(where: { $0.name == marker }) {
                let tap = UITapGestureRecognizer(target: self, action: #selector(dismiss))
                tap.name = marker
                tap.cancelsTouchesInView = false
                tap.delaysTouchesBegan = false
                tap.delaysTouchesEnded = false
                tap.delegate = self
                window.addGestureRecognizer(tap)
            }
        }
    }

    // Recognize together with every other gesture (SwiftUI buttons, scroll views, lists).
    nonisolated func gestureRecognizer(_ g: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }

    /// Not for taps on something you type into: those place the cursor instead.
    nonisolated func gestureRecognizer(_ g: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
        MainActor.assumeIsolated {
            var v = touch.view
            while let cur = v {
                if cur is UITextField || cur is UITextView || cur is UISearchBar { return false }
                v = cur.superview
            }
            return true
        }
    }
}

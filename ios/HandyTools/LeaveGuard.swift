import SwiftUI
import UIKit

/// When something was last saved, shared or put in Results: work from before that isn't lost by closing its page.
@MainActor enum SavedMark {
    private(set) static var at = Date.distantPast
    static func now() { at = Date() }
}

/// Closing a page that holds work nobody saved asks first, whichever way it's closed: the X, Cancel or Close, or a swipe down on a sheet.
/// 24 Dec: a receipt that had been photographed and read was gone with one swipe. Tools that keep their work by themselves (`keepsWork`,
/// a kept draft) don't ask: nothing is lost there, and it's all back when the tool is opened again.
@MainActor final class LeaveGuard: ObservableObject {
    @Published var asking = false
    fileprivate var has = false
    fileprivate var since = Date.distantFuture
    fileprivate var go: () -> Void = {}
    var holds: Bool { has && since > SavedMark.at }
    /// Leaves, after asking when there's something to lose.
    func leave(_ go: @escaping () -> Void) { if holds { self.go = go; asking = true } else { go() } }
}
private struct LeaveGuardKey: EnvironmentKey { static let defaultValue: LeaveGuard? = nil }
extension EnvironmentValues { var leaveGuard: LeaveGuard? { get { self[LeaveGuardKey.self] } set { self[LeaveGuardKey.self] = newValue } } }

private struct StartAgainKey: EnvironmentKey { nonisolated(unsafe) static let defaultValue: (() -> Void)? = nil }
extension EnvironmentValues {
    /// Opens this tool's page as new. nil where a page isn't a tool's own.
    var startAgain: (() -> Void)? { get { self[StartAgainKey.self] } set { self[StartAgainKey.self] = newValue } }
}

private struct AsksBeforeLeaving: ViewModifier {
    let has: Bool, change: AnyHashable, close: (() -> Void)?, given: LeaveGuard?
    @StateObject private var mine = LeaveGuard()
    @Environment(\.dismiss) private var dismiss
    private var g: LeaveGuard { given ?? mine }
    func body(content: Content) -> some View {
        content
            .environment(\.leaveGuard, g)
            .interactiveDismissDisabled(has)
            .background(SwipeAsk(on: has) { g.leave { (close ?? { dismiss() })() } })
            .onChange(of: has, initial: true) { _, on in g.has = on; if on { g.since = Date() } }
            .onChange(of: change) { _, _ in g.since = Date() }
            .modifier(LeaveQuestion(g: g))
    }
}
private struct LeaveQuestion: ViewModifier {
    @ObservedObject var g: LeaveGuard
    func body(content: Content) -> some View {
        content.alert(L("Leave without saving?"), isPresented: $g.asking) {
            Button(L("Leave"), role: .destructive) { g.go() }
            Button(L("Stay"), role: .cancel) {}
        } message: { Text(L("What you did here isn't saved yet. If you leave now, it's gone.")) }
    }
}
extension View {
    /// `has`: there's something here that would be lost. `change`: what it is, so a change after a save counts again. `close`: how this page
    /// closes, when it isn't simply dismissed. `with`: the page's own guard, when its Close button lives in the same view.
    func asksBeforeLeaving(_ has: Bool, change: AnyHashable = 0, with g: LeaveGuard? = nil, close: (() -> Void)? = nil) -> some View {
        modifier(AsksBeforeLeaving(has: has, change: change, close: close, given: g))
    }
}

/// A swipe down on a sheet that may not go: SwiftUI only lets it spring back, so the sheet's own controller is asked to tell.
private struct SwipeAsk: UIViewControllerRepresentable {
    let on: Bool, tried: () -> Void
    func makeUIViewController(context: Context) -> Watcher { Watcher() }
    func updateUIViewController(_ v: Watcher, context: Context) { v.on = on; v.tried = tried; v.hook() }
    static func dismantleUIViewController(_ v: Watcher, coordinator: ()) { v.unhook() }

    final class Watcher: UIViewController {
        var on = false, tried: () -> Void = {}
        private var relay: Relay?
        private weak var hooked: UIPresentationController?
        override func viewDidAppear(_ animated: Bool) { super.viewDidAppear(animated); hook() }
        func hook() {
            guard relay == nil, view.window != nil else { return }
            var top: UIViewController = self; while let p = top.parent { top = p }
            guard top.presentingViewController != nil, let c = top.presentationController else { return }
            let r = Relay(first: c.delegate) { [weak self] in guard let self, self.on, self.view.window != nil else { return false }; self.tried(); return true }
            relay = r; hooked = c; c.delegate = r
        }
        func unhook() { if let c = hooked, c.delegate === relay { c.delegate = relay?.first }; relay = nil }
    }
    /// Everything SwiftUI's own delegate answers goes on to it; only "someone tried to swipe it away" is answered here.
    final class Relay: NSObject, UIAdaptivePresentationControllerDelegate {
        let first: UIAdaptivePresentationControllerDelegate?, tried: () -> Bool
        init(first: UIAdaptivePresentationControllerDelegate?, tried: @escaping () -> Bool) { self.first = first; self.tried = tried }
        func presentationControllerDidAttemptToDismiss(_ c: UIPresentationController) { if !tried() { first?.presentationControllerDidAttemptToDismiss?(c) } }
        override func responds(to s: Selector!) -> Bool { super.responds(to: s) || (first?.responds(to: s) ?? false) }
        override func forwardingTarget(for s: Selector!) -> Any? { first?.responds(to: s) == true ? first : super.forwardingTarget(for: s) }
    }
}

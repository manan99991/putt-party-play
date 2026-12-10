import UIKit
import StoreKit

/// Apple's own "Enjoying Tenzy?" stars (9 Dec, Manan): asked after the person's 1st successful result, then the 10th,
/// 20th, 30th and every tenth after, and right after they subscribe to Pro. Only Apple's own prompt is used, and Apple
/// decides whether it actually shows (at most three times a year, never again once they've rated this version), so
/// someone who already rated is never nagged. Never on launch, never mid-task: a beat after the result is on screen.
/// The milestone rule is pure, so it's unit-tested.
enum RatingAsk {
    static let madeKey = "rating.made", askedAtKey = "rating.askedAt"

    /// True when the `made`-th successful result is a milestone that hasn't been asked at yet.
    static func shouldAsk(made: Int, lastAskedAt: Int) -> Bool {
        guard made > lastAskedAt else { return false }
        return made == 1 || (made >= 10 && made % 10 == 0)
    }

    /// A tool finished with a good result while the person was in the app. Counts it, and asks at a milestone.
    @MainActor static func madeSomething() {
        guard !Launch.uitest, !Launch.screenshots else { return }
        let d = UserDefaults.standard
        let made = d.integer(forKey: madeKey) + 1
        d.set(made, forKey: madeKey)
        guard shouldAsk(made: made, lastAskedAt: d.integer(forKey: askedAtKey)) else { return }
        d.set(made, forKey: askedAtKey)
        ask(after: 1.6)   // the result lands first
    }

    /// They just subscribed: a happy moment, so Apple's stars follow the "Welcome to Pro" beat.
    @MainActor static func subscribed() {
        guard !Launch.uitest, !Launch.screenshots else { return }
        ask(after: 2.0)
    }

    /// Kept for the Save/Share buttons: saving isn't counted separately (the result was already counted when made).
    @MainActor static func keptSomething() {}

    static func noteLaunch() {}

    @MainActor private static func ask(after delay: Double) {
        DispatchQueue.main.asyncAfter(deadline: .now() + delay) {
            guard UIApplication.shared.applicationState == .active,
                  let scene = UIApplication.shared.connectedScenes
                    .first(where: { $0.activationState == .foregroundActive }) as? UIWindowScene else { return }
            AppStore.requestReview(in: scene)
        }
    }
}

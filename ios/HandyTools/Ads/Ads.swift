import SwiftUI
import UIKit
import GoogleMobileAds
import UserMessagingPlatform

// Ads — Google AdMob (publisher pub-2132194732587652). Re-introduced Dec 2026 (owner: AdMob first, free tier only).
//
// AD SAFETY (docs/rulebook.md §1 — protects the AdMob account):
// - LIVE ad units serve ONLY in a real production build (production App Store receipt). Debug, TestFlight and App
//   Store review (all sandbox receipts) use Google's TEST units, so no one ever taps their own live ads — the #1
//   cause of AdMob bans (invalid traffic).
// - Ads show ONLY on the free tier. A genuine subscriber — Pro OR inside the 7-day trial (both set Premium.isActive) —
//   never sees one. (We deliberately check Premium.isActive, the REAL entitlement, not StoreManager.isPremium, which
//   is force-unlocked in test builds so testers can open every tool.)
// - Interstitials fire only at a natural break, after an action completes — never on launch — capped at one / 3 min.
// - Rewarded is strictly opt-in. The banner unit is configured but NEVER placed into a screen (clean-UI rule).
// - Ads are fully disabled under -uitest / -screenshots, so the CI smoke / freeze gates never see an ad SDK.
// - AdMob is the only network; it would be first if any other were ever added.

enum AdConfig {
    /// MASTER SWITCH — the ONE place that turns ads on. Default OFF: AdMob is fully wired but ships DORMANT, so
    /// there are zero ads in TestFlight and production today. While false the Google Mobile Ads SDK is NEVER
    /// initialized (no cold-launch cost, no UMP prompt, no banner/interstitial/rewarded, no ad requests).
    /// To turn ads on later: flip this to `true` and ship a build. (This app has no remote-config path, so the
    /// flip needs a rebuild; everything else — IDs, gating, SKAdNetwork, UMP — is already in place.)
    static let masterEnabled = false   // ads held off for now (Manan, 21 Dec); BannerAd + SDK stay wired for later

    /// Also set in Info.plist as GADApplicationIdentifier.
    static let appID = "ca-app-pub-2132194732587652~5747520112"
    /// Configured per the owner's spec but never placed into a tool screen (clean-UI rule).
    static let bannerLive = "ca-app-pub-2132194732587652/4478670471"
    private static let interstitialLive = "ca-app-pub-2132194732587652/1852507137"
    private static let rewardedLive = "ca-app-pub-2132194732587652/8226343795"
    // Google's public TEST units — used in every Debug / TestFlight / review build.
    static let bannerTest = "ca-app-pub-3940256099942544/2934735716"
    private static let interstitialTest = "ca-app-pub-3940256099942544/4411468910"
    private static let rewardedTest = "ca-app-pub-3940256099942544/1712485313"
    /// Real ads only in a true production build; test ads in Debug/TestFlight/review (AppEnv.isTestBuild).
    static var useTestAds: Bool { AppEnv.isTestBuild }
    static var interstitial: String { useTestAds ? interstitialTest : interstitialLive }
    static var rewarded: String { useTestAds ? rewardedTest : rewardedLive }
}

@MainActor
private func topViewController() -> UIViewController? {
    let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
    let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first
    var vc = scene?.windows.first(where: { $0.isKeyWindow })?.rootViewController ?? scene?.keyWindow?.rootViewController
    while let presented = vc?.presentedViewController { vc = presented }
    return vc
}

/// Starts the ad stack once: UMP (EU/UK) consent FIRST, then the SDK, then a preload. All guarded; never blocks UI.
@MainActor
enum AdsBootstrap {
    private static var started = false
    private static var sdkReady = false

    /// Ads only when the master switch is ON, on the free tier, and never during UI tests / screenshot runs.
    /// When the master switch is OFF this is false, so start() returns before touching the ad SDK (zero launch cost).
    static var allowed: Bool { AdConfig.masterEnabled && !Launch.uitest && !Launch.screenshots && !Premium.isActive }
    static var isReady: Bool { sdkReady }

    static func start() {
        guard !started else { return }
        started = true
        guard allowed else { return }
        // 1) Refresh consent info, 2) present the UMP form if required, 3) start the SDK once ads may be requested.
        ConsentInformation.shared.requestConsentInfoUpdate(with: RequestParameters()) { _ in
            ConsentForm.loadAndPresentIfRequired(from: topViewController()) { _ in
                if ConsentInformation.shared.canRequestAds { startSDK() }
            }
        }
    }

    private static func startSDK() {
        guard !sdkReady else { return }
        sdkReady = true
        MobileAds.shared.start { _ in
            Interstitials.shared.preload()
            Rewarded.shared.load()
        }
    }
}

/// A non-blocking bottom banner. It sits above the tab bar, so the page content insets up by its height and nothing is
/// covered. It stays ZERO height until a real ad actually loads (so there's never an empty gap), and shows nothing at all
/// for Pro, under UI tests/screenshots, or while ads are off — so the app reads identically with or without ads.
struct BannerAd: View {
    @State private var loaded = false
    var body: some View {
        if AdsBootstrap.allowed {
            BannerStrip(loaded: $loaded)
                .frame(height: loaded ? 50 : 0)
                .frame(maxWidth: .infinity)
                .clipped()
                .accessibilityHidden(true)
        }
    }
}

private struct BannerStrip: UIViewRepresentable {
    @Binding var loaded: Bool
    func makeCoordinator() -> Coordinator { Coordinator(loaded: $loaded) }
    func makeUIView(context: Context) -> BannerView {
        let v = BannerView(adSize: AdSizeBanner)   // standard 320×50 anchored banner
        v.adUnitID = AdConfig.useTestAds ? AdConfig.bannerTest : AdConfig.bannerLive
        v.rootViewController = topViewController()
        v.delegate = context.coordinator
        v.load(Request())
        return v
    }
    func updateUIView(_ v: BannerView, context: Context) {
        if v.rootViewController == nil { v.rootViewController = topViewController() }
    }
    @MainActor final class Coordinator: NSObject, BannerViewDelegate {
        let loaded: Binding<Bool>
        init(loaded: Binding<Bool>) { self.loaded = loaded }
        func bannerViewDidReceiveAd(_ bannerView: BannerView) { loaded.wrappedValue = true }
        func bannerView(_ bannerView: BannerView, didFailToReceiveAdWithError error: Error) { loaded.wrappedValue = false }
    }
}

/// Interstitial at natural breaks only (call sites fire this AFTER an action, never on launch), capped at one / 3 min.
@MainActor
final class Interstitials: NSObject, FullScreenContentDelegate {
    static let shared = Interstitials()
    private var ad: InterstitialAd?
    private var loading = false
    private var lastShown = Date.distantPast
    private let gap: TimeInterval = 180   // rulebook §1: at most one interstitial every 3 minutes

    func preload() {
        guard AdsBootstrap.allowed, AdsBootstrap.isReady, !loading, ad == nil else { return }
        loading = true
        InterstitialAd.load(with: AdConfig.interstitial, request: Request()) { [weak self] loaded, _ in
            guard let self else { return }
            self.loading = false
            self.ad = loaded
            self.ad?.fullScreenContentDelegate = self
        }
    }

    func showIfReady() {
        guard AdsBootstrap.allowed, let ad, Date().timeIntervalSince(lastShown) >= gap, let vc = topViewController() else { preload(); return }
        lastShown = Date()
        self.ad = nil
        ad.present(from: vc)
    }

    func adDidDismissFullScreenContent(_ ad: FullScreenPresentingAd) { preload() }
    func ad(_ ad: FullScreenPresentingAd, didFailToPresentFullScreenContentWithError error: Error) { self.ad = nil; preload() }
}

/// Rewarded — strictly opt-in. Call show() from a "watch to earn" control; the handler fires with the earned result.
@MainActor
final class Rewarded: NSObject, FullScreenContentDelegate {
    static let shared = Rewarded()
    private var ad: RewardedAd?
    private var loading = false
    private var pending: ((Bool) -> Void)?
    private var earned = false

    func load() {
        guard AdsBootstrap.allowed, AdsBootstrap.isReady, !loading, ad == nil else { return }
        loading = true
        RewardedAd.load(with: AdConfig.rewarded, request: Request()) { [weak self] loaded, _ in
            guard let self else { return }
            self.loading = false
            self.ad = loaded
            self.ad?.fullScreenContentDelegate = self
        }
    }

    var isReady: Bool { AdsBootstrap.allowed && ad != nil }

    func show(_ onReward: @escaping (Bool) -> Void) {
        guard AdsBootstrap.allowed, let ad, let vc = topViewController() else { load(); onReward(false); return }
        pending = onReward
        earned = false
        self.ad = nil
        ad.present(from: vc) { [weak self] in self?.earned = true }
    }

    func adDidDismissFullScreenContent(_ ad: FullScreenPresentingAd) {
        let cb = pending; pending = nil
        cb?(earned)
        load()
    }
    func ad(_ ad: FullScreenPresentingAd, didFailToPresentFullScreenContentWithError error: Error) {
        let cb = pending; pending = nil
        cb?(false)
        load()
    }
}

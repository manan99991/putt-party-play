import SwiftUI

// No ads in this build (Manan, 21 Dec: "we are keeping ads out of this build"). There is no ad SDK, no advertising
// identifier and no tracking prompt anywhere in the app, so the listing, the privacy policy and the App Privacy answers
// can all say so. These are empty stand-ins so the places an ad could sit keep compiling.
// The finished AdMob version (SDK packages, consent form, Info.plist keys, SKAdNetwork list) is commit 9aa951af:
// ios/HandyTools/Ads/Ads.swift and ios/project.yml. Before it comes back, docs/rulebook.md sections 1 and 2 apply:
// the listing, policy, App Privacy answers and reviewer notes change in the same submission.

/// Draws nothing.
struct BannerAd: View {
    var body: some View { EmptyView() }
}

@MainActor
final class Interstitials {
    static let shared = Interstitials()
    func showIfReady() {}
}

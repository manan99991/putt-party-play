package com.handytools.app.ads

/* Ads — Google AdMob (publisher pub-2132194732587652). Re-introduced Dec 2026 (owner: AdMob first, free tier only).

   AD SAFETY (docs/rulebook.md §1 — protects the AdMob account):
   - LIVE ad units serve ONLY in a production (release) build. Debug/TestFlight builds use Google's TEST units, so no
     one ever taps their own live ads (the #1 cause of AdMob bans — invalid traffic).
   - Ads show ONLY on the free tier. Pro subscribers AND anyone in the 7-day trial are both reported by
     billing.isPremium, so neither ever sees an ad. INTERNAL_UNLOCK builds also report premium => no ads.
   - Interstitials fire only at a natural break, AFTER an action completes — never on launch — capped at one / 3 min.
   - Rewarded is strictly opt-in (the player chooses to watch).
   - The BANNER unit is configured but NEVER placed into a screen (clean-UI rule); BannerAd stays an inert spacer.
   - AdMob is the only ad network; it would be first if any other were ever added. */

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.handytools.app.BuildConfig
import com.handytools.app.HandyApp

/** Provided by MainActivity so any screen can open the paywall (the former "Remove ads" tap). */
val LocalRemoveAds = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Every AdMob id in one place. Live units serve only in a release build; debug/TestFlight use Google test units. */
object AdConfig {
    /** MASTER SWITCH — the ONE place that turns ads on. Default OFF: AdMob is fully wired but ships DORMANT (zero
     *  ads anywhere today). While false the Mobile Ads SDK is NEVER initialized (no startup cost, no UMP prompt,
     *  no ad requests). To turn ads on later: flip this to true and ship a build (no remote-config path in this app). */
    const val MASTER_ENABLED = false

    // Application id — also set in AndroidManifest meta-data com.google.android.gms.ads.APPLICATION_ID.
    const val APP_ID = "ca-app-pub-2132194732587652~9873954034"
    private const val LIVE_INTERSTITIAL = "ca-app-pub-2132194732587652/6086752262"
    private const val LIVE_REWARDED = "ca-app-pub-2132194732587652/2119587091"
    /** Configured per the owner's spec but never placed into a screen (clean-UI rule). */
    @Suppress("unused") const val LIVE_BANNER = "ca-app-pub-2132194732587652/7121824300"

    // Google's public TEST units — used in every debug/non-production build (never shipped live).
    private const val TEST_INTERSTITIAL = "ca-app-pub-3940256099942544/1033173712"
    private const val TEST_REWARDED = "ca-app-pub-3940256099942544/5224354917"
    @Suppress("unused") const val TEST_BANNER = "ca-app-pub-3940256099942544/6300978111"

    /** Real ads in production/release, test ads in debug/TestFlight only — guarded by build config, never hardcoded. */
    val useTestAds: Boolean get() = BuildConfig.DEBUG
    val interstitial: String get() = if (useTestAds) TEST_INTERSTITIAL else LIVE_INTERSTITIAL
    val rewarded: String get() = if (useTestAds) TEST_REWARDED else LIVE_REWARDED
}

/** Renders nothing — the banner unit stays unplaced (clean-UI rule); kept so screens that call it still compile. */
@Composable
fun BannerAd(modifier: Modifier = Modifier, onRemoveAds: (() -> Unit)? = LocalRemoveAds.current) {
    Spacer(Modifier.fillMaxWidth().navigationBarsPadding())
}

/** Ads are allowed only when the master switch is ON and the user is on the free tier (billing.isPremium is true for
 *  Pro AND the 7-day trial AND internal builds). When the master switch is OFF the SDK is never initialized. */
private fun adsAllowed(): Boolean = AdConfig.MASTER_ENABLED && try { !HandyApp.instance.billing.isPremium.value } catch (e: Throwable) { false }

/** Runs UMP (EU/UK) consent, THEN starts the SDK, THEN preloads — once, from the first Activity. Never throws. */
object AdsManager {
    @Volatile private var started = false
    @Volatile private var mobileAdsReady = false

    fun start(activity: Activity) {
        if (started) return
        started = true
        if (!adsAllowed()) return   // Pro / trial / internal: never init the ad SDK or request consent
        try {
            val info = UserMessagingPlatform.getConsentInformation(activity)
            val params = ConsentRequestParameters.Builder().build()
            info.requestConsentInfoUpdate(activity, params, {
                // Consent form (if the user is in a region that requires it) BEFORE any ad loads.
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { _ ->
                    if (info.canRequestAds()) initMobileAds(activity)
                }
            }, { /* consent update failed — do not request ads this session */ })
            if (info.canRequestAds()) initMobileAds(activity)   // returning user who already consented
        } catch (e: Throwable) { /* best-effort; the game/app keeps running regardless */ }
    }

    private fun initMobileAds(ctx: Context) {
        if (mobileAdsReady) return
        mobileAdsReady = true
        try {
            MobileAds.initialize(ctx.applicationContext) {
                Interstitials.preload(ctx)
                Rewarded.load(ctx)
            }
        } catch (e: Throwable) { mobileAdsReady = false }
    }

    fun ready(): Boolean = mobileAdsReady
}

/** Interstitial at natural breaks only (call sites fire this AFTER an action, never on launch), capped at one / 3 min. */
object Interstitials {
    private var ad: InterstitialAd? = null
    private var loading = false
    private var lastShown = 0L
    private const val GAP_MS = 3 * 60 * 1000L   // rulebook §1: at most one interstitial every 3 minutes

    fun preload(ctx: Context) {
        (ctx as? Activity)?.let { AdsManager.start(it) }   // first touch from MainActivity kicks off consent + init
        if (!adsAllowed() || !AdsManager.ready() || loading || ad != null) return
        loading = true
        InterstitialAd.load(ctx.applicationContext, AdConfig.interstitial, AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(loaded: InterstitialAd) { ad = loaded; loading = false }
                override fun onAdFailedToLoad(err: LoadAdError) { ad = null; loading = false }
            })
    }

    fun showIfReady(activity: Activity) {
        if (!adsAllowed()) return
        val now = System.currentTimeMillis()
        val a = ad
        if (a == null || now - lastShown < GAP_MS) { preload(activity); return }
        a.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { ad = null; preload(activity) }
            override fun onAdFailedToShowFullScreenContent(e: AdError) { ad = null; preload(activity) }
        }
        lastShown = now
        a.show(activity)
    }
}

/** Rewarded — strictly opt-in. Call show() from a "watch to earn" control; onReward(true) once the reward is earned. */
object Rewarded {
    private var ad: RewardedAd? = null
    private var loading = false

    fun load(ctx: Context) {
        if (!adsAllowed() || !AdsManager.ready() || loading || ad != null) return
        loading = true
        RewardedAd.load(ctx.applicationContext, AdConfig.rewarded, AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(loaded: RewardedAd) { ad = loaded; loading = false }
                override fun onAdFailedToLoad(err: LoadAdError) { ad = null; loading = false }
            })
    }

    fun isReady(): Boolean = adsAllowed() && ad != null

    fun show(activity: Activity, onReward: (Boolean) -> Unit) {
        if (!adsAllowed()) { onReward(false); return }
        val a = ad
        if (a == null) { load(activity); onReward(false); return }
        var earned = false
        a.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { ad = null; load(activity); onReward(earned) }
            override fun onAdFailedToShowFullScreenContent(e: AdError) { ad = null; load(activity); onReward(false) }
        }
        a.show(activity) { earned = true }
    }
}

package com.handytools.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.handytools.app.tools.scancsv.ScanCsvScreen
import com.handytools.app.tools.invoice.QuickInvoiceScreen
import com.handytools.app.tools.receipts.ReceiptKeeperScreen
import com.handytools.app.tools.gifmaker.GifMakerScreen
import com.handytools.app.tools.parked.ParkedScreen
import com.handytools.app.tools.hearing.HearingBoostScreen
import com.handytools.app.tools.lens.LensScreen
import com.handytools.app.tools.memory.MemoryScreen
import com.handytools.app.tools.sorted.SortedScreen
import com.handytools.app.tools.storage.StorageScreen
import com.handytools.app.tools.myphone.MyPhoneScreen
import com.handytools.app.tools.texttools.TextToolsScreen
import com.handytools.app.tools.wallet.WalletScreen
import com.handytools.app.tools.quick.QuickButtonsScreen
import com.handytools.app.tools.shortcut.WebShortcutScreen
import com.handytools.app.ui.HandyTheme
import com.handytools.app.ui.HomeScreen
import com.handytools.app.ui.GroupScreen
import com.handytools.app.ui.SCANSORT_TOOLS
import com.handytools.app.ui.MORE_TOOLS
import com.handytools.app.ui.TOOLS
import com.handytools.app.ui.Onboarding
import com.handytools.app.ui.OnboardingScreen
import com.handytools.app.ui.PrivacyScreen
import com.handytools.app.ui.SettingsScreen
import com.handytools.app.ui.PaywallScreen

/** Lets a tool open another tool's route (e.g. Instruments → the folded-in Flashlight). Mirrors
 *  LocalOpenPaywall; null when no navigator is in scope. */
val LocalOpenTool = androidx.compose.runtime.staticCompositionLocalOf<((String) -> Unit)?> { null }

class MainActivity : ComponentActivity() {

    private var sharedUrl by mutableStateOf<String?>(null)
    // A file handed to us by another app ("Open with" / share) → opened in the universal File Viewer.
    private var sharedFileUri by mutableStateOf<android.net.Uri?>(null)
    // Text or a link shared to Tenzy, and the type of a shared file: both go to "pick a tool to run on it".
    private var sharedText by mutableStateOf<String?>(null)
    private var sharedMime by mutableStateOf<String?>(null)
    // A route delivered to an already-running activity (singleTop reuse → onNewIntent, e.g. a deep
    // link while the app is open). onCreate handles the cold-start route via startDestination; this
    // state carries a warm route into the composition so it actually navigates instead of being
    // dropped. Observed by a LaunchedEffect inside setContent.
    private var pendingRoute by mutableStateOf<String?>(null)

    // Google Play's update step. It is asked for once each time the app is opened from cold; a person who backs out of
    // it can still use the app (a failed download must never lock anyone out) and is asked again next time.
    private val updateStep = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()) { }
    private var updateAsked = false

    /**
     * If Play has a newer build, show its full-screen update step. Also picks an update back up if the app was left
     * while one was downloading. Does nothing when the app didn't come from Play (a test install, a screenshot run).
     */
    private fun checkForUpdate() {
        try {
            val manager = com.google.android.play.core.appupdate.AppUpdateManagerFactory.create(this)
            val options = com.google.android.play.core.appupdate.AppUpdateOptions.newBuilder(com.google.android.play.core.install.model.AppUpdateType.IMMEDIATE).build()
            manager.appUpdateInfo.addOnSuccessListener { info ->
                val state = info.updateAvailability()
                val underway = state == com.google.android.play.core.install.model.UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                val fresh = state == com.google.android.play.core.install.model.UpdateAvailability.UPDATE_AVAILABLE &&
                    info.isUpdateTypeAllowed(com.google.android.play.core.install.model.AppUpdateType.IMMEDIATE) && !updateAsked
                if (underway || fresh) {
                    updateAsked = true
                    runCatching { manager.startUpdateFlowForResult(info, updateStep, options) }
                }
            }
        } catch (_: Throwable) { }
    }

    /** Left the app (not just a permission question over it): anything listening or recording stops and lets the microphone go. */
    override fun onStop() {
        if (!isChangingConfigurations) com.handytools.app.tools.Mic.releaseAll()
        super.onStop()
    }

    override fun onPause() {
        RatingAsk.detach(this)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        RatingAsk.attach(this)
        // Never over a CI screenshot or QA route: those runs must show the app's own screens.
        if (intent?.getStringExtra("route") == null) checkForUpdate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        sharedUrl = extractSharedUrl(intent)
        sharedFileUri = extractFileUri(intent)
        sharedText = extractSharedText(intent)
        sharedMime = sharedType(intent)
        // 14 Dec: every file that comes in (Open with, Share, Share of several, any type) lands on the file page.
        // Coming back after the phone closed Tenzy to save memory: what was there before, kept on disk, not what first opened it.
        val arrived = com.handytools.app.tools.power.FileArrivals.from(intent)
        if (savedInstanceState == null) { if (com.handytools.app.tools.power.FileArrivals.uris.isEmpty()) com.handytools.app.tools.power.ArrivalsKept.clear(this) }
        else if (com.handytools.app.tools.power.FileArrivals.uris.isEmpty()) com.handytools.app.tools.power.FileArrivals.restore(this)
        if (arrived.isNotEmpty() && (savedInstanceState == null || com.handytools.app.tools.power.FileArrivals.uris.isEmpty())) com.handytools.app.tools.power.FileArrivals.give(arrived, intent?.type)
        intent.getStringExtra("tool")?.let { id ->                                   // a tapped tool reminder or "run on this new photo"
            com.handytools.app.tools.builder.ToolReminders.pendingPhoto = intent.getStringExtra("photo")?.let { android.net.Uri.parse(it) }?.takeIf { it.scheme == "content" }
            com.handytools.app.tools.builder.ToolReminders.pending = id
        }
        intent.getStringExtra("autorun")?.let { com.handytools.app.tools.autoruns.Autoruns.pendingReady = intent.getBooleanExtra("ready", false); com.handytools.app.tools.autoruns.Autoruns.pending = it }   // a tapped autorun notification
        importTool(intent)
        if (intent.getBooleanExtra("findBig", false)) com.handytools.app.tools.reclaim.ShrinkOpen.find = true   // a tapped "lots of big videos" reminder starts the search
        if (intent.hasExtra("doctab")) com.handytools.app.tools.power.DocsOpenTab.tab = intent.getIntExtra("doctab", 0)   // a tapped bill reminder opens the Scan tab
        val routeExtra = landing(intent.getStringExtra("route"))
        // Pro-preview unlock exists ONLY for the CI screenshot capture and is compiled out of
        // release builds, so a crafted intent can never grant entitlement on a shipped app.
        if (routeExtra == "homepro" && com.handytools.app.BuildConfig.DEBUG) HandyApp.instance.billing.setPreviewPremium(true)
        // A notification or shortcut for a Pro tool, tapped with the app closed, meets the same wall as one tapped with it open;
        // and an old shortcut to a page that's gone opens Home.
        if (savedInstanceState == null) com.handytools.app.tools.bin.DeletedNotice.message.value = null      // left from before the app was closed
        val direct = routeExtra?.takeIf { it !in GONE && !com.handytools.app.ui.ToolGate.locked(it) }
        if (savedInstanceState == null && routeExtra != null && direct == null && routeExtra !in GONE) pendingRoute = routeExtra
        val startRoute = direct ?: if (routeExtra != null) "home" else if (arrived.isNotEmpty()) "fileoptions" else if (sharedText != null) "sharetool" else if (!Onboarding.seen(this)) "onboarding" else "home"

        setContent {
            // The nav controller is created OUTSIDE HandyTheme so it survives a theme switch: HandyTheme
            // rebuilds its content under key(theme) to re-skin every surface, and if the controller lived
            // inside that block a theme change would recreate it and bounce you back to home (which made
            // theme switches look like they did nothing). Hoisted here, the back stack is preserved.
            val nav = rememberNavController(); val full = remember { com.handytools.app.ui.FullPages() }
            // An old shortcut or alert can name a page this version doesn't have: Home opens instead of the app closing.
            fun go(r: String) { runCatching { nav.navigate(r) { launchSingleTop = true } }.onFailure { runCatching { nav.navigate("home") { launchSingleTop = true } } } }
            // iPhone-style payment wall: a Pro tool opened by a free user goes to its unlock screen
            // instead of the tool. One choke point so every path — grid, search, the Settings map,
            // group tiles and warm deep links — is covered.
            val openTool: (String) -> Unit = { r ->
                com.handytools.app.tools.autoruns.ToolDays.note(this@MainActivity, r)   // which days each tool is used: the habit an autorun offer is built on
                go(if (com.handytools.app.ui.ToolGate.locked(r)) "lock/$r" else r)
            }
            HandyTheme {
                androidx.compose.runtime.CompositionLocalProvider(
                    com.handytools.app.ui.LocalOpenPaywall provides { nav.navigate("paywall") },
                    LocalOpenTool provides { r: String -> openTool(r) },
                    com.handytools.app.ui.LocalFullPages provides full
                ) { com.handytools.app.ui.FullPageHost(full) {
                // A warm deep link (route delivered via onNewIntent) navigates here. launchSingleTop
                // avoids stacking duplicates when the same route is re-opened.
                LaunchedEffect(pendingRoute) {
                    pendingRoute?.let { r ->
                        com.handytools.app.tools.LookFirst.outside(this@MainActivity, samePage = nav.currentDestination?.route == r)
                        if (com.handytools.app.ui.ToolGate.locked(r)) go("lock/$r") else if (r !in GONE) go(r)
                        pendingRoute = null
                    }
                }
                // Tap any empty space while typing and the keyboard goes away, on every screen (10 Dec, Manan). Only taps
                // nothing else took (buttons, fields, lists keep theirs), so it never gets in the way.
                val focus = androidx.compose.ui.platform.LocalFocusManager.current
                val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                // Where the person is, told the moment it changes: files handed to a tool wait only for that tool, and
                // "2 of 5 · Next one" shows only on the page the five were picked on.
                androidx.compose.runtime.DisposableEffect(nav) {
                    val l = androidx.navigation.NavController.OnDestinationChangedListener { c, d, _ ->
                        com.handytools.app.tools.PickLine.page = c.currentBackStackEntry?.id; com.handytools.app.tools.LookFirst.here = c.currentBackStackEntry?.id; com.handytools.app.tools.ToolInbox.at(d.route)
                    }
                    nav.addOnDestinationChangedListener(l); onDispose { nav.removeOnDestinationChangedListener(l) }
                }
                androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                val line = com.handytools.app.tools.PickLine.showing != null
                // With the strip up, it stands on the phone's bar, so the page above leaves no second gap for it.
                androidx.compose.foundation.layout.Box(Modifier.weight(1f).then(if (line) Modifier.consumeWindowInsets(androidx.compose.foundation.layout.WindowInsets.navigationBars) else Modifier)) {
                NavHost(
                    nav, startDestination = startRoute,
                    modifier = Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val up = waitForUpOrCancellation(pass = PointerEventPass.Final)
                            if (up != null && !up.isConsumed) { focus.clearFocus(); keyboard?.hide() }
                        }
                    },
                    // Prompt 1 motion: push = slide-in ~24dp (6% of width) + fade over base
                    // (200ms, ease-out); exit fades (ease-in); pops mirror. Tokens: ui/Motion.kt.
                    // Test report TZ-10: both screens faded at once, so mid-way their text overlapped (the old screen showed
                    // through the new one). The old screen now leaves first, and the new one comes in just after.
                    enterTransition = { slideInHorizontally(animationSpec = tween(200, delayMillis = 70, easing = EaseOut)) { (it * 0.06f).toInt() } + fadeIn(animationSpec = tween(200, delayMillis = 70, easing = EaseOut)) },
                    exitTransition = { fadeOut(animationSpec = tween(80, easing = EaseIn)) },
                    popEnterTransition = { fadeIn(animationSpec = tween(200, delayMillis = 70, easing = EaseOut)) },
                    popExitTransition = { slideOutHorizontally(animationSpec = tween(80, easing = EaseIn)) { (it * 0.06f).toInt() } + fadeOut(animationSpec = tween(80, easing = EaseIn)) }
                ) {
                    composable("home") { HomeScreen(onOpen = { openTool(it) }) }
                    // CI screenshot route: home in Pro state (no ad strip) for the store split slide.
                    if (com.handytools.app.BuildConfig.DEBUG) composable("homepro") { HomeScreen(onOpen = { openTool(it) }) }
                    composable(
                        "lock/{route}",
                        arguments = listOf(androidx.navigation.navArgument("route") { type = androidx.navigation.NavType.StringType })
                    ) { entry ->
                        val r = entry.arguments?.getString("route") ?: ""
                        com.handytools.app.ui.ProLockScreen(
                            route = r,
                            onBack = { if (!nav.popBackStack()) nav.navigate("home") },
                            onPro = { nav.navigate("paywall") }
                        )
                    }
                    composable("onboarding") { OnboardingScreen(onDone = { Onboarding.markSeen(this@MainActivity); nav.navigate("home") { popUpTo("onboarding") { inclusive = true } } }, onSeePro = { nav.navigate("paywall") }) }
                    composable("settings") { SettingsScreen(onOpen = { openTool(it) }) }
                    composable("alltools") { com.handytools.app.ui.AllHelpersScreen(onOpen = { openTool(it) }, onBack = { if (!nav.popBackStack()) go("home") }) }
                    composable("privacy") { PrivacyScreen() }
                    composable("ask") { com.handytools.app.tools.ask.AskStuffScreen { r -> if (r == "sheets" || r == "results") { com.handytools.app.ui.HomeAsk.list = r; com.handytools.app.ui.HomeAsk.tab = 1; go("home") } else openTool(r) } }
                    composable("recentlydeleted") { UnderClock { com.handytools.app.tools.bin.RecentlyDeletedScreen() } }
                    if (com.handytools.app.BuildConfig.DEBUG) composable("onboarding2") { OnboardingScreen(startPage = 1, onDone = { nav.navigate("home") }, onSeePro = { nav.navigate("paywall") }) }
                    if (com.handytools.app.BuildConfig.DEBUG) composable("onboarding3") { OnboardingScreen(startPage = 2, onDone = { nav.navigate("home") }, onSeePro = { nav.navigate("paywall") }) }
                    composable("paywall") {
                        // Sheet over the home grid; dismissing pops back.
                        HomeScreen(onOpen = { openTool(it) })
                        PaywallScreen(onBack = { if (!nav.popBackStack()) nav.navigate("home") })
                    }
                    composable("quick") { QuickButtonsScreen() }
                    composable("shortcut") { WebShortcutScreen(initialUrl = sharedUrl) }
                    composable("scancsv") { ScanCsvScreen() }
                    composable("invoice") { QuickInvoiceScreen(onUpgrade = { nav.navigate("paywall") }) }
                    composable("receipts") { ReceiptKeeperScreen() }
                    composable("autoruns") { com.handytools.app.tools.autoruns.AutorunsScreen() }
                    composable("gifmaker") { GifMakerScreen() }
                    composable("animate") { com.handytools.app.tools.animate.AnimateScreen() }
                    composable("post") { com.handytools.app.tools.postit.PostItScreen() }
                    composable("beatreel") { com.handytools.app.tools.studio.BeatReelScreen() }
                    composable("trailer") { com.handytools.app.tools.studio.TrailerScreen() }
                    composable("funny") { com.handytools.app.tools.studio.FunnyScreen() }
                    composable("videofx") { com.handytools.app.tools.studio.VideoEffectsScreen() }
                    // --- Rebuilt 10-power-tool catalog routes (interim targets reuse existing
                    // screens until each merged tool is rebuilt; Capture is first in line). ---
                    // The 10 power tools (rebuilt to the approved prototype)
                    composable("fileviewer") { com.handytools.app.tools.power.FileViewerToolScreen(initialUri = sharedFileUri) }
                    composable("docs") { com.handytools.app.tools.power.DocsCaptureToolScreen() }
                    composable("converter") { com.handytools.app.tools.power.ConverterToolScreen() }
                    composable("codes") { com.handytools.app.tools.power.CodesToolScreen() }
                    composable("scrubber") { com.handytools.app.tools.power.ScrubberToolScreen() }
                    composable("media") { com.handytools.app.tools.power.MediaToolScreen() }
                    composable("cleanup") { com.handytools.app.tools.power.CleanupToolScreen() }
                    composable("reclaim") { com.handytools.app.tools.reclaim.ReclaimScreen() }
                    composable("voice") { com.handytools.app.tools.power.VoiceToolScreen() }
                    composable("instruments") { com.handytools.app.tools.power.InstrumentsToolScreen() }
                    composable("flashlight") { com.handytools.app.tools.power.FlashlightToolScreen() }
                    composable("safety") { com.handytools.app.tools.power.SafetyToolScreen() }
                    composable("share") { com.handytools.app.tools.power.ShareToolScreen() }
                    composable("parked") { ParkedScreen() }
                    composable("comicstrip") { com.handytools.app.tools.comic.ComicScreen() }
                    composable("faceemoji") { com.handytools.app.tools.faceemoji.FaceEmojiScreen() }
                    composable("meme") { com.handytools.app.tools.meme.MemeScreen() }
                    composable("collage") { com.handytools.app.tools.collage.CollageScreen() }
                    composable("billsplit") { com.handytools.app.tools.billsplit.BillSplitScreen() }
                    composable("subfinder") { com.handytools.app.tools.subfinder.SubFinderScreen() }
                    composable("parksign") { com.handytools.app.tools.parksign.ParkSignScreen() }
                    composable("inventory") { com.handytools.app.tools.inventory.HomeInventoryScreen() }
                    composable("fixit") { com.handytools.app.tools.fixit.FixItScreen() }
                    composable("details") { com.handytools.app.tools.details.DetailsScreen() }
                    composable("accident") { com.handytools.app.tools.accident.AccidentKitScreen() }
                    composable("terms") { com.handytools.app.tools.terms.TermsScreen() }
                    composable("findphone") { com.handytools.app.tools.findphone.FindPhoneScreen() }
                    composable("network") { com.handytools.app.tools.power.NetworkToolScreen() }
                    composable("identify") { com.handytools.app.tools.power.IdentifyToolScreen() }
                    composable("gpsdash") { com.handytools.app.tools.power.GpsDashboardToolScreen() }
                    composable("pricecheck") { com.handytools.app.tools.power.PriceCheckToolScreen() }
                    composable("stitch") { com.handytools.app.tools.power.StitchToolScreen() }
                    composable("colorvision") { com.handytools.app.tools.power.ColorVisionToolScreen() }
                    composable("procam") { com.handytools.app.tools.power.ProCameraToolScreen() }
                    composable("hearing") { HearingBoostScreen() }
                    // The iPhone's audio tools (tools/audio): one page each, plus the two menus of jobs.
                    composable("audioconvert") { com.handytools.app.tools.audio.AudioConvertScreen() }
                    composable("audiocompress") { com.handytools.app.tools.audio.AudioCompressScreen() }
                    composable("ringtone") { com.handytools.app.tools.audio.RingtoneScreen() }
                    composable("audioedit") { com.handytools.app.tools.audio.AudioEditScreen() }
                    composable("audiomix") { com.handytools.app.tools.audio.AudioMixScreen() }
                    composable("audioclean") { com.handytools.app.tools.audio.AudioCleanScreen() }
                    composable("audiotags") { com.handytools.app.tools.audio.AudioTagsScreen() }
                    composable("soundboard") { com.handytools.app.tools.audio.SoundboardScreen() }
                    composable("meetingnotes") { com.handytools.app.tools.audio.MeetingNotesScreen() }
                    // CI screenshots of the audio tools with a recording picked (debug builds only).
                    if (com.handytools.app.BuildConfig.DEBUG) com.handytools.app.tools.audio.AudioDemo.tools.forEach { tl -> composable("demo_$tl") { com.handytools.app.tools.audio.AudioDemo.Screen(tl) } }
                    if (com.handytools.app.BuildConfig.DEBUG) composable("demo_selftest") { com.handytools.app.tools.audio.AudioSelfTest() }
                    if (com.handytools.app.BuildConfig.DEBUG) listOf("audioconvert", "ringtone", "meetingnotes").forEach { tl -> composable("done_$tl") { com.handytools.app.tools.audio.AudioDoneDemo(tl) } }
                    // 14 Dec, Android parity: the iPhone tools Android was missing.
                    composable("sticker") { com.handytools.app.tools.sticker.StickerMakerScreen() }
                    composable("menu") { com.handytools.app.tools.menu.MenuScreen() }
                    composable("contacts") { com.handytools.app.tools.contacts.ContactsScreen() }
                    composable("cards") { com.handytools.app.tools.cards.BusinessCardsScreen() }
                    composable("textstudio") { com.handytools.app.tools.textstudio.TextStudioScreen() }
                    composable("planner") { com.handytools.app.tools.planner.PlannerScreen() }
                    composable("untangle") { com.handytools.app.tools.untangle.UntangleScreen() }
                    composable("audiolab") { com.handytools.app.tools.audiolab.AudioLabScreen() }
                    composable("seeread") { com.handytools.app.tools.seeread.SeeReadScreen() }
                    composable("measure") { com.handytools.app.tools.measure.MeasureScreen() }
                    composable("video") { com.handytools.app.tools.power.VideoHubScreen(initialUri = sharedFileUri) }
                    composable("audiostudio") { com.handytools.app.tools.audio.AudioHubScreen("audiostudio") { openTool(it) } }
                    composable("speechnotes") { com.handytools.app.tools.audio.AudioHubScreen("speechnotes") { openTool(it) } }
                    composable("wallet") { WalletScreen() }
                    composable("pdfpages") { com.handytools.app.tools.pdf.PdfPagesScreen() }
                    composable("pdfconvert") { com.handytools.app.tools.pdf.PdfConvertScreen() }
                    composable("pdfprotect") { com.handytools.app.tools.pdf.PdfProtectScreen() }
                    composable("zipmaker") { com.handytools.app.tools.zip.ZipScreen() }
                    // 14 Dec, the iPhone's tools ported (android-tools-a): PDF
                    composable("pdfsign") { com.handytools.app.tools.pdf.PdfSignScreen() }
                    composable("pdfform") { com.handytools.app.tools.pdf.PdfFormScreen() }
                    composable("pdfredact") { com.handytools.app.tools.pdf.PdfRedactScreen() }
                    composable("pdfannotate") { com.handytools.app.tools.pdf.PdfAnnotateScreen() }
                    composable("pdfsearchable") { com.handytools.app.tools.pdf.PdfSearchableScreen() }
                    composable("fitit") { com.handytools.app.tools.fitit.FitItScreen() }
                    composable("vault") { com.handytools.app.tools.vault.VaultScreen() }
                    composable("scenes") { com.handytools.app.tools.scenes.ScenesScreen() }
                    with(com.handytools.app.tools.health.HealthTools) { routes { if (!nav.popBackStack()) nav.navigate("home") } }   // none in a build without them
                    composable("oldmedicines") { UnderClock { com.handytools.app.tools.notice.OldMedicinesScreen() } }
                    composable("pricewatch") { com.handytools.app.tools.pricewatch.PriceWatchScreen() }
                    composable("mileage") { com.handytools.app.tools.business.MileageScreen() }
                    composable("pricelist") { com.handytools.app.tools.business.PriceListScreen() }
                    composable("brief") { com.handytools.app.tools.brief.MorningSummaryScreen(onOpen = openTool) }
                    composable("translate") { com.handytools.app.tools.power.TranslateToolScreen() }
                    composable("sorted") { SortedScreen() }
                    composable("memory") { MemoryScreen() }
                    composable("lens") { LensScreen() }
                    composable("shrinkvideos") { com.handytools.app.tools.shrink.ShrinkScreen(videos = true) }
                    composable("billdue") { com.handytools.app.tools.power.BillDueScreen(onOpen = { openTool(it) }) }
                    composable("shrinkphotos") { com.handytools.app.tools.shrink.ShrinkScreen(videos = false) }
                    composable("storage") { StorageScreen(onOpen = { openTool(it) }) }
                    // Group launchers: one tile that opens a list of its folded-in tools.
                    composable("scansort") { GroupScreen("scansort", SCANSORT_TOOLS) { openTool(it) } }
                    composable("more") { GroupScreen("more", MORE_TOOLS) { openTool(it) } }
                    composable("myphone") { MyPhoneScreen() }
                    composable("texttools") { TextToolsScreen() }
                    composable("thinking") { com.handytools.app.tools.thinking.ThinkingScreen() }
                    composable("builder") { UnderClock { com.handytools.app.tools.builder.BuilderScreen() } }
                    // Home › Start with what you have: the picked file, then every tool for it.
                    // 14 Dec: the file page — Open first, then every tool for that kind of file — from every way a file comes in:
                    // the Home tiles ("have"), Open with and Share (one file or several, any type).
                    val fileOpen: (android.net.Uri) -> Unit = { u -> com.handytools.app.tools.power.FileArrivals.opening = u; nav.navigate("fileopen") }
                    // Each file of several, and each file inside a ZIP or other archive: its own page (its own place in Back).
                    val fileOne: (android.net.Uri) -> Unit = { u -> com.handytools.app.tools.power.FileArrivals.one = u; nav.navigate(com.handytools.app.tools.power.FileArrivals.page(u)) }
                    composable("have") {
                        UnderClock { com.handytools.app.tools.power.FileOptionsScreen(com.handytools.app.tools.power.FileArrivals.uris, fileOpen, { nav.navigate("fileopenall") }, fileOne) }
                    }
                    composable("fileoptions") {
                        UnderClock { com.handytools.app.tools.power.FileOptionsScreen(com.handytools.app.tools.power.FileArrivals.uris, fileOpen, { nav.navigate("fileopenall") }, fileOne) }
                    }
                    composable("fileone") {
                        UnderClock { com.handytools.app.tools.power.FileOptionsScreen(listOfNotNull(com.handytools.app.tools.power.FileArrivals.one), fileOpen, { }, fileOne) }
                    }
                    composable("filepage/{i}", arguments = listOf(androidx.navigation.navArgument("i") { type = androidx.navigation.NavType.IntType })) { entry ->
                        val u = com.handytools.app.tools.power.FileArrivals.pageAt(entry.arguments?.getInt("i") ?: -1)
                        UnderClock { com.handytools.app.tools.power.FileOptionsScreen(listOfNotNull(u), fileOpen, { }, fileOne) }
                    }
                    composable("fileopen") { com.handytools.app.tools.power.FileViewerToolScreen(initialUri = com.handytools.app.tools.power.FileArrivals.opening) }
                    composable("fileopenall") { UnderClock { com.handytools.app.tools.power.OpenAllScreen(com.handytools.app.tools.power.FileArrivals.uris) } }
                    composable("sharetool") { UnderClock {
                        // A shared file can still just be opened; a shared link can still become a home-screen shortcut, as before.
                        if (sharedFileUri != null) com.handytools.app.tools.builder.ShareToToolScreen(uri = sharedFileUri, mime = sharedMime, onOpenInstead = { nav.navigate("fileviewer") })
                        else com.handytools.app.tools.builder.ShareToToolScreen(uri = null, text = sharedText, otherWay = if (sharedUrl != null) com.handytools.app.I18n.t("Make a home-screen shortcut for this link") else com.handytools.app.I18n.t("Go to Tenzy"),
                            onOpenInstead = { nav.navigate(if (sharedUrl != null) "shortcut" else "home") })
                    } }
                }
                }
                com.handytools.app.tools.PickLineBar()
                }
                // Someone who had medicines saved is told once, before anything else, that the reminders have stopped.
                com.handytools.app.tools.notice.OldMedicinesNotice { nav.navigate("oldmedicines") { launchSingleTop = true } }
                // What a tool made, seen before it's saved or shared.
                com.handytools.app.tools.LookFirstHost()
                // After any delete: where it went and that it can come back (overlays every screen).
                // It belongs to the page the delete was on: going to another page puts it away, so it never covers someone else's work.
                val here by nav.currentBackStackEntryAsState()
                val shownOn = remember { arrayOfNulls<String>(1) }
                LaunchedEffect(here?.id) {
                    if (shownOn[0] != null && here != null && shownOn[0] != here?.id) com.handytools.app.tools.bin.DeletedNotice.message.value = null
                    shownOn[0] = here?.id ?: shownOn[0]
                }
                com.handytools.app.tools.bin.DeletedNoticeHost()
                // Offer to send a crash report saved from a previous run (overlays the start screen).
                com.handytools.app.ui.CrashReportPrompt()
                com.handytools.app.ui.OutsideHost()
                com.handytools.app.tools.builder.ToolOffer { nav.navigate("builder") { launchSingleTop = true } }
                } }
            }
        }
    }

    /** A tool that arrived as a link (tenzy://import?d=...): save it and open Build your own, where it is listed with the person's own tools. */
    private fun importTool(i: Intent?) {
        // A medicine list from another phone (tenzy://meds?d=…, from the m.html page or a QR): "Add these medicines?", one tap.
        i?.data?.takeIf { i.action == Intent.ACTION_VIEW && it.scheme == "tenzy" && it.host == "meds" }?.let { link ->
            com.handytools.app.tools.meds.MedCodec.imported(link.toString())?.let { com.handytools.app.tools.meds.MedFocus.offered = it }
            i.putExtra("route", "medreminder"); i.data = null
            return
        }
        // A tapped medicine alert: that medicine and dose, with Taken and Snooze, at the top of the page.
        i?.getStringExtra("med")?.takeIf { i.getStringExtra("route") == "medreminder" }?.let { id ->
            com.handytools.app.tools.meds.MedFocus.med = id; com.handytools.app.tools.meds.MedFocus.at = i.getLongExtra("at", 0L)
            com.handytools.app.tools.meds.MedFocus.soon = i.getBooleanExtra("soon", false); i.removeExtra("med")
        }
        i?.data?.takeIf { i.action == Intent.ACTION_VIEW && it.scheme == "tenzy" && it.host == "details" }?.let { link ->
            com.handytools.app.tools.details.DetailsAsk.reply(link.toString())?.let { com.handytools.app.tools.details.DetailsInbox.reply = it }
            i.putExtra("route", "details")
            i.data = null
            return
        }
        val link = i?.data?.takeIf { i.action == Intent.ACTION_VIEW && it.scheme == "tenzy" && it.host == "import" } ?: return
        val tool = runCatching { com.handytools.app.tools.builder.ToolLink.chain(link.toString()) }.getOrNull() ?: return
        com.handytools.app.tools.builder.ToolOffer.arrived = tool        // shown first, with Add and Not now
        i.data = null                 // so the same link is never read twice if the screen is rebuilt
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sharedUrl = extractSharedUrl(intent)
        sharedFileUri = extractFileUri(intent)
        sharedText = extractSharedText(intent)
        sharedMime = sharedType(intent)
        // Honour a route delivered to the already-running activity (deep link / QA route-seeding),
        // which singleTop would otherwise drop. Pro-preview stays debug-only, exactly as in onCreate.
        intent.getStringExtra("tool")?.let { id ->                                   // a tapped tool reminder or "run on this new photo"
            com.handytools.app.tools.builder.ToolReminders.pendingPhoto = intent.getStringExtra("photo")?.let { android.net.Uri.parse(it) }?.takeIf { it.scheme == "content" }
            com.handytools.app.tools.builder.ToolReminders.pending = id
        }
        intent.getStringExtra("autorun")?.let { com.handytools.app.tools.autoruns.Autoruns.pendingReady = intent.getBooleanExtra("ready", false); com.handytools.app.tools.autoruns.Autoruns.pending = it }   // a tapped autorun notification
        importTool(intent)
        if (intent.getBooleanExtra("findBig", false)) com.handytools.app.tools.reclaim.ShrinkOpen.find = true   // a tapped "lots of big videos" reminder starts the search
        if (intent.hasExtra("doctab")) com.handytools.app.tools.power.DocsOpenTab.tab = intent.getIntExtra("doctab", 0)   // a tapped bill reminder opens the Scan tab
        val routeExtra = landing(intent.getStringExtra("route"))
        if (routeExtra == "homepro" && com.handytools.app.BuildConfig.DEBUG) HandyApp.instance.billing.setPreviewPremium(true)
        val arrived = com.handytools.app.tools.power.FileArrivals.from(intent)
        if (arrived.isNotEmpty()) com.handytools.app.tools.power.FileArrivals.give(arrived, intent.type)
        if (routeExtra != null) pendingRoute = routeExtra
        else if (arrived.isNotEmpty()) pendingRoute = "fileoptions"
        else if (sharedText != null) pendingRoute = "sharetool"
    }

    /** A photo, video, recording or PDF shared to Tenzy goes to "pick a tool to run on it"; any other file opens in File Opener as before. */
    private fun sharedFileRoute(i: Intent?): String {
        val kind = com.handytools.app.tools.builder.kindOf(sharedType(i), false)
        return if (i?.action == Intent.ACTION_SEND && kind != null && kind != com.handytools.app.tools.builder.Kind.TEXT) "sharetool" else "fileviewer"
    }

    /** The type of a shared file: what the sending app said, or what the phone knows about the file. */
    private fun sharedType(i: Intent?): String? {
        if (i?.action != Intent.ACTION_SEND) return null
        // 25 Dec: what the file is comes from its first bytes, not its name or the sender's type (an MP4 called .webm is a video).
        extractFileUri(i)?.let { u -> runCatching { com.handytools.app.tools.power.FileArrivals.mimeOf(this, u) }.getOrNull()?.takeIf { it != "application/octet-stream" }?.let { return it } }
        val said = i.type?.takeIf { !it.endsWith("/*") && it != "*/*" }
        return said ?: extractFileUri(i)?.let { runCatching { contentResolver.getType(it) }.getOrNull() } ?: i.type
    }

    /** Text or a link shared to Tenzy (not a file). */
    private fun extractSharedText(i: Intent?): String? {
        if (i?.action != Intent.ACTION_SEND) return null
        return i.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun extractSharedUrl(i: Intent?): String? {
        if (i?.action != Intent.ACTION_SEND) return null
        val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return null
        return Regex("https?://\\S+").find(text)?.value
    }

    /** A real file handed to us to open: ACTION_VIEW's data, or a single ACTION_SEND stream. */
    private fun extractFileUri(i: Intent?): android.net.Uri? {
        if (i == null) return null
        return when (i.action) {
            Intent.ACTION_VIEW -> i.data?.takeIf { it.scheme == "content" || it.scheme == "file" }
            Intent.ACTION_SEND -> if (i.getStringExtra(Intent.EXTRA_TEXT) == null) {
                @Suppress("DEPRECATION") (i.getParcelableExtra(Intent.EXTRA_STREAM) as? android.net.Uri)
            } else null
            else -> null
        }
    }
}

/** Room for the clock at the top and the phone's own buttons at the bottom, for pages that don't make it themselves. */
@androidx.compose.runtime.Composable
internal fun UnderClock(content: @androidx.compose.runtime.Composable () -> Unit) =
    androidx.compose.foundation.layout.Box(Modifier.statusBarsPadding().navigationBarsPadding().imePadding()) { content() }

/** An alert or icon left by an earlier version, for a page this one doesn't have: the medicine ones open the notice and the saved list. */
private fun MainActivity.landing(route: String?): String? =
    (if (!com.handytools.app.tools.health.HealthTools.ON && route == com.handytools.app.tools.notice.OldMedicines.OLD_ROUTE && com.handytools.app.tools.notice.OldMedicines.saved(this)) "oldmedicines"
     else if (com.handytools.app.tools.health.HealthTools.ON && route == "oldmedicines") com.handytools.app.tools.notice.OldMedicines.OLD_ROUTE      // a notice left by a build without them
     else if (route == "mystuff") "home".also { com.handytools.app.ui.HomeAsk.tab = 1 }
     else route)
        .also { if (it == "oldmedicines") com.handytools.app.tools.notice.OldMedicines.read(this) }      // that page is the notice

/** Pages earlier versions had. Google keeps what they needed (exact alarms, drawing over apps, reading notifications) for other kinds of app. */
private val GONE = setOf("clipboard", "screenshot", "alarm", "ocr", "notifs", "timer", "ring") + com.handytools.app.tools.health.HealthTools.gone

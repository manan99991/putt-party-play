import SwiftUI
import StoreKit
import UIKit
import Contacts
import UserNotifications
import UniformTypeIdentifiers

@main
struct TenzyApp: App {
    @StateObject private var store = StoreManager.shared
    @StateObject private var theme = ThemeManager.shared

    // One-time, post-first-frame startup warmup (background pre-scans), fired once from a
    // .task on the root view below so cold-start work stays off the first-frame path.
    @State private var didWarmup = false

    /// UI tests: -resetwelcome shows the welcome again on a simulator that has seen it.
    @State private var showOnboarding = (!OnboardingFlag.seen || (Launch.uitest && Launch.args.contains("-resetwelcome"))) && Launch.route == nil
    @State private var onboardingPage = 0
    @State private var crashReport: String?
    /// The language picked in Settings: a change redraws everything in it at once.
    @AppStorage(Localizer.key) private var language = ""

    init() {
        // The Excel copy of the expense sheet (in the folder picked in Files) follows every change, whoever made it.
        RunningList.didWrite = { ExpenseSheet.mirror($0) }
        if Launch.uitest, Launch.args.contains("-askSheet") { RunningList.chosenExpenseSheet = nil }   // the first-time choice, tested
        if Launch.uitest { FreezeWatch.shared.start() }   // the "no freeze" gate: records the worst main-thread stall for the UI test to read
        Diagnostics.shared.start()
        CrashReports.start()                 // iPhone's own crash and freeze reports, kept on the phone (Settings › Help)
        SafetyReader.start()   // Tenzy's own reader for the safety check, at low priority: the word lists decide until it's there
        ToolNotifications.shared.install()   // so a tapped tool reminder opens that tool
        SmartAlerts.registerBackground()      // "tell me when…" checks, when iPhone grants a background refresh
        MemoryIndex.registerBackground()      // the photo index finishes overnight while the phone charges
        SmartRunWorker.registerBackground()   // smart autoruns: today's receipts and the rest, done ahead of their time
        ScreenshotDemo.seed()                 // store screenshots only (-screenshots -demo)
        // 22 Dec: making it asks the location service and waits for the answer, so only for people who use it.
        if AutoPark.isOn { MainActor.assumeIsolated { AutoPark.shared.resume() } }   // automatic parking, when switched on (also when iPhone relaunches Tenzy for it)
        // 7 Dec: the first contacts permission check sets up the system's permission cache and can block for seconds
        // (the hang watch caught Home stuck there). Do that first check now, off the main thread, so later ones are quick.
        Task.detached(priority: .utility) { _ = CNContactStore.authorizationStatus(for: .contacts) }
        // 7 Dec: the first talk with the notification service can wait on it; done here, off the main thread.
        Task.detached(priority: .utility) { _ = await UNUserNotificationCenter.current().notificationSettings() }
    }
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            ZStack {
                HomeView().environmentObject(store).tint(HandyColor.accent).id("home-" + language)
                if showOnboarding {
                    OnboardingView(startPage: onboardingPage,
                                   onDone: { OnboardingFlag.seen = true; withAnimation(.easeOut(duration: HandyMotion.slow)) { showOnboarding = false } },   // straight to Home: no permission page at launch (audit decision 4); each tool asks when first used
                                   onSeePro: { OnboardingFlag.seen = true; showOnboarding = false; NotificationCenter.default.post(name: .showPaywall, object: nil) })
                        .environmentObject(store)
                        .id("welcome-" + language)
                        .transition(.opacity)
                }
            }
            // The words are drawn at set sizes; symbols and system parts grew alone at the largest text and pushed them aside (23 Dec).
            .dynamicTypeSize(...DynamicTypeSize.xLarge)
            // Nunito is the app's default typeface (Figma spec §2): any Text that doesn't set its own
            // font inherits Nunito body here, so native/unstyled text matches the designed screens.
            // Relative to .body so it still honours Dynamic Type.
            .font(.nunitoRelative(size: 16, relativeTo: .body))
            .overlay(alignment: .top) {
                if let r = crashReport { CrashBanner(summary: r) { crashReport = nil } }
            }
            .overlay(alignment: .topTrailing) {
                // The "no freeze" gate reads the worst main-thread stall here. At the window level, so it stays
                // readable even when a tool is pushed over Home. Only under -uitest; invisible and inert otherwise.
                if Launch.uitest { FreezeReadout().frame(width: 8, height: 8).allowsHitTesting(false) }
            }
            .overlay(alignment: .bottom) { DeletedBanner() }   // after any delete: nothing is gone for good
            .copyToastHost()   // one shared "Copied" confirmation for every tool
            // 14 Dec: a file dragged onto Tenzy from another app (iPad, or iPhone with two fingers) opens on its file page.
            .onDrop(of: [.item], isTargeted: nil) { providers in
                Task { @MainActor in
                    let files = await FileLanding.files(from: providers)
                    if !files.isEmpty { showOnboarding = false; FileLanding.openedFromOutside(files) }
                }
                return true
            }
            .onChange(of: phase) { _, p in
                // Files shared to Tenzy from the Share sheet wait in the app group: open them on their page now.
                // Looked up off the main thread: finding the shared folder waits on the system (22 Dec, seen holding the launch).
                if p == .active {
                    Task {
                        guard await Task.detached(priority: .userInitiated, operation: { SharedFileInbox.hasWaiting }).value else { return }
                        showOnboarding = false; FileLanding.checkSharedInbox()
                    }
                }
                // A button outside the app (Control Center, Lock Screen, a Shortcuts automation) asked for something.
                if p == .active { OutsideActions.run() }
                // Diary days sealed with an earlier key are sealed again with today's (a copy of each is kept first), off the main thread.
                if p == .active, !Launch.uitest { Task.detached(priority: .userInitiated) { DataGuard.onLaunch(); DiaryStore.shared.recoverOldDays() } }
                // The "Next up" widget gets what's coming up when Tenzy opens and as it's left, whatever was changed in between.
                if p != .inactive, !Launch.uitest { Task(priority: .utility) { await NextUpFeed.refresh() } }
                // Automatic parking: a drive that ended while Tenzy wasn't watching gets its spot now (29 Nov).
                if p == .active, AutoPark.isOn || Launch.args.contains("-autoparkfake") { AutoPark.shared.resume(); AutoPark.shared.catchUp() }
                // A contact deleted in Tenzy that its account put back is deleted again (7 Dec), off the main thread.
                if p == .active, !ContactDelete.pending.isEmpty {
                    Task.detached(priority: .utility) {
                        let stubborn = ContactDelete.sweep()
                        if !stubborn.isEmpty { await MainActor.run { NotificationCenter.default.post(name: .contactCameBack, object: ContactDelete.cameBackNote(stubborn)) } }
                    }
                }
                if p == .active, !Launch.uitest { Task { @MainActor in MedStore.shared.wake() } }
                // Every time Tenzy comes to the front: check the "tell me when…" alerts, and book the next background check.
                if p == .active, !Launch.uitest { Task { await Launch.settled(); await SmartAlerts.checkAll(); await DailyBrief.refresh(); await PageWatcher.checkAll() }; SmartAlerts.scheduleBackground() }
                if p == .active, !Launch.uitest { Task { @MainActor in await Launch.settled(); await SmartRunStore.shared.runDue(); SmartRunWorker.scheduleBackground() } }
                // The photo index (Search My Photos, the smart photo picker) builds quietly: a little after Tenzy
                // opens, gently, and only the photos it hasn't read yet. Leaving the app saves where it got to.
                if p == .active, !Launch.uitest, !Launch.sample {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 8) { MemoryIndex.shared.startQuietly() }
                }
                if p == .background { MemoryIndex.shared.enteredBackground(); FixLog.flush(); ToolDraft.shared.notifyOnLeaveIfPending(); MicCheck.releaseAll() }
                // "Open Translate in Tenzy" said while Tenzy was closed: open that tool now it's on screen.
                if p == .active, let id = AppToolLaunch.takePending() {
                    showOnboarding = false
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { NotificationCenter.default.post(name: .openTool, object: id) }
                }
                // A flashlight shortcut that ran while Tenzy was closed: open Flashlight+, which starts the pattern.
                if p == .active, UserDefaults.standard.string(forKey: TorchExtras.pendingKey) != nil {
                    showOnboarding = false
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { NotificationCenter.default.post(name: .openTool, object: "light") }
                }
            }
            .onAppear {
                if let r = Launch.route, r.hasPrefix("onboarding") { onboardingPage = Int(r.dropFirst("onboarding".count)).map { $0 - 1 } ?? 0; showOnboarding = true }
                if crashReport == nil, !Launch.uitest { crashReport = Diagnostics.shared.takePendingCrash() }
                RatingAsk.noteLaunch()
                Task { await JobLive.clearLeftovers() }
                Task { await Launch.settled(); await RecordingSafety.rescue() }      // a recording Tenzy was closed in the middle of
                FileLanding.runTestHooks()   // UI tests only: a file handed in the way each door does
                if Launch.shownAt == nil { Launch.shownAt = Date() }
                Task { await Launch.settled(); TenzyShortcuts.updateAppShortcutParameters(); _ = await Task.detached(priority: .utility) { ExpenseSheet.mirror(ExpenseSheet.file) }.value }   // Siri learns every tool name, in the chosen language
            }
            .onOpenURL { url in
                // A file opened in Tenzy from the Share sheet / "Open in…" (Files, Downloads, Mail, Safari…):
                // show it straight away in File Opener.
                if url.isFileURL {
                    showOnboarding = false
                    FileLanding.openedFromOutside([url])
                    return
                }
                // tenzy://file — a widget or an alert that carries a file (the Share sheet's hand-off): open what's waiting.
                if url.scheme == "tenzy", url.host == "file" {
                    showOnboarding = false
                    FileLanding.checkSharedInbox()
                    return
                }
                // tenzy://run/<id> from the My Tools widget: open that Build-your-own tool ready to run.
                if url.scheme == "tenzy", url.host == "run", let id = url.pathComponents.dropFirst().first {
                    showOnboarding = false
                    ToolSchedules.setPending(id)
                    NotificationCenter.default.post(name: .openTool, object: "builder")
                    return
                }
                // tenzy://details?d=... — a friend's reply to "Ask for details": show it on Contacts, ready to save.
                if url.scheme == "tenzy", url.host == "details" {
                    guard let r = DetailsAsk.reply(from: url.absoluteString) else { return }
                    showOnboarding = false
                    DetailsInbox.shared.receive(r)
                    NotificationCenter.default.post(name: .openTool, object: "contacts")
                    return
                }
                // tenzy://meds?d=... (or the m.html link itself): someone's medicine list — "Add these medicines?", one tap.
                if (url.scheme == "tenzy" && url.host == "meds") || url.absoluteString.hasPrefix(MedCare.linkPage) {
                    guard let list = MedCare.imported(url.absoluteString) else { return }
                    showOnboarding = false
                    Task { @MainActor in MedStore.shared.offered = list }
                    NotificationCenter.default.post(name: .openTool, object: "medreminder")
                    return
                }
                // tenzy://import?d=... from a shared tool link: Build your own opens and shows its steps; it's added if they say so.
                if url.scheme == "tenzy", url.host == "import" {
                    guard let tool = ToolLink.chain(from: url.absoluteString) else { return }
                    ToolInbox.shared.offered = tool
                    showOnboarding = false
                    NotificationCenter.default.post(name: .openTool, object: "builder")
                    return
                }
                // tenzy://tool/<id> from the home-screen widget or Shortcuts
                guard url.scheme == "tenzy", url.host == "tool", let id = url.pathComponents.dropFirst().first, TOOLS.contains(where: { $0.id == id }) else { return }
                showOnboarding = false
                NotificationCenter.default.post(name: .openTool, object: id)
            }
            .task {
                if !didWarmup {
                    await MainActor.run {
                        didWarmup = true
                        KeyboardDismiss.shared.install()   // tap anywhere outside a field to dismiss the keyboard, app-wide
                        // Pre-scan photo duplicates in the background so Cleaner's Duplicates tab is
                        // ready the moment it's opened, instead of making the user wait on a scan.
                        if !Launch.uitest { CleanerIndex.shared.prewarm(fromLaunch: true) }
                    }
                }
            }
            .environmentObject(theme)
            // Daylight follows the system (keeps light/dark); a Pro theme pins its own look.
            .preferredColorScheme(theme.current == .daylight ? nil : (theme.current.isDark ? .dark : .light))
        }
    }
}

@MainActor
struct Tool: Identifiable {
    let id: String
    let name: String
    let blurb: String
    let icon: String
    let page: Int
    var ai: Bool = false
    var asset: String? = nil      // custom icon image in the asset catalog; nil → the SF Symbol `icon`
    var keywords: [String] = []   // synonyms that power search

    /// The everyday basics stay free; everything else is a Pro tool. One place to tune the split.
    /// 25 Nov (new pricing): the everyday basics people already had free, plus everything on Home's "Most loved" row and
    /// Find my car, so nobody meets a lock on the front page. Everything else is Pro (7-day free trial).
    static let freeIDs: Set<String> = ["light", "findphone", "qrwifi", "seeread", "measure", "cleaner", "translate", "vault",
                                       "scan", "identify", "menu", "pdfsign", "sticker", "gpsdash"]
    /// Open to everyone with a monthly allowance; Pro removes the limit (the tool counts and asks itself).
    /// Invoices & Quotes: 3 a month (`Invoice.freePerMonth`).
    static let meteredIDs: Set<String> = ["invoice"]
    var pro: Bool { !Tool.freeIDs.contains(id) && !Tool.meteredIDs.contains(id) }

    /// Tools that live inside another tool now (so there's one clear place for each kind of job). They keep every
    /// feature and their own screen — they're reached from inside that tool, from search and from shortcuts.
    static let homes: [String: String] = ["voicenotes": "speechnotes", "meetingnotes": "speechnotes",
                                          "audioedit": "audiostudio", "ringtone": "audiostudio", "audiomix": "audiostudio", "audioclean": "audiostudio",
                                          "faceemoji": "scrub", "pdfsearchable": "scan", "audiocompress": "fitit"]
    var home: String? { Tool.homes[id] }
}

/// The full catalog: every standalone tool, up to 10 per page.
///   Page 1 — Photo, video & sharing: shoot, edit, convert, shrink, redact, share.
///   Page 2 — Scan, read & organize: scan/extract documents, read & translate text, sort admin.
///   Page 3 — Tools, sensors & accessibility: flashlight, measure, GPS, audio, and see/hear helpers.
/// (AI tools run free and private on-device, with a graceful fallback on older phones.)
@MainActor let TOOLS: [Tool] = [
    // ── Page 1 · Photo, video & sharing ──────────────────────────
    Tool(id: "studio",     name: "Photo Studio",           blurb: "Fix, brighten, cut out or resize any photo", icon: "photo.on.rectangle.angled",           page: 1, asset: "tool_studio", keywords: ["studio","photo","image","enhance","upscale","sharpen","denoise","auto","fix","background","remove","cutout","passport","id photo","resize","convert","heic","jpg","png","crop"]),
    Tool(id: "procam",     name: "Pro Camera",       blurb: "Better photos and video, any light",          icon: "camera.aperture",                     page: 1, asset: "tool_procam", keywords: ["rental car","car rental photos","damage photos","move in inspection","moving out photos","deposit photos","inspection report","damaged parcel","proof photos","camera","manual","iso","shutter","exposure","raw","dng","focus","long exposure","night","timelapse","histogram"]),
    Tool(id: "video",      name: "Video",            blurb: "Shrink, trim or turn into a GIF",        icon: "film.stack.fill",                     page: 1, asset: "tool_video", keywords: ["video","compress","shrink","trim","cut","convert","mp4","mov","mute","audio","extract","gif","clip"]),
    Tool(id: "formatfix",  name: "Format Fixer",     blurb: "Make HEIC, MOV and more open anywhere",      icon: "arrow.triangle.2.circlepath",         page: 1, asset: "tool_formatfix", keywords: ["heic","jpg","jpeg","png","mov","mp4","convert","format","batch","won't open","upload","share"]),
    Tool(id: "fitit",      name: "Fit Under a Limit",           blurb: "Shrink any file under an upload limit",     icon: "square.resize.down",                  page: 1, asset: "tool_fitit", keywords: ["fit it","compress","size","mb","kb","limit","upload","email","shrink","reduce","smaller","too big","pdf","photo","video","fit"]),
    Tool(id: "scrub",      name: "Privacy Scrubber", blurb: "Remove location, hide faces",   icon: "eye.slash.fill",                      page: 1, asset: "tool_scrub", keywords: ["privacy","metadata","exif","gps","location","strip","redact","blur","face","plate","hide","censor","share safe"]),
    Tool(id: "identify",   name: "Identify",         blurb: "Plants, animals, products: point and find out",      icon: "viewfinder.circle.fill",              page: 1, asset: "tool_describe", keywords: ["identify","what is this","plant","flower","tree","animal","dog","breed","bug","insect","object","landmark","barcode","product","recognize","scan","camera","lookup"]),
    Tool(id: "stitch",     name: "Long Screenshot",  blurb: "Join screenshots into one",  icon: "rectangle.split.1x2.fill",            page: 1, asset: "tool_stitch", keywords: ["screenshot","long","stitch","scroll","combine","merge","tall","chat","thread","full page"]),
    Tool(id: "qrwifi",     name: "QR & Wi‑Fi",       blurb: "Scan codes, share your Wi‑Fi",    icon: "qrcode",                              page: 1, asset: "tool_qrwifi", keywords: ["qr","code","barcode","wifi","wi-fi","password","share","guest","generate","make","scan"]),
    Tool(id: "cleaner",    name: "Cleaner",          blurb: "Free up space on your phone",     icon: "sparkles",                            page: 1, asset: "tool_cleaner", keywords: ["clean","cleaner","storage","space","free up","duplicate","duplicates","screenshots","large","big","videos","photos","photo","images","image","pictures","delete","declutter","full"]),
    Tool(id: "shrinkvideos", name: "Shrink Videos",  blurb: "Smaller videos, same picture",   icon: "film.stack",                          page: 6, asset: "tool_shrinkvideos", keywords: ["shrink","compress","smaller","video","videos","storage","space","free up","gb","hevc","reduce","big","large","full"]),
    Tool(id: "shrinkphotos", name: "Shrink Photos",  blurb: "Smaller photos, same picture",   icon: "photo.stack",                         page: 6, asset: "tool_shrinkphotos", keywords: ["shrink","compress","smaller","photo","photos","pictures","jpeg","jpg","png","heic","storage","space","free up","reduce","big","large"]),
    Tool(id: "reclaim",    name: "Free up space",    blurb: "Shrink the biggest photos & videos",   icon: "internaldrive.fill",             page: 6, asset: "tool_shrinkvideos", keywords: ["free up space","free space","reclaim","storage","space","full","out of space","phone full","shrink","compress","biggest","largest","bulk","batch","photos","videos","photo","video","gb","low storage","make room","clean up"]),
    // ── Page 2 · Scan, read & organize ────────────────────────
    Tool(id: "scan",       name: "Scan",             blurb: "Scan papers into clean PDFs",       icon: "doc.viewfinder.fill",                 page: 2, asset: "tool_scan", keywords: ["scan","scanner","document","pdf","ocr","sign","signature","fill","form","flatten","merge","split","pages","business card","handwriting"]),
    Tool(id: "datagrab",   name: "Data Grabber",     blurb: "Receipts, cards and tables into rows or contacts",   icon: "tablecells.fill",                     page: 2, ai: true, asset: "tool_datagrab", keywords: ["receipt","table","data","extract","csv","spreadsheet","contact","business card","calendar","event","expense","ai"]),
    Tool(id: "pdfredact",  name: "Redact",            blurb: "Black out text so it's truly gone",  icon: "eye.slash.fill",                      page: 2, asset: "tool_scrub", keywords: ["redact","redaction","black out","hide","censor","pdf","private","confidential","remove","text","sign","signature","leak","cover"]),
    Tool(id: "sorted",     name: "Receipts & Bills",          blurb: "Bills, letters, receipts and warranties, with reminders",         icon: "calendar.badge.plus",                 page: 2, ai: true, asset: "tool_sorted", keywords: ["explain this letter","what does this letter mean","explain a bill","confusing letter","official letter","sorted","sorted","bill","letter","mail","document","appointment","form","notice","invoice","due","deadline","calendar","remind","reminder","scan","amount","pay","admin","paperwork"]),
    Tool(id: "memory",     name: "Search My Photos",           blurb: "Find any photo by what's in it or written on it",     icon: "doc.text.magnifyingglass",            page: 2, ai: true, asset: "tool_memory", keywords: ["memory","memory","find","search","photos","screenshot","screenshots","wifi","password","code","confirmation","parking","remember","where","receipt","ask","my photos","camera roll","saved"]),
    Tool(id: "warranty",   name: "Warranty & Receipts", blurb: "File receipts, get warned before warranties end", icon: "shippingbox.fill",                 page: 2, asset: "tool_shareready", keywords: ["warranty","receipt","receipts","proof of purchase","vault","store","shoebox","expiry","expires","return","refund","find receipt","search receipt","appliance","electronics","guarantee"]),
    Tool(id: "textstudio", name: "Text Studio",      blurb: "Fix, rewrite or shorten any text",    icon: "text.badge.checkmark",                page: 9, ai: true, asset: "tool_textstudio", keywords: ["text","grammar","proofread","rewrite","tone","reply","summarize","summary","edit","polish","email","message","ai"]),
    Tool(id: "thinking",   name: "Think it through", blurb: "Untangle a worry, weigh a choice, get a plan", icon: "lightbulb.max.fill",       page: 9, ai: true, asset: "tool_explain", keywords: ["think","thinking","untangle","plan my day","decide","decision","crossroads","explain","plain english","reword","rewrite","tone","brain dump","clear my head","prep","checklist","focus","overwhelmed","steps","to-do","todo","ai"]),
    Tool(id: "medreminder", name: "Medicine Reminders", blurb: "Dose alerts with a Taken button and refills",   icon: "pills.fill",                          page: 8, asset: "tool_rest", keywords: ["medicine","medication","pill","pills","tablet","dose","reminder","medicine reminder","pill reminder","vitamins","refill","prescription","take my meds"]),
    Tool(id: "pricewatch", name: "Price Watch",      blurb: "Watch a shop's page, get told when it drops",      icon: "chart.line.downtrend.xyaxis",                     page: 8, asset: "tool_livecaptions", keywords: ["price watch","price drop","price alert","tell me when","watch a price","deal alert","cheaper","back in stock","track price","rate alert","web page","notify me"]),
    Tool(id: "planner",    name: "Photo to Checklist",          blurb: "Snap a whiteboard or list, tick it off here", icon: "list.bullet.rectangle.portrait", page: 8, asset: "tool_sorted", keywords: ["planner","planner","whiteboard","white board","to do","to-do","todo","task list","checklist","wall calendar","calendar photo","sticky notes","schedule","rota","who does what","chores","fridge list","list"]),
    Tool(id: "brief",      name: "Morning Summary",      blurb: "One note each morning: doses, bills, birthdays",    icon: "sun.horizon.fill",                    page: 8, asset: "tool_rest", keywords: ["daily brief","daily brief","morning","today","my day","summary","agenda","what's today","briefing","digest","weather","what to wear","reminders","due today"]),
    Tool(id: "daydiary",   name: "Mood Diary",           blurb: "Good day or bad? One tap, plus a voice note", icon: "heart.text.square",               page: 8, asset: "tool_rest", keywords: ["my day","diary","journal","mood","my day","how was my day","log my day","daily log","good day","bad day","feelings","gratitude","evening","reflect","private diary"]),
    Tool(id: "untangle",   name: "Plan My Day",      blurb: "Your to-dos as a timed plan for how you feel",  icon: "list.bullet.clipboard.fill",                page: 9, asset: "tool_explain", keywords: ["plan my day","untangle","plan my day","organize my day","to do","to-do","todo","overwhelmed","tasks","errands","schedule my day","not feeling well","day plan","reminders for my tasks"]),
    Tool(id: "menu",       name: "Menu Assistant",   blurb: "Read any menu in your language", icon: "fork.knife",                            page: 6, asset: "tool_translate", keywords: ["menu","restaurant","dish","food","order","allergy","allergies","vegetarian","vegan","gluten","halal","what to eat","abroad","travel","eat out"]),
    Tool(id: "cards",      name: "Business Cards",   blurb: "Business cards into contacts", icon: "person.crop.rectangle.stack.fill",          page: 6, asset: "tool_datagrab", keywords: ["business card","card","cards","contact","contacts","scan card","vcard","networking","conference","linkedin","add contact","name card"]),
    Tool(id: "pdfannotate", name: "Annotate",        blurb: "Highlight and draw on a PDF", icon: "highlighter",                        page: 4, asset: "tool_scan", keywords: ["annotate","annotation","highlight","highlighter","marker","markup","mark up","draw","drawing","pen","freehand","note","notes","comment","pdf"]),
    Tool(id: "pdfconvert", name: "Convert",          blurb: "Turn a PDF into Word, photos or text",         icon: "doc.richtext.fill",                          page: 4, asset: "tool_scan", keywords: ["convert","pdf to image","pdf to text","extract text","pages","image","images","jpg","jpeg","png","picture","export","copy text"]),
    Tool(id: "pdfpages",   name: "Organize Pages",   blurb: "Reorder, rotate or remove pages",   icon: "doc.on.doc.fill",                     page: 4, asset: "tool_scan", keywords: ["organize pages","reorder","rearrange","move pages","page order","rotate pages","turn pages","upside down","sideways","delete pages","remove pages","extract pages","drop a page","keep pages"]),
    Tool(id: "pdfsign",    name: "Sign",             blurb: "Sign a PDF with your finger",  icon: "signature",                           page: 4, asset: "tool_scan", keywords: ["sign","signature","signing","e-sign","esign","sign a document","initial","initials","contract","agreement","lease"]),
    Tool(id: "pdfprotect", name: "Protect",          blurb: "Lock a PDF with a password",  icon: "lock.doc.fill",                       page: 4, asset: "tool_scan", keywords: ["password","protect","lock","unlock","remove password","encrypt","secure","watermark","confidential","draft","private"]),
    Tool(id: "pdfsearchable", name: "Make Searchable", blurb: "Make a scan's words searchable", icon: "doc.text.magnifyingglass",                     page: 4, asset: "tool_scan", keywords: ["searchable","make searchable","ocr","selectable text","copy text from scan","find text","scanned","text layer"]),
    Tool(id: "pdfform",    name: "Fill a Form",      blurb: "Fill in a PDF form on your phone",  icon: "pencil.and.list.clipboard",      page: 4, asset: "tool_scan", keywords: ["fill a form","fill in","form filler","application","tax form","checkbox","tick boxes","fillable","questionnaire","enrollment"]),
    Tool(id: "zipmaker",   name: "Make a Zip",       blurb: "Put many files into one zip",        icon: "doc.zipper",                          page: 4, asset: "tool_shareready", keywords: ["make a zip","zip files","create zip","bundle files","archive","compress files","send many files","package files","one file"]),
    Tool(id: "celebrate",  name: "Video Studio",     blurb: "Funny faces, backgrounds, music, looks", icon: "sparkles.tv.fill",                    page: 7, asset: "tool_studio", keywords: ["video studio","video effects","effects","face filter","face filters","funny face","funny faces","big head","sunglasses","crown","moustache","bunny ears","puppy","background music","add music","music","change background","video background","filter","filters","look","lut","color grade","cinematic","glow","light leak","flare","neon","vhs","retro","film grain","vignette","zoom","beat","reels","tiktok","make it stunning","edit video","celebrate","celebration","festival","holiday","christmas","new year","diwali","holi","eid","ramadan","hanukkah","lunar new year","thanksgiving","halloween","birthday","wedding","greeting","greeting video","snow","fireworks","confetti","decorate video","text on video","caption video","wishes"]),
    Tool(id: "post",       name: "Social Video",          blurb: "One video, ready for every app you post on", icon: "paperplane.circle.fill",              page: 7, asset: "tool_studio", keywords: ["post it","post","post it","tiktok","instagram","reels","reel","stories","story","youtube","shorts","youtube shorts","facebook","snapchat","twitter","x","whatsapp status","social media","upload","share video","vertical","9:16","hashtags","caption"]),
    Tool(id: "funny",      name: "Funny Moments",         blurb: "Record scratch, dramatic zoom, crickets", icon: "theatermasks.fill",                   page: 7, asset: "tool_studio", keywords: ["funny","funny moment","joke","comedy","record scratch","freeze frame","that's me","dramatic zoom","dun dun dun","crickets","awkward","air horn","boing","ba dum tss","rimshot","meme video","prank","laugh"]),
    Tool(id: "beatreel",   name: "Beat Reel",             blurb: "Your clips cut to the beat of our music", icon: "music.note.list",                  page: 7, asset: "tool_studio", keywords: ["reel","reels","beat","to the beat","music video","montage","edit","tiktok","shorts","highlight","highlights","slideshow","music","song","cut to music","clips together","join videos","combine videos"]),
    Tool(id: "trailer",    name: "Movie Trailer",         blurb: "Your clips as an epic trailer", icon: "film.stack",                  page: 7, asset: "tool_studio", keywords: ["trailer","movie trailer","film trailer","in a world","coming soon","epic","cinematic","narrator","voiceover","movie","film","teaser","title card","intro video","hype video"]),
    Tool(id: "animate",    name: "Animate",          blurb: "Turn photos into a video", icon: "play.rectangle.on.rectangle.fill",          page: 7, asset: "tool_studio", keywords: ["animate","animation","slideshow","reel","reels","tiktok","shorts","story","ken burns","polaroid","film strip","cube","boomerang","photo video","video from photos","montage","collage video"]),
    Tool(id: "collage",    name: "Collage",          blurb: "Lay photos out in one picture",   icon: "rectangle.3.group.fill",              page: 7, asset: "tool_stitch", keywords: ["collage","photo collage","grid","mosaic","photo strip","layout","combine photos","story collage","photo grid","moodboard"]),
    Tool(id: "faceemoji",  name: "Face Emoji",       blurb: "Hide faces with emoji",  icon: "face.smiling.inverse",                page: 10, asset: "tool_scrub", keywords: ["face emoji","emoji face","cover faces","hide faces","hide kids faces","kids","children","blur faces","privacy photo","emoji over face","sticker face"]),
    Tool(id: "meme",       name: "Meme Maker",       blurb: "Funny captions written for your photo", icon: "face.smiling.inverse", page: 10, asset: "tool_studio", keywords: ["meme","caption","funny","joke","impact","breaking news","poster","polaroid","subtitle","text on photo"]),
    Tool(id: "scenes",     name: "Put Me In…",       blurb: "Put anyone in a funny scene", icon: "theatermasks.fill", page: 10, asset: "tool_studio", keywords: ["put me in","scene","funny","cartoon","jail","plane","toilet","bull","superhero","romantic","scary","fire","astronaut","face swap","situation","prank"]),
    Tool(id: "comicstrip", name: "Comic Strip",      blurb: "Turn photos into a comic", icon: "text.bubble.fill", page: 7, asset: "tool_studio", keywords: ["comic","comic strip","cartoon","speech bubble","manga","panels","inked","funny","meme strip","storyboard"]),
    Tool(id: "sticker",    name: "Sticker Maker",    blurb: "Turn a photo into a sticker",       icon: "scissors",                            page: 7, asset: "tool_studio", keywords: ["sticker","sticker maker","make a sticker","stickers","cut out","imessage sticker","whatsapp sticker","cutout sticker","pet sticker"]),
    Tool(id: "audioconvert", name: "Audio Convert",  blurb: "Change a recording's file type",  icon: "arrow.left.arrow.right.circle.fill",                       page: 5, asset: "tool_audiolab", keywords: ["audio convert","audio converter","audio format","convert audio","extract audio","audio from video","video to audio","m4a","wav","aiff","caf","aac","mp3 to m4a","change audio format","sound file","audio file","music file"]),
    Tool(id: "audiocompress", name: "Compress Audio", blurb: "Shrink a recording to email it",    icon: "arrow.down.right.and.arrow.up.left.circle", page: 5, asset: "tool_audiolab", keywords: ["compress audio","shrink audio","smaller audio","audio too big","file too large","email a recording","reduce audio size","make smaller","bitrate","voice memo size"]),
    Tool(id: "ringtone",   name: "Ringtone",         blurb: "Trim a clip into a ringtone",     icon: "bell.and.waves.left.and.right.fill",                     page: 5, asset: "tool_audiolab", keywords: ["ringtone","ring tone","ringtones","m4r","custom ringtone","make a ringtone","phone ringtone","song to ringtone","alarm sound"]),
    Tool(id: "audioedit",  name: "Trim & Fade",     blurb: "Trim a recording, cut the silences",         icon: "waveform.badge.minus",                page: 5, asset: "tool_audiolab", keywords: ["audio editor","edit audio","trim audio","cut audio","shorten audio","crop audio","fade","fade in","fade out","silence","remove silence","cut silence","dead air","gap"]),
    Tool(id: "audiomix",   name: "Join & Speed",     blurb: "Join clips, change the speed", icon: "waveform.path.badge.plus",                    page: 5, asset: "tool_audiolab", keywords: ["join audio","merge audio","combine audio","join videos","merge videos","combine videos","join clips","stitch","append","speed up audio","slow down audio","playback speed","faster","slower","2x","lecture speed"]),
    Tool(id: "audiotags",  name: "Name My Audio", blurb: "Names a song or recording and gives it a cover",  icon: "music.note.list",                     page: 5, asset: "tool_audiolab", keywords: ["album art","cover art","song info","song title","artist","album","id3","tags","rename song","music tags","metadata","artwork"]),
    Tool(id: "audioclean", name: "Audio Cleanup",    blurb: "Make a recording clearer",        icon: "wand.and.stars",                      page: 5, asset: "tool_audiolab", keywords: ["audio cleanup","clean up audio","clean audio","noise reduction","reduce noise","background noise","remove noise","hiss","hum","rumble","clearer","clearer voice","voice clarity","boost volume","normalize audio","even out volume","louder","noisy recording"]),
    Tool(id: "meetingnotes", name: "Meeting Notes",  blurb: "Notes and to-dos from a meeting",  icon: "person.2.wave.2.fill",                  page: 5, ai: true, asset: "tool_voicenotes", keywords: ["meeting notes","meeting","meeting minutes","minutes","recap","meeting recap","action items","meeting recording","record a meeting","call notes","interview","standup","stand-up","follow-up email","follow up email","turns","who said what"]),
    Tool(id: "soundboard", name: "Change a Voice",   blurb: "Chipmunk, robot, giant, alien and more", icon: "theatermasks.fill",                 page: 5, asset: "tool_audiolab", keywords: ["soundboard","voice changer","change my voice","change voice","robot voice","alien voice","monster voice","chipmunk","helium","giant","deep voice","funny voice","voice effect","voice fx","disguise","prank"]),
    Tool(id: "translate",  name: "Translate",        blurb: "Translate words, signs and speech",     icon: "character.bubble.fill",               page: 2, asset: "tool_translate", keywords: ["translate","translation","language","offline","camera","voice","conversation","spanish","french","menu","sign"]),
    Tool(id: "voicenotes", name: "Voice → Notes",    blurb: "Speak, and get tidy notes",       icon: "waveform.badge.mic",                  page: 2, ai: true, asset: "tool_voicenotes", keywords: ["voice","record","transcribe","transcript","meeting","notes","summary","action items","dictation","audio","speech","ai"]),
    Tool(id: "shield",     name: "Scam Check",   blurb: "Paste a text or email: is it a scam?",               icon: "shield.lefthalf.filled",              page: 2, ai: true, asset: "tool_shield", keywords: ["message shield","scam","phishing","spam","fraud","suspicious","text","email","link","safe","check","is this real","mom","ai"]),
    Tool(id: "contacts",   name: "Contacts",         blurb: "Tidy contacts and birthdays",  icon: "person.2.fill",                       page: 2, asset: "tool_contacts", keywords: ["contacts","duplicate","duplicates","merge","dedupe","de-dupe","backup","back up","vcf","vcard","export","phone","address book","clean up contacts","group","groups","birthday","birthdays","emergency","favorite","csv","excel","call reminder"]),
    // ── Page 3 · Tools, sensors & accessibility ──────────────────
    Tool(id: "light",      name: "Flashlight+",      blurb: "Torch, SOS and emergency light", icon: "flashlight.on.fill",                  page: 3, asset: "tool_light", keywords: ["flashlight","torch","light","strobe","sos","morse","screen light","mirror","selfie","dark","blink"]),
    Tool(id: "findphone",  name: "Find My Phone",    blurb: "Whistle and it rings, even on silent", icon: "ear.badge.waveform", page: 6, asset: "tool_findphone", keywords: ["find my phone","find phone","lost phone","where is my phone","whistle","whistle to find","ring my phone","phone finder","misplaced phone","cant find my phone","loud ring","silent mode"]),
    Tool(id: "fixit",      name: "Fix It",           blurb: "Snap a problem, see what it means and the fix", icon: "wrench.and.screwdriver.fill", page: 6, asset: "tool_fixit", keywords: ["fix","fix it","repair","broken","problem","warning light","dashboard light","check engine","car light","error code","washer error","dishwasher error","washing machine","router","wifi not working","no internet","stain","remove stain","plant dying","yellow leaves","laundry symbol","care label","what does this mean","how do i fix"]),
    Tool(id: "terms",      name: "What Am I Agreeing To?", blurb: "Terms, policies and update emails in plain words", icon: "doc.text.magnifyingglass", page: 9, ai: true, asset: "tool_terms", keywords: ["terms","terms of service","terms and conditions","privacy policy","policy update","updated terms","we've updated","agreement","cardholder agreement","fine print","what am i agreeing to","arbitration","explain terms","legal","contract","eula","user agreement","small print"]),
    Tool(id: "subfinder",  name: "Subscriptions",    blurb: "Find every subscription and what it costs a year", icon: "creditcard.and.123", page: 9, asset: "tool_subfinder", keywords: ["subscription","subscriptions","cancel subscription","what am i paying for","recurring charges","monthly charges","bank statement","card statement","netflix","spotify","save money","hidden charges","free trial"]),
    Tool(id: "parksign",   name: "Can I Park Here?", blurb: "Snap a parking sign: yes, no, or until when", icon: "parkingsign.circle.fill", page: 9, asset: "tool_parksign", keywords: ["parking sign","can i park here","can i park","parking rules","no parking","street cleaning","tow away","parking ticket","permit parking","2 hour parking","parking limit"]),
    Tool(id: "billsplit",  name: "Split the Bill",   blurb: "Snap the receipt, see what each person owes", icon: "person.2.fill", page: 10, asset: "tool_billsplit", keywords: ["split the bill","split bill","who owes what","restaurant bill","dinner bill","split a receipt","divide the bill","split check","tip","share the cost"]),
    Tool(id: "accident",   name: "Car Accident Kit", blurb: "What to do, their details, photos and a report", icon: "car.side.rear.and.collision.and.car.side.front", page: 10, asset: "tool_accident", keywords: ["car accident","accident","crash","fender bender","collision","insurance claim","other driver","exchange details","accident report","hit my car","car crash"]),
    Tool(id: "inventory",  name: "Home Inventory",   blurb: "What you own, with photos and values, for insurance", icon: "house.fill", page: 10, asset: "tool_inventory", keywords: ["home inventory","inventory","insurance","what i own","belongings","contents insurance","renters insurance","home insurance claim","list my stuff","valuables","serial numbers"]),
    Tool(id: "measure",    name: "Measure",          blurb: "Measure a room with your camera",   icon: "ruler.fill",                          page: 3, asset: "tool_measure", keywords: ["measure","tape","ruler","distance","height","area","room","ar","lidar","length","how tall","how far"]),
    Tool(id: "gpsdash",    name: "GPS Dashboard",    blurb: "Speedometer and parking alerts",     icon: "speedometer",                         page: 3, asset: "tool_gpsdash", keywords: ["speed","speedometer","gps","heading","altitude","hud","trip","drive","bike","mph","kph","dashboard","park","parking","parked","park here","my car","find my car","where did i park","where is my car","parking spot","parking meter","meter"]),
    Tool(id: "audiolab",   name: "Audio Lab",        blurb: "Tune an instrument, test speakers",        icon: "waveform",                            page: 3, asset: "tool_audiolab", keywords: ["tuner","guitar","pitch","tone","frequency","generator","speaker","test","earbuds","left right","water","eject","sound"]),
    Tool(id: "rest",       name: "Sleep Sounds",             blurb: "Rain, waves, fire, birdsong — mix your own",      icon: "moon.zzz.fill",                       page: 3, asset: "tool_rest", keywords: ["rest","sleep","white noise","pink","brown","rain","fan","noise","timer","snore","record","night","relax","focus","ocean","waves","thunder","storm","campfire","fire","forest","birds","crickets","stream","wind","train","plane","heartbeat","womb","baby","lullaby","music box","singing bowl","meditation","chimes","mix"]),
    Tool(id: "seeread",    name: "See & Read",       blurb: "Magnify and read small print aloud",     icon: "eye.square.fill",                     page: 3, ai: true, asset: "tool_magnify", keywords: ["see","read","magnifier","magnify","zoom","fine print","small text","contrast","loupe","glasses","read aloud","listen","tts","speak","ocr","text","simplify","plain english","describe","scene","blind","low vision","narrate","accessibility","lens"]),
    Tool(id: "colorvision",name: "Color Vision",     blurb: "Tell colors apart with your camera",       icon: "eyeglasses",                          page: 3, asset: "tool_colorvision", keywords: ["color","colour","blind","colorblind","daltonize","correct","name the color","what color","red green","accessibility","eyedropper","hex","paint"]),
    Tool(id: "fileviewer", name: "File Opener",      blurb: "Open files people send you",              icon: "doc.fill",                            page: 3, asset: "tool_lens", keywords: ["file","open","opener","viewer","docx","pages","keynote","numbers","xls","zip","epub","unknown","won't open","can't open","any file"]),
    Tool(id: "pricecheck", name: "Price Check",      blurb: "Compare sizes and prices in the store",  icon: "tag.fill",                            page: 3, asset: "tool_livecaptions", keywords: ["allergens","does this have nuts","gluten free","food label","ingredients check","price","unit price","compare","deal","cheaper","per 100g","per unit","budget","cart","shopping","grocery","value","label","ingredients","nutrition","additives","allergens"]),
    Tool(id: "vault",      name: "Vault",            blurb: "Lock away private photos and files",                    icon: "lock.fill",                           page: 3, asset: "tool_vault", keywords: ["passport expiry","when does my passport expire","licence expiry","id expiry","vault","secure","private","lock","face id","hidden","photos","notes","files","cards","safe"]),
    // Business tab (shown only to people who say they run a business): invoices and quotes as a clean PDF, with an unpaid list.
    Tool(id: "invoice",    name: "Invoices & Quotes", blurb: "Make a PDF invoice or quote, track unpaid", icon: "doc.text.fill",             page: 8, asset: "tool_sorted", keywords: ["invoice","invoices","quote","quotes","estimate","bill a customer","billing","receipt for customer","business","small business","freelance","contractor","unpaid","paid","overdue","customer","client","pdf invoice","send invoice"]),
    Tool(id: "mileage",    name: "Business Miles",   blurb: "Log drives, see a rough deduction",          icon: "car.fill",                  page: 8, asset: "tool_sorted", keywords: ["mileage","miles","mile log","mileage log","drive","driving","trip","business miles","irs","deduction","tax","car","travel","odometer","reimbursement","expense","accountant","small business","self employed","1099"]),
    Tool(id: "pricelist",  name: "Price List",       blurb: "Your prices, as a PDF and on invoices",        icon: "list.bullet.rectangle.fill", page: 8, asset: "tool_sorted", keywords: ["price list","prices","price sheet","rate card","rates","menu of services","services","products","catalog","quote","small business","what I charge","pricing"]),
    // Hubs: one place for jobs that belong together. Each job inside is the full tool it always was.
    Tool(id: "speechnotes", name: "Notes from Speech", blurb: "Live notes, or notes from a recording", icon: "waveform.and.mic", page: 2, ai: true, asset: "tool_voicenotes", keywords: ["action items","ai","audio","call notes","dictation","follow up email","follow-up email","interview","meeting","meeting minutes","meeting notes","meeting recap","meeting recording","minutes","notes","recap","record","record a meeting","speech","stand-up","standup","summary","transcribe","transcript","turns","voice","who said what","notes from speech"]),
    Tool(id: "audiostudio", name: "Audio Editor", blurb: "Trim, ringtone, join, clean up", icon: "slider.horizontal.3", page: 5, asset: "tool_audiolab", keywords: ["2x","alarm sound","append","audio cleanup","audio editor","background noise","boost volume","clean audio","clean up audio","clearer","clearer voice","combine audio","crop audio","custom ringtone","cut audio","cut silence","dead air","edit audio","even out volume","fade","fade in","fade out","faster","gap","hiss","hum","join audio","join clips","lecture speed","louder","m4r","make a ringtone","merge audio","noise reduction","noisy recording","normalize audio","phone ringtone","playback speed","reduce noise","remove noise","remove silence","ring tone","ringtone","ringtones","rumble","shorten audio","silence","slow down audio","slower","song to ringtone","speed up audio","stitch","trim audio","voice clarity","audio editor","ringtone","join","speed","cleanup"]),
]

/// Words that mean the same thing to a user. A query token is expanded to its whole group before
/// matching, so "image" finds photo/picture tools, "movie" finds Video, "declutter" finds Cleaner,
/// and so on — the thing that makes the search feel smart rather than literal.
enum SearchSynonyms {
    static let groups: [[String]] = [
        ["image", "images", "img", "photo", "photos", "picture", "pictures", "pic", "pics", "snapshot", "snap"],
        ["video", "videos", "movie", "movies", "clip", "clips", "film", "footage", "recording", "reel"],
        ["pdf", "document", "documents", "doc", "docs", "paper", "page", "pages", "form", "forms"],
        ["compress", "compressed", "shrink", "reduce", "smaller", "size", "downsize", "fit", "mb", "kb", "too big"],
        ["scan", "scanner", "scanning", "ocr", "recognize", "sign", "signature"],
        ["qr", "barcode", "code", "codes"],
        ["wifi", "wi-fi", "wireless", "network", "hotspot", "password"],
        ["translate", "translation", "translator", "language", "languages", "spanish", "french"],
        ["text", "words", "writing", "grammar", "rewrite", "proofread", "summarize", "reply"],
        ["voice", "audio", "sound", "mic", "microphone", "record", "speech", "dictation", "transcribe", "transcript"],
        ["clean", "cleaner", "cleanup", "clear", "storage", "space", "declutter", "free", "free up", "delete", "remove", "trash", "junk", "full"],
        ["duplicate", "duplicates", "dupe", "dupes", "similar", "copy", "copies", "same", "look-alike", "lookalike"],
        ["screenshot", "screenshots", "screen", "stitch", "long", "tall", "scroll"],
        ["flashlight", "torch", "light", "lamp", "strobe", "sos", "mirror"],
        ["lost", "find", "whistle", "misplaced", "where is my phone", "ring"],
        ["measure", "measurement", "ruler", "tape", "distance", "length", "area", "height", "ar"],
        ["magnify", "magnifier", "magnifying", "zoom", "enlarge", "loupe", "fine print", "read small"],
        ["speed", "speedometer", "gps", "location", "heading", "altitude", "hud", "dashboard"],
        ["color", "colour", "colors", "colours", "colorblind", "colourblind", "hex", "eyedropper"],
        ["sleep", "rest", "noise", "white noise", "relax", "snore", "night", "focus", "calm"],
        ["caption", "captions", "subtitle", "subtitles", "hearing", "deaf"],
        ["scam", "spam", "phishing", "fraud", "suspicious", "shield", "safe"],
        ["read", "aloud", "speak", "tts", "narrate", "listen", "spoken", "read out", "out loud", "say it", "hear"],
        ["metadata", "exif", "privacy", "strip", "redact", "scrub", "blur", "censor"],
        ["vault", "lock", "secure", "private", "hidden", "safe", "face id", "passcode"],
        ["enhance", "upscale", "sharpen", "denoise", "improve", "fix", "quality", "restore"],
        ["cutout", "cut out", "background", "remove background", "passport", "id photo", "headshot"],
        ["convert", "format", "heic", "jpg", "jpeg", "png", "mp4", "mov", "gif"],
        // 10 Dec, Manan's iPhone: one group held receipts, tables and contacts, so "receipt … expense spreadsheet"
        // offered "Turn an email signature into a contact". Three jobs, three groups.
        ["receipt", "receipts", "expense", "expenses", "bill", "bills"],
        ["table", "data", "extract", "spreadsheet", "spreadsheets", "csv", "sheet", "sheets", "excel"],
        ["contact", "contacts", "vcard", "business card"],
        ["level", "compass", "altimeter", "barometer", "magnet", "metal", "decibel", "db", "sensor", "instruments", "bubble"],
        ["camera", "capture", "viewfinder", "describe", "scene", "iso", "shutter", "raw", "exposure"],
        ["share", "upload", "send", "export", "ready"],
    ]
    /// All forms a token stands for (itself plus any group it belongs to).
    static func expand(_ token: String) -> Set<String> {
        var out: Set<String> = [token]
        for g in groups where g.contains(token) { out.formUnion(g) }
        return out
    }
}

/// Google-style ranked search across every tool: best matches first, then ok ones. Query tokens are
/// expanded through SearchSynonyms, so related words ("image"→photo, "movie"→video) still find the tool.
/// Every search box in the app (Home, All tools, Siri) ranks by meaning first (10 Dec): whole words, word families,
/// typos and words close in meaning. The older letter-match ranking only answers when meaning finds nothing
/// (a part-typed word like "flas").
@MainActor func searchTools(_ raw: String) -> [Tool] {
    // A request (two words or more, or Japanese, Chinese, Hindi): the tools Ask understood, nothing that only shares a word (same as Android).
    if let l = Ask.listed(raw, flows: []) {
        var t = l.filter { $0.kind == .tool }.compactMap { h in TOOLS.first { $0.id == h.id } }
        // One word: the tuned word list's own first answer is kept too ("medicine" -> Medicine reminders). Same as Android.
        if raw.split(whereSeparator: { $0.isWhitespace }).count == 1, let w = wordSearchTools(raw).first, !t.contains(where: { $0.id == w.id }) { t.append(w) }
        if !t.isEmpty { return t }
    }
    return wordSearchTools(raw)
}

/// One word, or nothing understood: meaning first, the tuned letter ranking for plain words.
@MainActor func wordSearchTools(_ raw: String) -> [Tool] {
    let docs = TOOLS.map { t in
        MeaningSearch.Doc(id: t.id, kind: .tool, title: (HomeShelves.jobName(t.id) ?? t.name) + " " + t.name, body: t.blurb, keywords: t.keywords)
    }
    var hits = MeaningSearch.rank(raw, docs: docs, synonyms: { SearchSynonyms.expand($0) }, related: { MeaningSearch.related($0) })
    // A whole sentence: only what answers it well is listed, not every tool sharing one word with it (1.2.71 listed "Watermark my ID" and "Hear the
    // words in a photo" under Manan's receipts-to-Excel request). Half the best score or more. Same as Android.
    let long = MeaningSearch.core(PlanReader.english(raw)).count >= 4
    if long, let top = hits.first?.score { hits = hits.filter { $0.score >= top * 0.5 } }
    let letters = long ? Array(letterSearchTools(raw).prefix(2)) : letterSearchTools(raw)
    // A sentence ("make my video smaller for whatsapp", "puedo traducir este menú"): the one understanding Describe uses leads (Ask),
    // so search and Describe name the same tool first. Plain words keep the tuned rankings below.
    if MeaningSearch.core(PlanReader.english(raw)).count >= 2 {
        let lead = Ask.order(raw).prefix(1).compactMap { id in TOOLS.first { $0.id == id } }
        if !lead.isEmpty {
            let rest = (hits.compactMap { h in TOOLS.first { $0.id == h.id } } + letters).filter { t in !lead.contains { $0.id == t.id } }
            var seen = Set<String>(); return (lead + rest).filter { seen.insert($0.id).inserted }
        }
    }
    if hits.isEmpty { return letters }
    // One plain word ("pdf", "hum"): the letter ranking is tuned tool by tool, so it leads and meaning adds the rest.
    if MeaningSearch.core(raw).count <= 1, !letters.isEmpty {
        let more = hits.compactMap { h in TOOLS.first { $0.id == h.id } }.filter { t in !letters.contains { $0.id == t.id } }
        return letters + more
    }
    // Ties go to the letter ranking's order (it knows which tool owns a word best).
    let order = Dictionary(letters.enumerated().map { ($1.id, $0) }, uniquingKeysWith: { a, _ in a })
    var ranked = hits.sorted { a, b in
        a.score != b.score ? a.score > b.score : (order[a.id] ?? Int.max) < (order[b.id] ?? Int.max)
    }.compactMap { h in TOOLS.first { $0.id == h.id }.map { ($0, h.score) } }
    // A tool that lives inside a bigger one comes first when it matches nearly as well ("join audio" opens Join).
    for (i, pair) in ranked.enumerated() {
        guard let home = pair.0.home, let h = ranked.firstIndex(where: { $0.0.id == home }), h < i, pair.1 >= ranked[h].1 * 0.8 else { continue }
        ranked.remove(at: i); ranked.insert(pair, at: h)
    }
    return ranked.map(\.0)
}

@MainActor func letterSearchTools(_ raw: String) -> [Tool] {
    let query = raw.lowercased().trimmingCharacters(in: .whitespaces)
    guard !query.isEmpty else { return [] }
    let tokens = query.split(separator: " ").map(String.init).filter { $0.count >= 2 }
    let expanded = tokens.map { SearchSynonyms.expand($0) }
    func score(_ t: Tool) -> Int {
        let name = t.name.lowercased(), blurb = t.blurb.lowercased(), keys = t.keywords.map { $0.lowercased() }
        var s = 0
        if name == query { s += 1000 }
        if name.hasPrefix(query) { s += 500 }
        if name.contains(query) { s += 250 }
        if keys.contains(query) { s += 200 }
        for (i, tok) in tokens.enumerated() {
            let forms = expanded[i]
            if name.contains(tok) { s += 120 }
            else if forms.contains(where: { name.contains($0) }) { s += 70 }
            // The best keyword for this word counts once — a long keyword list must not outrank a precise one.
            s += keys.map { k -> Int in
                if k == tok { return 90 }
                if forms.contains(k) { return 70 }                                  // synonym hits a keyword exactly
                // A very short keyword ("x" for X) only counts as a whole word, or "zzxqzzq" would find Post it.
                if k.contains(tok) || (k.count >= 3 && tok.contains(k)) { return 45 }
                if forms.contains(where: { k.contains($0) || (k.count >= 3 && $0.contains(k)) }) { return 28 }
                return 0
            }.max() ?? 0
            if blurb.contains(tok) { s += 25 }
            else if forms.contains(where: { blurb.contains($0) }) { s += 15 }
        }
        return s
    }
    var ranked = TOOLS.map { ($0, score($0)) }.filter { $0.1 > 0 }.sorted { $0.1 > $1.1 }
    // A tool that lives inside a bigger one comes first when it matches nearly as well: "join audio" opens Join,
    // not the whole Audio Editor.
    for (i, pair) in ranked.enumerated() {
        guard let home = pair.0.home, let h = ranked.firstIndex(where: { $0.0.id == home }), h < i,
              Double(pair.1) >= Double(ranked[h].1) * 0.8 else { continue }
        ranked.remove(at: i); ranked.insert(pair, at: h)
    }
    return ranked.map { $0.0 }
}

@MainActor func tools(onPage p: Int) -> [Tool] { TOOLS.filter { $0.page == p && $0.home == nil } }

/// Tool routing without AnyView: this @ViewBuilder switch is the single destination map.
/// Turns OFF the NavigationStack edge swipe-back while a tool is on screen. Tools need horizontal
/// drags of their own (Cleaner's drag-to-select, Scrub's redaction, crop/trim handles, sliders), and
/// the system back-swipe was stealing those gestures — a drag would pop the tool and peek the home
/// grid instead of doing the tool's job. The nav-bar Back button is always present, so back is never
/// lost. The gesture is restored when the tool is dismissed.
private struct NoSwipeBack: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController { Holder() }
    func updateUIViewController(_ vc: UIViewController, context: Context) {}
    final class Holder: UIViewController {
        private func nav() -> UINavigationController? {
            var p: UIViewController? = self
            while let cur = p { if let n = cur as? UINavigationController { return n }; p = cur.parent }
            return navigationController
        }
        override func didMove(toParent parent: UIViewController?) {
            super.didMove(toParent: parent)
            nav()?.interactivePopGestureRecognizer?.isEnabled = false
        }
        override func viewWillAppear(_ animated: Bool) {
            super.viewWillAppear(animated)
            nav()?.interactivePopGestureRecognizer?.isEnabled = false
        }
        override func viewWillDisappear(_ animated: Bool) {
            super.viewWillDisappear(animated)
            nav()?.interactivePopGestureRecognizer?.isEnabled = true
        }
    }
}
extension View {
    func disablesSwipeBack() -> some View {
        background(NoSwipeBack().frame(width: 0, height: 0).accessibilityHidden(true))
    }
}

struct ToolDestination: View {
    let id: String
    @EnvironmentObject var store: StoreManager
    var body: some View {
        // Pro tools show the unlock screen for free users. Test/screenshot builds bypass the gate so
        // the every-tool smoke suite and the store-screenshot capture still reach the real tools.
        Group {
            if let tool = TOOLS.first(where: { $0.id == id }), tool.pro, !store.isPremium, !Launch.uitest, !Launch.screenshots, !AppEnv.isTestBuild {
                ProLockView(tool: tool)
            } else {
                destination
            }
        }
        // Carry the tool id down into the shared ToolPage scaffold so it can show the right page art.
        .environment(\.toolID, id)
        .environment(\.startAgain, { Launch.startedOver = true; round += 1 })
        .id(round)
    }
    /// "Start over" builds the page anew: nothing typed, picked, chosen or made before can stay behind.
    @State private var round = 0

    @ViewBuilder private var destination: some View {
        switch id {
        // ── Page 1 ──
        case "fitit": FitItView()
        case "scan": ScanView()
        case "studio": StudioView()
        case "video": VideoView()
        case "formatfix": FormatFixView()
        case "qrwifi": QRWifiView()
        case "stitch": StitchView()
        case "scrub": ScrubView()
        case "shareready": ShareReadyView()
        // ── Page 2 ──
        case "light": FlashlightView()
        case "findphone": FindPhoneView()
        case "fixit": FixItView()
        case "subfinder": SubFinderView()
        case "terms": TermsView()
        case "parksign": ParkSignView()
        case "billsplit": BillSplitView()
        case "accident": AccidentKitView()
        case "inventory": HomeInventoryView()
        case "contacts": ContactsView()
        case "magnify": MagnifierView()
        // ── Page 3 ──
        case "translate": TranslateView()
        case "voicenotes": VoiceNotesView()
        case "speechnotes": ToolHub(id: "speechnotes")
        case "audiostudio": ToolHub(id: "audiostudio")
        case "livecaptions": LiveCaptionsView()
        case "cleaner": CleanerView()
        case "shrinkvideos": ShrinkView(media: .videos)
        case "shrinkphotos": ShrinkView(media: .photos)
        case "reclaim": ReclaimView()
        // Everything else is being built — show an honest placeholder, never a blank screen.
        case "lens": LensView()
        case "memory": MemoryView()
        case "sorted": SortedView()
        case "colorvision": ColorVisionView()
        case "gpsdash": GPSDashboardView()
        case "audiolab": AudioLabView()
        case "rest": RestView()
        case "describe": SceneDescriberView()
        case "procam": ProCameraView()
        case "measure": MeasureARView()
        case "sensors": InstrumentsView()   // a loud-noise or plant-light alert opens the sensors themselves
        case "shield": ShieldView()
        case "datagrab": DataGrabView()
        case "textstudio": TextStudioView()
        case "thinking": ThinkBoxView()
        case "untangle": UntangleView(embedded: true)
        case "vault": VaultView()
        case "fileviewer": FileViewerView()
        case "warranty": WarrantyView()
        case "pricecheck": PriceCheckView()
        case "invoice": InvoiceView()
        case "mileage": MileageView()
        case "pricelist": PriceListView()
        case "identify": IdentifyView()
        case "seeread": SeeReadView()
        case "pdfredact": PDFRedactView()
        case "pdfannotate": PDFAnnotateView()
        case "pdfconvert": PDFConvertView()
        case "pdfpages": PDFPagesView()
        case "pdfsign": SignPDFView()
        case "pdfprotect": PDFProtectView()
        case "pdfsearchable": PDFSearchableView()
        case "pdfform": PDFFormView()
        case "zipmaker": ZipMakerView()
        case "animate": AnimateView()
        case "celebrate": CelebrateView()
        case "post": PostItView()
        case "funny": FunnyMomentView()
        case "beatreel": BeatReelView()
        case "trailer": TrailerView()
        case "collage": CollageView()
        case "faceemoji": FaceEmojiView()
        case "comicstrip": ComicStripView()
        case "scenes": SceneSwapView()
        case "meme": MemeMakerView()
        case "sticker": StickerMakerView()
        case "medreminder": MedRemindersView()
        case "daydiary": DayDiaryView()
        case "daydiary-record": DayDiaryView(recordNow: true)
        case "daydiary-month": MonthlyReviewView()   // the month's review, opened from its notification or the diary
        case "planner": PlannerView()
        case "brief": DailyBriefView()
        case "pricewatch": PriceWatchView()
        case "cards": BusinessCardsView()
        case "myalerts": MyAlertsView()
        case "menu": MenuView()
        case "audioconvert": AudioConvertView()
        case "audiocompress": AudioCompressView()
        case "audiomix": AudioMixView()
        case "audiotags": AudioTagsView()
        case "ringtone": RingtoneView()
        case "audioedit": AudioEditView()
        case "audioclean": AudioCleanView()
        case "meetingnotes": MeetingNotesView()
        case "soundboard": SoundboardView()
        case "pendingalerts" where Launch.uitest: PendingAlertsReadout()   // UI tests: every reminder iPhone is holding
        // A ready-made tool by its id ("run-watermark-id"): used by the promise checks in the UI tests and by links.
        case let r where r.hasPrefix("run-") && ChainTemplates.all.contains(where: { $0.id == String(r.dropFirst(4)) }):
            ChainRunView(chain: ChainTemplates.all.first(where: { $0.id == String(r.dropFirst(4)) })!)
        default: ComingSoonView(id: id)
        }
    }
}

enum AppEnv {
    /// True in TestFlight and App Store review (both use a sandbox receipt) and in Debug builds — so
    /// beta testers and reviewers can open every tool without paying. A real App Store install has a
    /// production receipt, so the Pro gate stays on for paying users.
    static var isTestBuild: Bool {
        if Launch.freeAccount { return false }
        #if DEBUG
        return isTest(receipt: nil, debug: true)
        #else
        return isTest(receipt: Bundle.main.appStoreReceiptURL?.lastPathComponent, debug: false)
        #endif
    }
    static func isTest(receipt: String?, debug: Bool) -> Bool { debug || receipt == "sandboxReceipt" }
}

enum Launch {
    /// When the first screen appeared. Work nobody is waiting for starts a moment after it (22 Dec: the morning summary and
    /// the "For you" cards read the contacts while the first screen was being drawn, and both queued for the same system
    /// lock: 2.5 s on the build Mac before Home could be touched).
    @MainActor static var shownAt: Date?
    @MainActor static func settled() async {
        for _ in 0..<100 where shownAt == nil { try? await Task.sleep(for: .milliseconds(100)) }
        let left = 1.2 - Date().timeIntervalSince(shownAt ?? .distantPast)
        if left > 0 { try? await Task.sleep(for: .seconds(left)) }
    }
    static var args: [String] { ProcessInfo.processInfo.arguments }
    static var route: String? { args.firstIndex(of: "-route").flatMap { args.indices.contains($0 + 1) ? args[$0 + 1] : nil } }
    static var screenshots: Bool { args.contains("-screenshots") }
    static var uitest: Bool { args.contains("-uitest") }
    static var live: Bool { args.contains("-live") }
    /// UI tests only: the app as someone without Pro sees it.
    static var freeAccount: Bool { uitest && args.contains("-freeaccount") }
    /// Whether camera / mic / audio should auto-start: normally yes; in the `-live` UI test that
    /// deliberately drives those paths yes; in the ordinary `-uitest` smoke run no.
    static var startHardware: Bool { !uitest || live }
    /// UI tests can't drive the system photo picker reliably, so with `-sample` each tool preloads
    /// a generated sample (photo, screenshots, receipt, movie) and the flow runs like a user's would.
    static var sample: Bool { args.contains("-sample") && !startedOver }
    /// "Start over" was tapped: a test's sample isn't put back, so what is left behind can be seen.
    nonisolated(unsafe) static var startedOver = false
    /// UI test only: Translate's translator never answers, to prove the screen stops waiting and says so.
    static var stallTranslate: Bool { uitest && args.contains("-stalltranslate") }
}

/// Five tabs, each with its own job (Manan, 24 Nov): Home, the front door — say it, or start with what you have; Tools,
/// every tool by what it works on; Build, making your own tools and reminders; My stuff, what Tenzy keeps for you; and
/// Settings.
/// Three tabs (Manan, 25 Nov): Home holds the whole app (All helpers is a page off it), My stuff holds what's yours
/// (Build a helper is a page off it), and Settings. The old Tools and Build tabs live on as those pages.
enum RootTab: String, CaseIterable { case home, mine, settings
    /// The tab a launch route opens on (store screenshots, UI tests, a notification).
    static func from(route: String?) -> RootTab {
        guard let r = route else { return .home }
        if r == "mystuff" || r == "build" || r == "buildhelper" { return .mine }
        if r == "settingstab" { return .settings }
        return .home
    }
    /// Old tab names still used by routes and links: the page that replaced them.
    static func page(for route: String) -> String? {
        if route == "tools" || route.hasPrefix("hometab-") { return "allhelpers" }
        if route == "build" { return "buildhelper" }
        return nil
    }
    var icon: String {
        switch self {
        case .home: return "house.fill"
        case .mine: return "tray.full.fill"
        case .settings: return "gearshape.fill"
        }
    }
    /// The label in the person's language. "Home" alone is also an address label (Contacts), translated as a place
    /// ("Privat", "Casa", "自宅"), so the tab looks up its own word.
    var shown: String {
        guard self == .home else { return L(label) }
        let t = L("Home (tab)")
        return t == "Home (tab)" ? "Home" : t
    }

    var label: String {
        switch self {
        case .home: return "Home"
        case .mine: return "My stuff"
        case .settings: return "Settings"
        }
    }
    /// Kept from the two-tab bar so the UI tests' names still find Home and My stuff.
    var testID: String {
        switch self {
        case .home: return "builder-entry"
        case .mine: return "mystuff-tab"
        case .settings: return "settings-tab"
        }
    }
}

/// The bottom tab bar: five even places, the picked one lifted on a soft pill of the theme's colour.
/// The Figma tab bar (spec §4): a floating glass bar (r=32), three tabs — the active one a lime pill
/// with dark-ink icon + label, the rest transparent with lavender icon + label. On the Pro themes the
/// same shape uses the theme's own surface/accent so every look keeps the floating-pill bar.
private struct TenzyTabBar: View {
    @Binding var selection: RootTab
    var body: some View {
        HStack(spacing: HandySpacing.s4) {
            ForEach(RootTab.allCases, id: \.self) { item($0) }
        }
        .padding(6)
        .background {
            if Look.aurora { GlassPanel(radius: 32) }
            else {
                Capsule().fill(.ultraThinMaterial)
                    .overlay(Capsule().stroke(HandyColor.border, lineWidth: 1))
            }
        }
        .padding(.horizontal, HandySpacing.s16)   // spec §4: Bar inset 16 px each side
        .padding(.top, 6)
        .padding(.bottom, 2)
    }
    @ViewBuilder private func item(_ t: RootTab) -> some View {
        let on = selection == t
        Button {
            if selection == t { NotificationCenter.default.post(name: .tabReselected, object: t.rawValue); return }
            HandyHaptics.light()
            selection = t   // instant tab swap: animating it reflowed the Home flow (6-across then 3) on every switch
        } label: {
            VStack(spacing: 2) {
                Image(systemName: t.icon).font(.nunito(size: 20, weight: .semibold))   // spec: icon 20
                Text(t.shown).font(.nunito(size: 13, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.8)   // spec: SemiBold 13
            }
            .foregroundStyle(on ? HandyColor.onAccent : HandyColor.textSecondary)   // active = ink #0B0A2A
            .frame(maxWidth: .infinity, minHeight: 52)   // spec: tab ~113.6 × 52, r=26
            .background(on ? AnyShapeStyle(HandyColor.accent) : AnyShapeStyle(Color.clear), in: Capsule())
            .shadow(color: Look.aurora && on ? HandyColor.accent.opacity(0.40) : .clear, radius: 8)
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(t.testID)
        .accessibilityLabel(t.shown)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// Empty state for the Search tab before anything is typed.
private struct SearchPrompt: View {
    var body: some View {
        VStack(spacing: 10) {
            Image(systemName: "magnifyingglass").font(.nunito(size: 34)).foregroundStyle(HandyColor.textSecondary)
            Text(L("Search every tool")).font(HandyFont.cardTitle)
            Text(L("Type what you want to do — shrink a photo, scan a receipt, make a QR code."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                .multilineTextAlignment(.center).padding(.horizontal, 32)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

struct HomeView: View {
    @EnvironmentObject var store: StoreManager
    @ObservedObject private var theme = ThemeManager.shared   // re-skin the home grid live on a theme change
    @State private var showPaywall = false
    @State private var page = 1
    @State private var tab: RootTab = RootTab.from(route: Launch.route)
    @State private var search = ""
    @FocusState private var searching: Bool
    @State private var path: [String] = Self.routePath
    /// The page a -route launch opens.
    private static let routePath: [String] = Launch.route.flatMap { r in
        // The old Tools / Build tabs are pages now. Checked first: the screenshot list still names them as tabs, and
        // that left a launch on "tools" or "build" on the tab with no page (25 Nov tests).
        if let p = RootTab.page(for: r) { return [p] }
        if r.hasPrefix("onboarding") || ScreenshotDemo.homeRoutes.contains(r) { return nil }
        return [r]
    } ?? []

    private let captions = ["Everyday essentials", "Power tools", AIEngine.cloudOn ? "AI · Apple Intelligence" : "AI · on your phone", "Think & plan"]

    /// True while the search box has text — the grid is replaced by results that span every page.
    private var hasSearch: Bool { !search.trimmingCharacters(in: .whitespaces).isEmpty }
    /// Subtitle under the wordmark: a live result count while searching, else the page name.
    private var headerCaption: String {
        if hasSearch { let n = searchTools(search).count; return "\(n) result\(n == 1 ? "" : "s")" }
        return store.isPremium ? "Pro · unlimited" : captions[page - 1]
    }

    var body: some View {
        NavigationStack(path: $path) {
            VStack(spacing: 0) {
                Group {
                    switch tab {
                    case .home:
                        // The front door: say it, or start with what you have.
                        BuilderView(face: .home)
                    case .mine:
                        // Everything that's yours: your tools, reminders, history and sheets.
                        AutomationsView(tab: true)
                    case .settings:
                        SettingsView()
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                BannerAd()
                TenzyTabBar(selection: $tab)
            }
            .id(theme.current)   // force a full re-skin of the grid when the theme changes
            .background(TenzyBackdrop())
            .navigationDestination(for: String.self) { id in
                let _ = ToolDays.note(id)   // the days each tool is used: what an autorun offer is built on
                switch id {
                case "settings": SettingsView().toolbarRole(.editor)
                case "alltools": AllToolsView().toolbarRole(.editor)
                case "setup": SetupView(onDone: { path.removeLast() }).toolbarRole(.editor)
                case "privacy": PrivacyView().toolbarRole(.editor)
                case "builder": BuilderView().toolbarRole(.editor)
                case "builderdemo": BuilderView(showDemo: true).toolbarRole(.editor)   // Settings › How Tenzy works › Show me one
                case "mytools": BuilderView(openMine: true).toolbarRole(.editor)   // My stuff › My tools
                case "readymade": BuilderView(openReadyMade: true).toolbarRole(.editor)   // My stuff › Ready-made tools
                case "explore": AllToolsView().toolbarRole(.editor)   // retired list: the same page as Settings › All tools
                case "automations": AutomationsView().toolbarRole(.editor)   // the personal-assistant hub
                case "myreminders": ReminderMakerView().toolbarRole(.editor)   // Build a reminder (Build a tool, My stuff)
                case "results": HistoryView().toolbarRole(.editor)   // a finished-job notification lands here
                case "sheets": SheetsView().toolbarRole(.editor)   // My stuff › Sheets
                case "askstuff": AskStuffView().toolbarRole(.editor)   // My stuff › Ask your stuff
                case "recentlydeleted": RecentlyDeletedView().toolbarRole(.editor)   // My stuff › Recently deleted (30 days)
                case "describecheck": if DescribeCheck.shown() { DescribeCheckView() } else { SettingsView() }      // TestFlight only
                case "answercheck": AnswerCheckView()                // TestFlight: grade Think it through on the phone
                case "smartruns": SmartRunsView()                     // My stuff › Set an autorun, and its notifications
                case "smartreceipts": SmartReceiptsReview()           // the receipts an autorun found, waiting for a look
                case "smartdrives": SmartDrivesReview()               // the drives an autorun found, waiting for a look
                case "smartvideos": SmartVideosReview()               // smaller copies of heavy videos, waiting for a look
                case "smartposts": SmartPostsReview()                 // today's best clips, ready to post
                case "autorunresults": AutorunResultsView()          // several autoruns finished together: one tap to each
                case "smartcollage": SmartCollageReview()             // the day's collage
                case "smartcards": SmartCardsReview()                 // today's business cards, waiting for a look
                case "smartpapers": SmartPapersReview()               // today's paper, made into searchable PDFs
                case "smartweek": SmartWeekReview()                   // the week's film
                case "smartcontacts": SmartContactsReview()           // the week's contacts copy, and who's gone
                case "smartmemos": SmartMemosReview()                 // voice memos, written up
                case "smartinvoices": SmartInvoicesReview()           // overdue invoices, a reminder ready for each
                case "smarttidy": SmartTidyReview()                   // old screenshots, duplicates and burst frames, for a look
                // Home › See all: every helper on one map, with the ready-made flows of each section.
                case "allhelpers": BuilderView(face: .tools, asPage: true).background(TenzyBackdrop()).toolbar(.hidden, for: .navigationBar)
                // My stuff › Build a helper: start from nothing, from a ready-made one, or say it.
                case "buildhelper": BuilderView(face: .build, asPage: true).background(TenzyBackdrop()).toolbar(.hidden, for: .navigationBar)
                case let c where c.hasPrefix("category-"):   // Tools › a category: every one of its tools
                    // Its own "‹ Tools" back button and Tenzy's ground, so the bar is hidden (it showed a second back).
                    BuilderView(face: .category(String(c.dropFirst("category-".count))))
                        .background(TenzyBackdrop())
                        .toolbar(.hidden, for: .navigationBar)
                // Every tool page keeps its bar (Back, Done) after a Share sheet or any other screen closes over it —
                // the root's hidden bar must never leak onto it (28 Nov).
                // A ready-made flow's page has its own pinned Done (PinnedDone) as its one way out. Forcing the bar visible
                // here put the bar's round Back above that Done — two buttons doing the same job (29 Nov, Manan).
                case let r where r.hasPrefix("run-"):
                    ToolDestination(id: id).toolbar(.hidden, for: .navigationBar).disablesSwipeBack()
                default:
                    ToolDestination(id: id).toolbarRole(.editor).toolbar(.visible, for: .navigationBar).disablesSwipeBack()
                }
            }
            .toolbar(.hidden, for: .navigationBar)
            .onChange(of: path) { _, p in searching = false; if p.last == "paywall" { path.removeLast(); showPaywall = true } }
            .onAppear {
                if Launch.route == "paywall" { showPaywall = true }
                if Launch.route == "explore" { path = ["explore"] }
                if ToolSchedules.hasPending { path = ["builder"] }   // launched by tapping a tool reminder
                // 12 Dec: a file opened in Tenzy from Files while Tenzy was closed arrived before this screen listened,
                // and Manan landed on Home with nothing opened. A waiting file always opens File Opener.
                if FileOpenInbox.shared.hasPending { path = ["fileviewer"] }
                if DetailsInbox.shared.reply != nil { path = ["contacts"] }   // a details reply tapped while Tenzy was closed
            }
            .onReceive(NotificationCenter.default.publisher(for: .showPaywall)) { _ in showPaywall = true }
            .onReceive(NotificationCenter.default.publisher(for: .showMyStuff)) { _ in path = []; tab = .mine }
            .onReceive(NotificationCenter.default.publisher(for: OutsideAction.notification)) { _ in OutsideActions.run() }
            .onReceive(NotificationCenter.default.publisher(for: .showTab)) { n in
                guard let raw = n.object as? String else { return }
                if let page = RootTab.page(for: raw) {   // "tools" / "build" are pages now
                    withAnimation(.spring(response: 0.3, dampingFraction: 0.8)) { tab = raw == "build" ? .mine : .home }
                    path = [page]; return
                }
                guard let t = RootTab(rawValue: raw) else { return }
                path = []; withAnimation(.spring(response: 0.3, dampingFraction: 0.8)) { tab = t }
            }
            .onReceive(NotificationCenter.default.publisher(for: .openTool)) { n in
                // Opened from inside the app (a helper, a list): go one step deeper so Back returns there.
                // Opened from outside (a notification, a widget, a cold start): start fresh at that tool.
                guard let named = n.object as? String else { return }
                // A finished job's alert goes back to the page that did it, exactly as it was left: the result, or a sheet
                // showing it, exists nowhere else yet.
                let id = OpenFromAlert.page(named)
                if let back = OpenFromAlert.back(to: named, in: path) {
                    if back.count < path.count { OpenFromAlert.closeEverythingOnTop(); path = back }
                    return
                }
                HomePicks.noteUse(id)   // Home's twelve learn what this person really opens
                // Settings is a tab now: going there (after a language change, say) lands on the tab, not a copy of it.
                if id == "settings" { path = []; tab = .settings; return }
                // 1 Dec: a tapped Sleep alert landed back on the tool being used — that tool had a sheet open, and the page
                // changed underneath it. From outside the app (no "from"), close anything open on top first.
                let fromInside = (n.userInfo?["from"] as? String) != nil
                if !fromInside { showPaywall = false; OpenFromAlert.closeEverythingOnTop() }
                if path.last == id { return }
                // 10 Dec, on Manan's iPhone: a helper opened from the Helpers page's search came Back to Home, losing the
                // search — the page sending it wasn't the one named in "from". Anything opened from inside goes one deeper.
                if fromInside, !path.isEmpty { path.append(id) } else { path = [id] }
            }
            .onReceive(NotificationCenter.default.publisher(for: .closeTopPage)) { _ in if !path.isEmpty { path.removeLast() } }
            // A tapped alert that opened Tenzy from closed waits for this screen, then goes to its own page.
            .onAppear { DispatchQueue.main.async { OpenFromAlert.screenIsListening() } }
            .overlay(alignment: .topLeading) {
                // UI tests read which page is showing (a tapped alert must land on its own page).
                if Launch.uitest || UserDefaults.standard.bool(forKey: "uitest.marker") { Color.clear.frame(width: 8, height: 8).accessibilityElement().accessibilityLabel(path.last ?? tab.rawValue).accessibilityIdentifier("current-page").allowsHitTesting(false) }
            }
            // "Pick up where you left off" — only on the Home front door, never over a tool you're still in.
            .overlay(alignment: .bottom) { if path.isEmpty && tab == .home { DraftNudgeBanner() } }
            .onReceive(NotificationCenter.default.publisher(for: .showSetup)) { _ in if !(Launch.route?.hasPrefix("onboarding") ?? false) { path = ["setup"] } }
            .sheet(isPresented: $showPaywall) {
                PaywallView().presentationDetents([.large]).presentationDragIndicator(.visible)
                    .presentationBackground(HandyColor.surfaceRaised).presentationCornerRadius(HandyRadius.sheet)
            }
        }
    }

    private var header: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: HandySpacing.s4) {
                HStack(alignment: .firstTextBaseline, spacing: HandySpacing.s12) {
                    Text(L("Tenzy")).font(HandyFont.display)
                    // Tapping a page tab always leaves search and shows that page — so the tabs are
                    // never dead while a search is up (the "con" bug: tabs changed only the caption).
                    PageTabs(page: $page, active: !hasSearch) { n in
                        withAnimation(.easeOut(duration: HandyMotion.fast)) { page = n; search = "" }
                        searching = false
                    }
                }
                Text(headerCaption)
                    .font(.nunito(size: 14)).foregroundStyle(HandyColor.textSecondary)
                    .animation(.easeOut(duration: HandyMotion.fast), value: page)
            }
            Spacer()
            HStack(spacing: HandySpacing.s8) {
                if !store.isPremium {
                    Button { showPaywall = true } label: {
                        Image(systemName: "crown.fill").font(.nunito(size: 18)).foregroundStyle(HandyColor.accent)
                            .frame(width: 40, height: 40).background(HandyColor.accentSoft, in: Circle())
                    }.accessibilityLabel(L("Go Pro"))
                }
                NavigationLink(value: "settings") {
                    Image(systemName: "gearshape").font(.nunito(size: 18)).foregroundStyle(HandyColor.textSecondary).frame(width: 40, height: 40)
                }.accessibilityLabel(L("Settings"))
            }
        }
        .padding(.horizontal, HandySpacing.gutter)
        .padding(.top, HandySpacing.s8)
        .padding(.bottom, HandySpacing.s12)
    }
}

/// The 1 · 2 · 3 page selector that sits beside the wordmark.
struct PageTabs: View {
    @Binding var page: Int
    /// While a search is showing, no tab reads as "selected" (you're not on a page).
    var active: Bool = true
    var onPick: (Int) -> Void
    var body: some View {
        HStack(spacing: HandySpacing.s4) {
            ForEach(1...3, id: \.self) { n in
                let on = active && page == n
                Button { onPick(n) } label: {
                    Text("\(n)")
                        .font(.nunito(size: 15, weight: .semibold))
                        .frame(width: 28, height: 28)
                        .background(on ? HandyColor.accent : HandyColor.accentSoft, in: Circle())
                        .foregroundStyle(on ? Color.white : HandyColor.accent)
                }
                .accessibilityLabel("Page \(n)")
            }
        }
    }
}

/// A rounded search field that filters every tool as you type.
struct SearchField: View {
    @Binding var text: String
    var focused: FocusState<Bool>.Binding
    var body: some View {
        HStack(spacing: HandySpacing.s8) {
            Image(systemName: "magnifyingglass").foregroundStyle(HandyColor.textSecondary)
            TextField(L("What do you need to do?"), text: $text)
                .focused(focused)
                .autocorrectionDisabled().textInputAutocapitalization(.never).submitLabel(.search)
                .onSubmit { focused.wrappedValue = false }
                .toolbar {
                    ToolbarItemGroup(placement: .keyboard) {
                        Spacer()
                        Button(L("Done")) { focused.wrappedValue = false }
                    }
                }
            if !text.isEmpty {
                Button { text = ""; focused.wrappedValue = false } label: { Image(systemName: "xmark.circle.fill").accessibilityLabel(L("Clear")).foregroundStyle(HandyColor.textSecondary) }
                    .accessibilityLabel(L("Clear search"))
            }
        }
        .padding(.horizontal, HandySpacing.s12).padding(.vertical, HandySpacing.s8)
        .background(HandyColor.surface, in: Capsule())
        .overlay(Capsule().stroke(HandyColor.border, lineWidth: 1))
    }
}

/// Ranked results across every page, best match first.
struct SearchResults: View {
    let query: String
    private let cols = [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)]
    /// The full list once typing pauses (Ask reads the request); until then the quick word list, so a keystroke never waits.
    @State private var full: (String, [Tool])?
    var body: some View {
        let results = full.flatMap { $0.0 == query ? $0.1 : nil } ?? wordSearchTools(query)
        Group {
        ScrollView {
            if results.isEmpty {
                VStack(spacing: HandySpacing.s8) {
                    Image(systemName: "magnifyingglass").font(.nunito(size: 36)).foregroundStyle(HandyColor.textSecondary)
                    Text(L("No tools match “\(query)”")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                    Text(L("Try “photo”, “pdf”, “scan”, or “ai”.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }.frame(maxWidth: .infinity).padding(.top, HandySpacing.s48)
            } else {
                LazyVGrid(columns: cols, spacing: HandySpacing.s12) {
                    ForEach(Array(results.enumerated()), id: \.element.id) { _, t in
                        NavigationLink(value: t.id) { ToolCard(tool: t) }.buttonStyle(ToolCardPress())
                    }
                }
                .padding(.horizontal, HandySpacing.gutter).padding(.top, HandySpacing.s4).padding(.bottom, HandySpacing.s16)
            }
        }
        .scrollDismissesKeyboard(.immediately)
        }
        .task(id: query) { full = nil; try? await Task.sleep(nanoseconds: 220_000_000); if !Task.isCancelled { full = (query, searchTools(query)) } }
    }
}

/// One page of ten tools, 2 across. Cards size to their content (icon + title + 2-line blurb) inside a
/// scroll view, so a longer blurb like "White noise + snore recorder" is never clipped. It fills the
/// page without scrolling where there's room, and scrolls a little on shorter phones instead of cutting
/// text off — the earlier fixed 2×5 "fill the screen" grid forced each row too short and clipped blurbs.
struct ToolGridPage: View {
    @EnvironmentObject var store: StoreManager
    let page: Int
    private let cols = [GridItem(.flexible(), spacing: HandySpacing.s12), GridItem(.flexible(), spacing: HandySpacing.s12)]
    var body: some View {
        GeometryReader { geo in
            let items = tools(onPage: page)
            let rows = max(1, Int(ceil(Double(items.count) / 2.0)))   // 2 columns
            let vInsets = HandySpacing.s4 + HandySpacing.s12          // top + bottom padding below
            let gaps = HandySpacing.s12 * CGFloat(rows - 1)
            // Grow the rows to fill the page as equal blocks; never below the readable minimum (then it
            // scrolls on a short phone instead of clipping). This removes the dead space at the bottom.
            let rowH = max(104, (geo.size.height - vInsets - gaps) / CGFloat(rows))
            ScrollView {
                LazyVGrid(columns: cols, spacing: HandySpacing.s12) {
                    ForEach(items) { t in
                        NavigationLink(value: t.id) { ToolCard(tool: t, height: rowH) }.buttonStyle(ToolCardPress())
                    }
                }
                .padding(.horizontal, HandySpacing.gutter)
                .padding(.top, HandySpacing.s4)
                .padding(.bottom, HandySpacing.s12)
            }
            .scrollBounceBehavior(.basedOnSize)
        }
    }
}

/// The full catalog on its own page, reached from Settings → "What Tenzy does". Every tool is a visual
/// card (its themed art / gradient), grouped by what each of the three pages is for, tap to open. This
/// is what moved out of Settings so that screen stays short and sharp.
struct AllToolsView: View {
    @EnvironmentObject var store: StoreManager
    @ObservedObject private var theme = ThemeManager.shared
    private let cols = [GridItem(.flexible(), spacing: HandySpacing.s12), GridItem(.flexible(), spacing: HandySpacing.s12)]
    // The same eight groups, in the same order, as Home's tabs — one map of Tenzy, not two (23 Nov audit).
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s24) {
                Text(L("Every tool in one place. Tap any to open it."))
                    .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, HandySpacing.gutter)
                ForEach(HomeShelves.all) { group in
                    VStack(alignment: .leading, spacing: HandySpacing.s12) {
                        Text(L(group.title).uppercased()).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                            .padding(.horizontal, HandySpacing.gutter)
                        LazyVGrid(columns: cols, spacing: HandySpacing.s12) {
                            ForEach(group.tools.compactMap { id in TOOLS.first { $0.id == id } }) { t in
                                NavigationLink(value: t.id) { ToolCard(tool: t, height: 128) }.buttonStyle(ToolCardPress())
                            }
                        }
                        .padding(.horizontal, HandySpacing.gutter)
                    }
                }
            }
            .padding(.top, HandySpacing.s12)
            .padding(.bottom, HandySpacing.s24)
        }
        .background(Ground())
        .id(theme.current)   // re-skin live if the theme changes while this page is open
        .navigationTitle(L("What Tenzy does"))
        .navigationBarTitleDisplayMode(.inline)
    }
}

extension Tool {
    /// A stable, colourful gradient for the Aurora look — each tool keeps the same pair, spread across C's palette.
    var auroraGradient: [Color] {
        let sets: [[UInt32]] = [[0x7B5CFF, 0xFF4FA3], [0xFF4FA3, 0xFF9A3D], [0x2FD9FF, 0x7B5CFF], [0xD2FF3A, 0x2FD9FF], [0xFFD93D, 0xFF9A3D], [0xFF4FA3, 0x7B5CFF], [0x2FD9FF, 0xD2FF3A]]
        var h = 5381; for b in id.utf8 { h = (h &* 33) &+ Int(b) }
        let s = sets[abs(h) % sets.count]
        return [Color(hex: s[0]), Color(hex: s[1])]
    }
}

/// Home grid card. The tool's themed illustration fills the card as a background LAYER; a scrim
/// fades it into the surface colour toward the bottom; the icon, name and blurb sit on top as the
/// last ZStack layer, so they are always drawn over the art and can never be hidden by it. (The
/// previous "solid header band + 34pt art strip" VStack collapsed on device — the greedy
/// scaledToFill strip art expanded to the whole card and buried the text. A ZStack with the text on
/// top is immune to that.)
struct ToolCard: View {
    @EnvironmentObject var store: StoreManager
    @EnvironmentObject var theme: ThemeManager
    @Environment(\.colorScheme) private var scheme
    let tool: Tool
    var height: CGFloat = 104   // grid passes a taller value to fill the screen evenly; search keeps the default
    var body: some View {
        let aurora = theme.current == .aurora
        let artName = TenzyArt.name(id: tool.id, theme: theme.current, scheme: scheme, kind: .card)
        ZStack {
            if aurora {
                // Direction C: a flat colourful gradient instead of the per-tool art, with a soft dark foot so the text reads.
                LinearGradient(colors: tool.auroraGradient, startPoint: .topLeading, endPoint: .bottomTrailing)
                LinearGradient(stops: [
                    .init(color: .black.opacity(0.0), location: 0.42),
                    .init(color: .black.opacity(0.50), location: 1.0)
                ], startPoint: .top, endPoint: .bottom)
            } else {
                HandyColor.surface
                Image(artName).resizable().scaledToFill()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .clipped().contentShape(Rectangle())
                    .allowsHitTesting(false)
                // Scrim: art shows through the top, deepening to the surface colour over the bottom third
                // so the title + blurb read clearly in any theme, light or dark.
                LinearGradient(
                    stops: [
                        .init(color: HandyColor.surface.opacity(0.0), location: 0.35),
                        .init(color: HandyColor.surface.opacity(0.70), location: 0.62),
                        .init(color: HandyColor.surface.opacity(0.97), location: 1.0)
                    ],
                    startPoint: .top, endPoint: .bottom
                )
            }
        }
        .frame(maxWidth: .infinity, minHeight: height, maxHeight: height)
        .overlay(alignment: .bottomLeading) {
            // Anchored to the bottom as an overlay (sized to its own content), so it can never
            // overflow or be clipped by the card the way a greedy VStack did.
            VStack(alignment: .leading, spacing: 1) {
                // Never cut off: the name gets two lines, the line under it two more (cards leave room for both).
                Text(L(tool.name)).font(HandyFont.cardTitle).foregroundStyle(aurora ? Color.white : HandyColor.textPrimary)
                    .lineLimit(2).minimumScaleFactor(0.85).fixedSize(horizontal: false, vertical: true)
                Text(L(tool.blurb)).font(HandyFont.caption).foregroundStyle(aurora ? Color.white.opacity(0.85) : HandyColor.textSecondary)
                    .lineLimit(2).minimumScaleFactor(0.9).fixedSize(horizontal: false, vertical: true)
            }
            .padding(.horizontal, HandySpacing.s12)
            .padding(.bottom, HandySpacing.s8)
        }
        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        .overlay(alignment: .topLeading) {
            ToolIconBadge(id: tool.id, symbol: tool.icon, size: 40)
                .padding(.leading, HandySpacing.s8).padding(.top, HandySpacing.s8)
        }
        .overlay(alignment: .topTrailing) {
            // Pro tools carry their lock on the icon itself (ToolIconBadge), the same everywhere.
            if tool.ai && !(tool.pro && !store.isPremium) {
                Image(systemName: "sparkle").font(.nunito(size: 11)).foregroundStyle(.white)
                    .shadow(color: .black.opacity(0.5), radius: 3).padding(8)
            }
        }
    }
}

/// Shown in place of a Pro tool for free users: what the tool is, and a one-tap path to the trial.
struct ProLockView: View {
    @EnvironmentObject var store: StoreManager
    let tool: Tool
    var body: some View {
        ToolPage(title: L(tool.name), subtitle: L(tool.blurb)) {
            VStack(spacing: HandySpacing.s16) {
                ZStack {
                    Circle().fill(HandyColor.accentSoft).frame(width: 72, height: 72)
                    Image(systemName: "lock.fill").font(.nunito(size: 30)).foregroundStyle(HandyColor.accent)
                }.padding(.top, HandySpacing.s32)
                Text(L("A Pro tool")).font(.nunito(size: 22, weight: .bold))
                Text(store.showsFreeTrial
                     ? String(format: L("%@ is part of Tenzy Pro. Try it free for %@, with every other Pro tool and no daily limits."), L(tool.name), store.trialLengthWords)
                     : String(format: L("%@ is part of Tenzy Pro. Go Pro to unlock it and every other Pro tool, with no daily limits."), L(tool.name)))
                    .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
                Button { NotificationCenter.default.post(name: .showPaywall, object: nil) } label: {
                    Label(store.showsFreeTrial ? String(format: L("Try Pro free for %@"), store.trialLengthWords) : L("See Pro plans"), systemImage: "crown.fill").frame(maxWidth: .infinity)
                }.primaryButton()
                Text(String(format: L("%@ a month or %@ a year · cancel anytime"), store.monthlyPrice, store.yearlyPrice)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }.frame(maxWidth: .infinity).padding(.horizontal, HandySpacing.s8)
        }
    }
}

struct ToolCardPress: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.scaleEffect(configuration.isPressed ? HandyMotion.pressScale : 1)
            .animation(.easeOut(duration: HandyMotion.fast), value: configuration.isPressed)
    }
}

/// Paywall sheet. Two honest plans, yearly preselected. No timers, no fake discounts.
/// Monthly $2.99 or yearly $29.99, each with a 7-day free trial (Manan's pricing, 22 Nov).
struct PaywallView: View {
    @EnvironmentObject var store: StoreManager
    @Environment(\.dismiss) private var dismiss
    @State private var pickYearly = true

    private var chosen: Product? { pickYearly ? store.yearly : store.monthly }
    private var chosenPrice: String { pickYearly ? store.yearlyPrice : store.monthlyPrice }
    private var chosenTrial: Bool { store.hasTrial(chosen) || (chosen == nil && store.showsFreeTrial) }
    // Guideline 3.1.2: the price, the period, when payment is taken and how to cancel, at the point of purchase.
    static let trialTermsYear = "%@ free, then %@ a year. Payment is charged to your Apple ID when the trial ends. Renews automatically unless cancelled at least 24 hours before the period ends, in Settings › Apple ID › Subscriptions."
    static let trialTermsMonth = "%@ free, then %@ a month. Payment is charged to your Apple ID when the trial ends. Renews automatically unless cancelled at least 24 hours before the period ends, in Settings › Apple ID › Subscriptions."
    static let termsYear = "%@ a year. Payment is charged to your Apple ID. Renews automatically unless cancelled at least 24 hours before the period ends, in Settings › Apple ID › Subscriptions."
    static let termsMonth = "%@ a month. Payment is charged to your Apple ID. Renews automatically unless cancelled at least 24 hours before the period ends, in Settings › Apple ID › Subscriptions."

    /// The whole offer on one screen; on a short phone (or with large text) it scrolls, so the price, the terms and the
    /// Terms / Privacy links are never cut off.
    var body: some View {
        ViewThatFits(in: .vertical) {
            page
            ScrollView { page }
        }
        // iPad opened it as a short card with the renewal terms and the Terms / Privacy links below the fold.
        .presentationSizing(.page)
    }

    private var page: some View {
        VStack(spacing: HandySpacing.s16) {
            ZStack {
                Circle().fill(HandyColor.accentSoft).frame(width: 64, height: 64)
                Image(systemName: "crown.fill").font(.nunito(size: 28)).foregroundStyle(HandyColor.accent)
            }.padding(.top, HandySpacing.s24)
            Text(L("Tenzy Pro")).font(.nunito(size: 28, weight: .bold))
            Text(L("Every tool and every builder step. No daily limits.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)

            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                ForEach(["Unlock every tool", "Build as many of your own tools as you like", "Every theme unlocked", "No daily limits — build and run freely"], id: \.self) { line in
                    HStack(alignment: .firstTextBaseline, spacing: HandySpacing.s12) {
                        Image(systemName: "checkmark.circle.fill").foregroundStyle(HandyColor.accent)
                        Text(L(line)).font(HandyFont.body).fixedSize(horizontal: false, vertical: true)
                    }
                }
            }.frame(maxWidth: .infinity, alignment: .leading).padding(.top, HandySpacing.s8)

            // Honest disclosure so Pro never over-promises the Apple-powered cartoon (and so the "no daily limits"
            // line can't read as covering Apple's cap). Does not steer anyone to an outside purchase.
            Text(L(CartoonMaker.proNote()))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                .padding(.top, HandySpacing.s4)

            Spacer()

            // In TestFlight / App Review (sandbox receipt) every tool is already unlocked, but the
            // purchase screen must still show the real price, trial terms and Buy button so a
            // reviewer can find and complete the subscription (Guidelines 2.1(b), 3.1.2).
            if store.isPremium && !AppEnv.isTestBuild {
                Label(L("You're Pro. Thank you."), systemImage: "checkmark.circle.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success)
                Button(L("Done")) { dismiss() }.textButton()
            } else {
                if store.isPremium && !Launch.screenshots {
                    Text(L("Test build: every tool is already unlocked. You can still try the purchase below with a sandbox account."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
                }
                PlanRow(selected: pickYearly, title: L("Yearly"), price: store.yearlyPrice,
                        caption: store.hasTrial(store.yearly) ? String(format: L("%@ free, then %@ a year"), store.trialLengthWords, store.yearlyPrice) : L("Renews yearly · cancel anytime"),
                        badge: store.yearlySaving) { pickYearly = true }
                    .accessibilityIdentifier("paywall-yearly")
                PlanRow(selected: !pickYearly, title: L("Monthly"), price: store.monthlyPrice,
                        caption: store.hasTrial(store.monthly) ? String(format: L("%@ free, then %@ a month"), store.trialLengthWords, store.monthlyPrice) : L("Renews monthly · cancel anytime"),
                        badge: nil) { pickYearly = false }
                    .accessibilityIdentifier("paywall-monthly")

                Button {
                    Task { let was = store.isPremium; await store.purchase(chosen); if store.isPremium && !was { dismiss() } }
                } label: {
                    Text(chosenTrial ? String(format: L("Try Pro free for %@"), store.trialLengthWords)
                         : String(format: L(pickYearly ? "Go Pro · %@ a year" : "Go Pro · %@ a month"), chosenPrice)).frame(maxWidth: .infinity)
                }.primaryButton().accessibilityIdentifier("paywall-buy")

                Text(chosenTrial
                     ? String(format: L(pickYearly ? Self.trialTermsYear : Self.trialTermsMonth), store.trialLengthWords, chosenPrice)
                     : String(format: L(pickYearly ? Self.termsYear : Self.termsMonth), chosenPrice))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
                HStack(spacing: HandySpacing.s24) {
                    Button(L("Restore purchases")) { Task { await store.restore() } }.textButton()
                    Button(L("Not now")) { dismiss() }.textButton()
                }
                // Guideline 3.1.2: functional Terms of Use (EULA) + Privacy Policy links at point of purchase.
                HStack(spacing: HandySpacing.s8) {
                    Link("Terms of Use", destination: URL(string: "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/")!)
                    Text(L("·")).foregroundStyle(HandyColor.textSecondary)
                    Link("Privacy Policy", destination: URL(string: "https://manan99991.github.io/tenzy/privacy.html")!)
                }
                .font(HandyFont.caption).foregroundStyle(HandyColor.accent)
            }
            if let e = store.purchaseError { Text(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
        }
        .padding(.horizontal, HandySpacing.s24)
        .padding(.bottom, HandySpacing.s24)
    }
}

/// A selectable plan row in the paywall.
private struct PlanRow: View {
    let selected: Bool
    let title: String
    let price: String
    let caption: String
    let badge: String?
    let tap: () -> Void
    var body: some View {
        Button(action: tap) {
            HStack(spacing: HandySpacing.s12) {
                Image(systemName: selected ? "largecircle.fill.circle" : "circle").foregroundStyle(selected ? HandyColor.accent : HandyColor.textSecondary)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: HandySpacing.s8) {
                        Text(title).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                        if let badge { Text(badge).font(.nunito(size: 10, weight: .bold)).padding(.horizontal, 6).padding(.vertical, 2).background(HandyColor.accent, in: Capsule()).foregroundStyle(HandyColor.onAccent) }
                    }
                    Text(caption).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
                Spacer()
                Text(price).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
            }
            .padding(HandySpacing.s16)
            .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(selected ? HandyColor.accent : HandyColor.border, lineWidth: selected ? 2 : 1))
        }.buttonStyle(.plain)
    }
}

/// Shared chrome for every tool page.
/// Shown once on the launch after a crash: tells the user what died and lets them send the captured
/// report (stack + tool) in one tap, so I get the diagnosis without them hunting through a menu.
struct CrashBanner: View {
    let summary: String
    let onDismiss: () -> Void
    var body: some View {
        HStack(spacing: HandySpacing.s12) {
            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.white)
            VStack(alignment: .leading, spacing: 2) {
                Text(L("Tenzy crashed last time")).font(HandyFont.bodyStrong).foregroundStyle(.white)
                Text(summary).font(HandyFont.micro).foregroundStyle(.white.opacity(0.9)).lineLimit(2)
            }
            Spacer(minLength: HandySpacing.s8)
            ShareButton(item: Diagnostics.shared.reportFileURL()) {
                Text(L("Send")).font(HandyFont.caption).foregroundStyle(HandyColor.dangerFill)
                    .padding(.horizontal, 12).padding(.vertical, 6).background(.white, in: Capsule())
            }.shareTarget()
            Button(action: onDismiss) { Image(systemName: "xmark").foregroundStyle(.white.opacity(0.9)) }.buttonStyle(.plain)
        }
        .padding(HandySpacing.s12)
        .background(HandyColor.dangerFill, in: RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
        .padding(.horizontal, HandySpacing.gutter)
        .padding(.top, HandySpacing.s8)
        .shadow(color: .black.opacity(0.2), radius: 8, y: 2)
        .transition(.move(edge: .top).combined(with: .opacity))
    }
}

struct ToolPage<Content: View>: View {
    let title: String
    let subtitle: String
    /// Optional bar pinned at the bottom, above the ad — stays put while the content scrolls.
    var footer: AnyView? = nil
    /// True while the tool is doing async work. Keeps the job alive if the app is backgrounded and
    /// notifies the user when it finishes off-screen — one place, every tool that passes it.
    var working: Bool = false
    /// Optional strip pinned at the top, above the scrolling controls — a preview that must stay in sight while you choose
    /// (Video Studio: the picture scrolled away as soon as you reached the effects, 30 Nov).
    var pinned: AnyView? = nil
    /// Something has been picked or made here, on a page that has no other way to say so: "Start over" shows at its end.
    var holds: Bool = false
    @ViewBuilder let content: () -> Content
    @Environment(\.toolID) private var toolID
    @Environment(\.dismiss) private var dismiss
    @Environment(\.leaveGuard) private var leaveGuard
    /// The big title on the hero card has scrolled out of sight: only then does the top bar show the name, so the page
    /// never says it twice (13 Dec, on Manan's iPhone: "Find your subscriptions" next to the X and again on the card).
    @State private var heroGone = false
    var body: some View {
        page
            // The concepts' top bar: a round glass X at the top-left closes the page; the bar itself is clear so the
            // aurora runs to the top edge.
            .navigationBarBackButtonHidden(Look.aurora)
            .toolbar {
                if Look.aurora {
                    ToolbarItem(placement: .topBarLeading) { PageCloseButton { if let leaveGuard { leaveGuard.leave { dismiss() } } else { dismiss() } } }
                        .sharedBackgroundVisibility(.hidden)
                }
            }
            .toolbarBackground(.hidden, for: .navigationBar)
            .modifier(AuroraTitle(title: heroTitle, show: heroGone))
    }
    /// Named for the job, as on the tile that opened it.
    private var heroTitle: String { L((toolID.isEmpty ? nil : HomeShelves.jobName(toolID)) ?? title) }
    private var page: some View {
        VStack(spacing: 0) {
            if let pinned {
                pinned
                    .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s8)
                    .frame(maxWidth: .infinity)
                    .background(HandyColor.bg.opacity(0.94))
            }
            ScrollViewReader { reader in
            ScrollView {
                // Tighter than the app-wide s16: a tool's controls should land on one screen without
                // scrolling, so the header + options stay compact (the ScrollView remains for the few
                // tools whose controls genuinely exceed one screen).
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                    // The tool's face: its mark, name and one line, on a card in the tool family's colour.
                    // Named for the job, as on the tile that opened it (10 Dec, on Manan's iPhone: "Scan a document"
                    // opened "Scan", "What is this?" opened "Identify", "Take better photos" opened "Pro Camera").
                    ToolHero(title: heroTitle, subtitle: L(subtitle), tint: ToolIconBadge.tint(for: toolID)) {
                        if !toolID.isEmpty { ToolIconBadge(id: toolID, symbol: TOOLS.first { $0.id == toolID }?.icon ?? "wrench.and.screwdriver.fill", size: Look.aurora ? 64 : 52) }
                    }
                    .padding(.bottom, HandySpacing.s4)
                    if let g = ToolGuide.all[toolID] { FirstLook(id: toolID, lines: g) }
                    StuckNote(working: working)
                    content()
                    StartOverRow(toolID: toolID, guardHere: leaveGuard, holds: holds)
                }
                .environment(\.scrollUpTo) { id in withAnimation(.easeInOut(duration: 0.3)) { reader.scrollTo(id, anchor: .top) } }
                .padding(.horizontal, HandySpacing.gutter)
                .padding(.vertical, HandySpacing.s8)
                .padding(.bottom, HandySpacing.s24)
            }
            .scrollDismissesKeyboard(.interactively)
            .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 90 } action: { _, gone in
                if gone != heroGone { withAnimation(.easeInOut(duration: 0.15)) { heroGone = gone } }
            }
            }
            if let footer { footer }
            BannerAd()
                .ignoresSafeArea(.keyboard, edges: .bottom)
        }
        .background { ToolPageArt(id: toolID) }
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { Diagnostics.shared.currentTool = title }
        .finishes(working, tool: (toolID.isEmpty ? nil : HomeShelves.jobName(toolID)) ?? title, page: toolID)
        .pickLine(busy: working)
        // Every tool, one rule: while it is working, the top of the page says so and shows how far along it is (a real
        // fraction when the tool reports one, a moving bar when it can't know), so a busy tool never looks frozen.
        .safeAreaInset(edge: .top, spacing: 0) {
            if working { WorkingStrip().transition(.move(edge: .top).combined(with: .opacity)) }
        }
        .animation(.easeInOut(duration: 0.2), value: working)
    }
}

/// Aurora: the page's name, small and centred in the top bar beside the X.
private struct AuroraTitle: ViewModifier {
    let title: String
    var show: Bool = true
    func body(content: Content) -> some View {
        if Look.aurora {
            // The name stays the page's title for VoiceOver; on screen it fades in once the hero card is gone.
            content.navigationTitle(title).toolbar {
                ToolbarItem(placement: .principal) {
                    Text(title).font(.headline).foregroundStyle(HandyColor.textPrimary).lineLimit(1).opacity(show ? 1 : 0)
                        .accessibilityHidden(!show)
                }
            }
        } else { content }
    }
}

/// The strip every ToolPage shows while its tool is working.
private struct WorkingStrip: View {
    @ObservedObject private var prog = RunProgress.shared
    var body: some View {
        ToolProgressBar(value: prog.fraction.flatMap { $0 > 0.001 ? $0 : nil }, label: "Working on it — you can leave Tenzy; it keeps going and will tell you when it's done.")
            .padding(.horizontal, HandySpacing.gutter).padding(.vertical, 8)
            .background(.regularMaterial)
            .accessibilityElement(children: .combine).accessibilityIdentifier("tool-working")
    }
}

extension Notification.Name {
    static let openTool = Notification.Name("handytools.openTool")
    static let showMyStuff = Notification.Name("handytools.showMyStuff")
    /// Switch the bottom tab: object is a RootTab raw value ("tools", "build", …).
    static let showTab = Notification.Name("handytools.showTab")
    /// The tab already showing was tapped again: its page goes back to the top.
    static let tabReselected = Notification.Name("handytools.tabReselected")
    static let showPaywall = Notification.Name("handytools.showPaywall")
    static let showSetup = Notification.Name("handytools.showSetup")
    /// A pinned Done whose dismiss() didn't close its page: the stack closes the top page itself (see PinnedDone).
    static let closeTopPage = Notification.Name("handytools.closeTopPage")
}

/// Carries out what a Control Center / Lock Screen button or a Shortcuts automation asked for (see Shared/OutsideApp).
@MainActor enum OutsideActions {
    static func run() {
        guard let a = OutsideAction.take() else { return }
        if a == "park" {
            ParkNow.pending = true
            NotificationCenter.default.post(name: .openTool, object: "gpsdash")
            NotificationCenter.default.post(name: ParkNow.notification, object: nil)
        } else if a.hasPrefix("tool:") {
            let id = String(a.dropFirst(5))
            if TOOLS.contains(where: { $0.id == id }) { NotificationCenter.default.post(name: .openTool, object: id) }
        }
    }
}

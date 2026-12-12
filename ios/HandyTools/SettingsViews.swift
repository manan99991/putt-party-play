import SwiftUI
import StoreKit
import UserNotifications
import AVFoundation
import Speech
import CoreLocation
import Photos

let PRIVACY_URL = URL(string: "https://manan99991.github.io/tenzy/privacy.html")!
let SUPPORT_EMAIL = "tenzy.app@gmail.com"
let APP_STORE_ID = "6824023361"

extension View {
    /// Floating close button for sheet-presented pages, so users aren't forced to swipe to dismiss.
    func sheetCloseButton(_ onClose: @escaping () -> Void) -> some View {
        overlay(alignment: .topTrailing) {
            Button(action: onClose) {
                Image(systemName: "xmark.circle.fill")
                    .font(.system(size: 28))
                    .symbolRenderingMode(.palette)
                    .foregroundStyle(HandyColor.textSecondary, HandyColor.surface)
            }
            .padding(.top, HandySpacing.s12)
            .padding(.trailing, HandySpacing.s16)
            .accessibilityLabel(L("Close"))
        }
    }
}

// MARK: - One-time setup

/// The permissions the tools need, each explained and granted with one tap. Shown once after
/// onboarding; reachable later from Settings › Permissions. Nothing is asked for that a tool doesn't use.
struct SetupView: View {
    let onDone: () -> Void
    @State private var camera = false
    @State private var mic = false
    @State private var speech = false
    @State private var location = false
    @State private var photos = false
    @Environment(\.scenePhase) private var phase
    @StateObject private var loc = SetupLocation()

    private var done: Int { [camera, mic, speech, location, photos].filter { $0 }.count }

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                    Text(L("Set up once")).font(HandyFont.display)
                    Text(L("Grant what you'll use; skip the rest. Any tool will ask again the first time it needs something.")).font(.system(size: 15)).foregroundStyle(HandyColor.textSecondary)
                    Text("\(done) of 5 granted").font(HandyFont.micro).foregroundStyle(HandyColor.accent)
                    SetupRow(icon: "camera", title: "Camera", why: "Scan, Capture, Color Vision, Magnifier+, Pro Camera, Measure and the light meter. Frames are processed on the phone.", unlocks: "Camera tools", granted: camera) {
                        Permission.camera { _ in Task { @MainActor in await refresh() } }
                    }
                    SetupRow(icon: "mic", title: "Microphone", why: "Sound meter, tuner, Live Captions, Voice → Notes, Rest's night recorder. Levels and words are handled on the phone.", unlocks: "Audio tools", granted: mic) {
                        Permission.microphone { _ in Task { @MainActor in await refresh() } }
                    }
                    SetupRow(icon: "waveform.and.mic", title: "Speech recognition", why: "Turns speech into text for Live Captions, Voice → Notes and Translate's Talk mode — on-device for supported languages.", unlocks: "Captions & notes", granted: speech) {
                        Diagnostics.shared.log("requesting speech authorization")
                        Permission.speech { status in
                            Diagnostics.shared.log("speech authorization result: \(status.rawValue)")
                            Task { @MainActor in await refresh() }
                        }
                    }
                    SetupRow(icon: "location", title: "Location (while using)", why: "True-north compass, altitude, the GPS dashboard and where you parked. Never stored or sent.", unlocks: "Compass & GPS", granted: location) {
                        loc.request()
                    }
                    SetupRow(icon: "photo.badge.plus", title: "Save to Photos", why: "Lets Pro Camera and long exposures save into your library. Picking photos never needs this.", unlocks: "Pro Camera", granted: photos) {
                        Task { _ = await PHPhotoLibrary.requestAuthorization(for: .addOnly); await refresh() }
                    }
                    Text(L("Everything stays on your iPhone. No account, no cloud, no analytics."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
                .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s16)
            }
            Button(L("Done for now")) { onDone() }.primaryButton().padding(.horizontal, HandySpacing.gutter).padding(.bottom, HandySpacing.s16)
        }
        .background(Ground())
        .task { await refresh() }
        .onAppear { Diagnostics.shared.currentTool = "Permissions" }
        .onChange(of: phase) { _, p in if p == .active { Task { await refresh() } } }
        .onChange(of: loc.granted) { _, g in location = g }
    }

    private func refresh() async {
        camera = AVCaptureDevice.authorizationStatus(for: .video) == .authorized
        mic = AVAudioApplication.shared.recordPermission == .granted
        speech = SFSpeechRecognizer.authorizationStatus() == .authorized
        location = loc.granted
        let p = PHPhotoLibrary.authorizationStatus(for: .addOnly)
        photos = p == .authorized || p == .limited
    }
}

@MainActor private final class SetupLocation: NSObject, ObservableObject, CLLocationManagerDelegate {
    @Published var granted = false
    private let m = CLLocationManager()
    override init() { super.init(); m.delegate = self; granted = [.authorizedWhenInUse, .authorizedAlways].contains(m.authorizationStatus) }
    func request() { m.requestWhenInUseAuthorization() }
    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let ok = [.authorizedWhenInUse, .authorizedAlways].contains(manager.authorizationStatus)
        Task { @MainActor in self.granted = ok }
    }
}

private struct SetupRow: View {
    let icon: String, title: String, why: String, unlocks: String, granted: Bool
    var buttonLabel = "Allow"
    let action: () -> Void
    var body: some View {
        HStack(alignment: .center, spacing: HandySpacing.s12) {
            ZStack {
                Circle().fill(granted ? HandyColor.accent : HandyColor.accentSoft).frame(width: 40, height: 40)
                Image(systemName: granted ? "checkmark" : icon).font(.system(size: 18, weight: .semibold)).foregroundStyle(granted ? .white : HandyColor.accent)
            }
            VStack(alignment: .leading, spacing: 3) {
                Text(L(title)).font(HandyFont.bodyStrong)
                Text(L(why)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Text(L(unlocks)).font(HandyFont.micro).foregroundStyle(HandyColor.accent)
            }
            Spacer(minLength: HandySpacing.s8)
            if !granted { Button(buttonLabel, action: action).compactButton() }
        }
        .cardStyle()
        .background(granted ? HandyColor.accentSoft : Color.clear, in: RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
        .animation(.easeOut(duration: HandyMotion.base), value: granted)
    }
}

// MARK: - Settings

struct SettingsView: View {
    @EnvironmentObject var store: StoreManager
    @ObservedObject private var theme = ThemeManager.shared
    @State private var showPaywall = false
    @State private var showSetup = false
    @State private var showPrivacy = false
    @State private var showAlerts = false
    @State private var showAbout = false
    @State private var showDiagnostics = false
    @State private var showGuide = false
    @State private var showHowTo = false
    @State private var themesOpen = false
    @State private var devTaps = 0
    @AppStorage("tenzy.devUnlocked") private var devUnlocked = false
    private var version: String { Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0" }

    /// A settings row that opens a page: its picture, what it is, and a chevron, on a card.
    private func linkCard(art: String, symbol: String, title: String, sub: String) -> some View {
        HStack(spacing: HandySpacing.s16) {
            if let img = ToolArt.image(art) {
                Image(uiImage: img).resizable().scaledToFit().frame(width: 40, height: 40)
            } else {
                ZStack {
                    RoundedRectangle(cornerRadius: 10, style: .continuous).fill(HandyColor.accentSoft).frame(width: 40, height: 40)
                    Image(systemName: symbol).font(.system(size: 18)).foregroundStyle(HandyColor.accent)
                }
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(L(title)).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                Text(L(sub)).lineLimit(1).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            Spacer()
            Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary)
        }
        .cardStyle()
    }

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    TabHero(title: "Settings", line: "Language, look, Pro and privacy", symbol: "gearshape.fill")
                        .padding(.bottom, HandySpacing.s8)
                        .onTapGesture {
                            guard !devUnlocked else { return }
                            devTaps += 1
                            if devTaps >= 7 { devUnlocked = true; HandyHaptics.success() }
                        }

                    // Language first: someone who can't read the rest finds it at the top, in their own words too.
                    LanguageMenu(picked: {
                        // The app redraws in the new language; come straight back here.
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { NotificationCenter.default.post(name: .openTool, object: "settings") }
                    }) {
                        HStack(spacing: HandySpacing.s12) {
                            ZStack {
                                Circle().fill(HandyColor.accentSoft).frame(width: 44, height: 44)
                                Image(systemName: "globe").foregroundStyle(HandyColor.accent)
                            }
                            VStack(alignment: .leading, spacing: 3) {
                                Text(L("Language")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                                Text(Localizer.chosenName).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                            }
                            Spacer()
                            Image(systemName: "chevron.up.chevron.down").foregroundStyle(HandyColor.textSecondary)
                        }
                        .cardStyle()
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("settings-language")

                    // In TestFlight and App Review (sandbox) Pro is on, but the plans must still be reachable so a
                    // reviewer can see and buy them (Apple 2.1(b), the Reckato rejection). App Store installs: unchanged.
                    Button { if !store.isPremium || AppEnv.isTestBuild { showPaywall = true } } label: {
                        HStack(spacing: HandySpacing.s12) {
                            ZStack {
                                Circle().fill(store.isPremium ? HandyColor.accent : HandyColor.accentSoft).frame(width: 44, height: 44)
                                Image(systemName: "crown.fill").foregroundStyle(store.isPremium ? .white : HandyColor.accent)
                            }
                            VStack(alignment: .leading, spacing: 3) {
                                Text(L(store.isPremium ? "Tenzy Pro" : "Go Pro")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                                Text(store.isPremium ? (AppEnv.isTestBuild ? L("On for testing · tap to see the plans") : L("Every helper, no limits")) : String(format: L("%@ a month or %@ a year"), store.monthlyPrice, store.yearlyPrice))
                                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.leading)
                            }
                            Spacer()
                            if !store.isPremium || AppEnv.isTestBuild { Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary) }
                        }
                        .cardStyle()
                    }
                    .buttonStyle(.plain)
                    if store.isPremium {
                        Button(L("Manage subscription")) { UIApplication.shared.open(URL(string: "https://apps.apple.com/account/subscriptions")!) }.textButton()
                    } else {
                        Button(L("Restore purchases")) { Task { await store.restore() } }.textButton()
                    }

                    // Business tab on Home only for people who run one (Manan, 23 Nov).
                    BusinessSwitch()

                    Section(L("Theme")) {
                        // Collapsed to one row showing the current look; tap to pick another (25 Nov redesign).
                        Button { withAnimation(HandyMotion.crossfade) { themesOpen.toggle() } } label: {
                            HStack(spacing: HandySpacing.s12) {
                                RoundedRectangle(cornerRadius: 9, style: .continuous)
                                    .fill(LinearGradient(colors: theme.current.swatch, startPoint: .topLeading, endPoint: .bottomTrailing))
                                    .frame(width: 40, height: 40)
                                    .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(theme.current.title).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                                    Text(L(themesOpen ? "Pick a look" : "Tap to change the look")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                                }
                                Spacer()
                                Image(systemName: "chevron.down").rotationEffect(.degrees(themesOpen ? 180 : 0)).foregroundStyle(HandyColor.textSecondary)
                            }
                            .cardStyle(padding: HandySpacing.s12)
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("theme-toggle")
                        if themesOpen {
                        VStack(spacing: HandySpacing.s8) {
                            ForEach(TenzyTheme.allCases) { th in
                                Button {
                                    if th.isPro && !store.isPremium { showPaywall = true }
                                    else { withAnimation(HandyMotion.crossfade) { theme.current = th } }
                                } label: {
                                    HStack(spacing: HandySpacing.s12) {
                                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                                            .fill(LinearGradient(colors: th.swatch, startPoint: .topLeading, endPoint: .bottomTrailing))
                                            .frame(width: 40, height: 40)
                                            .overlay {
                                                if let art = UIImage(named: "art-theme-\(th.rawValue == "warmPaper" ? "warm" : th.rawValue)") {
                                                    Image(uiImage: art).resizable().scaledToFit().padding(3).accessibilityHidden(true)
                                                }
                                            }
                                            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                                        VStack(alignment: .leading, spacing: 2) {
                                            HStack(spacing: 6) {
                                                Text(th.title).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                                                if th.isPro {
                                                    Text(L("PRO")).font(.system(size: 9, weight: .bold)).foregroundStyle(HandyColor.accent)
                                                        .padding(.horizontal, 5).padding(.vertical, 1).background(HandyColor.accentSoft, in: Capsule())
                                                }
                                            }
                                            Text(th.blurb).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                                        }
                                        Spacer()
                                        if theme.current == th { Image(systemName: "checkmark.circle.fill").foregroundStyle(HandyColor.accent) }
                                        else if th.isPro && !store.isPremium { Image(systemName: "lock.fill").foregroundStyle(HandyColor.textSecondary) }
                                    }
                                    .cardStyle(padding: HandySpacing.s12)
                                }.buttonStyle(.plain)
                            }
                        }
                        if !store.isPremium {
                            Text(L("Aurora is free. The rest unlock with Pro.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }
                        }
                    }

                    Section(L("What Tenzy does")) {
                        // 11 Dec: these two were bare text rows between cards; now they look like the rows around them.
                        NavigationLink(value: "recentlydeleted") {
                            linkCard(art: "ui-deleted", symbol: "arrow.uturn.backward.circle.fill", title: "Recently deleted", sub: "Put back anything from the last 30 days")
                        }.buttonStyle(.plain)
                        .accessibilityIdentifier("settings-recentlydeleted")
                        NavigationLink(value: "myalerts") {
                            linkCard(art: "cleaner", symbol: "bell.badge.fill", title: "Looks after your phone", sub: "Space, screenshots, big videos")
                        }.buttonStyle(.plain)
                        NavigationLink(value: "alltools") {
                            HStack(spacing: HandySpacing.s16) {
                                ZStack {
                                    RoundedRectangle(cornerRadius: 10, style: .continuous).fill(HandyColor.accentSoft).frame(width: 40, height: 40)
                                    Image(systemName: "square.grid.2x2.fill").font(.system(size: 18)).foregroundStyle(HandyColor.accent)
                                }
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(L("Every helper")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                                    Text(L("Everything Tenzy does, one tap away")).lineLimit(1).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                                }
                                Spacer()
                                Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary)
                            }
                            .cardStyle()
                        }.buttonStyle(.plain)
                    }

                    Section(L(AIEngine.cloudOn ? "Nothing is collected or stored." : "Everything stays on your phone. Nothing is collected.")) {
                        SettingsRow(icon: "bell.badge", title: L("Alerts"), sub: L("Everything Tenzy will notify you about")) { showAlerts = true }
                            .accessibilityIdentifier("settings-alerts")
                        SettingsRow(icon: "slider.horizontal.3", title: L("Permissions"), sub: L("Camera, mic, location, photos")) { showSetup = true }
                        SettingsRow(icon: "lock", title: L("Privacy"), sub: L(AIEngine.cloudOn ? "Nothing is collected or stored" : "Everything stays on your phone")) { showPrivacy = true }
                    }
                    Section(L("Help")) {
                        SettingsRow(icon: "book", title: L("How Tenzy works"), sub: L("A helper in three steps")) { showGuide = true }
                        if !HowToVideo.available.isEmpty {
                            SettingsRow(icon: "play.rectangle.fill", title: L("Watch how"), sub: L("Three short videos")) { showHowTo = true }
                                .accessibilityIdentifier("settings-watchhow")
                        }
                        SettingsRow(icon: "envelope", title: "Send feedback", sub: SUPPORT_EMAIL) {
                            UIApplication.shared.open(URL(string: "mailto:\(SUPPORT_EMAIL)?subject=Tenzy%20iOS%20\(version)")!)
                        }
                        SettingsRow(icon: "star", title: "Rate Tenzy", sub: "30 seconds, means a lot") {
                            UIApplication.shared.open(URL(string: "https://apps.apple.com/app/id\(APP_STORE_ID)?action=write-review")!)
                        }
                        SettingsRow(icon: "info.circle", title: "About", sub: "Version \(version) · Made by a Dad") { showAbout = true }
                    }
                    if AppEnv.isTestBuild {
                        Section(L("Testing")) {
                            NavigationLink(value: "answercheck") {
                                Label { VStack(alignment: .leading, spacing: 2) {
                                    Text(L("Answer check")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                                    Text(L("Grade Think it through on this iPhone")).lineLimit(1).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                                } } icon: { Image(systemName: "checkmark.seal").foregroundStyle(HandyColor.accent) }
                            }.accessibilityIdentifier("settings-answercheck")
                        }
                    }
                    #if DEBUG
                    if devUnlocked {
                        Section(L("Developer")) {
                            Toggle(isOn: Binding(get: { store.isTesterPro }, set: { store.setTesterPro($0) })) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(L("Unlock Pro (tester)")).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary)
                                    Text(L("Every helper unlimited — for testing the paid experience.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                                }
                            }.tint(HandyColor.accent).padding(.vertical, HandySpacing.s8)
                            SettingsRow(icon: "ladybug", title: "Diagnostics", sub: "View the on-device log and share it with me") { showDiagnostics = true }
                            SettingsRow(icon: "eye.slash", title: "Hide developer tools", sub: "Tap the Settings title 7× to show again") { devUnlocked = false; devTaps = 0 }
                        }
                    }
                    #endif
                }
                .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s8)
            }
            BannerAd()
        }
        .id(theme.current)   // force a full re-skin of Settings when the theme changes (no stale cards/links)
        .background(TenzyBackdrop())
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $showPaywall) { PaywallView().presentationDetents([.large]).presentationDragIndicator(.visible).presentationBackground(HandyColor.surfaceRaised).sheetCloseButton { showPaywall = false } }
        .sheet(isPresented: $showSetup) { SetupView(onDone: { showSetup = false }).sheetCloseButton { showSetup = false } }
        .sheet(isPresented: $showPrivacy) { PrivacyView().sheetCloseButton { showPrivacy = false } }
        .sheet(isPresented: $showAlerts) { NavigationStack { UpcomingAlertsView() }.sheetCloseButton { showAlerts = false } }
        .sheet(isPresented: $showAbout) { AboutView().sheetCloseButton { showAbout = false } }
        .sheet(isPresented: $showHowTo) { HowToVideosView() }
        .sheet(isPresented: $showGuide) {
            NavigationStack {
                ScrollView {
                    BuilderIntroCard(onShow: {
                        showGuide = false
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { NotificationCenter.default.post(name: .openTool, object: "builderdemo") }
                    }, onDone: { showGuide = false })
                    .padding(HandySpacing.gutter)
                }
                .background(HandyColor.bg)
                .navigationTitle(L("How Tenzy works")).navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { showGuide = false } } }
            }
        }
        .sheet(isPresented: $showDiagnostics) { DiagnosticsView().sheetCloseButton { showDiagnostics = false } }
    }

    @ViewBuilder private func Section(_ title: String, @ViewBuilder content: () -> some View) -> some View {
        Text(title.uppercased()).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).padding(.top, HandySpacing.s24)
        content()
    }
}

private struct SettingsRow: View {
    /// The drawn picture for each row, by its symbol (4 Dec art set).
    static let art = ["lock": "art-set-privacy", "book": "art-ui-welcome", "play.rectangle.fill": "art-set-help", "envelope": "art-set-feedback",
                      "star": "art-set-rate", "info.circle": "art-set-about", "ladybug": "art-set-diagnostics", "bell.badge": "art-set-notifications"]
    let icon: String, title: String, sub: String
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            VStack(spacing: 0) {
                HStack(spacing: HandySpacing.s16) {
                    if let art = UIImage(named: Self.art[icon] ?? "") {
                        Image(uiImage: art).resizable().scaledToFit().frame(width: 34, height: 34).accessibilityHidden(true)
                    } else {
                        Image(systemName: icon).font(.system(size: 20)).foregroundStyle(HandyColor.accent).frame(width: 34)
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(title).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                        Text(sub).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.85)   // one line (Manan, 26 Nov)
                    }
                    Spacer()
                    Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary)
                }
                .padding(.vertical, HandySpacing.s12)
                Rectangle().fill(HandyColor.border).frame(height: 1)
            }
            // The whole row is the button (26 Nov): a plain button only answers on its drawn parts, so on a short row
            // ("Watch how") a tap in the empty middle did nothing.
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - About

struct AboutView: View {
    private var version: String { Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0" }
    private var storeURL: URL { URL(string: "https://apps.apple.com/app/id\(APP_STORE_ID)")! }

    var body: some View {
        ScrollView {
            VStack(spacing: HandySpacing.s16) {
                ZStack {
                    RoundedRectangle(cornerRadius: 24, style: .continuous)
                        .fill(LinearGradient(colors: [HandyColor.accent, HandyColor.accentPressed], startPoint: .topLeading, endPoint: .bottomTrailing))
                        .frame(width: 92, height: 92)
                    Image(systemName: "square.grid.2x2.fill").font(.system(size: 40)).foregroundStyle(.white)
                }.padding(.top, HandySpacing.s32)

                Text(L("Tenzy")).font(.system(size: 30, weight: .bold))
                Text("Version \(version)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)

                Text(L(AIEngine.cloudOn ? "Your personal assistant: medicines, bills, birthdays, paperwork, prices and your phone itself — set it once and it's handled. Nothing is collected or stored." : "Your personal assistant: medicines, bills, birthdays, paperwork, prices and your phone itself — set it once and it's handled. Everything runs on your phone; nothing is uploaded."))
                    .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                    .multilineTextAlignment(.center).padding(.horizontal, HandySpacing.s8)

                VStack(spacing: HandySpacing.s12) {
                    Button { UIApplication.shared.open(URL(string: "https://apps.apple.com/app/id\(APP_STORE_ID)?action=write-review")!) } label: {
                        Label(L("Rate Tenzy"), systemImage: "star.fill").frame(maxWidth: .infinity)
                    }.primaryButton()
                    ShareLink(item: storeURL) { Label(L("Share Tenzy"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.compactButton()
                    Button { UIApplication.shared.open(URL(string: "mailto:\(SUPPORT_EMAIL)?subject=Tenzy%20iOS%20\(version)")!) } label: {
                        Label(L("Send feedback"), systemImage: "envelope").frame(maxWidth: .infinity)
                    }.compactButton()
                }.padding(.top, HandySpacing.s8)

                Text(L("Made by a Dad.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).padding(.top, HandySpacing.s16)
            }
            .frame(maxWidth: .infinity)
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.bottom, HandySpacing.s48)
        }
        .background(Ground())
    }
}

// MARK: - Diagnostics (developer / tester)

/// Shows the on-device diagnostics log and lets the tester share it. Nothing is ever uploaded
/// automatically — sharing is a deliberate tap.
struct DiagnosticsView: View {
    @State private var text = Diagnostics.shared.reportText()
    @State private var fileURL = Diagnostics.shared.reportFileURL()

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                    Text(L("Diagnostics")).font(HandyFont.display).padding(.top, HandySpacing.s24)
                    Text(L("A local record of what the app did — tools opened, how long actions took, UI freezes and crashes. Share it with me to debug a problem. It only leaves your phone when you send it."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    HStack(spacing: HandySpacing.s8) {
                        ShareLink(item: fileURL) { Label(L("Share log"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.primaryButton()
                        Button {
                            Diagnostics.shared.clear(); text = Diagnostics.shared.reportText(); fileURL = Diagnostics.shared.reportFileURL()
                        } label: { Label(L("Clear"), systemImage: "trash").frame(maxWidth: .infinity) }.secondaryButton()
                    }
                    Text(text)
                        .font(.system(size: 11, design: .monospaced))
                        .textSelection(.enabled)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(HandySpacing.s8)
                        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                }
                .padding(.horizontal, HandySpacing.gutter).padding(.bottom, HandySpacing.s32)
            }
        }
        .background(Ground())
    }
}

// MARK: - Privacy

struct PrivacyView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s24) {
                VStack(alignment: .leading, spacing: HandySpacing.s4) {
                    Text(L("Privacy")).font(HandyFont.display).padding(.top, HandySpacing.s24)
                    Text(L(AIEngine.cloudOn ? "Short version: Tenzy collects nothing. Some AI answers come from Apple's Private Cloud Compute, which stores nothing." : "Short version: everything you do in Tenzy stays on this iPhone.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                }
                Block("Stays on your phone", check: true, [
                    "Photos, videos, PDFs and files you open in a tool, and the results — until you save or share them yourself",
                    "Scans, extracted text, receipts, warranties and invoices you make",
                    "Voice notes and transcripts, only when you tap record",
                    "What Memory indexes from your photos — the index is built and kept on this iPhone",
                    "Vault items — encrypted with a key only your Face ID or passcode can release",
                    "Your saved tools, clips, notes and settings",
                ], note: "Stored in the app's private container. Deleting the app deletes all of it. We can't see it; there is no server.")
                Block("Never collected", check: true, [
                    "Your name, email, or any account — there isn't one",
                    "Analytics, tracking of what you do inside the app, or crash reports — Tenzy has none",
                    "Your contacts, location, photos or recordings: they're used on your phone to do the job you asked for and are never sent to us",
                ], note: nil)
                Block("No ads", check: true, [
                    "Tenzy shows no ads at all — free or Pro. There is no ad SDK and no advertising identifier is used.",
                ], note: nil)
                Block("Payments", check: false, ["Pro is $2.99 a month or $29.99 a year, billed by Apple. We never see your card."], note: nil)
                Block("Permissions — each asked for by the tool that needs it", check: false, [
                    "Camera: scanning, QR and barcodes, Pro Camera, Identify, Color Vision.",
                    "Microphone: Voice notes, Hearing Boost, Rest, and the sound meter (which measures level only, unless you record).",
                    "Speech recognition: turning a recording into text, done on the phone.",
                    "Contacts: the Contacts tool, only when you open it.",
                    "Location: compass, GPS dashboard, Where I Parked and the Wi-Fi tools — used live, never stored or sent.",
                    "Photos: the tools you pick media in; iOS always confirms a delete.",
                ], note: nil)
                if AIEngine.cloudOn {
                    Block("Apple Intelligence", check: true, [
                        "Think, Describe it and the writing tools may send your words to Apple's Private Cloud Compute for a better answer.",
                        "Apple's servers keep nothing, and no one, not Apple and not us, can see what you send.",
                        "Photos, scans of IDs, recordings and transcripts are read on your phone only.",
                    ], note: nil)
                }
                Block("Network use", check: false, [
                    "Read-the-page downloads a web page only when you paste its link.",
                    "Tools run on your phone with no connection, unless you ask for something that's online.",
                    "Purchases, as described above.",
                ], note: nil)
                Block("Children", check: false, ["Tenzy isn't for children under 13 and doesn't knowingly collect anything from them."], note: nil)
                // LGPL: say the app uses FFmpeg and where its exact source lives (FFmpegBuild 4.1.1).
                Block("Open-source credits", check: false, [
                    "Old videos (DVD, WMV, Flash and more) are played with FFmpeg (ffmpeg.org), licensed under the LGPL 2.1. The exact build Tenzy uses, with its source and licences: github.com/superuser404notfound/FFmpegBuild (version 4.1.1).",
                ], note: nil)
                Text("Questions: \(SUPPORT_EMAIL) · Last updated November 16, 2026").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).padding(.bottom, HandySpacing.s32)
            }
            .padding(.horizontal, HandySpacing.gutter)
        }
        .background(Ground())
    }

    @ViewBuilder private func Block(_ title: String, check: Bool, _ lines: [String], note: String?) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L(title)).font(HandyFont.bodyStrong)
            ForEach(lines, id: \.self) { l in
                HStack(alignment: .top, spacing: HandySpacing.s8) {
                    Image(systemName: check ? "checkmark.circle.fill" : "minus.circle").font(.system(size: 15)).foregroundStyle(check ? HandyColor.accent : HandyColor.textSecondary).padding(.top, 2)
                    Text(L(l)).font(.system(size: 15))
                }
            }
            if let note { Text(L(note)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
        }
    }
}

/// Settings › "I run a small business": adds the Business tab to Home (expenses, product photos, customers, contracts,
/// QR codes) and business suggestions. Off by default; the welcome screen's "Running a small business" turns it on too.
struct BusinessSwitch: View {
    @AppStorage(HomeShelves.businessKey) private var on = false
    var body: some View {
        Toggle(isOn: $on) {
            VStack(alignment: .leading, spacing: 3) {
                Text(L("I run a small business")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                Text(L("Adds a Business section to All helpers"))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
        }
        .tint(HandyColor.accent)
        .cardStyle()
        .accessibilityIdentifier("settings-business")
    }
}

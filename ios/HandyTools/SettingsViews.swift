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
                    .font(.nunito(size: 28))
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
                    Text(L("Grant what you'll use; skip the rest. Any tool will ask again the first time it needs something.")).font(.nunito(size: 15)).foregroundStyle(HandyColor.textSecondary)
                    Text(L("\(done) of 5 granted")).font(HandyFont.micro).foregroundStyle(HandyColor.accent)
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
                    SetupRow(icon: "location", title: "Location (while using)", why: "True-north compass, altitude, the GPS dashboard and where you parked. Tenzy keeps it on your phone; Apple's Maps and Weather get it only to answer.", unlocks: "Compass & GPS", granted: location) {
                        loc.request()
                    }
                    SetupRow(icon: "photo.badge.plus", title: "Save to Photos", why: "Lets Pro Camera and long exposures save into your library. Picking photos never needs this.", unlocks: "Pro Camera", granted: photos) {
                        Task { _ = await PHPhotoLibrary.requestAuthorization(for: .addOnly); await refresh() }
                    }
                    Text(L("We collect nothing: no account and no analytics."))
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
                Image(systemName: granted ? "checkmark" : icon).font(.nunito(size: 18, weight: .semibold)).foregroundStyle(granted ? .white : HandyColor.accent)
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
                    Image(systemName: symbol).font(.nunito(size: 18)).foregroundStyle(HandyColor.accent)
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

    @State private var showHelp = false
    @State private var showCrashes = false
    private var storeLink: URL { URL(string: "https://apps.apple.com/app/id\(APP_STORE_ID)")! }

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    // The concepts' head: a big title and one line, on the aurora — no card.
                    VStack(alignment: .leading, spacing: 2) {
                        Text(L("Settings")).font(.nunito(size: 34, weight: .bold)).foregroundStyle(HandyColor.textPrimary)
                            .accessibilityAddTraits(.isHeader)
                        Text(L("Make Tenzy yours")).font(.nunito(size: 16)).foregroundStyle(HandyColor.textSecondary)
                    }
                    .padding(.top, 6)
                    .contentShape(Rectangle())
                    .onTapGesture {
                        guard !devUnlocked else { return }
                        devTaps += 1
                        if devTaps >= 7 { devUnlocked = true; HandyHaptics.success() }
                    }

                    // Tenzy Pro. In TestFlight and App Review (sandbox) Pro is on, but the plans must still be reachable so a
                    // reviewer can see and buy them (Apple 2.1(b), the Reckato rejection). App Store installs: unchanged.
                    Button {
                        if !store.isPremium || AppEnv.isTestBuild { showPaywall = true }
                        else { UIApplication.shared.open(URL(string: "https://apps.apple.com/account/subscriptions")!) }
                    } label: {
                        HStack(spacing: 12) {
                            Image(systemName: "crown.fill").font(.nunito(size: 20, weight: .bold)).foregroundStyle(.white)
                                .frame(width: 44, height: 44)
                                .background(LinearGradient(colors: [Color(hex: 0x9B6BFF), Color(hex: 0x5B3BE0)], startPoint: .topLeading, endPoint: .bottomTrailing),
                                            in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            VStack(alignment: .leading, spacing: 2) {
                                Text(L("Tenzy Pro")).font(.nunito(size: 19, weight: .bold)).foregroundStyle(HandyColor.textPrimary)
                                Text(store.isPremium ? (AppEnv.isTestBuild ? L("On for testing · tap to see the plans") : L("Every helper, no limits")) : String(format: L("%@ a month or %@ a year"), store.monthlyPrice, store.yearlyPrice))
                                    .font(.nunito(size: 13)).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.8)
                            }
                            Spacer(minLength: 4)
                            Text(L(store.isPremium && !AppEnv.isTestBuild ? "Manage subscription" : "See Pro"))
                                .font(.nunito(size: 14, weight: .semibold)).foregroundStyle(HandyColor.onAccent).lineLimit(1)
                                .padding(.horizontal, 16).frame(minHeight: 36).background(HandyColor.accent, in: Capsule())
                                .shadow(color: HandyColor.accent.opacity(0.4), radius: 8)
                        }
                        .padding(14)
                        .glass(radius: 22, tint: Color(hex: 0x8B5CFF), hero: true)
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("settings-pro")

                    // 1 — how Tenzy looks, speaks and tells you things.
                    group {
                        row(icon: "moon.fill", hex: 0x7B5CFF, title: L("Theme"), value: theme.current.title, chevron: themesOpen ? "chevron.up" : "chevron.right") {
                            withAnimation(HandyMotion.crossfade) { themesOpen.toggle() }
                        }
                        .accessibilityIdentifier("theme-toggle")
                        if themesOpen { themePicker }
                        divider
                        // Language: someone who can't read the rest still finds it near the top.
                        LanguageMenu(picked: {
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { NotificationCenter.default.post(name: .openTool, object: "settings") }
                        }) {
                            rowFace(icon: "globe", hex: 0x3B82F6, title: L("Language"), value: Localizer.chosenName, chevron: "chevron.up.chevron.down")
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("settings-language")
                        divider
                        row(icon: "bell.fill", hex: 0xEC4899, title: L("Alerts"), sub: L("Everything Tenzy will notify you about")) { showAlerts = true }
                            .accessibilityIdentifier("settings-alerts")
                        divider
                        row(icon: "slider.horizontal.3", hex: 0x22C55E, title: L("Permissions"), sub: L("Camera, mic, location, photos")) { showSetup = true }
                        divider
                        BusinessSwitch(inGroup: true)
                        if AIEngine.cloudOn {
                            divider
                            CloudSwitch()
                        }
                    }

                    // 2 — help.
                    group {
                        row(icon: "questionmark", hex: 0xA855F7, title: L("Help and how-tos"), sub: L("A helper in three steps")) {
                            if HowToVideo.available.isEmpty { showGuide = true } else { showHelp = true }
                        }
                        .accessibilityIdentifier("settings-help")
                        divider
                        row(icon: "stethoscope", hex: 0xEF4444, title: L("Crashes and freezes"), sub: L("Send them to the developer")) { showCrashes = true }
                            .accessibilityIdentifier("settings-crashes")
                        divider
                        row(icon: "star.fill", hex: 0xF59E0B, title: L("Rate Tenzy"), sub: L("30 seconds, means a lot")) {
                            UIApplication.shared.open(URL(string: "https://apps.apple.com/app/id\(APP_STORE_ID)?action=write-review")!)
                        }
                        divider
                        ShareButton(item: storeLink) {
                            rowFace(icon: "square.and.arrow.up", hex: 0x0EA5E9, title: L("Share Tenzy with a friend"))
                        }
                        .buttonStyle(.plain)
                        divider
                        row(icon: "envelope.fill", hex: 0x6366F1, title: L("Send feedback"), sub: SUPPORT_EMAIL) {
                            UIApplication.shared.open(URL(string: "mailto:\(SUPPORT_EMAIL)?subject=Tenzy%20iOS%20\(version)")!)
                        }
                    }

                    // 3 — privacy, the phone, purchases.
                    group {
                        row(icon: "lock.shield.fill", hex: 0x10B981, title: L("Privacy"), sub: L(AIEngine.cloudOn ? "We collect nothing" : "What you keep stays on your phone")) { showPrivacy = true }
                        divider
                        row(icon: "hand.raised.fill", hex: 0x0EA5E9, title: L("Privacy Policy"), sub: L("How your data is handled")) {
                            UIApplication.shared.open(URL(string: "https://manan99991.github.io/tenzy/privacy.html")!)
                        }
                        divider
                        row(icon: "doc.text.fill", hex: 0x64748B, title: L("Terms of Service"), sub: L("The agreement in plain words")) {
                            UIApplication.shared.open(URL(string: "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/")!)
                        }
                        divider
                        NavigationLink(value: "myalerts") {
                            rowFace(icon: "iphone.gen3", hex: 0x14B8A6, title: L("Looks after your phone"), sub: L("Space, screenshots, big videos"))
                        }
                        .buttonStyle(.plain)
                        divider
                        if store.isPremium {
                            row(icon: "creditcard.fill", hex: 0x8B5CF6, title: L("Manage subscription")) {
                                UIApplication.shared.open(URL(string: "https://apps.apple.com/account/subscriptions")!)
                            }
                        } else {
                            row(icon: "arrow.clockwise", hex: 0x8B5CF6, title: L("Restore purchases")) { Task { await store.restore() } }
                        }
                        divider
                        row(icon: "info", hex: 0x64748B, title: L("About"), sub: "Version \(version) · Made by a Dad") { showAbout = true }
                    }

                    if AppEnv.isTestBuild {
                        group {
                            NavigationLink(value: "answercheck") {
                                rowFace(icon: "checkmark.seal.fill", hex: 0x84CC16, title: L("Answer check"), sub: L("Grade Think it through on this iPhone"))
                            }
                            .buttonStyle(.plain)
                            .accessibilityIdentifier("settings-answercheck")
                        }
                    }
                    #if DEBUG
                    if devUnlocked {
                        group {
                            Toggle(isOn: Binding(get: { store.isTesterPro }, set: { store.setTesterPro($0) })) {
                                Text(L("Unlock Pro (tester)")).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary)
                            }.tint(HandyColor.accent).padding(.vertical, 10).padding(.horizontal, 14)
                            divider
                            row(icon: "ladybug.fill", hex: 0xEF4444, title: "Diagnostics") { showDiagnostics = true }
                            divider
                            row(icon: "eye.slash", hex: 0x64748B, title: "Hide developer tools") { devUnlocked = false; devTaps = 0 }
                        }
                    }
                    #endif
                }
                .padding(.horizontal, HandySpacing.gutter).padding(.bottom, HandySpacing.s16)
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
        .sheet(isPresented: $showCrashes) { NavigationStack { CrashReportsView() }.sheetCloseButton { showCrashes = false } }
        .sheet(isPresented: $showDiagnostics) { DiagnosticsView().sheetCloseButton { showDiagnostics = false } }
        .confirmationDialog(L("Help and how-tos"), isPresented: $showHelp) {
            Button(L("How Tenzy works")) { showGuide = true }
            Button(L("Watch how")) { showHowTo = true }
        }
    }

    // MARK: the concepts' grouped glass list

    @ViewBuilder private func group(@ViewBuilder _ rows: () -> some View) -> some View {
        VStack(spacing: 0) { rows() }.glass(radius: 22)
    }
    private var divider: some View { Rectangle().fill(HandyColor.border.opacity(0.6)).frame(height: 0.75).padding(.leading, 62) }

    /// One row: a coloured icon square, the name, a line or the current value, and a chevron.
    private func rowFace(icon: String, hex: UInt32, title: String, sub: String? = nil, value: String? = nil, chevron: String = "chevron.right") -> some View {
        let tint = Color(hex: hex)
        return HStack(spacing: 12) {
            Image(systemName: icon).font(.nunito(size: 16, weight: .bold)).foregroundStyle(.white)
                .frame(width: 34, height: 34)
                .background(LinearGradient(colors: [tint, tint.mix(with: .black, by: 0.25)], startPoint: .topLeading, endPoint: .bottomTrailing),
                            in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .shadow(color: tint.opacity(0.45), radius: 6)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 1) {
                Text(title).font(.nunito(size: 16, weight: .medium)).foregroundStyle(HandyColor.textPrimary).lineLimit(1).minimumScaleFactor(0.85)
                if let sub { Text(sub).font(.nunito(size: 12)).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.85) }
            }
            Spacer(minLength: 4)
            if let value { Text(value).font(.nunito(size: 15)).foregroundStyle(HandyColor.textSecondary).lineLimit(1) }
            Image(systemName: chevron).font(.nunito(size: 13, weight: .semibold)).foregroundStyle(HandyColor.textSecondary).accessibilityHidden(true)
        }
        .padding(.horizontal, 14).frame(minHeight: 52)
        .contentShape(Rectangle())
    }
    private func row(icon: String, hex: UInt32, title: String, sub: String? = nil, value: String? = nil, chevron: String = "chevron.right", action: @escaping () -> Void) -> some View {
        Button(action: action) { rowFace(icon: icon, hex: hex, title: title, sub: sub, value: value, chevron: chevron) }.buttonStyle(.plain)
    }

    /// The looks, opened under the Theme row.
    private var themePicker: some View {
        VStack(spacing: 6) {
            ForEach(TenzyTheme.allCases) { th in
                Button {
                    if th.isPro && !store.isPremium { showPaywall = true }
                    else { withAnimation(HandyMotion.crossfade) { theme.current = th } }
                } label: {
                    HStack(spacing: 12) {
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .fill(LinearGradient(colors: th.swatch, startPoint: .topLeading, endPoint: .bottomTrailing))
                            .frame(width: 34, height: 34)
                        VStack(alignment: .leading, spacing: 1) {
                            HStack(spacing: 6) {
                                Text(th.title).font(.nunito(size: 15, weight: .semibold)).foregroundStyle(HandyColor.textPrimary)
                                if th.isPro {
                                    Text(L("PRO")).font(.nunito(size: 9, weight: .bold)).foregroundStyle(HandyColor.accent)
                                        .padding(.horizontal, 5).padding(.vertical, 1).background(HandyColor.accentSoft, in: Capsule())
                                }
                            }
                            Text(th.blurb).font(.nunito(size: 12)).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                        }
                        Spacer()
                        if theme.current == th { Image(systemName: "checkmark.circle.fill").foregroundStyle(HandyColor.accent) }
                        else if th.isPro && !store.isPremium { Image(systemName: "lock.fill").foregroundStyle(HandyColor.textSecondary) }
                    }
                    .padding(.horizontal, 14).padding(.vertical, 6)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            if !store.isPremium {
                Text(L("Aurora is free. The rest unlock with Pro.")).font(.nunito(size: 12)).foregroundStyle(HandyColor.textSecondary).padding(.bottom, 8)
            }
        }
        .padding(.top, 4)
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
                        Image(systemName: icon).font(.nunito(size: 20)).foregroundStyle(HandyColor.accent).frame(width: 34)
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
                    Image(systemName: "square.grid.2x2.fill").font(.nunito(size: 40)).foregroundStyle(.white)
                }.padding(.top, HandySpacing.s32)

                Text(L("Tenzy")).font(.nunito(size: 30, weight: .bold))
                Text(L("Version \(version)")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)

                Text(L(AIEngine.cloudOn ? "Your personal assistant: medicines, bills, birthdays, paperwork, prices and your phone itself — set it once and it's handled. We collect nothing." : "Your personal assistant: medicines, bills, birthdays, paperwork, prices and your phone itself — set it once and it's handled. Everything runs on your phone; nothing is uploaded."))
                    .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                    .multilineTextAlignment(.center).padding(.horizontal, HandySpacing.s8)

                VStack(spacing: HandySpacing.s12) {
                    Button { UIApplication.shared.open(URL(string: "https://apps.apple.com/app/id\(APP_STORE_ID)?action=write-review")!) } label: {
                        Label(L("Rate Tenzy"), systemImage: "star.fill").frame(maxWidth: .infinity)
                    }.primaryButton()
                    ShareButton(item: storeURL) { Label(L("Share Tenzy"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.compactButton()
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
                        ShareButton(item: fileURL) { Label(L("Share log"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.primaryButton()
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

/// Clears what the "What is it?" card learned from this person's own answers (26 Dec).
struct ForgetTaught: View {
    @State private var has = WhatIsItHints.hasTaught
    var body: some View {
        if has {
            Button { WhatIsItHints.forget(); has = false; HandyHaptics.success() } label: { Label(L("Forget what I taught it"), systemImage: "arrow.counterclockwise").frame(maxWidth: .infinity) }
                .secondaryButton().accessibilityIdentifier("forget-taught")
        }
    }
}

struct PrivacyView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s24) {
                VStack(alignment: .leading, spacing: HandySpacing.s4) {
                    Text(L("Privacy")).font(HandyFont.display).padding(.top, HandySpacing.s24)
                    Text(L(AIEngine.cloudOn ? "Short version: we collect nothing. Some AI answers can come from Apple's Private Cloud Compute, which stores nothing. You can turn that off in Settings." : "Short version: what you do in Tenzy stays on this iPhone, apart from the few lookups listed under Network use.")).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                }
                Block("Stays on your phone", check: true, [
                    "Photos, videos, PDFs and files you open in a tool, and the results — until you save or share them yourself",
                    "Scans, extracted text, receipts, warranties and invoices you make",
                    "Voice notes and meetings: the words and the sound, only what you record or pick. You can clear the sound any time",
                    "What Memory indexes from your photos — the index is built and kept on this iPhone",
                    "Vault items — encrypted with a key only your Face ID or passcode can release",
                    "Your saved tools, clips, notes and settings",
                    "What you told Tenzy a file was, so it guesses better next time",
                ], note: "Deleting the app deletes it from your phone. If iCloud Backup is on, a copy can be in your own Apple account. We can't see any of it.")
                ForgetTaught()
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
                    "Speech recognition: turning a recording into text, on your phone only.",
                    "Contacts: the Contacts tool, only when you open it.",
                    "Location: compass, GPS dashboard, weather, travel times, street names and places nearby, and where you parked. Parking spots stay on this phone; Apple's Weather and Maps get your location, or an address you use, only to answer.",
                    "Always location: only if you switch on Save my spot automatically, to notice when a drive ends.",
                    "Photos: the tools you pick media in; iOS always confirms a delete.",
                ], note: nil)
                if AIEngine.cloudOn {
                    Block("Apple Intelligence", check: true, [
                        "On iOS 27, unless you turn it off in Settings, these may send words to Apple's Private Cloud Compute for a better answer: what you type or paste in Think, Describe it, Text Studio and the thinking tools, terms you paste or link, and the words of a meeting in Meeting Notes.",
                        "Apple's servers keep nothing, and no one, not Apple and not us, can see what you send.",
                        "Receipts, scans, papers, IDs and photos are read on your phone only, and so are the words Tenzy finds in them. Recordings never leave it. The cartoon pictures below are the one exception.",
                    ], note: nil)
                }
                Block("Cartoon pictures", check: false, [
                    "Cartoon characters in Comic Strip and the pictures in Put Me In are drawn by Apple's Image Playground, only when you start it, under Apple's privacy policy.",
                    "On iOS 26 that happens on your phone. On iOS 27 it happens in Apple's own window, and the photo and words you use there go to Apple's Private Cloud Compute servers. Tenzy never receives them.",
                ], note: nil)
                Block("Network use", check: false, [
                    "Read-the-page downloads a web page only when you paste its link.",
                    "Price Watch opens the pages you add, to read the number you asked about. Weather and travel times come from Apple.",
                    "Addresses: the Location step, plans with a contact, a drive's start and end, and shops near you ask Apple Maps, which gets that one location or address to answer.",
                    "What Am I Agreeing To? opens the terms page you give it, or the one linked from an email you share, to read it.",
                    "Ask for details: the request and the answers travel only inside the links you send each other. Our page reads them on the phone and stores nothing.",
                    "Apart from this list and the AI answers above, tools run on your phone with no connection.",
                    "Purchases, as described above.",
                ], note: nil)
                Block("Children", check: false, ["Tenzy isn't for children under 13 and doesn't knowingly collect anything from them."], note: nil)
                // LGPL: say the app uses FFmpeg and where its exact source lives (FFmpegBuild 4.1.1).
                Block("Open-source credits", check: false, [
                    "Old videos (DVD, WMV, Flash and more) are played with FFmpeg (ffmpeg.org), licensed under the LGPL 2.1. The exact build Tenzy uses, with its source and licences: github.com/superuser404notfound/FFmpegBuild (version 4.1.1).",
                ], note: nil)
                Text(L("Questions: \(SUPPORT_EMAIL) · Last updated December 24, 2026")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).padding(.bottom, HandySpacing.s32)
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
                    Image(systemName: check ? "checkmark.circle.fill" : "minus.circle").font(.nunito(size: 15)).foregroundStyle(check ? HandyColor.accent : HandyColor.textSecondary).padding(.top, 2)
                    Text(L(l)).font(.nunito(size: 15))
                }
            }
            if let note { Text(L(note)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
        }
    }
}

/// Settings › "Use Apple's private cloud": on by default once the build carries Apple's Private Cloud Compute permission.
/// Off keeps every AI answer on the phone. The privacy policy promises this switch.
struct CloudSwitch: View {
    @State private var on = AIEngine.userAllowsCloud
    var body: some View {
        Toggle(isOn: $on) {
            HStack(spacing: 12) {
                Image(systemName: "icloud.fill").font(.nunito(size: 16, weight: .bold)).foregroundStyle(.white)
                    .frame(width: 34, height: 34)
                    .background(Color(hex: 0x4C6BFF), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 1) {
                    Text(L("Use Apple's private cloud")).font(.nunito(size: 16, weight: .medium)).foregroundStyle(HandyColor.textPrimary).lineLimit(1).minimumScaleFactor(0.85)
                    Text(L("Smarter answers; Apple keeps nothing")).font(.nunito(size: 12)).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.8)
                }
            }
        }
        .tint(HandyColor.accent)
        .padding(.horizontal, 14).frame(minHeight: 52)
        .onChange(of: on) { _, v in AIEngine.userAllowsCloud = v }
        .accessibilityIdentifier("settings-cloud")
    }
}

/// Settings › "I run a small business": adds the Business tab to Home (expenses, product photos, customers, contracts,
/// QR codes) and business suggestions. Off by default; the welcome screen's "Running a small business" turns it on too.
struct BusinessSwitch: View {
    var inGroup = false
    @AppStorage(HomeShelves.businessKey) private var on = false
    var body: some View {
        if inGroup {
            Toggle(isOn: $on) {
                HStack(spacing: 12) {
                    Image(systemName: "briefcase.fill").font(.nunito(size: 16, weight: .bold)).foregroundStyle(.white)
                        .frame(width: 34, height: 34)
                        .background(Color(hex: 0xF97316), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(L("I run a small business")).font(.nunito(size: 16, weight: .medium)).foregroundStyle(HandyColor.textPrimary).lineLimit(1).minimumScaleFactor(0.85)
                        Text(L("Adds a Business section to All helpers")).font(.nunito(size: 12)).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.8)
                    }
                }
            }
            .tint(HandyColor.accent)
            .padding(.horizontal, 14).frame(minHeight: 52)
            .accessibilityIdentifier("settings-business")
        } else { card }
    }
    private var card: some View {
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

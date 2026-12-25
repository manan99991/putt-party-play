import SwiftUI
import AVFoundation
import AudioToolbox
import UserNotifications
import CoreMotion
import LocalAuthentication
import PhotosUI
import Photos

/// The detectors live on the audio thread only; this box lets the @Sendable tap own them.
private final class EarBox: @unchecked Sendable {
    var claps: PhoneFinder.Claps?
    var whistle: PhoneFinder.Whistle?
    var paused = false
    var hush = MicCheck.Hush()
}

/// Find My Phone: while it's on, whistle and the phone rings loudly (even on silent), flashes its
/// light and buzzes until you tap "Found it". Keeps listening with the screen locked; stops on its own after the time
/// you pick. Everything is heard on the phone; nothing is recorded or sent.
@MainActor
final class FindPhone: ObservableObject {
    static let shared = FindPhone()

    enum State: Equatable { case off, listening, testing, heardTest, ringing }
    @Published private(set) var state: State = .off
    @Published private(set) var micDenied = false
    @Published private(set) var until: Date?
    @Published var claps: Bool { didSet { save() } }
    @Published var whistle: Bool { didSet { save() } }
    /// 0.6 = loud claps only … 1.8 = soft claps from the next room.
    @Published var sensitivity: Double { didSet { save(); ear.claps?.sensitivity = sensitivity; ear.whistle?.sensitivity = sensitivity } }
    /// Minutes before it stops listening on its own (0 = until I turn it off).
    @Published var hours: Int { didSet { save() } }
    @Published var flash: Bool { didSet { save() } }
    /// Phone Guard (11 Dec): a loud alarm if someone picks the phone up, or unplugs it, while it's on.
    @Published var guardPickup: Bool { didSet { save() } }
    @Published var guardUnplug: Bool { didSet { save() } }
    /// What set it off: "claps", "whistle", "moved" or "unplugged". A guard alarm only stops for Face ID or the passcode.
    @Published private(set) var reason: String?
    @Published private(set) var needsCharger = false

    private let engine = AVAudioEngine()
    private let ear = EarBox()
    private var alarm: AVAudioPlayer?
    private let torch = Torch()
    private var buzz: Task<Void, Never>?
    private var stopper: Task<Void, Never>?
    private var ringStop: Task<Void, Never>?
    private var observers: [NSObjectProtocol] = []
    private let motion = CMMotionManager()
    private var baseline: (x: Double, y: Double, z: Double)?
    private var movedRun = 0
    private var armTask: Task<Void, Never>?
    private var wasPlugged = false
    var guarding: Bool { guardPickup || guardUnplug }

    private init() {
        let d = UserDefaults.standard
        claps = false   // clap to find was taken out on 20 Dec: whistle only, whatever an older build saved
        whistle = d.object(forKey: "find.whistle") as? Bool ?? true
        sensitivity = d.object(forKey: "find.sens") as? Double ?? 1
        hours = d.object(forKey: "find.hours") as? Int ?? 8
        flash = d.object(forKey: "find.flash") as? Bool ?? true
        guardPickup = d.object(forKey: "find.guardPickup") as? Bool ?? false
        guardUnplug = d.object(forKey: "find.guardUnplug") as? Bool ?? false
        observers.append(NotificationCenter.default.addObserver(forName: UIDevice.batteryStateDidChangeNotification, object: nil, queue: .main) { _ in
            Task { @MainActor in FindPhone.shared.batteryChanged() }
        })
        // A phone call or Siri takes the microphone; listening comes back when it ends.
        observers.append(NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] n in
            let ended = (n.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt).flatMap(AVAudioSession.InterruptionType.init) == .ended
            Task { @MainActor in if ended, let s = self, s.state == .listening { s.restartEngine() } }
        })
    }

    private func save() {
        let d = UserDefaults.standard
        d.set(claps, forKey: "find.claps"); d.set(whistle, forKey: "find.whistle"); d.set(sensitivity, forKey: "find.sens")
        d.set(hours, forKey: "find.hours"); d.set(flash, forKey: "find.flash")
        d.set(guardPickup, forKey: "find.guardPickup"); d.set(guardUnplug, forKey: "find.guardUnplug")
    }

    var isOn: Bool { state != .off }

    /// Turn listening on (test = only prove it hears you: a short chime, no siren).
    func start(test: Bool = false) {
        guard claps || whistle || (guarding && !test) else { return }
        if guardUnplug, !test {
            UIDevice.current.isBatteryMonitoringEnabled = true
            let s = UIDevice.current.batteryState
            needsCharger = !(s == .charging || s == .full)
            if needsCharger && !guardPickup { return }
        } else { needsCharger = false }
        Permission.microphone { ok in
            Task { @MainActor in
                guard ok else { self.micDenied = true; return }
                self.micDenied = false
                if !test { UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in } }
                self.state = test ? .testing : .listening
                self.restartEngine()
                if !test { self.armGuard() }
                self.stopper?.cancel()
                if !test, self.hours > 0 {
                    self.until = Date().addingTimeInterval(Double(self.hours) * 3600)
                    let secs = Double(self.hours) * 3600
                    self.stopper = Task { try? await Task.sleep(for: .seconds(secs)); if !Task.isCancelled { self.stop() } }
                } else { self.until = nil }
            }
        }
    }

    func stop() {
        disarmGuard()
        stopper?.cancel(); stopper = nil; until = nil
        silence()
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        state = .off
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    private func restartEngine() {
        // playAndRecord ignores the silent switch, so the siren is heard even on silent.
        guard MicCheck.open(options: [.defaultToSpeaker, .mixWithOthers, .allowBluetoothA2DP]) else { deaf(.busy); return }
        ear.hush = MicCheck.Hush()
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        let format = engine.inputNode.outputFormat(forBus: 0)
        guard format.sampleRate > 0, format.channelCount > 0 else { deaf(MicCheck.diagnose()); return }
        ear.claps = claps ? PhoneFinder.Claps(sampleRate: format.sampleRate, sensitivity: sensitivity) : nil
        ear.whistle = whistle ? PhoneFinder.Whistle(sampleRate: format.sampleRate, sensitivity: sensitivity) : nil
        ear.paused = false
        let ear = self.ear
        engine.inputNode.installSendableTap(bufferSize: 4096, format: format) { buffer, _ in
            guard !ear.paused, let ch = buffer.floatChannelData?[0] else { return }
            if ear.hush.hears(MicCheck.loudest(buffer)) { Task { @MainActor in FindPhone.shared.deaf(.silent) } }
            let x = Array(UnsafeBufferPointer(start: ch, count: Int(buffer.frameLength)))
            let byClap = ear.claps?.feed(x) ?? false
            let byWhistle = ear.whistle?.feed(x) ?? false
            if byClap || byWhistle {
                ear.paused = true
                Task { @MainActor in FindPhone.shared.heard(byClap ? "claps" : "whistle") }
            }
        }
        engine.prepare()
        do { try engine.start() } catch { deaf(MicCheck.diagnose()) }
    }
    /// It can't hear: off, and said, also by a notice when Tenzy isn't on screen. Never "listening" with a dead microphone.
    private func deaf(_ p: MicCheck.Problem) {
        let was = state == .listening
        // Dead silence can pass (a call that ends): it goes on listening, and says that it hears nothing now.
        if p != .silent { stop() }
        MicCheck.announce(p)
        guard was, UIApplication.shared.applicationState != .active else { return }
        let c = UNMutableNotificationContent(); c.title = L(p == .silent ? "Find My Phone can't hear right now" : "Find My Phone stopped listening"); c.body = MicCheck.text(p); c.sound = .default; c.userInfo = ["open": "findphone"]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "findphone-deaf", content: c, trigger: nil))
    }

    private func heard(_ how: String) {
        if state == .testing { state = .heardTest; chime(); return }
        guard state == .listening else { return }
        state = .ringing; reason = how
        ring()
        if UIApplication.shared.applicationState != .active {
            let c = UNMutableNotificationContent()
            c.title = L("Here I am!")
            c.body = how == "moved" || how == "unplugged"
                ? L(how == "moved" ? "Someone picked up your phone." : "Someone unplugged your phone.")
                : L(how == "claps" ? "Tenzy heard you clap." : "Tenzy heard you whistle.") + " " + L("Tap to stop the ringing.")
            c.sound = .default
            c.interruptionLevel = .timeSensitive
            c.userInfo = ["open": "findphone"]
            UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "findphone-ring", content: c, trigger: nil))
        }
    }

    private func ring() {
        if alarm == nil { alarm = try? AVAudioPlayer(data: TorchExtras.sirenWAV(seconds: 2)) }
        alarm?.numberOfLoops = -1; alarm?.volume = 1; alarm?.play()
        if flash, torch.available { torch.select(.strobeFast) }
        buzz?.cancel()
        buzz = Task { while !Task.isCancelled { AudioServicesPlaySystemSound(kSystemSoundID_Vibrate); try? await Task.sleep(for: .seconds(1.2)) } }
        ringStop?.cancel()
        // Rings for a minute at most, then goes back to listening (a phone under a cushion keeps calling for a while).
        // A guard alarm keeps going for 5 minutes: it's for a thief, and only the owner can stop it.
        let secs: Double = reason == "moved" || reason == "unplugged" ? 300 : 60
        ringStop = Task { try? await Task.sleep(for: .seconds(secs)); if !Task.isCancelled { self.silence(); self.backToListening() } }
    }

    private func chime() {
        let p = try? AVAudioPlayer(data: TorchExtras.sirenWAV(seconds: 0.35, low: 1200, high: 1600, sweep: 0.35))
        p?.volume = 0.8; p?.play(); alarm = nil
        AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
        Task { try? await Task.sleep(for: .seconds(0.6)); _ = p }
    }

    private func silence() {
        alarm?.stop(); alarm = nil
        buzz?.cancel(); buzz = nil
        ringStop?.cancel(); ringStop = nil
        if torch.isOn { torch.stop() }
        UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: ["findphone-ring"])
    }

    /// "Found it": stop ringing and keep listening. A guard alarm asks for Face ID or the passcode first.
    func found() {
        if reason == "moved" || reason == "unplugged" {
            let ctx = LAContext()
            ctx.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: L("Stop the alarm")) { ok, _ in
                Task { @MainActor in if ok { FindPhone.shared.silence(); FindPhone.shared.backToListening() } }
            }
            return
        }
        silence(); backToListening()
    }

    private func backToListening() {
        guard state == .ringing else { return }
        state = .listening; reason = nil; ear.paused = false; restartEngine(); armGuard()
    }

    // MARK: Phone Guard

    /// Waits 10 seconds (time to put the phone down), then takes how it's lying as the resting position.
    private func armGuard() {
        disarmGuard()
        if guardUnplug { UIDevice.current.isBatteryMonitoringEnabled = true; wasPlugged = [.charging, .full].contains(UIDevice.current.batteryState) }
        guard guardPickup, motion.isAccelerometerAvailable else { return }
        armTask = Task {
            try? await Task.sleep(for: .seconds(10))
            guard !Task.isCancelled else { return }
            self.baseline = nil; self.movedRun = 0
            self.motion.accelerometerUpdateInterval = 0.1
            self.motion.startAccelerometerUpdates(to: .main) { data, _ in
                guard let a = data?.acceleration else { return }
                Task { @MainActor in FindPhone.shared.motionSample((a.x, a.y, a.z)) }
            }
        }
    }

    private func motionSample(_ g: (x: Double, y: Double, z: Double)) {
        guard state == .listening else { return }
        guard let b = baseline else { baseline = g; return }
        movedRun = PhoneFinder.moved(baseline: b, now: g) ? movedRun + 1 : 0
        if movedRun >= 3 { movedRun = 0; motion.stopAccelerometerUpdates(); ear.paused = true; heard("moved") }
    }

    fileprivate func batteryChanged() {
        guard guardUnplug, state == .listening else { return }
        let now = UIDevice.current.batteryState
        if wasPlugged, now == .unplugged { ear.paused = true; heard("unplugged") }
        wasPlugged = now == .charging || now == .full
    }

    private func disarmGuard() {
        armTask?.cancel(); armTask = nil
        motion.stopAccelerometerUpdates(); baseline = nil
    }

    /// After a test: back to off, or to listening if it was on.
    func endTest() { if state == .heardTest || state == .testing { stop() } }
}

struct FindPhoneView: View {
    @ObservedObject private var find = FindPhone.shared
    @State private var lostScreen = false
    private let hourChoices: [(Int, String)] = [(1, "1 hour"), (4, "4 hours"), (8, "8 hours"), (0, "Until I stop it")]

    var body: some View {
        ToolPage(title: "Find My Phone", subtitle: "Whistle and your phone rings, even on silent") {
            HowTo("findphone", [
                "Turn it on before you put the phone down.",
                "Lost it? Whistle for a second and it rings.",
                "It rings loudly, flashes and buzzes. Tap Found it.",
            ])
            if find.state == .ringing { ringingCard } else { statusCard }
            if find.micDenied {
                VStack(alignment: .leading, spacing: 8) {
                    Text(L("Tenzy needs the microphone to hear you whistle.")).font(HandyFont.bodyStrong)
                    Button(L("Open Settings")) { Permission.openSettings() }.secondaryButton()
                }.cardStyle()
            }
            settingsCard
            testCard
            Button { lostScreen = true } label: {
                HStack(spacing: 10) {
                    Image(systemName: "lock.iphone").font(.nunito(size: 22, weight: .semibold)).foregroundStyle(HandyColor.accent)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(L("Make an “If found, call…” Lock Screen")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                        Text(L("Whoever finds your phone can call you without unlocking it.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                }.cardStyle(padding: HandySpacing.s12)
            }.buttonStyle(.plain).accessibilityIdentifier("findphone-lostscreen")
            Text(L("Heard on your phone only — nothing is recorded or sent. While it listens you'll see the orange microphone dot. It keeps listening with the screen locked, but not if you swipe Tenzy away. Listening uses some battery; it stops by itself after the time you pick."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        .sheet(isPresented: $lostScreen) { LostScreenSheet() }
    }

    private var statusCard: some View {
        VStack(spacing: HandySpacing.s12) {
            Image(systemName: find.state == .listening ? "ear.badge.waveform" : "ear")
                .font(.nunito(size: 56, weight: .semibold))
                .foregroundStyle(find.state == .listening ? HandyColor.accent : HandyColor.textSecondary)
                .symbolEffect(.pulse, isActive: find.state == .listening)
            Text(L(find.state == .listening ? "Listening for you" : "Off")).font(HandyFont.title)
            if find.state == .listening {
                if let u = find.until { Text(L("Stops at") + " " + u.formatted(date: .omitted, time: .shortened)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                Button { find.stop() } label: { Label(L("Turn off"), systemImage: "stop.fill").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("findphone-off")
            } else {
                Button { find.start() } label: { Label(L("Turn on"), systemImage: "ear.fill").frame(maxWidth: .infinity) }
                    .primaryButton().disabled(!find.whistle && !find.guarding).accessibilityIdentifier("findphone-on")
            }
        }
        .frame(maxWidth: .infinity).cardStyle()
    }

    private var ringingCard: some View {
        VStack(spacing: HandySpacing.s12) {
            let thief = find.reason == "moved" || find.reason == "unplugged"
            Text(thief ? "🚨" : "📣").font(.nunito(size: 56))
            Text(L(thief ? (find.reason == "moved" ? "Someone picked up your phone." : "Someone unplugged your phone.") : "Here I am!")).font(HandyFont.title).multilineTextAlignment(.center)
            Button { find.found() } label: { Label(L(thief ? "Stop alarm" : "Found it"), systemImage: thief ? "faceid" : "checkmark.circle.fill").frame(maxWidth: .infinity) }
                .primaryButton().accessibilityIdentifier("findphone-found")
        }.frame(maxWidth: .infinity).cardStyle()
    }

    private var settingsCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Toggle(isOn: $find.whistle) { Label { Text(L("Whistle to ring it")) } icon: { Image(systemName: "music.note").frame(width: 24) }.font(HandyFont.bodyStrong) }
            Divider()
            Toggle(isOn: $find.guardPickup) { Label { Text(L("Alarm if someone picks it up")) } icon: { Image(systemName: "hand.raised.fill").frame(width: 24) }.font(HandyFont.bodyStrong) }
            Toggle(isOn: $find.guardUnplug) { Label { Text(L("Alarm if someone unplugs it")) } icon: { Image(systemName: "powerplug.fill").frame(width: 24) }.font(HandyFont.bodyStrong) }
            if find.guardPickup || find.guardUnplug {
                Text(L("For a café, a library or charging at the airport. Only your Face ID or passcode stops the alarm."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            if find.needsCharger {
                Label(L("Plug in your charger first, then turn it on."), systemImage: "powerplug").font(HandyFont.caption).foregroundStyle(HandyColor.danger)
            }
            Divider()
            Toggle(isOn: $find.flash) { Label(L("Flash the light too"), systemImage: "flashlight.on.fill").font(HandyFont.bodyStrong) }
            VStack(alignment: .leading, spacing: 4) {
                HStack { Text(L("How far away")).font(HandyFont.bodyStrong); Spacer()
                    Text(L(find.sensitivity < 0.85 ? "Same room" : find.sensitivity < 1.4 ? "Next room" : "Across the house"))
                        .font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.accent) }
                Slider(value: $find.sensitivity, in: 0.6...1.8)
            }
            VStack(alignment: .leading, spacing: 6) {
                Text(L("Keep listening for")).font(HandyFont.bodyStrong)
                HandyFlow {
                    ForEach(hourChoices, id: \.0) { h in
                        Button { find.hours = h.0 } label: {
                            Text(L(h.1)).font(HandyFont.caption.weight(.semibold)).padding(.horizontal, 12).padding(.vertical, 8)
                                .background(Capsule().fill(find.hours == h.0 ? HandyColor.accent : HandyColor.accent.opacity(0.12)))
                                .foregroundStyle(find.hours == h.0 ? HandyColor.onAccent : HandyColor.textPrimary)
                        }.buttonStyle(.plain)
                    }
                }
            }
        }
        .disabled(find.state == .listening || find.state == .ringing)
        .cardStyle()
    }

    /// "Test run": proves it hears you, with a short chime instead of the siren.
    private var testCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            switch find.state {
            case .testing:
                Label(L("Whistle now…"), systemImage: "waveform").font(HandyFont.bodyStrong)
                Button(L("Cancel")) { find.endTest() }.textButton()
            case .heardTest:
                Label(L("Heard you! It works from where you are."), systemImage: "checkmark.seal.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success)
                Button(L("Done")) { find.endTest() }.textButton()
            default:
                Button { find.start(test: true) } label: { Label(L("Test run"), systemImage: "checkmark.circle").frame(maxWidth: .infinity) }
                    .secondaryButton().disabled(find.isOn || !find.whistle).accessibilityIdentifier("findphone-test")
                Text(L("Try it from where you'd usually be: whistle, and you'll hear a short chime."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
        }.cardStyle()
    }
}

/// Makes the "If found, please call…" Lock Screen picture, saves it, and shows the three taps to set it.
struct LostScreenSheet: View {
    @Environment(\.dismiss) private var dismiss
    @AppStorage("lost.phone") private var phone = ""
    @AppStorage("lost.note") private var note = ""
    @State private var pick: PhotosPickerItem?
    @State private var photo: UIImage?
    @State private var saved = false
    @State private var failed = false

    private var image: UIImage {
        let b = UIScreen.main.bounds.size
        return LostScreen.render(phone: phone.isEmpty ? "(555) 010‑0000" : phone, note: note, photo: photo, size: b, scale: UIScreen.main.scale)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s12) {
                    TextField(L("A number to call (a friend's or your partner's)"), text: $phone).keyboardType(.phonePad)
                        .padding(10).background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
                    TextField(L("Optional line, like “Reward offered”"), text: $note)
                        .padding(10).background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
                    PhotosPicker(selection: $pick, matching: .images) { Label(L(photo == nil ? "Use one of your photos behind it" : "Choose another photo"), systemImage: "photo") }.secondaryButton()
                    Image(uiImage: image).resizable().scaledToFit().frame(maxHeight: 380).frame(maxWidth: .infinity)
                        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous)).shadow(radius: 6)
                    Button { save() } label: { Label(L(saved ? "Saved to Photos" : "Save to Photos"), systemImage: saved ? "checkmark" : "square.and.arrow.down").frame(maxWidth: .infinity) }
                        .primaryButton().disabled(phone.filter(\.isNumber).count < 6 || saved)
                    if failed { SayText("Tenzy couldn't save to Photos. Allow it in Settings › Tenzy › Photos.").font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
                    if saved {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(L("Now set it as your Lock Screen:")).font(HandyFont.bodyStrong)
                            Text("1. " + L("Open Photos and tap the new picture.")).font(HandyFont.body)
                            Text("2. " + L("Tap Share, then Use as Wallpaper.")).font(HandyFont.body)
                            Text("3. " + L("Tap Add, then Set as Wallpaper Pair.")).font(HandyFont.body)
                            Button(L("Open Photos")) { if let u = URL(string: "photos-redirect://") { UIApplication.shared.open(u) } }.secondaryButton()
                        }.cardStyle()
                    }
                }.padding(HandySpacing.gutter)
            }
            .navigationTitle(L("If found, call…")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() } } }
            .onChange(of: pick) { _, it in Task { if let d = await it?.loadData() { photo = BigPhoto.open(d) }; saved = false } }
            .onChange(of: phone) { _, _ in saved = false }
            .onChange(of: note) { _, _ in saved = false }
        }
    }

    private func save() {
        let img = image
        Task {
            do {
                try await PHPhotoLibrary.shared().performChanges { PHAssetChangeRequest.creationRequestForAsset(from: img) }
                saved = true; failed = false
            } catch { failed = true }
        }
    }
}

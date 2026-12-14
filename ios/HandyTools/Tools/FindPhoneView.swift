import SwiftUI
import AVFoundation
import AudioToolbox
import MediaPlayer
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
}

/// The phone's own volume (0…1). The real one moves MPVolumeView's slider, the one public control an app has over the
/// system volume (no private API). A UI test swaps in `FakeVolume` with `-fakevolume <level>`: a simulator has no
/// volume to move.
@MainActor protocol VolumeControl: AnyObject {
    var level: Float { get }
    func set(_ v: Float)
}

@MainActor final class SystemVolume: VolumeControl {
    private var view: MPVolumeView?
    var level: Float { AVAudioSession.sharedInstance().outputVolume }

    func set(_ v: Float) {
        guard let slider = slider() else { return }
        slider.value = v
        slider.sendActions(for: .valueChanged)
        // A freshly made MPVolumeView can ignore the first change: try once more after it has laid out.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.15) {
            if abs(AVAudioSession.sharedInstance().outputVolume - v) > 0.05 {
                slider.value = v
                slider.sendActions(for: .valueChanged)
            }
        }
    }

    /// A tiny, nearly invisible MPVolumeView kept in the window (inside the window, iOS also skips its volume pop-up).
    private func slider() -> UISlider? {
        if view == nil {
            let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            var window: UIWindow?
            for sc in scenes { for w in sc.windows where w.isKeyWindow { window = w } }
            if window == nil { window = scenes.first?.windows.first }
            guard let window else { return nil }
            let v = MPVolumeView(frame: CGRect(x: -100, y: -100, width: 20, height: 20))
            v.alpha = 0.01
            v.isUserInteractionEnabled = false
            v.accessibilityElementsHidden = true
            window.addSubview(v)
            view = v
        }
        for sub in view?.subviews ?? [] { if let s = sub as? UISlider { return s } }
        return nil
    }
}

@MainActor final class FakeVolume: VolumeControl {
    private(set) var level: Float
    init(_ start: Float) { level = start }
    func set(_ v: Float) { level = v }
}

/// Phone safety (14 Dec; was Find My Phone, Manan folded it into one tool): an alarm if the phone is picked up or
/// unplugged, and, while it's on, clap three times or whistle and the phone rings loudly (even on silent, and with the
/// volume all the way down: it turns the volume up while it rings and puts it back after), flashes its light and buzzes
/// until you tap "Found it". Keeps listening with the screen locked; stops only when you turn it off or after the time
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
    /// Hours before it stops listening on its own (0 = until I turn it off, the default since 14 Dec).
    @Published var hours: Int { didSet { save() } }
    @Published var flash: Bool { didSet { save() } }
    /// Always ready (14 Dec): once turned on, it turns itself back on every time Tenzy opens, until it's turned off.
    @Published var alwaysReady: Bool { didSet { save() } }
    /// The evening reminder: one quiet note at 8 PM when it's off. Off until the person turns it on.
    @Published var remindEvening: Bool { didSet { save(); rescheduleNudge() } }
    /// Phone Guard (11 Dec): a loud alarm if someone picks the phone up, or unplugs it, while it's on.
    @Published var guardPickup: Bool { didSet { save() } }
    @Published var guardUnplug: Bool { didSet { save() } }
    /// What set it off: "claps", "whistle", "moved" or "unplugged". A guard alarm only stops for Face ID or the passcode.
    @Published private(set) var reason: String?
    @Published private(set) var needsCharger = false
    /// True only while the alarm sound is actually playing. The "Here I am!" card shows on this, never on `state` alone.
    @Published private(set) var ringingNow = false
    /// Why listening stopped when nobody turned it off (a call, another app took the microphone, the system). Shown on
    /// the page and sent as a notification: it never stops silently.
    @Published private(set) var stopNote: String?
    /// The last time it rang, and what it heard: a ring nobody asked for shows up here.
    @Published private(set) var lastRang: String?

    private let engine = AVAudioEngine()
    private let ear = EarBox()
    private var alarm: AVAudioPlayer?
    private let torch = Torch()
    private var buzz: Task<Void, Never>?
    private var stopper: Task<Void, Never>?
    private var ringStop: Task<Void, Never>?
    private var heartbeat: Task<Void, Never>?
    private var observers: [NSObjectProtocol] = []
    private let motion = CMMotionManager()
    private var baseline: (x: Double, y: Double, z: Double)?
    private var movedRun = 0
    private var armTask: Task<Void, Never>?
    private var wasPlugged = false
    private var boost = VolumeBoost()
    let volume: VolumeControl
    var guarding: Bool { guardPickup || guardUnplug }
    /// The person turned it on and hasn't turned it off (Always ready turns it back on when Tenzy opens).
    private var wantOn: Bool {
        get { UserDefaults.standard.bool(forKey: "find.wantOn") }
        set { UserDefaults.standard.set(newValue, forKey: "find.wantOn") }
    }

    private init() {
        let d = UserDefaults.standard
        claps = d.object(forKey: "find.claps") as? Bool ?? true
        whistle = d.object(forKey: "find.whistle") as? Bool ?? true
        sensitivity = d.object(forKey: "find.sens") as? Double ?? 1
        hours = d.object(forKey: "find.hours") as? Int ?? 0
        flash = d.object(forKey: "find.flash") as? Bool ?? true
        alwaysReady = d.object(forKey: "find.alwaysReady") as? Bool ?? true
        remindEvening = d.object(forKey: "find.remindEvening") as? Bool ?? false
        guardPickup = d.object(forKey: "find.guardPickup") as? Bool ?? false
        guardUnplug = d.object(forKey: "find.guardUnplug") as? Bool ?? false
        lastRang = d.string(forKey: "find.lastRang")
        let args = ProcessInfo.processInfo.arguments
        var fake: Float?
        if let i = args.firstIndex(of: "-fakevolume"), args.indices.contains(i + 1), args.contains("-uitest") { fake = Float(args[i + 1]) }
        if let fake { volume = FakeVolume(fake) } else { volume = SystemVolume() }
        observers.append(NotificationCenter.default.addObserver(forName: UIDevice.batteryStateDidChangeNotification, object: nil, queue: .main) { _ in
            Task { @MainActor in FindPhone.shared.batteryChanged() }
        })
        // A phone call or Siri takes the microphone: say so, and listen again when it ends.
        observers.append(NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { n in
            let raw = n.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            let ended = raw.flatMap(AVAudioSession.InterruptionType.init) == .ended
            Task { @MainActor in FindPhone.shared.interrupted(ended: ended) }
        })
        // The microphone or speaker changed (headphones, Bluetooth, another app): the engine stops; start it again.
        observers.append(NotificationCenter.default.addObserver(forName: .AVAudioEngineConfigurationChange, object: nil, queue: .main) { _ in
            Task { @MainActor in FindPhone.shared.engineChanged() }
        })
        observers.append(NotificationCenter.default.addObserver(forName: AVAudioSession.mediaServicesWereResetNotification, object: nil, queue: .main) { _ in
            Task { @MainActor in FindPhone.shared.engineChanged() }
        })
    }

    private func save() {
        let d = UserDefaults.standard
        d.set(claps, forKey: "find.claps"); d.set(whistle, forKey: "find.whistle"); d.set(sensitivity, forKey: "find.sens")
        d.set(hours, forKey: "find.hours"); d.set(flash, forKey: "find.flash")
        d.set(alwaysReady, forKey: "find.alwaysReady"); d.set(remindEvening, forKey: "find.remindEvening")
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
                self.stopNote = nil
                self.state = test ? .testing : .listening
                if !test { self.wantOn = true }
                guard self.restartEngine() else { return }
                if !test { self.armGuard() }
                self.stopper?.cancel()
                if !test, self.hours > 0 {
                    self.until = Date().addingTimeInterval(Double(self.hours) * 3600)
                    let secs = Double(self.hours) * 3600
                    self.stopper = Task { try? await Task.sleep(for: .seconds(secs)); if !Task.isCancelled { self.stopByTimer() } }
                } else { self.until = nil }
                self.rescheduleNudge()
            }
        }
    }

    /// "Turn off": the person's choice, so Always ready won't turn it back on.
    func turnOff() {
        wantOn = false
        stop()
    }

    func stop() {
        disarmGuard()
        stopper?.cancel(); stopper = nil; until = nil
        silence()
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        state = .off
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        rescheduleNudge()
    }

    private func stopByTimer() {
        wantOn = false
        stop()
        tell(L("Phone safety turned off at the time you picked."))
    }

    /// Listening ended without anyone turning it off: off, with the reason on the page and in a notification.
    private func lost(_ why: String) {
        stop()
        stopNote = why
        tell(why)
    }

    /// A notification only when the person isn't looking at Tenzy (the page says it already).
    private func tell(_ body: String) {
        guard UIApplication.shared.applicationState != .active else { return }
        let c = UNMutableNotificationContent()
        c.title = L("Phone safety stopped listening")
        c.body = body
        c.sound = .default
        c.userInfo = ["open": "findphone"]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "findphone-stopped", content: c, trigger: nil))
    }

    private func interrupted(ended: Bool) {
        guard state == .listening || state == .ringing else { return }
        if !ended {
            let why = L("A call or another app is using the microphone. Phone safety listens again when it's done.")
            stopNote = why
            tell(why)
            return
        }
        if restartEngine() { stopNote = nil }
    }

    private func engineChanged() {
        guard state == .listening || state == .testing else { return }
        _ = restartEngine()
    }

    /// Tenzy came to the front: Always ready turns listening back on, a ring that isn't sounding is cleared, and a
    /// volume left up by a ring that was cut short is put back.
    func appBecameActive() {
        reconcile()
        if alwaysReady, wantOn, state == .off, AVAudioApplication.shared.recordPermission == .granted { start() }
        rescheduleNudge()
    }

    func appWentBackground() { rescheduleNudge() }

    /// Never show "Here I am!" for a ring that isn't sounding.
    func reconcile() {
        if state == .ringing, alarm?.isPlaying != true {
            silence()
            backToListening()
        }
        ringingNow = state == .ringing && alarm?.isPlaying == true
        let d = UserDefaults.standard
        if state != .ringing, d.object(forKey: "find.volRestore") != nil {
            let v = d.float(forKey: "find.volRestore")
            d.removeObject(forKey: "find.volRestore")
            volume.set(v)
        }
    }

    @discardableResult
    private func restartEngine() -> Bool {
        let session = AVAudioSession.sharedInstance()
        // playAndRecord ignores the silent switch, so the siren is heard even on silent.
        try? session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .mixWithOthers, .allowBluetoothA2DP])
        // While recording, iOS mutes vibration unless asked not to.
        try? session.setAllowHapticsAndSystemSoundsDuringRecording(true)
        try? session.setActive(true)
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        let format = engine.inputNode.outputFormat(forBus: 0)
        guard format.sampleRate > 0, format.channelCount > 0 else {
            if state == .listening || state == .ringing { lost(L("The microphone isn't available right now. Open Phone safety to turn it back on.")) }
            state = .off
            return false
        }
        ear.claps = claps ? PhoneFinder.Claps(sampleRate: format.sampleRate, sensitivity: sensitivity) : nil
        ear.whistle = whistle ? PhoneFinder.Whistle(sampleRate: format.sampleRate, sensitivity: sensitivity) : nil
        ear.paused = state == .ringing
        let ear = self.ear
        engine.inputNode.installSendableTap(bufferSize: 4096, format: format) { buffer, _ in
            guard !ear.paused, let ch = buffer.floatChannelData?[0] else { return }
            let x = Array(UnsafeBufferPointer(start: ch, count: Int(buffer.frameLength)))
            let byClap = ear.claps?.feed(x) ?? false
            let byWhistle = ear.whistle?.feed(x) ?? false
            if byClap || byWhistle {
                ear.paused = true
                Task { @MainActor in FindPhone.shared.heard(byClap ? "claps" : "whistle") }
            }
        }
        engine.prepare()
        do { try engine.start() } catch {
            if state == .listening || state == .ringing { lost(L("The microphone isn't available right now. Open Phone safety to turn it back on.")) }
            state = .off
            return false
        }
        return true
    }

    private func heard(_ how: String) {
        if state == .testing { state = .heardTest; chime(); return }
        guard state == .listening else { return }
        state = .ringing; reason = how
        let when = Date().formatted(date: .omitted, time: .shortened)
        let what: String
        switch how {
        case "claps": what = L("heard claps")
        case "whistle": what = L("heard a whistle")
        case "moved": what = L("Someone picked up your phone.")
        default: what = L("Someone unplugged your phone.")
        }
        let line = L("Last rang at") + " " + when + " · " + what
        lastRang = line
        UserDefaults.standard.set(line, forKey: "find.lastRang")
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

    /// UI tests only (`-uitest`): ring as if three claps were heard, without a microphone.
    func testRing() {
        guard Launch.uitest else { return }
        state = .listening
        heard("claps")
    }

    /// Loud: the phone's speaker (not Bluetooth headphones), the volume at full for as long as it rings, a siren in the
    /// pitch range a phone speaker is loudest at, the light and the buzz.
    private func ring() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .duckOthers])
        try? session.setAllowHapticsAndSystemSoundsDuringRecording(true)
        try? session.setActive(true)
        try? session.overrideOutputAudioPort(.speaker)
        let before = volume.level
        let target = boost.begin(current: before)
        if let saved = boost.saved { UserDefaults.standard.set(saved, forKey: "find.volRestore") }
        volume.set(target)
        if alarm == nil { alarm = try? AVAudioPlayer(data: TorchExtras.sirenWAV(seconds: 2, low: 1100, high: 2600, sweep: 0.5)) }
        alarm?.numberOfLoops = -1
        alarm?.volume = 1
        _ = alarm?.play()
        ringingNow = alarm?.isPlaying == true
        if flash, torch.available { torch.select(.strobeFast) }
        buzz?.cancel()
        buzz = Task { while !Task.isCancelled { AudioServicesPlaySystemSound(kSystemSoundID_Vibrate); try? await Task.sleep(for: .seconds(1.2)) } }
        // Every second: is it still sounding? A call or another app can stop the sound; try again, and if it won't play,
        // stop showing "Here I am!".
        heartbeat?.cancel()
        heartbeat = Task { await self.watchRing() }
        ringStop?.cancel()
        // Rings for a minute at most, then goes back to listening (a phone under a cushion keeps calling for a while).
        // A guard alarm keeps going for 5 minutes: it's for a thief, and only the owner can stop it.
        let secs: Double = reason == "moved" || reason == "unplugged" ? 300 : 60
        ringStop = Task { try? await Task.sleep(for: .seconds(secs)); if !Task.isCancelled { self.silence(); self.backToListening() } }
    }

    private func watchRing() async {
        var misses = 0
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(1))
            if Task.isCancelled || state != .ringing { return }
            if alarm?.isPlaying != true {
                _ = alarm?.play()
                if alarm?.isPlaying == true { misses = 0 } else { misses += 1 }
            }
            ringingNow = alarm?.isPlaying == true
            if misses >= 3 {
                silence()
                backToListening()
                let line = (lastRang ?? "") + " · " + L("the sound was stopped by another app")
                lastRang = line
                return
            }
        }
    }

    private func chime() {
        let p = try? AVAudioPlayer(data: TorchExtras.sirenWAV(seconds: 0.35, low: 1200, high: 1600, sweep: 0.35))
        p?.volume = 0.8; p?.play(); alarm = nil
        AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
        Task { try? await Task.sleep(for: .seconds(0.6)); _ = p }
    }

    private func silence() {
        alarm?.stop(); alarm = nil
        ringingNow = false
        buzz?.cancel(); buzz = nil
        ringStop?.cancel(); ringStop = nil
        heartbeat?.cancel(); heartbeat = nil
        if torch.isOn { torch.stop() }
        if let back = boost.end(current: volume.level) { volume.set(back) }
        UserDefaults.standard.removeObject(forKey: "find.volRestore")
        try? AVAudioSession.sharedInstance().overrideOutputAudioPort(.none)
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
        state = .listening; reason = nil; ear.paused = false
        // The UI test rings without a microphone: there is nothing to start again.
        if Launch.uitest && !engine.isRunning { return }
        if restartEngine() { armGuard() }
    }

    // MARK: The evening reminder

    func rescheduleNudge() {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: ["findphone-evening"])
        guard remindEvening, state == .off else { return }
        let c = UNMutableNotificationContent()
        c.title = L("Phone safety is off")
        c.body = L("Turn it on before you put your phone down tonight.")
        c.interruptionLevel = .passive
        c.userInfo = ["open": "findphone"]
        let at = FindNudge.next(after: Date())
        let parts = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: at)
        let trigger = UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)
        center.add(UNNotificationRequest(identifier: "findphone-evening", content: c, trigger: trigger))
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

    /// UI tests read this: is the alarm sounding, at what player volume, and where the phone's volume is.
    var debugLine: String {
        let playing = alarm?.isPlaying == true ? 1 : 0
        let pv: Float = alarm?.volume ?? 0
        let pvText = String(format: "%.2f", pv)
        let volText = String(format: "%.2f", volume.level)
        return "playing=\(playing) player=\(pvText) volume=\(volText) showing=\(ringingNow ? 1 : 0)"
    }
}

/// Phone safety (Manan, 14 Dec): one page, one screen. The main switch, then the three things it watches for in the order
/// people need them (picked up, unplugged, clap or whistle), then "somewhere else? Find My". Everything that's set once
/// (how long, how far, the light, Always ready, the evening reminder, the Test run, the Lock Screen picture) sits under
/// More options, so the first screen never scrolls.
struct FindPhoneView: View {
    @ObservedObject private var find = FindPhone.shared
    @State private var lostScreen = false
    @State private var notifyOff = false
    @State private var more = false
    @Environment(\.scenePhase) private var phase
    private let hourChoices: [(Int, String)] = [(1, "1 hour"), (4, "4 hours"), (8, "8 hours"), (0, "Until I stop it")]

    var body: some View {
        ToolPage(title: "Phone safety", subtitle: "An alarm if it's moved, or clap to make it ring") {
            HowTo("findphone", [
                "Turn it on before you put your phone down.",
                "Picked up or unplugged? A loud alarm only you can stop.",
                "Lost in the couch? Clap 3 times or whistle. It rings, even on silent.",
                "iPhone can't start the microphone in the background: open Tenzy once after a restart.",
            ])
            if Launch.uitest {
                Text(find.debugLine).font(.caption2).accessibilityIdentifier("findphone-debug")
                Button("Test ring") { find.testRing() }.accessibilityIdentifier("findphone-testring")
            }
            if find.ringingNow { ringingCard } else { statusCard }
            if let note = find.stopNote {
                VStack(alignment: .leading, spacing: 6) {
                    Label(L("Listening stopped"), systemImage: "exclamationmark.triangle.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.amber)
                    Text(note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12).accessibilityIdentifier("findphone-stopnote")
            }
            if find.micDenied {
                VStack(alignment: .leading, spacing: 8) {
                    Text(L("Tenzy needs the microphone to hear you clap.")).font(HandyFont.bodyStrong)
                    Button(L("Open Settings")) { Permission.openSettings() }.secondaryButton()
                }.cardStyle()
            }
            watchCard
            Button { if let u = URL(string: "findmy://") { UIApplication.shared.open(u) } } label: {
                HStack(spacing: 10) {
                    Image(systemName: "location.magnifyingglass").font(.system(size: 20, weight: .semibold)).foregroundStyle(HandyColor.accent)
                    Text(L("Phone somewhere else? Open Find My")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1).minimumScaleFactor(0.8)
                    Spacer(minLength: 0)
                    Image(systemName: "arrow.up.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                }.cardStyle(padding: HandySpacing.s12)
            }.buttonStyle(.plain).accessibilityIdentifier("findphone-findmy")
            Button { withAnimation(.easeInOut(duration: 0.2)) { more.toggle() } } label: {
                HStack {
                    Text(L("More options")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                    Spacer()
                    Image(systemName: more ? "chevron.up" : "chevron.down").font(.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary)
                }.contentShape(Rectangle()).padding(.horizontal, 4)
            }.buttonStyle(.plain).accessibilityIdentifier("findphone-more")
            if more {
                moreCard
                NotificationsOffCard(isOff: $notifyOff)
                testCard
                Button { lostScreen = true } label: {
                    HStack(spacing: 10) {
                        Image(systemName: "lock.iphone").font(.system(size: 20, weight: .semibold)).foregroundStyle(HandyColor.accent)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(L("Make an “If found, call…” Lock Screen")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                            Text(L("Whoever finds your phone can call you without unlocking it.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }
                        Spacer(minLength: 0)
                        Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                    }.cardStyle(padding: HandySpacing.s12)
                }.buttonStyle(.plain).accessibilityIdentifier("findphone-lostscreen")
                Text(L("Heard on your phone only — nothing is recorded or sent. While it listens you'll see the orange microphone dot. It keeps listening with the screen locked, but not if you swipe Tenzy away. Listening uses some battery."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
        }
        .sheet(isPresented: $lostScreen) { LostScreenSheet() }
        .onAppear { find.reconcile() }
        .onChange(of: phase) { _, p in if p == .active { find.reconcile() } }
    }

    /// The one lime button: Turn on, or (once on) a quiet Turn off.
    private var statusCard: some View {
        VStack(spacing: HandySpacing.s8) {
            let on = find.state == .listening || find.state == .ringing
            HStack(spacing: 12) {
                Image(systemName: on ? "lock.shield.fill" : "lock.shield")
                    .font(.system(size: 34, weight: .semibold))
                    .foregroundStyle(on ? HandyColor.accent : HandyColor.textSecondary)
                    .symbolEffect(.pulse, isActive: on)
                VStack(alignment: .leading, spacing: 2) {
                    Text(L(on ? "On" : "Off")).font(HandyFont.title).accessibilityIdentifier("findphone-status")
                    if on {
                        if let u = find.until {
                            Text(L("Stops at") + " " + u.formatted(date: .omitted, time: .shortened)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        } else {
                            Text(L("Until I stop it")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }
                    }
                }
                Spacer(minLength: 0)
            }
            if on {
                Button { find.turnOff() } label: { Label(L("Turn off"), systemImage: "stop.fill").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("findphone-off")
            } else {
                Button { find.start() } label: { Label(L("Turn on"), systemImage: "lock.shield.fill").frame(maxWidth: .infinity) }
                    .primaryButton().disabled(!find.claps && !find.whistle && !find.guarding).accessibilityIdentifier("findphone-on")
            }
            if let last = find.lastRang {
                Text(last).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.8)
                    .accessibilityIdentifier("findphone-lastrang")
            }
        }
        .frame(maxWidth: .infinity).cardStyle(padding: HandySpacing.s12)
    }

    private var ringingCard: some View {
        VStack(spacing: HandySpacing.s12) {
            let thief = find.reason == "moved" || find.reason == "unplugged"
            Text(thief ? "🚨" : "📣").font(.system(size: 56))
            Text(L(thief ? (find.reason == "moved" ? "Someone picked up your phone." : "Someone unplugged your phone.") : "Here I am!")).font(HandyFont.title).multilineTextAlignment(.center)
            Button { find.found() } label: { Label(L(thief ? "Stop alarm" : "Found it"), systemImage: thief ? "faceid" : "checkmark.circle.fill").frame(maxWidth: .infinity) }
                .primaryButton().accessibilityIdentifier("findphone-found")
        }.frame(maxWidth: .infinity).cardStyle()
    }

    /// What it watches for, in Manan's order.
    private var watchCard: some View {
        let busy = find.state == .listening || find.state == .ringing
        let ears = Binding<Bool>(get: { find.claps || find.whistle }, set: { v in find.claps = v; find.whistle = v })
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Toggle(isOn: $find.guardPickup) { Label(L("Alarm if someone picks it up"), systemImage: "hand.raised.fill").font(HandyFont.bodyStrong) }
                .accessibilityIdentifier("findphone-pickup")
            Toggle(isOn: $find.guardUnplug) {
                VStack(alignment: .leading, spacing: 1) {
                    Label(L("Alarm if someone unplugs it"), systemImage: "powerplug.fill").font(HandyFont.bodyStrong)
                    Text(L("In a café, a library or on a train.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).padding(.leading, 30)
                }
            }.accessibilityIdentifier("findphone-unplug")
            if find.needsCharger {
                Label(L("Plug in your charger first, then turn it on."), systemImage: "powerplug").font(HandyFont.caption).foregroundStyle(HandyColor.danger)
            }
            Toggle(isOn: ears) { Label(L("Clap or whistle to make it ring"), systemImage: "hands.clap.fill").font(HandyFont.bodyStrong) }
                .accessibilityIdentifier("findphone-ears")
        }
        .disabled(busy)
        .cardStyle(padding: HandySpacing.s12)
    }

    private var eveningBinding: Binding<Bool> {
        Binding(get: { find.remindEvening }, set: { on in
            find.remindEvening = on
            guard on else { return }
            Task {
                let ok = await NotifyPermission.ensure()
                await MainActor.run {
                    notifyOff = !ok
                    if !ok { find.remindEvening = false }
                }
            }
        })
    }

    private var moreCard: some View {
        let busy = find.state == .listening || find.state == .ringing
        return VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Toggle(isOn: $find.alwaysReady) { Label(L("Always ready"), systemImage: "arrow.clockwise").font(HandyFont.bodyStrong) }
                .accessibilityIdentifier("findphone-alwaysready")
            Text(L("Turns itself back on every time you open Tenzy, until you turn it off."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            Toggle(isOn: eveningBinding) { Label(L("Remind me at 8 PM if it's off"), systemImage: "moon.fill").font(HandyFont.bodyStrong) }
                .accessibilityIdentifier("findphone-evening")
            Toggle(isOn: $find.flash) { Label(L("Flash the light too"), systemImage: "flashlight.on.fill").font(HandyFont.bodyStrong) }
            VStack(alignment: .leading, spacing: 4) {
                HStack { Text(L("How far away")).font(HandyFont.bodyStrong); Spacer()
                    Text(L(find.sensitivity < 0.85 ? "Same room" : find.sensitivity < 1.4 ? "Next room" : "Across the house"))
                        .font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.accent) }
                Slider(value: $find.sensitivity, in: 0.6...1.8)
            }
            .disabled(busy)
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
            .disabled(busy)
        }
        .cardStyle()
    }

    /// "Test run": proves it hears you, with a short chime instead of the siren.
    private var testCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            switch find.state {
            case .testing:
                Label(L("Clap 3 times or whistle now…"), systemImage: "waveform").font(HandyFont.bodyStrong)
                Button(L("Cancel")) { find.endTest() }.textButton()
            case .heardTest:
                Label(L("Heard you! It works from where you are."), systemImage: "checkmark.seal.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success)
                Button(L("Done")) { find.endTest() }.textButton()
            default:
                Button { find.start(test: true) } label: { Label(L("Test run"), systemImage: "checkmark.circle").frame(maxWidth: .infinity) }
                    .secondaryButton().disabled(find.isOn || (!find.claps && !find.whistle)).accessibilityIdentifier("findphone-test")
                Text(L("Try it from where you'd usually be: clap 3 times or whistle, and you'll hear a short chime."))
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
                    if failed { Text(L("Tenzy couldn't save to Photos. Allow it in Settings › Tenzy › Photos.")).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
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
            .onChange(of: pick) { _, it in Task { if let d = await it?.loadData() { photo = UIImage(data: d) }; saved = false } }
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

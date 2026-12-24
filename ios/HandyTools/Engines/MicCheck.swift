import AVFoundation

/// Why the microphone can't record right now, in plain words, so no tool ever says "allow the microphone in
/// Settings" when the real reason is a call or another app holding the mic.
///
///  • Before recording: `open()` asks iPhone for the microphone. While a call or another recorder has it, iPhone refuses.
///  • After a failure: `diagnose()` tells apart "not allowed" and "something else has it". Which of the two, a call or an
///    app, iPhone doesn't say without the call list, so the words name both. (24 Dec: the call list is out, App Review 5.)
///  • During a recording: `watchInterruptions` stops cleanly when a call comes in and says what happened, and `Hush`
///    notices when nothing but dead silence arrives, which is what an app gets while something else holds the microphone.
enum MicCheck {
    enum Problem: Equatable { case denied, busy, silent }

    /// Posted when every live mic should stop — on app background, so the orange recording dot never lingers while the
    /// person is in another app (Manan, 21 Dec: the mic indicator stayed on for whistle, find-phone and voice-to-tool
    /// after leaving the screen). Each mic engine listens for this and tears itself down.
    static let stopAll = Notification.Name("TenzyStopAllMic")

    /// Tell every transient listening mic to stop (voice-to-tool, live captions, a whistle/tuner recorder). Each engine
    /// that listens for this tears itself down, which hands the audio session back and clears the recording dot.
    /// Find My Phone is a deliberate background listener, so it does NOT observe this — it keeps ringing-on-whistle until
    /// the person turns it off (and its own off path releases the session).
    @MainActor static func releaseAll() {
        NotificationCenter.default.post(name: stopAll, object: nil)
    }

    static var denied: Bool { AVAudioApplication.shared.recordPermission == .denied }

    #if DEBUG
    /// Tests: iPhone refuses the microphone, as during a call.
    nonisolated(unsafe) static var refuses = false
    #endif

    /// Asks iPhone for the microphone with this kind of session. False when it refuses: a call or another app has it.
    static func open(mode: AVAudioSession.Mode = .default, options: AVAudioSession.CategoryOptions) -> Bool {
        #if DEBUG
        if refuses { return false }
        #endif
        let s = AVAudioSession.sharedInstance()
        try? s.setCategory(.playAndRecord, mode: mode, options: options)
        do { try s.setActive(true, options: .notifyOthersOnDeactivation) } catch { return false }
        return true
    }

    /// Checked before starting: nil means go ahead.
    static func blocked() -> Problem? { denied ? .denied : nil }

    /// After a recorder failed to start: the most likely reason.
    static func diagnose() -> Problem { denied ? .denied : .busy }

    /// Dead silence: not a quiet room, which always has some hiss, but nothing at all, for three seconds.
    struct Hush {
        static let floor: Float = -119          // dB; iPhone gives -120 or -160 for "nothing"
        static let wait: TimeInterval = 3
        private var since: Date?
        private(set) var said = false
        /// Feed it the loudest level heard. True once, when it's time to say so.
        mutating func hears(_ dB: Float, at now: Date = Date()) -> Bool {
            guard dB <= Self.floor || dB.isNaN else { since = nil; said = false; return false }
            let from = since ?? now; since = from
            guard !said, now.timeIntervalSince(from) >= Self.wait else { return false }
            said = true; return true
        }
    }
    static func loudest(_ b: AVAudioPCMBuffer) -> Float {
        guard let ch = b.floatChannelData?[0], b.frameLength > 0 else { return 0 }
        var top: Float = 0; for i in 0..<Int(b.frameLength) { top = max(top, abs(ch[i])) }
        return top == 0 ? -160 : 20 * log10(top)
    }

    /// The message to show. `denied` is the tool's own words for a refused permission; `meanwhile` is what the
    /// person can do instead right now (e.g. "tap Good or Bad for now").
    static func text(_ p: Problem, denied: String = "Tenzy needs the microphone. Allow it in Settings › Tenzy › Microphone.", meanwhile: String? = nil) -> String {
        let tail = meanwhile.map { " " + L("Or \($0).") } ?? ""
        switch p {
        case .denied: return denied
case .silent: return L("No sound is reaching the microphone. A call or another app may be using it. End it, then try again.") + tail
        case .busy: return L("Another app is using the microphone right now (a call, a voice memo or a video). Close it, then try again.") + tail
        }
    }

    /// For tools without an error line of their own (meters, tuner): the same words in the app-wide notice.
    @MainActor static func announce(_ p: Problem) {
        CopyToast.shared.notice(L(text(p)), icon: "mic.slash.fill", seconds: 6)
    }

    static let cut = "A call or another app took the microphone, so it stopped. Everything before that is kept."

    /// Calls `stopped` on the main actor when a call (or another app) takes the microphone mid-recording.
    /// Keep the returned token for as long as the recording runs.
    static func watchInterruptions(_ stopped: @escaping @MainActor () -> Void) -> NSObjectProtocol {
        NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { note in
            guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                  AVAudioSession.InterruptionType(rawValue: raw) == .began else { return }
            MainActor.assumeIsolated { stopped() }
        }
    }
}

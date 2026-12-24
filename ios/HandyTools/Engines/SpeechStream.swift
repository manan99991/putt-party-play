import Foundation
import Speech
import AVFoundation

/// The words of a stretch of listening: what is finished, what is still changing, and what comes in after Stop. Pure.
struct HeardWords: Equatable {
    var committed: [String] = [], live = ""
    /// Where the words that were still changing at Stop were put, until the final ones take their place.
    private(set) var held: Int?
    mutating func commit() {
        let t = live.trimmingCharacters(in: .whitespacesAndNewlines)
        if !t.isEmpty, committed.last != t { committed.append(t) }
        live = ""
    }
    mutating func stop() { let n = committed.count; commit(); held = committed.count > n ? n : nil }
    private var late: [String] = []
    /// A finished stretch. After Stop they are gathered, and take the place of what was held once all are in.
    mutating func finished(_ text: String) {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines); live = ""
        guard !t.isEmpty else { return }
        if held != nil { late.append(t) } else if committed.last != t { committed.append(t) }
    }
    /// Nothing more is coming. A reader that says less at the end than it had shown doesn't take words away.
    mutating func closed() {
        if let h = held, committed.indices.contains(h), !late.isEmpty, late.map(\.count).reduce(0, +) * 2 >= committed[h].count { committed.replaceSubrange(h...h, with: late) }
        held = nil; late = []
    }
}

/// Continuous on-device speech-to-text that runs for as long as you like. Every mic in Tenzy uses it (the Home ask box,
/// Voice → Notes, Think it through, Translate, Live Captions, the run screen).
///
/// 4 Dec (Manan's recording: a minute of detailed instructions came back as just "Build"): it now listens with Apple's
/// long-form live transcriber (SpeechAnalyzer + SpeechTranscriber, iOS 26) — the model behind Notes and Voice Memos —
/// which keeps everything said, through pauses, for as long as you talk. Phones or languages it can't run on use the
/// older recogniser, which rolls a fresh request on every pause; a late reply from the request it replaced used to cancel
/// the new one, so whole stretches were lost — replies from an old request are now ignored. Nothing leaves the phone
/// where on-device recognition exists.
@MainActor final class SpeechStream: ObservableObject {
    /// Spoken words, cleaned up to read like typing: fillers ("um", "uh", "erm") out, a word said twice in a row once.
    /// 5 Dec (Manan): "push it into, into today's, Um, expenses sheet". Pure.
    nonisolated static func tidy(_ t: String) -> String {
        var s = t.replacingOccurrences(of: #"(?i)\b(um+|uh+|uhm|erm+|hmm+)\b[,.]?\s*"#, with: "", options: .regularExpression)
        // A stumble is a word, a comma, the same word ("into, into"); "had had" or "bye bye" are meant.
        s = s.replacingOccurrences(of: #"(?i)\b(\w+),\s+\1\b"#, with: "$1", options: .regularExpression)
        s = s.replacingOccurrences(of: #"\s+([,.?!])"#, with: "$1", options: .regularExpression)
        s = s.replacingOccurrences(of: #"\s{2,}"#, with: " ", options: .regularExpression)
        s = s.replacingOccurrences(of: #",\s*,"#, with: ",", options: .regularExpression)
        return s.trimmingCharacters(in: .whitespaces)
    }

    @Published private var said = HeardWords() { didSet { times.saw(said, at: max(0, clock - 0.8), exact: exactStart); exactStart = nil } }
    var live: String { get { said.live } set { said.live = newValue } }                     // current segment, updating as you speak
    var committed: [String] { get { said.committed } set { said.committed = newValue } }    // finished segments
    /// When each finished stretch began, counted over all stretches of this recording.
    private var times = SpokenTimes()
    private var exactStart: Double?
    private var before: TimeInterval = 0
    private var clock: Double { RecordingClock.seconds(since: startedAt, before: recorded, now: Date()) }
    var lines: [NoteLine] { times.lines(committed) + (live.isEmpty ? [] : [NoteLine(at: clock, text: live)]) }
    /// Set by a page that keeps the sound with the words. The file (in SoundKeeper.folder) grows as it's spoken.
    var keepsSound = false
    private(set) var soundName: String?
    nonisolated(unsafe) private var keeper: SoundKeeper?     // written by the realtime audio tap

    /// Stopped, and the recogniser still owes the last words: some give everything they heard only once the sound has ended.
    @Published private(set) var closing = false
    private var closeTimer: Task<Void, Never>?
    static let lateWords = 3.0
    @Published var running = false
    /// When this stretch of listening began, and how long the stretches before it ran, for the clock on screen.
    @Published private(set) var startedAt: Date?
    @Published private(set) var recorded: TimeInterval = 0
    @Published var errorText: String?
    @Published var onDevice = true
    // Changing the language ENDS the current session and returns to idle (Start), rather than
    // silently restarting — a restart into a language that can't actually recognise (e.g. an
    // off-device language on the server path) used to leave the Stop button up and "Listening…"
    // showing while nothing was captured. Tap Start to caption in the newly chosen language.
    @Published var locale = Locale(identifier: Locale.preferredLanguages.first ?? "en-US") {
        didSet { if oldValue != locale, running { stop() } }
    }

    var transcript: String { (committed + [live]).filter { !$0.isEmpty }.joined(separator: "\n") }

    /// Whether this phone can turn speech in this language into text on the phone. Making a recogniser is a slow system
    /// call, so ask once per language, never on the main thread, and keep the answer (rule 29 in docs/defect-patterns.md).
    nonisolated static func canDictateOnDevice(_ localeID: String) -> Bool {
        dictateLock.lock(); defer { dictateLock.unlock() }
        if let known = dictateKnown[localeID] { return known }
        let ok = SFSpeechRecognizer(locale: Locale(identifier: localeID))?.supportsOnDeviceRecognition ?? false
        dictateKnown[localeID] = ok
        return ok
    }
    nonisolated(unsafe) private static var dictateKnown: [String: Bool] = [:]
    nonisolated private static let dictateLock = NSLock()

    private let engine = AVAudioEngine()
    private var recognizer: SFSpeechRecognizer?
    private var request: SFSpeechAudioBufferRecognitionRequest? { didSet { sink = request } }
    nonisolated(unsafe) private var sink: SFSpeechAudioBufferRecognitionRequest?   // read by the realtime audio tap
    private var task: SFSpeechRecognitionTask?
    private var rollTimer: Task<Void, Never>?
    private var tapInstalled = false
    private var watch: NSObjectProtocol?
    /// Stops listening when the app backgrounds, so the mic/recording dot never lingers after the person leaves the app.
    private var bgStop: NSObjectProtocol?
    /// Which older-recogniser request is current; replies from any earlier one are ignored.
    private var segment = 0

    // The long-form live transcriber (iOS 26).
    private var analyzer: SpeechAnalyzer?
    nonisolated(unsafe) private var feed: AsyncStream<AnalyzerInput>.Continuation?   // read by the realtime audio tap
    nonisolated(unsafe) private var converter: AVAudioConverter?
    nonisolated(unsafe) private var target: AVAudioFormat?
    private var reader: Task<Void, Never>?
    /// Bumped at every start and stop, so a result arriving after Stop never changes what was kept.
    private var generation = 0

    /// "es" → es-MX on a Mexican phone, es-ES elsewhere; falls back to any region the recogniser offers.
    static func bestLocale(forLanguage code: String) -> Locale {
        let all = SFSpeechRecognizer.supportedLocales()
        if let exact = all.first(where: { $0.identifier == code }) { return exact }
        let region = Locale.current.region?.identifier ?? ""
        let same = all.filter { $0.language.languageCode?.identifier == code }
        return same.first { $0.region?.identifier == region } ?? same.first { $0.identifier.hasPrefix(code + "-" + code.uppercased()) } ?? same.first ?? Locale(identifier: code)
    }

    static var supportedLocales: [Locale] { SFSpeechRecognizer.supportedLocales().sorted { ($0.localizedString(forIdentifier: $0.identifier) ?? "") < ($1.localizedString(forIdentifier: $1.identifier) ?? "") } }

    func start() {
        errorText = nil
        Permission.speech { [weak self] status in
            Task { @MainActor in
                guard let self else { return }
                guard status == .authorized else { self.errorText = "Allow Speech Recognition in Settings."; return }
                Permission.microphone { ok in
                    Task { @MainActor in
                        guard ok else { self.errorText = "Allow microphone access in Settings › Tenzy › Microphone."; return }
                        self.begin()
                    }
                }
            }
        }
    }

    private func begin() {
        endClosing()
        let session = AVAudioSession.sharedInstance()
        // Does another app already hold audio (a call, a recorder, music)? Captured before we activate
        // so we can give an honest message if the mic never frees up.
        let otherAudioBusy = session.isOtherAudioPlaying
        // Coexist with other audio instead of fighting for the session (.mixWithOthers), and don't duck it.
        try? session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetooth, .mixWithOthers])
        try? session.setActive(true, options: .notifyOthersOnDeactivation)
        Task { @MainActor [weak self] in
            guard let self, !self.running else { return }
            // The input reports 0 Hz for a moment after activation (and while a call owns the mic): wait briefly.
            let input = self.engine.inputNode
            var format = input.outputFormat(forBus: 0)
            var tries = 0
            while format.sampleRate <= 0 && tries < 6 {
                try? await Task.sleep(for: .milliseconds(120))
                format = input.outputFormat(forBus: 0)
                tries += 1
            }
            guard format.sampleRate > 0 else {
                self.errorText = MicCheck.onCall ? MicCheck.text(.onCall) : otherAudioBusy
                    ? "Another app is using the microphone — likely a call. Live Captions listens through the mic, so it can't hear the other side of a call on a headset; put the call on speaker, then tap Start."
                    : "The microphone didn't start. Close anything else that might be using it (a call or recorder), then tap Start again."
                return
            }
            // The best engine first; the older recogniser only where it can't run.
            let longForm = await self.startTranscriber(from: format)
            if !longForm {
                self.recognizer = SFSpeechRecognizer(locale: self.locale)
                guard let r = self.recognizer, r.isAvailable else {
                    self.errorText = "Speech recognition isn't available for this language right now."; return
                }
                // Tenzy never sends what's said away: a language this phone can't do by itself is refused, plainly.
                self.onDevice = r.supportsOnDeviceRecognition
                guard r.supportsOnDeviceRecognition else {
                    self.errorText = "This phone can't write out \(SpokenLanguages.name(self.locale)) by itself, and Tenzy never sends a recording away. Pick another language."
                    try? session.setActive(false, options: .notifyOthersOnDeactivation); return
                }
            }
            if self.keepsSound {
                let base = self.soundName ?? UUID().uuidString + ".aac"
                let to = self.soundName == nil ? base : "next-" + base
                self.keeper = SoundKeeper(SoundKeeper.url(to), format: format)
                if self.keeper != nil { self.soundName = base }
            }
            self.before = self.recorded
            if self.keepsSound {
                let base = self.soundName ?? UUID().uuidString + ".aac"
                self.keeper = SoundKeeper(SoundKeeper.url(self.soundName == nil ? base : "next-" + base), format: format)
                if self.keeper != nil { self.soundName = base }
            }
            self.before = self.recorded
            if !self.tapInstalled {
                input.installSendableTap(bufferSize: 2048, format: format) { [weak self] buffer, _ in
                    guard let self else { return }
                    self.keeper?.write(buffer)
                    if let feed = self.feed, let c = self.converter, let t = self.target {
                        if let out = SpeechStream.convert(buffer, with: c, to: t) { feed.yield(AnalyzerInput(buffer: out)) }
                    } else {
                        self.sink?.append(buffer)
                    }
                }
                self.tapInstalled = true
            }
            self.engine.prepare()
            do { try self.engine.start() } catch {
                self.errorText = MicCheck.text(MicCheck.diagnose())
                self.endTranscriber(); self.endSound()
                return
            }
            self.running = true; self.startedAt = Date()
            // A call coming in takes the microphone: stop cleanly and keep what was heard.
            self.watch = MicCheck.watchInterruptions { [weak self] in
                guard let self, self.running else { return }
                self.stop()
                self.errorText = "A call came in, so listening stopped. Everything heard before it is kept."
            }
            if self.bgStop == nil {
                self.bgStop = NotificationCenter.default.addObserver(forName: MicCheck.stopAll, object: nil, queue: .main) { [weak self] _ in
                    MainActor.assumeIsolated { guard let self, self.running else { return }; self.stop() }
                }
            }
            if !longForm { self.newSegment() }
        }
    }

    /// Apple's long-form live transcriber: every word kept through pauses, the words updating as you speak. false when
    /// this phone or language can't run it (the caller uses the older recogniser).
    private func startTranscriber(from input: AVAudioFormat) async -> Bool {
        guard SpeechTranscriber.isAvailable, let lang = await SpeechTranscriber.supportedLocale(equivalentTo: locale) else { return false }
        let t = SpeechTranscriber(locale: lang, transcriptionOptions: [], reportingOptions: [.volatileResults], attributeOptions: [])
        do {
            if let req = try await AssetInventory.assetInstallationRequest(supporting: [t]) { try await req.downloadAndInstall() }
        } catch { return false }
        guard let fmt = await SpeechAnalyzer.bestAvailableAudioFormat(compatibleWith: [t]),
              let conv = AVAudioConverter(from: input, to: fmt) else { return false }
        let a = SpeechAnalyzer(modules: [t])
        let (stream, cont) = AsyncStream<AnalyzerInput>.makeStream()
        // The words people use with Tenzy, so they're heard right in any accent ("PDF", "Excel", "WhatsApp", "receipt"…).
        let context = AnalysisContext()
        context.contextualStrings[.general] = SpeechStream.vocabulary
        try? await a.setContext(context)
        do { try await a.start(inputSequence: stream) } catch { cont.finish(); return false }
        analyzer = a; feed = cont; converter = conv; target = fmt; onDevice = true
        generation += 1
        let gen = generation
        reader = Task { [weak self] in
            do {
                for try await r in t.results {
                    let text = String(r.text.characters)
                    let final = r.isFinal
                    await MainActor.run {
                        guard let self, self.generation == gen else { return }
                        // The words so far are replaced as the transcriber firms them up.
                        if final { self.exactStart = self.before + max(0, r.range.start.seconds); self.said.finished(text) } else if !self.closing { self.live = text }
                    }
                }
            } catch {}
            await MainActor.run { guard let self, self.generation == gen, self.closing else { return }; self.endClosing() }
        }
        return true
    }

    private func endSound() {
        guard let k = keeper else { return }
        keeper = nil; k.close()
        if let base = soundName { SoundKeeper.add(k.url, to: SoundKeeper.url(base)) }
    }
    private func endTranscriber() {
        feed?.finish(); feed = nil; converter = nil; target = nil
        if let a = analyzer { Task { try? await a.finalizeAndFinishThroughEndOfInput() } }
        analyzer = nil
    }
    /// No more late words: whatever is still open is closed, and a stop after it finds nothing to wait for.
    private func endClosing() {
        closeTimer?.cancel(); closeTimer = nil
        guard closing else { return }
        generation += 1; segment += 1
        reader?.cancel(); reader = nil; task?.cancel(); task = nil; request = nil
        said.closed(); closing = false
    }

    /// The app's own words and the names of things people ask it to do, given to the transcriber as likely words.
    static let vocabulary = ["Tenzy", "PDF", "PDFs", "Excel", "spreadsheet", "CSV", "WhatsApp", "iMessage", "Instagram", "TikTok",
        "Reels", "YouTube Shorts", "Gmail", "Outlook", "iCloud", "Google Drive", "Dropbox", "receipt", "receipts", "invoice", "invoices",
        "screenshot", "screenshots", "watermark", "passport photo", "QR code", "Wi-Fi", "ringtone", "GIF", "HEIC", "JPEG", "PNG",
        "MP3", "M4A", "MOV", "MP4", "megabytes", "MB", "KB", "collage", "sticker", "meme", "cut-out", "remove background",
        "transcribe", "translate", "summarize", "summarise", "to-do list", "reminder", "reminders", "calendar", "contacts", "vCard",
        "business card", "mileage", "expense sheet", "every morning", "every evening", "every Monday", "last 24 hours", "today's date",
        "email address", "phone number", "shrink", "compress", "redact", "blur faces", "strip location", "metadata", "autorun", "helper"]

    /// A mic buffer in the transcriber's format.
    nonisolated static func convert(_ b: AVAudioPCMBuffer, with c: AVAudioConverter, to f: AVAudioFormat) -> AVAudioPCMBuffer? {
        let cap = AVAudioFrameCount(Double(b.frameLength) * f.sampleRate / max(b.format.sampleRate, 1) + 1024)
        guard let out = AVAudioPCMBuffer(pcmFormat: f, frameCapacity: cap) else { return nil }
        var given = false
        var err: NSError?
        c.convert(to: out, error: &err) { _, status in
            if given { status.pointee = .noDataNow; return nil }
            given = true; status.pointee = .haveData; return b
        }
        return err == nil && out.frameLength > 0 ? out : nil
    }

    private func newSegment() {
        guard let recognizer else { return }
        task?.cancel()
        segment += 1
        let mine = segment
        let req = SFSpeechAudioBufferRecognitionRequest()
        req.shouldReportPartialResults = true
        req.addsPunctuation = true
        if recognizer.supportsOnDeviceRecognition { req.requiresOnDeviceRecognition = true }
        request = req
        task = recognizer.recognitionTask(with: req) { [weak self] result, error in
            let text = result?.bestTranscription.formattedString
            let final = result?.isFinal ?? false
            let failed = error != nil
            Task { @MainActor in
                // A reply from a request that has since been replaced (its cancel arrives as an error) is ignored —
                // it used to cancel the new request in turn, and the whole stretch after it was lost.
                guard let self, mine == self.segment else { return }
                if self.closing { if let text, final { self.said.finished(text) }; if final || failed { self.endClosing() }; return }
                if let text, !text.isEmpty { self.live = text }
                // A segment ends on a natural pause (final) or an error: keep what we have and roll a fresh one.
                if final || failed { self.commitLive(); if self.running { self.newSegment() } }
            }
        }
        rollTimer?.cancel()
        rollTimer = Task { [weak self] in
            try? await Task.sleep(for: .seconds(50))
            guard let self, !Task.isCancelled, self.running, mine == self.segment else { return }
            self.request?.endAudio()   // the task delivers a final result, then a fresh segment starts
            // Nothing written so far means this one hands over its words at the end: that is waited for, or 50 seconds of talk are lost.
            for _ in 0..<(self.live.isEmpty ? 30 : 4) {
                try? await Task.sleep(for: .milliseconds(100))
                guard !Task.isCancelled, mine == self.segment else { return }
            }
            if self.running { self.commitLive(); self.newSegment() }
        }
    }

    private func commitLive() { said.commit() }

    func stop(keepText: Bool = true) {
        if let watch { NotificationCenter.default.removeObserver(watch) }; watch = nil
        if let bgStop { NotificationCenter.default.removeObserver(bgStop) }; bgStop = nil
        rollTimer?.cancel(); rollTimer = nil
        let was = running, owed = was && keepText && (reader != nil || task != nil)
        if !owed, !closing { generation += 1; segment += 1; reader?.cancel(); reader = nil; task?.cancel(); task = nil }
        endTranscriber()
        request?.endAudio(); request = nil
        if engine.isRunning { engine.stop() }
        if tapInstalled { engine.inputNode.removeTap(onBus: 0); tapInstalled = false }
        endSound()
        running = false
        recorded = RecordingClock.seconds(since: startedAt, before: recorded, now: Date()); startedAt = nil
        if owed {
            // What was on screen is kept at once, and gives way to the recogniser's own last words when they come.
            said.stop(); closing = true
            closeTimer = Task { [weak self] in try? await Task.sleep(for: .seconds(Self.lateWords)); if !Task.isCancelled { self?.endClosing() } }
        } else if !closing { commitLive() }
        if !keepText { committed = [] }
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    /// Stops, and comes back when the last words are in (a few seconds at most): for a page that takes the words right after Stop.
    func finish() async { stop(); while closing { try? await Task.sleep(for: .milliseconds(60)) } }

    /// Stops for good, the words as they are: they have just been used.
    func stopNow() { stop(); endClosing() }

    func clear() { endClosing(); committed = []; live = ""; recorded = 0; times = SpokenTimes(); soundName = nil; if running { startedAt = Date() } }
}

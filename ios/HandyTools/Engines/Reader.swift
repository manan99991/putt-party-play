import Foundation
import AVFoundation
import PDFKit
import UIKit

/// The phone's installed voices, read once per launch. 4 Dec: listing them is slow (seconds on a first call), and the
/// reader asked for the list again for every sentence on the main thread, so turning an article into audio froze the
/// app for 30 s (ResultPageTests, listen-later). The list is read the first time a voice is needed and kept.
/// Not read at launch: 4 Dec, warming it while the app started left the trailer narrator silent (TrailerTests), and
/// an empty list (speech not ready yet) is never kept, so a later call asks again.
enum VoiceList {
    private static let lock = NSLock()
    private static var cached: [AVSpeechSynthesisVoice]?
    static var all: [AVSpeechSynthesisVoice] {
        lock.lock(); defer { lock.unlock() }
        if let c = cached { return c }
        let v = AVSpeechSynthesisVoice.speechVoices()
        if !v.isEmpty { cached = v }
        return v
    }
    /// The list only if it has already loaded — never waits. The first load can take many seconds and
    /// holds the lock, so the main thread must use this, never `all` (froze read-aloud on 8 Dec).
    static var loadedOnly: [AVSpeechSynthesisVoice]? {
        guard lock.try() else { return nil }
        defer { lock.unlock() }
        return cached
    }
    /// Starts loading the list in the background, so a later `loadedOnly` finds it.
    static func warm() { Task.detached(priority: .userInitiated) { _ = VoiceList.all } }
}

/// Sentence-by-sentence reader: plays a document aloud with the current sentence exposed for
/// highlighting, skips, speed/voice control, and can render the whole thing to an audio file.
@MainActor final class Reader: NSObject, ObservableObject, AVSpeechSynthesizerDelegate {
    @Published var sentences: [String] = []
    @Published var index = 0
    @Published var playing = false
    @Published var rate: Float = AVSpeechUtteranceDefaultSpeechRate { didSet { if playing { restartCurrent() } } }
    @Published var voiceID: String? = nil { didSet { if playing { restartCurrent() } } }
    @Published var exporting = false
    /// The word being said, in the current sentence.
    @Published var word: NSRange?

    private let synth = AVSpeechSynthesizer()
    override init() { super.init(); synth.delegate = self }

    var progress: Double { sentences.isEmpty ? 0 : Double(index) / Double(sentences.count) }
    var remainingMinutes: Int {
        let words = sentences.dropFirst(index).reduce(0) { $0 + $1.split(separator: " ").count }
        let wpm = 160.0 * Double(rate / AVSpeechUtteranceDefaultSpeechRate)
        return Int((Double(words) / max(60, wpm)).rounded(.up))
    }

    /// The language used for the WHOLE document's voice — decided once here, never per sentence.
    /// (Guessing per sentence made the voice flip languages on short lines like an address or a
    /// phone number, which a page of listings is full of.)
    private(set) var documentLanguage = Locale.preferredLanguages.first ?? "en-US"

    func load(_ text: String) {
        stop()
        sentences = TextTools.sentences(text).flatMap { Self.split(longSentence: $0) }
        index = 0
        documentLanguage = NLLanguageGuess.documentLanguage(text)
        documentVoice = nil
        // The phone's voice list is slow to load the first time (seconds on some devices). Load it in the
        // background now so pressing Play or making audio never freezes the screen while it loads.
        Task.detached(priority: .userInitiated) { _ = VoiceList.all }
    }

    /// Picks the document's voice off the main thread, so the first lookup of the phone's voices can't freeze the screen.
    private func prepareVoice() async {
        guard voiceID == nil, documentVoice == nil else { return }
        let lang = documentLanguage
        // The voice list can be slow to answer; after 15 s the phone's default voice for the language is used instead.
        let t0 = Date()
        // Deadline (NeverFreeze.swift) returns on time even if the list never answers; a task group would wait (8 Dec).
        let id = (await Deadline.run(15) { Reader.bestVoice(forLanguage: lang)?.identifier }) ?? nil
        print("DIAG| read-aloud voice: \(id ?? "default") in \(Int(Date().timeIntervalSince(t0)))s")
        if documentVoice == nil, let id { documentVoice = AVSpeechSynthesisVoice(identifier: id) }
    }
    /// The voice for the whole document, chosen once — not once per sentence.
    private var documentVoice: AVSpeechSynthesisVoice?

    /// Keep utterances under ~300 chars so the highlight moves and the engine never chokes.
    static func split(longSentence s: String, max: Int = 300) -> [String] {
        guard s.count > max else { return [s] }
        var out: [String] = [], cur = ""
        for part in s.split(separator: ",", omittingEmptySubsequences: false) {
            let p = String(part)
            if cur.count + p.count > max, !cur.isEmpty { out.append(cur.trimmingCharacters(in: .whitespaces)); cur = "" }
            cur += (cur.isEmpty ? "" : ",") + p
        }
        if !cur.isEmpty { out.append(cur.trimmingCharacters(in: .whitespaces)) }
        return out
    }

    func play(from i: Int? = nil) {
        guard !sentences.isEmpty else { return }
        if let i { index = max(0, min(sentences.count - 1, i)) }
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio, options: [])
        try? AVAudioSession.sharedInstance().setActive(true)
        playing = true
        Task { @MainActor in await self.prepareVoice(); self.speakCurrent() }
    }
    func pause() { synth.stopSpeaking(at: .word); playing = false }
    func stop() { synth.stopSpeaking(at: .immediate); playing = false }
    func next() { guard index + 1 < sentences.count else { return }; index += 1; if playing { restartCurrent() } }
    func previous() { index = max(0, index - 1); if playing { restartCurrent() } }

    private func restartCurrent() { synth.stopSpeaking(at: .immediate); speakCurrent() }
    private func speakCurrent() {
        guard playing, index < sentences.count else { playing = false; return }
        word = nil
        synth.speak(utterance(sentences[index]))
    }
    private func utterance(_ s: String) -> AVSpeechUtterance {
        let u = AVSpeechUtterance(string: s)
        u.rate = rate
        // A hand-picked voice wins; otherwise the best natural voice for the ONE document language.
        if let id = voiceID, let v = AVSpeechSynthesisVoice(identifier: id) { u.voice = v }
        else {
            // Never look the voice list up here: this runs on the main thread, and a slow list froze the app.
            // Use it only if it has already loaded; otherwise the phone's default voice speaks.
            if documentVoice == nil, let list = VoiceList.loadedOnly { documentVoice = Reader.bestVoice(forLanguage: documentLanguage, in: list) }
            u.voice = documentVoice   // nil = the phone default voice; no lookup that could stall
        }
        return u
    }

    /// The most natural installed voice for a language: enhanced/premium first (what people mean by
    /// "not robotic"), preferring the device's own region, and only falling back to the system
    /// default voice (Samantha etc.) — never a novelty voice like "Bubbles" — if none are downloaded.
    nonisolated static func bestVoice(forLanguage lang: String) -> AVSpeechSynthesisVoice? {
        bestVoice(forLanguage: lang, in: VoiceList.all)
    }
    /// For the main thread: the best voice if the list has loaded, else nil (the phone default) — never waits.
    static func quickVoice(forLanguage lang: String) -> AVSpeechSynthesisVoice? {
        guard let list = VoiceList.loadedOnly else { VoiceList.warm(); return nil }
        return bestVoice(forLanguage: lang, in: list)
    }
    nonisolated static func bestVoice(forLanguage lang: String, in all: [AVSpeechSynthesisVoice]) -> AVSpeechSynthesisVoice? {
        let base = String(lang.prefix(2))
        let region = Locale.current.region?.identifier
        let candidates = all.filter { $0.language.hasPrefix(base) }
        let natural = candidates
            .filter { $0.quality == .enhanced || $0.quality == .premium }
            .sorted { a, b in
                if a.quality.rawValue != b.quality.rawValue { return a.quality.rawValue > b.quality.rawValue }
                let ar = region.map { a.language.hasSuffix($0) } ?? false
                let br = region.map { b.language.hasSuffix($0) } ?? false
                if ar != br { return ar }
                return a.name < b.name
            }
        if let best = natural.first { return best }
        return AVSpeechSynthesisVoice(language: region.map { "\(base)-\($0)" } ?? lang) ?? AVSpeechSynthesisVoice(language: base)
    }

    /// True when at least one natural (enhanced/premium) voice is installed for the device language —
    /// so the UI can nudge the user to download one when everything on the phone is still robotic.
    static var hasNaturalVoice: Bool {
        let base = String((Locale.preferredLanguages.first ?? "en").prefix(2))
        // Still loading: don't nag about downloads yet, and never wait for the list on the main thread.
        guard let list = VoiceList.loadedOnly else { return true }
        return list.contains {
            $0.language.hasPrefix(base) && ($0.quality == .enhanced || $0.quality == .premium)
        }
    }

    nonisolated func speechSynthesizer(_ s: AVSpeechSynthesizer, willSpeakRangeOfSpeechString r: NSRange, utterance u: AVSpeechUtterance) {
        let said = u.speechString
        Task { @MainActor in if self.playing, self.sentences.indices.contains(self.index), self.sentences[self.index] == said { self.word = r } }
    }
    nonisolated func speechSynthesizer(_ s: AVSpeechSynthesizer, didFinish u: AVSpeechUtterance) {
        Task { @MainActor in
            guard self.playing else { return }
            if self.index + 1 < self.sentences.count { self.index += 1; self.speakCurrent() } else { self.playing = false }
        }
    }

    /// Voices for the picker: enhanced/premium first, then by language name.
    static func voices(for language: String?) -> [AVSpeechSynthesisVoice] {
        VoiceList.all
            .filter { language == nil || $0.language.hasPrefix(language!) }
            .sorted { a, b in a.quality.rawValue != b.quality.rawValue ? a.quality.rawValue > b.quality.rawValue : a.name < b.name }
    }

    // MARK: export

    /// One sentence being spoken into memory: kept only when it's whole, so a second try never leaves half of the first in the file.
    private final class Take: @unchecked Sendable {
        private let lock = NSLock(); private var bufs: [AVAudioPCMBuffer] = [], ended: Bool?, beat = Date(), done: ((Bool) -> Void)?
        func start(_ f: @escaping (Bool) -> Void) { lock.lock(); done = f; beat = Date(); lock.unlock() }
        func end(_ ok: Bool) { lock.lock(); let f = ended == nil ? done : nil; if ended == nil { ended = ok }; done = nil; lock.unlock(); f?(ok) }
        func add(_ b: AVAudioPCMBuffer) {
            guard let c = AVAudioPCMBuffer(pcmFormat: b.format, frameCapacity: b.frameLength) else { return end(false) }
            c.frameLength = b.frameLength
            let from = UnsafeMutableAudioBufferListPointer(b.mutableAudioBufferList), to = UnsafeMutableAudioBufferListPointer(c.mutableAudioBufferList)
            for i in 0..<min(from.count, to.count) { if let x = from[i].mData, let y = to[i].mData { memcpy(y, x, Int(min(from[i].mDataByteSize, to[i].mDataByteSize))) } }
            lock.lock(); if ended == nil { bufs.append(c); beat = Date() }; lock.unlock()
        }
        /// All of it, though the voice never said so: as much sound as the words need, and it ends in silence, not in the middle of a word.
        private func rested(_ letters: Int) -> Bool {
            guard let b = bufs.last, Double(bufs.reduce(0) { $0 + Double($1.frameLength) / max(1, $1.format.sampleRate) }) > Double(letters) * 0.045 else { return false }
            let n = Int(b.frameLength), from = max(0, n - Int(b.format.sampleRate * 0.03)); var top: Float = 0
            if let f = b.floatChannelData { for i in from..<n { top = max(top, abs(f[0][i])) } } else if let f = b.int16ChannelData { for i in from..<n { top = max(top, abs(Float(f[0][i]) / 32_768)) } } else { return false }
            return top < 0.02
        }
        /// Ends it when nothing has come for `still` seconds, or for a quarter of that when everything is there.
        func watch(_ still: Double, letters: Int) {
            DispatchQueue.global(qos: .userInitiated).asyncAfter(deadline: .now() + min(0.5, still / 8)) {
                self.lock.lock(); let over = self.ended != nil, quiet = Date().timeIntervalSince(self.beat), all = !over && quiet > still / 4 && self.rested(letters); self.lock.unlock()
                if over { return }; if all { self.end(true) } else if quiet > still { self.end(false) } else { self.watch(still, letters: letters) }
            }
        }
        var sound: [AVAudioPCMBuffer] { lock.lock(); defer { lock.unlock() }; return bufs }
        var seconds: Double { sound.reduce(0) { $0 + Double($1.frameLength) / max(1, $1.format.sampleRate) } }
    }
    private final class WriteSink: @unchecked Sendable { var file: AVAudioFile?; let url: URL; init(url: URL) { self.url = url } }
    /// Tests only: this many of the next tries get no answer from the voice.
    nonisolated(unsafe) static var silentTries = 0

    /// Render all sentences to an .m4a (runs off the live synthesizer so playback isn't interrupted). All of them, or nil: when the voice stopped
    /// answering, the part made so far was handed over as if it were everything (24 Dec: 249 sentences came back as 7 seconds).
    func exportAudio() async -> URL? {
        guard !sentences.isEmpty else { return nil }
        exporting = true; defer { exporting = false }
        await prepareVoice()
        let sink = WriteSink(url: VideoEngine.tempURL("caf"))
        var writer = AVSpeechSynthesizer(), fresh = false, spoken = 0
        let t0 = Date()
        for s in sentences {
            var ok = !s.unicodeScalars.contains { $0.properties.isAlphabetic || $0.properties.numericType != nil }     // "* * *" has nothing to say
            for go in 0..<3 where !ok {
                if Task.isCancelled { break }
                if fresh || go > 0 { writer = AVSpeechSynthesizer(); fresh = true }      // one that has gone quiet doesn't come back
                let take = Take(), u = utterance(s), deaf = Reader.silentTries > 0, now = writer; if deaf { Reader.silentTries -= 1 }
                let whole: Bool = await withCheckedContinuation { cont in  // waits: until nothing has come for 12 seconds
                    take.start { cont.resume(returning: $0) }
                    if !deaf { now.write(u) { b in if let pcm = b as? AVAudioPCMBuffer { if pcm.frameLength == 0 { take.end(true) } else { take.add(pcm) } } } }
                    take.watch(12 * Deadline.scale, letters: s.count)
                }
                ok = whole; if !ok { print("DIAG| read-aloud sentence \(spoken + 1), try \(go + 1): quiet after \(String(format: "%.1f", take.seconds)) s of sound for \(s.count) letters") }
                guard ok else { continue }
                for b in take.sound {
                    if sink.file == nil { sink.file = try? AVAudioFile(forWriting: sink.url, settings: b.format.settings, commonFormat: b.format.commonFormat, interleaved: b.format.isInterleaved) }
                    do { guard let f = sink.file else { ok = false; break }; try f.write(from: b) } catch { ok = false; break }
                }
                if !ok { break }
            }
            if !ok || Task.isCancelled { break }
            spoken += 1
        }
        let seconds = sink.file.map { Double($0.length) / max(1, $0.fileFormat.sampleRate) } ?? 0
        sink.file = nil
        print("DIAG| read-aloud speech: \(spoken)/\(sentences.count) sentences, \(Int(seconds))s of audio in \(Int(Date().timeIntervalSince(t0)))s")
        guard spoken == sentences.count else { try? FileManager.default.removeItem(at: sink.url); return nil }
        guard FileManager.default.fileExists(atPath: sink.url.path) else { return nil }
        // The smaller .m4a is nicer to share, but if the phone's converter stalls the .caf is kept: it plays everywhere.
        let t1 = Date()
        let m4a = (await Deadline.run(20 + seconds / 10) { await VideoEngine.extractAudio(sink.url) }) ?? nil
        print("DIAG| read-aloud m4a: \(m4a == nil ? "kept caf" : "ok") in \(Int(Date().timeIntervalSince(t1)))s")
        return m4a ?? sink.url
    }
}

/// Pulls readable text out of what people actually want read: pasted text, a PDF, a photo, a web page.
enum ReadSource {
    static func fromPDF(_ url: URL) -> String {
        let access = url.startAccessingSecurityScopedResource(); defer { if access { url.stopAccessingSecurityScopedResource() } }
        // Every page, typed or scanned: scans stopped at 30 pages, and scanned pages among typed ones were left out (24 Dec).
        guard let data = try? Data(contentsOf: url) else { return "" }
        return cleanup(DocEngine.pdfText(data))
    }

    static func fromWeb(_ url: URL) async -> String {
        var req = URLRequest(url: url, timeoutInterval: 20); req.setValue("Mozilla/5.0 (iPhone) Tenzy ReadAloud", forHTTPHeaderField: "User-Agent")
        let ask = req
        guard let (data, _) = await Deadline.wait(for: .network, 25, { try? await URLSession.shared.data(for: ask) }) ?? nil, let html = String(data: data, encoding: .utf8) ?? String(data: data, encoding: .isoLatin1) else { return "" }
        return extract(html: html)
    }

    /// Readability-lite: drop scripts/styles/nav, keep headings and paragraphs, decode entities.
    static func extract(html: String) -> String {
        var h = html
        for tag in ["script", "style", "nav", "footer", "header", "aside", "noscript", "svg", "form"] {
            h = h.replacingOccurrences(of: "(?is)<\(tag)\\b[^>]*>.*?</\(tag)>", with: " ", options: .regularExpression)
        }
        h = h.replacingOccurrences(of: "(?is)<!--.*?-->", with: " ", options: .regularExpression)
        var blocks: [String] = []
        if let re = try? NSRegularExpression(pattern: "(?is)<(h1|h2|h3|p|li|blockquote)\\b[^>]*>(.*?)</\\1>") {
            for m in re.matches(in: h, range: NSRange(h.startIndex..., in: h)) {
                guard let r = Range(m.range(at: 2), in: h) else { continue }
                let t = strip(String(h[r]))
                if t.count > 25 || (t.count > 8 && String(h[Range(m.range(at: 1), in: h)!]).hasPrefix("h")) { blocks.append(t) }
            }
        }
        if blocks.joined().count < 200 { return cleanup(strip(h)) }
        return cleanup(blocks.joined(separator: "\n\n"))
    }

    static func strip(_ s: String) -> String {
        var t = s.replacingOccurrences(of: "(?i)<br\\s*/?>", with: "\n", options: .regularExpression)
        t = t.replacingOccurrences(of: "<[^>]+>", with: " ", options: .regularExpression)
        let entities = ["&amp;": "&", "&lt;": "<", "&gt;": ">", "&quot;": "\"", "&#39;": "'", "&apos;": "'", "&nbsp;": " ", "&mdash;": "—", "&ndash;": "–", "&hellip;": "…", "&rsquo;": "’", "&lsquo;": "‘", "&rdquo;": "”", "&ldquo;": "“"]
        for (k, v) in entities { t = t.replacingOccurrences(of: k, with: v) }
        t = t.replacingOccurrences(of: "&#(\\d+);", with: "", options: .regularExpression)
        return cleanup(t)
    }

    static func cleanup(_ s: String) -> String {
        s.replacingOccurrences(of: "[ \\t]+", with: " ", options: .regularExpression)
         .replacingOccurrences(of: " ?\\n ?", with: "\n", options: .regularExpression)
         .replacingOccurrences(of: "\\n{3,}", with: "\n\n", options: .regularExpression)
         .trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

import NaturalLanguage
enum NLLanguageGuess {
    static func language(of s: String) -> String? {
        let r = NLLanguageRecognizer(); r.processString(String(s.prefix(400)))
        guard let l = r.dominantLanguage, l != .undetermined else { return nil }
        return l.rawValue
    }

    /// One stable language for a whole document. Samples a big chunk (not one line), and when the
    /// guess is weak — short, numeric or address-like text, which fools the detector — trusts the
    /// device's own language instead of switching to a foreign voice. Keeps the device's region
    /// when the base language matches (en-US rather than a bare "en").
    static func documentLanguage(_ text: String) -> String {
        let device = Locale.preferredLanguages.first ?? "en-US"
        let r = NLLanguageRecognizer(); r.processString(String(text.prefix(2000)))
        guard let l = r.dominantLanguage, l != .undetermined else { return device }
        let confidence = r.languageHypotheses(withMaximum: 1)[l] ?? 0
        if confidence < 0.65 { return device }
        if device.hasPrefix(l.rawValue) { return device }
        return l.rawValue
    }
}

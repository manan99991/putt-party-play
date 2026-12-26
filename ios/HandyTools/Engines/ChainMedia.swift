import UIKit
import SwiftUI
import AVFoundation
import Speech
import CoreImage
@preconcurrency import Translation
#if canImport(SwiftOGG)
import SwiftOGG   // libopus/libogg: decodes WhatsApp/Telegram Ogg-Opus voice notes, which AVFoundation can't demux
#endif

/// The steps of Build your own that need the phone's speech engine, a voice, the translator, the writing model or the
/// video encoder. App only: the share sheet has a small stand-in (see ShareExtension/EngineShims.swift).
///
/// Every one of them checks what this phone can do first. A phone that can't run a step gets a plain sentence saying
/// so; the step is greyed out in the builder and every other step keeps working.
enum ChainMedia {
    /// Speech is only ever recognised on the phone. A phone (or language) without on-device recognition can't use
    /// these steps, because Tenzy never sends a recording away.
    static let canTranscribe: Bool = SpeechTranscriber.isAvailable || (SFSpeechRecognizer(locale: Locale.current) ?? SFSpeechRecognizer())?.supportsOnDeviceRecognition == true

    static func unavailable(_ b: Block) -> String? {
        switch b {
        case .speechText, .videoCaptions:
            return canTranscribe ? nil : "It can't turn speech into text by itself in this phone's language, and Tenzy never sends a recording away to do it."
        case .rewrite:
            return AIEngine.isAvailable ? nil : "Rewriting needs the writing model that newer phones carry, with Apple Intelligence turned on in Settings."
        default:
            return nil
        }
    }

    static func apply(_ step: ChainStep, to input: ChainPayload, dryRun: Bool) async -> ChainExtras.Outcome? {
        let b = step.block
        switch (b, input) {
        case (.speechText, .file(let d, let ext)):
            let url = VideoEngine.tempURL(ext.isEmpty ? "m4a" : ext.lowercased())
            guard (try? d.write(to: url)) != nil else { return .failure(.failed(b)) }
            defer { try? FileManager.default.removeItem(at: url) }
            // "auto"/unset = the phone's own language (the smart default); a chosen language transcribes in it.
            let lang = step.settings["lang"] ?? "auto"
            let auto = lang == "auto" || lang.isEmpty
            let locale = auto ? Locale.current : Locale(identifier: lang)
            switch await Transcriber.listen(to: url, locale: locale, detect: auto) {
            case .failure(let p): return .failure(.invalid(p.words(for: b)))
            case .success(let heard):
                var text = heard.text.trimmingCharacters(in: .whitespacesAndNewlines)
                if !text.isEmpty, !heard.cantDo.isEmpty {
                    text += "\n\n(" + "This phone can't write out \(heard.cantDo.joined(separator: ", ")) on the device, so those parts may be missing or spelled as English." + ")"
                }
                hear(text)
                return text.isEmpty ? .failure(.invalid(LF("%@ didn't hear any words in that recording.", L(b.title)))) : .success(.text(text))
            }

        case (.readAloud, .text(let t)):
            // All of it, or a plain word that it's too much: it used to stop at 20,000 letters without saying so.
            let words = t.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !words.isEmpty else { return .failure(.nothingFound(b)) }
            guard words.count <= 300_000 else { return .failure(.invalid("That's too long to read aloud in one go. Pick fewer pages and try again.")) }
            guard let url = await speak(words, rate: ttsRate(step.settings["speed"]), voice: step.settings["voice"]), let d = try? Data(contentsOf: url), !d.isEmpty else {
                return .failure(.invalid("Read it aloud couldn't make the audio on this phone. Check that a voice is installed in Settings, under Accessibility, Spoken Content."))
            }
            return .success(.file(d, ext: url.pathExtension.isEmpty ? "m4a" : url.pathExtension.lowercased()))

        case (.translate, .text(let t)):
            let words = t.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !words.isEmpty else { return .failure(.nothingFound(b)) }
            let to = ChainText.languageCode(step.settings["to"])
            let from = NLLanguageGuess.language(of: words)
            if let from, from.hasPrefix(to) { return .success(.text(words)) }      // already in that language
            guard let out = await TranslateBridge.run(words, from: from, to: to), !out.isEmpty else {
                return .failure(.invalid(LF("Translate couldn't finish. Keep Tenzy open, and if the phone asks to download %@, allow it once. After that it works with no connection.", L(ChainText.languageName(to)))))
            }
            return .success(.text(out))

        case (.rewrite, .text(let t)):
            let words = t.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !words.isEmpty else { return .failure(.nothingFound(b)) }
            let ask = ChainText.rewriteAsk(ChainText.rewriteStyle(step.settings["style"]))
            // The model reads a page or so at a time, so a long text goes to it in pieces and comes back whole. It used to be cut at 6,000 letters.
            var done: [String] = []
            for piece in pieces(words, limit: 5_000) {
                guard let out = try? await AIEngine.run(instructions: ask, prompt: piece).trimmingCharacters(in: .whitespacesAndNewlines), !out.isEmpty else { return .failure(.failed(b)) }
                done.append(out)
            }
            return .success(.text(done.joined(separator: "\n\n")))

        case (.videoTrim, .video(let url)):
            let length = await VideoEngine.duration(url)
            // The part you picked on the run screen, else the tool's default (first/last N seconds).
            let picked = Double(step.settings["start"] ?? "").flatMap { s in Double(step.settings["end"] ?? "").map { (start: max(0, s), end: min(length, $0)) } }
            let keep = picked ?? ChainText.trimWindow(side: step.settings["side"], secs: step.settings["secs"], duration: length)
            guard keep.end > keep.start, let out = await VideoEngine.trim(url, start: keep.start, end: keep.end) else { return .failure(.failed(b)) }
            return .success(.video(out))

        case (.videoGif, .video(let url)):
            // The first six seconds. Put "Keep the start or the end" before this step to pick another part.
            let length = await VideoEngine.duration(url)
            let look = ChainText.videoGifLook(step.settings["look"])
            guard let gif = await tenzyGIFFromVideo(url: url, start: 0, duration: min(max(length, 0.2), ChainText.videoGifSecs(step.settings)), fps: look.fps, speed: look.speed, maxDim: look.dim),
                  let d = try? Data(contentsOf: gif) else { return .failure(.failed(b)) }
            return .success(.file(d, ext: "gif"))

        case (.voiceChange, .file(let d, let ext)):
            let url = VideoEngine.tempURL(ext.isEmpty ? "m4a" : ext.lowercased())
            guard (try? d.write(to: url)) != nil else { return .failure(.failed(b)) }
            defer { try? FileManager.default.removeItem(at: url) }
            // Character voices (robot/alien/monster) pitch-shift without changing tempo via offline DSP; the classic
            // chipmunk/deep/giant/helium stay on the simple varispeed path. DSP falls back to varispeed on any failure.
            let voiceID = step.settings["voice"]
            guard let src = await voiceSource(url) else {
                return .failure(.invalid("That file has no sound Tenzy can read. Try another recording, or a video with sound."))
            }
            let wav = (voiceID.flatMap { id in characters[id].flatMap { revoiceDSP(src, $0, voice: id) } })
                ?? revoice(src, rate: ChainText.voiceRate(voiceID))
            // Too long to hold at once: made in parts, joined where it's quiet, and kept as an M4A (a WAV of two hours is over 600 MB).
            if wav == nil, seconds(src) >= 1_800 {
                await MainActor.run { RunProgress.shared.begin() }
                let out = await longVoice(src, voice: voiceID) { f in Task { @MainActor in RunProgress.shared.set(f) } }
                await MainActor.run { RunProgress.shared.end() }
                if let out, let d = try? Data(contentsOf: out) { try? FileManager.default.removeItem(at: out); return .success(.file(d, ext: "m4a")) }
            }
            guard let wav else {
                return .failure(.invalid("Change the voice couldn't read that recording. Try another one."))
            }
            return .success(.file(wav, ext: "wav"))

        case (.videoSpeed, .video(let url)):
            guard let out = await respeed(url, rate: ChainText.speedRate(step.settings["speed"])) else { return .failure(.failed(b)) }
            return .success(.video(out))

        case (.videoCelebrate, .video(let url)):
            // The same decorations and words as the Celebrate tool; an empty choice means the next festival coming up.
            let picked = step.settings["theme"] ?? ""
            let theme = picked.isEmpty ? (Celebrate.comingUp().first ?? Celebrate.themes[0]) : (Celebrate.theme(picked) ?? Celebrate.resolve(picked))
            let words = (step.settings["text"] ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            var cap = Celebrate.Caption(text: words.isEmpty ? L(theme.greeting) : words)
            let gen = AVAssetImageGenerator(asset: AVURLAsset(url: url)); gen.appliesPreferredTrackTransform = true; gen.maximumSize = CGSize(width: 640, height: 640)
            cap.center = Celebrate.clearSpot(in: try? await gen.image(at: CMTime(seconds: 1, preferredTimescale: 600)).image)
            guard let out = await Celebrate.export(url, theme: theme, amount: 1, caption: step.settings["words"] == "0" ? nil : cap) else { return .failure(.failed(b)) }
            return .success(.video(out))

        case (.postTo, .video(let url)):
            // The video goes on as it is: the finish is Post it's own card, which makes it ready for the platform
            // (shape, length or story pieces, size) and opens the app — exactly as the Post it tool does.
            guard await VideoFacts.read(url) != nil else { return .failure(.failed(b)) }      // a damaged video isn't "ready to post"
            return .success(.video(url))

        case (.videoLoop, .video(let url)):
            // The liveliest moment of the video, looped in the chosen style (Snap, Stutter, Slingshot, Dramatic zoom…).
            guard let gif = await Boomerang.make(url, style: step.settings["style"]),
                  let d = try? Data(contentsOf: gif) else { return .failure(.failed(b)) }
            return .success(.file(d, ext: "gif"))

        case (.videoRotate, .video(let url)):
            let turn = ChainText.turnDegrees(step.settings["turn"])
            let side: CGImagePropertyOrientation = turn == 270 ? .left : turn == 180 ? .down : .right
            let turned = await reframe(url, size: { turn == 180 ? $0 : CGSize(width: $0.height, height: $0.width) }, change: { frame, _ in
                let t = frame.oriented(side)
                return t.transformed(by: CGAffineTransform(translationX: -t.extent.minX, y: -t.extent.minY))
            })
            guard let turned else { return .failure(.failed(b)) }
            return .success(.video(turned))

        case (.videoVertical, .video(let url)) where step.settings["fit"] == "blur":
            // The whole picture kept, full width, on a blurred, dimmed copy of itself filling the tall screen.
            let tall = await reframe(url, size: { tallCanvas($0) }, change: { frame, _ in
                let e = frame.extent, canvas = tallCanvas(e.size)
                let moved = frame.transformed(by: CGAffineTransform(translationX: -e.minX, y: -e.minY))
                let cover = max(canvas.width / e.width, canvas.height / e.height), fit = min(canvas.width / e.width, canvas.height / e.height)
                let back = moved.transformed(by: CGAffineTransform(scaleX: cover, y: cover))
                    .transformed(by: CGAffineTransform(translationX: (canvas.width - e.width * cover) / 2, y: (canvas.height - e.height * cover) / 2))
                    .clampedToExtent().applyingGaussianBlur(sigma: 28)
                    .applyingFilter("CIColorControls", parameters: [kCIInputBrightnessKey: -0.12, kCIInputSaturationKey: 1.1])
                    .cropped(to: CGRect(origin: .zero, size: canvas))
                let front = moved.transformed(by: CGAffineTransform(scaleX: fit, y: fit))
                    .transformed(by: CGAffineTransform(translationX: (canvas.width - e.width * fit) / 2, y: (canvas.height - e.height * fit) / 2))
                return front.composited(over: back).cropped(to: CGRect(origin: .zero, size: canvas))
            })
            guard let tall else { return .failure(.failed(b)) }
            return .success(.video(tall))

        case (.videoVertical, .video(let url)):
            let tall = await reframe(url, size: { tallCrop($0).size }, change: { frame, _ in
                let crop = tallCrop(frame.extent.size).offsetBy(dx: frame.extent.minX, dy: frame.extent.minY)
                return frame.cropped(to: crop).transformed(by: CGAffineTransform(translationX: -crop.minX, y: -crop.minY))
            })
            guard let tall else { return .failure(.failed(b)) }
            return .success(.video(tall))

        case (.videoCaptions, .video(let url)):
            guard let sound = await VideoEngine.extractAudio(url) else { return .failure(.invalid("Add captions found no sound in that video.")) }
            defer { try? FileManager.default.removeItem(at: sound) }
            // Captions hear the same way as "Write out what was said": your languages, the surer one per stretch.
            switch await Transcriber.listen(to: sound, detect: true) {
            case .failure(let p): return .failure(.invalid(p.words(for: b)))
            case .success(let heard):
                let lines = ChainText.captionLines(heard.words)
                guard !lines.isEmpty else { return .failure(.invalid("Add captions didn't hear any words in that video.")) }
                let art = CaptionArt(lines: lines)
                let captioned = await reframe(url, size: { $0 }, change: { frame, time in art.draw(over: frame, at: time) })
                guard let captioned else { return .failure(.failed(b)) }
                return .success(.video(captioned))
            }

        default:
            return nil
        }
    }

    /// `text` in pieces of at most `limit` letters, cut between paragraphs, else between sentences; nothing is left out.
    static func pieces(_ text: String, limit: Int) -> [String] {
        guard text.count > limit else { return [text] }
        var out: [String] = [], now = ""
        func add(_ s: String, _ gap: String) { if !now.isEmpty, now.count + s.count + gap.count > limit { out.append(now); now = "" }; now += (now.isEmpty ? "" : gap) + s }
        for p in text.components(separatedBy: "\n\n") where !p.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            if p.count <= limit { add(p, "\n\n"); continue }
            for (i, w) in p.split(separator: " ", omittingEmptySubsequences: false).enumerated() {
                // A new piece starts after a full stop once there's enough in this one.
                if now.count > limit * 3 / 4, let l = now.last, ".!?。！？।".contains(l) { out.append(now); now = "" }
                add(String(w), i == 0 ? "\n\n" : " ")
            }
        }
        if !now.isEmpty { out.append(now) }
        return out
    }

    /// The scam checker's second opinion from the phone's own model, as Message Shield has it: the step said less than the tool (24 Dec). nil when there is
    /// no model or it says nothing useful.
    static func scamOpinion(_ text: String) async -> (verdict: ScamAnalyzer.Verdict, words: String)? {
        // A long one is read piece by piece and the worst answer stands: a scam's link sits at the end as often as at the start (24 Dec).
        var worst: (verdict: ScamAnalyzer.Verdict, words: String)?
        for p in pieces(text, limit: 4_000) {
            if Task.isCancelled { break }
            guard let o = await scamPiece(p) else { continue }
            if o.verdict == .likelyScam { return o }
            if worst == nil || (o.verdict == .suspicious && worst?.verdict != .suspicious) { worst = o }
        }
        return worst
    }
    private static func scamPiece(_ text: String) async -> (verdict: ScamAnalyzer.Verdict, words: String)? {
        guard AIEngine.isAvailable, let reply = try? await AIEngine.run(instructions: ScamVerdictCard.aiInstructions, prompt: "Message received:\n" + text, timeout: 30, permissive: true),
              let v = ScamVerdictCard.readAIVerdict(from: reply) else { return nil }
        return (v, ScamVerdictCard.aiReadable(reply))
    }

    /// What was said in a recording, remembered for the next step: people commit to things in other words than a list does.
    nonisolated(unsafe) private static var heard: Set<Int> = []
    private static let heardLock = NSLock()
    static func hear(_ t: String) { heardLock.lock(); heard.insert(t.hashValue); heardLock.unlock() }
    /// The tasks in something said, found the way Meeting Notes finds them; nil for text that wasn't spoken, or when nothing was found.
    static func spokenTasks(_ t: String) async -> [String]? {
        heardLock.lock(); let was = heard.contains(t.hashValue); heardLock.unlock(); guard was else { return nil }
        let r = await MeetingDigest.onDevice(t) { _, _ in } ?? MeetingDigest.builtIn(t)
        return r.actions.isEmpty ? nil : r.actions.map(\.line)
    }

    /// The speaking rate for "Read it aloud", from the tool's speed option. Normal is the device default.
    static func ttsRate(_ speed: String?) -> Float {
        let d = AVSpeechUtteranceDefaultSpeechRate
        switch speed {
        case "slow": return max(AVSpeechUtteranceMinimumSpeechRate, d * 0.8)
        case "fast": return min(AVSpeechUtteranceMaximumSpeechRate, d * 1.28)
        default: return d
        }
    }

    /// Up to four of this phone's voices for `text`'s language, best quality first: (voice id, its name).
    static func voiceChoices(for text: String) -> [(id: String, name: String)] {
        let lang = NLLanguageGuess.documentLanguage(text)
        let base = String(lang.prefix(2))
        // Called while drawing a page: never wait for the voice list (it froze read-aloud, 8 Dec).
        guard let list = VoiceList.loadedOnly else { VoiceList.warm(); return [] }
        let all = list.filter { $0.language.hasPrefix(base) }
        let local = all.filter { $0.language == lang }
        var seen = Set<String>()
        return (local + all).sorted { $0.quality.rawValue > $1.quality.rawValue }
            .filter { seen.insert($0.name).inserted }
            .prefix(4).map { ($0.identifier, $0.name) }
    }

    @MainActor private static func speak(_ text: String, rate: Float = AVSpeechUtteranceDefaultSpeechRate, voice: String? = nil) async -> URL? {
        let reader = Reader()
        reader.rate = rate
        if let voice, AVSpeechSynthesisVoice(identifier: voice) != nil { reader.voiceID = voice }
        reader.load(text)
        // Never an endless "Working…": if the phone's voice never answers, the step ends with a plain reason after
        // a time that scales with the text (about 0.4 s per word of speech to make, plus a minute's grace).
        let limit = Double(60 + text.split(whereSeparator: \.isWhitespace).count)
        // Deadline (NeverFreeze.swift), not a task group: a task group waits for its stuck child, so this limit never fired (8 Dec).
        return (await Deadline.run(limit) { @MainActor in await reader.exportAudio() }) ?? nil
    }

    /// The recording played faster (higher, like a chipmunk) or slower (deeper), as a .wav file. Longer than half an hour goes through `longVoice`.
    static func revoice(_ url: URL, rate: Double) -> Data? {
        guard rate > 0, seconds(url) < 1_800, let file = SoundFile.open(url) else { return nil }
        let format = file.processingFormat
        let limit = Int(file.length)
        let lanes = max(1, Int(format.channelCount))
        guard limit > 0, let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 65_536) else { return nil }
        var pcm: [UInt8] = []
        pcm.reserveCapacity(limit * 2)
        // Read a piece at a time, so a long recording never sits in memory twice over.
        while pcm.count < limit * 2 {
            guard (try? file.read(into: buffer, frameCount: 65_536)) != nil, buffer.frameLength > 0, let sound = buffer.floatChannelData else { break }
            for i in 0..<Int(buffer.frameLength) {
                var sum: Float = 0
                for c in 0..<lanes { sum += sound[c][i] }
                let v = Int16(max(-1, min(1, sum / Float(lanes))) * 32767)
                pcm.append(UInt8(truncatingIfNeeded: v)); pcm.append(UInt8(truncatingIfNeeded: v >> 8))
            }
        }
        guard !pcm.isEmpty else { return nil }
        return Data(ChainText.wavHeader(sampleRate: Int((format.sampleRate * rate).rounded()), channels: 1, dataBytes: pcm.count)) + Data(pcm)
    }

    /// Voice "characters" that need real DSP — the pitch shifted WITHOUT changing tempo (so the speech stays
    /// intelligible, unlike the varispeed chipmunk/deep), plus a timbre effect. Keyed by the same voice id in settings.
    struct VoiceCharacter {
        let pitchCents: Float
        let distortion: AVAudioUnitDistortionPreset?
        let wet: Float
        var rate: Float = 1                          // speaking speed (1 = as recorded); pitch stays independent
        var reverb: AVAudioUnitReverbPreset? = nil   // the space the voice is in
        var reverbWet: Float = 0
    }
    /// Every voice is a real pitch shift that keeps the words clear, tuned per character: a touch faster for
    /// the small voices, slower and roomier for the big ones, a timbre for the strange ones.
    static let characters: [String: VoiceCharacter] = [
        "chipmunk":   VoiceCharacter(pitchCents: 1100, distortion: nil, wet: 0, rate: 1.18),
        "helium":     VoiceCharacter(pitchCents:  500, distortion: nil, wet: 0, rate: 1.0),
        "deep":       VoiceCharacter(pitchCents: -500, distortion: nil, wet: 0, rate: 0.96),
        "giant":      VoiceCharacter(pitchCents: -1000, distortion: nil, wet: 0, rate: 0.86, reverb: .largeHall, reverbWet: 20),
        "robot":      VoiceCharacter(pitchCents: -200, distortion: nil, wet: 0),
        "alien":      VoiceCharacter(pitchCents:  600, distortion: nil, wet: 0, rate: 1.02),
        "monster":    VoiceCharacter(pitchCents: -800, distortion: nil, wet: 0, rate: 0.93, reverb: .mediumHall, reverbWet: 12),
        "walkie":     VoiceCharacter(pitchCents:    0, distortion: nil, wet: 0),
        "cave":       VoiceCharacter(pitchCents: -100, distortion: nil, wet: 0, reverb: .cathedral, reverbWet: 35),
        "ghost":      VoiceCharacter(pitchCents:  300, distortion: nil, wet: 0, rate: 0.92, reverb: .largeHall2, reverbWet: 45),
        "baby":       VoiceCharacter(pitchCents:  800, distortion: nil, wet: 0, rate: 1.08),
        "oldman":     VoiceCharacter(pitchCents: -250, distortion: nil, wet: 0, rate: 0.9),
        "underwater": VoiceCharacter(pitchCents: -150, distortion: nil, wet: 0, rate: 0.97),
        "megaphone":  VoiceCharacter(pitchCents:    0, distortion: nil, wet: 0),
        "villain":    VoiceCharacter(pitchCents: -650, distortion: nil, wet: 0, rate: 0.95, reverb: .mediumHall, reverbWet: 15),
        // 26 Nov. Auto-tune: the pitch is snapped note by note while it renders (autotuneCurve), then a small room.
        "autotune":   VoiceCharacter(pitchCents:    0, distortion: nil, wet: 0, reverb: .mediumRoom, reverbWet: 14),
        "announcer":  VoiceCharacter(pitchCents: -180, distortion: nil, wet: 0, rate: 0.94, reverb: .largeHall, reverbWet: 22),
        "radio":      VoiceCharacter(pitchCents:    0, distortion: nil, wet: 0),
        "whisper":    VoiceCharacter(pitchCents:    0, distortion: nil, wet: 0, rate: 0.97),
    ]

    /// Auto-tune's correction, in cents, for each `step` frames of the recording: the distance from the voice's pitch
    /// there to the nearest note of the major scale (C), so speech steps from note to note like a sung line. Silent or
    /// breathy stretches keep the last correction, so nothing jumps between words.
    static func autotuneCurve(file url: URL, from: AVAudioFramePosition = 0, frames: Int64, step: Int) -> [Float] {
        guard let f = SoundFile.open(url) else { return [] }
        f.framePosition = from
        guard let buf = AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: AVAudioFrameCount(frames)),
              (try? f.read(into: buf, frameCount: AVAudioFrameCount(frames))) != nil, let ch = buf.floatChannelData else { return [] }
        let n = Int(buf.frameLength), lanes = Int(buf.format.channelCount), rate = buf.format.sampleRate
        var mono = [Float](repeating: 0, count: n)
        for i in 0..<n { var v: Float = 0; for c in 0..<lanes { v += ch[c][i] }; mono[i] = v / Float(max(1, lanes)) }
        return VoiceFX.snapCurve(mono, rate: rate, step: step)
    }

    /// Pitch-shifts a recording without changing its tempo and adds a character timbre, rendered entirely offline
    /// on the phone (no playback, nothing uploaded). Returns 16-bit mono WAV, or nil so the caller falls back to
    /// the simple varispeed path — any failure is graceful, never a crash.
    static func revoiceDSP(_ url: URL, _ c: VoiceCharacter, voice: String = "", maxSeconds: Double? = nil) -> Data? {
        guard maxSeconds != nil || seconds(url) < 1_800, let (samples, rate) = shaped(url, c, voice: voice, count: maxSeconds) else { return nil }
        var pcm = [UInt8](); pcm.reserveCapacity(samples.count * 2)
        for v in samples {
            let s16 = Int16(max(-1, min(1, v)) * 32767)
            pcm.append(UInt8(truncatingIfNeeded: s16)); pcm.append(UInt8(truncatingIfNeeded: s16 >> 8))
        }
        return Data(ChainText.wavHeader(sampleRate: Int(rate.rounded()), channels: 1, dataBytes: pcm.count)) + Data(pcm)
    }

    static func seconds(_ url: URL) -> Double { (SoundFile.open(url)).map { Double($0.length) / max(1, $0.processingFormat.sampleRate) } ?? 0 }

    /// A recording of any length in a voice, as an M4A: about ten minutes at a time, cut where nobody speaks, so a two-hour one costs no more memory than a short
    /// one. (24 Dec: over half an hour was refused.)
    static func longVoice(_ url: URL, voice: String?, part: Double = 600, progress: ((Double) -> Void)? = nil) async -> URL? {
        let r = Float(ChainText.voiceRate(voice)), c = voice.flatMap { characters[$0] } ?? VoiceCharacter(pitchCents: 1_200 * log2(r), distortion: nil, wet: 0, rate: r)
        let whole = seconds(url); guard whole > 0 else { return nil }
        let out = VideoEngine.tempURL("m4a"); var file: AVAudioFile?, at = 0.0, tail: [Float] = []
        while at < whole - 0.02 {
            if Task.isCancelled { file = nil; try? FileManager.default.removeItem(at: out); return nil }
            let end = at + part >= whole - part / 20 ? whole : max(at + part / 2, quiet(url, near: at + part))      // always onwards
            let ok: Bool = autoreleasepool {
                guard let made = shaped(url, c, voice: voice ?? "", from: at, count: end - at) else { return false }
                var x = made.0; let rate = made.1
                if file == nil { file = try? AVAudioFile(forWriting: out, settings: AudioStream.settings(.m4a, rate: rate, channels: 1)) }
                guard let f = file else { return false }
                for i in 0..<min(tail.count, x.count) { x[i] = max(-1, min(1, x[i] + tail[i])) }        // the room's echo runs on under the next part
                let own = end >= whole ? x.count : min(x.count, Int((end - at) / Double(max(0.5, min(2, c.rate))) * rate))
                tail = Array(x[own...])
                var k = 0
                while k < own {
                    let n = min(65_536, own - k); guard let b = AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: AVAudioFrameCount(n)), let ch = b.floatChannelData else { return false }
                    for i in 0..<n { ch[0][i] = x[k + i] }; b.frameLength = AVAudioFrameCount(n); k += n
                    do { try f.write(from: b) } catch { return false }
                }
                return true
            }
            guard ok else { file = nil; try? FileManager.default.removeItem(at: out); return nil }
            at = end; progress?(min(0.99, at / whole))
        }
        file = nil; return out
    }
    /// The quietest moment near `t`.
    private static func quiet(_ url: URL, near t: Double) -> Double {
        guard let f = SoundFile.open(url) else { return t }
        let rate = f.processingFormat.sampleRate, reach = min(10, t / 4), from = max(0, t - reach), step = Int(rate / 10)
        f.framePosition = AVAudioFramePosition(from * rate)
        guard let b = AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: AVAudioFrameCount(2 * reach * rate)), (try? f.read(into: b, frameCount: b.frameCapacity)) != nil, let ch = b.floatChannelData, Int(b.frameLength) > step * 4 else { return t }
        var best = (Float.greatestFiniteMagnitude, t)
        for k in 0..<(Int(b.frameLength) / step) { var e: Float = 0; for i in (k * step)..<((k + 1) * step) { e += abs(ch[0][i]) }; if e < best.0 { best = (e, from + (Double(k) + 0.5) / 10) } }
        return best.1
    }

    /// One stretch of the recording in the voice, as plain samples.
    private static func shaped(_ url: URL, _ c: VoiceCharacter, voice: String, from: Double = 0, count: Double?) -> ([Float], Double)? {
        guard let file = SoundFile.open(url) else { return nil }
        let format = file.processingFormat
        let start = AVAudioFramePosition(from * format.sampleRate)
        guard format.sampleRate > 0, file.length > start else { return nil }
        // A preview renders just the opening seconds; the result renders it all.
        let inFrames = count.map { min(file.length - start, Int64(format.sampleRate * $0)) } ?? file.length - start
        let rate = max(0.5, min(2, c.rate))
        let outFrames = Int64(Double(inFrames) / Double(rate)) + (c.reverb != nil ? Int64(format.sampleRate * 1.2) : 0)
        let engine = AVAudioEngine()
        let player = AVAudioPlayerNode()
        let pitch = AVAudioUnitTimePitch(); pitch.pitch = max(-2400, min(2400, c.pitchCents)); pitch.rate = rate
        engine.attach(player); engine.attach(pitch)
        engine.connect(player, to: pitch, format: format)
        var tail: AVAudioNode = pitch
        if let preset = c.distortion {
            let dist = AVAudioUnitDistortion(); dist.loadFactoryPreset(preset); dist.wetDryMix = c.wet
            engine.attach(dist); engine.connect(pitch, to: dist, format: format); tail = dist
        }
        if let room = c.reverb {
            let verb = AVAudioUnitReverb(); verb.loadFactoryPreset(room); verb.wetDryMix = c.reverbWet
            engine.attach(verb); engine.connect(tail, to: verb, format: format); tail = verb
        }
        engine.connect(tail, to: engine.mainMixerNode, format: format)
        do {
            try engine.enableManualRenderingMode(.offline, format: format, maximumFrameCount: 4096)
            try engine.start()
        } catch { return nil }
        defer { engine.stop() }
        // Auto-tune: how far each stretch must move to land on a note, set on the pitch unit as it renders.
        let curve: [Float] = voice == "autotune" ? autotuneCurve(file: url, from: start, frames: inFrames, step: 1024) : []
        player.scheduleSegment(file, startingFrame: start, frameCount: AVAudioFrameCount(inFrames), at: nil)
        player.play()
        guard let render = AVAudioPCMBuffer(pcmFormat: engine.manualRenderingFormat, frameCapacity: 1024) else { return nil }
        let lanes = max(1, Int(engine.manualRenderingFormat.channelCount))
        var mono: [Float] = []; mono.reserveCapacity(Int(outFrames))
        while engine.manualRenderingSampleTime < outFrames && mono.count < Int(outFrames) {
            let remaining = outFrames - engine.manualRenderingSampleTime
            if !curve.isEmpty {
                let k = min(curve.count - 1, Int(engine.manualRenderingSampleTime / 1024))
                pitch.pitch = max(-2400, min(2400, c.pitchCents + curve[k]))
            }
            let frames = AVAudioFrameCount(min(Int64(render.frameCapacity), remaining))
            guard let status = try? engine.renderOffline(frames, to: render), status == .success,
                  let ch = render.floatChannelData, render.frameLength > 0 else { break }
            for i in 0..<Int(render.frameLength) {
                var sum: Float = 0
                for c2 in 0..<lanes { sum += ch[c2][i] }
                mono.append(sum / Float(lanes))
            }
        }
        guard !mono.isEmpty else { return nil }
        // The character itself — ring-modulated robot, radio with static, echoing cave… — then levelled.
        let sampleRate = engine.manualRenderingFormat.sampleRate
        return (VoiceFX.apply(voice, mono, rate: sampleRate), sampleRate)
    }

    /// Soundboard: apply one named character voice to an already-readable audio file, returning 16-bit mono WAV.
    /// robot/alien/monster use the offline pitch-shift + timbre DSP (so the speech stays intelligible); the classic
    /// chipmunk/helium/giant/deep use the simple varispeed path, and a DSP voice falls back to varispeed if the
    /// device can't render the effect. Pure reuse of the proven voice-change path — no new DSP. Returns nil only
    /// when the audio itself can't be read at all.
    /// The opening seconds of a recording in a voice, for "hear it before you choose".
    /// 4 Dec: the voice renderer opens plain audio files only, so the sound inside a video (or any format AVAudioFile can't
    /// open) failed with "That voice couldn't be made". Everything is first turned into a plain WAV here, any length.
    static func voiceSource(_ url: URL) async -> URL? {
        if let f = SoundFile.open(url), f.length > 0 { return url }
        guard case .success(let wav) = await AudioEdit.edit(url, options: AudioEdit.Options(), format: .wav) else { return nil }
        return wav
    }

    static func previewVoice(_ url: URL, voice: String, seconds: Double = 8) -> Data? {
        guard let c = characters[voice] else { return nil }
        return revoiceDSP(url, c, voice: voice, maxSeconds: seconds)
    }

    /// The file with its ending: a WAV, or an M4A when it's over half an hour.
    static func voiced(_ url: URL, voice: String, progress: ((Double) -> Void)? = nil) async -> (Data, String)? {
        if let d = soundboardVoice(url, voice: voice) { return (d, "wav") }
        guard seconds(url) >= 1_800, let out = await longVoice(url, voice: voice, progress: progress) else { return nil }
        defer { try? FileManager.default.removeItem(at: out) }
        return (try? Data(contentsOf: out)).map { ($0, "m4a") }
    }
    static func soundboardVoice(_ url: URL, voice: String) -> Data? {
        if let c = characters[voice], let dsp = revoiceDSP(url, c, voice: voice) { return dsp }
        return revoice(url, rate: ChainText.voiceRate(voice))
    }

    /// The same video slower or faster, in its own size and quality, sound in step at its natural pitch (see `Respeed`).
    static func respeed(_ url: URL, rate: Double) async -> URL? {
        guard rate > 0 else { return nil }
        await MainActor.run { RunProgress.shared.begin() }
        let out = await VideoJoin.join([url], rate: rate) { f in Task { @MainActor in RunProgress.shared.set(min(0.99, f)) } }
        await MainActor.run { RunProgress.shared.end() }
        return out
    }

    /// The middle of the frame at 9:16 (a phone held upright), with even pixel sizes as video encoders need.
    /// The tall 9:16 screen a video is fitted onto whole: as wide as the video's short side, even numbers for the encoder.
    static func tallCanvas(_ s: CGSize) -> CGSize {
        func even(_ v: CGFloat) -> CGFloat { max(2, (v / 2).rounded(.down) * 2) }
        let w = even(min(s.width, s.height, 1080))
        return CGSize(width: w, height: even(w * 16 / 9))
    }

    static func tallCrop(_ s: CGSize) -> CGRect {
        func even(_ v: CGFloat) -> CGFloat { max(2, (v / 2).rounded(.down) * 2) }
        var w = s.width, h = s.height
        if w / max(1, h) > 9.0 / 16.0 { w = even(h * 9 / 16); h = even(h) } else { h = even(min(h, w * 16 / 9)); w = even(w) }
        return CGRect(x: ((s.width - w) / 2).rounded(.down), y: ((s.height - h) / 2).rounded(.down), width: w, height: h)
    }

    /// The video with what's said in it written on screen, line by line as it's spoken (the same captions as the
    /// "Add captions" step). A plain reason instead when there's no sound or no words were heard.
    struct NoCaptions: Error { let why: String }
    static func captioned(_ url: URL) async -> Result<URL, NoCaptions> {
        guard let sound = await VideoEngine.extractAudio(url) else { return .failure(NoCaptions(why: "No sound in this video, so no captions.")) }
        defer { try? FileManager.default.removeItem(at: sound) }
        switch await Transcriber.listen(to: sound, detect: true) {
        case .failure: return .failure(NoCaptions(why: "Captions couldn't hear the words in this video."))
        case .success(let heard):
            let lines = ChainText.captionLines(heard.words)
            guard !lines.isEmpty else { return .failure(NoCaptions(why: "No words heard in this video, so no captions.")) }
            let art = CaptionArt(lines: lines)
            guard let out = await reframe(url, size: { $0 }, change: { frame, time in art.draw(over: frame, at: time) }) else {
                return .failure(NoCaptions(why: "Captions couldn't be added on this phone."))
            }
            return .success(out)
        }
    }

    /// Re-saves the video with every frame passed through `change`, at the frame size `size` returns. The new file
    /// carries no location or camera details. nil when this phone's encoder can't do it.
    private static func reframe(_ url: URL, size: (CGSize) -> CGSize, change: @escaping (CIImage, Double) -> CIImage) async -> URL? {
        let asset = AVURLAsset(url: url)
        guard (try? await asset.loadTracks(withMediaType: .video))?.isEmpty == false else { return nil }
        let comp = AVMutableVideoComposition(asset: asset) { request in
            request.finish(with: change(request.sourceImage, request.compositionTime.seconds), context: nil)
        }
        comp.renderSize = size(comp.renderSize); comp.inStandardColor()
        guard let session = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetHighestQuality) else { return nil }
        let out = VideoEngine.tempURL("mp4")
        session.outputURL = out; session.outputFileType = .mp4; session.videoComposition = comp; session.metadata = []
        return await VideoEngine.run(session, seconds: (try? await asset.load(.duration))?.seconds ?? 0) ? out : nil
    }
}

extension ChainCombine {
    /// "One GIF for everything": the results of a multi-photo run played one after another, for ever. Every picture
    /// fills the shape of the first one. nil when a result isn't a picture.
    static func oneGif(_ results: [ChainPayload], long: CGFloat = 600, look: String = "normal") -> ChainPayload? {
        images(results).flatMap { gif($0, long: long, look: look) }.map { .file($0, ext: "gif") }
    }

    /// Your photos as one looping GIF in a look from `ChainText.gifLooks`, each cropped to fill the first photo's shape.
    static func gif(_ images: [UIImage], long: CGFloat = 600, look: String) -> Data? {
        guard let first = images.first, first.size.width > 0, first.size.height > 0 else { return nil }
        let k = long / max(first.size.width, first.size.height)
        let size = CGSize(width: max(2, (first.size.width * k).rounded()), height: max(2, (first.size.height * k).rounded()))
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = true
        let frames: [CGImage] = images.compactMap { img in
            UIGraphicsImageRenderer(size: size, format: fmt).image { _ in
                let s = max(size.width / max(1, img.size.width), size.height / max(1, img.size.height))
                let w = img.size.width * s, h = img.size.height * s
                img.draw(in: CGRect(x: (size.width - w) / 2, y: (size.height - h) / 2, width: w, height: h))
            }.cgImage
        }
        guard frames.count == images.count else { return nil }
        let plan = ChainText.gifTimeline(count: frames.count, look: look)
        let shots: [CGImage] = plan.compactMap { p in
            if p.mix <= 0 || p.from == p.to { return frames[p.from] }
            return UIGraphicsImageRenderer(size: size, format: fmt).image { _ in
                UIImage(cgImage: frames[p.from]).draw(in: CGRect(origin: .zero, size: size))
                UIImage(cgImage: frames[p.to]).draw(in: CGRect(origin: .zero, size: size), blendMode: .normal, alpha: CGFloat(p.mix))
            }.cgImage
        }
        guard shots.count == plan.count, let url = tenzyWriteGIF(frames: shots, delays: plan.map(\.delay)),
              let d = try? Data(contentsOf: url) else { return nil }
        try? FileManager.default.removeItem(at: url)
        return d
    }
}

/// A value handed over exactly once, from whichever callback gets there first (a result, an error or a timeout).
final class Once<T>: @unchecked Sendable {
    private var waiting: CheckedContinuation<T, Never>?
    private var early: T?
    private var done = false
    private let lock = NSLock()

    func wait(_ c: CheckedContinuation<T, Never>) {
        lock.lock()
        if let v = early { early = nil; lock.unlock(); c.resume(returning: v); return }
        waiting = c
        lock.unlock()
    }
    /// The value, or `other` the moment the job around it is stopped.
    func value(ifStopped other: T) async -> T {
        nonisolated(unsafe) let o = other
        return await withTaskCancellationHandler { await withCheckedContinuation { wait($0) } } onCancel: { finish(o) }  // waits: every caller sets its own time limit
    }
    var isFinished: Bool { lock.lock(); defer { lock.unlock() }; return done }
    func finish(_ v: T) {
        lock.lock()
        if done { lock.unlock(); return }
        done = true
        let c = waiting; waiting = nil
        if c == nil { early = v }
        lock.unlock()
        c?.resume(returning: v)
    }
}

/// Turns a recording into words, on the phone only.
enum Transcriber {
    struct Heard {
        let text: String; let words: [(text: String, start: Double, end: Double)]
        /// Languages the person speaks that this phone can't write out on device (said plainly under the text).
        var cantDo: [String] = []
    }
    enum Problem: Error {
        case denied, unavailable, nothing, recognizerFailed
        /// The file itself can't be played: damaged, empty, or not finished downloading.
        case damaged
        /// The language asked for isn't one this phone can write out.
        case language(String)
        func words(for b: Block) -> String {
            switch self {
            case .damaged: return L("That recording can't be played. It may be damaged, or not have finished downloading.")
            case .denied: return LF("%@ needs permission to recognise speech. Allow Speech Recognition for Tenzy in Settings, then run this again.", L(b.title))
            case .unavailable: return LF("%@ isn't available on this phone right now. Speech can't be turned into text on the phone in its language.", L(b.title))
            case .language(let name): return LF("%1$@ can't do %2$@ on this phone by itself, and Tenzy never sends a recording away. Pick another spoken language.", L(b.title), name)
            // On-device dictation erroring out (model still downloading, or Dictation turned off) looks just
            // like "no words" to the user — so say what's really wrong and how to fix it, and don't blame
            // their recording.
            case .recognizerFailed: return LF("%@ couldn't run on-device dictation — your recording is fine. Turn on Dictation in Settings › General › Keyboard, let the language finish downloading, then run this again.", L(b.title))
            case .nothing: return LF("%@ didn't find any speech in that recording. If it has talking in it, make sure Dictation is on in Settings › General › Keyboard and try again.", L(b.title))
            }
        }
    }

    /// Holds the best transcript produced so far, the live recognition task, and the quiet-timer —
    /// so a recording that never reports 'final' (common on-device past ~a minute) still yields text.
    final class Box: @unchecked Sendable {
        private let lock = NSLock()
        private var _latest: Heard?
        var idle: DispatchWorkItem?
        var task: SFSpeechRecognitionTask?
        var latest: Heard? {
            get { lock.lock(); defer { lock.unlock() }; return _latest }
            set { lock.lock(); _latest = newValue; lock.unlock() }
        }
    }

    /// A thread-safe "did any recognition window actually error" flag, so an empty result from a failing
    /// recogniser (model not ready / Dictation off) is told apart from a recording that truly has no speech.
    final class Flag: @unchecked Sendable {
        private let lock = NSLock(); private var v = false
        func set() { lock.lock(); v = true; lock.unlock() }
        var value: Bool { lock.lock(); defer { lock.unlock() }; return v }
    }

    // ── Pure, unit-tested helpers ────────────────────────────────────────────
    // The "one line from a 22-minute memo" bug was a whole-file-coverage failure. These three funcs
    // hold that logic as pure functions so EngineTests can prove, on every build, that a long file is
    // split across the WHOLE recording (not one window), that every window's text is stitched back in,
    // and that progress moves honestly 0→1. listen() below uses them, so the tests guard real behaviour.

    /// Seconds of audio each on-device recognition window covers — well inside what one request handles.
    static let windowSeconds: Double = 40

    /// File endings the recogniser's own reader (AVAudioFile) handles directly. Anything else — an MP3 or
    /// other compressed recording from an external recorder — must be transcoded first: AVAudioFile *opens*
    /// an MP3 but reads it unreliably, which is why an external MP3 ran the progress bar to 100% yet came
    /// back with no words. Pure, so a test pins which formats get transcoded.
    static let readableExts: Set<String> = ["m4a", "aac", "wav", "wave", "caf", "aif", "aiff", "mp4", "mov", "m4v", "adts"]
    static func needsTranscode(_ ext: String) -> Bool { !readableExts.contains(ext.lowercased()) }

    /// A URL the recogniser's reader can handle: the original when it's already a supported format, else a
    /// temporary .m4a transcoded from it (MP3 and friends). Falls back to the original if transcoding
    /// fails, so the worst case is the old behaviour rather than a crash.
    /// Extensions whose audio is Opus inside an Ogg container — WhatsApp and Telegram voice notes. AVFoundation
    /// can decode Opus but can't demux the Ogg container, so these are decoded to .m4a with libopus first.
    static let oggOpusExts: Set<String> = ["opus", "ogg", "oga"]

    /// Decodes an Ogg-Opus file to a temporary .m4a using libopus (SwiftOGG), or nil if the decode fails or the
    /// library isn't linked. Isolated so the rest of the pipeline is unchanged and a missing package still compiles.
    static func oggOpusToM4A(_ src: URL) -> URL? {
        #if canImport(SwiftOGG)
        let out = FileManager.default.temporaryDirectory.appendingPathComponent("tenzy-opus-\(UUID().uuidString).m4a")
        do {
            try OGGConverter.convertOpusOGGToM4aFile(src: src, dest: out)
            if FileManager.default.fileExists(atPath: out.path) { return out }
        } catch {}
        // Not Opus: an Ogg Vorbis file (podcasts, many Android recordings) — decoded the other way, so it works
        // everywhere an Ogg is accepted (File Opener, voice tools, ready-made tools, the Share sheet).
        return VorbisAudio.toM4A(src)
        #else
        return VorbisAudio.toM4A(src)
        #endif
    }

    /// Whether there is a recording in the file at all. Asked before anything else: 22 Dec, a damaged or empty file was
    /// handed to the recogniser, which never answered, so the tool worked for ever.
    static func opens(_ url: URL) async -> Bool {
        guard ((try? url.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0) > 0 else { return false }
        if oggOpusExts.contains(url.pathExtension.lowercased()) || needsTranscode(url.pathExtension) { return true }     // judged once it's decoded
        let a = AVURLAsset(url: url)
        guard let tracks = try? await a.loadTracks(withMediaType: .audio), !tracks.isEmpty, let d = try? await a.load(.duration) else { return false }
        return d.seconds > 0.05 || !d.seconds.isFinite
    }

    static func readableAudioURL(for url: URL) async -> URL {
        // WhatsApp/Telegram voice notes (Ogg-Opus) are decoded to .m4a up front; the result then flows through
        // the normal readable path. If the decode fails we fall through to the old behaviour rather than crash.
        if oggOpusExts.contains(url.pathExtension.lowercased()), let decoded = oggOpusToM4A(url) { return decoded }
        guard needsTranscode(url.pathExtension) || (!SoundFile.steps(url) && (try? Guarded.audioFile(forReading: url)) != nil) else { return url }
        let asset = AVURLAsset(url: url)
        guard let export = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetAppleM4A) else { return url }
        let out = FileManager.default.temporaryDirectory.appendingPathComponent("tenzy-stt-\(UUID().uuidString).m4a")
        export.outputURL = out
        export.outputFileType = .m4a
        return await ExportGuard.run(export) ? out : url
    }

    /// Number of windows a recording of `frames` at `sampleRate` is split into. It always covers the
    /// whole file: a 22-minute memo is ~33 windows, never 1. Zero only for an empty/invalid file.
    static func windowCount(frames: AVAudioFramePosition, sampleRate: Double, seconds: Double = windowSeconds) -> Int {
        guard frames > 0, sampleRate > 0, seconds > 0 else { return 0 }
        return Int((Double(frames) / (sampleRate * seconds)).rounded(.up))
    }

    /// Stitches the per-window transcripts back into one, dropping empties and trimming — turning the
    /// ~33 window results of a long memo back into a single transcript.
    static func stitch(_ parts: [String]) -> String {
        parts.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
            .joined(separator: " ")
    }

    /// Fraction 0…1 of the file consumed — what the progress bar's time-remaining is derived from.
    static func fraction(_ pos: AVAudioFramePosition, of total: AVAudioFramePosition) -> Double {
        guard total > 0 else { return 0 }
        return min(1, max(0, Double(pos) / Double(total)))
    }

    /// The languages worth trying when the tool is set to "auto": the phone's own, then the person's other
    /// preferred languages (a family that speaks Hindi at home and English at work has both), each only if this
    /// phone can recognise it on device.
    static func candidateLocales(_ preferred: [String] = Locale.preferredLanguages, current: Locale = .current) -> [Locale] {
        var out: [Locale] = [], seen = Set<String>()
        // Indian languages are often mixed with English: Indian English hears that English far better than US English.
        let indian: Set<String> = ["hi", "gu", "mr", "ta", "te", "bn", "kn", "ml", "pa", "ur"]
        let codes = ([current.identifier] + preferred).compactMap { Locale(identifier: $0).language.languageCode?.identifier }
        var ids = [current.identifier] + preferred
        if current.region?.identifier == "IN" || codes.contains(where: indian.contains) { ids.insert("en-IN", at: 1) }
        for id in ids {
            let l = Locale(identifier: id)
            let key = l.identifier == "en-IN" ? "en-IN" : (l.language.languageCode?.identifier ?? id)
            guard !seen.contains(key) else { continue }
            seen.insert(key); out.append(l)
            if out.count == 4 { break }
        }
        return out
    }

    /// One window of speech through one recogniser: the words and how sure it was (0…1, averaged over words).
    /// How long to wait for the recogniser's answer on a stretch of audio: half again its length plus a few seconds,
    /// never more than a minute. A memo of silence or music gets no answer at all — with a flat minute per language
    /// tried and per stretch, a 3-second clip with no words sat for minutes before saying so (21 Nov test run).
    static func waitFor(seconds: Double) -> Double { min(60, max(8, seconds * 1.5 + 8)) }

    private static func probe(_ recognizer: SFSpeechRecognizer, url: URL) async -> (text: String, sure: Double) {
        guard let file = SoundFile.open(url) else { return ("", 0) }
        let fmt = file.processingFormat
        let req = SFSpeechAudioBufferRecognitionRequest()
        req.requiresOnDeviceRecognition = true; req.shouldReportPartialResults = false
        let once = Once<(String, Double)>()
        let box = Box()
        box.task = recognizer.recognitionTask(with: req) { result, error in
            if let result, result.isFinal {
                let segs = result.bestTranscription.segments
                let sure = segs.isEmpty ? 0 : segs.map { Double($0.confidence) }.reduce(0, +) / Double(segs.count)
                once.finish((result.bestTranscription.formattedString, sure * min(1, Double(segs.count) / 8)))
            } else if error != nil { once.finish(("", 0)) }
        }
        let frames = AVAudioFrameCount(min(Double(file.length), fmt.sampleRate * windowSeconds))
        var read: AVAudioFrameCount = 0
        while read < frames {
            guard let buf = AVAudioPCMBuffer(pcmFormat: fmt, frameCapacity: min(16000, frames - read)) else { break }
            do { try file.read(into: buf, frameCount: min(16000, frames - read)) } catch { break }
            if buf.frameLength == 0 { break }
            req.append(buf); read += buf.frameLength
        }
        req.endAudio()
        // A recogniser that never answers just loses the comparison — it doesn't hold the job up. With no speech in it,
        // a stretch can get no answer at all, so the wait matches the audio's length instead of a flat minute.
        DispatchQueue.global().asyncAfter(deadline: .now() + waitFor(seconds: Double(read) / fmt.sampleRate)) { box.task?.cancel(); once.finish(("", 0)) }
        let r = await once.value(ifStopped: ("", 0))
        box.task?.cancel()
        return (r.0, r.1)
    }

    static func listen(to url: URL, locale: Locale = .current, detect: Bool = false) async -> Result<Heard, Problem> {
        guard await opens(url), await AudioStream.plays(url) else { return .failure(.damaged) }
        var cantDo: [String] = []
        var also: SFSpeechRecognizer? = nil
        let asked = Once<SFSpeechRecognizerAuthorizationStatus>()
        Permission.speech { asked.finish($0) }
        // The phone's own question is on the screen for as long as a person needs. It can't be shown while Tenzy works in the background: then it ends here with the reason.
        let status = await Deadline.run(120 * Deadline.scale) { await withCheckedContinuation { asked.wait($0) } }  // waits: a person
        guard status == .authorized else { return .failure(.denied) }
        var locale = locale
        // A language chosen by name is that language or nothing: never someone's Vietnamese forced through English.
        if !detect, locale != .current, !(await SpokenLanguages.canWrite(locale)) { return .failure(.language(SpokenLanguages.name(locale))) }
        if detect {
            // Which language is it? Try the first stretch in each of the person's languages and keep the one the
            // phone is surest about, instead of forcing Hindi or Spanish speech through English ("Mama mama mama").
            let readable = await readableAudioURL(for: url)
            var scored: [(Locale, Double)] = []
            for l in candidateLocales() {
                guard let r = SFSpeechRecognizer(locale: l), r.isAvailable, r.supportsOnDeviceRecognition else {
                    let name = Locale.current.localizedString(forLanguageCode: l.language.languageCode?.identifier ?? "") ?? l.identifier
                    if !l.identifier.hasPrefix("en") { cantDo.append(name) }
                    continue
                }
                scored.append((l, await probe(r, url: readable).sure))
            }
            if readable != url { try? FileManager.default.removeItem(at: readable) }
            scored.sort { $0.1 > $1.1 }
            if let b = scored.first {
                locale = b.0
                // A second language that came close is listened with too, stretch by stretch — for talk that mixes
                // English with Hindi or Gujarati, each stretch keeps whichever the phone is surer of.
                if scored.count > 1, scored[1].1 > b.1 - 0.2, let r = SFSpeechRecognizer(locale: scored[1].0) { also = r }
            }
        }
        // The phone's best transcriber first (BestSpeech): the whole file in one pass, nothing dropped after a pause.
        // When two languages came close (talk that mixes English with Hindi, say), both are heard in full and the one
        // the phone is surer of is kept — never a few stray words from the older recogniser.
        do {
            let readable = await readableAudioURL(for: url)
            let tries = [locale] + (also.map { [$0.locale] } ?? [])
            await MainActor.run { RunProgress.shared.begin() }
            var best: BestSpeech.Heard?
            for (i, l) in tries.enumerated() {
                let share = 1 / Double(tries.count), base = Double(i) * share
                if let h = await BestSpeech.transcribe(readable, locale: l, progress: { p in Task { @MainActor in RunProgress.shared.set(base + p * share) } }),
                   best == nil || h.sure * Double(min(h.words.count, 40)) > best!.sure * Double(min(best!.words.count, 40)) {
                    best = h
                }
            }
            await MainActor.run { RunProgress.shared.end() }
            if readable != url { try? FileManager.default.removeItem(at: readable) }
            if let best { return .success(Heard(text: best.text, words: best.words, cantDo: cantDo)) }
        }
        // The chosen language first; fall back to the device's, then any available recognizer, so a tool
        // set to transcribe Hindi uses a Hindi recogniser instead of forcing the words through English.
        guard let recognizer = (SFSpeechRecognizer(locale: locale).flatMap { $0.supportsOnDeviceRecognition ? $0 : nil })
                ?? SFSpeechRecognizer(locale: Locale.current) ?? SFSpeechRecognizer(),
              recognizer.isAvailable, recognizer.supportsOnDeviceRecognition else { return .failure(.unavailable) }

        // On-device recognition only keeps a short span of a single long request — a 20-minute memo
        // comes back as a few words. So we read the file ourselves and transcribe it in ~40-second
        // windows (well inside what on-device handles), then stitch the pieces. That captures the
        // WHOLE recording and gives a true position for the progress bar.
        // An external recorder's MP3 (and other compressed formats) is transcoded to .m4a first, because
        // AVAudioFile reads those unreliably — the reason an 8-minute MP3 came back empty. iPhone voice
        // memos are already .m4a and pass straight through.
        let readURL = await readableAudioURL(for: url)
        defer { if readURL != url { try? FileManager.default.removeItem(at: readURL) } }
        guard let file = SoundFile.open(readURL) else { return .failure(.nothing) }
        let fmt = file.processingFormat
        let total = file.length
        guard total > 0, fmt.sampleRate > 0 else { return .failure(.nothing) }
        // Short stretches: the older recogniser keeps only what it heard after the last pause in a request, so a long
        // stretch lost most of a chatty video (22 Nov: 6 words from a minute of talk).
        let windowFrames = AVAudioFrameCount(fmt.sampleRate * 12)

        await MainActor.run { RunProgress.shared.begin() }
        defer { Task { @MainActor in RunProgress.shared.end() } }

        var parts: [String] = []
        var allWords: [(text: String, start: Double, end: Double)] = []   // timed words, for captions
        let recogError = Flag()
        var silent = 0
        let listeners = [recognizer] + (also.map { [$0] } ?? [])
        while file.framePosition < total {
            if Task.isCancelled { break }
            // The same stretch goes to each language being listened in; the surer result is kept.
            typealias Said = (text: String, sure: Double, words: [(text: String, start: Double, end: Double)])
            let offset = Double(file.framePosition) / fmt.sampleRate   // where this stretch starts in the recording
            var reqs: [SFSpeechAudioBufferRecognitionRequest] = [], waits: [Once<Said>] = [], boxes: [Box] = []
            for r in listeners {
                let req = SFSpeechAudioBufferRecognitionRequest()
                req.requiresOnDeviceRecognition = true
                req.shouldReportPartialResults = false
                req.addsPunctuation = true
                let once = Once<Said>(), box = Box()
                box.task = r.recognitionTask(with: req) { result, error in
                    if let result, result.isFinal {
                        let segs = result.bestTranscription.segments
                        let sure = segs.isEmpty ? 0 : segs.map { Double($0.confidence) }.reduce(0, +) / Double(segs.count)
                        // Each word's time in the whole recording — what captions are timed by.
                        let words = segs.map { (text: $0.substring, start: offset + $0.timestamp, end: offset + $0.timestamp + max(0.2, $0.duration)) }
                        once.finish((result.bestTranscription.formattedString, sure, words))
                    } else if error != nil { recogError.set(); once.finish(("", 0, [])) }
                }
                reqs.append(req); waits.append(once); boxes.append(box)
            }
            var read: AVAudioFrameCount = 0
            while read < windowFrames && file.framePosition < total {
                let cap = min(AVAudioFrameCount(16000), windowFrames - read)
                guard let buf = AVAudioPCMBuffer(pcmFormat: fmt, frameCapacity: cap) else { break }
                do { try file.read(into: buf, frameCount: cap) } catch { break }
                if buf.frameLength == 0 { break }
                for req in reqs { req.append(buf) }
                read += buf.frameLength
            }
            for req in reqs { req.endAudio() }
            // A recogniser that never answers for a stretch just gives that stretch up; the job carries on.
            let wait = (silent >= 3 ? 8 : waitFor(seconds: Double(read) / fmt.sampleRate)) * Deadline.scale
            for (box, once) in zip(boxes, waits) { DispatchQueue.global().asyncAfter(deadline: .now() + wait) { box.task?.cancel(); once.finish(("", 0, [])) } }
            var heard: [Said] = []
            for once in waits { heard.append(await once.value(ifStopped: ("", 0, []))) }
            // A recogniser that has stopped answering altogether: each stretch is still tried, but not waited half a minute for.
            silent = heard.allSatisfy { $0.text.isEmpty } ? silent + 1 : 0
            if Task.isCancelled { boxes.forEach { $0.task?.cancel() }; break }
            if let best = heard.filter({ !$0.text.isEmpty }).max(by: { $0.sure < $1.sure }) {
                parts.append(best.text); allWords += best.words
            }
            await MainActor.run { RunProgress.shared.set(fraction(file.framePosition, of: total)) }
            if read == 0 { break }   // nothing read — avoid an endless loop on a malformed file
        }
        let joined = stitch(parts)
        // Empty because the recogniser erred (model/Dictation not ready) is a different problem from a
        // recording that genuinely has no speech — report the right one so the message is honest.
        guard !joined.isEmpty else { return .failure(recogError.value ? .recognizerFailed : .nothing) }
        return .success(Heard(text: joined, words: allWords, cantDo: cantDo))
    }
}

/// Draws the caption that is due at a moment of the video onto its frame. Each caption is drawn once and kept.
final class CaptionArt: @unchecked Sendable {
    private let lines: [(text: String, start: Double, end: Double)]
    private var made: [Int: CIImage] = [:]
    private let lock = NSLock()

    init(lines: [(text: String, start: Double, end: Double)]) { self.lines = lines }

    func draw(over frame: CIImage, at time: Double) -> CIImage {
        guard let i = lines.firstIndex(where: { time >= $0.start && time < $0.end }) else { return frame }
        let size = frame.extent.size
        lock.lock()
        var art = made[i]
        if art == nil { art = CaptionArt.picture(lines[i].text, in: size); made[i] = art }
        lock.unlock()
        guard let art else { return frame }
        // Centred, a little above the bottom edge (a frame's origin is its bottom-left corner).
        let x = frame.extent.minX + (size.width - art.extent.width) / 2, y = frame.extent.minY + size.height * 0.08
        return art.transformed(by: CGAffineTransform(translationX: x.rounded(), y: y.rounded())).composited(over: frame)
    }

    /// White words on a soft dark plate, sized to the frame so they read on a phone.
    static func picture(_ text: String, in frame: CGSize) -> CIImage? {
        let font = UIFont.boldSystemFont(ofSize: max(18, min(frame.width, frame.height) * 0.05))
        let style = NSMutableParagraphStyle(); style.alignment = .center
        let words = NSAttributedString(string: text, attributes: [.font: font, .foregroundColor: UIColor.white, .paragraphStyle: style])
        let pad = font.pointSize * 0.5
        let fit = words.boundingRect(with: CGSize(width: frame.width * 0.86 - pad * 2, height: frame.height), options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil)
        let size = CGSize(width: ceil(fit.width + pad * 2), height: ceil(fit.height + pad * 2))
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = false
        let img = UIGraphicsImageRenderer(size: size, format: fmt).image { _ in
            UIColor.black.withAlphaComponent(0.62).setFill()
            UIBezierPath(roundedRect: CGRect(origin: .zero, size: size), cornerRadius: pad * 0.7).fill()
            words.draw(with: CGRect(x: pad, y: pad, width: size.width - pad * 2, height: size.height - pad * 2), options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil)
        }
        return img.cgImage.map { CIImage(cgImage: $0) }
    }
}

/// Runs the phone's translator from a step. The translator only hands out a session to something on screen, so a
/// tiny invisible view is placed over the app for the moment the translation takes. If a language still has to be
/// downloaded, the phone asks the person itself.
@MainActor enum TranslateBridge {
    static func run(_ text: String, from: String?, to: String) async -> String? {
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first(where: { $0.activationState == .foregroundActive }),
              var top = scene.keyWindow?.rootViewController else { return nil }
        // A pair the phone can't translate at all fails now, not after minutes of "Working…" (1 Dec: a voice memo → Spanish
        // sat at "Working…" after the words were written, and never gave a result).
        if let from, from != to {
            let st = await LanguageAvailability().status(from: Locale.Language(identifier: from), to: Locale.Language(identifier: to))
            if st == .unsupported { return nil }
        }
        while let next = top.presentedViewController { top = next }
        let result = Once<String?>()
        let started = Once<Bool>()
        let config = TranslationSession.Configuration(source: from.map { Locale.Language(identifier: $0) }, target: Locale.Language(identifier: to))
        let host = UIHostingController(rootView: TranslateProbe(text: text, config: config, result: result, started: started))
        // Full-screen and clear (not a 1-point, near-invisible view): the phone's "download this language" sheet needs a real
        // view to come up from, and the translator won't start from one it treats as hidden. Touches pass straight through.
        host.view.frame = top.view.bounds
        host.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        host.view.backgroundColor = .clear
        host.view.isUserInteractionEnabled = false
        top.addChild(host); top.view.addSubview(host.view); host.didMove(toParent: top)
        // If the translator hasn't even started within 12 s it never will from here; once it has started (it may be waiting for
        // the person to allow a language download) it gets two minutes.
        DispatchQueue.main.asyncAfter(deadline: .now() + 12) { if !started.isFinished { result.finish(nil) } }
        DispatchQueue.main.asyncAfter(deadline: .now() + 120) { result.finish(nil) }
        let out = await withCheckedContinuation { result.wait($0) }  // waits: 12 seconds, or two minutes while a language downloads (set above)
        host.willMove(toParent: nil); host.view.removeFromSuperview(); host.removeFromParent()
        return out
    }
}

private struct TranslateProbe: View {
    let text: String
    let config: TranslationSession.Configuration
    let result: Once<String?>
    let started: Once<Bool>

    var body: some View {
        Color.clear.translationTask(config) { session in
            started.finish(true)
            let out = try? await session.translate(text)
            result.finish(out?.targetText)
        }
    }
}

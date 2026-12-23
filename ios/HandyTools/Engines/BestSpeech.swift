import AVFoundation
import Speech

/// The best speech-to-text this phone has: Apple's SpeechAnalyzer + SpeechTranscriber (iOS 26), the long-form,
/// on-device model behind Notes and Voice Memos transcripts. It reads the whole file in one go — no 40-second
/// windows, no dropped stretches after a pause — and gives every word its time.
///
/// Why: the older recogniser (SFSpeechRecognizer) only keeps what it heard after the last pause in each request, so a
/// diary note came back as one sentence of a longer message (Manan, 22 Nov: "missing a lot of text… not complete at
/// all"). Every transcript in Tenzy — Mood Diary, Meeting Notes, Speech → Notes, captions, flows — tries this first and
/// falls back to the older recogniser only where this one can't run (an unsupported language, a model that won't
/// download).
enum BestSpeech {
    struct Heard {
        let text: String
        let words: [(text: String, start: Double, end: Double)]
        /// How sure the transcriber was, 0…1, averaged over what it heard — used to pick the right language for talk
        /// that could be English or Hindi, say.
        var sure: Double = 0
    }

    /// nil when this phone/language can't use the new transcriber — the caller then uses the older path.
    static func transcribe(_ url: URL, locale: Locale = .current, progress: @escaping (Double) -> Void = { _ in }) async -> Heard? {
        guard SpeechTranscriber.isAvailable, Deadline.Pause.shared.open(.speech),
              let lang = await Deadline.wait(for: .speech, 10, { await SpeechTranscriber.supportedLocale(equivalentTo: locale) }) ?? nil else { return nil }
        let transcriber = SpeechTranscriber(locale: lang, transcriptionOptions: [], reportingOptions: [],
                                            attributeOptions: [.audioTimeRange, .transcriptionConfidence])
        // The language model is downloaded once (in the background, by the system) the first time it's needed.
        // 22 Dec: with no connection that download never answers and the tool worked for ever. It gets three quarters of a
        // minute; after that the older recogniser does this recording, and the download goes on for the next one.
        let ready = await Deadline.wait(for: .speech, 45) { () -> Bool in
            do {
                if let req = try await AssetInventory.assetInstallationRequest(supporting: [transcriber]) { try await req.downloadAndInstall() }
                return true
            } catch { return false }
        }
        // Not ready in time: the next recordings of this job don't each wait for it again.
        if ready == nil, !Task.isCancelled { Deadline.Pause.shared.note(.speech, answered: false); Deadline.Pause.shared.note(.speech, answered: false) }
        guard ready == true else { return nil }
        guard let file = try? AVAudioFile(forReading: url) else { return nil }
        let total = Double(file.length) / max(1, file.processingFormat.sampleRate)
        let analyzer = SpeechAnalyzer(modules: [transcriber])

        let signs = Signs()
        let collect = Task { () -> Heard in
            var text = ""
            var words: [(text: String, start: Double, end: Double)] = []
            var sureSum = 0.0, sureN = 0.0
            do {
                for try await r in transcriber.results where r.isFinal {
                    let piece = String(r.text.characters)
                    if !piece.trimmingCharacters(in: .whitespaces).isEmpty {
                        if !text.isEmpty, !text.hasSuffix(" "), !piece.hasPrefix(" ") { text += " " }
                        text += piece
                    }
                    for run in r.text.runs {
                        if let c = run.transcriptionConfidence { sureSum += c; sureN += 1 }
                        let w = String(r.text[run.range].characters).trimmingCharacters(in: .whitespaces)
                        guard !w.isEmpty, let tr = run.audioTimeRange else { continue }
                        words.append((w, tr.start.seconds, tr.end.seconds))
                    }
                    signs.beat?.mark()
                    if total > 0 { progress(min(0.99, r.range.end.seconds / total)) }
                }
            } catch {}
            return Heard(text: text.trimmingCharacters(in: .whitespacesAndNewlines), words: words, sure: sureN > 0 ? sureSum / sureN : 0.5)
        }
        // As long as it needs while words keep coming; a long quiet stretch in a long recording is allowed for.
        let done = await Deadline.moving(for: .speech, still: min(180, max(45, total * 0.1))) { beat -> Heard? in
            signs.beat = beat
            do { try await analyzer.start(inputAudioFile: file, finishAfterFile: true) } catch { return nil }
            return await collect.value
        }
        guard let answer = done, let heard = answer else {
            collect.cancel()
            Task { await analyzer.cancelAndFinishNow() }
            return nil
        }
        progress(1)
        return heard.text.isEmpty ? nil : heard
    }
    private final class Signs: @unchecked Sendable { var beat: Deadline.Beat? }
}

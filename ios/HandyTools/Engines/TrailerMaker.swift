import AVFoundation
import NaturalLanguage
import UIKit

/// The trailer, rebuilt on the reel's engine (25 Dec, Manan: "very bad AI-sounding voice… effects very bad… read the
/// video, come up with a commentary that is funny, dramatic, dark or sporty… show it like a trailer"). The clips are
/// read (who and what is in them, their best moments), the narrator's lines are written from that in the chosen tone,
/// the phone's best voice reads them at a trailer's pace with pauses, and the story — cold open, black title cards,
/// slow motion on the key moment, quicker and quicker cuts, a riser, the boom on the title, "Coming soon" — is drawn
/// in ONE pass with the hardware encoder (it took 20 minutes in two passes before, and could fail on one clip).
extension Trailer {
    enum Tone: String, CaseIterable, Identifiable, Sendable {
        case dramatic, funny, dark, sporty, heartwarming
        var id: String { rawValue }
        var name: String {
            switch self { case .dramatic: return "Dramatic"; case .funny: return "Funny"; case .dark: return "Thriller"; case .sporty: return "Sporty"; case .heartwarming: return "Heartwarming" }
        }
        var emoji: String {
            switch self { case .dramatic: return "🎬"; case .funny: return "😂"; case .dark: return "🌑"; case .sporty: return "🏆"; case .heartwarming: return "💛" }
        }
        /// How the narrator speaks: speed (× the phone's normal), pitch, and the pause after a comma or "…".
        var delivery: (rate: Double, pitch: Double, pause: Double) {
            switch self {
            case .dramatic: return (0.80, 0.90, 0.45)
            case .dark: return (0.76, 0.86, 0.6)
            case .funny: return (0.95, 1.0, 0.3)
            case .sporty: return (1.0, 0.95, 0.25)
            case .heartwarming: return (0.86, 1.0, 0.4)
            }
        }
        /// The edit's look for this tone.
        var style: ReelStyle {
            switch self {
            case .funny: return ReelStyle.style("birthday")
            case .sporty: return ReelStyle.style("sports")
            case .heartwarming: return ReelStyle.style("family")
            default: return ReelStyle.style("cinematic")
            }
        }
    }

    // MARK: what the narrator says

    /// Plain words for what the classifier saw: who it's about, and where.
    static func subject(_ things: [String], faces: Int) -> (who: String, place: String?) {
        let t = things.map { $0.lowercased() }
        func has(_ w: [String]) -> Bool { t.contains { x in w.contains { x.contains($0) } } }
        let who: String
        if has(["baby", "infant", "toddler"]) { who = L("one tiny hero") }
        else if has(["child", "kid", "girl", "boy"]) { who = L("one young hero") }
        else if has(["dog", "puppy"]) { who = L("one brave dog") }
        else if has(["cat", "kitten"]) { who = L("one fearless cat") }
        else if has(["wedding", "bride"]) { who = L("two hearts") }
        else if has(["sport", "ball", "soccer", "football", "basketball", "tennis", "athlete"]) { who = L("one champion") }
        else if faces > 1 { who = L("one unstoppable crew") }
        else if faces == 1 { who = L("one ordinary hero") }
        else { who = L("one unforgettable day") }
        let places: [(String, String)] = [("beach", "the beach"), ("shore", "the beach"), ("ocean", "the ocean"), ("snow", "the snow"), ("mountain", "the mountains"),
                                          ("forest", "the woods"), ("park", "the park"), ("playground", "the playground"), ("kitchen", "the kitchen"),
                                          ("living room", "the living room"), ("bedroom", "the bedroom"), ("pool", "the pool"), ("street", "the streets"),
                                          ("city", "the city"), ("stadium", "the stadium"), ("field", "the field"), ("garden", "the garden"), ("carpet", "the living room"),
                                          ("restaurant", "the restaurant"), ("road", "the open road"), ("lake", "the lake")]
        let place = places.first { p in t.contains { $0.contains(p.0) } }.map { L($0.1) }
        return (who, place)
    }

    /// Three lines from the tone and what is in the clips, when the phone's own language model isn't there.
    static func templateLines(_ tone: Tone, who: String, place: String?) -> [String] {
        let Who = who.prefix(1).uppercased() + who.dropFirst()
        let at = place ?? L("an ordinary day")
        switch tone {
        case .dramatic:
            return ["\(L("In a world where")) \(at) \(L("was only the beginning…"))", "\(Who) \(L("would face the challenge of a lifetime."))", L("This year… everything changes.")]
        case .funny:
            return ["\(L("Some heroes wear capes.")) \(Who)… \(L("wears whatever is nearby."))", "\(L("Armed with snacks and zero plans,")) \(who) \(L("takes on")) \(at).", L("This year… chaos has a new name.")]
        case .dark:
            return ["\(L("They said")) \(at) \(L("was safe."))", L("They were wrong."), "\(Who)… \(L("is coming."))"]
        case .sporty:
            return [L("Every champion starts somewhere."), "\(L("For")) \(who), \(L("it starts in")) \(at).", L("This season… nothing stands in the way.")]
        case .heartwarming:
            return [L("Some moments are small."), "\(L("But for")) \(who), \(at) \(L("became the whole world."))", L("A story about the ones we love.")]
        }
    }

    /// The narrator's three lines in `tone`, written from what is in the clips: by the phone's own language model
    /// when it has one (Apple Intelligence), checked for length and shape, else from the tone's templates.
    static func write(_ tone: Tone, things: [String], faces: Int, title: String) async -> [String] {
        let s = subject(things, faces: faces)
        let fallback = templateLines(tone, who: s.who, place: s.place)
        guard AIEngine.isAvailable else { return fallback }
        let seen = things.prefix(6).joined(separator: ", ")
        let prompt = """
        Write exactly 3 short movie-trailer narrator lines, one per line, no numbering, no quotes. Tone: \(tone.name). \
        The home video shows: \(seen.isEmpty ? "people" : seen). It is about \(s.who)\(s.place.map { " at \($0)" } ?? ""). \
        Each line at most 12 words. Line 1 opens the story, line 2 raises the stakes, line 3 leads into the film's title "\(title)". \
        Kind and family-friendly; never name real people or brands.
        """
        guard let text = try? await AIEngine.run(instructions: "You write punchy movie trailer narration for family home videos.", prompt: prompt, timeout: 15) else { return fallback }
        let lines = text.split(whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: CharacterSet(charactersIn: " \t\"-•0123456789.)")) }.filter { !$0.isEmpty }
        guard lines.count >= 3, lines.prefix(3).allSatisfy({ $0.split(separator: " ").count <= 16 && $0.count >= 6 }) else { return fallback }
        return Array(lines.prefix(3))
    }

    // MARK: the voice

    /// Voices known to make a good narrator (Apple's richer English voices); others still count by quality.
    static let narrators: Set<String> = ["Evan", "Nathan", "Tom", "Aaron", "Reed", "Alex", "Daniel", "Arthur", "Oliver", "Jamie", "Noah", "Zoe", "Ava", "Samantha"]

    /// The best voice for `line`: the person's own Personal Voice if they've allowed it, else Premium, else Enhanced,
    /// in the line's language, narrator voices first. `quality` says which tier it is (to offer a better download).
    static func narrator(for line: String) -> (voice: AVSpeechSynthesisVoice?, quality: String) {
        let base = voice(for: line)
        let lang = String((base?.language ?? Locale.preferredLanguages.first ?? "en-US").prefix(2))
        guard let list = VoiceList.loadedOnly ?? Optional(VoiceList.all) else { return (base, "default") }
        let mine = list.filter { $0.language.hasPrefix(lang) }
        if AVSpeechSynthesizer.personalVoiceAuthorizationStatus == .authorized, let pv = mine.first(where: { $0.voiceTraits.contains(.isPersonalVoice) }) {
            return (pv, "personal")
        }
        func rank(_ v: AVSpeechSynthesisVoice) -> Int {
            (v.quality == .premium ? 30 : v.quality == .enhanced ? 20 : 0) + (narrators.contains(v.name) ? 3 : 0) + (v.language == base?.language ? 1 : 0)
                - (v.voiceTraits.contains(.isNoveltyVoice) ? 100 : 0)
        }
        guard let best = mine.max(by: { rank($0) < rank($1) }) else { return (base, "default") }
        return (best, best.quality == .premium ? "premium" : best.quality == .enhanced ? "enhanced" : "default")
    }

    /// The voice the last trailer used, for the page and the report.
    nonisolated(unsafe) static var voiceUsed = ""

    private final class Take: @unchecked Sendable { var samples: [Float] = []; var rate = 22_050.0; var done = false; var keep: AnyObject? }

    /// One phrase spoken by `voice`, raw, at its own rate. Waits at most 15 s (the speech service has hung before).
    static func speak(_ text: String, voice: AVSpeechSynthesisVoice?, rate: Double, pitch: Double) async -> (samples: [Float], rate: Double) {
        let u = AVSpeechUtterance(string: text)
        u.voice = voice
        u.rate = Float(min(Double(AVSpeechUtteranceMaximumSpeechRate), Double(AVSpeechUtteranceDefaultSpeechRate) * rate))
        u.pitchMultiplier = Float(pitch)
        let take = Take()
        let gate = DispatchQueue(label: "tenzy.trailer.speak")
        _ = await withCheckedContinuation { (cont: CheckedContinuation<Bool, Never>) in   // waits: 15 seconds, below
            func finish(_ v: Bool) { gate.async { if !take.done { take.done = true; cont.resume(returning: v) } } }
            gate.asyncAfter(deadline: .now() + 15) { finish(false) }
            Thread.detachNewThread {
                let synth = AVSpeechSynthesizer()
                synth.write(u) { buffer in
                    guard let pcm = buffer as? AVAudioPCMBuffer else { return }
                    if pcm.frameLength == 0 { finish(true); return }
                    let n = Int(pcm.frameLength), r = pcm.format.sampleRate
                    var chunk = [Float](repeating: 0, count: n)
                    if let f = pcm.floatChannelData { for i in 0..<n { chunk[i] = f[0][i] } }
                    else if let s = pcm.int16ChannelData { for i in 0..<n { chunk[i] = Float(s[0][i]) / 32768 } }
                    gate.async { take.rate = r; take.samples += chunk }
                }
                gate.async { take.keep = synth }
            }
        }
        return gate.sync { take.keep = nil; return (take.samples, take.rate) }
    }

    /// The phrases of a line, split where a narrator breathes (after "…", commas and full stops), with the pause after each.
    static func phrases(_ line: String, pause: Double) -> [(String, Double)] {
        var out: [(String, Double)] = [], cur = ""
        for ch in line {
            cur.append(ch)
            if ch == "…" || ch == "," || ch == "." || ch == "!" || ch == "?" || ch == ";" {
                let p = ch == "…" ? pause * 1.3 : ch == "," ? pause * 0.6 : pause
                let t = cur.trimmingCharacters(in: .whitespaces)
                if t.count > 1 { out.append((t, p)) }
                cur = ""
            }
        }
        let t = cur.trimmingCharacters(in: .whitespaces)
        if t.count > 1 { out.append((t, 0)) }
        return out
    }

    /// A line in the narrator's voice at Synth.rate: phrase by phrase with real pauses, a little warmth and a small
    /// room — no heavy effects (the old distorted, echoing voice was what sounded fake).
    static func narrate(_ line: String, tone: Tone = .dramatic) async -> [Float] {
        let text = line.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return [] }
        let (voice, q) = narrator(for: text)
        voiceUsed = "\(voice?.name ?? "system") (\(q))"
        let d = tone.delivery
        var out: [Float] = []
        for (phrase, pause) in phrases(text, pause: d.pause) {
            let (raw, rate) = await speak(phrase, voice: voice, rate: d.rate, pitch: d.pitch)
            guard raw.count > Int(0.05 * rate) else { continue }
            out += resample(trimSilence(raw), from: rate)
            out += [Float](repeating: 0, count: Int(pause * Synth.rate))
        }
        guard !out.isEmpty else { return [] }
        var y = VoiceFX.filter(out, "lowshelf", f: 160, gainDB: 3, rate: Synth.rate)
        y = VoiceFX.filter(y, "peak", f: 3000, q: 1, gainDB: 1.5, rate: Synth.rate)
        y = VoiceFX.echoes(y, delays: [0.045, 0.09], decay: 0.1, rate: Synth.rate)
        return VoiceFX.level(y)
    }

    static func trimSilence(_ x: [Float]) -> [Float] {
        let th: Float = 0.01
        guard let a = x.firstIndex(where: { abs($0) > th }), let b = x.lastIndex(where: { abs($0) > th }), b > a else { return x }
        return Array(x[max(0, a - 200)...min(x.count - 1, b + 800)])
    }
    static func resample(_ raw: [Float], from rate: Double) -> [Float] {
        let ratio = rate / Synth.rate
        let n = Int(Double(raw.count) / ratio)
        return (0..<n).map { i in
            let x = Double(i) * ratio, a = Int(x), f = Float(x - Double(a))
            return a + 1 < raw.count ? raw[a] * (1 - f) + raw[a + 1] * f : raw[min(a, raw.count - 1)]
        }
    }

    /// Words a minute of a narration (`words` read in `samples` at Synth.rate, pauses included) — a trailer reads
    /// at about 110–160.
    static func pace(words: Int, samples: Int) -> Double { samples > 0 ? Double(words) / (Double(samples) / Synth.rate) * 60 : 0 }

    // MARK: the edit

    /// The trailer's shots from what the clips hold: the key (slow-motion) part gets the best moments, the montage a
    /// cut on every beat; one clip or photos only are fine (moments come back from other parts, held in slow motion).
    static func plan(_ ps: [Part], clips: [ReelDirector.Clip], style: ReelStyle) -> ReelDirector.Plan? {
        guard !clips.isEmpty, clips.contains(where: { $0.length > 0.15 }) else { return nil }
        var shots: [ReelDirector.Shot] = []
        var used: [Int: [ClosedRange<Double>]] = [:], count: [Int: Int] = [:]
        // The slow part first, so it gets the very best moment.
        let order = ps.indices.sorted { a, b in
            let ka = ps[a].kind == .slow ? 0 : ps[a].kind == .montage ? 2 : 1, kb = ps[b].kind == .slow ? 0 : ps[b].kind == .montage ? 2 : 1
            return ka == kb ? a < b : ka < kb
        }
        var byPart: [Int: [ReelDirector.Shot]] = [:]
        for pi in order where !ps[pi].isCard {
            let p = ps[pi]
            let n = max(1, Int((p.length / max(0.2, p.cut)).rounded()))
            let lasts = p.length / Double(n)
            var list: [ReelDirector.Shot] = []
            for j in 0..<n {
                let slow = p.kind == .slow
                let need = slow ? lasts * 0.45 : lasts
                var best: (Double, Int, Double)?
                for (c, clip) in clips.enumerated() where clip.length > 0.15 {
                    let fits = min(need, clip.length)
                    let steps = clip.photo ? 0 : max(0, Int(((clip.length - fits) / 0.25).rounded(.down)))
                    for k in 0...steps {
                        let from = Double(k) * 0.25
                        let r = from...(from + fits)
                        var sc = ReelDirector.windowScore(clip, from: from, length: fits)
                        if used[c]?.contains(where: { $0.overlaps(r) }) == true { sc -= clip.photo ? 0.1 : 0.8 }
                        sc -= 0.3 * Double(count[c] ?? 0)
                        if list.last?.clip == c && clips.count > 1 { sc -= 0.5 }
                        if best.map({ sc > $0.0 }) ?? true { best = (sc, c, from) }
                    }
                }
                guard let b = best else { continue }
                let have = min(need, clips[b.1].length)
                used[b.1, default: []].append(b.2...(b.2 + have)); count[b.1, default: 0] += 1
                let start = p.start + Double(j) * lasts
                let (f, box) = ReelDirector.focus(clips[b.1], from: b.2, length: have)
                let tr: ReelTransition = j == 0 ? .cut : p.kind == .montage ? (j % 3 == 0 ? .flash : .punch) : p.kind == .slow ? .crossfade : .cut
                list.append(ReelDirector.Shot(clip: b.1, from: b.2, start: start, duration: lasts, pieces: [.init(source: have, lasts: lasts)], transition: tr,
                                              overlap: tr == .crossfade ? min(0.5, lasts * 0.4) : 0, motion: p.kind == .slow ? .push : p.kind == .montage ? .beat : .handheld,
                                              focus: f, faces: box, hero: p.kind == .slow && j == 0, freezeAt: nil))
            }
            byPart[pi] = list
        }
        for pi in ps.indices { shots += byPart[pi] ?? [] }
        guard !shots.isEmpty, let last = ps.last else { return nil }
        return ReelDirector.Plan(shots: shots, total: last.end, beats: hits(ps), drop: ps.first { $0.kind == .slow }?.start, titleSpan: nil,
                                 endSpan: (last.end + 1)...(last.end + 2), fps: 30)
    }

    /// The music for `tone`, made to the parts: the classic score for dramatic and thriller (darker for thriller), and
    /// for the others Tenzy's music in that mood at the trailer's tempo — every card and the title still hit.
    static func score(_ ps: [Part], tone: Tone) -> [Float] {
        if tone == .dramatic { return score(ps) }
        if tone == .dark {
            var s = score(ps)
            s = VoiceFX.filter(s, "lowshelf", f: 120, gainDB: 3, rate: Synth.rate)
            return VoiceFX.level(VoiceFX.filter(s, "peak", f: 2500, q: 0.7, gainDB: -4, rate: Synth.rate))
        }
        let total = (ps.last?.end ?? 0) + 0.5
        let mood = tone == .funny ? "upbeat" : tone == .sporty ? "party" : "chill"
        var out = Synth.track(mood, seconds: total, bpm: bpm).samples
        if out.count < Int(total * Synth.rate) { out += [Float](repeating: 0, count: Int(total * Synth.rate) - out.count) }
        // Cards are quieter (the music drops back under the narrator), the title lands on a big hit.
        for p in ps where p.isCard && p.kind == .card {
            let a = Int(p.start * Synth.rate), b = min(out.count, Int(p.end * Synth.rate))
            if a < b { for i in a..<b { out[i] *= 0.45 } }
        }
        let tk = Synth.taiko()
        for p in ps where p.isCard { Synth.mix(tk, into: &out, at: p.start, gain: 0.8) }
        if let t = ps.first(where: { $0.kind == .title }) {
            let a = Int((t.start - beat / 2) * Synth.rate), b = Int(t.start * Synth.rate)
            for i in max(0, a)..<min(out.count, b) { out[i] = 0 }
            Synth.mix(Synth.braam(33, seconds: t.length), into: &out, at: t.start, gain: 0.9)
            Synth.mix(Synth.kick(punch: 1.2), into: &out, at: t.start, gain: 1)
        }
        if let m = ps.first(where: { $0.kind == .montage }) { Synth.mix(Synth.riser(seconds: m.length), into: &out, at: m.start, gain: 0.7) }
        return VoiceFX.level(out)
    }

    /// Which part of the making is running (shown under UI tests, so a slow run says where it is).
    nonisolated(unsafe) static var stage = ""

    /// Why the last trailer couldn't be made, in plain words with what to do (shown on the page).
    nonisolated(unsafe) static var lastProblem: String?

    /// The trailer in one go. `lines` empty: written from the clips in `tone`.
    static func make(_ sources: [URL], title: String, lines: [String], shape: ReelShape = .tall, short: Bool = false, tone: Tone = .dramatic,
                     progress: ((Double) -> Void)? = nil) async -> URL? {
        guard let e = await prepare(sources, title: title, lines: lines, shape: shape, short: short, tone: tone, progress: { p in progress?(0.4 * p) }) else { return nil }
        stage = "picture"
        let out = await ReelRenderer.export(e.built) { p in progress?(0.4 + 0.6 * p) }
        if out == nil { lastProblem = "Saving the trailer stopped (\(BeatReel.lastProblem ?? "no reason given")). Tap Make again — your clips and words are kept." }
        stage = out == nil ? "picture failed" : "done"
        return out
    }

    /// Reads the clips, writes and speaks the lines, and builds the edit (ready to watch, then save).
    static func prepare(_ urls: [URL], title: String, lines: [String], shape: ReelShape, short: Bool, tone: Tone,
                        progress: ((Double) -> Void)?) async -> (built: ReelRenderer.Built, lines: [String])? {
        lastProblem = nil; BeatReel.lastProblem = nil
        stage = "reading clips"
        let read = await ReelAnalyzer.read(urls, wantThings: true) { p in progress?(0.45 * p) }
        guard !read.sources.isEmpty else {
            lastProblem = urls.isEmpty ? "Add a clip or a photo first." : "None of the \(urls.count) clips could be opened (\(read.skipped.joined(separator: ", "))). Try saving them to Photos again, then pick them."
            return nil
        }
        let name = title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? L("The Adventure") : title.trimmingCharacters(in: .whitespacesAndNewlines)
        let things = read.sources.flatMap(\.things)
        let faces = read.sources.map { s in s.facts.looks.map(\.faces.count).max() ?? 0 }.max() ?? 0
        var said = lines.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
        if said.filter({ !$0.isEmpty }).isEmpty || said == defaultLines { said = await write(tone, things: things, faces: faces, title: name) }
        let fill = templateLines(tone, who: subject(things, faces: faces).who, place: subject(things, faces: faces).place)
        said = (0..<3).map { i in i < said.count && !said[i].isEmpty ? said[i] : fill[i] }
        let spoken = said + [name, L("Coming soon")]
        progress?(0.5)

        let ps = parts(short: short)
        stage = "narrator"
        var sound = score(ps, tone: tone)
        for (i, c) in cues(ps).enumerated() {
            if Task.isCancelled { return nil }
            let v = await narrate(spoken[c.line], tone: tone)
            if !v.isEmpty { mixVoice(v, into: &sound, at: c.at) }
            progress?(0.5 + 0.35 * Double(i + 1) / Double(cues(ps).count))
        }
        sound = VoiceFX.level(sound)
        guard let music = Synth.file(sound, name: "trailer-\(tone.rawValue)") else { lastProblem = "The trailer's sound couldn't be written (the phone may be out of space)."; return nil }

        stage = "edit"
        let style = tone.style
        guard let plan = plan(ps, clips: read.sources.map(\.facts), style: style) else {
            lastProblem = "The clips were too short to cut from (under a fifth of a second). Add a longer clip or a photo."; return nil
        }
        let cards: [ReelRenderer.Card] = ps.filter(\.isCard).map { p in
            let text = p.kind == .title ? spoken[3] : p.kind == .end ? spoken[4] : spoken[p.line ?? 0]
            return ReelRenderer.Card(span: p.start...(p.end - 0.0001), text: text, kind: p.kind == .title ? .title : p.kind == .end ? .end : .line)
        }
        guard let built = await ReelRenderer.build(plan: plan, sources: read.sources, style: style, size: shape.size, music: music, title: nil, endText: nil,
                                                   cards: cards, letterbox: shape == .wide, clipSound: 0.12) else {
            lastProblem = "The trailer couldn't be put together (\(BeatReel.lastProblem ?? "no reason given")). Tap Make again — your clips and words are kept."
            return nil
        }
        progress?(1)
        return (built, said)
    }
}

import AVFoundation
import CoreImage
import NaturalLanguage
import UIKit

/// Movie trailer (26 Nov, Manan: "the most amazing after effects… maximum wow factor"): your clips and photos become a
/// half-minute trailer — black title cards with a deep narrator ("In a world…"), slow-motion shots under the first
/// lines, faster cuts, a montage that builds on a riser, a beat of silence, then the title on a huge hit and
/// "Coming soon". The score, the hits and the narrator are all made on the phone (Synth and the phone's own voices),
/// so the trailer can be posted anywhere.
enum Trailer {





    // MARK: the score

    /// The trailer's music, made to its parts: a drone and a braam on every card, slow drums under the slow shots,
    /// quicker drums, a montage that builds on a riser, half a beat of silence, then the biggest hit on the title.
    static func score(_ parts: [Part]) -> [Float] {
        let rate = Synth.rate
        let total = (parts.last?.end ?? 0) + 0.5
        var out = [Float](repeating: 0, count: Int(total * rate))
        let roots = [33, 41, 36, 43], chords = [[57, 60, 64], [53, 57, 60], [48, 52, 55], [55, 59, 62]]   // Am F C G
        let tk = Synth.taiko(), k = Synth.kick(punch: 1.2)
        for p in parts {
            let firstBar = Int((p.start / bar).rounded())
            let bars = max(1, Int((p.length / bar).rounded(.down)))
            for b in 0..<bars {
                let t0 = p.start + Double(b) * bar, j = (firstBar + b) % 4
                let bright: Double = p.kind == .montage ? 2200 : p.isCard ? 800 : 1300
                Synth.mix(Synth.pad(chords[j].map { $0 - 12 }, seconds: bar, brightness: bright), into: &out, at: t0, gain: p.isCard ? 0.6 : 0.8)
                switch p.kind {
                case .slow:
                    Synth.mix(tk, into: &out, at: t0, gain: 0.75); Synth.mix(tk, into: &out, at: t0 + 2 * beat, gain: 0.55)
                case .shots:
                    for q in 0..<4 { Synth.mix(tk, into: &out, at: t0 + Double(q) * beat, gain: q % 2 == 0 ? 0.8 : 0.55) }
                    Synth.mix(k, into: &out, at: t0, gain: 0.7); Synth.mix(k, into: &out, at: t0 + 2 * beat, gain: 0.6)
                case .montage:
                    let lift = Float(0.6 + 0.4 * Double(b) / Double(max(1, bars - 1)))
                    for e in 0..<8 { Synth.mix(tk, into: &out, at: t0 + Double(e) * beat / 2, gain: (e % 2 == 0 ? 0.75 : 0.5) * lift) }
                    for q in 0..<4 { Synth.mix(k, into: &out, at: t0 + Double(q) * beat, gain: 0.7 * lift) }
                default: break
                }
            }
            switch p.kind {
            case .card:
                Synth.mix(Synth.braam(roots[firstBar % 4], seconds: bar * 1.2), into: &out, at: p.start, gain: 0.9)
                Synth.mix(tk, into: &out, at: p.start, gain: 0.8)
            case .montage:
                Synth.mix(Synth.riser(seconds: p.length), into: &out, at: p.start, gain: 0.9)
            case .title:
                Synth.mix(Synth.braam(33, seconds: p.length), into: &out, at: p.start, gain: 1)
                Synth.mix(tk, into: &out, at: p.start, gain: 1); Synth.mix(k, into: &out, at: p.start, gain: 1)
                Synth.mix(tk, into: &out, at: p.start + bar, gain: 0.6)
            case .end:
                Synth.mix(tk, into: &out, at: p.start, gain: 0.55)
                Synth.mix(Synth.pad(chords[0], seconds: p.length, brightness: 1600), into: &out, at: p.start, gain: 0.7)
            default: break
            }
        }
        // The held breath: half a beat of nothing right before the title lands.
        if let title = parts.first(where: { $0.kind == .title }) {
            let a = Int((title.start - beat / 2) * rate), b = Int(title.start * rate)
            for i in max(0, a)..<min(out.count, b) { out[i] = 0 }
        }
        return VoiceFX.level(out)
    }

    // MARK: the narrator

    private final class Sink: @unchecked Sendable { var samples: [Float] = []; var rate = 22_050.0; var done = false; var keep: AnyObject? }

    /// `text` in a deep trailer voice (the phone's own voice, spoken slowly and low, given a big room), at Synth.rate.
    /// Made on the phone; empty if the phone has no voice for the language.
    static func narrate(_ text: String) async -> [Float] {
        let line = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !line.isEmpty else { return [] }
        let u = AVSpeechUtterance(string: line)
        u.voice = voice(for: line)
        u.rate = AVSpeechUtteranceDefaultSpeechRate * 0.82
        u.pitchMultiplier = 0.62
        u.volume = 1
        let sink = Sink()
        let gate = DispatchQueue(label: "tenzy.trailer.voice")
        _ = await withCheckedContinuation { (cont: CheckedContinuation<Bool, Never>) in  // waits: 20 seconds, below
            func finish(_ v: Bool) { gate.async { if !sink.done { sink.done = true; cont.resume(returning: v) } } }
            gate.asyncAfter(deadline: .now() + 20) { finish(false) }
            // The synthesizer is made and started on a thread of its own: on 9 Dec the speech service hung inside
            // write(), and doing that on a Swift task thread starved the pool until nothing else could run.
            Thread.detachNewThread {
                let synth = AVSpeechSynthesizer()
                synth.write(u) { buffer in
                    guard let pcm = buffer as? AVAudioPCMBuffer else { return }
                    if pcm.frameLength == 0 { finish(true); return }
                    let n = Int(pcm.frameLength), r = pcm.format.sampleRate
                    var chunk = [Float](repeating: 0, count: n)
                    if let f = pcm.floatChannelData { for i in 0..<n { chunk[i] = f[0][i] } }
                    else if let s = pcm.int16ChannelData { for i in 0..<n { chunk[i] = Float(s[0][i]) / 32768 } }
                    gate.async { sink.rate = r; sink.samples += chunk }
                }
                gate.async { sink.keep = synth }
            }
        }
        // Read on the gate, and let the synthesizer go (a late buffer after a timeout just lands in a dropped sink).
        let (raw, rate) = gate.sync { () -> ([Float], Double) in sink.keep = nil; return (sink.samples, sink.rate) }
        guard raw.count > Int(0.1 * rate) else { return [] }
        // To the music's rate, then the trailer sound: more chest, a little edge, a big hall.
        let ratio = rate / Synth.rate
        let n = Int(Double(raw.count) / ratio)
        var y = (0..<n).map { i -> Float in
            let x = Double(i) * ratio, a = Int(x), f = Float(x - Double(a))
            return a + 1 < raw.count ? raw[a] * (1 - f) + raw[a + 1] * f : raw[min(a, raw.count - 1)]
        }
        y = VoiceFX.filter(y, "lowshelf", f: 140, gainDB: 6, rate: Synth.rate)
        y = VoiceFX.filter(y, "peak", f: 2800, q: 1, gainDB: 3, rate: Synth.rate)
        y = VoiceFX.drive(y, amount: 1.3)
        y = VoiceFX.echoes(y, delays: [0.11, 0.19], decay: 0.22, rate: Synth.rate)
        return VoiceFX.level(y)
    }

    /// A voice in the language the line is written in (a typed English title on a Hindi phone is read in English).
    static func voice(for line: String) -> AVSpeechSynthesisVoice? {
        let phone = Locale.preferredLanguages.first ?? "en-US"
        let r = NLLanguageRecognizer(); r.processString(line)
        // Only a clear reading counts (two words can look like anything); otherwise the phone's own language.
        let written = r.languageHypotheses(withMaximum: 1).first.flatMap { $0.value > 0.6 ? $0.key.rawValue : nil }
        let lang = written.map { w in phone.hasPrefix(w) ? phone : w } ?? phone
        let base = String(lang.prefix(2))
        // The richest voice installed for it (the phone's own accent wins a tie), else the system's choice.
        func rank(_ v: AVSpeechSynthesisVoice) -> Int { v.quality.rawValue * 2 + (v.language == lang ? 1 : 0) }
        // 9 Dec: never wait for the voice list here — if listing the phone's voices stalls, the trailer stayed
        // "Making your trailer…" for good. Use the list only once it has loaded; otherwise the system's voice.
        guard let list = VoiceList.loadedOnly else { VoiceList.warm(); return AVSpeechSynthesisVoice(language: lang) ?? AVSpeechSynthesisVoice(language: "en-US") }
        return list.filter { $0.language.hasPrefix(base) }.max { rank($0) < rank($1) }
            ?? AVSpeechSynthesisVoice(language: lang) ?? AVSpeechSynthesisVoice(language: "en-US")
    }


    /// The narrator over the music, the music dipping under the voice so every word is heard.
    static func mixVoice(_ voice: [Float], into music: inout [Float], at t: Double) {
        let start = Int(t * Synth.rate)
        guard start < music.count, !voice.isEmpty else { return }
        let w = Int(0.04 * Synth.rate)
        var env: Float = 0
        for i in voice.indices where start + i < music.count {
            let v = abs(voice[i]); env = v > env ? v : env * (1 - 1 / Float(w))
            music[start + i] = music[start + i] * (1 - 0.55 * min(1, env * 4)) + voice[i] * 0.9
        }
    }

    // MARK: the cards


    /// A card's words, drawn once per text and size: tall serif capitals, spaced wide, softly glowing.
    final class Cards: @unchecked Sendable {
        private var made: [String: CIImage] = [:]
        private let lock = NSLock()
        func image(_ text: String, style: CardStyle, size: CGSize) -> CIImage? {
            let key = "\(text)|\(style)|\(Int(size.width))"
            lock.lock(); defer { lock.unlock() }
            if let m = made[key] { return m }
            guard let ui = Trailer.card(text, style: style, width: size.width, height: size.height), let cg = ui.cgImage else { return nil }
            let img = CIImage(cgImage: cg)
            let placed = img.transformed(by: CGAffineTransform(translationX: (size.width - img.extent.width) / 2, y: (size.height - img.extent.height) / 2))
            made[key] = placed
            return placed
        }
    }

    static func card(_ text: String, style: CardStyle, width: CGFloat, height: CGFloat = .greatestFiniteMagnitude) -> UIImage? {
        let words = text.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        guard !words.isEmpty, width > 0 else { return nil }
        // Letters by the width of a tall frame, a little bigger in a wide one, and smaller until the words fit.
        let fit = min(width, height * 1.25)
        for k in stride(from: 1.0, through: 0.4, by: -0.12) {
            guard let img = card(words, style: style, width: width, letters: fit * k * (style == .title ? 0.12 : style == .end ? 0.06 : 0.062)) else { return nil }
            if img.size.height <= height * 0.86 || k < 0.5 { return img }
        }
        return nil
    }
    private static func card(_ words: String, style: CardStyle, width: CGFloat, letters size: CGFloat) -> UIImage? {
        let font = UIFont(name: "Didot-Bold", size: size) ?? UIFont(name: "Georgia-Bold", size: size) ?? .boldSystemFont(ofSize: size)
        let para = NSMutableParagraphStyle(); para.alignment = .center; para.lineBreakMode = .byWordWrapping; para.lineSpacing = size * 0.25
        let glow = NSShadow(); glow.shadowColor = UIColor(red: 1, green: 0.85, blue: 0.55, alpha: style == .title ? 0.75 : 0.45)
        glow.shadowBlurRadius = size * 0.5; glow.shadowOffset = .zero
        let color = style == .title ? UIColor(red: 1, green: 0.93, blue: 0.78, alpha: 1) : UIColor(white: 0.95, alpha: 1)
        let s = NSAttributedString(string: words, attributes: [.font: font, .foregroundColor: color, .paragraphStyle: para, .shadow: glow, .kern: size * 0.12])
        let maxW = width * 0.84
        let box = s.boundingRect(with: CGSize(width: maxW, height: .greatestFiniteMagnitude), options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil)
        let pad = size
        let out = CGSize(width: ceil(min(maxW, box.width)) + pad * 2, height: ceil(box.height) + pad * 2)
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = false
        return UIGraphicsImageRenderer(size: out, format: fmt).image { _ in
            s.draw(with: CGRect(x: pad, y: pad, width: out.width - pad * 2, height: out.height - pad * 2), options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil)
        }
    }



    // MARK: making it

    /// The default lines, in the person's language. Line 3 is the title, line 4 the ending.
    static var defaultLines: [String] { [L("In a world where anything can happen…"), L("One story was waiting to be told."), L("This year, get ready for…")] }

    /// The trailer from `sources` (videos; photos become clips first), with `lines` on the three cards and `title`.
    /// Which part of the making is running — shown on the page in UI tests only, so a slow run says where it is.
    nonisolated(unsafe) static var stage = ""

    static func make(_ sources: [URL], title: String, lines: [String], shape: ReelShape = .tall, short: Bool = false, progress: ((Double) -> Void)? = nil) async -> URL? {
        stage = "loading clips"
        let srcs = await BeatReel.load(sources)
        guard !srcs.isEmpty else { return nil }
        let ps = parts(short: short)
        let cuts = cuts(ps, lengths: srcs.map(\.length))
        let name = title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? L("The Adventure") : title.trimmingCharacters(in: .whitespacesAndNewlines)
        var said = (0..<3).map { i in i < lines.count && !lines[i].trimmingCharacters(in: .whitespaces).isEmpty ? lines[i] : defaultLines[i] }
        said += [name, L("Coming soon")]
        let spoken = said
        progress?(0.02)
        let spots = cues(ps)

        // The sound: the score, with the narrator on top.
        var sound = score(ps)
        var voiceWorks = true
        for (i, c) in spots.enumerated() {
            if Task.isCancelled { return nil }
            stage = "narrator \(i + 1)/\(spots.count)"
            // A line the phone's voice won't make in 30 s is left silent rather than holding the whole trailer (9 Dec),
            // and once the voice has hung, the rest go silent too instead of waiting 30 s each.
            let text = spoken[c.line]
            if voiceWorks, let v = await Deadline.run(30, { await narrate(text) }) { mixVoice(v, into: &sound, at: c.at) }
            else { voiceWorks = false }
            progress?(0.02 + 0.08 * Double(i + 1) / Double(spots.count))
        }
        sound = VoiceFX.level(sound)

        stage = "cutting"
        guard let cut = await BeatReel.assemble(srcs, cuts: cuts, hold: 0, audio: sound, size: shape.size, progress: { p in progress?(0.1 + 0.4 * p) }) else { return nil }
        progress?(0.5)

        // The picture: the cards drawn over their moments, the cinema look on the shots, a flash and a punch on hits.
        let asset = AVURLAsset(url: cut.url)
        let duration = cut.seconds
        var recipe = VideoFX.Recipe(look: "cinema", light: "vignette", motion: "pulse", texture: "bars")
        recipe.amount = 0.65
        let kit = VideoFX.Kit(recipe)
        let h = hits(ps)
        let titleAt = ps.first { $0.kind == .title }?.start ?? -1
        let cards = Cards()
        let cardParts = ps.filter(\.isCard)
        guard let vc = try? await AVMutableVideoComposition.videoComposition(with: asset, applyingCIFiltersWithHandler: { request in
            let render = request.renderSize, rect = CGRect(origin: .zero, size: render)
            let t = request.compositionTime.seconds
            var img: CIImage
            if let p = cardParts.first(where: { t >= $0.start && t < $0.end }) {
                let style: CardStyle = p.kind == .title ? .title : p.kind == .end ? .end : .line
                let text = p.kind == .title ? spoken[3] : p.kind == .end ? spoken[4] : spoken[p.line ?? 0]
                img = CIImage(color: .black).cropped(to: rect)
                if let words = cards.image(text, style: style, size: render) {
                    let l = cardLook(dt: t - p.start, length: p.length, style: style)
                    let cx = render.width / 2, cy = render.height / 2
                    let grown = words.transformed(by: CGAffineTransform(translationX: -cx, y: -cy).concatenating(CGAffineTransform(scaleX: l.scale, y: l.scale))
                        .concatenating(CGAffineTransform(translationX: cx, y: cy)))
                    img = grown.applyingFilter("CIColorMatrix", parameters: ["inputAVector": CIVector(x: 0, y: 0, z: 0, w: l.alpha)]).composited(over: img)
                }
            } else {
                var src = request.sourceImage
                if src.extent.origin != .zero { src = src.transformed(by: CGAffineTransform(translationX: -src.extent.minX, y: -src.extent.minY)) }
                img = VideoFX.frame(src, t: t, duration: duration, size: render, kit: kit, beats: h, caption: nil)
            }
            let f = flash(t, hits: h, title: titleAt)
            if f > 0 { img = CIImage(color: CIColor(red: 1, green: 0.97, blue: 0.9, alpha: f)).cropped(to: rect).composited(over: img) }
            request.finish(with: img.cropped(to: rect), context: nil)
        }) else { return nil }
        vc.inStandardColor()

        guard let s = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetHighestQuality) else { return nil }
        let out = VideoEngine.tempURL("mp4")
        s.outputURL = out; s.outputFileType = .mp4; s.videoComposition = vc; s.metadata = []
        let poll = Task { while !Task.isCancelled { progress?(0.5 + 0.5 * Double(s.progress)); try? await Task.sleep(nanoseconds: 300_000_000) } }
        stage = "picture"
        let ok = await VideoEngine.run(s, seconds: duration)
        poll.cancel()
        stage = ok ? "done" : "picture failed"
        if !ok { BeatReel.problem("the trailer's picture pass didn't save: \(s.error?.localizedDescription ?? "no error given")") }
        try? FileManager.default.removeItem(at: cut.url)
        progress?(1)
        return ok ? out : nil
    }
}

import ImageIO
import AVFoundation
import PDFKit
import SoundAnalysis
import UIKit
import Vision

/// The app's half of WhatIsItEyes: anything given, from its bytes to the line of facts. The Share sheet has only the half that looks at pictures and PDFs.
extension WhatIsItEyes {
    /// What the whole look found: the answer, the words that were read (so nothing is read twice), and the line of facts for the page.
    struct Seen: Equatable, Sendable { var answer: WhatIsIt.Answer; var text = ""; var facts: [String] = []; var pages = 0, seconds = 0.0 }

    /// At once: the type and its state, from the bytes.
    static func type(of g: Given) -> RealType.Found {
        if g.fault == .empty { return .init(type: .other, ext: "", state: .empty) }
        if g.fault == .damaged { return .init(type: .other, ext: "", state: .damaged) }
        if let u = g.source, u.isFileURL { return RealType.of(u) }
        switch g.payload {
        case .image: return .init(type: .photo, ext: "jpg")
        case .file(let d, let ext): return RealType.of(d, ext: ext)
        case .video(let u): return RealType.of(u)
        case .text(let t): return .init(type: WhatIsIt.link(t) ? .link : .text, ext: "txt")
        }
    }

    static func see(_ g: Given) async -> Seen {
        let found = await OffPool.run { type(of: g) }
        if g.count > 1 { return await several(g.all) }
        var seen = await see(g.payload, found)
        // The on-phone model's look, where this iPhone has it, at a photo the engine wasn't sure about.
        if !seen.answer.sure, seen.answer.type == .photo, WhatIsItAI.available {
            let img: UIImage? = { switch g.payload { case .image(let i): return i; case .file(let d, _): return UIImage.downsampled(d, maxDimension: 1024); default: return nil } }()
            if let img { seen.answer = await WhatIsItAI.judge(seen.answer, image: img, words: seen.text) }
        }
        // Clues from outside the picture and what this person taught: they change which guesses come first, never "sure".
        WhatIsItHints.apply(&seen.answer, name: g.name, taught: WhatIsItHints.taught())
        return seen
    }

    /// Several photos: the first, the middle and the last are looked at at once, for an early guess.
    static func several(_ all: [ChainPayload]) async -> Seen { await together(all.count <= 3 ? all : [all[0], all[all.count / 2], all[all.count - 1]]) }
    /// All of them (up to thirty): what the page says for good. A pile with one odd photo in it is never called by the name of the rest.
    static func every(_ all: [ChainPayload]) async -> Seen { await together(Array(all.prefix(ManyReceipts.most))) }
    private static func together(_ some: [ChainPayload]) async -> Seen {
        var each: [Seen] = []
        for p in some { if Task.isCancelled { break }; each.append(await see(p, RealType.Found(type: .photo, ext: "jpg"))) }
        return Seen(answer: WhatIsIt.together(each.map(\.answer)), text: each.map(\.text).joined(separator: "\n\n"))
    }

    /// Is this picture surely a receipt or a restaurant bill? Asked only of one with some words on it.
    static func isReceipt(_ img: UIImage, _ words: String) async -> Bool {
        guard words.split(whereSeparator: { $0.isWhitespace }).count >= 8, let l = await photo(Carried(v: { img }), png: nil) else { return false }
        let a = await OffPool.run { WhatIsIt.decide(l) }; return a.sure && [.receipt, .restaurantBill].contains(a.subject)
    }
    static func see(_ p: ChainPayload, _ found: RealType.Found) async -> Seen {
        var look = WhatIsIt.Look(type: found.type); look.state = found.state
        guard found.state != .empty, found.state != .damaged else { return Seen(answer: WhatIsIt.decide(look)) }
        var words = ""
        switch p {
        case .text(let t): look.text = String(t.prefix(20_000)); look.scam = ScamAnalyzer.analyze(String(t.prefix(4000))).verdict == .likelyScam; words = t; if found.type == .photo || found.type == .pdf { look.type = .text }
        case .image(let img): look = await photo(Carried(v: { img.cgImage != nil ? img : nil }), png: nil) ?? look
        case .file(let d, _):
            switch found.type {
            case .photo, .gif:
                if let l = await photo(Carried(v: { UIImage.downsampled(d, maxDimension: 2400) }), png: found.ext == "png" ? d : nil) { look = l; look.type = found.type }
                // Where it came from, from its own details (location never read): a screenshot is a screen whatever its shape.
                if let src = CGImageSourceCreateWithData(d as CFData, nil), let props = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [String: Any] {
                    look.origin = PictureOrigin.of(props, png: found.ext == "png")
                    if look.origin == .screenshot { look.screenshot = true }
                }
            case .pdf: if found.state != .locked { look = await pdf(d) ?? look }
            case .audio: if let u = await OffPool.run({ ToolHandoff.fileURL(p, name: "look") }) { look = await played(u, look); try? FileManager.default.removeItem(at: u) }
            default: break
            }
        case .video(let u): look = await played(u, look)
        }
        if words.isEmpty { words = look.text }
        let done = look
        let answer = await OffPool.run { WhatIsIt.decide(done) }
        return Seen(answer: answer, text: words, facts: await OffPool.run { facts(answer, words) }, pages: look.type == .pdf ? look.pages : 0, seconds: look.seconds)
    }

    // MARK: sound and video

    static func played(_ u: URL, _ given: WhatIsIt.Look) async -> WhatIsIt.Look {
        var l = given; let a = AVURLAsset(url: u)
        l.seconds = (try? await a.load(.duration).seconds) ?? 0; if !l.seconds.isFinite { l.seconds = 0 }
        if let v = try? await a.loadTracks(withMediaType: .video).first, let (size, turn, fps) = try? await v.load(.naturalSize, .preferredTransform, .nominalFrameRate) {
            let r = size.applying(turn); l.width = abs(r.width); l.height = abs(r.height); l.fps = Double(fps)
            // A phone's screen recorded: taller than any camera films, or named so by the phone.
            l.screenshot = l.height / max(1, l.width) >= 1.95 || u.lastPathComponent.lowercased().hasPrefix("rpreplay")
        }
        l.sound = ((try? await a.loadTracks(withMediaType: .audio).isEmpty) ?? true) == false
        if l.type == .audio, l.sound, let (talk, music) = await listen(u) { l.talk = talk; l.music = music }
        return l
    }

    /// The first twenty seconds, told apart by the phone's own sound reader: talk or music. The sound is decoded by AudioStream first and handed over as
    /// plain samples: Apple's reader for whole files closes the app on kinds it can't step through (24 Dec, an old phone's .amr), and that can't be caught.
    private static func listen(_ u: URL) async -> (Double, Double)? {
        final class Heard: @unchecked Sendable { var samples: [Float] = [] }
        let heard = Heard(), rate = 16_000.0
        return await Deadline.wait(for: .vision, 8) { () -> (Double, Double)? in
            _ = await AudioStream.read(u, rate: rate, channels: 1, to: 20) { p, _ in heard.samples.append(contentsOf: p); return heard.samples.count < Int(20 * rate) }
            return await OffPool.run { told(heard.samples, rate) }
        } ?? nil
    }
    private static func told(_ samples: [Float], _ rate: Double) -> (Double, Double)? {
        final class Ear: NSObject, SNResultsObserving {
            var talk: [Double] = [], music: [Double] = []
            func request(_ request: SNRequest, didProduce result: SNResult) {
                guard let r = result as? SNClassificationResult else { return }
                func c(_ n: [String]) -> Double { n.compactMap { r.classification(forIdentifier: $0)?.confidence }.max() ?? 0 }
                talk.append(c(["speech", "whispering", "shout"])); music.append(c(["music", "singing", "guitar", "piano", "drum_kit"]))
            }
        }
        guard samples.count >= Int(rate), let format = AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: rate, channels: 1, interleaved: false),
              let all = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(samples.count)), let to = all.floatChannelData?[0],
              let q = try? SNClassifySoundRequest(classifierIdentifier: .version1) else { return nil }
        samples.withUnsafeBufferPointer { if let from = $0.baseAddress { to.update(from: from, count: samples.count) } }
        all.frameLength = AVAudioFrameCount(samples.count)
        let an = SNAudioStreamAnalyzer(format: format), ear = Ear()
        guard (try? an.add(q, withObserver: ear)) != nil else { return nil }
        an.analyze(all, atAudioFramePosition: 0); an.completeAnalysis()
        guard !ear.talk.isEmpty else { return nil }
        return (ear.talk.reduce(0, +) / Double(ear.talk.count), ear.music.reduce(0, +) / Double(ear.music.count))
    }

    // MARK: the facts on the card

    /// "$48.20 · 3 Dec": only what was read for certain. A total the lines don't bear out is left off rather than shown wrong.
    static func facts(_ a: WhatIsIt.Answer, _ text: String) -> [String] {
        guard a.sure, let s = a.subject, !text.isEmpty else { return [] }
        func day(_ d: Date) -> String { d.formatted(.dateTime.day().month(.abbreviated).locale(Localizer.shared.locale)) }
        switch s {
        case .receipt, .restaurantBill, .invoice:
            let r = DataGrab.receipt(text); guard DataGrab.check(r) == nil else { return [] }
            return [r.total.map { L("Total") + " " + PaperMoney.said($0, r.currency, text) }, r.date.map(day)].compactMap { $0 }
        case .bill:
            let r = ScanSmart.read(text)
            return [r.amount.map { PaperMoney.said($0, "", text) }, r.due.map { L("due") + " " + day($0) }].compactMap { $0 }
        case .poster, .ticket, .event:
            return DataGrab.event(text).start.map { [day($0)] } ?? []
        default: return []
        }
    }
}

/// An amount the way the paper wrote it: its own sign when it has one.
enum PaperMoney {
    static func said(_ v: Double, _ currency: String, _ text: String) -> String {
        let sign = currency.isEmpty ? ["$", "€", "£", "₹", "¥"].first { text.contains($0) } ?? "" : currency
        let n = v == v.rounded() && ["¥", "₹"].contains(sign) ? String(Int(v)) : String(format: "%.2f", v)
        return sign.count > 1 ? "\(n) \(sign)" : sign + n
    }
}

/// "3 min", "45 s", "1 h 20 min", in the app's language.
enum LengthWords {
    static func of(_ s: Double) -> String {
        guard s.isFinite, s > 0 else { return "" }
        let whole = s < 90 ? s.rounded() : (s / 60).rounded() * 60
        return Duration.seconds(whole).formatted(.units(allowed: [.hours, .minutes, .seconds], width: .abbreviated, maximumUnitCount: 2).locale(Localizer.shared.locale))
    }
}

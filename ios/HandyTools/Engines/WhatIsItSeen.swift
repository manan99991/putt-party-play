import AVFoundation
import PDFKit
import SoundAnalysis
import UIKit
import Vision

/// The app's half of WhatIsItEyes: anything given, from its bytes to the line of facts. The Share sheet has only the half that looks at pictures and PDFs.
extension WhatIsItEyes {
    /// What the whole look found: the answer, the words that were read (so nothing is read twice), and the line of facts for the page.
    struct Seen: Equatable, Sendable { var answer: WhatIsIt.Answer; var text = ""; var facts: [String] = [] }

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
        return await see(g.payload, found)
    }

    /// Several photos: each is looked at (the first eight), then what they are together.
    static func several(_ all: [ChainPayload]) async -> Seen {
        var each: [Seen] = []
        for p in all.prefix(8) { if Task.isCancelled { break }; each.append(await see(p, RealType.Found(type: .photo, ext: "jpg"))) }
        return Seen(answer: WhatIsIt.together(each.map(\.answer)), text: each.map(\.text).joined(separator: "\n\n"))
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
            case .photo, .gif: if let l = await photo(Carried(v: { UIImage.downsampled(d, maxDimension: 2400) }), png: found.ext == "png" ? d : nil) { look = l; look.type = found.type }
            case .pdf: if found.state != .locked { look = await pdf(d) ?? look }
            case .audio: if let u = await OffPool.run({ ToolHandoff.fileURL(p, name: "look") }) { look = await played(u, look); try? FileManager.default.removeItem(at: u) }
            default: break
            }
        case .video(let u): look = await played(u, look)
        }
        if words.isEmpty { words = look.text }
        let done = look
        let answer = await OffPool.run { WhatIsIt.decide(done) }
        return Seen(answer: answer, text: words, facts: await OffPool.run { facts(answer, words) })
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

    /// The first twenty seconds, told apart by the phone's own sound reader: talk or music.
    private static func listen(_ u: URL) async -> (Double, Double)? {
        await Deadline.wait(for: .vision, 6) { await OffPool.run { () -> (Double, Double)? in
            final class Ear: NSObject, SNResultsObserving {
                var talk: [Double] = [], music: [Double] = []; weak var on: SNAudioFileAnalyzer?
                func request(_ request: SNRequest, didProduce result: SNResult) {
                    guard let r = result as? SNClassificationResult else { return }
                    func c(_ n: [String]) -> Double { n.compactMap { r.classification(forIdentifier: $0)?.confidence }.max() ?? 0 }
                    talk.append(c(["speech", "whispering", "shout"])); music.append(c(["music", "singing", "guitar", "piano", "drum_kit"]))
                    if r.timeRange.end.seconds > 20 { on?.cancelAnalysis() }
                }
            }
            guard let an = try? SNAudioFileAnalyzer(url: u), let q = try? SNClassifySoundRequest(classifierIdentifier: .version1) else { return nil }
            let ear = Ear(); ear.on = an
            guard (try? an.add(q, withObserver: ear)) != nil else { return nil }
            an.analyze()
            guard !ear.talk.isEmpty else { return nil }
            return (ear.talk.reduce(0, +) / Double(ear.talk.count), ear.music.reduce(0, +) / Double(ear.music.count))
        } } ?? nil
    }

    // MARK: the facts on the card

    /// "$48.20 · 3 Dec": only what was read for certain. A total the lines don't bear out is left off rather than shown wrong.
    static func facts(_ a: WhatIsIt.Answer, _ text: String) -> [String] {
        guard a.sure, let s = a.subject, !text.isEmpty else { return [] }
        func day(_ d: Date) -> String { d.formatted(.dateTime.day().month(.abbreviated).locale(Localizer.shared.locale)) }
        switch s {
        case .receipt, .restaurantBill, .invoice:
            let r = DataGrab.receipt(text); guard DataGrab.check(r) == nil else { return [] }
            return [r.merchant.isEmpty ? nil : r.merchant, r.total.map { PaperMoney.said($0, r.currency, text) }, r.date.map(day)].compactMap { $0 }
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

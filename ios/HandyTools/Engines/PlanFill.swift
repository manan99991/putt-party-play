import Foundation

/// What a plan still owes the sentence it came from. The same as Android's PlanFill.kt (24 Dec): change them together. The settings that were said go in,
/// whatever language they were said in; a part that isn't in the plan is offered as one step to add when a step does it; and a request the rules couldn't
/// read gets the step whose own examples come closest. Causes, not sentences: nothing here knows a particular request. Pure, tested.
enum PlanFill {
    /// What people say for each step: compared with a request the way `NearTools` does for tools.
    static let said: [Block: [String]] = [
        Block.readText: ["get the text out of a photo", "read the words in a picture", "type up a handwritten page", "copy the text from a screenshot"],
        Block.pullReceipt: ["what did I buy on this receipt", "find the total on a receipt"], Block.expenseRow: ["receipt as one row in a sheet", "log this expense"], Block.addToList: ["add it to my list", "keep a running list"],
        Block.summarize: ["sum it up", "make bullet points", "give me the main points", "short version of a long text"], Block.actionItems: ["to do list from a photo", "shopping list from a photo", "checklist from this text", "who has to do what", "tasks from my notes"],
        Block.shrinkImage: ["make the photo smaller", "photo under a size limit"], Block.videoShrink: ["make the video smaller"], Block.pdfShrink: ["make the pdf smaller"],
        Block.stripLocation: ["take out where and when the photo was taken", "remove the location", "remove the place and date from a photo", "forget where it was taken"], Block.convertImage: ["save the photo as jpg", "change the photo format"],
        Block.hideSensitive: ["hide faces", "cover the names and numbers", "blur a number plate", "hide what's private"], Block.emojiFaces: ["put an emoji over a face"], Block.cutout: ["cut out the person", "remove the background", "see-through background"],
        Block.sticker: ["make a sticker"], Block.enhance: ["make the photo brighter", "make a dull photo better", "sharpen a photo"], Block.passportPhoto: ["passport photo", "id photo"], Block.resizePhoto: ["exact size in pixels", "make the photo square"],
        Block.watermark: ["write words across a photo", "put a watermark on it", "stamp draft across a photo"], Block.stamp: ["put the date on a photo", "date stamp on a picture", "sign a photo", "add my signature"], Block.meme: ["make a meme", "big words on a photo"],
        Block.artFilter: ["turn a photo into a drawing", "black and white photo", "make it look like a cartoon"], Block.photoPdf: ["turn a photo into a pdf"], Block.textPdf: ["save the text as a pdf", "turn text into a pdf"],
        Block.pdfLock: ["lock the pdf with a password"], Block.pdfText: ["get the text out of a pdf"], Block.translate: ["translate it"], Block.readAloud: ["read it out loud", "turn text into audio"],
        Block.rewrite: ["make it sound friendlier", "rewrite it more formal"], Block.scamCheck: ["is this a scam", "is this message safe", "is it fake"], Block.calendarEvent: ["put it in my calendar"], Block.businessCard: ["make a contact from a card"],
        Block.makeTable: ["turn it into a spreadsheet", "table from a photo"], Block.pullDetails: ["find the phone numbers and emails"], Block.identify: ["what plant is this", "what is this thing"], Block.readCode: ["what does this qr code say"], Block.makeQr: ["make a qr code"],
        Block.speechText: ["write out what is said in a recording", "voice memo to text"], Block.voiceChange: ["make my voice funny", "change a voice"], Block.videoMute: ["remove the sound from a video"], Block.videoAudio: ["keep only the sound of a video"],
        Block.videoTrim: ["keep the first seconds of a video"], Block.videoCaptions: ["add subtitles to a video"], Block.videoGif: ["make a gif from a video"], Block.videoStill: ["take a photo out of a video"], Block.videoRotate: ["turn a sideways video"],
        Block.videoVertical: ["make the video tall"], Block.videoSpeed: ["slow the video down", "make the video faster"], Block.videoLoop: ["play the video backwards"], Block.priceCompare: ["which one is cheaper"], Block.cleanLinks: ["take the tracking off a link"],
        Block.cleanText: ["tidy up the text"], Block.pageText: ["read a web page"], Block.describe: ["describe the photo"], Block.wifiQr: ["code for my wifi"], Block.returnBy: ["remind me before the return date"]]

    private struct Line { let block: Block; let words: Set<String> }
    private static let lines: [Line] = said.sorted { $0.key.rawValue < $1.key.rawValue }.flatMap { b, l in l.map { Line(block: b, words: Set(NearTools.words($0))) } }
    private static let weight: [String: Double] = {
        var m: [String: Set<Block>] = [:]; for l in lines { for w in l.words { m[w, default: []].insert(l.block) } }
        return m.mapValues { 0.35 + log(1 + Double(said.count) / Double($0.count)) }
    }()
    private static let nouns = Set(NearTools.words("photo picture video clip recording audio voice memo pdf page file text message email letter document note phone"))
    /// Steps by how close one of their examples comes to `text`. `acts`: only by what should happen, not by the thing it happens to: "crop this pdf" isn't
    /// close to "read this pdf".
    static func ranked(_ text: String, acts: Bool = false) -> [(Block, Double)] {
        var q = Set(NearTools.words(text)); if acts { q.subtract(nouns) }; if q.isEmpty { return [] }
        func w(_ x: String) -> Double { let v = weight[x] ?? 1.8; return v * v }
        let own = q.reduce(0) { $0 + w($1) }.squareRoot(); var best: [Block: Double] = [:]
        for l in lines {
            let l0 = acts ? l.words.subtracting(nouns) : l.words, hit = l0.intersection(q); if hit.isEmpty { continue }
            best[l.block] = max(best[l.block] ?? 0, hit.reduce(0) { $0 + w($1) } / (own * l0.reduce(0) { $0 + w($1) }.squareRoot()))
        }
        return best.sorted { $0.value != $1.value ? $0.value > $1.value : $0.key.rawValue < $1.key.rawValue }.map { ($0.key, $0.value) }
    }

    /// How much of what should happen in `text` one example of `b` has: the rest would be a part nobody answered.
    private static func covered(_ text: String, _ b: Block) -> Double {
        let q = Set(NearTools.words(text)).subtracting(nouns); func w(_ x: String) -> Double { let v = weight[x] ?? 3.5; return v * v }
        return q.isEmpty ? 0 : lines.filter { $0.block == b }.map { l in q.intersection(l.words).reduce(0) { $0 + w($1) } / q.reduce(0) { $0 + w($1) } }.max() ?? 0
    }

    // MARK: what was said about a step

    private static let UNIT_S = #"(?:seconds?|secs?|sec|s\b|segundos?|secondes?|sekunden?|secondi|秒|सेकंड|सेकेंड)"#
    private static let UNIT_M = #"(?:minutes?|mins?|min\b|minutos?|minuten?|minuti|分|मिनट)"#
    private static func lengths(_ raw: String) -> [Int] {
        Rx.of(#"(\d+)[ -]?(?:(?:first|last|primer[oa]s|[uú]ltim[oa]s|premi[eè]res|derni[eè]res|ersten|letzten|primi|ultimi|primeiros) )?(?:(\#(UNIT_S))|(\#(UNIT_M)))"#).all(raw.lowercased()).compactMap { m in Int(m[1]).map { $0 * (m[3].isEmpty ? 1 : 60) } }
    }
    private static let LEAVE = #"(?:leave|keep|not|don't|do not|except|without (?:hiding|covering|touching)|but not|apart from|only show|still (?:see|read))"#
    private static let FACES = #"(?:faces?|people|person)"#
    private static let WRITING = #"(?:text|words?|writing|names?|numbers?|address(?:es)?|plates?|letters?|signs?)"#

    /// The settings the sentence gives, put on the steps they belong to. One size or one length in the sentence is that step's, whatever rule made the step.
    static func settings(_ ask: String, _ c: Chain) -> Chain {
        let s = PlannerWords.tidy(PlanReader.english(ask)), all = ChainText.sizes(in: ask), size = Set(all.map(\.mb)).count == 1 || all.contains(where: \.limit) ? ChainPlanner.size(in: ask) : nil
        let secs = Set(lengths(ask)).count == 1 ? lengths(ask).first : nil, dated = Rx.of(#"\bdates?\b|\btoday"#).hit(s)
        var out = c
        // A size that is a condition ("if it's over 2 MB") was put where it belongs already.
        let shrinks = c.steps.indices.filter { SHRINKS.contains(c.steps[$0].block) && c.steps[$0].only == nil }
        for i in out.steps.indices {
            switch out.steps[i].block {
            case .shrinkImage, .pdfShrink, .videoShrink: if let size, shrinks == [i] { out.steps[i].settings["mb"] = ChainPlanner.text(size) }
            case .videoTrim: if let secs, secs > 0 { out.steps[i].settings["secs"] = String(secs) }
            case .hideSensitive:
                let faces = Rx.of(#"\b\#(LEAVE) (?:\w+ ){0,3}?\#(FACES)\b|\b\#(FACES) (?:\w+ ){0,2}?(?:alone|visible|as (?:they are|it is))\b"#).hit(s), words = Rx.of(#"\b\#(LEAVE) (?:\w+ ){0,3}?\#(WRITING)\b|\b\#(WRITING) (?:\w+ ){0,2}?(?:alone|visible|readable|as (?:they are|it is))\b"#).hit(s)
                if faces != words { out.steps[i].settings["what"] = faces ? "words" : "faces" }
            case .watermark:
                if let w = words(ask) { out.steps[i].settings["text"] = w }
                if !dated { out.steps[i].settings["date"] = "no" }
            // The date by itself, when nothing is signed.
            case .stamp: if dated, !Rx.of(#"\b(?:sign\w*|initial\w*|name)\b"#).hit(s) { out.steps[i].settings["marks"] = StampPlan(spots: [StampPlan.Mark.date.home]).text }
            // Bullet points are points, not sentences.
            case .summarize: if Rx.of(#"\bbullets?\b|\bbullet ?points?\b"#).hit(s) { out.steps[i].settings["format"] = "bullets" }
            default: break
            }
        }
        // Rows of expenses are made of receipts; anything else read goes on the list as it is.
        if !Rx.of(#"\b(?:receipts?|expens\w*|bills?|invoices?|spen[dt]\w*|budget|costs?|paid|purchases?)\b"#).hit(s), out.steps.contains(where: { $0.block == .expenseRow || $0.block == .addToList }) {
            var n = out; n.steps.removeAll { $0.block == .expenseRow }; n = n.with(.addToList, ["list": "My list"]); if n.works { return n }
        }
        return out
    }
    private static let SOUND: Set<Block> = [.videoMute, .videoAudio], SHRINKS: Set<Block> = [.shrinkImage, .pdfShrink, .videoShrink]

    /// The words to write on it: after "saying", in quotes, shouted in capitals ("DRAFT"), or between the order and where they go ("write draft across it").
    static func words(_ ask: String) -> String? {
        if let w = PlanComplete.saying(ask) { return w }
        if ask != ask.uppercased(), let w = Rx.of(#"(?<![\p{L}\d])(\p{Lu}{3,}(?: \p{Lu}{2,})*)(?![\p{L}\d])"#).all(ask).map({ $0[1] }).first(where: { !NAMES.contains($0) }) { return w }
        guard let m = Rx.of(#"(?i)\b(?:write|put|stamp|print) (?!(?:a|an|my|the|some|it|this)\b)((?:\S+ ?){1,4}?) ?\b(?:across|over|on|onto)\b"#).find(ask) else { return nil }
        let w = m[1].trimmingCharacters(in: .whitespaces)
        return w.isEmpty || Rx.of("(?i)watermark|text|words|name|date|signature").hit(w) ? nil : w.prefix(1).uppercased() + w.dropFirst()
    }
    private static let NAMES: Set<String> = ["PDF", "JPG", "JPEG", "PNG", "HEIC", "GIF", "WEBP", "CSV", "MP3", "MP4", "GPS", "USA", "WIFI", "TIKTOK", "KB", "MB"]

    // MARK: a part that isn't in the plan

    /// A step the plan could have as well: what it says on its button and the plan with it in.
    struct More { let step: ChainStep; let chain: Chain }

    /// For the parts left out (`not`) and the language it should be in: the step that does it, in the first place where it fits. At most two.
    static func more(_ ask: String, _ c: Chain, _ not: [String]) -> [More] {
        let s = PlannerWords.tidy(PlanReader.english(ask)), have = Set(c.steps.map(\.block)); var out: [ChainStep] = []
        if let code = tongue(ask), !have.contains(.translate) { out.append(ChainStep(block: .translate, settings: ["to": code])) }
        // Only for the person's own words quoted back: what is named instead ("an MP3 file") is something no step does.
        for p in not where p.hasPrefix("\u{201C}") {
            let part = PlannerWords.tidy(PlanReader.english(p.trimmingCharacters(in: CharacterSet(charactersIn: "\u{201C}\u{201D}"))))
            var near = ranked(part).filter { $0.1 >= 0.5 }
            // A part cut short ("take where") says too little, so the whole request is asked for the steps it doesn't have yet.
            if near.isEmpty, part.split(separator: " ").count <= 3 { near = Array(ranked(s).filter { $0.1 >= 0.35 && !have.contains($0.0) }.prefix(1)) }
            if let b = near.first(where: { b, _ in !have.contains(b) && !out.contains { $0.block == b } && !(SHRINKS.contains(b) && !have.isDisjoint(with: SHRINKS)) && !(SOUND.contains(b) && !have.isDisjoint(with: SOUND)) && PlanProof.supports(b, s) })?.0 {
                out.append(PlanComplete.filled(s, ask, ChainStep(block: b)))
            }
        }
        return Array(out.compactMap { st in put(c, st).map { More(step: st, chain: settings(ask, $0)) } }.prefix(2))
    }
    /// `st` in the last place where everything still fits and it starts with the same thing.
    static func put(_ c: Chain, _ st: ChainStep) -> Chain? {
        for i in (0...c.steps.count).reversed() { var n = c; n.steps.insert(st, at: i); if n.startsWith == c.startsWith, n.works { return n } }
        return nil
    }

    /// "in inglese", "auf Deutsch", "en français", "英語に": the language named, in any of the app's own.
    static func tongue(_ ask: String) -> String? {
        let t = " " + ask.lowercased() + " "
        for l in ChainText.languages {
            for own in ["en", "es", "fr", "de", "it", "pt", "hi", "ja", "zh"] {
                let name = (Locale(identifier: own).localizedString(forLanguageCode: l.code) ?? "").lowercased(); if name.count < 2 || name == l.code { continue }
                let p = NSRegularExpression.escapedPattern(for: name)
                if ["hi", "ja", "zh"].contains(own) { if Rx.of(p + " ?(?:に|へ|で|में)|(?:成|为|為|到) ?" + p).hit(t) { return l.code } }
                else if Rx.of(#"(?<!\p{L})(?:in|into|to|en|al|ins|auf|nach|em|para|para o|au|vers l'|in lingua) (?:the |el |l'|lo |o )?\#(p)(?!\p{L})"#).hit(t), !Rx.of("(?:letter|page|menu|sign|book|text|message|article|website) in " + p).hit(t) { return l.code }
            }
        }
        return nil
    }

    // MARK: when nothing could be read

    /// The one step whose examples come closest, on what was named. nil when none is close.
    static func closest(_ ask: String) -> Chain? {
        let s = PlannerWords.tidy(PlanReader.english(ask)), g = PlanProof.given(s), kind: ChainKind? = g == "photo" ? .image : g == "video" ? .video : g == "audio" ? .audio : g == "pdf" ? .pdf : nil
        let near = ranked(s, acts: true).filter { $0.1 >= 0.6 && covered(s, $0.0) >= 0.75 } + inTheirWords(ask)
        guard let b = near.first(where: { b, _ in kind == nil || kind!.feeds(b.takes) || b.takes == .text && [.image, .pdf, .audio].contains(kind!) })?.0 else { return nil }
        if losing.contains(b), !PlanProof.supports(b, s) { return nil }
        var c = Chain(id: UUID().uuidString, name: "", steps: [PlanComplete.filled(s, ask, ChainStep(block: b))])
        if let kind { c = c.fitted(kind) }
        c = settings(ask, c); guard c.works else { return nil }
        c.name = ChainText.autoName(c); return c
    }
    /// Steps that can't be guessed at: they lock, hide or leave something out.
    static let losing: Set<Block> = [.pdfLock, .pdfPages, .videoTrim, .videoMute, .videoAudio, .hideSensitive, .emojiFaces, .stripLocation, .cutout, .videoVertical]
    /// The same against the steps' names as they stand in the app's own language: no list of words to keep.
    private static func inTheirWords(_ ask: String) -> [(Block, Double)] {
        let q = pieces(ask); if q.isEmpty || L("Tidy text") == "Tidy text" { return [] }
        return Block.allCases.map { b in
            let own = pieces(L(b.title) + " " + L(b.does) + " " + Describe.say(ChainStep(block: b, settings: Describe.defaults(b))))
            return (b, Double(q.filter { a in own.contains { alike(a, $0) } }.count) / Double(q.count))
        }.filter { $0.1 >= 0.6 }.sorted { $0.1 > $1.1 }
    }
    private static func pieces(_ t: String) -> [String] {
        if t.unicodeScalars.contains(where: { (0x3040...0x30FF).contains($0.value) || (0x4E00...0x9FFF).contains($0.value) }) { let c = t.filter(\.isLetter).map { $0 }; return c.count < 2 ? [] : Array(Set((0..<(c.count - 1)).map { String(c[$0...($0 + 1)]) })) }
        return Array(Set(Rx.of(#"[\p{L}\p{M}]{3,}"#).all(t.lowercased()).map(\.value)))
    }
    private static func alike(_ a: String, _ b: String) -> Bool { a == b || a.count >= 5 && b.count >= 5 && (a.hasPrefix(b.prefix(5)) || a.contains(b) || b.contains(a)) }
}

extension Chain {
    /// The same tool for something that has its words inside: a photo, a PDF or a recording is read first.
    func fitted(_ kind: ChainKind) -> Chain {
        guard startsWith == .text, let read: Block = kind == .image || kind == .photoFile ? .readText : kind == .pdf ? .pdfText : kind == .audio ? .speechText : nil else { return self }
        var c = self; c.steps.insert(ChainStep(block: read), at: 0); return c
    }
}

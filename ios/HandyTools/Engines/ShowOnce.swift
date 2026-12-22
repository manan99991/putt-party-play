import Foundation

/// "Show it once": the person hands over one thing as it was and the same thing as they want it, and Tenzy works out the steps.
/// What can be measured is measured (kind, size, format, pages, length, sound, language, words); what can't is said, never guessed
/// in silence. The steps are then really run on the "before", so the person sees Tenzy's own version before keeping anything.
enum ShowOnce {
    /// What is known about one side of the example.
    struct Facts: Equatable, Sendable {
        var kind: ChainKind
        var ext = "", bytes = 0
        var width = 0, height = 0
        var hasPlace = false, seeThrough = false, faces = 0
        var pages: [String] = [], locked = false          // the words on each page of a PDF
        var seconds = 0.0, sound = false
        /// The words in it: typed, printed in the picture, or in the PDF.
        var text = ""
        var lang: String? = nil
    }
    struct Reading: Equatable { var steps: [ChainStep]; var unsure: String? = nil }

    /// The steps that turn `a` into `b`; no steps when nothing in the app does that.
    static func read(_ a: Facts, _ b: Facts) -> Reading {
        var r = Reading(steps: [])
        func add(_ b: Block, _ s: [String: String] = [:]) { r.steps.append(ChainStep(block: b, settings: s)) }
        let photo = { (k: ChainKind) in k == .image || k == .photoFile }
        switch (a.kind, b.kind) {
        case let (x, y) where photo(x) && photo(y): picture(a, b, &r)
        case let (x, .text) where photo(x): add(.readText); words(a, b, &r)
        case let (x, .pdf) where photo(x): add(.photoPdf)
        case let (x, .file) where photo(x) && sheet(b.ext): add(.readText); add(.makeTable)
        case (.text, .text): words(a, b, &r)
        case (.text, .pdf): add(.textPdf)
        case (.text, .audio): add(.readAloud)
        case let (.text, y) where photo(y): add(.makeQr)
        case let (.text, .file) where sheet(b.ext): add(.makeTable)
        case (.pdf, .pdf): document(a, b, &r)
        case (.pdf, .text): add(.pdfText); words(a, b, &r)
        case (.video, .video): film(a, b, &r)
        case (.video, .audio): add(.videoAudio)
        case let (.video, y) where photo(y): add(.videoStill)
        case (.video, .file) where b.ext.lowercased() == "gif": add(.videoGif)
        case (.video, .text): add(.videoAudio); spoken(a, b, &r)
        case (.audio, .text): spoken(a, b, &r)
        case (.audio, .audio) where a.ext.lowercased() == b.ext.lowercased() || abs(a.seconds - b.seconds) > 1:
            add(.voiceChange, ["voice": "chipmunk"]); r.unsure = "The sound changed, but not how. Pick the voice in the step."
        default: break
        }
        if r.steps.isEmpty, r.unsure == nil {
            r.unsure = a == b ? "These two are the same. Choose the finished one as the second." : "None of Tenzy's steps turns the first into the second."
        }
        return r
    }

    private static func sheet(_ e: String) -> Bool { ["csv", "tsv", "xlsx"].contains(e.lowercased()) }
    private static func format(_ e: String) -> String { let l = e.lowercased(); return l == "jpeg" ? "jpg" : l }

    // MARK: pictures

    private static func picture(_ a: Facts, _ b: Facts, _ r: inout Reading) {
        func add(_ b: Block, _ s: [String: String] = [:]) { r.steps.append(ChainStep(block: b, settings: s)) }
        if b.seeThrough, !a.seeThrough { add(.cutout) }
        if a.faces > 0, b.faces == 0, !b.seeThrough, near(a, b) { add(.hideSensitive) }
        let resized = a.width > 0 && b.width > 0 && (a.width != b.width || a.height != b.height)
        let known = ["413x531", "600x600", "1080x1080", "1080x1350", "1920x1080"].contains("\(b.width)x\(b.height)")
        let turned = a.width == b.height && a.height == b.width && a.width != a.height
        if resized, !turned, known || (!near(a, b) && !b.seeThrough) { add(.resizePhoto, ["size": "\(b.width)x\(b.height)"]) }
        let changed = !a.ext.isEmpty && !b.ext.isEmpty && format(a.ext) != format(b.ext)
        // A cut-out is always a PNG, and shrinking makes a JPG: neither is a change of format anyone asked for.
        let smaller = a.bytes > 0 && b.bytes > 0 && Double(b.bytes) < Double(a.bytes) * 0.7 && !b.seeThrough && !known
        let converts = changed && !b.seeThrough && !(smaller && format(b.ext) == "jpg") && ["jpg", "png", "heic"].contains(format(b.ext))
        if a.hasPlace, !b.hasPlace, !r.steps.contains(where: { $0.block == .cutout || $0.block == .hideSensitive || $0.block == .resizePhoto }) { add(.stripLocation) }
        if converts { add(.convertImage, ["format": format(b.ext).uppercased()]) }
        else if smaller { add(.shrinkImage, ["mb": limit(b.bytes, [0.02, 0.05, 0.1, 0.2, 0.5, 1, 2, 5, 10])]) }
        if turned { r.unsure = "The picture was turned. Tenzy has no step for turning a photo yet." }
        else if r.steps.isEmpty { r.unsure = "The two pictures are the same size and kind, so what changed can't be measured. Add the step yourself in a new helper." }
    }
    /// The same shape of picture, whatever its size.
    private static func near(_ a: Facts, _ b: Facts) -> Bool {
        guard a.width > 0, a.height > 0, b.width > 0, b.height > 0 else { return false }
        return abs(Double(a.width) / Double(a.height) - Double(b.width) / Double(b.height)) < 0.02
    }
    /// The smallest usual limit it fits under, as the step's own list has it.
    private static func limit(_ bytes: Int, _ list: [Double]) -> String {
        let mb = Double(bytes) / 1_000_000
        return String(format: "%g", list.first { mb <= $0 } ?? mb.rounded(.up))
    }

    // MARK: words

    /// What happened to the words, after any step that got them out of a picture or a PDF.
    private static func words(_ a: Facts, _ b: Facts, _ r: inout Reading) {
        func add(_ b: Block, _ s: [String: String] = [:]) { r.steps.append(ChainStep(block: b, settings: s)) }
        let old = count(a.text), new = count(b.text)
        guard old > 0, new > 0 else { return }
        let short = Double(new) < Double(old) * 0.6
        if let from = a.lang, let to = b.lang, base(from) != base(to) {
            // Languages take different numbers of words for the same thing, so only a clear cut counts as one.
            if Double(new) < Double(old) * 0.45, old >= 40 { add(.summarize, sentences(b.text)) }
            add(.translate, ["to": base(to)])
            return
        }
        let lines = b.text.split(whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        if new < old, !lines.isEmpty, lines.allSatisfy({ isDetail($0) && plain(a.text).contains(plain($0)) }) { add(.pullDetails); return }
        if a.text.contains("?"), stripped(a.text) == stripped(b.text), a.text != b.text, a.text.contains("://") { add(.cleanLinks); return }
        if plain(a.text) == plain(b.text) {
            // Read off a picture, the same words are just what was read.
            if a.text != b.text, r.steps.isEmpty { add(.cleanText) }
            return
        }
        // Tidied and nothing else: the same words, a few repeats fewer.
        let before = Set(tokens(a.text)), after = tokens(b.text), kept = after.isEmpty ? 0 : Double(after.filter(before.contains).count) / Double(after.count)
        if short { add(.summarize, sentences(b.text)); return }
        if kept > 0.97, r.steps.isEmpty { add(.cleanText); return }
        if kept > 0.85, !r.steps.isEmpty { return }      // reading a picture is never letter for letter
        add(.rewrite, ["style": "clear"])
        r.unsure = "The words were changed. Pick how in the rewrite step."
    }
    /// Speech written out. What was said isn't known here, only for how long: far fewer words than that is a summary.
    private static func spoken(_ a: Facts, _ b: Facts, _ r: inout Reading) {
        r.steps.append(ChainStep(block: .speechText))
        if a.seconds > 40, Double(count(b.text)) < a.seconds * 0.7 { r.steps.append(ChainStep(block: .summarize, settings: sentences(b.text))) }
    }
    private static func base(_ l: String) -> String { String(l.prefix { $0 != "-" && $0 != "_" }).lowercased() }
    private static func tokens(_ t: String) -> [String] { t.lowercased().split { !$0.isLetter && !$0.isNumber }.map(String.init) }
    private static func count(_ t: String) -> Int {
        let n = tokens(t).count
        // Written without spaces: about two letters a word.
        let own = t.unicodeScalars.filter { (0x3040...0x30FF).contains(Int($0.value)) || (0x4E00...0x9FFF).contains(Int($0.value)) }.count
        return max(n, own / 2)
    }
    private static func plain(_ t: String) -> String { String(t.lowercased().filter { $0.isLetter || $0.isNumber }) }
    private static func stripped(_ t: String) -> String { t.replacingOccurrences(of: #"[?#][^\s]*"#, with: "", options: .regularExpression) }
    private static func isDetail(_ l: String) -> Bool {
        l.range(of: #"^(?:[A-Za-z ]{1,12}: ?)?(?:https?://\S+|www\.\S+|\S+@\S+\.\S+|\+?[\d ().-]{7,})$"#, options: .regularExpression) != nil
    }
    private static func sentences(_ t: String) -> [String: String] {
        let lines = t.split(whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        let marks = lines.filter { "•-*–".contains($0.first!) }.count
        if marks >= 2, marks * 2 >= lines.count { return ["sentences": String(min(10, marks)), "format": "bullets"] }
        let n = (try? NSRegularExpression(pattern: #"[.!?]+["”’)]*(?=\s|$)|[。！？।]+"#))?.numberOfMatches(in: t, range: NSRange(t.startIndex..., in: t)) ?? 1
        return ["sentences": String(min(10, max(1, n)))]
    }

    // MARK: PDFs

    private static func document(_ a: Facts, _ b: Facts, _ r: inout Reading) {
        func add(_ b: Block, _ s: [String: String] = [:]) { r.steps.append(ChainStep(block: b, settings: s)) }
        if b.locked, !a.locked {
            add(.pdfLock, ["password": ""]); r.unsure = "Type the password you want in the step. It's asked for, never copied from your example."
            return      // nothing else can be read in a locked one
        }
        if !b.pages.isEmpty, b.pages.count < a.pages.count { add(.pdfPages, ["pages": kept(a.pages, b.pages)]) }
        let share = a.pages.isEmpty ? 1 : Double(max(1, b.pages.count)) / Double(a.pages.count)
        if a.bytes > 0, b.bytes > 0, Double(b.bytes) < Double(a.bytes) * share * 0.7, b.bytes > 0 { add(.pdfShrink, ["mb": limit(b.bytes, [0.5, 1, 2, 5, 10, 20, 25])]) }
        if r.steps.isEmpty { r.unsure = "The two PDFs have the same pages and size, so what changed can't be measured. Add the step yourself in a new helper." }
    }
    /// "1-3, 5": which pages stayed, matched by their words, in order.
    private static func kept(_ a: [String], _ b: [String]) -> String {
        var at = 0, found: [Int] = []
        for p in b {
            guard let i = a[at...].firstIndex(where: { plain($0) == plain(p) && !plain(p).isEmpty }) else { return "1-\(b.count)" }
            found.append(i + 1); at = i + 1
        }
        var runs: [(Int, Int)] = []
        for n in found { if let l = runs.last, l.1 + 1 == n { runs[runs.count - 1].1 = n } else { runs.append((n, n)) } }
        return runs.map { $0.0 == $0.1 ? "\($0.0)" : "\($0.0)-\($0.1)" }.joined(separator: ", ")
    }

    // MARK: videos

    private static func film(_ a: Facts, _ b: Facts, _ r: inout Reading) {
        func add(_ b: Block, _ s: [String: String] = [:]) { r.steps.append(ChainStep(block: b, settings: s)) }
        if b.seconds > 0, a.seconds - b.seconds > max(0.6, a.seconds * 0.03) {
            add(.videoTrim, ["side": "first", "secs": String(max(1, Int(b.seconds.rounded())))])
            r.unsure = "It got shorter. This keeps the start; change it in the step if you kept another part or sped it up."
        } else if a.seconds > 0, b.seconds > a.seconds * 1.2 { add(.videoSpeed, ["speed": "slow"]) }
        let wide = a.width > a.height, tall = b.height > b.width
        if a.width > 0, b.width > 0 {
            if wide == tall, a.width != a.height, a.width == b.height, a.height == b.width {
                add(.videoRotate, ["turn": "right"])
                if wide, ratio916(b) { r.unsure = "It went from wide to tall. This turns it; swap in “Crop to tall” if the picture was cropped instead." }
            } else if wide, tall, ratio916(b) { add(.videoVertical) }
        }
        if a.sound, !b.sound { add(.videoMute) }
        let share = a.seconds > 0 && b.seconds > 0 ? min(1, b.seconds / a.seconds) : 1
        if a.bytes > 0, b.bytes > 0, Double(b.bytes) < Double(a.bytes) * share * 0.6 { add(.videoShrink, ["mb": limit(b.bytes, [5, 8, 10, 16, 25, 50, 100, 200])]) }
        if r.steps.isEmpty { r.unsure = "The two videos are the same length, shape and size, so what changed can't be measured. Add the step yourself in a new helper." }
    }
    private static func ratio916(_ f: Facts) -> Bool { abs(Double(f.width) / Double(max(1, f.height)) - 0.5625) < 0.02 }

    // MARK: checking the answer

    /// Whether what the steps made is like the example: the same kind of thing, and nothing measured is left undone.
    static func agrees(_ made: Facts, _ want: Facts, from: Facts) -> Bool {
        let photo: Set<ChainKind> = [.image, .photoFile]
        guard made.kind == want.kind || (photo.contains(made.kind) && photo.contains(want.kind)) else { return false }
        let steps = read(from, want).steps, doing = Set(steps.map(\.block))
        var left = Set(read(made, want).steps.map(\.block))
        // "Under 0.5 MB" is done once it is under 0.5 MB, however small the example happened to be.
        for s in steps where [.shrinkImage, .pdfShrink, .videoShrink].contains(s.block) {
            if let mb = Double(s.settings["mb"] ?? ""), made.bytes > 0, Double(made.bytes) <= mb * 1_000_000 { left.remove(s.block) }
        }
        // A rewrite or a summary is never word for word the same; the rest should be done.
        return left.intersection(doing).subtracting([.rewrite, .summarize, .readText, .cleanText]).isEmpty
    }
}

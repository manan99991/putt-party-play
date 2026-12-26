import Foundation

/// "What is this": the one answer for anything a person gives Tenzy, whichever way it came in (docs/UNDERSTAND.md). Two halves:
/// what it is (RealType, from the bytes) and what it's about (a restaurant bill, a parking sign, a pet), with how sure that is.
/// Sure: the page says it. Not sure: the page says the plain type and offers the likeliest two. It never states a guess as a fact.
/// This file only decides; WhatIsItEyes looks at the thing on the phone. Pure, so Linux tests and Android run the same steps.
enum WhatIsIt {
    /// What it can be about. The names are the ones the sentence reader was trained with: never rename one.
    enum Subject: String, CaseIterable, Codable, Sendable {
        case receipt, restaurantBill = "restaurant-bill", bill, invoice, statement, expenseSheet = "expense-sheet", table, form, contract, letter, id, businessCard = "business-card", menu, poster, ticket
        case medicineLabel = "medicine-label", foodLabel = "food-label", priceTag = "price-tag", parkingSign = "parking-sign", whiteboard, handwriting, list, timetable, map, address, bookPage = "book-page", homework, recipe, cv, slides, writing
        case chat, email, scamLike = "scam-like", error, code, qr
        case person, animal, plant, food, product, place, object, plainPhoto = "plain-photo"
        case speech, song, sound
        case phone, webLink = "web-link", trackingNumber = "tracking-number", event, question, message
    }

    /// True things beside the subject, for the sentence reader and the job order.
    enum Mark: String, Sendable { case screenRecording = "screen-recording", vertical, long, slowMotion = "slow-motion", speech, typedPDF = "typed-pdf", scannedPDF = "scanned-pdf", lockedPDF = "locked-pdf", sameKind = "same-kind", samePaper = "same-paper", mixed, screenshot, handwriting }

    struct Code: Equatable, Sendable { var kind: String; var says: String; var area: Double }

    /// Everything the phone saw. Nothing here is kept or sent.
    struct Look: Sendable {
        var type: RealType = .photo
        var state: RealType.State = .fine
        var pieces: [WhatIsItModel.Piece] = []
        /// The picture reader's names with how sure it was of each.
        var labels: [String: Double] = [:]
        var faces: [Double] = [], animals: [Double] = [], codes: [Code] = []
        var width = 3.0, height = 4.0, screenshot = false
        /// From the picture's own details: a camera photo is never a screen; a screenshot always is (26 Dec).
        var origin: PictureOrigin = .other
        /// The careful scam check (ScamAnalyzer) called this a likely scam.
        var scam = false
        /// Items, tax and tip that come to the total: proof of a receipt or a bill, whatever it looks like.
        var adds = false
        // PDF
        var pages = 1, typed = false, fields = 0
        // Sound and video
        var seconds = 0.0, sound = true, fps = 30.0
        /// How much of the sound is talk and how much is music, 0...1. nil: not listened to.
        var talk: Double?, music: Double?
        /// Words that were given as words (pasted, typed, shared).
        var text = ""
        init(type: RealType = .photo) { self.type = type }
        var words: Int { pieces.reduce(0) { $0 + WhatIsItModel.tokens($1.text).filter { !Self.notWords.contains($0.unicodeScalars.first!) }.count } }
        private static let notWords = Set("#$€£¥₹%".unicodeScalars)
        var tall: Bool { height > width * 1.05 }
    }

    struct Answer: Equatable, Sendable {
        var type: RealType
        var state: RealType.State = .fine
        /// What it's about, said only when `sure`.
        var subject: Subject?
        var chance = 0.0
        var sure = false
        /// Not sure: the likeliest two, to choose from. Sure: the next likeliest, for "Not right?".
        var maybe: [Subject] = []
        var marks: [Mark] = []
        /// The likeliest four, loose kinds too: when it isn't sure, the jobs come from all of them, so the right one is there whichever it is.
        var likely: [Subject] = []
        /// There are words to copy, or a code to read, whatever else it is.
        var hasWords = false, hasCode = false, hasMoney = false
        /// The second kind isn't far behind: its first job is offered too.
        var close = false

        /// What the sentence reader is told: names only, never what the thing says.
        var forReader: [String] {
            var out: [String] = []
            if let subject, sure { out = [subject.rawValue]; if subject == .expenseSheet { out.append("table") } } else { out = ["unsure"] + maybe.map(\.rawValue) }
            out += marks.filter { ![.slowMotion, .screenshot].contains($0) && !out.contains($0.rawValue) }.map(\.rawValue)
            return out
        }
    }

    /// Said as a fact only from here on; below it the page asks. Two cuts, set on the open and practice pictures: a paper's own words give it away, so
    /// from 0.65 none of them was said wrongly; the kinds that are mostly picture need 0.8.
    static let sureFrom = 0.8, sureForPapers = 0.65
    static let pictured: Set<Subject> = [.menu, .person, .product, .place, .handwriting, .whiteboard, .priceTag, .food, .plant, .animal, .map, .list, .address, .code,
                                              .ticket, .parkingSign, .medicineLabel, .businessCard]   // signs and cards photographed in the street: the higher cut (26 Dec, real Commons pictures)
    /// Short printed things photographed in the street look alike (a price sign reads like a ticket): stated only when nearly certain (26 Dec,
    /// hand-checked Commons pictures; the cut chosen on the open part).
    static let printed: Set<Subject> = [.ticket, .parkingSign, .medicineLabel, .businessCard, .priceTag, .menu]
    static func cut(_ s: Subject) -> Double { printed.contains(s) ? 0.95 : pictured.contains(s) ? sureFrom : sureForPapers }

    // MARK: deciding

    static func decide(_ l: Look, model: WhatIsItModel? = .shared, join: Joining? = .shared) -> Answer {
        var a = Answer(type: l.type, state: l.state)
        guard l.state != .empty, l.state != .damaged else { return a }
        switch l.type {
        case .photo, .gif, .pdf, .slides: paper(l, model, join, &a)
        case .video, .audio: played(l, &a)
        case .text, .word, .email, .web, .book, .link: written(l, model, &a)
        case .sheet: a.subject = .table; a.sure = true; a.chance = 1
        case .contact: a.subject = .businessCard; a.sure = true; a.chance = 1
        case .event: a.subject = .event; a.sure = true; a.chance = 1
        case .zip, .other: break
        }
        return a
    }

    /// Kinds without a clear border: a dense page of anything can pass for a page to read, a big loud label for a poster. Every confident mistake
    /// on the open pictures was one of these, so they're offered and never stated. "Writing" is only what's left when nothing closer is known.
    static let loose: Set<Subject> = [.writing, .bookPage, .poster, .slides, .object, .plainPhoto]

    static let totalled: Set<Subject> = [.receipt, .restaurantBill, .invoice, .bill]

    private static func settle(_ ranked: [(Subject, Double)], _ a: inout Answer, cut given: Double? = nil) {
        guard let top = ranked.first else { return }
        let cut = given ?? cut(top.0)
        a.subject = top.0; a.chance = top.1
        a.sure = top.1 >= cut && !loose.contains(top.0)
        let real = max(0.12, top.1 * 0.35)       // a second name only when it's a real rival of the first
        let rest = ranked.filter { ![.writing, .plainPhoto, .object].contains($0.0) && (a.sure ? $0.0 != top.0 : true) && $0.1 >= real }.map(\.0)
        a.maybe = Array(rest.prefix(2)); a.likely = ranked.prefix(4).map(\.0); a.close = ranked.count > 1 && ranked[1].1 >= 0.15
    }

    /// Kinds that are answered with the same first jobs: saying "a receipt" of a café bill is the plain truth, so their chances count together.
    private static func paper(_ l: Look, _ model: WhatIsItModel?, _ join: Joining?, _ a: inout Answer) {
        if l.type == .pdf { a.marks.append(l.state == .locked ? .lockedPDF : l.typed ? .typedPDF : .scannedPDF); if l.state == .locked { return } }
        if l.screenshot { a.marks.append(.screenshot) }
        let raw = l.pieces.map(\.text).joined(separator: "\n")
        // The phone's readers saw nothing at all (none answered, or an empty picture): nothing is guessed from nothing.
        if l.pieces.isEmpty, l.labels.isEmpty, l.faces.isEmpty, l.animals.isEmpty, l.codes.isEmpty { return }
        // Marks that can only be one thing.
        if MRZ.looks(raw) { a.subject = .id; a.sure = true; a.chance = 0.99; return }
        let qr = l.codes.contains { $0.kind.contains("QR") || $0.kind.contains("Aztec") || $0.kind.contains("DataMatrix") }, bar = !l.codes.isEmpty && !qr || l.codes.contains { $0.kind.contains("EAN") || $0.kind.contains("Code") && !$0.kind.contains("QR") || $0.kind.contains("UPC") }
        let page = WhatIsItModel.Page(pieces: l.pieces, aspect: l.width / max(1, l.height), screenshot: l.screenshot, qr: qr, bar: bar)
        let words = l.pieces.isEmpty ? [] : model?.read(page) ?? []
        var ranked: [(Subject, Double)]
        if let join, let model { ranked = join.read(l, words: words, kinds: model.kinds, qr: qr, bar: bar) } else { ranked = words.compactMap { w in Subject(rawValue: w.kind).map { ($0, w.chance) } } }
        if l.type == .pdf || l.type == .slides { ranked = ranked.filter { ![.person, .animal, .plant, .food, .product, .place, .object, .priceTag, .parkingSign, .whiteboard].contains($0.0) } }
        // A form with boxes to type in is a form, whatever else it says.
        if l.fields >= 3 { ranked = [(.form, 0.97)] + ranked.filter { $0.0 != .form } }
        // The careful scam check has the last word on a screenshot of a message; a parcel text can look like any other chat.
        if l.scam, l.screenshot || ranked.first.map({ [.chat, .email, .scamLike, .writing, .letter].contains($0.0) }) == true { ranked = [(.scamLike, 0.95)] + ranked.filter { $0.0 != .scamLike } }
        // The numbers prove it's one of the papers with a total, so nothing else is in the running; which one of them is still for the words to say.
        if l.adds {
            let sum = ranked.filter { totalled.contains($0.0) }.reduce(0) { $0 + $1.1 }
            if sum >= 0.3 { ranked = ranked.filter { totalled.contains($0.0) }.map { ($0.0, $0.1 / sum) } }
        }
        // Dedicated detectors (26 Dec): a strength with a dose word is a medicine; a seat or gate with a date and a time, on a code, is a ticket;
        // a currency price on a picture of few words is a price sign. Each only moves its kind to the front when the words already have it
        // among the top three; the sure cut is unchanged, so a detector alone never states anything.
        let texts = l.pieces.map(\.text), c = Joining.cues(texts, words: Double(l.words))
        let medicine = c[0] > 0 && texts.joined(separator: " ").range(of: #"\d\s?(mg|mcg|ml)\b"#, options: [.regularExpression, .caseInsensitive]) != nil
        let ticket = c[1] > 0 && (qr || bar || !l.codes.isEmpty)
        let price = c[3] > 0 && !medicine && !ticket
        for (on, k) in [(medicine, Subject.medicineLabel), (ticket, .ticket), (price, .priceTag)] where on && ranked.first.map({ $0.1 < cut($0.0) }) == true {
            if let i = ranked.prefix(3).firstIndex(where: { $0.0 == k }), i > 0 { let e = ranked.remove(at: i); ranked.insert((e.0, min(max(e.1, ranked[0].1), cut(e.0) - 0.01)), at: 0) }
        }
        settle(ranked, &a)
        // A phone screen is never "surely" anything from its words alone (25 Dec, second clean set: every text-heavy app screen came out a sure "chat").
        // Only real proof says it: the scam check, boxes to fill in, or numbers that add up to the printed total.
        if l.screenshot, a.sure, !(l.scam || l.fields >= 3 || (l.adds && a.subject.map(totalled.contains) == true)) {
            a.sure = false
            a.maybe = Array(ranked.dropFirst().map(\.0).filter { ![.writing, .plainPhoto, .object].contains($0) }.prefix(2))
        }
        // A chat, an e-mail or an error message is a thing on a screen: words alone never prove which (a recipe or a booking on a screen reads like a chat).
        // A photo taken by a camera of a screen can show a chat, but it's never "sure" either way, and a camera photo never tops as a screen kind
        // when a paper kind is close behind.
        if l.origin == .camera, let s = a.subject, [.chat, .email, .error].contains(s), let alt = ranked.dropFirst().first(where: { ![.chat, .email, .error, .writing, .plainPhoto, .object].contains($0.0) }), alt.1 >= ranked[0].1 * 0.5 {
            a.subject = alt.0; a.sure = false; a.maybe = [alt.0, s]
        }
        if let s = a.subject, [.chat, .email, .error].contains(s), !l.scam, a.sure {
            a.sure = false; a.maybe = Array(ranked.dropFirst().map(\.0).filter { ![.writing, .plainPhoto, .object].contains($0) }.prefix(2))
        }
        // "An animal" only when Apple saw one (its cat and dog finder, or its picture label "animal") (25 Dec: blank paper, night scenes and a blender were called animals, sure).
        if a.subject == .animal, (l.animals.max() ?? 0) < 0.5, (l.labels["animal"] ?? 0) < 0.2 { a.sure = false }
        if a.subject == .food, (["food", "baked_goods", "fruit", "vegetable", "dessert", "meal"].map { l.labels[$0] ?? 0 }.max() ?? 0) < 0.2 { a.sure = false }
        a.hasWords = l.words >= 6; a.hasCode = qr
        if l.type == .slides { a.subject = .slides; a.sure = true; a.chance = 1 }
        if (l.labels["handwriting"] ?? 0) > 0.6, a.subject != .handwriting { a.marks.append(.handwriting) }
    }

    /// Sound and video: what can be known from the file itself, and from a short listen.
    private static func played(_ l: Look, _ a: inout Answer) {
        if l.type == .video {
            if l.tall { a.marks.append(.vertical) }
            if l.seconds > 180 { a.marks.append(.long) }
            if l.fps > 100 { a.marks.append(.slowMotion) }
            if l.screenshot { a.marks.append(.screenRecording) }
        } else if l.seconds > 600 { a.marks.append(.long) }
        guard l.sound else { return }
        let talk = l.talk ?? 0, music = l.music ?? 0
        if talk > 0.5, talk > music { a.subject = .speech; a.chance = talk; a.sure = talk >= 0.7; if a.sure, l.type == .video { a.marks.append(.speech) } }
        else if music > 0.5 { a.subject = .song; a.chance = music; a.sure = music >= 0.7 }
        if !a.sure { a.maybe = l.type == .audio ? [.speech, .song] : [] }
    }

    // MARK: words

    /// Words given as words: a number, a link, a list, a question… Short things are told by their shape; longer ones by the word model.
    private static func written(_ l: Look, _ model: WhatIsItModel?, _ a: inout Answer) {
        let t = l.text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return }
        func surely(_ s: Subject, _ c: Double = 0.95) { a.subject = s; a.sure = c >= sureFrom; a.chance = c }
        if l.type == .link { surely(.webLink); return }
        if l.type == .email { surely(l.scam ? .scamLike : .email); return }
        if l.scam { surely(.scamLike); return }
        let lines = t.split(whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }, tokens = WhatIsItModel.tokens(t), words = tokens.filter { !"#$€£¥₹%".unicodeScalars.contains($0.unicodeScalars.first!) }
        if lines.count == 1 {
            if let n = tracking(t) { surely(.trackingNumber, n); return }
            if link(t) { surely(.webLink); return }
            if number(t) { surely(.phone); return }
        }
        // Rows cut by tabs or by the same number of commas: a table.
        if lines.count >= 3 { for c in ["\t", ",", ";"] as [Character] { let n = lines.map { $0.filter { $0 == c }.count }; if n[0] >= 1, n.allSatisfy({ $0 == n[0] }), c == "\t" || n[0] >= 2 { surely(.table); return } } }
        if programming(t) { surely(.code); return }
        let page = WhatIsItModel.Page(pieces: lines.prefix(120).enumerated().map { i, s in WhatIsItModel.Piece(text: s, x: 0.08, y: 0.04 + 0.9 * Double(i) / Double(max(24, min(120, lines.count))), w: min(0.84, 0.014 * Double(s.count)), h: 0.02) })
        var ranked: [(Subject, Double)] = (model?.read(page) ?? []).compactMap { w in Subject(rawValue: w.kind).map { ($0, w.chance) } }
        // Kinds that only a picture can be, or that mean something else when typed.
        let typed: [Subject: Subject] = [.chat: .message, .letter: .message, .email: .message, .poster: .event, .bookPage: .writing, .slides: .writing, .handwriting: .writing, .homework: .question]
        var sum: [Subject: Double] = [:]; for (s, c) in ranked where ![.priceTag, .parkingSign, .map, .id, .whiteboard].contains(s) { sum[typed[s] ?? s, default: 0] += c }
        let asks = t.contains("?") || t.contains("？"), when = tokens.contains("#time") || tokens.contains("#date") || !dayWords.isDisjoint(with: tokens), short = words.count <= 24
        if short, lines.count <= 3 {
            if asks, words.count <= 14, lines.count == 1, !greets(words) { sum[.question, default: 0] += 1.5 }
            else if firstAsks(words) { sum[.question, default: 0] += 1.2 }
            // A day and an hour together is something to go to; one of them alone may be anything.
            if when, !asks { sum[.event, default: 0] += tokens.contains("#time") && (tokens.contains("#date") || !dayWords.isDisjoint(with: tokens)) ? 2.2 : 0.9 }
            if greets(words) { sum[.message, default: 0] += 1.5 }
        }
        // Someone is spoken to by name or with a hello, in a few lines: that is a message.
        if greets(words) { sum[.message, default: 0] += lines.count <= 12 && words.count >= 4 && words.count <= 160 ? 6 : 0.8 }
        a.hasMoney = tokens.contains("#money")
        if lines.count >= 3, lines.allSatisfy({ $0.count < 40 }), Double(tokens.filter { $0 == "#money" }.count) < Double(lines.count) / 2, (sum[.recipe] ?? 0) < 0.4, (sum[.address] ?? 0) < 0.4 { sum[.list, default: 0] += 0.9 }
        let all = max(1e-9, sum.values.reduce(0, +)); ranked = sum.map { ($0, $1 / all) }.sorted { $0.1 != $1.1 ? $0.1 > $1.1 : $0.0.rawValue < $1.0.rawValue }
        settle(ranked, &a, cut: sureFrom)
    }

    private static let dayWords: Set<String> = Set("monday tuesday wednesday thursday friday saturday sunday tomorrow tonight lunes martes miercoles jueves viernes sabado domingo manana lundi mardi mercredi jeudi vendredi samedi dimanche demain montag dienstag mittwoch donnerstag freitag samstag sonntag morgen lunedi martedi mercoledi giovedi venerdi domenica domani segunda terca quarta quinta sexta amanha सोमवार मंगलवार बुधवार गुरुवार शुक्रवार शनिवार रविवार कल 明日 明天".split(separator: " ").map { WhatIsItModel.fold(String($0)) })
    private static let hello: Set<String> = Set("hi hello hey dear hola querido querida estimado estimada bonjour salut cher chere hallo liebe lieber sehr ciao caro cara gentile oi ola prezado prezada नमस्ते प्रिय 您 你".split(separator: " ").map { WhatIsItModel.fold(String($0)) })
    private static let asking: Set<String> = Set("who what when where why how which is are can does do should que quien cuando donde como cuanto cual qui quand ou comment combien quel quelle pourquoi wer was wann wo warum wie welche chi cosa quando dove come quanto perche quale quem onde क्या कब कहाँ कौन कैसे कितना 何 誰 谁 什 怎".split(separator: " ").map { WhatIsItModel.fold(String($0)) })
    private static func greets(_ w: [String]) -> Bool { w.first.map { hello.contains($0) } ?? false }
    private static func firstAsks(_ w: [String]) -> Bool { w.count >= 3 && w.count <= 14 && (w.first.map { asking.contains($0) } ?? false) }

    /// A parcel number: the shapes the big carriers use.
    static func tracking(_ t: String) -> Double? {
        let s = t.filter { !$0.isWhitespace }.uppercased(), n = s.count, digits = s.filter { $0.isASCII && $0.isNumber }.count
        if s.hasPrefix("1Z"), n == 18 { return 0.99 }
        if digits == n, n == 20 || n == 22 || (n == 12 && t.contains(" ") == false && !s.hasPrefix("0") && !s.hasPrefix("1")) { return n >= 20 ? 0.96 : 0.6 }
        // The post's own: two letters, nine digits, the country.
        let c = Array(s); if n == 13, c[0].isLetter, c[1].isLetter, c[11].isLetter, c[12].isLetter, c[2..<11].allSatisfy(\.isNumber) { return 0.98 }
        return nil
    }
    static func link(_ t: String) -> Bool {
        guard !t.contains(where: \.isWhitespace), !t.contains("@") || t.lowercased().hasPrefix("http") else { return false }
        let low = t.lowercased(); if low.hasPrefix("http://") || low.hasPrefix("https://") || low.hasPrefix("www.") { return true }
        let host = low.split(separator: "/").first.map(String.init) ?? "", parts = host.split(separator: ".")
        return parts.count >= 2 && host.contains(".") && (2...12).contains(parts.last!.count) && parts.last!.allSatisfy { $0.isASCII && $0.isLetter } && parts.allSatisfy { $0.allSatisfy { ($0.isASCII && ($0.isLetter || $0.isNumber)) || $0 == "-" } } && (low.contains("/") || known.contains(String(parts.last!)))
    }
    private static let known: Set<String> = Set("com org net io co uk de fr es it pt br in jp cn eu us ca au app dev info biz gov edu me tv shop online example".split(separator: " ").map(String.init))
    static func number(_ t: String) -> Bool {
        let digits = t.filter { $0.isASCII && $0.isNumber }.count
        return (7...15).contains(digits) && t.allSatisfy { ($0.isASCII && $0.isNumber) || " +-().·/".contains($0) } && (t.hasPrefix("+") || t.contains(where: { " -().".contains($0) }) || digits == 10) && !t.contains("/")
    }
    private static func programming(_ t: String) -> Bool {
        let low = t.lowercased(), signs = t.filter { "{};=()<>[]".contains($0) }.count
        let starts = ["def ", "func ", "import ", "#include", "select ", "class ", "public ", "const ", "let ", "var ", "function ", "<?php", "from ", "git ", "npm "].filter { p in low.split(whereSeparator: \.isNewline).contains { $0.trimmingCharacters(in: .whitespaces).hasPrefix(p) } }.count
        let sql = low.hasPrefix("select ") && low.contains(" from ")
        return sql || (starts >= 1 && signs >= 4) || (Double(signs) > 0.08 * Double(t.count) && signs >= 8)
    }

    // MARK: several at once

    /// Several things together: five receipts, three pages of one paper, or this and that.
    static func together(_ all: [Answer]) -> Answer {
        guard let first = all.first, all.count > 1 else { return all.first ?? Answer(type: .other) }
        let types = Set(all.map { $0.type == .gif ? .photo : $0.type })
        var a = Answer(type: types.count == 1 ? first.type : .other)
        guard types.count == 1 else { a.marks = [.mixed]; return a }
        // A café bill among shop receipts is still "receipts".
        func family(_ s: Subject?) -> Subject? { s == .restaurantBill ? .receipt : s == .object || s == .product ? .plainPhoto : s }
        let known = all.filter { $0.sure || $0.chance >= 0.35 }.compactMap { family($0.subject) }.filter { $0 != .writing }
        let counts = Dictionary(known.map { ($0, 1) }, uniquingKeysWith: +)
        guard let most = counts.max(by: { $0.value != $1.value ? $0.value < $1.value : $0.key.rawValue > $1.key.rawValue }), most.value * 2 > all.count else { a.marks = [.mixed]; return a }
        let share = Double(most.value) / Double(all.count), exact = all.compactMap(\.subject).filter { family($0) == most.key }, same = Set(exact).count == 1 ? exact[0] : most.key
        a.subject = same; a.chance = share; a.sure = share >= 0.6 && all.filter { $0.sure && family($0.subject) == most.key }.count * 2 >= all.count
        a.marks = [[.bookPage, .contract, .letter, .writing, .homework, .form, .cv, .recipe].contains(same) ? .samePaper : .sameKind]
        if share < 1 { a.marks.append(.mixed) }
        return a
    }
}

/// The two printed lines at the foot of a passport: nothing else looks like them.
extension MRZ {
    static func looks(_ text: String) -> Bool {
        text.replacingOccurrences(of: "«", with: "<<").split(whereSeparator: \.isNewline).contains { l in
            let s = l.filter { !$0.isWhitespace }; return s.count >= 28 && s.filter { $0 == "<" }.count >= 5 && s.allSatisfy { $0 == "<" || ($0.isASCII && ($0.isLetter || $0.isNumber)) }
        }
    }
}

/// Words and picture together: the weights that join the word model's chances with what the phone's picture reader calls things. Fitted by
/// .github/what-lab/train/fit.py, whose steps are these, one for one.
struct Joining: Sendable {
    private let kinds: [String], groups: [(name: String, labels: [String])], w: [[Double]], a: Double

    init?(data: Data) {
        struct File: Decodable { var kinds: [String]; var groups: [[String]]; var w: [[Double]]; var a: Double }
        guard let f = try? JSONDecoder().decode(File.self, from: data), f.w.count == f.kinds.count, f.w.allSatisfy({ $0.count == Self.base.count + f.groups.count }) else { return nil }
        kinds = f.kinds; groups = f.groups.map { ($0[0], Array($0.dropFirst())) }; w = f.w; a = f.a
    }
    static let shared: Joining? = WhatIsItModel.file("json").flatMap(Joining.init)
    static let base = ["one", "body", "few", "none", "cover", "tall", "face", "faces", "pet", "qr", "bar", "screen", "wide", "dose", "seat", "money", "tag", "contact", "card"]
    // Layout cues (26 Dec): the same patterns as cues() in .github/what-lab/train/fit.py; keep both in step.
    private static let dose = try! NSRegularExpression(pattern: #"\b\d+(?:[.,]\d+)?\s?(?:mg|mcg|ml|iu)\b|\b(?:tablets?|capsules?|comprim[eé]s?|comprimidos?|compresse|tabletten|kapseln|dosage|dose)\b|錠|カプセル|片"#, options: .caseInsensitive)
    private static let seat = try! NSRegularExpression(pattern: #"\b(?:seat|row|gate|platform|sitz|reihe|fila|asiento|rang|posto|coach|car|wagen|voiture)\s*:?\s*\w{1,4}\b|座|席"#, options: .caseInsensitive)
    private static let date = try! NSRegularExpression(pattern: #"\b\d{1,2}[./-]\d{1,2}[./-]\d{2,4}\b"#), time = try! NSRegularExpression(pattern: #"\b\d{1,2}[:h]\d{2}\b"#)
    private static let contact = try! NSRegularExpression(pattern: #"[\w.+-]+@[\w-]+\.\w+|\bwww\.|\b(?:tel|phone|mob|fax|t|m)\s*[.:]\s*\+?\d|\+\d{1,3}[\s\d()-]{7,}"#, options: .caseInsensitive)
    private static let money = try! NSRegularExpression(pattern: #"[$€£¥₹]\s?\d|\d(?:[.,]\d{2})?\s?(?:[$€£¥₹]|eur|usd|kr|zł|円|元)(?!\w)"#, options: .caseInsensitive)
    private static let email = try! NSRegularExpression(pattern: #"[\w.+-]+@[\w-]+\.\w+"#), web = try! NSRegularExpression(pattern: #"\bwww\.|\.(com|net|org|de|fr|es|it)\b"#, options: .caseInsensitive), phone = try! NSRegularExpression(pattern: #"\+?\d[\d\s()./-]{7,}\d"#)
    /// A business card (26 Dec): a small card shape, few words, two kinds of contact (e-mail, web, phone), one line bigger than the rest. Same as card() in fit.py.
    static func card(_ texts: [String], words: Double, aspect: Double, tall: Double) -> Double {
        let t = texts.joined(separator: "\n"), r = NSRange(t.startIndex..., in: t)
        let kinds = Double([email, web, phone].filter { $0.firstMatch(in: t, range: r) != nil }.count)
        let shape: Double = (1.4...1.9).contains(max(aspect, 1 / max(aspect, 1e-6))) ? 1 : 0
        return min(1, (kinds / 2) * ((4...45).contains(words) ? 1 : 0) * (0.6 + 0.2 * shape + 0.2 * (tall >= 0.04 ? 1 : 0)))
    }
    static func cues(_ texts: [String], words: Double) -> [Double] {
        let t = texts.joined(separator: "\n"), r = NSRange(t.startIndex..., in: t)
        func hit(_ x: NSRegularExpression) -> Bool { x.firstMatch(in: t, range: r) != nil }
        let m: Double = hit(money) ? 1 : 0
        return [hit(dose) ? 1 : 0, hit(seat) || (hit(date) && hit(time)) ? 1 : 0, m, words <= 15 ? m : 0, hit(contact) && words <= 40 ? 1 : 0]
    }

    func marks(_ l: WhatIsIt.Look, qr: Bool, bar: Bool) -> [Double] {
        let n = Double(l.words), cover = l.pieces.reduce(0) { $0 + $1.w * $1.h }, tall = l.pieces.map(\.h).max() ?? 0
        let square = l.codes.filter { $0.kind.contains("QR") || $0.kind.contains("Aztec") }.map(\.area).max() ?? 0, any = l.codes.map(\.area).max() ?? 0
        let b: [Double] = [1, min(1, log1p(n) / 5), n < 6 ? 1 : 0, n == 0 ? 1 : 0, min(1, cover / 0.3), min(1, tall / 0.2), min(1, 5 * (l.faces.max() ?? 0).squareRoot()), l.faces.isEmpty ? 0 : 1, l.animals.isEmpty ? 0 : 1,
                           min(1, 3 * square.squareRoot()) + (qr ? 0.3 : 0), bar ? min(1, 3 * any.squareRoot()) : 0, l.screenshot ? 1 : 0, l.width > l.height ? 1 : 0] + Self.cues(l.pieces.map(\.text), words: n) + [Self.card(l.pieces.map(\.text), words: n, aspect: l.width / max(1, l.height), tall: tall)]
        return b + groups.map { g in g.labels.map { l.labels[$0] ?? 0 }.max() ?? 0 }
    }

    func read(_ l: WhatIsIt.Look, words: [(kind: String, chance: Double)], kinds named: [String], qr: Bool, bar: Bool) -> [(WhatIsIt.Subject, Double)] {
        let v = marks(l, qr: qr, bar: bar), p = Dictionary(words.map { ($0.kind, $0.chance) }, uniquingKeysWith: { x, _ in x }), r = min(1, Double(l.words) / 10), none = log(0.03)
        let z = kinds.indices.map { k -> Double in
            let lp = named.contains(kinds[k]) ? r * log((p[kinds[k]] ?? 0) + 0.003) + (1 - r) * none : none
            return zip(w[k], v).reduce(0) { $0 + $1.0 * $1.1 } + a * lp
        }
        let top = z.max() ?? 0, e = z.map { exp($0 - top) }, sum = e.reduce(0, +)
        return zip(kinds, e).compactMap { k, x in WhatIsIt.Subject(rawValue: k).map { ($0, x / sum) } }.sorted { $0.1 > $1.1 }
    }
}

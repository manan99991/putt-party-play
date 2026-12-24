import Foundation
import FoundationModels

/// What Am I Agreeing To? (12 Dec, Manan: "these emails come all the time and I don't know what they mean, so I ignore
/// them"). Terms of service, privacy policies, cardholder agreements and "we've updated our terms" emails, explained in
/// plain words: what this is, what you're agreeing to, and what it means for you. Two engines:
/// - a rules scanner that finds the clauses that matter most (arbitration, auto-renew, fees, data sharing, AI training,
///   account closure…) in any language-of-the-law wording, on every phone, and quotes the sentence it found;
/// - the AI write-up (Apple's cloud model when it's on, the on-phone model otherwise) built on those quotes.
/// It keeps the version you last checked for each company and, next time, shows only what changed.
/// Never legal advice: the page says so and points to a lawyer for questions.
enum TermsExplainer {

    struct Flag: Equatable, Identifiable {
        var id: String
        var title: String          // "Disputes go to arbitration, not court"
        var meaning: String        // what that means in real life
        var watch: Bool            // true = worth a second look; false = good to know
        var quote: String          // the sentence it came from
        var deadlineDays: Int? = nil   // "within 30 days" on an opt-out or cancel clause
    }

    struct Rule { let id: String; let pattern: String; let title: String; let meaning: String; let watch: Bool }

    /// The clauses people most often regret not reading, written the way lawyers write them.
    static let rules: [Rule] = [
        Rule(id: "arbitration", pattern: #"\barbitrat(e|ion|or)\b"#, title: "Disputes go to private arbitration, not court",
             meaning: "If something goes wrong, you usually can't take them to court. A private arbitrator decides, and the decision is hard to appeal.", watch: true),
        Rule(id: "classaction", pattern: #"\bclass[- ]action\b|\bclass, collective\b|\brepresentative (action|proceeding)\b"#, title: "You give up joining group lawsuits",
             meaning: "You can't team up with other customers to sue them together. Each person has to bring their own claim.", watch: true),
        Rule(id: "optout", pattern: #"\bopt[- ]?out\b"#, title: "There's a way to opt out",
             meaning: "You can say no to part of this, usually by a deadline. Look for how in the terms.", watch: false),
        Rule(id: "autorenew", pattern: #"\bauto(matic(ally)?)?[- ]?renew|\brenews? automatically\b|\brecurring (charge|payment|billing)s?\b"#, title: "It renews and charges you automatically",
             meaning: "You'll keep paying until you cancel. Set a reminder before the renewal date if you might not want it.", watch: true),
        Rule(id: "fees", pattern: #"\b(fee|fees|surcharge|penalty|late charge)\b"#, title: "There are fees",
             meaning: "Some actions cost money. Check which ones apply to how you use it.", watch: true),
        Rule(id: "pricechange", pattern: #"\b(may|can|could|might|reserves? the right to|will)\b[^.]{0,30}\b(change|raise|increase|adjust|modify|update)\b[^.]{0,40}\b(prices?|pricing|rates?|charges?|subscription (fee|cost)s?|fees?)\b|\b(prices?|pricing|rates?|fees?)\b[^.]{0,40}\b(may|can|could|might|are subject to|is subject to)\b[^.]{0,20}\b(change|increase|go up|adjusted|vary)\b"#, title: "They can change the price",
             meaning: "What you pay today can go up later. Check how much notice they give, and whether you can cancel first.", watch: true),
        Rule(id: "nofund", pattern: #"\bnon-?refundable\b|\bno refunds?\b|\brefunds? (are|will) not\b"#, title: "No refunds",
             meaning: "Once you pay, you may not get money back, even if you stop using it.", watch: true),
        Rule(id: "continueuse", pattern: #"\b(by continuing to use|continued use|continuing to access|if you continue to use)\b"#, title: "Keep using it and you've said yes",
             meaning: "You don't have to click anything. Just using it after the change date counts as agreeing.", watch: true),
        Rule(id: "changeanytime", pattern: #"\b(may|can|could|reserves? the right to) (change|modify|amend|update|revise)\b[^.]{0,80}\b(terms|policy|policies|agreement|at any time|from time to time)\b"#, title: "They can change the rules later",
             meaning: "These terms aren't fixed. They can update them, usually with notice like this email.", watch: false),
        Rule(id: "sell", pattern: #"\bsell (your )?(personal )?(data|information)\b|\bsale of (your )?personal information\b"#, title: "Your information may be sold",
             meaning: "They may sell details about you to other companies. Check for a 'Do not sell my information' setting.", watch: true),
        Rule(id: "share", pattern: #"\bshare\b[^.]{0,80}\b(third[- ]part(y|ies)|partners|affiliates|advertis)"#, title: "Your information is shared with other companies",
             meaning: "Details about you can go to partners, advertisers or related companies, not just this one.", watch: true),
        Rule(id: "ads", pattern: #"\b(targeted|personali[sz]ed|interest-based) (ads|advertising)\b|\bcookies?\b|\btracking technolog"#, title: "Used for ads and tracking",
             meaning: "What you do can be used to pick the ads you see. Many apps let you turn this off in privacy settings.", watch: false),
        Rule(id: "aitraining", pattern: #"\btrain(ing)?\b[^.]{0,40}\b(models?|artificial intelligence|machine learning|\bAI\b)|\bmachine learning\b|\bgenerative AI\b"#, title: "Your content may train their AI",
             meaning: "What you write or upload could be used to improve their AI. Look for a setting to opt out.", watch: true),
        Rule(id: "license", pattern: #"\b(worldwide|royalty[- ]free|perpetual|irrevocable|sublicensable)\b[^.]{0,80}\blicen[cs]e\b"#, title: "They can use what you post",
             meaning: "You keep ownership, but you give them broad rights to copy, show and share what you upload.", watch: true),
        Rule(id: "terminate", pattern: #"\b(suspend|terminate|close|disable)\b[^.]{0,60}\baccount\b[^.]{0,80}\b(any time|any reason|sole discretion|without notice)\b"#, title: "They can close your account at any time",
             meaning: "They can shut your account, sometimes without warning. Keep your own copies of anything important.", watch: true),
        Rule(id: "liability", pattern: #"\blimitation of liability\b|\bnot (be )?liable\b|\b(maximum|aggregate|total) liability\b"#, title: "What they owe you is limited",
             meaning: "If something goes wrong, the most they'll pay you back is capped, often at what you paid them.", watch: false),
        Rule(id: "law", pattern: #"\bgoverned by the laws? of\b"#, title: "Which place's laws apply",
             meaning: "Disputes follow the laws of the place named, which may not be where you live.", watch: false),
        Rule(id: "money", pattern: #"\b(APR|annual percentage rate|interest rate|variable rate|minimum payment)\b"#, title: "Interest and payment rules",
             meaning: "There are rules on interest or minimum payments. The numbers matter if you carry a balance.", watch: true),
        Rule(id: "insured", pattern: #"\b(FDIC|not (bank )?insured|pass-through (deposit )?insurance)\b"#, title: "Whether your money is insured",
             meaning: "This says whether the money you keep there is protected if the company fails. Read this part closely.", watch: true),
        Rule(id: "sensitive", pattern: #"\b(biometric|face(print| geometry)|fingerprint|precise location|health data|voiceprint)\b"#, title: "Sensitive details are collected",
             meaning: "They collect very personal details like your face, fingerprint, exact location or health. Check what you can switch off.", watch: true),
        Rule(id: "cancel", pattern: #"\bcancel\b[^.]{0,60}\b(at least|before|prior to|within)\b[^.]{0,20}\b\d+\s*(days?|hours?)\b"#, title: "A deadline to cancel",
             meaning: "To avoid the next charge you must cancel by a set time. Note the date.", watch: true),
    ]

    // MARK: reading the text

    static func sentences(_ text: String) -> [String] {
        var out: [String] = []
        text.enumerateSubstrings(in: text.startIndex..., options: [.bySentences, .localized]) { s, _, _, _ in
            if let s { let t = s.trimmingCharacters(in: .whitespacesAndNewlines); if t.count > 3 { out.append(t) } }
        }
        return out
    }

    /// Every rule that matches, once each, with the first sentence it matched.
    static func flags(in text: String) -> [Flag] {
        let ss = sentences(text)
        var out: [Flag] = []
        for r in rules {
            guard let s = ss.first(where: { $0.range(of: r.pattern, options: [.regularExpression, .caseInsensitive]) != nil }) else { continue }
            var f = Flag(id: r.id, title: r.title, meaning: r.meaning, watch: r.watch, quote: String(s.prefix(320)))
            if r.id == "optout" || r.id == "cancel", let d = days(in: s) { f.deadlineDays = d }
            out.append(f)
        }
        // "Keep using it" says more than "they can change it": show one, not both.
        if out.contains(where: { $0.id == "continueuse" }) { out.removeAll { $0.id == "changeanytime" } }
        // One sentence about prices is said once, as that.
        if let p = out.first(where: { $0.id == "pricechange" }) { out.removeAll { $0.id == "changeanytime" && $0.quote == p.quote || $0.id == "fees" && $0.quote == p.quote } }
        return out.sorted { $0.watch && !$1.watch }
    }

    static func days(in s: String) -> Int? {
        guard let r = s.range(of: #"\b(\d{1,3})\s*(calendar |business )?days?\b"#, options: .regularExpression) else { return nil }
        return Int(s[r].prefix { $0.isNumber })
    }

    /// An email that only announces terms ("please review", "we've updated") and points to them, without the terms
    /// themselves — the X Money email Manan sent. The real changes are behind the link.
    static func isJustANotice(_ text: String) -> Bool {
        let low = text.lowercased()
        guard text.count < 3_000 else { return false }
        let announces = low.range(of: #"\b(review|updated?|changes? to|changing|new version of|annual review)\b[^.]{0,60}\b(terms|policy|policies|agreement)"#, options: .regularExpression) != nil
            || low.range(of: #"\b(terms|policy|policies|agreement)s?\b[^.]{0,40}\b(have|has|are|is|will be) (changed|changing|updated|updating)"#, options: .regularExpression) != nil
        let substance = ["arbitrat", "liable", "liability", "governed by", "indemnif", "warrant"].filter { low.contains($0) }.count
        return announces && substance == 0
    }

    /// The company the text is about: a line naming an LLC/Inc./Ltd, else the "Your X account" name.
    static func company(in text: String) -> String? {
        if let r = text.range(of: #"\b([A-Z][\w&.'-]*(?: [A-Z][\w&.'-]*){0,4}) (LLC|L\.L\.C\.|Inc\.?|Ltd\.?|Limited|Corp\.?|Corporation|GmbH|PLC|N\.A\.)"#, options: .regularExpression) {
            return String(text[r]).trimmingCharacters(in: .whitespaces)
        }
        if let r = text.range(of: #"(?i)\byour ([A-Z][\w+]*(?: [A-Z][\w+]*){0,2}) (account|subscription|card|membership)\b"#, options: .regularExpression) {
            let words = text[r].split(separator: " ").dropFirst().dropLast()
            if !words.isEmpty { return words.joined(separator: " ") }
        }
        return nil
    }

    static func key(for company: String) -> String {
        company.lowercased().replacingOccurrences(of: #"\b(llc|inc|ltd|limited|corp|corporation|gmbh|plc|n\.a)\.?\b"#, with: "", options: .regularExpression)
            .components(separatedBy: CharacterSet.alphanumerics.inverted).filter { !$0.isEmpty }.joined(separator: "-")
    }

    /// Sentences added and removed since the saved version (normalised so spacing and case changes don't count).
    static func changes(old: String, new: String) -> (added: [String], removed: [String]) {
        func norm(_ s: String) -> String { s.lowercased().components(separatedBy: .whitespacesAndNewlines).filter { !$0.isEmpty }.joined(separator: " ") }
        let a = sentences(old), b = sentences(new)
        let oldSet = Set(a.map(norm)), newSet = Set(b.map(norm))
        return (b.filter { !oldSet.contains(norm($0)) }, a.filter { !newSet.contains(norm($0)) })
    }

    /// What the AI reads: the flagged sentences first (they matter most), then the opening, up to `limit` characters,
    /// so a 20-page policy still fits the model.
    static func excerpt(_ text: String, limit: Int = 6_000) -> String {
        let ss = sentences(text)
        var picked: [String] = []
        var used = Set<Int>()
        for (i, s) in ss.enumerated() where rules.contains(where: { s.range(of: $0.pattern, options: [.regularExpression, .caseInsensitive]) != nil }) {
            picked.append(s); used.insert(i)
        }
        var out = ""
        for s in picked + ss.prefix(12).enumerated().filter({ !used.contains($0.offset) }).map(\.element) {
            if out.count + s.count + 1 > limit { break }
            out += s + "\n"
        }
        return out.isEmpty ? String(text.prefix(limit)) : out
    }

    // MARK: the write-up

    @Generable struct Plain {
        @Guide(description: "Two or three short, friendly sentences: what this document or email is and who it's from. Plain words a 12-year-old understands. No legal jargon.") var whatItIs: String
        @Guide(description: "What the person is agreeing to or what is changing, most important first. Each one short sentence in plain words. Only things the text actually says.", .maximumCount(6)) var agreeing: [String]
        @Guide(description: "How this affects the person in everyday life: money, privacy, their rights if something goes wrong. Each one short sentence starting with 'You'.", .maximumCount(4)) var forYou: [String]
        @Guide(description: "Practical things they can do now, like a setting to change, a deadline to note, or how to opt out or cancel. Empty if the text gives nothing to act on.", .maximumCount(3)) var actions: [String]
    }

    struct Explanation: Equatable {
        var company: String?
        var whatItIs: String
        var agreeing: [String]
        var forYou: [String]
        var actions: [String]
        var flags: [Flag]
        var byAI: Bool
        var noticeOnly: Bool
        /// The model read the flagged clauses and the opening, not every sentence. The checks read all of it.
        var partly = false
        var changedSinceLast: (added: Int, removed: Int)?
        static func == (a: Explanation, b: Explanation) -> Bool { a.whatItIs == b.whatItIs && a.agreeing == b.agreeing && a.flags == b.flags }
    }

    static let instructions = """
    You explain terms of service, privacy policies, account agreements and "we've updated our terms" emails to ordinary people. \
    Use short, warm, plain sentences anyone can follow. Explain what each point means in real life (money, privacy, rights). \
    Say only what the text says; never invent fees, dates or rules. If the text doesn't say what changed, say that plainly. \
    Don't tell people what to decide and don't give legal advice.
    """
    /// Answer in the phone's language.
    static var language: String { Locale.current.localizedString(forLanguageCode: Locale.current.language.languageCode?.identifier ?? "en") ?? "English" }

    /// The rules first, then the AI on top when this phone has it. Always returns an answer.
    static func explain(_ text: String, previous: String? = nil, cloud: Bool = false) async -> Explanation {
        let flags = flags(in: text)
        let notice = isJustANotice(text)
        let who = company(in: text)
        var changed: (Int, Int)?
        var source = text
        if let previous, !previous.isEmpty {
            let d = changes(old: previous, new: text)
            changed = (d.added.count, d.removed.count)
            if !d.added.isEmpty { source = "New or changed parts:\n" + d.added.joined(separator: "\n") + "\n\nThe rest:\n" + text }
        }
        var plain: Plain?
        if #available(iOS 26.0, *) {
            let clues = flags.map { "- \($0.title): \($0.quote)" }.joined(separator: "\n")
            let prompt = """
            \(notice ? "This is only an email announcing terms; it links to them but doesn't include them.\n" : "")\
            \(clues.isEmpty ? "" : "Important clauses found:\n\(clues)\n\n")Text:
            \(excerpt(source))
            """
            plain = await AIEngine.generate(Plain.self, instructions: instructions + " Write your answer in \(language).", prompt: prompt, options: GenerationOptions(temperature: 0.2), cloud: cloud)
        }
        if let p = plain, !p.whatItIs.trimmingCharacters(in: .whitespaces).isEmpty {
            return Explanation(company: who, whatItIs: p.whatItIs, agreeing: p.agreeing, forYou: p.forYou, actions: p.actions,
                               flags: flags, byAI: true, noticeOnly: notice, partly: excerpt(source).count < source.trimmingCharacters(in: .whitespacesAndNewlines).count * 9 / 10, changedSinceLast: changed)
        }
        return fallback(text, flags: flags, notice: notice, company: who, changed: changed)
    }

    /// Without a model: the same three cards, from the clauses the rules found.
    static func fallback(_ text: String, flags: [Flag], notice: Bool, company: String?, changed: (Int, Int)?) -> Explanation {
        var what: String
        if notice {
            what = (company.map { $0 + ": " } ?? "") + L("A reminder about the terms and policies. This email doesn't say what's in them or what changed; that's behind the link in the email.")
        } else if flags.isEmpty {
            what = (company.map { $0 + ": " } ?? "") + L("Terms from a company. Tenzy didn't find any of the clauses people most often regret, but read anything about money closely.")
        } else {
            what = (company.map { $0 + ": " } ?? "") + L("Terms from a company. Here are the parts that matter most, in plain words.")
        }
        let agreeing = flags.prefix(6).map { L($0.title) }
        var forYou = flags.filter(\.watch).prefix(4).map { L($0.meaning) }
        if forYou.isEmpty, notice { forYou = [L("You agree to the terms by keeping on using the service, even if you never open them.")] }
        var actions: [String] = []
        if notice { actions.append(L("Open the link in the email, then share that page to Tenzy to see what's in it.")) }
        if let o = flags.first(where: { $0.id == "optout" }) {
            actions.append(L("You can opt out.") + (o.deadlineDays.map { " " + String(format: L("You have %d days."), $0) } ?? ""))
        }
        if flags.contains(where: { $0.id == "autorenew" || $0.id == "cancel" }) { actions.append(L("Note the renewal or cancel-by date in your calendar.")) }
        return Explanation(company: company, whatItIs: what, agreeing: agreeing, forYou: forYou, actions: Array(actions.prefix(3)),
                           flags: flags, byAI: false, noticeOnly: notice, changedSinceLast: changed)
    }

    // MARK: remembering what you checked

    static var folder: URL {
        let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Terms", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }
    static func saved(_ company: String) -> (text: String, date: Date)? {
        let u = folder.appendingPathComponent(key(for: company) + ".txt")
        guard let t = try? String(contentsOf: u, encoding: .utf8), let d = (try? u.resourceValues(forKeys: [.contentModificationDateKey]))?.contentModificationDate else { return nil }
        return (t, d)
    }
    static func save(_ text: String, company: String) {
        guard !isJustANotice(text), !key(for: company).isEmpty else { return }   // a notice isn't the terms
        try? text.write(to: folder.appendingPathComponent(key(for: company) + ".txt"), atomically: true, encoding: .utf8)
    }
}

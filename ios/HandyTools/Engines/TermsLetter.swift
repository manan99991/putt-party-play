import Foundation

/// A letter to a company, ready to send: opting out, cancelling, or asking for your information to be deleted. General wording, not legal advice.
enum TermsLetter: String, CaseIterable, Identifiable {
    case optOut, cancel, delete
    var id: String { rawValue }
    var title: String { switch self { case .optOut: return "Opt out"; case .cancel: return "Cancel"; case .delete: return "Delete my information" } }

    /// Which fit these terms: opting out only where the terms offer it.
    static func fitting(_ flags: [TermsExplainer.Flag]) -> [TermsLetter] {
        let ids = Set(flags.map(\.id))
        return (ids.contains("optout") ? [.optOut] : []) + (ids.isDisjoint(with: ["autorenew", "cancel", "nofund"]) ? [] : [.cancel]) + (ids.isDisjoint(with: ["sell", "share", "aitraining", "sensitive", "ads"]) ? [] : [.delete])
    }

    /// In English: it goes to the company whose English terms were read. `words` is the clause it leans on.
    func text(company: String?, name: String, account: String, clause: String?, date: Date = Date()) -> String {
        let who = company?.isEmpty == false ? company! : "Customer Service"
        let me = name.trimmingCharacters(in: .whitespaces).isEmpty ? "[your name]" : name.trimmingCharacters(in: .whitespaces)
        let acc = account.trimmingCharacters(in: .whitespaces).isEmpty ? "[the email or number of your account]" : account.trimmingCharacters(in: .whitespaces)
        let day = date.formatted(Date.FormatStyle(date: .long, time: .omitted, locale: Locale(identifier: "en_US")))
        let quote = clause.map { "Your terms say: \"\($0.trimmingCharacters(in: .whitespacesAndNewlines))\"\n\n" } ?? ""
        let body: String
        switch self {
        case .optOut:
            let what = clause?.range(of: #"arbitrat|class"#, options: [.regularExpression, .caseInsensitive]) != nil ? "the arbitration agreement and the waiver of class actions" : "the terms described above"
            body = quote + "I am writing to opt out of \(what). Please apply this to my account from today and confirm in writing that my choice has been recorded."
        case .cancel: body = quote + "Please cancel my subscription and turn off automatic renewal. Do not charge me again. Please confirm in writing the date it ends."
        case .delete: body = "Please delete the personal information you hold about me, and do not sell or share it with other companies. If you must keep some of it, please tell me what and why. Please confirm in writing when this is done."
        }
        return "\(day)\n\nTo \(who),\n\n\(body)\n\nName: \(me)\nAccount: \(acc)\n\nThank you,\n\(me)"
    }
    var subject: String { switch self { case .optOut: return "Opt-out notice"; case .cancel: return "Cancellation of my subscription"; case .delete: return "Request to delete my personal information" } }

    /// Where the terms say to write: the address in the sentence about it, or the only one there is.
    func address(in text: String) -> String? {
        let mail = #"[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+"#
        let word: String; switch self { case .optOut: word = "opt"; case .cancel: word = "cancel"; case .delete: word = "delet|privacy" }
        func first(_ s: String) -> String? { s.range(of: mail, options: .regularExpression).map { String(s[$0]) } }
        for s in TermsExplainer.sentences(text) where s.range(of: word, options: [.regularExpression, .caseInsensitive]) != nil { if let a = first(s) { return a } }
        guard let re = try? NSRegularExpression(pattern: mail) else { return nil }
        let all = Set(re.matches(in: text, range: NSRange(text.startIndex..., in: text)).compactMap { Range($0.range, in: text).map { String(text[$0]).lowercased() } })
        return all.count == 1 ? all.first : nil
    }
    func mail(_ body: String, to: String?) -> URL? {
        var c = URLComponents(); c.scheme = "mailto"; c.path = to ?? ""; c.queryItems = [URLQueryItem(name: "subject", value: subject), URLQueryItem(name: "body", value: body)]
        return c.url
    }
}

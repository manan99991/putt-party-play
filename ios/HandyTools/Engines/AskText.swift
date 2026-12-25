import Foundation
import NaturalLanguage

/// A question about a text that is right here (a meeting, a note, the terms of a service), answered with the very lines it comes from. When
/// nothing in it answers, it says so. The search is plain matching and works on every phone; Apple Intelligence, on the phone itself, only
/// turns the lines found into a sentence.
enum AskText {
    struct Answer: Equatable { var words: String?; var lines: [Int] }

    private static let asking: Set<String> = ["what", "who", "when", "where", "why", "how", "which", "do", "does", "did", "is", "are", "was", "were", "can", "could", "will", "would", "should", "the", "a", "an", "of", "to", "in", "on",
        "for", "and", "or", "we", "i", "you", "they", "he", "she", "it", "about", "say", "said", "tell", "me", "us", "there", "this", "that", "be", "have", "has", "with", "any", "much", "many", "long", "decide", "talk", "mention", "get", "got", "give", "ever", "still", "if", "please", "my", "your", "our", "their",
        "que", "quien", "cuando", "como", "el", "la", "los", "las", "un", "una", "de", "en", "y", "wer", "was", "wann", "wo", "wie", "der", "die", "das", "und", "le", "les", "des", "et", "qui", "quand", "est", "il", "che", "chi", "o", "os", "as", "quem"]
    /// Words that mean the same in a contract or a meeting.
    private static let same: [Set<String>] = [["cancel", "terminate", "end", "stop", "close", "quit"], ["refund", "reimburse", "return", "repay"], ["price", "cost", "fee", "charge", "pay", "payment", "money", "budget", "bill", "expensive"],
        ["sell", "share", "disclose", "transfer"], ["data", "information", "personal", "privacy"], ["deadline", "due", "date", "by"], ["sue", "court", "arbitration", "lawsuit", "dispute"], ["renew", "renewal", "renews", "automatically"],
        ["change", "modify", "update", "amend"], ["delete", "remove", "erase"], ["responsible", "liable", "liability"], ["photo", "picture", "content", "post"], ["kid", "child", "children", "minor"], ["meet", "meeting", "call"], ["buy", "purchase", "order"]]

    static func words(_ s: String) -> [String] {
        let t = NLTagger(tagSchemes: [.lemma]); t.string = s
        var out: [String] = []
        t.enumerateTags(in: s.startIndex..<s.endIndex, unit: .word, scheme: .lemma, options: [.omitWhitespace, .omitPunctuation]) { tag, r in
            let raw = s[r].lowercased().folding(options: .diacriticInsensitive, locale: nil)
            var w = (tag?.rawValue.isEmpty == false ? tag!.rawValue : raw).lowercased().folding(options: .diacriticInsensitive, locale: nil)
            // Without the phone's word forms (they come with a download) at least one and many are the same word.
            if w == raw, w.count > 4, w.hasSuffix("s"), !w.hasSuffix("ss") { w.removeLast() }
            out.append(w); return true
        }
        return out
    }

    /// The lines that answer, best first. Empty when nothing does.
    static func find(_ question: String, in lines: [String], most: Int = 3) -> [Int] {
        let q = question.lowercased(), all = words(question), key = Set(all.filter { !asking.contains($0) && ($0.count > 1 || $0.first?.isNumber == true) })
        guard !lines.isEmpty, !key.isEmpty || all.count > 1 else { return [] }
        let bags = lines.map { Set(words($0)) }
        var df: [String: Int] = [:]; for b in bags { for w in b { df[w, default: 0] += 1 } }
        func rare(_ w: String) -> Double { log(1 + Double(lines.count) / Double(max(1, df[w] ?? 1))) + 0.3 }
        func has(_ l: String, _ p: String) -> Bool { l.range(of: p, options: [.regularExpression, .caseInsensitive]) != nil }
        let when = has(q, #"\b(when|what (day|time|date)|how long|deadline|cuando|quand|wann|quando)\b"#), much = has(q, #"\b(how much|how many|price|cost|budget|cuanto|combien|wieviel|wie viel|quanto)\b"#), who = has(q, #"\b(who|quien|qui|wer|chi|quem)\b"#)
        let whole = key.reduce(0) { $0 + rare($1) }
        var scored: [(Int, Double)] = []
        for (i, b) in bags.enumerated() {
            var s = 0.0
            for k in key {
                if b.contains(k) { s += rare(k) }
                else if let g = same.first(where: { $0.contains(k) }), !g.isDisjoint(with: b) { s += rare(k) * 0.7 }
                else if k.count > 4, b.contains(where: { $0.contains(k) || $0.count > 4 && $0.hasPrefix(k.prefix(5)) && abs($0.count - k.count) < 4 }) { s += rare(k) * 0.7 }
            }
            guard s > 0 else { continue }
            let l = lines[i]
            if when, has(l, #"\d{1,2}(:\d{2})?\s?(am|pm|days?|weeks?|months?|years?|hours?)|\b(mon|tues|wednes|thurs|fri|satur|sun)day|tomorrow|tonight|next (week|month)|january|february|march|april|may|june|july|august|september|october|november|december|\d{1,2}[/.]\d{1,2}"#) { s *= 1.4 }
            if much, has(l, #"[$€£¥₹]|\d"#) { s *= 1.4 }
            if who, l.split(separator: " ").dropFirst().contains(where: { $0.first?.isUppercase == true && $0.count > 2 }) { s *= 1.2 }
            scored.append((i, s))
        }
        let best = scored.map(\.1).max() ?? 0
        // Half of what was asked must be in the line; one common word in passing is no answer.
        guard best >= whole * 0.45 else { return [] }
        return scored.filter { $0.1 >= best * 0.6 }.sorted { $0.1 == $1.1 ? $0.0 < $1.0 : $0.1 > $1.1 }.prefix(most).map(\.0)
    }

    static func answer(_ question: String, in lines: [String]) async -> Answer {
        let hits = await offMain { find(question, in: lines) }
        guard AIEngine.isAvailable, !hits.isEmpty else { return Answer(words: nil, lines: hits) }
        let near = Set(hits.flatMap { [$0 - 1, $0, $0 + 1] }).filter(lines.indices.contains).sorted()
        let s = try? await AIEngine.run(instructions: "Answer the question in one short sentence, in the question's language, using only the lines given. If the lines don't answer it, reply only: NOT SAID.",
                                        prompt: "Lines:\n" + near.map { lines[$0] }.joined(separator: "\n") + "\n\nQuestion: " + question, timeout: 20, cloud: false)
        guard let s = s?.trimmingCharacters(in: .whitespacesAndNewlines), !s.isEmpty else { return Answer(words: nil, lines: hits) }
        return s.uppercased().contains("NOT SAID") ? Answer(words: nil, lines: hits) : Answer(words: s, lines: hits)
    }
}

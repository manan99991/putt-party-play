import Foundation

/// What Fix did to a text, word by word, so it can be seen and each change put back (24 Dec: the corrected text just stood there, and a name
/// "corrected" into another word went out unnoticed).
enum TextCompare {
    /// A stretch that stayed (`was` == `now`) or was changed. Spaces and line breaks belong to the word before them, so joining `now` gives the text.
    struct Piece: Identifiable, Equatable { let id: Int; let was: String; var now: String; var changed: Bool { was != now } }

    static func words(_ s: String) -> [String] {
        var out: [String] = [], cur = "", space = false
        for c in s {
            if c.isWhitespace { cur.append(c); space = true } else { if space { out.append(cur); cur = ""; space = false }; cur.append(c) }
        }
        if !cur.isEmpty { out.append(cur) }
        return out
    }

    static func pieces(_ old: String, _ new: String) -> [Piece] {
        let a = words(old), b = words(new)
        guard a.count * b.count < 6_000_000 else { return [Piece(id: 0, was: old, now: new)] }
        // Compared without the spaces, so a word at the end of a line is still the same word.
        let x = a.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }, y = b.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
        var removed = Set<Int>(), added = Set<Int>()
        for c in y.difference(from: x) { switch c { case .remove(let o, _, _): removed.insert(o); case .insert(let o, _, _): added.insert(o) } }
        var out: [Piece] = [], i = 0, j = 0
        while i < a.count || j < b.count {
            var was = "", now = ""
            while i < a.count, removed.contains(i) { was += a[i]; i += 1 }
            while j < b.count, added.contains(j) { now += b[j]; j += 1 }
            if !was.isEmpty || !now.isEmpty { out.append(.init(id: out.count, was: was, now: now)); continue }
            guard i < a.count, j < b.count else { break }
            out.append(.init(id: out.count, was: b[j], now: b[j])); i += 1; j += 1
        }
        return out
    }
    static func text(_ p: [Piece]) -> String { p.map(\.now).joined() }

    /// Numbers, times, dates, links and names in the first text that the second doesn't have any more: what a shorter version must not lose without
    /// a word. "3 pm" and "3pm", "1,200" and "1200" are the same.
    static func lost(from old: String, in new: String) -> [String] {
        func plain(_ s: String) -> String { s.lowercased().filter { $0.isLetter || $0.isNumber } }
        var out: [String] = []; let have = plain(new)
        func add(_ s: String) { let p = plain(s); if !p.isEmpty, !have.contains(p), !out.contains(where: { plain($0).contains(p) }) { out.append(s) } }
        func take(_ pattern: String) {
            guard let re = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive) else { return }
            for m in re.matches(in: old, range: NSRange(old.startIndex..., in: old)) { if let r = Range(m.range, in: old) { add(String(old[r]).trimmingCharacters(in: CharacterSet(charactersIn: " .,;:!?"))) } }
        }
        take(#"https?://\S+|\S+@\S+\.\w+"#)
        take(#"\b\d{1,2}(?:[:.]\d{2})?\s?(?:am|pm|a\.m\.|p\.m\.|uhr|h)\b"#)
        take(#"[$£€₹¥]\s?\d[\d.,]*|\b\d[\d.,:/-]*%?"#)
        take(#"\b(?:mon|tues|wednes|thurs|fri|satur|sun)day\b|\b(?:january|february|march|april|june|july|august|september|october|november|december)\b(?:\s+\d{1,2})?"#)
        // A name as the name alone: the name finder sometimes takes the greeting with it ("Hi Ana"), and "Hi" was then called lost.
        let greet: Set<String> = ["hi", "hello", "hey", "dear", "hola", "bonjour", "hallo", "ciao", "olá", "ola", "namaste"]
        PDFRedactor.names(in: [old]).map { n in n.split(separator: " ").filter { !greet.contains($0.lowercased()) }.joined(separator: " ") }.filter { !$0.isEmpty }.forEach(add)
        return out
    }

    /// Mistakes a spelling checker can't see, because every word in them is a word. English only, and only where it can't be meant.
    static let slips: [(String, String)] = [
        (#"\b(could|should|would|must|might) of\b"#, "$1 have"),
        (#"\b(?!(?:had|that|very|no|bye|so|ha|really|many|much|is|her|you|it|on|in|do|can|more|long|knock)\b)([a-z]{2,}) \1\b"#, "$1"),
        (#"\balot\b"#, "a lot"),
        (#"\byour (welcome|going to|coming to|getting|invited to)\b"#, "you're $1"),
        (#"\bits (been|not|a|an|the)\b"#, "it's $1"),
        (#"\b(?:their|there) (going to|coming to)\b"#, "they're $1"),
        (#"\b(more|less|better|worse|bigger|smaller|rather|later|earlier|older|younger|faster|easier|cheaper) then\b"#, "$1 than"),
        (#"\bto (much|many|late|early|expensive) (?=for|to|of|and)"#, "too $1 "),
        (#"\ba (?=(?:apple|email|hour|honest|idea|example|answer|office|invoice|appointment|update|order|issue|error|old|easy|extra|item|event|address)\b)"#, "an "),
        (#"\ban (?=(?:user|university|one|unique|european|useful)\b)"#, "a "),
    ]
    static func slipsFixed(_ s: String) -> (text: String, fixes: Int) {
        var out = s, n = 0
        for (p, w) in slips {
            guard let re = try? NSRegularExpression(pattern: p, options: .caseInsensitive) else { continue }
            for m in re.matches(in: out, range: NSRange(out.startIndex..., in: out)).reversed() {
                guard let r = Range(m.range, in: out) else { continue }
                var put = re.replacementString(for: m, in: out, offset: 0, template: w)
                // "Your going" at the start keeps its capital.
                if out[r].first?.isUppercase == true { put = put.prefix(1).uppercased() + put.dropFirst() }
                if put != out[r] { out.replaceSubrange(r, with: put); n += 1 }
            }
        }
        return (out, n)
    }
}

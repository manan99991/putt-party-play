import Foundation
import UIKit
import NaturalLanguage

/// Text utilities that work without a language model — spelling fixes, extractive summaries,
/// bullet-ing, stats — used as the always-available layer under Text Studio, Voice → Notes and
/// the Explainer. The on-device model improves on these when present.
enum TextTools {
    /// Resolve a detected language hint (e.g. "es", "en-GB") to a language the system spell checker
    /// actually supports, falling back to the closest base language, then English.
    static func checkerLanguage(for hint: String) -> String {
        let available = UITextChecker.availableLanguages
        if available.contains(hint) { return hint }
        let underscored = hint.replacingOccurrences(of: "-", with: "_")
        if available.contains(underscored) { return underscored }
        let base = String(hint.prefix(2))
        return available.first { $0.hasPrefix(base) } ?? (available.contains("en") ? "en" : available.first ?? "en")
    }

    /// Everyday English words, to choose between spelling guesses.
    private static let everyday = Set("about after again all also always am an and another any are around as ask at away back be because been before being believe better between book both but buy by call came can cannot car change check children clean close could day decide did different difference do does doing done down each early easy email end enough even ever every everyone everything family few find first five for form found four friend friends from full gave get getting give go going good got great had half happen hard has have having he hear hello help her here high him his home house how hope if important in into is it its job just keep kind knew know last late later learn leave left let letter life like list little live long look looking lot love made make making many may maybe me mean meet meeting message might minute minutes money month more morning most much must my name need never new next nice night no not nothing now number of off office often old on once one only open or other our out over own paid part pay people perhaps phone place plan please possible probably problem put question quite read ready really receive received remember right said same saw say school see seen send sent separate should show since small so some someone something soon sorry start still stop such sure take talk tell than thank thanks that the their them then there these they thing things think this those though thought three through time to today together tomorrow tonight too took try trying two under until up us use used usually very wait want was water way we week weekend welcome well went were what when where whether which while who whole why will with without word work working would write wrote year years yes yesterday yet you your".split(separator: " ").map(String.init))

    /// Fix misspellings using the system spell checker (keeps the author's words otherwise). The
    /// language hint follows the text, so a Spanish note is checked in Spanish, not flagged wholesale.
    @MainActor static func fixSpelling(_ text: String, language hint: String = "en") -> (text: String, fixes: Int) {
        let language = checkerLanguage(for: hint)
        let checker = UITextChecker()
        var out = text as NSString
        var fixes = 0
        var offset = 0
        while offset < out.length {
            let r = checker.rangeOfMisspelledWord(in: out as String, range: NSRange(location: offset, length: out.length - offset), startingAt: offset, wrap: false, language: language)
            if r.location == NSNotFound { break }
            let word = out.substring(with: r)
            // Part of a link, an address or a file name isn't a word to correct.
            let blank = CharacterSet.whitespacesAndNewlines
            let from = out.rangeOfCharacter(from: blank, options: .backwards, range: NSRange(location: 0, length: r.location)), to = out.rangeOfCharacter(from: blank, range: NSRange(location: NSMaxRange(r), length: out.length - NSMaxRange(r)))
            let a = from.location == NSNotFound ? 0 : NSMaxRange(from), z = to.location == NSNotFound ? out.length : to.location
            if out.substring(with: NSRange(location: a, length: z - a)).range(of: #"[@/\\_]|\w\.\w"#, options: .regularExpression) != nil { offset = NSMaxRange(r); continue }
            let all = checker.guesses(forWordRange: r, in: out as String, language: language) ?? []
            // The phone's first guess isn't always the likely one ("shoud" → "shout"): an everyday word among the first few wins.
            if let g = (language.hasPrefix("en") ? all.prefix(5).first { everyday.contains($0.lowercased()) } : nil) ?? all.first, g.lowercased() != word.lowercased(), word.rangeOfCharacter(from: .decimalDigits) == nil, word.first?.isUppercase != true || g.first?.isUppercase == true {
                out = out.replacingCharacters(in: r, with: g) as NSString
                fixes += 1
                offset = r.location + (g as NSString).length
            } else { offset = r.location + r.length }
        }
        var s = out as String
        // basic mechanics: double spaces, space before punctuation, capital after sentence end, "i" → "I"
        s = s.replacingOccurrences(of: #" {2,}"#, with: " ", options: .regularExpression)
        // "think .so we": a stop typed on the wrong side of the space ends a sentence. A lone ".pdf" or ".com" doesn't.
        s = s.replacingOccurrences(of: #"(?<=\w) +\.(?!(?:pdf|jpe?g|png|gif|heic|docx?|xlsx?|pptx?|txt|csv|zip|mp[34]|mov|m4a|com|org|net|io|gov|edu)\b)(?=[a-z])"#, with: ". ", options: .regularExpression)
        s = s.replacingOccurrences(of: #" +([,.!?;:])"#, with: "$1", options: .regularExpression)
        // "i" → "I" is English-only; in other languages a lone "i" is a real word, so leave it.
        if language.hasPrefix("en") { s = s.replacingOccurrences(of: #"\bi\b"#, with: "I", options: .regularExpression) }
        s = capitalizeSentences(s)
        return (s, fixes)
    }

    static func capitalizeSentences(_ s: String) -> String {
        var out = "", capNext = true, stop = false
        for ch in s {
            if capNext, ch.isLetter { out.append(contentsOf: String(ch).uppercased()); capNext = false }
            else { out.append(ch) }
            // A stop only ends a sentence when a space follows: example.com and 3.5 stay as they are.
            if ".!?".contains(ch) { stop = true } else if ch.isWhitespace { if stop || ch.isNewline { capNext = true }; stop = false }
            else if ch.isLetter || ch.isNumber { capNext = false; stop = false }
        }
        return out
    }

    static func sentences(_ text: String) -> [String] {
        var out: [String] = []
        let tok = NLTokenizer(unit: .sentence); tok.string = text
        tok.enumerateTokens(in: text.startIndex..<text.endIndex) { r, _ in
            let s = text[r].trimmingCharacters(in: .whitespacesAndNewlines); if !s.isEmpty { out.append(s) }; return true }
        return out
    }

    /// Extractive summary. Rebuilt 1 Dec after a 2,090-word recording came back as "Right. Right? Right? Um, you know." —
    /// the old score was the AVERAGE frequency per word, so a one-word sentence of the most repeated word won. Now:
    /// only full sentences are candidates, filler words never count as topics, a sentence scores by the distinct topic
    /// words it carries (not an average), and a pick that repeats one already chosen is skipped.
    static func summarize(_ text: String, sentences count: Int = 3) -> [String] {
        let sents = sentences(text)
        guard sents.count > count else { return sents }
        func wc(_ s: String) -> Int { s.split { $0.isWhitespace }.count }
        // Candidates: real sentences. Speech is full of one-word replies ("Right?", "Okay.") that are never the point.
        var minWords = 8
        var pool = sents.indices.filter { wc(sents[$0]) >= minWords }
        if pool.count < count { minWords = 5; pool = sents.indices.filter { wc(sents[$0]) >= minWords } }
        if pool.count < count { pool = Array(sents.indices) }
        var freq: [String: Int] = [:]
        for w in words(text) { freq[w, default: 0] += 1 }
        func topics(_ s: String) -> Set<String> { Set(words(s).filter { !fillers.contains($0) }) }
        let maxF = Double(freq.values.max() ?? 1)
        func score(_ i: Int) -> Double {
            let t = topics(sents[i]); guard !t.isEmpty else { return 0 }
            // A word said 40 times is a habit, not a topic: dampen with log so no word dominates.
            let sum = t.reduce(0.0) { $0 + log(1 + Double(freq[$1] ?? 0)) / log(1 + maxF) }
            let n = Double(wc(sents[i]))
            let lengthFit = n > 45 ? 45 / n : 1            // rambling run-ons are poor summary lines
            let lead = i < max(1, sents.count / 10) ? 1.15 : 1.0
            return sum / sqrt(max(n, 1)) * lengthFit * lead
        }
        var chosen: [Int] = []
        for i in pool.sorted(by: { score($0) > score($1) }) {
            if chosen.count == count { break }
            let ti = topics(sents[i])
            let repeats = chosen.contains { j in
                let tj = topics(sents[j]); let inter = ti.intersection(tj).count
                return Double(inter) / Double(max(1, min(ti.count, tj.count))) > 0.6 }
            if !repeats { chosen.append(i) }
        }
        // Not enough distinct ones (very repetitive talk): top up with the best remaining.
        for i in pool.sorted(by: { score($0) > score($1) }) where chosen.count < count && !chosen.contains(i) { chosen.append(i) }
        return chosen.sorted().map { tidySpoken(sents[$0]) }
    }

    /// About half as long, and never without what was asked: a question, a request, a date or a time always stays.
    static func shorten(_ text: String) -> [String] {
        let all = sentences(text), n = max(1, all.count / 2)
        guard all.count > 1 else { return all }
        let dates = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.date.rawValue)
        func must(_ s: String) -> Bool {
            s.contains("?") || dates?.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil
                || s.range(of: #"\b(please|can you|could you|would you|need you to|let me know|deadline|due|by (monday|tuesday|wednesday|thursday|friday|saturday|sunday|tomorrow|tonight|noon))\b"#, options: [.regularExpression, .caseInsensitive]) != nil
        }
        var keep = Set(all.indices.filter { must(all[$0]) })
        if keep.count < n {
            let best = Set(summarize(text, sentences: n))
            for i in all.indices where keep.count < n && !keep.contains(i) && best.contains(tidySpoken(all[i])) { keep.insert(i) }
            for i in all.indices where keep.count < n { keep.insert(i) }
        }
        return keep.sorted().map { tidySpoken(all[$0]) }
    }

    /// Words that are talk-habit, not subject matter.
    static let fillers: Set<String> = ["right", "okay", "yeah", "know", "really", "going", "think", "said", "well", "actually", "basically", "kind", "mean", "stuff", "thing", "things", "something", "anyway", "anyways", "sorry", "thanks", "thank", "yes", "sure", "gonna", "want", "guys", "look", "maybe", "pretty", "much", "even", "back", "forth", "still", "want"]

    /// Drops spoken throat-clearing from the front of a picked sentence ("Um, so, okay. …" → the sentence itself).
    static func tidySpoken(_ s: String) -> String {
        var t = s.trimmingCharacters(in: .whitespacesAndNewlines)
        let lead = #"^((um+|uh+|er|ah|hmm|so|and|but|well|okay|ok|right|yeah|like|you know|i mean|basically|actually)[,\s]+)+"#
        if let r = t.range(of: lead, options: [.regularExpression, .caseInsensitive]), t.distance(from: r.upperBound, to: t.endIndex) > 12 { t.removeSubrange(r) }
        t = t.replacingOccurrences(of: #"\b(um+|uh+),?\s*"#, with: "", options: [.regularExpression, .caseInsensitive])
        t = t.replacingOccurrences(of: #" {2,}"#, with: " ", options: .regularExpression)
        return capitalizeSentences(t)
    }

    /// Lines that read like tasks ("need to", "remember to", "by Friday", imperative verbs).
    static func actionItems(_ text: String) -> [String] {
        let pattern = #"\b(need(s)? to|have to|must|should|remember to|don'?t forget|todo|to-do|action item|follow up|follow-up|send|call|email|schedule|book|buy|order|fix|finish|review|prepare|submit|pay|by (monday|tuesday|wednesday|thursday|friday|saturday|sunday|tomorrow|next week|end of day|eod))\b"#
        return sentences(text).filter { $0.range(of: pattern, options: [.regularExpression, .caseInsensitive]) != nil }.map { $0.trimmingCharacters(in: CharacterSet(charactersIn: " .")) }
    }

    static func bullets(_ text: String) -> String { sentences(text).map { "• " + $0 }.joined(separator: "\n") }

    static func words(_ text: String) -> [String] {
        let tok = NLTokenizer(unit: .word); tok.string = text
        var out: [String] = []
        tok.enumerateTokens(in: text.startIndex..<text.endIndex) { r, _ in
            let w = text[r].lowercased(); if w.count > 3, !stop.contains(w) { out.append(w) }; return true }
        return out
    }
    private static let stop: Set<String> = ["this", "that", "with", "from", "have", "will", "your", "about", "there", "their", "they", "them", "then", "than", "what", "when", "which", "would", "could", "should", "been", "were", "into", "also", "just", "like", "more", "some", "very", "over", "only", "such", "here", "these", "those", "because", "while", "where", "after", "before"]

    struct Stats { let words: Int; let characters: Int; let sentences: Int; let readingSeconds: Int; let grade: Double }
    static func stats(_ text: String) -> Stats {
        let w = text.split { $0.isWhitespace || $0.isNewline }.count
        let s = max(1, sentences(text).count)
        let syll = text.split { !$0.isLetter }.reduce(0) { $0 + syllables(String($1)) }
        let grade = w > 0 ? 0.39 * Double(w) / Double(s) + 11.8 * Double(syll) / Double(w) - 15.59 : 0   // Flesch–Kincaid
        return Stats(words: w, characters: text.count, sentences: s, readingSeconds: Int(Double(w) / 230 * 60), grade: max(0, grade))
    }
    static func syllables(_ word: String) -> Int {
        let w = word.lowercased(); guard w.count > 2 else { return 1 }
        var count = 0, prevVowel = false
        for ch in w { let v = "aeiouy".contains(ch); if v && !prevVowel { count += 1 }; prevVowel = v }
        if w.hasSuffix("e"), !w.hasSuffix("le"), count > 1 { count -= 1 }
        return max(1, count)
    }
}

import Foundation

/// The one place a text becomes a short summary. 1 Dec: a recording of 2,090 words came back as "Right. Right? Um, you
/// know." Now every route goes through the same steps: take the filler out first (MeetingDigest.clean), then ask the
/// on-device model (long text is cut into parts and the parts' points merged), and when the model isn't there or gives
/// nothing usable, use the built-in picker, which only chooses full sentences about the subject.
enum SummaryEngine {
    static func summarize(_ text: String, sentences count: Int) async -> [String] {
        // 22 Dec: a book's worth of text took a minute, and with Apple Intelligence it would have been read in 200 rounds. Each
        // stretch is boiled down to its main sentences first, so every part of it still counts and the wait stays short.
        let text = text.utf8.count > 120_000 ? MeetingDigest.chunks(text, words: 4_000).map { TextTools.summarize($0, sentences: 5).joined(separator: " ") }.joined(separator: "\n") : text
        let cleaned = MeetingDigest.clean(text)
        let base = cleaned.split { $0.isWhitespace }.count >= 12 ? cleaned : text
        if AIEngine.isAvailable, base.split(whereSeparator: { $0.isWhitespace }).count >= 60,
           let s = await onDevice(base, count: count), !s.isEmpty { return s }
        return TextTools.summarize(base, sentences: count)
    }

    static func onDevice(_ text: String, count: Int) async -> [String]? {
        let rules = "Write plain sentences about the subject. Never include filler, greetings or 'um'. No bullets, numbering or preamble."
        var parts = MeetingDigest.chunks(text, words: 850)
        // Long talk: boil each part down first, then summarise the boiled-down parts together.
        if parts.count > 1 {
            var notes: [String] = []
            for p in parts {
                if let o = try? await AIEngine.run(instructions: "Summarise this part of a longer recording in 3 sentences. " + rules, prompt: p, timeout: 50) { notes.append(o) }
            }
            guard !notes.isEmpty else { return nil }
            parts = [notes.joined(separator: " ")]
        }
        guard let out = try? await AIEngine.run(instructions: "Summarise this in exactly \(count) sentence\(count == 1 ? "" : "s"). " + rules, prompt: parts[0], timeout: 50) else { return nil }
        return clean(out, count: count)
    }

    /// Splits the model's answer into sentences, drops bullets and empty lines, and keeps at most `count` real ones.
    static func clean(_ out: String, count: Int) -> [String] {
        let lines = out.components(separatedBy: .newlines).map { $0.trimmingCharacters(in: CharacterSet(charactersIn: " *-•\t0123456789.)")) }.filter { !$0.isEmpty }
        var sents: [String] = []
        for line in lines { for piece in TextTools.sentences(line) where piece.split(separator: " ").count >= 4 { sents.append(piece) } }
        return Array(sents[0..<min(count, sents.count)])
    }
}

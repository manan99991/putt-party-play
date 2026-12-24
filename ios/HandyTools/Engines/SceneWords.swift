import Foundation
import NaturalLanguage

/// A scene in the person's own words, looked at before anything is drawn.
enum SceneWords {
    static let most = 120
    static func clean(_ s: String) -> String { s.split(whereSeparator: \.isWhitespace).joined(separator: " ").trimmingCharacters(in: CharacterSet(charactersIn: ".,;:!?…\"'")) }

    /// Why it can't be drawn as it is, with a way on; nil when it can. The picture is of the person in the photo, so nobody else is named.
    /// Apple's language reader may stop for good while it fetches its word lists (24 Dec, on the simulator), so it works beside the page and gets
    /// 3 seconds; without an answer the words are let through, and Apple's own window has its rules.
    static func problem(_ s: String, reader: @escaping @Sendable (String) -> [String] = { SceneWords.names($0) }) async -> String? {
        let t = clean(s)
        guard t.filter(\.isLetter).count >= 3 else { return "Say what they're doing and where, like: riding a horse on a beach." }
        let found = await Deadline.run(3) {
            // waits: 3 seconds, above. On a thread of its own: a stuck one must not take one of Swift's few.
            await withCheckedContinuation { (c: CheckedContinuation<[String], Never>) in Thread.detachNewThread { c.resume(returning: reader(t)) } }
        } ?? []
        return found.isEmpty ? nil : "Real people can't be drawn by name. Say what they look like or do instead."
    }
    /// Full names of people. A first name by itself can be a place or a thing, so it is let through.
    static func names(_ t: String) -> [String] {
        let g = NLTagger(tagSchemes: [.nameType]); g.string = t; var out: [String] = []
        g.enumerateTags(in: t.startIndex..<t.endIndex, unit: .word, scheme: .nameType, options: [.omitPunctuation, .omitWhitespace, .joinNames]) { tag, r in
            if tag == .personalName, t[r].contains(" ") { out.append(String(t[r])) }; return true
        }
        return out
    }
}

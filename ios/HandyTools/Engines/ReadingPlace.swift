import Foundation

/// The last long text being read aloud and how far it got, on this phone only, so it goes on where it stopped.
struct ReadingPlace: Codable, Equatable {
    var text: String, sentence: Int, of: Int, date: Date
    /// Worth coming back to: begun, not finished, and more than a minute long.
    var worth: Bool { sentence > 0 && sentence + 1 < of && of >= 8 }
    var share: Int { of > 0 ? Int((Double(sentence) / Double(of) * 100).rounded()) : 0 }
    var opening: String { String(text.trimmingCharacters(in: .whitespacesAndNewlines).split(whereSeparator: \.isNewline).first?.prefix(60) ?? "") }

    static var file: URL { FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("reading-place.json") }
    static func load(_ u: URL = file) -> ReadingPlace? { (try? Data(contentsOf: u)).flatMap { try? JSONDecoder().decode(ReadingPlace.self, from: $0) }.flatMap { $0.worth ? $0 : nil } }
    static func save(_ p: ReadingPlace, _ u: URL = file) {
        try? FileManager.default.createDirectory(at: u.deletingLastPathComponent(), withIntermediateDirectories: true)
        guard p.worth else { if load(u)?.text == p.text { try? FileManager.default.removeItem(at: u) }; return }   // finished: nothing to go on with
        if let d = try? JSONEncoder().encode(p) { try? d.write(to: u, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }
    static func forget(_ u: URL = file) { try? FileManager.default.removeItem(at: u) }
}

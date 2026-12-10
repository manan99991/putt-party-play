import Foundation
#if canImport(FoundationModels)
import FoundationModels
#endif

/// What dishes are usually made with (10 Dec audit). The menu's own words only name some ingredients — "Pad Thai"
/// says nothing about peanuts, egg or fish sauce. On a phone with Apple Intelligence the on-device model adds what the
/// dish is usually cooked with, so a person avoiding nuts is told to ask. It never makes a dish "safe": it can only
/// raise a question (MenuReader.verdict).
enum MenuAI {
    /// Parses the model's "3: peanuts, egg, fish" lines into flags per dish number.
    static func parse(_ reply: String, count: Int) -> [Int: Set<MenuReader.Flag>] {
        var out: [Int: Set<MenuReader.Flag>] = [:]
        let words: [(String, MenuReader.Flag)] = [("pork", .pork), ("bacon", .pork), ("ham", .pork), ("lard", .pork), ("beef", .beef),
            ("chicken", .chicken), ("fish", .fish), ("anchov", .fish), ("shrimp", .shellfish), ("prawn", .shellfish), ("crab", .shellfish),
            ("lobster", .shellfish), ("shellfish", .shellfish), ("oyster", .shellfish), ("clam", .shellfish), ("mussel", .shellfish),
            ("milk", .dairy), ("cheese", .dairy), ("butter", .dairy), ("cream", .dairy), ("dairy", .dairy), ("yogurt", .dairy), ("ghee", .dairy),
            ("egg", .egg), ("peanut", .nuts), ("nut", .nuts), ("almond", .nuts), ("cashew", .nuts), ("walnut", .nuts), ("pistachio", .nuts),
            ("wheat", .gluten), ("gluten", .gluten), ("flour", .gluten), ("soy sauce", .gluten), ("bread", .gluten), ("noodle", .gluten),
            ("lamb", .meat), ("meat", .meat), ("duck", .meat), ("goat", .meat), ("chili", .spicy), ("chilli", .spicy), ("spicy", .spicy)]
        for line in reply.split(whereSeparator: \.isNewline) {
            let parts = line.split(separator: ":", maxSplits: 1)
            guard parts.count == 2, let n = Int(parts[0].filter(\.isNumber)), n >= 1, n <= count else { continue }
            let low = parts[1].lowercased()
            if low.contains("none") && low.count < 12 { continue }
            var f = Set<MenuReader.Flag>()
            for (w, flag) in words where low.contains(w) { f.insert(flag) }
            if f.contains(.chicken) || f.contains(.beef) || f.contains(.pork) { f.insert(.meat) }
            if !f.isEmpty { out[n] = f }
        }
        return out
    }

    /// Dish names → what they're usually made with, 25 at a time.
    static func usual(_ names: [String]) async -> [Int: Set<MenuReader.Flag>] {
        guard AIEngine.isAvailable, !names.isEmpty else { return [:] }
        var all: [Int: Set<MenuReader.Flag>] = [:]
        for start in stride(from: 0, to: names.count, by: 25) {
            let part = Array(names[start..<min(start + 25, names.count)])
            let list = part.enumerated().map { "\($0.offset + 1). \($0.element)" }.joined(separator: "\n")
            guard let reply = try? await AIEngine.run(instructions: """
            For each numbered restaurant dish, list the ingredients it is usually made with that matter for diets and \
            allergies: pork, beef, chicken, other meat, fish or fish sauce, shellfish, milk or cheese or butter, egg, \
            peanuts or tree nuts, wheat or gluten, chilli. One line per dish as "number: ingredients", or "number: none" \
            if you don't know the dish. No other text.
            """, prompt: list, timeout: 25) else { continue }
            for (n, f) in parse(reply, count: part.count) { all[start + n - 1] = f }
        }
        return all
    }
}

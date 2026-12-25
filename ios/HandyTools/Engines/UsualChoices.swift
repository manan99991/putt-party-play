import Foundation

/// What this person usually picks for a step (always PNG, always under 1 MB, always French), so a step they add starts there.
/// Learned from the tools they save, kept on this phone only, and forgotten with one tap on the step that used it.
/// Only choices from a list are kept. Words, names, numbers to call and passwords never are.
enum UsualChoices {
    static let choices: Set<String> = ["mb", "format", "country", "size", "pagesize", "to", "lang", "style", "voice", "speed", "side", "secs", "sentences", "turn", "platform", "theme", "emoji", "shape", "searchable", "flatten"]
    private static let key = "builder.usual.v1", remembered = 5

    /// The last few picks for each step and choice, newest last.
    private typealias Picks = [String: [String]]
    private static func load(_ store: UserDefaults) -> Picks { (store.dictionary(forKey: key) as? Picks) ?? [:] }

    /// Called when the person saves a tool. A tool saved again unchanged says nothing new, so only its new or changed steps count.
    static func note(_ chain: Chain, before: Chain? = nil, store: UserDefaults = .standard) {
        var picks = load(store)
        for step in chain.steps where before?.steps.contains(step) != true {
            for (k, v) in step.settings where choices.contains(k) && !v.isEmpty && v.count <= 24 {
                picks[step.block.rawValue + "." + k] = Array(((picks[step.block.rawValue + "." + k] ?? []) + [v]).suffix(remembered))
            }
        }
        store.set(picks, forKey: key)
    }

    /// The step's usual starting point: `standard`, with every choice this person has made the same way at least twice lately.
    static func start(_ block: Block, standard: [String: String], store: UserDefaults = .standard) -> [String: String] {
        let picks = load(store)
        var out = standard
        for k in choices {
            guard let last = picks[block.rawValue + "." + k] else { continue }
            let counts = Dictionary(grouping: last, by: { $0 }).mapValues(\.count)
            guard let top = counts.values.max(), top >= 2, let v = last.last(where: { counts[$0] == top }) else { continue }
            out[k] = v
        }
        return out
    }

    /// True when a step stands at the person's usual choice and that isn't where it would start for everyone.
    static func isUsual(_ step: ChainStep, standard: [String: String], store: UserDefaults = .standard) -> Bool {
        let usual = start(step.block, standard: standard, store: store)
        return usual != standard && step.settings == usual
    }

    static func forget(store: UserDefaults = .standard) { store.removeObject(forKey: key) }
}

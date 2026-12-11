import Foundation

/// The structuring thinking tools that need no language model, so they deliver the same on every phone
/// (iOS and Android alike, where there is no on-device LLM): Clear My Head and My Day. Both turn a
/// brain-dump into clean, deduped tasks, each already routed to its apps (via `ThinkingActions`) and given
/// a concrete due time where it has one. Pure and deterministic; the Android twin (`ThinkingEngine.kt`)
/// uses the same rules. The language-model tools (Untangle, Crossroads, Plain, Reword, Prep) sit behind a
/// separate engine with the on-device model on iOS and a lighter fallback on Android.
enum ThinkingEngine {
    /// One task pulled from a dump: its words, the apps it flows into, and when it's due (if ever).
    struct Task: Equatable {
        let text: String
        let actions: ThinkingActions.Plan
        let due: Date?
    }

    /// Split a brain-dump into candidate task lines — by line, comma and semicolon, and also the way people actually
    /// type (10 Dec): sentences ("taxes. renew passport. return the package"), "but" / "then" / "also", and "and"
    /// when a new job starts after it ("get groceries and reply to Sarah's email and pay the bill" is three; "milk and
    /// eggs" stays one). Leading "I need to / should / have to" is dropped, and pure filler ("so much to do") goes.
    static func split(_ dump: String) -> [String] {
        var pieces = dump.replacingOccurrences(of: "’", with: "'")
            .split(whereSeparator: { $0 == "\n" || $0 == "\r" })
            .flatMap { $0.split(whereSeparator: { $0 == "," || $0 == ";" }) }
            .map(String.init)
        // Sentences: a full stop, ! or ? followed by a space (not "3.5", not "Dr. Lee").
        pieces = pieces.flatMap { p -> [String] in
            let marked = p.replacingOccurrences(of: #"(?<!\b(?:dr|mr|mrs|ms|st|vs|etc|e\.g|i\.e|no|jr|sr|a\.m|p\.m))([.!?])\s+(?=\S)"#, with: "$1\u{1F}", options: [.regularExpression, .caseInsensitive])
            return marked.components(separatedBy: "\u{1F}")
        }
        // "but", "then", "and then", "also", "plus" start a new piece.
        pieces = pieces.flatMap { $0.replacingOccurrences(of: #"\s+(?:but|and then|then|also|plus)\s+"#, with: "\u{1F}", options: [.regularExpression, .caseInsensitive]).components(separatedBy: "\u{1F}") }
        // "and" only when a new job follows it.
        let verbs = "pay|reply|respond|call|ring|phone|text|email|e-mail|message|book|clean|finish|send|go|get|pick|take|make|do|fix|return|renew|write|check|schedule|wash|walk|cook|order|cancel|file|submit|buy|drop|post|mail|tidy|vacuum|water|feed|study|read|prepare|prep|print|sign|update|start|sort|change|charge|collect|visit|meet|see|plan|organi[sz]e|answer|follow"
        pieces = pieces.flatMap { $0.replacingOccurrences(of: #"\s+and\s+(?=(?:also\s+)?(?:"# + verbs + #")\b)"#, with: "\u{1F}", options: [.regularExpression, .caseInsensitive]).components(separatedBy: "\u{1F}") }
        return pieces.map { p -> String in
            var t = p.trimmingCharacters(in: .whitespaces).trimmingCharacters(in: CharacterSet(charactersIn: ".!?"))
            t = t.replacingOccurrences(of: #"^(?:and\s+|so\s+|oh\s+and\s+)?(?:i\s+)?(?:still\s+|really\s+|also\s+)?(?:need to|needs to|have to|has to|gotta|got to|should|must|want to|wanna|ought to|remember to|don't forget to|dont forget to|i'll|i will)\s+"#, with: "", options: [.regularExpression, .caseInsensitive])
            return t.trimmingCharacters(in: .whitespaces)
        }
        .filter { !$0.isEmpty && !isFiller($0) }
    }

    /// "so much to do", "where do I start", "ugh" — words about the list, not a job on it.
    static func isFiller(_ s: String) -> Bool {
        let l = s.lowercased().trimmingCharacters(in: .whitespaces)
        return l.range(of: #"^(?:ugh+|argh+|ok(?:ay)?|so|hmm+|help|lol|idk|(?:there's\s+|i\s+have\s+|got\s+)?(?:so much|too much|a lot|lots|loads|tons)(?:\s+(?:of\s+stuff|of\s+things))?(?:\s+to\s+do|\s+on\s+my\s+plate)?|where (?:do|should) i (?:even )?start|(?:my )?to ?do(?: list)?(?: today)?|today|things to do)$"#, options: .regularExpression) != nil
    }

    /// Dump → unique enriched tasks (case-insensitive dedupe, first kept), in the order dumped.
    static func tasks(from dump: String, now: Date = Date(), calendar: Calendar = .current) -> [Task] {
        var seen = Set<String>()
        var out: [Task] = []
        for line in split(dump) where seen.insert(line.lowercased()).inserted {
            out.append(Task(text: line,
                            actions: ThinkingActions.plan(for: line),
                            due: ThinkingActions.dueDate(from: line, now: now, calendar: calendar)))
        }
        return out
    }

    /// Clear My Head: the tasks, deduped, in the order they came out.
    static func clearMyHead(_ dump: String, now: Date = Date(), calendar: Calendar = .current) -> [Task] {
        tasks(from: dump, now: now, calendar: calendar)
    }

    /// My Day: the same tasks laid out by time — the ones with a due time in order, then the rest.
    static func myDay(_ dump: String, now: Date = Date(), calendar: Calendar = .current) -> [Task] {
        let all = tasks(from: dump, now: now, calendar: calendar)
        let timed = all.filter { $0.due != nil }.sorted { $0.due! < $1.due! }
        return timed + all.filter { $0.due == nil }
    }

    /// How loudly a task wants attention — the adaptive behaviour the thinking tools were asked for: a real
    /// deadline is flagged plainly, a soft-but-actionable task earns a gentle nudge, and a trivial or vague
    /// line stays quiet so the list never nags. Pure and deterministic; the Android twin uses the same rules.
    enum Urgency: String { case deadline, nudge, quiet }

    /// A short, everyday set of action verbs — a line that has one and some substance is worth a nudge even
    /// without a date; a bare fragment ("milk", "that thing") stays quiet.
    static let actionVerbs: Set<String> = [
        "email", "send", "pay", "book", "buy", "get", "pick", "finish", "fix", "write", "reply", "submit",
        "renew", "cancel", "schedule", "order", "return", "print", "sign", "review", "ask", "check", "clean",
        "update", "plan", "prepare", "file", "draft", "confirm", "call", "text", "message", "follow",
    ]

    /// Classify one task: dated → deadline; a place/call or a real action verb with substance → nudge; else quiet.
    static func urgency(for task: Task) -> Urgency {
        if task.due != nil { return .deadline }
        if task.actions.isCall || task.actions.place != nil { return .nudge }
        let words = task.text.split(whereSeparator: { !$0.isLetter }).map { $0.lowercased() }
        if words.contains(where: { actionVerbs.contains($0) }) { return .nudge }
        return .quiet
    }
}

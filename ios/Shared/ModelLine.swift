import Foundation

/// One question to Apple's language model at a time, app-wide (26 Dec: Meeting Notes crashed twice on 1.2.71/1.2.72 with
/// SIGNAL 5 thrown from inside FoundationModels).
///
/// Apple's framework stops the app (an assertion, not an error) when a session is asked while it is still answering.
/// Tenzy had three ways to get there: a timed-out question was "abandoned" but kept running inside the model while the
/// next one started; Stop cancelled a question mid-answer and the next part started at once; and Think kept one session
/// for a whole conversation, so a follow-up could land on a session still busy with the question that timed out.
///
/// The rule now: every model call goes through `ModelLine.shared.ask`. It runs one call at a time; a call whose time is up
/// hands the caller nil at once (the caller uses its built-in way) but keeps the line until the model really finishes,
/// so nothing new is started on top of it. The work is never cancelled from here: a cancelled answer is not a finished one.
final class ModelLine: @unchecked Sendable {
    static let shared = ModelLine()

    /// If a model call never returns at all, the line is freed after this long so the app's AI isn't off for good.
    /// The stuck call keeps its own session; nothing else ever touches that session.
    let stuckAfter: Double
    init(stuckAfter: Double = 180) { self.stuckAfter = stuckAfter }

    private let lock = NSLock()
    private var holder: UUID?
    private var since = Date.distantPast
    private var givenUp = false
    private(set) var started = 0, overlaps = 0, peak = 0
    private var running = 0

    /// True while a model call holds the line.
    var isBusy: Bool { lock.lock(); defer { lock.unlock() }; return holder != nil }

    private func take() -> UUID? {
        lock.lock(); defer { lock.unlock() }
        if let _ = holder, Date().timeIntervalSince(since) < stuckAfter { return nil }
        let id = UUID(); holder = id; since = Date(); givenUp = false; return id
    }
    private func release(_ id: UUID) { lock.lock(); if holder == id { holder = nil; givenUp = false }; lock.unlock() }
    private func giveUp(_ id: UUID) { lock.lock(); if holder == id { givenUp = true }; lock.unlock() }
    /// The one holding the line already ran past its own time: whoever comes next doesn't queue behind it, it uses its built-in way.
    private var stuck: Bool { lock.lock(); defer { lock.unlock() }; return holder != nil && givenUp }
    private func enter() { lock.lock(); running += 1; started += 1; if running > 1 { overlaps += 1 }; peak = max(peak, running); lock.unlock() }
    private func leave() { lock.lock(); running -= 1; lock.unlock() }

    /// `work`'s answer, or nil when the line stayed busy for `wait` seconds, the answer took longer than `seconds`, or the
    /// caller was stopped. Never two at once.
    func ask<T: Sendable>(wait: Double = 15, seconds: Double, _ work: @escaping @Sendable () async -> T?) async -> T? {
        var id = take()
        let until = Date().addingTimeInterval(wait)
        while id == nil {
            if Task.isCancelled || Date() >= until || stuck { return nil }
            try? await Task.sleep(nanoseconds: 50_000_000)
            id = take()
        }
        guard let mine = id else { return nil }
        if Task.isCancelled { release(mine); return nil }
        let box = Reply<T>()
        let timer = DispatchSource.makeTimerSource(queue: .global(qos: .userInitiated))
        defer { timer.cancel() }
        return await withTaskCancellationHandler {
            // waits: ModelLine's own timer and the caller's Stop both answer it; the model is never waited for
            await withCheckedContinuation { (c: CheckedContinuation<T?, Never>) in
                box.set { c.resume(returning: $0) }
                // Detached and never cancelled: the line is let go only when the model has really finished.
                Task.detached { [self] in
                    enter()
                    let r = await work()
                    leave(); release(mine)
                    box.give(r)
                }
                timer.schedule(deadline: .now() + max(0.2, seconds))
                timer.setEventHandler { [self] in giveUp(mine); box.give(nil) }
                timer.resume()
            }
        } onCancel: { [self] in giveUp(mine); box.give(nil) }
    }

    private final class Reply<T>: @unchecked Sendable {
        private let lock = NSLock(); private var done = false, early = false; private var earlyValue: T?
        private var to: ((T?) -> Void)?
        func set(_ f: @escaping (T?) -> Void) {
            lock.lock()
            if early { done = true; let v = earlyValue; lock.unlock(); f(v); return }
            to = f; lock.unlock()
        }
        func give(_ v: T?) {
            lock.lock()
            if done { lock.unlock(); return }
            guard let f = to else { if !early { early = true; earlyValue = v }; lock.unlock(); return }
            done = true; to = nil; lock.unlock(); f(v)
        }
    }
}

/// Fitting words to the model's memory (its context window: about 4,096 tokens on the phone). A token is roughly
/// 3-4 letters of English and about one character of Chinese or Japanese, so counting by characters is the safe side.
enum ModelFit {
    /// Rough token count, on the high side.
    static func tokens(_ s: String) -> Int {
        var n = 0.0
        for u in s.unicodeScalars {
            if u.value > 0x2E80 { n += 1.0 } else { n += 0.3 }
        }
        return Int(n.rounded(.up))
    }
    /// Instructions plus prompt leave room for the answer.
    static func fits(instructions: String, prompt: String, window: Int = 4096, answer: Int = 900) -> Bool {
        tokens(instructions) + tokens(prompt) + answer <= window
    }

    /// Long text cut into pieces of at most `words` words and `tokens` tokens, at sentence ends where it can, inside a
    /// sentence when one sentence alone is too long (speech-to-text often gives one endless sentence, and Chinese or
    /// Japanese has no spaces at all).
    static func pieces(_ sentences: [String], words: Int = 850, tokens limit: Int = 1500) -> [String] {
        var out: [String] = [], cur: [String] = [], w = 0, t = 0
        func flush() { if !cur.isEmpty { out.append(cur.joined(separator: " ")); cur = []; w = 0; t = 0 } }
        for s in sentences.flatMap({ split($0, words: words, tokens: limit) }) {
            let sw = s.split(separator: " ").count, st = tokens(s)
            if (w + sw > words || t + st > limit), !cur.isEmpty { flush() }
            cur.append(s); w += sw; t += st
        }
        flush()
        return out
    }

    /// One sentence that is too long on its own, cut by words, then by characters.
    static func split(_ s: String, words: Int, tokens limit: Int) -> [String] {
        if s.split(separator: " ").count <= words, tokens(s) <= limit { return [s] }
        var out: [String] = [], cur = "", t = 0, w = 0
        for word in s.split(separator: " ", omittingEmptySubsequences: true).map(String.init) {
            let wt = tokens(word)
            if wt > limit {
                if !cur.isEmpty { out.append(cur); cur = ""; t = 0; w = 0 }
                // A run with no spaces: cut by characters.
                var piece = "", pt = 0
                for ch in word {
                    let ct = tokens(String(ch))
                    if pt + ct > limit, !piece.isEmpty { out.append(piece); piece = ""; pt = 0 }
                    piece.append(ch); pt += ct
                }
                if !piece.isEmpty { cur = piece; t = pt; w = 1 }
                continue
            }
            if (t + wt > limit || w + 1 > words), !cur.isEmpty { out.append(cur); cur = ""; t = 0; w = 0 }
            cur += cur.isEmpty ? word : " " + word; t += wt + (cur.count > word.count ? 1 : 0); w += 1
        }
        if !cur.isEmpty { out.append(cur) }
        return out
    }
}

import Foundation

/// A regular expression, made once and kept: the planner's rules ask the same few hundred questions of every sentence.
final class Rx: @unchecked Sendable {
    struct Hit {
        let range: Range<String.Index>
        fileprivate let groups: [String?]
        /// What a bracket caught; empty when it caught nothing.
        subscript(_ i: Int) -> String { i < groups.count ? groups[i] ?? "" : "" }
        var value: String { self[0] }
    }
    private let re: NSRegularExpression?
    let pattern: String
    /// How many brackets catch something.
    var groups: Int { re?.numberOfCaptureGroups ?? 0 }
    private static let lock = NSLock()
    nonisolated(unsafe) private static var kept: [String: Rx] = [:]

    static func of(_ p: String) -> Rx {
        lock.lock(); defer { lock.unlock() }
        if let r = kept[p] { return r }
        let r = Rx(p); kept[p] = r; return r
    }
    /// A pattern that can't be read never matches; the tests go through every one of them.
    static func readable(_ p: String) -> Bool { (try? NSRegularExpression(pattern: p)) != nil }
    private init(_ p: String) {
        pattern = p
        re = try? NSRegularExpression(pattern: p)
        assert(re != nil, "a rule that can't be read: \(p.prefix(120))")
    }

    func hit(_ s: String) -> Bool { re?.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil }
    func find(_ s: String) -> Hit? { re?.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)).flatMap { Self.made($0, s) } }
    func all(_ s: String) -> [Hit] { re?.matches(in: s, range: NSRange(s.startIndex..., in: s)).compactMap { Self.made($0, s) } ?? [] }
    /// The whole text is one match.
    func whole(_ s: String) -> Bool { all(s).contains { $0.range == s.startIndex..<s.endIndex } }
    /// `with` may name what a bracket caught: $1.
    func replace(_ s: String, _ with: String) -> String { re?.stringByReplacingMatches(in: s, range: NSRange(s.startIndex..., in: s), withTemplate: with) ?? s }
    func replace(_ s: String, by make: (Hit) -> String) -> String {
        var out = "", from = s.startIndex
        for h in all(s) { out += s[from..<h.range.lowerBound] + make(h); from = h.range.upperBound }
        return out + s[from...]
    }
    func split(_ s: String) -> [String] {
        var out: [String] = [], from = s.startIndex
        for h in all(s) where !h.range.isEmpty { out.append(String(s[from..<h.range.lowerBound])); from = h.range.upperBound }
        return out + [String(s[from...])]
    }
    private static func made(_ m: NSTextCheckingResult, _ s: String) -> Hit? {
        guard let r = Range(m.range, in: s) else { return nil }
        return Hit(range: r, groups: (0..<m.numberOfRanges).map { Range(m.range(at: $0), in: s).map { String(s[$0]) } })
    }
}

import Foundation

/// The known sentences for "Describe it" (sets 1 to 9, all made up) and what each should become, so the rules, the phone's own model and Apple's private cloud
/// can be laid side by side: by the tests on the build Mac, and in TestFlight on a real iPhone, where the bigger models are.
enum DescribeCheck {
    /// Set, sentence, answer.
    static let sentences: [[String]] = Bundle.main.url(forResource: "describe-key", withExtension: "txt").flatMap { try? String(contentsOf: $0, encoding: .utf8) }?.split(separator: "\n").map { $0.components(separatedBy: "\t") } ?? []
    static func shown(test: Bool = AppEnv.isTestBuild) -> Bool { test }
    struct Score: Identifiable, Equatable { let who: String; var right: Int, of: Int, english: Int, seconds: Double; var id: String { who } }
    static func table(_ s: [Score]) -> String {
        s.map { $0.of == 0 ? "\($0.who): not there" : "\($0.who): \($0.right) of \($0.of) right (English \($0.english)), \(String(format: "%.1f", $0.seconds)) s each" }.joined(separator: "\n")
    }

    enum Verdict { case right, asks, wrong(String) }
    static func ours(_ r: String) -> String { ToolRoutes.id(r) ?? r }
    private static let carried: Set<Block> = [.readText, .pdfText, .speechText, .videoAudio, .pageText, .stripLocation, .pdfPages]

    static func judge(_ said: Describe.Said, _ key: String) -> Verdict {
        var why = ""
        for one in key.components(separatedBy: " || ") {
            var k = one, vals: [(String, String)] = []
            if let r = k.range(of: ";") { vals = k[r.upperBound...].components(separatedBy: ";").compactMap { let p = $0.split(separator: "=", maxSplits: 1).map(String.init); return p.count == 2 ? (p[0], p[1]) : nil }; k = String(k[..<r.lowerBound]) }
            if k.hasSuffix("?") { k.removeLast() }; let missing = k.hasSuffix("!"); if missing { k.removeLast() }
            let parts = k.components(separatedBy: "|"), end = parts.count > 1 ? parts[1] : nil
            switch said {
            case .ask: return .asks
            case .none(_, let near, _):
                if k == "CANNOT" { return .right }; if k.hasPrefix("@"), near.contains(ours(String(k.dropFirst()))) { return .right }; why = "nothing"
            case .own(let id, let not, _, _):
                if k.hasPrefix("@"), ours(String(k.dropFirst())) == id || String(k.dropFirst()) == id { return .right }; if k == "CANNOT", !not.isEmpty { return .right }; why = "opens \(id)"
            case .plan(let p):
                let b = p.chain.steps.map(\.block); why = Describe.lines(p.chain).map(\.text).joined(separator: ", ") + (p.not.isEmpty ? "" : " | not: " + p.not.joined(separator: "; "))
                if k == "CANNOT" { if !p.not.isEmpty { return .right }; continue }; if k.hasPrefix("@") { continue }
                let need = parts[0], gif = need.hasSuffix("+gif"), names = (gif ? String(need.dropLast(4)) : need).split(separator: ",").map { $0.split(separator: "/").map(String.init) }
                let all = names.allSatisfy { x in x.contains { n in b.contains { $0.rawValue == n } } }, more = b.filter { x in !carried.contains(x) && !names.contains { $0.contains(x.rawValue) } }
                let set = vals.allSatisfy { key, v in p.chain.steps.contains { st in let has = st.settings[key] ?? ""; return has == v || Double(has) != nil && Double(has) == Double(v) } }
                if all, more.isEmpty, set, !gif || p.chain.gif == true || b.contains(.videoGif), end == nil || p.chain.finish?.kind.rawValue == end || end == "whatsapp", !missing || !p.not.isEmpty { return .right }
            }
        }
        return .wrong(why)
    }
}

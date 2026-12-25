import Foundation

// One safety rule in front of BOTH today's rules and the reader (same as reader/safety/guard.py).
enum SafetyGate {
    static let neg = try! NSRegularExpression(pattern: #"(?:\b(?:don'?t|do not|dont|not|never|no|without|keep|leave|stay\w*|stop|skip|as it is|included|se queda\w*|nicht|kein\w*|ohne|lass\w*|behalt\w*|bleib\w*|nichts|sin|nunca|d[eé]ja\w*|d[eé]j[ae]lo\w*|se vean|toda la duraci[oó]n|tutta la durata|dura[cç][aã]o toda|poora|rakh\w*|tout le texte|tutto il testo|si devono vedere|doit voir|aparecer|dikhn\w*|sichtbar|visible|visibili|entero|entier|intero|inteiro|mant[eé]n\w*|ne|pas|sans|jamais|laisse\w*|garde\w*|non|senza|mai|niente|lascia\w*|tieni|não|nao|sem|deixa\w*|mant[eé]m|mat|bina|rehne|nahi|nahin|as is|tel quel)\b|मत|नहीं|बिना|रहने|रखो|ないで|せず|なし|いらない|残|そのまま|不要|别|不用|保留|留着|无需|没有|全文|見えるように|看到|じゃなくて|रखो)"#, options: [.caseInsensitive, .useUnicodeWordBoundaries])
    static let cj = try! NSRegularExpression(pattern: #"^[\u0900-\u097f\u3040-\u30ff\u4e00-\u9fff]"#)
    static let word = try! NSRegularExpression(pattern: #"[\p{L}\p{M}\p{N}_']+"#)
    static let stop: Set<String> = ["a","an","as","das","de","den","der","die","ein","eine","el","en","es","esto","il","isso","it","la","le","les","lo","me","my","o","os","que","se","that","the","this","to","un","una","ça"]
    static var own: [String: Set<String>] = [:]

    static func load(_ text: String) {
        var o: [String: Set<String>] = [:]
        for l in text.split(separator: "\n") {
            let p = l.split(separator: "\t", maxSplits: 1)
            if p.count == 2 { o[String(p[0]), default: []].insert(String(p[1])) }
        }
        own = o
    }

    static func key(_ t: NSString, _ r: NSRange) -> String {
        let g = t.substring(with: r)
        if cj.firstMatch(in: g, range: NSRange(location: 0, length: (g as NSString).length)) != nil {
            let s = max(0, r.location - 1); return t.substring(with: NSRange(location: s, length: r.location + r.length - s))
        }
        var k = [g]; let rest = NSRange(location: r.location + r.length, length: t.length - r.location - r.length)
        for m in word.matches(in: t as String, range: rest).prefix(3) {
            let x = t.substring(with: m.range); k.append(x); if !stop.contains(x) { break }
        }
        return k.joined(separator: " ")
    }

    /// true = do not act, ask one question instead.
    static func shouldAsk(_ text: String, _ steps: [String]) -> Bool {
        let t = text.lowercased().split(whereSeparator: { $0.isWhitespace }).joined(separator: " ") as NSString
        let st = steps.filter { !$0.isEmpty && $0 != "none" }
        if st.isEmpty { return false }
        let ms = neg.matches(in: t as String, range: NSRange(location: 0, length: t.length))
        if ms.isEmpty { return false }
        let mine = st.flatMap { own[$0] ?? [] }
        return !ms.allSatisfy { m in let k = key(t, m.range); return mine.contains { k.hasPrefix($0) } }
    }
}

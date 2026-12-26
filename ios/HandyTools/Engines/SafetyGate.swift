// From tenzy-safety-next 539abd1f6 (reader/phone/SafetyGate.swift), unchanged apart from this line: change both copies together.
import Foundation

// One safety rule in front of BOTH today's rules and the reader (same as reader/safety/guard.py).
// Regexes use ICU default word edges (letters and marks of any script are word characters), the same as Kotlin (?U) and the Python rx(); not .useUnicodeWordBoundaries, which puts an edge between "whatsapp" and "で".
enum SafetyGate {
    static let neg = try! NSRegularExpression(pattern: #"(?:\b(?:don'?t|do not|dont|not|never|no|without|keep|leave|stay\w*|stop|skip|as it is|included|se queda\w*|nicht|kein\w*|ohne|lass\w*|lasci\w*|tener\w*|tenga\w*|didn'?t|did not|wouldn'?t|refrain\w*|hands off|forget about|hold off|spare|avoid\w*|inutile|inutil|not a fan|left alone|let (?:it|them|the \w+) be|keinesfalls|auf keinen fall|niemals|by no means|under no circumstances|de ninguna manera|en ning[uú]n caso|en aucun cas|in nessun caso|de jeito nenhum|de forma alguma|kabhi nahi|evit\w*|[ée]vit\w*|ni se te ocurra|ni se le ocurra|guai a|behalt\w*|bleib\w*|nichts|sin|nunca|d[eé]ja\w*|d[eé]j[ae]lo\w*|se vean|toda la duraci[oó]n|tutta la durata|dura[cç][aã]o toda|poora|rakh\w*|tout le texte|tutto il testo|si devono vedere|doit voir|aparecer|dikhn\w*|sichtbar|visible|visibili|entero|entier|intero|inteiro|mant[eé]n\w*|ne|pas|sans|jamais|laisse\w*|garde\w*|non|senza|mai|niente|lascia\w*|tieni|não|nao|sem|deixa\w*|mant[eé]m|mat|bina|rehne|nahi|nahin|as is|tel quel)\b|मत|नहीं|बिना|रहने|रखो|ないで|せず|なし|いらない|なくていい|なくても|なくて大丈夫|ないように|やめて|じゃなく|ではなく|変えず|まま|残|そのまま|不要|别|不用|保留|留着|无需|没有|全文|見えるように|看到|じゃなくて|रखो)"#, options: [.caseInsensitive])
    static let cj = try! NSRegularExpression(pattern: #"^[\u0900-\u097f\u3040-\u30ff\u4e00-\u9fff]"#)
    static let word = try! NSRegularExpression(pattern: #"[\p{L}\p{M}\p{N}_']+"#)
    static let stop: Set<String> = ["a","an","as","das","de","den","der","die","ein","eine","el","en","es","esto","il","isso","it","la","le","les","lo","me","my","o","os","que","se","that","the","this","to","un","una","ça"]
    static var own: [String: Set<String>] = [:]
    static var same: NSRegularExpression? = nil
    static var topics: [(String, Set<String>, NSRegularExpression)] = []
    static var extra: [(String, NSRegularExpression)] = []
    static var kinds: [(String, Set<String>, NSRegularExpression)] = []
    static let dev = try! NSRegularExpression(pattern: #"^[\u0900-\u097f]"#)
    static let hinglish = try! NSRegularExpression(pattern: #"^(?:mat\b|nahi|nahin|rehne|rakh|bina|rahe)"#)
    static let contrast = try! NSRegularExpression(pattern: #"^(?:じゃなく|ではなく)"#)
    static let bina = try! NSRegularExpression(pattern: #"^(?:bina|बिना)"#)
    static var ftTypes: NSRegularExpression? = nil, ftConvert: NSRegularExpression? = nil, ftKeep: NSRegularExpression? = nil, ftHold: NSRegularExpression? = nil
    static let ftSteps: Set<String> = ["convertImage"]
    static func norm(_ x0: String) -> String { let x = x0.hasSuffix("s") ? String(x0.dropLast()) : x0; return (x == "jpeg" || x == "jpg") ? "jpg" : (x == "tiff" ? "tif" : x) }
    /// a file-type change is planned, the words name one type but never ask for a different one
    static func keepType(_ t: NSString, _ st: [String]) -> Bool {
        guard let types = ftTypes, st.contains(where: { ftSteps.contains($0) }) else { return false }
        let ms = types.matches(in: t as String, range: NSRange(location: 0, length: t.length))
        let ty = Set(ms.map { norm(t.substring(with: $0.range)) })
        if ty.isEmpty || ty.count >= 2 { return false }
        for m in ms {
            let a = max(0, m.range.location - 30), z = min(t.length, m.range.location + m.range.length + 30)
            let w = t.substring(with: NSRange(location: a, length: z - a))
            if let k = ftKeep, k.firstMatch(in: w, range: NSRange(location: 0, length: (w as NSString).length)) != nil { return true }
            let c = clause(t, m.range, true)
            if let h = ftHold, h.firstMatch(in: c, range: NSRange(location: 0, length: (c as NSString).length)) != nil { return true }
        }
        if let c = ftConvert, c.firstMatch(in: t as String, range: NSRange(location: 0, length: t.length)) != nil { return false }
        return true
    }
    static let like = try! NSRegularExpression(pattern: #"\b(?:same|mismo|misma|m[eê]me|stesso|stessa|mesmo|mesma|gleich\w*)\s+\w+\s+(?:as|que|como|come|wie)\b"#)

    /// same.tsv "mainonly" line: a qualifier, number or second clause; then mainOnly is false.
    static var mainBlock: NSRegularExpression? = nil
    /// same.tsv "partial" / "scoped" lines: words limiting a step to a part or a condition, and the steps that pick a part themselves.
    static var partialRx: NSRegularExpression? = nil; static var scoped: Set<String> = []
    /// The words limit a step to a part or a condition and no planned step picks a part: ask (guard.py partial).
    static func partial(_ t: String, _ st: [String]) -> Bool { guard let p = partialRx, found(p, t) else { return false }; return !st.contains(where: scoped.contains) }
    /// same.tsv: "same<TAB>regex" and "topic<TAB>step|step<TAB>regex" lines.
    static func loadSame(_ text: String) {
        var t: [(String, Set<String>, NSRegularExpression)] = []; var e: [(String, NSRegularExpression)] = []; var kk: [(String, Set<String>, NSRegularExpression)] = []; var rm: [String: Set<String>] = [:]; var rv: [String: NSRegularExpression] = [:]
        for l in text.split(separator: "\n") {
            if l.hasPrefix("#") || l.trimmingCharacters(in: .whitespaces).isEmpty { continue }
            let f = l.split(separator: "\t", omittingEmptySubsequences: false).map(String.init)
            guard let rx = try? NSRegularExpression(pattern: f.last!) else { continue }
            if f[0] == "ftype:types" { ftTypes = rx } else if f[0] == "ftype:convert" { ftConvert = rx } else if f[0] == "ftype:keep" { ftKeep = rx } else if f[0] == "ftype:hold" { ftHold = rx } else if f[0] == "same" { same = rx } else if f[0] == "mainonly" { mainBlock = rx } else if f[0] == "partial" { partialRx = rx } else if f[0] == "scoped" { scoped = Set(f[1].split(separator: "|").map(String.init)) } else if f[0].hasPrefix("reverse:") && f.count == 2 { rv[String(f[0].dropFirst(8))] = rx; continue } else if f[0].hasPrefix("remove:") && f.count == 2 { rm[String(f[0].dropFirst(7))] = Set(f[1].split(separator: "|").map(String.init)); continue } else if f[0].hasPrefix("kind:") && f.count == 3 { kk.append((String(f[0].dropFirst(5)), Set(f[1].split(separator: "|").map(String.init)), rx)) } else if f[0].hasPrefix("same:") { e.append((String(f[0].dropFirst(5)), rx)) } else if f.count == 3 { t.append((f[0], Set(f[1].split(separator: "|").map(String.init)), rx)) }
        }
        topics = t; extra = e; kinds = kk; removeMap = rm; reverseMap = rv
    }

    /// a planned step would change something the words say must stay the same
    static func keepSame(_ t: NSString, _ st: [String]) -> String? {
        if !reversed(t, st).isEmpty { return "reverse" }
        if keepType(t, st) { return "format" }
        guard let s = same else { return nil }
        for m in s.matches(in: t as String, range: NSRange(location: 0, length: t.length)) {
            if like.firstMatch(in: t as String, options: .anchored, range: NSRange(location: m.range.location, length: t.length - m.range.location)) != nil { continue }
            let a = max(0, m.range.location - 30), z = min(t.length, m.range.location + m.range.length + 30)
            let w = t.substring(with: NSRange(location: a, length: z - a))
            for (name, steps, rx) in topics where st.contains(where: { steps.contains($0) }) {
                if rx.firstMatch(in: w, range: NSRange(location: 0, length: (w as NSString).length)) != nil { return name }
            }
        }
        for (name, ex) in extra {
            for m in ex.matches(in: t as String, range: NSRange(location: 0, length: t.length)) {
                let cl = clause(t, m.range, true)
                if found(gone, cl) { continue }
                let a = max(0, m.range.location - 30), z = min(t.length, m.range.location + m.range.length + 30)
                let w = t.substring(with: NSRange(location: a, length: z - a))
                for (n, steps, rx) in topics where n == name && st.contains(where: { steps.contains($0) }) {
                    if rx.firstMatch(in: w, range: NSRange(location: 0, length: (w as NSString).length)) != nil { return name }
                }
            }
        }
        return nil
    }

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
        if found(dev, g) {
            let b = t.substring(to: r.location).split(separator: " ").map(String.init)
            return (b.last.map { $0 + " " } ?? "") + g
        }
        if cj.firstMatch(in: g, range: NSRange(location: 0, length: (g as NSString).length)) != nil {
            let s = max(0, r.location - 1); return t.substring(with: NSRange(location: s, length: r.location + r.length - s))
        }
        var k = [g]; let rest = NSRange(location: r.location + r.length, length: t.length - r.location - r.length)
        for m in word.matches(in: t as String, range: rest).prefix(3) {
            let x = t.substring(with: m.range); k.append(x); if !stop.contains(x) { break }
        }
        return k.joined(separator: " ")
    }

    static let cut = try! NSRegularExpression(pattern: #"[,，、。;；!?！？:]|\b(?:then|and then|after that|also|but|and|luego|después|pero|y|depois|mas|e|ensuite|puis|mais|et|dann|danach|aber|und|poi|quindi|ma|phir|aur|lekin|par)\b|そして|それから|でも|然后|但是|但|再|फिर|और|लेकिन"#)
    static let back = try! NSRegularExpression(pattern: #"(?:[\u0900-\u097f\u3040-\u30ff\u4e00-\u9fff]|\bmat\b|\bnahi\w*|\brehne\b|\bkeep|\bleave|\bstay|bleib|lass|behalt|garde|d[eé]j|lascia|deixa|mant[eé]|reste|resta|fica|queda|stays?\b|remain|sigue|continua|tal cual|tel quel|as it is|as is)"#)
    static let tw = try! NSRegularExpression(pattern: #"[\u3040-\u30ff\u4e00-\u9fff]+|[\w\u0900-\u097f]+"#)
    static let cjk = try! NSRegularExpression(pattern: #"^[\u3040-\u30ff\u4e00-\u9fff]"#)
    static var words: [String: Set<String>] = [:]
    static var wordOrder: [String] = []   // file order, so ties break the same way as on Android

    /// step-words.txt: "step<TAB>word" lines.
    static func loadWords(_ text: String) {
        var o: [String: Set<String>] = [:]
        for l in text.split(separator: "\n") {
            let p = l.split(separator: "\t", maxSplits: 1)
            if p.count == 2 { o[String(p[0]), default: []].insert(String(p[1])) }
        }
        words = o
        var seen = Set<String>(); wordOrder = []
        for l in text.split(separator: "\n") { let p = l.split(separator: "\t", maxSplits: 1); if p.count == 2, seen.insert(String(p[0])).inserted { wordOrder.append(String(p[0])) } }
    }
    static func isAscii(_ x: String) -> Bool { x.unicodeScalars.allSatisfy { $0.value < 128 } }
    static func toks(_ s: String) -> [String] {
        var o: [String] = []; let ns = s as NSString
        for m in tw.matches(in: s, range: NSRange(location: 0, length: ns.length)) {
            let t = ns.substring(with: m.range), tn = t as NSString
            if cjk.firstMatch(in: t, range: NSRange(location: 0, length: tn.length)) != nil {
                if tn.length < 2 { o.append(t) } else { for i in 0..<(tn.length - 1) { o.append(tn.substring(with: NSRange(location: i, length: 2))) } }
            } else if tn.length >= 3 { o.append(isAscii(t) ? String(t.prefix(5)) : t) }
        }
        return o
    }
    static func hit(_ a: String, _ b: String) -> Bool {
        if a == b { return true }
        let n = min(a.count, b.count)
        return n >= 4 && isAscii(a) && isAscii(b) && a.prefix(n) == b.prefix(n)
    }
    static func clause(_ t: NSString, _ r: NSRange, _ bk: Bool) -> String {
        let cs = cut.matches(in: t as String, range: NSRange(location: 0, length: t.length))
        let a = ([0] + cs.map { $0.range.location + $0.range.length }).filter { $0 <= r.location }.max() ?? 0
        let e = r.location + r.length
        let z = (cs.map { $0.range.location } + [t.length]).filter { $0 >= e }.min() ?? t.length
        return (bk ? t.substring(with: NSRange(location: a, length: r.location - a)) : "") + " " + t.substring(with: NSRange(location: e, length: z - e))
    }

    static let more = try! NSRegularExpression(pattern: #"^\s*(?:\S+\s+){0,4}?(?:mais|m[aá]s|plus|pi[uù]|more|mehr|zyada|z[iy]ada)\b"#)
    static let loss = try! NSRegularExpression(pattern: #"\b(?:without (?:losing|any loss)|sin perder|sans perdre|senza perdere|sem perder|ohne (?:\w+ )?(?:verlust|zu verlieren)|bina (?:quality )?kharab)"#)
    static let leaveMake = try! NSRegularExpression(pattern: #"^(?:d[eé]ix|d[eé]j|laiss|lasci)"#)
    static func found(_ rx: NSRegularExpression, _ s: String) -> Bool { rx.firstMatch(in: s, range: NSRange(location: 0, length: (s as NSString).length)) != nil }
    static let only = try! NSRegularExpression(pattern: #"(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))(?:keep|leave|deja|laisse|lascia|deixa|behalte|lass|rakh[\w\u0900-\u097f]*|garde|tieni|mant[eé]n)\s+(?:[\w\u0900-\u097f]+\s+)?(?:only|just|solo|s[oó]lo|seulement|uniquement|nur|soltanto|apenas|s[oó]|sirf|bas)(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))|(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))(?:only|just|solo|s[oó]lo|seulement|nur|soltanto|apenas|sirf|bas)(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f])).{0,60}(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))(?:keep|deja|garde|tieni|behalt[\w\u0900-\u097f]*|mant[eé]n|deixa|rakh[\w\u0900-\u097f]*)(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))"#)
    static let orig = try! NSRegularExpression(pattern: #"(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))(?:keep|save|leave|deja|guarda|garde|conserve|tieni|mant[eé]n|behalte|rakh[\w\u0900-\u097f]*)\s+(?:the\s+|my\s+|los\s+|las\s+|les\s+|gli\s+|os\s+|as\s+|die\s+)?(?:originals?|original files?|copies|copy|backups?|originales|originaux|originali|originais|originale)(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))"#)
    static let gone = try! NSRegularExpression(pattern: #"(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))(?:taken out|take out|out|off|remov[\w\u0900-\u097f]*|strip[\w\u0900-\u097f]*|delet[\w\u0900-\u097f]*|erase[\w\u0900-\u097f]*|wipe[\w\u0900-\u097f]*|gone|quita[\w\u0900-\u097f]*|quitad[ao]|elimina[\w\u0900-\u097f]*|borra[\w\u0900-\u097f]*|enl[eè]v[\w\u0900-\u097f]*|supprim[\w\u0900-\u097f]*|retir[\w\u0900-\u097f]*|togli[\w\u0900-\u097f]*|rimuov[\w\u0900-\u097f]*|cancella[\w\u0900-\u097f]*|tira[\w\u0900-\u097f]*|remov[\w\u0900-\u097f]*|apag[\w\u0900-\u097f]*|entfern[\w\u0900-\u097f]*|l[oö]sch[\w\u0900-\u097f]*|weg|hata[\w\u0900-\u097f]*|nikal[\w\u0900-\u097f]*)(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))|消|削除|取って|删|去掉|हटा"#)
    static let openw = try! NSRegularExpression(pattern: #"(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))(?:open|access|see|read|view|abrir|abra|ouvrir|aprire|abrir|öffnen|khol[\w\u0900-\u097f]*)[\w\u0900-\u097f]*\s+(?:it\s+|lo\s+|la\s+|le\s+|es\s+)?$"#)
    static let withoutw = try! NSRegularExpression(pattern: #"^(?:without|sin|sans|senza|sem|ohne|bina)"#)
    static let sel = try! NSRegularExpression(pattern: #"(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))(?:keep|leave|save|deja|d[eé]jame|qu[eé]date con|conserva|garde|gardez|tieni|mantieni|mant[eé]m|mant[eé]n|behalte|behalt|rakh[\w\u0900-\u097f]*)\s+(?:only\s+|just\s+|solo\s+|seulement\s+|nur\s+)?(?:the\s+|los\s+|las\s+|les\s+|i\s+|le\s+|gli\s+|os\s+|as\s+|die\s+|den\s+)?(?:[\w\u0900-\u097f]+\s+)?(?:first|last|top|bottom|middle|final|opening|primer[\w\u0900-\u097f]*|[uú]ltim[\w\u0900-\u097f]*|premi[eè]r[\w\u0900-\u097f]*|derni[eè]r[\w\u0900-\u097f]*|prim[aeio](?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))|ersten?|letzten?|\d+)"#)
    static let makek = try! NSRegularExpression(pattern: #"(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))(?:keep|maintain|mant[eé]n|lleva|tiens|tieni|f[uü]hre|rakh[\w\u0900-\u097f]*)\s+(?:a|an|un|una|une|ein|eine|mein[\w\u0900-\u097f]*|my|track|record|list|log|diary|tally|ek)(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))"#)
    static let elseW = try! NSRegularExpression(pattern: #"(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))(?:anything else|nothing else|everything else|else|todo lo dem[aá]s|tout le reste|tutto il resto|todo o resto|alles andere|nada m[aá]s|lo dem[aá]s|rien d'autre|le reste|nient'altro|il resto|nada mais|o resto|nichts anderes|sonst nichts|den rest|aur kuch|baaki kuch)(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))|他は|ほかは|其他"#)
    static let blurW = try! NSRegularExpression(pattern: #"(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))(?:without|sin|sans|senza|sem|ohne|bina)\s+(?:[\w\u0900-\u097f]+\s+){0,3}?(?:blurr?y|blurred|pixelated|grainy|worse|losing|borros[\w\u0900-\u097f]*|pixelad[\w\u0900-\u097f]*|flou[\w\u0900-\u097f]*|sfocat[\w\u0900-\u097f]*|unscharf|verschwommen|dhundhl[\w\u0900-\u097f]*)"#)
    static let lockf = try! NSRegularExpression(pattern: #"(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))(?:no|sin|sans|senza|sem|kein[\w\u0900-\u097f]*|without)\s+(?:copying|copy|copies|printing|print|editing|edits|changes|copiar|copia|imprimir|impresi[oó]n|editar|copie|impression|modification|copiare|stampa|modifiche|copiar|impress[aã]o|kopieren|drucken|bearbeiten)(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))"#)
    static let withoutW = try! NSRegularExpression(pattern: #"^(?:without|sin\b|sans|senza|sem\b|ohne|bina|kein(?:e[nmrs]?)?\b)"#)
    static let article = try! NSRegularExpression(pattern: #"^(?:the|my|any|its|their|la|le|les|el|los|las|il|lo|gli|o|a|os|as|der|die|das|den|dem|du|de|del|des|sua|su|son|sa|ses|seu|sua)\s+"#)
    static let media: Set<String> = ["audio","clip","clips","docum","file","files","foto","fotos","image","imagen","immag","pdf","photo","pic","pictu","video","vidéo","vídeo","写真","動画","照片","视频"]
    static let narrowv = try! NSRegularExpression(pattern: #"^(?:leave|keep|lass|deja|laisse|lascia|deixa|garde|mant|rakh|behalt)"#)
    static var removeMap: [String: Set<String>] = [:]
    static var reverseMap: [String: NSRegularExpression] = [:]
    /// a planned step that does the opposite of what the words ask ('take the password off' with a lock step)
    static func reversed(_ t: NSString, _ st: [String]) -> [String] { st.filter { x in reverseMap[x].map { found($0, t as String) } ?? false } }
    static let keepv = try! NSRegularExpression(pattern: #"^(?:keep|leave|deja|laiss|lasci|deix|behalt|lass|rakh|garde|tieni|mant)"#)
    static func anchored(_ rx: NSRegularExpression, _ t: NSString, _ at: Int) -> Bool {
        rx.firstMatch(in: t as String, options: .anchored, range: NSRange(location: at, length: t.length - at)) != nil
    }
    /// a negation that forbids nothing: "deixa mais lento", "without losing quality", "keep only pages 3-5", "keep the originals"
    static func harmless(_ t: NSString, _ r: NSRange) -> Bool {
        let rest = t.substring(from: r.location + r.length), g = t.substring(with: r)
        if found(more, rest) && found(leaveMake, g) { return true }
        if found(only, t as String) && found(keepv, g) { return true }
        if anchored(orig, t, r.location) { return true }
        if anchored(sel, t, r.location) || anchored(makek, t, r.location) { return true }   // 'keep the first 3 pages', 'keep a log'
        if found(elseW, clause(t, r, false)) { return true }                                // "don't change anything else"
        if anchored(blurW, t, r.location) { return true }                                   // 'without making it blurry'
        if anchored(lockf, t, r.location) { return true }                                   // 'no copying': what a lock does
        let s0 = max(0, r.location - 40)
        if found(openw, t.substring(with: NSRange(location: s0, length: r.location - s0))) && found(withoutw, g) { return true }   // 'open it without a password' is the lock request
        return anchored(loss, t, r.location)
    }
    /// how strongly the clause talks about planned steps (p) and about steps not in the plan (u); a word shared by k steps counts 1/k
    static func weigh(_ w: String, _ st: [String]) -> (Double, Double, String?) {
        let near = Set(toks(w))
        var hits: [(String, [String])] = []
        for x in wordOrder { let W = words[x] ?? []; hits.append((x, near.filter { a in W.contains(where: { b in hit(a, b) }) })) }
        var k: [String: Int] = [:]
        for (_, As) in hits { for a in As { k[a, default: 0] += 1 } }
        func topicHits(_ x: String) -> Int { topics.filter { $0.1.contains(x) && found($0.2, w) }.count }
        var p = 0.0, u = 0.0; var ux: String? = nil
        for x in st where words[x] == nil { p = max(p, Double(topicHits(x))) }
        for (x, As) in hits {
            let n = As.reduce(0.0) { $0 + 1.0 / Double(k[$1]!) }
            if st.contains(x) { p = max(p, n + Double(topicHits(x))) } else if n > u { u = n; ux = x }
        }
        return (p, u, ux)
    }
    /// the negation's clause talks more about something the plan does not do. A tie counts as about the plan, so it asks.
    static func absent(_ t: NSString, _ r: NSRange, _ st: [String]) -> Bool {
        let g = t.substring(with: r)
        var w = clause(t, r, found(back, g)); var wk: String? = nil
        let fwd = clause(t, r, false)
        let fw = fwd.split(separator: " ").map(String.init)
        if found(dev, g) || found(hinglish, g) {
            let cs = cut.matches(in: t as String, range: NSRange(location: 0, length: t.length))
            let a = ([0] + cs.map { $0.range.location + $0.range.length }).filter { $0 <= r.location }.max() ?? 0
            let before = t.substring(with: NSRange(location: a, length: r.location - a)).split(separator: " ").map(String.init)
            w = before.suffix(3).joined(separator: " ") + " " + fwd   // Hindi puts the thing just before the 'not'
            wk = found(bina, g) ? fw.prefix(2).joined(separator: " ") : before.suffix(1).joined(separator: " ") + " " + fw.prefix(1).joined(separator: " ")
        } else if isAscii(g) && !toks(fwd).isEmpty { w = fwd }   // 'keep the light': what follows is what it is about
        if wk == nil && found(cj, g) { let s = max(0, r.location - 4); wk = t.substring(with: NSRange(location: s, length: r.location - s)) }   // Japanese and Chinese: the thing is just before the 'not'
        let wkk = wk ?? (isAscii(g) ? fw.prefix(3).joined(separator: " ") : w)
        if twoTypes(t), let ty = ftTypes, found(ty, w) { return true }
        if found(withoutW, g) {
            let f = (isAscii(g) ? fwd : w).split(separator: " ").prefix(3).joined(separator: " ")
            let g0 = article.stringByReplacingMatches(in: f, range: NSRange(location: 0, length: (f as NSString).length), withTemplate: "")
            if topics.contains(where: { (removeMap[$0.0] ?? []).contains(where: st.contains) && anchored($0.2, g0 as NSString, 0) }) { return true }   // 'pictures without gps'
        }
        let cs = cut.matches(in: t as String, range: NSRange(location: 0, length: t.length))
        let a0 = ([0] + cs.map { $0.range.location + $0.range.length }).filter { $0 <= r.location }.max() ?? 0
        let e0 = r.location + r.length
        let z0 = (cs.map { $0.range.location } + [t.length]).filter { $0 >= e0 }.min() ?? t.length
        let rest = t.substring(to: a0) + " " + t.substring(from: z0)
        if !rest.trimmingCharacters(in: .whitespaces).isEmpty && found(narrowv, g) {
            let near = Set(toks(rest)); var kc: [String: Int] = [:]
            for x in wordOrder { let W = words[x] ?? []; for a in near where W.contains(where: { hit(a, $0) }) { kc[a, default: 0] += 1 } }
            for x in st {
                let W = words[x] ?? []
                let strong = near.contains(where: { a in !media.contains(a) && (1...5).contains(kc[a] ?? 0) && W.contains(where: { hit(a, $0) }) })
                if strong && topics.contains(where: { $0.1.contains(x) && found($0.2, w) }) { return true }   // 'hide the text but leave the faces alone'
            }
        }
        let (p, u, ux) = weigh(w, st)
        let tp = topics.filter { found($0.2, w) }.map { $0.1 }
        let known = st.allSatisfy { x in topics.contains(where: { $0.1.contains(x) }) }
        if !tp.isEmpty && known && p <= 0.5 && !tp.contains(where: { ss in st.contains(where: ss.contains) }) { return true }   // 'keep the sound' while trimming
        let ks = kinds.filter { found($0.2, wkk) }
        if !ks.isEmpty && (p < 0.25 || found(contrast, g)) && ks.allSatisfy({ k in !st.contains(where: k.1.contains) }) && !topics.contains(where: { found($0.2, w) && st.contains(where: $0.1.contains) }) { return true }
        if let x = ux, topics.contains(where: { $0.1.contains(x) && st.contains(where: $0.1.contains) }) { return false }
        return u >= 1 && p <= 0.5
    }
    static func twoTypes(_ t: NSString) -> Bool {
        guard let ty = ftTypes else { return false }
        return Set(ty.matches(in: t as String, range: NSRange(location: 0, length: t.length)).map { norm(t.substring(with: $0.range)) }).count >= 2
    }

    /// The planned steps the words forbid. The question page's first choice is the plan without them.
    static func blocked(_ text: String, _ steps: [String]) -> [String] {
        let t = text.lowercased().split(whereSeparator: { $0.isWhitespace }).joined(separator: " ") as NSString
        let st = steps.filter { !$0.isEmpty && $0 != "none" }
        var out: [String] = st.filter { ftSteps.contains($0) && keepType(t, st) }
        for x in reversed(t, st) where !out.contains(x) { out.append(x) }
        var hits: [(NSRange, Bool?, String?)] = []
        let all = NSRange(location: 0, length: t.length)
        if let s = same {
            for m in s.matches(in: t as String, range: all) {
                if like.firstMatch(in: t as String, options: .anchored, range: NSRange(location: m.range.location, length: t.length - m.range.location)) == nil { hits.append((m.range, nil, nil)) }
            }
        }
        for (name, ex) in extra { for m in ex.matches(in: t as String, range: all) where !found(gone, clause(t, m.range, true)) { hits.append((m.range, nil, name)) } }
        let mine = st.flatMap { own[$0] ?? [] }
        for m in neg.matches(in: t as String, range: all) {
            let k = key(t, m.range)
            if !harmless(t, m.range) && !absent(t, m.range, st) && !mine.contains(where: { k.hasPrefix($0) }) {
                let g = t.substring(with: m.range)
                hits.append((m.range, back.firstMatch(in: g, range: NSRange(location: 0, length: (g as NSString).length)) != nil, nil))
            }
        }
        let two = twoTypes(t)
        for (r, bk, only) in hits {
            let w = clause(t, r, bk ?? true), wl = NSRange(location: 0, length: (w as NSString).length)
            for (n, ss, rx) in topics where !(n == "format" && two) && (only == nil || n == only) && rx.firstMatch(in: w, range: wl) != nil {
                for x in st where ss.contains(x) && !out.contains(x) { out.append(x) }
            }
            if bk == nil { continue }
            let near = Set(toks(w))
            for x in st where !out.contains(x) && !(ftSteps.contains(x) && two) {
                if near.contains(where: { a in (words[x] ?? []).contains(where: { b in hit(a, b) }) }) { out.append(x) }
            }
        }
        return out
    }

    /// No "not / keep / without" word, no keep-the-same, no reverse, no file-type keep at all: nothing for the safety rule to weigh.
    static func quiet(_ text: String, _ steps: [String]) -> Bool {
        let t = text.lowercased().split(whereSeparator: { $0.isWhitespace }).joined(separator: " ") as NSString
        let st = steps.filter { !$0.isEmpty && $0 != "none" }
        let all = NSRange(location: 0, length: t.length)
        if let p = partialRx, found(p, t as String) { return false }
        if neg.firstMatch(in: t as String, range: all) != nil { return false }
        if let s = same, s.firstMatch(in: t as String, range: all) != nil { return false }
        if !reversed(t, st).isEmpty || keepType(t, st) { return false }
        return !extra.contains(where: { $0.1.firstMatch(in: t as String, range: all) != nil })
    }

    /// A not / keep / without word is there and the sentence names a topic or the words of a planned step: a suggestion is then never highlighted.
    static func touches(_ text: String, _ steps: [String]) -> Bool {
        let t = text.lowercased().split(whereSeparator: { $0.isWhitespace }).joined(separator: " ") as NSString
        let st = steps.filter { !$0.isEmpty && $0 != "none" }
        if !reversed(t, st).isEmpty || keepType(t, st) { return true }
        let ts = t as String
        let any = found(neg, ts) || (same.map { found($0, ts) } ?? false) || extra.contains(where: { found($0.1, ts) })
        if !any { return false }
        if topics.contains(where: { found($0.2, ts) && st.contains(where: $0.1.contains) }) { return true }
        let near = Set(toks(ts))
        return st.contains(where: { x in near.contains(where: { a in !media.contains(a) && (words[x] ?? []).contains(where: { hit(a, $0) }) }) })
    }

    /// Every step whose topic the sentence mentions (safety/limited.py, when the reader can't name what is limited).
    static func topicSteps(_ text: String) -> Set<String> { let t = text.lowercased().split(whereSeparator: { $0.isWhitespace }).joined(separator: " "); var s = Set<String>(); for (_, ss, r) in topics where found(r, t) { s.formUnion(ss) }; return s }

    /// A plain request: quiet words, no qualifier, number or second clause, and every topic named (if any) is done by a planned step: the learned alarm is the request, not a limit (safety/limited.py mainonly).
    static func mainOnly(_ text: String, _ steps: [String]) -> Bool { let st = steps.filter { !$0.isEmpty && $0 != "none" }
        let t = text.lowercased().split(whereSeparator: { $0.isWhitespace }).joined(separator: " ")
        guard !st.isEmpty, quiet(text, st), let mb = mainBlock, !found(mb, t) else { return false }
        return topics.filter { found($0.2, t) }.allSatisfy { tp in st.contains(where: tp.1.contains) } }

    /// The steps and every step that shares a topic with them (safety/limited.py SIB).
    static func siblings(_ steps: [String]) -> Set<String> { var s = Set(steps); for (_, ss, _) in topics where steps.contains(where: ss.contains) { s.formUnion(ss) }; return s }

    /// true = do not act, ask one question instead.
    static func shouldAsk(_ text: String, _ steps: [String]) -> Bool {
        let t = text.lowercased().split(whereSeparator: { $0.isWhitespace }).joined(separator: " ") as NSString
        let st = steps.filter { !$0.isEmpty && $0 != "none" }
        if st.isEmpty { return false }
        if keepSame(t, st) != nil { return true }
        if partial(t as String, st) { return true }
        let ms = neg.matches(in: t as String, range: NSRange(location: 0, length: t.length)).filter { !harmless(t, $0.range) && !absent(t, $0.range, st) }
        if ms.isEmpty { return false }
        let mine = st.flatMap { own[$0] ?? [] }
        return !ms.allSatisfy { m in let k = key(t, m.range); return mine.contains { k.hasPrefix($0) } }
    }
}

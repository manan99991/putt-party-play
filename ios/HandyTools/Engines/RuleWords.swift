import Foundation

/// "If it's over 2 MB", "unless it says…", "on every page" and "line by line" in the app's other eight languages, put into the
/// English that RuleReader reads. Runs before the rest of the sentence is put into English, because the word a condition looks
/// for has to stay as it was said: a German letter says "Rechnung", never "invoice".
enum RuleWords {
    private struct Say {
        let lang: String
        /// The words that open a condition, and the ones that open its opposite.
        let ifs: String, unless: String
        let not: String
        let over: String, under: String
        let mb: String, kb: String, page: String, word: String, second: String, minute: String
        let tall: String, wide: String
        /// "it says X": the sentence's own order, X as $w.
        let says: [String]
        let everyPage: String, everyLine: String
    }
    private static let x = #"["\x{201C}\x{201E}\x{AB}\x{300C}\x{2018}']?\s?([^"\x{201D}\x{201C}\x{BB}\x{300D}\x{2019}',.;，。、]+?)\s?["\x{201D}\x{201C}\x{BB}\x{300D}\x{2019}']?"#
    /// The same where the word comes before its verb: in quotes, or a single word.
    private static let one = #"(?:["\x{201C}\x{201E}\x{AB}](?=[^"\x{201D}\x{201C}\x{BB}]+["\x{201D}\x{201C}\x{BB}] )|(?<=[ ]))((?<=["\x{201C}\x{201E}\x{AB}])[^"\x{201D}\x{201C}\x{BB}]+|[\p{L}\p{N}]+)["\x{201D}\x{201C}\x{BB}]?"#
    private static let end = #"(?=\s*(?:[,.;，。、]|$| y | et | und | e | aur ))"#

    private static let all: [Say] = [
        Say(lang: "es", ifs: "(?:s[oó]lo |solamente )?(?:si|cuando)", unless: "a menos que|salvo que|excepto si|salvo si", not: "no",
            over: "m[aá]s de|mayor(?:es)? (?:de|que|a)|m[aá]s grandes? (?:de|que)|m[aá]s larg[oa]s? (?:de|que)|supera(?:n)?(?: los| las)?|por encima de", under: "menos de|menor(?:es)? (?:de|que|a)|m[aá]s pequeñ[oa]s? (?:de|que)|m[aá]s cort[oa]s? (?:de|que)|por debajo de",
            mb: "mb|megas?|megabytes?", kb: "kb|kilobytes?", page: "p[aá]ginas?", word: "palabras?", second: "segundos?", minute: "minutos?", tall: "vertical|alta", wide: "horizontal|apaisad[oa]|ancha",
            says: ["(?:dice|diga|pone|ponga|menciona|mencione|contiene|contenga|incluye|incluya|aparece|aparezca)(?: la palabra)? \(x)"],
            everyPage: "(?:en |de )?(?:cada (?:una de las )?p[aá]ginas?|todas las p[aá]ginas)", everyLine: "l[ií]nea por l[ií]nea|l[ií]nea a l[ií]nea|(?:en |de )?cada l[ií]nea"),
        Say(lang: "fr", ifs: "(?:seulement |uniquement )?(?:si|s'|quand|lorsque|lorsqu')", unless: "[aà] moins qu(?:e|')|sauf s(?:i|')|sauf quand", not: "ne|n'",
            over: "plus de|sup[eé]rieure?s? [aà]|plus (?:grande?|gros(?:se)?|lourde?|longue?)s? que|d[eé]passe(?:nt)?|au-dessus de", under: "moins de|inf[eé]rieure?s? [aà]|plus (?:petite?|l[eé]g[eè]re?|courte?)s? que|en dessous de",
            mb: "mo|mb|m[eé]gas?|m[eé]gaoctets?", kb: "ko|kb|kilooctets?", page: "pages?", word: "mots?", second: "secondes?", minute: "minutes?", tall: "verticale?|en portrait", wide: "horizontale?|en paysage",
            says: ["(?:dit|dise|mentionne|contient|contienne|inclut|inclue)(?: pas)?(?: le mot)? \(x)", "y a (?:marqu[eé]|[eé]crit) \(x)"],
            everyPage: "(?:sur |de )?(?:chaque page|toutes les pages)", everyLine: "ligne par ligne|(?:sur )?chaque ligne"),
        Say(lang: "de", ifs: "(?:nur )?(?:wenn|falls|sofern)", unless: "au(?:[sß]|ss)er wenn|es sei denn,?|sofern nicht", not: "nicht|kein(?:e|en)?",
            over: "(?:gr[oö](?:[sß]|ss)er|l[aä]nger|schwerer|mehr) als|[uü]ber|mindestens", under: "(?:kleiner|k[uü]rzer|leichter|weniger) als|unter",
            mb: "mb|megabytes?", kb: "kb|kilobytes?", page: "seiten?", word: "w[oö]rter|worte?", second: "sekunden?", minute: "minuten?", tall: "hochkant|hochformat|hoch", wide: "querformat|quer",
            says: ["(?:das wort |die w[oö]rter )?\(one)(?: nicht)? (?:enth[aä]lt|erw[aä]hnt|steht|vorkommt|drinsteht|sagt)", "(?:enth[aä]lt|erw[aä]hnt|sagt)(?: das wort)? \(x)"],
            everyPage: "(?:auf |von )?(?:jeder seite|jede seite|allen seiten|alle seiten)", everyLine: "zeile f[uü]r zeile|zeilenweise|(?:in )?jeder? zeile"),
        Say(lang: "it", ifs: "(?:solo |soltanto )?(?:se|quando)", unless: "a meno che(?: non)?|tranne se|salvo se", not: "non",
            over: "pi[uù] di|maggiore? di|pi[uù] (?:grande|pesante|lung[oa]) di|supera(?:no)?(?: i| le)?|oltre", under: "meno di|minore? di|pi[uù] (?:piccol[oa]|leggero|cort[oa]) di|sotto(?: i)?",
            mb: "mb|mega|megabytes?", kb: "kb|kilobytes?", page: "pagin[ae]", word: "parol[ae]", second: "second[oi]", minute: "minut[oi]", tall: "verticale", wide: "orizzontale",
            says: ["(?:dice|dica|menziona|contiene|contenga|include|c'[eè])(?: la parola)? \(x)"],
            everyPage: "(?:su |di |in )?(?:ogni pagina|tutte le pagine)", everyLine: "riga per riga|(?:su |in )?ogni riga"),
        Say(lang: "pt", ifs: "(?:s[oó] |somente |apenas )?(?:se|quando)", unless: "a menos que|exceto se|salvo se", not: "n[aã]o",
            over: "mais de|maior(?:es)? (?:do )?que|mais (?:long[oa]|pesad[oa])s? (?:do )?que|passar? de|acima de", under: "menos de|menor(?:es)? (?:do )?que|mais curt[oa]s? (?:do )?que|abaixo de",
            mb: "mb|megas?|megabytes?", kb: "kb|kilobytes?", page: "p[aá]ginas?", word: "palavras?", second: "segundos?", minute: "minutos?", tall: "vertical", wide: "horizontal",
            says: ["(?:diz|diga|disser|menciona|mencione|cont[eé]m|contiver|inclui|tiver)(?: a palavra)? \(x)"],
            everyPage: "(?:em |de )?(?:cada p[aá]gina|todas as p[aá]ginas)", everyLine: "linha por linha|linha a linha|(?:em )?cada linha"),
    ]

    /// Hindi, Japanese and Chinese put the number first and the verb last, so each is a whole pattern: what's said, and what it means.
    private static let shaped: [(lang: String, find: String, means: String)] = {
        var o: [(String, String, String)] = []
        func units(_ lang: String, _ list: [(String, String)], _ over: (String) -> String, _ under: (String) -> String) {
            for (own, english) in list {
                let size = #"(\d+(?:[.,]\d+)?)\s?(?:"# + own + ")"
                o.append((lang, over(size), " if $T is over $2 \(english) , "))
                o.append((lang, under(size), " if $T is under $2 \(english) , "))
            }
        }
        let hiIf = "(?:सिर्फ़ |सिर्फ |केवल )?(?:अगर|यदि|जब) ([^,।]{0,24}?)", hiEnd = "(?: का| की| के)?(?: हो| है| हों| हैं)?(?: तो)?"
        units("hi", [("mb|एमबी", "mb"), ("kb|केबी", "kb"), ("पेजों|पेज|पन्नों|पन्ने", "pages"), ("शब्दों|शब्द", "words"), ("सेकंड|सेकेंड", "seconds"), ("मिनट", "minutes")],
              { hiIf + $0 + " से (?:बड़[ीाे]|बड़[ीाे]|ज़्यादा|ज़्यादा|ज्यादा|अधिक|लंब[ीाे])" + hiEnd }, { hiIf + $0 + " से (?:छोट[ीाे]|कम)" + hiEnd })
        // Without "が" or "は" there is no subject in front, only the job before it.
        let jaIf = "(?:もし)?((?:[^、。をて]{0,10}?(?:が|は))?)", jaEnd = "(?:の)?(?:場合|とき|時|なら|であれば|ければ|れば|ば|たら|ら)(?:は|だけ|のみ)?"
        units("ja", [("mb|メガバイト|メガ", "mb"), ("kb|キロバイト", "kb"), ("ページ", "pages"), ("単語|語|文字", "words"), ("秒", "seconds"), ("分", "minutes")],
              { jaIf + $0 + "(?:以上|を?超え(?:ている|てい|る|た)?|より(?:も)?(?:大き|長|多)(?:い|く)?)" + jaEnd }, { jaIf + $0 + "(?:以下|未満|より(?:も)?(?:小さ|短|少な)(?:い|く)?)" + jaEnd })
        let zhIf = "(?:只有|仅)?(?:如果|若|当|要是)([^，。,]{0,12}?)", zhEnd = "(?:的话|时|的时候)?(?:才|就)?"
        units("zh", [("mb|兆字节|兆", "mb"), ("kb|千字节", "kb"), ("页", "pages"), ("个?字|个?词", "words"), ("秒", "seconds"), ("分钟", "minutes")],
              { zhIf + "(?:超过|大于|多于|长于)\\s?" + $0 + zhEnd }, { zhIf + "(?:小于|少于|低于|短于|不到)\\s?" + $0 + zhEnd })
        let jaSays = "(?:もし)?((?:[^、。をて「]{0,10}?(?:が|は|には|の中に|に))?)"
        let hiWord = #"["“'‘]?([^\s"”'’,।]+)["”'’]? (?:शब्द )?"#
        o += [("hi", hiIf + hiWord + "(?:न|नहीं) (?:लिखा )?(?:हो|है)(?: तो)?", " if $T does not say the word \"$W2\" , "),
              ("hi", hiIf + hiWord + "(?:लिखा )(?:हो|है)(?: तो)?", " if $T says the word \"$W2\" , "),
              ("hi", "(?:हर|प्रत्येक) (?:पेज|पन्ने)(?: पर| के| का| की| में)?|सभी (?:पेजों|पेज|पन्नों)(?: पर| के| का| की| में)?", " on every page "), ("hi", "(?:एक-एक|हर) (?:लाइन|पंक्ति)(?: करके| का| को)?|लाइन दर लाइन|पंक्ति दर पंक्ति", " line by line "),
              ("ja", jaSays + "「([^」]+)」(?:という(?:言葉|単語))?(?:と|が|を|の)?(?:書かれてい|書いてい|入ってい|含まれてい|含んでい|含まれ|書かれ)?(?:なければ|ない場合は?|ないとき)", " if $T does not say the word \"$W2\" , "),
              ("ja", jaSays + "「([^」]+)」(?:という(?:言葉|単語))?(?:と|が|を|の)?(?:書かれてい|書いてあ|入ってい|含まれてい|含んでい|含まれ|書かれ|含む|あ)(?:る|れ)?(?:ば|場合は?|とき(?:は)?|なら)", " if $T says the word \"$W2\" , "),
              ("ja", "(?:すべて|全て|全部)の?ページ(?:で|に|の|を)?|全ページ(?:で|に|の|を)?|(?:各|毎)ページ(?:で|に|の|を)?|ページごとに", " on every page "), ("ja", "[1１一]行ずつ|行ごとに|各行(?:を)?", " line by line "),
              ("zh", zhIf + #"(?:没有|不)(?:包含|提到|出现|写着|写)?[“「"]?([^”」"，。,]+?)[”」"]?(?:这个词|字样)?(?:的话|时|的时候)?(?=[，。,]|就|$)"#, " if $T does not say the word \"$W2\" , "),
              ("zh", zhIf + #"(?:包含|提到|出现|写着|写了|有)[“「"]?([^”」"，。,]+?)[”」"]?(?:这个词|字样)?(?:的话|时|的时候)?(?=[，。,]|就|$)"#, " if $T says the word \"$W2\" , "),
              ("zh", "(?:在)?(?:pdf)?(?:的)?(?:每一页|每页|所有页面?|每个页面)(?:上|都)?", " on every page "), ("zh", "逐行|一行一行(?:地)?|每一?行(?:都)?", " line by line ")]
        return o
    }()

    /// The sentence with its condition in English, in `lang`. Lower case, as the rules read it.
    static func english(_ sentence: String, _ lang: String, words: (String) -> String) -> String {
        // "it", or what the condition is about ("wenn das Foto…"), so the job that follows still knows what it's for.
        func thing(_ gap: String) -> String {
            let e = words(gap)
            guard let r = e.range(of: #"\b(?:photo|picture|image|screenshot|video|recording|pdf|text|message|article|receipt)\b"#, options: .regularExpression) else { return "it" }
            return "the " + e[r]
        }
        func turned(_ gap: String, _ s: Say, _ word: String) -> String {
            let no = gap.range(of: "(?<![\\p{L}])(?:\(s.not))(?:(?<=')|(?![\\p{L}]))", options: .regularExpression) != nil
            return "\(word) \(thing(gap)) is\(no && word == "if" ? " not" : "")"
        }
        var t = String(sentence.map { c in c.unicodeScalars.first?.properties.numericType == .decimal ? Character(String(c.wholeNumberValue ?? 0)) : c })
        if let s = all.first(where: { $0.lang == lang }) {
            t = sub(t, "(?<![\\p{L}'])(?:\(s.everyPage))(?!\\p{L})", " on every page ")
            t = sub(t, "(?<![\\p{L}'])(?:\(s.everyLine))(?!\\p{L})", " line by line ")
            let gap = #"(?:\s*[^,.;]{0,32}?\s*|)"#
            for (opens, word) in [(s.unless, "unless"), (s.ifs, "if")] {
                let start = "(?<![\\p{L}'])(?:\(opens))(?:(?<=')|(?![\\p{L}]))"
                for (sizes, english) in [(s.over, "over"), (s.under, "under")] {
                    for (own, unit) in [(s.mb, "mb"), (s.kb, "kb"), (s.page, "pages"), (s.word, "words"), (s.second, "seconds"), (s.minute, "minutes")] {
                        t = sub(t, start + "(\(gap))(?<![\\p{L}])(?:\(sizes))(?![\\p{L}])\\s*(?:a |los |las |i |le |de )?(\\d+(?:[.,]\\d+)?)\\s?(?:\(own))(?![\\p{L}])(?:\\s(?:ist|sind|hat|haben|ist's|lang|groß|gross|grande|largo))?") { g in
                            " \(turned(g[1], s, word)) \(english) \(g[2].replacingOccurrences(of: ",", with: ".")) \(unit) , "
                        }
                    }
                }
                for (own, english) in [(s.tall, "tall"), (s.wide, "wide")] {
                    t = sub(t, start + "(\(gap))(?<![\\p{L}])(?:\(own))(?![\\p{L}])(?:\\s(?:ist|sind))?") { g in " \(turned(g[1], s, word)) \(english) , " }
                }
                for p in s.says {
                    t = sub(t, start + "(\(gap))(?<![\\p{L}])\(p)\(end)") { g in
                        let around = g[0].replacingOccurrences(of: g[2], with: " ")
                        let no = around.range(of: "(?<![\\p{L}])(?:\(s.not))(?:(?<=')|(?![\\p{L}]))", options: .regularExpression) != nil
                        // Italian and French say "unless" with a "not" that isn't one.
                        return " \(word) \(thing(g[1])) \(no && word == "if" ? "does not say" : "says") the word \"\(shield(g[2]))\" , "
                    }
                }
            }
        }
        for s in shaped where s.lang == lang {
            t = sub(t, s.find) { g in
                guard g.count > 2 else { return s.means }
                let m = s.means.replacingOccurrences(of: "$T", with: thing(g[1])).replacingOccurrences(of: "$W2", with: shield(g[2])).replacingOccurrences(of: "$2", with: g[2].replacingOccurrences(of: ",", with: "."))
                return m
            }
        }
        t = sub(t, "[，、；]", " , ")
        t = sub(t, "(?<![\\p{L}])(?:y|e|et|und|और)\\s+(?=(?:if|unless) )", "and ")
        return t
    }
    // MARK: keeping a word out of the way

    /// The word, spelled in letters no rule or word list knows, until the condition is read.
    static func shield(_ w: String) -> String {
        String(String.UnicodeScalarView(w.trimmingCharacters(in: .whitespaces).unicodeScalars.flatMap { u in (0..<5).reversed().map { Unicode.Scalar(0xE000 + (u.value >> (4 * UInt32($0))) & 0xF)! } }))
    }
    static func open(_ w: String) -> String {
        let u = Array(w.unicodeScalars)
        guard u.count >= 5, u.count % 5 == 0, u.allSatisfy({ (0xE000...0xE00F).contains($0.value) }) else { return w }
        return String(String.UnicodeScalarView(stride(from: 0, to: u.count, by: 5).compactMap { i in Unicode.Scalar(u[i..<i + 5].reduce(UInt32(0)) { $0 << 4 | ($1.value & 0xF) }) }))
    }

    private static func sub(_ s: String, _ p: String, _ with: String) -> String { sub(s, p) { _ in with } }
    private static func sub(_ s: String, _ p: String, _ make: ([String]) -> String) -> String {
        guard let re = try? NSRegularExpression(pattern: p, options: .caseInsensitive) else { assertionFailure("bad pattern \(p)"); return s }
        let ns = s as NSString; var out = "", at = 0
        for m in re.matches(in: s, range: NSRange(location: 0, length: ns.length)) {
            out += ns.substring(with: NSRange(location: at, length: m.range.location - at))
            out += make((0..<m.numberOfRanges).map { m.range(at: $0).location == NSNotFound ? "" : ns.substring(with: m.range(at: $0)) })
            at = m.range.location + m.range.length
        }
        return out + ns.substring(from: at)
    }
}

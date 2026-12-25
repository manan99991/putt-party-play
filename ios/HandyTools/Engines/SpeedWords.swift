import Foundation

/// "Three times slower", "3 veces más lento", "halbe Geschwindigkeit", "3倍遅く": a speed said in any of the app's languages, put into the one
/// way the planner reads ("3 times slower", "half speed", "double speed"). Runs before the rest of the sentence is put into English.
enum SpeedWords {
    private static let numbers: [String: String] = {
        var o: [String: String] = [:]
        for (n, w) in [("2", "two dos deux zwei due dois duas दो 二 两 兩"), ("3", "three tres trois drei tre três तीन 三"), ("4", "four cuatro quatre vier quattro quatro चार 四"), ("5", "five cinco cinq fünf cinque पाँच पांच 五"),
                       ("6", "six seis sechs sei छह 六"), ("8", "eight ocho huit acht otto oito आठ 八"), ("10", "ten diez dix zehn dieci dez दस 十"), ("100", "hundred cien cent hundert cento cem सौ 百")] { for x in w.split(separator: " ") { o[String(x)] = n } }
        return o
    }()
    private static let slow = Rx.of(#"(?i)ralent|rallent|\blent[oaei]?s?\b|lentement|lentamente|despacio|moins (?:vite|rapide)|menos r[aá]pid|meno veloc|langsam|weniger schnell|zeitlupe|desaceler|desaceler|devagar|धीम|धीर|स्लो|遅|スロー|ゆっくり|慢|\bslow"#)
    private static let fast = Rx.of(#"(?i)aceler|acc[eé]l|r[aá]pid|\bvite\b|schnell|beschleun|veloc|तेज|速|早|快|\bfast|\bspeed|\bsped|\bquick"#)
    private static let half = Rx.of(#"(?i)\b(?:a |[aà] )?(?:la )?mitad de (?:la )?velocidad\b|\ba media velocidad\b|\b(?:[aà] )?(?:la )?moiti[eé] de (?:la |sa )?vitesse\b|\bdemi[- ]vitesse\b|\b(?:mit |in )?halbe[rmn]? (?:der )?(?:geschwindigkeit|tempo)\b|\bhalb so schnell\b|\b(?:a )?met[aà] (?:della )?velocit[aà]|\b(?:pel[ao] |na )?metade da velocidade\b|\b(?:a )?meia velocidade\b|आधी (?:गति|रफ़्तार|रफ्तार|स्पीड)|半分の(?:速さ|速度|スピード)|半速|一半的?速度|速度减半|慢一半|放慢一半"#)
    private static let double = Rx.of(#"(?i)\b(?:al |a )?(?:el )?doble de (?:la )?(?:velocidad|r[aá]pido)\b|\ba doble velocidad\b|\bdouble vitesse\b|\bvitesse double\b|\b(?:mit |in )?doppelte[rmn]? (?:geschwindigkeit|tempo)\b|\bdoppelt so schnell\b|\b(?:a )?doppia velocit[aà]|\bvelocit[aà] doppia|\b(?:pel[ao] |n?o )?dobro da velocidade\b|\bvelocidade dupla\b|(?:दुगनी|दुगुनी|दोगुनी) (?:गति|रफ़्तार|रफ्तार|स्पीड)|双倍速度?|倍速で"#)
    private static let some: Rx = {
        let n = numbers.keys.sorted { $0.count > $1.count }.joined(separator: "|")
        return Rx.of(#"(?i)(?<![\p{Script=Latin}\p{Script=Devanagari}\d.,])(\d+(?:[.,]\d+)?|"# + n + #")(?: ?(x|×)(?![\p{L}\d])|[ -]?(times|veces|fois|volte|vezes|mal|fach|गुना|गुणा|倍)(?!\p{Script=Latin}))( (?:as |so |m[aá]s |mais |plus |moins |pi[uù] |menos |meno |weniger |ज़्यादा )?(?:slow\w*|fast\w*|quick\w*|lent\w*|r[aá]pid\w*|vite|langsam\w*|schnell\w*|veloc\w*|धीम\S*|तेज\S*)(?: as)?)?"#)
    }()

    static func english(_ ask: String) -> String {
        guard slow.hit(ask) || fast.hit(ask) || half.hit(ask) || double.hit(ask) else { return ask }
        var t = half.replace(ask, " half speed "); t = double.replace(t, " double speed ")
        let english = Rx.of(#"(?i)\b(?:slow\w*|fast\w*|speed\w*|sped|quick\w*|my|the|this)\b"#).hit(ask)
        let sFast = fast.hit(ask), sSlow = slow.hit(ask)
        return some.replace(t) { m in
            let w = m[1].lowercased()
            guard let n = Double(numbers[w] ?? w.replacingOccurrences(of: ",", with: ".")), n > 0 else { return m.value }
            let own = m[4], s = own.isEmpty ? sSlow && !sFast || sSlow && Rx.of("[ऀ-ॿ぀-ヿ一-鿿]").hit(m.value) && !Rx.of(#"तेज|快|加速|速く"#).hit(ask) : slow.hit(own)
            // "2x" or "ten times" in an English sentence is left for the planner, which knows more about it.
            if own.isEmpty, english, !m[2].isEmpty || m[3].lowercased() == "times" { return numbers[w] == nil ? m.value : m.value.replacingOccurrences(of: m[1], with: numbers[w]!) }
            if n < 1 { return " \(ChainPlanner.text(n))x speed " }
            return " \(ChainPlanner.text(n)) times \(s ? "slower" : "faster") "
        }
    }
}

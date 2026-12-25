import Foundation

/// What Tenzy's own reader proposes, made into a plan the app can run. The reader names the steps and points at the values; every check of the planner still
/// has the last word (Chain.works), and Wish.settle weighs it against the rules. The same as Android's OwnPlan.kt.
struct OwnReaderPlug: SentenceReader {
    let reader: OwnReader
    /// My name for a step or tool, then the iPhone's job for it ("-": the iPhone has none, so the reader stays silent there).
    let names: [String: String]

    init?(bundle: Bundle = .main) {
        guard let r = OwnReader(folder: bundle), let f = bundle.url(forResource: "names-iphone", withExtension: "txt").flatMap({ try? String(contentsOf: $0, encoding: .utf8) }) else { return nil }
        reader = r; names = Dictionary(f.split(separator: "\n").filter { !$0.hasPrefix("#") }.compactMap { let p = $0.split(separator: "\t"); return p.count == 2 ? (String(p[0]), String(p[1])) : nil }, uniquingKeysWith: { a, _ in a })
    }
    /// Several names ("a|b") stay together: Wish.settle takes the first the thing in hand can go to.
    private func id(_ s: String) -> String? { names[s].flatMap { $0 == "-" ? nil : $0 } }
    private func one(_ s: String) -> String? { id(s)?.split(separator: "|").first.map(String.init) }

    func read(_ words: String, held: Wish.Held) -> Wish.Heard? {
        let low = words.lowercased(); let h = reader.read(low.utf16.count == words.utf16.count ? low : words, kind: held.kind == "none" ? nil : held.kind, count: held.count, shows: held.shows)
        guard let first = h.steps.first else { return nil }
        var o = Wish.Heard(want: Wish.Want(rawValue: h.want) ?? .unclear); o.wantChance = Double(h.wantChance); o.start = h.start; o.mustNot = h.mustNot
        o.nothing = first == ["none"]; o.values = h.values
        // A plan with a step the iPhone doesn't have isn't one.
        o.plans = h.steps.filter { $0.allSatisfy { $0 == "none" || $0.hasPrefix(">") || id($0) != nil } }.map { $0.map { $0.hasPrefix("@") || $0.hasPrefix(">") ? one($0) ?? $0 : $0 } }
        // Words that speak against a step that would do the reverse: such a plan is offered, never started.
        o.planChance = h.steps.first.map { $0.allSatisfy { $0 == "none" || $0.hasPrefix(">") || id($0) != nil } } == true && !OwnPlan.against(words, first) && reader.fits(first) ? h.chance : 0
        o.jobs = first.filter { $0 != "none" && !$0.hasPrefix(">") }.enumerated().compactMap { i, s in id(s).map { ($0, h.chances[s] ?? 0, i) } }
        o.scores = h.scores.compactMap { s in one("@" + s.id).map { ($0, 1 / (1 + exp(-Double(s.score)))) } }
        let u = Array(words.utf16); let said = h.values.map { ($0.kind, String(decoding: u[$0.range.clamped(to: 0..<u.count)], as: UTF16.self)) }
        o.chains = h.steps.filter { $0.allSatisfy { $0 == "none" || $0.hasPrefix(">") || id($0) != nil } }.map { OwnPlan.chain(words, $0, said: said, start: h.start) }
        return o
    }
}

enum OwnPlan {
    /// The steps as a real chain, or nil when a step isn't known, a value can't be kept, or they can't hand each other what they need.
    static func chain(_ words: String, _ steps: [String], said: [(String, String)], start: String) -> Chain? {
        var left = said, out: [ChainStep] = [], kind: ChainKind?, finish: ChainFinish?
        for s in begin(steps, start) where s != "none" {
            if s.hasPrefix(">") {
                let mail = s == ">email"; let to = mail ? left.first { $0.0 == "who" && $0.1.contains("@") }?.1 ?? "" : ""
                finish = ChainFinish(kind: mail ? .mail : s == ">message" ? .message : .share, to: to); continue
            }
            guard let b = Block(rawValue: s), b.unavailable == nil else { return nil }
            // The first value of each sort goes to the first step that takes one.
            var v: [String: String] = [:]
            for k in takes[s] ?? [] { let i = k == "lang" ? into(words, left) : left.firstIndex { $0.0 == k }; if let i { v[k] = left.remove(at: i).1.trimmingCharacters(in: CharacterSet(charactersIn: "\"“”「」«» ")) } }
            guard let own = settings(b, v, words) else { return nil }
            let first = fetch(kind, b.takes)
            // Sound that was taken out can't be listened to afterwards.
            if first.contains(.videoAudio), out.contains(where: { $0.block == .videoMute }) { return nil }
            for f in first { out.append(ChainStep(block: f, settings: Describe.defaults(f))); kind = f.gives }
            if let kind, !kind.feeds(b.takes) { return nil }
            var st = PlanComplete.settle(ChainStep(block: b, settings: Describe.defaults(b)), ask: words, clean: PlannerWords.tidy(PlanReader.english(words)).lowercased())
            st.settings.merge(own) { $1 }; out.append(st); kind = b.gives
        }
        guard !out.isEmpty else { return nil }
        var c = Chain(id: UUID().uuidString, name: "", steps: out); c.finish = finish
        guard c.works else { return nil }
        c.name = ChainPlanner.named(c); return c
    }
    /// Which values a step takes.
    private static let takes: [String: [String]] = ["summarize": ["n"], "shrinkImage": ["size"], "videoShrink": ["size"], "pdfShrink": ["size"], "convertImage": ["f"], "watermark": ["w"], "resizePhoto": ["dim"], "videoTrim": ["sec"],
        "translate": ["lang"], "pdfLock": ["pw"], "pdfPages": ["pg", "n"], "meme": ["w"], "videoSpeed": ["spd"], "postTo": ["plat"]]
    /// What has to be read or listened to first, so that a step gets what it works with.
    private static func fetch(_ have: ChainKind?, _ need: ChainKind) -> [Block] {
        guard let have, !have.feeds(need) else { return [] }
        switch (need, have) {
        case (.text, .image), (.text, .photoFile): return [.readText]
        case (.text, .pdf): return [.pdfText]
        case (.text, .audio): return [.speechText]
        case (.text, .video): return [.videoAudio, .speechText]
        case (.audio, .video): return [.videoAudio]
        default: return []
        }
    }
    /// What the steps begin from, when the words or the thing in hand say so and the first step works with text.
    private static func begin(_ steps: [String], _ start: String) -> [String] {
        guard let b = steps.first(where: { !$0.hasPrefix(">") && $0 != "none" }).flatMap(Block.init(rawValue:)) else { return steps }
        if b.takes == .audio { return start == "video" ? ["videoAudio"] + steps : steps }
        guard b.takes == .text, b != .pageText else { return steps }
        return (["photo": ["readText"], "photos": ["readText"], "pdf": ["pdfText"], "audio": ["speechText"], "video": ["videoAudio", "speechText"], "link": ["pageText"]][start] ?? []) + steps
    }
    /// The language it should become, not the one it's in: the one that stands after "to", "into", "in" or before に.
    private static func into(_ words: String, _ left: [(String, String)]) -> Int? {
        let l = left.indices.filter { left[$0].0 == "lang" }; guard l.count > 1 else { return l.first }
        return l.last { i in guard let r = words.range(of: left[i].1) else { return false }
            return hit(#"(?i)(?:\b(?:to|into|in|al|en|ins|auf|para|pra|em)(?: an?| the)?|成|用)\s*$"#, String(words[..<r.lowerBound])) || hit(#"^\s*(?:に|में|mein)"#, String(words[r.upperBound...])) } ?? l.last
    }
    private static func hit(_ p: String, _ s: String) -> Bool { s.range(of: p, options: .regularExpression) != nil }
    private static func number(_ x: String) -> Double? {
        if let r = PlanKeep.digits(x).range(of: #"\d+(?:[.,]\d+)?"#, options: .regularExpression) { return Double(PlanKeep.digits(x)[r].replacingOccurrences(of: ",", with: ".")) }
        return parts.first { hit($0.0, x) }?.1 ?? (hit(#"(?i)^(?:an?|one|eine?|un[ao]?|uma?|une|ek|एक|一|1)\b|^[一1]"#, x) ? 1 : nil)
    }
    private static let parts: [(String, Double)] = [(#"(?i)(?:one|a) and a half|eineinhalb|anderthalb|1分半"#, 1.5), (#"(?i)\bhalf|\bhalb|\bmedi[oa]\b|\bdemi|\bmezzo|\bmeio|\baadha|आधा|半"#, 0.5), (#"(?i)twice|double|doppel|doble|dobro|doppio|deux fois|do guna|दोगुना|倍速"#, 2)]
    private static func plain(_ d: Double) -> String { d == d.rounded() ? String(Int(d)) : String(d) }
    /// The values as the steps keep them. Only what was said: the rest stays as it was. Nil when what was said can't be done (a language or a file type there isn't): never something else instead.
    private static func settings(_ b: Block, _ v: [String: String], _ words: String) -> [String: String]? {
        var o: [String: String] = [:]; let low = words.lowercased()
        if let x = v["size"], let n = number(x), n > 0 { o["mb"] = plain(hit(#"(?i)k(?:b|o|ilo)?\b|केबी|キロ|千字"#, x) ? n / 1000 : n) }
        if let x = v["sec"], let n = number(x) { let s = n * (hit("(?i)min|分|मिनट", x) ? 60 : 1); if s >= 1 { o["secs"] = String(Int(s)) } }
        if b == .videoTrim { o["side"] = hit(#"(?i)\b(?:last|letzten?|[uú]ltim[oa]s?|derni[eè]re?s?|ultimi|aakhri)\b|आखिर|最後|最后"#, low) ? "last" : "first" }
        if let x = v["lang"] { let y = x.lowercased().replacingOccurrences(of: "\u{093C}", with: ""); guard let l = PlanFill.tongue("to " + x) ?? tongues.first(where: { y.contains($0.0) })?.1 else { return nil }; o["to"] = l }
        if let x = v["n"], let n = number(x) { o[b == .pdfPages ? "pages" : "sentences"] = plain(n) }
        if let x = v["pg"] { let d = PlanKeep.digits(x), n = d.split { !$0.isNumber }.map(String.init)
            if n.count == 2, hit(#"(?i)\d\s*(?:-|–|〜|~|to|through|bis|a|à|al?|até a?|से|se|から|到|至)\s*(?:la |der )?\d"#, d) { o["pages"] = n.joined(separator: "-") } else if !n.isEmpty { o["pages"] = n.joined(separator: ", ") } }
        if let x = v["dim"] { let n = x.split { !$0.isNumber }.map(String.init); if n.count == 2, !hit("(?i)mm|inch|毫米", x) { o["size"] = n.joined(separator: "x") } }
        if let x = v["f"]?.lowercased() { if x.contains("png") { o["format"] = "PNG" } else if hit("jpe?g|जेपीजी", x) { o["format"] = "JPG" } else { return nil } }
        if let x = v["pw"] { o["password"] = x }
        if let x = v["w"] { if b == .meme { o["top"] = x } else if b == .watermark { o["text"] = x } }
        if let x = v["plat"]?.lowercased(), let p = places.first(where: { hit($0.0, x) })?.1 { o["platform"] = p }
        if let x = v["spd"], let n = number(x), n > 0 { o["speed"] = plain(n > 1 && hit(slow, low) && !hit(fast, low) ? 1 / n : n) }
        // The way of doing it, by the words for it in the nine languages.
        if let w = ways[b]?.first(where: { hit($0.1, low) }) { let k = b == .voiceChange ? "voice" : b == .videoSpeed ? "speed" : "style"; if o[k] == nil { o[k] = w.0 } }
        return o
    }
    private static let tongues = [("अंग्रेजी", "en"), ("फ्रेंच", "fr"), ("स्पेनिश", "es"), ("जर्मन", "de"), ("जापानी", "ja"), ("चीनी", "zh"), ("इतालवी", "it"), ("पुर्तगाली", "pt"), ("हिंदी", "hi"), ("mandarin", "zh"), ("ingles", "en"), ("brazilian", "pt")]
    private static let places = [("stor|स्टोरी|ストーリー", "stories"), ("status|estado|statut|stato|状态", "whatsapp"), ("short|ショート", "shorts"), ("reel|リール|insta|इंस्टा|インスタ|^ins$", "reels"), ("youtube|यूट्यूब", "youtube"), ("tiktok|ティックトック|抖音", "tiktok"), ("face", "facebook"), ("snap", "snapchat"), ("^x$|twitter", "x"), ("whatsapp|zap", "whatsapp")]
    private static let fast = #"(?i)\bfast|\bspeed (?:it |this )?up|\bquick|schnell|r[aá]pid|acelera|acc[eé]l|vite|veloc|tez|तेज़|तेज|速く|早|加速|快"#, slow = #"(?i)\bslow|langsam|zeitlupe|lent[oa]|ralenti|rallent|devagar|lenta|dheem|धीम|スロー|ゆっくり|遅|慢"#
    private static let ways: [Block: [(String, String)]] = [
        .videoSpeed: [("fast", fast), ("slow", slow)],
        .artFilter: [("noir", #"(?i)black and white|\bb&w|schwarz ?-?wei|blanco y negro|noir et blanc|bianco e nero|preto e branco|ब्लैक एंड व्हाइट|kaa?la safed|kaali safed|白黒|モノクロ|黑白"#),
                ("comic", #"(?i)comic|cartoon|manga|anime|dibujos animados|dessin anim|\bbd\b|fumett|quadrinho|कार्टून|漫画|アニメ|イラスト|漫畫"#),
                ("pop", #"(?i)pop ?art|ポップ"#),
                ("watercolor", #"(?i)watercolou?r|aquarell|acuarela|aquarelle|acquerello|aquarela|水彩"#),
                ("oil", #"(?i)paint(?:ing)?\b|gemälde|cuadro|peinture|dipinto|pintura|पेंटिंग|油画|油絵|絵画"#),
                ("film", #"(?i)look old|vintage|retro|\balt aussehen|viejit|vieilli|レトロ|复古"#),
                ("sketch", #"(?i)sketch|pencil|drawing|zeichnung|bleistift|dibujo|boceto|dessin|croquis|disegno|schizzo|desenho|esboço|स्केच|鉛筆|スケッチ|素描|铅笔"#)],
        .voiceChange: [("robot", #"(?i)robot|roboter|robô|रोबोट|ロボット|机器人"#),
                ("chipmunk", #"(?i)chipmunk|squirrel|hörnchen|ardilla|écureuil|scoiattolo|esquilo|गिलहरी|リス|花栗鼠"#),
                ("monster", #"(?i)monst"#),
                ("alien", #"(?i)alien|außerird|extraterr|宇宙人|外星"#),
                ("giant", #"(?i)giant|riese|gigante|géant|巨人"#),
                ("helium", #"(?i)helium|higher|höher|aguda|aiguë|高く"#),
                ("oldman", #"(?i)old man|alter mann|anciano|vieil homme|vecchio|velho|おじ"#),
                ("baby", #"(?i)\bbaby\b|bebé|bébé"#),
                ("ghost", #"(?i)ghost|geist|fantasma|fantôme|幽霊|鬼"#),
                ("radio", #"(?i)\bradio\b"#),
                ("whisper", #"(?i)whisper|flüster|susurr|chuchot|sussurr"#),
                ("deep", #"(?i)deep|tief|grave|profond|gross[ao]|भारी|bhaari|低|低沉"#)],
        .rewrite: [("formal", #"(?i)polite|formal|professional|höflich|förmlich|professionell|educad|formel|poli\b|professionnel|gentile|educato|विनम्र|शिष्ट|प्रोफेशनल|丁寧|敬語|ビジネス|礼貌|正式"#),
                ("friendly", #"(?i)friendl|nicer|kind|warm|netter|freundlich|amable|simp[aá]tic|gentil|sympa|carin|प्यार|दोस्ताना|pyaar|感じよく|やわらか|やさしく|客气|亲切|温和"#),
                ("short", #"(?i)\bshort|kürzer|más corto|plus court|più corto|mais curto|短|छोटा"#)]]

    // Words that speak against a step that would do the reverse. Such a plan is never started, only offered.
    private static let keep = #"\b(keep|leave|stay|don'?t|without removing|behalt\w*|lass\w*|bleib\w*|deja|dejar|conserva|garde|gardez|laisse|lascia|tieni|mantieni|deixa|mant[eé]m|fica com|rakho|rehne)\b|रहने|रखो|残|そのまま|保留|留着|不要去|别去"#
    private static let off = #"\b(remove|take\w*|get rid|off|without|stop asking|not ask|unlock\w*|open\w*|no longer|any ?more|entfern\w*|l[oö]sch\w*|weg|ohne|entsperr\w*|aufheb\w*|kein\w*|sin|quita\w*|elimina\w*|desbloque\w*|enl[eè]ve\w*|retire\w*|supprime\w*|sans|d[eé]verrouill\w*|togli\w*|rimuovi\w*|senza|sblocca\w*|tira\w*|remova|sem|desbloqueia|hata\w*|nikal\w*|unlock)\b|हटा|निकाल|खोल|बिना|外|解除|なし|なく|消|去掉|取消|解锁|删|不要"#
    private static let pass = #"password|passwor|passcode|\bcode\b|passwort|contrase|clave|mot de passe|\bsenha\b|पासवर्ड|パスワード|鍵|ロック|密码|暗証"#
    private static let sound = #"\b(sound|audio|music|song|voice|ton|musik|sonido|audio|m[uú]sica|son|musique|suono|musica|som|awaa?z)\b|आवाज|音|声|声音"#
    private static let face = #"\b(faces?|people|gesichter|caras|visages|facce|volti|rostos|chehre)\b|चेहर|顔|脸"#
    private static let place = #"\b(location|place|gps|ort|standort|ubicaci[oó]n|lieu|position|posizione|luogo|localiza[cç][aã]o)\b|लोकेशन|位置|場所|地点"#
    private static let gone = #"\b(remove|removing|get rid|delete|mute|silence|kill|entfern\w*|l[oö]sch\w*|quita\w*|elimina\w*|borra\w*|enl[eè]ve\w*|supprime\w*|coupe|togli\w*|rimuovi\w*|elimina|tira|remova|apaga|hata\w*|band karo)\b|हटा|बंद|消|なく|去掉|删|关掉"#
    private static let size = #"\b(size|smaller|shrink\w*|compress\w*|quality|megabytes?|mb|kleiner|verkleiner\w*|größe|tamaño|reduc\w*|taille|r[eé]dui\w*|dimensione|ridu\w*|tamanho|diminu\w*)\b|साइज़|छोटा|小さく|サイズ|压缩|变小|大小"#
    private static let notWord = #"\b(don'?t|do not|never|without|not|nicht|ohne|no|sin|sans|ne|senza|não|sem|mat)\b|しないで|不要|别"#
    private static let onePic = #"\b(separate|own page|each page|one per page|a page each|not (?:one|a single) (?:picture|image)|einzeln|jede seite|por separado|cada p[aá]gina|s[eé]par[eé]|chaque page|separat\w*|ogni pagina)\b|अलग|別々|一枚ずつ|分开|每页"#
    private static func near(_ a: String, _ b: String, _ t: String) -> Bool { hit("(?:\(a)).{0,24}(?:\(b))|(?:\(b)).{0,24}(?:\(a))", t) }
    static func against(_ words: String, _ steps: [String]) -> Bool {
        let t = words.lowercased(), s = Set(steps)
        return s.contains("pdfLock") && near(off, pass, t) || s.contains("videoMute") && near(keep, sound, t) || s.contains("videoAudio") && near(gone, sound, t) || s.contains("hideSensitive") && near(keep, face, t) || s.contains("stripLocation") && (near(keep, place, t) || near(notWord, place, t)) || s.contains("shrinkImage") && (near(keep, size, t) || near(notWord, size, t)) || s.contains("@collage") && hit(onePic, t)
    }
}

extension Wish {
    // Chosen on sets 1 to 9 and the apart sentences, before any sealed set.
    private static let limit = 0.7, limitRulesSure = 0.9, low = 0.3
    private static let fetched: Set<String> = ["readText", "pdfText", "speechText", "videoAudio", "pageText", "cleanText"]
    private static func core(_ s: [String]) -> Set<String> { let c = s.filter { !fetched.contains($0) && $0 != "none" }; return Set(c.isEmpty ? Array(s.suffix(1)) : c) }

    /// The one place where the rules and the trained reader are weighed. Both the same: do it. They differ: the reader only when it's sure of the whole plan, the steps
    /// fit and nothing in the words speaks against it; otherwise one question with both as choices. A plan or tool outside `offered` never starts, and a question never starts an action.
    /// The reader's narrow role (next update): only when today's rules won't act (no plan, their own question,
    /// or the safety rule asks), the reader's plan becomes the highlighted first choice on the question page,
    /// unless the safety rule has any doubt about it (then the page stays neutral). It never acts on its own; nil means show the page as before.
    static let act = 0.9
    /// May the reader's plan go ahead by itself? Only when the words give the safety rule nothing to weigh and it is sure.
    /// What the learned check says is limited in this plan: empty unless it fired (limits >= limitsAt) and a limited step, or one sharing its topic, is planned.
    /// limits and limited come from OwnReader's Heard for the sentence alone (no file marks).
    static func limitedIn(_ words: String, _ steps: [String], limits: Double, limitsAt: Double, limited: [String]) -> [String] {
        if limits < limitsAt || SafetyGate.mainOnly(words, steps) { return [] }
        // the reader can't name what is limited: the topics the sentence mentions name it instead; with none, the whole plan counts as touched
        if limited.isEmpty { let tp = SafetyGate.topicSteps(words); return tp.isEmpty ? steps : steps.filter { tp.contains($0) } }
        let hot = SafetyGate.siblings(limited); return steps.filter { hot.contains($0) }
    }
    /// limitsFired: limitedIn(...) is not empty.
    static func readerActs(_ words: String, _ steps: [String], chance: Double, limitsFired: Bool) -> Bool { !limitsFired && SafetyGate.quiet(words, steps) && chance >= act }
    /// The gate for the next update: ask when the word lists OR the learned check fire.
    static func ask(_ words: String, _ steps: [String], limitsFired: Bool) -> Bool { limitsFired || SafetyGate.shouldAsk(words, steps) }
    static func firstChoice(_ words: String, rulesSteps: [String]?, rulesAsk: Bool, heard: Heard, limitsFired: Bool, limitsAt: Double) -> [String]? {
        if limitsFired || heard.limits >= limitsAt { return nil }   // the learned check fired at all (even about nothing in the plan): the neutral page, nothing highlighted
        if let b = rulesSteps, !rulesAsk, b != ["none"], !SafetyGate.shouldAsk(words, b) { return nil }
        guard let a = heard.plans.first?.filter({ $0 != "none" }), !a.isEmpty else { return nil }
        return SafetyGate.shouldAsk(words, a) || SafetyGate.touches(words, a) ? nil : a   // any doubt about the reader's plan: the neutral page, nothing highlighted
    }
    static func settle(_ rules: Wish, _ heard: Heard, offered: [String], asked: Bool) -> Wish {
        // The small sums, "open it" and reminders are the rules' own; so is anything the reader can't place.
        if rules.answer != nil || rules.sure && rules.want == .open { return rules }
        guard let a = heard.plans.first, !heard.nothing || heard.planChance >= limit else { return rules }
        if a == ["none"] { return rules.sure ? rules : Wish(want: .unclear, jobs: Array(offered.prefix(3)), cannot: rules.cannot) }
        let chain = heard.chains.first ?? nil, jobs = heard.jobs.sorted { $0.order < $1.order }.map { j in
            // The same job under several names: the first one this thing can go to.
            let l = j.id.split(separator: "|").map(String.init); return l.first(where: offered.contains) ?? l[0] }
        let ours = rules.plan.map { p in p.steps.map(\.block.rawValue) + (p.finish.map { [$0.kind == .mail ? "send-mail" : $0.kind == .message ? "send-message" : ""] } ?? []).filter { !$0.isEmpty } }
        let same = ours.map { core($0) == core(a) } ?? (jobs.count == 1 && rules.jobs.first == jobs[0])
        let allowed = offered.isEmpty || jobs.allSatisfy(offered.contains) || jobs.count > 1 && chain != nil
        let answers = jobs.allSatisfy(Wish.answers.contains)
        let need = rules.sure && !rules.jobs.isEmpty ? limitRulesSure : limit
        var w = Wish(want: heard.want == .unclear ? rules.want : heard.want, jobs: jobs.filter { offered.isEmpty || offered.contains($0) }, cannot: a.contains("none") ? rules.cannot : [])
        if allowed, !asked || answers, same && heard.planChance > 0 || heard.planChance >= need, a.count == 1 || chain != nil { w.sure = true; w.plan = chain; return w }
        // One short question: what the reader makes of it, then the rules' answer or the reader's second.
        let second = (rules.sure || heard.planChance < low) && !rules.jobs.isEmpty ? rules.jobs : heard.plans.dropFirst().first.map { $0.filter { $0.hasPrefix("tool-") || $0.hasPrefix("chain-") } } ?? rules.jobs
        for j in second + rules.jobs where !w.jobs.contains(j) && (offered.isEmpty || offered.contains(j)) { w.jobs.append(j) }
        w.jobs = Array(w.jobs.prefix(3)); w.plan = chain ?? rules.plan; return w
    }
}

import Foundation

/// "Describe it", the last check: every job the words name ends up in the tool, with the words' own settings, or is said
/// out loud as missing (Manan: "what gets built must match what the user described close to 100%… never silently build
/// something unrelated"). The rules in ChainPlanner stop at the first job they recognise, so "caption my video, cut it to
/// 20 seconds and keep it under 16 MB" came back as captions only. This reads the sentence again for each job, puts what
/// was dropped where it belongs, and names what no step can do. Pure; works on every phone.
enum PlanComplete {
    struct Done { var chain: Chain; var added: [Block] = []; var cannot: [String] = [] }

    /// The order jobs make sense in: change it, protect it, convert it, make it small last.
    private static let order: [Block] = [
        .videoTrim, .videoRotate, .videoVertical, .videoSpeed, .videoMute, .videoCaptions, .videoCelebrate, .videoStill, .videoGif, .videoLoop, .videoAudio, .videoShrink, .postTo,
        .cutout, .enhance, .hideSensitive, .artFilter, .watermark, .stamp, .stripLocation, .resizePhoto, .convertImage, .shrinkImage, .photoPdf,
        .pdfPages, .pdfText, .readText, .speechText, .pageText, .cleanText, .summarize, .translate, .rewrite, .actionItems, .textPdf, .readAloud, .pdfShrink, .pdfLock,
    ]

    static func finish(_ chain: Chain, ask: String) -> Done {
        let clean = " " + PlannerWords.tidy(ask).replacingOccurrences(of: "’", with: "'") + " "
        var d = Done(chain: chain)
        let meant = PlanOpposites.words(ask), wrong = PlanOpposites.meant(meant).reduce(into: Set<Block>()) { $0.formUnion($1.wrong) }
        d.chain = PlanOpposites.put(right: d.chain, meant)
        for want in wanted(clean, for: chain) where !wrong.contains(want.block) && !d.chain.steps.isEmpty && !d.chain.steps.contains(where: { $0.block == want.block }) {
            if let better = insert(want, into: d.chain) { d.chain = better; d.added.append(want.block) }
            else { d.cannot.append(want.block.title.prefix(1).lowercased() + want.block.title.dropFirst()) }
        }
        d.chain.steps = d.chain.steps.map { settle($0, ask: ask, clean: clean) }
        d.chain = PlanOpposites.put(right: d.chain, meant)
        d.cannot += beyond(clean)
        // What the picture was to show and no step makes: said in the person's own words, never left out in silence.
        if let from = chain.steps.first?.takes, [.image, .photoFile, .video].contains(from), chain.steps.allSatisfy({ ![.readText, .identify, .describe, .videoCelebrate].contains($0.block) }) { d.cannot += PlanOpposites.leftOver(meant) }
        return d
    }

    /// The step where it belongs, or anywhere it fits; nil when the tool can't take it at all.
    static func insert(_ s: ChainStep, into c: Chain) -> Chain? {
        guard let first = c.steps.first?.takes else { return nil }
        let rank = { (b: Block) in order.firstIndex(of: b) ?? order.count }
        let best = c.steps.firstIndex { rank($0.block) > rank(s.block) } ?? c.steps.count
        for at in [best] + (0...c.steps.count).reversed().filter({ $0 != best }) {
            var t = c; t.steps.insert(s, at: at)
            // Never changes what the tool starts from: a video tool stays a video tool.
            if t.steps[0].block.takes == first || (first == .photoFile && t.steps[0].block.takes == .image), ChainPlanner.validated(t)?.steps.count == t.steps.count { return t }
        }
        return nil
    }

    /// The jobs a sentence names, for a tool that starts from this kind of thing.
    static func wanted(_ s: String, for c: Chain) -> [ChainStep] {
        func has(_ w: [String]) -> Bool { w.contains { s.contains($0) } }
        func like(_ p: String) -> Bool { s.range(of: p, options: .regularExpression) != nil }
        guard let first = c.steps.first?.block else { return [] }
        let blocks = Set(c.steps.map(\.block))
        var out: [ChainStep] = []
        func want(_ b: Block, _ set: [String: String] = [:]) { if !out.contains(where: { $0.block == b }) { out.append(ChainStep(block: b, settings: set)) } }
        let small = has(["shrink", "smaller", "compress", "reduce the size", "file size"]) || like(#"\b(?:under|below|less than|max(?:imum)?|up to) ?\d+(?:\.\d+)? ?(?:mb|kb|megabyte|kilobyte)"#)
        let kb = ChainPlanner.number(near: ["kb", "kilobyte"], in: s), mb = ChainPlanner.number(near: ["mb", "megabyte"], in: s)

        if first.takes == .video {
            // A picture, a GIF or a sound made from the video ends the video's own jobs.
            let stays = blocks.isDisjoint(with: [.videoGif, .videoLoop, .videoStill, .videoAudio])
            if like(#"\b(?:first|last|cut (?:it )?(?:down )?to|trim (?:it )?(?:down )?to|only|just) ?(?:the )?(?:first |last )?\d+ ?(?:-| )?(?:s\b|sec|minute|min\b)"#) || has([" trim "]) { want(.videoTrim, trim(s)) }
            if has(["sideways", "upside down", "rotate"]) { want(.videoRotate, ["turn": has(["upside down"]) ? "flip" : has([" left"]) ? "left" : "right"]) }
            if has(["vertical", "9:16", " tall "]) { want(.videoVertical) }
            if has(["slow motion", "slow mo", "slow-mo", "slow it down"]) { want(.videoSpeed, ["speed": "slow"]) }
            else if has(["speed it up", "speed up", "sped up", "double speed", "fast forward"]) { want(.videoSpeed, ["speed": "fast"]) }
            if stays {
                if has(["mute", "no sound", "without sound", "without the sound", "remove the sound", "take the sound out", "silent"]) { want(.videoMute) }
                if has(["caption", "subtitle"]) { want(.videoCaptions) }
                if small || mb != nil { want(.videoShrink, ["mb": String(mb ?? (has(["whatsapp"]) ? 16 : 25))]) }
            }
        } else if first.takes == .image || first.takes == .photoFile, blocks.isDisjoint(with: words), c.gif != true, c.collage != true, c.flipbook != true, c.versus != true {
            if has(["remove background", "remove the background", "cut out the background", "white background", "transparent background"]) { want(.cutout) }
            if has(["sharpen", "enhance", "brighten", "brighter", "look better", "better quality"]) { want(.enhance) }
            if like(#"\b(?:blur|hide|cover|black out|redact|censor)\b.{0,24}\b(?:face|number|plate|address|detail|name|card)"#) { want(.hideSensitive) }
            if has(["watermark"]) { want(.watermark, ["text": "For verification only"]) }
            if has(["location", " gps", "metadata", "where it was taken", "where i took"]) { want(.stripLocation) }
            if let r = s.range(of: #"\b(?:to|as|into|in) (?:an? )?(?:png|jpe?g|heic)\b"#, options: .regularExpression) {
                want(.convertImage, ["format": s[r].contains("png") ? "PNG" : s[r].contains("heic") ? "HEIC" : "JPG"])
            }
            if like(#"\b\d{2,4} ?(?:x|×|by) ?\d{2,4}\b"#) { want(.resizePhoto, ["size": "600x600"]) }
            else if like(#"\b(?:crop|cut|make)\b.{0,24}\bsquare\b"#) { want(.resizePhoto, ["size": "1080x1080"]) }
            if small || mb != nil || kb != nil { want(.shrinkImage, ["mb": kb.map { String(Double($0) / 1000) } ?? String(mb ?? 2)]) }
            if like(#"\b(?:to|as|into|in|make|save as) (?:an? |one |a single )?pdf\b"#) { want(.photoPdf) }
        } else if first.takes == .pdf, blocks.isDisjoint(with: words) {
            if like(#"\bfirst page\b"#) { want(.pdfPages, ["pages": "1"]) }
            if has(["password", " lock", "encrypt"]) { want(.pdfLock, ["password": ""]) }
            if small || mb != nil { want(.pdfShrink, ["mb": String(mb ?? 5)]) }
        }
        // Words out: what's done with them next.
        if c.steps.last?.block.gives == .text, blocks.isDisjoint(with: [.scamCheck, .priceCompare, .identify, .describe, .pullReceipt, .addToList]) {
            if has(["summar", "key points", "short version", "gist"]) { want(.summarize, ["sentences": "3"]) }
            if has(["translat"]) || language(s, only: "into") != nil { want(.translate, ["to": language(s) ?? "en"]) }
            if has(["more formal", "more polite", "friendlier", "rewrite", "reword", "rephrase"]) { want(.rewrite, ["style": has(["formal", "polite", "professional"]) ? "formal" : has(["friendl"]) ? "friendly" : "clear"]) }
            if like(#"\b(?:to|as|into|in|make|save as|save it as) (?:an? |one )?pdf\b"#) { want(.textPdf) }
            if has(["read aloud", "read it aloud", "out loud", "read it to me", "listen to it"]) { want(.readAloud) }
        }
        return out
    }
    private static let words: Set<Block> = [.readText, .speechText, .pdfText, .pageText, .readCode, .describe, .identify]

    /// The language to end up in: "into Spanish", "to French", else "in English" — never the one it's coming "from".
    static func language(_ s: String, only: String? = nil) -> String? {
        for how in only.map({ [$0] }) ?? ["into", "to", "in"] {
            if let l = ChainText.languages.last(where: { s.range(of: "\\b\(how) (?:the )?\($0.name.lowercased())\\b", options: .regularExpression) != nil }) { return l.code }
        }
        return nil
    }

    static func trim(_ s: String) -> [String: String] {
        var secs = 30
        if let r = s.range(of: #"\d+ ?-?(?:s\b|sec|minute|min\b)"#, options: .regularExpression), let n = Int(s[r].prefix { $0.isNumber }) { secs = s[r].contains("m") ? n * 60 : n }
        return ["side": s.range(of: #"\blast\b|\bthe end\b"#, options: .regularExpression) != nil ? "last" : "first", "secs": String(max(1, secs))]
    }

    /// A step's settings from the person's own words: what the watermark says, the exact size, the country, the length.
    static func settle(_ step: ChainStep, ask: String, clean s: String) -> ChainStep {
        var st = step
        switch st.block {
        case .watermark:
            if let w = saying(ask) { st.settings["text"] = w }
        case .resizePhoto:
            if let r = s.range(of: #"\b\d{2,4} ?(?:x|×|by) ?\d{2,4}\b"#, options: .regularExpression) {
                let n = s[r].split { !$0.isNumber }.map(String.init)
                // 35×45 on its own is millimetres: the passport size the app already knows.
                if n.count == 2 { st.settings["size"] = n == ["35", "45"] ? "413x531" : "\(n[0])x\(n[1])" }
                if ChainImage.pixels(st.settings["size"] ?? "") == nil { st.settings["size"] = "600x600" }
            }
        case .passportPhoto:
            if let spec = PassportPhoto.specs.first(where: { p in
                let country = p.name.lowercased().components(separatedBy: " passport").first ?? ""
                return country.count >= 2 && s.range(of: "\\b\(NSRegularExpression.escapedPattern(for: country))\\b", options: .regularExpression) != nil
            }) { st.settings["country"] = spec.id }
        case .videoTrim: st.settings.merge(trim(s)) { old, new in s.range(of: #"\d+ ?-?(?:s\b|sec|minute|min\b)"#, options: .regularExpression) != nil ? new : old }
        case .speechText:
            if let l = ChainText.languages.first(where: { s.range(of: "\\b(?:in|from|speaking|spoken) \($0.name.lowercased())\\b", options: .regularExpression) != nil }), !s.contains("translat") { st.settings["lang"] = l.code }
        default: break
        }
        return st
    }

    /// The words after "saying", "that says", "with the words", or in quotes.
    static func saying(_ ask: String) -> String? {
        for p in [#"["“]([^"”]{2,60})["”]"#, #"(?i)\b(?:saying|that says|which says|says|that reads|with the words?|with the text)\s+(.{2,60}?)(?=\s+(?:and|then|so|before|on it|to it)\b|[,.;]|$)"#] {
            guard let re = try? NSRegularExpression(pattern: p), let m = re.firstMatch(in: ask, range: NSRange(ask.startIndex..., in: ask)), let r = Range(m.range(at: 1), in: ask) else { continue }
            let w = ask[r].trimmingCharacters(in: .whitespacesAndNewlines)
            if !w.isEmpty { return w.prefix(1).uppercased() + w.dropFirst() }
        }
        return nil
    }

    /// Things people ask for that no step can do yet, said as the person would.
    private static let notYet: [(label: String, pattern: String)] = [
        // Jobs a tool of Tenzy's own does: said with its name, never passed off with a step that does something else.
        ("making a sound file smaller (Compress Audio does that)", #"\b(?:shrink|compress|smaller|reduce)\b.{0,30}\b(?:recordings?|audio|songs?|sound file|voice (?:memo|note)s?|mp3|podcast)\b|\b(?:recordings?|audio|songs?|voice (?:memo|note)s?|mp3|podcast)\b.{0,20}\b(?:smaller|shrink|compress)\b"#),
        ("cutting out silences (Trim & Fade does that)", #"\b(?:trim|cut|remove|take|delete)\b.{0,24}\b(?:silences?|pauses|dead air|gaps)\b"#),
        ("making a zip (Make a Zip does that)", #"\bzip\b(?! ?code)"#),
        ("renaming files", #"\brename\b"#),
        ("adding page numbers", pageNumbers),
        ("making an MP3 (you get an M4A, which plays almost everywhere)", #"\b(?:to|into|as|make|save) (?:an? )?mp3\b"#),
        ("adding music", #"\b(?:add|put|with) (?:some |my |a )?(?:background )?(?:music|song)\b"#),
        ("cropping", #"\bcrop\b(?!.{0,24}\bsquare\b)"#),
        ("joining videos", #"\b(?:join|merge|combine|stitch) (?:\w+ ){0,3}(?:videos|clips?)\b"#),
        ("removing a person or an object", #"\b(?:remove|erase|delete|take out) (?:the |a |that |this )?(?:person|people|man|woman|object|stranger|photobomb\w*|wire|pole)"#),
        ("swapping or changing a face", #"\b(?:face ?swap|swap (?:the |our |my )?faces?|make me (?:look )?(?:older|younger)|add a (?:beard|moustache|mustache|hat))\b"#),
        ("filling in a form", #"\bfill (?:in|out) (?:a |the |my |this )?(?:form|application)\b"#),
        ("printing", #"\bprint (?:out )?(?:it|them|this|the|my|these|\d+)\b(?!.{0,24}\bacross\b)"#),
        ("making a phone call", #"\b(?:call|phone|ring) (?:my|the|him|her|them)\b"#),
        ("posting by itself", #"\b(?:automatically|auto) ?-?(?:post|upload|publish)"#),
        ("saving to a cloud service", #"\b(?:upload|save|send|copy) (?:it |them |this )?(?:in|on|to) (?:my )?(?:dropbox|google drive|onedrive|notion|slack)\b"#),
        ("turning speech into a different person's voice", #"\bclone (?:my|a|the) voice\b"#),
    ]
    static let pageNumbers = #"\bpage numbers?\b.{0,16}\b(?:to|on|in|onto)\b|\b(?:add|put|insert) page numbers?\b|\bnumber (?:the |my |all )*pages\b"#
    /// Jobs that are the whole request: without them nothing useful is left to build.
    static func hopeless(_ s: String) -> Bool { !Set(beyond(s)).isDisjoint(with: ["renaming files", "adding page numbers", "making a phone call"]) }
    static func beyond(_ s: String) -> [String] {
        let more = PlanOpposites.said(s.replacingOccurrences(of: "’", with: "'"))
        return notYet.filter { s.range(of: $0.pattern, options: .regularExpression) != nil }.map(\.label) + more
    }
}

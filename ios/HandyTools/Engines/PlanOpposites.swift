import Foundation

/// "Describe it" and words that ask for the opposite of a step. 23 Dec, from the Android check: "take the password off a pdf and shrink it" built
/// a tool that shrinks the PDF and LOCKS it, because the word "password" was all that was looked at. For each step there's what undoing it, or
/// not wanting it, sounds like: the step then never gets in, and what no step can do is said. The last part reads what's left over in a request
/// about a picture ("on a beach"), so nothing that was said is quietly left out.
enum PlanOpposites {
    struct Rule {
        /// How the opposite is asked for, on the tidied English sentence with a space at each end.
        let ask: String
        /// Unless this is said too ("take the old password off and set a new one").
        var unless: String? = nil
        /// The steps that would do the wrong thing.
        let wrong: Set<Block>
        /// What Tenzy says it can't do. nil: leaving the step out is all that was wanted.
        var say: String? = nil
    }
    private static let off = "(?:remove|removing|take (?:off|out|away)|get rid of|strip|delete|drop|clear|undo|lose|erase)"
    private static func undo(_ x: String) -> String { #"\b\#(off) (?:\w+ ){0,3}(?:\#(x))\b|\btake (?:\w+ ){0,3}(?:\#(x)) (?:\w+ )?(?:off|out|away)\b|\b(?:\#(x)) (?:off|gone|removed)\b"# }
    private static func not(_ x: String) -> String { #"\b(?:don't|do not|dont|no|without|never|not) (?:\w+ ){0,3}(?:\#(x))\b"# }

    static let rules: [Rule] = [
        // A locked PDF asks for its password when it's picked, and what the tool makes from it has none: only the lock mustn't get in.
        Rule(ask: undo("passwords?|lock|protection|encryption") + #"|\bunlock\b|\bdecrypt\w*\b|\b(?:doesn't|does not|don't) (?:need|ask for|want) (?:a |the |its )?password|(?<!open )(?<!opened )(?<!open it )\bwithout (?:\w+ )?(?:the |its |needing |asking )?(?:a )?password"#,
             unless: #"\b(?:add|put|set|new|different|another)\b (?:\w+ ){0,3}password"#, wrong: [.pdfLock]),
        Rule(ask: #"\bunmute\b|\b(?:add|put|bring|give)\b (?:\w+ ){0,3}(?:sound|audio|voice ?over|narration)\b(?! (?:off|file))|\bturn (?:the |its )?(?:sound|audio|volume) (?:on|up)\b|\bturn up\b|\blouder\b"#, wrong: [.videoMute, .videoAudio], say: "adding sound to a video, or turning it up"),
        Rule(ask: #"\b(?:but|and|still|please) keep(?:ing)? (?:the |its )?(?:sound|audio)\b|\bkeep (?:the |its )?(?:sound|audio) on\b|\b(?:don't|do not|dont) (?:mute|remove the (?:sound|audio))\b"#, wrong: [.videoMute, .videoAudio]),
        Rule(ask: #"\b(?:add|put|give|change|swap|replace)\b (?:\w+ ){0,4}background\b(?! (?:music|sound|(?:to|with) (?:white|transparent|nothing)|white|transparent))"#, unless: #"\b(?:white|transparent|plain) background|background (?:(?:to|with) )?(?:white|transparent)"#, wrong: [.cutout], say: "putting another background behind it (Put Me In has painted scenes)"),
        Rule(ask: #"\bblur\w*\b (?:\w+ ){0,2}background\b"#, wrong: [.cutout, .hideSensitive], say: "blurring the background"),
        Rule(ask: #"\b(?:unblur|uncover|reveal|unhide)\b|\bremove (?:the )?(?:blur|black bars?|boxes)\b|\bshow (?:the |my |all |every )*(?:faces?|plates?|numbers?|hidden)\b"#, wrong: [.hideSensitive, .emojiFaces], say: "bringing back what was blurred or covered"),
        Rule(ask: not("blur|hide|cover|redact|black out") + #"|\bkeep (?:the |all |my )?faces? (?:visible|clear|as)"#, wrong: [.hideSensitive, .emojiFaces]),
        Rule(ask: #"\b(?:add|put|write|show|stamp) (?:\w+ ){0,3}(?:location|gps)\b"#, wrong: [.stripLocation], say: "adding a location to a photo"),
        Rule(ask: #"\b(?:keep|leave|save) (?:the |its |my )?(?:location|gps)\b(?! (?:private|secret|out|off|hidden))|\b(?:don't|do not|dont) (?:remove|strip|take out|delete) (?:the |my |its )?(?:location|gps)"#, wrong: [.stripLocation]),
        Rule(ask: undo("watermarks?|copyright"), wrong: [.watermark], say: "removing a watermark"),
        Rule(ask: not("watermark"), wrong: [.watermark]),
        Rule(ask: undo("captions?|subtitles?"), wrong: [.videoCaptions], say: "removing captions that are part of the picture"),
        Rule(ask: not("captions?|subtitles?"), wrong: [.videoCaptions]),
        Rule(ask: undo("signatures?|stamps?"), wrong: [.stamp], say: "removing a signature or a stamp"),
        Rule(ask: undo("stickers?|emojis?"), wrong: [.sticker, .emojiFaces, .emojiMosaic], say: "removing stickers or emoji"),
        Rule(ask: #"\b(?:enlarge|upscale|blow up)\b|\b(?:make|get|want)\b (?:\w+ ){0,4}(?:bigger|larger)\b|\bincrease (?:\w+ ){0,3}(?:size|resolution)\b|\btoo small\b"#, unless: #"\b(?:shrink|smaller|compress|under \d|too big|too large)\b"#, wrong: [.shrinkImage, .videoShrink, .pdfShrink], say: "making it bigger"),
        Rule(ask: #"\bcolou?ri[sz]e\b|\b(?:add|put|bring back) (?:the |some )?colou?rs?\b|\b(?:in|into|to) (?:full )?colou?r\b"#, wrong: [.artFilter], say: "colouring a black and white photo"),
        Rule(ask: #"\b(?:to|into|in|as)\b (?:a |an )?(?:\w+ )?(?:landscape|horizontal|widescreen|16:9)\b|\b(?:make|turn|flip) (?:it|this|that|my (?:video|clip)|the (?:video|clip)|this (?:video|clip)|my vertical video) (?:landscape|horizontal|wide(?:screen)?)\b(?! (?:video|clip|movie|film|photo|picture))"#, wrong: [.videoVertical], say: "making a tall video wide"),
        Rule(ask: #"\b(?:darken|darker)\b"#, wrong: [.enhance], say: "making a photo darker"),
        // The trim step keeps the first or the last seconds: taking those off is the other way round.
        Rule(ask: cutOff, unless: #"\bas (?:its|their|a) (?:own|separate)|\bkeep\b|\bon its own\b"#, wrong: [.videoTrim, .pdfPages], say: "taking the start or the end off and keeping the rest"),
    ]
    private static let cutOff = #"\b(?:remove|cut off|cut out|chop off|take off|take out|delete|skip|drop|lose|get rid of|trim off) (?:the |its |my )?(?:\w+ )?(?:first|last|start|beginning|ending|end|intro)\b|\b(?:cut|trim|chop|take) (?:the )?(?:first|last|start|beginning|end)\b (?:\w+ ){0,3}(?:off|out)\b|\b(?:without|except|but not) (?:the )?(?:first|last)\b"#
    /// Opening a zip is File Opener's; it was offered "Make a Zip".
    static let unzip = #"\b(?:unzip|uncompress|decompress)\w*\b|\b(?:extract|open|unpack) (?:\w+ ){0,3}zip\b"#

    private static func like(_ s: String, _ p: String) -> Bool { s.range(of: p, options: .regularExpression) != nil }
    /// The sentence as the rules read it.
    static func words(_ ask: String) -> String { " " + PlannerWords.tidy(PlanReader.english(ask)).replacingOccurrences(of: "’", with: "'") + " " }
    static func meant(_ s: String) -> [Rule] { rules.filter { r in like(s, r.ask) && !(r.unless.map { like(s, $0) } ?? false) } }

    /// The tool without the steps that would do the opposite, and with "faster" and "split" the way they were said.
    static func put(right c: Chain, _ s: String) -> Chain {
        let wrong = meant(s).reduce(into: Set<Block>()) { $0.formUnion($1.wrong) }
        var c = c; c.steps.removeAll { wrong.contains($0.block) }
        let quick = like(s, #"\b(?:speed (?:\w+ ){0,4}up|faster|fast forward)\b"#), slow = like(s, #"\bslow (?:\w+ ){0,3}down\b|\bslower\b"#)
        if quick != slow { for i in c.steps.indices where c.steps[i].block == .videoSpeed && (c.steps[i].settings["speed"] == "slow") == quick { c.steps[i].settings["speed"] = quick ? "fast" : "slow" } }
        // "Split the merged PDF": what's asked is the splitting.
        if like(s, #"\b(?:split|separate|divide|take apart|break up|unmerge)\b"#), !like(s, #"\b(?:merge|join|combine)\b"#) { c.combine = nil }
        return c
    }
    static func said(_ s: String) -> [String] { meant(s).compactMap(\.say) }

    // MARK: What's left over

    private static let scene = #"\b(?:put|place|make|show|move|turn|have|get|create|want|add|draw|sticker|cartoon|photo|picture|image|meme|comic|me|him|her|us)\b (?:[\w']+ ){0,8}?((?:on|at|inside|under|over|behind|beside|riding|wearing|holding|next to|in front of|near|in|with|(?<!sound )(?<!voice )(?<!talk )(?<!speak )like) (?:a|an|the) ((?:[a-z]+ ){0,2}?[a-z]+))(?= (?:and|then|so|for|to|with|please|from|that)\b|[,.;!?]|\s*$)|\b(?:put|make|show|turn|get|sticker|cartoon|photo|picture)\b (?:[\w']+ ){0,8}?((?:in (?:outer )?space|underwater|on fire|on mars|in the snow))\b"#
    private static let added = #"\b(?:add|draw|insert|paste|put) ((?:a|an|some|two|three|more) ((?:[a-z]+ )?[a-z]+)) (?:on|to|in|into|onto|over|behind|next|above|around)\b"#
    private static let usual: Set<String> = Set("it this that box top time one row way app group chat phone file folder same bottom corner middle side size store shop web internet item everything lot few garden shelf form purchase product voicemail new nice good best right back day end border frame filter line password copy version page name title logo thing bit little smiley smile song music tune track".split(separator: " ").map(String.init))
    /// What a request about a picture asks to see in it that no step makes: "on a beach", "a rainbow".
    static func leftOver(_ s: String) -> [String] {
        var out: [String] = []
        func look(_ p: String, whole: [Int], noun: Int) {
            guard let re = try? NSRegularExpression(pattern: p) else { return }
            for m in re.matches(in: s, range: NSRange(s.startIndex..., in: s)) {
                let words = Range(m.range(at: noun), in: s).map { s[$0].split(separator: " ").map(String.init) } ?? []
                guard !words.contains(where: { w in PlannerWords.vocab.contains(w) || usual.contains(w) || (w.hasSuffix("s") && PlannerWords.vocab.contains(String(w.dropLast()))) }) else { continue }
                if let r = whole.lazy.compactMap({ m.range(at: $0).location == NSNotFound ? nil : Range(m.range(at: $0), in: s) }).first { let t = "“" + s[r] + "”"; if !out.contains(t) { out.append(t) } }
            }
        }
        look(scene, whole: [1, 3], noun: 2); look(added, whole: [1], noun: 2)
        return out
    }
}

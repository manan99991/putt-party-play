import Foundation

/// "Describe it" honesty check. Reads what a request actually needs (reminders, a spreadsheet, a photo to start
/// from, weather…), checks a planned tool against it, and says plainly what's covered, what isn't, and when
/// Tenzy already has a full tool that does the job better. Pure and unit-tested — the planner uses it to throw
/// out a plan that doesn't match the request, and the editor uses it to warn instead of pretending.
enum PlanCheck {
    enum Need: String, CaseIterable {
        // Things a custom tool can do
        case tasks, reminders, calendar, spreadsheet, email, message, translate, summary, pdfOut
        case photoIn, videoIn, audioIn, pdfIn
        case schedule
        // Things a custom tool can't do (yet) — a full Tenzy tool may (contacts → the Contacts tool)
        case weather, maps, web, money, contactsIn, backup

        var label: String {
            switch self {
            case .tasks: return "a to-do list"
            case .reminders: return "reminders"
            case .calendar: return "calendar events"
            case .spreadsheet: return "a spreadsheet"
            case .email: return "sending an email"
            case .message: return "sending a message"
            case .translate: return "translating"
            case .summary: return "a summary"
            case .pdfOut: return "a PDF"
            case .photoIn: return "starting from a photo"
            case .videoIn: return "starting from a video"
            case .audioIn: return "starting from a recording"
            case .pdfIn: return "starting from a PDF"
            case .weather: return "weather"
            case .maps: return "maps and directions"
            case .web: return "looking things up online"
            case .money: return "payments or bank accounts"
            case .schedule: return "running on a schedule"
            case .contactsIn: return "your address book"
            case .backup: return "backing up"
            }
        }
        var supported: Bool { ![.weather, .maps, .web, .money, .contactsIn, .backup].contains(self) }
    }

    private static let words: [Need: [String]] = [
        .tasks: ["to do", "to-do", "todo", "task", "tasks", "things i need to do", "need to do", "organize my day", "organise my day",
                 "plan my day", "my day", "checklist", "chores", "errands"],
        .reminders: ["remind", "reminder", "reminders", "alert me", "alarm", "nudge me", "notify me", "don't forget", "dont forget"],
        .calendar: ["calendar", "event", "appointment", "meeting invite"],
        .spreadsheet: ["spreadsheet", "excel", "csv", "table", "sheet"],
        .email: ["email it", "email them", "email to", "send an email", "by email", "mail it", "via email", "email me", "mail me",
                 "email a copy", "email the", "email my", "to my email", "over email"],
        .message: ["text it", "message it", "send a message", "imessage", "whatsapp it"],
        .translate: ["translat"],
        .summary: ["summar", "gist", "key points", "tl;dr", "shorten"],
        .pdfOut: ["into a pdf", "to pdf", "as a pdf", "make a pdf", "into one pdf"],
        .photoIn: ["photo", "picture", "image", "screenshot", "scan", "receipt", "camera", "selfie", "poster", "flyer", "whiteboard",
                   "card", "menu", "sign", "document", "page", "snap", "pic", "foto", "meme", "sticker", "gif", "slideshow", "collage"],
        .videoIn: ["video", "clip", "movie", "footage"],
        .audioIn: ["recording", "voice memo", "audio", "podcast"],
        .pdfIn: ["pdf"],
        .weather: ["weather", "forecast", "rain", "temperature"],
        .maps: ["directions", "near me", "nearby", "route", "navigate", "map"],
        .web: ["search the web", "look up online", "online price", "google it", "browse"],
        .money: ["pay ", "payment", "bank", "transfer money", "stock price"],
        .schedule: ["every day", "every week", "every month", "every year", "every morning", "every evening", "every night",
                    "every monday", "every tuesday", "every wednesday", "every thursday", "every friday", "every saturday", "every sunday",
                    "daily", "weekly", "monthly", "yearly", "each day", "each week", "each month", "on weekdays", "every weekday"],
        .contactsIn: ["my contacts", "all contacts", "all my contacts", "contact list", "address book", "phone book", "phonebook",
                      "those contacts", "the contacts", "contacts to be", "contacts backed"],
        .backup: ["back up", "backup", "backed up", "back-up", "keep a copy", "safe copy"],
    ]

    static func needs(_ ask: String) -> [Need] {
        let s = " " + ask.lowercased().replacingOccurrences(of: "’", with: "'") + " "
        var out: [Need] = []
        for n in Need.allCases {
            guard let ws = words[n] else { continue }
            if ws.contains(where: { w in
                s.range(of: "(?<![a-z])\(NSRegularExpression.escapedPattern(for: w))", options: .regularExpression) != nil
            }) { out.append(n) }
        }
        // "every 120 days", "after 3 weeks", "every 2 hours": a schedule said with a number.
        if !out.contains(.schedule), s.range(of: #"(every|after|each) \d+ ?(minute|hour|day|week|month|year)s?"#, options: .regularExpression) != nil {
            out.append(.schedule)
        }
        // "a PDF" said as the thing you end up with isn't a PDF you start from.
        if out.contains(.pdfOut) { out.removeAll { $0 == .pdfIn } }
        // An address book request isn't a business card photo.
        if out.contains(.contactsIn), !s.contains("business card"), !s.contains("photo"), !s.contains("picture") { out.removeAll { $0 == .photoIn } }
        return out
    }

    static func covers(_ n: Need, _ c: Chain) -> Bool {
        let blocks = Set(c.steps.map(\.block))
        let start = c.steps.first?.takes
        switch n {
        case .tasks: return blocks.contains(.actionItems)
        case .reminders: return blocks.contains(.actionItems) || blocks.contains(.calendarEvent) || blocks.contains(.returnBy) || c.schedule != nil
        case .calendar: return blocks.contains(.calendarEvent)
        case .spreadsheet: return !blocks.isDisjoint(with: [.makeTable, .expenseRow, .addToList])
        case .email: return c.finish?.kind == .mail
        case .message: return c.finish?.kind == .message
        case .translate: return blocks.contains(.translate)
        case .summary: return blocks.contains(.summarize)
        case .pdfOut: return !blocks.isDisjoint(with: [.photoPdf, .textPdf]) || c.combine == true
        case .photoIn: return start == .image || start == .photoFile
        case .videoIn: return start == .video
        case .audioIn: return start == .audio || blocks.contains(.videoAudio)
        case .pdfIn: return start == .pdf
        case .schedule: return c.schedule != nil
        case .weather, .maps, .web, .money, .contactsIn, .backup: return false
        }
    }

    /// The tool starts from a kind of thing the request never mentions (a photo, when only text was talked about).
    static func startConflict(_ ask: String, _ c: Chain) -> Bool {
        guard let start = c.steps.first?.takes else { return false }
        let n = Set(needs(ask))
        // The full reading found the same kind of thing to start from ("which mushroom is this" never says "photo").
        let r = PlanReader.read(PlannerWords.tidy(PlanReader.english(ask)))
        if let steps = PlanReader.steps(r), steps.first?.takes == start { return false }
        // The address book isn't a photo, a video or a file someone picks: any tool that starts from one is wrong.
        if n.contains(.contactsIn), !n.contains(.photoIn) { return true }
        switch start {
        case .image, .photoFile: return !n.contains(.photoIn) && (n.contains(.tasks) || n.contains(.reminders) || n.isDisjoint(with: [.translate, .summary, .pdfOut, .spreadsheet]))
                                       && !n.isEmpty
        case .video: return !n.contains(.videoIn) && !n.isEmpty
        case .audio: return !n.contains(.audioIn) && !n.contains(.videoIn) && !n.isEmpty
        case .pdf: return !n.contains(.pdfIn) && !n.isEmpty
        case .text, .file: return false
        }
    }

    /// How well a tool matches what was asked: needs met, minus the ones it misses, minus a lot for starting
    /// from the wrong kind of thing. Used to choose between the rules' plan and the model's.
    static func score(_ ask: String, _ c: Chain) -> Int {
        let n = needs(ask).filter(\.supported)
        let met = n.filter { covers($0, c) }.count
        return met * 2 - (n.count - met) - (startConflict(ask, c) ? 5 : 0)
    }

    static func missing(_ ask: String, _ c: Chain) -> [Need] {
        needs(ask).filter { !covers($0, c) }
    }

    // MARK: - A full tool that already does this

    /// `days`: a schedule the sentence named, handed to the tool so it opens already set up. `action`: the button's
    /// words when it does more than open the tool. `offerBuild`: false when no custom tool could do this job, so
    /// "Build my own tool anyway" would only build something unrelated.
    struct BuiltIn: Equatable {
        let id: String; let name: String; let why: String
        var days: Int? = nil
        var action: String? = nil
        var offerBuild = true
        /// An autorun to switch on (SmartRuns.Kind raw value) when this opens My stuff › autoruns.
        var autorun: String? = nil
        /// What was asked for and no tool does: said above the closest tool, which keeps its own name.
        var cannot: String? = nil
    }

    static func builtIn(_ ask: String) -> BuiltIn? {
        let s = " " + ask.lowercased().replacingOccurrences(of: "’", with: "'") + " "
        func has(_ ws: [String]) -> Bool { ws.contains { s.contains($0) } }
        let n = Set(needs(ask))
        // 28 Nov (Manan): "I want my contacts to be backed up after 120 days. Send me a copy of those contacts via email"
        // built "Turn a business card into a contact" — the word "contact" was all the rules saw. Backing up the
        // address book is the Contacts tool's job (dated copy on a schedule, a reminder each time, email in one tap);
        // a custom tool can't read the address book at all, so nothing else is offered.
        let addressBook = has([" contacts", "contact list", "address book", "phone book", "phonebook", "my contact"])
        let keepACopy = has(["back up", "backup", "backed up", "back-up", "copy of", "a copy", "export", "save all", "save my",
                             "keep a copy", "safe copy", "send me", "email me", "mail me", "save them", "download",
                             "send my", "share my", "send all", "share all"])
        if addressBook, keepACopy, !has(["business card", " card", "photo", "picture", "scan", "signature", " qr", "screenshot"]) {
            let d = everyDays(s)
            // "send my contacts to my wife", "export all my contacts": the Contacts tool itself, not a schedule.
            if d == nil, !has(["back up", "backup", "backed up", "back-up", "keep a copy", "safe copy"]) {
                return BuiltIn(id: "contacts", name: "Contacts",
                               why: "Pick the contacts you want — all of them or just some — then send them, save them as a spreadsheet or back them up.",
                               offerBuild: false)
            }
            let when = d.map { $0 == 1 ? "every day" : "every \($0) days" } ?? "on the schedule you pick"
            return BuiltIn(id: "contacts", name: "Contacts backup",
                           why: "Backs up all your contacts \(when) to Files, then reminds you so you can email yourself the copy in one tap. (iPhone apps can't send email on their own, so the last tap is yours.)",
                           days: d, action: d == nil ? "Set up contacts backup" : "Back up \(when)", offerBuild: false)
        }
        // 5 Dec (Manan): "every 24 hours, scan the pictures I've taken, find the receipts and push each one into today's
        // expenses sheet" — said it "can't run on a schedule". That's exactly the receipts autorun: it looks through the
        // day's photos and PDFs each evening, picks out receipts and adds them after a quick look.
        let receipts = has(["receipt", "expense", "bill i paid", "bills i paid"])
        let sheet = has(["sheet", "spreadsheet", "expense", "excel", "csv", "log", "track"])
        let onItsOwn = n.contains(.schedule) || has(["24 hours", "every day", "each day", "daily", "every night", "every evening", "each night", "each evening",
                                                    "automatically", "on its own", "by itself", "pictures i've taken", "pictures i took",
                                                    "photos i've taken", "photos i took", "camera roll"])
        if receipts, sheet, onItsOwn {
            return BuiltIn(id: "smartruns", name: "New receipts into my expense sheet",
                           why: "Every evening Tenzy looks through your new photos and PDFs, picks out the receipts that aren't in your expense sheet yet, and adds each one — shop, date, total and tax — after you give it a quick look.",
                           action: "Switch it on", autorun: "receipts")
        }
        if has(["medicine", "medication", "meds", " pill", "pills", "dose", "tablet"]), n.contains(.reminders) || has(["take my", "schedule"]) {
            return BuiltIn(id: "medreminder", name: "Med Reminders", why: "Reminds you at each dose time, with Taken / Snooze right from the alert, and keeps a log.")
        }
        // The same whole ideas as Android, in the same order.
        let said = " " + PlannerWords.tidy(PlanReader.english(ask)).replacingOccurrences(of: "\u{2019}", with: "'") + " "
        if let w = whole.first(where: { w in w.ideas.contains { Rx.of($0).hit(said) } }), let id = ToolRoutes.id(w.route) { return tool(id) }
        // Jobs that only a full Tenzy tool does (no set of steps can): said in plain words, they open that tool.
        if let hit = fullTools.first(where: { t in t.phrases.contains { s.contains($0) } }) {
            return BuiltIn(id: hit.id, name: hit.name, why: hit.why, offerBuild: false)
        }
        // A to-do list from a photo, a recording or a PDF is a custom tool's job (read it, list the tasks); Untangle plans
        // a day from what you type (28 Nov: "turn my whiteboard photo into a to do list" was sent to Untangle).
        if (n.contains(.tasks) && n.isDisjoint(with: [.photoIn, .audioIn, .videoIn, .pdfIn]) && !Rx.of(#"\b(?:from|out of) (?:this|my|a|the|these) .{0,16}\b(?:list|notes?|letter|page|board|text|e-?mail|message)\b"#).hit(said)) || (n.contains(.reminders) && !n.contains(.photoIn) && !n.contains(.calendar)) || has(["overwhelmed", "organize my", "organise my", "plan my", "schedule my day"]) {
            return BuiltIn(id: "untangle", name: "Untangle",
                           why: "Turns everything on your plate into a timed plan for your day — around how you feel — with a check-in as each step starts and every task added to Reminders with alerts.")
        }
        if has(["meeting notes", "record a meeting", "record my meeting"]) || Rx.of(#"\bminutes of (?:a |the |my |our |this |that )?(?:\w+ )?(?:meeting|call|discussion|session)\b"#).hit(s) {
            return BuiltIn(id: "meetingnotes", name: "Meeting Notes", why: "Records the meeting, writes it out by speaker and pulls out the action items.")
        }
        if has(["best photo", "best picture", "better photos", "take a photo of the sunset", "camera settings"]) {
            return BuiltIn(id: "procam", name: "Pro Camera", why: "Picks the best camera settings for what you're pointing at.")
        }
        return nil
    }

    /// Whole ideas, not single words, so something the steps can do ("make a gif from my video") never lands here. First match wins. The same list as
    /// Android's PlanCheck.kt, by its names for the tools.
    private static let whole: [(route: String, ideas: [String])] = [
        ("pdfsign", [#"^ (?:please |i (?:need|want) to )?sign\b.*\bpdf\b(?!.*\b(?:photo|picture)\b)"#, #"\bsign(?:ing|ed)? (?:a |the |my |this |that )?(?:\w+ )?pdf\b"#, #"\bsign (?:a |the |my |this )?(?:contract|lease|agreement|document)\b(?!.{0,20}photo)"#, #"\bmy signature on (?:a |the |this )?(?:pdf|document|contract)\b"#]),
        ("pdfredact", [#"\b(?:black|blank|block) ?out\b.{0,40}\bpdf\b"#, #"\b(?:redact|hide|cover|remove)\b.{0,40}\b(?:names?|numbers?|details?|address\w*|words?)\b.{0,20}\bpdf\b"#, #"\bredact (?:a |the |my |this )?(?:pdf|document|contract)\b"#]),
        ("pdfprotect", [#"\b(?:from|stop|prevent|block|no|against|without)\b.{0,20}\b(?:print(?:ing|ed)?)\b.{0,16}\bpdf\b"#, #"\bpdf\b.{0,24}\b(?:from|stop|prevent|block|no|against|can'?t|cannot|nobody can)\b.{0,16}\b(?:be )?print(?:ing|ed)?\b"#]),
        ("pdfform", [#"\bfill (?:in|out)\b.{0,30}\b(?:forms?|application)\b"#, #"\bfill (?:in |out )?(?:a |the |my |this )?(?:\w+ )?(?:form|application)\b"#]),
        ("pdfannotate", [#"\b(?:highlight|underline|mark up|annotate|draw on)\b.{0,30}\bpdf\b"#]),
        ("pdfpages", [#"\b(?:rotate|reorder|re-order|rearrange)\b.{0,24}\b(?:pages?|pdf)\b"#, #"\b(?:delete|remove|drop|move|turn) (?:a |the |some |blank |two |one |these )*pages?\b"#]),
        ("pdfconvert", [#"\bpages? \d+ (?:as|into|to) (?:a |an )?(?:photo|picture|image|jpe?g|png)\b"#, #"\bpdfs? (?:\w+ ){0,2}(?:in)?to (?:a |an |separate |single )?(?:photos?|images?|pictures?|jpe?gs?|pngs?)\b"#, #"\b(?:take|get|pull|extract|save|rip) (?:all |out )*(?:the |its )?(?:pictures?|photos?|images?) (?:out of|from|in|inside|off) (?:\w+ ){0,2}pdf\b"#, #"\b(?:pages?|each page|every page) (?:of|from|in) (?:\w+ ){0,2}pdf (?:in|as|to|into|out as) (?:a |an |separate )?(?:photos?|images?|pictures?|jpe?gs?|pngs?)\b"#, #"\bpdf (?:in)?to (?:a |an )?(?:photos?|images?|pictures?|jpe?gs?|pngs?|word|docx?)\b"#]),
        ("audiotags", [#"\b(?:rename|label|tag)\b.{0,16}\b(?:recordings?|voice memos?|songs?|audio)\b"#]),
        ("ringtone", [#"\bringtones?\b"#, #"\b(?:notification|alarm) sound\b"#]),
        ("audioedit", [#"\b(?:trim|cut|remove|take out|get rid of)\b.{0,30}\b(?:silen\w+|pauses?|gaps?)\b"#, #"\b(?:trim|cut|shorten)\b.{0,34}\b(?:recording|voice memo|audio|song|podcast)\b"#]),
        ("audiocompress", [#"\b(?:shrink|compress|smaller|reduce)\b.{0,20}\b(?:recording|voice memo|audio|podcast)\b"#, #"\b(?:recording|voice memo|audio)\b.{0,20}\b(?:smaller|too big|under \d+)\b"#]),
        ("audiomix", [#"\b(?:join|merge|combine|stitch) (?:\w+ ){0,4}(?:videos|video|clips|movies)\b(?!.{0,30}\b(?:music|song|photos?)\b)|\bput (?:\w+ ){0,3}(?:videos|clips|movies) together\b|\b(?:videos|clips|movies) into one (?:\w+ )?(?:video|clip|movie|file)\b"#, #"\b(?:join|merge|combine)\b.{0,20}\b(?:recordings?|voice memos?|songs?|audio)\b"#, #"\b(?:speed up|slow down|faster|slower)\b.{0,20}\b(?:recording|lecture|podcast|audio|songs?|music)\b"#, #"\b(?:recording|lecture|podcast|audio|songs?|music) (?:\w+ )?(?:faster|slower)\b"#]),
        ("audioclean", [#"\b(?:voices?|speech|words|sound) (?:\w+ )?(?:clearer|clear|easier to hear)\b.{0,20}\b(?:recording|audio|memo)\b"#, #"\b(?:clearer|clear up)\b.{0,24}\b(?:recording|audio|memo)\b"#, #"\b(?:louder|turn .{0,12}up|too quiet|even out the volume)\b.{0,24}(?:recording|voice|audio|memo)?"#, #"\b(?:noise|hiss|hum|background noise)\b.{0,24}\b(?:recording|voice|audio|memo)\b"#, #"\b(?:wind|background|fan|traffic|street|engine|crowd|static) noises?\b|\b(?:hiss|hum|static)\b"#, #"\bclean(?: up)? (?:a |my |the |this )?(?:recording|audio|voice memo)\b"#]),
        ("audioconvert", [#"\b(?:recording|audio|voice memo|song|m4a|wav|ogg)\b.{0,16}\b(?:to|into|as) (?:an? )?(?:m4a|wav|ogg|mp3)\b"#]),
        ("animate", [#"\b(?:photos?|pictures?|pics)\b.{0,24}\b(?:into|as|to) (?:a |an )?(?:slideshow |short )?(?:video|movie|film)\b"#, #"\b(?:make|create|build|into|as) (?:me )?(?:a )?slide ?show\b"#, #"\bslideshow (?:video|with (?:music|a song))\b"#, #"\bvideo (?:from|of|out of) (?:my |the |these )?(?:\w+ )?(?:photos|pictures)\b"#]),
        ("collage", [#"\b(?:photos|pictures|images|pics) (?:all )?(?:on|onto|in) (?:one|a single|1|the same) (?:page|sheet)\b"#]),
        ("trailer", [#"\bmovie trailer\b"#, #"\btrailer (?:from|of|for) my\b"#]),
        ("beatreel", [#"\bto the beat\b"#, #"\bbeat (?:reel|sync)\b"#]),
        ("billsplit", [#"\bsplit (?:a |the |our |this )?(?:bill|check|cheque|receipt|dinner|cost)\b"#, #"\bwho owes (?:what|me|who)\b"#, #"\bdivide (?:a |the )?(?:bill|check|cost)\b"#]),
        ("zipmaker", [#"\bzip (?:up |file|these|this|my|the|them|a|folder|\w+ (?:and|to))"#, #"\b(?:make|into|in|as) (?:a |one )?zip\b"#]),
        ("pricecheck", [#"\bcompare\b.{0,16}\bprices?\b"#, #"\bwhich (?:one |pack |box )?is (?:cheaper|better value)\b(?!.{0,40}photo)"#]),
        ("cleanup", [#"\b(?:find|delete|remove)\b.{0,16}\b(?:blurry|duplicate|similar|identical|double)\b.{0,12}\b(?:photos?|pictures?|videos?|screenshots?)\b"#, #"\bfree up (?:some )?(?:space|storage)\b"#, #"\bstorage (?:is )?full\b"#, #"\bphone is full\b"#, #"\bout of storage\b"#, #"\bduplicate (?:photos|pictures|videos)\b"#, #"\bclean up my (?:phone|photos)\b"#, #"\bdelete duplicates\b"#]),
        ("scrubber", [#"\b(?:hide|blur|cover|censor|pixelate|mask)\b.{0,30}\b(?:faces?|plates?|people|names?|address)\b.{0,16}\b(?:video|clip|movie|footage)\b"#, #"\b(?:video|clip|movie|footage)\b.{0,20}\b(?:hide|blur|cover|censor|pixelate)\b.{0,16}\b(?:faces?|plates?|people)\b"#]),
        ("cleanup", [#"\b(?:delete|clear out|get rid of|bin|trash) (?:all )?(?:my |the )?(?:old|blurry|bad|duplicate|extra|unwanted) (?:photos|pictures|videos|screenshots|files)\b"#]),
        ("stitch", [#"\bone (?:\w+ )?(?:long|tall|single|big) (?:picture|image|photo|screenshot)\b.{0,30}\bscreenshots?\b"#, #"\bscreenshots?\b.{0,20}\b(?:in)?to (?:one|a) (?:\w+ )?(?:long|tall|single|big)?\b ?(?:picture|image|photo|screenshot)\b"#]),
        ("pdfpages", [#"\bwithout (?:the |its )?(?:first|last) (?:\w+ )?pages?\b"#, #"\b(?:revers\w*|chang\w*|rearrang\w*|flip|swap|mix)\b.{0,16}\b(?:order|pages)\b"#, #"^(?!.*\b(?:pdfs?|photos?|scans?)\b).*\bpages? \d+(?: ?(?:to|-|through|and|,) ?\d+)?\b"#]),
        ("docs", [#"\b(?:scan|scanned|crooked|page|paper|letter)\b.{0,40}\bsearchable\b"#]),
        ("docs", [#"\b(?:photos?|pictures?|scans?|notes)\b.{0,40}\bpdf\b.{0,16}\b(?:real|selectable|copyable) (?:text|words)\b"#]),
        ("pdfsearchable", [#"\b(?:real|selectable|copyable) (?:text|words)\b"#, #"\bsearchable\b"#]),
        ("stitch", [#"\blong screenshot\b"#, #"\b(?:stitch|join|combine) (?:my |the |these )?screenshots\b"#]),
        ("vault", [#"\b(?:hide|lock) (?:away |up )?(?:my |some |private |these |those |all |the |our )*(?:photos|pictures|videos)\b(?!.{0,20}\b(?:faces?|pdf|password)\b)"#, #"\b(?:private|secret) (?:photos|album)\b"#, #"\block away\b"#]),
        ("contacts", [#"\b(?:back ?up|backed up|export|copy of|save all|send) (?:all )?(?:my |the )?contacts\b"#, #"\bcontacts\b.{0,24}\bback(?:ed)? ?up\b"#, #"\bduplicate contacts\b"#]),
        ("invoice", [#"\b(?:make|create|send|write|raise) (?:an? |my )?(?:invoice|quote)\b"#, #"\b(?:invoice|bill) (?:my |a |the )?client\b"#]),
        ("mileage", [#"\bmileage\b"#, #"\bmiles i dr[oi]ve\b"#, #"\b(?:log|track) my (?:drives|miles)\b"#]),
        ("measure", [#"\bmeasure (?:a |the |my |this )"#, #"\btape measure\b"#]),
        ("parked", [#"\bwhere i(?:'ve)? parked\b"#, #"\bfind my car\b"#]),
        ("gpsdash", [#"\b(?:send|share|text) (?:my|our) (?:live |current |exact )?location\b"#, #"\bspeedometer\b"#, #"\bhow fast am i\b"#]),
        ("inventory", [#"\bhome inventory\b"#, #"\blist (?:my belongings|what i own)\b"#]),
        ("accident", [#"\bcar (?:accident|crash)\b"#, #"\baccident report\b"#]),
        ("parksign", [#"\bcan i park\b"#, #"\bparking sign\b"#]),
        ("terms", [#"\b(?:anything|something|what'?s) (?:bad|wrong|hidden|risky|fishy|dodgy|unfair|to worry about)\b.{0,24}\b(?:contract|agreement|lease|terms|policy|letter)\b"#, #"\bterms of (?:service|use)\b"#, #"\bprivacy policy\b"#, #"\bwhat am i agreeing\b"#, #"\bfine print\b"#]),
        ("ask", [#"\b(?:how much|what) (?:did|have) i (?:spen[dt]|paid|pay)\b"#, #"\bwhat (?:did|have) i (?:buy|bought)\b"#]),
        ("textstudio", [#"^(?!.*(?:\b(?:and|then)\b|,)).*\b(?:fix|correct|check) (?:\w+ ){0,2}(?:grammar|spelling|typos?|punctuation)\b"#, #"\b(?:grammar|spelling|typos?)\b.*\b(?:don'?t|without|not) chang\w*"#, #"^ (?:please |help me )?(?:answer|reply to|respond to)\b.*\b(?:e-?mail|message|text|letter)\b"#]),
        ("texttools", [#"\b(?:all |in |to |into )?(?:capitals|capital letters|all caps|upper ?case|lower ?case|title case)\b"#, #"\b(?:count|how many) (?:the |all the )?(?:words|characters|letters)\b"#, #"\bword count\b"#]),
        ("video", [#"\b(?:video|clip|movie)\b.{0,24}\b(?:start|begin|end|stop|finish)s? (?:at|from)\b"#, #"\b(?:start|begin|end|stop) (?:my |the |this )?(?:video|clip|movie) (?:at|from)\b"#]),
        ("subfinder", [#"\bsubscriptions?\b"#, #"\brecurring charges\b"#]),
        ("fixit", [#"\bwarning light\b"#, #"\berror code\b"#, #"\bhow do i fix\b"#, #"\bremove a stain\b"#, #"\blaundry symbol\b"#]),
        ("findphone", [#"\b(?:find|lost) my phone\b"#, #"\bwhistle\b"#]),
        ("flashlight", [#"\bflashlight\b"#, #"\btorch\b"#]),
        ("receipts", [#"\bwarrant(?:y|ies)\b"#]),
        ("pricewatch", [#"\bprice drops?\b"#, #"\bwhen the price\b"#, #"\b(?:track|watch) (?:the|a) price\b"#, #"\bgoes on sale\b"#]),
        ("audiolab", [#"\btune my\b"#, #"\bguitar tuner\b"#, #"\btest my speakers\b"#]),
        ("brief", [#"\bmorning (?:summary|briefing)\b"#]),
        ("memory", [#"\b(?:find|search) (?:a |the |my |that )?photos?\b(?! (?:of|to) (?:me|text))"#]),
        ("thinking", [#"\bhelp me decide\b"#, #"\bpros and cons\b"#, #"\bweigh my options\b"#]),
        ("untangle", [#"\bplan my day\b"#, #"\borgani[sz]e my day\b"#]),
        ("shrinkvideos", [#"\bshrink (?:all )?my (?:big|biggest|largest) videos\b"#]),
    ]

    /// One of Tenzy's own tools, with its name and what it does.
    static func tool(_ id: String) -> BuiltIn {
        if let f = fullTools.first(where: { $0.id == id }) { return BuiltIn(id: f.id, name: f.name, why: f.why, offerBuild: false) }
        // It takes one off as well, and "Lock a PDF" says the opposite to someone who asked for that.
        if id == "pdfprotect" { return BuiltIn(id: id, name: "PDF password", why: "Puts a password on a PDF, or takes it off when you know it.", offerBuild: false) }
        let t = TOOLS.first { $0.id == id }
        return BuiltIn(id: id, name: HomeShelves.jobName(id) ?? t?.name ?? "Ask your stuff", why: t?.blurb ?? "Looks through what you've kept in Tenzy", offerBuild: false)
    }
    static var patterns: [String] { whole.flatMap(\.ideas) }

    /// Full tools a request can name in its own words. Phrases are whole ideas, not single words, so a request a custom
    /// tool can do ("make a gif from my video") never lands here.
    static let fullTools: [(id: String, name: String, phrases: [String], why: String)] = [
        ("cleaner", "Cleaner", ["free up space", "storage full", "phone is full", "out of storage", "duplicate photos", "clean up my phone",
                               "clean up my photos", "clear space", "delete duplicates", "running out of space"],
         "Finds duplicates, big videos and old screenshots, and lets you clear them safely."),
        ("stitch", "Long Screenshot", ["long screenshot", "stitch screenshots", "join screenshots", "combine screenshots", "one tall screenshot", "stitch my screenshots"],
         "Joins screenshots into one tall picture, lined up so nothing repeats."),
        ("vault", "Vault", ["hide my photos", "lock my photos", "private photos", "lock away", "password protect my photos", "secret album", "hide photos"],
         "Locks private photos and files behind Face ID."),
        ("invoice", "Invoices & Quotes", ["make an invoice", "create an invoice", "send an invoice", "write an invoice", "make a quote", "write a quote",
                                         "invoice my client", "invoice a client", "bill my client"],
         "Makes a PDF invoice or quote, sends it, and keeps track of what's unpaid."),
        ("mileage", "Business Miles", ["mileage", "miles i drove", "log my drives", "business miles", "track my miles", "log my miles"],
         "Logs your drives and shows a rough deduction."),
        ("measure", "Measure", ["measure a room", "measure the room", "measure this", "measure the wall", "tape measure", "measure my room", "measure something"],
         "Measures with your camera."),
        ("gpsdash", "GPS Dashboard", ["speedometer", "how fast am i", "where i parked", "find my car", "parking reminder"],
         "Speedometer, and remembers where you parked."),
        ("inventory", "Home Inventory", ["home inventory", "list my belongings", "for insurance", "what i own"], "Keeps a photo list of what you own, with values, for insurance."),
        ("accident", "Car Accident Kit", ["car accident", "had a crash", "accident report", "other driver details"], "Walks you through a crash: the other driver's details, photos and a report."),
        ("billsplit", "Split the Bill", ["split the bill", "who owes what", "split a receipt", "divide the bill"], "Splits a receipt by who had what, tax and tip included."),
        ("parksign", "Can I Park Here?", ["can i park here", "parking sign", "street cleaning", "no parking"], "Reads a parking sign and says yes, no, or until when."),
        ("terms", "What Am I Agreeing To?", ["terms of service", "privacy policy", "updated terms", "what am i agreeing to", "fine print", "explain this agreement"], "Explains terms, privacy policies and policy-update emails in plain words: what you're agreeing to and what it means for you."),
        ("subfinder", "Subscriptions", ["subscriptions", "what am i paying for", "cancel a subscription", "recurring charges"], "Finds every subscription on your statement and what it costs a year."),
        ("fixit", "Fix It", ["warning light", "error code", "how do i fix", "remove a stain", "my plant is dying", "no internet", "laundry symbol"], "Shows what a warning light, error code, stain or sick plant means and how to fix it."),
        ("findphone", "Find My Phone", ["find my phone", "lost my phone", "whistle to find", "ring my phone"], "Rings loudly when you whistle, even on silent."),
        ("light", "Flashlight+", ["flashlight", "torch", "sos light"], "Torch, SOS and emergency light."),
        ("warranty", "Warranty & Receipts", ["warranty", "warranties"], "Files receipts and warns you before a warranty ends."),
        ("pricewatch", "Price Watch", ["price drop", "price drops", "tell me when the price", "track the price", "watch the price", "when it goes on sale"],
         "Watches a shop's page and tells you when the price drops."),
        ("rest", "Sleep Sounds", ["sleep sounds", "white noise", "rain sounds", "help me sleep", "sounds to sleep"], "Rain, waves, fire and birdsong — mix your own."),
        ("audiolab", "Audio Lab", ["tune my guitar", "guitar tuner", "tune my ukulele", "test my speakers"], "Tunes an instrument and tests your speakers."),
        ("ringtone", "Ringtone", ["ringtone"], "Trims a clip into a ringtone."),
        ("zipmaker", "Make a Zip", ["zip file", "make a zip", "zip these", "zip up"], "Puts many files into one zip."),
        ("daydiary", "Mood Diary", ["mood diary", "track my mood", "log my mood"], "One tap a day for your mood, plus a voice note."),
        ("brief", "Morning Summary", ["morning summary", "morning briefing", "summary every morning of my"], "One note each morning: doses, bills, birthdays."),
        ("memory", "Search My Photos", ["search my photos", "find a photo", "find the photo", "find my photo", "find that photo", "find photos of"],
         "Finds any photo by what's in it or written on it."),
        ("trailer", "Movie Trailer", ["movie trailer", "trailer from my"], "Your clips as an epic trailer, with a narrator."),
        ("beatreel", "Beat Reel", ["to the beat", "beat reel", "beat sync"], "Your clips and photos cut to the beat of Tenzy's own music."),
        ("animate", "Animate", ["photos into a video", "photos into a movie", "video from my photos", "video of my photos", "slideshow video"],
         "Turns photos into a video."),
        ("thinking", "Think it through", ["help me decide", "pros and cons", "should i take the", "weigh my options"],
         "Untangles a worry, weighs a choice, and gives you a plan."),
    ]

    /// "every 120 days", "after 3 months", "weekly", "once a year" → days. nil when no schedule was said.
    static func everyDays(_ s: String) -> Int? {
        func has(_ ws: [String]) -> Bool { ws.contains { s.contains($0) } }
        if let n = ChainPlanner.number(near: [" days", " day"], in: s) { return n }
        if let n = ChainPlanner.number(near: [" weeks", " week"], in: s) { return n * 7 }
        if let n = ChainPlanner.number(near: [" months", " month"], in: s) { return n * 30 }
        if let n = ChainPlanner.number(near: [" years", " year"], in: s) { return n * 365 }
        if has(["every day", "daily", "each day"]) { return 1 }
        if has(["every week", "weekly", "each week", "once a week"]) { return 7 }
        if has(["every quarter", "quarterly", "three months", "3 months"]) { return 91 }
        if has(["every month", "monthly", "each month", "once a month"]) { return 30 }
        if has(["every year", "yearly", "annually", "once a year"]) { return 365 }
        return nil
    }

    /// When nothing can be built: say plainly which part of the request a custom tool can't do, instead of
    /// building something else. nil when the request named nothing Tenzy can't do.
    static func cantBuild(_ ask: String) -> String? {
        let no = needs(ask).filter { !$0.supported }.map(\.label) + PlanComplete.beyond(" " + PlannerWords.tidy(ask) + " ")
        guard !no.isEmpty else { return nil }
        let list = ListFormatter.localizedString(byJoining: no)
        return "A custom tool can't do \(list) yet, so I didn't build one that only does part of it. Try saying it another way, or tell us from Settings › Help so we add it."
    }

    /// The request said back in plain words, as it was read: shown above the tool before it's saved, so a misreading is
    /// seen at once. nil when nothing was recognised.
    static func understood(_ ask: String) -> String? {
        let n = needs(ask)
        guard !n.isEmpty else { return nil }
        return "I read this as: " + ListFormatter.localizedString(byJoining: n.map(\.label)) + "."
    }

    /// The line shown at the top of the editor: what's covered, and what this tool can't do.
    static func report(_ ask: String, _ c: Chain) -> (good: [String], gaps: [String]) {
        let n = needs(ask)
        let good = n.filter { $0.supported && covers($0, c) && ![.photoIn, .videoIn, .audioIn, .pdfIn].contains($0) }.map(\.label)
        let gaps = missing(ask, c).map(\.label)
        return (good, gaps)
    }
}

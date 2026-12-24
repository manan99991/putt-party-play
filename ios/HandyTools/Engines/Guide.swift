import Foundation
import UIKit
import SwiftUI
import Vision

/// "What to do with it", the guided way: everything a picked item can become is sorted into a few plain
/// goals (never more than six on a screen), Tenzy looks at the item and suggests the likeliest one, and each
/// goal holds only the handful of ways to get there. The sorting and the guess are pure, so they are unit-tested.
enum Guide {
    struct Goal: Equatable, Identifiable {
        let id: String
        let title: String
        let line: String
        let icon: String
    }

    /// What can be on the goal screen. A full tool, a ready-made flow, or the voice picker for a recording.
    enum Option: Identifiable, Equatable {
        case tool(String)
        case chain(Chain)
        case voices
        var id: String {
            switch self {
            case .tool(let t): return "tool-" + t
            case .chain(let c): return "chain-" + c.id
            case .voices: return "voices"
            }
        }
    }

    /// Why Tenzy suggests one goal first, in a few plain words, plus the step that answers it best.
    struct Guess: Equatable {
        let goal: String
        let why: String
        var block: Block? = nil
        var tool: String? = nil
    }

    /// What Tenzy noticed in the photo (read on the phone with Vision).
    struct Clues: Equatable {
        var count = 1
        var faces = 0
        var text = ""
        var barcode = false
        var hasLocation = false
        /// What Vision sees in it (plant, dog, document, food…), lowercased.
        var labels: [String] = []
        /// How bright it is on average, 0 (black) … 1 (white). nil when it wasn't measured.
        var light: Double? = nil
        /// A screenshot of the phone's own screen (a PNG the size of a phone screen) — usually a chat, a page or a message.
        var screenshot = false
    }

    // MARK: goals

    static func goal(_ id: String, count: Int = 1) -> Goal {
        switch id {
        case "together": return Goal(id: id, title: "Put them together", line: count > 1 ? "A collage, a video or one PDF of all \(count)" : "A collage, a video or one PDF", icon: "square.grid.2x2.fill")
        case "better":   return Goal(id: id, title: "Make it look better", line: "Brighter, sharper, a new background, a neat crop", icon: "wand.and.stars")
        case "fun":      return Goal(id: id, title: "Have fun with it", line: "Stickers, comics, emoji faces, memes", icon: "face.smiling.inverse")
        case "share":    return Goal(id: id, title: "Send it", line: "Smaller, private, the right format", icon: "paperplane.fill")
        case "read":     return Goal(id: id, title: "Read it", line: "Get the words, translate, hear it", icon: "text.viewfinder")
        case "save":     return Goal(id: id, title: "Save what's in it", line: "Receipts, contacts, dates, lists", icon: "tray.and.arrow.down.fill")
        case "doc":      return Goal(id: id, title: "Make a document", line: "A clean PDF, signed or stamped", icon: "doc.richtext.fill")
        case "clip":     return Goal(id: id, title: "Make a clip", line: "Trim, GIF, slow-mo, a still", icon: "film.stack")
        case "words":    return Goal(id: id, title: "Get the words", line: "Write out what's said, captions, notes", icon: "captions.bubble.fill")
        case "sound":    return Goal(id: id, title: "Get the sound out", line: "Save it as an audio file, make a ringtone", icon: "waveform")
        case "voice":    return Goal(id: id, title: "Change the voice", line: "Hear it as a chipmunk, robot and more", icon: "waveform.and.person.filled")
        case "edit":     return Goal(id: id, title: "Mix or label it", line: "Join recordings, fix the title and artist", icon: "slider.horizontal.3")
        case "sign":     return Goal(id: id, title: "Sign or fill it in", line: "Your signature, a stamp, form fields", icon: "signature")
        case "pages":    return Goal(id: id, title: "Pick pages", line: "Keep, split, merge or reorder", icon: "doc.on.doc.fill")
        case "check":    return Goal(id: id, title: "Check it", line: "Scams, prices, what a link says", icon: "checkmark.shield.fill")
        default:         return Goal(id: "more", title: "Something else", line: "Every other way to use it", icon: "ellipsis.circle.fill")
        }
    }

    /// The goals for this kind of thing, in the order they're shown. "Something else" is added only if it has anything.
    static func goalIDs(for kind: ChainKind, count: Int) -> [String] {
        switch kind {
        case .image, .photoFile: return count > 1 ? ["together", "better", "fun", "share", "doc", "read", "save"] : ["better", "fun", "share", "read", "save", "doc", "together"]
        case .video: return ["share", "clip", "sound", "words"]
        case .pdf: return ["sign", "share", "pages", "read"]
        case .audio: return ["words", "voice", "share", "edit"]
        case .text: return ["read", "save", "share", "check"]
        case .file: return []
        }
    }

    /// Which goal one step serves, given what it is working on.
    static func goal(of block: Block, kind: ChainKind) -> String {
        switch kind {
        case .video:
            switch block {
            case .videoShrink, .videoMute, .videoRotate, .videoVertical, .postTo: return "share"
            case .videoTrim, .videoGif, .videoSpeed, .videoLoop, .videoStill, .videoCelebrate: return "clip"
            case .videoAudio, .voiceChange: return "sound"
            case .videoCaptions, .speechText, .summarize, .translate: return "words"
            default: return "more"
            }
        case .pdf:
            switch block {
            case .stamp: return "sign"
            case .pdfShrink, .pdfLock: return "share"
            case .pdfPages: return "pages"
            case .pdfText, .summarize, .translate, .readAloud, .readText: return "read"
            default: return "more"
            }
        case .audio:
            switch block {
            case .speechText, .summarize, .translate, .actionItems: return "words"
            case .voiceChange: return "voice"
            default: return "more"
            }
        case .text:
            switch block {
            case .readAloud, .translate, .summarize, .rewrite: return "read"
            case .calendarEvent, .actionItems, .pullDetails, .makeTable, .addToList, .expenseRow, .businessCard, .returnBy, .pullReceipt: return "save"
            case .cleanText, .makeQr, .textPdf, .chatLink, .cleanLinks, .contactQr, .wifiQr: return "share"
            case .scamCheck, .priceCompare, .pageText: return "check"
            default: return "more"
            }
        case .image, .photoFile:
            switch block {
            case .shrinkImage, .stripLocation, .convertImage, .resizePhoto, .watermark, .hideSensitive, .passportPhoto: return "share"
            case .cutout, .sticker, .emojiFaces, .meme, .emojiMosaic, .artFilter: return "fun"
            case .readText, .translate, .readAloud, .describe, .identify, .readCode, .summarize, .rewrite, .pdfText, .scamCheck, .cleanLinks: return "read"
            case .pullReceipt, .expenseRow, .businessCard, .calendarEvent, .addToList, .returnBy, .pullDetails, .makeTable, .actionItems: return "save"
            case .enhance: return "better"
            case .photoPdf, .stamp, .textPdf: return "doc"
            default: return "more"
            }
        case .file: return "more"
        }
    }

    /// The goal a whole flow serves: the most specific of its steps wins (a flow that reads a receipt and
    /// pulls its fields is about saving, not reading). Several-photo flows (collage, GIF) go under "together".
    static func goal(of chain: Chain, kind: ChainKind, count: Int) -> String {
        let start: ChainKind = kind == .photoFile ? .image : kind
        if start == .image, chain.collage == true || chain.gif == true || chain.flipbook == true || chain.versus == true {
            return count > 1 ? "together" : "fun"
        }
        let rank: [String] = {
            switch start {
            case .image: return ["save", "doc", "fun", "read", "share", "better"]
            case .video: return ["words", "clip", "share"]
            case .pdf: return ["sign", "pages", "read", "share"]
            case .audio: return ["voice", "words"]
            case .text: return ["save", "check", "read", "share"]
            default: return []
            }
        }()
        var k = start
        var found: [String] = []
        for s in chain.steps {
            found.append(goal(of: s.block, kind: k == .photoFile ? .image : k))
            k = s.block.gives
        }
        if start == .image, chain.combine == true, count > 1, found.contains("doc") { return "together" }
        return rank.first { found.contains($0) } ?? "more"
    }

    /// The goal a full tool serves.
    static func goal(ofTool id: String, kind: ChainKind, count: Int) -> String {
        if kind == .video {
            switch id {
            case "video", "audiomix", "celebrate": return "clip"
            case "fitit", "post", "formatfix": return "share"
            case "audioconvert", "ringtone", "audioclean", "audioedit", "audiocompress": return "sound"
            case "meetingnotes": return "words"
            default: break
            }
        }
        switch id {
        case "collage", "animate": return count > 1 ? "together" : "fun"
        case "celebrate": return "fun"
        case "comicstrip": return count > 1 ? "together" : "fun"
        case "sticker", "faceemoji", "scenes", "meme": return "fun"
        case "scrub", "fitit", "formatfix": return "share"
        case "menu", "translate", "parksign", "fixit", "qrwifi", "terms", "thinking", "subfinder", "pricecheck": return "read"
        case "billsplit", "warranty", "datagrab", "planner", "sorted", "medreminder", "inventory", "vault": return "save"
        case "stitch": return count > 1 ? "together" : "more"
        case "textstudio": return "read"
        case "identify": return "read"
        case "shield": return "read"
        case "scan": return "doc"
        case "cards": return "save"
        case "pdfsign", "pdfform", "pdfannotate": return "sign"
        case "pdfredact": return "share"
        case "pdfconvert": return "read"
        case "pdfsearchable": return "read"
        case "pdfprotect": return "share"
        case "pdfpages": return "pages"
        case "meetingnotes": return "words"
        case "audiocompress", "audioconvert": return "share"
        case "video": return "edit"
        case "audiomix": return "edit"
        case "audiotags": return kind == .audio ? "edit" : "more"
        case "audioclean", "audioedit": return "edit"
        case "studio": return kind == .image || kind == .photoFile ? "better" : "share"
        case "zipmaker": return kind == .file ? "more" : "share"
        default: return "more"
        }
    }

    /// Every option sorted under its goal, best first (full tools, then the person's own flows, then ready-made).
    /// Only goals that have something in them are returned, in the order they're shown; "Something else" last.
    /// Ready-made flows that a full tool already does better — shown once, as the tool, so there are never two
    /// choices that do the same job (the flows stay in Build your own for anyone who wants to change them).
    /// Ready-made flows that do exactly what a tool on the same list does: offered once, as the tool,
    /// so the list never shows the same job twice under two names.
    static let coveredBy: [String: String] = ["card-to-contact": "cards", "safe-to-share": "scrub", "photo-under-2mb": "fitit", "video-post": "post",
                                              "sticker": "sticker", "hide-sensitive": "scrub",
                                              "video-celebrate": "celebrate", "sticker-maker": "sticker",
                                              "emoji-faces": "faceemoji", "what-is-this": "identify", "photo-comic": "comicstrip", "meme": "meme"]

    static func sort(kind: ChainKind, count: Int, tools: [String], chains: [Chain], voices: Bool) -> [(goal: String, options: [Option])] {
        var by: [String: [Option]] = [:]
        for t in tools { by[goal(ofTool: t, kind: kind, count: count), default: []].append(.tool(t)) }
        if voices { by["voice", default: []].append(.voices) }
        for c in ChainSame.unique(chains) {
            if let t = coveredBy[c.id], tools.contains(t), ChainTemplates.all.contains(where: { $0.id == c.id }) { continue }
            // Several-photo flows need several photos.
            if count < 2, c.collage == true || c.gif == true || c.flipbook == true || c.versus == true { continue }
            by[goal(of: c, kind: kind, count: count), default: []].append(.chain(c))
        }
        var out: [(goal: String, options: [Option])] = []
        for g in goalIDs(for: kind, count: count) { if let o = by.removeValue(forKey: g), !o.isEmpty { out.append((goal: g, options: o)) } }
        // Anything whose goal isn't on this kind's list goes under "Something else", so nothing is ever lost.
        let rest = by.keys.sorted().flatMap { by[$0] ?? [] }
        if !rest.isEmpty { out.append((goal: "more", options: rest)) }
        return out
    }

    // MARK: the guess

    private static let receiptWords = ["subtotal", "total", "tax", "change due", "visa", "mastercard", "amex", "debit", "cash", "receipt", "qty", "balance due"]

    /// The goal to suggest first for a photo, from what Tenzy noticed in it. nil when there's no photo to look at.
    static func guess(_ c: Clues, kind: ChainKind) -> Guess? {
        guard kind == .image || kind == .photoFile else { return nil }
        if c.count > 1 {
            // 11 Dec: three photos of one menu were offered a collage. Pages of a menu are read together.
            let first = PhotoFinder.Seen(modified: 0, labels: c.labels, text: c.text, faces: c.faces, codes: c.barcode ? 1 : 0, screenshot: c.screenshot)
            if c.faces == 0, PhotoFinder.score(first, for: .menu) >= PhotoFinder.threshold { return Guess(goal: "read", why: "They look like pages of a menu — read them in your language", tool: "menu") }
            return Guess(goal: "together", why: "You picked \(c.count) photos", tool: "collage")
        }
        if c.barcode { return Guess(goal: "read", why: "There's a code in it", block: .readCode) }
        let low = c.text.lowercased()
        let words = low.split(whereSeparator: { !$0.isLetter && !$0.isNumber }).count
        // 11 Dec, Manan's iPhone: a screenshot of a "your Apple Pay transaction… call (202)…" text was offered
        // "Scan papers into clean PDFs". A message with scam warning signs is checked first.
        if words >= 6 {
            let r = ScamAnalyzer.analyze(c.text)
            if r.verdict == .likelyScam || (r.verdict == .suspicious && c.screenshot) {
                return Guess(goal: "read", why: r.verdict == .likelyScam ? "This message has scam warning signs — check it before you reply" : "Parts of this look suspicious — check it before you act", tool: "shield")
            }
        }
        if receiptWords.filter({ low.contains($0) }).count >= 2 { return Guess(goal: "save", why: "It looks like a receipt", block: .expenseRow) }
        let d = TextTidy.details(c.text)
        if (!d.phones.isEmpty || !d.emails.isEmpty), words < 70 { return Guess(goal: "save", why: "It looks like a business card", tool: "cards") }
        func label(_ names: [String]) -> Bool { c.labels.contains { l in names.contains { l.contains($0) } } }
        // A menu: food words and prices, or Vision calling it one.
        let seen = PhotoFinder.Seen(modified: 0, labels: c.labels, text: c.text, faces: c.faces, codes: c.barcode ? 1 : 0, screenshot: c.screenshot)
        if PhotoFinder.score(seen, for: .menu) >= PhotoFinder.threshold { return Guess(goal: "read", why: "It looks like a menu", tool: "menu") }
        // A flyer or invitation: a date and a time, few words, no prices.
        let money = low.range(of: #"\d+[.,]\d{2}\b"#, options: .regularExpression) != nil
        let dated = low.range(of: #"\b(\d{1,2}(:\d{2})?\s?(am|pm)|\d{1,2}:\d{2})\b"#, options: .regularExpression) != nil
            && low.range(of: #"\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?\s+\d{1,2}\b|\b\d{1,2}/\d{1,2}(/\d{2,4})?\b|\b(mon|tues|wednes|thurs|fri|satur|sun)day\b"#, options: .regularExpression) != nil
        if dated, !money, words >= 4, words < 90 { return Guess(goal: "save", why: "It looks like an event — add it to your calendar", block: .calendarEvent) }
        // A page of print: a letter, a form, a bill — straight into a clean PDF.
        if !c.screenshot, words >= 60 || (words >= 20 && label(["document", "paper", "text", "letter", "printed page"])) {
            return Guess(goal: "doc", why: "It looks like a document — make it a clean PDF", tool: "scan")
        }
        if words >= 30 { return Guess(goal: "read", why: "There's writing in it", block: .readText) }
        // A screenshot with a few words — a chat or a page: get the words out.
        if c.screenshot, words >= 6 { return Guess(goal: "read", why: "It's a screenshot — get the words out", block: .readText) }
        // A plant, an animal, food or a thing: find out what it is.
        if c.faces == 0, words < 8, label(["plant", "flower", "tree", "leaf", "animal", "dog", "cat", "bird", "insect", "food", "fruit", "mushroom",
                                            "shoe", "furniture", "car", "bottle", "landmark", "building", "toy", "gadget", "electronics", "watch"]) {
            return Guess(goal: "read", why: "Find out what it is", tool: "identify")
        }
        if c.hasLocation { return Guess(goal: "share", why: "It carries where it was taken — clear it before you share", tool: "scrub") }
        if c.faces > 0 { return Guess(goal: "fun", why: c.faces == 1 ? "There's someone in it" : "There are \(c.faces) people in it", tool: "sticker") }
        // 10 Dec, Manan's iPhone: a dim food photo was offered "Fit Under a Limit — Ready to send" first. A plain photo
        // most often wants to look its best.
        if let l = c.light, l < 0.33 { return Guess(goal: "better", why: "It's on the dark side — brighten it", tool: "studio") }
        return Guess(goal: "better", why: "Make it look its best", tool: "studio")
    }

    /// The option to put in the "Suggested" card: the one that answers the guess most directly, else the goal's first.
    static func pick(_ g: Guess, from options: [Option]) -> Option? {
        if let t = g.tool, let o = options.first(where: { $0 == .tool(t) }) { return o }
        if let b = g.block {
            // The shortest flow that has that step — the most direct answer.
            let hits = options.compactMap { o -> (Option, Int)? in
                if case .chain(let c) = o, c.steps.contains(where: { $0.block == b }) { return (o, c.steps.count) }
                return nil
            }
            if let best = hits.min(by: { $0.1 < $1.1 }) { return best.0 }
        }
        return options.first
    }

    // MARK: how a choice is shown

    static func tint(_ goal: String) -> Color {
        switch goal {
        case "together": return Color(hex: 0x6366F1)
        case "better": return Color(hex: 0x14B8A6)
        case "fun", "voice", "clip": return Color(hex: 0xEAB308)
        case "share", "edit": return Color(hex: 0x10B981)
        case "read", "words": return Color(hex: 0x3B82F6)
        case "save", "sign": return Color(hex: 0xEC4899)
        case "doc", "pages": return Color(hex: 0xA855F7)
        case "check": return Color(hex: 0xF97316)
        default: return Color(hex: 0x64748B)
        }
    }

    /// The step that says what a flow is for — its icon is that step's, not the first step's (every "read a
    /// photo then…" flow used to show the same text-scanner icon).
    static func keyBlock(_ chain: Chain, kind: ChainKind) -> Block {
        let target = goal(of: chain, kind: kind, count: 1)
        var k = kind == .photoFile ? ChainKind.image : kind
        var hit: Block?
        for s in chain.steps {
            if goal(of: s.block, kind: k == .photoFile ? .image : k) == target { hit = s.block }
            k = s.block.gives
        }
        return hit ?? chain.steps.last?.block ?? .readText
    }

    /// A choice's name, in plain words: a saved request ("I want an image to convert to pdf") becomes what it does.
    /// Audio tools offered for a video are named for what they do to the video, so the Video list reads as video jobs.
    static let videoNames: [String: (name: String, gets: String)] = [
        "formatfix": ("Change its format", "MP4, MOV or a GIF, so it opens on their phone or computer"),
        "audioconvert": ("Save the sound as an audio file", "Just the audio from your video — M4A plays everywhere, WAV for editing"),
        "ringtone": ("Ringtone from this video", "Up to 30 seconds of its sound, with the steps to set it"),
        "post": ("Post it to TikTok, Reels, Shorts and more", "The right shape, length and size for where it's going — then the app opens on it"),
        "audioclean": ("Clean up its sound", "Less background noise and hum, an even volume — as a sound file"),
        "audioedit": ("Trim its sound, cut the silences", "Just the audio, trimmed and faded the way you like"),
        "audiocompress": ("Shrink its sound to email it", "Just the audio, small enough for any email"),
        "meetingnotes": ("Notes from a video call or talk", "Who said what, a summary and the to-dos"),
        "audiomix": ("Join videos or change their speed", "One video, or faster / slower with natural voices"),
        "celebrate": ("Make it stunning", "A whole vibe in one tap, or looks, light, motion, sparkle, words and any festival — as subtle or as wild as you like"),
        "beatreel": ("Cut it to the beat", "Your clips cut on the beat of music Tenzy makes"),
        "trailer": ("Make it a movie trailer", "Your clips as an epic trailer, with titles and music"),
        "funny": ("Add a funny moment", "A record scratch, a dramatic zoom or crickets, right where you want it"),
    ]

    @MainActor static func title(_ o: Option, count: Int, kind: ChainKind? = nil) -> String {
        switch o {
        case .tool(let id) where kind == .video && videoNames[id] != nil: return L(videoNames[id]!.name)
        case .tool(let id): return L(TOOLS.first { $0.id == id }?.name ?? id)
        case .voices: return L("Change the voice")
        case .chain(let c):
            let low = c.name.lowercased()
            let asked = ["i want", "i need", "i'd like", "can you", "could you", "please", "help me", "make me", "how do i", "how to"].contains { low.hasPrefix($0) }
            return asked ? ChainText.sentence(Chain(id: c.id, name: "", steps: c.steps)) : L(c.name)
        }
    }

    /// What you end up with, in one plain line.
    @MainActor static func gets(_ o: Option, kind: ChainKind) -> String {
        switch o {
        case .tool(let id) where kind == .video && videoNames[id] != nil: return videoNames[id]!.gets
        case .tool(let id): return TOOLS.first { $0.id == id }?.blurb ?? ""
        case .voices: return "Hear your recording in each voice, then keep the one you like"
        case .chain(let c):
            if c.collage == true { return "One picture with all your photos laid out" }
            if c.gif == true { return "A looping GIF of your photos" }
            if c.flipbook == true { return "A flip-book video of your photos" }
            if c.versus == true { return "Before and after, side by side" }
            if c.combine == true { return "One PDF with every page" }
            // A ready-made tool's own line says what it's for ("Puts your address and a map link into a message") —
            // its first step alone ("tidies the spacing") would be wrong.
            if let b = c.blurb, !b.isEmpty { return b }
            let b = keyBlock(c, kind: kind)
            let does = b.does
            return does.prefix(1).uppercased() + does.dropFirst()
        }
    }

    /// Up to four photos as one small square — the preview for "put them together".
    static func mosaic(_ photos: [UIImage]) -> UIImage {
        let side: CGFloat = 240, n = min(4, photos.count)
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1
        return UIGraphicsImageRenderer(size: CGSize(width: side, height: side), format: fmt).image { _ in
            UIColor.white.setFill(); UIRectFill(CGRect(x: 0, y: 0, width: side, height: side))
            let cols = n > 1 ? 2 : 1, rows = n > 2 ? 2 : 1
            let w = side / CGFloat(cols), h = side / CGFloat(rows)
            for i in 0..<n {
                let r = CGRect(x: CGFloat(i % cols) * w + 2, y: CGFloat(i / cols) * h + 2, width: w - 4, height: (n == 3 && i == 2 ? side : h) - 4)
                let img = photos[i]
                let k = max(r.width / img.size.width, r.height / img.size.height)
                let d = CGSize(width: img.size.width * k, height: img.size.height * k)
                UIGraphicsGetCurrentContext()?.saveGState()
                UIRectClip(r)
                img.draw(in: CGRect(x: r.midX - d.width / 2, y: r.midY - d.height / 2, width: d.width, height: d.height))
                UIGraphicsGetCurrentContext()?.restoreGState()
            }
        }
    }

    // MARK: previews

    /// Steps quick enough to try on a small copy of the person's own photo while they choose.
    static let quickBlocks: Set<Block> = [.shrinkImage, .stripLocation, .convertImage, .resizePhoto, .watermark, .hideSensitive,
                                           .cutout, .sticker, .emojiFaces, .meme, .emojiMosaic, .artFilter, .enhance,
                                           .readText, .readCode, .pullDetails, .passportPhoto]

    /// A flow whose whole run is quick enough to preview.
    static func previewable(_ chain: Chain) -> Bool {
        !chain.steps.isEmpty && chain.steps.allSatisfy { quickBlocks.contains($0.block) }
    }

    /// Read the photo on the phone: faces, words and codes. Small copy, fast settings; never blocks the screen.
    static func clues(_ image: UIImage, count: Int, file: Data? = nil) async -> Clues {
        let screen = await MainActor.run { UIScreen.main.nativeBounds.size }
        return await Task.detached(priority: .userInitiated) {
            var c = Clues(count: count)
            c.screenshot = isScreenshot(pixels: CGSize(width: image.size.width * image.scale, height: image.size.height * image.scale), file: file, screen: screen)
            if let file { c.hasLocation = Scrubber.metadata(in: file).hasGPS }
            guard let cg = image.resized(maxDimension: 1024).cgImage else { return c }
            let faces = VNDetectFaceRectanglesRequest()
            let text = VNRecognizeTextRequest()
            text.recognitionLevel = .fast
            text.usesLanguageCorrection = false
            let codes = VNDetectBarcodesRequest()
            let kinds = VNClassifyImageRequest()
            let h = VNImageRequestHandler(cgImage: cg, orientation: .up)
            for r in [faces, text, codes, kinds] as [VNRequest] { try? h.look([r]) }   // each on its own: one failing model must not blank the rest
            c.light = averageLight(cg)
            c.labels = (kinds.results ?? []).filter { $0.confidence > 0.2 }.prefix(12).map { $0.identifier.lowercased().replacingOccurrences(of: "_", with: " ") }
            c.faces = faces.results?.count ?? 0
            c.text = (text.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: "\n")
            c.barcode = !(codes.results ?? []).isEmpty
            return c
        }.value
    }

    /// A screenshot: a PNG exactly the size of this phone's screen, or any PNG shaped like a phone screen (taken on another phone).
    static func isScreenshot(pixels: CGSize, file: Data?, screen: CGSize) -> Bool {
        guard let file, file.count > 8, file.prefix(4) == Data([0x89, 0x50, 0x4E, 0x47]) else { return false }
        let w = min(pixels.width, pixels.height), h = max(pixels.width, pixels.height)
        guard w > 0 else { return false }
        let sw = min(screen.width, screen.height), sh = max(screen.width, screen.height)
        if abs(w - sw) < 2, abs(h - sh) < 2 { return true }
        let ratio = h / w
        return ratio >= 1.95 && ratio <= 2.25 && w >= 640
    }

    /// Average brightness of a picture, 0…1, from a 16×16 grey copy.
    static func averageLight(_ cg: CGImage) -> Double? {
        let n = 16
        var px = [UInt8](repeating: 0, count: n * n)
        guard let ctx = CGContext(data: &px, width: n, height: n, bitsPerComponent: 8, bytesPerRow: n,
                                  space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return nil }
        ctx.interpolationQuality = .low
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: n, height: n))
        return Double(px.reduce(0) { $0 + Int($1) }) / Double(n * n * 255)
    }

    /// A few words for the top of the page: what Tenzy sees in the photo ("Food", "A dog"), nil when unsure.
    static func caption(_ c: Clues) -> String? {
        guard c.count == 1 else { return nil }
        let names: [(String, String)] = [("food", "Food"), ("dish", "Food"), ("dog", "A dog"), ("cat", "A cat"), ("bird", "A bird"), ("flower", "A flower"),
                                         ("plant", "A plant"), ("tree", "A tree"), ("car", "A car"), ("building", "A building"), ("beach", "The beach"),
                                         ("mountain", "Mountains"), ("sky", "The sky"), ("document", "A document"), ("screenshot", "A screenshot")]
        if c.screenshot, c.faces == 0 { return "A screenshot" }
        if c.faces == 1 { return "A person" }
        if c.faces > 1 { return "People" }
        for l in c.labels { if let hit = names.first(where: { l.contains($0.0) }) { return hit.1 } }
        return nil
    }

    /// Whether an option makes sense for this photo: face jobs need a face, several-photo jobs need several.
    static func fits(_ o: Option, clues c: Clues) -> Bool {
        guard case .tool(let t) = o else { return true }
        if ["faceemoji", "scenes"].contains(t) { return c.faces > 0 }
        if t == "collage" { return c.count > 1 }
        // Reading jobs need words in the picture.
        if ["menu", "scan", "datagrab", "cards", "shield"].contains(t) { return c.text.split(whereSeparator: { $0.isWhitespace }).count >= 4 }
        return true
    }
}

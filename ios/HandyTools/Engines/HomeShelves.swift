import Foundation

/// Home's category tabs (Manan, 23 Nov: "Contacts and other tabs are missing — make sure nothing is missing from the
/// home page"): eight tabs, all on screen at once (no sideways scrolling), and the tab you pick shows every one of its
/// tools as its own tile — at most twelve (four rows of three), so a tab always fits without scrolling. Every tool sits
/// in exactly one tab, the jobs inside another tool included (Manan, 24 Nov: "where is the icon for the 9 remaining
/// tools?"). The only ones without a tile are the menu-only hubs (`hubs`), whose every job has its own tile instead.
/// Pure, so a unit test proves nothing built is ever missing from Home.
enum HomeShelves {
    struct Shelf: Equatable, Identifiable {
        let id: String
        let title: String
        let line: String
        let icon: String
        let hex: UInt32
        let tools: [String]
    }

    /// Tab names are one short word (two at most) so every tab fits one line under its icon (Manan, 23 Nov: "Contacts
    /// & phone" squeezed onto two lines looked crammed). A unit test holds them to this.
    static let maxTitleLength = 10

    /// A tab never holds more than this many tools (four rows of three): its page has the same room as Business's,
    /// which fits twelve on the short test phone.
    static let maxPerTab = 12
    /// Tools that are only a menu of jobs (Audio Editor, Notes from Speech). Each of their jobs has its own tile, so a
    /// tile for the menu would repeat them; search still finds the menu.
    static let hubs: Set<String> = ["audiostudio", "speechnotes"]
    /// 4 Dec audit: jobs also reached from another tool's "Also in this tool". They keep their own place on the Tools page
    /// (Manan: "we cannot hide any tools from the tools page"); File options offers the main tool instead, so no repeats.
    static let folded: Set<String> = ["shrinkphotos", "shrinkvideos", "audiocompress", "funny", "untangle", "warranty", "audioconvert", "light"]
    /// Business has its own page with no hero above the grid, so four rows of three fit there.
    static let maxBusinessTiles = 12

    static let all: [Shelf] = [
        Shelf(id: "camera", title: "Camera", line: "Point your camera: fix a problem, scan, identify, measure, read a menu",
              icon: "camera.fill", hex: 0x0EA5E9,
              tools: ["fixit", "parksign", "scan", "identify", "procam", "measure", "qrwifi", "menu", "cards", "datagrab", "colorvision"]),
        Shelf(id: "photos", title: "Photos", line: "Fix, cut out, hide, join and find your photos",
              icon: "photo.on.rectangle.angled", hex: 0xEC4899,
              tools: ["studio", "sticker", "collage", "comicstrip", "scenes", "meme", "scrub", "faceemoji", "stitch", "formatfix", "memory"]),
        Shelf(id: "video", title: "Video", line: "Shrink, trim, add effects, post, or make one from photos",
              icon: "film.fill", hex: 0x8B5CF6,
              tools: ["video", "beatreel", "trailer", "celebrate", "funny", "post", "animate", "fitit"]),
        Shelf(id: "pdf", title: "Documents", line: "Sign, black out, fill, organize, lock and open files",
              icon: "doc.richtext.fill", hex: 0xEF4444,
              tools: ["pdfsign", "pdfredact", "pdfform", "pdfannotate", "pdfpages", "pdfconvert", "pdfprotect", "pdfsearchable", "zipmaker", "fileviewer"]),
        Shelf(id: "audio", title: "Audio", line: "Edit recordings, ringtones, song info, sounds to sleep to",
              icon: "waveform", hex: 0xF59E0B,
              tools: ["audioedit", "ringtone", "audiomix", "audioclean", "audiocompress", "audioconvert", "audiotags", "soundboard", "audiolab", "rest"]),
        Shelf(id: "words", title: "Words", line: "Write, translate, notes from speech, read aloud, spot scams, think",
              icon: "text.bubble.fill", hex: 0x22C55E,
              tools: ["textstudio", "translate", "voicenotes", "meetingnotes", "seeread", "shield", "terms", "thinking"]),
        Shelf(id: "day", title: "Everyday", line: "Medicine, plans, bills, moods, prices and receipts",
              icon: "sun.max.fill", hex: 0xF97316,
              tools: ["subfinder", "billsplit", "inventory", "medreminder", "untangle", "planner", "brief", "daydiary", "sorted", "warranty", "pricewatch", "pricecheck"]),
        Shelf(id: "phone", title: "Phone", line: "Find your phone, contacts, flashlight, free up space, a speedometer and a private vault",
              icon: "iphone", hex: 0x14B8A6,
              tools: ["contacts", "findphone", "light", "cleaner", "reclaim", "shrinkvideos", "shrinkphotos", "gpsdash", "accident", "vault"]),
    ]

    /// Which section a ready-made flow sits under on Home › See all (Manan, 25 Nov: the map, then the ready-made flows of
    /// each section). By what the flow starts from — a camera shot of paper, a photo, a video, a document, words, sound —
    /// and, for a few, by what it's for (a receipt is the day's money, not the camera). Every flow lands in exactly one
    /// section; a unit test holds that. Pure.
    static func shelf(ofFlow c: Chain) -> String {
        if let s = flowFor[c.id] { return s }
        guard let b = c.steps.first?.block else { return "words" }
        switch b {
        case .readText, .identify, .readCode, .businessCard, .wifiQr: return "camera"
        case .photoPdf, .stamp, .watermark, .pdfShrink, .pdfLock, .pdfPages, .pdfText, .textPdf: return "pdf"
        case .speechText, .summarize, .cleanText, .rewrite, .translate, .scamCheck, .cleanLinks, .pullDetails, .readAloud, .makeQr, .pageText: return "words"
        case .voiceChange: return "audio"
        case .chatLink, .contactQr: return "phone"
        case .pullReceipt, .expenseRow, .addToList, .returnBy, .priceCompare: return "day"
        case .videoShrink, .videoStill, .videoMute, .videoAudio, .videoTrim, .videoGif, .videoRotate, .videoVertical, .videoCaptions,
             .videoSpeed, .videoLoop, .videoCelebrate, .postTo: return "video"
        default: return "photos"
        }
    }
    /// Flows that belong with what they're for rather than what they start from.
    static let flowFor: [String: String] = [
        "receipt-to-row": "day", "receipt-run": "day", "return-by": "day", "shelf-best-deal": "day",
        "chat-scam": "words", "letter-listen": "words", "photo-words": "words", "photo-listen": "words",
        "where-i-am": "phone", "signature-contact": "phone", "card-to-contact": "phone",
    ]
    /// The ready-made flows of one section, in the order they're listed.
    static func flows(_ shelf: String) -> [Chain] { ChainTemplates.listed.filter { Self.shelf(ofFlow: $0) == shelf } }

    /// Tools Home opens straight from their own tile (no shelf needed).
    static let ownTiles: Set<String> = []

    /// The shelf a tool sits on, if any.
    static func shelf(of tool: String) -> Shelf? { all.first { $0.tools.contains(tool) } }

    /// "I run a small business" (Manan, 23 Nov: the Business tab shows only when the person says they're a business,
    /// in Settings or on the welcome screen, and Home adjusts). Off by default.
    static let businessKey = "tenzy.business"
    static var businessOn: Bool { UserDefaults.standard.bool(forKey: businessKey) }

    /// The Business tab. Its tiles are jobs (`businessJobs`), not general tools, so nothing repeats another tab.
    static let business = Shelf(id: "business", title: "Business", line: "Expenses, product photos, customers, contracts and QR codes",
                                icon: "briefcase.fill", hex: 0x0D9488, tools: [])

    /// Tools made for running a business. Their tile is on the Business tab only (search still finds them).
    static var businessTools: Set<String> { Set(businessJobs.compactMap(\.tool)) }

    /// Home's tabs: the eight for everyone, plus Business for people who run one (then the grid is 3 x 3).
    static func tabs(business: Bool) -> [Shelf] { business ? all + [Self.business] : all }

    /// One Business job: a ready-made chain run straight away, or a tool. Every one has a job name that fits a tile.
    struct BusinessJob: Equatable, Identifiable {
        let id: String
        let title: String
        let icon: String
        let chain: String?     // a ready-made chain id (ChainTemplates)
        let tool: String?      // or a tool id
        /// The picture on its tile: its tool's art, or the art of the tool that does the job.
        var art: String {
            if let tool { return tool }
            return ["expense": "receipt", "product": "studio", "customer": "cards", "contract": "pdfsign", "reviewqr": "qrwifi",
                    "mycard": "contacts", "promo": "post"][id] ?? id
        }
    }
    static let businessJobs: [BusinessJob] = [
        BusinessJob(id: "invoice", title: "Send an invoice", icon: "doc.text.fill", chain: nil, tool: "invoice"),
        BusinessJob(id: "mileage", title: "Log business miles", icon: "car.fill", chain: nil, tool: "mileage"),
        BusinessJob(id: "pricelist", title: "My price list", icon: "list.bullet.rectangle.fill", chain: nil, tool: "pricelist"),
        BusinessJob(id: "expense", title: "Log an expense", icon: "receipt.fill", chain: "receipt-run", tool: nil),
        BusinessJob(id: "product", title: "Product photo to sell", icon: "bag.fill", chain: "photo-sell", tool: nil),
        BusinessJob(id: "customer", title: "Save a customer", icon: "person.crop.rectangle.fill", chain: "card-to-contact", tool: nil),
        BusinessJob(id: "contract", title: "Sign and send back", icon: "signature", chain: "sign-and-send", tool: nil),
        BusinessJob(id: "reviewqr", title: "Make a QR code", icon: "qrcode", chain: "text-to-qr", tool: nil),
        BusinessJob(id: "mycard", title: "Share my contact", icon: "person.text.rectangle.fill", chain: "contact-qr", tool: nil),
        BusinessJob(id: "promo", title: "Post a promo video", icon: "megaphone.fill", chain: "video-post", tool: nil),
    ]

    /// What each Home tile says: the job, in the words people search with (Manan, 23 Nov, UX audit decision 1:
    /// "Scan a document", not "Scan"; "Copy a table", not "Data Grabber"). The tool keeps its own name on
    /// its own screen. Every name fits two lines on the narrowest iPhone (a unit test measures it).
    static let jobNames: [String: String] = [
        "scan": "Scan a document", "identify": "What is this?", "procam": "Take better photos", "measure": "Measure a room",
        "qrwifi": "Scan a QR code", "menu": "Read a menu", "cards": "Save a business card",
        "datagrab": "Copy a table", "colorvision": "Tell colors apart",
        "studio": "Fix a photo", "sticker": "Make a sticker", "collage": "Make a collage", "comicstrip": "Make a comic", "scenes": "Put me in a scene", "meme": "Make a meme",
        "scrub": "Hide faces and location", "stitch": "Join screenshots", "formatfix": "Fix files that won't open",
        "memory": "Find a photo", "faceemoji": "Cover faces with emoji",
        "video": "Shrink or trim a video", "celebrate": "Add effects to a video", "post": "Size a video for social", "funny": "Add a funny moment", "beatreel": "Make a reel to the beat", "trailer": "Make a movie trailer",
        "animate": "Turn photos into a video", "fitit": "Fit under a size limit",
        "pdfsign": "Sign a PDF", "pdfredact": "Black out text", "pdfform": "Fill in a form", "pdfannotate": "Mark up a PDF",
        "pdfpages": "Reorder PDF pages", "pdfconvert": "PDF to photos or text", "pdfprotect": "Lock a PDF",
        "zipmaker": "Zip files together", "fileviewer": "Open any file", "pdfsearchable": "Make a PDF searchable",
        "audiostudio": "Edit a recording", "audioedit": "Trim a recording", "ringtone": "Make a ringtone",
        "audiomix": "Join clips or change speed", "audioclean": "Clean up a recording", "audiocompress": "Shrink a recording",
        "audioconvert": "Change audio format", "audiotags": "Name a song or recording",
        "soundboard": "Change your voice", "audiolab": "Tune an instrument", "rest": "Sleep sounds",
        "textstudio": "Fix or rewrite text", "translate": "Translate anything", "speechnotes": "Notes from speech", "voicenotes": "Talk and take notes", "meetingnotes": "Notes from a meeting",
        "seeread": "Magnify and read aloud", "shield": "Is this a scam?", "thinking": "Think it through",
        "medreminder": "Medicine reminders", "untangle": "Plan my day", "planner": "Photo to checklist",
        "brief": "Morning summary", "daydiary": "Mood diary", "sorted": "Track a bill", "warranty": "Keep receipts",
        "pricewatch": "Watch a price", "pricecheck": "Compare prices",
        "contacts": "Contacts and backup", "light": "Flashlight and SOS", "fixit": "Fix a problem", "parksign": "Read a parking sign", "billsplit": "Split a bill", "accident": "After a car accident", "inventory": "List what you own", "subfinder": "Find your subscriptions", "terms": "Explain the fine print", "findphone": "Clap to find your phone", "cleaner": "Free up space",
        "reclaim": "Free up gigabytes", "shrinkvideos": "Shrink big videos", "shrinkphotos": "Shrink big photos",
        "gpsdash": "Find my car", "vault": "Hide private photos",
    ]
    static func jobName(_ id: String) -> String? { jobNames[id] }

    /// Every tool id Home reaches: its shelves, its own tiles, and the tools each "start with what you have" tile
    /// offers. A tool that lives inside another one (`homes`) counts when that one is reached.
    static func reached(handoff: (ChainKind) -> [String], homes: [String: String]) -> Set<String> {
        var ids = Set(all.flatMap(\.tools)).union(ownTiles)
        for kind in [ChainKind.image, .video, .audio, .pdf, .file, .text] { ids.formUnion(handoff(kind)) }
        for (child, parent) in homes where ids.contains(parent) { ids.insert(child) }
        return ids
    }
}

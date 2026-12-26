import AVFoundation
import Photos
import UIKit
import Vision
import UniformTypeIdentifiers

/// "Show me only the receipts" — when a tool asks for a photo, the photos that look like what it needs come first,
/// so nobody scrolls through hundreds of pictures (Manan, 22 Nov: "if they go into the warranty flow and click on
/// photo, we only show the warranties that are present in their photos… and this is for each and every tool").
///
/// Each photo is read once, on the phone, at a small size: Vision's scene labels, a fast text read, faces and codes.
/// What it found is kept in a small cache keyed by the photo and its edit date, so the second time is instant and a
/// photo is never read twice. Nothing leaves the phone. Scoring is pure so it's unit-tested.
enum PhotoFinder {
    /// What a tool is looking for.
    enum Kind: String, CaseIterable, Codable {
        case receipt, document, card, menu, face, people, board, screenshot, code, product
        /// Tables: rows and columns of writing, or a ruled grid (25 Dec: "Copy a table" was offered letters and pages of prose).
        case table
        /// Posters, flyers and invitations: a date and a time, or the words events use (25 Dec audit: Data Grabber's Event looked for pages of print).
        case event
        /// No filter: every recent photo, newest first — for tools that take any photos, with swipe-to-select.
        case any
        /// Every recent photo you took, newest first, screenshots left out — for stickers, collages, memes, a better look
        /// (11 Dec: Sticker Maker opened on a wall of email screenshots).
        case photo

        var title: String {
            switch self {
            case .receipt: return "Receipts and warranty cards"
            case .document: return "Documents and letters"
            case .table: return "Tables and spreadsheets"
            case .event: return "Posters, flyers and invitations"
            case .card: return "Business cards"
            case .menu: return "Menus"
            case .face: return "Photos of a face"
            case .people: return "Photos with people in them"
            case .any: return "Your photos"
            case .photo: return "Your photos"
            case .board: return "Whiteboards, lists and calendars"
            case .screenshot: return "Screenshots"
            case .code: return "Photos with a QR code or barcode"
            case .product: return "Things you might sell or list"
            }
        }
        /// What the finder is looking for, in plain words, shown above the photos it found.
        var lookingFor: String {
            switch self {
            case .receipt: return "Looking for receipts, invoices and warranty cards — paper or screenshots."
            case .document: return "Looking for letters, bills, forms and pages of print."
            case .table: return "Looking for tables: rows and columns, ruled grids, timetables and spreadsheets."
            case .event: return "Looking for posters, flyers and invitations with a date on them."
            case .card: return "Looking for business cards — a name with a phone number or email."
            case .menu: return "Looking for restaurant menus and price boards, in any language."
            case .face: return "Looking for photos with one clear face."
            case .people: return "Looking for photos with people in them."
            case .any: return "Your newest photos first."
            case .photo: return "Your newest photos first — screenshots left out."
            case .board: return "Looking for whiteboards, calendars, notes and to-do lists."
            case .screenshot: return "Looking for your screenshots."
            case .code: return "Looking for photos with a QR code or barcode in them."
            case .product: return "Looking for photos of things — not people or screenshots."
            }
        }
        var icon: String {
            switch self {
            case .receipt: return "receipt"
            case .document: return "doc.text"
            case .table: return "tablecells"
            case .event: return "calendar"
            case .card: return "person.text.rectangle"
            case .menu: return "fork.knife"
            case .face: return "person.crop.square"
            case .people: return "person.2.fill"
            case .any, .photo: return "photo.on.rectangle"
            case .board: return "list.bullet.rectangle"
            case .screenshot: return "iphone"
            case .code: return "qrcode"
            case .product: return "shippingbox"
            }
        }
    }

    /// What reading one photo found.
    struct Seen: Codable, Equatable {
        var modified: Double
        var labels: [String]
        var text: String
        var faces: Int
        var codes: Int
        var screenshot: Bool
        /// Faces, codes and writing were all really looked for. nil: looked at before 23 Dec, or only in part. Only a picture that
        /// was fully looked at may ever be called clutter.
        var checked: Bool?
        /// 0…1: how much it looks like a table (TableShape: rows and columns of writing, ruled lines). nil: looked at before 25 Dec.
        var table: Double? = nil
    }

    // MARK: scoring (pure)

    private static func hits(_ t: String, _ words: [String]) -> Int { words.reduce(0) { $0 + (t.contains($1) ? 1 : 0) } }
    private static func matches(_ t: String, _ pattern: String) -> Int {
        (try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]))?.numberOfMatches(in: t, range: NSRange(t.startIndex..., in: t)) ?? 0
    }

    /// How strongly a photo looks like `kind` — 0 means "not at all"; anything at or above `threshold` is shown first.
    /// Food words menus use, in many languages and scripts (counted once each).
    static let foodWords = ["menu", "appetizer", "appetiser", "starters", "entree", "entrée", "mains", "main course", "dessert", "desserts",
                            "drinks", "beverages", "salad", "chicken", "beef", "pork", "lamb", "fish", "shrimp", "prawn", "pasta", "pizza",
                            "soup", "rice", "noodle", "burger", "sandwich", "wine", "beer", "coffee", "tea", "latte", "juice", "smoothie",
                            "shake", "ice cream", "scoop", "sundae", "cake", "pastry", "fries", "curry", "biryani", "paneer", "naan",
                            "dosa", "thali", "kulfi", "falooda", "lassi", "taco", "burrito", "sushi", "ramen", "tofu", "dumpling",
                            "breakfast", "lunch", "dinner", "combo", "platter", "sides", "kids menu", "vegetarian", "vegan", "gluten",
                            "postre", "bebidas", "plato", "boissons", "plats", "getränke", "vorspeise", "bevande", "primi", "secondi",
                            "元", "饭", "面", "汤", "鸡", "鱼", "肉", "菜", "粥", "虾", "牛", "豆腐", "炒", "套餐",
                            "ラーメン", "定食", "円", "寿司", "메뉴", "밥", "₹", "€", "£", "¥",
                            // 23 Nov: a steakhouse menu and an Indian menu board were missed
                            "steak", "ribeye", "filet", "sirloin", "lobster", "scallop", "salmon", "bisque", "entrées", "sides",
                            "appetizers", "soups", "salads", "sauce", "tikka", "masala", "tandoor", "kebab", "samosa", "idly", "vada",
                            "dosas", "uttapam", "gravies", "chaat", "pulao", "manchurian", "gobi", "roti", "kulcha", "chai", "pastries",
                            "wings", "fries", "nachos", "quesadilla", "noodles", "fried rice", "special", "specials"]
    /// Words that mean money apps and statements, not a menu or a shop receipt.
    static let financeWords = ["shares", "portfolio", "market value", "total return", "today's return", "position", "p&l", "dividend",
                               "balance", "available", "account", "transfer", "deposit", "withdraw", "stock", "equity", "options",
                               "average cost", "buying power", "net worth", "crypto"]

    static func score(_ s: Seen, for kind: Kind) -> Double {
        let t = s.text.lowercased()
        let words = t.split { $0 == " " || $0 == "\n" }.count
        let label = { (names: [String]) in names.contains { n in s.labels.contains { $0.contains(n) } } ? 1.0 : 0.0 }
        let money = Double(min(6, matches(t, #"\d+[.,]\d{2}\b"#)))
        switch kind {
        case .receipt:
            let words = hits(t, ["total", "subtotal", "tax", "receipt", "invoice", "visa", "mastercard", "amex", "debit", "cash",
                                 "change due", "qty", "order #", "order no", "store #", "thank you for", "warranty", "guarantee",
                                 "serial", "s/n", "model no", "purchase date", "proof of purchase", "return policy", "valid until"])
            return Double(words) * 1.2 + money * 0.6 + label(["receipt", "document", "paper"]) * 1.5 - (s.screenshot ? 1 : 0)
                - Double(hits(t, financeWords)) * 1.5
        case .document:
            return (words > 60 ? 2.5 : words > 25 ? 1.5 : 0) + label(["document", "paper", "text", "letter"]) * 1.5
                + Double(hits(t, ["dear", "sincerely", "page ", "account", "date:", "re:", "agreement", "form"])) * 0.6 - (s.screenshot ? 1.5 : 0)
        case .table:
            // Rows and columns, measured from where the writing stands and the ruled lines, never from how much writing there is.
            let heads = Double(min(3, hits(t, ["total", "qty", "quantity", "amount", "date", "price", "item", "name", "no.", "units"])))
            return (s.table ?? 0) * 4 + (s.table ?? 0 > 0 ? heads * 0.2 : 0)
        case .event:
            let mon = "(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|ene|abr|ago|dic|janv|févr|fev|avr|mai|juin|juil|août|aout|déc|märz|maerz|okt|dez|gen|mag|giu|lug|set|ott)"
            let months = matches(t, #"\b"# + mon + #"[a-zé]*\.?\s+\d{1,2}\b|\b\d{1,2}\.?\s+(de\s+|di\s+)?"# + mon + #"|\b\d{1,2}[/.]\d{1,2}([/.]\d{2,4})?\b"#) > 0 ? 1.4 : 0
            let time = matches(t, #"\b\d{1,2}(:\d{2})?\s?(am|pm)\b|\b\d{1,2}:\d{2}\b"#) > 0 ? 1.0 : 0
            let what = Double(min(3, hits(t, ["join us", "invite", "invitation", "rsvp", "party", "concert", "festival", "workshop", "webinar", "meeting",
                                               "conference", "doors", "tickets", "admission", "celebrate", "wedding", "birthday", "saturday", "sunday", "friday", "venue",
                                               "invit", "cumplea", "fiesta", "boda", "sábado", "domingo", "anniversaire", "fête", "samedi", "einladung", "geburtstag",
                                               "samstag", "festa", "compleanno", "sabato", "aniversário", "convite"])))
            return months + time + what * 0.6 - (s.screenshot ? 0.5 : 0) - (money >= 4 ? 1.5 : 0) - (words > 200 ? 1 : 0)
        case .card:
            let phone = matches(t, #"\+?\d[\d\s().-]{7,}\d"#) > 0 ? 1.5 : 0
            let email = matches(t, #"[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,}"#) > 0 ? 1.5 : 0
            let web = matches(t, #"(www\.|\.com\b|\.io\b|\.co\b)"#) > 0 ? 0.7 : 0
            return phone + email + web + (words > 3 && words < 70 ? 0.8 : -1) + label(["business card", "card"]) * 1.0 - (s.screenshot ? 2 : 0)
        case .menu:
            // A menu is food words AND a column of prices (or Vision calling it a menu). Prices alone — a stock app, a
            // bank statement — never are.
            let food = Double(min(8, hits(t, foodWords)))
            let prices = Double(min(10, matches(t, #"(?m)(\$|€|£|¥|₹)\s?\d|\d+(\.\d{2})?\s?(元|円)|\d+[.,]\d{2}\s*$"#)))
            let finance = Double(hits(t, financeWords))
            guard food >= 2 || label(["menu"]) > 0 else { return 0 }
            return food * 0.6 + prices * 0.3 + label(["menu", "restaurant", "cafe"]) * 1.5 - finance * 1.5 - (s.screenshot ? 1.0 : 0)
        case .face:
            return s.faces == 1 ? 3 : (s.faces > 1 ? 1 : 0) - (s.screenshot ? 2 : 0) - (words > 20 ? 1 : 0)
        case .any:
            return threshold
        case .photo:
            return s.screenshot ? 0 : threshold
        case .people:
            return (s.faces > 0 ? 3 : 0) - (s.screenshot ? 2 : 0) - (words > 20 ? 1 : 0)
        case .board:
            return label(["whiteboard", "blackboard", "chalkboard", "handwriting", "calendar", "sticky note", "notebook"]) * 2.5
                + Double(hits(t, ["monday", "tuesday", "wednesday", "thursday", "friday", "to do", "todo", "groceries", "list"])) * 0.6
        case .screenshot:
            return s.screenshot ? 3 : 0
        case .code:
            return s.codes > 0 ? 3 : 0
        case .product:
            return label(["shoe", "bag", "furniture", "chair", "table", "lamp", "toy", "clothing", "jacket", "bottle", "watch",
                          "phone", "laptop", "camera", "bicycle", "book"]) * 2 + (s.faces == 0 ? 0.5 : -1) - (s.screenshot ? 2 : 0) - (words > 30 ? 1 : 0)
        }
    }

    static let threshold = 2.4

    // MARK: reading photos (on device)

    private static var cacheURL: URL {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent("photo-finder-v4.json")   // v4: readings that lost their text to a failed classifier are redone
    }
    static func loadCache() -> [String: Seen] {
        (try? Data(contentsOf: cacheURL)).flatMap { try? JSONDecoder().decode([String: Seen].self, from: $0) } ?? [:]
    }
    static func saveCache(_ c: [String: Seen]) {
        if let d = try? JSONEncoder().encode(c) { try? d.write(to: cacheURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    /// The newest photos (not videos), up to `limit` — what the finder looks through.
    static func recentPhotos(limit: Int) -> [PHAsset] {
        let o = PHFetchOptions()
        o.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        o.fetchLimit = limit
        let r = PHAsset.fetchAssets(with: .image, options: o)
        var out: [PHAsset] = []; out.reserveCapacity(r.count)
        r.enumerateObjects { a, _, _ in out.append(a) }
        return out
    }

    /// 7 Dec (Manan: a receipts test run sat on "photo 7 of 23" for 4 minutes): a photo kept only in iCloud can be asked
    /// for and never answered (no network, a stalled download), and this waited forever, so the whole run hung. Now a
    /// photo that hasn't arrived in `wait` seconds is given up on (the request is cancelled) and the run moves on.
    ///
    /// 22 Dec (Manan: "Looking at photo 1 of 25" for 33 seconds): what's on the phone is asked for first and comes at once;
    /// iCloud is only asked when it isn't, and never for longer than `wait`.
    static func image(_ a: PHAsset, side: CGFloat, wait: Double = 8) async -> UIImage? {
        switch await load(a, side: side, cloud: false, wait: 4) {
        case .image(let i): return i
        case .cloudOnly, .failed:
            if case .image(let i) = await load(a, side: side, cloud: true, wait: wait) { return i }
            return nil
        }
    }

    enum Loaded: @unchecked Sendable { case image(UIImage), cloudOnly, failed }

    /// One photo at a size. `cloud: false` never touches the network: it answers at once with the picture, or that it's only in iCloud.
    static func load(_ a: PHAsset, side: CGFloat, cloud: Bool, wait: Double) async -> Loaded {
        nonisolated(unsafe) let asset = a
        let held = RequestHold()
        let got = await Deadline.wait(for: cloud ? .icloud : .photos, wait) { () async -> Loaded in
            let opt = PHImageRequestOptions()
            opt.deliveryMode = .highQualityFormat; opt.resizeMode = .fast; opt.isNetworkAccessAllowed = cloud; opt.isSynchronous = false
            final class Once: @unchecked Sendable {
                private let lock = NSLock(); private var c: CheckedContinuation<Loaded, Never>?
                init(_ c: CheckedContinuation<Loaded, Never>) { self.c = c }
                func give(_ v: Loaded) { lock.lock(); let k = c; c = nil; lock.unlock(); k?.resume(returning: v) }
            }
            return await withCheckedContinuation { (c: CheckedContinuation<Loaded, Never>) in
                let once = Once(c)
                held.id = PHImageManager.default().requestImage(for: asset, targetSize: CGSize(width: side, height: side), contentMode: .aspectFit, options: opt) { im, info in
                    if (info?[PHImageResultIsDegradedKey] as? Bool) == true { return }
                    if let im { once.give(.image(im)) } else { once.give((info?[PHImageResultIsInCloudKey] as? Bool) == true ? .cloudOnly : .failed) }
                }
            }
        }
        if got == nil { held.cancel() }        // given up on: nothing goes on downloading behind it
        return got ?? (cloud ? .failed : .cloudOnly)
    }
    final class RequestHold: @unchecked Sendable {
        private let lock = NSLock(); private var _id = PHInvalidImageRequestID
        var id: PHImageRequestID { get { lock.lock(); defer { lock.unlock() }; return _id } set { lock.lock(); _id = newValue; lock.unlock() } }
        func cancel() { if id != PHInvalidImageRequestID { PHImageManager.default().cancelImageRequest(id) } }
    }

    /// The photo's own file, untouched — so a flow that strips location or shrinks it works on the real bytes and its
    /// real size (a re-saved copy would lose the details and could even be bigger than what the person picked).
    static func original(_ a: PHAsset, progress: ((Double) -> Void)? = nil) async -> (Data, String)? {
        guard let r = await PhotoFetch.data(a, progress: progress) else { return nil }
        return (r.0, r.1.flatMap { UTType($0)?.preferredFilenameExtension } ?? "jpg")
    }

    /// Every photo's quick look: what's on the phone first, in seconds; what is only in iCloud last and never for long (see
    /// `PhotoSweep`). What was learned is saved, so the next run is instant.
    /// `left`: the photos iCloud didn't hand over.
    static func readAll(_ assets: [PHAsset], left: (([String]) -> Void)? = nil, progress: ((Double, String) -> Void)? = nil) async -> [String: Seen] {
        let bar = LiveBar(total: Double(assets.count)) { f, w in progress?(f, w) }
        let r = await PhotoSweep.look(assets.map(SweepPhoto.init), cache: loadCache(), bar: bar)
        bar.finish(); saveCache(r.cache); left?(r.stuck)
        return r.cache
    }
    /// For a row of photos fetched one after another: iCloud gets two chances to stay silent, then only what's on the phone is used,
    /// so ten missing photos cost seconds, not minutes.
    final class Patience: @unchecked Sendable {
        private let lock = NSLock(); private var misses = 0
        var left: Bool { lock.lock(); defer { lock.unlock() }; return misses < 2 }
        func note(_ ok: Bool) { lock.lock(); misses = ok ? 0 : misses + 1; lock.unlock() }
    }
    static func image(_ a: PHAsset, side: CGFloat, patience: Patience) async -> UIImage? {
        if case .image(let i) = await load(a, side: side, cloud: false, wait: 4) { return i }
        guard patience.left, !Task.isCancelled else { return nil }
        if case .image(let i) = await load(a, side: side, cloud: true, wait: 8) { patience.note(true); return i }
        patience.note(false); return nil
    }

    /// Read one photo: labels, a fast text pass, faces, codes. Small image, one handler — about 0.1 s on a phone.
    static func read(_ a: PHAsset) async -> Seen? {
        guard let img = await image(a, side: 720) else { return nil }
        return await look(at: img, modified: a.modificationDate?.timeIntervalSince1970 ?? 0, screenshot: a.mediaSubtypes.contains(.photoScreenshot)) { await image(a, side: $0) }
    }

    /// The quick look at one small picture; `sharper` gets it bigger when it's packed with small writing. nil when Vision didn't
    /// answer in time: it isn't remembered, so it's looked at again next time.
    static func look(at img: UIImage, modified: Double, screenshot shot: Bool, forReceipts brief: Bool = false, sharper: @escaping @Sendable (CGFloat) async -> UIImage?) async -> Seen? {
        guard let cg = img.cgImage else { return nil }
        let seen = await Deadline.wait(for: .vision, 10) { await OffPool.run { () -> (labels: [String], text: String, faces: Int, codes: Int, dense: Bool, checked: Bool, table: Double)? in
            var checked = !brief
            let cls = VNClassifyImageRequest()
            let lines = VNDetectTextRectanglesRequest()      // where writing is, in any script — cheap
            let face = VNDetectFaceRectanglesRequest()
            let code = VNDetectBarcodesRequest()
            let handler = VNImageRequestHandler(cgImage: cg, options: [:])
            // Each look on its own (5 Dec): one batch meant that when the scene classifier couldn't load its model (it can't
            // in the simulator, and can fail on a phone short of memory), the text, face and code looks came back empty
            // too, so a business card or receipt photo scored zero and the autoruns found nothing.
            // Looking for receipts only, faces and codes don't matter, and a picture with hardly any writing isn't read at all:
            // that's most of a camera roll, passed in a fraction of the time.
            for r in (brief ? [lines] : [lines, face, code]) as [VNRequest] { if !handler.surely(r) { checked = false } }
            // Where the writing is wasn't answered: not looked at, which is not the same as nothing there.
            if lines.results == nil { return nil }
            // A classifier that couldn't load isn't loaded again for every photo: that's most of a photo's time, for nothing.
            if ClassifierState.shared.usable, !brief || (lines.results?.count ?? 0) >= 5 { do { try handler.look([cls]); ClassifierState.shared.worked() } catch { ClassifierState.shared.failed() } }
            let labels = (cls.results ?? []).filter { $0.confidence > 0.25 }.prefix(12).map { $0.identifier.lowercased().replacingOccurrences(of: "_", with: " ") }
            // Only photos with real writing on them are read word by word — carefully, in whatever language it's in
            // (a Chinese menu read by the quick English-only pass came back empty).
            var text = ""
            let found = lines.results?.count ?? 0
            if found >= (brief ? 5 : 3) {
                let txt = VNRecognizeTextRequest()
                txt.recognitionLevel = .accurate; txt.usesLanguageCorrection = false; txt.automaticallyDetectsLanguage = true
                if !handler.surely(txt) { return nil }
                text = (txt.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: "\n")
            }
            // Is it a table? Where the writing stands (rows and columns) and any ruled lines (TableShape) — no words needed.
            let boxes = (lines.results ?? []).map { o in CGRect(x: o.boundingBox.minX, y: 1 - o.boundingBox.maxY, width: o.boundingBox.width, height: o.boundingBox.height) }
            let gw = TableShape.lineWidth, gh = max(8, Int(Double(gw) * Double(cg.height) / Double(max(1, cg.width))))
            let table = boxes.count >= 6 ? GrayPixels.read(cg, w: gw, h: gh, quality: .medium).map { TableShape.score(boxes: boxes, grey: $0, w: gw, h: gh) } ?? TableShape.layoutScore(boxes) : 0
            return (labels: Array(labels), text: text, faces: face.results?.count ?? 0, codes: code.results?.count ?? 0, dense: found >= 25, checked: checked, table: table)
        } } ?? nil
        guard let quick = seen else { return nil }
        // A page packed with small writing (a menu board, a full menu, a statement) is unreadable at 720 px: read it
        // again sharper, so what's on it is actually known (23 Nov: menu boards weren't found).
        var text = quick.text
        let enough = brief && score(Seen(modified: modified, labels: quick.labels, text: text, faces: 0, codes: 0, screenshot: shot), for: .receipt) >= threshold   // a receipt is read in full anyway
        if quick.dense, text.count < 900, !enough, let big = await sharper(1800), let bcg = big.cgImage {
            text = await Deadline.wait(for: .vision) { await OffPool.run { () -> String in
                let txt = VNRecognizeTextRequest()
                txt.recognitionLevel = .accurate; txt.usesLanguageCorrection = false; txt.automaticallyDetectsLanguage = true
                txt.minimumTextHeight = 0.008
                try? VNImageRequestHandler(cgImage: bcg, options: [:]).look([txt])
                return (txt.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: "\n")
            } } ?? text
        }
        return Seen(modified: modified, labels: quick.labels, text: String(text.prefix(2000)),
                    faces: quick.faces, codes: quick.codes, screenshot: shot, checked: quick.checked, table: quick.table)
    }
}

/// Runs the look-through for one kind, newest first, publishing matches as they're found so the first ones show in a
/// second or two, with an honest "Looking through your photos — 120 of 500".
@MainActor final class PhotoFinderModel: ObservableObject {
    @Published private(set) var matches: [PHAsset] = []
    @Published private(set) var looked = 0
    @Published private(set) var total = 0
    @Published private(set) var finished = false
    @Published private(set) var access: PHAuthorizationStatus = PHPhotoLibrary.authorizationStatus(for: .readWrite)
    private var task: Task<Void, Never>?

    func start(_ kind: PhotoFinder.Kind, limit: Int = 600) {
        task?.cancel()
        task = Task {
            if access == .notDetermined { access = await PHPhotoLibrary.requestAuthorization(for: .readWrite) }
            guard access == .authorized || access == .limited else { finished = true; return }
            // Kinds found by their words can use what Search My Photos already read (the whole library); the rest look
            // through the newest photos themselves.
            let byText: Set<PhotoFinder.Kind> = [.receipt, .document, .card, .menu, .board, .event]   // not .table: the word index has no layout
            let index: [String: MemoryEngine.Entry] = byText.contains(kind)
                ? Dictionary(MemoryEngine.loadCache().map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a }) : [:]
            let assets = PhotoFinder.recentPhotos(limit: kind == .any || kind == .photo ? 2000 : (index.count > 200 ? 12000 : limit))
            total = assets.count; looked = 0; matches = []; finished = false
            // Any photo will do: show them all at once — nothing to read.
            if kind == .any { matches = assets; looked = assets.count; finished = true; return }
            if kind == .photo { matches = assets.filter { !$0.mediaSubtypes.contains(.photoScreenshot) }; looked = assets.count; finished = true; return }
            let cache = await offMain { PhotoFinder.loadCache() }
            self.kind = kind
            // What's known already, at once. Then the newest few hundred that aren't, carefully, in any language: the ones on the phone
            // first, the ones only in iCloud last and never for long. Older ones use what Search My Photos already read, so the
            // whole library is searched without reading 9,000 photos again.
            var todo: [PHAsset] = [], known: [(PHAsset, Double)] = [], passed = 0
            for (n, a) in assets.enumerated() {
                let mod = a.modificationDate?.timeIntervalSince1970 ?? 0
                // A table needs where the writing stood, which readings before 25 Dec didn't keep: those are looked at again.
                if let s = cache[a.localIdentifier], s.modified == mod, kind != .table || s.table != nil { passed += 1; let sc = PhotoFinder.score(s, for: kind); if sc >= PhotoFinder.threshold { known.append((a, sc)) } }
                else if n < limit { todo.append(a) }
                else {
                    passed += 1
                    if kind != .table, let e = index[a.localIdentifier], e.readOK ?? true {
                        let sc = PhotoFinder.score(PhotoFinder.Seen(modified: mod, labels: e.labels ?? [], text: String(e.text.prefix(1200)), faces: 0, codes: 0, screenshot: e.isScreenshot ?? a.mediaSubtypes.contains(.photoScreenshot)), for: kind)
                        if sc >= PhotoFinder.threshold { known.append((a, sc)) }
                    }
                }
            }
            scored = known; matches = known.map(\.0); looked = passed       // newest first already
            let byID = Dictionary(todo.map { ($0.localIdentifier, $0) }, uniquingKeysWith: { a, _ in a }), bar = LiveBar(total: Double(todo.count)) { _, _ in }
            let r = await PhotoSweep.look(todo.map(SweepPhoto.init), cache: cache, bar: bar) { p, seen, _ in
                await MainActor.run { [weak self] in guard let self, !Task.isCancelled else { return }; self.looked += 1; if let a = byID[p.id] { take(a, seen) } }
            }
            bar.finish(); await offMain { PhotoFinder.saveCache(r.cache) }
            if Task.isCancelled { return }
            looked = total
            finished = true
        }
    }

    private var scored: [(PHAsset, Double)] = []
    private var kind = PhotoFinder.Kind.any
    private func take(_ a: PHAsset, _ s: PhotoFinder.Seen) {
        let sc = PhotoFinder.score(s, for: kind)
        guard sc >= PhotoFinder.threshold else { return }
        // Newest first, so what you just photographed leads.
        scored.append((a, sc)); scored.sort { ($0.0.creationDate ?? .distantPast) > ($1.0.creationDate ?? .distantPast) }
        matches = scored.map(\.0)
    }
    func stop() { task?.cancel() }
}

/// Whether the scene classifier works on this phone right now: after two failures in a row it's left alone for ten minutes.
private final class ClassifierState: @unchecked Sendable {
    static let shared = ClassifierState()
    private let lock = NSLock(); private var fails = 0, until = Date.distantPast
    var usable: Bool { lock.lock(); defer { lock.unlock() }; return Date() >= until }
    func worked() { lock.lock(); fails = 0; lock.unlock() }
    func failed() { lock.lock(); fails += 1; if fails >= 2 { until = Date().addingTimeInterval(600); fails = 0 }; lock.unlock() }
}

/// Photos an autorun couldn't look at because iCloud didn't hand them over: kept by job and looked at again next time, whatever period
/// that run covers, so a card or a letter isn't missed for good.
enum PhotosLeft {
    static func ids(_ k: SmartRuns.Kind) -> [String] { AppGroup.defaults.stringArray(forKey: "smartRuns.left.\(k.rawValue)") ?? [] }
    static func set(_ k: SmartRuns.Kind, _ ids: [String]) { AppGroup.defaults.set(Array(ids.suffix(200)), forKey: "smartRuns.left.\(k.rawValue)") }
    static func with(_ k: SmartRuns.Kind, _ found: [PHAsset]) -> [PHAsset] {
        let have = Set(found.map(\.localIdentifier)), extra = ids(k).filter { !have.contains($0) }
        guard !extra.isEmpty else { return found }
        var out: [PHAsset] = []; PHAsset.fetchAssets(withLocalIdentifiers: extra, options: nil).enumerateObjects { a, _, _ in out.append(a) }
        return (out + found).sorted { ($0.creationDate ?? .distantFuture) < ($1.creationDate ?? .distantFuture) }
    }
}

/// Full-size photos and videos, on the phone or from iCloud. A big one may take minutes and that's fine; what isn't is one that
/// doesn't come at all. While iCloud reports progress it goes on; twenty seconds without any and nil comes back, with nothing left
/// downloading behind it.
enum PhotoFetch {
    private final class Reply<T>: @unchecked Sendable {
        private let lock = NSLock(); private var c: CheckedContinuation<T?, Never>?
        init(_ c: CheckedContinuation<T?, Never>) { self.c = c }
        func give(_ v: T?) { lock.lock(); let k = c; c = nil; lock.unlock(); k?.resume(returning: v) }
    }
    private static func ask<T>(cloud: Bool, still: Double?, progress: ((Double) -> Void)?, _ start: @escaping (_ moved: @escaping (Double) -> Void, _ done: @escaping (T?) -> Void) -> PHImageRequestID) async -> T? {
        let held = PhotoFinder.RequestHold()
        nonisolated(unsafe) let go = start, tell = progress
        let r = await Deadline.moving(for: cloud ? .icloud : .photos, still: still) { beat -> Carried<T?> in
            Carried(v: await withCheckedContinuation { (c: CheckedContinuation<T?, Never>) in
                let reply = Reply(c)
                held.id = go({ p in beat.at(p); tell?(p) }, { reply.give($0) })
            })
        }
        if r == nil { held.cancel() }
        return r?.v ?? nil
    }
    static func data(_ a: PHAsset, cloud: Bool = true, still: Double? = nil, progress: ((Double) -> Void)? = nil) async -> (Data, String?)? {
        await ask(cloud: cloud, still: still, progress: progress) { moved, done in
            let o = PHImageRequestOptions(); o.isNetworkAccessAllowed = cloud; o.version = .current; o.deliveryMode = .highQualityFormat; o.progressHandler = { p, _, _, _ in moved(p) }
            return PHImageManager.default().requestImageDataAndOrientation(for: a, options: o) { d, uti, _, _ in done(d.map { ($0, uti) }) }
        }
    }
    static func video(_ a: PHAsset, cloud: Bool = true, still: Double? = nil, progress: ((Double) -> Void)? = nil) async -> AVAsset? {
        await ask(cloud: cloud, still: still, progress: progress) { moved, done in
            let o = PHVideoRequestOptions(); o.isNetworkAccessAllowed = cloud; o.version = .current; o.deliveryMode = .highQualityFormat; o.progressHandler = { p, _, _, _ in moved(p) }
            return PHImageManager.default().requestAVAsset(forVideo: a, options: o) { v, _, _ in done(v) }
        }
    }
    static func picture(_ a: PHAsset, size: CGSize, fill: Bool = false, cloud: Bool = true, still: Double? = nil, progress: ((Double) -> Void)? = nil) async -> UIImage? {
        await ask(cloud: cloud, still: still, progress: progress) { moved, done in
            let o = PHImageRequestOptions(); o.isNetworkAccessAllowed = cloud; o.deliveryMode = .highQualityFormat; o.resizeMode = .fast; o.progressHandler = { p, _, _, _ in moved(p) }
            return PHImageManager.default().requestImage(for: a, targetSize: size, contentMode: fill ? .aspectFill : .aspectFit, options: o) { i, info in
                if (info?[PHImageResultIsDegradedKey] as? Bool) == true { return }
                done(i)
            }
        }
    }
}

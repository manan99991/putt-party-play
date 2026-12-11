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
        /// No filter: every recent photo, newest first — for tools that take any photos, with swipe-to-select.
        case any
        /// Every recent photo you took, newest first, screenshots left out — for stickers, collages, memes, a better look
        /// (11 Dec: Sticker Maker opened on a wall of email screenshots).
        case photo

        var title: String {
            switch self {
            case .receipt: return "Receipts and warranty cards"
            case .document: return "Documents and letters"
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
    static func image(_ a: PHAsset, side: CGFloat, wait: Double = 20) async -> UIImage? {
        let opt = PHImageRequestOptions()
        opt.deliveryMode = .highQualityFormat; opt.resizeMode = .fast; opt.isNetworkAccessAllowed = true; opt.isSynchronous = false
        final class Once: @unchecked Sendable {
            private let lock = NSLock(); private var cont: CheckedContinuation<UIImage?, Never>?
            var request: PHImageRequestID = PHInvalidImageRequestID
            private var _rough: UIImage?   // the low-res stand-in Photos shows first; better than nothing if the real one never comes
            var rough: UIImage? { get { lock.lock(); defer { lock.unlock() }; return _rough } set { lock.lock(); _rough = newValue; lock.unlock() } }
            init(_ c: CheckedContinuation<UIImage?, Never>) { cont = c }
            func finish(_ im: UIImage?) { lock.lock(); let c = cont; cont = nil; lock.unlock(); c?.resume(returning: im) }
        }
        return await withCheckedContinuation { (c: CheckedContinuation<UIImage?, Never>) in
            let once = Once(c)
            once.request = PHImageManager.default().requestImage(for: a, targetSize: CGSize(width: side, height: side), contentMode: .aspectFit, options: opt) { im, info in
                if (info?[PHImageResultIsDegradedKey] as? Bool) == true { once.rough = im; return }
                once.finish(im)
            }
            DispatchQueue.global().asyncAfter(deadline: .now() + wait) {
                once.finish(once.rough)
                PHImageManager.default().cancelImageRequest(once.request)
            }
        }
    }

    /// The photo's own file, untouched — so a flow that strips location or shrinks it works on the real bytes and its
    /// real size (a re-saved copy would lose the details and could even be bigger than what the person picked).
    static func original(_ a: PHAsset) async -> (Data, String)? {
        let opt = PHImageRequestOptions()
        opt.isNetworkAccessAllowed = true; opt.version = .current; opt.deliveryMode = .highQualityFormat
        return await withCheckedContinuation { cont in
            PHImageManager.default().requestImageDataAndOrientation(for: a, options: opt) { data, uti, _, _ in
                guard let data else { cont.resume(returning: nil); return }
                let ext = uti.flatMap { UTType($0)?.preferredFilenameExtension } ?? "jpg"
                cont.resume(returning: (data, ext))
            }
        }
    }

    /// 7 Dec (Manan: a receipts test run took over 2 minutes for 23 photos): the autoruns read each photo one after
    /// another, each waiting on Photos (often fetching from iCloud) and then Vision. This reads the ones not already in
    /// the photo index four at a time, saves what it learned, and reports "Looking at photo 7 of 23" as each one lands.
    /// The callers then find every quick read in the cache and only do the slow full read on the few that matter.
    static func readAll(_ assets: [PHAsset], progress: ((Double, String) -> Void)? = nil) async -> [String: Seen] {
        var cache = loadCache()
        let todo = assets.filter { a in
            guard let s = cache[a.localIdentifier] else { return true }
            return s.modified != (a.modificationDate?.timeIntervalSince1970 ?? 0)
        }
        let total = assets.count
        var looked = total - todo.count
        progress?(Double(looked) / Double(max(1, total)), "\(L("Looking at photo")) \(min(total, looked + 1)) \(L("of")) \(total)")
        guard !todo.isEmpty else { return cache }
        await withTaskGroup(of: (String, Seen?).self) { group in
            var next = 0
            while next < min(4, todo.count) { let a = todo[next]; next += 1; group.addTask { (a.localIdentifier, await read(a)) } }
            while let (id, seen) = await group.next() {
                if let seen { cache[id] = seen }
                looked += 1
                progress?(Double(looked) / Double(max(1, total)), "\(L("Looking at photo")) \(min(total, looked + 1)) \(L("of")) \(total)")
                if Task.isCancelled { group.cancelAll(); continue }
                if next < todo.count { let a = todo[next]; next += 1; group.addTask { (a.localIdentifier, await read(a)) } }
            }
        }
        saveCache(cache)
        return cache
    }

    /// Read one photo: labels, a fast text pass, faces, codes. Small image, one handler — about 0.1 s on a phone.
    static func read(_ a: PHAsset) async -> Seen? {
        guard let img = await image(a, side: 720), let cg = img.cgImage else { return nil }
        let shot = a.mediaSubtypes.contains(.photoScreenshot)
        let quick = await Task.detached(priority: .userInitiated) { () -> (labels: [String], text: String, faces: Int, codes: Int, dense: Bool) in
            let cls = VNClassifyImageRequest()
            let lines = VNDetectTextRectanglesRequest()      // where writing is, in any script — cheap
            let face = VNDetectFaceRectanglesRequest()
            let code = VNDetectBarcodesRequest()
            let handler = VNImageRequestHandler(cgImage: cg, options: [:])
            // Each look on its own (5 Dec): one batch meant that when the scene classifier couldn't load its model (it can't
            // in the simulator, and can fail on a phone short of memory), the text, face and code looks came back empty
            // too, so a business card or receipt photo scored zero and the autoruns found nothing.
            for r in [cls, lines, face, code] as [VNRequest] { try? handler.perform([r]) }
            let labels = (cls.results ?? []).filter { $0.confidence > 0.25 }.prefix(12).map { $0.identifier.lowercased().replacingOccurrences(of: "_", with: " ") }
            // Only photos with real writing on them are read word by word — carefully, in whatever language it's in
            // (a Chinese menu read by the quick English-only pass came back empty).
            var text = ""
            let found = lines.results?.count ?? 0
            if found >= 3 {
                let txt = VNRecognizeTextRequest()
                txt.recognitionLevel = .accurate; txt.usesLanguageCorrection = false; txt.automaticallyDetectsLanguage = true
                try? handler.perform([txt])
                text = (txt.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: "\n")
            }
            return (labels: Array(labels), text: text, faces: face.results?.count ?? 0, codes: code.results?.count ?? 0, dense: found >= 25)
        }.value
        // A page packed with small writing (a menu board, a full menu, a statement) is unreadable at 720 px: read it
        // again sharper, so what's on it is actually known (23 Nov: menu boards weren't found).
        var text = quick.text
        if quick.dense, text.count < 900, let big = await image(a, side: 1800), let bcg = big.cgImage {
            text = await Task.detached(priority: .utility) { () -> String in
                let txt = VNRecognizeTextRequest()
                txt.recognitionLevel = .accurate; txt.usesLanguageCorrection = false; txt.automaticallyDetectsLanguage = true
                txt.minimumTextHeight = 0.008
                try? VNImageRequestHandler(cgImage: bcg, options: [:]).perform([txt])
                return (txt.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: "\n")
            }.value
        }
        return Seen(modified: a.modificationDate?.timeIntervalSince1970 ?? 0, labels: quick.labels, text: String(text.prefix(2000)),
                    faces: quick.faces, codes: quick.codes, screenshot: shot)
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
            let byText: Set<PhotoFinder.Kind> = [.receipt, .document, .card, .menu, .board]
            let index: [String: MemoryEngine.Entry] = byText.contains(kind)
                ? Dictionary(MemoryEngine.loadCache().map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a }) : [:]
            let assets = PhotoFinder.recentPhotos(limit: kind == .any || kind == .photo ? 2000 : (index.count > 200 ? 12000 : limit))
            total = assets.count; looked = 0; matches = []; finished = false
            // Any photo will do: show them all at once — nothing to read.
            if kind == .any { matches = assets; looked = assets.count; finished = true; return }
            if kind == .photo { matches = assets.filter { !$0.mediaSubtypes.contains(.photoScreenshot) }; looked = assets.count; finished = true; return }
            var cache = PhotoFinder.loadCache()
            var scored: [(PHAsset, Double)] = []
            var fresh = 0
            for a in assets {
                if Task.isCancelled { break }
                let mod = a.modificationDate?.timeIntervalSince1970 ?? 0
                var seen = cache[a.localIdentifier]
                // The newest few hundred are read here, carefully, in any language. Older ones use what Search My Photos
                // already read, so the whole library is searched without reading 9,000 photos again.
                if looked >= limit, seen == nil || seen!.modified != mod {
                    if let e = index[a.localIdentifier], e.readOK ?? true {
                        seen = PhotoFinder.Seen(modified: mod, labels: e.labels ?? [], text: String(e.text.prefix(1200)), faces: 0, codes: 0,
                                                screenshot: e.isScreenshot ?? a.mediaSubtypes.contains(.photoScreenshot))
                    } else { looked += 1; continue }
                } else if seen == nil || seen!.modified != mod {
                    seen = await PhotoFinder.read(a)
                    if let s = seen { cache[a.localIdentifier] = s; fresh += 1 }
                    if fresh > 0, fresh % 40 == 0 { PhotoFinder.saveCache(cache) }
                }
                looked += 1
                if let s = seen {
                    let sc = PhotoFinder.score(s, for: kind)
                    if sc >= PhotoFinder.threshold {
                        scored.append((a, sc))
                        // Newest first among the strong matches, so what you just photographed leads.
                        matches = scored.map(\.0)
                    }
                }
            }
            if fresh > 0 { PhotoFinder.saveCache(cache) }
            finished = true
        }
    }

    func stop() { task?.cancel() }
}

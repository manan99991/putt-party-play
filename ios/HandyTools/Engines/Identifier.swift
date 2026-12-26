import Vision
import UIKit

/// Identify — "what is this?" Everything runs on the phone. It finds the main subject, reads any writing
/// and barcode on it, says honestly how sure it is, and knows what category the thing is so the result can
/// offer the useful next step (a plant's care, where to buy a product, a landmark on the map). When the
/// picture is really a group of people or a busy scene, it says so instead of guessing — and it never puts
/// a name on a person.
enum Identifier {
    struct Guess: Identifiable { let id = UUID(); let label: String; let confidence: Double }

    /// What the picture mainly is. `.people` means "a photo of people / a scene", not a single object to name.
    enum Subject { case object, animal, people, person }

    /// The kind of thing, so the result can offer the right next step. Drives the action buttons on the card.
    enum Category: String { case plant, animal, food, product, vehicle, place, art, money, object, person }

    struct Outcome {
        let subject: Subject
        let guesses: [Guess]
        let barcode: String?
        let symbology: String?
        let text: String?          // writing read off the thing (a brand, a model number, a label)
        let category: Category
        let sceneNote: String?     // set when it's really people / a scene, so we don't force a wrong guess
        /// Set when the photo is mostly writing — a schedule board, a receipt, a menu, a poster — named the way a
        /// person would, so the answer isn't "Document". Leads the result when present.
        var paper: Paper.Read? = nil
        /// For a person: clothing the classifier can name ("Sari"), said instead of a name.
        var wearing: String? = nil
    }

    static func identify(_ image: UIImage) async -> Outcome {
        guard let cg = image.normalizedUp().cgImage else {
            return Outcome(subject: .object, guesses: [], barcode: nil, symbology: nil, text: nil, category: .object, sceneNote: nil)
        }
        let handler = VNImageRequestHandler(cgImage: cg, orientation: .up)

        // Barcode — a product barcode is a definite answer, not a guess.
        let barcodeReq = VNDetectBarcodesRequest()
        try? handler.look([barcodeReq])
        let bc = barcodeReq.results?.first
        let barcode = bc?.payloadStringValue
        let symbology = bc.map { prettySymbology($0.symbology) }

        // Writing on the thing — a brand or model number names it better than any classifier.
        let onThing = readText(cg)

        // Who or what is in the photo, decided FIRST (26 Dec, Manan: a woman in a green sari came back "Plant 82%" with
        // "About this breed"). Person pixels come from Apple's person cut-out, which sees a whole draped figure where
        // the body box missed it; faces back it up.
        let person = personSignals(cg)
        // Is it an animal? Apple recognises cats and dogs directly.
        let animal = recognisedAnimal(cg)

        // Classify the whole frame AND zoomed-in windows, so a small subject still surfaces; best confidence
        // per label across all views wins, with generic "any photo" labels demoted.
        // Each view counts by how much of the picture it shows (Manan, 23 Nov: a living room with a big TV came back
        // "Container 88%, Vase 88%" — a vase in one small corner window beat the TV that fills the frame). The whole
        // photo counts fully, the main subject nearly so, a quarter window much less, a ninth window least; a label
        // seen across many views gets a little more.
        var views: [(CGImage, Double)] = [(cg, 1.0)]
        if let subject = subjectCrop(cg) { views.append((subject, 0.95)) }
        views += windows(of: cg, fraction: 0.5).map { ($0, 0.6) }
        views += windows(of: cg, fraction: 0.33).map { ($0, 0.4) }
        let frames = views
        let box = Merge()
        DispatchQueue.concurrentPerform(iterations: frames.count) { i in
            let req = VNClassifyImageRequest()
            try? VNImageRequestHandler(cgImage: frames[i].0, orientation: .up).look([req])
            box.add((req.results ?? []).filter { $0.confidence > 0.08 }.map { ($0.identifier, Double($0.confidence)) }, weight: frames[i].1)
        }
        let best = box.best
        // A dish is named for the food, not the plate (10 Dec, Manan's iPhone: mussels in a bowl came back "Utensil 85%,
        // Tableware, Plate, Bowl, Spoon", with Food last). When food is clearly there, tableware steps aside.
        let isFood = foodWords.contains { (best[$0] ?? 0) >= 0.3 }
        let ranked = best.map { kv -> (id: String, conf: Double, score: Double) in
            let k = kv.key.lowercased()
            var w = generic.contains(k) ? 0.3 : 1.0
            if isFood { if tableware.contains(k) { w = 0.15 } else if foodWords.contains(k) { w = k == "food" ? 0.9 : 1.25 } }
            return (id: kv.key, conf: kv.value, score: kv.value * w)
        }
        .sorted { $0.score > $1.score }
        // A screen in the room — a TV on the wall — is named for what it is, not for the picture it's showing (24 Nov:
        // Manan's living room came back "Container, Vase", then "Night Sky" from the TV's own wallpaper). Found by its
        // shape, not by the classifier: a big, wide, TV-proportioned rectangle with a dark bezel round the edge.
        let screen = screenIn(cg)
        let onScreen: Set<String> = ["night_sky", "sky", "celestial_body", "moon", "screenshot", "document", "website", "text", "outdoor"]
        let specific = ranked.filter { !generic.contains($0.id.lowercased()) && !(screen != nil && onScreen.contains($0.id.lowercased())) }
        let topSpecific = specific.first

        // Decide what the picture mainly is — the subject first, the label after.
        let subject = mainSubject(MainSignals(faces: person.faces, faceArea: person.faceArea, personPixels: person.pixels,
                                              bodies: person.bodies, animal: animal != nil, barcode: barcode != nil, screen: screen != nil))
        var sceneNote: String? = nil
        var wearing: String? = nil
        switch subject {
        case .person:
            wearing = ranked.first { wearWords.contains($0.id.lowercased()) && $0.conf >= 0.2 }.map { cleanLabel($0.id) }
            sceneNote = "A person. Tenzy never puts a name to a face. To name something else, get in close on just that thing."
        case .people:
            sceneNote = "This looks like a photo of people, not a single object. To name something, point at the one thing you want — get in close on just that."
        default: break
        }

        // Build the guess list. For an animal, lead with the recognised kind, then the breed if the classifier found one.
        var guesses: [Guess]
        switch subject {
        case .people, .person:
            guesses = []
        case .animal:
            var g: [Guess] = []
            if let a = animal { g.append(Guess(label: a.label, confidence: a.confidence)) }
            g += specific.prefix(4).map { Guess(label: cleanLabel($0.id), confidence: $0.conf) }
            guesses = dedupe(g)
        case .object:
            // Prefer specific labels; fall back to whatever we have (still honest about low confidence).
            let source = specific.isEmpty && screen == nil ? ranked : specific
            var g = source.prefix(6).map { Guess(label: cleanLabel($0.id), confidence: $0.conf) }
            if let screen { g.insert(Guess(label: screen.label, confidence: screen.confidence), at: 0) }
            guesses = dedupe(Array(g.prefix(6)))
        }

        let topLabel = guesses.first?.label
        let category = subject == .person || subject == .people ? .person : categoryFor(topLabel, animal: animal != nil, barcode: barcode != nil)
        var out = Outcome(subject: subject, guesses: guesses, barcode: barcode, symbology: symbology, text: onThing, category: category, sceneNote: sceneNote)
        out.wearing = wearing
        // A photo that's mostly writing is a written thing first: read all of it and name what kind. A product
        // with a barcode stays a product.
        if barcode == nil, animal == nil, subject != .person {
            let all = DocEngine.recognize(image.normalizedUp())
            out.paper = await PaperAI.classify(all)
        }
        return out
    }

    // MARK: - Category → the useful next step

    /// Work out the category from the best label, so the card can offer the right action (plant care, where to buy…).
    static func categoryFor(_ label: String?, animal: Bool, barcode: Bool) -> Category {
        if animal { return .animal }
        if barcode { return .product }
        // Whole words only: "plant" holds "ant", "elephant" holds "ant", "Decathlon" holds "cat" — a word inside a word
        // made a plant an animal and gave a woman in a sari "About this breed" (26 Dec).
        let words = Set((label ?? "").lowercased().split { !$0.isLetter }.flatMap { w -> [String] in
            let w = String(w); return w.hasSuffix("s") && w.count > 3 ? [w, String(w.dropLast())] : [w]
        })
        func has(_ list: [String]) -> Bool { list.contains { words.contains($0) } }
        if has(["person", "people", "man", "woman", "child", "boy", "girl", "baby", "adult", "portrait", "selfie", "crowd"]) { return .person }
        if has(["dog", "cat", "bird", "fish", "retriever", "terrier", "spaniel", "poodle", "bulldog", "tabby", "kitten", "puppy", "horse", "rabbit", "hamster", "reptile", "snake", "lizard", "turtle", "spider", "insect", "bee", "butterfly", "beetle", "frog", "ant", "animal", "mammal", "cow", "sheep", "goat", "elephant", "lion", "tiger", "bear", "deer", "monkey", "squirrel", "duck", "parrot", "owl", "pigeon", "chicken", "pig", "canine", "feline", "shepherd", "labrador", "husky", "beagle"]) { return .animal }
        if has(["plant", "flower", "tree", "leaf", "succulent", "fern", "cactus", "rose", "orchid", "monstera", "houseplant", "shrub", "moss", "bonsai", "mushroom", "fungus", "ivy", "palm", "conifer", "evergreen", "oak", "maple", "pine", "birch", "willow", "bush", "foliage", "blossom", "tulip", "daisy", "sunflower", "lily", "lotus", "grass", "herb", "vine", "hedge", "bamboo"]) { return .plant }
        if has(["food", "dish", "cake", "pizza", "bread", "fruit", "vegetable", "meal", "dessert", "soup", "salad", "burger", "sandwich", "coffee", "sushi", "pasta", "rice", "noodle", "cheese", "pie", "cookie", "banana", "apple", "drink", "seafood", "curry", "steak"]) { return .food }
        if has(["car", "truck", "suv", "motorcycle", "bicycle", "bike", "vehicle", "van", "bus", "scooter", "sedan", "automobile", "train", "boat", "airplane", "aircraft"]) { return .vehicle }
        if has(["building", "landmark", "tower", "bridge", "monument", "church", "temple", "castle", "statue", "skyscraper", "mountain", "architecture", "palace", "cathedral", "lighthouse", "mosque", "pagoda", "fortress", "ruins", "arch", "dome"]) { return .place }
        if has(["painting", "sculpture", "artwork", "drawing", "mural", "fresco"]) { return .art }
        if has(["coin", "currency", "banknote", "cash", "stamp", "medal", "bill", "money"]) { return .money }
        if has(["phone", "laptop", "camera", "headphone", "earbud", "watch", "appliance", "gadget", "device", "bottle", "shoe", "bag", "furniture", "chair", "lamp", "tool", "keyboard", "mouse", "speaker", "console", "controller", "television", "monitor", "computer", "tablet", "sneaker", "handbag", "backpack"]) { return .product }
        return .object
    }

    /// The signals that decide what a photo mainly is — kept apart from Vision so the rule is tested on its own.
    struct MainSignals: Equatable {
        var faces = 0
        var faceArea = 0.0       // biggest face, share of the frame
        var personPixels = 0.0   // share of the frame Apple's person cut-out marks as a person
        var bodies = 0
        var animal = false
        var barcode = false
        var screen = false
    }

    /// Person first: a person is never called a plant, a lamp or a breed. A cat or dog in the photo wins when it, not the
    /// person, is the subject; a barcode makes it a product; a TV on the wall is named for itself.
    static func mainSubject(_ s: MainSignals) -> Subject {
        if s.barcode { return .object }
        let personThere = (s.faces > 0 && s.faceArea >= 0.002 && s.personPixels >= 0.04) || s.personPixels >= 0.15 || (s.bodies > 0 && s.personPixels >= 0.08) || s.faceArea >= 0.02
        if s.animal && !(personThere && s.personPixels >= 0.35) { return .animal }
        if s.screen && s.personPixels < 0.3 { return .object }
        guard personThere else { return .object }
        return s.faces >= 3 ? .people : .person
    }

    /// A useful next step on the web or in Maps, chosen by what the thing is. The same ones wherever a thing is named.
    struct Step: Identifiable, Equatable { let title: String; let icon: String; let url: URL; var id: String { title } }
    static func steps(_ label: String, text: String? = nil, barcode: String? = nil, category: Category? = nil) -> [Step] {
        func web(_ q: String) -> URL? { q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed).flatMap { URL(string: "https://www.google.com/search?q=\($0)") } }
        func maps(_ q: String) -> URL? { q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed).flatMap { URL(string: "https://maps.apple.com/?q=\($0)") } }
        func step(_ t: String, _ i: String, _ u: URL?) -> [Step] { u.map { [Step(title: t, icon: i, url: $0)] } ?? [] }
        switch category ?? categoryFor(label, animal: false, barcode: barcode != nil) {
        case .plant:   return step("Care & is it pet-safe", "leaf", web("\(label) plant care toxic to pets"))
        case .animal:  return step(breedy(label) ? "About this breed" : "About this animal", "pawprint", web(breedy(label) ? "\(label) breed facts temperament" : "\(label) animal facts"))
        case .food:    return step("What it is & recipe", "fork.knife", web("\(label) recipe"))
        case .product: return step("Where to buy", "cart", web([text, label].compactMap { $0 }.joined(separator: " ") + " buy price")) + (barcode.flatMap { $0.isEmpty ? nil : step("Look up barcode", "barcode", web($0)) } ?? [])
        case .vehicle: return step("About this", "car", web([text, label].compactMap { $0 }.joined(separator: " ")))
        case .place:   return step("Open in Maps", "map", maps(label)) + step("Facts", "info.circle", web(label))
        case .money:   return step("Identify & value", "dollarsign.circle", web("\(label) value"))
        case .art:     return step("About this work", "paintpalette", web(label))
        case .object, .person: return []
        }
    }

    /// The thing under a finger: the smallest thing found around that point, with a little room; else a square round it. Parts of the
    /// picture, 0…1 from the top left.
    static func area(at p: CGPoint, things: [CGRect]) -> CGRect {
        let whole = CGRect(x: 0, y: 0, width: 1, height: 1)
        if let t = things.filter({ $0.contains(p) && $0.width * $0.height >= 0.01 && $0.width * $0.height < 0.8 }).min(by: { $0.width * $0.height < $1.width * $1.height }) {
            return t.insetBy(dx: -t.width * 0.08, dy: -t.height * 0.08).intersection(whole)
        }
        let s = 0.42; return CGRect(x: max(0, min(1 - s, p.x - s / 2)), y: max(0, min(1 - s, p.y - s / 2)), width: s, height: s)
    }
    static func things(_ cg: CGImage) -> [CGRect] {
        let o = VNGenerateObjectnessBasedSaliencyImageRequest(), r = VNDetectRectanglesRequest(); r.maximumObservations = 8; r.minimumSize = 0.12
        try? VNImageRequestHandler(cgImage: cg).look([o]); try? VNImageRequestHandler(cgImage: cg).look([r])
        let boxes = ((o.results?.first as? VNSaliencyImageObservation)?.salientObjects ?? []).map(\.boundingBox) + (r.results ?? []).map(\.boundingBox)
        return boxes.map { CGRect(x: $0.minX, y: 1 - $0.maxY, width: $0.width, height: $0.height) }
    }
    static func part(_ image: UIImage, at p: CGPoint) -> (image: UIImage, area: CGRect)? {
        guard let cg = image.normalizedUp().cgImage else { return nil }
        let a = area(at: p, things: things(cg)), W = CGFloat(cg.width), H = CGFloat(cg.height)
        guard let c = cg.cropping(to: CGRect(x: a.minX * W, y: a.minY * H, width: a.width * W, height: a.height * H).integral) else { return nil }
        return (UIImage(cgImage: c), a)
    }

    // MARK: - Pieces

    /// A TV or monitor in the picture, found by its shape: the biggest wide rectangle that is TV-proportioned (about
    /// 16:9, between 3:2 and 2.2:1), takes a fair part of the photo but isn't the whole photo (then it's a screenshot
    /// or a photo of a screen up close), and has a dark bezel — the thin band just inside its edge is near-black.
    static func screenIn(_ cg: CGImage) -> (label: String, confidence: Double, box: CGRect)? {
        let req = VNDetectRectanglesRequest()
        req.maximumObservations = 8
        req.minimumSize = 0.2
        req.minimumConfidence = 0.6
        req.minimumAspectRatio = 0.4
        req.maximumAspectRatio = 0.72
        req.quadratureTolerance = 20
        try? VNImageRequestHandler(cgImage: cg, orientation: .up).look([req])
        let W = CGFloat(cg.width), H = CGFloat(cg.height)
        let found = (req.results ?? []).sorted { $0.boundingBox.width * $0.boundingBox.height > $1.boundingBox.width * $1.boundingBox.height }
        for r in found {
            let b = r.boundingBox
            let rect = CGRect(x: b.minX * W, y: (1 - b.maxY) * H, width: b.width * W, height: b.height * H).integral
            let area = b.width * b.height
            let aspect = rect.width / max(1, rect.height)
            guard area >= 0.06, area <= 0.7, aspect >= 1.45, aspect <= 2.2 else { continue }
            guard let edge = bezelLuma(cg, rect), edge < 0.22 else { continue }
            return ("Television", min(0.95, 0.75 + 0.2 * Double(r.confidence)), rect)
        }
        return nil
    }

    /// Brightness (0…1) of the darkest thin ring just inside a rectangle's edge, looking a little way in (0–11.5%), so a
    /// detected box that sits a few pixels off the TV's real edge still finds the bezel.
    static func bezelLuma(_ cg: CGImage, _ rect: CGRect) -> Double? {
        guard let crop = cg.cropping(to: rect) else { return nil }
        let w = 240, h = max(16, Int(240 * rect.height / max(1, rect.width)))
        var px = [UInt8](repeating: 0, count: w * h * 4)
        guard let ctx = CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                                  space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return nil }
        ctx.interpolationQuality = .medium
        ctx.draw(crop, in: CGRect(x: 0, y: 0, width: w, height: h))
        var rings: [Double] = []
        // Rings 1.5% wide, every 1%: a TV's bezel is often only about 1% of its width.
        for start in stride(from: 0.0, through: 0.10, by: 0.01) {
            let lo = Int(Double(w) * start), hi = lo + max(2, Int(Double(w) * 0.015))
            var sum = 0.0, n = 0
            for y in 0..<h { for x in 0..<w {
                let d = min(x, y, w - 1 - x, h - 1 - y)
                guard d >= lo, d < hi else { continue }
                let i = (y * w + x) * 4
                sum += (0.2126 * Double(px[i]) + 0.7152 * Double(px[i + 1]) + 0.0722 * Double(px[i + 2])) / 255; n += 1
            } }
            if n > 0 { rings.append(sum / Double(n)) }
        }
        return rings.min()
    }

    /// Thread-safe "best confidence per label" accumulator for the parallel classification passes.
    private final class Merge: @unchecked Sendable {
        private let lock = NSLock()
        private var map: [String: Double] = [:]
        private var seen: [String: Int] = [:]
        func add(_ items: [(String, Double)], weight: Double = 1) {
            lock.lock()
            for (k, v) in items { map[k] = max(map[k] ?? 0, v * weight); seen[k, default: 0] += 1 }
            lock.unlock()
        }
        /// Weighted best per label, nudged up (at most 15%) when many views agree, capped at 1.
        var best: [String: Double] {
            lock.lock(); defer { lock.unlock() }
            return map.reduce(into: [:]) { out, kv in out[kv.key] = min(1, kv.value * (1 + min(0.15, 0.03 * Double((seen[kv.key] ?? 1) - 1)))) }
        }
    }

    /// Vision's food labels — the specific ones lead a dish.
    static let foodWords: Set<String> = ["food", "seafood", "shellfish", "mussel", "clam", "oyster", "shrimp", "crab", "lobster", "fish", "sushi",
        "pasta", "spaghetti", "noodles", "pizza", "burger", "sandwich", "salad", "soup", "curry", "rice", "fried_rice", "dumpling", "taco",
        "burrito", "steak", "meat", "chicken", "bread", "cake", "dessert", "ice_cream", "cookie", "pie", "pancake", "waffle", "breakfast",
        "fruit", "vegetable", "cheese", "egg", "omelet", "french_fries", "baked_goods", "pastry", "meal", "dish", "risotto", "paella", "stew"]
    /// What a dish is served in or eaten with.
    static let tableware: Set<String> = ["utensil", "tableware", "plate", "bowl", "spoon", "fork", "knife", "cup", "dishware", "kitchenware",
        "cookware", "pot", "pan", "tray", "cutlery", "chopsticks", "napkin", "tablecloth", "dining_table", "placemat", "saucer", "mug"]

    /// Labels that describe nearly any photo with people, sky or ground in it — including the people words that
    /// let "Child" slip through before. These are demoted, and people words never become a guess.
    private static let generic: Set<String> = [
        "clothing", "jeans", "footwear", "shoes", "shoe", "boot", "people", "adult", "crowd", "person", "child", "children",
        "baby", "toddler", "man", "woman", "boy", "girl", "human", "kid", "family", "group", "outerwear", "jacket", "hat",
        "headwear", "portrait", "face", "hair", "sky", "cloudy", "cloud", "outdoor", "indoor", "structure", "water", "material",
        "wood_processed", "textile", "fabric", "denim", "sportswear", "t_shirt", "shirt", "pants", "coat", "sweater", "hoodie",
        "sunglasses", "glasses", "machine", "land", "ground", "floor", "wall", "ceiling", "room", "furniture", "table",
        // Words that fit almost anything and named nothing useful (23 Nov: "Container", "Document", "Screenshot" for a TV).
        "container", "decoration", "art", "document", "screenshot", "interior_room", "interior_shop", "consumer_electronics",
        "electronics", "appliance", "object", "equipment", "liquid_container", "vessel"
    ]

    /// Read the most prominent writing on the thing (a brand, a model number). The two largest text lines, joined.
    private static func readText(_ cg: CGImage) -> String? {
        let req = VNRecognizeTextRequest()
        req.recognitionLevel = .accurate
        req.usesLanguageCorrection = true
        try? VNImageRequestHandler(cgImage: cg, orientation: .up).look([req])
        let lines = (req.results ?? [])
            .compactMap { obs -> (text: String, height: CGFloat)? in
                guard let s = obs.topCandidates(1).first?.string else { return nil }
                let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
                guard t.count >= 2, t.count <= 40, t.rangeOfCharacter(from: .letters) != nil else { return nil }
                return (t, obs.boundingBox.height)
            }
            .sorted { $0.height > $1.height }
            .prefix(2)
            .map { $0.text }
        let joined = lines.joined(separator: " · ")
        return joined.isEmpty ? nil : joined
    }

    /// Faces, bodies and the share of person pixels (Apple's person cut-out), each request on its own so one failing model
    /// can't blank the rest.
    private static func personSignals(_ cg: CGImage) -> (faces: Int, faceArea: Double, pixels: Double, bodies: Int) {
        let faces = VNDetectFaceRectanglesRequest()
        let bodies = VNDetectHumanRectanglesRequest(); bodies.upperBodyOnly = false
        let seg = VNGeneratePersonSegmentationRequest(); seg.qualityLevel = .balanced; seg.outputPixelFormat = kCVPixelFormatType_OneComponent8
        let one = VNImageRequestHandler(cgImage: cg, orientation: .up)
        for r in [faces, bodies, seg] as [VNRequest] { try? one.look([r]) }
        let fs = (faces.results ?? []).filter { $0.confidence > 0.5 }
        let faceArea = fs.map { Double($0.boundingBox.width * $0.boundingBox.height) }.max() ?? 0
        var pixels = 0.0
        if let buf = seg.results?.first?.pixelBuffer {
            CVPixelBufferLockBaseAddress(buf, .readOnly); defer { CVPixelBufferUnlockBaseAddress(buf, .readOnly) }
            if let base = CVPixelBufferGetBaseAddress(buf) {
                let w = CVPixelBufferGetWidth(buf), h = CVPixelBufferGetHeight(buf), row = CVPixelBufferGetBytesPerRow(buf)
                let p = base.assumingMemoryBound(to: UInt8.self); var on = 0
                for y in stride(from: 0, to: h, by: 2) { for x in stride(from: 0, to: w, by: 2) where p[y * row + x] > 127 { on += 1 } }
                pixels = Double(on) / Double(max(1, ((h + 1) / 2) * ((w + 1) / 2)))
            }
        }
        // The cut-out alone can mark a mannequin or a statue: without a face or a body it needs to be most of the frame.
        if fs.isEmpty && (bodies.results ?? []).isEmpty && pixels < 0.3 { pixels *= 0.5 }
        return (fs.count, faceArea, pixels, (bodies.results ?? []).filter { $0.confidence > 0.5 }.count)
    }

    /// Clothing the classifier can name, said about a person instead of naming them.
    static let wearWords: Set<String> = ["sari", "saree", "kimono", "wedding_dress", "dress", "suit", "uniform", "costume", "turban", "hijab", "kilt", "tuxedo", "gown", "robe", "lehenga"]

    /// A dog, cat or horse has breeds; a frog doesn't.
    static func breedy(_ label: String) -> Bool {
        let l = label.lowercased()
        return ["dog", "cat", "retriever", "terrier", "spaniel", "poodle", "bulldog", "tabby", "kitten", "puppy", "horse", "shepherd", "labrador", "husky", "beagle", "rabbit", "canine", "feline"].contains { l.split { !$0.isLetter }.map(String.init).contains($0) }
    }

    /// Apple's on-device cat/dog recogniser. Returns the kind and how sure it is.
    private static func recognisedAnimal(_ cg: CGImage) -> (label: String, confidence: Double)? {
        let req = VNRecognizeAnimalsRequest()
        try? VNImageRequestHandler(cgImage: cg, orientation: .up).look([req])
        guard let obj = req.results?.max(by: { ($0.labels.first?.confidence ?? 0) < ($1.labels.first?.confidence ?? 0) }),
              let top = obj.labels.first, top.confidence > 0.6 else { return nil }
        return (cleanLabel(top.identifier), Double(top.confidence))
    }

    /// Overlapping square-ish windows covering the picture, each `fraction` of its size, stepping by half a window.
    private static func windows(of cg: CGImage, fraction: CGFloat) -> [CGImage] {
        let w = CGFloat(cg.width), h = CGFloat(cg.height)
        let cw = w * fraction, ch = h * fraction
        guard cw >= 64, ch >= 64 else { return [] }
        var out: [CGImage] = []
        var y: CGFloat = 0
        while y + ch <= h + 1 {
            var x: CGFloat = 0
            while x + cw <= w + 1 {
                if let c = cg.cropping(to: CGRect(x: x, y: y, width: cw, height: ch).integral) { out.append(c) }
                x += cw / 2
            }
            y += ch / 2
        }
        return out
    }

    /// Turn a raw classifier identifier ("golden_retriever") into something a person reads ("Golden Retriever").
    static func cleanLabel(_ raw: String) -> String {
        raw.replacingOccurrences(of: "_", with: " ")
            .split(separator: " ").map { $0.prefix(1).uppercased() + $0.dropFirst() }.joined(separator: " ")
    }

    /// Drop repeated labels (case-insensitive), keeping the first (highest) occurrence.
    private static func dedupe(_ g: [Guess]) -> [Guess] {
        var seen = Set<String>(); var out: [Guess] = []
        for x in g where seen.insert(x.label.lowercased()).inserted { out.append(x) }
        return out
    }

    /// A tight crop around the most salient region, so classification focuses on the actual subject.
    private static func subjectCrop(_ cg: CGImage) -> CGImage? {
        let req = VNGenerateObjectnessBasedSaliencyImageRequest()
        try? VNImageRequestHandler(cgImage: cg, orientation: .up).look([req])
        guard let obj = req.results?.first as? VNSaliencyImageObservation,
              let salient = obj.salientObjects?.max(by: { $0.confidence < $1.confidence }) else { return nil }
        let b = salient.boundingBox
        let w = CGFloat(cg.width), h = CGFloat(cg.height)
        let rect = CGRect(x: b.minX * w, y: (1 - b.maxY) * h, width: b.width * w, height: b.height * h)
            .insetBy(dx: -b.width * w * 0.08, dy: -b.height * h * 0.08)
            .intersection(CGRect(x: 0, y: 0, width: w, height: h))
        guard !rect.isNull, rect.width > w * 0.15, rect.height > h * 0.15 else { return nil }
        return cg.cropping(to: rect)
    }

    private static func prettySymbology(_ s: VNBarcodeSymbology) -> String {
        switch s {
        case .ean13, .ean8, .upce: return "Product barcode"
        case .qr: return "QR code"
        case .code128, .code39, .code93: return "Barcode"
        default: return "Barcode"
        }
    }
}

import Foundation
import Vision
import CoreVideo

/// The rules that decide what a photo mainly is and what kind of thing it is — Foundation only, so the same file is
/// compiled into the Mac lab (.github/wit-lab) and run on real photos with the Mac's own Vision models (the simulator
/// has no face, person or classifier models). 26 Dec: a woman in a sari was "Plant 82%" with "About this breed".
extension Identifier {
    /// What the picture mainly is. `.people` means "a photo of people / a scene", not a single object to name.
    enum Subject { case object, animal, people, person }

    /// The kind of thing, so the result can offer the right next step. Drives the action buttons on the card.
    enum Category: String { case plant, animal, food, product, vehicle, place, art, money, object, person }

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
        if has(["phone", "laptop", "camera", "headphone", "earbud", "watch", "appliance", "gadget", "device", "bottle", "shoe", "bag", "furniture", "chair", "lamp", "tool", "keyboard", "mouse", "speaker", "console", "controller", "television", "monitor", "computer", "tablet", "sneaker", "handbag", "backpack", "kettle", "guitar", "armchair", "purse", "thermos", "teapot", "sofa", "couch", "luggage", "suitcase", "ukulele", "piano"]) { return .product }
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
        // The person cut-out alone isn't proof: on the Mac lab (26 Dec) it marked 43% of a cow and 61% of a sunflower.
        // A face or a body has to back it.
        let personThere = (s.faces > 0 && s.faceArea >= 0.002 && s.personPixels >= 0.04) || (s.bodies > 0 && s.personPixels >= 0.08) || s.faceArea >= 0.02
        if s.animal && !(personThere && s.personPixels >= 0.35) { return .animal }
        if s.screen && s.personPixels < 0.3 { return .object }
        guard personThere else { return .object }
        return s.faces >= 3 ? .people : .person
    }

    /// Faces, bodies and the share of person pixels (Apple's person cut-out), each request on its own so one failing model
    /// can't blank the rest.
    static func personSignals(_ cg: CGImage) -> (faces: Int, faceArea: Double, pixels: Double, bodies: Int) {
        let faces = VNDetectFaceRectanglesRequest()
        let bodies = VNDetectHumanRectanglesRequest(); bodies.upperBodyOnly = false
        let seg = VNGeneratePersonSegmentationRequest(); seg.qualityLevel = .balanced; seg.outputPixelFormat = kCVPixelFormatType_OneComponent8
        let one = VNImageRequestHandler(cgImage: cg, orientation: .up)
        for r in [faces, bodies, seg] as [VNRequest] { try? one.perform([r]) }   // each alone: one failing model must not blank the rest. waits: called only through Deadline.blocking (Identifier), and by the Mac lab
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

    /// Labels that describe nearly any photo with people, sky or ground in it — including the people words that
    /// let "Child" slip through before. These are demoted, and people words never become a guess.
    static let generic: Set<String> = [
        "clothing", "jeans", "footwear", "shoes", "shoe", "boot", "people", "adult", "crowd", "person", "child", "children",
        "baby", "toddler", "man", "woman", "boy", "girl", "human", "kid", "family", "group", "outerwear", "jacket", "hat",
        "headwear", "portrait", "face", "hair", "sky", "cloudy", "cloud", "outdoor", "indoor", "structure", "water", "material",
        "wood_processed", "textile", "fabric", "denim", "sportswear", "t_shirt", "shirt", "pants", "coat", "sweater", "hoodie",
        "sunglasses", "glasses", "machine", "land", "ground", "floor", "wall", "ceiling", "room", "furniture", "table",
        // Words that fit almost anything and named nothing useful (23 Nov: "Container", "Document", "Screenshot" for a TV).
        "container", "decoration", "art", "document", "screenshot", "interior_room", "interior_shop", "consumer_electronics",
        "electronics", "appliance", "object", "equipment", "liquid_container", "vessel",
        // The ground and sky round the thing (Mac lab, 26 Dec: a cow and a red car both led with "grass").
        "grass", "blue_sky", "road", "road_other", "street", "path", "trail", "sidewalk", "fence", "rocks", "snow", "frozen",
        "liquid", "water_body", "lake", "conveyance", "portal", "window", "vegetation", "wood_natural", "raw_glass", "recreation", "sport"
    ]
}

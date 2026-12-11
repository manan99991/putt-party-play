import UIKit
import Vision
import FoundationModels

/// Funny meme lines for a photo (4 Dec: "a useless tool" — an empty top/bottom box is no help). Tenzy looks at what's in
/// the picture on the phone (Vision) and Apple's on-device model writes three different top/bottom captions in classic
/// meme style; without Apple Intelligence, proven meme formats are filled in. Clean humour, nothing about looks.
enum MemeWriter {
    struct Lines: Equatable, Hashable { var top: String; var bottom: String }

    @Generable struct AIMeme {
        @Guide(description: "The set-up line, at most 8 words, about what is in the photo") var top: String
        @Guide(description: "The punchline, at most 8 words") var bottom: String
    }
    @Generable struct AIMemes {
        @Guide(description: "Three very different memes about this photo", .count(3)) var memes: [AIMeme]
    }

    /// A line the model copied from the instructions instead of writing ("TOP | BOTTOM" — 10 Dec, Manan's iPhone).
    static func isPlaceholder(_ l: Lines) -> Bool {
        let t = l.top.trimmingCharacters(in: .punctuationCharacters.union(.whitespaces)), b = l.bottom.trimmingCharacters(in: .punctuationCharacters.union(.whitespaces))
        return ["TOP", "TOP LINE", "SET-UP", "SETUP"].contains(t) || ["BOTTOM", "BOTTOM LINE", "PUNCHLINE"].contains(b) || t == b
    }

    static func suggest(for photo: UIImage?) async -> [Lines] {
        let things = await labels(photo)
        if case .available = SystemLanguageModel.default.availability {
            let s = LanguageModelSession(instructions: """
                You write internet memes for a photo: a short set-up line on top and a short punchline at the bottom, in \
                classic meme style (relatable, absurd, about what is actually in the photo). Clean: no swearing, nothing \
                sexual, nothing about anyone's looks, weight, race or religion. Each line at most 8 words.
                Example for a photo of a sleepy cat: top "ME AT 9 AM MEETINGS", bottom "TECHNICALLY PRESENT".
                """)
            let topic = things.isEmpty ? "an everyday photo" : "a photo showing \(things.joined(separator: ", "))"
            if let r = try? await s.respond(to: "Write three memes for \(topic).", generating: AIMemes.self, options: GenerationOptions(temperature: 0.9)) {
                let lines = r.content.memes.map { Lines(top: $0.top.uppercased(), bottom: $0.bottom.uppercased()) }
                    .filter { !$0.top.isEmpty && !$0.bottom.isEmpty && !isPlaceholder($0) }
                if lines.count >= 2 { return Array(lines.prefix(3)) }
            }
        }
        return Array(cannedFor(things).shuffled().prefix(3))
    }

    /// Ready-written memes that fit what's in the photo, when the on-phone model can't write any.
    static func cannedFor(_ things: [String]) -> [Lines] {
        let t = things.joined(separator: " ").lowercased()
        if ["food", "dish", "meal", "seafood", "pasta", "pizza", "cake", "dessert", "bread", "soup", "salad", "burger"].contains(where: { t.contains($0) }) { return food }
        if ["dog", "cat", "pet", "puppy", "kitten", "animal"].contains(where: { t.contains($0) }) { return pets }
        if ["beach", "mountain", "sky", "sunset", "ocean", "lake", "forest", "landscape"].contains(where: { t.contains($0) }) { return outdoors }
        return canned
    }
    static let food: [Lines] = [
        Lines(top: "I'LL JUST HAVE A LITTLE", bottom: "THE LITTLE:"),
        Lines(top: "MADE IT LOOK LIKE A RESTAURANT", bottom: "TASTES LIKE A TUESDAY"),
        Lines(top: "ME: I'M ON A DIET", bottom: "ALSO ME: SECONDS PLEASE"),
        Lines(top: "PHONE EATS FIRST", bottom: "THOSE ARE THE RULES"),
        Lines(top: "WHEN THE FOOD ARRIVES", bottom: "AND CONVERSATION STOPS"),
    ]
    static let pets: [Lines] = [
        Lines(top: "I DIDN'T DO IT", bottom: "BUT I'D DO IT AGAIN"),
        Lines(top: "MY BOSS", bottom: "THE ACTUAL BOSS OF THE HOUSE"),
        Lines(top: "ME WAITING FOR THE WEEKEND", bottom: "LIKE"),
        Lines(top: "PAYS NO RENT", bottom: "RUNS THE HOUSEHOLD"),
    ]
    static let outdoors: [Lines] = [
        Lines(top: "MY PHONE'S CAMERA", bottom: "DOING ITS ABSOLUTE BEST"),
        Lines(top: "OUT OF OFFICE", bottom: "AND OUT OF REACH"),
        Lines(top: "TOOK 47 PHOTOS", bottom: "THIS ONE MADE THE CUT"),
        Lines(top: "NATURE IS HEALING", bottom: "I AM ALSO HEALING"),
    ]

    static let canned: [Lines] = [
        Lines(top: "ME: I'LL JUST HAVE ONE", bottom: "ALSO ME: ORDERS THE WHOLE MENU"),
        Lines(top: "WHEN THE WI-FI DROPS", bottom: "FOR ONE SECOND"),
        Lines(top: "NOBODY:", bottom: "ABSOLUTELY NOBODY: ME, POSING LIKE THIS"),
        Lines(top: "MONDAY MORNING", bottom: "I WAS NOT CONSULTED"),
        Lines(top: "MY PLANS", bottom: "VS. MY ENERGY"),
        Lines(top: "WHEN SOMEONE SAYS", bottom: "\u{201C}QUICK QUESTION\u{201D}"),
        Lines(top: "I DIDN'T CHOOSE THE DRAMA", bottom: "THE DRAMA CHOSE ME"),
        Lines(top: "ME AFTER ONE GYM VISIT", bottom: "WHERE'S MY PROTEIN SPONSOR"),
        Lines(top: "SAID I'D BE THERE IN 5", bottom: "STILL CHOOSING SOCKS"),
        Lines(top: "THAT FACE WHEN", bottom: "THE GROUP CHAT GOES QUIET"),
    ]

    /// What's in the photo, on the phone: the top few things Vision is confident about.
    private static func labels(_ photo: UIImage?) async -> [String] {
        guard let cg = photo?.resized(maxDimension: 600).cgImage else { return [] }
        return await Task.detached(priority: .userInitiated) {
            let req = VNClassifyImageRequest()
            try? VNImageRequestHandler(cgImage: cg).perform([req])
            return (req.results ?? []).filter { $0.confidence > 0.15 }.prefix(6).map { $0.identifier.replacingOccurrences(of: "_", with: " ") }
        }.value
    }
}

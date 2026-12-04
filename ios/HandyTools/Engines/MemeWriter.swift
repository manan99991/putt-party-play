import UIKit
import Vision
import FoundationModels

/// Funny meme lines for a photo (4 Dec: "a useless tool" — an empty top/bottom box is no help). Tenzy looks at what's in
/// the picture on the phone (Vision) and Apple's on-device model writes three different top/bottom captions in classic
/// meme style; without Apple Intelligence, proven meme formats are filled in. Clean humour, nothing about looks.
enum MemeWriter {
    struct Lines: Equatable, Hashable { var top: String; var bottom: String }

    static func suggest(for photo: UIImage?) async -> [Lines] {
        let things = await labels(photo)
        if case .available = SystemLanguageModel.default.availability {
            let s = LanguageModelSession(instructions: """
                You write internet memes: a short TOP line that sets up and a short BOTTOM line that lands the joke, in \
                classic meme style (all caps feel, relatable, absurd). Clean: no swearing, nothing sexual, nothing about \
                anyone's looks, weight, race or religion. Each line at most 8 words. Give three very different ones, one \
                per line, written exactly as TOP | BOTTOM.
                """)
            let topic = things.isEmpty ? "an everyday photo" : "a photo showing \(things.joined(separator: ", "))"
            if let r = try? await s.respond(to: "Three memes for \(topic).", options: GenerationOptions(temperature: 1.0)) {
                let lines = r.content.split(separator: "\n").compactMap { row -> Lines? in
                    let parts = row.split(separator: "|", maxSplits: 1).map { $0.trimmingCharacters(in: .whitespaces.union(.init(charactersIn: "-•*0123456789.\"")))}
                    guard parts.count == 2, !parts[0].isEmpty, !parts[1].isEmpty else { return nil }
                    return Lines(top: parts[0].uppercased(), bottom: parts[1].uppercased())
                }
                if lines.count >= 2 { return Array(lines.prefix(3)) }
            }
        }
        return Array(canned.shuffled().prefix(3))
    }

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
            return (req.results ?? []).filter { $0.confidence > 0.3 }.prefix(5).map { $0.identifier.replacingOccurrences(of: "_", with: " ") }
        }.value
    }
}

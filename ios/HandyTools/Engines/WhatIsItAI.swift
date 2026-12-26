import Foundation
import UIKit
#if canImport(FoundationModels)
import FoundationModels
#endif

/// The on-phone model's look at a picture the engine wasn't sure about (26 Dec, approved by Manan). It sees the photo itself with
/// the words the camera read, and picks from the page's own kinds. A model can be confidently wrong too, so it is never trusted
/// alone: it only settles a picture when it agrees with one of the engine's own top guesses, and otherwise only changes which
/// two guesses are asked about. On phones without it (or with Apple Intelligence off) nothing changes.
enum WhatIsItAI {
    /// The kinds it may answer with: the ones the page has jobs for.
    static var kinds: [WhatIsIt.Subject] { WhatIsItJobs.choices }

    static var available: Bool {
        #if canImport(FoundationModels)
        if #available(iOS 27.0, *), case .available = SystemLanguageModel.default.availability { return true }
        #endif
        return false
    }

    /// The answer after the model's look, or the same answer when it has nothing to add.
    static func judge(_ a: WhatIsIt.Answer, image: UIImage, words: String) async -> WhatIsIt.Answer {
        guard !a.sure, a.type == .photo, a.state == .fine, available else { return a }
        #if canImport(FoundationModels)
        if #available(iOS 27.0, *), let v = await look(image, words: words), let pick = WhatIsIt.Subject(rawValue: v.kind) {
            return merge(a, pick: pick, sure: v.sure)
        }
        #endif
        return a
    }

    /// Pure, so it is tested without the model: agreement with the engine's top three settles it; anything else only reorders.
    static func merge(_ a: WhatIsIt.Answer, pick: WhatIsIt.Subject, sure: Bool) -> WhatIsIt.Answer {
        var b = a
        let top = Array(a.likely.prefix(3)), rank = top.firstIndex(of: pick)
        if let r = rank, sure, r <= 1, !WhatIsIt.loose.contains(pick), !(a.marks.contains(.screenshot) && [.chat, .email, .error].contains(pick)) {
            b.subject = pick; b.sure = true; b.chance = max(a.chance, 0.9); b.maybe = []
        } else {
            let first = a.subject ?? a.likely.first
            b.maybe = Array(([pick] + ([first].compactMap { $0 } + a.maybe)).reduce(into: [WhatIsIt.Subject]()) { if !$0.contains($1) { $0.append($1) } }.prefix(2))
            b.likely = [pick] + a.likely.filter { $0 != pick }
        }
        return b
    }

    #if canImport(FoundationModels)
    @available(iOS 27.0, *)
    @Generable struct Verdict {
        @Guide(description: "The one name from the given list that best says what the photo shows") var kind: String
        @Guide(description: "True only if the photo plainly is that kind and could not be any other on the list") var sure: Bool
    }

    @available(iOS 27.0, *)
    static func look(_ image: UIImage, words: String) async -> (kind: String, sure: Bool)? {
        guard let cg = image.normalizedUp().resized(maxDimension: 1024).cgImage else { return nil }
        let names = kinds.map(\.rawValue).joined(separator: ", ")
        let hint = String(words.prefix(1200))
        let session = LanguageModelSession(instructions: """
        You say what kind of thing a photo shows, using exactly one name from this list: \(names). \
        Look at the picture itself as well as any words. A price sign shows a price for goods; a ticket admits someone or pays a fare; \
        a medicine label names a drug, a strength like mg and how to take it. Say sure only when nothing else on the list fits.
        """)
        let ask = hint.isEmpty ? "What kind of thing is this photo?" : "What kind of thing is this photo? The camera read these words, which may have mistakes:\n\(hint)"
        let r = await AIEngine.ask(12) { () -> Verdict? in
            try? await session.respond(generating: Verdict.self, options: GenerationOptions(samplingMode: .greedy)) { ask; Attachment(cg) }.content
        }
        guard let r, kinds.map(\.rawValue).contains(r.kind) else { return nil }
        return (r.kind, r.sure)
    }
    #endif
}

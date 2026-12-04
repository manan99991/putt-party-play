import UIKit
import ImagePlayground

/// Turns a photo of a person into a real cartoon character (Manan, 4 Dec: "an actual cartoon character, trademark
/// free"). Apple's own on-device Image Playground model draws it from the photo in its Animation or Illustration
/// style — an original character, never a known one, nothing uploaded. Phones without Apple Intelligence (or with it
/// switched off) get Tenzy's inked comic look instead, and the page says so.
enum CartoonMaker {
    enum Look: String, CaseIterable, Identifiable {
        case cartoon, illustration, ink
        var id: String { rawValue }
        var title: String { switch self { case .cartoon: "Cartoon"; case .illustration: "Illustration"; case .ink: "Comic ink" } }
    }

    /// Whether this phone can draw cartoon characters right now (Apple Intelligence on and its image model ready).
    static func available() async -> Bool {
        guard let c = try? await ImageCreator() else { return false }
        return c.availableStyles.contains(.animation) || c.availableStyles.contains(.illustration)
    }

    /// One panel. nil when the phone can't draw it (the caller falls back to the inked look).
    static func draw(_ photo: UIImage, look: Look, hint: String = "") async -> UIImage? {
        guard look != .ink, let cg = photo.resized(maxDimension: 1024).cgImage,
              let creator = try? await ImageCreator() else { return nil }
        let want: ImagePlaygroundStyle = look == .illustration ? .illustration : .animation
        let style = creator.availableStyles.contains(want) ? want : (creator.availableStyles.first ?? want)
        guard creator.availableStyles.contains(style) else { return nil }
        var concepts: [ImagePlaygroundConcept] = [.image(cg)]
        let words = hint.trimmingCharacters(in: .whitespacesAndNewlines)
        concepts.append(.text(words.isEmpty ? "a friendly cartoon character, same pose and outfit" : "cartoon character, \(words)"))
        do {
            for try await made in creator.images(for: concepts, style: style, limit: 1) {
                return UIImage(cgImage: made.cgImage)
            }
        } catch {
            let why = "\(error)"
            await MainActor.run { Diagnostics.shared.crumb("Cartoon: \(why)") }
        }
        return nil
    }
}

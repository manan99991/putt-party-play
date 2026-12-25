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

    // MARK: What is true on which iPhone (22 Dec)
    // iOS 26: Apple's model draws on the phone, called from here. iOS 27: Apple removed that (ImageCreator) and names no other
    // way than its own Image Playground window, which draws on Apple's servers (Private Cloud Compute). How many pictures it
    // allows is Apple's to say and isn't published, so no number and no "back tomorrow" is promised anywhere.
    // https://developer.apple.com/news/?id=dz9wvq0r · WWDC26 session 375

    static var usesAppleWindow: Bool { if #available(iOS 27, *) { return true }; return false }
    /// Said beside every button that opens Apple's window; nil where the drawing stays on the phone.
    static func whereDrawn(window: Bool = usesAppleWindow) -> String? {
        window ? "Apple draws this in its own window, on Apple's servers and not on this phone. Apple says it keeps nothing." : nil
    }
    /// The note under the Pro plan: what Pro doesn't change.
    static func proNote(window: Bool = usesAppleWindow) -> String {
        window ? "One note: drawn cartoon characters are made by Apple, in its own window and on its servers. Apple decides how many you can make, and Pro doesn't change that. Tenzy's comic ink look has no limit."
               : "One note: drawn cartoon characters are made by Apple's image model on this phone. Apple decides how many you can make, and Pro doesn't change that. Tenzy's comic ink look has no limit."
    }
    static let didNotCome = "Apple didn't draw the cartoon this time, so this is the comic ink look. You can try again later."

    /// Whether this phone can draw cartoon characters right now (Apple Intelligence on and its image model ready).
    static func available() async -> Bool { await readiness() == nil }

    /// nil when ready, otherwise the plain reason. 5 Dec: Manan's iPhone has Apple Intelligence on, yet the page said
    /// "turn it on" — we only accepted the Animation/Illustration styles and hid the real cause. Any style Apple offers
    /// will do, and the message says what's actually missing.
    static func readiness() async -> String? {
        if #available(iOS 27, *) { return "On this iPhone, cartoon characters are drawn in Apple's own window." }   // ImageCreator is gone
        do {
            guard let c = try await Deadline.wait(for: .intelligence, 20, { () -> Result<ImageCreator, Error> in do { return .success(try await ImageCreator()) } catch { return .failure(error) } })?.get() else { return "Apple's image model didn't answer. Try again in a moment." }
            if !c.availableStyles.isEmpty { return nil }
            return "Apple's image model is still downloading to this iPhone. Leave it on Wi-Fi and charging, then come back."
        } catch {
            let why = "\(error)"
            await MainActor.run { Diagnostics.shared.crumb("ImageCreator: \(why)") }
            if why.localizedCaseInsensitiveContains("notSupported") {
                return "This iPhone can't draw these scenes — Apple's image model needs an iPhone 15 Pro or newer."
            }
            return "Apple's image model isn't ready. Check that the Image Playground app is installed (free in the App Store) and Apple Intelligence is on, then come back."
        }
    }

    /// One panel. nil when the phone can't draw it (the caller falls back to the inked look).
    static func draw(_ photo: UIImage, look: Look, hint: String = "") async -> UIImage? {
        await AIEngine.ask(90) { await drawing(photo, look: look, hint: hint) }
    }
    private static func drawing(_ photo: UIImage, look: Look, hint: String) async -> UIImage? {
        if #available(iOS 27, *) { return nil }   // ImageCreator stops working in iOS 27 — callers use the inked look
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

    /// OFF for the App Store build (21 Dec). The free generator sends the scene's words to Pollinations, an outside AI
    /// service: nobody has vetted what it keeps or what pictures it can return, and it would make "nothing leaves your
    /// phone" and the "Data Not Collected" label untrue. While this is false nothing here contacts it and the comic ink
    /// look is the fallback. Turning it on needs a consent screen naming the service (guideline 5.1.2), the privacy
    /// policy, the listing, the App Privacy answers and the reviewer notes changed in the same submission.
    static let onlineArtOn = false

    /// The FREE online generator (Pollinations FLUX — no key, no cost, no per-user cap). It's text-to-image, so it
    /// draws the described SCENE as a cartoon, not the person's exact face. Used when Apple's version is capped, off,
    /// or gone (iOS 27). nil on any failure, so the caller can fall to the inked look — the tool never dead-ends.
    /// Only the text prompt leaves the phone (never the photo); disclose this in the privacy note.
    static func drawFree(hint: String, look: Look, size: CGSize = CGSize(width: 1024, height: 1024)) async -> UIImage? {
        guard onlineArtOn else { return nil }
        let base = look == .illustration ? "soft digital illustration" : "bold cartoon illustration, clean outlines"
        let scene = hint.trimmingCharacters(in: .whitespacesAndNewlines)
        let prompt = "\(base), \(scene.isEmpty ? "a friendly original cartoon character" : scene), vibrant colours, white background, no text, no watermark"
        guard let enc = prompt.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
              let url = URL(string: "https://image.pollinations.ai/prompt/\(enc)?width=\(Int(size.width))&height=\(Int(size.height))&nologo=true&model=flux&seed=\(Int.random(in: 1...9_999_999))") else { return nil }
        var req = URLRequest(url: url); req.timeoutInterval = 45; req.setValue("image/*", forHTTPHeaderField: "Accept")
        let ask = req
        guard let (data, resp) = await Deadline.wait(for: .network, 50, { try? await URLSession.shared.data(for: ask) }) ?? nil,
              (resp as? HTTPURLResponse)?.statusCode == 200, let img = UIImage(data: data) else { return nil }
        return img
    }

    /// The hybrid every caller should use: Apple first (free, keeps the real likeness, Apple's own daily cap), then
    /// the free online generator only when `onlineArtOn`, else nil so the caller uses the inked look. `fromFree`
    /// tells the UI which made it, so it can say "Apple's sharper version is used up for today — this is Tenzy's free one."
    static func drawBestEffort(_ photo: UIImage, look: Look, hint: String = "") async -> (image: UIImage, fromFree: Bool)? {
        guard look != .ink else { return nil }
        if let apple = await draw(photo, look: look, hint: hint) { return (apple, false) }
        if let free = await drawFree(hint: hint, look: look) { return (free, true) }
        return nil
    }
}

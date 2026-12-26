import Foundation

/// Photos into a video, rebuilt lifelike (26 Dec, Manan: the old 25 styles "look flat, like 2000s PowerPoint… real-world,
/// lifelike, wow effects"). Each style is a whole look made with depth: the subject floats off its background, the camera
/// really moves through the scene (parallax), living motion drifts on sky and water, real light sweeps and particles sit
/// at their own depth, graded per style and cut to the beat. A handful of stunning looks, not a pile of flat ones — the
/// flat paper flips, cubes, blinds, pixelate and glitch are gone.
enum PhotoMove: String, Sendable { case pushIn, pullOut, orbitLeft, orbitRight, riseUp, craneDown, driftLeft, driftRight }

/// What a photo's own motion is driven by: the camera path, how strongly the subject parallaxes from the background,
/// whether the far plane is thrown out of focus (rack focus / bokeh), and how the living layer moves.
enum PhotoTransition: String, Sendable {
    /// The two photos melt, the depth of each honoured (near planes cross a touch later).
    case depthDissolve
    /// The camera pushes through the first into the second (a dolly-through).
    case dollyThrough
    /// A soft warm bloom carries one to the next (never a black dip).
    case bloom
    /// A gentle slide where the near plane leads.
    case parallaxSlide
}

enum PhotoParticle: String, Sendable { case none, dust, bokeh, snow, confetti, embers, petals, fireflies }

enum PhotoLight: String, Sendable { case none, godRay, sweep, flare, twinkle }

struct PhotoStyle: Identifiable, Equatable, Sendable {
    let id: String, name: String, emoji: String, blurb: String
    /// Tenzy's music mood and tempo for the beat accents.
    let music: String, bpm: Double
    /// Seconds a photo is held (before the transition).
    let hold: Double
    let transition: PhotoTransition
    let transitionSecs: Double
    /// How far the subject moves beyond the background under the camera (0 = flat, 0.1 = strong 3D pop).
    let parallax: Double
    /// Throw the far plane out of focus as the camera pushes in (rack focus); 0 = everything sharp.
    let rackFocus: Double
    /// Gentle living motion on sky/water/soft regions (0…1).
    let living: Double
    let light: PhotoLight
    let particle: PhotoParticle
    /// A small zoom accent on each beat (0 = none).
    let beatPunch: Double
    // The grade — saturation and contrast never below 1 (no washed-out look), warmth in kelvin off neutral.
    let saturation: Double, contrast: Double, vibrance: Double, warmth: Double
    let vignette: Double, grain: Double, bloom: Double, halation: Double
    /// The camera moves it chooses between, in turn (face-aware, so a push-in lands on the face).
    let moves: [PhotoMove]
}

extension PhotoStyle {
    static let all: [PhotoStyle] = [
        PhotoStyle(id: "depth", name: "3D Depth", emoji: "🪟", blurb: "Your photo comes alive in 3D — the subject floats",
                   music: "chill", bpm: 92, hold: 3.0, transition: .dollyThrough, transitionSecs: 0.9,
                   parallax: 0.09, rackFocus: 0.3, living: 0.4, light: .none, particle: .dust, beatPunch: 0,
                   saturation: 1.08, contrast: 1.08, vibrance: 0.25, warmth: 150, vignette: 0.25, grain: 0.02, bloom: 0.12, halation: 0.1,
                   moves: [.orbitLeft, .orbitRight, .pushIn, .riseUp]),
        PhotoStyle(id: "cinematic", name: "Cinematic", emoji: "🎬", blurb: "A slow push onto the face, film colour, soft focus behind",
                   music: "epic", bpm: 90, hold: 3.4, transition: .depthDissolve, transitionSecs: 1.0,
                   parallax: 0.05, rackFocus: 0.6, living: 0.3, light: .none, particle: .none, beatPunch: 0,
                   saturation: 1.05, contrast: 1.12, vibrance: 0.15, warmth: 250, vignette: 0.55, grain: 0.05, bloom: 0.1, halation: 0.18,
                   moves: [.pushIn, .craneDown, .pushIn, .driftLeft]),
        PhotoStyle(id: "living", name: "Living", emoji: "🌊", blurb: "Sky and water drift, light breathes, gentle depth",
                   music: "chill", bpm: 86, hold: 3.6, transition: .depthDissolve, transitionSecs: 1.0,
                   parallax: 0.06, rackFocus: 0.2, living: 1.0, light: .twinkle, particle: .fireflies, beatPunch: 0,
                   saturation: 1.07, contrast: 1.05, vibrance: 0.3, warmth: 100, vignette: 0.2, grain: 0, bloom: 0.2, halation: 0.12,
                   moves: [.driftLeft, .driftRight, .riseUp, .pushIn]),
        PhotoStyle(id: "golden", name: "Golden Hour", emoji: "🌅", blurb: "Warm god-rays sweep through, dust floats in the light",
                   music: "chill", bpm: 88, hold: 3.2, transition: .bloom, transitionSecs: 0.9,
                   parallax: 0.07, rackFocus: 0.35, living: 0.5, light: .godRay, particle: .dust, beatPunch: 0,
                   saturation: 1.1, contrast: 1.06, vibrance: 0.3, warmth: 700, vignette: 0.3, grain: 0.03, bloom: 0.3, halation: 0.25,
                   moves: [.pushIn, .orbitRight, .craneDown, .driftRight]),
        PhotoStyle(id: "dreamy", name: "Dreamy", emoji: "✨", blurb: "Soft bloom, floating bokeh, a weightless drift",
                   music: "chill", bpm: 80, hold: 3.4, transition: .bloom, transitionSecs: 1.1,
                   parallax: 0.06, rackFocus: 0.3, living: 0.6, light: .twinkle, particle: .bokeh, beatPunch: 0,
                   saturation: 1.04, contrast: 1.03, vibrance: 0.2, warmth: 400, vignette: 0.3, grain: 0, bloom: 0.45, halation: 0.3,
                   moves: [.riseUp, .driftLeft, .pushIn, .orbitLeft]),
        PhotoStyle(id: "pop", name: "Pop", emoji: "🎉", blurb: "Punch-ins on the beat, flashes of light, confetti in depth",
                   music: "party", bpm: 124, hold: 1.8, transition: .parallaxSlide, transitionSecs: 0.4,
                   parallax: 0.08, rackFocus: 0.1, living: 0.3, light: .flare, particle: .confetti, beatPunch: 0.09,
                   saturation: 1.18, contrast: 1.12, vibrance: 0.4, warmth: 200, vignette: 0.25, grain: 0, bloom: 0.2, halation: 0.12,
                   moves: [.pushIn, .orbitRight, .pushIn, .orbitLeft]),
        PhotoStyle(id: "magic", name: "Magic Snow", emoji: "❄️", blurb: "Snow falls through depth over a cool, bright grade",
                   music: "chill", bpm: 94, hold: 3.0, transition: .depthDissolve, transitionSecs: 0.9,
                   parallax: 0.08, rackFocus: 0.3, living: 0.4, light: .twinkle, particle: .snow, beatPunch: 0,
                   saturation: 1.06, contrast: 1.08, vibrance: 0.25, warmth: -250, vignette: 0.3, grain: 0.02, bloom: 0.25, halation: 0.1,
                   moves: [.craneDown, .pushIn, .driftRight, .riseUp]),
        PhotoStyle(id: "memories", name: "Memories", emoji: "💛", blurb: "Warm vintage film, soft grain, a gentle living float",
                   music: "chill", bpm: 84, hold: 3.4, transition: .bloom, transitionSecs: 1.0,
                   parallax: 0.05, rackFocus: 0.3, living: 0.4, light: .sweep, particle: .embers, beatPunch: 0,
                   saturation: 1.02, contrast: 1.1, vibrance: 0.1, warmth: 850, vignette: 0.45, grain: 0.09, bloom: 0.3, halation: 0.28,
                   moves: [.pushIn, .driftLeft, .riseUp, .orbitRight]),
    ]
    static func style(_ id: String) -> PhotoStyle { all.first { $0.id == id } ?? all[0] }
    /// Old flat style ids open the nearest lifelike one, so a saved draft or a Shortcut still works.
    static func legacy(_ id: String) -> String {
        switch id {
        case "kenBurns", "crossfade", "slide", "whoosh": return "cinematic"
        case "cube", "cardFlip", "carousel", "doors", "fold": return "depth"
        case "lightLeak", "polaroid", "filmStrip", "copyMachine", "pageTurn", "flipbook": return "memories"
        case "zoomPulse", "glitch", "pixelate", "blinds", "shatter": return "pop"
        case "ripple", "swirl", "iris", "heart", "boomerang": return "dreamy"
        case "dust": return "golden"
        default: return id
        }
    }
}

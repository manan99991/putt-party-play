import Foundation

/// The reel's styles (25 Dec rebuild, Manan: "hardly any effects, no animations… the tool should read the videos and,
/// based on the style chosen, make a brilliant video each time"). A style is a whole edit: how cuts move from shot to
/// shot, how each shot moves, its speed tricks, its colour, how the title arrives and how fast it cuts. Pure numbers,
/// so every style is tested to be different from the others and to stay clear of the effects Manan turned down
/// (washed-out colour, page flips, black strips, flips that turn the picture upside down).
enum ReelTransition: String, CaseIterable, Sendable {
    /// A straight cut on the beat.
    case cut
    /// A cut with a white flash that fades in a quarter of a second.
    case flash
    /// A cut where the new shot lands zoomed in and settles.
    case punch
    /// The old shot is pushed off sideways, blurred, as the new one comes in (a whip pan).
    case whip
    /// The two shots melt into each other.
    case crossfade
    /// The new shot pushes the old one up and away.
    case slide
    /// The old shot rushes forward in a zoom blur and the new one settles out of it.
    case zoomBlur
    /// A soft bloom through warm white (never black).
    case glow
    /// Needs both shots on screen together.
    var overlaps: Bool { self == .whip || self == .crossfade || self == .slide || self == .zoomBlur || self == .glow }
}

enum ReelMotion: String, Sendable {
    /// Barely moving.
    case still
    /// A slow push in toward the face.
    case push
    /// A small zoom bump on every beat.
    case beat
    /// A slow sideways drift.
    case drift
    /// A gentle hand-held sway.
    case handheld
}

enum ReelTitleStyle: String, Sendable { case pop, slide, typewriter, fade, stamp, glow }

struct ReelStyle: Identifiable, Equatable, Sendable {
    let id: String, name: String, emoji: String
    /// One line on the card, in real-world words.
    let blurb: String
    /// Tenzy's own music for it (a Synth style) and its speed.
    let music: String
    let bpm: Double
    /// How many beats a shot lasts, before the music's energy changes it.
    let beatsPerShot: Int
    /// The transitions it takes turns with; the first is its big one (used on the drop).
    let transitions: [ReelTransition]
    /// How long a two-shot transition lasts, in beats.
    let transitionBeats: Double
    let motion: ReelMotion
    /// Slow motion on the biggest moment, where the music drops.
    let slowOnDrop: Bool
    /// Fast-then-slow speed ramps through the shots.
    let ramps: Bool
    /// A frozen frame with a shake on the hits.
    let freezeOnHit: Bool
    /// Cuts get quicker toward the end.
    let speedsUp: Bool
    // The colour. Saturation, contrast and vibrance are never below what was filmed (no washed-out look).
    let saturation: Double
    let contrast: Double
    let vibrance: Double
    /// Warmer (+) or cooler (−), in kelvin away from neutral.
    let warmth: Double
    let vignette: Double
    let grain: Double
    let bloom: Double
    let title: ReelTitleStyle
    /// The font of the titles: a UIFont name, or "" for the rounded system font.
    let font: String
    let titleColor: UInt32
}

extension ReelStyle {
    static let all: [ReelStyle] = [
        ReelStyle(id: "party", name: "Party", emoji: "🪩", blurb: "Flash cuts and punches on every beat",
                  music: "party", bpm: 126, beatsPerShot: 2, transitions: [.flash, .punch, .whip, .zoomBlur], transitionBeats: 0.5,
                  motion: .beat, slowOnDrop: false, ramps: true, freezeOnHit: false, speedsUp: true,
                  saturation: 1.18, contrast: 1.1, vibrance: 0.35, warmth: 300, vignette: 0.25, grain: 0, bloom: 0.25,
                  title: .pop, font: "AvenirNext-Heavy", titleColor: 0xFFFFFF),
        ReelStyle(id: "cinematic", name: "Cinematic", emoji: "🎬", blurb: "Slow motion, soft fades, film colour",
                  music: "epic", bpm: 90, beatsPerShot: 4, transitions: [.crossfade, .glow, .crossfade, .cut], transitionBeats: 1,
                  motion: .push, slowOnDrop: true, ramps: false, freezeOnHit: false, speedsUp: false,
                  saturation: 1.05, contrast: 1.12, vibrance: 0.15, warmth: 250, vignette: 0.55, grain: 0.04, bloom: 0.1,
                  title: .fade, font: "Didot-Bold", titleColor: 0xFFEFD2),
        ReelStyle(id: "travel", name: "Travel", emoji: "✈️", blurb: "Whip pans and place titles",
                  music: "upbeat", bpm: 108, beatsPerShot: 2, transitions: [.whip, .slide, .whip, .punch], transitionBeats: 0.5,
                  motion: .drift, slowOnDrop: true, ramps: true, freezeOnHit: false, speedsUp: false,
                  saturation: 1.15, contrast: 1.08, vibrance: 0.4, warmth: 150, vignette: 0.2, grain: 0, bloom: 0.15,
                  title: .slide, font: "Futura-Bold", titleColor: 0xFFFFFF),
        ReelStyle(id: "family", name: "Family", emoji: "🧸", blurb: "Warm colour, gentle zooms, soft fades",
                  music: "chill", bpm: 92, beatsPerShot: 4, transitions: [.crossfade, .glow, .slide], transitionBeats: 1,
                  motion: .push, slowOnDrop: true, ramps: false, freezeOnHit: false, speedsUp: false,
                  saturation: 1.06, contrast: 1.03, vibrance: 0.2, warmth: 600, vignette: 0.2, grain: 0, bloom: 0.3,
                  title: .glow, font: "", titleColor: 0xFFF3E0),
        ReelStyle(id: "sports", name: "Sports", emoji: "🏆", blurb: "Speed ramps, freeze frames, shakes",
                  music: "party", bpm: 138, beatsPerShot: 2, transitions: [.punch, .zoomBlur, .flash, .whip], transitionBeats: 0.5,
                  motion: .handheld, slowOnDrop: true, ramps: true, freezeOnHit: true, speedsUp: true,
                  saturation: 1.12, contrast: 1.16, vibrance: 0.3, warmth: -200, vignette: 0.35, grain: 0, bloom: 0,
                  title: .stamp, font: "AvenirNextCondensed-HeavyItalic", titleColor: 0xFFD54A),
        ReelStyle(id: "retro", name: "Retro", emoji: "📼", blurb: "Warm film, grain and glow",
                  music: "upbeat", bpm: 112, beatsPerShot: 2, transitions: [.glow, .cut, .slide, .crossfade], transitionBeats: 0.75,
                  motion: .handheld, slowOnDrop: false, ramps: false, freezeOnHit: false, speedsUp: false,
                  saturation: 1.0, contrast: 1.1, vibrance: 0.1, warmth: 900, vignette: 0.45, grain: 0.09, bloom: 0.35,
                  title: .typewriter, font: "AmericanTypewriter-Bold", titleColor: 0xFFE0B2),
        ReelStyle(id: "minimal", name: "Minimal", emoji: "◻️", blurb: "Clean cuts, calm and true colour",
                  music: "chill", bpm: 100, beatsPerShot: 4, transitions: [.cut, .crossfade], transitionBeats: 0.5,
                  motion: .still, slowOnDrop: false, ramps: false, freezeOnHit: false, speedsUp: false,
                  saturation: 1.02, contrast: 1.04, vibrance: 0.1, warmth: 0, vignette: 0, grain: 0, bloom: 0,
                  title: .fade, font: "HelveticaNeue-Light", titleColor: 0xFFFFFF),
        ReelStyle(id: "energy", name: "Energy", emoji: "⚡️", blurb: "Fast cuts that build, clean and bold",
                  music: "party", bpm: 132, beatsPerShot: 1, transitions: [.punch, .zoomBlur, .punch, .slide], transitionBeats: 0.5,
                  motion: .beat, slowOnDrop: false, ramps: true, freezeOnHit: false, speedsUp: true,
                  saturation: 1.15, contrast: 1.14, vibrance: 0.3, warmth: 0, vignette: 0.3, grain: 0, bloom: 0.1,
                  title: .stamp, font: "AvenirNext-Heavy", titleColor: 0xFFFFFF),
        ReelStyle(id: "love", name: "Love", emoji: "💞", blurb: "Dreamy glow and slow, soft moments",
                  music: "chill", bpm: 80, beatsPerShot: 4, transitions: [.glow, .crossfade], transitionBeats: 1.25,
                  motion: .push, slowOnDrop: true, ramps: false, freezeOnHit: false, speedsUp: false,
                  saturation: 1.04, contrast: 1.04, vibrance: 0.2, warmth: 450, vignette: 0.3, grain: 0, bloom: 0.45,
                  title: .glow, font: "Didot-Italic", titleColor: 0xFFE4EC),
        ReelStyle(id: "birthday", name: "Birthday", emoji: "🎂", blurb: "Bright, bouncy, pops of colour",
                  music: "upbeat", bpm: 120, beatsPerShot: 2, transitions: [.punch, .flash, .slide, .whip], transitionBeats: 0.5,
                  motion: .beat, slowOnDrop: true, ramps: false, freezeOnHit: false, speedsUp: false,
                  saturation: 1.16, contrast: 1.06, vibrance: 0.4, warmth: 350, vignette: 0.15, grain: 0, bloom: 0.2,
                  title: .pop, font: "ChalkboardSE-Bold", titleColor: 0xFFF59D),
    ]
    static func style(_ id: String) -> ReelStyle { all.first { $0.id == id } ?? all[0] }
}

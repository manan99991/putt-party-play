import AVFoundation
import CoreImage
import UIKit
import Vision

/// Video effects — "Make it stunning". Any video gets a look (colour grade), light (glow, light leaks, golden sun, a
/// sweeping flare, neon edges, vignette), motion (slow push-in, punches on the beat of its own sound, handheld shake,
/// drift), texture (film grain, VHS, cinema bars), sparkle (confetti, hearts, stars… or any festival from Celebrate)
/// and animated words — all scaled by one "How much" from barely-there to wild. Vibes set a whole recipe in one tap.
///
/// Every frame is a pure function of its time, so the live preview and the saved file match exactly, scrubbing
/// works, and nothing is downloaded. The sound is kept.
enum VideoFX {
    struct Choice: Identifiable, Equatable {
        let id: String, name: String, emoji: String
    }

    struct Recipe: Equatable, Codable {
        var look = "none"
        var light = "none"
        var motion = "none"
        var texture = "none"
        /// A sparkle id, or "fest:<Celebrate theme id>" for a festival's decorations.
        var sparkle = "none"
        /// How the words arrive: fade, pop, slide or bounce.
        var words = "pop"
        /// 0 = the video as filmed … 1 = all the way.
        var amount = 0.6
        /// Behind the person (26 Nov): blurred like a portrait, black-and-white with the person in colour, or a backdrop.
        var background = "none"
        /// Funny faces (26 Nov): a big head, a tiny head, big eyes, a stretchy or wobbly face — found on every frame.
        var funny = "none"
        /// The person's own photo behind them, when `background` is "photo".
        var backdrop: URL?
        /// The sound (26 Nov, Engines/VideoSound.swift): "original", "none", "synth:<style>" for music Tenzy makes, or
        /// "file" for the person's own song (`song`).
        var music = "original"
        var song: URL?
        /// With music on: 0 = just the music … 1 = just the video's own sound.
        var keep = 0.25
        /// Time Machine (8 Dec): the video as if filmed in another time — "silent", "western", "technicolor", "homemovie",
        /// "vhs", "news", "doc" (Engines/TimeMachine.swift). Optional so drafts saved before it still open.
        var era: String?
        /// The person's words for the era: the title card, the WANTED name, the news ticker, the name on screen.
        var eraText: String?
        /// A stage the whole finished frame is placed into (Manan: the clip "on a real billboard, like an advert in the
        /// scene"): "billboard". Drawn on the phone (Engines/BillboardFX.swift), nothing downloaded.
        var stage: String?

        var isPlain: Bool {
            look == "none" && light == "none" && motion == "none" && texture == "none" && sparkle == "none" && background == "none" && funny == "none" && music == "original"
                && (era ?? "none") == "none" && (stage ?? "none") == "none"
        }
    }

    /// One effect that is on, for the removable tags under the preview (11 Dec, Manan: effects piled up with no way to
    /// see or take one off). `key` names the part of the recipe it lives in.
    struct Applied: Identifiable, Equatable { let key: String, name: String, emoji: String; var id: String { key } }

    /// Everything on the video right now, in the order the tabs show them. Plain parts ("none", "As filmed") are left out.
    static func applied(_ r: Recipe, songName: String? = nil) -> [Applied] {
        func pick(_ key: String, _ list: [Choice], _ id: String) -> Applied? {
            guard id != "none", let c = list.first(where: { $0.id == id }) else { return nil }
            return Applied(key: key, name: c.name, emoji: c.emoji)
        }
        var out: [Applied] = []
        if let st = r.stage, st != "none", let sc = StageFX.scene(st) { out.append(Applied(key: "stage", name: sc.name, emoji: sc.emoji)) }
        if let e = TimeMachine.era(r.era) { out.append(Applied(key: "era", name: e.name, emoji: e.emoji)) }
        if let a = pick("funny", funnies, r.funny) { out.append(a) }
        if r.background == "photo" { out.append(Applied(key: "background", name: "Your photo behind", emoji: "🖼️")) }
        else if let a = pick("background", backgrounds, r.background) { out.append(a) }
        if r.music != "original" {
            if r.music == "file" { out.append(Applied(key: "music", name: songName ?? "Your song", emoji: "🎵")) }
            else if let c = VideoSound.choices.first(where: { $0.id == r.music }) { out.append(Applied(key: "music", name: c.name, emoji: c.emoji)) }
        }
        if let a = pick("look", looks, r.look) { out.append(a) }
        if let a = pick("light", lights, r.light) { out.append(a) }
        if let a = pick("motion", motions, r.motion) { out.append(a) }
        if let a = pick("texture", textures, r.texture) { out.append(a) }
        if r.sparkle.hasPrefix("fest:"), let t = Celebrate.theme(String(r.sparkle.dropFirst(5))) { out.append(Applied(key: "sparkle", name: t.name, emoji: t.emoji)) }
        else if let a = pick("sparkle", sparkles, r.sparkle) { out.append(a) }
        return out
    }

    /// The recipe with one effect taken off; every other effect stays exactly as it was.
    static func removing(_ key: String, from r: Recipe) -> Recipe {
        var n = r
        switch key {
        case "stage": n.stage = nil
        case "era": n.era = nil; n.eraText = nil
        case "funny": n.funny = "none"
        case "background": n.background = "none"; n.backdrop = nil
        case "music": n.music = "original"; n.song = nil
        case "look": n.look = "none"
        case "light": n.light = "none"
        case "motion": n.motion = "none"
        case "texture": n.texture = "none"
        case "sparkle": n.sparkle = "none"
        default: break
        }
        return n
    }

    static let looks: [Choice] = [
        Choice(id: "none", name: "Original", emoji: "⚪️"), Choice(id: "vivid", name: "Vivid", emoji: "🌈"),
        Choice(id: "cinema", name: "Cinematic", emoji: "🎬"), Choice(id: "golden", name: "Golden", emoji: "🌅"),
        Choice(id: "dream", name: "Dreamy", emoji: "☁️"), Choice(id: "retro", name: "Retro film", emoji: "📼"),
        Choice(id: "noir", name: "Black & white", emoji: "🖤"), Choice(id: "moon", name: "Moonlight", emoji: "🌙"),
        Choice(id: "neon", name: "Neon", emoji: "💜"), Choice(id: "sepia", name: "Vintage", emoji: "🟤"),
    ]
    static let lights: [Choice] = [
        Choice(id: "none", name: "None", emoji: "⚪️"), Choice(id: "glow", name: "Glow", emoji: "✨"),
        Choice(id: "leak", name: "Light leaks", emoji: "🔥"), Choice(id: "sun", name: "Golden sun", emoji: "☀️"),
        Choice(id: "flare", name: "Flare sweep", emoji: "💫"), Choice(id: "edges", name: "Neon edges", emoji: "⚡️"),
        Choice(id: "vignette", name: "Vignette", emoji: "🔦"),
    ]
    static let motions: [Choice] = [
        Choice(id: "none", name: "Still", emoji: "⚪️"), Choice(id: "zoom", name: "Slow zoom", emoji: "🔍"),
        Choice(id: "pulse", name: "Beat punch", emoji: "🥁"), Choice(id: "shake", name: "Handheld", emoji: "📳"),
        Choice(id: "drift", name: "Drift", emoji: "🎞️"),
    ]
    static let textures: [Choice] = [
        Choice(id: "none", name: "Clean", emoji: "⚪️"), Choice(id: "grain", name: "Film grain", emoji: "🎞️"),
        Choice(id: "vhs", name: "VHS", emoji: "📼"), Choice(id: "bars", name: "Cinema bars", emoji: "🎬"),
    ]
    static let sparkles: [Choice] = [
        Choice(id: "none", name: "None", emoji: "⚪️"), Choice(id: "sparkles", name: "Sparkles", emoji: "✨"),
        Choice(id: "confetti", name: "Confetti", emoji: "🎊"), Choice(id: "hearts", name: "Hearts", emoji: "💖"),
        Choice(id: "stars", name: "Starry", emoji: "⭐️"), Choice(id: "snow", name: "Snow", emoji: "❄️"),
        Choice(id: "bubbles", name: "Bubbles", emoji: "🫧"), Choice(id: "fireworks", name: "Fireworks", emoji: "🎆"),
        Choice(id: "petals", name: "Petals", emoji: "🌸"),
    ]
    static let backgrounds: [Choice] = [
        Choice(id: "none", name: "As filmed", emoji: "⚪️"), Choice(id: "blur", name: "Portrait blur", emoji: "🌫️"),
        Choice(id: "colorpop", name: "Colour pop", emoji: "🎨"), Choice(id: "studio", name: "Studio", emoji: "🤍"),
        Choice(id: "sunset", name: "Sunset", emoji: "🌇"), Choice(id: "night", name: "Night city", emoji: "🌃"),
        // Put me in a scene (bundled, moving): the person is read off the clip, dropped into the scene and lit by it
        // (a light-wrap over their outline) so they look immersed, not pasted. ai_tokyo / ai_beach are the named presets.
        Choice(id: "ai_tokyo", name: "Tokyo nights", emoji: "🏙️"), Choice(id: "ai_beach", name: "Beach day", emoji: "🏖️"),
        Choice(id: "pastel", name: "Pastel", emoji: "🩵"), Choice(id: "photo", name: "Your photo", emoji: "🖼️"),
    ]
    /// Painted, bundled scenes the person is composited into (so they get a light-wrap). Not blur/colour-pop/their own photo.
    static func sceneBackground(_ id: String) -> Bool {
        ["studio", "sunset", "night", "pastel", "ai_tokyo", "ai_beach"].contains(id)
    }
    /// Every face and body effect (Engines/FaceFun.swift), with "Off" first.
    static let funnies: [Choice] = [Choice(id: "none", name: "Off", emoji: "⚪️")] + FaceFun.effects.map { Choice(id: $0.id, name: $0.name, emoji: $0.emoji) }
    /// Put me in a scene/place: the finished clip placed onto a surface in a scene drawn on the phone (Engines/StageFX.swift).
    static let stages: [Choice] = [Choice(id: "none", name: "None", emoji: "⚪️")] + StageFX.scenes.map { Choice(id: $0.id, name: $0.name, emoji: $0.emoji) }
    static let wordStyles: [Choice] = [
        Choice(id: "pop", name: "Pop", emoji: "💥"), Choice(id: "slide", name: "Slide up", emoji: "⬆️"),
        Choice(id: "fade", name: "Fade", emoji: "🌫️"), Choice(id: "bounce", name: "Bounce", emoji: "🏀"),
    ]

    /// A whole recipe in one tap.
    struct Vibe: Identifiable, Equatable {
        let id: String, name: String, emoji: String, recipe: Recipe
    }
    static let vibes: [Vibe] = [
        Vibe(id: "cinematic", name: "Cinematic", emoji: "🎬", recipe: Recipe(look: "cinema", light: "vignette", motion: "zoom", texture: "bars")),
        Vibe(id: "golden", name: "Golden hour", emoji: "🌅", recipe: Recipe(look: "golden", light: "leak", motion: "drift", texture: "grain")),
        Vibe(id: "party", name: "Party", emoji: "🪩", recipe: Recipe(look: "neon", light: "flare", motion: "pulse", sparkle: "confetti")),
        Vibe(id: "dreamy", name: "Dreamy", emoji: "☁️", recipe: Recipe(look: "dream", light: "glow", motion: "zoom", sparkle: "sparkles")),
        Vibe(id: "love", name: "Love", emoji: "💖", recipe: Recipe(look: "dream", light: "leak", motion: "drift", sparkle: "hearts")),
        Vibe(id: "retro", name: "Retro VHS", emoji: "📼", recipe: Recipe(look: "retro", motion: "shake", texture: "vhs")),
        Vibe(id: "noir", name: "Noir", emoji: "🖤", recipe: Recipe(look: "noir", light: "vignette", motion: "zoom", texture: "grain")),
        Vibe(id: "epic", name: "Epic", emoji: "⚡️", recipe: Recipe(look: "vivid", light: "flare", motion: "pulse", texture: "bars")),
        Vibe(id: "night", name: "Night sky", emoji: "🌙", recipe: Recipe(look: "moon", light: "glow", motion: "drift", sparkle: "stars")),
        Vibe(id: "billboard", name: "On a billboard", emoji: "🗽", recipe: Recipe(stage: "billboard")),
        Vibe(id: "original", name: "Original", emoji: "⚪️", recipe: Recipe()),
    ]

    /// The vibe a recipe matches (looks, light, motion, texture and sparkle the same), if any.
    static func vibe(of r: Recipe) -> Vibe? {
        vibes.first { v in v.recipe.look == r.look && v.recipe.light == r.light && v.recipe.motion == r.motion && v.recipe.texture == r.texture && v.recipe.sparkle == r.sparkle && (v.recipe.stage ?? "none") == (r.stage ?? "none") }
    }

    // MARK: - Looks: a colour cube per look, mixed with the original by how much

    typealias RGB = (r: Double, g: Double, b: Double)

    static func luma(_ c: RGB) -> Double { 0.2126 * c.r + 0.7152 * c.g + 0.0722 * c.b }
    private static func sat(_ c: RGB, _ s: Double) -> RGB { let l = luma(c); return (l + (c.r - l) * s, l + (c.g - l) * s, l + (c.b - l) * s) }
    private static func curve(_ x: Double, _ k: Double) -> Double { x + k * x * (1 - x) * (2 * x - 1) }
    private static func curve(_ c: RGB, _ k: Double) -> RGB { (curve(c.r, k), curve(c.g, k), curve(c.b, k)) }
    private static func add(_ c: RGB, _ d: RGB, _ w: Double) -> RGB { (c.r + d.r * w, c.g + d.g * w, c.b + d.b * w) }

    /// One colour through a look, all the way. Pure, so it's unit-tested.
    static func grade(_ look: String, _ c: RGB) -> RGB {
        let l = luma(c)
        switch look {
        case "vivid": return curve(sat((c.r + 0.01, c.g, c.b), 1.45), 0.35)
        case "cinema":
            var o = add(c, (-0.07, 0.02, 0.08), (1 - l) * (1 - l))
            o = add(o, (0.09, 0.025, -0.08), l * l)
            return sat(curve(o, 0.45), 1.05)
        case "golden": return sat(curve((c.r * 1.06 + 0.05, c.g * 1.0 + 0.025, c.b * 0.8), 0.15), 1.12)
        case "dream":
            let o = sat((c.r * 0.84 + 0.13, c.g * 0.84 + 0.12, c.b * 0.84 + 0.13), 0.82)
            return add(o, (0.05, 0.0, 0.035), l)
        case "retro":
            var o = sat((c.r * 0.8 + 0.1, c.g * 0.8 + 0.09, c.b * 0.8 + 0.08), 0.75)
            o = add(o, (0.0, 0.035, 0.03), 1 - l)
            return add(o, (0.06, 0.02, -0.02), l)
        case "noir":
            let k = curve(l, 0.85)
            return (k * 0.98, k * 0.99, k * 1.03)
        case "moon": return curve(sat((c.r * 0.86, c.g * 0.95 + 0.01, c.b * 1.08 + 0.05), 0.8), 0.2)
        case "neon":
            var o = sat(c, 1.75)
            o = add(o, (0.1, -0.02, 0.13), 1 - l)
            o = add(o, (-0.03, 0.07, 0.1), l)
            return curve(o, 0.3)
        case "sepia":
            let s = (l * 1.07 + 0.05, l * 0.95 + 0.03, l * 0.76)
            return (s.0 * 0.85 + c.r * 0.15, s.1 * 0.85 + c.g * 0.15, s.2 * 0.85 + c.b * 0.15)
        // Celebration grades — each tells its festival's story.
        case "diwali":   // lamplight: rich gold, warm shadows, colours that glow
            var o = add((c.r * 1.08 + 0.03, c.g * 1.0 + 0.015, c.b * 0.8), (0.05, 0.02, -0.01), (1 - l) * (1 - l))
            o = sat(curve(o, 0.32), 1.22)
            return o
        case "xmas":     // a warm room on a winter night: deep reds and greens, glowing highlights, cool shadows
            var o = add(c, (-0.02, 0.01, 0.05), (1 - l) * (1 - l))
            o = add(o, (0.08, 0.04, -0.03), l * l)
            return sat(curve(o, 0.35), 1.22)
        case "harvest":  // golden hour in the fall: amber light, soft warm blacks
            var o = (c.r * 1.05 + 0.05, c.g * 0.98 + 0.03, c.b * 0.78 + 0.01)
            o = add(o, (0.03, 0.015, 0.0), 1 - l)
            return sat(curve(o, 0.25), 1.1)
        case "spooky":   // teal shadows, orange highlights, a darker night
            var o = (c.r * 0.92, c.g * 0.92, c.b * 0.95)
            o = add(o, (-0.06, 0.03, 0.08), (1 - l) * (1 - l))
            o = add(o, (0.11, 0.03, -0.08), l * l)
            return sat(curve(o, 0.5), 0.92)
        case "frost":    // silver and blue: a clean, glittering winter
            let o = (c.r * 0.93 + 0.01, c.g * 0.98 + 0.02, c.b * 1.07 + 0.05)
            return sat(curve(o, 0.25), 0.92)
        case "festive":  // a party: vivid, warm, punchy
            let o = add(sat(c, 1.35), (0.03, 0.01, -0.02), 1)
            return curve(o, 0.35)
        case "romance":  // soft pink light, gentle contrast
            let o = sat((c.r * 0.9 + 0.08, c.g * 0.88 + 0.06, c.b * 0.9 + 0.07), 0.95)
            return add(o, (0.06, 0.0, 0.03), l)
        case "spring":   // fresh and bright, petal pinks and new greens
            let o = sat((c.r * 0.96 + 0.04, c.g * 0.97 + 0.035, c.b * 0.95 + 0.04), 1.15)
            return curve(o, 0.15)
        case "lunar":    // red and gold, lantern-lit
            var o = add(c, (0.09, 0.03, -0.05), l * l)
            o = add(o, (0.04, -0.01, -0.02), (1 - l) * (1 - l))
            return sat(curve(o, 0.35), 1.25)
        default: return c
        }
    }

    /// A colour cube (float RGBA, red fastest) for `look` mixed with the original by `amount`.
    static func cube(_ look: String, amount: Double, size n: Int = 24) -> Data {
        var v = [Float](); v.reserveCapacity(n * n * n * 4)
        let a = min(1, max(0, amount))
        for bi in 0..<n {
            for gi in 0..<n {
                for ri in 0..<n {
                    let c: RGB = (Double(ri) / Double(n - 1), Double(gi) / Double(n - 1), Double(bi) / Double(n - 1))
                    let o = grade(look, c)
                    func mix(_ x: Double, _ y: Double) -> Float { Float(min(1, max(0, x + (y - x) * a))) }
                    v.append(mix(c.r, o.r)); v.append(mix(c.g, o.g)); v.append(mix(c.b, o.b)); v.append(1)
                }
            }
        }
        return v.withUnsafeBufferPointer { Data(buffer: $0) }
    }

    // MARK: - Motion

    /// A smooth wobble in −1…1 (several slow waves), the same every time for the same x.
    static func wobble(_ x: Double) -> Double { (sin(x) + 0.6 * sin(2.17 * x + 1.3) + 0.3 * sin(3.91 * x + 2.1)) / 1.9 }

    /// How hard the beat is hitting at `t`: 1 right on a beat, falling away over about a tenth of a second.
    static func punch(_ t: Double, beats: [Double]) -> Double {
        var e = 0.0
        for b in beats where b <= t && t - b < 0.6 { e = max(e, exp(-(t - b) / 0.11)) }
        return e
    }

    /// How a `size` frame moves at `t` of `duration`: scaled about the middle and nudged, never showing an edge.
    static func motion(_ id: String, t: Double, duration: Double, size: CGSize, amount a: Double, beats: [Double]) -> CGAffineTransform {
        let W = Double(size.width), H = Double(size.height)
        let p = duration > 0 ? min(1, max(0, t / duration)) : 0
        var s = 1.0, dx = 0.0, dy = 0.0, rot = 0.0
        switch id {
        case "zoom": s = 1 + 0.16 * a * (p * p * (3 - 2 * p))
        case "pulse": s = 1 + 0.11 * a * punch(t, beats: beats)
        case "shake":
            s = 1 + 0.045 * a
            dx = wobble(t * 7.3) * W * 0.014 * a; dy = wobble(t * 6.1 + 5) * H * 0.012 * a; rot = wobble(t * 4.7 + 9) * 0.008 * a
        case "drift":
            s = 1.06 + 0.08 * a
            dx = (p * 2 - 1) * (s - 1) * W / 2 * 0.9
        default: break
        }
        // Keep every corner covered: the slack the zoom leaves bounds the nudge (rotation needs a little more zoom).
        s += abs(rot) * 1.2
        let slackX = (s - 1) * W / 2, slackY = (s - 1) * H / 2
        dx = min(slackX, max(-slackX, dx)); dy = min(slackY, max(-slackY, dy))
        return CGAffineTransform(translationX: -W / 2, y: -H / 2)
            .concatenating(CGAffineTransform(scaleX: s, y: s))
            .concatenating(CGAffineTransform(rotationAngle: rot))
            .concatenating(CGAffineTransform(translationX: W / 2 + dx, y: H / 2 + dy))
    }

    // MARK: - The beat of the video's own sound

    /// Beat times from loudness every `hop` seconds: where it jumps up clearly, at least 0.22 s apart. Pure.
    static func beats(loudness e: [Double], hop: Double) -> [Double] {
        guard e.count > 4 else { return [] }
        // In parts: Xcode 26 gave up type-checking the one-line forms (26 Dec).
        let flux: [Double] = (0..<e.count).map { (i: Int) -> Double in i == 0 ? 0 : max(0, e[i] - e[i - 1]) }
        let mean: Double = flux.reduce(0, +) / Double(flux.count)
        let squares: [Double] = flux.map { (x: Double) -> Double in (x - mean) * (x - mean) }
        let sd: Double = (squares.reduce(0, +) / Double(flux.count)).squareRoot()
        let bar = mean + 1.2 * sd
        guard sd > 1e-6 else { return [] }
        var out: [Double] = [], last = -1.0
        for i in 1..<(flux.count - 1) where flux[i] > bar && flux[i] >= flux[i - 1] && flux[i] >= flux[i + 1] {
            let t = Double(i) * hop
            if t - last >= 0.22 { out.append(t); last = t }
        }
        return out
    }

    /// A steady beat (twice a second) for videos with no sound or nothing to dance to.
    static func steady(_ duration: Double) -> [Double] { stride(from: 0.25, to: max(0.25, duration), by: 0.5).map { $0 } }

    /// The beats of the video's own sound (first five minutes), or a steady beat when there's nothing clear.
    static func beats(_ url: URL) async -> [Double] {
        let asset = AVURLAsset(url: url)
        let dur = (try? await asset.load(.duration).seconds) ?? 0
        guard let track = try? await asset.loadTracks(withMediaType: .audio).first, let reader = try? Guarded.reader(asset: asset) else { return steady(dur) }
        let rate = 8000.0, hop = 0.05
        let out = AVAssetReaderTrackOutput(track: track, outputSettings: [
            AVFormatIDKey: kAudioFormatLinearPCM, AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false,
            AVLinearPCMIsBigEndianKey: false, AVLinearPCMIsNonInterleaved: false, AVNumberOfChannelsKey: 1, AVSampleRateKey: rate,
        ])
        reader.timeRange = CMTimeRange(start: .zero, duration: CMTime(seconds: min(dur, 300), preferredTimescale: 600))
        guard reader.canAdd(out) else { return steady(dur) }
        reader.add(out)
        guard reader.startReading() else { return steady(dur) }
        let per = Int(rate * hop)
        var loud: [Double] = [], acc = 0.0, n = 0
        while let buf = out.next(of: asset), let block = CMSampleBufferGetDataBuffer(buf) {
            var len = 0; var ptr: UnsafeMutablePointer<Int8>?
            guard CMBlockBufferGetDataPointer(block, atOffset: 0, lengthAtOffsetOut: nil, totalLengthOut: &len, dataPointerOut: &ptr) == noErr, let ptr else { continue }
            ptr.withMemoryRebound(to: Int16.self, capacity: len / 2) { s in
                for i in 0..<(len / 2) {
                    let x = Double(s[i]) / 32768; acc += x * x; n += 1
                    if n == per { loud.append(sqrt(acc / Double(n))); acc = 0; n = 0 }
                }
            }
        }
        let found = beats(loudness: loud, hop: hop)
        return found.count >= max(2, Int(dur / 4)) ? found : steady(dur)
    }

    // MARK: - One frame

    /// What the composition keeps between frames: the colour cube, the sparkle painter, the words.
    final class Kit: @unchecked Sendable {
        let recipe: Recipe
        let cube: CIFilter?
        var painter: Celebrate.Painter?
        var words: (image: CIImage, size: CGSize)?
        /// The faces last found, so the face effects sit still and a frame where the finder blinks keeps them on.
        let fun = FaceFun.Memory()
        /// The person's own photo for behind them, upright.
        let backdrop: CIImage?
        /// The face engine (27 Nov rebuild): faces followed every frame, and hair, skin and the person's outline.
        /// Loaded only when the recipe has a face effect or a new background.
        let engine: FaceEngine?
        let lock = NSLock()
        /// The Time Machine era's own colour, cards and frozen frame.
        let era: TimeMachine.Kit?
        init(_ r: Recipe) {
            recipe = r
            era = TimeMachine.Kit(r)
            engine = (r.funny != "none" || r.background != "none") ? FaceEngine() : nil
            backdrop = r.background == "photo" ? r.backdrop.flatMap { CIImage(contentsOf: $0, options: [.applyOrientationProperty: true]) } : nil
            cube = r.look == "none" ? nil : CIFilter(name: "CIColorCubeWithColorSpace", parameters: [
                "inputCubeDimension": 24, "inputCubeData": VideoFX.cube(r.look, amount: min(1, 0.25 + r.amount), size: 24),
                "inputColorSpace": CGColorSpace(name: CGColorSpace.sRGB) as Any,
            ])
        }
    }

    /// The decorations a sparkle choice draws (a festival's, for "fest:<id>").
    static func sparkleTheme(_ id: String) -> Celebrate.Theme? {
        if id.hasPrefix("fest:") { return Celebrate.theme(String(id.dropFirst(5))) }
        let layers: [Celebrate.Layer]
        switch id {
        case "sparkles": layers = [.sparkles([0xFFFFFF, 0xFFE082, 0xFFD54A])]
        case "confetti": layers = [.confetti(Celebrate.rainbow)]
        case "hearts": layers = [.rise(["💖", "❤️", "💕"]), .sparkles([0xF8BBD0, 0xFFFFFF])]
        case "stars": layers = [.stars, .sparkles([0xFFFFFF, 0xB3E5FC])]
        case "snow": layers = [.snow]
        case "bubbles": layers = [.bubbles]
        case "fireworks": layers = [.fireworks(Celebrate.rainbow)]
        case "petals": layers = [.fall(["🌸", "🌺", "🌸"])]
        default: return nil
        }
        return Celebrate.Theme(id: "fx-" + id, name: id, emoji: "", greeting: "", months: [], keywords: [], palette: [], layers: layers)
    }

    static func gradient(_ center: CGPoint, _ radius: CGFloat, _ c: (Double, Double, Double), _ k: Double) -> CIImage? {
        CIFilter(name: "CIRadialGradient", parameters: [
            "inputCenter": CIVector(x: center.x, y: center.y), "inputRadius0": 0, "inputRadius1": radius,
            "inputColor0": CIColor(red: c.0 * k, green: c.1 * k, blue: c.2 * k), "inputColor1": CIColor(red: 0, green: 0, blue: 0),
        ])?.outputImage
    }
    static func screen(_ top: CIImage?, over img: CIImage) -> CIImage {
        guard let top else { return img }
        return top.applyingFilter("CIScreenBlendMode", parameters: [kCIInputBackgroundImageKey: img])
    }

    // MARK: - Behind the person, and funny faces

    /// Where the person is in a frame (1 = person), the frame's size, from the phone's own person finder. nil if none.
    static func personMask(_ img: CIImage, fast: Bool = false) -> CIImage? {
        let req = VNGeneratePersonSegmentationRequest()
        req.qualityLevel = fast ? .fast : .balanced
        req.outputPixelFormat = kCVPixelFormatType_OneComponent8
        try? VNImageRequestHandler(ciImage: img, options: [:]).look([req])
        guard let pb = req.results?.first?.pixelBuffer else { return nil }
        let m = CIImage(cvPixelBuffer: pb)
        guard m.extent.width > 0, m.extent.height > 0 else { return nil }
        return m.transformed(by: CGAffineTransform(scaleX: img.extent.width / m.extent.width, y: img.extent.height / m.extent.height))
    }

    private static func backdrop(_ id: String, src: CIImage, rect: CGRect, t: Double, a: Double) -> CIImage {
        let W = rect.width, H = rect.height, short = min(W, H)
        func linear(_ top: (Double, Double, Double), _ bottom: (Double, Double, Double)) -> CIImage {
            CIFilter(name: "CILinearGradient", parameters: [
                "inputPoint0": CIVector(x: W * 0.3, y: H), "inputPoint1": CIVector(x: W * 0.7, y: 0),
                "inputColor0": CIColor(red: top.0, green: top.1, blue: top.2), "inputColor1": CIColor(red: bottom.0, green: bottom.1, blue: bottom.2),
            ])?.outputImage?.cropped(to: rect) ?? CIImage(color: .black).cropped(to: rect)
        }
        switch id {
        case "blur": return src.clampedToExtent().applyingGaussianBlur(sigma: Double(short) * (0.012 + 0.03 * a)).cropped(to: rect)
        case "colorpop": return src.applyingFilter("CIPhotoEffectNoir").cropped(to: rect)
        case "studio": return linear((0.97, 0.97, 0.98), (0.80, 0.81, 0.84))
        case "sunset": return linear((0.99, 0.55, 0.35), (0.45, 0.20, 0.55))
        case "pastel": return linear((1.0, 0.80, 0.88), (0.70, 0.86, 1.0))
        case "night":
            var bg = linear((0.05, 0.06, 0.20), (0.22, 0.08, 0.32))
            // City lights: soft coloured glows drifting slowly, out of focus as behind a real person.
            for i in 0..<7 {
                let x = W * CGFloat((Double(i) * 0.153 + 0.04 * sin(t * 0.3 + Double(i))).truncatingRemainder(dividingBy: 1))
                let y = H * CGFloat(0.12 + 0.55 * Double((i * 37) % 10) / 10)
                let c: (Double, Double, Double) = [(1, 0.75, 0.3), (0.4, 0.7, 1), (1, 0.4, 0.7), (0.6, 1, 0.8)][i % 4]
                if let g = gradient(CGPoint(x: x, y: y), short * 0.16, c, 0.55) { bg = screen(g.cropped(to: rect), over: bg) }
            }
            return bg
        case "ai_tokyo":
            // Neon Tokyo night: deep sky, a parallax skyline, and drifting neon signs out of focus behind the person.
            var bg = linear((0.04, 0.03, 0.12), (0.30, 0.10, 0.36))
            let dark = CIImage(color: CIColor(red: 0.02, green: 0.02, blue: 0.06))
            let count = 9
            for i in 0..<count {
                let bw = W / CGFloat(count)
                let bx = CGFloat(i) * bw + CGFloat(3 * sin(t * 0.2 + Double(i)))
                let bh = H * (0.12 + 0.18 * CGFloat((i * 53) % 10) / 10)
                bg = dark.cropped(to: CGRect(x: bx, y: 0, width: bw * 0.92, height: bh)).composited(over: bg)
            }
            let neon: [(Double, Double, Double)] = [(1, 0.2, 0.6), (0.3, 0.9, 1), (1, 0.85, 0.2), (0.7, 0.3, 1)]
            for i in 0..<9 {
                let drift = (Double(i) * 0.12 + 0.05 * sin(t * 0.5 + Double(i))).truncatingRemainder(dividingBy: 1)
                let x = W * CGFloat(drift)
                let y = H * (0.18 + 0.5 * CGFloat((i * 29) % 10) / 10)
                if let g = gradient(CGPoint(x: x, y: y), short * 0.12, neon[i % neon.count], 0.7) { bg = screen(g.cropped(to: rect), over: bg) }
            }
            return bg.cropped(to: rect)
        case "ai_beach":
            // Warm shore: a bright sky, a rolling sea with a moving highlight, and a soft sun that drifts.
            var bg = linear((0.55, 0.78, 0.98), (0.98, 0.90, 0.74))
            let sea = CIImage(color: CIColor(red: 0.12, green: 0.42, blue: 0.62))
            bg = sea.cropped(to: CGRect(x: 0, y: 0, width: W, height: H * 0.42)).composited(over: bg)
            let wy = H * (0.30 + 0.05 * CGFloat(sin(t * 1.2)))
            if let hl = gradient(CGPoint(x: W * 0.5, y: wy), short * 0.5, (0.8, 0.95, 1.0), 0.5) {
                let streak = hl.transformed(by: CGAffineTransform(translationX: -W * 0.5, y: -wy)
                    .concatenating(CGAffineTransform(scaleX: 1, y: 0.1))
                    .concatenating(CGAffineTransform(translationX: W * 0.5, y: wy)))
                bg = screen(streak.cropped(to: rect), over: bg)
            }
            let sx = W * (0.5 + 0.08 * CGFloat(sin(t * 0.3)))
            if let sun = gradient(CGPoint(x: sx, y: H * 0.82), short * 0.4, (1.0, 0.95, 0.7), 0.95) { bg = screen(sun.cropped(to: rect), over: bg) }
            return bg.cropped(to: rect)
        default: return src
        }
    }

    /// One face: where it is and where its eyes are, in the frame's own points (origin bottom left, like Core Image).
    struct Face { let box: CGRect; let eyes: [CGPoint] }

    static func faces(in img: CIImage) -> [Face] {
        let req = VNDetectFaceLandmarksRequest()
        try? VNImageRequestHandler(ciImage: img, options: [:]).look([req])
        let W = img.extent.width, H = img.extent.height
        return (req.results ?? []).filter { $0.confidence > 0.5 }.map { f in
            let b = VNImageRectForNormalizedRect(f.boundingBox, Int(W), Int(H))
            let eyes = [f.landmarks?.leftEye, f.landmarks?.rightEye].compactMap { e -> CGPoint? in
                guard let e, e.pointCount > 0 else { return nil }
                let pts = e.normalizedPoints
                let cx = pts.map(\.x).reduce(0, +) / CGFloat(pts.count), cy = pts.map(\.y).reduce(0, +) / CGFloat(pts.count)
                return CGPoint(x: b.minX + cx * b.width, y: b.minY + cy * b.height)
            }
            return Face(box: b, eyes: eyes)
        }
    }

    /// The funny face on every face found. Pure apart from the face finder; the effect breathes a little with time.
    static func funnyFaces(_ id: String, _ img: CIImage, faces: [Face], t: Double, a: Double, rect: CGRect) -> CIImage {
        var out = img
        for f in faces {
            let c = CIVector(x: f.box.midX, y: f.box.midY + f.box.height * 0.08)
            let big = max(f.box.width, f.box.height)
            switch id {
            case "bighead":
                out = out.applyingFilter("CIBumpDistortion", parameters: [kCIInputCenterKey: c, kCIInputRadiusKey: big * 1.05, kCIInputScaleKey: 0.45 + 0.45 * a])
            case "tinyhead":
                out = out.applyingFilter("CIBumpDistortion", parameters: [kCIInputCenterKey: c, kCIInputRadiusKey: big * 1.0, kCIInputScaleKey: -(0.35 + 0.4 * a)])
            case "bigeyes":
                for e in f.eyes {
                    out = out.applyingFilter("CIBumpDistortion", parameters: [kCIInputCenterKey: CIVector(x: e.x, y: e.y), kCIInputRadiusKey: big * 0.24, kCIInputScaleKey: 0.55 + 0.4 * a])
                }
            case "stretchy":
                // The linear bump bends a whole band across the frame, so it's kept to a soft circle round the face
                // (26 Nov: it was stretching the background top to bottom).
                let warped = out.applyingFilter("CIBumpDistortionLinear", parameters: [kCIInputCenterKey: c, kCIInputRadiusKey: big * 0.95,
                                                                                       kCIInputAngleKey: Double.pi / 2, kCIInputScaleKey: 0.5 + 0.4 * a + 0.1 * sin(t * 3)])
                let ring = CIFilter(name: "CIRadialGradient", parameters: ["inputCenter": c, "inputRadius0": big * 0.75, "inputRadius1": big * 1.1,
                                                                           "inputColor0": CIColor.white, "inputColor1": CIColor.black])?.outputImage
                if let ring {
                    out = warped.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: out, kCIInputMaskImageKey: ring])
                } else { out = warped }
            case "wobbly":
                out = out.applyingFilter("CITwirlDistortion", parameters: [kCIInputCenterKey: c, kCIInputRadiusKey: big * 0.9,
                                                                            kCIInputAngleKey: (0.35 + 0.7 * a) * sin(t * 5)])
            default: break
            }
        }
        return out.cropped(to: rect)
    }

    /// One frame with the whole recipe on it. `src` is upright with its corner at zero and `size` big.
    static func frame(_ src: CIImage, t: Double, duration: Double, size: CGSize, kit: Kit, beats: [Double], caption: Celebrate.Caption?) -> CIImage {
        let r = kit.recipe, a = min(1, max(0, r.amount))
        let rect = CGRect(origin: .zero, size: size)
        let W = size.width, H = size.height, short = min(W, H), long = max(W, H)
        // Behind the person and funny faces first, on the clean picture.
        var base = src
        // The face engine, when it loaded: faces every frame, and hair, skin and the person's outline from one look.
        let seen = kit.engine.map { $0.step(src, t: t, wantParts: r.background != "none" || FaceFun.usesParts(r.funny)) }
        let parts = seen.flatMap { FaceFun.parts($0, guide: src) }
        let mask = r.background != "none" ? (parts?.person ?? personMask(src)) : nil
        if let mask {
            var bg = backdrop(r.background == "photo" ? "blur" : r.background, src: src, rect: rect, t: t, a: a)
            if r.background == "photo", let photo = kit.backdrop, photo.extent.width > 1, photo.extent.height > 1 {
                // Their photo, filling the frame (cropped evenly, never stretched).
                let k = max(W / photo.extent.width, H / photo.extent.height)
                let scaled = photo.transformed(by: CGAffineTransform(scaleX: k, y: k))
                bg = scaled.transformed(by: CGAffineTransform(translationX: rect.midX - scaled.extent.midX, y: rect.midY - scaled.extent.midY)).cropped(to: rect)
            }
            if r.background == "blur" || r.background == "photo" && kit.backdrop == nil {
                // Blur only what's behind the person, so the person never bleeds into the blur as a halo: the picture
                // without the person, blurred, divided by how much of it was there.
                let behind = src.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: CIImage.empty(),
                                                                                  kCIInputMaskImageKey: mask.applyingFilter("CIColorInvert")]).cropped(to: rect)
                let sigma = Double(short) * (0.012 + 0.03 * a)
                let blurred = behind.clampedToExtent().applyingGaussianBlur(sigma: sigma).cropped(to: rect)
                let wide = src.clampedToExtent().applyingGaussianBlur(sigma: sigma).cropped(to: rect)
                // Where almost nothing behind was seen (deep inside the person), the plain blur is used instead.
                let seenBehind = blurred.applyingFilter("CIColorMatrix", parameters: [
                    "inputRVector": CIVector(x: 0, y: 0, z: 0, w: 4), "inputGVector": CIVector(x: 0, y: 0, z: 0, w: 4),
                    "inputBVector": CIVector(x: 0, y: 0, z: 0, w: 4), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 0),
                    "inputBiasVector": CIVector(x: 0, y: 0, z: 0, w: 1)]).applyingFilter("CIColorClamp").cropped(to: rect)
                bg = blurred.unpremultiplyingAlpha().settingAlphaOne(in: rect)
                    .applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: wide, kCIInputMaskImageKey: seenBehind]).cropped(to: rect)
            }
            let soft = parts == nil ? mask.clampedToExtent().applyingGaussianBlur(sigma: 1.5).cropped(to: rect) : mask
            base = src.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: bg, kCIInputMaskImageKey: soft]).cropped(to: rect)
            // Light-wrap: a thin band of the scene's own light bled over the person's outline, so they read as lit by the
            // scene and immersed in it, not pasted on top. Painted, bundled scenes only (not portrait blur or their photo).
            if sceneBackground(r.background) {
                let edge = soft.applyingFilter("CIMorphologyGradient", parameters: [kCIInputRadiusKey: max(2.0, Double(short) * 0.01)])
                    .clampedToExtent().applyingGaussianBlur(sigma: Double(short) * 0.006).cropped(to: rect)
                let glow = bg.clampedToExtent().applyingGaussianBlur(sigma: Double(short) * 0.02).cropped(to: rect)
                base = glow.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: base, kCIInputMaskImageKey: edge]).cropped(to: rect)
            }
        }
        if r.funny != "none" {
            // 30 Nov, Manan's video: effects went on a big cartoon statue behind the child. Only faces on a real person
            // (the phone's own person finder, which doesn't take statues or drawings for people) get an effect.
            let people = personMask(src, fast: true)
            let realParts = parts.map { FaceFun.onlyRealPeople($0, person: people) }
            var scene = seen.map { FaceFun.scene(engine: $0, parts: realParts, for: r.funny, src: src) }
                ?? FaceFun.scene(src, for: r.funny, t: t, memory: kit.fun, person: people)
            scene.faces = FaceFun.onlyRealPeople(scene.faces, person: people)
            // 30 Nov, Manan's real video: a face across the room (about a tenth of the frame) was seen by the face
            // engine as a head but got no face mesh, so shades, crown and puppy drew nothing at all. Then the plain
            // face finder places the face instead.
            if seen != nil, scene.faces.isEmpty {
                scene.faces = FaceFun.onlyRealPeople(FaceFun.scene(src, for: r.funny, t: t, memory: kit.fun, person: people).faces, person: people)
            }
            base = FaceFun.apply(r.funny, to: base, scene: scene, t: t, amount: a, memory: kit.fun).cropped(to: rect)
        }
        // Motion first (on the clean picture), clamped so the edges never show.
        var img = base.clampedToExtent().transformed(by: motion(r.motion, t: t, duration: duration, size: size, amount: a, beats: beats)).cropped(to: rect)
        // Look.
        if let f = kit.cube { f.setValue(img, forKey: kCIInputImageKey); img = f.outputImage?.cropped(to: rect) ?? img }
        // Light.
        switch r.light {
        case "glow":
            img = img.applyingFilter("CIBloom", parameters: [kCIInputRadiusKey: short * 0.03, kCIInputIntensityKey: 0.25 + 0.85 * a]).cropped(to: rect)
        case "leak":
            let c1 = CGPoint(x: W * (0.15 + 0.7 * (0.5 + 0.5 * sin(t * 0.55))), y: H * (0.82 + 0.1 * sin(t * 0.8)))
            let c2 = CGPoint(x: W * (0.85 - 0.6 * (0.5 + 0.5 * sin(t * 0.43 + 1.7))), y: H * 0.12)
            img = screen(gradient(c1, long * 0.62, (1, 0.5, 0.18), 0.85 * a)?.cropped(to: rect), over: img)
            img = screen(gradient(c2, long * 0.5, (1, 0.25, 0.45), 0.6 * a)?.cropped(to: rect), over: img)
        case "sun":
            let breathe = 1 + 0.06 * sin(t * 1.3)
            img = screen(gradient(CGPoint(x: W * 0.1, y: H * 0.92), long * 0.75 * breathe, (1, 0.72, 0.3), 0.9 * a)?.cropped(to: rect), over: img)
        case "flare":
            let x = ((t * 0.42).truncatingRemainder(dividingBy: 1.5) - 0.25) * W
            let cy = H * 0.55
            let streak = gradient(CGPoint(x: x, y: cy), H * 0.95, (1, 0.93, 0.8), 0.95 * a)?
                .transformed(by: CGAffineTransform(translationX: -x, y: -cy).concatenating(CGAffineTransform(scaleX: 0.14, y: 1)).concatenating(CGAffineTransform(translationX: x, y: cy)))
            img = screen(streak?.cropped(to: rect), over: img)
            img = screen(gradient(CGPoint(x: x, y: cy), short * 0.18, (1, 0.95, 0.85), 0.7 * a)?.cropped(to: rect), over: img)
        case "edges":
            let hue = 0.5 + 0.5 * sin(t * 1.6)
            let col = (0.95 * (1 - hue) + 0.1 * hue, 0.15 * (1 - hue) + 0.95 * hue, 1.0)
            let e = img.applyingFilter("CIEdges", parameters: [kCIInputIntensityKey: 5])
                .applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: 0])
                .applyingFilter("CIColorMatrix", parameters: [
                    "inputRVector": CIVector(x: col.0 * 1.6 * a, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: col.1 * 1.6 * a, z: 0, w: 0),
                    "inputBVector": CIVector(x: 0, y: 0, z: col.2 * 1.6 * a, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 0), "inputBiasVector": CIVector(x: 0, y: 0, z: 0, w: 1),
                ])
                .applyingGaussianBlur(sigma: Double(short) * 0.004).cropped(to: rect)
            img = e.applyingFilter("CIAdditionCompositing", parameters: [kCIInputBackgroundImageKey: img]).cropped(to: rect)
        case "vignette":
            img = img.applyingFilter("CIVignetteEffect", parameters: [
                kCIInputCenterKey: CIVector(x: W / 2, y: H / 2), kCIInputRadiusKey: long * 0.62, kCIInputIntensityKey: 0.35 + 0.75 * a, "inputFalloff": 0.6,
            ]).cropped(to: rect)
        default: break
        }
        // Texture.
        switch r.texture {
        case "grain", "vhs":
            if let noise = CIFilter(name: "CIRandomGenerator")?.outputImage {
                let n = Int(t * 30)
                let mono = noise.transformed(by: CGAffineTransform(translationX: CGFloat((n * 137) % 997), y: CGFloat((n * 271) % 991)))
                    .applyingFilter("CIColorMatrix", parameters: [
                        "inputRVector": CIVector(x: 0, y: 1, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 1, z: 0, w: 0),
                        "inputBVector": CIVector(x: 0, y: 1, z: 0, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 0), "inputBiasVector": CIVector(x: 0, y: 0, z: 0, w: 1),
                    ]).cropped(to: rect)
                let grained = mono.applyingFilter("CISoftLightBlendMode", parameters: [kCIInputBackgroundImageKey: img]).cropped(to: rect)
                img = img.applyingFilter("CIDissolveTransition", parameters: [kCIInputTargetImageKey: grained, kCIInputTimeKey: (r.texture == "vhs" ? 0.3 : 0.2) + 0.5 * a]).cropped(to: rect)
            }
            if r.texture == "vhs" {
                let dx = Double(W) * (0.002 + 0.005 * a) * (1 + 0.5 * wobble(t * 9))
                func only(_ v: (Double, Double, Double), alpha: Double) -> CIImage {
                    img.applyingFilter("CIColorMatrix", parameters: [
                        "inputRVector": CIVector(x: v.0, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: v.1, z: 0, w: 0),
                        "inputBVector": CIVector(x: 0, y: 0, z: v.2, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: alpha),
                    ])
                }
                let red = only((1, 0, 0), alpha: 1).transformed(by: CGAffineTransform(translationX: dx, y: 0))
                // Every channel keeps full alpha: Core Image works premultiplied, so a colour with alpha 0 is dropped — that
                // left only the red channel and the whole video came out red (27 Nov, Manan's recording).
                let green = only((0, 1, 0), alpha: 1), blue = only((0, 0, 1), alpha: 1).transformed(by: CGAffineTransform(translationX: -dx, y: 0))
                img = red.applyingFilter("CIAdditionCompositing", parameters: [kCIInputBackgroundImageKey: green])
                    .applyingFilter("CIAdditionCompositing", parameters: [kCIInputBackgroundImageKey: blue]).cropped(to: rect)
                if let lines = CIFilter(name: "CIStripesGenerator", parameters: [
                    "inputCenter": CIVector(x: 0, y: 0), "inputColor0": CIColor(red: 1, green: 1, blue: 1),
                    "inputColor1": CIColor(red: 1 - 0.28 * a, green: 1 - 0.28 * a, blue: 1 - 0.28 * a), "inputWidth": max(1.5, Double(short) / 240), "inputSharpness": 0.4,
                ])?.outputImage?.transformed(by: CGAffineTransform(rotationAngle: .pi / 2)).cropped(to: rect) {
                    img = lines.applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: img]).cropped(to: rect)
                }
            }
        default: break
        }
        // Cinema bars slide in over the first half second — under the decorations, so nothing is ever hidden behind them.
        if r.texture == "bars" {
            let tall = H > W
            let full = tall ? H * 0.09 : max(0, (H - W / 2.39) / 2)
            let bar = full * CGFloat(min(1, t / 0.5)) * CGFloat(0.7 + 0.3 * a)
            let black = CIImage(color: .black)
            img = black.cropped(to: CGRect(x: 0, y: H - bar, width: W, height: bar)).composited(over: img)
            img = black.cropped(to: CGRect(x: 0, y: 0, width: W, height: bar)).composited(over: img)
        }
        // Time Machine: the era's colour, film and gate (its cards and banners go on top, last).
        if let e = kit.era { img = TimeMachine.picture(img, t: t, duration: duration, size: size, kit: e) }
        // Sparkle.
        kit.lock.lock()
        if kit.painter == nil, let th = sparkleTheme(r.sparkle) {
            let k = min(1, 1280 / max(W, H))
            kit.painter = Celebrate.Painter(theme: th, size: CGSize(width: W * k, height: H * k), amount: 0.45 + 1.15 * a)
        }
        if kit.words == nil, let c = caption, let cg = Celebrate.captionImage(c, frame: size)?.cgImage {
            kit.words = (CIImage(cgImage: cg), CGSize(width: cg.width, height: cg.height))
        }
        let painter = kit.painter, words = kit.words
        kit.lock.unlock()
        if let p = painter { img = Celebrate.decorate(img, painter: p, t: t, size: size) }
        // Words, arriving in their style.
        if let w = words, let c = caption {
            let wimg = w.image, sz = w.size
            let (alpha, scale, lift) = wordsMotion(r.words, t: t)
            let cx = c.center.x * W, cy = (1 - c.center.y) * H + lift * H
            let placed = wimg
                .applyingFilter("CIColorMatrix", parameters: ["inputAVector": CIVector(x: 0, y: 0, z: 0, w: alpha)])
                .transformed(by: CGAffineTransform(translationX: -sz.width / 2, y: -sz.height / 2)
                    .concatenating(CGAffineTransform(scaleX: scale, y: scale))
                    .concatenating(CGAffineTransform(translationX: cx, y: cy)))
            img = placed.composited(over: img)
        }
        if let e = kit.era { img = TimeMachine.top(img, t: t, duration: duration, size: size, kit: e) }
        // Put me in a scene/place: the whole finished clip is placed onto a surface in a scene drawn on the phone (a
        // billboard, a mirror, the beach, a cinema screen, a TV, a phone, a frame, a jumbotron, a magazine, a hologram),
        // so it reads as part of the place. Keeps the output's own size.
        if let st = r.stage, st != "none" { img = StageFX.wrap(st, img, t: t, size: size).cropped(to: rect) }
        return img.cropped(to: rect)
    }

    /// How the words look at `t`: how see-through, how big, how far up (share of the height). Pure.
    static func wordsMotion(_ style: String, t: Double) -> (alpha: Double, scale: Double, lift: Double) {
        let s = max(0, t - 0.2)
        switch style {
        case "fade": return (min(1, s / 0.7), 1, 0)
        case "slide":
            let p = min(1, s / 0.55), e = 1 - pow(1 - p, 3)
            return (min(1, s / 0.3), 1, -0.08 * (1 - e))
        case "bounce":
            let p = min(1, s / 0.45)
            let pop = p < 1 ? 1.18 * sin(p * .pi / 2) - 0.18 * sin(p * .pi) : 1
            return (min(1, s / 0.2), pop, s > 0.45 ? 0.006 * sin((s - 0.45) * 4.2) : 0)
        default: // pop: grows past full size, settles
            let p = min(1, s / 0.4)
            let scale = p < 1 ? 0.4 + 0.75 * p + 0.25 * sin(p * .pi) * (1 - p) * 2 : 1
            return (min(1, s / 0.15), min(1.2, scale), 0)
        }
    }

    // MARK: - The video

    /// The whole recipe on every frame of `asset`: for the live preview (set on the player item) and the saved file.
    static func composition(for asset: AVAsset, recipe: Recipe, caption: Celebrate.Caption?, beats: [Double]) async -> AVVideoComposition? {
        let track = try? await asset.loadTracks(withMediaType: .video).first
        let tr = (try? await track?.load(.preferredTransform)) ?? .identity
        let duration = (try? await asset.load(.duration).seconds) ?? 0
        let orient: CGImagePropertyOrientation = {
            switch (tr.a, tr.b, tr.c, tr.d) {
            case (0, 1, -1, 0): return .right
            case (0, -1, 1, 0): return .left
            case (-1, 0, 0, -1): return .down
            default: return .up
            }
        }()
        let kit = Kit(recipe)
        let made = try? await AVMutableVideoComposition.videoComposition(with: asset) { request in
            let render = request.renderSize
            var src = request.sourceImage
            if abs(src.extent.width - render.width) > 2 || abs(src.extent.height - render.height) > 2, orient != .up { src = src.oriented(orient) }
            if src.extent.origin != .zero { src = src.transformed(by: CGAffineTransform(translationX: -src.extent.minX, y: -src.extent.minY)) }
            let out = frame(src, t: request.compositionTime.seconds, duration: duration, size: render, kit: kit, beats: beats, caption: caption)
            request.finish(with: out, context: nil)
        }
        return made?.inStandardColor()
    }

    /// Saves the video with the recipe on it — picture and sound — with live progress. nil if the phone couldn't make it.
    static func export(_ source: URL, recipe: Recipe, caption: Celebrate.Caption?) async -> URL? {
        let built = await VideoSound.build(source, music: TimeMachine.music(recipe.era, recipe.music), song: recipe.song, keep: recipe.keep, speed: TimeMachine.speed(recipe.era))
        var b = built.beats
        if recipe.motion == "pulse", b.isEmpty { b = await beats(source) }
        guard let comp = await composition(for: built.asset, recipe: recipe, caption: caption, beats: b),
              let s = AVAssetExportSession(asset: built.asset, presetName: AVAssetExportPresetHighestQuality) else { return nil }
        let out = VideoEngine.tempURL("mp4")
        s.outputURL = out; s.outputFileType = .mp4; s.videoComposition = comp; s.audioMix = built.mix; s.metadata = []
        let secs = (try? await built.asset.load(.duration).seconds) ?? 0
        return await VideoEngine.run(s, seconds: secs) ? out : nil
    }

    /// A quick, smaller copy of the first seconds with the recipe on, for a player that can't run the effects live (the
    /// build machine's simulator fails any video composition in playback; export works). Plays in the preview box.
    static func previewClip(_ source: URL, recipe: Recipe, beats: [Double], seconds: Double = 8) async -> URL? {
        let built = await VideoSound.build(source, music: TimeMachine.music(recipe.era, recipe.music), song: recipe.song, keep: recipe.keep, speed: TimeMachine.speed(recipe.era))
        guard let comp = await composition(for: built.asset, recipe: recipe, caption: nil, beats: beats.isEmpty ? built.beats : beats),
              let s = AVAssetExportSession(asset: built.asset, presetName: AVAssetExportPresetHighestQuality) else { return nil }
        let length = (try? await built.asset.load(.duration)) ?? .zero
        s.videoComposition = comp
        s.audioMix = built.mix
        s.metadata = []
        s.timeRange = CMTimeRange(start: .zero, duration: CMTimeMinimum(length, CMTime(seconds: seconds, preferredTimescale: 600)))
        let out = VideoEngine.tempURL("mp4")
        s.outputURL = out; s.outputFileType = .mp4
        guard await ExportGuard.run(s) else { NSLog("VIDEOFX| previewClip export failed: %@", String(describing: s.error)); return nil }
        return FileManager.default.fileExists(atPath: out.path) ? out : nil
    }

    /// A small picture of the recipe on one frame, for the choices (the moment `t` of a `duration` clip).
    static let context = CIContext(options: [.cacheIntermediates: false])
    static func still(_ poster: CGImage, recipe: Recipe, t: Double = 1.4, duration: Double = 4, beats: [Double] = []) -> UIImage? {
        let src = CIImage(cgImage: poster)
        let out = frame(src, t: t, duration: duration, size: src.extent.size, kit: Kit(recipe), beats: beats.isEmpty ? [t - 0.03] : beats, caption: nil)
        guard let cg = context.createCGImage(out, from: out.extent) else { return nil }
        return UIImage(cgImage: cg)
    }
}

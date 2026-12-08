import CoreImage
import UIKit

/// Time Machine (8 Dec, Manan): the video as if it was filmed in another time — a 1920s silent film, the Wild West,
/// 1950s Technicolor, a 1970s home movie, a 1980s VHS tape, Breaking News or a documentary. Each era is its colour, its
/// film (flicker, scratches, grain, tracking lines, the rounded gate of a home projector) and its cards on top (the
/// title card, the WANTED poster the last moment freezes into, the PLAY stamp, the news banner and ticker, the name on
/// screen). Like the rest of the Video Studio, every frame is a pure function of its time, so the preview and the saved
/// video match; the one exception is the Wild West's frozen last moment, which is the first frame drawn at that time.
enum TimeMachine {
    struct Era: Identifiable, Equatable {
        let id: String, name: String, emoji: String
        /// What the person's words become on this era ("" = it takes none).
        let words: String
        /// The words used when the person gives none.
        let fallback: String
    }

    static let eras: [Era] = [
        Era(id: "none", name: "Today", emoji: "⚪️", words: "", fallback: ""),
        Era(id: "silent", name: "1920s silent film", emoji: "🎩", words: "The title card", fallback: "A Picture in One Reel"),
        Era(id: "western", name: "Wild West", emoji: "🤠", words: "The name on the WANTED poster", fallback: "The Kid"),
        Era(id: "technicolor", name: "1950s Technicolor", emoji: "🍭", words: "", fallback: ""),
        Era(id: "homemovie", name: "1970s home movie", emoji: "📽️", words: "", fallback: ""),
        Era(id: "vhs", name: "1980s VHS", emoji: "📼", words: "", fallback: ""),
        Era(id: "news", name: "Breaking News", emoji: "📺", words: "The news ticker", fallback: "Local legend does it again"),
        Era(id: "doc", name: "Documentary", emoji: "🎥", words: "The name on screen", fallback: "A remarkable life"),
    ]

    static func era(_ id: String?) -> Era? { eras.first { $0.id == (id ?? "none") && $0.id != "none" } }

    /// How much faster the whole video plays: silent films ran fast (cranked by hand, shown at sound speed).
    static func speed(_ id: String?) -> Double { id == "silent" ? 1.35 : 1 }

    /// A silent film is silent: the video's own sound goes (music the person picks stays).
    static func music(_ id: String?, _ music: String) -> String { id == "silent" && music == "original" ? "none" : music }

    /// The words that go on the video for this era: the person's, or the era's own when they gave none. "" for none.
    static func text(_ id: String?, _ given: String?) -> String {
        guard let e = era(id), !e.words.isEmpty else { return "" }
        let t = (given ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? L(e.fallback) : t
    }

    // MARK: - Pure pieces (unit-tested)

    typealias RGB = VideoFX.RGB

    private static func clamp(_ x: Double) -> Double { min(1, max(0, x)) }
    private static func sat(_ c: RGB, _ s: Double) -> RGB { let l = VideoFX.luma(c); return (l + (c.r - l) * s, l + (c.g - l) * s, l + (c.b - l) * s) }
    /// An S-curve: more contrast for k > 0.
    private static func curve(_ x: Double, _ k: Double) -> Double { x + k * x * (1 - x) * (2 * x - 1) }

    /// One colour through an era, all the way.
    static func grade(_ id: String, _ c: RGB) -> RGB {
        let l = VideoFX.luma(c)
        let out: RGB
        switch id {
        case "silent":       // silver nitrate: black and white, hard contrast, the faintest warmth
            let k = curve(curve(l, 0.6), 0.3)
            out = (k, k * 0.985, k * 0.94)
        case "western":      // an old albumen print: deep sepia
            let k = curve(l, 0.4)
            out = (k * 1.05 + 0.07, k * 0.86 + 0.04, k * 0.58 + 0.015)
        case "technicolor":  // three-strip: candy reds, cyan skies, glowing skin
            var s = sat(c, 1.75)
            s = (s.r * 1.08 + 0.02, s.g * 0.98, s.b * 1.04)
            out = (curve(s.r, 0.3), curve(s.g, 0.3), curve(s.b, 0.3))
        case "homemovie":    // Super 8 that sat in a drawer: faded, warm, the blacks gone milky
            let s = sat(c, 0.72)
            out = (s.r * 0.8 + 0.13, s.g * 0.78 + 0.1, s.b * 0.66 + 0.08)
        case "vhs":          // a tape: punchy colour, blue in the shadows, highlights that bloom
            let s = sat(c, 1.3)
            out = (curve(s.r, 0.12), curve(s.g, 0.12), curve(s.b, 0.12) + 0.07 * (1 - l))
        case "news":         // a broadcast camera: clean, a little crisp
            let s = sat(c, 1.1)
            out = (curve(s.r, 0.15), curve(s.g, 0.15), curve(s.b, 0.15))
        case "doc":          // a film grade: muted, teal shadows, warm highlights
            let s = sat(c, 0.82)
            let w = l - 0.5
            out = (curve(s.r + 0.06 * w, 0.22), curve(s.g + 0.01 * w, 0.22), curve(s.b - 0.07 * w + 0.015, 0.22))
        default: out = c
        }
        return (clamp(out.r), clamp(out.g), clamp(out.b))
    }

    /// A colour cube for an era (float RGBA, red fastest), mixed with the original by `amount`.
    static func cube(_ id: String, amount: Double, size n: Int = 24) -> Data {
        var v = [Float](); v.reserveCapacity(n * n * n * 4)
        let a = clamp(amount)
        for bi in 0..<n { for gi in 0..<n { for ri in 0..<n {
            let c: RGB = (Double(ri) / Double(n - 1), Double(gi) / Double(n - 1), Double(bi) / Double(n - 1))
            let o = grade(id, c)
            func mix(_ x: Double, _ y: Double) -> Float { Float(clamp(x + (y - x) * a)) }
            v.append(mix(c.r, o.r)); v.append(mix(c.g, o.g)); v.append(mix(c.b, o.b)); v.append(1)
        } } }
        return v.withUnsafeBufferPointer { Data(buffer: $0) }
    }

    /// A steady pseudo-random number in −1…1 for `n` — the same every time, so a frame always looks the same.
    static func noise(_ n: Int) -> Double {
        let x = sin(Double(n) * 12.9898 + 78.233) * 43758.5453
        return (x - floor(x)) * 2 - 1
    }

    /// Old film moves on at 18 frames a second: which film frame `t` is.
    static func filmFrame(_ t: Double) -> Int { Int(floor(t * 18)) }

    /// How much of the silent title card shows at `t`: all of it for the first 1.2 s, gone by 1.6 s.
    static func titleCard(_ t: Double, duration: Double) -> Double {
        guard duration >= 3 else { return 0 }
        if t < 1.2 { return 1 }
        return max(0, 1 - (t - 1.2) / 0.4)
    }

    /// When the Wild West video freezes into its WANTED poster: the last 2.2 s, for a video long enough to spare them.
    static func freezeAt(_ duration: Double) -> Double? { duration >= 4 ? duration - 2.2 : nil }

    /// How far the ticker has moved at `t`, wrapped to one copy of its words (`width` wide) so it scrolls for ever.
    static func tickerShift(_ t: Double, width: Double, speed: Double) -> Double {
        guard width > 1 else { return 0 }
        let d = max(0, t) * speed
        return d - floor(d / width) * width
    }

    /// When the name shows in a documentary (in, out): about a second in, for five seconds, inside the video.
    static func lowerThird(_ duration: Double) -> (start: Double, end: Double) {
        let start = min(1.0, duration * 0.15), end = min(start + 5, max(start + 1, duration - 0.4))
        return (start, end)
    }

    /// The tape's date stamp: today's month and day, back in 1987. Like "DEC 8 1987".
    static func vhsStamp(_ date: Date, calendar: Calendar = .current) -> String {
        let months = ["JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"]
        let c = calendar.dateComponents([.month, .day], from: date)
        return "\(months[max(0, min(11, (c.month ?? 1) - 1))]) \(c.day ?? 1) 1987"
    }

    // MARK: - What one video keeps between frames

    final class Kit: @unchecked Sendable {
        let id: String
        let amount: Double
        let text: String
        let cube: CIFilter?
        let stamp: String
        private let lock = NSLock()
        private var made: [String: CIImage] = [:]
        private var frozen: CIImage?
        private var poster: CIImage?

        init?(_ r: VideoFX.Recipe) {
            guard let e = TimeMachine.era(r.era) else { return nil }
            id = e.id
            amount = min(1, max(0, r.amount))
            text = TimeMachine.text(e.id, r.eraText)
            stamp = TimeMachine.vhsStamp(Date())
            cube = CIFilter(name: "CIColorCubeWithColorSpace", parameters: [
                "inputCubeDimension": 24, "inputCubeData": TimeMachine.cube(e.id, amount: min(1, 0.55 + amount), size: 24),
                "inputColorSpace": CGColorSpace(name: CGColorSpace.sRGB) as Any,
            ])
        }

        /// An overlay drawn once per video and kept.
        func image(_ key: String, _ draw: () -> CIImage?) -> CIImage? {
            lock.lock(); if let have = made[key] { lock.unlock(); return have }; lock.unlock()
            guard let img = draw() else { return nil }
            lock.lock(); made[key] = img; lock.unlock()
            return img
        }

        /// The frame the Wild West freezes on, kept as pixels (the video's own frame buffers are reused).
        func freeze(_ img: CIImage) -> CIImage {
            lock.lock(); defer { lock.unlock() }
            if let f = frozen { return f }
            guard let cg = VideoFX.context.createCGImage(img, from: img.extent) else { return img }
            let f = CIImage(cgImage: cg)
            frozen = f
            return f
        }

        func wanted(_ draw: () -> CIImage?) -> CIImage? {
            lock.lock(); if let p = poster { lock.unlock(); return p }; lock.unlock()
            let p = draw()
            lock.lock(); poster = p; lock.unlock()
            return p
        }
    }

    // MARK: - The picture: colour, film and gate

    static func picture(_ src: CIImage, t: Double, duration: Double, size: CGSize, kit: Kit) -> CIImage {
        let rect = CGRect(origin: .zero, size: size), W = size.width, H = size.height, short = min(W, H)
        let a = kit.amount, f = filmFrame(t)
        var img = src
        // Gate weave: old film never sits still in the projector.
        if ["silent", "western", "homemovie"].contains(kit.id) {
            let k = kit.id == "homemovie" ? 0.004 : 0.003
            let dx = noise(f * 7 + 1) * Double(short) * k * a, dy = noise(f * 11 + 2) * Double(short) * k * 1.4 * a
            img = img.clampedToExtent().transformed(by: CGAffineTransform(scaleX: 1.02, y: 1.02).concatenating(
                CGAffineTransform(translationX: -W * 0.01 + dx, y: -H * 0.01 + dy))).cropped(to: rect)
        }
        if let c = kit.cube { c.setValue(img, forKey: kCIInputImageKey); img = c.outputImage?.cropped(to: rect) ?? img }

        switch kit.id {
        case "silent":
            img = flicker(img, f: f, by: 0.09 * a)
            img = grain(img, t: t, rect: rect, mix: 0.32 + 0.25 * a)
            img = scratches(img, f: f, rect: rect, a: a, count: 3)
            img = dust(img, f: f, rect: rect, a: a, count: 7)
            img = vignette(img, rect: rect, intensity: 0.9 + 0.6 * a)
        case "western":
            img = flicker(img, f: f, by: 0.05 * a)
            img = grain(img, t: t, rect: rect, mix: 0.45 + 0.25 * a)
            img = scratches(img, f: f + 400, rect: rect, a: a * 0.7, count: 2)
            img = dust(img, f: f + 900, rect: rect, a: a, count: 5)
            if let worn = kit.image("worn", { wornEdges(size) }) {
                img = worn.applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: img]).cropped(to: rect)
            }
        case "technicolor":
            img = img.applyingFilter("CIBloom", parameters: [kCIInputRadiusKey: short * 0.02, kCIInputIntensityKey: 0.2 + 0.35 * a]).cropped(to: rect)
            img = grain(img, t: t, rect: rect, mix: 0.12)
        case "homemovie":
            img = grain(img, t: t, rect: rect, mix: 0.28 + 0.2 * a)
            let long = max(W, H)
            let c1 = CGPoint(x: W * (0.1 + 0.8 * (0.5 + 0.5 * sin(t * 0.7))), y: H * (0.9 - 0.15 * sin(t * 0.5)))
            img = VideoFX.screen(VideoFX.gradient(c1, long * 0.55, (1, 0.45, 0.15), (0.45 + 0.4 * a) * (0.6 + 0.4 * abs(sin(t * 0.9))))?.cropped(to: rect), over: img).cropped(to: rect)
            if noise(Int(t * 2) + 50) > 0.55 {   // now and then the film burns bright for a moment
                let c2 = CGPoint(x: W * 0.92, y: H * (0.5 + 0.4 * noise(Int(t * 2) + 60)))
                img = VideoFX.screen(VideoFX.gradient(c2, long * 0.45, (1, 0.62, 0.3), 0.7 * a)?.cropped(to: rect), over: img).cropped(to: rect)
            }
            img = flicker(img, f: f, by: 0.03 * a)
            if let gate = kit.image("gate", { roundedGate(size) }) {
                img = img.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: CIImage(color: .black).cropped(to: rect),
                                                                         kCIInputMaskImageKey: gate]).cropped(to: rect)
            }
        case "vhs":
            img = vhs(img, t: t, rect: rect, a: a)
        case "news":
            img = img.applyingFilter("CISharpenLuminance", parameters: [kCIInputSharpnessKey: 0.3]).cropped(to: rect)
        case "doc":
            img = grain(img, t: t, rect: rect, mix: 0.14)
            img = vignette(img, rect: rect, intensity: 0.35 + 0.3 * a)
            let tall = H > W
            let bar = tall ? H * 0.1 : max(0, (H - W / 2.39) / 2)
            let black = CIImage(color: .black)
            img = black.cropped(to: CGRect(x: 0, y: H - bar, width: W, height: bar)).composited(over: img)
            img = black.cropped(to: CGRect(x: 0, y: 0, width: W, height: bar)).composited(over: img).cropped(to: rect)
        default: break
        }
        return img.cropped(to: rect)
    }

    // MARK: - On top: cards, banners, stamps

    static func top(_ img: CIImage, t: Double, duration: Double, size: CGSize, kit: Kit) -> CIImage {
        let rect = CGRect(origin: .zero, size: size), W = size.width, H = size.height, short = min(W, H)
        var out = img
        switch kit.id {
        case "silent":
            let k = titleCard(t, duration: duration)
            if k > 0, let card = kit.image("title", { titleCardImage(kit.text, size: size) }) {
                let lit = flicker(card, f: filmFrame(t) + 3000, by: 0.06)
                out = fade(lit, k).composited(over: out)
            }
        case "western":
            if let at = freezeAt(duration), t >= at {
                let still = kit.freeze(out)
                if let poster = kit.wanted({ wantedPoster(still, name: kit.text, size: size) }) {
                    let p = min(1, (t - at) / 0.35), e = 1 - pow(1 - p, 3)
                    let s = 1.12 - 0.12 * e
                    let moved = poster.transformed(by: CGAffineTransform(translationX: -W / 2, y: -H / 2)
                        .concatenating(CGAffineTransform(scaleX: s, y: s)).concatenating(CGAffineTransform(translationX: W / 2, y: H / 2)))
                    out = fade(moved, e).composited(over: still)
                } else { out = still }
            }
        case "vhs":
            if t < 4, Int(t * 2) % 2 == 0 || t < 2, let play = kit.image("play", { osd("PLAY ▶", size: size, alignRight: false) }) {
                out = play.composited(over: out)
            }
            if let stamp = kit.image("stamp", { osd(kit.stamp, size: size, alignRight: true) }) { out = stamp.composited(over: out) }
        case "news":
            out = news(out, t: t, size: size, kit: kit)
        case "doc":
            let (start, end) = lowerThird(duration)
            if t >= start, t <= end, let name = kit.image("name", { nameCard(kit.text, size: size) }) {
                let inK = min(1, (t - start) / 0.45), outK = min(1, (end - t) / 0.45)
                let k = min(inK, outK), e = 1 - pow(1 - k, 3)
                let slid = name.transformed(by: CGAffineTransform(translationX: -short * 0.03 * (1 - e), y: 0))
                out = fade(slid, e).composited(over: out)
            }
        default: break
        }
        return out.cropped(to: rect)
    }

    // MARK: - Film

    private static func fade(_ img: CIImage, _ k: Double) -> CIImage {
        img.applyingFilter("CIColorMatrix", parameters: [
            "inputRVector": CIVector(x: k, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: k, z: 0, w: 0),
            "inputBVector": CIVector(x: 0, y: 0, z: k, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: k),
        ])
    }

    /// The projector lamp breathing: each film frame a little brighter or darker.
    private static func flicker(_ img: CIImage, f: Int, by k: Double) -> CIImage {
        let g = 1 + k * noise(f)
        return img.applyingFilter("CIColorMatrix", parameters: [
            "inputRVector": CIVector(x: g, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: g, z: 0, w: 0),
            "inputBVector": CIVector(x: 0, y: 0, z: g, w: 0),
        ])
    }

    private static func grain(_ img: CIImage, t: Double, rect: CGRect, mix: Double) -> CIImage {
        guard let noiseImg = CIFilter(name: "CIRandomGenerator")?.outputImage else { return img }
        let n = Int(t * 24)
        let mono = noiseImg.transformed(by: CGAffineTransform(translationX: CGFloat((n * 137) % 997), y: CGFloat((n * 271) % 991)))
            .applyingFilter("CIColorMatrix", parameters: [
                "inputRVector": CIVector(x: 0, y: 1, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 1, z: 0, w: 0),
                "inputBVector": CIVector(x: 0, y: 1, z: 0, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 0), "inputBiasVector": CIVector(x: 0, y: 0, z: 0, w: 1),
            ]).cropped(to: rect)
        let grained = mono.applyingFilter("CISoftLightBlendMode", parameters: [kCIInputBackgroundImageKey: img]).cropped(to: rect)
        return img.applyingFilter("CIDissolveTransition", parameters: [kCIInputTargetImageKey: grained, kCIInputTimeKey: min(1, mix)]).cropped(to: rect)
    }

    /// Thin vertical scratches that jump about from film frame to film frame.
    private static func scratches(_ img: CIImage, f: Int, rect: CGRect, a: Double, count: Int) -> CIImage {
        var out = img
        let W = rect.width, H = rect.height
        for i in 0..<count where noise(f * 13 + i * 31) > 0.15 {
            let x = W * CGFloat(0.5 + 0.48 * noise(f * 17 + i * 7))
            let w = max(1, W * CGFloat(0.0015 + 0.0015 * abs(noise(f * 5 + i))))
            let light = noise(f * 3 + i * 11) > 0
            let alpha = CGFloat(0.25 + 0.35 * a)
            let line = CIImage(color: CIColor(red: light ? 1 : 0, green: light ? 1 : 0, blue: light ? 0.95 : 0, alpha: alpha))
            let top = H * CGFloat(0.5 + 0.5 * abs(noise(f * 19 + i))), bottom = H * CGFloat(0.4 * abs(noise(f * 23 + i)))
            out = line.cropped(to: CGRect(x: x, y: bottom, width: w, height: max(1, top - bottom + H * 0.3))).composited(over: out)
        }
        return out.cropped(to: rect)
    }

    /// Specks of dust and hair on the film.
    private static func dust(_ img: CIImage, f: Int, rect: CGRect, a: Double, count: Int) -> CIImage {
        var out = img
        let W = rect.width, H = rect.height, short = min(W, H)
        for i in 0..<count where noise(f * 29 + i * 3) > -0.1 {
            let c = CGPoint(x: W * CGFloat(0.5 + 0.5 * noise(f * 37 + i * 13)), y: H * CGFloat(0.5 + 0.5 * noise(f * 41 + i * 17)))
            let r = short * CGFloat(0.003 + 0.006 * abs(noise(f * 43 + i)))
            let dark = noise(f * 47 + i) > -0.4
            let v: CGFloat = dark ? 0 : 1
            guard let speck = CIFilter(name: "CIRadialGradient", parameters: [
                "inputCenter": CIVector(x: c.x, y: c.y), "inputRadius0": r * 0.4, "inputRadius1": r,
                "inputColor0": CIColor(red: v, green: v, blue: v, alpha: CGFloat(0.55 + 0.35 * a)), "inputColor1": CIColor(red: v, green: v, blue: v, alpha: 0),
            ])?.outputImage?.cropped(to: CGRect(x: c.x - r, y: c.y - r, width: r * 2, height: r * 2)) else { continue }
            out = speck.composited(over: out)
        }
        return out.cropped(to: rect)
    }

    private static func vignette(_ img: CIImage, rect: CGRect, intensity: Double) -> CIImage {
        img.applyingFilter("CIVignetteEffect", parameters: [
            kCIInputCenterKey: CIVector(x: rect.midX, y: rect.midY), kCIInputRadiusKey: max(rect.width, rect.height) * 0.6,
            kCIInputIntensityKey: intensity, "inputFalloff": 0.55,
        ]).cropped(to: rect)
    }

    /// A tape: colours bleeding sideways, scan lines, the noisy strip at the bottom and a tracking band rolling through.
    private static func vhs(_ src: CIImage, t: Double, rect: CGRect, a: Double) -> CIImage {
        let W = rect.width, H = rect.height, short = min(W, H)
        // Colour bleed: the colour (not the detail) smears to the right, red and blue a little apart.
        let soft = src.clampedToExtent().applyingFilter("CIMotionBlur", parameters: [kCIInputRadiusKey: short * (0.006 + 0.008 * a), kCIInputAngleKey: 0]).cropped(to: rect)
        var img = src.applyingFilter("CIDissolveTransition", parameters: [kCIInputTargetImageKey: soft, kCIInputTimeKey: 0.45]).cropped(to: rect)
        let dx = Double(W) * (0.003 + 0.004 * a)
        func only(_ v: (Double, Double, Double)) -> CIImage {
            img.applyingFilter("CIColorMatrix", parameters: [
                "inputRVector": CIVector(x: v.0, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: v.1, z: 0, w: 0),
                "inputBVector": CIVector(x: 0, y: 0, z: v.2, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 1),
            ])
        }
        let red = only((1, 0, 0)).transformed(by: CGAffineTransform(translationX: dx, y: 0))
        let blue = only((0, 0, 1)).transformed(by: CGAffineTransform(translationX: -dx * 0.6, y: 0))
        img = red.applyingFilter("CIAdditionCompositing", parameters: [kCIInputBackgroundImageKey: only((0, 1, 0))])
            .applyingFilter("CIAdditionCompositing", parameters: [kCIInputBackgroundImageKey: blue]).cropped(to: rect)
        img = grain(img, t: t, rect: rect, mix: 0.25)
        // Scan lines.
        if let lines = CIFilter(name: "CIStripesGenerator", parameters: [
            "inputCenter": CIVector(x: 0, y: 0), "inputColor0": CIColor(red: 1, green: 1, blue: 1),
            "inputColor1": CIColor(red: 1 - 0.22 * a, green: 1 - 0.22 * a, blue: 1 - 0.22 * a), "inputWidth": max(1.5, Double(short) / 260), "inputSharpness": 0.4,
        ])?.outputImage?.transformed(by: CGAffineTransform(rotationAngle: .pi / 2)).cropped(to: rect) {
            img = lines.applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: img]).cropped(to: rect)
        }
        // A tracking band rolls up the picture every few seconds: the lines in it slip sideways and fizz.
        let cycle = 4.5, p = (t.truncatingRemainder(dividingBy: cycle)) / 1.4
        if p < 1 {
            let bandH = H * 0.07, y = H * CGFloat(p) * 1.1 - bandH
            let band = CGRect(x: 0, y: y, width: W, height: bandH)
            let slip = img.clampedToExtent().transformed(by: CGAffineTransform(translationX: W * CGFloat(0.025 + 0.03 * a) * CGFloat(noise(Int(t * 30))), y: 0)).cropped(to: band)
            img = slip.composited(over: img)
            img = whiteNoise(t, rect: band, alpha: 0.25 + 0.3 * a).composited(over: img)
        }
        // The noisy strip a tape always has at the bottom.
        img = whiteNoise(t + 9, rect: CGRect(x: 0, y: 0, width: W, height: max(2, H * 0.012)), alpha: 0.55).composited(over: img)
        return img.cropped(to: rect)
    }

    /// Fizzing white specks over `rect`.
    private static func whiteNoise(_ t: Double, rect: CGRect, alpha: Double) -> CIImage {
        guard let n = CIFilter(name: "CIRandomGenerator")?.outputImage else { return CIImage.empty() }
        let k = Int(t * 30)
        return n.transformed(by: CGAffineTransform(scaleX: 6, y: 1).concatenating(CGAffineTransform(translationX: CGFloat((k * 211) % 983), y: CGFloat((k * 97) % 977))))
            .applyingFilter("CIColorMatrix", parameters: [
                "inputRVector": CIVector(x: 0, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 0, z: 0, w: 0),
                "inputBVector": CIVector(x: 0, y: 0, z: 0, w: 0),
                // Only the brightest specks show: alpha = (g - 0.75) × 4 × alpha.
                "inputAVector": CIVector(x: 0, y: 4 * alpha, z: 0, w: 0), "inputBiasVector": CIVector(x: 1, y: 1, z: 1, w: -3 * alpha),
            ])
            .applyingFilter("CIColorClamp")
            .cropped(to: rect)
    }

    // MARK: - News

    private static func news(_ img: CIImage, t: Double, size: CGSize, kit: Kit) -> CIImage {
        let W = size.width, short = min(W, size.height)
        var out = img
        // The LIVE bug, its dot blinking.
        if let live = kit.image("live", { liveBug(size: size, dot: true) }), let off = kit.image("live-off", { liveBug(size: size, dot: false) }) {
            out = (Int(t * 1.6) % 2 == 0 ? live : off).composited(over: out)
        }
        // The banner slides in from the left.
        let p = min(1, max(0, (t - 0.3) / 0.5)), e = 1 - pow(1 - p, 3)
        guard e > 0, let banner = kit.image("banner", { newsBanner(size: size) }) else { return out }
        out = banner.transformed(by: CGAffineTransform(translationX: -W * (1 - e), y: 0)).composited(over: out)
        // The ticker: the person's words going by, for ever.
        let strip = tickerRect(size)
        if let words = kit.image("ticker", { tickerWords(kit.text, height: strip.height) }) {
            let tw = words.extent.width
            let shift = tickerShift(t, width: Double(tw), speed: Double(short) * 0.28)
            var x = strip.minX + W * 0.02 - CGFloat(shift) - W * (1 - e)
            var row = CIImage.empty()
            while x < W { row = words.transformed(by: CGAffineTransform(translationX: x, y: strip.minY)).composited(over: row); x += tw }
            out = row.cropped(to: strip).composited(over: out)
        }
        return out
    }

    /// Where the ticker runs (CI coordinates, from the bottom).
    static func tickerRect(_ size: CGSize) -> CGRect {
        let short = min(size.width, size.height)
        let h = short * 0.065
        let bottom = size.height > size.width ? size.height * 0.11 : short * 0.04
        return CGRect(x: 0, y: bottom, width: size.width, height: h)
    }

    // MARK: - Drawing the cards (UIKit, drawn once per video)

    private static func render(_ size: CGSize, _ draw: (CGContext) -> Void) -> CIImage? {
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = false
        let img = UIGraphicsImageRenderer(size: size, format: fmt).image { ctx in draw(ctx.cgContext) }
        return img.cgImage.map { CIImage(cgImage: $0) }
    }

    private static func font(_ names: [String], _ size: CGFloat, weight: UIFont.Weight = .bold) -> UIFont {
        for n in names { if let f = UIFont(name: n, size: size) { return f } }
        return .systemFont(ofSize: size, weight: weight)
    }

    private static func draw(_ text: String, in r: CGRect, font: UIFont, color: UIColor, align: NSTextAlignment = .center, shadow: NSShadow? = nil, kern: CGFloat = 0) {
        let para = NSMutableParagraphStyle(); para.alignment = align; para.lineBreakMode = .byWordWrapping
        var attrs: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: color, .paragraphStyle: para, .kern: kern]
        if let shadow { attrs[.shadow] = shadow }
        let s = NSAttributedString(string: text, attributes: attrs)
        let box = s.boundingRect(with: CGSize(width: r.width, height: .greatestFiniteMagnitude), options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil)
        s.draw(with: CGRect(x: r.minX, y: r.midY - box.height / 2, width: r.width, height: box.height), options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil)
    }

    /// The fitted font size for `text` in a box, from `start` down.
    private static func fit(_ text: String, names: [String], start: CGFloat, in r: CGRect, kern: CGFloat = 0) -> UIFont {
        var size = start
        while size > 8 {
            let f = font(names, size)
            let s = NSAttributedString(string: text, attributes: [.font: f, .kern: kern])
            let box = s.boundingRect(with: CGSize(width: r.width, height: .greatestFiniteMagnitude), options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil)
            if box.height <= r.height { return f }
            size *= 0.9
        }
        return font(names, 8)
    }

    private static let serif = ["Didot-Bold", "Baskerville-Bold", "Georgia-Bold"]
    private static let slab = ["Copperplate-Bold", "AmericanTypewriter-Bold", "Georgia-Bold"]

    /// The silent film's title card: white words in a double border on black.
    static func titleCardImage(_ text: String, size: CGSize) -> CIImage? {
        render(size) { c in
            let W = size.width, H = size.height, s = min(W, H)
            c.setFillColor(UIColor(white: 0.04, alpha: 1).cgColor); c.fill(CGRect(origin: .zero, size: size))
            c.setStrokeColor(UIColor(white: 0.92, alpha: 1).cgColor)
            let outer = CGRect(origin: .zero, size: size).insetBy(dx: s * 0.07, dy: s * 0.07)
            c.setLineWidth(max(2, s * 0.008)); c.stroke(outer)
            c.setLineWidth(max(1, s * 0.003)); c.stroke(outer.insetBy(dx: s * 0.022, dy: s * 0.022))
            // Small diamonds at the corners.
            for p in [CGPoint(x: outer.minX, y: outer.minY), CGPoint(x: outer.maxX, y: outer.minY), CGPoint(x: outer.minX, y: outer.maxY), CGPoint(x: outer.maxX, y: outer.maxY)] {
                let d = s * 0.022
                c.move(to: CGPoint(x: p.x, y: p.y - d)); c.addLine(to: CGPoint(x: p.x + d, y: p.y)); c.addLine(to: CGPoint(x: p.x, y: p.y + d)); c.addLine(to: CGPoint(x: p.x - d, y: p.y)); c.closePath()
                c.setFillColor(UIColor(white: 0.92, alpha: 1).cgColor); c.fillPath()
            }
            let box = outer.insetBy(dx: s * 0.09, dy: s * 0.12)
            let f = fit(text, names: serif, start: s * 0.11, in: box)
            draw(text, in: box, font: f, color: UIColor(white: 0.95, alpha: 1))
            // A thin rule under the words.
            c.setFillColor(UIColor(white: 0.9, alpha: 1).cgColor)
            c.fill(CGRect(x: W / 2 - s * 0.12, y: box.maxY - s * 0.02, width: s * 0.24, height: max(1, s * 0.003)))
        }
    }

    /// Burnt, worn edges for the Wild West (multiplied over the picture: white = untouched).
    static func wornEdges(_ size: CGSize) -> CIImage? {
        render(size) { c in
            let W = size.width, H = size.height, s = min(W, H)
            c.setFillColor(UIColor.white.cgColor); c.fill(CGRect(origin: .zero, size: size))
            let space = CGColorSpaceCreateDeviceRGB()
            let colors = [UIColor(white: 1, alpha: 0).cgColor, UIColor(red: 0.35, green: 0.2, blue: 0.08, alpha: 0.85).cgColor] as CFArray
            if let g = CGGradient(colorsSpace: space, colors: colors, locations: [0.55, 1]) {
                c.saveGState(); c.translateBy(x: W / 2, y: H / 2); c.scaleBy(x: W / max(W, H), y: H / max(W, H))
                c.drawRadialGradient(g, startCenter: .zero, startRadius: 0, endCenter: .zero, endRadius: max(W, H) * 0.75, options: [.drawsAfterEndLocation])
                c.restoreGState()
            }
            // Blotches along the edges, always in the same places.
            for i in 0..<60 {
                let side = i % 4
                let along = CGFloat(0.5 + 0.5 * noise(i * 7 + 3)), depth = CGFloat(abs(noise(i * 13 + 5))) * s * 0.05
                let r = s * CGFloat(0.01 + 0.03 * abs(noise(i * 19 + 1)))
                let p: CGPoint
                switch side {
                case 0: p = CGPoint(x: along * W, y: depth)
                case 1: p = CGPoint(x: along * W, y: H - depth)
                case 2: p = CGPoint(x: depth, y: along * H)
                default: p = CGPoint(x: W - depth, y: along * H)
                }
                c.setFillColor(UIColor(red: 0.3, green: 0.17, blue: 0.06, alpha: CGFloat(0.25 + 0.35 * abs(noise(i * 23))) ).cgColor)
                c.fillEllipse(in: CGRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 1.6))
            }
        }
    }

    /// The home projector's rounded gate (a mask: white shows the picture).
    static func roundedGate(_ size: CGSize) -> CIImage? {
        guard let hard = render(size, { c in
            let s = min(size.width, size.height)
            c.setFillColor(UIColor.black.cgColor); c.fill(CGRect(origin: .zero, size: size))
            let r = CGRect(origin: .zero, size: size).insetBy(dx: s * 0.035, dy: s * 0.035)
            c.setFillColor(UIColor.white.cgColor)
            c.addPath(UIBezierPath(roundedRect: r, cornerRadius: s * 0.09).cgPath); c.fillPath()
        }) else { return nil }
        return hard.clampedToExtent().applyingGaussianBlur(sigma: Double(min(size.width, size.height)) * 0.008).cropped(to: hard.extent)
    }

    /// The tape's on-screen words, top left (PLAY ▶) or bottom right (the date).
    static func osd(_ text: String, size: CGSize, alignRight: Bool) -> CIImage? {
        render(size) { _ in
            let W = size.width, H = size.height, s = min(W, H)
            let f = UIFont.monospacedSystemFont(ofSize: s * 0.055, weight: .heavy)
            let sh = NSShadow(); sh.shadowColor = UIColor(white: 0, alpha: 0.75); sh.shadowOffset = CGSize(width: s * 0.004, height: s * 0.004); sh.shadowBlurRadius = s * 0.006
            let r = alignRight ? CGRect(x: W * 0.3, y: H - s * 0.17, width: W * 0.65, height: s * 0.09)
                               : CGRect(x: W * 0.06, y: s * 0.07, width: W * 0.6, height: s * 0.09)
            draw(text, in: r, font: f, color: UIColor(white: 0.97, alpha: 0.95), align: alignRight ? .right : .left, shadow: sh, kern: s * 0.004)
        }
    }

    /// The words under LIVE that mark a Breaking News video as a joke.
    static let parodyTag = "PARODY"

    /// LIVE, top left, in a red box; the dot blinks. PARODY under it.
    static func liveBug(size: CGSize, dot: Bool) -> CIImage? {
        render(size) { c in
            let s = min(size.width, size.height)
            let box = CGRect(x: s * 0.05, y: s * 0.06, width: s * 0.2, height: s * 0.07)
            c.setFillColor(UIColor(red: 0.85, green: 0.07, blue: 0.1, alpha: 1).cgColor)
            c.addPath(UIBezierPath(roundedRect: box, cornerRadius: s * 0.012).cgPath); c.fillPath()
            if dot {
                c.setFillColor(UIColor.white.cgColor)
                let d = s * 0.022
                c.fillEllipse(in: CGRect(x: box.minX + s * 0.022, y: box.midY - d / 2, width: d, height: d))
            }
            draw("LIVE", in: CGRect(x: box.minX + s * 0.05, y: box.minY, width: box.width - s * 0.06, height: box.height),
                 font: .systemFont(ofSize: s * 0.042, weight: .heavy), color: .white, align: .center, kern: s * 0.003)
            // 8 Dec (Manan: yes): the video says plainly it's a joke, so nobody takes it for real news.
            let sh = NSShadow(); sh.shadowColor = UIColor(white: 0, alpha: 0.8); sh.shadowOffset = CGSize(width: s * 0.003, height: s * 0.003); sh.shadowBlurRadius = s * 0.005
            draw(parodyTag, in: CGRect(x: box.minX, y: box.maxY + s * 0.008, width: box.width, height: s * 0.04),
                 font: .systemFont(ofSize: s * 0.028, weight: .heavy), color: .white, align: .center, shadow: sh, kern: s * 0.004)
        }
    }

    /// The red BREAKING NEWS banner and the dark strip the ticker runs in (the ticker's words are drawn on it per frame).
    static func newsBanner(size: CGSize) -> CIImage? {
        render(size) { c in
            let W = size.width, H = size.height, s = min(W, H)
            let strip = tickerRect(size)
            // UIKit's y runs down: flip the ticker strip.
            let stripUI = CGRect(x: 0, y: H - strip.maxY, width: W, height: strip.height)
            c.setFillColor(UIColor(red: 0.06, green: 0.09, blue: 0.2, alpha: 0.92).cgColor); c.fill(stripUI)
            let red = CGRect(x: 0, y: stripUI.minY - s * 0.1, width: W * 0.94, height: s * 0.1)
            c.setFillColor(UIColor(red: 0.82, green: 0.05, blue: 0.08, alpha: 1).cgColor); c.fill(red)
            c.setFillColor(UIColor.white.cgColor); c.fill(CGRect(x: 0, y: red.minY, width: W * 0.94, height: max(1, s * 0.004)))
            draw("BREAKING NEWS", in: red.insetBy(dx: s * 0.04, dy: 0), font: fit("BREAKING NEWS", names: ["HelveticaNeue-CondensedBlack", "Futura-CondensedExtraBold"], start: s * 0.07, in: red.insetBy(dx: s * 0.04, dy: s * 0.01)),
                 color: .white, align: .left, kern: s * 0.002)
        }
    }

    /// One copy of the ticker's words (with a separator), as tall as the strip.
    static func tickerWords(_ text: String, height: CGFloat) -> CIImage? {
        let f = UIFont.systemFont(ofSize: height * 0.55, weight: .bold)
        let s = NSAttributedString(string: text.uppercased() + "   •   ", attributes: [.font: f, .foregroundColor: UIColor.white])
        let w = ceil(s.size().width)
        guard w > 1 else { return nil }
        return render(CGSize(width: w, height: height)) { _ in
            let b = s.size()
            s.draw(at: CGPoint(x: 0, y: (height - b.height) / 2))
        }
    }

    /// The documentary's name on screen: a thin warm rule and the name, lower left.
    static func nameCard(_ text: String, size: CGSize) -> CIImage? {
        render(size) { c in
            let W = size.width, H = size.height, s = min(W, H)
            let tall = H > W
            let bar = tall ? H * 0.1 : max(0, (H - W / 2.39) / 2)
            let box = CGRect(x: W * 0.07, y: H - bar - s * 0.2, width: W * 0.8, height: s * 0.11)
            c.setFillColor(UIColor(red: 0.96, green: 0.74, blue: 0.25, alpha: 1).cgColor)
            c.fill(CGRect(x: box.minX, y: box.minY + s * 0.01, width: max(2, s * 0.008), height: box.height - s * 0.02))
            let sh = NSShadow(); sh.shadowColor = UIColor(white: 0, alpha: 0.6); sh.shadowBlurRadius = s * 0.01; sh.shadowOffset = .zero
            let r = box.offsetBy(dx: s * 0.03, dy: 0)
            draw(text, in: CGRect(x: r.minX, y: r.minY, width: r.width - s * 0.03, height: r.height),
                 font: fit(text, names: ["AvenirNext-DemiBold", "HelveticaNeue-Medium"], start: s * 0.06, in: CGRect(x: 0, y: 0, width: r.width - s * 0.03, height: r.height)),
                 color: .white, align: .left, shadow: sh)
        }
    }

    /// The WANTED poster: aged paper, the frozen moment in a frame, the name and a reward.
    static func wantedPoster(_ still: CIImage, name: String, size: CGSize) -> CIImage? {
        guard let cg = VideoFX.context.createCGImage(still, from: still.extent) else { return nil }
        let photo = UIImage(cgImage: cg)
        return render(size) { c in
            let W = size.width, H = size.height, s = min(W, H), tall = H > W
            // Paper: warm, darker at the edges, flecked.
            c.setFillColor(UIColor(red: 0.9, green: 0.81, blue: 0.62, alpha: 1).cgColor); c.fill(CGRect(origin: .zero, size: size))
            let space = CGColorSpaceCreateDeviceRGB()
            if let g = CGGradient(colorsSpace: space, colors: [UIColor(white: 1, alpha: 0).cgColor, UIColor(red: 0.45, green: 0.28, blue: 0.1, alpha: 0.7).cgColor] as CFArray, locations: [0.5, 1]) {
                c.saveGState(); c.translateBy(x: W / 2, y: H / 2); c.scaleBy(x: W / max(W, H), y: H / max(W, H))
                c.drawRadialGradient(g, startCenter: .zero, startRadius: 0, endCenter: .zero, endRadius: max(W, H) * 0.72, options: [.drawsAfterEndLocation])
                c.restoreGState()
            }
            for i in 0..<220 {
                let p = CGPoint(x: W * CGFloat(0.5 + 0.5 * noise(i * 3 + 1)), y: H * CGFloat(0.5 + 0.5 * noise(i * 5 + 2)))
                let r = s * CGFloat(0.001 + 0.003 * abs(noise(i * 7)))
                c.setFillColor(UIColor(red: 0.4, green: 0.25, blue: 0.1, alpha: CGFloat(0.15 + 0.3 * abs(noise(i * 11)))).cgColor)
                c.fillEllipse(in: CGRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 2))
            }
            let ink = UIColor(red: 0.2, green: 0.12, blue: 0.06, alpha: 1)
            // Layout: WANTED, DEAD OR ALIVE, the photo, the name, the reward.
            let m = s * 0.06
            let top = tall ? H * 0.08 : m
            let wantedR = CGRect(x: m, y: top, width: W - m * 2, height: s * (tall ? 0.2 : 0.17))
            draw("WANTED", in: wantedR, font: fit("WANTED", names: slab, start: s * 0.22, in: wantedR, kern: s * 0.01), color: ink, kern: s * 0.01)
            let doaR = CGRect(x: m, y: wantedR.maxY, width: W - m * 2, height: s * 0.07)
            draw("DEAD OR ALIVE", in: doaR, font: fit("DEAD OR ALIVE", names: slab, start: s * 0.06, in: doaR, kern: s * 0.006), color: ink, kern: s * 0.006)
            let bottomBlock = s * (tall ? 0.3 : 0.24)
            let photoArea = CGRect(x: m * 1.5, y: doaR.maxY + s * 0.03, width: W - m * 3, height: H - doaR.maxY - s * 0.03 - bottomBlock - (tall ? H * 0.05 : m * 0.5))
            let ps = photo.size, k = min(photoArea.width / ps.width, photoArea.height / ps.height)
            let pr = CGRect(x: photoArea.midX - ps.width * k / 2, y: photoArea.midY - ps.height * k / 2, width: ps.width * k, height: ps.height * k)
            photo.draw(in: pr)
            c.setStrokeColor(ink.cgColor); c.setLineWidth(max(2, s * 0.012)); c.stroke(pr.insetBy(dx: -s * 0.008, dy: -s * 0.008))
            let nameR = CGRect(x: m, y: pr.maxY + s * 0.03, width: W - m * 2, height: s * 0.11)
            let upper = name.uppercased()
            draw(upper, in: nameR, font: fit(upper, names: slab, start: s * 0.09, in: nameR), color: ink)
            let rewardR = CGRect(x: m, y: nameR.maxY + s * 0.005, width: W - m * 2, height: s * 0.08)
            draw("REWARD $5,000", in: rewardR, font: fit("REWARD $5,000", names: slab, start: s * 0.065, in: rewardR, kern: s * 0.004), color: UIColor(red: 0.55, green: 0.1, blue: 0.05, alpha: 1), kern: s * 0.004)
        }
    }
}

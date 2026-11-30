import CoreImage
import UIKit

/// What each Face fun effect does to a frame (26 Nov). Colour and skin first, on the picture as filmed (so the masks
/// sit exactly on the face Vision found), then the warps, then the stickers on top.
extension FaceFun {
    /// What was found in a frame.
    struct Scene {
        var faces: [Face] = []
        var body: Body?
        /// Where the person is (1 = person), the frame's size; nil if not asked for or none.
        var person: CIImage?
        /// The face engine's parts (hair, face skin, person, heads), when the engine ran (27 Nov rebuild).
        var parts: Parts?
    }

    /// What's kept from frame to frame so the effects sit still.
    final class Memory: @unchecked Sendable {
        var faces: [Face] = []
        var body: Body?
        var skin: [CIColor] = []
        var t = -10.0
        let lock = NSLock()
    }

    static func needsBody(_ id: String) -> Bool { id == "longlegs" }
    static func needsPerson(_ id: String) -> Bool { id == "bald" }
    /// The effects that use the face engine's parts map (hair, face skin): Bald and the skin effects.
    static func usesParts(_ id: String) -> Bool { ["bald", "alien", "zombie", "robot", "glow", "beautiful", "wholesome", "bighead", "tinyhead"].contains(id) }

    /// The faces (steadied against the last frame's) and, when the effect needs them, the body and the person's outline.
    static func scene(_ img: CIImage, for id: String, t: Double, memory: Memory, person: @autoclosure () -> CIImage?) -> Scene {
        var found = faces(in: img)
        var b = needsBody(id) ? body(in: img) : nil
        memory.lock.lock()
        let near = abs(t - memory.t) < 0.6
        if found.isEmpty, near { found = memory.faces }                      // the finder blinked: keep the effect on
        else if !found.isEmpty {
            found = near ? smoothed(found, previous: memory.faces) : found
            memory.faces = found; memory.t = t
        }
        if needsBody(id) {
            if let new = b, let old = memory.body, near {
                func l(_ o: CGPoint, _ n: CGPoint) -> CGPoint { CGPoint(x: n.x + (o.x - n.x) * 0.6, y: n.y + (o.y - n.y) * 0.6) }
                b = Body(hips: l(old.hips, new.hips), neck: l(old.neck, new.neck), ankles: new.ankles.map { n in old.ankles.map { l($0, n) } ?? n })
            } else if b == nil, near { b = memory.body }
            if b != nil { memory.body = b }
        }
        memory.lock.unlock()
        return Scene(faces: found, body: b, person: needsPerson(id) && !found.isEmpty ? person() : nil)
    }

    /// The effects that bend the face (they pop and pulse; the stickers and colour effects stay steady).
    static let warpIDs: Set<String> = ["bigmouth", "bigeyes", "tinyface", "squish", "pinch", "longchin", "chipmunk", "stretchy", "tinybody"]

    /// How hard a face warp is pushed at time `t`: a bouncy pop-in (overshooting a little), then a steady pulse.
    static func punch(_ t: Double) -> Double {
        let enter = 0.5
        if t < enter {
            let x = max(0, t) / enter - 1, c1 = 1.70158, c3 = c1 + 1
            return 0.35 + 0.65 * (1 + c3 * x * x * x + c1 * x * x)      // ease-out-back: 0.35 → about 1.1 → 1
        }
        return 1.04 + 0.12 * sin((t - enter) * 2 * .pi * 1.3)           // 0.92 … 1.16
    }

    // MARK: - One frame

    /// `id` on every face in `scene`. `amount` 0…1 is how far to take it; `t` (seconds) makes a few of them move.
    static func apply(_ id: String, to img: CIImage, scene: Scene, t: Double, amount: Double, memory: Memory? = nil) -> CIImage {
        let rect = img.extent
        // 30 Nov (Manan: "not deep enough and funny enough"): the face warps no longer sit still. They pop in with a
        // bounce over the first half second, then breathe with a beat, and reach further at the top of each pulse.
        let a = CGFloat(min(1, max(0, amount))) * (warpIDs.contains(id) ? CGFloat(punch(t)) : 1), tt = CGFloat(t)
        func s(_ lo: CGFloat, _ hi: CGFloat) -> CGFloat { lo + (hi - lo) * a }
        func both(_ v: CGFloat) -> CGVector { CGVector(dx: v, dy: v) }
        switch id {
        case "cartoon": return cartoon(img, a)
        case "longlegs": return longLegs(img, scene, a)
        default: break
        }
        var out = img
        // Bald on every head the engine found (turned away too); the older one-face Bald when there's no engine.
        if id == "bald", let p = scene.parts { return baldHeads(out, p, amount: a) }
        // Big and tiny head on every head the engine found (turned away too), the whole head scaled, not bulged.
        if id == "bighead" || id == "tinyhead", let p = scene.parts,
           let scaled = scaleHeads(out, p, scale: id == "bighead" ? s(1.6, 1.9) * (1 + 0.04 * sin(tt * 3)) : s(0.7, 0.55), big: id == "bighead") {
            return scaled
        }
        // 1. Colour and skin, on the faces where they were found.
        for (i, f) in scene.faces.enumerated() {
            switch id {
            case "bald": out = bald(out, f, person: scene.person, index: i, memory: memory)
            case "alien":
                let skin = skinMask(f, scene, rect: rect, forehead: 0.9, holes: true)
                let green = out.applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: 0.45])
                    .applyingFilter("CIColorMatrix", parameters: ["inputRVector": CIVector(x: 0.6, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 1.0, z: 0, w: 0),
                                                                  "inputBVector": CIVector(x: 0, y: 0, z: 0.66, w: 0)])
                out = blend(green, over: out, mask: dim(skin, s(0.6, 0.95)))
                for e in [f.eyeA, f.eyeB] {
                    let dark = out.applyingFilter("CIColorControls", parameters: [kCIInputBrightnessKey: -0.35, kCIInputContrastKey: 1.2])
                    out = blend(dark, over: out, mask: dim(spot(e, radius: f.eyeDistance * 0.34, inner: 0.5, rect: rect), 0.8))
                }
            case "zombie":
                let skin = skinMask(f, scene, rect: rect, forehead: 0.62, holes: true)
                let dead = out.applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: 0.3, kCIInputContrastKey: 1.18])
                    .applyingFilter("CIColorMatrix", parameters: ["inputRVector": CIVector(x: 0.74, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 0.95, z: 0, w: 0),
                                                                  "inputBVector": CIVector(x: 0, y: 0, z: 0.72, w: 0)])
                out = blend(dead, over: out, mask: dim(skin, s(0.65, 0.97)))
                // Sunken eyes: dark, a little purple, round each eye but not on the eye itself.
                let sunk = out.applyingFilter("CIColorMatrix", parameters: ["inputRVector": CIVector(x: 0.42, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 0.3, z: 0, w: 0),
                                                                           "inputBVector": CIVector(x: 0, y: 0, z: 0.46, w: 0)])
                for e in [f.eyeA, f.eyeB] {
                    let ring = spot(e, radius: f.eyeDistance * 0.46, inner: 0.35, rect: rect)
                        .applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: skin]).cropped(to: rect)
                    out = blend(sunk, over: out, mask: dim(ring, s(0.55, 0.85)))
                }
            case "robot":
                let skin = skinMask(f, scene, rect: rect, forehead: 0.7, holes: true)
                let steel = out.applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: 0, kCIInputContrastKey: 1.35])
                    .applyingFilter("CIColorPosterize", parameters: ["inputLevels": 7])
                    .applyingFilter("CIColorMatrix", parameters: ["inputRVector": CIVector(x: 0.74, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 0.86, z: 0, w: 0),
                                                                  "inputBVector": CIVector(x: 0, y: 0, z: 1.04, w: 0)])
                out = blend(steel, over: out, mask: dim(skin, s(0.7, 1)))
                for e in [f.eyeA, f.eyeB] {
                    let pulse = 0.75 + 0.25 * sin(tt * 4)
                    out = glow(out, at: e, radius: f.eyeDistance * 0.36, colour: CIColor(red: 0.2, green: 0.95, blue: 1), strength: pulse * s(0.6, 0.95))
                }
            case "glow": out = smoothSkin(out, f, s(0.3, 0.55))
            case "beautiful":
                out = smoothSkin(out, f, s(0.25, 0.5))
                // Brighter eyes, a touch more colour on the lips.
                let eyes = polyMask([f.eyePtsA, f.eyePtsB], grow: 1.25, feather: f.eyeDistance * 0.03, rect: around(f, rect))
                out = blend(out.applyingFilter("CIExposureAdjust", parameters: [kCIInputEVKey: s(0.2, 0.42)]), over: out, mask: eyes)
                let lips = polyMask([f.lips], grow: 1.0, feather: f.eyeDistance * 0.03, rect: around(f, rect))
                out = blend(out.applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: s(1.25, 1.6)]), over: out, mask: dim(lips, 0.8))
            case "wholesome":
                out = smoothSkin(out, f, s(0.2, 0.4))
                for c in [f.cheekA, f.cheekB] {
                    let p = CGPoint(x: c.x * 0.62 + f.nose.x * 0.38, y: c.y * 0.62 + f.nose.y * 0.38)
                    out = tint(out, at: p, radius: f.width * 0.2, colour: CIColor(red: 1, green: 0.42, blue: 0.5), strength: s(0.3, 0.5))
                }
            default: break
            }
        }
        // 2. The warps.
        for f in scene.faces {
            let c = f.center
            switch id {
            case "bighead": out = bulge(out, at: f.point(c, up: f.height * 0.12), radii: CGSize(width: f.width * 1.6, height: f.height * 1.85), angle: f.roll, strength: both(s(0.55, 0.82) * (1 + 0.05 * sin(tt * 3))))
            case "tinyhead": out = bulge(out, at: f.point(c, up: f.height * 0.12), radii: CGSize(width: f.width * 1.2, height: f.height * 1.4), angle: f.roll, strength: both(-s(0.85, 1.2)))
            case "balloon":
                let puff = s(0.62, 0.86) * (1 + 0.06 * sin(tt * 2.4))
                out = bulge(out, at: f.point(c, up: f.height * 0.05), radii: CGSize(width: f.width * 1.08, height: f.height * 1.22), angle: f.roll, strength: both(puff))
            case "cone": out = cone(out, f, stretch: s(0.5, 1.0), point: s(0.6, 1.0))
            case "egg": out = cone(out, f, stretch: s(0.35, 0.7), point: 0.22)
            case "alien":
                out = bulge(out, at: f.point(f.brow, up: f.height * 0.35), radii: CGSize(width: f.width * 0.95, height: f.height * 0.95), angle: f.roll, strength: both(s(0.3, 0.5)))
                out = bulge(out, at: f.point(f.mouth, up: -f.height * 0.1), radii: CGSize(width: f.width * 0.6, height: f.height * 0.55), angle: f.roll, strength: CGVector(dx: -s(0.5, 0.9), dy: 0))
                for e in [f.eyeA, f.eyeB] {
                    out = bulge(out, at: e, radii: CGSize(width: f.eyeDistance * 0.46, height: f.eyeDistance * 0.38), angle: f.roll, strength: both(s(0.4, 0.6)))
                }
            case "bigmouth":
                out = bulge(out, at: f.mouth, radii: CGSize(width: f.mouthWidth * 1.5, height: f.mouthWidth * 1.15), angle: f.roll, strength: both(s(0.62, 0.86)))
            case "bigeyes":
                // 29 Nov reel: the old bulge pulled the pupil out over the whole eye (a black disc). The eye is now
                // scaled evenly — lids, white and iris together — so it reads as a big eye, not a dark hole.
                for e in [f.eyeA, f.eyeB] {
                    out = magnify(out, at: e, radius: f.eyeDistance * 0.62, scale: s(1.9, 2.3), inner: 0.62)   // 30 Nov: the whole eye (and glasses) grows, not just its centre
                }
            case "tinyface": out = bulge(out, at: c, radii: CGSize(width: f.width * 0.7, height: f.height * 0.8), angle: f.roll, strength: both(-s(0.9, 1.2)))
            case "squish":
                out = bulge(out, at: c, radii: CGSize(width: f.width * 1.1, height: f.height * 1.2), angle: f.roll, strength: CGVector(dx: s(0.45, 0.7), dy: -s(0.8, 1.15)))
            case "pinch":
                out = bulge(out, at: f.point(f.brow, up: f.height * 0.1), radii: CGSize(width: f.width * 0.85, height: f.height * 0.7), angle: f.roll, strength: CGVector(dx: -s(0.5, 1.0), dy: 0))
                out = bulge(out, at: f.point(f.mouth, up: -f.height * 0.05), radii: CGSize(width: f.width * 0.8, height: f.height * 0.6), angle: f.roll, strength: CGVector(dx: s(0.3, 0.5), dy: 0))
            case "longchin":
                out = bulge(out, at: f.point(f.mouth, up: -f.height * 0.2), radii: CGSize(width: f.width * 0.5, height: f.height * 0.7), angle: f.roll, strength: CGVector(dx: -0.15, dy: s(0.65, 0.88)))
            case "chipmunk":
                for ch in [f.cheekA, f.cheekB] {
                    let p = f.point(CGPoint(x: f.mouth.x + (ch.x - f.mouth.x) * 0.62, y: f.mouth.y + (ch.y - f.mouth.y) * 0.62), up: f.height * 0.05)
                    out = bulge(out, at: p, radii: CGSize(width: f.width * 0.4, height: f.width * 0.4), angle: f.roll, strength: both(s(0.62, 0.86)))
                }
            case "stretchy":
                out = bulge(out, at: c, radii: CGSize(width: f.width * 1.0, height: f.height * 1.35), angle: f.roll, strength: CGVector(dx: -0.35, dy: s(0.62, 0.82) + 0.06 * sin(tt * 3)))
            case "wobbly":
                let twirled = out.applyingFilter("CITwirlDistortion", parameters: [kCIInputCenterKey: CIVector(cgPoint: c), kCIInputRadiusKey: f.width * 0.95,
                                                                                    kCIInputAngleKey: (0.35 + 0.7 * a) * sin(tt * 5)])
                out = twirled.cropped(to: rect)
            case "tinybody":
                // The head swells; what's under it (found from the face: about a head and a half below the chin) is drawn in.
                out = bulge(out, at: f.point(f.chin, up: -f.height * 1.75), radii: CGSize(width: f.width * 1.7, height: f.height * 1.75), angle: f.roll,
                            strength: CGVector(dx: -s(0.55, 1.1), dy: -s(0.2, 0.45)))
                out = bulge(out, at: f.point(c, up: f.height * 0.15), radii: CGSize(width: f.width * 1.2, height: f.height * 1.4), angle: f.roll, strength: both(s(0.4, 0.64)))
            case "beautiful": for e in [f.eyeA, f.eyeB] { out = bulge(out, at: e, radii: CGSize(width: f.eyeDistance * 0.44, height: f.eyeDistance * 0.44), angle: f.roll, strength: both(s(0.08, 0.2))) }
            case "wholesome": for e in [f.eyeA, f.eyeB] { out = bulge(out, at: e, radii: CGSize(width: f.eyeDistance * 0.44, height: f.eyeDistance * 0.44), angle: f.roll, strength: both(s(0.1, 0.24))) }
            default: break
            }
        }
        // 3. The whole picture's mood, under the stickers.
        switch id {
        // The soft looks glow on the faces only, never as a haze over the whole picture (round 16's pictures).
        case "glow", "beautiful", "wholesome":
            let k: CGFloat = id == "glow" ? s(0.35, 0.7) : id == "beautiful" ? s(0.15, 0.3) : s(0.2, 0.4)
            let bloom = out.applyingFilter("CIBloom", parameters: [kCIInputRadiusKey: min(rect.width, rect.height) * 0.012, kCIInputIntensityKey: k]).cropped(to: rect)
            for f in scene.faces { out = blend(bloom, over: out, mask: faceMask(f, rect: around(f, rect), forehead: 0.6, feather: 0.08)) }
            if id != "glow" { out = out.applyingFilter("CIColorMatrix", parameters: warm(id == "beautiful" ? s(0.2, 0.4) : s(0.3, 0.6))) }
        case "sunny":
            out = out.applyingFilter("CIColorMatrix", parameters: warm(s(0.9, 1.6)))
                .applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: s(1.12, 1.3), kCIInputBrightnessKey: 0.02, kCIInputContrastKey: 1.05])
            let corner = CGPoint(x: rect.maxX - rect.width * 0.12, y: rect.maxY - rect.width * 0.12)
            out = glow(out, at: corner, radius: max(rect.width, rect.height) * 0.75, colour: CIColor(red: 1, green: 0.78, blue: 0.35), strength: s(0.5, 0.8))
            if let sun = FaceStickers.place("sun", at: corner, width: rect.width * 0.42, up: CGVector(dx: 0, dy: 1), turn: tt * 0.35) { out = sun.composited(over: out) }
        case "tacky":
            out = out.applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: s(1.4, 1.9), kCIInputContrastKey: s(1.08, 1.2)])
            out = glow(out, at: CGPoint(x: rect.minX, y: rect.maxY), radius: max(rect.width, rect.height) * 0.7, colour: CIColor(red: 1, green: 0.25, blue: 0.7), strength: s(0.3, 0.55))
            out = glow(out, at: CGPoint(x: rect.maxX, y: rect.minY), radius: max(rect.width, rect.height) * 0.7, colour: CIColor(red: 1, green: 0.8, blue: 0.2), strength: s(0.3, 0.55))
        default: break
        }
        // 3b. Make the face pop under its sticker (30 Nov): a touch more colour and light on the face, and a warm glow
        // round a halo, so the effect is the first thing you see.
        let popped = ["sunglasses", "heartglasses", "crown", "partyhat", "dog", "bunny", "halo"]
        if popped.contains(id), !scene.faces.isEmpty {
            // Only round the face: the room and the corners of the picture stay exactly as filmed.
            let vivid = out.applyingFilter("CIVibrance", parameters: ["inputAmount": 0.35 * a + 0.15]).cropped(to: rect)
            for f in scene.faces {
                let r = max(f.width, f.height)
                if let m = CIFilter(name: "CIRadialGradient", parameters: ["inputCenter": CIVector(cgPoint: f.center), "inputRadius0": r * 0.55, "inputRadius1": r * 0.95,
                                                                           "inputColor0": CIColor.white, "inputColor1": CIColor.black])?.outputImage {
                    out = vivid.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: out, kCIInputMaskImageKey: m]).cropped(to: rect)
                }
            }
            for f in scene.faces {
                out = glow(out, at: f.center, radius: max(f.width, f.height) * 0.9, colour: CIColor(red: 1, green: 0.95, blue: 0.85), strength: 0.12)
                if id == "halo" {
                    out = glow(out, at: f.point(f.brow, up: f.height * 1.0), radius: f.width * 1.1,
                               colour: CIColor(red: 1, green: 0.85, blue: 0.4), strength: 0.45 + 0.15 * sin(tt * 2.2))
                }
            }
        }
        // 4. The stickers.
        for (i, f) in scene.faces.enumerated() {
            for layer in stickers(id, f, t: tt, index: i) { out = layer.composited(over: out) }
        }
        return out.cropped(to: rect)
    }

    // MARK: - Stickers

    /// The drawn things `id` puts on one face, bottom layer first.
    static func stickers(_ id: String, _ f: Face, t: CGFloat, index: Int = 0) -> [CIImage] {
        // 30 Nov (Manan: "hardly noticeable… needs to stand out"): every sticker sits on a soft shadow, so it reads
        // as a thing on the head, not a flat cut-out, and stands clear of busy backgrounds.
        func put(_ sprite: String, _ p: CGPoint, _ width: CGFloat, turn: CGFloat = 0, alpha: CGFloat = 1) -> CIImage? {
            guard let art = FaceStickers.place(sprite, at: p, width: width, up: f.up, turn: turn, alpha: alpha) else { return nil }
            let blur = Double(max(1.5, width * 0.02))
            let shadow = art.applyingFilter("CIColorMatrix", parameters: [
                "inputRVector": CIVector(x: 0, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 0, z: 0, w: 0),
                "inputBVector": CIVector(x: 0, y: 0, z: 0, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 0.42 * alpha)])
                .applyingGaussianBlur(sigma: blur)
                .transformed(by: CGAffineTransform(translationX: -f.up.dx * width * 0.012, y: -f.up.dy * width * 0.012))   // a tight drop: a long one spilled onto the mouth
            return art.composited(over: shadow)
        }
        // A gentle beat (0…1) so the stickers feel alive, not pasted.
        let beat = 0.5 + 0.5 * sin(t * 4.2)
        let eyes = CGPoint(x: (f.eyeA.x + f.eyeB.x) / 2, y: (f.eyeA.y + f.eyeB.y) / 2)
        let glassesWidth = f.eyeDistance * 600 / 310          // the lens centres sit on the eyes
        let underNose = CGPoint(x: f.nose.x * 0.55 + f.mouth.x * 0.45, y: f.nose.y * 0.55 + f.mouth.y * 0.45)
        let noseTip = f.point(f.nose, up: f.height * 0.05)
        var out: [CIImage?] = []
        switch id {
        case "sunglasses": out = [put("shades", eyes, glassesWidth * 1.12)]
        case "heartglasses":
            // The hearts beat: a little bigger on every beat.
            out = [put("heartglasses", eyes, glassesWidth * (1.22 + 0.08 * beat))]
            for k in 0..<4 {   // and small hearts float up off them
                let phase = (t * 0.5 + CGFloat(k) / 4).truncatingRemainder(dividingBy: 1)
                let p = f.point(eyes, up: f.height * (0.25 + 1.1 * phase), across: f.width * (k % 2 == 0 ? 0.55 : -0.55) * (0.8 + 0.3 * phase))
                out.append(put("heart", p, f.width * 0.16, turn: 0.25 * sin(t * 2 + CGFloat(k)), alpha: min(1, 4 * phase) * (1 - phase)))
            }
        case "crown":
            out = [put("crown", f.point(f.brow, up: f.height * 0.6), f.width * 1.22)]   // sits on the hair, no gap
            for k in 0..<3 {   // glints that come and go on the jewels
                let tw = max(0, sin(t * 3.1 + CGFloat(k) * 2.1))
                let p = f.point(f.brow, up: f.height * (0.82 + 0.1 * CGFloat(k % 2)), across: f.width * (CGFloat(k) - 1) * 0.36)
                out.append(put("sparkle", p, f.width * (0.08 + 0.12 * tw), turn: t, alpha: tw))
            }
        case "moustache": out = [put("moustache", underNose, max(f.mouthWidth * 2.3, f.width * 0.62))]
        case "dog":
            out = [put("dogears", f.point(f.brow, up: f.height * 0.56), f.width * 1.8, turn: 0.04 * sin(t * 3)),
                   put("tongue", f.point(f.mouth, up: -f.mouthWidth * (0.12 + 0.08 * beat)), f.mouthWidth * 0.75, turn: 0.14 * sin(t * 6)),
                   put("dognose", noseTip, f.eyeDistance * 0.85)]
        case "bunny":
            out = [put("bunnyears", f.point(f.brow, up: f.height * 0.62), f.width * 1.4, turn: 0.07 * sin(t * 3)),
                   put("bunnyteeth", f.point(f.mouth, up: f.mouthWidth * 0.06), f.mouthWidth * 0.5),
                   put("bunnynose", noseTip, f.width * 1.15)]
        case "clown": out = [put("clownnose", noseTip, f.eyeDistance * 0.66)]
        case "halo": out = [put("halo", f.point(f.brow, up: f.height * (0.9 + 0.04 * sin(t * 2.2))), f.width * 1.25)]
        case "devil": out = [put("horns", f.point(f.brow, up: f.height * 0.42), f.width * 1.0)]
        case "partyhat":
            out = [put("partyhat", f.point(f.brow, up: f.height * 0.68, across: f.width * 0.1), f.width * 1.0, turn: -0.14 + 0.05 * sin(t * 3))]
            for k in 0..<6 {   // confetti popping off the top
                let phase = (t * 0.6 + CGFloat(k) / 6).truncatingRemainder(dividingBy: 1)
                let side = CGFloat(k) - 2.5
                let p = f.point(f.brow, up: f.height * (1.35 + 0.5 * phase - 0.6 * phase * phase), across: f.width * (0.1 + side * 0.22 * phase))
                out.append(put("sparkle", p, f.width * 0.1, turn: t * 2 + CGFloat(k), alpha: (1 - phase)))
            }
        case "flowers": out = [put("flowers", f.point(f.brow, up: f.height * 0.3), f.width * 1.3)]
        case "zombie": out = [put("scar", f.point(f.brow, up: f.height * 0.26, across: f.width * 0.14), f.width * 0.3, turn: 0.2)]
        case "robot":
            out = [put("antenna", f.point(f.brow, up: f.height * 0.72), f.width * 0.2),
                   put("bolt", f.point(f.cheekA, up: f.height * 0.12), f.width * 0.15), put("bolt", f.point(f.cheekB, up: f.height * 0.12), f.width * 0.15)]
        case "sunny": out = [put("shades", eyes, glassesWidth)]
        case "tacky":
            out = [put("crown", f.point(f.brow, up: f.height * 0.6, across: -f.width * 0.06), f.width * 0.9, turn: 0.16), put("bling", eyes, glassesWidth * 1.06)]
            // Sparkles twinkling round the head.
            for k in 0..<7 {
                let ang = CGFloat(k) * 2 * .pi / 7 + CGFloat(index), tw = 0.5 + 0.5 * sin(t * 5 + CGFloat(k) * 1.9)
                let p = f.point(f.point(f.center, up: f.height * 0.2), up: sin(ang) * f.height * 1.05, across: cos(ang) * f.width * 0.95)
                out.append(put("sparkle", p, f.width * (0.1 + 0.14 * tw), turn: t * 0.6, alpha: 0.35 + 0.65 * tw))
            }
        case "wholesome":
            out = [put("flowers", f.point(f.brow, up: f.height * 0.3), f.width * 1.3)]
            // Hearts drifting up beside the head, fading as they go.
            for k in 0..<6 {
                let phase = (t * 0.32 + CGFloat(k) / 6).truncatingRemainder(dividingBy: 1)
                let sideways: CGFloat = (k % 2 == 0 ? 1 : -1) * (0.72 + 0.12 * CGFloat(k % 3)) + 0.05 * sin(t * 2 + CGFloat(k))
                let p = f.point(f.center, up: f.height * (-0.3 + 1.7 * phase), across: f.width * sideways)
                out.append(put("heart", p, f.width * (0.12 + 0.06 * CGFloat(k % 3)), turn: 0.2 * sin(t * 1.5 + CGFloat(k)), alpha: min(1, 4 * phase) * (1 - phase)))
            }
        default: break
        }
        return out.compactMap { $0 }
    }

    // MARK: - The pieces

    /// The part of the frame a face's masks are drawn in (the face and some room round it), so a mask is small.
    static func around(_ f: Face, _ rect: CGRect) -> CGRect {
        let r = max(f.width, f.height) * 1.6
        return CGRect(x: f.center.x - r, y: f.center.y - r, width: 2 * r, height: 2 * r).intersection(rect).integral
    }

    /// Warmer light: more red, a little less blue. `k` 1 is a sunny afternoon.
    static func warm(_ k: CGFloat) -> [String: Any] {
        ["inputRVector": CIVector(x: 1 + 0.07 * k, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 1 + 0.02 * k, z: 0, w: 0),
         "inputBVector": CIVector(x: 0, y: 0, z: 1 - 0.1 * k, w: 0)]
    }

    /// A mask made `k` times as strong (0…1).
    static func dim(_ mask: CIImage, _ k: CGFloat) -> CIImage {
        mask.applyingFilter("CIColorMatrix", parameters: ["inputRVector": CIVector(x: k, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: k, z: 0, w: 0),
                                                          "inputBVector": CIVector(x: 0, y: 0, z: k, w: 0)])
    }

    /// A soft mask of some outlines (the eyes, the lips), each grown about its middle.
    static func polyMask(_ polys: [[CGPoint]], grow: CGFloat, feather: CGFloat, rect: CGRect) -> CIImage {
        let w = Int(rect.width.rounded()), h = Int(rect.height.rounded())
        guard w > 0, h > 0, let ctx = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceGray(),
                                                bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return CIImage(color: .black).cropped(to: rect) }
        ctx.setFillColor(gray: 1, alpha: 1)
        for poly in polys where poly.count >= 3 {
            let c = mid(poly)
            let pts = poly.map { CGPoint(x: c.x + ($0.x - c.x) * grow - rect.minX, y: c.y + ($0.y - c.y) * grow - rect.minY) }
            ctx.beginPath(); ctx.move(to: pts[0]); for p in pts.dropFirst() { ctx.addLine(to: p) }; ctx.closePath(); ctx.fillPath()
        }
        guard let cg = ctx.makeImage() else { return CIImage(color: .black).cropped(to: rect) }
        return CIImage(cgImage: cg).transformed(by: CGAffineTransform(translationX: rect.minX, y: rect.minY))
            .clampedToExtent().applyingGaussianBlur(sigma: Double(max(0.5, feather))).cropped(to: rect)
    }

    /// A mask drawn in the face's own directions: the origin on the brow line's middle, x across the face, y up it.
    static func faceShape(_ f: Face, rect: CGRect, feather: CGFloat, _ draw: (CGContext) -> Void) -> CIImage {
        let w = Int(rect.width.rounded()), h = Int(rect.height.rounded())
        guard w > 0, h > 0, let ctx = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceGray(),
                                                bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return CIImage(color: .black).cropped(to: rect) }
        ctx.translateBy(x: f.brow.x - rect.minX, y: f.brow.y - rect.minY)
        ctx.concatenate(CGAffineTransform(a: f.side.dx, b: f.side.dy, c: f.up.dx, d: f.up.dy, tx: 0, ty: 0))
        ctx.setFillColor(gray: 1, alpha: 1)
        draw(ctx)
        guard let cg = ctx.makeImage() else { return CIImage(color: .black).cropped(to: rect) }
        return CIImage(cgImage: cg).transformed(by: CGAffineTransform(translationX: rect.minX, y: rect.minY))
            .clampedToExtent().applyingGaussianBlur(sigma: Double(max(0.5, feather))).cropped(to: rect)
    }

    /// Light added round a point (eyes that glow, the sun in the corner).
    static func glow(_ img: CIImage, at c: CGPoint, radius: CGFloat, colour: CIColor, strength: CGFloat) -> CIImage {
        let k = max(0, min(1, strength))
        guard let g = CIFilter(name: "CIRadialGradient", parameters: [
            "inputCenter": CIVector(cgPoint: c), "inputRadius0": radius * 0.08, "inputRadius1": radius,
            "inputColor0": CIColor(red: colour.red * k, green: colour.green * k, blue: colour.blue * k), "inputColor1": CIColor(red: 0, green: 0, blue: 0),
        ])?.outputImage?.cropped(to: img.extent) else { return img }
        return g.applyingFilter("CIScreenBlendMode", parameters: [kCIInputBackgroundImageKey: img]).cropped(to: img.extent)
    }

    /// A soft wash of colour round a point (rosy cheeks).
    static func tint(_ img: CIImage, at c: CGPoint, radius: CGFloat, colour: CIColor, strength: CGFloat) -> CIImage {
        let wash = CIImage(color: colour).cropped(to: img.extent).applyingFilter("CISoftLightBlendMode", parameters: [kCIInputBackgroundImageKey: img])
        let rosy = CIImage(color: colour).cropped(to: img.extent).applyingFilter("CIBlendWithMask", parameters: [
            kCIInputBackgroundImageKey: wash, kCIInputMaskImageKey: CIImage(color: CIColor(red: 0.35, green: 0.35, blue: 0.35)).cropped(to: img.extent)])
        return blend(rosy, over: img, mask: dim(spot(c, radius: radius, inner: 0.15, rect: img.extent), strength))
    }

    /// Smoother skin on one face: the skin's fine detail softened, its shape, eyes and mouth kept.
    static func smoothSkin(_ img: CIImage, _ f: Face, _ k: CGFloat) -> CIImage {
        let skin = faceMask(f, rect: around(f, img.extent), forehead: 0.5, holes: true, feather: 0.05)
        let soft = img.clampedToExtent().applyingGaussianBlur(sigma: Double(max(1, f.width * 0.015))).cropped(to: img.extent)
        return blend(soft, over: img, mask: dim(skin, k))
    }

    /// The whole picture as a cartoon: flat colours with inked lines.
    static func cartoon(_ img: CIImage, _ a: CGFloat) -> CIImage {
        // 29 Nov reel: posterizing the raw colours broke skin into red and yellow blotches, and the line overlay
        // turned shade into black patches. Now: colours smoothed edge-aware first (a face stays one tone), a gentle
        // posterize on light only, and thin dark outlines from strong edges alone.
        let rect = img.extent, short = min(rect.width, rect.height)
        // Edge-keeping smoothing: a median (keeps edges, drops texture) at a reduced size, so it reaches wide enough.
        let k = min(1, 360 / short)
        var flat = img.transformed(by: CGAffineTransform(scaleX: k, y: k))
        for _ in 0..<4 { flat = flat.applyingFilter("CIMedianFilter") }
        flat = flat.transformed(by: CGAffineTransform(scaleX: 1 / k, y: 1 / k)).cropped(to: rect)
        flat = flat.cropped(to: rect)
            .applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: 1.15 + 0.25 * a, kCIInputContrastKey: 1.04])
        // Light in bands (not hue), so skin keeps its colour: blend a posterized copy at a soft strength.
        let bands = flat.applyingFilter("CIColorPosterize", parameters: ["inputLevels": 12 - 3 * a])
        flat = bands.applyingFilter("CIDissolveTransition", parameters: [kCIInputTargetImageKey: flat, kCIInputTimeKey: 0.45]).cropped(to: rect)
        // Outlines: edges of a softened copy, only the strong ones, as thin dark lines multiplied on.
        let edges = img.clampedToExtent().applyingGaussianBlur(sigma: Double(short * 0.0025)).cropped(to: rect)
            .applyingFilter("CIEdges", parameters: [kCIInputIntensityKey: 7.0 + 4.0 * a])
            .applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: 0, kCIInputContrastKey: 1])
            .applyingFilter("CIColorMatrix", parameters: [
                "inputRVector": CIVector(x: 1, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 1, y: 0, z: 0, w: 0),
                "inputBVector": CIVector(x: 1, y: 0, z: 0, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 1),
                "inputBiasVector": CIVector(x: -0.15, y: -0.15, z: -0.15, w: 0)])
            .applyingFilter("CIColorClamp").applyingFilter("CIColorInvert").cropped(to: rect)
        return edges.applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: flat]).cropped(to: rect)
    }

    /// Legs made longer: from the ankles (or the bottom of the picture) up to the hips drawn taller, the body above
    /// moved up by as much — never further than the room above the head.
    static func longLegs(_ img: CIImage, _ scene: Scene, _ a: CGFloat) -> CIImage {
        guard let b = scene.body else { return img }
        let rect = img.extent
        let floor = max(rect.minY, b.ankles?.y ?? rect.minY), legs = b.hips.y - floor
        guard legs > rect.height * 0.08 else { return img }
        let headTop = scene.faces.first.map { $0.point($0.brow, up: $0.height * 0.8).y } ?? (b.neck.y + (b.neck.y - b.hips.y) * 0.6)
        let room = max(0, rect.maxY - headTop - rect.height * 0.01)
        let k = min(1.2 + 0.3 * a, 1 + room / legs)
        guard k > 1.02 else { return img }
        return band(img, line: CGPoint(x: rect.midX, y: floor), dir: CGVector(dx: 0, dy: 1), length: legs, k: k)
    }

    /// A bald head: the hair that stands out round the head is filled in from what's behind the person, then the
    /// forehead's own skin is drawn up over the crown (real skin, with its own light), rounded off with a little shade.
    static func bald(_ img: CIImage, _ f: Face, person: CIImage?, index: Int, memory: Memory?) -> CIImage {
        let rect = img.extent, local = around(f, rect)
        // The head's own shape (brow line at y = 0): an oval from the temples up over the crown.
        let rx = f.width * 0.6, cy = f.height * 0.1, ry = f.height * 0.74
        var out = img
        if let person {
            // What's behind the person, spread in over the hair that stands out beyond the head.
            let behind = img.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: CIImage.empty(), kCIInputMaskImageKey: person.applyingFilter("CIColorInvert")])
                .cropped(to: rect)
            let spread = behind.applyingGaussianBlur(sigma: Double(f.width * 0.22)).cropped(to: rect).unpremultiplyingAlpha().settingAlphaOne(in: rect)
            let hair = faceShape(f, rect: local, feather: f.width * 0.03) { ctx in
                ctx.clip(to: CGRect(x: -f.width * 2, y: -f.height * 0.25, width: f.width * 4, height: f.height * 3.5))
                ctx.addEllipse(in: CGRect(x: -f.width * 1.0, y: cy - f.height * 1.25, width: f.width * 2.0, height: f.height * 2.5))
                ctx.addEllipse(in: CGRect(x: -rx, y: cy - ry, width: 2 * rx, height: 2 * ry))
                ctx.fillPath(using: .evenOdd)
            }
            let hairOnPerson = hair.applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: person]).cropped(to: rect)
            out = blend(spread, over: out, mask: hairOnPerson)
        }
        // The strip of forehead just above the brows, drawn up to the top of the head.
        // The strip's middle is widened across first, so the crown is drawn from the clear skin between the temples and
        // the hair at the strip's ends isn't dragged up the sides of the head in dark streaks.
        let strip = f.height * 0.2, from = f.height * 0.05
        let base = f.point(f.brow, up: from)
        let sx = f.up.dy, sy = -f.up.dx, wide: CGFloat = 1.55 - 1
        var across = CGAffineTransform(a: 1 + wide * sx * sx, b: wide * sx * sy, c: wide * sx * sy, d: 1 + wide * sy * sy, tx: 0, ty: 0)
        let moved = base.applying(across)
        across.tx = base.x - moved.x; across.ty = base.y - moved.y
        let widened = out.clampedToExtent().transformed(by: across).cropped(to: rect)
        let skin = drawnUp(widened, from: base, up: f.up, height: strip, halfWidth: rx * 1.1, stretch: (cy + ry - from) / strip - 1)
        // Rounder: a touch darker toward the rim, a soft highlight on the crown.
        var dome = skin
        if let rim = CIFilter(name: "CIRadialGradient", parameters: ["inputCenter": CIVector(cgPoint: f.point(f.brow, up: cy + ry * 0.2)), "inputRadius0": rx * 0.5, "inputRadius1": ry * 1.05,
                                                                    "inputColor0": CIColor(red: 1, green: 1, blue: 1), "inputColor1": CIColor(red: 0.8, green: 0.78, blue: 0.78)])?.outputImage?.cropped(to: rect) {
            dome = rim.applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: dome]).cropped(to: rect)
        }
        dome = glow(dome, at: f.point(f.brow, up: cy + ry * 0.5, across: -rx * 0.25), radius: rx * 0.7, colour: CIColor(red: 1, green: 0.98, blue: 0.95), strength: 0.16)
        let cap = faceShape(f, rect: local, feather: f.width * 0.014) { ctx in
            ctx.clip(to: CGRect(x: -f.width * 2, y: from + strip * 0.5, width: f.width * 4, height: f.height * 3))
            ctx.fillEllipse(in: CGRect(x: -rx, y: cy - ry, width: 2 * rx, height: 2 * ry))
        }
        // The cap's lower edge fades in up the temples, so the hair left at the sides runs into the crown instead of
        // meeting it in a flat shelf (over the forehead it's the same skin either way).
        var mask = cap
        if let fade = CIFilter(name: "CILinearGradient", parameters: [
            "inputPoint0": CIVector(cgPoint: f.point(f.brow, up: from + strip * 0.5)), "inputPoint1": CIVector(cgPoint: f.point(f.brow, up: f.height * 0.42)),
            "inputColor0": CIColor(red: 0, green: 0, blue: 0), "inputColor1": CIColor(red: 1, green: 1, blue: 1)])?.outputImage?.cropped(to: rect) {
            mask = fade.applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: cap]).cropped(to: rect)
        }
        return blend(dome, over: out, mask: mask)
    }
}

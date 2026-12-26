import CoreImage
import UIKit

extension PhotoMotion {
    /// Draws every frame of a photo video from its plan. Each photo is two depth planes (subject in front of a filled
    /// background) that the camera moves past at different rates (parallax); the far plane softens as the camera pushes
    /// in; a style's light and particles sit at their own depth; the grade is laid on last; and one photo melts, pushes
    /// or slides into the next. Pure for a given time, so the preview and the saved file match.
    final class Scene: @unchecked Sendable {
        let plan: Plan
        let size: CGSize
        let rect: CGRect
        let st: PhotoStyle
        let dot: CIImage          // a soft dot, and a softer pre-blurred one for far bokeh — blurred once, never per frame
        let blurredDot: CIImage
        let particles: [Particle]
        init(plan: Plan) {
            self.plan = plan; size = plan.size; rect = CGRect(origin: .zero, size: plan.size); st = plan.style
            dot = Scene.softDot(blur: 0)
            blurredDot = Scene.softDot(blur: 10)
            particles = st.particle == .none ? [] : Scene.makeParticles(st.particle, size: plan.size, seconds: plan.total)
        }

        func frame(t: Double) -> CIImage {
            let clips = plan.clips
            guard !clips.isEmpty else { return CIImage(color: .black).cropped(to: rect) }
            let i = clips.lastIndex { $0.start <= t + 0.0005 } ?? 0
            var img = renderClip(clips[i], t: t)
            // Into the next photo.
            if i + 1 < clips.count {
                let n = clips[i + 1]
                if t >= n.start - 0.0005, t < n.start + n.overlap {
                    let p = (t - n.start) / max(0.01, n.overlap)      // 0…1 across the overlap (starts at -? ) -> actually n.start..n.start+overlap
                    img = transition(st.transition, from: renderClip(clips[i], t: t), to: renderClip(n, t: t), p: min(1, max(0, p)))
                }
            }
            // Particles over the whole video, nudged by the current camera so they feel in the scene.
            let cam = camera(clips[i].move, u: localU(clips[i], t), focus: clips[i].photo.focus, punch: st.beatPunch, beats: plan.beats, start: clips[i].start, hold: clips[i].hold)
            img = drawParticles(over: img, t: t, camDx: cam.dx, camDy: cam.dy)
            img = grade(img, t: t)
            return img.cropped(to: rect)
        }

        func localU(_ c: Clip, _ t: Double) -> Double { min(1, max(0, (t - c.start) / max(0.1, c.hold))) }

        /// One photo at reel time `t`: the far plane and the near plane, moved apart by the camera (parallax).
        func renderClip(_ c: Clip, t: Double) -> CIImage {
            let p = c.photo, u = localU(c, t)
            let cam = camera(c.move, u: u, focus: p.focus, punch: st.beatPunch, beats: plan.beats, start: c.start, hold: c.hold)
            let fill = max(size.width / p.size.width, size.height / p.size.height)
            // Far plane: the background, lagging the camera (0.6×) and softening as we push in.
            let farShift = PhotoDepth.parallaxShift(depth: 0.1, cam: CGPoint(x: cam.dx, y: cam.dy), k: st.parallax)
            // Living: a slow breathing drift so sky/water feel alive, strongest where the style asks.
            let live = st.living * 0.01
            let breath = CGPoint(x: sin(t * 0.5) * live, y: cos(t * 0.37) * live * 0.6)
            var far = placed(p.background, fill: fill * cam.zoom * 1.02, dx: farShift.x + breath.x, dy: farShift.y + breath.y)
            if st.rackFocus > 0 {
                let sigma = Double(min(size.width, size.height)) * 0.02 * st.rackFocus * (cam.zoom - 1) / 0.14
                if sigma > 0.4 { far = far.clampedToExtent().applyingGaussianBlur(sigma: sigma).cropped(to: rect) }
            }
            // Near plane: the subject, leading the camera (1 + parallax) so it pops off the background.
            guard let subject = p.subject else {
                // No clear subject (scenery): the whole scene is displaced by its depth, so near things (people, trees,
                // the foreground) shift more than the far hills — a true 2.5-D parallax, not a flat pan.
                let base = placed(p.image, fill: fill * cam.zoom, dx: cam.dx * 0.6, dy: cam.dy * 0.6)
                let mag = st.parallax * Double(size.width)
                guard abs(cam.dx) + abs(cam.dy) > 1e-4, mag > 0.5 else { return base }
                let len = max(1e-4, (cam.dx * cam.dx + cam.dy * cam.dy).squareRoot())
                let ax = cam.dx / len, ay = -cam.dy / len     // Core Image y is up
                let depth = placed(p.depthImage, fill: fill * cam.zoom, dx: cam.dx * 0.6, dy: cam.dy * 0.6)
                // Encode cam direction × depth into the displacement map (R→x shift, G→y shift).
                let map = depth.applyingFilter("CIColorMatrix", parameters: [
                    "inputRVector": CIVector(x: ax, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: ay, y: 0, z: 0, w: 0),
                    "inputBVector": CIVector(x: 0, y: 0, z: 0, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 1),
                    "inputBiasVector": CIVector(x: 0.5, y: 0.5, z: 0.5, w: 0)])
                return base.applyingFilter("CIDisplacementDistortion", parameters: [
                    "inputDisplacementImage": map, kCIInputScaleKey: mag * len]).cropped(to: rect)
            }
            let nearShift = PhotoDepth.parallaxShift(depth: 1, cam: CGPoint(x: cam.dx, y: cam.dy), k: st.parallax)
            let near = placed(p.image, fill: fill * cam.zoom, dx: nearShift.x, dy: nearShift.y)
            let mask = placed(subject, fill: fill * cam.zoom, dx: nearShift.x, dy: nearShift.y)
            return near.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: far, kCIInputMaskImageKey: mask]).cropped(to: rect)
        }

        /// Scale a layer to fill the frame and shift it by `dx`,`dy` parts of the frame (its centre stays centred).
        func placed(_ img: CIImage, fill: CGFloat, dx: Double, dy: Double) -> CIImage {
            let e = img.extent
            let t = CGAffineTransform(translationX: -e.midX, y: -e.midY).concatenating(CGAffineTransform(scaleX: fill, y: fill))
                .concatenating(CGAffineTransform(translationX: size.width / 2 + CGFloat(dx) * size.width, y: size.height / 2 - CGFloat(dy) * size.height))
            return img.transformed(by: t).cropped(to: rect)
        }

        // MARK: transition

        func transition(_ tr: PhotoTransition, from a: CIImage, to b: CIImage, p raw: Double) -> CIImage {
            let p = min(1, max(0, raw)), e = p * p * (3 - 2 * p)
            switch tr {
            case .depthDissolve:
                return b.applyingFilter("CIDissolveTransition", parameters: [kCIInputTargetImageKey: b, kCIInputImageKey: a, kCIInputTimeKey: e]).cropped(to: rect)
            case .bloom:
                let mixd = b.applyingFilter("CIDissolveTransition", parameters: [kCIInputTargetImageKey: b, kCIInputImageKey: a, kCIInputTimeKey: e]).cropped(to: rect)
                let k = 0.55 * sin(.pi * p)
                let warm = CIImage(color: CIColor(red: 1 * k, green: 0.92 * k, blue: 0.78 * k)).cropped(to: rect)
                return warm.applyingFilter("CIScreenBlendMode", parameters: [kCIInputBackgroundImageKey: mixd]).cropped(to: rect)
            case .dollyThrough:
                // The first pushes in and fades; the second comes out of a slight zoom.
                let az = 1 + 0.25 * e, bz = 1.25 - 0.25 * e
                let aa = zoomed(a, az).applyingFilter("CIColorMatrix", parameters: ["inputAVector": CIVector(x: 0, y: 0, z: 0, w: 1 - e)])
                let bb = zoomed(b, bz)
                return aa.composited(over: bb).cropped(to: rect)
            case .parallaxSlide:
                let out = a.transformed(by: CGAffineTransform(translationX: -e * size.width, y: 0))
                let inn = b.transformed(by: CGAffineTransform(translationX: (1 - e) * size.width, y: 0))
                return inn.composited(over: out).cropped(to: rect)
            }
        }
        func zoomed(_ img: CIImage, _ z: CGFloat) -> CIImage {
            img.transformed(by: CGAffineTransform(translationX: -size.width / 2, y: -size.height / 2).concatenating(CGAffineTransform(scaleX: z, y: z))
                .concatenating(CGAffineTransform(translationX: size.width / 2, y: size.height / 2))).cropped(to: rect)
        }

        // MARK: light + grade

        func grade(_ img: CIImage, t: Double) -> CIImage {
            var out = img.applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: max(1, st.saturation), kCIInputContrastKey: max(1, st.contrast)])
            if st.vibrance > 0 { out = out.applyingFilter("CIVibrance", parameters: ["inputAmount": st.vibrance]) }
            if st.warmth != 0 { let k = st.warmth / 1000 * 0.05
                out = out.applyingFilter("CIColorMatrix", parameters: ["inputRVector": CIVector(x: 1 + k, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 1 + k * 0.25, z: 0, w: 0), "inputBVector": CIVector(x: 0, y: 0, z: 1 - k, w: 0)]) }
            // Light sweep / god-rays / flare, on top of the picture.
            out = light(over: out, t: t)
            if st.bloom > 0 { out = out.applyingFilter("CIBloom", parameters: [kCIInputRadiusKey: Double(min(size.width, size.height)) * 0.03, kCIInputIntensityKey: st.bloom * 0.7]).cropped(to: rect) }
            if st.halation > 0 {
                // Warm glow bleeding from the brightest parts (film halation).
                let bright = out.applyingFilter("CIColorClamp", parameters: ["inputMinComponents": CIVector(x: 0.72, y: 0.72, z: 0.72, w: 0)])
                    .applyingFilter("CIColorMatrix", parameters: ["inputGVector": CIVector(x: 0, y: 0.6, z: 0, w: 0), "inputBVector": CIVector(x: 0, y: 0, z: 0.35, w: 0)])
                    .clampedToExtent().applyingGaussianBlur(sigma: Double(min(size.width, size.height)) * 0.02).cropped(to: rect)
                out = bright.applyingFilter("CIColorMatrix", parameters: ["inputAVector": CIVector(x: 0, y: 0, z: 0, w: st.halation)]).applyingFilter("CIScreenBlendMode", parameters: [kCIInputBackgroundImageKey: out]).cropped(to: rect)
            }
            if st.grain > 0, let noise = CIFilter(name: "CIRandomGenerator")?.outputImage {
                let shift = CGFloat((t * 911).truncatingRemainder(dividingBy: 512))
                let g = noise.transformed(by: CGAffineTransform(translationX: shift, y: shift * 0.7)).cropped(to: rect)
                    .applyingFilter("CIColorMatrix", parameters: ["inputRVector": CIVector(x: st.grain, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: st.grain, y: 0, z: 0, w: 0), "inputBVector": CIVector(x: st.grain, y: 0, z: 0, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 0), "inputBiasVector": CIVector(x: -st.grain / 2, y: -st.grain / 2, z: -st.grain / 2, w: 1)])
                out = g.applyingFilter("CIAdditionCompositing", parameters: [kCIInputBackgroundImageKey: out])
            }
            if st.vignette > 0 { out = out.applyingFilter("CIVignette", parameters: [kCIInputIntensityKey: st.vignette * 0.9, kCIInputRadiusKey: 1.4]) }
            return out.cropped(to: rect)
        }

        func light(over img: CIImage, t: Double) -> CIImage {
            let W = size.width, H = size.height, long = max(W, H)
            func gradient(_ c: CGPoint, _ r: CGFloat, _ col: (Double, Double, Double), _ k: Double) -> CIImage? {
                CIFilter(name: "CIRadialGradient", parameters: ["inputCenter": CIVector(x: c.x, y: c.y), "inputRadius0": 0, "inputRadius1": r,
                    "inputColor0": CIColor(red: col.0 * k, green: col.1 * k, blue: col.2 * k), "inputColor1": CIColor(red: 0, green: 0, blue: 0)])?.outputImage?.cropped(to: rect)
            }
            func screen(_ top: CIImage?) -> CIImage { top.map { $0.applyingFilter("CIScreenBlendMode", parameters: [kCIInputBackgroundImageKey: img]) } ?? img }
            switch st.light {
            case .none: return img
            case .godRay:
                let x = W * (0.1 + 0.8 * (0.5 + 0.5 * sin(t * 0.3)))
                let streak = gradient(CGPoint(x: x, y: H * 0.95), H, (1, 0.8, 0.5), 0.7)?
                    .transformed(by: CGAffineTransform(translationX: -x, y: -H * 0.95).concatenating(CGAffineTransform(scaleX: 0.3, y: 1.3)).concatenating(CGAffineTransform(translationX: x, y: H * 0.95)))
                return screen(gradient(CGPoint(x: W * 0.15, y: H * 0.9), long * 0.8, (1, 0.72, 0.35), 0.5)?.cropped(to: rect)).applyingFilter("CIScreenBlendMode", parameters: [kCIInputBackgroundImageKey: screen(streak?.cropped(to: rect))])
            case .sweep:
                return screen(gradient(CGPoint(x: W * (0.5 + 0.4 * sin(t * 0.4)), y: H * 0.4), long * 0.6, (1, 0.9, 0.7), 0.4)?.cropped(to: rect))
            case .flare:
                let b = plan.beats.last { $0 <= t + 0.0005 } ?? -9
                let on = t - b < 0.4 ? exp(-(t - b) * 6) : 0.0
                let x = W * (0.2 + 0.6 * (0.5 + 0.5 * sin(t * 0.5)))
                return screen(gradient(CGPoint(x: x, y: H * 0.35), short() * 0.3, (1, 0.95, 0.85), 0.5 + on)?.cropped(to: rect))
            case .twinkle:
                let pulse = 0.12 * (0.5 + 0.5 * sin(t * 1.4))
                return screen(gradient(CGPoint(x: W * 0.5, y: H * 0.45), long * 0.7, (0.9, 0.95, 1), pulse)?.cropped(to: rect))
            }
        }
        func short() -> CGFloat { min(size.width, size.height) }

        // MARK: particles with depth

        struct Particle { var x: Double; var y: Double; var depth: Double; var r: Double; var speed: Double; var drift: Double; var spin: Double; var hue: (Double, Double, Double); var phase: Double }

        static func makeParticles(_ kind: PhotoParticle, size: CGSize, seconds: Double) -> [Particle] {
            var rng = SeededRandom(seed: 42)
            let n = kind == .bokeh ? 14 : kind == .confetti ? 28 : 34
            return (0..<n).map { _ in
                let d = rng.next(0, 1)
                let hue: (Double, Double, Double)
                switch kind {
                case .confetti: hue = [(1.0, 0.3, 0.3), (0.3, 0.7, 1.0), (1.0, 0.85, 0.2), (0.4, 0.9, 0.5), (0.8, 0.4, 1.0)][Int(rng.next(0, 4.99))]
                case .embers: hue = (1.0, 0.5 + 0.3 * rng.next(0, 1), 0.2)
                case .petals: hue = (1.0, 0.6 + 0.2 * rng.next(0, 1), 0.75)
                case .fireflies: hue = (0.8, 1.0, 0.5)
                case .snow: hue = (1, 1, 1)
                case .bokeh: hue = (1, 0.95, 0.85)
                default: hue = (1, 0.95, 0.85)
                }
                return Particle(x: rng.next(-0.1, 1.1), y: rng.next(-0.1, 1.1), depth: d, r: (kind == .bokeh ? 0.05 : kind == .dust ? 0.004 : 0.012) * (0.4 + d),
                                speed: rng.next(0.5, 1.5), drift: rng.next(-1, 1), spin: rng.next(-3, 3), hue: hue, phase: rng.next(0, 6.28))
            }
        }

        static func softDot(blur: Double) -> CIImage {
            let g = CIFilter(name: "CIRadialGradient", parameters: ["inputCenter": CIVector(x: 32, y: 32), "inputRadius0": blur > 0 ? 6 : 0, "inputRadius1": 32,
                "inputColor0": CIColor(red: 1, green: 1, blue: 1, alpha: 1), "inputColor1": CIColor(red: 1, green: 1, blue: 1, alpha: 0)])!.outputImage!.cropped(to: CGRect(x: 0, y: 0, width: 64, height: 64))
            return blur > 0 ? g.clampedToExtent().applyingGaussianBlur(sigma: blur).cropped(to: CGRect(x: 0, y: 0, width: 64, height: 64)) : g
        }

        /// All the particles drawn onto one clear layer (cheap source-overs, the blur baked into the sprite once) and
        /// screen-blended over the picture in a single pass — fast enough for a long video and the live preview.
        func drawParticles(over img: CIImage, t: Double, camDx: Double, camDy: Double) -> CIImage {
            guard !particles.isEmpty else { return img }
            let W = size.width, H = size.height
            let fall = st.particle == .snow || st.particle == .confetti || st.particle == .petals
            let rise = st.particle == .embers
            let soft = st.particle == .bokeh
            var layer = CIImage.empty()
            for p in particles {
                var py = p.y
                let v = (p.speed * (0.3 + p.depth)) * (fall ? 0.08 : rise ? -0.06 : 0.02)
                py = (p.y + t * v).truncatingRemainder(dividingBy: 1.4)
                if py < -0.2 { py += 1.4 }
                let px = (p.x + sin(t * 0.3 * p.speed + p.phase) * 0.03 * p.drift + camDx * p.depth * 1.5).truncatingRemainder(dividingBy: 1.2)
                let cy = (1 - py) * H + camDy * p.depth * 1.5 * H
                let cx = px * W
                let twinkle = st.particle == .fireflies ? (0.4 + 0.6 * (0.5 + 0.5 * sin(t * 2 + p.phase))) : 1.0
                let scale = p.r * Double(min(W, H)) / 32
                let base = (soft || p.depth < 0.35) ? blurredDot : dot
                let sprite = base.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
                    .applyingFilter("CIColorMatrix", parameters: ["inputRVector": CIVector(x: p.hue.0, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: p.hue.1, z: 0, w: 0),
                        "inputBVector": CIVector(x: 0, y: 0, z: p.hue.2, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 0.6 * twinkle)])
                    .transformed(by: CGAffineTransform(translationX: cx - 32 * scale, y: cy - 32 * scale))
                layer = sprite.composited(over: layer)
            }
            return layer.applyingFilter("CIScreenBlendMode", parameters: [kCIInputBackgroundImageKey: img]).cropped(to: rect)
        }
    }
}

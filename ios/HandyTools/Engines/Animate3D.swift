import SceneKit
import UIKit
import CoreImage
import Vision

/// Real 3D for Animate (6 Dec, Manan: "We are asking for 3D cube to be rendered like an actual 3D cube, not just the
/// effect" — and the flipbook "like a hand on top of a stack of cards, the images being flipped"). Each style here is an
/// actual scene drawn by Apple's 3D renderer on the phone: a camera, lights, soft shadows, solid objects with thickness.
/// Free, on device, nothing uploaded. The 2D painter keeps every other style until it moves here too.
final class Stage3D {
    static func handles(_ s: Animate.Style) -> Bool { [.cube, .flipbook, .cardFlip, .doors, .carousel, .polaroid, .pageTurn, .shatter, .filmStrip, .fold, .pixelate, .blinds, .kenBurns, .crossfade, .lightLeak, .whoosh, .zoomPulse, .slide, .ripple, .swirl, .iris, .heart, .dust, .glitch, .copyMachine].contains(s) }

    let style: Animate.Style
    let images: [UIImage]
    let size: CGSize
    private let scene = SCNScene()
    private let renderer: SCNRenderer
    private let camera = SCNNode()
    private var textures: [Int: UIImage] = [:]
    /// Beat zoom's flash of white over this frame, 0…1.
    private var flash = 0.0

    init?(style: Animate.Style, images: [UIImage], size: CGSize) {
        guard Stage3D.handles(style), let device = MTLCreateSystemDefaultDevice() else { return nil }
        self.style = style; self.images = images; self.size = size
        renderer = SCNRenderer(device: device, options: nil)
        renderer.scene = scene
        renderer.autoenablesDefaultLighting = false
        camera.camera = SCNCamera()
        // 21 Dec: no HDR camera. Its film curve re-toned every pixel, so a photo's white came out mid grey (175 of 255) and
        // colours looked washed out in all 25 styles. Without it an unlit photo is drawn in exactly its own colours; the
        // corners are darkened once, by the painter's finish.
        camera.camera?.wantsHDR = false
        camera.camera?.zNear = 0.05                              // nothing close to the lens is clipped away
        scene.rootNode.addChildNode(camera)
        renderer.pointOfView = camera
        switch style {
        case .cube: buildCube()
        case .cardFlip, .doors: buildStudio(); buildCards()
        case .carousel: buildStudio(); buildCarousel()
        case .polaroid: buildPolaroids()
        case .pageTurn: buildAlbum()
        case .shatter, .fold, .pixelate, .blinds: buildStudio(); buildCards(); scene.rootNode.addChildNode(shards)
        case .filmStrip: buildStudio(); scene.rootNode.addChildNode(strip)
        case .whoosh, .zoomPulse: buildTunnel()
        case .slide: buildStudio(); buildCards()
        case .ripple, .swirl, .iris, .heart, .dust, .glitch: buildStudio(); buildCards(); scene.rootNode.addChildNode(surface)
        case .copyMachine: buildScanner()
        case .kenBurns, .crossfade, .lightLeak: if style == .lightLeak { buildLeak() }; scene.background.contents = UIColor.black; scene.rootNode.addChildNode(layers); camera.camera?.wantsDepthOfField = true; camera.camera?.fStop = 4; camera.camera?.fieldOfView = 34
        default: buildFlipbook()
        }
    }

    /// One frame, drawn into the encoder's y-up context.
    func draw(frame i: Int, timeline tl: Animate.Timeline, in ctx: CGContext) {
        let t = Double(i) / Double(tl.fps)
        let ph = Animate.phase(frame: i, in: tl)
        flash = 0
        switch style {
        case .cube: updateCube(ph, t: t)
        case .cardFlip: updateCardFlip(ph, t: t)
        case .doors: updateDoors(ph, t: t)
        case .carousel: updateCarousel(ph, t: t)
        case .polaroid: updatePolaroids(ph, t: t, tl: tl)
        case .pageTurn: updateAlbum(ph, t: t, tl: tl)
        case .shatter: updateShatter(ph, t: t)
        case .filmStrip: updateFilm(ph, t: t)
        case .fold: updateFold(ph, t: t)
        case .kenBurns, .crossfade, .lightLeak: updatePhoto3D(i, tl: tl)
        case .whoosh, .zoomPulse: updateTunnel(ph, t: t)
        case .slide: updateSlide(ph, t: t)
        case .ripple, .swirl, .iris, .heart, .dust, .glitch: updateSurface(ph, t: t)
        case .copyMachine: updateScanner(ph, t: t)
        case .pixelate: updateTiles(ph, t: t, cols: 7, slats: false)
        case .blinds: updateTiles(ph, t: t, cols: 9, slats: true)
        default: updateFlipbook(ph, t: t, tl: tl)
        }
        let img = renderer.snapshot(atTime: t, with: size, antialiasingMode: .multisampling4X)
        guard let cg = img.cgImage else { return }
        // The encoder's context is y-up, like CGImage drawing itself, so the snapshot goes in as it is.
        ctx.draw(cg, in: CGRect(origin: .zero, size: size))
        if flash > 0.01 { ctx.setFillColor(UIColor(white: 1, alpha: CGFloat(flash)).cgColor); ctx.fill(CGRect(origin: .zero, size: size)) }
    }

    // MARK: shared

    private var aspect: CGFloat {
        let a = images.prefix(12).map { $0.size.width / max(1, $0.size.height) }.sorted()
        return a.isEmpty ? 0.75 : a[a.count / 2]
    }

    /// A photo prepared once: cover-cropped to `ratio` (width/height), at most `long` pixels on its long side.
    private func photo(_ j: Int, ratio: CGFloat, long: CGFloat = 1100, paper: Bool = false) -> UIImage {
        let k = (j % max(1, images.count) + images.count) % max(1, images.count)
        let key = k * 10 + (paper ? 1 : 0)
        if let t = textures[key] { return t }
        let src = images[k]
        let out = ratio >= 1 ? CGSize(width: long, height: long / ratio) : CGSize(width: long * ratio, height: long)
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = true
        let img = UIGraphicsImageRenderer(size: out, format: fmt).image { c in
            var r = CGRect(origin: .zero, size: out)
            if paper {
                UIColor(red: 0.965, green: 0.955, blue: 0.93, alpha: 1).setFill(); c.fill(r)
                r = r.insetBy(dx: out.width * 0.055, dy: out.width * 0.055)
            }
            let s = max(r.width / src.size.width, r.height / src.size.height)
            let w = src.size.width * s, h = src.size.height * s
            c.cgContext.saveGState(); c.cgContext.clip(to: r)
            src.draw(in: CGRect(x: r.midX - w / 2, y: r.midY - h * 0.47, width: w, height: h))
            c.cgContext.restoreGState()
        }
        if textures.count > 24 { textures.removeAll() }
        let rgbImg = Stage3D.rgb(img); textures[key] = rgbImg
        return rgbImg
    }

    private func light(_ type: SCNLight.LightType, _ intensity: CGFloat, color: UIColor = .white, at p: SCNVector3, look: SCNVector3 = SCNVector3Zero, shadows: Bool = false) {
        let l = SCNLight(); l.type = type; l.intensity = intensity; l.color = color
        if shadows {
            l.castsShadow = true; l.shadowMode = .forward; l.shadowRadius = 10; l.shadowSampleCount = 16
            l.shadowColor = UIColor(white: 0, alpha: 0.55); l.shadowMapSize = CGSize(width: 2048, height: 2048)
            if type == .spot { l.spotOuterAngle = 70; l.spotInnerAngle = 30 }
            l.zNear = 0.1; l.zFar = 20
        }
        let n = SCNNode(); n.light = l; n.position = p
        if type != .ambient { n.look(at: look) }
        scene.rootNode.addChildNode(n)
    }

    static func ease(_ t: Double) -> Double { t * t * (3 - 2 * t) }

    /// Points the camera at `p` with the picture level, then leans it by `roll`. Every frame starts from level:
    /// `look(at:)` alone keeps whatever lean the camera already had, so Whoosh's lean added up frame after frame and
    /// every second photo came to rest upside down (Manan's report; seen in the Mac's own render of 21 Dec).
    private func aim(_ p: SCNVector3, roll: Float = 0) {
        camera.look(at: p, up: SCNVector3(0, 1, 0), localFront: SCNVector3(0, 0, -1))
        if roll != 0 { camera.simdLocalRotate(by: simd_quatf(angle: roll, axis: SIMD3<Float>(0, 0, 1))) }
    }

    /// Soft light on an unlit surface: 1 leaves the photo's colours exactly as they are, less only ever darkens it.
    private static func shade(_ m: SCNMaterial, _ k: Double) { m.multiply.contents = UIColor(white: CGFloat(min(1, max(0, k))), alpha: 1) }

    // MARK: 3D cube — a solid block with a photo on each side, turning on a glossy floor

    private let cube = SCNNode()
    private var cubeMats: [SCNMaterial] = []
    private var cubeDims = (w: CGFloat(1), h: CGFloat(1))

    private func buildCube() {
        let a = min(1.6, max(0.6, aspect))
        let h: CGFloat = 1.6, w = h * a
        cubeDims = (w, h)
        let box = SCNBox(width: w, height: h, length: w, chamferRadius: 0.035)
        cubeMats = (0..<6).map { _ in
            let m = SCNMaterial(); m.lightingModel = .constant
            m.roughness.contents = 0.38; m.metalness.contents = 0.0
            return m
        }
        for i in 4...5 { cubeMats[i].lightingModel = .physicallyBased; cubeMats[i].diffuse.contents = UIColor(white: 0.16, alpha: 1) }
        box.materials = cubeMats
        cube.geometry = box
        cube.position = SCNVector3(0, Float(h / 2) + 0.02, 0)
        cube.castsShadow = true
        scene.rootNode.addChildNode(cube)

        let floor = SCNFloor(); floor.reflectivity = 0.22; floor.reflectionFalloffEnd = 1.4
        let fm = SCNMaterial(); fm.diffuse.contents = UIColor(white: 0.07, alpha: 1); fm.lightingModel = .physicallyBased; fm.roughness.contents = 0.3
        floor.materials = [fm]
        scene.rootNode.addChildNode(SCNNode(geometry: floor))
        scene.background.contents = Stage3D.gradient(top: UIColor(red: 0.10, green: 0.11, blue: 0.16, alpha: 1), bottom: UIColor(white: 0.02, alpha: 1))
        scene.lightingEnvironment.contents = Stage3D.gradient(top: UIColor(white: 0.9, alpha: 1), bottom: UIColor(white: 0.15, alpha: 1))
        scene.lightingEnvironment.intensity = 0.9

        light(.spot, 1400, color: UIColor(red: 1, green: 0.96, blue: 0.9, alpha: 1), at: SCNVector3(-2.5, 4.5, 3.2), look: SCNVector3(0, 0.6, 0), shadows: true)
        light(.omni, 380, color: UIColor(red: 0.55, green: 0.7, blue: 1, alpha: 1), at: SCNVector3(3, 2, -2.5))
        light(.ambient, 120, at: SCNVector3Zero)
        camera.camera?.fieldOfView = 34
        camera.camera?.wantsDepthOfField = true
        camera.camera?.fStop = 2.8
        camera.camera?.focusDistance = 4.2
    }

    private func updateCube(_ p: Animate.Phase, t: Double) {
        let k: Int, turn: Double
        switch p {
        case .hold(let kk, _): k = kk; turn = 0
        case .move(let kk, let v): k = kk; turn = Stage3D.ease(v)
        }
        // Photo k sits on side k%4; turning a quarter brings side k+1 round to the front.
        let ratio = cubeDims.w / cubeDims.h
        for d in 0..<4 {
            let side = (k + d) % 4
            let j = min(images.count - 1, k + d)
            cubeMats[side].diffuse.contents = photo(j, ratio: ratio)
        }
        // Sides turned away from the lens fall into shade, so the block reads as solid; the one facing you keeps its true colours.
        for d in 0..<4 {
            let away = abs((Double(d) - turn) * .pi / 2)
            Stage3D.shade(cubeMats[(k + d) % 4], 0.55 + 0.45 * min(1, max(0, cos(away)) * 1.25))
        }
        let swing = sin(t * 0.9) * 0.06                              // the cube never stops: a slow sway while resting
        cube.eulerAngles = SCNVector3(Float(-0.05 - 0.10 * sin(.pi * turn)), Float(-(Double(k) + turn) * .pi / 2 + swing), 0)
        cube.position.y = Float(cubeDims.h / 2 + 0.02 + 0.12 * sin(.pi * turn))   // a little hop as it turns
        // The camera pulls back and rises mid-turn so the whole block, edges and top, reads as solid.
        let pull = sin(.pi * turn)
        let dist = 4.2 + 0.7 * pull
        let orbit = 0.18 * sin(t * 0.35)
        let fit = Double(max(1, (cubeDims.w * 1.25) / max(0.4, size.width / size.height * cubeDims.h)))
        let r = dist * max(1, fit * 0.85)
        camera.position = SCNVector3(Float(r * sin(orbit)), Float(1.25 + 0.45 * pull), Float(r * cos(orbit)))
        aim(SCNVector3(0, Float(cubeDims.h * 0.5), 0))
        camera.camera?.focusDistance = CGFloat(r)
    }

    // MARK: Flipbook — a real block of paper on a wooden table, held at the corner, each page curling over

    private var pageW: Float = 1, pageD: Float = 1
    private let block = SCNNode()
    private let pages = SCNNode()
    private var spine: Float = -0.5
    private var handNode: SCNNode?

    private func buildFlipbook() {
        let a = Float(min(1.5, max(0.62, aspect)))
        pageW = 1.0; pageD = pageW / a
        // The table: warm wood with grain, under a soft key light.
        let table = SCNNode(geometry: SCNPlane(width: 9, height: 9))
        table.eulerAngles.x = -.pi / 2
        let tm = SCNMaterial(); tm.diffuse.contents = Stage3D.wood(); tm.diffuse.wrapS = .mirror; tm.diffuse.wrapT = .mirror
        tm.diffuse.contentsTransform = SCNMatrix4Mult(SCNMatrix4MakeScale(2, 2, 1), SCNMatrix4MakeTranslation(0.45, 0.4, 0))   // the mirrored joins fall out of shot
        tm.lightingModel = .physicallyBased; tm.roughness.contents = 0.55
        table.geometry?.materials = [tm]
        scene.rootNode.addChildNode(table)

        let paper = SCNMaterial(); paper.diffuse.contents = Stage3D.pageEdges(); paper.lightingModel = .physicallyBased; paper.roughness.contents = 0.9
        let top = SCNMaterial(); top.diffuse.contents = UIColor(red: 0.96, green: 0.95, blue: 0.92, alpha: 1); top.lightingModel = .physicallyBased; top.roughness.contents = 0.9
        let box = SCNBox(width: CGFloat(pageW), height: 0.1, length: CGFloat(pageD), chamferRadius: 0.004)
        box.materials = [paper, paper, paper, paper, top, paper]
        block.geometry = box
        block.castsShadow = true
        scene.rootNode.addChildNode(block)
        // The binding clip along the spine.
        let clip = SCNNode(geometry: SCNBox(width: 0.06, height: 0.16, length: CGFloat(pageD) + 0.03, chamferRadius: 0.02))
        let cm = SCNMaterial(); cm.diffuse.contents = UIColor(white: 0.12, alpha: 1); cm.lightingModel = .physicallyBased; cm.metalness.contents = 0.6; cm.roughness.contents = 0.35
        clip.geometry?.materials = [cm]
        clip.name = "clip"
        scene.rootNode.addChildNode(clip)
        scene.rootNode.addChildNode(pages)

        scene.background.contents = UIColor(red: 0.35, green: 0.24, blue: 0.16, alpha: 1)
        scene.lightingEnvironment.contents = Stage3D.gradient(top: UIColor(white: 1, alpha: 1), bottom: UIColor(red: 0.5, green: 0.36, blue: 0.25, alpha: 1))
        scene.lightingEnvironment.intensity = 0.3
        light(.spot, 420, color: UIColor(red: 1, green: 0.95, blue: 0.86, alpha: 1), at: SCNVector3(1.3, 3.4, 2.2), look: SCNVector3(-0.1, 0, 0), shadows: true)
        light(.omni, 80, color: UIColor(red: 1, green: 0.93, blue: 0.85, alpha: 1), at: SCNVector3(-2.2, 1.6, 0.8))   // without the film curve the brighter lamps bleached the table
        light(.ambient, 60, color: UIColor(red: 1, green: 0.9, blue: 0.8, alpha: 1), at: SCNVector3Zero)
        camera.camera?.fieldOfView = 38
        camera.camera?.wantsDepthOfField = true
        camera.camera?.fStop = 3.2
        if let hand = Stage3D.handImage() {
            // The hand holding the bottom-right corner: a photo of a real hand, lit by the same light, casting a shadow.
            let plane = SCNPlane(width: 1.15, height: 1.15 * hand.size.height / hand.size.width)
            let hm = SCNMaterial(); hm.diffuse.contents = hand; hm.lightingModel = .lambert; hm.isDoubleSided = true
            hm.transparencyMode = .aOne; hm.writesToDepthBuffer = false
            plane.materials = [hm]
            let n = SCNNode(geometry: plane); n.castsShadow = true; n.renderingOrder = 10
            scene.rootNode.addChildNode(n); handNode = n
        }
    }

    /// Where a turning page is, `p` 0…1 through its turn. `angle`: 0 flat on the right, 1 flat on the left. `curl`: how far
    /// the free edge runs ahead of the spine. The finger lifts the free edge first, so the page bows up; past the top it
    /// falls and the air holds the free edge back, so it bows the other way and lays itself down.
    static func pageTurn(_ p: Double) -> (angle: Double, curl: Double) {
        let q = min(1, max(0, p))
        return (q * q * q * (q * (6 * q - 15) + 10), 1.7 * sin(.pi * q) * cos(.pi * q * 0.85))
    }

    /// How far through its turn page `j` is. A turn runs on into the start of the next rest, so the page is still settling
    /// while the next photo is already there: no dead stop between pages, which is what looked mechanical.
    static func pageProgress(_ j: Int, phase: Animate.Phase, timeline tl: Animate.Timeline) -> Double {
        let tail = min(0.35, tl.hold * 0.6), whole = max(0.001, tl.trans + tail)
        switch phase {
        case .move(let k, let v): return j < k ? 1 : (j == k ? v * tl.trans / whole : 0)
        case .hold(let k, let u): return j < k - 1 ? 1 : (j == k - 1 ? min(1, (tl.trans + u * tl.hold) / whole) : 0)
        }
    }

    /// The bent page: `angle` 0 lies flat on the stack, π lies flat on the left; `curl` bends the free edge ahead (or, below
    /// zero, holds it back). The corner nearest the hand (`lead`) goes first, so the page twists a little as it lifts.
    /// Bends are shaded as light would shade paper; where it lies flat it is exactly the photo. `under`: a soft shadow the
    /// page above casts on this one, starting at that share of the width.
    private func pageNode(_ j: Int, angle: Double, curl: Double, y0: Float, back: Int? = nil, lead: Double = 0,
                          under: (from: Double, dark: Double)? = nil) -> SCNNode {
        let S = 36, R = lead == 0 ? 1 : 8
        let dw = pageW / Float(S)
        var xs = [[Float]](), ys = [[Float]](), th = [[Float]]()
        for r in 0...R {
            let near = Double(r) / Double(R) - 0.5                           // −½ far edge … ½ the edge by the hand
            var x: [Float] = [spine], y: [Float] = [y0], a: [Float] = []
            for k in 0..<S {
                let u = (Double(k) + 0.5) / Double(S)
                let bend = min(Double.pi, max(0, angle + curl * pow(u, 1.6) + lead * near * u))
                a.append(Float(bend))
                x.append(x[k] + cos(a[k]) * dw); y.append(max(y0, y[k] + sin(a[k]) * dw))
            }
            a.append(a.last ?? 0)
            xs.append(x); ys.append(y); th.append(a)
        }
        func geometry(front: Bool) -> SCNGeometry {
            var v: [SCNVector3] = [], n: [SCNVector3] = [], uv: [CGPoint] = [], idx: [Int32] = [], light: [Float] = []
            let lift: Float = front ? 0.0006 : -0.0006
            for k in 0...S { for r in 0...R {
                let a = th[r][k], z = pageD * (Float(r) / Float(R) - 0.5)
                let nx = -sin(a) * (front ? 1 : -1), ny = cos(a) * (front ? 1 : -1)
                let u = CGFloat(k) / CGFloat(S)
                v.append(SCNVector3(xs[r][k] - sin(a) * lift, ys[r][k] + cos(a) * lift, z)); n.append(SCNVector3(nx, ny, 0))
                uv.append(CGPoint(x: front ? u : 1 - u, y: CGFloat(r) / CGFloat(R)))
                var l = 1 - 0.5 * (1 - max(0, ny))
                if front, let s = under { l *= Float(1 - s.dark * exp(-max(0, Double(u) - s.from) / 0.18)) }
                light += [l, l, l, 1]
            } }
            let row = Int32(R + 1)
            for k in 0..<S { for r in 0..<R {
                let a = Int32(k) * row + Int32(r), b = a + 1, c = a + row, d = c + 1
                if front { idx += [a, b, c, c, b, d] } else { idx += [a, c, b, c, d, b] }
            } }
            let shades = SCNGeometrySource(data: light.withUnsafeBufferPointer { Data(buffer: $0) }, semantic: .color, vectorCount: v.count,
                                           usesFloatComponents: true, componentsPerVector: 4, bytesPerComponent: 4, dataOffset: 0, dataStride: 16)
            let g = SCNGeometry(sources: [SCNGeometrySource(vertices: v), SCNGeometrySource(normals: n), SCNGeometrySource(textureCoordinates: uv), shades],
                                elements: [SCNGeometryElement(indices: idx, primitiveType: .triangles)])
            let m = SCNMaterial(); m.lightingModel = .constant
            m.diffuse.contents = front ? photo(j, ratio: CGFloat(pageW / pageD), long: 900, paper: true)
                : (back.map { photo($0, ratio: CGFloat(pageW / pageD), long: 900, paper: true) } ?? UIColor(red: 0.94, green: 0.93, blue: 0.9, alpha: 1))
            g.materials = [m]
            return g
        }
        let node = SCNNode()
        let f = SCNNode(geometry: geometry(front: true)); f.castsShadow = true
        let b = SCNNode(geometry: geometry(front: false)); b.castsShadow = true
        node.addChildNode(f); node.addChildNode(b)
        return node
    }

    /// The shadow a page part-way through its turn (`p`) drops on the page beneath it.
    private func shadowUnder(_ p: Double) -> (from: Double, dark: Double)? {
        guard p > 0, p < 1 else { return nil }
        return (max(0, cos(Stage3D.pageTurn(p).angle * .pi)), 0.45 * sin(.pi * p))
    }

    private func updateFlipbook(_ p: Animate.Phase, t: Double, tl: Animate.Timeline) {
        pages.childNodes.forEach { $0.removeFromParentNode() }
        let n = images.count
        let k: Int, v: Double
        switch p {
        case .hold(let kk, _): k = kk; v = 0
        case .move(let kk, let vv): k = kk; v = vv
        }
        let left = max(0, n - k)
        let thick = Float(0.05 + 0.17 * Double(left) / Double(max(1, n)))
        block.scale = SCNVector3(1, thick / 0.1, 1)
        block.position = SCNVector3(spine + pageW / 2, thick / 2, 0)
        if let clip = scene.rootNode.childNode(withName: "clip", recursively: false) { clip.position = SCNVector3(spine, thick / 2 + 0.01, 0) }
        let top = thick + 0.001
        // The page on the stack, the page in the air above it, and the last few already turned, lying fanned on the left.
        var moving = false
        if case .move = p { moving = true }
        let flying = moving ? k : k - 1
        let gone = flying >= 0 ? Stage3D.pageProgress(flying, phase: p, timeline: tl) : 1
        let resting = moving ? min(n - 1, k + 1) : k
        pages.addChildNode(pageNode(resting, angle: 0, curl: 0, y0: top, under: shadowUnder(gone)))
        for back in stride(from: 4, through: 0, by: -1) {
            let j = flying - back
            guard j >= 0 else { continue }
            let lies = Double.pi - 0.08 - 0.045 * Double(min(3, back))
            if back == 0, gone < 1 {
                let turn = Stage3D.pageTurn(gone)
                pages.addChildNode(pageNode(j, angle: turn.angle * lies, curl: turn.curl, y0: top + 0.004, lead: 0.5 * sin(.pi * gone)))
            } else {
                pages.addChildNode(pageNode(j, angle: lies, curl: 0.04 * sin(t * 2 + Double(j)), y0: top + 0.0008 * Float(4 - back)))
            }
        }
        // Camera: close in on the stack from the front, low enough that the block's paper edges and the
        // turning page's curl read as solid; the page swings out of frame to the left. A slow handheld drift.
        let drift = Float(sin(t * 0.8) * 0.025)
        let span = 2 * tan(19 * Double.pi / 180)                       // visible size per unit of distance (38° fov)
        let frameAspect = Double(size.width / size.height)
        let d = Float(max(1.45 / (span * frameAspect), Double(pageD) * 1.45 / span))
        let elev: Float = 0.92                                          // ~53° above the table
        let target = SCNVector3(spine + pageW * 0.42, thick * 0.6, 0.04)
        camera.position = SCNVector3(target.x + 0.12 + drift, target.y + d * sin(elev), target.z + d * cos(elev) + drift)
        aim(target)
        camera.camera?.focusDistance = CGFloat(d)
        if let h = handNode {
            // The thumb presses down as each page lets go.
            let press = Float(sin(.pi * v) * 0.02)
            h.position = SCNVector3(spine + pageW + 0.16, thick + 0.06 - press, pageD / 2 + 0.05)
            h.eulerAngles = SCNVector3(-.pi / 2 + 0.25, 0, 0.35)
        }
    }

    // MARK: studio — a dark room with a glossy floor, a warm key light with soft shadows and a cool rim

    private func buildStudio() {
        let floor = SCNFloor(); floor.reflectivity = 0.2; floor.reflectionFalloffEnd = 1.2
        let fm = SCNMaterial(); fm.diffuse.contents = UIColor(white: 0.06, alpha: 1); fm.lightingModel = .physicallyBased; fm.roughness.contents = 0.32
        floor.materials = [fm]
        scene.rootNode.addChildNode(SCNNode(geometry: floor))
        scene.background.contents = Stage3D.gradient(top: UIColor(red: 0.09, green: 0.10, blue: 0.15, alpha: 1), bottom: UIColor(white: 0.02, alpha: 1))
        scene.lightingEnvironment.contents = Stage3D.gradient(top: UIColor(white: 0.9, alpha: 1), bottom: UIColor(white: 0.12, alpha: 1))
        scene.lightingEnvironment.intensity = 0.9
        light(.spot, 1500, color: UIColor(red: 1, green: 0.95, blue: 0.88, alpha: 1), at: SCNVector3(-2.2, 4.5, 3.4), look: SCNVector3(0, 0.8, 0), shadows: true)
        light(.omni, 420, color: UIColor(red: 0.5, green: 0.65, blue: 1, alpha: 1), at: SCNVector3(2.8, 2.2, -2.4))
        light(.ambient, 110, at: SCNVector3Zero)
        camera.camera?.fieldOfView = 34
        camera.camera?.wantsDepthOfField = true
        camera.camera?.fStop = 2.8
    }

    /// The size a photo card is drawn at so it fills the frame nicely (metres), from the photos' shape.
    private var cardSize: (w: CGFloat, h: CGFloat) {
        let a = min(1.6, max(0.6, aspect)); let h: CGFloat = 1.6
        return (h * a, h)
    }

    /// A photo printed on a stiff card: real thickness, paper edges, the photo on the front (and `back` on the back).
    private func slab(_ j: Int, w: CGFloat, h: CGFloat, thick: CGFloat = 0.018, back: Int? = nil, border: Bool = false) -> SCNNode {
        let box = SCNBox(width: w, height: h, length: thick, chamferRadius: min(0.012, thick / 2))
        func mat(_ c: Any) -> SCNMaterial { let m = SCNMaterial(); m.diffuse.contents = c; m.lightingModel = .physicallyBased; m.roughness.contents = 0.45; return m }
        let edge = mat(UIColor(red: 0.95, green: 0.94, blue: 0.91, alpha: 1))
        // The printed faces are unlit: lit ones were brightened by the lamps and looked bleached beside the original.
        func printed(_ img: UIImage) -> SCNMaterial { let m = SCNMaterial(); m.diffuse.contents = img; m.lightingModel = .constant; return m }
        let front = printed(border ? polaroidPrint(j, w: w, h: h) : photo(j, ratio: w / h))
        let backM = back.map { printed(photo($0, ratio: w / h)) } ?? edge
        box.materials = [front, edge, backM, edge, edge, edge]
        let n = SCNNode(geometry: box); n.castsShadow = true
        return n
    }

    // Card flip and Doors share one stage: the current card, and the next one waiting behind.
    private let cardA = SCNNode(), cardB = SCNNode()
    private var leftDoor = SCNNode(), rightDoor = SCNNode()

    private func buildCards() {
        scene.rootNode.addChildNode(cardA); scene.rootNode.addChildNode(cardB)
    }

    private func frameCamera(height h: CGFloat, width w: CGFloat, extra: Double = 0, t: Double) {
        // Far enough back that the card fills about three quarters of the frame, whatever the video's shape.
        let vfov = 34.0 * Double.pi / 180
        let aspectV = Double(size.width / size.height)
        let needH = Double(h) / 0.78, needW = Double(w) / 0.80 / aspectV
        let dist = max(needH, needW) / 2 / tan(vfov / 2) + extra
        let orbit = 0.10 * sin(t * 0.4)
        camera.position = SCNVector3(Float(dist * sin(orbit)), Float(Double(h) / 2 + 0.25), Float(dist * cos(orbit)))
        aim(SCNVector3(0, Float(h / 2 + 0.05), 0))
        camera.camera?.focusDistance = CGFloat(dist)
    }

    private func updateCardFlip(_ p: Animate.Phase, t: Double) {
        let (w, h) = cardSize
        cardA.childNodes.forEach { $0.removeFromParentNode() }; cardB.childNodes.forEach { $0.removeFromParentNode() }
        let k: Int, v: Double
        switch p { case .hold(let kk, _): k = kk; v = 0; case .move(let kk, let vv): k = kk; v = vv }
        let e = Stage3D.ease(v)
        // One card, the next photo printed on its back: it lifts toward you, turns over in the air, and settles.
        let card = slab(k, w: w, h: h, thick: 0.03, back: min(images.count - 1, k + 1))
        cardA.addChildNode(card)
        let lift = sin(.pi * v)
        cardA.position = SCNVector3(0, Float(h / 2 + 0.02 + 0.25 * lift), Float(0.45 * lift))
        cardA.eulerAngles = SCNVector3(Float(-0.12 * lift), Float(.pi * e + 0.05 * sin(t * 0.8)), Float(0.06 * lift))
        frameCamera(height: h, width: w, extra: 0.6 * lift, t: t)
    }

    private func updateDoors(_ p: Animate.Phase, t: Double) {
        let (w, h) = cardSize
        cardA.childNodes.forEach { $0.removeFromParentNode() }; cardB.childNodes.forEach { $0.removeFromParentNode() }
        let k: Int, v: Double
        switch p { case .hold(let kk, _): k = kk; v = 0; case .move(let kk, let vv): k = kk; v = vv }
        let e = Stage3D.ease(v)
        // The next photo waits a step behind; the current one is two doors that swing open toward you.
        let next = slab(min(images.count - 1, k + 1), w: w, h: h, thick: 0.03)
        next.position = SCNVector3(0, Float(h / 2 + 0.02), -0.35 + Float(0.35 * e))
        cardB.addChildNode(next)
        let img = photo(k, ratio: w / h)
        for side in [-1, 1] {
            let half = SCNBox(width: w / 2, height: h, length: 0.03, chamferRadius: 0.006)
            let m = SCNMaterial(); m.diffuse.contents = img; m.lightingModel = .constant; m.roughness.contents = 0.45
            m.diffuse.contentsTransform = side < 0 ? SCNMatrix4MakeScale(0.5, 1, 1) : SCNMatrix4Mult(SCNMatrix4MakeScale(0.5, 1, 1), SCNMatrix4MakeTranslation(0.5, 0, 0))
            let edge = SCNMaterial(); edge.diffuse.contents = UIColor(white: 0.93, alpha: 1)
            half.materials = [m, edge, edge, edge, edge, edge]
            let leaf = SCNNode(geometry: half); leaf.castsShadow = true
            leaf.position = SCNVector3(Float(side) * Float(w / 4), 0, 0)
            let hinge = SCNNode()
            hinge.position = SCNVector3(Float(side) * Float(w / 2), Float(h / 2 + 0.02), 0.02)
            leaf.position = SCNVector3(-Float(side) * Float(w / 4), 0, 0)
            hinge.addChildNode(leaf)
            hinge.eulerAngles.y = Float(side) * Float(e * 1.9)
            cardA.addChildNode(hinge)
        }
        frameCamera(height: h, width: w, extra: 0.3 * sin(.pi * v), t: t)
    }

    // Carousel: every photo on a card standing in a ring that turns to bring the next one round to the front.
    private let ring = SCNNode()
    private func buildCarousel() {
        let (w, h) = cardSize
        let n = max(3, images.count)
        let r = Float(Double(w) * 0.62 / sin(.pi / Double(n))) + 0.2
        for j in 0..<images.count {
            let c = slab(j, w: w * 0.9, h: h * 0.9, thick: 0.025, back: (j + images.count / 2) % images.count)
            let a = Float(j) * 2 * .pi / Float(n)
            c.position = SCNVector3(r * sin(a), Float(h * 0.45 + 0.05), r * cos(a))
            c.eulerAngles.y = a
            ring.addChildNode(c)
        }
        ring.name = "\(r)"
        scene.rootNode.addChildNode(ring)
    }

    private func updateCarousel(_ p: Animate.Phase, t: Double) {
        let (w, h) = cardSize
        let n = Float(max(3, images.count))
        let k: Int, v: Double
        switch p { case .hold(let kk, _): k = kk; v = 0; case .move(let kk, let vv): k = kk; v = vv }
        ring.eulerAngles.y = -(Float(k) + Float(Stage3D.ease(v))) * 2 * .pi / n
        let r = Double(ring.name ?? "2") ?? 2
        let vfov = 34.0 * Double.pi / 180
        let dist = r + max(Double(h) / 0.7, Double(w) / 0.75 / Double(size.width / size.height)) / 2 / tan(vfov / 2)
        camera.position = SCNVector3(Float(0.15 * sin(t * 0.3)), Float(Double(h) * 0.6 + 0.35), Float(dist))
        aim(SCNVector3(0, Float(h * 0.42), Float(r)))
        camera.camera?.focusDistance = CGFloat(dist - r)
    }

    // Polaroid stack: prints drop onto a wooden table, spinning a little, each landing at its own angle with a shadow.
    private let pile = SCNNode()
    private func buildPolaroids() {
        let table = SCNNode(geometry: SCNPlane(width: 12, height: 12))
        table.eulerAngles.x = -.pi / 2
        let tm = SCNMaterial(); tm.diffuse.contents = Stage3D.wood(); tm.diffuse.wrapS = .mirror; tm.diffuse.wrapT = .mirror
        tm.diffuse.contentsTransform = SCNMatrix4Mult(SCNMatrix4MakeScale(2.5, 2.5, 1), SCNMatrix4MakeTranslation(0.2, 0.2, 0)); tm.lightingModel = .physicallyBased; tm.roughness.contents = 0.55
        table.geometry?.materials = [tm]
        scene.rootNode.addChildNode(table)
        scene.rootNode.addChildNode(pile)
        scene.background.contents = UIColor(red: 0.3, green: 0.2, blue: 0.13, alpha: 1)
        scene.lightingEnvironment.contents = Stage3D.gradient(top: .white, bottom: UIColor(red: 0.5, green: 0.36, blue: 0.25, alpha: 1))
        scene.lightingEnvironment.intensity = 0.3
        light(.spot, 850, color: UIColor(red: 1, green: 0.95, blue: 0.86, alpha: 1), at: SCNVector3(-1.8, 5, 1.6), look: SCNVector3(0, 0, 0), shadows: true)
        light(.ambient, 80, color: UIColor(red: 1, green: 0.9, blue: 0.8, alpha: 1), at: SCNVector3Zero)
        camera.camera?.fieldOfView = 40
        camera.camera?.wantsDepthOfField = true
        camera.camera?.fStop = 3.5
    }

    /// A Polaroid print: the photo with the classic white frame, deeper at the bottom.
    private func polaroidPrint(_ j: Int, w: CGFloat, h: CGFloat) -> UIImage {
        let key = 900_000 + j
        if let t = textures[key] { return t }
        let size = CGSize(width: 900, height: 900 * h / w)
        let inner = CGRect(x: size.width * 0.06, y: size.width * 0.06, width: size.width * 0.88, height: size.height - size.width * 0.06 - size.width * 0.24)
        let ph = photo(j, ratio: inner.width / inner.height, long: 900)
        let img = UIGraphicsImageRenderer(size: size).image { c in
            UIColor(red: 0.97, green: 0.96, blue: 0.94, alpha: 1).setFill(); c.fill(CGRect(origin: .zero, size: size))
            ph.draw(in: inner)
        }
        let rgbImg = Stage3D.rgb(img); textures[key] = rgbImg
        return rgbImg
    }

    private func updatePolaroids(_ p: Animate.Phase, t: Double, tl: Animate.Timeline) {
        pile.childNodes.forEach { $0.removeFromParentNode() }
        let w: CGFloat = 1.0, h: CGFloat = 1.0 / 0.82
        let seg = tl.hold + tl.trans
        func spot(_ j: Int) -> (x: Float, z: Float, a: Float) {
            let sx = Float(sin(Double(j) * 12.9898) * 43758.5453).truncatingRemainder(dividingBy: 1)
            let sz = Float(sin(Double(j) * 78.233) * 12345.678).truncatingRemainder(dividingBy: 1)
            return (0.28 * sx, 0.22 * sz, 0.35 * sx - 0.1)
        }
        let current: Int
        switch p { case .hold(let kk, _): current = kk; case .move(let kk, _): current = kk + 1 }
        for j in 0...min(images.count - 1, current) {
            let start = Double(j) * seg - (j > 0 ? tl.trans : 0)
            let fall = min(1, max(0, (t - start) / 0.55))            // each print takes about half a second to land
            let s = spot(j)
            let n = slab(j, w: w, h: h, thick: 0.012, border: true)
            let land = 1 - pow(1 - fall, 3)
            let up = Float(1 - land)
            let side: Float = j % 2 == 0 ? 1 : -1
            n.eulerAngles = SCNVector3(-.pi / 2 + 0.6 * up, 0, 0.35 * up * side)
            let holder = SCNNode()
            holder.eulerAngles.y = s.a + 0.9 * up * side
            holder.position = SCNVector3(s.x * Float(land) + 0.9 * up * side, Float(0.006 + 0.012 * Double(j)) + 1.1 * up, s.z * Float(land) - 0.3 * up)
            holder.addChildNode(n)
            pile.addChildNode(holder)
        }
        let vfov = 40.0 * Double.pi / 180
        let need = max(Double(h) / 0.72, Double(w) / 0.78 / Double(size.width / size.height))
        let dist = need / 2 / tan(vfov / 2)
        let drift = 0.05 * sin(t * 0.5)
        camera.position = SCNVector3(Float(drift), Float(dist * 0.93), Float(dist * 0.36))
        aim(SCNVector3(0, 0, 0.02))
        camera.camera?.focusDistance = CGFloat(dist)
    }


    // MARK: Page turn — an open photo album on the table: a photo on each page of the spread, the page curling over

    private let leftBlock = SCNNode()
    private func buildAlbum() {
        buildFlipbook()
        spine = 0
        scene.rootNode.childNode(withName: "clip", recursively: false)?.removeFromParentNode()
        // Hard covers under both halves, and the pages already turned stacked on the left.
        let cm = SCNMaterial(); cm.diffuse.contents = UIColor(red: 0.30, green: 0.09, blue: 0.08, alpha: 1)
        cm.lightingModel = .physicallyBased; cm.roughness.contents = 0.55
        let cover = SCNNode(geometry: SCNBox(width: CGFloat(pageW * 2 + 0.1), height: 0.03, length: CGFloat(pageD + 0.1), chamferRadius: 0.012))
        cover.geometry?.materials = [cm]; cover.position = SCNVector3(0, 0.015, 0); cover.castsShadow = true
        scene.rootNode.addChildNode(cover)
        leftBlock.geometry = block.geometry?.copy() as? SCNGeometry
        leftBlock.castsShadow = true
        scene.rootNode.addChildNode(leftBlock)
    }

    private func updateAlbum(_ p: Animate.Phase, t: Double, tl: Animate.Timeline) {
        pages.childNodes.forEach { $0.removeFromParentNode() }
        let n = images.count
        let k: Int
        var moving = false
        switch p { case .hold(let kk, _): k = kk; case .move(let kk, _): k = kk; moving = true }
        let base: Float = 0.03
        let right = Float(0.012 + 0.05 * Double(n - k) / Double(max(1, n)))
        let left = Float(0.012 + 0.05 * Double(k) / Double(max(1, n)))
        block.scale = SCNVector3(1, right / 0.1, 1); block.position = SCNVector3(pageW / 2 + 0.005, base + right / 2, 0)
        leftBlock.scale = SCNVector3(1, left / 0.1, 1); leftBlock.position = SCNVector3(-pageW / 2 - 0.005, base + left / 2, 0)
        // Each page carries its photo on both sides, so a turned page shows it on the left, beside the next on the right.
        // Before the first page is down, the left is the album's own cover, not a bare white sheet.
        let flying = moving ? k : k - 1
        let gone = flying >= 0 ? Stage3D.pageProgress(flying, phase: p, timeline: tl) : 1
        let down = gone < 1 ? flying - 1 : flying                          // the page lying on the left
        leftBlock.isHidden = down < 0
        pages.addChildNode(pageNode(moving ? min(n - 1, k + 1) : k, angle: 0, curl: 0, y0: base + right + 0.001, under: shadowUnder(gone)))
        if down >= 0 { pages.addChildNode(pageNode(down, angle: .pi - 0.02, curl: 0, y0: base + left + 0.001, back: down)) }
        if flying >= 0, gone < 1 {
            let turn = Stage3D.pageTurn(gone)
            pages.addChildNode(pageNode(flying, angle: turn.angle * (.pi - 0.02), curl: turn.curl * 0.85, y0: base + max(left, right) + 0.004,
                                        back: flying, lead: 0.45 * sin(.pi * gone)))
        }
        let span = 2 * tan(19 * Double.pi / 180)
        let fa = Double(size.width / size.height)
        let d = Float(max(2.35 / (span * fa), Double(pageD) * 1.35 / span))
        let elev: Float = 1.0 + Float(0.03 * sin(t * 0.5))
        let target = SCNVector3(0, base, 0.02)
        camera.position = SCNVector3(Float(sin(t * 0.4) * 0.05), target.y + d * sin(elev), target.z + d * cos(elev))
        aim(target)
        camera.camera?.focusDistance = CGFloat(d)
    }

    // MARK: Shatter — the photo is a thick pane that breaks into shards which fly apart, the next photo behind it

    private let shards = SCNNode()
    private var shardsFor = -1
    private var shardInfo: [(node: SCNNode, base: SCNVector3, dir: SCNVector3, spin: SCNVector3, delay: Double)] = []

    /** A triangular shard: the photo's piece on the front, glassy edges, given in photo space (u, v ∈ 0…1, v down). */
    private func shardGeometry(_ a: SIMD2<Float>, _ b: SIMD2<Float>, _ c: SIMD2<Float>, w: Float, h: Float, thick: Float, front: SCNMaterial, edge: SCNMaterial) -> (SCNGeometry, SCNVector3) {
        let ctr = (a + b + c) / 3
        func p(_ q: SIMD2<Float>, _ z: Float) -> SCNVector3 { SCNVector3((q.x - ctr.x) * w, (ctr.y - q.y) * h, z) }
        let z = thick / 2
        var v: [SCNVector3] = [], n: [SCNVector3] = [], uv: [CGPoint] = []
        var fi: [Int32] = [], bi: [Int32] = [], si: [Int32] = []
        // Make the front wind counter-clockwise as seen from +z.
        let cross = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
        let tri = cross < 0 ? [a, b, c] : [a, c, b]     // v points down, so a negative cross is CCW on screen
        for q in tri { v.append(p(q, z)); n.append(SCNVector3(0, 0, 1)); uv.append(CGPoint(x: CGFloat(q.x), y: CGFloat(q.y))) }
        fi = [0, 1, 2]
        for q in tri.reversed() { v.append(p(q, -z)); n.append(SCNVector3(0, 0, -1)); uv.append(.zero) }
        bi = [3, 4, 5]
        for i in 0..<3 {
            let q0 = tri[i], q1 = tri[(i + 1) % 3]
            let e = SIMD2<Float>(q1.x - q0.x, q1.y - q0.y)
            let out = SCNVector3(e.y * h, e.x * w, 0)   // outward in 3D (y flips)
            let len = max(0.0001, sqrt(out.x * out.x + out.y * out.y))
            let nn = SCNVector3(out.x / len, out.y / len, 0)
            let s0 = Int32(v.count)
            for (q, zz) in [(q0, z), (q1, z), (q1, -z), (q0, -z)] { v.append(p(q, zz)); n.append(nn); uv.append(.zero) }
            si += [s0, s0 + 2, s0 + 1, s0, s0 + 3, s0 + 2]
        }
        let g = SCNGeometry(sources: [SCNGeometrySource(vertices: v), SCNGeometrySource(normals: n), SCNGeometrySource(textureCoordinates: uv)],
                            elements: [SCNGeometryElement(indices: fi, primitiveType: .triangles), SCNGeometryElement(indices: bi, primitiveType: .triangles),
                                       SCNGeometryElement(indices: si, primitiveType: .triangles)])
        g.materials = [front, edge, edge]
        return (g, SCNVector3((ctr.x - 0.5) * w, (0.5 - ctr.y) * h, 0))
    }

    private func makeShards(_ k: Int) {
        shards.childNodes.forEach { $0.removeFromParentNode() }; shardInfo = []
        let (cw, ch) = cardSize
        let w = Float(cw), h = Float(ch)
        let front = SCNMaterial(); front.diffuse.contents = photo(k, ratio: cw / ch); front.lightingModel = .constant; front.roughness.contents = 0.2
        let edge = SCNMaterial(); edge.diffuse.contents = UIColor(red: 0.75, green: 0.88, blue: 0.85, alpha: 1); edge.lightingModel = .physicallyBased
        edge.roughness.contents = 0.1; edge.metalness.contents = 0.3
        let cols = 6, rows = 8
        var seed: UInt64 = UInt64(k + 1) &* 6364136223846793005
        func rnd() -> Float { seed = seed &* 6364136223846793005 &+ 1442695040888963407; return Float(seed >> 33) / Float(1 << 31) }
        var g = [[SIMD2<Float>]](repeating: [], count: rows + 1)
        for r in 0...rows { for c in 0...cols {
            var x = Float(c) / Float(cols), y = Float(r) / Float(rows)
            if c > 0 && c < cols { x += (rnd() - 0.5) * 0.7 / Float(cols) }
            if r > 0 && r < rows { y += (rnd() - 0.5) * 0.7 / Float(rows) }
            g[r].append(SIMD2(x, y))
        } }
        let impact = SIMD2<Float>(0.52, 0.42)
        for r in 0..<rows { for c in 0..<cols {
            let a = g[r][c], b = g[r][c + 1], cc = g[r + 1][c + 1], d = g[r + 1][c]
            let tris = (r + c) % 2 == 0 ? [(a, b, cc), (a, cc, d)] : [(a, b, d), (b, cc, d)]
            for (p0, p1, p2) in tris {
                let (geo, at) = shardGeometry(p0, p1, p2, w: w, h: h, thick: 0.03, front: front, edge: edge)
                let node = SCNNode(geometry: geo); node.castsShadow = true
                let ctr = (p0 + p1 + p2) / 3
                let away = ctr - impact
                let dist = sqrt(away.x * away.x + away.y * away.y)
                let dir = SCNVector3(away.x * 2.2 + (rnd() - 0.5) * 0.4, -away.y * 2.2 + 0.3 + rnd() * 0.3, 1.2 + rnd() * 1.4 - dist)
                let spin = SCNVector3((rnd() - 0.5) * 6, (rnd() - 0.5) * 6, (rnd() - 0.5) * 4)
                let base = SCNVector3(at.x, at.y + h / 2 + 0.02, 0.02)
                node.position = base
                shards.addChildNode(node)
                shardInfo.append((node, base, dir, spin, Double(dist) * 0.45))
            }
        } }
        shardsFor = k
    }

    private func updateShatter(_ p: Animate.Phase, t: Double) {
        let (w, h) = cardSize
        cardB.childNodes.forEach { $0.removeFromParentNode() }
        let k: Int, v: Double
        switch p { case .hold(let kk, _): k = kk; v = 0; case .move(let kk, let vv): k = kk; v = vv }
        if case .hold = p {
            // Resting: one whole photo, no cracks.
            shards.isHidden = true
            let whole = slab(k, w: w, h: h, thick: 0.03); whole.position = SCNVector3(0, Float(h / 2 + 0.02), 0.005)
            cardB.addChildNode(whole); frameCamera(height: h, width: w, extra: 0, t: t); return
        }
        shards.isHidden = false
        if shardsFor != k { makeShards(k) }
        let next = slab(min(images.count - 1, k + 1), w: w, h: h, thick: 0.03)
        next.position = SCNVector3(0, Float(h / 2 + 0.02), Float(-0.5 + 0.48 * Stage3D.ease(min(1, v * 1.3))))
        if case .move = p { cardB.addChildNode(next) }
        let shake = v > 0 && v < 0.08 ? Float(sin(t * 90) * 0.01) : 0
        for s in shardInfo {
            let q = Float(max(0, min(1, (v - s.delay * 0.35) / 0.7)))
            s.node.position = SCNVector3(s.base.x + s.dir.x * q * 1.3 + shake, s.base.y + s.dir.y * q * 1.3 - 2.2 * q * q, s.base.z + s.dir.z * q * 1.3)
            s.node.eulerAngles = SCNVector3(s.spin.x * q, s.spin.y * q, s.spin.z * q)
            s.node.opacity = CGFloat(1 - max(0, (q - 0.7) / 0.3))
        }
        frameCamera(height: h, width: w, extra: 0.25 * sin(.pi * v), t: t)
    }

    // MARK: Film strip — a real strip of film curving through space, rolling one frame along

    private let strip = SCNNode()
    private func filmFrame(_ j: Int, ratio: CGFloat) -> UIImage {
        let key = 800_000 + j
        if let t = textures[key] { return t }
        let H: CGFloat = 1000, inner = H * 0.78, W = inner * ratio + H * 0.08
        let ph = photo(j, ratio: ratio, long: 900)
        let img = UIGraphicsImageRenderer(size: CGSize(width: W, height: H)).image { c in
            UIColor(red: 0.07, green: 0.06, blue: 0.05, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: W, height: H))
            // Sprocket holes along both edges.
            UIColor(red: 0.85, green: 0.83, blue: 0.78, alpha: 1).setFill()
            let hw = H * 0.045, hh = H * 0.06
            var x = hw * 0.6
            while x < W - hw { for y in [H * 0.02, H - H * 0.02 - hh] {
                UIBezierPath(roundedRect: CGRect(x: x, y: y, width: hw, height: hh), cornerRadius: hw * 0.25).fill() }
                x += hw * 2.1 }
            ph.draw(in: CGRect(x: H * 0.04, y: (H - inner) / 2, width: inner * ratio, height: inner))
            UIColor(red: 1, green: 0.6, blue: 0.2, alpha: 0.75).setFill()
            ("\(j + 1)A" as NSString).draw(at: CGPoint(x: H * 0.05, y: H * 0.085), withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: H * 0.03, weight: .bold), .foregroundColor: UIColor(red: 1, green: 0.62, blue: 0.2, alpha: 0.8)])
        }
        let rgbImg = Stage3D.rgb(img); textures[key] = rgbImg
        return rgbImg
    }

    private func updateFilm(_ p: Animate.Phase, t: Double) {
        strip.childNodes.forEach { $0.removeFromParentNode() }
        let (cw, ch) = cardSize
        let ratio = cw / ch
        let fh = Float(ch) * 1.1, fw = fh * Float((0.78 * ratio + 0.08))
        let k: Int, e: Double
        switch p { case .hold(let kk, _): k = kk; e = 0; case .move(let kk, let v): k = kk; e = Stage3D.ease(v) }
        let R: Float = 2.4
        let dark = SCNMaterial(); dark.diffuse.contents = UIColor(red: 0.07, green: 0.06, blue: 0.05, alpha: 1); dark.lightingModel = .physicallyBased; dark.roughness.contents = 0.35
        for j in (k - 4)...(k + 5) {
            let s = Float(Double(j) - (Double(k) + e))
            let ang = s * (fw + 0.01) / R
            guard abs(ang) < 1.5 else { continue }
            let box = SCNBox(width: CGFloat(fw), height: CGFloat(fh), length: 0.006, chamferRadius: 0)
            let face = SCNMaterial(); face.lightingModel = .constant
            face.diffuse.contents = (j >= 0 && j < images.count) ? filmFrame(j, ratio: ratio) : filmFrame(-1 - abs(j), ratio: ratio)
            box.materials = [face, dark, dark, dark, dark, dark]
            let node = SCNNode(geometry: box); node.castsShadow = true
            node.position = SCNVector3(R * sin(ang), 0, R * (cos(ang) - 1))
            node.eulerAngles.y = ang
            strip.addChildNode(node)
        }
        strip.position = SCNVector3(0, fh / 2 + 0.25, 0)
        strip.eulerAngles = SCNVector3(-0.06, Float(0.05 * sin(t * 0.4)), -0.07)
        frameCamera(height: CGFloat(fh) + 0.4, width: CGFloat(fw) * 1.25, extra: 0, t: t)
    }

    // MARK: Fold — the photo folds up like an accordion and slides away, the next photo waiting behind

    private func updateFold(_ p: Animate.Phase, t: Double) {
        let (w, h) = cardSize
        cardA.childNodes.forEach { $0.removeFromParentNode() }; cardB.childNodes.forEach { $0.removeFromParentNode() }
        let k: Int, v: Double
        switch p { case .hold(let kk, _): k = kk; v = 0; case .move(let kk, let vv): k = kk; v = vv }
        let e = Float(Stage3D.ease(v))
        if case .move = p {
            let next = slab(min(images.count - 1, k + 1), w: w, h: h, thick: 0.03)
            next.position = SCNVector3(0, Float(h / 2 + 0.02), -0.35 + 0.35 * e)
            cardB.addChildNode(next)
        }
        if case .hold = p {
            let whole = slab(k, w: w, h: h, thick: 0.03); whole.position = SCNVector3(0, Float(h / 2 + 0.02), 0.03)
            cardA.addChildNode(whole); frameCamera(height: h, width: w, extra: 0, t: t); return
        }
        let panels = 4
        let pw = Float(w) / Float(panels)
        let theta = e * 1.35
        var x = -Float(w) / 2 - e * 0.55 * Float(w), z: Float = 0.03
        let img = photo(k, ratio: w / h)
        let edge = SCNMaterial(); edge.diffuse.contents = UIColor(white: 0.93, alpha: 1); edge.lightingModel = .physicallyBased
        for i in 0..<panels {
            let a = i % 2 == 0 ? theta : -theta
            let m = SCNMaterial(); m.diffuse.contents = img; m.lightingModel = .constant; m.roughness.contents = 0.45
            m.diffuse.contentsTransform = SCNMatrix4Mult(SCNMatrix4MakeScale(1 / Float(panels), 1, 1), SCNMatrix4MakeTranslation(Float(i) / Float(panels), 0, 0))
            let box = SCNBox(width: CGFloat(pw), height: h, length: 0.02, chamferRadius: 0.003)
            box.materials = [m, edge, edge, edge, edge, edge]
            let node = SCNNode(geometry: box); node.castsShadow = true
            node.position = SCNVector3(x + cos(a) * pw / 2, Float(h / 2 + 0.02), z - sin(a) * pw / 2)
            node.eulerAngles.y = a
            node.opacity = CGFloat(1 - max(0, (e - 0.8) / 0.2))
            cardA.addChildNode(node)
            x += cos(a) * pw; z -= sin(a) * pw
        }
        frameCamera(height: h, width: w, extra: 0.2 * sin(.pi * Double(v)), t: t)
    }


    // MARK: Tiles and blinds — the photo is a wall of solid tiles (or slats) that turn over one after another,
    // each carrying its piece of the next photo on the back.

    private func updateTiles(_ p: Animate.Phase, t: Double, cols: Int, slats: Bool) {
        let (w, h) = cardSize
        cardA.childNodes.forEach { $0.removeFromParentNode() }
        let k: Int, v: Double
        switch p { case .hold(let kk, _): k = kk; v = 0; case .move(let kk, let vv): k = kk; v = vv }
        if case .hold = p {
            // Resting: one whole photo, no seams.
            let whole = slab(k, w: w, h: h, thick: 0.03); whole.position = SCNVector3(0, Float(h / 2 + 0.02), 0)
            cardA.addChildNode(whole); frameCamera(height: h, width: w, extra: 0, t: t); return
        }
        let rows = slats ? 1 : max(1, Int((Double(cols) * Double(h / w)).rounded()))
        let tw = w / CGFloat(cols), th = h / CGFloat(rows)
        let depth = slats ? 0.02 : tw * 0.55
        let a = photo(k, ratio: w / h), b = photo(min(images.count - 1, k + 1), ratio: w / h)
        let side = SCNMaterial(); side.diffuse.contents = UIColor(white: 0.12, alpha: 1); side.lightingModel = .physicallyBased; side.roughness.contents = 0.4
        for r in 0..<rows { for c in 0..<cols {
            func tile(_ img: UIImage) -> SCNMaterial {
                let m = SCNMaterial(); m.diffuse.contents = img; m.lightingModel = .constant; m.roughness.contents = 0.4
                m.diffuse.contentsTransform = SCNMatrix4Mult(SCNMatrix4MakeScale(1 / Float(cols), 1 / Float(rows), 1),
                                                             SCNMatrix4MakeTranslation(Float(c) / Float(cols), Float(r) / Float(rows), 0))
                return m
            }
            let box = SCNBox(width: tw * 0.985, height: th * (slats ? 1 : 0.985), length: depth, chamferRadius: slats ? 0.002 : min(0.01, tw * 0.05))
            box.materials = [tile(a), side, tile(b), side, side, side]
            let n = SCNNode(geometry: box); n.castsShadow = true
            // A wave of turns from the top-left corner (left to right for slats).
            let order = slats ? Double(c) / Double(cols) : (Double(c) + Double(r)) / Double(cols + rows)
            let q = max(0, min(1, (v * 1.7 - order * 0.7)))
            let e = Stage3D.ease(q)
            n.position = SCNVector3(Float(-w / 2 + tw * (CGFloat(c) + 0.5)), Float(h - th * (CGFloat(r) + 0.5) + 0.02), Float(depth / 2) + Float(sin(.pi * q) * (slats ? 0.08 : 0.25)))
            n.eulerAngles.y = Float(.pi * e)
            if !slats { n.eulerAngles.x = Float(0.25 * sin(.pi * q)) }
            cardA.addChildNode(n)
        } }
        frameCamera(height: h, width: w, extra: 0.3 * sin(.pi * v), t: t)
    }


    // MARK: Ken Burns as 3D photos — the subject is lifted off its background onto its own layer, and the camera
    // drifts and pushes in, so the subject separates from the scene behind it (parallax), crossfading photo to photo.

    private let layers = SCNNode()
    private var photoLayers: [Int: SCNNode] = [:]

    /** The subject cut out (nil when Vision finds none) and the background with the subject's place softly filled. */
    private static func split(_ img: UIImage) -> (fg: UIImage?, bg: UIImage) {
        guard let cg = img.cgImage else { return (nil, img) }
        let req = VNGenerateForegroundInstanceMaskRequest()
        let handler = VNImageRequestHandler(cgImage: cg)
        guard (try? handler.perform([req])) != nil, let r = req.results?.first,
              let maskPB = try? r.generateScaledMaskForImage(forInstances: r.allInstances, from: handler) else { return (nil, img) }
        let src = CIImage(cgImage: cg)
        // The mask is plain coverage, not a colour picture: read it with no colour space (as sRGB it asks the GPU for a
        // one-channel sRGB format some GPUs don't have — the simulator's Metal stops on it).
        let mask = CIImage(cvPixelBuffer: maskPB, options: [.colorSpace: NSNull()])
        let ci = CIContext(options: [.workingColorSpace: CGColorSpace(name: CGColorSpace.extendedLinearSRGB)!])
        // Tiny or near-full masks aren't a subject worth lifting.
        let cover = mask.applyingFilter("CIAreaAverage", parameters: [kCIInputExtentKey: CIVector(cgRect: mask.extent)])
        var px = [UInt8](repeating: 0, count: 4)
        ci.render(cover, toBitmap: &px, rowBytes: 4, bounds: CGRect(x: 0, y: 0, width: 1, height: 1), format: .RGBA8, colorSpace: nil)
        let share = Double(px[0]) / 255
        guard share > 0.04, share < 0.8 else { return (nil, img) }
        let cut = src.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: CIImage.empty(), kCIInputMaskImageKey: mask])
        let wide = mask.applyingFilter("CIMorphologyMaximum", parameters: [kCIInputRadiusKey: max(8, src.extent.width / 60)])
            .applyingFilter("CIGaussianBlur", parameters: [kCIInputRadiusKey: 12]).cropped(to: src.extent)
        let blurred = src.clampedToExtent().applyingFilter("CIGaussianBlur", parameters: [kCIInputRadiusKey: src.extent.width / 25]).cropped(to: src.extent)
        let filled = blurred.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: src, kCIInputMaskImageKey: wide])
        guard let fgCG = ci.createCGImage(cut, from: src.extent, format: .RGBA8, colorSpace: CGColorSpaceCreateDeviceRGB()),
              let bgCG = ci.createCGImage(filled, from: src.extent) else { return (nil, img) }
        return (UIImage(cgImage: fgCG), UIImage(cgImage: bgCG))
    }

    private func photoLayer(_ j: Int, dist: Float) -> SCNNode {
        if let n = photoLayers[j] { return n }
        if photoLayers.count > 3, let far = photoLayers.keys.max(by: { abs($0 - j) < abs($1 - j) }) { photoLayers[far]?.removeFromParentNode(); photoLayers[far] = nil }
        let fa = size.width / size.height
        let H = 2 * CGFloat(dist) * tan(17 * .pi / 180) * 1.16, W = H * fa
        let framed = photo(j, ratio: fa, long: 1600)
        let parts = Stage3D.split(framed)
        let group = SCNNode()
        func plane(_ img: UIImage, _ w: CGFloat, _ h: CGFloat, z: Float) -> SCNNode {
            let p = SCNPlane(width: w, height: h)
            let m = SCNMaterial(); m.diffuse.contents = img; m.lightingModel = .constant; m.isDoubleSided = false
            m.transparencyMode = .aOne; m.writesToDepthBuffer = false
            p.materials = [m]
            let n = SCNNode(geometry: p); n.position = SCNVector3(0, 0, z); return n
        }
        group.addChildNode(plane(parts.bg, W, H, z: 0))
        if let fg = parts.fg {
            // The subject floats forward; scaled so it lines up exactly with its place from the starting view.
            let z: Float = 0.45
            let s = CGFloat((dist - z) / dist)
            let f = plane(fg, W * s, H * s, z: z); f.renderingOrder = 5
            group.addChildNode(f)
        }
        layers.addChildNode(group)
        photoLayers[j] = group
        return group
    }

    private func updatePhoto3D(_ i: Int, tl: Animate.Timeline) {
        let t = Double(i) / Double(tl.fps)
        let seg = tl.hold + tl.trans
        let dist: Float = 4
        let ph = Animate.phase(frame: i, in: tl)
        let k: Int, v: Double
        switch ph { case .hold(let kk, _): k = kk; v = 0; case .move(let kk, let vv): k = kk; v = vv }
        let showing = v > 0 ? [k, min(images.count - 1, k + 1)] : [k]
        for (j, n) in photoLayers where !showing.contains(j) { n.isHidden = true; _ = j }
        // Each photo's own camera move over its time on screen: a push in and a sideways drift, alternating direction.
        func pose(_ j: Int) -> (x: Float, y: Float, d: Float) {
            let life = Float(max(0, min(1, (t - Double(j) * seg + (j > 0 ? tl.trans : 0)) / (seg + tl.trans))))
            let dir: Float = j % 2 == 0 ? 1 : -1
            return (dir * (-0.22 + 0.44 * life), 0.06 * sin(Float(j) * 1.7) * (1 - 2 * life), dist * (1 - 0.14 * life))
        }
        let e = Float(Stage3D.ease(v))
        for j in showing {
            let n = photoLayer(j, dist: dist)
            n.isHidden = false
            switch style {
            case .crossfade:
                // A dissolve through depth: this photo drifts toward you and melts away, the next waits behind it.
                n.opacity = j == k ? CGFloat(1 - e) : 1
                n.position.z = j == k ? 0.7 * e : -0.6 * (1 - e)
                n.childNodes.forEach { $0.renderingOrder = (j == k ? 10 : 0) + ($0.position.z > 0.1 ? 5 : 0) }
            case .lightLeak:
                // The photos swap under the brightest moment of the light.
                let q = Float(max(0, min(1, (v - 0.36) / 0.28)))
                n.opacity = j == k ? 1 : CGFloat(q)
                n.position.z = j == k ? 0 : 0.002
                n.childNodes.forEach { $0.renderingOrder = (j == k ? 0 : 10) + ($0.position.z > 0.1 ? 5 : 0) }
            default:
                // The next photo fades in over this one (drawn after it, a hair in front).
                n.opacity = j == k ? 1 : CGFloat(e)
                n.position.z = j == k ? 0 : 0.002
                n.childNodes.forEach { $0.renderingOrder = (j == k ? 0 : 10) + ($0.position.z > 0.1 ? 5 : 0) }
            }
        }
        let a = pose(k), b = pose(min(images.count - 1, k + 1))
        let x = a.x + (b.x - a.x) * e, y = a.y + (b.y - a.y) * e, d = a.d + (b.d - a.d) * e
        camera.position = SCNVector3(x, y, d)
        aim(SCNVector3(x * 0.35, y * 0.35, 0))
        camera.camera?.focusDistance = CGFloat(d - 0.45)
        if let leak = leakNode {
            // Warm film light: blooms of orange and rose burning across the frame, brightest mid-change.
            let i = Float(sin(.pi * v))
            leak.opacity = CGFloat(min(1, i * 1.25))
            leak.position = SCNVector3(-0.75 + 1.5 * Float(v), 0.09 * sin(Float(t)), -1.6)
            leak.eulerAngles.z = 0.4 * Float(v) - 0.2
        }
    }

    private var leakNode: SCNNode?
    private func buildLeak() {
        let img = UIGraphicsImageRenderer(size: CGSize(width: 1024, height: 1024)).image { c in
            let cs = CGColorSpaceCreateDeviceRGB()
            for (pt, r, col) in [(CGPoint(x: 380, y: 420), 520.0, UIColor(red: 1, green: 0.55, blue: 0.15, alpha: 1)),
                                 (CGPoint(x: 700, y: 650), 420.0, UIColor(red: 1, green: 0.25, blue: 0.35, alpha: 1)),
                                 (CGPoint(x: 560, y: 260), 300.0, UIColor(red: 1, green: 0.9, blue: 0.5, alpha: 1))] {
                let g = CGGradient(colorsSpace: cs, colors: [col.cgColor, col.withAlphaComponent(0).cgColor] as CFArray, locations: [0, 1])!
                c.cgContext.drawRadialGradient(g, startCenter: pt, startRadius: 0, endCenter: pt, endRadius: r, options: [])
            }
        }
        let plane = SCNPlane(width: 1.8, height: 1.8)
        let m = SCNMaterial(); m.diffuse.contents = img; m.lightingModel = .constant; m.blendMode = .screen
        m.readsFromDepthBuffer = false; m.writesToDepthBuffer = false
        plane.materials = [m]
        let n = SCNNode(geometry: plane); n.renderingOrder = 100; n.opacity = 0
        camera.addChildNode(n)
        leakNode = n
    }

    // MARK: Whoosh and Beat zoom — the photos hang one behind another down a dark tunnel of light streaks, and the
    // camera flies through each to the next (Whoosh glides with motion blur; Beat zoom punches through with a flash).

    private let tunnel = SCNNode()
    /// Room between photos: always more than the camera's resting distance, or the photo just passed would sit between
    /// the lens and the next one (it did on a tall 9:16 video, the default shape).
    private var gap: Float = 3.2
    private var tunnelRest: Float {
        let (w, h) = cardSize
        return Float(max(Double(h) / 0.8, Double(w) / 0.82 / Double(size.width / size.height)) / 2 / tan(20.0 * Double.pi / 180))
    }
    private func buildTunnel() {
        buildStudio()
        scene.rootNode.childNodes.filter { $0.geometry is SCNFloor }.forEach { $0.removeFromParentNode() }
        scene.background.contents = UIColor(red: 0.02, green: 0.02, blue: 0.04, alpha: 1)
        scene.rootNode.addChildNode(tunnel)
        let (w, h) = cardSize
        gap = max(3.2, tunnelRest + 1.2)
        for j in 0..<images.count {
            let c = slab(j, w: w, h: h, thick: 0.03)
            let side: Float = j % 2 == 0 ? 1 : -1
            c.position = SCNVector3(0.0, Float(h / 2), -Float(j) * gap)
            c.eulerAngles = SCNVector3(0, 0.06 * side, 0.03 * side)
            tunnel.addChildNode(c)
        }
        // Streaks of light along the walls, to feel the speed.
        var seed: UInt64 = 99
        func rnd() -> Float { seed = seed &* 6364136223846793005 &+ 1442695040888963407; return Float(seed >> 33) / Float(1 << 31) }
        let glow = SCNMaterial(); glow.lightingModel = .constant; glow.emission.contents = UIColor(red: 0.55, green: 0.75, blue: 1, alpha: 1)
        glow.diffuse.contents = UIColor.black
        let warm = SCNMaterial(); warm.lightingModel = .constant; warm.emission.contents = UIColor(red: 1, green: 0.7, blue: 0.4, alpha: 1)
        warm.diffuse.contents = UIColor.black
        for s in 0..<Int(Float(images.count) * 26) {
            let a = rnd() * 2 * .pi, r = 1.6 + rnd() * 1.4
            let len = 0.3 + rnd() * 1.4
            let b = SCNBox(width: 0.012, height: 0.012, length: CGFloat(len), chamferRadius: 0)
            b.materials = [s % 3 == 0 ? warm : glow]
            let n = SCNNode(geometry: b)
            n.position = SCNVector3(r * cos(a), Float(h / 2) + r * sin(a) * 0.8, 2 - rnd() * (Float(images.count) * gap + 4))
            tunnel.addChildNode(n)
        }
        let travel = SCNLight(); travel.type = .omni; travel.intensity = 260; travel.color = UIColor(red: 1, green: 0.96, blue: 0.9, alpha: 1)
        travel.attenuationStartDistance = 2; travel.attenuationEndDistance = 9
        let lamp = SCNNode(); lamp.light = travel; lamp.position = SCNVector3(-1.4, 1.6, 1.2); camera.addChildNode(lamp)
        camera.camera?.fieldOfView = 40
        camera.camera?.motionBlurIntensity = style == .whoosh ? 0.6 : 0.3
        camera.camera?.wantsDepthOfField = false
    }

    private func updateTunnel(_ p: Animate.Phase, t: Double) {
        let (_, h) = cardSize
        let k: Int, v: Double
        switch p { case .hold(let kk, _): k = kk; v = 0; case .move(let kk, let vv): k = kk; v = vv }
        let rest = tunnelRest
        // Whoosh glides (ease), Beat zoom punches (fast start, overshoot settle).
        let e: Float = style == .whoosh ? Float(Stage3D.ease(v)) : Float(1 - pow(1 - v, 4))
        let z = -(Float(k) + e) * gap + rest
        let wobble = Float(sin(t * 0.7) * 0.05)
        let roll = style == .whoosh ? Float(sin(.pi * v) * 0.35) : 0
        camera.position = SCNVector3(wobble, Float(h / 2) + Float(sin(.pi * v) * 0.25), z)
        aim(SCNVector3(0, Float(h / 2), z - rest), roll: roll)
        if style == .zoomPulse {
            flash = 0.7 * pow(max(0, 1 - abs(v - 0.35) * 4), 2)
            camera.camera?.fieldOfView = CGFloat(40 + 18 * sin(.pi * v))
        } else {
            camera.camera?.fieldOfView = CGFloat(40 + 22 * sin(.pi * v))
        }
    }

    // MARK: Slide — photo cards on a glossy floor: the next one slides in and pushes the last off the stage

    private func updateSlide(_ p: Animate.Phase, t: Double) {
        let (w, h) = cardSize
        cardA.childNodes.forEach { $0.removeFromParentNode() }; cardB.childNodes.forEach { $0.removeFromParentNode() }
        let k: Int, v: Double
        switch p { case .hold(let kk, _): k = kk; v = 0; case .move(let kk, let vv): k = kk; v = vv }
        let e = Float(Stage3D.ease(v))
        let push = Float(w) * 1.18
        let cur = slab(k, w: w, h: h, thick: 0.035)
        let lean = Float(sin(.pi * v))
        cur.position = SCNVector3(-push * e, Float(h / 2 + 0.02) + 0.06 * lean, -0.25 * lean)
        cur.eulerAngles = SCNVector3(0, 0.55 * e, -0.05 * lean)
        cardA.addChildNode(cur)
        if case .move = p {
            let next = slab(min(images.count - 1, k + 1), w: w, h: h, thick: 0.035)
            next.position = SCNVector3(push * (1 - e), Float(h / 2 + 0.02) + 0.06 * lean, -0.25 * lean)
            next.eulerAngles = SCNVector3(0, -0.55 * (1 - e), 0.05 * lean)
            cardB.addChildNode(next)
        }
        frameCamera(height: h, width: w, extra: 0.5 * Double(lean), t: t)
    }


    // MARK: Living surfaces — the photo as a finely divided sheet rebuilt every frame: it ripples like water, twists
    // into a vortex, opens through a glowing iris or heart, crumbles to dust, or tears apart into colour layers.

    private let surface = SCNNode()
    private var glowNode: SCNNode?

    /// One sheet: `cols`×`rows` cells over a w×h photo. `move` bends each point (u, v down → offset); `pick` says which
    /// photo each cell shows (0 this one, 1 the next, -1 none); `loose` gives every cell its own corners (for dust).
    private func sheet(w: Float, h: Float, cols: Int, rows: Int, a: SCNMaterial, b: SCNMaterial, loose: Bool = false,
                       cellMove: ((Float, Float) -> (SCNVector3, Float))? = nil,
                       move: (Float, Float) -> SCNVector3, pick: (Float, Float) -> Int) -> SCNGeometry {
        var verts: [SCNVector3] = [], uvs: [CGPoint] = [], norms: [SCNVector3] = []
        var ia: [Int32] = [], ib: [Int32] = []
        func pos(_ u: Float, _ v: Float) -> SCNVector3 {
            let d = move(u, v); return SCNVector3((u - 0.5) * w + d.x, (0.5 - v) * h + d.y, d.z)
        }
        func normal(_ p0: SCNVector3, _ p1: SCNVector3, _ p2: SCNVector3) -> SCNVector3 {
            let a = SCNVector3(p1.x - p0.x, p1.y - p0.y, p1.z - p0.z), b = SCNVector3(p2.x - p0.x, p2.y - p0.y, p2.z - p0.z)
            var n = SCNVector3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)
            let l = max(1e-6, sqrt(n.x * n.x + n.y * n.y + n.z * n.z)); n = SCNVector3(n.x / l, n.y / l, n.z / l)
            return n
        }
        if !loose {
            var grid = [SCNVector3](); grid.reserveCapacity((cols + 1) * (rows + 1))
            for r in 0...rows { for c in 0...cols { grid.append(pos(Float(c) / Float(cols), Float(r) / Float(rows))) } }
            for r in 0...rows { for c in 0...cols {
                let i = r * (cols + 1) + c
                let l = grid[r * (cols + 1) + max(0, c - 1)], rr = grid[r * (cols + 1) + min(cols, c + 1)]
                let up = grid[max(0, r - 1) * (cols + 1) + c], dn = grid[min(rows, r + 1) * (cols + 1) + c]
                verts.append(grid[i]); uvs.append(CGPoint(x: CGFloat(c) / CGFloat(cols), y: CGFloat(r) / CGFloat(rows)))
                norms.append(normal(grid[i], SCNVector3(grid[i].x + rr.x - l.x, grid[i].y + rr.y - l.y, grid[i].z + rr.z - l.z),
                                    SCNVector3(grid[i].x + up.x - dn.x, grid[i].y + up.y - dn.y, grid[i].z + up.z - dn.z)))
            } }
            for r in 0..<rows { for c in 0..<cols {
                let which = pick((Float(c) + 0.5) / Float(cols), (Float(r) + 0.5) / Float(rows))
                if which < 0 { continue }
                let i0 = Int32(r * (cols + 1) + c), i1 = i0 + 1, i2 = i0 + Int32(cols + 1), i3 = i2 + 1
                let q: [Int32] = [i0, i2, i1, i1, i2, i3]
                if which == 0 { ia += q } else { ib += q }
            } }
        } else {
            for r in 0..<rows { for c in 0..<cols {
                let u0 = Float(c) / Float(cols), v0 = Float(r) / Float(rows), u1 = Float(c + 1) / Float(cols), v1 = Float(r + 1) / Float(rows)
                let which = pick((u0 + u1) / 2, (v0 + v1) / 2)
                if which < 0 { continue }
                let (shift, scale) = cellMove?((u0 + u1) / 2, (v0 + v1) / 2) ?? (SCNVector3Zero, 1)
                if scale <= 0.01 { continue }
                let cx = ((u0 + u1) / 2 - 0.5) * w, cy = (0.5 - (v0 + v1) / 2) * h
                let base = Int32(verts.count)
                for (u, v) in [(u0, v0), (u1, v0), (u0, v1), (u1, v1)] {
                    let x = (u - 0.5) * w, y = (0.5 - v) * h
                    verts.append(SCNVector3(cx + (x - cx) * scale + shift.x, cy + (y - cy) * scale + shift.y, shift.z))
                    uvs.append(CGPoint(x: CGFloat(u), y: CGFloat(v))); norms.append(SCNVector3(0, 0, 1))
                }
                let q: [Int32] = [base, base + 2, base + 1, base + 1, base + 2, base + 3]
                if which == 0 { ia += q } else { ib += q }
            } }
        }
        let g = SCNGeometry(sources: [SCNGeometrySource(vertices: verts), SCNGeometrySource(normals: norms), SCNGeometrySource(textureCoordinates: uvs)],
                            elements: [SCNGeometryElement(indices: ia, primitiveType: .triangles), SCNGeometryElement(indices: ib, primitiveType: .triangles)])
        g.materials = [a, b]
        return g
    }

    private func sheetMaterial(_ j: Int, ratio: CGFloat, gloss: Bool) -> SCNMaterial {
        let m = SCNMaterial(); m.diffuse.contents = photo(j, ratio: ratio); m.lightingModel = .constant
        m.roughness.contents = gloss ? 0.12 : 0.45; m.metalness.contents = gloss ? 0.15 : 0; m.isDoubleSided = true
        return m
    }

    /** A flat glowing band through a closed loop of points. */
    static func ribbon(_ pts: [SCNVector3], width: Float, material: SCNMaterial) -> SCNGeometry {
        var v: [SCNVector3] = [], idx: [Int32] = []
        for i in 0..<pts.count {
            let a = pts[i], b = pts[(i + 1) % pts.count]
            let dx = b.x - a.x, dy = b.y - a.y, l = max(1e-5, sqrt(dx * dx + dy * dy))
            let nx = -dy / l * width / 2, ny = dx / l * width / 2
            let s = Int32(v.count)
            v += [SCNVector3(a.x - nx, a.y - ny, 0), SCNVector3(a.x + nx, a.y + ny, 0), SCNVector3(b.x - nx, b.y - ny, 0), SCNVector3(b.x + nx, b.y + ny, 0)]
            idx += [s, s + 2, s + 1, s + 1, s + 2, s + 3]
        }
        let g = SCNGeometry(sources: [SCNGeometrySource(vertices: v)], elements: [SCNGeometryElement(indices: idx, primitiveType: .triangles)])
        material.isDoubleSided = true
        g.materials = [material]
        return g
    }

    /** A heart outline (in a unit box, centred) for the Heart style's opening and its glowing rim. */
    private static func heartPath(_ s: CGFloat) -> UIBezierPath {
        let p = UIBezierPath()
        p.move(to: CGPoint(x: 0, y: -0.42 * s))
        p.addCurve(to: CGPoint(x: -0.5 * s, y: 0.18 * s), controlPoint1: CGPoint(x: -0.12 * s, y: -0.22 * s), controlPoint2: CGPoint(x: -0.5 * s, y: -0.12 * s))
        p.addCurve(to: CGPoint(x: 0, y: 0.2 * s), controlPoint1: CGPoint(x: -0.5 * s, y: 0.5 * s), controlPoint2: CGPoint(x: -0.08 * s, y: 0.48 * s))
        p.addCurve(to: CGPoint(x: 0.5 * s, y: 0.18 * s), controlPoint1: CGPoint(x: 0.08 * s, y: 0.48 * s), controlPoint2: CGPoint(x: 0.5 * s, y: 0.5 * s))
        p.addCurve(to: CGPoint(x: 0, y: -0.42 * s), controlPoint1: CGPoint(x: 0.5 * s, y: -0.12 * s), controlPoint2: CGPoint(x: 0.12 * s, y: -0.22 * s))
        p.close()
        return p
    }

    /// Where the wind has a speck of the photo that began at (u, v down), `progress` 0…1 through the change, and how big it
    /// still is (0 = gone). Pure, so what it does can be checked: every speck ends downwind and nothing is left behind.
    static func windblown(_ u: Float, _ v: Float, progress: Float, gust: Float, w: Float, h: Float) -> (SCNVector3, Float) {
        func hash(_ x: Float, _ y: Float) -> Float { let n = sin(x * 127.1 + y * 311.7) * 43758.5453; return n - floor(n) }
        func soft(_ x: Float, _ y: Float) -> Float {                          // smooth noise, so patches go together
            let xi = floor(x), yi = floor(y), xf = x - xi, yf = y - yi
            let a = xf * xf * (3 - 2 * xf), b = yf * yf * (3 - 2 * yf)
            let top = hash(xi, yi) * (1 - a) + hash(xi + 1, yi) * a, low = hash(xi, yi + 1) * (1 - a) + hash(xi + 1, yi + 1) * a
            return top * (1 - b) + low * b
        }
        let grit = hash(u * 91.7, v * 57.3), patch = soft(u * 5, v * 9)
        let lets = min(0.56, max(0, (1 - u) * 0.36 + patch * 0.22 + grit * 0.07 - 0.05))   // when this speck lets go
        let q = min(1, max(0, (progress - lets) / 0.44))
        guard q > 0 else { return (SCNVector3Zero, 1) }
        let carried = q * q * (1.6 - 0.6 * q)                                // slow to lift, then taken at speed
        let stream = sin(v * 11 + patch * 5 + gust * 2.4 - q * 3)            // the gust's own waves, shared by neighbours
        let x = (1.15 + 0.75 * patch + 0.35 * grit) * carried * w
        let y = (0.10 + 0.30 * patch) * carried * h + 0.13 * h * stream * q * q
        let z = 0.03 + (0.15 + 0.55 * grit) * carried
        let left = max(0, (q - 0.45) / 0.55)
        return (SCNVector3(x, y, z), (1 - 0.35 * min(1, q * 3)) * (1 - left * left * (3 - 2 * left)))
    }

    private func updateSurface(_ p: Animate.Phase, t: Double) {
        let (cw, ch) = cardSize
        let w = Float(cw), h = Float(ch)
        cardB.childNodes.forEach { $0.removeFromParentNode() }
        glowNode?.removeFromParentNode(); glowNode = nil
        let k: Int, v: Double
        switch p { case .hold(let kk, _): k = kk; v = 0; case .move(let kk, let vv): k = kk; v = vv }
        let nx = min(images.count - 1, k + 1)
        let fv = Float(v), e = Float(Stage3D.ease(v))
        let a = sheetMaterial(k, ratio: cw / ch, gloss: style == .ripple), b = sheetMaterial(nx, ratio: cw / ch, gloss: style == .ripple)
        let aspect = w / h
        func dist(_ u: Float, _ vv: Float, _ cu: Float = 0.5, _ cv: Float = 0.5) -> Float { sqrt(pow((u - cu) * aspect, 2) + pow(vv - cv, 2)) * h }
        var geo: SCNGeometry
        switch style {
        case .ripple:
            // Water: a ring of waves spreads from where the drop lands; inside the ring, the next photo.
            let R = fv * 1.35 * max(w, h), amp: Float = 0.09 * (1 - 0.5 * fv)
            let idle = Float(0.012 * sin(t * 1.3))
            geo = sheet(w: w, h: h, cols: 90, rows: 120, a: a, b: b, move: { u, vv in
                let d = dist(u, vv, 0.5, 0.45)
                let wave = v > 0 ? amp * sin(16 * (d - R)) * exp(-4.5 * abs(d - R)) + 0.02 * sin(30 * d - Float(t) * 6) * exp(-2 * d) * fv : idle * sin(6 * d - Float(t) * 2)
                return SCNVector3(0, 0, wave)
            }, pick: { u, vv in v > 0 && dist(u, vv, 0.5, 0.45) < R ? 1 : 0 })
        case .swirl:
            // A vortex: the photo twists and sinks into a funnel, and comes back up as the next one.
            let s = Float(sin(.pi * v)), rmax = 0.62 * sqrt(w * w + h * h)
            geo = sheet(w: w, h: h, cols: 80, rows: 110, a: a, b: b, move: { u, vv in
                let x = (u - 0.5) * w, y = (0.5 - vv) * h
                let rr = sqrt(x * x + y * y), f = max(0, 1 - rr / rmax)
                let ang = s * 7 * f * f
                let nxp = x * cos(ang) - y * sin(ang), nyp = x * sin(ang) + y * cos(ang)
                return SCNVector3(nxp - x, nyp - y, -1.1 * s * f * f)
            }, pick: { _, _ in v >= 0.5 ? 1 : 0 })
        case .iris, .heart:
            // The photo opens from the middle through a shape whose rim glows; the next photo waits just behind.
            let next = slab(nx, w: cw, h: ch, thick: 0.02); next.position = SCNVector3(0, Float(ch / 2 + 0.02), -0.012 - 0.11 * (1 - e))
            if v > 0 { cardB.addChildNode(next) }
            let scale = e * 2.3 * max(w, h)
            let heart = Stage3D.heartPath(1)
            geo = sheet(w: w, h: h, cols: 120, rows: 160, a: a, b: b, move: { _, _ in SCNVector3Zero }, pick: { u, vv in
                guard v > 0 else { return 0 }
                if self.style == .iris { return dist(u, vv) < scale * 0.5 ? -1 : 0 }
                let x = CGFloat((u - 0.5) * w / max(0.001, scale)), y = CGFloat((0.52 - vv) * h / max(0.001, scale))
                return heart.contains(CGPoint(x: x, y: y)) ? -1 : 0
            })
            if v > 0 && v < 1 {
                let glow = SCNMaterial(); glow.lightingModel = .constant
                let rimColor = style == .heart ? UIColor(red: 1, green: 0.42, blue: 0.62, alpha: 1) : UIColor(red: 1, green: 0.88, blue: 0.6, alpha: 1)
                glow.diffuse.contents = rimColor; glow.emission.contents = rimColor
                let rim: SCNNode
                if style == .iris {
                    let tor = SCNTorus(ringRadius: CGFloat(scale * 0.5), pipeRadius: 0.018); tor.materials = [glow]
                    rim = SCNNode(geometry: tor); rim.eulerAngles.x = .pi / 2
                    rim.position = SCNVector3(0, h / 2 + 0.02, 0.02)
                } else {
                    // Trace the heart's edge: from the middle, outward along each direction until leaving it.
                    let unit = Stage3D.heartPath(1)
                    var pts: [SCNVector3] = []
                    for i in 0..<120 {
                        let th = Double(i) / 120 * 2 * .pi
                        var lo = 0.0, hi = 1.0
                        for _ in 0..<18 { let m = (lo + hi) / 2; if unit.contains(CGPoint(x: cos(th) * m, y: sin(th) * m)) { lo = m } else { hi = m } }
                        pts.append(SCNVector3(Float(cos(th) * lo) * scale, Float(sin(th) * lo) * scale, 0))
                    }
                    rim = SCNNode(geometry: Stage3D.ribbon(pts, width: 0.05, material: glow))
                    rim.position = SCNVector3(0, h / 2 + 0.02 - 0.02 * h, 0.03)
                }
                cardB.addChildNode(rim)
            }
        case .dust:
            // Wind from the left: it strips the photo from its downwind edge back, in ragged tongues, and carries the
            // specks off to the right in long streams that lift and curl. Neighbours fly together, so it reads as
            // sand in a gust, not as static. The next photo is uncovered behind.
            let next = slab(nx, w: cw, h: ch, thick: 0.02); next.position = SCNVector3(0, Float(ch / 2 + 0.02), -0.012 - 0.13 * (1 - e))
            if v > 0 { cardB.addChildNode(next) }
            let gust = Float(t)
            geo = sheet(w: w, h: h, cols: 110, rows: 146, a: a, b: b, loose: true, cellMove: { u, vv in
                guard fv > 0 else { return (SCNVector3Zero, 1) }
                return Stage3D.windblown(u, vv, progress: fv, gust: gust, w: w, h: h)
            }, move: { _, _ in SCNVector3Zero }, pick: { _, _ in 0 })
        default:
            // Glitch: the picture tears into slices that jump sideways, with the next photo flickering through.
            let k2 = Float(sin(.pi * v))
            func hash(_ x: Float) -> Float { let y = sin(x * 12.9898) * 43758.5453; return y - floor(y) }
            let tick = Float(Int(t * 18))
            geo = sheet(w: w, h: h, cols: 2, rows: 40, a: a, b: b, loose: true, cellMove: { u, vv in
                let row = floor(vv * 40)
                let jump = hash(row + tick) > 0.6 ? (hash(row * 3 + tick) - 0.5) * 0.5 * k2 : 0
                return (SCNVector3(jump * w, 0, hash(row + tick * 7) * 0.12 * k2), 1.0)
            }, move: { _, _ in SCNVector3Zero }, pick: { u, vv in
                let row = floor(vv * 40)
                let flip = hash(row * 5 + tick + floor(u * 2)) < k2 * 0.45
                return (v >= 0.5) != flip ? 1 : 0
            })
            camera.camera?.colorFringeStrength = CGFloat(4 * k2); camera.camera?.colorFringeIntensity = CGFloat(k2)
        }
        let node = SCNNode(geometry: geo); node.castsShadow = true
        node.position = SCNVector3(0, h / 2 + 0.02, 0)
        surface.childNodes.forEach { $0.removeFromParentNode() }
        surface.addChildNode(node)
        frameCamera(height: ch, width: cw, extra: style == .swirl ? 0.4 * Double(sin(.pi * v)) : 0.15 * Double(sin(.pi * v)), t: t)
    }

    // MARK: Scanner — the photo lies on a flatbed's glass; a bright light bar sweeps under it, leaving the next photo

    private let bed = SCNNode()
    private func buildScanner() {
        buildStudio()
        let (cw, ch) = cardSize
        let body = SCNBox(width: cw + 0.36, height: 0.12, length: ch + 0.5, chamferRadius: 0.04)
        let bm = SCNMaterial(); bm.diffuse.contents = UIColor(white: 0.16, alpha: 1); bm.lightingModel = .physicallyBased; bm.roughness.contents = 0.35; bm.metalness.contents = 0.4
        body.materials = [bm]
        let b = SCNNode(geometry: body); b.position = SCNVector3(0, 0.06, 0); b.castsShadow = true
        scene.rootNode.addChildNode(b)
        scene.rootNode.addChildNode(bed)
    }

    private func updateScanner(_ p: Animate.Phase, t: Double) {
        let (cw, ch) = cardSize
        let w = Float(cw), h = Float(ch)
        bed.childNodes.forEach { $0.removeFromParentNode() }
        let k: Int, v: Double
        switch p { case .hold(let kk, _): k = kk; v = 0; case .move(let kk, let vv): k = kk; v = vv }
        let nx = min(images.count - 1, k + 1)
        let barV = Float(v) * 1.08 - 0.04                    // the bar's place, top to bottom of the photo
        let a = sheetMaterial(k, ratio: cw / ch, gloss: false), b = sheetMaterial(nx, ratio: cw / ch, gloss: false)
        let geo = sheet(w: w, h: h, cols: 1, rows: 200, a: a, b: b, move: { _, _ in SCNVector3Zero }, pick: { _, vv in v > 0 && vv < barV ? 1 : 0 })
        let photoNode = SCNNode(geometry: geo); photoNode.eulerAngles.x = -.pi / 2; photoNode.position = SCNVector3(0, 0.125, 0)
        bed.addChildNode(photoNode)
        if v > 0 && v < 1 {
            let bar = SCNBox(width: cw + 0.2, height: 0.02, length: 0.05, chamferRadius: 0.01)
            let gm = SCNMaterial(); gm.lightingModel = .constant; gm.diffuse.contents = UIColor.black
            gm.emission.contents = UIColor(red: 0.75, green: 1, blue: 0.85, alpha: 1); gm.diffuse.contents = UIColor(red: 0.75, green: 1, blue: 0.85, alpha: 1)
            bar.materials = [gm]
            let bn = SCNNode(geometry: bar); bn.position = SCNVector3(0, 0.13, -h / 2 + barV * h)
            bed.addChildNode(bn)
        }
        let vfov = 34.0 * Double.pi / 180
        let need = max(Double(ch) / 0.8, Double(cw) / 0.82 / Double(size.width / size.height))
        let dist = need / 2 / tan(vfov / 2)
        let drift = 0.05 * sin(t * 0.5)
        camera.position = SCNVector3(Float(drift), Float(dist * 0.9), Float(dist * 0.42))
        aim(SCNVector3(0, 0.12, 0.02))
        camera.camera?.focusDistance = CGFloat(dist)
    }

    // MARK: textures

    /// The picture as full-colour RGB. A picture with only greys can come out as a one-channel image, which becomes a
    /// one-channel sRGB texture some GPUs don't support (black-and-white photos, scans, text).
    static func rgb(_ img: UIImage) -> UIImage {
        guard let cg = img.cgImage else { return img }
        if cg.colorSpace?.model == .rgb && cg.bitsPerPixel >= 24 { return img }
        guard let ctx = CGContext(data: nil, width: cg.width, height: cg.height, bitsPerComponent: 8, bytesPerRow: 0,
                                  space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return img }
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: cg.width, height: cg.height))
        return ctx.makeImage().map { UIImage(cgImage: $0, scale: img.scale, orientation: img.imageOrientation) } ?? img
    }

    static func gradient(top: UIColor, bottom: UIColor) -> UIImage {
        let s = CGSize(width: 8, height: 256)
        return UIGraphicsImageRenderer(size: s).image { c in
            let g = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: [top.cgColor, bottom.cgColor] as CFArray, locations: [0, 1])!
            c.cgContext.drawLinearGradient(g, start: .zero, end: CGPoint(x: 0, y: s.height), options: [])
        }
    }

    /// Wood: a walnut tabletop — fibres along the grain, darker growth bands that wander. Drawn pixel by pixel in
    /// sRGB (a Core Image version came out pale grey once lit). Made once per scene.
    static func wood() -> UIImage {
        let n = 512
        var px = [UInt8](repeating: 255, count: n * n * 4)
        var rng = SystemRandomNumberGenerator()
        let rows = (0..<n).map { _ in Float.random(in: 0...1, using: &rng) }
        for y in 0..<n {
            let f = (rows[y] + rows[(y + 1) % n] + rows[(y + n - 1) % n]) / 3
            for x in 0..<n {
                let band = 0.5 + 0.5 * sin(Float(y) * 0.045 + 3 * sin(Float(x) * 0.006 + Float(y) * 0.002))
                let g = min(1, max(0, 0.55 + 0.25 * f + 0.2 * band + 0.06 * (Float.random(in: 0...1, using: &rng) - 0.5)))
                let o = (y * n + x) * 4
                px[o] = UInt8(255 * (0.60 * g + 0.04)); px[o + 1] = UInt8(255 * (0.40 * g + 0.02)); px[o + 2] = UInt8(255 * (0.25 * g + 0.01))
            }
        }
        let ctx = CGContext(data: &px, width: n, height: n, bitsPerComponent: 8, bytesPerRow: n * 4,
                            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)
        guard let cg = ctx?.makeImage() else { return UIImage() }
        return UIImage(cgImage: cg)
    }

    /// The side of a block of paper: fine lines, one per sheet.
    static func pageEdges() -> UIImage {
        UIGraphicsImageRenderer(size: CGSize(width: 64, height: 256)).image { c in
            UIColor(red: 0.95, green: 0.94, blue: 0.91, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 64, height: 256))
            for y in stride(from: 0, to: 256, by: 3) {
                UIColor(white: 0.70 + 0.12 * CGFloat(y % 7) / 7, alpha: 0.55).setFill(); c.fill(CGRect(x: 0, y: y, width: 64, height: 1))
            }
        }
    }

    /// The hand holding the flipbook (a cut-out photo bundled with the app). nil when it isn't bundled.
    static func handImage() -> UIImage? { UIImage(named: "flipbook-hand") }
}

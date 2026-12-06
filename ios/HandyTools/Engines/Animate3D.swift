import SceneKit
import UIKit
import CoreImage

/// Real 3D for Animate (6 Dec, Manan: "We are asking for 3D cube to be rendered like an actual 3D cube, not just the
/// effect" — and the flipbook "like a hand on top of a stack of cards, the images being flipped"). Each style here is an
/// actual scene drawn by Apple's 3D renderer on the phone: a camera, lights, soft shadows, solid objects with thickness.
/// Free, on device, nothing uploaded. The 2D painter keeps every other style until it moves here too.
final class Stage3D {
    static func handles(_ s: Animate.Style) -> Bool { [.cube, .flipbook, .cardFlip, .doors, .carousel, .polaroid].contains(s) }

    let style: Animate.Style
    let images: [UIImage]
    let size: CGSize
    private let scene = SCNScene()
    private let renderer: SCNRenderer
    private let camera = SCNNode()
    private var textures: [Int: UIImage] = [:]

    init?(style: Animate.Style, images: [UIImage], size: CGSize) {
        guard Stage3D.handles(style), let device = MTLCreateSystemDefaultDevice() else { return nil }
        self.style = style; self.images = images; self.size = size
        renderer = SCNRenderer(device: device, options: nil)
        renderer.scene = scene
        renderer.autoenablesDefaultLighting = false
        camera.camera = SCNCamera()
        camera.camera?.wantsHDR = true
        // Fixed exposure: every frame of a video is lit the same (auto exposure drifts per snapshot and blew bright scenes out).
        camera.camera?.wantsExposureAdaptation = false
        camera.camera?.exposureOffset = -0.35
        camera.camera?.bloomThreshold = 0.9
        camera.camera?.bloomIntensity = 0.25
        camera.camera?.vignettingIntensity = 0.35
        camera.camera?.vignettingPower = 0.8
        scene.rootNode.addChildNode(camera)
        renderer.pointOfView = camera
        switch style {
        case .cube: buildCube()
        case .cardFlip, .doors: buildStudio(); buildCards()
        case .carousel: buildStudio(); buildCarousel()
        case .polaroid: buildPolaroids()
        default: buildFlipbook()
        }
    }

    /// One frame, drawn into the encoder's y-up context.
    func draw(frame i: Int, timeline tl: Animate.Timeline, in ctx: CGContext) {
        let t = Double(i) / Double(tl.fps)
        let ph = Animate.phase(frame: i, in: tl)
        switch style {
        case .cube: updateCube(ph, t: t)
        case .cardFlip: updateCardFlip(ph, t: t)
        case .doors: updateDoors(ph, t: t)
        case .carousel: updateCarousel(ph, t: t)
        case .polaroid: updatePolaroids(ph, t: t, tl: tl)
        default: updateFlipbook(ph, t: t)
        }
        let img = renderer.snapshot(atTime: t, with: size, antialiasingMode: .multisampling4X)
        guard let cg = img.cgImage else { return }
        // The encoder's context is y-up, like CGImage drawing itself, so the snapshot goes in as it is.
        ctx.draw(cg, in: CGRect(origin: .zero, size: size))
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
        textures[key] = img
        return img
    }

    private func light(_ type: SCNLight.LightType, _ intensity: CGFloat, color: UIColor = .white, at p: SCNVector3, look: SCNVector3 = SCNVector3Zero, shadows: Bool = false) {
        let l = SCNLight(); l.type = type; l.intensity = intensity; l.color = color
        if shadows {
            l.castsShadow = true; l.shadowMode = .deferred; l.shadowRadius = 10; l.shadowSampleCount = 16
            l.shadowColor = UIColor(white: 0, alpha: 0.55); l.shadowMapSize = CGSize(width: 2048, height: 2048)
            if type == .spot { l.spotOuterAngle = 70; l.spotInnerAngle = 30 }
            l.zNear = 0.1; l.zFar = 20
        }
        let n = SCNNode(); n.light = l; n.position = p
        if type != .ambient { n.look(at: look) }
        scene.rootNode.addChildNode(n)
    }

    static func ease(_ t: Double) -> Double { t * t * (3 - 2 * t) }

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
            let m = SCNMaterial(); m.lightingModel = .physicallyBased
            m.roughness.contents = 0.38; m.metalness.contents = 0.0
            return m
        }
        cubeMats[4].diffuse.contents = UIColor(white: 0.92, alpha: 1); cubeMats[5].diffuse.contents = UIColor(white: 0.9, alpha: 1)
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
        camera.look(at: SCNVector3(0, Float(cubeDims.h * 0.5), 0))
        camera.camera?.focusDistance = CGFloat(r)
    }

    // MARK: Flipbook — a real block of paper on a wooden table, held at the corner, each page curling over

    private var pageW: Float = 1, pageD: Float = 1
    private let block = SCNNode()
    private let pages = SCNNode()
    private let spine: Float = -0.5
    private var handNode: SCNNode?

    private func buildFlipbook() {
        let a = Float(min(1.5, max(0.62, aspect)))
        pageW = 1.0; pageD = pageW / a
        // The table: warm wood with grain, under a soft key light.
        let table = SCNNode(geometry: SCNPlane(width: 9, height: 9))
        table.eulerAngles.x = -.pi / 2
        let tm = SCNMaterial(); tm.diffuse.contents = Stage3D.wood(); tm.diffuse.wrapS = .repeat; tm.diffuse.wrapT = .repeat
        tm.diffuse.contentsTransform = SCNMatrix4MakeScale(2, 2, 1)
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
        scene.lightingEnvironment.intensity = 0.45
        light(.spot, 1050, color: UIColor(red: 1, green: 0.95, blue: 0.86, alpha: 1), at: SCNVector3(1.3, 3.4, 2.2), look: SCNVector3(-0.1, 0, 0), shadows: true)
        light(.omni, 220, color: UIColor(red: 1, green: 0.93, blue: 0.85, alpha: 1), at: SCNVector3(-2.2, 1.6, 0.8))
        light(.ambient, 90, color: UIColor(red: 1, green: 0.9, blue: 0.8, alpha: 1), at: SCNVector3Zero)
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

    /// The bent page: `angle` 0 lies flat on the stack, π lies flat on the left; `curl` bends the free edge more.
    private func pageNode(_ j: Int, angle: Double, curl: Double, y0: Float) -> SCNNode {
        let S = 36
        let dw = pageW / Float(S)
        var xs: [Float] = [spine], ys: [Float] = [y0], th: [Float] = []
        for k in 0..<S {
            let u = (Double(k) + 0.5) / Double(S)
            let a = Float(angle + curl * pow(u, 1.6))
            th.append(a)
            xs.append(xs[k] + cos(a) * dw); ys.append(ys[k] + sin(a) * dw)
        }
        th.append(th.last ?? 0)
        func geometry(front: Bool) -> SCNGeometry {
            var v: [SCNVector3] = [], n: [SCNVector3] = [], uv: [CGPoint] = [], idx: [Int32] = []
            for k in 0...S {
                let nx = -sin(th[k]) * (front ? 1 : -1), ny = cos(th[k]) * (front ? 1 : -1)
                let u = CGFloat(k) / CGFloat(S)
                let lift: Float = front ? 0.0006 : -0.0006
                v.append(SCNVector3(xs[k] + nx * lift, ys[k] + ny * lift, -pageD / 2)); n.append(SCNVector3(nx, ny, 0)); uv.append(CGPoint(x: front ? u : 1 - u, y: 0))
                v.append(SCNVector3(xs[k] + nx * lift, ys[k] + ny * lift, pageD / 2)); n.append(SCNVector3(nx, ny, 0)); uv.append(CGPoint(x: front ? u : 1 - u, y: 1))
            }
            for k in 0..<S {
                let a = Int32(2 * k), b = a + 1, c = a + 2, d = a + 3
                if front { idx += [a, b, c, c, b, d] } else { idx += [a, c, b, c, d, b] }
            }
            let g = SCNGeometry(sources: [SCNGeometrySource(vertices: v), SCNGeometrySource(normals: n), SCNGeometrySource(textureCoordinates: uv)],
                                elements: [SCNGeometryElement(indices: idx, primitiveType: .triangles)])
            let m = SCNMaterial(); m.lightingModel = .physicallyBased; m.roughness.contents = 0.85
            m.diffuse.contents = front ? photo(j, ratio: CGFloat(pageW / pageD), long: 900, paper: true) : UIColor(red: 0.94, green: 0.93, blue: 0.9, alpha: 1)
            g.materials = [m]
            return g
        }
        let node = SCNNode()
        let f = SCNNode(geometry: geometry(front: true)); f.castsShadow = true
        let b = SCNNode(geometry: geometry(front: false)); b.castsShadow = true
        node.addChildNode(f); node.addChildNode(b)
        return node
    }

    private func updateFlipbook(_ p: Animate.Phase, t: Double) {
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
        // The next page waits on top of the stack; the one turning now curls over it; the last few lie fanned on the left.
        if k + 1 < n || n == 1 { pages.addChildNode(pageNode(min(n - 1, k + 1), angle: 0.0, curl: 0, y0: top)) }
        if case .hold = p { pages.addChildNode(pageNode(k, angle: 0.0, curl: 0, y0: top + 0.0015)) }
        for (i, back) in [3, 2, 1].enumerated() where k - back >= 0 {
            pages.addChildNode(pageNode(k - back, angle: .pi - 0.10 - 0.05 * Double(2 - i) - 0.03 * sin(t * 2 + Double(i)), curl: -0.08, y0: top + 0.002 * Float(i + 1)))
        }
        if case .move = p {
            let e = Stage3D.ease(v)
            pages.addChildNode(pageNode(k, angle: e * (.pi - 0.14), curl: sin(.pi * v) * 0.95, y0: top + 0.003))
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
        camera.look(at: target)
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
        let front = mat(border ? polaroidPrint(j, w: w, h: h) : photo(j, ratio: w / h))
        let backM = back.map { mat(photo($0, ratio: w / h)) } ?? edge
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
        camera.look(at: SCNVector3(0, Float(h / 2 + 0.05), 0))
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
            let m = SCNMaterial(); m.diffuse.contents = img; m.lightingModel = .physicallyBased; m.roughness.contents = 0.45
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
        camera.look(at: SCNVector3(0, Float(h * 0.42), Float(r)))
        camera.camera?.focusDistance = CGFloat(dist - r)
    }

    // Polaroid stack: prints drop onto a wooden table, spinning a little, each landing at its own angle with a shadow.
    private let pile = SCNNode()
    private func buildPolaroids() {
        let table = SCNNode(geometry: SCNPlane(width: 12, height: 12))
        table.eulerAngles.x = -.pi / 2
        let tm = SCNMaterial(); tm.diffuse.contents = Stage3D.wood(); tm.diffuse.wrapS = .repeat; tm.diffuse.wrapT = .repeat
        tm.diffuse.contentsTransform = SCNMatrix4MakeScale(2.5, 2.5, 1); tm.lightingModel = .physicallyBased; tm.roughness.contents = 0.55
        table.geometry?.materials = [tm]
        scene.rootNode.addChildNode(table)
        scene.rootNode.addChildNode(pile)
        scene.background.contents = UIColor(red: 0.3, green: 0.2, blue: 0.13, alpha: 1)
        scene.lightingEnvironment.contents = Stage3D.gradient(top: .white, bottom: UIColor(red: 0.5, green: 0.36, blue: 0.25, alpha: 1))
        light(.spot, 1700, color: UIColor(red: 1, green: 0.95, blue: 0.86, alpha: 1), at: SCNVector3(-1.8, 5, 1.6), look: SCNVector3(0, 0, 0), shadows: true)
        light(.ambient, 170, color: UIColor(red: 1, green: 0.9, blue: 0.8, alpha: 1), at: SCNVector3Zero)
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
        textures[key] = img
        return img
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
        camera.look(at: SCNVector3(0, 0, 0.02))
        camera.camera?.focusDistance = CGFloat(dist)
    }

    // MARK: textures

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
                px[o] = UInt8(255 * (0.50 * g + 0.04)); px[o + 1] = UInt8(255 * (0.31 * g + 0.02)); px[o + 2] = UInt8(255 * (0.18 * g + 0.01))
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

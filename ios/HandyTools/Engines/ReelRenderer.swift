import AVFoundation
import CoreImage
import UIKit

/// Plays and saves an edit from ReelDirector (25 Dec rebuild), for the reel and the trailer alike. The shots go on two
/// picture tracks taking turns, so a transition can show both at once; one compositor draws every frame from the plan
/// (the reframing that keeps faces in, each shot's motion, the transitions, the style's colour, titles, cards and the
/// ending). The same composition plays live as the preview and is saved once at full quality with the phone's
/// hardware encoder — no second pass.
enum ReelRenderer {
    /// A card drawn instead of a shot (the trailer's title cards): black, with big words that animate in.
    struct Card: Sendable, Equatable {
        enum Kind: Sendable { case line, title, end }
        var span: ClosedRange<Double>
        var text: String
        var kind: Kind
    }

    /// Everything the compositor needs, built once.
    final class Scene: @unchecked Sendable {
        let plan: ReelDirector.Plan
        let style: ReelStyle
        let size: CGSize
        let turns: [CGImagePropertyOrientation]
        let uprights: [CGSize]
        let crops: [CGRect]
        let cards: [Card]
        let trackOf: [CMPersistentTrackID]
        let titleImage: CIImage?
        let endImage: CIImage?
        let titleY: CGFloat
        let letterbox: Bool
        let cardImages: [CIImage?]
        /// Shots whose faces are too big for the reel's shape: shown whole over a soft, blurred copy of themselves.
        let fitWhole: [Bool]
        init(plan: ReelDirector.Plan, style: ReelStyle, size: CGSize, sources: [ReelAnalyzer.Source], trackOf: [CMPersistentTrackID],
             title: String?, endText: String?, cards: [Card], letterbox: Bool) {
            self.plan = plan; self.style = style; self.size = size; self.trackOf = trackOf; self.cards = cards; self.letterbox = letterbox
            turns = sources.map { FunnyMoment.orientation($0.transform) }
            uprights = sources.map(\.upright)
            crops = plan.shots.map { s in
                let up = sources.indices.contains(s.clip) ? sources[s.clip].upright : size
                return ReelDirector.crop(source: up, out: letterbox ? CGSize(width: size.width, height: size.width / 2.39) : size,
                                         focus: s.focus, faces: s.faces, zoom: 1)
            }
            let outShape = letterbox ? CGSize(width: size.width, height: size.width / 2.39) : size
            fitWhole = plan.shots.map { s in
                guard let f = s.faces, sources.indices.contains(s.clip) else { return false }
                let up = sources[s.clip].upright
                let c = ReelDirector.crop(source: up, out: outShape, focus: s.focus, faces: nil, zoom: 1)
                return f.width * up.width * 1.1 > c.width || f.height * up.height * 1.1 > c.height
            }
            let fontSide = min(size.width, size.height)
            titleImage = title.flatMap { ReelRenderer.words($0, style: style, side: fontSide, big: true) }
            endImage = endText.flatMap { ReelRenderer.words($0, style: style, side: fontSide, big: false) }
            // Titles go in the lower third, unless the opening shot's faces are there; then near the top.
            let f0 = plan.shots.first?.focus.y ?? 0.4
            titleY = f0 > 0.55 ? size.height * 0.80 : size.height * 0.22
            cardImages = cards.map { c in
                ReelRenderer.cardWords(c.text, kind: c.kind, size: size)
            }
        }
    }

    // MARK: building

    struct Built {
        let composition: AVMutableComposition
        let video: AVMutableVideoComposition
        let audio: AVMutableAudioMix
        let scene: Scene
        let seconds: Double
    }

    /// The composition for `plan`: the shots on two tracks, the music (`music`, a sound file) under it all, the clips'
    /// own sound (quietly) under shots at normal speed, louder where they laugh or cheer, with the music dipping there.
    static func build(plan: ReelDirector.Plan, sources: [ReelAnalyzer.Source], style: ReelStyle, size: CGSize, music: URL?,
                      title: String?, endText: String?, cards: [Card] = [], letterbox: Bool = false, clipSound: Double = 0.2) async -> Built? {
        let comp = AVMutableComposition()
        guard let ta = comp.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid),
              let tb = comp.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid) else { return nil }
        let tracks = [ta, tb]
        let ts: (Double) -> CMTime = { CMTime(seconds: $0, preferredTimescale: 60_000) }
        var trackOf: [CMPersistentTrackID] = []
        var cursors = [CMTime.zero, CMTime.zero]
        let shots = plan.shots
        var clipAudio: AVMutableCompositionTrack?
        var loudSpans: [(ClosedRange<Double>, Double)] = []
        for (i, s) in shots.enumerated() {
            let k = i % 2
            trackOf.append(tracks[k].trackID)
            guard sources.indices.contains(s.clip) else { continue }
            let src = sources[s.clip], len = src.facts.length
            let pre = s.overlap / 2
            let last = i == shots.count - 1
            let post = last ? max(0, min(1.6, plan.total - s.end)) : (i + 1 < shots.count ? shots[i + 1].overlap / 2 : 0)
            // The pieces of clip this shot plays, each (where, how much, how long on screen).
            var segs: [(Double, Double, Double)] = []
            let first = s.pieces.first.map { $0.source / max(0.01, $0.lasts) } ?? 1
            if pre > 0.001 {
                let need = pre * first, have = min(need, s.from)
                if have > 0.04 { segs.append((s.from - have, have, pre)) } else { segs.append((s.from, min(len - s.from, max(0.05, need)), pre)) }
            }
            var at = s.from
            for p in s.pieces {
                let src = min(p.source, max(0.04, len - at))
                segs.append((min(at, max(0, len - src)), src, p.lasts)); at += p.source
            }
            if post > 0.001 {
                let speed = last ? 0.5 : (s.pieces.last.map { $0.source / max(0.01, $0.lasts) } ?? 1)
                let need = post * speed, have = min(need, len - at)
                if have > 0.04 { segs.append((at, have, post)) } else { segs.append((max(0, len - 0.1), min(0.1, len), post)) }
            }
            var place = ts(s.start - pre)
            if CMTimeCompare(place, cursors[k]) < 0 { place = cursors[k] }
            if CMTimeCompare(place, cursors[k]) > 0 { tracks[k].insertEmptyTimeRange(CMTimeRange(start: cursors[k], end: place)) }
            for (from, dur, lasts) in segs where dur > 0.001 && lasts > 0.001 {
                let start = CMTimeAdd(tracks[k].timeRange.start, tracks[k].timeRange.duration)
                do { try tracks[k].insertTimeRange(CMTimeRange(start: ts(from), duration: ts(dur)), of: src.video, at: start) }
                catch { BeatReel.problem("shot \(i) from clip \(s.clip) at \(from)s couldn't be cut: \(error.localizedDescription)"); continue }
                if abs(dur - lasts) > 0.002 { tracks[k].scaleTimeRange(CMTimeRange(start: start, duration: ts(dur)), toDuration: ts(lasts)) }
            }
            cursors[k] = CMTimeAdd(tracks[k].timeRange.start, tracks[k].timeRange.duration)

            // The clip's own sound under shots that play at normal speed (slowed sound is never kept).
            if clipSound > 0, let a = src.audio, !src.facts.photo, s.pieces.count == 1, abs(s.pieces[0].source - s.pieces[0].lasts) < 0.01 {
                if clipAudio == nil { clipAudio = comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid) }
                let dur = min(s.duration, len - s.from)
                if dur > 0.1, (try? clipAudio?.insertTimeRange(CMTimeRange(start: ts(s.from), duration: ts(dur)), of: a, at: ts(s.start))) != nil {
                    let loud = src.facts.looks.filter { $0.t >= s.from && $0.t <= s.from + dur }.map(\.loud).max() ?? 0
                    loudSpans.append((s.start...(s.start + dur), loud))
                }
            }
        }
        guard ta.timeRange.duration.seconds > 0 else { BeatReel.problem("nothing could be cut from \(sources.count) clips"); return nil }

        // The music.
        var musicTrack: AVMutableCompositionTrack?
        if let music {
            let ma = AVURLAsset(url: music)
            if let mt = try? await ma.loadTracks(withMediaType: .audio).first,
               let ct = comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid) {
                let have = (try? await mt.load(.timeRange).duration.seconds) ?? plan.total
                do { try ct.insertTimeRange(CMTimeRange(start: .zero, duration: ts(min(have, plan.total))), of: mt, at: .zero); musicTrack = ct }
                catch { comp.removeTrack(ct); BeatReel.problem("the music couldn't be laid in: \(error.localizedDescription)") }
            }
            withExtendedLifetime(ma) {}
        }
        let mix = AVMutableAudioMix()
        var params: [AVMutableAudioMixInputParameters] = []
        let fadeOut = min(1.6, plan.total * 0.2)
        // Ramps on one track must never overlap (AVFoundation throws), so they are collected, sorted and any that would
        // run into the one before are left out.
        func ramps(_ p: AVMutableAudioMixInputParameters, _ list: [(from: Float, to: Float, at: Double, len: Double)]) {
            var end = -1.0
            for r in list.sorted(by: { $0.at < $1.at }) where r.len > 0.001 && r.at >= end + 0.001 && r.at + r.len <= plan.total + 0.001 {
                p.setVolumeRamp(fromStartVolume: r.from, toEndVolume: r.to, timeRange: CMTimeRange(start: ts(r.at), duration: ts(r.len)))
                end = r.at + r.len
            }
        }
        if let musicTrack {
            let p = AVMutableAudioMixInputParameters(track: musicTrack)
            var list: [(from: Float, to: Float, at: Double, len: Double)] = [(0, 1, 0, 0.06)]
            for (span, loud) in loudSpans where loud > 0.55 && span.upperBound < plan.total - fadeOut - 0.2 {
                // A laugh or cheer: the music dips so it's heard.
                list.append((1, 0.55, span.lowerBound, 0.15))
                list.append((0.55, 1, max(span.lowerBound + 0.2, span.upperBound - 0.15), 0.15))
            }
            list.append((1, 0, plan.total - fadeOut, fadeOut))
            ramps(p, list)
            params.append(p)
        }
        if let clipAudio {
            let p = AVMutableAudioMixInputParameters(track: clipAudio)
            p.setVolume(0, at: .zero)
            var list: [(from: Float, to: Float, at: Double, len: Double)] = []
            for (span, loud) in loudSpans {
                let v = Float(loud > 0.55 ? min(0.85, clipSound * 3) : clipSound)
                list.append((0, v, span.lowerBound, 0.06))
                list.append((v, 0, max(span.lowerBound + 0.07, span.upperBound - 0.08), 0.08))
            }
            ramps(p, list)
            params.append(p)
        }
        mix.inputParameters = params

        let scene = Scene(plan: plan, style: style, size: size, sources: sources, trackOf: trackOf, title: title, endText: endText, cards: cards, letterbox: letterbox)
        let ins = Instruction(range: CMTimeRange(start: .zero, duration: ts(plan.total)), tracks: [ta.trackID, tb.trackID], scene: scene)
        let vc = AVMutableVideoComposition()
        vc.customVideoCompositorClass = Compositor.self
        vc.instructions = [ins]
        vc.renderSize = size
        vc.frameDuration = CMTime(value: 1, timescale: CMTimeScale(plan.fps))
        vc.inStandardColor()
        return Built(composition: comp, video: vc, audio: mix, scene: scene, seconds: plan.total)
    }

    /// A smaller copy for the live preview (the same frames, drawn at a size the phone plays smoothly).
    static func previewItem(_ b: Built) -> AVPlayerItem {
        let item = AVPlayerItem(asset: b.composition)
        guard let vc = b.video.mutableCopy() as? AVMutableVideoComposition else { return item }
        let k = min(1, 720 / min(b.scene.size.width, b.scene.size.height))
        vc.renderSize = CGSize(width: (b.scene.size.width * k).rounded(), height: (b.scene.size.height * k).rounded())
        vc.renderScale = 1
        item.videoComposition = vc
        item.audioMix = b.audio
        return item
    }

    /// Saves the edit once, at full size, with the phone's hardware encoder. nil with the reason in BeatReel.lastProblem.
    static func export(_ b: Built, progress: ((Double) -> Void)?) async -> URL? {
        guard let s = AVAssetExportSession(asset: b.composition, presetName: AVAssetExportPresetHighestQuality) else { BeatReel.problem("this phone can't save videos right now"); return nil }
        let out = VideoEngine.tempURL("mp4")
        s.outputURL = out; s.outputFileType = .mp4; s.videoComposition = b.video; s.audioMix = b.audio; s.metadata = []
        s.shouldOptimizeForNetworkUse = true
        let poll = Task { while !Task.isCancelled { progress?(Double(s.progress)); try? await Task.sleep(nanoseconds: 250_000_000) } }
        let ok = await VideoEngine.run(s, seconds: b.seconds)
        poll.cancel()
        if !ok {
            let e = s.error as NSError?
            BeatReel.problem("saving stopped: \(e?.localizedDescription ?? "no reason given") (\(e?.code ?? 0))")
            return nil
        }
        progress?(1)
        return out
    }

    // MARK: drawing words

    static func uiColor(_ c: UInt32) -> UIColor {
        UIColor(red: CGFloat((c >> 16) & 0xFF) / 255, green: CGFloat((c >> 8) & 0xFF) / 255, blue: CGFloat(c & 0xFF) / 255, alpha: 1)
    }

    /// A title in the style's font and colour, with a soft shadow so it reads on any picture.
    static func words(_ text: String, style: ReelStyle, side: CGFloat, big: Bool) -> CIImage? {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return nil }
        var size = side * (big ? 0.105 : 0.075)
        if t.count > 18 { size *= max(0.55, 18 / Double(t.count)) }
        let font = (style.font.isEmpty ? nil : UIFont(name: style.font, size: size)) ?? UIFont.systemFont(ofSize: size, weight: .heavy).rounded
        let para = NSMutableParagraphStyle(); para.alignment = .center; para.lineBreakMode = .byWordWrapping
        let shadow = NSShadow()
        let glow = style.title == .glow
        shadow.shadowColor = glow ? uiColor(style.titleColor).withAlphaComponent(0.9) : UIColor(white: 0, alpha: 0.6)
        shadow.shadowBlurRadius = size * (glow ? 0.5 : 0.2); shadow.shadowOffset = glow ? .zero : CGSize(width: 0, height: size * 0.05)
        let s = NSAttributedString(string: style.id == "travel" || style.id == "sports" ? t.uppercased() : t,
                                   attributes: [.font: font, .foregroundColor: uiColor(style.titleColor), .paragraphStyle: para, .shadow: shadow,
                                                .kern: style.id == "cinematic" || style.id == "travel" ? size * 0.12 : 0])
        let maxW = side * 0.86
        let box = s.boundingRect(with: CGSize(width: maxW, height: .greatestFiniteMagnitude), options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil)
        let pad = size * 0.7
        let out = CGSize(width: ceil(min(maxW, box.width)) + pad * 2, height: ceil(box.height) + pad * 2)
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = false
        let img = UIGraphicsImageRenderer(size: out, format: fmt).image { _ in
            s.draw(with: CGRect(x: pad, y: pad, width: out.width - pad * 2, height: out.height - pad * 2), options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil)
        }
        return img.cgImage.map { CIImage(cgImage: $0) }
    }

    /// A trailer card's words, placed in the middle of the frame.
    static func cardWords(_ text: String, kind: Card.Kind, size: CGSize) -> CIImage? {
        let style: Trailer.CardStyle = kind == .title ? .title : kind == .end ? .end : .line
        guard let ui = Trailer.card(text, style: style, width: size.width, height: size.height), let cg = ui.cgImage else { return nil }
        let img = CIImage(cgImage: cg)
        return img.transformed(by: CGAffineTransform(translationX: (size.width - img.extent.width) / 2, y: (size.height - img.extent.height) / 2))
    }

    // MARK: one frame

    static func ease(_ x: Double) -> Double { let u = min(1, max(0, x)); return u * u * (3 - 2 * u) }

    /// The frame at `t`. `frameOf` gives the picture of a track at this moment (nil if that track is empty here).
    static func frame(_ sc: Scene, t: Double, frameOf: (CMPersistentTrackID) -> CIImage?) -> CIImage {
        let size = sc.size, rect = CGRect(origin: .zero, size: size)
        let shots = sc.plan.shots
        var img: CIImage = CIImage(color: CIColor(red: 0.06, green: 0.06, blue: 0.08)).cropped(to: rect)
        if let ci = sc.cards.firstIndex(where: { $0.span.contains(t) }) {
            return card(sc, ci, t: t)
        }
        guard !shots.isEmpty else { return img }
        let i = shots.lastIndex { $0.start <= t + 0.0005 } ?? 0
        func shotImage(_ k: Int) -> CIImage? {
            guard shots.indices.contains(k), sc.trackOf.indices.contains(k), let raw = frameOf(sc.trackOf[k]) else { return nil }
            return place(sc, k, raw, t: t)
        }
        let cur = shots[i]
        let next = i + 1 < shots.count ? shots[i + 1] : nil
        if let n = next, n.overlap > 0, t >= n.start - n.overlap / 2 {
            img = blend(sc, n.transition, from: shotImage(i), to: shotImage(i + 1), p: (t - (n.start - n.overlap / 2)) / n.overlap) ?? img
        } else if i > 0, cur.overlap > 0, t < cur.start + cur.overlap / 2 {
            img = blend(sc, cur.transition, from: shotImage(i - 1), to: shotImage(i), p: (t - (cur.start - cur.overlap / 2)) / cur.overlap) ?? img
        } else if let s = shotImage(i) ?? shotImage(i - 1) ?? shotImage(i + 1) {
            img = s
        }
        img = grade(img.cropped(to: rect), sc.style, rect: rect, t: t)
        // The flash on a flash cut, and the hit of a frozen moment.
        let dt = t - cur.start
        var flash = 0.0
        if cur.transition == .flash, dt >= 0, dt < 0.28 { flash = 0.75 * (1 - dt / 0.28) }
        if let f = cur.freezeAt, t >= f, t - f < 0.18 { flash = max(flash, 0.6 * (1 - (t - f) / 0.18)) }
        if flash > 0 { img = CIImage(color: CIColor(red: 1, green: 1, blue: 1, alpha: flash)).cropped(to: rect).composited(over: img) }
        // The ending: the last shot softly blurs and dims a little (never to black) behind the closing words.
        let end = sc.plan.endSpan
        if t >= end.lowerBound {
            let u = ease((t - end.lowerBound) / 0.9)
            let sigma = Double(min(size.width, size.height)) * 0.018 * u
            if sigma > 0.3 { img = img.clampedToExtent().applyingGaussianBlur(sigma: sigma).cropped(to: rect) }
            img = img.applyingFilter("CIColorControls", parameters: [kCIInputBrightnessKey: -0.08 * u])
            if let e = sc.endImage {
                let a = ease((t - end.lowerBound - 0.25) / 0.6)
                img = words(e, at: CGPoint(x: size.width / 2, y: size.height / 2), alpha: a, scale: 0.94 + 0.06 * a).composited(over: img)
            }
        }
        if let span = sc.plan.titleSpan, span.contains(t), let ti = sc.titleImage {
            img = title(ti, sc, t: t, span: span).composited(over: img)
        }
        if sc.letterbox {
            // Wide trailers: the classic 2.39 frame. The bars are part of the look (owner asked for it on Wide only).
            let barH = (size.height - size.width / 2.39) / 2
            if barH > 1 {
                let bar = CIImage(color: CIColor(red: 0, green: 0, blue: 0)).cropped(to: CGRect(x: 0, y: 0, width: size.width, height: barH))
                img = bar.composited(over: bar.transformed(by: CGAffineTransform(translationX: 0, y: size.height - barH)).composited(over: img))
            }
        }
        return img.cropped(to: rect)
    }

    /// A shot's picture: upright, cropped to the frame around its faces, moving as its style says, filling the frame.
    static func place(_ sc: Scene, _ k: Int, _ raw: CIImage, t: Double) -> CIImage {
        let s = sc.plan.shots[k], size = sc.size
        var img = raw
        let turn = sc.turns.indices.contains(s.clip) ? sc.turns[s.clip] : .up
        if turn != .up { img = img.oriented(turn) }
        img = img.transformed(by: CGAffineTransform(translationX: -img.extent.minX, y: -img.extent.minY))
        let W = img.extent.width, H = img.extent.height
        guard W > 1, H > 1 else { return img }
        if sc.fitWhole.indices.contains(k), sc.fitWhole[k] {
            // The whole picture, as big as fits, gently moving; behind it the same picture filling the frame, blurred and a
            // little darker — the faces are never cut and there are never bars.
            let rect = CGRect(origin: .zero, size: size)
            let z = CGFloat(ReelDirector.zoom(s, at: t, beats: sc.plan.beats))
            let fit = min(size.width / W, size.height / H) * min(z, 1.06)
            let fill = max(size.width / W, size.height / H) * 1.08
            let front = img.transformed(by: CGAffineTransform(scaleX: fit, y: fit))
                .transformed(by: CGAffineTransform(translationX: (size.width - W * fit) / 2, y: (size.height - H * fit) / 2))
            let back = img.transformed(by: CGAffineTransform(scaleX: fill, y: fill))
                .transformed(by: CGAffineTransform(translationX: (size.width - W * fill) / 2, y: (size.height - H * fill) / 2))
                .clampedToExtent().applyingGaussianBlur(sigma: Double(min(size.width, size.height)) * 0.04).cropped(to: rect)
                .applyingFilter("CIColorControls", parameters: [kCIInputBrightnessKey: -0.06, kCIInputSaturationKey: 1.1])
            return front.composited(over: back).cropped(to: rect)
        }
        // The planned crop, in this frame's own pixels (a preview frame can be smaller than the clip).
        let up = sc.uprights.indices.contains(s.clip) ? sc.uprights[s.clip] : CGSize(width: W, height: H)
        var c = sc.crops[k]
        let kx = W / max(1, up.width), ky = H / max(1, up.height)
        c = CGRect(x: c.minX * kx, y: c.minY * ky, width: c.width * kx, height: c.height * ky)
        // Motion: closer and nudged, but never past the picture's edges.
        let z = CGFloat(ReelDirector.zoom(s, at: t, beats: sc.plan.beats))
        let n = ReelDirector.nudge(s, at: t)
        var w = c.width / z, h = c.height / z
        var cx = c.midX + n.x * c.width, cy = c.midY + n.y * c.height
        if s.motion == .push, let f = s.faces { cx += (f.midX * W - cx) * (1 - 1 / z) * 0.6; cy += (f.midY * H - cy) * (1 - 1 / z) * 0.6 }
        w = min(w, W); h = min(h, H)
        cx = min(max(cx, w / 2), W - w / 2); cy = min(max(cy, h / 2), H - h / 2)
        // Top-left crop to Core Image's bottom-left.
        let ciY = H - (cy + h / 2)
        let outH = sc.letterbox ? size.width / 2.39 : size.height
        let scale = size.width / w
        let lift = (size.height - outH) / 2
        img = img.clampedToExtent()
            .transformed(by: CGAffineTransform(translationX: -(cx - w / 2), y: -ciY).concatenating(CGAffineTransform(scaleX: scale, y: outH / h))
                .concatenating(CGAffineTransform(translationX: 0, y: lift)))
        return img.cropped(to: CGRect(origin: .zero, size: size))
    }

    /// Two shots handing over.
    static func blend(_ sc: Scene, _ tr: ReelTransition, from a: CIImage?, to b: CIImage?, p raw: Double) -> CIImage? {
        guard let a else { return b }
        guard let b else { return a }
        let rect = CGRect(origin: .zero, size: sc.size), W = sc.size.width, H = sc.size.height
        let p = min(1, max(0, raw)), e = ease(p)
        switch tr {
        case .crossfade:
            return b.applyingFilter("CIDissolveTransition", parameters: [kCIInputTargetImageKey: b, kCIInputImageKey: a, kCIInputTimeKey: e]).cropped(to: rect)
        case .glow:
            let mixd = b.applyingFilter("CIDissolveTransition", parameters: [kCIInputTargetImageKey: b, kCIInputImageKey: a, kCIInputTimeKey: e]).cropped(to: rect)
            let k = 0.5 * sin(.pi * p)
            let warm = CIImage(color: CIColor(red: 1 * k, green: 0.9 * k, blue: 0.75 * k)).cropped(to: rect)
            return warm.applyingFilter("CIScreenBlendMode", parameters: [kCIInputBackgroundImageKey: mixd]).cropped(to: rect)
        case .whip, .slide:
            let horizontal = tr == .whip
            let blur = (horizontal ? 0.09 : 0.035) * Double(W) * sin(.pi * p)
            let dx = horizontal ? -e * Double(W) : 0, dy = horizontal ? 0 : e * Double(H)
            var out = a.transformed(by: CGAffineTransform(translationX: dx, y: dy)).cropped(to: rect.offsetBy(dx: dx, dy: dy))
            let bIn = b.transformed(by: CGAffineTransform(translationX: horizontal ? dx + Double(W) : 0, y: horizontal ? 0 : dy - Double(H)))
            out = bIn.cropped(to: rect.offsetBy(dx: horizontal ? dx + Double(W) : 0, dy: horizontal ? 0 : dy - Double(H))).composited(over: out)
            if blur > 1 {
                out = out.clampedToExtent().applyingFilter("CIMotionBlur", parameters: [kCIInputRadiusKey: blur, kCIInputAngleKey: horizontal ? 0 : Double.pi / 2])
            }
            return out.cropped(to: rect)
        case .zoomBlur:
            let c = CIVector(x: W / 2, y: H / 2)
            let src = p < 0.5 ? a : b
            let z = p < 0.5 ? 1 + 0.35 * ease(p * 2) : 1.3 - 0.3 * ease((p - 0.5) * 2)
            var out = src.transformed(by: CGAffineTransform(translationX: -W / 2, y: -H / 2).concatenating(CGAffineTransform(scaleX: z, y: z))
                .concatenating(CGAffineTransform(translationX: W / 2, y: H / 2))).cropped(to: rect)
            let amt = 28 * sin(.pi * p) * Double(W / 1080)
            if amt > 0.5 { out = out.clampedToExtent().applyingFilter("CIZoomBlur", parameters: [kCIInputCenterKey: c, kCIInputAmountKey: amt]) }
            return out.cropped(to: rect)
        default:
            return p < 0.5 ? a : b
        }
    }

    /// The style's colour. Saturation, contrast and vibrance only ever go up from what was filmed, and blacks stay
    /// black, so it never looks washed out.
    static func grade(_ img: CIImage, _ st: ReelStyle, rect: CGRect, t: Double) -> CIImage {
        var out = img.applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: max(1, st.saturation), kCIInputContrastKey: max(1, st.contrast), kCIInputBrightnessKey: 0])
        if st.vibrance > 0 { out = out.applyingFilter("CIVibrance", parameters: ["inputAmount": st.vibrance]) }
        if st.warmth != 0 {
            let k = st.warmth / 1000 * 0.045
            out = out.applyingFilter("CIColorMatrix", parameters: ["inputRVector": CIVector(x: 1 + k, y: 0, z: 0, w: 0),
                                                                   "inputGVector": CIVector(x: 0, y: 1 + k * 0.25, z: 0, w: 0),
                                                                   "inputBVector": CIVector(x: 0, y: 0, z: 1 - k, w: 0)])
        }
        if st.bloom > 0 {
            out = out.applyingFilter("CIBloom", parameters: [kCIInputRadiusKey: min(rect.width, rect.height) * 0.025, kCIInputIntensityKey: st.bloom * 0.6]).cropped(to: rect)
        }
        if st.vignette > 0 {
            out = out.applyingFilter("CIVignette", parameters: [kCIInputIntensityKey: st.vignette * 0.9, kCIInputRadiusKey: 1.4])
        }
        if st.grain > 0, let noise = CIFilter(name: "CIRandomGenerator")?.outputImage {
            let shift = CGFloat((t * 997).truncatingRemainder(dividingBy: 512))
            let g = noise.transformed(by: CGAffineTransform(translationX: shift, y: shift * 0.7)).cropped(to: rect)
                .applyingFilter("CIColorMatrix", parameters: ["inputRVector": CIVector(x: st.grain, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: st.grain, y: 0, z: 0, w: 0),
                                                              "inputBVector": CIVector(x: st.grain, y: 0, z: 0, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 0),
                                                              "inputBiasVector": CIVector(x: -st.grain / 2, y: -st.grain / 2, z: -st.grain / 2, w: 1)])
            out = g.applyingFilter("CIAdditionCompositing", parameters: [kCIInputBackgroundImageKey: out])
        }
        return out.cropped(to: rect)
    }

    static func words(_ w: CIImage, at c: CGPoint, alpha: Double, scale: Double, dx: Double = 0, dy: Double = 0) -> CIImage {
        let e = w.extent
        let placed = w.transformed(by: CGAffineTransform(translationX: -e.midX, y: -e.midY).concatenating(CGAffineTransform(scaleX: scale, y: scale))
            .concatenating(CGAffineTransform(translationX: c.x + dx, y: c.y + dy)))
        return alpha >= 0.999 ? placed : placed.applyingFilter("CIColorMatrix", parameters: ["inputAVector": CIVector(x: 0, y: 0, z: 0, w: max(0, alpha))])
    }

    /// The opening title, arriving the style's way.
    static func title(_ ti: CIImage, _ sc: Scene, t: Double, span: ClosedRange<Double>) -> CIImage {
        let dt = t - span.lowerBound, left = span.upperBound - t
        let out = min(1, max(0, left / 0.3))
        let c = CGPoint(x: sc.size.width / 2, y: sc.size.height - sc.titleY)
        let H = Double(sc.size.height)
        switch sc.style.title {
        case .pop:
            let u = min(1, dt / 0.4)
            let s = u < 1 ? 0.6 + 0.48 * sin(u * .pi * 0.75) / sin(.pi * 0.75) * (u < 0.66 ? 1 : 1) - 0.08 * max(0, (u - 0.66) / 0.34) : 1
            return words(ti, at: c, alpha: min(1, dt / 0.12) * out, scale: min(1.1, s))
        case .slide:
            let u = ease(dt / 0.45)
            return words(ti, at: c, alpha: u * out, scale: 1, dy: -0.06 * H * (1 - u) + 0.04 * H * (1 - out))
        case .typewriter:
            let u = min(1, dt / 0.9)
            let e = ti.extent
            let shown = ti.cropped(to: CGRect(x: e.minX, y: e.minY, width: e.width * CGFloat(u), height: e.height))
            let placed = shown.transformed(by: CGAffineTransform(translationX: c.x - e.midX, y: c.y - e.midY))
            return out >= 0.999 ? placed : placed.applyingFilter("CIColorMatrix", parameters: ["inputAVector": CIVector(x: 0, y: 0, z: 0, w: out)])
        case .fade:
            return words(ti, at: c, alpha: ease(dt / 0.6) * out, scale: 1 + 0.04 * min(1, dt / 3))
        case .stamp:
            let u = min(1, dt / 0.18)
            let shake = dt > 0.18 && dt < 0.5 ? 0.008 * H * exp(-(dt - 0.18) * 12) * sin(dt * 80) : 0
            return words(ti, at: c, alpha: min(1, dt / 0.08) * out, scale: 1.8 - 0.8 * u, dx: shake)
        case .glow:
            return words(ti, at: c, alpha: ease(dt / 0.7) * out, scale: 0.96 + 0.04 * ease(dt / 0.7))
        }
    }

    /// A trailer card: black, its words fading in and slowly growing (the title lands on the hit, bigger).
    static func card(_ sc: Scene, _ i: Int, t: Double) -> CIImage {
        let rect = CGRect(origin: .zero, size: sc.size)
        let c = sc.cards[i]
        var img = CIImage(color: CIColor(red: 0, green: 0, blue: 0)).cropped(to: rect)
        guard let w = sc.cardImages[i] else { return img }
        let style: Trailer.CardStyle = c.kind == .title ? .title : c.kind == .end ? .end : .line
        let len = c.span.upperBound - c.span.lowerBound
        let l = Trailer.cardLook(dt: t - c.span.lowerBound, length: len, style: style)
        let cx = sc.size.width / 2, cy = sc.size.height / 2
        let grown = w.transformed(by: CGAffineTransform(translationX: -cx, y: -cy).concatenating(CGAffineTransform(scaleX: l.scale, y: l.scale))
            .concatenating(CGAffineTransform(translationX: cx, y: cy)))
        img = grown.applyingFilter("CIColorMatrix", parameters: ["inputAVector": CIVector(x: 0, y: 0, z: 0, w: l.alpha)]).composited(over: img)
        if c.kind == .title, t - c.span.lowerBound < 0.2 {
            let f = 0.9 * (1 - (t - c.span.lowerBound) / 0.2)
            img = CIImage(color: CIColor(red: 1, green: 0.97, blue: 0.9, alpha: f)).cropped(to: rect).composited(over: img)
        }
        return img.cropped(to: rect)
    }

    // MARK: the compositor

    final class Instruction: NSObject, AVVideoCompositionInstructionProtocol, @unchecked Sendable {
        let timeRange: CMTimeRange
        let enablePostProcessing = false
        let containsTweening = true
        let requiredSourceTrackIDs: [NSValue]?
        let passthroughTrackID = kCMPersistentTrackID_Invalid
        let scene: Scene
        init(range: CMTimeRange, tracks: [CMPersistentTrackID], scene: Scene) {
            timeRange = range; requiredSourceTrackIDs = tracks.map { NSNumber(value: $0) }; self.scene = scene
        }
    }

    final class Compositor: NSObject, AVVideoCompositing, @unchecked Sendable {
        private let queue = DispatchQueue(label: "tenzy.reel.compositor")
        private let context = CIContext(options: [.cacheIntermediates: false, .workingColorSpace: CGColorSpace(name: CGColorSpace.sRGB) as Any])
        private var cancelled = false
        var sourcePixelBufferAttributes: [String: any Sendable]? {
            [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]
        }
        var requiredPixelBufferAttributesForRenderContext: [String: any Sendable] {
            [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]
        }
        func renderContextChanged(_ newRenderContext: AVVideoCompositionRenderContext) {}
        func cancelAllPendingVideoCompositionRequests() {
            queue.sync { cancelled = true }
            queue.async { self.cancelled = false }
        }
        func startRequest(_ request: AVAsynchronousVideoCompositionRequest) {
            queue.async {
                if self.cancelled { request.finishCancelledRequest(); return }
                guard let ins = request.videoCompositionInstruction as? Instruction, let pb = request.renderContext.newPixelBuffer() else {
                    request.finish(with: NSError(domain: "tenzy.reel", code: 1)); return
                }
                let sc = ins.scene
                let render = request.renderContext.size
                let t = request.compositionTime.seconds
                // Drawn at the plan's size, then fitted to the render size (smaller for the live preview).
                var img = ReelRenderer.frame(sc, t: t) { id in
                    request.sourceFrame(byTrackID: id).map { CIImage(cvPixelBuffer: $0) }
                }
                if abs(render.width - sc.size.width) > 0.5 {
                    let k = render.width / sc.size.width
                    img = img.transformed(by: CGAffineTransform(scaleX: k, y: render.height / sc.size.height))
                }
                self.context.render(img, to: pb, bounds: CGRect(origin: .zero, size: render), colorSpace: CGColorSpace(name: CGColorSpace.sRGB))
                request.finish(withComposedVideoFrame: pb)
            }
        }
    }
}

private extension UIFont {
    var rounded: UIFont {
        guard let d = fontDescriptor.withDesign(.rounded) else { return self }
        return UIFont(descriptor: d, size: pointSize)
    }
}

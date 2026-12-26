import AVFoundation
import CoreImage
import UIKit
import Vision

/// A wide video made tall by filling the frame: the picture is cut to 9:16 and the cut follows the face, calmly. (The other way, the whole
/// picture with soft sides, is SocialPost.tall.)
enum Reframe {
    /// Where the middle of the cut is at each moment, from what was found (nil: nothing seen then). A face that hardly moves gives a still
    /// frame; one that moves is followed smoothly, never in jumps.
    static func path(_ found: [(t: Double, x: Double?)]) -> [(t: Double, x: Double)] {
        guard let first = found.first(where: { $0.x != nil })?.x else { return found.map { ($0.t, 0.5) } }
        var last = first
        let held = found.map { p -> (t: Double, x: Double) in if let x = p.x { last = x }; return (p.t, last) }
        let xs = held.map(\.x).sorted(), mid = xs[xs.count / 2]
        if (xs.last! - xs.first!) < 0.08 { return held.map { ($0.t, mid) } }
        return held.map { p in
            var s = 0.0, w = 0.0
            for q in held { let k = max(0, 1 - abs(q.t - p.t) / 2); s += q.x * k; w += k }
            return (p.t, s / w)
        }
    }
    static func at(_ t: Double, in path: [(t: Double, x: Double)]) -> Double {
        guard let a = path.last(where: { $0.t <= t }) else { return path.first?.x ?? 0.5 }
        guard let b = path.first(where: { $0.t > t }) else { return a.x }
        return a.x + (b.x - a.x) * (t - a.t) / (b.t - a.t)
    }
    /// The cut in a picture this size, for a middle at `x` (0…1).
    static func cut(_ size: CGSize, x: Double) -> CGRect {
        let w = min(size.width, size.height * 9 / 16), left = max(0, min(size.width - w, size.width * CGFloat(x) - w / 2))
        return CGRect(x: left, y: 0, width: w, height: size.height)
    }
    /// The people in a frame, big faces first; else what the eye goes to.
    static func middle(_ cg: CGImage) -> Double? {
        let f = VNDetectFaceRectanglesRequest(); try? VNImageRequestHandler(cgImage: cg).look([f])
        let faces = (f.results ?? []).map(\.boundingBox), area = faces.reduce(0) { $0 + $1.width * $1.height }
        if area > 0 { return Double(faces.reduce(0) { $0 + $1.midX * $1.width * $1.height } / area) }
        let s = VNGenerateAttentionBasedSaliencyImageRequest(); try? VNImageRequestHandler(cgImage: cg).look([s])
        return (s.results?.first as? VNSaliencyImageObservation)?.salientObjects?.max { $0.confidence < $1.confidence }.map { Double($0.boundingBox.midX) }
    }

    static func tall(_ url: URL, find: @escaping @Sendable (CGImage) -> Double? = { Reframe.middle($0) }) async -> URL? {
        guard let f = await VideoFacts.read(url), f.size.width > 0, f.seconds > 0 else { return nil }
        let step = max(0.4, f.seconds / 240); var found: [(t: Double, x: Double?)] = [], t = 0.0
        while t < f.seconds {
            if Task.isCancelled { return nil }
            let cg = await VideoEngine.thumbnail(url, at: t, maxDim: 480)?.cgImage
            found.append((t, cg.flatMap(find))); t += step
        }
        let way = path(found), crop = cut(f.size, x: 0.5), w = max(2, (min(1080, crop.width) / 2).rounded() * 2), out = CGSize(width: w, height: (w * 16 / 9 / 2).rounded() * 2)
        return await draw(url, size: f.size, out: out) { src, s in
            let c = cut(f.size, x: at(s, in: way)), k = out.height / c.height
            return src.transformed(by: CGAffineTransform(translationX: -c.minX, y: 0).concatenating(CGAffineTransform(scaleX: k, y: k)))
        }
    }

    /// "2/3" near the top of a part, where the apps' own buttons don't cover it.
    static func number(_ url: URL, _ n: Int, of all: Int) async -> URL? {
        guard let f = await VideoFacts.read(url), f.size.width > 0 else { return nil }
        let H = max(f.size.width, f.size.height) * 0.035, font = UIFont.systemFont(ofSize: H, weight: .heavy), text = "\(n)/\(all)" as NSString
        let size = text.size(withAttributes: [.font: font]), box = CGSize(width: size.width + H * 1.2, height: size.height + H * 0.5), fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = false
        let pill = UIGraphicsImageRenderer(size: box, format: fmt).image { _ in
            UIColor.black.withAlphaComponent(0.6).setFill(); UIBezierPath(roundedRect: CGRect(origin: .zero, size: box), cornerRadius: box.height / 2).fill()
            text.draw(at: CGPoint(x: H * 0.6, y: H * 0.25), withAttributes: [.font: font, .foregroundColor: UIColor.white])
        }
        guard let mark = CIImage(image: pill)?.transformed(by: CGAffineTransform(translationX: (f.size.width - box.width) / 2, y: f.size.height * 0.88 - box.height)) else { return nil }
        return await draw(url, size: f.size, out: f.size) { src, _ in mark.composited(over: src) }
    }

    /// Every frame through `change`, its picture upright and starting at zero.
    private static func draw(_ url: URL, size: CGSize, out: CGSize, _ change: @escaping @Sendable (CIImage, Double) -> CIImage) async -> URL? {
        let asset = AVURLAsset(url: url), tr = (try? await asset.loadTracks(withMediaType: .video).first?.load(.preferredTransform)) ?? .identity
        let turn: CGImagePropertyOrientation = (tr.a, tr.b) == (0, 1) ? .right : (tr.a, tr.b) == (0, -1) ? .left : tr.a == -1 && tr.d == -1 ? .down : .up
        guard let comp = try? await AVMutableVideoComposition.videoComposition(with: asset, applyingCIFiltersWithHandler: { r in
            var src = r.sourceImage
            if turn != .up, abs(src.extent.width - size.width) > 2 || abs(src.extent.height - size.height) > 2 { src = src.oriented(turn) }
            src = src.transformed(by: CGAffineTransform(translationX: -src.extent.minX, y: -src.extent.minY))
            r.finish(with: change(src, r.compositionTime.seconds).cropped(to: CGRect(origin: .zero, size: out)), context: nil)
        }), let s = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetHighestQuality) else { return nil }
        comp.renderSize = out; comp.inStandardColor()
        let made = VideoEngine.tempURL("mp4")
        s.outputURL = made; s.outputFileType = .mp4; s.videoComposition = comp; s.metadata = []
        return await VideoEngine.run(s, seconds: (try? await asset.load(.duration).seconds) ?? 0) ? made : nil
    }
}

/// Mixes the person made in Video Studio and wants again. Only choices are kept, never a photo or song of theirs (those files come and go).
struct StudioLook: Codable, Equatable, Identifiable {
    var id = UUID(); var name: String; var recipe: VideoFX.Recipe
    static let most = 12
    private static let key = "studio.looks.v1"
    static func load(_ d: UserDefaults = .standard) -> [StudioLook] { d.data(forKey: key).flatMap { try? JSONDecoder().decode([StudioLook].self, from: $0) } ?? [] }
    static func save(_ l: [StudioLook], _ d: UserDefaults = .standard) { if let x = try? JSONEncoder().encode(l) { d.set(x, forKey: key) } }
    static func clean(_ r: VideoFX.Recipe) -> VideoFX.Recipe {
        var r = r; if r.background == "photo" { r.background = "none" }; if r.music == "file" { r.music = "original" }
        r.backdrop = nil; r.song = nil; return r
    }
    /// Newest first; the same mix twice is one look. nil when there's nothing in it to keep.
    static func adding(_ r: VideoFX.Recipe, name: String, to l: [StudioLook]) -> [StudioLook]? {
        let c = clean(r); guard !VideoFX.applied(c, songName: nil).isEmpty, l.count < most || l.contains(where: { $0.recipe == c }) else { return nil }
        return [StudioLook(name: name, recipe: c)] + l.filter { $0.recipe != c }
    }
}

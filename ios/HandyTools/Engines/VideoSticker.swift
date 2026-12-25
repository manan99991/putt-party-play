import AVFoundation
import UIKit

/// A sticker that moves because its subject does: two seconds of a video, the person or pet cut out of every frame, played forwards and
/// back so the loop has no jump. The chosen style (edge, colours, words) goes on every frame the same way.
enum VideoSticker {
    static let seconds = 2.0, shots = 12, delay = 0.09

    /// The cut-outs, all cut to one shared box so nothing jumps. A frame where nothing was found borrows the one before it; nil when most
    /// had none. `cut` is swapped in tests, where the phone's own cut-out can't run.
    static func cuts(_ url: URL, from start: Double, cut: @escaping @Sendable (UIImage) -> UIImage? = { StickerMaker.cutout($0) }, progress: @escaping (Double) -> Void) async -> [UIImage]? {
        guard let d = try? await AVURLAsset(url: url).load(.duration).seconds, d > 0.3 else { return nil }
        let len = min(seconds, d), at = max(0, min(start, d - len))
        var got: [UIImage?] = []
        for i in 0..<shots {
            if Task.isCancelled { return nil }
            let t = at + len * (Double(i) + 0.5) / Double(shots)
            let f = await VideoEngine.thumbnail(url, at: t, maxDim: 720)
            got.append(f.flatMap(cut)); progress(Double(i + 1) / Double(shots))
        }
        guard got.compactMap({ $0 }).count * 2 > shots, let first = got.compactMap({ $0 }).first else { return nil }
        var last = first
        let full = got.map { g -> UIImage in if let g { last = g }; return last }
        return together(full)
    }

    /// Every picture cut to the box that holds what's visible in any of them.
    static func together(_ all: [UIImage]) -> [UIImage]? {
        let boxes = all.compactMap { $0.cgImage.flatMap(ChainFun.solidBounds) }
        guard let first = boxes.first else { return nil }
        let box = boxes.dropFirst().reduce(first) { $0.union($1) }.integral
        let out = all.compactMap { $0.cgImage?.cropping(to: box).map { UIImage(cgImage: $0) } }
        return out.count == all.count ? out : nil
    }

    /// One loop, styled, on a see-through square.
    static func frames(_ cuts: [UIImage], style: StickerStudio.Style, side: CGFloat = 420) -> [UIImage] {
        guard let art = together(cuts.compactMap { StickerStudio.render($0, style: style, side: side, trims: false) }), let one = art.first else { return [] }
        let k = side / max(one.size.width, one.size.height), size = CGSize(width: one.size.width * k, height: one.size.height * k)
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = false
        let on = art.map { a in UIGraphicsImageRenderer(size: CGSize(width: side, height: side), format: f).image { _ in a.draw(in: CGRect(x: (side - size.width) / 2, y: (side - size.height) / 2, width: size.width, height: size.height)) } }
        return on + on.dropFirst().dropLast().reversed()
    }
}

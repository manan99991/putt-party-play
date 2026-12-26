import UIKit
import Vision

/// A comic strip from 1–6 photos: each photo inked (PixelArt "comic"), framed in a bold black panel with
/// white gutters, a speech bubble per panel with a tail, and an optional yellow title caption — the
/// classic newspaper-strip look, drawn on device.
enum ComicStrip {
    /// Panel layout for `n` photos on `canvas`: a 2×2 grid for four, a strip otherwise.
    static func layout(for n: Int) -> CollageLayout { n == 4 ? .grid : .strip }

    static func bubbleFont(_ size: CGFloat) -> UIFont {
        UIFont(name: "ChalkboardSE-Bold", size: size) ?? .systemFont(ofSize: size, weight: .heavy)
    }

    static let most = 6
    /// Where everything goes on `canvas`: the title's band and the panels. Five or six panels make a page, two to a row; the first of five is a wide one.
    static func frames(count: Int, title: String, canvas: CGSize) -> (gap: CGFloat, titleHeight: CGFloat, panels: [CGRect]) {
        let short = min(canvas.width, canvas.height), gap = (short * 0.03).rounded()
        let titleH: CGFloat = title.trimmingCharacters(in: .whitespaces).isEmpty ? 0 : (short * 0.11).rounded()
        let area = CGSize(width: canvas.width, height: canvas.height - titleH)
        guard count > 4 else { return (gap, titleH, layout(for: count).frames(count: count, canvas: area, gap: gap).map { $0.offsetBy(dx: 0, dy: titleH) }) }
        let h = (area.height - gap * 4) / 3, half = (area.width - gap * 3) / 2
        let all = (0..<3).flatMap { r in (0..<2).map { c in CGRect(x: gap + CGFloat(c) * (half + gap), y: titleH + gap + CGFloat(r) * (h + gap), width: half, height: h) } }
        return (gap, titleH, count >= 6 ? Array(all.prefix(6)) : [all[0].union(all[1])] + all[2...])
    }

    /// Where `face` (0…1 in the picture, from the top left) ends up when the picture fills `panel`.
    static func place(_ face: CGRect, of picture: CGSize, in panel: CGRect) -> CGRect {
        let k = max(panel.width / max(picture.width, 1), panel.height / max(picture.height, 1)), w = picture.width * k, h = picture.height * k
        return CGRect(x: panel.midX - w / 2 + face.minX * w, y: panel.midY - h / 2 + face.minY * h, width: face.width * w, height: face.height * h)
    }

    /// The biggest face in a picture, 0…1 from the top left.
    static func face(in img: UIImage) -> CGRect? {
        guard let cg = img.normalizedUp().cgImage else { return nil }
        let r = VNDetectFaceRectanglesRequest(); try? VNImageRequestHandler(cgImage: cg, orientation: .up).look([r])
        return r.results?.max { $0.boundingBox.width < $1.boundingBox.width }.map { let b = $0.boundingBox; return CGRect(x: b.minX, y: 1 - b.maxY, width: b.width, height: b.height) }
    }

    /// A bubble ready to draw: its box, the size of its letters, and where its tail points.
    struct Bubble: Equatable { var panel: Int; var text: String; var box: CGRect; var letters: CGFloat; var tail: CGPoint }

    /// The bubbles of a strip. Each keeps off the face and points at the mouth; one the person moved (`moved`, its middle, 0…1 in the panel) stays where it was put.
    static func bubbles(panels: [CGRect], pictures: [CGSize], words: [String], faces: [CGRect?] = [], moved: [Int: CGPoint] = [:]) -> [Bubble] {
        panels.indices.compactMap { i in
            let text = i < words.count ? words[i].trimmingCharacters(in: .whitespacesAndNewlines) : ""
            guard !text.isEmpty else { return nil }
            let p = panels[i], face = i < faces.count && i < pictures.count ? faces[i].map { place($0, of: pictures[i], in: p) } : nil
            let first = min(p.height * 0.075, p.width * 0.09)
            /// The bubble at a letter size: its box where it fits best, and how much of the eyes and mouth it covers.
            func layout(_ start: CGFloat, wide: CGFloat) -> (box: CGRect, letters: CGFloat, covers: CGFloat) {
                let maxW = p.width * wide; var letters = start, lines = CGRect.zero
                while letters > 10 {
                    lines = (text as NSString).boundingRect(with: CGSize(width: maxW, height: .greatestFiniteMagnitude), options: [.usesLineFragmentOrigin], attributes: [.font: bubbleFont(letters)], context: nil)
                    if lines.height <= p.height * 0.38 { break }
                    letters -= 2
                }
                let pad = letters * 0.6, size = CGSize(width: min(maxW, ceil(lines.width)) + pad * 2, height: ceil(lines.height) + pad * 2)
                let mx = p.width * 0.04, my = p.height * 0.03, room = p.insetBy(dx: min(mx, max(0, (p.width - size.width) / 2)), dy: min(my, max(0, (p.height - size.height) / 2)))
                func at(_ x: CGFloat, _ y: CGFloat) -> CGRect { CGRect(x: min(room.maxX - size.width, max(room.minX, x)), y: min(room.maxY - size.height, max(room.minY, y)), width: size.width, height: size.height) }
                if let m = moved[i] { return (at(p.minX + m.x * p.width - size.width / 2, p.minY + m.y * p.height - size.height / 2), letters, 0) }
                let corner = at(room.minX, room.minY)
                guard let f = face else { return (corner, letters, 0) }
                // What matters is the eyes down to the chin; the forehead and hair may be covered, as in every comic.
                let features = CGRect(x: f.minX, y: f.minY + f.height * 0.3, width: f.width, height: f.height * 0.7)
                func over(_ r: CGRect) -> CGFloat { let c = r.intersection(features); return c.isNull ? 0 : c.width * c.height / max(1, features.width * features.height) }
                // Top left as in every comic, unless the face is there.
                let spots = [corner, at(room.maxX, room.minY), at(room.midX - size.width / 2, room.minY), at(room.minX, room.maxY), at(room.maxX, room.maxY)]
                let best = spots.enumerated().min { (over($0.element), $0.offset) < (over($1.element), $1.offset) }!.element
                return (best, letters, over(best))
            }
            // A close-up leaves no free corner: the bubble gets smaller and flatter, down to 60%, until it stays off the eyes.
            var pick = layout(first, wide: 0.72)
            if face != nil, moved[i] == nil, pick.covers > 0.005 {
                for k in stride(from: 0.9, through: 0.6, by: -0.1) {
                    let t = layout(max(10, first * k), wide: 0.9)
                    if t.covers < pick.covers - 0.001 { pick = t }
                    if pick.covers <= 0.005 { break }
                }
            }
            let box = pick.box, letters = pick.letters
            // Down and to the right of the bubble when there is no face to point at.
            let tail = face.map { CGPoint(x: $0.midX, y: $0.minY + $0.height * 0.78) } ?? CGPoint(x: box.minX + box.width * 0.35 + letters * 1.4, y: min(p.maxY - 6, box.maxY + letters * 1.5))
            return Bubble(panel: i, text: text, box: box, letters: letters, tail: face == nil ? tail : short(of: tail, from: box, panel: p, letters: letters))
        }
    }
    /// The tail stops well before the mouth, so it points at it without covering it, and inside the panel.
    private static func short(of mouth: CGPoint, from box: CGRect, panel: CGRect, letters: CGFloat) -> CGPoint {
        let c = CGPoint(x: box.midX, y: box.midY), dx = mouth.x - c.x, dy = mouth.y - c.y, d = max(1, hypot(dx, dy))
        // Where the line leaves the box, then half of what is left, at least a letter and at most four.
        let out = min(abs(dx) < 0.01 ? .greatestFiniteMagnitude : box.width / 2 / abs(dx), abs(dy) < 0.01 ? .greatestFiniteMagnitude : box.height / 2 / abs(dy)) * d
        let reach = out + min(letters * 4, max(letters, (d - out) * 0.5)), r = panel.insetBy(dx: 6, dy: 6)
        return CGPoint(x: min(r.maxX, max(r.minX, c.x + dx / d * reach)), y: min(r.maxY, max(r.minY, c.y + dy / d * reach)))
    }

    static func render(panels: [UIImage], words: [String], title: String, canvas: CGSize, faces: [CGRect?] = [], moved: [Int: CGPoint] = [:]) -> UIImage {
        let short = min(canvas.width, canvas.height)
        let (gap, titleH, frames) = Self.frames(count: panels.count, title: title, canvas: canvas)
        let border = max(3, (short * 0.007).rounded())
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = true
        return UIGraphicsImageRenderer(size: canvas, format: fmt).image { c in
            UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: canvas))
            if titleH > 0 {
                let box = CGRect(x: gap, y: gap * 0.6, width: canvas.width - gap * 2, height: titleH - gap * 0.6)
                UIColor(red: 1, green: 0.88, blue: 0.2, alpha: 1).setFill(); UIBezierPath(rect: box).fill()
                UIColor.black.setStroke(); let p = UIBezierPath(rect: box); p.lineWidth = border; p.stroke()
                draw(title.uppercased(), in: box.insetBy(dx: gap * 0.5, dy: 4), font: bubbleFont(box.height * 0.42), align: .center)
            }
            for (i, f) in frames.enumerated() where i < panels.count {
                let img = panels[i]
                c.cgContext.saveGState()
                UIBezierPath(rect: f).addClip()
                img.draw(in: place(CGRect(x: 0, y: 0, width: 1, height: 1), of: img.size, in: f))
                c.cgContext.restoreGState()
                UIColor.black.setStroke(); let p = UIBezierPath(rect: f); p.lineWidth = border * 1.6; p.stroke()
            }
            for b in bubbles(panels: frames, pictures: panels.map(\.size), words: words, faces: faces, moved: moved) { bubble(b, border: border) }
        }
    }

    /// A white rounded speech bubble with its tail, one outline around both.
    static func bubble(_ b: Bubble, border: CGFloat) {
        let c = CGPoint(x: b.box.midX, y: b.box.midY), dx = b.tail.x - c.x, dy = b.tail.y - c.y, d = max(1, hypot(dx, dy)), half = min(b.letters * 0.7, min(b.box.width, b.box.height) * 0.3)
        // The tail starts inside the bubble, on the line to where it points.
        let inside = CGPoint(x: min(b.box.maxX - half * 1.5, max(b.box.minX + half * 1.5, c.x + dx * 0.4)), y: min(b.box.maxY - half, max(b.box.minY + half, c.y + dy * 0.4)))
        let tail = CGMutablePath()
        tail.move(to: CGPoint(x: inside.x - dy / d * half, y: inside.y + dx / d * half)); tail.addLine(to: b.tail); tail.addLine(to: CGPoint(x: inside.x + dy / d * half, y: inside.y - dx / d * half)); tail.closeSubpath()
        let r = min(b.box.height, b.box.width) * 0.45
        let shape = UIBezierPath(cgPath: CGPath(roundedRect: b.box, cornerWidth: r, cornerHeight: r, transform: nil).union(tail))
        shape.lineWidth = border; shape.lineJoinStyle = .round
        UIColor.white.setFill(); shape.fill(); UIColor.black.setStroke(); shape.stroke()
        let pad = b.letters * 0.6
        draw(b.text, in: b.box.insetBy(dx: pad, dy: pad), font: bubbleFont(b.letters), align: .center)
    }

    private static func draw(_ s: String, in r: CGRect, font: UIFont, align: NSTextAlignment) {
        let para = NSMutableParagraphStyle(); para.alignment = align; para.lineBreakMode = .byWordWrapping
        let attrs: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: UIColor.black, .paragraphStyle: para]
        let h = (s as NSString).boundingRect(with: CGSize(width: r.width, height: .greatestFiniteMagnitude), options: [.usesLineFragmentOrigin],
                                             attributes: attrs, context: nil).height
        (s as NSString).draw(with: CGRect(x: r.minX, y: r.midY - h / 2, width: r.width, height: h + 2), options: [.usesLineFragmentOrigin],
                             attributes: attrs, context: nil)
    }
}

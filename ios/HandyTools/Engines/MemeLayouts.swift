import UIKit

/// The meme looks, drawn on the phone from one photo and one top/bottom pair (4 Dec remake: "memes were junk").
/// Every look is a format people already share — none copies a famous meme picture, so nothing is trademarked.
enum MemeLayouts {
    struct Look: Identifiable, Hashable { let id: String; let name: String }
    static let looks: [Look] = [
        Look(id: "classic", name: "Classic"), Look(id: "bar", name: "Caption bar"), Look(id: "news", name: "Breaking news"),
        Look(id: "poster", name: "Poster"), Look(id: "subtitle", name: "Subtitles"), Look(id: "polaroid", name: "Polaroid"),
    ]

    static func render(_ photo: UIImage, top: String, bottom: String, look: String, width: CGFloat = 1080) -> UIImage {
        let img = photo.normalizedUp()
        let ratio = img.size.height / max(img.size.width, 1)
        let top = top.trimmingCharacters(in: .whitespacesAndNewlines), bottom = bottom.trimmingCharacters(in: .whitespacesAndNewlines)
        let w = width, ph = (w * ratio).rounded()
        switch look {
        case "bar":
            let text = [top, bottom].filter { !$0.isEmpty }.joined(separator: " ")
            let font = UIFont.systemFont(ofSize: w * 0.052, weight: .semibold)
            let pad = w * 0.05
            let th = textHeight(text, font: font, width: w - pad * 2)
            let barH = text.isEmpty ? 0 : th + pad * 2
            return draw(CGSize(width: w, height: barH + ph)) { _ in
                UIColor.white.setFill(); UIRectFill(CGRect(x: 0, y: 0, width: w, height: barH))
                text.draw(in: CGRect(x: pad, y: pad, width: w - pad * 2, height: th), withAttributes: [.font: font, .foregroundColor: UIColor.black])
                img.draw(in: CGRect(x: 0, y: barH, width: w, height: ph))
            }
        case "news":
            let bh = w * 0.16
            return draw(CGSize(width: w, height: ph)) { _ in
                img.draw(in: CGRect(x: 0, y: 0, width: w, height: ph))
                let y = ph - bh - w * 0.05
                UIColor(red: 0.8, green: 0.05, blue: 0.08, alpha: 1).setFill()
                UIRectFill(CGRect(x: 0, y: y, width: w * 0.3, height: bh * 0.45))
                "BREAKING".draw(at: CGPoint(x: w * 0.025, y: y + bh * 0.06), withAttributes: [.font: UIFont.systemFont(ofSize: bh * 0.28, weight: .black), .foregroundColor: UIColor.white])
                UIColor.white.setFill(); UIRectFill(CGRect(x: 0, y: y + bh * 0.45, width: w, height: bh * 0.55))
                let headline = (top.isEmpty ? bottom : top).uppercased()
                fit(headline, in: CGRect(x: w * 0.025, y: y + bh * 0.48, width: w * 0.95, height: bh * 0.48), weight: .heavy, color: .black)
                if !top.isEmpty, !bottom.isEmpty {
                    UIColor(white: 0.1, alpha: 0.9).setFill(); UIRectFill(CGRect(x: 0, y: y + bh, width: w, height: w * 0.05))
                    fit(bottom, in: CGRect(x: w * 0.025, y: y + bh + w * 0.004, width: w * 0.95, height: w * 0.042), weight: .medium, color: .white)
                }
            }
        case "poster":
            let m = w * 0.08, iw = w - m * 2, ih = (iw * ratio).rounded()
            let titleH = w * 0.13, subH = bottom.isEmpty ? 0 : w * 0.07
            return draw(CGSize(width: w, height: m + ih + m * 0.6 + titleH + subH + m * 0.8)) { ctx in
                UIColor.black.setFill(); ctx.fill(CGRect(origin: .zero, size: ctx.format.bounds.size))
                img.draw(in: CGRect(x: m, y: m, width: iw, height: ih))
                UIColor.white.setStroke(); let r = UIBezierPath(rect: CGRect(x: m - 6, y: m - 6, width: iw + 12, height: ih + 12)); r.lineWidth = 3; r.stroke()
                fit((top.isEmpty ? bottom : top).uppercased(), in: CGRect(x: m, y: m + ih + m * 0.6, width: iw, height: titleH), weight: .regular, color: .white, serif: true, center: true)
                if !bottom.isEmpty, !top.isEmpty { fit(bottom, in: CGRect(x: m, y: m + ih + m * 0.6 + titleH, width: iw, height: subH), weight: .regular, color: UIColor(white: 0.85, alpha: 1), center: true) }
            }
        case "subtitle":
            return draw(CGSize(width: w, height: ph)) { _ in
                img.draw(in: CGRect(x: 0, y: 0, width: w, height: ph))
                let text = [top, bottom].filter { !$0.isEmpty }.joined(separator: "\n")
                let font = UIFont.systemFont(ofSize: w * 0.05, weight: .bold)
                let th = textHeight(text, font: font, width: w * 0.86, center: true)
                let rect = CGRect(x: w * 0.07, y: ph - th - w * 0.08, width: w * 0.86, height: th)
                let p = NSMutableParagraphStyle(); p.alignment = .center
                let shadow = NSShadow(); shadow.shadowColor = UIColor.black; shadow.shadowBlurRadius = w * 0.008
                text.draw(in: rect, withAttributes: [.font: font, .foregroundColor: UIColor(red: 1, green: 0.92, blue: 0.2, alpha: 1), .paragraphStyle: p, .shadow: shadow,
                                                     .strokeColor: UIColor.black, .strokeWidth: -3])
            }
        case "polaroid":
            let m = w * 0.06, iw = w - m * 2, ih = (iw * ratio).rounded(), cap = w * 0.2
            return draw(CGSize(width: w, height: m + ih + cap)) { ctx in
                UIColor(white: 0.98, alpha: 1).setFill(); ctx.fill(CGRect(origin: .zero, size: ctx.format.bounds.size))
                img.draw(in: CGRect(x: m, y: m, width: iw, height: ih))
                let text = [top, bottom].filter { !$0.isEmpty }.joined(separator: " ")
                fit(text, in: CGRect(x: m, y: m + ih + cap * 0.15, width: iw, height: cap * 0.7), weight: .regular, color: UIColor(white: 0.15, alpha: 1), marker: true, center: true)
            }
        default:   // classic: big white letters with a black outline, top and bottom
            return draw(CGSize(width: w, height: ph)) { _ in
                img.draw(in: CGRect(x: 0, y: 0, width: w, height: ph))
                let band = ph * 0.2
                if !top.isEmpty { fit(top.uppercased(), in: CGRect(x: w * 0.04, y: ph * 0.03, width: w * 0.92, height: band), weight: .black, color: .white, outline: true, center: true, condensed: true) }
                if !bottom.isEmpty { fit(bottom.uppercased(), in: CGRect(x: w * 0.04, y: ph - band - ph * 0.03, width: w * 0.92, height: band), weight: .black, color: .white, outline: true, center: true, condensed: true, bottomAligned: true) }
            }
        }
    }

    // MARK: drawing helpers

    private static func draw(_ size: CGSize, _ body: (UIGraphicsImageRendererContext) -> Void) -> UIImage {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: size, format: f).image(actions: body)
    }

    private static func textHeight(_ s: String, font: UIFont, width: CGFloat, center: Bool = false) -> CGFloat {
        guard !s.isEmpty else { return 0 }
        return ceil((s as NSString).boundingRect(with: CGSize(width: width, height: .greatestFiniteMagnitude), options: [.usesLineFragmentOrigin],
                                                 attributes: [.font: font], context: nil).height)
    }

    /// Text drawn as big as it fits in `rect` (at most two lines for a caption).
    private static func fit(_ s: String, in rect: CGRect, weight: UIFont.Weight, color: UIColor, outline: Bool = false, serif: Bool = false,
                            marker: Bool = false, center: Bool = false, condensed: Bool = false, bottomAligned: Bool = false) {
        guard !s.isEmpty else { return }
        func font(_ size: CGFloat) -> UIFont {
            if serif, let d = UIFont.systemFont(ofSize: size, weight: weight).fontDescriptor.withDesign(.serif) { return UIFont(descriptor: d, size: size) }
            if marker, let m = UIFont(name: "MarkerFelt-Thin", size: size) { return m }
            if condensed, let c = UIFont(name: "Impact", size: size) ?? UIFont(name: "HelveticaNeue-CondensedBlack", size: size) { return c }
            return UIFont.systemFont(ofSize: size, weight: weight)
        }
        var size = rect.height
        var f = font(size)
        while size > 10, textHeight(s, font: f, width: rect.width) > rect.height { size *= 0.92; f = font(size) }
        let h = textHeight(s, font: f, width: rect.width)
        let y = bottomAligned ? rect.maxY - h : rect.minY + (rect.height - h) / 2
        let p = NSMutableParagraphStyle(); p.alignment = center ? .center : .left
        var attrs: [NSAttributedString.Key: Any] = [.font: f, .foregroundColor: color, .paragraphStyle: p]
        if outline { attrs[.strokeColor] = UIColor.black; attrs[.strokeWidth] = -4.0 }
        s.draw(in: CGRect(x: rect.minX, y: y, width: rect.width, height: h), withAttributes: attrs)
    }
}

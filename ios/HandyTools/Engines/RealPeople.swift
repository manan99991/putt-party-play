import CoreImage
import CoreGraphics

/// 30 Nov, Manan's Video Studio recording: a child stood in front of a huge cartoon statue, and every effect went on
/// the statue — the finder reads it as the biggest face, and faces were ranked by size. Effects belong on real people.
/// A face counts as a person's when the phone's own person finder (which doesn't take drawings for people) says the
/// face is on a person.
extension FaceFun {
    /// How much of each group of sample points sits on a person, 0…1. `nil` when there's nothing to go by (no person
    /// found in the picture at all).
    static func personShare(of groups: [[CGPoint]], in person: CIImage) -> [CGFloat]? {
        let ext = person.extent
        guard ext.width > 1, ext.height > 1, !groups.isEmpty else { return nil }
        let cols = 96, rows = max(8, Int((96 * ext.height / ext.width).rounded()))
        var buf = [UInt8](repeating: 0, count: cols * rows)
        let small = person.transformed(by: CGAffineTransform(translationX: -ext.minX, y: -ext.minY)
            .concatenating(CGAffineTransform(scaleX: CGFloat(cols) / ext.width, y: CGFloat(rows) / ext.height)))
        VideoFX.context.render(small, toBitmap: &buf, rowBytes: cols, bounds: CGRect(x: 0, y: 0, width: cols, height: rows),
                               format: .R8, colorSpace: nil)
        // Memory is top-down: row 0 is the top of the picture.
        func on(_ p: CGPoint) -> Bool {
            let x = Int(((p.x - ext.minX) / ext.width * CGFloat(cols)).rounded(.down))
            let y = Int(((ext.maxY - p.y) / ext.height * CGFloat(rows)).rounded(.down))
            guard x >= 0, x < cols, y >= 0, y < rows else { return false }
            return buf[y * cols + x] > 127
        }
        let total = buf.reduce(0) { $0 + ($1 > 127 ? 1 : 0) }
        guard Double(total) / Double(cols * rows) > 0.004 else { return nil }
        return groups.map { g in g.isEmpty ? 0 : CGFloat(g.filter(on).count) / CGFloat(g.count) }
    }

    /// A 5 × 5 grid over the middle of the face (cheek to cheek, brow to chin).
    static func samples(_ f: Face) -> [CGPoint] {
        var out: [CGPoint] = []
        for i in -2...2 { for j in -2...2 { out.append(f.point(f.center, up: f.height * 0.2 * CGFloat(j), across: f.width * 0.2 * CGFloat(i))) } }
        return out
    }

    /// Which of the shares count as a person's: those mostly on a person; if none is, the best one when it's at
    /// least partly; otherwise none.
    static func realOnes(_ share: [CGFloat]) -> [Int] {
        let kept = share.indices.filter { share[$0] >= 0.4 }
        if !kept.isEmpty { return kept }
        if let best = share.indices.max(by: { share[$0] < share[$1] }), share[best] >= 0.2 { return [best] }
        return []
    }

    /// Only the faces that are on real people. With no person found in the picture the faces are left as they were
    /// (so a person the finder missed doesn't lose the effect); with one found, a face on a drawing or a statue goes.
    static func onlyRealPeople(_ faces: [Face], person: CIImage?) -> [Face] {
        guard let person, !faces.isEmpty, let share = personShare(of: faces.map(samples), in: person) else { return faces }
        return realOnes(share).map { faces[$0] }
    }

    /// The same for the face engine's heads (Bald, Big head and Tiny head go on every head it found).
    static func onlyRealPeople(_ p: Parts, person: CIImage?) -> Parts {
        let heads = p.frame.heads
        let H = p.frame.size.height
        guard let person, !heads.isEmpty else { return p }
        let groups: [[CGPoint]] = heads.map { h in
            let e = h.ellipse, c = CGPoint(x: CGFloat(e.cx), y: H - CGFloat(e.cy))
            var g: [CGPoint] = []
            // The face is the lower part of the skull's oval.
            for i in -2...2 { for j in -2...2 { g.append(CGPoint(x: c.x + CGFloat(i) * CGFloat(e.rx) * 0.35, y: c.y + CGFloat(j) * CGFloat(e.ry) * 0.35 - CGFloat(e.ry) * 0.2)) } }
            return g
        }
        guard let share = personShare(of: groups, in: person) else { return p }
        let keep = realOnes(share)
        guard keep.count < heads.count else { return p }
        var frame = p.frame
        frame.heads = keep.map { heads[$0] }
        return Parts(frame: frame, hair: p.hair, face: p.face, person: p.person)
    }
}

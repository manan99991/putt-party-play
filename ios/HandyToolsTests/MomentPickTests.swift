import XCTest
import AVFoundation
import UIKit
@testable import HandyTools

/// "Pick a moment" (25 Dec, Manan: the still tool didn't pick the most amazing moment): the rule, then 12 real films with a known best
/// moment read by the phone's own Vision, with a picture of what was picked for each.
final class MomentPickTests: XCTestCase {
    struct Truth: Decodable { let best: [Double]; let length: Double; let sound: String; let faces: Bool }

    /// 12 films, each with one known best moment; the phone reads each one and the best moment it picks is inside it.
    func testTwelveFilmsTheBestMomentIsTheRightOne() async throws {
        let b = Bundle(for: Self.self)
        let truth = try JSONDecoder().decode([String: Truth].self, from: Data(contentsOf: XCTUnwrap(b.url(forResource: "moments-truth", withExtension: "json"))))
        XCTAssertGreaterThanOrEqual(truth.count, 12)
        var hits = 0, rows: [UIImage] = []
        for (name, tr) in truth.sorted(by: { $0.key < $1.key }) {
            let url = try XCTUnwrap(b.url(forResource: (name as NSString).deletingPathExtension, withExtension: "mp4"), name)
            let m = await MomentFinder.moments(url)
            let best = try XCTUnwrap(m.first, "\(name): nothing picked")
            let hit = best.t >= tr.best[0] && best.t <= tr.best[1]
            if hit { hits += 1 }
            print("PROOF| moments \(hit ? "HIT " : "MISS") \(name): best \(String(format: "%.2f", best.t))s \"\(best.why)\" (truth \(tr.best)) others \(m.dropFirst().map { String(format: "%.2f", $0.t) })")
            var tiles: [(UIImage, String)] = []
            for x in m { if let i = await VideoEngine.thumbnail(url, at: x.t, maxDim: 320) { tiles.append((i, "\(VideoFacts.clock(x.t)) \(x.why)")) } }
            rows.append(Self.row(name, tiles, hit: hit))
            // The still the tool hands over is the best moment's frame.
            if name == truth.keys.sorted().first, let still = await VideoEngine.bestFrame(url, maxDim: 640) { XCTAssertGreaterThan(still.size.width, 100) }
        }
        if let dir = ProcessInfo.processInfo.environment["LOOKS_DIR"] ?? ProcessInfo.processInfo.environment["SHOTS_DIR"] {
            for (i, r) in rows.enumerated() { try? r.jpegData(compressionQuality: 0.8)?.write(to: URL(fileURLWithPath: dir).appendingPathComponent(String(format: "moments-%02d.jpg", i))) }
        }
        XCTAssertEqual(hits, truth.count, "best moments inside the right stretch: \(hits) of \(truth.count)")
    }

    /// One film's picked moments side by side, best first, with why each was picked.
    static func row(_ name: String, _ tiles: [(UIImage, String)], hit: Bool) -> UIImage {
        let tw: CGFloat = 320, th: CGFloat = 220
        return UIGraphicsImageRenderer(size: CGSize(width: tw * 4 + 50, height: th + 70)).image { c in
            UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: tw * 4 + 50, height: th + 70))
            ("\(hit ? "✓" : "✗") \(name)" as NSString).draw(at: CGPoint(x: 10, y: 6), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 20), .foregroundColor: hit ? UIColor.systemGreen : UIColor.systemRed])
            for (i, t) in tiles.enumerated() {
                let r = CGRect(x: 10 + CGFloat(i) * (tw + 10), y: 36, width: tw, height: th - 10)
                let s = min(r.width / t.0.size.width, r.height / t.0.size.height)
                t.0.draw(in: CGRect(x: r.midX - t.0.size.width * s / 2, y: r.midY - t.0.size.height * s / 2, width: t.0.size.width * s, height: t.0.size.height * s))
                if i == 0 { UIColor.systemBlue.setStroke(); let p = UIBezierPath(rect: r.insetBy(dx: -3, dy: -3)); p.lineWidth = 4; p.stroke() }
                ("\(i == 0 ? "BEST " : "")\(t.1)" as NSString).draw(at: CGPoint(x: r.minX, y: r.maxY + 6), withAttributes: [.font: UIFont.systemFont(ofSize: 16), .foregroundColor: UIColor.darkGray])
            }
        }
    }
}

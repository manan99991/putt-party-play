import AVFoundation
import Foundation

/// The choices on Pro Camera's row. Pure, so they're tested without a camera.
enum CamChoice {
    /// One button of the lens row: a real lens, or twice as close on the main one (cut from the middle of its big sensor).
    struct Lens: Identifiable, Equatable { let id: String; let label: String; let zoom: Double; var front = false }

    /// How much closer a lens sees than the main one, from how wide each looks (degrees): 0.5, 1, 2, 3, 5…
    static func times(_ fov: Double, main: Double) -> Double {
        guard fov > 1, main > 1, fov < 179, main < 179 else { return 1 }
        let r = tan(main / 2 * .pi / 180) / tan(fov / 2 * .pi / 180)
        return [0.5, 1, 2, 2.5, 3, 4, 5, 8, 10].min { abs(log($0 / r)) < abs(log($1 / r)) } ?? 1
    }
    static func label(_ t: Double) -> String { (t == t.rounded() ? String(Int(t)) : t < 1 ? "." + String(Int((t * 10).rounded())) : String(format: "%.1f", t)) + "×" }

    /// The picture size to ask for: the camera's middle size (24 megapixels where it has one, which keeps night and detail processing),
    /// or the largest when the person wants every pixel.
    static func size(_ sizes: [CMVideoDimensions], full: Bool) -> CMVideoDimensions? {
        let s = sizes.sorted { Int($0.width) * Int($0.height) < Int($1.width) * Int($1.height) }
        return full ? s.last : s.last { Int($0.width) * Int($0.height) <= 26_000_000 } ?? s.first
    }
    static func megapixels(_ d: CMVideoDimensions) -> Int { Int(Double(d.width) * Double(d.height) / 1_000_000) }

    static let timers = [0, 3, 10]
    static func nextTimer(_ now: Int) -> Int { timers[((timers.firstIndex(of: now) ?? 0) + 1) % timers.count] }
    /// 4K is filmed at up to 30 pictures a second; faster filming stays Full HD.
    static func width(fourK: Bool, fps: Int) -> Int32 { fourK && fps <= 30 ? 3840 : 1920 }
}

import Foundation

/// Reclaim — the pure, device-independent core of the bulk "Free up space" flow (Part A), the iOS mirror of the
/// Android `com.handytools.app.tools.reclaim.Reclaim`. The flow reachable from Shrink Videos / Shrink Photos /
/// Converter / Fit-it / Cleaner hands this enum plain numbers: the photos and videos the person could shrink, and —
/// after `Shrinker` has done the real, frame-checked encode — the before/after/quality of each result. It never
/// touches Photos, UIKit or any device API, so the totals the person sees ("N files, X GB reclaimed") are
/// unit-tested off-device and provably correct.
///
/// The quality bars are the ones `Shrinker` and `SmartVideos` use to offer a copy at all (photos 38 dB, videos 30 dB), so
/// everything the person is offered is counted, and nothing below the bar is.
enum Reclaim {
    static let samePictureDB = 38.0
    /// A video at a lower bitrate is a touch softer by design; under this it is clearly degraded and never offered.
    static let videoFloorDB = 30.0

    /// One candidate the person could shrink. `id` is the stable Photos local identifier in the app.
    struct Pick: Equatable {
        let id: String
        let bytes: Int
        let isVideo: Bool
    }

    /// The result of shrinking one `Pick`. `qualityDb` is the worst frame / whole-picture PSNR from `Shrinker`.
    struct Outcome: Equatable {
        let id: String
        let before: Int
        let after: Int
        let qualityDb: Double
        var isVideo = false
        var saving: Int { max(0, before - after) }
        /// Keep the new copy only if it actually saved space AND stayed visually the same.
        var worthKeeping: Bool { after > 0 && after < before && qualityDb >= (isVideo ? Reclaim.videoFloorDB : Reclaim.samePictureDB) }
    }

    /// Totals the person sees; `reclaimed` is the headline "GB reclaimed".
    struct Summary: Equatable {
        let count: Int
        let before: Int
        let after: Int
        var reclaimed: Int { max(0, before - after) }
    }

    /// The "Biggest N" one-tap pick: merge the photo and video candidates and take the N largest overall, biggest
    /// first. Ties keep input order (photos before videos) so the pick is deterministic.
    static func biggest(photos: [Pick], videos: [Pick], n: Int) -> [Pick] {
        let merged = photos + videos
        let ordered = merged.enumerated().sorted { a, b in
            a.element.bytes != b.element.bytes ? a.element.bytes > b.element.bytes : a.offset < b.offset
        }.map { $0.element }
        return Array(ordered.prefix(max(0, n)))
    }

    /// Only the outcomes that passed the quality floor and actually saved space — the ones we offer to keep.
    static func kept(_ outcomes: [Outcome]) -> [Outcome] { outcomes.filter { $0.worthKeeping } }

    /// Totals over the KEPT outcomes only (what the person genuinely reclaims if they keep every new copy).
    static func summary(_ outcomes: [Outcome]) -> Summary {
        let k = kept(outcomes)
        return Summary(count: k.count,
                       before: k.reduce(0) { $0 + $1.before },
                       after: k.reduce(0) { $0 + $1.after })
    }

    /// The originals to move to Recently Deleted once the person keeps the new copies — only for outcomes worth
    /// keeping. Never a hard delete; the caller routes these through Photos' own 30-day deletion prompt.
    static func originalsToTrash(_ outcomes: [Outcome]) -> [String] { kept(outcomes).map { $0.id } }

    /// Pure byte formatter so totals render identically in tests and app.
    static func human(_ bytes: Int) -> String {
        if bytes < 1000 { return "\(bytes) B" }
        let units = ["KB", "MB", "GB", "TB"]
        let exp = min(units.count, max(1, Int(log(Double(bytes)) / log(1000.0))))
        let value = Double(bytes) / pow(1000.0, Double(exp))
        let rounded = (value >= 100 || value == value.rounded(.towardZero))
            ? String(format: "%.0f", value)
            : String(format: "%.1f", value)
        return "\(rounded) \(units[exp - 1])"
    }
}

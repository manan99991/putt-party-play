import Foundation

/// The shape of a reel or trailer.
enum ReelShape: String, CaseIterable, Identifiable, Sendable { case tall, square, wide
    var id: String { rawValue }
    var title: String { self == .tall ? "Tall" : self == .square ? "Square" : "Wide" }
    var size: CGSize { self == .tall ? CGSize(width: 1080, height: 1920) : self == .square ? CGSize(width: 1080, height: 1080) : CGSize(width: 1920, height: 1080) }
    /// The shape that cuts the least off what was picked: wide when most of it is wide, else tall.
    static func fitting(_ sizes: [CGSize]) -> ReelShape { sizes.filter { $0.width > $0.height * 1.1 }.count * 2 > sizes.count ? .wide : .tall }
}

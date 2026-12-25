import Foundation
/// What the app's own files lend these: only the size of a file.
enum SizeTarget { static func fileSize(_ url: URL) -> Int? { (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.intValue } }
enum BeatReel {}
enum Trailer {}
enum FunnyMoment {}

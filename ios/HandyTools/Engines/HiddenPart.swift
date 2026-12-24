import AVFoundation

/// What was cut off a clip but is still in its file. A cut that only copies has to start at a key picture, so the pictures before
/// the cut stay in, and only a note in the file (its edit list) says not to show them: another app can bring them back. (24 Dec)
enum HiddenPart {
    static let words = "The cut part may still be inside this file."
    private static let lock = NSLock(); nonisolated(unsafe) private static var marked: Set<String> = []
    /// Files that could only be copied: said wherever they're shown.
    static func mark(_ u: URL) { lock.lock(); marked.insert(u.lastPathComponent); lock.unlock() }
    static func mayStay(_ u: URL) -> Bool { lock.lock(); defer { lock.unlock() }; return marked.contains(u.lastPathComponent) }
    #if DEBUG
    nonisolated(unsafe) static var cannot = false       // tests: the phone can't make the pictures again
    #endif
    /// Pictures or sound in the file that it never shows. A few hundredths are normal: encoders put a moment of silence in front of the sound.
    static func inFile(_ url: URL) async -> Bool { await inside(AVURLAsset(url: url)) }
    static func inside(_ asset: AVAsset) async -> Bool {
        guard asset is AVURLAsset else { return false }
        for (kind, slack) in [(AVMediaType.video, 0.05), (.audio, 0.15)] {
            for t in (try? await asset.loadTracks(withMediaType: kind)) ?? [] {
                let pieces = ((try? await t.load(.segments)) ?? []).filter { !$0.isEmpty }.map(\.timeMapping.source)
                guard let from = pieces.map(\.start.seconds).min(), let to = pieces.map(\.end.seconds).max(), (try? await t.load(.canProvideSampleCursors)) == true else { continue }
                // A stretch left out in the middle.
                let row = pieces.sorted { $0.start < $1.start }
                if zip(row, row.dropFirst()).contains(where: { $1.start.seconds - $0.end.seconds > slack }) { return true }
                // The first and last pictures as they lie in the file, whatever the edit list says.
                func times(_ c: AVSampleCursor?, _ step: Int64) -> [Double] {
                    guard let c else { return [] }
                    var out = [c.presentationTimeStamp.seconds]
                    for _ in 0..<64 { guard c.stepInDecodeOrder(byCount: step) == step else { break }; out.append(c.presentationTimeStamp.seconds) }
                    return out.sorted()
                }
                let first = times(t.makeSampleCursorAtFirstSampleInDecodeOrder(), 1), last = times(t.makeSampleCursorAtLastSampleInDecodeOrder(), -1)
                // A picture is hidden when the next one is already there as the clip starts.
                if first.count > 1, first[1] <= from - slack || (first[0] <= from - slack && first[1] <= from + 0.001) { return true }
                if let l = last.last, l >= to + slack { return true }
            }
        }
        return false
    }
}

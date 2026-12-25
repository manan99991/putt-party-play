import Foundation

/// How a reel is cut, as numbers only, so it is tested on any machine.
extension BeatReel {
    /// One piece of the reel: which clip, where in it, how long it lasts in the clip and in the reel.
    struct Cut: Equatable {
        let clip: Int
        let from: Double
        let length: Double      // in the clip
        let lasts: Double       // in the reel (twice `length` for the slow-motion moment)
        var slow: Bool { lasts > length * 1.2 }
    }
    /// For the person's own song: a cut every two beats, or four when the song is fast.
    static func perCut(beat: Double) -> Int { beat * 2 >= 0.75 ? 2 : 4 }
    static func plan(lengths: [Double], beat: Double, beatsPerCut: Int, seconds: Double? = nil) -> (cuts: [Cut], total: Double) {
        let usable = lengths.filter { $0 > 0.2 }
        guard !usable.isEmpty else { return ([], 0) }
        let bar = beat * 4, cutLen = beat * Double(beatsPerCut)
        // Long enough to show everything without dragging: 60% of what was given, 12–60 s, whole bars.
        let want = seconds ?? min(60, max(12, lengths.reduce(0, +) * 0.6))
        let bars = max(2, Int((want / bar).rounded()))
        let total = Double(bars) * bar
        let count = Int((total / cutLen).rounded())
        // Clips take turns; the slow moment is the first cut of the second bar (where the music drops).
        let slowAt = Int((bar / cutLen).rounded())
        var uses = [Int](repeating: 0, count: lengths.count)
        var order: [Int] = []
        for i in 0..<count { let c = i % lengths.count; order.append(c); uses[c] += 1 }
        var seen = [Int](repeating: 0, count: lengths.count)
        var cuts: [Cut] = []
        for (i, c) in order.enumerated() {
            let slow = i == slowAt && count > slowAt + 1
            let need = slow ? cutLen / 2 : cutLen
            let len = min(need, max(0.1, lengths[c]))
            // Skip the shaky first and last moments when there's room; spread this clip's turns through it.
            let margin = min(0.4, max(0, (lengths[c] - len) / 4))
            let room = max(0, lengths[c] - len - 2 * margin)
            let from = margin + room * (Double(seen[c]) + 0.5) / Double(max(1, uses[c]))
            seen[c] += 1
            cuts.append(Cut(clip: c, from: from, length: len, lasts: cutLen))
        }
        return (cuts, total)
    }
}

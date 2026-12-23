import Foundation

/// Guided tuning: one string at a time, measured against THAT string (not just the nearest note), with which way to
/// turn the peg. Pure and unit-tested.
enum TuneGuide {
    /// Each instrument's strings, lowest to highest as they lie on it (MIDI notes; 69 is A4).
    static let tunings: [(String, [Int])] = [
        ("Chromatic", []), ("Guitar", [40, 45, 50, 55, 59, 64]), ("Drop D", [38, 45, 50, 55, 59, 64]), ("Half step down", [39, 44, 49, 54, 58, 63]),
        ("Open G", [38, 43, 50, 55, 59, 62]), ("DADGAD", [38, 45, 50, 55, 57, 62]), ("Bass", [28, 33, 38, 43]), ("Ukulele", [67, 60, 64, 69]),
        ("Violin", [55, 62, 69, 76]), ("Mandolin", [55, 62, 69, 76]), ("Viola", [48, 55, 62, 69]), ("Cello", [36, 43, 50, 57]), ("Banjo", [67, 50, 55, 59, 62])]

    enum Move: Equatable { case wrongString(heard: Double), up(cents: Double), down(cents: Double), inTune }

    /// How far `hz` is from the string's own pitch, and what to do about it.
    static func advice(hz: Double, target: Double) -> Move {
        guard hz > 0, target > 0 else { return .wrongString(heard: hz) }
        let cents = 1200 * log2(hz / target)
        if abs(cents) > 450 { return .wrongString(heard: hz) }     // more than ~a fourth away: another string
        if abs(cents) <= 5 { return .inTune }
        return cents < 0 ? .up(cents: -cents) : .down(cents: cents)
    }

    static func words(_ m: Move) -> String {
        switch m {
        case .wrongString: return "That's a different string — play the one shown"
        case .up(let c): return c > 30 ? "Tune up — tighten the peg" : "Nearly — tighten a touch"
        case .down(let c): return c > 30 ? "Tune down — loosen the peg" : "Nearly — loosen a touch"
        case .inTune: return "In tune — hold it…"
        }
    }
}

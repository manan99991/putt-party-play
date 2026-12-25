import Foundation

/// The sums behind a kept trip, with nothing but numbers in them, so they're tested on any machine.
enum TripSums {
    /// Climb: metres gained. A rise counts from the lowest point to the highest before a real fall (6 m or more), so the GPS's
    /// wobble of a few metres either way adds nothing. (24 Dec: 106 m was counted on a 60 m hill.)
    static func climb(_ heights: [Double]) -> Double {
        guard var low = heights.first else { return 0 }
        var high = low, sum = 0.0
        for h in heights {
            if h > high { high = h }
            if high - h >= 6 { if high - low >= 6 { sum += high - low }; low = h; high = h } else if h < low, high == low { low = h; high = h }
        }
        if high - low >= 6 { sum += high - low }
        return sum
    }
    /// Fewer points on a long road, the shape kept: no more than `most`, ends always in.
    static func thinned<T>(_ r: [T], most: Int = 4000) -> [T] {
        guard r.count > most, most > 1 else { return r }
        let k = Double(r.count - 1) / Double(most - 1); return (0..<most).map { r[Int((Double($0) * k).rounded())] }
    }
}

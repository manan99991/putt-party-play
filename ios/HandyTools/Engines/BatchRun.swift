import Foundation

/// Long work on many files, two at a time (reading, encoding and checking overlap on the phone's own video hardware),
/// with one honest measure of how far along it is: each file counts for its size, so a 2 GB video isn't the same step as a
/// 30 MB one. Counting files made the time left climb while a big one ran (20 Dec, Manan's recording: 5:59 → 7:11).
enum BatchRun {
    /// Results in the order of `items`; nil for one that made nothing. Stops handing out work when cancelled and keeps what's
    /// finished. `report` gets the share done, 0…1, never going back, and how many files are finished.
    static func run<T, R>(_ items: [T], atOnce: Int = 2, weight: (T) -> Double,
                          report: @escaping (Double, Int) -> Void,
                          work: @escaping (T, @escaping (Double) -> Void) async -> R?) async -> [R?] {
        guard !items.isEmpty else { return [] }
        let meter = Meter(items.map { max(1, weight($0)) }, report)
        var out = [R?](repeating: nil, count: items.count)
        await withTaskGroup(of: (Int, R?).self) { group in
            var next = 0
            func add() {
                guard next < items.count, !Task.isCancelled else { return }
                let i = next, item = items[i]; next += 1
                group.addTask { (i, await work(item) { meter.set(i, $0) }) }
            }
            for _ in 0..<max(1, atOnce) { add() }
            for await (i, r) in group { out[i] = r; meter.finish(i); add() }
        }
        return out
    }

    /// A hot or saving phone gets one at a time: slower, but it isn't throttled to a crawl.
    static var comfortable: Int {
        let p = ProcessInfo.processInfo
        return p.isLowPowerModeEnabled || p.thermalState == .serious || p.thermalState == .critical ? 1 : 2
    }

    private final class Meter: @unchecked Sendable {
        private let lock = NSLock(), weights: [Double], total: Double, report: (Double, Int) -> Void
        private var parts: [Double], shown = 0.0, finished = 0
        init(_ w: [Double], _ r: @escaping (Double, Int) -> Void) { weights = w; total = w.reduce(0, +); parts = w.map { _ in 0 }; report = r }
        func set(_ i: Int, _ f: Double) { update { parts[i] = max(parts[i], min(0.99, max(0, f))) } }
        func finish(_ i: Int) { update { parts[i] = 1; finished += 1 } }
        private func update(_ change: () -> Void) {
            lock.lock(); change()
            shown = max(shown, zip(parts, weights).reduce(0) { $0 + $1.0 * $1.1 } / total)
            let s = shown, n = finished; lock.unlock()
            report(s, n)
        }
    }
}

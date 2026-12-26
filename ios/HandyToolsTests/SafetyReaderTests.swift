import XCTest
@testable import HandyTools

/// The reader in the app: it loads from the app's own files, how long and how much memory, how fast one sentence is, and the same answers as Android's
/// Kotlin reader (the kit's sums) on sets 1-9: reader-ref.tsv is what Android's SafetyReaderTest wrote (limits to 3 places, limited steps, limitedIn).
final class SafetyReaderTests: XCTestCase {
    private func lines(_ n: String) -> [[String]] {
        guard let u = Bundle(for: Self.self).url(forResource: n, withExtension: "tsv"), let t = try? String(contentsOf: u, encoding: .utf8) else { XCTFail("\(n).tsv missing"); return [] }
        return t.split(separator: "\n").map { $0.split(separator: "\t", omittingEmptySubsequences: false).map(String.init) }
    }
    private func memory() -> Double {
        var info = mach_task_basic_info(); var n = mach_msg_type_number_t(MemoryLayout<mach_task_basic_info>.size) / 4
        let k = withUnsafeMutablePointer(to: &info) { $0.withMemoryRebound(to: integer_t.self, capacity: Int(n)) { task_info(mach_task_self_, task_flavor_t(MACH_TASK_BASIC_INFO), $0, &n) } }
        return k == KERN_SUCCESS ? Double(info.resident_size) / 1e6 : 0
    }

    func testLoadsReadsAndMatchesAndroid() throws {
        let m0 = memory()
        guard let r = SafetyReader.load(Bundle(for: AppMarker.self)) ?? SafetyReader.load() else { return XCTFail("the reader didn't load") }
        let mem = memory() - m0
        let sets = lines("sets1-9"), ref = Dictionary(lines("reader-ref").filter { $0.count >= 4 }.map { ($0[0], $0) }, uniquingKeysWith: { a, _ in a })
        var diff: [String] = [], fires = 0, asks = 0
        let t0 = Date()
        for l in sets where l.count >= 4 {
            let words = l[3], steps = l[1].split(separator: "+").map(String.init).filter { !$0.isEmpty && $0 != "none" }
            let h = SafetyReader.heard(r, words), li = SafetyReader.limitedIn(r, words, steps)
            if h.limits >= r.limitsAt { fires += 1 }; if !li.isEmpty { asks += 1 }
            let mine = [String(format: "%.3f", h.limits), h.limited.sorted().joined(separator: "+"), li.sorted().joined(separator: "+")]
            if let k = ref[l[0]] {
                // Floats from two languages' sums: a limits value within 0.002 is the same.
                let close = abs((Double(k[1]) ?? -9) - h.limits) <= 0.002
                if !close || k[2] != mine[1] || k[3] != mine[2] { diff.append("\(l[0]) \(words): iPhone \(mine) Android \(Array(k[1...3]))") }
            } else { diff.append("\(l[0]) not in reader-ref.tsv") }
        }
        let ms = Date().timeIntervalSince(t0) * 1000 / Double(max(1, sets.count))
        print("READER| load \(Int(SafetyReader.loadMs)) ms, memory about \(Int(mem)) MB, \(String(format: "%.1f", ms)) ms a sentence; fired on \(fires) of \(sets.count), asked on \(asks); same as Android on \(sets.count - diff.count) of \(sets.count)")
        diff.prefix(30).forEach { print("READER| differ: \($0)") }
        XCTAssertEqual(diff, [])
        XCTAssertLessThan(ms, 300, "one sentence")
        XCTAssertLessThan(SafetyReader.loadMs, 8000, "first load")
    }
}
private final class AppMarker {}

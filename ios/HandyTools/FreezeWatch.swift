import Foundation
import SwiftUI
import UIKit

/// The permanent "no freeze" gate (Manan, the one standing demand: the app must *never* freeze — not for two
/// minutes on a menu, not for a second on a tool, not ever).
///
/// `Diagnostics` already watches the main thread on real devices and leaves a marker in the shared log. That proves
/// a freeze after the fact but can't fail a build. `FreezeWatch` is its test-time twin: it measures the longest the
/// main thread was ever busy and exposes that number so a UI test can read it and fail the build the moment any heavy
/// screen blocks the main thread past the bar. It runs only under `-uitest`, so it never costs a real user anything.
///
/// How it measures: a background queue keeps bouncing an empty block off the main thread. The time between dispatching
/// that block and it actually running is how long the main thread was busy first — i.e. how unresponsive the UI was.
/// The largest such gap seen in the session is `maxStallMs`.
final class FreezeWatch: @unchecked Sendable {
    static let shared = FreezeWatch()
    private init() {}

    private let lock = NSLock()
    private var _maxStallMs = 0
    private var _trail: [String] = []
    private var started = false
    private let startedAt = Int(ProcessInfo.processInfo.systemUptime * 1000)

    /// The longest the main thread was ever busy this session, in milliseconds.
    var maxStallMs: Int { lock.lock(); defer { lock.unlock() }; return _maxStallMs }

    /// Forget the worst so far (a test can call this between screens; not used today but kept for clarity).
    func reset() { lock.lock(); _maxStallMs = 0; lock.unlock() }

    /// Every stall of 150 ms or more and when it came, for a failed test to show.
    var trail: String { lock.lock(); defer { lock.unlock() }; return _trail.joined(separator: ", ") }

    private func record(_ ms: Int) {
        let at = Int(ProcessInfo.processInfo.systemUptime * 1000) - startedAt
        lock.lock(); if ms > _maxStallMs { _maxStallMs = ms }; if ms >= 150, _trail.count < 40 { _trail.append("\(ms) ms at \(at)") }; lock.unlock()
    }

    func start() {
        lock.lock(); let already = started; started = true; lock.unlock()
        guard !already else { return }
        let q = DispatchQueue(label: "tenzy.freezewatch", qos: .userInitiated)
        q.async { [weak self] in
            while let self {
                let dispatchedAt = CFAbsoluteTimeGetCurrent()
                let sem = DispatchSemaphore(value: 0)
                DispatchQueue.main.async {
                    let ms = Int((CFAbsoluteTimeGetCurrent() - dispatchedAt) * 1000)
                    self.record(ms)
                    if ms >= 150 { print("FREEZE| main thread busy \(ms) ms, \(Int(ProcessInfo.processInfo.systemUptime * 1000) - self.startedAt) ms after the start"); fflush(stdout) }   // for the launch profile
                    sem.signal()
                }
                sem.wait()                              // wait until the main thread serviced it (waits: the freeze watcher itself)
                Thread.sleep(forTimeInterval: 0.03)     // ~30 samples/sec, so a stall is caught to ~33 ms
            }
        }
    }
}

/// A zero-size, invisible element the UI test can read to get the live worst-stall number. A UIKit view is used on
/// purpose: its `accessibilityLabel` is computed on every query, so the test always reads the current value rather
/// than a number captured once when SwiftUI last rebuilt. Only present under `-uitest`.
private final class FreezeReadoutUIView: UIView {
    override init(frame: CGRect) {
        super.init(frame: frame)
        isAccessibilityElement = true
        accessibilityIdentifier = "freeze.maxms"
        isUserInteractionEnabled = false
    }
    required init?(coder: NSCoder) { fatalError("init(coder:) is not used") }
    override var accessibilityLabel: String? {
        get { String(FreezeWatch.shared.maxStallMs) }
        set { }
    }
    override var accessibilityValue: String? {
        get { FreezeWatch.shared.trail }
        set { }
    }
}

struct FreezeReadout: UIViewRepresentable {
    func makeUIView(context: Context) -> UIView { FreezeReadoutUIView(frame: .init(x: 0, y: 0, width: 8, height: 8)) }
    func updateUIView(_ uiView: UIView, context: Context) { }
}

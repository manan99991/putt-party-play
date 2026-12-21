import XCTest
import SwiftUI
import ActivityKit
@testable import HandyTools

/// The Lock Screen's view of a long job: what it says, what it draws, and that it appears and goes with the job.
@MainActor final class JobLiveTests: XCTestCase {

    func testItSaysTheTimeLeftOnlyWhenItCanKnow() {
        XCTAssertNil(JobLive.state(fraction: nil, elapsed: 30).fraction, "no figure must draw no bar")
        XCTAssertNil(JobLive.state(fraction: 0.01, elapsed: 30).fraction)
        // A quarter done in 10 s leaves 30 s; a tenth done in 60 s leaves 9 min.
        XCTAssertEqual(JobLive.state(fraction: 0.25, elapsed: 10).line, String(format: L("About %d seconds left"), 30))
        XCTAssertEqual(JobLive.state(fraction: 0.10, elapsed: 60).line, String(format: L("About %d min left"), 9))
        XCTAssertEqual(JobLive.state(fraction: 0.95, elapsed: 20).line, L("Almost done"))
        XCTAssertEqual(JobLive.state(fraction: 1, elapsed: 20).line, L("Finishing up…"))
    }

    func testTheBarIsAsLongAsTheJobIsFar() throws {
        for f in [0.25, 0.75] {
            let img = try picture(JobBar(fraction: f, tint: .cyan).frame(width: 200, height: 6).background(.black))
            let lit = try cyanShare(img)
            XCTAssertEqual(lit, f, accuracy: 0.04, "the bar shows \(lit) for a job \(f) done")
        }
    }

    func testAPausedJobLooksDifferentFromALiveOne() throws {
        let s = JobAttributes.ContentState(fraction: 0.5, line: "About 30 seconds left")
        func card(_ stale: Bool) throws -> CGImage {
            try picture(JobLockView(title: "Shrink Videos", paused: "Paused by iOS. Open Tenzy to finish it.", state: s, stale: stale)
                .frame(width: 360).background(.black))
        }
        let live = try card(false), paused = try card(true)
        XCTAssertGreaterThan(try cyanShare(live), 0.01)
        XCTAssertEqual(try cyanShare(paused), 0, accuracy: 0.001, "a paused job must not look live")
        XCTAssertLessThan(live.height, 160 * 2, "iOS cuts a Lock Screen card off at 160 points")
    }

    func testItAppearsWithALongJobAndGoesWithIt() async throws {
        try XCTSkipUnless(ActivityAuthorizationInfo().areActivitiesEnabled, "Live Activities are off on this simulator")
        try XCTSkipUnless(UIApplication.shared.applicationState == .active, "iOS starts one only while the app is on screen")
        await JobLive.clearLeftovers()
        let page = JobLive.begin("Shrink Videos"), engine = JobLive.begin("Shrink Videos")
        JobLive.report(0.4)
        try await Task.sleep(for: .seconds(JobLive.after + 2))
        XCTAssertEqual(Activity<JobAttributes>.activities.count, 1, "two holders, one card")
        XCTAssertEqual(Activity<JobAttributes>.activities.first?.content.state.fraction ?? 0, 0.4, accuracy: 0.011)
        JobLive.end(engine)
        XCTAssertTrue(JobLive.running, "the page still has work")
        JobLive.end(page)
        try await Task.sleep(for: .seconds(2))
        XCTAssertFalse(JobLive.running)
        XCTAssertTrue(Activity<JobAttributes>.activities.allSatisfy { $0.activityState != .active }, "left on the Lock Screen")
    }

    func testAQuickJobNeverShowsOne() async throws {
        await JobLive.clearLeftovers()
        let t = JobLive.begin("Shrink Photos")
        try await Task.sleep(for: .seconds(1))
        JobLive.end(t)
        try await Task.sleep(for: .seconds(JobLive.after))
        XCTAssertTrue(Activity<JobAttributes>.activities.allSatisfy { $0.activityState != .active })
    }

    private func picture<V: View>(_ v: V) throws -> CGImage {
        let r = ImageRenderer(content: v); r.scale = 2
        return try XCTUnwrap(r.cgImage)
    }

    private func cyanShare(_ img: CGImage) throws -> Double {
        let w = img.width, h = img.height
        var px = [UInt8](repeating: 0, count: w * h * 4)
        let ctx = try XCTUnwrap(CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                                          space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        ctx.draw(img, in: CGRect(x: 0, y: 0, width: w, height: h))
        var n = 0
        for i in stride(from: 0, to: px.count, by: 4) where Int(px[i + 2]) - Int(px[i]) > 90 && px[i + 1] > 120 { n += 1 }
        return Double(n) / Double(w * h)
    }
}

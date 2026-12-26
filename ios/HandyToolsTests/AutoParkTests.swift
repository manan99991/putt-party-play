import XCTest
import CoreLocation
@testable import HandyTools

/// Save my spot automatically (25 Nov): the rules that decide a drive ended and where the car is, run over recorded
/// situations. "Always accurate": never a red light, never a traffic jam, never a short shuffle in a car park, never a
/// rough fix when a good one exists, and the spot is where you got out (or the garage entrance when underground).
final class AutoParkTests: XCTestCase {
    typealias R = AutoParkRules
    private let t0 = Date(timeIntervalSince1970: 1_800_000_000)
    private func at(_ s: Double) -> Date { t0.addingTimeInterval(s) }
    private func fix(_ s: Double, _ lat: Double, _ acc: Double, speed: Double = 0) -> R.Fix {
        R.Fix(lat: lat, lng: -88.1, accuracy: acc, speed: speed, time: at(s))
    }

    func testUnsureMotionReadingsAreIgnored() {
        XCTAssertEqual(R.motion(automotive: false, walking: true, running: false, stationary: false, confident: false), .unknown)
        XCTAssertEqual(R.motion(automotive: false, walking: true, running: false, stationary: false, confident: true), .walking)
        XCTAssertEqual(R.motion(automotive: false, walking: false, running: false, stationary: true, confident: true), .still)
    }

    func testDrivesKeptAndWaiting() {
        let now = at(100 * 86_400)
        func d(_ endDaysAgo: Double, m: Double, reviewed: Bool = false) -> DriveStore.Drive {
            DriveStore.Drive(start: now.addingTimeInterval(-endDaysAgo * 86_400 - 600), end: now.addingTimeInterval(-endDaysAgo * 86_400),
                             fromLat: 0, fromLng: 0, toLat: 0, toLng: 0, metres: m, reviewed: reviewed)
        }
        let kept = DriveStore.kept([d(1, m: 5000), d(70, m: 5000), d(2, m: 90)], now: now)
        XCTAssertEqual(kept.count, 1, "older than 60 days and shorter than a tenth of a mile are dropped")
        let w = DriveStore.waiting([d(0.2, m: 5000), d(0.1, m: 3000, reviewed: true), d(3, m: 4000)], in: DateInterval(start: now.addingTimeInterval(-86_400), end: now))
        XCTAssertEqual(w.map(\.metres), [5000], "only today's, and never one already looked at")
        XCTAssertEqual(DriveStore.Drive(start: now, end: now, fromLat: 0, fromLng: 0, toLat: 0, toLng: 0, metres: 6760).miles, 4.2)
    }

    func testADriveAfterThePinWasSavedMakesItOutOfDate() {
        let saved = at(0)
        let acts: [(start: Date, motion: R.Motion)] = [(at(-600), .driving), (at(-60), .walking),   // the drive that parked it
                                                       (at(3600), .driving), (at(3600 + 900), .walking)]   // a drive later
        XCTAssertEqual(R.droveSince(saved, activities: acts), at(3600))
        // A minute of "driving" (moving the car in the drive) isn't a drive.
        XCTAssertNil(R.droveSince(saved, activities: [(at(100), .driving), (at(160), .walking)]))
        XCTAssertNil(R.droveSince(saved, activities: [(at(100), .walking), (at(200), .still)]))
    }

    // 29 Nov rebuild: Tenzy closed by iPhone during a drive — on the next open the motion chip's history finds when the
    // drive ended and the fix log places it.
    func testCatchUpFindsTheDriveThatEndedWhileTenzyWasClosed() {
        let pin = at(0)
        let acts: [(start: Date, motion: R.Motion)] = [(at(1000), .driving), (at(1000 + 1500), .walking), (at(4000), .still)]
        let end = R.lastDriveEnd(after: pin, activities: acts)
        XCTAssertEqual(end, at(2500))
        // What is known around then: a precise fix 10 s after getting out wins over the rough ones.
        let log = [fix(2300, 1, 400), fix(2480, 2, 30), fix(2510, 3, 12), fix(3000, 4, 900)]
        XCTAssertEqual(R.place(stop: end!, fixes: log)?.fix.lat, 3); XCTAssertEqual(R.place(stop: end!, fixes: log)?.exact, true)
        // A drive that ended before the pin was saved is already handled.
        XCTAssertNil(R.lastDriveEnd(after: at(3000), activities: acts))
        // A drive still going has no end yet.
        XCTAssertNil(R.lastDriveEnd(after: pin, activities: [(at(1000), .driving)]))
    }

    // 8 Dec (three "Car parked" alerts for one 9:29 park): the pin carries the time of its fix, which in a garage is the
    // entrance, before you got out. Counting from the pin finds the same drive again on every catch-up; counting from the
    // moment already handled finds nothing, so the spot is saved and announced once.
    func testACatchUpNeverSavesTheSameParkTwice() {
        let acts: [(start: Date, motion: R.Motion)] = [(at(1000), .driving), (at(2500), .walking)]
        let pinFix = fix(2400, 1, 40)
        XCTAssertLessThan(pinFix.time, at(2500))                                     // pinned before getting out
        XCTAssertEqual(R.lastDriveEnd(after: pinFix.time, activities: acts), at(2500))  // the old way: found again
        let handled = at(2500)
        XCTAssertNil(R.lastDriveEnd(after: max(pinFix.time, handled), activities: acts))
        // The next real drive is still caught.
        let next = acts + [(at(9000), .driving), (at(9900), .walking)]
        XCTAssertEqual(R.lastDriveEnd(after: max(pinFix.time, handled), activities: next), at(9900))
    }

    /// 5 Dec (Manan): drives were logged that began and ended at the same address. A drive must end 400 m away, or be
    /// a round trip of a mile or more.
    func testADriveThatEndsWhereItStartedIsNotLogged() {
        func d(_ toLat: Double, _ metres: Double) -> DriveStore.Drive {
            DriveStore.Drive(start: Date(), end: Date(), fromLat: 41.7508, fromLng: -88.1535, toLat: toLat, toLng: -88.1535, metres: metres)
        }
        XCTAssertFalse(DriveStore.isRealDrive(d(41.7508, 350)), "jitter in place")
        XCTAssertFalse(DriveStore.isRealDrive(d(41.7510, 900)), "same spot, under a mile")
        XCTAssertTrue(DriveStore.isRealDrive(d(41.7858, 6760)), "a real drive across town")
        XCTAssertTrue(DriveStore.isRealDrive(d(41.7508, 8000)), "out and back home: a round trip")
        XCTAssertEqual(DriveStore.kept([d(41.7508, 350), d(41.7858, 6760)], now: Date()).count, 1)
    }

    // MARK: 24 Dec: without the background mode

    func testNearHereUnlessTheFixIsFromTheMomentYouGotOut() {
        let stop = at(600)
        XCTAssertEqual(R.place(stop: stop, fixes: [fix(610, 1, 12)])?.exact, true)
        let later = R.place(stop: stop, fixes: [fix(780, 1, 12)])!; XCTAssertFalse(later.exact, "three minutes on you've walked away"); XCTAssertEqual(later.within, 12 + 252, accuracy: 1)
        let before = R.place(stop: stop, fixes: [fix(580, 1, 12)])!; XCTAssertFalse(before.exact, "twenty seconds before, the car was still moving"); XCTAssertEqual(before.within, 312, accuracy: 1)
        XCTAssertEqual(R.place(stop: stop, fixes: [fix(605, 1, 60)])?.exact, false, "iPhone's arrival point is never exact")
        XCTAssertEqual(R.place(stop: stop, fixes: [fix(605, 2, 90), fix(800, 3, 8), fix(300, 4, 5)])?.fix.lat, 2, "the one that can be off least")
        XCTAssertNil(R.place(stop: stop, fixes: [fix(600, 1, 900), fix(1200, 2, 10), fix(100, 3, 5)]), "beyond 500 m it says nothing")
    }
    func testARedLightOrAJamIsNotTheEndOfADrive() {
        XCTAssertFalse(R.over(at(600), activities: [(at(600), .still)], now: at(700))); XCTAssertTrue(R.over(at(600), activities: [(at(600), .still)], now: at(790)))
        XCTAssertTrue(R.over(at(600), activities: [(at(600), .walking)], now: at(620))); XCTAssertFalse(R.over(at(600), activities: [(at(600), .still), (at(660), .driving)], now: at(2000)))
    }

    /// iPhone's location manager, counting what it's asked. Anything that keeps running would show here.
    private final class Watched: CLLocationManager {
        var asked: [String] = []
        override var authorizationStatus: CLAuthorizationStatus { .authorizedAlways }
        override func startUpdatingLocation() { asked.append("GPS") }
        override func startMonitoringSignificantLocationChanges() { asked.append("significant") }
        override func startMonitoringVisits() { asked.append("visits") }
        override func stopMonitoringVisits() { asked.append("no visits") }
        override func requestLocation() { asked.append("one fix") }
        override func stopUpdatingLocation() { asked.append("stop") }
        override var allowsBackgroundLocationUpdates: Bool { get { false } set { asked.append("BACKGROUND \(newValue)") } }
    }
    @MainActor func testAnArrivalAsksForOneFixAndThenNothingRuns() async throws {
        let d = UserDefaults.standard, keys = [AutoPark.onKey, AutoPark.handledKey, AutoPark.lastKey], was = keys.map { d.object(forKey: $0) }
        defer { for (k, v) in zip(keys, was) { d.set(v, forKey: k) }; ParkStore.clear(); FixLog.clear() }
        d.set(true, forKey: AutoPark.onKey); d.removeObject(forKey: AutoPark.handledKey); ParkStore.clear(); FixLog.clear()
        let lm = Watched(), p = AutoPark(lm); p.listen(); p.listen(); XCTAssertEqual(lm.asked, ["visits"], "only arrivals are listened for")
        // Got out two minutes ago; iPhone wakes Tenzy.
        let now = Date(), acts: [(start: Date, motion: R.Motion)] = [(now.addingTimeInterval(-1500), .driving), (now.addingTimeInterval(-120), .walking)]
        p.look(acts, since: .distantPast, now: now); XCTAssertEqual(lm.asked, ["visits", "one fix"]); XCTAssertTrue(p.asking)
        p.look(acts, since: .distantPast, now: now); XCTAssertEqual(lm.asked.filter { $0 == "one fix" }.count, 1, "asked twice")
        p.locationManager(lm, didUpdateLocations: [CLLocation(coordinate: .init(latitude: 41.7, longitude: -88.1), altitude: 0, horizontalAccuracy: 10, verticalAccuracy: 5, timestamp: now)])
        try await Task.sleep(nanoseconds: 300_000_000)
        XCTAssertFalse(p.asking); XCTAssertEqual(lm.asked, ["visits", "one fix", "stop"], "something is left running")
        XCTAssertEqual(ParkStore.load()?.latitude ?? 0, 41.7, accuracy: 0.0001); XCTAssertTrue(ParkStore.isNear, "two minutes later isn't exact"); XCTAssertEqual(ParkStore.accuracy ?? 0, 178, accuracy: 5)
        p.look(acts, since: .distantPast, now: now); XCTAssertEqual(lm.asked.count, 3, "the same drive again")
        // No answer from iPhone: ten seconds, then it stops all the same.
        let next: [(start: Date, motion: R.Motion)] = [(now.addingTimeInterval(-1000), .driving), (now.addingTimeInterval(-60), .walking)]
        FixLog.clear(); p.look(next, since: .distantPast, now: now); XCTAssertTrue(p.asking); try await Task.sleep(nanoseconds: 10_800_000_000); XCTAssertFalse(p.asking); XCTAssertEqual(lm.asked.last, "stop"); XCTAssertNotNil(ParkStore.movedAt)
        // Long ago: nothing is asked for at all.
        let old: [(start: Date, motion: R.Motion)] = [(now.addingTimeInterval(-900), .driving), (now.addingTimeInterval(-30), .walking)], n = lm.asked.count
        p.look(old, since: .distantPast, now: now.addingTimeInterval(3600)); XCTAssertEqual(lm.asked.count, n)
        p.turnOff(); XCTAssertEqual(Array(lm.asked.suffix(2)), ["no visits", "stop"])
        XCTAssertFalse(lm.asked.contains { $0.hasPrefix("BACKGROUND") || $0 == "GPS" || $0 == "significant" })
    }
    /// The mode is gone from the app, and nothing in the build asks for what needs it.
    @MainActor func testTheAppHasNoBackgroundLocation() throws {
        XCTAssertEqual(Bundle.main.object(forInfoDictionaryKey: "UIBackgroundModes") as? [String], ["audio", "fetch", "processing"])
        let near = AutoPark.words(at: Date(), within: 180), there = AutoPark.words(at: Date(), within: nil); XCTAssertNotEqual(near.title, there.title); XCTAssertTrue(near.title.contains("near"))
    }
}

import Foundation
import CoreLocation
import CoreMotion
import UIKit
import UserNotifications

/// Save about where I parked, by itself. Off until the person switches it on in Find my car.
///
/// 24 Dec 2026, after App Review (2.5.4): Tenzy no longer has the "location" background mode, so there is no GPS during a drive and
/// `allowsBackgroundLocationUpdates` may never be set to true (without the mode that ends the app). What it uses needs no mode:
///  • with Always, iPhone's visit service tells Tenzy when the phone has arrived somewhere, a few minutes later, also when Tenzy is closed.
///    It's iPhone's own, and the lightest there is. (Significant changes were dropped too: they bring nothing for this, and cost more.);
///  • the motion history, which iPhone keeps for seven days, says when the last drive ended;
///  • one single fix is asked for when Tenzy is woken or opened within a few minutes of that, and then nothing runs.
/// It says "near here" unless a precise fix was taken as you got out. The old way, GPS all through the drive, is kept in ios/Parked.

/// The rules, pure so recorded drives prove them (AutoParkTests).
enum AutoParkRules {
    struct Fix: Equatable {
        var lat: Double
        var lng: Double
        var accuracy: Double
        var speed: Double
        var time: Date
    }

    enum Motion: Equatable { case driving, walking, still, unknown }

    /// A drive counts once it has lasted two minutes: a car moved across a car park isn't a parking event worth a pin,
    /// and a moment of "automotive" from a bumpy walk isn't a drive.
    static let minDrive: TimeInterval = 120
    /// Still, not driving, for this long after a drive also means parked (a traffic jam is over by then).
    static let stillWait: TimeInterval = 180

    /// Where the car is, given the moment you got out, and how far off that can be.
    struct Place: Equatable {
        var fix: Fix
        /// The car is within this many metres.
        var within: Double
        /// Taken as you got out, and precise: only then is it "where you parked". Otherwise it's "near here".
        var exact: Bool
    }
    /// A fix taken later can be as far from the car as you walked since; one taken before, as far as the car still drove. What a fix can be off
    /// is its own accuracy plus that, and the one that can be off least is taken. Beyond 500 m it says nothing useful: nil.
    static func place(stop: Date, fixes: [Fix]) -> Place? {
        let all = fixes.filter { $0.accuracy >= 0 }.map { f -> Place in
            let t = f.time.timeIntervalSince(stop), away = t >= 0 ? t * 1.4 : -t * 15
            return Place(fix: f, within: f.accuracy + away, exact: f.accuracy <= 50 && t >= -5 && t <= 30)
        }
        return all.filter { $0.within <= 500 }.min { $0.within < $1.within }
    }
    /// After this long a new fix can't be within 500 m for certain, so none is asked for.
    static let worthAsking: TimeInterval = 330

    /// Is the drive that ended at `end` really over? You walked since, or three minutes went by without driving.
    static func over(_ end: Date, activities: [(start: Date, motion: Motion)], now: Date) -> Bool {
        let after = activities.filter { $0.start >= end }
        if after.contains(where: { $0.motion == .driving }) { return false }
        return after.contains { $0.motion == .walking } || now.timeIntervalSince(end) >= stillWait
    }

    static func metres(_ a: Fix, _ b: Fix) -> Double {
        let r = 6_371_000.0, p1 = a.lat * .pi / 180, p2 = b.lat * .pi / 180
        let dp = (b.lat - a.lat) * .pi / 180, dl = (b.lng - a.lng) * .pi / 180
        let h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }

    /// The first real drive (two minutes or more of driving) that began after `since`, from the motion chip's history.
    /// Find my car uses it to tell a pin left from before the last drive (29 Nov: a 5-day-old pin while the car was home).
    static func droveSince(_ since: Date, activities: [(start: Date, motion: Motion)]) -> Date? {
        let acts = activities.sorted { $0.start < $1.start }
        var begin: Date?
        for (i, a) in acts.enumerated() {
            if a.motion == .driving { if begin == nil, a.start > since { begin = a.start } }
            else if a.motion != .unknown, let b = begin {
                if a.start.timeIntervalSince(b) >= minDrive { return b }
                begin = nil
            }
            if i == acts.count - 1, let b = begin, Date().timeIntervalSince(b) >= minDrive { return b }
        }
        return nil
    }

    /// The end of the last real drive (two minutes or more) that ended after `since`, from the motion chip's history:
    /// the moment it turned to walking or still. Nil if no drive ended since (or one is still going).
    static func lastDriveEnd(after since: Date, activities: [(start: Date, motion: Motion)]) -> Date? {
        let acts = activities.sorted { $0.start < $1.start }
        var begin: Date?, end: Date?
        for a in acts {
            if a.motion == .driving { if begin == nil { begin = a.start } }
            else if a.motion == .walking || a.motion == .still, let b = begin {
                if a.start.timeIntervalSince(b) >= minDrive, a.start > since { end = a.start }
                begin = nil
            }
        }
        return end
    }

    static func motion(automotive: Bool, walking: Bool, running: Bool, stationary: Bool, confident: Bool) -> Motion {
        guard confident else { return .unknown }
        if automotive && !stationary { return .driving }
        if walking || running { return .walking }
        if stationary && !automotive { return .still }
        if automotive { return .driving }   // stopped at a light: still a drive
        return .unknown
    }
}

/// The part that talks to iPhone: hears of an arrival, looks up the drive, saves the spot, stops.
@MainActor
final class AutoPark: NSObject, ObservableObject, CLLocationManagerDelegate {
    static let shared = AutoPark()
    static let onKey = "autopark.on"
    static let lastKey = "autopark.last"
    /// The moment you got out for the last drive already handled, so a later catch-up never saves (and announces) it again.
    static let handledKey = "autopark.handledEnd"
    static var handledEnd: Date? { UserDefaults.standard.object(forKey: handledKey) as? Date }

    @Published private(set) var authorization: CLAuthorizationStatus = .notDetermined
    @Published private(set) var precise = true
    /// What the motion chip says right now, for the Test run.
    @Published private(set) var motionNow: AutoParkRules.Motion = .unknown
    /// The one fix is being asked for. Nothing else ever runs.
    @Published private(set) var asking = false

    static var isOn: Bool { UserDefaults.standard.bool(forKey: onKey) }
    static var lastSaved: Date? { UserDefaults.standard.object(forKey: lastKey) as? Date }
    /// Can this device tell when a drive ends? iPhones can. An iPad can't: it has no motion history, so there the switch isn't shown but the reason is.
    static var canTell: Bool {
        guard UIDevice.current.userInterfaceIdiom == .phone else { return false }
        #if targetEnvironment(simulator)
        return true          // a simulated iPhone has no motion chip; its pages should look like an iPhone's
        #else
        return CMMotionActivityManager.isActivityAvailable()
        #endif
    }

    private let lm: CLLocationManager
    private let motion = CMMotionActivityManager()
    private var arrivals = false
    private var waiting: Date?
    private var limit: Task<Void, Never>?
    private var held: UIBackgroundTaskIdentifier = .invalid

    override convenience init() { self.init(CLLocationManager()) }
    init(_ manager: CLLocationManager) {
        lm = manager
        super.init()
        lm.delegate = self
        authorization = lm.authorizationStatus
        precise = lm.accuracyAuthorization == .fullAccuracy
    }

    var allowed: Bool { authorization == .authorizedWhenInUse || authorization == .authorizedAlways }

    /// At every launch, also when iPhone starts Tenzy for an arrival: listen for the next one, and look whether a drive has ended.
    func resume() {
        guard Self.isOn, Self.canTell, !Launch.uitest, !Launch.screenshots else { return }
        listen()
        catchUp()
    }
    /// Only with Always: iPhone gives arrivals to no app without it.
    func listen() {
        guard Self.isOn, authorization == .authorizedAlways, !arrivals else { return }
        arrivals = true
        lm.startMonitoringVisits()
    }

    /// The switch on Find my car. Asks for location if it hasn't been asked yet, Motion & Fitness, and notifications.
    func turnOn() {
        guard Self.canTell || Launch.uitest else { return }
        UserDefaults.standard.set(true, forKey: Self.onKey)
        if lm.authorizationStatus == .notDetermined { lm.requestWhenInUseAuthorization() }
        else if lm.authorizationStatus == .authorizedWhenInUse { lm.requestAlwaysAuthorization() }
        askMotion()
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
        resume()
    }

    func turnOff() {
        UserDefaults.standard.set(false, forKey: Self.onKey)
        arrivals = false; lm.stopMonitoringVisits()
        rest()
        FixLog.clear()
    }

    /// Ask the motion chip about the last minute: shows the Motion & Fitness prompt the first time, and tells the Test
    /// run what Tenzy sees right now.
    func askMotion() {
        guard CMMotionActivityManager.isActivityAvailable() else { return }
        motion.queryActivityStarting(from: Date().addingTimeInterval(-60), to: Date(), to: .main) { [weak self] acts, _ in
            MainActor.assumeIsolated {
                guard let self, let a = acts?.last else { return }
                self.motionNow = Self.kind(a)
            }
        }
    }

    static var motionAllowed: Bool { CMMotionActivityManager.authorizationStatus() == .authorized }

    // MARK: A drive has ended

    /// Every launch, every time Tenzy comes to the front, and every arrival: did a drive end since the last one dealt with?
    func catchUp() {
        if Launch.uitest, Launch.args.contains("-autoparkfake") { fakeCatchUp(); return }
        guard Self.isOn, Self.canTell, !Launch.uitest, Self.motionAllowed else { return }
        let since = max(ParkStore.date() ?? .distantPast, Self.handledEnd ?? .distantPast, Date().addingTimeInterval(-7 * 86_400))
        motion.queryActivityStarting(from: since, to: Date(), to: .main) { [weak self] acts, _ in
            MainActor.assumeIsolated {
                guard let self, let acts else { return }
                self.look(acts.map { (start: $0.startDate, motion: Self.kind($0)) }, since: since)
            }
        }
    }

    func look(_ list: [(start: Date, motion: AutoParkRules.Motion)], since: Date, now: Date = Date()) {
        guard waiting == nil, let end = AutoParkRules.lastDriveEnd(after: since, activities: list), end > (Self.handledEnd ?? .distantPast),
              AutoParkRules.over(end, activities: list, now: now) else { return }
        let known = AutoParkRules.place(stop: end, fixes: FixLog.all())
        // One fix, only while it can still say something better.
        if known?.exact != true, allowed, now.timeIntervalSince(end) <= AutoParkRules.worthAsking { ask(for: end) } else { settle(end, known) }
    }

    /// One fix, for ten seconds at most, and then nothing runs: no arrow, no battery.
    private func ask(for end: Date) {
        waiting = end; asking = true
        if held == .invalid { held = UIApplication.shared.beginBackgroundTask(withName: "tenzy.parked") { [weak self] in MainActor.assumeIsolated { self?.answered() } } }
        lm.desiredAccuracy = kCLLocationAccuracyBest
        lm.requestLocation()
        limit = Task { [weak self] in try? await Task.sleep(for: .seconds(10)); if !Task.isCancelled { self?.answered() } }
    }
    private func answered() {
        guard let end = waiting else { return }
        rest()
        settle(end, AutoParkRules.place(stop: end, fixes: FixLog.all()))
    }
    /// Nothing asked for, nothing running, no time held.
    private func rest() {
        limit?.cancel(); limit = nil; waiting = nil; asking = false
        lm.stopUpdatingLocation()
        if held != .invalid { UIApplication.shared.endBackgroundTask(held); held = .invalid }
    }

    private func settle(_ end: Date, _ p: AutoParkRules.Place?) {
        Self.handled(end)
        FixLog.flush()
        guard let p else {
            // Nowhere near enough known: the old pin is out of date, and Find my car says so rather than point at it.
            ParkStore.markMoved(at: end); NotificationCenter.default.post(name: ParkNow.saved, object: nil); return
        }
        // Same spot and time as the saved pin: nothing new (8 Dec: three alerts for one parking).
        if Self.alreadySaved(p.fix, end) { return }
        ParkStore.keepPrevious()
        ParkStore.save(CLLocationCoordinate2D(latitude: p.fix.lat, longitude: p.fix.lng), at: end)
        ParkStore.setAuto(accuracy: p.within, near: !p.exact)
        UserDefaults.standard.set(Date(), forKey: Self.lastKey)
        Self.notify(at: end, within: p.exact ? nil : p.within)
        NotificationCenter.default.post(name: ParkNow.saved, object: nil)
    }

    static func handled(_ stop: Date) {
        if handledEnd.map({ stop > $0 }) ?? true { UserDefaults.standard.set(stop, forKey: handledKey) }
    }

    /// The saved pin is already this one: within two minutes and 60 m.
    static func alreadySaved(_ f: AutoParkRules.Fix, _ end: Date) -> Bool {
        guard let at = ParkStore.date(), let c = ParkStore.load(), abs(at.timeIntervalSince(end)) < 120 else { return false }
        return AutoParkRules.metres(f, AutoParkRules.Fix(lat: c.latitude, lng: c.longitude, accuracy: 0, speed: 0, time: at)) < 60
    }

    static func words(at: Date, within: Double?) -> (title: String, body: String) {
        let time = at.formatted(date: .omitted, time: .shortened)
        guard let within else { return (L("Car parked"), String(format: L("Saved where you parked at %@. Tap to see it and walk back."), time)) }
        return (L("Parked near here"), String(format: L("Saved about where you parked at %1$@, within %2$@. Tap to see it."), time, GeoFormat.distance(within, metric: Locale.current.measurementSystem != .us)))
    }
    static func notify(at: Date, within: Double? = nil, test: Bool = false) {
        let c = UNMutableNotificationContent(), w = words(at: at, within: within)
        c.title = (test ? AlertWords.test : "") + w.title; c.body = w.body
        c.sound = .default
        c.userInfo = ["open": "gpsdash"]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: test ? "autopark-test-\(UUID().uuidString)" : "autopark-\(Int(at.timeIntervalSince1970 / 60))", content: c,
                                                                     trigger: UNTimeIntervalNotificationTrigger(timeInterval: test ? 5 : 1, repeats: false)))
    }

    nonisolated static func kind(_ a: CMMotionActivity) -> AutoParkRules.Motion {
        AutoParkRules.motion(automotive: a.automotive, walking: a.walking, running: a.running, stationary: a.stationary,
                             confident: a.confidence != .low)
    }

    /// UI tests (-autoparkfake): the 29 Nov case played through the real catch-up — a pin at the mall from 5 days ago,
    /// Tenzy closed during the drive home, the drive ending 10 minutes ago in a garage where the best fix logged was
    /// rough. The motion history is the one the chip would give; everything after that is the real code.
    private func fakeCatchUp() {
        let now = Date()
        ParkStore.save(CLLocationCoordinate2D(latitude: 41.7230, longitude: -88.2040), at: now.addingTimeInterval(-5 * 86_400))   // the mall
        FixLog.clear()
        FixLog.add([AutoParkRules.Fix(lat: 41.7100, lng: -88.1700, accuracy: 20, speed: 14, time: now.addingTimeInterval(-900)),   // on the road
                    AutoParkRules.Fix(lat: 41.7015, lng: -88.1430, accuracy: 35, speed: 6, time: now.addingTimeInterval(-660)),    // turning in
                    AutoParkRules.Fix(lat: 41.7012, lng: -88.1425, accuracy: 300, speed: 0, time: now.addingTimeInterval(-590))],  // in the garage
                   now: now)
        let history: [(start: Date, motion: AutoParkRules.Motion)] = [(now.addingTimeInterval(-1800), .driving), (now.addingTimeInterval(-600), .walking), (now.addingTimeInterval(-300), .still)]
        guard let end = AutoParkRules.lastDriveEnd(after: ParkStore.date() ?? .distantPast, activities: history) else { return }
        let log = FixLog.all()
        settle(end, AutoParkRules.place(stop: end, fixes: log))
    }

    // MARK: CLLocationManagerDelegate

    /// Fixes from the GPS Dashboard while it's open (its speed and HUD in use during a drive) help too: then the spot can be exact.
    func saw(_ locations: [CLLocation]) {
        guard Self.isOn else { return }
        FixLog.add(locations.map { AutoParkRules.Fix(lat: $0.coordinate.latitude, lng: $0.coordinate.longitude, accuracy: $0.horizontalAccuracy, speed: max(0, $0.speed), time: $0.timestamp) })
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let s = manager.authorizationStatus, p = manager.accuracyAuthorization == .fullAccuracy
        Task { @MainActor in
            self.authorization = s; self.precise = p
            // Step two of Apple's prompt: once While Using is allowed, ask once for Always.
            if s == .authorizedWhenInUse, Self.isOn, !UserDefaults.standard.bool(forKey: "autopark.askedAlways") {
                UserDefaults.standard.set(true, forKey: "autopark.askedAlways")
                self.lm.requestAlwaysAuthorization()
            }
            if s != .authorizedAlways { self.arrivals = false }
            self.resume()
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        Task { @MainActor in self.answered() }
    }
    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        Task { @MainActor in self.saw(locations); self.answered() }
    }
    /// Arrived somewhere. iPhone's point for it is the place, not the car: never better than 60 m.
    nonisolated func locationManager(_ manager: CLLocationManager, didVisit visit: CLVisit) {
        let f = AutoParkRules.Fix(lat: visit.coordinate.latitude, lng: visit.coordinate.longitude, accuracy: max(60, visit.horizontalAccuracy), speed: 0,
                                  time: visit.arrivalDate == .distantPast ? Date() : visit.arrivalDate)
        Task { @MainActor in
            guard Self.isOn else { return }
            FixLog.add([f])
            self.catchUp()
        }
    }
}

/// The last day of places iPhone told automatic parking about, on disk (only while the switch is on), so the moment a
/// drive ended can still be placed after iPhone closed or restarted Tenzy. Never leaves the phone; cleared when the
/// switch is turned off.
enum FixLog {
    static let keep: TimeInterval = 24 * 3600
    static let most = 600
    private static var url: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("autopark-fixes.json")
    }
    private struct Row: Codable { var lat, lng, acc, speed, t: Double }
    // Held in memory and written at most every 15 s (a fix a second while driving would otherwise rewrite the file
    // each second), and right away when asked (a spot saved, the drive ended, the app leaving).
    nonisolated(unsafe) private static var cache: [AutoParkRules.Fix]?
    nonisolated(unsafe) private static var written = Date.distantPast
    private static func load() -> [AutoParkRules.Fix] {
        guard let d = try? Data(contentsOf: url), let rows = try? SafeList.decode([Row].self, from: d) else { return [] }
        return rows.map { AutoParkRules.Fix(lat: $0.lat, lng: $0.lng, accuracy: $0.acc, speed: $0.speed, time: Date(timeIntervalSince1970: $0.t)) }
    }
    static func all() -> [AutoParkRules.Fix] { if cache == nil { cache = load() }; return cache ?? [] }
    static func add(_ new: [AutoParkRules.Fix], now: Date = Date()) {
        let good = new.filter { $0.accuracy >= 0 && $0.accuracy <= 1000 }
        guard !good.isEmpty else { return }
        cache = Array((all() + good).filter { now.timeIntervalSince($0.time) <= keep }.suffix(most))
        if now.timeIntervalSince(written) >= 15 { flush(now: now) }
    }
    static func flush(now: Date = Date()) {
        guard let rows = cache?.map({ Row(lat: $0.lat, lng: $0.lng, acc: $0.accuracy, speed: $0.speed, t: $0.time.timeIntervalSince1970) }) else { return }
        written = now
        try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let d = try? JSONEncoder().encode(rows) { try? d.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }
    static func clear() { cache = []; try? FileManager.default.removeItem(at: url) }
}

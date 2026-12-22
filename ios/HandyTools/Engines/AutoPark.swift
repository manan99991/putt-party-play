import Foundation
import CoreLocation
import CoreMotion
import UIKit
import UserNotifications

/// Save where I parked, by itself (Manan, 24 Nov: "independent of anything the user does on the device, always accurate,
/// and it has to work" — and "build around existing permissions"). No CarPlay, Bluetooth or Shortcuts, and no Always
/// location: only the While Using location Tenzy already asks for, and Motion & Fitness, which it already declares.
///
/// How: when the person switches it on, Tenzy keeps a background location session (iOS 17+, `CLBackgroundActivitySession`,
/// which lets a While Using app keep receiving location; iPhone shows the blue location pill while it's on). Away from
/// the car it listens at cell-tower accuracy, which costs almost nothing; when the motion chip or the speed says you're
/// driving, it turns GPS up; when you get out and walk, it saves the spot from a fresh fix right there, notifies you,
/// and turns GPS back down. Everything stays on the phone.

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
    /// Faster than this (25 km/h, 16 mph) is a car, whatever the motion chip says.
    static let carSpeed = 7.0
    /// Still, not driving, for this long after a drive also means parked (you sat in the car before getting out).
    static let stillWait: TimeInterval = 180
    /// A few seconds of walking, so a jolt in traffic isn't taken for getting out.
    static let walkWait: TimeInterval = 5

    static func driving(motion: Motion, speed: Double) -> Bool { motion == .driving || speed >= carSpeed }

    // MARK: Resting at home (30 Nov: the blue location arrow was on all day at home)
    /// iPhone shows the blue arrow for as long as a background location session is held, even if the phone sits still.
    /// So at home, where nothing needs watching, the session is let go; it comes back the moment Tenzy is opened, and
    /// whenever the phone is away from home (where a drive can start).
    static let restAfter: TimeInterval = 20 * 60
    static let homeRadius = 150.0
    /// Still this long during the night (1–5 am) at a good fix: that place is home.
    static let homeLearnAfter: TimeInterval = 60 * 60

    static func isNight(_ d: Date, calendar: Calendar = .current) -> Bool { (1...4).contains(calendar.component(.hour, from: d)) }

    /// Is this place home? Learned from a long still stretch in the night, at a fix good enough to trust.
    static func learnsHome(stillFor: TimeInterval, now: Date, fix: Fix?, calendar: Calendar = .current) -> Bool {
        guard let fix, fix.accuracy >= 0, fix.accuracy <= 100 else { return false }
        return stillFor >= homeLearnAfter && isNight(now, calendar: calendar)
    }

    /// Let go of the location session (and the arrow)? Only when not on a drive, the phone has been still for a while,
    /// and the last good fix is at home.
    static func restsAtHome(tracking: Bool, stillFor: TimeInterval, distanceToHome: Double?) -> Bool {
        guard !tracking, stillFor >= restAfter, let d = distanceToHome else { return false }
        return d <= homeRadius
    }

    /// How far a drive went, in metres, along the GPS fixes taken during it (25 Nov, drives into the mileage log).
    /// Rough fixes (worse than 65 m) are left out, and a jump no car could make (faster than 70 m/s, 157 mph) is a bad
    /// reading, not distance. Straight lines between fixes taken every few metres follow the road closely.
    static func distance(_ fixes: [Fix]) -> Double {
        let good = fixes.filter { $0.accuracy >= 0 && $0.accuracy <= 65 }.sorted { $0.time < $1.time }
        var total = 0.0
        var last: Fix?
        for f in good {
            if let l = last {
                let d = metres(l, f), t = f.time.timeIntervalSince(l.time)
                if t > 0, d / t > 70 { continue }      // a glitch: skip this fix, keep measuring from the last good one
                total += d
            }
            last = f
        }
        return total
    }

    /// A drive's length: the precise fixes along the way, plus the stretch from the rough fix taken before GPS was
    /// turned up (only when that stretch is longer than the rough fix's own uncertainty, so a guess never adds miles).
    static func driveMetres(_ route: [Fix]) -> Double {
        let precise = route.filter { $0.accuracy >= 0 && $0.accuracy <= 65 }
        var m = distance(route)
        if let first = route.first, first.accuracy > 65, let p = precise.first {
            let lead = metres(first, p)
            if lead > first.accuracy { m += lead - first.accuracy }
        }
        return m
    }

    static func metres(_ a: Fix, _ b: Fix) -> Double {
        let r = 6_371_000.0, p1 = a.lat * .pi / 180, p2 = b.lat * .pi / 180
        let dp = (b.lat - a.lat) * .pi / 180, dl = (b.lng - a.lng) * .pi / 180
        let h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }

    /// Has the drive ended with the car parked? Walking after a real drive, or still for three minutes. A red light or
    /// a traffic jam is "driving" or "still" for less than that, so it never counts.
    static func parked(drivingSince: Date?, lastDriving: Date?, motion: Motion, motionSince: Date, now: Date) -> Bool {
        guard let start = drivingSince, let last = lastDriving, last.timeIntervalSince(start) >= minDrive else { return false }
        switch motion {
        case .walking: return now.timeIntervalSince(motionSince) >= walkWait
        case .still: return now.timeIntervalSince(max(motionSince, last)) >= stillWait
        case .driving, .unknown: return false
        }
    }

    /// Where the car is, given the moment you got out (`stop`):
    /// 1. a fix good to 25 m from just before to 30 s after getting out, the one nearest that moment (you're beside the car);
    /// 2. else the latest fix good to 50 m from the last three minutes of the drive (a garage hides the sky, so the spot
    ///    is the entrance, which is where you'd walk back to);
    /// 3. else the most accurate fix good to 100 m around the stop.
    /// Nil when nothing is good enough yet: it keeps listening rather than pinning the wrong place.
    static func spot(stop: Date, fixes: [Fix]) -> Fix? {
        let good = fixes.filter { $0.accuracy >= 0 }
        let beside = good.filter { $0.accuracy <= 25 && $0.time >= stop.addingTimeInterval(-20) && $0.time <= stop.addingTimeInterval(30) }
        if let f = beside.min(by: { abs($0.time.timeIntervalSince(stop)) < abs($1.time.timeIntervalSince(stop)) }) { return f }
        let entrance = good.filter { $0.accuracy <= 50 && $0.time <= stop && $0.time >= stop.addingTimeInterval(-180) }
        if let f = entrance.max(by: { $0.time < $1.time }) { return f }
        let rough = good.filter { $0.accuracy <= 100 && $0.time >= stop.addingTimeInterval(-180) && $0.time <= stop.addingTimeInterval(60) }
        return rough.min(by: { $0.accuracy < $1.accuracy })
    }

    /// When nothing is good to 100 m (a garage roof, 29 Nov): the latest fix good to 500 m from the last five minutes
    /// before getting out. Rough, and shown as rough ("within 300 m") — but near where the car is, never the old spot.
    static func roughSpot(stop: Date, fixes: [Fix]) -> Fix? {
        fixes.filter { $0.accuracy >= 0 && $0.accuracy <= 500 && $0.time <= stop.addingTimeInterval(60) && $0.time >= stop.addingTimeInterval(-300) }
            .max(by: { $0.time < $1.time })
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

    /// Keep only the last five minutes of fixes.
    static func trim(_ fixes: [Fix], now: Date) -> [Fix] { fixes.filter { now.timeIntervalSince($0.time) <= 300 } }

    static func motion(automotive: Bool, walking: Bool, running: Bool, stationary: Bool, confident: Bool) -> Motion {
        guard confident else { return .unknown }
        if automotive && !stationary { return .driving }
        if walking || running { return .walking }
        if stationary && !automotive { return .still }
        if automotive { return .driving }   // stopped at a light: still a drive
        return .unknown
    }
}

/// The background half: listens cheaply, follows a drive closely, saves the spot.
@MainActor
final class AutoPark: NSObject, ObservableObject, CLLocationManagerDelegate {
    static let shared = AutoPark()
    static let onKey = "autopark.on"
    static let lastKey = "autopark.last"
    /// The moment you got out for the last drive already handled, so a later catch-up never saves (and announces) it again.
    static let handledKey = "autopark.handledEnd"
    static var handledEnd: Date? { UserDefaults.standard.object(forKey: handledKey) as? Date }

    /// Following a drive with GPS turned up.
    @Published private(set) var tracking = false
    @Published private(set) var authorization: CLAuthorizationStatus = .notDetermined
    @Published private(set) var precise = true
    /// What the motion chip says right now, for the Test run.
    @Published private(set) var motionNow: AutoParkRules.Motion = .unknown

    static var isOn: Bool { UserDefaults.standard.bool(forKey: onKey) }
    static var lastSaved: Date? { UserDefaults.standard.object(forKey: lastKey) as? Date }

    private let lm = CLLocationManager()
    private let motion = CMMotionActivityManager()
    private var session: CLBackgroundActivitySession?
    /// iOS 18+: keeps the While Using authorization working in the background. Made first thing at every launch —
    /// iPhone expects it within seconds when it relaunches Tenzy for its location session (Apple DTS, 2025).
    private var service: CLServiceSession?
    /// Apple's location stream (relaunches Tenzy after iPhone closed it, while the switch is on).
    private var stream: Task<Void, Never>?
    private var streamDriving: Bool?
    private var listening = false
    /// At home with the session let go (the arrow gone). Cleared when Tenzy is opened or relaunched.
    private var resting = false
    private var restTask: Task<Void, Never>?
    private static let homeKey = "autopark.home"
    private static var home: (lat: Double, lng: Double)? {
        get { (UserDefaults.standard.array(forKey: homeKey) as? [Double]).flatMap { $0.count == 2 ? ($0[0], $0[1]) : nil } }
        set { UserDefaults.standard.set(newValue.map { [$0.lat, $0.lng] }, forKey: homeKey) }
    }
    private var fixes: [AutoParkRules.Fix] = []
    private var drivingSince: Date?
    private var lastDriving: Date?
    private var motionSince = Date()
    private var trackingSince: Date?
    private var waitingForSpot: Date?
    /// Every good fix since the drive began, for its distance (the 5-minute window above is only for the spot).
    private var route: [AutoParkRules.Fix] = []
    /// The last fix before the drive was noticed, so the first stretch counts too.
    private var beforeDrive: AutoParkRules.Fix?

    override init() {
        super.init()
        lm.delegate = self
        authorization = lm.authorizationStatus
        precise = lm.accuracyAuthorization == .fullAccuracy
    }

    var allowed: Bool { authorization == .authorizedWhenInUse || authorization == .authorizedAlways }

    /// At every launch (and when iPhone relaunches Tenzy for its location session): pick up where it left off.
    func resume() {
        guard Self.isOn, !Launch.uitest, !Launch.screenshots else { return }
        // The sessions come first, before anything else, so a relaunch by iPhone keeps its location session.
        // 4 Dec (Manan: "the arrow can't show all the time — people will think it's eating battery"): no background
        // session any more, so iPhone never shows the blue location pill. With Always, iPhone itself wakes Tenzy when
        // the phone moves a few hundred metres or arrives somewhere (significant changes and visits — the cell radio,
        // almost no battery, no pill); a drive is then followed with GPS until you get out, with the pill hidden. With
        // only While Using, nothing runs in the background: the drive is picked up from the motion history when Tenzy
        // is next opened.
        guard allowed else { return }
        if listening { checkRecentDrive(); catchUp(); return }
        listening = true
        lm.showsBackgroundLocationIndicator = false
        lm.pausesLocationUpdatesAutomatically = false
        if authorization == .authorizedAlways {
            lm.allowsBackgroundLocationUpdates = true
            lm.startMonitoringSignificantLocationChanges()
            lm.startMonitoringVisits()
        }
        startMotion()
        checkRecentDrive()
        catchUp()
    }

    /// At home and still for a while: let go of the session so iPhone drops the blue arrow. Nothing is lost that matters:
    /// the motion chip keeps its seven-day history, and the next time Tenzy is opened it picks the drive up from there.
    private func restAtHome() {
        // 4 Dec: there is no background session to let go of any more; only drops a session if one was ever held.
        guard session != nil, listening, !resting, !tracking, let home = Self.home, let last = fixes.last ?? FixLog.all().last else { return }
        let still = motionNow == .still ? Date().timeIntervalSince(motionSince) : 0
        let d = CLLocation(latitude: last.lat, longitude: last.lng).distance(from: CLLocation(latitude: home.lat, longitude: home.lng))
        guard AutoParkRules.restsAtHome(tracking: tracking, stillFor: still, distanceToHome: d) else { return }
        resting = true
        stream?.cancel(); stream = nil; streamDriving = nil
        session?.invalidate(); session = nil
    }

    /// Learn home from a long still stretch in the night, and check now and 20 minutes after the phone goes still.
    private func watchRest() {
        restTask?.cancel()
        guard motionNow == .still else { return }
        let since = motionSince
        restTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(AutoParkRules.restAfter * 1_000_000_000))
            if Task.isCancelled { return }
            await MainActor.run { self?.restCheck(since: since) }
        }
        if let f = fixes.last ?? FixLog.all().last,
           AutoParkRules.learnsHome(stillFor: Date().timeIntervalSince(since), now: Date(), fix: f) { Self.home = (f.lat, f.lng) }
    }

    private func restCheck(since: Date) {
        guard motionNow == .still, motionSince == since else { return }
        let f = fixes.last ?? FixLog.all().last
        if AutoParkRules.learnsHome(stillFor: Date().timeIntervalSince(since), now: Date(), fix: f), let f { Self.home = (f.lat, f.lng) }
        restAtHome()
        // Still at night and not yet home-learned: look again in half an hour.
        if !resting, Self.home == nil, motionNow == .still {
            restTask = Task { [weak self] in
                try? await Task.sleep(nanoseconds: 30 * 60 * 1_000_000_000)
                if Task.isCancelled { return }
                await MainActor.run { self?.restCheck(since: since) }
            }
        }
    }

    /// The switch on Find my car: the While Using location prompt if it hasn't been asked yet, Motion & Fitness, and
    /// notifications. Nothing else is asked for.
    func turnOn() {
        UserDefaults.standard.set(true, forKey: Self.onKey)
        if lm.authorizationStatus == .notDetermined { lm.requestWhenInUseAuthorization() }
        else if lm.authorizationStatus == .authorizedWhenInUse { lm.requestAlwaysAuthorization() }
        askMotion()
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
        resume()
    }

    func turnOff() {
        UserDefaults.standard.set(false, forKey: Self.onKey)
        listening = false; resting = false
        restTask?.cancel(); restTask = nil
        stream?.cancel(); stream = nil; streamDriving = nil
        lm.stopUpdatingLocation(); lm.stopMonitoringSignificantLocationChanges(); lm.stopMonitoringVisits()
        lm.allowsBackgroundLocationUpdates = false
        motion.stopActivityUpdates()
        session?.invalidate(); session = nil
        service?.invalidate(); service = nil
        FixLog.clear()
        endDrive()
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

    // MARK: Listening and following a drive

    /// Away from the car: Apple's default stream, which pauses itself while the phone sits still — almost no battery.
    private func lowPower() { startStream(driving: false) }

    /// During a drive: the navigation stream, full GPS, so the moment you get out has a precise fix.
    private func fullGPS() { startStream(driving: true) }

    /// Apple's live location stream (29 Nov rebuild: the older start/stop updates didn't bring Tenzy back after iPhone
    /// closed it, so a drive could pass unseen — Manan's pin stayed at the mall for five days).
    /// GPS only during a drive (4 Dec): the classic updates, which with Always keep running in the background without
    /// the blue pill (`showsBackgroundLocationIndicator` off). Away from the car nothing runs; iPhone's significant
    /// changes and visits wake Tenzy instead.
    private func startStream(driving: Bool) {
        guard listening, streamDriving != driving else { return }
        streamDriving = driving
        if driving {
            lm.activityType = .automotiveNavigation
            lm.desiredAccuracy = kCLLocationAccuracyBest
            lm.distanceFilter = 5
            lm.startUpdatingLocation()
        } else {
            lm.stopUpdatingLocation()
        }
    }

    private func startMotion() {
        guard CMMotionActivityManager.isActivityAvailable() else { return }
        motion.startActivityUpdates(to: .main) { [weak self] a in
            MainActor.assumeIsolated {
                guard let self, let a else { return }
                let k = Self.kind(a)
                if k != self.motionNow { self.motionNow = k; self.motionSince = a.startDate; self.watchRest() }
                self.evaluate()
            }
        }
    }

    /// At launch: was there a drive in the last ten minutes? Then follow it until you get out.
    private func checkRecentDrive() {
        guard CMMotionActivityManager.isActivityAvailable() else { return }
        motion.queryActivityStarting(from: Date().addingTimeInterval(-600), to: Date(), to: .main) { [weak self] acts, _ in
            MainActor.assumeIsolated {
                guard let self, let acts, !acts.isEmpty else { return }
                let car = acts.filter { Self.kind($0) == .driving }
                guard let lastCar = car.last else { return }
                self.drivingSince = self.drivingSince ?? car.first?.startDate
                self.lastDriving = max(self.lastDriving ?? .distantPast, lastCar.startDate)
                if let now = acts.last { self.motionNow = Self.kind(now); self.motionSince = now.startDate }
                self.beginDrive()
                self.evaluate()
            }
        }
    }

    private func beginDrive() {
        guard !tracking else { return }
        tracking = true
        trackingSince = Date()
        route = beforeDrive.map { [$0] } ?? []
        fullGPS()
    }

    private func endDrive() {
        // A real drive (two minutes or more) goes into the drives list, for the mileage autorun.
        if tracking, let start = drivingSince, let last = lastDriving, last.timeIntervalSince(start) >= AutoParkRules.minDrive,
           route.count >= 2, let from = route.first, let to = route.last,
           case let drive = DriveStore.Drive(start: start, end: last, fromLat: from.lat, fromLng: from.lng, toLat: to.lat, toLng: to.lng,
                                             metres: AutoParkRules.driveMetres(route)),
           DriveStore.isRealDrive(drive) {   // never a "drive" that starts and ends in the same place
            DriveStore.add(drive)
            Task { @MainActor in await SmartRunAlerts.ready(.drives, count: SmartRunStore.shared.waitingCount(.drives)) }
        }
        FixLog.flush()
        route = []
        tracking = false
        drivingSince = nil; lastDriving = nil; trackingSince = nil; waitingForSpot = nil
        if listening { lowPower() }
    }

    private func evaluate(now: Date = Date()) {
        let speed = fixes.last.map { now.timeIntervalSince($0.time) < 10 ? $0.speed : 0 } ?? 0
        if AutoParkRules.driving(motion: motionNow, speed: speed) {
            drivingSince = drivingSince ?? now
            lastDriving = now
            waitingForSpot = nil
            beginDrive()
        }
        guard tracking else { return }
        if waitingForSpot == nil,
           AutoParkRules.parked(drivingSince: drivingSince, lastDriving: lastDriving, motion: motionNow, motionSince: motionSince, now: now) {
            waitingForSpot = motionNow == .walking ? motionSince : (lastDriving ?? now)
        }
        if let stop = waitingForSpot {
            if let s = AutoParkRules.spot(stop: stop, fixes: fixes) { save(s, stop: stop); return }
            // Nothing good enough yet: keep listening a minute and a half. Then a rough spot near here beats keeping the
            // old pin from before this drive (29 Nov: home garage, pin stayed at the mall 12 km away for five days); with
            // no fix at all, the old pin is marked out of date so Find my car doesn't point at it.
            if now.timeIntervalSince(stop) > 90 {
                if let r = AutoParkRules.roughSpot(stop: stop, fixes: fixes) { save(r, stop: stop) } else { Self.handled(stop); ParkStore.markMoved(at: stop); endDrive() }
                return
            }
        }
        // A short burst of "driving" that never became a two-minute drive, long gone: back to low power.
        if let last = lastDriving, now.timeIntervalSince(last) > 600, waitingForSpot == nil { endDrive() }
        // Full GPS never runs more than three hours at a stretch.
        if let s = trackingSince, now.timeIntervalSince(s) > 3 * 3600 { endDrive() }
    }

    private func save(_ f: AutoParkRules.Fix, stop: Date) {
        Self.handled(stop)
        // 8 Dec (Manan: three "Car parked" alerts for one 9:29 park): the pin's time is the fix's, which can be a minute
        // before you got out, so each catch-up found the same drive again. Same spot and time as the saved pin = nothing new.
        if Self.alreadySaved(f) { endDrive(); return }
        ParkStore.keepPrevious()
        ParkStore.save(CLLocationCoordinate2D(latitude: f.lat, longitude: f.lng), at: f.time)   // when you parked, not when it was worked out
        ParkStore.setAuto(accuracy: f.accuracy)
        UserDefaults.standard.set(Date(), forKey: Self.lastKey)
        Self.notify(at: f.time)
        NotificationCenter.default.post(name: ParkNow.saved, object: nil)
        endDrive()
    }

    static func handled(_ stop: Date) {
        if handledEnd.map({ stop > $0 }) ?? true { UserDefaults.standard.set(stop, forKey: handledKey) }
    }

    /// The saved automatic pin is already this spot: within two minutes and 60 m.
    static func alreadySaved(_ f: AutoParkRules.Fix) -> Bool {
        guard let at = ParkStore.date(), let c = ParkStore.load(), abs(at.timeIntervalSince(f.time)) < 120 else { return false }
        return AutoParkRules.metres(f, AutoParkRules.Fix(lat: c.latitude, lng: c.longitude, accuracy: 0, speed: 0, time: at)) < 60
    }

    static func notify(at: Date, test: Bool = false) {
        let c = UNMutableNotificationContent()
        let time = at.formatted(date: .omitted, time: .shortened)
        c.title = (test ? AlertWords.test : "") + L("Car parked")
        c.body = String(format: L("Saved where you parked at %@. Tap to see it and walk back."), time)
        c.sound = .default
        c.userInfo = ["open": "gpsdash"]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: test ? "autopark-test-\(UUID().uuidString)" : "autopark-\(Int(at.timeIntervalSince1970 / 60))", content: c,
                                                                     trigger: UNTimeIntervalNotificationTrigger(timeInterval: test ? 5 : 1, repeats: false)))
    }

    nonisolated static func kind(_ a: CMMotionActivity) -> AutoParkRules.Motion {
        AutoParkRules.motion(automotive: a.automotive, walking: a.walking, running: a.running, stationary: a.stationary,
                             confident: a.confidence != .low)
    }

    // MARK: CLLocationManagerDelegate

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
        if let s = AutoParkRules.spot(stop: end, fixes: log) ?? AutoParkRules.roughSpot(stop: end, fixes: log) { save(s, stop: end) } else { ParkStore.markMoved(at: end) }
    }

    /// Every fix from the stream: kept in memory for the spot, and in the fix log on disk so a relaunch or the
    /// catch-up still has where the phone was when a drive ended.
    private func ingest(_ locations: [CLLocation]) {
        guard Self.isOn else { return }
        let new = locations.map { AutoParkRules.Fix(lat: $0.coordinate.latitude, lng: $0.coordinate.longitude,
                                                    accuracy: $0.horizontalAccuracy, speed: max(0, $0.speed), time: $0.timestamp) }
        FixLog.add(new)
        fixes = AutoParkRules.trim(fixes + new, now: Date())
        if tracking { route += new.filter { $0.accuracy >= 0 && $0.accuracy <= 65 } }
        else if let good = new.last(where: { $0.accuracy >= 0 && $0.accuracy <= 600 }) { beforeDrive = good }
        evaluate()
    }

    /// Catch-up (every launch and every time Tenzy comes to the front): a drive that ended after the saved pin while
    /// Tenzy wasn't watching — closed by iPhone, restarted, updated — is found in the motion chip's 7-day history, and the
    /// spot is taken from the fix log around that moment. With nothing logged then, the old pin is marked out of date.
    func catchUp() {
        if Launch.uitest, Launch.args.contains("-autoparkfake") { fakeCatchUp(); return }
        guard Self.isOn, !Launch.uitest, CMMotionActivityManager.isActivityAvailable(), Self.motionAllowed, !tracking else { return }
        let pinAt = max(ParkStore.date() ?? .distantPast, Self.handledEnd ?? .distantPast, Date().addingTimeInterval(-7 * 86_400))
        let from = pinAt
        motion.queryActivityStarting(from: from, to: Date(), to: .main) { [weak self] acts, _ in
            MainActor.assumeIsolated {
                guard let self, let acts else { return }
                let list = acts.map { (start: $0.startDate, motion: Self.kind($0)) }
                guard let end = AutoParkRules.lastDriveEnd(after: pinAt, activities: list) else { return }
                let log = FixLog.all()
                guard end > (Self.handledEnd ?? .distantPast) else { return }   // another catch-up got here first
                if let s = AutoParkRules.spot(stop: end, fixes: log) ?? AutoParkRules.roughSpot(stop: end, fixes: log) {
                    self.save(s, stop: end)
                } else {
                    Self.handled(end)
                    ParkStore.markMoved(at: end)
                    NotificationCenter.default.post(name: ParkNow.saved, object: nil)
                }
            }
        }
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let s = manager.authorizationStatus, p = manager.accuracyAuthorization == .fullAccuracy
        Task { @MainActor in
            self.authorization = s; self.precise = p
            // Step two of Apple's prompt: once While Using is allowed, ask once for Always (needed to work without the arrow).
            if s == .authorizedWhenInUse, Self.isOn, !UserDefaults.standard.bool(forKey: "autopark.askedAlways") {
                UserDefaults.standard.set(true, forKey: "autopark.askedAlways")
                self.lm.requestAlwaysAuthorization()
            }
            if s == .authorizedAlways { self.listening = false }   // re-arm with iPhone's wake-ups
            self.resume()
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {}

    /// GPS during a drive, and the fixes iPhone hands over when it wakes Tenzy for a significant change.
    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        Task { @MainActor in
            self.ingest(locations)
            if !self.tracking { self.checkRecentDrive() }   // woken mid-drive: follow it from here
        }
    }

    /// Arriving somewhere: iPhone's own visit point, kept as a fix at the arrival time so a drive that ended there
    /// has a spot even if Tenzy was asleep when you got out.
    nonisolated func locationManager(_ manager: CLLocationManager, didVisit visit: CLVisit) {
        let arrived = visit.arrivalDate == .distantPast ? Date() : visit.arrivalDate
        let f = AutoParkRules.Fix(lat: visit.coordinate.latitude, lng: visit.coordinate.longitude,
                                  accuracy: visit.horizontalAccuracy, speed: 0, time: arrived)
        Task { @MainActor in
            guard Self.isOn else { return }
            FixLog.add([f])
            self.catchUp()
        }
    }
}

/// The last day of fixes from the automatic-parking stream, on disk (only while the switch is on), so the moment a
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

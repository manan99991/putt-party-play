import Foundation
import CoreLocation

/// Trip arithmetic for the GPS Dashboard — fed CLLocation fixes, keeps distance / time / max / average
/// with the usual GPS-noise filtering. Pure Swift so it's unit-testable without a satellite.
struct TripTracker {
    private(set) var distance: Double = 0          // metres
    private(set) var movingSeconds: Double = 0
    private(set) var maxSpeed: Double = 0          // m/s
    private(set) var samples = 0
    private var last: (coord: CLLocationCoordinate2D, time: Date)?
    var running = true
    /// The road so far, for a kept trip.
    private(set) var road: [SavedDrive.Spot] = []

    var averageSpeed: Double { movingSeconds > 0 ? distance / movingSeconds : 0 }

    /// Accept a fix: ignore poor accuracy, teleports and timestamps out of order.
    mutating func add(coordinate: CLLocationCoordinate2D, speed: Double, horizontalAccuracy: Double, timestamp: Date, altitude: Double? = nil) {
        guard running, horizontalAccuracy >= 0, horizontalAccuracy <= 50 else { return }
        samples += 1
        if speed > maxSpeed, speed < 140 { maxSpeed = speed }   // 140 m/s ≈ 500 km/h — anything above is a glitch
        if let l = last {
            let dt = timestamp.timeIntervalSince(l.time)
            guard dt > 0, dt < 60 else { last = (coordinate, timestamp); return }
            let d = CLLocation(latitude: coordinate.latitude, longitude: coordinate.longitude).distance(from: CLLocation(latitude: l.coord.latitude, longitude: l.coord.longitude))
            let impliedSpeed = d / dt
            if impliedSpeed < 140, d > max(2, horizontalAccuracy * 0.5) {
                distance += d
                if road.isEmpty { road.append(.init(la: l.coord.latitude, lo: l.coord.longitude, al: altitude, t: l.time)) }
                road.append(.init(la: coordinate.latitude, lo: coordinate.longitude, al: altitude, t: timestamp))
                if road.count > 20_000 { road = SavedDrive.thinned(road, most: 10_000) }
                movingSeconds += dt
            } else if speed > 0.5 {
                movingSeconds += dt
            }
        }
        last = (coordinate, timestamp)
    }

    /// The trip as it's kept, or nil when it was too short to be one.
    func saved() -> SavedDrive? {
        guard distance >= TripLog.least, let a = road.first, let b = road.last else { return nil }
        return SavedDrive(start: a.t, end: b.t, metres: distance, moving: movingSeconds, top: maxSpeed, climb: SavedDrive.climb(road.compactMap(\.al)), road: SavedDrive.thinned(road))
    }
    mutating func reset() { self = TripTracker(running: running) }
    init(running: Bool = true) { self.running = running }
}

enum GeoFormat {
    /// Miles and feet where the road signs use them (the US, the UK, Liberia, Myanmar), metres and km elsewhere. From the
    /// phone's region, not its measurement setting: on 29 Nov Manan's US phone showed "12.64 km" (29 Nov).
    static var regionUsesMetric: Bool {
        let r = Locale.current.region?.identifier ?? Locale.autoupdatingCurrent.region?.identifier ?? ""
        if ["US", "GB", "LR", "MM", "PR", "VI", "GU", "AS", "MP"].contains(r) { return false }
        return Locale.current.measurementSystem != .us
    }
    static func speed(_ mps: Double, metric: Bool) -> String { String(format: "%.0f", max(0, mps) * (metric ? 3.6 : 2.23694)) }
    static func speedUnit(metric: Bool) -> String { metric ? "km/h" : "mph" }
    static func distance(_ m: Double, metric: Bool) -> String {
        if metric { return m < 1000 ? String(format: "%.0f m", m) : String(format: "%.2f km", m / 1000) }
        let ft = m * 3.28084
        return ft < 1000 ? String(format: "%.0f ft", ft) : String(format: "%.2f mi", m / 1609.344)
    }
    static func altitude(_ m: Double, metric: Bool) -> String { metric ? String(format: "%.0f m", m) : String(format: "%.0f ft", m * 3.28084) }
    static func duration(_ s: Double) -> String {
        let t = Int(s); return t >= 3600 ? String(format: "%d:%02d:%02d", t / 3600, t / 60 % 60, t % 60) : String(format: "%d:%02d", t / 60, t % 60)
    }
    /// Degrees-minutes-seconds, e.g. 37°46'29.7"N 122°25'09.8"W
    static func dms(_ c: CLLocationCoordinate2D) -> String {
        func part(_ v: Double, _ pos: String, _ neg: String) -> String {
            // Counted in tenths of a second, so 59.99 carries over to the next minute and never reads "60.0".
            let tenths = Int((abs(v) * 36_000).rounded()), d = tenths / 36_000, m = tenths % 36_000 / 600, s = Double(tenths % 600) / 10
            return String(format: "%d°%02d'%04.1f\"%@", d, m, s, v >= 0 ? pos : neg)
        }
        return part(c.latitude, "N", "S") + " " + part(c.longitude, "E", "W")
    }
    static func decimal(_ c: CLLocationCoordinate2D) -> String { String(format: "%.5f, %.5f", c.latitude, c.longitude) }
    static func mapsLink(_ c: CLLocationCoordinate2D) -> String { String(format: "https://maps.apple.com/?ll=%.5f,%.5f&q=Shared%%20location", c.latitude, c.longitude) }
}

/// Tiny persistence for the parked-car spot.
enum ParkStore {
    nonisolated(unsafe) private static let d = UserDefaults.standard
    /// A new spot. Saved by hand unless `setAuto` follows (a hand save used to keep "Saved by itself" from the last one).
    static func save(_ c: CLLocationCoordinate2D, at: Date = Date()) {
        d.set(c.latitude, forKey: "park.lat"); d.set(c.longitude, forKey: "park.lng"); d.set(at, forKey: "park.at")
        d.removeObject(forKey: "park.auto"); d.removeObject(forKey: "park.near"); d.removeObject(forKey: "park.acc"); d.removeObject(forKey: "park.movedAt")
    }
    /// Automatic parking saw a drive end but couldn't get a fix good enough to pin (a garage, 29 Nov): the saved spot is
    /// out of date from this moment, and Find my car says so instead of pointing at the old place.
    static func markMoved(at: Date) { if load() != nil { d.set(at, forKey: "park.movedAt") } }
    static var movedAt: Date? { d.object(forKey: "park.movedAt") as? Date }
    static func load() -> CLLocationCoordinate2D? {
        guard d.object(forKey: "park.lat") != nil else { return nil }
        return CLLocationCoordinate2D(latitude: d.double(forKey: "park.lat"), longitude: d.double(forKey: "park.lng"))
    }
    static func date() -> Date? { d.object(forKey: "park.at") as? Date }
    static func note() -> String { d.string(forKey: "park.note") ?? "" }
    static func setNote(_ s: String) { d.set(s, forKey: "park.note") }
    static func clear() { ["park.lat", "park.lng", "park.at", "park.note", "park.auto", "park.near", "park.acc", "park.movedAt"].forEach { d.removeObject(forKey: $0) } }

    /// Saved by itself (automatic parking), and how close the fix was, for "Saved automatically · within 12 m".
    static func setAuto(accuracy: Double, near: Bool = false) { d.set(true, forKey: "park.auto"); d.set(accuracy, forKey: "park.acc"); d.set(near, forKey: "park.near") }
    /// About where the car is, not exactly: shown as an area, never as a precise pin.
    static var isNear: Bool { d.bool(forKey: "park.near") }
    static var wasAuto: Bool { d.bool(forKey: "park.auto") }
    static var accuracy: Double? { d.object(forKey: "park.acc") as? Double }

    /// Before an automatic save: keep the spot it replaces, so "Not my car" puts it back (a bus or a lift isn't your car).
    static func keepPrevious() {
        for k in ["lat", "lng", "at", "note", "auto", "near", "acc"] {
            if let v = d.object(forKey: "park.\(k)") { d.set(v, forKey: "park.prev.\(k)") } else { d.removeObject(forKey: "park.prev.\(k)") }
        }
        d.removeObject(forKey: "park.note"); d.removeObject(forKey: "park.auto"); d.removeObject(forKey: "park.near"); d.removeObject(forKey: "park.acc")
    }
    static var hasPrevious: Bool { d.object(forKey: "park.prev.lat") != nil }
    /// "Not my car": put the earlier spot back (or clear it if there wasn't one).
    static func restorePrevious() {
        for k in ["lat", "lng", "at", "note", "auto", "near", "acc"] {
            if let v = d.object(forKey: "park.prev.\(k)") { d.set(v, forKey: "park.\(k)") } else { d.removeObject(forKey: "park.\(k)") }
            d.removeObject(forKey: "park.prev.\(k)")
        }
    }
}

import Foundation
import CoreLocation

/// The drives this phone noticed (Find my car's drive detection, when "Save my spot automatically" is on), kept 60 days
/// on the phone, for the mileage autorun: at the end of the day, "3 drives today — which were for work?".
enum DriveStore {
    struct Drive: Codable, Equatable, Identifiable {
        var id = UUID()
        var start: Date
        var end: Date
        var fromLat: Double
        var fromLng: Double
        var toLat: Double
        var toLng: Double
        var metres: Double
        /// Looked at in the review (logged or left out), so it's never offered twice.
        var reviewed = false

        var miles: Double { Mileage.round1(metres / 1609.344) }
    }

    private static var url: URL {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Business", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d.appendingPathComponent("drives.json")
    }
    static func all() -> [Drive] {
        ((try? Data(contentsOf: url)).flatMap { try? JSONDecoder().decode([Drive].self, from: $0) } ?? []).filter(isRealDrive)   // drops ones logged before 5 Dec's check
    }
    static func save(_ d: [Drive]) {
        if let data = try? JSONEncoder().encode(d) { try? data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }
    static func add(_ d: Drive, now: Date = Date()) { save(kept(all() + [d], now: now)) }
    static func markReviewed(_ ids: Set<UUID>) { save(all().map { var x = $0; if ids.contains(x.id) { x.reviewed = true }; return x }) }

    /// Only the last 60 days, and only real drives.
    static func kept(_ d: [Drive], now: Date) -> [Drive] {
        d.filter { now.timeIntervalSince($0.end) < 60 * 86_400 && isRealDrive($0) }.sorted { $0.start < $1.start }
    }

    /// A drive ends somewhere else (400 m or more from where it began), or — a round trip home — covers at least a
    /// mile on the road. 5 Dec (Manan): drives were logged that started and ended at the same address: the motion chip
    /// said "driving" (an idling car, a bus, a bumpy walk) while GPS jitter added up to a few hundred metres in place.
    static let minAway: Double = 400
    static let minRoundTrip: Double = 1609
    static func isRealDrive(_ d: Drive) -> Bool {
        let away = CLLocation(latitude: d.fromLat, longitude: d.fromLng).distance(from: CLLocation(latitude: d.toLat, longitude: d.toLng))
        return away >= minAway || d.metres >= minRoundTrip
    }
    /// The drives waiting for a look: not reviewed, ended inside the window.
    static func waiting(_ d: [Drive], in window: DateInterval) -> [Drive] {
        d.filter { !$0.reviewed && window.contains($0.end) }
    }

    // MARK: Which day (7 Dec)

    /// "Today", "Yesterday", or the weekday and date ("Sat 5 Dec") for anything older.
    static func dayLabel(_ date: Date, now: Date = Date(), calendar: Calendar = .current) -> String {
        if calendar.isDate(date, inSameDayAs: now) { return L("Today") }
        if let y = calendar.date(byAdding: .day, value: -1, to: now), calendar.isDate(date, inSameDayAs: y) { return L("Yesterday") }
        return date.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated))
    }

    /// "Today's drives" only when every drive listed is from today; otherwise "Drives to sort".
    static func heading(_ drives: [Drive], now: Date = Date(), calendar: Calendar = .current) -> String {
        !drives.isEmpty && drives.allSatisfy({ calendar.isDate($0.start, inSameDayAs: now) }) ? "Today's drives" : "Drives to sort"
    }
}

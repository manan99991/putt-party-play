import CoreLocation
import Foundation

/// A finished trip of the GPS Dashboard, on this phone only: the numbers and the road, to look at again or send.
struct SavedDrive: Codable, Equatable, Identifiable {
    struct Spot: Codable, Equatable { var la: Double, lo: Double, al: Double?, t: Date }
    var id = UUID(); var start: Date, end: Date, metres: Double, moving: Double, top: Double, climb: Double, road: [Spot]
    var average: Double { moving > 0 ? metres / moving : 0 }

    /// Climb: metres gained, counted only once a rise is more than the GPS's own wobble.
    static func climb(_ heights: [Double]) -> Double {
        // A rise counts from the lowest point to the highest before a real fall (6 m or more), so a wobble of a few metres either way adds nothing.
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
    static func thinned(_ r: [Spot], most: Int = 4000) -> [Spot] {
        guard r.count > most, most > 1 else { return r }
        let k = Double(r.count - 1) / Double(most - 1); return (0..<most).map { r[Int((Double($0) * k).rounded())] }
    }

    /// The format every map, sport and sat-nav app opens.
    var gpx: String {
        let f = ISO8601DateFormatter(), n = { (v: Double, p: Int) in String(format: "%.\(p)f", locale: Locale(identifier: "en_US_POSIX"), v) }
        let pts = road.map { "<trkpt lat=\"\(n($0.la, 6))\" lon=\"\(n($0.lo, 6))\">" + ($0.al.map { "<ele>\(n($0, 1))</ele>" } ?? "") + "<time>\(f.string(from: $0.t))</time></trkpt>" }.joined(separator: "\n")
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Tenzy\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n<trk><name>\(f.string(from: start))</name><trkseg>\n\(pts)\n</trkseg></trk>\n</gpx>\n"
    }
    func file() -> URL? {
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd HH-mm"
        let u = ResultFile.spot("Trip \(f.string(from: start)).gpx"); return (try? Data(gpx.utf8).write(to: u)) != nil ? u : nil
    }
}

enum TripLog {
    /// Shorter than this is walking round the car.
    static let least = 200.0, most = 200
    nonisolated(unsafe) static var folder: URL = {
        let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Trips", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true); return u
    }()
    private static func url(_ id: UUID) -> URL { folder.appendingPathComponent(id.uuidString + ".json") }
    @discardableResult static func save(_ d: SavedDrive) -> Bool { (try? JSONEncoder().encode(d)).map { (try? $0.write(to: url(d.id), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])) != nil } ?? false }
    /// Newest first; one that can't be read doesn't hide the rest.
    static func all() -> [SavedDrive] {
        ((try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? []).filter { $0.pathExtension == "json" }
            .compactMap { (try? Data(contentsOf: $0)).flatMap { try? JSONDecoder().decode(SavedDrive.self, from: $0) } }.sorted { $0.start > $1.start }
    }
    static func remove(_ d: SavedDrive) { AppBin.keep(.gpsTrip, title: d.start.formatted(date: .abbreviated, time: .shortened), item: d); try? FileManager.default.removeItem(at: url(d.id)) }
}

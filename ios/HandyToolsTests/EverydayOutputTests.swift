import XCTest
import CoreLocation
@testable import HandyTools

/// What the parking spot, the meter and the Morning Summary really hand over. No hardware, no network.
final class EverydayOutputTests: XCTestCase {
    private var kept: [String: Any] = [:]
    private let keys = ["lat", "lng", "at", "note", "auto", "acc", "movedAt", "prev.lat", "prev.lng", "prev.at", "prev.note", "prev.auto", "prev.acc"].map { "park." + $0 }
    override func setUp() { for k in keys { kept[k] = UserDefaults.standard.object(forKey: k); UserDefaults.standard.removeObject(forKey: k) } }
    override func tearDown() { for k in keys { if let v = kept[k] { UserDefaults.standard.set(v, forKey: k) } else { UserDefaults.standard.removeObject(forKey: k) } } }

    // MARK: where the car is

    func testTheSpotComesBackAsItWasSaved() {
        XCTAssertNil(ParkStore.load())
        let at = Date(timeIntervalSince1970: 1_800_000_000)
        ParkStore.save(CLLocationCoordinate2D(latitude: -33.856784, longitude: 151.215297), at: at); ParkStore.setNote("Level 3, row F")
        let c = ParkStore.load()
        XCTAssertEqual(c?.latitude ?? 0, -33.856784, accuracy: 0.0000001); XCTAssertEqual(c?.longitude ?? 0, 151.215297, accuracy: 0.0000001)
        XCTAssertEqual(ParkStore.date(), at); XCTAssertEqual(ParkStore.note(), "Level 3, row F"); XCTAssertFalse(ParkStore.wasAuto)
        ParkStore.clear()
        XCTAssertNil(ParkStore.load()); XCTAssertEqual(ParkStore.note(), "")
    }

    /// Parked on the equator or at Greenwich: 0 is a place, not "nothing saved".
    func testZeroIsAPlace() {
        ParkStore.save(CLLocationCoordinate2D(latitude: 0, longitude: 0)); XCTAssertNotNil(ParkStore.load())
    }

    func testNotMyCarPutsTheOldSpotBackWhole() {
        let first = Date(timeIntervalSince1970: 1_800_000_000)
        ParkStore.save(CLLocationCoordinate2D(latitude: 41.7, longitude: -88.2), at: first); ParkStore.setNote("By the oak")
        ParkStore.keepPrevious(); ParkStore.save(CLLocationCoordinate2D(latitude: 41.9, longitude: -87.6)); ParkStore.setAuto(accuracy: 12)
        XCTAssertTrue(ParkStore.wasAuto); XCTAssertEqual(ParkStore.accuracy, 12); XCTAssertEqual(ParkStore.note(), "", "The old note isn't about the new spot")
        ParkStore.restorePrevious()
        XCTAssertEqual(ParkStore.load()?.latitude, 41.7); XCTAssertEqual(ParkStore.date(), first); XCTAssertEqual(ParkStore.note(), "By the oak")
        XCTAssertFalse(ParkStore.wasAuto); XCTAssertFalse(ParkStore.hasPrevious)
    }

    func testPlacesAreWrittenSoMapsCanReadThem() {
        let c = CLLocationCoordinate2D(latitude: 37.774917, longitude: -122.419417)
        XCTAssertEqual(GeoFormat.decimal(c), "37.77492, -122.41942"); XCTAssertEqual(GeoFormat.dms(c), "37\u{B0}46'29.7\"N 122\u{B0}25'09.9\"W")
        let u = URL(string: GeoFormat.mapsLink(c)); XCTAssertEqual(u?.host, "maps.apple.com"); XCTAssertTrue(u?.query?.contains("ll=37.77492,-122.41942") == true)
        // 59.99 seconds rounds to 60: it has to carry over, never "46'60.0".
        for v in [10.9999999, 0.0166665, 45.7833332] { XCTAssertFalse(GeoFormat.dms(CLLocationCoordinate2D(latitude: v, longitude: v)).contains("60.0"), "\(v): \(GeoFormat.dms(CLLocationCoordinate2D(latitude: v, longitude: v)))") }
        XCTAssertEqual(GeoFormat.altitude(100, metric: true), "100 m"); XCTAssertEqual(GeoFormat.altitude(100, metric: false), "328 ft")
        XCTAssertEqual(GeoFormat.speed(27.78, metric: true), "100"); XCTAssertEqual(GeoFormat.speed(26.82, metric: false), "60"); XCTAssertEqual(GeoFormat.speed(-1, metric: true), "0", "No fix is not a speed")
    }

    // MARK: the meter

    func testTheMeterWarnsBeforeAndAtTheEnd() {
        let now = Date(timeIntervalSince1970: 1_800_000_000), ends = now.addingTimeInterval(3600)
        XCTAssertEqual(ParkingMeter.fireTimes(ends: ends, lead: 10, now: now).soon, ends.addingTimeInterval(-600)); XCTAssertEqual(ParkingMeter.fireTimes(ends: ends, lead: 10, now: now).end, ends)
        XCTAssertNil(ParkingMeter.fireTimes(ends: now.addingTimeInterval(300), lead: 10, now: now).soon, "Five minutes left: no warning in the past")
        XCTAssertNil(ParkingMeter.fireTimes(ends: now.addingTimeInterval(-1), lead: 10, now: now).end)
        let m = ParkingMeter.messages(lead: 10, walk: "350 m")
        XCTAssertTrue(m.soon.0.contains("10")); XCTAssertTrue(m.soon.1.contains("350 m") && m.end.1.contains("350 m"))
        XCTAssertFalse(ParkingMeter.messages(lead: 10, walk: nil).soon.1.contains("away"), "Not said when it isn't known")
    }

    func testTheMeterSpeaksThePersonsLanguage() {
        everyLanguage { code in
            let m = ParkingMeter.messages(lead: 10, walk: "350 m")
            for t in [m.soon.0, m.soon.1, m.end.0, m.end.1] { for w in ["Parking", "Time to", "Your", "Tap", "away", "%"] { XCTAssertFalse(t.contains(w), "\(code): \(t)") } }
            XCTAssertTrue(m.soon.0.contains("10") && m.soon.1.contains("350 m") && m.end.1.contains("350 m"), code)
        }
    }

    // MARK: the Morning Summary

    private let cal: Calendar = { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "America/Chicago")!; return c }()
    private var facts: DailyBrief.Facts {
        let day = self.day
        var f = DailyBrief.Facts()
        f.doses = [("Metformin", day.addingTimeInterval(12 * 3600)), ("Vitamin D", day.addingTimeInterval(3600))]
        f.due = [("Water bill", day.addingTimeInterval(86_400), "$84.20"), ("Car insurance", day.addingTimeInterval(-86_400), nil), ("Library", day.addingTimeInterval(3 * 86_400), nil), ("Rent", day, nil)]
        f.birthdays = [("Asha", true), ("Ben", false)]; f.freeGB = 2.4
        return f
    }
    private var day: Date { cal.date(from: DateComponents(year: 2026, month: 11, day: 20, hour: 7))! }

    func testTheSummarySaysEverythingThatMattersInOrder() {
        let b = DailyBrief.compose(facts, for: day, cal: cal)
        XCTAssertEqual(b.lines.count, 7, "\(b.lines)")
        let first = b.lines[0]
        XCTAssertTrue(first.range(of: "Vitamin D")!.lowerBound < first.range(of: "Metformin")!.lowerBound, "The earliest dose comes first"); XCTAssertTrue(first.contains("8:00"), first)
        XCTAssertTrue(b.lines[1].contains("Car insurance") && b.lines[1].contains("overdue")); XCTAssertTrue(b.lines[2].contains("Rent") && b.lines[2].contains("today")); XCTAssertTrue(b.lines[3].contains("($84.20)") && b.lines[3].contains("tomorrow"))
        XCTAssertFalse(b.lines.contains { $0.contains("Library") }, "Three at most; the furthest is the one left out")
        XCTAssertTrue(b.lines[6].contains("2.4 GB"), b.lines[6])
    }

    func testTheSummaryIsInThePersonsLanguage() {
        everyLanguage { code in
            let b = DailyBrief.compose(facts, for: day, cal: cal), all = ([b.title] + b.lines).joined(separator: "\n"), quiet = DailyBrief.compose(DailyBrief.Facts(), for: day, cal: cal).body
            for w in ["doses", "due", "overdue", "birthday", "free on", "Your day", "Friday", "%"] where !(["es", "fr", "pt"].contains(code) && w == "doses") { XCTAssertFalse(all.contains(w), "\(code): \(w) in \(all)") }
            for w in ["Vitamin D", "Metformin", "Car insurance", "$84.20", "Asha", "Ben"] { XCTAssertTrue(all.contains(w), "\(code): \(w) is missing from \(all)") }
            XCTAssertFalse(quiet.contains("Nothing"), "\(code): \(quiet)")
        }
    }

    private func everyLanguage(_ work: (String) -> Void) {
        let before = Localizer.chosen; defer { Localizer.shared.use(before) }
        for code in ["es", "fr", "de", "it", "pt", "hi", "ja", "zh"] { Localizer.shared.use(code); work(code) }
    }
}

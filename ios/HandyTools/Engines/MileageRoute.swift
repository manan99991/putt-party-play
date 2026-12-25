import Foundation
import MapKit

/// The road miles between two places typed in Business Miles, from Apple's maps, so nobody has to look the distance up.
/// Only asked for on a tap; the places it understood are shown, because "Main St" exists in every town.
enum MileageRoute {
    struct Answer: Equatable { var miles: Double; var from: String; var to: String }

    static func miles(metres: Double) -> Double { Mileage.round1(metres / 1609.344) }

    static func find(from: String, to: String) async -> Answer? {
        guard let a = await place(from, near: nil), let b = await place(to, near: a.placemark.coordinate) else { return nil }
        let req = MKDirections.Request()
        req.source = a; req.destination = b; req.transportType = .automobile
        nonisolated(unsafe) let trip = req
        guard let eta = await Deadline.wait(for: .network, 10, { try? await MKDirections(request: trip).calculateETA() }) ?? nil else { return nil }
        let m = miles(metres: eta.distance)
        return m > 0 ? Answer(miles: m, from: label(a), to: label(b)) : nil
    }

    /// The second place is looked for around the first: "Home Depot" means the one near where the drive began.
    private static func place(_ text: String, near: CLLocationCoordinate2D?) async -> MKMapItem? {
        let req = MKLocalSearch.Request()
        req.naturalLanguageQuery = text
        if let near { req.region = MKCoordinateRegion(center: near, latitudinalMeters: 80_000, longitudinalMeters: 80_000) }
        nonisolated(unsafe) let ask = req
        return await Deadline.wait(for: .network, 10) { try? await MKLocalSearch(request: ask).start().mapItems.first } ?? nil
    }
    private static func label(_ i: MKMapItem) -> String {
        var parts: [String] = []
        for p in [i.name, i.placemark.locality].compactMap({ $0 }) where !p.isEmpty && !parts.contains(p) { parts.append(p) }
        return parts.joined(separator: ", ")
    }
}

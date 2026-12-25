import SwiftUI
import MapKit

/// The trips the GPS Dashboard kept: the road on a map, the numbers, and a file for any map or sport app.
struct TripsCard: View {
    let trips: [SavedDrive]
    let metric: Bool
    let changed: () -> Void
    @State private var open: SavedDrive?
    @State private var shown = 5
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Your trips")).font(HandyFont.bodyStrong)
            ForEach(trips.prefix(shown)) { t in
                Button { open = t } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(t.start.formatted(date: .abbreviated, time: .shortened)).font(HandyFont.body.weight(.semibold)).foregroundStyle(HandyColor.textPrimary)
                            Text("\(GeoFormat.distance(t.metres, metric: metric)) · \(GeoFormat.duration(t.moving)) · \(L("top")) \(GeoFormat.speed(t.top, metric: metric)) \(GeoFormat.speedUnit(metric: metric))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                        }
                        Spacer(minLength: 0); Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                    }.frame(minHeight: 44).contentShape(Rectangle())
                }.buttonStyle(.plain).accessibilityIdentifier("gps-trip")
            }
            if trips.count > shown { Button(LF("Show more (%d)", trips.count - shown)) { shown += 20 }.textButton() }
        }.cardStyle()
        .sheet(item: $open) { t in NavigationStack { TripPage(trip: t, metric: metric) { changed() } } }
    }
}

struct TripPage: View {
    let trip: SavedDrive
    let metric: Bool
    let changed: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var file: URL?
    private var line: [CLLocationCoordinate2D] { trip.road.map { CLLocationCoordinate2D(latitude: $0.la, longitude: $0.lo) } }
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                if line.count > 1 {
                    Map { MapPolyline(coordinates: line).stroke(HandyColor.accent, lineWidth: 5); Marker(L("Start"), systemImage: "flag.fill", coordinate: line[0]); Marker(L("End"), systemImage: "flag.checkered", coordinate: line[line.count - 1]) }
                        .frame(height: 320).clipShape(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
                }
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
                    cell("Distance", GeoFormat.distance(trip.metres, metric: metric)); cell("Moving", GeoFormat.duration(trip.moving)); cell("Climb", GeoFormat.altitude(trip.climb, metric: metric))
                    cell("Average", GeoFormat.speed(trip.average, metric: metric) + " " + GeoFormat.speedUnit(metric: metric)); cell("Max", GeoFormat.speed(trip.top, metric: metric) + " " + GeoFormat.speedUnit(metric: metric))
                    cell("Stopped", GeoFormat.duration(max(0, trip.end.timeIntervalSince(trip.start) - trip.moving)))
                }
                if let file { KeepShare(file, lead: .share, tool: "GPS Dashboard") ; Text(L("A GPX file: map, sport and sat-nav apps open it.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                Button(role: .destructive) { TripLog.remove(trip); changed(); dismiss() } label: { Label(L("Delete"), systemImage: "trash").frame(maxWidth: .infinity) }.secondaryButton()
            }.padding(HandySpacing.gutter)
        }
        .background(Ground()).navigationTitle(trip.start.formatted(date: .abbreviated, time: .shortened)).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() } } }
        .task { let t = trip; file = await Task.detached { t.file() }.value }
    }
    private func cell(_ k: String, _ v: String) -> some View {
        VStack(spacing: 4) { Text(v).font(HandyFont.bodyStrong).monospacedDigit().lineLimit(1).minimumScaleFactor(0.7); Text(L(k)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
            .frame(maxWidth: .infinity).padding(.vertical, HandySpacing.s8).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
    }
}

import WidgetKit
import SwiftUI

/// "Next up": what Tenzy will remind you of next, with the time left ticking. Each line opens the tool it's about.
struct NextUpEntry: TimelineEntry { let date: Date; let board: NextUp; var rows: [NextUp.Row] { board.rows(at: date) } }

struct NextUpProvider: TimelineProvider {
    private static var sample: NextUp {
        var n = NextUp.load()
        if n.items.isEmpty { n.items = [.init(id: "a", title: "Water the plants", every: DateComponents(hour: 18, minute: 0)), .init(id: "b", title: "Return the shoes", icon: "shippingbox.fill", every: DateComponents(hour: 10, minute: 30))] }
        return n
    }
    func placeholder(in: Context) -> NextUpEntry { NextUpEntry(date: .now, board: Self.sample) }
    func getSnapshot(in c: Context, completion: @escaping (NextUpEntry) -> Void) { completion(NextUpEntry(date: .now, board: c.isPreview ? Self.sample : .load())) }
    func getTimeline(in: Context, completion: @escaping (Timeline<NextUpEntry>) -> Void) {
        let board = NextUp.load(), times = board.moments(from: .now)
        completion(Timeline(entries: times.map { NextUpEntry(date: $0, board: board) }, policy: board.items.isEmpty ? .never : .atEnd))
    }
}

struct NextUpView: View {
    let entry: NextUpEntry
    @Environment(\.widgetFamily) private var family
    private let accent = Color(red: 0.16, green: 0.45, blue: 0.95)

    var body: some View {
        Group {
            if family == .accessoryRectangular { lock.containerBackground(.clear, for: .widget) }
            else { home.containerBackground(Color(.systemBackground), for: .widget) }
        }
        .widgetURL(entry.rows.first.flatMap { URL(string: $0.item.link) } ?? URL(string: "tenzy://run/none"))
    }

    @ViewBuilder private var lock: some View {
        if let r = entry.rows.first {
            VStack(alignment: .leading, spacing: 1) {
                Label(r.item.title, systemImage: r.item.icon).font(.headline).lineLimit(1)
                left(r).font(.caption)
            }.frame(maxWidth: .infinity, alignment: .leading)
        } else { Text(entry.board.empty).font(.caption).frame(maxWidth: .infinity, alignment: .leading) }
    }

    private var home: some View {
        VStack(alignment: .leading, spacing: 6) {
            Label(entry.board.heading, systemImage: "clock.fill").font(.system(size: 12, weight: .semibold)).foregroundStyle(accent)
            if entry.rows.isEmpty {
                Spacer(minLength: 0)
                Text(entry.board.empty).font(.system(size: 13)).foregroundStyle(.secondary)
            } else if family == .systemSmall {
                let r = entry.rows[0]
                Spacer(minLength: 0)
                Image(systemName: r.item.icon).font(.system(size: 20, weight: .semibold)).foregroundStyle(accent)
                Text(r.item.title).font(.system(size: 14, weight: .semibold)).lineLimit(2).minimumScaleFactor(0.8)
                left(r).font(.system(size: 12)).foregroundStyle(.secondary)
            } else {
                ForEach(entry.rows.prefix(3)) { r in
                    Link(destination: URL(string: r.item.link) ?? URL(string: "tenzy://run/none")!) {
                        HStack(spacing: 8) {
                            Image(systemName: r.item.icon).font(.system(size: 13, weight: .semibold)).foregroundStyle(accent).frame(width: 18)
                            Text(r.item.title).font(.system(size: 13, weight: .medium)).foregroundStyle(.primary).lineLimit(1)
                            Spacer(minLength: 4)
                            left(r).font(.system(size: 12)).foregroundStyle(.secondary).multilineTextAlignment(.trailing)
                        }
                    }
                }
            }
            Spacer(minLength: 0)
        }.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    /// Within the hour the minutes tick by themselves; later today the time; after that the day.
    @ViewBuilder private func left(_ r: NextUp.Row) -> some View {
        let cal = Calendar.current
        if r.when.timeIntervalSince(entry.date) < 3600 { Text(timerInterval: entry.date...r.when, countsDown: true).monospacedDigit().lineLimit(1) }
        else if cal.isDate(r.when, inSameDayAs: entry.date) { Text(r.when, style: .time).lineLimit(1) }
        else if let t = cal.date(byAdding: .day, value: 1, to: entry.date), cal.isDate(r.when, inSameDayAs: t) { Text("\(entry.board.tomorrow), \(r.when.formatted(date: .omitted, time: .shortened))").lineLimit(1) }
        else { Text(r.when, format: .dateTime.weekday(.abbreviated).day().month(.abbreviated)).lineLimit(1) }
    }
}

struct NextUpWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: NextUp.kind, provider: NextUpProvider()) { NextUpView(entry: $0) }
            .configurationDisplayName("Next up")
            .description("What Tenzy will remind you of next, with the time left.")
            .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular])
    }
}
